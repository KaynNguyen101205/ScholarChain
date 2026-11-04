package scholarchain.contracts

import java.lang.reflect.Modifier

import scala.jdk.CollectionConverters._

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._

import ContractSupport._

// Independent contract tests for the C5 exact-identifier contracts (Phase 4D, work order
// 4D-TEST-CONTRACTS-1): exact-identifier-observation-v1, exact-identifier-group-v1 and
// exact-identifier-conflict-v1. Build variant: contractTests, Scala 3, against `core` only. Scala
// 2.12 (core212) is not tested here.
//
// Expected values come from contracts/exact-identifier-vectors.independent.json, written by
// tests/contracts/tools/gen_exact_identifier_vectors.py (python3 -I -B, standard library only). That
// script implements the frozen design (phase-4d 03, then 08 section 1, then 10 N1, N2, N5 and N8,
// then 11 C1 to C3; the later text wins) and shares no code with modules/core or with the
// domain-engineer's generator and goldens. Every test goes through the public core API and none
// uses core's module-local test code. A failing test here marks a defect in core, owned by
// domain-engineer, and is left in place.
class ExactIdentifierContractSpec extends AnyFunSuite {

  private val resource = "contracts/exact-identifier-vectors.independent.json"
  private lazy val doc: ujson.Value = ujson.read(resourceText(resource))

  private def section(n: String): Vector[ujson.Value] = doc(n).arr.toVector
  private def name(v: ujson.Value): String = v("name").str

  /** Space-separated UTF-16 code units in hex, so any code point survives the JSON file. */
  private def units(v: ujson.Value): String = {
    val text = v.str
    if (text.isEmpty) ""
    else {
      val sb = new java.lang.StringBuilder
      text.split(" ").foreach(h => sb.append(Integer.parseInt(h, 16).toChar))
      sb.toString
    }
  }

  private def optUnits(v: ujson.Value): Option[String] = if (v.isNull) None else Some(units(v))
  private def optStr(v: ujson.Value): Option[String] = if (v.isNull) None else Some(v.str)

  private val c = doc("constants")
  private val dblpSnap = c("dblpSnapshot").str
  private val oaSnap = c("openalexSnapshot").str
  private def run(key: String): RunId = right(RunId.parse(c(key).str))
  private val runJ01 = run("runJ01")
  private val runJ02 = run("runJ02")
  private val runJ03 = run("runJ03")
  private val runJ04 = run("runJ04")
  private val dblpPolicy = c("dblpPolicy").str
  private val oaPolicy = c("openalexPolicy").str
  private val exactPolicy = c("exactPolicy").str
  private val j01Producer = c("j01Producer").str
  private val j03Producer = c("j03Producer").str
  private val j04Producer = c("j04Producer").str
  private val groupPointer = c("groupPointerPrefix").str
  private val conflictPointer = c("conflictPointerPrefix").str

  private val Doi = IdentifierNamespace.Doi
  private val Orcid = IdentifierNamespace.Orcid
  private val Work = SourceSubjectKind.Work
  private val Mention = SourceSubjectKind.Mention
  private val SA = ExactObservationOrigin.SourceAssertion
  private val WF = ExactObservationOrigin.WorkField
  private val MV = ExactConflictKind.MultipleValuesOnSubject
  private val KR = ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot
  private val KS = ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord

  private def src(t: SourceType, snap: String, rec: String): SourceRef =
    right(SourceRef.create(t, snap, rec))
  private def dblp(rec: String): SourceRef = src(SourceType.Dblp, dblpSnap, rec)
  private def oa(rec: String): SourceRef = src(SourceType.OpenAlex, oaSnap, rec)

  private def provE(
      producer: String,
      sources: Vector[SourceRef],
      pointer: Option[String],
      runId: RunId,
      policy: Option[String],
      model: Option[String] = None,
      prompt: Option[String] = None
  ): Either[Vector[ValidationError], Provenance] =
    Provenance.create(producer, sources, pointer, runId, policy, model, prompt, None)

  private def obsProv(s: SourceRef): Provenance =
    right(provE(j03Producer, Vector(s), None, runJ03, Some(exactPolicy)))

  private def ns(w: String): IdentifierNamespace = rightE(IdentifierNamespace.parse(w))
  private def kindOf(w: String): ExactConflictKind = rightE(ExactConflictKind.parse(w))
  private def oid(v: String): ExactObservationId = right(ExactObservationId.parse(v))

  private def sameJson(a: String, b: String): Boolean = ujson.read(a) == ujson.read(b)

  private def hasPath(errors: Vector[ValidationError], key: String): Boolean =
    errors.exists(e =>
      e.path == key || e.path.startsWith(key + ".") || e.path.startsWith(key + "[")
    )

  private def refusedAt[A](result: Either[Vector[ValidationError], A], key: String): Unit = {
    val errors = left(result, key)
    assert(hasPath(errors, key), s"expected an error at $key, got ${messages(errors)}")
  }

  private def flipLastHex(id: String): String =
    id.dropRight(1) + (if (id.last == '0') '1' else '0')

  // ---- vectors ------------------------------------------------------------------------------------

  private lazy val obsVectors: Map[String, ujson.Value] =
    section("observations").map(v => name(v) -> v).toMap
  private lazy val obs: Map[String, ExactIdentifierObservation] =
    obsVectors.map { case (n, v) => n -> right(ExactIdentifierObservation.read(v("text").str), n) }
  private def obsList(v: ujson.Value): Vector[ExactIdentifierObservation] =
    v("members").arr.toVector.map(m => obs(m.str))

  private lazy val groupVectors: Map[String, ujson.Value] =
    section("groups").map(v => name(v) -> v).toMap
  private lazy val groups: Map[String, ExactIdentifierGroup] =
    groupVectors.map { case (n, v) => n -> right(ExactIdentifierGroup.read(v("text").str), n) }

  private lazy val conflictVectors: Map[String, ujson.Value] =
    section("conflicts").map(v => name(v) -> v).toMap
  private lazy val conflicts: Map[String, ExactIdentifierConflict] =
    conflictVectors.map { case (n, v) =>
      n -> right(ExactIdentifierConflict.read(v("text").str), n)
    }

  private def dblpWork(v: ujson.Value): WorkRecord = {
    val rec = v("recordId").str
    val wid = right(WorkId.parse(v("workId").str))
    val p = right(provE(j01Producer, Vector(dblp(rec)), None, runJ01, Some(dblpPolicy)))
    val authors = v("authors").arr.toVector.zipWithIndex.map { case (a, i) =>
      right(
        AuthorMention.create(
          right(MentionId.parse(a("mentionId").str)),
          wid,
          i,
          a("rawName").str,
          a("rawName").str.toLowerCase,
          None,
          a("sourceAuthorIds").arr.toVector.map(_.str),
          Vector(),
          p
        ),
        "mention of " + rec
      )
    }
    right(
      WorkRecord.create(
        wid,
        SourceType.Dblp,
        rec,
        v("title").str,
        v("title").str.toLowerCase,
        Some(2026),
        None,
        None,
        None,
        None,
        v("sourceUrls").arr.toVector.map(_.str),
        authors,
        None,
        p
      ),
      rec
    )
  }

  // ---- tamper helpers: every ID and pointer is recomputed, so only the targeted rule can fail ----

  private def obsWith(b: ExactIdentifierObservation)(
      observationId: Option[ExactObservationId] = None,
      namespace: IdentifierNamespace = b.namespace,
      normalizedValue: String = b.normalizedValue,
      subjectKind: SourceSubjectKind = b.subjectKind,
      subjectId: String = b.subjectId,
      originKind: ExactObservationOrigin = b.originKind,
      sourceAssertionId: Option[SourceAssertionId] = b.sourceAssertionId,
      sourcePath: String = b.sourcePath,
      rawValue: String = b.rawValue,
      originRunId: RunId = b.originRunId,
      originPolicyVersion: String = b.originPolicyVersion,
      provenance: Provenance = b.provenance
  ): Either[Vector[ValidationError], ExactIdentifierObservation] = {
    val id = observationId.getOrElse(
      provenance.sources.headOption
        .flatMap(s =>
          StableIds.exactIdentifierObservationId(s, originKind, sourcePath, namespace).toOption
        )
        .getOrElse(b.observationId)
    )
    ExactIdentifierObservation.create(
      id,
      namespace,
      normalizedValue,
      subjectKind,
      subjectId,
      originKind,
      sourceAssertionId,
      sourcePath,
      rawValue,
      originRunId,
      originPolicyVersion,
      provenance
    )
  }

  private def groupWith(b: ExactIdentifierGroup)(
      groupId: Option[ExactGroupId] = None,
      namespace: IdentifierNamespace = b.namespace,
      normalizedValue: String = b.normalizedValue,
      subjectKind: SourceSubjectKind = b.subjectKind,
      memberCount: Long = b.memberCount,
      subjectCount: Long = b.subjectCount,
      memberLimit: Int = b.memberLimit,
      oversize: Boolean = b.oversize,
      memberDigest: String = b.memberDigest,
      members: Vector[ExactGroupMember] = b.members,
      sources: Option[Vector[SourceRef]] = None,
      pointer: Option[Option[String]] = None,
      policy: Option[String] = b.provenance.policyVersion,
      model: Option[String] = None,
      prompt: Option[String] = None
  ): Either[Vector[ValidationError], ExactIdentifierGroup] = {
    val id = groupId.getOrElse(
      StableIds
        .exactIdentifierGroupId(namespace, normalizedValue, memberCount, memberDigest)
        .getOrElse(b.groupId)
    )
    val ptr = pointer.getOrElse(b.provenance.sourcesPointer.map(_ => groupPointer + id.value))
    provE(
      b.provenance.producer,
      sources.getOrElse(b.provenance.sources),
      ptr,
      b.provenance.runId,
      policy,
      model,
      prompt
    ).flatMap(p =>
      ExactIdentifierGroup.create(
        id,
        namespace,
        normalizedValue,
        subjectKind,
        memberCount,
        subjectCount,
        memberLimit,
        oversize,
        memberDigest,
        members,
        p
      )
    )
  }

