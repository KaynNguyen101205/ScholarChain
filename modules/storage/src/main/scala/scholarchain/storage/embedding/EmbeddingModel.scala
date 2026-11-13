package scholarchain.storage.embedding

// LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7
// vector/object/RunLedger ports are NOT YET PUBLISHED.
//
// Identity layers, kept apart on purpose:
//   logical index        one of the five LogicalIndex values (a name, not a physical generation)
//   logical chunk        (logical index, logical document ID, chunk ordinal); no text, run or model
//   content revision     sha256:<hex> of the exact UTF-8 bytes submitted for embedding
//   vector key           core chk1 over (logical document ID, logical index name, document type,
//                        chunk ordinal, content revision); no run ID and no model
//   fingerprint          EmbeddingFingerprint.id, every field that changes vector meaning
//   physical generation  logical index + fingerprint ID
//   run ID               provenance only; it never enters a key, a revision or a generation

import scholarchain.config.VectorIndexes
import scholarchain.domain.{
  IdHash,
  InstitutionId,
  Provenance,
  ResearcherId,
  StableIds,
  Text,
  TimeWindow,
  TopicId,
  WorkId
}

/** One of the five logical vector indexes. The name is logical; the physical S3 Vectors index name
  * comes from configuration (`configuredName`), and the local physical generation is this index
  * plus an embedding fingerprint ID.
  */
sealed abstract class LogicalIndex(val name: String) {

  /** The physical index name configured for this logical index in core `VectorIndexes`. */
  def configuredName(indexes: VectorIndexes): String

  override def toString: String = name
}

object LogicalIndex {
  case object ResearcherProfile extends LogicalIndex("researcher-profile-v1") {
    def configuredName(indexes: VectorIndexes): String = indexes.researchers
  }
  case object CollaborationCommunity extends LogicalIndex("collaboration-community-v1") {
    def configuredName(indexes: VectorIndexes): String = indexes.communities
  }
  case object PaperAbstract extends LogicalIndex("paper-abstract-v1") {
    def configuredName(indexes: VectorIndexes): String = indexes.abstracts
  }
  case object CollaborationPath extends LogicalIndex("collaboration-path-v1") {
    def configuredName(indexes: VectorIndexes): String = indexes.paths
  }
  case object TopicInstitutionSummary extends LogicalIndex("topic-institution-summary-v1") {
    def configuredName(indexes: VectorIndexes): String = indexes.topicInstitutions
  }

  /** All five, in the fixed processing order. */
  val all: Vector[LogicalIndex] = Vector(
    ResearcherProfile,
    CollaborationCommunity,
    PaperAbstract,
    CollaborationPath,
    TopicInstitutionSummary
  )

  def fromName(name: String): Option[LogicalIndex] = all.find(_.name == name)
}

/** The distance metric of a vector space. Cosine or euclidean only. */
sealed abstract class DistanceMetric(val wire: String) {
  override def toString: String = wire
}

object DistanceMetric {
  case object Cosine extends DistanceMetric("cosine")
  case object Euclidean extends DistanceMetric("euclidean")
  val all: Vector[DistanceMetric] = Vector(Cosine, Euclidean)
  def fromWire(wire: String): Option[DistanceMetric] = all.find(_.wire == wire)
}

/** The stored element type. float32 only. */
sealed abstract class VectorDataType(val wire: String) {
  override def toString: String = wire
}

object VectorDataType {
  case object Float32 extends VectorDataType("float32")
  val all: Vector[VectorDataType] = Vector(Float32)
  def fromWire(wire: String): Option[VectorDataType] = all.find(_.wire == wire)
}

/** Every field that changes the meaning of a vector. Two vectors are comparable only when their
  * fingerprint IDs are equal; an equal dimension alone never qualifies.
  *
  * `inputType` is the document-side input type. A provider that embeds queries with a distinct
  * query input type presents the same fingerprint for its queries, because the fingerprint names
  * the vector space of the index.
  *
  * Canonical encoding (scheme `v1`): core `IdHash.preimage` with tag
  * `scholarchain.p8l1.embedding-fingerprint`, scheme `v1`, and the fields in this order: provider,
  * modelId, modelVersion, dimension (decimal), distanceMetric wire, normalization, inputType,
  * dataType wire, renderPolicyVersion, chunkPolicyVersion. Each field is framed as
  * `<utf8ByteLength>:<utf8 bytes>,`. The ID is `efp1-` followed by the 64 lowercase hex characters
  * of SHA-256 over that preimage.
  */
