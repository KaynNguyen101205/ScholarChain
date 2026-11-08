package scholarchain.hadoop

import java.util.Locale

import scholarchain.domain.{IdentifierNamespace, SourceAssociationKind}

/** J02's Hadoop counters (frozen design 08 §4). The catalog is closed, every name comes from a code
  * constant, and the total is at most 64 user counters. Every other tally goes to the
  * `field-tallies` output instead, through [[FieldTally]].
  */
object SourceCounters {
  val OpenAlexGroup = "ScholarChainOpenAlex"

  private def openAlex(name: String, unit: String) = CounterName(OpenAlexGroup, name, unit)

  // ScholarChainIngest: the shared names and units of DblpCounters, counted per job.
  val Input: CounterName = DblpCounters.Input
  val Accepted: CounterName = DblpCounters.Accepted
  val Rejected: CounterName = DblpCounters.Rejected
  val Duplicate: CounterName = DblpCounters.Duplicate
  val Conflict: CounterName = DblpCounters.Conflict
  val MissingKey: CounterName = DblpCounters.MissingKey
  val SchemaFailure: CounterName = DblpCounters.SchemaFailure

  val Ingest: Vector[CounterName] =
    Vector(Input, Accepted, Rejected, Duplicate, Conflict, MissingKey, SchemaFailure)

  /** `REJECT_<reason>`, in lines. */
  def reject(reason: SourceRejectReason): CounterName =
    openAlex("REJECT_" + reason.wire, "lines")

  /** Lines that end at EOF without an LF, accepted or rejected. */
  val NoFinalNewline: CounterName = openAlex("NO_FINAL_NEWLINE", "lines")

  /** Mentions of accepted lines. */
  val Mentions: CounterName = openAlex("MENTIONS", "mentions")

  /** `ASSERTIONS_<namespace>`, assertions of accepted lines, one counter per namespace. */
  def assertions(namespace: IdentifierNamespace): CounterName =
    openAlex(
      "ASSERTIONS_" + namespace.wire.toUpperCase(Locale.ROOT).replace('-', '_'),
      "assertions"
    )

  /** `ASSOCIATIONS_<kind>`, associations of accepted lines. */
  def associations(kind: SourceAssociationKind): CounterName =
    openAlex("ASSOCIATIONS_" + kind.wire, "associations")

  /** The five outcomes of the J01 R3 DOI rule. Each accepted line counts in exactly one. */
  val DoiPopulated: CounterName = openAlex("DOI_POPULATED", "works")
  val MultiDoiWork: CounterName = openAlex("MULTI_DOI_WORK", "works")
  val DoiAboveTokenLimit: CounterName = openAlex("DOI_ABOVE_TOKEN_LIMIT", "works")
  val DoiContractInvalid: CounterName = openAlex("DOI_CONTRACT_INVALID", "works")
  val DoiNotShaped: CounterName = openAlex("DOI_NOT_SHAPED", "works")

  val DoiOutcomes: Vector[CounterName] =
    Vector(DoiPopulated, MultiDoiWork, DoiAboveTokenLimit, DoiContractInvalid, DoiNotShaped)

  def doiOutcome(outcome: DoiOutcome): CounterName =
    outcome match {
      case DoiOutcome.Populated(_)    => DoiPopulated
      case DoiOutcome.Multiple        => MultiDoiWork
      case DoiOutcome.AboveLimit      => DoiAboveTokenLimit
      case DoiOutcome.ContractInvalid => DoiContractInvalid
      case DoiOutcome.NotShaped       => DoiNotShaped
    }

  // Reducer counters.
  val PublishedWorks: CounterName = openAlex("PUBLISHED_WORKS", "works")
  val PublishedMentions: CounterName = openAlex("PUBLISHED_MENTIONS", "mentions")
  val PublishedAssertions: CounterName = openAlex("PUBLISHED_ASSERTIONS", "assertions")
  val PublishedAssociations: CounterName = openAlex("PUBLISHED_ASSOCIATIONS", "associations")
  val PublishedInstitutions: CounterName = openAlex("PUBLISHED_INSTITUTIONS", "institutions")
  val PublishedTopics: CounterName = openAlex("PUBLISHED_TOPICS", "topics")

