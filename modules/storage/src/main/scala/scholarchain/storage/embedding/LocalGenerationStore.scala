package scholarchain.storage.embedding

// LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7
// vector/object/RunLedger ports are NOT YET PUBLISHED.

import java.nio.file.{Files, Path}

import scholarchain.domain.{IdHash, Provenance}

/** A physical generation: one logical index plus one fingerprint ID. */
final case class GenerationId(logicalIndex: LogicalIndex, fingerprintId: String) {
  def value: String = logicalIndex.name + "/" + fingerprintId
  override def toString: String = value
}

/** One stored vector of a generation, with its compact metadata and full provenance. */
final case class StoredVector(
    vectorKey: String,
    chunk: LogicalChunk,
    contentRevision: String,
    fingerprintId: String,
    dimension: Int,
    values: Vector[Float],
    metadata: VectorMetadata,
    provenance: Provenance
)

/** The live entry of one logical chunk: the one revision a query may return. */
final case class LiveEntry(chunk: LogicalChunk, vectorKey: String, contentRevision: String)

/** A revision taken out of the live set. Its vector file stays on disk; nothing is deleted. */
final case class RetiredEntry(
    chunk: LogicalChunk,
    vectorKey: String,
    contentRevision: String,
    replacedByKey: String,
    retiredByRunId: String
)

/** The committed live set of a generation. At most one entry per logical chunk. */
final case class LiveSet(entries: Vector[LiveEntry], retired: Vector[RetiredEntry]) {
  def byChunk: Map[LogicalChunk, LiveEntry] = entries.map(e => e.chunk -> e).toMap
}

object LiveSet {
  val empty: LiveSet = LiveSet(Vector.empty, Vector.empty)
}

final case class ValidationRecord(runId: String, passed: Boolean, problems: Vector[String])

/** The intended manifest of a generation's committed live set, recorded in `generation.json` by the
  * commit that wrote `live.json` (PB3 generation-completeness invariant): the committing run, the
  * fingerprint ID it committed under, the number of live entries, and the membership digest over
  * every (logical chunk, vector key, content revision) of the live set. `select` refuses a
  * generation whose persisted live set does not match it.
  */
final case class GenerationManifest(
    committedByRunId: String,
    fingerprintId: String,
    liveCount: Int,
    membershipDigest: String
)

object GenerationManifest {

  /** `IdHash.preimage` tag of the membership digest. */
  val DigestTag: String = "scholarchain.p8l1.generation-membership"

  /** `sha256:<64 hex>` over `IdHash.preimage(DigestTag, "v1", fields)`, where the fields are the
    * logical index name, the entry count, then per entry in logical-chunk order its logical
    * document ID, chunk ordinal (decimal), vector key and content revision. Input order never
    * changes it.
    */
  def membershipDigest(index: LogicalIndex, entries: Vector[LiveEntry]): String = {
    val fields = Vector(index.name, entries.size.toString) ++
      entries.sortBy(_.chunk).flatMap { e =>
        Vector(e.chunk.logicalDocumentId, e.chunk.ordinal.toString, e.vectorKey, e.contentRevision)
      }
    "sha256:" + IdHash.hex(IdHash.sha256(IdHash.preimage(DigestTag, "v1", fields)))
  }

  /** The manifest that a commit of `entries` to `id` by `runId` records. */
  def of(id: GenerationId, runId: String, entries: Vector[LiveEntry]): GenerationManifest =
    GenerationManifest(
      runId,
      id.fingerprintId,
      entries.size,
      membershipDigest(id.logicalIndex, entries)
    )
}

/** A generation's state. `selectable` becomes true only when a live set has passed validation and
  * been committed; a generation whose build never validated is retained with `selectable` false.
  * `select` also requires that `lastValidation`, when present, passed, and that the persisted live
  * set matches `manifest`, the intended manifest recorded by the last commit (None before the first
  * commit).
  */
