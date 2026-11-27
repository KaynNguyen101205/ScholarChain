package scholarchain.spark

import java.nio.file.{Path, Paths, SecureDirectoryStream}

import scala.collection.JavaConverters._
import scala.util.control.NonFatal

import org.apache.spark.SparkContext
import org.apache.spark.rdd.RDD
import org.apache.spark.sql.SparkSession
import org.apache.spark.storage.StorageLevel

import scholarchain.domain._

/** The Scala 2.12 reader of one published resolution run, with explicit v1/v2 codec dispatch. V2
  * uses the separate production acceptance holder `ResolutionAcceptanceV2.ProductionV2`, which
  * accepts exactly one digest (policy `researcher-resolution-v2`, `bbf358…f739`, owner record
  * `P5-SCALE-AUTHOR-RESOLUTION-V2-OWNER-ACCEPTANCE-01.json`, for the 10K and 50K runs), and a
  * per-record policy binding.
  *
  * Authority: policy `researcher-resolution-v1` (accepted `d537eacd…fe53` by the human acceptance
  * record `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md`, human order
  * phase-5a/556 section 2, whose bytes differ from the final DRAFT `cf75487f…e627` only in the
  * status row and the opening sentence of section 12; the A17d DRAFT's changes from the A17c bytes
  * `e59ddbe5…f45d` are wording only and touch no clause this reader implements; after the A17 pass
  * of human order phase-5a/453 section 1 (Q-3: a repeated `jobs[].job` makes a resolution-run
  * outcome one that cannot be read, never one judged by the rule's states) and the A16
  * reconciliation of human order phase-5a/358 D1 to D8; the implementation specification of human
  * order phase-5a/276 section 1 was `aaf3c621…265e`) section 7.6, readers (a) to (g), with RC-135,
  * RC-136, RC-154 (D3) and RC-160 (D8), and Appendix A.9; JOBS.md `9f2c2a66…`, "Reader byte bounds"
  * and the codes of `ResolutionGate.openResolution`, whose names this reader reuses so that the two
  * readers report alike. Scala 2.12: it depends on `core212` only and on no Hadoop-module class,
  * and it reads every contract through the shared `modules/core` codecs (the outcome codec checks
  * R1 to R10, R9 and R10 by D7) and the one outcome rule `ResolutionOutcomeRule.check`.
  *
  * WHAT IT MEASURES. Nothing. It validates a resolution run and exposes its six artifacts as typed
  * RDDs. No metric, score or count of researchers is computed here, and no record is changed: every
  * record keeps its own `provenance-v1` (producer, source records, the resolution RunId and policy
  * version) byte for byte, and the run's completion and outcome are kept beside the RDDs.
  *
  * IDS BY DECLARED TYPE (policy section 7.6 (f), section 9; human order phase-5a/223 item 7). Each
  * line is decoded by its artifact's codec, which types every ID by its field. No ID prefix list is
  * applied, so `scr1:`, `md2:` and `rqi1:` values are read wherever their field's type admits them.
  * `GraphExportReader` and its `NonMentionIdPrefixes` are a separate, unchanged reader.
  *
  * SUPPORTED INPUT. A run directory on a local (POSIX) file system, read through `java.nio.file`,
  * not modified while it is read, in a JVM whose file-name encoding is UTF-8 (RR section 2.1,
  * "Supported input" and "File-name encoding"). Listed files are read on executors, each task
  * opening the run directory by step (i) itself, so the executors must see the same file system
  * (local mode, or a shared POSIX file system at the same path). S3 is outside this reader.
  *
  * Fail-closed, in this order (JOBS.md `openResolution` order without its upstream and Jobs steps);
  * each check runs only if every earlier one passed, and the first failure is the only result:
  *   - guard: FILE_NAME_ENCODING_UNSUPPORTED, before anything is read;
  *   - (a) on the driver: RUN_DIRECTORY_NOT_OPENED (the link-following run-directory pre-read, D3,
  *     or step (i)), NOT_PUBLISHED, READ_FAILED, COMPLETION_NOT_REGULAR, COMPLETION_TOO_LARGE,
  *     MALFORMED_RUN_COMPLETION, WRONG_RUN_ID, WRONG_SNAPSHOT;
  *   - (g) on the driver: OUTCOME_NOT_READABLE (every failure to read or decode the outcome, R9 and
  *     R10 included), OUTCOME_NOT_SUCCEEDED (with the rule's token);
  *   - (b) on the driver: POLICY_NOT_ACCEPTED;
  *   - (c) RESOLUTION_LIMIT_EXCEEDED on the driver, then, from the one read of each listed file on
  *     executors, in `UnsignedUtf8` path order, the first file that fails decides:
  *     RUN_DIRECTORY_NOT_OPENED, MISSING_FILE, FILE_NOT_REGULAR, READ_FAILED, WRONG_SIZE,
  *     WRONG_HASH (FILE_NAME_ENCODING_UNSUPPORTED on an executor with another encoding);
  *   - (d) COMPLETION_MISMATCH, from the same reads;
  *   - (e) on the driver, by names and, for an entry named as a listed file's sidecar, one
  *     no-follow type read (D8), never an open: READ_FAILED at the least failed-read path if any
  *     read failed, else UNLISTED_FILE or UNLISTED_ENTRY at the least violation path (JOBS.md (e),
  *     W-S1); MISSING_FILE, FILE_NOT_REGULAR, READ_FAILED or RUN_DIRECTORY_NOT_OPENED when a
  *     directory that (c) reached can no longer be reached;
  *   - (f) RECORD_DECODE_FAILED, from the lines of the same reads.
  *
  * Read-failure codes (JOBS.md `openResolution`, record 349 finding 5): in (a) and (c) a second
  * attribute read that throws, `NoSuchFileException` included, is the step's not-regular code, as a
  * failed open or a changed `fileKey` is; a first attribute read that throws anything other than
  * `NoSuchFileException`, and a channel read that throws, are READ_FAILED; in (g) every failure is
  * OUTCOME_NOT_READABLE.
  *
  * NO COLLECT. The driver reads the completion, the outcome and directory listings. Records never
  * return to the driver: the only actions are `count()` and one `collect()` of the per-file results
  * (path, byte count, SHA-256, LF count; one element per listed file, which the completion already
  * lists on the driver).
  *
  * ONE READ PER FILE. Each listed file is read once, by `readPartition`, which counts, hashes and
  * frames exactly the bytes it read, and emits that file's records only when its byte count and
  * SHA-256 equal the completion's. The result is persisted at MEMORY_AND_DISK, as
  * `GraphExportReader` persists its rows: a spilled block holds records of bytes that (c) accepted.
  * A re-read (a lost block, or after `unpersist`) recomputes and re-compares the digest, and fails
  * the job with `ListedFileRereadException` (`ListedFileChangedException` when the byte count or
  * SHA-256 differs) instead of yielding rows of a file that is not the one validated. Records are
  * Java-serializable in `core212` since record phase-5a/353, so they may be spilled and shuffled.
  *
  * COMPLETION CONTENT PIN (phase-06 integration-02 SP-G4-1R, R3; additive): the SHA-256 of the
  * exact completion bytes read (a) and decoded is kept as `ValidatedResolution.completionSha256`
  * (`sha256:` and 64 lowercase hex), so a consumer can pin the J11 run by content. It is computed
  * from the same single read, with no second read and no second parser. It is not compared with
  * anything here (see NOT APPLIED below); no check or refusal of the reader changed.
  *
  * NOT APPLIED (human order phase-5a/358): the outcome's `resolutionRunCompletionSha256` is not
  * compared with the completion bytes, nor is any other outcome member compared with the
  * completion's (BD-1 not adopted, D4); module Publication rule step (p) (`_SUCCESS`, files outside
  * directories that hold a listed file) is not applied (BD-3 not adopted, D5: a reader limitation);
  * upstream runs are not reopened and job completions are not read (BH-S1, the Hadoop gate's
  * upstream and Jobs steps, accepted as a local difference by D8). Local POSIX files only (BH-S2):
  * reading published runs on S3 or EMR is deferred to an explicit Phase 6 task.
  */
