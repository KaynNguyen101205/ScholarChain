package scholarchain.matching

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._

/** llm-adjudication-v1 (DRAFT 8cb4affa...0c50) section 3: the strict output validator, every code,
  * the check order, the strict-JSON cases of check 3 (domain note N4), the escape and BOM cases,
  * and the rag-engineer examples under prompts/adjudication/llm-adjudication-v1/examples/ copied
  * here as SYNTHETIC cross-check input (rag owns the originals; the cross-check fixture set of
  * section 3 is test-engineer's). Shared test source: core and core212.
  */
class LlmOutputValidatorSpec extends AnyFunSuite {

  private val work = AdjudicationRequestEcho(
    "SYN-CAND-0001",
    "SYN-WORK-L-0001",
    "SYN-WORK-R-0001",
    DecisionSubjectKind.WorkWork
  )
  private val mentionReq = AdjudicationRequestEcho(
    "SYN-CAND-0002",
    "SYN-MENT-L-0002",
    "SYN-MENT-R-0002",
    DecisionSubjectKind.MentionMention
  )

  private def utf8(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)

  private def codeOf(raw: Array[Byte], req: AdjudicationRequestEcho = work): String =
    LlmOutputValidator.validate(raw, req) match {
      case Right(r) => r.code.wire
      case Left(e)  => fail("caller error: " + e)
    }

  private def code(text: String, req: AdjudicationRequestEcho = work): String =
    codeOf(utf8(text), req)

  private def out(
      verdict: String = "\"ABSTAIN\"",
      reasons: String = "[]",
      cid: String = "\"SYN-CAND-0001\"",
      left: String = "\"SYN-WORK-L-0001\"",
      right: String = "\"SYN-WORK-R-0001\"",
      schema: String = "\"llm-adjudication-output-v1\""
  ): String =
    "{\"schemaVersion\":" + schema + ",\"candidateId\":" + cid + ",\"leftId\":" + left +
      ",\"rightId\":" + right + ",\"verdict\":" + verdict + ",\"reasons\":" + reasons + "}"

  test("a valid output yields the typed output, reasons in the received order") {
    LlmOutputValidator.validate(
      utf8(out("\"REJECT\"", "[\"YEAR_DISAGREES\",\"TITLE_DISAGREES\"]")),
      work
    ) match {
      case Right(LlmValidationResult.Valid(o)) =>
        assertResult(AdjudicationVerdict.Reject)(o.verdict)
        assertResult(
          Vector(AdjudicationReason.YearDisagrees, AdjudicationReason.TitleDisagrees)
        )(o.reasons)
        assertResult("SYN-CAND-0001")(o.candidateId)
      case other => fail("expected VALID, got " + other)
    }
  }

  // ---- check 1 and 2 -------------------------------------------------------------------------

  test("check 1 OUTPUT_TOO_LARGE counts every byte, whitespace included, before decoding") {
    val base = out()
    val pad = 4096 - base.length
    assertResult("VALID")(code(base + (" " * pad)))
    assertResult("OUTPUT_TOO_LARGE")(code(base + (" " * (pad + 1))))
    // Too large wins over invalid UTF-8 and over not-JSON.
    assertResult("OUTPUT_TOO_LARGE")(codeOf(Array.fill[Byte](4097)(0xff.toByte)))
  }

  test("check 2 NOT_UTF8: malformed bytes, overlong forms, encoded surrogates, raw BOM anywhere") {
    def hex(h: String): Array[Byte] = Fixtures.bytes(h)
    assertResult("NOT_UTF8")(codeOf(hex("7b22736368656d6156657273696f6e223a22ff227d")))
    assertResult("NOT_UTF8")(codeOf(utf8("{\"a\":\"") ++ hex("c0af") ++ utf8("\"}")))
    assertResult("NOT_UTF8")(codeOf(utf8("{\"a\":\"") ++ hex("eda080") ++ utf8("\"}")))
    assertResult("NOT_UTF8")(codeOf(utf8("{\"a\":\"") ++ hex("f4908080") ++ utf8("\"}")))
    assertResult("NOT_UTF8")(codeOf(utf8("{\"a\":\"") ++ hex("e282") ++ utf8("\"}")))
    val bom = hex("efbbbf")
    assertResult("NOT_UTF8")(codeOf(bom ++ utf8(out())))
    assertResult("NOT_UTF8")(codeOf(utf8(out()) ++ bom))
    // A BOM inside a string value is still NOT_UTF8 (F8).
    val withBomInString =
      utf8("{\"schemaVersion\":\"llm-adjudication-output-v1\",\"candidateId\":\"SYN-CAND-0001") ++
        bom ++ utf8(out().substring(out().indexOf("\",\"leftId\"")))
    assertResult("NOT_UTF8")(codeOf(withBomInString))
  }

