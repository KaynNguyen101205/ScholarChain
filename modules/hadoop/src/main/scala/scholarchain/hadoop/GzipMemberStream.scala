package scholarchain.hadoop

import java.io.{EOFException, IOException, InputStream}
import java.util.zip.{CRC32, DataFormatException, Inflater, ZipException}

/** A failure this stream types itself. A reader unwraps it into its refusal. */
final class CompressedInputRefused(val refusal: RunRefusal) extends IOException(refusal.toString)

/** Decompresses a gzip file member by member, under its own control, without
  * `java.util.zip.GZIPInputStream`.
  *
  * `GZIPInputStream` was measured to accept bytes after the last member without notice, and its
  * behavior at a member boundary depends on `available()`. This class parses every header and
  * trailer itself (RFC 1952), inflates with a raw `Inflater`, and counts compressed bytes exactly,
  * so it always knows where a member ends.
  *
  *   - The first member: a missing or bad magic is `UNSUPPORTED_COMPRESSION`, raised by `open`. An
  *     incomplete header is an EOFException, which a reader reports as `DOCUMENT_TRUNCATED`.
  *   - Any member: a deflate error, a CRC or ISIZE mismatch, or an EOF inside the data or the
  *     trailer is a ZipException or EOFException, also `DOCUMENT_TRUNCATED`.
  *   - After a complete member: the end of the file ends the stream. Any other byte must begin a
  *     complete, valid header, or the stream fails with `TRAILING_COMPRESSED_BYTES` at that byte's
  *     compressed offset. Concatenated valid members, empty ones included, are one stream.
  */
final class GzipMemberStream private (raw: InputStream) extends InputStream {
  import GzipMemberStream.*

  private val buffer = new Array[Byte](ChunkReader.ChunkBytes)
  private var position = 0
  private var limit = 0
  private var bufferStart = 0L
  private var rawEnded = false

  private val inflater = new Inflater(true)
  private val crc = new CRC32
  private var memberBytes = 0L
  private var state = State.Inflating
  private var failure: IOException = null

  /** The compressed offset of the next byte this stream has not consumed. */
  def compressedOffset: Long = bufferStart + position

  private def refill(): Boolean =
    if (rawEnded) false
    else {
      bufferStart += limit
      position = 0
      limit = 0
      val n = raw.read(buffer, 0, buffer.length)
      if (n <= 0) {
        rawEnded = n < 0
        if (n == 0) refill() else false
      } else {
        limit = n
        true
      }
    }

  /** The next compressed byte, or -1 at the end of the file. */
  private def nextByte(): Int =
    if (position < limit || refill()) {
      val b = buffer(position) & 0xff
      position += 1
      b
    } else -1

  private def required(what: String): Int = {
    val b = nextByte()
    if (b < 0) throw new EOFException("the gzip stream ended inside " + what)
    b
  }

  private def littleEndian(bytes: Int, what: String): Long = {
    var value = 0L
    var i = 0
    while (i < bytes) {
      value |= required(what).toLong << (8 * i)
      i += 1
    }
    value
  }

  /** Reads one header. True when it is complete and valid. The first byte has been read already. */
  private def header(first: Int): HeaderResult = {
    val headerCrc = new CRC32
    def take(): Int = {
      val b = nextByte()
      if (b >= 0) headerCrc.update(b)
      b
    }
    headerCrc.update(first)
    val second = take()
    if (first != 0x1f || (second >= 0 && second != 0x8b)) HeaderResult.NotGzip
    else if (second < 0) HeaderResult.Incomplete
    else {
      val method = take()
      val flags = take()
      if (method < 0 || flags < 0) HeaderResult.Incomplete
      else if (method != 8 || (flags & 0xe0) != 0) HeaderResult.Invalid
      else {
        var incomplete = (0 until 6).map(_ => take()).exists(_ < 0)
        if (!incomplete && (flags & FlagExtra) != 0) {
          val low = take()
          val high = take()
          if (low < 0 || high < 0) incomplete = true
          else {
            var remaining = low | (high << 8)
            while (!incomplete && remaining > 0) {
              incomplete = take() < 0
              remaining -= 1
            }
          }
        }
        def skipZeroTerminated(): Unit = {
          var b = take()
          while (b > 0) b = take()
          if (b < 0) incomplete = true
        }
        if (!incomplete && (flags & FlagName) != 0) skipZeroTerminated()
        if (!incomplete && (flags & FlagComment) != 0) skipZeroTerminated()
        if (incomplete) HeaderResult.Incomplete
        else if ((flags & FlagHeaderCrc) != 0) {
          val expected = (headerCrc.getValue & 0xffffL).toInt
          val low = nextByte()
          val high = nextByte()
          if (low < 0 || high < 0) HeaderResult.Incomplete
          else if ((low | (high << 8)) != expected) HeaderResult.Invalid
          else HeaderResult.Valid
        } else HeaderResult.Valid
      }
    }
  }

