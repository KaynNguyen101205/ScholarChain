package scholarchain.hadoop

import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.nio.file.{
  Files,
  LinkOption,
  NoSuchFileException,
  OpenOption,
  Path,
  SecureDirectoryStream,
  StandardOpenOption
}
import java.nio.file.attribute.{BasicFileAttributeView, BasicFileAttributes}

import scala.util.control.NonFatal

import scholarchain.domain.{
  DcListedFile,
  DecisionRunCompletion,
  IdHash,
  RunId,
  StrictUtf8,
  UnsignedUtf8,
  WireJson,
  WireValue
}

// Phase 5A, obligation 4, plan I2a (JOBS.md, "J10 MatchDecisionJob and J11 ResearcherResolutionJob").
// The decision-run gate of policy `researcher-resolution-v1` (accepted; RR below), section 2.1: it reads
// a decision run's completion (Dc), its outcome and every listed decision file with java.nio only,
// relative to one run-directory handle, by exactly RR's step (i), completion read (c), outcome read
// (o), steps (ii) to (v) and classification table. It never reads through Hadoop FileSystem, never
// looks a file up by path from the run root, and never calls Files.isRegularFile, Files.readAttributes
// or Files.isSameFile on a path, with one exception that reads no file below the run directory: the
// run-directory pre-read before step (i), which follows links (NioRelativeRead.openRunDirectory;
// record 328 finding 1; D3 of record phase-5a/358). It
// decides no identity: the lexical checks are the core codec's, the rules that read the lines are
// RR's (core functions, a later order), and binding is B-2's.

/** The job names of J10, the decision run. `PublicationGate.open` refuses each of them. */
object DecisionJobNames {
  val Decision: String = "MatchDecisionJob"
  val All: Vector[String] = Vector(Decision)
}

/** The row of RR section 2.1's classification table that sorted a read as *not strict*, or a listed
  * file as *absent*. `step` is RR's step name; `wire` is this module's token for the row.
  */
enum DecisionGateRow(val step: String, val wire: String) {

  /** (i): the run-directory pre-read, which follows links, reports a file that is not a directory
    * (never opened), or `Files.newDirectoryStream(runDir)` failed, or gave no
    * `SecureDirectoryStream`.
    */
  case RunDirectory extends DecisionGateRow("(i)", "RUN_DIRECTORY")

  /** (c) first read: any exception other than `NoSuchFileException`, or anything but a regular file
    * with a non-null `fileKey` (a link, directory, FIFO or other).
    */
  case CompletionFirstRead extends DecisionGateRow("(c)", "COMPLETION_FIRST_READ")
  case CompletionOpen extends DecisionGateRow("(c)", "COMPLETION_OPEN")
  case CompletionSecondRead extends DecisionGateRow("(c)", "COMPLETION_SECOND_READ")

  /** (c) channel read: a failed read, or a read that passed the byte bound. */
  case CompletionChannelRead extends DecisionGateRow("(c)", "COMPLETION_CHANNEL_READ")

  /** The `decision-run-completion-v1` codec does not read the channel bytes strictly. */
  case CompletionCodec extends DecisionGateRow("codec", "COMPLETION_CODEC")

  /** (o) first read: any exception, `NoSuchFileException` included (an outcome is never absent), or
    * anything but a regular file with a non-null `fileKey`.
    */
  case OutcomeFirstRead extends DecisionGateRow("(o)", "OUTCOME_FIRST_READ")
  case OutcomeOpen extends DecisionGateRow("(o)", "OUTCOME_OPEN")
  case OutcomeSecondRead extends DecisionGateRow("(o)", "OUTCOME_SECOND_READ")
  case OutcomeChannelRead extends DecisionGateRow("(o)", "OUTCOME_CHANNEL_READ")

  /** (o): the bytes fail J10's outcome rule. */
  case OutcomeRule extends DecisionGateRow("(o)", "OUTCOME_RULE")

  /** (ii) relative read of a segment: absent for `NoSuchFileException` or a link; not strict for
    * any other exception or any file that is neither a directory nor a link.
    */
  case SegmentRead extends DecisionGateRow("(ii)", "SEGMENT_READ")
  case SegmentOpen extends DecisionGateRow("(ii)", "SEGMENT_OPEN")

