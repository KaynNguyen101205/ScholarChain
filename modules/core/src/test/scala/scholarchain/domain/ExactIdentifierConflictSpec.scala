package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import Fixtures._
import ExactSamples._
import scholarchain.domain.WireValue._

/** exact-identifier-conflict-v1 (C5, J04 output): golden bytes, the three PROPOSED kinds with their
  * counts and scope scalars (design 10 N2), the inline and oversize forms, the digest, the stable
  * ID and the LOW items C1 to C3. A conflict states a structural inconsistency only: it is never
  * evidence of duplicate records, of an identity or of a match, and no value is chosen. Every value
  * is synthetic. Shared test source for core and core212.
  */
class ExactIdentifierConflictSpec extends ExactGoldenSuite {

  private val codec = ExactIdentifierConflict

  private val fields = Vector(
    "schemaVersion",
    "conflictId",
    "kind",
    "namespace",
    "subjectKind",
    "sourceType",
    "snapshot",
    "recordId",
    "subjectId",
    "normalizedValue",
    "observationCount",
    "subjectCount",
    "recordCount",
    "valueCount",
    "memberLimit",
    "oversize",
    "memberDigest",
    "observationIds",
    "subjectIds",
    "normalizedValues",
    "provenance"
  )

  private val mvFile = "exact-identifier-conflict-multiple-values"
  private val krFile = "exact-identifier-conflict-records"
  private val ksFile = "exact-identifier-conflict-subjects"

  goldenChecks(codec, mvFile, multipleValues, fields)
  goldenChecks(codec, krFile, keyOnRecords, fields)
  goldenChecks(codec, ksFile, keyOnSubjects, fields)

  private def errs(file: String)(change: WObject => WObject) = decodeErrors(codec, file)(change)

  private def str(s: String): WireValue = WString(s)
  private def strs(v: Vector[String]): WireValue = WArray(v.map(s => WString(s)))

  // ---- the three kinds, as derived ---------------------------------------------------------------

  test("MULTIPLE_VALUES_ON_SUBJECT: one subject, one record, two or more values") {
    val c = multipleValues
    assertResult((1L, 1L, 2L, 2L))(
      (c.subjectCount, c.recordCount, c.valueCount, c.observationCount)
    )
    assertResult((Some(oaSource.recordId), Some(oaMention.value), None))(
      (c.recordId, c.subjectId, c.normalizedValue)
    )
    assertResult(Vector(oaMention.value))(c.subjectIds)
    assertResult(UnsignedUtf8.sorted(Vector(ada, otherOrcid)))(c.normalizedValues)
    assertResult(Vector(oaSource))(c.provenance.sources)
    assertResult((SourceType.OpenAlex, snapshot))((c.sourceType, c.snapshot))
  }

  test("KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT: one value on the works of two or more records") {
    val c = keyOnRecords
    assertResult((2L, 2L, 1L, 2L))(
      (c.subjectCount, c.recordCount, c.valueCount, c.observationCount)
    )
    assertResult((None, None, Some(doi)))((c.recordId, c.subjectId, c.normalizedValue))
    assertResult(Vector(workA.workId.value, workB.workId.value))(c.subjectIds)
    assertResult(Vector(doi))(c.normalizedValues)
    assertResult(Vector(srcA, srcB))(c.provenance.sources)
  }

  test("KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD: one value on two or more subjects of one record") {
    val c = keyOnSubjects
    assertResult((2L, 1L, 1L, 2L))(
      (c.subjectCount, c.recordCount, c.valueCount, c.observationCount)
    )
    assertResult((Some(keyA), None, Some(ada)))((c.recordId, c.subjectId, c.normalizedValue))
    assertResult(UnsignedUtf8.sorted(Vector(obsAda.subjectId, obsGrace.subjectId)))(c.subjectIds)
    assertResult(Vector(srcA))(c.provenance.sources)
  }