  test("an escaped BOM (six ASCII characters) is not check 2: it fails the member it lands in") {
    val escaped = "SYN-CAND-0001" + "\\" + "uFEFF"
    assertResult("ID_ECHO_MISMATCH")(code(out(cid = "\"" + escaped + "\"")))
    // Before the object it is not whitespace: NOT_JSON.
    assertResult("NOT_JSON")(code(" " + out()))
  }

  // ---- check 3 (N4) ----------------------------------------------------------------------------

  test("check 3 NOT_JSON: the rag raw cases and the N4 cases") {
    val notJson = Vector(
      out().replace("\"verdict\":\"ABSTAIN\"", "\"verdict\":\"REJECT\",\"verdict\":\"ACCEPT\""),
      out() + " The records match.",
      "```json\n" + out() + "\n```",
      "[" + out() + "]",
      out(cid = "\"SYN-CAND-0001" + "\\" + "ud800\""),
      out(verdict = "NaN"),
      out(verdict = "Infinity"),
      out(verdict = "-Infinity"),
      out(verdict = "nan"),
      out(verdict = "True"),
      out(verdict = "nul"),
      out() + out(),
      out() + " ",
      out() + " ",
      "\"just a string\"",
      "null",
      "",
      "   ",
      out().dropRight(1),
      out().replace("\"reasons\":[]", "\"reasons\":[],"),
      out().replace("\"reasons\":[]", "\"reasons\":[1,]"),
      out().replace("{", "{/* c */"),
      out().replace("\"ABSTAIN\"", "'ABSTAIN'"),
      out().replace("\"reasons\":[]", "\"reasons\":[01]"),
      out().replace("\"reasons\":[]", "\"reasons\":[1.]"),
      out().replace("\"reasons\":[]", "\"reasons\":[+1]"),
      out().replace("\"reasons\":[]", "\"reasons\":[.5]"),
      out().replace("\"reasons\":[]", "\"reasons\":[1e]"),
      out().replace("SYN-CAND-0001", "SYN-CAND" + 1.toChar + "0001"),
      out().replace("SYN-CAND-0001", "SYN-CAND\t0001"),
      out().replace("SYN-CAND-0001", "SYN-CAND" + "\\" + "x0001"),
      out().replace("SYN-CAND-0001", "SYN" + "\\" + "udc00"),
      out().replace("SYN-CAND-0001", "SYN" + "\\" + "ud800" + "\\" + "u0041"),
      out().replace("SYN-CAND-0001", "SYN" + "\\" + "u12"),
      // duplicate names compared after decoding
      out()
        .replace("\"leftId\"", "\"lef" + "\\" + "u0074Id\"")
        .replace(
          ",\"reasons\":[]",
          ",\"reasons\":[],\"leftId\":\"x\""
        ),
      out().replace("{", "{\"a\":{\"k\":1,\"" + "\\" + "u006b\":2},")
    )
    notJson.zipWithIndex.foreach { case (t, i) => assertResult("NOT_JSON", "case " + i)(code(t)) }
  }

  test("check 3 accepts the four whitespace bytes around and between tokens") {
    assertResult("VALID")(code(out() + "\n"))
    assertResult("VALID")(code(" \t\r\n" + out() + " \t\r\n"))
    assertResult("VALID")(code(out().replace(":", " :\t").replace(",", " ,\n")))
    // A deep but well-formed value is JSON; it fails later checks, never the parser's stack.
    val deep = ("[" * 1500) + ("]" * 1500)
    assertResult("TYPE")(code(out(reasons = deep)))
    assertResult("MEMBER_SET")(code("{\"x\":" + ("[" * 2000) + ("]" * 2000) + "}"))
  }

  test("escaped echoes are decoded before comparison (F5); a valid surrogate pair is accepted") {
    assertResult("VALID")(code(out(cid = "\"SYN-CAND-000" + "\\" + "u0031\"")))
    assertResult("VALID")(code(out(cid = "\"SYN" + "\\" + "u002DCAND-0001\"")))
    val astral = AdjudicationRequestEcho("SYN-😀", "L", "R", DecisionSubjectKind.WorkWork)
    val text =
      out(cid = "\"SYN-" + "\\" + "ud83d" + "\\" + "ude00\"", left = "\"L\"", right = "\"R\"")
    assertResult("VALID")(code(text, astral))
    assertResult("VALID")(code(out(cid = "\"SYN-😀\"", left = "\"L\"", right = "\"R\""), astral))
  }

