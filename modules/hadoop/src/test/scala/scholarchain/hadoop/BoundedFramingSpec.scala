package scholarchain.hadoop

import java.io.ByteArrayInputStream
import java.security.MessageDigest

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.IdHash

import DblpTestSupport.*

// Oversize records, memory bounds and split planning. The large inputs are generated stream bytes:
// no array of that size exists, so a passing test could not have buffered the record.
class BoundedFramingSpec extends AnyFunSuite {

  private val small = limits.copy(maxRecordBytes = 1024, maxResyncBytes = 64L * 1024 * 1024)

  private def sha256Of(stream: GeneratedStream): String = {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = new Array[Byte](8192)
    var n = stream.read(buffer)
    while (n >= 0) {
      digest.update(buffer, 0, n)
      n = stream.read(buffer)
    }
    "sha256:" + IdHash.hex(digest.digest())
  }

  test("oversize with a proven close gives one flagged record, and the run continues") {
    val body = "x" * 2000
    val bytes = utf8(doc(inproceedings("a/1", body) + inproceedings("a/2")))
    val plan = planned(bytes, small)
    assertResult(1L)(plan.oversizeRecordCount)
    assertResult(2L)(plan.recordCount)
    val records = readRange(bytes, plan, plan.ranges.head, small)
    assertResult(Vector(true, false))(records.map(_.oversize))
    assertResult(1024)(records.head.retained.length)
    assert(records.head.byteLength > 2000L)
    assertResult(
      "sha256:" + IdHash.hex(IdHash.sha256(utf8(inproceedings("a/1", body))))
    )(records.head.sha256)
  }

  test("a record of exactly maxRecordBytes is not oversize, and one more byte is") {
    val framing = small.copy(maxRecordBytes = 16)
    val exact = "<a>" + ("x" * 9) + "</a>"
    assertResult(16)(exact.length)
    assertResult(Vector(false))(framed(utf8(doc(exact)), framing).map(_.oversize))
    assertResult(Vector(true))(
      framed(utf8(doc("<a>" + ("x" * 10) + "</a>")), framing).map(_.oversize)
    )
  }

  test("oversize without a proven close fails the run, in the planner and in the reader") {
    val framing = limits.copy(maxRecordBytes = 1024, maxResyncBytes = 2048L)
    val head = utf8("<dblp><inproceedings>")
    val planStream = new GeneratedStream(head, 'x'.toByte, 16L * 1024 * 1024, utf8(""))
    val refused =
      FramingPlanner.plan(plainInput(planStream), framing, entityLimits, 1L << 30, None)
    assertResult(
      FramingReason.ResyncLimitExceeded
    )(refused.left.toOption.collect { case FramingFailed(reason, _, _) => reason }.get)
    assertResult(6L + 3072L)(refused.left.toOption.get.offset)
    // The scan stopped at the limit: it read at most one chunk past it, not the whole input.
    assert(planStream.bytesRead <= 6L + 3072L + 64L * 1024, planStream.bytesRead)

    val header = planned(utf8("<dblp></dblp>")).header
    val readerStream = new GeneratedStream(head, 'x'.toByte, 16L * 1024 * 1024, utf8(""))
    val reader = new FramedRecordReader(
      readerStream,
      0L,
      header,
      RecordRange(6L, Long.MaxValue / 2),
      framing,
      -1L
    )
    assertResult(Some(FramingReason.ResyncLimitExceeded))(
      reader.next().left.toOption.collect { case FramingFailed(reason, _, _) => reason }
    )
  }

  test("no buffer grows past its limit on a record far larger than the limit") {
    val head = utf8("<dblp><inproceedings>")
    val tail = utf8("</inproceedings></dblp>")
    val filler = 16L * 1024 * 1024
    val plan = FramingPlanner
      .plan(
        plainInput(new GeneratedStream(head, 'x'.toByte, filler, tail)),
        small,
        entityLimits,
        1L << 30,
        None
      )
      .fold(r => fail(r.toString), identity)
    assertResult(1L)(plan.oversizeRecordCount)

    val stream = new GeneratedStream(head, 'x'.toByte, filler, tail)
    val reader =
      new FramedRecordReader(stream, 0L, plan.header, plan.ranges.head, small, -1L)
    val Vector(record) = readAll(reader)
    assertResult(1024)(reader.recordBufferCapacity)
    assertResult(1024)(reader.peakRetainedBytes)
    assertResult(1024)(record.retained.length)
    assert(reader.peakScannerBytes <= 64L, reader.peakScannerBytes)
    assertResult("inproceedings".length * 2 + 5 + filler)(record.byteLength)
    assert(record.byteLength > 16000L * small.maxRecordBytes)
    assert(stream.bytesRead >= record.byteLength)

    // The hash covers the bytes that were never retained.
    val recordBytes = new GeneratedStream(
      utf8("<inproceedings>"),
      'x'.toByte,
      filler,
      utf8("</inproceedings>")
    )
    assertResult(sha256Of(recordBytes))(record.sha256)
  }

