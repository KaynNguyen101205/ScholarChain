package scholarchain.hadoop

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.{CharacterCodingException, CodingErrorAction, StandardCharsets}
import java.nio.file.{Files, LinkOption, Path}
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.{ExecutionException, FutureTask, TimeUnit, TimeoutException}

import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*
import scala.util.Using
import scala.util.control.NonFatal

import org.apache.hadoop.fs.{FileSystem, Path => HadoopPath}
import org.apache.hadoop.mapreduce.Job
import org.apache.hadoop.mapreduce.lib.input.{FileInputFormat, MultipleInputs}
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat

import scholarchain.domain.{
  AuthorMention,
  Enc,
  ExactConflictKind,
  ExactIdentifierContracts,
  IdHash,
  RunId,
  SourceIdentifierNormalization,
  SourceType,
  TextNormalization,
  WireJson,
  WireValue,
  WorkRecord
}

// The identifier-run driver (Phase 4D). It runs J03 ExactIdentifierIndexJob and then J04
// ExactIdentifierJoinJob over committed upstream runs, and publishes them with the accepted
// protocol: stage, final sample, counted outcome bytes, atomic commit, in-run gate check, settle
// and withdrawal. It reuses the protocol's primitives unchanged and touches neither the DBLP nor
// the source driver. Its contract is the J03/J04 section of modules/hadoop/JOBS.md.

/** What an identifier run is evidence of. It is derived from the upstream outcomes, never given:
  * SYNTHETIC when any upstream outcome is SYNTHETIC, otherwise REAL_SAMPLE_DERIVED.
  */
enum IdentifierEvidenceClass(val wire: String) {
  case RealSampleDerived extends IdentifierEvidenceClass("REAL_SAMPLE_DERIVED")
  case Synthetic extends IdentifierEvidenceClass("SYNTHETIC")
}

object IdentifierEvidenceClass {

  /** The one rule, used by the driver and re-applied by `PublicationGate.openIdentifier` (4D L3):
    * SYNTHETIC when any upstream class is SYNTHETIC, otherwise REAL_SAMPLE_DERIVED.
    */
  def derive(upstreamClasses: Vector[String]): IdentifierEvidenceClass =
    if (upstreamClasses.contains(EvidenceClass.Synthetic.wire)) Synthetic else RealSampleDerived
}

/** One upstream run an identifier run reads: its role, run directory, RunId and snapshot. */
final case class UpstreamRun(role: UpstreamRole, runDir: Path, runId: RunId, snapshot: String)

/** Every bound of an identifier run. Each is an explicit run parameter, recorded in the run
  * manifest. None is policy, and all are unevaluated for corpus or cloud use.
  *
  * @param maxGroupObservations
  *   the `memberLimit` written into group and conflict records: at most this many observations of
  *   one scope are buffered and listed; past it the record is oversize and its digest is streamed.
  */
final case class IdentifierBounds(
    maxInputBytes: Long,
    maxInputRecords: Long,
    maxRecordBytes: Long,
    maxObservationsPerRecord: Int,
    maxGroupValues: Int,
    maxGroupBytes: Long,
    maxGroupObservations: Int,
    maxWorkDirBytes: Long,
    deadline: FiniteDuration,
    killGrace: FiniteDuration,
    watchdogInterval: FiniteDuration
)

object IdentifierBounds {
  private val MiB = 1024L * 1024L

  /** The design's values (04 §4, 08 §3, 10 N5), for bounded local testing only. */
  val design: IdentifierBounds = IdentifierBounds(
    maxInputBytes = 64L * MiB,
    maxInputRecords = 2000000L,
    maxRecordBytes = 8L * MiB,
    maxObservationsPerRecord = 25000,
    maxGroupValues = 1024,
    maxGroupBytes = 64L * MiB,
    maxGroupObservations = 1024,
    maxWorkDirBytes = 256L * MiB,
    deadline = 180.seconds,
    killGrace = 10.seconds,
    watchdogInterval = 250.millis
  )
}

/** One identifier run's parameters. `snapshot` labels only the run directory; the recommended form
  * is `<dblpSnapshot>__<sourceSnapshot>` (08 §2 L8). Every record keeps its upstream snapshot.
  *
  * @param sourceType
  *   the source of the SOURCE_NORMALIZE upstream (4H): OPENALEX (the default) or CROSSREF. Any
  *   other value, null included, is REFUSED `UPSTREAM_SET_INVALID` before any write. The gate opens
  *   the source run as this source, and every task checks every record against it and its paired
  *   policy.
  */
final case class IdentifierRunParams(
    upstreams: Vector[UpstreamRun],
    snapshot: String,
    runId: RunId,
    runRoot: Path,
    baseCommit: String,
    treeStatement: String,
    splitBytes: Long,
    reducers: Int,
    bounds: IdentifierBounds,
    sourceType: SourceType = SourceType.OpenAlex
)

/** The identifier driver's seams. Production uses [[IdentifierSeams.production]], where every hook
  * does nothing. Each places a fault at an exact protocol step, with no sleep and no race.
  *
  * @param afterIndex
  *   after J03 succeeded and its invariants held, before the upstreams are checked again.
  * @param beforeStage
  *   after J04 was published, before the last upstream check and the staging.
  * @param beforeFinalSample
  *   after the completion is staged, before the final sample.
  * @param afterCommit
  *   right after the commit, before the in-run gate check.
  */
final case class IdentifierSeams(
    control: Job => JobControl,
    customize: (String, Job) => Unit,
    afterIndex: Path => Unit,
    beforeStage: Path => Unit,
    beforeFinalSample: Path => Unit,
    afterCommit: Path => Unit
)

object IdentifierSeams {
  val production: IdentifierSeams =
    IdentifierSeams(new HadoopJobControl(_), (_, _) => (), _ => (), _ => (), _ => (), _ => ())
}

/** The result of an identifier run.
  *
  * @param refusal
  *   the refusal code of a REFUSED run, when it has one.
  * @param failureReason
  *   the INTEGRITY reason of a run FAILED on its upstream's integrity, or UPSTREAM_CHANGED.
  * @param identifierPublished
  *   true while an `identifier-run-completion.json` at its final name is accepted by the in-run
  *   check, or this run's commit was not shown to be withdrawn.
  * @param identifierRunCompletion
  *   `NOT_STAGED`, `STAGED_NOT_COMMITTED`, `COMMITTED`, `REVOKED` or `REVOCATION_FAILED`.
  */
final case class IdentifierRunResult(
    outcome: RunOutcome,
    detail: String,
    refusal: Option[String],
    failureReason: Option[String],
    runId: RunId,
    runDir: Path,
    evidenceClass: Option[IdentifierEvidenceClass],
    killStates: Vector[KillState],
    jobs: Vector[JobReport],
    maxKeyObservations: Long,
    maxGroupSubjects: Long,
    peakWorkDirBytes: Long,
    workDirOvershootBytes: Long,
    identifierPublished: Boolean,
    identifierRunCompletion: String
)

/** What the DBLP label pre-scan decided (4F `22` §4, `24` A-6, A-7). */
private[hadoop] sealed trait DblpLabelDecision

private[hadoop] object DblpLabelDecision {

  /** The bound DBLP upstream has no `works` line, so no label can be observed. */
  case object NoWorks extends DblpLabelDecision

  /** A line did not decode, or the labels are missing, mixed or outside the accepted set. */
  final case class Integrity(reason: IntegrityReason, detail: String) extends DblpLabelDecision

  /** The run's one observed DBLP label. */
  final case class Observed(label: String) extends DblpLabelDecision
}

