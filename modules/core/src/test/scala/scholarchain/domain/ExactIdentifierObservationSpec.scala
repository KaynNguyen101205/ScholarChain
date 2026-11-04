package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import Fixtures._
import ExactSamples._
import scholarchain.domain.WireValue._

/** exact-identifier-observation-v1 (C5, J03 output): golden bytes, strict decoding, eligibility,
  * both origins, the stable ID and every validation rule. Every value is synthetic. An observation
  * states identifier agreement input only, never an identity. Shared test source for core and
  * core212.
  */
class ExactIdentifierObservationSpec extends ExactGoldenSuite {

  private val codec = ExactIdentifierObservation

  private val fields = Vector(
    "schemaVersion",
    "observationId",
    "namespace",
    "normalizedValue",
    "subjectKind",
    "subjectId",
    "originKind",
    "sourceAssertionId",
    "sourcePath",
    "rawValue",
    "originRunId",
    "originPolicyVersion",
    "provenance"
  )

  private val assertionFile = "exact-identifier-observation-assertion"
  private val workFieldFile = "exact-identifier-observation-work-field"

  goldenChecks(codec, assertionFile, obsOrcidObserved, fields)
  goldenChecks(codec, workFieldFile, obsDblpADoi, fields)

  private def errs(file: String)(change: WObject => WObject) = decodeErrors(codec, file)(change)

  // ---- the two origins -----------------------------------------------------------------------------

  test("an assertion observation keeps the assertion's subject, path, raw value and ID") {
    val o = obsOrcidObserved
    assertResult(ExactObservationOrigin.SourceAssertion)(o.originKind)
    assertResult(Some(orcidObserved.assertionId))(o.sourceAssertionId)
    assertResult(orcidObserved.sourcePath)(o.sourcePath)
    assertResult(orcidObserved.rawValue)(o.rawValue)
    assertResult(orcidObserved.subjectId)(o.subjectId)
    assertResult(ada)(o.normalizedValue)
    assertResult(SourceSubjectKind.Mention)(o.subjectKind)
    assertResult(oaRun)(o.originRunId)
    assertResult(originPolicy)(o.originPolicyVersion)
    assertResult(oaSource)(o.source)
    assertResult(Some(exactPolicy))(o.provenance.policyVersion)
    // The 4C assertion ID is unchanged: the 4C vector names it.
    assertResult("sia1:8dc421744b5b210038f39169cff6cf54")(o.sourceAssertionId.get.value)
  }

  test("a work-field observation reads its value and subject from the work-v1 record") {
    assertResult(ExactObservationOrigin.WorkField)(obsDblpADoi.originKind)
    assertResult(None)(obsDblpADoi.sourceAssertionId)
    assertResult(doiUrl)(obsDblpADoi.rawValue)
    assertResult(doi)(obsDblpADoi.normalizedValue)
    assertResult(workA.workId.value)(obsDblpADoi.subjectId)
    assertResult(SourceSubjectKind.Work)(obsDblpADoi.subjectKind)
    assertResult(workA.authors(0).mentionId.value)(obsAda.subjectId)
    assertResult(workA.authors(1).mentionId.value)(obsGrace.subjectId)
    assertResult(ada)(obsAda.normalizedValue)
    assertResult(srcA)(obsAda.source)
    assertResult(dblpRun)(obsAda.originRunId)
  }

  test(
    "workFieldPaths lists every sourceUrls value as doi and every sourceAuthorIds value as orcid"
  ) {
    assertResult(
      Vector(
        IdentifierNamespace.Doi -> "sourceUrls[0]",
        IdentifierNamespace.Doi -> "sourceUrls[1]",
        IdentifierNamespace.Orcid -> "authors[0].sourceAuthorIds[0]",
        IdentifierNamespace.Orcid -> "authors[1].sourceAuthorIds[0]"
      )
    )(ExactIdentifierObservation.workFieldPaths(workA))
  }

