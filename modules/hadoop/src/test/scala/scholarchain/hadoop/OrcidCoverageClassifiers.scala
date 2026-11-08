package scholarchain.hadoop

// Phase 4K (work order 4K-J34-HE-2, finding FIND-1). The classifiers of policy
// `orcid-doi-listing-join-v1` as pure functions over plain inputs, so every class, state, category
// and identity can be driven on SYNTHETIC values (policy §10 S-4). `LocalOrcidCoverageReport` derives
// these inputs from the gated REAL runs and calls the same functions; its entry point and refusals
// R-1 to R-8 are unchanged. Test classpath only. Inputs may hold iDs or DOIs in memory; no function
// here prints or writes anything.
object OrcidCoverageClassifiers {

  // ---- §9.1 pair states ---------------------------------------------------------------------

  val NotRetrieved = "PAIR_NOT_RETRIEVED"
  val RetrievedNotTracked = "PAIR_RETRIEVED_NOT_TRACKED"
  val ObservedNotPublished = "PAIR_OBSERVED_NOT_PUBLISHED"
  val ListedAsOwnDoi = "PAIR_LISTED_AS_OWN_DOI"
  val ListingUndetermined = "PAIR_LISTING_UNDETERMINED"
  val NotListedAsOwn = "PAIR_NOT_LISTED_AS_OWN"

  /** The six states, in the policy's first-match order. */
  val States: Vector[String] = Vector(
    NotRetrieved,
    RetrievedNotTracked,
    ObservedNotPublished,
    ListedAsOwnDoi,
    ListingUndetermined,
    NotListedAsOwn
  )

  /** The manifest's `execution.records`: the recorded ordinals, the stopped record and its outcome,
    * and the skipped range with its reason.
    */
  final case class Acquisition(
      okRecorded: Vector[Long],
      stoppedRecord: Option[Long],
      stoppedOutcome: Option[String],
      skipped: Option[(Long, Long, String)]
  ) {
    def isStopped(ordinal: Long): Boolean = stoppedRecord.contains(ordinal)
    def isSkipped(ordinal: Long): Boolean =
      skipped.exists { case (first, last, _) => ordinal >= first && ordinal <= last }
  }

  /** A holder's sidecar record: `keptGroupCount`, `nonAnchorGroupCount`, `trackedCapExcluded`. */
  final case class SidecarRecord(kept: Long, nonAnchor: Long, capExcluded: Boolean)

  /** The facts §9.1 reads for one pair (h, d).
    *
    * @param ordinal
    *   h's record ordinal (its position in the frozen cohort order, from 1)
    * @param record
    *   h's sidecar record, when the sidecar has one
    * @param observedNotPublished
    *   h's tracked line produced no published J02 record (refused, or in a bundle conflict)
    * @param listed
    *   some indexed claim of h has DOI d, in k(d)
    * @param undetermined
    *   some published claim of h is MALFORMED or CONFLICT
    */
  final case class PairFacts(
      ordinal: Long,
      record: Option[SidecarRecord],
      observedNotPublished: Boolean,
      listed: Boolean,
      undetermined: Boolean
  )

  /** One pair's state, with its outcome (state 1) or C-O qualifier (state 6). */
  final case class PairState(state: String, detail: Option[String]) {

    /** `PAIR_NOT_RETRIEVED(<outcome>)` for state 1, as §9.1 names it; the state name otherwise. */
    def label: String =
      if (state == NotRetrieved) state + "(" + detail.getOrElse("") + ")" else state
  }

  /** The C-O qualifier of a sidecar record (§7). */
  def qualifier(r: SidecarRecord): String =
    if (r.kept == 0L && r.nonAnchor == 0L) "EMPTY_WORKS_LIST"
    else if (r.kept == 0L) "NO_ANCHOR_GROUP"
    else "ANCHOR_GROUP_NOT_OWN"