/** Collects every `provenance.policyVersion` of a bound DBLP_EXTRACT upstream during the driver's
  * single hash-checked read of its J01 `works` and `mentions` files: each work's own label, each
  * embedded mention's label, and each `mentions` line's label. A line is strictly decoded as UTF-8,
  * then through `WorkRecord.read` or `AuthorMention.read`; a line above the driver's
  * `maxRecordBytes` is never handed to it. It keeps at most two distinct labels, the first file of
  * each, and the first file with a missing label or an undecodable line, so its memory is bounded.
  *
  * The driver decides only after the whole read and after the record-limit and line-size refusals,
  * in this order: zero `works` lines; a decode failure; a missing label, more than one distinct
  * label, or a label outside `DblpFieldAssembly.AcceptedPolicyVersions`.
  */
private[hadoop] final class DblpLabelCollector {
  private var labels = Vector.empty[(String, String)]
  private var moreLabels = false
  private var missing: Option[String] = None
  private var undecodable: Option[String] = None

  private def text(bytes: Array[Byte]): Option[String] =
    try
      Some(
        StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(bytes))
          .toString
      )
    catch { case _: CharacterCodingException => None }

  private def note(file: String, label: Option[String]): Unit =
    label match {
      case None                                        => if (missing.isEmpty) missing = Some(file)
      case Some(value) if labels.exists(_._1 == value) => ()
      case Some(value)                                 =>
        if (labels.size < 2) labels = labels :+ (value -> file) else moreLabels = true
    }

  private def decodeFailed(file: String, why: String): Unit =
    if (undecodable.isEmpty) undecodable = Some(file + ": " + why)

  // Validation messages name paths and rules, never the input text.
  private def first(errors: Vector[scholarchain.domain.ValidationError]): String =
    errors.headOption.map(e => e.path + " " + e.message).getOrElse("no detail")

  /** The line visitor of one consumed J01 file, or None for a file that carries no label. */
  def visitor(output: NamedOutput, file: String): Option[Array[Byte] => Unit] =
    if (output == ExtractOutputs.Works)
      Some(bytes =>
        text(bytes) match {
          case None       => decodeFailed(file, "a works line is not UTF-8")
          case Some(line) =>
            WorkRecord.read(line) match {
              case Left(errors) =>
                decodeFailed(file, "a works line did not decode as work-v1: " + first(errors))
              case Right(work) =>
                note(file, work.provenance.policyVersion)
                work.authors.foreach(m => note(file, m.provenance.policyVersion))
            }
        }
      )
    else if (output == ExtractOutputs.Mentions)
      Some(bytes =>
        text(bytes) match {
          case None       => decodeFailed(file, "a mentions line is not UTF-8")
          case Some(line) =>
            AuthorMention.read(line) match {
              case Left(errors) =>
                decodeFailed(
                  file,
                  "a mentions line did not decode as author-mention-v1: " + first(errors)
                )
              case Right(mention) => note(file, mention.provenance.policyVersion)
            }
        }
      )
    else None

  /** The decision, given the number of `works` lines the read counted. */
  def decide(worksLines: Long): DblpLabelDecision =
    if (worksLines == 0L) DblpLabelDecision.NoWorks
    else
      undecodable match {
        case Some(detail) =>
          DblpLabelDecision.Integrity(IntegrityReason.UpstreamDecodeFailed, detail)
        case None =>
          val accepted = DblpFieldAssembly.AcceptedPolicyVersions
          missing match {
            case Some(file) =>
              DblpLabelDecision.Integrity(
                IntegrityReason.UnsupportedUpstreamPolicy,
                file + ": a line carries no policyVersion"
              )
            case None if labels.size > 1 || moreLabels =>
              DblpLabelDecision.Integrity(
                IntegrityReason.UnsupportedUpstreamPolicy,
                "more than one DBLP label: " + labels
                  .map { case (l, f) => l + " (" + f + ")" }
                  .mkString(", ") + (if (moreLabels) ", and more" else "")
              )
            case None =>
              labels.headOption match {
                case Some((label, _)) if accepted.contains(label) =>
                  DblpLabelDecision.Observed(label)
                case Some((label, file)) =>
                  DblpLabelDecision.Integrity(
                    IntegrityReason.UnsupportedUpstreamPolicy,
                    file + ": label " + label + " is not one of " + accepted.toVector.sorted
                      .mkString(", ")
                  )
                case None =>
                  DblpLabelDecision.Integrity(
                    IntegrityReason.UnsupportedUpstreamPolicy,
                    "no DBLP label was observed"
                  )
              }
          }
      }
}

/** Runs J03 then J04 over committed upstreams, in local mode. See the J03/J04 section of
  * `modules/hadoop/JOBS.md`.
  *
  * Order: refuse what must not start; open every upstream through its gate (U1) and pre-scan the
  * consumed files; write the manifest; run J03 and check its invariants; open the upstreams again
  * (U2); publish J03; run J04 and check its invariants; publish J04; open the upstreams again (U3);
  * then stage, take the final sample, commit, and read the run back through the in-run check. Every
  * unsuccessful path ends in `settle`. Nothing here deletes anything.
  */
object IdentifierPipeline {

  val OutcomeSchemaVersion = "identifier-run-outcome-v1"
  val ManifestSchemaVersion = "identifier-run-manifest-v1"

  val RunManifestFile: String = DblpPipeline.RunManifestFile
  val RunOutcomeFile: String = DblpPipeline.RunOutcomeFile
  val JvmTmpDirName: String = DblpPipeline.JvmTmpDirName

  val NotStagedState: String = DblpPipeline.NotStagedState
  val StagedState: String = DblpPipeline.StagedState
  val CommittedState: String = DblpPipeline.CommittedState
  val RevokedState: String = DblpPipeline.RevokedState
  val RevocationFailedState: String = DblpPipeline.RevocationFailedState

  /** Refusal codes of an identifier run. */
  object Refusal {
    val UpstreamSetInvalid = "UPSTREAM_SET_INVALID"
    val UpstreamRefused = "UPSTREAM_REFUSED"
    val InputLimitExceeded = "INPUT_LIMIT_EXCEEDED"
    val RecordLimitExceeded = "RECORD_LIMIT_EXCEEDED"
    val UpstreamLineTooLarge = "UPSTREAM_LINE_TOO_LARGE"
    val UnsafeRunPath = "UNSAFE_RUN_PATH"
  }

  /** The failure reason of an upstream that changed or was withdrawn during the run. */
  val UpstreamChanged = "UPSTREAM_CHANGED"

  private val PollInterval = 100.millis

  def run(
      params: IdentifierRunParams,
      seams: IdentifierSeams = IdentifierSeams.production
  ): IdentifierRunResult =
    new IdentifierRun(params, seams).execute()

  private final case class Stop(
      outcome: RunOutcome,
      detail: String,
      refusal: Option[String] = None,
      reason: Option[String] = None
  )

  private type Step[A] = Either[Stop, A]

  /** One consumed upstream file, as the pre-scan measured it. */
  private final case class Scanned(
      role: UpstreamRole,
      output: NamedOutput,
      path: HadoopPath,
      bytes: Long,
      sha256: String,
      lines: Long,
      maxLineBytes: Long
  )

