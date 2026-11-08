package scholarchain.hadoop

import java.io.IOException
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.{FileVisitResult, Files, LinkOption, Path, SimpleFileVisitor}
import java.time.Instant
import java.util.concurrent.atomic.{AtomicBoolean, AtomicLong}
import java.util.concurrent.{ExecutionException, FutureTask, TimeUnit, TimeoutException}

import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*
import scala.util.Using
import scala.util.control.NonFatal

import org.apache.hadoop.fs.{FileSystem, Path => HadoopPath}
import org.apache.hadoop.mapreduce.lib.input.FileInputFormat
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat
import org.apache.hadoop.mapreduce.Job

import scholarchain.domain.{Enc, RunId, Text, TextNormalization, WireJson, WireValue}

/** What an input is evidence of. It is required and has no default.
  *
  *   - `REAL_RESERIALIZED`: real DBLP records that a sampler re-serialized.
  *   - `SYNTHETIC`: a built fixture, never evidence of a DBLP shape.
  *   - `REAL_RAW_EXTRACT` (4F, human decision in phase-4f/39): verbatim records from the held DBLP
  *     dump, the tracked raw subset or an authorized derived re-cut. Not representative of the
  *     corpus. Since 4H (human decision H-2, phase-4h/00) such a J01 run is accepted as an
  *     identifier-run input only (`UpstreamRoles.identifierEvidenceClasses`); the candidate run
  *     still accepts only the two classes above (`UpstreamRoles.evidenceClasses`).
  */
enum EvidenceClass(val wire: String) {
  case RealReserialized extends EvidenceClass("REAL_RESERIALIZED")
  case Synthetic extends EvidenceClass("SYNTHETIC")
  case RealRawExtract extends EvidenceClass("REAL_RAW_EXTRACT")
}

object EvidenceClass {
  def fromWire(wire: String): Option[EvidenceClass] = values.find(_.wire == wire)
}

/** The typed result of a run, with its process exit code. */
enum RunOutcome(val wire: String, val exitCode: Int) {
  case Succeeded extends RunOutcome("SUCCEEDED", 0)

  /** Before any job: a bound, framing, encoding, entity table, or existing output. */
  case Refused extends RunOutcome("REFUSED", 2)
  case Failed extends RunOutcome("FAILED", 3)
  case BoundExceeded extends RunOutcome("BOUND_EXCEEDED", 4)

  /** The deadline passed, and the job acknowledged the kill. */
  case TimedOut extends RunOutcome("TIMED_OUT", 5)

  /** The deadline passed, with no acknowledgement within `killGrace`. */
  case TimedOutKillUnconfirmed extends RunOutcome("TIMED_OUT_KILL_UNCONFIRMED", 6)
}

/** The four kill states, always reported separately.
  *
  * The driver produces only `KillRequested`, `KillAcknowledged` and `KillUnconfirmed`. A job that
  * reports complete after a kill says nothing about its task threads, which may still run.
  * `KillConfirmed` means that a parent observed an isolated process exit. Only such a parent may
  * claim it, so no code in this class produces it.
  */
enum KillState(val wire: String) {
  case KillRequested extends KillState("KILL_REQUESTED")
  case KillAcknowledged extends KillState("KILL_ACKNOWLEDGED")
  case KillConfirmed extends KillState("KILL_CONFIRMED")
  case KillUnconfirmed extends KillState("KILL_UNCONFIRMED")
}

/** Every bound of a run. Each is an explicit parameter and is recorded in the run manifest. None is
  * policy. All are unevaluated for corpus or cloud use.
  */
final case class PipelineBounds(
    maxInputBytes: Long,
    framing: FramingLimits,
    entities: EntityLimits,
    records: RecordLimits,
    maxGroupValues: Int,
    teamReportThreshold: Int,
    maxPairsTotal: Long,
    maxPairsPerTask: Long,
    maxWorkDirBytes: Long,
    deadline: FiniteDuration,
    killGrace: FiniteDuration,
    watchdogInterval: FiniteDuration
)

object PipelineBounds {

  /** The frozen design's values, for bounded local testing only. */
  val design: PipelineBounds = PipelineBounds(
    maxInputBytes = 32L * 1024 * 1024,
    framing = IngestBounds.framing,
    entities = IngestBounds.entities,
    records = IngestBounds.records,
    maxGroupValues = 1024,
    teamReportThreshold = 100,
    maxPairsTotal = 1000000L,
    maxPairsPerTask = 1000000L,
    maxWorkDirBytes = 256L * 1024 * 1024,
    deadline = 180.seconds,
    killGrace = 10.seconds,
    watchdogInterval = 250.millis
  )
}

/** One run's parameters. `evidenceClass` and `snapshot` have no default.
  *
  * @param runRoot
  *   the run directory is `runRoot/snapshot=<label>/run=<runId>`.
  * @param declarations
  *   an optional local declarations file. None is read unless it is named here.
  * @param baseCommit
  *   the commit the tree is based on, for the manifest.
  * @param treeStatement
  *   what is known about the tree, for the manifest. A working tree with uncommitted changes must
  *   say so.
  */
final case class PipelineParams(
    input: Path,
    evidenceClass: EvidenceClass,
    snapshot: String,
    runId: RunId,
    runRoot: Path,
    baseCommit: String,
    treeStatement: String,
    splitBytes: Long,
    reducers: Int,
    declarations: Option[Path],
    bounds: PipelineBounds
)

/** The operations the driver performs on a submitted job. It is a seam so a test can stand in for
  * Hadoop where a real job cannot be made to misbehave on demand.
  */
trait JobControl {
  def submit(): Unit
  def isComplete: Boolean
  def succeeded: Boolean
  def kill(): Unit
  def jobId: String
  def finalState: String
  def counters: Map[String, Map[String, Long]]
}

/** A real job. Only these calls touch Hadoop's client. */
class HadoopJobControl(job: Job) extends JobControl {
  def submit(): Unit = job.submit()
  def isComplete: Boolean = job.isComplete
  def succeeded: Boolean = job.isSuccessful
  def kill(): Unit = job.killJob()

  def jobId: String = Option(job.getJobID).map(_.toString).getOrElse("not-submitted")

  def finalState: String =
    try Option(job.getJobState).map(_.name).getOrElse("UNKNOWN")
    catch { case NonFatal(_) => "UNKNOWN" }

  def counters: Map[String, Map[String, Long]] =
    try
      Option(job.getCounters).toVector
        .flatMap(_.asScala)
        .map { group =>
          group.getName -> group.asScala.map(c => c.getName -> c.getValue).toMap
        }
        .toMap
    catch { case NonFatal(_) => Map.empty }
}