final case class EmbeddingFingerprint(
    provider: String,
    modelId: String,
    modelVersion: String,
    dimension: Int,
    distanceMetric: DistanceMetric,
    normalization: String,
    inputType: String,
    dataType: VectorDataType,
    renderPolicyVersion: String,
    chunkPolicyVersion: String
) {

  /** Every validation problem; empty when the fingerprint is usable. */
  def problems: Vector[String] = EmbeddingFingerprint.problemsOf(this)

  /** The canonical field list, in encoding order. */
  def canonicalFields: Vector[String] = Vector(
    provider,
    modelId,
    modelVersion,
    dimension.toString,
    distanceMetric.wire,
    normalization,
    inputType,
    dataType.wire,
    renderPolicyVersion,
    chunkPolicyVersion
  )

  /** `efp1-<64 hex>`. Throws IllegalArgumentException when `problems` is not empty. */
  def id: String = EmbeddingFingerprint.idOf(this)
}

object EmbeddingFingerprint {
  val Tag = "scholarchain.p8l1.embedding-fingerprint"
  val SchemeVersion = "v1"
  val IdPrefix = "efp1-"

  /** Local fake bound on the dimension (reference data, see S3VectorsReferenceLimits). */
  val MinDimension: Int = S3VectorsReferenceLimits.MinDimension
  val MaxDimension: Int = S3VectorsReferenceLimits.MaxDimension

  private[embedding] def problemsOf(f: EmbeddingFingerprint): Vector[String] = {
    val out = Vector.newBuilder[String]
    def token(name: String, v: String): Unit =
      if (v == null || !Text.isToken(v)) out += name + " must be a non-empty token"
    def label(name: String, v: String): Unit =
      if (v == null || !Text.isVersionLabel(v)) out += name + " must be a version label"
    token("provider", f.provider)
    token("modelId", f.modelId)
    token("modelVersion", f.modelVersion)
    if (f.dimension < MinDimension || f.dimension > MaxDimension)
      out += "dimension must be in " + MinDimension + ".." + MaxDimension + ", got " + f.dimension
    if (f.distanceMetric == null) out += "distanceMetric must not be null"
    token("normalization", f.normalization)
    token("inputType", f.inputType)
    if (f.dataType == null) out += "dataType must not be null"
    label("renderPolicyVersion", f.renderPolicyVersion)
    label("chunkPolicyVersion", f.chunkPolicyVersion)
    out.result()
  }

  /** The canonical encoding bytes that the ID hashes. */
  def canonicalEncoding(f: EmbeddingFingerprint): Array[Byte] = {
    val p = problemsOf(f)
    if (p.nonEmpty) throw new IllegalArgumentException("invalid fingerprint: " + p.mkString("; "))
    IdHash.preimage(Tag, SchemeVersion, f.canonicalFields)
  }

  def idOf(f: EmbeddingFingerprint): String =
    IdPrefix + IdHash.hex(IdHash.sha256(canonicalEncoding(f)))

  def isId(s: String): Boolean =
    s != null && s.length == IdPrefix.length + 64 && s.startsWith(IdPrefix) &&
      s.substring(IdPrefix.length).forall(c => (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))

  private[embedding] def toJson(f: EmbeddingFingerprint): ujson.Obj = ujson.Obj(
    "provider" -> f.provider,
    "modelId" -> f.modelId,
    "modelVersion" -> f.modelVersion,
    "dimension" -> f.dimension,
    "distanceMetric" -> f.distanceMetric.wire,
    "normalization" -> f.normalization,
    "inputType" -> f.inputType,
    "dataType" -> f.dataType.wire,
    "renderPolicyVersion" -> f.renderPolicyVersion,
    "chunkPolicyVersion" -> f.chunkPolicyVersion
  )

  private[embedding] def fromJson(v: ujson.Value): EmbeddingFingerprint = {
    val o = v
    EmbeddingFingerprint(
      o("provider").str,
      o("modelId").str,
      o("modelVersion").str,
      o("dimension").num.toInt,
      DistanceMetric
        .fromWire(o("distanceMetric").str)
        .getOrElse(throw new LocalStateCorrupt("unknown distance metric")),
      o("normalization").str,
      o("inputType").str,
      VectorDataType
        .fromWire(o("dataType").str)
        .getOrElse(throw new LocalStateCorrupt("unknown data type")),
      o("renderPolicyVersion").str,
      o("chunkPolicyVersion").str
    )
  }
}

