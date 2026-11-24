package scholarchain.storage.embedding

// LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7
// vector/object/RunLedger ports are NOT YET PUBLISHED.
//
// P8-L2 PB1 (metadata-only update): the comparison digest and the create-only metadata record.
// P8-L2 continuation (order P8-S11): the field classes and the source-document comparison of the
// carried-metadata reconciliation. Order P8-S12 (record 023 s2): the provenance version fields
// join the source-document producer claim.

import java.nio.charset.StandardCharsets

import scholarchain.domain.{IdHash, Provenance}

/** The metadata and provenance a live entry serves in place of its vector file's own, written by a
  * metadata-only update (PB1). A vector file is written once and never replaced, so new non-key
  * metadata for the same vector key, content revision and fingerprint is recorded here, under
  * `indexes/<logical index>/generations/<fingerprint ID>/metadata/<64 hex>.json`, and the live
  * entry references it by `MetadataRecord.refOf` (the SHA-256 of the record's exact bytes). A
  * record is written once and never replaced.
  */
final case class MetadataRecord(
    vectorKey: String,
    chunk: LogicalChunk,
    contentRevision: String,
    fingerprintId: String,
    metadata: VectorMetadata,
    provenance: Provenance
)

object MetadataRecord {
  val SchemaVersion: String = "p8l2-local-metadata-record-v1"

  /** A reference is `sha256:` followed by the 64 lowercase hex characters of the record bytes. */
  val RefPrefix: String = "sha256:"

  private[embedding] def toJson(r: MetadataRecord): ujson.Obj = ujson.Obj(
    "schemaVersion" -> SchemaVersion,
    "label" -> LocalPreparation.FileLabel,
    "vectorKey" -> r.vectorKey,
    "logicalIndex" -> r.chunk.logicalIndex.name,
    "logicalDocumentId" -> r.chunk.logicalDocumentId,
    "chunkOrdinal" -> r.chunk.ordinal,
    "contentRevision" -> r.contentRevision,
    "fingerprintId" -> r.fingerprintId,
    "metadata" -> r.metadata.toJson,
    "provenance" -> ujson.read(Provenance.write(r.provenance))
  )

  /** The exact bytes a record is stored as (compact JSON, UTF-8). */
  def bytes(r: MetadataRecord): Array[Byte] =
    ujson.write(toJson(r)).getBytes(StandardCharsets.UTF_8)

  /** The reference of a record: `sha256:<hex>` of its exact bytes. */
  def refOf(r: MetadataRecord): String = refOfBytes(bytes(r))

  private[embedding] def refOfBytes(b: Array[Byte]): String =
    RefPrefix + IdHash.hex(IdHash.sha256(b))

