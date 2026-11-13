package scholarchain.rag.runtime

import java.math.{BigDecimal => JBigDecimal, RoundingMode}

import scholarchain.domain.*

/** Metric-definition labels (record 002 §5.6). Fixture-only labels have no published contract
  * (record 003 IR-D-2) and are labelled SYNTHETIC_FIXTURE wherever they appear.
  */
object Definitions {
  val ResearcherMetrics = "researcher-metrics-v1"
  val BridgeProfile = "p9-fixture-bridge-profile-v1"
  val Community = "p9-fixture-community-v1"
  val Component = "p9-fixture-component-summary-v1"
  val Population = "p9-fixture-population-v1"
  val Edge = "coauthor-edge-v1"
  val Path = "p9-fixture-path-v1"
  val Work = "p9-fixture-work-record-v1"
  val Identity = "p9-fixture-registry-v1"
  val BridgeMetric = "betweenness-exact-unnormalized-fixture-v1"

  val fixtureOnly: Vector[String] =
    Vector(BridgeProfile, Community, Component, Population, Path, Work, Identity)
}

/** A metric an atom may name. Each key is carried by exactly one definition (§5.6). */
enum MetricKey(
    val definition: String,
    val collaboration: Option[CollaborationMetric],
    val phrase: String
) {
  case DISTINCT_COAUTHOR_COUNT
      extends MetricKey(
        Definitions.ResearcherMetrics,
        Some(CollaborationMetric.DistinctCoauthorCount),
        "distinct coauthor count"
      )
  case PUBLICATION_COUNT
      extends MetricKey(
        Definitions.ResearcherMetrics,
        Some(CollaborationMetric.PublicationCount),
        "publication count"
      )
  case TOTAL_COAUTHOR_OCCURRENCES
      extends MetricKey(
        Definitions.ResearcherMetrics,
        Some(CollaborationMetric.TotalCoauthorOccurrences),
        "total coauthor occurrences"
      )
  case AVERAGE_COAUTHORS_PER_PAPER
      extends MetricKey(
        Definitions.ResearcherMetrics,
        Some(CollaborationMetric.AverageCoauthorsPerPaper),
        "average coauthors per paper"
      )
  case MAXIMUM_COAUTHORS_ON_ONE_PAPER
      extends MetricKey(
        Definitions.ResearcherMetrics,
        Some(CollaborationMetric.MaximumCoauthorsOnOnePaper),
        "maximum coauthors on a single paper"
      )
  case WEIGHTED_DEGREE
      extends MetricKey(
        Definitions.ResearcherMetrics,
        Some(CollaborationMetric.WeightedDegree),
        "weighted degree"
      )
  case BRIDGE_SCORE
      extends MetricKey(
        Definitions.ResearcherMetrics,
        Some(CollaborationMetric.BridgeScore),
        "betweenness (exact, unnormalized)"
      )
  case CORENESS
      extends MetricKey(
        Definitions.ResearcherMetrics,
        Some(CollaborationMetric.Coreness),
        "coreness"
      )
  case DEGREE extends MetricKey(Definitions.BridgeProfile, None, "degree")
  case NORMALIZED_BETWEENNESS
      extends MetricKey(Definitions.BridgeProfile, None, "betweenness normalized in component")
  case CROSS_COMMUNITY_DEGREE
      extends MetricKey(Definitions.BridgeProfile, None, "cross-community degree")
  case COMMUNITIES_TOUCHED extends MetricKey(Definitions.BridgeProfile, None, "communities touched")
  case PARTICIPATION_COEFFICIENT
      extends MetricKey(Definitions.BridgeProfile, None, "participation coefficient")

  def fromMetrics(m: ResearcherMetrics): Option[Double] = this match {
    case DISTINCT_COAUTHOR_COUNT        => Some(m.distinctCoauthorCount.toDouble)
    case PUBLICATION_COUNT              => Some(m.publicationCount.toDouble)
    case TOTAL_COAUTHOR_OCCURRENCES     => Some(m.totalCoauthorOccurrences.toDouble)
    case AVERAGE_COAUTHORS_PER_PAPER    => Some(m.averageCoauthorsPerPaper)
    case MAXIMUM_COAUTHORS_ON_ONE_PAPER => Some(m.maximumCoauthorsOnOnePaper.toDouble)
    case WEIGHTED_DEGREE                => Some(m.weightedDegree.toDouble)
    case BRIDGE_SCORE                   => m.bridgeScore
    case CORENESS                       => m.coreness.map(_.toDouble)
    case _                              => None
  }

  def fromBridgeProfile(p: BridgeProfile): Option[Double] = this match {
    case DEGREE                    => Some(p.degree.toDouble)
    case NORMALIZED_BETWEENNESS    => Some(p.normalizedBetweenness)
    case CROSS_COMMUNITY_DEGREE    => Some(p.crossCommunityDegree.toDouble)
    case COMMUNITIES_TOUCHED       => Some(p.communitiesTouched.toDouble)
    case PARTICIPATION_COEFFICIENT => Some(p.participationCoefficient)
    case _                         => None
  }
}

object MetricKey {
  def fromWire(s: String): Option[MetricKey] = MetricKey.values.find(_.toString == s)
  def forCollaboration(m: CollaborationMetric): Option[MetricKey] =
    MetricKey.values.find(_.collaboration.contains(m))
}

