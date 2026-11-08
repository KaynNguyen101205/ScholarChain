package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

// Phase 4K (work order 4K-J34-HE-2, finding FIND-1). SYNTHETIC, without Hadoop: the classifiers
// of policy orcid-doi-listing-join-v1, driven on plain SYNTHETIC values (policy §10 S-4). Every
// §9.1 pair state (state 1 per outcome), every §7 category, every §8.3 year class, NEWLY_SUPPLIED,
// ORCID_INTERNAL_DIFFERS, J-2, J-3 and J-4 has a case, and each §9.3 identity is broken on purpose
// once and refuses R-7. Values follow §10 S-3: OrcidTestSupport's synthetic iDs (never the cohort's
// or the sentinel) and DOIs under the test prefix only. These cases are not data and are never
// summed with a REAL figure.
class LocalOrcidCoverageClassifiersSpec extends AnyFunSuite {
  import OrcidCoverageClassifiers.*

  private val h1 = OrcidTestSupport.syntheticId(21)
  private val h2 = OrcidTestSupport.syntheticId(22)
  private val h3 = OrcidTestSupport.syntheticId(23)
  private val dA = OrcidIdentifierTestSupport.doi("pa")
  private val dB = OrcidIdentifierTestSupport.doi("pb")

  // SYNTHETIC acquisition: recorded 1 to 6 and 10; 7 stopped BODY_OVER_CAP; 8 and 9 skipped.
  private val acquisition =
    Acquisition(
      Vector(1L, 2L, 3L, 4L, 5L, 6L, 10L),
      Some(7L),
      Some("BODY_OVER_CAP"),
      Some((8L, 9L, "AFTER_STOP"))
    )

  private val tracked = SidecarRecord(kept = 1L, nonAnchor = 3L, capExcluded = false)

  private def facts(
      ordinal: Long,
      record: Option[SidecarRecord] = Some(tracked),
      observedNotPublished: Boolean = false,
      listed: Boolean = false,
      undetermined: Boolean = false
  ) = PairFacts(ordinal, record, observedNotPublished, listed, undetermined)

  private def state(f: PairFacts): PairState =
    pairState(acquisition, f).fold(r => fail(r), identity)

  test("SYNTHETIC §9.1: states 1 to 6, state 1 per outcome, state 6 per qualifier") {
    assertResult(PairState(NotRetrieved, Some("BODY_OVER_CAP")))(state(facts(7L, None)))
    assertResult(PairState(NotRetrieved, Some("AFTER_STOP")))(state(facts(8L, None)))
    assertResult("PAIR_NOT_RETRIEVED(AFTER_STOP)")(state(facts(9L, None)).label)
    assertResult(PairState(RetrievedNotTracked, None))(
      state(facts(2L, Some(tracked.copy(capExcluded = true)), observedNotPublished = true))
    )
    assertResult(PairState(ObservedNotPublished, None))(
      state(facts(1L, observedNotPublished = true, listed = true))
    )
    assertResult(PairState(ListedAsOwnDoi, None))(
      state(facts(3L, listed = true, undetermined = true))
    )
    assertResult(PairState(ListingUndetermined, None))(state(facts(4L, undetermined = true)))
    assertResult(PairState(NotListedAsOwn, Some("EMPTY_WORKS_LIST")))(
      state(facts(5L, Some(SidecarRecord(0L, 0L, false))))
    )
    assertResult(PairState(NotListedAsOwn, Some("NO_ANCHOR_GROUP")))(
      state(facts(6L, Some(SidecarRecord(0L, 2L, false))))
    )
    assertResult(PairState(NotListedAsOwn, Some("ANCHOR_GROUP_NOT_OWN")))(state(facts(10L)))
  }

  test("SYNTHETIC §9.1: facts that fit no state refuse R-7") {
    assertResult(Left("R-7"))(pairState(acquisition, facts(11L)))
    assertResult(Left("R-7"))(pairState(acquisition, facts(3L, record = None)))
  }

  private val allStates: Vector[PairState] =
    Vector(7L, 8L, 9L).map(o => state(facts(o, None))) ++ Vector(
      state(facts(2L, Some(tracked.copy(capExcluded = true)))),
      state(facts(1L, observedNotPublished = true)),
      state(facts(3L, listed = true)),
      state(facts(4L, undetermined = true)),
      state(facts(5L, Some(SidecarRecord(0L, 0L, false)))),
      state(facts(10L))
    )

