package scholarchain.storage.vectors

import scholarchain.domain.*
import scholarchain.domain.WireValue.*
import scholarchain.storage.common.*
import scholarchain.storage.s3.*

/** The generation an index serves: `{logicalIndex, fingerprintId}`.
  *
  * PROVISIONAL local representation (WO-7C-4, E5). It mirrors the Phase 8 local seam
  * `GenerationId(logicalIndex, fingerprintId)` as reference data only; storage does not depend on
  * that branch, does not recompute the fingerprint, and checks only its syntax. Pending the shared
  * contract.
  */
final case class GenerationRef(logicalIndex: String, fingerprintId: String)

/** What a release declares about one physical index besides its plan: the generation it serves and
  * the embedding-model fingerprint, kept as two separate fields (E5). Both are opaque
  * `efp1-<64 hex>` values here.
  */
final case class BindingDeclaration(generation: GenerationRef, modelFingerprint: String)

/** One physical index's binding, schema `storage-vector-index-binding-v2` (WO-7C-4).
  *
  * The binding is produced and published outside storage (P12 provisions the index, P13 packages
  * and P14 publishes the binding); storage only reads and checks it. Its object location names the
  * bucket and the index, so two physical indexes (V0, V1) never share one binding object, whatever
  * their fingerprints.
  */
final case class IndexBindingV2(
    releaseId: String,
    logicalIndex: String,
    bucket: String,
    indexName: String,
    dataType: String,
    dimension: Int,
    distanceMetric: DistanceMetric,
    nonFilterableMetadataKeys: Vector[String],
    metadataSchema: String,
    embeddingModel: String,
    embeddingConfigRevision: String,
    generation: GenerationRef,
    modelFingerprint: String,
    declaredMode: IndexMode
) {

  def definition: IndexDefinition =
    IndexDefinition(indexName, dataType, dimension, distanceMetric, nonFilterableMetadataKeys)

  def wire: WireValue =
    Enc.obj(
      "schemaVersion" -> Enc.str(IndexBinding.SchemaVersion),
      "releaseId" -> Enc.str(releaseId),
      "logicalIndex" -> Enc.str(logicalIndex),
      "bucket" -> Enc.str(bucket),
      "indexName" -> Enc.str(indexName),
      "dataType" -> Enc.str(dataType),
      "dimension" -> Enc.int(dimension),
      "distanceMetric" -> Enc.str(distanceMetric.wire),
      "nonFilterableMetadataKeys" -> Enc.strings(nonFilterableMetadataKeys),
      "metadataSchema" -> Enc.str(metadataSchema),
      "embeddingModel" -> Enc.str(embeddingModel),
      "embeddingConfigRevision" -> Enc.str(embeddingConfigRevision),
      "generation" -> Enc.obj(
        "logicalIndex" -> Enc.str(generation.logicalIndex),
        "fingerprintId" -> Enc.str(generation.fingerprintId)
      ),
      "modelFingerprint" -> Enc.str(modelFingerprint),
      "declaredMode" -> Enc.str(declaredMode.wire)
    )

  /** The canonical bytes: pretty canonical JSON (sorted keys, two-space indent, one final LF). */
  def bytes: ByteContent = ByteContent.utf8(CanonicalJson.pretty(wire))
}

/** The binding v2 codec, its validating reader and its object location. */
object IndexBinding {

  val SchemaVersion = "storage-vector-index-binding-v2"
  val LegacySchemaVersion = "storage-vector-index-binding-v1"
  val FingerprintPrefix = "efp1-"

  private val Fields: Set[String] = Set(
    "schemaVersion",
    "releaseId",
    "logicalIndex",
    "bucket",
    "indexName",
    "dataType",
    "dimension",
    "distanceMetric",
    "nonFilterableMetadataKeys",
    "metadataSchema",
    "embeddingModel",
    "embeddingConfigRevision",
    "generation",
    "modelFingerprint",
    "declaredMode"
  )

  /** The binding object's key in the semantic-context zone: bucket and index, so V0 and V1 differ.
    */
  def relativeKey(bucket: String, indexName: String): String =
    "vector-index-bindings/v2/bucket=" + bucket + "/index=" + indexName + "/binding.json"

  def ref(zones: ZoneMap, bucket: String, indexName: String): ObjectRef =
    ArtifactKeys.ref(zones, LogicalZone.SemanticContext, relativeKey(bucket, indexName))

