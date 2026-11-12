package scholarchain.evaluation

import java.nio.ByteBuffer
import java.nio.channels.{FileChannel, FileLock, OverlappingFileLockException}
import java.nio.charset.StandardCharsets
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.{
  FileAlreadyExistsException,
  Files,
  LinkOption,
  NoSuchFileException,
  Path,
  StandardOpenOption
}

import scala.util.Try

import scholarchain.domain.StrictUtf8

/** Fault injection for the FAILED-path tests (work order 643 item 3). Production uses `None`.
  * `beforeAppend` sees the event kind before each append to the attempt log, and `beforeWrite` the
  * name of each output file before it is written; either may throw. `at` sees the named points of
  * the path checks and the reservation (`AttemptFaults.Points`) just before the file-system call
  * there, so a test can make that call fail for real (order 681 item 3).
  */
trait AttemptFaults {
  def beforeAppend(kind: String): Unit = ()
  def beforeWrite(name: String): Unit = ()
  def at(point: String): Unit = ()
}

object AttemptFaults {
  object None extends AttemptFaults

  object Points {
    val CreatePrivateDir = "create-private-dir"
    val OpenLog = "open-log"
    val CreateAttemptDir = "create-attempt-dir"
  }
}

/** A failed append to the attempt log (EV §5 "The attempt log"): it ends the attempt at once, with
  * no further append, not even an `end` event.
  */
final class AppendFailed(cause: Throwable) extends RuntimeException(null, cause, false, false)

/** The one channel on `attempts.jsonl` that an attempt holds from its path checks to its end (EV §5
  * "The path checks", part 2). It is opened once, read-write, with NOFOLLOW_LINKS, and the lock is
  * taken on it. Every read and every append of the log during the attempt goes through it, each
  * append at the channel's end of file, and no other channel or stream on the log is ever opened,
  * because closing any channel on a file can release the process's lock on that file (JDK
  * `FileLock`; POSIX record locks). It is closed, and the lock released, only when the attempt
  * ends.
  */
final class LogChannel private[evaluation] (
    channel: FileChannel,
    lock: FileLock,
    faults: AttemptFaults
) {

  /** The whole log, read through this channel from offset 0. */
  def readAll(): Array[Byte] = {
    val size = channel.size()
    if (size > Int.MaxValue.toLong) throw new java.io.IOException("attempt log too large")
    val buf = ByteBuffer.allocate(size.toInt)
    var pos = 0L
    while (buf.hasRemaining) {
      val n = channel.read(buf, pos)
      if (n < 0) throw new java.io.IOException("attempt log shrank")
      pos += n
    }
    buf.array()
  }

  /** One append at the channel's end of file. Any failure is an `AppendFailed`. */
  def append(kind: String, bytes: Array[Byte]): Unit =
    try {
      faults.beforeAppend(kind)
      val buf = ByteBuffer.wrap(bytes)
      var pos = channel.size()
      while (buf.hasRemaining) pos += channel.write(buf, pos)
      channel.force(false)
    } catch {
      case t: Throwable => throw new AppendFailed(t)
    }

  /** Ends the attempt: releases the lock and closes the one channel. */
  def close(): Unit = {
    Try(if (lock.isValid) lock.release())
    Try(channel.close())
  }
}

/** The attempt log of EV R7 §5: `attempts.jsonl` in the private output directory, one JSON event
  * per line, each line written complete in one append, never rewritten or deleted by the tool.
  * Every event (`reserved`, `opened`, `end`, `published`) carries its kind, the attempt number, the
  * UTC time, the authorization SHA-256 and the freeze-manifest SHA-256 that the authorization
  * cites. No event holds a card number, candidate ID, label value, note text or file content.
  */
object AttemptLog {

  val FileName = "attempts.jsonl"
  val MaxAttempt = 999
  private val AttemptDir = "^attempt-([0-9]{3})$".r

  def dirName(n: Int): String = f"attempt-$n%03d"

  /** The attempt number of an `attempt-NNN` name. */
  def dirNumber(name: String): Option[Int] = name match {
    case AttemptDir(d) => Some(d.toInt)
    case _             => scala.None
  }

