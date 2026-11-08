package scholarchain.hadoop

import java.nio.file.{Files, LinkOption, Path}
import java.time.Instant
import java.util.concurrent.{ExecutionException, FutureTask, TimeUnit, TimeoutException}

import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*
import scala.util.Using
import scala.util.control.NonFatal

import org.apache.hadoop.fs.{FileSystem, Path => HadoopPath}
import org.apache.hadoop.mapreduce.Job
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat

import scholarchain.domain.{
  Enc,
  RunId,
  SourceIdentifierNormalization,
  SourceType,
  TextNormalization,
  WireJson,
  WireValue
}

// The J02 source-run driver (ruling D-A). It runs SourceNormalizeJob alone, and publishes it with
// the accepted 4B2 protocol: stage, final sample, counted outcome bytes, atomic commit, post-commit
// gate check, settle and withdrawal. It reuses the protocol's primitives unchanged and does not
// touch the DBLP driver. Its contract is the J02 section of modules/hadoop/JOBS.md.

/** What a source input is evidence of. It is required and has no default. */
enum SourceEvidenceClass(val wire: String) {
  case RealApiSample extends SourceEvidenceClass("REAL_API_SAMPLE")
  case Synthetic extends SourceEvidenceClass("SYNTHETIC")
}

object SourceEvidenceClass {
  def fromWire(wire: String): Option[SourceEvidenceClass] = values.find(_.wire == wire)
}

/** Every bound of a source run. Each is an explicit run parameter, recorded in the run manifest.
  * None is policy, and all are unevaluated for corpus or cloud use.
  */
final case class SourceBounds(
    maxInputBytes: Long,
    lines: JsonLinesLimits,
    records: OpenAlexLimits,
    maxGroupValues: Int,
    maxGroupBytes: Long,
    maxWorkDirBytes: Long,
    deadline: FiniteDuration,
    killGrace: FiniteDuration,
    watchdogInterval: FiniteDuration
)

object SourceBounds {
  private val MiB = 1024 * 1024

  /** The frozen design's values (08 §2), for bounded local testing only. */
  val design: SourceBounds = SourceBounds(
    maxInputBytes = 32L * MiB,
    lines = JsonLinesLimits(
      maxDecompressedBytes = 64L * MiB,
      maxRecordBytes = 1 * MiB,
      maxRecords = 1000000L,
      maxSplits = 4096
    ),
    records = OpenAlexLimits(
      maxJsonDepth = 64,
      maxAuthorsPerWork = 5000,
      maxArrayMembers = 1024,
      maxAssertionsPerWork = 25000,
      maxAssociationsPerWork = 25000,
      maxBundleBytes = 4 * MiB,
      maxRejectExcerptBytes = 256
    ),
    maxGroupValues = 1024,
    maxGroupBytes = 64L * MiB,
    maxWorkDirBytes = 256L * MiB,
    deadline = 180.seconds,
    killGrace = 10.seconds,
    watchdogInterval = 250.millis
  )
}

/** One source run's parameters. `source`, `evidenceClass` and `snapshot` have no default. */
final case class SourceRunParams(
    input: Path,
    source: SourceType,
    evidenceClass: SourceEvidenceClass,
    snapshot: String,
    runId: RunId,
    runRoot: Path,
    baseCommit: String,
    treeStatement: String,
    splitBytes: Long,
    reducers: Int,
    bounds: SourceBounds,
    openAlexPolicy: String = SourceRunParams.UnsetOpenAlexPolicy
) {

  /** True when the caller set an OpenAlex label explicitly (4C-HE-2, F6). */
  def openAlexPolicyGiven: Boolean = openAlexPolicy != SourceRunParams.UnsetOpenAlexPolicy

  /** The policy label of the run, written to its manifest and every record. For an OPENALEX run it
    * is `openAlexPolicy` when given (`openalex-slice-v1`, the rules without a venue, or
    * `openalex-slice-v2`), and `openalex-slice-v2` when unset; for any other source it is that
    * source's one label. Any OpenAlex label given for another source is refused, an explicit
    * `openalex-slice-v2` included (4C-HE-2, F6).
    */
  def policyVersion: String =
    if (source != SourceType.OpenAlex) SourceDispatch.policyVersion(source)
    else if (openAlexPolicyGiven) openAlexPolicy
    else OpenAlexWorkAssembly.PolicyVersion
}

object SourceRunParams {

  /** The value of `openAlexPolicy` that means "not set": the run uses its source's default. It is
    * never a policy label. A `String` with this marker, not an `Option`, keeps the field's type,
    * which test code outside this module copies.
    */
  val UnsetOpenAlexPolicy: String = ""
}

