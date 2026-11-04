package scholarchain.hadoop

import java.io.{IOException, InputStream}
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64

import scala.collection.mutable.ArrayBuffer
import scala.jdk.CollectionConverters.*

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.Path
import org.apache.hadoop.io.LongWritable
import org.apache.hadoop.mapreduce.lib.input.FileSplit
import org.apache.hadoop.mapreduce.{
  InputFormat,
  InputSplit,
  JobContext,
  RecordReader,
  TaskAttemptContext
}

import scholarchain.domain.{Enc, IdHash, WireJson, WireValue}

// J02's line-aligned input: one JSON object per LF-terminated line. Contract in JOBS.md, J02.
// Hadoop's LineRecordReader is never used, because its maxLineLength drops a long line silently.

/** A refusal that ends a source run before any job exists, or that a task reports through a signal.
  * `code` is the outcome's name. `detail` is a fixed text written by this code: it never holds
  * input text or a path.
  */
final case class SourceRefusal(code: String, offset: Long, detail: String)

object SourceRefusal {

  /** A file of 0 bytes, or a `.gz` stream that yields 0 bytes. */
  val EmptyInput = "EMPTY_INPUT"

  /** More than `maxRecords` lines. */
  val RecordLimitExceeded = "RECORD_LIMIT_EXCEEDED"

  /** More than `maxSplits` ranges. The plan travels in the job configuration. */
  val SplitLimitExceeded = "SPLIT_LIMIT_EXCEEDED"

  /** The run asked for a source this slice does not read. */
  val UnsupportedSource = "UNSUPPORTED_SOURCE"

  /** A reader found bytes that differ from the plan. */
  val InputChanged = "INPUT_CHANGED"

  /** A refusal from the shared input layer: codec, gzip members, read failures, path safety. */
  def of(refusal: RunRefusal): SourceRefusal =
    refusal match {
      case framing: FramingFailed =>
        SourceRefusal(framing.code, framing.offset, framing.reason.wire + ": " + framing.detail)
      case other => SourceRefusal(other.code, other.offset, other.detail)
    }
}

/** A planning refusal carried through `getSplits`, whose signature can only throw. */
final class SourcePlanningRefused(val refusal: SourceRefusal) extends IOException(refusal.toString)

/** The framing bounds of a source run.
  *
  * @param maxDecompressedBytes
  *   run limit for a `.gz` stream. Plain input is bounded by the driver's `maxInputBytes`.
  * @param maxRecordBytes
  *   record limit, and the capacity of the only buffer that holds line bytes.
  * @param maxRecords
  *   run limit on lines, checked by the planning scan.
  * @param maxSplits
  *   run limit on planned ranges.
  */
final case class JsonLinesLimits(
    maxDecompressedBytes: Long,
    maxRecordBytes: Int,
    maxRecords: Long,
    maxSplits: Int
) {
  require(maxDecompressedBytes > 0L, "maxDecompressedBytes must be positive")
  require(maxRecordBytes > 0, "maxRecordBytes must be positive")
  require(maxRecords > 0L, "maxRecords must be positive")
  require(maxSplits > 0, "maxSplits must be positive")
}

/** A planned range. `start` is a line start, and `records` is how many lines start inside it. */
final case class JsonLinesRange(start: Long, length: Long, records: Long) {
  def end: Long = start + length
}

/** The result of one planning scan.
  *
  * @param noFinalNewline
  *   the last line has no LF. It is still a record.
  */
final case class JsonLinesPlan(
    offsetBasis: OffsetBasis,
    totalBytes: Long,
    recordCount: Long,
    oversizeRecordCount: Long,
    noFinalNewline: Boolean,
    ranges: Vector[JsonLinesRange]
)

/** One line as a reader delivers it. It never leaves the task.
  *
  * @param offset
  *   the offset of the line's first byte, in the plan's offset basis.
  * @param byteLength
  *   the line's full length without its LF. A CR before the LF is part of the line.
  * @param retained
  *   the line, or its first `maxRecordBytes` bytes when `oversize` is true.
  * @param sha256
  *   `sha256:<64 hex>` of every byte of the line, LF excluded.
  * @param finalNewline
  *   false only for a last line that ends at EOF without an LF.
  */
