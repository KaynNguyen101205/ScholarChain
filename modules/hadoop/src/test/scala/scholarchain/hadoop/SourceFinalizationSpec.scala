package scholarchain.hadoop

import java.nio.file.{Files, Path}

import scala.jdk.CollectionConverters.*
import scala.util.Using

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.SourceType

import DblpTestSupport.{snapshot, utf8}
import PipelineTestSupport.{freshRoot, regularFiles, writeInput}
import SourceTestSupport.*

// The source run's finalization (04 §5), re-proved and not assumed from DBLP: G1 (success and its
// exact accounting), G2 (refusals before any job), G5 (no commit means the gate refuses, and the
// staged completion stays), and the commit's refusal to replace. The fill happens in the
// beforeFinalSample seam, after the completion is staged and Hadoop's scratch is empty, so the
// arithmetic holds with no race.
class SourceFinalizationSpec extends AnyFunSuite {

  private def walk(root: Path): Long =
    Using.resource(Files.walk(root)) {
      _.iterator.asScala.filter(Files.isRegularFile(_)).map(Files.size(_)).sum
    }

  // The run directory's total once Hadoop's own cleanup is over: the scratch holds no file before
  // and after two equal walks. No sleep.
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

  private val limit = 4L * 1024 * 1024

  // Fills the run directory to exactly `limit - margin` just before the final sample.
  private def filledRun(label: String, margin: Long): SourceRunResult = {
    val seams = SourceSeams.production.copy(beforeFinalSample = (runDir: Path) => {
      val size = limit - margin - settled(runDir)
      Files.write(runDir.resolve("filler.bin"), new Array[Byte](size.toInt))
      ()
    })
    runBytes(label, jsonl(work("W1"), "[1]"), testBounds.copy(maxWorkDirBytes = limit), seams)
  }

  private def staged(result: SourceRunResult): Path =
    result.runDir.resolve(SourcePublicationLayout.StagedFile)

  private def committed(result: SourceRunResult): Path =
    result.runDir.resolve(SourcePublicationLayout.CompletionFile)

  test("G1: a success commits, passes openSource, and accounts for every byte exactly") {
    val result = filledRun("g1", 1024L * 1024)
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
    assertResult(0)(result.outcome.exitCode)
    assert(result.sourcePublished)
    assertResult(SourcePipeline.CommittedState)(result.sourceRunCompletion)
    assert(Files.exists(committed(result)))
    assert(!Files.exists(staged(result)), "the staged name was renamed into place")
    assert(openSource(result).isRight)
    val total = walk(result.runDir)
    assert(total <= limit)
    assertResult(total, "the reported peak is the run directory's real final total")(
      result.peakWorkDirBytes
    )
    val outcome = outcomeText(result)
    assert(outcome.contains("\"peakWorkDirBytes\":" + total + ","), outcome)
    assert(outcome.contains("\"sourceRunCompletion\":\"COMMITTED\""), outcome)
  }

  test("G5: a breach by the staged completion itself is seen by the final sample; no commit") {
    val result = filledRun("g5-completions", -1L)
    assertResult(RunOutcome.BoundExceeded, result.detail)(result.outcome)
    assert(result.detail.contains("before the commit"), result.detail)
    assert(!result.sourcePublished)
    assertResult(SourcePipeline.StagedState)(result.sourceRunCompletion)
    assert(Files.exists(staged(result)), "the uncommitted completion stays in place")
    assert(!Files.exists(committed(result)))
    assert(openSource(result).isLeft)
    assert(outcomeText(result).contains("\"stagedSourceRunCompletion\":\"file:"))
  }

  test("G5: a breach that only the outcome file would cause is refused before the commit") {
    val result = filledRun("g5-outcome", 64L)
    assertResult(RunOutcome.BoundExceeded, result.detail)(result.outcome)
    assert(result.detail.contains("the outcome file's"), result.detail)
    assert(result.peakWorkDirBytes <= limit, "no sample saw a breach")
    assert(Files.exists(staged(result)))
    assert(!Files.exists(committed(result)))
    assert(openSource(result).isLeft)
    val outcome = outcomeText(result)
    assert(outcome.contains("\"sourceRunCompletion\":\"STAGED_NOT_COMMITTED\""), outcome)
    assert(outcome.contains("\"sourcePublished\":false"), outcome)
  }

