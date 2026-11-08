package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import Fixtures._
import scholarchain.domain.WireValue._

/** Phase 4K-B: `orcid-work-claim-v1`, a provider-stated ORCID works listing. Golden bytes, strict
  * decoding, the DOI status table, the source and assertion-origin kinds, the isolated D3 point,
  * the reserved redaction prefix and the registry.
  *
  * Every vector here is SYNTHETIC. No real ORCID payload exists in Git and none was used; the
  * deleted I6 material is neither used nor reconstructed. The holder iDs are `0000-0002-1825-0097`
  * (ORCID's documented example, already in HEAD) and the fictional `0000-0000-0000-0028`; the
  * "other iD" is the projection sentinel `0000-0000-0000-0001`. DOIs use the `10.5555` test prefix
  * or the reserved redaction prefix. Shared test source: it runs in core and core212.
  */
class OrcidWorkClaimSpec extends AnyFunSuite {

  private val codec = OrcidWorkClaim

  private val Holder = "0000-0002-1825-0097"
  private val Holder2 = "0000-0000-0000-0028"
  private val Sentinel = "0000-0000-0000-0001"
  private val Snapshot = "synthetic-orcid-works-snapshot-1"
  private val Doi1 = "10.5555/synthetic.orcid-claim.0001"
  private val Doi2 = "10.5555/synthetic.orcid-claim.0002"
  private val Redacted1 = "10.0000/scholarchain-redacted-v1.r1.1"
  private val Redacted2 = "10.0000/scholarchain-redacted-v1.r1.2"
  private val MalformedToken = "scholarchain-redacted-v1-malformed-r1-1"

  private val fields = Vector(
    "schemaVersion",
    "orcid",
    "putCodeOrdinal",
    "doiStatus",
    "doi",
    "selfDoiDistinctCount",
    "selfDoiMalformedCount",
    "nonSelfDoiCount",
    "externalIdTypes",
    "sourceKind",
    "assertionOriginKind",
    "visibility",
    "year",
    "provenance"
  )

  private def orcidProv(recordId: String): Provenance =
    Samples.provenance(sources = Vector(ok(SourceRef.create(SourceType.Orcid, Snapshot, recordId))))

  private def entry(t: String, v: String, rel: String): OrcidExternalIdEntry =
    OrcidExternalIdEntry(t, Option(v), Option(rel))

  private def selfDoi(v: String): OrcidExternalIdEntry = entry("doi", v, "self")

  private def summary(entries: OrcidExternalIdEntry*): OrcidExternalIdSummary =
    ok(OrcidExternalIdSummary.summarize(entries.toVector))

  // SYNTHETIC: the golden ONE claim.
  private val oneClaim: OrcidWorkClaim = ok(
    codec.create(
      Holder,
      3,
      OrcidDoiStatus.One,
      Some(Doi1),
      1,
      0,
      1,
      Vector("arxiv", "other-id"),
      OrcidSourceKind.Client,
      OrcidAssertionOriginKind.Implied,
      OrcidVisibility.Public,
      Some(2024),
      orcidProv(Holder)
    )
  )

  // SYNTHETIC: the golden CONFLICT claim.
  private val conflictClaim: OrcidWorkClaim = ok(
    codec.create(
      Holder2,
      1,
      OrcidDoiStatus.Conflict,
      None,
      2,
      1,
      0,
      Vector(),
      OrcidSourceKind.OtherOrcidId,
      OrcidAssertionOriginKind.HolderOwnId,
      OrcidVisibility.Public,
      None,
      orcidProv(Holder2)
    )
  )

  private val goldens: Vector[(String, OrcidWorkClaim)] = Vector(
    "orcid-work-claim" -> oneClaim,
    "orcid-work-claim-conflict" -> conflictClaim
  )

  private def claimWith(
      orcid: String = Holder,
      putCodeOrdinal: Int = 3,
      status: OrcidDoiStatus = OrcidDoiStatus.One,
      doi: Option[String] = Some(Doi1),
      distinct: Int = 1,
      malformed: Int = 0,
      nonSelf: Int = 0,
      types: Vector[String] = Vector(),
      sourceKind: OrcidSourceKind = OrcidSourceKind.Client,
      originKind: OrcidAssertionOriginKind = OrcidAssertionOriginKind.Implied,
      visibility: OrcidVisibility = OrcidVisibility.Public,
      year: Option[Int] = None,
      provenance: Option[Provenance] = None
  ): Either[Vector[ValidationError], OrcidWorkClaim] =
    codec.create(
      orcid,
      putCodeOrdinal,
      status,
      doi,
      distinct,
      malformed,
      nonSelf,
      types,
      sourceKind,
      originKind,
      visibility,
      year,
      provenance.getOrElse(orcidProv(orcid))
    )

