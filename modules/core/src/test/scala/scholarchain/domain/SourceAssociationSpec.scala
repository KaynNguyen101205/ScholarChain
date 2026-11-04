package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import Fixtures._
import Samples._
import scholarchain.domain.WireValue._

/** source-association-v1 (C3): golden bytes, strict decoding, the stable ID, typed direction, the
  * exact score text and the source index. Every value is synthetic. Shared test source: it runs in
  * core and core212.
  */
class SourceAssociationSpec extends AnyFunSuite {

  private val codec = SourceAssociation
  private val K = SourceAssociationKind

  private val fields = Vector(
    "schemaVersion",
    "associationId",
    "kind",
    "fromId",
    "toId",
    "sourcePath",
    "sourceIndex",
    "score",
    "provenance"
  )

  private val goldens: Vector[(String, SourceAssociation)] = Vector(
    "source-association" -> topicAssociation,
    "source-association-mention-institution" -> institutionAssociation
  )

  private def derive(
      kind: SourceAssociationKind,
      from: String,
      to: String,
      path: String,
      score: Option[String],
      prov: Provenance = oaProv
  ) = codec.derive(kind, from, to, path, score, prov)

  private def topic(path: String, score: Option[String]) =
    derive(K.WorkTopic, oaWorkId.value, oaTopicId.value, path, score)

  // ---- golden bytes and strict decoding ----------------------------------------------------------

  goldens.foreach { case (file, sample) =>
    test(file + ": the golden text equals the written sample, byte for byte") {
      assertResult(goldenText(file))(codec.write(sample))
    }

    test(file + ": the golden text decodes to the sample, and write is stable") {
      assertResult(Right(sample))(codec.read(goldenText(file)))
      assertResult(goldenText(file))(codec.write(ok(codec.read(goldenText(file)))))
    }

    test(file + ": the wire field names and their order are frozen") {
      assertResult(fields)(goldenObject(file).fields.map(_._1))
      assert(goldenText(file).startsWith("{\"schemaVersion\":\"source-association-v1\""))
    }

    test(file + ": an unknown key is rejected by name") {
      val result = codec.decode(adding(goldenObject(file), "confidence", WNumber("1")))
      assert(result.errs.exists(e => e.path == "confidence" && e.message == "unknown key"))
    }

    fields.filterNot(_ == "schemaVersion").foreach { key =>
      test(file + ": a missing '" + key + "' is rejected") {
        val result = codec.decode(without(goldenObject(file), key))
        assert(result.errs.exists(e => e.path == key && e.message.contains("missing")), key)
      }
    }

    test(file + ": the schema version is checked first and exactly") {
      Vector("source-association-v2", "source-identifier-assertion-v1", "topic-v1", "").foreach {
        v =>
          val doc =
            adding(replacing(goldenObject(file), "schemaVersion", WString(v)), "x", WNull)
          val errors = codec.decode(doc).errs
          assertResult(1)(errors.size)
          assertResult("schemaVersion")(errors.head.path)
      }
      assertResult(Vector("source-association-v1"))(codec.supportedSchemaVersions)
    }
  }

  test("truncated text and a non-object are failures, never exceptions") {
    val text = goldenText("source-association")
    (0 until text.length).foreach(n => assert(codec.read(text.substring(0, n)).isLeft, n))
    assert(codec.read("[]").isLeft)
    assert(codec.read("{\"kind\":\"WORK_TOPIC\",\"kind\":\"WORK_TOPIC\"}").isLeft)
  }

  test("the kind wire values are closed") {
    val doc = goldenObject("source-association")
    Vector("HAS_TOPIC", "AFFILIATED_WITH", "work_topic", "MENTION_RESEARCHER").foreach { k =>
      assert(codec.decode(replacing(doc, "kind", WString(k))).isLeft, k)
    }
  }

  // ---- the stable ID ----------------------------------------------------------------------------