  /** One upstream, as its gate accepted it, with the source the run bound for its role. */
  private final case class Bound(run: UpstreamRun, source: SourceType, evidence: UpstreamEvidence) {
    def inputs: Vector[InputDigest] = UpstreamRoles.inputs(run.role, evidence.output)

    /** The record of this upstream, with the policy label the pre-scan observed for it. */
    def record(policy: String): UpstreamRecord =
      UpstreamRecord(
        run.role,
        source,
        run.runId.value,
        run.snapshot,
        run.runDir.toAbsolutePath.normalize.toString,
        evidence.runCompletionSha256,
        evidence.output.completionSha256,
        evidence.runOutcomeSha256,
        policy,
        evidence.evidenceClass
      )
  }

  /** The SHA-256, the line count and the longest line of one file, from one read. A final line with
    * no LF counts as a line, as `TextInputFormat` reads it.
    */
  private[hadoop] def scan(fs: FileSystem, path: HadoopPath): (Long, String, Long, Long) =
    scanLines(fs, path, 0L, None)

  /** [[scan]], and in the same read each line's bytes, LF excluded, handed to `visit`. A line above
    * `maxLineBytes` is never buffered whole or handed over, so memory stays bounded; the caller's
    * line-size refusal decides about it.
    */
  private[hadoop] def scanLines(
      fs: FileSystem,
      path: HadoopPath,
      maxLineBytes: Long,
      visit: Option[Array[Byte] => Unit]
  ): (Long, String, Long, Long) = {
    val digest = MessageDigest.getInstance("SHA-256")
    val stream = fs.open(path)
    val line = new ByteArrayOutputStream
    try {
      val buffer = new Array[Byte](64 * 1024)
      var total = 0L
      var lines = 0L
      var current = 0L
      var longest = 0L
      var n = stream.read(buffer)
      while (n >= 0) {
        digest.update(buffer, 0, n)
        var i = 0
        var start = 0
        while (i < n) {
          if (buffer(i) == '\n'.toByte) {
            lines += 1L
            longest = Math.max(longest, current)
            visit.foreach { f =>
              if (current <= maxLineBytes) {
                line.write(buffer, start, i - start)
                f(line.toByteArray)
              }
              line.reset()
            }
            current = 0L
            start = i + 1
          } else current += 1L
          i += 1
        }
        if (visit.isDefined) {
          if (current <= maxLineBytes) line.write(buffer, start, n - start) else line.reset()
        }
        total += n.toLong
        n = stream.read(buffer)
      }
      if (current > 0L) {
        lines += 1L
        longest = Math.max(longest, current)
        visit.foreach(f => if (current <= maxLineBytes) f(line.toByteArray))
      }
      (total, "sha256:" + IdHash.hex(digest.digest()), lines, longest)
    } finally stream.close()
  }

  private final class IdentifierRun(params: IdentifierRunParams, seams: IdentifierSeams) {
    private val bounds = params.bounds
    private val runDir: Path = params.runRoot
      .resolve("snapshot=" + params.snapshot)
      .resolve("run=" + params.runId.value)
      .toAbsolutePath
      .normalize
    private val hadoopRunDir = new HadoopPath(runDir.toUri)
    private val started = Instant.now()
    private val upstreams: Vector[UpstreamRun] = {
      val all = Option(params.upstreams).getOrElse(Vector.empty)
      if (all.exists(u => u == null || u.role == null)) all else all.sortBy(_.role.wire)
    }

    private var watchdog: WorkDirWatchdog = null
    private var reports = Vector.empty[JobReport]
    private var killStates = Vector.empty[KillState]
    private var bound = Vector.empty[Bound]
    private var policies = Map.empty[UpstreamRole, String]
    private var scanned = Vector.empty[Scanned]
    private var evidenceClass: Option[IdentifierEvidenceClass] = None
    private var maxKeyObservations = 0L
    private var maxGroupSubjects = 0L
    private var manifestWritten = false
    private var stagedCompletion: Option[HadoopPath] = None
    private var completionState = NotStagedState
    private var pendingOutcome: Option[(String, Long)] = None

    private def noteKill(state: KillState): Unit = killStates = killStates :+ state
    private def fail(detail: String): Stop = Stop(RunOutcome.Failed, detail)
    private def refuse(detail: String, code: Option[String] = None): Stop =
      Stop(RunOutcome.Refused, detail, code)

    // ---- refusals before any write --------------------------------------------------------------

    private def checkParameters(): Step[Unit] =
      if (!DblpPipeline.isSafeLabel(params.snapshot))
        Left(refuse("the snapshot label must be a token that is safe in a path"))
      else if (params.baseCommit == null || params.baseCommit.isBlank)
        Left(refuse("the base commit is required"))
      else if (params.treeStatement == null || params.treeStatement.isBlank)
        Left(refuse("the tree statement is required"))
      else if (params.splitBytes <= 0L) Left(refuse("the split size must be positive"))
      else if (params.reducers <= 0) Left(refuse("the reducer count must be positive"))
      else if (bounds.maxObservationsPerRecord < 1)
        Left(refuse("maxObservationsPerRecord must be at least 1"))
      else if (bounds.maxGroupObservations < 2)
        Left(refuse("maxGroupObservations must be at least 2"))
      else if (bounds.maxGroupValues < 1 || bounds.maxGroupBytes < 1L)
        Left(refuse("maxGroupValues and maxGroupBytes must be positive"))
      else checkUpstreamSet().flatMap(_ => checkHadoopPaths())

    private def checkUpstreamSet(): Step[Unit] = {
      val invalid = (detail: String) => Left(refuse(detail, Some(Refusal.UpstreamSetInvalid)))
      if (upstreams.isEmpty) invalid("an identifier run needs at least one upstream run")
      else if (upstreams.exists(u => u == null || u.role == null || u.runDir == null))
        invalid("an upstream needs a role and a run directory")
      else if (upstreams.map(_.role).distinct.size != upstreams.size)
        invalid("an identifier run reads at most one upstream run per role")
      else if (
        params.sourceType == null ||
        !IdentifierObservations.acceptedSources(UpstreamRole.SourceNormalize)(params.sourceType)
      )
        invalid(
          "the SOURCE_NORMALIZE source type must be one of " +
            IdentifierObservations
              .acceptedSources(UpstreamRole.SourceNormalize)
              .map(_.wire)
              .toVector
              .sorted
              .mkString(", ")
        )
      else if (upstreams.exists(u => u.runId == null || !DblpPipeline.isSafeLabel(u.snapshot)))
        invalid("an upstream needs a RunId and a safe snapshot label")
      else {
        val dirs = upstreams.map(_.runDir.toAbsolutePath.normalize)
        if (dirs.exists(d => d.startsWith(runDir) || runDir.startsWith(d)))
          invalid("an upstream run directory and this run's directory must not contain each other")
        else if (dirs.distinct.size != dirs.size)
          invalid("two upstreams name one run directory")
        else Right(())
      }
    }

    private def checkHadoopPaths(): Step[Unit] =
      (Vector("run directory" -> runDir) ++ upstreams.map(u =>
        (u.role.wire + " run directory") -> u.runDir.toAbsolutePath.normalize
      )).collectFirst(Function.unlift { case (role, path) =>
        HadoopPathSafety.check(role, path)
      }).fold[Step[Unit]](Right(()))(unsafe =>
        Left(Stop(RunOutcome.Refused, unsafe.detail, Some(Refusal.UnsafeRunPath)))
      )

