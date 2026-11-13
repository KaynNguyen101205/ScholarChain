package scholarchain.storage.embedding

// LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7
// vector/object/RunLedger ports are NOT YET PUBLISHED.

import java.nio.channels.{FileChannel, FileLock, OverlappingFileLockException}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, StandardCopyOption, StandardOpenOption}

import scala.util.control.NonFatal

/** File primitives. Every state file is replaced by writing a sibling temporary file (`<name>.tmp`)
  * and moving it over the target with `ATOMIC_MOVE`, so a reader sees either the old or the new
  * content. One writer at a time is guaranteed by `StateLock`, which is why the temporary name can
  * be fixed. No file is ever deleted. No fsync is issued: durability against power loss is out of
  * scope for this local fake.
  */
private[embedding] object LocalFiles {

  def writeAtomic(target: Path, bytes: Array[Byte]): Unit = {
    Files.createDirectories(target.getParent)
    val tmp = target.resolveSibling(target.getFileName.toString + ".tmp")
    Files.write(
      tmp,
      bytes,
      StandardOpenOption.CREATE,
      StandardOpenOption.TRUNCATE_EXISTING,
      StandardOpenOption.WRITE
    )
    Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
  }

  def writeJson(target: Path, value: ujson.Value): Unit =
    writeAtomic(target, ujson.write(value).getBytes(StandardCharsets.UTF_8))

  def readJson(path: Path): ujson.Value =
    try ujson.read(Files.readAllBytes(path))
    catch {
      case NonFatal(e) =>
        throw new LocalStateCorrupt("cannot read " + path + ": " + e.getMessage)
    }

  def readJsonIfExists(path: Path): Option[ujson.Value] =
    if (Files.isRegularFile(path)) Some(readJson(path)) else None

  /** Appends one line and its newline in a single write. When the file is non-empty and does not
    * end in `\n` (a torn last line left by a crash), a `\n` is written first in the same write, so
    * the torn fragment stays a line of its own and never swallows the appended line.
    */
  def appendLine(path: Path, line: String): Unit = {
    Files.createDirectories(path.getParent)
    val prefix = if (endsTorn(path)) "\n" else ""
    Files.write(
      path,
      (prefix + line + "\n").getBytes(StandardCharsets.UTF_8),
      StandardOpenOption.CREATE,
      StandardOpenOption.APPEND,
      StandardOpenOption.WRITE
    )
  }

  /** True when `path` is a non-empty regular file whose last byte is not `\n`. */
  private def endsTorn(path: Path): Boolean =
    Files.isRegularFile(path) && {
      val channel = FileChannel.open(path, StandardOpenOption.READ)
      try {
        val size = channel.size()
        if (size == 0L) false
        else {
          val last = java.nio.ByteBuffer.allocate(1)
          channel.read(last, size - 1)
          last.get(0) != '\n'.toByte
        }
      } finally channel.close()
    }

  /** Regular `*.json` files directly in `dir`, sorted by name. Temporary files are skipped. */
  def jsonFiles(dir: Path): Vector[Path] =
    if (!Files.isDirectory(dir)) Vector.empty
    else {
      val stream = Files.list(dir)
      try {
        val out = Vector.newBuilder[Path]
        stream.forEach { p =>
          if (Files.isRegularFile(p) && p.getFileName.toString.endsWith(".json")) out += p
        }
        out.result().sortBy(_.getFileName.toString)
      } finally stream.close()
    }

  /** Subdirectories of `dir`, sorted by name. */
  def subdirectories(dir: Path): Vector[Path] =
    if (!Files.isDirectory(dir)) Vector.empty
    else {
      val stream = Files.list(dir)
      try {
        val out = Vector.newBuilder[Path]
        stream.forEach(p => if (Files.isDirectory(p)) out += p)
        out.result().sortBy(_.getFileName.toString)
      } finally stream.close()
    }

  def str(o: ujson.Value, key: String): String = o.obj.get(key) match {
    case Some(ujson.Str(s)) => s
    case _                  => throw new LocalStateCorrupt("missing string field " + key)
  }

  def optStr(o: ujson.Value, key: String): Option[String] = o.obj.get(key) match {
    case Some(ujson.Str(s)) => Some(s)
    case _                  => None
  }

  def int(o: ujson.Value, key: String): Int = o.obj.get(key) match {
    case Some(ujson.Num(n)) if n.isValidInt => n.toInt
    case _ => throw new LocalStateCorrupt("missing integer field " + key)
  }

  def bool(o: ujson.Value, key: String): Boolean = o.obj.get(key) match {
    case Some(ujson.Bool(b)) => b
    case _                   => throw new LocalStateCorrupt("missing boolean field " + key)
  }

  def strs(o: ujson.Value, key: String): Vector[String] = o.obj.get(key) match {
    case Some(ujson.Arr(items)) =>
      items.toVector.map {
        case ujson.Str(s) => s
        case _            => throw new LocalStateCorrupt("non-string element in " + key)
      }
    case _ => throw new LocalStateCorrupt("missing array field " + key)
  }

  def opt(v: Option[String]): ujson.Value = v.fold[ujson.Value](ujson.Null)(ujson.Str(_))
}

/** The single-writer lock of a state directory: an OS file lock on `<state>/.lock`, held for one
  * ingestion invocation. The OS releases it when the holding process dies, so an `IN_PROGRESS`
  * queue item found after acquiring the lock is stale by construction.
  */
final class StateLock private (channel: FileChannel, lock: FileLock) extends AutoCloseable {
  def close(): Unit =
    try lock.release()
    finally channel.close()
}

object StateLock {

  /** Left with a reason when another process or another invocation in this JVM holds the lock. */
  def acquire(stateDir: Path): Either[String, StateLock] = {
    Files.createDirectories(stateDir)
    val channel = FileChannel.open(
      stateDir.resolve(".lock"),
      StandardOpenOption.CREATE,
      StandardOpenOption.WRITE
    )
    val held =
      try Option(channel.tryLock())
      catch { case _: OverlappingFileLockException => None }
    held match {
      case Some(l) => Right(new StateLock(channel, l))
      case None    =>
        channel.close()
        Left("state directory " + stateDir + " is locked by another ingestion invocation")
    }
  }
}