final case class GenerationInfo(
    id: GenerationId,
    fingerprint: EmbeddingFingerprint,
    createdByRunId: String,
    selectable: Boolean,
    lastValidation: Option[ValidationRecord],
    manifest: Option[GenerationManifest] = None
)

final case class SelectionPointer(generationId: GenerationId, selectedByRunId: String)

/** Why a vector was not written. Every rejection is permanent. */
sealed abstract class WriteRejection(val code: String) {
  def detail: String
  override def toString: String = code + ": " + detail
}

object WriteRejection {
  final case class KeyInvalid(detail: String) extends WriteRejection("key-invalid")
  final case class FingerprintMismatch(detail: String)
      extends WriteRejection("fingerprint-mismatch")
  final case class DimensionMismatch(expected: Int, actual: Int)
      extends WriteRejection("dimension-mismatch") {
    def detail: String = "expected dimension " + expected + ", got " + actual
  }
  final case class NonFiniteValue(position: Int) extends WriteRejection("non-finite-value") {
    def detail: String = "value at position " + position + " is NaN or infinite"
  }
  final case class ZeroVector(detail: String) extends WriteRejection("zero-vector-cosine")
  final case class MetadataInvalid(detail: String) extends WriteRejection("metadata-invalid")
  final case class MetadataOversize(detail: String) extends WriteRejection("metadata-oversize")

  /** The key already holds a different chunk or text in this generation. Never overwritten. */
  final case class KeyCollision(detail: String) extends WriteRejection("key-collision")
}

sealed abstract class WriteOutcome

object WriteOutcome {
  case object Written extends WriteOutcome

  /** The identical chunk and revision is already stored at the key; nothing was written. */
  case object AlreadyPresent extends WriteOutcome
}

final case class GenerationVerification(
    generationId: GenerationId,
    liveCount: Int,
    problems: Vector[String]
) {
  def ok: Boolean = problems.isEmpty
}

/** The fake per-generation local vector index and the selection pointers.
  *
  * Layout under the state directory:
  * {{{
  * indexes/<logical index>/selected.json                          selection pointer (atomic swap)
  * indexes/<logical index>/generations/<fingerprint ID>/generation.json
  * indexes/<logical index>/generations/<fingerprint ID>/live.json committed live set
  * indexes/<logical index>/generations/<fingerprint ID>/vectors/chk1_<hex>.json
  * }}}
  * A vector file is written once and never replaced; a generation directory is never removed.
  */
final class LocalGenerationStore(stateDir: Path) {

  private val documents = new LocalDocumentStore(stateDir)

  private def indexDir(index: LogicalIndex): Path = stateDir.resolve("indexes").resolve(index.name)

  private def generationDir(id: GenerationId): Path =
    indexDir(id.logicalIndex).resolve("generations").resolve(id.fingerprintId)

  private def infoPath(id: GenerationId): Path = generationDir(id).resolve("generation.json")
  private def livePath(id: GenerationId): Path = generationDir(id).resolve("live.json")
  private def selectedPath(index: LogicalIndex): Path = indexDir(index).resolve("selected.json")

  def vectorPath(id: GenerationId, key: String): Path =
    generationDir(id).resolve("vectors").resolve(VectorKey.fileName(key))

  def exists(id: GenerationId): Boolean = Files.isRegularFile(infoPath(id))

  // ---- generation info ---------------------------------------------------------------------

  def create(
      index: LogicalIndex,
      fingerprint: EmbeddingFingerprint,
      runId: String
  ): GenerationInfo = {
    val info = GenerationInfo(GenerationId(index, fingerprint.id), fingerprint, runId, false, None)
    writeInfo(info)
    info
  }