/** The source driver's seams. Production uses [[SourceSeams.production]], where both hooks do
  * nothing. They exist so that a test can place a fault at an exact protocol step, with no sleep
  * and no race.
  *
  * @param beforeFinalSample
  *   runs with the run directory after the completion is staged, before the final sample.
  * @param afterCommit
  *   runs with the run directory right after the commit, before the post-commit gate check.
  */
final case class SourceSeams(
    control: Job => JobControl,
    customize: (String, Job) => Unit,
    beforeFinalSample: Path => Unit,
    afterCommit: Path => Unit
)

object SourceSeams {
  val production: SourceSeams =
    SourceSeams(new HadoopJobControl(_), (_, _) => (), _ => (), _ => ())
}

/** The result of a source run.
  *
  * @param sourcePublished
  *   true while a `source-run-completion.json` at its final name is accepted by `openSource`, or
  *   this run's commit was not shown to be withdrawn. False only when no completion is in place or
  *   a check showed the gate refusing.
  * @param sourceRunCompletion
  *   `NOT_STAGED`, `STAGED_NOT_COMMITTED`, `COMMITTED`, `REVOKED` or `REVOCATION_FAILED`.
  */
final case class SourceRunResult(
    outcome: RunOutcome,
    detail: String,
    refusal: Option[SourceRefusal],
    runId: RunId,
    runDir: Path,
    killStates: Vector[KillState],
    jobs: Vector[JobReport],
    maxGroupDistinctValues: Long,
    peakWorkDirBytes: Long,
    workDirOvershootBytes: Long,
    sourcePublished: Boolean,
    sourceRunCompletion: String
)

/** Runs J02 on one input, in local mode. See the J02 section of `modules/hadoop/JOBS.md`.
  *
  * Order: refuse what must not start, hash the input, plan, write the run manifest, submit J02
  * under its deadline, wait, check its invariants, re-hash the input, publish and verify J02, then
  * finalize `source-run-completion.json` by an atomic rename and read the run back through
  * `PublicationGate.openSource`. Every unsuccessful path ends in `settle`. `run-outcome.json` is
  * the last write of a run that got a directory. Nothing here deletes anything.
  */
object SourcePipeline {

  val RunManifestFile: String = DblpPipeline.RunManifestFile
  val RunOutcomeFile: String = DblpPipeline.RunOutcomeFile
  val JvmTmpDirName: String = DblpPipeline.JvmTmpDirName

  val NotStagedState: String = DblpPipeline.NotStagedState
  val StagedState: String = DblpPipeline.StagedState
  val CommittedState: String = DblpPipeline.CommittedState
  val RevokedState: String = DblpPipeline.RevokedState
  val RevocationFailedState: String = DblpPipeline.RevocationFailedState

  private val PollInterval = 100.millis

  def run(params: SourceRunParams, seams: SourceSeams = SourceSeams.production): SourceRunResult =
    new SourceRun(params, seams).execute()

  private final case class Stop(
      outcome: RunOutcome,
      detail: String,
      refusal: Option[SourceRefusal] = None
  )

  private type Step[A] = Either[Stop, A]

  private final class SourceRun(params: SourceRunParams, seams: SourceSeams) {
    private val bounds = params.bounds
    private val job = SourceJobNames.Normalize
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
    private var maxGroupDistinct = 0L
    private var inputSha256 = ""
    private var inputBytes = 0L
    private var manifestWritten = false
    private var stagedCompletion: Option[HadoopPath] = None
    private var completionState = NotStagedState
    private var pendingOutcome: Option[(String, Long)] = None

    private def noteKill(state: KillState): Unit = killStates = killStates :+ state
    private def fail(detail: String): Stop = Stop(RunOutcome.Failed, detail)
    private def refuse(detail: String): Stop = Stop(RunOutcome.Refused, detail)