  /** (iii) first read of a file: absent for `NoSuchFileException` or a link; not strict for any
    * other exception or anything but a regular file with a non-null `fileKey`.
    */
  case FileFirstRead extends DecisionGateRow("(iii)", "FILE_FIRST_READ")
  case FileOpen extends DecisionGateRow("(iii)", "FILE_OPEN")
  case FileSecondRead extends DecisionGateRow("(iii)", "FILE_SECOND_READ")

  /** (v): a failed read, or a read that passed the byte bound. */
  case FileChannelRead extends DecisionGateRow("(v)", "FILE_CHANNEL_READ")

  /** Listed-path rule: a present file whose `fileKey` equals an earlier present file's. */
  case SharedFileKey extends DecisionGateRow("(iv)", "SHARED_FILE_KEY")
}

/** One listed file of a present Dc, as the gate pass found it. */
sealed trait DecisionListedRead {
  def listed: DcListedFile
}

object DecisionListedRead {

  /** Absent by one of RR's two *absent* rows: `row` is `SegmentRead` or `FileFirstRead`, and `at`
    * the relative path whose first read found no file of that name or a symbolic link.
    */
  final case class Absent(listed: DcListedFile, row: DecisionGateRow, at: String)
      extends DecisionListedRead

  /** Present by RR's last row. The SHA-256 and the lines come from the one channel read, whether or
    * not the bytes have the listed SHA-256, because X-1 reads them (RR section 2.1, item 2).
    */
  final class Present private[hadoop] (
      val listed: DcListedFile,
      val fileKey: AnyRef,
      bytes: Array[Byte]
  ) extends DecisionListedRead {
    val sha256: String = DecisionRunGate.sha256Of(bytes)
    def length: Long = bytes.length.toLong
    def hasListedSha256: Boolean = sha256 == listed.sha256

    /** A copy of the channel bytes. */
    def content: Array[Byte] = bytes.clone()

    /** RR section 3, "Decision lines": the byte sequences that end before each LF, the LF excluded;
      * bytes after the last LF, if any, form one further line. An empty file has no line.
      */
    def lines: Vector[Array[Byte]] = DecisionRunGate.splitLines(bytes)

    override def toString: String =
      s"Present(${listed.path}, $length bytes, $sha256)"
  }
}

/** The gate pass's result for one decision run directory (JOBS.md, "The decision-run gate"). */
sealed trait DecisionRunRead

object DecisionRunRead {

  /** The operational stop `FILE_NAME_ENCODING_UNSUPPORTED`: `sun.jnu.encoding` is not UTF-8, so the
    * gate read nothing and sorted nothing (RR section 2.1, "File-name encoding").
    */
  final case class EncodingUnsupported(encoding: String) extends DecisionRunRead {
    def stop: String = DecisionRunGate.EncodingStop
  }

  /** The Dc does not read strictly. `at` is the run-relative path of the read that decided it (`.`
    * for the run directory itself).
    */
  final case class NotStrict(row: DecisionGateRow, at: String, detail: String)
      extends DecisionRunRead

  /** The completion's first read found no file of that name. */
  case object Absent extends DecisionRunRead

  /** The completion is present and reads strictly, its outcome is accepted, and every listed file
    * is absent or present. `files` are in the `UnsignedUtf8` order of their listed paths, the order
    * in which they were read.
    */
  final class Present private[hadoop] (
      completionBytes: Array[Byte],
      val completion: DecisionRunCompletion,
      val outcomeEvidenceClass: String,
      val files: Vector[DecisionListedRead]
  ) extends DecisionRunRead {

    /** The decision run's own completion SHA-256: of the Dc bytes taken from the (c) channel. */
    val completionSha256: String = DecisionRunGate.sha256Of(completionBytes)

    def completionContent: Array[Byte] = completionBytes.clone()

    override def toString: String =
      s"Present($completionSha256, ${files.size} listed)"
  }
}

/** J10's outcome rule (JOBS.md, "J10's outcome rule"), applied by the outcome read (o) of
  * `openDecisionRun` and by nothing else, to the bytes of the (o) channel.
  */
object DecisionRunOutcomeRule {
  val SchemaVersion: String = "decision-run-outcome-v1"
  val FileName: String = "run-outcome.json"

  /** The exact member set of `decision-run-outcome-v1`, in its written order. */
  val Members: Vector[String] = Vector(
    "schemaVersion",
    "runId",
    "snapshot",
    "evidenceClass",
    "outcome",
    "exitCode",
    "detail",
    "failureReason",
    "innerReason",
    "boundKind",
    "killStates",
    "peakWorkDirBytes",
    "maxWorkDirBytes",
    "overshootBytes",
    "decisionPolicyVersion",
    "decisionPublished",
    "decisionRunCompletion",
    "decisionRunCompletionSha256",
    "manifestWritten",
    "upstream",
    "jobs",
    "startedAt",
    "endedAt"
  )