  private def conflictWith(b: ExactIdentifierConflict)(
      conflictId: Option[ExactConflictId] = None,
      kind: ExactConflictKind = b.kind,
      namespace: IdentifierNamespace = b.namespace,
      subjectKind: SourceSubjectKind = b.subjectKind,
      sourceType: SourceType = b.sourceType,
      snapshot: String = b.snapshot,
      recordId: Option[String] = b.recordId,
      subjectId: Option[String] = b.subjectId,
      normalizedValue: Option[String] = b.normalizedValue,
      observationCount: Long = b.observationCount,
      subjectCount: Long = b.subjectCount,
      recordCount: Long = b.recordCount,
      valueCount: Long = b.valueCount,
      memberLimit: Int = b.memberLimit,
      oversize: Boolean = b.oversize,
      memberDigest: String = b.memberDigest,
      observationIds: Vector[ExactObservationId] = b.observationIds,
      subjectIds: Vector[String] = b.subjectIds,
      normalizedValues: Vector[String] = b.normalizedValues,
      sources: Option[Vector[SourceRef]] = None,
      pointer: Option[Option[String]] = None,
      policy: Option[String] = b.provenance.policyVersion,
      model: Option[String] = None,
      prompt: Option[String] = None
  ): Either[Vector[ValidationError], ExactIdentifierConflict] = {
    val id = conflictId.getOrElse(
      StableIds
        .exactIdentifierConflictId(
          kind,
          namespace,
          sourceType,
          snapshot,
          recordId,
          subjectId,
          normalizedValue,
          observationCount,
          memberDigest
        )
        .getOrElse(b.conflictId)
    )
    val ptr = pointer.getOrElse(b.provenance.sourcesPointer.map(_ => conflictPointer + id.value))
    provE(
      b.provenance.producer,
      sources.getOrElse(b.provenance.sources),
      ptr,
      b.provenance.runId,
      policy,
      model,
      prompt
    ).flatMap(p =>
      ExactIdentifierConflict.create(
        id,
        kind,
        namespace,
        subjectKind,
        sourceType,
        snapshot,
        recordId,
        subjectId,
        normalizedValue,
        observationCount,
        subjectCount,
        recordCount,
        valueCount,
        memberLimit,
        oversize,
        memberDigest,
        observationIds,
        subjectIds,
        normalizedValues,
        p
      )
    )
  }

  private def baseObs = obs("o-oa-101-doi")
  private def wfObs = obs("o-dblp-alpha26-doi-0")
  private def inlineGroup = groups("g-doi-cross-source")
  private def overGroup = groups("g-doi-cross-source-oversize")

  // ---- the vector file ----------------------------------------------------------------------------

  test("the vector file is present once, synthetic, and holds every section at its size") {
    assertResult(1, resourceLocations(resource))(resourceLocations(resource).size)
    assert(resourceLocations(resource).head.contains("/tests/contracts/"))
    assert(doc("synthetic").bool)
    assertResult("4D-TEST-CONTRACTS-1")(doc("workOrder").str)
    val sizes = Map(
      "dblpWorks" -> 6,
      "originAssertions" -> 14,
      "observations" -> 27,
      "groups" -> 8,
      "notGroups" -> 3,
      "conflicts" -> 11,
      "eligibility" -> 34,
      "workFieldPaths" -> 30,
      "applies" -> 33,
      "stableIds" -> 27,
      "memberDigests" -> 5,
      "keyFixedPoints" -> 32
    )
    sizes.foreach { case (k, n) => assertResult(n, k)(section(k).size) }
    assertResult(Set(true, false))(section("groups").map(_("oversize").bool).toSet)
    assertResult(3)(section("conflicts").count(_("oversize").bool))
    assertResult(Set(MV.wire, KR.wire, KS.wire))(section("conflicts").map(_("kind").str).toSet)
  }

  // ---- stable IDs and member digests --------------------------------------------------------------

  test("IdHash frames every eio1, eig1 and exc1 preimage exactly as the independent script does") {
    section("stableIds").foreach { v =>
      val fields = v("fields").arr.toVector.map(f => optUnits(f).getOrElse(""))
      val pre = IdHash.preimage(v("tag").str, "v1", fields)
      assertResult(v("preimageHex").str, name(v))(IdHash.hex(pre))
      assert(v("id").str.endsWith(":" + IdHash.digest128(pre)), name(v))
    }
  }

  test("StableIds computes every eio1, eig1 and exc1 vector") {
    section("stableIds").foreach { v =>
      val f = v("fields").arr.toVector
      def s(i: Int): String = units(f(i))
      val got = v("family").str match {
        case "eio1" =>
          right(
            StableIds.exactIdentifierObservationId(
              src(rightE(SourceType.parse(s(0))), s(1), s(2)),
              rightE(ExactObservationOrigin.parse(s(3))),
              s(4),
              ns(s(5))
            ),
            name(v)
          ).value
        case "eig1" =>
          right(StableIds.exactIdentifierGroupId(ns(s(0)), s(1), s(2).toLong, s(3)), name(v)).value
        case "exc1" =>
          right(
            StableIds.exactIdentifierConflictId(
              kindOf(s(0)),
              ns(s(1)),
              rightE(SourceType.parse(s(2))),
              s(3),
              optUnits(f(4)),
              optUnits(f(5)),
              optUnits(f(6)),
              s(7).toLong,
              s(8)
            ),
            name(v)
          ).value
      }
      assertResult(v("id").str, name(v))(got)
      assertResult(37, name(v))(got.length)
      assert(got.startsWith(v("family").str + ":"), name(v))
    }
  }

  test("every ID vector is distinct: origin, snapshot, path, framing and conflict scalar slots") {
    val ids = section("stableIds").map(v => name(v) -> v("id").str).toMap
    def differ(a: String, b: String): Unit = assert(ids(a) != ids(b), s"$a vs $b")
    differ("eio-origin-assertion", "eio-origin-work-field")
    differ("eio-snapshot-a", "eio-snapshot-b")
    differ("eio-snapshot-a", "eio-source-openalex")
    differ("eio-path-1", "eio-path-10")
    differ("eio-framing-ab-c", "eio-framing-a-bc")
    differ("eig-base", "eig-count-6")
    differ("eig-base", "eig-namespace-orcid")
    differ("eig-base", "eig-digest-conflict-tag")
    differ("exc-slot-record", "exc-slot-subject")
    differ("exc-slot-subject", "exc-slot-value")
    differ("exc-slot-record", "exc-slot-value")
    differ("exc-kr", "exc-kr-count-3")
    differ("exc-kr", "exc-kr-snapshot-b")
    assertResult(ids.size)(ids.values.toSet.size)
  }

  test("ExactMemberDigest and the Builder equal every independent digest, with both tags apart") {
    section("memberDigests").foreach { v =>
      val input = v("input").arr.toVector.map(x => oid(x.str))
      val sorted = v("sorted").arr.toVector.map(x => oid(x.str))
      val isGroup = v("tag").str == ExactMemberDigest.GroupTag
      assert(isGroup || v("tag").str == ExactMemberDigest.ConflictTag, name(v))
      val vectorFn =
        if (isGroup) ExactMemberDigest.group(input) else ExactMemberDigest.conflict(input)
      assertResult(v("digest").str, name(v))(right(vectorFn, name(v)))
      val pre = IdHash.preimage(v("tag").str, "v1", sorted.map(_.value))
      assertResult(v("preimageHex").str, name(v))(IdHash.hex(pre))
      assertResult(v("digest").str, name(v))("sha256:" + IdHash.hex(IdHash.sha256(pre)))
      val b =
        if (isGroup) ExactMemberDigest.groupBuilder() else ExactMemberDigest.conflictBuilder()
      sorted.zipWithIndex.foreach { case (id, i) =>
        assertResult(i + 1L, name(v))(right(b.add(id), name(v)))
      }
      assertResult(sorted.size.toLong)(b.count)
      assertResult(v("digest").str, name(v))(b.result)
    }
    assertResult("scholarchain.exact-identifier-group-members")(ExactMemberDigest.GroupTag)
    assertResult("scholarchain.exact-identifier-conflict-members")(ExactMemberDigest.ConflictTag)
  }

  test("Builder misuse is refused: out of order, repeated, null, and any add after result") {
    val ids = section("memberDigests").find(name(_) == "group-five-input-order").get
    val sorted = ids("sorted").arr.toVector.map(x => oid(x.str))
    val b = ExactMemberDigest.groupBuilder()
    right(b.add(sorted(1)))
    left(b.add(sorted(0)), "out of order")
    left(b.add(sorted(1)), "repeated")
    left(b.add(null), "null")
    assertResult(1L)(b.count)
    sorted.drop(2).foreach(id => right(b.add(id)))
    assertResult(4L)(b.count)
    val first = b.result
    left(b.add(oid("eio1:" + "f" * 32)), "after result")
    assertResult(first)(b.result)
    assertResult(4L)(b.count)
    assertResult(right(ExactMemberDigest.group(sorted.patch(0, Nil, 1))))(first)
    // The refusals left no trace in the digest.
    val g = ExactMemberDigest.groupBuilder()
    val k = ExactMemberDigest.conflictBuilder()
    sorted.foreach { id => right(g.add(id)); right(k.add(id)) }
    assert(g.result != k.result)
    val empty = section("memberDigests").find(name(_) == "group-empty").get("digest").str
    assertResult(empty)(ExactMemberDigest.groupBuilder().result)
    left(ExactMemberDigest.group(Vector(sorted(0), null)), "null element")
    left(ExactMemberDigest.group(null), "null vector")
  }

  // ---- eligibility ---------------------------------------------------------------------------------

  test("eligibility: indexable namespaces only, and a normalized value must exist") {
    assertResult(Vector("doi", "openalex-work", "orcid", "openalex-author").sorted)(
      ExactIdentifierRules.indexable.map(_.wire).sorted
    )
    section("eligibility").foreach { v =>
      val n = ns(v("namespace").str)
      val raw = units(v("raw"))
      assertResult(optUnits(v("normalized")), name(v))(
        SourceIdentifierNormalization.normalize(n, raw)
      )
      assertResult(v("indexable").bool, name(v))(ExactIdentifierRules.isIndexable(n))
      assertResult(v("eligible").bool, name(v))(ExactIdentifierRules.isEligible(n, raw))
    }
    assert(!ExactIdentifierRules.isEligible(null, "10.5555/x"))
    assert(!ExactIdentifierRules.isEligible(Doi, null))
  }

  test("an ineligible value is never observed: create, fromAssertion and fromWorkField refuse it") {
    section("eligibility").filterNot(_("eligible").bool).foreach { v =>
      val n = ns(v("namespace").str)
      val raw = units(v("raw"))
      val record = "W7000000301"
      val s = oa(record)
      val subject = IdentifierNamespace.primarySubject(n) match {
        case SourceSubjectKind.Work        => "openalex:" + record
        case SourceSubjectKind.Mention     => "mnt1:" + "cd" * 16
        case SourceSubjectKind.Institution => "openalex:I7000000005"
        case SourceSubjectKind.Topic       => "openalex:T7000000009"
      }
      val path = "ids.contract"
      val sia = right(StableIds.sourceIdentifierAssertionId(s, path, n))
      val stated = optUnits(v("normalized")).getOrElse(if (Text.isToken(raw)) raw else "x")
      val made = obsWith(baseObs)(
        namespace = n,
        normalizedValue = stated,
        subjectKind = IdentifierNamespace.primarySubject(n),
        subjectId = subject,
        sourceAssertionId = Some(sia),
        sourcePath = path,
        rawValue = raw,
        provenance = obsProv(s)
      )
      val errors = left(made, name(v))
      if (v("indexable").bool)
        assert(hasPath(errors, "normalizedValue") || hasPath(errors, "rawValue"), name(v))
      else assert(hasPath(errors, "namespace"), name(v) + ": " + messages(errors))
      if (SourceAssertionRules.rawValueProblem(raw).isEmpty) {
        val assertion = SourceIdentifierAssertion.create(
          sia,
          IdentifierNamespace.primarySubject(n),
          subject,
          n,
          path,
          raw,
          optUnits(v("normalized")),
          right(provE("SourceNormalizeJob", Vector(s), None, runJ02, Some(oaPolicy)))
        )
        assertion.foreach(a =>
          left(ExactIdentifierObservation.fromAssertion(a, runJ02, obsProv(s)), name(v))
        )
      }
    }
  }

