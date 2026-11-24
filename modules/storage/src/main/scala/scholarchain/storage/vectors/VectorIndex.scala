package scholarchain.storage.vectors

import scholarchain.config.VectorIndexes
import scholarchain.domain.Text
import scholarchain.domain.Utf8

/** Documented S3 Vectors limits, every one from record 003 (captured 2026-11-12). "KB" and "MiB"
  * are taken as 1024 and 1024 * 1024 bytes; that reading is an assumption.
  */
object VectorLimits {
  val MinDimension = 1
  val MaxDimension = 4096
  val MaxMetadataBytes: Long = 40L * 1024L
  val MaxMetadataKeys = 50
  val MaxFilterableMetadataBytes: Long = 2L * 1024L
  val MaxNonFilterableKeys = 10
  val MaxNonFilterableKeyLength = 63
  val MaxPutVectors = 500
  val MaxGetVectors = 100
  val MaxRequestBytes: Long = 20L * 1024L * 1024L
  val MaxTopK = 10000
  val MaxFilterConstraintsEnhanced = 100
  val MinKeyLength = 1
  val MaxKeyLength = 1024
  val MinIndexNameLength = 3
  val MaxIndexNameLength = 63
  val DataType = "float32"
}

/** `distanceMetric` values from record 003. */
enum DistanceMetric(val wire: String) {
  case Cosine extends DistanceMetric("cosine")
  case Euclidean extends DistanceMetric("euclidean")
}

/** The index behavior of a vector bucket (record 003): buckets created on or after 2026-09-30 have
  * ENHANCED indexes (pre-filtering, `$startsWith`); older buckets have CLASSIC indexes, where a
  * filtered query may return fewer than top K. The mode of the future bucket is not known, so the
  * caller DECLARES it and `$startsWith` is accepted only on an ENHANCED declaration.
  */
enum IndexMode(val wire: String) {
  case Classic extends IndexMode("CLASSIC")
  case Enhanced extends IndexMode("ENHANCED")
}

/** The five required logical indexes. `subjectArity` is the number of IDs in the logical document
  * key (see [[VectorKeys]]).
  */
enum VectorIndexKind(val logicalName: String, val documentType: String, val subjectArity: Int) {
  case ResearcherProfile extends VectorIndexKind("researcher-profile-v1", "researcher-profile", 1)
  case CollaborationCommunity
      extends VectorIndexKind("collaboration-community-v1", "collaboration-community", 1)
  case PaperAbstract extends VectorIndexKind("paper-abstract-v1", "paper-abstract", 1)
  case CollaborationPath extends VectorIndexKind("collaboration-path-v1", "collaboration-path", 2)
  case TopicInstitutionSummary
      extends VectorIndexKind("topic-institution-summary-v1", "topic-institution-summary", 1)
}

/** The service-shaped part of an index: what CreateIndex takes (record 003). */
final case class IndexDefinition(
    indexName: String,
    dataType: String,
    dimension: Int,
    distanceMetric: DistanceMetric,
    nonFilterableMetadataKeys: Vector[String]
)

object IndexDefinition {

