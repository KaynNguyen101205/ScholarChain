package scholarchain.adversarial.hadoop

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport.fileText
import IdentifierAdversarialSupport._
import SourceAdversarialSupport.{arr, author, authorship, institution, obj, s, work, workUrl}

// Identifier preservation, eligibility, fixture IDs, namespace separation, groups (H1, cross-source,
// member order, sourcePath) and all three conflict kinds, on one synthetic pair of upstream runs.
// Expectations are hand-derived from 08 section 1 and section 3, 10 N1 to N5, 11 H1 and 16 K1, and
// written out here. Every input is SYNTHETIC. Owner of any failure: hadoop-engineer.
//
// DBLP (snapshot adv-dblp-synthetic), 6 works, 10 mentions, 8 links:
//   D1: links doi.org/10.5555/ADV.Shared (DOI), dl.acm.org/doi/... (no wrapper, not a DOI),
//       url db/... (not a DOI); authors Ann (X1), Bob (X1 with a bad check character),
//       Cy (fixture-orcid:...), Di (none). Observations: 1 doi, 1 orcid. NOT_NORMALIZED_ORCID 2.
//   D2Multi: two DOIs b1 and b2 (J01 doi None). 2 doi observations; MULTIPLE_VALUES_ON_SUBJECT.
//   D3, D4: one DOI each, the same key adv.kr written two ways. KEY_ON_MULTIPLE_RECORDS.
//   D5: no link (MISSING_KEY); two mentions with the same iD X2. KEY_ON_MULTIPLE_SUBJECTS.
//   D6Fixture: a fixture.invalid link only (not a DOI; MISSING_KEY).
//   Totals: doi 5, orcid 3; DBLP_LINKS_NOT_DOI 3; MISSING_KEY 2; MENTIONS_WITHOUT_IDENTIFIER 7.
// OpenAlex (snapshot adv-openalex-synthetic), 3 works, 21 assertions:
//   W7300000001: id, ids.openalex, ids.doi, ids.mag, ids.extra (DOI text under ids-other), doi,
//       author.id A7300000011, author.orcid X1, observed_orcids[0] X1. 7 observations.
//   W7300000002: id, ids.openalex W7300000009 (MULTIPLE_VALUES on openalex-work), doi on
//       fixture.invalid, sentinel author A9999999999 with a bad iD, an institution with a ROR, and a
//       fixture author fixture-openalex:A1. 2 observations.
//   W7300000003: id, ids.openalex fixture-openalex:W7300000003, two mentions with A7300000022
//       (KEY_ON_MULTIPLE_SUBJECTS). 3 observations.
// J03: INPUT 27; observations doi 7, orcid 5, openalex-work 5, openalex-author 3 = 20.
// J04: keys 12, groups 5 (2 cross-source), single-subject keys 7, conflicts 5, DUPLICATE 3.
object IdentifierSyntheticAdversarialSpec {
  val X1 = orcid("000000037300001")
  val X2 = orcid("000000037300002")
  val Bad = badOrcid(X1)
  val FixtureOrcid = "fixture-orcid:0000-0002-1825-0097"
  val OrcidUrl = "https://orcid.org/"

  val dblpRecords = Seq(
    dblpRecord(
      "conf/adv/D1",
      Seq(
        "Ann One" -> Some(X1),
        "Bob Bad" -> Some(Bad),
        "Cy Fixture" -> Some(FixtureOrcid),
        "Di None" -> None
      ),
      Seq(
        "ee" -> "https://doi.org/10.5555/ADV.Shared",
        "ee" -> "https://dl.acm.org/doi/10.5555/adv.shared",
        "url" -> "db/conf/adv/d1.html"
      )
    ),
    dblpRecord(
      "conf/adv/D2Multi",
      Seq("Eve Multi" -> None),
      Seq("ee" -> "https://doi.org/10.5555/adv.b1", "ee" -> "https://doi.org/10.5555/adv.b2")
    ),
    dblpRecord(
      "conf/adv/D3",
      Seq("Fay Share" -> None),
      Seq("ee" -> "https://doi.org/10.5555/adv.kr")
    ),
    dblpRecord("conf/adv/D4", Seq("Gus Share" -> None), Seq("ee" -> "doi:10.5555/ADV.KR")),
    dblpRecord("conf/adv/D5", Seq("Hal Twin" -> Some(X2), "Ida Twin" -> Some(X2))),
    dblpRecord(
      "conf/adv/D6Fixture",
      Seq("Jo Fix" -> None),
      Seq("ee" -> "https://fixture.invalid/doi/10.5555/x")
    )
  )

