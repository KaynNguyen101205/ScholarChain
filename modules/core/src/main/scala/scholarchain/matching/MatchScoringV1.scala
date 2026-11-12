package scholarchain.matching

import scholarchain.domain._

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// The pure scoring function of policy `match-scoring-v1` with threshold set `match-thresholds-v1`
// (DRAFT; modules/entity-resolution/policy/match-scoring-v1.md), implemented against the DRAFT bytes
// SHA-256 2fd7c47806f628e62ad8cbaed6c40e12433e9f202ef7a887ea6a0402e9a0b585 (revision R4,
// orchestrator message to order 620) and LA
// 8cb4affa117658d4d4e13f49fb59ff3920f2b55e17b010c233933b69e4041c50. The semantics are
// entity-resolution-engineer's; a change of a rule, weight, threshold, code, rule ID or digest field
// needs a successor label and an ER consult review.
//
// Label constants (record 619 ruling N1): T_A, T_L, T_R, G_S, every weight, code and rule ID below
// are bound to the label. No configuration, flag, property or environment variable selects or
// changes them; configuration may only state the thresholds (MatchScoringConfig).
//
// Pure and deterministic: one candidate, the decision run's Dc values and RunId (provenance only),
// and, for band pairs only, the adjudicator. No other pair, clock, randomness, I/O or environment.
// All decision arithmetic is on 64-bit integers; the one floating-point step is the reported score.
// Shared source for core (Scala 3) and core212 (Scala 2.12).

/** One evaluated group: its name, its sum, its reason codes in order, and whether it fired a named
  * agreement row (section 5.1).
  */
final case class GroupResult(name: String, sum: Long, codes: Vector[String], named: Boolean) {

  /** Section 5.1: a named agreement row and a sum of at least G_S. */
  def supports: Boolean = named && sum >= MatchScoringV1.G_S
}

/** What the tiers saw, for counters and tests. `tier` is 1, 2 or 3 (tier 4 follows tier 3). */
final case class ScoringTrace(
    w: Long,
    groups: Vector[GroupResult],
    supportingGroups: Int,
    sideConflict: Boolean,
    tier: Int,
    decidingRule: String,
    routedToBand: Boolean
)

/** One decision: the `match-decision-v2` record, the trace, and the adjudication record when the
  * pair was routed (the stub's, which is never persisted).
  */
final case class MatchScoringResult(
    decision: MatchDecisionV2,
    trace: ScoringTrace,
    adjudication: Option[LlmAdjudicationRecord]
)

/** The adjudicator's result for one band pair (section 5.4). Only `Stub` is authorized under this
  * label; the live rows are implemented so that the mapping table is tested, and they are reachable
  * only inside this package.
  */
private[matching] sealed abstract class BandResult

private[matching] object BandResult {
  final case class Stub(stub: StubAdjudication) extends BandResult
  final case class Live(
      adjudicationRef: String,
      verdict: RecordedVerdict,
      modelVersion: String,
      promptVersion: String
  ) extends BandResult
  case object NotAdjudicated extends BandResult
}

object MatchScoringV1 {

  // ---- label constants ------------------------------------------------------------------------

  /** Accept threshold on W (section 6). */
  val T_A: Long = 38L

  /** Lower edge of the LLM band on W. */
  val T_L: Long = 9L

  /** Reject threshold on W. */
  val T_R: Long = -9L

  /** Supporting-group minimum (section 5.1). */
  val G_S: Long = 10L

  val PolicyVersion: String = MatchScoringLabel.PolicyVersion
  val ThresholdSetVersion: String = MatchScoringLabel.ThresholdSetVersion

  // ---- reason codes and rule IDs (Appendices A and B) ------------------------------------------

  object Codes {
    val DoiShared = "DOI_SHARED"
    val DoiDisjoint = "DOI_DISJOINT"
    val DoiAbsent = "DOI_ABSENT"
    val OrcidShared = "ORCID_SHARED"
    val OrcidDisjoint = "ORCID_DISJOINT"
    val OrcidAbsent = "ORCID_ABSENT"
    val SideIdConflict = "SIDE_ID_CONFLICT"
    val IdSameEvidenceDifferent = "ID_SAME_EVIDENCE_DIFFERENT"
    val IdDifferentEvidenceSame = "ID_DIFFERENT_EVIDENCE_SAME"
    val NameNotComparable = "NAME_NOT_COMPARABLE"
    val TitleYearAuthorsExact = "TITLE_YEAR_AUTHORS_EXACT"
    val SameWorkSameSlotName = "SAME_WORK_SAME_SLOT_NAME"
    val SingleGroupEvidence = "SINGLE_GROUP_EVIDENCE"
    val SameWorkPositionGuard = "SAME_WORK_POSITION_GUARD"
    val EvidenceNearNeutral = "EVIDENCE_NEAR_NEUTRAL"
    val LlmRouted = "LLM_ROUTED"
    val LlmAbstain = "LLM_ABSTAIN"
    val LlmOfflineStubAbstain = "LLM_OFFLINE_STUB_ABSTAIN"
    val SyntheticOfflineAdjudication = "SYNTHETIC_OFFLINE_ADJUDICATION"
    val LlmReject = "LLM_REJECT"
    val LlmAcceptHeld = "LLM_ACCEPT_HELD"
    val LlmOutputInvalid = "LLM_OUTPUT_INVALID"
    val LlmNotAdjudicated = "LLM_NOT_ADJUDICATED"
  }