  test("ExactObservationOrigin names the schema version of its origin record") {
    assertResult("source-identifier-assertion-v1")(
      ExactObservationOrigin.originSchemaVersion(ExactObservationOrigin.SourceAssertion)
    )
    assertResult("work-v1")(
      ExactObservationOrigin.originSchemaVersion(ExactObservationOrigin.WorkField)
    )
  }

  // ---- eligibility ------------------------------------------------------------------------------

  test("only an indexed namespace with a normalized value can be observed") {
    import IdentifierNamespace._
    assertResult(Vector(Doi, OpenAlexWork, Orcid, OpenAlexAuthor))(ExactIdentifierRules.indexable)
    IdentifierNamespace.values.foreach { ns =>
      assertResult(ExactIdentifierRules.indexable.contains(ns), ns.wire)(
        ExactIdentifierRules.isIndexable(ns)
      )
    }
    assert(ExactIdentifierRules.isEligible(Doi, doiUrl))
    assert(!ExactIdentifierRules.isEligible(Doi, landing))
    assert(!ExactIdentifierRules.isEligible(Orcid, "0000-0002-1825-0098"))
    assert(!ExactIdentifierRules.isEligible(OpenAlexAuthor, "A9999999999"))
    assert(!ExactIdentifierRules.isEligible(OpenAlexAuthor, "fixture-openalex:A1"))
    assert(
      !ExactIdentifierRules.isEligible(OpenAlexInstitution, "https://openalex.org/I9000000001")
    )
    assert(!ExactIdentifierRules.isEligible(Mag, "9000000001"))
    assert(!ExactIdentifierRules.isEligible(null, doiUrl))
    assert(!ExactIdentifierRules.isEligible(Doi, null))
  }

  test(
    "an ineligible assertion gives no observation: unnormalized, fixture, sentinel, not indexed"
  ) {
    def from(a: SourceIdentifierAssertion) =
      ExactIdentifierObservation.fromAssertion(a, oaRun, exactProv(oaSource))
    val badChecksum = oaAssertion(
      SourceSubjectKind.Mention,
      oaMention.value,
      IdentifierNamespace.Orcid,
      "authorships[0].raw_orcid",
      "0000-0002-1825-0098"
    )
    val fixture = oaAssertion(
      SourceSubjectKind.Mention,
      oaMention.value,
      IdentifierNamespace.OpenAlexAuthor,
      "authorships[0].author.id",
      "fixture-openalex:A1"
    )
    val sentinel = oaAssertion(
      SourceSubjectKind.Mention,
      oaMention.value,
      IdentifierNamespace.OpenAlexAuthor,
      "authorships[0].author.id",
      "https://openalex.org/A9999999999"
    )
    val institution = oaAssertion(
      SourceSubjectKind.Institution,
      Samples.oaInstitutionId.value,
      IdentifierNamespace.OpenAlexInstitution,
      "authorships[0].institutions[0].id",
      "https://openalex.org/I9000000001"
    )
    val mag =
      oaAssertion(SourceSubjectKind.Work, oaWork.value, IdentifierNamespace.Mag, "ids.mag", "9")
    Vector(badChecksum, fixture, sentinel, institution, mag).foreach { a =>
      assert(from(a).errs.exists(_.path == "normalizedValue"), a.sourcePath)
    }
    val author = oaAssertion(
      SourceSubjectKind.Mention,
      oaMention.value,
      IdentifierNamespace.OpenAlexAuthor,
      "authorships[0].author.id",
      "https://openalex.org/A5000000001"
    )
    assertResult("A5000000001")(ok(from(author)).normalizedValue)
    val work = oaAssertion(
      SourceSubjectKind.Work,
      oaWork.value,
      IdentifierNamespace.OpenAlexWork,
      "id",
      "https://openalex.org/W9000000001"
    )
    assertResult("W9000000001")(ok(from(work)).normalizedValue)
  }