  private def paths(errors: Vector[ValidationError]): Vector[String] = errors.map(_.path)

  // ---- golden bytes and strict decoding ----------------------------------------------------------

  goldens.foreach { case (file, sample) =>
    test(file + " (SYNTHETIC): the golden text equals the written sample, byte for byte") {
      assertResult(goldenText(file))(codec.write(sample))
    }

    test(file + " (SYNTHETIC): the golden text decodes to the sample, and write is stable") {
      assertResult(Right(sample))(codec.read(goldenText(file)))
      assertResult(goldenText(file))(codec.write(ok(codec.read(goldenText(file)))))
    }

    test(file + " (SYNTHETIC): the wire field names and their order are frozen") {
      assertResult(fields)(goldenObject(file).fields.map(_._1))
      assert(goldenText(file).startsWith("{\"schemaVersion\":\"orcid-work-claim-v1\""))
    }

    test(file + " (SYNTHETIC): reordered keys decode, and write restores the canonical form") {
      val reordered = WObject(goldenObject(file).fields.reverse)
      assertResult(Right(sample))(codec.decode(reordered))
      assertResult(goldenText(file))(codec.write(ok(codec.decode(reordered))))
    }

    test(file + " (SYNTHETIC): an unknown key is rejected by name") {
      Vector("lastModified", "putCode", "title", "verified", "researcherId").foreach { k =>
        val errors = codec.decode(adding(goldenObject(file), k, WNull)).errs
        assert(errors.exists(e => e.path == k && e.message == "unknown key"), k)
      }
    }

    fields.filterNot(_ == "schemaVersion").foreach { key =>
      test(file + " (SYNTHETIC): a missing '" + key + "' is rejected") {
        val result = codec.decode(without(goldenObject(file), key))
        assert(result.errs.exists(e => e.path == key && e.message.contains("missing")), key)
      }
    }

    test(file + " (SYNTHETIC): the schema version is checked first and exactly") {
      Vector("orcid-work-claim-v2", "ORCID-WORK-CLAIM-V1", "source-identifier-assertion-v1", "")
        .foreach { v =>
          val doc =
            adding(replacing(goldenObject(file), "schemaVersion", WString(v)), "x", WNull)
          val errors = codec.decode(doc).errs
          assertResult(1)(errors.size)
          assertResult("schemaVersion")(errors.head.path)
        }
      assert(codec.decode(without(goldenObject(file), "schemaVersion")).isLeft)
      assertResult(Vector("orcid-work-claim-v1"))(codec.supportedSchemaVersions)
    }
  }

  test("SYNTHETIC: a repeated key, a non-object and truncated text are failures, not exceptions") {
    val text = goldenText("orcid-work-claim")
    assert(codec.read(text.replace("{\"schemaVersion\"", "{\"doi\":null,\"schemaVersion\"")).isLeft)
    assert(codec.read("[]").isLeft)
    assert(codec.read("null").isLeft)
    (0 until text.length).foreach(n => assert(codec.read(text.substring(0, n)).isLeft, n))
  }

  // ---- strict refusals ---------------------------------------------------------------------------

  test("SYNTHETIC: a bad iD checksum, a non-bare iD and the sentinel are refused as holder") {
    val doc = goldenObject("orcid-work-claim")
    Vector(
      "0000-0002-1825-0098",
      "0000-0002-1825-009x",
      "https://orcid.org/0000-0002-1825-0097",
      "000000021825 0097",
      ""
    ).foreach { bad =>
      val errors = codec.decode(replacing(doc, "orcid", WString(bad))).errs
      assert(paths(errors).contains("orcid"), bad)
    }
    val sentinel = claimWith(orcid = Sentinel).errs
    assert(sentinel.exists(e => e.path == "orcid" && e.message.contains("sentinel")))
    assert(Orcid.isValid(OrcidRedaction.OtherIdSentinel))
    assertResult(Sentinel)(OrcidRedaction.OtherIdSentinel)
  }

