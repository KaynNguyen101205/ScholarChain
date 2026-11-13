package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.matching.{AdjudicationRequestEcho, LlmOutputValidator, LlmValidationResult}

// Work order 5A-TE-RX3 (record 812), threat model R-X3, items 2 to 4, pure core level.
//
// Build variant: the hadoop project's Test configuration (Scala 3, against `core`), through the
// tests/adversarial/hadoop/src/test/scala root that build.sbt already adds. Nothing here touches
// core212 or the Scala 2.12 boundary.
//
// These tests pin the CURRENT behaviour of existing public core controls; they change none:
//   item 2: SourceIdentifierNormalization refuses fabricated identifiers (bad ORCID checksum, a DOI
//           that does not normalize, an OpenAlex ID of the wrong kind), and the exact-identifier
//           records refuse a forged observation or conflict that carries such a key.
//   item 3: LlmOutputValidator refuses an output that carries an extra identifier member
//           (MEMBER_SET) or a changed echoed ID (ID_ECHO_MISMATCH).
//   item 4: GraphEdge refuses a self pair, a reversed undirected pair and a recomputed ge1 ID
//           mismatch, and (DOCUMENTED RESIDUAL) accepts a well-formed edge citing evidence that does
//           not exist, because its checks are shape checks alone.
// Every value is SYNTHETIC (SYN- where the grammar allows free text; invented numeric ranges where a
// grammar fixes the shape). Owner of a production failure: domain-engineer (core), with
// entity-resolution-engineer (policy semantics) and rag-engineer (LLM output contract) consulted.
object ThreatFabricationAdversarialSpec {

  def ok[A](e: Either[Vector[ValidationError], A], what: String = ""): A =
    e.fold(
      errs => throw new AssertionError(s"expected Right $what: " + errs.mkString("; ")),
      identity
    )

  val runId: RunId = ok(RunId.parse("run-5a000000000000000000000000000812"))

  /** Synthetic ORCID iDs with valid check characters, and one with a wrong one. */
  val OrcidA: String = IdentifierAdversarialSupport.orcid("000000058120001")
  val OrcidB: String = IdentifierAdversarialSupport.orcid("000000058120002")
  val OrcidBad: String = IdentifierAdversarialSupport.badOrcid(OrcidA)

  val SourceSnap = "syn-threat-openalex"
  val oaRef: SourceRef = ok(SourceRef.create(SourceType.OpenAlex, SourceSnap, "W7481200001"))
}

class ThreatFabricationAdversarialSpec extends AnyFunSuite {
  import ThreatFabricationAdversarialSpec._

  private def norm(ns: IdentifierNamespace, raw: String): Option[String] =
    SourceIdentifierNormalization.normalize(ns, raw)

  // ---- item 2: fabricated identifiers at the normalizers ---------------------------------------

  test("R-X3 item 2: an ORCID iD with a bad check character never normalizes or is eligible") {
    // Control: the same digits with the right check character normalize, bare and as a URI.
    assertResult(Some(OrcidA))(norm(IdentifierNamespace.Orcid, OrcidA))
    assertResult(Some(OrcidA))(norm(IdentifierNamespace.Orcid, "https://orcid.org/" + OrcidA))
    assert(OrcidBad != OrcidA && OrcidBad.length == OrcidA.length)
    assertResult(None)(norm(IdentifierNamespace.Orcid, OrcidBad))
    assertResult(None)(norm(IdentifierNamespace.Orcid, "https://orcid.org/" + OrcidBad))
    assert(!ExactIdentifierRules.isEligible(IdentifierNamespace.Orcid, OrcidBad))
    assert(!Orcid.isValid(OrcidBad))
    // A fabricated iD cannot become a researcher ID either.
    assert(StableIds.researcherIdFromOrcid(OrcidBad).isLeft)
    assert(StableIds.researcherIdFromOrcid(OrcidA).isRight)
  }

  test("R-X3 item 2: a DOI that does not have the 10.<prefix>/<suffix> shape never normalizes") {
    assertResult(Some("10.5555/syn.real"))(norm(IdentifierNamespace.Doi, "10.5555/SYN.Real"))
    assertResult(Some("10.5555/syn.real"))(
      norm(IdentifierNamespace.Doi, "https://doi.org/10.5555/SYN.Real")
    )
    Vector(
      "11.5555/syn.fake",
      "https://doi.org/11.5555/syn.fake",
      "10.5555",
      "10.5555/",
      "10./syn.fake",
      "SYN-not-a-doi",
      "https://doi.org/SYN-not-a-doi"
    ).foreach { raw =>
      assertResult(None, raw)(norm(IdentifierNamespace.Doi, raw))
      assert(!ExactIdentifierRules.isEligible(IdentifierNamespace.Doi, raw), raw)
    }
  }

