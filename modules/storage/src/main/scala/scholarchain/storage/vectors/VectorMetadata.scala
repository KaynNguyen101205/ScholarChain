package scholarchain.storage.vectors

import scholarchain.domain.*

/** One metadata value. Record 003 lists string, number, boolean and list; this contract uses lists
  * of strings only.
  */
enum MetaValue {
  case Str(value: String)
  case Num(value: BigDecimal)
  case Bool(value: Boolean)
  case StrList(values: Vector[String])

  def metaType: MetaType = this match {
    case Str(_)     => MetaType.StringType
    case Num(_)     => MetaType.NumberType
    case Bool(_)    => MetaType.BooleanType
    case StrList(_) => MetaType.StringListType
  }

  def toWire: WireValue = this match {
    case Str(s)      => WireValue.WString(s)
    case Num(n)      => WireValue.WNumber(n.bigDecimal.toPlainString)
    case Bool(b)     => WireValue.WBool(b)
    case StrList(vs) => WireValue.WArray(vs.map(WireValue.WString(_)))
  }
}

object MetaValue {
  def num(i: Long): MetaValue = Num(BigDecimal(i))
}

enum MetaType(val wire: String) {
  case StringType extends MetaType("string")
  case NumberType extends MetaType("number")
  case BooleanType extends MetaType("boolean")
  case StringListType extends MetaType("list<string>")
}

final case class MetaField(name: String, metaType: MetaType, filterable: Boolean)

/** The compact vector metadata contract `storage-vector-metadata-v1` (a Phase 8 proposal).
  *
  * Filterable: `documentType`, `sourceDataset`, `windowStartYear`, `windowEndYear`, and the
  * references of each index (researcher, community, work, year, venue, topic, institution, path
  * endpoints, path length, path edge IDs). Non-filterable, declared at index creation (record 003:
  * a non-filterable key can never become filterable): `chunkId`, `embeddingConfigRevision`,
  * `embeddingModel`, `metadataSchema`, `runId`, `textHash`, `textS3Uri`. Authoritative text is in
  * ordinary S3 at `textS3Uri`; metadata never holds it.
  *
  * Byte accounting (ASSUMPTION, not in record 003): a key costs its UTF-8 bytes; a string value its
  * UTF-8 bytes; a number 8 bytes; a boolean 1 byte; a list the sum of its elements. Filterable
  * bytes sum the filterable keys only; total bytes sum every key.
  */
object MetadataSchema {

  val Version = "storage-vector-metadata-v1"

  val NonFilterableKeys: Vector[String] = Vector(
    "chunkId",
    "embeddingConfigRevision",
    "embeddingModel",
    "metadataSchema",
    "runId",
    "textHash",
    "textS3Uri"
  )

  private val S = MetaType.StringType
  private val N = MetaType.NumberType
  private val L = MetaType.StringListType

  val fields: Vector[MetaField] =
    Vector(
      MetaField("documentType", S, true),
      MetaField("sourceDataset", S, true),
      MetaField("windowStartYear", N, true),
      MetaField("windowEndYear", N, true),
      MetaField("researcherId", S, true),
      MetaField("communityId", S, true),
      MetaField("workId", S, true),
      MetaField("year", N, true),
      MetaField("venueId", S, true),
      MetaField("topicId", S, true),
      MetaField("institutionId", S, true),
      MetaField("startResearcherId", S, true),
      MetaField("endResearcherId", S, true),
      MetaField("pathLength", N, true),
      MetaField("edgeIds", L, true)
    ) ++ NonFilterableKeys.map(MetaField(_, S, false))

  def field(name: String): Option[MetaField] = fields.find(_.name == name)

  val CommonKeys: Vector[String] =
    Vector("documentType", "sourceDataset", "windowStartYear", "windowEndYear") ++ NonFilterableKeys

  /** References each index requires, and the optional ones it allows. TOPIC_INSTITUTION needs at
    * least one of topicId and institutionId.
    */
  val required: Map[VectorIndexKind, Vector[String]] = Map(
    VectorIndexKind.ResearcherProfile -> Vector("researcherId"),
    VectorIndexKind.CollaborationCommunity -> Vector("communityId"),
    VectorIndexKind.PaperAbstract -> Vector("workId"),
    VectorIndexKind.CollaborationPath ->
      Vector("startResearcherId", "endResearcherId", "pathLength", "edgeIds"),
    VectorIndexKind.TopicInstitutionSummary -> Vector.empty
  )

