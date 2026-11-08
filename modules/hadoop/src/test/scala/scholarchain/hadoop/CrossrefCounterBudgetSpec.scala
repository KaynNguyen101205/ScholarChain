package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import CrossrefTestSupport.*

// The CROSSREF counter and tally catalogs, frozen literally in phase-4g/16 §5 with the rulings of
// phase-4g/23 (the 19 REJECT_<reason> names are the existing SourceRejectReason wire values), and
// the OpenAlex catalogs pinned as exact lists, so that 4G changes neither. The run-level budget
// check uses SYNTHETIC lines (DEFENSIVE).
class CrossrefCounterBudgetSpec extends AnyFunSuite {

  private def names(c: Vector[CounterName]): Vector[String] = c.map(n => n.group + "/" + n.name)

  test("the Crossref counter catalog is exactly the 42 names of 16 §5, in order, at most 64") {
    val expected = Vector(
      "ScholarChainIngest/INPUT",
      "ScholarChainIngest/ACCEPTED",
      "ScholarChainIngest/REJECTED",
      "ScholarChainIngest/DUPLICATE",
      "ScholarChainIngest/CONFLICT",
      "ScholarChainIngest/MISSING_KEY",
      "ScholarChainIngest/SCHEMA_FAILURE",
      "ScholarChainCrossref/REJECT_RECORD_TOO_LARGE",
      "ScholarChainCrossref/REJECT_BLANK_LINE",
      "ScholarChainCrossref/REJECT_INVALID_ENCODING",
      "ScholarChainCrossref/REJECT_JSON_TOO_DEEP",
      "ScholarChainCrossref/REJECT_MALFORMED_JSON",
      "ScholarChainCrossref/REJECT_NOT_A_JSON_OBJECT",
      "ScholarChainCrossref/REJECT_TOO_MANY_AUTHORS",
      "ScholarChainCrossref/REJECT_TOO_MANY_ARRAY_MEMBERS",
      "ScholarChainCrossref/REJECT_TOO_MANY_ASSERTIONS",
      "ScholarChainCrossref/REJECT_TOO_MANY_ASSOCIATIONS",
      "ScholarChainCrossref/REJECT_MALFORMED_FIELD",
      "ScholarChainCrossref/REJECT_INVALID_TEXT",
      "ScholarChainCrossref/REJECT_MISSING_ID",
      "ScholarChainCrossref/REJECT_INVALID_ANCHOR",
      "ScholarChainCrossref/REJECT_MISSING_TITLE",
      "ScholarChainCrossref/REJECT_INVALID_YEAR",
      "ScholarChainCrossref/REJECT_BLANK_AUTHOR",
      "ScholarChainCrossref/REJECT_SCHEMA_FAILURE",
      "ScholarChainCrossref/REJECT_BUNDLE_TOO_LARGE",
      "ScholarChainCrossref/NO_FINAL_NEWLINE",
      "ScholarChainCrossref/MENTIONS",
      "ScholarChainCrossref/ASSERTIONS_DOI",
      "ScholarChainCrossref/ASSERTIONS_ORCID",
      "ScholarChainCrossref/ASSERTIONS_ROR",
      "ScholarChainCrossref/YEAR_POPULATED",
      "ScholarChainCrossref/YEAR_ABSENT",
      "ScholarChainCrossref/VENUE_POPULATED",
      "ScholarChainCrossref/VENUE_ABSENT",
      "ScholarChainCrossref/AUTHORLESS_WORKS",
      "ScholarChainCrossref/PUBLISHED_WORKS",
      "ScholarChainCrossref/PUBLISHED_MENTIONS",
      "ScholarChainCrossref/PUBLISHED_ASSERTIONS",
      "ScholarChainCrossref/PUBLISHED_VENUES",
      "ScholarChainCrossref/CONFLICT_BUNDLES",
      "ScholarChainCrossref/VENUE_VARIANT"
    )
    assertResult(expected)(names(CrossrefCounters.Catalog))
    assertResult(42)(CrossrefCounters.Catalog.size)
    assertResult(7)(CrossrefCounters.Catalog.count(_.group == "ScholarChainIngest"))
    assertResult(35)(CrossrefCounters.Catalog.count(_.group == CrossrefCounters.Group))
    assertResult("ScholarChainCrossref")(CrossrefCounters.Group)
    assert(CrossrefCounters.Catalog.size <= 64)
    assertResult(
      SourceRejectReason.values.map(r => "REJECT_" + r.wire)
    )(CrossrefCounters.Catalog.slice(7, 26).map(_.name))
    assert(CrossrefCounters.Catalog.exists(_.name == "REJECT_TOO_MANY_ASSOCIATIONS"))
  }