  def info(id: GenerationId): Option[GenerationInfo] =
    LocalFiles.readJsonIfExists(infoPath(id)).map { v =>
      val o = v
      val fp = EmbeddingFingerprint.fromJson(o("fingerprint"))
      if (fp.id != id.fingerprintId)
        throw new LocalStateCorrupt("generation " + id + " holds a different fingerprint")
      GenerationInfo(
        id,
        fp,
        LocalFiles.str(o, "createdByRunId"),
        LocalFiles.bool(o, "selectable"),
        o.obj.get("lastValidation") match {
          case Some(lv: ujson.Obj) =>
            Some(
              ValidationRecord(
                LocalFiles.str(lv, "runId"),
                LocalFiles.bool(lv, "passed"),
                LocalFiles.strs(lv, "problems")
              )
            )
          case _ => None
        },
        o.obj.get("manifest") match {
          case Some(m: ujson.Obj) =>
            Some(
              GenerationManifest(
                LocalFiles.str(m, "committedByRunId"),
                LocalFiles.str(m, "fingerprintId"),
                LocalFiles.int(m, "liveCount"),
                LocalFiles.str(m, "membershipDigest")
              )
            )
          case _ => None
        }
      )
    }

  /** Every generation of `index` on disk, sorted by fingerprint ID. */
  def generations(index: LogicalIndex): Vector[GenerationInfo] =
    LocalFiles
      .subdirectories(indexDir(index).resolve("generations"))
      .flatMap(d => info(GenerationId(index, d.getFileName.toString)))

  private def writeInfo(info: GenerationInfo): Unit =
    LocalFiles.writeJson(
      infoPath(info.id),
      ujson.Obj(
        "schemaVersion" -> "p8l1-local-generation-v2",
        "label" -> LocalPreparation.FileLabel,
        "generationId" -> info.id.value,
        "logicalIndex" -> info.id.logicalIndex.name,
        "fingerprintId" -> info.id.fingerprintId,
        "fingerprint" -> EmbeddingFingerprint.toJson(info.fingerprint),
        "createdByRunId" -> info.createdByRunId,
        "selectable" -> info.selectable,
        "lastValidation" -> info.lastValidation.fold[ujson.Value](ujson.Null) { r =>
          ujson.Obj(
            "runId" -> r.runId,
            "passed" -> r.passed,
            "problems" -> ujson.Arr.from(r.problems.map(ujson.Str(_)))
          )
        },
        "manifest" -> info.manifest.fold[ujson.Value](ujson.Null) { m =>
          ujson.Obj(
            "committedByRunId" -> m.committedByRunId,
            "fingerprintId" -> m.fingerprintId,
            "liveCount" -> m.liveCount,
            "membershipDigest" -> m.membershipDigest
          )
        }
      )
    )

  // ---- selection ---------------------------------------------------------------------------

  def selected(index: LogicalIndex): Option[SelectionPointer] =
    LocalFiles.readJsonIfExists(selectedPath(index)).map { v =>
      val o = v
      SelectionPointer(
        GenerationId(index, LocalFiles.str(o, "fingerprintId")),
        LocalFiles.str(o, "selectedByRunId")
      )
    }

  /** Atomically points `id.logicalIndex` at `id`. Left, with nothing written, when the generation
    * does not exist, has never committed a validated live set (`selectable` false), or its most
    * recent validation failed (`lastValidation.passed` false). A later passing commit makes it
    * selectable again.
    *
    * Generation-completeness invariant (PB3): it is also Left, with nothing written, unless the
    * persisted contents match the intended manifest recorded by the last commit. `live.json` must
    * hold exactly the recorded membership (count and digest) under the generation's fingerprint,
    * every live vector must exist and pass validation (`validateLiveSet`), and, when `expected` is
    * given (the manifest the selecting run just committed), the recorded manifest must equal it,
    * including the committing run ID.
    */
  def select(
      id: GenerationId,
      runId: String,
      expected: Option[GenerationManifest] = None
  ): Either[String, Unit] =
    info(id) match {
      case None                     => Left("generation " + id + " does not exist")
      case Some(i) if !i.selectable => Left("generation " + id + " is not selectable")
      case Some(i) if i.lastValidation.exists(!_.passed) =>
        Left(
          "generation " + id + " is not selectable: its last validation (run " +
            i.lastValidation.map(_.runId).getOrElse("") + ") failed"
        )
      case Some(i) =>
        val problems = completenessProblems(i, expected)
        if (problems.nonEmpty)
          Left(
            LocalGenerationStore.ManifestMismatch + ": generation " + id + " is not selectable: " +
              problems.take(5).mkString("; ") +
              (if (problems.size > 5) "; and " + (problems.size - 5) + " more" else "")
          )
        else {
          LocalFiles.writeJson(
            selectedPath(id.logicalIndex),
            ujson.Obj(
              "schemaVersion" -> "p8l1-local-selection-v1",
              "label" -> LocalPreparation.FileLabel,
              "logicalIndex" -> id.logicalIndex.name,
              "generationId" -> id.value,
              "fingerprintId" -> id.fingerprintId,
              "selectedByRunId" -> runId
            )
          )
          Right(())
        }
    }