  /** The storage-local name grammar for `releaseId` and `bucket` (the lock-component grammar): 1 to
    * 63 characters, a lowercase ASCII letter or digit first, then lowercase letters, digits, `.`,
    * `_` or `-`.
    */
  def nameProblem(field: String, value: String): Option[String] = {
    def lead(c: Char) = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
    def rest(c: Char) = lead(c) || c == '.' || c == '_' || c == '-'
    if (value == null || value.isEmpty || value.length > 63)
      Some(field + " must be 1 to 63 characters")
    else if (!lead(value.charAt(0)) || !value.forall(rest))
      Some(field + " '" + value + "' must use lowercase letters, digits, '.', '_' or '-'")
    else None
  }

  /** Syntax only: `efp1-` then 64 lowercase hex characters. The value is never recomputed. */
  def fingerprintProblem(field: String, value: String): Option[String] =
    Option.when(
      value == null || !value.startsWith(FingerprintPrefix) ||
        value.length != FingerprintPrefix.length + 64 ||
        !value
          .drop(FingerprintPrefix.length)
          .forall(c => (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))
    )(field + " must be " + FingerprintPrefix + " followed by 64 lowercase hex characters")

  /** The binding a release expects for one planned index. */
  def expected(
      spec: VectorIndexSpec,
      bucket: String,
      releaseId: String,
      declaration: BindingDeclaration
  ): IndexBindingV2 = {
    val d = spec.definition
    IndexBindingV2(
      releaseId,
      spec.kind.logicalName,
      bucket,
      d.indexName,
      d.dataType,
      d.dimension,
      d.distanceMetric,
      d.nonFilterableMetadataKeys,
      MetadataSchema.Version,
      spec.embedding.model,
      spec.embedding.configRevision,
      declaration.generation,
      declaration.modelFingerprint,
      spec.mode
    )
  }

  /** Every way a binding breaks this schema. */
  def problems(b: IndexBindingV2): Vector[String] =
    Vector(
      nameProblem("releaseId", b.releaseId),
      Option.when(!VectorIndexKind.values.exists(_.logicalName == b.logicalIndex))(
        "logicalIndex " + b.logicalIndex + " is not a known logical index"
      ),
      nameProblem("bucket", b.bucket),
      Option.when(b.nonFilterableMetadataKeys != MetadataSchema.NonFilterableKeys)(
        "nonFilterableMetadataKeys must be exactly " + MetadataSchema.NonFilterableKeys.mkString(
          ", "
        )
      ),
      Option.when(b.metadataSchema != MetadataSchema.Version)(
        "metadataSchema must be " + MetadataSchema.Version
      ),
      Option.when(b.generation.logicalIndex != b.logicalIndex)(
        "generation.logicalIndex must equal logicalIndex"
      ),
      fingerprintProblem("generation.fingerprintId", b.generation.fingerprintId),
      fingerprintProblem("modelFingerprint", b.modelFingerprint)
    ).flatten ++ IndexDefinition.problems(b.definition) ++
      EmbeddingPin(b.embeddingModel, b.embeddingConfigRevision).problems

  /** Field-level differences between a stored binding and the expected one. */
  def differences(stored: IndexBindingV2, expected: IndexBindingV2): Vector[String] = {
    def diff(name: String, a: Any, b: Any) =
      Option.when(a != b)(name + " is " + a + ", expected " + b)
    Vector(
      diff("releaseId", stored.releaseId, expected.releaseId),
      diff("logicalIndex", stored.logicalIndex, expected.logicalIndex),
      diff("bucket", stored.bucket, expected.bucket),
      diff("indexName", stored.indexName, expected.indexName),
      diff("definition", stored.definition, expected.definition),
      diff("metadataSchema", stored.metadataSchema, expected.metadataSchema),
      diff("embeddingModel", stored.embeddingModel, expected.embeddingModel),
      diff(
        "embeddingConfigRevision",
        stored.embeddingConfigRevision,
        expected.embeddingConfigRevision
      ),
      diff("generation", stored.generation, expected.generation),
      diff("modelFingerprint", stored.modelFingerprint, expected.modelFingerprint),
      diff("declaredMode", stored.declaredMode, expected.declaredMode)
    ).flatten
  }

  private def str(fields: Map[String, WireValue], key: String): Either[String, String] =
    fields.get(key) match {
      case Some(WString(s)) => Right(s)
      case other            => Left(key + " must be a string, got " + other)
    }

