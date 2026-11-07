package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scala.concurrent.duration._
import scala.util.Try

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.RunId
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

/** The F6 faults. Each is placed by `PostCommitFaultControl`, never by timing. */
enum PostCommitFault(val wire: String) {

  /** J01's job completion moved out of the run, so the driver's own post-commit gate check refuses.
    * A J01 part file is not enough: the gate does not re-verify part files of J01.
    */
  case GateAfterCommit extends PostCommitFault("gate-after-commit")

  /** A non-empty directory where run-outcome.json must be written. */
  case OutcomeWrite extends PostCommitFault("outcome-write")

  /** The gate fault, plus a non-empty directory at the revocation name, so a rename there fails. */
  case RevocationBlocked extends PostCommitFault("revocation-blocked")

  /** The same machinery, with nothing injected. */
  case NoFault extends PostCommitFault("no-fault")
}

/** Wraps J08's control. On the first `succeeded` call that reports success, the driver's last call
  * into J08 before its final job check, it records every output file with its SHA-256, then places
  * its fault. Nothing between that call and the run-completion commit reads J01's files or writes
  * run-outcome.json, so each fault first bites after the commit. `removeFault` undoes the fault by
  * moving the moved file back, or the blocker aside, and deletes nothing.
  *
  * Mechanism assumptions: the process is not root, so a non-empty directory cannot be replaced by a
  * rename; and the driver writes run-outcome.json and revokes by renaming within the run directory,
  * the names read from run-outcome.json and the 4B2 repair reports.
  */
final class PostCommitFaultControl(
    inner: JobControl,
    runDir: Path,
    aside: Path,
    fault: PostCommitFault
) extends JobControl {
  @volatile var injected = false
  @volatile var outputsAtInjection: Map[String, String] = Map.empty
  @volatile var movedPart: Option[(Path, Path)] = None
  @volatile var placed: Vector[String] = Vector.empty

  def submit(): Unit = inner.submit()
  def isComplete: Boolean = inner.isComplete
  def kill(): Unit = inner.kill()
  def jobId: String = inner.jobId
  def finalState: String = inner.finalState
  def counters: Map[String, Map[String, Long]] = inner.counters

  def succeeded: Boolean = {
    val ok = inner.succeeded
    if (ok && !injected) {
      injected = true
      inject()
    }
    ok
  }

  private def inject(): Unit = {
    outputsAtInjection = PostCommitFaultControl.outputDigests(runDir)
    // J01's job completion, which a fresh openPairs re-verifies (measured by the probe test below:
    // without it, COMPLETION_MISMATCH) and nothing between this call and the commit reads.
    def moveJ01Part(): Unit = {
      val part =
        PostCommitFaultControl.j01Output(runDir).resolve(PublicationLayout.JobCompletionFile)
      val target = Files.createDirectories(aside).resolve("moved-" + part.getFileName.toString)
      Files.move(part, target)
      movedPart = Some(part -> target)
      placed :+= "moved " + runDir.relativize(part)
    }
    def blockDirectory(name: String): Unit = {
      Files.createDirectories(runDir.resolve(name).resolve("adversarial-blocker"))
      placed :+= "directory at " + name
    }
    fault match {
      case PostCommitFault.GateAfterCommit   => moveJ01Part()
      case PostCommitFault.OutcomeWrite      => blockDirectory(DblpPipeline.RunOutcomeFile)
      case PostCommitFault.RevocationBlocked =>
        moveJ01Part()
        blockDirectory(PostCommitFaultControl.RevokedName)
      case PostCommitFault.NoFault => ()
    }
  }

  /** Undoes the fault without deleting a byte. The revocation blocker stays: it is part of the
    * state case 3 reports on, and it does not affect the gate.
    */
  def removeFault(): Vector[String] = {
    val done = Vector.newBuilder[String]
    movedPart.foreach { case (original, moved) =>
      Files.move(moved, original)
      done += "restored " + runDir.relativize(original)
    }
    movedPart = None
    if (fault == PostCommitFault.OutcomeWrite) {
      val blocker = runDir.resolve(DblpPipeline.RunOutcomeFile)
      if (Files.isDirectory(blocker)) {
        val target = Files.createDirectories(aside).resolve("run-outcome-blocker")
        Files.move(blocker, target)
        done += "moved the run-outcome.json blocker aside"
      }
    }
    done.result()
  }
}