  // ---- live set ----------------------------------------------------------------------------

  def live(id: GenerationId): LiveSet =
    LocalFiles.readJsonIfExists(livePath(id)) match {
      case None    => LiveSet.empty
      case Some(v) =>
        val o = v
        def chunk(e: ujson.Value) =
          LogicalChunk(
            id.logicalIndex,
            LocalFiles.str(e, "logicalDocumentId"),
            LocalFiles.int(e, "chunkOrdinal")
          )
        LiveSet(
          o("entries").arr.toVector.map { x =>
            val e = x
            LiveEntry(
              chunk(e),
              LocalFiles.str(e, "vectorKey"),
              LocalFiles.str(e, "contentRevision")
            )
          },
          o("retired").arr.toVector.map { x =>
            val e = x
            RetiredEntry(
              chunk(e),
              LocalFiles.str(e, "vectorKey"),
              LocalFiles.str(e, "contentRevision"),
              LocalFiles.str(e, "replacedByKey"),
              LocalFiles.str(e, "retiredByRunId")
            )
          }
        )
    }

  /** Problems with the persisted contents of `i` against its intended manifest; empty means the
    * generation-completeness invariant holds. Checks: `manifestProblems`, then every live vector
    * passes `validateLiveSet` (existence, entry match, write checks, text pointer and hash).
    */
  private[embedding] def completenessProblems(
      i: GenerationInfo,
      expected: Option[GenerationManifest]
  ): Vector[String] = {
    val set = live(i.id)
    val recorded = manifestProblems(i, set, expected)
    if (recorded.nonEmpty) recorded
    else validateLiveSet(i.id, i.fingerprint, set.entries, Vector.empty)
  }

  /** Problems with `set` (the persisted live set of `i`) against the recorded manifest: a manifest
    * is recorded, it names the generation's fingerprint ID, `set` holds exactly the recorded count
    * and membership digest, and `expected` (when given) equals the recorded manifest.
    */
  private def manifestProblems(
      i: GenerationInfo,
      set: LiveSet,
      expected: Option[GenerationManifest]
  ): Vector[String] =
    i.manifest match {
      case None    => Vector("no commit manifest is recorded in generation.json")
      case Some(m) =>
        val digest = GenerationManifest.membershipDigest(i.id.logicalIndex, set.entries)
        (if (m.fingerprintId != i.id.fingerprintId)
           Vector("the manifest names fingerprint " + m.fingerprintId)
         else Vector()) ++
          (if (m.liveCount != set.entries.size || m.membershipDigest != digest)
             Vector(
               "live.json holds " + set.entries.size + " entries with membership " + digest +
                 ", but the manifest committed by run " + m.committedByRunId + " records " +
                 m.liveCount + " with " + m.membershipDigest
             )
           else Vector()) ++
          expected.filter(_ != m).toVector.map { e =>
            "the recorded manifest (run " + m.committedByRunId + ", " + m.liveCount +
              " entries, " + m.membershipDigest + ") is not the expected membership for the " +
              "switch (run " + e.committedByRunId + ", " + e.liveCount + " entries, " +
              e.membershipDigest + ")"
          }
    }

