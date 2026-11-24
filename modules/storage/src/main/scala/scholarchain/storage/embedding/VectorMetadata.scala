package scholarchain.storage.embedding

// LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7
// vector/object/RunLedger ports are NOT YET PUBLISHED.

import java.nio.charset.StandardCharsets

/** REFERENCE DATA, used as local fake limits only, not a contract. Source: uncommitted Phase 7
  * record 003, as quoted in work order P8-S1; not re-verified against current AWS documentation in
  * this work order. S3 Vectors: total metadata at most 40 KB per vector, filterable metadata at
  * most 2 KB, at most 50 metadata keys per vector, at most 10 non-filterable keys per index,
  * float32 data, cosine or euclidean distance, vector key length 1..1024, dimension 1..4096.
  */
object S3VectorsReferenceLimits {
  val Label: String =
    "REFERENCE DATA (uncommitted Phase 7 record 003 via work order P8-S1); local fake limits only, " +
      "not a contract"
  val MaxTotalMetadataBytes: Int = 40 * 1024
  val MaxFilterableMetadataBytes: Int = 2 * 1024
  val MaxMetadataKeysPerVector: Int = 50
  val MaxNonFilterableKeysPerIndex: Int = 10
  val MinKeyLength: Int = 1
  val MaxKeyLength: Int = 1024
  val MinDimension: Int = 1
  val MaxDimension: Int = 4096
}

/** One metadata value. */
sealed abstract class MetadataValue

object MetadataValue {
  final case class Str(value: String) extends MetadataValue
  final case class Num(value: Long) extends MetadataValue
  final case class StrList(values: Vector[String]) extends MetadataValue

  private[embedding] def toJson(v: MetadataValue): ujson.Value = v match {
    case Str(s)      => ujson.Str(s)
    case Num(n)      => ujson.Num(n.toDouble)
    case StrList(xs) => ujson.Arr.from(xs.map(ujson.Str(_)))
  }

  private[embedding] def fromJson(v: ujson.Value): MetadataValue = v match {
    case ujson.Str(s)                          => Str(s)
    case ujson.Num(n) if n == n.round.toDouble => Num(n.toLong)
    case ujson.Arr(items)                      =>
      StrList(items.toVector.map {
        case ujson.Str(s) => s
        case _            => throw new LocalStateCorrupt("non-string metadata list element")
      })
    case _ => throw new LocalStateCorrupt("unsupported metadata value")
  }
}

sealed abstract class MetadataKind(val name: String)

object MetadataKind {
  case object Text extends MetadataKind("string")
  case object Integer extends MetadataKind("integer")
  case object TextList extends MetadataKind("string-list")
}

final case class MetadataField(
    key: String,
    kind: MetadataKind,
    filterable: Boolean,
    required: Boolean
)

/** A metadata problem: `metadata-invalid` (schema) or `metadata-oversize` (size, count or a long
  * string).
  */
final case class MetadataProblem(code: String, detail: String)

/** The compact metadata of one vector. Long text is never stored here: the text is reached through
  * `textPointer` and verified against `contentRevision`.
  */
final case class VectorMetadata(values: Map[String, MetadataValue]) {

  /** Canonical JSON: schema keys in schema order, then any other key in sorted order. */
  def toJson: ujson.Obj = {
    val schemaKeys = VectorMetadataSchema.fields.map(_.key)
    val order = schemaKeys.filter(values.contains) ++ values.keys.toVector
      .filterNot(schemaKeys.contains)
      .sorted
    ujson.Obj.from(order.map(k => k -> MetadataValue.toJson(values(k))))
  }

  def str(key: String): Option[String] = values.get(key).collect { case MetadataValue.Str(s) =>
    s
  }
}

object VectorMetadata {
  private[embedding] def fromJson(v: ujson.Value): VectorMetadata =
    VectorMetadata(v.obj.iterator.map { case (k, x) => k -> MetadataValue.fromJson(x) }.toMap)
}

