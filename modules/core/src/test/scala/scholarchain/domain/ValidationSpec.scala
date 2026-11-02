package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import Fixtures.{ok, replacing, without, goldenObject}
import Samples._
import scholarchain.domain.WireValue._

/** Every rejection the contract promises, each shown through the public factory and through the
  * wire.
  */
class ValidationSpec extends AnyFunSuite {

  private def messages(r: Either[Vector[ValidationError], _]): String = r.errs.mkString("; ")

  // ---- provenance --------------------------------------------------------------------------------

  test("missing provenance is rejected: null in code, and a missing or null key on the wire") {
    assert(AuthorshipRecord.create(workId, m0, 0, None, None, None, None, null).isLeft)
    assert(
      Venue.create(venueId, "n", "n", None, Vector(), null).errs.exists(_.path == "provenance")
    )
    DomainContractsSpecSupport.recordsWithProvenance.foreach { file =>
      val codecResult = DomainContractsSpecSupport.decodeWithout(file, "provenance")
      assert(
        codecResult.errs.exists(e => e.path == "provenance" && e.message.contains("missing")),
        file
      )
    }
    val nullProvenance = replacing(goldenObject("venue"), "provenance", WNull)
    assertResult("provenance")(Venue.decode(nullProvenance).errs.head.path)
  }

  test("provenance needs a source reference or a pointer") {
    val none = Provenance.create("p", Vector(), None, runId, Some("v1"), None, None, None)
    assert(
      none.errs.exists(_.message.contains("at least one source reference or a sourcesPointer"))
    )
    assert(
      Provenance
        .create("p", Vector(), Some("pointer:x"), runId, Some("v1"), None, None, None)
        .isRight
    )
  }

  test("provenance needs at least one of policy, model, and prompt version") {
    val none = Provenance.create("p", prov.sources, None, runId, None, None, None, None)
    assert(
      none.errs.exists(
        _.message.contains("at least one of policyVersion, modelVersion, promptVersion")
      )
    )
    assert(Provenance.create("p", prov.sources, None, runId, None, Some("m1"), None, None).isRight)
    assert(Provenance.create("p", prov.sources, None, runId, None, None, Some("pr1"), None).isRight)
  }

  test("a blank run ID, producer, version, or text hash is rejected") {
    assert(RunId.parse("").isLeft)
    assert(Provenance.create("", prov.sources, None, runId, Some("v1"), None, None, None).isLeft)
    assert(Provenance.create("p", prov.sources, None, runId, Some(""), None, None, None).isLeft)
    assert(
      Provenance.create("p", prov.sources, None, runId, Some("has space"), None, None, None).isLeft
    )
    assert(
      Provenance
        .create("p", prov.sources, None, runId, Some("v1"), None, None, Some("sha256:abc"))
        .isLeft
    )
    assert(
      Provenance
        .create("p", prov.sources, None, runId, Some("v1"), None, None, Some("sha256:" + "A" * 64))
        .isLeft
    )
    assert(Provenance.create("p", prov.sources, None, null, Some("v1"), None, None, None).isLeft)
  }

  test("duplicate source references are rejected") {
    assert(
      Provenance
        .create(
          "p",
          Vector(prov.sources.head, prov.sources.head),
          None,
          runId,
          Some("v1"),
          None,
          None,
          None
        )
        .isLeft
    )
  }

  test("provenance is a leaf: it holds no record, only source references") {
    val names = classOf[Provenance].getDeclaredFields.map(_.getType.getName).toSet
    assert(
      !names.exists(n =>
        n.startsWith(
          "scholarchain.domain."
        ) && n != "scholarchain.domain.RunId" && n != "scholarchain.domain.SourceRef"
      )
    )
  }

  // ---- confidence --------------------------------------------------------------------------------

  private def authorshipWith(confidence: Double) =
    AuthorshipRecord.create(
      workId,
      m0,
      0,
      None,
      Some(r1),
      Some(MatchOutcome.Accepted),
      Some(confidence),
      prov
    )

  test("confidence accepts 0 and 1 and rejects everything outside [0, 1]") {
    assert(authorshipWith(0.0).isRight)
    assert(authorshipWith(1.0).isRight)
    assert(authorshipWith(0.5).isRight)
    assert(authorshipWith(-0.1).isLeft)
    assert(authorshipWith(1.1).isLeft)
    assert(authorshipWith(Double.MinPositiveValue).isRight)
    assert(authorshipWith(1.0000000000000002).isLeft)
  }

  test("confidence rejects NaN and both infinities, and says why") {
    Vector(Double.NaN, Double.PositiveInfinity, Double.NegativeInfinity).foreach { d =>
      val r = authorshipWith(d)
      assert(
        r.errs.exists(e => e.path == "confidence" && e.message.contains("must be finite")),
        d.toString
      )
    }
  }

  test("negative zero is rejected, so no number has two textual forms") {
    assert(authorshipWith(-0.0).errs.exists(_.message.contains("negative zero")))
  }

  test("confidence is checked in every record that has one") {
    def decisionWith(c: Double) = MatchDecision.create(
      decision.decisionId,
      decision.sourceKind,
      decision.targetKind,
      decision.sourceId,
      decision.targetId,
      decision.features,
      decision.rulesFired,
      decision.decision,
      c,
      decision.reasonCodes,
      decision.policyVersion,
      None,
      None,
      decision.decidedAt,
      decision.runId,
      decision.provenance
    )
    Vector(-0.1, 1.1, Double.NaN, Double.PositiveInfinity).foreach(c =>
      assert(decisionWith(c).isLeft, c.toString)
    )
    assert(decisionWith(0.0).isRight)
    def researcherWith(c: Option[Double]) = CanonicalResearcher.create(
      r2,
      "Bo Müller",
      Vector(),
      Vector(),
      IdentityBasis.SourceAuthorKey,
      Some(anchor),
      c,
      Vector(),
      prov
    )
    assert(researcherWith(Some(1.5)).isLeft)
    assert(researcherWith(Some(Double.NaN)).isLeft)
    assert(researcherWith(None).isRight)
    def edgeWith(c: Option[Double]) = CoauthorEdge.create(
      coauthorEdgeId,
      r1,
      r2,
      2020,
      2024,
      3L,
      2021,
      2024,
      Vector(work2021),
      None,
      c,
      policy,
      prov
    )
    assert(edgeWith(Some(-1.0)).isLeft)
    assert(edgeWith(Some(Double.NegativeInfinity)).isLeft)
    def bundleWith(c: Option[Double]) = EvidenceBundle.create(
      bundle.bundleId,
      queryId,
      bundle.researcherIds,
      bundle.deterministicEvidenceIds,
      bundle.semanticEvidenceIds,
      None,
      c,
      prov
    )
    assert(bundleWith(Some(2.0)).isLeft)
  }

