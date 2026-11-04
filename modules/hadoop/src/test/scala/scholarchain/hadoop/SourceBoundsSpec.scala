package scholarchain.hadoop

import java.nio.file.{Files, Path, Paths}

import scala.concurrent.duration.*

import org.apache.hadoop.io.{LongWritable, Text}
import org.apache.hadoop.mapreduce.{Job, Mapper}
import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.{gzip, utf8}
import PipelineTestSupport.{freshRoot, writeInput}
import SourceTestSupport.*

// Sleeps past any test deadline. The sleep is interruptible, so a kill ends it.
class SlowSourceMapper extends Mapper[LongWritable, FramedLine, Text, Text] {
  override protected def map(
      offset: LongWritable,
      line: FramedLine,
      context: Mapper[LongWritable, FramedLine, Text, Text]#Context
  ): Unit = Thread.sleep(30000L)
}

// Drops the line at offset 0 without an outcome, so the job's INPUT differs from the plan.
class UncountedSourceMapper extends SourceNormalizeMapper {
  override protected def map(
      offset: LongWritable,
      line: FramedLine,
      context: Mapper[LongWritable, FramedLine, Text, Text]#Context
  ): Unit = if (offset.get != 0L) super.map(offset, line, context)
}

// The run-level bounds and checks of a source run (04 §2, 08 §2), each with its typed outcome.
// The record-level bounds are in OpenAlexFieldRulesSpec and SourceNormalizeJobSpec.
class SourceBoundsSpec extends AnyFunSuite {

  private def noCommit(r: SourceRunResult): Unit = {
    assert(!r.sourcePublished)
    assert(!Files.exists(r.runDir.resolve(SourcePublicationLayout.CompletionFile)))
    assert(openSource(r).isLeft)
  }

  private val three = jsonl(work("W1"), work("W2"), work("W3"))

