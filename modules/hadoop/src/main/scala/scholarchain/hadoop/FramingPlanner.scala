package scholarchain.hadoop

import java.io.{EOFException, IOException, InputStream}
import java.util.Locale
import java.util.zip.ZipException

/** How an input's bytes are stored. */
enum InputCodec(val offsetBasis: OffsetBasis, val splittable: Boolean) {
  case Plain extends InputCodec(OffsetBasis.FileByte, true)

  /** One non-splittable stream, whatever the split size. Its offsets are decompressed offsets. */
  case Gzip extends InputCodec(OffsetBasis.DecompressedStream, false)
}

/** One opened input. `stream` is read once, front to back, for either codec. Nothing here seeks, so
  * nothing assumes that a compressed stream can seek.
  */
final class DblpInput private (val codec: InputCodec, val stream: InputStream) {

  /** The byte limit a scanner applies to this stream, or -1 for none. */
  def streamByteLimit(limits: FramingLimits): Long =
    if (codec == InputCodec.Gzip) limits.maxDecompressedBytes else -1L
}

object DblpInput {
  private val OtherCodecSuffixes: Vector[String] =
    Vector(
      ".bz2",
      ".zst",
      ".zstd",
      ".xz",
      ".lz",
      ".lz4",
      ".lzo",
      ".lzma",
      ".snappy",
      ".deflate",
      ".z",
      ".zip",
      ".7z",
      ".br"
    )

  /** The codec a file name selects. A name with no compression suffix is plain input. */
  def codecOf(fileName: String): Either[RunRefusal, InputCodec] = {
    val lower = fileName.toLowerCase(Locale.ROOT)
    if (lower.endsWith(".gz")) Right(InputCodec.Gzip)
    else if (OtherCodecSuffixes.exists(lower.endsWith))
      Left(UnsupportedCompression(0L, "only plain and .gz input are read"))
    else Right(InputCodec.Plain)
  }

  /** Wraps a raw stream positioned at offset 0 of the file. The caller keeps ownership of `raw`. */
  def open(fileName: String, raw: InputStream): Either[RunRefusal, DblpInput] =
    codecOf(fileName).flatMap {
      case InputCodec.Plain => Right(new DblpInput(InputCodec.Plain, raw))
      case InputCodec.Gzip  =>
        try Right(new DblpInput(InputCodec.Gzip, GzipMemberStream.open(raw)))
        catch {
          case _: ZipException =>
            Left(UnsupportedCompression(0L, "a .gz input that is not a gzip stream"))
          case _: EOFException =>
            Left(
              FramingFailed(FramingReason.DocumentTruncated, 0L, "the gzip header is incomplete")
            )
          case e: IOException => Left(ChunkReader.failure(e, 0L))
        }
    }
}

/** Reads a stream in fixed chunks, and turns any read failure into a typed result. A truncated gzip
  * stream raises EOFException, and a corrupt one raises ZipException. Either way content may be
  * missing, so both are `DOCUMENT_TRUNCATED`. A refusal the stream typed itself, such as
  * `TRAILING_COMPRESSED_BYTES`, keeps its own type and compressed offset.
  */
private object ChunkReader {
  final val ChunkBytes = 64 * 1024

  def failure(e: IOException, offset: Long): RunRefusal =
    e match {
      case typed: CompressedInputRefused => typed.refusal
      case _                             =>
        FramingFailed(
          FramingReason.DocumentTruncated,
          offset,
          "the input could not be read to its end: " + e.getClass.getSimpleName
        )
    }

  /** The number of bytes read, or -1 at the end of the stream. */
  def read(stream: InputStream, chunk: Array[Byte], offset: Long): Either[RunRefusal, Int] =
    try Right(stream.read(chunk, 0, chunk.length))
    catch { case e: IOException => Left(failure(e, offset)) }
}

/** The name and identifiers of a document's DOCTYPE. The identifiers are recorded for the manifest
  * and are never opened.
  */
final case class DoctypeIdentifiers(
    name: String,
    publicId: Option[String],
    systemId: Option[String]
)

/** What a run must know about a document before it reads any record.
  *
  * @param rootKey
  *   the root's raw name in the scanner's comparable form. A reader needs it to see the root close.
  */
