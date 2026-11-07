package scholarchain.hadoop

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.{FileAlreadyExistsException, Files, LinkOption, Path}
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.{ExecutionException, FutureTask, TimeUnit, TimeoutException}

import scala.collection.mutable
import scala.concurrent.duration.*
import scala.util.control.NonFatal

import org.apache.hadoop.fs.{FileSystem, Path => HadoopPath}
import org.apache.hadoop.mapreduce.Job
import org.apache.hadoop.mapreduce.lib.input.MultipleInputs
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat

import scholarchain.domain.{
  Enc,
  ExportEvidenceClass,
  ExportLevel,
  ExportTable,
  GraphExportCanonical,
  GraphExportContent,
  GraphExportFile,
  GraphExportJobCompletions,
  GraphExportManifest,
  GraphExportPartition,
  GraphExportPartitions,
  GraphExportRun,
  GraphExportTable,
  GraphExportUpstreamRun,
  IdHash,
  RunId,
  SourceType,
  UnsignedUtf8,
  ValidationError,
  WireJson,
  WireValue
}

// The J09 driver (Phase 4J): GraphCandidateExportJob over exactly one committed DBLP pipeline run.
// Every refusal is decided before the run directory exists, so a refused run writes nothing (14 B-6,
// 16 C-2). After the run directory exists, only a job or finalization failure can occur: FAILED,
// BOUND_EXCEEDED or a timeout, with nothing published and a written outcome. The commit point is the
// single atomic rename of `_graph-export-manifest.json.tmp` to `graph-export-manifest.json`. The
// contract is the J09 section of modules/hadoop/JOBS.md. Nothing here deletes anything.

/** The one upstream DBLP run: its run directory and RunId. Its snapshot is J09's own `snapshot`
  * parameter, passed to the gate (16 C-10 (e)), so a J09 snapshot other than the upstream's label
  * is REFUSED `UPSTREAM_REFUSED` / `WRONG_SNAPSHOT`.
  */
final case class ExportUpstreamRun(runDir: Path, runId: RunId)

/** Every bound of a J09 run (12 section 5, 19 S-5). Each is an explicit run parameter, recorded in
  * the run manifest, and none is evaluated for corpus scale.
  *
  * @param maxExportBytes
  *   the export files' total size, checked after the job and before the masked digest; above it the
  *   run ends BOUND_EXCEEDED with bound MAX_EXPORT_BYTES. A value above
  *   `GraphExportLimits.MaxListedExportBytes` is REFUSED `INVALID_PARAMETER`.
  */
final case class GraphExportBounds(
    maxInputBytes: Long,
    maxInputRecords: Long,
    maxRecordBytes: Long,
    maxPartitions: Int,
    maxWorkDirBytes: Long,
    maxExportBytes: Long,
    deadline: FiniteDuration,
    killGrace: FiniteDuration,
    watchdogInterval: FiniteDuration
)

object GraphExportBounds {
  private val MiB = 1024L * 1024L

  /** The design's values, for bounded local testing only. */
  val design: GraphExportBounds = GraphExportBounds(
    maxInputBytes = 64L * MiB,
    maxInputRecords = 2000000L,
    maxRecordBytes = 8L * MiB,
    maxPartitions = 1024,
    maxWorkDirBytes = 256L * MiB,
    maxExportBytes = GraphExportLimits.MaxListedExportBytes,
    deadline = 180.seconds,
    killGrace = 10.seconds,
    watchdogInterval = 250.millis
  )
}

/** One J09 run's parameters (12 section 1). `runId` is injectable, for parity runs. There is no
  * evidence-class parameter: the class is the upstream's. `snapshot` must be the upstream's label.
  * `baseCommit` is the 40-hex commit recorded as the manifest's `producingCommit`.
  */
final case class GraphExportParams(
    upstream: ExportUpstreamRun,
    snapshot: String,
    runId: RunId,
    runRoot: Path,
    baseCommit: String,
    treeStatement: String,
    splitBytes: Long,
    reducers: Int,
    bounds: GraphExportBounds
)

/** J09's seams. Production uses [[GraphExportSeams.production]], where every hook does nothing.
  * Each places a fault at an exact protocol step, with no sleep and no race.
  *
  * @param beforeCreate
  *   after every refusal check, before the run directory is created (the occupancy window, 16 C-8).
  * @param afterJob
  *   after the job succeeded and its counters held, before U2.
  * @param beforeStage
  *   after the export was verified and its job completion written, before U3 and the staging.
  * @param beforeFinalSample
  *   after the manifest is staged, before the final sample.
  * @param afterCommit
  *   right after the commit rename, before the in-run check.
  * @param beforePrescan
  *   after U1 and steps 6 to 8, before the pre-scan reads the consumed upstream files (step 9). Its
  *   argument is the upstream run directory, not this run's. Test-only; the default does nothing.
  *   It places a change between the gate's read and the pre-scan's read, which the pre-scan refuses
  *   as REFUSED `UPSTREAM_CHANGED`.
  */
final case class GraphExportSeams(
    control: Job => JobControl,
    customize: Job => Unit,
    beforeCreate: Path => Unit,
    afterJob: Path => Unit,
    beforeStage: Path => Unit,
    beforeFinalSample: Path => Unit,
    afterCommit: Path => Unit,
    beforePrescan: Path => Unit = _ => ()
)

object GraphExportSeams {
  val production: GraphExportSeams = GraphExportSeams(
    new HadoopJobControl(_),
    _ => (),
    _ => (),
    _ => (),
    _ => (),
    _ => (),
    _ => ()
  )
}

/** The typed identity of an `UPSTREAM_COUNT_MISMATCH` (16 C-4). Step 7 holds C1 to C6, from
  * counters, the run completion and the outcome only; step 10 holds L1 to L7, from the pre-scan.
  * Each list is evaluated in order, and the first failure is reported (17 L1).
  */
enum CountIdentity(val wire: String) {
  case C1BudgetEmitted extends CountIdentity("C1_BUDGET_EMITTED")
  case C2OutcomeBudget extends CountIdentity("C2_OUTCOME_BUDGET")
  case C3EmittedPair extends CountIdentity("C3_EMITTED_PAIR")
  case C4TeamsWorks extends CountIdentity("C4_TEAMS_WORKS")
  case C5OutcomeTeams extends CountIdentity("C5_OUTCOME_TEAMS")
  case C6SoloZero extends CountIdentity("C6_SOLO_ZERO")
  case L1Works extends CountIdentity("L1_WORKS")
  case L2Teams extends CountIdentity("L2_TEAMS")
  case L3Authorships extends CountIdentity("L3_AUTHORSHIPS")
  case L4PairsLines extends CountIdentity("L4_PAIRS_LINES")
  case L5PairsRederived extends CountIdentity("L5_PAIRS_REDERIVED")
  case L6Solo extends CountIdentity("L6_SOLO")
  case L7Zero extends CountIdentity("L7_ZERO")
}

/** The bound a BOUND_EXCEEDED J09 run names. */
enum GraphExportBoundKind(val wire: String) {
  case MaxExportBytes extends GraphExportBoundKind("MAX_EXPORT_BYTES")
  case MaxWorkDirBytes extends GraphExportBoundKind("MAX_WORK_DIR_BYTES")
}

/** The result of a J09 run. Tests assert these typed fields, never `detail`.
  *
  * @param refusal
  *   the code of a REFUSED run. Every REFUSED run wrote nothing.
  * @param innerReason
  *   for `UPSTREAM_REFUSED`, the gate's reason; for FAILED `UPSTREAM_CHANGED` from a gate refusal
  *   at U2 or U3, and for FAILED `EXPORT_CHECK_REFUSED`, the gate's reason too.
  * @param identity
  *   for `UPSTREAM_COUNT_MISMATCH`, the first failing count identity.
  * @param failureReason
  *   the typed reason of a FAILED run (`GraphExportFailure`).
  * @param boundKind
  *   the bound of a BOUND_EXCEEDED run.
  * @param runDir
  *   the run directory, or null when the parameters could not name one.
  * @param exportRunCompletion
  *   `NOT_STAGED`, `STAGED_NOT_COMMITTED`, `COMMITTED`, `REVOKED` or `REVOCATION_FAILED`.
  * @param exportPublished
  *   true while this run's manifest is committed and was not shown to be withdrawn.
  */
