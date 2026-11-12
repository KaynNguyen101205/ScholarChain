package scholarchain.evaluation

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.MatchPath
import TestSupport.*

/** Metric arithmetic on hand-computed fixtures. The expected values are those of the offline
  * reference evaluator's EXPECTED.md and EXPECTED_PATHS.md (/home/namkhanh/phase5), whose metric
  * definitions EV §4.1 adopts; the rows are rebuilt inline from their tables. Their scratch path
  * labels are replaced by the match-decision-v2 wire tokens, and a blank path is `None`.
  */
class MetricsSpec extends AnyFunSuite {

  import Label.{Different => D, Same => S, Uncertain => U}
  import Outcome.{Accepted => A, Conflict => C, Rejected => R, Unresolved => N}

  private def rows(spec: (Label, Outcome, Int)*): Vector[(Label, Outcome)] =
    spec.toVector.flatMap { case (l, o, n) => Vector.fill(n)((l, o)) }

  private def check(
      m: GroupMetrics,
      p: Option[(Long, Long)],
      r: Option[(Long, Long)],
      f1: Option[(Long, Long)],
      cov: Option[(Long, Long)],
      unres: Option[(Long, Long)],
      conf: Option[(Long, Long)]
  ): Unit = {
    def same(f: Frac, e: Option[(Long, Long)], name: String) = e match {
      case None         => assert(!f.defined, name + " should be N/A")
      case Some((n, d)) => assert(ratio(f, n, d), name + " " + f + " != " + n + "/" + d)
    }
    same(m.precision, p, "precision")
    same(m.recall, r, "recall")
    (m.f1, f1) match {
      case (None, None)            => ()
      case (Some(f), Some((n, d))) =>
        assert(ratio(f, n, d) || (n == 0 && f.num == 0 && f.den > 0), "F1 " + f)
      case other => fail("F1 " + other)
    }
    same(m.coverage, cov, "coverage")
    same(m.unresolved, unres, "unresolved")
    same(m.conflict, conf, "conflict")
  }

  test("EXPECTED.md fixture_mixed: WORK and MENTION") {
    val work = Metrics.of(
      Confusion.of(
        rows((S, A, 2), (S, R, 1), (S, N, 1), (D, A, 1), (D, R, 1), (D, C, 1), (U, A, 1))
      )
    )
    check(work, Some((2, 3)), Some((1, 2)), Some((4, 7)), Some((3, 4)), Some((1, 8)), Some((1, 8)))
    val mention =
      Metrics.of(Confusion.of(rows((S, A, 1), (S, C, 1), (D, R, 2), (U, R, 1), (U, N, 1))))
    check(
      mention,
      Some((1, 1)),
      Some((1, 2)),
      Some((2, 3)),
      Some((2, 3)),
      Some((1, 6)),
      Some((1, 6))
    )
  }

  test("EXPECTED.md fixture_ten_pair, and an empty group is N/A throughout") {
    val work = Metrics.of(Confusion.of(rows((S, A, 2), (S, N, 3), (D, N, 5))))
    check(work, Some((1, 1)), Some((2, 5)), Some((4, 7)), Some((1, 5)), Some((4, 5)), Some((0, 1)))
    check(Metrics.of(Confusion.empty), None, None, None, None, None, None)
  }

  test("EXPECTED.md edge cases: zero accepted; conflict on a SAME pair") {
    check(
      Metrics.of(Confusion.of(rows((S, R, 2), (D, R, 1), (S, N, 1)))),
      None,
      Some((0, 3)),
      None,
      Some((3, 4)),
      Some((1, 4)),
      Some((0, 4))
    )
    check(
      Metrics.of(Confusion.of(rows((S, A, 1), (S, C, 1), (D, R, 1)))),
      Some((1, 1)),
      Some((1, 2)),
      Some((2, 3)),
      Some((2, 3)),
      Some((0, 3)),
      Some((1, 3))
    )
  }

  private val E = Some(MatchPath.ExactId)
  private val B = Some(MatchPath.DeterministicBibliographic)
  private val P = Some(MatchPath.Probabilistic)
  private val L = Some(MatchPath.LlmAdjudicated)
  private def pr(path: Option[MatchPath], l: Label, o: Outcome) = PathRow(path, Vector.empty, l, o)

  // fixture_paths.csv rows SYN-P-W01..W10 and SYN-P-M01..M08, rebuilt from EXPECTED_PATHS.md.
  private val workRows = Vector(
    pr(E, S, A),
    pr(E, S, A),
    pr(E, D, A),
    pr(B, S, A),
    pr(B, D, R),
    pr(P, S, R),
    pr(P, U, A),
    pr(L, S, N),
    pr(L, D, R),
    pr(None, S, C)
  )
  private val mentionRows = Vector(
    pr(E, S, A),
    pr(B, S, A),
    pr(B, D, R),
    pr(P, S, N),
    pr(P, D, A),
    pr(L, S, A),
    pr(L, U, N),
    pr(None, D, C)
  )

