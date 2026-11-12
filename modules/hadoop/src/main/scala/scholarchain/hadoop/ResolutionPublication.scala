package scholarchain.hadoop

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.nio.file.{LinkOption, Path, Paths, SecureDirectoryStream}
import java.nio.file.attribute.{BasicFileAttributeView, BasicFileAttributes}
import java.security.MessageDigest

import scala.jdk.CollectionConverters.*
import scala.util.control.NonFatal

import org.apache.hadoop.fs.{FileSystem, Path as HadoopPath}

import scholarchain.domain.{
  AuthorshipRecord,
  CanonicalResearcher,
  IdHash,
  MatchDecisionV2,
  ResearcherCount,
  ResearcherMembership,
  ResolutionArtifact,
  ResolutionOutcomeRefusal,
  ResolutionOutcomeRule,
  ResolutionRunCompletion,
  ResolutionRunOutcome,
  ResolutionUpstreamRole,
  ResolutionWire,
  ReviewQueueItem,
  RrcUpstream,
  RunId,
  StrictUtf8,
  UnsignedUtf8,
  WireCodec
}

// Phase 5A, obligation 4, plan I2b (JOBS.md, "`ResolutionGate.openResolution(fs, runDir, runId,
// snapshot)` and `openResolutionInRun`"; policy `researcher-resolution-v1`, accepted, section 7.6 readers
// (a) to (g), RC-134, RC-135, RC-137, and human order phase-5a/358 D3, D4, D5, D7 and D8). The Scala 3
// gate of a resolution run directory. Every file of the run directory, the job completions included,
// is read with java.nio by the RR section 2.1 mechanism, relative to the one run-directory handle of
// step (i) (NioRelativeRead, shared with DecisionRunGate, the run-directory pre-read included). No
// file of the run directory is read by path, through Hadoop FileSystem, or through
// PublicationGate.openJob, checkFiles, checkFile or PublicationIo. `fs` is used only to reopen the
// Hadoop-gated upstreams. The gate decides no identity: the lexical checks are the core codecs', the
// outcome rule is the core `ResolutionOutcomeRule`, and nothing here computes a record.

/** The refusal codes of the resolution gate, with the check each belongs to (JOBS.md table). */
enum ResolutionRefusal(val wire: String, val check: String) {
  case FileNameEncodingUnsupported
      extends ResolutionRefusal("FILE_NAME_ENCODING_UNSUPPORTED", "guard")
  case RunDirectoryNotOpened extends ResolutionRefusal("RUN_DIRECTORY_NOT_OPENED", "(a)")
  case NotPublished extends ResolutionRefusal("NOT_PUBLISHED", "(a)")
  case CompletionNotRegular extends ResolutionRefusal("COMPLETION_NOT_REGULAR", "(a)")
  case CompletionTooLarge extends ResolutionRefusal("COMPLETION_TOO_LARGE", "(a)")

  /** In-run only: the completion's bytes do not have the staged bytes' SHA-256. */
  case StagedCompletionMismatch extends ResolutionRefusal("STAGED_COMPLETION_MISMATCH", "(a)")
  case MalformedRunCompletion extends ResolutionRefusal("MALFORMED_RUN_COMPLETION", "(a)")
  case WrongRunId extends ResolutionRefusal("WRONG_RUN_ID", "(a)")
  case WrongSnapshot extends ResolutionRefusal("WRONG_SNAPSHOT", "(a)")
  case OutcomeNotReadable extends ResolutionRefusal("OUTCOME_NOT_READABLE", "(g)")
  case OutcomeNotSucceeded extends ResolutionRefusal("OUTCOME_NOT_SUCCEEDED", "(g)")
  case PolicyNotAccepted extends ResolutionRefusal("POLICY_NOT_ACCEPTED", "(b)")
  case UpstreamRefused extends ResolutionRefusal("UPSTREAM_REFUSED", "Upstreams")
  case UpstreamMismatch extends ResolutionRefusal("UPSTREAM_MISMATCH", "Upstreams")
  case JobCompletionMissing extends ResolutionRefusal("JOB_COMPLETION_MISSING", "Jobs")
  case JobCompletionNotRegular extends ResolutionRefusal("JOB_COMPLETION_NOT_REGULAR", "Jobs")
  case JobCompletionTooLarge extends ResolutionRefusal("JOB_COMPLETION_TOO_LARGE", "Jobs")

  /** Jobs step and (d). */
  case CompletionMismatch extends ResolutionRefusal("COMPLETION_MISMATCH", "Jobs/(d)")
  case ResolutionLimitExceeded extends ResolutionRefusal("RESOLUTION_LIMIT_EXCEEDED", "(c)")
  case MissingFile extends ResolutionRefusal("MISSING_FILE", "(c)")
  case FileNotRegular extends ResolutionRefusal("FILE_NOT_REGULAR", "(c)")
  case WrongSize extends ResolutionRefusal("WRONG_SIZE", "(c)")
  case WrongHash extends ResolutionRefusal("WRONG_HASH", "(c)")
  case UnlistedFile extends ResolutionRefusal("UNLISTED_FILE", "(e)/(p)")
  case UnlistedEntry extends ResolutionRefusal("UNLISTED_ENTRY", "(e)/(p)")
  case SuccessMarkerMissing extends ResolutionRefusal("SUCCESS_MARKER_MISSING", "(p)")
  case SuccessMarkerNotRegular extends ResolutionRefusal("SUCCESS_MARKER_NOT_REGULAR", "(p)")
  case OutputWalkLimitExceeded extends ResolutionRefusal("OUTPUT_WALK_LIMIT_EXCEEDED", "(p)")
  case OutputWalkFailed extends ResolutionRefusal("OUTPUT_WALK_FAILED", "(p)")
  case RecordDecodeFailed extends ResolutionRefusal("RECORD_DECODE_FAILED", "(f)")

  /** An unmapped failed read: in (a), the Jobs step and (c), a first attribute read that throws
    * anything other than `NoSuchFileException`, or a channel read that throws; in (e), a sidecar
    * type read or an enumeration that throws. The outcome read (g) never gives it.
    */
  case ReadFailed extends ResolutionRefusal("READ_FAILED", "(a)/Jobs/(c)/(e)")
}

/** A refusal: the code, a detail for people, and for OUTCOME_NOT_SUCCEEDED the outcome rule's own
  * result.
  */
final case class ResolutionRefused(
    code: ResolutionRefusal,
    detail: String,
    outcomeRule: Option[ResolutionOutcomeRefusal] = None
)

/** A resolution run that passed every check of the gate. `outcome` is None for the in-run check,
  * which does not read it. No record is held: each listed file was read once, by (c), and its lines
  * were decoded by (f) as they were read.
  */
final class ResolutionPublished private[hadoop] (
    val completion: ResolutionRunCompletion,
    val completionSha256: String,
    val outcome: Option[ResolutionRunOutcome]
) {
  override def toString: String = s"ResolutionPublished($completionSha256)"
}