    private def occupied(): Boolean =
      Files.exists(runDir, LinkOption.NOFOLLOW_LINKS) &&
        Using.resource(Files.list(runDir)) {
          _.iterator.asScala.exists(_.getFileName.toString != JvmTmpDirName)
        }

    // ---- upstreams ------------------------------------------------------------------------------

    /** The source the run binds for a role: DBLP, or the run's `sourceType` (4H). */
    private def sourceOf(role: UpstreamRole): SourceType =
      role match {
        case UpstreamRole.DblpExtract     => SourceType.Dblp
        case UpstreamRole.SourceNormalize => params.sourceType
        case UpstreamRole.OrcidClaims     => SourceType.Orcid
      }

    private def open(fs: FileSystem, u: UpstreamRun): Either[PublicationRefused, UpstreamEvidence] =
      PublicationGate.openIdentifierUpstream(
        fs,
        u.role,
        sourceOf(u.role),
        new HadoopPath(u.runDir.toAbsolutePath.normalize.toUri),
        u.runId,
        u.snapshot
      )

    // U1: every upstream through its gate, then the pre-scan and the bounds it decides.
    private def bindUpstreams(fs: FileSystem): Step[Unit] = {
      val opened = upstreams.map(u => u -> open(fs, u))
      opened.collectFirst { case (u, Left(r)) => (u, r) } match {
        case Some((u, refused)) =>
          Left(
            refuse(
              s"${u.role.wire}: the upstream gate refused the run: ${refused.reason.wire} " +
                refused.detail,
              Some(Refusal.UpstreamRefused)
            )
          )
        case None =>
          bound = opened.collect { case (u, Right(e)) => Bound(u, sourceOf(u.role), e) }
          evidenceClass = Some(IdentifierEvidenceClass.derive(bound.map(_.evidence.evidenceClass)))
          val total = bound.flatMap(_.inputs).map(_.bytes).sum
          if (total > bounds.maxInputBytes)
            Left(
              refuse(
                s"the consumed upstream files hold $total bytes, above maxInputBytes " +
                  bounds.maxInputBytes,
                Some(Refusal.InputLimitExceeded)
              )
            )
          else prescan(fs)
      }
    }

    private def recordOf(b: Bound): UpstreamRecord = b.record(policies(b.run.role))

    // The pre-scan, in the decision order of 4F `24` A-6: per-file size and hash (a mismatch
    // throws, and wins); the record limit; the line size; then, for a bound DBLP_EXTRACT
    // upstream, zero works lines (REFUSED UPSTREAM_SET_INVALID), a decode failure and the label
    // (FAILED INTEGRITY, driver-level). All of it precedes the manifest.
    private def prescan(fs: FileSystem): Step[Unit] = {
      val raw = PublicationIo.raw(fs)
      val labels = new DblpLabelCollector
      scanned = bound.flatMap { b =>
        UpstreamRoles.consumed(b.run.role).flatMap { output =>
          b.evidence.output.completion.files
            .filter(_.path.startsWith(output.directory + "/"))
            .map { file =>
              val path = new HadoopPath(b.evidence.output.root, file.path)
              val visit =
                if (b.run.role == UpstreamRole.DblpExtract) labels.visitor(output, file.path)
                else None
              val (bytes, sha, lines, longest) = scanLines(raw, path, bounds.maxRecordBytes, visit)
              if (bytes != file.bytes || sha != file.sha256)
                throw new UpstreamChangedDuringScan(b.run.role.wire + " " + file.path)
              Scanned(b.run.role, output, path, bytes, sha, lines, longest)
            }
        }
      }
      val read = scanned.filter(s => s.output == UpstreamRoles.read(s.role))
      val records = read.map(_.lines).sum
      val longest = if (scanned.isEmpty) 0L else scanned.map(_.maxLineBytes).max
      if (records > bounds.maxInputRecords)
        Left(
          refuse(
            s"the upstream files hold $records records, above maxInputRecords " +
              bounds.maxInputRecords,
            Some(Refusal.RecordLimitExceeded)
          )
        )
      else if (longest > bounds.maxRecordBytes)
        Left(
          refuse(
            s"an upstream line holds $longest bytes, above maxRecordBytes ${bounds.maxRecordBytes}",
            Some(Refusal.UpstreamLineTooLarge)
          )
        )
      else {
        val dblp = UpstreamRole.DblpExtract
        val decided =
          if (!bound.exists(_.run.role == dblp)) Right(None)
          else
            labels.decide(linesOf(dblp, ExtractOutputs.Works)) match {
              case DblpLabelDecision.NoWorks =>
                Left(
                  refuse(
                    s"${dblp.wire}: the upstream has no works line, so no DBLP label can be observed",
                    Some(Refusal.UpstreamSetInvalid)
                  )
                )
              case DblpLabelDecision.Integrity(reason, detail) =>
                Left(
                  Stop(
                    RunOutcome.Failed,
                    s"${IntegrityFailure.Kind} ${reason.wire}: ${dblp.wire} pre-scan: $detail",
                    reason = Some(reason.wire)
                  )
                )
              case DblpLabelDecision.Observed(label) => Right(Some(label))
            }
        decided.flatMap { observed =>
          sourceLabels(raw).map { sourced =>
            policies = bound.map { b =>
              b.run.role -> (b.run.role match {
                case UpstreamRole.DblpExtract                                => observed.get
                case UpstreamRole.SourceNormalize | UpstreamRole.OrcidClaims => sourced(b.run.role)
              })
            }.toMap
          }
        }
      }
    }

    // The label of each bound non-DBLP upstream. A source paired with exactly one label has that
    // label. An OPENALEX run may carry `openalex-slice-v1` or `openalex-slice-v2` (4C-HE-1): its
    // label is the `policyVersion` its own run manifest records, which must name this run and
    // source and be an accepted label; anything else is FAILED INTEGRITY
    // UNSUPPORTED_UPSTREAM_POLICY, driver-level, before the manifest, except that a manifest
    // naming another source or run is UPSTREAM_SOURCE_MISMATCH, the reason J03's line check gives
    // for the same forgery. J03 then holds every assertion line to that label.
    private def sourceLabels(raw: FileSystem): Step[Map[UpstreamRole, String]] =
      bound
        .filter(_.run.role != UpstreamRole.DblpExtract)
        .foldLeft[Step[Map[UpstreamRole, String]]](Right(Map.empty)) { (earlier, b) =>
          earlier.flatMap { labels =>
            val accepted = IdentifierObservations.policiesFor(b.run.role, b.source)
            val label =
              if (accepted.size == 1) Right(accepted.head) else recordedLabel(raw, b, accepted)
            label.map(l => labels + (b.run.role -> l))
          }
        }