  test("a confidence outside [0, 1] or too large for a double is rejected on the wire too") {
    val base = goldenObject("authorship")
    Vector("1.1", "-0.1", "1e999", "-1e999", "2").foreach { text =>
      val r = AuthorshipRecord.decode(replacing(base, "confidence", WNumber(text)))
      assert(r.errs.exists(_.path == "confidence"), text)
    }
    assert(AuthorshipRecord.decode(replacing(base, "confidence", WNumber("1"))).isRight)
    assert(AuthorshipRecord.decode(replacing(base, "confidence", WString("0.5"))).isLeft)
  }

  test("a confidence with no resolution is rejected, and a researcher ID needs ACCEPTED") {
    assert(AuthorshipRecord.create(workId, m0, 0, None, None, None, Some(0.5), prov).isLeft)
    assert(AuthorshipRecord.create(workId, m0, 0, None, None, None, None, prov).isRight)
    assert(
      AuthorshipRecord
        .create(workId, m0, 0, None, Some(r1), Some(MatchOutcome.Unresolved), Some(0.4), prov)
        .isLeft
    )
    assert(
      AuthorshipRecord
        .create(workId, m0, 0, None, Some(r1), Some(MatchOutcome.Conflict), None, prov)
        .isLeft
    )
    assert(AuthorshipRecord.create(workId, m0, 0, None, Some(r1), None, None, prov).isLeft)
    assert(
      AuthorshipRecord
        .create(workId, m0, 0, None, None, Some(MatchOutcome.Accepted), Some(0.9), prov)
        .isLeft
    )
    assert(
      AuthorshipRecord
        .create(workId, m0, 0, None, None, Some(MatchOutcome.Unresolved), Some(0.4), prov)
        .isRight
    )
    assert(
      AuthorshipRecord
        .create(workId, m0, 0, None, None, Some(MatchOutcome.Conflict), None, prov)
        .isRight
    )
    assert(
      AuthorshipRecord
        .create(workId, m0, 0, None, None, Some(MatchOutcome.Rejected), Some(0.1), prov)
        .isRight
    )
  }

  // ---- malformed IDs -----------------------------------------------------------------------------

  private val hex32 = "0123456789abcdef0123456789abcdef"

  private def bad[A](c: IdCompanion[A], values: String*): Unit =
    values.foreach(v => assert(c.parse(v).isLeft, c.kind + ": " + v))

  test(
    "work IDs: wrong namespace, case, reserved prefix, whitespace, and empty parts are rejected"
  ) {
    assert(WorkId.parse("dblp:conf/x/Y1").isRight)
    assert(WorkId.parse("scw1:" + hex32).isRight)
    bad(
      WorkId,
      "",
      "dblp",
      "dblp:",
      ":x",
      "DBLP:x",
      "doi:10.1/x",
      "unknown:x",
      "dblp:a b",
      "dblp:a\tb",
      "scw1:abc",
      "scw1:" + hex32.toUpperCase,
      "scw1:" + hex32 + "0",
      "mnt1:" + hex32,
      "user_query:x",
      "dblp:\ud800"
    )
    assert(WorkId.parse(null).isLeft)
  }

  test(
    "mention, edge, chunk, evidence, bundle, and decision IDs: only their own prefix and 32 lowercase hex"
  ) {
    val companions: Vector[(IdCompanion[_], String)] = Vector(
      (MentionId, "mnt1"),
      (CoauthorEdgeId, "ce1"),
      (GraphEdgeId, "ge1"),
      (ChunkId, "chk1"),
      (EvidenceId, "ev1"),
      (EvidenceBundleId, "evb1"),
      (MatchDecisionId, "md1")
    )
    companions.foreach { case (c, prefix) =>
      assert(c.parse(prefix + ":" + hex32).isRight, prefix)
      bad(
        c,
        "",
        prefix,
        prefix + ":",
        prefix + ":" + hex32.toUpperCase,
        prefix + ":" + hex32.drop(1),
        prefix + ":" + hex32 + "0",
        prefix + ":" + hex32.replace('0', 'g'),
        prefix + "-" + hex32,
        " " + prefix + ":" + hex32,
        prefix + ":" + hex32 + " ",
        "x" + prefix + ":" + hex32
      )
      companions.filter(_._2 != prefix).foreach { case (_, other) => bad(c, other + ":" + hex32) }
    }
  }

  test("researcher IDs: scr1 hash, a checksummed ORCID, and nothing else") {
    assert(ResearcherId.parse("scr1:" + hex32).isRight)
    assert(ResearcherId.parse("orcid:0000-0002-1825-0097").isRight)
    bad(
      ResearcherId,
      "",
      "orcid:",
      "orcid:0000-0002-1825-0098",
      "orcid:0000000218250097",
      "orcid:https://orcid.org/0000-0002-1825-0097",
      "ORCID:0000-0002-1825-0097",
      "openalex:A5016346717",
      "mnt1:" + hex32,
      "dblp:homepages/00/0000",
      "scr1:" + hex32.take(31),
      "0000-0002-1825-0097"
    )
  }

  test(
    "venue, institution, and topic IDs: a source namespace or their own hash prefix, never another entity's prefix"
  ) {
    assert(VenueId.parse("dblp:journals/x").isRight)
    assert(VenueId.parse("scv1:" + hex32).isRight)
    assert(InstitutionId.parse("ror:abc123").isRight)
    assert(InstitutionId.parse("sci1:" + hex32).isRight)
    assert(TopicId.parse("openalex:T123").isRight)
    assert(TopicId.parse("sct1:" + hex32).isRight)
    bad(VenueId, "", "x", "scv1:abc", "mnt1:" + hex32, "ge1:" + hex32, "Dblp:x", "dblp:a b")
    bad(InstitutionId, "sci1:abc", "scv1:" + hex32)
    bad(TopicId, "sct1:abc", "sci1:" + hex32)
  }

  test("run and query IDs") {
    assert(QueryId.parse("qry-0123456789abcdef").isRight)
    assert(QueryId.parse("qry-01JAAAAAAAAAAAAAAAAAAAAAAA").isRight)
    bad(
      QueryId,
      "",
      "qry-",
      "qry-short",
      "qry-0123456789abcdef!",
      "0123456789abcdef",
      "qry-" + "a" * 65,
      "QRY-0123456789abcdef",
      "qry-0123 56789"
    )
  }