/** The gate's byte bounds. Only `Production` is reachable through `openResolution`; unit tests
  * lower them through the `private[hadoop]` entries. J11's driver checks the same constants before
  * staging (JOBS.md, "After the computation").
  */
private[hadoop] final case class ResolutionBounds(
    completion: Long,
    outcome: Long,
    jobCompletion: Long,
    listedBytes: Long,
    maxLineBytes: Int
)

private[hadoop] object ResolutionBounds {
  val Production: ResolutionBounds = ResolutionBounds(
    ResolutionGate.CompletionBound,
    ResolutionGate.OutcomeBound,
    ResolutionGate.JobCompletionBound,
    ResolutionGate.ListedBytesBound,
    ResolutionGate.MaxLineBytes
  )
}

/** The directory reads of (e) and of the step (p) walk, as functions of the directory handle, the
  * directory's path relative to the run directory (`.` for the run directory) and, for an entry,
  * its name: the enumeration, the relative attribute read with `NOFOLLOW_LINKS`, and (for (p)) the
  * open of a directory with `NOFOLLOW_LINKS`. A function that throws is a failed read. The public
  * `openResolution` uses `Production` only; unit tests pass reads that throw for named paths or
  * permute the enumeration (JOBS.md, (e) and (p), record 372 NIT 1).
  */
private[hadoop] final case class ResolutionWalkReads(
    enumerate: (SecureDirectoryStream[Path], String) => Iterator[String],
    attributes: (SecureDirectoryStream[Path], String, String) => BasicFileAttributes,
    openDirectory: (SecureDirectoryStream[Path], String, String) => SecureDirectoryStream[Path]
)

private[hadoop] object ResolutionWalkReads {
  private def name(handle: SecureDirectoryStream[Path], entry: String): Path =
    Paths.get(entry)

  val Production: ResolutionWalkReads = ResolutionWalkReads(
    (handle, _) => handle.iterator().asScala.map(_.getFileName.toString),
    (handle, _, entry) =>
      handle
        .getFileAttributeView(name(handle, entry), classOf[BasicFileAttributeView], NoFollow)
        .readAttributes(),
    (handle, _, entry) => handle.newDirectoryStream(name(handle, entry), NoFollow)
  )

  private def NoFollow: LinkOption = LinkOption.NOFOLLOW_LINKS
}

/** `ResolutionGate.openResolution`, the public gate of a resolution run, and the in-run check
  * `openResolutionInRun` (JOBS.md). Each step runs only if every earlier one passed, and the first
  * failure is the only reason. Order: the encoding guard; (a); (g) (public only); (b); Upstreams;
  * Jobs; (c); (d); (e); (p) (in-run only); (f).
  */
object ResolutionGate {
  import NioRelativeRead.{First, FileFailure}

  /** Check (a): the completion, one read. J11 checks the same constant before staging. */
  val CompletionBound: Long = 67108864L

  /** Check (g): the outcome, one read. */
  val OutcomeBound: Long = 67108864L

  /** The Jobs step: each `job-completion.json`, one read. */
  val JobCompletionBound: Long = 67108864L

  /** Check (c): the sum of listed `bytes`. */
  val ListedBytesBound: Long = 268435456L

  /** Check (f): one line, J11's `maxOutputLineBytes`. */
  val MaxLineBytes: Int = 8388608

  /** Step (p): at most this many directory levels below `<job>/output/` are walked. */
  val MaxWalkDepth: Int = 16

  val CompletionName: String = ResolutionRunCompletion.FileName
  val OutcomeName: String = ResolutionRunOutcome.FileName
  val SuccessMarker: String = PublicationLayout.SuccessMarker
  val JobCompletionFile: String = PublicationLayout.JobCompletionFile
  val OutputDirName: String = PublicationLayout.OutputDirName

  /** True when a name element of `p` is `.` or `..`: the element rule of RR B-2's run-path rule,
    * shared by J11's step 6a (`ResolutionPipeline.slotRunDirProblem`) and the upstream step's
    * re-open of a recorded `runDir` (H-1). Reads nothing.
    */
  private[hadoop] def hasDotElement(p: Path): Boolean =
    (0 until p.getNameCount).exists { i =>
      val n = p.getName(i).toString
      n == "." || n == ".."
    }

  private type R[A] = Either[ResolutionRefused, A]

  private def refuse[A](code: ResolutionRefusal, detail: String): R[A] =
    Left(ResolutionRefused(code, detail))

  private val Ok: R[Unit] = Right(())

  /** Opens and checks the resolution run at `runDir` for the asked-for RunId and snapshot under
    * ACC, `ResolutionAcceptance.Production` (exactly the accepted RR SHA-256 of the human
    * acceptance record, work order 5A-HE-ACC; a run naming any other policy SHA-256 is refused
    * POLICY_NOT_ACCEPTED at (b)), with the production bounds, the production directory reads and
    * this JVM's `sun.jnu.encoding`.
    */
  def openResolution(
      fs: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String
  ): Either[ResolutionRefused, ResolutionPublished] =
    openResolutionWith(fs, runDir, runId, snapshot, ResolutionAcceptance.Production)

  /** The F-17 seam (human order phase-5a/276 section 1): `openResolution` with another accepted
    * set. Test-only: synthetic tests pass the Test-classpath set; no runner reaches it. The other
    * parameters are test-only overrides of the bounds, the directory reads and the file-name
    * encoding.
    */
  private[hadoop] def openResolutionWith(
      fs: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String,
      acceptance: PolicyAcceptance,
      bounds: ResolutionBounds = ResolutionBounds.Production,
      reads: ResolutionWalkReads = ResolutionWalkReads.Production,
      fileNameEncoding: String = System.getProperty("sun.jnu.encoding")
  ): Either[ResolutionRefused, ResolutionPublished] =
    gate(
      fs,
      runDir,
      runId,
      snapshot,
      None,
      acceptance,
      bounds,
      reads,
      fileNameEncoding,
      ResolutionJobNames.All
    )

  /** The in-run check (RC-134): used only by J11's driver, after the commit and before the outcome
    * exists. `jobNames` is a test-only override of the job list the Jobs step requires (default
    * `ResolutionJobNames.All`), so that step (p)(2) of an earlier internal job is testable while
    * `JobNames` has one element (work order 5A-HE-I3); the driver passes the default. (a) with the
    * staged bytes' SHA-256 (STAGED_COMPLETION_MISMATCH, checked on the channel bytes after the
    * bound and before strict UTF-8 and the codec); no (g); (b) against the acceptance the run was
    * started under; the upstream and Jobs steps; (c) to (e); (p); (f).
    */
  private[hadoop] def openResolutionInRun(
      fs: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String,
      stagedSha256: String,
      acceptance: PolicyAcceptance,
      bounds: ResolutionBounds = ResolutionBounds.Production,
      reads: ResolutionWalkReads = ResolutionWalkReads.Production,
      fileNameEncoding: String = System.getProperty("sun.jnu.encoding"),
      jobNames: Vector[String] = ResolutionJobNames.All
  ): Either[ResolutionRefused, ResolutionPublished] = {
    require(stagedSha256 != null, "the staged SHA-256 is required")
    gate(
      fs,
      runDir,
      runId,
      snapshot,
      Some(stagedSha256),
      acceptance,
      bounds,
      reads,
      fileNameEncoding,
      jobNames
    )
  }