  test("SYNTHETIC: a non-public visibility is refused on the wire and from the provider") {
    val doc = goldenObject("orcid-work-claim")
    Vector("private", "limited", "registered-only", "PUBLIC", "Public", "").foreach { v =>
      val errors = codec.decode(replacing(doc, "visibility", WString(v))).errs
      assertResult(Vector("visibility"))(paths(errors))
      val provider = OrcidVisibility.fromProvider(v).errs
      assert(provider.forall(e => v.isEmpty || !e.message.contains(v)), v)
    }
    assert(codec.decode(replacing(doc, "visibility", WNull)).isLeft)
    assert(OrcidVisibility.fromProvider(null).isLeft)
    assertResult(Right(OrcidVisibility.Public))(OrcidVisibility.fromProvider("public"))
    assertResult(Vector("public"))(OrcidVisibility.values.map(_.wire))
  }

  test("SYNTHETIC: a put-code ordinal below 1 is refused") {
    val doc = goldenObject("orcid-work-claim")
    Vector("0", "-1", "-2147483648").foreach { n =>
      val errors = codec.decode(replacing(doc, "putCodeOrdinal", WNumber(n))).errs
      assertResult(Vector("putCodeOrdinal"))(paths(errors))
    }
    Vector("1.0", "1e0", "2147483648").foreach { n =>
      assert(codec.decode(replacing(doc, "putCodeOrdinal", WNumber(n))).isLeft, n)
    }
    assert(codec.decode(replacing(doc, "putCodeOrdinal", WString("3"))).isLeft)
    assert(claimWith(putCodeOrdinal = 0).isLeft)
    assert(claimWith(putCodeOrdinal = 1).isRight)
    assert(claimWith(putCodeOrdinal = Int.MaxValue).isRight)
  }

  test("SYNTHETIC: a bad year is refused; year is nullable and year only") {
    val doc = goldenObject("orcid-work-claim")
    Vector("999", "10000", "0", "-2024").foreach { y =>
      val errors = codec.decode(replacing(doc, "year", WNumber(y))).errs
      assertResult(Vector("year"))(paths(errors))
    }
    assert(codec.decode(replacing(doc, "year", WNumber("2024.0"))).isLeft)
    assert(codec.decode(replacing(doc, "year", WString("2024"))).isLeft)
    assert(codec.decode(replacing(doc, "year", WNull)).isRight)
    assert(claimWith(year = Some(1000)).isRight)
    assert(claimWith(year = Some(9999)).isRight)
  }

  test("SYNTHETIC: the provider year is four ASCII digits from 1000, or absent") {
    assertResult(Right(None))(OrcidPublicationYear.fromProvider(None))
    assertResult(Right(Some(2024)))(OrcidPublicationYear.fromProvider(Some("2024")))
    assertResult(Right(Some(1000)))(OrcidPublicationYear.fromProvider(Some("1000")))
    val fullWidth = "２０２４"
    Vector("0999", "24", "20240", " 2024", "2024 ", "2O24", "+202", "-202", "", fullWidth)
      .foreach { s =>
        val errors = OrcidPublicationYear.fromProvider(Some(s)).errs
        assert(errors.forall(e => s.isEmpty || !e.message.contains(s)), s)
      }
    assert(OrcidPublicationYear.fromProvider(Some(null)).isLeft)
    assert(OrcidPublicationYear.fromProvider(null).isLeft)
  }

  test("SYNTHETIC: unknown or misplaced kinds are refused on the wire") {
    val doc = goldenObject("orcid-work-claim")
    Vector("IMPLIED", "SELF", "MEMBER", "client", "").foreach { k =>
      val errors = codec.decode(replacing(doc, "sourceKind", WString(k))).errs
      assertResult(Vector("sourceKind"))(paths(errors))
    }
    Vector("SELF", "implied", "UNKNOWN", "").foreach { k =>
      val errors = codec.decode(replacing(doc, "assertionOriginKind", WString(k))).errs
      assertResult(Vector("assertionOriginKind"))(paths(errors))
    }
    Vector("none", "NONE_", "UNRESOLVED", "LISTED", "").foreach { s =>
      assert(codec.decode(replacing(doc, "doiStatus", WString(s))).isLeft, s)
    }
    assertResult(Vector("CLIENT", "HOLDER_OWN_ID", "OTHER_ORCID_ID", "ABSENT"))(
      OrcidSourceKind.values.map(_.wire)
    )
    assertResult(Vector("CLIENT", "HOLDER_OWN_ID", "OTHER_ORCID_ID", "ABSENT", "IMPLIED"))(
      OrcidAssertionOriginKind.values.map(_.wire)
    )
    assertResult(Vector("NONE", "ONE", "CONFLICT", "MALFORMED"))(
      OrcidDoiStatus.values.map(_.wire)
    )
  }

