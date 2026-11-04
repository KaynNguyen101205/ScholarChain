package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.blocking.BlockingFamily
import scholarchain.domain.{BlockDisposition, NoBlockOutcome}

import CandidateTestSupport.*

// Every limit with its explicit outcome (12 §5.3, 14 A-6, A-12, A-18), never a silent
// truncation: oversize keys are re-keyed level by level (BK §12) or end OVERSIZE_UNEXPANDED;
// maxKeysPerSubject and maxKeyBytes REDUCE COVERAGE as coverage outcomes and the run succeeds;
// every resource bound is BOUND_EXCEEDED, typed, with nothing published. SYNTHETIC fixture.
class CandidateBoundsSpec extends AnyFunSuite {

  private val open = Blocking(1000, 1000, 100)

  private def exceeded(r: CandidateRunResult, kind: CandidateBoundKind): Unit = {
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assertResult(Some(kind.wire), r.detail)(r.boundKind)
    assert(!r.candidatePublished)
    assert(openCandidate(r).isLeft)
  }

  test("the oversize ladder: R1|smith|a is re-keyed at L1 and L2, and an R1C pair forms") {
    val r = succeeded(runCandidate("bnd-ladder", main, Blocking(2, 1000, 100)))
    val l0 = blocks(r, 0)
    val smith = l0.find(_.keyText == "R1|smith|a").get
    assertResult(BlockDisposition.OversizeRekeyed)(smith.disposition)
    assert(smith.members.isEmpty && smith.memberCount == 4L)
    assertResult(Some("coverage-by-block:" + smith.blockId.value))(smith.provenance.sourcesPointer)
    assertResult(4)(coverage(r, 0).count(_.blockId.contains(smith.blockId)))
    val l1 = blocks(r, 1)
    val alice = l1.find(_.keyText == "R1F|smith|alice").get
    assertResult(BlockDisposition.OversizeRekeyed)(alice.disposition)
    assertResult(Some(smith.blockId))(alice.rootBlockId)
    val l2 = blocks(r, 2)
    val white = l2.find(_.keyText == "R1C|smith|alice|white").get
    assertResult(BlockDisposition.Expanded)(white.disposition)
    assert(candidates(r).exists(_.blockIds.contains(white.blockId)), "the L2 block forms a pair")
    assertResult(Vector(4L, 3L, 2L))(r.largestBlockPerLevel)
  }

  test("a key at the last level that stays oversize ends OVERSIZE_UNEXPANDED and forms no pair") {
    val r = succeeded(runCandidate("bnd-unexpanded", main, Blocking(1, 1000, 100)))
    val terminal =
      (0 to 2).flatMap(blocks(r, _)).filter(_.disposition == BlockDisposition.OversizeUnexpanded)
    assert(terminal.nonEmpty)
    val ids = terminal.map(_.blockId).toSet
    assert(candidates(r).forall(_.blockIds.forall(id => !ids(id))))
  }

  test("KEY_TOO_LONG reduces coverage and the run succeeds (maxKeyBytes is recorded)") {
    val r = succeeded(runCandidate("bnd-keybytes", main, open, testBounds.copy(maxKeyBytes = 16)))
    val long = coverage(r, 0).filter(_.outcome == NoBlockOutcome.KeyTooLong)
    assert(long.exists(_.family == BlockingFamily.W1), "every W1 title key is longer than 16 bytes")
    assertResult(Some(16))(r.recorded.map(_.maxKeyBytes))
    assert(candidates(r).nonEmpty, "R1 and W3 keys still fit, so candidates remain")
  }

  test("TOO_MANY_KEYS reduces coverage for a multi-key family and the run succeeds") {
    val up = upstreams(
      "bnd-manykeys",
      dblp = dblpWorks.updated(
        0,
        dblpWork(
          "conf/x/1",
          "Graph Databases in Practice.",
          2019,
          Vector("Alice Smith" -> Some(o1), "Bob Jones" -> None),
          Vector("10.5555/x1", "10.5555/x9")
        )
      )
    )
    val r =
      succeeded(runCandidate("bnd-manykeys-run", up, open, testBounds.copy(maxKeysPerSubject = 1)))
    val many = coverage(r, 0).filter(_.outcome == NoBlockOutcome.TooManyKeys)
    assert(many.exists(c => c.family == BlockingFamily.WX && c.keyCount.contains(2L)), many)
    assertResult(Some(1))(r.recorded.map(_.maxKeysPerSubject))
  }