/** Metadata schema `p8l1-vector-metadata-v1`. Optional list keys are omitted when empty, and
  * `startYear`/`endYear` are present together or not at all. No string value may exceed
  * `MaxStringChars` characters, so no long text can enter metadata.
  */
object VectorMetadataSchema {
  val Version = "p8l1-vector-metadata-v1"

  /** Local policy, not a reference limit: the longest metadata string, in UTF-16 code units. */
  val MaxStringChars: Int = 512

  import MetadataKind._
  val fields: Vector[MetadataField] = Vector(
    MetadataField("logicalIndex", Text, filterable = true, required = true),
    MetadataField("documentType", Text, filterable = true, required = true),
    MetadataField("modelId", Text, filterable = true, required = true),
    MetadataField("modelVersion", Text, filterable = true, required = true),
    MetadataField("sourceDatasets", TextList, filterable = true, required = false),
    MetadataField("researcherIds", TextList, filterable = true, required = false),
    MetadataField("communityIds", TextList, filterable = true, required = false),
    MetadataField("workIds", TextList, filterable = true, required = false),
    MetadataField("topicIds", TextList, filterable = true, required = false),
    MetadataField("institutionIds", TextList, filterable = true, required = false),
    MetadataField("startYear", Integer, filterable = true, required = false),
    MetadataField("endYear", Integer, filterable = true, required = false),
    MetadataField("logicalDocumentId", Text, filterable = false, required = true),
    MetadataField("chunkOrdinal", Integer, filterable = false, required = true),
    MetadataField("contentRevision", Text, filterable = false, required = true),
    MetadataField("textPointer", Text, filterable = false, required = true),
    MetadataField("sourcePointer", Text, filterable = false, required = true),
    MetadataField("fingerprintId", Text, filterable = false, required = true),
    MetadataField("runId", Text, filterable = false, required = true),
    MetadataField("renderPolicyVersion", Text, filterable = false, required = true),
    MetadataField("chunkPolicyVersion", Text, filterable = false, required = true)
  )

  val nonFilterableKeys: Vector[String] = fields.filterNot(_.filterable).map(_.key)
  val filterableKeys: Vector[String] = fields.filter(_.filterable).map(_.key)

  private def bytes(o: ujson.Value): Int = ujson.write(o).getBytes(StandardCharsets.UTF_8).length

  /** Total and filterable metadata size, as UTF-8 bytes of the compact JSON object. This is a local
    * approximation of the service's size accounting.
    */
  def sizes(m: VectorMetadata): (Int, Int) = {
    val all = m.toJson
    val filterable = ujson.Obj.from(all.value.iterator.filter { case (k, _) =>
      filterableKeys.contains(k)
    })
    (bytes(all), bytes(filterable))
  }