  // ---- Events --------------------------------------------------------------------------------

  object Kinds {
    val Reserved = "reserved"
    val Opened = "opened"
    val End = "end"
    val Published = "published"
    val TornTail = "torn-tail-termination"
  }

  /** The fields every event carries. */
  final case class Common(
      attempt: Int,
      utc: String,
      authorizationSha256: String,
      freezeSha256: String
  )

  sealed trait Event {
    def common: Common
    def kind: String
    def attempt: Int = common.attempt
  }

  final case class Reserved(common: Common, mode: String, tornLines: Vector[Int]) extends Event {
    def kind: String = Kinds.Reserved
  }

  final case class Opened(
      common: Common,
      set: String,
      observedSha256: Option[String],
      authorizedSha256: String,
      matches: Boolean
  ) extends Event {
    def kind: String = Kinds.Opened
  }

  final case class End(
      common: Common,
      outcome: String,
      step: String,
      labelsRead: Boolean,
      refusalCodes: Vector[(String, Int)],
      errorCode: Option[String],
      privateOutputs: Vector[(String, String)]
  ) extends Event {
    def kind: String = Kinds.End
  }

  final case class Published(common: Common, files: Vector[(String, String)]) extends Event {
    def kind: String = Kinds.Published
  }

  object Outcomes {
    val Completed = "COMPLETED"
    val Refused = "REFUSED"
    val Failed = "FAILED"
  }

  private def pairs(v: Vector[(String, String)]): ujson.Value =
    ujson.Obj.from(v.map { case (k, x) => k -> ujson.Str(x) })

  def encode(e: Event): Array[Byte] = {
    val c = e.common
    val base = Vector[(String, ujson.Value)](
      "event" -> e.kind,
      "attempt" -> ujson.Num(c.attempt.toDouble),
      "utc" -> c.utc,
      "authorizationSha256" -> c.authorizationSha256,
      "freezeManifestSha256" -> c.freezeSha256
    )
    val more: Vector[(String, ujson.Value)] = e match {
      case r: Reserved =>
        Vector(
          "mode" -> r.mode,
          "tornLines" -> ujson.Arr.from(r.tornLines.map(n => ujson.Num(n.toDouble)))
        )
      case o: Opened =>
        Vector(
          "set" -> o.set,
          "observedSha256" -> o.observedSha256.fold[ujson.Value](ujson.Null)(ujson.Str(_)),
          "authorizedSha256" -> o.authorizedSha256,
          "match" -> ujson.Bool(o.matches)
        )
      case x: End =>
        Vector(
          "outcome" -> x.outcome,
          "step" -> x.step,
          "labelsRead" -> ujson.Bool(x.labelsRead),
          "refusalCodes" -> ujson.Obj.from(x.refusalCodes.map { case (k, n) =>
            k -> ujson.Num(n.toDouble)
          }),
          "errorCode" -> x.errorCode.fold[ujson.Value](ujson.Null)(ujson.Str(_)),
          "privateOutputs" -> pairs(x.privateOutputs)
        )
      case p: Published => Vector("files" -> pairs(p.files))
    }
    (ujson.write(ujson.Obj.from(base ++ more)) + "\n").getBytes(StandardCharsets.UTF_8)
  }

  private val CommonKeys =
    Set("event", "attempt", "utc", "authorizationSha256", "freezeManifestSha256")

  private def intOf(v: ujson.Value): Int = v match {
    case ujson.Num(n) if n == math.rint(n) && n >= 0 && n <= 1e6 => n.toInt
    case _ => throw new IllegalArgumentException("not an integer")
  }

  private def strPairs(v: ujson.Value): Vector[(String, String)] =
    v.obj.toVector.map { case (k, x) => k -> x.str }