final case class GraphExportRunResult(
    outcome: RunOutcome,
    detail: String,
    refusal: Option[String],
    innerReason: Option[String],
    identity: Option[CountIdentity],
    failureReason: Option[GraphExportFailure],
    boundKind: Option[GraphExportBoundKind],
    runId: RunId,
    runDir: Path,
    evidenceClass: Option[String],
    killStates: Vector[KillState],
    jobs: Vector[JobReport],
    exportBytes: Option[Long],
    peakWorkDirBytes: Long,
    workDirOvershootBytes: Long,
    exportPublished: Boolean,
    exportRunCompletion: String,
    exportManifestSha256: Option[String]
)

/** Runs J09 in local mode. See the J09 section of `modules/hadoop/JOBS.md`.
  *
  * Order, before any write (14 B-8 as amended by 16 C-3, C-4 and 19 S-7): parameters; unsafe paths;
  * nested directories; an occupied run directory; the upstream through `openDblpRunForExport` (U1);
  * J08 DUPLICATE; the counter and completion identities; the listed input size; the pre-scan; the
  * line-count identities. Then the run directory is created fail-if-exists (19 S-4), the run
  * manifest written, the job run and checked, the upstream opened again (U2), the export verified
  * (line counts, the export-bytes bound, masked digests) and its job completion written, the
  * upstream opened again (U3), the manifest staged, the final sample taken, the commit renamed, and
  * the export read back through the in-run check. Every unsuccessful path after the run directory
  * exists ends in `settle`.
  */
object GraphExportPipeline {

  val OutcomeSchemaVersion: String = GraphExportRunOutcomeCodec.SchemaVersion
  val ManifestSchemaVersion = "graph-export-run-manifest-v1"

  val RunManifestFile: String = DblpPipeline.RunManifestFile
  val RunOutcomeFile: String = DblpPipeline.RunOutcomeFile

  val NotStagedState: String = DblpPipeline.NotStagedState
  val StagedState: String = DblpPipeline.StagedState
  val CommittedState: String = DblpPipeline.CommittedState
  val RevokedState: String = DblpPipeline.RevokedState
  val RevocationFailedState: String = DblpPipeline.RevocationFailedState

  /** Refusal codes of a J09 run (14 B-8, 16 C-8, C-9, 19 S-4, S-5). Each is decided before the run
    * directory exists, so nothing is written.
    */
  object Refusal {
    val InvalidParameter = "INVALID_PARAMETER"
    val UnsafeRunPath = "UNSAFE_RUN_PATH"
    val UpstreamSetInvalid = "UPSTREAM_SET_INVALID"
    val RunDirectoryOccupied = "RUN_DIRECTORY_OCCUPIED"
    val UpstreamRefused = "UPSTREAM_REFUSED"
    val UpstreamDuplicatePairs = "UPSTREAM_DUPLICATE_PAIRS"
    val UpstreamCountMismatch = "UPSTREAM_COUNT_MISMATCH"
    val InputLimitExceeded = "INPUT_LIMIT_EXCEEDED"
    val UpstreamChanged = "UPSTREAM_CHANGED"
    val RecordLimitExceeded = "RECORD_LIMIT_EXCEEDED"
    val UpstreamLineTooLarge = "UPSTREAM_LINE_TOO_LARGE"
    val UpstreamDecodeFailed = "UPSTREAM_DECODE_FAILED"
    val UpstreamSourceMismatch = "UPSTREAM_SOURCE_MISMATCH"
    val PartitionLimitExceeded = "PARTITION_LIMIT_EXCEEDED"

    /** Outside the B-8 order: an unexpected non-fatal exception before the run directory was
      * created that no step maps (an upstream read failure is `UPSTREAM_REFUSED` / `READ_FAILED`
      * instead). The detail names the exception class. Nothing is written.
      */
    val PreconditionFailed = "PRECONDITION_FAILED"
  }

  private val PollInterval = 100.millis

  def run(
      params: GraphExportParams,
      seams: GraphExportSeams = GraphExportSeams.production
  ): GraphExportRunResult =
    new ExportRun(params, seams).execute()

  private final case class Stop(
      outcome: RunOutcome,
      detail: String,
      refusal: Option[String] = None,
      inner: Option[String] = None,
      identity: Option[CountIdentity] = None,
      reason: Option[GraphExportFailure] = None,
      bound: Option[GraphExportBoundKind] = None
  )

  private type Step[A] = Either[Stop, A]

  /** One upstream file J09 reads: a table's part file, or (table None) a J01 `mentions` file whose
    * lines are only counted.
    */
  private final case class Consumed(
      table: Option[ExportTable],
      job: String,
      output: NamedOutput,
      file: PublishedFile,
      path: HadoopPath
  )

  /** One consumed file as the pre-scan measured it, in one read. */
  private final case class Scanned(
      consumed: Consumed,
      bytes: Long,
      sha256: String,
      lines: Long,
      maxLineBytes: Long
  )

  /** One export file as the driver measured it after the job. */
  private final case class OutputFile(
      table: ExportTable,
      path: String,
      label: String,
      bytes: Long,
      sha256: String,
      lines: Long,
      trailing: Boolean
  )

  /** An order-independent fingerprint of a line multiset: the count and two 64-bit wrapping sums of
    * each line's SHA-256 prefix. It compares the exported lines with the pre-scanned upstream lines
    * without holding either.
    */
  private final class Fingerprint {
    private val digest = MessageDigest.getInstance("SHA-256")
    var count = 0L
    var first = 0L
    var second = 0L

    def add(bytes: Array[Byte], from: Int, until: Int): Unit = {
      digest.reset()
      digest.update(bytes, from, until - from)
      val h = digest.digest()
      var a = 0L
      var b = 0L
      var i = 0
      while (i < 8) {
        a = (a << 8) | (h(i) & 0xffL)
        b = (b << 8) | (h(i + 8) & 0xffL)
        i += 1
      }
      count += 1L
      first += a
      second += b
    }

    def value: (Long, Long, Long) = (count, first, second)
  }

  /** What the pre-scan learned from the four tables' lines, in one read per file. */
  private final class Prescan(runId: String, snapshot: String, policy: String) {
    var decodeFailure: Option[String] = None
    var sourceFailure: Option[String] = None
    val partitions: mutable.Map[(ExportTable, String), Long] = mutable.Map.empty
    var teamRows = 0L
    var mentionSum: Option[Long] = Some(0L)
    var pairSum: Option[Long] = Some(0L)
    var solo = 0L
    var zero = 0L
    val prints: Map[ExportTable, Fingerprint] =
      ExportTable.values.map(t => t -> new Fingerprint).toMap

    private def add(sum: Option[Long], amount: Option[Long]): Option[Long] =
      for {
        s <- sum
        a <- amount
        r <- scala.util.Try(Math.addExact(s, a)).toOption
      } yield r

    def visitor(table: ExportTable, file: String): Array[Byte] => Unit = bytes => {
      prints(table).add(bytes, 0, bytes.length)
      val decoded = GraphExportRow
        .utf8(bytes, bytes.length)
        .toRight("is not UTF-8")
        .flatMap(GraphExportRow.decode(table, _))
        .flatMap(row => GraphExportRow.partition(row).map(row -> _))
      decoded match {
        case Left(problem) =>
          if (decodeFailure.isEmpty) decodeFailure = Some(file + ": a line " + problem)
        case Right((row, label)) =>
          GraphExportRow.sourceProblem(row, runId, snapshot, policy).foreach { problem =>
            if (sourceFailure.isEmpty) sourceFailure = Some(file + ": " + problem)
          }
          partitions.update((table, label), partitions.getOrElse((table, label), 0L) + 1L)
          row match {
            case GraphExportRow.Team(t) =>
              teamRows += 1L
              mentionSum = add(mentionSum, Some(t.teamSize.toLong))
              pairSum = add(pairSum, PairBudget.pairsOf(t.teamSize.toLong))
              if (t.teamSize == 1) solo += 1L
              if (t.teamSize == 0) zero += 1L
            case _ => ()
          }
      }
    }