  val oaLines = Seq(
    work(
      7300000001L,
      fields = Seq(
        "doi" -> s("https://doi.org/10.5555/adv.shared"),
        "ids" -> obj(
          "openalex" -> s(workUrl(7300000001L)),
          "doi" -> s("https://doi.org/10.5555/ADV.SHARED"),
          "mag" -> s("7300000001"),
          "extra" -> s("10.5555/adv.shared")
        ),
        "authorships" -> arr(
          authorship(
            name = "Ann OA",
            author = author(
              Some("https://openalex.org/A7300000011"),
              "Ann OA",
              Seq("orcid" -> s(OrcidUrl + X1), "observed_orcids" -> arr(s(X1)))
            )
          )
        )
      )
    ),
    work(
      7300000002L,
      fields = Seq(
        "ids" -> obj("openalex" -> s(workUrl(7300000009L))),
        "doi" -> s("https://fixture.invalid/x"),
        "authorships" -> arr(
          authorship(
            name = "Sen Tinel",
            author = author(
              Some("https://openalex.org/A9999999999"),
              "Sen Tinel",
              Seq("orcid" -> s(OrcidUrl + Bad))
            ),
            extra = Seq(
              "institutions" -> arr(
                institution(
                  "https://openalex.org/I7300000005",
                  "Adv Inst",
                  Some("https://ror.org/05adv")
                )
              )
            )
          ),
          authorship(
            name = "Fix Author",
            author = author(Some("fixture-openalex:A1"), "Fix Author")
          )
        )
      )
    ),
    work(
      7300000003L,
      fields = Seq(
        "ids" -> obj("openalex" -> s("fixture-openalex:W7300000003")),
        "authorships" -> arr(
          authorship(
            name = "Kim Same",
            author = author(Some("https://openalex.org/A7300000022"), "Kim Same")
          ),
          authorship(name = "Lee Same", author = author(Some("A7300000022"), "Lee Same"))
        )
      )
    )
  )

}

class IdentifierSyntheticAdversarialSpec extends AnyFunSuite {
  import IdentifierSyntheticAdversarialSpec._

  private lazy val dblp = requireSucceeded(dblpUpstream("j03-syn-dblp", dblpRecords))
  private lazy val source = requireSucceeded(sourceUpstream("j03-syn-source", oaLines))
  private lazy val run = runIdentifier("j03-syn", Vector(up(dblp), up(source)))
  private lazy val obs = observations(run)

  // 4C-TE-2: J03 accepts both OpenAlex labels. `source` runs under the production default,
  // openalex-slice-v2; `sourceV1` is the same lines under openalex-slice-v1. Each observation must
  // carry the label its own upstream run recorded.
  private lazy val sourceV1 = requireSucceeded(
    sourceUpstream(
      "j03-syn-source-v1",
      oaLines,
      openAlexPolicy = Some(SourceAdversarialSupport.OpenAlexV1)
    )
  )
  private lazy val runV1 = runIdentifier("j03-syn-v1", Vector(up(dblp), up(sourceV1)))

  private def recordedLabel(r: SourceAdversarialSupport.SRun): String =
    ujson.read(fileText(r.runDir.resolve("run-manifest.json")))("policyVersion").str

