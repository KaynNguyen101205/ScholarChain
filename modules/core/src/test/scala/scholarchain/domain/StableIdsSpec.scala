package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import Fixtures.{ok, resource}
import Samples._
import scholarchain.domain.WireValue._

class StableIdsSpec extends AnyFunSuite {

  private case class Vec(
      name: String,
      tag: String,
      version: String,
      fields: Vector[String],
      preimage: String,
      preimageHex: String,
      sha256: String,
      id: String
  )

  private def str(v: WireValue): String = v match {
    case WString(s) => s; case other => fail("not a string: " + other)
  }

  private val vectors: Vector[Vec] = {
    val root = Fixtures.parse(resource("domain/id-vectors.synthetic.json")).asInstanceOf[WObject]
    Fixtures.field(root, "vectors").asInstanceOf[WArray].items.map { item =>
      val o = item.asInstanceOf[WObject]
      def f(k: String) = Fixtures.field(o, k)
      Vec(
        str(f("name")),
        str(f("tag")),
        str(f("schemaVersion")),
        f("fields").asInstanceOf[WArray].items.map(str),
        str(f("preimage")),
        str(f("preimageHex")),
        str(f("sha256")),
        str(f("id"))
      )
    }
  }

  private def vector(name: String): Vec =
    vectors.find(_.name == name).getOrElse(fail("no vector " + name))

  private def hex(bytes: Array[Byte]): String = IdHash.hex(bytes)

  test("there is a golden vector for every formula") {
    assertResult(20)(vectors.size)
    assertResult(vectors.size)(vectors.map(_.name).distinct.size)
  }

  vectors.foreach { v =>
    test(
      "vector " + v.name + ": preimage bytes, SHA-256, and ID match the independent computation"
    ) {
      val pre = IdHash.preimage(v.tag, v.version, v.fields)
      assertResult(v.preimageHex)(hex(pre))
      assertResult(v.preimage)(new String(pre, "UTF-8"))
      assertResult(v.sha256)(hex(IdHash.sha256(pre)))
      assertResult(v.id)(v.id.takeWhile(_ != ':') + ":" + IdHash.digest128(pre))
      assertResult(v.id)(IdHash.id(v.id.takeWhile(_ != ':'), v.tag, v.version, v.fields))
    }
  }

  test("the worked example in the contract is the coauthor-edge framing") {
    val v = vector("coauthor-edge")
    assert(
      v.preimage.startsWith("26:scholarchain.coauthor-edge,2:v1,25:orcid:0000-0002-1825-0097,")
    )
    assert(v.preimage.endsWith("4:2020,4:2024,17:example-policy-v0,"))
  }