final class FramedLine(
    val offset: Long,
    val byteLength: Long,
    val retained: Array[Byte],
    val sha256: String,
    val oversize: Boolean,
    val finalNewline: Boolean
)

/** The planning scan: one sequential pass in constant memory, holding no line bytes.
  *
  * A line is the bytes from a line start up to, not including, the next LF (0x0A). A target, a
  * multiple of `splitBytes`, moves forward to the first line start at or after it, so a line that
  * straddles the target stays with the range that holds its first byte. A `.gz` input gives one
  * range, whatever the split size.
  */
object JsonLinesPlanner {
  final val LineFeed: Byte = '\n'.toByte

  def plan(
      input: DblpInput,
      limits: JsonLinesLimits,
      splitBytes: Long
  ): Either[SourceRefusal, JsonLinesPlan] = {
    require(splitBytes > 0L, "splitBytes must be positive")
    val streamLimit = if (input.codec == InputCodec.Gzip) limits.maxDecompressedBytes else -1L
    val chunk = new Array[Byte](ChunkReader.ChunkBytes)
    val starts = ArrayBuffer.empty[Long]
    val counts = ArrayBuffer.empty[Long]
    var position = 0L
    var lineStart = 0L
    var records = 0L
    var oversize = 0L
    var nextTarget = if (input.codec.splittable) splitBytes else Long.MaxValue
    var failure: Option[SourceRefusal] = None
    var done = false

    def advanceTarget(start: Long): Unit = {
      val multiple = start / splitBytes + 1L
      nextTarget =
        if (multiple > Long.MaxValue / splitBytes) Long.MaxValue else multiple * splitBytes
    }

    def startLine(): Unit = {
      records += 1L
      if (records > limits.maxRecords)
        failure = Some(
          SourceRefusal(
            SourceRefusal.RecordLimitExceeded,
            lineStart,
            s"the input holds more than maxRecords ${limits.maxRecords} lines"
          )
        )
      else {
        val opens = counts.isEmpty || lineStart >= nextTarget
        if (lineStart >= nextTarget) advanceTarget(lineStart)
        if (!opens) counts(counts.size - 1) += 1L
        else if (counts.size >= limits.maxSplits)
          failure = Some(
            SourceRefusal(
              SourceRefusal.SplitLimitExceeded,
              lineStart,
              s"the plan would hold more than maxSplits ${limits.maxSplits} ranges"
            )
          )
        else {
          starts += lineStart
          counts += 1L
        }
      }
    }

    while (failure.isEmpty && !done)
      ChunkReader.read(input.stream, chunk, position) match {
        case Left(refusal) => failure = Some(SourceRefusal.of(refusal))
        case Right(-1)     => done = true
        case Right(count)  =>
          var i = 0
          while (failure.isEmpty && i < count) {
            if (position == lineStart) startLine()
            if (chunk(i) == LineFeed) {
              if (position - lineStart > limits.maxRecordBytes) oversize += 1L
              lineStart = position + 1L
            }
            position += 1L
            i += 1
            if (failure.isEmpty && streamLimit >= 0L && position > streamLimit)
              failure = Some(
                SourceRefusal.of(
                  FramingFailed(
                    FramingReason.DecompressedLimitExceeded,
                    position,
                    s"the stream yields more than maxDecompressedBytes $streamLimit bytes"
                  )
                )
              )
          }
      }

    failure match {
      case Some(refusal)          => Left(refusal)
      case None if position == 0L =>
        Left(SourceRefusal(SourceRefusal.EmptyInput, 0L, "the input holds no bytes"))
      case None =>
        val unterminated = lineStart < position
        if (unterminated && position - lineStart > limits.maxRecordBytes) oversize += 1L
        val ends = starts.drop(1).toVector :+ position
        val ranges = starts.toVector.zip(ends).zip(counts.toVector).map { case ((s, e), n) =>
          JsonLinesRange(s, e - s, n)
        }
        Right(
          JsonLinesPlan(
            input.codec.offsetBasis,
            position,
            records,
            oversize,
            unterminated,
            ranges
          )
        )
    }
  }
}