  /** The evidence classes a decision run writes (JOBS.md, "Dc as J10 writes it"). */
  val EvidenceClasses: Set[String] = Set("SYNTHETIC", "REAL_SAMPLE_DERIVED")

  /** The first `job` value, in `jobs` order, that an earlier element of `jobs` already carries (RR
    * §7.6, "A repeated job name makes an outcome invalid", human order phase-5a/453 §1, Q-3). Only
    * object elements with a string `job` member are compared, as equal strings; no other part of
    * `jobs` is read.
    */
  private[hadoop] def repeatedJob(fields: Map[String, WireValue]): Option[String] =
    fields.get("jobs") match {
      case Some(WireValue.WArray(elements)) =>
        val seen = scala.collection.mutable.HashSet.empty[String]
        elements.iterator
          .collect { case WireValue.WObject(members) =>
            members.collectFirst { case ("job", WireValue.WString(v)) => v }
          }
          .flatten
          .find(name => !seen.add(name))
      case _ => None
    }

  /** Right with the outcome's evidence class when the bytes meet the rule for `dc`, otherwise Left
    * with the first failure. Strict UTF-8 (malformed input refused, never replaced), strict JSON (a
    * repeated member refused by the parser), exactly the member set and no two `jobs` elements with
    * one `job` value (part of reading strictly: Q-3), then the values in the order JOBS.md states
    * them. No other member is read.
    */
  def apply(bytes: Array[Byte], dc: DecisionRunCompletion): Either[String, String] =
    StrictUtf8.decode(bytes) match {
      case Left(_)     => Left("the bytes are not well-formed UTF-8")
      case Right(text) =>
        WireJson.parse(text).toOption.flatMap(StrictJson.exactly(_, Members.toSet)) match {
          case None => Left("not a strict " + SchemaVersion + " record")
          case Some(f) if repeatedJob(f).isDefined =>
            Left(
              "not a strict " + SchemaVersion + " record: two jobs elements have the job value " +
                repeatedJob(f).get
            )
          case Some(f) =>
            def str(n: String) = f.get(n).collect { case WireValue.WString(v) => v }
            val problem =
              if (!str("schemaVersion").contains(SchemaVersion)) Some("its schema version differs")
              else if (!str("runId").contains(dc.runId.value)) Some("it names another run")
              else if (!str("snapshot").contains(dc.snapshot)) Some("it names another snapshot")
              else if (!str("outcome").contains(RunOutcome.Succeeded.wire))
                Some("its outcome is not SUCCEEDED")
              else if (!f.get("exitCode").contains(WireValue.WNumber("0")))
                Some("its exit code is not the number token 0")
              else if (!str("decisionRunCompletion").contains(DblpPipeline.CommittedState))
                Some("its decisionRunCompletion is not COMMITTED")
              else if (!f.get("decisionPublished").contains(WireValue.WBool(true)))
                Some("its decisionPublished is not true")
              else if (!str("evidenceClass").exists(EvidenceClasses))
                Some("its evidence class is not SYNTHETIC or REAL_SAMPLE_DERIVED")
              else None
            problem.fold[Either[String, String]](Right(str("evidenceClass").get))(p =>
              Left("the decision-run outcome is refused: " + p)
            )
        }
    }
}

/** The relative reads and opens of RR section 2.1, shared by the java.nio gates of this module. A
  * *relative read* of a name is `getFileAttributeView(name, BasicFileAttributeView,
  * NOFOLLOW_LINKS).readAttributes()` on the handle of the name's parent directory. Nothing here
  * reads by path, except the run-directory pre-read of `runDir` itself, follows a link below a
  * handle, or opens anything but a directory (after a read that reported one, or, for the run
  * directory, after a pre-read that reported a directory or nothing readable) or a regular file
  * (after a read that reported one with a non-null `fileKey`).
  */