  test("typed constructors reproduce each vector") {
    assertResult(vector("work-fallback").id)(
      ok(
        StableIds.workIdFallback(
          SourceType.Dblp,
          "a synthetic study of collaboration",
          Some(2024),
          Vector("ada example", "bo muller")
        )
      ).value
    )
    assertResult(vector("work-fallback-no-year").id)(
      ok(
        StableIds.workIdFallback(SourceType.OpenAlex, "untitled synthetic work", None, Vector())
      ).value
    )
    assertResult(vector("mention").id)(m0.value)
    assertResult(vector("mention-multibyte").id)(m1.value)
    assertResult(vector("researcher-anchor").id)(r2.value)
    assertResult(vector("coauthor-edge").id)(coauthorEdgeId.value)
    assertResult(vector("graph-edge-coauthor").id)(
      ok(
        StableIds.graphEdgeId(
          EdgeClass.CoauthoredWith,
          r1.value,
          r2.value,
          policy,
          coauthorEdgeId.value
        )
      ).value
    )
    assertResult(vector("graph-edge-authored").id)(
      ok(
        StableIds.graphEdgeId(
          EdgeClass.Authored,
          m0.value,
          workId.value,
          policy,
          "sev1:" + "0" * 32
        )
      ).value
    )
    assertResult(vector("source-evidence").id)(
      ok(StableIds.sourceEvidenceDigest(Vector(workId.value, work2021.value)))
    )
    assertResult(vector("chunk").id)(chunkId.value)
    assertResult(vector("chunk-ordinal-zero").id)(
      ok(
        StableIds.chunkId(workId.value, "synthetic-snapshot-1", "abstract", Some(0), excerptHash)
      ).value
    )
    assertResult(vector("evidence-text").id)(textEvidence.evidenceId.value)
    assertResult(vector("evidence-metric").id)(metricEvidence.evidenceId.value)
    assertResult(vector("evidence-bundle").id)(bundle.bundleId.value)
    assertResult(vector("match-decision").id)(decision.decisionId.value)
    assertResult(vector("venue-name").id)(
      ok(StableIds.venueIdFromName(SourceType.Dblp, "journal of synthetic examples")).value
    )
    assertResult(vector("institution-name").id)(
      ok(StableIds.institutionIdFromName(SourceType.OpenAlex, "synthetic university")).value
    )
    assertResult(vector("topic-name").id)(
      ok(StableIds.topicIdFromName(SourceType.OpenAlex, "synthetic collaboration")).value
    )
    assertResult(vector("dataset-snapshot").id)(
      ok(StableIds.datasetSnapshotNodeId(SourceType.Dblp, "synthetic-snapshot-1"))
    )
    assertResult(vector("multibyte-field-framing").id)(
      ok(StableIds.workIdFallback(SourceType.Dblp, "～😀", Some(2020), Vector())).value
    )
  }

  test("the text hash and answer hash match the independent computation") {
    val root = Fixtures.parse(resource("domain/id-vectors.synthetic.json")).asInstanceOf[WObject]
    val extra = Fixtures.field(root, "extra").asInstanceOf[WObject]
    assertResult(str(Fixtures.field(extra, "textHash")))(excerptHash)
    assertResult(str(Fixtures.field(extra, "answerHash")))(answer.answerHash)
    assert(excerptHash.matches("sha256:[0-9a-f]{64}"))
  }

  test("framing is unambiguous: the same characters split differently give different preimages") {
    val a = IdHash.preimage("t", "v1", Vector("ab", "c"))
    val b = IdHash.preimage("t", "v1", Vector("a", "bc"))
    val c = IdHash.preimage("t", "v1", Vector("abc"))
    assert(hex(a) != hex(b))
    assert(hex(a) != hex(c))
    assert(hex(b) != hex(c))
  }

  test("a delimiter inside a field cannot forge a boundary") {
    val forged = IdHash.preimage("t", "v1", Vector("a,1:b"))
    val honest = IdHash.preimage("t", "v1", Vector("a", "b"))
    assert(hex(forged) != hex(honest))
  }

  test("an absent optional field is the zero-length field, and ordinal 0 differs from absent") {
    assertResult("0:,")(new String(IdHash.field(""), "UTF-8"))
    assertResult("1:0,")(new String(IdHash.field("0"), "UTF-8"))
    assert(vector("chunk").id != vector("chunk-ordinal-zero").id)
  }

  test("field length counts UTF-8 bytes, not characters") {
    assertResult("7:～😀,")(new String(IdHash.field("～😀"), "UTF-8"))
    assertResult(10)(IdHash.field("\uff5e\ud83d\ude00").length)
  }

  test("a string with an unpaired surrogate cannot be hashed or compared") {
    intercept[IllegalArgumentException](IdHash.field("\ud800"))
    intercept[IllegalArgumentException](UnsignedUtf8.compare("\ud800", "a"))
    assert(StableIds.workIdFallback(SourceType.Dblp, "bad\ud800", None, Vector()).isLeft)
  }

  test("IDs are deterministic: the same inputs give the same ID on every call") {
    val first = ok(StableIds.mentionId(workId, 3, "Ada Example"))
    assertResult(first)(ok(StableIds.mentionId(workId, 3, "Ada Example")))
    assert(first != ok(StableIds.mentionId(workId, 4, "Ada Example")))
    assert(first != ok(StableIds.mentionId(workId, 3, "Ada Examplf")))
    assert(first != ok(StableIds.mentionId(work2021, 3, "Ada Example")))
  }