object ResolutionReader {

  /** The job group of every Spark job the reader runs. The caller's group is restored afterwards.
    */
  val JobGroupId: String = "scholarchain.resolution-reader"

  /** The completion read (a): JOBS.md `ResolutionGate.CompletionBound`. */
  val CompletionBound: Long = 67108864L

  /** The outcome read (g): the same value as JOBS.md's (g) bound. */
  val OutcomeBound: Long = 67108864L

  /** Check (c): the sum of listed `bytes`, JOBS.md `ResolutionGate.ListedBytesBound`. */
  val ListedBytesBound: Long = 268435456L

  /** Check (f): one line, J11's `maxOutputLineBytes`. A longer line is RECORD_DECODE_FAILED. */
  val MaxLineBytes: Int = 8388608

  val CompletionName: String = ResolutionRunCompletion.FileName
  val OutcomeName: String = ResolutionRunOutcome.FileName

  /** The reader's bounds. Only `ReaderBounds.Production` is reachable through `open`; tests lower
    * them through `openWith`.
    */
  private[spark] final case class ReaderBounds(
      completion: Long,
      outcome: Long,
      listedBytes: Long,
      maxLineBytes: Int
  )

  private[spark] object ReaderBounds {
    val Production: ReaderBounds =
      ReaderBounds(CompletionBound, OutcomeBound, ListedBytesBound, MaxLineBytes)
  }

  /** A refusal code and the check it belongs to: `guard`, or one of RR section 7.6 (a) to (g). */
  sealed abstract class RefusalCode(val wire: String, val check: String)
      extends Product
      with Serializable

  object RefusalCode {
    case object FileNameEncodingUnsupported
        extends RefusalCode("FILE_NAME_ENCODING_UNSUPPORTED", "guard")
    case object RunDirectoryNotOpened extends RefusalCode("RUN_DIRECTORY_NOT_OPENED", "a")
    case object NotPublished extends RefusalCode("NOT_PUBLISHED", "a")
    case object CompletionNotRegular extends RefusalCode("COMPLETION_NOT_REGULAR", "a")
    case object CompletionTooLarge extends RefusalCode("COMPLETION_TOO_LARGE", "a")
    case object MalformedRunCompletion extends RefusalCode("MALFORMED_RUN_COMPLETION", "a")
    case object WrongRunId extends RefusalCode("WRONG_RUN_ID", "a")
    case object WrongSnapshot extends RefusalCode("WRONG_SNAPSHOT", "a")
    case object OutcomeNotReadable extends RefusalCode("OUTCOME_NOT_READABLE", "g")
    case object OutcomeNotSucceeded extends RefusalCode("OUTCOME_NOT_SUCCEEDED", "g")
    case object PolicyNotAccepted extends RefusalCode("POLICY_NOT_ACCEPTED", "b")
    case object ResolutionLimitExceeded extends RefusalCode("RESOLUTION_LIMIT_EXCEEDED", "c")
    case object MissingFile extends RefusalCode("MISSING_FILE", "c")
    case object FileNotRegular extends RefusalCode("FILE_NOT_REGULAR", "c")
    case object WrongSize extends RefusalCode("WRONG_SIZE", "c")
    case object WrongHash extends RefusalCode("WRONG_HASH", "c")
    case object CompletionMismatch extends RefusalCode("COMPLETION_MISMATCH", "d")
    case object UnlistedFile extends RefusalCode("UNLISTED_FILE", "e")

    /** (e): an entry named as a listed file's `.<name>.crc` sidecar whose no-follow type read
      * reports a link, a FIFO, a directory or any other file that is not a regular file (D8).
      */
    case object UnlistedEntry extends RefusalCode("UNLISTED_ENTRY", "e")
    case object RecordDecodeFailed extends RefusalCode("RECORD_DECODE_FAILED", "f")
    case object RecordPolicyLabelMismatch extends RefusalCode("RECORD_POLICY_LABEL_MISMATCH", "f")

    /** In (a) and (c), a first attribute read that threw something other than
      * `NoSuchFileException`, or a channel read that threw; in (e), a sidecar type read that threw
      * (a vanished entry included) or an enumeration that threw. The outcome read (g) reports every
      * failure as OUTCOME_NOT_READABLE.
      */
    case object ReadFailed extends RefusalCode("READ_FAILED", "a/c/e")

