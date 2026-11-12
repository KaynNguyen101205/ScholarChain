package scholarchain.evaluation

import scholarchain.domain.MatchPath

/** A ratio kept as its counts. N/A when the denominator is 0 (EV §4.1). */
final case class Frac(num: Long, den: Long) {
  def defined: Boolean = den > 0
  def value: Option[Double] = if (den > 0) Some(num.toDouble / den.toDouble) else None
  def wilson: Option[(Double, Double)] = Metrics.wilson(num, den)
}

/** The 3 x 4 label x decision table of EV §4.1. */
final case class Confusion(cells: Map[(Label, Outcome), Long]) {
  def apply(l: Label, o: Outcome): Long = cells.getOrElse((l, o), 0L)
  def rowTotal(l: Label): Long = Outcome.ordered.map(apply(l, _)).sum
  def colTotal(o: Outcome): Long = Label.ordered.map(apply(_, o)).sum
  def total: Long = cells.values.sum

  def +(other: Confusion): Confusion =
    Confusion(
      (for { l <- Label.ordered; o <- Outcome.ordered } yield (l, o) -> (apply(l, o) + other(
        l,
        o
      ))).toMap
    )

  /** The UNCERTAIN row read as `as` (EV §3 bounds). */
  def uncertainAs(as: Label): Confusion =
    Confusion(
      (for { l <- Label.ordered; o <- Outcome.ordered } yield {
        val v =
          if (l == Label.Uncertain) 0L
          else if (l == as) apply(l, o) + apply(Label.Uncertain, o)
          else apply(l, o)
        (l, o) -> v
      }).toMap
    )
}

object Confusion {
  val empty: Confusion = Confusion(Map.empty)

  def of(rows: Iterable[(Label, Outcome)]): Confusion =
    Confusion(rows.groupBy(identity).map { case (k, v) => k -> v.size.toLong })
}

/** The EV §4.1 metrics of one group, from counts only. */
final case class GroupMetrics(
    table: Confusion,
    precision: Frac,
    recall: Frac,
    f1: Option[Frac],
    coverage: Frac,
    unresolved: Frac,
    conflict: Frac
)

object Metrics {

  val Z: Double = 1.96

  def of(t: Confusion): GroupMetrics = {
    val tp = t(Label.Same, Outcome.Accepted)
    val fp = t(Label.Different, Outcome.Accepted)
    val allSame = t.rowTotal(Label.Same)
    val fn = allSame - tp
    val precision = Frac(tp, tp + fp)
    val recall = Frac(tp, allSame)
    // F1 = 2PR / (P + R) = 2tp / (2tp + fp + fn) when P and R are both defined; 0 when both are 0.
    val f1 = if (precision.defined && recall.defined) Some(Frac(2 * tp, 2 * tp + fp + fn)) else None
    val total = t.total
    GroupMetrics(
      t,
      precision,
      recall,
      f1,
      Frac(t.colTotal(Outcome.Accepted) + t.colTotal(Outcome.Rejected), total),
      Frac(t.colTotal(Outcome.Unresolved), total),
      Frac(t.colTotal(Outcome.Conflict), total)
    )
  }

  /** The Wilson 95% score interval of EV §4.1 (z = 1.96), computed by exactly the pinned binary64
    * steps, each operator left to right as written, with no fused multiply-add and no reassociation
    * (JDK 17 floating point is strict), and the correctly rounded `Math.sqrt`. The ends are exact
    * at k = 0 (lower 0.0) and k = N (upper 1.0). None when `den` is 0.
    */
  def wilson(num: Long, den: Long): Option[(Double, Double)] =
    if (den <= 0) None
    else {
      val n = den.toDouble
      val p = num.toDouble / n
      val z = Z
      val z2 = z * z
      val d = 1.0 + z2 / n
      val c = (p + z2 / (2.0 * n)) / d
      val h = (z / d) * Math.sqrt(p * (1.0 - p) / n + z2 / ((4.0 * n) * n))
      val lower = if (num == 0L) 0.0 else math.max(0.0, c - h)
      val upper = if (num == den) 1.0 else math.min(1.0, c + h)
      Some((lower, upper))
    }

