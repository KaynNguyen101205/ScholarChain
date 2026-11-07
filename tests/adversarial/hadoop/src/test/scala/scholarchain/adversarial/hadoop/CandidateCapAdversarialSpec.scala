package scholarchain.adversarial.hadoop

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import CandidateAdversarialFixtures._
import CandidateAdversarialSupport._

// P2 of next-slice-4e/19, verbatim meaning: the cap counts each mention's distinct cross-source
// partners after deduplication across blocks and before any withholding; works have no cap; a
// mention above blockingMaxCandidatesPerMention gets one candidate-overflow-v1 record; EVERY
// candidate with that mention on either side, and that candidate's links, is withheld from the
// published candidates and links; withheld pairs remain only in internal staged outputs that no
// consumer gate exposes; no ranking and no top-k; the run succeeds; withheld pairs, overflow
// subjects and partners left without a candidate are counted. The cap reduces published coverage
// and is NOT a resource bound. Withheld candidates are NOT negative match decisions. P2 does not
// alter J08 coauthor pairs. Also 14 A-1/A-14 (withheld pointer-form links), the 16 carry
// (WITHHELD_PAIR once per candidate) and JOBS.md's RECORDS_WITHOUT_CANDIDATE reasons and kinds.
//
// Every number below is derived by hand in CandidateAdversarialFixtures from BK s8 and 19 P2.
// SYNTHETIC. Owner of any failure: hadoop-engineer.
class CandidateCapAdversarialSpec extends AnyFunSuite {

  private def leeBlock(r: CRun): ujson.Value =
    publishedBlocks(r).find(_("keyText").str == "R1|lee|a").get

  private def members(b: ujson.Value, st: String): Set[String] =
    b("members").arr.filter(_("source")("sourceType").str == st).map(_("subjectId").str).toSet

  private def touches(c: ujson.Value, ids: Set[String]): Boolean =
    ids(c("leftId").str) || ids(c("rightId").str)

  private def withoutCandidate(r: CRun): Map[String, Long] =
    CandidateCounters.WithoutCandidate
      .map(n => n.name -> r.cand(CapJob, n.name))
      .toMap

  test("R1|lee|a holds the two DBLP and three OpenAlex Lee mentions (fixture check)") {
    val b = leeBlock(p2Cap3)
    assertResult(2)(members(b, "DBLP").size)
    assertResult(3)(members(b, "OPENALEX").size)
    assertResult("EXPANDED")(b("disposition").str)
  }

  test("a cap of 3: the DBLP Lees are exactly at the cap, nothing overflows, all 8 published") {
    val r = requireSucceeded(p2Cap3)
    assertResult(Vector.empty)(publishedOverflow(r))
    assertResult(8)(publishedCandidates(r).size)
    assertResult(8)(stagedCandidates(r).size)
    assertResult(0L)(r.cand(CapJob, "WITHHELD_PAIR"))
    assertResult(0L)(r.cand(CapJob, "CANDIDATE_OVERFLOW"))
  }

  test(
    "a cap of 2: the DBLP Lees (3 partners) overflow; the OpenAlex Lees (2, at the cap) do not"
  ) {
    val r = requireSucceeded(p2Cap2)
    val b = leeBlock(r)
    val dLee = members(b, "DBLP")
    val oLee = members(b, "OPENALEX")
    val over = publishedOverflow(r)
    assertResult(dLee)(over.map(_("subjectId").str).toSet)
    over.foreach { o =>
      assertResult("MENTION")(o("subjectKind").str)
      assertResult(3L)(o("distinctCandidates").num.toLong)
      assertResult(3L)(o("withheldPairs").num.toLong)
      assertResult(2L)(o("cap").num.toLong)
      assertResult("DBLP")(o("source")("sourceType").str)
    }
    assert(oLee.intersect(over.map(_("subjectId").str).toSet).isEmpty)
    // Every candidate touching an overflowing mention is withheld; the six Lee pairs all do.
    val pub = publishedCandidates(r)
    assert(pub.forall(c => !touches(c, dLee)), pub)
    assertResult(2)(pub.size)
    assertResult(Set("MENTION", "WORK"))(pub.map(_("subjectKind").str).toSet)
    assertResult(6)(stagedCandidates(r).count(c => touches(c, dLee)))
    assertResult(6L)(r.cand(CapJob, "WITHHELD_PAIR"))
    assertResult(2L)(r.cand(CapJob, "KEPT"))
    assertResult(2L)(r.cand(CapJob, "CANDIDATE_OVERFLOW"))
    // The run succeeds: the cap is not a resource bound.
    assertResult(RunOutcome.Succeeded)(r.outcome)
    assert(r.result.candidatePublished)
  }