  private def startMember(): Unit = {
    inflater.reset()
    crc.reset()
    memberBytes = 0L
    state = State.Inflating
  }

  private def trailer(): Unit = {
    val storedCrc = littleEndian(4, "the gzip trailer")
    val storedSize = littleEndian(4, "the gzip trailer")
    if (storedCrc != crc.getValue) throw new ZipException("a gzip member's CRC does not match")
    if (storedSize != (memberBytes & 0xffffffffL))
      throw new ZipException("a gzip member's size does not match")
    state = State.Between
  }

  private def between(): Unit = {
    val start = compressedOffset
    val first = nextByte()
    if (first < 0) state = State.Ended
    else
      header(first) match {
        case HeaderResult.Valid => startMember()
        case _                  =>
          throw new CompressedInputRefused(
            TrailingCompressedBytes(
              start,
              "bytes after the last complete gzip member do not begin a valid member"
            )
          )
      }
  }

  private def inflate(into: Array[Byte], offset: Int, length: Int): Int = {
    if (inflater.needsInput) {
      if (position >= limit && !refill())
        throw new EOFException("the gzip stream ended inside a member")
      inflater.setInput(buffer, position, limit - position)
      position = limit
    }
    val n =
      try inflater.inflate(into, offset, length)
      catch { case e: DataFormatException => throw new ZipException("invalid deflate data") }
    if (n > 0) {
      crc.update(into, offset, n)
      memberBytes += n.toLong
    }
    if (inflater.finished) {
      // The inflater stopped inside the buffer. What it did not use is the trailer and beyond.
      position = limit - inflater.getRemaining
      state = State.Trailer
    } else if (n == 0 && inflater.needsDictionary)
      throw new ZipException("a gzip member needs a preset dictionary")
    n
  }

  override def read(into: Array[Byte], offset: Int, length: Int): Int =
    if (failure != null) throw failure
    else if (length == 0) 0
    else
      try {
        var result = -2
        while (result == -2) {
          state match {
            case State.Inflating =>
              val n = inflate(into, offset, length)
              if (n > 0) result = n
            case State.Trailer => trailer()
            case State.Between => between()
            case State.Ended   => result = -1
          }
        }
        result
      } catch {
        case e: IOException =>
          failure = e
          throw e
      }

  override def read(): Int = {
    val one = new Array[Byte](1)
    if (read(one, 0, 1) < 0) -1 else one(0) & 0xff
  }

  override def close(): Unit = {
    inflater.end()
    raw.close()
  }
}

object GzipMemberStream {
  private val FlagHeaderCrc = 0x02
  private val FlagExtra = 0x04
  private val FlagName = 0x08
  private val FlagComment = 0x10

  private enum State {
    case Inflating
    case Trailer
    case Between
    case Ended
  }

  private enum HeaderResult {
    case Valid
    case NotGzip
    case Invalid
    case Incomplete
  }

  /** Opens a stream at its first member. A file that is not gzip at all is a ZipException, and one
    * whose first header is cut short is an EOFException.
    */
  def open(raw: InputStream): GzipMemberStream = {
    val stream = new GzipMemberStream(raw)
    val first = stream.nextByte()
    if (first < 0) throw new EOFException("the gzip header is incomplete")
    stream.header(first) match {
      case HeaderResult.Valid      => stream.startMember()
      case HeaderResult.Incomplete => throw new EOFException("the gzip header is incomplete")
      case _                       => throw new ZipException("not a gzip stream")
    }
    stream
  }
}