  /** §9.1, first match wins. Left("R-7") when the facts fit no state: an ordinal neither stopped,
    * skipped nor recorded, or a recorded ordinal with no sidecar record.
    */
  def pairState(acquisition: Acquisition, f: PairFacts): Either[String, PairState] =
    if (acquisition.isStopped(f.ordinal)) Right(PairState(NotRetrieved, acquisition.stoppedOutcome))
    else if (acquisition.isSkipped(f.ordinal))
      Right(PairState(NotRetrieved, acquisition.skipped.map(_._3)))
    else if (!acquisition.okRecorded.contains(f.ordinal)) Left("R-7")
    else
      f.record match {
        case None                              => Left("R-7")
        case Some(r) if r.capExcluded          => Right(PairState(RetrievedNotTracked, None))
        case Some(_) if f.observedNotPublished => Right(PairState(ObservedNotPublished, None))
        case Some(_) if f.listed               => Right(PairState(ListedAsOwnDoi, None))
        case Some(_) if f.undetermined         => Right(PairState(ListingUndetermined, None))
        case Some(r) => Right(PairState(NotListedAsOwn, Some(qualifier(r))))
      }

  private def countBy(values: Vector[String]): Map[String, Long] =
    values.groupBy(identity).map { case (k, v) => k -> v.size.toLong }

  /** The six states, each with its count (0 included). */
  def stateCounts(states: Vector[PairState]): Map[String, Long] =
    States.map(s => s -> states.count(_.state == s).toLong).toMap

  /** F-18 (finding FIND-2): state 1 split by outcome as `PAIR_NOT_RETRIEVED(<outcome>)`, the other
    * five states by name with 0 included.
    */
  def f18(states: Vector[PairState]): Map[String, Long] =
    countBy(states.filter(_.state == NotRetrieved).map(_.label)) ++
      States.filter(_ != NotRetrieved).map(s => s -> states.count(_.state == s).toLong)

  /** F-10: the state-1 pairs by outcome. */
  def notRetrievedBy(states: Vector[PairState]): Map[String, Long] =
    countBy(states.filter(_.state == NotRetrieved).map(_.detail.getOrElse("")))

  /** The state-6 pairs by C-O qualifier. */
  def qualifierCounts(states: Vector[PairState]): Map[String, Long] =
    countBy(states.filter(_.state == NotListedAsOwn).map(_.detail.getOrElse("")))

  // ---- §8.3 year classes ----------------------------------------------------------------------

  val YearClasses: Vector[String] = Vector(
    "SOURCE_NOT_IN_RUN",
    "NOT_JOINED",
    "AMBIGUOUS_KEY",
    "REPEATED",
    "DIFFERS",
    "ORCID_ONLY",
    "OTHER_ONLY",
    "BOTH_ABSENT"
  )

  /** §8.3 for one (listing, source), in the counting run c(d, s), first match wins.
    *
    * @param listingYear
    *   the listing's year
    * @param bound
    *   whether s is bound in c(d, s)
    * @param subjectYears
    *   one entry per distinct subject of W_s(d) in c(d, s): its stored year
    */
  def yearClass(
      listingYear: Option[Int],
      bound: Boolean,
      subjectYears: Vector[Option[Int]]
  ): String =
    if (!bound) "SOURCE_NOT_IN_RUN"
    else if (subjectYears.isEmpty) "NOT_JOINED"
    else if (subjectYears.size >= 2) "AMBIGUOUS_KEY"
    else
      (listingYear, subjectYears.head) match {
        case (Some(a), Some(b)) => if (a == b) "REPEATED" else "DIFFERS"
        case (Some(_), None)    => "ORCID_ONLY"
        case (None, Some(_))    => "OTHER_ONLY"
        case (None, None)       => "BOTH_ABSENT"
      }

  /** `NEWLY_SUPPLIED` for one listing. `consulted` holds, for each source bound in its counting
    * run, the years of W_s(d) there (empty when no subject carries d).
    */
  def newlySupplied(listingYear: Option[Int], consulted: Vector[Vector[Option[Int]]]): Boolean = {
    val joined = consulted.filter(_.nonEmpty)
    listingYear.isDefined && joined.nonEmpty && joined.forall(_.forall(_.isEmpty))
  }

  /** `ORCID_INTERNAL_DIFFERS` for one key: the holders with two or more listings on it whose
    * present years differ. `listings` holds (holder, year), one per listing.
    */
  def internalDiffers(listings: Vector[(String, Option[Int])]): Long =
    listings
      .groupBy(_._1)
      .count { case (_, ls) => ls.flatMap(_._2).distinct.size >= 2 }
      .toLong

