package scholarchain.domain

import java.nio.charset.StandardCharsets.UTF_8

import org.scalatest.funsuite.AnyFunSuite

/** Version dispatch of resolution completions: one codec is chosen by `schemaVersion`, with no
  * fallback, and a record that mixes the v1 and v2 labels is refused. The fixture is a real
  * researcher-resolution-v2 completion with the local upstream paths replaced.
  *
  * Shared test source for the `core` and `core212` variants.
  */
class ResolutionRunCompletionsDispatchSpec extends AnyFunSuite {

  private val v2Digest =
    "sha256:bbf358124370bf629ffae4ecdabb6b20a0a620d2bf2e5b158b16fd555d93f739"

  private lazy val sample: String = {
    val in = getClass.getClassLoader.getResourceAsStream(
      "scholarchain/domain/resolution-run-completion-v2.sample.json"
    )
    assert(in != null, "fixture missing")
    try new String(in.readAllBytes(), UTF_8)
    finally in.close()
  }

  private def read(s: String) = ResolutionRunCompletions.readBytes(s.getBytes(UTF_8))

  test("a v2 completion is decoded by the v2 codec and keeps its provenance fields") {
    val c = read(sample).fold(e => fail(e.toString), identity)
    assertResult("resolution-run-completion-v2")(c.schemaVersion)
    assertResult("researcher-resolution-v2")(c.policyVersion)
    assertResult(v2Digest)(c.policySha256)
    assertResult("REAL_SAMPLE_DERIVED")(c.evidenceClass)
    assert(c.upstreams.nonEmpty && c.jobs.nonEmpty)
  }

  test("a v2 schema carrying the v1 policy label is refused") {
    val bad = sample.replace("researcher-resolution-v2", "researcher-resolution-v1")
    assert(bad != sample)
    assert(read(bad).isLeft)
  }

  test("the v1 schema label over v2 content is refused by the v1 codec") {
    val bad = sample.replace("resolution-run-completion-v2", "resolution-run-completion-v1")
    assert(bad != sample)
    assert(read(bad).isLeft)
  }

  test("a missing, unknown or non-string schemaVersion is refused, with no fallback") {
    assert(read("""{"runId":"x"}""").isLeft)
    assert(
      read(sample.replace("resolution-run-completion-v2", "resolution-run-completion-v3")).isLeft
    )
    assert(read(sample.replace("\"resolution-run-completion-v2\"", "2")).isLeft)
    assert(read("[]").isLeft)
  }

  test("the additive v2 registry lists only the v2 completion schema") {
    assertResult(Vector("resolution-run-completion-v2"))(ResolutionV2Contracts.schemaVersions)
  }
}