  test(
    "the four named refusals: fixture-openalex, a bad ORCID checksum, sentinels, an over-long DOI"
  ) {
    val cases = Map(
      "work-fixture" -> IdentifierNamespace.OpenAlexWork,
      "author-fixture" -> IdentifierNamespace.OpenAlexAuthor,
      "orcid-bad-checksum" -> Orcid,
      "orcid-bad-checksum-uri" -> Orcid,
      "author-sentinel-null" -> IdentifierNamespace.OpenAlexAuthor,
      "author-sentinel-deleted-url" -> IdentifierNamespace.OpenAlexAuthor,
      "author-marker-null" -> IdentifierNamespace.OpenAlexAuthor,
      "doi-lowercase-expands-past-512" -> Doi,
      "doi-raw-513" -> Doi
    )
    val byName = section("eligibility").map(v => name(v) -> v).toMap
    cases.foreach { case (n, namespace) =>
      val v = byName(n)
      assertResult(namespace, n)(ns(v("namespace").str))
      assert(!v("eligible").bool && v("normalized").isNull, n)
      assert(!ExactIdentifierRules.isEligible(namespace, units(v("raw"))), n)
    }
    // A fixture-prefixed ID cannot be smuggled in as its bare look-alike.
    refusedAt(
      obsWith(obs("o-oa-101-work"))(rawValue = "fixture-openalex:W7000000101"),
      "normalizedValue"
    )
    refusedAt(
      obsWith(obs("o-oa-101-orcid"))(
        rawValue = units(byName("orcid-bad-checksum")("raw")),
        normalizedValue = units(byName("orcid-bad-checksum")("raw"))
      ),
      "normalizedValue"
    )
    refusedAt(
      obsWith(obs("o-oa-101-author"))(rawValue = "A9999999999", normalizedValue = "A9999999999"),
      "normalizedValue"
    )
    val longDoi = units(byName("doi-lowercase-expands-past-512")("raw"))
    refusedAt(
      obsWith(baseObs)(rawValue = longDoi, normalizedValue = "10.5555/x"),
      "normalizedValue"
    )
    // The boundary on the other side: a 512-unit DOI is observed.
    val at512 = units(byName("doi-raw-512")("raw"))
    right(obsWith(baseObs)(rawValue = at512, normalizedValue = at512))
  }

  // ---- observations --------------------------------------------------------------------------------

  test("every observation vector decodes and writes back byte for byte, in the 03 s1 key order") {
    val expectedKeys = c("observationKeys").arr.toVector.map(_.str)
    obsVectors.foreach { case (n, v) =>
      val o = obs(n)
      assertResult(v("text").str, n)(ExactIdentifierObservation.write(o))
      assertResult(expectedKeys, n)(topLevelKeys(ExactIdentifierObservation.write(o)))
      assertResult(v("observationId").str, n)(o.observationId.value)
      assertResult(v("normalizedValue").str, n)(o.normalizedValue)
      assertResult(IdentifierNamespace.primarySubject(o.namespace), n)(o.subjectKind)
      assertResult("exact-identifier-observation-v1")(o.schemaVersion)
    }
  }

  test(
    "fromAssertion builds each SOURCE_ASSERTION observation, binding sia1 and the origin policy"
  ) {
    section("originAssertions").foreach { v =>
      val a = right(SourceIdentifierAssertion.read(v("text").str), name(v))
      assertResult(v("assertionId").str)(a.assertionId.value)
      val target = obsVectors("o-" + name(v).stripPrefix("a-"))
      val made = right(
        ExactIdentifierObservation.fromAssertion(a, runJ02, obsProv(a.provenance.sources.head)),
        name(v)
      )
      assertResult(target("text").str, name(v))(ExactIdentifierObservation.write(made))
      assertResult(Some(a.assertionId))(made.sourceAssertionId)
      assertResult(oaPolicy)(made.originPolicyVersion)
      // Provenance of another record is refused.
      left(ExactIdentifierObservation.fromAssertion(a, runJ02, obsProv(oa("W1"))), name(v))
    }
  }

  test("fromWorkField and workFieldPaths build exactly the eligible DBLP observations") {
    section("dblpWorks").foreach { v =>
      val w = dblpWork(v)
      val rec = v("recordId").str
      val expected =
        obsVectors.values.filter(o => o("sourceType").str == "DBLP" && o("recordId").str == rec)
      val paths = ExactIdentifierObservation.workFieldPaths(w)
      val urls = v("sourceUrls").arr.indices.map(j => (Doi: IdentifierNamespace, s"sourceUrls[$j]"))
      val ids = v("authors").arr.toVector.zipWithIndex.flatMap { case (a, i) =>
        a("sourceAuthorIds").arr.indices.map(k =>
          (Orcid: IdentifierNamespace, s"authors[$i].sourceAuthorIds[$k]")
        )
      }
      assertResult((urls ++ ids).toVector, rec)(paths)
      val made = paths.flatMap { case (n, p) =>
        ExactIdentifierObservation.fromWorkField(w, n, p, runJ01, obsProv(dblp(rec))).toOption
      }
      assertResult(expected.map(_("text").str).toSet, rec)(
        made.map(ExactIdentifierObservation.write).toSet
      )
      made.foreach(o => assertResult(dblpPolicy)(o.originPolicyVersion))
      left(
        ExactIdentifierObservation
          .fromWorkField(w, Doi, "sourceUrls[9]", runJ01, obsProv(dblp(rec))),
        rec
      )
      left(
        ExactIdentifierObservation
          .fromWorkField(w, Doi, "sourceUrls[0]", runJ01, obsProv(dblp("conf/other/X"))),
        rec
      )
    }
  }

  test("a WORK_FIELD doi of a scw1 fallback work cannot be observed (03 s1)") {
    val title = "fallback contract work"
    val wid = right(StableIds.workIdFallback(SourceType.Dblp, title, Some(2026), Vector()))
    val rec = "conf/contract/Fallback26"
    val p = right(provE(j01Producer, Vector(dblp(rec)), None, runJ01, Some(dblpPolicy)))
    val w = right(
      WorkRecord.create(
        wid,
        SourceType.Dblp,
        rec,
        title,
        title,
        Some(2026),
        None,
        None,
        None,
        None,
        Vector("https://doi.org/10.5555/fallback"),
        Vector(),
        None,
        p
      )
    )
    left(
      ExactIdentifierObservation.fromWorkField(w, Doi, "sourceUrls[0]", runJ01, obsProv(dblp(rec)))
    )
    refusedAt(obsWith(wfObs)(subjectId = wid.value), "subjectId")
  }

  test(
    "observation ID: recomputed, a tamper is refused, and run, policy and value are not inputs"
  ) {
    val o = baseObs
    val tampered = right(ExactObservationId.parse(flipLastHex(o.observationId.value)))
    val errors = left(obsWith(o)(observationId = Some(tampered)))
    assertResult(Vector("observationId"))(errors.map(_.path))
    assert(errors.head.message.contains(o.observationId.value))
    // The same location with another run, policy or raw form of one value keeps its ID.
    val other = right(RunId.parse("run-" + "0" * 32))
    assertResult(o.observationId)(
      right(obsWith(o)(observationId = Some(o.observationId), originRunId = other)).observationId
    )
    assertResult(o.observationId)(
      right(
        obsWith(o)(observationId = Some(o.observationId), originPolicyVersion = "openalex-slice-v9")
      ).observationId
    )
    assertResult(o.observationId)(
      right(
        obsWith(o)(observationId = Some(o.observationId), rawValue = "doi:10.5555/contract.shared")
      ).observationId
    )
    // The ID of the other origin at the same location differs and is refused here.
    val wfId =
      right(StableIds.exactIdentifierObservationId(o.source, WF, o.sourcePath, o.namespace))
    assert(wfId != o.observationId)
    refusedAt(obsWith(o)(observationId = Some(wfId)), "observationId")
  }

  test(
    "observation rules: indexable namespace, subject kind, own work, normalized value recomputed"
  ) {
    val o = baseObs
    refusedAt(obsWith(o)(subjectKind = Mention), "subjectKind")
    refusedAt(obsWith(o)(subjectId = "openalex:W7000000102"), "subjectId")
    refusedAt(obsWith(o)(subjectId = "dblp:conf/contract/Alpha26"), "subjectId")
    refusedAt(obsWith(o)(normalizedValue = "10.5555/CONTRACT.SHARED"), "normalizedValue")
    refusedAt(obsWith(o)(normalizedValue = "10.5555/contract.other"), "normalizedValue")
    refusedAt(
      obsWith(o)(
        namespace = IdentifierNamespace.OpenAlexInstitution,
        subjectKind = SourceSubjectKind.Institution,
        subjectId = "openalex:I7000000005",
        rawValue = "https://openalex.org/I7000000005",
        normalizedValue = "I7000000005",
        sourceAssertionId = Some(
          right(
            StableIds.sourceIdentifierAssertionId(
              o.source,
              o.sourcePath,
              IdentifierNamespace.OpenAlexInstitution
            )
          )
        )
      ),
      "namespace"
    )
    val m = obs("o-oa-101-orcid")
    refusedAt(obsWith(m)(subjectId = "openalex:W7000000101"), "subjectId")
    refusedAt(obsWith(m)(subjectId = "mnt1:" + "Z" * 32), "subjectId")
  }

  test(
    "WORK_FIELD path grammar: sourceUrls[j] for doi and authors[i].sourceAuthorIds[k] for orcid"
  ) {
    section("workFieldPaths").foreach { v =>
      val n = ns(v("namespace").str)
      val p = units(v("path"))
      assertResult(v("valid").bool, s"${v("namespace").str} '$p'")(
        ExactIdentifierRules.workFieldPathProblem(n, p).isEmpty
      )
    }
    // A record with an invalid WORK_FIELD path is refused even though SourcePath accepts it.
    Vector("doi", "ids.doi", "sourceUrls[0].x", "x.sourceUrls[0]", "authors[0].sourceAuthorIds[0]")
      .foreach { p =>
        assert(SourcePath.isValid(p), p)
        refusedAt(obsWith(wfObs)(sourcePath = p), "sourcePath")
      }
    val m = obs("o-dblp-alpha26-orcid-0-0")
    Vector("sourceUrls[0]", "authors[0].orcid", "authors[0].sourceAuthorIds").foreach { p =>
      refusedAt(obsWith(m)(sourcePath = p), "sourcePath")
    }
    left(obsWith(wfObs)(sourcePath = "sourceUrls[01]"))
    right(obsWith(wfObs)(sourcePath = "sourceUrls[7]"))
  }