    private def checkParameters(): Step[Unit] =
      if (!DblpPipeline.isSafeLabel(params.snapshot))
        Left(refuse("the snapshot label must be a token that is safe in a path"))
      else if (!SourceDispatch.isSupported(params.source))
        Left(
          Stop(
            RunOutcome.Refused,
            "only OPENALEX, CROSSREF and ORCID are read in this slice",
            Some(
              SourceRefusal(
                SourceRefusal.UnsupportedSource,
                0L,
                "only OPENALEX, CROSSREF and ORCID are read in this slice"
              )
            )
          )
        )
      else if (
        params.source == SourceType.Crossref &&
        scholarchain.domain.CrossrefSnapshot.problem(params.snapshot).isDefined
      )
        Left(
          refuse(
            "the CROSSREF snapshot must be a crossref-doi-cohort-YYYY-MM-DD label, not a batch ID"
          )
        )
      else if (
        params.openAlexPolicy == null || params.source == SourceType.OpenAlex &&
        params.openAlexPolicyGiven &&
        !OpenAlexWorkAssembly.PolicyVersions.contains(params.openAlexPolicy)
      )
        Left(
          refuse(
            "the OpenAlex policy must be one of " +
              OpenAlexWorkAssembly.PolicyVersions.mkString(", ")
          )
        )
      else if (params.source != SourceType.OpenAlex && params.openAlexPolicyGiven)
        Left(refuse("an OpenAlex policy is set for a run that does not read OPENALEX"))
      else if (params.evidenceClass == null) Left(refuse("the evidence class is required"))
      else if (params.baseCommit == null || params.baseCommit.isBlank)
        Left(refuse("the base commit is required"))
      else if (params.treeStatement == null || params.treeStatement.isBlank)
        Left(refuse("the tree statement is required"))
      else if (params.splitBytes <= 0L) Left(refuse("the split size must be positive"))
      else if (params.reducers <= 0) Left(refuse("the reducer count must be positive"))
      else checkHadoopPaths()

    private def checkHadoopPaths(): Step[Unit] =
      Vector(
        "run directory" -> Option(runDir),
        "input" -> Option(params.input).map(_.toAbsolutePath.normalize)
      ).collectFirst(Function.unlift { case (role, path) =>
        path.flatMap(HadoopPathSafety.check(role, _))
      }).fold[Step[Unit]](Right(()))(unsafe =>
        Left(Stop(RunOutcome.Refused, unsafe.detail, Some(SourceRefusal.of(unsafe))))
      )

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