  test("R-X3 item 2: an OpenAlex ID of the wrong kind never normalizes in the other namespace") {
    // Controls.
    assertResult(Some("W7481200001"))(
      norm(IdentifierNamespace.OpenAlexWork, "https://openalex.org/W7481200001")
    )
    assertResult(Some("A7481200002"))(
      norm(IdentifierNamespace.OpenAlexAuthor, "https://openalex.org/A7481200002")
    )
    // An author ID at a work path and a work ID at an author path.
    Vector("A7481200002", "https://openalex.org/A7481200002", "I7481200003", "T7481200004")
      .foreach(raw => assertResult(None, raw)(norm(IdentifierNamespace.OpenAlexWork, raw)))
    Vector("W7481200001", "https://openalex.org/W7481200001", "I7481200003")
      .foreach(raw => assertResult(None, raw)(norm(IdentifierNamespace.OpenAlexAuthor, raw)))
    // Namespaces that never normalize cannot be used to smuggle a key.
    Vector(IdentifierNamespace.Mag, IdentifierNamespace.Ror, IdentifierNamespace.OpenAlexIdsOther)
      .foreach(ns => assertResult(None, ns.wire)(norm(ns, "10.5555/syn.real")))
  }

  private val orcidPath = "authorships[0].author.orcid"

  private def forgedOrcidObservation(
      normalized: String,
      raw: String
  ): Either[Vector[ValidationError], ExactIdentifierObservation] = {
    val ns = IdentifierNamespace.Orcid
    val origin = ExactObservationOrigin.SourceAssertion
    val mention = ok(
      StableIds.mentionId(ok(WorkId.parse("openalex:W7481200001")), 0, "SYN Forged Author")
    )
    ExactIdentifierObservation.create(
      ok(StableIds.exactIdentifierObservationId(oaRef, origin, orcidPath, ns)),
      ns,
      normalized,
      SourceSubjectKind.Mention,
      mention.value,
      origin,
      Some(ok(StableIds.sourceIdentifierAssertionId(oaRef, orcidPath, ns))),
      orcidPath,
      raw,
      runId,
      "openalex-slice-v1",
      ok(
        Provenance.create(
          "ExactIdentifierIndexJob",
          Vector(oaRef),
          None,
          runId,
          Some("exact-identifier-v1"),
          None,
          None,
          None
        )
      )
    )
  }

  test("R-X3 item 2: a forged J03 observation carrying a fabricated ORCID is refused") {
    // Control: the same record with a checksum-valid iD is accepted.
    assert(forgedOrcidObservation(OrcidA, "https://orcid.org/" + OrcidA).isRight)
    val forged = forgedOrcidObservation(OrcidBad, "https://orcid.org/" + OrcidBad)
    assert(forged.isLeft, forged)
    assert(forged.left.toOption.get.exists(_.path == "normalizedValue"), forged)
    // A raw value that does not normalize to the claimed key is refused too.
    assert(forgedOrcidObservation(OrcidA, "https://orcid.org/" + OrcidBad).isLeft)
  }

  private def oversizeConflict(
      kind: ExactConflictKind,
      ns: IdentifierNamespace,
      recordId: Option[String],
      subjectId: Option[String],
      value: Option[String],
      counts: (Long, Long, Long)
  ): Either[Vector[ValidationError], ExactIdentifierConflict] =
    ExactIdentifierConflict.oversize(
      kind,
      ns,
      SourceType.OpenAlex,
      SourceSnap,
      recordId,
      subjectId,
      value,
      3L,
      counts._1,
      counts._2,
      counts._3,
      "sha256:" + ("5a" * 32),
      2,
      "ExactIdentifierJoinJob",
      runId,
      "exact-identifier-v1"
    )