  test("sourceAssertionId: required and recomputed for SOURCE_ASSERTION, null for WORK_FIELD") {
    val o = baseObs
    refusedAt(obsWith(o)(sourceAssertionId = None), "sourceAssertionId")
    val otherPath = right(StableIds.sourceIdentifierAssertionId(o.source, "ids.doi", o.namespace))
    refusedAt(obsWith(o)(sourceAssertionId = Some(otherPath)), "sourceAssertionId")
    val otherNs =
      right(StableIds.sourceIdentifierAssertionId(o.source, o.sourcePath, IdentifierNamespace.Mag))
    refusedAt(obsWith(o)(sourceAssertionId = Some(otherNs)), "sourceAssertionId")
    val otherRecord =
      right(StableIds.sourceIdentifierAssertionId(oa("W7000000102"), o.sourcePath, o.namespace))
    refusedAt(obsWith(o)(sourceAssertionId = Some(otherRecord)), "sourceAssertionId")
    val w = wfObs
    val sameLocation =
      right(StableIds.sourceIdentifierAssertionId(w.source, w.sourcePath, w.namespace))
    refusedAt(obsWith(w)(sourceAssertionId = Some(sameLocation)), "sourceAssertionId")
    // Switching the origin kind while keeping the other origin's binding is refused both ways.
    refusedAt(obsWith(o)(originKind = WF), "sourceAssertionId")
    refusedAt(obsWith(w)(originKind = SA), "sourceAssertionId")
    left(obsWith(o)(sourceAssertionId = null))
  }

  test("originPolicyVersion is required, is a version label, and is the origin record's policy") {
    val o = baseObs
    assertResult(oaPolicy)(o.originPolicyVersion)
    assertResult(dblpPolicy)(wfObs.originPolicyVersion)
    refusedAt(obsWith(o)(originPolicyVersion = ""), "originPolicyVersion")
    refusedAt(obsWith(o)(originPolicyVersion = "has space"), "originPolicyVersion")
    refusedAt(obsWith(o)(originPolicyVersion = null), "originPolicyVersion")
    left(
      ExactIdentifierObservation.read(
        removeKey(obsVectors("o-oa-101-doi")("text").str, "originPolicyVersion")
      )
    )
    left(
      ExactIdentifierObservation.read(
        obsVectors("o-oa-101-doi")("text").str
          .replace("\"originPolicyVersion\":\"openalex-slice-v1\"", "\"originPolicyVersion\":null")
      )
    )
  }

  test(
    "observation provenance: exactly its origin source, no pointer, a policy, no model or prompt"
  ) {
    val o = baseObs
    val s = o.source
    refusedAt(
      obsWith(o)(provenance =
        right(provE(j03Producer, Vector(s, oa("W1")), None, runJ03, Some(exactPolicy)))
      ),
      "provenance"
    )
    refusedAt(
      obsWith(o)(provenance =
        right(provE(j03Producer, Vector(s), Some("observations:x"), runJ03, Some(exactPolicy)))
      ),
      "provenance"
    )
    refusedAt(
      obsWith(o)(provenance =
        right(provE(j03Producer, Vector(s), None, runJ03, None, model = Some("m-v1")))
      ),
      "provenance"
    )
    refusedAt(
      obsWith(o)(provenance =
        right(provE(j03Producer, Vector(s), None, runJ03, Some(exactPolicy), model = Some("m-v1")))
      ),
      "provenance"
    )
    refusedAt(
      obsWith(o)(provenance =
        right(provE(j03Producer, Vector(s), None, runJ03, Some(exactPolicy), prompt = Some("p-v1")))
      ),
      "provenance"
    )
    val orcidSource = src(SourceType.Orcid, oaSnap, "W7000000101")
    left(
      obsWith(o)(provenance =
        right(provE(j03Producer, Vector(orcidSource), None, runJ03, Some(exactPolicy)))
      )
    )
  }

  test("validation messages do not repeat the input (03 s6)") {
    val marker = "MARKERqz7"
    val results = Vector(
      obsWith(wfObs)(sourcePath = "sourceUrls[0]." + marker),
      obsWith(baseObs)(normalizedValue = "10.5555/" + marker.toLowerCase),
      obsWith(baseObs)(rawValue = "https://example.org/" + marker, normalizedValue = "10.5555/x")
    )
    results.foreach { r =>
      val errors = left(r)
      errors.foreach { e =>
        assert(!e.message.contains(marker) && !e.message.contains(marker.toLowerCase), e.toString)
      }
    }
  }

  // ---- groups ------------------------------------------------------------------------------------

  test("every group vector decodes, and fromObservations and oversize rebuild it exactly") {
    groupVectors.foreach { case (n, v) =>
      val g = groups(n)
      assert(sameJson(v("text").str, ExactIdentifierGroup.write(g)), n)
      assertResult(v("groupId").str, n)(g.groupId.value)
      assertResult(v("memberDigest").str, n)(g.memberDigest)
      assertResult(v("memberCount").num.toLong, n)(g.memberCount)
      assertResult(v("subjectCount").num.toLong, n)(g.subjectCount)
      assertResult(v("oversize").bool, n)(g.oversize)
      assertResult(optStr(v("sourcesPointer")), n)(g.provenance.sourcesPointer)
      val built = right(
        ExactIdentifierGroup.fromObservations(
          obsList(v),
          v("memberLimit").num.toInt,
          j04Producer,
          runJ04,
          exactPolicy
        ),
        n
      )
      assert(
        sameJson(v("text").str, ExactIdentifierGroup.write(built)),
        n + ": " + ExactIdentifierGroup.write(built)
      )
      // Input order does not matter.
      val reversed = right(
        ExactIdentifierGroup.fromObservations(
          obsList(v).reverse,
          v("memberLimit").num.toInt,
          j04Producer,
          runJ04,
          exactPolicy
        ),
        n
      )
      assertResult(built, n)(reversed)
      if (g.oversize) {
        val streamed = right(
          ExactIdentifierGroup.oversize(
            g.namespace,
            g.normalizedValue,
            g.memberCount,
            g.subjectCount,
            g.memberDigest,
            g.memberLimit,
            j04Producer,
            runJ04,
            exactPolicy
          ),
          n
        )
        assertResult(g, n)(streamed)
      } else {
        assertResult(v("memberOrder").arr.toVector.map(m => obs(m.str).observationId), n)(
          g.members.map(_.observationId)
        )
      }
    }
  }

  test(
    "a group needs 2 distinct subjects; the H1 case of one subject observed many times is refused"
  ) {
    section("notGroups").foreach { v =>
      left(
        ExactIdentifierGroup.fromObservations(obsList(v), 10, j04Producer, runJ04, exactPolicy),
        name(v)
      )
      left(
        ExactIdentifierGroup.fromObservations(obsList(v), 1000, j04Producer, runJ04, exactPolicy),
        name(v)
      )
    }
    // Built by hand with a consistent digest, ID and sources, the one-subject group still fails.
    val one = obsList(section("notGroups").head)
    val members = one.sortBy(_.observationId.value).map(o => right(ExactGroupMember.of(o)))
    val digest = right(ExactMemberDigest.group(one.map(_.observationId)))
    refusedAt(
      groupWith(inlineGroup)(
        memberCount = 2,
        subjectCount = 1,
        memberDigest = digest,
        members = members,
        sources = Some(Vector(one.head.source))
      ),
      "subjectCount"
    )
    refusedAt(
      groupWith(inlineGroup)(
        memberCount = 2,
        subjectCount = 2,
        memberDigest = digest,
        members = members,
        sources = Some(Vector(one.head.source))
      ),
      "subjectCount"
    )
    refusedAt(
      ExactIdentifierGroup.oversize(
        Doi,
        "10.5555/contract.shared",
        30,
        1,
        digest,
        10,
        j04Producer,
        runJ04,
        exactPolicy
      ),
      "subjectCount"
    )
    refusedAt(groupWith(overGroup)(subjectCount = 1), "subjectCount")
    refusedAt(
      groupWith(overGroup)(memberCount = 1, subjectCount = 1, memberLimit = 0, oversize = true),
      "memberCount"
    )
  }

  test("subjectCount equals the distinct member subjects, and never exceeds memberCount") {
    val g = inlineGroup
    assertResult(3L)(g.memberCount)
    assertResult(2L)(g.subjectCount)
    refusedAt(groupWith(g)(subjectCount = 3), "subjectCount")
    refusedAt(groupWith(overGroup)(subjectCount = 4), "subjectCount")
    right(groupWith(overGroup)(subjectCount = 3))
  }

  test("oversize counts observations: 3 observations of 2 subjects exceed a limit of 2") {
    val g = groups("g-doi-cross-source-oversize")
    assert(g.oversize && g.memberCount == 3 && g.subjectCount == 2 && g.memberLimit == 2)
    assertResult(groups("g-doi-cross-source").groupId)(g.groupId)
    val at = groups("g-doi-dblp-c-at-limit")
    assert(!at.oversize && at.memberCount == at.memberLimit.toLong)
    assertResult(groups("g-doi-dblp-c-oversize").groupId)(at.groupId)
    refusedAt(groupWith(inlineGroup)(oversize = true), "oversize")
    refusedAt(groupWith(overGroup)(oversize = false), "oversize")
    refusedAt(groupWith(inlineGroup)(memberLimit = 2), "oversize")
    Vector(1, 0, -1, Int.MinValue).foreach(l =>
      refusedAt(groupWith(overGroup)(memberLimit = l), "memberLimit")
    )
    refusedAt(groupWith(overGroup)(memberCount = (1L << 53) + 1), "memberCount")
    refusedAt(groupWith(overGroup)(memberCount = -3), "memberCount")
  }

  test("inline groups list every member; oversize groups list none and carry the pointer only") {
    val g = inlineGroup
    refusedAt(groupWith(g)(members = Vector()), "members")
    refusedAt(groupWith(g)(members = g.members.take(2)), "members")
    refusedAt(groupWith(overGroup)(members = g.members), "members")
    refusedAt(groupWith(overGroup)(sources = Some(g.provenance.sources)), "provenance.sources")
    assert(overGroup.members.isEmpty && overGroup.provenance.sources.isEmpty)
  }

  test(
    "group pointer rules: C1 forbids a pointer inline; oversize needs observations-by-group:<eig1>"
  ) {
    val g = inlineGroup
    refusedAt(
      groupWith(g)(pointer = Some(Some(groupPointer + g.groupId.value))),
      "provenance.sourcesPointer"
    )
    refusedAt(
      groupWith(g)(pointer = Some(Some("observations-by-group:elsewhere"))),
      "provenance.sourcesPointer"
    )
    val o = overGroup
    assertResult(Some(groupPointer + o.groupId.value))(o.provenance.sourcesPointer)
    refusedAt(
      groupWith(o)(pointer =
        Some(Some(groupPointer + groups("g-orcid-cross-source").groupId.value))
      ),
      "provenance.sourcesPointer"
    )
    refusedAt(
      groupWith(o)(pointer = Some(Some(conflictPointer + o.groupId.value))),
      "provenance.sourcesPointer"
    )
    refusedAt(groupWith(o)(pointer = Some(Some(o.groupId.value))), "provenance.sourcesPointer")
    refusedAt(
      groupWith(o)(pointer = Some(None), sources = Some(inlineGroup.provenance.sources)),
      "provenance"
    )
  }