final case class DocumentHeader(
    encoding: DocumentEncoding,
    declaredEncoding: Option[String],
    bomPresent: Boolean,
    rootName: Option[String],
    rootKey: String,
    rootOffset: Long,
    doctype: Option[DoctypeIdentifiers]
)

object DocumentHeader {
  private val Name = """([^ \t\r\n\[>"']+)"""
  private val Literal = """("[^"]*"|'[^']*')"""
  private val Space = """[ \t\r\n]+"""
  private val Head = (
    "(?s)^" + Space + Name + "(?:" + Space + "SYSTEM" + Space + Literal + "|" + Space + "PUBLIC" +
      Space + Literal + Space + Literal + ")?[ \\t\\r\\n]*$"
  ).r

  private def unquote(literal: String): Option[String] =
    Option(literal).map(s => s.substring(1, s.length - 1))

  /** Reads the header out of a complete prolog, and the internal subset as declarations. */
  def from(
      facts: PrologFacts
  ): Either[RunRefusal, (DocumentHeader, Option[DeclarationInput])] = {
    val charset = facts.encoding.charset
    val source = DeclarationSource.InternalSubset
    def bad(offset: Long) =
      Left(
        EntityTableRefused(
          EntityRefusal.MalformedDeclaration,
          source,
          offset,
          "a DOCTYPE this reader cannot read"
        )
      )
    val doctype: Either[RunRefusal, Option[DoctypeIdentifiers]] =
      if (facts.doctypeStart < 0L) Right(None)
      else {
        val headStart = facts.doctypeStart.toInt + "<!DOCTYPE".length
        val headEnd =
          if (facts.subsetStart >= 0L) facts.subsetStart.toInt - 1 else facts.doctypeEnd.toInt - 1
        EntityTable
          .decode(facts.bytes, headStart, headEnd, charset, source)
          .flatMap { head =>
            head.text match {
              case Head(name, system, publicId, publicSystem) =>
                Right(
                  Some(
                    DoctypeIdentifiers(
                      name,
                      unquote(publicId),
                      unquote(system).orElse(unquote(publicSystem))
                    )
                  )
                )
              case _ => bad(facts.doctypeStart)
            }
          }
      }
    val subset: Either[RunRefusal, Option[DeclarationInput]] =
      if (facts.subsetStart < 0L) Right(None)
      else
        EntityTable
          .decode(facts.bytes, facts.subsetStart.toInt, facts.subsetEnd.toInt, charset, source)
          .map(Some(_))
    for {
      identifiers <- doctype
      declarations <- subset
    } yield (
      DocumentHeader(
        facts.encoding,
        facts.declaredEncoding,
        facts.bomPresent,
        facts.rootNameBytes.map(bytes => new String(bytes, charset)),
        facts.rootKey,
        facts.rootOffset,
        identifiers
      ),
      declarations
    )
  }
}

/** A byte range of proven framing: `start` is the first byte of a top-level element. */
final case class RecordRange(start: Long, length: Long) {
  def end: Long = start + length
}

/** The result of one planning scan. Every range starts at a proven record boundary.
  *
  * @param totalBytes
  *   how many bytes the stream held, in its offset basis.
  * @param recordCount
  *   framed direct children of the root. The planner counts records, never rejects.
  * @param oversizeRecordCount
  *   records above `maxRecordBytes` whose close tag was found, so a reader can reject them safely.
  */
final case class FramingPlan(
    header: DocumentHeader,
    entityTable: EntityTable,
    offsetBasis: OffsetBasis,
    totalBytes: Long,
    recordCount: Long,
    oversizeRecordCount: Long,
    ranges: Vector[RecordRange]
)

/** The planning scan: one sequential pass over a whole input, in constant memory, before any job.
  * It never buffers record bytes, and any failure stops the run before a job exists.
  *
  * A target position `t`, a multiple of the split size, moves forward to the first top-level start
  * at or after `t`. So a record that straddles `t` stays with the range that holds its first byte,
  * and no reader ever synchronizes. A compressed input gives one range, whatever the split size.
  */
object FramingPlanner {

