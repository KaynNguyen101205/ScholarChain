package scholarchain.hadoop

import java.nio.file.{Files, Path}

import org.apache.hadoop.io.{NullWritable, Text}
import org.apache.hadoop.mapreduce.{Job, Reducer}
import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.utf8
import IdentifierTestSupport.*

/** A test throwable that `NonFatal` does not catch (10 N7). */
final class SimulatedFatalError extends LinkageError("simulated fatal error, on purpose")

// Writes real J04 lines, then fails, so a failed run holds physical part bytes.
class FailingAfterWriteJoinReducer extends ObservationJoinReducer {
  private var calls = 0

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Reducer[Text, Text, NullWritable, Text]#Context
  ): Unit = {
    super.reduce(key, values, context)
    calls += 1
    if (calls >= 3) throw new IllegalStateException("reducer failure on purpose")
  }
}

// The accepted guarantees, re-proved for the identifier run (04 §5, 08 §5, 10 N7): I-G3, I-G4,
// I-G6 to I-G8, I-G10, I-G12, I-G13, I-G16 and I-G17. Each fault sits at an exact protocol step
// through a seam: no sleep, no race. Upstream faults work on copies of SYNTHETIC upstream runs.
class IdentifierPostCommitWithdrawalSpec extends AnyFunSuite {

  private lazy val dblp = dblpRun(
    "pc-dblp",
    dblpWork("conf/p/1", Vector("A A" -> None), Vector("https://doi.org/10.5555/p1")),
    dblpWork("conf/p/2", Vector("B B" -> None), Vector("https://doi.org/10.5555/p1"))
  )

  private lazy val openAlex = sourceRun(
    "pc-openalex",
    openAlexWork("W1", Some("10.5555/p1"), Vector(("A A", Some("A1"), None)))
  )

  private def upstreams = Vector(upstream(dblp), upstream(openAlex))

  private final class Capture {
    @volatile var bytes: Vector[Byte] = Vector.empty
    def take(dir: Path): Unit =
      bytes = Files.readAllBytes(dir.resolve(IdentifierPublicationLayout.CompletionFile)).toVector
  }

  private def afterCommit(
      label: String,
      ups: Vector[UpstreamRun] = upstreams,
      bounds: IdentifierBounds = testBounds
  )(fault: Path => Unit): (IdentifierRunResult, Capture) = {
    val capture = new Capture
    val seams = IdentifierSeams.production.copy(afterCommit = (dir: Path) => {
      capture.take(dir)
      fault(dir)
    })
    (runIdentifier(label, ups, bounds, seams), capture)
  }

  private def assertRevoked(r: IdentifierRunResult, capture: Capture): Unit = {
    assertResult(IdentifierPipeline.RevokedState, r.detail)(r.identifierRunCompletion)
    assert(!r.identifierPublished)
    assert(!Files.exists(committed(r)))
    assertResult(capture.bytes, "I-G7: the committed bytes are kept aside")(
      Files.readAllBytes(revoked(r)).toVector
    )
    assert(openInRun(r).isLeft && openIdentifier(r).isLeft)
    assert(r.detail.contains("publication was revoked"), r.detail)
  }

  private def j03Part(dir: Path): Path =
    PipelineTestSupport
      .regularFiles(dir.resolve(IdentifierJobNames.Index).resolve("output").resolve("observations"))
      .find(_.getFileName.toString.startsWith("part-"))
      .get