  /** True when `id` exists and its persisted `live.json` matches its recorded manifest (count,
    * membership digest and fingerprint ID; the vectors are not read).
    */
  private[embedding] def manifestHolds(id: GenerationId): Boolean =
    info(id).exists(i => manifestProblems(i, live(id), None).isEmpty)

  /** Commits a validated live set: writes it atomically, then records the intended manifest of that
    * live set and marks the generation selectable in `generation.json`. A crash between the two
    * writes leaves a `live.json` that does not match the recorded manifest, so `select` refuses the
    * generation until a later commit.
    */
  private[embedding] def commit(id: GenerationId, runId: String, set: LiveSet): Unit = {
    LocalFiles.writeJson(
      livePath(id),
      ujson.Obj(
        "schemaVersion" -> "p8l1-local-live-set-v1",
        "label" -> LocalPreparation.FileLabel,
        "generationId" -> id.value,
        "liveCount" -> set.entries.size,
        "entries" -> ujson.Arr.from(set.entries.sortBy(_.chunk).map { e =>
          ujson.Obj(
            "logicalDocumentId" -> e.chunk.logicalDocumentId,
            "chunkOrdinal" -> e.chunk.ordinal,
            "vectorKey" -> e.vectorKey,
            "contentRevision" -> e.contentRevision
          )
        }),
        "retired" -> ujson.Arr.from(set.retired.map { r =>
          ujson.Obj(
            "logicalDocumentId" -> r.chunk.logicalDocumentId,
            "chunkOrdinal" -> r.chunk.ordinal,
            "vectorKey" -> r.vectorKey,
            "contentRevision" -> r.contentRevision,
            "replacedByKey" -> r.replacedByKey,
            "retiredByRunId" -> r.retiredByRunId
          )
        })
      )
    )
    val current = info(id).getOrElse(throw new LocalStateCorrupt("missing generation " + id))
    writeInfo(
      current.copy(
        selectable = true,
        lastValidation = Some(ValidationRecord(runId, true, Vector())),
        manifest = Some(GenerationManifest.of(id, runId, set.entries))
      )
    )
  }

  /** Records a failed validation. `selectable` is left as it was: a generation that never committed
    * stays false, and one that committed earlier stays true (its committed live set is intact), but
    * `select` refuses it until a later commit passes. A selection pointer already on it is not
    * moved, so it keeps serving its last committed live set.
    */
  private[embedding] def recordValidationFailure(
      id: GenerationId,
      runId: String,
      problems: Vector[String]
  ): Unit =
    info(id).foreach { current =>
      writeInfo(current.copy(lastValidation = Some(ValidationRecord(runId, false, problems))))
    }

  // ---- vectors -----------------------------------------------------------------------------

  def readVector(id: GenerationId, key: String): Option[StoredVector] =
    LocalFiles.readJsonIfExists(vectorPath(id, key)).map { v =>
      val o = v
      val provenance = Provenance.read(ujson.write(o("provenance"))) match {
        case Right(p) => p
        case Left(e)  => throw new LocalStateCorrupt("bad provenance in vector " + key + ": " + e)
      }
      StoredVector(
        LocalFiles.str(o, "vectorKey"),
        LogicalChunk(
          LogicalIndex
            .fromName(LocalFiles.str(o, "logicalIndex"))
            .getOrElse(throw new LocalStateCorrupt("unknown logical index in " + key)),
          LocalFiles.str(o, "logicalDocumentId"),
          LocalFiles.int(o, "chunkOrdinal")
        ),
        LocalFiles.str(o, "contentRevision"),
        LocalFiles.str(o, "fingerprintId"),
        LocalFiles.int(o, "dimension"),
        o("values").arr.toVector.map(_.num.toFloat),
        VectorMetadata.fromJson(o("metadata")),
        provenance
      )
    }