  private def gate(
      fs: FileSystem,
      runDir: Path,
      runId: RunId,
      snapshot: String,
      staged: Option[String],
      acceptance: PolicyAcceptance,
      bounds: ResolutionBounds,
      reads: ResolutionWalkReads,
      fileNameEncoding: String,
      jobNames: Vector[String]
  ): R[ResolutionPublished] = {
    require(runDir != null && runId != null && snapshot != null, "null argument")
    require(acceptance != null && bounds != null && reads != null, "null argument")
    if (fileNameEncoding != DecisionRunGate.RequiredEncoding)
      refuse(
        ResolutionRefusal.FileNameEncodingUnsupported,
        "sun.jnu.encoding is " + fileNameEncoding + ", not UTF-8; nothing was read"
      )
    else
      NioRelativeRead.openRunDirectory(runDir) match {
        case Left(why)   => refuse(ResolutionRefusal.RunDirectoryNotOpened, why)
        case Right(root) =>
          try
            new Checks(
              fs,
              runDir,
              root,
              runId,
              snapshot,
              staged,
              acceptance,
              bounds,
              reads,
              jobNames
            ).all
          catch {
            // An unmapped IOException is READ_FAILED (JOBS.md).
            case e: IOException =>
              refuse(ResolutionRefusal.ReadFailed, "a read failed: " + e.getClass.getSimpleName)
          } finally NioRelativeRead.closeQuietly(root)
      }
  }

  // ---- code mappings -----------------------------------------------------------------------------

  private def firstText(first: First): String =
    first match {
      case First.Missing    => "the first read finds no file of that name"
      case First.Link       => "the first read reports a symbolic link"
      case First.Directory  => "the first read reports a directory"
      case First.Regular(_) => "the first read reports a regular file"
      case First.Other(w)   => "the first read reports " + w
      case First.Failed(e)  => "the first read failed: " + NioRelativeRead.describe(e)
    }

  private def failureText(f: FileFailure): String =
    f match {
      case FileFailure.FirstRead(first) => firstText(first)
      case FileFailure.Open(e)          => "the open failed: " + NioRelativeRead.describe(e)
      case FileFailure.SecondRead(w)    => "the second read: " + w
      case FileFailure.Channel(e)       => "the channel read failed: " + NioRelativeRead.describe(e)
      case FileFailure.PassedBound(b)   => "the read passed the bound of " + b + " bytes"
    }

  /** (a): NOT_PUBLISHED when the first read finds no file of that name; READ_FAILED when the first
    * read throws anything else or the channel read throws; COMPLETION_TOO_LARGE past the bound;
    * otherwise (a link, FIFO, directory or other file, a null `fileKey`, a failed open, a second
    * read that throws or reports another type or `fileKey`) COMPLETION_NOT_REGULAR.
    */
  private[hadoop] def completionReadCode(f: FileFailure): ResolutionRefusal =
    f match {
      case FileFailure.FirstRead(First.Missing)   => ResolutionRefusal.NotPublished
      case FileFailure.FirstRead(First.Failed(_)) => ResolutionRefusal.ReadFailed
      case FileFailure.Channel(_)                 => ResolutionRefusal.ReadFailed
      case FileFailure.PassedBound(_)             => ResolutionRefusal.CompletionTooLarge
      case _                                      => ResolutionRefusal.CompletionNotRegular
    }

  /** The Jobs step's read of `job-completion.json`, mapped as (a) is. */
  private[hadoop] def jobCompletionReadCode(f: FileFailure): ResolutionRefusal =
    f match {
      case FileFailure.FirstRead(First.Missing)   => ResolutionRefusal.JobCompletionMissing
      case FileFailure.FirstRead(First.Failed(_)) => ResolutionRefusal.ReadFailed
      case FileFailure.Channel(_)                 => ResolutionRefusal.ReadFailed
      case FileFailure.PassedBound(_)             => ResolutionRefusal.JobCompletionTooLarge
      case _                                      => ResolutionRefusal.JobCompletionNotRegular
    }

  /** (c) and (p)(2): a listed file's last segment. A link or no file of that name is MISSING_FILE
    * (the step sorts it absent); a first read that throws, or a channel read that throws, is
    * READ_FAILED; anything else (a directory, FIFO or other file, a null `fileKey`, a failed open,
    * a second read that throws or reports another type or `fileKey`) is FILE_NOT_REGULAR.
    */
  private[hadoop] def listedReadCode(f: FileFailure): ResolutionRefusal =
    f match {
      case FileFailure.FirstRead(First.Missing | First.Link) => ResolutionRefusal.MissingFile
      case FileFailure.FirstRead(First.Failed(_))            => ResolutionRefusal.ReadFailed
      case FileFailure.Channel(_)                            => ResolutionRefusal.ReadFailed
      case _                                                 => ResolutionRefusal.FileNotRegular
    }

  /** (p)(1): `_SUCCESS`. */
  private[hadoop] def successReadCode(f: FileFailure): ResolutionRefusal =
    f match {
      case FileFailure.FirstRead(First.Missing)   => ResolutionRefusal.SuccessMarkerMissing
      case FileFailure.FirstRead(First.Failed(_)) => ResolutionRefusal.ReadFailed
      case FileFailure.Channel(_)                 => ResolutionRefusal.ReadFailed
      case _                                      => ResolutionRefusal.SuccessMarkerNotRegular
    }

  /** Why a step (ii) walk of directory segments stopped. */
  private enum SegmentStop {
    case Missing(at: String)
    case Link(at: String)
    case NotDirectory(at: String, what: String)
    case Failed(at: String, error: Throwable)
    case OpenFailed(at: String, error: Throwable)
  }

  /** Jobs-step codes for a `<job>` or `output` segment. */
  private def jobSegmentRefusal(stop: SegmentStop): ResolutionRefused =
    stop match {
      case SegmentStop.Missing(at) =>
        ResolutionRefused(ResolutionRefusal.JobCompletionMissing, at + ": no file of that name")
      case SegmentStop.Link(at) =>
        ResolutionRefused(ResolutionRefusal.JobCompletionNotRegular, at + ": a symbolic link")
      case SegmentStop.NotDirectory(at, what) =>
        ResolutionRefused(ResolutionRefusal.JobCompletionNotRegular, at + ": " + what)
      case SegmentStop.Failed(at, e) =>
        ResolutionRefused(
          ResolutionRefusal.ReadFailed,
          at + ": the read failed: " + NioRelativeRead.describe(e)
        )
      case SegmentStop.OpenFailed(at, e) =>
        ResolutionRefused(
          ResolutionRefusal.JobCompletionNotRegular,
          at + ": the open failed: " + NioRelativeRead.describe(e)
        )
    }

