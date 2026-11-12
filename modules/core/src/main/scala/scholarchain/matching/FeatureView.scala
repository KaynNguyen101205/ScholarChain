package scholarchain.matching

import scholarchain.domain.{CandidateFeature, FeatureStatus}

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// Read access to a candidate's typed features under the absent-status rule of policy
// `match-scoring-v1` (DRAFT) section 0.1. Shared source for core (Scala 3) and core212 (Scala 2.12).

/** The features of one candidate, by name.
  *
  * Absent-status rule (section 0.1): every comparison of a feature with a constant holds only when
  * the feature is PRESENT and the comparison holds on its value; for any other status
  * (MISSING_LEFT, MISSING_RIGHT, MISSING_BOTH, NOT_APPLICABLE, or a name not in the list) it is
  * FALSE, whatever the operator. "is not = v" is the negation of "= v", so it holds for an absent
  * feature. A comparison of two features holds only when both are present. All arithmetic is on
  * 64-bit integers.
  */
final class FeatureView(features: Vector[CandidateFeature]) {

  private val byName: Map[String, CandidateFeature] = features.map(f => (f.name, f)).toMap

  /** The value of a PRESENT feature, otherwise None. */
  def value(name: String): Option[Long] =
    byName.get(name) match {
      case Some(f) if f.status == FeatureStatus.Present => f.value
      case _                                            => None
    }

  def present(name: String): Boolean = value(name).isDefined

  /** `f.name` = v. */
  def is(name: String, v: Long): Boolean = value(name).contains(v)

  /** `f.name` is not = v: true when absent or different. */
  def isNot(name: String, v: Long): Boolean = !is(name, v)

  /** `f.name` ≤ v. */
  def le(name: String, v: Long): Boolean = value(name).exists(_ <= v)

  /** `f.name` ≥ v. */
  def ge(name: String, v: Long): Boolean = value(name).exists(_ >= v)

  /** `f.name` > v. */
  def gt(name: String, v: Long): Boolean = value(name).exists(_ > v)

  /** `f.a` = `f.b`, both present. */
  def sameAs(a: String, b: String): Boolean =
    (value(a), value(b)) match {
      case (Some(x), Some(y)) => x == y
      case _                  => false
    }

  /** `f.a` ≠ `f.b`, both present. */
  def differsFrom(a: String, b: String): Boolean =
    (value(a), value(b)) match {
      case (Some(x), Some(y)) => x != y
      case _                  => false
    }

  /** J(inter, union) ≥ num/den (section 0.1): both present, `union > 0` and `den·inter ≥ num·union`
    * in 64-bit integers. Feature values are at most 2^53 and num, den at most 10, so no product
    * overflows.
    */
  def ratioAtLeast(inter: String, union: String, num: Long, den: Long): Boolean =
    (value(inter), value(union)) match {
      case (Some(i), Some(u)) => u > 0L && den * i >= num * u
      case _                  => false
    }
}