  /** Reconciliation of a kind table with totals derived independently of it (review 605 finding 4):
    * the label counts read straight from the return rows, by manifest kind; the outcome counts read
    * straight from the decision records of the manifest entries; and the number of manifest entries
    * of the kind. A row dropped or counted twice by the join, or a pair put under the wrong kind,
    * shows here. Empty when they agree.
    */
  def reconcileMarginals(
      whole: Confusion,
      labels: Map[Label, Long],
      outcomes: Map[Outcome, Long],
      n: Long
  ): Vector[String] =
    Label.ordered.collect {
      case l if whole.rowTotal(l) != labels.getOrElse(l, 0L) =>
        l.token + " row: table " + whole.rowTotal(l) + ", return file " + labels.getOrElse(l, 0L)
    } ++ Outcome.ordered.collect {
      case o if whole.colTotal(o) != outcomes.getOrElse(o, 0L) =>
        o.token + " column: table " + whole.colTotal(o) + ", decision run " +
          outcomes.getOrElse(o, 0L)
    } ++ (if (whole.total != n) Vector("n: table " + whole.total + ", manifest " + n)
          else Vector())

  /** Cell-by-cell reconciliation of a table with its parts (EV §4.4). Empty when they agree. For
    * the path tables this holds by construction (`PathTables.build` partitions the rows by a key
    * set that covers every path and `(unassigned)`), so it is a structural assertion, not evidence;
    * the evidence is `reconcileMarginals`.
    */
  def reconcile(whole: Confusion, parts: Iterable[Confusion]): Vector[String] = {
    val summed = parts.foldLeft(Confusion.empty)(_ + _)
    val cells = for {
      l <- Label.ordered
      o <- Outcome.ordered
      if summed(l, o) != whole(l, o)
    } yield l.token + " x " + o.token + ": parts " + summed(l, o) + ", whole " + whole(l, o)
    if (summed.total != whole.total)
      cells :+ ("n: parts " + summed.total + ", whole " + whole.total)
    else cells
  }
}

/** One match-path group (EV §4.4). `path` None is `(unassigned)`, always printed. */
final case class PathGroup(
    name: String,
    path: Option[MatchPath],
    metrics: GroupMetrics,
    ruleCounts: Vector[(String, Long)],
    outcomeCounts: Vector[(Outcome, Long)]
)

/** One evaluable row for the path tables. */
final case class PathRow(
    path: Option[MatchPath],
    rulesFired: Vector[String],
    label: Label,
    outcome: Outcome
)

object PathTables {

  val Unassigned = "(unassigned)"

  val LlmHeading =
    "offline stub (SYNTHETIC/OFFLINE): always abstains; zero real adjudication coverage"

  def build(rows: Vector[PathRow]): Either[Vector[String], (GroupMetrics, Vector[PathGroup])] = {
    val whole = Metrics.of(Confusion.of(rows.map(r => (r.label, r.outcome))))
    val keys: Vector[Option[MatchPath]] = MatchPath.values.map(Some(_)) :+ None
    val groups = keys.map { key =>
      val in = rows.filter(_.path == key)
      val rules = in
        .flatMap(_.rulesFired)
        .groupBy(identity)
        .map { case (r, v) => r -> v.size.toLong }
        .toVector
        .sortBy(_._1)
      val outcomes = Outcome.ordered.map(o => o -> in.count(_.outcome == o).toLong)
      PathGroup(
        key.fold(Unassigned)(_.wire),
        key,
        Metrics.of(Confusion.of(in.map(r => (r.label, r.outcome)))),
        rules,
        outcomes
      )
    }
    val bad = Metrics.reconcile(whole.table, groups.map(_.metrics.table))
    if (bad.nonEmpty) Left("path tables do not reconcile with the kind table" +: bad)
    else Right((whole, groups))
  }
}

/** The id_conflict cross-tab of EV §3. */
final case class IdConflictTab(
    byOutcome: Map[(IdConflict, Outcome), Long],
    byCode: Map[(IdConflict, String), Long],
    rowTotals: Map[IdConflict, Long]
)

object IdConflictTab {
  val Codes: Vector[String] =
    Vector("DOI_DISJOINT", "ID_DIFFERENT_EVIDENCE_SAME", "ID_SAME_EVIDENCE_DIFFERENT")

  def of(pairs: Vector[JoinedPair]): IdConflictTab = {
    val byOutcome = (for {
      c <- IdConflict.ordered
      o <- Outcome.ordered
    } yield (c, o) -> pairs.count(p => p.idConflict == c && p.decision.outcome == o).toLong).toMap
    val byCode = (for {
      c <- IdConflict.ordered
      code <- Codes
    } yield (c, code) -> pairs
      .count(p => p.idConflict == c && p.decision.reasonCodes.contains(code))
      .toLong).toMap
    val totals = IdConflict.ordered.map(c => c -> pairs.count(_.idConflict == c).toLong).toMap
    IdConflictTab(byOutcome, byCode, totals)
  }
}
