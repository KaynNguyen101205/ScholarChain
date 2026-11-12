package scholarchain.matching

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// The reported `score` and the `POINTS=<W>` code of policy `match-scoring-v1` (DRAFT) section 5.2.
// Shared source for core (Scala 3) and core212 (Scala 2.12).

/** `score` = round4(1 / (1 + 2^(−W/10))): `1.0 / (1.0 + StrictMath.pow(2.0, -W / 10.0))` in
  * binary64, then `Math.floor(x * 10000.0 + 0.5) / 10000.0`. StrictMath, so both build variants and
  * every JVM give the same bits. The score never decides an outcome; it is written on ACCEPTED and
  * REJECTED records only.
  */
object MatchScore {

  /** The binary64 score of W. For every W of the label's ranges ([−100, 80] for WORK, [−35, 55] for
    * MENTION) it is finite, in (0, 1) and never −0 (the 181-value table test checks each one).
    */
  def score(w: Long): Double = {
    val x = 1.0 / (1.0 + StrictMath.pow(2.0, (-w).toDouble / 10.0))
    Math.floor(x * 10000.0 + 0.5) / 10000.0
  }

  /** `POINTS=<W>`, W in canonical decimal: no `+`, no leading zero, `-` for negatives. */
  def pointsCode(w: Long): String = "POINTS=" + java.lang.Long.toString(w)

  /** The prefix of the points code. */
  val PointsPrefix: String = "POINTS="
}