  test("SYNTHETIC F-18 and F-10: state 1 is split by outcome; F-10 stays by outcome") {
    assertResult(
      Map(
        "PAIR_NOT_RETRIEVED(BODY_OVER_CAP)" -> 1L,
        "PAIR_NOT_RETRIEVED(AFTER_STOP)" -> 2L,
        RetrievedNotTracked -> 1L,
        ObservedNotPublished -> 1L,
        ListedAsOwnDoi -> 1L,
        ListingUndetermined -> 1L,
        NotListedAsOwn -> 2L
      )
    )(f18(allStates))
    assertResult(Map("BODY_OVER_CAP" -> 1L, "AFTER_STOP" -> 2L))(notRetrievedBy(allStates))
    assertResult(3L)(stateCounts(allStates)(NotRetrieved))
    assertResult(Map("EMPTY_WORKS_LIST" -> 1L, "ANCHOR_GROUP_NOT_OWN" -> 1L))(
      qualifierCounts(allStates)
    )
  }

  test("SYNTHETIC §7: every category on its own, C-N split into N-0 and N-R, and C-X") {
    val status = StatusCounts(
      one = 2L,
      none = 3L,
      noneNonSelf = 1L,
      malformed = 1L,
      conflict = 1L,
      redacted = 1L,
      read = 8L
    )
    val outside = outsidePairs(Vector((h1, dA), (h1, dA), (h2, dB), (h3, dA)), Set((h1, dA)))
    assertResult(2L)(outside)
    val c = categories(
      status,
      allStates,
      observedNotPublishedIds = 1L,
      unresolvedIds = 3L,
      capExcludedIds = 1L,
      outside = outside
    )
    assertResult(
      Categories(
        malformed = 1L,
        conflicting = 1L,
        missing = 3L,
        missingN0 = 2L,
        missingNR = 1L,
        nonAnchor = 1L,
        observedNotPublishedIds = 1L,
        unresolvedIds = 3L,
        unresolvedPairs = 3L,
        notTrackedIds = 1L,
        notTrackedPairs = 1L,
        undeterminedPairs = 1L,
        notListedPairs = 2L,
        notListedQualifiers = Map("EMPTY_WORKS_LIST" -> 1L, "ANCHOR_GROUP_NOT_OWN" -> 1L),
        outsidePairs = 2L
      )
    )(c)
  }

  test("SYNTHETIC §8.3: every year class, first match wins") {
    val cases = Vector(
      (Some(2018), false, Vector(Some(2018))) -> "SOURCE_NOT_IN_RUN",
      (Some(2018), true, Vector.empty) -> "NOT_JOINED",
      (Some(2018), true, Vector(Some(2018), Some(2018))) -> "AMBIGUOUS_KEY",
      (Some(2018), true, Vector(Some(2018))) -> "REPEATED",
      (Some(2018), true, Vector(Some(2019))) -> "DIFFERS",
      (Some(2018), true, Vector(None)) -> "ORCID_ONLY",
      (None, true, Vector(Some(2019))) -> "OTHER_ONLY",
      (None, true, Vector(None)) -> "BOTH_ABSENT"
    )
    cases.foreach { case ((year, bound, subjects), expected) =>
      assertResult(expected, expected)(yearClass(year, bound, subjects))
    }
    assertResult(YearClasses.toSet)(cases.map(_._2).toSet)
  }

  test("SYNTHETIC NEWLY_SUPPLIED: a present year where every joined subject has none") {
    assert(newlySupplied(Some(2018), Vector(Vector(None), Vector.empty)))
    assert(newlySupplied(Some(2018), Vector(Vector(None, None))))
    assert(!newlySupplied(None, Vector(Vector(None))))
    assert(!newlySupplied(Some(2018), Vector(Vector(None), Vector(Some(2018)))))
    assert(!newlySupplied(Some(2018), Vector(Vector.empty)))
    assert(!newlySupplied(Some(2018), Vector.empty))
  }

  test("SYNTHETIC ORCID_INTERNAL_DIFFERS: one holder's listings on one key with different years") {
    val listings = Vector(
      h1 -> Some(2018),
      h1 -> Some(2019),
      h2 -> Some(2018),
      h2 -> Some(2018),
      h3 -> None,
      h3 -> Some(2017)
    )
    assertResult(1L)(internalDiffers(listings))
    assertResult(0L)(internalDiffers(Vector(h1 -> Some(2018))))
  }

