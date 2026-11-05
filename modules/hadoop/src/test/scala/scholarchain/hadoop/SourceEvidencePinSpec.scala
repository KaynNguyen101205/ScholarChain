package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

// The SOURCE_NORMALIZE evidence-class pin (phase-4g/16 §6, T-R5). The accepted set at
// IdentifierPublication's UpstreamRoles.evidenceClasses is the explicit {REAL_API_SAMPLE,
// SYNTHETIC}, not "every SourceEvidenceClass", so a class added later is refused until it is
// pinned on purpose. The candidate reader inherits it. The DBLP pin is unchanged. SYNTHETIC runs.
class SourceEvidencePinSpec extends AnyFunSuite {

  private val pinned = Set("REAL_API_SAMPLE", "SYNTHETIC")

  test("T-R5: the identifier reader accepts exactly {REAL_API_SAMPLE, SYNTHETIC}") {
    assertResult(pinned)(UpstreamRoles.evidenceClasses(UpstreamRole.SourceNormalize))
    assertResult(SourceEvidenceClass.values.map(_.wire).toSet)(pinned)
  }

  test("T-R5: the candidate reader inherits the same set, and adds no class") {
    assertResult(pinned)(CandidateUpstreams.evidenceClasses(CandidateRole.SourceNormalize))
  }

  test("the DBLP pin is unchanged: {REAL_RESERIALIZED, SYNTHETIC}") {
    assertResult(Set("REAL_RESERIALIZED", "SYNTHETIC"))(
      UpstreamRoles.evidenceClasses(UpstreamRole.DblpExtract)
    )
    assertResult(Set("REAL_RESERIALIZED", "SYNTHETIC"))(
      CandidateUpstreams.evidenceClasses(CandidateRole.DblpExtract)
    )
  }

  test("DEFENSIVE: a source outcome outside the pin is refused by the outcome rule") {
    val r = SourceTestSupport.runBytes(
      "pin-openalex",
      SourceTestSupport.jsonl(SourceTestSupport.work("W1"))
    )
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    val text = new String(
      Files.readAllBytes(r.runDir.resolve(SourcePipeline.RunOutcomeFile)),
      StandardCharsets.UTF_8
    )
    assertResult(Right("SYNTHETIC"))(
      RunOutcomeReader.source(text, r.runId, DblpTestSupport.snapshot)
    )
    Vector("REAL_RESERIALIZED", "REAL_RAW_EXTRACT", "UNKNOWN").foreach { other =>
      val changed = text.replace("\"evidenceClass\":\"SYNTHETIC\"", s"\"evidenceClass\":\"$other\"")
      assert(changed != text)
      assert(RunOutcomeReader.source(changed, r.runId, DblpTestSupport.snapshot).isLeft, other)
    }
  }
}