  test("SYNTHETIC: the status must agree with the counts, and doi is present only for ONE") {
    val inconsistent = Vector(
      claimWith(status = OrcidDoiStatus.NoDoi, doi = None, distinct = 1),
      claimWith(status = OrcidDoiStatus.One, distinct = 2),
      claimWith(status = OrcidDoiStatus.One, malformed = 1),
      claimWith(status = OrcidDoiStatus.Conflict, doi = None, distinct = 1),
      claimWith(status = OrcidDoiStatus.Malformed, doi = None, distinct = 2, malformed = 1),
      claimWith(status = OrcidDoiStatus.Malformed, doi = None, distinct = 0, malformed = 0)
    )
    inconsistent.foreach(r => assert(paths(r.errs).contains("doiStatus"), r))
    assert(paths(claimWith(doi = None).errs).contains("doi"))
    Vector(
      claimWith(status = OrcidDoiStatus.NoDoi, distinct = 0),
      claimWith(status = OrcidDoiStatus.Conflict, distinct = 2),
      claimWith(status = OrcidDoiStatus.Malformed, distinct = 1, malformed = 1)
    ).foreach(r => assert(paths(r.errs).contains("doi"), r))
    Vector(
      claimWith(distinct = -1),
      claimWith(malformed = -1),
      claimWith(nonSelf = -1)
    ).foreach(r => assert(r.isLeft))
    assert(claimWith(status = OrcidDoiStatus.NoDoi, doi = None, distinct = 0).isRight)
    assert(claimWith(status = OrcidDoiStatus.Conflict, doi = None, distinct = 3).isRight)
    assert(
      claimWith(status = OrcidDoiStatus.Malformed, doi = None, distinct = 1, malformed = 2).isRight
    )
  }

  test("SYNTHETIC: a stored doi must already be in its normalized form") {
    Vector(
      "10.5555/SYNTHETIC.ORCID-CLAIM.0001",
      "https://doi.org/10.5555/synthetic.orcid-claim.0001",
      "doi:10.5555/synthetic.orcid-claim.0001",
      " 10.5555/synthetic.orcid-claim.0001",
      "not-a-doi",
      "10.5555/",
      MalformedToken
    ).foreach { d =>
      val errors = claimWith(doi = Some(d)).errs
      assertResult(Vector("doi"))(paths(errors))
    }
    assert(claimWith(doi = Some(Redacted1)).isRight)
  }

  test("SYNTHETIC: externalIdTypes are bounded, distinct, ordered, and never the DOI type") {
    Vector(
      Vector("other-id", "arxiv"),
      Vector("arxiv", "arxiv"),
      Vector("doi"),
      Vector("DOI"),
      Vector("other id"),
      Vector(""),
      Vector("-lead"),
      Vector("a" * 65),
      Vector("pméd")
    ).foreach { types =>
      assert(claimWith(types = types).isLeft, types)
    }
    assert(claimWith(types = Vector("a" * 64)).isRight)
    assert(claimWith(types = Vector("0ark", "a.b_c-d", "arxiv")).isRight)
  }

  test("SYNTHETIC: provenance names exactly the holder's ORCID works record") {
    val dblp = ok(SourceRef.create(SourceType.Dblp, Snapshot, Holder))
    val other = ok(SourceRef.create(SourceType.Orcid, Snapshot, Holder2))
    val own = ok(SourceRef.create(SourceType.Orcid, Snapshot, Holder))
    val cases = Vector(
      Samples.provenance(sources = Vector(dblp)) -> "provenance.sources[0].sourceType",
      Samples.provenance(sources = Vector(other)) -> "provenance.sources[0].recordId",
      Samples.provenance(sources = Vector(own, other)) -> "provenance.sources",
      Samples.provenance(sources = Vector(own), pointer = Some("s3-pointer")) ->
        "provenance.sourcesPointer"
    )
    cases.foreach { case (p, path) =>
      assert(paths(claimWith(provenance = Some(p)).errs).contains(path), path)
    }
  }