  test("MAX_BLOCK_BYTES is BOUND_EXCEEDED before blockingMaxBlockSize, never an oversize switch") {
    exceeded(
      runCandidate("bnd-blockbytes", main, open, testBounds.copy(maxBlockBytes = 100L)),
      CandidateBoundKind.BlockBytes
    )
  }

  test("MAX_SUMMARY_BYTES: a side above the limit is BOUND_EXCEEDED") {
    exceeded(
      runCandidate("bnd-summary", main, open, testBounds.copy(maxSummaryBytes = 100L)),
      CandidateBoundKind.SummaryBytes
    )
  }

  test("MAX_GROUP_BYTES: one source record above the limit is BOUND_EXCEEDED") {
    exceeded(
      runCandidate("bnd-group", main, open, testBounds.copy(maxGroupBytes = 100L)),
      CandidateBoundKind.GroupBytes
    )
  }

  test("MAX_PAIRS_TOTAL is BOUND_EXCEEDED before J06a is submitted") {
    val r = runCandidate("bnd-pairs", main, open, testBounds.copy(maxPairsTotal = 3L))
    exceeded(r, CandidateBoundKind.PairsTotal)
    assert(!r.jobs.exists(_.job == CandidateJobNames.Join), "J06a is not submitted")
  }

  test("WORK_DIR_PROJECTION is BOUND_EXCEEDED before J06a is submitted") {
    val r = runCandidate(
      "bnd-projection",
      main,
      open,
      testBounds.copy(maxCandidateLineBytes = 1L << 40, maxPairsTotal = 1000L)
    )
    exceeded(r, CandidateBoundKind.Projection)
    assert(!r.jobs.exists(_.job == CandidateJobNames.Join))
  }

  test("MAX_PAIRS_PER_TASK is BOUND_EXCEEDED in the J06a mapper") {
    exceeded(
      runCandidate("bnd-pertask", main, open, testBounds.copy(maxPairsPerTask = 1L)),
      CandidateBoundKind.PairsPerTask
    )
  }

  test("CANDIDATE_LINE_TOO_LARGE is BOUND_EXCEEDED, never a shortened line (A-6)") {
    exceeded(
      runCandidate("bnd-line", main, open, testBounds.copy(maxCandidateLineBytes = 2400L)),
      CandidateBoundKind.CandidateLineTooLarge
    )
  }

  test("LINK_LINE_TOO_LARGE is BOUND_EXCEEDED (A-12), and links fit 1,024 B otherwise (A-18)") {
    val ok =
      succeeded(runCandidate("bnd-link-ok", main, open, testBounds.copy(maxInlineBlockIds = 1)))
    assert(
      ok.maxStagedLinkLineBytes > 0L && ok.maxStagedLinkLineBytes <= 1024L,
      ok.maxStagedLinkLineBytes
    )
    exceeded(
      runCandidate(
        "bnd-link",
        main,
        open,
        testBounds.copy(maxInlineBlockIds = 1, maxLinkLineBytes = 64L)
      ),
      CandidateBoundKind.LinkLineTooLarge
    )
  }

  test("MAX_OVERSIZE_KEYS and MAX_SIDE_INPUT_BYTES are BOUND_EXCEEDED before the next level") {
    exceeded(
      runCandidate(
        "bnd-oversize",
        main,
        Blocking(1, 1000, 100),
        testBounds.copy(maxOversizeKeys = 1L)
      ),
      CandidateBoundKind.OversizeKeys
    )
    exceeded(
      runCandidate(
        "bnd-sideinput",
        main,
        Blocking(2, 1000, 100),
        testBounds.copy(maxSideInputBytes = 10L)
      ),
      CandidateBoundKind.SideInputBytes
    )
  }

  test("MAX_OVERFLOW_SUBJECTS is BOUND_EXCEEDED before J06b is submitted") {
    val r = runCandidate(
      "bnd-overflow",
      main,
      Blocking(1000, 1, 100),
      testBounds.copy(maxOverflowSubjects = 3L)
    )
    exceeded(r, CandidateBoundKind.OverflowSubjects)
    assert(!r.jobs.exists(_.job == CandidateJobNames.Cap))
  }
}
