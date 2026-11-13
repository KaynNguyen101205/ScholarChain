package scholarchain.storage.embedding

// LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7
// vector/object/RunLedger ports are NOT YET PUBLISHED.

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.security.MessageDigest

import scala.util.control.NonFatal

import scholarchain.domain.{IdHash, Provenance, RunId}

/** The counts of one invocation, overall or for one logical index.
  *
  * Required counts (work order P8-S1 item 11):
  *   - `inputUnits`: units given to the run.
  *   - `uniqueUnits`: distinct logical chunks among structurally valid, non-conflicting inputs.
  *   - `duplicateInputs`: valid inputs identical to an earlier input of the same run (counted apart
  *     from `alreadyCurrent`).
  *   - `alreadyCurrent`: unique units already live, at the same revision, in the index's selected
  *     generation under the same complete fingerprint ID.
  *   - `embeddingCalls`: units sent to the provider in this invocation, once per attempt.
  *   - `vectorsWritten`: vector files written in this invocation.
  *   - `rejected`: rejection records (input and processing) in this invocation's report.
  *   - `generationsCreated`: generation directories created in this invocation.
  *   - `selectedGenerationChanged`: selection pointers swapped in this invocation.
  *
  * Supplementary counts:
  *   - `reusedVectors`: unique units whose vector already existed in the target generation at the
  *     start of this invocation (an earlier invocation of the same run, or an earlier build of a
  *     non-selected generation) and was not re-embedded.
  *   - `revisionsRetired`: live revisions replaced by a new revision of the same logical chunk.
  *   - `absentFromInput`: logical chunks live in the selected generation but absent from the input.
  *     They are never deleted.
  *   - `metadataUpdated` (P8-L2, PB1): unique units whose stored vector was reused without a
  *     provider call while the committed live entry now references a new metadata record, because
  *     the unit's non-key metadata or provenance differ from the chunk's effective ones (run IDs
  *     excluded). Counted only when the live set was committed, like `revisionsRetired`. Such a
  *     unit is not counted in `alreadyCurrent`; in a target that is not the selected generation it
  *     is also counted in `reusedVectors`. It also counts each chunk carried into a switch whose
  *     target metadata was reconciled to the selected generation's source-document fields (order
  *     P8-S11, event `carried-metadata-reconciled`); such a chunk is not an input unit.
  *
  * Identity: `inputUnits = uniqueUnits + duplicateInputs + (inputs rejected as invalid or
  * conflicting)`.
  */
final case class IngestionCounts(
    inputUnits: Int = 0,
    uniqueUnits: Int = 0,
    duplicateInputs: Int = 0,
    alreadyCurrent: Int = 0,
    embeddingCalls: Int = 0,
    vectorsWritten: Int = 0,
    rejected: Int = 0,
    generationsCreated: Int = 0,
    selectedGenerationChanged: Int = 0,
    reusedVectors: Int = 0,
    revisionsRetired: Int = 0,
    absentFromInput: Int = 0,
    metadataUpdated: Int = 0
) {
  def +(o: IngestionCounts): IngestionCounts = IngestionCounts(
    inputUnits + o.inputUnits,
    uniqueUnits + o.uniqueUnits,
    duplicateInputs + o.duplicateInputs,
    alreadyCurrent + o.alreadyCurrent,
    embeddingCalls + o.embeddingCalls,
    vectorsWritten + o.vectorsWritten,
    rejected + o.rejected,
    generationsCreated + o.generationsCreated,
    selectedGenerationChanged + o.selectedGenerationChanged,
    reusedVectors + o.reusedVectors,
    revisionsRetired + o.revisionsRetired,
    absentFromInput + o.absentFromInput,
    metadataUpdated + o.metadataUpdated
  )

  def asPairs: Vector[(String, Long)] = Vector(
    "inputUnits" -> inputUnits.toLong,
    "uniqueUnits" -> uniqueUnits.toLong,
    "duplicateInputs" -> duplicateInputs.toLong,
    "alreadyCurrent" -> alreadyCurrent.toLong,
    "embeddingCalls" -> embeddingCalls.toLong,
    "vectorsWritten" -> vectorsWritten.toLong,
    "rejected" -> rejected.toLong,
    "generationsCreated" -> generationsCreated.toLong,
    "selectedGenerationChanged" -> selectedGenerationChanged.toLong,
    "reusedVectors" -> reusedVectors.toLong,
    "revisionsRetired" -> revisionsRetired.toLong,
    "absentFromInput" -> absentFromInput.toLong,
    "metadataUpdated" -> metadataUpdated.toLong
  )

  def toJson: ujson.Obj = ujson.Obj.from(asPairs.map { case (k, v) => k -> ujson.Num(v.toDouble) })
}

/** One rejected unit. `attempts` is the number of provider attempts made (0 for input rejections).
  * `permanent` false means a transient failure that reached the retry limit.
  */
final case class Rejection(
    logicalIndex: Option[String],
    logicalDocumentId: Option[String],
    chunkOrdinal: Option[Int],
    vectorKey: Option[String],
    code: String,
    detail: String,
    permanent: Boolean,
    attempts: Int
) {
  def classification: String = if (permanent) "permanent" else "transient"
}

/** What happened to one index's selection and live set. */
sealed abstract class CommitOutcome(val wire: String) {
  def problems: Vector[String] = Vector.empty
}

object CommitOutcome {

  /** The run had no input for the index; the index was not touched. */
  case object NoInput extends CommitOutcome("NO_INPUT")

  /** Everything was already current; nothing was written or swapped. */
  case object Unchanged extends CommitOutcome("UNCHANGED")

  /** The selected generation's live set was replaced atomically after validation. */
  case object LiveSetUpdated extends CommitOutcome("LIVE_SET_UPDATED")

  /** A validated generation was selected by an atomic pointer swap. */
  case object Selected extends CommitOutcome("SELECTED")

  /** Rejections or failed validation; the previous selection and live set stay. `code` is the typed
    * reason: one of the `BlockCode` values.
    */
  final case class Blocked(
      override val problems: Vector[String],
      code: String = BlockCode.ValidationFailed
  ) extends CommitOutcome("BLOCKED")

  /** The typed reasons of a `Blocked` outcome. */
  object BlockCode {

    /** Input units of the index were rejected, or units were not embedded. */
    val Incomplete = "incomplete"

    /** The candidate live set failed completeness, compatibility or integrity validation. */
    val ValidationFailed = "validation-failed"

    /** A switch to a different generation would drop a chunk live in the selected generation, or
      * would serve a chunk absent from this run's input at another revision or under another vector
      * key (vector identity, PB5) than the selected one.
      */
    val IncompleteRelativeToSelected = "incomplete-relative-to-selected"

    /** The selection pointer swap was refused by the store, including a generation whose persisted
      * contents do not match the intended manifest of this run's commit (a problem prefixed
      * `manifest-mismatch:`, PB3 generation-completeness invariant).
      */
    val SelectRefused = "select-refused"

    /** A switch carries a chunk (absent from this run's input) whose source-document fields differ
      * between the target and the selected generation, and the target's metadata cannot safely be
      * reconciled to the selected generation's: the selected or the target's effective record
      * cannot be read or verified, or the composed record fails validation (P8-L2 continuation,
      * order P8-S11); or its provenance versions (`policyVersion`, `modelVersion`, `promptVersion`)
      * differ between the two, whatever its other fields (order P8-S12, record 023 s2). Decided
      * before any provider call; nothing is created for the index.
      */
    val CarriedMetadataUnreconcilable = "carried-metadata-unreconcilable"
  }
}

final case class IndexReport(
    logicalIndex: LogicalIndex,
    fingerprintId: Option[String],
    generationId: Option[String],
    selectedBefore: Option[String],
    selectedAfter: Option[String],
    outcome: CommitOutcome,
    counts: IngestionCounts,
    absentFromInput: Vector[LogicalChunk]
)

/** Process-exit mapping for an entry point. */
object ExitCodes {

  /** Every input unit is already current or written, and every touched index committed. */
  val Success = 0

  /** The run completed but at least one unit was rejected or an index commit was blocked. */
  val CompletedWithRejections = 2

