package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.SourceSubjectKind

import CandidateTestSupport.*

// P2 of 19, verbatim meaning: the cap counts each mention's distinct cross-source partners after
// deduplication across blocks and before withholding; works have no cap; a mention above the cap
// gets one candidate-overflow-v1 record; EVERY candidate with that mention on either side, and
// its links, is withheld from the published candidates and links; withheld pairs stay only in the
// internal staged outputs; each withheld candidate is counted once; the run succeeds. Withheld
// candidates are NOT negative match decisions. SYNTHETIC fixture: the four Smith mentions each
// have two partners; Jones and White one each.
class CandidateCapSpec extends AnyFunSuite {

  private def smithIds(r: CandidateRunResult): Set[String] =
    staged(r)
      .filter(c => c.subjectKind == SourceSubjectKind.Mention && c.blockCount >= 1)
      .groupBy(identity)
      .keySet
      .flatMap(c => Vector(c.leftId, c.rightId))
      .filter(id => staged(r).count(c => c.leftId == id || c.rightId == id) == 2)

  test("at the cap: a mention with exactly cap partners overflows nothing") {
    val r = succeeded(runCandidate("cap-at", main, Blocking(1000, 2, 100)))
    assertResult(Vector.empty)(overflow(r))
    assertResult(8)(candidates(r).size)
    assertResult(0L)(counter(r, CandidateJobNames.Cap, CandidateCounters.WithheldPair))
  }

  test("one above the cap: every candidate of an overflowing mention is withheld, counted once") {
    val r = succeeded(runCandidate("cap-above", main, Blocking(1000, 1, 100)))
    val smiths = smithIds(r)
    assertResult(4)(smiths.size)
    val over = overflow(r)
    assertResult(smiths)(over.map(_.subjectId).toSet)
    assert(over.forall(o => o.distinctCandidates == 2L && o.withheldPairs == 2L && o.cap == 1))
    val published = candidates(r)
    assert(published.forall(c => !smiths(c.leftId) && !smiths(c.rightId)))
    assertResult(4, "two work pairs and the Jones and White pairs stay")(published.size)
    assertResult(8, "the staged output keeps every candidate")(staged(r).size)
    // Four withheld candidates; (dA1, oA2) and (dA2, oA1) have both sides over the cap and are
    // counted once each, not twice.
    assertResult(4L)(counter(r, CandidateJobNames.Cap, CandidateCounters.WithheldPair))
    assertResult(4L)(counter(r, CandidateJobNames.Cap, CandidateCounters.CandidateOverflow))
    assertResult(4L)(
      counter(
        r,
        CandidateJobNames.Cap,
        CandidateCounters.withoutCandidate("OVER_CAP", SourceSubjectKind.Mention)
      )
    )
    val report = r.coverage.get
    assertResult((8L, 4L, 4L, 4L))(
      (
        report.stagedCandidates,
        report.keptCandidates,
        report.withheldPairs,
        report.overflowSubjects
      )
    )
    val outcome = outcomeText(r)
    assert(outcome.contains("\"withheldPairs\":4"), outcome)
    assert(outcome.contains("\"overflowSubjects\":4"), outcome)
  }

  test("works have no cap: a cap of 1 never withholds a work pair") {
    val r = succeeded(runCandidate("cap-works", main, Blocking(1000, 1, 100)))
    assertResult(2)(candidates(r).count(_.subjectKind == SourceSubjectKind.Work))
    assert(overflow(r).forall(_.subjectKind == SourceSubjectKind.Mention))
  }

  test("withheld pointer-form candidates' links are not published (A-1)") {
    val r = succeeded(
      runCandidate(
        "cap-links",
        main,
        Blocking(1000, 1, 100),
        testBounds.copy(maxInlineBlockIds = 1)
      )
    )
    val stagedPointer = staged(r).filter(_.isPointerForm)
    assert(stagedPointer.nonEmpty)
    val kept = candidates(r).map(_.candidateId).toSet
    assert(links(r).forall(l => kept(l.candidateId)), "every published link names a kept candidate")
    val withheldLinks = stagedPointer.filterNot(c => kept(c.candidateId)).map(_.blockCount).sum
    assert(withheldLinks > 0L)
    assertResult(withheldLinks)(counter(r, CandidateJobNames.Cap, CandidateCounters.WithheldLink))
    assertResult(candidates(r).filter(_.isPointerForm).map(_.blockCount).sum)(links(r).size.toLong)
    assertResult(r.coverage.get.withheldLinks)(withheldLinks)
  }

  test("partners left without a candidate are counted by reason and kind") {
    val up = upstreams(
      "cap-partners",
      openAlex = openAlexWorks :+ openAlexWork(
        "W3",
        "Unrelated Matter",
        2017,
        None,
        Vector("Al Smith" -> None)
      )
    )
    // "Al Smith" shares R1|smith|a too: each DBLP Smith now has three partners, and with a cap of
    // 2 both DBLP Smith mentions overflow. W3's Smith has only DBLP Smith partners, so all of its
    // partners are withheld.
    val r = succeeded(runCandidate("cap-partners-run", up, Blocking(1000, 2, 100)))
    val c = report(r, CandidateJobNames.Cap)
    assertResult(2L)(c.counter(CandidateCounters.CandidateOverflow))
    assert(
      c.counter(
        CandidateCounters.withoutCandidate("ALL_PARTNERS_WITHHELD", SourceSubjectKind.Mention)
      ) >= 1L
    )
    assert(c.counter(CandidateCounters.PartnersWithWithheld) >= 1L)
    assertResult(c.counter(CandidateCounters.CapSubjectsIn))(
      c.counter(CandidateCounters.SubjectsWithCandidate) +
        CandidateCounters.WithoutCandidate.map(c.counter).sum
    )
  }
}