  /** (c), (e) and (p)(2) codes for a directory segment of a listed path. */
  private def listedSegmentRefusal(stop: SegmentStop): ResolutionRefused =
    stop match {
      case SegmentStop.Missing(at) =>
        ResolutionRefused(ResolutionRefusal.MissingFile, at + ": no file of that name")
      case SegmentStop.Link(at) =>
        ResolutionRefused(ResolutionRefusal.MissingFile, at + ": a symbolic link")
      case SegmentStop.NotDirectory(at, what) =>
        ResolutionRefused(ResolutionRefusal.FileNotRegular, at + ": " + what)
      case SegmentStop.Failed(at, e) =>
        ResolutionRefused(
          ResolutionRefusal.ReadFailed,
          at + ": the read failed: " + NioRelativeRead.describe(e)
        )
      case SegmentStop.OpenFailed(at, e) =>
        ResolutionRefused(
          ResolutionRefusal.FileNotRegular,
          at + ": the open failed: " + NioRelativeRead.describe(e)
        )
    }

  /** True when `name` is `.<n>.crc` for a name `n` in `names`. */
  private def isSidecarOf(name: String, names: Set[String]): Boolean =
    name.length > 5 && name.startsWith(".") && name.endsWith(".crc") &&
      names.contains(name.substring(1, name.length - 4))

  private def less(a: String, b: String): Boolean = UnsignedUtf8.compare(a, b) < 0

  /** What (e) and the (p) walk keep (JOBS.md, W-S1): the least failed-read path and the least
    * violation path under `UnsignedUtf8`, with their reasons, and two counts. Its size does not
    * grow with the number of entries.
    */
  private final class LeastPaths {
    private var leastFailed: Option[(String, String)] = None
    private var leastViolation: Option[(String, ResolutionRefusal, String)] = None
    private var failedReads: Long = 0L
    private var violations: Long = 0L

    def failedRead(path: String, why: String): Unit = {
      failedReads += 1L
      if (leastFailed.forall(f => less(path, f._1))) leastFailed = Some((path, why))
    }

    def violation(path: String, code: ResolutionRefusal, why: String): Unit = {
      violations += 1L
      if (leastViolation.forall(v => less(path, v._1))) leastViolation = Some((path, code, why))
    }

    /** `failedCode` at the least failed-read path if any read failed; else the violation at the
      * least violation path; else passed.
      */
    def result(failedCode: ResolutionRefusal): R[Unit] =
      leastFailed match {
        case Some((path, why)) =>
          refuse(
            failedCode,
            path + ": " + why + " (" + failedReads + " failed read(s), " + violations +
              " violation(s))"
          )
        case None =>
          leastViolation match {
            case Some((path, code, why)) =>
              refuse(code, path + ": " + why + " (" + violations + " violation(s))")
            case None => Ok
          }
      }
  }

  /** One listed artifact file, as RRC lists it. */
  private final case class Listed(
      path: String,
      artifact: ResolutionArtifact,
      bytes: Long,
      sha256: String
  )

  /** The one streamed read of a listed file: its byte count, SHA-256, LF count, whether it ends
    * with LF (or is empty), and its first line that does not decode (check (f)), if any.
    */
  private final case class Streamed(
      bytes: Long,
      sha256: String,
      passedListed: Boolean,
      lfCount: Long,
      endsWithLf: Boolean,
      firstUndecoded: Option[Long]
  )

  private def codecOf(a: ResolutionArtifact): WireCodec[?] =
    a match {
      case ResolutionArtifact.Authorships      => AuthorshipRecord
      case ResolutionArtifact.Counts           => ResearcherCount
      case ResolutionArtifact.DerivedDecisions => MatchDecisionV2
      case ResolutionArtifact.Membership       => ResearcherMembership
      case ResolutionArtifact.Researchers      => CanonicalResearcher
      case ResolutionArtifact.ReviewItems      => ReviewQueueItem
    }

  /** Check (f) on one line: strict UTF-8, strict JSON, the artifact's codec and its canonical
    * encoding, each ID typed by its field (`ResolutionWire.decodeLine`).
    */
  private def decodes(a: ResolutionArtifact, line: Array[Byte]): Boolean =
    try ResolutionWire.decodeLine(codecOf(a), line).isRight
    catch { case NonFatal(_) => false }

  /** Streams one listed file's channel in 64 KiB chunks to its SHA-256, LF framing and (when
    * `artifact` is given) the decoding of each line. The read stops after the chunk that passes
    * `listedBytes`. A line longer than `maxLineBytes` is never held and does not decode.
    */
  private def stream(
      channel: SeekableByteChannel,
      listedBytes: Long,
      maxLineBytes: Int,
      artifact: Option[ResolutionArtifact]
  ): Either[FileFailure, Streamed] =
    try {
      val sha = MessageDigest.getInstance("SHA-256")
      val chunk = ByteBuffer.allocate(NioRelativeRead.ChunkBytes)
      val array = chunk.array()
      val line = new java.io.ByteArrayOutputStream()
      var oversize = false
      var total = 0L
      var lfs = 0L
      var lastByte = -1
      var done = false
      var passed = false
      var firstUndecoded: Option[Long] = None
      def append(from: Int, until: Int): Unit =
        if (artifact.isDefined && firstUndecoded.isEmpty && !oversize && until > from) {
          if (line.size().toLong + (until - from).toLong > maxLineBytes.toLong) {
            oversize = true
            line.reset()
          } else line.write(array, from, until - from)
        }
      while (!done && !passed) {
        chunk.clear()
        val n = channel.read(chunk)
        if (n < 0) done = true
        else if (n > 0) {
          total += n.toLong
          sha.update(array, 0, n)
          if (total > listedBytes) passed = true
          else {
            var start = 0
            var i = 0
            while (i < n) {
              if (array(i) == 0x0a) {
                append(start, i)
                lfs += 1L
                artifact.foreach { a =>
                  if (firstUndecoded.isEmpty && (oversize || !decodes(a, line.toByteArray)))
                    firstUndecoded = Some(lfs)
                }
                line.reset()
                oversize = false
                start = i + 1
              }
              i += 1
            }
            append(start, n)
            lastByte = array(n - 1).toInt
          }
        }
      }
      Right(
        Streamed(
          total,
          "sha256:" + IdHash.hex(sha.digest()),
          passed,
          lfs,
          total == 0L || lastByte == 0x0a,
          firstUndecoded
        )
      )
    } catch { case NonFatal(e) => Left(FileFailure.Channel(e)) }