  /** The run was refused before any queue or vector write (bounds, provider, lock, resume). */
  val Refused = 3

  // 1 is left to the JVM for an uncaught exception, which storage does not produce on purpose.
}

final case class IngestionReport(
    runId: String,
    success: Boolean,
    overall: IngestionCounts,
    indexes: Vector[IndexReport],
    rejections: Vector[Rejection]
) {

  /** 0 only when nothing was rejected and no index commit was blocked; otherwise 2. */
  def exitCode: Int = if (success) ExitCodes.Success else ExitCodes.CompletedWithRejections

  def index(i: LogicalIndex): IndexReport =
    indexes.find(_.logicalIndex == i).getOrElse(throw new NoSuchElementException(i.name))

  def toJson: ujson.Obj = ujson.Obj(
    "schemaVersion" -> "p8l1-local-ingestion-report-v1",
    "label" -> LocalPreparation.FileLabel,
    "runId" -> runId,
    "success" -> success,
    "exitCode" -> exitCode,
    "overall" -> overall.toJson,
    "indexes" -> ujson.Arr.from(indexes.map { r =>
      ujson.Obj(
        "logicalIndex" -> r.logicalIndex.name,
        "fingerprintId" -> LocalFiles.opt(r.fingerprintId),
        "generationId" -> LocalFiles.opt(r.generationId),
        "selectedBefore" -> LocalFiles.opt(r.selectedBefore),
        "selectedAfter" -> LocalFiles.opt(r.selectedAfter),
        "outcome" -> r.outcome.wire,
        "outcomeCode" -> (r.outcome match {
          case b: CommitOutcome.Blocked => ujson.Str(b.code)
          case _                        => ujson.Null
        }),
        "outcomeProblems" -> ujson.Arr.from(r.outcome.problems.map(ujson.Str(_))),
        "counts" -> r.counts.toJson,
        "absentFromInput" -> ujson.Arr.from(r.absentFromInput.map(c => ujson.Str(c.toString)))
      )
    }),
    "rejections" -> ujson.Arr.from(rejections.map { r =>
      ujson.Obj(
        "logicalIndex" -> LocalFiles.opt(r.logicalIndex),
        "logicalDocumentId" -> LocalFiles.opt(r.logicalDocumentId),
        "chunkOrdinal" -> r.chunkOrdinal.fold[ujson.Value](ujson.Null)(o => ujson.Num(o.toDouble)),
        "vectorKey" -> LocalFiles.opt(r.vectorKey),
        "code" -> r.code,
        "detail" -> r.detail,
        "classification" -> r.classification,
        "attempts" -> r.attempts
      )
    })
  )

  /** Deterministic JSON text; it holds no time field. */
  def render: String = ujson.write(toJson, indent = 2)
}

/** Why a run was refused before any queue or vector write. Exit code 3. */
sealed abstract class IngestionRefusal(val code: String) {
  def detail: String
  def exitCode: Int = ExitCodes.Refused
  override def toString: String = code + ": " + detail
}

object IngestionRefusal {
  final case class InvalidBounds(detail: String) extends IngestionRefusal("invalid-bounds")
  final case class TooManyUnits(units: Int, max: Int) extends IngestionRefusal("too-many-units") {
    def detail: String = units.toString + " input units exceed maxUnitsPerRun " + max
  }
  final case class MissingProvider(detail: String) extends IngestionRefusal("missing-provider")
  final case class InvalidProvider(detail: String) extends IngestionRefusal("invalid-provider")
  final case class StateLocked(detail: String) extends IngestionRefusal("state-locked")

  /** The run ID already has a manifest for different input, bounds or fingerprints. */
  final case class RunInputMismatch(detail: String) extends IngestionRefusal("run-input-mismatch")
}

/** The local ingestion orchestrator.
  *
  * `run` takes a state directory, a run ID, the work units and one provider per logical index that
  * has input, and returns an `IngestionReport` (or an `IngestionRefusal` before any write). Indexes
  * are processed in `LogicalIndex.all` order; units of an index in vector-key order, so input order
  * never changes the result. Invoking `run` again with the same run ID and the same input resumes
  * the run: stale `IN_PROGRESS` items return to `PENDING` with their attempts kept, and succeeded
  * items are never re-embedded. An index that has no input in the run is not touched, even when its
  * provider configuration changed.
  */