  private def dRef(rec: String) = SourceRef.create(SourceType.Dblp, DblpSnap, rec).toOption.get
  private def oRef(rec: String) =
    SourceRef.create(SourceType.OpenAlex, SourceSnap, rec).toOption.get
  private def dWork(rec: String) = "dblp:" + rec
  private def dMention(rec: String, i: Int, name: String) =
    StableIds.mentionId(WorkId.parse(dWork(rec)).toOption.get, i, name).toOption.get.value
  private def oMention(w: Long, i: Int, name: String) =
    StableIds.mentionId(WorkId.parse("openalex:W" + w).toOption.get, i, name).toOption.get.value

  private val ns: Map[String, IdentifierNamespace] =
    IdentifierNamespace.values.map(n => n.wire -> n).toMap

  /** (sourceType, recordId, path, namespace, normalizedValue, subjectId). */
  private lazy val expectedLocations: Set[(String, String, String, String, String, String)] = {
    val d1 = "conf/adv/D1"
    val d2 = "conf/adv/D2Multi"
    val d5 = "conf/adv/D5"
    Set(
      ("DBLP", d1, "sourceUrls[0]", "doi", "10.5555/adv.shared", dWork(d1)),
      ("DBLP", d1, "authors[0].sourceAuthorIds[0]", "orcid", X1, dMention(d1, 0, "Ann One")),
      ("DBLP", d2, "sourceUrls[0]", "doi", "10.5555/adv.b1", dWork(d2)),
      ("DBLP", d2, "sourceUrls[1]", "doi", "10.5555/adv.b2", dWork(d2)),
      ("DBLP", "conf/adv/D3", "sourceUrls[0]", "doi", "10.5555/adv.kr", dWork("conf/adv/D3")),
      ("DBLP", "conf/adv/D4", "sourceUrls[0]", "doi", "10.5555/adv.kr", dWork("conf/adv/D4")),
      ("DBLP", d5, "authors[0].sourceAuthorIds[0]", "orcid", X2, dMention(d5, 0, "Hal Twin")),
      ("DBLP", d5, "authors[1].sourceAuthorIds[0]", "orcid", X2, dMention(d5, 1, "Ida Twin")),
      ("OPENALEX", "W7300000001", "id", "openalex-work", "W7300000001", "openalex:W7300000001"),
      (
        "OPENALEX",
        "W7300000001",
        "ids.openalex",
        "openalex-work",
        "W7300000001",
        "openalex:W7300000001"
      ),
      ("OPENALEX", "W7300000001", "ids.doi", "doi", "10.5555/adv.shared", "openalex:W7300000001"),
      ("OPENALEX", "W7300000001", "doi", "doi", "10.5555/adv.shared", "openalex:W7300000001"),
      (
        "OPENALEX",
        "W7300000001",
        "authorships[0].author.id",
        "openalex-author",
        "A7300000011",
        oMention(7300000001L, 0, "Ann OA")
      ),
      (
        "OPENALEX",
        "W7300000001",
        "authorships[0].author.orcid",
        "orcid",
        X1,
        oMention(7300000001L, 0, "Ann OA")
      ),
      (
        "OPENALEX",
        "W7300000001",
        "authorships[0].author.observed_orcids[0]",
        "orcid",
        X1,
        oMention(7300000001L, 0, "Ann OA")
      ),
      ("OPENALEX", "W7300000002", "id", "openalex-work", "W7300000002", "openalex:W7300000002"),
      (
        "OPENALEX",
        "W7300000002",
        "ids.openalex",
        "openalex-work",
        "W7300000009",
        "openalex:W7300000002"
      ),
      ("OPENALEX", "W7300000003", "id", "openalex-work", "W7300000003", "openalex:W7300000003"),
      (
        "OPENALEX",
        "W7300000003",
        "authorships[0].author.id",
        "openalex-author",
        "A7300000022",
        oMention(7300000003L, 0, "Kim Same")
      ),
      (
        "OPENALEX",
        "W7300000003",
        "authorships[1].author.id",
        "openalex-author",
        "A7300000022",
        oMention(7300000003L, 1, "Lee Same")
      )
    )
  }

