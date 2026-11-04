package scholarchain.hadoop

import java.io.ByteArrayInputStream

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.IdHash

import DblpTestSupport.{gzip, utf8, GeneratedStream}
import SourceTestSupport.*

// J02 framing (frozen design 04 §1): line-aligned planning, exactly-once ownership, over-length
// lines without silent skipping, byte-level cases, gzip, and reader checks against the plan. All
// inputs are SYNTHETIC.
class JsonLinesFramingSpec extends AnyFunSuite {

  private def offsets(lines: Vector[FramedLine]): Vector[Long] = lines.map(_.offset)

  private def texts(lines: Vector[FramedLine]): Vector[String] =
    lines.map(l => new String(l.retained, "UTF-8"))

  private val sample: Array[Byte] =
    utf8("{\"a\":1}\n\n  \r\n{\"bb\":22}\r\n{\"ccc\":333}\nlast line, no LF")

  test("every split size from 1 byte to past the end owns each line exactly once") {
    val whole = framed(sample)
    assertResult(6)(whole.size)
    (1L to sample.length.toLong + 2L).foreach { split =>
      val plan = planned(sample, splitBytes = split)
      assertResult(6L, s"split $split")(plan.recordCount)
      assertResult(plan.ranges.map(_.records).sum, s"split $split")(plan.recordCount)
      assertResult(sample.length.toLong)(plan.ranges.map(_.length).sum)
      plan.ranges.sliding(2).foreach {
        case Vector(a, b) => assertResult(a.end, s"split $split")(b.start)
        case _            => ()
      }
      val read = plan.ranges.flatMap(r =>
        readRange(sample, r).fold(e => fail(s"split $split: $e"), identity)
      )
      assertResult(offsets(whole), s"split $split")(offsets(read))
      assertResult(texts(whole), s"split $split")(texts(read))
      assertResult(whole.map(_.sha256), s"split $split")(read.map(_.sha256))
    }
  }

  test("a range always starts at a line start, after an LF") {
    val plan = planned(sample, splitBytes = 3L)
    plan.ranges
      .filter(_.start > 0L)
      .foreach(r => assertResult('\n'.toByte)(sample((r.start - 1).toInt)))
  }

  test("line bytes exclude the LF and keep a CR; the sha256 covers exactly those bytes") {
    val lines = framed(sample)
    assertResult("  \r")(texts(lines)(2))
    assertResult("{\"bb\":22}\r")(texts(lines)(3))
    lines.foreach { l =>
      assertResult("sha256:" + IdHash.hex(IdHash.sha256(l.retained)))(l.sha256)
      assertResult(l.retained.length.toLong)(l.byteLength)
    }
  }

  test("an empty line is a record, a trailing LF adds none, and a final line without LF counts") {
    val withLf = planned(utf8("a\n\nb\n"))
    assertResult(3L)(withLf.recordCount)
    assert(!withLf.noFinalNewline)
    val withoutLf = planned(utf8("a\n\nb"))
    assertResult(3L)(withoutLf.recordCount)
    assert(withoutLf.noFinalNewline)
    val lines = framed(utf8("a\n\nb"))
    assertResult(Vector(true, true, false))(lines.map(_.finalNewline))
    assertResult(Vector(0L, 2L, 3L))(offsets(lines))
  }

  test("only LF ends a line: a lone CR and U+2028 are ordinary bytes") {
    val plan = planned(utf8("a\rb c\n"))
    assertResult(1L)(plan.recordCount)
  }

  test("an empty input is refused as EMPTY_INPUT, plain or gzip") {
    assertResult(Left(SourceRefusal.EmptyInput))(planOf(Array.emptyByteArray).left.map(_.code))
    val gz = JsonLinesPlanner.plan(
      DblpInput
        .open("x.jsonl.gz", new ByteArrayInputStream(gzip(Array.emptyByteArray)))
        .toOption
        .get,
      lineLimits,
      1L << 30
    )
    assertResult(Left(SourceRefusal.EmptyInput))(gz.left.map(_.code))
  }

  test("an over-length line is counted and framed in full, never skipped") {
    val limits = lineLimits.copy(maxRecordBytes = 8)
    val bytes = utf8("short\n" + ("x" * 30) + "\nafter\n")
    val plan = planned(bytes, limits)
    assertResult(3L)(plan.recordCount)
    assertResult(1L)(plan.oversizeRecordCount)
    val lines = plan.ranges.flatMap(r => readRange(bytes, r, 8).toOption.get)
    assertResult(Vector(false, true, false))(lines.map(_.oversize))
    val long = lines(1)
    assertResult(30L)(long.byteLength)
    assertResult(8)(long.retained.length)
    assertResult(IdHash.textHash("x" * 30))(long.sha256)
    assertResult("after")(new String(lines(2).retained, "UTF-8"))
  }

  test("an over-length final line without LF is counted as oversize too") {
    val plan = planned(utf8("ok\n" + "y" * 20), lineLimits.copy(maxRecordBytes = 4))
    assertResult(1L)(plan.oversizeRecordCount)
    assert(plan.noFinalNewline)
  }

  test("the line buffer is allocated once at maxRecordBytes, whatever the line length") {
    val range = planned(utf8("x" * 100)).ranges.head
    val reader = new JsonLinesLineReader(
      new ByteArrayInputStream(utf8("x" * 100)),
      0L,
      range,
      16,
      -1L
    )
    assertResult(16)(reader.lineBufferCapacity)
    assert(reader.next().toOption.get.get.oversize)
  }