    private def recordedLabel(raw: FileSystem, b: Bound, accepted: Set[String]): Step[String] = {
      def integrity(
          detail: String,
          reason: IntegrityReason = IntegrityReason.UnsupportedUpstreamPolicy
      ): Stop =
        Stop(
          RunOutcome.Failed,
          s"${IntegrityFailure.Kind} ${reason.wire}: ${b.run.role.wire} pre-scan: $detail",
          reason = Some(reason.wire)
        )
      val file = new HadoopPath(
        new HadoopPath(b.run.runDir.toAbsolutePath.normalize.toUri),
        RunManifestFile
      )
      // Left(true): the manifest names another source or run; Left(false): no readable label.
      val recorded: Either[Boolean, String] =
        if (!raw.exists(file)) Left(false)
        else
          WireJson.parse(PublicationIo.readText(raw, file)).toOption match {
            case Some(WireValue.WObject(fields)) =>
              val m = fields.toMap
              (m.get("source"), m.get("runId"), m.get("policyVersion")) match {
                case (Some(WireValue.WString(source)), Some(WireValue.WString(runId)), _)
                    if source != b.source.wire || runId != b.run.runId.value =>
                  Left(true)
                case (_, _, Some(WireValue.WString(policy))) => Right(policy)
                case _                                       => Left(false)
              }
            case _ => Left(false)
          }
      recorded match {
        case Right(label) if accepted.contains(label) => Right(label)
        case Right(label)                             =>
          Left(
            integrity(
              s"the run manifest records label $label, not one of " +
                accepted.toVector.sorted.mkString(", ")
            )
          )
        case Left(true) =>
          Left(
            integrity(
              "the run manifest names another source or run than the bound " + b.source.wire +
                " upstream",
              IntegrityReason.UpstreamSourceMismatch
            )
          )
        case Left(false) =>
          Left(integrity("the run manifest records no policyVersion for this run and source"))
      }
    }

    // U2 and U3: each upstream through its gate again, with the same texts and files as at U1.
    private def recheckUpstreams(fs: FileSystem, when: String): Step[Unit] =
      bound.foldLeft[Step[Unit]](Right(())) { (earlier, b) =>
        earlier.flatMap { _ =>
          open(fs, b.run) match {
            case Left(refused) =>
              Left(
                Stop(
                  RunOutcome.Failed,
                  s"$UpstreamChanged: ${b.run.role.wire} was refused by its gate $when: " +
                    refused.reason.wire,
                  reason = Some(UpstreamChanged)
                )
              )
            case Right(e) =>
              val same = e.runCompletionSha256 == b.evidence.runCompletionSha256 &&
                e.output.completionSha256 == b.evidence.output.completionSha256 &&
                e.runOutcomeSha256 == b.evidence.runOutcomeSha256 &&
                UpstreamRoles.inputs(b.run.role, e.output) == b.inputs
              if (same) Right(())
              else
                Left(
                  Stop(
                    RunOutcome.Failed,
                    s"$UpstreamChanged: ${b.run.role.wire} differs $when from what the run read",
                    reason = Some(UpstreamChanged)
                  )
                )
          }
        }
      }

    // ---- jobs -----------------------------------------------------------------------------------