  test("group members are strictly ascending by observationId, distinct, and subject-consistent") {
    val g = inlineGroup
    refusedAt(groupWith(g)(members = g.members.reverse), "members")
    refusedAt(groupWith(g)(members = Vector(g.members(1), g.members(0), g.members(2))), "members")
    val dup = g.members :+ g.members.last
    refusedAt(groupWith(g)(members = dup, memberCount = 4), "members")
    // A WORK member subject must be its own source record's work.
    val m = g.members.head
    val wrongSubject = right(
      ExactGroupMember.create(m.observationId, m.source, "openalex:W7000000999", m.sourcePath)
    )
    refusedAt(groupWith(g)(members = wrongSubject +: g.members.tail), "members")
    // A member source must be a dataset source.
    left(
      ExactGroupMember.create(
        m.observationId,
        src(SourceType.ScholarchainDerived, dblpSnap, "x"),
        m.subjectId,
        m.sourcePath
      )
    )
    left(ExactGroupMember.create(m.observationId, m.source, m.subjectId, "bad path"))
  }

  test(
    "group provenance.sources are the distinct member sources sorted by (type, snapshot, record)"
  ) {
    val g = inlineGroup
    val sources = g.provenance.sources
    assertResult(Vector("DBLP", "OPENALEX"))(sources.map(_.sourceType.wire))
    refusedAt(groupWith(g)(sources = Some(sources.reverse)), "provenance.sources")
    refusedAt(groupWith(g)(sources = Some(sources.take(1))), "provenance.sources")
    refusedAt(groupWith(g)(sources = Some(sources :+ oa("W7000000555"))), "provenance.sources")
    val e = groups("g-openalex-work-199").provenance.sources
    assertResult(Vector("W7000000102", "W7000000103"))(e.map(_.recordId))
  }

  test("group digest and ID are recomputed; a tamper of either is refused") {
    val g = inlineGroup
    val conflictTag = right(ExactMemberDigest.conflict(g.members.map(_.observationId)))
    refusedAt(groupWith(g)(memberDigest = conflictTag), "memberDigest")
    refusedAt(groupWith(g)(memberDigest = "sha256:" + "0" * 64), "memberDigest")
    val tampered = right(ExactGroupId.parse(flipLastHex(g.groupId.value)))
    assertResult(Vector("groupId"))(left(groupWith(g)(groupId = Some(tampered))).map(_.path))
    val o = overGroup
    val wrongId = right(ExactGroupId.parse(flipLastHex(o.groupId.value)))
    refusedAt(
      groupWith(o)(groupId = Some(wrongId), pointer = Some(Some(groupPointer + wrongId.value))),
      "groupId"
    )
    refusedAt(groupWith(g)(namespace = IdentifierNamespace.Mag), "namespace")
    refusedAt(groupWith(g)(subjectKind = Mention), "subjectKind")
  }

  test("fromObservations: one key only, repeats collapse, and an ID collision is refused") {
    val v = groupVectors("g-doi-cross-source")
    val list = obsList(v)
    val base =
      right(ExactIdentifierGroup.fromObservations(list, 10, j04Producer, runJ04, exactPolicy))
    assertResult(base)(
      right(
        ExactIdentifierGroup.fromObservations(list ++ list, 10, j04Producer, runJ04, exactPolicy)
      )
    )
    left(
      ExactIdentifierGroup.fromObservations(
        list :+ obs("o-oa-106-doi-nfc"),
        10,
        j04Producer,
        runJ04,
        exactPolicy
      )
    )
    left(
      ExactIdentifierGroup.fromObservations(
        list :+ obs("o-oa-101-orcid"),
        10,
        j04Producer,
        runJ04,
        exactPolicy
      )
    )
    val twin = right(
      obsWith(list.head)(
        observationId = Some(list.head.observationId),
        originRunId = right(RunId.parse("run-" + "1" * 32))
      )
    )
    assertResult(list.head.observationId)(twin.observationId)
    left(ExactIdentifierGroup.fromObservations(list :+ twin, 10, j04Producer, runJ04, exactPolicy))
    left(ExactIdentifierGroup.fromObservations(Vector(), 10, j04Producer, runJ04, exactPolicy))
    left(ExactIdentifierGroup.fromObservations(null, 10, j04Producer, runJ04, exactPolicy))
  }

  test("group provenance policy (C2): policyVersion required, no model or prompt version") {
    Vector(inlineGroup, overGroup).foreach { g =>
      refusedAt(groupWith(g)(policy = None, model = Some("m-v1")), "provenance.policyVersion")
      refusedAt(groupWith(g)(model = Some("m-v1")), "provenance.modelVersion")
      refusedAt(groupWith(g)(prompt = Some("p-v1")), "provenance.promptVersion")
      assertResult(Some(exactPolicy))(g.provenance.policyVersion)
    }
  }

  // ---- conflicts ---------------------------------------------------------------------------------

  test("every conflict vector decodes, and fromObservations and oversize rebuild it exactly") {
    conflictVectors.foreach { case (n, v) =>
      val k = conflicts(n)
      assert(sameJson(v("text").str, ExactIdentifierConflict.write(k)), n)
      assertResult(v("conflictId").str, n)(k.conflictId.value)
      assertResult(v("kind").str, n)(k.kind.wire)
      assertResult(optStr(v("recordId")), n)(k.recordId)
      assertResult(optStr(v("subjectId")), n)(k.subjectId)
      assertResult(optStr(v("normalizedValue")), n)(k.normalizedValue)
      assertResult(
        (
          v("observationCount").num.toLong,
          v("subjectCount").num.toLong,
          v("recordCount").num.toLong,
          v("valueCount").num.toLong
        ),
        n
      )((k.observationCount, k.subjectCount, k.recordCount, k.valueCount))
      val limit = v("memberLimit").num.toInt
      val built = right(
        ExactIdentifierConflict.fromObservations(
          kindOf(v("kind").str),
          obsList(v),
          limit,
          j04Producer,
          runJ04,
          exactPolicy
        ),
        n
      )
      assert(
        sameJson(v("text").str, ExactIdentifierConflict.write(built)),
        n + ": " + ExactIdentifierConflict.write(built)
      )
      if (k.oversize) {
        assert(k.observationIds.isEmpty && k.subjectIds.isEmpty && k.normalizedValues.isEmpty, n)
        val streamed = right(
          ExactIdentifierConflict.oversize(
            k.kind,
            k.namespace,
            k.sourceType,
            k.snapshot,
            k.recordId,
            k.subjectId,
            k.normalizedValue,
            k.observationCount,
            k.subjectCount,
            k.recordCount,
            k.valueCount,
            k.memberDigest,
            k.memberLimit,
            j04Producer,
            runJ04,
            exactPolicy
          ),
          n
        )
        assertResult(k, n)(streamed)
      } else {
        assertResult(v("subjectIds").arr.toVector.map(units), n)(k.subjectIds)
        assertResult(v("normalizedValues").arr.toVector.map(units), n)(k.normalizedValues)
      }
    }
  }

  test("the applies table is closed: 8 of 33 (kind, namespace) pairs, refused elsewhere") {
    section("applies").foreach { v =>
      assertResult(v("applies").bool, s"${v("kind").str} ${v("namespace").str}")(
        ExactConflictKind.applies(kindOf(v("kind").str), ns(v("namespace").str))
      )
    }
    assert(!ExactConflictKind.applies(null, Doi) && !ExactConflictKind.applies(MV, null))
    val kr = conflicts("c-kr-doi-dblp")
    refusedAt(conflictWith(kr)(kind = KS, recordId = Some("journals/contract/Gamma26")), "kind")
    val ks = conflicts("c-ks-orcid-dblp-eps")
    refusedAt(conflictWith(ks)(namespace = Doi, subjectKind = Work), "kind")
    val mv = conflicts("c-mv-doi-dblp-beta-oversize")
    refusedAt(conflictWith(mv)(namespace = IdentifierNamespace.Mag), "namespace")
  }

  test(
    "MULTIPLE_VALUES_ON_SUBJECT: subjectCount 1, recordCount 1, valueCount >= 2; scalars of N2"
  ) {
    Vector("c-mv-doi-dblp-beta", "c-mv-doi-dblp-beta-oversize").foreach { n =>
      val k = conflicts(n)
      assert(k.recordId.isDefined && k.subjectId.isDefined && k.normalizedValue.isEmpty, n)
      refusedAt(conflictWith(k)(subjectCount = 2), "subjectCount")
      refusedAt(conflictWith(k)(recordCount = 2, subjectCount = 2), "recordCount")
      refusedAt(conflictWith(k)(valueCount = 1), "valueCount")
      refusedAt(conflictWith(k)(normalizedValue = Some("10.5555/b.one")), "normalizedValue")
      refusedAt(conflictWith(k)(recordId = None), "recordId")
      refusedAt(conflictWith(k)(subjectId = None), "subjectId")
      refusedAt(conflictWith(k)(valueCount = 4), "valueCount")
    }
  }

  test("KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT: valueCount 1, recordCount >= 2 == subjectCount") {
    Vector("c-kr-doi-dblp", "c-kr-doi-dblp-oversize").foreach { n =>
      val k = conflicts(n)
      assert(k.recordId.isEmpty && k.subjectId.isEmpty && k.normalizedValue.isDefined, n)
      refusedAt(conflictWith(k)(valueCount = 2), "valueCount")
      refusedAt(conflictWith(k)(recordCount = 1, subjectCount = 1), "recordCount")
      refusedAt(conflictWith(k)(subjectCount = 3), "subjectCount")
      refusedAt(conflictWith(k)(recordId = Some("journals/contract/Gamma26")), "recordId")
      refusedAt(conflictWith(k)(subjectId = Some("dblp:journals/contract/Gamma26")), "subjectId")
      refusedAt(conflictWith(k)(normalizedValue = None), "normalizedValue")
    }
  }

  test("KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD: recordCount 1, valueCount 1, subjectCount >= 2") {
    Vector("c-ks-orcid-dblp-eps", "c-ks-orcid-dblp-eps-oversize").foreach { n =>
      val k = conflicts(n)
      assert(k.recordId.isDefined && k.subjectId.isEmpty && k.normalizedValue.isDefined, n)
      refusedAt(conflictWith(k)(recordCount = 2), "recordCount")
      refusedAt(conflictWith(k)(valueCount = 2), "valueCount")
      refusedAt(conflictWith(k)(subjectCount = 1), "subjectCount")
      refusedAt(
        conflictWith(k)(subjectId = Some(k.subjectIds.headOption.getOrElse("mnt1:" + "ab" * 16))),
        "subjectId"
      )
      refusedAt(conflictWith(k)(recordId = None), "recordId")
      refusedAt(conflictWith(k)(normalizedValue = None), "normalizedValue")
    }
  }

  test("conflict counts: observationCount >= 2 and bounds every other count") {
    val k = conflicts("c-ks-orcid-dblp-eps-oversize")
    refusedAt(conflictWith(k)(observationCount = 1, memberLimit = 0), "observationCount")
    refusedAt(conflictWith(k)(subjectCount = 4), "subjectCount")
    refusedAt(conflictWith(k)(observationCount = (1L << 53) + 1), "observationCount")
    val mv = conflicts("c-mv-doi-dblp-beta-oversize")
    refusedAt(conflictWith(mv)(valueCount = 4), "valueCount")
    refusedAt(conflictWith(mv)(oversize = false), "oversize")
    refusedAt(conflictWith(conflicts("c-mv-doi-dblp-beta"))(oversize = true), "oversize")
    Vector(1, 0, -5).foreach(l => refusedAt(conflictWith(mv)(memberLimit = l), "memberLimit"))
  }