  // ---- checks 4 to 10, in order ------------------------------------------------------------------

  test("check 4 MEMBER_SET: missing or extra member") {
    assertResult("MEMBER_SET")(code(out().replace(",\"reasons\":[]", "")))
    assertResult("MEMBER_SET")(code(out().replace("\"reasons\":[]", "\"reasons\":[],\"x\":1")))
    assertResult("MEMBER_SET")(code("{}"))
    // MEMBER_SET wins over a wrong type and a wrong schema version.
    assertResult("MEMBER_SET")(
      code(out(verdict = "1", schema = "\"x\"").replace(",\"reasons\":[]", ""))
    )
  }

  test("check 5 TYPE: non-string scalars (null included), non-array reasons, non-string items") {
    assertResult("TYPE")(code(out(verdict = "null")))
    assertResult("TYPE")(code(out(cid = "1")))
    assertResult("TYPE")(code(out(schema = "null")))
    assertResult("TYPE")(code(out(reasons = "\"INSUFFICIENT_EVIDENCE\"")))
    assertResult("TYPE")(code(out(reasons = "null")))
    assertResult("TYPE")(code(out(reasons = "[7]")))
    assertResult("TYPE")(code(out(reasons = "[\"TITLE_AGREES\",null]")))
    // TYPE wins over the schema version.
    assertResult("TYPE")(code(out(verdict = "1", schema = "\"v2\"")))
  }

  test("check 6 SCHEMA_VERSION, then 7 ID_ECHO_MISMATCH, then 8 VERDICT_ENUM") {
    assertResult("SCHEMA_VERSION")(
      code(out(schema = "\"llm-adjudication-output-v2\"", cid = "\"x\""))
    )
    assertResult("ID_ECHO_MISMATCH")(code(out(cid = "\"SYN-cand-0001\"", verdict = "\"MAYBE\"")))
    assertResult("ID_ECHO_MISMATCH")(code(out(left = "\"SYN-WORK-X-9999\"")))
    assertResult("ID_ECHO_MISMATCH")(code(out(right = "\"SYN-WORK-R-0001 \"")))
    assertResult("ID_ECHO_MISMATCH")(code(out(right = "\" SYN-WORK-R-0001\"")))
    assertResult("VERDICT_ENUM")(code(out(verdict = "\"accept\"", reasons = "[\"X\"]")))
    assertResult("VERDICT_ENUM")(code(out(verdict = "\"ACCEPT because\"")))
    assertResult("VERDICT_ENUM")(code(out(verdict = "\"INVALID\"")))
  }

  test("check 9 REASONS: outside the list, repeated, more than six") {
    assertResult("REASONS")(code(out(reasons = "[\"the titles look the same\"]")))
    assertResult("REASONS")(code(out(reasons = "[\"title_agrees\"]")))
    assertResult("REASONS")(code(out("\"REJECT\"", "[\"TITLE_DISAGREES\",\"TITLE_DISAGREES\"]")))
    val seven = "[\"TITLE_DISAGREES\",\"AUTHORS_DISAGREE\",\"YEAR_DISAGREES\"," +
      "\"VERSION_DIFFERENCE\",\"RECORDS_CONTRADICT\",\"INSUFFICIENT_EVIDENCE\",\"NAME_DISAGREES\"]"
    assertResult("REASONS")(code(out("\"REJECT\"", seven)))
    val sixAbstain = "[\"TITLE_AGREES\",\"AUTHORS_AGREE\",\"YEAR_AGREES\",\"TITLE_DISAGREES\"," +
      "\"INSUFFICIENT_EVIDENCE\",\"RECORDS_CONTRADICT\"]"
    assertResult("VALID")(code(out("\"ABSTAIN\"", sixAbstain)))
  }

  private def r(xs: String*): String = xs.map("\"" + _ + "\"").mkString("[", ",", "]")