/** Reads the lines of one planned range, front to back, and checks the range against the plan.
  *
  *   - The stream must be positioned at `streamOffset`. When the range starts after offset 0, the
  *     stream must start at or before `range.start - 1`, so that the byte before the range is read
  *     and must be an LF. A compressed stream starts at 0 and discards.
  *   - It yields every line whose first byte lies in the range, exactly once.
  *   - The stream ending inside the range, or a line count that differs from the plan, is a
  *     refusal: the input changed after planning.
  *
  * The only buffer of line bytes is `retained`, allocated once at `maxRecordBytes`. Bytes past it
  * are hashed and counted, not kept.
  */
final class JsonLinesLineReader(
    stream: InputStream,
    streamOffset: Long,
    range: JsonLinesRange,
    maxRecordBytes: Int,
    streamByteLimit: Long
) {
  require(streamOffset <= range.start, "the stream starts after the range")
  require(
    range.start == 0L || streamOffset < range.start,
    "a range after offset 0 needs the byte before it"
  )

  private val chunk = new Array[Byte](ChunkReader.ChunkBytes)
  private var chunkPosition = 0
  private var chunkEnd = 0
  private var position = streamOffset
  private var started = false
  private var finished = false
  private var yielded = 0L
  private val retained = new Array[Byte](maxRecordBytes)
  private val digest = MessageDigest.getInstance("SHA-256")

  /** The capacity of the line buffer. It never changes. */
  def lineBufferCapacity: Int = retained.length

  private def changed(at: Long, detail: String): SourceRefusal =
    SourceRefusal(SourceRefusal.InputChanged, at, detail)

  // The next byte, -1 at the end of the stream, or the refusal.
  private def nextByte(): Either[SourceRefusal, Int] =
    if (chunkPosition < chunkEnd) {
      val b = chunk(chunkPosition) & 0xff
      chunkPosition += 1
      position += 1L
      if (streamByteLimit >= 0L && position > streamByteLimit)
        Left(
          SourceRefusal.of(
            FramingFailed(
              FramingReason.DecompressedLimitExceeded,
              position,
              s"the stream yields more than maxDecompressedBytes $streamByteLimit bytes"
            )
          )
        )
      else Right(b)
    } else
      ChunkReader.read(stream, chunk, position) match {
        case Left(refusal) => Left(SourceRefusal.of(refusal))
        case Right(-1)     => Right(-1)
        case Right(count)  =>
          chunkPosition = 0
          chunkEnd = count
          nextByte()
      }

  private def start(): Either[SourceRefusal, Unit] = {
    var last = -1
    var result: Either[SourceRefusal, Unit] = null
    while (result == null && position < range.start)
      nextByte() match {
        case Left(refusal) => result = Left(refusal)
        case Right(-1)     =>
          result = Left(changed(position, "the input ended before the range start"))
        case Right(b) => last = b
      }
    started = true
    if (result != null) result
    else if (range.start > 0L && last != (JsonLinesPlanner.LineFeed & 0xff))
      Left(changed(range.start, "the range does not start after an LF"))
    else Right(())
  }

  private def finish(): Either[SourceRefusal, Option[FramedLine]] = {
    finished = true
    if (yielded == range.records) Right(None)
    else
      Left(
        changed(
          range.start,
          s"the range yielded $yielded lines, and the plan names ${range.records}"
        )
      )
  }

  /** The next line of the range, None at its end, or the refusal that ends the task. */
  def next(): Either[SourceRefusal, Option[FramedLine]] =
    if (finished) Right(None)
    else if (!started) start().flatMap(_ => next())
    else if (position >= range.end) finish()
    else {
      val offset = position
      var length = 0L
      digest.reset()
      var result: Either[SourceRefusal, Option[FramedLine]] = null
      def line(newline: Boolean): Option[FramedLine] = {
        yielded += 1L
        val kept = Math.min(length, retained.length.toLong).toInt
        Some(
          new FramedLine(
            offset,
            length,
            java.util.Arrays.copyOf(retained, kept),
            "sha256:" + IdHash.hex(digest.digest()),
            length > maxRecordBytes,
            newline
          )
        )
      }
      while (result == null)
        nextByte() match {
          case Left(refusal) =>
            finished = true
            result = Left(refusal)
          case Right(-1) =>
            if (position < range.end) {
              finished = true
              result = Left(changed(position, "the input ended inside a planned range"))
            } else result = Right(line(newline = false))
          case Right(b) if b == (JsonLinesPlanner.LineFeed & 0xff) =>
            result = Right(line(newline = true))
          case Right(b) =>
            digest.update(b.toByte)
            if (length < retained.length) retained(length.toInt) = b.toByte
            length += 1L
        }
      result
    }
}