enum Comparator(val wire: String, val words: String) {
  case EQ extends Comparator("=", "is")
  case GT extends Comparator(">", "is more than")
  case GE extends Comparator(">=", "is at least")
  case LT extends Comparator("<", "is less than")
  case LE extends Comparator("<=", "is at most")
}

object Comparator {
  def fromWire(s: String): Option[Comparator] = Comparator.values.find(_.wire == s)
}

/** Record 002 §8.3, the only numeric matching rule.
  *
  * The stored value is read as `BigDecimal(java.lang.Double.toString(stored))`. A whole stored
  * value matches the same integer, optionally with trailing zero decimals. A fractional stored
  * value with d decimals matches a claim with k decimals, min(2, d) <= k <= 6, equal to the stored
  * value rounded HALF_UP to k decimals. A claim must be a plain decimal literal; anything else (a
  * fraction, a sign, an exponent) does not match.
  */
object NumericMatch {
  private val Literal = """[0-9]+(?:\.[0-9]+)?""".r

  def isLiteral(s: String): Boolean = s != null && s.length <= 32 && Literal.matches(s)

  def stored(d: Double): JBigDecimal = new JBigDecimal(java.lang.Double.toString(d))

  def decimals(literal: String): Int = literal.indexOf('.') match {
    case -1 => 0
    case i  => literal.length - i - 1
  }

  def isWhole(d: Double): Boolean = {
    val s = stored(d)
    s.signum == 0 || s.stripTrailingZeros.scale <= 0
  }

  def equalsStored(claim: String, storedValue: Double): Boolean =
    isLiteral(claim) && {
      val s = stored(storedValue)
      val c = new JBigDecimal(claim)
      if (isWhole(storedValue)) c.compareTo(s) == 0
      else {
        val d = math.max(s.scale, 0)
        val k = decimals(claim)
        k >= math.min(2, d) && k <= 6 && c.compareTo(s.setScale(k, RoundingMode.HALF_UP)) == 0
      }
    }

  /** None when the claim is not a literal. */
  def compare(claim: String, cmp: Comparator, storedValue: Double): Option[Boolean] =
    if (!isLiteral(claim)) None
    else
      Some(cmp match {
        case Comparator.EQ => equalsStored(claim, storedValue)
        case other         =>
          val c = new JBigDecimal(claim).compareTo(stored(storedValue))
          other match {
            case Comparator.GT => c < 0
            case Comparator.GE => c <= 0
            case Comparator.LT => c > 0
            case Comparator.LE => c >= 0
            case Comparator.EQ => c == 0
          }
      })

  /** Plain rendering of a stored double for answers: whole values without decimals. */
  def render(d: Double): String =
    if (isWhole(d)) stored(d).setScale(0, RoundingMode.UNNECESSARY).toPlainString
    else stored(d).toPlainString

  /** A stored fraction rounded HALF_UP to two decimals, for synthesis proposals. */
  def twoDecimals(d: Double): String =
    if (isWhole(d)) render(d) else stored(d).setScale(2, RoundingMode.HALF_UP).toPlainString
}

final case class RankedEntry(id: String, value: Double)

/** The fixed §6 ranking rules: value descending, ties broken by researcher ID ascending in unsigned
  * UTF-8 order. Tie groups use exact stored equality. Used by the fake synthesizer to propose and
  * by the verifier to recompute from cited evidence.
  */
object Ranking {
  def order(entries: Vector[RankedEntry]): Vector[RankedEntry] =
    entries.sortWith { (a, b) =>
      if (a.value != b.value) a.value > b.value else UnsignedUtf8.compare(a.id, b.id) < 0
    }

  /** Groups of equal value, in order, with every member (including those past a cut). */
  def groups(sorted: Vector[RankedEntry]): Vector[(Double, Vector[String])] =
    sorted.foldLeft(Vector.empty[(Double, Vector[String])]) { (acc, e) =>
      acc.lastOption match {
        case Some((v, ms)) if v == e.value => acc.init :+ (v -> (ms :+ e.id))
        case _                             => acc :+ (e.value -> Vector(e.id))
      }
    }

  /** Tie groups (size >= 2) that contain at least one of the shown rows. */
  def tieGroupsTouching(
      sorted: Vector[RankedEntry],
      limit: Int
  ): Vector[(Double, Vector[String])] = {
    val shown = sorted.take(limit).map(_.id).toSet
    groups(sorted).filter { case (_, ms) => ms.size >= 2 && ms.exists(shown.contains) }
  }

  /** Some((value, group size)) when the limit falls inside a tie group. */
  def cut(sorted: Vector[RankedEntry], limit: Int): Option[(Double, Int)] =
    if (limit >= 1 && sorted.size > limit && sorted(limit - 1).value == sorted(limit).value) {
      val v = sorted(limit).value
      Some(v -> sorted.count(_.value == v))
    } else None

  /** Standard competition ranks (1, 1, 3, ...): equal values share a rank, so order never implies a
    * strict difference the values do not show.
    */
  def competitionRanks(sorted: Vector[RankedEntry]): Vector[Int] =
    sorted.indices.toVector.map(i => sorted.indexWhere(_.value == sorted(i).value) + 1)
}
