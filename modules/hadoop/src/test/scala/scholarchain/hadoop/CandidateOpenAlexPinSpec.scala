package scholarchain.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

// Work order 4C-HE-1. SYNTHETIC. The candidate run's OpenAlex pin stays at `openalex-slice-v1`:
// `candidate-features-v1` §17 assumes an OpenAlex venueId of None. A chain built on an
// `openalex-slice-v2` J02 run is refused at binding, before any write, because the identifier run
// records `openalex-slice-v2` for its OpenAlex upstream and the candidate run expects v1.
class CandidateOpenAlexPinSpec extends AnyFunSuite {
  import CandidateTestSupport.*

  test("the pin is v1 only, and J03/J04 accept both labels") {
    assertResult(Set(OpenAlexWorkAssembly.PolicyVersionV1))(
      CandidateUpstreams.acceptedPolicies(CandidateRole.SourceNormalize)
    )
    assertResult(Set(OpenAlexWorkAssembly.PolicyVersionV1))(
      IdentifierObservations.acceptedPolicies(UpstreamRole.SourceNormalize)
    )
    assertResult(Set("openalex-slice-v1", "openalex-slice-v2"))(
      IdentifierObservations.policiesFor(
        UpstreamRole.SourceNormalize,
        scholarchain.domain.SourceType.OpenAlex
      )
    )
  }

  test("a candidate run over a v2-bearing chain is REFUSED before any write") {
    val v2 = IdentifierTestSupport.sourceRun("pin-v2-openalex", openAlexWorks*)
    val identifier = IdentifierTestSupport.runIdentifier(
      "pin-v2-identifier",
      Vector(IdentifierTestSupport.upstream(main.dblp), IdentifierTestSupport.upstream(v2))
    )
    assertResult(RunOutcome.Succeeded, identifier.detail)(identifier.outcome)
    val r = runCandidate(
      "pin-v2-candidate",
      Upstreams(main.dblp, v2, identifier),
      Blocking(1000, 1000, 100)
    )
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(CandidatePipeline.Refusal.UpstreamSetInconsistent), r.detail)(r.refusal)
    assert(r.detail.contains("openalex-slice-v2"), r.detail)
    assert(r.jobs.isEmpty)
    assert(!Files.exists(r.runDir), "a refused run writes nothing")
  }

  test("control: the same works under v1 give a candidate run that SUCCEEDS") {
    val r = runCandidate("pin-v1-candidate", main, Blocking(1000, 1000, 100))
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
  }
}