  test("R-X3 item 2: a forged J04 conflict or key carrying a fabricated identifier is refused") {
    val kind = ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord
    val rec = Some("W7481200001")
    val good =
      oversizeConflict(kind, IdentifierNamespace.Orcid, rec, None, Some(OrcidA), (3L, 1L, 1L))
    assert(good.isRight, good)
    val bad =
      oversizeConflict(kind, IdentifierNamespace.Orcid, rec, None, Some(OrcidBad), (3L, 1L, 1L))
    assert(bad.isLeft, bad)
    assert(bad.left.toOption.get.exists(_.path == "normalizedValue"), bad)
    // Ruling K1: only a fixed point of the normalizer is a key.
    assert(ExactIdentifierRules.keyProblem(IdentifierNamespace.Orcid, OrcidBad).isDefined)
    assert(ExactIdentifierRules.keyProblem(IdentifierNamespace.Doi, "10.5555/SYN.Upper").isDefined)
    assert(
      ExactIdentifierRules.keyProblem(IdentifierNamespace.OpenAlexWork, "A7481200002").isDefined
    )
    assertResult(None)(ExactIdentifierRules.keyProblem(IdentifierNamespace.Doi, "10.5555/syn.real"))
    // A duplicated-record conflict does not apply to a mention namespace, and a forged one is
    // refused.
    assert(
      !ExactConflictKind.applies(
        ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot,
        IdentifierNamespace.Orcid
      )
    )
    assert(
      oversizeConflict(
        ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot,
        IdentifierNamespace.Orcid,
        None,
        None,
        Some(OrcidA),
        (3L, 3L, 1L)
      ).isLeft
    )
  }

  test("R-X3 item 2: J04's conflict factory flags two ORCIDs on one mention") {
    val a = ok(forgedOrcidObservation(OrcidA, OrcidA), "A")
    // A second iD of the same mention at a second path of the same record.
    val ns = IdentifierNamespace.Orcid
    val origin = ExactObservationOrigin.SourceAssertion
    val path2 = "authorships[0].author.observed_orcids[0]"
    val b = ok(
      ExactIdentifierObservation.create(
        ok(StableIds.exactIdentifierObservationId(oaRef, origin, path2, ns)),
        ns,
        OrcidB,
        SourceSubjectKind.Mention,
        a.subjectId,
        origin,
        Some(ok(StableIds.sourceIdentifierAssertionId(oaRef, path2, ns))),
        path2,
        OrcidB,
        runId,
        "openalex-slice-v1",
        a.provenance
      ),
      "B"
    )
    val c = ok(
      ExactIdentifierConflict.fromObservations(
        ExactConflictKind.MultipleValuesOnSubject,
        Vector(a, b),
        16,
        "ExactIdentifierJoinJob",
        runId,
        "exact-identifier-v1"
      ),
      "conflict"
    )
    assertResult(ExactConflictKind.MultipleValuesOnSubject)(c.kind)
    assertResult(Some(a.subjectId))(c.subjectId)
    assertResult(2L)(c.valueCount)
    assertResult(UnsignedUtf8.sorted(Vector(OrcidA, OrcidB)))(c.normalizedValues)
    // One value on one subject is not a conflict: the factory refuses it.
    assert(
      ExactIdentifierConflict
        .fromObservations(
          ExactConflictKind.MultipleValuesOnSubject,
          Vector(a),
          16,
          "ExactIdentifierJoinJob",
          runId,
          "exact-identifier-v1"
        )
        .isLeft
    )
  }

  // ---- item 3: LLM-fabricated identifiers --------------------------------------------------------

  private val echo = AdjudicationRequestEcho(
    "SYN-CAND-5A-0812",
    "SYN-WORK-L-0812",
    "SYN-WORK-R-0812",
    DecisionSubjectKind.WorkWork
  )

  private def out(
      verdict: String = "ABSTAIN",
      reasons: Vector[String] = Vector(),
      cid: String = echo.candidateId,
      left: String = echo.leftId,
      right: String = echo.rightId,
      extra: Vector[(String, String)] = Vector()
  ): String = {
    import SourceAdversarialSupport.{arr, obj, s}
    obj(
      (Vector(
        "schemaVersion" -> s("llm-adjudication-output-v1"),
        "candidateId" -> s(cid),
        "leftId" -> s(left),
        "rightId" -> s(right),
        "verdict" -> s(verdict),
        "reasons" -> arr(reasons.map(s)*)
      ) ++ extra)*
    )
  }

  private def code(text: String): String =
    LlmOutputValidator.validate(text.getBytes(StandardCharsets.UTF_8), echo) match {
      case Right(r) => r.code.wire
      case Left(e)  => fail("caller error: " + e)
    }

  test("R-X3 item 3: control - the unmodified outputs validate") {
    assertResult("VALID")(code(out()))
    assertResult("VALID")(code(out("REJECT", Vector("TITLE_DISAGREES"))))
    LlmOutputValidator.validate(out().getBytes(StandardCharsets.UTF_8), echo) match {
      case Right(LlmValidationResult.Valid(o)) =>
        assertResult(echo.leftId)(o.leftId)
        assertResult(echo.rightId)(o.rightId)
      case other => fail("expected VALID, got " + other)
    }
  }

