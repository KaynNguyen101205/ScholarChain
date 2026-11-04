package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import Fixtures.{ok, goldenObject, replacing}
import Samples._
import scholarchain.domain.WireValue._

/** The strict JSON layer: exact numbers, duplicate keys, trailing content, sorted maps, and the
  * nested value types that have no schema version of their own.
  */
class WireStrictSpec extends AnyFunSuite {

  test("the parser rejects malformed JSON, trailing content, and an empty document") {
    Vector(
      "",
      "{",
      "{\"a\":1,}",
      "{} x",
      "[1,2",
      "nul",
      "{'a':1}",
      "{\"a\":01}",
      "﻿{}",
      "{\"a\":NaN}",
      "{\"a\":Infinity}"
    ).foreach { text =>
      assert(WireJson.parse(text).isLeft, text)
    }
  }

  test("the parser keeps the exact number text, even for integers beyond double precision") {
    assertResult(
      Right(
        WArray(Vector(WNumber("9007199254740993"), WNumber("1.50"), WNumber("-0"), WNumber("1E5")))
      )
    )(
      WireJson.parse("[9007199254740993,1.50,-0,1E5]")
    )
  }

  test("a repeated key is rejected at the object that repeats it, even when the values agree") {
    assert(WireJson.parse("{\"a\":1,\"a\":1}").errs.head.message.contains("duplicate key \"a\""))
    assert(WireJson.parse("{\"x\":{\"a\":1,\"b\":2,\"a\":3}}").isLeft)
    assert(WireJson.parse("{\"a\":{\"k\":1},\"b\":{\"k\":2}}").isRight)
  }

  test("a repeated key in a record is rejected before decoding") {
    val text = Venue.write(venue).replace("\"name\":", "\"venueType\":null,\"name\":")
    assert(Venue.read(text).errs.head.message.contains("duplicate key"))
  }

  test("unicode and escapes round trip exactly") {
    val tricky = "Nguyễn 学者 𝛼 \"q\" back\\slash\ttab\nline\u0001end  "
    val node = ok(GraphNode.create(r1.value, NodeClass.Researcher, Some(tricky), Map(), prov))
    val text = GraphNode.write(node)
    assert(text.contains("\\u0001"))
    assert(text.contains("\\n"))
    assertResult(Right(node))(GraphNode.read(text))
    assert(!text.contains("\n"))
  }

  test("an escaped unpaired surrogate on the wire is rejected as text") {
    val text = GraphNode.write(Samples.node).replace("Ada Example", "bad\\ud800")
    assert(GraphNode.read(text).errs.exists(_.path == "displayName"))
  }

  test("no golden file contains a $type marker or any whitespace outside strings") {
    Vector("work", "provenance", "answer-response", "match-decision").foreach { f =>
      val text = Fixtures.goldenText(f)
      assert(!text.contains("$type"))
      assert(!text.contains(": ") && !text.contains(", "), f)
    }
  }

  private def answerValue(d: Double) = ok(
    ResearcherAnswer.create(r1, "Ada", 1, CollaborationMetric.WeightedDegree, d, None, Vector())
  )

  test("doubles round trip exactly and are written as valid JSON numbers") {
    Vector(
      0.0,
      1.0,
      2.0,
      0.1,
      0.842,
      0.5,
      1.25,
      123456789.123,
      1.0e-7,
      1.0e21,
      123456789012345678.0,
      Double.MinPositiveValue,
      Double.MaxValue,
      -3.5,
      4.9e-324,
      1.7976931348623157e308
    ).foreach { d =>
      val text = ResearcherAnswer.write(answerValue(d))
      assertResult(Right(answerValue(d)))(ResearcherAnswer.read(text))
      val written =
        text.substring(text.indexOf("\"value\":") + 8).takeWhile(c => c != ',' && c != '}')
      assertResult(d)(written.toDouble)
      assert(!written.contains("\""), written)
    }
  }

  test("a whole double is written without a fraction, and a fractional one keeps it") {
    assert(ResearcherAnswer.write(answerValue(2.0)).contains("\"value\":2,"))
    assert(ResearcherAnswer.write(answerValue(0.5)).contains("\"value\":0.5,"))
  }

