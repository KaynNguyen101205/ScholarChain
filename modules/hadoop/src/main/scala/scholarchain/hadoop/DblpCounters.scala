package scholarchain.hadoop

/** One Hadoop counter, with the unit its value counts. */
final case class CounterName(group: String, name: String, unit: String)

/** The counter catalog of the design, section 10. Names only: nothing here touches Hadoop. A
  * counter a later job owns is listed too, so there is one catalog.
  */
object DblpCounters {
  val IngestGroup = "ScholarChainIngest"
  val DblpGroup = "ScholarChainDblp"

  private def ingest(name: String, unit: String) = CounterName(IngestGroup, name, unit)
  private def dblp(name: String, unit: String) = CounterName(DblpGroup, name, unit)

  val Input: CounterName = ingest("INPUT", "records")
  val Accepted: CounterName = ingest("ACCEPTED", "records")
  val Rejected: CounterName = ingest("REJECTED", "records")
  val Duplicate: CounterName = ingest("DUPLICATE", "records")
  val Conflict: CounterName = ingest("CONFLICT", "groups")
  val OversizeBlock: CounterName = ingest("OVERSIZE_BLOCK", "blocks")
  val OversizeAuthorTeam: CounterName = ingest("OVERSIZE_AUTHOR_TEAM", "teams")
  val EmittedPair: CounterName = ingest("EMITTED_PAIR", "pairs")
  val MissingKey: CounterName = ingest("MISSING_KEY", "records")
  val SchemaFailure: CounterName = ingest("SCHEMA_FAILURE", "records")

  val Mentions: CounterName = dblp("MENTIONS", "mentions")
  val Teams: CounterName = dblp("TEAMS", "teams")
  val TeamsZeroAuthor: CounterName = dblp("TEAMS_ZERO_AUTHOR", "teams")
  val TeamsSolo: CounterName = dblp("TEAMS_SOLO", "teams")
  val AuthorOrcidAssertions: CounterName = dblp("AUTHOR_ORCID_ASSERTIONS", "mentions")
  val UnmappedChildElement: CounterName = dblp("UNMAPPED_CHILD_ELEMENT", "elements")

  /** Character data directly in an accepted record element. The design has no slot for it, and this
    * counter keeps it from being dropped silently.
    */
  val UnmappedRecordText: CounterName = dblp("UNMAPPED_RECORD_TEXT", "text runs")

  /** Attribute occurrences on an accepted record and the elements inside it, except `key` on the
    * record and `orcid` on an `author`. `work-v1` has no slot for them, so this counter is the only
    * trace. The real sample carries none, because its sampler dropped them, which is a G1 limit.
    */
  val UnmappedAttribute: CounterName = dblp("UNMAPPED_ATTRIBUTE", "attributes")
  val SourceUrlExactDuplicate: CounterName = dblp("SOURCE_URL_EXACT_DUPLICATE", "values")

  /** Each `venueId` with more than one distinct name. No name is chosen. */
  val VenueNameVariant: CounterName = dblp("VENUE_NAME_VARIANT", "groups")

  /** Lines written to `works`, which is ACCEPTED less repeats and less conflicted values. */
  val PublishedWorks: CounterName = dblp("PUBLISHED_WORKS", "works")

  /** Lines written to `mentions`. MENTIONS counts mentions of accepted records, before this. */
  val PublishedMentions: CounterName = dblp("PUBLISHED_MENTIONS", "mentions")

  /** The five R3 outcomes. Each accepted work counts in exactly one. */
  val DoiPopulated: CounterName = dblp("DOI_POPULATED", "works")
  val MultiDoiWork: CounterName = dblp("MULTI_DOI_WORK", "works")
  val DoiAboveTokenLimit: CounterName = dblp("DOI_ABOVE_TOKEN_LIMIT", "works")
  val DoiContractInvalid: CounterName = dblp("DOI_CONTRACT_INVALID", "works")
  val DoiNotShaped: CounterName = dblp("DOI_NOT_SHAPED", "works")

  val DoiOutcomes: Vector[CounterName] =
    Vector(DoiPopulated, MultiDoiWork, DoiAboveTokenLimit, DoiContractInvalid, DoiNotShaped)

  /** Every occurrence of an `ee` or `url` value on a parsed record of an accepted type, whether the
    * record is later accepted or rejected.
    */
  val LinkValuesInspected: CounterName = dblp("LINK_VALUES_INSPECTED", "values")
  val LinkValuesDoiShaped: CounterName = dblp("LINK_VALUES_DOI_SHAPED", "values")
  val LinkValuesLexicalLeft: CounterName = dblp("LINK_VALUES_LEXICAL_LEFT", "values")

  /** Direct `editor` elements of accepted records. Of which: each one also counts
    * `UNMAPPED_CHILD_ELEMENT`, because an editor is never an author, mention or pair member.
    */
  val EditorNames: CounterName = dblp("EDITOR_NAMES", "elements")