  // ---- DOI status from external IDs (SYNTHETIC vectors) -----------------------------------------

  test("SYNTHETIC DOI status NONE: no entries, no DOI type, or only non-self DOIs") {
    val empty = summary()
    assertResult(OrcidDoiStatus.NoDoi)(empty.doiStatus)
    assertResult((None, 0, 0, 0))(
      (empty.doi, empty.selfDoiDistinctCount, empty.selfDoiMalformedCount, empty.nonSelfDoiCount)
    )
    val partOf = summary(
      entry("doi", Doi1, "part-of"),
      entry("doi", Doi2, "version-of"),
      OrcidExternalIdEntry("doi", Some(Doi1), None),
      entry("doi", Doi1, "SELF"),
      entry("doi", Doi1, " self")
    )
    assertResult(OrcidDoiStatus.NoDoi)(partOf.doiStatus)
    assertResult(None)(partOf.doi)
    assertResult(5)(partOf.nonSelfDoiCount)
    assertResult(0)(partOf.selfDoiDistinctCount)
  }

  test("SYNTHETIC DOI status ONE: normalized variants of one DOI are one value, not a conflict") {
    val variants = summary(
      selfDoi("10.5555/SYNTHETIC.Orcid-Claim.0001"),
      selfDoi("https://doi.org/10.5555/synthetic.orcid-claim.0001"),
      selfDoi("doi:10.5555/synthetic.orcid-claim.0001"),
      selfDoi(" 10.5555/synthetic.orcid-claim.0001 "),
      selfDoi(Doi1)
    )
    assertResult(OrcidDoiStatus.One)(variants.doiStatus)
    assertResult(Some(Doi1))(variants.doi)
    assertResult(1)(variants.selfDoiDistinctCount)
    assertResult(0)(variants.selfDoiMalformedCount)
  }

  test("SYNTHETIC DOI status ONE: a part-of DOI does not count and makes no conflict") {
    val s = summary(entry("doi", Doi2, "part-of"), selfDoi(Doi1))
    assertResult(OrcidDoiStatus.One)(s.doiStatus)
    assertResult(Some(Doi1))(s.doi)
    assertResult(1)(s.nonSelfDoiCount)
  }

  test("SYNTHETIC DOI status CONFLICT: two distinct self DOIs, none chosen") {
    val s = summary(selfDoi(Doi1), selfDoi("https://doi.org/10.5555/SYNTHETIC.ORCID-CLAIM.0002"))
    assertResult(OrcidDoiStatus.Conflict)(s.doiStatus)
    assertResult(None)(s.doi)
    assertResult(2)(s.selfDoiDistinctCount)
    val withMalformed = summary(selfDoi(Doi1), selfDoi("not-a-doi"), selfDoi(Doi2))
    assertResult(OrcidDoiStatus.Conflict)(withMalformed.doiStatus)
    assertResult((2, 1))(
      (withMalformed.selfDoiDistinctCount, withMalformed.selfDoiMalformedCount)
    )
  }

  test("SYNTHETIC DOI status MALFORMED: alone, absent, or next to one valid DOI") {
    val alone = summary(selfDoi("not-a-doi"))
    assertResult((OrcidDoiStatus.Malformed, None, 0, 1))(
      (alone.doiStatus, alone.doi, alone.selfDoiDistinctCount, alone.selfDoiMalformedCount)
    )
    val absent = summary(OrcidExternalIdEntry("doi", None, Some("self")))
    assertResult(OrcidDoiStatus.Malformed)(absent.doiStatus)
    val mixed = summary(selfDoi(Doi1), selfDoi("10.5555/"), selfDoi("10.5555/"))
    assertResult((OrcidDoiStatus.Malformed, None, 1, 2))(
      (mixed.doiStatus, mixed.doi, mixed.selfDoiDistinctCount, mixed.selfDoiMalformedCount)
    )
    val token = summary(selfDoi(MalformedToken))
    assertResult(OrcidDoiStatus.Malformed)(token.doiStatus)
  }