  test("a work field that does not normalize, or names no value, gives no observation") {
    def from(ns: IdentifierNamespace, path: String, work: WorkRecord = workA) =
      ExactIdentifierObservation.fromWorkField(work, ns, path, dblpRun, exactProv(srcA))
    assert(from(IdentifierNamespace.Doi, "sourceUrls[1]").errs.exists(_.path == "normalizedValue"))
    assert(from(IdentifierNamespace.Doi, "sourceUrls[2]").errs.exists(_.path == "sourcePath"))
    assert(
      from(IdentifierNamespace.Orcid, "authors[2].sourceAuthorIds[0]").errs.exists(
        _.path == "sourcePath"
      )
    )
    assert(
      from(IdentifierNamespace.Orcid, "authors[0].sourceAuthorIds[1]").errs.exists(
        _.path == "sourcePath"
      )
    )
    val bad = dblpWork(keyA, Vector(), None, Vector("Ada Example" -> Vector("0000-0002-1825-0098")))
    assert(
      from(IdentifierNamespace.Orcid, "authors[0].sourceAuthorIds[0]", bad).errs.exists(
        _.path == "normalizedValue"
      )
    )
  }

  test("a WORK_FIELD path has exactly one shape per namespace") {
    import IdentifierNamespace._
    val p = ExactIdentifierRules.workFieldPathProblem _
    assertResult(None)(p(Doi, "sourceUrls[0]"))
    assertResult(None)(p(Doi, "sourceUrls[123456789]"))
    assertResult(None)(p(Orcid, "authors[0].sourceAuthorIds[3]"))
    Vector(
      Doi -> "doi",
      Doi -> "sourceUrls",
      Doi -> "sourceUrls[01]",
      Doi -> "sourceUrls[0][1]",
      Doi -> "x.sourceUrls[0]",
      Doi -> "authors[0].sourceAuthorIds[0]",
      Orcid -> "sourceUrls[0]",
      Orcid -> "authors[0].sourceAuthorIds",
      Orcid -> "authors.sourceAuthorIds[0]",
      Orcid -> "authors[0].sourceAuthorIds[0].x",
      Orcid -> "sourceAuthorIds[0]",
      OpenAlexWork -> "sourceUrls[0]",
      OpenAlexAuthor -> "authors[0].sourceAuthorIds[0]",
      Doi -> "",
      Doi -> null
    ).foreach { case (ns, path) => assert(p(ns, path).isDefined, ns.wire + " " + path) }
  }

  test("the factories need the origin record's own source and policyVersion") {
    assert(
      ExactIdentifierObservation
        .fromAssertion(orcidObserved, oaRun, exactProv(srcA))
        .errs
        .exists(_.path == "provenance.sources")
    )
    assert(
      ExactIdentifierObservation
        .fromWorkField(workA, IdentifierNamespace.Doi, "sourceUrls[0]", dblpRun, exactProv(srcB))
        .errs
        .exists(_.path == "provenance.sources")
    )
    val modelOnly = ok(
      Provenance.create(
        "p",
        Vector(oaSource),
        None,
        oaRun,
        None,
        Some("example-model-v0"),
        None,
        None
      )
    )
    val noPolicy = ok(
      SourceIdentifierAssertion.derive(
        SourceSubjectKind.Work,
        oaWork.value,
        IdentifierNamespace.Doi,
        "doi",
        doiUrl,
        modelOnly
      )
    )
    assert(
      ExactIdentifierObservation
        .fromAssertion(noPolicy, oaRun, exactProv(oaSource))
        .errs
        .exists(_.path == "originPolicyVersion")
    )
    assert(ExactIdentifierObservation.fromAssertion(null, oaRun, exactProv(oaSource)).isLeft)
    assert(
      ExactIdentifierObservation
        .fromWorkField(null, IdentifierNamespace.Doi, "sourceUrls[0]", dblpRun, exactProv(srcA))
        .isLeft
    )
  }

  // ---- the stable ID --------------------------------------------------------------------------------

