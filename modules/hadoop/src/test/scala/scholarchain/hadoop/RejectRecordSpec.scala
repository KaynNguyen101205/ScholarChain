package scholarchain.hadoop

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.{IdHash, RunId, SourceType, ValidationError, WireJson, WireValue}

import DblpTestSupport.*

// reject-v1: its fields, its determinism, and that it holds no path.
class RejectRecordSpec extends AnyFunSuite {

  private val hash = "sha256:" + "ab" * 32

  private def built(
      excerpt: String = "<x",
      tag: Option[String] = Some("x"),
      key: Option[String] = Some("k/1"),
      sha256: String = hash,
      offset: Long = 12L
  ): Either[Vector[ValidationError], RejectRecord] =
    RejectRecord.create(
      RejectReason.MalformedXml,
      "DblpExtractJob",
      SourceType.Dblp,
      snapshot,
      runId,
      OffsetBasis.FileByte,
      offset,
      34L,
      sha256,
      excerpt,
      tag,
      key
    )

  private def firstReject(all: Vector[RecordOutcome]): RejectRecord =
    all.collectFirst { case RejectedRecord(reject, _) => reject }.get

  test("a line holds exactly the contract's fields, in order, with reject-v1 first") {
    val line = RejectRecord.write(built().toOption.get)
    val names = WireJson.parse(line) match {
      case Right(WireValue.WObject(fields)) => fields.map(_._1)
      case other                            => fail(other.toString)
    }
    assertResult(
      Vector(
        "schemaVersion",
        "reason",
        "job",
        "source",
        "snapshot",
        "runId",
        "offsetBasis",
        "offset",
        "byteLength",
        "sha256",
        "excerpt",
        "tag",
        "key"
      )
    )(names)
    assert(line.startsWith("""{"schemaVersion":"reject-v1","reason":"MALFORMED_XML","""), line)
  }

  test("a reject survives its own codec") {
    val value = built(tag = None, key = None).toOption.get
    assertResult(Right(value))(RejectRecord.read(RejectRecord.write(value)))
  }

  test("an unknown version, reason, basis or field is refused") {
    val line = RejectRecord.write(built().toOption.get)
    Vector(
      line.replace("reject-v1", "reject-v2"),
      line.replace("MALFORMED_XML", "WRONG"),
      line.replace("FILE_BYTE", "WRONG"),
      line.replace("""{"schemaVersion"""", """{"extra":1,"schemaVersion"""")
    ).foreach(text => assert(RejectRecord.read(text).isLeft, text))
  }

  test("validation refuses a bad hash, count or excerpt") {
    assert(built(sha256 = "sha256:zz").isLeft)
    assert(built(offset = -1L).isLeft)
    assert(built(excerpt = "x" * (RejectRecord.MaxExcerptChars + 1)).isLeft)
    assert(built(excerpt = "\uD800").isLeft)
    assert(built(key = Some("k" * 513)).isLeft)
    assert(built(tag = Some(" ")).isLeft)
    assert(built(excerpt = "").isRight)
  }

  test("each reject reason has one wire value, and the values are distinct") {
    assertResult(RejectReason.values.size)(RejectReason.values.map(_.wire).distinct.size)
    RejectReason.values.foreach { reason =>
      assertResult(Some(reason))(RejectReason.fromWire(reason.wire))
      assertResult("REJECT_" + reason.wire)(DblpCounters.reject(reason).name)
    }
  }

  test("a reject is deterministic: two runs of the same input write the same bytes") {
    val bytes = utf8(
      doc(
        Vector(
          """<article key="a/1"><title>T</title></article>""",
          "<mystery/>",
          """<inproceedings key="a/2"><title>a &amp;&nope;</title></inproceedings>""",
          """<inproceedings><title>T</title></inproceedings>""",
          """<inproceedings key="a/3"><title>T</wrong></inproceedings>"""
        ).mkString("\n")
      )
    )
    def lines() = outcomes(bytes).collect { case RejectedRecord(reject, _) =>
      RejectRecord.write(reject)
    }
    val first = lines()
    assertResult(5)(first.size)
    assertResult(first)(lines())
  }

  test("a reject differs across runs only in its run ID") {
    val bytes = utf8(doc("<mystery/>"))
    def line(run: RunId) = RejectRecord.write(firstReject(outcomes(bytes, run = run)))
    assertResult(line(runId).replace(runId.value, "RUN"))(
      line(otherRunId).replace(otherRunId.value, "RUN")
    )
  }

  test("a reject's fields come from the record") {
    val text = """<article key="a/1"><title>T</title></article>"""
    val all = outcomes(utf8("<dblp>" + text + "</dblp>"))
    val reject = firstReject(all)
    val tally = all.head.tally
    assertResult(RejectReason.UnsupportedRecordType)(reject.reason)
    assertResult("DblpExtractJob")(reject.job)
    assertResult(SourceType.Dblp)(reject.source)
    assertResult(snapshot)(reject.snapshot)
    assertResult(runId)(reject.runId)
    assertResult(OffsetBasis.FileByte)(reject.offsetBasis)
    assertResult(6L)(reject.offset)
    assertResult(text.length.toLong)(reject.byteLength)
    assertResult(IdHash.textHash(text))(reject.sha256)
    assertResult(text)(reject.excerpt)
    assertResult(Some("article"))(reject.tag)
    assertResult(Some("a/1"))(reject.key)
    assertResult(1L)(tally(DblpCounters.Input))
    assertResult(1L)(tally(DblpCounters.Rejected))
    assertResult(0L)(tally(DblpCounters.Accepted))
  }

  test("an excerpt is bounded, and a key too long to keep is left out") {
    val records = recordLimits.copy(maxRejectExcerptBytes = 8)
    val long = "k" * 600
    val reject = firstReject(outcomes(utf8(doc(s"""<mystery key="$long"/>""")), records = records))
    assertResult("<mystery")(reject.excerpt)
    assertResult(None)(reject.key)
  }

  test("an excerpt cut inside a character stays well formed and deterministic") {
    val bytes = utf8(doc("<éé/>"))
    def excerptAt(limit: Int): String =
      firstReject(
        outcomes(bytes, records = recordLimits.copy(maxRejectExcerptBytes = limit))
      ).excerpt
    assertResult("<é")(excerptAt(3))
    assertResult("<�")(excerptAt(2))
  }

  test("an excerpt is decoded in the document's encoding") {
    val xml = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><dblp><café/></dblp>"
    val reject = firstReject(outcomes(xml.getBytes(StandardCharsets.ISO_8859_1)))
    assertResult("<café/>")(reject.excerpt)
    assertResult(Some("café"))(reject.tag)
  }

  test("record limits refuse an excerpt above the format's bound") {
    assertThrows[IllegalArgumentException](
      recordLimits.copy(maxRejectExcerptBytes = RejectRecord.MaxExcerptChars + 1)
    )
  }
}
