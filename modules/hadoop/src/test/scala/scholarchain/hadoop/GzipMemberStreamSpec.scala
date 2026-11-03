package scholarchain.hadoop

import java.io.{
  ByteArrayInputStream,
  ByteArrayOutputStream,
  EOFException,
  FilterInputStream,
  InputStream
}
import java.nio.charset.StandardCharsets
import java.util.zip.{CRC32, Deflater, ZipException}

import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.*

// Repair D1: the gzip member reader. Every byte of a .gz file is accounted for: it belongs to a
// complete, valid member, or the run is refused.
class GzipMemberStreamSpec extends AnyFunSuite {

  private val text = utf8(doc(inproceedings("g/1") + "\n" + inproceedings("g/2")))
  private val member = gzip(text)

  // Counts what the stream took from its source, so consumption is measured, not assumed.
  private final class Counting(in: InputStream) extends FilterInputStream(in) {
    var taken = 0L
    override def read(): Int = {
      val b = super.read()
      if (b >= 0) taken += 1L
      b
    }
    override def read(b: Array[Byte], off: Int, len: Int): Int = {
      val n = super.read(b, off, len)
      if (n > 0) taken += n.toLong
      n
    }
  }

  private def drain(stream: InputStream): Array[Byte] = {
    val out = new ByteArrayOutputStream
    val buffer = new Array[Byte](333)
    var n = stream.read(buffer)
    while (n >= 0) {
      out.write(buffer, 0, n)
      n = stream.read(buffer)
    }
    out.toByteArray
  }

  private def decompress(bytes: Array[Byte]): Array[Byte] =
    drain(GzipMemberStream.open(new ByteArrayInputStream(bytes)))

  private def trailing(bytes: Array[Byte]): TrailingCompressedBytes =
    intercept[CompressedInputRefused](decompress(bytes)).refusal match {
      case refusal: TrailingCompressedBytes => refusal
      case other                            => fail(other.toString)
    }