    val values: Vector[RefusalCode] = Vector(
      FileNameEncodingUnsupported,
      RunDirectoryNotOpened,
      NotPublished,
      CompletionNotRegular,
      CompletionTooLarge,
      MalformedRunCompletion,
      WrongRunId,
      WrongSnapshot,
      OutcomeNotReadable,
      OutcomeNotSucceeded,
      PolicyNotAccepted,
      ResolutionLimitExceeded,
      MissingFile,
      FileNotRegular,
      WrongSize,
      WrongHash,
      CompletionMismatch,
      UnlistedFile,
      UnlistedEntry,
      RecordDecodeFailed,
      RecordPolicyLabelMismatch,
      ReadFailed
    )
  }

  /** A typed refusal. Callers and tests assert `code` and, for OUTCOME_NOT_SUCCEEDED, the outcome
    * rule's own result `outcomeRule`; `detail` is for people only.
    */
  final case class Refusal(
      code: RefusalCode,
      detail: String,
      outcomeRule: Option[ResolutionOutcomeRefusal] = None
  )

  /** A resolution run that passed (a) to (g). The six handles are the decoded records of the listed
    * files, persisted at MEMORY_AND_DISK during validation; they are the records of the bytes whose
    * byte count and SHA-256 check (c) accepted. A re-read after a lost block or `unpersist`
    * re-compares each file's byte count and SHA-256 with the completion captured here and fails the
    * job with `ListedFileRereadException` (`ListedFileChangedException` on a byte-count or SHA-256
    * difference) when the re-read does not give the validated bytes.
    */
  final class ValidatedResolution private[ResolutionReader] (
      val runDir: String,
      val completion: ResolutionCompletion,
      val completionSha256: String,
      val outcome: ResolutionRunOutcome,
      val authorships: RDD[AuthorshipRecord],
      val counts: RDD[ResearcherCount],
      val derivedDecisions: RDD[MatchDecisionV2],
      val membership: RDD[ResearcherMembership],
      val researchers: RDD[CanonicalResearcher],
      val reviewItems: RDD[ReviewQueueItem],
      decoded: RDD[Element]
  ) {

    /** The schema-selected profile; the reader does not perform ER computation. */
    val rulesProfile: ResolutionRulesProfile = profileOf(completion)

    /** Releases the cached records. The handles stay usable and recompute from the files. */
    def unpersist(): Unit = {
      decoded.unpersist(blocking = false)
      ()
    }

    /** The storage level of the single read's cached result (MEMORY_AND_DISK until `unpersist`).
      */
    private[spark] def cacheLevel: StorageLevel = decoded.getStorageLevel
  }

  /** Thrown inside a task when a listed file re-read after validation does not give the bytes that
    * (c) accepted. `code` and `detail` are the re-read's own result, so the message names its cause
    * (record 349 finding 4): for example RUN_DIRECTORY_NOT_OPENED or FILE_NAME_ENCODING_UNSUPPORTED
    * on an executor, which are not a change of the file. It fails the job; it is never a refusal.
    */
  class ListedFileRereadException(
      val path: String,
      val code: RefusalCode,
      val detail: String,
      what: String
  ) extends IllegalStateException(what + ": " + path + " (" + code.wire + ": " + detail + ")") {
    def this(path: String, code: RefusalCode, detail: String) =
      this(path, code, detail, "listed file not re-read as validated")
  }

  /** The re-read found the file with another byte count or SHA-256 than its completion entry
    * (WRONG_SIZE or WRONG_HASH).
    */
  final class ListedFileChangedException(path: String, code: RefusalCode, detail: String)
      extends ListedFileRereadException(
        path,
        code,
        detail,
        "listed file changed after validation (byte count or SHA-256 differs from the completion)"
      )

  /** The exception a re-read with the result `f` throws. */
  private[spark] def rereadFailure(f: FileResult): ListedFileRereadException = {
    val code = f.failure.getOrElse(RefusalCode.ReadFailed)
    if (code == RefusalCode.WrongSize || code == RefusalCode.WrongHash)
      new ListedFileChangedException(f.path, code, f.detail)
    else new ListedFileRereadException(f.path, code, f.detail)
  }

  private def refuse(code: RefusalCode, detail: String): Left[Refusal, Nothing] =
    Left(Refusal(code, detail))

