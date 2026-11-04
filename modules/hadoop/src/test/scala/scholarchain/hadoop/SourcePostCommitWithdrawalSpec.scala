package scholarchain.hadoop

import java.nio.file.{Files, Path}

import org.apache.hadoop.io.{LongWritable, NullWritable, Text}
import org.apache.hadoop.mapreduce.{Job, Mapper, Reducer}
import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.utf8
import SourceTestSupport.*

// Test classes, top-level for Hadoop's reflection.
class ThrowingSourceMapper extends Mapper[LongWritable, FramedLine, Text, Text] {
  override protected def map(
      offset: LongWritable,
      line: FramedLine,
      context: Mapper[LongWritable, FramedLine, Text, Text]#Context
  ): Unit = throw new IllegalStateException("mapper failure on purpose")
}

// Writes real output lines, then fails, so a failed run holds physical J02 part bytes.
class FailingAfterWriteSourceReducer extends SourceNormalizeReducer {
  private var calls = 0

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Reducer[Text, Text, NullWritable, Text]#Context
  ): Unit = {
    super.reduce(key, values, context)
    calls += 1
    if (calls >= 2) throw new IllegalStateException("reducer failure on purpose")
  }

  override protected def cleanup(context: Reducer[Text, Text, NullWritable, Text]#Context): Unit =
    ()
}

// F6 re-proved for the source run (04 §5 G3, G4, G6, G7, G8, G10): every unsuccessful path after
// the commit withdraws the publication before SourcePipeline.run returns, and the result says only
// what a check shows. Each fault sits at an exact protocol step through a seam: no sleep, no race.
class SourcePostCommitWithdrawalSpec extends AnyFunSuite {

  private val input = jsonl(work("W1"), work("W2"), "[1]")

  private def committed(r: SourceRunResult): Path =
    r.runDir.resolve(SourcePublicationLayout.CompletionFile)

  private def revoked(r: SourceRunResult): Path =
    r.runDir.resolve(SourcePublicationLayout.RevokedFile)

  // Captures the committed bytes at the commit, so G7 can compare them with what is kept aside.
  private final class Capture {
    @volatile var bytes: Vector[Byte] = Vector.empty
    def take(runDir: Path): Unit =
      bytes = Files.readAllBytes(runDir.resolve(SourcePublicationLayout.CompletionFile)).toVector
  }

  private def afterCommit(label: String, bounds: SourceBounds = testBounds)(
      fault: Path => Unit
  ): (SourceRunResult, Capture) = {
    val capture = new Capture
    val seams = SourceSeams.production.copy(afterCommit = (dir: Path) => {
      capture.take(dir)
      fault(dir)
    })
    (runBytes(label, input, bounds, seams), capture)
  }

  private def assertRevoked(r: SourceRunResult, capture: Capture): Unit = {
    assertResult(SourcePipeline.RevokedState, r.detail)(r.sourceRunCompletion)
    assert(!r.sourcePublished)
    assert(!Files.exists(committed(r)))
    assert(Files.exists(revoked(r)))
    assertResult(capture.bytes, "G7: the committed bytes are kept aside")(
      Files.readAllBytes(revoked(r)).toVector
    )
    assert(openSource(r).isLeft)
    assert(r.detail.contains("publication was revoked"), r.detail)
  }

  test("G3: a gate refusal after the commit revokes before returning, keeping every byte") {
    val (r, capture) = afterCommit("g3-gate") { dir =>
      val part = PipelineTestSupport
        .regularFiles(dir.resolve(SourceJobNames.Normalize).resolve("output").resolve("works"))
        .find(_.getFileName.toString.startsWith("part-"))
        .get
      Files.write(part, Files.readAllBytes(part) ++ utf8("x"))
      ()
    }
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(3)(r.outcome.exitCode)
    assert(r.detail.contains("did not pass the source gate: WRONG_SIZE"), r.detail)
    assertRevoked(r, capture)
    assert(outcomeText(r).contains("\"sourceRunCompletion\":\"REVOKED\""))
  }