  /** The first reason `record` may not be written under `fingerprint`, checked before any write:
    * key length, fingerprint ID, dimension (declared and actual), finite values, non-zero for
    * cosine, metadata schema and size, and metadata consistency with the record.
    */
  def check(fingerprint: EmbeddingFingerprint, record: StoredVector): Option[WriteRejection] = {
    val fpId = fingerprint.id
    lazy val metadataProblems = VectorMetadataSchema.validate(record.metadata)
    if (!VectorKey.isWellFormed(record.vectorKey))
      Some(
        WriteRejection.KeyInvalid(
          "key length must be in " + VectorKey.MinLength + ".." + VectorKey.MaxLength
        )
      )
    else if (record.fingerprintId != fpId)
      Some(
        WriteRejection.FingerprintMismatch(
          "record fingerprint " + record.fingerprintId + " differs from generation " + fpId
        )
      )
    else if (record.values == null || record.values.size != fingerprint.dimension)
      Some(
        WriteRejection.DimensionMismatch(
          fingerprint.dimension,
          if (record.values == null) 0 else record.values.size
        )
      )
    else if (record.dimension != fingerprint.dimension)
      Some(WriteRejection.DimensionMismatch(fingerprint.dimension, record.dimension))
    else {
      val bad = record.values.indexWhere(f => f.isNaN || f.isInfinite)
      if (bad >= 0) Some(WriteRejection.NonFiniteValue(bad))
      else if (
        fingerprint.distanceMetric == DistanceMetric.Cosine && record.values.forall(_ == 0.0f)
      )
        Some(WriteRejection.ZeroVector("an all-zero vector has no cosine direction"))
      else if (metadataProblems.exists(_.code == "metadata-oversize"))
        Some(
          WriteRejection.MetadataOversize(
            metadataProblems.filter(_.code == "metadata-oversize").map(_.detail).mkString("; ")
          )
        )
      else if (metadataProblems.nonEmpty)
        Some(WriteRejection.MetadataInvalid(metadataProblems.map(_.detail).mkString("; ")))
      else {
        val m = record.metadata
        val mismatch = Vector(
          "contentRevision" -> (m.str("contentRevision") != Some(record.contentRevision)),
          "fingerprintId" -> (m.str("fingerprintId") != Some(record.fingerprintId)),
          "logicalDocumentId" -> (m.str("logicalDocumentId") != Some(
            record.chunk.logicalDocumentId
          )),
          "logicalIndex" -> (m.str("logicalIndex") != Some(record.chunk.logicalIndex.name)),
          "chunkOrdinal" -> (m.values.get("chunkOrdinal") != Some(
            MetadataValue.Num(record.chunk.ordinal.toLong)
          ))
        ).collect { case (k, true) => k }
        if (mismatch.nonEmpty)
          Some(
            WriteRejection.MetadataInvalid(
              "metadata disagrees with the record on " + mismatch.mkString(", ")
            )
          )
        else None
      }
    }
  }

  /** Validates, then writes `record` once. An existing file at the key is never replaced: the same
    * chunk and revision is `AlreadyPresent`, anything else is a `KeyCollision`.
    */
  def writeVector(
      id: GenerationId,
      fingerprint: EmbeddingFingerprint,
      record: StoredVector
  ): Either[WriteRejection, WriteOutcome] =
    if (fingerprint.id != id.fingerprintId)
      Left(WriteRejection.FingerprintMismatch("generation " + id + " is not " + fingerprint.id))
    else
      check(fingerprint, record) match {
        case Some(r) => Left(r)
        case None    =>
          readVector(id, record.vectorKey) match {
            case Some(existing) =>
              if (
                existing.chunk == record.chunk &&
                existing.contentRevision == record.contentRevision &&
                existing.fingerprintId == record.fingerprintId
              ) Right(WriteOutcome.AlreadyPresent)
              else
                Left(
                  WriteRejection.KeyCollision(
                    "key " + record.vectorKey + " already holds " + existing.chunk + " at " +
                      existing.contentRevision + "; refused " + record.chunk + " at " +
                      record.contentRevision
                  )
                )
            case None =>
              LocalFiles.writeJson(vectorPath(id, record.vectorKey), toJson(record))
              Right(WriteOutcome.Written)
          }
      }