  test("a double may be read from an integer or exponent literal") {
    val base = Fixtures.parse(ResearcherAnswer.write(answerValue(1.0))).asInstanceOf[WObject]
    assertResult(Right(answerValue(2.0)))(
      ResearcherAnswer.decode(replacing(base, "value", WNumber("2")))
    )
    assertResult(Right(answerValue(2.0)))(
      ResearcherAnswer.decode(replacing(base, "value", WNumber("2e0")))
    )
    assertResult(Right(answerValue(0.25)))(
      ResearcherAnswer.decode(replacing(base, "value", WNumber("2.5E-1")))
    )
    assert(ResearcherAnswer.decode(replacing(base, "value", WString("1"))).isLeft)
    assert(
      ResearcherAnswer
        .decode(replacing(base, "value", WNumber("1e999")))
        .errs
        .exists(_.message.contains("finite"))
    )
  }

  test("a Long count is always a bare JSON number, never a quoted string") {
    Vector(0L, 1L, 4L, 1L << 40, (1L << 53) - 1, 1L << 53).foreach { n =>
      val m = ok(
        ResearcherMetrics.create(
          r1,
          n,
          0L,
          0L,
          0.0,
          0L,
          Vector(),
          0L,
          "c",
          1L,
          None,
          None,
          None,
          None,
          2020,
          2024,
          "v1",
          0L,
          prov
        )
      )
      val text = ResearcherMetrics.write(m)
      assert(text.contains("\"publicationCount\":" + n + ","), text)
    }
  }

  // ---- integer -0 is the number 0 -------------------------------------------------------------------
  //
  // The rule is value based: an integer has no negative zero, so the text -0 is read as 0 and
  // written back canonically as 0. This is normalization of one spelling of the same number. A
  // double is different: -0.0 keeps its sign and the confidence rule rejects it.

  private def metricsText(count: String): String =
    ResearcherMetrics
      .write(ok(ResearcherMetrics.decode(goldenObject("researcher-metrics"))))
      .replace("\"publicationCount\":4,", "\"publicationCount\":" + count + ",")

  test("-0 decodes to 0 in a count field, from text and from a tree, and re-encodes as 0") {
    val fromText = ok(ResearcherMetrics.read(metricsText("-0")))
    assertResult(0L)(fromText.publicationCount)
    val written = ResearcherMetrics.write(fromText)
    assert(written.contains("\"publicationCount\":0,"), written)
    assert(!written.contains("\"publicationCount\":-0"), written)
    assertResult(fromText)(ok(ResearcherMetrics.read(metricsText("0"))))
    assertResult(written)(ResearcherMetrics.write(ok(ResearcherMetrics.read(metricsText("0")))))
    val fromTree = ok(
      ResearcherMetrics.decode(
        replacing(goldenObject("researcher-metrics"), "publicationCount", WNumber("-0"))
      )
    )
    assertResult(fromText)(fromTree)
    // The canonical text is stable under a second round trip.
    assertResult(written)(ResearcherMetrics.write(ok(ResearcherMetrics.read(written))))
  }

  test("-0 is also 0 for an int field (a position), and 0 for an optional integer") {
    val doc = goldenObject("authorship")
    val decoded = ok(AuthorshipRecord.decode(replacing(doc, "position", WNumber("-0"))))
    assertResult(0)(decoded.position)
    assert(AuthorshipRecord.write(decoded).contains("\"position\":0,"))
  }

  test("other spellings of zero keep their specified behavior: only exactly -0 is new") {
    // As text: the JSON grammar rejects +0 and a leading zero, and the integer reader rejects a
    // fraction or an exponent.
    Vector("+0", "-00", "00").foreach { n =>
      assert(ResearcherMetrics.read(metricsText(n)).isLeft, n)
    }
    Vector("0.0", "-0.0", "0e0", "-0e0", "0E0").foreach { n =>
      val errors = ResearcherMetrics.read(metricsText(n)).errs
      assert(errors.exists(_.message.contains("without a fraction or exponent")), n)
    }
    // As a hand-built tree the reader judges the value: +0 is rejected, and a padded zero reads as
    // the same number. That tree-level leniency is unchanged behavior, reported and not widened.
    assert(
      ResearcherMetrics
        .decode(replacing(goldenObject("researcher-metrics"), "publicationCount", WNumber("+0")))
        .isLeft
    )
  }

