package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

// Work order 4C-HE-1. SYNTHETIC.
//   - J03/J04 accept an OpenAlex run under `openalex-slice-v1` or `openalex-slice-v2`, and record
//     the one label the OpenAlex run's own manifest records. Every J03 assertion line is then held
//     to that label.
//   - 4D L3: `openIdentifier` re-derives the evidence class from the recorded upstream classes.
class IdentifierOpenAlexLabelSpec extends AnyFunSuite {
  import IdentifierTestSupport.*

  private val dblpWorks = CandidateTestSupport.dblpWorks
  private val openAlexWorks = CandidateTestSupport.openAlexWorks

  private def recordedPolicy(r: IdentifierRunResult): Vector[String] =
    openIdentifier(r).toOption.get.completion.upstreams.map(_.policyVersion)

  private def manifest(r: SourceRunResult): Path = r.runDir.resolve(SourcePipeline.RunManifestFile)

  private def relabel(r: SourceRunResult, from: String, to: String): Unit = {
    val text = new String(Files.readAllBytes(manifest(r)), StandardCharsets.UTF_8)
    val needle = "\"policyVersion\":\"" + from + "\""
    assert(text.contains(needle))
    Files.write(
      manifest(r),
      text.replace(needle, "\"policyVersion\":\"" + to + "\"").getBytes(StandardCharsets.UTF_8)
    )
    ()
  }

  test("an identifier run records the OpenAlex label it observed: v2, and v1 for a v1 run") {
    val d = dblpRun("label-dblp", dblpWorks*)
    val v2 = sourceRun("label-v2", openAlexWorks*)
    val v1 = sourceRunUnder(OpenAlexWorkAssembly.PolicyVersionV1, "label-v1", openAlexWorks*)
    val i2 = runIdentifier("label-i2", Vector(upstream(d), upstream(v2)))
    val i1 = runIdentifier("label-i1", Vector(upstream(d), upstream(v1)))
    assertResult(RunOutcome.Succeeded, i2.detail)(i2.outcome)
    assertResult(RunOutcome.Succeeded, i1.detail)(i1.outcome)
    assertResult("openalex-slice-v2")(recordedPolicy(i2).last)
    assertResult("openalex-slice-v1")(recordedPolicy(i1).last)
    // The venue changes no J03 or J04 count: J03 reads only `assertions`.
    Vector(
      IdentifierCounters.Input,
      IdentifierCounters.Accepted,
      IdentifierCounters.InputSourceAssertions
    ).foreach(c => assertResult(index(i1, c), c.name)(index(i2, c)))
    assertResult(lines(i1, IdentifierJobNames.Join, IdentifierOutputs.Groups).size)(
      lines(i2, IdentifierJobNames.Join, IdentifierOutputs.Groups).size
    )
  }

  test("an unknown recorded label is FAILED INTEGRITY UNSUPPORTED_UPSTREAM_POLICY, unpublished") {
    val d = dblpRun("label-bad-dblp", dblpWorks*)
    val v2 = sourceRun("label-bad-v2", openAlexWorks*)
    relabel(v2, "openalex-slice-v2", "openalex-slice-v9")
    val r = runIdentifier("label-bad-i", Vector(upstream(d), upstream(v2)))
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(IntegrityReason.UnsupportedUpstreamPolicy.wire), r.detail)(r.failureReason)
    assert(r.detail.contains("openalex-slice-v9"), r.detail)
    assert(!r.identifierPublished)
  }

  test("a recorded label that its lines do not carry is FAILED by the J03 line check") {
    val d = dblpRun("label-lie-dblp", dblpWorks*)
    val v2 = sourceRun("label-lie-v2", openAlexWorks*)
    relabel(v2, "openalex-slice-v2", "openalex-slice-v1")
    val r = runIdentifier("label-lie-i", Vector(upstream(d), upstream(v2)))
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(IntegrityReason.UnsupportedUpstreamPolicy.wire), r.detail)(r.failureReason)
    assert(!r.identifierPublished)
  }

  test("4D L3: openIdentifier refuses an outcome class its upstreams do not give") {
    val d = dblpRun("l3-dblp", dblpWorks*)
    val s = sourceRun("l3-source", openAlexWorks*)
    val r = runIdentifier("l3-identifier", Vector(upstream(d), upstream(s)))
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(Some(IdentifierEvidenceClass.Synthetic))(r.evidenceClass)
    assert(openIdentifier(r).isRight, "negative control: the untouched run opens")
    val file = r.runDir.resolve(IdentifierPipeline.RunOutcomeFile)
    val text = outcomeText(r)
    val needle = "\"evidenceClass\":\"SYNTHETIC\""
    assertResult(1)(needle.r.findAllMatchIn(text).size)
    Files.write(
      file,
      text
        .replace(needle, "\"evidenceClass\":\"REAL_SAMPLE_DERIVED\"")
        .getBytes(StandardCharsets.UTF_8)
    )
    val refused = openIdentifier(r)
    assertResult(Some(PublicationRefusal.EvidenceClassMismatch), refused.toString)(
      refused.left.toOption.map(_.reason)
    )
  }

  test("the derivation rule: SYNTHETIC when any upstream class is SYNTHETIC") {
    assertResult(IdentifierEvidenceClass.Synthetic)(
      IdentifierEvidenceClass.derive(Vector("REAL_RESERIALIZED", "SYNTHETIC"))
    )
    assertResult(IdentifierEvidenceClass.RealSampleDerived)(
      IdentifierEvidenceClass.derive(Vector("REAL_RAW_EXTRACT", "REAL_API_SAMPLE"))
    )
  }
}