  test("a malformed ID on the wire is rejected with the field path, and a wrong ID kind is too") {
    val doc = goldenObject("authorship")
    val r1err = AuthorshipRecord.decode(replacing(doc, "workId", WString("not an id")))
    assertResult("workId")(r1err.errs.head.path)
    val wrongKind = AuthorshipRecord.decode(replacing(doc, "mentionId", WString(workId.value)))
    assertResult("mentionId")(wrongKind.errs.head.path)
    val badChecksum =
      AuthorshipRecord.decode(replacing(doc, "researcherId", WString("orcid:0000-0002-1825-0098")))
    assert(badChecksum.errs.head.message.contains("check character"))
    val badInVector = PublicationTeam.decode(
      replacing(goldenObject("publication-team"), "mentionIds", WArray(Vector(WString("nope"))))
    )
    assertResult("mentionIds[0]")(badInVector.errs.head.path)
  }

  test(
    "an ID that does not equal its formula is rejected, with the expected value in the message"
  ) {
    val other = ok(StableIds.mentionId(workId, 7, "Someone"))
    val r = AuthorMention.create(
      other,
      workId,
      0,
      "Ada Example",
      "ada example",
      None,
      Vector(),
      Vector(),
      prov
    )
    assert(r.errs.exists(e => e.path == "mentionId" && e.message.contains(m0.value)))
    val e1 = CoauthorEdge.create(
      ok(CoauthorEdgeId.parse("ce1:" + hex32)),
      r1,
      r2,
      2020,
      2024,
      3L,
      2021,
      2024,
      Vector(work2021),
      None,
      None,
      policy,
      prov
    )
    assert(e1.errs.exists(e => e.path == "edgeId" && e.message.contains(coauthorEdgeId.value)))
    val wrongWorkId = ok(WorkId.parse("dblp:journals/synthetic/Other"))
    val wr = WorkRecord.create(
      wrongWorkId,
      SourceType.Dblp,
      "journals/synthetic/Example2024",
      "t",
      "t",
      None,
      None,
      None,
      None,
      None,
      Vector(),
      Vector(),
      None,
      prov
    )
    assert(wr.errs.exists(_.path == "workId"))
  }

  // ---- windows and years -------------------------------------------------------------------------

  test("startYear after endYear is rejected, equal years are valid, and the message names both") {
    assert(TimeWindow.create(2024, 2020).errs.exists(_.message.contains("2024 > 2020")))
    assert(TimeWindow.create(2020, 2020).isRight)
    assert(TimeWindow.create(2020, 2024).isRight)
  }

  test("years outside the four-digit range are rejected") {
    assert(TimeWindow.create(999, 2000).isLeft)
    assert(TimeWindow.create(2000, 10000).isLeft)
    assert(TimeWindow.create(1000, 9999).isRight)
    assert(
      WorkRecord
        .create(
          workId,
          SourceType.Dblp,
          "journals/synthetic/Example2024",
          "t",
          "t",
          Some(99),
          None,
          None,
          None,
          None,
          Vector(),
          Vector(),
          None,
          prov
        )
        .isLeft
    )
    assert(AuthorshipRecord.create(workId, m0, 0, Some(10000), None, None, None, prov).isLeft)
  }

  test("a window that is inverted on the wire is rejected by the same rule") {
    val inverted = TimeWindow.decode(
      WObject(Vector(("startYear", WNumber("2024")), ("endYear", WNumber("2020"))))
    )
    assertResult(TimeWindow.create(2024, 2020))(inverted)
    val flat = replacing(
      replacing(goldenObject("coauthor-edge"), "windowStartYear", WNumber("2025")),
      "windowEndYear",
      WNumber("2020")
    )
    assert(CoauthorEdge.decode(flat).errs.exists(_.path == "windowEndYear"))
    val metrics = replacing(
      replacing(goldenObject("researcher-metrics"), "windowStartYear", WNumber("2025")),
      "windowEndYear",
      WNumber("2020")
    )
    assert(ResearcherMetrics.decode(metrics).errs.exists(_.path == "windowEndYear"))
    val bundleDoc = replacing(
      goldenObject("evidence-bundle"),
      "window",
      WObject(Vector(("startYear", WNumber("2025")), ("endYear", WNumber("2020"))))
    )
    assertResult("window.endYear")(EvidenceBundle.decode(bundleDoc).errs.head.path)
  }

  test("collaboration years must lie inside the window and in order") {
    def edge(first: Int, last: Int) = CoauthorEdge.create(
      coauthorEdgeId,
      r1,
      r2,
      2020,
      2024,
      3L,
      first,
      last,
      Vector(work2021),
      None,
      None,
      policy,
      prov
    )
    assert(edge(2020, 2024).isRight)
    assert(edge(2022, 2022).isRight)
    assert(edge(2019, 2024).errs.exists(_.path == "firstCollaborationYear"))
    assert(edge(2020, 2025).errs.exists(_.path == "lastCollaborationYear"))
    assert(edge(2023, 2022).errs.exists(_.path == "lastCollaborationYear"))
  }

  // ---- counts ------------------------------------------------------------------------------------

  private def metricsWith(publications: Long, weighted: Long = 3L) = ResearcherMetrics.create(
    r1,
    publications,
    2L,
    5L,
    1.25,
    2L,
    Vector(workId),
    weighted,
    "component-1",
    3L,
    None,
    None,
    None,
    None,
    2020,
    2024,
    "example-metrics-v0",
    1L,
    prov
  )

  test("counts are bounded to 0..2^53: zero and 2^53 pass, -1 and 2^53+1 fail") {
    assert(metricsWith(0L).isRight)
    assert(metricsWith(1L << 53).isRight)
    assert(metricsWith(-1L).errs.exists(_.path == "publicationCount"))
    assert(metricsWith((1L << 53) + 1).errs.exists(_.path == "publicationCount"))
    assert(metricsWith(Long.MaxValue).isLeft)
    assert(metricsWith(Long.MinValue).isLeft)
  }

  test("a count at the bound is written as a bare JSON number and reads back exactly") {
    val m = ok(metricsWith(1L << 53))
    val text = ResearcherMetrics.write(m)
    assert(text.contains("\"publicationCount\":9007199254740992,"), text)
    assertResult(Right(m))(ResearcherMetrics.read(text))
  }