  /** The checks of one gate call, on one run-directory handle. */
  private final class Checks(
      fs: FileSystem,
      runDir: Path,
      root: SecureDirectoryStream[Path],
      runId: RunId,
      snapshot: String,
      staged: Option[String],
      acceptance: PolicyAcceptance,
      bounds: ResolutionBounds,
      reads: ResolutionWalkReads,
      jobNames: Vector[String]
  ) {
    private val fsys = runDir.getFileSystem

    private def name(segment: String): Either[Throwable, Path] =
      try Right(fsys.getPath(segment))
      catch { case NonFatal(e) => Left(e) }

    def all: R[ResolutionPublished] =
      for {
        read <- completion
        (rrc, sha) = read
        outcome <- if (staged.isEmpty) outcomeRead.map(Some(_)) else Right(None)
        _ <- policy(rrc)
        _ <- upstreams(rrc)
        jobFiles <- jobsStep(rrc)
        listed = listedFiles(rrc)
        streamed <- listedFilesStep(listed)
        _ <- lineCounts(rrc, listed, streamed)
        _ <- unlisted(listed)
        _ <- if (staged.isDefined) publicationRule(jobFiles) else Ok
        _ <- decodeStep(listed, streamed)
      } yield new ResolutionPublished(rrc, sha, outcome)

    // ---- (a) ---------------------------------------------------------------------------------

    private def completion: R[(ResolutionRunCompletion, String)] =
      name(CompletionName) match {
        case Left(e) =>
          refuse(ResolutionRefusal.ReadFailed, "the completion's name: " + e.getClass.getSimpleName)
        case Right(n) =>
          NioRelativeRead.readRegular(root, n, bounds.completion) match {
            case Left(f) => refuse(completionReadCode(f), CompletionName + ": " + failureText(f))
            case Right((_, bytes)) =>
              val sha = DecisionRunGate.sha256Of(bytes)
              if (staged.exists(_ != sha))
                refuse(
                  ResolutionRefusal.StagedCompletionMismatch,
                  CompletionName + " has " + sha + ", not the staged bytes' " + staged.get
                )
              else
                ResolutionRunCompletion.readBytes(bytes) match {
                  case Left(errors) =>
                    refuse(
                      ResolutionRefusal.MalformedRunCompletion,
                      errors.take(5).map(e => e.path + ": " + e.message).mkString("; ")
                    )
                  case Right(c) =>
                    if (c.runId != runId)
                      refuse(ResolutionRefusal.WrongRunId, "the completion names " + c.runId.value)
                    else if (c.snapshot != snapshot)
                      refuse(
                        ResolutionRefusal.WrongSnapshot,
                        "the completion names snapshot " + c.snapshot
                      )
                    else Right((c, sha))
                }
          }
      }

    // ---- (g) ---------------------------------------------------------------------------------

    /** Every failure to read the outcome, and every codec refusal (R1 to R10), is
      * OUTCOME_NOT_READABLE; the core outcome rule's refusal is OUTCOME_NOT_SUCCEEDED.
      */
    private def outcomeRead: R[ResolutionRunOutcome] =
      name(OutcomeName) match {
        case Left(e) =>
          refuse(
            ResolutionRefusal.OutcomeNotReadable,
            "the outcome's name: " + e.getClass.getSimpleName
          )
        case Right(n) =>
          NioRelativeRead.readRegular(root, n, bounds.outcome) match {
            case Left(f) =>
              refuse(ResolutionRefusal.OutcomeNotReadable, OutcomeName + ": " + failureText(f))
            case Right((_, bytes)) =>
              ResolutionRunOutcome.readBytes(bytes) match {
                case Left(errors) =>
                  refuse(
                    ResolutionRefusal.OutcomeNotReadable,
                    errors.take(5).map(e => e.path + ": " + e.message).mkString("; ")
                  )
                case Right(o) =>
                  ResolutionOutcomeRule.check(o, runId, snapshot) match {
                    case None       => Right(o)
                    case Some(rule) =>
                      Left(
                        ResolutionRefused(
                          ResolutionRefusal.OutcomeNotSucceeded,
                          "the outcome rule refuses: " + rule.wire,
                          Some(rule)
                        )
                      )
                  }
              }
          }
      }

    // ---- (b) ---------------------------------------------------------------------------------

    private def policy(c: ResolutionRunCompletion): R[Unit] =
      if (acceptance.accepts(c.policySha256)) Ok
      else
        refuse(
          ResolutionRefusal.PolicyNotAccepted,
          "policySha256 " + c.policySha256 + " is not in the accepted set"
        )

    // ---- Upstreams ---------------------------------------------------------------------------

    private def upstreams(c: ResolutionRunCompletion): R[Unit] =
      c.upstreams.foldLeft(Ok)((earlier, u) => earlier.flatMap(_ => upstream(u)))

    private def refused(u: RrcUpstream, why: String): R[Unit] =
      refuse(ResolutionRefusal.UpstreamRefused, u.role.wire + ": " + why)

    private def mismatch(
        u: RrcUpstream,
        sha: String,
        evidence: String,
        labels: Vector[String]
    ): R[Unit] =
      if (u.completionSha256 != sha)
        refuse(
          ResolutionRefusal.UpstreamMismatch,
          u.role.wire + ": recorded completionSha256 " + u.completionSha256 + ", the gate's " + sha
        )
      else if (u.evidenceClass != evidence)
        refuse(
          ResolutionRefusal.UpstreamMismatch,
          u.role.wire + ": recorded evidenceClass " + u.evidenceClass + ", the gate's " + evidence
        )
      else if (labels.nonEmpty && u.labels != labels)
        refuse(
          ResolutionRefusal.UpstreamMismatch,
          u.role.wire + ": recorded labels " + u.labels.mkString(", ") + ", the run's " +
            labels.mkString(", ")
        )
      else Ok

    private def gateText(r: PublicationRefused): String = r.reason.wire + ": " + r.detail

    private def upstream(u: RrcUpstream): R[Unit] = {
      val local =
        try Right(Paths.get(u.runDir))
        catch { case NonFatal(e) => Left(e) }
      local match {
        case Left(e) =>
          refused(u, "the recorded runDir is not a local path: " + e.getClass.getSimpleName)
        case Right(dir) if ResolutionGate.hasDotElement(dir) =>
          // H-1 (human order phase-5a/453 section 1; RR section 7.6, "A recorded runDir in a
          // reader's re-open"): judged on its path elements before any open of this upstream,
          // alike for all five roles; never normalized, resolved or opened.
          refused(
            u,
            "the recorded runDir has a . or .. element, so this upstream is not opened (H-1)"
          )
        case Right(dir) =>
          val hadoopDir = new HadoopPath(dir.toUri)
          u.role match {
            case ResolutionUpstreamRole.Decision =>
              DecisionRunGate.openDecisionRun(dir) match {
                case p: DecisionRunRead.Present =>
                  if (!DecisionRunGate.binds(p, u.runId, u.snapshot))
                    refused(
                      u,
                      "the decision run is present but not bound for the recorded RunId and " +
                        "snapshot (a listed file absent or with another SHA-256, or another run)"
                    )
                  else
                    mismatch(
                      u,
                      p.completionSha256,
                      p.completion.evidenceClass,
                      Vector(p.completion.decisionPolicyVersion)
                    )
                case DecisionRunRead.NotStrict(row, at, detail) =>
                  refused(u, "not strict, row " + row.wire + " at " + at + ": " + detail)
                case DecisionRunRead.Absent => refused(u, "no decision-run completion")
                case DecisionRunRead.EncodingUnsupported(e) =>
                  refused(u, DecisionRunGate.EncodingStop + " (" + e + ")")
              }
            case ResolutionUpstreamRole.Candidate =>
              CandidateGate.openCandidateEvidence(fs, hadoopDir, u.runId, u.snapshot) match {
                case Left(r)                      => refused(u, gateText(r))
                case Right((published, evidence)) =>
                  mismatch(
                    u,
                    published.completionSha256,
                    evidence,
                    Vector(
                      published.completion.blockingPolicyVersion,
                      published.completion.featureSetVersion
                    )
                  )
              }
            case ResolutionUpstreamRole.Identifier =>
              CandidateGate.openIdentifierEvidence(fs, hadoopDir, u.runId, u.snapshot) match {
                case Left(r)  => refused(u, gateText(r))
                case Right(e) =>
                  mismatch(u, e.published.completionSha256, e.evidenceClass, Vector.empty)
              }
            case ResolutionUpstreamRole.DblpExtract =>
              PublicationGate.openDblpExtractEvidence(fs, hadoopDir, u.runId, u.snapshot) match {
                case Left(r)  => refused(u, gateText(r))
                case Right(e) => mismatch(u, e.runCompletionSha256, e.evidenceClass, Vector.empty)
              }
            case ResolutionUpstreamRole.SourceNormalize =>
              PublicationGate.openSourceEvidence(fs, hadoopDir, u.runId, u.snapshot) match {
                case Left(r)  => refused(u, gateText(r))
                case Right(e) => mismatch(u, e.runCompletionSha256, e.evidenceClass, Vector.empty)
              }
          }
      }
    }

    // ---- step (ii) walks ---------------------------------------------------------------------

    /** Walks `segments` below `from` by RR section 2.1 step (ii): each segment read relative to its
      * parent before it is opened, and opened only when that read reports a directory. Right with
      * the last handle; every handle opened on the way is in `opened`, which the caller closes.
      * `prefix` is the run-relative path of `from` (empty for the run directory).
      */
    private def walk(
        from: SecureDirectoryStream[Path],
        prefix: String,
        segments: Vector[String],
        opened: scala.collection.mutable.ArrayBuffer[SecureDirectoryStream[Path]]
    ): Either[SegmentStop, SecureDirectoryStream[Path]] = {
      var handle = from
      var stop: Option[SegmentStop] = None
      var at = prefix
      val it = segments.iterator
      while (stop.isEmpty && it.hasNext) {
        val segment = it.next()
        at = if (at.isEmpty) segment else at + "/" + segment
        name(segment) match {
          case Left(e)  => stop = Some(SegmentStop.Failed(at, e))
          case Right(n) =>
            NioRelativeRead.first(handle, n) match {
              case First.Directory =>
                NioRelativeRead.openSegment(handle, n) match {
                  case Left(e)     => stop = Some(SegmentStop.OpenFailed(at, e))
                  case Right(next) =>
                    opened += next
                    handle = next
                }
              case First.Missing    => stop = Some(SegmentStop.Missing(at))
              case First.Link       => stop = Some(SegmentStop.Link(at))
              case First.Failed(e)  => stop = Some(SegmentStop.Failed(at, e))
              case First.Regular(_) => stop = Some(SegmentStop.NotDirectory(at, "a regular file"))
              case First.Other(w)   => stop = Some(SegmentStop.NotDirectory(at, w))
            }
        }
      }
      stop.toLeft(handle)
    }

    private def withWalk[A](
        from: SecureDirectoryStream[Path],
        prefix: String,
        segments: Vector[String]
    )(body: Either[SegmentStop, SecureDirectoryStream[Path]] => A): A = {
      val opened = scala.collection.mutable.ArrayBuffer.empty[SecureDirectoryStream[Path]]
      try body(walk(from, prefix, segments, opened))
      finally opened.reverseIterator.foreach(NioRelativeRead.closeQuietly)
    }

    // ---- Jobs --------------------------------------------------------------------------------

    /** The job completions in `jobs` order, each with its decoded `files` (paths relative to its
      * output directory), kept for step (p).
      */
    private def jobsStep(c: ResolutionRunCompletion): R[Vector[(String, JobCompletion)]] =
      if (c.jobs.map(_.job) != jobNames)
        refuse(
          ResolutionRefusal.CompletionMismatch,
          "jobs is [" + c.jobs.map(_.job).mkString(", ") + "], not [" +
            jobNames.mkString(", ") + "]"
        )
      else {
        val out = Vector.newBuilder[(String, JobCompletion)]
        val failed = c.jobs.iterator
          .map { j =>
            jobCompletion(j.job, j.completionSha256) match {
              case Left(r)   => Some(r)
              case Right(jc) =>
                out += j.job -> jc
                None
            }
          }
          .collectFirst { case Some(r) => r }
        failed match {
          case Some(r) => Left(r)
          case None    =>
            val all = out.result()
            lastJobFiles(c, all.last._1, all.last._2).map(_ => all)
        }
      }

    private def jobCompletion(job: String, recorded: String): R[JobCompletion] =
      withWalk(root, "", Vector(job, OutputDirName)) {
        case Left(stop)    => Left(jobSegmentRefusal(stop))
        case Right(output) =>
          val at = job + "/" + OutputDirName + "/" + JobCompletionFile
          name(JobCompletionFile) match {
            case Left(e) =>
              refuse(ResolutionRefusal.ReadFailed, at + ": " + e.getClass.getSimpleName)
            case Right(n) =>
              NioRelativeRead.readRegular(output, n, bounds.jobCompletion) match {
                case Left(f) => refuse(jobCompletionReadCode(f), at + ": " + failureText(f))
                case Right((_, bytes)) =>
                  val sha = DecisionRunGate.sha256Of(bytes)
                  StrictUtf8.decode(bytes).toOption.flatMap(JobCompletionCodec.parse) match {
                    case None =>
                      refuse(
                        ResolutionRefusal.CompletionMismatch,
                        at + " is not strict UTF-8 or not a strict job-completion-v1 record"
                      )
                    case Some(jc) =>
                      if (sha != recorded)
                        refuse(
                          ResolutionRefusal.CompletionMismatch,
                          at + " has " + sha + ", the completion lists " + recorded
                        )
                      else if (jc.job != job || jc.runId != runId.value || jc.snapshot != snapshot)
                        refuse(
                          ResolutionRefusal.CompletionMismatch,
                          at + " names " + jc.job + ", " + jc.runId + ", " + jc.snapshot
                        )
                      else Right(jc)
                  }
              }
          }
      }

    /** The last job's files, each path prefixed with `<job>/output/`, are exactly RRC's artifact
      * files with RRC's `bytes` and SHA-256.
      */
    private def lastJobFiles(
        c: ResolutionRunCompletion,
        job: String,
        jc: JobCompletion
    ): R[Unit] = {
      val prefix = job + "/" + OutputDirName + "/"
      def sorted(v: Vector[(String, Long, String)]) =
        v.sortWith((x, y) => less(x._1, y._1))
      val fromJob = sorted(jc.files.map(f => (prefix + f.path, f.bytes, f.sha256)))
      val fromRrc = sorted(c.artifacts.flatMap(_.files).map(f => (f.path, f.bytes, f.sha256)))
      if (fromJob == fromRrc) Ok
      else
        refuse(
          ResolutionRefusal.CompletionMismatch,
          job + ": the job completion lists " + fromJob.size + " file(s) that are not exactly the " +
            fromRrc.size + " artifact file(s) of the completion, with their bytes and SHA-256"
        )
    }

    // ---- (c) ---------------------------------------------------------------------------------

    private def listedFiles(c: ResolutionRunCompletion): Vector[Listed] =
      c.artifacts
        .flatMap(a => a.files.map(f => Listed(f.path, a.artifact, f.bytes, f.sha256)))
        .sortWith((x, y) => less(x.path, y.path))

    /** The listed-bytes bound, then each listed file once, in `UnsignedUtf8` path order; the first
      * file with a failure decides.
      */
    private def listedFilesStep(listed: Vector[Listed]): R[Vector[Streamed]] = {
      val total =
        try Some(listed.foldLeft(0L)((sum, f) => Math.addExact(sum, f.bytes)))
        catch { case _: ArithmeticException => None }
      total match {
        case None =>
          refuse(ResolutionRefusal.ResolutionLimitExceeded, "listed bytes overflow a 64-bit sum")
        case Some(n) if n > bounds.listedBytes =>
          refuse(
            ResolutionRefusal.ResolutionLimitExceeded,
            "listed bytes " + n + " exceed " + bounds.listedBytes
          )
        case Some(_) =>
          val out = Vector.newBuilder[Streamed]
          val failed = listed.iterator
            .map { f =>
              readListed(root, "", f.path, f.bytes, f.sha256, Some(f.artifact)) match {
                case Left(r)  => Some(r)
                case Right(s) =>
                  out += s
                  None
              }
            }
            .collectFirst { case Some(r) => r }
          failed.toLeft(out.result())
      }
    }

    /** Steps (ii) to (v) and the one streamed read of one listed file below `from`, whose
      * run-relative path is `prefix`; `path` is relative to `from`.
      */
    private def readListed(
        from: SecureDirectoryStream[Path],
        prefix: String,
        path: String,
        listedBytes: Long,
        listedSha256: String,
        artifact: Option[ResolutionArtifact]
    ): R[Streamed] = {
      val segments = path.split("/", -1).toVector
      val shown = if (prefix.isEmpty) path else prefix + "/" + path
      withWalk(from, prefix, segments.init) {
        case Left(stop) => Left(listedSegmentRefusal(stop))
        case Right(dir) =>
          name(segments.last) match {
            case Left(e) =>
              refuse(ResolutionRefusal.ReadFailed, shown + ": " + e.getClass.getSimpleName)
            case Right(n) =>
              NioRelativeRead.withRegular(dir, n)((_, channel) =>
                stream(channel, listedBytes, bounds.maxLineBytes, artifact)
              ) match {
                case Left(f)  => refuse(listedReadCode(f), shown + ": " + failureText(f))
                case Right(s) =>
                  if (s.passedListed || s.bytes != listedBytes)
                    refuse(
                      ResolutionRefusal.WrongSize,
                      shown + ": read " + (if (s.passedListed) "more than " + listedBytes
                                           else s.bytes.toString) +
                        " bytes, listed " + listedBytes
                    )
                  else if (s.sha256 != listedSha256)
                    refuse(
                      ResolutionRefusal.WrongHash,
                      shown + ": " + s.sha256 + ", listed " + listedSha256
                    )
                  else Right(s)
              }
          }
      }
    }

    // ---- (d) ---------------------------------------------------------------------------------

    private def lineCounts(
        c: ResolutionRunCompletion,
        listed: Vector[Listed],
        streamed: Vector[Streamed]
    ): R[Unit] = {
      val byPath = listed.map(_.path).zip(streamed).toMap
      val wrong = c.artifacts.iterator.flatMap { a =>
        val files = a.files.map(f => f.path -> byPath(f.path))
        val unterminated = files.filterNot(_._2.endsWithLf).map(_._1)
        val lfs = files.map(_._2.lfCount).sum
        if (unterminated.nonEmpty)
          Some(a.artifact.wire + ": bytes after the last LF in " + unterminated.mkString(", "))
        else if (lfs != a.records)
          Some(a.artifact.wire + ": " + lfs + " LF(s), records " + a.records)
        else None
      }
      if (wrong.hasNext) refuse(ResolutionRefusal.CompletionMismatch, wrong.next()) else Ok
    }

    // ---- (e) ---------------------------------------------------------------------------------

    /** A directory that holds a listed file holds nothing but listed files and their `.<name>.crc`
      * sidecars; a sidecar is accepted only when its no-follow type read reports a regular file
      * (D8). Directories in `UnsignedUtf8` order of their run-relative paths, each reached from the
      * run-directory handle by step (ii). A directory that (c) reached and that this walk can no
      * longer reach stops (e) at once with the walk's own code (MISSING_FILE, FILE_NOT_REGULAR or
      * READ_FAILED), dropping failed reads already recorded at lesser paths, as the Scala 2.12
      * reader does (BC-S2-1; record 388 finding 3). Otherwise a failed read does not stop (e):
      * READ_FAILED at the least failed-read path if any read failed, else the violation at the
      * least violation path.
      */
    private def unlisted(listed: Vector[Listed]): R[Unit] = {
      val byDirectory: Vector[(Vector[String], Set[String])] =
        listed
          .groupBy(f => f.path.split("/", -1).toVector.init)
          .toVector
          .map { case (dir, fs) => dir -> fs.map(_.path.split("/", -1).last).toSet }
          .sortWith((x, y) => less(x._1.mkString("/"), y._1.mkString("/")))
      val state = new LeastPaths
      val stopped = byDirectory.iterator
        .map { case (dir, names) =>
          val dirPath = if (dir.isEmpty) "." else dir.mkString("/")
          val prefix = if (dir.isEmpty) "" else dirPath + "/"
          if (dir.isEmpty) {
            listEntries(root, dirPath, prefix, names, state)
            None
          } else
            withWalk(root, "", dir) {
              case Left(stop)    => Some(listedSegmentRefusal(stop))
              case Right(handle) =>
                listEntries(handle, dirPath, prefix, names, state)
                None
            }
        }
        .collectFirst { case Some(r) => r }
      stopped match {
        case Some(r) => Left(r)
        case None    => state.result(ResolutionRefusal.ReadFailed)
      }
    }

    private def listEntries(
        handle: SecureDirectoryStream[Path],
        dirPath: String,
        prefix: String,
        names: Set[String],
        state: LeastPaths
    ): Unit =
      try {
        val it = reads.enumerate(handle, dirPath)
        while (it.hasNext) {
          val entry = it.next()
          val path = prefix + entry
          if (!names.contains(entry)) {
            if (isSidecarOf(entry, names)) {
              val kind =
                try Right(reads.attributes(handle, dirPath, entry))
                catch { case NonFatal(e) => Left(e) }
              kind match {
                case Right(a) if a.isRegularFile => ()
                case Right(a)                    =>
                  state.violation(
                    path,
                    ResolutionRefusal.UnlistedEntry,
                    "a sidecar name holds " + kindText(a)
                  )
                case Left(e) =>
                  state.failedRead(
                    path,
                    "the sidecar's type read failed: " + NioRelativeRead.describe(e)
                  )
              }
            } else
              state.violation(
                path,
                ResolutionRefusal.UnlistedFile,
                "neither a listed file nor the sidecar of one"
              )
          }
        }
      } catch {
        case NonFatal(e) =>
          state.failedRead(dirPath, "the enumeration failed: " + NioRelativeRead.describe(e))
      }

    private def kindText(a: BasicFileAttributes): String =
      if (a.isSymbolicLink) "a symbolic link"
      else if (a.isDirectory) "a directory"
      else if (a.isRegularFile) "a regular file"
      else "neither a regular file, a directory nor a link"

    // ---- (p), in-run only --------------------------------------------------------------------

    private def publicationRule(jobFiles: Vector[(String, JobCompletion)]): R[Unit] = {
      val last = jobFiles.size - 1
      jobFiles.zipWithIndex.foldLeft(Ok) { case (earlier, ((job, jc), index)) =>
        earlier.flatMap(_ => publicationRuleOf(job, jc, index == last))
      }
    }

    private def publicationRuleOf(job: String, jc: JobCompletion, isLast: Boolean): R[Unit] = {
      val outputPath = job + "/" + OutputDirName
      withWalk(root, "", Vector(job, OutputDirName)) {
        case Left(stop)    => Left(jobSegmentRefusal(stop))
        case Right(output) =>
          for {
            _ <- successMarker(output, outputPath)
            _ <-
              if (isLast) Ok
              else
                jc.files
                  .sortWith((x, y) => less(x.path, y.path))
                  .foldLeft(Ok)((earlier, f) =>
                    earlier.flatMap(_ =>
                      readListed(output, outputPath, f.path, f.bytes, f.sha256, None).map(_ => ())
                    )
                  )
            _ <- outputWalk(output, outputPath, jc.files.map(_.path).toSet)
          } yield ()
      }
    }

    private def successMarker(output: SecureDirectoryStream[Path], outputPath: String): R[Unit] = {
      val at = outputPath + "/" + SuccessMarker
      name(SuccessMarker) match {
        case Left(e)  => refuse(ResolutionRefusal.ReadFailed, at + ": " + e.getClass.getSimpleName)
        case Right(n) =>
          NioRelativeRead.withRegular(output, n)((_, _) => Right(())) match {
            case Left(f)  => refuse(successReadCode(f), at + ": " + failureText(f))
            case Right(_) => Ok
          }
      }
    }

    /** (p)(3): the walk of the whole `<job>/output/` subtree (JOBS.md (p) item 3). */
    private def outputWalk(
        output: SecureDirectoryStream[Path],
        outputPath: String,
        listed: Set[String]
    ): R[Unit] = {
      val state = new LeastPaths
      def accepted(relative: String): Boolean = {
        val last = relative.substring(relative.lastIndexOf('/') + 1)
        listed.contains(relative) || relative == SuccessMarker || relative == JobCompletionFile ||
        (last.startsWith(".") && last.endsWith(".crc"))
      }
      def visit(handle: SecureDirectoryStream[Path], relative: String, depth: Int): Unit = {
        val dirPath = if (relative.isEmpty) outputPath else outputPath + "/" + relative
        try {
          val it = reads.enumerate(handle, dirPath)
          while (it.hasNext) {
            val entry = it.next()
            val child = if (relative.isEmpty) entry else relative + "/" + entry
            val childPath = outputPath + "/" + child
            val attributes =
              try Right(reads.attributes(handle, dirPath, entry))
              catch { case NonFatal(e) => Left(e) }
            attributes match {
              case Left(e) =>
                state.failedRead(
                  childPath,
                  "the attribute read failed: " + NioRelativeRead.describe(e)
                )
              case Right(a) if a.isDirectory && !a.isSymbolicLink =>
                if (depth + 1 > MaxWalkDepth)
                  state.violation(
                    childPath,
                    ResolutionRefusal.OutputWalkLimitExceeded,
                    "a directory more than " + MaxWalkDepth + " levels below " + outputPath
                  )
                else {
                  val opened =
                    try Right(reads.openDirectory(handle, dirPath, entry))
                    catch { case NonFatal(e) => Left(e) }
                  opened match {
                    case Left(e) =>
                      state.failedRead(
                        childPath,
                        "the directory does not open: " + NioRelativeRead.describe(e)
                      )
                    case Right(next) =>
                      try visit(next, child, depth + 1)
                      finally NioRelativeRead.closeQuietly(next)
                  }
                }
              case Right(a) if a.isRegularFile =>
                if (!accepted(child))
                  state.violation(
                    childPath,
                    ResolutionRefusal.UnlistedFile,
                    "an unlisted regular file below " + outputPath
                  )
              case Right(a) =>
                if (listed.contains(child))
                  state.violation(
                    childPath,
                    ResolutionRefusal.FileNotRegular,
                    "a listed path holds " + kindText(a)
                  )
                else
                  state.violation(
                    childPath,
                    ResolutionRefusal.UnlistedEntry,
                    "an entry that is neither a directory nor a regular file: " + kindText(a)
                  )
            }
          }
        } catch {
          case NonFatal(e) =>
            state.failedRead(dirPath, "the enumeration failed: " + NioRelativeRead.describe(e))
        }
      }
      visit(output, "", 0)
      state.result(ResolutionRefusal.OutputWalkFailed)
    }

    // ---- (f) ---------------------------------------------------------------------------------

    private def decodeStep(listed: Vector[Listed], streamed: Vector[Streamed]): R[Unit] =
      listed.zip(streamed).collectFirst {
        case (f, s) if s.firstUndecoded.isDefined => (f, s)
      } match {
        case Some((f, s)) =>
          refuse(
            ResolutionRefusal.RecordDecodeFailed,
            f.path + ", line " + s.firstUndecoded.get + ": not a canonical " +
              f.artifact.schemaVersion + " record"
          )
        case None => Ok
      }
  }
}