  test("a cap of 2: partners left without a candidate are counted by reason and kind") {
    val r = p2Cap2
    // 16 subjects. With a kept candidate: dChu, oChu, d1, W7100000001 (4). OVER_CAP: the two DBLP
    // Lees. ALL_PARTNERS_WITHHELD: the three OpenAlex Lees. NO_CROSS_SOURCE_PARTNER: Day, Quill,
    // Fox (mentions) and d2, d3, W7100000002, W7100000003 (works).
    val want = Map(
      "RECORDS_WITHOUT_CANDIDATE_OVER_CAP_MENTION" -> 2L,
      "RECORDS_WITHOUT_CANDIDATE_OVER_CAP_WORK" -> 0L,
      "RECORDS_WITHOUT_CANDIDATE_ALL_PARTNERS_WITHHELD_MENTION" -> 3L,
      "RECORDS_WITHOUT_CANDIDATE_ALL_PARTNERS_WITHHELD_WORK" -> 0L,
      "RECORDS_WITHOUT_CANDIDATE_NO_CROSS_SOURCE_PARTNER_MENTION" -> 3L,
      "RECORDS_WITHOUT_CANDIDATE_NO_CROSS_SOURCE_PARTNER_WORK" -> 4L
    )
    assertResult(want)(withoutCandidate(r))
    assertResult(4L)(r.cand(CapJob, "SUBJECTS_WITH_CANDIDATE"))
    assertResult(16L)(r.cand(CapJob, "SUBJECTS_IN"))
    assertResult(3L)(r.cand(CapJob, "PARTNERS_WITH_WITHHELD"))
    val report = jsonFile(outcomePath(r))("coverageReport")
    assertResult(6L)(report("withheldPairs").num.toLong)
    assertResult(2L)(report("overflowSubjects").num.toLong)
    assertResult(3L)(report("partnersWithWithheldCandidates").num.toLong)
    assertResult(4L)(report("subjectsWithCandidate").num.toLong)
  }

  test("a cap of 1: both sides over the cap; each withheld candidate is counted once") {
    val r = requireSucceeded(p2Cap1)
    val b = leeBlock(r)
    val lees = members(b, "DBLP") ++ members(b, "OPENALEX")
    val over = publishedOverflow(r).map(o => o("subjectId").str -> o).toMap
    assertResult(lees)(over.keySet)
    // Per record: its own distinct partners (3 for a DBLP Lee, 2 for an OpenAlex Lee).
    lees.foreach { id =>
      val o = over(id)
      val n = if (members(b, "DBLP")(id)) 3L else 2L
      assertResult(n, id)(o("distinctCandidates").num.toLong)
      assertResult(n, id)(o("withheldPairs").num.toLong)
    }
    // Run level: the 6 Lee candidates, every one with BOTH sides over the cap, counted once each,
    // not 12 (the sum of the records' withheldPairs).
    assertResult(12L)(over.values.map(_("withheldPairs").num.toLong).sum)
    assertResult(6L)(r.cand(CapJob, "WITHHELD_PAIR"))
    assertResult(6L)(jsonFile(outcomePath(r))("coverageReport")("withheldPairs").num.toLong)
    assertResult(5L)(r.cand(CapJob, "RECORDS_WITHOUT_CANDIDATE_OVER_CAP_MENTION"))
    assertResult(0L)(r.cand(CapJob, "RECORDS_WITHOUT_CANDIDATE_ALL_PARTNERS_WITHHELD_MENTION"))
    assertResult(0L)(r.cand(CapJob, "PARTNERS_WITH_WITHHELD"))
    // The Chu pair (one partner each, exactly at a cap of 1) and the work pair stay published.
    assertResult(2)(publishedCandidates(r).size)
  }

  test("works have no cap: the work pair with 4 blocks is published at every cap") {
    Vector(p2Cap1, p2Cap2, p2Cap3).foreach { r =>
      val works = publishedCandidates(r).filter(_("subjectKind").str == "WORK")
      assertResult(1, r.describe)(works.size)
      assertResult(4L)(works.head("blockCount").num.toLong)
      assert(publishedOverflow(r).forall(_("subjectKind").str == "MENTION"))
    }
  }

  test("A-14: a withheld pointer-form candidate's links are not published; staged ones remain") {
    val r = p2Cap2
    val staged = stagedCandidates(r)
    val pointer = staged.filter(_("blockIds").arr.isEmpty)
    val kept = publishedCandidates(r).map(_("candidateId").str).toSet
    val withheldPointer = pointer.filterNot(c => kept(c("candidateId").str))
    assertResult(1, "(dL1, oL1): R1 and RW, withheld")(withheldPointer.size)
    val wid = withheldPointer.head("candidateId").str
    val links = publishedLinks(r)
    assert(links.forall(l => kept(l("candidateId").str)), "every published link names a kept one")
    assert(!links.exists(_("candidateId").str == wid))
    val stagedLinks =
      json(physical(r, JoinJob, CandidateJoinOutputs.LinksStaged.directory)).map(_("link"))
    assertResult(2)(stagedLinks.count(_("candidateId").str == wid))
    assertResult(2L)(r.cand(CapJob, "WITHHELD_LINK"))
    assertResult(6L)(r.cand(CapJob, "PUBLISHED_LINKS"))
    assertResult(6)(links.size)
    assertResult(8)(stagedLinks.size)
  }