  test("maxRecords is a run refusal at planning, RECORD_LIMIT_EXCEEDED") {
    val refusal = planOf(utf8("a\nb\nc\n"), lineLimits.copy(maxRecords = 2L))
    assertResult(Left(SourceRefusal.RecordLimitExceeded))(refusal.left.map(_.code))
    assert(planOf(utf8("a\nb\n"), lineLimits.copy(maxRecords = 2L)).isRight)
  }

  test("maxSplits is a run refusal at planning, SPLIT_LIMIT_EXCEEDED") {
    val refusal = planOf(utf8("a\nb\nc\n"), lineLimits.copy(maxSplits = 2), splitBytes = 1L)
    assertResult(Left(SourceRefusal.SplitLimitExceeded))(refusal.left.map(_.code))
    assertResult(3)(planned(utf8("a\nb\nc\n"), lineLimits.copy(maxSplits = 3), 1L).ranges.size)
  }

  test("a .gz input is one range in decompressed offsets, with the same lines as plain") {
    val plainPlan = planned(sample, splitBytes = 2L)
    assert(plainPlan.ranges.size > 1)
    val gzInput = DblpInput.open("x.jsonl.gz", new ByteArrayInputStream(gzip(sample))).toOption.get
    val gzPlan = JsonLinesPlanner.plan(gzInput, lineLimits, 2L).toOption.get
    assertResult(1)(gzPlan.ranges.size)
    assertResult(OffsetBasis.DecompressedStream)(gzPlan.offsetBasis)
    assertResult(plainPlan.recordCount)(gzPlan.recordCount)
    val stream =
      DblpInput.open("x.jsonl.gz", new ByteArrayInputStream(gzip(sample))).toOption.get.stream
    val reader = new JsonLinesLineReader(stream, 0L, gzPlan.ranges.head, 1024, 1L << 20)
    var lines = Vector.empty[FramedLine]
    var done = false
    while (!done) reader.next() match {
      case Right(Some(l)) => lines = lines :+ l
      case Right(None)    => done = true
      case Left(r)        => fail(r.toString)
    }
    assertResult(offsets(framed(sample)))(offsets(lines))
  }

  test("concatenated gzip members are one stream; bytes after the last member are refused") {
    val two = gzip(utf8("a\n")) ++ gzip(utf8("b\n"))
    val ok = JsonLinesPlanner.plan(
      DblpInput.open("x.gz", new ByteArrayInputStream(two)).toOption.get,
      lineLimits,
      1L << 30
    )
    assertResult(Right(2L))(ok.map(_.recordCount))
    val trailing = gzip(utf8("a\n")) ++ utf8("junk")
    val refused = JsonLinesPlanner.plan(
      DblpInput.open("x.gz", new ByteArrayInputStream(trailing)).toOption.get,
      lineLimits,
      1L << 30
    )
    assertResult(Left("TRAILING_COMPRESSED_BYTES"))(refused.left.map(_.code))
  }

  test("a truncated gzip stream is refused as FRAMING_FAILED, DOCUMENT_TRUNCATED") {
    val whole = gzip(utf8("a\nb\n" * 50))
    val cut = whole.take(whole.length - 6)
    val refused = JsonLinesPlanner.plan(
      DblpInput.open("x.gz", new ByteArrayInputStream(cut)).toOption.get,
      lineLimits,
      1L << 30
    )
    assert(
      refused.left.exists(r =>
        r.code == "FRAMING_FAILED" && r.detail.startsWith("DOCUMENT_TRUNCATED")
      ),
      refused
    )
  }

  test("a .gz stream above maxDecompressedBytes is refused, DECOMPRESSED_LIMIT_EXCEEDED") {
    val refused = JsonLinesPlanner.plan(
      DblpInput.open("x.gz", new ByteArrayInputStream(gzip(utf8("a" * 100 + "\n")))).toOption.get,
      lineLimits.copy(maxDecompressedBytes = 50L),
      1L << 30
    )
    assert(refused.left.exists(_.detail.startsWith("DECOMPRESSED_LIMIT_EXCEEDED")), refused)
  }

  test("other compression suffixes are refused, as for DBLP") {
    assert(DblpInput.open("x.jsonl.bz2", new ByteArrayInputStream(Array[Byte](1))).isLeft)
  }

  test("the planning scan holds no line bytes: a generated 4 MiB line plans in constant memory") {
    val stream = new GeneratedStream(utf8("{"), 'x'.toByte, 4L * 1024 * 1024, utf8("}\n"))
    val plan = JsonLinesPlanner
      .plan(DblpInput.open("big.jsonl", stream).toOption.get, lineLimits, 1L << 30)
      .toOption
      .get
    assertResult(1L)(plan.recordCount)
    assertResult(1L)(plan.oversizeRecordCount)
  }

  test("a reader refuses a range that does not start after an LF") {
    val bytes = utf8("abc\ndef\n")
    val refused = readRange(bytes, JsonLinesRange(2L, 6L, 1L))
    assert(refused.left.exists(_.code == SourceRefusal.InputChanged), refused)
  }

  test("a reader refuses a range whose line count differs from the plan") {
    val bytes = utf8("abc\ndef\n")
    val range = planned(bytes).ranges.head.copy(records = 3L)
    assert(readRange(bytes, range).left.exists(_.code == SourceRefusal.InputChanged))
  }

  test("a reader refuses an input that ends inside a planned range") {
    val bytes = utf8("abc\ndef\n")
    val range = planned(bytes).ranges.head
    assert(readRange(bytes.take(5), range).left.exists(_.code == SourceRefusal.InputChanged))
  }

  test("the plan survives its job-configuration codec") {
    val plan = planned(sample, splitBytes = 4L)
    assertResult(plan)(JsonLinesPlanCodec.decode(JsonLinesPlanCodec.encode(plan)))
  }
}