  test("a count literal one above the bound is rejected exactly, not rounded down to the bound") {
    val doc =
      replacing(goldenObject("researcher-metrics"), "publicationCount", WNumber("9007199254740993"))
    assert(
      ResearcherMetrics
        .decode(doc)
        .errs
        .exists(e => e.path == "publicationCount" && e.message.contains("9007199254740993"))
    )
    val text = ResearcherMetrics
      .write(Samples.metrics)
      .replace("\"publicationCount\":4,", "\"publicationCount\":9007199254740993,")
    assert(ResearcherMetrics.read(text).isLeft)
  }

  test("a count must be an integer literal: fractions, exponents, strings, and null are rejected") {
    val base = goldenObject("researcher-metrics")
    Vector(WNumber("4.0"), WNumber("4e0"), WNumber("4.5"), WString("4"), WNull, WBool(true))
      .foreach { v =>
        assert(
          ResearcherMetrics
            .decode(replacing(base, "publicationCount", v))
            .errs
            .exists(_.path == "publicationCount"),
          v.toString
        )
      }
    assert(
      ResearcherMetrics
        .decode(replacing(base, "publicationCount", WNumber("99999999999999999999")))
        .isLeft
    )
  }

  test(
    "counts are related: distinct coauthors cannot exceed occurrences, weighted degree cannot be below distinct"
  ) {
    assert(metricsWith(4L, weighted = 1L).errs.exists(_.path == "weightedDegree"))
    assert(
      CoauthorEdge
        .create(
          coauthorEdgeId,
          r1,
          r2,
          2020,
          2024,
          0L,
          2021,
          2024,
          Vector(work2021),
          None,
          None,
          policy,
          prov
        )
        .isLeft
    )
    assert(
      CoauthorEdge
        .create(
          coauthorEdgeId,
          r1,
          r2,
          2020,
          2024,
          1L,
          2021,
          2024,
          Vector(work2021, workId),
          None,
          None,
          policy,
          prov
        )
        .isLeft
    )
  }

  test("doubles: NaN, infinities, and negative values are rejected where they make no sense") {
    def withAverage(d: Double) = ResearcherMetrics.create(
      r1,
      4L,
      2L,
      5L,
      d,
      2L,
      Vector(workId),
      3L,
      "component-1",
      3L,
      None,
      None,
      None,
      None,
      2020,
      2024,
      "example-metrics-v0",
      1L,
      prov
    )
    assert(withAverage(0.0).isRight)
    assert(withAverage(Double.NaN).isLeft)
    assert(withAverage(Double.PositiveInfinity).isLeft)
    assert(withAverage(-0.5).isLeft)
    def withBridge(d: Double) = ResearcherMetrics.create(
      r1,
      4L,
      2L,
      5L,
      1.0,
      2L,
      Vector(workId),
      3L,
      "component-1",
      3L,
      None,
      Some(d),
      Some("m"),
      None,
      2020,
      2024,
      "example-metrics-v0",
      1L,
      prov
    )
    assert(withBridge(-2.5).isRight)
    assert(withBridge(Double.NaN).isLeft)
    assert(withBridge(Double.NegativeInfinity).isLeft)
    assert(
      ResearcherMetrics
        .create(
          r1,
          4L,
          2L,
          5L,
          1.0,
          2L,
          Vector(workId),
          3L,
          "component-1",
          3L,
          None,
          Some(0.5),
          None,
          None,
          2020,
          2024,
          "example-metrics-v0",
          1L,
          prov
        )
        .isLeft
    )
    assert(
      ResearcherMetrics
        .create(
          r1,
          4L,
          2L,
          5L,
          1.0,
          2L,
          Vector(workId),
          3L,
          "component-1",
          3L,
          None,
          None,
          Some("m"),
          None,
          2020,
          2024,
          "example-metrics-v0",
          1L,
          prov
        )
        .isLeft
    )
  }

  // ---- decoded and constructed values share one validator ------------------------------------------

  test("a decoded invalid value fails with the same errors as the same value constructed in code") {
    val doc = replacing(goldenObject("publication-team"), "teamSize", WNumber("3"))
    val decoded = PublicationTeam.decode(doc)
    val constructed = PublicationTeam.create(workId, Some(2024), Vector(m0, m1), 3, prov)
    assert(decoded.isLeft)
    assertResult(constructed)(decoded)
  }

  test("the same holds for a nested record: the nested path prefixes the nested errors") {
    val badProv = replacing(goldenObject("provenance"), "policyVersion", WNull)
    val decoded = Venue.decode(replacing(goldenObject("venue"), "provenance", badProv))
    val constructed = Provenance.create(
      "synthetic.fixture-producer",
      prov.sources,
      None,
      runId,
      None,
      None,
      None,
      None
    )
    assertResult(constructed.errs.map(e => ValidationError("provenance." + e.path, e.message)))(
      decoded.errs
    )
  }

  test("a value that fails several rules reports all of them") {
    val r = AuthorshipRecord.create(workId, m0, -1, Some(5), None, None, Some(7.0), prov)
    assertResult(Set("position", "year", "confidence"))(r.errs.map(_.path).toSet)
  }

  test(
    "a null inside a collection or a field is reported as an error and never escapes as an exception"
  ) {
    assert(Provenance.create("p", Vector(null), None, runId, Some("v1"), None, None, None).isLeft)
    assert(PublicationTeam.create(workId, None, null, 0, prov).isLeft)
    assert(AuthorMention.create(null, workId, 0, "n", "n", None, Vector(), Vector(), prov).isLeft)
    assert(
      WorkRecord
        .create(
          workId,
          null,
          "x",
          "t",
          "t",
          None,
          None,
          None,
          None,
          None,
          Vector(),
          Vector(),
          None,
          prov
        )
        .isLeft
    )
  }

  test("no public constructor, apply, or copy can build or change a record without validation") {
    assertDoesNotCompile(
      """Provenance("p", Vector(), None, Samples.runId, None, None, None, None)"""
    )
    assertDoesNotCompile(
      """new Provenance("p", Vector(), None, Samples.runId, None, None, None, None)"""
    )
    assertDoesNotCompile("""Samples.prov.copy(producer = "")""")
    assertDoesNotCompile("""TimeWindow(2024, 2020)""")
    assertDoesNotCompile("""new TimeWindow(2024, 2020)""")
    assertDoesNotCompile("""WorkId("anything")""")
    assertDoesNotCompile("""new RunId("run-x")""")
    assertDoesNotCompile("""Samples.work.copy(title = "")""")
  }

