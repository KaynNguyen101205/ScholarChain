package scholarchain.domain

import upickle.default.ReadWriter

// Enumerations with explicit, stable wire values.
//
// Each member carries its own `wire` string, independent of the Scala name, so renaming a Scala
// identifier cannot change the wire. There is no UNKNOWN member: an unknown wire value is a decode
// failure. Adding a member is a contract change and needs a new schema version for every record
// that carries the enum.
//
// Members marked PROPOSAL are not taken verbatim from the project assignment. Their spelling, or
// their existence, is a design choice that a human should confirm.
//
// Build compatibility: sealed abstract classes and case objects, not the Scala 3 `enum`, so the
// same source compiles for core (Scala 3) and core212 (Scala 2.12).
//
// Java serialization (record 343): WireEnum extends java.io.Serializable, so every enum base class
// is serializable and a record holding a member survives a Spark shuffle, spill or broadcast. A
// member deserializes to its singleton: Scala 2.12 case objects resolve through their generated
// `readResolve`, Scala 3 objects through `scala.runtime.ModuleSerializationProxy`. No wire value,
// codec, ID, `equals` or `hashCode` depends on it.

trait WireEnum extends java.io.Serializable {
  def wire: String
}

/** Shared lookup and uPickle codec for one enum. The codec is written by hand with `bimap`, never
  * macro-derived, so it is identical in both build variants and never emits `$type`.
  */
abstract class WireEnumCompanion[T <: WireEnum](val typeName: String) {

  def values: Vector[T]

  final def fromWire(wire: String): Option[T] = values.find(_.wire == wire)

  final def parse(wire: String): Either[String, T] =
    fromWire(wire) match {
      case Some(v) => Right(v)
      case None    =>
        Left(
          "unknown " + typeName + " value " + String.valueOf(wire) + "; expected one of " +
            values.map(_.wire).mkString("[", ", ", "]")
        )
    }

  /** A bare JSON string codec. A decode failure of an unknown value raises upickle's Abort. */
  final lazy val readWriter: ReadWriter[T] =
    upickle.default
      .readwriter[String]
      .bimap[T](
        (v: T) => v.wire,
        (s: String) =>
          parse(s) match {
            case Right(v)      => v
            case Left(message) => throw upickle.core.Abort(message)
          }
      )
}

/** Where a record or a piece of evidence came from. */
sealed abstract class SourceType(val wire: String, val namespace: Option[String]) extends WireEnum

object SourceType extends WireEnumCompanion[SourceType]("SourceType") {
  // Dataset names follow the assignment's dataset list. The constant spelling is a PROPOSAL.
  // `namespace` is the lowercase prefix used by authoritative work IDs, for example `dblp:<key>`.
  case object Dblp extends SourceType("DBLP", Some("dblp"))
  case object OpenAlex extends SourceType("OPENALEX", Some("openalex"))
  case object OpenCitations extends SourceType("OPENCITATIONS", Some("opencitations"))
  case object Crossref extends SourceType("CROSSREF", Some("crossref"))
  case object Arxiv extends SourceType("ARXIV", Some("arxiv"))
  // ORCID has no work namespace: it identifies researchers, and `orcid:` prefixes researcher IDs.
  // Giving it a work namespace too would let one string parse as both a work ID and a researcher ID.
  case object Orcid extends SourceType("ORCID", None)
  case object SemanticScholar extends SourceType("SEMANTIC_SCHOLAR", Some("semantic_scholar"))
  case object S2orc extends SourceType("S2ORC", Some("s2orc"))
  case object PapersWithCode extends SourceType("PAPERS_WITH_CODE", Some("papers_with_code"))
  // PROPOSAL (invented): records ScholarChain generates, and runtime user input. They have no
  // authoritative namespace, so they cannot prefix a work ID.
  case object ScholarchainDerived extends SourceType("SCHOLARCHAIN_DERIVED", None)
  case object UserQuery extends SourceType("USER_QUERY", None)

  val values: Vector[SourceType] = Vector(
    Dblp,
    OpenAlex,
    OpenCitations,
    Crossref,
    Arxiv,
    Orcid,
    SemanticScholar,
    S2orc,
    PapersWithCode,
    ScholarchainDerived,
    UserQuery
  )

  /** The members that may prefix an authoritative work ID. */
  val withNamespace: Vector[SourceType] = values.filter(_.namespace.isDefined)

  implicit val rw: ReadWriter[SourceType] = readWriter
}

