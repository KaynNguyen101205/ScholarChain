package scholarchain.adversarial.hadoop

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import OrcidIdentifierAdversarialSupport._

// SYNTHETIC (spec cases; not data): ORCID claims through J02 -> J03 -> J04 (test-engineer, work order
// 4K-J34-TE-2). Expectations come from policy orcid-doi-listing-join-v1 (f782546d) sections 4, 5 and
// 7 and from the counter meanings in JOBS.md "Phase 4K: ORCID claims", never from hadoop-engineer's
// specs. Every iD and DOI here is SYNTHETIC (policy S-3) and is checked absent from the tracked
// samples. Owner of any failure: hadoop-engineer.
//
// Holder H1 lists, one summary per group: A (DBLP only), B (Crossref only), C (DBLP + Crossref),
// E (one DBLP work carrying E at two paths), F (no source: ORCID only, a non-anchor DOI), A again
// (J-3 repeat), a MALFORMED self DOI, a CONFLICT (two self DOIs), a NONE with no ID (N-0), a NONE
// with a part-of DOI only (N-R), and a redacted DOI (C-R). Holder H2 lists C (J-2 multi-holder).
class OrcidIdentifierSyntheticAdversarialSpec extends AnyFunSuite {

  private val H1 = synOrcid(1)
  private val H2 = synOrcid(2)
  private val A = synDoi("a")
  private val B = synDoi("b")
  private val C = synDoi("c")
  private val E = synDoi("e")
  private val F = synDoi("f")
  private val G = synDoi("g")
  private val Hh = synDoi("h")
  private val I = synDoi("i")
  private val Redacted = OrcidRedaction.DoiPrefix + "adv1"

  private val h1Groups: Seq[Seq[Summary]] = Seq(
    Seq(Summary(101, self = Seq(Some(A)))),
    Seq(Summary(102, self = Seq(Some(B)))),
    Seq(Summary(103, self = Seq(Some(C)), year = Some(2019))),
    Seq(Summary(104, self = Seq(Some(E)))),
    Seq(Summary(105, self = Seq(Some(F)), year = None)),
    Seq(Summary(106, self = Seq(Some(A)), year = Some(2020))),
    Seq(Summary(107, self = Seq(Some("not-a-doi")))),
    Seq(Summary(108, self = Seq(Some(G), Some(Hh)))),
    Seq(Summary(109)),
    Seq(Summary(110, nonSelf = Seq(I))),
    Seq(Summary(111, self = Seq(Some(Redacted))))
  )
  private val h2Groups: Seq[Seq[Summary]] = Seq(Seq(Summary(201, self = Seq(Some(C)))))

  private lazy val orcid = orcidRun(
    "orcid-syn-j02",
    Vector(
      inputLine(H1, worksBody(H1, h1Groups)),
      inputLine(H2, worksBody(H2, h2Groups))
    )
  )

  private lazy val dblp = ids.requireSucceeded(
    ids.dblpUpstream(
      "orcid-syn-dblp",
      Vector(
        ids.dblpRecord(
          "conf/advorc/A",
          Seq("Ann Syn" -> None),
          Seq("ee" -> ("https://doi.org/" + A))
        ),
        ids.dblpRecord(
          "conf/advorc/C",
          Seq("Cy Syn" -> None),
          Seq("ee" -> ("https://doi.org/" + C))
        ),
        ids.dblpRecord(
          "conf/advorc/E",
          Seq("Eve Syn" -> None),
          Seq("ee" -> ("https://doi.org/" + E), "ee" -> ("https://dx.doi.org/" + E))
        ),
        ids.dblpRecord("conf/advorc/Z", Seq("Zed Syn" -> None))
      )
    )
  )

  private lazy val crossref = {
    val (root, input) = SourceAdversarialSupport.stage(
      "orcid-syn-crossref",
      ids.utf8(Vector(B, C).map(d => CrossrefAdversarialSupport.cr(d) + "\n").mkString)
    )
    ids.requireSucceeded(
      SourceAdversarialSupport.runParams(
        root,
        SourceAdversarialSupport.paramsFor(
          root,
          input,
          snapshot = CrossrefAdversarialSupport.CrSnapshot,
          source = SourceType.Crossref
        )
      )
    )
  }

