package scholarchain.hadoop

import java.io.IOException
import java.nio.file.{Files, Path}

import org.apache.hadoop.fs.{FileSystem, Path => HadoopPath}
import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.*
import PipelineTestSupport.*

// Work order 4C-HE-1, R14 items 4B2 R1 and R3, on the DBLP driver end to end. Each fault sits at an
// exact protocol step through a seam (`PipelineSeams.commit`, `afterCommit`, `beforeFinalSample`):
// no sleep and no race. Every input is SYNTHETIC.
class DblpPostCommitWithdrawalSpec extends AnyFunSuite {

  private val xml =
    doc(inproceedings("p/1", "<author>A</author><author>B</author><title>T</title>"))

  private val revokedName = "_" + PublicationLayout.RunCompletionFile + ".revoked"
  private val stagedName = "_" + PublicationLayout.RunCompletionFile + ".tmp"

  private def file(r: PipelineResult, name: String): Path = r.runDir.resolve(name)

  private def freshPairs(r: PipelineResult) =
    PublicationGate.openPairs(localFileSystem, hadoopPath(r.runDir), r.runId, snapshot)

  private def assertRevoked(r: PipelineResult): Unit = {
    assertResult(DblpPipeline.RevokedState, r.detail)(r.runCompletion)
    assert(!r.pairsPublished)
    assert(r.detail.contains("publication was revoked"), r.detail)
    assert(!Files.exists(file(r, PublicationLayout.RunCompletionFile)))
    assert(Files.exists(file(r, revokedName)))
    assert(freshPairs(r).isLeft)
  }

  // ---- 4B2 R1: a commit that throws after its target exists ------------------------------------

  test("R1: a commit that renames and then throws is decided COMMITTED and withdrawn") {
    val seams = PipelineSeams.production.copy(commit = (fs: FileSystem, runDir: HadoopPath) => {
      PublicationWriter.commitRunCompletion(fs, runDir)
      throw new IOException("the rename reported failure after the target appeared, on purpose")
    })
    val r = runDocument("r1-after-rename", xml, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.detail.contains("IOException"), r.detail)
    assertRevoked(r)
  }

  test("R1 negative control: a commit that throws before any rename stays STAGED, unpublished") {
    val seams = PipelineSeams.production.copy(commit = (_: FileSystem, _: HadoopPath) => {
      throw new IOException("the rename failed with no target, on purpose")
    })
    val r = runDocument("r1-no-rename", xml, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(DblpPipeline.StagedState, r.detail)(r.runCompletion)
    assert(!r.pairsPublished)
    assert(Files.exists(file(r, stagedName)), "the staged completion stays in place")
    assert(!Files.exists(file(r, PublicationLayout.RunCompletionFile)))
    assert(!Files.exists(file(r, revokedName)), "nothing of this run was committed or withdrawn")
  }

  test("R1: a completion present before the commit is foreign and never withdrawn by this run") {
    val seams = PipelineSeams.production.copy(beforeFinalSample = (runDir: Path) => {
      Files.copy(runDir.resolve(stagedName), runDir.resolve(PublicationLayout.RunCompletionFile))
      ()
    })
    val r = runDocument("r1-foreign", xml, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(DblpPipeline.StagedState, r.detail)(r.runCompletion)
    assert(r.detail.contains("that this run did not commit is present"), r.detail)
    assert(Files.exists(file(r, PublicationLayout.RunCompletionFile)), "the foreign file stays")
    assert(!Files.exists(file(r, revokedName)))
  }

  // ---- 4C-HE-2 F5: the R1 decision fails closed when the pre-commit check cannot run ------------

  test("F5: a pre-commit existence check that throws refuses the commit; nothing is published") {
    val committed = new java.util.concurrent.atomic.AtomicBoolean(false)
    val checks = new java.util.concurrent.atomic.AtomicInteger(0)
    val seams = PipelineSeams.production.copy(
      targetExists = (_: FileSystem, _: HadoopPath) => {
        checks.incrementAndGet()
        throw new IOException("the existence check failed, on purpose")
      },
      commit = (fs: FileSystem, runDir: HadoopPath) => {
        committed.set(true)
        PublicationWriter.commitRunCompletion(fs, runDir)
        throw new IOException("would create the target and throw, as in the R1 case")
      }
    )
    val r = runDocument("f5-precheck-throws", xml, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.detail.contains("IOException"), r.detail)
    assert(!committed.get, "the commit was never attempted")
    assertResult(1)(checks.get)
    assertResult(DblpPipeline.StagedState, r.detail)(r.runCompletion)
    assert(!r.pairsPublished)
    assert(Files.exists(file(r, stagedName)), "the staged completion stays in place")
    assert(!Files.exists(file(r, PublicationLayout.RunCompletionFile)), "no live completion")
    assert(!Files.exists(file(r, revokedName)))
    assert(freshPairs(r).isLeft)
  }

  test("F5 negative control: a pre-commit check that answers lets the commit and the run succeed") {
    val checks = new java.util.concurrent.atomic.AtomicInteger(0)
    val seams =
      PipelineSeams.production.copy(targetExists = (fs: FileSystem, target: HadoopPath) => {
        checks.incrementAndGet()
        fs.exists(target)
      })
    val r = runDocument("f5-precheck-answers", xml, seams = seams)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(1, "only the pre-commit check runs when the commit succeeds")(checks.get)
    assertResult(DblpPipeline.CommittedState)(r.runCompletion)
    assert(r.pairsPublished)
    assert(freshPairs(r).isRight)
  }

  // ---- 4B2 R3: a breach seen after the commit, end to end through the driver -------------------

  test("R3: a breach after the commit, seen by the driver's last sample, is revoked") {
    val limit = 8L * 1024 * 1024
    val seams = PipelineSeams.production.copy(afterCommit = (runDir: Path) => {
      Files.write(runDir.resolve("big.bin"), new Array[Byte]((limit + 1).toInt))
      ()
    })
    val r = runDocument("r3-breach", xml, testBounds.copy(maxWorkDirBytes = limit), seams)
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assert(r.detail.contains("after the commit"), r.detail)
    assertRevoked(r)
  }

  test("R3: an exception right after the commit revokes") {
    val seams = PipelineSeams.production.copy(afterCommit = (_: Path) => {
      throw new IllegalStateException("after the commit, on purpose")
    })
    val r = runDocument("r3-throw", xml, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.detail.contains("IllegalStateException"), r.detail)
    assertRevoked(r)
  }

  test("control: with the production seams the run commits and publishes") {
    val r = runDocument("r-control", xml)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(DblpPipeline.CommittedState)(r.runCompletion)
    assert(r.pairsPublished)
    assert(freshPairs(r).isRight)
  }
}