  test("the Crossref tally catalog is exactly the 106 names of 16 §5, at most 128 and 64 long") {
    val expected = Vector(
      "ABSTRACT_NOT_PROCESSED",
      "AFFILIATION_ID_OTHER_TYPE",
      "AUTHENTICATED_ORCID_FALSE",
      "AUTHENTICATED_ORCID_TRUE",
      "AUTHENTICATED_ORCID_UNREADABLE",
      "AUTHENTICATED_ORCID_WITHOUT_ORCID",
      "BLANK_MEMBER_CONTAINER_TITLE",
      "BLANK_MEMBER_ISBN",
      "BLANK_MEMBER_ISSN",
      "BLANK_MEMBER_TITLE",
      "CONTAINER_TITLE_EXTRA_MEMBER",
      "DOI_RAW_DIFFERS_FROM_NORMALIZED",
      "FAMILY_ONLY_NAME",
      "FIELD_BLANK_AFFILIATION_ID",
      "FIELD_BLANK_AFFILIATION_NAME",
      "FIELD_BLANK_CONTAINER_TITLE",
      "FIELD_BLANK_FAMILY",
      "FIELD_BLANK_GIVEN",
      "FIELD_BLANK_NAME",
      "FIELD_BLANK_ORCID",
      "FIELD_BLANK_SEQUENCE",
      "FIELD_BLANK_TYPE",
      "FIELD_MISSING_AFFILIATION",
      "FIELD_MISSING_AFFILIATION_NAME",
      "FIELD_MISSING_AUTHENTICATED_ORCID",
      "FIELD_MISSING_AUTHOR",
      "FIELD_MISSING_CONTAINER_TITLE",
      "FIELD_MISSING_CREATED",
      "FIELD_MISSING_DEPOSITED",
      "FIELD_MISSING_FAMILY",
      "FIELD_MISSING_GIVEN",
      "FIELD_MISSING_INDEXED",
      "FIELD_MISSING_ISBN",
      "FIELD_MISSING_ISSN",
      "FIELD_MISSING_ISSUED",
      "FIELD_MISSING_IS_REFERENCED_BY_COUNT",
      "FIELD_MISSING_MEMBER",
      "FIELD_MISSING_ORCID",
      "FIELD_MISSING_PREFIX",
      "FIELD_MISSING_PUBLISHED_ONLINE",
      "FIELD_MISSING_PUBLISHED_PRINT",
      "FIELD_MISSING_PUBLISHER",
      "FIELD_MISSING_ROLE",
      "FIELD_MISSING_SEQUENCE",
      "FIELD_MISSING_TYPE",
      "FIELD_NULL_AFFILIATION",
      "FIELD_NULL_AFFILIATION_NAME",
      "FIELD_NULL_AUTHENTICATED_ORCID",
      "FIELD_NULL_AUTHOR",
      "FIELD_NULL_CONTAINER_TITLE",
      "FIELD_NULL_CREATED",
      "FIELD_NULL_DEPOSITED",
      "FIELD_NULL_FAMILY",
      "FIELD_NULL_GIVEN",
      "FIELD_NULL_INDEXED",
      "FIELD_NULL_ISBN",
      "FIELD_NULL_ISSN",
      "FIELD_NULL_ISSUED",
      "FIELD_NULL_IS_REFERENCED_BY_COUNT",
      "FIELD_NULL_MEMBER",
      "FIELD_NULL_NAME",
      "FIELD_NULL_ORCID",
      "FIELD_NULL_PREFIX",
      "FIELD_NULL_PUBLISHED_ONLINE",
      "FIELD_NULL_PUBLISHED_PRINT",
      "FIELD_NULL_PUBLISHER",
      "FIELD_NULL_ROLE",
      "FIELD_NULL_SEQUENCE",
      "FIELD_NULL_TYPE",
      "FIRST_SEQUENCE_NOT_AT_POSITION_0",
      "FUNDER_NOT_PROCESSED",
      "GIVEN_ONLY_NAME",
      "ISBN_NOT_STORED",
      "ISSN_NOT_STORED",
      "ISSUED_DATE_PRECISION_DROPPED",
      "ISSUED_EXTRA_DATE_PARTS",
      "ISSUED_YEAR_NULL",
      "LICENSE_NOT_PROCESSED",
      "LINK_NOT_PROCESSED",
      "MULTIPLE_FIRST_SEQUENCE",
      "NAME_PARTS_NOT_STORED",
      "NAME_WITH_GIVEN_OR_FAMILY",
      "NOT_STORED_FIELD",
      "NOT_STORED_FIELD_UNREADABLE",
      "NO_FIRST_SEQUENCE_AUTHOR",
      "NULL_MEMBER_AFFILIATION",
      "NULL_MEMBER_CONTAINER_TITLE",
      "NULL_MEMBER_ISBN",
      "NULL_MEMBER_ISSN",
      "NULL_MEMBER_TITLE",
      "ORCID_NOT_NORMALIZED",
      "ORGANIZATION_NAME_AUTHOR",
      "REFERENCE_NOT_PROCESSED",
      "REJECT_EXCERPT_SUPPRESSED",
      "ROLE_NOT_AUTHOR",
      "ROLE_NOT_STORED",
      "SEQUENCE_NOT_STORED",
      "SEQUENCE_UNKNOWN_VALUE",
      "SUBJECT_NOT_PROCESSED",
      "TITLE_EXTRA_MEMBER",
      "UNMAPPED_NESTED_FIELD",
      "UNMAPPED_TOP_LEVEL_FIELD",
      "YEAR_CONFLICT_PUBLISHED_ONLINE",
      "YEAR_CONFLICT_PUBLISHED_PRINT",
      "YEAR_ONLY_IN_PUBLISHED_DATES",
      "ZERO_AUTHOR_WORK"
    )
    assertResult(expected)(CrossrefFieldTally.Catalog)
    assertResult(106)(CrossrefFieldTally.Catalog.size)
    assertResult(46)(CrossrefFieldTally.MissingNull.size * 2)
    assertResult(9)(CrossrefFieldTally.Blank.size)
    assertResult(9)(CrossrefFieldTally.Members.size)
    assertResult(41)(CrossrefFieldTally.Named.size)
    assert(CrossrefFieldTally.Catalog.forall(_.length <= 64))
    assert(CrossrefFieldTally.Catalog.map(_.length).max <= 36)
    assert(CrossrefFieldTally.isKnown("FIELD_MISSING_AUTHENTICATED_ORCID"))
    assert(CrossrefFieldTally.isKnown("FIELD_MISSING_ORCID"))
    assert(!CrossrefFieldTally.isKnown("FIELD_MISSING_NAME"))
    val tallies = new CrossrefFieldTallies
    intercept[IllegalStateException](tallies.add("XPAC_WORK"))
    intercept[IllegalStateException](tallies.add("FIELD_MISSING_TITLE"))
  }