  test("the kind's condition is enforced: one value, one record or one subject is not a conflict") {
    assert(
      conflict(ExactConflictKind.MultipleValuesOnSubject, Vector(obsOaDoi, obsOaIdsDoi), 4).errs
        .exists(_.path == "valueCount")
    )
    assert(
      conflict(
        ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot,
        Vector(obsOaDoi, obsOaIdsDoi),
        4
      ).errs
        .exists(_.path == "recordCount")
    )
    assert(conflict(ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord, Vector(obsAda), 4).isLeft)
    assert(conflict(ExactConflictKind.MultipleValuesOnSubject, Vector(obsAda, obsGrace), 4).isLeft)
    assert(
      conflict(
        ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot,
        Vector(obsDblpADoi, obsAda),
        4
      ).isLeft
    )
    assert(
      conflict(
        ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot,
        Vector(obsDblpADoi, obsOaDoi),
        4
      ).isLeft
    )
    assert(conflict(null, Vector(obsAda, obsGrace), 4).isLeft)
    assert(conflict(ExactConflictKind.MultipleValuesOnSubject, Vector(), 4).isLeft)
  }

  test("applies is the closed table: which kinds exist for which namespaces") {
    import ExactConflictKind._
    import IdentifierNamespace._
    val expected: Map[ExactConflictKind, Set[IdentifierNamespace]] = Map(
      MultipleValuesOnSubject -> Set(Doi, OpenAlexWork, Orcid, OpenAlexAuthor),
      KeyOnMultipleRecordsOfOneSnapshot -> Set(Doi, OpenAlexWork),
      KeyOnMultipleSubjectsOfOneRecord -> Set(Orcid, OpenAlexAuthor)
    )
    for { k <- ExactConflictKind.values; ns <- IdentifierNamespace.values } {
      assertResult(expected(k).contains(ns), k.wire + " " + ns.wire)(
        ExactConflictKind.applies(k, ns)
      )
    }
    assert(!ExactConflictKind.applies(null, Doi))
    assert(!ExactConflictKind.applies(MultipleValuesOnSubject, null))
    assert(
      conflict(KeyOnMultipleSubjectsOfOneRecord, Vector(obsDblpADoi, obsDblpBDoi), 4).isLeft
    )
  }

  test("a kind that does not apply to the namespace is rejected") {
    assert(
      hasError(
        errs(krFile)(replacing(_, "kind", str("KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD"))),
        "kind"
      )
    )
    assert(
      hasError(
        errs(ksFile)(replacing(_, "kind", str("KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT"))),
        "kind"
      )
    )
    assert(errs(ksFile)(replacing(_, "kind", str("DUPLICATE_RECORD"))).nonEmpty)
  }

  // ---- scope scalars and counts per kind (10 N2) ----------------------------------------------------

  test("each kind sets exactly its scope scalars") {
    assert(hasError(errs(mvFile)(replacing(_, "normalizedValue", str(ada))), "normalizedValue"))
    assert(hasError(errs(mvFile)(replacing(_, "recordId", WNull)), "recordId"))
    assert(hasError(errs(mvFile)(replacing(_, "subjectId", WNull)), "subjectId"))
    assert(hasError(errs(krFile)(replacing(_, "recordId", str(keyA))), "recordId"))
    assert(hasError(errs(krFile)(replacing(_, "subjectId", str(workA.workId.value))), "subjectId"))
    assert(hasError(errs(krFile)(replacing(_, "normalizedValue", WNull)), "normalizedValue"))
    assert(hasError(errs(ksFile)(replacing(_, "subjectId", str(obsAda.subjectId))), "subjectId"))
    assert(hasError(errs(ksFile)(replacing(_, "recordId", WNull)), "recordId"))
    assert(hasError(errs(ksFile)(replacing(_, "normalizedValue", WNull)), "normalizedValue"))
  }