  test("the synthetic run succeeds, is published, and is SYNTHETIC") {
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult("COMMITTED")(run.result.identifierRunCompletion)
    assert(run.result.identifierPublished)
    assertResult(Some(IdentifierEvidenceClass.Synthetic))(run.result.evidenceClass)
    assert(openIdentifier(run).isRight, openIdentifier(run))
  }

  test("preservation: every eligible upstream value is observed exactly once per location") {
    val got = obs.map(o =>
      (
        o.source.sourceType.wire,
        o.source.recordId,
        o.sourcePath,
        o.namespace.wire,
        o.normalizedValue,
        o.subjectId
      )
    )
    assertResult(got.size, "one observation per location")(got.toSet.size)
    assertResult(expectedLocations)(got.toSet)
    assertResult(20)(obs.size)
    obs.foreach { o =>
      val expectedId = StableIds
        .exactIdentifierObservationId(o.source, o.originKind, o.sourcePath, o.namespace)
        .toOption
        .get
      assertResult(expectedId, o.sourcePath)(o.observationId)
      val snap = if (o.source.sourceType == SourceType.Dblp) DblpSnap else SourceSnap
      assertResult(snap)(o.source.snapshot)
      assertResult(Some(IdentifierJobNames.PolicyVersion))(o.provenance.policyVersion)
      assertResult(run.runId)(o.provenance.runId)
      if (o.source.sourceType == SourceType.Dblp) {
        assertResult(ExactObservationOrigin.WorkField)(o.originKind)
        assertResult("dblp-slice-v2")(o.originPolicyVersion)
        assertResult(dblp.runId)(o.originRunId)
        assertResult(None)(o.sourceAssertionId)
      } else {
        assertResult(ExactObservationOrigin.SourceAssertion)(o.originKind)
        // Re-targeted at 4C-TE-2: the label the OpenAlex run recorded, v2 by default.
        assertResult(recordedLabel(source))(o.originPolicyVersion)
        assertResult(source.runId)(o.originRunId)
        assertResult(
          StableIds.sourceIdentifierAssertionId(o.source, o.sourcePath, o.namespace).toOption
        )(o.sourceAssertionId)
      }
    }
  }

  test("both OpenAlex labels are accepted; each observation carries its own run's label") {
    assertResult(SourceAdversarialSupport.OpenAlexV2)(recordedLabel(source))
    assertResult(SourceAdversarialSupport.OpenAlexV1)(recordedLabel(sourceV1))
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult(RunOutcome.Succeeded, runV1.describe)(runV1.outcome)
    assert(openIdentifier(runV1).isRight, openIdentifier(runV1))
    def openAlexObs(r: IRun) = observations(r).filter(_.source.sourceType == SourceType.OpenAlex)
    def located(r: IRun) = openAlexObs(r)
      .map(o => (o.observationId.value, o.sourcePath, o.namespace.wire, o.normalizedValue))
      .toSet
    assertResult(Set(SourceAdversarialSupport.OpenAlexV2))(
      openAlexObs(run).map(_.originPolicyVersion).toSet
    )
    assertResult(Set(SourceAdversarialSupport.OpenAlexV1))(
      openAlexObs(runV1).map(_.originPolicyVersion).toSet
    )
    assertResult(Set(sourceV1.runId))(openAlexObs(runV1).map(_.originRunId).toSet)
    // The label changes provenance only: the same lines give the same observed locations.
    assert(located(run).nonEmpty)
    assertResult(located(run))(located(runV1))
  }