  test("the OpenAlex counter catalog is the 4C 56 names, then exactly the 4 v2 venue counters") {
    val expected = Vector(
      "ScholarChainIngest/INPUT",
      "ScholarChainIngest/ACCEPTED",
      "ScholarChainIngest/REJECTED",
      "ScholarChainIngest/DUPLICATE",
      "ScholarChainIngest/CONFLICT",
      "ScholarChainIngest/MISSING_KEY",
      "ScholarChainIngest/SCHEMA_FAILURE",
      "ScholarChainOpenAlex/REJECT_RECORD_TOO_LARGE",
      "ScholarChainOpenAlex/REJECT_BLANK_LINE",
      "ScholarChainOpenAlex/REJECT_INVALID_ENCODING",
      "ScholarChainOpenAlex/REJECT_JSON_TOO_DEEP",
      "ScholarChainOpenAlex/REJECT_MALFORMED_JSON",
      "ScholarChainOpenAlex/REJECT_NOT_A_JSON_OBJECT",
      "ScholarChainOpenAlex/REJECT_TOO_MANY_AUTHORS",
      "ScholarChainOpenAlex/REJECT_TOO_MANY_ARRAY_MEMBERS",
      "ScholarChainOpenAlex/REJECT_TOO_MANY_ASSERTIONS",
      "ScholarChainOpenAlex/REJECT_TOO_MANY_ASSOCIATIONS",
      "ScholarChainOpenAlex/REJECT_MALFORMED_FIELD",
      "ScholarChainOpenAlex/REJECT_INVALID_TEXT",
      "ScholarChainOpenAlex/REJECT_MISSING_ID",
      "ScholarChainOpenAlex/REJECT_INVALID_ANCHOR",
      "ScholarChainOpenAlex/REJECT_MISSING_TITLE",
      "ScholarChainOpenAlex/REJECT_INVALID_YEAR",
      "ScholarChainOpenAlex/REJECT_BLANK_AUTHOR",
      "ScholarChainOpenAlex/REJECT_SCHEMA_FAILURE",
      "ScholarChainOpenAlex/REJECT_BUNDLE_TOO_LARGE",
      "ScholarChainOpenAlex/NO_FINAL_NEWLINE",
      "ScholarChainOpenAlex/MENTIONS",
      "ScholarChainOpenAlex/ASSERTIONS_DOI",
      "ScholarChainOpenAlex/ASSERTIONS_OPENALEX_WORK",
      "ScholarChainOpenAlex/ASSERTIONS_MAG",
      "ScholarChainOpenAlex/ASSERTIONS_PMID",
      "ScholarChainOpenAlex/ASSERTIONS_PMCID",
      "ScholarChainOpenAlex/ASSERTIONS_OPENALEX_IDS_OTHER",
      "ScholarChainOpenAlex/ASSERTIONS_OPENALEX_AUTHOR",
      "ScholarChainOpenAlex/ASSERTIONS_ORCID",
      "ScholarChainOpenAlex/ASSERTIONS_OPENALEX_INSTITUTION",
      "ScholarChainOpenAlex/ASSERTIONS_ROR",
      "ScholarChainOpenAlex/ASSERTIONS_OPENALEX_TOPIC",
      "ScholarChainOpenAlex/ASSOCIATIONS_MENTION_INSTITUTION",
      "ScholarChainOpenAlex/ASSOCIATIONS_WORK_TOPIC",
      "ScholarChainOpenAlex/ASSOCIATIONS_WORK_PRIMARY_TOPIC",
      "ScholarChainOpenAlex/DOI_POPULATED",
      "ScholarChainOpenAlex/MULTI_DOI_WORK",
      "ScholarChainOpenAlex/DOI_ABOVE_TOKEN_LIMIT",
      "ScholarChainOpenAlex/DOI_CONTRACT_INVALID",
      "ScholarChainOpenAlex/DOI_NOT_SHAPED",
      "ScholarChainOpenAlex/PUBLISHED_WORKS",
      "ScholarChainOpenAlex/PUBLISHED_MENTIONS",
      "ScholarChainOpenAlex/PUBLISHED_ASSERTIONS",
      "ScholarChainOpenAlex/PUBLISHED_ASSOCIATIONS",
      "ScholarChainOpenAlex/PUBLISHED_INSTITUTIONS",
      "ScholarChainOpenAlex/PUBLISHED_TOPICS",
      "ScholarChainOpenAlex/CONFLICT_BUNDLES",
      "ScholarChainOpenAlex/INSTITUTION_VARIANT",
      "ScholarChainOpenAlex/TOPIC_VARIANT"
    )
    assertResult(56)(expected.size)
    // 4C-HE-1 (openalex-slice-v2): appended, never reordered.
    val venue = Vector(
      "ScholarChainOpenAlex/VENUE_POPULATED",
      "ScholarChainOpenAlex/VENUE_ABSENT",
      "ScholarChainOpenAlex/PUBLISHED_VENUES",
      "ScholarChainOpenAlex/VENUE_VARIANT"
    )
    assertResult(expected ++ venue)(names(SourceCounters.Catalog))
  }