  /** Every way the definition breaks a record-003 rule, plus a storage-local name check (lowercase
    * ASCII letters, digits, `-` and `.`), which does not restate the service's naming rules.
    */
  def problems(d: IndexDefinition): Vector[String] = {
    val n = d.indexName
    Vector(
      Option.when(
        n == null || n.length < VectorLimits.MinIndexNameLength ||
          n.length > VectorLimits.MaxIndexNameLength
      )(
        "indexName must be " + VectorLimits.MinIndexNameLength + " to " +
          VectorLimits.MaxIndexNameLength + " characters"
      ),
      Option.when(
        n != null && !n.forall(c =>
          (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '.'
        )
      )(
        "indexName may use only lowercase ASCII letters, digits, '-' and '.' (storage-local check)"
      ),
      Option.when(d.dataType != VectorLimits.DataType)("dataType must be float32"),
      Option.when(
        d.dimension < VectorLimits.MinDimension || d.dimension > VectorLimits.MaxDimension
      )("dimension must be " + VectorLimits.MinDimension + " to " + VectorLimits.MaxDimension),
      Option.when(d.nonFilterableMetadataKeys.size > VectorLimits.MaxNonFilterableKeys)(
        "at most " + VectorLimits.MaxNonFilterableKeys + " non-filterable metadata keys"
      ),
      Option.when(
        d.nonFilterableMetadataKeys.exists(k =>
          k.isEmpty || k.length > VectorLimits.MaxNonFilterableKeyLength
        )
      )(
        "a non-filterable key name must be 1 to " + VectorLimits.MaxNonFilterableKeyLength +
          " characters"
      ),
      Option.when(
        d.nonFilterableMetadataKeys.distinct.size != d.nonFilterableMetadataKeys.size
      )("non-filterable keys must be distinct")
    ).flatten
  }
}

/** The embedding model and configuration revision an index is pinned to. Vectors of another model
  * or configuration never enter the index: the migration path is a rebuild into a new index version
  * (for example `researcher-profile-v2`).
  */
final case class EmbeddingPin(model: String, configRevision: String) {
  def problems: Vector[String] =
    Vector(
      Option.when(model == null || !Text.isToken(model))("embedding model must be a token"),
      Option.when(configRevision == null || !Text.isVersionLabel(configRevision))(
        "embedding configuration revision must be a version label"
      )
    ).flatten
}

/** One index as this module uses it: logical kind, service definition, model pin and the declared
  * index mode.
  */
final case class VectorIndexSpec(
    kind: VectorIndexKind,
    definition: IndexDefinition,
    embedding: EmbeddingPin,
    mode: IndexMode
) {
  def indexName: String = definition.indexName

  def problems: Vector[String] =
    IndexDefinition.problems(definition) ++ embedding.problems ++
      Option
        .when(definition.nonFilterableMetadataKeys != MetadataSchema.NonFilterableKeys)(
          "non-filterable keys must be exactly " + MetadataSchema.NonFilterableKeys.mkString(", ")
        )
        .toVector
}

/** Per-index parameters the caller supplies. Core `VectorIndexes` names the five indexes but has no
  * dimension, distance or model fields, so these are storage-local until domain-engineer extends
  * the shared contract.
  */
final case class IndexParameters(
    dimension: Int,
    distanceMetric: DistanceMetric,
    embedding: EmbeddingPin,
    mode: IndexMode
)

object VectorIndexCatalog {

  /** Index names come from the published core `VectorIndexes`; nothing is named in source. */
  def fromCore(
      indexes: VectorIndexes,
      parameters: Map[VectorIndexKind, IndexParameters]
  ): Either[Vector[String], Map[VectorIndexKind, VectorIndexSpec]] = {
    val names = Map(
      VectorIndexKind.ResearcherProfile -> indexes.researchers,
      VectorIndexKind.CollaborationCommunity -> indexes.communities,
      VectorIndexKind.PaperAbstract -> indexes.abstracts,
      VectorIndexKind.CollaborationPath -> indexes.paths,
      VectorIndexKind.TopicInstitutionSummary -> indexes.topicInstitutions
    )
    val built = VectorIndexKind.values.toVector.map { kind =>
      parameters.get(kind) match {
        case None    => Left(Vector(kind.logicalName + ": no index parameters"))
        case Some(p) =>
          val spec = VectorIndexSpec(
            kind,
            IndexDefinition(
              names(kind),
              VectorLimits.DataType,
              p.dimension,
              p.distanceMetric,
              MetadataSchema.NonFilterableKeys
            ),
            p.embedding,
            p.mode
          )
          if (spec.problems.isEmpty) Right(kind -> spec)
          else Left(spec.problems.map(kind.logicalName + ": " + _))
      }
    }
    val errors = built.collect { case Left(e) => e }.flatten
    val distinct =
      if (names.values.toVector.distinct.size != names.size)
        Vector("two logical indexes share one index name")
      else Vector.empty
    if (errors.nonEmpty || distinct.nonEmpty) Left(errors ++ distinct)
    else Right(built.collect { case Right(p) => p }.toMap)
  }
}

private[vectors] object Bytes {
  def utf8(s: String): Long = Utf8.encode(s).length.toLong
}