  test("SYNTHETIC: redacted DOI tokens replay CONFLICT and de-duplication exactly") {
    assertResult(OrcidDoiStatus.Conflict)(summary(selfDoi(Redacted1), selfDoi(Redacted2)).doiStatus)
    val same = summary(selfDoi(Redacted1), selfDoi(Redacted1.toUpperCase(java.util.Locale.ROOT)))
    assertResult((OrcidDoiStatus.One, Some(Redacted1)))((same.doiStatus, same.doi))
    val anchorAndRedacted = summary(selfDoi(Doi1), selfDoi(Redacted1))
    assertResult(OrcidDoiStatus.Conflict)(anchorAndRedacted.doiStatus)
  }

  test("SYNTHETIC: externalIdTypes keep self types other than DOI, distinct and ordered") {
    val s = summary(
      entry("other-id", "v1", "self"),
      entry("arxiv", "v2", "self"),
      entry("other-id", "v3", "self"),
      entry("isbn", "v4", "part-of"),
      entry("BAD TYPE", "v5", "part-of"),
      OrcidExternalIdEntry("pmid", None, None),
      selfDoi(Doi1)
    )
    assertResult(Vector("arxiv", "other-id"))(s.externalIdTypes)
    assertResult(0)(s.nonSelfDoiCount)
  }

  test("SYNTHETIC D3 point: a self type outside the bounded form fails closed, never rewritten") {
    Vector("DOI", "Doi", "other id", "", "-x", "a" * 65).foreach { t =>
      val errors = OrcidExternalIdSummary.summarize(Vector(entry(t, Doi1, "self"))).errs
      assertResult(Vector("[0].idType"))(paths(errors))
      assert(errors.forall(e => t.isEmpty || !e.message.contains(t)), t)
    }
    assertResult("doi")(OrcidExternalIdVocabulary.DoiType)
    assertResult("self")(OrcidExternalIdVocabulary.SelfRelationship)
    assertResult(64)(OrcidExternalIdVocabulary.MaxTypeLength)
  }

  test("SYNTHETIC: null inputs to summarize are Lefts at their paths, never exceptions") {
    assert(OrcidExternalIdSummary.summarize(null).isLeft)
    val errors = OrcidExternalIdSummary
      .summarize(
        Vector(
          null,
          OrcidExternalIdEntry(null, Some(Doi1), Some("self")),
          OrcidExternalIdEntry("doi", null, Some("self")),
          OrcidExternalIdEntry("doi", Some(Doi1), null)
        )
      )
      .errs
    assertResult(Vector("[0]", "[1].idType", "[2].value", "[3].relationship"))(paths(errors))
  }

  test("SYNTHETIC: derive builds the golden claim from external IDs, and prefixes error paths") {
    val derived = ok(
      codec.derive(
        Holder,
        3,
        Vector(
          entry("arxiv", "synthetic-arxiv-1", "self"),
          selfDoi("https://doi.org/10.5555/SYNTHETIC.ORCID-CLAIM.0001"),
          entry("doi", Doi2, "part-of"),
          entry("other-id", "synthetic-other-1", "self")
        ),
        OrcidSourceKind.Client,
        OrcidAssertionOriginKind.Implied,
        OrcidVisibility.Public,
        Some(2024),
        orcidProv(Holder)
      )
    )
    assertResult(oneClaim)(derived)
    assertResult(goldenText("orcid-work-claim"))(codec.write(derived))
    val bad = codec.derive(
      Holder,
      3,
      Vector(entry("Other", "x", "self")),
      OrcidSourceKind.Client,
      OrcidAssertionOriginKind.Implied,
      OrcidVisibility.Public,
      None,
      orcidProv(Holder)
    )
    assertResult(Vector("externalIds[0].idType"))(paths(bad.errs))
  }

  // ---- source and assertion-origin kinds (SYNTHETIC) --------------------------------------------

  test("SYNTHETIC: the source kind is a kind only, from the stated branch") {
    assertResult(Right(OrcidSourceKind.Client))(OrcidSourceKind.classify(true, None, Holder))
    assertResult(Right(OrcidSourceKind.HolderOwnId))(
      OrcidSourceKind.classify(false, Some(Holder), Holder)
    )
    assertResult(Right(OrcidSourceKind.OtherOrcidId))(
      OrcidSourceKind.classify(false, Some(Sentinel), Holder)
    )
    assertResult(Right(OrcidSourceKind.Absent))(OrcidSourceKind.classify(false, None, Holder))
    Vector(
      OrcidSourceKind.classify(true, Some(Holder), Holder),
      OrcidSourceKind.classify(false, Some("0000-0002-1825-0098"), Holder),
      OrcidSourceKind.classify(false, Some("https://orcid.org/" + Holder), Holder),
      OrcidSourceKind.classify(false, null, Holder),
      OrcidSourceKind.classify(false, None, null)
    ).foreach { r =>
      assert(r.errs.forall(e => !e.message.contains(Holder)), r)
    }
  }