  /** Reads binding bytes strictly: UTF-8 JSON, the v2 schema, exactly the v2 fields, every field
    * valid, and bytes equal to the canonical rendering. A v1 binding and any unknown bytes are
    * refused: neither may serve a release. It is [[decode]] followed by the canonical-bytes rule.
    */
  def parse(content: ByteContent): Either[Vector[String], IndexBindingV2] =
    decode(content).flatMap { b =>
      if (b.bytes != content)
        Left(Vector("binding bytes are not the canonical rendering of their content"))
      else Right(b)
    }

  /** The shared decoder (WO-7C-5): every rule of [[parse]] except the canonical-bytes rule, so key
    * order and whitespace are free. UTF-8 JSON, the v2 schema (v1 and unknown schemas refused),
    * exactly the v2 fields, and every field valid ([[problems]]). Used by [[parse]] and by the
    * render command of [[IndexBindingTool]].
    */
  def decode(content: ByteContent): Either[Vector[String], IndexBindingV2] =
    content.decodeUtf8.left
      .map(Vector(_))
      .flatMap(text => WireJson.parse(text).left.map(_.map(_.toString)))
      .flatMap {
        case WObject(pairs) =>
          val fields = pairs.toMap
          val keys = pairs.map(_._1).toSet
          fields.get("schemaVersion") match {
            case Some(WString(LegacySchemaVersion)) =>
              Left(Vector(LegacySchemaVersion + " is not accepted on the release path"))
            case Some(WString(SchemaVersion)) if keys != Fields =>
              Left(
                Vector(
                  "binding fields must be exactly " + Fields.toVector.sorted.mkString(", ") +
                    "; got " + keys.toVector.sorted.mkString(", ")
                )
              )
            case Some(WString(SchemaVersion)) =>
              val decoded: Either[String, IndexBindingV2] = for {
                release <- str(fields, "releaseId")
                logical <- str(fields, "logicalIndex")
                bucket <- str(fields, "bucket")
                index <- str(fields, "indexName")
                dataType <- str(fields, "dataType")
                dimension <- fields.get("dimension") match {
                  case Some(WNumber(t)) =>
                    t.toIntOption.toRight("dimension is not an integer: " + t)
                  case other => Left("dimension must be a number, got " + other)
                }
                metricText <- str(fields, "distanceMetric")
                metric <- DistanceMetric.values
                  .find(_.wire == metricText)
                  .toRight("unknown distanceMetric " + metricText)
                keysList <- fields.get("nonFilterableMetadataKeys") match {
                  case Some(WArray(vs)) =>
                    vs.foldLeft[Either[String, Vector[String]]](Right(Vector.empty)) {
                      case (acc, WString(s)) => acc.map(_ :+ s)
                      case (_, other)        => Left("nonFilterableMetadataKeys holds " + other)
                    }
                  case other => Left("nonFilterableMetadataKeys must be an array, got " + other)
                }
                schema <- str(fields, "metadataSchema")
                model <- str(fields, "embeddingModel")
                config <- str(fields, "embeddingConfigRevision")
                generation <- fields.get("generation") match {
                  case Some(WObject(g))
                      if g.map(_._1).toSet == Set("logicalIndex", "fingerprintId") =>
                    val gm = g.toMap
                    for {
                      l <- str(gm, "logicalIndex")
                      f <- str(gm, "fingerprintId")
                    } yield GenerationRef(l, f)
                  case other =>
                    Left("generation must be {logicalIndex, fingerprintId}, got " + other)
                }
                fingerprint <- str(fields, "modelFingerprint")
                modeText <- str(fields, "declaredMode")
                mode <- IndexMode.values
                  .find(_.wire == modeText)
                  .toRight("unknown declaredMode " + modeText)
              } yield IndexBindingV2(
                release,
                logical,
                bucket,
                index,
                dataType,
                dimension,
                metric,
                keysList,
                schema,
                model,
                config,
                generation,
                fingerprint,
                mode
              )
              decoded.left.map(Vector(_)).flatMap { b =>
                val ps = problems(b)
                if (ps.nonEmpty) Left(ps) else Right(b)
              }
            case other => Left(Vector("unknown binding schemaVersion " + other))
          }
        case other => Left(Vector("a binding must be a JSON object"))
      }
}