    def labels: Set[String] = partitions.keySet.map(_._2).toSet

    def rows(table: ExportTable): Long =
      partitions.collect { case ((t, _), n) if t == table => n }.sum
  }

  private final class ExportRun(params: GraphExportParams, seams: GraphExportSeams) {
    private val bounds = params.bounds
    private val started = Instant.now()

    private val runDir: Path =
      try
        params.runRoot
          .resolve("snapshot=" + params.snapshot)
          .resolve("run=" + params.runId.value)
          .toAbsolutePath
          .normalize
      catch { case NonFatal(_) => null }

    private lazy val hadoopRunDir = new HadoopPath(runDir.toUri)
    private lazy val exportRoot = GraphExportLayout.exportRoot(hadoopRunDir)
    private lazy val upstreamDir: Path = params.upstream.runDir.toAbsolutePath.normalize
    private lazy val hadoopUpstreamDir = new HadoopPath(upstreamDir.toUri)

    private var watchdog: WorkDirWatchdog = null
    private var reports = Vector.empty[JobReport]
    private var killStates = Vector.empty[KillState]
    private var bound: GraphExportUpstreamEvidence = null
    private var consumed = Vector.empty[Consumed]
    private var scanned = Vector.empty[Scanned]
    private var prescan: Prescan = null
    private var outputs = Vector.empty[OutputFile]
    private var digests = Map.empty[ExportTable, String]
    private var exportBytes: Option[Long] = None
    private var jobCompletionSha256: String = null
    private var manifestWritten = false
    private var stagedManifest: Option[HadoopPath] = None
    private var manifestSha256: Option[String] = None
    private var completionState = NotStagedState
    private var pendingOutcome: Option[(String, Long)] = None

    private def noteKill(state: KillState): Unit = killStates = killStates :+ state
    private def refuse(code: String, detail: String, inner: Option[String] = None): Stop =
      Stop(RunOutcome.Refused, detail, Some(code), inner)
    private def failed(reason: GraphExportFailure, detail: String, inner: Option[String] = None) =
      Stop(RunOutcome.Failed, reason.wire + ": " + detail, inner = inner, reason = Some(reason))
    private def fail(detail: String): Stop = Stop(RunOutcome.Failed, detail)
    private def invariant(detail: String): Stop =
      failed(GraphExportFailure.InvariantMismatch, detail)
    private def exceeded(kind: GraphExportBoundKind, detail: String): Stop =
      Stop(RunOutcome.BoundExceeded, kind.wire + ": " + detail, bound = Some(kind))
    private def mismatch(identity: CountIdentity, detail: String): Stop =
      Stop(
        RunOutcome.Refused,
        identity.wire + ": " + detail,
        Some(Refusal.UpstreamCountMismatch),
        identity = Some(identity)
      )

    private def first(errors: Vector[ValidationError]): String =
      errors.headOption.map(e => e.path + " " + e.message).getOrElse("no detail")

    // ---- step 1: parameters --------------------------------------------------------------------

    private def checkParameters(): Step[Unit] = {
      val invalid = (detail: String) => Left(refuse(Refusal.InvalidParameter, detail))
      val positive = Vector(
        "maxInputBytes" -> bounds.maxInputBytes,
        "maxInputRecords" -> bounds.maxInputRecords,
        "maxRecordBytes" -> bounds.maxRecordBytes,
        "maxPartitions" -> bounds.maxPartitions.toLong,
        "maxWorkDirBytes" -> bounds.maxWorkDirBytes,
        "maxExportBytes" -> bounds.maxExportBytes,
        "deadline" -> bounds.deadline.toMillis,
        "killGrace" -> bounds.killGrace.toMillis,
        "watchdogInterval" -> bounds.watchdogInterval.toMillis
      ).collectFirst { case (name, value) if value <= 0L => name }
      if (
        params.upstream == null || params.upstream.runDir == null || params.upstream.runId == null
      )
        invalid("exactly one upstream, with a run directory and a RunId, is required")
      else if (!DblpPipeline.isSafeLabel(params.snapshot))
        invalid("the snapshot label must be a token that is safe in a path")
      else if (params.runId == null || params.runRoot == null || runDir == null)
        invalid("a RunId and a run root are required")
      else if (!GraphExportRun.isCommit(params.baseCommit))
        invalid("the base commit must be 40 lowercase hex characters")
      else if (params.treeStatement == null || params.treeStatement.isBlank)
        invalid("the tree statement is required")
      else if (params.splitBytes <= 0L) invalid("the split size must be positive")
      else if (params.reducers <= 0) invalid("the reducer count must be positive")
      else if (positive.isDefined) invalid(positive.get + " must be positive")
      else if (bounds.maxExportBytes > GraphExportLimits.MaxListedExportBytes)
        invalid(
          "maxExportBytes " + bounds.maxExportBytes + " is above the gate's bound " +
            GraphExportLimits.MaxListedExportBytes
        )
      else Right(())
    }

    // ---- steps 2 to 4 --------------------------------------------------------------------------

    private def checkHadoopPaths(): Step[Unit] =
      Vector("run directory" -> runDir, "upstream run directory" -> upstreamDir)
        .collectFirst(Function.unlift { case (role, path) => HadoopPathSafety.check(role, path) })
        .fold[Step[Unit]](Right(()))(unsafe => Left(refuse(Refusal.UnsafeRunPath, unsafe.detail)))

    private def checkUpstreamSet(): Step[Unit] =
      if (upstreamDir.startsWith(runDir) || runDir.startsWith(upstreamDir))
        Left(
          refuse(
            Refusal.UpstreamSetInvalid,
            "the upstream run directory and this run's directory must not contain each other"
          )
        )
      else Right(())

    private def checkOccupied(): Step[Unit] =
      if (Files.exists(runDir, LinkOption.NOFOLLOW_LINKS))
        Left(refuse(Refusal.RunDirectoryOccupied, "the run directory already exists"))
      else Right(())

    // ---- step 5: the upstream through its gate -------------------------------------------------

    private def open(fs: FileSystem): Either[PublicationRefused, GraphExportUpstreamEvidence] =
      PublicationGate.openDblpRunForExport(
        fs,
        hadoopUpstreamDir,
        params.upstream.runId,
        params.snapshot
      )

    private def counter(job: String, name: CounterName): Long = bound.outcome.counter(job, name)

    // ---- step 7: counter, completion and outcome identities (16 C-4) ---------------------------

    private def counterIdentities(): Step[Unit] = {
      val c = bound.completion
      val o = bound.outcome
      val teams = counter(JobNames.Team, DblpCounters.Teams)
      val solo = counter(JobNames.Team, DblpCounters.TeamsSolo)
      val zero = counter(JobNames.Team, DblpCounters.TeamsZeroAuthor)
      val checks: Vector[(CountIdentity, Boolean, String)] = Vector(
        (
          CountIdentity.C1BudgetEmitted,
          c.pairBudget == c.emittedPairs,
          s"completion pairBudget ${c.pairBudget} is not emittedPairs ${c.emittedPairs}"
        ),
        (
          CountIdentity.C2OutcomeBudget,
          o.pairBudget.contains(c.pairBudget),
          s"outcome pairBudget ${o.pairBudget.fold("null")(_.toString)} is not the completion's ${c.pairBudget}"
        ),
        (
          CountIdentity.C3EmittedPair,
          counter(JobNames.Pairs, DblpCounters.EmittedPair) == c.emittedPairs,
          s"J08 EMITTED_PAIR is not the completion's emittedPairs ${c.emittedPairs}"
        ),
        (
          CountIdentity.C4TeamsWorks,
          teams == counter(JobNames.Extract, DblpCounters.PublishedWorks),
          s"J07 TEAMS $teams is not J01 PUBLISHED_WORKS"
        ),
        (
          CountIdentity.C5OutcomeTeams,
          o.teams.contains(teams),
          s"outcome teams ${o.teams.fold("null")(_.toString)} is not J07 TEAMS $teams"
        ),
        (
          CountIdentity.C6SoloZero,
          scala.util.Try(Math.addExact(solo, zero)).toOption.exists(_ <= teams),
          s"J07 TEAMS_SOLO $solo + TEAMS_ZERO_AUTHOR $zero is above TEAMS $teams"
        )
      )
      checks.collectFirst { case (id, false, why) => mismatch(id, why) }.toLeft(())
    }