/** The driver's seams. Production uses [[PipelineSeams.production]].
  *
  * @param control
  *   wraps a built job.
  * @param customize
  *   runs on each built job before it is planned or submitted, with its job name.
  * @param beforeFinalSample
  *   after the run completion is staged, before the final sample, with the run directory. It
  *   defaults to doing nothing, so the two-argument form still builds the production seams.
  * @param commit
  *   the commit point, the atomic rename of the staged run completion. Production uses
  *   `PublicationWriter.commitRunCompletion`; a test can place a fault inside it (4B2 R1).
  * @param afterCommit
  *   right after a successful commit, before the post-commit gate check, with the run directory
  *   (4B2 R3). Defaults to doing nothing.
  * @param targetExists
  *   the existence check of `run-completion.json` that the commit step makes before and after the
  *   commit. Production asks the raw file system; a test can make it throw (4C-HE-2, F5).
  * @param deadlineAfterPlanning
  *   test only (F5). When true, J01's job deadline restarts after planning, so a sub-second
  *   deadline test that fakes the job measures submission and waiting, not planning time. Planning
  *   itself stays bounded by the full deadline. Production is false: the J01 deadline covers
  *   planning, submission and the job.
  */
final case class PipelineSeams(
    control: Job => JobControl,
    customize: (String, Job) => Unit,
    beforeFinalSample: Path => Unit = _ => (),
    commit: (FileSystem, HadoopPath) => Unit = PublicationWriter.commitRunCompletion,
    afterCommit: Path => Unit = _ => (),
    deadlineAfterPlanning: Boolean = false,
    targetExists: (FileSystem, HadoopPath) => Boolean = (fs, target) =>
      PublicationIo.raw(fs).exists(target)
)

object PipelineSeams {
  val production: PipelineSeams = PipelineSeams(new HadoopJobControl(_), (_, _) => ())
}

/** What one job did, as far as it could be observed. */
final case class JobReport(
    job: String,
    jobId: String,
    finalState: String,
    counters: Map[String, Map[String, Long]]
) {
  def counter(name: CounterName): Long =
    counters.get(name.group).flatMap(_.get(name.name)).getOrElse(0L)
}

/** The merged facts of a successful stage. `largestPairExpansion` is the pairs of the largest team.
  * A blocking group does not exist in this slice.
  */
final case class TeamFacts(
    teams: Long,
    maxTeamSize: Long,
    largestPairExpansion: Long,
    pairBudget: Option[Long]
)

/** The result of a run. Exit status comes from `outcome`, and `killStates` lists what the driver
  * observed, in order.
  *
  * @param pairsPublished
  *   true while this run's `run-completion.json` is committed and was not shown to be withdrawn. It
  *   is true for SUCCEEDED, and also for a failed run whose revocation failed, because its pairs
  *   may then still be accepted. With no commit of this run, it is the pair gate's answer for a
  *   `run-completion.json` that something else placed at the final name (F7), and false when there
  *   is none. It is also false when a check showed the withdrawal.
  * @param runCompletion
  *   one of the `DblpPipeline` states: `NOT_STAGED`, `STAGED_NOT_COMMITTED`, `COMMITTED`, `REVOKED`
  *   or `REVOCATION_FAILED`.
  */
final case class PipelineResult(
    outcome: RunOutcome,
    detail: String,
    refusal: Option[RunRefusal],
    runId: RunId,
    runDir: Path,
    killStates: Vector[KillState],
    jobs: Vector[JobReport],
    teamFacts: Option[TeamFacts],
    maxGroupDistinctValues: Long,
    peakWorkDirBytes: Long,
    workDirOvershootBytes: Long,
    pairsPublished: Boolean,
    runCompletion: String
)

/** Polls a run directory's total size on its own thread and records the peak.
  *
  * It is polled, so it is not a disk quota. A breach is seen only at the next poll, and overshoot
  * can reach the write rate times the interval, plus the time of one walk. On a breach it sets a
  * flag and the driver requests a kill. `sample` is also called after each job.
  */
final class WorkDirWatchdog(root: Path, limitBytes: Long, interval: FiniteDuration) {
  private val peak = new AtomicLong(0L)
  private val breach = new AtomicBoolean(false)
  private val stopped = new AtomicBoolean(false)
  private val thread = new Thread(() => poll(), "scholarchain-work-dir-watchdog")

  private def walk(): Long = {
    val total = new AtomicLong(0L)
    Files.walkFileTree(
      root,
      new SimpleFileVisitor[Path] {
        override def visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult = {
          total.addAndGet(attributes.size)
          FileVisitResult.CONTINUE
        }
        // A task may delete a scratch file during the walk. That is not a failure.
        override def visitFileFailed(file: Path, e: IOException): FileVisitResult =
          FileVisitResult.CONTINUE
        override def postVisitDirectory(dir: Path, e: IOException): FileVisitResult =
          FileVisitResult.CONTINUE
      }
    )
    total.get
  }

  /** Measures once, now. */
  def sample(): Long = {
    val bytes = walk()
    peak.accumulateAndGet(bytes, (a, b) => Math.max(a, b))
    if (bytes > limitBytes) breach.set(true)
    bytes
  }

  private def poll(): Unit =
    while (!stopped.get) {
      try sample()
      catch { case NonFatal(_) => () }
      try Thread.sleep(interval.toMillis)
      catch { case _: InterruptedException => () }
    }

  def start(): Unit = {
    thread.setDaemon(true)
    thread.start()
  }

  /** Ends polling and waits for the thread, so no walk runs after this returns. */
  def stop(): Unit = {
    stopped.set(true)
    thread.interrupt()
    if (thread.isAlive && (Thread.currentThread ne thread)) thread.join(30000L)
  }

  /** Records bytes the driver itself has just written and measured exactly, as a sample does. */
  def account(bytes: Long): Unit = {
    peak.accumulateAndGet(bytes, (a, b) => Math.max(a, b))
    if (bytes > limitBytes) breach.set(true)
  }

  def breached: Boolean = breach.get
  def peakBytes: Long = peak.get
  def overshootBytes: Long = Math.max(0L, peak.get - limitBytes)
}

/** Settles who kills a job whose submission met its deadline. The submitting thread and the driver
  * each try one transition from pending, so exactly one of them owns the kill:
  *   - `submitted` succeeds when `submit` returned before the driver gave up. The driver then sees
  *     the job and kills it if it must.
  *   - `abandon` succeeds when the driver gave up first. The submitting thread then kills the job
  *     when, and if, its `submit` returns. That late kill is not observed by the driver.
  */
private[hadoop] final class SubmissionGuard {
  private val state = new java.util.concurrent.atomic.AtomicInteger(0)

  /** Called by the submitting thread after `submit` returned. False means: kill the job. */
  def submitted(): Boolean = state.compareAndSet(0, 1)

  /** Called by the driver at the deadline. False means: submit had already returned. */
  def abandon(): Boolean = state.compareAndSet(0, 2)

  def wasSubmitted: Boolean = state.get == 1
}