  test("SYNTHETIC J-2, J-3 and J-4: multi-holder, repeat listings and an unjoined key") {
    assertResult(KeyClasses(multiHolder = true, repeatListings = 1L, unjoined = true))(
      keyClasses(Vector(h1, h1, h2), subjectCount = 0L)
    )
    assertResult(KeyClasses(multiHolder = false, repeatListings = 0L, unjoined = false))(
      keyClasses(Vector(h1), subjectCount = 2L)
    )
  }

  test("SYNTHETIC §11 key reference: a group, one DBLP, one OpenAlex, otherwise null") {
    import scholarchain.domain.SourceType
    val group = "eig1:" + "a" * 64
    val dblp = (SourceType.Dblp, "dblp:conf/sc4k/W1")
    val openAlex = (SourceType.OpenAlex, "openalex:W9100001")
    val crossref = (SourceType.Crossref, "crossref:" + dA)
    assertResult(Some(group))(keyReference(Some(group), Vector(dblp, crossref)))
    assertResult(Some("dblp:conf/sc4k/W1"))(keyReference(None, Vector(dblp)))
    assertResult(Some("dblp:conf/sc4k/W1"))(keyReference(None, Vector(dblp, dblp)))
    assertResult(Some("openalex:W9100001"))(keyReference(None, Vector(openAlex)))
    assertResult(None)(keyReference(None, Vector(crossref)))
    assertResult(None)(keyReference(None, Vector.empty))
    assertResult(None)(keyReference(None, Vector(dblp, openAlex)))
  }

  // ---- J-5: the 4H J5 conditions (a) to (e) -----------------------------------------------------

  private val S1 = "IR-S1-CR-O"
  private val S2 = "IR-S2-CR-O"
  private val w1 = "dblp:conf/sc4k/J1"
  private val w2 = "dblp:conf/sc4k/J2"
  private val c1 = "crossref:" + dA
  private val c2 = "crossref:" + dB

  /** A SYNTHETIC world where dA is carried once by DBLP and once by Crossref in S1: no condition.
    */
  private val clean = J5World(
    S1,
    S2,
    Vector(J5Group(S1, dA, Vector(w1), Vector(c1), oversize = false)),
    Vector((S1, w1, Vector(dA))),
    Vector.empty
  )

  private def j5Of(world: J5World): J5Result = j5(dA, world)

  test("SYNTHETIC J-5 none: a DOI group of one DBLP and one Crossref work names no J5 condition") {
    assertResult(J5Result("EVALUATED", None, 0L, 0L, 0L, 0L, 0L))(j5Of(clean))
    assert(!j5Of(clean).j5Doi)
  }

  test("SYNTHETIC J-5 (a) and (b): two DBLP, or two Crossref, subjects in the DOI group") {
    val a = clean.copy(groups = Vector(J5Group(S1, dA, Vector(w1, w2), Vector(c1), false)))
    assertResult((1L, 0L))((j5Of(a).a, j5Of(a).b))
    val b = clean.copy(groups = Vector(J5Group(S1, dA, Vector(w1), Vector(c1, c2), false)))
    assertResult((0L, 1L))((j5Of(b).a, j5Of(b).b))
    assert(j5Of(a).j5Doi && j5Of(b).j5Doi)
  }

  test("SYNTHETIC J-5 (c): a multi-DOI DBLP work with a Crossref-bearing key names every key") {
    val c = clean.copy(
      groups = Vector(J5Group(S1, dB, Vector(w1), Vector(c2), false)),
      dblpKeys = Vector((S1, w1, Vector(dA, dB)))
    )
    assertResult(1L)(j5Of(c).c)
    val notBearing = c.copy(groups = Vector(J5Group(S1, dB, Vector(w1), Vector.empty, false)))
    assertResult(0L)(j5Of(notBearing).c)
  }

  test("SYNTHETIC J-5 (d): one Crossref work in DBLP-bearing groups of both runs") {
    val d = clean.copy(
      groups = Vector(
        J5Group(S1, dA, Vector(w1), Vector(c1), false),
        J5Group(S2, dB, Vector(w2), Vector(c1), false)
      )
    )
    assertResult(1L)(j5Of(d).d)
    assertResult(1L)(j5(dB, d).d)
    val oneRun = d.copy(groups = d.groups.take(1))
    assertResult(0L)(j5Of(oneRun).d)
  }