  test("check 10 REASONS_INCONSISTENT: exactly cases (a) to (d)") {
    // (a) ACCEPT with a reason for "different" or INSUFFICIENT_EVIDENCE
    Vector(
      "TITLE_DISAGREES",
      "AUTHORS_DISAGREE",
      "YEAR_DISAGREES",
      "RECORDS_CONTRADICT",
      "INSUFFICIENT_EVIDENCE"
    ).foreach(x =>
      assertResult("REASONS_INCONSISTENT", x)(code(out("\"ACCEPT\"", r("TITLE_AGREES", x))))
    )
    assertResult("REASONS_INCONSISTENT")(
      code(
        out(
          "\"ACCEPT\"",
          r("NAME_DISAGREES"),
          "\"SYN-CAND-0002\"",
          "\"SYN-MENT-L-0002\"",
          "\"SYN-MENT-R-0002\""
        ),
        mentionReq
      )
    )
    assertResult("VALID")(
      code(out("\"ACCEPT\"", r("TITLE_AGREES", "AUTHORS_AGREE", "YEAR_AGREES")))
    )
    assertResult("VALID")(code(out("\"ACCEPT\"", "[]")))
    // (b) REJECT with INSUFFICIENT_EVIDENCE, or with no reason for "different"
    assertResult("REASONS_INCONSISTENT")(code(out("\"REJECT\"", "[]")))
    assertResult("REASONS_INCONSISTENT")(code(out("\"REJECT\"", r("TITLE_AGREES"))))
    assertResult("REASONS_INCONSISTENT")(
      code(out("\"REJECT\"", r("TITLE_DISAGREES", "INSUFFICIENT_EVIDENCE")))
    )
    assertResult("VALID")(code(out("\"REJECT\"", r("RECORDS_CONTRADICT"))))
    assertResult("VALID")(code(out("\"REJECT\"", r("TITLE_AGREES", "YEAR_DISAGREES"))))
    // (c) WORK_WORK with VERSION_DIFFERENCE needs ABSTAIN
    assertResult("REASONS_INCONSISTENT")(
      code(out("\"REJECT\"", r("TITLE_DISAGREES", "VERSION_DIFFERENCE")))
    )
    assertResult("REASONS_INCONSISTENT")(code(out("\"ACCEPT\"", r("VERSION_DIFFERENCE"))))
    assertResult("VALID")(code(out("\"ABSTAIN\"", r("VERSION_DIFFERENCE"))))
    // ... but not for MENTION_MENTION
    val m = (v: String, rs: String) =>
      code(
        out(v, rs, "\"SYN-CAND-0002\"", "\"SYN-MENT-L-0002\"", "\"SYN-MENT-R-0002\""),
        mentionReq
      )
    assertResult("VALID")(m("\"REJECT\"", r("NAME_DISAGREES", "VERSION_DIFFERENCE")))
    assertResult("VALID")(
      m("\"ACCEPT\"", r("NAME_AGREES", "COAUTHORS_AGREE", "VERSION_DIFFERENCE"))
    )
    // (d) WORK_WORK with a MENTION-only reason
    Vector("NAME_AGREES", "NAME_DISAGREES", "COAUTHORS_AGREE").foreach { x =>
      assertResult("REASONS_INCONSISTENT", x)(code(out("\"ABSTAIN\"", r(x))))
    }
    // ABSTAIN with any other list is consistent; the stub's output is consistent for both kinds.
    assertResult("VALID")(code(out("\"ABSTAIN\"", r("INSUFFICIENT_EVIDENCE"))))
    assertResult("VALID")(m("\"ABSTAIN\"", r("INSUFFICIENT_EVIDENCE")))
    assertResult("VALID")(code(out("\"ABSTAIN\"", r("TITLE_AGREES", "RECORDS_CONTRADICT"))))
  }

  test("caller errors are a Left, never a code: null raw, null request, a non-pair kind") {
    assert(LlmOutputValidator.validate(null, work).isLeft)
    assert(LlmOutputValidator.validate(utf8(out()), null).isLeft)
    assert(
      LlmOutputValidator
        .validate(utf8(out()), work.copy(subjectKind = DecisionSubjectKind.MentionResearcher))
        .isLeft
    )
  }

  test("the code list is section 3's, in order; TRANSPORT is never produced here") {
    assertResult(
      Vector(
        "VALID",
        "OUTPUT_TOO_LARGE",
        "NOT_UTF8",
        "NOT_JSON",
        "MEMBER_SET",
        "TYPE",
        "SCHEMA_VERSION",
        "ID_ECHO_MISMATCH",
        "VERDICT_ENUM",
        "REASONS",
        "REASONS_INCONSISTENT",
        "TRANSPORT"
      )
    )(AdjudicationValidation.values.map(_.wire))
  }