/** Runs J01, J07 and J08 on one input, in local mode. See `modules/hadoop/JOBS.md`.
  *
  * Order: refuse what must not start, plan, write the run manifest, then for each job submit under
  * its deadline, wait, verify, publish, and read the result back through `PublicationGate`. The
  * pair budget is computed from published J07 stats, before J08 exists. After J08 is verified,
  * `run-completion.json` is finalized by an atomic rename. `run-outcome.json` is always the last
  * write of a run that got a directory.
  *
  * A failed run may leave temporary or partial physical files. Nothing here deletes anything.
  */
object DblpPipeline {

  /** A directory a parent may create in an otherwise fresh run directory, for a child's JVM. */
  val JvmTmpDirName = "jvm-tmp"

  val RunManifestFile = "run-manifest.json"

  /** The `runCompletion` states a run reports, in its result and in run-outcome.json. */
  val NotStagedState = "NOT_STAGED"
  val StagedState = "STAGED_NOT_COMMITTED"
  val CommittedState = "COMMITTED"

  /** The commit was withdrawn: run-completion.json is gone from its name, and the gate refuses. */
  val RevokedState = "REVOKED"

  /** A withdrawal was needed and not shown to have happened. The commit may still be in place. */
  val RevocationFailedState = "REVOCATION_FAILED"

  /** The rule for a snapshot label, which becomes a path segment: a token, then ASCII letters,
    * digits and `. _ -`, starting with a letter or digit. The harness applies it too.
    */
  def isSafeLabel(label: String): Boolean =
    label != null && Text.isToken(label) && SafeLabel.matches(label)

  private val SafeLabel = "[A-Za-z0-9][A-Za-z0-9._-]*".r
  val RunOutcomeFile = "run-outcome.json"

  private val PollInterval = 100.millis

  def run(params: PipelineParams, seams: PipelineSeams = PipelineSeams.production): PipelineResult =
    new PipelineRun(params, seams).execute()

  private final case class Stop(
      outcome: RunOutcome,
      detail: String,
      refusal: Option[RunRefusal] = None
  )

  private type Step[A] = Either[Stop, A]

  private final class PipelineRun(params: PipelineParams, seams: PipelineSeams) {
    private val bounds = params.bounds
    private val runDir: Path = params.runRoot
      .resolve("snapshot=" + params.snapshot)
      .resolve("run=" + params.runId.value)
      .toAbsolutePath
      .normalize
    private val hadoopRunDir = new HadoopPath(runDir.toUri)
    private val started = Instant.now()

    private var watchdog: WorkDirWatchdog = null
    private var reports = Vector.empty[JobReport]
    private var killStates = Vector.empty[KillState]
    private var teamFacts: Option[TeamFacts] = None
    private var maxGroupDistinct = 0L
    private var inputSha256 = ""
    private var inputBytes = 0L
    private var manifestWritten = false
    private var stagedRunCompletion: Option[HadoopPath] = None
    private var runCompletionState = NotStagedState
    private var pendingOutcome: Option[(String, Long)] = None

    private def noteKill(state: KillState): Unit = killStates = killStates :+ state

    private def fail(detail: String): Stop = Stop(RunOutcome.Failed, detail)
    private def refuse(detail: String): Stop = Stop(RunOutcome.Refused, detail)

    private def checkParameters(): Step[Unit] =
      if (!isSafeLabel(params.snapshot))
        Left(refuse("the snapshot label must be a token that is safe in a path"))
      else if (params.evidenceClass == null) Left(refuse("the evidence class is required"))
      else if (params.baseCommit == null || params.baseCommit.isBlank)
        Left(refuse("the base commit is required"))
      else if (params.treeStatement == null || params.treeStatement.isBlank)
        Left(refuse("the tree statement is required"))
      else if (params.splitBytes <= 0L) Left(refuse("the split size must be positive"))
      else if (params.reducers <= 0) Left(refuse("the reducer count must be positive"))
      else checkHadoopPaths()

    // Every path handed to Hadoop: the run directory, from which every scratch, staging, output and
    // signals path is derived, and the input and declarations files. A comma split
    // mapreduce.cluster.local.dir into a relative path (D2), and a space came back as %20 in the
    // map-output lookup (D3), so both are refused here, before anything is written.
    private def checkHadoopPaths(): Step[Unit] = {
      val paths = Vector("run directory" -> Option(runDir)) ++ Vector(
        "input" -> Option(params.input).map(_.toAbsolutePath.normalize),
        "declarations file" -> params.declarations.map(_.toAbsolutePath.normalize)
      )
      paths
        .collectFirst(Function.unlift { case (role, path) =>
          path.flatMap(HadoopPathSafety.check(role, _))
        })
        .fold[Step[Unit]](Right(()))(unsafe =>
          Left(Stop(RunOutcome.Refused, unsafe.detail, Some(unsafe)))
        )
    }

    private def occupied(): Boolean =
      Files.exists(runDir, LinkOption.NOFOLLOW_LINKS) &&
        Using.resource(Files.list(runDir)) {
          _.iterator.asScala.exists(_.getFileName.toString != JvmTmpDirName)
        }

    private def checkInput(): Step[Unit] =
      if (!Files.isRegularFile(params.input)) Left(refuse("the input is not a regular file"))
      else {
        val size = Files.size(params.input)
        if (size > bounds.maxInputBytes)
          Left(refuse(s"the input holds $size bytes, above maxInputBytes ${bounds.maxInputBytes}"))
        else Right(())
      }

    // Runs one bounded step on its own thread. A step that outlives its bound keeps running on that
    // thread, which is interrupted and cannot be proven to have stopped.
    private def bounded[A](
        what: String,
        deadlineNanos: Long,
        onTimeout: () => Option[Stop]
    )(body: => A): Step[A] = {
      val task = new FutureTask[A](() => body)
      val thread = new Thread(task, "scholarchain-bounded-" + what)
      thread.setDaemon(true)
      thread.start()
      try Right(task.get(Math.max(0L, deadlineNanos - System.nanoTime), TimeUnit.NANOSECONDS))
      catch {
        case _: TimeoutException =>
          onTimeout() match {
            case Some(stop) => Left(stop)
            case None       =>
              thread.interrupt()
              noteKill(KillState.KillUnconfirmed)
              Left(
                Stop(
                  RunOutcome.TimedOutKillUnconfirmed,
                  what + " passed the deadline, and it cannot be shown to have stopped"
                )
              )
          }
        case e: ExecutionException =>
          e.getCause match {
            case planning: PlanningRefused =>
              Left(Stop(RunOutcome.Refused, planning.refusal.code, Some(planning.refusal)))
            case other => Left(fail(what + " failed: " + other.getClass.getSimpleName))
          }
      }
    }

