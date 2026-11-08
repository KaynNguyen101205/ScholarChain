package scholarchain.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

// Phase 4K (work order 4K-J34-HE-1). SYNTHETIC. The candidate boundary of policy
// orcid-doi-listing-join-v1 O-S3 and record 21 R-2: the candidate run (J05 and J06) never consumes
// an identifier run that has an ORCID upstream. It refuses one before any write, with no change to
// candidate code, because the identifier run's recorded upstreams are then not exactly its DBLP
// and source runs (JOBS.md S3).
class OrcidCandidateBoundarySpec extends AnyFunSuite {
  import CandidateTestSupport.*

  test("a candidate run over an ORCID-bearing identifier run is REFUSED, and writes nothing") {
    val orcid = OrcidIdentifierTestSupport.orcidRun("sc4k-cand-orcid")
    val identifier = OrcidIdentifierTestSupport.succeeded(
      OrcidIdentifierTestSupport.identifier(
        "sc4k-cand-identifier",
        Vector(
          IdentifierTestSupport.upstream(main.dblp),
          IdentifierTestSupport.upstream(main.source),
          OrcidIdentifierTestSupport.orcidUpstream(orcid)
        )
      )
    )
    assert(OrcidIdentifierTestSupport.listings(identifier).nonEmpty)
    val r = runCandidate("sc4k-cand", main.copy(identifier = identifier), Blocking(1000, 1000, 100))
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(CandidatePipeline.Refusal.UpstreamSetInconsistent), r.detail)(r.refusal)
    assert(r.jobs.isEmpty)
    assert(!Files.exists(r.runDir), "a refused run writes nothing")
  }

  test("the same upstreams without ORCID still give a candidate run that SUCCEEDS") {
    val r = runCandidate("sc4k-cand-control", main, Blocking(1000, 1000, 100))
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
  }
}