  // ---- J-2, J-3, J-4 --------------------------------------------------------------------------

  /** The structural classes of one key: J-2 (two or more holders), J-3 (listings beyond the first
    * of a holder) and J-4 (no subject carries the key in the run).
    */
  final case class KeyClasses(multiHolder: Boolean, repeatListings: Long, unjoined: Boolean)

  /** `holders` holds one entry per listing of the key. */
  def keyClasses(holders: Vector[String], subjectCount: Long): KeyClasses = {
    val distinct = holders.distinct.size.toLong
    KeyClasses(distinct >= 2L, holders.size.toLong - distinct, subjectCount == 0L)
  }

  // ---- §11 key reference ----------------------------------------------------------------------

  /** The tracked reference of one key (policy §11; work orders 4K-J34-HE-2 FIND-3 and 4K-J34-HE-3
    * FIND-4), the ID once:
    *   - a J04 group: its `eig1:` group ID;
    *   - exactly one subject, of DBLP or OpenAlex: that work ID (`dblp:…` or `openalex:…`);
    *   - anything else, a single Crossref subject or no subject included: None, because a Crossref
    *     work ID embeds the DOI and the key is then referred to by an ordinal or a hash only.
    *
    * @param subjects
    *   the distinct (source type, subject ID) pairs that carry the key in k(d)
    */
  def keyReference(
      groupId: Option[String],
      subjects: Vector[(scholarchain.domain.SourceType, String)]
  ): Option[String] =
    groupId.orElse(subjects.distinct match {
      case Vector((source, subject))
          if source == scholarchain.domain.SourceType.Dblp ||
            source == scholarchain.domain.SourceType.OpenAlex =>
        Some(subject)
      case _ => None
    })

  // ---- J-5: the 4H J5 conditions beside an attachment ----------------------------------------

  /** One `doi` J04 group of a Crossref run, as `dblp-crossref-field-comparison-v1` §4.2 reads it:
    * its DBLP and Crossref member subjects (DS and CS). An oversize group lists no member.
    */
  final case class J5Group(
      run: String,
      value: String,
      dblpSubjects: Vector[String],
      crossrefSubjects: Vector[String],
      oversize: Boolean
  )

  /** One `doi` J04 conflict of a Crossref run: its source type, its subjects and the values it
    * names (`normalizedValue` and `normalizedValues`). An oversize conflict lists no subject.
    */
  final case class J5Conflict(
      run: String,
      sourceType: scholarchain.domain.SourceType,
      subjectIds: Vector[String],
      values: Vector[String],
      oversize: Boolean
  )

  /** The two Crossref identifier runs' `doi` facts.
    *
    * @param dblpKeys
    *   DK(w) of each DBLP work w in B: (its run, its work ID, the values of its DBLP DOI
    *   observations in that run)
    */
  final case class J5World(
      s1Run: String,
      s2Run: String,
      groups: Vector[J5Group],
      dblpKeys: Vector[(String, String, Vector[String])],
      conflicts: Vector[J5Conflict]
  )

  /** The J5 conditions (a) to (e) on one value d, as counts of what names d, or NOT_EVALUATED with
    * a reason when the run outputs cannot decide them. Flags and counts only; no value.
    */
  final case class J5Result(
      status: String,
      reason: Option[String],
      a: Long,
      b: Long,
      c: Long,
      d: Long,
      e: Long
  ) {
    def j5Doi: Boolean = a + b + c + d + e > 0L
  }