  /** A strict decoder: exactly the members of the event's kind, of the stated types. */
  def decode(line: Array[Byte]): Option[Event] =
    StrictUtf8.decode(line).toOption.flatMap { text =>
      Try {
        val v = ujson.read(text).obj
        val attempt = intOf(v("attempt"))
        require(attempt >= 1 && attempt <= MaxAttempt)
        require(Digests.isHex64(v("authorizationSha256").str))
        require(Digests.isHex64(v("freezeManifestSha256").str))
        val c = Common(
          attempt,
          v("utc").str,
          v("authorizationSha256").str,
          v("freezeManifestSha256").str
        )
        def keys(more: String*): Unit = require(v.keySet.toSet == CommonKeys ++ more.toSet)
        v("event").str match {
          case Kinds.Reserved =>
            keys("mode", "tornLines")
            Reserved(c, v("mode").str, v("tornLines").arr.toVector.map(intOf))
          case Kinds.Opened =>
            keys("set", "observedSha256", "authorizedSha256", "match")
            Opened(
              c,
              v("set").str,
              if (v("observedSha256").isNull) scala.None else Some(v("observedSha256").str),
              v("authorizedSha256").str,
              v("match").bool
            )
          case Kinds.End =>
            keys("outcome", "step", "labelsRead", "refusalCodes", "errorCode", "privateOutputs")
            End(
              c,
              v("outcome").str,
              v("step").str,
              v("labelsRead").bool,
              v("refusalCodes").obj.toVector.map { case (k, n) => k -> intOf(n) },
              if (v("errorCode").isNull) scala.None else Some(v("errorCode").str),
              strPairs(v("privateOutputs"))
            )
          case Kinds.Published =>
            keys("files")
            Published(c, strPairs(v("files")))
          case _ => throw new IllegalArgumentException("unknown event")
        }
      }.toOption
    }

  // ---- Reading the log -------------------------------------------------------------------------

  /** One complete (LF-terminated) line, 1-based, with its event when it parses. */
  final case class LogLine(number: Int, event: Option[Event])

  /** The log as read: its complete lines and whether a final line has no line ending. */
  final case class LogState(lines: Vector[LogLine], tornTail: Boolean) {
    def events: Vector[Event] = lines.flatMap(_.event)

    /** The unparseable lines after the last parseable event (EV §5 "Torn lines"). */
    def trailingRun: Vector[Int] = {
      val lastParsed = lines.lastIndexWhere(_.event.isDefined)
      lines.drop(lastParsed + 1).map(_.number)
    }

    /** Unparseable complete lines recorded by a later `reserved` event. */
    def recordedTorn: Set[Int] =
      lines.flatMap { l =>
        l.event match {
          case Some(r: Reserved) => r.tornLines.filter(_ < l.number)
          case _                 => Vector.empty
        }
      }.toSet
  }

  def parseLog(bytes: Array[Byte]): LogState = {
    val lines = Vector.newBuilder[LogLine]
    var start = 0
    var number = 0
    var i = 0
    while (i < bytes.length) {
      if (bytes(i) == '\n'.toByte) {
        number += 1
        lines += LogLine(number, decode(java.util.Arrays.copyOfRange(bytes, start, i)))
        start = i + 1
      }
      i += 1
    }
    LogState(lines.result(), start < bytes.length)
  }

  // ---- The path checks, parts 2 and 3 ----------------------------------------------------------

  /** Part 2 (EV R7 §5): the directory, the log's type, the one channel and the lock. Left is a
    * console code; nothing is appended. `dir` is the canonical private output directory.
    */
  def acquire(dir: Path, faults: AttemptFaults): Either[String, LogChannel] = {
    val created: Option[String] =
      if (Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
        if (Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) scala.None
        else Some(Codes.PrivateNotDirectory)
      } else
        try {
          faults.at(AttemptFaults.Points.CreatePrivateDir)
          Files.createDirectory(dir)
          scala.None
        } catch {
          case _: FileAlreadyExistsException => Some(Codes.PrivateCreatedConcurrently)
          case _: Exception                  => Some(Codes.PrivateCreateFailed)
        }
    created match {
      case Some(code) => Left(code)
      case scala.None =>
        val log = dir.resolve(FileName)
        logType(log) match {
          case Some(code) => Left(code)
          case scala.None =>
            val opened =
              try {
                faults.at(AttemptFaults.Points.OpenLog)
                Right(
                  FileChannel.open(
                    log,
                    StandardOpenOption.READ,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.CREATE,
                    LinkOption.NOFOLLOW_LINKS
                  )
                )
              } catch { case _: Exception => Left(Codes.LogOpenFailed) }
            opened.flatMap { ch =>
              // Review 662 INFO I3: re-check the type after opening, without following links.
              if (logType(log).isDefined || !Files.exists(log, LinkOption.NOFOLLOW_LINKS)) {
                Try(ch.close())
                Left(Codes.LogNotRegular)
              } else {
                val lock =
                  try Option(ch.tryLock(0L, Long.MaxValue, false))
                  catch {
                    case _: OverlappingFileLockException => scala.None
                    case _: java.io.IOException          => scala.None
                  }
                lock match {
                  // The channel is deliberately left open: closing it could release a lock that
                  // this process holds on the same file through another channel (POSIX record
                  // locks). The process exits right after this refusal.
                  case scala.None    => Left(Codes.LockNotGranted)
                  case Some(granted) => Right(new LogChannel(ch, granted, faults))
                }
              }
            }
        }
    }
  }

