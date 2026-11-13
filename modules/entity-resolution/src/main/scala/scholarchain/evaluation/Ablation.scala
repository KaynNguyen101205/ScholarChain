package scholarchain.evaluation

import scholarchain.domain.SourceSubjectKind
import scholarchain.matching.{GuardVariant, MatchScoringVariants, VariantEvaluation}

/** One ablation of EV §6: an ID, its EV wording and the core guard variant it runs. */
final case class AblationSpec(id: String, description: String, variant: GuardVariant)

/** One ablation over the joined pairs of one kind (POST-HOC, on evaluation labels).
  *
  *   - `metrics`: the EV §4.1 metrics of the ablation's outcomes against the labels;
  *   - `changed`: the number of pairs whose outcome differs from the recorded (frozen) outcome;
  *   - `transitions`: those changes counted by (recorded outcome, ablation outcome).
  */
final case class AblationCell(
    spec: AblationSpec,
    metrics: GroupMetrics,
    changed: Long,
    transitions: Vector[((Outcome, Outcome), Long)]
)

/** One ablation over a decision run's decisions of one kind, label-free: counts only. */
final case class AblationChange(
    spec: AblationSpec,
    pairs: Long,
    changed: Long,
    transitions: Vector[((Outcome, Outcome), Long)]
)

/** The guard and supporting-group ablation of EV §6 ("Ablation"), POST-HOC only.
  *
  * Every outcome here comes from the core scorer: `MatchScoringVariants.evaluateUnderVariant`
  * (modules/core, record 782), called on each decision's recorded `candidate-features-v1` features.
  * This tool computes no group, weight, W, tier or guard itself. "Every ablation changes the guard
  * only" (EV §6): the core function keeps tiers 1 and 2, every weight, W, T_A, T_L and T_R frozen,
  * so every ablation runs at the frozen thresholds.
  *
  * The band-under-stub rule (EV §6, "Under the stub, band pairs are UNRESOLVED in every cell"): a
  * pair the variant routes to the LLM band (outcome None) is UNRESOLVED. Ablation is defined only
  * for decisions made under the offline stub; a decision with any other tier-4 rule is refused.
  *
  * The frozen-cell self-check (EV §6 "Failure degrades, never refuses the headline"; §11 E3), label
  * -free: `GuardVariant.Frozen` must reproduce every decision's recorded deciding rule, `W` and
  * outcome (band pairs UNRESOLVED). When it fails for any decision of a kind, that kind's grid,
  * sweep and ablation are all "not computed", with a count-only reason, and the headline stands
  * (`PreLabel.sensitivity`).
  *
  * It writes no decision record, selects no threshold and is read by no configuration.
  */
object Ablation {

  val Frozen: GuardVariant = GuardVariant.Frozen

  /** The seven ablations of EV §6, in its order. `G_S` values match the freeze grid's `gs`
    * (`Sensitivity.GsAblation`), with (i) at the frozen 10.
    */
  val Specs: Vector[AblationSpec] = Vector(
    AblationSpec(
      "all-guards-off",
      "all guards of match-scoring-v1 §5.1 off",
      Frozen
        .copy(singleGroupGuard = false, sideConflictGuard = false, sameWorkPositionGuard = false)
    ),
    AblationSpec(
      "single-group-guard-off",
      "P-SINGLE-GROUP-GUARD off alone",
      Frozen.copy(singleGroupGuard = false)
    ),
    AblationSpec(
      "side-conflict-guard-off",
      "P-SIDE-CONFLICT-GUARD off alone",
      Frozen.copy(sideConflictGuard = false)
    ),
    AblationSpec(
      "same-work-position-guard-off",
      "P-SAME-WORK-POSITION-GUARD off alone",
      Frozen.copy(sameWorkPositionGuard = false)
    ),
    AblationSpec(
      "i-named-row-off-gs-10",
      "(i) named-row condition off, G_S = 10 on the group sum alone",
      Frozen.copy(namedRowRequired = false, supportingGroupMin = 10L)
    ),
    AblationSpec(
      "ii-named-row-off-gs-1",
      "(ii) named-row condition off, G_S = 1",
      Frozen.copy(namedRowRequired = false, supportingGroupMin = 1L)
    ),
    AblationSpec(
      "iii-named-row-on-gs-15",
      "(iii) named-row condition on, G_S = 15",
      Frozen.copy(supportingGroupMin = 15L)
    )
  )

  private val StubRules = Set("L-ROUTED", "L-STUB-ABSTAIN", "L-NOT-ADJUDICATED")

  private def sourceKind(k: Kind): SourceSubjectKind = k match {
    case Kind.Work    => SourceSubjectKind.Work
    case Kind.Mention => SourceSubjectKind.Mention
  }

  /** The band-under-stub rule: a pair routed to the LLM band is UNRESOLVED. */
  def outcomeOf(v: VariantEvaluation): Outcome =
    v.outcome.fold[Outcome](Outcome.Unresolved)(Outcome.of)

  /** One decision under one variant, through the core scorer. A Left names the core refusal code
    * only, never a feature value.
    */
  def evaluate(d: ScoredDecision, variant: GuardVariant): Either[String, VariantEvaluation] =
    if (!d.rulesFired.filter(_.startsWith("L-")).forall(StubRules.contains))
      Left("ablation is defined only under the offline stub")
    else
      MatchScoringVariants
        .evaluateUnderVariant(sourceKind(d.kind), d.features, variant)
        .left
        .map(r => "the core scorer refused the recorded features: " + r.code)