  val optional: Map[VectorIndexKind, Vector[String]] = Map(
    VectorIndexKind.ResearcherProfile -> Vector("topicId", "institutionId"),
    VectorIndexKind.CollaborationCommunity -> Vector("topicId"),
    VectorIndexKind.PaperAbstract -> Vector("year", "venueId", "topicId"),
    VectorIndexKind.CollaborationPath -> Vector.empty,
    VectorIndexKind.TopicInstitutionSummary -> Vector("topicId", "institutionId")
  )

  def valueBytes(v: MetaValue): Long = v match {
    case MetaValue.Str(s)      => Bytes.utf8(s)
    case MetaValue.Num(_)      => 8L
    case MetaValue.Bool(_)     => 1L
    case MetaValue.StrList(vs) => vs.map(Bytes.utf8).sum
  }

  def entryBytes(k: String, v: MetaValue): Long = Bytes.utf8(k) + valueBytes(v)

  def filterableBytes(metadata: Map[String, MetaValue], nonFilterable: Vector[String]): Long =
    metadata.collect { case (k, v) if !nonFilterable.contains(k) => entryBytes(k, v) }.sum

  def totalBytes(metadata: Map[String, MetaValue]): Long =
    metadata.map { case (k, v) => entryBytes(k, v) }.sum

  /** The record-003 size and count limits, which the fake also enforces. */
  def limitProblems(
      metadata: Map[String, MetaValue],
      nonFilterable: Vector[String]
  ): Vector[String] =
    Vector(
      Option.when(metadata.size > VectorLimits.MaxMetadataKeys)(
        "metadata has " + metadata.size + " keys; at most " + VectorLimits.MaxMetadataKeys
      ),
      Option.when(
        filterableBytes(metadata, nonFilterable) > VectorLimits.MaxFilterableMetadataBytes
      )(
        "filterable metadata is " + filterableBytes(metadata, nonFilterable) + " bytes; at most " +
          VectorLimits.MaxFilterableMetadataBytes
      ),
      Option.when(totalBytes(metadata) > VectorLimits.MaxMetadataBytes)(
        "metadata is " + totalBytes(metadata) + " bytes; at most " + VectorLimits.MaxMetadataBytes
      )
    ).flatten

  /** Every way `metadata` breaks this contract for the index. */
  def problems(spec: VectorIndexSpec, metadata: Map[String, MetaValue]): Vector[String] = {
    val kind = spec.kind
    val allowed = (CommonKeys ++ required(kind) ++ optional(kind)).toSet
    val missing =
      (CommonKeys ++ required(kind)).filterNot(metadata.contains).map("missing metadata " + _)
    val unknown =
      metadata.keys.toVector.sorted.filterNot(allowed.contains).map("unexpected metadata " + _)
    val typed = metadata.toVector.sortBy(_._1).flatMap { case (k, v) =>
      field(k)
        .filter(_.metaType != v.metaType)
        .map(f => k + " must be " + f.metaType.wire + ", got " + v.metaType.wire)
    }
    val empty = metadata.toVector.sortBy(_._1).collect {
      case (k, MetaValue.Str(s)) if s.isEmpty || !Text.isWellFormed(s) =>
        k + " must be non-empty, well-formed text"
      case (k, MetaValue.StrList(vs))
          if vs.isEmpty || vs.exists(s => s.isEmpty || !Text.isWellFormed(s)) =>
        k + " must be a non-empty list of non-empty, well-formed strings"
    }
    val topicOrInstitution =
      Option
        .when(
          kind == VectorIndexKind.TopicInstitutionSummary &&
            !metadata.contains("topicId") && !metadata.contains("institutionId")
        )("missing metadata topicId or institutionId")
        .toVector
    val pinned = Vector(
      Option.when(!metadata.get("embeddingModel").contains(MetaValue.Str(spec.embedding.model)))(
        "embeddingModel differs from the model pinned to " + spec.indexName
      ),
      Option.when(
        !metadata
          .get("embeddingConfigRevision")
          .contains(MetaValue.Str(spec.embedding.configRevision))
      )("embeddingConfigRevision differs from the revision pinned to " + spec.indexName),
      Option.when(!metadata.get("metadataSchema").contains(MetaValue.Str(Version)))(
        "metadataSchema must be " + Version
      ),
      Option.when(!metadata.get("documentType").contains(MetaValue.Str(kind.documentType)))(
        "documentType must be " + kind.documentType
      ),
      Option.when(!metadata.get("textHash").exists {
        case MetaValue.Str(h) => Text.isTextHash(h)
        case _                => false
      })("textHash must be sha256:<64 hex>")
    ).flatten
    missing ++ unknown ++ typed ++ empty ++ topicOrInstitution ++ pinned ++
      limitProblems(metadata, spec.definition.nonFilterableMetadataKeys)
  }

  def toWire(metadata: Map[String, MetaValue]): WireValue = Enc.sortedMap(metadata)(_.toWire)
}
