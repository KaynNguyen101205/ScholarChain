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
        TopicVariant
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
    "TOPIC_DISPLAY_NAME"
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
    "TOPIC_DISPLAY_NAME"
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
    UnmappedNestedField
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