  /** Opens and validates the resolution run at `runDir` for the asked-for `runId` and `snapshot`,
    * with the production accepted set selected by the completion schema. V1 uses
    * `ResolutionAcceptance.Production`; V2 uses `ResolutionAcceptanceV2.ProductionV2`. Every
    * refusal is the Left. It throws, failing closed, on a Spark failure, and with
    * `ListedFileRereadException` inside a failed job when a recompute during validation does not
    * give a listed file's validated bytes.
    */
  def open(
      spark: SparkSession,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Either[Refusal, ValidatedResolution] =
    openWith(
      spark,
      runDir,
      runId,
      snapshot,
      ResolutionAcceptance.Production,
      ReaderBounds.Production
    )

  /** The F-17 seam (human order phase-5a/276 section 1): `open` with another accepted set and other
    * bounds. Only tests call it, with the Test-classpath set and lowered bounds. The supplied
    * acceptance remains a v1-only seam; it cannot inject acceptance into a v2 completion.
    */
  private[spark] def openWith(
      spark: SparkSession,
      runDir: Path,
      runId: RunId,
      snapshot: String,
      acceptance: PolicyAcceptance,
      bounds: ReaderBounds
  ): Either[Refusal, ValidatedResolution] = {
    require(spark != null && runDir != null && runId != null && snapshot != null, "null argument")
    require(acceptance != null && bounds != null, "null argument")
    val sc = spark.sparkContext
    val previous =
      Vector("spark.jobGroup.id", "spark.job.description", "spark.job.interruptOnCancel")
        .map(key => key -> sc.getLocalProperty(key))
    sc.setJobGroup(JobGroupId, "ResolutionReader.open", interruptOnCancel = false)
    try
      checkRun(runDir, runId, snapshot, acceptance, bounds).flatMap(run =>
        readArtifacts(sc, run, bounds)
      )
    finally previous.foreach { case (key, value) => sc.setLocalProperty(key, value) }
  }

  // ---------------------------------------------------------------------------------------------
  // The guard, (a), (g) and (b), on the driver. No Spark job runs here.

  /** The completion and outcome that passed the guard, (a), (g) and (b). */
  private[spark] final case class CheckedRun(
      runDirText: String,
      runDir: Path,
      completion: ResolutionCompletion,
      outcome: ResolutionRunOutcome,
      completionSha256: String
  )

  /** The guard, then (a), (g) and (b), in that order, on the driver and with no Spark job. */
  private[spark] def checkRun(
      runDir: Path,
      runId: RunId,
      snapshot: String,
      acceptance: PolicyAcceptance,
      bounds: ReaderBounds
  ): Either[Refusal, CheckedRun] =
    if (!ResolutionNio.encodingSupported)
      refuse(
        RefusalCode.FileNameEncodingUnsupported,
        "sun.jnu.encoding is " + ResolutionNio.fileNameEncoding + ", not UTF-8; nothing was read"
      )
    else {
      val absolute = runDir.toAbsolutePath
      ResolutionNio.openRunDirectory(absolute) match {
        case Left(why)     => refuse(RefusalCode.RunDirectoryNotOpened, why)
        case Right(handle) =>
          try
            for {
              read <- readCompletion(handle, runId, snapshot, bounds)
              (completion, completionSha256) = read
              outcome <- readOutcome(handle, runId, snapshot, bounds)
              _ <-
                if (acceptsCompletion(completion, acceptance)) Right(())
                else
                  refuse(
                    RefusalCode.PolicyNotAccepted,
                    "policySha256 " + completion.policySha256 + " is not in the accepted set"
                  )
            } yield CheckedRun(absolute.toString, absolute, completion, outcome, completionSha256)
          finally ResolutionNio.closeQuietly(handle)
      }
    }

  /** A validated codec schema selects one profile; unsupported values never fall back to v1. */
  private def profileOf(completion: ResolutionCompletion): ResolutionRulesProfile =
    completion.schemaVersion match {
      case "resolution-run-completion-v1" => ResolutionRulesProfile.V1
      case "resolution-run-completion-v2" => ResolutionRulesProfile.V2
      case other => throw new IllegalStateException("unsupported completion schema: " + other)
    }

  /** Keep the legacy acceptance seam confined to v1. Production-v2 is the named object, never a set
    * selected by a display name or by matching a hash in the v1 registry.
    */
  private def acceptsCompletion(
      completion: ResolutionCompletion,
      legacyAcceptance: PolicyAcceptance
  ): Boolean =
    completion.schemaVersion match {
      case "resolution-run-completion-v1" =>
        (legacyAcceptance ne ResolutionAcceptanceV2.ProductionV2) &&
        legacyAcceptance.accepts(completion.policySha256)
      case "resolution-run-completion-v2" =>
        ResolutionAcceptanceV2.ProductionV2.accepts(completion.policySha256)
      case _ => false
    }

  private def failureText(f: ResolutionNio.FileFailure): String = {
    import ResolutionNio.{First, FileFailure}
    f match {
      case FileFailure.FirstRead(First.Missing)   => "the first read finds no file of that name"
      case FileFailure.FirstRead(First.Link)      => "the first read reports a symbolic link"
      case FileFailure.FirstRead(First.Directory) => "the first read reports a directory"
      case FileFailure.FirstRead(First.Other(w))  => "the first read reports " + w
      case FileFailure.FirstRead(First.Failed(e)) =>
        "the first read failed: " + ResolutionNio.describe(e)
      case FileFailure.FirstRead(First.Regular(_)) => "unreachable"
      case FileFailure.Open(e)        => "the open failed: " + ResolutionNio.describe(e)
      case FileFailure.SecondRead(w)  => "the second read: " + w
      case FileFailure.Channel(e)     => "the channel read failed: " + ResolutionNio.describe(e)
      case FileFailure.PassedBound(b) => "the read passed the bound of " + b + " bytes"
    }
  }

  /** The code of a failed completion read (a): NOT_PUBLISHED when the first read finds no file of
    * that name; READ_FAILED when the first read throws anything else or the channel read throws;
    * COMPLETION_TOO_LARGE past the bound; otherwise (a link, a FIFO, a directory or other file, a
    * null `fileKey`, a failed open, and a second read that throws, `NoSuchFileException` included,
    * or reports another type or `fileKey`) COMPLETION_NOT_REGULAR.
    */
  private[spark] def completionReadCode(f: ResolutionNio.FileFailure): RefusalCode = {
    import ResolutionNio.{First, FileFailure}
    f match {
      case FileFailure.FirstRead(First.Missing)   => RefusalCode.NotPublished
      case FileFailure.FirstRead(First.Failed(_)) => RefusalCode.ReadFailed
      case FileFailure.Channel(_)                 => RefusalCode.ReadFailed
      case FileFailure.PassedBound(_)             => RefusalCode.CompletionTooLarge
      case _                                      => RefusalCode.CompletionNotRegular
    }
  }

  /** The code of a failed outcome read (g): always OUTCOME_NOT_READABLE (JOBS.md (g)). */
  private[spark] def outcomeReadCode(f: ResolutionNio.FileFailure): RefusalCode = {
    val _ = f
    RefusalCode.OutcomeNotReadable
  }

  /** The code of a failed read of a listed file's last segment (c): the first read's code
    * (`firstReadCode`); READ_FAILED when the channel read throws; otherwise (a failed open, a
    * second read that throws, `NoSuchFileException` included, or reports another type or `fileKey`)
    * FILE_NOT_REGULAR. A read past the listed byte count is not a failure here: it is WRONG_SIZE.
    */
  private[spark] def listedReadCode(f: ResolutionNio.FileFailure): RefusalCode = {
    import ResolutionNio.FileFailure
    f match {
      case FileFailure.FirstRead(first) => firstReadCode(first)
      case FileFailure.Channel(_)       => RefusalCode.ReadFailed
      case _                            => RefusalCode.FileNotRegular
    }
  }

  /** The completion read (a) and the SHA-256 of exactly the bytes it decoded. */
  private def readCompletion(
      handle: SecureDirectoryStream[Path],
      runId: RunId,
      snapshot: String,
      bounds: ReaderBounds
  ): Either[Refusal, (ResolutionCompletion, String)] =
    ResolutionNio.readRegular(handle, CompletionName, bounds.completion) match {
      case Left(f)      => refuse(completionReadCode(f), failureText(f))
      case Right(bytes) =>
        ResolutionRunCompletions.readBytes(bytes) match {
          case Left(errors) =>
            refuse(RefusalCode.MalformedRunCompletion, errors.take(5).mkString("; "))
          case Right(c) =>
            if (c.runId.value != runId.value)
              refuse(RefusalCode.WrongRunId, "the completion names " + c.runId.value)
            else if (c.snapshot != snapshot)
              refuse(RefusalCode.WrongSnapshot, "the completion names snapshot " + c.snapshot)
            else Right((c, "sha256:" + IdHash.hex(IdHash.sha256(bytes))))
        }
    }

  private def readOutcome(
      handle: SecureDirectoryStream[Path],
      runId: RunId,
      snapshot: String,
      bounds: ReaderBounds
  ): Either[Refusal, ResolutionRunOutcome] =
    ResolutionNio.readRegular(handle, OutcomeName, bounds.outcome) match {
      case Left(f)      => refuse(outcomeReadCode(f), failureText(f))
      case Right(bytes) =>
        ResolutionRunOutcome.readBytes(bytes) match {
          case Left(errors) =>
            refuse(RefusalCode.OutcomeNotReadable, errors.take(5).mkString("; "))
          case Right(outcome) =>
            ResolutionOutcomeRule.check(outcome, runId, snapshot) match {
              case None       => Right(outcome)
              case Some(rule) =>
                Left(
                  Refusal(
                    RefusalCode.OutcomeNotSucceeded,
                    "the outcome rule refuses: " + rule.wire,
                    Some(rule)
                  )
                )
            }
        }
    }

  // ---------------------------------------------------------------------------------------------
  // (c), (d) and (f) from the one read of each listed file on executors; (e) on the driver.

  /** One listed file, as the completion lists it. */
  private[spark] final case class ListedTask(
      path: String,
      artifact: String,
      bytes: Long,
      sha256: String
  )

  /** The listed files of `completion`, in `UnsignedUtf8` path order. */
  private[spark] def listedTasks(completion: ResolutionCompletion): Vector[ListedTask] =
    completion.artifacts
      .flatMap(a => a.files.map(f => ListedTask(f.path, a.artifact.wire, f.bytes, f.sha256)))
      .sortWith((x, y) => UnsignedUtf8.compare(x.path, y.path) < 0)

  /** One element of the single read: a file's result, or one of its lines. */
  private[spark] sealed abstract class Element extends Product with Serializable

  /** The result of one listed file's read. `failure` is None exactly when the file was read to its
    * end with the listed byte count and SHA-256; its lines then follow it in its partition.
    */
  private[spark] final case class FileResult(
      path: String,
      artifact: String,
      failure: Option[RefusalCode],
      detail: String,
      bytes: Long,
      sha256: String,
      lfCount: Long,
      endsWithLf: Boolean
  ) extends Element

  /** One line of a listed file after (f). */
  private[spark] sealed abstract class Line extends Element {
    def artifact: String
  }

  private[spark] final case class FailedLine(artifact: String) extends Line

  private[spark] final case class AuthorshipLine(record: AuthorshipRecord) extends Line {
    def artifact: String = ResolutionArtifact.Authorships.wire
  }

  private[spark] final case class CountLine(record: ResearcherCount) extends Line {
    def artifact: String = ResolutionArtifact.Counts.wire
  }

  private[spark] final case class DerivedDecisionLine(record: MatchDecisionV2) extends Line {
    def artifact: String = ResolutionArtifact.DerivedDecisions.wire
  }

  private[spark] final case class MembershipLine(record: ResearcherMembership) extends Line {
    def artifact: String = ResolutionArtifact.Membership.wire
  }

  private[spark] final case class ResearcherLine(record: CanonicalResearcher) extends Line {
    def artifact: String = ResolutionArtifact.Researchers.wire
  }

  private[spark] final case class ReviewItemLine(record: ReviewQueueItem) extends Line {
    def artifact: String = ResolutionArtifact.ReviewItems.wire
  }

  /** Check (f) on one line: strict UTF-8, strict JSON, the artifact's codec and the canonical
    * encoding (`ResolutionWire.decodeLine`), each ID typed by its field. No prefix test.
    */
  private[spark] def decodeLine(artifact: String, line: Array[Byte]): Line = {
    def as[T](codec: WireCodec[T])(wrap: T => Line): Line =
      try
        ResolutionWire.decodeLine(codec, line) match {
          case Right(v) => wrap(v)
          case Left(_)  => FailedLine(artifact)
        }
      catch { case NonFatal(_) => FailedLine(artifact) }
    ResolutionArtifact.values.find(_.wire == artifact) match {
      case Some(ResolutionArtifact.Authorships)      => as(AuthorshipRecord)(AuthorshipLine(_))
      case Some(ResolutionArtifact.Counts)           => as(ResearcherCount)(CountLine(_))
      case Some(ResolutionArtifact.DerivedDecisions) =>
        as(MatchDecisionV2)(DerivedDecisionLine(_))
      case Some(ResolutionArtifact.Membership)  => as(ResearcherMembership)(MembershipLine(_))
      case Some(ResolutionArtifact.Researchers) => as(CanonicalResearcher)(ResearcherLine(_))
      case Some(ResolutionArtifact.ReviewItems) => as(ReviewQueueItem)(ReviewItemLine(_))
      case _                                    => FailedLine(artifact)
    }
  }

  private def failed(t: ListedTask, code: RefusalCode, detail: String): FileResult =
    FileResult(t.path, t.artifact, Some(code), detail, -1L, "", 0L, false)

  /** The code of a failed first read of a directory segment or of the file (RR section 2.1 rows
    * (ii) and (iii); JOBS.md (c)).
    */
  private def firstReadCode(first: ResolutionNio.First): RefusalCode = {
    import ResolutionNio.First
    first match {
      case First.Missing | First.Link => RefusalCode.MissingFile
      case First.Failed(_)            => RefusalCode.ReadFailed
      case _                          => RefusalCode.FileNotRegular
    }
  }

  /** Walks the directory segments of `segments` below `root` by step (ii): each one read relative
    * to its parent and opened only when that read reports a directory. Right with the last handle
    * and every handle opened on the way, which the caller closes.
    */
  private def walk(
      root: SecureDirectoryStream[Path],
      segments: Vector[String]
  ): Either[
    (RefusalCode, String, Vector[SecureDirectoryStream[Path]]),
    (
        SecureDirectoryStream[Path],
        Vector[SecureDirectoryStream[Path]]
    )
  ] = {
    import ResolutionNio.First
    segments.foldLeft[Either[
      (RefusalCode, String, Vector[SecureDirectoryStream[Path]]),
      (SecureDirectoryStream[Path], Vector[SecureDirectoryStream[Path]])
    ]](Right((root, Vector.empty))) {
      case (Left(l), _)                    => Left(l)
      case (Right((dir, opened)), segment) =>
        ResolutionNio.first(dir, segment) match {
          case First.Directory =>
            ResolutionNio.openSegment(dir, segment) match {
              case Right(next) => Right((next, opened :+ next))
              case Left(e)     =>
                Left(
                  (
                    RefusalCode.FileNotRegular,
                    "segment " + segment + ": the open failed: " + ResolutionNio.describe(e),
                    opened
                  )
                )
            }
          case other =>
            Left((firstReadCode(other), "segment " + segment + ": " + other, opened))
        }
    }
  }

  /** Steps (ii) to (v) and the one streamed read of one listed file below `root`. */
  private def readOne(
      root: SecureDirectoryStream[Path],
      t: ListedTask,
      maxLineBytes: Int
  ): Vector[Element] = {
    val segments = t.path.split("/", -1).toVector
    walk(root, segments.init) match {
      case Left((code, why, opened)) =>
        opened.foreach(ResolutionNio.closeQuietly)
        Vector(failed(t, code, why))
      case Right((dir, opened)) =>
        try
          ResolutionNio.withRegular(dir, segments.last)(channel =>
            ResolutionNio.streamListed(channel, t.bytes, maxLineBytes)
          ) match {
            case Left(f)  => Vector(failed(t, listedReadCode(f), failureText(f)))
            case Right(s) =>
              val code =
                if (s.passedListed || s.bytes != t.bytes) Some(RefusalCode.WrongSize)
                else if (s.sha256 != t.sha256) Some(RefusalCode.WrongHash)
                else None
              val result =
                FileResult(
                  t.path,
                  t.artifact,
                  code,
                  code.fold("")(_ => "read " + s.bytes + " bytes, " + s.sha256),
                  s.bytes,
                  s.sha256,
                  s.lfCount,
                  s.endsWithLf
                )
              if (code.isDefined) Vector(result)
              else
                result +: s.lines.map {
                  case Some(line) => decodeLine(t.artifact, line)
                  case None       => FailedLine(t.artifact)
                }
          }
        finally opened.foreach(ResolutionNio.closeQuietly)
    }
  }

  /** The single read of the listed files of one partition, on an executor: step (i) on the run
    * directory, then each file by `readOne`. Every element is a `FileResult` or a `Line`.
    */
  private[spark] def readPartition(
      runDirText: String,
      tasks: Vector[ListedTask],
      maxLineBytes: Int
  ): Vector[Element] =
    if (tasks.isEmpty) Vector.empty
    else if (!ResolutionNio.encodingSupported)
      tasks.map(t =>
        failed(
          t,
          RefusalCode.FileNameEncodingUnsupported,
          "executor sun.jnu.encoding is " + ResolutionNio.fileNameEncoding
        )
      )
    else
      ResolutionNio.openRunDirectory(Paths.get(runDirText)) match {
        case Left(why)   => tasks.map(t => failed(t, RefusalCode.RunDirectoryNotOpened, why))
        case Right(root) =>
          try tasks.flatMap(t => readOne(root, t, maxLineBytes))
          finally ResolutionNio.closeQuietly(root)
      }

  private def slices(n: Int): Int = if (n < 1) 1 else if (n > 64) 64 else n

  /** The single read of every listed file (not yet persisted). */
  private[spark] def readFiles(
      sc: SparkContext,
      runDirText: String,
      tasks: Vector[ListedTask],
      maxLineBytes: Int
  ): RDD[Element] =
    if (tasks.isEmpty) sc.emptyRDD[Element]
    else
      sc.parallelize(tasks, slices(tasks.size))
        .mapPartitions(it => readPartition(runDirText, it.toVector, maxLineBytes).iterator)

  /** The lines of the single read, guarded: a file whose read failed throws `rereadFailure` when
    * its `FileResult` is reached. During validation (c) has already refused such a file, so the
    * guard can fire only on a re-read.
    */
  private[spark] def verified(decoded: RDD[Element]): RDD[Line] =
    decoded.flatMap {
      case f: FileResult =>
        if (f.failure.isEmpty) Iterator.empty else throw rereadFailure(f)
      case l: Line => Iterator.single(l)
    }

  /** Check (c): the listed-bytes bound, before any file is read. */
  private[spark] def listedBytesCheck(
      tasks: Vector[ListedTask],
      bound: Long
  ): Either[Refusal, Unit] = {
    val total =
      try Some(tasks.foldLeft(0L)((sum, t) => Math.addExact(sum, t.bytes)))
      catch { case _: ArithmeticException => None }
    total match {
      case Some(n) if n <= bound => Right(())
      case Some(n)               =>
        refuse(RefusalCode.ResolutionLimitExceeded, "listed bytes " + n + " exceed " + bound)
      case None =>
        refuse(RefusalCode.ResolutionLimitExceeded, "listed bytes overflow a signed 64-bit sum")
    }
  }

  /** Check (c) from the file results: the first listed file, in `UnsignedUtf8` path order, whose
    * read failed decides. A listed file with no result is READ_FAILED.
    */
  private[spark] def fileCheck(
      tasks: Vector[ListedTask],
      results: Map[String, FileResult]
  ): Either[Refusal, Unit] =
    tasks.iterator
      .map { t =>
        results.get(t.path) match {
          case None    => Some(Refusal(RefusalCode.ReadFailed, t.path + ": no read result"))
          case Some(r) => r.failure.map(code => Refusal(code, t.path + ": " + r.detail))
        }
      }
      .collectFirst { case Some(refusal) => refusal } match {
      case Some(refusal) => Left(refusal)
      case None          => Right(())
    }

  /** Check (d): each artifact's LF count equals its `records`, and no listed file has bytes after
    * its last LF.
    */
  private[spark] def lineCountCheck(
      completion: ResolutionCompletion,
      results: Map[String, FileResult]
  ): Either[Refusal, Unit] = {
    val wrong = completion.artifacts.flatMap { a =>
      val files = a.files.flatMap(f => results.get(f.path).toVector)
      val lfs = files.map(_.lfCount).sum
      val unterminated = files.filterNot(_.endsWithLf).map(_.path)
      if (unterminated.nonEmpty)
        Vector(a.artifact.wire + ": bytes after the last LF in " + unterminated.mkString(", "))
      else if (lfs != a.records)
        Vector(a.artifact.wire + ": " + lfs + " LF(s), records " + a.records)
      else Vector.empty
    }
    if (wrong.nonEmpty) refuse(RefusalCode.CompletionMismatch, wrong.mkString("; ")) else Right(())
  }

  /** The two reads of check (e), given as functions of the directory handle, the directory's path
    * relative to the run directory (`.` for the run directory) and, for the type read, the entry's
    * name. `readArtifacts` uses `Production` only; tests pass reads that throw or reorder entries
    * (the injection seam of JOBS.md (e)'s required regression). An enumeration that throws while it
    * is consumed is a failed read of that directory.
    */
  private[spark] final case class UnlistedReads(
      enumerate: (SecureDirectoryStream[Path], String) => Iterator[String],
      entryType: (SecureDirectoryStream[Path], String, String) => ResolutionNio.EntryType
  )

  private[spark] object UnlistedReads {
    val Production: UnlistedReads = UnlistedReads(
      (handle, _) => handle.iterator().asScala.map(_.getFileName.toString),
      (handle, _, name) => ResolutionNio.entryType(handle, name)
    )
  }

  /** What check (e) keeps while it runs (JOBS.md (e), record 349 finding 1): the least failed-read
    * path and the least violation path, each under `UnsignedUtf8`, with their reasons, and two
    * counts. Its size does not grow with the number of entries.
    */
  private final class UnlistedState {
    private var leastFailed: Option[(String, String)] = None
    private var leastViolation: Option[(String, RefusalCode, String)] = None
    private var failedReads: Long = 0L
    private var violations: Long = 0L

    private def less(a: String, b: String): Boolean = UnsignedUtf8.compare(a, b) < 0

    def failedRead(path: String, why: String): Unit = {
      failedReads += 1L
      if (leastFailed.forall(f => less(path, f._1))) leastFailed = Some((path, why))
    }

    def violation(path: String, code: RefusalCode, why: String): Unit = {
      violations += 1L
      if (leastViolation.forall(v => less(path, v._1))) leastViolation = Some((path, code, why))
    }

    /** READ_FAILED at the least failed-read path if any read failed; else the violation at the
      * least violation path; else passed.
      */
    def result: Either[Refusal, Unit] =
      leastFailed match {
        case Some((path, why)) =>
          refuse(
            RefusalCode.ReadFailed,
            path + ": " + why + " (" + failedReads + " failed read(s), " + violations +
              " violation(s))"
          )
        case None =>
          leastViolation match {
            case Some((path, code, why)) =>
              refuse(code, path + ": " + why + " (" + violations + " violation(s))")
            case None => Right(())
          }
      }
  }

  /** True when `name` is `.<n>.crc` for a listed name `n` of the same directory. */
  private def isSidecarOf(name: String, names: Set[String]): Boolean =
    name.length > 5 && name.startsWith(".") && name.endsWith(".crc") &&
      names.contains(name.substring(1, name.length - 4))

  /** Check (e), on the driver: a directory that holds a listed file holds nothing but listed files
    * and the `.<name>.crc` sidecars of listed files, a sidecar being accepted only when its
    * no-follow type read reports a regular file (D8). No entry is opened. Every directory that
    * holds a listed file is reached from a fresh step (i), with its pre-read, by the relative step
    * (ii) walk (RR section 7.6, W-S2), in `UnsignedUtf8` order of its path.
    *
    * A failed read (a sidecar type read that throws, a vanished entry included, recorded at the
    * entry's path; an enumeration that throws, recorded at the directory's path, its remaining
    * entries not visited) does not stop (e). READ_FAILED at the least failed-read path if any read
    * failed; otherwise UNLISTED_FILE (a name that is neither a listed file nor a listed file's
    * sidecar) or UNLISTED_ENTRY (a sidecar name that is not a regular file) at the least violation
    * path; paths are relative to the run directory, and for one tree and one set of failing reads
    * the result does not depend on directory-stream order.
    *
    * A directory that (c) reached but that the walk can no longer reach (the tree changed after
    * (c), outside "Supported input") stops (e) at once with the walk's code, MISSING_FILE,
    * FILE_NOT_REGULAR or READ_FAILED, at the least such directory; JOBS.md does not fix this case.
    */
  private[spark] def unlistedCheck(
      runDir: Path,
      tasks: Vector[ListedTask]
  ): Either[Refusal, Unit] =
    unlistedCheckWith(runDir, tasks, UnlistedReads.Production)

  private[spark] def unlistedCheckWith(
      runDir: Path,
      tasks: Vector[ListedTask],
      reads: UnlistedReads
  ): Either[Refusal, Unit] = {
    val byDirectory: Vector[(Vector[String], Set[String])] =
      tasks
        .groupBy(t => t.path.split("/", -1).toVector.init)
        .toVector
        .map { case (dir, ts) => dir -> ts.map(_.path.split("/", -1).last).toSet }
        .sortWith((x, y) => UnsignedUtf8.compare(x._1.mkString("/"), y._1.mkString("/")) < 0)
    if (byDirectory.isEmpty) Right(())
    else
      ResolutionNio.openRunDirectory(runDir) match {
        case Left(why)   => refuse(RefusalCode.RunDirectoryNotOpened, why)
        case Right(root) =>
          try {
            val state = new UnlistedState
            val stopped = byDirectory.iterator
              .map { case (dir, names) =>
                val dirPath = if (dir.isEmpty) "." else dir.mkString("/")
                val prefix = if (dir.isEmpty) "" else dirPath + "/"
                if (dir.isEmpty) {
                  listEntries(root, dirPath, prefix, names, reads, state)
                  None
                } else
                  walk(root, dir) match {
                    case Left((code, why, opened)) =>
                      opened.foreach(ResolutionNio.closeQuietly)
                      Some(Refusal(code, dirPath + ": " + why))
                    case Right((handle, opened)) =>
                      try {
                        listEntries(handle, dirPath, prefix, names, reads, state)
                        None
                      } finally opened.foreach(ResolutionNio.closeQuietly)
                  }
              }
              .collectFirst { case Some(r) => r }
            stopped match {
              case Some(r) => Left(r)
              case None    => state.result
            }
          } finally ResolutionNio.closeQuietly(root)
      }
  }

  private def listEntries(
      handle: SecureDirectoryStream[Path],
      dirPath: String,
      prefix: String,
      names: Set[String],
      reads: UnlistedReads,
      state: UnlistedState
  ): Unit = {
    import ResolutionNio.EntryType
    try {
      val it = reads.enumerate(handle, dirPath)
      while (it.hasNext) {
        val name = it.next()
        val path = prefix + name
        if (!names.contains(name)) {
          if (isSidecarOf(name, names)) {
            val kind =
              try reads.entryType(handle, dirPath, name)
              catch { case NonFatal(e) => EntryType.Failed(e) }
            kind match {
              case EntryType.Regular          => ()
              case EntryType.NotRegular(what) =>
                state.violation(path, RefusalCode.UnlistedEntry, "a sidecar name holds " + what)
              case EntryType.Failed(e) =>
                state.failedRead(
                  path,
                  "the sidecar's type read failed: " + ResolutionNio.describe(e)
                )
            }
          } else
            state.violation(
              path,
              RefusalCode.UnlistedFile,
              "neither a listed file nor the sidecar of one"
            )
        }
      }
    } catch {
      case NonFatal(e) =>
        state.failedRead(dirPath, "the enumeration failed: " + ResolutionNio.describe(e))
    }
  }

  /** Check (f): every line decoded. */
  private def decodeCheck(lines: RDD[Line]): Either[Refusal, Unit] = {
    val failures = lines.filter(_.isInstanceOf[FailedLine]).count()
    if (failures > 0L)
      refuse(RefusalCode.RecordDecodeFailed, failures + " line(s) do not decode canonically")
    else Right(())
  }

  /** V2 check (f), after canonical decode. Only a scalar failure count returns to the driver; the
    * executor closure carries the expected label/hash strings, never CheckedRun or Path.
    */
  private def recordPolicyCheck(
      lines: RDD[Line],
      completion: ResolutionCompletion
  ): Either[Refusal, Unit] =
    if (completion.schemaVersion == ResolutionRunCompletionV2.schemaVersion) {
      val label = completion.policyVersion
      val hash = completion.policySha256
      val failures = lines.filter(line => recordPolicyProblem(line, label, hash)).count()
      if (failures > 0L)
        refuse(
          RefusalCode.RecordPolicyLabelMismatch,
          failures + " line(s) do not match the v2 completion policy binding"
        )
      else Right(())
    } else Right(())

  private def recordPolicyProblem(line: Line, label: String, hash: String): Boolean = {
    def mismatches(artifact: ResolutionArtifact, record: Any): Boolean =
      ResolutionRecordPolicyBinding.validateV2(artifact, record, label, hash).nonEmpty
    line match {
      case AuthorshipLine(r)      => mismatches(ResolutionArtifact.Authorships, r)
      case CountLine(r)           => mismatches(ResolutionArtifact.Counts, r)
      case DerivedDecisionLine(r) => mismatches(ResolutionArtifact.DerivedDecisions, r)
      case MembershipLine(r)      => mismatches(ResolutionArtifact.Membership, r)
      case ResearcherLine(r)      => mismatches(ResolutionArtifact.Researchers, r)
      case ReviewItemLine(r)      => mismatches(ResolutionArtifact.ReviewItems, r)
      case _: FailedLine          => true
    }
  }

  private def readArtifacts(
      sc: SparkContext,
      run: CheckedRun,
      bounds: ReaderBounds
  ): Either[Refusal, ValidatedResolution] = {
    val tasks = listedTasks(run.completion)
    listedBytesCheck(tasks, bounds.listedBytes).flatMap { _ =>
      val decoded = readFiles(sc, run.runDirText, tasks, bounds.maxLineBytes)
      decoded.persist(StorageLevel.MEMORY_AND_DISK)
      // Released on a refusal and on a throw; kept only for a run that passed (record 349 NIT 6).
      val result =
        try validate(run, tasks, decoded)
        catch {
          case NonFatal(e) =>
            decoded.unpersist(blocking = false)
            throw e
        }
      if (result.isLeft) decoded.unpersist(blocking = false)
      result
    }
  }

  /** (c) to (f) on the persisted single read `decoded`. */
  private def validate(
      run: CheckedRun,
      tasks: Vector[ListedTask],
      decoded: RDD[Element]
  ): Either[Refusal, ValidatedResolution] = {
    val lines = verified(decoded)
    // One small element per listed file (no record): the per-file results of the single read.
    val results: Map[String, FileResult] =
      decoded
        .flatMap {
          case f: FileResult => Iterator.single(f)
          case _             => Iterator.empty
        }
        .collect()
        .toVector
        .map(f => f.path -> f)
        .toMap
    val result = for {
      _ <- fileCheck(tasks, results)
      _ <- lineCountCheck(run.completion, results)
      _ <- unlistedCheck(run.runDir, tasks)
      _ <- decodeCheck(lines)
      _ <- recordPolicyCheck(lines, run.completion)
    } yield new ValidatedResolution(
      run.runDirText,
      run.completion,
      run.completionSha256,
      run.outcome,
      lines.flatMap {
        case AuthorshipLine(r) => Iterator.single(r)
        case _                 => Iterator.empty
      },
      lines.flatMap {
        case CountLine(r) => Iterator.single(r)
        case _            => Iterator.empty
      },
      lines.flatMap {
        case DerivedDecisionLine(r) => Iterator.single(r)
        case _                      => Iterator.empty
      },
      lines.flatMap {
        case MembershipLine(r) => Iterator.single(r)
        case _                 => Iterator.empty
      },
      lines.flatMap {
        case ResearcherLine(r) => Iterator.single(r)
        case _                 => Iterator.empty
      },
      lines.flatMap {
        case ReviewItemLine(r) => Iterator.single(r)
        case _                 => Iterator.empty
      },
      decoded
    )
    result
  }
}