  test("the association ID is recomputed, and a tampered ID is rejected with the expected value") {
    val doc = goldenObject("source-association")
    val errors = codec.decode(replacing(doc, "associationId", WString("sas1:" + "f" * 32))).errs
    assertResult(Vector("associationId"))(errors.map(_.path))
    assert(errors.head.message.contains(topicAssociation.associationId.value))
    assert(codec.decode(replacing(doc, "associationId", WString("sia1:" + "0" * 32))).isLeft)
  }

  test("the score is not an ID input; the path and the kind are") {
    val a = ok(topic("topics[0]", Some("1.0")))
    val b = ok(topic("topics[0]", Some("0.5")))
    val c = ok(topic("topics[0]", None))
    assertResult(a.associationId)(b.associationId)
    assertResult(a.associationId)(c.associationId)
    val otherPath = ok(topic("topics[1]", Some("1.0")))
    assert(otherPath.associationId != a.associationId)
    val primary = ok(
      derive(K.WorkPrimaryTopic, oaWorkId.value, oaTopicId.value, "topics[0]", Some("1.0"))
    )
    assert(primary.associationId != a.associationId)
  }

  // ---- direction and types ----------------------------------------------------------------------

  test("each kind fixes its direction and the types of both ends") {
    assertResult(SourceSubjectKind.Mention)(K.fromKind(K.MentionInstitution))
    assertResult(SourceSubjectKind.Institution)(K.toKind(K.MentionInstitution))
    Vector(K.WorkTopic, K.WorkPrimaryTopic).foreach { k =>
      assertResult(SourceSubjectKind.Work)(K.fromKind(k))
      assertResult(SourceSubjectKind.Topic)(K.toKind(k))
    }
    val p = "authorships[0].institutions[0]"
    assert(
      derive(K.MentionInstitution, oaWorkId.value, oaInstitutionId.value, p, None).errs
        .exists(_.path == "fromId")
    )
    assert(
      derive(K.MentionInstitution, oaMention.value, oaTopicId.value, p, None).errs
        .exists(_.path == "toId")
    )
    assert(derive(K.MentionInstitution, oaInstitutionId.value, oaMention.value, p, None).isLeft)
    assert(
      derive(K.WorkTopic, oaMention.value, oaTopicId.value, "topics[0]", None).errs
        .exists(_.path == "fromId")
    )
    assert(
      derive(K.WorkTopic, oaWorkId.value, oaInstitutionId.value, "topics[0]", None).errs
        .exists(_.path == "toId")
    )
  }

  test("a WORK end is the asserting record's work, and openalex: ends keep their letter") {
    assert(
      derive(K.WorkTopic, "openalex:W9000000002", oaTopicId.value, "topics[0]", None).errs
        .exists(e => e.path == "fromId" && e.message.contains(oaWorkId.value))
    )
    Vector("openalex:I9000000001", "openalex:W9000000001", "openalex:https://openalex.org/T1")
      .foreach { to =>
        assert(derive(K.WorkTopic, oaWorkId.value, to, "topics[0]", None).isLeft, to)
      }
    assert(
      derive(
        K.MentionInstitution,
        oaMention.value,
        "openalex:T9000000001",
        "authorships[0].institutions[0]",
        None
      ).isLeft
    )
    assert(
      derive(
        K.MentionInstitution,
        oaMention.value,
        "ror:synthetic-institution-1",
        "authorships[0].institutions[0]",
        None
      ).isRight
    )
  }

  // ---- score -----------------------------------------------------------------------------------

  test("ScoreText accepts exactly the JSON number grammar") {
    Vector(
      "0",
      "0.0",
      "1.0",
      "1",
      "-0.0",
      "0.524399995803833",
      "0.000699999975040555",
      "1e-05",
      "1E+2",
      "12.5e3",
      "-1",
      "9" * 64
    ).foreach(s => assert(ScoreText.problem(s).isEmpty, s))
    Vector(
      "",
      "+1",
      ".5",
      "01",
      "1.",
      "1e",
      "1e+",
      "-",
      "--1",
      "NaN",
      "Infinity",
      "-Infinity",
      " 1",
      "1 ",
      "0x1",
      "1,0",
      "\"1\"",
      "9" * 65,
      "１"
    ).foreach(s => assert(ScoreText.problem(s).isDefined, s))
    assert(ScoreText.problem(null).isDefined)
  }