private[hadoop] object NioRelativeRead {

  /** Channel reads are made in chunks of this size, so at most bound + 65,536 bytes are held. */
  val ChunkBytes: Int = 65536

  private val NoFollow = LinkOption.NOFOLLOW_LINKS

  /** What a first relative read of a name reported. */
  enum First {
    case Missing
    case Link
    case Directory
    case Regular(attributes: BasicFileAttributes)
    case Other(what: String)
    case Failed(error: Throwable)
  }

  /** Why a regular-file read did not give the channel bytes. */
  enum FileFailure {
    case FirstRead(first: First)
    case Open(error: Throwable)
    case SecondRead(what: String)
    case Channel(error: Throwable)
    case PassedBound(bound: Long)
  }

  def describe(e: Throwable): String = e.getClass.getSimpleName

  def first(handle: SecureDirectoryStream[Path], name: Path): First =
    try {
      val a = handle
        .getFileAttributeView(name, classOf[BasicFileAttributeView], NoFollow)
        .readAttributes()
      if (a.isSymbolicLink) First.Link
      else if (a.isDirectory) First.Directory
      else if (a.isRegularFile && a.fileKey != null) First.Regular(a)
      else if (a.isRegularFile) First.Other("a regular file with a null fileKey")
      else First.Other("neither a directory, a regular file nor a link")
    } catch {
      case _: NoSuchFileException => First.Missing
      case NonFatal(e)            => First.Failed(e)
    }

  /** The run-directory pre-read (record 328 finding 1; the link-following form decided by the
    * human, D3 of record phase-5a/358: H2, BD-RDL and H4 of record 342): one attribute read of
    * `runDir` itself with no `LinkOption`, before step (i), so that a symbolic link at `runDir`, or
    * a chain of links, is followed to its target exactly as step (i) follows it (RR PE-2).
    * Some(what) only when it reports a file that is not a directory (a regular file, a FIFO, a
    * device or other, reached directly or through links); step (i) never opens such a file, which
    * it could only fail to open as a directory or, for a FIFO with no writer, block on. None for a
    * directory (reached directly or through links), no file of that name (a dangling link included)
    * or a failed read (a link loop, a denied search): step (i) then decides, exactly as without the
    * pre-read. It reads the type only and opens nothing. What remains is the swap race between this
    * read and step (i)'s open (JOBS.md, "Run-directory residual").
    */
  def runDirectoryPreRead(runDir: Path): Option[String] =
    try {
      val a = Files.readAttributes(runDir, classOf[BasicFileAttributes])
      if (a.isDirectory) None
      else if (a.isRegularFile) Some("a regular file")
      else Some("neither a directory nor a regular file")
    } catch { case NonFatal(_) => None }

  /** Step (i): `Files.newDirectoryStream(runDir)`, which follows a link at or above the run
    * directory; Left with the reason when it fails or gives no `SecureDirectoryStream`. The
    * run-directory pre-read comes first, and a non-directory that it reports is Left by row (i)
    * without any open. Every step (i) of this module goes through here: `openDecisionRun` (and so
    * the copy pass and U3), the in-run checks, `openResolution` and `openResolutionInRun`.
    */
  def openRunDirectory(runDir: Path): Either[String, SecureDirectoryStream[Path]] =
    runDirectoryPreRead(runDir) match {
      case Some(what) =>
        Left("the run directory is not a directory (the pre-read reports " + what + "); not opened")
      case None =>
        try
          Files.newDirectoryStream(runDir) match {
            case s: SecureDirectoryStream[Path @unchecked] => Right(s)
            case other                                     =>
              closeQuietly(other)
              Left("the run directory gives no SecureDirectoryStream")
          }
        catch {
          case NonFatal(e) => Left("the run directory does not open: " + describe(e))
        }
    }

  /** Step (ii) open, only after a relative read reported a directory. */
  def openSegment(
      handle: SecureDirectoryStream[Path],
      name: Path
  ): Either[Throwable, SecureDirectoryStream[Path]] =
    try Right(handle.newDirectoryStream(name, NoFollow))
    catch { case NonFatal(e) => Left(e) }

  private def openOptions: java.util.Set[OpenOption] = {
    val s = new java.util.HashSet[OpenOption]()
    s.add(StandardOpenOption.READ)
    s.add(NoFollow)
    s
  }

  /** The first read, the open with `READ` and `NOFOLLOW_LINKS`, the second read with the same call,
    * then the channel read to its end within `bound`, in RR's order. Right with the file identity
    * and the channel bytes.
    */
  def readRegular(
      handle: SecureDirectoryStream[Path],
      name: Path,
      bound: Long
  ): Either[FileFailure, (AnyRef, Array[Byte])] =
    withRegular(handle, name)((key, channel) =>
      readChannel(channel, bound).map(bytes => (key, bytes))
    )

  /** The first read, the open with `READ` and `NOFOLLOW_LINKS` and the second read with the same
    * call, in RR's order, then `body` on the open channel with the file identity; the channel is
    * closed afterwards. A second read that throws (`NoSuchFileException` included), reports another
    * type or reports another `fileKey` is `SecondRead`.
    */
  def withRegular[A](
      handle: SecureDirectoryStream[Path],
      name: Path
  )(body: (AnyRef, SeekableByteChannel) => Either[FileFailure, A]): Either[FileFailure, A] =
    first(handle, name) match {
      case First.Regular(a) =>
        val opened =
          try Right(handle.newByteChannel(name, openOptions))
          catch { case NonFatal(e) => Left(e) }
        opened match {
          case Left(e)        => Left(FileFailure.Open(e))
          case Right(channel) =>
            try
              first(handle, name) match {
                case First.Regular(b) if b.fileKey == a.fileKey => body(a.fileKey, channel)
                case First.Regular(_) => Left(FileFailure.SecondRead("another fileKey"))
                case First.Failed(e)  => Left(FileFailure.SecondRead(describe(e)))
                case First.Missing    => Left(FileFailure.SecondRead("NoSuchFileException"))
                case other => Left(FileFailure.SecondRead("not a regular file: " + other))
              }
            finally closeQuietly(channel)
        }
      case other => Left(FileFailure.FirstRead(other))
    }

  /** Reads the channel to its end in 64 KiB chunks; a read that passes `bound` stops at once. A
    * channel of exactly `bound` bytes is accepted.
    */
  def readChannel(channel: SeekableByteChannel, bound: Long): Either[FileFailure, Array[Byte]] =
    try {
      val chunk = ByteBuffer.allocate(ChunkBytes)
      var held = new Array[Byte](ChunkBytes)
      var total = 0L
      var done = false
      var passed = false
      while (!done && !passed) {
        chunk.clear()
        val n = channel.read(chunk)
        if (n < 0) done = true
        else if (n > 0) {
          total += n
          if (total > bound) passed = true
          else {
            if (total > held.length) {
              val grown = math.min(math.max(held.length.toLong * 2, total), Int.MaxValue - 8L)
              held = java.util.Arrays.copyOf(held, grown.toInt)
            }
            chunk.flip()
            chunk.get(held, (total - n).toInt, n)
          }
        }
      }
      if (passed) Left(FileFailure.PassedBound(bound))
      else Right(java.util.Arrays.copyOf(held, total.toInt))
    } catch { case NonFatal(e) => Left(FileFailure.Channel(e)) }

  def closeQuietly(c: AutoCloseable): Unit =
    try c.close()
    catch { case NonFatal(_) => () }
}

