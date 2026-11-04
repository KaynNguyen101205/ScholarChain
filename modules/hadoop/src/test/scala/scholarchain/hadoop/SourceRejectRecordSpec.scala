package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{SourceType, ValidationError, WireJson, WireValue}

import DblpTestSupport.{runId, snapshot}

// source-reject-v1 (ruling D-R): its fields, its closed reason set, its strict decoding, and that
// reject-v1 is untouched.
class SourceRejectRecordSpec extends AnyFunSuite {

  private val hash = "sha256:" + "ab" * 32

  private def built(
      fieldPath: Option[String] = Some("authorships[0].author.id"),
      key: Option[String] = Some("https://openalex.org/W1"),
      excerpt: String = "{\"id\"",
      offset: Long = 7L
  ): Either[Vector[ValidationError], SourceRejectRecord] =
    SourceRejectRecord.create(
      SourceRejectReason.MalformedField,
      SourceJobNames.Normalize,
      SourceType.OpenAlex,
      snapshot,
      runId,
      OffsetBasis.FileByte,
      offset,
      40L,
      hash,
      excerpt,
      fieldPath,
      key
    )

  test("a line holds exactly reject-v1's fields in order, with fieldPath in place of tag") {
    val line = SourceRejectRecord.write(built().toOption.get)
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
        "fieldPath",
        "key"
      )
    )(names)
    assert(line.startsWith("""{"schemaVersion":"source-reject-v1","reason":"MALFORMED_FIELD","""))
  }

  test("a reject survives its codec, with and without its optional fields") {
    Vector(built(), built(None, None)).map(_.toOption.get).foreach { r =>
      assertResult(Right(r))(SourceRejectRecord.read(SourceRejectRecord.write(r)))
    }
  }

  test("exactly the 19 reasons of 08 §3, distinct, with bounded counter names") {
    assertResult(19)(SourceRejectReason.values.size)
    assertResult(19)(SourceRejectReason.values.map(_.wire).distinct.size)
    Vector("INVALID_AUTHOR_ID", "INVALID_INSTITUTION_ID", "INVALID_TOPIC_ID", "SCORE_MALFORMED")
      .foreach(w => assertResult(None)(SourceRejectReason.fromWire(w)))
    SourceRejectReason.values.foreach { r =>
      assert(SourceCounters.reject(r).name.length <= 64)
      assertResult(Some(r))(SourceRejectReason.fromWire(r.wire))
    }
  }

  test("an unknown version, reason or field is refused, and reject-v1 does not read it") {
    val line = SourceRejectRecord.write(built().toOption.get)
    Vector(
      line.replace("source-reject-v1", "source-reject-v2"),
      line.replace("MALFORMED_FIELD", "UNSUPPORTED_RECORD_TYPE"),
      line.replace("\"fieldPath\"", "\"tag\""),
      line.replace("""{"schemaVersion"""", """{"extra":1,"schemaVersion"""")
    ).foreach(text => assert(SourceRejectRecord.read(text).isLeft, text))
    assert(RejectRecord.read(line).isLeft, "reject-v1 refuses a source reject by its version")
  }

  test("validation refuses a bad field path, hash, count or excerpt") {
    assert(built(fieldPath = Some("a..b")).isLeft)
    assert(built(fieldPath = Some("")).isLeft)
    assert(built(offset = -1L).isLeft)
    assert(built(excerpt = "\uD800").isLeft)
    assert(built(excerpt = "x" * (SourceRejectRecord.MaxExcerptChars + 1)).isLeft)
    assert(built(key = Some("k" * 513)).isLeft)
  }
}