  private def noCompletion(result: SourceRunResult): Unit = {
    assert(!Files.exists(committed(result)))
    assert(!Files.exists(staged(result)))
    assert(result.jobs.isEmpty, "no job ran")
    assert(!result.sourcePublished)
    assertResult(SourcePipeline.NotStagedState)(result.sourceRunCompletion)
  }

  test("G2: an empty input is REFUSED, EMPTY_INPUT, with no job and no completion") {
    val result = runBytes("g2-empty", Array.emptyByteArray)
    assertResult(RunOutcome.Refused, result.detail)(result.outcome)
    assertResult(2)(result.outcome.exitCode)
    assertResult(Some(SourceRefusal.EmptyInput))(result.refusal.map(_.code))
    noCompletion(result)
    assert(outcomeText(result).contains("\"refusalCode\":\"EMPTY_INPUT\""))
  }

  test("G2: refusals before planning write nothing but the outcome, or nothing at all") {
    val root = freshRoot("g2-params")
    val input = writeInput(root, "in.jsonl", jsonl(work()))
    val unsupported = SourcePipeline.run(params(root, input, source = SourceType.OpenCitations))
    assertResult(RunOutcome.Refused)(unsupported.outcome)
    assertResult(Some(SourceRefusal.UnsupportedSource))(unsupported.refusal.map(_.code))
    assert(!Files.exists(unsupported.runDir), "nothing is written for a refused parameter")
    val badLabel = SourcePipeline.run(params(root, input, label = "bad label"))
    assertResult(RunOutcome.Refused)(badLabel.outcome)
    val missing = SourcePipeline.run(params(root, root.resolve("absent.jsonl")))
    assertResult(RunOutcome.Refused)(missing.outcome)
    noCompletion(missing)
    val large = SourcePipeline.run(params(root, input, testBounds.copy(maxInputBytes = 4L)))
    assertResult(RunOutcome.Refused)(large.outcome)
    assert(large.detail.contains("maxInputBytes"))
    noCompletion(large)
  }

  test("G2: an occupied run directory is refused before anything is written") {
    val root = freshRoot("g2-occupied")
    val input = writeInput(root, "in.jsonl", jsonl(work()))
    val parameters = params(root, input)
    val first = SourcePipeline.run(parameters)
    assertResult(RunOutcome.Succeeded, first.detail)(first.outcome)
    val before = Files.readAllBytes(first.runDir.resolve(SourcePipeline.RunOutcomeFile)).toVector
    val second = SourcePipeline.run(parameters)
    assertResult(RunOutcome.Refused)(second.outcome)
    assert(second.detail.contains("already holds output"))
    assertResult(before)(
      Files.readAllBytes(first.runDir.resolve(SourcePipeline.RunOutcomeFile)).toVector
    )
  }

  test("an unsafe input path is refused as UNSAFE_RUN_PATH before any write") {
    val root = freshRoot("g2-unsafe")
    val input = writeInput(root, "in put.jsonl", jsonl(work()))
    val result = SourcePipeline.run(params(root, input))
    assertResult(RunOutcome.Refused)(result.outcome)
    assertResult(Some("UNSAFE_RUN_PATH"))(result.refusal.map(_.code))
    assert(!Files.exists(result.runDir))
  }

  test("the commit refuses to replace a completion, and a revoke keeps the bytes aside") {
    val result = runBytes("commit-revoke", jsonl(work()))
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
    val fs = PipelineTestSupport.localFileSystem
    val runDir = PipelineTestSupport.hadoopPath(result.runDir)
    val bytes = Files.readAllBytes(committed(result)).toVector
    Files.write(staged(result), utf8("{}"))
    assertThrows[java.io.IOException](SourcePublicationWriter.commit(fs, runDir))
    assertResult(bytes)(Files.readAllBytes(committed(result)).toVector)
    val aside = SourcePublicationWriter.revoke(fs, runDir)
    assert(aside.isDefined)
    assertResult(bytes)(
      Files.readAllBytes(result.runDir.resolve(SourcePublicationLayout.RevokedFile)).toVector
    )
    assert(openSource(result).isLeft)
    assertResult(None, "a second revoke has nothing to move")(
      SourcePublicationWriter.revoke(fs, runDir)
    )
  }

  test("the evidence class and the snapshot label reach the manifest and outcome") {
    val result = runBytes("labels", jsonl(work()))
    val outcome = outcomeText(result)
    assert(outcome.contains("\"evidenceClass\":\"SYNTHETIC\""))
    assert(outcome.contains("\"snapshot\":\"" + snapshot + "\""))
    assert(outcome.contains("\"source\":\"OPENALEX\""))
  }
}