  /** Distinct bundles written to `conflicts`. */
  val ConflictBundles: CounterName = openAlex("CONFLICT_BUNDLES", "bundles")

  /** Each institution or topic ID with more than one distinct record. No record is chosen. */
  val InstitutionVariant: CounterName = openAlex("INSTITUTION_VARIANT", "groups")
  val TopicVariant: CounterName = openAlex("TOPIC_VARIANT", "groups")

  /** `openalex-slice-v2` only: accepted lines with and without a venue; their sum is ACCEPTED. */
  val VenuePopulated: CounterName = openAlex("VENUE_POPULATED", "works")
  val VenueAbsent: CounterName = openAlex("VENUE_ABSENT", "works")

  /** `openalex-slice-v2` only: distinct venue records written to `venues`, and each venue ID with
    * more than one distinct record. No record is chosen.
    */
  val PublishedVenues: CounterName = openAlex("PUBLISHED_VENUES", "venues")
  val VenueVariant: CounterName = openAlex("VENUE_VARIANT", "groups")

  /** Every counter J02 may increment. */
  val Catalog: Vector[CounterName] =
    Ingest ++
      SourceRejectReason.values.map(reject) ++
      Vector(NoFinalNewline, Mentions) ++
      IdentifierNamespace.values.map(assertions) ++
      SourceAssociationKind.values.map(associations) ++
      DoiOutcomes ++
      Vector(
        PublishedWorks,
        PublishedMentions,
        PublishedAssertions,
        PublishedAssociations,
        PublishedInstitutions,
        PublishedTopics,
        ConflictBundles,
        InstitutionVariant,
        TopicVariant,
        VenuePopulated,
        VenueAbsent,
        PublishedVenues,
        VenueVariant
      )

  /** The frozen budget for user counters. */
  val MaxUserCounters: Int = 64

  require(Catalog.size <= MaxUserCounters, "the J02 counter catalog passes its budget")
  require(Catalog.forall(_.name.length <= 64), "a J02 counter name is longer than 64")
  require(Catalog.distinct.size == Catalog.size, "a J02 counter is listed twice")
}

/** The fixed vocabulary of J02's field tallies (frozen design 08 §4 and addendum 11 M4). A tally
  * says how often a field state was seen on visited fields, including fields visited on lines that
  * were later rejected. Tallies are written to the `field-tallies` output, never to counters.
  *
  * Names are `FIELD_MISSING_<F>`, `FIELD_NULL_<F>` and `FIELD_BLANK_<F>` for the field names below,
  * plus the named tallies. At most 128 names, each at most 64 characters.
  */
object FieldTally {

  /** Fields with a missing and a null state. */
  private val MissingNull: Vector[String] = Vector(
    "IDS",
    "DISPLAY_NAME",
    "TYPE",
    "PUBLICATION_YEAR",
    "DOI",
    "AUTHORSHIPS",
    "AUTHOR",
    "RAW_AUTHOR_NAME",
    "AUTHOR_DISPLAY_NAME",
    "RAW_AFFILIATION_STRINGS",
    "INSTITUTIONS",
    "PRIMARY_TOPIC",
    "TOPICS",
    "TOPIC_SCORE",
    // ID class, which also has a blank state below.
    "IDS_OPENALEX",
    "IDS_DOI",
    "IDS_MAG",
    "IDS_PMID",
    "IDS_PMCID",
    "AUTHOR_ID",
    "AUTHOR_ORCID",
    "OBSERVED_ORCIDS",
    "RAW_ORCID",
    "INSTITUTION_ID",
    "INSTITUTION_ROR",
    "INSTITUTION_DISPLAY_NAME",
    "TOPIC_ID",
    "TOPIC_DISPLAY_NAME",
    // openalex-slice-v2 only (the venue).
    "PRIMARY_LOCATION",
    "PRIMARY_LOCATION_SOURCE",
    "SOURCE_ID",
    "SOURCE_DISPLAY_NAME"
  )

