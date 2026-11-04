package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import Fixtures._
import ExactSamples._

/** Ruling K1 (Phase 4D `16`): every key that a group or conflict carries is a fixed point of
  * `SourceIdentifierNormalization.normalize`, in all four indexed namespaces. Each case below
  * builds the record with a correctly recomputed ID, digest and pointer, so the key rule is the
  * only one that can refuse it. Every value is synthetic. Shared test source for core and core212.
  */
class ExactIdentifierKeySpec extends AnyFunSuite {

  import IdentifierNamespace._

  private val nfd = "10.1234/cafe" + String.valueOf(0x0301.toChar)
  private val upperAccent = "10.5555/caf" + String.valueOf(0x00c9.toChar)

  test("keyProblem: normalized keys are fixed points, and every other spelling is refused") {
    Vector(
      Doi -> doi,
      Doi -> ("10.1234/caf" + String.valueOf(0x00e9.toChar)),
      Orcid -> ada,
      Orcid -> "0000-0002-1694-233X",
      OpenAlexAuthor -> "A5000000001",
      OpenAlexWork -> "W9000000001"
    ).foreach { case (ns, v) =>
      assertResult(None, ns.wire + " " + v)(ExactIdentifierRules.keyProblem(ns, v))
    }
    Vector(
      Doi -> "10.5555/CONTRACT.SHARED",
      Doi -> nfd,
      Doi -> upperAccent,
      Doi -> ("https://doi.org/" + doi),
      Doi -> "doi:10.1234/synthetic.1",
      Doi -> "not-a-doi",
      Orcid -> ("https://orcid.org/" + ada),
      Orcid -> "0000-0002-1825-0098",
      Orcid -> "0000-0002-1694-233x",
      OpenAlexAuthor -> "https://openalex.org/A5000000001",
      OpenAlexAuthor -> "A9999999999",
      OpenAlexAuthor -> "fixture-openalex:A1",
      OpenAlexWork -> "fixture-openalex:W1",
      OpenAlexWork -> "https://openalex.org/W9000000001",
      OpenAlexWork -> "w9000000001",
      OpenAlexWork -> "A5000000001"
    ).foreach { case (ns, v) =>
      assert(ExactIdentifierRules.keyProblem(ns, v).isDefined, ns.wire + " " + v)
    }
  }

  // ---- groups ------------------------------------------------------------------------------------

  private def rekeyed(g: ExactIdentifierGroup, key: String) = {
    val id = ok(StableIds.exactIdentifierGroupId(g.namespace, key, g.memberCount, g.memberDigest))
    val prov =
      if (g.oversize)
        ok(
          Provenance.create(
            producer,
            Vector(),
            Some(ExactIdentifierGroup.PointerPrefix + id.value),
            exactRun,
            Some(exactPolicy),
            None,
            None,
            None
          )
        )
      else g.provenance
    ExactIdentifierGroup.create(
      id,
      g.namespace,
      key,
      g.subjectKind,
      g.memberCount,
      g.subjectCount,
      g.memberLimit,
      g.oversize,
      g.memberDigest,
      g.members,
      prov
    )
  }

  test("a DOI group key must be normalized, inline and oversize") {
    Vector(doiGroup, doiGroupOversize).foreach { g =>
      assert(rekeyed(g, doi).isRight)
      Vector("10.5555/CONTRACT.SHARED", nfd, upperAccent, "https://doi.org/" + doi).foreach { k =>
        assertResult(Vector("normalizedValue"), k)(rekeyed(g, k).errs.map(_.path))
      }
    }
  }

  // An openalex-work group: W9000000002 names W9000000001 in `ids.openalex`, so two works carry the
  // key W9000000001. Identifier agreement only, never one work.
  private val oaSource2 = ok(SourceRef.create(SourceType.OpenAlex, snapshot, "W9000000002"))
  private val oaWork2 = ok(StableIds.openAlexWorkId("W9000000002"))
  private val selfId = fromAssertion(
    oaAssertion(
      SourceSubjectKind.Work,
      oaWork.value,
      OpenAlexWork,
      "id",
      "https://openalex.org/W9000000001"
    )
  )
  private val pointing = ok(
    ExactIdentifierObservation.fromAssertion(
      ok(
        SourceIdentifierAssertion.derive(
          SourceSubjectKind.Work,
          oaWork2.value,
          OpenAlexWork,
          "ids.openalex",
          "https://openalex.org/W9000000001",
          upstreamProv(oaSource2, oaRun)
        )
      ),
      oaRun,
      exactProv(oaSource2)
    )
  )
  private val workGroup = ok(group(Vector(selfId, pointing), 4))