/** A `JsonLinesPlan` as it travels in the job configuration, as Base64 JSON. */
object JsonLinesPlanCodec {

  def encode(plan: JsonLinesPlan): String = {
    val tree = Enc.obj(
      "offsetBasis" -> Enc.str(plan.offsetBasis.wire),
      "totalBytes" -> Enc.long(plan.totalBytes),
      "recordCount" -> Enc.long(plan.recordCount),
      "oversizeRecordCount" -> Enc.long(plan.oversizeRecordCount),
      "noFinalNewline" -> Enc.bool(plan.noFinalNewline),
      "ranges" -> Enc.array(plan.ranges)(r =>
        Enc.array(Vector(r.start, r.length, r.records))(Enc.long)
      )
    )
    Base64.getEncoder.encodeToString(WireJson.render(tree).getBytes(StandardCharsets.UTF_8))
  }

  private def fail(message: String): Nothing =
    throw new IllegalStateException("unreadable source plan in the job configuration: " + message)

  def decode(text: String): JsonLinesPlan = {
    val json = new String(Base64.getDecoder.decode(text), StandardCharsets.UTF_8)
    val fields = WireJson.parse(json) match {
      case Right(WireValue.WObject(values)) => values.toMap
      case other                            => fail(other.toString)
    }
    def long(name: String): Long = fields.get(name) match {
      case Some(WireValue.WNumber(value)) => value.toLong
      case other                          => fail(name + " is " + other)
    }
    val basis = fields.get("offsetBasis") match {
      case Some(WireValue.WString(value)) =>
        OffsetBasis.fromWire(value).getOrElse(fail("unknown basis"))
      case other => fail("offsetBasis is " + other)
    }
    val noFinalNewline = fields.get("noFinalNewline") match {
      case Some(WireValue.WBool(value)) => value
      case other                        => fail("noFinalNewline is " + other)
    }
    val ranges = fields.get("ranges") match {
      case Some(WireValue.WArray(items)) =>
        items.map {
          case WireValue.WArray(
                Vector(WireValue.WNumber(s), WireValue.WNumber(l), WireValue.WNumber(n))
              ) =>
            JsonLinesRange(s.toLong, l.toLong, n.toLong)
          case other => fail("range is " + other)
        }
      case other => fail("ranges is " + other)
    }
    JsonLinesPlan(
      basis,
      long("totalBytes"),
      long("recordCount"),
      long("oversizeRecordCount"),
      noFinalNewline,
      ranges
    )
  }
}

/** Input format of J02. Key: the line's offset, on the plan's offset basis. Value: a
  * [[FramedLine]].
  *
  * `getSplits` runs [[JsonLinesPlanner]] once and stores the plan in the job configuration. The
  * driver makes that first call itself, before submission, so a refusal stops the run before a job
  * exists. Submission's own call reads the stored plan. A refusal surfaces as
  * [[SourcePlanningRefused]].
  */
class JsonLinesInputFormat extends InputFormat[LongWritable, FramedLine] {

  private def scan(conf: Configuration): JsonLinesPlan = {
    val path = new Path(SourceJobKeys.string(conf, SourceJobKeys.InputPath))
    val raw: InputStream = path.getFileSystem(conf).open(path)
    try
      DblpInput
        .open(path.getName, raw)
        .left
        .map(SourceRefusal.of)
        .flatMap(input =>
          JsonLinesPlanner.plan(
            input,
            SourceJobKeys.lineLimits(conf),
            SourceJobKeys.long(conf, SourceJobKeys.SplitBytes)
          )
        )
        .fold(refusal => throw new SourcePlanningRefused(refusal), identity)
    finally raw.close()
  }