/** The content revision of a text: `sha256:<64 lowercase hex>` of its exact UTF-8 bytes (core
  * `IdHash.textHash`). No normalization of any kind is applied first.
  */
object ContentRevision {

  /** Throws IllegalArgumentException for a string with an unpaired surrogate. */
  def of(text: String): String = IdHash.textHash(text)

  def isWellFormed(revision: String): Boolean = revision != null && Text.isTextHash(revision)

  /** The 64 hex characters after `sha256:`. */
  def hex(revision: String): String = revision.substring("sha256:".length)
}

/** The logical identity of one chunk: no text hash, no run ID and no model. */
final case class LogicalChunk(logicalIndex: LogicalIndex, logicalDocumentId: String, ordinal: Int) {
  override def toString: String = logicalIndex.name + "|" + logicalDocumentId + "#" + ordinal
}

object LogicalChunk {
  implicit val ordering: Ordering[LogicalChunk] =
    Ordering.by((c: LogicalChunk) => (c.logicalIndex.name, c.logicalDocumentId, c.ordinal))
}

/** The vector key. It carries core `chk1` (`StableIds.chunkId`) as the key, with entityId = logical
  * document ID, sourceVersion = logical index name, documentType = the unit's document type,
  * ordinal = chunk ordinal, and textHash = content revision. The key therefore changes with the
  * content revision and never with the run ID or the model. Its length is 37 characters, inside the
  * reference bound 1..1024.
  */
object VectorKey {
  val MinLength: Int = S3VectorsReferenceLimits.MinKeyLength
  val MaxLength: Int = S3VectorsReferenceLimits.MaxKeyLength

  def derive(
      logicalIndex: LogicalIndex,
      logicalDocumentId: String,
      documentType: String,
      ordinal: Int,
      contentRevision: String
  ): Either[Vector[String], String] =
    StableIds
      .chunkId(logicalDocumentId, logicalIndex.name, documentType, Some(ordinal), contentRevision)
      .left
      .map(_.map(_.toString))
      .map(_.value)

  def isWellFormed(key: String): Boolean =
    key != null && key.length >= MinLength && key.length <= MaxLength

  /** The local file name of a key. Keys are `chk1:<32 hex>`, so the mapping is injective. */
  private[embedding] def fileName(key: String): String = key.replace(':', '_') + ".json"
}

/** One unit of embedding work: exactly one chunk of rendered text and everything storage keeps
  * about it. rag builds these; storage validates every field again and recomputes the content
  * revision from `text`, rejecting a mismatch.
  *
  *   - `logicalDocumentId` is a token that must not contain the run ID, the content revision, or
  *     anything model specific.
  *   - `contentRevision` is `ContentRevision.of(text)`.
  *   - `renderPolicyVersion` and `chunkPolicyVersion` must equal the provider fingerprint's.
  *   - ID lists must be distinct; `communityIds` are opaque tokens (no core community ID exists).
  *   - `sourcePointer` names where the rendered document came from (a token); the full text itself
  *     is kept by storage in the local document store.
  */
final case class EmbeddingWorkUnit(
    logicalIndex: LogicalIndex,
    logicalDocumentId: String,
    chunkOrdinal: Int,
    documentType: String,
    researcherIds: Vector[ResearcherId],
    communityIds: Vector[String],
    workIds: Vector[WorkId],
    timeWindow: Option[TimeWindow],
    topicIds: Vector[TopicId],
    institutionIds: Vector[InstitutionId],
    provenance: Provenance,
    sourcePointer: String,
    renderPolicyVersion: String,
    chunkPolicyVersion: String,
    text: String,
    contentRevision: String
) {

  def logicalChunk: LogicalChunk = LogicalChunk(logicalIndex, logicalDocumentId, chunkOrdinal)

  /** Every structural problem; empty when the unit is valid. */
  def problems: Vector[String] = EmbeddingWorkUnit.problemsOf(this)

  /** The vector key. Defined only for a valid unit. */
  def vectorKey: Either[Vector[String], String] =
    VectorKey.derive(logicalIndex, logicalDocumentId, documentType, chunkOrdinal, contentRevision)
}

object EmbeddingWorkUnit {