    private def requestKill(control: JobControl): Unit = {
      noteKill(KillState.KillRequested)
      try control.kill()
      catch { case NonFatal(_) => () }
      val limit = System.nanoTime + bounds.killGrace.toNanos
      var complete = false
      while (!complete && System.nanoTime - limit < 0L) {
        complete =
          try control.isComplete
          catch { case NonFatal(_) => false }
        if (!complete) Thread.sleep(PollInterval.toMillis)
      }
      noteKill(if (complete) KillState.KillAcknowledged else KillState.KillUnconfirmed)
    }

    private def awaitJob(control: JobControl, name: String, deadlineNanos: Long): Step[Unit] = {
      var result: Option[Step[Unit]] = None
      while (result.isEmpty) {
        if (control.isComplete) result = Some(Right(()))
        else if (watchdog.breached) {
          requestKill(control)
          result = Some(
            Left(
              Stop(
                RunOutcome.BoundExceeded,
                s"$name: the work directory passed maxWorkDirBytes ${bounds.maxWorkDirBytes}"
              )
            )
          )
        } else if (System.nanoTime - deadlineNanos >= 0L) {
          requestKill(control)
          val outcome =
            if (killStates.lastOption.contains(KillState.KillAcknowledged)) RunOutcome.TimedOut
            else RunOutcome.TimedOutKillUnconfirmed
          result = Some(Left(Stop(outcome, s"$name passed its deadline ${bounds.deadline}")))
        } else Thread.sleep(PollInterval.toMillis)
      }
      result.get
    }

    private def signalsDir(job: String): HadoopPath =
      new HadoopPath(new HadoopPath(hadoopRunDir, job), PublicationLayout.SignalsDirName)

    private def failedJob(job: Job, name: String, state: String): Stop = {
      val signals = TaskSignal.read(job.getConfiguration, signalsDir(name))
      val bound = signals.find(signal => BoundKind.values.exists(_.wire == signal.kind))
      bound match {
        case Some(signal) => Stop(RunOutcome.BoundExceeded, signal.kind + ": " + signal.detail)
        case None         =>
          signals.headOption match {
            case Some(signal) => fail(signal.kind + ": " + signal.detail)
            case None         => fail(s"$name ended in state $state")
          }
      }
    }

    private def newJob(name: String, output: HadoopPath): Job = {
      val job = Job.getInstance(LocalJobConfig.forRun(runDir), name)
      LocalJobConfig.applyCommon(job, params.reducers)
      FileOutputFormat.setOutputPath(job, output)
      val conf = job.getConfiguration
      conf.set(JobKeys.Snapshot, params.snapshot)
      conf.set(JobKeys.RunIdKey, params.runId.value)
      conf.set(JobKeys.SignalsDir, signalsDir(name).toString)
      job
    }

    // Everything between "the clock starts" and "the job finished well".
    private def runJob(
        name: String,
        job: Job,
        deadlineNanos: Long
    ): Step[JobReport] = {
      val control = seams.control(job)
      val guard = new SubmissionGuard
      val submitted = bounded(
        "submission of " + name,
        deadlineNanos,
        () =>
          if (guard.abandon()) None
          else {
            // submit returned between the timeout and this call, so the job exists and the
            // submitting thread will not kill it. The driver kills it and observes the result.
            requestKill(control)
            val outcome =
              if (killStates.lastOption.contains(KillState.KillAcknowledged)) RunOutcome.TimedOut
              else RunOutcome.TimedOutKillUnconfirmed
            Some(Stop(outcome, s"submission of $name returned at its deadline, and was killed"))
          }
      ) {
        control.submit()
        // The driver gave up while this thread was inside submit, so only this thread can kill it.
        if (!guard.submitted()) control.kill()
      }
      val finished = submitted.flatMap(_ => awaitJob(control, name, deadlineNanos))
      val report = JobReport(name, control.jobId, control.finalState, control.counters)
      if (guard.wasSubmitted) reports = reports :+ report
      finished.flatMap { _ =>
        if (!control.succeeded) Left(failedJob(job, name, report.finalState))
        else {
          watchdog.sample()
          if (watchdog.breached)
            Left(
              Stop(
                RunOutcome.BoundExceeded,
                s"$name: the work directory passed maxWorkDirBytes ${bounds.maxWorkDirBytes}"
              )
            )
          else Right(report)
        }
      }
    }

    private def publish(
        fs: FileSystem,
        name: String,
        inputs: Vector[InputDigest]
    ): Step[PublishedOutput] = {
      val output = PublicationLayout.outputOf(hadoopRunDir, name)
      PublicationWriter.writeJobCompletion(fs, output, name, params.runId, params.snapshot, inputs)
      // The job's own checks. Pairs are accepted only later, through openPairs, after the run is
      // finalized.
      PublicationGate
        .openJob(fs, output, name, params.runId, params.snapshot)
        .left
        .map(refused => fail(s"$name did not pass the gate: ${refused.reason.wire}"))
    }

    private def inputsOf(
        published: PublishedOutput,
        job: String,
        output: NamedOutput
    ): Vector[InputDigest] =
      published.completion.files
        .filter(_.path.startsWith(output.directory + "/"))
        .map(file => InputDigest(job + "/" + file.path, file.bytes, file.sha256))

    private def readLines(fs: FileSystem, paths: Vector[HadoopPath])(line: String => Unit): Unit = {
      val raw = PublicationIo.raw(fs)
      paths.foreach(path => PublicationIo.forEachLine(raw, path)(line))
    }

    private def numberField(line: String, name: String): Option[Long] =
      WireJson
        .parse(line)
        .toOption
        .collect { case WireValue.WObject(fields) =>
          fields.collectFirst { case (`name`, WireValue.WNumber(value)) => value.toLong }
        }
        .flatten

    // ---- J01 -------------------------------------------------------------------------------------

    private def extractJob(): Job = {
      val output = PublicationLayout.outputOf(hadoopRunDir, JobNames.Extract)
      val job = newJob(JobNames.Extract, output)
      val conf = job.getConfiguration
      job.setInputFormatClass(classOf[DblpRecordInputFormat])
      job.setMapperClass(classOf[DblpExtractMapper])
      job.setReducerClass(classOf[DblpExtractReducer])
      conf.set(
        JobKeys.InputPath,
        new HadoopPath(params.input.toAbsolutePath.normalize.toUri).toString
      )
      conf.setLong(JobKeys.SplitBytes, params.splitBytes)
      conf.setInt(JobKeys.MaxGroupValues, bounds.maxGroupValues)
      params.declarations.foreach(path =>
        conf.set(
          JobKeys.DeclarationsPath,
          new HadoopPath(path.toAbsolutePath.normalize.toUri).toString
        )
      )
      JobKeys.setLimits(conf, bounds.framing, bounds.entities, bounds.records)
      LocalJobConfig.addNamedOutputs(job, ExtractOutputs.All)
      job
    }

