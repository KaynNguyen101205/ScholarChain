package scholarchain.adversarial.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import CandidateAdversarialFixtures._
import CandidateAdversarialSupport._

// 12 s5.3 and s9 "run parameters: each one at its value, and one past it", for the bounds the
// other specs do not reach: maxOversizeKeys (BOUND_EXCEEDED before the next job) and
// maxBlockBytes (BK s12: reaching maxBlockBytes first is the resource failure MAX_BLOCK_BYTES,
// never an oversize block, so a run parameter never changes policy output). SYNTHETIC.
// Owner of any failure: hadoop-engineer.
class CandidateBoundsAdversarialSpec extends AnyFunSuite {

  private def ladderRun(label: String, bounds: CandidateBounds): CRun =
    runCommitted(label, ladder.runs, committedConfig("ladder-ctx100.conf"), bounds)

  test("maxOversizeKeys: 6 oversize keys at level 0 pass at 6 and are BOUND_EXCEEDED at 5") {
    // Level 0 oversize keys of the ladder fixture (blockingMaxBlockSize 2): R1|smith|j, R1|park|a,
    // RX|orcid|<X>, W1|preface, W2|preface, W3|smith|2020. Level 1 has 5 and level 2 has 3.
    val at = ladderRun("cand-bounds-oversize-6", testBounds.copy(maxOversizeKeys = 6L))
    assertResult(RunOutcome.Succeeded, at.describe)(at.outcome)
    assertResult(6L)(at.ingest(Levels(0), "OVERSIZE_BLOCK"))
    assertResult(5L)(at.ingest(Levels(1), "OVERSIZE_BLOCK"))
    assertResult(3L)(at.ingest(Levels(2), "OVERSIZE_BLOCK"))
    val past = ladderRun("cand-bounds-oversize-5", testBounds.copy(maxOversizeKeys = 5L))
    assertResult(RunOutcome.BoundExceeded, past.describe)(past.outcome)
    assertResult(Some("MAX_OVERSIZE_KEYS"))(past.result.boundKind)
    assert(!past.result.jobs.exists(_.job == Levels(1)), past.result.jobs.map(_.job))
    assert(!past.result.candidatePublished && !Files.exists(committed(past)))
  }

  test("maxBlockBytes reached before blockingMaxBlockSize is MAX_BLOCK_BYTES, never oversize") {
    // With blockingMaxBlockSize 1000 no P2 block is oversize; a 64-byte buffer cannot hold even
    // one side, so the first block with members fails the run.
    val r = runCommitted(
      "cand-bounds-block-bytes",
      p2.runs,
      committedConfig("p2-cap3.conf"),
      p2Bounds.copy(maxBlockBytes = 64L)
    )
    assertResult(RunOutcome.BoundExceeded, r.describe)(r.outcome)
    assertResult(Some("MAX_BLOCK_BYTES"))(r.result.boundKind)
    assert(!r.result.candidatePublished && !Files.exists(committed(r)))
    assert(openCandidate(r).isLeft)
  }
}
