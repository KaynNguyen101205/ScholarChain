package scholarchain.hadoop

import java.io.IOException
import java.nio.file.{Path, SecureDirectoryStream}

import scala.collection.mutable.ArrayBuffer
import scala.util.control.NonFatal

import scholarchain.domain.{
  DcListedFile,
  DecisionRunCompletion,
  MatchDecisionV2,
  ResolutionWire,
  RunId,
  StrictUtf8,
  UnsignedUtf8
}

// Phase 5A, work order 5A-HE-J10 (JOBS.md, "J10's in-run check `openDecisionRunInRun`"). J10's own
// writer check, applied by the driver after the commit and before the outcome exists, to the run's
// own directory with the java.nio relative reads of RR section 2.1 (`NioRelativeRead`): (1) Dc with
// the staged bytes' SHA-256; (2) `jobs` and the job completion; (3) every listed file once; (4)
// `records`, the strict decoding of every line and the line count against Cc `candidates`; (5) the
// publication-rule step (p) on `MatchDecisionJob/output/`. Each step runs only if the earlier ones
// passed, and the first failure is the only reason. The codes are J11's (`ResolutionRefusal`). It
// reads no outcome, applies no outcome rule, never calls `openJob` or a by-path read of
// `PublicationGate`, and reads each decision file once. It decides no identity.