  test(
    "location identity: the run, producer and policy are not ID inputs; the path and origin are"
  ) {
    val rerun = ok(
      Provenance.create(
        "another-producer",
        Vector(oaSource),
        None,
        dblpRun,
        Some("another-policy-v9"),
        None,
        None,
        None
      )
    )
    val again = ok(ExactIdentifierObservation.fromAssertion(orcidObserved, dblpRun, rerun))
    assertResult(obsOrcidObserved.observationId)(again.observationId)
    assert(codec.write(again) != codec.write(obsOrcidObserved))
    assert(obsOaDoi.observationId != obsOaIdsDoi.observationId)
    assert(obsAda.observationId != obsGrace.observationId)
    assertResult(
      ok(
        StableIds.exactIdentifierObservationId(
          oaSource,
          ExactObservationOrigin.SourceAssertion,
          "doi",
          IdentifierNamespace.Doi
        )
      )
    )(obsOaDoi.observationId)
    assert(
      ok(
        StableIds.exactIdentifierObservationId(
          oaSource,
          ExactObservationOrigin.WorkField,
          "doi",
          IdentifierNamespace.Doi
        )
      ) != obsOaDoi.observationId
    )
  }

  test("a tampered observation ID or assertion ID is rejected with the expected value") {
    val e1 = errs(assertionFile)(replacing(_, "observationId", WString("eio1:" + "0" * 32)))
    assertResult(Vector("observationId"))(e1.map(_.path))
    assert(e1.head.message.contains(obsOrcidObserved.observationId.value))
    val e2 = errs(assertionFile)(replacing(_, "sourceAssertionId", WString("sia1:" + "0" * 32)))
    assertResult(Vector("sourceAssertionId"))(e2.map(_.path))
    assert(e2.head.message.contains(orcidObserved.assertionId.value))
    assert(errs(assertionFile)(replacing(_, "observationId", WString("eig1:" + "0" * 32))).nonEmpty)
  }

  // ---- validation rules ----------------------------------------------------------------------------

  test("the origin decides whether sourceAssertionId is present") {
    assert(
      hasError(errs(assertionFile)(replacing(_, "sourceAssertionId", WNull)), "sourceAssertionId")
    )
    assert(
      hasError(
        errs(workFieldFile)(
          replacing(_, "sourceAssertionId", WString(orcidObserved.assertionId.value))
        ),
        "sourceAssertionId"
      )
    )
    assert(
      hasError(
        errs(workFieldFile)(replacing(_, "originKind", WString("SOURCE_ASSERTION"))),
        "sourceAssertionId"
      )
    )
    assert(errs(workFieldFile)(replacing(_, "originKind", WString("DBLP_FIELD"))).nonEmpty)
  }

  test("a WORK_FIELD observation is checked against its path shape") {
    assert(hasError(errs(workFieldFile)(replacing(_, "sourcePath", WString("doi"))), "sourcePath"))
    assert(
      hasError(
        errs(workFieldFile)(replacing(_, "sourcePath", WString("sourceUrls[01]"))),
        "sourcePath"
      )
    )
  }

  test("a namespace that is not indexed, or the wrong subject kind, is a create failure") {
    Vector("mag", "ror", "openalex-institution", "openalex-topic", "openalex-ids-other").foreach {
      ns =>
        assert(
          hasError(errs(workFieldFile)(replacing(_, "namespace", WString(ns))), "namespace"),
          ns
        )
    }
    assert(
      hasError(errs(workFieldFile)(replacing(_, "subjectKind", WString("MENTION"))), "subjectKind")
    )
    assert(
      hasError(errs(assertionFile)(replacing(_, "subjectKind", WString("WORK"))), "subjectKind")
    )
    assert(errs(assertionFile)(replacing(_, "subjectKind", WString("RESEARCHER"))).nonEmpty)
  }

  test("normalizedValue must be the normalization of rawValue, and must exist") {
    val e1 = errs(workFieldFile)(replacing(_, "normalizedValue", WString("10.1234/synthetic.2")))
    assertResult(Vector("normalizedValue"))(e1.map(_.path))
    val e2 = errs(workFieldFile)(replacing(_, "rawValue", WString(landing)))
    assertResult(Vector("normalizedValue"))(e2.map(_.path))
    assert(e2.head.message.contains("does not normalize"))
    val e3 = errs(assertionFile)(replacing(_, "normalizedValue", WString("0000-0001-5109-3700")))
    assertResult(Vector("normalizedValue"))(e3.map(_.path))
    assert(
      hasError(
        errs(assertionFile)(replacing(_, "normalizedValue", WString("a b"))),
        "normalizedValue"
      )
    )
  }