  test("each kind fixes its counts") {
    assert(hasError(errs(mvFile)(replacing(_, "subjectCount", WNumber("2"))), "subjectCount"))
    assert(hasError(errs(mvFile)(replacing(_, "recordCount", WNumber("2"))), "recordCount"))
    assert(hasError(errs(mvFile)(replacing(_, "valueCount", WNumber("1"))), "valueCount"))
    assert(hasError(errs(krFile)(replacing(_, "valueCount", WNumber("2"))), "valueCount"))
    assert(hasError(errs(krFile)(replacing(_, "recordCount", WNumber("1"))), "recordCount"))
    assert(hasError(errs(ksFile)(replacing(_, "recordCount", WNumber("2"))), "recordCount"))
    assert(hasError(errs(ksFile)(replacing(_, "subjectCount", WNumber("1"))), "subjectCount"))
    assert(
      hasError(errs(ksFile)(replacing(_, "observationCount", WNumber("1"))), "observationCount")
    )
    assert(errs(ksFile)(replacing(_, "observationCount", WNumber("-2"))).nonEmpty)
    assert(errs(ksFile)(replacing(_, "observationCount", WString("2"))).nonEmpty)
  }

  test(
    "KEY_ON_MULTIPLE_RECORDS: subjectCount equals recordCount, and each subject is a work of the source"
  ) {
    val e = errs(krFile) { o =>
      replacing(replacing(o, "subjectCount", WNumber("3")), "observationCount", WNumber("3"))
    }
    assert(hasError(e, "subjectCount"))
    val foreign = errs(krFile)(
      replacing(
        _,
        "subjectIds",
        strs(UnsignedUtf8.sorted(Vector(workA.workId.value, oaWork.value)))
      )
    )
    assert(foreign.exists(_.path.startsWith("subjectIds")))
  }

  // ---- C3 -------------------------------------------------------------------------------------------

  test("C3: a WORK MULTIPLE_VALUES subject is workId(sourceType, recordId)") {
    val otherDoi = oaAssertion(
      SourceSubjectKind.Work,
      oaWork.value,
      IdentifierNamespace.Doi,
      "ids.doi",
      "https://doi.org/10.1234/synthetic.2"
    )
    val c = ok(
      conflict(
        ExactConflictKind.MultipleValuesOnSubject,
        Vector(obsOaDoi, fromAssertion(otherDoi)),
        4
      )
    )
    assertResult(Some(oaWork.value))(c.subjectId)
    val doc = parse(codec.write(c)).asInstanceOf[WObject]
    val tampered = codec.decode(replacing(doc, "recordId", str("W9000000002"))).errs
    assert(hasError(tampered, "subjectId"))
    assert(tampered.exists(_.message.contains("must be the work of the asserting source record")))
  }

  test("C3: sourceType is a dataset source with a work namespace") {
    Vector("ORCID", "USER_QUERY", "SCHOLARCHAIN_DERIVED").foreach { st =>
      assert(hasError(errs(ksFile)(replacing(_, "sourceType", str(st))), "sourceType"), st)
    }
    assert(errs(ksFile)(replacing(_, "sourceType", str("dblp"))).nonEmpty)
  }

  test("C3: provenance.sources is sorted by (sourceType, snapshot, recordId) under UnsignedUtf8") {
    val reversed = WArray(Vector(SourceRef.toWire(srcB), SourceRef.toWire(srcA)))
    assert(hasError(errs(krFile)(withProvenance(_, "sources", reversed)), "provenance.sources"))
    val wrong = WArray(Vector(SourceRef.toWire(srcB)))
    assert(hasError(errs(ksFile)(withProvenance(_, "sources", wrong)), "provenance.sources"))
    val a = ok(SourceRef.create(SourceType.Dblp, "s", "b"))
    val b = ok(SourceRef.create(SourceType.Dblp, "s", "a"))
    val c = ok(SourceRef.create(SourceType.Dblp, "r", "z"))
    val d = ok(SourceRef.create(SourceType.OpenAlex, "a", "a"))
    assertResult(Vector(c, b, a, d))(ExactIdentifierRules.sortedSources(Vector(d, a, b, c, a)))
  }

