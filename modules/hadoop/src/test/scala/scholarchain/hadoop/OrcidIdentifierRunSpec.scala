package scholarchain.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{IdHash, IdentifierNamespace, RunIdAllocator, SourceType, UnsignedUtf8}

// Phase 4K (work order 4K-J34-HE-1). SYNTHETIC, through IdentifierPipeline.run: an identifier run
// with an ORCID_CLAIMS upstream (record 21 R-2) beside a SYNTHETIC DBLP run and a SYNTHETIC OpenAlex
// run. It covers the J03 counts by DOI status, the J04 attachment in its three cases (a group, one
// subject, no subject), multi-holder and repeat listings, oversize, the driver invariants, the gate,
// determinism, and the refusals. Failure messages never repeat a holder iD.
class OrcidIdentifierRunSpec extends AnyFunSuite {
  import IdentifierTestSupport.{index, join}
  import OrcidIdentifierTestSupport.*

  private lazy val main: IdentifierRunResult = succeeded(identifier("sc4k-main", withOrcid()))

  test("the run SUCCEEDS, binds three upstreams sorted by role, and the gate accepts it") {
    val r = main
    assertResult(Some(IdentifierEvidenceClass.Synthetic))(r.evidenceClass)
    val published = IdentifierTestSupport.openIdentifier(r).fold(e => fail(e.toString), identity)
    assertResult(Vector("DBLP_EXTRACT", "ORCID_CLAIMS", "SOURCE_NORMALIZE"))(
      published.completion.upstreams.map(_.role.wire)
    )
    val orcid = published.completion.upstreams(1)
    assertResult((SourceType.Orcid, "orcid-works-slice-v1"))((orcid.source, orcid.policyVersion))
    assertResult(index(r, IdentifierCounters.Input))(published.completion.inputRecords)
    assertResult(10L)(index(r, IdentifierCounters.InputOrcidClaims))
  }

  test("J03: ten claims, counted by DOI status; five indexed; no orcid observation") {
    val r = main
    val expected = Map(
      "INPUT_ORCID_CLAIMS" -> 10L,
      "ORCID_CLAIMS_INDEXED" -> 5L,
      "ORCID_CLAIMS_REDACTED_DOI" -> 1L,
      "ORCID_CLAIMS_DOI_NONE" -> 2L,
      "ORCID_CLAIMS_DOI_NONE_NON_SELF" -> 1L,
      "ORCID_CLAIMS_DOI_MALFORMED" -> 1L,
      "ORCID_CLAIMS_DOI_CONFLICT" -> 1L,
      "ORCID_CLAIMS_WITH_NON_SELF_DOI" -> 1L,
      "PUBLISHED_ORCID_INDEX" -> 5L
    )
    val names = Vector(
      IdentifierCounters.InputOrcidClaims,
      IdentifierCounters.OrcidClaimsIndexed,
      IdentifierCounters.OrcidClaimsRedactedDoi,
      IdentifierCounters.OrcidClaimsDoiNone,
      IdentifierCounters.OrcidClaimsDoiNoneNonSelf,
      IdentifierCounters.OrcidClaimsDoiMalformed,
      IdentifierCounters.OrcidClaimsDoiConflict,
      IdentifierCounters.OrcidClaimsWithNonSelfDoi,
      IdentifierCounters.PublishedOrcidIndex
    )
    assertResult(expected)(names.map(n => n.name -> index(r, n)).toMap)
    assertResult(5)(indexLines(r).size)
    assertResult(index(r, IdentifierCounters.Input))(
      index(r, IdentifierCounters.InputDblpWorks) +
        index(r, IdentifierCounters.InputSourceAssertions) + 10L
    )
    val noOrcidSource =
      IdentifierTestSupport.observations(r).forall(_.source.sourceType != SourceType.Orcid)
    assert(noOrcidSource, "no observation comes from an ORCID source")
    val holderAbsent = IdentifierTestSupport
      .lines(r, IdentifierJobNames.Index, IdentifierOutputs.Observations)
      .forall(l =>
        !l.contains(OrcidTestSupport.holder) && !l.contains(OrcidTestSupport.otherHolder)
      )
    assert(holderAbsent, "no holder iD reaches the C5 observations")
  }