  test("a changed window or policy version changes the coauthor edge ID") {
    val base = coauthorEdgeId
    assert(base != ok(StableIds.coauthorEdgeId(r1, r2, ok(TimeWindow.create(2020, 2025)), policy)))
    assert(base != ok(StableIds.coauthorEdgeId(r1, r2, ok(TimeWindow.create(2019, 2024)), policy)))
    assert(base != ok(StableIds.coauthorEdgeId(r1, r2, window, "example-policy-v1")))
  }

  test(
    "endpoint swap: reversed endpoints are rejected, and canonicalizing first gives one ID for both orders"
  ) {
    assert(StableIds.coauthorEdgeId(r2, r1, window, policy).isLeft)
    assert(StableIds.coauthorEdgeId(r1, r1, window, policy).isLeft)
    val forward = ok(PairOrder.canonicalizeIds(r1, r2))
    val backward = ok(PairOrder.canonicalizeIds(r2, r1))
    assertResult(forward)(backward)
    assertResult((r1, r2))(forward)
    assertResult(coauthorEdgeId)(
      ok(StableIds.coauthorEdgeId(backward._1, backward._2, window, policy))
    )
  }

  test(
    "an undirected graph edge needs canonical endpoints, and a directed one keeps its direction"
  ) {
    assert(
      StableIds
        .graphEdgeId(EdgeClass.CoauthoredWith, r2.value, r1.value, policy, coauthorEdgeId.value)
        .isLeft
    )
    assert(
      StableIds
        .graphEdgeId(EdgeClass.CoauthoredWith, r1.value, r1.value, policy, coauthorEdgeId.value)
        .isLeft
    )
    val forward = ok(
      StableIds.graphEdgeId(EdgeClass.Authored, m0.value, workId.value, policy, "sev1:" + "0" * 32)
    )
    val toward =
      StableIds.graphEdgeId(EdgeClass.Authored, workId.value, m0.value, policy, "sev1:" + "0" * 32)
    assert(toward.isRight)
    assert(ok(toward) != forward)
  }

  test("the graph edge ID depends on the class, the policy version, and the source evidence") {
    val base = ok(
      StableIds.graphEdgeId(EdgeClass.Authored, m0.value, workId.value, policy, "sev1:" + "0" * 32)
    )
    assert(
      base != ok(
        StableIds.graphEdgeId(
          EdgeClass.DerivedFrom,
          m0.value,
          workId.value,
          policy,
          "sev1:" + "0" * 32
        )
      )
    )
    assert(
      base != ok(
        StableIds.graphEdgeId(
          EdgeClass.Authored,
          m0.value,
          workId.value,
          "example-policy-v1",
          "sev1:" + "0" * 32
        )
      )
    )
    assert(
      base != ok(
        StableIds.graphEdgeId(
          EdgeClass.Authored,
          m0.value,
          workId.value,
          policy,
          "sev1:" + "1" * 32
        )
      )
    )
  }

  test("the source evidence digest ignores order and duplicates, and rejects an empty list") {
    val a = ok(StableIds.sourceEvidenceDigest(Vector(workId.value, work2021.value)))
    assertResult(a)(
      ok(StableIds.sourceEvidenceDigest(Vector(work2021.value, workId.value, workId.value)))
    )
    assert(StableIds.sourceEvidenceDigest(Vector()).isLeft)
  }