/** A visitor of one decision-run read (J11's copy pass and U3; JOBS.md, "The copy pass and the
  * staged copy" and "U2 and U3"). Each method returns false to stop the read at once: `completion`
  * sees the completion's channel bytes after the codec accepted them and before the outcome is
  * read; `files` is asked after the outcome is accepted and before any listed file is read; `file`
  * sees each listed file's result, in the `UnsignedUtf8` order of the listed paths, before the next
  * file is read (a shared `fileKey` is given as the not-strict result at the later file).
  */
private[hadoop] trait DecisionVisitor {
  def completion(bytes: Array[Byte]): Boolean = true
  def files(): Boolean = true
  def file(
      listed: DcListedFile,
      result: Either[DecisionRunRead.NotStrict, DecisionListedRead]
  ): Boolean = true
}

private[hadoop] object DecisionVisitor {

  /** Never stops: the gate pass. */
  object Every extends DecisionVisitor
}

/** `DecisionRunGate.openDecisionRun`, the java.nio reader of a decision run (RR section 2.1;
  * JOBS.md, "The decision-run gate"). J11 and the pair review-queue run are its callers; J10's own
  * in-run check is `openDecisionRunInRun` (work order 5A-HE-J10, `DecisionInRunCheck`).
  */
object DecisionRunGate {
  import NioRelativeRead.{First, FileFailure}

  /** J10's in-run check (JOBS.md, "J10's in-run check `openDecisionRunInRun`"): private, used only
    * by `DecisionPipeline` after the commit and before the outcome exists. Right when every step
    * passes; otherwise the first failing step's J11 code.
    */
  private[hadoop] def openDecisionRunInRun(
      runDir: Path,
      runId: RunId,
      snapshot: String,
      stagedSha256: String,
      candidates: Long,
      byteBound: Long,
      fileNameEncoding: String
  ): Either[ResolutionRefused, Unit] =
    DecisionInRunCheck.check(
      runDir,
      runId,
      snapshot,
      stagedSha256,
      candidates,
      byteBound,
      fileNameEncoding
    )