  test("SYNTHETIC J-5 (e): a doi conflict listing a DBLP work in B or a Crossref work names d") {
    val dblpConflict = clean.copy(
      conflicts = Vector(
        J5Conflict(S1, scholarchain.domain.SourceType.Dblp, Vector(w1), Vector(dA, dB), false)
      )
    )
    assertResult(1L)(j5Of(dblpConflict).e)
    val crossrefConflict = clean.copy(
      conflicts = Vector(
        J5Conflict(S2, scholarchain.domain.SourceType.Crossref, Vector(c1), Vector(dA), false)
      )
    )
    assertResult(1L)(j5Of(crossrefConflict).e)
    val notInB = clean.copy(
      conflicts =
        Vector(J5Conflict(S1, scholarchain.domain.SourceType.Dblp, Vector(w2), Vector(dA), false))
    )
    assertResult(0L)(j5Of(notInB).e)
  }

  test("SYNTHETIC J-5 NOT_EVALUATED: an oversize group or conflict lists no member") {
    val group = clean.copy(groups = Vector(J5Group(S1, dA, Vector.empty, Vector.empty, true)))
    assertResult(("NOT_EVALUATED", true))((j5Of(group).status, j5Of(group).reason.isDefined))
    val conflict = clean.copy(
      conflicts = Vector(
        J5Conflict(S1, scholarchain.domain.SourceType.Dblp, Vector.empty, Vector.empty, true)
      )
    )
    assertResult("NOT_EVALUATED")(j5Of(conflict).status)
  }

  // ---- §9.3 identities --------------------------------------------------------------------------

  // A SYNTHETIC consistent world: 12 iDs (1 recorded, 1 cap-excluded, 1 stopped, 9 skipped), 13
  // pairs (the recorded iD has two), 3 runs that agree, one listing key.
  private val worldStates: Vector[PairState] =
    Vector(PairState(NotRetrieved, Some("BODY_OVER_CAP"))) ++
      Vector.fill(9)(PairState(NotRetrieved, Some("AFTER_STOP"))) ++
      Vector(
        PairState(RetrievedNotTracked, None),
        PairState(ListedAsOwnDoi, None),
        PairState(NotListedAsOwn, Some("ANCHOR_GROUP_NOT_OWN"))
      )

  private val run = StatusCounts(
    one = 1L,
    none = 1L,
    noneNonSelf = 1L,
    malformed = 1L,
    conflict = 0L,
    redacted = 0L,
    read = 3L
  )

  private val world = IdentityFacts(
    cohort = 12L,
    manifestN = 12L,
    okRecorded = 1L,
    capExcluded = 1L,
    stopped = 1L,
    skipped = 9L,
    attempted = 3L,
    okRecordedOrdinals = 2L,
    trackedRecords = 1L,
    pairs = 13L,
    states = worldStates,
    pairsOfStoppedOrSkipped = 10L,
    pairsOfCapExcluded = 1L,
    pairsOfTracked = 2L,
    published = 3L,
    perRun = Vector(run, run, run),
    keyListingCounts = Vector(1L),
    listedClaims = 1L,
    f15 = 1L,
    f16 = 1L,
    f17 = 1L,
    yearClassSums = Vector(1L, 1L, 1L)
  )

  test("SYNTHETIC §9.3: every identity holds on a consistent world, with no refusal") {
    val ids = identities(world)
    assertResult(IdentityNames)(ids.map(_._1))
    assert(ids.forall(_._2), ids.filterNot(_._2).map(_._1))
    assertResult(None)(refusal(ids))
  }

  test("SYNTHETIC §9.3: each identity broken on purpose fails alone and refuses R-7") {
    val broken = Vector(
      world.copy(cohort = 13L),
      world.copy(attempted = 4L),
      world.copy(pairs = 14L),
      world.copy(pairsOfStoppedOrSkipped = 9L),
      world.copy(pairsOfCapExcluded = 0L),
      world.copy(pairsOfTracked = 3L),
      world.copy(okRecordedOrdinals = 3L),
      world.copy(published = 4L),
      world.copy(perRun = Vector.fill(3)(run.copy(noneNonSelf = 2L))),
      world.copy(perRun = Vector(run, run, run.copy(none = 0L, noneNonSelf = 0L, malformed = 2L))),
      world.copy(listedClaims = 2L),
      world.copy(f17 = 2L),
      world.copy(yearClassSums = Vector(1L, 0L, 1L))
    )
    assertResult(IdentityNames.size)(broken.size)
    broken.zipWithIndex.foreach { case (facts, i) =>
      val ids = identities(facts)
      val failing = ids.zipWithIndex.collect { case ((name, false), j) => j }
      assertResult(Vector(i), IdentityNames(i))(failing)
      assertResult(Some("R-7"), IdentityNames(i))(refusal(ids))
    }
  }
}