  test("withheld candidates exist only in the internal staged output; no gate path exposes it") {
    val r = p2Cap2
    val gate = openCandidate(r).toOption.get
    assertResult(Vector.empty)(gate.paths(JoinJob, CandidateJoinOutputs.CandidatesStaged))
    assertResult(Vector.empty)(gate.paths(JoinJob, CandidateJoinOutputs.LinksStaged))
    assertResult(Vector.empty)(gate.paths(JoinJob, CandidateJoinOutputs.Fanout))
    assertResult(Vector.empty)(gate.paths(CapJob, CandidateJoinOutputs.Stats))
    val kept = publishedCandidates(r).map(_("candidateId").str).toSet
    val withheld = stagedCandidates(r).map(_("candidateId").str).toSet -- kept
    assertResult(6)(withheld.size)
    // Byte for byte as staged: every published line is a staged line.
    val stagedLines = physical(r, JoinJob, CandidateJoinOutputs.CandidatesStaged.directory).toSet
    assert(kept.nonEmpty)
    assert(
      CandidateAdversarialSupport
        .published(r, CapJob, CandidateJoinOutputs.Candidates)
        .forall(stagedLines)
    )
  }

  test("more than maxOverflowSubjects is BOUND_EXCEEDED before J06b; exactly at it succeeds") {
    // A cap of 1 gives 5 overflow subjects.
    val over = runCommitted(
      "cand-cap-maxover-4",
      p2.runs,
      committedConfig("p2-cap1.conf"),
      p2Bounds.copy(maxOverflowSubjects = 4)
    )
    assertResult(RunOutcome.BoundExceeded, over.describe)(over.outcome)
    assertResult(Some("MAX_OVERFLOW_SUBJECTS"))(over.result.boundKind)
    assert(!over.result.candidatePublished)
    assert(!java.nio.file.Files.exists(committed(over)))
    assert(!over.result.jobs.exists(_.job == CapJob), over.result.jobs.map(_.job))
    assert(openCandidate(over).isLeft)
    val at = runCommitted(
      "cand-cap-maxover-5",
      p2.runs,
      committedConfig("p2-cap1.conf"),
      p2Bounds.copy(maxOverflowSubjects = 5)
    )
    assertResult(RunOutcome.Succeeded, at.describe)(at.outcome)
    assertResult(5)(publishedOverflow(at).size)
  }

  test("P1: every published candidate pairs one DBLP and one OpenAlex subject of one kind") {
    Vector(p2Cap1, p2Cap2, p2Cap3).foreach { r =>
      (stagedCandidates(r) ++ publishedCandidates(r)).foreach { c =>
        assertResult(Set("DBLP", "OPENALEX"))(
          Set(c("left")("sourceType").str, c("right")("sourceType").str)
        )
        val (l, rr) = (c("leftId").str.getBytes("UTF-8"), c("rightId").str.getBytes("UTF-8"))
        assert(java.util.Arrays.compareUnsigned(l, rr) < 0, "PairOrder: leftId < rightId")
      }
      // Within-source pairs of the R1|lee|a block (1 DBLP pair, 3 OpenAlex pairs) are counted only.
      assertResult(4L)(r.cand(JoinJob, "WITHIN_SOURCE_PAIRS_NOT_EMITTED"))
    }
  }

  test("P2 does not alter J08: the DBLP upstream, its coauthor pairs included, is byte-identical") {
    val up = upstreams("cand-cap-j08", p2Dblp, p2OpenAlex)
    // The run's own post-completion cleanup must be over before the first snapshot (4J-0 G-3).
    VanishTolerance.awaitScratchSettled(up.dblp.runDir)
    val before = DblpAdversarialSupport.treeDigest(up.dblp.runDir)
    val pairsBefore = DblpAdversarialSupport.publishedPairLines(up.dblp)
    assert(pairsBefore.nonEmpty, "the DBLP upstream has J08 coauthor pairs")
    val r = runCommitted("cand-cap-j08-run", up.runs, committedConfig("p2-cap1.conf"), p2Bounds)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(5)(publishedOverflow(r).size)
    assertResult(before)(DblpAdversarialSupport.treeDigest(up.dblp.runDir))
    assertResult(pairsBefore)(DblpAdversarialSupport.publishedPairLines(up.dblp))
  }
}