    private def bounded[A](what: String, deadlineNanos: Long, onTimeout: () => Option[Stop])(
        body: => A
    ): Step[A] = {
      val task = new FutureTask[A](() => body)
      val thread = new Thread(task, "scholarchain-identifier-bounded-" + what)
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

    private def awaitJob(control: JobControl, job: String, deadlineNanos: Long): Step[Unit] = {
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

    private def signalsDir(job: String): HadoopPath =
      new HadoopPath(new HadoopPath(hadoopRunDir, job), PublicationLayout.SignalsDirName)

    // 10 N6: INTEGRITY takes precedence over a bound signal.
    private def failedJob(hadoopJob: Job, job: String, state: String): Stop =
      IdentifierFailureClassifier.classify(
        TaskSignal.read(hadoopJob.getConfiguration, signalsDir(job))
      ) match {
        case IdentifierFailureClassifier.Integrity(reason, signal) =>
          Stop(RunOutcome.Failed, signal.kind + " " + signal.detail, reason = Some(reason.wire))
        case IdentifierFailureClassifier.Bound(signal) =>
          Stop(RunOutcome.BoundExceeded, signal.kind + ": " + signal.detail)
        case IdentifierFailureClassifier.Other(signal) => fail(signal.kind + ": " + signal.detail)
        case IdentifierFailureClassifier.NoSignal      => fail(s"$job ended in state $state")
      }

    private def runJob(job: String, hadoopJob: Job, deadlineNanos: Long): Step[JobReport] = {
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
      val finished = submitted.flatMap(_ => awaitJob(control, job, deadlineNanos))
      val report = JobReport(job, control.jobId, control.finalState, control.counters)
      if (guard.wasSubmitted) reports = reports :+ report
      finished.flatMap { _ =>
        if (!control.succeeded) Left(failedJob(hadoopJob, job, report.finalState))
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

    private def newJob(job: String): Job = {
      val hadoopJob = Job.getInstance(LocalJobConfig.forRun(runDir), job)
      LocalJobConfig.applyCommon(hadoopJob, params.reducers)
      hadoopJob.setPartitionerClass(classOf[IdentifierScopePartitioner])
      FileOutputFormat.setOutputPath(hadoopJob, PublicationLayout.outputOf(hadoopRunDir, job))
      val conf = hadoopJob.getConfiguration
      conf.set(JobKeys.Snapshot, params.snapshot)
      conf.set(JobKeys.RunIdKey, params.runId.value)
      conf.set(JobKeys.SignalsDir, signalsDir(job).toString)
      conf.setLong("mapreduce.input.fileinputformat.split.maxsize", params.splitBytes)
      conf.setInt(IdentifierJobKeys.MaxObservationsPerRecord, bounds.maxObservationsPerRecord)
      conf.setInt(IdentifierJobKeys.MaxGroupValues, bounds.maxGroupValues)
      conf.setLong(IdentifierJobKeys.MaxGroupBytes, bounds.maxGroupBytes)
      conf.setInt(IdentifierJobKeys.MemberLimit, bounds.maxGroupObservations)
      upstreams.foreach { u =>
        conf.set(IdentifierJobKeys.runIdKey(u.role), u.runId.value)
        conf.set(IdentifierJobKeys.snapshotKey(u.role), u.snapshot)
        conf.set(IdentifierJobKeys.sourceKey(u.role), sourceOf(u.role).wire)
        policies.get(u.role).foreach(conf.set(IdentifierJobKeys.policyKey(u.role), _))
      }
      hadoopJob
    }

    private def indexJob(): Job = {
      val hadoopJob = newJob(IdentifierJobNames.Index)
      val read = scanned.filter(s => s.output == UpstreamRoles.read(s.role))
      if (read.isEmpty) {
        hadoopJob.setInputFormatClass(classOf[PublishedLinesInputFormat])
        hadoopJob.setMapperClass(classOf[DblpObservationMapper])
      } else
        read.foreach { s =>
          val mapper = s.role match {
            case UpstreamRole.DblpExtract     => classOf[DblpObservationMapper]
            case UpstreamRole.SourceNormalize => classOf[AssertionObservationMapper]
            case UpstreamRole.OrcidClaims     => classOf[OrcidClaimMapper]
          }
          MultipleInputs.addInputPath(hadoopJob, s.path, classOf[PublishedLinesInputFormat], mapper)
        }
      hadoopJob.setReducerClass(classOf[ObservationIndexReducer])
      LocalJobConfig.addNamedOutputs(hadoopJob, IdentifierOutputs.Index)
      if (orcidBound) LocalJobConfig.addNamedOutputs(hadoopJob, IdentifierOutputs.OrcidIndex)
      hadoopJob
    }

    /** Phase 4K: whether the run binds an ORCID_CLAIMS upstream. */
    private def orcidBound: Boolean = upstreams.exists(_.role == UpstreamRole.OrcidClaims)

    private def joinJob(index: PublishedOutput): Job = {
      val hadoopJob = newJob(IdentifierJobNames.Join)
      val listings = if (orcidBound) index.paths(IdentifierOutputs.OrcidDoiIndex) else Vector.empty
      if (listings.isEmpty) {
        hadoopJob.setInputFormatClass(classOf[PublishedLinesInputFormat])
        index
          .paths(IdentifierOutputs.Observations)
          .foreach(path => FileInputFormat.addInputPath(hadoopJob, path))
        hadoopJob.setMapperClass(classOf[ObservationJoinMapper])
      } else {
        // Phase 4K: the observations and the ORCID index lines, each through its own mapper.
        index
          .paths(IdentifierOutputs.Observations)
          .foreach(path =>
            MultipleInputs.addInputPath(
              hadoopJob,
              path,
              classOf[PublishedLinesInputFormat],
              classOf[ObservationJoinMapper]
            )
          )
        listings.foreach(path =>
          MultipleInputs.addInputPath(
            hadoopJob,
            path,
            classOf[PublishedLinesInputFormat],
            classOf[OrcidListingJoinMapper]
          )
        )
      }
      if (orcidBound) hadoopJob.getConfiguration.setBoolean(IdentifierJobKeys.OrcidBound, true)
      hadoopJob.setReducerClass(classOf[ObservationJoinReducer])
      LocalJobConfig.addNamedOutputs(hadoopJob, IdentifierOutputs.Join)
      if (orcidBound) LocalJobConfig.addNamedOutputs(hadoopJob, IdentifierOutputs.OrcidJoin)
      hadoopJob
    }

    private def linesOf(role: UpstreamRole, output: NamedOutput): Long =
      scanned.filter(s => s.role == role && s.output == output).map(_.lines).sum

    // The driver's J03 invariants, all checked before J03 is published.
    private def checkIndex(report: JobReport): Step[Unit] = {
      val c = report.counter
      val input = c(IdentifierCounters.Input)
      val accepted = c(IdentifierCounters.Accepted)
      val rejected = c(IdentifierCounters.Rejected)
      val read = scanned.filter(s => s.output == UpstreamRoles.read(s.role)).map(_.lines).sum
      val observed = scholarchain.domain.ExactIdentifierRules.indexable
        .map(ns => c(IdentifierCounters.observations(ns)))
        .sum
      val published = c(IdentifierCounters.PublishedObservations)
      val repeats = c(IdentifierCounters.IdenticalRepeat)
      if (input != read)
        Left(fail(s"PLAN_RECORD_MISMATCH: J03 read $input lines, and the pre-scan counted $read"))
      else if (input != accepted + rejected)
        Left(fail(s"INPUT $input is not ACCEPTED $accepted + REJECTED $rejected"))
      else if (rejected != c(IdentifierCounters.RejectTooManyObservations))
        Left(fail(s"REJECTED $rejected is not REJECT_TOO_MANY_OBSERVATIONS"))
      else if (
        input != c(IdentifierCounters.InputDblpWorks) + c(
          IdentifierCounters.InputSourceAssertions
        ) +
          c(IdentifierCounters.InputOrcidClaims)
      )
        Left(fail("INPUT is not INPUT_DBLP_WORKS + INPUT_SOURCE_ASSERTIONS + INPUT_ORCID_CLAIMS"))
      else if (
        c(IdentifierCounters.InputOrcidClaims) != c(IdentifierCounters.OrcidClaimsIndexed) +
          c(IdentifierCounters.OrcidClaimsRedactedDoi) + c(IdentifierCounters.OrcidClaimsDoiNone) +
          c(IdentifierCounters.OrcidClaimsDoiMalformed) + c(
            IdentifierCounters.OrcidClaimsDoiConflict
          )
      )
        Left(fail("INPUT_ORCID_CLAIMS is not the sum of the ORCID claim outcomes"))
      else if (
        c(IdentifierCounters.InputOrcidClaims) != linesOf(
          UpstreamRole.OrcidClaims,
          SourceOutputs.Claims
        )
      )
        Left(fail("INPUT_ORCID_CLAIMS is not the line count of the gated J02 claims"))
      else if (
        c(IdentifierCounters.PublishedOrcidIndex) != c(IdentifierCounters.OrcidClaimsIndexed)
      )
        Left(fail("PUBLISHED_ORCID_INDEX is not ORCID_CLAIMS_INDEXED"))
      else if (
        c(IdentifierCounters.OrcidClaimsDoiNoneNonSelf) > c(
          IdentifierCounters.OrcidClaimsDoiNone
        ) ||
        c(IdentifierCounters.OrcidClaimsWithNonSelfDoi) > c(IdentifierCounters.InputOrcidClaims)
      )
        Left(fail("an ORCID non-self DOI count passes its total"))
      else if (
        c(IdentifierCounters.DblpMentionsSeen) != linesOf(
          UpstreamRole.DblpExtract,
          ExtractOutputs.Mentions
        )
      )
        Left(fail("DBLP_MENTIONS_SEEN is not the line count of the gated J01 mentions"))
      else if (observed != published + repeats)
        Left(
          fail(
            s"the mappers' observations $observed are not PUBLISHED_OBSERVATIONS $published + " +
              s"IDENTICAL_REPEAT $repeats"
          )
        )
      else if (c(IdentifierCounters.SchemaFailure) != 0L) Left(fail("SCHEMA_FAILURE is not 0"))
      else Right(())
    }

    // The driver's J04 invariants, all checked before J04 is published.
    private def checkJoin(report: JobReport, index: JobReport): Step[Unit] = {
      val c = report.counter
      val input = c(IdentifierCounters.Input)
      val published = index.counter(IdentifierCounters.PublishedObservations)
      val kinds = ExactConflictKind.values.map(k => c(IdentifierCounters.conflicts(k))).sum
      if (input != published)
        Left(fail(s"J04 read $input observations, and J03 published $published"))
      else if (c(IdentifierCounters.Accepted) != input) Left(fail("J04 ACCEPTED is not its INPUT"))
      else if (c(IdentifierCounters.EmittedPair) != 0L) Left(fail("EMITTED_PAIR is not 0"))
      else if (
        c(IdentifierCounters.Groups) + c(IdentifierCounters.SingleSubjectKeys) != c(
          IdentifierCounters.ValueKeys
        )
      )
        Left(fail("GROUPS + SINGLE_SUBJECT_KEYS is not VALUE_KEYS"))
      else if (c(IdentifierCounters.Conflict) != kinds)
        Left(fail("CONFLICT is not the sum of CONFLICTS_<kind>"))
      else if (
        c(IdentifierCounters.OrcidIndexRead) != index.counter(
          IdentifierCounters.PublishedOrcidIndex
        )
      )
        Left(fail("J04 read ORCID index lines that J03 did not publish"))
      else if (c(IdentifierCounters.OrcidListingsJoined) != c(IdentifierCounters.OrcidIndexRead))
        Left(fail("ORCID_LISTINGS_JOINED is not ORCID_INDEX_READ"))
      else if (
        c(IdentifierCounters.OrcidClaimsWithDblpWork) + c(IdentifierCounters.OrcidClaimsOrcidOnly) >
          c(IdentifierCounters.OrcidListingsJoined) ||
          c(IdentifierCounters.OrcidOnlyDoiKeys) > c(IdentifierCounters.OrcidDoiKeys) ||
          c(IdentifierCounters.OrcidDoiKeysWithDblp) > c(IdentifierCounters.OrcidDoiKeys) ||
          c(IdentifierCounters.OrcidDoiKeysMultiHolder) > c(IdentifierCounters.OrcidDoiKeys) ||
          c(IdentifierCounters.OrcidDoiKeys) > c(IdentifierCounters.OrcidListingsJoined) ||
          c(IdentifierCounters.OrcidRepeatListings) > c(IdentifierCounters.OrcidListingsJoined)
      )
        Left(fail("an ORCID listing count passes its total"))
      else if (c(IdentifierCounters.SchemaFailure) != 0L) Left(fail("SCHEMA_FAILURE is not 0"))
      else Right(())
    }

    private def publish(
        fs: FileSystem,
        job: String,
        inputs: Vector[InputDigest]
    ): Step[PublishedOutput] = {
      val output = PublicationLayout.outputOf(hadoopRunDir, job)
      PublicationWriter.writeJobCompletion(fs, output, job, params.runId, params.snapshot, inputs)
      PublicationGate
        .openJob(fs, output, job, params.runId, params.snapshot)
        .left
        .map(refused => fail(s"$job did not pass the gate: ${refused.reason.wire}"))
    }

    private def numberField(line: String, name: String): Option[Long] =
      WireJson.parse(line).toOption.flatMap {
        case WireValue.WObject(fields) =>
          fields.collectFirst { case (`name`, WireValue.WNumber(v)) => v.toLong }
        case _ => None
      }

    private def mergeStats(fs: FileSystem, published: PublishedOutput, name: String)(
        merge: Long => Unit
    ): Unit = {
      val raw = PublicationIo.raw(fs)
      published
        .paths(IdentifierOutputs.Stats)
        .foreach(path =>
          PublicationIo.forEachLine(raw, path) { line =>
            if (line.contains("\"kind\":\"key\"")) numberField(line, name).foreach(merge)
          }
        )
    }

    private def timed[A](job: String)(body: Long => Step[A]): Step[A] =
      body(System.nanoTime + bounds.deadline.toNanos)

    private def runIndex(fs: FileSystem): Step[(PublishedOutput, JobReport)] =
      timed(IdentifierJobNames.Index) { deadline =>
        val hadoopJob = indexJob()
        seams.customize(IdentifierJobNames.Index, hadoopJob)
        try
          for {
            report <- runJob(IdentifierJobNames.Index, hadoopJob, deadline)
            _ <- checkIndex(report)
            _ = seams.afterIndex(runDir)
            _ <- recheckUpstreams(fs, "after J03")
            published <- publish(fs, IdentifierJobNames.Index, bound.flatMap(_.inputs))
            _ = mergeStats(fs, published, "observations")(v =>
              maxKeyObservations = Math.max(maxKeyObservations, v)
            )
          } yield (published, report)
        finally hadoopJob.close()
      }

    private def runJoin(
        fs: FileSystem,
        index: PublishedOutput,
        indexReport: JobReport
    ): Step[(PublishedOutput, JobReport)] =
      timed(IdentifierJobNames.Join) { deadline =>
        val hadoopJob = joinJob(index)
        seams.customize(IdentifierJobNames.Join, hadoopJob)
        try
          for {
            report <- runJob(IdentifierJobNames.Join, hadoopJob, deadline)
            _ <- checkJoin(report, indexReport)
            published <- publish(fs, IdentifierJobNames.Join, UpstreamRoles.joinInputs(index))
            _ = mergeStats(fs, published, "subjects")(v =>
              maxGroupSubjects = Math.max(maxGroupSubjects, v)
            )
          } yield (published, report)
        finally hadoopJob.close()
      }

    // ---- finalization: the accepted protocol, re-proved for this run --------------------------

    private def finalizeRun(
        fs: FileSystem,
        index: (PublishedOutput, JobReport),
        join: (PublishedOutput, JobReport)
    ): Step[Unit] = {
      val ic = index._2.counter
      val jc = join._2.counter
      val completion = IdentifierRunCompletion(
        params.runId.value,
        params.snapshot,
        Vector(
          IdentifierJobNames.Index -> index._1.completionSha256,
          IdentifierJobNames.Join -> join._1.completionSha256
        ),
        bound.map(recordOf),
        ic(IdentifierCounters.Input),
        ic(IdentifierCounters.Accepted),
        ic(IdentifierCounters.Rejected),
        ic(IdentifierCounters.PublishedObservations),
        jc(IdentifierCounters.Groups),
        jc(IdentifierCounters.Conflict),
        0L
      )
      val staged = IdentifierPublicationWriter.stage(fs, hadoopRunDir, completion)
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
              s"commit, at ${watchdog.peakBytes} bytes; the identifier run completion was not " +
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
                s"pass maxWorkDirBytes ${bounds.maxWorkDirBytes}; the identifier run completion " +
                s"was not committed and stays staged at $staged"
            )
          )
        else {
          IdentifierPublicationWriter.commit(fs, hadoopRunDir)
          completionState = CommittedState
          pendingOutcome = Some((text, total + length))
          seams.afterCommit(runDir)
          PublicationGate
            .openIdentifierInRun(fs, hadoopRunDir, params.runId, params.snapshot)
            .left
            .map(refused =>
              fail(
                "the finished run did not pass the identifier check: " + refused.reason.wire +
                  " " + refused.detail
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
        val bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length.toLong
        stable = bytes == length
        length = bytes
        rounds += 1
      }
      (text, length)
    }

    private def pipeline(fs: FileSystem): Step[Unit] =
      for {
        _ <- bindUpstreams(fs)
        _ = writeManifest(fs)
        index <- runIndex(fs)
        join <- runJoin(fs, index._1, index._2)
        _ = seams.beforeStage(runDir)
        _ <- recheckUpstreams(fs, "before the commit")
        _ <- finalizeRun(fs, index, join)
      } yield ()

    // ---- manifests ------------------------------------------------------------------------------

    private def parameters: WireValue =
      Enc.obj(
        "maxInputBytes" -> Enc.long(bounds.maxInputBytes),
        "maxInputRecords" -> Enc.long(bounds.maxInputRecords),
        "maxRecordBytes" -> Enc.long(bounds.maxRecordBytes),
        "maxObservationsPerRecord" -> Enc.int(bounds.maxObservationsPerRecord),
        "maxGroupValues" -> Enc.int(bounds.maxGroupValues),
        "maxGroupBytes" -> Enc.long(bounds.maxGroupBytes),
        "maxGroupObservations" -> Enc.int(bounds.maxGroupObservations),
        "maxWorkDirBytes" -> Enc.long(bounds.maxWorkDirBytes),
        "deadlineMillis" -> Enc.long(bounds.deadline.toMillis),
        "killGraceMillis" -> Enc.long(bounds.killGrace.toMillis),
        "watchdogIntervalMillis" -> Enc.long(bounds.watchdogInterval.toMillis),
        "splitBytes" -> Enc.long(params.splitBytes),
        "reducers" -> Enc.int(params.reducers)
      )

    private def upstreamTree(b: Bound): WireValue = {
      val r = recordOf(b)
      Enc.obj(
        "role" -> Enc.str(r.role.wire),
        "source" -> Enc.str(r.source.wire),
        "runDir" -> Enc.str(r.runDir),
        "runId" -> Enc.str(r.runId),
        "snapshot" -> Enc.str(r.snapshot),
        "runCompletionSha256" -> Enc.str(r.runCompletionSha256),
        "jobCompletionSha256" -> Enc.str(r.jobCompletionSha256),
        "runOutcomeSha256" -> Enc.str(r.runOutcomeSha256),
        "policyVersion" -> Enc.str(r.policyVersion),
        "evidenceClass" -> Enc.str(r.evidenceClass),
        "files" -> Enc.array(scanned.filter(_.role == r.role))(s =>
          Enc.obj(
            "output" -> Enc.str(s.output.directory),
            "path" -> Enc.str(s.path.toUri.getPath),
            "bytes" -> Enc.long(s.bytes),
            "sha256" -> Enc.str(s.sha256),
            "lines" -> Enc.long(s.lines),
            "maxLineBytes" -> Enc.long(s.maxLineBytes)
          )
        )
      )
    }

    private def writeManifest(fs: FileSystem): Unit = {
      PublicationIo.writeAtomically(
        PublicationIo.raw(fs),
        new HadoopPath(hadoopRunDir, RunManifestFile),
        WireJson.render(
          Enc.obj(
            "schemaVersion" -> Enc.str(ManifestSchemaVersion),
            "runId" -> Enc.str(params.runId.value),
            "snapshot" -> Enc.str(params.snapshot),
            "evidenceClass" -> Enc.optional(evidenceClass.map(_.wire))(Enc.str),
            "upstreams" -> Enc.array(bound)(upstreamTree),
            "parameters" -> parameters,
            "normalizationVersion" -> Enc.str(TextNormalization.Version),
            "identifierNormalizationVersion" -> Enc.str(SourceIdentifierNormalization.Version),
            "recordSchemas" -> Enc.array(ExactIdentifierContracts.schemaVersions)(Enc.str),
            "policyVersion" -> Enc.str(IdentifierJobNames.PolicyVersion),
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
        "schemaVersion" -> Enc.str(OutcomeSchemaVersion),
        "runId" -> Enc.str(params.runId.value),
        "snapshot" -> Enc.str(params.snapshot),
        "evidenceClass" -> Enc.optional(evidenceClass.map(_.wire))(Enc.str),
        "outcome" -> Enc.str(stop.fold(RunOutcome.Succeeded)(_.outcome).wire),
        "exitCode" -> Enc.int(stop.fold(RunOutcome.Succeeded)(_.outcome).exitCode),
        "detail" -> Enc.str(stop.fold("")(_.detail)),
        "refusalCode" -> Enc.optional(stop.flatMap(_.refusal))(Enc.str),
        "failureReason" -> Enc.optional(stop.flatMap(_.reason))(Enc.str),
        "killStates" -> Enc.array(killStates)(state => Enc.str(state.wire)),
        "peakWorkDirBytes" -> Enc.long(peak),
        "maxWorkDirBytes" -> Enc.long(bounds.maxWorkDirBytes),
        "overshootBytes" -> Enc.long(Math.max(0L, peak - bounds.maxWorkDirBytes)),
        "maxKeyObservations" -> Enc.long(maxKeyObservations),
        "maxGroupSubjects" -> Enc.long(maxGroupSubjects),
        "identifierPublished" -> Enc.bool(published),
        "identifierRunCompletion" -> Enc.str(completion),
        "stagedIdentifierRunCompletion" -> Enc.optional(stagedCompletion.map(_.toString))(
          Enc.str
        ),
        "manifestWritten" -> Enc.bool(manifestWritten),
        "upstreams" -> Enc.array(upstreams)(u =>
          Enc.obj(
            "role" -> Enc.str(u.role.wire),
            "runId" -> Enc.str(u.runId.value),
            "snapshot" -> Enc.str(u.snapshot)
          )
        ),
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

    private def result(stop: Option[Stop], published: Boolean): IdentifierRunResult =
      IdentifierRunResult(
        stop.fold(RunOutcome.Succeeded)(_.outcome),
        stop.fold("")(_.detail),
        stop.flatMap(_.refusal),
        stop.flatMap(_.reason),
        params.runId,
        runDir,
        evidenceClass,
        killStates,
        reports,
        maxKeyObservations,
        maxGroupSubjects,
        if (watchdog == null) 0L else watchdog.peakBytes,
        if (watchdog == null) 0L else watchdog.overshootBytes,
        published,
        completionState
      )

    private def prepared(fs: FileSystem): Step[Unit] =
      try pipeline(fs)
      catch {
        case changed: UpstreamChangedDuringScan =>
          Left(
            Stop(
              RunOutcome.Failed,
              s"$UpstreamChanged: an upstream file changed after its gate read it: " +
                changed.getMessage,
              reason = Some(UpstreamChanged)
            )
          )
        case NonFatal(e) => Left(fail("the run stopped on " + e.getClass.getSimpleName))
      }

    def execute(): IdentifierRunResult =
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
    private def executeGuarded(): IdentifierRunResult = {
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

    private def succeed(fs: FileSystem): IdentifierRunResult =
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

    private def settle(fs: FileSystem, failure: Stop): IdentifierRunResult = {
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
          .openIdentifierInRun(fs, hadoopRunDir, params.runId, params.snapshot)
          .isRight
      catch { case NonFatal(_) => true }

    // G6: no commit of this run happened, and a completion at the final name was written by
    // something else. The result says only what the in-run check does with it.
    private def foreign(fs: FileSystem, failure: Stop): (Stop, Boolean) = {
      val target = IdentifierPublicationWriter.committed(hadoopRunDir)
      val present =
        try PublicationIo.raw(fs).exists(target)
        catch { case NonFatal(_) => true }
      if (!present) (failure, false)
      else {
        val accepts = gateAccepts(fs)
        (
          failure.copy(detail =
            failure.detail + "; an identifier-run-completion.json that this run did not commit " +
              "is present, and the identifier check " + (if (accepts) "accepts" else "refuses") +
              " it"
          ),
          accepts
        )
      }
    }

    // Withdraws this run's commit and verifies the withdrawal.
    private def withdraw(fs: FileSystem, failure: Stop): (Stop, Boolean) = {
      val target = IdentifierPublicationWriter.committed(hadoopRunDir)
      val revoked =
        try IdentifierPublicationWriter.revoke(fs, hadoopRunDir)
        catch { case NonFatal(_) => None }
      val stillCommitted =
        try PublicationIo.raw(fs).exists(target)
        catch { case NonFatal(_) => true }
      val refuses =
        try
          PublicationGate
            .openIdentifierInRun(fs, hadoopRunDir, params.runId, params.snapshot)
            .isLeft
        catch { case NonFatal(_) => false }
      (revoked, stillCommitted, refuses) match {
        case (Some(aside), false, true) =>
          completionState = RevokedState
          (
            failure.copy(detail =
              failure.detail + s"; publication was revoked: identifier-run-completion.json was " +
                s"renamed to $aside, and the identifier check now refuses the run"
            ),
            false
          )
        case _ =>
          completionState = RevocationFailedState
          (
            failure.copy(detail =
              failure.detail + "; revocation failed: identifier-run-completion.json is " +
                (if (stillCommitted) "still committed" else "not shown to be withdrawn") +
                ", so the identifier check may accept this failed run"
            ),
            true
          )
      }
    }
  }

  private final class UpstreamChangedDuringScan(detail: String) extends RuntimeException(detail)
}