final class EmbeddingIngestion(
    stateDir: Path,
    bounds: IngestionBounds = IngestionBounds.Default,
    clock: EventClock = EventClock.system
) {
  import EmbeddingIngestion._

  private val store = new LocalGenerationStore(stateDir)
  private val documents = new LocalDocumentStore(stateDir)
  private val events = new LocalEventLog(stateDir, clock)

  def run(
      runId: RunId,
      units: Vector[EmbeddingWorkUnit],
      providers: Map[LogicalIndex, EmbeddingProvider]
  ): Either[IngestionRefusal, IngestionReport] =
    preflight(units, providers).flatMap { _ =>
      StateLock.acquire(stateDir) match {
        case Left(reason) => Left(IngestionRefusal.StateLocked(reason))
        case Right(lock)  =>
          try execute(runId.value, units, providers)
          finally lock.close()
      }
    }

  private def preflight(
      units: Vector[EmbeddingWorkUnit],
      providers: Map[LogicalIndex, EmbeddingProvider]
  ): Either[IngestionRefusal, Unit] = {
    val boundProblems = bounds.problems
    if (boundProblems.nonEmpty)
      Left(IngestionRefusal.InvalidBounds(boundProblems.mkString("; ")))
    else if (units == null) Left(IngestionRefusal.InvalidBounds("units must not be null"))
    else if (units.size > bounds.maxUnitsPerRun)
      Left(IngestionRefusal.TooManyUnits(units.size, bounds.maxUnitsPerRun))
    else if (providers == null) Left(IngestionRefusal.MissingProvider("providers must not be null"))
    else {
      val needed = LogicalIndex.all.filter(i => units.exists(u => u != null && u.logicalIndex == i))
      needed.find(i => providers.get(i).forall(_ == null)) match {
        case Some(i) => Left(IngestionRefusal.MissingProvider("no provider for " + i.name))
        case None    =>
          val bad = needed.flatMap { i =>
            val p = providers(i)
            val fp = p.fingerprint
            val problems =
              (if (fp == null) Vector("fingerprint must not be null") else fp.problems) ++
                (if (p.maxBatchSize < 1) Vector("maxBatchSize must be at least 1") else Vector())
            problems.map(i.name + ": " + _)
          }
          if (bad.nonEmpty) Left(IngestionRefusal.InvalidProvider(bad.mkString("; ")))
          else Right(())
      }
    }
  }

  private def execute(
      rid: String,
      units: Vector[EmbeddingWorkUnit],
      providers: Map[LogicalIndex, EmbeddingProvider]
  ): Either[IngestionRefusal, IngestionReport] = {
    val active = LogicalIndex.all.filter(i => units.exists(u => u != null && u.logicalIndex == i))
    val fingerprints: Map[LogicalIndex, EmbeddingFingerprint] =
      active.map(i => i -> providers(i).fingerprint).toMap
    val classified = classify(rid, units, fingerprints)
    val queue = new ManifestQueue(stateDir, rid)
    val digest = inputDigest(units, active.map(i => i.name -> fingerprints(i).id))
    queue.readManifest() match {
      case Some(m) if m.inputDigest != digest =>
        Left(
          IngestionRefusal.RunInputMismatch(
            "run " + rid + " was started with different input, bounds or fingerprints"
          )
        )
      case existing =>
        val resumed = existing.isDefined
        if (!resumed)
          queue.writeManifest(
            RunManifest(
              rid,
              digest,
              bounds,
              active.map(i => i.name -> fingerprints(i).id),
              units.size
            )
          )
        events.append(
          LocalEvent(
            rid,
            "run",
            if (resumed) "run-resumed" else "run-started",
            counts = Vector(
              "inputUnits" -> units.size.toLong,
              "inputRejected" -> classified.inputRejections.size.toLong
            )
          )
        )
        val stale = queue.requeueStale()
        if (stale.nonEmpty)
          events.append(
            LocalEvent(
              rid,
              "queue",
              "stale-in-progress-requeued",
              counts = Vector("items" -> stale.size.toLong)
            )
          )
        classified.inputRejections.foreach { r =>
          events.append(
            LocalEvent(
              rid,
              "plan",
              "input-rejected",
              logicalIndex = r.logicalIndex,
              vectorKey = r.vectorKey,
              detail = Some(r.code + ": " + r.detail)
            )
          )
        }
        val reports = LogicalIndex.all.map { index =>
          val ofIndex = classified.perIndex.getOrElse(index, IndexInput.empty)
          if (ofIndex.inputUnits == 0)
            (
              IndexReport(
                index,
                providers
                  .get(index)
                  .flatMap(p => Option(p).flatMap(x => Option(x.fingerprint)))
                  .filter(_.problems.isEmpty)
                  .map(_.id),
                None,
                store.selected(index).map(_.generationId.value),
                store.selected(index).map(_.generationId.value),
                CommitOutcome.NoInput,
                IngestionCounts(),
                Vector.empty
              ),
              Vector.empty[Rejection]
            )
          else processIndex(rid, index, providers(index), ofIndex, queue)
        }
        val unattributed = classified.inputRejections.filter(_.logicalIndex.isEmpty)
        val rejections = sortRejections(
          classified.inputRejections ++ reports.flatMap(_._2)
        )
        val indexReports = reports.map(_._1)
        val overall = indexReports.map(_.counts).foldLeft(IngestionCounts())(_ + _) +
          IngestionCounts(inputUnits = unattributed.size, rejected = unattributed.size)
        val success = rejections.isEmpty &&
          !indexReports.exists(_.outcome.isInstanceOf[CommitOutcome.Blocked])
        val report = IngestionReport(rid, success, overall, indexReports, rejections)
        events.append(
          LocalEvent(
            rid,
            "run",
            "run-finished",
            counts = overall.asPairs :+ ("exitCode" -> report.exitCode.toLong),
            detail = Some(if (success) "success" else "completed with rejections")
          )
        )
        LocalFiles.writeJson(
          stateDir.resolve("runs").resolve(rid).resolve("report.json"),
          report.toJson
        )
        Right(report)
    }
  }

  // ---- input classification ----------------------------------------------------------------

  private def classify(
      rid: String,
      units: Vector[EmbeddingWorkUnit],
      fingerprints: Map[LogicalIndex, EmbeddingFingerprint]
  ): Classified = {
    val rejections = Vector.newBuilder[Rejection]
    def reject(u: EmbeddingWorkUnit, key: Option[String], code: String, detail: String): Unit =
      rejections += Rejection(
        Option(u).flatMap(x => Option(x.logicalIndex)).map(_.name),
        Option(u).flatMap(x => Option(x.logicalDocumentId)),
        Option(u).map(_.chunkOrdinal),
        key,
        code,
        truncate(detail),
        permanent = true,
        attempts = 0
      )

    val valid = units.flatMap { u =>
      if (u == null) { reject(u, None, "input-invalid", "unit must not be null"); None }
      else {
        val problems = u.problems
        if (problems.nonEmpty) { reject(u, None, "input-invalid", problems.mkString("; ")); None }
        else
          u.vectorKey match {
            case Left(p)    => reject(u, None, "input-invalid", p.mkString("; ")); None
            case Right(key) => Some(u -> key)
          }
      }
    }

    val inputCount = units.filter(u => u != null && u.logicalIndex != null).groupBy(_.logicalIndex)
    val groups = valid.groupBy(_._1.logicalChunk)
    val duplicates = scala.collection.mutable.Map.empty[LogicalIndex, Int]
    val unique = Vector.newBuilder[(EmbeddingWorkUnit, String)]
    groups.toVector.sortBy(_._1).foreach { case (chunk, group) =>
      val distinct = group.map(_._1).distinct
      if (distinct.size == 1) {
        unique += group.head
        duplicates(chunk.logicalIndex) =
          duplicates.getOrElse(chunk.logicalIndex, 0) + group.size - 1
      } else {
        val revisions = distinct.map(_.contentRevision).distinct.sorted
        val detail =
          if (revisions.size > 1)
            group.size.toString + " inputs for " + chunk + " carry different text (revisions " +
              revisions.mkString(", ") + ")"
          else
            group.size.toString + " inputs for " + chunk + " carry the same text with different fields"
        group.foreach { case (u, key) => reject(u, Some(key), "input-conflict", detail) }
      }
    }

    val eligible = Vector.newBuilder[Planned]
    unique.result().sortBy(_._2).foreach { case (u, key) =>
      val fp = fingerprints(u.logicalIndex)
      val textBytes = u.text.getBytes(StandardCharsets.UTF_8).length
      if (
        u.renderPolicyVersion != fp.renderPolicyVersion || u.chunkPolicyVersion != fp.chunkPolicyVersion
      )
        reject(
          u,
          Some(key),
          "policy-version-mismatch",
          "unit render/chunk policy " + u.renderPolicyVersion + "/" + u.chunkPolicyVersion +
            " differs from the fingerprint's " + fp.renderPolicyVersion + "/" + fp.chunkPolicyVersion
        )
      else if (textBytes > bounds.maxTextBytes)
        reject(
          u,
          Some(key),
          "text-too-large",
          "text is " + textBytes + " UTF-8 bytes; maxTextBytes is " + bounds.maxTextBytes
        )
      else {
        val metadata = VectorMetadataSchema.forUnit(
          u,
          fp,
          fp.id,
          LocalTextPointer.forRevision(u.contentRevision),
          rid
        )
        val problems = VectorMetadataSchema.validate(metadata)
        if (problems.nonEmpty) {
          val code =
            if (problems.exists(_.code == "metadata-oversize")) "metadata-oversize"
            else "metadata-invalid"
          reject(u, Some(key), code, problems.map(_.detail).mkString("; "))
        } else eligible += Planned(u, key, metadata)
      }
    }

    val rejected = rejections.result()
    val planned = eligible.result()
    val uniqueAll = unique.result()
    val perIndex = LogicalIndex.all.map { i =>
      i -> IndexInput(
        inputUnits = inputCount.get(i).map(_.size).getOrElse(0),
        uniqueChunks = uniqueAll.filter(_._1.logicalIndex == i).map(_._1.logicalChunk).toSet,
        duplicateInputs = duplicates.getOrElse(i, 0),
        inputRejections = rejected.filter(_.logicalIndex.contains(i.name)),
        eligible = planned.filter(_.unit.logicalIndex == i)
      )
    }.toMap
    Classified(rejected, perIndex)
  }

  private def inputDigest(
      units: Vector[EmbeddingWorkUnit],
      fps: Vector[(String, String)]
  ): String = {
    val md = MessageDigest.getInstance("SHA-256")
    def field(s: String): Unit = {
      val b = s.getBytes(StandardCharsets.UTF_8)
      md.update((b.length.toString + ":").getBytes(StandardCharsets.UTF_8))
      md.update(b)
      md.update(','.toByte)
    }
    field("scholarchain.p8l1.run-input")
    field("v1")
    field(ujson.write(bounds.toJson))
    fps.foreach { case (i, f) => field(i + "=" + f) }
    units
      .map(u => if (u == null) "null" else EmbeddingWorkUnit.canonicalJson(u))
      .sorted
      .foreach(field)
    "sha256:" + IdHash.hex(md.digest())
  }

  // ---- one index ---------------------------------------------------------------------------

  private def processIndex(
      rid: String,
      index: LogicalIndex,
      provider: EmbeddingProvider,
      input: IndexInput,
      queue: ManifestQueue
  ): (IndexReport, Vector[Rejection]) = {
    val gid = GenerationId(index, provider.fingerprint.id)
    val selectedBefore = store.selected(index)
    val targetIsSelected = selectedBefore.exists(_.generationId == gid)
    val selectedLive: Map[LogicalChunk, LiveEntry] =
      selectedBefore.map(s => store.live(s.generationId).byChunk).getOrElse(Map.empty)
    val absent = selectedLive.keys.filterNot(input.uniqueChunks.contains).toVector.sorted
    if (absent.nonEmpty)
      events.append(
        LocalEvent(
          rid,
          "plan",
          "absent-from-input-retained",
          logicalIndex = Some(index.name),
          generationId = selectedBefore.map(_.generationId.value),
          counts = Vector("chunks" -> absent.size.toLong),
          detail = Some("live chunks absent from this run's input are kept; nothing is deleted")
        )
      )
    // Switch pre-check (P8-L2): when another generation is selected, the coverage rule is
    // evaluated over the candidate the commit would build (this run's eligible entries plus the
    // selected-but-absent chunks taken from the target's committed live set) before any queue
    // item, document, generation or provider call for this index. Nothing between here and the
    // commit changes the target's committed live set or the selection, so the post-embedding
    // check sees the same keys and revisions: a switch blocked here would also be blocked there
    // (or earlier, as `incomplete`), and a switch accepted here is checked again there.
    //
    // Carried-metadata pre-check (orders P8-S11, P8-S12): when coverage passes, the
    // reconciliation of the carried chunks' source-document fields (`reconcileCarried`, which
    // also blocks a provenance version difference) is computed over the same carried entries,
    // without any write. It reads only the selected generation's and the target's committed
    // state, which nothing changes before the commit, and the commit computes it again over the
    // same entries. The pre-check is therefore never stricter than the commit: a switch blocked
    // here would also be blocked there, although with input rejections the commit can block
    // first with another code (for example `incomplete`).
    val pre: Option[(Vector[String], String)] =
      if (targetIsSelected) None
      else
        selectedBefore.flatMap { s =>
          val targetLive =
            if (store.exists(gid)) store.live(gid).byChunk else Map.empty[LogicalChunk, LiveEntry]
          val carried = absent.flatMap(targetLive.get)
          val candidate = input.eligible
            .map(p => LiveEntry(p.unit.logicalChunk, p.key, p.unit.contentRevision)) ++ carried
          val coverage =
            coverageProblems(s.generationId, selectedLive, candidate, input.uniqueChunks)
          if (coverage.nonEmpty)
            Some(coverage -> CommitOutcome.BlockCode.IncompleteRelativeToSelected)
          else
            reconcileCarried(
              rid,
              gid,
              provider.fingerprint,
              s.generationId,
              selectedLive,
              carried
            ).left.toOption
              .map(_ -> CommitOutcome.BlockCode.CarriedMetadataUnreconcilable)
        }
    pre match {
      case Some((problems, code)) =>
        blockBeforeEmbedding(rid, gid, selectedBefore, absent, input, problems, code)
      case None =>
        embedAndCommit(rid, gid, provider, input, queue, selectedBefore, selectedLive, absent)
    }
  }

  /** Carried-metadata reconciliation (P8-L2 continuation, order P8-S11; record 016 s3; provenance
    * rule of record 023 s2, order P8-S12).
    *
    * Authority: for a chunk carried into a switch (live in the selected generation, absent from
    * this run's input), the authoritative source-document fields (`MetadataFieldClasses`) are the
    * effective ones the selected generation serves at the start of the run. Identity and
    * model-specific metadata keys stay the target's own; the metadata `runId` and the provenance
    * `runId` are never compared. The provenance is one producer claim (`producer`, `sources`,
    * `sourcesPointer`, `runId` and the versions `policyVersion`, `modelVersion`, `promptVersion`)
    * and is never assembled from two records.
    *
    * For each carried entry `c` of the target `gid` (under the selected vector key, PB5), the
    * selected generation's and the target's effective metadata and provenance are read and verified
    * (`readLiveChecked`); the selected one must also pass the metadata schema, agree with the
    * target on the identity keys, and carry a provenance `textHash` that is absent or the content
    * revision. When the provenance versions of the two differ, the chunk is unreconcilable (record
    * 023 s2 rule 1), even when every other field is equal. Otherwise, when their
    * `MetadataComparison.sourceDocumentDigest` values (which leave out the provenance `runId`) are
    * equal, nothing changes. Otherwise a `MetadataRecord` is composed for the target:
    *   - metadata: the target's identity and model-specific keys, the selected generation's
    *     source-document keys, and `runId` = `rid` (the reconciling run, as for a PB1 record);
    *   - provenance: the selected generation's, whole (its versions equal the target's, and its
    *     `textHash` is absent or the content revision);
    * and it must pass `metadataRecordProblem` (the create-only write's own checks, without a
    * write). No vector file is written and nothing is embedded.
    *
    * Left (problems prefixed `carried-metadata-unreconcilable`) when any carried entry cannot be
    * reconciled safely; Right with the reconciled entries otherwise (empty when none differs).
    */
  private def reconcileCarried(
      rid: String,
      gid: GenerationId,
      fp: EmbeddingFingerprint,
      selected: GenerationId,
      selectedLive: Map[LogicalChunk, LiveEntry],
      carried: Vector[LiveEntry]
  ): Either[Vector[String], Vector[Reconciled]] = {
    val results = carried.sortBy(_.chunk).flatMap { c =>
      selectedLive.get(c.chunk).map(s => reconcileOne(rid, gid, fp, selected, s, c))
    }
    val problems = results.collect { case Left(p) => p }
    if (problems.nonEmpty) Left(problems) else Right(results.collect { case Right(Some(r)) => r })
  }

  private def reconcileOne(
      rid: String,
      gid: GenerationId,
      fp: EmbeddingFingerprint,
      selected: GenerationId,
      s: LiveEntry,
      c: LiveEntry
  ): Either[String, Option[Reconciled]] = {
    import MetadataFieldClasses._
    def problem(why: String): String =
      truncate(
        CommitOutcome.BlockCode.CarriedMetadataUnreconcilable + ": " + c.chunk +
          " is carried under " + c.vectorKey + " and " + why
      )
    def only(m: VectorMetadata, keys: Set[String]): Map[String, MetadataValue] =
      m.values.filter { case (k, _) => keys(k) }
    def compose(sel: StoredVector, tgt: StoredVector): Either[String, Option[Reconciled]] = {
      val metadata = VectorMetadata(
        only(tgt.metadata, IdentityKeys ++ ModelSpecificKeys) ++
          only(sel.metadata, SourceDocumentKeys) +
          (MetadataComparison.ExcludedRunIdKey -> MetadataValue.Str(rid))
      )
      val record = MetadataRecord(
        c.vectorKey,
        c.chunk,
        c.contentRevision,
        gid.fingerprintId,
        metadata,
        sel.provenance
      )
      store.metadataRecordProblem(gid, fp, record) match {
        case Some(p) => Left(problem("the composed record is refused: " + p))
        case None    =>
          val ref = MetadataRecord.refOf(record)
          Right(Some(Reconciled(c, c.copy(metadataRecord = Some(ref)), record)))
      }
    }
    def versionsOf(p: Provenance): (Option[String], Option[String], Option[String]) =
      (p.policyVersion, p.modelVersion, p.promptVersion)
    def versions(p: Provenance): String = {
      val (policy, model, prompt) = versionsOf(p)
      def v(o: Option[String]): String = o.getOrElse("<none>")
      "policyVersion=" + v(policy) + ", modelVersion=" + v(model) + ", promptVersion=" + v(prompt)
    }
    for {
      sel <- store
        .readLiveChecked(selected, s)
        .left
        .map(e => problem("the selected generation " + selected + " cannot serve it: " + e))
      tgt <- store
        .readLiveChecked(gid, c)
        .left
        .map(e => problem("the target generation " + gid + " cannot serve it: " + e))
      invalid = VectorMetadataSchema.validate(sel.metadata)
      _ <-
        if (invalid.nonEmpty)
          Left(
            problem(
              "the selected generation's effective metadata is invalid: " +
                invalid.map(_.detail).mkString("; ")
            )
          )
        else if (only(sel.metadata, IdentityKeys) != only(tgt.metadata, IdentityKeys))
          Left(problem("the selected and target effective metadata disagree on identity fields"))
        else if (sel.provenance.textHash.exists(_ != c.contentRevision))
          Left(
            problem(
              "the selected generation's provenance textHash is not the content revision " +
                c.contentRevision
            )
          )
        else if (versionsOf(sel.provenance) != versionsOf(tgt.provenance))
          Left(
            problem(
              "its provenance versions differ between the selected generation (" +
                versions(sel.provenance) + ") and the target (" + versions(tgt.provenance) +
                "); the producer claim is never mixed across generations"
            )
          )
        else Right(())
      out <-
        if (
          MetadataComparison.sourceDocumentDigest(sel.metadata, sel.provenance) ==
            MetadataComparison.sourceDocumentDigest(tgt.metadata, tgt.provenance)
        ) Right(None)
        else compose(sel, tgt)
    } yield out
  }

  /** The switch pre-check failed: block the index before any queue, document, generation or
    * provider write. The target's `lastValidation` records the failure when the target exists.
    */
  private def blockBeforeEmbedding(
      rid: String,
      gid: GenerationId,
      selectedBefore: Option[SelectionPointer],
      absent: Vector[LogicalChunk],
      input: IndexInput,
      problems: Vector[String],
      code: String
  ): (IndexReport, Vector[Rejection]) = {
    val index = gid.logicalIndex
    val why =
      if (code == CommitOutcome.BlockCode.IncompleteRelativeToSelected) " is not covered"
      else " serves carried source-document metadata the target cannot be reconciled to"
    events.append(
      LocalEvent(
        rid,
        "plan",
        "switch-blocked-before-embedding",
        Some(index.name),
        Some(gid.value),
        counts = Vector("problems" -> problems.size.toLong, "providerCalls" -> 0L),
        detail = Some(
          truncate(
            "selected generation " + selectedBefore.map(_.generationId.value).getOrElse("none") +
              why + "; blocked before any queue item, document, generation or provider " +
              "call: " + problems.mkString("; ")
          )
        )
      )
    )
    val outcome = block(rid, gid, problems, code)
    val counts = IngestionCounts(
      inputUnits = input.inputUnits,
      uniqueUnits = input.uniqueChunks.size,
      duplicateInputs = input.duplicateInputs,
      rejected = input.inputRejections.size,
      absentFromInput = absent.size
    )
    events.append(
      LocalEvent(
        rid,
        "run",
        "index-finished",
        Some(index.name),
        Some(gid.value),
        counts = counts.asPairs,
        detail = Some(outcome.wire)
      )
    )
    val report = IndexReport(
      index,
      Some(gid.fingerprintId),
      Some(gid.value),
      selectedBefore.map(_.generationId.value),
      store.selected(index).map(_.generationId.value),
      outcome,
      counts,
      absent
    )
    (report, Vector.empty)
  }

  /** PB1: whether `p`, whose vector is stored at its key in `gid`, keeps the chunk's effective
    * metadata or needs a new metadata record. The effective metadata and provenance are those of
    * the target's committed live entry for the chunk at the same key (its metadata record when it
    * has one), and otherwise the vector file's own. They are compared with the unit's by
    * `MetadataComparison.digest`, which excludes both run IDs. When the effective record or vector
    * cannot be read (missing, altered, unparseable), the decision is `Update`: the commit then
    * writes a new record for the unit, create-only, and the unreadable file is kept as it is. If
    * the new record has the same reference as an existing file with other bytes, or the vector
    * itself is missing, the create-only write refuses and the commit is blocked
    * `validation-failed`.
    */
  private def metadataDecision(
      gid: GenerationId,
      targetLive: Map[LogicalChunk, LiveEntry],
      p: Planned
  ): MetadataDecision = {
    val ref =
      targetLive.get(p.unit.logicalChunk).filter(_.vectorKey == p.key).flatMap(_.metadataRecord)
    val effective: Option[(VectorMetadata, Provenance)] = ref match {
      case Some(r) => store.readMetadataRecord(gid, r).toOption.map(x => (x.metadata, x.provenance))
      case None    =>
        try store.readVector(gid, p.key).map(v => (v.metadata, v.provenance))
        catch { case NonFatal(_) => None }
    }
    effective match {
      case Some((m, prov))
          if MetadataComparison.digest(m, prov) ==
            MetadataComparison.digest(p.metadata, p.unit.provenance) =>
        MetadataDecision.Keep(ref)
      case _ => MetadataDecision.Update
    }
  }

  private def embedAndCommit(
      rid: String,
      gid: GenerationId,
      provider: EmbeddingProvider,
      input: IndexInput,
      queue: ManifestQueue,
      selectedBefore: Option[SelectionPointer],
      selectedLive: Map[LogicalChunk, LiveEntry],
      absent: Vector[LogicalChunk]
  ): (IndexReport, Vector[Rejection]) = {
    val index = gid.logicalIndex
    val fp = provider.fingerprint
    val fpId = fp.id
    val targetIsSelected = selectedBefore.exists(_.generationId == gid)
    val byKey = input.eligible.map(p => p.key -> p).toMap

    // Plan. An item already in this run's queue keeps its state and attempts (resume). A runnable
    // item whose identical vector is already stored in the target generation is not re-embedded:
    // that covers an earlier build of a non-selected generation and a crash between the vector
    // write and the queue write.
    val planned = input.eligible.map { p =>
      val existing = queue.get(index, p.key)
      val base = existing.getOrElse {
        val fresh = QueueItem(
          rid,
          index,
          fpId,
          p.key,
          p.unit.logicalDocumentId,
          p.unit.chunkOrdinal,
          p.unit.contentRevision,
          QueueState.Pending,
          0,
          bounds.maxAttempts,
          reused = false,
          Vector.empty
        )
        val current = targetIsSelected && selectedLive
          .get(p.unit.logicalChunk)
          .exists(e => e.vectorKey == p.key && e.contentRevision == p.unit.contentRevision) &&
          Files.isRegularFile(store.vectorPath(gid, p.key))
        if (current) fresh.copy(state = QueueState.SkippedCurrent) else fresh
      }
      val item =
        if (!base.runnable) base
        else
          store.readVector(gid, p.key) match {
            case Some(v)
                if v.chunk == p.unit.logicalChunk &&
                  v.contentRevision == p.unit.contentRevision && v.fingerprintId == fpId =>
              base.copy(state = QueueState.Succeeded, reused = true)
            case Some(v) =>
              val detail = "key " + p.key + " already holds " + v.chunk + " at " +
                v.contentRevision + "; refused " + p.unit.logicalChunk + " at " +
                p.unit.contentRevision
              events.append(
                LocalEvent(
                  rid,
                  "plan",
                  "key-collision",
                  Some(index.name),
                  Some(gid.value),
                  Some(p.key),
                  detail = Some(detail)
                )
              )
              base.copy(
                state = QueueState.FailedPermanent,
                failures = base.failures :+ FailureRecord(
                  base.attempts,
                  permanent = true,
                  "key-collision",
                  detail
                )
              )
            case None => base
          }
      if (!existing.contains(item)) queue.put(item)
      item
    }
    // PB1: a unit at the live key and revision whose effective metadata differs from its own is a
    // metadata-only update, not already current. Its queue item stays SKIPPED_CURRENT (no provider
    // call is needed), and the commit references a new metadata record.
    val targetLiveAtPlan: Map[LogicalChunk, LiveEntry] =
      if (store.exists(gid)) store.live(gid).byChunk else Map.empty
    val metadataOnly = planned.count(i =>
      i.state == QueueState.SkippedCurrent &&
        metadataDecision(gid, targetLiveAtPlan, byKey(i.vectorKey)) == MetadataDecision.Update
    )
    val alreadyCurrent = planned.count(_.state == QueueState.SkippedCurrent) - metadataOnly
    val reusedVectors = planned.count(_.state == QueueState.Succeeded)
    if (alreadyCurrent > 0)
      events.append(
        LocalEvent(
          rid,
          "plan",
          "already-current-skipped",
          Some(index.name),
          Some(gid.value),
          counts = Vector("units" -> alreadyCurrent.toLong)
        )
      )

    var generationsCreated = 0
    if (planned.exists(_.runnable) && !store.exists(gid)) {
      store.create(index, fp, rid)
      generationsCreated = 1
      events.append(
        LocalEvent(rid, "build", "generation-created", Some(index.name), Some(gid.value))
      )
    }

    // Full text goes to the local document store before any embedding.
    var current: Map[String, QueueItem] = planned.map { item =>
      if (!item.runnable) item.vectorKey -> item
      else
        documents.put(byKey(item.vectorKey).unit.text) match {
          case Right(_)  => item.vectorKey -> item
          case Left(err) =>
            val failed =
              fail(rid, gid, item, permanent = true, "document-store-integrity", err.toString)
            queue.put(failed)
            item.vectorKey -> failed
        }
    }.toMap

    var embeddingCalls = 0
    var vectorsWritten = 0
    val batchSize = math.min(bounds.maxBatchSize, provider.maxBatchSize)
    while (current.values.exists(_.runnable)) {
      val runnable = current.values.filter(_.runnable).toVector.sortBy(_.vectorKey)
      // PB2: a unit marked sendAlone is always sent in a call of its own; the others are grouped
      // as in P8-L1. Calls are made in vector-key order of their first unit.
      val batches = (runnable.filterNot(_.sendAlone).grouped(batchSize).toVector ++
        runnable.filter(_.sendAlone).map(Vector(_))).sortBy(_.head.vectorKey)
      batches.foreach { batch =>
        val started =
          batch.map(i => i.copy(state = QueueState.InProgress, attempts = i.attempts + 1))
        started.foreach(queue.put)
        embeddingCalls += started.size
        events.append(
          LocalEvent(
            rid,
            "embed",
            "batch-sent",
            Some(index.name),
            Some(gid.value),
            counts = Vector("units" -> started.size.toLong)
          )
        )
        val result =
          try provider.embed(started.map(i => byKey(i.vectorKey).unit.text))
          catch {
            case NonFatal(e) =>
              Left(
                EmbeddingFailure
                  .Transient("provider exception " + e.getClass.getName + ": " + e.getMessage)
              )
          }
        val finished = result match {
          case Right(vectors) if vectors != null && vectors.size == started.size =>
            started.zip(vectors).map { case (item, values) =>
              val p = byKey(item.vectorKey)
              val record = StoredVector(
                p.key,
                p.unit.logicalChunk,
                p.unit.contentRevision,
                fpId,
                if (values == null) 0 else values.size,
                values,
                p.metadata,
                p.unit.provenance
              )
              store.writeVector(gid, fp, record) match {
                case Right(WriteOutcome.Written) =>
                  vectorsWritten += 1
                  events.append(
                    LocalEvent(
                      rid,
                      "write",
                      "vector-written",
                      Some(index.name),
                      Some(gid.value),
                      Some(p.key)
                    )
                  )
                  item.copy(state = QueueState.Succeeded)
                case Right(WriteOutcome.AlreadyPresent) =>
                  events.append(
                    LocalEvent(
                      rid,
                      "write",
                      "vector-already-present",
                      Some(index.name),
                      Some(gid.value),
                      Some(p.key)
                    )
                  )
                  item.copy(state = QueueState.Succeeded)
                case Left(rejection) =>
                  if (rejection.code == "key-collision")
                    events.append(
                      LocalEvent(
                        rid,
                        "write",
                        "key-collision",
                        Some(index.name),
                        Some(gid.value),
                        Some(p.key),
                        detail = Some(rejection.detail)
                      )
                    )
                  fail(rid, gid, item, permanent = true, rejection.code, rejection.detail)
              }
            }
          case Right(vectors) =>
            val n = if (vectors == null) 0 else vectors.size
            started.map(
              fail(
                rid,
                gid,
                _,
                permanent = true,
                "provider-contract-violation",
                "returned " + n + " vectors for " + started.size + " texts"
              )
            )
          case Left(f) if !f.retryable && started.size > 1 =>
            // PB2: a permanent failure of a call with more than one unit is not attributed to any
            // unit. Each unit below its attempt limit returns to PENDING, marked to be sent alone.
            isolate(rid, gid, started, String.valueOf(f.reason))
          case Left(f) =>
            // A transient failure is applied to every unit of the batch (P8-L1). A permanent
            // failure here is a single-unit call's: that unit's own failure, never sent again in
            // the run. The detail names the batch size of a multi-unit batch.
            val scope =
              if (started.size > 1)
                "batch-level failure applied to all " + started.size + " units of the batch: "
              else ""
            started.map { item =>
              val code = if (f.retryable) "provider-transient" else "provider-permanent"
              val detail =
                if (f.retryable && item.attempts >= item.maxAttempts)
                  "retry limit " + item.maxAttempts + " reached: " + scope + f.reason
                else scope + String.valueOf(f.reason)
              fail(rid, gid, item, permanent = !f.retryable, code, detail)
            }
        }
        finished.foreach(queue.put)
        current = current ++ finished.map(i => i.vectorKey -> i)
      }
    }

    val finalItems = current.values.toVector.sortBy(_.vectorKey)
    val processingRejections = finalItems.collect {
      case i if i.state == QueueState.FailedPermanent || i.state == QueueState.FailedRetryable =>
        val last = i.failures.lastOption.getOrElse(FailureRecord(i.attempts, true, "unknown", ""))
        Rejection(
          Some(index.name),
          Some(i.logicalDocumentId),
          Some(i.chunkOrdinal),
          Some(i.vectorKey),
          last.code,
          last.detail,
          permanent = i.state == QueueState.FailedPermanent,
          attempts = i.attempts
        )
    }

    // Commit: validate, then update the live set and swap the selection, or block.
    val notDone = finalItems.filterNot(i =>
      i.state == QueueState.Succeeded || i.state == QueueState.SkippedCurrent
    )
    val blockers =
      (if (input.inputRejections.nonEmpty)
         Vector(input.inputRejections.size.toString + " input units of this index were rejected")
       else Vector()) ++
        (if (notDone.nonEmpty)
           Vector("incomplete: " + notDone.size + " units of this index were not embedded")
         else Vector())
    var revisionsRetired = 0
    var selectedChanged = 0
    var metadataUpdated = 0
    val outcome: CommitOutcome =
      if (blockers.nonEmpty) block(rid, gid, blockers, CommitOutcome.BlockCode.Incomplete)
      else if (input.eligible.isEmpty) CommitOutcome.Unchanged
      else {
        val prev = if (store.exists(gid)) store.live(gid) else LiveSet.empty
        val prevByChunk = prev.byChunk
        // PB1: each eligible unit keeps the chunk's effective metadata or references a new
        // metadata record holding its own metadata and provenance. The reference is the SHA-256
        // of the record's bytes, so it is known before the record is written.
        val decided = input.eligible.map(p => p -> metadataDecision(gid, prevByChunk, p))
        val records: Map[String, MetadataRecord] = decided.collect {
          case (p, MetadataDecision.Update) =>
            p.key -> MetadataRecord(
              p.key,
              p.unit.logicalChunk,
              p.unit.contentRevision,
              fpId,
              p.metadata,
              p.unit.provenance
            )
        }.toMap
        val expected = decided.map { case (p, d) =>
          LiveEntry(
            p.unit.logicalChunk,
            p.key,
            p.unit.contentRevision,
            d match {
              case MetadataDecision.Keep(ref) => ref
              case MetadataDecision.Update    => Some(MetadataRecord.refOf(records(p.key)))
            }
          )
        }
        val retiredNow = expected
          .flatMap { e =>
            prevByChunk
              .get(e.chunk)
              .filter(_.vectorKey != e.vectorKey)
              .map(old =>
                RetiredEntry(old.chunk, old.vectorKey, old.contentRevision, e.vectorKey, rid)
              )
          }
          .sortBy(_.chunk)
        // PB3 candidate membership. The selected generation's in-place update keeps every live
        // chunk absent from the input (documented retention). For any other target the candidate
        // is exactly this run's eligible units plus the selected generation's chunks absent from
        // this run's input, taken from the target's committed live set (F1 then requires the
        // selected generation's vector key, PB5). Any other chunk in the target's persisted live
        // set, such as one left by a run interrupted between its commit and its selection, is a
        // leftover: it is excluded from the candidate (its vector file stays) and recorded as an
        // event. In the in-place update the carried entries are the selected generation's own
        // served entries, so they already have the served vector identity.
        val expectedChunks = expected.map(_.chunk).toSet
        val carriedFromTarget: Vector[LiveEntry] =
          if (targetIsSelected) prev.entries.filterNot(e => expectedChunks.contains(e.chunk))
          else absent.flatMap(prevByChunk.get)
        val coverageCandidate = (expected ++ carriedFromTarget).sortBy(_.chunk)
        val leftovers: Vector[LiveEntry] =
          if (targetIsSelected) Vector.empty
          else {
            val kept = coverageCandidate.map(_.chunk).toSet
            prev.entries.filterNot(e => kept.contains(e.chunk)).sortBy(_.chunk)
          }
        leftovers.foreach { l =>
          events.append(
            LocalEvent(
              rid,
              "plan",
              "leftover-excluded",
              Some(index.name),
              Some(gid.value),
              Some(l.vectorKey),
              detail = Some(
                l.chunk.toString + " " + l.contentRevision + " is in the target's persisted " +
                  "live set but in neither this run's input nor the selected generation; it is " +
                  "excluded from the candidate and never served, and its vector file is kept"
              )
            )
          )
        }
        val selectable = store.info(gid).exists(_.selectable)
        // F1: a switch to a different generation starts from what is being served. The candidate
        // must cover every chunk live in the selected generation, and a chunk absent from this
        // run's input must be carried under the selected generation's vector key (PB5: identity,
        // which implies the revision), so the switch never drops a chunk and never serves a
        // superseded revision or vector identity. The pre-check in `processIndex` evaluated the
        // same rule before embedding; this check stays as defence in depth.
        val relativeProblems =
          if (targetIsSelected) Vector.empty[String]
          else
            selectedBefore.toVector.flatMap { s =>
              coverageProblems(s.generationId, selectedLive, coverageCandidate, input.uniqueChunks)
            }
        // Carried-metadata reconciliation (order P8-S11), the same computation as the pre-check
        // in `processIndex`: a carried chunk whose source-document fields differ from the
        // selected generation's references a new create-only metadata record of the target
        // instead of its committed one. Only for a switch whose coverage holds; the in-place
        // update of the selected generation carries its own served entries. The reconciled
        // entries are part of the candidate, so validation, the PB3 manifest and `select` cover
        // their record references like any PB1 record.
        val reconciliation: Either[Vector[String], Vector[Reconciled]] =
          if (targetIsSelected || relativeProblems.nonEmpty) Right(Vector.empty)
          else
            selectedBefore.fold[Either[Vector[String], Vector[Reconciled]]](Right(Vector.empty)) {
              s => reconcileCarried(rid, gid, fp, s.generationId, selectedLive, carriedFromTarget)
            }
        val reconciled: Vector[Reconciled] = reconciliation.getOrElse(Vector.empty)
        val reconciledByChunk = reconciled.map(r => r.entry.chunk -> r.entry).toMap
        val carried = carriedFromTarget.map(c => reconciledByChunk.getOrElse(c.chunk, c))
        val entries = (expected ++ carried).sortBy(_.chunk)
        val liveChanged = entries != prev.entries.sortBy(_.chunk)
        // Unchanged also requires the recorded manifest to match live.json; otherwise (a crash
        // between the live.json and generation.json writes) the live set is validated and
        // recommitted, which records its manifest again.
        if (
          !liveChanged && records.isEmpty && targetIsSelected && selectable &&
          store.manifestHolds(gid)
        )
          CommitOutcome.Unchanged
        else if (relativeProblems.nonEmpty)
          block(rid, gid, relativeProblems, CommitOutcome.BlockCode.IncompleteRelativeToSelected)
        else if (reconciliation.isLeft)
          block(
            rid,
            gid,
            reconciliation.swap.getOrElse(Vector.empty),
            CommitOutcome.BlockCode.CarriedMetadataUnreconcilable
          )
        else {
          // PB1: metadata records are written create-only before validation, like vectors. A
          // record left by a blocked commit stays on disk and is never served. The reconciled
          // records of carried chunks (P8-S11) are written the same way.
          val toWrite =
            (records.toVector ++ reconciled.map(r => r.entry.vectorKey -> r.record)).sortBy(_._1)
          val recordProblems = toWrite.flatMap { case (_, r) =>
            store.writeMetadataRecord(gid, fp, r).left.toOption
          }
          val problems =
            if (recordProblems.nonEmpty) recordProblems
            else store.validateLiveSet(gid, fp, entries, expected ++ reconciled.map(_.entry))
          if (problems.nonEmpty) block(rid, gid, problems, CommitOutcome.BlockCode.ValidationFailed)
          else {
            store.commit(gid, rid, LiveSet(entries, prev.retired ++ retiredNow))
            // The intended manifest of this commit; `select` requires the persisted generation to
            // match it. The `generation-validated` event below is the first event-clock read after
            // `live.json` is written, between the commit and the selection swap.
            val intended = GenerationManifest.of(gid, rid, entries)
            events.append(
              LocalEvent(
                rid,
                "validate",
                "generation-validated",
                Some(index.name),
                Some(gid.value),
                counts = Vector("liveVectors" -> entries.size.toLong)
              )
            )
            retiredNow.foreach { r =>
              events.append(
                LocalEvent(
                  rid,
                  "validate",
                  "revision-retired",
                  Some(index.name),
                  Some(gid.value),
                  Some(r.vectorKey),
                  detail = Some(
                    r.chunk.toString + " " + r.contentRevision + " replaced by " + r.replacedByKey
                  )
                )
              )
            }
            expected.filter(e => records.contains(e.vectorKey)).foreach { e =>
              events.append(
                LocalEvent(
                  rid,
                  "validate",
                  "metadata-updated",
                  Some(index.name),
                  Some(gid.value),
                  Some(e.vectorKey),
                  detail = Some(
                    e.chunk.toString + " " + e.contentRevision + " now serves metadata record " +
                      e.metadataRecord.getOrElse("") + "; its vector file is unchanged and no " +
                      "provider call was made"
                  )
                )
              )
            }
            reconciled.sortBy(_.entry.chunk).foreach { r =>
              events.append(
                LocalEvent(
                  rid,
                  "validate",
                  "carried-metadata-reconciled",
                  Some(index.name),
                  Some(gid.value),
                  Some(r.entry.vectorKey),
                  detail = Some(
                    r.entry.chunk.toString + " " + r.entry.contentRevision + " is carried from " +
                      "the target and now serves metadata record " +
                      r.entry.metadataRecord.getOrElse("") + " with the source-document fields " +
                      "of selected generation " +
                      selectedBefore.map(_.generationId.value).getOrElse("none") +
                      "; its vector file is unchanged and no provider call was made"
                  )
                )
              )
            }
            revisionsRetired = retiredNow.size
            metadataUpdated = records.size + reconciled.size
            if (targetIsSelected) CommitOutcome.LiveSetUpdated
            else
              store.select(gid, rid, Some(intended)) match {
                case Right(_) =>
                  selectedChanged = 1
                  events.append(
                    LocalEvent(
                      rid,
                      "select",
                      "generation-selected",
                      Some(index.name),
                      Some(gid.value),
                      detail = Some(
                        "previous " + selectedBefore.map(_.generationId.value).getOrElse("none")
                      )
                    )
                  )
                  CommitOutcome.Selected
                case Left(reason) =>
                  block(rid, gid, Vector(reason), CommitOutcome.BlockCode.SelectRefused)
              }
          }
        }
      }

    val counts = IngestionCounts(
      inputUnits = input.inputUnits,
      uniqueUnits = input.uniqueChunks.size,
      duplicateInputs = input.duplicateInputs,
      alreadyCurrent = alreadyCurrent,
      embeddingCalls = embeddingCalls,
      vectorsWritten = vectorsWritten,
      rejected = input.inputRejections.size + processingRejections.size,
      generationsCreated = generationsCreated,
      selectedGenerationChanged = selectedChanged,
      reusedVectors = reusedVectors,
      revisionsRetired = revisionsRetired,
      absentFromInput = absent.size,
      metadataUpdated = metadataUpdated
    )
    events.append(
      LocalEvent(
        rid,
        "run",
        "index-finished",
        Some(index.name),
        Some(gid.value),
        counts = counts.asPairs,
        detail = Some(outcome.wire)
      )
    )
    val report = IndexReport(
      index,
      Some(fpId),
      Some(gid.value),
      selectedBefore.map(_.generationId.value),
      store.selected(index).map(_.generationId.value),
      outcome,
      counts,
      absent
    )
    (report, processingRejections)
  }

  /** PB2: the units of a multi-unit call that failed permanently. A unit below its attempt limit
    * returns to `PENDING`, marked `sendAlone`, with a non-permanent failure record of code
    * `IsolationFailureCode`; a unit at its limit fails permanently with the batch-level detail
    * (decision F3, kept as the fallback).
    */
  private def isolate(
      rid: String,
      gid: GenerationId,
      started: Vector[QueueItem],
      reason: String
  ): Vector[QueueItem] = {
    val scope = "batch-level failure applied to all " + started.size + " units of the batch: "
    val (alone, atLimit) = started.partition(i => i.attempts < i.maxAttempts)
    events.append(
      LocalEvent(
        rid,
        "embed",
        "batch-failure-isolated",
        Some(gid.logicalIndex.name),
        Some(gid.value),
        counts = Vector(
          "units" -> started.size.toLong,
          "sentAloneNext" -> alone.size.toLong,
          "failedAtAttemptLimit" -> atLimit.size.toLong
        ),
        detail = Some(truncate("provider-permanent: " + reason))
      )
    )
    started.map { item =>
      if (item.attempts < item.maxAttempts) {
        val d = truncate(scope + reason)
        events.append(
          LocalEvent(
            rid,
            "embed",
            "unit-requeued-alone",
            Some(item.logicalIndex.name),
            Some(gid.value),
            Some(item.vectorKey),
            counts = Vector("attempts" -> item.attempts.toLong),
            detail = Some(IsolationFailureCode + ": " + d)
          )
        )
        item.copy(
          state = QueueState.Pending,
          sendAlone = true,
          failures = item.failures :+ FailureRecord(
            item.attempts,
            permanent = false,
            IsolationFailureCode,
            d
          )
        )
      } else fail(rid, gid, item, permanent = true, "provider-permanent", scope + reason)
    }
  }

  private def block(
      rid: String,
      gid: GenerationId,
      problems: Vector[String],
      code: String
  ): CommitOutcome = {
    val shown =
      if (problems.size > 20) problems.take(20) :+ ("and " + (problems.size - 20) + " more")
      else problems
    if (store.exists(gid)) store.recordValidationFailure(gid, rid, shown)
    events.append(
      LocalEvent(
        rid,
        "validate",
        "generation-validation-failed",
        Some(gid.logicalIndex.name),
        Some(gid.value),
        detail = Some(truncate(code + ": " + shown.mkString("; ")))
      )
    )
    CommitOutcome.Blocked(shown, code)
  }

  private def fail(
      rid: String,
      gid: GenerationId,
      item: QueueItem,
      permanent: Boolean,
      code: String,
      detail: String
  ): QueueItem = {
    val d = truncate(detail)
    events.append(
      LocalEvent(
        rid,
        "embed",
        if (permanent) "unit-failed-permanent" else "unit-failed-retryable",
        Some(item.logicalIndex.name),
        Some(gid.value),
        Some(item.vectorKey),
        counts = Vector("attempts" -> item.attempts.toLong),
        detail = Some(code + ": " + d)
      )
    )
    item.copy(
      state = if (permanent) QueueState.FailedPermanent else QueueState.FailedRetryable,
      failures = item.failures :+ FailureRecord(item.attempts, permanent, code, d)
    )
  }
}