  test("G3: an outcome file that cannot be written after the commit revokes, and says so") {
    val (r, capture) = afterCommit("g3-outcome") { dir =>
      Files.createDirectories(dir.resolve(SourcePipeline.RunOutcomeFile))
      ()
    }
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.detail.contains("could not be written after the commit"), r.detail)
    assert(r.detail.contains("run-outcome.json could not be written"), r.detail)
    assertRevoked(r, capture)
  }

  test("G3 and G8: an exception after the commit is caught, and revokes") {
    val (r, capture) = afterCommit("g3-throw") { _ =>
      throw new IllegalStateException("on purpose")
    }
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.detail.contains("IllegalStateException"), r.detail)
    assertRevoked(r, capture)
  }

  test(
    "G3: a breach after the commit, seen by the driver's last sample, is BOUND_EXCEEDED and revoked"
  ) {
    val limit = 8L * 1024 * 1024
    val (r, capture) = afterCommit("g3-breach", testBounds.copy(maxWorkDirBytes = limit)) { dir =>
      Files.write(dir.resolve("big.bin"), new Array[Byte]((limit + 1).toInt))
      ()
    }
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assert(r.detail.contains("after the commit"), r.detail)
    assertRevoked(r, capture)
  }

  test(
    "G4: a revocation that cannot happen is reported, with the publication truthfully in place"
  ) {
    val (r, _) = afterCommit("g4") { dir =>
      Files.write(dir.resolve(SourcePublicationLayout.RevokedFile), utf8("occupied"))
      throw new IllegalStateException("after the commit, on purpose")
    }
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(SourcePipeline.RevocationFailedState)(r.sourceRunCompletion)
    assert(r.sourcePublished, "the commit is still in place and accepted")
    assert(r.detail.contains("revocation failed"), r.detail)
    assert(Files.exists(committed(r)))
    assertResult("occupied", "an existing revoked name is never replaced")(
      new String(Files.readAllBytes(revoked(r)), "UTF-8")
    )
    assert(openSource(r).isRight)
    assert(outcomeText(r).contains("\"sourcePublished\":true"))
  }

  private def beforeFinalSample(label: String)(fault: Path => Unit): SourceRunResult =
    runBytes(label, input, seams = SourceSeams.production.copy(beforeFinalSample = fault))

  test("G6: a valid completion this run did not commit is reported as accepted by the gate") {
    val r = beforeFinalSample("g6-valid") { dir =>
      Files.copy(
        dir.resolve(SourcePublicationLayout.StagedFile),
        dir.resolve(SourcePublicationLayout.CompletionFile)
      )
      ()
    }
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(SourcePipeline.StagedState)(r.sourceRunCompletion)
    assert(r.sourcePublished, "the gate accepts the foreign completion, and the result says so")
    assert(r.detail.contains("that this run did not commit is present"), r.detail)
    assert(r.detail.contains("the source gate accepts it"), r.detail)
    assert(openSource(r).isRight)
  }

  test("G6: an invalid completion this run did not commit is reported as refused by the gate") {
    val r = beforeFinalSample("g6-invalid") { dir =>
      Files.write(dir.resolve(SourcePublicationLayout.CompletionFile), utf8("{}"))
      ()
    }
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(!r.sourcePublished)
    assert(r.detail.contains("the source gate refuses it"), r.detail)
    assert(Files.exists(r.runDir.resolve(SourcePublicationLayout.StagedFile)))
  }

  test("G8: an exception from the job control becomes a FAILED result, never a throw") {
    val seams = SourceSeams.production.copy(control =
      (job: Job) =>
        new HadoopJobControl(job) {
          override def succeeded: Boolean = throw new IllegalStateException("control failure")
        }
    )
    val r = runBytes("g8", input, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(SourcePipeline.NotStagedState)(r.sourceRunCompletion)
    assert(!r.sourcePublished)
    assert(openSource(r).isLeft)
  }

  test("G10: a J02 task failure leaves nothing that the gate accepts") {
    val seams = SourceSeams.production.copy(customize =
      (_: String, job: Job) => job.setMapperClass(classOf[ThrowingSourceMapper])
    )
    val r = runBytes("g10-map", input, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(SourcePipeline.NotStagedState)(r.sourceRunCompletion)
    assert(!Files.exists(committed(r)))
    assert(openSource(r).isLeft)
  }

  test("G10: a failed run keeps its physical part files, and the gate refuses them") {
    val seams = SourceSeams.production.copy(customize = (_: String, job: Job) => {
      job.setReducerClass(classOf[FailingAfterWriteSourceReducer])
      job.setNumReduceTasks(1)
    })
    val r = runBytes("g10-reduce", input, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(!Files.exists(committed(r)))
    assert(openSource(r).isLeft)
    assert(
      PublicationGate
        .open(
          PipelineTestSupport.localFileSystem,
          PipelineTestSupport.hadoopPath(outputDir(r)),
          SourceJobNames.Normalize,
          r.runId,
          DblpTestSupport.snapshot
        )
        .isLeft
    )
  }

  test("control: a successful run commits, reports COMMITTED, and publishes") {
    val r = runBytes("control", input)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assert(r.sourcePublished)
    assert(Files.exists(committed(r)))
    assert(!Files.exists(revoked(r)))
    assert(openSource(r).isRight)
  }
}