  test("SYNTHETIC 4I OC-4: both assertion-origin identifier branches absent or null is IMPLIED") {
    // The inputs are the two identifier branches only. A missing assertion origin, a null one,
    // and both branches null all reach classify as (false, None).
    assertResult(Right(OrcidAssertionOriginKind.Implied))(
      OrcidAssertionOriginKind.classify(false, None, Holder)
    )
    assertResult(Right(OrcidAssertionOriginKind.Client))(
      OrcidAssertionOriginKind.classify(true, None, Holder)
    )
    assertResult(Right(OrcidAssertionOriginKind.HolderOwnId))(
      OrcidAssertionOriginKind.classify(false, Some(Holder), Holder)
    )
    assertResult(Right(OrcidAssertionOriginKind.OtherOrcidId))(
      OrcidAssertionOriginKind.classify(false, Some(Sentinel), Holder)
    )
    Vector(
      OrcidAssertionOriginKind.classify(true, Some(Holder), Holder),
      OrcidAssertionOriginKind.classify(true, Some(Sentinel), Holder),
      OrcidAssertionOriginKind.classify(false, Some("0000-0002-1825-0098"), Holder),
      OrcidAssertionOriginKind.classify(false, Some("https://orcid.org/" + Holder), Holder),
      OrcidAssertionOriginKind.classify(false, null, Holder),
      OrcidAssertionOriginKind.classify(false, None, null)
    ).foreach { r =>
      assert(r.isLeft, r)
      assert(r.errs.forall(e => !e.message.contains(Holder)), r)
    }
  }

  test("SYNTHETIC name-only assertion origin: the name is ignored, so it is IMPLIED") {
    // SYNTHETIC case: an assertion origin that states only `assertion-origin-name`, with
    // `assertion-origin-client-id` and `assertion-origin-orcid` both absent. The name is not an
    // input, exactly as `source-name` is not an input to the source kind, so this is the
    // both-branches-absent input and the result is IMPLIED, never ABSENT.
    val nameOnly = OrcidAssertionOriginKind.classify(false, None, Holder)
    assertResult(Right(OrcidAssertionOriginKind.Implied))(nameOnly)
    // The source kind for the same name-only shape is ABSENT, from the same two-branch rule.
    assertResult(Right(OrcidSourceKind.Absent))(OrcidSourceKind.classify(false, None, Holder))
    // An IMPLIED origin then takes the source's kind.
    OrcidSourceKind.values.foreach { source =>
      assertResult(source)(
        OrcidAssertionOriginKind.effective(ok(nameOnly), source)
      )
    }
  }

  test("SYNTHETIC: classify never gives ABSENT; ABSENT is a defensive wire member only") {
    val produced = for {
      client <- Vector(false, true)
      path <- Vector(None, Some(Holder), Some(Sentinel), Some("0000-0002-1825-0098"))
      kind <- OrcidAssertionOriginKind.classify(client, path, Holder).toOption.toVector
    } yield kind
    assertResult(
      Set[OrcidAssertionOriginKind](
        OrcidAssertionOriginKind.Implied,
        OrcidAssertionOriginKind.Client,
        OrcidAssertionOriginKind.HolderOwnId,
        OrcidAssertionOriginKind.OtherOrcidId
      )
    )(produced.toSet)
    // A producer that bypasses classify can still write it, and a v1 reader still accepts it.
    val bypass = ok(claimWith(originKind = OrcidAssertionOriginKind.Absent))
    assertResult(Right(bypass))(codec.read(codec.write(bypass)))
    assertResult(OrcidSourceKind.Absent)(bypass.effectiveAssertionOriginKind)
  }