  test("the score keeps its exact text through a round trip, as a JSON string") {
    Vector("0.0", "1.0", "1e-05", "-0.0", "0.000699999975040555", "0.524399995803833").foreach {
      s =>
        val a = ok(topic("topics[0]", Some(s)))
        val text = codec.write(a)
        assert(text.contains("\"score\":\"" + s + "\""), s)
        assertResult(Some(s))(ok(codec.read(text)).score)
    }
  }

  test(
    "a score is rejected when malformed, when a number on the wire, or for MENTION_INSTITUTION"
  ) {
    assert(topic("topics[0]", Some("0.5x")).errs.exists(_.path == "score"))
    val doc = goldenObject("source-association")
    assert(codec.decode(replacing(doc, "score", WNumber("1.0"))).isLeft)
    assert(
      derive(
        K.MentionInstitution,
        oaMention.value,
        oaInstitutionId.value,
        "authorships[0].institutions[0]",
        Some("1.0")
      ).errs
        .exists(_.path == "score")
    )
    assert(topic("primary_topic", None).isRight)
    assert(
      derive(K.WorkPrimaryTopic, oaWorkId.value, oaTopicId.value, "primary_topic", None).isRight
    )
  }

  // ---- source index ------------------------------------------------------------------------------

  test("sourceIndex is the index that ends the path, or null") {
    assertResult(Some(2))(ok(topic("topics[2]", None)).sourceIndex)
    val primary =
      ok(derive(K.WorkPrimaryTopic, oaWorkId.value, oaTopicId.value, "primary_topic", Some("0.0")))
    assertResult(None)(primary.sourceIndex)
    assert(codec.write(primary).contains("\"sourceIndex\":null"))
    val doc = goldenObject("source-association")
    Vector(WNumber("1"), WNull, WNumber("-1")).foreach { v =>
      assert(codec.decode(replacing(doc, "sourceIndex", v)).errs.exists(_.path == "sourceIndex"), v)
    }
    assert(codec.decode(replacing(doc, "sourceIndex", WString("0"))).isLeft)
  }

  test("a null argument is a Left, never an exception") {
    assert(codec.derive(null, oaWorkId.value, oaTopicId.value, "topics[0]", None, oaProv).isLeft)
    assert(codec.derive(K.WorkTopic, null, oaTopicId.value, "topics[0]", None, oaProv).isLeft)
    assert(
      codec.derive(K.WorkTopic, oaWorkId.value, oaTopicId.value, "topics[0]", null, oaProv).isLeft
    )
    assert(
      codec.derive(K.WorkTopic, oaWorkId.value, oaTopicId.value, "topics[0]", None, null).isLeft
    )
    assert(codec.create(null, null, null, null, null, null, null, null).isLeft)
    assert(StableIds.sourceAssociationId(oaSource, "topics[0]", null).isLeft)
  }

  test("provenance names exactly one dataset source record") {
    val second = ok(SourceRef.create(SourceType.OpenAlex, "synthetic-snapshot-1", "W9000000002"))
    assert(
      derive(
        K.WorkTopic,
        oaWorkId.value,
        oaTopicId.value,
        "topics[0]",
        None,
        provenance(sources = Vector(oaSource, second))
      ).isLeft
    )
    assert(
      derive(
        K.WorkTopic,
        oaWorkId.value,
        oaTopicId.value,
        "topics[0]",
        None,
        provenance(sources = Vector(), pointer = Some("pointer:x"))
      ).isLeft
    )
  }

  test("no wire field or kind suggests verification, identity, a match or a confidence") {
    val words =
      Vector("verif", "valid", "confirm", "match", "canonical", "identity", "confiden", "rank")
    (fields ++ K.values.map(_.wire)).foreach { n =>
      words.foreach(w => assert(!n.toLowerCase.contains(w), n))
    }
  }
}
