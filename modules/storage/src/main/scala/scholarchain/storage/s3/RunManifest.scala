package scholarchain.storage.s3

import scholarchain.domain.*
import scholarchain.storage.common.*

/** A reference from one artifact to an evidence object it depends on, pinned by checksum. A
  * publication is blocked while any evidence object is missing or has different bytes.
  */
final case class EvidenceRef(zone: LogicalZone, relativeKey: String, contentChecksum: String)

object EvidenceRef extends ValueCodec[EvidenceRef] {
  val typeName = "EvidenceRef"

  def create(
      zone: LogicalZone,
      relativeKey: String,
      contentChecksum: String
  ): Either[Vector[ValidationError], EvidenceRef] = {
    val e = new Errors
    e.when(zone == null, "zone", "must not be null")
    PathRules.relativePathProblem(relativeKey).foreach(e.add("relativeKey", _))
    e.textHash("contentChecksum", contentChecksum)
    if (e.result.isEmpty) Right(EvidenceRef(zone, relativeKey, contentChecksum)) else Left(e.result)
  }

  protected def encodeFields(v: EvidenceRef): Vector[(String, WireValue)] =
    Vector(
      "zone" -> Enc.str(v.zone.wire),
      "relativeKey" -> Enc.str(v.relativeKey),
      "contentChecksum" -> Enc.str(v.contentChecksum)
    )

  protected def decodeFields(r: ObjReader): EvidenceRef = {
    val zone = ManifestCodecs.zone(r, "zone")
    val key = r.string("relativeKey")
    val checksum = r.string("contentChecksum")
    r.finish()
    built(r)(create(zone, key, checksum))
  }
}

private[s3] object ManifestCodecs {
  def zone(r: ObjReader, key: String): LogicalZone = {
    val wire = r.string(key)
    LogicalZone
      .parse(wire)
      .getOrElse(
        throw new DecodeFailure(Vector(ValidationError(r.at(key), "unknown zone " + wire)))
      )
  }
}

/** One artifact version as listed in a run manifest. */
final case class ManifestArtifact(
    zone: LogicalZone,
    artifactName: String,
    schemaRevision: String,
    fileName: String,
    relativeKey: String,
    contentChecksum: String,
    byteLength: Long,
    recordCount: Long,
    sourceRefs: Vector[String],
    evidenceRefs: Vector[EvidenceRef]
) {
  def artifactId: Either[Vector[String], ArtifactId] = ArtifactId.create(zone, artifactName)
}

object ManifestArtifact extends ValueCodec[ManifestArtifact] {
  val typeName = "ManifestArtifact"

  def create(
      zone: LogicalZone,
      artifactName: String,
      schemaRevision: String,
      fileName: String,
      relativeKey: String,
      contentChecksum: String,
      byteLength: Long,
      recordCount: Long,
      sourceRefs: Vector[String],
      evidenceRefs: Vector[EvidenceRef]
  ): Either[Vector[ValidationError], ManifestArtifact] = {
    val e = new Errors
    e.when(zone == null, "zone", "must not be null")
    PathRules.relativePathProblem(artifactName).foreach(e.add("artifactName", _))
    e.versionLabel("schemaRevision", schemaRevision)
    PathRules.segmentProblem(fileName).foreach(e.add("fileName", _))
    PathRules.relativePathProblem(relativeKey).foreach(e.add("relativeKey", _))
    e.textHash("contentChecksum", contentChecksum)
    e.count("byteLength", byteLength)
    e.count("recordCount", recordCount)
    e.tokens("sourceRefs", sourceRefs)
    e.distinct("sourceRefs", sourceRefs)
    e.when(evidenceRefs == null, "evidenceRefs", "must not be null")
    e.distinct("evidenceRefs", evidenceRefs)
    if (e.result.isEmpty)
      Right(
        ManifestArtifact(
          zone,
          artifactName,
          schemaRevision,
          fileName,
          relativeKey,
          contentChecksum,
          byteLength,
          recordCount,
          sourceRefs,
          evidenceRefs
        )
      )
    else Left(e.result)
  }

  protected def encodeFields(v: ManifestArtifact): Vector[(String, WireValue)] =
    Vector(
      "zone" -> Enc.str(v.zone.wire),
      "artifactName" -> Enc.str(v.artifactName),
      "schemaRevision" -> Enc.str(v.schemaRevision),
      "fileName" -> Enc.str(v.fileName),
      "relativeKey" -> Enc.str(v.relativeKey),
      "contentChecksum" -> Enc.str(v.contentChecksum),
      "byteLength" -> Enc.long(v.byteLength),
      "recordCount" -> Enc.long(v.recordCount),
      "sourceRefs" -> Enc.strings(v.sourceRefs),
      "evidenceRefs" -> Enc.array(v.evidenceRefs)(x => EvidenceRef.toWire(x))
    )

  protected def decodeFields(r: ObjReader): ManifestArtifact = {
    val zone = ManifestCodecs.zone(r, "zone")
    val name = r.string("artifactName")
    val schema = r.string("schemaRevision")
    val file = r.string("fileName")
    val key = r.string("relativeKey")
    val checksum = r.string("contentChecksum")
    val bytes = r.long("byteLength")
    val records = r.long("recordCount")
    val sources = r.stringVector("sourceRefs")
    val evidence = r.recordVector("evidenceRefs", EvidenceRef)
    r.finish()
    built(r)(create(zone, name, schema, file, key, checksum, bytes, records, sources, evidence))
  }
}