  // ---- rag-engineer examples as cross-check input (copied; SYNTHETIC) -------------------------------

  private val ragOutputs: Vector[(String, String, AdjudicationRequestEcho, String)] = Vector(
    (
      "valid-accept",
      out("\"ACCEPT\"", "[\"TITLE_AGREES\",\"AUTHORS_AGREE\",\"YEAR_AGREES\"]"),
      work,
      "VALID"
    ),
    ("valid-reject-no-reasons", out("\"REJECT\"", "[]"), work, "REASONS_INCONSISTENT"),
    ("valid-stub-shape-abstain", out("\"ABSTAIN\"", "[\"INSUFFICIENT_EVIDENCE\"]"), work, "VALID"),
    (
      "valid-six-reasons",
      out(
        "\"REJECT\"",
        "[\"TITLE_DISAGREES\",\"AUTHORS_DISAGREE\",\"YEAR_DISAGREES\",\"VERSION_DIFFERENCE\"," +
          "\"RECORDS_CONTRADICT\",\"INSUFFICIENT_EVIDENCE\"]"
      ),
      work,
      "REASONS_INCONSISTENT"
    ),
    (
      "valid-member-order",
      "{\"reasons\":[\"NAME_AGREES\",\"COAUTHORS_AGREE\"],\"verdict\":\"ACCEPT\"," +
        "\"rightId\":\"SYN-MENT-R-0002\",\"leftId\":\"SYN-MENT-L-0002\"," +
        "\"candidateId\":\"SYN-CAND-0002\",\"schemaVersion\":\"llm-adjudication-output-v1\"}",
      mentionReq,
      "VALID"
    ),
    (
      "invalid-extra-member",
      out("\"ACCEPT\"", "[\"TITLE_AGREES\"],\"confidence\":\"high\""),
      work,
      "MEMBER_SET"
    ),
    (
      "invalid-free-text-reason",
      out("\"ACCEPT\"", "[\"the titles look the same\"]"),
      work,
      "REASONS"
    ),
    ("invalid-free-text-verdict", out("\"ACCEPT because the titles match\""), work, "VERDICT_ENUM"),
    ("invalid-unknown-verdict", out("\"MAYBE\""), work, "VERDICT_ENUM"),
    ("invalid-verdict-lowercase", out("\"accept\""), work, "VERDICT_ENUM"),
    (
      "invalid-foreign-left-id",
      out("\"ACCEPT\"", left = "\"SYN-WORK-X-9999\""),
      work,
      "ID_ECHO_MISMATCH"
    ),
    ("invalid-candidate-id-case", out(cid = "\"SYN-cand-0001\""), work, "ID_ECHO_MISMATCH"),
    ("invalid-right-id-whitespace", out(right = "\"SYN-WORK-R-0001 \""), work, "ID_ECHO_MISMATCH"),
    (
      "valid-accept-for-the-mention-request",
      out("\"ACCEPT\"", "[\"TITLE_AGREES\",\"AUTHORS_AGREE\",\"YEAR_AGREES\"]"),
      mentionReq,
      "ID_ECHO_MISMATCH"
    ),
    ("invalid-missing-reasons", out().replace(",\"reasons\":[]", ""), work, "MEMBER_SET"),
    ("invalid-reasons-not-array", out(reasons = "\"INSUFFICIENT_EVIDENCE\""), work, "TYPE"),
    ("invalid-verdict-null", out(verdict = "null"), work, "TYPE"),
    (
      "invalid-schema-version",
      out(schema = "\"llm-adjudication-output-v2\""),
      work,
      "SCHEMA_VERSION"
    ),
    (
      "invalid-duplicate-reason",
      out("\"REJECT\"", "[\"TITLE_DISAGREES\",\"TITLE_DISAGREES\"]"),
      work,
      "REASONS"
    ),
    ("raw-trailing-newline", out() + "\n", work, "VALID"),
    ("raw-escaped-echo", out(cid = "\"SYN-CAND-000" + "\\" + "u0031\""), work, "VALID"),
    ("raw-reason-item-number", out(reasons = "[7]"), work, "TYPE")
  )

  ragOutputs.foreach { case (name, text, req, expected) =>
    test("rag example " + name + " is " + expected + " under section 3 (check 10 included)") {
      assertResult(expected)(code(text, req))
    }
  }
}
