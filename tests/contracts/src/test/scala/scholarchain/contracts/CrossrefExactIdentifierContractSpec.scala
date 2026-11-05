package scholarchain.contracts

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._

import ContractSupport._

// Characterization for Phase 4H (work order 4H-H2), written before any 4H implementation. Build
// variant: contractTests, Scala 3, against `core` only; core212 is not reachable from
// contractTests.
//
// It shows that core's exact-identifier contracts already accept observations built from CROSSREF
// J02 assertions: a CROSSREF WORK doi observation whose subject is crossref:<doi>, and a CROSSREF
// MENTION orcid observation, both with originPolicyVersion crossref-slice-v1, and DBLP plus
// CROSSREF cross-source groups. Expected values come from
// contracts/crossref-exact-identifier-vectors.independent.json, written by
// tests/adversarial/hadoop/tools/expected_crossref_enrichment.py (python3 -I -B, standard library
// only), which shares no code with modules/core and was written without reading it. Every test
// goes through the public core API. A failing test here marks a defect in core, owned by
// domain-engineer, and is left in place.
class CrossrefExactIdentifierContractSpec extends AnyFunSuite {

  private val resource = "contracts/crossref-exact-identifier-vectors.independent.json"

  /** SHA-256 of the vector file, recorded when the generator wrote it. */
  private val PinnedSha256 = "9739b41ac77e7a81b4347f6ac27aa6ad2ab0ebbbdb2f3915f9a178ab5438c2e8"

  private lazy val bytes: Array[Byte] = {
    val stream = getClass.getClassLoader.getResourceAsStream(resource)
    if (stream == null) throw new IllegalStateException(s"missing resource $resource")
    try stream.readAllBytes()
    finally stream.close()
  }
  private lazy val doc: ujson.Value = ujson.read(new String(bytes, StandardCharsets.UTF_8))
  private lazy val c: ujson.Value = doc("constants")

  private def section(n: String): Vector[ujson.Value] = doc(n).arr.toVector
  private def name(v: ujson.Value): String = v("name").str
  private def run(key: String): RunId = right(RunId.parse(c(key).str))
  private def ns(w: String): IdentifierNamespace = rightE(IdentifierNamespace.parse(w))
  private def kind(w: String): SourceSubjectKind = rightE(SourceSubjectKind.parse(w))
  private def sameJson(a: String, b: String): Boolean = ujson.read(a) == ujson.read(b)