  object Rules {
    val WDoiSharedSideConflict = "X-W-DOI-SHARED-SIDE-CONFLICT"
    val WDoiSharedUncorroborated = "X-W-DOI-SHARED-UNCORROBORATED"
    val WDoiShared = "X-W-DOI-SHARED"
    val WDoiDisjointContradicted = "X-W-DOI-DISJOINT-CONTRADICTED"
    val WDoiDisjoint = "X-W-DOI-DISJOINT"
    val MOrcidSharedSideConflict = "X-M-ORCID-SHARED-SIDE-CONFLICT"
    val MOrcidSharedNameIncompatible = "X-M-ORCID-SHARED-NAME-INCOMPATIBLE"
    val MOrcidSharedNameUncomparable = MatchScoringLabel.OrcidNameUncomparableRule
    val MOrcidShared = "X-M-ORCID-SHARED"
    val MOrcidDisjointContradicted = "X-M-ORCID-DISJOINT-CONTRADICTED"
    val MOrcidDisjoint = "X-M-ORCID-DISJOINT"
    val DWorkTitleYearAuthors = "D-W-TITLE-YEAR-AUTHORS"
    val DMentionSameWorkSlotName = "D-M-SAME-WORK-SLOT-NAME"
    val PAccept = "P-ACCEPT"
    val PReject = "P-REJECT"
    val PSingleGroupGuard = "P-SINGLE-GROUP-GUARD"
    val PSideConflictGuard = "P-SIDE-CONFLICT-GUARD"
    val PSameWorkPositionGuard = "P-SAME-WORK-POSITION-GUARD"
    val PLlmBand = "P-LLM-BAND"
    val PUnresolvedBand = "P-UNRESOLVED-BAND"
    val LRouted = "L-ROUTED"
    val LStubAbstain = "L-STUB-ABSTAIN"
    val LAbstain = "L-ABSTAIN"
    val LReject = "L-REJECT"
    val LAcceptHeld = "L-ACCEPT-HELD"
    val LOutputInvalid = "L-OUTPUT-INVALID"
    val LNotAdjudicated = "L-NOT-ADJUDICATED"
  }

  // ---- groups ---------------------------------------------------------------------------------

  private def group(name: String, rows: (Long, String, Boolean)*): GroupResult =
    GroupResult(name, rows.map(_._1).sum, rows.map(_._2).toVector, rows.exists(_._3))

  /** WORK TITLE (section 3.3): the first row that applies. */
  private[matching] def workTitle(f: FeatureView): GroupResult = {
    val row: (Long, String, Boolean) =
      if (f.is("title.tokenUnion", 0)) (0L, "TITLE_NO_TOKENS", false)
      else if (f.is("title.tokensEqual", 1) && f.ge("title.tokenUnion", 3))
        (40L, "TITLE_TOKENS_EQUAL", true)
      else if (f.is("title.tokensEqual", 1)) (10L, "TITLE_TOKENS_EQUAL_SHORT", true)
      else if (f.ratioAtLeast("title.tokenInter", "title.tokenUnion", 9, 10))
        (30L, "TITLE_J_GE_90", true)
      else if (f.ratioAtLeast("title.tokenInter", "title.tokenUnion", 7, 10))
        (15L, "TITLE_J_GE_70", true)
      else if (f.ratioAtLeast("title.tokenInter", "title.tokenUnion", 5, 10))
        (0L, "TITLE_J_GE_50", false)
      else if (f.ratioAtLeast("title.tokenInter", "title.tokenUnion", 3, 10))
        (-20L, "TITLE_J_GE_30", false)
      else (-40L, "TITLE_J_LT_30", false)
    group("TITLE", row)
  }

  /** WORK YEAR (section 3.3). */
  private[matching] def workYear(f: FeatureView): GroupResult = {
    val row: (Long, String, Boolean) =
      if (!f.present("year.distance")) (0L, "YEAR_ABSENT", false)
      else if (f.is("year.distance", 0)) (10L, "YEAR_DIST_0", true)
      else if (f.is("year.distance", 1)) (3L, "YEAR_DIST_1", false)
      else if (f.is("year.distance", 2)) (-5L, "YEAR_DIST_2", false)
      else (-20L, "YEAR_DIST_GE_3", false)
    group("YEAR", row)
  }