  private lazy val openAlex = {
    import CandidateAdversarialSupport.{W, a, openAlexLine}
    ids.requireSucceeded(
      ids.sourceUpstream(
        "orcid-syn-openalex",
        Vector(
          openAlexLine(W("W7399000001", "Synthetic OA", Some(2021), Vector(a("Oz Syn")), Vector(B)))
        )
      )
    )
  }

  private lazy val runId = ids.freshRunId()
  private lazy val withCr = requireOk(
    runWith(
      "orcid-syn-ir-cr",
      Vector(ids.up(dblp), ids.up(crossref), orcidRole(orcid)),
      SourceType.Crossref,
      runId
    )
  )
  private lazy val baseCr = requireOk(
    runWith(
      "orcid-syn-ir-cr-base",
      Vector(ids.up(dblp), ids.up(crossref)),
      SourceType.Crossref,
      runId
    )
  )
  private lazy val withOa = requireOk(
    runWith("orcid-syn-ir-oa", Vector(ids.up(dblp), ids.up(openAlex), orcidRole(orcid)))
  )

  private def listingsOf(r: ids.IRun): Map[String, OrcidDoiListingRecord] =
    listingRecords(lines(r, ids.Join, IdentifierOutputs.OrcidDoiListings))
      .map(l => l.normalizedValue -> l)
      .toMap

  private def obsOf(r: ids.IRun): Vector[ExactIdentifierObservation] =
    observations(lines(r, ids.Index, IdentifierOutputs.Observations))

  private def counterDiffs(r: ids.IRun, job: String, want: Map[String, Long]): Vector[String] = {
    val c = outcomeCounters(r.runDir, job)
    want.toVector.sorted.collect {
      case (n, w) if c.getOrElse(n, 0L) != w => s"$n expected $w got ${c.getOrElse(n, 0L)}"
    }
  }

  test("SYNTHETIC: the synthetic iDs and DOIs occur in no tracked sample (policy S-3)") {
    val values = Vector(H1, H2, SynPrefix)
    val hits = values.count(v => trackedSampleTexts.exists(_.contains(v.toLowerCase)))
    assertResult(0)(hits)
    assert(H1 != OrcidRedaction.OtherIdSentinel && H2 != OrcidRedaction.OtherIdSentinel)
  }

  test("SYNTHETIC: J02 publishes the 12 claims of the two holders, with the expected statuses") {
    val claims = orcidLines(orcid, SourceOutputs.Claims)
      .map(l => OrcidWorkClaim.read(l).fold(_ => fail("claim"), identity))
    assertResult(12)(claims.size)
    val byStatus = claims.groupBy(_.doiStatus.wire).map { case (k, v) => k -> v.size }
    assertResult(Map("ONE" -> 8, "MALFORMED" -> 1, "CONFLICT" -> 1, "NONE" -> 2))(byStatus)
  }

  test(
    "SYNTHETIC: J03 counts each DOI status separately and indexes only ONE claims with a joinable DOI"
  ) {
    val want = Map(
      "INPUT_ORCID_CLAIMS" -> 12L,
      "ORCID_CLAIMS_INDEXED" -> 7L,
      "ORCID_CLAIMS_REDACTED_DOI" -> 1L,
      "ORCID_CLAIMS_DOI_NONE" -> 2L,
      "ORCID_CLAIMS_DOI_NONE_NON_SELF" -> 1L,
      "ORCID_CLAIMS_DOI_MALFORMED" -> 1L,
      "ORCID_CLAIMS_DOI_CONFLICT" -> 1L,
      "ORCID_CLAIMS_WITH_NON_SELF_DOI" -> 1L,
      "PUBLISHED_ORCID_INDEX" -> 7L
    )
    assertResult(Vector.empty)(counterDiffs(withCr, ids.Index, want))
    val idx = indexRecords(lines(withCr, ids.Index, IdentifierOutputs.OrcidDoiIndex))
    assertResult(7)(idx.size)
    val keys = idx.map(_.normalizedValue).toSet
    val ok =
      keys == Set(A, B, C, E, F) && idx.forall(r => r.claim.joinableDoi.contains(r.normalizedValue))
    assert(ok, "the index holds exactly the joinable ONE claims, keyed by their joinableDoi")
    assert(!keys.contains(Redacted), "a redacted DOI is never indexed (C-R)")
    assert(keys.contains(F), "a non-anchor DOI is indexed in a SYNTHETIC run (R-5 is REAL only)")
  }