  /** GB: the per-channel byte bound, recorded by J11 as RRC `decisionGateByteBound`. */
  val ByteBound: Long = 67108864L

  /** The one file-name encoding under which the gate reads (RR section 2.1). */
  val RequiredEncoding: String = "UTF-8"

  /** The operational stop for any other encoding. */
  val EncodingStop: String = "FILE_NAME_ENCODING_UNSUPPORTED"

  val CompletionName: String = DecisionRunCompletion.FileName
  val OutcomeName: String = DecisionRunOutcomeRule.FileName

  private[hadoop] def sha256Of(bytes: Array[Byte]): String =
    "sha256:" + IdHash.hex(IdHash.sha256(bytes))

  private[hadoop] def splitLines(bytes: Array[Byte]): Vector[Array[Byte]] = {
    val out = Vector.newBuilder[Array[Byte]]
    var start = 0
    var i = 0
    while (i < bytes.length) {
      if (bytes(i) == 0x0a) {
        out += java.util.Arrays.copyOfRange(bytes, start, i)
        start = i + 1
      }
      i += 1
    }
    if (start < bytes.length) out += java.util.Arrays.copyOfRange(bytes, start, bytes.length)
    out.result()
  }

  /** The gate pass on one decision run directory, under GB and the JVM's `sun.jnu.encoding`. */
  def openDecisionRun(runDir: Path): DecisionRunRead =
    openDecisionRunWith(runDir, ByteBound, System.getProperty("sun.jnu.encoding"))

  /** The same, with the byte bound and the file-name encoding given; with GB and the JVM's
    * `sun.jnu.encoding` its behaviour equals `openDecisionRun`. J11's public run reaches it through
    * its gate pass (`ResolutionGateCalls.Production`, GB and `sun.jnu.encoding`); a lowered bound
    * or another encoding value is given only by unit tests, through `ResolutionPipeline.runWith` or
    * directly, and no runner reaches either.
    */
  private[hadoop] def openDecisionRunWith(
      runDir: Path,
      byteBound: Long,
      fileNameEncoding: String
  ): DecisionRunRead =
    openDecisionRunVisiting(runDir, byteBound, fileNameEncoding, DecisionVisitor.Every)
      .getOrElse(throw new IllegalStateException("the visitor that never stops stopped"))

  /** The same mechanism, with a visitor that sees the completion's channel bytes before the outcome
    * is read, is asked before the first listed file is read, and sees each listed file's result
    * before the next file is read (J11's copy pass and U3; JOBS.md, "The copy pass and the staged
    * copy"). None when the visitor stopped the read; otherwise the result `openDecisionRunWith`
    * gives. With `DecisionVisitor.Every` it is `openDecisionRunWith`: one implementation.
    */
  private[hadoop] def openDecisionRunVisiting(
      runDir: Path,
      byteBound: Long,
      fileNameEncoding: String,
      visitor: DecisionVisitor
  ): Option[DecisionRunRead] =
    if (fileNameEncoding != RequiredEncoding)
      Some(DecisionRunRead.EncodingUnsupported(String.valueOf(fileNameEncoding)))
    else
      NioRelativeRead.openRunDirectory(runDir) match {
        case Left(reason) =>
          Some(DecisionRunRead.NotStrict(DecisionGateRow.RunDirectory, ".", reason))
        case Right(handle) =>
          try readCompletion(runDir, handle, byteBound, visitor)
          finally NioRelativeRead.closeQuietly(handle)
      }

  /** True exactly when the decision run is bound by RR B-2 item 1 for the entry's RunId and
    * snapshot: the result is present, every listed file is present with its listed SHA-256, and
    * Dc's `runId` and `snapshot` are the entry's.
    */
  def binds(read: DecisionRunRead, runId: RunId, snapshot: String): Boolean =
    read match {
      case p: DecisionRunRead.Present =>
        p.completion.runId == runId && p.completion.snapshot == snapshot &&
        p.files.forall {
          case f: DecisionListedRead.Present => f.hasListedSha256
          case _: DecisionListedRead.Absent  => false
        }
      case _ => false
    }