    // ---- steps 8 and 9: the listed input size and the pre-scan ---------------------------------

    private def consumedFiles(): Vector[Consumed] = {
      def of(
          out: PublishedOutput,
          job: String,
          named: NamedOutput,
          table: Option[ExportTable]
      ): Vector[Consumed] =
        out.completion.files
          .filter(_.path.startsWith(named.directory + "/"))
          .map(f => Consumed(table, job, named, f, new HadoopPath(out.root, f.path)))
      of(bound.extract.output, JobNames.Extract, ExtractOutputs.Works, Some(ExportTable.Works)) ++
        of(bound.extract.output, JobNames.Extract, ExtractOutputs.Mentions, None) ++
        of(bound.teams, JobNames.Team, TeamOutputs.Teams, Some(ExportTable.Teams)) ++
        of(bound.teams, JobNames.Team, TeamOutputs.Authorships, Some(ExportTable.Authorships)) ++
        of(bound.pairs, JobNames.Pairs, PairOutputs.Pairs, Some(ExportTable.Pairs))
    }

    private def inputLimit(): Step[Unit] =
      GraphExportLimits.listedBytes(consumed.map(_.file.bytes)) match {
        case Some(total) if total <= bounds.maxInputBytes => Right(())
        case total                                        =>
          Left(
            refuse(
              Refusal.InputLimitExceeded,
              "the listed upstream files hold " + total.fold("more than a Long of")(_.toString) +
                " bytes, above maxInputBytes " + bounds.maxInputBytes
            )
          )
      }

    private def linesOf(table: Option[ExportTable]): Long =
      scanned.filter(_.consumed.table == table).map(_.lines).sum

    // One read per file, checked against its listed size and hash (a difference throws, and wins:
    // REFUSED UPSTREAM_CHANGED, 16 C-9), then the decisions of 14 B-8 step 9 in order.
    private def runPrescan(fs: FileSystem): Step[Unit] = {
      val raw = PublicationIo.raw(fs)
      prescan = new Prescan(params.upstream.runId.value, params.snapshot, bound.policyVersion)
      scanned = consumed.map { c =>
        val visit = c.table.map(t => prescan.visitor(t, c.job + "/" + c.file.path))
        val (bytes, sha, lines, longest) =
          IdentifierPipeline.scanLines(raw, c.path, bounds.maxRecordBytes, visit)
        if (bytes != c.file.bytes || sha != c.file.sha256)
          throw new UpstreamChangedDuringScan(c.job + "/" + c.file.path)
        Scanned(c, bytes, sha, lines, longest)
      }
      val records = scanned.filter(_.consumed.table.isDefined).map(_.lines).sum
      val longest = if (scanned.isEmpty) 0L else scanned.map(_.maxLineBytes).max
      if (records > bounds.maxInputRecords)
        Left(
          refuse(
            Refusal.RecordLimitExceeded,
            s"the four tables hold $records lines, above maxInputRecords ${bounds.maxInputRecords}"
          )
        )
      else if (longest > bounds.maxRecordBytes)
        Left(
          refuse(
            Refusal.UpstreamLineTooLarge,
            s"an upstream line holds $longest bytes, above maxRecordBytes ${bounds.maxRecordBytes}"
          )
        )
      else if (prescan.decodeFailure.isDefined)
        Left(refuse(Refusal.UpstreamDecodeFailed, prescan.decodeFailure.get))
      else if (prescan.sourceFailure.isDefined)
        Left(refuse(Refusal.UpstreamSourceMismatch, prescan.sourceFailure.get))
      else if (prescan.labels.size > bounds.maxPartitions)
        Left(
          refuse(
            Refusal.PartitionLimitExceeded,
            s"the rows name ${prescan.labels.size} partitions, above maxPartitions ${bounds.maxPartitions}"
          )
        )
      else Right(())
    }

    // ---- step 10: line-count and re-derived identities (16 C-4) --------------------------------

    private def lineIdentities(): Step[Unit] = {
      val works = linesOf(Some(ExportTable.Works))
      val teams = linesOf(Some(ExportTable.Teams))
      val authorships = linesOf(Some(ExportTable.Authorships))
      val pairs = linesOf(Some(ExportTable.Pairs))
      val mentions = linesOf(None)
      val publishedMentions = counter(JobNames.Extract, DblpCounters.PublishedMentions)
      val checks: Vector[(CountIdentity, Boolean, String)] = Vector(
        (
          CountIdentity.L1Works,
          works == counter(JobNames.Extract, DblpCounters.PublishedWorks),
          s"works lines $works are not J01 PUBLISHED_WORKS"
        ),
        (
          CountIdentity.L2Teams,
          teams == counter(JobNames.Team, DblpCounters.Teams),
          s"teams lines $teams are not J07 TEAMS"
        ),
        (
          CountIdentity.L3Authorships,
          prescan.mentionSum.contains(authorships) && authorships == publishedMentions &&
            authorships == mentions,
          s"authorships lines $authorships, the sum of teamSize, J01 PUBLISHED_MENTIONS " +
            s"$publishedMentions and mentions lines $mentions are not all equal"
        ),
        (
          CountIdentity.L4PairsLines,
          pairs == bound.completion.emittedPairs,
          s"pairs lines $pairs are not the completion's emittedPairs ${bound.completion.emittedPairs}"
        ),
        (
          CountIdentity.L5PairsRederived,
          prescan.pairSum.contains(pairs),
          s"pairs lines $pairs are not the sum of n(n-1)/2 over the teams rows, " +
            prescan.pairSum.fold("which overflows")(_.toString)
        ),
        (
          CountIdentity.L6Solo,
          prescan.solo == counter(JobNames.Team, DblpCounters.TeamsSolo),
          s"${prescan.solo} teams rows of size 1 are not J07 TEAMS_SOLO"
        ),
        (
          CountIdentity.L7Zero,
          prescan.zero == counter(JobNames.Team, DblpCounters.TeamsZeroAuthor),
          s"${prescan.zero} teams rows of size 0 are not J07 TEAMS_ZERO_AUTHOR"
        )
      )
      checks.collectFirst { case (id, false, why) => mismatch(id, why) }.toLeft(())
    }

    // Steps 5 to 10, U1. Nothing is written.
    private def bindUpstream(fs: FileSystem): Step[Unit] =
      for {
        evidence <- open(fs).left.map(r =>
          refuse(
            Refusal.UpstreamRefused,
            "the upstream gate refused the run: " + r.reason.wire + " " + r.detail,
            Some(r.reason.wire)
          )
        )
        _ = { bound = evidence }
        _ <-
          if (counter(JobNames.Pairs, DblpCounters.Duplicate) != 0L)
            Left(
              refuse(
                Refusal.UpstreamDuplicatePairs,
                "the upstream J08 DUPLICATE is " + counter(JobNames.Pairs, DblpCounters.Duplicate)
              )
            )
          else Right(())
        _ <- counterIdentities()
        _ = consumed = consumedFiles()
        _ <- inputLimit()
        _ = seams.beforePrescan(upstreamDir)
        _ <- runPrescan(fs)
        _ <- lineIdentities()
      } yield ()

