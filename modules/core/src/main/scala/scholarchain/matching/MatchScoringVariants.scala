package scholarchain.matching

import scholarchain.domain._

// ---- Phase 5A additions (additive only; work order 5A-DOM-R8, record 778, Part A) -----------------
//
// Guard-variant evaluation for the threshold-sensitivity ablation of policy `er-evaluation-v1`
// section 6 ("Ablation"), requested by entity-resolution-engineer in record 775. It re-evaluates
// one feature list of `match-scoring-v1` (sections 3 to 5) with the tier-3 guards of section 5.1
// switched on or off and with a different supporting-group rule. "Every ablation changes the guard
// only": tiers 1 and 2, every group row and weight, W, T_A, T_L and T_R are the frozen label's, and
// they are computed by the frozen MatchScoringV1 functions themselves.
//
// This is an offline analysis function. It produces no decision record, no reason code, no score
// and no adjudication; no configuration reads a GuardVariant, and J10 never calls it (J10 calls
// MatchScoringV1.decide only). GuardVariant.Frozen reproduces decide's tier, rule and pre-band
// outcome (MatchScoringVariantsSpec). It changes no byte of any file pinned by freeze 2ccedbb5.
//
// Pure and deterministic: no clock, randomness, I/O or environment; 64-bit integer arithmetic only.
// Shared source for core (Scala 3) and core212 (Scala 2.12).

/** The tier-3 guard set of one ablation cell (er-evaluation-v1 section 6).
  *
  *   - `singleGroupGuard`: `P-SINGLE-GROUP-GUARD` and the "at least two supporting groups" clause
  *     of `P-ACCEPT`.
  *   - `sideConflictGuard`: `P-SIDE-CONFLICT-GUARD` and the "no side conflict" clause of
  *     `P-ACCEPT`.
  *   - `sameWorkPositionGuard`: `P-SAME-WORK-POSITION-GUARD` and the "not the same-work position
  *     case" clause of `P-ACCEPT` (MENTION only; a WORK pair never has the case).
  *   - `namedRowRequired` and `supportingGroupMin`: a group supports an accept when
  *     `(!namedRowRequired || named) && sum >= supportingGroupMin`.
  *
  * A disabled guard drops both its `P-ACCEPT` clause and its row; nothing else changes.
  */
final case class GuardVariant(
    singleGroupGuard: Boolean,
    sideConflictGuard: Boolean,
    sameWorkPositionGuard: Boolean,
    namedRowRequired: Boolean,
    supportingGroupMin: Long
) {

  /** Whether `g` is a supporting group under this variant. */
  def supports(g: GroupResult): Boolean =
    (!namedRowRequired || g.named) && g.sum >= supportingGroupMin
}

object GuardVariant {

  /** The frozen guards of `match-scoring-v1` section 5.1: every guard on, the named-row condition
    * on, and the label constant G_S.
    */
  val Frozen: GuardVariant = GuardVariant(
    singleGroupGuard = true,
    sideConflictGuard = true,
    sameWorkPositionGuard = true,
    namedRowRequired = true,
    supportingGroupMin = MatchScoringV1.G_S
  )
}

/** One feature list after tiers 1 to 3 under a guard variant, before any adjudication.
  *
  *   - `tier`: 1, 2 or 3; `rule`: the deciding rule ID (Appendix A).
  *   - `outcome`: the pre-band outcome; None means the pair is routed to the LLM band (under the
  *     authorized offline stub every band pair is UNRESOLVED, EV section 6).
  *   - `path`: the deciding tier's path; a routed pair is `PROBABILISTIC` here (tier 4 is not run).
  *   - `w`: the evidence sum W of section 2, the same under every variant.
  *   - `supportingGroups`: the number of groups that support under the variant's rule.
  */
final case class VariantEvaluation(
    tier: Int,
    rule: String,
    outcome: Option[MatchOutcome],
    path: MatchPath,
    w: Long,
    supportingGroups: Int
)

object MatchScoringVariants {

  import MatchScoringV1.{Rules, T_A, T_L, T_R}

  /** Tiers 1 to 3 of one `candidate-features-v1` feature list of a WORK or MENTION pair under
    * `variant`.
    *
    * Admission: the feature-list checks of `MatchScoringV1.decide`'s check 3 (section 9), in the
    * same order and with the same refusal codes and details: a kind with no catalog, a list that is
    * not the `candidate-features-v1` catalog of the kind, exact-ID flags of unequal status, or
    * non-complementary PRESENT exact-ID flags give `INVALID_FEATURE_LIST`. Checks 1 and 2 compare a
    * candidate's labels with Dc's and have no input here: the caller reads only features of
    * (blocking-key-v1, candidate-features-v1) candidates. A null argument or a null feature is
    * `INVALID_INPUT`. A Left is returned, never thrown.
    */
  def evaluateUnderVariant(
      kind: SourceSubjectKind,
      features: Vector[CandidateFeature],
      variant: GuardVariant
  ): Either[MatchingRefusal, VariantEvaluation] =
    if (kind == null || features == null || variant == null)
      Left(MatchingRefusal.invalid("null argument"))
    else if (features.contains(null)) Left(MatchingRefusal.invalid("null feature"))
    else
      admit(kind, features) match {
        case Some(refusal) => Left(refusal)
        case None          => Right(evaluate(kind, features, variant))
      }