  test(
    "every record's factory returns an Either and the decoder uses the same factory (validator reuse)"
  ) {
    // Each decode error list for an invalid golden edit equals the create error list: shown above for
    // teamSize and pairs. Here: a structurally valid record that violates a cross-field rule.
    val doc = replacing(goldenObject("coauthor-edge"), "representativeWorkIds", WArray(Vector()))
    val decoded = CoauthorEdge.decode(doc)
    val constructed = CoauthorEdge.create(
      coauthorEdgeId,
      r1,
      r2,
      2020,
      2024,
      3L,
      2021,
      2024,
      Vector(),
      None,
      Some(0.75),
      policy,
      Samples.coauthorEdge.provenance
    )
    assertResult(constructed)(decoded)
  }

  // ---- cross-field rules per record ----------------------------------------------------------------

  test("a work's authors must belong to it and be numbered by index") {
    def work(authors: Vector[AuthorMention]) = WorkRecord.create(
      workId,
      SourceType.Dblp,
      "journals/synthetic/Example2024",
      "t",
      "t",
      Some(2024),
      None,
      None,
      None,
      None,
      Vector(),
      authors,
      None,
      prov
    )
    assert(work(Vector(mention0, mention1)).isRight)
    assert(work(Vector(mention1, mention0)).errs.exists(_.path == "authors[0].position"))
    val foreignId = ok(StableIds.workId(SourceType.Dblp, "journals/synthetic/Other"))
    val foreignMention = ok(
      AuthorMention.create(
        ok(StableIds.mentionId(foreignId, 0, "Ada Example")),
        foreignId,
        0,
        "Ada Example",
        "ada example",
        None,
        Vector(),
        Vector(),
        prov
      )
    )
    assert(work(Vector(foreignMention)).errs.exists(_.path == "authors[0].workId"))
  }

  test("a fallback work ID is recomputed from the record, and a work with no year is valid") {
    val fallback =
      ok(StableIds.workIdFallback(SourceType.Dblp, "t", None, Vector("ada example", "bo muller")))
    val mentions = Vector(
      ok(
        AuthorMention.create(
          ok(StableIds.mentionId(fallback, 0, "Ada Example")),
          fallback,
          0,
          "Ada Example",
          "ada example",
          None,
          Vector(),
          Vector(),
          prov
        )
      ),
      ok(
        AuthorMention.create(
          ok(StableIds.mentionId(fallback, 1, "Bo Müller")),
          fallback,
          1,
          "Bo Müller",
          "bo muller",
          None,
          Vector(),
          Vector(),
          prov
        )
      )
    )
    assert(
      WorkRecord
        .create(
          fallback,
          SourceType.Dblp,
          "no-authoritative-id",
          "t",
          "t",
          None,
          None,
          None,
          None,
          None,
          Vector(),
          mentions,
          None,
          prov
        )
        .isRight
    )
    assert(
      WorkRecord
        .create(
          fallback,
          SourceType.Dblp,
          "no-authoritative-id",
          "t",
          "t",
          Some(2020),
          None,
          None,
          None,
          None,
          Vector(),
          mentions,
          None,
          prov
        )
        .isLeft
    )
  }

  test("a publication team's size equals its mention count, and a solo work is valid") {
    assert(PublicationTeam.create(workId, None, Vector(m0), 1, prov).isRight)
    assert(
      PublicationTeam
        .create(workId, None, Vector(m0, m1), 1, prov)
        .errs
        .exists(_.path == "teamSize")
    )
    assert(PublicationTeam.create(workId, None, Vector(m0, m0), 2, prov).isLeft)
  }

  test("a pair candidate needs distinct positions inside the team") {
    assert(CoauthorPairCandidate.create(m0, m1, workId, None, 1, 0, 2, prov).isRight)
    assert(CoauthorPairCandidate.create(m0, m1, workId, None, 1, 1, 2, prov).isLeft)
    assert(CoauthorPairCandidate.create(m0, m1, workId, None, 0, 2, 2, prov).isLeft)
    assert(CoauthorPairCandidate.create(m0, m1, workId, None, 0, 1, 1, prov).isLeft)
  }

  test(
    "a match decision links kinds that fit, and keeps its run, policy, model, and time consistent"
  ) {
    def d(
        kindA: NodeClass,
        kindB: NodeClass,
        a: String,
        b: String,
        modelVersion: Option[String] = None,
        promptVersion: Option[String] = None,
        at: String = "2026-01-02T03:04:05Z",
        run: RunId = runId,
        provenance: Provenance = prov,
        outcome: MatchOutcome = MatchOutcome.Accepted,
        features: Map[String, Double] = Map()
    ) =
      MatchDecision.create(
        ok(StableIds.matchDecisionId(a, b, policy, run)),
        kindA,
        kindB,
        a,
        b,
        features,
        Vector(),
        outcome,
        0.5,
        Vector("r"),
        policy,
        modelVersion,
        promptVersion,
        at,
        run,
        provenance
      )
    assert(d(NodeClass.AuthorMention, NodeClass.Researcher, m1.value, r2.value).isRight)
    assert(d(NodeClass.Researcher, NodeClass.Researcher, r1.value, r2.value).isRight)
    assert(d(NodeClass.Work, NodeClass.Work, workId.value, work2021.value).isRight)
    assert(
      d(NodeClass.Researcher, NodeClass.AuthorMention, r1.value, m1.value).errs
        .exists(_.path == "targetKind")
    )
    assert(d(NodeClass.TextChunk, NodeClass.TextChunk, chunkId.value, chunkId.value).isLeft)
    assert(d(NodeClass.AuthorMention, NodeClass.Researcher, r2.value, m1.value).isLeft)
    assert(
      d(NodeClass.Researcher, NodeClass.Researcher, r1.value, r1.value).errs
        .exists(_.message.contains("two different records"))
    )
    assert(
      d(
        NodeClass.AuthorMention,
        NodeClass.Researcher,
        m1.value,
        r2.value,
        promptVersion = Some("p1")
      ).errs.exists(_.path == "promptVersion")
    )
    assert(
      d(
        NodeClass.AuthorMention,
        NodeClass.Researcher,
        m1.value,
        r2.value,
        modelVersion = Some("m1"),
        promptVersion = Some("p1")
      ).isRight
    )
    Vector(
      "2026-01-02",
      "2026-01-02T03:04:05",
      "2026-01-02 03:04:05Z",
      "2026-01-02T03:04:05+00:00",
      "2026-13-02T03:04:05Z",
      "2026-02-30T03:04:05Z",
      "",
      "yesterday"
    ).foreach { at =>
      assert(
        d(NodeClass.AuthorMention, NodeClass.Researcher, m1.value, r2.value, at = at).errs
          .exists(_.path == "decidedAt"),
        at
      )
    }
    assert(
      d(
        NodeClass.AuthorMention,
        NodeClass.Researcher,
        m1.value,
        r2.value,
        at = "2026-01-02T03:04:05.123Z"
      ).isRight
    )
    val otherRun = ok(RunId.parse("run-ffffffffffffffffffffffffffffffff"))
    assert(
      d(NodeClass.AuthorMention, NodeClass.Researcher, m1.value, r2.value, run = otherRun).errs
        .exists(_.path == "runId")
    )
    assert(
      d(
        NodeClass.AuthorMention,
        NodeClass.Researcher,
        m1.value,
        r2.value,
        features = Map("f" -> Double.NaN)
      ).isLeft
    )
    assert(
      d(
        NodeClass.AuthorMention,
        NodeClass.Researcher,
        m1.value,
        r2.value,
        outcome = MatchOutcome.Conflict
      ).isRight
    )
    assert(
      d(
        NodeClass.AuthorMention,
        NodeClass.Researcher,
        m1.value,
        r2.value,
        outcome = MatchOutcome.Unresolved
      ).isRight
    )
    val noPolicy = provenance(policyVersion = None, modelVersion = Some("m1"))
    assert(
      d(
        NodeClass.AuthorMention,
        NodeClass.Researcher,
        m1.value,
        r2.value,
        provenance = noPolicy
      ).errs.exists(_.path == "policyVersion")
    )
  }

