package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite
import upickle.default.{read, write}

class EnumSpec extends AnyFunSuite {

  test("SourceType wire values are frozen") {
    assertResult(
      Vector(
        "DBLP",
        "OPENALEX",
        "OPENCITATIONS",
        "CROSSREF",
        "ARXIV",
        "ORCID",
        "SEMANTIC_SCHOLAR",
        "S2ORC",
        "PAPERS_WITH_CODE",
        "SCHOLARCHAIN_DERIVED",
        "USER_QUERY"
      )
    )(SourceType.values.map(_.wire))
  }

  test("MatchOutcome wire values are frozen") {
    assertResult(Vector("ACCEPTED", "REJECTED", "UNRESOLVED", "CONFLICT"))(
      MatchOutcome.values.map(_.wire)
    )
  }

  test("EvidenceType wire values are frozen") {
    assertResult(
      Vector(
        "TEXT_CHUNK",
        "METRIC",
        "GRAPH_PATH",
        "GRAPH_EDGE",
        "WORK_RECORD",
        "SEMANTIC_SUMMARY",
        "IDENTITY_MATCH"
      )
    )(EvidenceType.values.map(_.wire))
  }

  test("CollaborationMetric wire values are frozen") {
    assertResult(
      Vector(
        "DISTINCT_COAUTHOR_COUNT",
        "PUBLICATION_COUNT",
        "TOTAL_COAUTHOR_OCCURRENCES",
        "AVERAGE_COAUTHORS_PER_PAPER",
        "MAXIMUM_COAUTHORS_ON_ONE_PAPER",
        "WEIGHTED_DEGREE",
        "BRIDGE_SCORE",
        "CORENESS"
      )
    )(CollaborationMetric.values.map(_.wire))
  }

  test("QueryOperation wire values are frozen") {
    assertResult(
      Vector(
        "RESEARCHER_RANKING",
        "MAXIMUM_TEAM_SIZE",
        "DIRECT_COAUTHORS",
        "SHORTEST_PATH",
        "COMPONENT_LOOKUP",
        "COMMUNITY_COMPARISON",
        "BRIDGE_RANKING",
        "TEMPORAL_COMPARISON",
        "TOPIC_FILTER",
        "INSTITUTION_FILTER",
        "VENUE_FILTER",
        "SEMANTIC_EXPLANATION"
      )
    )(QueryOperation.values.map(_.wire))
  }

  test("VerificationStatus wire values are frozen") {
    assertResult(Vector("VERIFIED", "PARTIALLY_SUPPORTED", "UNSUPPORTED", "CONFLICTING"))(
      VerificationStatus.values.map(_.wire)
    )
  }

  test("NodeClass and EdgeClass wire values are frozen, and only COAUTHORED_WITH is undirected") {
    assertResult(
      Vector(
        "Researcher",
        "AuthorMention",
        "Work",
        "Venue",
        "Institution",
        "Topic",
        "TextChunk",
        "DatasetSnapshot"
      )
    )(NodeClass.values.map(_.wire))
    assertResult(
      Vector(
        "AUTHORED",
        "RESOLVES_TO",
        "COAUTHORED_WITH",
        "PUBLISHED_IN",
        "AFFILIATED_WITH",
        "HAS_TOPIC",
        "DERIVED_FROM",
        "SUPPORTED_BY"
      )
    )(EdgeClass.values.map(_.wire))
    assertResult(Vector("COAUTHORED_WITH"))(EdgeClass.values.filterNot(_.directed).map(_.wire))
  }

  test("IdentityBasis wire values are frozen") {
    assertResult(Vector("EXTERNAL_IDENTIFIER", "SOURCE_AUTHOR_KEY"))(
      IdentityBasis.values.map(_.wire)
    )
  }

  test("every enum has distinct wire values and no UNKNOWN member") {
    val all: Vector[Vector[WireEnum]] = Vector(
      SourceType.values,
      MatchOutcome.values,
      EvidenceType.values,
      CollaborationMetric.values,
      QueryOperation.values,
      VerificationStatus.values,
      NodeClass.values,
      EdgeClass.values,
      IdentityBasis.values
    )
    all.foreach { values =>
      assertResult(values.size)(values.map(_.wire).distinct.size)
      assert(!values.exists(_.wire.toUpperCase == "UNKNOWN"))
    }
  }