  test("SYNTHETIC: an IMPLIED origin takes the source's kind; a stated one keeps its own") {
    OrcidSourceKind.values.foreach { k =>
      assertResult(k)(OrcidAssertionOriginKind.effective(OrcidAssertionOriginKind.Implied, k))
      assertResult(k)(
        OrcidAssertionOriginKind.effective(
          OrcidAssertionOriginKind.stated(k),
          OrcidSourceKind.Client
        )
      )
    }
    assertResult(OrcidSourceKind.Client)(oneClaim.effectiveAssertionOriginKind)
    assertResult(OrcidSourceKind.HolderOwnId)(conflictClaim.effectiveAssertionOriginKind)
  }

  // ---- the reserved redaction prefix ------------------------------------------------------------

  test("SYNTHETIC: the reserved prefix predicate recognises every spelling of a redacted DOI") {
    assertResult("10.0000/scholarchain-redacted-v1.")(OrcidRedaction.DoiPrefix)
    assertResult(Some(OrcidRedaction.DoiPrefix + "x"))(
      SourceIdentifierNormalization.normalize(
        IdentifierNamespace.Doi,
        OrcidRedaction.DoiPrefix + "x"
      )
    )
    Vector(
      Redacted1,
      Redacted2,
      "10.0000/SCHOLARCHAIN-REDACTED-V1.R3.2",
      "https://doi.org/10.0000/scholarchain-redacted-v1.r3.2",
      "doi:10.0000/scholarchain-redacted-v1.r1.1",
      " 10.0000/scholarchain-redacted-v1.r1.1"
    ).foreach(d => assert(OrcidRedaction.isRedactedDoi(d), d))
    Vector(
      Doi1,
      "10.0000/scholarchain-redacted-v2.r1.1",
      "10.0000/scholarchain-redacted-v1",
      "10.0000/other",
      "10.00000/scholarchain-redacted-v1.r1.1",
      MalformedToken,
      "",
      null
    ).foreach(d => assert(!OrcidRedaction.isRedactedDoi(d), String.valueOf(d)))
  }

  test("SYNTHETIC: a claim may carry a redacted DOI, which is never joinable") {
    val redacted = ok(claimWith(doi = Some(Redacted1)))
    assertResult(Some(Redacted1))(redacted.doi)
    assertResult(None)(redacted.joinableDoi)
    assertResult(Some(Doi1))(oneClaim.joinableDoi)
    assertResult(None)(conflictClaim.joinableDoi)
    assertResult(Right(redacted))(codec.read(codec.write(redacted)))
  }

  // ---- what the record is not, ordering and the registry -----------------------------------------

  test("SYNTHETIC: the record holds no identity, value-bearing or excluded field") {
    goldens.foreach { case (file, sample) =>
      val text = codec.write(sample)
      Vector("\"orcid:", "scr1:", "researcher", "putCode\"", "lastModified", "title", "url", "name")
        .foreach(s => assert(!text.contains(s), file + " " + s))
    }
    assertResult(OrcidSourceKind.values.size)(OrcidSourceKind.values.map(_.wire).distinct.size)
  }

  test("SYNTHETIC: the key ordering is holder iD, then put-code ordinal") {
    val a = ok(claimWith(orcid = Holder2, putCodeOrdinal = 2))
    val b = ok(claimWith(orcid = Holder2, putCodeOrdinal = 10))
    val c = ok(claimWith(orcid = Holder, putCodeOrdinal = 1))
    assertResult(Vector(a, b, c))(Vector(c, b, a).sorted(codec.keyOrdering))
  }

  test("the separate registry lists only the new record; every other registry is unchanged") {
    assertResult(Vector(OrcidWorkClaim))(OrcidWorkClaimContracts.records)
    assertResult(Vector("orcid-work-claim-v1"))(OrcidWorkClaimContracts.schemaVersions)
    val others = DomainContracts.schemaVersions ++ SourceAssertionContracts.schemaVersions ++
      ExactIdentifierContracts.schemaVersions ++ CandidateContracts.schemaVersions ++
      CandidateContracts.internalSchemaVersions ++ GraphExportContracts.schemaVersions
    assert(OrcidWorkClaimContracts.schemaVersions.intersect(others).isEmpty)
    assertResult(20)(DomainContracts.records.size)
    assertResult(Vector("source-identifier-assertion-v1", "source-association-v1"))(
      SourceAssertionContracts.schemaVersions
    )
    assertResult(Vector("graph-export-manifest-v1"))(GraphExportContracts.schemaVersions)
  }
}