  /** @param declarations
    *   an optional local declarations file, as an explicit run parameter.
    */
  def plan(
      input: DblpInput,
      limits: FramingLimits,
      entityLimits: EntityLimits,
      splitBytes: Long,
      declarations: Option[DeclarationInput]
  ): Either[RunRefusal, FramingPlan] = {
    require(splitBytes > 0L, "splitBytes must be positive")
    val scanner = FramingScanner.forDocument(limits, input.streamByteLimit(limits))
    val chunk = new Array[Byte](ChunkReader.ChunkBytes)
    val starts = Vector.newBuilder[Long]
    var anyStart = false
    var nextTarget = if (input.codec.splittable) splitBytes else Long.MaxValue
    var records = 0L
    var oversize = 0L
    var header: Option[DocumentHeader] = None
    var table: EntityTable = EntityTable.empty
    var failure: Option[RunRefusal] = None
    var done = false

    def planRecord(start: Long): Unit = {
      records += 1L
      if (!anyStart || start >= nextTarget) starts += start
      anyStart = true
      if (start >= nextTarget) {
        val multiple = start / splitBytes + 1L
        nextTarget =
          if (multiple > Long.MaxValue / splitBytes) Long.MaxValue else multiple * splitBytes
      }
    }

    def rootOpened(): Unit =
      scanner.prologFacts.foreach { facts =>
        DocumentHeader.from(facts) match {
          case Left(refusal)                => failure = Some(refusal)
          case Right((documentHeader, sub)) =>
            header = Some(documentHeader)
            EntityTable.build(
              (sub.toVector ++ declarations.toVector),
              facts.encoding.charset,
              entityLimits
            ) match {
              case Left(refusal) => failure = Some(refusal)
              case Right(built)  => table = built
            }
        }
      }

    while (failure.isEmpty && !done)
      ChunkReader.read(input.stream, chunk, scanner.offset) match {
        case Left(refusal) => failure = Some(refusal)
        case Right(-1)     => done = true
        case Right(count)  =>
          var i = 0
          while (failure.isEmpty && i < count) {
            scanner.step(chunk(i)) match {
              case FramingSignal.RecordStart => planRecord(scanner.recordOffset)
              case FramingSignal.RecordEnd   =>
                if (scanner.offset - scanner.recordOffset > limits.maxRecordBytes) oversize += 1L
              case FramingSignal.RootOpened => rootOpened()
              case FramingSignal.Failed     => failure = scanner.refusal
              case _                        => ()
            }
            i += 1
          }
      }

    failure.orElse(scanner.finish()) match {
      case Some(refusal) => Left(refusal)
      case None          =>
        val total = scanner.offset
        val startOffsets = starts.result()
        val ends = startOffsets.drop(1) :+ total
        val ranges = startOffsets.zip(ends).map { case (s, e) => RecordRange(s, e - s) }
        header match {
          case Some(h) =>
            Right(
              FramingPlan(
                h,
                table,
                input.codec.offsetBasis,
                total,
                records,
                oversize,
                ranges
              )
            )
          case None =>
            Left(FramingFailed(FramingReason.NoRoot, total, "the scan ended with no root"))
        }
    }
  }
}

/** One framed record, as a reader delivers it. It holds at most `maxRecordBytes` of its bytes.
  *
  * @param offset
  *   the offset of the record's first byte, in the run's offset basis.
  * @param byteLength
  *   the record's full length.
  * @param tag
  *   the record's element name, unless the name is too long to keep.
  * @param retained
  *   the record, or its first `maxRecordBytes` bytes when `oversize` is true.
  * @param sha256
  *   `sha256:<64 hex>` of every byte of the record, including bytes not retained.
  */
final class FramedRecord(
    val offset: Long,
    val byteLength: Long,
    val tag: Option[String],
    val retained: Array[Byte],
    val sha256: String,
    val oversize: Boolean,
    val forbiddenDoctype: Boolean,
    val frameMismatch: Boolean
)

/** Reads the records of one proven range. It runs the planner's state machine from the range's
  * first byte, so it never searches for a boundary. The only buffer of record bytes is `retained`,
  * allocated once at `maxRecordBytes`. Bytes past it are hashed and counted, not kept.
  *
  * A record belongs to the range holding its first byte. The reader stops at the first record that
  * starts at or past the range's end. A refusal here means the input differs from what was planned.
  *
  * @param streamOffset
  *   the offset of the first byte `stream` yields. A compressed stream cannot seek, so it starts at
  *   0 and the reader discards up to the range's start.
  */