    private def checkExtract(report: JobReport): Step[Unit] = {
      val input = report.counter(DblpCounters.Input)
      val accepted = report.counter(DblpCounters.Accepted)
      val rejected = report.counter(DblpCounters.Rejected)
      val outcomes = DblpCounters.DoiOutcomes.map(report.counter).sum
      if (input != accepted + rejected)
        Left(fail(s"INPUT $input is not ACCEPTED $accepted + REJECTED $rejected"))
      else if (accepted != outcomes)
        Left(fail(s"ACCEPTED $accepted is not the sum of the R3 outcomes, $outcomes"))
      else Right(())
    }

    // The planner and J01's readers framed the same records, and J01 read the bytes the manifest
    // names. Both checks run before J01 is published, so a mismatch publishes nothing.
    private def checkPlanAgreement(report: JobReport, plan: FramingPlan): Step[Unit] = {
      val input = report.counter(DblpCounters.Input)
      if (input == plan.recordCount) Right(())
      else
        Left(
          fail(
            s"PLAN_RECORD_MISMATCH: J01 framed $input records, and the planning scan " +
              s"${plan.recordCount}"
          )
        )
    }

    private def recheckInput(fs: FileSystem): Step[Unit] = {
      val (bytes, sha) = PublicationIo.sha256(
        PublicationIo.raw(fs),
        new HadoopPath(params.input.toAbsolutePath.normalize.toUri)
      )
      if (bytes == inputBytes && sha == inputSha256) Right(())
      else
        Left(
          fail(
            s"INPUT_CHANGED: the input now holds $bytes bytes with $sha, and the manifest names " +
              s"$inputBytes bytes with $inputSha256"
          )
        )
    }

    private def runExtract(fs: FileSystem): Step[PublishedOutput] = {
      val deadline = System.nanoTime + bounds.deadline.toNanos
      val job = extractJob()
      seams.customize(JobNames.Extract, job)
      try
        for {
          plan <- bounded("planning", deadline, () => None) {
            new DblpRecordInputFormat().getSplits(job)
            DblpRecordInputFormat.storedPlan(job.getConfiguration)
          }
          _ = writeManifest(fs, plan, job)
          jobDeadline =
            if (seams.deadlineAfterPlanning) System.nanoTime + bounds.deadline.toNanos
            else deadline
          report <- runJob(JobNames.Extract, job, jobDeadline)
          _ <- checkExtract(report)
          _ <- checkPlanAgreement(report, plan)
          _ <- recheckInput(fs)
          published <- publish(
            fs,
            JobNames.Extract,
            Vector(InputDigest(params.input.toString, inputBytes, inputSha256))
          )
          _ = mergeExtractStats(fs, published)
        } yield published
      finally job.close()
    }

    private def mergeExtractStats(fs: FileSystem, published: PublishedOutput): Unit =
      readLines(fs, published.paths(ExtractOutputs.Stats)) { line =>
        numberField(line, "distinct").foreach(d => maxGroupDistinct = Math.max(maxGroupDistinct, d))
      }

    // ---- J07 -------------------------------------------------------------------------------------

    private def inputOfPublished(job: Job, paths: Vector[HadoopPath]): Unit = {
      job.setInputFormatClass(classOf[PublishedLinesInputFormat])
      paths.foreach(path => FileInputFormat.addInputPath(job, path))
    }

    private def runTeams(
        fs: FileSystem,
        extract: PublishedOutput,
        worksPublished: Long
    ): Step[(PublishedOutput, PairBudget.Accumulator)] = {
      val deadline = System.nanoTime + bounds.deadline.toNanos
      val output = PublicationLayout.outputOf(hadoopRunDir, JobNames.Team)
      val job = newJob(JobNames.Team, output)
      try {
        job.setMapperClass(classOf[PublicationTeamMapper])
        job.setReducerClass(classOf[PublicationTeamReducer])
        job.getConfiguration.setInt(JobKeys.TeamReportThreshold, bounds.teamReportThreshold)
        inputOfPublished(job, extract.paths(ExtractOutputs.Works))
        LocalJobConfig.addNamedOutputs(job, TeamOutputs.All)
        seams.customize(JobNames.Team, job)
        for {
          report <- runJob(JobNames.Team, job, deadline)
          teams = report.counter(DblpCounters.Teams)
          _ <- Either.cond(
            teams == worksPublished,
            (),
            fail(s"TEAMS $teams is not the published works $worksPublished")
          )
          published <- publish(
            fs,
            JobNames.Team,
            inputsOf(extract, JobNames.Extract, ExtractOutputs.Works)
          )
          accumulator = new PairBudget.Accumulator
          _ = readLines(fs, published.paths(TeamOutputs.Stats)) { line =>
            numberField(line, "teamSize").foreach(accumulator.add)
          }
          _ <- Either.cond(
            accumulator.teamCount == teams,
            (),
            fail(s"stats hold ${accumulator.teamCount} teams, and TEAMS is $teams")
          )
        } yield (published, accumulator)
      } finally job.close()
    }

    private def budgetOf(accumulator: PairBudget.Accumulator): Step[Long] = {
      val largest = accumulator.largestTeam
      def facts(budget: Option[Long]): TeamFacts =
        TeamFacts(
          accumulator.teamCount,
          largest,
          PairBudget.pairsOf(largest).getOrElse(Long.MaxValue),
          budget
        )
      accumulator.result(bounds.maxPairsTotal) match {
        case Right(total) =>
          teamFacts = Some(facts(Some(total)))
          Right(total)
        case Left(PairBudget.Breach.AboveLimit(total, limit)) =>
          teamFacts = Some(facts(Some(total)))
          Left(
            Stop(
              RunOutcome.BoundExceeded,
              s"the pair budget $total passes maxPairsTotal $limit, so J08 was not submitted"
            )
          )
        case Left(PairBudget.Breach.Overflow(size)) =>
          teamFacts = Some(facts(None))
          Left(
            Stop(
              RunOutcome.BoundExceeded,
              s"the pair budget overflowed at team size $size, so J08 was not submitted"
            )
          )
      }
    }

    // ---- J08 -------------------------------------------------------------------------------------

    private def runPairs(
        fs: FileSystem,
        teams: PublishedOutput,
        budget: Long
    ): Step[PublishedOutput] = {
      val deadline = System.nanoTime + bounds.deadline.toNanos
      val output = PublicationLayout.outputOf(hadoopRunDir, JobNames.Pairs)
      val job = newJob(JobNames.Pairs, output)
      try {
        job.setPartitionerClass(classOf[WorkIdPartitioner])
        job.setMapperClass(classOf[CoauthorPairMapper])
        job.setReducerClass(classOf[CoauthorPairReducer])
        job.getConfiguration.setLong(JobKeys.MaxPairsPerTask, bounds.maxPairsPerTask)
        inputOfPublished(job, teams.paths(TeamOutputs.Teams))
        LocalJobConfig.addNamedOutputs(job, PairOutputs.All)
        seams.customize(JobNames.Pairs, job)
        for {
          report <- runJob(JobNames.Pairs, job, deadline)
          emitted = report.counter(DblpCounters.EmittedPair)
          _ <- Either.cond(
            emitted == budget,
            (),
            fail(s"EMITTED_PAIR $emitted is not the pair budget $budget")
          )
          published <- publish(
            fs,
            JobNames.Pairs,
            inputsOf(teams, JobNames.Team, TeamOutputs.Teams)
          )
        } yield published
      } finally job.close()
    }