  private def failure(
      at: String,
      f: FileFailure,
      firstRow: DecisionGateRow,
      openRow: DecisionGateRow,
      secondRow: DecisionGateRow,
      channelRow: DecisionGateRow
  ): DecisionRunRead.NotStrict =
    f match {
      case FileFailure.FirstRead(first) => DecisionRunRead.NotStrict(firstRow, at, firstText(first))
      case FileFailure.Open(e)          =>
        DecisionRunRead.NotStrict(openRow, at, "the open failed: " + NioRelativeRead.describe(e))
      case FileFailure.SecondRead(what) =>
        DecisionRunRead.NotStrict(secondRow, at, "the second read failed: " + what)
      case FileFailure.Channel(e) =>
        DecisionRunRead.NotStrict(
          channelRow,
          at,
          "the channel read failed: " + NioRelativeRead.describe(e)
        )
      case FileFailure.PassedBound(bound) =>
        DecisionRunRead.NotStrict(channelRow, at, "the channel read passed the byte bound " + bound)
    }

  private def firstText(first: First): String =
    first match {
      case First.Missing    => "the first read found no file of that name"
      case First.Link       => "the first read reports a symbolic link"
      case First.Directory  => "the first read reports a directory"
      case First.Regular(_) => "the first read reports a regular file"
      case First.Other(w)   => "the first read reports " + w
      case First.Failed(e)  => "the first read failed: " + NioRelativeRead.describe(e)
    }

  private def readCompletion(
      runDir: Path,
      handle: SecureDirectoryStream[Path],
      bound: Long,
      visitor: DecisionVisitor
  ): Option[DecisionRunRead] = {
    val name = runDir.getFileSystem.getPath(CompletionName)
    NioRelativeRead.readRegular(handle, name, bound) match {
      case Left(FileFailure.FirstRead(First.Missing)) => Some(DecisionRunRead.Absent)
      case Left(f)                                    =>
        Some(
          failure(
            CompletionName,
            f,
            DecisionGateRow.CompletionFirstRead,
            DecisionGateRow.CompletionOpen,
            DecisionGateRow.CompletionSecondRead,
            DecisionGateRow.CompletionChannelRead
          )
        )
      case Right((_, bytes)) =>
        DecisionRunCompletion.readBytes(bytes) match {
          case Left(errors) =>
            Some(
              DecisionRunRead.NotStrict(
                DecisionGateRow.CompletionCodec,
                CompletionName,
                errors.headOption.fold("refused")(e => e.path + ": " + e.message)
              )
            )
          case Right(dc) =>
            if (!visitor.completion(bytes.clone())) None
            else readOutcome(runDir, handle, bound, bytes, dc, visitor)
        }
    }
  }

  private def readOutcome(
      runDir: Path,
      handle: SecureDirectoryStream[Path],
      bound: Long,
      dcBytes: Array[Byte],
      dc: DecisionRunCompletion,
      visitor: DecisionVisitor
  ): Option[DecisionRunRead] = {
    val name = runDir.getFileSystem.getPath(OutcomeName)
    NioRelativeRead.readRegular(handle, name, bound) match {
      case Left(f) =>
        Some(
          failure(
            OutcomeName,
            f,
            DecisionGateRow.OutcomeFirstRead,
            DecisionGateRow.OutcomeOpen,
            DecisionGateRow.OutcomeSecondRead,
            DecisionGateRow.OutcomeChannelRead
          )
        )
      case Right((_, bytes)) =>
        DecisionRunOutcomeRule(bytes, dc) match {
          case Left(reason) =>
            Some(DecisionRunRead.NotStrict(DecisionGateRow.OutcomeRule, OutcomeName, reason))
          case Right(evidence) =>
            if (!visitor.files()) None
            else readListed(runDir, handle, bound, dcBytes, dc, evidence, visitor)
        }
    }
  }

