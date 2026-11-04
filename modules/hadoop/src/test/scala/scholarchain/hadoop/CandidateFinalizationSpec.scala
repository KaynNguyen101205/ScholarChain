package scholarchain.hadoop

import java.nio.file.{Files, Path}

import scala.jdk.CollectionConverters.*
import scala.util.Using

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.SourceSubjectKind

import DblpTestSupport.utf8
import PipelineTestSupport.regularFiles
import CandidateTestSupport.*

// The candidate run's finalization (12 §5.4), re-proved and not assumed from 4D: C-G1 (a success
// and its exact accounting), C-G2 (refusals before any write), C-G5 (no commit means the gate
// refuses, and the staged completion stays), and the commit and revoke primitives. The fill
// happens in the beforeFinalSample seam, after the completion is staged and Hadoop's scratch is
// empty. SYNTHETIC upstreams.
class CandidateFinalizationSpec extends AnyFunSuite {

  private val open = Blocking(1000, 1000, 100)

  private def walk(root: Path): Long =
    Using.resource(Files.walk(root)) {
      _.iterator.asScala.filter(Files.isRegularFile(_)).map(Files.size(_)).sum
    }

  private def settled(runDir: Path): Long = {
    val scratch = runDir.resolve(LocalJobConfig.ScratchDirName)
    val until = System.nanoTime + 120L * 1000000000L
    var result = -1L
    while (result < 0L && System.nanoTime < until)
      if (regularFiles(scratch).isEmpty) {
        val first = walk(runDir)
        val second = walk(runDir)
        if (first == second && regularFiles(scratch).isEmpty) result = second
      }
    if (result < 0L) throw new IllegalStateException("the run directory did not settle")
    result
  }

  private val limit = 16L * 1024 * 1024

  private def filledRun(name: String, margin: Long): CandidateRunResult = {
    val seams = CandidateSeams.production.copy(beforeFinalSample = (runDir: Path) => {
      val size = limit - margin - settled(runDir)
      Files.write(runDir.resolve("filler.bin"), new Array[Byte](size.toInt))
      ()
    })
    runCandidate(name, main, open, testBounds.copy(maxWorkDirBytes = limit), seams)
  }

  test("C-G1: a success commits, passes both gates, and accounts for every byte exactly") {
    val r = filledRun("cg1", 1024L * 1024)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assert(r.candidatePublished)
    assertResult(CandidatePipeline.CommittedState)(r.candidateRunCompletion)
    assert(Files.exists(committed(r)) && !Files.exists(stagedCompletion(r)))
    assert(openInRun(r).isRight, openInRun(r))
    assert(openCandidate(r).isRight, openCandidate(r))
    val total = walk(r.runDir)
    assert(total <= limit)
    assertResult(total, "the reported peak is the run directory's real final total")(
      r.peakWorkDirBytes
    )
    val outcome = outcomeText(r)
    assert(outcome.contains("\"peakWorkDirBytes\":" + total + ","), outcome)
    assert(outcome.contains("\"candidateRunCompletion\":\"COMMITTED\""), outcome)
    assert(outcome.contains("\"evidenceClass\":\"SYNTHETIC\""), outcome)
  }

  test("a success publishes exactly the expected candidates of the SYNTHETIC fixture") {
    val r = succeeded(runCandidate("cg1-content", main, open))
    val all = candidates(r)
    assertResult(6)(all.count(_.subjectKind == SourceSubjectKind.Mention))
    assertResult(2)(all.count(_.subjectKind == SourceSubjectKind.Work))
    assert(all.forall(c => c.left.sourceType != c.right.sourceType), "P1: cross-source only")
    assertResult(Vector.empty)(overflow(r))
    assert(links(r).isEmpty, "every candidate is inline under maxInlineBlockIds 32")
    val pub = openCandidate(r).fold(e => throw new AssertionError(e.toString), identity)
    assertResult(8L)(pub.completion.candidates)
    assertResult(0L)(pub.completion.rejects)
  }

  test("C-G5: a breach by the staged completion itself is seen by the final sample; no commit") {
    val r = filledRun("cg5-completion", -1L)
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assert(r.detail.contains("before the commit"), r.detail)
    assertResult(CandidatePipeline.StagedState)(r.candidateRunCompletion)
    assert(Files.exists(stagedCompletion(r)) && !Files.exists(committed(r)))
    assert(openCandidate(r).isLeft && openInRun(r).isLeft)
    assert(!r.candidatePublished)
  }

  test("C-G5: a breach only the outcome file would cause is refused before the commit") {
    val r = filledRun("cg5-outcome", 64L)
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assert(r.detail.contains("the outcome file's"), r.detail)
    assert(Files.exists(stagedCompletion(r)) && !Files.exists(committed(r)))
    assert(outcomeText(r).contains("\"candidateRunCompletion\":\"STAGED_NOT_COMMITTED\""))
  }

  test("C-G2: a refusal writes nothing at all: no run directory, no job, no completion") {
    val cases = Vector(
      runCandidate("cg2-bytes", main, open, testBounds.copy(maxInputBytes = 1L)),
      runCandidate("cg2-records", main, open, testBounds.copy(maxInputRecords = 1L)),
      runCandidate("cg2-param", main, open, testBounds.copy(maxInlineBlockIds = 0))
    )
    cases.foreach { r =>
      assertResult(RunOutcome.Refused, r.detail)(r.outcome)
      assert(r.jobs.isEmpty)
      assert(!Files.exists(r.runDir), r.runDir)
      assertResult(CandidatePipeline.NotStagedState)(r.candidateRunCompletion)
    }
    assertResult(Some(CandidatePipeline.Refusal.InputLimitExceeded))(cases(0).refusal)
    assertResult(Some(CandidatePipeline.Refusal.RecordLimitExceeded))(cases(1).refusal)
    assertResult(Some(CandidatePipeline.Refusal.InvalidParameter))(cases(2).refusal)
  }

  test("the commit refuses to replace a completion, and a revoke keeps the bytes aside") {
    val r = succeeded(runCandidate("commit-revoke", main, open))
    val fs = PipelineTestSupport.localFileSystem
    val dir = PipelineTestSupport.hadoopPath(r.runDir)
    val bytes = Files.readAllBytes(committed(r)).toVector
    Files.write(stagedCompletion(r), utf8("{}"))
    assertThrows[java.io.IOException](CandidatePublicationWriter.commit(fs, dir))
    assertResult(bytes)(Files.readAllBytes(committed(r)).toVector)
    assert(CandidatePublicationWriter.revoke(fs, dir).isDefined)
    assertResult(bytes)(Files.readAllBytes(revoked(r)).toVector)
    assert(openCandidate(r).isLeft)
    assertResult(None)(CandidatePublicationWriter.revoke(fs, dir))
  }

  test("C-G3: an in-run check refusal after the commit revokes, and the gate refuses") {
    val seams = CandidateSeams.production.copy(afterCommit = (runDir: Path) => {
      Files.write(
        runDir.resolve(CandidateJobNames.Cap).resolve("output/candidates/stray"),
        utf8("x")
      )
      ()
    })
    val r = runCandidate("cg3", main, open, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(CandidatePipeline.RevokedState)(r.candidateRunCompletion)
    assert(!r.candidatePublished)
    assert(Files.exists(revoked(r)) && !Files.exists(committed(r)))
    assert(openCandidate(r).isLeft)
  }
}
