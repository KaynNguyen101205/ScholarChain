package scholarchain.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{OrcidWorkClaim, RunIdAllocator}

import OrcidTestSupport.*

// The registered projection `orcid-works-anchor-2026-11-06-b1.record-01.projection.json`
// (`orcid-anchor-projection-v1`), the ONLY real input of work order 4K-J02-HE-1, read only after its
// SHA-256 and its sidecar's SHA-256 are checked. Neither file is modified: the input line is built
// in memory with OrcidWorksInput.line and written under modules/hadoop/target.
//
// What this spec asserts, and nothing more: the exact record cardinality (1 record read), the exact
// output cardinality (the claims J02 emitted), and that every claim decodes as
// orcid-work-claim-v1. It encodes NO expected field value: test-engineer derives the expected
// claim independently from the contract and the projection. Every assertion is boolean or a count,
// with a fixed message, so no failure repeats the holder iD: each condition is bound to a Boolean
// first, so the assertion macro can print only that Boolean.
class OrcidTrackedProjectionSpec extends AnyFunSuite {
  import SourceTestSupport.counter

  private val O = OrcidCounters

  /** The claims J02 must emit from the projection: one per kept work summary. The sidecar records
    * `keptWorkSummaryCount` 1 for record 01 (handoff `phase-4k/16` §3: 1 group, 1 summary).
    */
  private val expectedClaims = 1

  private lazy val result: SourceRunResult = {
    val built = OrcidWorksInput.line(sidecarHolder, projectionBytes)
    val check1 = built.isRight
    assert(check1, "the projection must build one input line")
    runLines(
      "orcid-tracked-projection",
      Vector(built.toOption.get),
      evidence = SourceEvidenceClass.RealApiSample
    )
  }

  test("OBSERVED: the registered projection and sidecar match their pins") {
    val check2 = projectionBytes.length == 3211
    assert(check2, "the projection holds 3,211 bytes")
    val check3 = sidecarKeptSummaries == expectedClaims.toLong
    assert(check3, "the sidecar keeps one work summary")
  }

  test("OBSERVED: J02 reads exactly 1 record from the projection and refuses none") {
    val check4 = result.outcome == RunOutcome.Succeeded
    assert(check4, "the run must succeed")
    val check5 = counter(result, O.Input) == 1L
    assert(check5, "INPUT is exactly 1 record")
    val check6 = counter(result, O.Accepted) == 1L
    assert(check6, "ACCEPTED is exactly 1 record")
    val check7 = counter(result, O.Rejected) == 0L
    assert(check7, "REJECTED is 0")
    val check8 = counter(result, O.EmptyWorksList) == 0L
    assert(check8, "the works list is not empty")
    val check9 = SourceTestSupport.rejects(result).isEmpty
    assert(check9, "the rejects output is empty")
  }

  test("OBSERVED: J02 emits exactly the expected number of claims, each orcid-work-claim-v1") {
    val claimLines = OrcidTestSupport.claimLines(result)
    val check10 = claimLines.size == expectedClaims
    assert(check10, "the claims output holds exactly 1 line")
    val check11 = counter(result, O.Claims) == expectedClaims.toLong
    assert(check11, "CLAIMS is exactly 1")
    val check12 = counter(result, O.PublishedClaims) == expectedClaims.toLong
    assert(check12, "PUBLISHED_CLAIMS is 1")
    val decoded = claimLines.map(OrcidWorkClaim.read)
    val check13 = decoded.forall(_.isRight)
    assert(check13, "every claim line decodes as orcid-work-claim-v1")
    val versioned = decoded.flatMap(_.toOption).forall(_.schemaVersion == "orcid-work-claim-v1")
    val check14 = versioned
    assert(check14, "every claim has schema version orcid-work-claim-v1")
    val check15 = openOrcid(result).isRight
    assert(check15, "openSource accepts the run as ORCID")
  }

  test("OBSERVED: the projection's claims are byte-identical across runs with one run ID") {
    val line = OrcidWorksInput.line(sidecarHolder, projectionBytes).toOption.get
    val run = new RunIdAllocator().allocate()
    val a = runLines("orcid-tracked-c1-a", Vector(line), run = run)
    val b = runLines("orcid-tracked-c1-b", Vector(line), run = run)
    val same = SourceTestSupport.partFiles(a) == SourceTestSupport.partFiles(b)
    val check16 = same
    assert(check16, "C1: identical part files for the projection")
    val untouched = Files.readAllBytes(DblpTestSupport.repositoryRoot.resolve(projectionPath))
    val check17 = java.util.Arrays.equals(untouched, projectionBytes)
    assert(check17, "the projection is unchanged")
  }
}