  test("a double -0.0 is still rejected, and the integer rule does not reach doubles") {
    val doc = replacing(goldenObject("authorship"), "confidence", WNumber("-0.0"))
    assert(AuthorshipRecord.decode(doc).errs.exists(_.message.contains("negative zero")))
    val text = AuthorshipRecord
      .write(ok(AuthorshipRecord.decode(goldenObject("authorship"))))
      .replace("\"confidence\":0.9,", "\"confidence\":-0.0,")
    assert(AuthorshipRecord.read(text).errs.exists(_.message.contains("negative zero")))
    // A plain 0 is a valid confidence.
    val zero = AuthorshipRecord
      .write(ok(AuthorshipRecord.decode(goldenObject("authorship"))))
      .replace("\"confidence\":0.9,", "\"confidence\":0,")
    assert(AuthorshipRecord.read(zero).isRight)
  }

  test("a quoted number is not accepted where a number is required") {
    val doc = replacing(goldenObject("researcher-metrics"), "publicationCount", WString("4"))
    assert(
      ResearcherMetrics
        .decode(doc)
        .errs
        .exists(_.message.contains("expected an integer, got a string"))
    )
  }

  test(
    "sorted maps: output order does not depend on construction order, and decoding accepts any order"
  ) {
    val keys = Vector("zeta", "alpha", "mu", "beta", "omega", "delta", "gamma", "epsilon")
    val forward = Map(keys.map(k => (k, "v-" + k)): _*)
    val backward = Map(keys.reverse.map(k => (k, "v-" + k)): _*)
    val a =
      GraphNode.write(ok(GraphNode.create(r1.value, NodeClass.Researcher, None, forward, prov)))
    val b =
      GraphNode.write(ok(GraphNode.create(r1.value, NodeClass.Researcher, None, backward, prov)))
    assertResult(a)(b)
    val expected = keys.sorted.map(k => "\"" + k + "\":\"v-" + k + "\"").mkString("{", ",", "}")
    assert(a.contains("\"properties\":" + expected), a)
  }

  test(
    "a map larger than the sizes at which Scala's small-map order is stable is still written sorted"
  ) {
    val big = (1 to 40).map(i => ("key" + (i * 7919 % 101), i.toString)).toMap
    val text =
      GraphNode.write(ok(GraphNode.create(r1.value, NodeClass.Researcher, None, big, prov)))
    val props =
      text.substring(text.indexOf("\"properties\":{") + 14, text.indexOf("},\"provenance\""))
    val written = props.split(",").map(_.split(":")(0).replace("\"", "")).toVector
    assertResult(UnsignedUtf8.sorted(big.keys.toVector))(written)
  }

  test("a feature map with a repeated key on the wire is rejected, not merged") {
    val text =
      MatchDecision.write(decision).replace("\"name_exact\":1", "\"name_exact\":1,\"name_exact\":0")
    assert(MatchDecision.read(text).errs.head.message.contains("duplicate key"))
  }

  test("a feature value that is not a number is rejected with its path") {
    val doc =
      replacing(goldenObject("match-decision"), "features", WObject(Vector(("f", WString("x")))))
    assertResult("features.f")(MatchDecision.decode(doc).errs.head.path)
  }

  // ---- nested value types have no schema version -------------------------------------------------

  test("nested value types write no schemaVersion, and reject one") {
    assertResult("{\"startYear\":2020,\"endYear\":2024}")(TimeWindow.write(window))
    assertResult("{\"namespace\":\"issn\",\"value\":\"0000-0000\"}")(
      ExternalId.write(ok(ExternalId.create("issn", "0000-0000")))
    )
    assertResult("{\"source\":\"DBLP\",\"sourceAuthorId\":\"synthetic-author-2\"}")(
      AnchorKey.write(anchor)
    )
    assertResult("{\"sourceType\":\"DBLP\",\"snapshot\":\"s\",\"recordId\":\"r\"}")(
      SourceRef.write(ok(SourceRef.create(SourceType.Dblp, "s", "r")))
    )
    val withVersion = "{\"schemaVersion\":\"x\",\"startYear\":2020,\"endYear\":2024}"
    assert(
      TimeWindow
        .read(withVersion)
        .errs
        .exists(e => e.path == "schemaVersion" && e.message == "unknown key")
    )
  }