  /** `dblp-crossref-field-comparison-v1` §4.2 (a) to (e) for the value `d`, over the two Crossref
    * runs. (a) and (b) count the `doi` groups with value d whose DS, or CS, has two or more
    * subjects. (c) counts the DBLP works in B with two or more DOI keys, d among them, and at least
    * one key that is the value of a Crossref-bearing group in the work's run. (d) counts the
    * Crossref subjects that are in CS of an IR-S2 group with DBLP members and of an IR-S1 group
    * with DBLP members, where one of the two groups has value d. (e) counts the `doi` conflicts
    * that list a DBLP work in B or a Crossref work and name d. An oversize group or conflict lists
    * no member or subject, so then the result is NOT_EVALUATED.
    */
  def j5(d: String, w: J5World): J5Result =
    if (w.groups.exists(_.oversize))
      J5Result("NOT_EVALUATED", Some("an oversize doi group lists no member"), 0L, 0L, 0L, 0L, 0L)
    else if (w.conflicts.exists(_.oversize))
      J5Result(
        "NOT_EVALUATED",
        Some("an oversize doi conflict lists no subject"),
        0L,
        0L,
        0L,
        0L,
        0L
      )
    else {
      val ofD = w.groups.filter(_.value == d)
      val a = ofD.count(_.dblpSubjects.distinct.size >= 2).toLong
      val b = ofD.count(_.crossrefSubjects.distinct.size >= 2).toLong
      def crossrefBearing(run: String, value: String) =
        w.groups.exists(g => g.run == run && g.value == value && g.crossrefSubjects.nonEmpty)
      val c = w.dblpKeys.count { case (run, _, keys) =>
        val dk = keys.distinct
        dk.size >= 2 && dk.contains(d) && dk.exists(v => crossrefBearing(run, v))
      }.toLong
      val crossrefSubjects = w.groups.flatMap(_.crossrefSubjects).distinct
      val dd = crossrefSubjects.count { cs =>
        val g1 = w.groups.filter(g =>
          g.run == w.s2Run && g.crossrefSubjects.contains(cs) && g.dblpSubjects.nonEmpty
        )
        val g2 = w.groups.filter(g =>
          g.run == w.s1Run && g.crossrefSubjects.contains(cs) && g.dblpSubjects.nonEmpty
        )
        g1.nonEmpty && g2.nonEmpty && (g1 ++ g2).exists(_.value == d)
      }.toLong
      val inB = w.dblpKeys.map(_._2).toSet
      val e = w.conflicts.count { x =>
        val lists =
          (x.sourceType == scholarchain.domain.SourceType.Dblp && x.subjectIds.exists(inB)) ||
            (x.sourceType == scholarchain.domain.SourceType.Crossref && x.subjectIds.nonEmpty)
        lists && x.values.contains(d)
      }.toLong
      J5Result("EVALUATED", None, a, b, c, dd, e)
    }

  // ---- §7 categories --------------------------------------------------------------------------

  /** The J03 status counts of one run. */
  final case class StatusCounts(
      one: Long,
      none: Long,
      noneNonSelf: Long,
      malformed: Long,
      conflict: Long,
      redacted: Long,
      read: Long
  ) {
    def n0: Long = none - noneNonSelf
    def nr: Long = noneNonSelf

    def asMap: Map[String, Long] = Map(
      "ONE" -> one,
      "C-N" -> none,
      "N-0" -> n0,
      "N-R" -> nr,
      "C-M" -> malformed,
      "C-C" -> conflict,
      "C-R" -> redacted
    )
  }

  /** C-X: the distinct indexed (holder, anchor DOI) listings that are not in P. */
  def outsidePairs(listings: Vector[(String, String)], pairs: Set[(String, String)]): Long =
    listings.distinct.count(p => !pairs(p)).toLong

  /** The §7 categories, each on its own; none is summed into another. */
  final case class Categories(
      malformed: Long,
      conflicting: Long,
      missing: Long,
      missingN0: Long,
      missingNR: Long,
      nonAnchor: Long,
      observedNotPublishedIds: Long,
      unresolvedIds: Long,
      unresolvedPairs: Long,
      notTrackedIds: Long,
      notTrackedPairs: Long,
      undeterminedPairs: Long,
      notListedPairs: Long,
      notListedQualifiers: Map[String, Long],
      outsidePairs: Long
  )

  /** @param observedNotPublishedIds
    *   C-J: tracked recorded iDs whose line produced no published record
    * @param unresolvedIds
    *   C-U: the stopped and skipped iDs
    * @param capExcludedIds
    *   C-T: the cap-excluded iDs
    */
  def categories(
      status: StatusCounts,
      states: Vector[PairState],
      observedNotPublishedIds: Long,
      unresolvedIds: Long,
      capExcludedIds: Long,
      outside: Long
  ): Categories = {
    val c = stateCounts(states)
    Categories(
      status.malformed,
      status.conflict,
      status.none,
      status.n0,
      status.nr,
      status.redacted,
      observedNotPublishedIds,
      unresolvedIds,
      c(NotRetrieved),
      capExcludedIds,
      c(RetrievedNotTracked),
      c(ListingUndetermined),
      c(NotListedAsOwn),
      qualifierCounts(states),
      outside
    )
  }