  test(
    "conflict lists: inline lists are complete, sorted and distinct; a scalar is its list's only member"
  ) {
    val mv = conflicts("c-mv-doi-dblp-beta")
    refusedAt(conflictWith(mv)(normalizedValues = mv.normalizedValues.reverse), "normalizedValues")
    refusedAt(conflictWith(mv)(normalizedValues = mv.normalizedValues.take(1)), "normalizedValues")
    refusedAt(conflictWith(mv)(subjectIds = Vector("dblp:conf/contract/Gamma26")), "subjectIds")
    refusedAt(conflictWith(mv)(observationIds = mv.observationIds.reverse), "observationIds")
    refusedAt(conflictWith(mv)(observationIds = mv.observationIds.take(2)), "observationIds")
    val kr = conflicts("c-kr-doi-dblp")
    refusedAt(conflictWith(kr)(subjectIds = kr.subjectIds.reverse), "subjectIds")
    refusedAt(conflictWith(kr)(normalizedValues = Vector("10.5555/other")), "normalizedValues")
    refusedAt(conflictWith(kr)(normalizedValues = Vector()), "normalizedValues")
    val ks = conflicts("c-ks-orcid-dblp-eps")
    refusedAt(conflictWith(ks)(subjectIds = ks.subjectIds.take(1)), "subjectIds")
    refusedAt(conflictWith(ks)(subjectIds = ks.subjectIds :+ ks.subjectIds.head), "subjectIds")
  }

  test("conflict value lists sort under unsigned UTF-8, not UTF-16") {
    val k = conflicts("c-mv-doi-unicode-order")
    assertResult(Vector("10.5555/\uff41", "10.5555/\ud834\udd1e"))(k.normalizedValues)
    assert(utf8Compare(k.normalizedValues(0), k.normalizedValues(1)) < 0)
    assert(k.normalizedValues(0).compareTo(k.normalizedValues(1)) > 0)
    refusedAt(conflictWith(k)(normalizedValues = k.normalizedValues.reverse), "normalizedValues")
  }

  test("inline and oversize conflicts: oversize empties every list and keeps scalars and counts") {
    val in = conflicts("c-kr-doi-dblp")
    val over = conflicts("c-kr-doi-dblp-oversize")
    assertResult(in.conflictId)(over.conflictId)
    assertResult(
      (in.normalizedValue, in.observationCount, in.subjectCount, in.recordCount, in.valueCount)
    )(
      (
        over.normalizedValue,
        over.observationCount,
        over.subjectCount,
        over.recordCount,
        over.valueCount
      )
    )
    refusedAt(conflictWith(over)(observationIds = in.observationIds), "observationIds")
    refusedAt(conflictWith(over)(subjectIds = in.subjectIds), "subjectIds")
    refusedAt(conflictWith(over)(normalizedValues = in.normalizedValues), "normalizedValues")
    refusedAt(conflictWith(over)(sources = Some(in.provenance.sources)), "provenance.sources")
    refusedAt(
      conflictWith(in)(
        observationIds = Vector(),
        subjectIds = Vector(),
        normalizedValues = Vector()
      ),
      "observationIds"
    )
  }

  test(
    "conflict pointer rules: C1 forbids a pointer inline; oversize needs observations-by-conflict:<exc1>"
  ) {
    val in = conflicts("c-mv-doi-dblp-beta")
    refusedAt(
      conflictWith(in)(pointer = Some(Some(conflictPointer + in.conflictId.value))),
      "provenance.sourcesPointer"
    )
    val over = conflicts("c-mv-doi-dblp-beta-oversize")
    assertResult(Some(conflictPointer + over.conflictId.value))(over.provenance.sourcesPointer)
    refusedAt(
      conflictWith(over)(pointer = Some(Some(groupPointer + over.conflictId.value))),
      "provenance.sourcesPointer"
    )
    refusedAt(
      conflictWith(over)(pointer =
        Some(Some(conflictPointer + conflicts("c-kr-doi-dblp").conflictId.value))
      ),
      "provenance.sourcesPointer"
    )
  }

  test("C3: a MULTIPLE_VALUES_ON_SUBJECT work subject is workId(sourceType, recordId)") {
    val k = conflicts("c-mv-doi-dblp-beta")
    assertResult(Some("dblp:" + k.recordId.get))(k.subjectId)
    refusedAt(
      conflictWith(k)(
        subjectId = Some("dblp:conf/contract/Alpha26"),
        subjectIds = Vector("dblp:conf/contract/Alpha26")
      ),
      "subjectId"
    )
    refusedAt(
      conflictWith(k)(
        subjectId = Some("openalex:W7000000101"),
        subjectIds = Vector("openalex:W7000000101")
      ),
      "subjectId"
    )
    val fallback = "scw1:" + "ab" * 16
    refusedAt(
      conflictWith(k)(subjectId = Some(fallback), subjectIds = Vector(fallback)),
      "subjectId"
    )
    val over = conflicts("c-mv-doi-dblp-beta-oversize")
    refusedAt(conflictWith(over)(subjectId = Some("dblp:conf/contract/Alpha26")), "subjectId")
    val w = conflicts("c-mv-openalex-work-800")
    refusedAt(
      conflictWith(w)(subjectId = Some("openalex:W801"), subjectIds = Vector("openalex:W801")),
      "subjectId"
    )
    refusedAt(conflictWith(w)(recordId = Some("W801")), "subjectId")
    // A record-scoped work conflict names records of its own source only.
    val kr = conflicts("c-kr-doi-dblp")
    val foreign = Vector("dblp:journals/contract/Delta26", "openalex:W7000000101")
    refusedAt(conflictWith(kr)(subjectIds = foreign), "subjectIds")
  }

  test("C3: a conflict's sourceType is a dataset source with a work namespace") {
    val k = conflicts("c-kr-doi-dblp-oversize")
    Vector(SourceType.Orcid, SourceType.ScholarchainDerived, SourceType.UserQuery).foreach { t =>
      refusedAt(conflictWith(k)(sourceType = t), "sourceType")
    }
  }

  test(
    "C3: conflict provenance.sources are the involved records, sorted by (type, snapshot, record)"
  ) {
    val kr = conflicts("c-kr-doi-dblp")
    assertResult(Vector("journals/contract/Delta26", "journals/contract/Gamma26"))(
      kr.provenance.sources.map(_.recordId)
    )
    refusedAt(conflictWith(kr)(sources = Some(kr.provenance.sources.reverse)), "provenance.sources")
    refusedAt(conflictWith(kr)(sources = Some(kr.provenance.sources.take(1))), "provenance.sources")
    refusedAt(
      conflictWith(kr)(sources = Some(kr.provenance.sources :+ dblp("conf/contract/Zeta26"))),
      "provenance.sources"
    )
    val ks = conflicts("c-ks-orcid-dblp-eps")
    assertResult(Vector(dblp("conf/contract/Eps26")))(ks.provenance.sources)
    refusedAt(
      conflictWith(ks)(sources = Some(Vector(dblp("conf/contract/Zeta26")))),
      "provenance.sources"
    )
    val w = conflicts("c-kr-openalex-work")
    assertResult(Vector("W7000000102", "W7000000103"))(w.provenance.sources.map(_.recordId))
  }

  test("conflict digest and ID are recomputed; a tamper of either is refused") {
    val k = conflicts("c-ks-orcid-dblp-eps")
    val groupTag = right(ExactMemberDigest.group(k.observationIds))
    refusedAt(conflictWith(k)(memberDigest = groupTag), "memberDigest")
    val tampered = right(ExactConflictId.parse(flipLastHex(k.conflictId.value)))
    assertResult(Vector("conflictId"))(
      left(conflictWith(k)(conflictId = Some(tampered))).map(_.path)
    )
    refusedAt(conflictWith(k)(subjectKind = Work), "subjectKind")
    refusedAt(conflictWith(k)(snapshot = "has space"), "snapshot")
  }

  test("conflict fromObservations refuses observations outside the kind's scope") {
    def build(kind: ExactConflictKind, names: String*) =
      ExactIdentifierConflict.fromObservations(
        kind,
        names.toVector.map(obs),
        10,
        j04Producer,
        runJ04,
        exactPolicy
      )
    left(build(MV, "o-dblp-beta26-doi-0", "o-dblp-gamma26-doi-0"))
    left(build(KR, "o-dblp-beta26-doi-0", "o-dblp-beta26-doi-1"))
    left(build(KS, "o-dblp-eps26-orcid-0-0", "o-dblp-alpha26-orcid-0-0"))
    left(build(KR, "o-dblp-alpha26-doi-0", "o-oa-101-doi"))
    left(build(MV, "o-oa-101-doi", "o-oa-101-work"))
    left(build(KR, "o-dblp-gamma26-doi-0", "o-dblp-gamma26-doi-1"))
    left(build(MV, "o-oa-101-doi", "o-oa-101-ids-doi"))
    left(
      ExactIdentifierConflict.fromObservations(
        null,
        Vector(obs("o-oa-101-doi")),
        10,
        j04Producer,
        runJ04,
        exactPolicy
      )
    )
  }

  test("conflict provenance policy (C2): policyVersion required, no model or prompt version") {
    Vector(conflicts("c-kr-doi-dblp"), conflicts("c-kr-doi-dblp-oversize")).foreach { k =>
      refusedAt(conflictWith(k)(policy = None, model = Some("m-v1")), "provenance.policyVersion")
      refusedAt(conflictWith(k)(model = Some("m-v1")), "provenance.modelVersion")
      refusedAt(conflictWith(k)(prompt = Some("p-v1")), "provenance.promptVersion")
    }
  }

  // ---- strict decoding ---------------------------------------------------------------------------

  private def readerOf(n: String): String => Either[Vector[ValidationError], Any] =
    n match {
      case "observation" => ExactIdentifierObservation.read
      case "group"       => ExactIdentifierGroup.read
      case _             => ExactIdentifierConflict.read
    }

  private lazy val samples: Vector[(String, String)] = Vector(
    "observation" -> obsVectors("o-oa-101-doi")("text").str,
    "observation" -> obsVectors("o-dblp-alpha26-orcid-0-0")("text").str,
    "group" -> groupVectors("g-doi-cross-source")("text").str,
    "group" -> groupVectors("g-doi-cross-source-oversize")("text").str,
    "conflict" -> conflictVectors("c-mv-doi-dblp-beta")("text").str,
    "conflict" -> conflictVectors("c-kr-doi-dblp-oversize")("text").str
  )

  test("strict decoding: every missing key, an unknown key and a duplicate key are refused") {
    samples.foreach { case (kind, text) =>
      val read = readerOf(kind)
      assert(read(text).isRight, kind)
      topLevelKeys(text).foreach(k => left(read(removeKey(text, k)), s"$kind without $k"))
      left(read(addKey(text, "extra", ujson.Null)), kind)
      left(read(addKey(text, "confidence", ujson.Num(1))), kind)
      left(
        read(
          text.replaceFirst("\\{\"schemaVersion\":", "{\"namespace\":\"doi\",\"schemaVersion\":")
        ),
        kind
      )
      left(
        read(text.replaceFirst("\"provenance\":\\{", "\"provenance\":{\"producer\":\"x\",")),
        kind
      )
      left(read(text.dropRight(1) + ",\"provenance\":null}"), kind)
    }
  }