  test("evidence IDs ignore the query and the score, and bundle IDs ignore the order of evidence") {
    val a = ok(
      StableIds.evidenceBundleId(
        queryId,
        Vector(textEvidence.evidenceId, metricEvidence.evidenceId)
      )
    )
    val b = ok(
      StableIds.evidenceBundleId(
        queryId,
        Vector(metricEvidence.evidenceId, textEvidence.evidenceId)
      )
    )
    assertResult(a)(b)
    val other = ok(QueryId.parse("qry-fedcba9876543210"))
    assert(
      a != ok(
        StableIds.evidenceBundleId(
          other,
          Vector(textEvidence.evidenceId, metricEvidence.evidenceId)
        )
      )
    )
    val rescored = ok(
      EvidenceItem.create(
        textEvidence.evidenceId,
        textEvidence.evidenceType,
        textEvidence.subjectId,
        textEvidence.payloadRef,
        textEvidence.workId,
        textEvidence.sourceUri,
        textEvidence.chunkId,
        textEvidence.graphPath,
        0.1,
        textEvidence.text,
        textEvidence.provenance
      )
    )
    assertResult(textEvidence.evidenceId)(rescored.evidenceId)
  }

  test(
    "a work ID is the source namespace and the source record ID, and only datasets have a namespace"
  ) {
    assertResult("dblp:journals/synthetic/Example2024")(workId.value)
    assertResult("semantic_scholar:abc123")(
      ok(StableIds.workId(SourceType.SemanticScholar, "abc123")).value
    )
    assert(StableIds.workId(SourceType.UserQuery, "x").isLeft)
    assert(StableIds.workId(SourceType.ScholarchainDerived, "x").isLeft)
    assert(StableIds.workId(SourceType.Dblp, "has space").isLeft)
    assert(StableIds.workId(SourceType.Dblp, "").isLeft)
  }

  test("a fallback work ID depends on the source, title, year, and author sequence") {
    val base = ok(StableIds.workIdFallback(SourceType.Dblp, "t", Some(2020), Vector("a", "b")))
    assert(base.value.startsWith("scw1:"))
    assert(
      base != ok(StableIds.workIdFallback(SourceType.OpenAlex, "t", Some(2020), Vector("a", "b")))
    )
    assert(base != ok(StableIds.workIdFallback(SourceType.Dblp, "u", Some(2020), Vector("a", "b"))))
    assert(base != ok(StableIds.workIdFallback(SourceType.Dblp, "t", Some(2021), Vector("a", "b"))))
    assert(base != ok(StableIds.workIdFallback(SourceType.Dblp, "t", None, Vector("a", "b"))))
    assert(base != ok(StableIds.workIdFallback(SourceType.Dblp, "t", Some(2020), Vector("b", "a"))))
    assert(
      base != ok(StableIds.workIdFallback(SourceType.Dblp, "t", Some(2020), Vector("a", "b", "c")))
    )
    assert(StableIds.workIdFallback(SourceType.Dblp, "t", Some(2020), Vector("a", "")).isLeft)
  }

  // ---- researcher identity ----------------------------------------------------------------------

  test("a researcher with a validated ORCID iD is identified by it") {
    assertResult("orcid:0000-0002-1825-0097")(r1.value)
    assert(StableIds.researcherIdFromOrcid("0000-0002-1825-0098").isLeft)
  }

  test("the external-ID precedence is ORCID, then OpenAlex") {
    assertResult(Vector("orcid", "openalex"))(ExternalId.canonicalPrecedence)
    val orcid = ok(ExternalId.orcid(adaOrcid))
    val openalex = ok(ExternalId.create("openalex", "A5016346717"))
    assertResult(r1)(ok(StableIds.researcherIdFromExternalIds(Vector(openalex, orcid))))
    assertResult(r1)(ok(StableIds.researcherIdFromExternalIds(Vector(orcid, openalex))))
  }

  test(
    "an OpenAlex ID alone is refused as canonical, though OpenAlex source anchors are supported"
  ) {
    val openalex = ok(ExternalId.create("openalex", "A5016346717"))
    val result = StableIds.researcherIdFromExternalIds(Vector(openalex))
    assert(result.errs.head.message.contains("not supported by the current identity policy"))
    assert(
      ResearcherId
        .parse("openalex:A5016346717")
        .errs
        .head
        .message
        .contains("not supported by the current identity policy")
    )
  }