  // ---- inline and oversize ---------------------------------------------------------------------------

  test("inline lists are complete, sorted and distinct, and a present scalar is its list") {
    assert(
      hasError(
        errs(krFile)(replacing(_, "subjectIds", strs(keyOnRecords.subjectIds.reverse))),
        "subjectIds"
      )
    )
    assert(
      hasError(
        errs(krFile)(o =>
          replacing(
            o,
            "observationIds",
            WArray(field(o, "observationIds").asInstanceOf[WArray].items.reverse)
          )
        ),
        "observationIds"
      )
    )
    assert(
      hasError(
        errs(mvFile)(
          replacing(_, "normalizedValues", strs(multipleValues.normalizedValues.reverse))
        ),
        "normalizedValues"
      )
    )
    assert(
      hasError(
        errs(mvFile)(replacing(_, "normalizedValues", strs(Vector(ada)))),
        "normalizedValues"
      )
    )
    assert(
      hasError(
        errs(ksFile)(replacing(_, "normalizedValues", strs(Vector(otherOrcid)))),
        "normalizedValues"
      )
    )
    assert(
      hasError(
        errs(mvFile)(replacing(_, "subjectIds", strs(Vector(obsAda.subjectId)))),
        "subjectIds"
      )
    )
    assert(
      hasError(errs(ksFile)(replacing(_, "observationIds", WArray(Vector()))), "observationIds")
    )
    assert(
      hasError(
        errs(ksFile)(replacing(_, "normalizedValues", strs(Vector("a b")))),
        "normalizedValues[0]"
      )
    )
  }

  test(
    "an oversize conflict empties every list, keeps scalars and counts, and points at its observations"
  ) {
    val over =
      ok(conflict(ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord, Vector(obsAda, obsGrace), 2))
    assert(!over.oversize)
    val extra = dblpWork(
      keyA,
      Vector(),
      None,
      Vector(
        "Ada Example" -> Vector(ada),
        "Grace Example" -> Vector(ada),
        "Lin Example" -> Vector(ada)
      )
    )
    val three = Vector(0, 1, 2).map(i =>
      fromWork(extra, IdentifierNamespace.Orcid, "authors[" + i + "].sourceAuthorIds[0]")
    )
    val c = ok(conflict(ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord, three, 2))
    assert(c.oversize)
    assertResult((Vector(), Vector(), Vector()))(
      (c.observationIds, c.subjectIds, c.normalizedValues)
    )
    assertResult((3L, 3L, 1L, 1L))(
      (c.observationCount, c.subjectCount, c.recordCount, c.valueCount)
    )
    assertResult((Some(keyA), Some(ada)))((c.recordId, c.normalizedValue))
    assertResult(Vector())(c.provenance.sources)
    assertResult(Some("observations-by-conflict:" + c.conflictId.value))(
      c.provenance.sourcesPointer
    )
    val inline = ok(conflict(ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord, three, 3))
    assertResult(inline.conflictId)(c.conflictId)
    val b = ExactMemberDigest.conflictBuilder()
    UnsignedUtf8
      .sorted(three.map(_.observationId.value))
      .foreach(v => ok(b.add(ok(ExactObservationId.parse(v)))))
    assertResult(inline.memberDigest)(b.result)
    assertResult(Right(c))(
      ExactIdentifierConflict.oversize(
        ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord,
        IdentifierNamespace.Orcid,
        SourceType.Dblp,
        snapshot,
        Some(keyA),
        None,
        Some(ada),
        3L,
        3L,
        1L,
        1L,
        b.result,
        2,
        producer,
        exactRun,
        exactPolicy
      )
    )
    val doc = parse(codec.write(c)).asInstanceOf[WObject]
    assert(
      hasError(
        codec.decode(replacing(doc, "subjectIds", strs(inline.subjectIds))).errs,
        "subjectIds"
      )
    )
    assert(
      hasError(
        codec.decode(replacing(doc, "normalizedValues", strs(Vector(ada)))).errs,
        "normalizedValues"
      )
    )
    assert(
      hasError(
        codec.decode(replacing(doc, "observationIds", Enc.ids(inline.observationIds))).errs,
        "observationIds"
      )
    )
    assert(
      hasError(
        codec.decode(withProvenance(doc, "sources", WArray(Vector(SourceRef.toWire(srcA))))).errs,
        "provenance.sources"
      )
    )
    assert(
      hasError(
        codec.decode(withProvenance(doc, "sourcesPointer", str("observations-by-conflict:x"))).errs,
        "provenance.sourcesPointer"
      )
    )
    assert(hasError(codec.decode(replacing(doc, "memberLimit", WNumber("3"))).errs, "oversize"))
  }

