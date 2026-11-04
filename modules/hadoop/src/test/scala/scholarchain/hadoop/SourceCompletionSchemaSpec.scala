package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

// source-run-completion-v1, read strictly as EXT-2: exact fields and types, no default, no skip.
class SourceCompletionSchemaSpec extends AnyFunSuite {

  private val valid = SourceRunCompletion(
    "run-" + "0" * 32,
    "fixture-synthetic",
    "OPENALEX",
    SourceJobNames.Normalize,
    "sha256:" + "a" * 64,
    5L,
    3L,
    2L
  )

  private val text = SourceRunCompletionCodec.render(valid)

  test("a valid completion reads back, and renders to the same text") {
    assertResult(Some(valid))(SourceRunCompletionCodec.parse(text))
    assertResult(text)(SourceRunCompletionCodec.render(SourceRunCompletionCodec.parse(text).get))
    assert(text.startsWith("""{"schemaVersion":"source-run-completion-v1","runId":"""))
  }

  test("the fields are exactly nine; a missing, extra or repeated field refuses the record") {
    assertResult(9)(SourceRunCompletionCodec.Fields.size)
    Vector(
      text.replace(",\"rejectedRecords\":2", ""),
      text.stripSuffix("}") + ",\"pairBudget\":0}",
      text.stripSuffix("}") + ",\"rejectedRecords\":2}"
    ).foreach(t => assertResult(None, t)(SourceRunCompletionCodec.parse(t)))
  }

  test("every field must have its type and form") {
    Vector(
      text.replace("source-run-completion-v1", "run-completion-v1"),
      text.replace("\"runId\":\"run-" + "0" * 32 + "\"", "\"runId\":1"),
      text.replace("\"snapshot\":\"fixture-synthetic\"", "\"snapshot\":\"\""),
      text.replace("\"OPENALEX\"", "\"openalex\""),
      text.replace("\"OPENALEX\"", "\"NOT_A_SOURCE\""),
      text.replace("\"job\":\"SourceNormalizeJob\"", "\"job\":null"),
      text.replace("sha256:" + "a" * 64, "sha256:" + "A" * 64),
      text.replace("\"inputRecords\":5", "\"inputRecords\":5.0"),
      text.replace("\"inputRecords\":5", "\"inputRecords\":-5"),
      text.replace("\"acceptedRecords\":3", "\"acceptedRecords\":\"3\""),
      text.replace("\"inputRecords\":5", "\"inputRecords\":99999999999999999999")
    ).foreach(t => assertResult(None, t)(SourceRunCompletionCodec.parse(t)))
  }

  test("inputRecords must equal acceptedRecords + rejectedRecords") {
    assertResult(None)(
      SourceRunCompletionCodec.parse(text.replace("\"inputRecords\":5", "\"inputRecords\":6"))
    )
    val overflow = valid.copy(
      inputRecords = Long.MaxValue,
      acceptedRecords = Long.MaxValue,
      rejectedRecords = 1L
    )
    assertResult(None)(SourceRunCompletionCodec.parse(SourceRunCompletionCodec.render(overflow)))
  }

  test("the file names differ from the DBLP run completion's") {
    assert(SourcePublicationLayout.CompletionFile != PublicationLayout.RunCompletionFile)
    assertResult("_source-run-completion.json.tmp")(SourcePublicationLayout.StagedFile)
    assertResult("_source-run-completion.json.revoked")(SourcePublicationLayout.RevokedFile)
  }
}
