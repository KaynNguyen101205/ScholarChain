package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path}

import scala.concurrent.duration.*

import org.apache.hadoop.mapreduce.Job
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{DecisionRunCompletion, WireJson, WireValue}

import DecisionChainFixture.*
import DecisionRunFixture.ok

// J10 outcomes after the run directory exists (work order 5A-HE-J10-3, review 711 F1; JOBS.md, J10
// "After the run directory exists"), each through the driver with the existing seams (`byteBound`,
// `control`, `encodeCompletion`, `candidateGate`, `afterJob`, `afterCommit`) over the SYNTHETIC
// chain: the four BOUND_EXCEEDED kinds that are not the line bound (with the exact boundary of the
// file-bytes comparison), TIMED_OUT and TIMED_OUT_KILL_UNCONFIRMED, COMPLETION_ENCODE_REFUSED,
// INVARIANT_MISMATCH, U3, REVOCATION_FAILED, F7 under STAGED_NOT_COMMITTED (both answers),
// RUN_DIRECTORY_CREATE_FAILED and RUN_PROTOCOL_FAILED. Each asserts the outcome, the code, the
// outcome file and what is or is not left on disk. Case directories are fresh below
// `DecisionChainFixture.Root`; nothing is deleted.
class DecisionRunOutcomesSpec extends AnyFunSuite {

  private def synthetic(p: DecisionRunParams, seams: DecisionSeams = DecisionSeams()) =
    DecisionPipeline.runWith(p, SyntheticScoringAcceptance, seams)

  private def exists(p: Path): Boolean = Files.exists(p, LinkOption.NOFOLLOW_LINKS)

  private val JobCompletionPath = "MatchDecisionJob/output/job-completion.json"
  private val OutputPath = "MatchDecisionJob/output"