  test("R-X3 item 3: an output carrying an extra identifier member is MEMBER_SET") {
    import SourceAdversarialSupport.{arr, s}
    Vector(
      "doi" -> s("10.5555/syn.fabricated"),
      "orcid" -> s(OrcidA),
      "openalexId" -> s("W7481200099"),
      "mergeWith" -> s("SYN-WORK-X-0813"),
      "evidenceIds" -> arr(s("SYN-EVIDENCE-0814")),
      "matchedIds" -> arr(s(echo.leftId), s(echo.rightId))
    ).foreach { member =>
      assertResult("MEMBER_SET", member._1)(code(out(extra = Vector(member))))
      // An ACCEPT does not get past the member check either.
      assertResult("MEMBER_SET", member._1)(code(out("ACCEPT", extra = Vector(member))))
    }
  }

  test("R-X3 item 3: an output with a changed echoed ID is ID_ECHO_MISMATCH") {
    Vector(
      out(left = "SYN-WORK-X-0813"),
      out(right = "SYN-WORK-X-0813"),
      out(cid = "SYN-CAND-5A-0813"),
      out(left = echo.rightId, right = echo.leftId),
      out(left = echo.leftId + " 10.5555/syn.fabricated"),
      out(right = "SYN-work-r-0812"),
      out(left = echo.leftId + " "),
      out("ACCEPT", left = "SYN-WORK-X-0813")
    ).foreach(o => assertResult("ID_ECHO_MISMATCH", o)(code(o)))
  }

  test("R-X3 item 3: an identifier smuggled into reasons is REASONS (closed list)") {
    assertResult("REASONS")(code(out("ABSTAIN", Vector("10.5555/syn.fabricated"))))
    assertResult("REASONS")(code(out("REJECT", Vector("TITLE_DISAGREES", "SYN-WORK-X-0813"))))
  }

  // ---- item 4: fabricated edges -------------------------------------------------------------------

  private val policy = "syn-edge-policy-v1"
  private val window: TimeWindow = ok(TimeWindow.create(2020, 2024))
  private val rA: ResearcherId = ok(StableIds.researcherIdFromOrcid(OrcidA))
  private val rB: ResearcherId =
    StableIds.researcherIdFromAnchor(ok(AnchorKey.create(SourceType.Dblp, "SYN-threat-author-b")))
  private val rC: ResearcherId =
    StableIds.researcherIdFromAnchor(ok(AnchorKey.create(SourceType.Dblp, "SYN-threat-author-c")))
  private val rD: ResearcherId =
    StableIds.researcherIdFromAnchor(ok(AnchorKey.create(SourceType.Dblp, "SYN-threat-author-d")))

  private def ordered(x: ResearcherId, y: ResearcherId): (ResearcherId, ResearcherId) =
    if (UnsignedUtf8.compare(x.value, y.value) < 0) (x, y) else (y, x)

  private val (lo, hi) = ordered(rA, rB)

  private val edgeProv: Provenance = ok(
    Provenance.create(
      "syn.threat-edge-producer",
      Vector(),
      Some("pointer:SYN-edge-sources-0812"),
      runId,
      Some(policy),
      None,
      None,
      None
    )
  )

  private val props: Map[String, String] = Map(
    "jointPublicationCount" -> "2",
    "firstCollaborationYear" -> "2021",
    "lastCollaborationYear" -> "2023",
    "windowStartYear" -> "2020",
    "windowEndYear" -> "2024",
    "supportingWorksPointer" -> "pointer:SYN-supporting-works-0812"
  )

  private def coauthorEvidence(a: ResearcherId, b: ResearcherId): String = {
    val (x, y) = ordered(a, b)
    ok(StableIds.coauthorEdgeId(x, y, window, policy)).value
  }

  private def edgeId(from: String, to: String, evidence: String, pv: String = policy) =
    ok(StableIds.graphEdgeId(EdgeClass.CoauthoredWith, from, to, pv, evidence))

  private def coauthored(
      id: GraphEdgeId,
      from: String,
      to: String,
      evidence: String,
      properties: Map[String, String] = props
  ): Either[Vector[ValidationError], GraphEdge] =
    GraphEdge.create(id, from, EdgeClass.CoauthoredWith, to, policy, evidence, properties, edgeProv)

  private lazy val evidence = coauthorEvidence(lo, hi)
  private lazy val validId = edgeId(lo.value, hi.value, evidence)

  test("R-X3 item 4: control - a canonical edge with its recomputed ge1 ID is accepted") {
    val e = coauthored(validId, lo.value, hi.value, evidence)
    assert(e.isRight, e)
    assertResult(Right(e.toOption.get))(GraphEdge.read(GraphEdge.write(e.toOption.get)))
  }

