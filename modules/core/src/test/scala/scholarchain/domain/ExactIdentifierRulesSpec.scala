package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite
import upickle.default.{read, write}

import Fixtures._
import ExactSamples._
import scholarchain.domain.WireValue._

/** The shared C5 rules: the ID vectors written by the retained independent generator, the ID kinds,
  * the enums, ExactMemberDigest and its Builder, the registries, and the vocabulary rule that no C5
  * field or method implies verification, identity or a match. Shared test source for core and
  * core212.
  */
class ExactIdentifierRulesSpec extends AnyFunSuite {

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

  private def str(v: WireValue): String = v.asInstanceOf[WString].value

  private val vectors: Vector[Vec] = {
    val root =
      parse(resource("domain/exact-identifier-id-vectors.synthetic.json")).asInstanceOf[WObject]
    assertResult(WBool(true))(field(root, "synthetic"))
    field(root, "vectors").asInstanceOf[WArray].items.map { item =>
      val o = item.asInstanceOf[WObject]
      def f(k: String) = field(o, k)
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

  private def vector(name: String): String =
    vectors.find(_.name == name).getOrElse(fail("no vector " + name)).id

  // ---- vectors ------------------------------------------------------------------------------------

  test("the vectors match the framing, hash and ID or digest of IdHash") {
    assertResult(22)(vectors.size)
    assertResult(vectors.size)(vectors.map(_.name).distinct.size)
    vectors.foreach { v =>
      val pre = IdHash.preimage(v.tag, v.version, v.fields)
      assertResult(v.preimageHex, v.name)(IdHash.hex(pre))
      assertResult(v.preimage, v.name)(new String(pre, "UTF-8"))
      assertResult(v.sha256, v.name)(IdHash.hex(IdHash.sha256(pre)))
      if (v.id.startsWith("sha256:")) assertResult(v.id, v.name)("sha256:" + v.sha256)
      else
        assertResult(v.id, v.name)(IdHash.id(v.id.takeWhile(_ != ':'), v.tag, v.version, v.fields))
    }
  }

  test("the worked example preimage of an observation ID") {
    assertResult(
      "41:scholarchain.exact-identifier-observation,2:v1,4:DBLP,20:synthetic-snapshot-1," +
        "25:conf/synthetic/ExactA2024,10:WORK_FIELD,13:sourceUrls[0],3:doi,"
    )(vectors.find(_.name == "observation-dblp-a-doi").get.preimage)
  }

  test("the typed constructors and the samples reproduce every vector") {
    assertResult(vector("observation-oa-orcid-observed"))(obsOrcidObserved.observationId.value)
    assertResult(vector("observation-oa-orcid-author"))(obsOrcidAuthor.observationId.value)
    assertResult(vector("observation-dblp-a-doi"))(obsDblpADoi.observationId.value)
    assertResult(vector("observation-dblp-b-doi"))(obsDblpBDoi.observationId.value)
    assertResult(vector("observation-oa-doi"))(obsOaDoi.observationId.value)
    assertResult(vector("observation-oa-ids-doi"))(obsOaIdsDoi.observationId.value)
    assertResult(vector("observation-dblp-a-ada"))(obsAda.observationId.value)
    assertResult(vector("observation-dblp-a-grace"))(obsGrace.observationId.value)
    assertResult(vector("assertion-oa-orcid-observed"))(orcidObserved.assertionId.value)
    assertResult(vector("assertion-oa-orcid-author"))(orcidAuthor.assertionId.value)
    assertResult(vector("assertion-oa-doi"))(oaDoi.assertionId.value)
    assertResult(vector("assertion-oa-ids-doi"))(oaIdsDoi.assertionId.value)
    assertResult(vector("group-digest-doi-inline"))(doiGroup.memberDigest)
    assertResult(vector("group-doi-inline"))(doiGroup.groupId.value)
    assertResult(vector("group-doi-oversize"))(doiGroupOversize.groupId.value)
    assertResult(vector("conflict-digest-multiple-values"))(multipleValues.memberDigest)
    assertResult(vector("conflict-multiple-values"))(multipleValues.conflictId.value)
    assertResult(vector("conflict-digest-records"))(keyOnRecords.memberDigest)
    assertResult(vector("conflict-records"))(keyOnRecords.conflictId.value)
    assertResult(vector("conflict-digest-subjects"))(keyOnSubjects.memberDigest)
    assertResult(vector("conflict-subjects"))(keyOnSubjects.conflictId.value)
  }

  test("the group and conflict digests of one ID set differ by their tags") {
    val ids = doiObservations.map(_.observationId)
    assert(ok(ExactMemberDigest.group(ids)) != ok(ExactMemberDigest.conflict(ids)))
    assertResult("scholarchain.exact-identifier-group-members")(ExactMemberDigest.GroupTag)
    assertResult("scholarchain.exact-identifier-conflict-members")(ExactMemberDigest.ConflictTag)
  }

  // ---- ExactMemberDigest -----------------------------------------------------------------------------

  private def oid(c: Char): ExactObservationId = ok(
    ExactObservationId.parse("eio1:" + c.toString * 32)
  )

  test("the Builder equals the vector function, which sorts and drops repeats") {
    val ids = Vector(oid('c'), oid('a'), oid('b'), oid('a'))
    val b = ExactMemberDigest.groupBuilder()
    Vector('a', 'b', 'c').foreach(c => ok(b.add(oid(c))))
    assertResult(3L)(b.count)
    assertResult(ok(ExactMemberDigest.group(ids)))(b.result)
    val pre = IdHash.preimage(
      ExactMemberDigest.GroupTag,
      "v1",
      Vector("a", "b", "c").map(c => "eio1:" + c * 32)
    )
    assertResult("sha256:" + IdHash.hex(IdHash.sha256(pre)))(b.result)
  }

  test("the Builder refuses out-of-order, repeated and null input, and input after result") {
    val b = ExactMemberDigest.conflictBuilder()
    ok(b.add(oid('b')))
    assert(b.add(oid('a')).isLeft)
    assert(b.add(oid('b')).isLeft)
    assert(b.add(null).isLeft)
    ok(b.add(oid('c')))
    assertResult(2L)(b.count)
    val first = b.result
    assertResult(first)(b.result)
    assert(b.add(oid('d')).isLeft)
    assertResult(first)(b.result)
    assert(ExactMemberDigest.group(null).isLeft)
    assert(ExactMemberDigest.group(Vector(null)).isLeft)
  }

  // ---- ID kinds and formulas -------------------------------------------------------------------------

  test("the new ID kinds have their own grammar, are not node IDs, and are not reserved prefixes") {
    val eio = obsDblpADoi.observationId.value
    val eig = doiGroup.groupId.value
    val exc = keyOnRecords.conflictId.value
    assert(ExactObservationId.isValid(eio) && !ExactObservationId.isValid(eig))
    assert(ExactGroupId.isValid(eig) && !ExactGroupId.isValid(exc))
    assert(ExactConflictId.isValid(exc) && !ExactConflictId.isValid(eio))
    assert(!ExactObservationId.isValid("eio1:" + "A" * 32))
    assert(!ExactGroupId.isValid("eig1:" + "0" * 31))
    assert(!ExactConflictId.isValid(null))
    Vector(eio, eig, exc).foreach { id =>
      assert(!WorkId.isValid(id) && !MentionId.isValid(id) && !ResearcherId.isValid(id), id)
      assert(!MatchDecisionId.isValid(id) && !SourceAssertionId.isValid(id), id)
    }
    Vector("eio1", "eig1", "exc1").foreach(p => assert(!IdGrammar.ReservedPrefixes.contains(p), p))
    // As RR5 for sia1 and sas1: the open-namespace kinds still accept these strings, so existing
    // codecs keep their input domain. The C5 records use typed fields, so the two never meet.
    assert(InstitutionId.isValid(eig) && TopicId.isValid(exc) && VenueId.isValid(eio))
  }

  test("a bad input to an ID formula is a Left, never an exception") {
    import IdentifierNamespace._
    val o = ExactObservationOrigin.WorkField
    assert(StableIds.exactIdentifierObservationId(null, o, "doi", Doi).isLeft)
    assert(StableIds.exactIdentifierObservationId(srcA, null, "doi", Doi).isLeft)
    assert(StableIds.exactIdentifierObservationId(srcA, o, "a..b", Doi).isLeft)
    assert(StableIds.exactIdentifierObservationId(srcA, o, "doi", null).isLeft)
    val d = doiGroup.memberDigest
    assert(StableIds.exactIdentifierGroupId(null, doi, 2L, d).isLeft)
    assert(StableIds.exactIdentifierGroupId(Doi, "a b", 2L, d).isLeft)
    assert(StableIds.exactIdentifierGroupId(Doi, doi, -1L, d).isLeft)
    assert(StableIds.exactIdentifierGroupId(Doi, doi, 2L, "sha256:x").isLeft)
    assert(StableIds.exactIdentifierGroupId(Doi, doi, Limits.MaxCount + 1, d).isLeft)
    val k = ExactConflictKind.MultipleValuesOnSubject
    assert(
      StableIds
        .exactIdentifierConflictId(null, Doi, SourceType.Dblp, "s", None, None, None, 2L, d)
        .isLeft
    )
    assert(StableIds.exactIdentifierConflictId(k, Doi, null, "s", None, None, None, 2L, d).isLeft)
    assert(
      StableIds
        .exactIdentifierConflictId(k, Doi, SourceType.Dblp, "", None, None, None, 2L, d)
        .isLeft
    )
    assert(
      StableIds
        .exactIdentifierConflictId(k, Doi, SourceType.Dblp, "s", Some(""), None, None, 2L, d)
        .isLeft
    )
    assert(
      StableIds
        .exactIdentifierConflictId(k, Doi, SourceType.Dblp, "s", None, null, None, 2L, d)
        .isLeft
    )
    assert(
      StableIds
        .exactIdentifierConflictId(k, Doi, SourceType.Dblp, "s", None, None, None, 2L, "x")
        .isLeft
    )
  }

  // ---- enums ---------------------------------------------------------------------------------------

  test("ExactObservationOrigin and ExactConflictKind wire values are frozen") {
    assertResult(Vector("SOURCE_ASSERTION", "WORK_FIELD"))(
      ExactObservationOrigin.values.map(_.wire)
    )
    assertResult(
      Vector(
        "MULTIPLE_VALUES_ON_SUBJECT",
        "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT",
        "KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD"
      )
    )(ExactConflictKind.values.map(_.wire))
  }

  test("the new enums have distinct wire values, no UNKNOWN member, and a strict codec") {
    Vector(ExactObservationOrigin.values, ExactConflictKind.values).foreach { vs =>
      assertResult(vs.size)(vs.map(_.wire).distinct.size)
      assert(!vs.exists(_.wire.contains("UNKNOWN")))
    }
    assertResult("\"WORK_FIELD\"")(write(ExactObservationOrigin.WorkField: ExactObservationOrigin))
    ExactConflictKind.values.foreach(v =>
      assertResult(v)(read[ExactConflictKind]("\"" + v.wire + "\""))
    )
    assert(ExactObservationOrigin.parse("work_field").isLeft)
    assert(ExactConflictKind.parse("DUPLICATE").errs.contains("expected one of"))
    intercept[Exception](read[ExactConflictKind]("\"MATCH\""))
  }

  // ---- registries ------------------------------------------------------------------------------------

  test("the C5 registry is separate, and the existing registries are unchanged") {
    assertResult(
      Vector(
        "exact-identifier-observation-v1",
        "exact-identifier-group-v1",
        "exact-identifier-conflict-v1"
      )
    )(ExactIdentifierContracts.schemaVersions)
    assertResult(20)(DomainContracts.records.size)
    ExactIdentifierContracts.schemaVersions.foreach { v =>
      assert(!DomainContracts.schemaVersions.contains(v), v)
      assert(!SourceAssertionContracts.schemaVersions.contains(v), v)
    }
    assertResult(Vector("source-identifier-assertion-v1", "source-association-v1"))(
      SourceAssertionContracts.schemaVersions
    )
  }

  // ---- vocabulary --------------------------------------------------------------------------------------

  private val forbidden = Vector(
    "verif",
    "validated",
    "confirm",
    "confiden",
    "identity",
    "match",
    "canonical",
    "resolv",
    "decision",
    "winner",
    "sameas",
    "researcher",
    "score",
    "truth"
  )

  private def offending(name: String): Vector[String] = {
    val n = name.toLowerCase(java.util.Locale.ROOT)
    forbidden.filter(n.contains)
  }

  test("no C5 wire key implies verification, identity or a match") {
    val goldenKeys = Vector(
      "exact-identifier-observation-assertion",
      "exact-identifier-observation-work-field",
      "exact-identifier-group",
      "exact-identifier-group-oversize",
      "exact-identifier-conflict-multiple-values",
      "exact-identifier-conflict-records",
      "exact-identifier-conflict-subjects"
    ).flatMap(f => keys(goldenObject(f))).distinct
    assert(goldenKeys.contains("originPolicyVersion") && goldenKeys.contains("valueCount"))
    goldenKeys.foreach(k => assert(offending(k).isEmpty, k))
    (ExactObservationOrigin.values.map(_.wire) ++ ExactConflictKind.values.map(_.wire)).foreach {
      w => assert(offending(w).isEmpty, w)
    }
  }

  private val c5Classes: Vector[Class[_]] = Vector(
    classOf[ExactIdentifierObservation],
    classOf[ExactIdentifierGroup],
    classOf[ExactIdentifierConflict],
    classOf[ExactGroupMember],
    classOf[ExactMemberDigest.Builder],
    ExactIdentifierObservation.getClass,
    ExactIdentifierGroup.getClass,
    ExactIdentifierConflict.getClass,
    ExactGroupMember.getClass,
    ExactMemberDigest.getClass,
    ExactIdentifierRules.getClass,
    ExactIdentifierContracts.getClass,
    ExactObservationOrigin.getClass,
    ExactConflictKind.getClass
  )

  test("no C5 method name implies verification, identity or a match") {
    c5Classes.foreach { c =>
      // JVM serialization hooks that a compiler adds to an object (Scala 2.12 adds readResolve).
      val jvmHooks = Set("readResolve", "writeReplace")
      c.getDeclaredMethods.map(_.getName).filterNot(n => n.contains("$") || jvmHooks(n)).foreach {
        m =>
          assert(offending(m).isEmpty, c.getName + "." + m)
      }
    }
  }

  test("no C5 method returns a researcher, an external or anchor ID, or a match type") {
    val banned = Vector(
      "ResearcherId",
      "CanonicalResearcher",
      "ExternalId",
      "AnchorKey",
      "MatchDecision",
      "MatchOutcome",
      "AuthorshipRecord"
    )
    c5Classes.foreach { c =>
      c.getMethods.foreach { m =>
        val t = m.getGenericReturnType.getTypeName
        banned.foreach(b => assert(!t.contains(b), c.getName + "." + m.getName + ": " + t))
      }
    }
  }
}