  private def deflateRaw(data: Array[Byte]): Array[Byte] = {
    val deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true)
    deflater.setInput(data)
    deflater.finish()
    val out = new ByteArrayOutputStream
    val buffer = new Array[Byte](1024)
    while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
    deflater.end()
    out.toByteArray
  }

  private def le(value: Long, bytes: Int): Array[Byte] =
    Array.tabulate(bytes)(i => ((value >> (8 * i)) & 0xff).toByte)

  // A member built by hand, so every optional header field and the header CRC can be exercised.
  private def handMember(
      data: Array[Byte],
      flags: Int,
      headerCrcDelta: Int = 0,
      crcDelta: Long = 0L,
      sizeDelta: Long = 0L
  ): Array[Byte] = {
    val head = new ByteArrayOutputStream
    head.write(Array[Byte](0x1f.toByte, 0x8b.toByte, 8, flags.toByte, 0, 0, 0, 0, 0, 3))
    if ((flags & 0x04) != 0) {
      head.write(le(3L, 2))
      head.write(Array[Byte](1, 2, 3))
    }
    if ((flags & 0x08) != 0) head.write(utf8("name.xml\u0000"))
    if ((flags & 0x10) != 0) head.write(utf8("a comment\u0000"))
    if ((flags & 0x02) != 0) {
      val crc = new CRC32
      crc.update(head.toByteArray)
      head.write(le(((crc.getValue & 0xffff) + headerCrcDelta) & 0xffff, 2))
    }
    val crc = new CRC32
    crc.update(data)
    head.toByteArray ++ deflateRaw(data) ++ le(crc.getValue + crcDelta, 4) ++
      le(data.length.toLong + sizeDelta, 4)
  }

  test("one member gives its bytes, and every compressed byte is consumed") {
    val source = new Counting(new ByteArrayInputStream(member))
    assertResult(text.toVector)(drain(GzipMemberStream.open(source)).toVector)
    assertResult(member.length.toLong)(source.taken)
  }

  test("concatenated members, an empty one and a whitespace one included, are one stream") {
    val cut = text.length / 2
    val bytes =
      gzip(text.take(cut)) ++ gzip(Array.emptyByteArray) ++ gzip(text.drop(cut)) ++ gzip(
        utf8("\n ")
      )
    assertResult((text ++ utf8("\n ")).toVector)(decompress(bytes).toVector)
  }

  test("a member read one byte at a time, across every buffer boundary, gives the same bytes") {
    val random = new java.util.Random(7L)
    val large = Array.fill[Byte](300000)((random.nextInt(26) + 'a').toByte)
    val bytes = gzip(large) ++ gzip(text)
    val stream = GzipMemberStream.open(new OneByteAtATime(bytes))
    assertResult((large ++ text).toVector)(drain(stream).toVector)
  }

  test("each optional header field, and a correct header CRC, are read") {
    val all = 0x02 | 0x04 | 0x08 | 0x10
    Vector(0x00, 0x04, 0x08, 0x10, 0x02, all).foreach { flags =>
      assertResult(text.toVector, flags)(decompress(handMember(text, flags)).toVector)
    }
    assertResult((text ++ text).toVector)(
      decompress(handMember(text, all) ++ handMember(text, 0x08)).toVector
    )
  }

  test("trailing bytes after a complete member are refused at their compressed offset") {
    Vector(
      Array[Byte]('G'.toByte),
      Array.fill[Byte](8)('G'.toByte),
      Array.fill[Byte](64)('G'.toByte),
      Array.fill[Byte](512)(0.toByte),
      Array[Byte](0x1f.toByte, 0x8b.toByte) ++ Array.fill[Byte](30)('J'.toByte),
      Array[Byte](0x1f.toByte),
      Array[Byte](0x1f.toByte, 0x8b.toByte, 8)
    ).foreach { trailer =>
      assertResult(member.length.toLong, trailer.length)(trailing(member ++ trailer).offset)
    }
  }

  test("the offset counts every earlier member") {
    val two = member ++ gzip(utf8("\n"))
    assertResult(two.length.toLong)(trailing(two ++ Array[Byte](0)).offset)
  }

  test("a later member whose header breaks a rule is trailing bytes, not a member") {
    val reserved = handMember(utf8("\n"), 0x20)
    val badHeaderCrc = handMember(utf8("\n"), 0x02, headerCrcDelta = 1)
    val badMethod = handMember(utf8("\n"), 0).updated(2, 7.toByte)
    Vector(reserved, badHeaderCrc, badMethod).foreach { later =>
      assertResult(member.length.toLong)(trailing(member ++ later).offset)
    }
  }

  test("a later member with a valid header and cut data is DOCUMENT_TRUNCATED, not trailing") {
    val next = gzip(text)
    intercept[EOFException](decompress(member ++ next.take(10)))
    intercept[EOFException](decompress(member ++ next.take(next.length - 3)))
  }

  test("a CRC or size mismatch in any member is a corrupt stream") {
    intercept[ZipException](decompress(handMember(text, 0, crcDelta = 1L)))
    intercept[ZipException](decompress(handMember(text, 0, sizeDelta = 1L)))
    intercept[ZipException](decompress(member ++ handMember(text, 0, crcDelta = 1L)))
  }

  test("a first member that is not gzip, or is cut in its header, is typed at open") {
    intercept[ZipException](GzipMemberStream.open(new ByteArrayInputStream(text)))
    intercept[ZipException](
      GzipMemberStream.open(new ByteArrayInputStream(handMember(text, 0x20)))
    )
    intercept[EOFException](GzipMemberStream.open(new ByteArrayInputStream(member.take(5))))
    intercept[EOFException](GzipMemberStream.open(new ByteArrayInputStream(Array.emptyByteArray)))
  }

  test("a failure repeats on every later read") {
    val stream = GzipMemberStream.open(new ByteArrayInputStream(member ++ Array[Byte](1)))
    intercept[CompressedInputRefused](drain(stream))
    intercept[CompressedInputRefused](stream.read())
  }

  private def gzipPlan(bytes: Array[Byte]): Either[RunRefusal, FramingPlan] =
    DblpInput
      .open("input.xml.gz", new ByteArrayInputStream(bytes))
      .flatMap(input => FramingPlanner.plan(input, limits, entityLimits, 1L << 30, None))

  test("the planning scan refuses trailing bytes, typed, with the compressed offset") {
    gzipPlan(member ++ Array[Byte]('G'.toByte)) match {
      case Left(TrailingCompressedBytes(offset, _)) => assertResult(member.length.toLong)(offset)
      case other                                    => fail(other.toString)
    }
    assert(gzipPlan(member ++ gzip(Array.emptyByteArray)).isRight)
  }

  test("the map-side reader refuses the same trailing bytes the planner refuses") {
    val plan = gzipPlan(member).fold(r => fail(r.toString), identity)
    val withTrailer = member ++ Array.fill[Byte](8)('G'.toByte)
    val input = DblpInput
      .open("input.xml.gz", new ByteArrayInputStream(withTrailer))
      .fold(r => fail(r.toString), identity)
    val reader = new FramedRecordReader(
      input.stream,
      0L,
      plan.header,
      plan.ranges.head,
      limits,
      input.streamByteLimit(limits)
    )
    var result: Either[RunRefusal, Option[FramedRecord]] = reader.next()
    var records = 0
    while (result.exists(_.isDefined)) {
      records += 1
      result = reader.next()
    }
    assertResult(2)(records)
    result match {
      case Left(TrailingCompressedBytes(offset, _)) => assertResult(member.length.toLong)(offset)
      case other                                    => fail(other.toString)
    }
  }

  test("a run is refused before any job, with the typed reason in its outcome file") {
    val root = PipelineTestSupport.freshRoot("gzip-trailing")
    val input = PipelineTestSupport.writeInput(root, "input.xml.gz", member ++ Array[Byte](0))
    val result = DblpPipeline.run(PipelineTestSupport.params(root, input))
    assertResult(RunOutcome.Refused)(result.outcome)
    assertResult(Some("TRAILING_COMPRESSED_BYTES"))(result.refusal.map(_.code))
    assertResult(Some(member.length.toLong))(result.refusal.map(_.offset))
    assertResult(Vector.empty)(result.jobs)
    val outcome = PipelineTestSupport.outcomeFile(result)
    assert(outcome.contains("\"refusalCode\":\"TRAILING_COMPRESSED_BYTES\""), outcome)
    assert(outcome.contains("\"refusalOffset\":" + member.length), outcome)
    assert(new String(text, StandardCharsets.UTF_8).nonEmpty)
  }
}