  private def planOf(context: JobContext): JsonLinesPlan = {
    val conf = context.getConfiguration
    Option(conf.get(SourceJobKeys.Plan)) match {
      case Some(stored) => JsonLinesPlanCodec.decode(stored)
      case None         =>
        val plan = scan(conf)
        conf.set(SourceJobKeys.Plan, JsonLinesPlanCodec.encode(plan))
        plan
    }
  }

  override def getSplits(context: JobContext): java.util.List[InputSplit] = {
    val path = new Path(SourceJobKeys.string(context.getConfiguration, SourceJobKeys.InputPath))
    planOf(context).ranges
      .map(range => new FileSplit(path, range.start, range.length, Array.empty[String]): InputSplit)
      .asJava
  }

  override def createRecordReader(
      split: InputSplit,
      context: TaskAttemptContext
  ): RecordReader[LongWritable, FramedLine] = new JsonLinesRecordReader
}

object JsonLinesInputFormat {

  /** The plan stored by the first `getSplits`, for the driver and the tasks. */
  def storedPlan(conf: Configuration): JsonLinesPlan =
    JsonLinesPlanCodec.decode(SourceJobKeys.string(conf, SourceJobKeys.Plan))
}

/** Yields the lines of one planned range. A refusal fails the task through a signal, which the
  * driver reports as a typed FAILED result.
  */
final class JsonLinesRecordReader extends RecordReader[LongWritable, FramedLine] {
  private var raw: org.apache.hadoop.fs.FSDataInputStream = null
  private var reader: JsonLinesLineReader = null
  private var attemptContext: TaskAttemptContext = null
  private val key = new LongWritable
  private var value: FramedLine = null
  private var range = JsonLinesRange(0L, 0L, 0L)

  private def refusal(found: SourceRefusal): RuntimeException =
    TaskSignal.raise(
      attemptContext.getConfiguration,
      attemptContext.getTaskAttemptID.toString,
      TaskSignal(
        TaskSignal.ReaderRefusal,
        found.code + " at offset " + found.offset + ": " + found.detail
      )
    )

  override def initialize(split: InputSplit, context: TaskAttemptContext): Unit = {
    attemptContext = context
    val conf = context.getConfiguration
    val fileSplit = split.asInstanceOf[FileSplit]
    val plan = JsonLinesInputFormat.storedPlan(conf)
    range = plan.ranges
      .find(_.start == fileSplit.getStart)
      .getOrElse(
        throw refusal(
          SourceRefusal(SourceRefusal.InputChanged, fileSplit.getStart, "the split is not planned")
        )
      )
    val limits = SourceJobKeys.lineLimits(conf)
    val path = fileSplit.getPath
    raw = path.getFileSystem(conf).open(path)
    val input =
      DblpInput.open(path.getName, raw).fold(r => throw refusal(SourceRefusal.of(r)), identity)
    val streamOffset =
      if (input.codec.splittable) {
        val from = Math.max(0L, range.start - 1L)
        raw.seek(from)
        from
      } else 0L
    val streamLimit = if (input.codec == InputCodec.Gzip) limits.maxDecompressedBytes else -1L
    reader =
      new JsonLinesLineReader(input.stream, streamOffset, range, limits.maxRecordBytes, streamLimit)
  }

  override def nextKeyValue(): Boolean =
    reader.next() match {
      case Left(found)       => throw refusal(found)
      case Right(None)       => false
      case Right(Some(line)) =>
        key.set(line.offset)
        value = line
        true
    }

  override def getCurrentKey: LongWritable = key
  override def getCurrentValue: FramedLine = value

  override def getProgress: Float =
    if (range.length <= 0L || value == null) 0f
    else Math.min(1f, (value.offset - range.start).toFloat / range.length.toFloat)

  override def close(): Unit = if (raw != null) raw.close()
}