  /** WORK AUTHORS (section 3.3): first author, author keys and team size, summed. */
  private[matching] def workAuthors(f: FeatureView): GroupResult = {
    val first: (Long, String, Boolean) =
      if (f.is("authors.firstFamilyEqual", 1)) (10L, "FIRST_FAMILY_EQUAL", true)
      else if (f.is("authors.firstFamilyEqual", 0)) (-10L, "FIRST_FAMILY_DIFFERENT", false)
      else (0L, "FIRST_FAMILY_ABSENT", false)
    val keys: (Long, String, Boolean) =
      if (f.is("authors.keyUnion", 0)) (0L, "AUTHOR_KEYS_NONE", false)
      else if (f.ratioAtLeast("authors.keyInter", "authors.keyUnion", 8, 10))
        (15L, "AUTHOR_J_GE_80", true)
      else if (f.ratioAtLeast("authors.keyInter", "authors.keyUnion", 5, 10))
        (5L, "AUTHOR_J_GE_50", false)
      else if (f.ratioAtLeast("authors.keyInter", "authors.keyUnion", 2, 10))
        (-5L, "AUTHOR_J_GE_20", false)
      else (-20L, "AUTHOR_J_LT_20", false)
    val team: (Long, String, Boolean) =
      (f.value("authors.countLeft"), f.value("authors.countRight")) match {
        case (Some(l), Some(r)) if l != 0L && r != 0L =>
          val d = math.abs(l - r)
          if (d == 0L) (5L, "TEAM_SIZE_EQUAL", false)
          else if (d <= 2L) (0L, "TEAM_SIZE_NEAR", false)
          else (-10L, "TEAM_SIZE_FAR", false)
        case _ => (0L, "TEAM_SIZE_UNKNOWN", false)
      }
    group("AUTHORS", first, keys, team)
  }

  /** MENTION NAME (section 4.3): the first row that applies. */
  private[matching] def mentionName(f: FeatureView): GroupResult = {
    val fe = "name.familyEqual"
    val row: (Long, String, Boolean) =
      if (!f.present(fe)) (0L, "FAMILY_ABSENT", false)
      else if (f.is(fe, 1) && f.is("name.firstGivenEqual", 0))
        (-25L, "FAMILY_EQUAL_GIVEN_DIFFERENT", false)
      else if (f.is(fe, 1) && f.is("name.initialsCompatible", 0))
        (-25L, "FAMILY_EQUAL_INITIALS_INCOMPATIBLE", false)
      else if (f.is("name.foldedEqual", 1)) (25L, "NAME_FOLDED_EQUAL", true)
      else if (f.is(fe, 1) && f.is("name.firstGivenEqual", 1))
        (25L, "FAMILY_AND_GIVEN_EQUAL", true)
      else if (f.is(fe, 1) && f.is("name.initialsCompatible", 1))
        (12L, "FAMILY_EQUAL_INITIALS_COMPATIBLE", true)
      else if (f.is(fe, 1)) (5L, "FAMILY_EQUAL_ONLY", false)
      else if (
        f.is(fe, 0) && f.le("name.familyEditDistance", 1) && f.isNot("name.initialsCompatible", 0)
      ) (5L, "FAMILY_EDIT_1", false)
      else (-30L, "FAMILY_DIFFERENT", false)
    group("NAME", row)
  }

  /** The same-work evidence S of section 4.3. */
  sealed abstract class SameWork
  object SameWork {
    case object Doi extends SameWork
    case object Title extends SameWork
    case object NoneFound extends SameWork
  }

  private[matching] def sameWork(f: FeatureView): SameWork =
    if (f.is("work.exactIdShared", 1)) SameWork.Doi
    else if (
      f.isNot("work.exactIdShared", 0) &&
      f.ratioAtLeast("work.titleTokenInter", "work.titleTokenUnion", 9, 10) &&
      f.ge("work.titleTokenUnion", 3) && f.le("work.yearDistance", 1)
    ) SameWork.Title
    else SameWork.NoneFound

  /** MENTION WORK_CONTEXT (section 4.3): S, then the position row when S is not none. */
  private[matching] def mentionWorkContext(f: FeatureView): GroupResult = {
    val position: (Long, String, Boolean) =
      if (f.sameAs("position.left", "position.right")) (10L, "SAME_POSITION", false)
      else (-5L, "DIFFERENT_POSITION", false)
    sameWork(f) match {
      case SameWork.Doi       => group("WORK_CONTEXT", (20L, "SAME_WORK_DOI", true), position)
      case SameWork.Title     => group("WORK_CONTEXT", (15L, "SAME_WORK_TITLE", true), position)
      case SameWork.NoneFound => group("WORK_CONTEXT", (0L, "DIFFERENT_OR_UNKNOWN_WORK", false))
    }
  }

