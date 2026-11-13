package scholarchain.evaluation

import scholarchain.domain.MatchPath

/** One threshold cell on the integer evidence sum W (`match-scoring-v1.md` §6). */
final case class Thresholds(a: Long, r: Long, tl: Long)

/** One recomputed cell. `indeterminate` counts pairs whose cell outcome cannot be derived from
  * (frozen rule, W, thresholds) alone, because it needs the guard status of the core scorer; they
  * are read as unresolved in `metrics`, and the cell is marked INCOMPLETE.
  */
final case class SensitivityCell(
    thresholds: Thresholds,
    metrics: GroupMetrics,
    indeterminate: Long,
    tier1Conflicts: Long,
    tier1Rejections: Long
)

/** Threshold sensitivity of EV §6, POST-HOC only. It recomputes outcomes offline from each
  * decision's recorded rule and `POINTS=<W>`; it writes no decision record and returns report data
  * only. No configuration reads it.
  *
  * Scope of this version. A tier-3 pair below the frozen T_A whose cell puts it at or above A is
  * INDETERMINATE.
  *
  * The guard and `G_S` ablations of EV §6 are in `Ablation` (work orders 771 B and 783 item 3). The
  * frozen evaluator (freeze 2ccedbb5) predated the core scorer (record 664) and reported them as
  * not computed. This revision calls the core function `MatchScoringVariants.evaluateUnderVariant`
  * (record 782) on each decision's recorded features and reimplements no scoring. Its frozen-cell
  * self-check is part of `preCheck`, so one failure makes a kind's grid, sweep and ablation all
  * "not computed" (EV §6 "Failure degrades, never refuses the headline").
  */
object Sensitivity {

  val Heading = "POST-HOC sensitivity on evaluation labels; not used to select thresholds"

  val Frozen: Thresholds = Thresholds(38L, -9L, 9L)
  val AcceptGrid: Vector[Long] = Vector(26L, 32L, 38L, 43L, 51L)
  val RejectGrid: Vector[Long] = Vector(-21L, -13L, -9L, -3L, -1L)
  val TlSweep: Vector[Long] = Vector(0L, 5L, 9L, 15L, 20L)
  val GsAblation: Vector[Long] = Vector(1L, 15L)

  private val StubRules = Set("L-ROUTED", "L-STUB-ABSTAIN", "L-NOT-ADJUDICATED")
  private val Guards =
    Set("P-SINGLE-GROUP-GUARD", "P-SIDE-CONFLICT-GUARD", "P-SAME-WORK-POSITION-GUARD")
  private val Tier3 = Guards ++ Set("P-ACCEPT", "P-REJECT", "P-LLM-BAND", "P-UNRESOLVED-BAND")

  /** The cell outcome of one decision: Right(Some) decided, Right(None) indeterminate, Left when
    * the decision cannot be recomputed under this tool (unknown rule or a non-stub adjudication).
    */
  def recompute(d: ScoredDecision, t: Thresholds): Either[String, Option[Outcome]] = {
    val w = d.w
    def tier3(belowFrozenAccept: Boolean, guarded: Boolean): Option[Outcome] =
      if (w >= t.a) {
        if (guarded) Some(Outcome.Unresolved)
        else if (belowFrozenAccept) None
        else Some(Outcome.Accepted)
      } else if (w <= t.r) Some(Outcome.Rejected)
      else Some(Outcome.Unresolved)
    val llm = d.rulesFired.filter(_.startsWith("L-"))
    if (!llm.forall(StubRules.contains))
      Left("sensitivity is defined only under the offline stub")
    else
      d.rulesFired.headOption match {
        case None       => Left("no rule fired")
        case Some(rule) =>
          rule match {
            case "X-W-DOI-SHARED-SIDE-CONFLICT" | "X-M-ORCID-SHARED-SIDE-CONFLICT" =>
              Right(Some(Outcome.Conflict))
            case "X-W-DOI-SHARED-UNCORROBORATED" | "X-M-ORCID-SHARED-NAME-INCOMPATIBLE" =>
              // The rule fired on (group condition or W <= frozen T_R). With W above the frozen
              // T_R the group condition held, and it is threshold-free, so CONFLICT in every cell.
              // Otherwise CONFLICT when W <= R, and the group sum is unknown when W > R.
              Right(if (w > Frozen.r || w <= t.r) Some(Outcome.Conflict) else None)
            case "X-W-DOI-SHARED" | "X-M-ORCID-SHARED" =>
              Right(Some(if (w <= t.r) Outcome.Conflict else Outcome.Accepted))
            case "X-M-ORCID-SHARED-NAME-UNCOMPARABLE" =>
              Right(Some(if (w <= t.r) Outcome.Conflict else Outcome.Unresolved))
            case "X-W-DOI-DISJOINT-CONTRADICTED" | "X-W-DOI-DISJOINT" |
                "X-M-ORCID-DISJOINT-CONTRADICTED" | "X-M-ORCID-DISJOINT" =>
              Right(Some(if (w >= t.tl) Outcome.Conflict else Outcome.Rejected))
            case "D-W-TITLE-YEAR-AUTHORS" | "D-M-SAME-WORK-SLOT-NAME" =>
              Right(Some(Outcome.Accepted))
            case "P-ACCEPT" =>
              Right(tier3(belowFrozenAccept = false, guarded = false))
            case g if Guards.contains(g) =>
              Right(tier3(belowFrozenAccept = false, guarded = true))
            case "P-REJECT" | "P-LLM-BAND" | "P-UNRESOLVED-BAND" =>
              Right(tier3(belowFrozenAccept = true, guarded = false))
            case _ => Left("unknown rule ID")
          }
      }
  }