    private def beforeAnyWrite(): Step[FileSystem] =
      for {
        _ <- checkParameters()
        _ <- checkHadoopPaths()
        _ <- checkUpstreamSet()
        _ <- checkOccupied()
        fs = FileSystem.get(new java.net.URI("file:///"), LocalJobConfig.forRun(runDir))
        _ <-
          try bindUpstream(fs)
          catch {
            case changed: UpstreamChangedDuringScan =>
              Left(
                refuse(
                  Refusal.UpstreamChanged,
                  "an upstream file changed after its gate read it: " + changed.getMessage
                )
              )
            case NonFatal(e) =>
              Left(
                refuse(
                  Refusal.UpstreamRefused,
                  "the upstream could not be read: " + e.getClass.getSimpleName,
                  Some(PublicationRefusal.ReadFailed.wire)
                )
              )
          }
      } yield fs

    // 19 S-4: the parent and the leaf in separate steps; only an existing leaf is REFUSED.
    private def createRunDirectory(): Step[Unit] = {
      val createFailed = (e: Throwable) =>
        Left(
          failed(
            GraphExportFailure.RunDirectoryCreateFailed,
            "the run directory could not be created: " + e.getClass.getSimpleName
          )
        )
      (try {
        Files.createDirectories(runDir.getParent)
        Right(())
      } catch { case NonFatal(e) => createFailed(e) }).flatMap { _ =>
        try {
          Files.createDirectory(runDir)
          Right(())
        } catch {
          case _: FileAlreadyExistsException =>
            Left(refuse(Refusal.RunDirectoryOccupied, "the run directory appeared before creation"))
          case NonFatal(e) => createFailed(e)
        }
      }
    }

    // ---- U2 and U3 -----------------------------------------------------------------------------

    private def recheckUpstream(fs: FileSystem, when: String): Step[Unit] =
      open(fs) match {
        case Left(refused) =>
          Left(
            failed(
              GraphExportFailure.UpstreamChanged,
              "the upstream was refused by its gate " + when + ": " + refused.reason.wire,
              Some(refused.reason.wire)
            )
          )
        case Right(e) =>
          if (e.binding == bound.binding && e.policyVersion == bound.policyVersion) Right(())
          else
            Left(
              failed(
                GraphExportFailure.UpstreamChanged,
                "the upstream differs " + when + " from what the run read"
              )
            )
      }

    // ---- the job -------------------------------------------------------------------------------