  test(
    "SYNTHETIC: J03 INPUT and ACCEPTED rise by 12; every other C5 counter equals the run without ORCID"
  ) {
    val diffs = Vector(ids.Index, ids.Join).flatMap { job =>
      val w = outcomeCounters(withCr.runDir, job).filterNot(kv => OrcidCounterNames(kv._1))
      val b = outcomeCounters(baseCr.runDir, job)
      val delta =
        if (job == ids.Index) Map("INPUT" -> 12L, "ACCEPTED" -> 12L) else Map.empty[String, Long]
      (w.keySet ++ b.keySet).toVector.sorted.collect {
        case k if w.getOrElse(k, 0L) != b.getOrElse(k, 0L) + delta.getOrElse(k, 0L) =>
          s"$job $k with=${w.getOrElse(k, 0L)} without=${b.getOrElse(k, 0L)}"
      }
    }
    assertResult(Vector.empty)(diffs)
  }

  test("SYNTHETIC: every C5 part file is byte-identical with and without the ORCID upstream") {
    val w = c5Parts(withCr.runDir, withCr.runId)
    val b = c5Parts(baseCr.runDir, baseCr.runId)
    assert(w.nonEmpty)
    assertResult(b.keySet)(w.keySet)
    assertResult(Vector.empty)(w.keys.toVector.sorted.filter(k => w(k) != b(k)))
  }

  test("SYNTHETIC: J04 counters: 5 keys, J-2 and J-3 counted, F unjoined (J-4)") {
    val want = Map(
      "ORCID_INDEX_READ" -> 7L,
      "ORCID_LISTINGS_JOINED" -> 7L,
      "ORCID_DOI_KEYS" -> 5L,
      "ORCID_DOI_KEYS_WITH_DBLP" -> 3L,
      "ORCID_DOI_KEYS_WITH_CROSSREF" -> 2L,
      "ORCID_DOI_KEYS_WITH_OPENALEX" -> 0L,
      "ORCID_ONLY_DOI_KEYS" -> 1L,
      "ORCID_DOI_KEYS_MULTI_HOLDER" -> 1L,
      "ORCID_REPEAT_LISTINGS" -> 1L,
      "ORCID_CLAIMS_WITH_DBLP_WORK" -> 5L,
      "ORCID_CLAIMS_ORCID_ONLY" -> 1L,
      "OVERSIZE_ORCID_LISTING" -> 0L
    )
    assertResult(Vector.empty)(counterDiffs(withCr, ids.Join, want))
  }