  test("the planner's state machine holds no record bytes on an input far above every limit") {
    val framing = limits.copy(maxRecordBytes = 1024, maxResyncBytes = 64L * 1024 * 1024)
    val scanner = FramingScanner.forDocument(framing, -1L)
    val head = utf8("<dblp>")
    val body = new GeneratedStream(
      utf8("<inproceedings>"),
      'x'.toByte,
      8L * 1024 * 1024,
      utf8("</inproceedings></dblp>")
    )
    head.foreach(scanner.step)
    val buffer = new Array[Byte](8192)
    var n = body.read(buffer)
    while (n >= 0) {
      var i = 0
      while (i < n) {
        assert(scanner.step(buffer(i)) != FramingSignal.Failed)
        i += 1
      }
      n = body.read(buffer)
    }
    assertResult(None)(scanner.finish())
    assert(scanner.peakHeldBytes <= 64L, scanner.peakHeldBytes)
  }

  test("the name stack is bounded even when names and nesting are as long as allowed") {
    val framing = limits.copy(maxRecordBytes = 1024, maxResyncBytes = 1L << 30, maxXmlDepth = 8)
    val name = "n" * 100000
    val open = (0 until 7).map(i => s"<$name$i>").mkString
    val close = (6 to 0 by -1).map(i => s"</$name$i>").mkString
    val bytes = utf8(s"<dblp><r>$open$close</r></dblp>")
    val scanner = FramingScanner.forDocument(framing, -1L)
    bytes.foreach(b => assert(scanner.step(b) != FramingSignal.Failed))
    assertResult(None)(scanner.finish())
    assert(scanner.peakHeldBytes <= 8L * 400L, scanner.peakHeldBytes)
    assert(bytes.length > 700000)
  }

  test("the prolog buffer stops at maxPrologBytes on a larger prolog") {
    val framing = limits.copy(maxPrologBytes = 1024)
    val scanner = FramingScanner.forDocument(framing, -1L)
    val stream = new GeneratedStream(utf8("<!-- "), 'x'.toByte, 8L * 1024 * 1024, utf8("-->"))
    var signal = FramingSignal.Continue
    while (signal != FramingSignal.Failed) signal = scanner.step(stream.read().toByte)
    assertResult(1024L)(scanner.peakHeldBytes)
  }

  // ---- split planning ----------------------------------------------------------------------------

  private val corpus: Array[Byte] = {
    val records = (0 until 40).map { i =>
      val padding = "p" * (i * 7 % 53)
      inproceedings(
        s"split/$i",
        s"<title>T$i $padding <!-- <inproceedings> --></title>" +
          "<![CDATA[</inproceedings>]]>".take(if (i % 3 == 0) 100 else 0)
      )
    }
    utf8("<!-- head -->\n" + doc(records.mkString("\n")))
  }

  test("across a split-size matrix every record is read exactly once, by one range") {
    val whole = framed(corpus)
    assertResult(40)(whole.size)
    Vector(1L, 2L, 7L, 16L, 63L, 64L, 65L, 100L, 257L, 1024L, 4096L, 1L << 30).foreach { size =>
      val plan = planned(corpus, splitBytes = size)
      val perRange = plan.ranges.map(range => readRange(corpus, plan, range))
      val read = perRange.flatten
      assertResult(whole.map(_.offset), size)(read.map(_.offset))
      assertResult(whole.map(_.sha256), size)(read.map(_.sha256))
      assert(perRange.forall(_.nonEmpty), size)
    }
  }

