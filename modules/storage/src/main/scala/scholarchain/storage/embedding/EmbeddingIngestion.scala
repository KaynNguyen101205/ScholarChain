package scholarchain.storage.embedding

// LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7
// vector/object/RunLedger ports are NOT YET PUBLISHED.

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.security.MessageDigest

import scala.util.control.NonFatal

import scholarchain.domain.{IdHash, RunId}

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
    absentFromInput: Int = 0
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
    absentFromInput + o.absentFromInput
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
    "absentFromInput" -> absentFromInput.toLong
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
    val fp = provider.fingerprint
    val fpId = fp.id
    val gid = GenerationId(index, fpId)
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
    val alreadyCurrent = planned.count(_.state == QueueState.SkippedCurrent)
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
      runnable.grouped(batchSize).foreach { batch =>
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
          case Left(f) =>
            // F3 (documented decision): a batch-level failure is applied to every unit of the
            // batch; a permanent one is not isolated by re-sending the units one at a time, so a
            // permanent failure stays exactly 1 attempt. The detail names the batch size.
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
    val outcome: CommitOutcome =
      if (blockers.nonEmpty) block(rid, gid, blockers, CommitOutcome.BlockCode.Incomplete)
      else if (input.eligible.isEmpty) CommitOutcome.Unchanged
      else {
        val prev = if (store.exists(gid)) store.live(gid) else LiveSet.empty
        val prevByChunk = prev.byChunk
        val expected =
          input.eligible.map(p => LiveEntry(p.unit.logicalChunk, p.key, p.unit.contentRevision))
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
        val carried: Vector[LiveEntry] =
          if (targetIsSelected) prev.entries.filterNot(e => expectedChunks.contains(e.chunk))
          else absent.flatMap(prevByChunk.get)
        val entries = (expected ++ carried).sortBy(_.chunk)
        val leftovers: Vector[LiveEntry] =
          if (targetIsSelected) Vector.empty
          else {
            val kept = entries.map(_.chunk).toSet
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
        val liveChanged = entries != prev.entries.sortBy(_.chunk)
        val selectable = store.info(gid).exists(_.selectable)
        // F1: a switch to a different generation starts from what is being served. The candidate
        // must cover every chunk live in the selected generation, and a chunk absent from this
        // run's input must be carried under the selected generation's vector key (PB5: identity,
        // which implies the revision), so the switch never drops a chunk and never serves a
        // superseded revision or vector identity.
        val relativeProblems =
          if (targetIsSelected) Vector.empty[String]
          else
            selectedBefore.toVector.flatMap { s =>
              coverageProblems(s.generationId, selectedLive, entries, input.uniqueChunks)
            }
        // Unchanged also requires the recorded manifest to match live.json; otherwise (a crash
        // between the live.json and generation.json writes) the live set is validated and
        // recommitted, which records its manifest again.
        if (!liveChanged && targetIsSelected && selectable && store.manifestHolds(gid))
          CommitOutcome.Unchanged
        else if (relativeProblems.nonEmpty)
          block(rid, gid, relativeProblems, CommitOutcome.BlockCode.IncompleteRelativeToSelected)
        else {
          val problems = store.validateLiveSet(gid, fp, entries, expected)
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
            revisionsRetired = retiredNow.size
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