  test("an openalex-work group is keyed by the bare W token, and a fixture key is refused") {
    assertResult("W9000000001")(workGroup.normalizedValue)
    assertResult(2L)(workGroup.subjectCount)
    assert(rekeyed(workGroup, "W9000000001").isRight)
    Vector("fixture-openalex:W1", "https://openalex.org/W9000000001", "w9000000001").foreach { k =>
      assertResult(Vector("normalizedValue"), k)(rekeyed(workGroup, k).errs.map(_.path))
    }
    val over = ExactIdentifierGroup.oversize(
      OpenAlexWork,
      "fixture-openalex:W1",
      3L,
      2L,
      workGroup.memberDigest,
      2,
      producer,
      exactRun,
      exactPolicy
    )
    assertResult(Vector("normalizedValue"))(over.errs.map(_.path))
  }

  test("ORCID and OpenAlex author group keys must be bare") {
    val ok1 = ExactIdentifierGroup.oversize(
      Orcid,
      ada,
      3L,
      2L,
      doiGroup.memberDigest,
      2,
      producer,
      exactRun,
      exactPolicy
    )
    assert(ok1.isRight)
    val bad1 = ExactIdentifierGroup.oversize(
      Orcid,
      "https://orcid.org/" + ada,
      3L,
      2L,
      doiGroup.memberDigest,
      2,
      producer,
      exactRun,
      exactPolicy
    )
    assertResult(Vector("normalizedValue"))(bad1.errs.map(_.path))
    val bad2 = ExactIdentifierGroup.oversize(
      OpenAlexAuthor,
      "A9999999999",
      3L,
      2L,
      doiGroup.memberDigest,
      2,
      producer,
      exactRun,
      exactPolicy
    )
    assertResult(Vector("normalizedValue"))(bad2.errs.map(_.path))
  }

  // ---- conflicts ----------------------------------------------------------------------------------

  private def rekeyedConflict(
      c: ExactIdentifierConflict,
      scalar: Option[String],
      values: Vector[String]
  ) = {
    val id = ok(
      StableIds.exactIdentifierConflictId(
        c.kind,
        c.namespace,
        c.sourceType,
        c.snapshot,
        c.recordId,
        c.subjectId,
        scalar,
        c.observationCount,
        c.memberDigest
      )
    )
    val prov =
      if (c.oversize)
        ok(
          Provenance.create(
            producer,
            Vector(),
            Some(ExactIdentifierConflict.PointerPrefix + id.value),
            exactRun,
            Some(exactPolicy),
            None,
            None,
            None
          )
        )
      else c.provenance
    ExactIdentifierConflict.create(
      id,
      c.kind,
      c.namespace,
      c.subjectKind,
      c.sourceType,
      c.snapshot,
      c.recordId,
      c.subjectId,
      scalar,
      c.observationCount,
      c.subjectCount,
      c.recordCount,
      c.valueCount,
      c.memberLimit,
      c.oversize,
      c.memberDigest,
      c.observationIds,
      c.subjectIds,
      values,
      prov
    )
  }

  test("a key-scoped conflict's scalar and its list entry must be normalized") {
    assert(rekeyedConflict(keyOnRecords, Some(doi), Vector(doi)).isRight)
    Vector("10.5555/CONTRACT.SHARED", nfd, upperAccent).foreach { k =>
      assertResult(Vector("normalizedValue", "normalizedValues[0]"), k)(
        rekeyedConflict(keyOnRecords, Some(k), Vector(k)).errs.map(_.path)
      )
    }
    val subjectsKey = "https://orcid.org/" + ada
    assertResult(Vector("normalizedValue", "normalizedValues[0]"))(
      rekeyedConflict(keyOnSubjects, Some(subjectsKey), Vector(subjectsKey)).errs.map(_.path)
    )
  }

  test("every value of a MULTIPLE_VALUES_ON_SUBJECT conflict must be normalized") {
    val c = multipleValues
    assert(rekeyedConflict(c, None, c.normalizedValues).isRight)
    val bad = UnsignedUtf8.sorted(Vector(ada, "https://orcid.org/" + otherOrcid))
    val i = bad.indexOf("https://orcid.org/" + otherOrcid)
    assertResult(Vector("normalizedValues[" + i + "]"))(
      rekeyedConflict(c, None, bad).errs.map(_.path)
    )
  }

  test("an oversize conflict's scalar key must be normalized") {
    def over(key: String) =
      ExactIdentifierConflict.oversize(
        ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot,
        OpenAlexWork,
        SourceType.OpenAlex,
        snapshot,
        None,
        None,
        Some(key),
        3L,
        3L,
        3L,
        1L,
        keyOnRecords.memberDigest,
        2,
        producer,
        exactRun,
        exactPolicy
      )
    assert(over("W9000000001").isRight)
    assertResult(Vector("normalizedValue"))(over("fixture-openalex:W1").errs.map(_.path))
  }

  test("every golden key is already a fixed point, so no golden file changes") {
    Vector(doiGroup, doiGroupOversize).foreach { g =>
      assertResult(None)(ExactIdentifierRules.keyProblem(g.namespace, g.normalizedValue))
    }
    Vector(multipleValues, keyOnRecords, keyOnSubjects).foreach { c =>
      (c.normalizedValue.toVector ++ c.normalizedValues).foreach { v =>
        assertResult(None, v)(ExactIdentifierRules.keyProblem(c.namespace, v))
      }
    }
  }
}