  test("every range starts at a proven record start, and the ranges are contiguous") {
    Vector(1L, 16L, 100L, 1024L).foreach { size =>
      val plan = planned(corpus, splitBytes = size)
      val starts = framed(corpus).map(_.offset).toSet
      assert(plan.ranges.forall(range => starts(range.start)), size)
      plan.ranges.zip(plan.ranges.drop(1)).foreach { case (a, b) =>
        assertResult(b.start, size)(a.end)
      }
      assertResult(plan.totalBytes, size)(plan.ranges.last.end)
    }
  }

  test("a target position inside a record moves forward to the next record start") {
    val first = inproceedings("s/1", "<title>" + ("x" * 90) + "</title>")
    val second = inproceedings("s/2")
    val third = inproceedings("s/3")
    val xml = "<dblp>" + first + second + third + "</dblp>"
    val bytes = utf8(xml)
    val plan = planned(bytes, splitBytes = 50L)
    val secondOffset = 6L + first.length
    // Target 50 falls inside the first record. Its range keeps that record's first byte, and the
    // next range starts at the first top-level start at or after the target.
    assert(secondOffset > 50L)
    assertResult(6L)(plan.ranges(0).start)
    assertResult(secondOffset)(plan.ranges(1).start)
  }

  test("a target position on an exact record start splits there") {
    val first = inproceedings("s/1")
    val xml = "<dblp>" + first + inproceedings("s/2") + "</dblp>"
    val target = 6L + first.length
    val plan = planned(utf8(xml), splitBytes = target)
    assertResult(Vector(6L, target))(plan.ranges.map(_.start))
  }

  test("the planner and the reader agree on the record count, and the planner counts no reject") {
    val xml = doc(inproceedings("a/1") + """<article key="a/2"/>""" + "<other/>")
    val plan = planned(utf8(xml))
    assertResult(3L)(plan.recordCount)
    assertResult(3)(framed(utf8(xml)).size)
  }

  test("a reader stops at its range's end, and the next record is left to the next range") {
    val bytes = utf8(doc(inproceedings("a/1") + inproceedings("a/2")))
    val plan = planned(bytes, splitBytes = 16L)
    assertResult(2)(plan.ranges.size)
    assertResult(1)(readRange(bytes, plan, plan.ranges(0)).size)
    assertResult(1)(readRange(bytes, plan, plan.ranges(1)).size)
  }

  test("a reader given a stream that ends early reports truncation") {
    val bytes = utf8(doc(inproceedings("a/1") + inproceedings("a/2")))
    val plan = planned(bytes)
    val cut = bytes.take(bytes.length - 12)
    val reader = new FramedRecordReader(
      new ByteArrayInputStream(cut),
      0L,
      plan.header,
      plan.ranges.head,
      limits,
      -1L
    )
    assert(reader.next().isRight)
    val failure = reader.next()
    assertResult(Some(FramingReason.DocumentTruncated))(
      failure.left.toOption.collect { case FramingFailed(reason, _, _) => reason }
    )
  }

  test("a reader given a stream shorter than its range's start reports truncation") {
    val bytes = utf8(doc(inproceedings("a/1")))
    val plan = planned(bytes)
    val reader = new FramedRecordReader(
      new ByteArrayInputStream(bytes.take(3)),
      0L,
      plan.header,
      plan.ranges.head,
      limits,
      -1L
    )
    assert(reader.next().isLeft)
  }

  test("framing limits refuse nonsense values") {
    assertThrows[IllegalArgumentException](limits.copy(maxRecordBytes = 0))
    assertThrows[IllegalArgumentException](limits.copy(maxXmlDepth = 0))
    assertThrows[IllegalArgumentException](limits.copy(maxResyncBytes = -1L))
    assertThrows[ArithmeticException](limits.copy(maxResyncBytes = Long.MaxValue))
  }

  test("the design's bounds are the values the frozen design states") {
    val mib = 1024 * 1024
    assertResult(64L * mib)(IngestBounds.framing.maxDecompressedBytes)
    assertResult(1 * mib)(IngestBounds.framing.maxRecordBytes)
    assertResult(4L * mib)(IngestBounds.framing.maxResyncBytes)
    assertResult(1 * mib)(IngestBounds.framing.maxPrologBytes)
    assertResult(32)(IngestBounds.framing.maxXmlDepth)
    assertResult(4096)(IngestBounds.entities.maxEntityCount)
    assertResult(16)(IngestBounds.entities.maxEntityValueCodePoints)
    assertResult(10000)(IngestBounds.records.maxEntityRefsPerRecord)
  }
}
