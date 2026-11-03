package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

// EXT-2: the strict completion schemas. Each rule is shown on its own, against a valid baseline.
class CompletionSchemaSpec extends AnyFunSuite {

  private val sha = "sha256:" + "a" * 64
  private val other = "sha256:" + "b" * 64

  private def digest(path: String, bytes: String = "3", hash: String = s"\"$sha\"") =
    s"""{"path":"$path","bytes":$bytes,"sha256":$hash}"""

  private def job(
      inputs: String = s"[${digest("/abs/input.xml")}]",
      files: String = s"[${digest("works/part-r-00000")}]",
      extra: String = ""
  ) =
    s"""{"schemaVersion":"job-completion-v1","job":"J","runId":"run-x","snapshot":"s",""" +
      s""""inputs":$inputs,"files":$files$extra}"""

  private def run(
      jobs: String =
        s"""[{"job":"A","completionSha256":"$sha"},{"job":"B","completionSha256":"$other"}]""",
      extra: String = ""
  ) =
    s"""{"schemaVersion":"run-completion-v1","runId":"run-x","snapshot":"s","jobs":$jobs,""" +
      s""""pairBudget":3,"emittedPairs":3$extra}"""

  test("a valid job completion reads back, and renders to the same text") {
    val parsed = JobCompletionCodec.parse(job())
    assert(parsed.isDefined)
    assertResult(parsed)(JobCompletionCodec.parse(JobCompletionCodec.render(parsed.get)))
  }

  test("empty inputs and empty files arrays are valid") {
    assert(JobCompletionCodec.parse(job(inputs = "[]")).isDefined)
    assert(JobCompletionCodec.parse(job(files = "[]")).isDefined)
  }

  test("any member that is not a complete digest object refuses the whole manifest") {
    val invalid = Vector(
      "null",
      "1",
      "\"x\"",
      "true",
      "[]",
      "{}",
      s"""{"path":"p","bytes":3}""",
      s"""{"bytes":3,"sha256":"$sha"}""",
      s"""{"path":"p","sha256":"$sha"}""",
      digest("p", bytes = "\"3\""),
      digest("p", hash = "0"),
      digest("p", hash = "null"),
      digest("", bytes = "3"),
      digest("p", bytes = "-1"),
      digest("p", bytes = "1.5"),
      digest("p", bytes = "1e3"),
      digest("p", bytes = "99999999999999999999"),
      digest("p", hash = "\"sha256:" + "A" * 64 + "\""),
      digest("p", hash = "\"sha256:abc\""),
      s"""{"path":"p","bytes":3,"sha256":"$sha","extra":1}"""
    )
    invalid.foreach { member =>
      assertResult(None, s"inputs: $member")(
        JobCompletionCodec.parse(job(inputs = s"[${digest("/i")},$member]"))
      )
      assertResult(None, s"files: $member")(
        JobCompletionCodec.parse(job(files = s"[${digest("works/a")},$member]"))
      )
    }
  }

  test("a file path must stay inside the output directory, and be listed once") {
    Vector("/abs/part", "../part", "works/../part", "works//part", "./part", "works/.", "a/")
      .foreach { path =>
        assertResult(None, path)(JobCompletionCodec.parse(job(files = s"[${digest(path)}]")))
      }
    val twice = s"[${digest("works/a")},${digest("works/a")}]"
    assertResult(None)(JobCompletionCodec.parse(job(files = twice)))
    assert(JobCompletionCodec.parse(job(inputs = s"[${digest("/absolute/is/fine")}]")).isDefined)
  }

  test("the top level must have exactly its fields, of their types") {
    val bad = Vector(
      job(extra = ""","more":1"""),
      job().replace("\"job-completion-v1\"", "\"job-completion-v2\""),
      job().replace("\"job\":\"J\"", "\"job\":\"\""),
      job().replace("\"runId\":\"run-x\"", "\"runId\":1"),
      job().replace(""""snapshot":"s",""", ""),
      job(inputs = "null"),
      job(files = "{}"),
      "[]",
      "not json"
    )
    bad.foreach(text => assertResult(None, text)(JobCompletionCodec.parse(text)))
  }

  test("a valid run completion reads back, and renders to the same text") {
    val parsed = RunCompletionCodec.parse(run())
    assert(parsed.isDefined)
    assertResult(parsed)(RunCompletionCodec.parse(RunCompletionCodec.render(parsed.get)))
  }

  test("any invalid jobs member refuses the whole run completion") {
    Vector(
      "null",
      "1",
      "\"x\"",
      "true",
      "[]",
      "{}",
      s"""{"completionSha256":"$sha"}""",
      """{"job":"C"}""",
      """{"job":"C","completionSha256":0}""",
      s"""{"job":null,"completionSha256":"$sha"}""",
      s"""{"job":"","completionSha256":"$sha"}""",
      s"""{"job":"C","completionSha256":"$sha","extra":1}""",
      s"""{"job":"A","completionSha256":"$other"}"""
    ).foreach { member =>
      val jobs = s"""[{"job":"A","completionSha256":"$sha"},$member]"""
      assertResult(None, member)(RunCompletionCodec.parse(run(jobs = jobs)))
    }
  }

  test("an empty jobs array is structurally valid, and the run completion's fields are exact") {
    assert(RunCompletionCodec.parse(run(jobs = "[]")).isDefined)
    Vector(
      run(extra = ""","more":1"""),
      run().replace(""","emittedPairs":3""", ""),
      run().replace("\"pairBudget\":3", "\"pairBudget\":-3"),
      run().replace("\"pairBudget\":3", "\"pairBudget\":\"3\""),
      run().replace("\"run-completion-v1\"", "\"run-completion-v0\"")
    ).foreach(text => assertResult(None, text)(RunCompletionCodec.parse(text)))
  }
}