  test("maxRecords: REFUSED, RECORD_LIMIT_EXCEEDED, before any job") {
    val r =
      runBytes("b-records", three, testBounds.copy(lines = testBounds.lines.copy(maxRecords = 2L)))
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(SourceRefusal.RecordLimitExceeded))(r.refusal.map(_.code))
    assert(r.jobs.isEmpty)
    noCommit(r)
  }

  test("maxSplits: REFUSED, SPLIT_LIMIT_EXCEEDED, before any job") {
    val r = runBytes(
      "b-splits",
      three,
      testBounds.copy(lines = testBounds.lines.copy(maxSplits = 2)),
      splitBytes = 1L
    )
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(SourceRefusal.SplitLimitExceeded))(r.refusal.map(_.code))
    noCommit(r)
  }

  test("maxDecompressedBytes: a .gz input is REFUSED, DECOMPRESSED_LIMIT_EXCEEDED") {
    val r = runBytes(
      "b-gz",
      gzip(three),
      testBounds.copy(lines = testBounds.lines.copy(maxDecompressedBytes = 20L)),
      name = "input.jsonl.gz"
    )
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assert(r.refusal.exists(_.detail.startsWith("DECOMPRESSED_LIMIT_EXCEEDED")), r.refusal)
    noCommit(r)
  }

  test("a .gz input with trailing bytes is REFUSED, TRAILING_COMPRESSED_BYTES") {
    val r = runBytes("b-gz-trailing", gzip(three) ++ utf8("tail"), name = "input.jsonl.gz")
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some("TRAILING_COMPRESSED_BYTES"))(r.refusal.map(_.code))
  }

  test("maxGroupValues: more distinct bundles for one work is BOUND_EXCEEDED") {
    val r = runBytes(
      "b-group-values",
      jsonl(work("W1", """"title":"A""""), work("W1", """"title":"B"""")),
      testBounds.copy(maxGroupValues = 1)
    )
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assert(r.detail.startsWith("MAX_GROUP_VALUES"), r.detail)
    noCommit(r)
  }

  test("maxGroupBytes: distinct values above the byte bound is BOUND_EXCEEDED") {
    val r = runBytes("b-group-bytes", jsonl(work("W1")), testBounds.copy(maxGroupBytes = 100L))
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assert(r.detail.startsWith("MAX_GROUP_BYTES"), r.detail)
    noCommit(r)
  }

  test("field tallies are exempt from the distinct-value buffer") {
    // Each task emits a different partial count for one tally, and one reducer sums them with
    // maxGroupValues of 1. A buffered F| group would pass that bound.
    val r = runBytes(
      "b-tallies",
      jsonl(
        work("W1", """"title":"T","a":1"""),
        work("W2", """"title":"T","a":1,"b":2"""),
        work("W3", """"title":"T","a":1,"b":2,"c":3""")
      ),
      testBounds.copy(maxGroupValues = 1),
      splitBytes = 1L,
      reducers = 1
    )
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(6L)(tallies(r)(FieldTally.UnmappedTopLevelField))
  }

  test("maxWorkDirBytes during the job: BOUND_EXCEEDED, and nothing is committed") {
    val r = runBytes("b-workdir", three, testBounds.copy(maxWorkDirBytes = 1024L))
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assert(r.detail.contains("maxWorkDirBytes"), r.detail)
    assert(r.peakWorkDirBytes > 1024L)
    noCommit(r)
  }

  test("the per-job deadline: TIMED_OUT or TIMED_OUT_KILL_UNCONFIRMED, with kill states") {
    val seams = SourceSeams.production.copy(customize =
      (_: String, job: Job) => job.setMapperClass(classOf[SlowSourceMapper])
    )
    val r = runBytes(
      "b-deadline",
      three,
      testBounds.copy(deadline = 3.seconds, killGrace = 5.seconds),
      seams
    )
    assert(
      r.outcome == RunOutcome.TimedOut || r.outcome == RunOutcome.TimedOutKillUnconfirmed,
      r.outcome.toString + ": " + r.detail
    )
    assert(r.killStates.contains(KillState.KillRequested))
    assert(!r.killStates.contains(KillState.KillConfirmed), "only a parent process may confirm")
    noCommit(r)
  }

  test("PLAN_RECORD_MISMATCH: a job that frames fewer lines than the plan publishes nothing") {
    val seams = SourceSeams.production.copy(customize =
      (_: String, job: Job) => job.setMapperClass(classOf[UncountedSourceMapper])
    )
    val r = runBytes("b-plan", three, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.detail.startsWith("PLAN_RECORD_MISMATCH"), r.detail)
    assert(!Files.exists(outputDir(r).resolve(PublicationLayout.JobCompletionFile)))
    noCommit(r)
  }

  private def inputOf(job: Job): Path =
    Paths.get(new java.net.URI(job.getConfiguration.get(SourceJobKeys.InputPath)))

  test("F2: an input changed after the job is FAILED, INPUT_CHANGED, before publication") {
    val seams = SourceSeams.production.copy(control =
      (job: Job) =>
        new HadoopJobControl(job) {
          override def succeeded: Boolean = {
            val ok = super.succeeded
            Files.write(inputOf(job), Files.readAllBytes(inputOf(job)) ++ utf8("{}\n"))
            ok
          }
        }
    )
    val r = runBytes("b-changed", three, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.detail.startsWith("INPUT_CHANGED"), r.detail)
    assert(!Files.exists(outputDir(r).resolve(PublicationLayout.JobCompletionFile)))
    noCommit(r)
  }

  test("a reader that sees an input shorter than its plan fails the task, READER_REFUSAL") {
    val seams = SourceSeams.production.copy(control =
      (job: Job) =>
        new HadoopJobControl(job) {
          override def submit(): Unit = {
            Files.write(inputOf(job), Files.readAllBytes(inputOf(job)).take(10))
            super.submit()
          }
        }
    )
    val r = runBytes("b-reader", three, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.detail.startsWith(TaskSignal.ReaderRefusal), r.detail)
    assert(r.detail.contains(SourceRefusal.InputChanged), r.detail)
    noCommit(r)
  }

  test("every bound is recorded in the run manifest") {
    val root = freshRoot("b-manifest")
    val r = SourcePipeline.run(params(root, writeInput(root, "in.jsonl", jsonl(work()))))
    val manifest =
      new String(Files.readAllBytes(r.runDir.resolve(SourcePipeline.RunManifestFile)), "UTF-8")
    Vector(
      "maxInputBytes",
      "maxDecompressedBytes",
      "maxRecordBytes",
      "maxRecords",
      "maxSplits",
      "maxJsonDepth",
      "maxAuthorsPerWork",
      "maxArrayMembers",
      "maxAssertionsPerWork",
      "maxAssociationsPerWork",
      "maxBundleBytes",
      "maxRejectExcerptBytes",
      "maxGroupValues",
      "maxGroupBytes",
      "maxWorkDirBytes",
      "deadlineMillis",
      "killGraceMillis",
      "watchdogIntervalMillis",
      "splitBytes",
      "reducers"
    ).foreach(name => assert(manifest.contains("\"" + name + "\":"), name))
  }
}