  // ---- §9.3 identities ------------------------------------------------------------------------

  /** Every number the §9.3 identities compare.
    *
    * @param perRun
    *   the J03 status counts of each real run, in the order IR-S1-CR-O, IR-S2-CR-O, IR-S2-OA-O
    * @param keyListingCounts
    *   `|L(d)|` of each key, taken once in k(d)
    * @param yearClassSums
    *   for each source, the sum of its §8.3 classes over the listings
    */
  final case class IdentityFacts(
      cohort: Long,
      manifestN: Long,
      okRecorded: Long,
      capExcluded: Long,
      stopped: Long,
      skipped: Long,
      attempted: Long,
      okRecordedOrdinals: Long,
      trackedRecords: Long,
      pairs: Long,
      states: Vector[PairState],
      pairsOfStoppedOrSkipped: Long,
      pairsOfCapExcluded: Long,
      pairsOfTracked: Long,
      published: Long,
      perRun: Vector[StatusCounts],
      keyListingCounts: Vector[Long],
      listedClaims: Long,
      f15: Long,
      f16: Long,
      f17: Long,
      yearClassSums: Vector[Long]
  )

  /** The names of the §9.3 identities, in order. */
  val IdentityNames: Vector[String] = Vector(
    "F-3 = F-6 + F-9 + F-7 + F-8",
    "F-5 = F-6 + F-9 + F-7",
    "F-4 = sum of the F-18 states",
    "state 1 = F-10 = the pairs of the F-7 and F-8 iDs",
    "state 2 = the pairs of the F-9 iDs",
    "states 3 to 6 = the pairs of the F-11 records' holders",
    "|ok_recorded| = F-6 + F-9 = F-11 + F-9",
    "J03 ORCID claims read = J02 PUBLISHED_CLAIMS = F-14 + C-N + C-M + C-C + C-R, per run",
    "N-0 + N-R = C-N",
    "F-12, F-13 and F-14 are equal across the three runs",
    "sum of |L(d)| over keys in k(d) = F-14; F-16 = F-15",
    "F-16 = F-17",
    "per source, the year classes sum to F-14"
  )

  /** Each §9.3 identity and whether it holds. */
  def identities(f: IdentityFacts): Vector[(String, Boolean)] = {
    val c = stateCounts(f.states)
    val f14 = f.perRun.headOption.map(_.one).getOrElse(-1L)
    val holds = Vector(
      f.cohort == f.okRecorded + f.capExcluded + f.stopped + f.skipped && f.cohort == f.manifestN,
      f.attempted == f.okRecorded + f.capExcluded + f.stopped,
      c.values.sum == f.pairs && f18(f.states).values.sum == f.pairs,
      c(NotRetrieved) == notRetrievedBy(f.states).values.sum &&
        c(NotRetrieved) == f.pairsOfStoppedOrSkipped,
      c(RetrievedNotTracked) == f.pairsOfCapExcluded,
      c(ObservedNotPublished) + c(ListedAsOwnDoi) + c(ListingUndetermined) + c(NotListedAsOwn) ==
        f.pairsOfTracked,
      f.okRecordedOrdinals == f.okRecorded + f.capExcluded && f.trackedRecords == f.okRecorded,
      f.perRun.nonEmpty && f.perRun.forall(s =>
        s.read == f.published && s.read == s.one + s.none + s.malformed + s.conflict + s.redacted
      ),
      f.perRun.forall(s => s.n0 >= 0L && s.n0 + s.nr == s.none),
      f.perRun.forall(_ == f.perRun.head),
      f.keyListingCounts.sum == f14 && f.listedClaims == f14 && f.f16 == f.f15,
      f.f16 == f.f17,
      f.yearClassSums.forall(_ == f14)
    )
    IdentityNames.zip(holds)
  }

  /** R-7 when any identity fails; nothing is adjusted. */
  def refusal(identities: Vector[(String, Boolean)]): Option[String] =
    if (identities.forall(_._2)) None else Some("R-7")
}