  test("the OpenAlex tally catalog is the 4C 100 names plus exactly the 11 v2 venue names") {
    val expected = Vector(
      "ABSTRACT_NOT_PROCESSED",
      "AUTHOR_ID_NOT_NORMALIZED",
      "BLANK_MEMBER_RAW_AFFILIATION_STRINGS",
      "DOI_NOT_NORMALIZED",
      "FIELD_BLANK_AUTHOR_DISPLAY_NAME",
      "FIELD_BLANK_AUTHOR_ID",
      "FIELD_BLANK_AUTHOR_ORCID",
      "FIELD_BLANK_DISPLAY_NAME",
      "FIELD_BLANK_DOI",
      "FIELD_BLANK_IDS_DOI",
      "FIELD_BLANK_IDS_MAG",
      "FIELD_BLANK_IDS_OPENALEX",
      "FIELD_BLANK_IDS_OTHER",
      "FIELD_BLANK_IDS_PMCID",
      "FIELD_BLANK_IDS_PMID",
      "FIELD_BLANK_INSTITUTION_DISPLAY_NAME",
      "FIELD_BLANK_INSTITUTION_ID",
      "FIELD_BLANK_INSTITUTION_ROR",
      "FIELD_BLANK_OBSERVED_ORCID",
      "FIELD_BLANK_RAW_AUTHOR_NAME",
      "FIELD_BLANK_RAW_ORCID",
      "FIELD_BLANK_TOPIC_DISPLAY_NAME",
      "FIELD_BLANK_TOPIC_ID",
      "FIELD_BLANK_TYPE",
      "FIELD_MISSING_AUTHOR",
      "FIELD_MISSING_AUTHORSHIPS",
      "FIELD_MISSING_AUTHOR_DISPLAY_NAME",
      "FIELD_MISSING_AUTHOR_ID",
      "FIELD_MISSING_AUTHOR_ORCID",
      "FIELD_MISSING_DISPLAY_NAME",
      "FIELD_MISSING_DOI",
      "FIELD_MISSING_IDS",
      "FIELD_MISSING_IDS_DOI",
      "FIELD_MISSING_IDS_MAG",
      "FIELD_MISSING_IDS_OPENALEX",
      "FIELD_MISSING_IDS_PMCID",
      "FIELD_MISSING_IDS_PMID",
      "FIELD_MISSING_INSTITUTIONS",
      "FIELD_MISSING_INSTITUTION_DISPLAY_NAME",
      "FIELD_MISSING_INSTITUTION_ID",
      "FIELD_MISSING_INSTITUTION_ROR",
      "FIELD_MISSING_OBSERVED_ORCIDS",
      "FIELD_MISSING_PRIMARY_TOPIC",
      "FIELD_MISSING_PUBLICATION_YEAR",
      "FIELD_MISSING_RAW_AFFILIATION_STRINGS",
      "FIELD_MISSING_RAW_AUTHOR_NAME",
      "FIELD_MISSING_RAW_ORCID",
      "FIELD_MISSING_TOPICS",
      "FIELD_MISSING_TOPIC_DISPLAY_NAME",
      "FIELD_MISSING_TOPIC_ID",
      "FIELD_MISSING_TOPIC_SCORE",
      "FIELD_MISSING_TYPE",
      "FIELD_NULL_AUTHOR",
      "FIELD_NULL_AUTHORSHIPS",
      "FIELD_NULL_AUTHOR_DISPLAY_NAME",
      "FIELD_NULL_AUTHOR_ID",
      "FIELD_NULL_AUTHOR_ORCID",
      "FIELD_NULL_DISPLAY_NAME",
      "FIELD_NULL_DOI",
      "FIELD_NULL_IDS",
      "FIELD_NULL_IDS_DOI",
      "FIELD_NULL_IDS_MAG",
      "FIELD_NULL_IDS_OPENALEX",
      "FIELD_NULL_IDS_OTHER",
      "FIELD_NULL_IDS_PMCID",
      "FIELD_NULL_IDS_PMID",
      "FIELD_NULL_INSTITUTIONS",
      "FIELD_NULL_INSTITUTION_DISPLAY_NAME",
      "FIELD_NULL_INSTITUTION_ID",
      "FIELD_NULL_INSTITUTION_ROR",
      "FIELD_NULL_OBSERVED_ORCIDS",
      "FIELD_NULL_PRIMARY_TOPIC",
      "FIELD_NULL_PUBLICATION_YEAR",
      "FIELD_NULL_RAW_AFFILIATION_STRINGS",
      "FIELD_NULL_RAW_AUTHOR_NAME",
      "FIELD_NULL_RAW_ORCID",
      "FIELD_NULL_TOPICS",
      "FIELD_NULL_TOPIC_DISPLAY_NAME",
      "FIELD_NULL_TOPIC_ID",
      "FIELD_NULL_TOPIC_SCORE",
      "FIELD_NULL_TYPE",
      "IDS_OPENALEX_DIFFERS",
      "IDS_OPENALEX_NOT_NORMALIZED",
      "INSTITUTION_ID_NOT_NORMALIZED",
      "MULTI_ORCID_CANDIDATE",
      "NULL_MEMBER_INSTITUTIONS",
      "NULL_MEMBER_OBSERVED_ORCIDS",
      "NULL_MEMBER_RAW_AFFILIATION_STRINGS",
      "NULL_MEMBER_TOPICS",
      "ORCID_NOT_NORMALIZED",
      "RAW_NAME_FALLBACK",
      "REPEATED_ASSOCIATION_TARGET",
      "TITLE_DISPLAY_NAME_DIFFERS",
      "TOPIC_ID_NOT_NORMALIZED",
      "TOPIC_SCORE_DROPPED",
      "UNMAPPED_NESTED_FIELD",
      "UNMAPPED_TOP_LEVEL_FIELD",
      "XPAC_FLAG_UNREADABLE",
      "XPAC_WORK",
      "ZERO_AUTHOR_WORK"
    )
    assertResult(100)(expected.size)
    // 4C-HE-1 (openalex-slice-v2): the venue fields and SOURCE_ID_MISSING_OR_MALFORMED.
    val venue = Vector(
      "FIELD_MISSING_PRIMARY_LOCATION",
      "FIELD_NULL_PRIMARY_LOCATION",
      "FIELD_MISSING_PRIMARY_LOCATION_SOURCE",
      "FIELD_NULL_PRIMARY_LOCATION_SOURCE",
      "FIELD_MISSING_SOURCE_ID",
      "FIELD_NULL_SOURCE_ID",
      "FIELD_BLANK_SOURCE_ID",
      "FIELD_MISSING_SOURCE_DISPLAY_NAME",
      "FIELD_NULL_SOURCE_DISPLAY_NAME",
      "FIELD_BLANK_SOURCE_DISPLAY_NAME",
      "SOURCE_ID_MISSING_OR_MALFORMED"
    )
    assertResult((expected ++ venue).sorted)(FieldTally.Catalog)
    val tallies = new FieldTallies
    intercept[IllegalStateException](tallies.add("REJECT_EXCERPT_SUPPRESSED"))
  }