  /** MENTION COAUTHOR (section 4.3): applies only when S is none. */
  private[matching] def mentionCoauthor(f: FeatureView): GroupResult = {
    val k = "coauthor.keyInter"
    val row: (Long, String, Boolean) =
      if (sameWork(f) != SameWork.NoneFound) (0L, "COAUTHOR_SUBSUMED", false)
      else if (!f.present(k)) (0L, "COAUTHOR_ABSENT", false)
      else if (f.ge(k, 3)) (25L, "COAUTHOR_GE_3", true)
      else if (f.is(k, 2)) (18L, "COAUTHOR_2", true)
      else if (f.is(k, 1)) (10L, "COAUTHOR_1", true)
      else if (f.ge("coauthor.keyUnion", 4)) (-5L, "COAUTHOR_NONE_OF_MANY", false)
      else (0L, "COAUTHOR_NONE", false)
    group("COAUTHOR", row)
  }

  // ---- tiers 1 to 3 ---------------------------------------------------------------------------

  /** The pair after tiers 1 to 3, before any adjudication. */
  private[matching] final case class Evaluation(
      kind: DecisionSubjectKind,
      groups: Vector[GroupResult],
      w: Long,
      sideConflict: Boolean,
      tier: Int,
      rule: String,
      outcome: Option[MatchOutcome],
      path: MatchPath,
      tier1Codes: Vector[String],
      tier2Code: Option[String],
      tier3Code: Option[String]
  ) {
    def supportingGroups: Int = groups.count(_.supports)
    def routed: Boolean = outcome.isEmpty
  }

  private def sideConflict(f: FeatureView): Boolean =
    f.gt("exactId.conflictsLeft", 0) || f.gt("exactId.conflictsRight", 0)

  /** Tier 3 (section 5.1) over group-level values, in table order; None outcome means the band.
    * Returns (rule, outcome, part-(4) code).
    */
  private[matching] def tier3(
      w: Long,
      supportingGroups: Int,
      sideConflict: Boolean,
      sameWorkPositionCase: Boolean
  ): (String, Option[MatchOutcome], Option[String]) =
    if (w >= T_A && supportingGroups >= 2 && !sideConflict && !sameWorkPositionCase)
      (Rules.PAccept, Some(MatchOutcome.Accepted), None)
    else if (w <= T_R) (Rules.PReject, Some(MatchOutcome.Rejected), None)
    else if (w >= T_A && supportingGroups < 2)
      (Rules.PSingleGroupGuard, None, Some(Codes.SingleGroupEvidence))
    else if (w >= T_A && sideConflict) (Rules.PSideConflictGuard, None, None)
    else if (w >= T_A && sameWorkPositionCase)
      (Rules.PSameWorkPositionGuard, None, Some(Codes.SameWorkPositionGuard))
    else if (w >= T_L) (Rules.PLlmBand, None, None)
    else (Rules.PUnresolvedBand, Some(MatchOutcome.Unresolved), Some(Codes.EvidenceNearNeutral))

  private def decided(
      kind: DecisionSubjectKind,
      groups: Vector[GroupResult],
      w: Long,
      side: Boolean,
      tier: Int,
      rule: String,
      outcome: MatchOutcome,
      path: MatchPath,
      tier1Codes: Vector[String],
      tier2Code: Option[String]
  ): Evaluation =
    Evaluation(kind, groups, w, side, tier, rule, Some(outcome), path, tier1Codes, tier2Code, None)

  private def afterTier2(
      kind: DecisionSubjectKind,
      groups: Vector[GroupResult],
      w: Long,
      side: Boolean,
      absentCode: String,
      sameWorkPositionCase: Boolean
  ): Evaluation = {
    val (rule, outcome, code) =
      tier3(w, groups.count(_.supports), side, sameWorkPositionCase)
    Evaluation(
      kind,
      groups,
      w,
      side,
      3,
      rule,
      outcome,
      MatchPath.Probabilistic,
      Vector(absentCode),
      None,
      code
    )
  }

  /** One tier-1 row: (rule, outcome, the rule's part-(2) codes). */
  private[matching] type Tier1Row = (String, MatchOutcome, Vector[String])