  test("two different ORCID iDs are a conflict, and no ID is chosen") {
    val a = ok(ExternalId.orcid(adaOrcid))
    val b = ok(ExternalId.orcid("0000-0000-0000-001X"))
    assert(
      StableIds.researcherIdFromExternalIds(Vector(a, b)).errs.head.message.contains("conflicting")
    )
    assertResult(r1)(ok(StableIds.researcherIdFromExternalIds(Vector(a, a))))
  }

  test("no external ID at all gives no canonical ID") {
    assert(StableIds.researcherIdFromExternalIds(Vector()).isLeft)
  }

  test("an anchor key is a source and a source-assigned token, and a name is rejected") {
    assert(AnchorKey.create(SourceType.Dblp, "Ada Lovelace").isLeft)
    assert(AnchorKey.create(SourceType.Dblp, "ada lovelace").isLeft)
    assert(AnchorKey.create(SourceType.Dblp, "").isLeft)
    assert(AnchorKey.create(SourceType.Dblp, "  ").isLeft)
    assert(AnchorKey.create(SourceType.UserQuery, "token").isLeft)
    assert(AnchorKey.create(SourceType.Dblp, "homepages/00/0000").isRight)
  }

  test("the researcher ID formula takes an AnchorKey and nothing that is a name") {
    assertDoesNotCompile("""StableIds.researcherIdFromAnchor("ada lovelace")""")
    assertDoesNotCompile("""StableIds.researcherIdFromAnchor(Samples.r1.value)""")
    assertDoesNotCompile("""StableIds.researcherIdFromAnchor(SourceType.Dblp, "ada lovelace")""")
    // OpenAlex anchors follow the author-specific rules of OpenAlexAuthorId: a token such as
    // "synthetic-author-2" is no longer valid for that source, so the documented example is used.
    val other = ok(AnchorKey.create(SourceType.OpenAlex, "A5016346717"))
    assert(StableIds.researcherIdFromAnchor(other) != r2)
  }

  test("a researcher record refuses an anchor key that is only a normalized name") {
    val sameAsName = ok(AnchorKey.create(SourceType.Dblp, "Bo-Müller"))
    val id = StableIds.researcherIdFromAnchor(sameAsName)
    val result = CanonicalResearcher.create(
      id,
      "Bo Müller",
      Vector(),
      Vector(),
      IdentityBasis.SourceAuthorKey,
      Some(sameAsName),
      None,
      Vector(),
      prov
    )
    assert(result.errs.exists(_.message.contains("a name is never an identity")))
    val viaVariant = CanonicalResearcher.create(
      id,
      "Someone Else",
      Vector("bo müller"),
      Vector(),
      IdentityBasis.SourceAuthorKey,
      Some(sameAsName),
      None,
      Vector(),
      prov
    )
    assert(viaVariant.isLeft)
  }

  test("a researcher record cannot omit the anchor key or the ORCID that names it") {
    assert(
      CanonicalResearcher
        .create(
          r2,
          "Bo",
          Vector(),
          Vector(),
          IdentityBasis.SourceAuthorKey,
          None,
          None,
          Vector(),
          prov
        )
        .isLeft
    )
    assert(
      CanonicalResearcher
        .create(
          r1,
          "Ada",
          Vector(),
          Vector(),
          IdentityBasis.ExternalIdentifier,
          None,
          None,
          Vector(),
          prov
        )
        .isLeft
    )
    val withOrcid = CanonicalResearcher.create(
      r1,
      "Ada Example",
      Vector(),
      Vector(ok(ExternalId.orcid(adaOrcid))),
      IdentityBasis.ExternalIdentifier,
      None,
      None,
      Vector(),
      prov
    )
    assert(withOrcid.isRight)
    val mismatch = CanonicalResearcher.create(
      r2,
      "Ada Example",
      Vector(),
      Vector(ok(ExternalId.orcid(adaOrcid))),
      IdentityBasis.ExternalIdentifier,
      None,
      None,
      Vector(),
      prov
    )
    assert(mismatch.isLeft)
    val superseding = CanonicalResearcher.create(
      r1,
      "Ada Example",
      Vector(),
      Vector(ok(ExternalId.orcid(adaOrcid))),
      IdentityBasis.ExternalIdentifier,
      None,
      None,
      Vector(r2),
      prov
    )
    assert(superseding.isRight)
    val selfSuperseding = CanonicalResearcher.create(
      r1,
      "Ada Example",
      Vector(),
      Vector(ok(ExternalId.orcid(adaOrcid))),
      IdentityBasis.ExternalIdentifier,
      None,
      None,
      Vector(r1),
      prov
    )
    assert(selfSuperseding.isLeft)
  }

