package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scala.util.Try

import org.apache.hadoop.mapreduce.Job
import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.*
import PipelineTestSupport.*

// F6: every unsuccessful path after the run-completion commit withdraws the publication before
// DblpPipeline.run returns, and the result says only what a check shows. Each fault is placed in
// J08's `succeeded`, the driver's last call before its final job check, so it bites after the
// commit. No sleep and no race.
class PostCommitWithdrawalSpec extends AnyFunSuite {

  private val revokedName = "_" + PublicationLayout.RunCompletionFile + ".revoked"

  private final case class Faulted(
      result: Either[Throwable, PipelineResult],
      runDir: Path,
      aside: Path,
      parameters: PipelineParams
  ) {
    def run: PipelineResult = result.fold(e => throw new AssertionError("run threw", e), identity)
    def file(name: String): Path = runDir.resolve(name)
    def freshPairs =
      PublicationGate.openPairs(localFileSystem, hadoopPath(runDir), parameters.runId, snapshot)
    def j01Manifest: Path =
      runDir
        .resolve(JobNames.Extract)
        .resolve(PublicationLayout.OutputDirName)
        .resolve(PublicationLayout.JobCompletionFile)
    def restoreJ01(): Unit = Files.move(aside.resolve("j01-manifest"), j01Manifest)
    def outcome: String =
      new String(Files.readAllBytes(file(DblpPipeline.RunOutcomeFile)), StandardCharsets.UTF_8)
  }

  private def faulted(label: String)(place: (Path, Path) => Unit): Faulted = {
    val root = freshRoot(label)
    val input = writeInput(
      root,
      "input.xml",
      utf8(doc(inproceedings("p/1", "<author>A</author><author>B</author><title>T</title>")))
    )
    val parameters = params(root, input)
    val runDir = parameters.runRoot
      .resolve("snapshot=" + parameters.snapshot)
      .resolve("run=" + parameters.runId.value)
    val aside = Files.createDirectories(root.resolve("aside"))
    val seams = PipelineSeams.production.copy(control =
      (job: Job) =>
        new HadoopJobControl(job) {
          private var placed = false
          override def succeeded: Boolean = {
            val ok = super.succeeded
            if (ok && !placed && job.getJobName == JobNames.Pairs) {
              placed = true
              place(runDir, aside)
            }
            ok
          }
        }
    )
    Faulted(Try(DblpPipeline.run(parameters, seams)).toEither, runDir, aside, parameters)
  }

  // Moves J01's job completion aside, so the driver's own post-commit gate check refuses.
  private def moveJ01(runDir: Path, aside: Path): Unit =
    Files.move(
      runDir
        .resolve(JobNames.Extract)
        .resolve(PublicationLayout.OutputDirName)
        .resolve(PublicationLayout.JobCompletionFile),
      aside.resolve("j01-manifest")
    )

  test("a gate refusal after the commit revokes before returning, keeping every byte") {
    val f = faulted("gate-after-commit")(moveJ01)
    val r = f.run
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(3)(r.outcome.exitCode)
    assertResult(DblpPipeline.RevokedState)(r.runCompletion)
    assert(!r.pairsPublished)
    assert(r.detail.contains("publication was revoked"), r.detail)
    assert(!Files.exists(f.file(PublicationLayout.RunCompletionFile)))
    val revoked = new String(Files.readAllBytes(f.file(revokedName)), StandardCharsets.UTF_8)
    assert(RunCompletionCodec.parse(revoked).exists(_.runId == f.parameters.runId.value))
    assert(f.outcome.contains("\"runCompletion\":\"REVOKED\""), f.outcome)
    assert(f.outcome.contains("\"pairsPublished\":false"), f.outcome)
    f.restoreJ01()
    assertResult(Some(PublicationRefusal.MissingRunCompletion))(
      f.freshPairs.left.toOption.map(_.reason)
    )
  }