/** Outcome of one entity-linkage decision. The four values are verbatim from the assignment. */
sealed abstract class MatchOutcome(val wire: String) extends WireEnum

object MatchOutcome extends WireEnumCompanion[MatchOutcome]("MatchOutcome") {
  case object Accepted extends MatchOutcome("ACCEPTED")
  case object Rejected extends MatchOutcome("REJECTED")
  case object Unresolved extends MatchOutcome("UNRESOLVED")
  case object Conflict extends MatchOutcome("CONFLICT")

  val values: Vector[MatchOutcome] = Vector(Accepted, Rejected, Unresolved, Conflict)

  implicit val rw: ReadWriter[MatchOutcome] = readWriter
}

/** Kind of supporting evidence. TEXT_CHUNK is from the assignment's evidence example. The other
  * members are a PROPOSAL (invented from the assignment's deterministic and semantic evidence).
  */
sealed abstract class EvidenceType(val wire: String) extends WireEnum

object EvidenceType extends WireEnumCompanion[EvidenceType]("EvidenceType") {
  case object TextChunk extends EvidenceType("TEXT_CHUNK")
  case object Metric extends EvidenceType("METRIC")
  case object GraphPath extends EvidenceType("GRAPH_PATH")
  case object GraphEdge extends EvidenceType("GRAPH_EDGE")
  case object WorkRecord extends EvidenceType("WORK_RECORD")
  case object SemanticSummary extends EvidenceType("SEMANTIC_SUMMARY")
  case object IdentityMatch extends EvidenceType("IDENTITY_MATCH")

  val values: Vector[EvidenceType] =
    Vector(TextChunk, Metric, GraphPath, GraphEdge, WorkRecord, SemanticSummary, IdentityMatch)

  implicit val rw: ReadWriter[EvidenceType] = readWriter
}

/** A collaboration measure. DISTINCT_COAUTHOR_COUNT is from the assignment's REST example. The rest
  * is a PROPOSAL (spellings invented from the assignment's metric definitions).
  */
sealed abstract class CollaborationMetric(val wire: String) extends WireEnum

object CollaborationMetric extends WireEnumCompanion[CollaborationMetric]("CollaborationMetric") {
  case object DistinctCoauthorCount extends CollaborationMetric("DISTINCT_COAUTHOR_COUNT")
  case object PublicationCount extends CollaborationMetric("PUBLICATION_COUNT")
  case object TotalCoauthorOccurrences extends CollaborationMetric("TOTAL_COAUTHOR_OCCURRENCES")
  case object AverageCoauthorsPerPaper extends CollaborationMetric("AVERAGE_COAUTHORS_PER_PAPER")
  case object MaximumCoauthorsOnOnePaper
      extends CollaborationMetric("MAXIMUM_COAUTHORS_ON_ONE_PAPER")
  case object WeightedDegree extends CollaborationMetric("WEIGHTED_DEGREE")
  case object BridgeScore extends CollaborationMetric("BRIDGE_SCORE")
  case object Coreness extends CollaborationMetric("CORENESS")

  val values: Vector[CollaborationMetric] = Vector(
    DistinctCoauthorCount,
    PublicationCount,
    TotalCoauthorOccurrences,
    AverageCoauthorsPerPaper,
    MaximumCoauthorsOnOnePaper,
    WeightedDegree,
    BridgeScore,
    Coreness
  )

  implicit val rw: ReadWriter[CollaborationMetric] = readWriter
}

/** An operation a query plan may request. The meanings follow the assignment's query examples. The
  * spelling, and VENUE_FILTER itself, are a PROPOSAL.
  */
sealed abstract class QueryOperation(val wire: String) extends WireEnum

object QueryOperation extends WireEnumCompanion[QueryOperation]("QueryOperation") {
  case object ResearcherRanking extends QueryOperation("RESEARCHER_RANKING")
  case object MaximumTeamSize extends QueryOperation("MAXIMUM_TEAM_SIZE")
  case object DirectCoauthors extends QueryOperation("DIRECT_COAUTHORS")
  case object ShortestPath extends QueryOperation("SHORTEST_PATH")
  case object ComponentLookup extends QueryOperation("COMPONENT_LOOKUP")
  case object CommunityComparison extends QueryOperation("COMMUNITY_COMPARISON")
  case object BridgeRanking extends QueryOperation("BRIDGE_RANKING")
  case object TemporalComparison extends QueryOperation("TEMPORAL_COMPARISON")
  case object TopicFilter extends QueryOperation("TOPIC_FILTER")
  case object InstitutionFilter extends QueryOperation("INSTITUTION_FILTER")
  case object VenueFilter extends QueryOperation("VENUE_FILTER")
  case object SemanticExplanation extends QueryOperation("SEMANTIC_EXPLANATION")