  test("I-G3: an in-run gate refusal after the commit revokes, keeping every byte") {
    val (r, capture) = afterCommit("ig3-gate") { dir =>
      val part = j03Part(dir)
      Files.write(part, Files.readAllBytes(part) ++ utf8("x"))
      ()
    }
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.detail.contains("did not pass the identifier check: WRONG_SIZE"), r.detail)
    assertRevoked(r, capture)
    assert(outcomeText(r).contains("\"identifierRunCompletion\":\"REVOKED\""))
  }

  test("I-G3: an outcome file that cannot be written after the commit revokes, and says so") {
    val (r, capture) = afterCommit("ig3-outcome") { dir =>
      Files.createDirectories(dir.resolve(IdentifierPipeline.RunOutcomeFile))
      ()
    }
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.detail.contains("could not be written after the commit"), r.detail)
    assertRevoked(r, capture)
  }

  test("I-G3 and I-G8: an exception after the commit is caught, and revokes") {
    val (r, capture) = afterCommit("ig3-throw")(_ => throw new IllegalStateException("on purpose"))
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertRevoked(r, capture)
  }

  test("I-G3: a breach after the commit is BOUND_EXCEEDED and revoked") {
    val limit = 8L * 1024 * 1024
    val (r, capture) =
      afterCommit("ig3-breach", bounds = testBounds.copy(maxWorkDirBytes = limit)) { dir =>
        Files.write(dir.resolve("big.bin"), new Array[Byte]((limit + 1).toInt))
        ()
      }
    assertResult(RunOutcome.BoundExceeded, r.detail)(r.outcome)
    assert(r.detail.contains("after the commit"), r.detail)
    assertRevoked(r, capture)
  }

  test("I-G4 and I-G17: a failed revocation is reported, and the public gate still refuses") {
    val (r, _) = afterCommit("ig4") { dir =>
      Files.write(dir.resolve(IdentifierPublicationLayout.RevokedFile), utf8("occupied"))
      throw new IllegalStateException("after the commit, on purpose")
    }
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(IdentifierPipeline.RevocationFailedState)(r.identifierRunCompletion)
    assert(r.identifierPublished, "the commit is still in place")
    assert(r.detail.contains("revocation failed"), r.detail)
    assert(Files.exists(committed(r)))
    assertResult("occupied")(new String(Files.readAllBytes(revoked(r)), "UTF-8"))
    assert(openInRun(r).isRight, "the in-run check alone would accept the completion")
    assertResult(Left(PublicationRefusal.OutcomeNotSucceeded), "but the outcome says FAILED")(
      openIdentifier(r).left.map(_.reason)
    )
  }

  test("I-G17: a fatal error after the commit leaves no outcome, and the public gate refuses") {
    val seams =
      IdentifierSeams.production.copy(afterCommit = (_: Path) => throw new SimulatedFatalError)
    val root = PipelineTestSupport.freshRoot("ig17")
    val p = params(root, upstreams)
    intercept[SimulatedFatalError](IdentifierPipeline.run(p, seams))
    val runDir = p.runRoot.resolve("snapshot=" + p.snapshot).resolve("run=" + p.runId.value)
    assert(Files.exists(runDir.resolve(IdentifierPublicationLayout.CompletionFile)))
    assert(!Files.exists(runDir.resolve(IdentifierPipeline.RunOutcomeFile)))
    val fs = PipelineTestSupport.localFileSystem
    val dir = PipelineTestSupport.hadoopPath(runDir)
    assert(PublicationGate.openIdentifierInRun(fs, dir, p.runId, p.snapshot).isRight)
    assertResult(Left(PublicationRefusal.OutcomeNotSucceeded))(
      PublicationGate.openIdentifier(fs, dir, p.runId, p.snapshot).left.map(_.reason)
    )
    val next = runIdentifier("ig17-next", upstreams)
    assertResult(RunOutcome.Succeeded, "the JVM is still usable: " + next.detail)(next.outcome)
  }

  private def beforeFinalSample(label: String)(fault: Path => Unit): IdentifierRunResult =
    runIdentifier(
      label,
      upstreams,
      seams = IdentifierSeams.production.copy(beforeFinalSample = fault)
    )

  test("I-G6: a valid completion this run did not commit is reported with the check's answer") {
    val r = beforeFinalSample("ig6-valid") { dir =>
      Files.copy(
        dir.resolve(IdentifierPublicationLayout.StagedFile),
        dir.resolve(IdentifierPublicationLayout.CompletionFile)
      )
      ()
    }
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(IdentifierPipeline.StagedState)(r.identifierRunCompletion)
    assert(r.identifierPublished)
    assert(r.detail.contains("the identifier check accepts it"), r.detail)
    assert(openIdentifier(r).isLeft, "the public gate refuses: the outcome is FAILED")
  }

  test("I-G6: an invalid foreign completion is reported as refused") {
    val r = beforeFinalSample("ig6-invalid") { dir =>
      Files.write(dir.resolve(IdentifierPublicationLayout.CompletionFile), utf8("{}"))
      ()
    }
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(!r.identifierPublished)
    assert(r.detail.contains("the identifier check refuses it"), r.detail)
    assert(Files.exists(staged(r)))
  }

  test("I-G8: an exception from the job control becomes a FAILED result, never a throw") {
    val seams = IdentifierSeams.production.copy(control =
      (job: Job) =>
        new HadoopJobControl(job) {
          override def succeeded: Boolean = throw new IllegalStateException("control failure")
        }
    )
    val r = runIdentifier("ig8", upstreams, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(IdentifierPipeline.NotStagedState)(r.identifierRunCompletion)
    assert(openIdentifier(r).isLeft)
  }

  test("I-G10: a J04 failure after J03 was published leaves nothing a gate accepts") {
    val seams = IdentifierSeams.production.copy(customize =
      (name: String, job: Job) =>
        if (name == IdentifierJobNames.Join) {
          job.setReducerClass(classOf[FailingAfterWriteJoinReducer])
          job.setNumReduceTasks(1)
        }
    )
    val r = runIdentifier("ig10", upstreams, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(Files.exists(outputDir(r, IdentifierJobNames.Index).resolve("job-completion.json")))
    assert(!Files.exists(committed(r)))
    assert(openIdentifier(r).isLeft && openInRun(r).isLeft)
    val fs = PipelineTestSupport.localFileSystem
    IdentifierJobNames.All.foreach { job =>
      assertResult(Left(PublicationRefusal.IdentifierGateRequired))(
        PublicationGate
          .open(fs, PipelineTestSupport.hadoopPath(outputDir(r, job)), job, r.runId, label)
          .left
          .map(_.reason)
      )
    }
  }

  // ---- upstream faults ------------------------------------------------------------------------

  private def revokeDblp(dir: Path): Unit = {
    assert(
      PublicationWriter
        .revokeRunCompletion(
          PipelineTestSupport.localFileSystem,
          PipelineTestSupport.hadoopPath(dir)
        )
        .isDefined
    )
    ()
  }

  private def dblpCopy(name: String): (Path, Vector[UpstreamRun]) = {
    val copy = copyRun(dblp.runDir, name)
    (copy, Vector(upstream(dblp).copy(runDir = copy), upstream(openAlex)))
  }

  test("I-G12: an upstream revoked after J03 is FAILED UPSTREAM_CHANGED, with no commit") {
    val (copy, ups) = dblpCopy("ig12-index")
    val r = runIdentifier(
      "ig12-index-run",
      ups,
      seams = IdentifierSeams.production.copy(afterIndex = _ => revokeDblp(copy))
    )
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(IdentifierPipeline.UpstreamChanged))(r.failureReason)
    assertResult(IdentifierPipeline.NotStagedState)(r.identifierRunCompletion)
    assert(!Files.exists(outputDir(r, IdentifierJobNames.Index).resolve("job-completion.json")))
  }

  test("I-G12: an upstream changed before staging is FAILED UPSTREAM_CHANGED, with no commit") {
    val (copy, ups) = dblpCopy("ig12-stage")
    val seams = IdentifierSeams.production.copy(beforeStage = (_: Path) => {
      val f = copy.resolve("run-outcome.json")
      Files.write(f, Files.readAllBytes(f) ++ utf8(" "))
      ()
    })
    val r = runIdentifier("ig12-stage-run", ups, seams = seams)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(IdentifierPipeline.UpstreamChanged))(r.failureReason)
    assert(!Files.exists(committed(r)) && !Files.exists(staged(r)))
  }

  test("I-G16: an upstream revoked right after the commit makes the run REVOKED") {
    val (copy, ups) = dblpCopy("ig16")
    val (r, capture) = afterCommit("ig16-run", ups)(_ => revokeDblp(copy))
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.detail.contains("UPSTREAM_REFUSED"), r.detail)
    assertRevoked(r, capture)
  }

  test(
    "I-G16: with the revoked name occupied, it is REVOCATION_FAILED and still refused publicly"
  ) {
    val (copy, ups) = dblpCopy("ig16-occupied")
    val (r, _) = afterCommit("ig16-occupied-run", ups) { dir =>
      revokeDblp(copy)
      Files.write(dir.resolve(IdentifierPublicationLayout.RevokedFile), utf8("occupied"))
      ()
    }
    assertResult(IdentifierPipeline.RevocationFailedState, r.detail)(r.identifierRunCompletion)
    assert(r.identifierPublished)
    assert(openIdentifier(r).isLeft)
  }

  test("I-G13: an upstream withdrawn after a success makes the public gate refuse, fail closed") {
    val (copy, ups) = dblpCopy("ig13")
    val r = runIdentifier("ig13-run", ups)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    // Each snapshot waits until the run's local-runner cleanup is over (4J-0, E5).
    PipelineTestSupport.settledRun(r.runDir)
    val before =
      PipelineTestSupport.regularFiles(r.runDir).map(p => p -> Files.readAllBytes(p).toVector)
    assert(openIdentifier(r).isRight)
    revokeDblp(copy)
    val refused = openIdentifier(r).left.map(_.reason)
    assertResult(Left(PublicationRefusal.UpstreamRefused))(refused)
    PipelineTestSupport.settledRun(r.runDir)
    assertResult(before, "the identifier run's own files are untouched")(
      PipelineTestSupport.regularFiles(r.runDir).map(p => p -> Files.readAllBytes(p).toVector)
    )
    // L9: a deleted upstream is refused for good. The upstream is moved, not deleted.
    val (other, ups2) = dblpCopy("ig13-moved")
    val r2 = runIdentifier("ig13-moved-run", ups2)
    assertResult(RunOutcome.Succeeded, r2.detail)(r2.outcome)
    Files.move(other, other.resolveSibling("moved-away"))
    assertResult(Left(PublicationRefusal.UpstreamRefused))(openIdentifier(r2).left.map(_.reason))
  }

  test("I-G7: no upstream byte changes during a run") {
    // Each snapshot waits until the upstream run's local-runner cleanup is over (4J-0, E5).
    def snapshot(dir: Path) = {
      PipelineTestSupport.settledRun(dir)
      PipelineTestSupport.regularFiles(dir).map(p => p -> Files.readAllBytes(p).toVector)
    }
    val before = (snapshot(dblp.runDir), snapshot(openAlex.runDir))
    val r = runIdentifier("ig7", upstreams)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(before)((snapshot(dblp.runDir), snapshot(openAlex.runDir)))
  }
}