  /** Fields with a blank state: every ID-class field, and the text fields whose blank is a tally.
    */
  private val Blank: Vector[String] = Vector(
    "DISPLAY_NAME",
    "TYPE",
    "DOI",
    "RAW_AUTHOR_NAME",
    "AUTHOR_DISPLAY_NAME",
    "IDS_OPENALEX",
    "IDS_DOI",
    "IDS_MAG",
    "IDS_PMID",
    "IDS_PMCID",
    "IDS_OTHER",
    "AUTHOR_ID",
    "AUTHOR_ORCID",
    "OBSERVED_ORCID",
    "RAW_ORCID",
    "INSTITUTION_ID",
    "INSTITUTION_ROR",
    "INSTITUTION_DISPLAY_NAME",
    "TOPIC_ID",
    "TOPIC_DISPLAY_NAME",
    // openalex-slice-v2 only (the venue).
    "SOURCE_ID",
    "SOURCE_DISPLAY_NAME"
  )

  /** Fields with a null state only: members of an `ids` object outside the named keys. */
  private val NullOnly: Vector[String] = Vector("IDS_OTHER")

  val IdsOpenAlexDiffers = "IDS_OPENALEX_DIFFERS"
  val IdsOpenAlexNotNormalized = "IDS_OPENALEX_NOT_NORMALIZED"
  val DoiNotNormalized = "DOI_NOT_NORMALIZED"
  val TitleDisplayNameDiffers = "TITLE_DISPLAY_NAME_DIFFERS"
  val ZeroAuthorWork = "ZERO_AUTHOR_WORK"
  val AuthorIdNotNormalized = "AUTHOR_ID_NOT_NORMALIZED"
  val OrcidNotNormalized = "ORCID_NOT_NORMALIZED"
  val NullMemberObservedOrcids = "NULL_MEMBER_OBSERVED_ORCIDS"
  val MultiOrcidCandidate = "MULTI_ORCID_CANDIDATE"
  val RawNameFallback = "RAW_NAME_FALLBACK"
  val NullMemberRawAffiliationStrings = "NULL_MEMBER_RAW_AFFILIATION_STRINGS"
  val BlankMemberRawAffiliationStrings = "BLANK_MEMBER_RAW_AFFILIATION_STRINGS"
  val NullMemberInstitutions = "NULL_MEMBER_INSTITUTIONS"
  val InstitutionIdNotNormalized = "INSTITUTION_ID_NOT_NORMALIZED"
  val NullMemberTopics = "NULL_MEMBER_TOPICS"
  val TopicIdNotNormalized = "TOPIC_ID_NOT_NORMALIZED"
  val TopicScoreDropped = "TOPIC_SCORE_DROPPED"
  val RepeatedAssociationTarget = "REPEATED_ASSOCIATION_TARGET"
  val AbstractNotProcessed = "ABSTRACT_NOT_PROCESSED"
  val XpacWork = "XPAC_WORK"
  val XpacFlagUnreadable = "XPAC_FLAG_UNREADABLE"
  val UnmappedTopLevelField = "UNMAPPED_TOP_LEVEL_FIELD"
  val UnmappedNestedField = "UNMAPPED_NESTED_FIELD"

  /** openalex-slice-v2 only: a venue was emitted with no `openalex` external ID, because
    * `primary_location.source.id` was absent, null, blank or not `S<digits>`.
    */
  val SourceIdMissingOrMalformed = "SOURCE_ID_MISSING_OR_MALFORMED"

  private val Named: Vector[String] = Vector(
    IdsOpenAlexDiffers,
    IdsOpenAlexNotNormalized,
    DoiNotNormalized,
    TitleDisplayNameDiffers,
    ZeroAuthorWork,
    AuthorIdNotNormalized,
    OrcidNotNormalized,
    NullMemberObservedOrcids,
    MultiOrcidCandidate,
    RawNameFallback,
    NullMemberRawAffiliationStrings,
    BlankMemberRawAffiliationStrings,
    NullMemberInstitutions,
    InstitutionIdNotNormalized,
    NullMemberTopics,
    TopicIdNotNormalized,
    TopicScoreDropped,
    RepeatedAssociationTarget,
    AbstractNotProcessed,
    XpacWork,
    XpacFlagUnreadable,
    UnmappedTopLevelField,
    UnmappedNestedField,
    SourceIdMissingOrMalformed
  )