  /** The outcome of one decision under one variant, band pairs UNRESOLVED. */
  def outcome(d: ScoredDecision, variant: GuardVariant): Either[String, Outcome] =
    evaluate(d, variant).map(outcomeOf)

  /** The frozen-cell self-check of one decision: None when `GuardVariant.Frozen` reproduces its
    * recorded deciding rule, W and outcome, otherwise the first reason.
    */
  def frozenProblem(d: ScoredDecision): Option[String] =
    evaluate(d, Frozen) match {
      case Left(m)  => Some(m)
      case Right(v) =>
        if (!d.rulesFired.headOption.contains(v.rule))
          Some("the frozen guard variant does not reproduce the deciding rule")
        else if (v.w != d.w) Some("the frozen guard variant does not reproduce POINTS=<W>")
        else if (outcomeOf(v) != d.outcome)
          Some("the frozen guard variant does not reproduce the outcome")
        else None
    }

  /** The label-free self-check and coverage over (card, decision): the frozen-cell check, then
    * every ablation computable. Returns (card, problem); empty when the ablation can be computed.
    */
  def selfCheck(items: Vector[(Int, ScoredDecision)]): Vector[(Int, String)] =
    items.flatMap { case (card, d) =>
      frozenProblem(d) match {
        case Some(m) => Vector(card -> m)
        case None    =>
          Specs.flatMap(s =>
            evaluate(d, s.variant).left.toOption.map(m => card -> (s.id + ": " + m))
          )
      }
    }

  private def transitions(pairs: Vector[(Outcome, Outcome)]): Vector[((Outcome, Outcome), Long)] =
    for {
      from <- Outcome.ordered
      to <- Outcome.ordered
      n = pairs.count(_ == ((from, to))).toLong
      if from != to && n > 0
    } yield (from, to) -> n

  /** The ablation cells of one kind's joined pairs (labels; POST-HOC). A Left lists card-level
    * problems for the private refusal list only.
    */
  def cells(pairs: Vector[JoinedPair]): Either[Vector[String], Vector[AblationCell]] = {
    val bad = selfCheck(pairs.map(p => (p.card, p.decision))).map { case (card, m) =>
      f"card $card%03d: ablation: " + m
    }
    if (bad.nonEmpty) Left(bad.distinct)
    else
      Right(Specs.map { s =>
        val rows = pairs.map(p => (p, outcome(p.decision, s.variant).toOption.get))
        val moved =
          rows.collect { case (p, o) if o != p.decision.outcome => (p.decision.outcome, o) }
        AblationCell(
          s,
          Metrics.of(Confusion.of(rows.map { case (p, o) => (p.label, o) })),
          moved.size.toLong,
          transitions(moved)
        )
      })
  }

  /** The label-free "decisions only" check: per kind and ablation, how many decisions change
    * outcome, from a decision run's recorded features alone. It reads no label, return file or
    * package. A Left gives problem counts by reason (no candidate ID, card or value), and the
    * self-check must pass for every decision of a kind before that kind is counted.
    */
  def decisionsOnly(
      decisions: Vector[ScoredDecision]
  ): Either[Vector[String], Vector[(Kind, Vector[AblationChange])]] = {
    val problems = decisions.flatMap(d =>
      frozenProblem(d).toVector ++ Specs.flatMap(s => evaluate(d, s.variant).left.toOption)
    )
    if (problems.nonEmpty)
      Left(
        problems
          .groupBy(identity)
          .toVector
          .sortBy(_._1)
          .map { case (m, v) => v.size.toString + " decision(s): " + m }
      )
    else
      Right(Kind.ordered.map { k =>
        val ofKind = decisions.filter(_.kind == k)
        k -> Specs.map { s =>
          val moved = ofKind.flatMap { d =>
            val o = outcome(d, s.variant).toOption.get
            if (o != d.outcome) Vector((d.outcome, o)) else Vector.empty
          }
          AblationChange(s, ofKind.size.toLong, moved.size.toLong, transitions(moved))
        }
      })
  }

  /** `decisionsOnly` over every decision record of one opened decision run (label-free). */
  def decisionsOnly(
      run: DecisionRun
  ): Either[Vector[String], Vector[(Kind, Vector[AblationChange])]] =
    decisionsOnly(run.byCandidate.toVector.sortBy(_._1).map(_._2))

  /** A counts-only text rendering of `decisionsOnly`, safe for a console or a tracked record. */
  def decisionsOnlyText(
      result: Either[Vector[String], Vector[(Kind, Vector[AblationChange])]]
  ): String =
    result match {
      case Left(problems) =>
        ("ABLATION NOT COMPUTED (the frozen guard variant self-check or coverage failed)" +:
          problems).mkString("", "\n", "\n")
      case Right(kinds) =>
        val lines = for {
          (k, changes) <- kinds
          c <- changes
        } yield k.token + " " + c.spec.id + ": " + c.changed + " of " + c.pairs + " change outcome" +
          (if (c.transitions.isEmpty) ""
           else
             " (" + c.transitions
               .map { case ((f, t), n) => f.token + "->" + t.token + " " + n }
               .mkString(", ") + ")")
        (("ABLATION (label-free, decisions only; " + Sensitivity.Heading + ")") +: lines)
          .mkString("", "\n", "\n")
    }
}