  /** The 64 hex characters of a well-formed reference, or why it is malformed. */
  def hexOf(ref: String): Either[String, String] =
    if (ref == null || !ref.startsWith(RefPrefix)) Left("not a metadata record reference")
    else {
      val hex = ref.substring(RefPrefix.length)
      if (hex.length == 64 && hex.forall(c => (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')))
        Right(hex)
      else Left("malformed metadata record reference")
    }

  private[embedding] def fromJson(v: ujson.Value): MetadataRecord = {
    if (LocalFiles.str(v, "schemaVersion") != SchemaVersion)
      throw new LocalStateCorrupt("unknown metadata record schema")
    val provenance = Provenance.read(ujson.write(v("provenance"))) match {
      case Right(p) => p
      case Left(e)  => throw new LocalStateCorrupt("bad provenance in a metadata record: " + e)
    }
    MetadataRecord(
      LocalFiles.str(v, "vectorKey"),
      LogicalChunk(
        LogicalIndex
          .fromName(LocalFiles.str(v, "logicalIndex"))
          .getOrElse(throw new LocalStateCorrupt("unknown logical index in a metadata record")),
        LocalFiles.str(v, "logicalDocumentId"),
        LocalFiles.int(v, "chunkOrdinal")
      ),
      LocalFiles.str(v, "contentRevision"),
      LocalFiles.str(v, "fingerprintId"),
      VectorMetadata.fromJson(v("metadata")),
      provenance
    )
  }
}

/** The PB1 comparison of a unit's metadata and provenance with a chunk's effective ones.
  *
  * The digest covers every metadata key except `runId` and every provenance field except `runId`.
  * Both run IDs name a writing or producing run, not content, so a change of a run ID alone is
  * never a metadata-only update. With the vector key, the content revision and the fingerprint ID
  * equal (the precondition of the comparison), the remaining differences can only come from the
  * non-key unit fields `sourcePointer`, `provenance` (through the metadata key `sourceDatasets` and
  * the stored provenance), `researcherIds`, `communityIds`, `workIds`, `topicIds`, `institutionIds`
  * and `timeWindow` (`startYear`, `endYear`): every other metadata key is fixed by the key, the
  * revision, the fingerprint or the policy versions, which must equal the fingerprint's.
  *
  * Encoding: `sha256:<hex>` over core `IdHash.preimage("scholarchain.p8l2.metadata-comparison",
  * "v1", fields)`, where the fields are the compact canonical metadata JSON without `runId` and the
  * compact core provenance JSON without `runId`.
  */
object MetadataComparison {
  val Tag: String = "scholarchain.p8l2.metadata-comparison"

  /** The metadata key and the provenance field excluded from the comparison. */
  val ExcludedRunIdKey: String = "runId"

  def digest(metadata: VectorMetadata, provenance: Provenance): String = {
    val m = ujson.write(VectorMetadata(metadata.values - ExcludedRunIdKey).toJson)
    val p = ujson.read(Provenance.write(provenance)) match {
      case o: ujson.Obj =>
        ujson.write(ujson.Obj.from(o.value.iterator.filterNot(_._1 == ExcludedRunIdKey)))
      case other => ujson.write(other)
    }
    "sha256:" + IdHash.hex(IdHash.sha256(IdHash.preimage(Tag, "v1", Vector(m, p))))
  }

  /** `IdHash.preimage` tag of the source-document comparison (carried-metadata reconciliation). */
  val SourceDocumentTag: String = "scholarchain.p8l2.source-document-comparison"

  /** The comparison of a carried chunk's source-document fields between two generations (P8-L2
    * continuation, record 016 s3; record 023 s2): `sha256:<hex>` over core
    * `IdHash.preimage(SourceDocumentTag, "v2", fields)`, where the fields are the compact canonical
    * JSON of the metadata restricted to `MetadataFieldClasses.SourceDocumentKeys` (an absent key is
    * absent), then the provenance `producer`, the compact core JSON of `sources`, and
    * `sourcesPointer`, `policyVersion`, `modelVersion` and `promptVersion` (each `none` when
    * absent, `some:` followed by the value otherwise). It covers the source-document class except
    * the provenance `runId`, which names the producing run and is never compared; no identity,
    * model-specific or run/audit field enters it, so two generations of one chunk compare equal
    * exactly when their compared source-document fields are equal, whatever their models and
    * writing runs.
    *
    * Version label `v2` (order P8-S12): `v1` (order P8-S11) left out the three provenance versions.
    * The digest is computed for one comparison and never stored.
    */
  def sourceDocumentDigest(metadata: VectorMetadata, provenance: Provenance): String = {
    val m = ujson.write(
      VectorMetadata(
        metadata.values.filter { case (k, _) => MetadataFieldClasses.SourceDocumentKeys(k) }
      ).toJson
    )
    val sources = ujson.read(Provenance.write(provenance)) match {
      case o: ujson.Obj => ujson.write(o.value.getOrElse("sources", ujson.Null))
      case other        => ujson.write(other)
    }
    def opt(o: Option[String]): String = o.fold("none")("some:" + _)
    val fields = Vector(
      m,
      provenance.producer,
      sources,
      opt(provenance.sourcesPointer),
      opt(provenance.policyVersion),
      opt(provenance.modelVersion),
      opt(provenance.promptVersion)
    )
    "sha256:" + IdHash.hex(IdHash.sha256(IdHash.preimage(SourceDocumentTag, "v2", fields)))
  }
}

/** The classes of the locally mutable vector fields (P8-L2 continuation, record 016 s2, as
  * confirmed by order P8-S11; provenance classes superseded by record 023 s2, order P8-S12). The
  * metadata classes partition the keys of `VectorMetadataSchema.fields`; the provenance classes
  * partition the fields of core `Provenance`.
  *
  *   - Identity: bound by the `chk1` vector key and the content revision; equal in every generation
  *     that holds the key. Authority: the key itself (PB5 compares keys). Provenance `textHash`,
  *     when present, is the content revision (unit validation).
  *   - Source-document: model-independent facts about the rendered document, mutable without a text
  *     change. Authority: the index's served (selected) values; see `EmbeddingIngestion`. In
  *     provenance this is one producer claim: `producer`, `sources`, `sourcesPointer`, `runId`,
  *     `policyVersion`, `modelVersion` and `promptVersion` (core `Provenance`: a producer, its run
  *     and its transformation versions). The claim is served whole from one record and never
  *     assembled from two. Its versions are compared (a difference on a carried chunk blocks the
  *     switch); its `runId` is never compared.
  *   - Model-specific configuration (metadata only): fixed by the generation's fingerprint
  *     (`modelId`, `modelVersion`, `fingerprintId`, and the policy versions, which must equal the
  *     fingerprint's). Authority: the generation's own record; never taken from another generation.
  *   - Run/audit (metadata only): which run wrote a record. Never compared, never authoritative.
  */
object MetadataFieldClasses {
  val IdentityKeys: Set[String] = Set(
    "logicalIndex",
    "documentType",
    "logicalDocumentId",
    "chunkOrdinal",
    "contentRevision",
    "textPointer"
  )
  val SourceDocumentKeys: Set[String] = Set(
    "sourcePointer",
    "sourceDatasets",
    "researcherIds",
    "communityIds",
    "workIds",
    "topicIds",
    "institutionIds",
    "startYear",
    "endYear"
  )
  val ModelSpecificKeys: Set[String] =
    Set("modelId", "modelVersion", "fingerprintId", "renderPolicyVersion", "chunkPolicyVersion")
  val RunAuditKeys: Set[String] = Set("runId")

  /** Core `Provenance` field names per class (record 023 s2). */
  val IdentityProvenance: Set[String] = Set("textHash")
  val SourceDocumentProvenance: Set[String] = Set(
    "producer",
    "sources",
    "sourcesPointer",
    "runId",
    "policyVersion",
    "modelVersion",
    "promptVersion"
  )

  /** The versions of the producer claim. A carried chunk whose versions differ between the selected
    * and the target effective records is `carried-metadata-unreconcilable` (record 023 s2 rule 1).
    */
  val ProvenanceVersionFields: Set[String] = Set("policyVersion", "modelVersion", "promptVersion")

  /** The part of the producer claim that is never compared (record 023 s2 rule 3). */
  val UncomparedProvenance: Set[String] = Set("runId")
}
