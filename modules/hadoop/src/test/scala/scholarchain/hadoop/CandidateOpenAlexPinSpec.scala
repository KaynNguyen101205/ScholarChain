package scholarchain.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

// Work order 4C-HE-1. SYNTHETIC. The candidate run's OpenAlex pin stays at `openalex-slice-v1`
// under `blocking-key-v1`: `candidate-features-v1` WORK catalog entry 17 (`venue.equal`) assumes an
// OpenAlex venueId of None. A v1 chain built on an `openalex-slice-v2` J02 run is refused at
// binding, before any write, because the identifier run records `openalex-slice-v2` for its
// OpenAlex upstream and the candidate run expects v1. Work order 5A-HE-1 (H2, BK2 section 10 point
// 7) adds the per-label cases: under `blocking-key-v2` the pin is `openalex-slice-v2`.
class CandidateOpenAlexPinSpec extends AnyFunSuite {
  import CandidateTestSupport.*

  private val v2 = scholarchain.blocking.BlockingPolicy.VersionV2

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

  test("blocking-key-v2: a chain on openalex-slice-v2 is accepted and SUCCEEDS") {
    assertResult(Set(OpenAlexWorkAssembly.PolicyVersion))(
      CandidateUpstreams.acceptedPolicies(CandidateRole.SourceNormalize, CandidateLabel.V2)
    )
    val r = runCandidate(
      "pin-v2-on-v2",
      v2Main,
      Blocking(1000, 1000, 100),
      blockingPolicyVersion = v2
    )
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
  }

  test("blocking-key-v2: a chain on openalex-slice-v1 is REFUSED before any write") {
    val r =
      runCandidate("pin-v2-on-v1", main, Blocking(1000, 1000, 100), blockingPolicyVersion = v2)
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(CandidatePipeline.Refusal.UpstreamSetInconsistent), r.detail)(r.refusal)
    assert(r.detail.contains("openalex-slice-v1"), r.detail)
    assert(r.jobs.isEmpty)
    assert(!Files.exists(r.runDir), "a refused run writes nothing")
  }

  test("blocking-key-v1: a chain on openalex-slice-v2 with venues is still REFUSED") {
    val r = runCandidate("pin-v1-on-v2", v2Main, Blocking(1000, 1000, 100))
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(CandidatePipeline.Refusal.UpstreamSetInconsistent), r.detail)(r.refusal)
    assert(r.jobs.isEmpty)
    assert(!Files.exists(r.runDir), "a refused run writes nothing")
  }
}
