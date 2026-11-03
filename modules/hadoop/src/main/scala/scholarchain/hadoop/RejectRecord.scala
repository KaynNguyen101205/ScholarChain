package scholarchain.hadoop

import scholarchain.domain.{
  Enc,
  Errors,
  Limits,
  ObjReader,
  RunId,
  SourceType,
  Text,
  Validated,
  ValidationError,
  WireCodec,
  WireEnum,
  WireEnumCompanion,
  WireValue
}

/** Why one record was rejected. A reject ends one record, and the run continues. */
sealed abstract class RejectReason(val wire: String) extends WireEnum

object RejectReason extends WireEnumCompanion[RejectReason]("RejectReason") {

  /** Above `maxRecordBytes`, with the close tag proven. */
  case object RecordTooLarge extends RejectReason("RECORD_TOO_LARGE")

  /** A DOCTYPE inside a record. Such a record never reaches the parser. */
  case object ForbiddenDoctype extends RejectReason("FORBIDDEN_DOCTYPE")

  /** A frame mismatch from the scanner, or any parser failure. */
  case object MalformedXml extends RejectReason("MALFORMED_XML")

  /** A direct child of the root whose name R1 does not list. The tag is kept in the reject. */
  case object UnknownTopLevelElement extends RejectReason("UNKNOWN_TOP_LEVEL_ELEMENT")

  /** A DBLP record type R1 lists and does not accept. */
  case object UnsupportedRecordType extends RejectReason("UNSUPPORTED_RECORD_TYPE")

  /** `&name;` for a name not in the allowlist. */
  case object UnresolvedEntity extends RejectReason("UNRESOLVED_ENTITY")

  /** More allowlisted references than `maxEntityRefsPerRecord`. */
  case object TooManyEntityRefs extends RejectReason("TOO_MANY_ENTITY_REFS")

  /** No `key` attribute. */
  case object MissingKey extends RejectReason("MISSING_KEY")

  /** A `key` attribute that is not a contract token. */
  case object InvalidKey extends RejectReason("INVALID_KEY")

  /** No `title`, or a title with nothing left after normalization. */
  case object MissingTitle extends RejectReason("MISSING_TITLE")

  /** Several `title` children with different text. Nothing selects one of them. */
  case object MultipleTitles extends RejectReason("MULTIPLE_TITLES")

  /** A `year` that is not four ASCII digits within contract bounds, or several different ones. */
  case object InvalidYear extends RejectReason("INVALID_YEAR")

  /** An `ee` or `url` value that is not a contract token. */
  case object SourceUrlNotToken extends RejectReason("SOURCE_URL_NOT_TOKEN")

  /** An `author` with a blank name. */
  case object BlankAuthor extends RejectReason("BLANK_AUTHOR")

  /** An `orcid` attribute that is not a contract token. */
  case object SourceAuthorIdNotToken extends RejectReason("SOURCE_AUTHOR_ID_NOT_TOKEN")

  /** Several `booktitle` children with different text. */
  case object MultipleVenues extends RejectReason("MULTIPLE_VENUES")

  /** A contract validation failure that no reason above names. */
  case object SchemaFailure extends RejectReason("SCHEMA_FAILURE")

  val values: Vector[RejectReason] = Vector(
    RecordTooLarge,
    ForbiddenDoctype,
    MalformedXml,
    UnknownTopLevelElement,
    UnsupportedRecordType,
    UnresolvedEntity,
    TooManyEntityRefs,
    MissingKey,
    InvalidKey,
    MissingTitle,
    MultipleTitles,
    InvalidYear,
    SourceUrlNotToken,
    BlankAuthor,
    SourceAuthorIdNotToken,
    MultipleVenues,
    SchemaFailure
  )
}

/** `reject-v1`: the counted form of a record that was not accepted. One reject is one JSON line
  * from [[RejectRecord.write]]. It is local to `modules/hadoop`, not a core contract.
  *
  * A reject holds no file path, clock or host value, so a line is a pure function of the record and
  * the run's identifiers. The source record is `(source, snapshot, offsetBasis, offset)`.
  *
  * @param job
  *   the job that wrote it
  * @param offset
  *   the offset of the record's first byte, in `offsetBasis`
  * @param byteLength
  *   the record's full length, including bytes that were never retained
  * @param sha256
  *   `sha256:<64 hex>` of the record's full bytes
  * @param excerpt
  *   the record's leading bytes, decoded in the document's encoding with replacement, bounded by
  *   `maxRejectExcerptBytes`
  * @param tag
  *   the record's element name, when it was short enough to keep
  * @param key
  *   the `key` attribute, when it could be read and is at most `Limits.MaxTokenLength` long
  */