  /** Every problem with `m`; empty when it may be written. */
  def validate(m: VectorMetadata): Vector[MetadataProblem] = {
    val out = Vector.newBuilder[MetadataProblem]
    def invalid(d: String): Unit = out += MetadataProblem("metadata-invalid", d)
    def oversize(d: String): Unit = out += MetadataProblem("metadata-oversize", d)
    if (m == null || m.values == null) invalid("metadata must not be null")
    else {
      val limits = S3VectorsReferenceLimits
      if (m.values.size > limits.MaxMetadataKeysPerVector)
        oversize(
          "has " + m.values.size + " keys; at most " + limits.MaxMetadataKeysPerVector + " allowed"
        )
      val known = fields.map(f => f.key -> f).toMap
      m.values.keys.toVector.sorted.foreach { k =>
        if (!known.contains(k)) invalid("unknown key " + k)
      }
      fields.foreach { f =>
        m.values.get(f.key) match {
          case None    => if (f.required) invalid("missing required key " + f.key)
          case Some(v) =>
            (f.kind, v) match {
              case (MetadataKind.Text, MetadataValue.Str(s)) =>
                if (s == null || s.isEmpty) invalid(f.key + " must be a non-empty string")
                else if (s.length > MaxStringChars)
                  oversize(f.key + " is " + s.length + " characters; long text is not metadata")
              case (MetadataKind.Integer, MetadataValue.Num(_))       => ()
              case (MetadataKind.TextList, MetadataValue.StrList(xs)) =>
                if (xs == null || xs.isEmpty) invalid(f.key + " must be omitted when empty")
                else if (xs.exists(x => x == null || x.isEmpty))
                  invalid(f.key + " has an empty element")
                else if (xs.exists(_.length > MaxStringChars))
                  oversize(f.key + " has an element longer than " + MaxStringChars)
              case _ => invalid(f.key + " must be a " + f.kind.name)
            }
        }
      }
      if (m.values.contains("startYear") != m.values.contains("endYear"))
        invalid("startYear and endYear must be present together")
      m.str("textPointer").foreach { p =>
        if (LocalTextPointer.hexOf(p).isLeft) invalid("textPointer must be a local:// pointer")
      }
      m.str("contentRevision").foreach { r =>
        if (!ContentRevision.isWellFormed(r)) invalid("contentRevision must be sha256:<64 hex>")
      }
      val cleanForSize = m.values.values.forall {
        case MetadataValue.Str(s)      => s != null
        case MetadataValue.StrList(xs) => xs != null && !xs.contains(null)
        case _                         => true
      }
      if (cleanForSize) {
        val (total, filterable) = sizes(m)
        if (total > limits.MaxTotalMetadataBytes)
          oversize("total metadata is " + total + " bytes; at most " + limits.MaxTotalMetadataBytes)
        if (filterable > limits.MaxFilterableMetadataBytes)
          oversize(
            "filterable metadata is " + filterable + " bytes; at most " +
              limits.MaxFilterableMetadataBytes
          )
      }
    }
    out.result()
  }

  /** The metadata storage writes for `unit` under `fingerprint`. */
  def forUnit(
      unit: EmbeddingWorkUnit,
      fingerprint: EmbeddingFingerprint,
      fingerprintId: String,
      pointer: LocalTextPointer,
      runId: String
  ): VectorMetadata = {
    val b = Map.newBuilder[String, MetadataValue]
    def list(key: String, xs: Vector[String]): Unit =
      if (xs.nonEmpty) b += key -> MetadataValue.StrList(xs)
    b += "logicalIndex" -> MetadataValue.Str(unit.logicalIndex.name)
    b += "documentType" -> MetadataValue.Str(unit.documentType)
    b += "modelId" -> MetadataValue.Str(fingerprint.modelId)
    b += "modelVersion" -> MetadataValue.Str(fingerprint.modelVersion)
    list("sourceDatasets", unit.provenance.sources.map(_.sourceType.wire).distinct.sorted)
    list("researcherIds", unit.researcherIds.map(_.value))
    list("communityIds", unit.communityIds)
    list("workIds", unit.workIds.map(_.value))
    list("topicIds", unit.topicIds.map(_.value))
    list("institutionIds", unit.institutionIds.map(_.value))
    unit.timeWindow.foreach { w =>
      b += "startYear" -> MetadataValue.Num(w.startYear.toLong)
      b += "endYear" -> MetadataValue.Num(w.endYear.toLong)
    }
    b += "logicalDocumentId" -> MetadataValue.Str(unit.logicalDocumentId)
    b += "chunkOrdinal" -> MetadataValue.Num(unit.chunkOrdinal.toLong)
    b += "contentRevision" -> MetadataValue.Str(unit.contentRevision)
    b += "textPointer" -> MetadataValue.Str(pointer.value)
    b += "sourcePointer" -> MetadataValue.Str(unit.sourcePointer)
    b += "fingerprintId" -> MetadataValue.Str(fingerprintId)
    b += "runId" -> MetadataValue.Str(runId)
    b += "renderPolicyVersion" -> MetadataValue.Str(unit.renderPolicyVersion)
    b += "chunkPolicyVersion" -> MetadataValue.Str(unit.chunkPolicyVersion)
    VectorMetadata(b.result())
  }
}