  private def toJson(r: StoredVector): ujson.Obj = ujson.Obj(
    "schemaVersion" -> "p8l1-local-vector-v1",
    "label" -> LocalPreparation.FileLabel,
    "vectorKey" -> r.vectorKey,
    "logicalIndex" -> r.chunk.logicalIndex.name,
    "logicalDocumentId" -> r.chunk.logicalDocumentId,
    "chunkOrdinal" -> r.chunk.ordinal,
    "contentRevision" -> r.contentRevision,
    "fingerprintId" -> r.fingerprintId,
    "dimension" -> r.dimension,
    "dataType" -> VectorDataType.Float32.wire,
    "values" -> ujson.Arr.from(r.values.map(f => ujson.Num(f.toDouble))),
    "metadata" -> r.metadata.toJson,
    "provenance" -> ujson.read(Provenance.write(r.provenance))
  )

  // ---- validation --------------------------------------------------------------------------

  /** Problems with `candidate` as the live set of `id`; empty means it may be committed.
    *
    * Completeness: every `expected` entry is present exactly once, at its key and revision, and no
    * chunk or key appears twice. Compatibility: every live vector exists, matches its entry, and
    * passes `check` under the generation's fingerprint (so its fingerprint ID and dimension match).
    * Integrity: every live vector's `textPointer` resolves and its text hashes to the revision.
    */
  def validateLiveSet(
      id: GenerationId,
      fingerprint: EmbeddingFingerprint,
      candidate: Vector[LiveEntry],
      expected: Vector[LiveEntry]
  ): Vector[String] = {
    val out = Vector.newBuilder[String]
    if (fingerprint.id != id.fingerprintId)
      out += "fingerprint " + fingerprint.id + " is not the generation's " + id.fingerprintId
    val chunks = candidate.map(_.chunk)
    if (chunks.distinct.size != chunks.size) out += "a logical chunk appears more than once"
    val keys = candidate.map(_.vectorKey)
    if (keys.distinct.size != keys.size) out += "a vector key appears more than once"
    val byChunk = candidate.groupBy(_.chunk)
    expected.foreach { e =>
      byChunk.get(e.chunk) match {
        case Some(Vector(c)) if c == e => ()
        case Some(_) => out += "incomplete: " + e.chunk + " is not live at " + e.vectorKey
        case None    => out += "incomplete: " + e.chunk + " is missing"
      }
    }
    candidate.foreach { e =>
      readVector(id, e.vectorKey) match {
        case None    => out += "vector " + e.vectorKey + " is missing"
        case Some(v) =>
          if (v.vectorKey != e.vectorKey || v.chunk != e.chunk)
            out += "vector " + e.vectorKey + " does not hold " + e.chunk
          if (v.contentRevision != e.contentRevision)
            out += "vector " + e.vectorKey + " is at another revision"
          check(fingerprint, v).foreach(r => out += "vector " + e.vectorKey + " " + r)
          v.metadata.str("textPointer") match {
            case None    => out += "vector " + e.vectorKey + " has no textPointer"
            case Some(p) =>
              documents.resolve(p, v.contentRevision).left.foreach { err =>
                out += "vector " + e.vectorKey + " text " + err
              }
          }
      }
    }
    out.result()
  }

  /** Full compatibility and pointer/hash integrity check of the committed live set. */
  def verify(id: GenerationId): GenerationVerification =
    info(id) match {
      case None    => GenerationVerification(id, 0, Vector("generation " + id + " does not exist"))
      case Some(i) =>
        val set = live(id)
        // A generation that has committed (or has a live.json) must match its recorded manifest.
        val recorded =
          if (i.manifest.isEmpty && !Files.exists(livePath(id))) Vector.empty
          else manifestProblems(i, set, None)
        GenerationVerification(
          id,
          set.entries.size,
          recorded ++ validateLiveSet(id, i.fingerprint, set.entries, Vector.empty)
        )
    }
}

object LocalGenerationStore {

  /** Prefix of a `select` refusal whose persisted contents do not match the intended manifest. */
  val ManifestMismatch: String = "manifest-mismatch"
}