object EmbeddingIngestion {

  /** Longest detail text kept in a record. */
  val MaxDetailChars: Int = 512

  /** PB2: the code of the non-permanent failure record of a unit returned to `PENDING` after a
    * permanent failure of a multi-unit call (it is never a rejection code).
    */
  val IsolationFailureCode: String = "provider-permanent-batch"

  /** PB1: what the commit does with a unit's metadata. */
  private[embedding] sealed abstract class MetadataDecision

  private[embedding] object MetadataDecision {

    /** The unit's metadata equals the effective one; the entry keeps `ref` (None: the vector's). */
    final case class Keep(ref: Option[String]) extends MetadataDecision

    /** The unit's metadata differs; the entry references a new metadata record. */
    case object Update extends MetadataDecision
  }

  private[embedding] def truncate(s: String): String = {
    val t = String.valueOf(s)
    if (t.length <= MaxDetailChars) t else t.substring(0, MaxDetailChars) + "..."
  }

  /** Problems with switching the selection from `selected` to a generation whose merged candidate
    * live set is `candidate`. Every chunk live in `selectedLive` must be live in the candidate. A
    * chunk absent from `inputChunks` (a carried chunk) must be live there under the selected
    * generation's vector key, so at its vector identity and not only its content revision (PB5).
    * The key is core `chk1` over the logical document ID, logical index name, `documentType`,
    * ordinal and content revision, and does not depend on the fingerprint, so an equal key implies
    * the same revision and the same key-bearing fields. A chunk in the input may carry a new
    * revision or key. Empty means the switch may proceed to validation.
    */
  private[embedding] def coverageProblems(
      selected: GenerationId,
      selectedLive: Map[LogicalChunk, LiveEntry],
      candidate: Vector[LiveEntry],
      inputChunks: Set[LogicalChunk]
  ): Vector[String] = {
    val byChunk = candidate.map(e => e.chunk -> e).toMap
    selectedLive.values.toVector.sortBy(_.chunk).flatMap { s =>
      byChunk.get(s.chunk) match {
        case None =>
          Vector(
            CommitOutcome.BlockCode.IncompleteRelativeToSelected + ": " + s.chunk +
              " is live in selected generation " + selected + " at " + s.contentRevision +
              " but is missing from the candidate"
          )
        case Some(c) if !inputChunks.contains(s.chunk) && c.contentRevision != s.contentRevision =>
          Vector(
            CommitOutcome.BlockCode.IncompleteRelativeToSelected + ": " + s.chunk +
              " is absent from this run's input and the candidate holds " + c.contentRevision +
              ", not the selected generation's " + s.contentRevision
          )
        case Some(c) if !inputChunks.contains(s.chunk) && c.vectorKey != s.vectorKey =>
          Vector(
            CommitOutcome.BlockCode.IncompleteRelativeToSelected + ": " + s.chunk +
              " is absent from this run's input and the candidate holds it under vector key " +
              c.vectorKey + ", not the selected generation's " + s.vectorKey +
              " (same content revision " + s.contentRevision + "; another vector identity)"
          )
        case Some(_) => Vector.empty
      }
    }
  }