    // One bounded step on its own thread. A step that outlives its bound keeps running on that
    // thread, which is interrupted and cannot be shown to have stopped.
    private def bounded[A](what: String, deadlineNanos: Long, onTimeout: () => Option[Stop])(
        body: => A
    ): Step[A] = {
      val task = new FutureTask[A](() => body)
      val thread = new Thread(task, "scholarchain-source-bounded-" + what)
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
            case planning: SourcePlanningRefused =>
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

    private def timedOut(): RunOutcome =
      if (killStates.lastOption.contains(KillState.KillAcknowledged)) RunOutcome.TimedOut
      else RunOutcome.TimedOutKillUnconfirmed

    private def awaitJob(control: JobControl, deadlineNanos: Long): Step[Unit] = {
      var result: Option[Step[Unit]] = None
      while (result.isEmpty) {
        if (control.isComplete) result = Some(Right(()))
        else if (watchdog.breached) {
          requestKill(control)
          result = Some(
            Left(
              Stop(
                RunOutcome.BoundExceeded,
                s"$job: the work directory passed maxWorkDirBytes ${bounds.maxWorkDirBytes}"
              )
            )
          )
        } else if (System.nanoTime - deadlineNanos >= 0L) {
          requestKill(control)
          result = Some(Left(Stop(timedOut(), s"$job passed its deadline ${bounds.deadline}")))
        } else Thread.sleep(PollInterval.toMillis)
      }
      result.get
    }

    private def signalsDir: HadoopPath =
      new HadoopPath(new HadoopPath(hadoopRunDir, job), PublicationLayout.SignalsDirName)

    private def failedJob(hadoopJob: Job, state: String): Stop = {
      val signals = TaskSignal.read(hadoopJob.getConfiguration, signalsDir)
      signals.find(signal => SourceBoundKind.values.exists(_.wire == signal.kind)) match {
        case Some(signal) => Stop(RunOutcome.BoundExceeded, signal.kind + ": " + signal.detail)
        case None         =>
          signals.headOption match {
            case Some(signal) => fail(signal.kind + ": " + signal.detail)
            case None         => fail(s"$job ended in state $state")
          }
      }
    }

    private def runJob(hadoopJob: Job, deadlineNanos: Long): Step[JobReport] = {
      val control = seams.control(hadoopJob)
      val guard = new SubmissionGuard
      val submitted = bounded(
        "submission of " + job,
        deadlineNanos,
        () =>
          if (guard.abandon()) None
          else {
            requestKill(control)
            Some(Stop(timedOut(), s"submission of $job returned at its deadline, and was killed"))
          }
      ) {
        control.submit()
        if (!guard.submitted()) control.kill()
      }
      val finished = submitted.flatMap(_ => awaitJob(control, deadlineNanos))
      val report = JobReport(job, control.jobId, control.finalState, control.counters)
      if (guard.wasSubmitted) reports = reports :+ report
      finished.flatMap { _ =>
        if (!control.succeeded) Left(failedJob(hadoopJob, report.finalState))
        else {
          watchdog.sample()
          if (watchdog.breached)
            Left(
              Stop(
                RunOutcome.BoundExceeded,
                s"$job: the work directory passed maxWorkDirBytes ${bounds.maxWorkDirBytes}"
              )
            )
          else Right(report)
        }
      }
    }

    private def normalizeJob(): Job = {
      val output = PublicationLayout.outputOf(hadoopRunDir, job)
      val hadoopJob = Job.getInstance(LocalJobConfig.forRun(runDir), job)
      LocalJobConfig.applyCommon(hadoopJob, params.reducers)
      FileOutputFormat.setOutputPath(hadoopJob, output)
      val conf = hadoopJob.getConfiguration
      conf.set(JobKeys.Snapshot, params.snapshot)
      conf.set(SourceJobKeys.SourceTypeKey, params.source.wire)
      if (params.source == SourceType.OpenAlex)
        conf.set(SourceJobKeys.OpenAlexPolicyKey, params.policyVersion)
      conf.set(JobKeys.RunIdKey, params.runId.value)
      conf.set(JobKeys.SignalsDir, signalsDir.toString)
      hadoopJob.setInputFormatClass(classOf[JsonLinesInputFormat])
      hadoopJob.setMapperClass(classOf[SourceNormalizeMapper])
      hadoopJob.setReducerClass(classOf[SourceNormalizeReducer])
      conf.set(
        SourceJobKeys.InputPath,
        new HadoopPath(params.input.toAbsolutePath.normalize.toUri).toString
      )
      conf.setLong(SourceJobKeys.SplitBytes, params.splitBytes)
      conf.setInt(SourceJobKeys.MaxGroupValues, bounds.maxGroupValues)
      conf.setLong(SourceJobKeys.MaxGroupBytes, bounds.maxGroupBytes)
      SourceJobKeys.setLimits(conf, bounds.lines, bounds.records)
      LocalJobConfig.addNamedOutputs(
        hadoopJob,
        SourceOutputs.of(params.source, params.policyVersion)
      )
      hadoopJob
    }

    // The driver's invariants (08 §5), all checked before J02 is published. ORCID runs (Phase 4K)
    // have their own catalog and invariants; the OPENALEX and CROSSREF checks are unchanged.
    private def checkInvariants(report: JobReport, plan: JsonLinesPlan): Step[Unit] =
      if (params.source == SourceType.Orcid) checkOrcidInvariants(report, plan)
      else checkProviderInvariants(report, plan)

    // ORCID: INPUT = ACCEPTED + REJECTED = plan.recordCount; REJECTED = sum of REJECT_*; ACCEPTED =
    // PUBLISHED_RECORDS + CONFLICT_BUNDLES + DUPLICATE; CLAIMS = sum of DOI_STATUS_*; and
    // EMPTY_WORKS_LIST <= ACCEPTED, REDACTED_DOI <= DOI_STATUS_ONE, PUBLISHED_CLAIMS <= CLAIMS, the
    // sum of REFUSED_* <= REJECTED; and, when DUPLICATE and CONFLICT are both 0, every claim of an
    // accepted record was published: PUBLISHED_CLAIMS = CLAIMS.
    private def checkOrcidInvariants(report: JobReport, plan: JsonLinesPlan): Step[Unit] = {
      val O = OrcidCounters
      val input = report.counter(O.Input)
      val accepted = report.counter(O.Accepted)
      val rejected = report.counter(O.Rejected)
      val rejects = SourceRejectReason.values.map(r => report.counter(O.reject(r))).sum
      val records = report.counter(O.PublishedRecords) + report.counter(O.ConflictBundles) +
        report.counter(O.Duplicate)
      val claims = report.counter(O.Claims)
      val statuses = O.DoiStatuses.map(report.counter).sum
      val causes = O.RefusalCauses.map(report.counter).sum
      if (input != accepted + rejected)
        Left(fail(s"INPUT $input is not ACCEPTED $accepted + REJECTED $rejected"))
      else if (input != plan.recordCount)
        Left(
          fail(
            s"PLAN_RECORD_MISMATCH: $job framed $input lines, and the planning scan " +
              s"${plan.recordCount}"
          )
        )
      else if (rejected != rejects)
        Left(fail(s"REJECTED $rejected is not the sum of REJECT_*, $rejects"))
      else if (accepted != records)
        Left(
          fail(
            s"ACCEPTED $accepted is not PUBLISHED_RECORDS + CONFLICT_BUNDLES + DUPLICATE, $records"
          )
        )
      else if (claims != statuses)
        Left(fail(s"CLAIMS $claims is not the sum of DOI_STATUS_*, $statuses"))
      else if (report.counter(O.EmptyWorksList) > accepted)
        Left(fail("EMPTY_WORKS_LIST is above ACCEPTED"))
      else if (report.counter(O.RedactedDoi) > report.counter(O.DoiStatusOne))
        Left(fail("REDACTED_DOI is above DOI_STATUS_ONE"))
      else if (report.counter(O.PublishedClaims) > claims)
        Left(fail("PUBLISHED_CLAIMS is above CLAIMS"))
      else if (
        report.counter(O.Duplicate) == 0L && report.counter(O.Conflict) == 0L &&
        report.counter(O.PublishedClaims) != claims
      )
        Left(
          fail(
            s"PUBLISHED_CLAIMS ${report.counter(O.PublishedClaims)} is not CLAIMS $claims, with " +
              "no DUPLICATE and no CONFLICT"
          )
        )
      else if (causes > rejected)
        Left(fail("the sum of REFUSED_* is above REJECTED"))
      else Right(())
    }

    private def checkProviderInvariants(report: JobReport, plan: JsonLinesPlan): Step[Unit] = {
      val input = report.counter(SourceCounters.Input)
      val accepted = report.counter(SourceCounters.Accepted)
      val rejected = report.counter(SourceCounters.Rejected)
      // Per source (phase-4g/16 §5): CROSSREF has no DOI outcomes; its DOI is the record's key, so
      // ASSERTIONS_DOI = ACCEPTED takes their place, and the year and venue sums are added. An
      // OPENALEX run under openalex-slice-v2 adds its own venue sum (4C-HE-1).
      val crossref = params.source == SourceType.Crossref
      val openAlexVenue = !crossref && OpenAlexWorkAssembly.mapsVenue(params.policyVersion)
      val C = CrossrefCounters
      val doi =
        if (crossref) report.counter(C.AssertionsDoi)
        else SourceCounters.DoiOutcomes.map(report.counter).sum
      val published =
        if (crossref)
          report.counter(C.PublishedWorks) + report.counter(C.ConflictBundles) +
            report.counter(C.Duplicate)
        else
          report.counter(SourceCounters.PublishedWorks) +
            report.counter(SourceCounters.ConflictBundles) +
            report.counter(SourceCounters.Duplicate)
      val rejects = SourceRejectReason.values
        .map(r => report.counter(if (crossref) C.reject(r) else SourceCounters.reject(r)))
        .sum
      val years = report.counter(C.YearPopulated) + report.counter(C.YearAbsent)
      val venues =
        if (crossref) report.counter(C.VenuePopulated) + report.counter(C.VenueAbsent)
        else
          report.counter(SourceCounters.VenuePopulated) + report.counter(SourceCounters.VenueAbsent)
      if (input != accepted + rejected)
        Left(fail(s"INPUT $input is not ACCEPTED $accepted + REJECTED $rejected"))
      else if (input != plan.recordCount)
        Left(
          fail(
            s"PLAN_RECORD_MISMATCH: $job framed $input lines, and the planning scan " +
              s"${plan.recordCount}"
          )
        )
      else if (accepted != doi)
        Left(
          fail(
            if (crossref) s"ACCEPTED $accepted is not ASSERTIONS_DOI, $doi"
            else s"ACCEPTED $accepted is not the sum of the DOI outcomes, $doi"
          )
        )
      else if (accepted != published)
        Left(
          fail(
            s"ACCEPTED $accepted is not PUBLISHED_WORKS + CONFLICT_BUNDLES + DUPLICATE, $published"
          )
        )
      else if (rejected != rejects)
        Left(fail(s"REJECTED $rejected is not the sum of REJECT_*, $rejects"))
      else if (crossref && accepted != years)
        Left(fail(s"ACCEPTED $accepted is not YEAR_POPULATED + YEAR_ABSENT, $years"))
      else if ((crossref || openAlexVenue) && accepted != venues)
        Left(fail(s"ACCEPTED $accepted is not VENUE_POPULATED + VENUE_ABSENT, $venues"))
      else Right(())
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

    private def publish(fs: FileSystem): Step[PublishedOutput] = {
      val output = PublicationLayout.outputOf(hadoopRunDir, job)
      PublicationWriter.writeJobCompletion(
        fs,
        output,
        job,
        params.runId,
        params.snapshot,
        Vector(InputDigest(params.input.toString, inputBytes, inputSha256))
      )
      PublicationGate
        .openJob(fs, output, job, params.runId, params.snapshot)
        .left
        .map(refused => fail(s"$job did not pass the gate: ${refused.reason.wire}"))
    }

    private def mergeStats(fs: FileSystem, published: PublishedOutput): Unit = {
      val raw = PublicationIo.raw(fs)
      published.paths(SourceOutputs.Stats).foreach { path =>
        PublicationIo.forEachLine(raw, path) { line =>
          WireJson.parse(line).toOption.foreach {
            case WireValue.WObject(fields) =>
              fields
                .collectFirst { case ("distinct", WireValue.WNumber(v)) => v.toLong }
                .foreach(d => maxGroupDistinct = Math.max(maxGroupDistinct, d))
            case _ => ()
          }
        }
      }
    }

    private def runNormalize(fs: FileSystem): Step[(PublishedOutput, JobReport)] = {
      val deadline = System.nanoTime + bounds.deadline.toNanos
      val hadoopJob = normalizeJob()
      seams.customize(job, hadoopJob)
      try
        for {
          plan <- bounded("planning", deadline, () => None) {
            new JsonLinesInputFormat().getSplits(hadoopJob)
            JsonLinesInputFormat.storedPlan(hadoopJob.getConfiguration)
          }
          _ = writeManifest(fs, plan)
          report <- runJob(hadoopJob, deadline)
          _ <- checkInvariants(report, plan)
          _ <- recheckInput(fs)
          published <- publish(fs)
          _ = mergeStats(fs, published)
        } yield (published, report)
      finally hadoopJob.close()
    }

    // The finalization protocol, as 4B2. The commit point is the rename of the staged completion.
    private def finalizeRun(
        fs: FileSystem,
        published: PublishedOutput,
        report: JobReport
    ): Step[Unit] = {
      val completion = SourceRunCompletion(
        params.runId.value,
        params.snapshot,
        params.source.wire,
        job,
        published.completionSha256,
        report.counter(SourceCounters.Input),
        report.counter(SourceCounters.Accepted),
        report.counter(SourceCounters.Rejected)
      )
      val staged = SourcePublicationWriter.stage(fs, hadoopRunDir, completion)
      stagedCompletion = Some(staged)
      completionState = StagedState
      seams.beforeFinalSample(runDir)
      watchdog.stop()
      val total = watchdog.sample()
      if (watchdog.breached)
        Left(
          Stop(
            RunOutcome.BoundExceeded,
            s"the work directory passed maxWorkDirBytes ${bounds.maxWorkDirBytes} before the " +
              s"commit, at ${watchdog.peakBytes} bytes; the source run completion was not " +
              s"committed and stays staged at $staged"
          )
        )
      else {
        val (text, length) = successOutcome(total)
        if (total + length > bounds.maxWorkDirBytes)
          Left(
            Stop(
              RunOutcome.BoundExceeded,
              s"the work directory holds $total bytes, and the outcome file's $length bytes would " +
                s"pass maxWorkDirBytes ${bounds.maxWorkDirBytes}; the source run completion was " +
                s"not committed and stays staged at $staged"
            )
          )
        else {
          SourcePublicationWriter.commit(fs, hadoopRunDir)
          completionState = CommittedState
          pendingOutcome = Some((text, total + length))
          seams.afterCommit(runDir)
          PublicationGate
            .openSource(fs, hadoopRunDir, params.runId, params.snapshot, params.source)
            .left
            .map(refused =>
              fail("the finished run did not pass the source gate: " + refused.reason.wire)
            )
            .map(_ => ())
        }
      }
    }

    private def successOutcome(total: Long): (String, Long) = {
      val ended = Instant.now()
      var length = 0L
      var text = ""
      var stable = false
      var rounds = 0
      while (!stable && rounds < 16) {
        val peak = Math.max(watchdog.peakBytes, total + length)
        text = WireJson.render(outcomeTree(None, true, CommittedState, peak, ended)) + "\n"
        val bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length.toLong
        stable = bytes == length
        length = bytes
        rounds += 1
      }
      (text, length)
    }

    private def pipeline(fs: FileSystem): Step[Unit] =
      for {
        normalized <- runNormalize(fs)
        _ <- finalizeRun(fs, normalized._1, normalized._2)
      } yield ()

    // ---- manifests -------------------------------------------------------------------------------

    private def parameters: WireValue =
      Enc.obj(
        "maxInputBytes" -> Enc.long(bounds.maxInputBytes),
        "maxDecompressedBytes" -> Enc.long(bounds.lines.maxDecompressedBytes),
        "maxRecordBytes" -> Enc.int(bounds.lines.maxRecordBytes),
        "maxRecords" -> Enc.long(bounds.lines.maxRecords),
        "maxSplits" -> Enc.int(bounds.lines.maxSplits),
        "maxJsonDepth" -> Enc.int(bounds.records.maxJsonDepth),
        "maxAuthorsPerWork" -> Enc.int(bounds.records.maxAuthorsPerWork),
        "maxArrayMembers" -> Enc.int(bounds.records.maxArrayMembers),
        "maxAssertionsPerWork" -> Enc.int(bounds.records.maxAssertionsPerWork),
        "maxAssociationsPerWork" -> Enc.int(bounds.records.maxAssociationsPerWork),
        "maxBundleBytes" -> Enc.int(bounds.records.maxBundleBytes),
        "maxRejectExcerptBytes" -> Enc.int(bounds.records.maxRejectExcerptBytes),
        "maxGroupValues" -> Enc.int(bounds.maxGroupValues),
        "maxGroupBytes" -> Enc.long(bounds.maxGroupBytes),
        "maxWorkDirBytes" -> Enc.long(bounds.maxWorkDirBytes),
        "deadlineMillis" -> Enc.long(bounds.deadline.toMillis),
        "killGraceMillis" -> Enc.long(bounds.killGrace.toMillis),
        "watchdogIntervalMillis" -> Enc.long(bounds.watchdogInterval.toMillis),
        "splitBytes" -> Enc.long(params.splitBytes),
        "reducers" -> Enc.int(params.reducers)
      )

    private def writeManifest(fs: FileSystem, plan: JsonLinesPlan): Unit = {
      PublicationIo.writeAtomically(
        PublicationIo.raw(fs),
        new HadoopPath(hadoopRunDir, RunManifestFile),
        WireJson.render(
          Enc.obj(
            "schemaVersion" -> Enc.str("source-run-manifest-v1"),
            "runId" -> Enc.str(params.runId.value),
            "snapshot" -> Enc.str(params.snapshot),
            "source" -> Enc.str(params.source.wire),
            "evidenceClass" -> Enc.str(params.evidenceClass.wire),
            "inputPath" -> Enc.str(params.input.toAbsolutePath.normalize.toString),
            "inputSha256" -> Enc.str(inputSha256),
            "inputBytes" -> Enc.long(inputBytes),
            "offsetBasis" -> Enc.str(plan.offsetBasis.wire),
            "streamBytes" -> Enc.long(plan.totalBytes),
            "framedRecords" -> Enc.long(plan.recordCount),
            "oversizeRecords" -> Enc.long(plan.oversizeRecordCount),
            "noFinalNewline" -> Enc.bool(plan.noFinalNewline),
            "splits" -> Enc.int(plan.ranges.size),
            "parameters" -> parameters,
            "normalizationVersion" -> Enc.str(TextNormalization.Version),
            "identifierNormalizationVersion" -> Enc.str(SourceIdentifierNormalization.Version),
            "policyVersion" -> Enc.str(params.policyVersion),
            "baseCommit" -> Enc.str(params.baseCommit),
            "treeStatement" -> Enc.str(params.treeStatement),
            "startedAt" -> Enc.str(started.toString)
          )
        ) + "\n"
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
        completion: String,
        peak: Long,
        ended: Instant
    ): WireValue =
      Enc.obj(
        "schemaVersion" -> Enc.str("source-run-outcome-v1"),
        "runId" -> Enc.str(params.runId.value),
        "snapshot" -> Enc.str(params.snapshot),
        "source" -> Enc.str(params.source.wire),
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
        "maxGroupDistinctValues" -> Enc.long(maxGroupDistinct),
        "sourcePublished" -> Enc.bool(published),
        "sourceRunCompletion" -> Enc.str(completion),
        "stagedSourceRunCompletion" -> Enc.optional(stagedCompletion.map(_.toString))(Enc.str),
        "manifestWritten" -> Enc.bool(manifestWritten),
        "jobs" -> Enc.array(reports)(reportTree),
        "startedAt" -> Enc.str(started.toString),
        "endedAt" -> Enc.str(ended.toString)
      )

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
            outcomeTree(Some(stop), published, completionState, watchdog.peakBytes, Instant.now())
          ) + "\n"
        )
        None
      } catch { case NonFatal(e) => Some(e.getClass.getSimpleName) }