  test("C1: an inline conflict carries no pointer") {
    assert(
      hasError(
        errs(ksFile)(
          withProvenance(
            _,
            "sourcesPointer",
            str("observations-by-conflict:" + keyOnSubjects.conflictId.value)
          )
        ),
        "provenance.sourcesPointer"
      )
    )
  }

  test("C2: provenance requires policyVersion, and no model or prompt version") {
    val e = errs(mvFile) { o =>
      withProvenance(withProvenance(o, "policyVersion", WNull), "modelVersion", str("m-v0"))
    }
    assert(hasError(e, "provenance.policyVersion"))
    assert(hasError(e, "provenance.modelVersion"))
    assert(
      hasError(
        errs(krFile)(withProvenance(_, "promptVersion", str("p-v0"))),
        "provenance.promptVersion"
      )
    )
  }

  test("the digest and the conflict ID are recomputed") {
    assert(
      hasError(
        errs(mvFile)(replacing(_, "memberDigest", str("sha256:" + "0" * 64))),
        "memberDigest"
      )
    )
    val e = errs(krFile)(replacing(_, "conflictId", str("exc1:" + "0" * 32)))
    assertResult(Vector("conflictId"))(e.map(_.path))
    assert(e.head.message.contains(keyOnRecords.conflictId.value))
    assert(
      hasError(errs(krFile)(replacing(_, "snapshot", str("synthetic-snapshot-2"))), "conflictId")
    )
    assert(errs(krFile)(replacing(_, "conflictId", str("eig1:" + "0" * 32))).nonEmpty)
  }

  test("the namespace is indexed and fixes the subject kind") {
    assert(hasError(errs(krFile)(replacing(_, "namespace", str("mag"))), "namespace"))
    assert(hasError(errs(ksFile)(replacing(_, "subjectKind", str("WORK"))), "subjectKind"))
  }

  test("the ID distinguishes kinds and scopes with the same observations") {
    val ids = Vector(multipleValues, keyOnRecords, keyOnSubjects).map(_.conflictId)
    assertResult(3)(ids.distinct.size)
    val viaRecords = ok(
      StableIds.exactIdentifierConflictId(
        ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot,
        IdentifierNamespace.Doi,
        SourceType.Dblp,
        snapshot,
        None,
        None,
        Some(doi),
        2L,
        keyOnRecords.memberDigest
      )
    )
    assertResult(keyOnRecords.conflictId)(viaRecords)
    val viaMv = ok(
      StableIds.exactIdentifierConflictId(
        ExactConflictKind.MultipleValuesOnSubject,
        IdentifierNamespace.Doi,
        SourceType.Dblp,
        snapshot,
        None,
        None,
        Some(doi),
        2L,
        keyOnRecords.memberDigest
      )
    )
    assert(viaMv != viaRecords)
  }

  test("create never throws on null fields") {
    assert(
      codec
        .create(null, null, null, null, null, null, null, null, null, 0L, 0L, 0L, 0L, 0, false,
          null, null, null, null, null)
        .isLeft
    )
  }
}