    // The finalization protocol. The commit point is the atomic rename of the staged run completion
    // (PublicationWriter.commitRunCompletion). Before it, polling stops and one final sample walks
    // the run directory, which then holds every byte the run has written: every job's output and
    // completion, the manifest and the staged run completion. The success outcome file is rendered
    // now, and its exact bytes are added. The run commits only if no sample ever saw a breach and
    // that total is within maxWorkDirBytes. The same outcome text is written after the commit.
    private def finalizeRun(
        fs: FileSystem,
        outputs: Vector[PublishedOutput],
        budget: Long
    ): Step[Unit] = {
      val completion = RunCompletion(
        params.runId.value,
        params.snapshot,
        outputs.map(output => output.completion.job -> output.completionSha256),
        budget,
        budget
      )
      val staged = PublicationWriter.stageRunCompletion(fs, hadoopRunDir, completion)
      stagedRunCompletion = Some(staged)
      runCompletionState = StagedState
      seams.beforeFinalSample(runDir)
      watchdog.stop()
      val total = watchdog.sample()
      if (watchdog.breached)
        Left(
          Stop(
            RunOutcome.BoundExceeded,
            s"the work directory passed maxWorkDirBytes ${bounds.maxWorkDirBytes} before the " +
              s"commit, at ${watchdog.peakBytes} bytes; the run completion was not committed and " +
              s"stays staged at $staged"
          )
        )
      else {
        val (text, length) = successOutcome(total)
        if (total + length > bounds.maxWorkDirBytes)
          Left(
            Stop(
              RunOutcome.BoundExceeded,
              s"the work directory holds $total bytes, and the outcome file's $length bytes would " +
                s"pass maxWorkDirBytes ${bounds.maxWorkDirBytes}; the run completion was not " +
                s"committed and stays staged at $staged"
            )
          )
        else {
          commitDecidingState(fs)
          runCompletionState = CommittedState
          seams.afterCommit(runDir)
          pendingOutcome = Some((text, total + length))
          PublicationGate
            .openPairs(fs, hadoopRunDir, params.runId, params.snapshot)
            .left
            .map(refused => fail("the finished run did not pass the gate: " + refused.reason.wire))
            .map(_ => ())
        }
      }
    }

    // The commit (4B2 R1). The commit can throw after the target already exists, for example when a
    // rename falls back to copy-then-delete and the delete fails. The state is then decided by
    // whether the target exists: a target that was absent before the commit and is present after
    // the throw is this run's commit, so the state becomes COMMITTED and `settle` withdraws it,
    // instead of leaving it STAGED_NOT_COMMITTED with a live publication. A target already present
    // before the commit is foreign (F7) and keeps the staged state. The exception is rethrown.
    // Fail closed (4C-HE-2, F5): if the existence check before the commit itself fails, the run
    // refuses to commit and stays STAGED_NOT_COMMITTED with no completion at the final name, because
    // a later throw could not then be told apart from a foreign file. After a failed commit, an
    // existence check that fails counts as present, so `settle` withdraws and verifies.
    private def commitDecidingState(fs: FileSystem): Unit = {
      val target = new HadoopPath(hadoopRunDir, PublicationLayout.RunCompletionFile)
      val before =
        try seams.targetExists(fs, target)
        catch {
          case NonFatal(e) =>
            throw new IOException(
              "refusing to commit: the existence of run-completion.json could not be checked " +
                "before the commit (" + e.getClass.getSimpleName + ")"
            )
        }
      def present: Boolean =
        try seams.targetExists(fs, target)
        catch { case NonFatal(_) => true }
      try seams.commit(fs, hadoopRunDir)
      catch {
        case NonFatal(e) =>
          if (!before && present) runCompletionState = CommittedState
          throw e
      }
    }

    // The success outcome, rendered before the commit. Its peak includes its own bytes, so the text
    // is rendered until its length is stable.
    private def successOutcome(total: Long): (String, Long) = {
      val ended = Instant.now()
      var length = 0L
      var text = ""
      var stable = false
      var rounds = 0
      while (!stable && rounds < 16) {
        val peak = Math.max(watchdog.peakBytes, total + length)
        text = WireJson.render(
          outcomeTree(None, true, CommittedState, peak, ended)
        ) + "\n"
        val bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length.toLong
        stable = bytes == length
        length = bytes
        rounds += 1
      }
      (text, length)
    }

    private def pipeline(fs: FileSystem): Step[Unit] =
      for {
        extract <- runExtract(fs)
        worksPublished = reportOf(JobNames.Extract).counter(DblpCounters.PublishedWorks)
        teamed <- runTeams(fs, extract, worksPublished)
        budget <- budgetOf(teamed._2)
        pairs <- runPairs(fs, teamed._1, budget)
        _ <- finalizeRun(fs, Vector(extract, teamed._1, pairs), budget)
      } yield ()

    private def reportOf(name: String): JobReport =
      reports.find(_.job == name).getOrElse(JobReport(name, "", "", Map.empty))

    // ---- manifests -------------------------------------------------------------------------------

    private def parameters: WireValue =
      Enc.obj(
        "maxInputBytes" -> Enc.long(bounds.maxInputBytes),
        "maxDecompressedBytes" -> Enc.long(bounds.framing.maxDecompressedBytes),
        "maxRecordBytes" -> Enc.int(bounds.framing.maxRecordBytes),
        "maxResyncBytes" -> Enc.long(bounds.framing.maxResyncBytes),
        "maxPrologBytes" -> Enc.int(bounds.framing.maxPrologBytes),
        "maxXmlDepth" -> Enc.int(bounds.framing.maxXmlDepth),
        "maxEntityCount" -> Enc.int(bounds.entities.maxEntityCount),
        "maxEntityValueCodePoints" -> Enc.int(bounds.entities.maxEntityValueCodePoints),
        "maxEntityTableBytes" -> Enc.int(bounds.entities.maxEntityTableBytes),
        "maxEntityRefsPerRecord" -> Enc.int(bounds.records.maxEntityRefsPerRecord),
        "maxRejectExcerptBytes" -> Enc.int(bounds.records.maxRejectExcerptBytes),
        "maxGroupValues" -> Enc.int(bounds.maxGroupValues),
        "teamReportThreshold" -> Enc.int(bounds.teamReportThreshold),
        "maxPairsTotal" -> Enc.long(bounds.maxPairsTotal),
        "maxPairsPerTask" -> Enc.long(bounds.maxPairsPerTask),
        "maxWorkDirBytes" -> Enc.long(bounds.maxWorkDirBytes),
        "deadlineMillis" -> Enc.long(bounds.deadline.toMillis),
        "killGraceMillis" -> Enc.long(bounds.killGrace.toMillis),
        "watchdogIntervalMillis" -> Enc.long(bounds.watchdogInterval.toMillis),
        "splitBytes" -> Enc.long(params.splitBytes),
        "reducers" -> Enc.int(params.reducers)
      )