  test("an exception writing run-outcome.json after the commit is caught, and revokes") {
    val f = faulted("outcome-write") { (runDir, _) =>
      Files.createDirectories(runDir.resolve(DblpPipeline.RunOutcomeFile).resolve("blocker"))
    }
    assert(f.result.isRight, f.result)
    val r = f.run
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.outcome.exitCode != 0)
    assertResult(DblpPipeline.RevokedState)(r.runCompletion)
    assert(!r.pairsPublished)
    assert(r.detail.contains("run-outcome.json could not be written after the commit"), r.detail)
    assert(r.detail.contains("could not be written: IOException"), r.detail)
    assert(Files.isDirectory(f.file(DblpPipeline.RunOutcomeFile)), "the blocker is untouched")
    assert(
      !Files.exists(f.file("_" + DblpPipeline.RunOutcomeFile + ".tmp")),
      "no outcome text was stranded under the temporary name"
    )
    assert(Files.isRegularFile(f.file(revokedName)))
    assert(f.freshPairs.isLeft)
  }

  test("a revocation that cannot happen is reported, with the publication truthfully in place") {
    val blocker = "an existing file the driver must not replace"
    val f = faulted("revocation-blocked") { (runDir, aside) =>
      moveJ01(runDir, aside)
      Files.write(runDir.resolve(revokedName), utf8(blocker))
    }
    val r = f.run
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assert(r.outcome.exitCode != 0)
    assertResult(DblpPipeline.RevocationFailedState)(r.runCompletion)
    assert(r.pairsPublished, "the commit is still in place, so the result must not deny it")
    assert(r.detail.contains("revocation failed"), r.detail)
    assert(Files.isRegularFile(f.file(PublicationLayout.RunCompletionFile)))
    assertResult(blocker, "the existing revoked name was not overwritten")(
      new String(Files.readAllBytes(f.file(revokedName)), StandardCharsets.UTF_8)
    )
    assert(f.outcome.contains("\"runCompletion\":\"REVOCATION_FAILED\""), f.outcome)
    assert(f.outcome.contains("\"pairsPublished\":true"), f.outcome)
    f.restoreJ01()
    assert(f.freshPairs.isRight, "what the result reported is what the gate now observes")
  }

  test(
    "a failure before any commit with an unwritable outcome returns, and claims no publication"
  ) {
    val root = freshRoot("no-commit-outcome")
    val input = writeInput(root, "input.xml", utf8(doc(inproceedings("p/1"))))
    val parameters = params(root, input)
    val runDir = parameters.runRoot
      .resolve("snapshot=" + parameters.snapshot)
      .resolve("run=" + parameters.runId.value)
    val seams = PipelineSeams.production.copy(customize =
      (name, job) =>
        if (name == JobNames.Extract) {
          job.setMapperClass(classOf[ThrowingExtractMapper])
          Files.createDirectories(runDir.resolve(DblpPipeline.RunOutcomeFile).resolve("blocker"))
        }
    )
    val result = Try(DblpPipeline.run(parameters, seams)).toEither
    assert(result.isRight, result)
    val r = result.toOption.get
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(DblpPipeline.NotStagedState)(r.runCompletion)
    assert(!r.pairsPublished)
    assert(r.detail.contains("run-outcome.json could not be written"), r.detail)
  }

  // F7 (the source protocol's G6): a run-completion.json that this run did not commit, placed at
  // the final name before the commit. The commit refuses to replace it, and the result reports what
  // the pair gate does with the foreign file. The seam places it after the staging, with no race.
  private val stagedName = "_" + PublicationLayout.RunCompletionFile + ".tmp"

  private def foreignBeforeCommit(label: String)(place: Path => Unit): PipelineResult =
    runDocument(
      label,
      doc(inproceedings("p/1", "<author>A</author><author>B</author><title>T</title>")),
      seams = PipelineSeams.production.copy(beforeFinalSample = place)
    )

  private def pairsOf(r: PipelineResult) =
    PublicationGate.openPairs(localFileSystem, hadoopPath(r.runDir), r.runId, snapshot)

  test("F7: a valid run completion this run did not commit is reported as accepted by the gate") {
    val r = foreignBeforeCommit("f7-valid") { dir =>
      Files.copy(dir.resolve(stagedName), dir.resolve(PublicationLayout.RunCompletionFile))
      ()
    }
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(DblpPipeline.StagedState)(r.runCompletion)
    assert(r.pairsPublished, "the gate accepts the foreign completion, and the result says so")
    assert(r.detail.contains("a run-completion.json that this run did not commit"), r.detail)
    assert(r.detail.contains("the pair gate accepts it"), r.detail)
    assert(pairsOf(r).isRight)
    assert(Files.exists(r.runDir.resolve(stagedName)), "nothing is deleted")
    assert(!Files.exists(r.runDir.resolve(revokedName)), "a foreign file is never withdrawn")
    val outcome =
      new String(Files.readAllBytes(r.runDir.resolve(DblpPipeline.RunOutcomeFile)), "UTF-8")
    assert(outcome.contains("\"pairsPublished\":true"), outcome)
  }

  test("F7: an invalid run completion this run did not commit is reported as refused by the gate") {
    val r = foreignBeforeCommit("f7-invalid") { dir =>
      Files.write(dir.resolve(PublicationLayout.RunCompletionFile), utf8("{}"))
      ()
    }
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(DblpPipeline.StagedState)(r.runCompletion)
    assert(!r.pairsPublished)
    assert(r.detail.contains("the pair gate refuses it"), r.detail)
    assert(pairsOf(r).isLeft)
    assertResult("{}")(
      new String(Files.readAllBytes(r.runDir.resolve(PublicationLayout.RunCompletionFile)), "UTF-8")
    )
    assert(Files.exists(r.runDir.resolve(stagedName)))
  }

  test("control: a successful run commits, reports COMMITTED, and publishes as before") {
    val f = faulted("control")((_, _) => ())
    val r = f.run
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(DblpPipeline.CommittedState)(r.runCompletion)
    assert(r.pairsPublished)
    assert(f.freshPairs.isRight)
    assert(!Files.exists(f.file(revokedName)))
    assert(f.outcome.contains("\"runCompletion\":\"COMMITTED\""), f.outcome)
  }

  test("writeAtomically refuses an existing target before writing anything") {
    val root = Files.createDirectories(freshRoot("write-atomic"))
    Files.write(root.resolve("target.json"), utf8("old"))
    val fs = PublicationIo.raw(localFileSystem)
    assertThrows[java.io.IOException](
      PublicationIo.writeAtomically(fs, hadoopPath(root.resolve("target.json")), "new")
    )
    assertResult("old")(
      new String(Files.readAllBytes(root.resolve("target.json")), StandardCharsets.UTF_8)
    )
    assert(!Files.exists(root.resolve("_target.json.tmp")))
  }
}