object PostCommitFaultControl {
  val RevokedName = "_run-completion.json.revoked"

  def j01Output(runDir: Path): Path =
    runDir.resolve(JobNames.Extract).resolve(PublicationLayout.OutputDirName)

  /** Every file under the three jobs' output directories, relative to the run, with its SHA-256. */
  def outputDigests(runDir: Path): Map[String, String] =
    Vector(JobNames.Extract, JobNames.Team, JobNames.Pairs).flatMap { job =>
      regularFiles(runDir.resolve(job).resolve(PublicationLayout.OutputDirName)).map { f =>
        runDir.relativize(f).toString -> sha256Hex(Files.readAllBytes(f))
      }
    }.toMap

  def seams(
      runDir: Path,
      aside: Path,
      fault: PostCommitFault,
      sink: PostCommitFaultControl => Unit
  ): PipelineSeams =
    AdversarialSeams.forJob(
      JobNames.Pairs,
      control = inner => {
        val c = new PostCommitFaultControl(inner, runDir, aside, fault)
        sink(c)
        c
      }
    )
}

// F6, deterministic fault injection after the run completion is committed.
//
// Specification: amendment 4 and design section 7 (a consumer accepts pairs only from a run that
// succeeded with a finalized completion), design section 8 (only SUCCEEDED exits 0), and the
// human order ext/f6/00: after an unsuccessful post-commit path, a fresh openPairs must still
// reject the run once the injected fault is removed; outcome-writing exceptions must not bypass
// revocation; a revocation failure is reported explicitly, never as a successful revocation or
// rejection without evidence; nothing is deleted.
//
// Each case runs in process, to see the returned result and any leaked exception, and again in a
// child JVM, to see the exit code a parent observes. No sleep and no race: see
// PostCommitFaultControl.
class DblpPostCommitFailureAdversarialSpec extends AnyFunSuite {

  private val doc = document(
    inproceedings("f6/1", Seq("Six One", "Six Two", "Six Three"), "Post Commit One"),
    inproceedings("f6/2", Seq("Six Four", "Six Five"), "Post Commit Two")
  )

  private final case class InProcess(
      root: Path,
      runDir: Path,
      runId: RunId,
      result: Either[Throwable, PipelineResult],
      control: PostCommitFaultControl,
      removed: Vector[String]
  )

  private def inProcess(fault: PostCommitFault): InProcess = {
    val (root, input) = stage("f6-" + fault.wire, "input.xml", doc)
    val params = paramsFor(root, input)
    val runDir =
      root
        .resolve("runs")
        .resolve("snapshot=" + params.snapshot)
        .resolve("run=" + params.runId.value)
    var control: PostCommitFaultControl = null
    val seams = PostCommitFaultControl.seams(runDir, root.resolve("aside"), fault, c => control = c)
    val result = Try(DblpPipeline.run(params, seams)).toEither
    val removed = Option(control).map(_.removeFault()).getOrElse(Vector.empty)
    InProcess(root, runDir, params.runId, result, control, removed)
  }

  private final case class InChild(
      exit: Option[Int],
      printedExit: Option[String],
      gate: String,
      stdout: String
  )