  test("J04: three listing keys, with their counters and invariants") {
    val r = main
    val expected = Map(
      "ORCID_INDEX_READ" -> 5L,
      "ORCID_LISTINGS_JOINED" -> 5L,
      "ORCID_DOI_KEYS" -> 3L,
      "ORCID_DOI_KEYS_WITH_DBLP" -> 2L,
      "ORCID_DOI_KEYS_WITH_CROSSREF" -> 0L,
      "ORCID_DOI_KEYS_WITH_OPENALEX" -> 1L,
      "ORCID_ONLY_DOI_KEYS" -> 1L,
      "ORCID_DOI_KEYS_MULTI_HOLDER" -> 1L,
      "ORCID_REPEAT_LISTINGS" -> 1L,
      "ORCID_CLAIMS_WITH_DBLP_WORK" -> 4L,
      "ORCID_CLAIMS_ORCID_ONLY" -> 1L,
      "OVERSIZE_ORCID_LISTING" -> 0L
    )
    val names = Vector(
      IdentifierCounters.OrcidIndexRead,
      IdentifierCounters.OrcidListingsJoined,
      IdentifierCounters.OrcidDoiKeys,
      IdentifierCounters.OrcidDoiKeysWithDblp,
      IdentifierCounters.OrcidDoiKeysWithCrossref,
      IdentifierCounters.OrcidDoiKeysWithOpenAlex,
      IdentifierCounters.OrcidOnlyDoiKeys,
      IdentifierCounters.OrcidDoiKeysMultiHolder,
      IdentifierCounters.OrcidRepeatListings,
      IdentifierCounters.OrcidClaimsWithDblpWork,
      IdentifierCounters.OrcidClaimsOrcidOnly,
      IdentifierCounters.OversizeOrcidListing
    )
    assertResult(expected)(names.map(n => n.name -> join(r, n)).toMap)
    assertResult(3)(listings(r).size)
    // J04's INPUT stays the observations read (ER: only J03 INPUT and ACCEPTED change).
    assertResult(index(r, IdentifierCounters.PublishedObservations))(
      join(r, IdentifierCounters.Input)
    )
  }

  test("§5.1: a key with a J04 group carries that group's eig1 ID") {
    val r = main
    val l = listingOf(r, d1)
    val group = IdentifierTestSupport
      .groups(r)
      .find(g => g.namespace == IdentifierNamespace.Doi && g.normalizedValue == d1)
      .getOrElse(fail("no group"))
    assertResult(Some(group.groupId.value))(l.exactGroupId)
    assertResult(None)(l.attachmentObservationId)
    assertResult((3L, 2L, 2L, 2L))(
      (l.listingCount, l.holderCount, l.observationCount, l.subjectCount)
    )
    assertResult(Vector("DBLP", "OPENALEX"))(l.sources.map(_.sourceType.wire))
    assertResult(group.members.map(_.observationId.value))(l.observations.map(_.observationId))
    val years = l.listings.map(_.year).sorted
    assertResult(Vector(Some(2018), Some(2018), Some(2019)))(years)
  }

  test("§5.1 N3: a key with one subject carries its least observation ID; none carries nothing") {
    val r = main
    val one = listingOf(r, d4)
    val ids = IdentifierTestSupport
      .observations(r)
      .filter(o => o.namespace == IdentifierNamespace.Doi && o.normalizedValue == d4)
      .map(_.observationId.value)
    assert(ids.nonEmpty)
    assertResult(Some(UnsignedUtf8.sorted(ids).head))(one.attachmentObservationId)
    assertResult(None)(one.exactGroupId)
    assertResult(1L)(one.subjectCount)
    val none = listingOf(r, d2)
    assertResult((None, None, 0L))(
      (none.exactGroupId, none.attachmentObservationId, none.observationCount)
    )
    assert(none.observations.isEmpty && none.sources.isEmpty)
  }

  test("J-6: every listing member keeps its ORCID provenance and its index-line hash") {
    val r = main
    val index = indexLines(r).map(l => IdHash.textHash(l)).toSet
    val orcidRunId = fixture.orcid.runId
    listings(r).foreach { l =>
      l.listings.foreach { m =>
        assert(index(m.indexLineSha256), "each member names one J03 index line")
        assertResult(orcidRunId)(m.originRunId)
        assertResult((OrcidTestSupport.snapshot, "orcid-works-slice-v1"))(
          (m.snapshot, m.originPolicyVersion)
        )
      }
      assertResult(Some("orcid-doi-listing-join-v1"))(l.provenance.policyVersion)
      assertResult(r.runId)(l.provenance.runId)
    }
  }

  test("oversize: past maxGroupObservations a listing lists no member and keeps every count") {
    val bounds = IdentifierTestSupport.testBounds.copy(maxGroupObservations = 2)
    val run = new RunIdAllocator().allocate()
    val r = succeeded(identifier("sc4k-oversize", withOrcid(), bounds, run = run))
    // The index lines carry the identifier RunId, so the digests are compared under one RunId.
    val inline = succeeded(identifier("sc4k-oversize-inline", withOrcid(), run = run))
    val big = listingOf(r, d1)
    assert(big.oversize && big.observations.isEmpty && big.listings.isEmpty)
    assertResult((3L, 2L, 2L))((big.listingCount, big.observationCount, big.subjectCount))
    assertResult(listingOf(inline, d1).exactGroupId)(big.exactGroupId)
    assertResult(listingOf(inline, d1).memberDigest)(big.memberDigest)
    assertResult(Some(OrcidListingKeys.pointer(big.memberDigest)))(big.provenance.sourcesPointer)
    assertResult(1L)(join(r, IdentifierCounters.OversizeOrcidListing))
    assert(!listingOf(r, d4).oversize)
  }