  val values: Vector[QueryOperation] = Vector(
    ResearcherRanking,
    MaximumTeamSize,
    DirectCoauthors,
    ShortestPath,
    ComponentLookup,
    CommunityComparison,
    BridgeRanking,
    TemporalComparison,
    TopicFilter,
    InstitutionFilter,
    VenueFilter,
    SemanticExplanation
  )

  implicit val rw: ReadWriter[QueryOperation] = readWriter
}

/** How well the evidence supports a claim. The four values are verbatim from the assignment. */
sealed abstract class VerificationStatus(val wire: String) extends WireEnum

object VerificationStatus extends WireEnumCompanion[VerificationStatus]("VerificationStatus") {
  case object Verified extends VerificationStatus("VERIFIED")
  case object PartiallySupported extends VerificationStatus("PARTIALLY_SUPPORTED")
  case object Unsupported extends VerificationStatus("UNSUPPORTED")
  case object Conflicting extends VerificationStatus("CONFLICTING")

  val values: Vector[VerificationStatus] =
    Vector(Verified, PartiallySupported, Unsupported, Conflicting)

  implicit val rw: ReadWriter[VerificationStatus] = readWriter
}

/** Node classes of the research graph, from the assignment's graph model. The wire value is the
  * class name, which is also the property-graph label.
  */
sealed abstract class NodeClass(val wire: String) extends WireEnum

object NodeClass extends WireEnumCompanion[NodeClass]("NodeClass") {
  case object Researcher extends NodeClass("Researcher")
  case object AuthorMention extends NodeClass("AuthorMention")
  case object Work extends NodeClass("Work")
  case object Venue extends NodeClass("Venue")
  case object Institution extends NodeClass("Institution")
  case object Topic extends NodeClass("Topic")
  case object TextChunk extends NodeClass("TextChunk")
  case object DatasetSnapshot extends NodeClass("DatasetSnapshot")

  val values: Vector[NodeClass] =
    Vector(Researcher, AuthorMention, Work, Venue, Institution, Topic, TextChunk, DatasetSnapshot)

  implicit val rw: ReadWriter[NodeClass] = readWriter
}

/** Edge classes of the research graph, from the assignment's graph model. `directed` is false only
  * for COAUTHORED_WITH, which the assignment defines as an undirected logical relationship.
  * Citation edges are not included: the assignment makes them optional enrichment.
  */
sealed abstract class EdgeClass(val wire: String, val directed: Boolean) extends WireEnum

object EdgeClass extends WireEnumCompanion[EdgeClass]("EdgeClass") {
  case object Authored extends EdgeClass("AUTHORED", true)
  case object ResolvesTo extends EdgeClass("RESOLVES_TO", true)
  case object CoauthoredWith extends EdgeClass("COAUTHORED_WITH", false)
  case object PublishedIn extends EdgeClass("PUBLISHED_IN", true)
  case object AffiliatedWith extends EdgeClass("AFFILIATED_WITH", true)
  case object HasTopic extends EdgeClass("HAS_TOPIC", true)
  case object DerivedFrom extends EdgeClass("DERIVED_FROM", true)
  case object SupportedBy extends EdgeClass("SUPPORTED_BY", true)

  val values: Vector[EdgeClass] = Vector(
    Authored,
    ResolvesTo,
    CoauthoredWith,
    PublishedIn,
    AffiliatedWith,
    HasTopic,
    DerivedFrom,
    SupportedBy
  )

  implicit val rw: ReadWriter[EdgeClass] = readWriter
}

/** How a canonical researcher's identity was established. PROPOSAL (invented): the assignment
  * requires identity basis to be visible, and this is the smallest set the ID rules need.
  */
sealed abstract class IdentityBasis(val wire: String) extends WireEnum

object IdentityBasis extends WireEnumCompanion[IdentityBasis]("IdentityBasis") {
  case object ExternalIdentifier extends IdentityBasis("EXTERNAL_IDENTIFIER")
  case object SourceAuthorKey extends IdentityBasis("SOURCE_AUTHOR_KEY")

  val values: Vector[IdentityBasis] = Vector(ExternalIdentifier, SourceAuthorKey)

  implicit val rw: ReadWriter[IdentityBasis] = readWriter
}