  private def inChild(fault: PostCommitFault): InChild = {
    val (root, input) = stage("f6-child-" + fault.wire, "input.xml", doc)
    val runRoot = root.resolve("runs")
    val runId = freshRunId()
    val runDir = LocalRunSupervisor.runDirOf(runRoot, Snapshot, runId.value)
    val logs = root.resolve("logs")
    val aside = root.resolve("aside")
    val run = LocalRunSupervisor.supervise(
      "scholarchain.adversarial.hadoop.AdversarialPipelineChild",
      Vector("f6-" + fault.wire, input.toString, runRoot.toString, runId.value, aside.toString),
      runDir.resolve(DblpPipeline.JvmTmpDirName),
      logs,
      SupervisorLimits(180.seconds, 10.seconds)
    )
    assertResult(Termination.CleanExit)(run.termination)
    // The parent removes the child's fault the same way, then asks a fresh gate.
    regularFiles(aside).filter(_.getFileName.toString.startsWith("moved-")).foreach { m =>
      Files.move(
        m,
        PostCommitFaultControl
          .j01Output(runDir)
          .resolve(m.getFileName.toString.stripPrefix("moved-"))
      )
    }
    val outcomeBlocker = runDir.resolve(DblpPipeline.RunOutcomeFile)
    if (fault == PostCommitFault.OutcomeWrite && Files.isDirectory(outcomeBlocker))
      Files.move(outcomeBlocker, Files.createDirectories(aside).resolve("run-outcome-blocker"))
    val gate = PublicationGate.openPairs(localFs, hadoopPath(runDir), runId, Snapshot)
    val stdout = fileText(logs.resolve("child.stdout.txt"))
    val printed = stdout.linesIterator.collectFirst {
      case l if l.startsWith("exitCode=") => l.drop(9)
    }
    InChild(run.exitCode, printed, gate.fold(_.reason.wire, _ => "ACCEPTED"), stdout)
  }

  /** The run-completion files of a run under any name, with their sizes and hashes. A run
    * completion is a JSON file whose runId is this run's and whose schemaVersion names it.
    */
  private def completionFiles(runDir: Path, runId: RunId): Vector[(String, Long, String)] =
    regularFiles(runDir)
      .filterNot(_.startsWith(runDir.resolve(LocalJobConfig.ScratchDirName)))
      .flatMap { f =>
        val bytes = Files.readAllBytes(f)
        val text = new String(bytes, StandardCharsets.UTF_8)
        val isCompletion = text.contains("\"run-completion-v1\"") && text.contains(runId.value)
        if (isCompletion)
          Some((runDir.relativize(f).toString, bytes.length.toLong, sha256Hex(bytes)))
        else None
      }
      .sortBy(_._1)

  private def gates(r: InProcess) = {
    val pairs = PublicationGate.openPairs(localFs, hadoopPath(r.runDir), r.runId, Snapshot)
    val j08 = PublicationGate.open(
      localFs,
      PublicationLayout.outputOf(hadoopPath(r.runDir), JobNames.Pairs),
      JobNames.Pairs,
      r.runId,
      Snapshot
    )
    (pairs, j08)
  }

  private def outcomeJson(r: InProcess): Option[Map[String, scholarchain.domain.WireValue]] = {
    val f = r.runDir.resolve(DblpPipeline.RunOutcomeFile)
    if (Files.isRegularFile(f)) Some(jsonFile(f)) else None
  }