/** The manifest of one run: what was published, under which revisions, with which checksums. It is
  * written after every artifact validated and before the completion pointer.
  */
final case class RunManifest(
    runId: RunId,
    snapshot: String,
    schemaRevision: String,
    policyRevision: String,
    window: TimeWindow,
    artifacts: Vector[ManifestArtifact]
) {

  /** The manifest as stored: pretty canonical JSON. */
  def bytes: ByteContent = ByteContent.utf8(CanonicalJson.pretty(RunManifest.toWire(this)))

  def find(id: ArtifactId): Option[ManifestArtifact] =
    artifacts.find(a => a.zone == id.zone && a.artifactName == id.name)
}

object RunManifest extends WireCodec[RunManifest] {
  val typeName = "RunManifest"
  val schemaVersion = "storage-run-manifest-v1"

  def create(
      runId: RunId,
      snapshot: String,
      schemaRevision: String,
      policyRevision: String,
      window: TimeWindow,
      artifacts: Vector[ManifestArtifact]
  ): Either[Vector[ValidationError], RunManifest] = {
    val e = new Errors
    e.when(runId == null, "runId", "must not be null")
    e.token("snapshot", snapshot)
    e.versionLabel("schemaRevision", schemaRevision)
    e.versionLabel("policyRevision", policyRevision)
    e.when(window == null, "window", "must not be null")
    e.nonEmpty("artifacts", artifacts)
    if (e.result.isEmpty) {
      val ids = artifacts.map(a => (a.zone, a.artifactName))
      e.when(ids.distinct.size != ids.size, "artifacts", "must not list one artifact twice")
      artifacts.zipWithIndex.foreach { case (a, i) =>
        ArtifactId.create(a.zone, a.artifactName).foreach { id =>
          val expected = ArtifactKeys.artifactRelativeKey(id, a.schemaRevision, runId, a.fileName)
          e.when(
            a.relativeKey != expected,
            "artifacts[" + i + "].relativeKey",
            "must be " + expected
          )
        }
      }
    }
    if (e.result.isEmpty)
      Right(RunManifest(runId, snapshot, schemaRevision, policyRevision, window, artifacts))
    else Left(e.result)
  }

  protected def encodeFields(v: RunManifest): Vector[(String, WireValue)] =
    Vector(
      "runId" -> Enc.str(v.runId.value),
      "snapshot" -> Enc.str(v.snapshot),
      "schemaRevision" -> Enc.str(v.schemaRevision),
      "policyRevision" -> Enc.str(v.policyRevision),
      "window" -> TimeWindow.toWire(v.window),
      "artifacts" -> Enc.array(v.artifacts)(a => ManifestArtifact.toWire(a))
    )

  protected def decodeFields(r: ObjReader): RunManifest = {
    val runId = r.id("runId", RunId)
    val snapshot = r.string("snapshot")
    val schema = r.string("schemaRevision")
    val policy = r.string("policyRevision")
    val window = r.record("window", TimeWindow)
    val artifacts = r.recordVector("artifacts", ManifestArtifact)
    r.finish()
    built(r)(create(runId, snapshot, schema, policy, window, artifacts))
  }
}

/** The completion pointer of one run, written last. Its presence is the only signal that a run is
  * consumable, and it pins the manifest by checksum.
  */
final case class CompletionPointer(
    runId: RunId,
    manifestRelativeKey: String,
    manifestChecksum: String,
    artifactCount: Long
) {
  def bytes: ByteContent = ByteContent.utf8(CanonicalJson.pretty(CompletionPointer.toWire(this)))
}

object CompletionPointer extends WireCodec[CompletionPointer] {
  val typeName = "CompletionPointer"
  val schemaVersion = "storage-completion-pointer-v1"

  def create(
      runId: RunId,
      manifestRelativeKey: String,
      manifestChecksum: String,
      artifactCount: Long
  ): Either[Vector[ValidationError], CompletionPointer] = {
    val e = new Errors
    e.when(runId == null, "runId", "must not be null")
    if (runId != null)
      e.when(
        manifestRelativeKey != ArtifactKeys.manifestRelativeKey(runId),
        "manifestRelativeKey",
        "must be " + ArtifactKeys.manifestRelativeKey(runId)
      )
    e.textHash("manifestChecksum", manifestChecksum)
    e.count("artifactCount", artifactCount)
    e.when(artifactCount < 1, "artifactCount", "must be at least 1")
    if (e.result.isEmpty)
      Right(CompletionPointer(runId, manifestRelativeKey, manifestChecksum, artifactCount))
    else Left(e.result)
  }

  protected def encodeFields(v: CompletionPointer): Vector[(String, WireValue)] =
    Vector(
      "runId" -> Enc.str(v.runId.value),
      "manifestRelativeKey" -> Enc.str(v.manifestRelativeKey),
      "manifestChecksum" -> Enc.str(v.manifestChecksum),
      "artifactCount" -> Enc.long(v.artifactCount)
    )

  protected def decodeFields(r: ObjReader): CompletionPointer = {
    val runId = r.id("runId", RunId)
    val key = r.string("manifestRelativeKey")
    val checksum = r.string("manifestChecksum")
    val count = r.long("artifactCount")
    r.finish()
    built(r)(create(runId, key, checksum, count))
  }
}