  test("a WORK subject must be its source record's own work") {
    assert(
      hasError(
        errs(workFieldFile)(replacing(_, "subjectId", WString("dblp:" + keyB))),
        "subjectId"
      )
    )
    assert(
      hasError(errs(assertionFile)(replacing(_, "subjectId", WString("mnt1:xyz"))), "subjectId")
    )
  }

  test("provenance holds one dataset source, no pointer, a policyVersion and no model or prompt") {
    val two = WArray(
      Vector(SourceRef.toWire(oaSource), SourceRef.toWire(srcA))
    )
    assert(hasError(errs(assertionFile)(withProvenance(_, "sources", two)), "provenance.sources"))
    assert(
      hasError(
        errs(assertionFile)(withProvenance(_, "sourcesPointer", WString("x:y"))),
        "provenance.sourcesPointer"
      )
    )
    val noPolicy = errs(assertionFile) { o =>
      withProvenance(withProvenance(o, "policyVersion", WNull), "modelVersion", WString("m-v0"))
    }
    assert(hasError(noPolicy, "provenance.policyVersion"))
    assert(hasError(noPolicy, "provenance.modelVersion"))
    assert(
      hasError(
        errs(assertionFile)(withProvenance(_, "promptVersion", WString("p-v0"))),
        "provenance.promptVersion"
      )
    )
    val user =
      WArray(Vector(SourceRef.toWire(ok(SourceRef.create(SourceType.UserQuery, "s", "r")))))
    assert(
      errs(assertionFile)(withProvenance(_, "sources", user))
        .exists(_.path.startsWith("provenance.sources"))
    )
  }

  test("originPolicyVersion is a version label and originRunId a run ID") {
    assert(
      hasError(
        errs(assertionFile)(replacing(_, "originPolicyVersion", WString("a b"))),
        "originPolicyVersion"
      )
    )
    assert(
      hasError(
        errs(assertionFile)(replacing(_, "originPolicyVersion", WString(""))),
        "originPolicyVersion"
      )
    )
    assert(errs(assertionFile)(replacing(_, "originRunId", WString("run-x"))).nonEmpty)
  }

  test("rawValue keeps the assertion text rules: controls, surrogates, blank and length") {
    val high = String.valueOf(0xd800.toChar)
    Vector(doiUrl + "\n", "x" + high, " ", "https://doi.org/10.1/" + "a" * 600).foreach { raw =>
      assert(hasError(errs(workFieldFile)(replacing(_, "rawValue", WString(raw))), "rawValue"), raw)
    }
  }

  test("Unicode: precomposed and decomposed DOI spellings give one NFC key") {
    val composed = "https://doi.org/10.1234/CAF" + String.valueOf(0x00c9.toChar)
    val decomposed = "https://doi.org/10.1234/CAFE" + String.valueOf(0x0301.toChar)
    val w = dblpWork(keyA, Vector(composed, decomposed), None, Vector())
    val a = fromWork(w, IdentifierNamespace.Doi, "sourceUrls[0]")
    val b = fromWork(w, IdentifierNamespace.Doi, "sourceUrls[1]")
    assertResult("10.1234/caf" + String.valueOf(0x00e9.toChar))(a.normalizedValue)
    assertResult(a.normalizedValue)(b.normalizedValue)
    assert(a.observationId != b.observationId)
    assertResult(Right(a))(codec.read(codec.write(a)))
  }

  test("create never throws on null fields") {
    assert(
      codec
        .create(null, null, null, null, null, null, null, null, null, null, null, null)
        .isLeft
    )
    val o = obsDblpADoi
    assert(
      codec
        .create(
          o.observationId,
          o.namespace,
          o.normalizedValue,
          o.subjectKind,
          o.subjectId,
          o.originKind,
          o.sourceAssertionId,
          o.sourcePath,
          o.rawValue,
          o.originRunId,
          o.originPolicyVersion,
          null
        )
        .isLeft
    )
  }
}