  test("EXPECTED_PATHS.md: WORK by path, recall within path, and reconciliation") {
    val (whole, groups) = PathTables.build(workRows).toOption.get
    assert(
      groups.map(_.name) == Vector(
        "EXACT_ID",
        "DETERMINISTIC_BIBLIOGRAPHIC",
        "PROBABILISTIC",
        "LLM_ADJUDICATED",
        "(unassigned)"
      )
    )
    val g = groups.map(x => x.name -> x.metrics).toMap
    check(
      g("EXACT_ID"),
      Some((2, 3)),
      Some((2, 2)),
      Some((4, 5)),
      Some((3, 3)),
      Some((0, 3)),
      Some((0, 3))
    )
    check(
      g("DETERMINISTIC_BIBLIOGRAPHIC"),
      Some((1, 1)),
      Some((1, 1)),
      Some((1, 1)),
      Some((2, 2)),
      Some((0, 2)),
      Some((0, 2))
    )
    check(g("PROBABILISTIC"), None, Some((0, 1)), None, Some((2, 2)), Some((0, 2)), Some((0, 2)))
    check(g("LLM_ADJUDICATED"), None, Some((0, 1)), None, Some((1, 2)), Some((1, 2)), Some((0, 2)))
    check(g("(unassigned)"), None, Some((0, 1)), None, Some((0, 1)), Some((0, 1)), Some((1, 1)))
    check(
      whole,
      Some((3, 4)),
      Some((3, 6)),
      Some((3, 5)),
      Some((8, 10)),
      Some((1, 10)),
      Some((1, 10))
    )
    assert(Metrics.reconcile(whole.table, groups.map(_.metrics.table)).isEmpty)
  }

  test("EXPECTED_PATHS.md: MENTION by path; P = R = 0 gives F1 0, not N/A") {
    val (whole, groups) = PathTables.build(mentionRows).toOption.get
    val g = groups.map(x => x.name -> x.metrics).toMap
    check(
      g("PROBABILISTIC"),
      Some((0, 1)),
      Some((0, 1)),
      Some((0, 1)),
      Some((1, 2)),
      Some((1, 2)),
      Some((0, 2))
    )
    assert(g("PROBABILISTIC").f1.exists(f => f.defined && f.num == 0))
    check(
      g("LLM_ADJUDICATED"),
      Some((1, 1)),
      Some((1, 1)),
      Some((1, 1)),
      Some((1, 2)),
      Some((1, 2)),
      Some((0, 2))
    )
    check(g("(unassigned)"), None, None, None, Some((0, 1)), Some((0, 1)), Some((1, 1)))
    check(whole, Some((3, 4)), Some((3, 4)), Some((3, 4)), Some((5, 8)), Some((2, 8)), Some((1, 8)))
  }

  test("EXPECTED_PATHS.md: overall recomputed from pooled counts, never averaged") {
    val w = PathTables.build(workRows).toOption.get._1.table
    val m = PathTables.build(mentionRows).toOption.get._1.table
    val pooled = Metrics.of(w + m)
    check(
      pooled,
      Some((6, 8)),
      Some((6, 10)),
      Some((2, 3)),
      Some((13, 18)),
      Some((3, 18)),
      Some((2, 18))
    )
    assert(
      Metrics
        .reconcile(
          Confusion.of((workRows ++ mentionRows).map(r => (r.label, r.outcome))),
          Vector(w, m)
        )
        .isEmpty
    )
  }

  test("reconciliation reports a mismatch cell by cell") {
    val whole = Confusion.of(rows((S, A, 2)))
    val bad = Metrics.reconcile(whole, Vector(Confusion.of(rows((S, A, 1)))))
    assert(bad.exists(_.startsWith("SAME x accepted")) && bad.exists(_.startsWith("n:")))
  }

  test("Wilson 95% score interval, hand-computed, clamped, N/A on an empty denominator") {
    def near(a: Double, b: Double) = math.abs(a - b) < 5e-5
    val (lo, hi) = Metrics.wilson(2, 3).get
    assert(near(lo, 0.2077) && near(hi, 0.9385))
    val (lo0, hi0) = Metrics.wilson(0, 4).get
    assert(near(lo0, 0.0) && lo0 >= 0.0 && near(hi0, 0.4899))
    val (lo4, hi4) = Metrics.wilson(4, 4).get
    assert(near(lo4, 0.5101) && near(hi4, 1.0) && hi4 <= 1.0)
    val (l1, h1) = Metrics.wilson(3, 4).get
    assert(near(l1, 0.3006) && near(h1, 0.9544))
    assert(Metrics.wilson(0, 0).isEmpty && Frac(0, 0).wilson.isEmpty)
  }

  test("UNCERTAIN is excluded from P and R but counted in the rate denominators; bounds move it") {
    val t = Confusion.of(rows((S, A, 2), (D, A, 1), (U, A, 1), (U, R, 1), (S, R, 1)))
    val m = Metrics.of(t)
    check(m, Some((2, 3)), Some((2, 3)), Some((2, 3)), Some((6, 6)), Some((0, 6)), Some((0, 6)))
    val asSame = Metrics.of(t.uncertainAs(S))
    check(
      asSame,
      Some((3, 4)),
      Some((3, 5)),
      Some((6, 9)),
      Some((6, 6)),
      Some((0, 6)),
      Some((0, 6))
    )
    val asDiff = Metrics.of(t.uncertainAs(D))
    check(
      asDiff,
      Some((2, 4)),
      Some((2, 3)),
      Some((4, 7)),
      Some((6, 6)),
      Some((0, 6)),
      Some((0, 6))
    )
    assert(t.uncertainAs(S).rowTotal(U) == 0 && t.uncertainAs(S).total == t.total)
  }
}