  test("a graph node's ID must belong to its class") {
    assert(GraphNode.create(r1.value, NodeClass.Researcher, None, Map(), prov).isRight)
    assert(GraphNode.create(workId.value, NodeClass.Work, None, Map(), prov).isRight)
    assert(GraphNode.create(m0.value, NodeClass.AuthorMention, None, Map(), prov).isRight)
    assert(GraphNode.create(chunkId.value, NodeClass.TextChunk, None, Map(), prov).isRight)
    assert(
      GraphNode
        .create(
          ok(StableIds.datasetSnapshotNodeId(SourceType.Dblp, "s1")),
          NodeClass.DatasetSnapshot,
          None,
          Map(),
          prov
        )
        .isRight
    )
    assert(GraphNode.create(workId.value, NodeClass.Researcher, None, Map(), prov).isLeft)
    assert(GraphNode.create(r1.value, NodeClass.Work, None, Map(), prov).isLeft)
    assert(GraphNode.create(r1.value, NodeClass.DatasetSnapshot, None, Map(), prov).isLeft)
    assert(GraphNode.create(r1.value, NodeClass.Researcher, None, Map("" -> "x"), prov).isLeft)
    assert(GraphNode.create(r1.value, NodeClass.Researcher, None, Map("k" -> " "), prov).isLeft)
  }

  test("a COAUTHORED_WITH graph edge needs its window and count properties, and consistent years") {
    def build(props: Map[String, String]) = GraphEdge.create(
      edge.edgeId,
      edge.fromId,
      edge.edgeClass,
      edge.toId,
      policy,
      edge.sourceEvidence,
      props,
      prov
    )
    assert(build(edge.properties).isRight)
    GraphEdge.CoauthorRequiredProperties.foreach { k =>
      assert(build(edge.properties - k).errs.exists(_.path == "properties." + k), k)
    }
    assert(build(edge.properties.updated("jointPublicationCount", "0")).isLeft)
    assert(build(edge.properties.updated("jointPublicationCount", "03")).isLeft)
    assert(build(edge.properties.updated("jointPublicationCount", "three")).isLeft)
    assert(build(edge.properties.updated("firstCollaborationYear", "2019")).isLeft)
    assert(build(edge.properties.updated("lastCollaborationYear", "2025")).isLeft)
    assert(build(edge.properties.updated("windowStartYear", "2025")).isLeft)
    assert(build(edge.properties.updated("windowStartYear", "999")).isLeft)
    val withMention = GraphEdge.create(
      edge.edgeId,
      m0.value,
      EdgeClass.CoauthoredWith,
      m1.value,
      policy,
      edge.sourceEvidence,
      edge.properties,
      prov
    )
    assert(withMention.isLeft)
    val badEvidence = GraphEdge.create(
      edge.edgeId,
      edge.fromId,
      edge.edgeClass,
      edge.toId,
      policy,
      "sev1:" + hex32,
      edge.properties,
      prov
    )
    assert(badEvidence.errs.exists(_.path == "sourceEvidence"))
  }

  test(
    "a directed graph edge carries a sev1 digest as its source evidence, and needs no window properties"
  ) {
    val evidence = ok(StableIds.sourceEvidenceDigest(Vector(workId.value)))
    val id = ok(StableIds.graphEdgeId(EdgeClass.Authored, m0.value, workId.value, policy, evidence))
    assert(
      GraphEdge
        .create(id, m0.value, EdgeClass.Authored, workId.value, policy, evidence, Map(), prov)
        .isRight
    )
    assert(
      GraphEdge
        .create(
          id,
          m0.value,
          EdgeClass.Authored,
          workId.value,
          policy,
          coauthorEdgeId.value,
          Map(),
          prov
        )
        .isLeft
    )
    assert(
      GraphEdge
        .create(id, m0.value, EdgeClass.Authored, m0.value, policy, evidence, Map(), prov)
        .isLeft
    )
  }

  test("evidence: text must match its hash, and the type decides which reference is required") {
    def item(
        t: EvidenceType,
        workId: Option[WorkId],
        chunk: Option[ChunkId],
        path: Option[Vector[String]],
        text: Option[String],
        textHash: Option[String]
    ) = {
      val p = provenance(textHash = textHash)
      EvidenceItem.create(
        ok(StableIds.evidenceId(t, "subject-1", "payload-1", Some(runId), textHash)),
        t,
        "subject-1",
        "payload-1",
        workId,
        "synthetic://x",
        chunk,
        path,
        0.5,
        text,
        p
      )
    }
    assert(item(EvidenceType.Metric, None, None, None, None, None).isRight)
    assert(
      item(
        EvidenceType.TextChunk,
        None,
        Some(chunkId),
        None,
        Some("hello"),
        Some(IdHash.textHash("hello"))
      ).isRight
    )
    assert(
      item(
        EvidenceType.TextChunk,
        None,
        Some(chunkId),
        None,
        Some("hello"),
        Some(IdHash.textHash("other"))
      ).errs.exists(_.path == "provenance.textHash")
    )
    assert(
      item(EvidenceType.TextChunk, None, Some(chunkId), None, Some("hello"), None).errs
        .exists(_.path == "provenance.textHash")
    )
    assert(
      item(EvidenceType.TextChunk, None, None, None, None, None).errs.exists(_.path == "chunkId")
    )
    assert(
      item(EvidenceType.GraphPath, None, None, None, None, None).errs.exists(_.path == "graphPath")
    )
    assert(
      item(EvidenceType.GraphPath, None, None, Some(Vector(r1.value, r2.value)), None, None).isRight
    )
    assert(item(EvidenceType.GraphPath, None, None, Some(Vector()), None, None).isLeft)
    assert(
      item(EvidenceType.WorkRecord, None, None, None, None, None).errs.exists(_.path == "workId")
    )
    assert(item(EvidenceType.WorkRecord, Some(workId), None, None, None, None).isRight)
  }

