package scholarchain.spark

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.nio.file.{
  FileSystems,
  Files,
  LinkOption,
  NoSuchFileException,
  OpenOption,
  Path,
  SecureDirectoryStream,
  StandardOpenOption
}
import java.nio.file.attribute.{BasicFileAttributeView, BasicFileAttributes}
import java.security.MessageDigest

import scala.util.control.NonFatal

import scholarchain.domain.IdHash

/** The java.nio reads of the Scala 2.12 resolution reader: the mechanism of policy
  * `researcher-resolution-v1` section 2.1 (step (i), then the relative steps (ii) to (v)), applied
  * to a resolution run directory as section 7.6 readers (a), (c), (e) and (g) require.
  *
  * Every read below the run directory is relative to a `SecureDirectoryStream` handle and never by
  * path: an attribute read with `NOFOLLOW_LINKS` comes before any open, a file is opened only when
  * that read reports a regular file with a non-null `fileKey`, the open uses `READ` and
  * `NOFOLLOW_LINKS`, and a second attribute read must report a regular file with the same
  * `fileKey`. A directory segment is opened only when its relative read reports a directory, and
  * then with `NOFOLLOW_LINKS`. So a symbolic link, a FIFO or any other file that is not a regular
  * file below the run directory is never opened.
  *
  * The run directory itself (step (i)) is opened with `Files.newDirectoryStream`, which follows a
  * link at or above it, as RR section 2.1 PE-2 states. Before that, the run-directory pre-read (RR
  * section 2.1 step (i); JOBS.md "Run-directory pre-read"; human order phase-5a/358 D3, H2 and
  * BD-RDL) makes one attribute read of the run directory with no `LinkOption`, so a symbolic link
  * at the run directory, or a chain of links, is followed to its target exactly as step (i) follows
  * it. When it reports a file that is not a directory (a regular file, a FIFO, a device or other,
  * reached directly or through links), the run directory is not opened, so step (i) never blocks on
  * a FIFO that is there before the pre-read. A directory, no file of that name (a dangling link
  * included) or a failed pre-read (a link loop, a denied search) leaves the decision to step (i),
  * exactly as without the pre-read. `hadoop-engineer`'s `NioRelativeRead.openRunDirectory` is the
  * Scala 3 counterpart.
  *
  * RESIDUAL, the swap race only (JOBS.md "Run-directory residual"; RR section 2.1 residual (6) and
  * PA-7): a run directory replaced by a FIFO, or a link at or on the way to it re-pointed to one,
  * after the pre-read reported a directory and before step (i)'s open, makes that open block with
  * no time limit inside the reader. Such a change lies outside RR "Supported input". A link
  * strictly above the last component cannot cause a block by itself: when it resolves to a
  * directory the pre-read reaches the final name, and when it resolves to a FIFO both reads fail
  * with "not a directory".
  *
  * This object depends on `core212` only; it is a Spark-local counterpart of the Hadoop module's
  * reads, which `sparkAnalytics` cannot use (CLAUDE.md; JOBS.md:344).
  */