final class FramedRecordReader(
    stream: InputStream,
    streamOffset: Long,
    header: DocumentHeader,
    range: RecordRange,
    limits: FramingLimits,
    streamByteLimit: Long
) {
  require(streamOffset <= range.start, "the stream starts after the range")

  private val scanner =
    FramingScanner.forRootContent(limits, streamByteLimit, range.start, header.rootKey)
  private val chunk = new Array[Byte](ChunkReader.ChunkBytes)
  private var chunkPosition = 0
  private var chunkEnd = 0
  private var discarded = false
  private var finished = false

  private val retained = new Array[Byte](limits.maxRecordBytes)
  private var retainedLength = 0
  private var recordLength = 0L
  private val digest = java.security.MessageDigest.getInstance("SHA-256")

  /** The capacity of the record buffer. It never changes. */
  def recordBufferCapacity: Int = retained.length

  /** The most record bytes held at once so far. */
  def peakRetainedBytes: Int = peakRetained
  private var peakRetained = 0

  /** The largest number of bytes the state machine has held at once. */
  def peakScannerBytes: Long = scanner.peakHeldBytes

  private def beginRecord(): Unit = {
    retainedLength = 0
    recordLength = 0L
    digest.reset()
  }

  private def accept(byte: Byte): Unit = {
    digest.update(byte)
    if (retainedLength < retained.length) {
      retained(retainedLength) = byte
      retainedLength += 1
      if (retainedLength > peakRetained) peakRetained = retainedLength
    }
    recordLength += 1L
  }

  private def framedRecord(): FramedRecord =
    new FramedRecord(
      scanner.recordOffset,
      recordLength,
      scanner.recordTagBytes.map(bytes => new String(bytes, header.encoding.charset)),
      java.util.Arrays.copyOf(retained, retainedLength),
      "sha256:" + scholarchain.domain.IdHash.hex(digest.digest()),
      recordLength > limits.maxRecordBytes,
      scanner.forbiddenDoctype,
      scanner.frameMismatch
    )

  private def discardToStart(): Either[RunRefusal, Unit] = {
    var position = streamOffset
    var failure: Option[RunRefusal] = None
    while (failure.isEmpty && position < range.start)
      ChunkReader.read(stream, chunk, position) match {
        case Left(refusal) => failure = Some(refusal)
        case Right(-1)     =>
          failure = Some(
            FramingFailed(
              FramingReason.DocumentTruncated,
              position,
              "the input ended before the range start"
            )
          )
        case Right(count) =>
          val needed = range.start - position
          if (count > needed) {
            chunkPosition = needed.toInt
            chunkEnd = count
          }
          position += count.toLong
      }
    discarded = true
    failure.toLeft(())
  }

  /** The next record of the range, None at its end, or the refusal that ends the run. */
  def next(): Either[RunRefusal, Option[FramedRecord]] =
    if (finished) Right(None)
    else if (!discarded) discardToStart().flatMap(_ => next())
    else {
      var result: Either[RunRefusal, Option[FramedRecord]] = null
      while (result == null) {
        if (chunkPosition == chunkEnd) {
          ChunkReader.read(stream, chunk, scanner.offset) match {
            case Left(refusal) => result = Left(refusal)
            case Right(-1)     =>
              finished = true
              result = scanner.finish().toLeft(None)
            case Right(count) =>
              chunkPosition = 0
              chunkEnd = count
          }
        } else {
          val byte = chunk(chunkPosition)
          chunkPosition += 1
          scanner.step(byte) match {
            case FramingSignal.RecordStart =>
              if (scanner.recordOffset >= range.end) {
                finished = true
                result = Right(None)
              } else {
                beginRecord()
                accept('<'.toByte)
                accept(byte)
              }
            case FramingSignal.RecordEnd =>
              accept(byte)
              result = Right(Some(framedRecord()))
            case FramingSignal.Failed =>
              finished = true
              result = Left(
                scanner.refusal.getOrElse(
                  FramingFailed(FramingReason.DocumentTruncated, scanner.offset, "no reason held")
                )
              )
            case _ => if (scanner.insideRecord) accept(byte)
          }
        }
      }
      result
    }
}
