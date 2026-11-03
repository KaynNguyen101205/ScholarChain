package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scala.jdk.CollectionConverters.*
import scala.util.Using

import org.apache.hadoop.mapreduce.Job
import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.*
import PipelineTestSupport.*

// EXT-1: the publication commit point, and the size policy that decides before it. The fill
// happens in J08's `succeeded`, the driver's last call before its final job check, once the run's
// Hadoop scratch holds no file and two walks agree, so the arithmetic holds without a race.
class FinalizationProtocolSpec extends AnyFunSuite {

  private def walk(root: Path): Long =
    Using.resource(Files.walk(root)) {
      _.iterator.asScala.filter(Files.isRegularFile(_)).map(Files.size(_)).sum
    }

  // The run directory's total once Hadoop's post-completion cleanup is over. The order matters: the
  // scratch must hold no file before the two walks, and still none after them. Walking first and
  // checking the scratch afterwards can return a total that counts files deleted in between, which
  // made this spec flaky in gate x2-check.
  private def settled(runDir: Path): Long = {
    val scratch = runDir.resolve(LocalJobConfig.ScratchDirName)
    val until = System.nanoTime + 120L * 1000000000L
    var result = -1L
    while (result < 0L && System.nanoTime < until) {
      if (regularFiles(scratch).isEmpty) {
        val first = walk(runDir)
        val second = walk(runDir)
        if (first == second && regularFiles(scratch).isEmpty) result = second
      }
    }
    if (result < 0L) throw new IllegalStateException("the run directory did not settle")
    result
  }

  // What the run directory held when the filler was written, for a failure message.
  @volatile private var atFill: Vector[(String, Long)] = Vector.empty

  // Fills the run directory to exactly `limit - margin` at J08's last job check.
  private def filledRun(label: String, limit: Long, margin: Long): PipelineResult = {
    val root = freshRoot(label)
    val input = writeInput(
      root,
      "input.xml",
      utf8(doc(inproceedings("f/1", "<author>A</author><author>B</author><title>T</title>")))
    )
    val parameters = params(root, input, testBounds.copy(maxWorkDirBytes = limit))
    val runDir =
      parameters.runRoot
        .resolve("snapshot=" + parameters.snapshot)
        .resolve("run=" + parameters.runId.value)
    val seams = PipelineSeams.production.copy(control =
      (job: Job) =>
        new HadoopJobControl(job) {
          private var filled = false
          override def succeeded: Boolean = {
            val ok = super.succeeded
            if (ok && !filled && job.getJobName == JobNames.Pairs) {
              filled = true
              val size = limit - margin - settled(runDir)
              atFill = Using.resource(Files.walk(runDir)) {
                _.iterator.asScala
                  .filter(Files.isRegularFile(_))
                  .map(f => runDir.relativize(f).toString -> Files.size(f))
                  .toVector
              }
              Files.write(runDir.resolve("filler.bin"), new Array[Byte](size.toInt))
            }
            ok
          }
        }
    )
    DblpPipeline.run(parameters, seams)
  }

  private def outcomeText(result: PipelineResult): String =
    new String(
      Files.readAllBytes(result.runDir.resolve(DblpPipeline.RunOutcomeFile)),
      StandardCharsets.UTF_8
    )

  private def staged(result: PipelineResult): Path =
    result.runDir.resolve("_" + PublicationLayout.RunCompletionFile + ".tmp")

  private def gateRefusesPairs(result: PipelineResult): Unit = {
    assert(
      PublicationGate
        .openPairs(localFileSystem, hadoopPath(result.runDir), result.runId, snapshot)
        .isLeft
    )
    assert(
      PublicationGate
        .open(
          localFileSystem,
          hadoopPath(outputDir(result, JobNames.Pairs)),
          JobNames.Pairs,
          result.runId,
          snapshot
        )
        .isLeft
    )
  }

  test("a breach that only the outcome file would cause is refused before the commit") {
    // The staged run completion and J08's completion fit, about 1 KB, but the outcome, about 4 KB,
    // would not. No sample can see that breach, because the outcome is not written yet.
    val limit = 4L * 1024 * 1024
    val result = filledRun("outcome-only", limit, 2500L)
    assertResult(RunOutcome.BoundExceeded, result.detail)(result.outcome)
    assert(result.detail.contains("the outcome file's"), result.detail)
    assert(!result.pairsPublished)
    assert(result.peakWorkDirBytes <= limit, "no sample saw a breach")
    assert(Files.exists(staged(result)), "the uncommitted run completion stays in place")
    assert(!Files.exists(result.runDir.resolve(PublicationLayout.RunCompletionFile)))
    gateRefusesPairs(result)
    val outcome = outcomeText(result)
    assert(outcome.contains("\"runCompletion\":\"STAGED_NOT_COMMITTED\""), outcome)
    assert(outcome.contains("\"stagedRunCompletion\":\"file:"), outcome)
    assert(outcome.contains("\"pairsPublished\":false"), outcome)
  }

  test("a breach by the completions themselves is seen by the final sample, with no commit") {
    val limit = 4L * 1024 * 1024
    val result = filledRun("completions", limit, 64L)
    val now = Using.resource(Files.walk(result.runDir)) {
      _.iterator.asScala
        .filter(Files.isRegularFile(_))
        .map(f => result.runDir.relativize(f).toString)
        .toSet
    }
    val vanished = atFill.filterNot { case (name, _) => now.contains(name) }
    assertResult(RunOutcome.BoundExceeded, s"${result.detail}; vanished after the fill: $vanished")(
      result.outcome
    )
    assert(result.detail.contains("before the commit"), result.detail)
    assert(result.peakWorkDirBytes > limit)
    assert(Files.exists(staged(result)))
    gateRefusesPairs(result)
  }

  test("a success accounts for every byte, the outcome file included, and reports it exactly") {
    val limit = 4L * 1024 * 1024
    val result = filledRun("accounted", limit, 1024L * 1024)
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
    assert(result.pairsPublished)
    val total = walk(result.runDir)
    assert(total <= limit)
    assertResult(total, "the reported peak is the run directory's real final total")(
      result.peakWorkDirBytes
    )
    val outcome = outcomeText(result)
    assert(outcome.contains("\"peakWorkDirBytes\":" + total + ","), outcome)
    assert(outcome.contains("\"runCompletion\":\"COMMITTED\""), outcome)
    assert(!Files.exists(staged(result)), "the staged name was renamed into place")
  }

  test("a commit refuses to replace a run completion, and a revoke renames it aside") {
    val root = freshRoot("revoke")
    val input = writeInput(root, "input.xml", utf8(doc(inproceedings("r/1"))))
    val result = DblpPipeline.run(params(root, input))
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
    val fs = localFileSystem
    val runDir = hadoopPath(result.runDir)
    assert(PublicationGate.openPairs(fs, runDir, result.runId, snapshot).isRight)
    val completionBytes =
      Files.readAllBytes(result.runDir.resolve(PublicationLayout.RunCompletionFile))
    val revoked = PublicationWriter.revokeRunCompletion(fs, runDir)
    assert(revoked.isDefined)
    val aside = result.runDir.resolve("_" + PublicationLayout.RunCompletionFile + ".revoked")
    assertResult(completionBytes.toVector, "the bytes are kept")(
      Files.readAllBytes(aside).toVector
    )
    assert(PublicationGate.openPairs(fs, runDir, result.runId, snapshot).isLeft)
    assertResult(None, "a second revoke has nothing to move")(
      PublicationWriter.revokeRunCompletion(fs, runDir)
    )
  }
}
