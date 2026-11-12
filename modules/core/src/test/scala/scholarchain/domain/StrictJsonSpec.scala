package scholarchain.domain

import org.scalatest.funsuite.AnyFunSuite

import WireValue._

/** The strict RFC 8259 parser of llm-adjudication-v1 section 3 check 3 (domain note N4): the tree
  * it builds and the inputs it refuses. Shared test source: core and core212.
  */
class StrictJsonSpec extends AnyFunSuite {

  private def ok(t: String): WireValue = Fixtures.ok(StrictJson.parse(t))
  private def bad(t: String): Boolean = StrictJson.parse(t).isLeft

  test("the tree keeps member order, exact number text and decoded strings") {
    assertResult(
      WObject(
        Vector(
          "b" -> WNumber("-0.5e+3"),
          "a" -> WArray(Vector(WBool(true), WBool(false), WNull, WString("x\n\"/é"))),
          "c" -> WObject(Vector.empty)
        )
      )
    )(ok("{\"b\":-0.5e+3,\"a\":[true,false,null,\"x\\n\\\"\\/" + "\\" + "u00E9\"],\"c\":{}}"))
    assertResult(WString("😀"))(ok("\"" + "\\" + "uD83D" + "\\" + "uDE00\""))
    assertResult(WNumber("0"))(ok(" 0 "))
    assertResult(WArray(Vector.empty))(ok("[ ]"))
  }

  test(
    "refused: bare words, bad numbers, raw controls, lone surrogates, duplicates after decoding"
  ) {
    Vector(
      "NaN",
      "-Infinity",
      "tru",
      "truex",
      "01",
      "-",
      "1.",
      "1e",
      ".1",
      "+1",
      "\"a" + 0.toChar + "\"",
      "\"" + "\\" + "ud800\"",
      "\"" + "\\" + "udc00\"",
      "\"" + "\\" + "ud800x\"",
      "{\"a\":1,\"" + "\\" + "u0061\":2}",
      "{\"a\":1,}",
      "[1,]",
      "{\"a\" 1}",
      "{1:2}",
      "\"unterminated",
      "1 2",
      "﻿{}",
      "{} ",
      ""
    ).foreach(t => assert(bad(t), t))
    assert(StrictJson.parse(null).isLeft)
    assert(StrictJson.parse("\"\uD800\"").isLeft)
    assert(StrictJson.parseBytes(Array(0xc0.toByte, 0xaf.toByte)).isLeft)
  }

  test("deep nesting needs no recursion") {
    val n = 100000
    assert(StrictJson.parse(("[" * n) + ("]" * n)).isRight)
    assert(bad(("[" * n) + ("]" * (n - 1))))
  }
}