  private def sha256Hex(data: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(data).map(b => f"${b & 0xff}%02x").mkString

  private lazy val crossref: SourceType = rightE(SourceType.parse("CROSSREF"))

  private lazy val assertionVectors: Vector[ujson.Value] = section("assertions")
  private lazy val assertionByName: Map[String, ujson.Value] =
    assertionVectors.map(v => name(v) -> v).toMap
  private lazy val observationVectors: Map[String, ujson.Value] =
    section("observations").map(v => name(v) -> v).toMap

  private def crossrefRef(recordId: String): SourceRef =
    right(SourceRef.create(crossref, c("crossrefSnapshot").str, recordId))

  private def obsProv(ref: SourceRef, j03: RunId = run("runJ03")): Provenance =
    right(
      Provenance.create(
        c("j03Producer").str,
        Vector(ref),
        None,
        j03,
        Some(c("exactPolicy").str),
        None,
        None,
        None
      )
    )

  private def assertion(v: ujson.Value): SourceIdentifierAssertion =
    right(SourceIdentifierAssertion.read(v("text").str), name(v))

  /** The observation vector built from an assertion vector: a-cr-x becomes o-cr-x. */
  private def target(v: ujson.Value): ujson.Value = observationVectors("o" + name(v).drop(1))

  test("the vector file is present once, pinned and synthetic, with every section at its size") {
    assertResult(1, resourceLocations(resource))(resourceLocations(resource).size)
    assert(resourceLocations(resource).head.contains("/tests/contracts/"))
    assertResult(PinnedSha256)(sha256Hex(bytes))
    assert(doc("synthetic").bool)
    assertResult(4)(assertionVectors.size)
    assertResult(6)(observationVectors.size)
    assertResult(2)(section("groups").size)
    assertResult("CROSSREF")(crossref.wire)
    assertResult("crossref-slice-v1")(c("crossrefPolicy").str)
  }

  test("each CROSSREF assertion decodes, writes back byte for byte, and its sia1 is recomputed") {
    assertionVectors.foreach { v =>
      val n = name(v)
      val a = assertion(v)
      val namespace = ns(v("namespace").str)
      val raw = v("rawValue").str
      assertResult(v("text").str, n)(SourceIdentifierAssertion.write(a))
      assertResult(v("assertionId").str, n)(a.assertionId.value)
      val ref = crossrefRef(v("recordId").str)
      val sia = right(StableIds.sourceIdentifierAssertionId(ref, v("sourcePath").str, namespace), n)
      assertResult(v("assertionId").str, n)(sia.value)
      assertResult(Some(v("normalizedValue").str), n)(
        SourceIdentifierNormalization.normalize(namespace, raw)
      )
      assert(ExactIdentifierRules.isEligible(namespace, raw), n)
    }
  }

  test("a CROSSREF doi assertion's subject is crossref:<recordId>, the recordId of its raw DOI") {
    val dois = assertionVectors.filter(_("namespace").str == "doi")
    assertResult(2)(dois.size)
    dois.foreach { v =>
      val n = name(v)
      val raw = v("rawValue").str
      assertResult(v("recordId").str, n)(right(CrossrefDoi.recordId(raw), n))
      assertResult(v("subjectId").str, n)(right(StableIds.crossrefWorkId(raw), n).value)
      assertResult("crossref:" + v("recordId").str, n)(v("subjectId").str)
    }
    // One raw DOI differs from its recordId only by case, as Crossref may return it.
    assert(dois.exists(v => v("rawValue").str != v("recordId").str))
  }

  test("StableIds computes the eio1 of every CROSSREF and DBLP observation vector") {
    observationVectors.foreach { case (n, v) =>
      val st = rightE(SourceType.parse(v("sourceType").str))
      val ref = right(SourceRef.create(st, v("snapshot").str, v("recordId").str), n)
      val origin =
        if (v("originKind").str == "SOURCE_ASSERTION") ExactObservationOrigin.SourceAssertion
        else ExactObservationOrigin.WorkField
      assertResult(v("originKind").str, n)(origin.wire)
      val id = right(
        StableIds
          .exactIdentifierObservationId(ref, origin, v("sourcePath").str, ns(v("namespace").str)),
        n
      )
      assertResult(v("observationId").str, n)(id.value)
    }
  }

  test("fromAssertion builds the CROSSREF WORK doi and MENTION orcid observations exactly") {
    assertionVectors.foreach { v =>
      val n = name(v)
      val a = assertion(v)
      val ref = crossrefRef(v("recordId").str)
      val made = right(ExactIdentifierObservation.fromAssertion(a, run("runJ02"), obsProv(ref)), n)
      val t = target(v)
      assertResult(t("text").str, n)(ExactIdentifierObservation.write(made))
      assertResult(kind(t("subjectKind").str), n)(made.subjectKind)
      assertResult(t("subjectId").str, n)(made.subjectId)
      assertResult(Some(a.assertionId), n)(made.sourceAssertionId)
      assertResult(ExactObservationOrigin.SourceAssertion, n)(made.originKind)
      assertResult(c("crossrefPolicy").str, n)(made.originPolicyVersion)
      assertResult(crossref, n)(made.source.sourceType)
    }
    assertResult(Set(("doi", "WORK"), ("orcid", "MENTION")))(
      assertionVectors.map(v => (v("namespace").str, v("subjectKind").str)).toSet
    )
  }

  test("a CROSSREF observation ID holds no identifier RunId: another J03 run gives the same eio1") {
    assertionVectors.foreach { v =>
      val n = name(v)
      val ref = crossrefRef(v("recordId").str)
      val other = right(RunId.parse("run-" + "4a" * 16))
      val made = right(
        ExactIdentifierObservation.fromAssertion(assertion(v), run("runJ02"), obsProv(ref, other)),
        n
      )
      assertResult(target(v)("observationId").str, n)(made.observationId.value)
      assertResult(other, n)(made.provenance.runId)
    }
  }

  test("every observation vector decodes and writes back byte for byte") {
    observationVectors.foreach { case (n, v) =>
      val o = right(ExactIdentifierObservation.read(v("text").str), n)
      assertResult(v("text").str, n)(ExactIdentifierObservation.write(o))
      assertResult(v("observationId").str, n)(o.observationId.value)
      assertResult(v("normalizedValue").str, n)(o.normalizedValue)
      assertResult(v("originPolicyVersion").str, n)(o.originPolicyVersion)
      assertResult(v("sourceType").str, n)(o.source.sourceType.wire)
    }
  }

  test("create accepts each CROSSREF observation field by field") {
    observationVectors.filter(_._2("sourceType").str == "CROSSREF").foreach { case (n, v) =>
      val a = assertion(assertionByName("a" + n.drop(1)))
      val made = ExactIdentifierObservation.create(
        right(ExactObservationId.parse(v("observationId").str), n),
        ns(v("namespace").str),
        v("normalizedValue").str,
        kind(v("subjectKind").str),
        v("subjectId").str,
        ExactObservationOrigin.SourceAssertion,
        Some(a.assertionId),
        v("sourcePath").str,
        ujson.read(v("text").str)("rawValue").str,
        right(RunId.parse(v("originRunId").str), n),
        v("originPolicyVersion").str,
        obsProv(crossrefRef(v("recordId").str))
      )
      assertResult(v("text").str, n)(ExactIdentifierObservation.write(right(made, n)))
    }
  }

  test("DBLP plus CROSSREF doi and orcid groups are built by fromObservations and decode exactly") {
    section("groups").foreach { g =>
      val n = name(g)
      val members = g("members").arr.toVector.map(m =>
        right(ExactIdentifierObservation.read(observationVectors(m.str)("text").str), n)
      )
      val built = right(
        ExactIdentifierGroup.fromObservations(
          members,
          c("memberLimit").num.toInt,
          c("j04Producer").str,
          run("runJ04"),
          c("exactPolicy").str
        ),
        n
      )
      assert(
        sameJson(g("text").str, ExactIdentifierGroup.write(built)),
        n + ": " + ExactIdentifierGroup.write(built)
      )
      assertResult(g("groupId").str, n)(built.groupId.value)
      assertResult(g("memberDigest").str, n)(built.memberDigest)
      assertResult(built, n)(right(ExactIdentifierGroup.read(g("text").str), n))
      assertResult(Set("CROSSREF", "DBLP"), n)(built.members.map(_.source.sourceType.wire).toSet)
      assert(!built.oversize, n)
    }
  }
}