  test("a SourceType member maps to a lowercase namespace only when it is a dataset") {
    assertResult(Some("dblp"))(SourceType.Dblp.namespace)
    assertResult(None)(SourceType.UserQuery.namespace)
    assertResult(None)(SourceType.ScholarchainDerived.namespace)
    assertResult(8)(SourceType.withNamespace.size)
    assertResult(None)(SourceType.Orcid.namespace)
  }

  test("uPickle writes an enum as a bare JSON string, with no $type") {
    assertResult("\"DBLP\"")(write(SourceType.Dblp: SourceType))
    assertResult("\"COAUTHORED_WITH\"")(write(EdgeClass.CoauthoredWith: EdgeClass))
    assertResult("\"Researcher\"")(write(NodeClass.Researcher: NodeClass))
    assertResult("[\"ACCEPTED\",\"CONFLICT\"]")(
      write(Vector[MatchOutcome](MatchOutcome.Accepted, MatchOutcome.Conflict))
    )
  }

  test("uPickle reads each wire value back to the same member") {
    SourceType.values.foreach(v => assertResult(v)(read[SourceType]("\"" + v.wire + "\"")))
    EdgeClass.values.foreach(v => assertResult(v)(read[EdgeClass]("\"" + v.wire + "\"")))
    VerificationStatus.values.foreach(v =>
      assertResult(v)(read[VerificationStatus]("\"" + v.wire + "\""))
    )
  }

  test("an unknown wire value is a decode failure, in parse and in uPickle") {
    assert(SourceType.parse("dblp").isLeft)
    assert(SourceType.parse("UNKNOWN").isLeft)
    assert(SourceType.parse("").isLeft)
    assert(MatchOutcome.parse("accepted").isLeft)
    assert(SourceType.parse("nope").errs.contains("expected one of"))
    intercept[Exception](read[SourceType]("\"nope\""))
    intercept[Exception](read[SourceType]("{\"$type\":\"DBLP\"}"))
  }

  // ---- Phase 4C enums (additive) ------------------------------------------------------------

  test("4C: SourceSubjectKind wire values are frozen, with no RESEARCHER member") {
    assertResult(Vector("WORK", "MENTION", "INSTITUTION", "TOPIC"))(
      SourceSubjectKind.values.map(_.wire)
    )
  }

  test("4C: IdentifierNamespace wire values are frozen, including openalex-ids-other") {
    assertResult(
      Vector(
        "doi",
        "openalex-work",
        "mag",
        "pmid",
        "pmcid",
        "openalex-ids-other",
        "openalex-author",
        "orcid",
        "openalex-institution",
        "ror",
        "openalex-topic"
      )
    )(IdentifierNamespace.values.map(_.wire))
  }

  test("4C: SourceAssociationKind wire values are frozen") {
    assertResult(Vector("MENTION_INSTITUTION", "WORK_TOPIC", "WORK_PRIMARY_TOPIC"))(
      SourceAssociationKind.values.map(_.wire)
    )
  }

  test("4C: the new enums have distinct wire values, no UNKNOWN member, and a strict codec") {
    val all: Vector[Vector[WireEnum]] =
      Vector(SourceSubjectKind.values, IdentifierNamespace.values, SourceAssociationKind.values)
    all.foreach { values =>
      assertResult(values.size)(values.map(_.wire).distinct.size)
      assert(!values.exists(_.wire.toUpperCase == "UNKNOWN"))
    }
    IdentifierNamespace.values.foreach { v =>
      assertResult(v)(read[IdentifierNamespace]("\"" + v.wire + "\""))
    }
    assertResult("\"WORK_TOPIC\"")(write(SourceAssociationKind.WorkTopic: SourceAssociationKind))
    assert(IdentifierNamespace.parse("DOI").isLeft)
    assert(IdentifierNamespace.parse("openalex").isLeft)
    assert(SourceSubjectKind.parse("RESEARCHER").isLeft)
    intercept[Exception](read[SourceAssociationKind]("\"HAS_TOPIC\""))
  }
}