  private def fields(file: Path): Map[String, WireValue] =
    WireJson
      .parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8))
      .toOption
      .collect { case WireValue.WObject(f) => f.toMap }
      .getOrElse(fail(file.toString + " is not a JSON object"))

  private def str(f: Map[String, WireValue], n: String): Option[String] =
    f.get(n).collect { case WireValue.WString(v) => v }

  private def num(f: Map[String, WireValue], n: String): Option[Long] =
    f.get(n).collect { case WireValue.WNumber(v) => v.toLong }

  // ---- the control of this spec: the sizes the bound cases rely on ------------------------------

  private lazy val control: DecisionRunResult = {
    val r = synthetic(params(caseDir("outcomes-control")))
    assert(r.outcome == RunOutcome.Succeeded, r.resultLine + " " + r.detail)
    r
  }

  private lazy val controlDcBytes: Array[Byte] =
    Files.readAllBytes(control.runDir.get.resolve(DecisionRunGate.CompletionName))

  private lazy val controlDc: DecisionRunCompletion =
    ok(DecisionRunCompletion.readBytes(controlDcBytes))

  /** M, the largest listed decision file; J, the job completion; D, the encoded Dc (bytes). */
  private lazy val sizes: (Long, Long, Long) = (
    controlDc.files.map(_.bytes).max,
    Files.size(control.runDir.get.resolve(JobCompletionPath)),
    controlDcBytes.length.toLong
  )

  /** The common checks of a run that stopped after its directory existed: the result, the outcome
    * file (written, with the same codes), the manifest, and the gate never binding it.
    */
  private def stopped(
      r: DecisionRunResult,
      outcome: RunOutcome,
      reason: String,
      state: String,
      published: Boolean
  ): Path = {
    withClue(r.resultLine + " " + r.detail) {
      assertResult(outcome)(r.outcome)
      assertResult(outcome.exitCode)(r.exitCode)
      assertResult(Some(reason))(r.failureReason)
      assertResult(None)(r.refusalCode)
      assertResult(Some(state))(r.decisionRunCompletion)
      assertResult(published)(r.decisionPublished)
      assert(r.outcomeWritten)
      assert(r.runDir.isDefined)
    }
    val runDir = r.runDir.get
    val o = fields(runDir.resolve(DecisionRunGate.OutcomeName))
    assertResult(DecisionRunOutcomeRule.Members.toSet)(o.keySet)
    assertResult(Some(outcome.wire))(str(o, "outcome"))
    assertResult(Some(outcome.exitCode.toLong))(num(o, "exitCode"))
    assertResult(Some(reason))(str(o, "failureReason"))
    assertResult(r.innerReason)(str(o, "innerReason"))
    assertResult(r.boundKind)(str(o, "boundKind"))
    assertResult(Some(state))(str(o, "decisionRunCompletion"))
    assertResult(Some(WireValue.WBool(published)))(o.get("decisionPublished"))
    assertResult(Some(WireValue.WBool(true)))(o.get("manifestWritten"))
    assert(exists(runDir.resolve(DecisionPipeline.RunManifestFile)))
    // A run that did not succeed is never bound: its outcome is not SUCCEEDED.
    assert(!DecisionRunGate.binds(DecisionRunGate.openDecisionRun(runDir), Rid, Snapshot))
    runDir
  }

  /** Nothing was staged: no staged, committed or revoked completion exists. */
  private def nothingStaged(runDir: Path): Unit =
    Vector(
      DecisionPipeline.StagedName,
      DecisionPipeline.CompletionName,
      DecisionPipeline.RevokedName
    ).foreach(n => assert(!exists(runDir.resolve(n)), n + " exists"))

  private def notStaged(r: DecisionRunResult, outcome: RunOutcome, reason: String): Path = {
    val runDir = stopped(r, outcome, reason, DblpPipeline.NotStagedState, published = false)
    nothingStaged(runDir)
    assertResult(None)(r.decisionRunCompletionSha256)
    runDir
  }

  private def bound(r: DecisionRunResult, kind: String): Path = {
    val runDir = notStaged(r, RunOutcome.BoundExceeded, DecisionPipeline.Failure.RunBound)
    assertResult(Some(kind), r.detail)(r.boundKind)
    runDir
  }

  // ---- the pre-staging bounds -------------------------------------------------------------------

  test("the fixture's sizes: the largest decision file is longer than the job completion and Dc") {
    val (m, j, d) = sizes
    // The bound cases below rely on this order (M > D > J): a byteBound of M - 1 can only stop at
    // the file bound, and M is above J and D, so a byteBound of M passes both of those.
    assert(m > d && d > j, sizes)
  }

  test("MAX_DECISION_FILE_BYTES: GB one byte under the largest listed file stops before staging") {
    val (m, _, _) = sizes
    val r = synthetic(params(caseDir("outcomes-file-under")), DecisionSeams(byteBound = m - 1L))
    val runDir = bound(r, DecisionPipeline.Bound.DecisionFile)
    val first = controlDc.files.find(_.bytes == m).get
    assert(r.detail.contains(first.path + " holds " + m + " bytes, above " + (m - 1L)), r.detail)
    // The job's files stay where it wrote them; nothing else is written.
    assert(exists(runDir.resolve(first.path)))
    assert(exists(runDir.resolve(JobCompletionPath)))
  }

  test("MAX_DECISION_FILE_BYTES accepts exactly its bound: GB equal to the largest file commits") {
    val (m, _, _) = sizes
    val r = synthetic(params(caseDir("outcomes-file-exact")), DecisionSeams(byteBound = m))
    withClue(r.resultLine + " " + r.detail) {
      assertResult(RunOutcome.Succeeded)(r.outcome)
      assertResult(None)(r.boundKind)
      assertResult(Some(DblpPipeline.CommittedState))(r.decisionRunCompletion)
      assert(r.decisionPublished && r.outcomeWritten)
    }
    val runDir = r.runDir.get
    assert(
      java.util.Arrays
        .equals(controlDcBytes, Files.readAllBytes(runDir.resolve(DecisionRunGate.CompletionName)))
    )
    assert(DecisionRunGate.binds(DecisionRunGate.openDecisionRun(runDir), Rid, Snapshot))
    // The manifest records the GB the run used.
    val manifest = fields(runDir.resolve(DecisionPipeline.RunManifestFile))
    val parameters = manifest
      .get("parameters")
      .collect { case WireValue.WObject(f) => f.toMap }
      .getOrElse(fail("no parameters"))
    assertResult(Some(m))(num(parameters, "decisionGateByteBound"))
  }

  test("MAX_JOB_COMPLETION_BYTES: a job completion above GB stops before staging") {
    val (m, _, _) = sizes
    // 200 empty part files below decisions/ (written after the job, before the job completion)
    // make the job completion list 200 more entries: it passes M, while every file stays within M.
    val extra = 200
    val seams = DecisionSeams(
      byteBound = m,
      afterJob = runDir =>
        (0 until extra).foreach(i =>
          Files.write(
            runDir.resolve(f"MatchDecisionJob/output/decisions/part-r-9$i%04d"),
            Array.emptyByteArray
          )
        )
    )
    val r = synthetic(params(caseDir("outcomes-job-completion")), seams)
    val runDir = bound(r, DecisionPipeline.Bound.JobCompletion)
    val written = Files.size(runDir.resolve(JobCompletionPath))
    assert(written > m, written)
    assert(
      r.detail.contains("job-completion.json holds " + written + " bytes, above " + m),
      r.detail
    )
  }

  /** The core encoder's Dc text, padded with spaces to `length` UTF-8 bytes. */
  private def padded(length: Long): DecisionRunCompletion => String = dc => {
    val text = DecisionRunCompletion.write(dc)
    text + " " * (length - text.getBytes(StandardCharsets.UTF_8).length).toInt
  }

  test("MAX_COMPLETION_BYTES: an encoded Dc above GB stops before staging") {
    val (m, _, _) = sizes
    val seams = DecisionSeams(byteBound = m, encodeCompletion = padded(m + 1L))
    val r = synthetic(params(caseDir("outcomes-completion")), seams)
    val runDir = bound(r, DecisionPipeline.Bound.Completion)
    assert(r.detail.contains("the encoded completion holds " + (m + 1L) + " bytes, above " + m))
    assert(exists(runDir.resolve(JobCompletionPath)))
  }

  test("MAX_COMPLETION_BYTES accepts exactly its bound: an encoded Dc of GB bytes is staged") {
    val (m, _, _) = sizes
    val seams = DecisionSeams(byteBound = m, encodeCompletion = padded(m))
    val r = synthetic(params(caseDir("outcomes-completion-exact")), seams)
    withClue(r.resultLine + " " + r.detail) {
      assertResult(None)(r.boundKind)
      assert(!r.decisionRunCompletion.contains(DblpPipeline.NotStagedState))
      assert(r.decisionRunCompletionSha256.isDefined)
    }
  }

  test("MAX_WORK_DIR_BYTES: a work directory above its bound stops the run before staging") {
    val dir = caseDir("outcomes-work-dir")
    val p = params(dir)
    val r = synthetic(p.copy(bounds = p.bounds.copy(maxWorkDirBytes = 1024L)))
    val runDir = bound(r, DecisionPipeline.Bound.WorkDir)
    val o = fields(runDir.resolve(DecisionRunGate.OutcomeName))
    assertResult(Some(1024L))(num(o, "maxWorkDirBytes"))
    val peak = num(o, "peakWorkDirBytes").get
    assert(peak > 1024L, peak)
    assertResult(Some(peak - 1024L))(num(o, "overshootBytes"))
  }

  // ---- the deadline ---------------------------------------------------------------------------

  /** A job that never completes by itself; `kill` is acknowledged when `acknowledge`. */
  private final class StuckControl(acknowledge: Boolean) extends JobControl {
    @volatile private var killed = false
    def submit(): Unit = ()
    def isComplete: Boolean = acknowledge && killed
    def succeeded: Boolean = false
    def kill(): Unit = killed = true
    def jobId: String = "job-stuck"
    def finalState: String = if (killed) "KILLED" else "RUNNING"
    def counters: Map[String, Map[String, Long]] = Map.empty
  }

  private def stuck(name: String, acknowledge: Boolean): DecisionRunResult = {
    val p = params(caseDir(name))
    val b = p.bounds.copy(deadline = 1.second, killGrace = 500.millis)
    synthetic(
      p.copy(bounds = b),
      DecisionSeams(control = (_: Job) => new StuckControl(acknowledge))
    )
  }

  test("TIMED_OUT: the deadline passes, the kill is acknowledged; nothing was staged") {
    val r = stuck("outcomes-timed-out", acknowledge = true)
    val runDir = notStaged(r, RunOutcome.TimedOut, DecisionPipeline.Failure.Deadline)
    assertResult(Vector(KillState.KillRequested, KillState.KillAcknowledged))(r.killStates)
    val o = fields(runDir.resolve(DecisionRunGate.OutcomeName))
    assertResult(
      Some(
        WireValue.WArray(
          Vector(WireValue.WString("KILL_REQUESTED"), WireValue.WString("KILL_ACKNOWLEDGED"))
        )
      )
    )(o.get("killStates"))
    // The job never ran: no output directory exists.
    assert(!exists(runDir.resolve(OutputPath)))
  }

  test("TIMED_OUT_KILL_UNCONFIRMED: no acknowledgement within killGrace; nothing was staged") {
    val r = stuck("outcomes-kill-unconfirmed", acknowledge = false)
    val runDir =
      notStaged(r, RunOutcome.TimedOutKillUnconfirmed, DecisionPipeline.Failure.Deadline)
    assertResult(Vector(KillState.KillRequested, KillState.KillUnconfirmed))(r.killStates)
    assert(!exists(runDir.resolve(OutputPath)))
  }

  // ---- failures before staging ------------------------------------------------------------------

  test("COMPLETION_ENCODE_REFUSED: the encoder throws; FAILED, nothing staged") {
    val seams = DecisionSeams(encodeCompletion = _ => throw new IllegalStateException("seam"))
    val r = synthetic(params(caseDir("outcomes-encode")), seams)
    val runDir = notStaged(r, RunOutcome.Failed, DecisionPipeline.Failure.CompletionEncodeRefused)
    assert(r.detail.contains("IllegalStateException"), r.detail)
    assert(exists(runDir.resolve(JobCompletionPath)))
  }

  test("INVARIANT_MISMATCH: a counter off by one fails the run before its job completion") {
    val seams = DecisionSeams(control =
      (job: Job) =>
        new HadoopJobControl(job) {
          override def counters: Map[String, Map[String, Long]] = {
            val c = super.counters
            val g = c(DecisionCounters.Group)
            val n = DecisionCounters.InputCandidates.name
            c.updated(DecisionCounters.Group, g.updated(n, g(n) + 1L))
          }
        }
    )
    val r = synthetic(params(caseDir("outcomes-invariant")), seams)
    val runDir = notStaged(r, RunOutcome.Failed, DecisionPipeline.Failure.InvariantMismatch)
    val n = candidates.size
    assert(
      r.detail.contains(s"INPUT_CANDIDATES = Cc candidates: expected $n, found ${n + 1}"),
      r.detail
    )
    // The job's decision files exist; the job completion, written after U2, does not.
    assert(exists(runDir.resolve(OutputPath).resolve("decisions")))
    assert(!exists(runDir.resolve(JobCompletionPath)))
  }

  /** The production candidate gate, with a changed completion SHA-256 from its `from`-th call. */
  private def changingGate(from: Int): DecisionSeams = {
    var calls = 0
    val production = DecisionSeams()
    DecisionSeams(candidateGate = (fs, dir, id, s) => {
      calls += 1
      production.candidateGate(fs, dir, id, s).map { r =>
        if (calls < from) r
        else
          CandidateGateResult(
            new CandidatePublished(r.published.jobs, r.published.completion, "sha256:" + "0" * 64),
            r.evidenceClass,
            r.outcomeText
          )
      }
    })
  }

  test("U3: a candidate run that changed before staging is FAILED UPSTREAM_CHANGED, NOT_STAGED") {
    val r = synthetic(params(caseDir("outcomes-u3")), changingGate(3))
    val runDir = notStaged(r, RunOutcome.Failed, DecisionPipeline.Failure.UpstreamChanged)
    assert(r.detail.startsWith("U3: "), r.detail)
    // U3 follows the job completion, which stays.
    assert(exists(runDir.resolve(JobCompletionPath)))
  }

  test("RUN_PROTOCOL_FAILED: an exception after the directory exists is settled, NOT_STAGED") {
    val seams = DecisionSeams(afterJob = _ => throw new IllegalStateException("afterJob seam"))
    val r = synthetic(params(caseDir("outcomes-protocol")), seams)
    val runDir = notStaged(r, RunOutcome.Failed, DecisionPipeline.Failure.RunProtocolFailed)
    assert(r.detail.contains("java.lang.IllegalStateException: afterJob seam"), r.detail)
    assert(!exists(runDir.resolve(JobCompletionPath)))
  }

  test("RUN_DIRECTORY_CREATE_FAILED: a run root that is a regular file; FAILED, no outcome") {
    val dir = caseDir("outcomes-create-failed")
    val p = params(dir)
    val content = "a regular file, not a directory\n".getBytes(StandardCharsets.UTF_8)
    Files.write(p.runRoot, content)
    val r = synthetic(p)
    withClue(r.resultLine + " " + r.detail) {
      assertResult(RunOutcome.Failed)(r.outcome)
      assertResult(Some(DecisionPipeline.Failure.RunDirectoryCreateFailed))(r.failureReason)
      assertResult(None)(r.refusalCode)
      assertResult(None)(r.runDir)
      assertResult(None)(r.decisionRunCompletion)
      assert(!r.decisionPublished && !r.outcomeWritten)
    }
    // Nothing was created: the run root is the same regular file, alone in the case directory.
    assert(Files.isRegularFile(p.runRoot, LinkOption.NOFOLLOW_LINKS))
    assert(java.util.Arrays.equals(content, Files.readAllBytes(p.runRoot)))
    val listed = Files.list(dir)
    try assertResult(Vector(p.runRoot))(listed.toArray.toVector)
    finally listed.close()
  }

  // ---- after staging: REVOCATION_FAILED and F7 under STAGED_NOT_COMMITTED -----------------------

  test("REVOCATION_FAILED: the in-run check refuses, and the withdrawal cannot rename") {
    val seams = DecisionSeams(afterCommit = runDir => {
      // A non-empty directory at the revoked name makes the withdrawal's rename fail.
      val revoked = runDir.resolve(DecisionPipeline.RevokedName)
      Files.createDirectory(revoked)
      Files.write(revoked.resolve("occupant"), Array[Byte](0x0a))
      val f = runDir.resolve(controlDc.files.head.path)
      Files.write(f, Files.readAllBytes(f) ++ "x\n".getBytes(StandardCharsets.UTF_8))
    })
    val r = synthetic(params(caseDir("outcomes-revocation-failed")), seams)
    val runDir = stopped(
      r,
      RunOutcome.Failed,
      DecisionPipeline.Failure.DecisionCheckRefused,
      DblpPipeline.RevocationFailedState,
      published = true
    )
    assertResult(Some(ResolutionRefusal.WrongSize.wire))(r.innerReason)
    assert(r.detail.contains("revocation failed: the completion is still committed"), r.detail)
    // The completion is still at its committed name, and the occupant is untouched.
    assert(exists(runDir.resolve(DecisionPipeline.CompletionName)))
    assert(Files.isDirectory(runDir.resolve(DecisionPipeline.RevokedName)))
    assert(exists(runDir.resolve(DecisionPipeline.RevokedName).resolve("occupant")))
    assert(!exists(runDir.resolve(DecisionPipeline.StagedName)))
  }

  /** A run that writes `foreign` at `decision-run-completion.json` after its job, so that its own
    * commit finds the name taken and the run stops with its completion staged.
    */
  private def stagedNotCommitted(name: String, foreign: Array[Byte]): (DecisionRunResult, Path) = {
    val seams = DecisionSeams(afterJob =
      runDir => Files.write(runDir.resolve(DecisionPipeline.CompletionName), foreign)
    )
    val r = synthetic(params(caseDir(name)), seams)
    (r, r.runDir.getOrElse(fail(r.resultLine + " " + r.detail)))
  }

  test("F7 under STAGED_NOT_COMMITTED: a foreign Dc equal to the staged bytes is accepted") {
    // This run's staged bytes equal the control's Dc (C1: another run root, the same bytes).
    val (r, runDir) = stagedNotCommitted("outcomes-f7-staged-accepted", controlDcBytes)
    stopped(
      r,
      RunOutcome.Failed,
      DecisionPipeline.Failure.RunProtocolFailed,
      DblpPipeline.StagedState,
      published = true
    )
    assert(r.detail.contains("refusing to replace"), r.detail)
    assert(r.detail.contains("with the staged SHA-256 accepts it"), r.detail)
    val staged = Files.readAllBytes(runDir.resolve(DecisionPipeline.StagedName))
    assert(java.util.Arrays.equals(controlDcBytes, staged))
    assertResult(Some(DecisionRunFixture.sha256(staged)))(r.decisionRunCompletionSha256)
    assert(
      java.util.Arrays
        .equals(controlDcBytes, Files.readAllBytes(runDir.resolve(DecisionPipeline.CompletionName)))
    )
    assert(!exists(runDir.resolve(DecisionPipeline.RevokedName)))
  }

  test("F7 under STAGED_NOT_COMMITTED: a strict foreign Dc with other bytes is refused") {
    val d = controlDc
    val other = ok(
      DecisionRunCompletion.create(
        d.runId,
        d.snapshot,
        d.decisionPolicyVersion,
        d.evidenceClass,
        d.files,
        d.candidate,
        d.upstreams,
        d.records + 1L,
        d.producer,
        d.jobs
      )
    )
    val foreign = DecisionRunCompletion.write(other).getBytes(StandardCharsets.UTF_8)
    val (r, runDir) = stagedNotCommitted("outcomes-f7-staged-refused", foreign)
    stopped(
      r,
      RunOutcome.Failed,
      DecisionPipeline.Failure.RunProtocolFailed,
      DblpPipeline.StagedState,
      published = false
    )
    assert(r.detail.contains("with the staged SHA-256 refuses it"), r.detail)
    val staged = Files.readAllBytes(runDir.resolve(DecisionPipeline.StagedName))
    assert(java.util.Arrays.equals(controlDcBytes, staged))
    assert(
      java.util.Arrays
        .equals(foreign, Files.readAllBytes(runDir.resolve(DecisionPipeline.CompletionName)))
    )
  }
}