  test(
    "SYNTHETIC: the attachment of each key: group, single subject, least observation ID, or none"
  ) {
    val l = listingsOf(withCr)
    assertResult(Set(A, B, C, E, F))(l.keySet)
    val obs = obsOf(withCr).filter(_.namespace == IdentifierNamespace.Doi)
    def obsIds(d: String) = obs.filter(_.normalizedValue == d).map(_.observationId.value)
    val grpC = groups(lines(withCr, ids.Join, IdentifierOutputs.Groups))
      .filter(g => g.namespace == IdentifierNamespace.Doi && g.normalizedValue == C)
    val eIds = obsIds(E)
    // eio1 IDs are ASCII, so UnsignedUtf8 order is String order here; checked, not assumed.
    assert(eIds.forall(_.forall(_ < 0x80)))
    val least = if (eIds.isEmpty) "" else eIds.min
    val checks = Vector(
      "A: one DBLP subject, its observation" ->
        (l(A).subjectCount == 1L && l(A).exactGroupId.isEmpty &&
          l(A).attachmentObservationId.toVector == obsIds(A)),
      "B: one Crossref subject, its observation" ->
        (l(B).subjectCount == 1L && l(B).attachmentObservationId.toVector == obsIds(B) &&
          l(B).sources.exists(s => s.sourceType == SourceType.Crossref && s.subjects == 1L)),
      "C: the C5 group's eig1, no observation attachment" ->
        (grpC.size == 1 && l(C).exactGroupId.contains(grpC.head.groupId.value) &&
          l(C).attachmentObservationId.isEmpty && l(C).subjectCount == 2L),
      "C: the C5 group has 2 members; listings are never members (J-1)" ->
        (grpC.headOption.exists(g => g.memberCount == 2L && g.subjectCount == 2L)),
      "E: one subject at two paths, the least observation ID" ->
        (eIds.size == 2 && l(E).subjectCount == 1L && l(E).observationCount == 2L &&
          l(E).attachmentObservationId.contains(least)),
      "F: no subject, no group, no observation (J-4)" ->
        (l(F).observationCount == 0L && l(F).subjectCount == 0L && l(F).exactGroupId.isEmpty &&
          l(F).attachmentObservationId.isEmpty && l(F).observations.isEmpty)
    )
    measure(
      "SYNTHETIC attachments " + checks
        .map { case (n, ok) =>
          n.takeWhile(_ != ':') + "=" + (if (ok) "MATCH" else "MISMATCH")
        }
        .mkString(" ")
    )
    assertResult(Vector.empty)(checks.filterNot(_._2).map(_._1))
  }

  test("SYNTHETIC: J-2 and J-3: holders and listings per key, all kept, years as listed") {
    val l = listingsOf(withCr)
    val checks = Vector(
      "C has 2 holders and 2 listings" -> (l(C).holderCount == 2L && l(C).listingCount == 2L),
      "A has 1 holder and 2 listings (repeat kept)" ->
        (l(A).holderCount == 1L && l(A).listingCount == 2L &&
          l(A).listings.map(_.putCodeOrdinal).distinct.size == 2),
      "the listed years are the claims' years" ->
        (l(A).listings.flatMap(_.year).toSet == Set(2021, 2020) && l(F).listings
          .forall(_.year.isEmpty)),
      "members are the holders, with ORCID provenance" ->
        (l(C).listings.map(_.orcid).toSet == Set(H1, H2) &&
          l.values
            .flatMap(_.listings)
            .forall(m =>
              m.snapshot == LabelOrcid && m.originRunId == orcid.runId && m.originPolicyVersion == OrcidPolicy
            ))
    )
    assertResult(Vector.empty)(checks.filterNot(_._2).map(_._1))
  }

  test("SYNTHETIC: no C5 record comes from a claim, no conflict names ORCID, no holder is a key") {
    val obs = obsOf(withCr)
    val cfl = lines(withCr, ids.Join, IdentifierOutputs.Conflicts)
      .map(x => ExactIdentifierConflict.read(x).fold(_ => fail("conflict"), identity))
    val ok = obs.forall(_.source.sourceType != SourceType.Orcid) &&
      obs.forall(o => o.normalizedValue != H1 && o.normalizedValue != H2) &&
      cfl.forall(_.sourceType != SourceType.Orcid)
    assert(ok, "an ORCID claim reached a C5 record")
  }

  test("SYNTHETIC: with OpenAlex as the source, the B key joins an OpenAlex work") {
    val want = Map(
      "ORCID_DOI_KEYS" -> 5L,
      "ORCID_DOI_KEYS_WITH_DBLP" -> 3L,
      "ORCID_DOI_KEYS_WITH_CROSSREF" -> 0L,
      "ORCID_DOI_KEYS_WITH_OPENALEX" -> 1L,
      "ORCID_ONLY_DOI_KEYS" -> 1L
    )
    assertResult(Vector.empty)(counterDiffs(withOa, ids.Join, want))
    val l = listingsOf(withOa)
    val ok = l(B).sources.exists(s => s.sourceType == SourceType.OpenAlex && s.subjects == 1L) &&
      l(B).attachmentObservationId.isDefined && l(C).subjectCount == 1L && l(C).exactGroupId.isEmpty
    assert(ok, "the OpenAlex run's B and C attachments are not as the policy states")
  }
}