  def missing(field: String): String = "FIELD_MISSING_" + field
  def nul(field: String): String = "FIELD_NULL_" + field
  def blank(field: String): String = "FIELD_BLANK_" + field

  /** Every tally name, sorted. */
  val Catalog: Vector[String] =
    (MissingNull.flatMap(f => Vector(missing(f), nul(f))) ++ Blank.map(blank) ++
      NullOnly.map(nul) ++ Named).distinct.sorted

  private val known: Set[String] = Catalog.toSet

  def isKnown(name: String): Boolean = known(name)

  val MaxNames: Int = 128

  require(Catalog.size <= MaxNames, "the field-tally catalog passes 128 names")
  require(Catalog.forall(_.length <= 64), "a field-tally name is longer than 64")
}

/** The tally sums of one map task, in memory. Only names of [[FieldTally.Catalog]] are accepted:
  * any other name is a defect in this code.
  */
final class FieldTallies {
  private val counts = new java.util.TreeMap[String, java.lang.Long]()

  def add(name: String, amount: Long = 1L): Unit = {
    if (!FieldTally.isKnown(name))
      throw new IllegalStateException("a field tally outside the catalog: " + name)
    if (amount != 0L) {
      val before = counts.get(name)
      counts.put(name, (if (before == null) 0L else before.longValue) + amount)
    }
  }

  def apply(name: String): Long = {
    val value = counts.get(name)
    if (value == null) 0L else value.longValue
  }

  /** The nonzero sums, sorted by name. */
  def nonZero: Vector[(String, Long)] = {
    val out = Vector.newBuilder[(String, Long)]
    counts.forEach((name, count) => if (count.longValue != 0L) out += (name -> count.longValue))
    out.result()
  }
}

/** J02's Hadoop counters for CROSSREF runs (`crossref-slice-v1`; frozen design phase-4g/16 §5, as
  * amended by 17 and 18, and the rulings in phase-4g/23). The OpenAlex catalog above is unchanged.
  * The catalog is closed: 7 shared `ScholarChainIngest` counters and 35 `ScholarChainCrossref`
  * counters, 42 in all, at most 64. A counter is incremented only by a non-zero amount, so a
  * counter whose total is 0 is absent from the job report.
  */
object CrossrefCounters {
  val Group = "ScholarChainCrossref"

  private def crossref(name: String, unit: String) = CounterName(Group, name, unit)

  // ScholarChainIngest: the same names and units as SourceCounters and DblpCounters.
  val Input: CounterName = SourceCounters.Input
  val Accepted: CounterName = SourceCounters.Accepted
  val Rejected: CounterName = SourceCounters.Rejected
  val Duplicate: CounterName = SourceCounters.Duplicate
  val Conflict: CounterName = SourceCounters.Conflict
  val MissingKey: CounterName = SourceCounters.MissingKey
  val SchemaFailure: CounterName = SourceCounters.SchemaFailure

  val Ingest: Vector[CounterName] = SourceCounters.Ingest

  /** `REJECT_<reason>` for each of the 19 `source-reject-v1` reasons, in lines. */
  def reject(reason: SourceRejectReason): CounterName =
    crossref("REJECT_" + reason.wire, "lines")

  /** Lines that end at EOF without an LF, accepted or rejected. */
  val NoFinalNewline: CounterName = crossref("NO_FINAL_NEWLINE", "lines")

  /** Mentions of accepted lines. */
  val Mentions: CounterName = crossref("MENTIONS", "mentions")

  /** Assertions of accepted lines, per namespace. A Crossref bundle holds only these three. */
  val AssertionsDoi: CounterName = crossref("ASSERTIONS_DOI", "assertions")
  val AssertionsOrcid: CounterName = crossref("ASSERTIONS_ORCID", "assertions")
  val AssertionsRor: CounterName = crossref("ASSERTIONS_ROR", "assertions")

  /** The namespaces a Crossref bundle may hold, with their counters. */
  val Namespaces: Vector[(IdentifierNamespace, CounterName)] = Vector(
    IdentifierNamespace.Doi -> AssertionsDoi,
    IdentifierNamespace.Orcid -> AssertionsOrcid,
    IdentifierNamespace.Ror -> AssertionsRor
  )