  private[embedding] def problemsOf(u: EmbeddingWorkUnit): Vector[String] = {
    val out = Vector.newBuilder[String]
    def token(name: String, v: String): Unit =
      if (v == null || !Text.isToken(v)) out += name + " must be a non-empty token"
    def label(name: String, v: String): Unit =
      if (v == null || !Text.isVersionLabel(v)) out += name + " must be a version label"
    def list[A](name: String, v: Vector[A])(check: A => Boolean): Unit =
      if (v == null) out += name + " must not be null"
      else if (v.exists(a => a == null || !check(a))) out += name + " has an invalid element"
      else if (v.distinct.size != v.size) out += name + " must not contain duplicates"
    if (u.logicalIndex == null) out += "logicalIndex must not be null"
    token("logicalDocumentId", u.logicalDocumentId)
    if (u.chunkOrdinal < 0) out += "chunkOrdinal must not be negative, got " + u.chunkOrdinal
    token("documentType", u.documentType)
    list("researcherIds", u.researcherIds)(_ => true)
    list("communityIds", u.communityIds)(Text.isToken)
    list("workIds", u.workIds)(_ => true)
    if (u.timeWindow == null || u.timeWindow.exists(_ == null))
      out += "timeWindow must not be null"
    list("topicIds", u.topicIds)(_ => true)
    list("institutionIds", u.institutionIds)(_ => true)
    if (u.provenance == null) out += "provenance must not be null"
    token("sourcePointer", u.sourcePointer)
    label("renderPolicyVersion", u.renderPolicyVersion)
    label("chunkPolicyVersion", u.chunkPolicyVersion)
    val textOk = u.text != null && Text.isWellFormed(u.text) && !Text.isBlank(u.text)
    if (!textOk) out += "text must be non-blank, well-formed Unicode"
    if (!ContentRevision.isWellFormed(u.contentRevision))
      out += "contentRevision must be sha256: followed by 64 lowercase hex characters"
    else if (textOk) {
      val actual = ContentRevision.of(u.text)
      if (actual != u.contentRevision)
        out += "contentRevision " + u.contentRevision + " does not match the text; recomputed " +
          actual
    }
    if (u.provenance != null && ContentRevision.isWellFormed(u.contentRevision))
      u.provenance.textHash.foreach { h =>
        if (h != u.contentRevision)
          out += "provenance.textHash " + h + " differs from contentRevision"
      }
    if (u.logicalDocumentId != null) {
      if (u.provenance != null && u.logicalDocumentId.contains(u.provenance.runId.value))
        out += "logicalDocumentId must not contain the run ID"
      if (
        ContentRevision.isWellFormed(u.contentRevision) &&
        u.logicalDocumentId.contains(ContentRevision.hex(u.contentRevision))
      ) out += "logicalDocumentId must not contain the content revision"
    }
    out.result()
  }

  /** A deterministic JSON text of every field, used for the run input digest. Never throws. */
  private[embedding] def canonicalJson(u: EmbeddingWorkUnit): String = {
    def s(v: String): ujson.Value = if (v == null) ujson.Null else ujson.Str(v)
    def ids[A](v: Vector[A])(f: A => String): ujson.Value =
      if (v == null) ujson.Null
      else ujson.Arr.from(v.map(a => if (a == null) ujson.Null else ujson.Str(f(a))))
    val o = ujson.Obj(
      "logicalIndex" -> (if (u.logicalIndex == null) ujson.Null
                         else ujson.Str(u.logicalIndex.name)),
      "logicalDocumentId" -> s(u.logicalDocumentId),
      "chunkOrdinal" -> u.chunkOrdinal,
      "documentType" -> s(u.documentType),
      "researcherIds" -> ids(u.researcherIds)(_.value),
      "communityIds" -> ids(u.communityIds)(identity),
      "workIds" -> ids(u.workIds)(_.value),
      "timeWindow" -> (u.timeWindow match {
        case null                 => ujson.Null
        case Some(w) if w != null => ujson.Arr(w.startYear, w.endYear)
        case _                    => ujson.Null
      }),
      "topicIds" -> ids(u.topicIds)(_.value),
      "institutionIds" -> ids(u.institutionIds)(_.value),
      "provenance" -> (if (u.provenance == null) ujson.Null
                       else ujson.Str(Provenance.write(u.provenance))),
      "sourcePointer" -> s(u.sourcePointer),
      "renderPolicyVersion" -> s(u.renderPolicyVersion),
      "chunkPolicyVersion" -> s(u.chunkPolicyVersion),
      "text" -> s(u.text),
      "contentRevision" -> s(u.contentRevision)
    )
    ujson.write(o)
  }
}

/** Raised when a persisted local file cannot be read back as written. */
final class LocalStateCorrupt(message: String) extends RuntimeException(message)