  test("DEFENSIVE: a broad synthetic Crossref run stays inside both catalogs and the budget") {
    val lines = Vector(
      authored(
        "10.5555/b1",
        author("A", "B", """"ORCID":"0000-0002-1825-0097","authenticated-orcid":true"""),
        """{"name":"Org","affiliation":[{"name":"U","id":[{"id":"r","id-type":"ROR"}]}]}"""
      ),
      line("10.5555/b2", """"container-title":["V","W"],"issued":{"date-parts":[[2001,2]]}"""),
      line("10.5555/b3", """"container-title":["V"],"subject":["x"],"zz":1"""),
      line("10.5555/B3", """"container-title":["V"]"""),
      line("10.5555/b4"),
      line("10.5555/b4"),
      """{"title":["no DOI"]}""",
      "[]",
      ""
    )
    val r = succeeded(runBytes("cr-budget", SourceTestSupport.jsonl(lines*)))
    val user = userCounters(r)
    val catalog = names(CrossrefCounters.Catalog).toSet
    assert(user.keySet.map { case (g, n) => g + "/" + n }.subsetOf(catalog), user)
    assert(user.size <= 64)
    assert(user.values.forall(_ != 0L), "a zero counter is absent: " + user)
    assert(SourceTestSupport.tallies(r).keySet.subsetOf(CrossrefFieldTally.Catalog.toSet))
    assert(SourceTestSupport.tallies(r).values.forall(_ > 0L))
    assert(
      SourceTestSupport.report(r).counters.keySet.forall(g => g != SourceCounters.OpenAlexGroup)
    )
  }
}