  /** The counter of one namespace, or None for a namespace no Crossref bundle may hold. */
  def assertions(namespace: IdentifierNamespace): Option[CounterName] =
    Namespaces.collectFirst { case (`namespace`, name) => name }

  /** Accepted lines with and without a year; their sum is ACCEPTED. */
  val YearPopulated: CounterName = crossref("YEAR_POPULATED", "works")
  val YearAbsent: CounterName = crossref("YEAR_ABSENT", "works")

  /** Accepted lines with and without a venue; their sum is ACCEPTED. */
  val VenuePopulated: CounterName = crossref("VENUE_POPULATED", "works")
  val VenueAbsent: CounterName = crossref("VENUE_ABSENT", "works")

  /** Accepted lines with no mention. */
  val AuthorlessWorks: CounterName = crossref("AUTHORLESS_WORKS", "works")

  // Reducer counters.
  val PublishedWorks: CounterName = crossref("PUBLISHED_WORKS", "works")
  val PublishedMentions: CounterName = crossref("PUBLISHED_MENTIONS", "mentions")
  val PublishedAssertions: CounterName = crossref("PUBLISHED_ASSERTIONS", "assertions")
  val PublishedVenues: CounterName = crossref("PUBLISHED_VENUES", "venues")

  /** Distinct bundles written to `conflicts`. */
  val ConflictBundles: CounterName = crossref("CONFLICT_BUNDLES", "bundles")

  /** Each venue ID with more than one distinct record. No record is chosen. */
  val VenueVariant: CounterName = crossref("VENUE_VARIANT", "groups")

  /** Every counter a CROSSREF J02 run may increment, in the order of 16 §5. */
  val Catalog: Vector[CounterName] =
    Ingest ++
      SourceRejectReason.values.map(reject) ++
      Vector(NoFinalNewline, Mentions) ++
      Namespaces.map(_._2) ++
      Vector(
        YearPopulated,
        YearAbsent,
        VenuePopulated,
        VenueAbsent,
        AuthorlessWorks,
        PublishedWorks,
        PublishedMentions,
        PublishedAssertions,
        PublishedVenues,
        ConflictBundles,
        VenueVariant
      )

  val MaxUserCounters: Int = SourceCounters.MaxUserCounters

  require(Catalog.size == 42, "the Crossref counter catalog has 42 names")
  require(Catalog.size <= MaxUserCounters, "the Crossref counter catalog passes its budget")
  require(Catalog.forall(_.name.length <= 64), "a Crossref counter name is longer than 64")
  require(Catalog.distinct.size == Catalog.size, "a Crossref counter is listed twice")
}

/** The fixed vocabulary of the field tallies of a CROSSREF J02 run (16 §5, 17 §8, 23 OQ-C2-2). 106
  * names, at most 128, each at most 64 characters. A tally counts a field state on every visited
  * line, rejected lines included up to the field where they were rejected. The OpenAlex vocabulary,
  * [[FieldTally]], is unchanged.
  */
object CrossrefFieldTally {

  /** Fields with a missing and a null state (23 fields, 46 names). */
  val MissingNull: Vector[String] = Vector(
    "CONTAINER_TITLE",
    "AUTHOR",
    "ISSUED",
    "TYPE",
    "PUBLISHED_PRINT",
    "PUBLISHED_ONLINE",
    "CREATED",
    "DEPOSITED",
    "INDEXED",
    "MEMBER",
    "PREFIX",
    "PUBLISHER",
    "ISSN",
    "ISBN",
    "IS_REFERENCED_BY_COUNT",
    "GIVEN",
    "FAMILY",
    "SEQUENCE",
    "AFFILIATION",
    "ROLE",
    "ORCID",
    "AUTHENTICATED_ORCID",
    "AFFILIATION_NAME"
  )

  /** Fields with a null state only: an author's `name` (1 name). */
  val NullOnly: Vector[String] = Vector("NAME")

  /** Fields with a blank state (9 names). */
  val Blank: Vector[String] = Vector(
    "CONTAINER_TITLE",
    "TYPE",
    "GIVEN",
    "FAMILY",
    "NAME",
    "SEQUENCE",
    "ORCID",
    "AFFILIATION_NAME",
    "AFFILIATION_ID"
  )