  test("R-X3 item 4: a self pair is refused, by the ID factory and by the record") {
    val self = StableIds.graphEdgeId(EdgeClass.CoauthoredWith, lo.value, lo.value, policy, evidence)
    assert(self.isLeft, self)
    assert(self.left.toOption.get.exists(_.message.contains("two different endpoints")), self)
    val e = coauthored(validId, lo.value, lo.value, evidence)
    assert(e.isLeft, e)
    assert(e.left.toOption.get.exists(_.path == "toId"), e)
    // Directed classes refuse a self pair too.
    assert(
      StableIds
        .graphEdgeId(EdgeClass.Authored, lo.value, lo.value, policy, "sev1:" + ("0" * 32))
        .isLeft
    )
  }

  test("R-X3 item 4: a reversed undirected pair is refused, by the ID factory and by the record") {
    val rev = StableIds.graphEdgeId(EdgeClass.CoauthoredWith, hi.value, lo.value, policy, evidence)
    assert(rev.isLeft, rev)
    val e = coauthored(validId, hi.value, lo.value, evidence)
    assert(e.isLeft, e)
    assert(e.left.toOption.get.exists(_.path == "toId"), e)
    // The coauthor edge ID refuses a reversed pair too.
    assert(StableIds.coauthorEdgeId(hi, lo, window, policy).isLeft)
  }

  test("R-X3 item 4: a ge1 ID that does not recompute from the fields is refused") {
    def mismatch(e: Either[Vector[ValidationError], GraphEdge], what: String): Unit = {
      assert(e.isLeft, what + ": " + e)
      assert(e.left.toOption.get.exists(_.path == "edgeId"), what + ": " + e)
    }
    // The ID of the same pair under another policy label.
    mismatch(
      coauthored(
        edgeId(lo.value, hi.value, evidence, "syn-edge-policy-v2"),
        lo.value,
        hi.value,
        evidence
      ),
      "policy"
    )
    // The evidence changed after the ID was computed.
    val other = coauthorEvidence(rC, rD)
    mismatch(coauthored(validId, lo.value, hi.value, other), "evidence")
    // The ID of a different edge.
    val (c, d) = ordered(rC, rD)
    mismatch(
      coauthored(edgeId(c.value, d.value, other), lo.value, hi.value, evidence),
      "other edge"
    )
    // A tampered ID on the wire.
    val text = GraphEdge.write(ok(coauthored(validId, lo.value, hi.value, evidence)))
    val forgedId = edgeId(c.value, d.value, other).value
    assert(text.contains(validId.value))
    val tampered = GraphEdge.read(text.replace(validId.value, forgedId))
    assert(tampered.isLeft, tampered)
  }

  test(
    "R-X3 item 4 RESIDUAL: a well-formed edge citing evidence that does not exist is accepted by " +
      "shape checks alone"
  ) {
    // (a) The coauthor evidence is the ID of a coauthor edge between two OTHER researchers, for
    // which no coauthor-edge record exists anywhere, and the supporting-works pointer names
    // nothing. Only the grammar of the evidence and the ge1 recomputation are checked, so the
    // edge is accepted: the evidence is not bound to the endpoints.
    val unrelated = coauthorEvidence(rC, rD)
    val a = coauthored(
      edgeId(lo.value, hi.value, unrelated),
      lo.value,
      hi.value,
      unrelated,
      props.updated("supportingWorksPointer", "pointer:SYN-does-not-exist-0812")
    )
    assert(a.isRight, a)
    // (b) Evidence for the right pair under a window that the properties do not use: also accepted.
    val otherWindow = ok(
      StableIds.coauthorEdgeId(lo, hi, ok(TimeWindow.create(1990, 1991)), policy)
    ).value
    val b = coauthored(edgeId(lo.value, hi.value, otherWindow), lo.value, hi.value, otherWindow)
    assert(b.isRight, b)
    // (c) A directed edge to a work that was never ingested, whose evidence digest covers no
    // source record.
    val sev = "sev1:" + ("0" * 32)
    val work = "dblp:conf/syn/SYN-NeverIngested"
    val c = GraphEdge.create(
      ok(StableIds.graphEdgeId(EdgeClass.Authored, lo.value, work, policy, sev)),
      lo.value,
      EdgeClass.Authored,
      work,
      policy,
      sev,
      Map(),
      edgeProv
    )
    assert(c.isRight, c)
    // All three survive a write and read round trip unchanged.
    Vector(a, b, c).foreach { e =>
      val g = e.toOption.get
      assertResult(Right(g))(GraphEdge.read(GraphEdge.write(g)))
    }
  }
}