    private def writeFile(fs: FileSystem, name: String, tree: WireValue): Unit =
      PublicationIo.writeAtomically(
        PublicationIo.raw(fs),
        new HadoopPath(hadoopRunDir, name),
        WireJson.render(tree) + "\n"
      )

    private def writeManifest(fs: FileSystem, plan: FramingPlan, job: Job): Unit = {
      val header = plan.header
      def optional(value: Option[String]) = Enc.optional(value)(Enc.str)
      writeFile(
        fs,
        RunManifestFile,
        Enc.obj(
          "schemaVersion" -> Enc.str("run-manifest-v1"),
          "runId" -> Enc.str(params.runId.value),
          "snapshot" -> Enc.str(params.snapshot),
          "evidenceClass" -> Enc.str(params.evidenceClass.wire),
          "inputPath" -> Enc.str(params.input.toAbsolutePath.normalize.toString),
          "inputSha256" -> Enc.str(inputSha256),
          "inputBytes" -> Enc.long(inputBytes),
          "offsetBasis" -> Enc.str(plan.offsetBasis.wire),
          "encoding" -> Enc.str(header.encoding.xmlName),
          "declaredEncoding" -> optional(header.declaredEncoding),
          "bomPresent" -> Enc.bool(header.bomPresent),
          "rootElement" -> optional(header.rootName),
          "doctypeName" -> optional(header.doctype.map(_.name)),
          "doctypePublicId" -> optional(header.doctype.flatMap(_.publicId)),
          "doctypeSystemId" -> optional(header.doctype.flatMap(_.systemId)),
          "entityTableDigest" -> Enc.str(plan.entityTable.digest),
          "entityCount" -> Enc.int(plan.entityTable.size),
          "ignoredDeclarations" -> Enc.int(plan.entityTable.ignoredDeclarations),
          "declarationsPath" -> optional(params.declarations.map(_.toString)),
          "framedRecords" -> Enc.long(plan.recordCount),
          "oversizeRecords" -> Enc.long(plan.oversizeRecordCount),
          "splits" -> Enc.int(plan.ranges.size),
          "parameters" -> parameters,
          "normalizationVersion" -> Enc.str(TextNormalization.Version),
          "policyVersion" -> Enc.str(DblpFieldAssembly.PolicyVersion),
          "baseCommit" -> Enc.str(params.baseCommit),
          "treeStatement" -> Enc.str(params.treeStatement),
          "startedAt" -> Enc.str(started.toString)
        )
      )
      manifestWritten = true
    }

    private def reportTree(report: JobReport): WireValue =
      Enc.obj(
        "job" -> Enc.str(report.job),
        "jobId" -> Enc.str(report.jobId),
        "finalState" -> Enc.str(report.finalState),
        "counters" -> Enc.sortedMap(report.counters)(group => Enc.sortedMap(group)(Enc.long))
      )

    private def outcomeTree(
        stop: Option[Stop],
        published: Boolean,
        runCompletion: String,
        peak: Long,
        ended: Instant
    ): WireValue =
      Enc.obj(
        "schemaVersion" -> Enc.str("run-outcome-v1"),
        "runId" -> Enc.str(params.runId.value),
        "snapshot" -> Enc.str(params.snapshot),
        "evidenceClass" -> Enc.str(params.evidenceClass.wire),
        "outcome" -> Enc.str(stop.fold(RunOutcome.Succeeded)(_.outcome).wire),
        "exitCode" -> Enc.int(stop.fold(RunOutcome.Succeeded)(_.outcome).exitCode),
        "detail" -> Enc.str(stop.fold("")(_.detail)),
        "refusalCode" -> Enc.optional(stop.flatMap(_.refusal).map(_.code))(Enc.str),
        "refusalOffset" -> Enc.optional(stop.flatMap(_.refusal).map(_.offset))(Enc.long),
        "killStates" -> Enc.array(killStates)(state => Enc.str(state.wire)),
        "peakWorkDirBytes" -> Enc.long(peak),
        "maxWorkDirBytes" -> Enc.long(bounds.maxWorkDirBytes),
        "overshootBytes" -> Enc.long(Math.max(0L, peak - bounds.maxWorkDirBytes)),
        "teams" -> Enc.optional(teamFacts.map(_.teams))(Enc.long),
        "maxTeamSize" -> Enc.optional(teamFacts.map(_.maxTeamSize))(Enc.long),
        "largestPairExpansion" -> Enc.optional(teamFacts.map(_.largestPairExpansion))(Enc.long),
        "pairBudget" -> Enc.optional(teamFacts.flatMap(_.pairBudget))(Enc.long),
        "maxGroupDistinctValues" -> Enc.long(maxGroupDistinct),
        "pairsPublished" -> Enc.bool(published),
        "runCompletion" -> Enc.str(runCompletion),
        "stagedRunCompletion" -> Enc.optional(stagedRunCompletion.map(_.toString))(Enc.str),
        "manifestWritten" -> Enc.bool(manifestWritten),
        "jobs" -> Enc.array(reports)(reportTree),
        "startedAt" -> Enc.str(started.toString),
        "endedAt" -> Enc.str(ended.toString)
      )

    // The outcome of a run that did not succeed, written after the decision. Its bytes are not
    // judged against maxWorkDirBytes: no commit depends on them, and the run has already failed.
    // It never throws: a write that fails is reported in the returned result instead.
    private def writeFailureOutcome(
        fs: FileSystem,
        stop: Stop,
        published: Boolean
    ): Option[String] =
      try {
        PublicationIo.writeAtomically(
          PublicationIo.raw(fs),
          new HadoopPath(hadoopRunDir, RunOutcomeFile),
          WireJson.render(
            outcomeTree(
              Some(stop),
              published,
              runCompletionState,
              watchdog.peakBytes,
              Instant.now()
            )
          ) + "\n"
        )
        None
      } catch { case NonFatal(e) => Some(e.getClass.getSimpleName) }

    private def result(stop: Option[Stop], published: Boolean): PipelineResult =
      PipelineResult(
        stop.fold(RunOutcome.Succeeded)(_.outcome),
        stop.fold("")(_.detail),
        stop.flatMap(_.refusal),
        params.runId,
        runDir,
        killStates,
        reports,
        teamFacts,
        maxGroupDistinct,
        if (watchdog == null) 0L else watchdog.peakBytes,
        if (watchdog == null) 0L else watchdog.overshootBytes,
        published,
        runCompletionState
      )