  /** WORK tier 1 (section 3.1) over group-level values, in row order; None when tier 1 does not
    * decide. `doiShared` and `doiDisjoint` are "the flag is PRESENT 1"; `title` is the TITLE group
    * sum. Like [[tier3]], the clauses are tested here at their exact boundaries, including values
    * of W that no WORK feature list reaches (W mod 5 is 0 or 3).
    */
  private[matching] def workTier1(
      doiShared: Boolean,
      doiDisjoint: Boolean,
      side: Boolean,
      title: Long,
      w: Long
  ): Option[Tier1Row] =
    if (doiShared) {
      if (side)
        Some(
          (
            Rules.WDoiSharedSideConflict,
            MatchOutcome.Conflict,
            Vector(Codes.DoiShared, Codes.SideIdConflict)
          )
        )
      else if (title == -40L || w <= T_R)
        Some(
          (
            Rules.WDoiSharedUncorroborated,
            MatchOutcome.Conflict,
            Vector(Codes.DoiShared, Codes.IdSameEvidenceDifferent)
          )
        )
      else Some((Rules.WDoiShared, MatchOutcome.Accepted, Vector(Codes.DoiShared)))
    } else if (doiDisjoint) {
      if (w >= T_L)
        Some(
          (
            Rules.WDoiDisjointContradicted,
            MatchOutcome.Conflict,
            Vector(Codes.DoiDisjoint, Codes.IdDifferentEvidenceSame)
          )
        )
      else Some((Rules.WDoiDisjoint, MatchOutcome.Rejected, Vector(Codes.DoiDisjoint)))
    } else None

  /** MENTION tier 1 (section 4.1) over group-level values, in row order; None when tier 1 does not
    * decide. `name` is the NAME group sum. Tested at the exact boundaries, including values of W
    * that no MENTION feature list reaches.
    */
  private[matching] def mentionTier1(
      orcidShared: Boolean,
      orcidDisjoint: Boolean,
      side: Boolean,
      name: Long,
      w: Long
  ): Option[Tier1Row] =
    if (orcidShared) {
      if (side)
        Some(
          (
            Rules.MOrcidSharedSideConflict,
            MatchOutcome.Conflict,
            Vector(Codes.OrcidShared, Codes.SideIdConflict)
          )
        )
      else if (name <= -25L || w <= T_R)
        Some(
          (
            Rules.MOrcidSharedNameIncompatible,
            MatchOutcome.Conflict,
            Vector(Codes.OrcidShared, Codes.IdSameEvidenceDifferent)
          )
        )
      else if (name == 0L)
        Some(
          (
            Rules.MOrcidSharedNameUncomparable,
            MatchOutcome.Unresolved,
            Vector(Codes.OrcidShared, Codes.NameNotComparable)
          )
        )
      else Some((Rules.MOrcidShared, MatchOutcome.Accepted, Vector(Codes.OrcidShared)))
    } else if (orcidDisjoint) {
      if (w >= T_L)
        Some(
          (
            Rules.MOrcidDisjointContradicted,
            MatchOutcome.Conflict,
            Vector(Codes.OrcidDisjoint, Codes.IdDifferentEvidenceSame)
          )
        )
      else Some((Rules.MOrcidDisjoint, MatchOutcome.Rejected, Vector(Codes.OrcidDisjoint)))
    } else None

  /** WORK tiers 1 to 3 (sections 3.1, 3.2, 5.1). */
  private[matching] def evaluateWork(f: FeatureView): Evaluation = {
    val kind = DecisionSubjectKind.WorkWork
    val groups = Vector(workTitle(f), workYear(f), workAuthors(f))
    val w = groups.map(_.sum).sum
    val side = sideConflict(f)
    val title = groups(0).sum
    val tier1 =
      workTier1(f.is("exactId.doiShared", 1), f.is("exactId.doiDisjoint", 1), side, title, w)
    if (tier1.isDefined) {
      val (rule, outcome, codes) = tier1.get
      decided(kind, groups, w, side, 1, rule, outcome, MatchPath.ExactId, codes, None)
    } else if (
      f.is("title.tokensEqual", 1) && f.ge("title.tokenUnion", 4) && f.le("year.distance", 1) &&
      f.is("authors.firstFamilyEqual", 1) && f.sameAs("authors.countLeft", "authors.countRight") &&
      !side
    )
      decided(
        kind,
        groups,
        w,
        side,
        2,
        Rules.DWorkTitleYearAuthors,
        MatchOutcome.Accepted,
        MatchPath.DeterministicBibliographic,
        Vector(Codes.DoiAbsent),
        Some(Codes.TitleYearAuthorsExact)
      )
    else afterTier2(kind, groups, w, side, Codes.DoiAbsent, sameWorkPositionCase = false)
  }

