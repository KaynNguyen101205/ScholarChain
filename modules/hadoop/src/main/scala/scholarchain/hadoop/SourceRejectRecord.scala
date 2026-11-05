package scholarchain.hadoop

import scholarchain.domain.{
  Enc,
  Errors,
  Limits,
  ObjReader,
  RunId,
  SourcePath,
  SourceType,
  Text,
  Validated,
  ValidationError,
  WireCodec,
  WireEnum,
  WireEnumCompanion,
  WireValue
}

/** Why one source line was rejected. A closed set of 19 values (frozen design 08 §3), in precedence
  * order: line level, pre-count bounds, field visit, then the contract and the bundle. A reject
  * ends one line, and the run continues. Adding a value needs `source-reject-v2`.
  */
sealed abstract class SourceRejectReason(val wire: String) extends WireEnum

object SourceRejectReason extends WireEnumCompanion[SourceRejectReason]("SourceRejectReason") {
  // 1. Line level.
  case object RecordTooLarge extends SourceRejectReason("RECORD_TOO_LARGE")
  case object BlankLine extends SourceRejectReason("BLANK_LINE")
  case object InvalidEncoding extends SourceRejectReason("INVALID_ENCODING")
  case object JsonTooDeep extends SourceRejectReason("JSON_TOO_DEEP")
  case object MalformedJson extends SourceRejectReason("MALFORMED_JSON")
  case object NotAJsonObject extends SourceRejectReason("NOT_A_JSON_OBJECT")
  // 2. Pre-count bounds.
  case object TooManyAuthors extends SourceRejectReason("TOO_MANY_AUTHORS")
  case object TooManyArrayMembers extends SourceRejectReason("TOO_MANY_ARRAY_MEMBERS")
  case object TooManyAssertions extends SourceRejectReason("TOO_MANY_ASSERTIONS")
  case object TooManyAssociations extends SourceRejectReason("TOO_MANY_ASSOCIATIONS")
  // 3. Field visit.
  case object MalformedField extends SourceRejectReason("MALFORMED_FIELD")
  case object InvalidText extends SourceRejectReason("INVALID_TEXT")
  case object MissingId extends SourceRejectReason("MISSING_ID")
  case object InvalidAnchor extends SourceRejectReason("INVALID_ANCHOR")
  case object MissingTitle extends SourceRejectReason("MISSING_TITLE")
  case object InvalidYear extends SourceRejectReason("INVALID_YEAR")
  case object BlankAuthor extends SourceRejectReason("BLANK_AUTHOR")
  // 4. Contract and bundle.
  case object SchemaFailure extends SourceRejectReason("SCHEMA_FAILURE")
  case object BundleTooLarge extends SourceRejectReason("BUNDLE_TOO_LARGE")

  val values: Vector[SourceRejectReason] = Vector(
    RecordTooLarge,
    BlankLine,
    InvalidEncoding,
    JsonTooDeep,
    MalformedJson,
    NotAJsonObject,
    TooManyAuthors,
    TooManyArrayMembers,
    TooManyAssertions,
    TooManyAssociations,
    MalformedField,
    InvalidText,
    MissingId,
    InvalidAnchor,
    MissingTitle,
    InvalidYear,
    BlankAuthor,
    SchemaFailure,
    BundleTooLarge
  )
}

/** `source-reject-v1`: the counted form of a source line that was not accepted. It is local to
  * `modules/hadoop`, and `reject-v1` is untouched (ruling D-R). The fields are those of reject-v1,
  * in the same order, except that `tag` is replaced by `fieldPath`.
  *
  * A reject holds no file path, clock or host value. The source record is `(source, snapshot,
  * offsetBasis, offset)`.
  *
  * @param byteLength
  *   the line's full length without its LF
  * @param sha256
  *   `sha256:<64 hex>` of the line's full bytes
  * @param excerpt
  *   the line's leading bytes, decoded as UTF-8 with replacement, bounded by
  *   `maxRejectExcerptBytes`; for CROSSREF, always `""` (`crossref-slice-v1`)
  * @param fieldPath
  *   the selected field that failed, built only from fixed names and indexes, when one did
  * @param key
  *   the raw top-level `id` string, or the raw `DOI` for CROSSREF, when the line parsed and it is
  *   well formed and at most `Limits.MaxTokenLength` long
  */
sealed abstract case class SourceRejectRecord(
    reason: SourceRejectReason,
    job: String,
    source: SourceType,
    snapshot: String,
    runId: RunId,
    offsetBasis: OffsetBasis,
    offset: Long,
    byteLength: Long,
    sha256: String,
    excerpt: String,
    fieldPath: Option[String],
    key: Option[String]
) {
  def schemaVersion: String = SourceRejectRecord.schemaVersion
}

object SourceRejectRecord extends WireCodec[SourceRejectRecord] {
  val typeName = "SourceRejectRecord"
  val schemaVersion = "source-reject-v1"

  /** The longest excerpt this format accepts, in UTF-16 code units, as reject-v1. */
  val MaxExcerptChars: Int = RejectRecord.MaxExcerptChars

  def create(
      reason: SourceRejectReason,
      job: String,
      source: SourceType,
      snapshot: String,
      runId: RunId,
      offsetBasis: OffsetBasis,
      offset: Long,
      byteLength: Long,
      sha256: String,
      excerpt: String,
      fieldPath: Option[String],
      key: Option[String]
  ): Either[Vector[ValidationError], SourceRejectRecord] =
    Validated.build[SourceRejectRecord](
      new SourceRejectRecord(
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
        fieldPath,
        key
      ) {}
    )(validate)

  def validate(v: SourceRejectRecord): Vector[ValidationError] = {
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
    e.when(v.fieldPath == null, "fieldPath", "must not be null")
    if (v.fieldPath != null)
      v.fieldPath.foreach(p => SourcePath.problem(p).foreach(m => e.add("fieldPath", m)))
    e.when(v.key == null, "key", "must not be null")
    if (v.key != null)
      v.key.foreach { k =>
        e.when(k == null || !Text.isWellFormed(k), "key", "must be well formed")
        e.when(k != null && k.length > Limits.MaxTokenLength, "key", "is too long")
      }
    e.result
  }

  protected def encodeFields(v: SourceRejectRecord): Vector[(String, WireValue)] =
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
      "fieldPath" -> Enc.optional(v.fieldPath)(Enc.str),
      "key" -> Enc.optional(v.key)(Enc.str)
    )

  protected def decodeFields(r: ObjReader): SourceRejectRecord = {
    val reason = r.enumValue("reason", SourceRejectReason)
    val job = r.string("job")
    val source = r.enumValue("source", SourceType)
    val snapshot = r.string("snapshot")
    val runId = r.id("runId", RunId)
    val offsetBasis = r.enumValue("offsetBasis", OffsetBasis)
    val offset = r.long("offset")
    val byteLength = r.long("byteLength")
    val sha256 = r.string("sha256")
    val excerpt = r.string("excerpt")
    val fieldPath = r.optString("fieldPath")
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
        fieldPath,
        key
      )
    )
  }
}