  test("evidence: a score must be finite, and a source URI needs a scheme") {
    def item(score: Double, uri: String) = EvidenceItem.create(
      metricEvidence.evidenceId,
      EvidenceType.Metric,
      metricEvidence.subjectId,
      metricEvidence.payloadRef,
      None,
      uri,
      None,
      None,
      score,
      None,
      prov
    )
    assert(item(-3.5, "synthetic://x").isRight)
    assert(item(Double.NaN, "synthetic://x").isLeft)
    assert(item(Double.PositiveInfinity, "synthetic://x").isLeft)
    assert(item(1.0, "no-scheme").errs.exists(_.path == "sourceUri"))
    assert(item(1.0, "has space://x").isLeft)
    assert(item(1.0, "").isLeft)
  }

  test("a bundle keeps deterministic and semantic evidence apart and its ID matches its contents") {
    val a = metricEvidence.evidenceId
    val b = textEvidence.evidenceId
    def bundleOf(det: Vector[EvidenceId], sem: Vector[EvidenceId], id: EvidenceBundleId) =
      EvidenceBundle.create(id, queryId, Vector(r1), det, sem, None, None, prov)
    assert(
      bundleOf(Vector(a), Vector(b), ok(StableIds.evidenceBundleId(queryId, Vector(a, b)))).isRight
    )
    assert(
      bundleOf(Vector(a), Vector(a), ok(StableIds.evidenceBundleId(queryId, Vector(a, a)))).errs
        .exists(_.path == "semanticEvidenceIds")
    )
    assert(
      bundleOf(Vector(a), Vector(b), ok(StableIds.evidenceBundleId(queryId, Vector(a)))).errs
        .exists(_.path == "bundleId")
    )
    assert(bundleOf(Vector(), Vector(), ok(StableIds.evidenceBundleId(queryId, Vector()))).isRight)
  }

  test("a query plan has operations and the inputs they need, and no free-text field") {
    def plan(
        ops: Vector[QueryOperation],
        metric: Option[CollaborationMetric] = None,
        topics: Vector[String] = Vector(),
        venues: Vector[String] = Vector(),
        institutions: Vector[String] = Vector(),
        window: Option[TimeWindow] = None,
        limit: Option[Int] = None
    ) =
      QueryPlan.create(
        queryId,
        ops,
        Vector(),
        Vector(),
        window,
        topics,
        venues,
        institutions,
        metric,
        limit,
        queryProvenance
      )
    assert(plan(Vector(QueryOperation.DirectCoauthors)).isRight)
    assert(plan(Vector()).errs.exists(_.path == "operations"))
    assert(plan(Vector(QueryOperation.DirectCoauthors, QueryOperation.DirectCoauthors)).isLeft)
    assert(plan(Vector(QueryOperation.ResearcherRanking)).errs.exists(_.path == "rankingMetric"))
    assert(
      plan(
        Vector(QueryOperation.ResearcherRanking),
        metric = Some(CollaborationMetric.Coreness)
      ).isRight
    )
    assert(plan(Vector(QueryOperation.TopicFilter)).errs.exists(_.path == "topics"))
    assert(plan(Vector(QueryOperation.TopicFilter), topics = Vector("t")).isRight)
    assert(plan(Vector(QueryOperation.VenueFilter)).isLeft)
    assert(plan(Vector(QueryOperation.InstitutionFilter)).isLeft)
    assert(plan(Vector(QueryOperation.TemporalComparison)).errs.exists(_.path == "window"))
    assert(plan(Vector(QueryOperation.TemporalComparison), window = Some(window)).isRight)
    assert(plan(Vector(QueryOperation.DirectCoauthors), limit = Some(0)).isLeft)
    assert(plan(Vector(QueryOperation.DirectCoauthors), limit = Some(1)).isRight)
    val fieldNames = classOf[QueryPlan].getDeclaredFields.map(_.getName).toSet
    assert(!fieldNames.exists(n => n == "question" || n == "query" || n == "text" || n == "prompt"))
  }

  test(
    "claims: a final status, evidence for every status but UNSUPPORTED, and uncertainty where it is partial"
  ) {
    def claim(status: VerificationStatus, ev: Vector[EvidenceId], uncertainty: Option[String]) =
      AnswerClaim.create("c1", "text", ev, status, uncertainty, None, queryProvenance)
    val e1 = Vector(metricEvidence.evidenceId)
    assert(claim(VerificationStatus.Verified, e1, None).isRight)
    assert(claim(VerificationStatus.Verified, Vector(), None).errs.exists(_.path == "evidenceIds"))
    assert(claim(VerificationStatus.Unsupported, Vector(), None).isRight)
    assert(
      claim(VerificationStatus.PartiallySupported, e1, None).errs.exists(_.path == "uncertainty")
    )
    assert(
      claim(VerificationStatus.PartiallySupported, e1, Some("only two of three works")).isRight
    )
    assert(claim(VerificationStatus.Conflicting, e1, None).isLeft)
    assert(claim(VerificationStatus.Conflicting, e1, Some("sources disagree")).isRight)
    assert(claim(VerificationStatus.Verified, e1 ++ e1, None).isLeft)
    assert(claim(VerificationStatus.Verified, e1, Some("  ")).isLeft)
  }

  test(
    "an answer: abstention is empty, a non-abstention has a claim, and the hash matches the content"
  ) {
    def answer(
        abstained: Boolean,
        researchers: Vector[ResearcherAnswer],
        claims: Vector[AnswerClaim],
        hash: Option[String] = None
    ) =
      AnswerResponse.create(
        queryId,
        bundle.bundleId,
        "summary",
        researchers,
        claims,
        abstained,
        hash.getOrElse(StableIds.answerHash(queryId, "summary", abstained, claims)),
        queryProvenance
      )
    assert(answer(true, Vector(), Vector()).isRight)
    assert(answer(true, Vector(), Vector(claim)).errs.exists(_.path == "abstained"))
    assert(answer(true, Vector(researcherAnswer), Vector()).errs.exists(_.path == "abstained"))
    assert(answer(false, Vector(), Vector()).errs.exists(_.path == "claims"))
    assert(answer(false, Vector(researcherAnswer), Vector(claim)).isRight)
    assert(
      answer(false, Vector(), Vector(claim), Some(IdHash.textHash("other"))).errs
        .exists(_.path == "answerHash")
    )
    assert(answer(false, Vector(), Vector(claim, claim)).errs.exists(_.path == "claims"))
    assert(answer(false, Vector(), Vector(claim), Some("sha256:nothex")).isLeft)
  }