  test("determinism: one RunId gives identical part files; reducer counts give one multiset") {
    val run = new RunIdAllocator().allocate()
    val a = succeeded(identifier("sc4k-c1-a", withOrcid(), run = run))
    val b = succeeded(identifier("sc4k-c1-b", withOrcid(), run = run))
    val same = IdentifierTestSupport.partFiles(a) == IdentifierTestSupport.partFiles(b)
    assert(same, "C1: identical part files")
    val one = succeeded(identifier("sc4k-c3-1", withOrcid(), run = run, reducers = 1))
    val four = succeeded(identifier("sc4k-c3-4", withOrcid(), run = run, reducers = 4))
    def orcidLines(r: IdentifierRunResult) = (indexLines(r).sorted, listingLines(r).sorted)
    assert(orcidLines(one) == orcidLines(a) && orcidLines(four) == orcidLines(a), "C3")
  }

  test("an identifier run with only the ORCID upstream SUCCEEDS: every key is unjoined (J-4)") {
    val r = succeeded(identifier("sc4k-only", Vector(orcidUpstream(fixture.orcid))))
    assertResult(3L)(join(r, IdentifierCounters.OrcidOnlyDoiKeys))
    assertResult(5L)(join(r, IdentifierCounters.OrcidClaimsOrcidOnly))
    assert(listings(r).forall(l => l.observationCount == 0L && l.exactGroupId.isEmpty))
    assert(IdentifierTestSupport.observations(r).isEmpty)
  }

  test("refusals: wrong sources for the role, two ORCID upstreams, before any write") {
    def refused(r: IdentifierRunResult, code: String, contains: String): Unit = {
      assertResult(RunOutcome.Refused, r.detail)(r.outcome)
      assertResult(Some(code), r.detail)(r.refusal)
      assert(r.detail.contains(contains), r.detail)
    }
    val f = fixture
    val openAlexAsOrcid = UpstreamRun(
      UpstreamRole.OrcidClaims,
      f.openAlex.runDir,
      f.openAlex.runId,
      DblpTestSupport.snapshot
    )
    refused(
      identifier("sc4k-wrong-1", Vector(IdentifierTestSupport.upstream(f.dblp), openAlexAsOrcid)),
      IdentifierPipeline.Refusal.UpstreamRefused,
      "WRONG_SOURCE"
    )
    val orcidAsSource = UpstreamRun(
      UpstreamRole.SourceNormalize,
      f.orcid.runDir,
      f.orcid.runId,
      OrcidTestSupport.snapshot
    )
    refused(
      identifier("sc4k-wrong-2", Vector(IdentifierTestSupport.upstream(f.dblp), orcidAsSource)),
      IdentifierPipeline.Refusal.UpstreamRefused,
      "WRONG_SOURCE"
    )
    val twice = identifier("sc4k-twice", Vector(orcidUpstream(f.orcid), orcidUpstream(f.orcid)))
    refused(
      twice,
      IdentifierPipeline.Refusal.UpstreamSetInvalid,
      "at most one upstream run per role"
    )
    assert(!Files.exists(twice.runDir), "a refused run writes nothing")
  }

  test("fail closed: an ORCID upstream withdrawn after the success makes the gate refuse") {
    val copy = IdentifierTestSupport.copyRun(fixture.orcid.runDir, "sc4k-withdraw-orcid")
    val upstreams = withoutOrcid() :+ UpstreamRun(
      UpstreamRole.OrcidClaims,
      copy,
      fixture.orcid.runId,
      OrcidTestSupport.snapshot
    )
    val r = succeeded(identifier("sc4k-withdraw", upstreams))
    assert(IdentifierTestSupport.openIdentifier(r).isRight)
    Files.move(
      copy.resolve(SourcePublicationLayout.CompletionFile),
      copy.resolve("_withdrawn-" + SourcePublicationLayout.CompletionFile)
    )
    IdentifierTestSupport.openIdentifier(r) match {
      case Left(refusal) => assertResult(PublicationRefusal.UpstreamRefused)(refusal.reason)
      case Right(_)      => fail("the gate accepted a run whose ORCID upstream was withdrawn")
    }
  }

  test("the identifier gate opens an ORCID run as ORCID_CLAIMS; the candidate opener refuses it") {
    val gate = PublicationGate.openIdentifierUpstream(
      PipelineTestSupport.localFileSystem,
      UpstreamRole.OrcidClaims,
      SourceType.Orcid,
      PipelineTestSupport.hadoopPath(fixture.orcid.runDir),
      fixture.orcid.runId,
      OrcidTestSupport.snapshot
    )
    assert(gate.isRight)
    val candidateView = PublicationGate.openUpstream(
      PipelineTestSupport.localFileSystem,
      UpstreamRole.OrcidClaims,
      PipelineTestSupport.hadoopPath(fixture.orcid.runDir),
      fixture.orcid.runId,
      OrcidTestSupport.snapshot
    )
    assertResult(Some(PublicationRefusal.WrongSource))(candidateView.left.toOption.map(_.reason))
  }
}