  private[embedding] def sortRejections(rs: Vector[Rejection]): Vector[Rejection] =
    rs.sortBy(r =>
      (
        r.logicalIndex.getOrElse(""),
        r.logicalDocumentId.getOrElse(""),
        r.chunkOrdinal.getOrElse(-1),
        r.code,
        r.detail,
        r.vectorKey.getOrElse("")
      )
    )

  private[embedding] final case class Planned(
      unit: EmbeddingWorkUnit,
      key: String,
      metadata: VectorMetadata
  )

  /** A carried entry reconciled to the selected generation's source-document fields (P8-S11): the
    * target's committed entry, the entry that references the composed record, and the record.
    */
  private[embedding] final case class Reconciled(
      previous: LiveEntry,
      entry: LiveEntry,
      record: MetadataRecord
  )

  private[embedding] final case class IndexInput(
      inputUnits: Int,
      uniqueChunks: Set[LogicalChunk],
      duplicateInputs: Int,
      inputRejections: Vector[Rejection],
      eligible: Vector[Planned]
  )

  private[embedding] object IndexInput {
    val empty: IndexInput = IndexInput(0, Set.empty, 0, Vector.empty, Vector.empty)
  }

  private[embedding] final case class Classified(
      inputRejections: Vector[Rejection],
      perIndex: Map[LogicalIndex, IndexInput]
  )
}