  test("an answer hash changes when the summary, a claim's text, or its evidence changes") {
    val base = StableIds.answerHash(queryId, summary, false, Vector(claim))
    assert(base != StableIds.answerHash(queryId, summary + ".", false, Vector(claim)))
    assert(base != StableIds.answerHash(queryId, summary, true, Vector(claim)))
    val other = ok(
      AnswerClaim.create(
        claim.claimId,
        claim.text + "!",
        claim.evidenceIds,
        claim.verificationStatus,
        None,
        claim.window,
        claim.provenance
      )
    )
    assert(base != StableIds.answerHash(queryId, summary, false, Vector(other)))
    val moved = ok(
      AnswerClaim.create(
        claim.claimId,
        claim.text,
        Vector(textEvidence.evidenceId),
        claim.verificationStatus,
        None,
        claim.window,
        claim.provenance
      )
    )
    assert(base != StableIds.answerHash(queryId, summary, false, Vector(moved)))
  }

  test("a researcher answer ranks from 1 and holds a finite value") {
    def ra(rank: Int, value: Double) = ResearcherAnswer.create(
      r1,
      "Ada",
      rank,
      CollaborationMetric.PublicationCount,
      value,
      None,
      Vector()
    )
    assert(ra(1, 0.0).isRight)
    assert(ra(0, 1.0).errs.exists(_.path == "rank"))
    assert(ra(1, Double.NaN).isLeft)
    assert(ra(1, Double.NegativeInfinity).isLeft)
  }

  test("an author mention cannot hide a blank name, and a work needs a title") {
    assert(AuthorMention.create(m0, workId, 0, " ", "x", None, Vector(), Vector(), prov).isLeft)
    assert(
      AuthorMention.create(m0, workId, 0, "Ada Example", "", None, Vector(), Vector(), prov).isLeft
    )
    assert(
      AuthorMention
        .create(m0, workId, 0, "Ada Example", "ada example", Some(""), Vector(), Vector(), prov)
        .isLeft
    )
    assert(
      AuthorMention
        .create(m0, workId, 0, "Ada Example", "ada example", None, Vector("a b"), Vector(), prov)
        .isLeft
    )
    assert(
      WorkRecord
        .create(
          workId,
          SourceType.Dblp,
          "journals/synthetic/Example2024",
          " ",
          "t",
          None,
          None,
          None,
          None,
          None,
          Vector(),
          Vector(),
          None,
          prov
        )
        .isLeft
    )
  }

  test("venue, institution, and topic need names, and external IDs cannot repeat") {
    val x = ok(ExternalId.create("issn", "0000-0000"))
    assert(Venue.create(venueId, "", "n", None, Vector(), prov).isLeft)
    assert(Venue.create(venueId, "n", "n", None, Vector(x, x), prov).isLeft)
    assert(
      Institution.create(ok(InstitutionId.parse("ror:a")), "n", " ", None, Vector(), prov).isLeft
    )
    assert(Topic.create(ok(TopicId.parse("openalex:T1")), "n", "n", Vector(), prov).isRight)
    assert(Topic.create(ok(TopicId.parse("openalex:T1")), "", "n", Vector(), prov).isLeft)
  }

  test(
    "external IDs: ORCID is validated, other namespaces are opaque tokens, reserved prefixes are refused"
  ) {
    assert(ExternalId.create("orcid", "0000-0002-1825-0097").isRight)
    assert(ExternalId.create("orcid", "0000-0002-1825-0098").isLeft)
    assert(ExternalId.create("openalex", "A5016346717").isRight)
    assert(ExternalId.create("openalex", "A 1").isLeft)
    assert(ExternalId.create("ORCID", "x").isLeft)
    assert(ExternalId.create("", "x").isLeft)
    assert(ExternalId.create("scr1", "x").isLeft)
    assert(ExternalId.create("doi", "10.1234/example").isRight)
  }

  test("source references: a source, a snapshot token, and a record token") {
    assert(SourceRef.create(SourceType.Dblp, "s", "r").isRight)
    assert(SourceRef.create(SourceType.Dblp, "", "r").isLeft)
    assert(SourceRef.create(SourceType.Dblp, "s", "a b").isLeft)
    assert(SourceRef.create(null, "s", "r").isLeft)
  }
}

private object DomainContractsSpecSupport {

  /** The golden files of the 19 records that carry a provenance (all but Provenance itself). */
  val recordsWithProvenance: Vector[String] = Vector(
    "work",
    "author-mention",
    "canonical-researcher",
    "authorship",
    "publication-team",
    "coauthor-pair-candidate",
    "coauthor-edge",
    "researcher-metrics",
    "venue",
    "institution",
    "topic",
    "match-decision",
    "graph-node",
    "graph-edge",
    "evidence-item",
    "evidence-bundle",
    "query-plan",
    "answer-claim",
    "answer-response"
  )

  private val codecs: Map[String, WireCodec[_]] = Map(
    "work" -> WorkRecord,
    "author-mention" -> AuthorMention,
    "canonical-researcher" -> CanonicalResearcher,
    "authorship" -> AuthorshipRecord,
    "publication-team" -> PublicationTeam,
    "coauthor-pair-candidate" -> CoauthorPairCandidate,
    "coauthor-edge" -> CoauthorEdge,
    "researcher-metrics" -> ResearcherMetrics,
    "venue" -> Venue,
    "institution" -> Institution,
    "topic" -> Topic,
    "match-decision" -> MatchDecision,
    "graph-node" -> GraphNode,
    "graph-edge" -> GraphEdge,
    "evidence-item" -> EvidenceItem,
    "evidence-bundle" -> EvidenceBundle,
    "query-plan" -> QueryPlan,
    "answer-claim" -> AnswerClaim,
    "answer-response" -> AnswerResponse
  )

  def decodeWithout(file: String, key: String): Either[Vector[ValidationError], Any] =
    codecs(file).decode(without(Fixtures.goldenObject(file), key))
}