  test(
    "a mention carries no researcher ID, and its ID depends on the work, position, and raw name only"
  ) {
    assertDoesNotCompile("Samples.mention0.researcherId")
    assert(mention0.mentionId != mention1.mentionId)
  }

  test("an ORCID researcher ID is not also a work, venue, institution, or topic ID") {
    assert(WorkId.parse(r1.value).isLeft)
    assert(VenueId.parse(r1.value).isLeft)
    assert(InstitutionId.parse(r1.value).isLeft)
    assert(TopicId.parse(r1.value).isLeft)
    assert(StableIds.workId(SourceType.Orcid, "0000-0002-1825-0097").isLeft)
    assert(AnchorKey.create(SourceType.Orcid, "x").isLeft)
  }

  test("hashed IDs of different kinds are mutually exclusive") {
    val hashed: Vector[String] = Vector(
      m0.value,
      r2.value,
      coauthorEdgeId.value,
      edge.edgeId.value,
      chunkId.value,
      textEvidence.evidenceId.value,
      bundle.bundleId.value,
      decision.decisionId.value
    )
    val parsers: Vector[String => Boolean] = Vector(
      MentionId.isValid,
      ResearcherId.isValid,
      CoauthorEdgeId.isValid,
      GraphEdgeId.isValid,
      ChunkId.isValid,
      EvidenceId.isValid,
      EvidenceBundleId.isValid,
      MatchDecisionId.isValid
    )
    hashed.zipWithIndex.foreach { case (value, i) =>
      assertResult(Vector(i))(parsers.zipWithIndex.filter(_._1(value)).map(_._2))
      assert(!WorkId.isValid(value) || value.startsWith("scw1:"))
      assert(!VenueId.isValid(value) && !InstitutionId.isValid(value) && !TopicId.isValid(value))
    }
  }

  // ---- Phase 4C: source assertion and association IDs (additive) ----------------------------

  private val sourceVectors: Vector[Vec] = {
    val root =
      Fixtures
        .parse(resource("domain/source-assertion-id-vectors.synthetic.json"))
        .asInstanceOf[WObject]
    assertResult(WBool(true))(Fixtures.field(root, "synthetic"))
    Fixtures.field(root, "vectors").asInstanceOf[WArray].items.map { item =>
      val o = item.asInstanceOf[WObject]
      def f(k: String) = Fixtures.field(o, k)
      Vec(
        str(f("name")),
        str(f("tag")),
        str(f("schemaVersion")),
        f("fields").asInstanceOf[WArray].items.map(str),
        str(f("preimage")),
        str(f("preimageHex")),
        str(f("sha256")),
        str(f("id"))
      )
    }
  }

  private def sourceVector(name: String): Vec =
    sourceVectors.find(_.name == name).getOrElse(fail("no source vector " + name))

  test("4C: the source-assertion vectors match the framing, hash and ID of IdHash") {
    assertResult(8)(sourceVectors.size)
    assertResult(sourceVectors.size)(sourceVectors.map(_.name).distinct.size)
    sourceVectors.foreach { v =>
      val pre = IdHash.preimage(v.tag, v.version, v.fields)
      assertResult(v.preimageHex, v.name)(hex(pre))
      assertResult(v.preimage, v.name)(new String(pre, "UTF-8"))
      assertResult(v.sha256, v.name)(hex(IdHash.sha256(pre)))
      assertResult(v.id, v.name)(IdHash.id(v.id.takeWhile(_ != ':'), v.tag, v.version, v.fields))
    }
  }