    private def result(stop: Option[Stop], published: Boolean): SourceRunResult =
      SourceRunResult(
        stop.fold(RunOutcome.Succeeded)(_.outcome),
        stop.fold("")(_.detail),
        stop.flatMap(_.refusal),
        params.runId,
        runDir,
        killStates,
        reports,
        maxGroupDistinct,
        if (watchdog == null) 0L else watchdog.peakBytes,
        if (watchdog == null) 0L else watchdog.overshootBytes,
        published,
        completionState
      )

    private def prepared(fs: FileSystem): Step[Unit] =
      try
        checkInput().flatMap { _ =>
          val (bytes, sha) = PublicationIo.sha256(
            PublicationIo.raw(fs),
            new HadoopPath(params.input.toAbsolutePath.normalize.toUri)
          )
          inputBytes = bytes
          inputSha256 = sha
          pipeline(fs)
        }
      catch {
        case NonFatal(e) => Left(fail("the run stopped on " + e.getClass.getSimpleName))
      }

    def execute(): SourceRunResult =
      checkParameters().flatMap(_ =>
        if (occupied()) Left(refuse("the run directory already holds output")) else Right(())
      ) match {
        case Left(stop) => result(Some(stop), published = false)
        case Right(())  => executeGuarded()
      }

    private def quietly(action: => Unit): Unit =
      try action
      catch { case NonFatal(_) => () }