  test("strict decoding: the schema version is checked first, against an exact allowlist") {
    val wrong = Vector(
      "exact-identifier-observation-v2",
      "exact-identifier-group-v2",
      "exact-identifier-conflict-v2",
      "exact-conflict-v1",
      "source-identifier-assertion-v1",
      "work-v1",
      "EXACT-IDENTIFIER-GROUP-V1",
      ""
    )
    samples.foreach { case (kind, text) =>
      val read = readerOf(kind)
      val own = ujson.read(text)("schemaVersion").str
      wrong.filter(_ != own).foreach { w =>
        val errors = left(read(addKey(text, "schemaVersion", ujson.Str(w))), s"$kind as $w")
        assertResult(Vector("schemaVersion"), s"$kind as $w")(errors.map(_.path))
      }
      left(read(addKey(text, "schemaVersion", ujson.Num(1))), kind)
      left(read(addKey(text, "schemaVersion", ujson.Null)), kind)
    }
    assertResult(ExactIdentifierObservation.schemaVersion)("exact-identifier-observation-v1")
    assertResult(ExactIdentifierGroup.schemaVersion)("exact-identifier-group-v1")
    assertResult(ExactIdentifierConflict.schemaVersion)("exact-identifier-conflict-v1")
  }

  test("strict decoding: nested members and provenance are strict, and types are checked") {
    val g = ujson.read(groupVectors("g-doi-cross-source")("text").str)
    val unknownMember = ujson.copy(g)
    unknownMember("members").arr(0).obj("score") = ujson.Num(1)
    left(ExactIdentifierGroup.read(ujson.write(unknownMember)))
    val missingMember = ujson.copy(g)
    missingMember("members").arr(0).obj.remove("sourcePath")
    left(ExactIdentifierGroup.read(ujson.write(missingMember)))
    val badSource = ujson.copy(g)
    badSource("members").arr(0)("source").obj("extra") = ujson.Str("x")
    left(ExactIdentifierGroup.read(ujson.write(badSource)))
    val text = groupVectors("g-doi-cross-source")("text").str
    left(ExactIdentifierGroup.read(addKey(text, "memberCount", ujson.Str("3"))))
    left(ExactIdentifierGroup.read(addKey(text, "memberCount", ujson.Num(3.5))))
    left(ExactIdentifierGroup.read(addKey(text, "oversize", ujson.Str("false"))))
    left(ExactIdentifierGroup.read(addKey(text, "namespace", ujson.Null)))
    left(ExactIdentifierGroup.read(addKey(text, "namespace", ujson.Str("DOI"))))
    left(ExactIdentifierGroup.read(addKey(text, "members", ujson.Null)))
    val k = conflictVectors("c-kr-doi-dblp")("text").str
    left(
      ExactIdentifierConflict.read(
        addKey(k, "kind", ujson.Str("SAME_KEY_ON_DIFFERENT_SUBJECT_KINDS"))
      )
    )
    left(
      ExactIdentifierConflict.read(addKey(k, "observationIds", ujson.Arr(ujson.Str("eio1:XYZ"))))
    )
    left(ExactIdentifierConflict.read(addKey(k, "subjectIds", ujson.Null)))
    val o = obsVectors("o-oa-101-doi")("text").str
    left(ExactIdentifierObservation.read(addKey(o, "originKind", ujson.Str("work_field"))))
    left(
      ExactIdentifierObservation.read(addKey(o, "sourceAssertionId", ujson.Str("sia1:" + "0" * 31)))
    )
  }

  // ---- vocabulary and registries -----------------------------------------------------------------

  private val forbidden = Vector(
    "verified",
    "validated",
    "confirmed",
    "confidence",
    "score",
    "identity",
    "canonical",
    "resolved",
    "match",
    "decision",
    "winner",
    "sameas",
    "researcher"
  )

  private def keysOf(v: ujson.Value): Vector[String] =
    v match {
      case o: ujson.Obj => o.value.toVector.flatMap { case (k, x) => k +: keysOf(x) }
      case a: ujson.Arr => a.value.toVector.flatMap(keysOf)
      case _            => Vector()
    }