    private def bounded[A](what: String, deadlineNanos: Long, onTimeout: () => Option[Stop])(
        body: => A
    ): Step[A] = {
      val task = new FutureTask[A](() => body)
      val thread = new Thread(task, "scholarchain-export-bounded-" + what)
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
          Left(fail(what + " failed: " + e.getCause.getClass.getSimpleName))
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

    private def workDirBreach(when: String): Stop =
      exceeded(
        GraphExportBoundKind.MaxWorkDirBytes,
        s"the work directory passed maxWorkDirBytes ${bounds.maxWorkDirBytes} $when"
      )

    private def awaitJob(control: JobControl, deadlineNanos: Long): Step[Unit] = {
      var result: Option[Step[Unit]] = None
      while (result.isEmpty) {
        if (control.isComplete) result = Some(Right(()))
        else if (watchdog.breached) {
          requestKill(control)
          result = Some(Left(workDirBreach("during the job")))
        } else if (System.nanoTime - deadlineNanos >= 0L) {
          requestKill(control)
          result = Some(Left(Stop(timedOut(), s"the job passed its deadline ${bounds.deadline}")))
        } else Thread.sleep(PollInterval.toMillis)
      }
      result.get
    }

    private def signalsDir: HadoopPath =
      new HadoopPath(
        new HadoopPath(hadoopRunDir, GraphExportJobNames.Export),
        PublicationLayout.SignalsDirName
      )

    private def failedJob(job: Job, state: String): Stop = {
      val signals = TaskSignal.read(job.getConfiguration, signalsDir)
      signals.iterator
        .flatMap(s => GraphExportFailure.reasonOf(s).map(r => (r, s)))
        .nextOption() match {
        case Some((reason, signal)) =>
          Stop(
            RunOutcome.Failed,
            signal.kind + " " + signal.detail,
            reason = Some(reason)
          )
        case None =>
          signals.headOption match {
            case Some(signal) => fail(signal.kind + ": " + signal.detail)
            case None         => fail(s"${GraphExportJobNames.Export} ended in state $state")
          }
      }
    }

    private def runJob(job: Job, deadlineNanos: Long): Step[JobReport] = {
      val control = seams.control(job)
      val guard = new SubmissionGuard
      val submitted = bounded(
        "submission",
        deadlineNanos,
        () =>
          if (guard.abandon()) None
          else {
            requestKill(control)
            Some(Stop(timedOut(), "the submission returned at its deadline, and was killed"))
          }
      ) {
        control.submit()
        if (!guard.submitted()) control.kill()
      }
      val finished = submitted.flatMap(_ => awaitJob(control, deadlineNanos))
      val report =
        JobReport(GraphExportJobNames.Export, control.jobId, control.finalState, control.counters)
      if (guard.wasSubmitted) reports = reports :+ report
      finished.flatMap { _ =>
        if (!control.succeeded) Left(failedJob(job, report.finalState))
        else {
          watchdog.sample()
          if (watchdog.breached) Left(workDirBreach("after the job"))
          else Right(report)
        }
      }
    }

    private def exportJob(): Job = {
      val job = Job.getInstance(LocalJobConfig.forRun(runDir), GraphExportJobNames.Export)
      LocalJobConfig.applyCommon(job, params.reducers)
      job.setPartitionerClass(classOf[WorkScopePartitioner])
      FileOutputFormat.setOutputPath(job, exportRoot)
      val conf = job.getConfiguration
      conf.set(JobKeys.Snapshot, params.snapshot)
      conf.set(JobKeys.RunIdKey, params.runId.value)
      conf.set(JobKeys.SignalsDir, signalsDir.toString)
      conf.setLong("mapreduce.input.fileinputformat.split.maxsize", params.splitBytes)
      GraphExportJobSettings.set(
        conf,
        params.upstream.runId.value,
        params.snapshot,
        bound.policyVersion
      )
      val read = scanned.filter(_.consumed.table.isDefined)
      if (read.isEmpty) {
        job.setInputFormatClass(classOf[PublishedLinesInputFormat])
        job.setMapperClass(classOf[WorksExportMapper])
      } else
        read.foreach { s =>
          MultipleInputs.addInputPath(
            job,
            s.consumed.path,
            classOf[PublishedLinesInputFormat],
            GraphExportMappers.of(s.consumed.table.get)
          )
        }
      job.setReducerClass(classOf[GraphExportReducer])
      LocalJobConfig.addNamedOutputs(job, ExportTable.values.map(GraphExportLayout.tableOutput))
      job
    }

    // The counter invariants, checked before anything about the job's output is trusted.
    private def checkCounters(report: JobReport): Step[Unit] = {
      val c = report.counter
      val tables = ExportTable.values.map(t => t -> linesOf(Some(t))).toMap
      val checks: Vector[(String, Long, Long)] =
        Vector(("INPUT", c(GraphExportCounters.Input), tables.values.sum)) ++
          ExportTable.values.flatMap(t =>
            Vector(
              (GraphExportCounters.input(t).name, c(GraphExportCounters.input(t)), tables(t)),
              (GraphExportCounters.exported(t).name, c(GraphExportCounters.exported(t)), tables(t))
            )
          ) ++ Vector(
            (
              "MENTIONS_IN_TEAMS",
              c(GraphExportCounters.MentionsInTeams),
              tables(ExportTable.Authorships)
            ),
            ("TEAMS_ZERO_AUTHOR", c(GraphExportCounters.TeamsZeroAuthor), prescan.zero),
            ("TEAMS_SOLO", c(GraphExportCounters.TeamsSolo), prescan.solo),
            (
              "NULL_YEAR_WORKS",
              c(GraphExportCounters.NullYearWorks),
              prescan.partitions.getOrElse((ExportTable.Works, GraphExportPartitions.NullValue), 0L)
            )
          )
      checks
        .collectFirst {
          case (name, actual, expected) if actual != expected =>
            invariant(s"counter $name is $actual, and the pre-scan expects $expected")
        }
        .toLeft(())
    }

    private def runExport(fs: FileSystem): Step[JobReport] = {
      val deadline = System.nanoTime + bounds.deadline.toNanos
      val job = exportJob()
      seams.customize(job)
      try
        for {
          report <- runJob(job, deadline)
          _ <- checkCounters(report)
        } yield report
      finally job.close()
    }

    // ---- verification of the export (12 section 6.2 step 1, 19 S-5) ---------------------------

    private def scanOutput(raw: FileSystem, path: HadoopPath, print: Fingerprint): OutputScan = {
      val digest = MessageDigest.getInstance("SHA-256")
      val stream = raw.open(path)
      val line = new ByteArrayOutputStream
      try {
        val buffer = new Array[Byte](64 * 1024)
        var total = 0L
        var lines = 0L
        var n = stream.read(buffer)
        while (n >= 0) {
          digest.update(buffer, 0, n)
          var start = 0
          var i = 0
          while (i < n) {
            if (buffer(i) == '\n'.toByte) {
              line.write(buffer, start, i - start)
              val bytes = line.toByteArray
              print.add(bytes, 0, bytes.length)
              line.reset()
              lines += 1L
              start = i + 1
            }
            i += 1
          }
          line.write(buffer, start, n - start)
          total += n.toLong
          n = stream.read(buffer)
        }
        OutputScan(total, "sha256:" + IdHash.hex(digest.digest()), lines, line.size > 0)
      } finally stream.close()
    }

    private final case class OutputScan(bytes: Long, sha256: String, lines: Long, trailing: Boolean)

    private def verifyExport(fs: FileSystem): Step[Unit] = {
      val raw = PublicationIo.raw(fs)
      val names = PublicationIo
        .filesBelow(raw, exportRoot)
        .filterNot(_ == PublicationLayout.SuccessMarker)
      val placed = names.map { name =>
        val table = ExportTable.fromWire(name.takeWhile(_ != '/'))
        name -> table.filter(t => GraphExportFile.pathProblem(t, name).isEmpty)
      }
      placed.collectFirst { case (name, None) => name } match {
        case Some(name) => Left(invariant("an unexpected file below the export root: " + name))
        case None       =>
          val prints = ExportTable.values.map(t => t -> new Fingerprint).toMap
          outputs = placed.collect { case (name, Some(table)) =>
            val scan = scanOutput(raw, new HadoopPath(exportRoot, name), prints(table))
            OutputFile(
              table,
              name,
              name.split("/", -1)(1).stripPrefix(GraphExportPartitions.Column + "="),
              scan.bytes,
              scan.sha256,
              scan.lines,
              scan.trailing
            )
          }
          val counted = outputs
            .groupBy(o => (o.table, o.label))
            .map { case (k, files) => k -> files.map(_.lines).sum }
          val expected = prescan.partitions.toMap
          if (outputs.exists(_.trailing))
            Left(invariant("an export file has bytes after its last LF"))
          else if (counted != expected)
            Left(
              invariant(
                "the exported line counts per table and partition are not the pre-scan's"
              )
            )
          else
            ExportTable.values.find(t => prints(t).value != prescan.prints(t).value) match {
              case Some(t) =>
                Left(invariant(t.wire + ": the exported lines are not the upstream lines"))
              case None =>
                GraphExportLimits.listedBytes(outputs.map(_.bytes)) match {
                  case Some(total) if total <= bounds.maxExportBytes =>
                    exportBytes = Some(total)
                    Right(())
                  case total =>
                    exportBytes = total
                    Left(
                      exceeded(
                        GraphExportBoundKind.MaxExportBytes,
                        "the export files hold " + total.fold("more than a Long of")(_.toString) +
                          " bytes, above maxExportBytes " + bounds.maxExportBytes
                      )
                    )
                }
            }
      }
    }

    // The masked digest of each table, from a second read of its files: within maxExportBytes, in
    // memory (H-C (5), R-4J-A-1). A file that changed since the first read fails the run.
    private def computeDigests(fs: FileSystem): Step[Unit] = {
      val raw = PublicationIo.raw(fs)
      val computed = ExportTable.values.map { table =>
        val lines = Vector.newBuilder[String]
        var problem: Option[String] = None
        outputs.filter(_.table == table).foreach { o =>
          val stream = raw.open(new HadoopPath(exportRoot, o.path))
          val bytes =
            try stream.readAllBytes()
            finally stream.close()
          if ("sha256:" + IdHash.hex(IdHash.sha256(bytes)) != o.sha256)
            problem = Some(o.path + " changed between two reads")
          else {
            var start = 0
            var i = 0
            while (i < bytes.length) {
              if (bytes(i) == '\n'.toByte) {
                val slice = java.util.Arrays.copyOfRange(bytes, start, i)
                GraphExportRow.utf8(slice, slice.length) match {
                  case Some(text) => lines += text
                  case None       => problem = Some(o.path + " holds a line that is not UTF-8")
                }
                start = i + 1
              }
              i += 1
            }
          }
        }
        table -> problem
          .toLeft(lines.result())
          .flatMap(l => GraphExportCanonical.digest(table, l).left.map(first))
      }
      computed.collectFirst { case (t, Left(why)) => invariant(t.wire + ": " + why) } match {
        case Some(stop) => Left(stop)
        case None       =>
          digests = computed.collect { case (t, Right(d)) => t -> d }.toMap
          Right(())
      }
    }

    private def jobInputs: Vector[InputDigest] =
      scanned
        .filter(_.consumed.table.isDefined)
        .map(s => InputDigest(s.consumed.job + "/" + s.consumed.file.path, s.bytes, s.sha256))
        .sortBy(_.path)

    private def writeJobCompletion(fs: FileSystem): Step[Unit] = {
      val completion = PublicationWriter.writeJobCompletion(
        fs,
        exportRoot,
        GraphExportJobNames.Export,
        params.runId,
        params.snapshot,
        jobInputs
      )
      val listed = completion.files.map(f => (f.path, f.bytes, f.sha256)).sortBy(_._1)
      val measured = outputs.map(o => (o.path, o.bytes, o.sha256)).sortBy(_._1)
      if (listed != measured)
        Left(invariant("the job completion does not list exactly the measured export files"))
      else
        PublicationGate
          .openJob(fs, exportRoot, GraphExportJobNames.Export, params.runId, params.snapshot)
          .left
          .map(r => invariant("the export did not pass its job checks: " + r.reason.wire))
          .map(published => jobCompletionSha256 = published.completionSha256)
    }

    // ---- the manifest --------------------------------------------------------------------------

    private def built[A](what: String)(result: Either[Vector[ValidationError], A]): Step[A] =
      result.left.map(errors => invariant(what + " is not valid: " + first(errors)))

    private def manifestOf(): Step[GraphExportManifest] = {
      def count(t: ExportTable) = prescan.rows(t)
      val tables =
        ExportTable.values.foldLeft[Step[Vector[GraphExportTable]]](Right(Vector.empty)) {
          (earlier, t) =>
            earlier.flatMap { done =>
              val labels = GraphExportPartitions.sorted(
                prescan.partitions.keys.collect { case (`t`, l) => l }.toVector
              )
              val partitions = labels.foldLeft[Step[Vector[GraphExportPartition]]](
                Right(Vector.empty)
              ) { (acc, l) =>
                acc.flatMap(ps =>
                  built("a partition")(GraphExportPartition.create(l, prescan.partitions((t, l))))
                    .map(ps :+ _)
                )
              }
              partitions.flatMap(ps =>
                built("a table")(GraphExportTable.create(t, count(t), digests(t), ps))
                  .map(done :+ _)
              )
            }
        }
      val files = UnsignedUtf8.sorted(outputs.map(_.path)).map(p => outputs.find(_.path == p).get)
      for {
        ts <- tables
        evidence <- ExportEvidenceClass
          .fromWire(bound.evidenceClass)
          .toRight(invariant("the upstream evidence class is not an export class"))
        content <- built("the content")(
          GraphExportContent.create(
            ExportLevel.Mention,
            SourceType.Dblp,
            params.snapshot,
            evidence,
            bound.policyVersion,
            GraphExportJobNames.PolicyVersion,
            ts,
            count(ExportTable.Works),
            count(ExportTable.Authorships),
            count(ExportTable.Authorships),
            count(ExportTable.Pairs),
            prescan.solo,
            prescan.zero
          )
        )
        jobs <- built("the upstream job completions")(
          GraphExportJobCompletions.create(
            bound.extract.output.completionSha256,
            bound.teams.completionSha256,
            bound.pairs.completionSha256
          )
        )
        upstream <- built("the upstream")(
          GraphExportUpstreamRun.create(
            params.upstream.runId,
            params.snapshot,
            bound.runCompletionSha256,
            jobs,
            bound.runOutcomeSha256,
            bound.runManifestSha256
          )
        )
        listed <- files.foldLeft[Step[Vector[GraphExportFile]]](Right(Vector.empty)) { (acc, o) =>
          acc.flatMap(fs =>
            built("a file")(GraphExportFile.create(o.table, o.path, o.bytes, o.sha256)).map(fs :+ _)
          )
        }
        provenance <- built("the provenance")(
          GraphExportManifest.provenanceFor(params.runId, GraphExportJobNames.PolicyVersion)
        )
        run <- built("the run section")(
          GraphExportRun.create(
            params.runId,
            params.baseCommit,
            upstream,
            jobCompletionSha256,
            listed,
            provenance
          )
        )
        manifest <- built("the manifest")(GraphExportManifest.create(content, run))
      } yield manifest
    }

    private def stage(fs: FileSystem): Step[Unit] =
      manifestOf().map { manifest =>
        val bytes = GraphExportManifest.write(manifest).getBytes(StandardCharsets.UTF_8)
        stagedManifest = Some(GraphExportPublicationWriter.stage(fs, hadoopRunDir, bytes))
        manifestSha256 = Some("sha256:" + IdHash.hex(IdHash.sha256(bytes)))
        completionState = StagedState
      }

    // ---- finalization: the accepted protocol, re-proved for J09 --------------------------------

    private def finalizeRun(fs: FileSystem): Step[Unit] = {
      seams.beforeFinalSample(runDir)
      watchdog.stop()
      val total = watchdog.sample()
      if (watchdog.breached)
        Left(workDirBreach(s"before the commit, at ${watchdog.peakBytes} bytes; nothing committed"))
      else {
        val (text, length) = successOutcome(total)
        if (total + length > bounds.maxWorkDirBytes)
          Left(
            exceeded(
              GraphExportBoundKind.MaxWorkDirBytes,
              s"the work directory holds $total bytes, and the outcome file's $length bytes would " +
                s"pass maxWorkDirBytes ${bounds.maxWorkDirBytes}; nothing committed"
            )
          )
        else {
          GraphExportPublicationWriter.commit(fs, hadoopRunDir)
          completionState = CommittedState
          pendingOutcome = Some((text, total + length))
          seams.afterCommit(runDir)
          PublicationGate
            .openGraphExportInRun(
              fs,
              hadoopRunDir,
              params.runId,
              params.snapshot,
              manifestSha256.get
            )
            .left
            .map(refused =>
              failed(
                GraphExportFailure.ExportCheckRefused,
                "the committed export did not pass the in-run check: " + refused.reason.wire,
                Some(refused.reason.wire)
              )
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
        val bytes = text.getBytes(StandardCharsets.UTF_8).length.toLong
        stable = bytes == length
        length = bytes
        rounds += 1
      }
      (text, length)
    }

    private def pipeline(fs: FileSystem): Step[Unit] =
      for {
        _ <- runExport(fs)
        _ = seams.afterJob(runDir)
        _ <- recheckUpstream(fs, "after the job")
        _ <- verifyExport(fs)
        _ <- computeDigests(fs)
        _ <- writeJobCompletion(fs)
        _ = seams.beforeStage(runDir)
        _ <- recheckUpstream(fs, "before the staging")
        _ <- stage(fs)
        _ <- finalizeRun(fs)
      } yield ()

    // ---- manifests and outcomes ----------------------------------------------------------------

    private def parameters: WireValue =
      Enc.obj(
        "maxInputBytes" -> Enc.long(bounds.maxInputBytes),
        "maxInputRecords" -> Enc.long(bounds.maxInputRecords),
        "maxRecordBytes" -> Enc.long(bounds.maxRecordBytes),
        "maxPartitions" -> Enc.int(bounds.maxPartitions),
        "maxWorkDirBytes" -> Enc.long(bounds.maxWorkDirBytes),
        "maxExportBytes" -> Enc.long(bounds.maxExportBytes),
        "deadlineMillis" -> Enc.long(bounds.deadline.toMillis),
        "killGraceMillis" -> Enc.long(bounds.killGrace.toMillis),
        "watchdogIntervalMillis" -> Enc.long(bounds.watchdogInterval.toMillis),
        "splitBytes" -> Enc.long(params.splitBytes),
        "reducers" -> Enc.int(params.reducers)
      )

    private def writeManifest(fs: FileSystem): Unit = {
      PublicationIo.writeAtomically(
        PublicationIo.raw(fs),
        new HadoopPath(hadoopRunDir, RunManifestFile),
        WireJson.render(
          Enc.obj(
            "schemaVersion" -> Enc.str(ManifestSchemaVersion),
            "runId" -> Enc.str(params.runId.value),
            "snapshot" -> Enc.str(params.snapshot),
            "evidenceClass" -> Enc.str(bound.evidenceClass),
            "upstream" -> Enc.obj(
              "runDir" -> Enc.str(upstreamDir.toString),
              "runId" -> Enc.str(params.upstream.runId.value),
              "snapshot" -> Enc.str(params.snapshot),
              "runCompletionSha256" -> Enc.str(bound.runCompletionSha256),
              "jobCompletionSha256s" -> Enc.obj(
                JobNames.Extract -> Enc.str(bound.extract.output.completionSha256),
                JobNames.Team -> Enc.str(bound.teams.completionSha256),
                JobNames.Pairs -> Enc.str(bound.pairs.completionSha256)
              ),
              "runOutcomeSha256" -> Enc.str(bound.runOutcomeSha256),
              "runManifestSha256" -> Enc.str(bound.runManifestSha256),
              "policyVersion" -> Enc.str(bound.policyVersion),
              "files" -> Enc.array(scanned)(s =>
                Enc.obj(
                  "job" -> Enc.str(s.consumed.job),
                  "output" -> Enc.str(s.consumed.output.directory),
                  "path" -> Enc.str(s.consumed.path.toUri.getPath),
                  "bytes" -> Enc.long(s.bytes),
                  "sha256" -> Enc.str(s.sha256),
                  "lines" -> Enc.long(s.lines),
                  "maxLineBytes" -> Enc.long(s.maxLineBytes)
                )
              )
            ),
            "expectedRows" -> Enc.array(
              ExportTable.values.flatMap(t =>
                GraphExportPartitions
                  .sorted(prescan.partitions.keys.collect { case (`t`, l) => l }.toVector)
                  .map(l => (t, l, prescan.partitions((t, l))))
              )
            ) { case (t, l, n) =>
              Enc.obj("table" -> Enc.str(t.wire), "partition" -> Enc.str(l), "rows" -> Enc.long(n))
            },
            "parameters" -> parameters,
            "exportPolicyVersion" -> Enc.str(GraphExportJobNames.PolicyVersion),
            "recordSchemas" -> Enc.array(ExportTable.values)(t => Enc.str(t.recordSchemaVersion)),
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
    ): WireValue = {
      val outcome = stop.fold(RunOutcome.Succeeded)(_.outcome)
      Enc.obj(
        "schemaVersion" -> Enc.str(OutcomeSchemaVersion),
        "runId" -> Enc.str(params.runId.value),
        "snapshot" -> Enc.str(params.snapshot),
        "evidenceClass" -> Enc.optional(Option(bound).map(_.evidenceClass))(Enc.str),
        "outcome" -> Enc.str(outcome.wire),
        "exitCode" -> Enc.int(outcome.exitCode),
        "detail" -> Enc.str(stop.fold("")(_.detail)),
        "failureReason" -> Enc.optional(stop.flatMap(_.reason).map(_.wire))(Enc.str),
        "innerReason" -> Enc.optional(stop.flatMap(_.inner))(Enc.str),
        "boundKind" -> Enc.optional(stop.flatMap(_.bound).map(_.wire))(Enc.str),
        "killStates" -> Enc.array(killStates)(state => Enc.str(state.wire)),
        "peakWorkDirBytes" -> Enc.long(peak),
        "maxWorkDirBytes" -> Enc.long(bounds.maxWorkDirBytes),
        "overshootBytes" -> Enc.long(Math.max(0L, peak - bounds.maxWorkDirBytes)),
        "exportBytes" -> Enc.optional(exportBytes)(Enc.long),
        "maxExportBytes" -> Enc.long(bounds.maxExportBytes),
        "exportPublished" -> Enc.bool(published),
        "exportRunCompletion" -> Enc.str(completion),
        "stagedExportManifest" -> Enc.optional(stagedManifest.map(_.toUri.getPath))(Enc.str),
        "exportManifestSha256" -> Enc.optional(manifestSha256)(Enc.str),
        "manifestWritten" -> Enc.bool(manifestWritten),
        "upstream" -> Enc.obj(
          "runId" -> Enc.str(params.upstream.runId.value),
          "snapshot" -> Enc.str(params.snapshot)
        ),
        "jobs" -> Enc.array(reports)(reportTree),
        "startedAt" -> Enc.str(started.toString),
        "endedAt" -> Enc.str(ended.toString)
      )
    }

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

    private def result(stop: Option[Stop], published: Boolean): GraphExportRunResult =
      GraphExportRunResult(
        stop.fold(RunOutcome.Succeeded)(_.outcome),
        stop.fold("")(_.detail),
        stop.flatMap(_.refusal),
        stop.flatMap(_.inner),
        stop.flatMap(_.identity),
        stop.flatMap(_.reason),
        stop.flatMap(_.bound),
        params.runId,
        runDir,
        Option(bound).map(_.evidenceClass),
        killStates,
        reports,
        exportBytes,
        if (watchdog == null) 0L else watchdog.peakBytes,
        if (watchdog == null) 0L else watchdog.overshootBytes,
        published,
        completionState,
        manifestSha256
      )

    private def prepared(fs: FileSystem): Step[Unit] =
      try {
        writeManifest(fs)
        pipeline(fs)
      } catch {
        case NonFatal(e) => Left(fail("the run stopped on " + e.getClass.getSimpleName))
      }

    def execute(): GraphExportRunResult =
      (try
        beforeAnyWrite().flatMap { fs =>
          seams.beforeCreate(runDir)
          createRunDirectory().map(_ => fs)
        }
      catch {
        // Not INVALID_PARAMETER: step 1 decides parameters without throwing, so this exception is
        // no parameter verdict. Nothing is written: the run directory does not exist yet.
        case NonFatal(e) =>
          Left(
            refuse(
              Refusal.PreconditionFailed,
              "the run could not start: an unexpected " + e.getClass.getName +
                " before the run directory was created"
            )
          )
      }) match {
        case Left(stop) => result(Some(stop), published = false)
        case Right(fs)  => executeGuarded(fs)
      }

    private def quietly(action: => Unit): Unit =
      try action
      catch { case NonFatal(_) => () }

    // No non-fatal exception leaves this method. Every unsuccessful path goes through `settle`.
    private def executeGuarded(fs: FileSystem): GraphExportRunResult = {
      val decided: Option[Stop] =
        try {
          watchdog = new WorkDirWatchdog(runDir, bounds.maxWorkDirBytes, bounds.watchdogInterval)
          watchdog.start()
          try prepared(fs).left.toOption
          finally {
            quietly(watchdog.stop())
            quietly(watchdog.sample())
          }
        } catch { case NonFatal(e) => Some(fail("the run stopped on " + e.getClass.getSimpleName)) }
      val stop = decided.orElse {
        if (watchdog == null || !watchdog.breached) None
        else Some(workDirBreach(s"after the commit, at ${watchdog.peakBytes} bytes"))
      }
      if (watchdog == null)
        watchdog = new WorkDirWatchdog(runDir, bounds.maxWorkDirBytes, bounds.watchdogInterval)
      stop match {
        case Some(failure) => settle(fs, failure)
        case None          => succeed(fs)
      }
    }

    private def succeed(fs: FileSystem): GraphExportRunResult =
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

    private def settle(fs: FileSystem, failure: Stop): GraphExportRunResult = {
      val (settled, published) =
        if (completionState == CommittedState) withdraw(fs, failure) else foreign(fs, failure)
      val unwritten = writeFailureOutcome(fs, settled, published)
      val reported = unwritten.fold(settled)(cause =>
        settled.copy(detail = settled.detail + s"; run-outcome.json could not be written: $cause")
      )
      result(Some(reported), published)
    }

    // No commit of this run happened. A manifest at the final name was placed by something else;
    // the public gate refuses it, because this run's outcome is not a committed success (G4).
    private def foreign(fs: FileSystem, failure: Stop): (Stop, Boolean) = {
      val present =
        try PublicationIo.raw(fs).exists(GraphExportPublicationWriter.committed(hadoopRunDir))
        catch { case NonFatal(_) => true }
      if (!present) (failure, false)
      else
        (
          failure.copy(detail =
            failure.detail + "; a graph-export-manifest.json that this run did not commit is " +
              "present, and openGraphExport refuses it, because this run's outcome is not a " +
              "committed success"
          ),
          false
        )
    }

    // Withdraws this run's commit and verifies the withdrawal.
    private def withdraw(fs: FileSystem, failure: Stop): (Stop, Boolean) = {
      val target = GraphExportPublicationWriter.committed(hadoopRunDir)
      val revoked =
        try GraphExportPublicationWriter.revoke(fs, hadoopRunDir)
        catch { case NonFatal(_) => None }
      val stillCommitted =
        try PublicationIo.raw(fs).exists(target)
        catch { case NonFatal(_) => true }
      val refuses =
        try
          PublicationGate
            .openGraphExportInRun(
              fs,
              hadoopRunDir,
              params.runId,
              params.snapshot,
              manifestSha256.getOrElse("")
            )
            .isLeft
        catch { case NonFatal(_) => false }
      (revoked, stillCommitted, refuses) match {
        case (Some(aside), false, true) =>
          completionState = RevokedState
          (
            failure.copy(detail =
              failure.detail + s"; publication was revoked: graph-export-manifest.json was " +
                s"renamed to $aside, and the J09 gate now refuses the run"
            ),
            false
          )
        case _ =>
          completionState = RevocationFailedState
          (
            failure.copy(detail =
              failure.detail + "; revocation failed: graph-export-manifest.json is " +
                (if (stillCommitted) "still committed" else "not shown to be withdrawn") +
                ", so a reader of the manifest alone may accept this failed run"
            ),
            true
          )
      }
    }
  }

  private final class UpstreamChangedDuringScan(detail: String) extends RuntimeException(detail)
}