  /** Accepted works with no author and at least one editor. */
  val EditorOnlyWorks: CounterName = dblp("EDITOR_ONLY_WORKS", "works")

  /** Direct `school`, `publisher`, `series`, `crossref` and `rel` elements of accepted records. Of
    * which: each one also counts `UNMAPPED_CHILD_ELEMENT`.
    */
  val SchoolElements: CounterName = dblp("SCHOOL_ELEMENTS", "elements")
  val PublisherElements: CounterName = dblp("PUBLISHER_ELEMENTS", "elements")
  val SeriesElements: CounterName = dblp("SERIES_ELEMENTS", "elements")
  val CrossrefElements: CounterName = dblp("CROSSREF_ELEMENTS", "elements")
  val RelElements: CounterName = dblp("REL_ELEMENTS", "elements")

  /** Direct `journal` or `booktitle` elements of an accepted record that are not its type's venue
    * source (R1). Of which: each one also counts `UNMAPPED_CHILD_ELEMENT`. Never a reject.
    */
  val VenueElementNotSource: CounterName = dblp("VENUE_ELEMENT_NOT_SOURCE", "elements")

  /** The 8 counters added with `dblp-slice-v2`. */
  val TypeRuleCounters: Vector[CounterName] = Vector(
    EditorNames,
    EditorOnlyWorks,
    SchoolElements,
    PublisherElements,
    SeriesElements,
    CrossrefElements,
    RelElements,
    VenueElementNotSource
  )

  /** Every fixed name, for a test and for `JOBS.md`. `REJECT_` and `RECORD_TYPE_` are added to it.
    */
  val Fixed: Vector[CounterName] = Vector(
    Input,
    Accepted,
    Rejected,
    Duplicate,
    Conflict,
    OversizeBlock,
    OversizeAuthorTeam,
    EmittedPair,
    MissingKey,
    SchemaFailure,
    Mentions,
    Teams,
    TeamsZeroAuthor,
    TeamsSolo,
    AuthorOrcidAssertions,
    UnmappedChildElement,
    UnmappedRecordText,
    UnmappedAttribute,
    SourceUrlExactDuplicate,
    VenueNameVariant,
    PublishedWorks,
    PublishedMentions,
    LinkValuesInspected,
    LinkValuesDoiShaped,
    LinkValuesLexicalLeft
  ) ++ DoiOutcomes ++ TypeRuleCounters

  /** `REJECT_<reason>`, in records. */
  def reject(reason: RejectReason): CounterName = dblp("REJECT_" + reason.wire, "records")

  /** `RECORD_TYPE_<tag>`, in records, for a tag R1 lists. An unknown tag has no counter of its own:
    * its name comes from the input, so the number of such counters would have no bound. It counts
    * under `REJECT_UNKNOWN_TOP_LEVEL_ELEMENT`, and the reject keeps the tag.
    */
  def recordType(tag: String): CounterName = dblp("RECORD_TYPE_" + tag, "records")

  /** Every counter J01 can touch, a closed catalog whose names come from code constants: 7 ingest,
    * 17 `REJECT_`, 10 `RECORD_TYPE_`, 9 assembly and publication, 5 R3, 3 link and the 8 type-rule
    * counters, 59 in all, within the budget of 64 user counters per job.
    */
  val ExtractCatalog: Vector[CounterName] =
    Vector(Input, Accepted, Rejected, Duplicate, Conflict, MissingKey, SchemaFailure) ++
      RejectReason.values.toVector.map(reject) ++
      DblpRecordTypes.ListedInOrder.map(recordType) ++
      Vector(
        Mentions,
        AuthorOrcidAssertions,
        UnmappedChildElement,
        UnmappedRecordText,
        UnmappedAttribute,
        SourceUrlExactDuplicate,
        VenueNameVariant,
        PublishedWorks,
        PublishedMentions
      ) ++ DoiOutcomes ++
      Vector(LinkValuesInspected, LinkValuesDoiShaped, LinkValuesLexicalLeft) ++
      TypeRuleCounters
}

/** Counter increments, as an immutable value. A record's outcome carries one, a mapper applies it
  * to Hadoop counters in a later order, and a test adds them up.
  */
final case class CounterTally(values: Map[CounterName, Long]) {
  def apply(name: CounterName): Long = values.getOrElse(name, 0L)

  def add(name: CounterName, amount: Long): CounterTally =
    if (amount == 0L) this else CounterTally(values.updated(name, apply(name) + amount))

  def add(name: CounterName): CounterTally = add(name, 1L)

  def merge(other: CounterTally): CounterTally =
    other.values.foldLeft(this) { case (tally, (name, amount)) => tally.add(name, amount) }
}

object CounterTally {
  val empty: CounterTally = CounterTally(Map.empty)
}