  val NullMemberTitle = "NULL_MEMBER_TITLE"
  val BlankMemberTitle = "BLANK_MEMBER_TITLE"
  val NullMemberContainerTitle = "NULL_MEMBER_CONTAINER_TITLE"
  val BlankMemberContainerTitle = "BLANK_MEMBER_CONTAINER_TITLE"
  val NullMemberIssn = "NULL_MEMBER_ISSN"
  val BlankMemberIssn = "BLANK_MEMBER_ISSN"
  val NullMemberIsbn = "NULL_MEMBER_ISBN"
  val BlankMemberIsbn = "BLANK_MEMBER_ISBN"
  val NullMemberAffiliation = "NULL_MEMBER_AFFILIATION"

  /** The member tallies (9 names). */
  val Members: Vector[String] = Vector(
    NullMemberTitle,
    BlankMemberTitle,
    NullMemberContainerTitle,
    BlankMemberContainerTitle,
    NullMemberIssn,
    BlankMemberIssn,
    NullMemberIsbn,
    BlankMemberIsbn,
    NullMemberAffiliation
  )

  val DoiRawDiffersFromNormalized = "DOI_RAW_DIFFERS_FROM_NORMALIZED"
  val TitleExtraMember = "TITLE_EXTRA_MEMBER"
  val ContainerTitleExtraMember = "CONTAINER_TITLE_EXTRA_MEMBER"
  val IssuedYearNull = "ISSUED_YEAR_NULL"
  val IssuedDatePrecisionDropped = "ISSUED_DATE_PRECISION_DROPPED"
  val IssuedExtraDateParts = "ISSUED_EXTRA_DATE_PARTS"
  val YearConflictPublishedPrint = "YEAR_CONFLICT_PUBLISHED_PRINT"
  val YearConflictPublishedOnline = "YEAR_CONFLICT_PUBLISHED_ONLINE"
  val YearOnlyInPublishedDates = "YEAR_ONLY_IN_PUBLISHED_DATES"
  val NotStoredField = "NOT_STORED_FIELD"
  val NotStoredFieldUnreadable = "NOT_STORED_FIELD_UNREADABLE"
  val IsbnNotStored = "ISBN_NOT_STORED"
  val IssnNotStored = "ISSN_NOT_STORED"
  val ZeroAuthorWork = "ZERO_AUTHOR_WORK"
  val FamilyOnlyName = "FAMILY_ONLY_NAME"
  val GivenOnlyName = "GIVEN_ONLY_NAME"
  val OrganizationNameAuthor = "ORGANIZATION_NAME_AUTHOR"
  val NameWithGivenOrFamily = "NAME_WITH_GIVEN_OR_FAMILY"
  val NamePartsNotStored = "NAME_PARTS_NOT_STORED"
  val SequenceNotStored = "SEQUENCE_NOT_STORED"
  val SequenceUnknownValue = "SEQUENCE_UNKNOWN_VALUE"
  val NoFirstSequenceAuthor = "NO_FIRST_SEQUENCE_AUTHOR"
  val MultipleFirstSequence = "MULTIPLE_FIRST_SEQUENCE"
  val FirstSequenceNotAtPosition0 = "FIRST_SEQUENCE_NOT_AT_POSITION_0"
  val OrcidNotNormalized = "ORCID_NOT_NORMALIZED"
  val AuthenticatedOrcidTrue = "AUTHENTICATED_ORCID_TRUE"
  val AuthenticatedOrcidFalse = "AUTHENTICATED_ORCID_FALSE"
  val AuthenticatedOrcidUnreadable = "AUTHENTICATED_ORCID_UNREADABLE"
  val AuthenticatedOrcidWithoutOrcid = "AUTHENTICATED_ORCID_WITHOUT_ORCID"
  val RoleNotStored = "ROLE_NOT_STORED"
  val RoleNotAuthor = "ROLE_NOT_AUTHOR"
  val AffiliationIdOtherType = "AFFILIATION_ID_OTHER_TYPE"
  val UnmappedTopLevelField = "UNMAPPED_TOP_LEVEL_FIELD"
  val UnmappedNestedField = "UNMAPPED_NESTED_FIELD"
  val SubjectNotProcessed = "SUBJECT_NOT_PROCESSED"
  val ReferenceNotProcessed = "REFERENCE_NOT_PROCESSED"
  val FunderNotProcessed = "FUNDER_NOT_PROCESSED"
  val LicenseNotProcessed = "LICENSE_NOT_PROCESSED"
  val AbstractNotProcessed = "ABSTRACT_NOT_PROCESSED"
  val LinkNotProcessed = "LINK_NOT_PROCESSED"
  val RejectExcerptSuppressed = "REJECT_EXCERPT_SUPPRESSED"