  /** MENTION tiers 1 to 3 (sections 4.1, 4.2, 5.1). */
  private[matching] def evaluateMention(f: FeatureView): Evaluation = {
    val kind = DecisionSubjectKind.MentionMention
    val groups = Vector(mentionName(f), mentionWorkContext(f), mentionCoauthor(f))
    val w = groups.map(_.sum).sum
    val side = sideConflict(f)
    val name = groups(0).sum
    val positionsDiffer = f.differsFrom("position.left", "position.right")
    val tier1 =
      mentionTier1(f.is("exactId.orcidShared", 1), f.is("exactId.orcidDisjoint", 1), side, name, w)
    if (tier1.isDefined) {
      val (rule, outcome, codes) = tier1.get
      decided(kind, groups, w, side, 1, rule, outcome, MatchPath.ExactId, codes, None)
    } else if (
      f.is("work.exactIdShared", 1) && !side &&
      f.sameAs("position.left", "position.right") &&
      f.sameAs("teamSize.left", "teamSize.right") && f.is("name.familyEqual", 1) &&
      f.isNot("name.firstGivenEqual", 0) && f.isNot("name.initialsCompatible", 0) &&
      (f.is("name.foldedEqual", 1) || f.is("name.firstGivenEqual", 1) ||
        f.is("name.initialsCompatible", 1))
    )
      decided(
        kind,
        groups,
        w,
        side,
        2,
        Rules.DMentionSameWorkSlotName,
        MatchOutcome.Accepted,
        MatchPath.DeterministicBibliographic,
        Vector(Codes.OrcidAbsent),
        Some(Codes.SameWorkSameSlotName)
      )
    else
      afterTier2(
        kind,
        groups,
        w,
        side,
        Codes.OrcidAbsent,
        sameWorkPositionCase = sameWork(f) != SameWork.NoneFound && positionsDiffer
      )
  }

  // ---- tier 4 (section 5.4) -------------------------------------------------------------------

  /** Tier 4 of a routed pair: (outcome, path, tier-4 codes, rule IDs after the tier-3 rule,
    * adjudicationRef, verdict token of `inputDigest` field 7, modelVersion, promptVersion).
    */
  private final case class Tier4(
      outcome: MatchOutcome,
      path: MatchPath,
      codes: Vector[String],
      rules: Vector[String],
      ref: Option[String],
      verdictToken: Option[String],
      modelVersion: Option[String],
      promptVersion: Option[String]
  )

  private def tier4(band: BandResult): Tier4 =
    band match {
      case BandResult.Stub(stub) =>
        Tier4(
          MatchOutcome.Unresolved,
          MatchPath.LlmAdjudicated,
          Vector(Codes.LlmRouted, Codes.LlmOfflineStubAbstain, Codes.SyntheticOfflineAdjudication),
          Vector(Rules.LRouted, Rules.LStubAbstain),
          Some(stub.adjudicationRef),
          Some(stub.record.verdict.wire),
          Some(LlmAdjudicationLabel.StubModelVersion),
          Some(LlmAdjudicationLabel.StubPromptVersion)
        )
      case BandResult.Live(ref, verdict, model, prompt) =>
        val (outcome, code, rule) = verdict match {
          case RecordedVerdict.Abstain =>
            (MatchOutcome.Unresolved, Codes.LlmAbstain, Rules.LAbstain)
          case RecordedVerdict.Reject => (MatchOutcome.Rejected, Codes.LlmReject, Rules.LReject)
          case RecordedVerdict.Accept =>
            (MatchOutcome.Unresolved, Codes.LlmAcceptHeld, Rules.LAcceptHeld)
          case RecordedVerdict.Invalid =>
            (MatchOutcome.Unresolved, Codes.LlmOutputInvalid, Rules.LOutputInvalid)
        }
        Tier4(
          outcome,
          MatchPath.LlmAdjudicated,
          Vector(Codes.LlmRouted, code),
          Vector(Rules.LRouted, rule),
          Some(ref),
          Some(verdict.wire),
          Some(model),
          Some(prompt)
        )
      case BandResult.NotAdjudicated =>
        Tier4(
          MatchOutcome.Unresolved,
          MatchPath.Probabilistic,
          Vector(Codes.LlmNotAdjudicated),
          Vector(Rules.LNotAdjudicated),
          None,
          None,
          None,
          None
        )
    }

  // ---- reasonCodes assembly (ISOLATED STEP) -----------------------------------------------------
  //
  // MARKED (work order 620 step B): this one step implements the revised text of order 619, MS
  // section 7 `reasonCodes` and section 3.1 "Side-conflict code rule" (domain B1), as written in the
  // MS DRAFT bytes 2fd7c47806f628e62ad8cbaed6c40e12433e9f202ef7a887ea6a0402e9a0b585 (revision R4,
  // orchestrator message to order 620).
  // Re-check it against the accepted MS bytes before any acceptance.