sealed abstract case class RejectRecord(
    reason: RejectReason,
    job: String,
    source: SourceType,
    snapshot: String,
    runId: RunId,
    offsetBasis: OffsetBasis,
    offset: Long,
    byteLength: Long,
    sha256: String,
    excerpt: String,
    tag: Option[String],
    key: Option[String]
) {
  def schemaVersion: String = RejectRecord.schemaVersion
}

object RejectRecord extends WireCodec[RejectRecord] {
  val typeName = "RejectRecord"
  val schemaVersion = "reject-v1"

  /** The longest excerpt this format accepts, in UTF-16 code units. */
  val MaxExcerptChars: Int = 4096

  def create(
      reason: RejectReason,
      job: String,
      source: SourceType,
      snapshot: String,
      runId: RunId,
      offsetBasis: OffsetBasis,
      offset: Long,
      byteLength: Long,
      sha256: String,
      excerpt: String,
      tag: Option[String],
      key: Option[String]
  ): Either[Vector[ValidationError], RejectRecord] =
    Validated.build[RejectRecord](
      new RejectRecord(
        reason,
        job,
        source,
        snapshot,
        runId,
        offsetBasis,
        offset,
        byteLength,
        sha256,
        excerpt,
        tag,
        key
      ) {}
    )(validate)

  def validate(v: RejectRecord): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.reason == null, "reason", "must not be null")
    e.token("job", v.job)
    e.when(v.source == null, "source", "must not be null")
    e.token("snapshot", v.snapshot)
    e.when(v.runId == null, "runId", "must not be null")
    e.when(v.offsetBasis == null, "offsetBasis", "must not be null")
    e.count("offset", v.offset)
    e.count("byteLength", v.byteLength)
    e.textHash("sha256", v.sha256)
    e.when(v.excerpt == null, "excerpt", "must not be null")
    if (v.excerpt != null) {
      e.when(!Text.isWellFormed(v.excerpt), "excerpt", "contains an unpaired surrogate")
      e.when(
        v.excerpt.length > MaxExcerptChars,
        "excerpt",
        "must be at most " + MaxExcerptChars + " characters"
      )
    }
    e.optText("tag", v.tag)
    e.when(v.key == null, "key", "must not be null")
    if (v.key != null)
      v.key.foreach { k =>
        e.when(k == null || !Text.isWellFormed(k), "key", "must be well formed")
        e.when(k != null && k.length > Limits.MaxTokenLength, "key", "is too long")
      }
    e.result
  }

  protected def encodeFields(v: RejectRecord): Vector[(String, WireValue)] =
    Vector(
      "reason" -> Enc.str(v.reason.wire),
      "job" -> Enc.str(v.job),
      "source" -> Enc.str(v.source.wire),
      "snapshot" -> Enc.str(v.snapshot),
      "runId" -> Enc.str(v.runId.value),
      "offsetBasis" -> Enc.str(v.offsetBasis.wire),
      "offset" -> Enc.long(v.offset),
      "byteLength" -> Enc.long(v.byteLength),
      "sha256" -> Enc.str(v.sha256),
      "excerpt" -> Enc.str(v.excerpt),
      "tag" -> Enc.optional(v.tag)(Enc.str),
      "key" -> Enc.optional(v.key)(Enc.str)
    )

  protected def decodeFields(r: ObjReader): RejectRecord = {
    val reason = r.enumValue("reason", RejectReason)
    val job = r.string("job")
    val source = r.enumValue("source", SourceType)
    val snapshot = r.string("snapshot")
    val runId = r.id("runId", RunId)
    val offsetBasis = r.enumValue("offsetBasis", OffsetBasis)
    val offset = r.long("offset")
    val byteLength = r.long("byteLength")
    val sha256 = r.string("sha256")
    val excerpt = r.string("excerpt")
    val tag = r.optString("tag")
    val key = r.optString("key")
    r.finish()
    built(r)(
      create(
        reason,
        job,
        source,
        snapshot,
        runId,
        offsetBasis,
        offset,
        byteLength,
        sha256,
        excerpt,
        tag,
        key
      )
    )
  }
}