  /** The named tallies (41 names), in the order of 16 §5. */
  val Named: Vector[String] = Vector(
    DoiRawDiffersFromNormalized,
    TitleExtraMember,
    ContainerTitleExtraMember,
    IssuedYearNull,
    IssuedDatePrecisionDropped,
    IssuedExtraDateParts,
    YearConflictPublishedPrint,
    YearConflictPublishedOnline,
    YearOnlyInPublishedDates,
    NotStoredField,
    NotStoredFieldUnreadable,
    IsbnNotStored,
    IssnNotStored,
    ZeroAuthorWork,
    FamilyOnlyName,
    GivenOnlyName,
    OrganizationNameAuthor,
    NameWithGivenOrFamily,
    NamePartsNotStored,
    SequenceNotStored,
    SequenceUnknownValue,
    NoFirstSequenceAuthor,
    MultipleFirstSequence,
    FirstSequenceNotAtPosition0,
    OrcidNotNormalized,
    AuthenticatedOrcidTrue,
    AuthenticatedOrcidFalse,
    AuthenticatedOrcidUnreadable,
    AuthenticatedOrcidWithoutOrcid,
    RoleNotStored,
    RoleNotAuthor,
    AffiliationIdOtherType,
    UnmappedTopLevelField,
    UnmappedNestedField,
    SubjectNotProcessed,
    ReferenceNotProcessed,
    FunderNotProcessed,
    LicenseNotProcessed,
    AbstractNotProcessed,
    LinkNotProcessed,
    RejectExcerptSuppressed
  )

  def missing(field: String): String = FieldTally.missing(field)
  def nul(field: String): String = FieldTally.nul(field)
  def blank(field: String): String = FieldTally.blank(field)

  /** Every tally name, sorted. */
  val Catalog: Vector[String] =
    (MissingNull.flatMap(f => Vector(missing(f), nul(f))) ++ NullOnly.map(nul) ++
      Blank.map(blank) ++ Members ++ Named).sorted

  private val known: Set[String] = Catalog.toSet

  def isKnown(name: String): Boolean = known(name)

  val MaxNames: Int = FieldTally.MaxNames

  require(Catalog.size == 106, "the Crossref field-tally catalog has 106 names")
  require(Catalog.distinct.size == Catalog.size, "a Crossref field tally is listed twice")
  require(Catalog.size <= MaxNames, "the Crossref field-tally catalog passes 128 names")
  require(Catalog.forall(_.length <= 64), "a Crossref field-tally name is longer than 64")
}

/** The Crossref tally sums of one map task, in memory. Only names of [[CrossrefFieldTally.Catalog]]
  * are accepted: any other name is a defect in this code.
  */
final class CrossrefFieldTallies {
  private val counts = new java.util.TreeMap[String, java.lang.Long]()

  def add(name: String, amount: Long = 1L): Unit = {
    if (!CrossrefFieldTally.isKnown(name))
      throw new IllegalStateException("a Crossref field tally outside the catalog: " + name)
    if (amount != 0L) {
      val before = counts.get(name)
      counts.put(name, (if (before == null) 0L else before.longValue) + amount)
    }
  }

  def apply(name: String): Long = {
    val value = counts.get(name)
    if (value == null) 0L else value.longValue
  }

  /** The nonzero sums, sorted by name. */
  def nonZero: Vector[(String, Long)] = {
    val out = Vector.newBuilder[(String, Long)]
    counts.forEach((name, count) => if (count.longValue != 0L) out += (name -> count.longValue))
    out.result()
  }
}
