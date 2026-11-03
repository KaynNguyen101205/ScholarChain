package scholarchain.hadoop

import java.io.{ByteArrayInputStream, FilterInputStream, IOException, InputStream}

import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.*

// Plain and .gz input. Offsets on a compressed stream are decompressed offsets.
class CompressedInputSpec extends AnyFunSuite {

  private val xml = utf8(doc(inproceedings("a/1") + "\n" + inproceedings("a/2")))

  // Fails loudly if anything treats the stream as seekable.
  private final class NoSeek(in: InputStream) extends FilterInputStream(in) {
    override def markSupported(): Boolean = false
    override def mark(limit: Int): Unit = throw new AssertionError("mark on a stream")
    override def reset(): Unit = throw new AssertionError("reset on a stream")
  }

  private def gzipPlan(
      bytes: Array[Byte],
      framing: FramingLimits = limits,
      splitBytes: Long = 8L
  ): Either[RunRefusal, FramingPlan] =
    DblpInput
      .open("dblp.xml.gz", new NoSeek(new ByteArrayInputStream(bytes)))
      .flatMap(input => FramingPlanner.plan(input, framing, entityLimits, splitBytes, None))

  test("a plain input uses file offsets") {
    assertResult(OffsetBasis.FileByte)(planned(xml).offsetBasis)
    assert(InputCodec.Plain.splittable)
  }

  test("a .gz input gives one range whatever the split size, on decompressed offsets") {
    Vector(1L, 8L, 1024L, 1L << 30).foreach { size =>
      val plan = gzipPlan(gzip(xml), splitBytes = size).fold(r => fail(r.toString), identity)
      assertResult(OffsetBasis.DecompressedStream, size)(plan.offsetBasis)
      assertResult(1, size)(plan.ranges.size)
      assertResult(xml.length.toLong, size)(plan.totalBytes)
    }
  }

  test("a reader on a .gz stream starts at 0 and discards up to the range, without seeking") {
    val compressed = gzip(xml)
    val plan = gzipPlan(compressed).fold(r => fail(r.toString), identity)
    val input = DblpInput
      .open("dblp.xml.gz", new NoSeek(new ByteArrayInputStream(compressed)))
      .fold(r => fail(r.toString), identity)
    val reader = new FramedRecordReader(
      input.stream,
      0L,
      plan.header,
      plan.ranges.head,
      limits,
      input.streamByteLimit(limits)
    )
    val records = readAll(reader)
    assertResult(framed(xml).map(_.offset))(records.map(_.offset))
    assertResult(framed(xml).map(_.sha256))(records.map(_.sha256))
  }

  test("the offset basis reaches a reject") {
    val bytes = gzip(utf8(doc("<other/>")))
    val plan = gzipPlan(bytes).fold(r => fail(r.toString), identity)
    val context = contextFor(plan)
    val input = DblpInput
      .open("x.gz", new ByteArrayInputStream(bytes))
      .fold(r => fail(r.toString), identity)
    val reader =
      new FramedRecordReader(input.stream, 0L, plan.header, plan.ranges.head, limits, -1L)
    val Vector(record) = readAll(reader)
    new DblpRecordExtractor(context).extract(record) match {
      case RejectedRecord(reject, _) =>
        assertResult(OffsetBasis.DecompressedStream)(reject.offsetBasis)
        assertResult(7L)(reject.offset)
      case other => fail(other.toString)
    }
  }

  test("a suffix is matched without regard to case") {
    assertResult(Right(InputCodec.Gzip))(DblpInput.codecOf("DBLP.XML.GZ"))
    assertResult(Right(InputCodec.Plain))(DblpInput.codecOf("dblp.xml"))
  }

  test("UNSUPPORTED_COMPRESSION: any other codec") {
    Vector("a.bz2", "a.xml.zst", "a.xz", "a.lz4", "a.snappy", "a.deflate", "a.zip", "a.Z").foreach {
      name =>
        DblpInput.open(name, new ByteArrayInputStream(xml)) match {
          case Left(UnsupportedCompression(0L, _)) => ()
          case other                               => fail(name + " gave " + other)
        }
    }
  }

  test("UNSUPPORTED_COMPRESSION: a .gz name on bytes that are not gzip") {
    DblpInput.open("a.gz", new ByteArrayInputStream(xml)) match {
      case Left(UnsupportedCompression(0L, _)) => ()
      case other                               => fail(other.toString)
    }
  }

  private def assertTruncated(result: Either[RunRefusal, FramingPlan]): Unit =
    result match {
      case Left(FramingFailed(FramingReason.DocumentTruncated, _, _)) => ()
      case other => fail("not DOCUMENT_TRUNCATED: " + other)
    }

  test("DOCUMENT_TRUNCATED: a truncated gzip stream, at several cut points") {
    val large = utf8(doc((0 until 2000).map(i => inproceedings(s"k/$i")).mkString("\n")))
    val compressed = gzip(large)
    Vector(11, compressed.length / 3, compressed.length / 2, compressed.length - 1).foreach { cut =>
      assertTruncated(
        gzipPlan(compressed.take(cut), limits.copy(maxDecompressedBytes = 1L << 30))
      )
    }
  }

  test("DOCUMENT_TRUNCATED: an incomplete gzip header and an empty .gz file") {
    assertTruncated(gzipPlan(gzip(xml).take(4)))
    assertTruncated(gzipPlan(Array.empty))
  }

  test("DOCUMENT_TRUNCATED: a corrupt gzip stream is not silently accepted") {
    val compressed = gzip(xml)
    val corrupt = compressed.clone()
    // The stored CRC. The body inflates correctly, so only the trailer check can see this.
    corrupt(corrupt.length - 6) = (corrupt(corrupt.length - 6) ^ 0xff).toByte
    assertTruncated(gzipPlan(corrupt))
  }

  test("a failing stream is a typed result, not an exception") {
    val failing = new InputStream {
      private var left = 8
      override def read(): Int =
        if (left > 0) {
          left -= 1
          ' '.toInt
        } else throw new IOException("disk failure")
    }
    val result = FramingPlanner.plan(plainInput(failing), limits, entityLimits, 1024L, None)
    assertTruncated(result)
  }

  test("DECOMPRESSED_LIMIT_EXCEEDED: a stream above the limit, stopped at the limit") {
    val body = "<dblp>" + ("<a/>" * 1000) + "</dblp>"
    val framing = limits.copy(maxDecompressedBytes = 64L)
    gzipPlan(gzip(utf8(body)), framing) match {
      case Left(FramingFailed(FramingReason.DecompressedLimitExceeded, 64L, _)) => ()
      case other => fail(other.toString)
    }
  }

  test("a stream of exactly the limit passes") {
    val framing = limits.copy(maxDecompressedBytes = xml.length.toLong)
    assert(gzipPlan(gzip(xml), framing).isRight)
    val under = limits.copy(maxDecompressedBytes = xml.length.toLong - 1L)
    assert(gzipPlan(gzip(xml), under).isLeft)
  }

  test("maxDecompressedBytes does not apply to plain input") {
    val framing = limits.copy(maxDecompressedBytes = 8L)
    assert(planOf(xml, framing).isRight)
  }

  test("a reader applies the decompressed limit as well") {
    val plan = planned(xml)
    val reader = new FramedRecordReader(
      new ByteArrayInputStream(xml),
      0L,
      plan.header,
      plan.ranges.head,
      limits,
      plan.ranges.head.start + 4L
    )
    reader.next() match {
      case Left(FramingFailed(FramingReason.DecompressedLimitExceeded, _, _)) => ()
      case other => fail(other.toString)
    }
  }
}