  private def record(label: String, r: InProcess, c: InChild): Unit = {
    val (pairs, j08) = gates(r)
    val now = PostCommitFaultControl.outputDigests(r.runDir)
    val changed = r.control.outputsAtInjection.collect {
      case (rel, sha) if !now.get(rel).contains(sha) => rel
    }
    measure(
      s"f6 case=$label placed=${r.control.placed} removed=${r.removed} " +
        s"result=${r.result.fold(
            e => "THREW " + e.getClass.getSimpleName + ": " + e.getMessage,
            x =>
              s"${x.outcome.wire} exit=${x.outcome.exitCode} pairsPublished=${x.pairsPublished} detail=${x.detail}"
          )} " +
        s"runCompletionState=${outcomeJson(r).flatMap(str(_, "runCompletion"))} " +
        s"completionFiles=${completionFiles(r.runDir, r.runId)} " +
        s"outputsAtInjection=${r.control.outputsAtInjection.size} changedOrMissing=$changed " +
        s"freshOpenPairs=${pairs.fold(_.reason.wire, _ => "ACCEPTED")} freshOpenJ08=${j08.fold(_.reason.wire, _ => "ACCEPTED")} " +
        s"child.exit=${c.exit} child.printedExit=${c.printedExit} child.freshOpenPairs=${c.gate}"
    )
  }

  /** Requirements shared by the two failure cases, judged together so one does not hide another. */
  private def failureProblems(r: InProcess, c: InChild): Vector[String] = {
    val p = Vector.newBuilder[String]
    if (!r.control.injected) p += "the fault was never placed"
    r.result match {
      case Left(e)  => p += s"DblpPipeline.run leaked ${e.getClass.getSimpleName}: ${e.getMessage}"
      case Right(x) =>
        if (x.outcome == RunOutcome.Succeeded) p += "the run reported SUCCEEDED"
        if (x.outcome.exitCode == 0) p += "the returned exit code is 0"
        if (x.pairsPublished) p += "pairsPublished is true"
    }
    if (!c.exit.exists(_ != 0)) p += s"the child exited ${c.exit}"
    if (c.printedExit.isEmpty) p += "the child's driver never returned a result"
    if (c.printedExit.nonEmpty && c.printedExit != c.exit.map(_.toString))
      p += s"the child exited ${c.exit}, not the printed ${c.printedExit}"
    val (pairs, j08) = gates(r)
    if (pairs.isRight) p += "after the fault was removed, a fresh openPairs accepted the pairs"
    if (j08.isRight) p += "after the fault was removed, a fresh open on J08 accepted the pairs"
    if (c.gate == "ACCEPTED")
      p += "after the child's fault was removed, a fresh openPairs accepted its pairs"
    // Every byte is retained: each output file seen at injection, and the committed completion.
    val now = PostCommitFaultControl.outputDigests(r.runDir)
    r.control.outputsAtInjection.foreach { case (rel, sha) =>
      if (!now.get(rel).contains(sha)) p += s"output changed or missing: $rel"
    }
    if (
      !Files.isRegularFile(
        r.runDir
          .resolve(JobNames.Pairs)
          .resolve(PublicationLayout.OutputDirName)
          .resolve(PublicationLayout.JobCompletionFile)
      )
    ) p += "J08's job completion is missing"
    if (!completionFiles(r.runDir, r.runId).exists(_._1 != "_run-completion.json.tmp"))
      p += "no committed run-completion bytes remain under any name"
    p.result()
  }

  test(
    "measured only: which artifacts a fresh openPairs re-verifies, on copies of a finished run"
  ) {
    val r = inProcess(PostCommitFault.NoFault)
    val candidates = Vector(
      s"${JobNames.Extract}/output/job-completion.json",
      s"${JobNames.Extract}/output/_SUCCESS",
      s"${JobNames.Team}/output/job-completion.json",
      s"${JobNames.Team}/output/_SUCCESS",
      s"${JobNames.Pairs}/output/_SUCCESS"
    )
    candidates.foreach { rel =>
      val copy = freshWorkDir("f6-probe")
        .resolve("runs")
        .resolve("snapshot=" + Snapshot)
        .resolve("run=" + r.runId.value)
      // A file deleted under the run's hadoop-tmp during the copy is counted and left out (4J-0
      // G-3); every other read failure is rethrown.
      val vanishable = VanishTolerance.vanishableRootOf(r.runDir)
      regularFiles(r.runDir).foreach { f =>
        val fr = r.runDir.relativize(f).toString
        if (fr != rel) VanishTolerance.readTolerant(f, vanishable).foreach { bytes =>
          val o = copy.resolve(fr)
          Files.createDirectories(o.getParent)
          Files.write(o, bytes)
        }
      }
      val g = PublicationGate.openPairs(localFs, hadoopPath(copy), r.runId, Snapshot)
      measure(s"f6 probe without=$rel openPairs=${g.fold(_.reason.wire, _ => "ACCEPTED")}")
    }
  }

  test(
    "case 1: a transient gate failure after the commit leaves no acceptable pairs once removed"
  ) {
    val r = inProcess(PostCommitFault.GateAfterCommit)
    val c = inChild(PostCommitFault.GateAfterCommit)
    record("gate-after-commit", r, c)
    assertResult(Vector.empty)(failureProblems(r, c))
  }

  test("case 2: an exception writing run-outcome.json after the commit does not leak or publish") {
    val r = inProcess(PostCommitFault.OutcomeWrite)
    val c = inChild(PostCommitFault.OutcomeWrite)
    record("outcome-write", r, c)
    assertResult(Vector.empty)(failureProblems(r, c))
  }

  test(
    "case 3: a revocation that cannot happen is reported as such, and nothing claims rejection"
  ) {
    val r = inProcess(PostCommitFault.RevocationBlocked)
    val c = inChild(PostCommitFault.RevocationBlocked)
    record("revocation-blocked", r, c)
    val (pairs, j08) = gates(r)
    val problems = Vector.newBuilder[String]
    if (!r.control.injected) problems += "the fault was never placed"
    if (!c.exit.exists(_ != 0)) problems += s"the child exited ${c.exit}"
    r.result match {
      case Left(e)  => problems += s"DblpPipeline.run leaked ${e.getClass.getSimpleName}"
      case Right(x) =>
        if (x.outcome == RunOutcome.Succeeded) problems += "the run reported SUCCEEDED"
        if (x.outcome.exitCode == 0) problems += "the returned exit code is 0"
        // Never a claim of rejection without evidence: whatever the result says about the pairs
        // must be what a fresh gate observes.
        if (x.pairsPublished != pairs.isRight)
          problems += s"pairsPublished=${x.pairsPublished}, but a fresh openPairs ${
              if (pairs.isRight) "accepts" else "refuses"
            }"
        // Never a claim of revocation without evidence: the committed file still in place.
        val committed = Files.isRegularFile(r.runDir.resolve(PublicationLayout.RunCompletionFile))
        val state = outcomeJson(r).flatMap(str(_, "runCompletion"))
        if (committed && state.contains("REVOKED"))
          problems += "REVOKED reported while run-completion.json is in place"
        // The human order: a revocation failure is reported explicitly.
        if (
          committed && !(x.detail.toLowerCase
            .contains("revoc") || state.exists(_.contains("REVOC")))
        )
          problems += s"the revocation failure is not reported: detail=${x.detail} state=$state"
    }
    measure(
      s"f6 case=revocation-blocked freshOpenPairs=${pairs.fold(_.reason.wire, _ => "ACCEPTED")} " +
        s"freshOpenJ08=${j08.fold(_.reason.wire, _ => "ACCEPTED")}"
    )
    assertResult(Vector.empty)(problems.result())
  }

  test("case 4: control: the same machinery with no fault succeeds and its pairs are accepted") {
    val r = inProcess(PostCommitFault.NoFault)
    val c = inChild(PostCommitFault.NoFault)
    record("no-fault", r, c)
    assert(r.control.injected)
    val x = r.result.fold(e => fail("the control run threw", e), identity)
    assertResult(RunOutcome.Succeeded, x.detail)(x.outcome)
    assertResult(0)(x.outcome.exitCode)
    assert(x.pairsPublished)
    val (pairs, j08) = gates(r)
    assert(pairs.isRight && j08.isRight)
    assertResult(Some(0))(c.exit)
    assertResult("ACCEPTED")(c.gate)
  }
}