  // The listed files, one at a time in the UnsignedUtf8 order of their listed paths, so the result
  // does not depend on Dc's member order. The first file that a row sorts as not strict decides; a
  // present file whose fileKey equals an earlier present file's is not strict at the later file.
  private def readListed(
      runDir: Path,
      handle: SecureDirectoryStream[Path],
      bound: Long,
      dcBytes: Array[Byte],
      dc: DecisionRunCompletion,
      evidence: String,
      visitor: DecisionVisitor
  ): Option[DecisionRunRead] = {
    val ordered = dc.files.sortBy(_.path)(UnsignedUtf8.ordering)
    val reads = Vector.newBuilder[DecisionListedRead]
    val keys = scala.collection.mutable.LinkedHashMap.empty[AnyRef, String]
    var notStrict: Option[DecisionRunRead.NotStrict] = None
    var stopped = false
    val it = ordered.iterator
    while (notStrict.isEmpty && !stopped && it.hasNext) {
      val listed = it.next()
      val result: Either[DecisionRunRead.NotStrict, DecisionListedRead] =
        readOne(runDir, handle, bound, listed) match {
          case Left(ns)                             => Left(ns)
          case Right(a: DecisionListedRead.Absent)  => Right(a)
          case Right(p: DecisionListedRead.Present) =>
            keys.get(p.fileKey) match {
              case Some(earlier) =>
                Left(
                  DecisionRunRead.NotStrict(
                    DecisionGateRow.SharedFileKey,
                    listed.path,
                    "the file has the fileKey of the earlier listed file " + earlier
                  )
                )
              case None =>
                keys.update(p.fileKey, listed.path)
                Right(p)
            }
        }
      if (!visitor.file(listed, result)) stopped = true
      result match {
        case Left(ns) => notStrict = Some(ns)
        case Right(r) => reads += r
      }
    }
    if (stopped) None
    else
      Some(notStrict.getOrElse(new DecisionRunRead.Present(dcBytes, dc, evidence, reads.result())))
  }

  private def readOne(
      runDir: Path,
      root: SecureDirectoryStream[Path],
      bound: Long,
      listed: DcListedFile
  ): Either[DecisionRunRead.NotStrict, DecisionListedRead] = {
    val fsys = runDir.getFileSystem
    val segments = listed.path.split("/", -1).toVector
    val opened = Vector.newBuilder[SecureDirectoryStream[Path]]
    try {
      var handle = root
      var result: Option[Either[DecisionRunRead.NotStrict, DecisionListedRead]] = None
      val dirs = segments.init.iterator
      var depth = 0
      while (result.isEmpty && dirs.hasNext) {
        val segment = dirs.next()
        depth += 1
        val at = segments.take(depth).mkString("/")
        val name =
          try Right(fsys.getPath(segment))
          catch { case NonFatal(e) => Left(e) }
        name match {
          case Left(e) =>
            result = Some(
              Left(
                DecisionRunRead.NotStrict(
                  DecisionGateRow.SegmentRead,
                  at,
                  "the name cannot be read: " + NioRelativeRead.describe(e)
                )
              )
            )
          case Right(n) =>
            NioRelativeRead.first(handle, n) match {
              case First.Missing | First.Link =>
                result = Some(
                  Right(DecisionListedRead.Absent(listed, DecisionGateRow.SegmentRead, at))
                )
              case First.Directory =>
                NioRelativeRead.openSegment(handle, n) match {
                  case Left(e) =>
                    result = Some(
                      Left(
                        DecisionRunRead.NotStrict(
                          DecisionGateRow.SegmentOpen,
                          at,
                          "the segment open failed: " + NioRelativeRead.describe(e)
                        )
                      )
                    )
                  case Right(next) =>
                    opened += next
                    handle = next
                }
              case other =>
                result = Some(
                  Left(DecisionRunRead.NotStrict(DecisionGateRow.SegmentRead, at, firstText(other)))
                )
            }
        }
      }
      result.getOrElse {
        val name =
          try Right(fsys.getPath(segments.last))
          catch { case NonFatal(e) => Left(e) }
        name match {
          case Left(e) =>
            Left(
              DecisionRunRead.NotStrict(
                DecisionGateRow.FileFirstRead,
                listed.path,
                "the name cannot be read: " + NioRelativeRead.describe(e)
              )
            )
          case Right(n) =>
            NioRelativeRead.readRegular(handle, n, bound) match {
              case Left(FileFailure.FirstRead(First.Missing | First.Link)) =>
                Right(DecisionListedRead.Absent(listed, DecisionGateRow.FileFirstRead, listed.path))
              case Left(f) =>
                Left(
                  failure(
                    listed.path,
                    f,
                    DecisionGateRow.FileFirstRead,
                    DecisionGateRow.FileOpen,
                    DecisionGateRow.FileSecondRead,
                    DecisionGateRow.FileChannelRead
                  )
                )
              case Right((key, bytes)) =>
                Right(new DecisionListedRead.Present(listed, key, bytes))
            }
        }
      }
    } finally opened.result().reverse.foreach(NioRelativeRead.closeQuietly)
  }
}