  /** Consistency of the recorded decisions with the frozen thresholds: path by tier, W range by
    * tier-3 rule, and the frozen cell reproducing every recorded outcome. Label-free: it reads
    * decisions only. Returns (card, problem).
    */
  def selfCheck(items: Vector[(Int, ScoredDecision)]): Vector[(Int, String)] =
    items.flatMap { case (card, d) =>
      val rule = d.rulesFired.headOption.getOrElse("")
      val pathOk =
        if (rule.startsWith("X-")) d.path == MatchPath.ExactId
        else if (rule.startsWith("D-")) d.path == MatchPath.DeterministicBibliographic
        else if (Tier3.contains(rule))
          d.path == MatchPath.Probabilistic || d.path == MatchPath.LlmAdjudicated
        else true
      val w = d.w
      val f = Frozen
      val rangeOk = rule match {
        case "P-ACCEPT"              => w >= f.a
        case g if Guards.contains(g) => w >= f.a
        case "P-REJECT"              => w <= f.r
        case "P-LLM-BAND"            => w >= f.tl && w < f.a
        case "P-UNRESOLVED-BAND"     => w > f.r && w < f.tl
        case _                       => true
      }
      val problems = Vector.newBuilder[(Int, String)]
      if (!pathOk) problems += card -> "matchPath does not match the tier of the deciding rule"
      if (!rangeOk) problems += card -> "W is outside the range of the deciding tier-3 rule"
      recompute(d, Frozen) match {
        case Left(m)                          => problems += card -> m
        case Right(Some(o)) if o == d.outcome => ()
        case Right(_) => problems += card -> "the frozen cell does not reproduce the outcome"
      }
      problems.result()
    }

  /** Every grid and sweep cell (EV §6). */
  val AllThresholds: Vector[Thresholds] =
    (for { a <- AcceptGrid; r <- RejectGrid } yield Thresholds(a, r, Frozen.tl)) ++
      TlSweep.map(tl => Thresholds(Frozen.a, Frozen.r, tl))

  /** The label-free pre-check (review 605 finding 1): the self-check, then rule coverage, that is
    * every decision recomputable in every cell, then the ablation's frozen-cell self-check and
    * coverage through the core scorer (`Ablation.selfCheck`, work order 783 item 3). Empty when the
    * grid, the sweep and the ablation can all be computed.
    */
  def preCheck(items: Vector[(Int, ScoredDecision)]): Vector[(Int, String)] = {
    val coverage = for {
      (card, d) <- items
      t <- AllThresholds
      m <- recompute(d, t).left.toOption
    } yield card -> m
    (selfCheck(items) ++ coverage ++ Ablation.selfCheck(items)).distinct
  }

  def cell(pairs: Vector[JoinedPair], t: Thresholds): Either[Vector[String], SensitivityCell] = {
    val results = pairs.map(p => p -> recompute(p.decision, t))
    val bad = results.collect { case (p, Left(m)) => f"card ${p.card}%03d: " + m }
    if (bad.nonEmpty) Left(bad)
    else {
      val decided = results.collect { case (p, Right(o)) => (p, o) }
      val rows = decided.map { case (p, o) => (p.label, o.getOrElse(Outcome.Unresolved)) }
      val tier1 = decided.filter(_._1.decision.rulesFired.headOption.exists(_.startsWith("X-")))
      Right(
        SensitivityCell(
          t,
          Metrics.of(Confusion.of(rows)),
          decided.count(_._2.isEmpty).toLong,
          tier1.count(_._2.contains(Outcome.Conflict)).toLong,
          tier1.count(_._2.contains(Outcome.Rejected)).toLong
        )
      )
    }
  }

  private def all(
      pairs: Vector[JoinedPair],
      ts: Vector[Thresholds]
  ): Either[Vector[String], Vector[SensitivityCell]] = {
    val cells = ts.map(cell(pairs, _))
    val bad = cells.collect { case Left(m) => m }.flatten
    if (bad.nonEmpty) Left(bad.distinct) else Right(cells.collect { case Right(c) => c })
  }

  /** The 25-cell main grid, T_L fixed at 9. */
  def grid(pairs: Vector[JoinedPair]): Either[Vector[String], Vector[SensitivityCell]] =
    all(pairs, for { a <- AcceptGrid; r <- RejectGrid } yield Thresholds(a, r, Frozen.tl))

  /** The one-dimensional T_L sweep at A = 38, R = -9. */
  def sweep(pairs: Vector[JoinedPair]): Either[Vector[String], Vector[SensitivityCell]] =
    all(pairs, TlSweep.map(tl => Thresholds(Frozen.a, Frozen.r, tl)))
}