  private def evaluate(
      kind: SourceSubjectKind,
      features: Vector[CandidateFeature],
      variant: GuardVariant
  ): VariantEvaluation = {
    val f = new FeatureView(features)
    val work = kind == SourceSubjectKind.Work
    // Tiers 1 and 2, the groups, W and the side conflict: the frozen functions, unchanged.
    val ev = if (work) MatchScoringV1.evaluateWork(f) else MatchScoringV1.evaluateMention(f)
    val supporting = ev.groups.count(variant.supports)
    if (ev.tier != 3) VariantEvaluation(ev.tier, ev.rule, ev.outcome, ev.path, ev.w, supporting)
    else {
      // The same-work position case of section 5.1, exactly as evaluateMention computes it.
      val sameWorkPositionCase = !work &&
        MatchScoringV1.sameWork(f) != MatchScoringV1.SameWork.NoneFound &&
        f.differsFrom("position.left", "position.right")
      val (rule, outcome) =
        tier3Under(variant, ev.w, supporting, ev.sideConflict, sameWorkPositionCase)
      VariantEvaluation(3, rule, outcome, ev.path, ev.w, supporting)
    }
  }

  /** Tier 3 (section 5.1) under `variant`, in table order; None outcome means the band. With
    * `GuardVariant.Frozen` it equals `MatchScoringV1.tier3` (rule and outcome) on every input.
    */
  private[matching] def tier3Under(
      variant: GuardVariant,
      w: Long,
      supportingGroups: Int,
      sideConflict: Boolean,
      sameWorkPositionCase: Boolean
  ): (String, Option[MatchOutcome]) = {
    val singleGroup = variant.singleGroupGuard && supportingGroups < 2
    val side = variant.sideConflictGuard && sideConflict
    val position = variant.sameWorkPositionGuard && sameWorkPositionCase
    if (w >= T_A && !singleGroup && !side && !position) (Rules.PAccept, Some(MatchOutcome.Accepted))
    else if (w <= T_R) (Rules.PReject, Some(MatchOutcome.Rejected))
    else if (w >= T_A && singleGroup) (Rules.PSingleGroupGuard, None)
    else if (w >= T_A && side) (Rules.PSideConflictGuard, None)
    else if (w >= T_A && position) (Rules.PSameWorkPositionGuard, None)
    else if (w >= T_L) (Rules.PLlmBand, None)
    else (Rules.PUnresolvedBand, Some(MatchOutcome.Unresolved))
  }

  // ---- admission: decide's check 3 over a bare feature list ---------------------------------------

  /** The exact-ID flag pair of a kind: (shared, disjoint). */
  private def exactIdFlags(kind: SourceSubjectKind): (String, String) =
    if (kind == SourceSubjectKind.Work) ("exactId.doiShared", "exactId.doiDisjoint")
    else ("exactId.orcidShared", "exactId.orcidDisjoint")

  /** `MatchScoringV1.flagPairProblem` over a feature list instead of a candidate, with the same
    * details (record 673 reading 1, ER consult record 685 finding 1).
    */
  private[matching] def flagPairProblem(
      kind: SourceSubjectKind,
      features: Vector[CandidateFeature]
  ): Option[String] = {
    val (shared, disjoint) = exactIdFlags(kind)
    def flag(name: String): Option[CandidateFeature] = features.find(_.name == name)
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

  /** Check 3 of section 9 for a bare feature list, in decide's order and with its details. */
  private def admit(
      kind: SourceSubjectKind,
      features: Vector[CandidateFeature]
  ): Option[MatchingRefusal] =
    if (MatchScoringDigest.decisionKind(kind).isEmpty)
      Some(
        MatchingRefusal(
          MatchingRefusal.InvalidFeatureList,
          "the candidate-features-v1 catalog has no entry for the candidate's kind"
        )
      )
    else {
      val problems =
        MatchCandidate.featureProblems(MatchScoringLabel.FeatureSetVersion, kind, features)
      if (problems.nonEmpty)
        Some(MatchingRefusal.fromErrors(MatchingRefusal.InvalidFeatureList, problems))
      else
        flagPairProblem(kind, features).map(MatchingRefusal(MatchingRefusal.InvalidFeatureList, _))
    }
}