    // No non-fatal exception leaves this method. Every unsuccessful path goes through `settle`.
    private def executeGuarded(): SourceRunResult = {
      var fileSystem: Option[FileSystem] = None
      val decided: Option[Stop] =
        try {
          Files.createDirectories(runDir)
          val fs = FileSystem.get(new java.net.URI("file:///"), LocalJobConfig.forRun(runDir))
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

    private def succeed(fs: FileSystem): SourceRunResult =
      pendingOutcome match {
        case None                    => settle(fs, fail("a successful run has no rendered outcome"))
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

    private def settle(fs: FileSystem, failure: Stop): SourceRunResult = {
      val (settled, published) =
        if (completionState == CommittedState) withdraw(fs, failure) else foreign(fs, failure)
      val unwritten = writeFailureOutcome(fs, settled, published)
      val reported = unwritten.fold(settled)(cause =>
        settled.copy(detail = settled.detail + s"; run-outcome.json could not be written: $cause")
      )
      result(Some(reported), published)
    }

    private def gateAccepts(fs: FileSystem): Boolean =
      try
        PublicationGate
          .openSource(fs, hadoopRunDir, params.runId, params.snapshot, params.source)
          .isRight
      catch { case NonFatal(_) => true }

    // G6: no commit of this run happened. A completion at the final name was then written by
    // something else, and the result says only what the gate does with it.
    private def foreign(fs: FileSystem, failure: Stop): (Stop, Boolean) = {
      val target = SourcePublicationWriter.committed(hadoopRunDir)
      val present =
        try PublicationIo.raw(fs).exists(target)
        catch { case NonFatal(_) => true }
      if (!present) (failure, false)
      else {
        val accepts = gateAccepts(fs)
        (
          failure.copy(detail =
            failure.detail + "; a source-run-completion.json that this run did not commit is " +
              "present, and the source gate " + (if (accepts) "accepts" else "refuses") + " it"
          ),
          accepts
        )
      }
    }

    // Withdraws this run's commit and verifies the withdrawal. Publication is reported as
    // withdrawn only when a check shows it.
    private def withdraw(fs: FileSystem, failure: Stop): (Stop, Boolean) = {
      val target = SourcePublicationWriter.committed(hadoopRunDir)
      val revoked =
        try SourcePublicationWriter.revoke(fs, hadoopRunDir)
        catch { case NonFatal(_) => None }
      val stillCommitted =
        try PublicationIo.raw(fs).exists(target)
        catch { case NonFatal(_) => true }
      val refuses =
        try
          PublicationGate
            .openSource(fs, hadoopRunDir, params.runId, params.snapshot, params.source)
            .isLeft
        catch { case NonFatal(_) => false }
      (revoked, stillCommitted, refuses) match {
        case (Some(aside), false, true) =>
          completionState = RevokedState
          (
            failure.copy(detail =
              failure.detail + s"; publication was revoked: source-run-completion.json was " +
                s"renamed to $aside, and the source gate now refuses the run"
            ),
            false
          )
        case _ =>
          completionState = RevocationFailedState
          (
            failure.copy(detail =
              failure.detail + "; revocation failed: source-run-completion.json is " +
                (if (stillCommitted) "still committed" else "not shown to be withdrawn") +
                ", so the source gate may accept this failed run"
            ),
            true
          )
      }
    }
  }
}