  test("4C: the worked example preimage of an assertion ID") {
    assertResult(
      "40:scholarchain.source-identifier-assertion,2:v1,8:OPENALEX,20:synthetic-snapshot-1," +
        "11:W9000000001,7:ids.mag,3:mag,"
    )(sourceVector("source-identifier-assertion-mag").preimage)
  }

  test("4C: the typed constructors reproduce the source vectors") {
    def src(snapshot: String) = ok(SourceRef.create(SourceType.OpenAlex, snapshot, "W9000000001"))
    val s1 = src("synthetic-snapshot-1")
    def sia(name: String, s: SourceRef, path: String, ns: IdentifierNamespace) =
      assertResult(sourceVector(name).id, name)(
        ok(StableIds.sourceIdentifierAssertionId(s, path, ns)).value
      )
    sia(
      "source-identifier-assertion-orcid",
      s1,
      "authorships[0].author.observed_orcids[1]",
      IdentifierNamespace.Orcid
    )
    sia("source-identifier-assertion-mag", s1, "ids.mag", IdentifierNamespace.Mag)
    sia(
      "source-identifier-assertion-other-snapshot",
      src("synthetic-snapshot-2"),
      "ids.mag",
      IdentifierNamespace.Mag
    )
    sia(
      "source-identifier-assertion-other-path",
      s1,
      "authorships[0].author.orcid",
      IdentifierNamespace.Orcid
    )
    def sas(name: String, s: SourceRef, path: String, kind: SourceAssociationKind) =
      assertResult(sourceVector(name).id, name)(
        ok(StableIds.sourceAssociationId(s, path, kind)).value
      )
    sas("source-association-work-topic", s1, "topics[0]", SourceAssociationKind.WorkTopic)
    sas(
      "source-association-mention-institution",
      s1,
      "authorships[0].institutions[0]",
      SourceAssociationKind.MentionInstitution
    )
    val grinning = new String(Character.toChars(0x1f600))
    sas(
      "source-association-multibyte-snapshot",
      src("snapshot-" + String.valueOf(0xff5e.toChar) + grinning),
      "primary_topic",
      SourceAssociationKind.WorkPrimaryTopic
    )
    assertResult(sourceVector("mention-openalex-sample").id)(oaMention.value)
  }

  test("4C: the new ID kinds have their own grammar and are not node IDs") {
    val sia = sourceVector("source-identifier-assertion-mag").id
    val sas = sourceVector("source-association-work-topic").id
    assert(SourceAssertionId.isValid(sia) && !SourceAssertionId.isValid(sas))
    assert(SourceAssociationId.isValid(sas) && !SourceAssociationId.isValid(sia))
    assert(!SourceAssertionId.isValid("sia1:" + "A" * 32))
    assert(!SourceAssertionId.isValid("sia1:" + "0" * 31))
    Vector(sia, sas).foreach { id =>
      assert(!WorkId.isValid(id) && !MentionId.isValid(id) && !ResearcherId.isValid(id), id)
    }
    // RR5: the prefixes are not reserved, so the existing grammars keep their input domain. The
    // consequence, pinned here: the open-namespace kinds (venue, institution, topic) still accept a
    // `sia1:` or `sas1:` string. The new records use typed fields, so the two never meet.
    assert(
      !IdGrammar.ReservedPrefixes.contains("sia1") && !IdGrammar.ReservedPrefixes.contains("sas1")
    )
    assert(InstitutionId.isValid(sia) && TopicId.isValid(sas) && VenueId.isValid(sia))
  }

  test("4C: a bad path or a null input is a Left, never an exception") {
    assert(StableIds.sourceIdentifierAssertionId(oaSource, "", IdentifierNamespace.Mag).isLeft)
    assert(StableIds.sourceIdentifierAssertionId(oaSource, "a..b", IdentifierNamespace.Mag).isLeft)
    assert(StableIds.sourceAssociationId(null, "topics[0]", SourceAssociationKind.WorkTopic).isLeft)
    assert(StableIds.sourceAssociationId(oaSource, null, SourceAssociationKind.WorkTopic).isLeft)
  }
}