  /** The six-part order of section 7: (1) group codes in group order; (2) the deciding tier-1
    * rule's codes, or DOI_ABSENT / ORCID_ABSENT, then SIDE_ID_CONFLICT when the pair has a side
    * conflict and it is not already the last tier-1 code (so it occurs exactly once on such a
    * record and never on another); (3) the tier-2 code; (4) the tier-3 part-(4) code; (5) the
    * tier-4 codes; (6) `POINTS=<W>`.
    */
  private[matching] def assembleReasonCodes(
      groups: Vector[GroupResult],
      tier1Codes: Vector[String],
      sideConflict: Boolean,
      tier2Code: Option[String],
      tier3Code: Option[String],
      tier4Codes: Vector[String],
      w: Long
  ): Vector[String] = {
    val part2 =
      if (sideConflict && !tier1Codes.lastOption.contains(Codes.SideIdConflict))
        tier1Codes :+ Codes.SideIdConflict
      else tier1Codes
    groups.flatMap(_.codes) ++ part2 ++ tier2Code.toVector ++ tier3Code.toVector ++ tier4Codes :+
      MatchScore.pointsCode(w)
  }

  // ---- the decision ---------------------------------------------------------------------------

  /** The exact-ID flag pair of a kind: (shared, disjoint). */
  private def exactIdFlags(kind: SourceSubjectKind): (String, String) =
    if (kind == SourceSubjectKind.Work) ("exactId.doiShared", "exactId.doiDisjoint")
    else ("exactId.orcidShared", "exactId.orcidDisjoint")

  /** Part of check 3 (record 673 reading 1, ER consult record 685 finding 1): candidate-features-v1
    * defines the second exact-ID flag of a kind "as" the first (catalog section 3 entries 6 and 7,
    * section 4 entries 9 and 10), with the same inputs and the same MISSING-by-side rule, so the
    * two flags always share a status, and when both are PRESENT they are complements. A pair with
    * unequal statuses (PRESENT with MISSING_*, or two different MISSING_* statuses), or both
    * PRESENT with a sum other than 1 (0/0 or 1/1), is not a list the catalog allows. The candidate
    * codec checks each entry alone and accepts such a list, so this check is the one that refuses
    * it. It runs after the per-entry check, so both flags are in the list with allowed statuses.
    */
  private[matching] def flagPairProblem(candidate: MatchCandidate): Option[String] = {
    val (shared, disjoint) = exactIdFlags(candidate.subjectKind)
    def flag(name: String): Option[CandidateFeature] = candidate.features.find(_.name == name)
    (flag(shared), flag(disjoint)) match {
      case (Some(s), Some(d)) if s.status != d.status =>
        Some(
          shared + " is " + s.status.wire + " and " + disjoint + " is " + d.status.wire +
            "; the exact-ID flags of one identifier must have equal status"
        )
      case (Some(s), Some(d)) =>
        (s.value, d.value) match {
          case (Some(sv), Some(dv)) if sv + dv != 1L =>
            Some(
              shared + " and " + disjoint + " are both PRESENT with values " + sv + " and " + dv +
                "; PRESENT flags of one identifier must be complements"
            )
          case _ => None
        }
      case _ => None
    }
  }

  /** The Left checks of section 9, "Precedence of the Left results", in its order, before any tier,
    * group sum or adjudicator call; the first failure decides and carries exactly one code: (1)
    * CANDIDATE_LABEL_MISMATCH, (2) UNSUPPORTED_FEATURE_SET, (3) INVALID_FEATURE_LIST: no catalog
    * for the kind, a list that is not the catalog, exact-ID flags of unequal status, or
    * non-complementary PRESENT exact-ID flags.
    */
  private def admit(candidate: MatchCandidate, inputs: DecisionInputs): Option[MatchingRefusal] =
    if (
      candidate.blockingPolicyVersion != inputs.blockingPolicyVersion ||
      candidate.featureSetVersion != inputs.featureSetVersion
    )
      Some(
        MatchingRefusal(
          MatchingRefusal.CandidateLabelMismatch,
          "the candidate's blockingPolicyVersion or featureSetVersion differs from Dc's candidate entry"
        )
      )
    else if (
      inputs.blockingPolicyVersion != MatchScoringLabel.BlockingPolicyVersion ||
      inputs.featureSetVersion != MatchScoringLabel.FeatureSetVersion
    )
      Some(
        MatchingRefusal(
          MatchingRefusal.UnsupportedFeatureSet,
          "match-scoring-v1 reads only (" + MatchScoringLabel.BlockingPolicyVersion + ", " +
            MatchScoringLabel.FeatureSetVersion + ") candidates"
        )
      )
    else if (MatchScoringDigest.decisionKind(candidate.subjectKind).isEmpty)
      Some(
        MatchingRefusal(
          MatchingRefusal.InvalidFeatureList,
          "the candidate-features-v1 catalog has no entry for the candidate's kind"
        )
      )
    else {
      val problems = MatchCandidate.featureProblems(
        inputs.featureSetVersion,
        candidate.subjectKind,
        candidate.features
      )
      if (problems.nonEmpty)
        Some(MatchingRefusal.fromErrors(MatchingRefusal.InvalidFeatureList, problems))
      else flagPairProblem(candidate).map(MatchingRefusal(MatchingRefusal.InvalidFeatureList, _))
    }