private[hadoop] object DecisionInRunCheck {
  import NioRelativeRead.{First, FileFailure}

  private type R[A] = Either[ResolutionRefused, A]

  private def refuse[A](code: ResolutionRefusal, detail: String): R[A] =
    Left(ResolutionRefused(code, detail))

  private val Ok: R[Unit] = Right(())

  val Job: String = DecisionJobNames.Decision
  val OutputDirName: String = PublicationLayout.OutputDirName
  val JobCompletionFile: String = PublicationLayout.JobCompletionFile
  val SuccessMarker: String = PublicationLayout.SuccessMarker
  val OutputPrefix: String = Job + "/" + OutputDirName + "/"

  /** `reads` is the step (5) walk's directory reads (work order 5A-HE-J10-3): the driver, through
    * `DecisionRunGate.openDecisionRunInRun`, uses `ResolutionWalkReads.Production` only; unit tests
    * pass reads that throw, as J11's gate tests do.
    */
  def check(
      runDir: Path,
      runId: RunId,
      snapshot: String,
      stagedSha256: String,
      candidates: Long,
      byteBound: Long,
      fileNameEncoding: String,
      reads: ResolutionWalkReads = ResolutionWalkReads.Production
  ): R[Unit] = {
    require(runDir != null && runId != null && snapshot != null && stagedSha256 != null)
    require(reads != null)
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
              runDir,
              root,
              runId,
              snapshot,
              stagedSha256,
              candidates,
              byteBound,
              reads
            ).all
          catch {
            case e: IOException =>
              refuse(ResolutionRefusal.ReadFailed, "a read failed: " + e.getClass.getSimpleName)
          } finally NioRelativeRead.closeQuietly(root)
      }
  }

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

  private def less(a: String, b: String): Boolean = UnsignedUtf8.compare(a, b) < 0

  /** Why a walk of directory segments stopped: the segment's run-relative path and its kind. */
  private enum SegmentStop {
    case Missing(at: String)
    case Link(at: String)
    case NotDirectory(at: String, what: String)
    case Failed(at: String, error: Throwable)
    case OpenFailed(at: String, error: Throwable)
  }

  /** Jobs-step codes for the `MatchDecisionJob` or `output` segment. */
  private def jobSegment(stop: SegmentStop): ResolutionRefused =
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

  /** Step (3) codes for a directory segment of a listed path. */
  private def listedSegment(stop: SegmentStop): ResolutionRefused =
    stop match {
      case SegmentStop.Missing(at) =>
        ResolutionRefused(ResolutionRefusal.MissingFile, at + ": no file of that name")
      case SegmentStop.Link(at) =>
        ResolutionRefused(ResolutionRefusal.MissingFile, at + ": a symbolic link")
      case SegmentStop.NotDirectory(at, what) =>
        ResolutionRefused(ResolutionRefusal.FileNotRegular, at + ": " + what)
      case SegmentStop.Failed(at, e) =>
        ResolutionRefused(
          ResolutionRefusal.FileNotRegular,
          at + ": the read failed: " + NioRelativeRead.describe(e)
        )
      case SegmentStop.OpenFailed(at, e) =>
        ResolutionRefused(
          ResolutionRefusal.FileNotRegular,
          at + ": the open failed: " + NioRelativeRead.describe(e)
        )
    }

  private final class Checks(
      runDir: Path,
      root: SecureDirectoryStream[Path],
      runId: RunId,
      snapshot: String,
      staged: String,
      candidates: Long,
      bound: Long,
      reads: ResolutionWalkReads
  ) {
    private val fsys = runDir.getFileSystem

    private def name(segment: String): Either[Throwable, Path] =
      try Right(fsys.getPath(segment))
      catch { case NonFatal(e) => Left(e) }

    def all: R[Unit] =
      for {
        dc <- completion
        _ <- jobsStep(dc)
        read <- listedStep(dc)
        _ <- linesStep(dc, read)
        _ <- publicationRule(dc)
      } yield ()

    // ---- (1) ---------------------------------------------------------------------------------

    private def completion: R[DecisionRunCompletion] = {
      val file = DecisionRunCompletion.FileName
      name(file) match {
        case Left(e) => refuse(ResolutionRefusal.ReadFailed, file + ": " + e.getClass.getSimpleName)
        case Right(n) =>
          NioRelativeRead.readRegular(root, n, bound) match {
            case Left(f) =>
              refuse(ResolutionGate.completionReadCode(f), file + ": " + failureText(f))
            case Right((_, bytes)) =>
              val sha = DecisionRunGate.sha256Of(bytes)
              if (sha != staged)
                refuse(
                  ResolutionRefusal.StagedCompletionMismatch,
                  file + " has " + sha + ", not the staged bytes' " + staged
                )
              else
                DecisionRunCompletion.readBytes(bytes) match {
                  case Left(errors) =>
                    refuse(
                      ResolutionRefusal.MalformedRunCompletion,
                      errors.take(5).map(e => e.path + ": " + e.message).mkString("; ")
                    )
                  case Right(dc) =>
                    if (dc.runId != runId)
                      refuse(ResolutionRefusal.WrongRunId, "the completion names " + dc.runId.value)
                    else if (dc.snapshot != snapshot)
                      refuse(
                        ResolutionRefusal.WrongSnapshot,
                        "the completion names snapshot " + dc.snapshot
                      )
                    else Right(dc)
                }
          }
      }
    }

    // ---- walks ---------------------------------------------------------------------------------

    private def walk(
        from: SecureDirectoryStream[Path],
        segments: Vector[String],
        opened: ArrayBuffer[SecureDirectoryStream[Path]]
    ): Either[SegmentStop, SecureDirectoryStream[Path]] = {
      var handle = from
      var stop: Option[SegmentStop] = None
      var at = ""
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

    private def withWalk[A](segments: Vector[String])(
        body: Either[SegmentStop, SecureDirectoryStream[Path]] => A
    ): A = {
      val opened = ArrayBuffer.empty[SecureDirectoryStream[Path]]
      try body(walk(root, segments, opened))
      finally opened.reverseIterator.foreach(NioRelativeRead.closeQuietly)
    }

    // ---- (2) Jobs ------------------------------------------------------------------------------

    private def jobsStep(dc: DecisionRunCompletion): R[Unit] =
      if (dc.jobs.map(_.job) != DecisionJobNames.All)
        refuse(
          ResolutionRefusal.CompletionMismatch,
          "jobs is [" + dc.jobs.map(_.job).mkString(", ") + "], not [" +
            DecisionJobNames.All.mkString(", ") + "]"
        )
      else
        withWalk(Vector(Job, OutputDirName)) {
          case Left(stop)    => Left(jobSegment(stop))
          case Right(output) =>
            val at = OutputPrefix + JobCompletionFile
            name(JobCompletionFile) match {
              case Left(e) =>
                refuse(ResolutionRefusal.ReadFailed, at + ": " + e.getClass.getSimpleName)
              case Right(n) =>
                NioRelativeRead.readRegular(output, n, bound) match {
                  case Left(f) =>
                    refuse(ResolutionGate.jobCompletionReadCode(f), at + ": " + failureText(f))
                  case Right((_, bytes)) =>
                    val sha = DecisionRunGate.sha256Of(bytes)
                    StrictUtf8.decode(bytes).toOption.flatMap(JobCompletionCodec.parse) match {
                      case None =>
                        refuse(
                          ResolutionRefusal.CompletionMismatch,
                          at + " is not strict UTF-8 or not a strict job-completion-v1 record"
                        )
                      case Some(jc) =>
                        val listed = dc.jobs.head.completionSha256
                        if (sha != listed)
                          refuse(
                            ResolutionRefusal.CompletionMismatch,
                            at + " has " + sha + ", the completion lists " + listed
                          )
                        else if (
                          jc.job != Job || jc.runId != runId.value || jc.snapshot != snapshot
                        )
                          refuse(
                            ResolutionRefusal.CompletionMismatch,
                            at + " names " + jc.job + ", " + jc.runId + ", " + jc.snapshot
                          )
                        else {
                          def sorted(v: Vector[(String, Long, String)]) =
                            v.sortWith((x, y) => less(x._1, y._1))
                          val fromJob =
                            sorted(jc.files.map(f => (OutputPrefix + f.path, f.bytes, f.sha256)))
                          val fromDc = sorted(dc.files.map(f => (f.path, f.bytes, f.sha256)))
                          if (fromJob == fromDc) Ok
                          else
                            refuse(
                              ResolutionRefusal.CompletionMismatch,
                              "the job completion lists " + fromJob.size + " file(s) that are " +
                                "not exactly the " + fromDc.size + " file(s) of the completion, " +
                                "with their bytes and SHA-256"
                            )
                        }
                    }
                }
            }
        }

    // ---- (3) listed files ----------------------------------------------------------------------

    private def listedStep(dc: DecisionRunCompletion): R[Vector[(DcListedFile, Array[Byte])]] = {
      val ordered = dc.files.sortWith((a, b) => less(a.path, b.path))
      val keys = scala.collection.mutable.HashMap.empty[AnyRef, String]
      val out = Vector.newBuilder[(DcListedFile, Array[Byte])]
      val failed = ordered.iterator
        .map(f => readOne(f, keys).map(bytes => out += ((f, bytes))))
        .collectFirst { case Left(r) => r }
      failed.toLeft(out.result())
    }

    private def readOne(
        listed: DcListedFile,
        keys: scala.collection.mutable.HashMap[AnyRef, String]
    ): R[Array[Byte]] = {
      val segments = listed.path.split("/", -1).toVector
      withWalk(segments.init) {
        case Left(stop) => Left(listedSegment(stop))
        case Right(dir) =>
          name(segments.last) match {
            case Left(e) =>
              refuse(
                ResolutionRefusal.FileNotRegular,
                listed.path + ": " + e.getClass.getSimpleName
              )
            case Right(n) =>
              NioRelativeRead.readRegular(dir, n, bound) match {
                case Left(f @ FileFailure.PassedBound(_)) =>
                  refuse(ResolutionRefusal.WrongSize, listed.path + ": " + failureText(f))
                case Left(f @ FileFailure.FirstRead(First.Missing | First.Link)) =>
                  refuse(ResolutionRefusal.MissingFile, listed.path + ": " + failureText(f))
                case Left(f) =>
                  refuse(ResolutionRefusal.FileNotRegular, listed.path + ": " + failureText(f))
                case Right((key, bytes)) =>
                  keys.get(key) match {
                    case Some(earlier) =>
                      refuse(
                        ResolutionRefusal.FileNotRegular,
                        listed.path + ": the file has the fileKey of the earlier listed file " +
                          earlier
                      )
                    case None =>
                      keys.update(key, listed.path)
                      val sha = DecisionRunGate.sha256Of(bytes)
                      if (bytes.length.toLong != listed.bytes)
                        refuse(
                          ResolutionRefusal.WrongSize,
                          listed.path + ": read " + bytes.length + " bytes, listed " + listed.bytes
                        )
                      else if (sha != listed.sha256)
                        refuse(
                          ResolutionRefusal.WrongHash,
                          listed.path + ": " + sha + ", listed " + listed.sha256
                        )
                      else Right(bytes)
                  }
              }
          }
      }
    }

    // ---- (4) records, decoding and the line count ----------------------------------------------

    private def linesStep(
        dc: DecisionRunCompletion,
        read: Vector[(DcListedFile, Array[Byte])]
    ): R[Unit] = {
      val unterminated = read.filter { case (_, b) => b.nonEmpty && b.last != 0x0a }.map(_._1.path)
      val lfs = read.map { case (_, b) => b.count(_ == 0x0a).toLong }.sum
      if (unterminated.nonEmpty)
        refuse(
          ResolutionRefusal.CompletionMismatch,
          "bytes after the last LF in " + unterminated.mkString(", ")
        )
      else if (lfs != dc.records)
        refuse(ResolutionRefusal.CompletionMismatch, s"$lfs LF(s), records ${dc.records}")
      else {
        val undecoded = read.iterator.flatMap { case (f, bytes) =>
          DecisionRunGate.splitLines(bytes).iterator.zipWithIndex.collect {
            case (line, i) if !(try ResolutionWire.decodeLine(MatchDecisionV2, line).isRight
                catch { case NonFatal(_) => false }) =>
              f.path + " line " + (i + 1)
          }
        }
        if (undecoded.hasNext)
          refuse(
            ResolutionRefusal.RecordDecodeFailed,
            undecoded.next() + " is not a canonical match-decision-v2 record"
          )
        else if (lfs != candidates)
          refuse(
            ResolutionRefusal.CompletionMismatch,
            "the run holds " + lfs + " decision line(s), the candidate run publishes " + candidates
          )
        else Ok
      }
    }

    // ---- (5) the publication rule on MatchDecisionJob/output/ ----------------------------------

    private def publicationRule(dc: DecisionRunCompletion): R[Unit] = {
      val listed = dc.files.map(_.path.stripPrefix(OutputPrefix)).toSet
      val outputPath = Job + "/" + OutputDirName
      withWalk(Vector(Job, OutputDirName)) {
        case Left(stop)    => Left(jobSegment(stop))
        case Right(output) =>
          for {
            _ <- successMarker(output, outputPath)
            _ <- outputWalk(output, outputPath, listed)
          } yield ()
      }
    }

    private def successMarker(output: SecureDirectoryStream[Path], outputPath: String): R[Unit] = {
      val at = outputPath + "/" + SuccessMarker
      name(SuccessMarker) match {
        case Left(e)  => refuse(ResolutionRefusal.ReadFailed, at + ": " + e.getClass.getSimpleName)
        case Right(n) =>
          NioRelativeRead.withRegular(output, n)((_, _) => Right(())) match {
            case Left(f)  => refuse(ResolutionGate.successReadCode(f), at + ": " + failureText(f))
            case Right(_) => Ok
          }
      }
    }

    /** The walk of the whole output subtree: `_SUCCESS`, `job-completion.json`, the listed files
      * and `.<name>.crc` sidecars only. A failed read anywhere is OUTPUT_WALK_FAILED at the least
      * failed path; otherwise the violation at the least violation path decides.
      */
    private def outputWalk(
        output: SecureDirectoryStream[Path],
        outputPath: String,
        listed: Set[String]
    ): R[Unit] = {
      var failedAt: Option[(String, String)] = None
      var violation: Option[(String, ResolutionRefusal, String)] = None
      def failedRead(path: String, why: String): Unit =
        if (failedAt.forall(f => less(path, f._1))) failedAt = Some((path, why))
      def violate(path: String, code: ResolutionRefusal, why: String): Unit =
        if (violation.forall(v => less(path, v._1))) violation = Some((path, code, why))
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
            (try Right(reads.attributes(handle, dirPath, entry))
            catch { case NonFatal(e) => Left(e) }) match {
              case Left(e) =>
                failedRead(childPath, "the attribute read failed: " + NioRelativeRead.describe(e))
              case Right(a) if a.isDirectory && !a.isSymbolicLink =>
                if (depth + 1 > ResolutionGate.MaxWalkDepth)
                  violate(
                    childPath,
                    ResolutionRefusal.OutputWalkLimitExceeded,
                    "a directory more than " + ResolutionGate.MaxWalkDepth + " levels below " +
                      outputPath
                  )
                else
                  (try Right(reads.openDirectory(handle, dirPath, entry))
                  catch { case NonFatal(e) => Left(e) }) match {
                    case Left(e) =>
                      failedRead(
                        childPath,
                        "the directory does not open: " + NioRelativeRead.describe(e)
                      )
                    case Right(next) =>
                      try visit(next, child, depth + 1)
                      finally NioRelativeRead.closeQuietly(next)
                  }
              case Right(a) if a.isRegularFile =>
                if (!accepted(child))
                  violate(
                    childPath,
                    ResolutionRefusal.UnlistedFile,
                    "an unlisted regular file below " + outputPath
                  )
              case Right(_) =>
                if (listed.contains(child))
                  violate(
                    childPath,
                    ResolutionRefusal.FileNotRegular,
                    "a listed path is not a file"
                  )
                else
                  violate(
                    childPath,
                    ResolutionRefusal.UnlistedEntry,
                    "an entry that is neither a directory nor a regular file"
                  )
            }
          }
        } catch {
          case NonFatal(e) =>
            failedRead(dirPath, "the enumeration failed: " + NioRelativeRead.describe(e))
        }
      }
      visit(output, "", 0)
      failedAt match {
        case Some((path, why)) => refuse(ResolutionRefusal.OutputWalkFailed, path + ": " + why)
        case None              =>
          violation match {
            case Some((path, code, why)) => refuse(code, path + ": " + why)
            case None                    => Ok
          }
      }
    }
  }
}