  test(
    "vocabulary: no wire key, field name or enum value implies verification, identity or a match"
  ) {
    val texts =
      obsVectors.values.map(_("text").str) ++ groupVectors.values.map(_("text").str) ++
        conflictVectors.values.map(_("text").str)
    val words = texts.flatMap(t => keysOf(ujson.read(t))).toSet ++
      ExactConflictKind.values.map(_.wire) ++ ExactObservationOrigin.values.map(_.wire) ++
      (obs.values.head.productElementNames ++ groups.values.head.productElementNames ++
        conflicts.values.head.productElementNames ++ inlineGroup.members.head.productElementNames).toSet
    assert(words.size > 40)
    words.foreach { w =>
      forbidden.foreach(f => assert(!w.toLowerCase.contains(f), s"'$w' contains '$f'"))
    }
    assertResult(Vector("WORK", "MENTION", "INSTITUTION", "TOPIC"))(
      SourceSubjectKind.values.map(_.wire)
    )
    // 08 s1: a test of the field set.
    assertResult(
      Set(
        "schemaVersion",
        "groupId",
        "namespace",
        "normalizedValue",
        "subjectKind",
        "memberCount",
        "subjectCount",
        "memberLimit",
        "oversize",
        "memberDigest",
        "members",
        "provenance"
      )
    )(topLevelKeys(ExactIdentifierGroup.write(inlineGroup)).toSet)
    assertResult(Set("observationId", "source", "subjectId", "sourcePath"))(
      ujson.read(ExactIdentifierGroup.write(inlineGroup))("members").arr(0).obj.keys.toSet
    )
    assertResult(
      Set(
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
    )(topLevelKeys(ExactIdentifierConflict.write(conflicts("c-kr-doi-dblp"))).toSet)
  }

  private def domainClasses(): Vector[Class[_]] = {
    val loc = classOf[ExactIdentifierGroup].getProtectionDomain.getCodeSource.getLocation
    val path = java.nio.file.Paths.get(loc.toURI)
    val names: Vector[String] =
      if (java.nio.file.Files.isDirectory(path)) {
        val dir = path.resolve("scholarchain").resolve("domain")
        val s = java.nio.file.Files.list(dir)
        try s.iterator().asScala.map(_.getFileName.toString).filter(_.endsWith(".class")).toVector
        finally s.close()
      } else {
        val jar = new java.util.jar.JarFile(path.toFile)
        try
          jar
            .entries()
            .asScala
            .map(_.getName)
            .filter(n =>
              n.startsWith("scholarchain/domain/") && n.endsWith(".class") && n.count(_ == '/') == 2
            )
            .map(_.stripPrefix("scholarchain/domain/"))
            .toVector
        finally jar.close()
      }
    names.sorted.map(n =>
      Class.forName(
        "scholarchain.domain." + n.stripSuffix(".class"),
        false,
        getClass.getClassLoader
      )
    )
  }

  test("no public core method takes a C5 record and returns a researcher, identity or match type") {
    val c5: Set[Class[_]] = Set(
      classOf[ExactIdentifierObservation],
      classOf[ExactIdentifierGroup],
      classOf[ExactIdentifierConflict],
      classOf[ExactGroupMember]
    )
    val banned = Vector(
      "ResearcherId",
      "ExternalId",
      "MatchDecision",
      "MatchOutcome",
      "CanonicalResearcher",
      "AuthorshipRecord",
      "AnchorKey"
    )
    val classes = domainClasses()
    assert(classes.size > 50, classes.size)
    var checked = 0
    classes.foreach { cls =>
      val isC5 = cls.getName.startsWith("scholarchain.domain.Exact")
      cls.getDeclaredMethods.filter(m => Modifier.isPublic(m.getModifiers)).foreach { m =>
        val takesC5 = m.getParameterTypes.exists(p => c5.contains(p)) ||
          m.getGenericParameterTypes.exists(t => c5.exists(k => t.getTypeName.contains(k.getName)))
        if (takesC5 || isC5) {
          checked += 1
          val ret = m.getGenericReturnType.getTypeName
          banned.foreach(b =>
            assert(!ret.contains("scholarchain.domain." + b), s"${cls.getName}.${m.getName}: $ret")
          )
          if (isC5 && !m.isSynthetic)
            forbidden.foreach(f =>
              assert(!m.getName.toLowerCase.contains(f), s"${cls.getName}.${m.getName}")
            )
        }
      }
    }
    assert(checked > 30, checked)
  }

  test(
    "registries: DomainContracts stays at 20, ExactIdentifierContracts has 3, SourceAssertionContracts unchanged"
  ) {
    assertResult(20)(DomainContracts.records.size)
    assert(!DomainContracts.schemaVersions.exists(_.startsWith("exact-")))
    assertResult(Vector(ExactIdentifierObservation, ExactIdentifierGroup, ExactIdentifierConflict))(
      ExactIdentifierContracts.records
    )
    assertResult(
      Vector(
        "exact-identifier-observation-v1",
        "exact-identifier-group-v1",
        "exact-identifier-conflict-v1"
      )
    )(ExactIdentifierContracts.schemaVersions)
    assertResult(Vector(SourceIdentifierAssertion, SourceAssociation))(
      SourceAssertionContracts.records
    )
    assertResult(Vector("source-identifier-assertion-v1", "source-association-v1"))(
      SourceAssertionContracts.schemaVersions
    )
    assert(
      ExactIdentifierContracts.schemaVersions
        .intersect(DomainContracts.schemaVersions ++ SourceAssertionContracts.schemaVersions)
        .isEmpty
    )
    // RR5 carried over: eio1, eig1 and exc1 are not reserved prefixes.
    Vector("eio1", "eig1", "exc1").foreach(p => assert(!IdGrammar.ReservedPrefixes.contains(p), p))
    assertResult(Vector("SOURCE_ASSERTION", "WORK_FIELD"))(
      ExactObservationOrigin.values.map(_.wire)
    )
    assertResult(Vector(MV.wire, KR.wire, KS.wire))(ExactConflictKind.values.map(_.wire))
  }

  // ---- further adversarial edges -------------------------------------------------------------------

  test("list subjects must have the record's subject kind: no work in a mention list, and back") {
    val g = groups("g-orcid-dblp-e")
    val m = g.members.head
    val asWork = right(
      ExactGroupMember.create(m.observationId, m.source, "dblp:conf/contract/Eps26", m.sourcePath)
    )
    refusedAt(groupWith(g)(members = asWork +: g.members.tail), "members")
    val ks = conflicts("c-ks-orcid-dblp-eps")
    refusedAt(
      conflictWith(ks)(subjectIds = Vector("dblp:conf/contract/Eps26", ks.subjectIds(1))),
      "subjectIds"
    )
    val kr = conflicts("c-kr-openalex-work")
    refusedAt(
      conflictWith(kr)(subjectIds = Vector("mnt1:" + "ab" * 16, "mnt1:" + "cd" * 16)),
      "subjectIds"
    )
  }

  test("an inline group refuses one subject listed under two source records") {
    val e00 = obs("o-dblp-eps26-orcid-0-0")
    val e10 = obs("o-dblp-eps26-orcid-1-0")
    val stray = obs("o-oa-101-orcid")
    val members = Vector(
      right(ExactGroupMember.of(e00)),
      right(ExactGroupMember.of(e10)),
      right(
        ExactGroupMember.create(stray.observationId, stray.source, e00.subjectId, stray.sourcePath)
      )
    ).sortBy(_.observationId.value)
    val digest = right(ExactMemberDigest.group(members.map(_.observationId)))
    val sources = ExactIdentifierRules.sortedSources(members.map(_.source))
    refusedAt(
      groupWith(groups("g-orcid-dblp-e"))(
        memberCount = 3,
        subjectCount = 2,
        memberDigest = digest,
        members = members,
        sources = Some(sources)
      ),
      "members"
    )
  }

  test("counts reach 2^53 exactly; a memberLimit outside Int is refused on decode") {
    right(groupWith(overGroup)(memberCount = 1L << 53))
    right(conflictWith(conflicts("c-kr-doi-dblp-oversize"))(observationCount = 1L << 53))
    val text = groupVectors("g-doi-cross-source-oversize")("text").str
    left(ExactIdentifierGroup.read(text.replace("\"memberLimit\":2", "\"memberLimit\":2147483648")))
    left(
      ExactIdentifierGroup.read(
        text.replace("\"memberCount\":3", "\"memberCount\":9007199254740993")
      )
    )
  }

  test("an openalex-author or openalex-work value is never a WORK_FIELD observation") {
    Vector("o-oa-101-author", "o-oa-101-work").foreach { n =>
      val o = obs(n)
      val path = if (o.subjectKind == Mention) "authors[0].sourceAuthorIds[0]" else "sourceUrls[0]"
      refusedAt(
        obsWith(o)(originKind = WF, sourceAssertionId = None, sourcePath = path),
        "sourcePath"
      )
    }
  }

  test("conflict sources carry the conflict's own snapshot") {
    val kr = conflicts("c-kr-doi-dblp")
    val other = kr.provenance.sources.map(s => src(s.sourceType, "dblp-other-snapshot", s.recordId))
    refusedAt(conflictWith(kr)(sources = Some(other)), "provenance.sources")
    refusedAt(conflictWith(kr)(snapshot = "dblp-other-snapshot"), "provenance.sources")
  }

  // 03 s6: "DOI values are NFC, lower case and well formed." A group or conflict key never comes from
  // anything but a normalized observation value, so a DOI key that is not NFC and lower case cannot
  // be produced by the design. This test reads s6 as binding on the group and conflict records too.
  test("a DOI key in a group or conflict is NFC and lower case (03 s6)") {
    val decomposed = "10.5555/cafe" + 0x0301.toChar // NFD form of 10.5555/caf<e-acute>
    val upperAcute = "10.5555/caf" + 0x00c9.toChar // upper-case E-acute
    val cases: Vector[(String, Either[Vector[ValidationError], Any])] = Vector(
      "inline group, upper case" ->
        groupWith(inlineGroup)(normalizedValue = "10.5555/CONTRACT.SHARED"),
      "oversize group, upper case" ->
        groupWith(overGroup)(normalizedValue = "10.5555/CONTRACT.SHARED"),
      "oversize group, not NFC" -> groupWith(overGroup)(normalizedValue = decomposed),
      "oversize group, upper-case non-ASCII" -> groupWith(overGroup)(normalizedValue = upperAcute),
      "oversize KEY_ON_MULTIPLE_RECORDS conflict, upper case" ->
        conflictWith(conflicts("c-kr-doi-dblp-oversize"))(
          normalizedValue = Some("10.5555/C.SHARED")
        ),
      "inline MULTIPLE_VALUES conflict, upper-case list value" ->
        conflictWith(conflicts("c-mv-doi-dblp-beta"))(
          normalizedValues = Vector("10.5555/B.ONE", "10.5555/b.two")
        )
    )
    // Sanity: each stated value is not a fixed point of the 4C DOI normalization.
    Vector("10.5555/CONTRACT.SHARED", decomposed, upperAcute, "10.5555/C.SHARED").foreach { v =>
      assert(!SourceIdentifierNormalization.normalize(Doi, v).contains(v), v)
    }
    val accepted = cases.collect { case (label, Right(_)) => label }
    assert(
      accepted.isEmpty,
      "accepted a DOI key that is not NFC lower case: " + accepted.mkString("; ")
    )
  }

  // ---- Ruling K1 (phase-4d 16), work order 4D-TEST-CONTRACTS-2 ------------------------------------
  //
  // Every key a group or conflict carries (the group normalizedValue, the conflict normalizedValue
  // scalar and every normalizedValues entry) must satisfy normalize(namespace, v) == Some(v), in all
  // four indexable namespaces. Each case rekeys an otherwise valid record, with its ID and pointer
  // recomputed, so a fixed point must be accepted (the control) and any other key refused.

  private lazy val keyVectors: Vector[(IdentifierNamespace, String, Boolean)] =
    section("keyFixedPoints").map(v =>
      (ns(v("namespace").str), units(v("value")), v("fixedPoint").bool)
    )

  private val fakeDigest = "sha256:" + "7" * 64

  /** Every rekeyed record for `n` and `v`, labelled. */
  private def rekeyed(
      n: IdentifierNamespace,
      v: String
  ): Vector[(String, Either[Vector[ValidationError], Any])] = {
    def groupsOf = groups.toVector.sortBy(_._1).filter(_._2.namespace == n)
    def conflictsOf = conflicts.toVector.sortBy(_._1).filter(_._2.namespace == n)
    val g = groupsOf.map { case (name, b) => s"group $name" -> groupWith(b)(normalizedValue = v) }
    val streamedGroup = Vector(
      "oversize group factory" ->
        ExactIdentifierGroup.oversize(n, v, 5, 2, fakeDigest, 2, j04Producer, runJ04, exactPolicy)
    )
    val k = conflictsOf.flatMap { case (name, b) =>
      b.kind match {
        case ExactConflictKind.MultipleValuesOnSubject =>
          if (b.oversize) Vector()
          else {
            val keep = b.normalizedValues.head
            if (keep == v) Vector()
            else
              Vector(
                s"conflict $name list entry" ->
                  conflictWith(b)(normalizedValues = UnsignedUtf8.sorted(Vector(keep, v)))
              )
          }
        case _ =>
          Vector(
            s"conflict $name scalar" -> conflictWith(b)(
              normalizedValue = Some(v),
              normalizedValues = if (b.oversize) Vector() else Vector(v)
            )
          )
      }
    }
    val kind =
      if (ExactConflictKind.applies(KR, n)) KR else KS
    val record = if (kind == KR) None else Some("conf/contract/K1")
    val streamedConflict = Vector(
      s"oversize ${kind.wire} conflict factory" -> ExactIdentifierConflict.oversize(
        kind,
        n,
        SourceType.OpenAlex,
        oaSnap,
        record,
        None,
        Some(v),
        5,
        2,
        if (kind == KR) 2 else 1,
        1,
        fakeDigest,
        2,
        j04Producer,
        runJ04,
        exactPolicy
      )
    )
    g ++ streamedGroup ++ k ++ streamedConflict
  }

  test("K1: the key vectors split into fixed points and non-fixed points by the core normalizer") {
    assertResult(32)(keyVectors.size)
    assertResult(9)(keyVectors.count(_._3))
    keyVectors.foreach { case (n, v, fixed) =>
      assertResult(fixed, s"${n.wire} '$v'")(
        SourceIdentifierNormalization.normalize(n, v).contains(v)
      )
      assert(Text.isToken(v), v)
    }
    assertResult(Set("doi", "openalex-work", "orcid", "openalex-author"))(
      keyVectors.map(_._1.wire).toSet
    )
  }

  test("K1: a fixed-point key is accepted by every group and conflict of its namespace (control)") {
    val refused = keyVectors.filter(_._3).flatMap { case (n, v, _) =>
      val cases = rekeyed(n, v)
      assert(cases.size >= 3, s"${n.wire} '$v' has only ${cases.size} cases")
      cases.collect { case (label, Left(e)) => s"${n.wire} '$v' $label: ${messages(e)}" }
    }
    assert(refused.isEmpty, refused.mkString("\n"))
  }

  test(
    "K1: fixture, URL-form, sentinel, wrong-case and wrong-kind keys are refused in every record"
  ) {
    val accepted = keyVectors.filterNot(_._3).flatMap { case (n, v, _) =>
      rekeyed(n, v).collect { case (label, Right(_)) => s"${n.wire} '$v' $label" }
    }
    assert(
      accepted.isEmpty,
      "accepted a key that is not a fixed point:\n" + accepted.mkString("\n")
    )
  }

  test("K1: the named non-DOI cases are refused at the key itself") {
    val work = groups("g-openalex-work-199")
    val workKr = conflicts("c-kr-openalex-work")
    val workMv = conflicts("c-mv-openalex-work-800")
    val author = groups("g-openalex-author-22")
    val authorKs = conflicts("c-ks-openalex-author")
    val orcid = groups("g-orcid-cross-source")
    val orcidKs = conflicts("c-ks-orcid-dblp-eps-oversize")
    val x = "0000-0002-1825-0097"
    refusedAt(groupWith(work)(normalizedValue = "fixture-openalex:W1"), "normalizedValue")
    refusedAt(
      ExactIdentifierGroup.oversize(
        IdentifierNamespace.OpenAlexWork,
        "fixture-openalex:W1",
        5,
        2,
        fakeDigest,
        2,
        j04Producer,
        runJ04,
        exactPolicy
      ),
      "normalizedValue"
    )
    refusedAt(
      conflictWith(workKr)(
        normalizedValue = Some("fixture-openalex:W1"),
        normalizedValues = Vector("fixture-openalex:W1")
      ),
      "normalizedValue"
    )
    refusedAt(
      conflictWith(workMv)(normalizedValues =
        UnsignedUtf8.sorted(Vector("W800", "fixture-openalex:W1"))
      ),
      "normalizedValues"
    )
    refusedAt(groupWith(author)(normalizedValue = "A9999999999"), "normalizedValue")
    refusedAt(
      groupWith(author)(normalizedValue = "https://openalex.org/A7000000022"),
      "normalizedValue"
    )
    refusedAt(
      conflictWith(authorKs)(
        normalizedValue = Some("A9999999999"),
        normalizedValues = Vector("A9999999999")
      ),
      "normalizedValue"
    )
    refusedAt(groupWith(orcid)(normalizedValue = "https://orcid.org/" + x), "normalizedValue")
    refusedAt(
      conflictWith(orcidKs)(normalizedValue = Some("https://orcid.org/" + x)),
      "normalizedValue"
    )
    // The unchanged records stay valid: the refusals come from the key alone.
    Vector(work, author, orcid).foreach(g => right(groupWith(g)()))
    Vector(workKr, workMv, authorKs, orcidKs).foreach(k => right(conflictWith(k)()))
  }
}