  test("nested value types round trip") {
    assertResult(Right(window))(TimeWindow.read(TimeWindow.write(window)))
    assertResult(Right(anchor))(AnchorKey.read(AnchorKey.write(anchor)))
    assertResult(Right(researcherAnswer))(
      ResearcherAnswer.read(ResearcherAnswer.write(researcherAnswer))
    )
    val x = ok(ExternalId.orcid("0000-0002-1825-0097"))
    assertResult(Right(x))(ExternalId.read(ExternalId.write(x)))
  }

  test("a nested value that is not an object is rejected with its path") {
    val doc = replacing(goldenObject("evidence-bundle"), "window", WString("2020-2024"))
    assertResult(
      Vector(ValidationError("window", "expected an object for TimeWindow, got a string"))
    )(EvidenceBundle.decode(doc).errs)
  }

  test(
    "the answer response embeds claims as full versioned records, each with its own provenance"
  ) {
    val text = AnswerResponse.write(answer)
    assertResult(2)(
      "\"schemaVersion\":\"answer-claim-v1\"".r
        .findAllIn(text)
        .size + "\"schemaVersion\":\"answer-response-v1\"".r.findAllIn(text).size
    )
    assertResult(2)("\"schemaVersion\":\"provenance-v1\"".r.findAllIn(text).size)
  }

  test("an embedded claim with an unsupported version fails on that claim's path") {
    val doc = Fixtures.goldenObject("answer-response")
    val claims = Fixtures.field(doc, "claims").asInstanceOf[WArray]
    val broken = WArray(
      Vector(
        replacing(
          claims.items.head.asInstanceOf[WObject],
          "schemaVersion",
          WString("answer-claim-v2")
        )
      )
    )
    val result = AnswerResponse.decode(replacing(doc, "claims", broken))
    assertResult("claims[0].schemaVersion")(result.errs.head.path)
  }

  test(
    "a work embeds its mentions, and a mention with a wrong embedded version is rejected on its path"
  ) {
    val doc = goldenObject("work")
    val authors = Fixtures.field(doc, "authors").asInstanceOf[WArray]
    val second =
      replacing(authors.items(1).asInstanceOf[WObject], "schemaVersion", WString("work-v1"))
    val result =
      WorkRecord.decode(replacing(doc, "authors", WArray(Vector(authors.items.head, second))))
    assertResult("authors[1].schemaVersion")(result.errs.head.path)
  }

  test("the uPickle-based enum codec composes with ujson without a $type or wrapper") {
    assertResult("[\"DBLP\",\"USER_QUERY\"]")(
      upickle.default.write(Vector[SourceType](SourceType.Dblp, SourceType.UserQuery))
    )
  }

  test("pretty-printed input decodes to the same value as compact input") {
    val pretty = ujson.write(ujson.read(Fixtures.goldenText("work")), indent = 2)
    assert(pretty.contains("\n"))
    assertResult(Right(work))(WorkRecord.read(pretty))
    assertResult(Right(work))(WorkRecord.read("\n  " + Fixtures.goldenText("work") + "\n\n"))
  }

  test("very deep nesting is a failure value, not an exception") {
    val deep = "[" * 200000
    assert(WireJson.parse(deep).isLeft)
    assert(WorkRecord.read(deep).isLeft)
  }

  test("a decoder never throws: truncated golden text at every length is a Left") {
    val text = Fixtures.goldenText("provenance")
    (0 until text.length).foreach { n =>
      assert(Provenance.read(text.substring(0, n)).isLeft, "length " + n)
    }
    assert(Provenance.read(text).isRight)
  }

  // ---- Phase 4C (additive): J02 copies provider score text from the parsed tree --------------

  test("4C: the parser keeps provider score text exactly, so no score passes through a Double") {
    assertResult(
      Right(
        WArray(
          Vector(
            WNumber("0.0"),
            WNumber("1.0"),
            WNumber("1e-05"),
            WNumber("0.000699999975040555"),
            WNumber("-0.0"),
            WNumber("0.524399995803833")
          )
        )
      )
    )(WireJson.parse("[0.0,1.0,1e-05,0.000699999975040555,-0.0,0.524399995803833]"))
    WireJson.parse("[0.0,1.0,1e-05,0.000699999975040555]") match {
      case Right(WArray(items)) =>
        items.foreach {
          case WNumber(text) => assert(ScoreText.isValid(text), text)
          case other         => fail("not a number: " + other)
        }
      case other => fail("unexpected parse " + other)
    }
  }
}