  test("preservation: every ineligible value is counted, in its own namespace counter") {
    val expected = Map(
      "INPUT" -> 27L,
      "ACCEPTED" -> 27L,
      "REJECTED" -> 0L,
      "INPUT_DBLP_WORKS" -> 6L,
      "INPUT_SOURCE_ASSERTIONS" -> 21L,
      "DBLP_MENTIONS_SEEN" -> 10L,
      "MENTIONS_WITHOUT_IDENTIFIER" -> 7L,
      "MISSING_KEY" -> 2L,
      "DBLP_LINKS_INSPECTED" -> 8L,
      "DBLP_LINKS_NOT_DOI" -> 3L,
      "OBSERVATIONS_DOI" -> 7L,
      "OBSERVATIONS_ORCID" -> 5L,
      "OBSERVATIONS_OPENALEX_WORK" -> 5L,
      "OBSERVATIONS_OPENALEX_AUTHOR" -> 3L,
      "PUBLISHED_OBSERVATIONS" -> 20L,
      "IDENTICAL_REPEAT" -> 0L,
      "NOT_NORMALIZED_DOI" -> 1L,
      "NOT_NORMALIZED_ORCID" -> 3L,
      "NOT_NORMALIZED_OPENALEX_WORK" -> 1L,
      "NOT_NORMALIZED_OPENALEX_AUTHOR" -> 2L,
      "NOT_NORMALIZED_MAG" -> 1L,
      "NOT_NORMALIZED_OPENALEX_IDS_OTHER" -> 1L,
      "NOT_NORMALIZED_ROR" -> 1L,
      "NOT_INDEXED_OPENALEX_INSTITUTION" -> 1L,
      "NOT_INDEXED_OPENALEX_TOPIC" -> 0L
    )
    val wrong = expected.collect {
      case (k, v) if run.index(k) != v => s"$k expected $v got ${run.index(k)}"
    }
    assert(wrong.isEmpty, wrong.mkString("; "))
    assertResult(0)(physical(run, Index, "rejects").size)
  }

  test("fixture IDs never normalize, at every origin, and reach no output") {
    val all = obs.map(o => o.rawValue + " " + o.normalizedValue)
    Vector("fixture-orcid", "fixture-openalex", "fixture.invalid", "A9999999999", Bad).foreach {
      f =>
        assert(!all.exists(_.contains(f)), f)
    }
    (groups(run).map(ExactIdentifierGroup.write) ++ conflicts(run).map(
      ExactIdentifierConflict.write
    ))
      .foreach(t => assert(!t.contains("fixture"), t))
  }

  test("namespace separation: DOI text under ids-other and mag never joins the doi key") {
    val shared = groups(run).find(g =>
      g.namespace == IdentifierNamespace.Doi && g.normalizedValue == "10.5555/adv.shared"
    )
    assert(shared.isDefined)
    assertResult(3L)(shared.get.memberCount)
    assert(shared.get.members.forall(_.sourcePath != "ids.extra"))
    assert(!obs.exists(_.namespace == IdentifierNamespace.OpenAlexIdsOther))
    assert(!obs.exists(_.namespace == IdentifierNamespace.Mag))
    // Keys are (namespace, value): the same value in two namespaces would be two groups.
    val keys = obs.map(o => (o.namespace, o.normalizedValue)).distinct
    assertResult(12)(keys.size)
    assertResult(12L)(run.join("VALUE_KEYS"))
  }