    private def prepared(fs: FileSystem): Step[Unit] =
      try {
        checkInput().flatMap { _ =>
          val (bytes, sha) = PublicationIo.sha256(
            PublicationIo.raw(fs),
            new HadoopPath(params.input.toAbsolutePath.normalize.toUri)
          )
          inputBytes = bytes
          inputSha256 = sha
          pipeline(fs)
        }
      } catch {
        case NonFatal(e) => Left(fail("the run stopped on " + e.getClass.getSimpleName))
      }

    def execute(): PipelineResult =
      checkParameters().flatMap(_ =>
        if (occupied()) Left(refuse("the run directory already holds output"))
        else Right(())
      ) match {
        case Left(stop) => result(Some(stop), published = false)
        case Right(())  => executeGuarded()
      }

    private def quietly(action: => Unit): Unit =
      try action
      catch { case NonFatal(_) => () }

    // Runs the pipeline and settles its outcome. No non-fatal exception leaves this method: each one
    // becomes a FAILED result. Every unsuccessful path goes through `settle` before this method
    // returns: after this run's commit it withdraws the publication, and with no commit of this run
    // it reports what the pair gate does with a run completion this run did not write.
    private def executeGuarded(): PipelineResult = {
      var fileSystem: Option[FileSystem] = None
      val decided: Option[Stop] =
        try {
          Files.createDirectories(runDir)
          val conf = LocalJobConfig.forRun(runDir)
          val fs = FileSystem.get(new java.net.URI("file:///"), conf)
          fileSystem = Some(fs)
          watchdog = new WorkDirWatchdog(runDir, bounds.maxWorkDirBytes, bounds.watchdogInterval)
          watchdog.start()
          try prepared(fs).left.toOption
          finally {
            quietly(watchdog.stop())
            quietly(watchdog.sample())
          }
        } catch {
          case NonFatal(e) => Some(fail("the run stopped on " + e.getClass.getSimpleName))
        }
      // A breach seen by any sample, this last one included, is never a success. On the success
      // path nothing of this run writes between the commit and this sample, so only a writer
      // outside the run can cause it.
      val stop = decided.orElse {
        if (watchdog == null || !watchdog.breached) None
        else
          Some(
            Stop(
              RunOutcome.BoundExceeded,
              s"the work directory passed maxWorkDirBytes ${bounds.maxWorkDirBytes} after the " +
                s"commit, at ${watchdog.peakBytes} bytes"
            )
          )
      }
      fileSystem match {
        case None     => result(stop, published = false)
        case Some(fs) =>
          stop match {
            case Some(failure) => settle(fs, failure)
            case None          => succeed(fs)
          }
      }
    }

    // The success path: write the outcome rendered before the commit. If it cannot be written, the
    // run is not a success, and it is settled as a failure, which withdraws the publication.
    private def succeed(fs: FileSystem): PipelineResult =
      pendingOutcome match {
        case None =>
          settle(fs, fail("a successful run has no rendered outcome"))
        case Some((text, accounted)) =>
          try {
            PublicationIo.writeAtomically(
              PublicationIo.raw(fs),
              new HadoopPath(hadoopRunDir, RunOutcomeFile),
              text
            )
            watchdog.account(accounted)
            result(None, published = true)
          } catch {
            case NonFatal(e) =>
              settle(
                fs,
                fail(
                  s"run-outcome.json could not be written after the commit: ${e.getClass.getSimpleName}"
                )
              )
          }
      }

    // Every unsuccessful path ends here. If the run completion was committed, it is withdrawn first;
    // otherwise a run completion at the final name is foreign. The result says only what a check of
    // the run directory shows.
    private def settle(fs: FileSystem, failure: Stop): PipelineResult = {
      val (settled, published) =
        if (runCompletionState == CommittedState) withdraw(fs, failure) else foreign(fs, failure)
      val unwritten = writeFailureOutcome(fs, settled, published)
      val reported = unwritten.fold(settled)(cause =>
        settled.copy(detail = settled.detail + s"; run-outcome.json could not be written: $cause")
      )
      result(Some(reported), published)
    }

    private def gateAccepts(fs: FileSystem): Boolean =
      try PublicationGate.openPairs(fs, hadoopRunDir, params.runId, params.snapshot).isRight
      catch { case NonFatal(_) => true }

    // F7, the G6 rule of the source protocol: no commit of this run happened, and a
    // `run-completion.json` at the final name was written by something else. The result says only
    // what the pair gate does with it, and `pairsPublished` is that answer.
    private def foreign(fs: FileSystem, failure: Stop): (Stop, Boolean) = {
      val target = new HadoopPath(hadoopRunDir, PublicationLayout.RunCompletionFile)
      val present =
        try PublicationIo.raw(fs).exists(target)
        catch { case NonFatal(_) => true }
      if (!present) (failure, false)
      else {
        val accepts = gateAccepts(fs)
        (
          failure.copy(detail =
            failure.detail + "; a run-completion.json that this run did not commit is present, " +
              "and the pair gate " + (if (accepts) "accepts" else "refuses") + " it"
          ),
          accepts
        )
      }
    }

    // Withdraws a committed run completion, and verifies the withdrawal. The returned flag is true
    // while `run-completion.json` is still in place, or when that cannot be checked: publication is
    // reported as withdrawn only when a check shows it.
    private def withdraw(fs: FileSystem, failure: Stop): (Stop, Boolean) =
      if (runCompletionState != CommittedState) (failure, false)
      else {
        val target = new HadoopPath(hadoopRunDir, PublicationLayout.RunCompletionFile)
        val revoked =
          try PublicationWriter.revokeRunCompletion(fs, hadoopRunDir)
          catch { case NonFatal(_) => None }
        val stillCommitted =
          try PublicationIo.raw(fs).exists(target)
          catch { case NonFatal(_) => true }
        val gateRefuses =
          try PublicationGate.openPairs(fs, hadoopRunDir, params.runId, params.snapshot).isLeft
          catch { case NonFatal(_) => false }
        (revoked, stillCommitted, gateRefuses) match {
          case (Some(aside), false, true) =>
            runCompletionState = RevokedState
            (
              failure.copy(detail =
                failure.detail + s"; publication was revoked: run-completion.json was renamed to " +
                  s"$aside, and the pair gate now refuses the run"
              ),
              false
            )
          case _ =>
            runCompletionState = RevocationFailedState
            (
              failure.copy(detail =
                failure.detail + "; revocation failed: run-completion.json is " +
                  (if (stillCommitted) "still committed" else "not shown to be withdrawn") +
                  ", so the pair gate may accept this failed run's pairs"
              ),
              true
            )
        }
      }
  }
}