private[spark] object ResolutionNio {

  /** Channel reads are made in chunks of this size. */
  val ChunkBytes: Int = 65536

  /** The one file-name encoding under which the reader reads (RR section 2.1, "File-name
    * encoding").
    */
  val RequiredEncoding: String = "UTF-8"

  private val NoFollow: LinkOption = LinkOption.NOFOLLOW_LINKS

  private val LF: Byte = 0x0a

  /** The JVM's file-name encoding, or null when the property is unset. */
  def fileNameEncoding: String = System.getProperty("sun.jnu.encoding")

  def encodingSupported: Boolean = fileNameEncoding == RequiredEncoding

  /** What a first (or second) relative attribute read of one name reported. */
  sealed abstract class First extends Product with Serializable

  object First {
    case object Missing extends First
    case object Link extends First
    case object Directory extends First
    final case class Regular(fileKey: AnyRef) extends First
    final case class Other(what: String) extends First
    final case class Failed(error: Throwable) extends First
  }

  /** Why a regular-file read did not give the channel bytes. */
  sealed abstract class FileFailure extends Product with Serializable

  object FileFailure {
    final case class FirstRead(first: First) extends FileFailure
    final case class Open(error: Throwable) extends FileFailure
    final case class SecondRead(what: String) extends FileFailure
    final case class Channel(error: Throwable) extends FileFailure
    final case class PassedBound(bound: Long) extends FileFailure
  }

  def describe(e: Throwable): String = e.getClass.getSimpleName

  /** One name segment as a relative path of the default file system. */
  def segmentPath(segment: String): Path = FileSystems.getDefault.getPath(segment)

  def first(handle: SecureDirectoryStream[Path], segment: String): First =
    try {
      val a = handle
        .getFileAttributeView(segmentPath(segment), classOf[BasicFileAttributeView], NoFollow)
        .readAttributes()
      if (a.isSymbolicLink) First.Link
      else if (a.isDirectory) First.Directory
      else if (a.isRegularFile && a.fileKey != null) First.Regular(a.fileKey)
      else if (a.isRegularFile) First.Other("a regular file with a null fileKey")
      else First.Other("neither a directory, a regular file nor a link")
    } catch {
      case _: NoSuchFileException => First.Missing
      case NonFatal(e)            => First.Failed(e)
    }

  /** The run-directory pre-read: one attribute read of `runDir` itself with no `LinkOption`, so a
    * link or a chain of links is followed (D3). Some(what) for a file that is not a directory,
    * reached directly or through links; None for a directory, no file of that name (a dangling link
    * included) or a failed read, which step (i) then decides exactly as without the pre-read. It
    * reads the type only and never opens `runDir`.
    */
  def runDirectoryPreRead(runDir: Path): Option[String] =
    try {
      val a = Files.readAttributes(runDir, classOf[BasicFileAttributes])
      if (a.isDirectory) None
      else if (a.isRegularFile) Some("a regular file")
      else Some("neither a directory nor a regular file")
    } catch { case NonFatal(_) => None }

  /** The pre-read, then step (i). Left with the reason when the pre-read reports a non-directory,
    * when the open fails, or when it gives no `SecureDirectoryStream`.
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

  /** Step (ii) open, made only after a relative read reported a directory. */
  def openSegment(
      handle: SecureDirectoryStream[Path],
      segment: String
  ): Either[Throwable, SecureDirectoryStream[Path]] =
    try Right(handle.newDirectoryStream(segmentPath(segment), NoFollow))
    catch { case NonFatal(e) => Left(e) }

  private def openOptions: java.util.Set[OpenOption] = {
    val s = new java.util.HashSet[OpenOption]()
    s.add(StandardOpenOption.READ)
    s.add(NoFollow)
    s
  }

  /** The first read, the open, the second read, then `body` on the open channel. Right with the
    * body's result; the channel is closed afterwards.
    */
  def withRegular[A](
      handle: SecureDirectoryStream[Path],
      segment: String
  )(body: SeekableByteChannel => Either[FileFailure, A]): Either[FileFailure, A] =
    withRegularReads(handle, segment, first)(body)

  /** `withRegular` with the second attribute read given. Only `withRegular` (with `first`) and
    * tests (with a read that throws) call it. A second read that throws, `NoSuchFileException`
    * included, reports another type, or reports another `fileKey` is `SecondRead`, which every
    * caller maps to its step's not-regular code (JOBS.md `openResolution`, record 349 finding 5).
    */
  private[spark] def withRegularReads[A](
      handle: SecureDirectoryStream[Path],
      segment: String,
      secondRead: (SecureDirectoryStream[Path], String) => First
  )(body: SeekableByteChannel => Either[FileFailure, A]): Either[FileFailure, A] =
    first(handle, segment) match {
      case First.Regular(key) =>
        val opened =
          try Right(handle.newByteChannel(segmentPath(segment), openOptions))
          catch { case NonFatal(e) => Left(e) }
        opened match {
          case Left(e)        => Left(FileFailure.Open(e))
          case Right(channel) =>
            try
              secondRead(handle, segment) match {
                case First.Regular(again) if again == key => body(channel)
                case First.Regular(_) => Left(FileFailure.SecondRead("another fileKey"))
                case First.Missing    => Left(FileFailure.SecondRead("NoSuchFileException"))
                case First.Failed(e)  => Left(FileFailure.SecondRead(describe(e)))
                case other => Left(FileFailure.SecondRead("not a regular file: " + other))
              }
            finally closeQuietly(channel)
        }
      case other => Left(FileFailure.FirstRead(other))
    }

  /** What the type read of check (e) reported for an entry named as a listed file's sidecar. */
  sealed abstract class EntryType extends Product with Serializable

  object EntryType {
    case object Regular extends EntryType
    final case class NotRegular(what: String) extends EntryType
    final case class Failed(error: Throwable) extends EntryType
  }

  /** Check (e)'s sidecar type read (human order phase-5a/358 D8, BH-S3): one attribute read of
    * `name` relative to `handle` with `NOFOLLOW_LINKS`. The entry is never opened and a link is
    * never followed. A read that throws, `NoSuchFileException` (a vanished entry) included, is
    * `Failed`.
    */
  def entryType(handle: SecureDirectoryStream[Path], name: String): EntryType =
    try {
      val a = handle
        .getFileAttributeView(segmentPath(name), classOf[BasicFileAttributeView], NoFollow)
        .readAttributes()
      if (a.isRegularFile) EntryType.Regular
      else if (a.isSymbolicLink) EntryType.NotRegular("a symbolic link")
      else if (a.isDirectory) EntryType.NotRegular("a directory")
      else EntryType.NotRegular("neither a regular file, a directory nor a link")
    } catch { case NonFatal(e) => EntryType.Failed(e) }

  /** Steps (iii) to (v) on one name, holding the bytes: the channel is read to its end in 64 KiB
    * chunks, and a read that passes `bound` stops at once. Exactly `bound` bytes are accepted, so
    * at most `bound` + 65,536 bytes are held.
    */
  def readRegular(
      handle: SecureDirectoryStream[Path],
      segment: String,
      bound: Long
  ): Either[FileFailure, Array[Byte]] =
    withRegular(handle, segment)(channel => readChannel(channel, bound))

  def readChannel(channel: SeekableByteChannel, bound: Long): Either[FileFailure, Array[Byte]] =
    try {
      val chunk = ByteBuffer.allocate(ChunkBytes)
      val held = new ByteArrayOutputStream()
      var total = 0L
      var done = false
      var passed = false
      while (!done && !passed) {
        chunk.clear()
        val n = channel.read(chunk)
        if (n < 0) done = true
        else if (n > 0) {
          total += n.toLong
          if (total > bound) passed = true
          else held.write(chunk.array(), 0, n)
        }
      }
      if (passed) Left(FileFailure.PassedBound(bound)) else Right(held.toByteArray)
    } catch { case NonFatal(e) => Left(FileFailure.Channel(e)) }

  /** The one read of a listed file (RR section 7.6 (c) and (d), and the lines of (f)): the byte
    * count, the SHA-256 and the LF-framed lines of exactly the bytes read.
    *
    * `passedListed` is true when the read passed `listedBytes`; the read then stopped after that
    * chunk, and no line is kept. `lines` holds one entry per LF: the line's bytes without the LF,
    * or None for a line longer than `maxLineBytes`, which is never held. Bytes after the last LF
    * form no line; `endsWithLf` is false for them.
    */
  final case class Streamed(
      bytes: Long,
      sha256: String,
      passedListed: Boolean,
      lfCount: Long,
      endsWithLf: Boolean,
      lines: Vector[Option[Array[Byte]]]
  )

  def streamListed(
      channel: SeekableByteChannel,
      listedBytes: Long,
      maxLineBytes: Int
  ): Either[FileFailure, Streamed] =
    try {
      val sha = MessageDigest.getInstance("SHA-256")
      val chunk = ByteBuffer.allocate(ChunkBytes)
      val array = chunk.array()
      val lines = Vector.newBuilder[Option[Array[Byte]]]
      val line = new ByteArrayOutputStream()
      var oversize = false
      var total = 0L
      var lfs = 0L
      var lastByte: Int = -1
      var done = false
      var passed = false

      def append(from: Int, until: Int): Unit =
        if (!oversize && until > from) {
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
              if (array(i) == LF) {
                append(start, i)
                lines += (if (oversize) None else Some(line.toByteArray))
                line.reset()
                oversize = false
                lfs += 1L
                start = i + 1
              }
              i += 1
            }
            append(start, n)
            lastByte = array(n - 1).toInt
          }
        }
      }
      val digest = "sha256:" + IdHash.hex(sha.digest())
      if (passed) Right(Streamed(total, digest, passedListed = true, 0L, false, Vector.empty))
      else
        Right(
          Streamed(
            total,
            digest,
            passedListed = false,
            lfs,
            total == 0L || lastByte == LF.toInt,
            lines.result()
          )
        )
    } catch { case NonFatal(e) => Left(FileFailure.Channel(e)) }

  def closeQuietly(c: AutoCloseable): Unit =
    try c.close()
    catch { case NonFatal(_) => () }
}