  test("groups: exactly the five keys with two or more distinct subjects, members in order") {
    val gs = groups(run)
    val got =
      gs.map(g => (g.namespace.wire, g.normalizedValue, g.memberCount, g.subjectCount)).toSet
    assertResult(
      Set(
        ("doi", "10.5555/adv.shared", 3L, 2L),
        ("doi", "10.5555/adv.kr", 2L, 2L),
        ("orcid", X1, 3L, 2L),
        ("orcid", X2, 2L, 2L),
        ("openalex-author", "A7300000022", 2L, 2L)
      )
    )(got)
    gs.foreach { g =>
      assert(!g.oversize, g.groupId)
      assertResult(testBounds.maxGroupObservations)(g.memberLimit)
      val ids = g.members.map(_.observationId.value)
      assertResult(UnsignedUtf8.sorted(ids))(ids)
      // Members are exactly the J03 observations of the key, with their sourcePaths.
      val key =
        obs.filter(o => o.namespace == g.namespace && o.normalizedValue == g.normalizedValue)
      assertResult(key.map(o => (o.observationId, o.source, o.subjectId, o.sourcePath)).toSet)(
        g.members.map(m => (m.observationId, m.source, m.subjectId, m.sourcePath)).toSet
      )
      val digest = ExactMemberDigest.group(key.map(_.observationId)).toOption.get
      assertResult(digest)(g.memberDigest)
      assertResult(
        StableIds
          .exactIdentifierGroupId(g.namespace, g.normalizedValue, g.memberCount, digest)
          .toOption
          .get
      )(g.groupId)
      assertResult(None)(g.provenance.sourcesPointer)
      assertResult(Some(IdentifierJobNames.PolicyVersion))(g.provenance.policyVersion)
    }
    val shared = gs.find(_.normalizedValue == "10.5555/adv.shared").get
    assertResult(Set("sourceUrls[0]", "doi", "ids.doi"))(shared.members.map(_.sourcePath).toSet)
    assertResult(Vector(dRef("conf/adv/D1"), oRef("W7300000001")))(shared.provenance.sources)
    val x1 = gs.find(_.normalizedValue == X1).get
    assertResult(
      Set(
        "authors[0].sourceAuthorIds[0]",
        "authorships[0].author.orcid",
        "authorships[0].author.observed_orcids[0]"
      )
    )(x1.members.map(_.sourcePath).toSet)
    assertResult(5L)(run.join("GROUPS"))
    assertResult(2L)(run.join("GROUPS_CROSS_SOURCE"))
    assertResult(7L)(run.join("SINGLE_SUBJECT_KEYS"))
    assertResult(0L)(run.join("EMITTED_PAIR"))
  }

  test("H1: several observations of one subject give no group, and stay published in J03") {
    val gs = groups(run)
    // W7300000001 carries its openalex-work key twice (id and ids.openalex): one subject.
    assert(!gs.exists(_.normalizedValue == "W7300000001"))
    assertResult(2)(obs.count(_.normalizedValue == "W7300000001"))
    // D2Multi's two DOIs are one subject each.
    assert(
      !gs.exists(g =>
        g.normalizedValue == "10.5555/adv.b1" || g.normalizedValue == "10.5555/adv.b2"
      )
    )
    gs.foreach(g => assert(g.members.map(_.subjectId).distinct.size >= 2))
  }