  /** None when the log is absent or a regular file, read without following links. */
  private def logType(log: Path): Option[String] =
    try {
      val a = Files.readAttributes(log, classOf[BasicFileAttributes], LinkOption.NOFOLLOW_LINKS)
      if (a.isRegularFile) scala.None else Some(Codes.LogNotRegular)
    } catch {
      case _: NoSuchFileException => scala.None
      case _: Exception           => Some(Codes.LogNotRegular)
    }

  /** What part 3 saw: the log and the `attempt-NNN` numbers in the private output directory. */
  final case class Contents(state: LogState, dirNumbers: Vector[Int]) {
    def eventNumbers: Set[Int] = state.events.map(_.attempt).toSet
    def orphans: Vector[Int] = dirNumbers.filterNot(eventNumbers.contains).sorted
    def nextNumber: Int = (dirNumbers ++ eventNumbers.toVector).foldLeft(0)(math.max) + 1
  }

  /** Lists the `attempt-NNN` numbers and refuses any other entry (EV §5). Never opens an entry. */
  def listDir(dir: Path): Either[Vector[String], Vector[Int]] = {
    val stream = Files.list(dir)
    val found =
      try stream.toArray.toVector.map(_.asInstanceOf[Path])
      finally stream.close()
    val bad = Vector.newBuilder[String]
    val numbers = Vector.newBuilder[Int]
    found.foreach { p =>
      val name = p.getFileName.toString
      if (name == FileName) {
        if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) bad += Codes.PrivateForeignEntry
      } else
        dirNumber(name) match {
          case Some(n) if Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS) => numbers += n
          case _ => bad += Codes.PrivateForeignEntry
        }
    }
    val b = bad.result()
    if (b.nonEmpty) Left(b) else Right(numbers.result().sorted)
  }

  /** True when a directory holds no entry. Lists it; opens nothing in it. */
  def isEmptyDir(dir: Path): Boolean = {
    val s = Files.list(dir)
    try !s.findAny().isPresent
    finally s.close()
  }

  /** Part 3 (EV R7 §5 "What the private output directory may already hold"), under the lock. Left
    * holds console codes.
    */
  def checkContents(
      dir: Path,
      log: LogChannel,
      authorizationSha256: String,
      freezeSha256: String
  ): Either[Vector[String], Contents] =
    listDir(dir).flatMap { numbers =>
      val state =
        try Right(parseLog(log.readAll()))
        catch { case _: Exception => Left(Vector(Codes.LogUnreadable)) }
      state.flatMap { st =>
        val out = Vector.newBuilder[String]
        if (
          st.events.exists(e =>
            e.common.authorizationSha256 != authorizationSha256 ||
              e.common.freezeSha256 != freezeSha256
          )
        ) out += Codes.LogForeignLine
        val tolerated = st.recordedTorn ++ st.trailingRun.toSet
        if (st.lines.exists(l => l.event.isEmpty && !tolerated.contains(l.number)))
          out += Codes.LogUnrecordedTornLine
        val c = Contents(st, numbers)
        if (c.orphans.exists(n => !isEmptyDir(dir.resolve(dirName(n)))))
          out += Codes.OrphanNotEmpty
        val found = out.result()
        if (found.nonEmpty) Left(found) else Right(c)
      }
    }

  /** Reservation (EV R7 §5 item 1): the number, then `createDirectory(attempt-NNN)`. Left is a
    * console code (not logged: no number is reserved).
    */
  def reserveNumber(
      dir: Path,
      c: Contents,
      faults: AttemptFaults = AttemptFaults.None
  ): Either[String, Int] = {
    val n = c.nextNumber
    if (n > MaxAttempt) Left(Codes.AttemptLimit)
    else
      try {
        faults.at(AttemptFaults.Points.CreateAttemptDir)
        Files.createDirectory(dir.resolve(dirName(n)))
        Right(n)
      } catch { case _: Exception => Left(Codes.AttemptDirCreateFailed) }
  }

  /** After the number is reserved: terminates a torn tail with its own append, then appends the
    * `reserved` event naming every unparseable line of the trailing run. Throws `AppendFailed`.
    */
  def appendReserved(log: LogChannel, c: Contents, common: Common, mode: Mode): Reserved = {
    val torn = if (c.state.tornTail) {
      log.append(Kinds.TornTail, Array('\n'.toByte))
      c.state.trailingRun :+ (c.state.lines.size + 1)
    } else c.state.trailingRun
    val r = Reserved(common, mode.token, torn)
    log.append(Kinds.Reserved, encode(r))
    r
  }

  // ---- The attempt list of the reports (EV R7 §5 item 6) --------------------------------------

  object Publication {
    val Published = "published"
    val ThisReport = "publishing: this report"
    val CompletedNotPublished = "completed, not published"
    val NotPublished = "not published"
    val Interrupted = "interrupted"
    val InterruptedReservation = "interrupted reservation"
  }

  /** One attempt as a report lists it: counts and codes only. */
  final case class AttemptSummary(
      attempt: Int,
      utc: Option[String],
      mode: Option[String],
      authorizationSha256: Option[String],
      freezeSha256: Option[String],
      opened: Vector[(String, Option[String], Boolean)],
      labelsRead: Boolean,
      outcome: String,
      step: Option[String],
      refusalCodes: Vector[(String, Int)],
      errorCode: Option[String],
      publication: String
  )

  /** Every attempt in the log, in number order, plus the empty orphans as interrupted reservations
    * and the recorded torn lines. `publishing` is the attempt that publishes the report.
    */
  def summarize(
      state: LogState,
      dirNumbers: Vector[Int],
      publishing: Int
  ): (Vector[AttemptSummary], Vector[Int]) = {
    val events = state.events
    val numbers = (events.map(_.attempt) ++ dirNumbers).distinct.sorted
    val list = numbers.map { n =>
      val es = events.filter(_.attempt == n)
      val reserved = es.collectFirst { case r: Reserved => r }
      val opened = es.collect { case o: Opened => (o.set, o.observedSha256, o.matches) }
      val end = es.collectFirst { case e: End => e }
      val published = es.exists(_.isInstanceOf[Published])
      val first = es.headOption.map(_.common)
      val (outcome, publication) =
        if (es.isEmpty || reserved.isEmpty && end.isEmpty)
          (Publication.InterruptedReservation, Publication.NotPublished)
        else
          end match {
            case scala.None => (Publication.Interrupted, Publication.NotPublished)
            case Some(e)    =>
              val p =
                if (n == publishing) Publication.ThisReport
                else if (published) Publication.Published
                else if (e.outcome == Outcomes.Completed) Publication.CompletedNotPublished
                else Publication.NotPublished
              (e.outcome, p)
          }
      AttemptSummary(
        n,
        reserved.map(_.common.utc).orElse(first.map(_.utc)),
        reserved.map(_.mode),
        first.map(_.authorizationSha256),
        first.map(_.freezeSha256),
        opened,
        end.fold(opened.nonEmpty)(_.labelsRead),
        outcome,
        end.map(_.step),
        end.fold(Vector.empty[(String, Int)])(_.refusalCodes),
        end.flatMap(_.errorCode),
        publication
      )
    }
    val torn = (state.recordedTorn ++ events.collect { case r: Reserved =>
      r.tornLines
    }.flatten).toVector.distinct.sorted
    (list, torn)
  }
}