  /** Tiers 1 to 3 of an admitted candidate. */
  private[matching] def evaluate(candidate: MatchCandidate): Evaluation = {
    val f = new FeatureView(candidate.features)
    if (candidate.subjectKind == SourceSubjectKind.Work) evaluateWork(f) else evaluateMention(f)
  }

  /** The decision of one published candidate of a decision run, under the offline stub (the only
    * adjudicator this label authorizes; `llm-adjudication-v1` section 5). A Left is INTEGRITY
    * `DECISION_NOT_PRODUCED` for J10, never a skipped candidate (section 9).
    */
  def decide(
      candidate: MatchCandidate,
      inputs: DecisionInputs,
      decisionRunId: RunId
  ): Either[MatchingRefusal, MatchScoringResult] =
    decideWith(
      candidate,
      inputs,
      decisionRunId,
      () =>
        OfflineStubAdjudicator
          .forCandidate(candidate, inputs, decisionRunId)
          .map(BandResult.Stub(_))
    )

  /** The decision with a given band adjudicator, called at most once and only for a routed pair. */
  private[matching] def decideWith(
      candidate: MatchCandidate,
      inputs: DecisionInputs,
      decisionRunId: RunId,
      adjudicator: () => Either[MatchingRefusal, BandResult]
  ): Either[MatchingRefusal, MatchScoringResult] =
    if (candidate == null || inputs == null || decisionRunId == null)
      Left(MatchingRefusal.invalid("null argument"))
    else
      admit(candidate, inputs) match {
        case Some(refusal) => Left(refusal)
        case None          =>
          val ev = evaluate(candidate)
          val band: Either[MatchingRefusal, Option[BandResult]] =
            if (ev.routed) adjudicator().map(Some(_)) else Right(None)
          band.flatMap(b => build(candidate, inputs, decisionRunId, ev, b))
      }

  private def build(
      candidate: MatchCandidate,
      inputs: DecisionInputs,
      decisionRunId: RunId,
      ev: Evaluation,
      band: Option[BandResult]
  ): Either[MatchingRefusal, MatchScoringResult] = {
    val t4 = band.map(tier4)
    val outcome = ev.outcome.getOrElse(t4.map(_.outcome).getOrElse(MatchOutcome.Unresolved))
    val path = t4.map(_.path).getOrElse(ev.path)
    val rules = Vector(ev.rule) ++ t4.map(_.rules).getOrElse(Vector.empty)
    val reasonCodes = assembleReasonCodes(
      ev.groups,
      ev.tier1Codes,
      ev.sideConflict,
      ev.tier2Code,
      ev.tier3Code,
      t4.map(_.codes).getOrElse(Vector.empty),
      ev.w
    )
    val score =
      if (outcome == MatchOutcome.Accepted || outcome == MatchOutcome.Rejected)
        Some(MatchScore.score(ev.w))
      else None
    val ref = t4.flatMap(_.ref)
    val notBuilt = (es: Vector[ValidationError]) =>
      MatchingRefusal.fromErrors(MatchingRefusal.DecisionNotBuilt, es)
    for {
      digest <- MatchScoringDigest
        .forCandidate(candidate, inputs, ref, t4.flatMap(_.verdictToken))
        .left
        .map(notBuilt)
      prov <- Provenance
        .create(
          MatchScoringLabel.DecisionProducer,
          Vector(candidate.left, candidate.right),
          None,
          decisionRunId,
          Some(PolicyVersion),
          t4.flatMap(_.modelVersion),
          t4.flatMap(_.promptVersion),
          None
        )
        .left
        .map(notBuilt)
      decision <- MatchDecisionV2
        .pair(
          ev.kind,
          candidate.leftId,
          candidate.rightId,
          outcome,
          path,
          candidate.candidateId,
          PolicyVersion,
          inputs.dblpSnapshot,
          inputs.openalexSnapshot,
          digest,
          rules,
          DecisionScoring(
            reasonCodes,
            candidate.features,
            score,
            Some(ThresholdSetVersion),
            ref,
            candidate.exactGroupIds,
            candidate.exactConflictIds
          ),
          prov
        )
        .left
        .map(notBuilt)
    } yield MatchScoringResult(
      decision,
      ScoringTrace(
        ev.w,
        ev.groups,
        ev.supportingGroups,
        ev.sideConflict,
        ev.tier,
        ev.rule,
        ev.routed
      ),
      band.collect { case BandResult.Stub(stub) => stub.record }
    )
  }
}