  test("conflicts: all three kinds, with the scope scalars and counts of 10 N2") {
    val cs = conflicts(run)
    val got = cs
      .map(c =>
        (
          c.kind,
          c.namespace.wire,
          c.sourceType.wire,
          c.recordId,
          c.subjectId,
          c.normalizedValue,
          (c.observationCount, c.subjectCount, c.recordCount, c.valueCount)
        )
      )
      .toSet
    val MV = ExactConflictKind.MultipleValuesOnSubject
    val KR = ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot
    val KS = ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord
    assertResult(
      Set(
        (
          MV,
          "doi",
          "DBLP",
          Some("conf/adv/D2Multi"),
          Some("dblp:conf/adv/D2Multi"),
          None,
          (2L, 1L, 1L, 2L)
        ),
        (
          MV,
          "openalex-work",
          "OPENALEX",
          Some("W7300000002"),
          Some("openalex:W7300000002"),
          None,
          (2L, 1L, 1L, 2L)
        ),
        (KR, "doi", "DBLP", None, None, Some("10.5555/adv.kr"), (2L, 2L, 2L, 1L)),
        (KS, "orcid", "DBLP", Some("conf/adv/D5"), None, Some(X2), (2L, 2L, 1L, 1L)),
        (
          KS,
          "openalex-author",
          "OPENALEX",
          Some("W7300000003"),
          None,
          Some("A7300000022"),
          (2L, 2L, 1L, 1L)
        )
      )
    )(got)
    val mv = cs.find(c => c.kind == MV && c.namespace == IdentifierNamespace.Doi).get
    assertResult(Vector("10.5555/adv.b1", "10.5555/adv.b2"))(mv.normalizedValues)
    val kr = cs.find(_.kind == KR).get
    assertResult(Vector("dblp:conf/adv/D3", "dblp:conf/adv/D4"))(kr.subjectIds)
    assertResult(Vector(dRef("conf/adv/D3"), dRef("conf/adv/D4")))(kr.provenance.sources)
    cs.foreach { c =>
      assertResult(c.snapshot)(if (c.sourceType == SourceType.Dblp) DblpSnap else SourceSnap)
      val ids = c.observationIds.map(_.value)
      assertResult(UnsignedUtf8.sorted(ids))(ids)
      assertResult(ExactMemberDigest.conflict(c.observationIds).toOption.get)(c.memberDigest)
      assert(!c.oversize)
    }
    // Cross-source agreement is never a conflict: adv.shared is on one record per source.
    assert(!cs.exists(_.normalizedValue.contains("10.5555/adv.shared")))
    assertResult(5L)(run.join("CONFLICT"))
    assertResult(2L)(run.join("CONFLICTS_MULTIPLE_VALUES_ON_SUBJECT"))
    assertResult(1L)(run.join("CONFLICTS_KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT"))
    assertResult(2L)(run.join("CONFLICTS_KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD"))
    assertResult(3L)(run.join("DUPLICATE"))
  }

  test("a conflict never removes a group: adv.kr and X2 are both a group and a conflict") {
    val gs = groups(run).map(_.normalizedValue).toSet
    assert(gs("10.5555/adv.kr") && gs(X2) && gs("A7300000022"))
  }

  test("every output line decodes as its C5 record and names no identity or match") {
    physical(run, Join, "groups").foreach(l => assert(ExactIdentifierGroup.read(l).isRight, l))
    physical(run, Join, "conflicts").foreach(l =>
      assert(ExactIdentifierConflict.read(l).isRight, l)
    )
    physical(run, Index, "observations").foreach(l =>
      assert(ExactIdentifierObservation.read(l).isRight, l)
    )
    val texts = (physical(run, Join, "groups") ++ physical(run, Join, "conflicts") ++
      physical(run, Index, "observations")).mkString("\n").toLowerCase
    Vector("researcher", "match", "identity", "canonical", "confidence", "resolved").foreach { w =>
      assert(!texts.contains("\"" + w), w)
    }
  }

  // 10 N4: lexicalDoi Right and shaped, but normalize(doi) None (here the lower-cased form passes 512
  // UTF-16 units, because U+0130 lower-cases to two units), counts NOT_NORMALIZED_DOI, not
  // DBLP_LINKS_NOT_DOI. Its own synthetic DBLP upstream: one work, one such link, one plain link.
  test("10 N4: a shaped DBLP DOI that does not normalize counts NOT_NORMALIZED_DOI") {
    val dotted = "https://doi.org/10.5555/" + ("" + 0x0130.toChar) * 300
    assert(dotted.length <= 512)
    val d = requireSucceeded(
      dblpUpstream(
        "j03-syn-n4",
        Seq(
          dblpRecord(
            "conf/adv/N4",
            Seq("Nia Four" -> None),
            Seq("ee" -> dotted, "url" -> "db/conf/adv/n4.html")
          )
        )
      )
    )
    val r = runIdentifier("j03-syn-n4-id", Vector(up(d)))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(1L)(r.index("NOT_NORMALIZED_DOI"))
    assertResult(1L)(r.index("DBLP_LINKS_NOT_DOI"))
    assertResult(2L)(r.index("DBLP_LINKS_INSPECTED"))
    assertResult(1L)(r.index("MISSING_KEY"))
    assertResult(0L)(r.index("PUBLISHED_OBSERVATIONS"))
  }
}
