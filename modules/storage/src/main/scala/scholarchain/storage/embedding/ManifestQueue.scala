package scholarchain.storage.embedding

// LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7
// vector/object/RunLedger ports are NOT YET PUBLISHED.

import java.nio.file.Path

/** Queue item states.
  *
  * {{{
  * PENDING --attempt--> IN_PROGRESS --vector written or already present--> SUCCEEDED
  *                          |--transient failure--> FAILED_RETRYABLE --attempt--> IN_PROGRESS ...
  *                          |--permanent failure--> FAILED_PERMANENT
  * planning: already current in the selected generation -> SKIPPED_CURRENT
  * planning: identical vector already stored in the target generation -> SUCCEEDED (reused)
  * resume:   IN_PROGRESS (stale, its process is gone) -> PENDING, attempts kept
  * PB2:      IN_PROGRESS --permanent failure of a call with > 1 unit, attempts < maxAttempts-->
  *           PENDING with sendAlone = true (the unit is sent alone from then on in the run)
  * }}}
  * SUCCEEDED, SKIPPED_CURRENT and FAILED_PERMANENT are terminal for the run. FAILED_RETRYABLE with
  * `attempts == maxAttempts` is terminal too (retry limit reached) and is reported as a transient
  * rejection.
  */
sealed abstract class QueueState(val wire: String) {
  override def toString: String = wire
}

object QueueState {
  case object Pending extends QueueState("PENDING")
  case object InProgress extends QueueState("IN_PROGRESS")
  case object Succeeded extends QueueState("SUCCEEDED")
  case object SkippedCurrent extends QueueState("SKIPPED_CURRENT")
  case object FailedRetryable extends QueueState("FAILED_RETRYABLE")
  case object FailedPermanent extends QueueState("FAILED_PERMANENT")

  val all: Vector[QueueState] =
    Vector(Pending, InProgress, Succeeded, SkippedCurrent, FailedRetryable, FailedPermanent)

  def fromWire(wire: String): Option[QueueState] = all.find(_.wire == wire)
}

/** One recorded failed attempt. `attempt` is 0 for a rejection decided before any provider call. */
final case class FailureRecord(attempt: Int, permanent: Boolean, code: String, detail: String)

/** One durable queue item: one unique unit of one run, addressed by its vector key.
  *
  * `sendAlone` (PB2, P8-L2) marks a unit returned to `PENDING` by a permanent failure of a call
  * with more than one unit: every later attempt of the unit in this run is a single-unit call. It
  * is written to the item file only when true, so an item without it keeps its P8-L1 bytes.
  */
final case class QueueItem(
    runId: String,
    logicalIndex: LogicalIndex,
    fingerprintId: String,
    vectorKey: String,
    logicalDocumentId: String,
    chunkOrdinal: Int,
    contentRevision: String,
    state: QueueState,
    attempts: Int,
    maxAttempts: Int,
    reused: Boolean,
    failures: Vector[FailureRecord],
    sendAlone: Boolean = false
) {

  /** Whether another attempt may be made in this run. */
  def runnable: Boolean =
    (state == QueueState.Pending || state == QueueState.FailedRetryable) && attempts < maxAttempts

  def terminal: Boolean = !runnable && state != QueueState.InProgress
}

/** The run manifest: what the run was asked to do, so a resume can prove it has the same input. */
final case class RunManifest(
    runId: String,
    inputDigest: String,
    bounds: IngestionBounds,
    fingerprints: Vector[(String, String)],
    inputUnits: Int
)

/** The durable manifest queue of one run, under `<state>/runs/<runId>/`:
  * {{{
  * manifest.json
  * queue/<logical index>/chk1_<hex>.json     one file per item, replaced atomically on each change
  * }}}
  * Items carry no time field, so equal inputs give byte-identical queue files.
  */
final class ManifestQueue(stateDir: Path, runId: String) {

  private val runDir = stateDir.resolve("runs").resolve(runId)
  private def manifestPath = runDir.resolve("manifest.json")
  private def itemPath(index: LogicalIndex, key: String) =
    runDir.resolve("queue").resolve(index.name).resolve(VectorKey.fileName(key))

  def readManifest(): Option[RunManifest] =
    LocalFiles.readJsonIfExists(manifestPath).map { v =>
      val o = v
      val b = o("bounds")
      RunManifest(
        LocalFiles.str(o, "runId"),
        LocalFiles.str(o, "inputDigest"),
        IngestionBounds(
          LocalFiles.int(b, "maxUnitsPerRun"),
          LocalFiles.int(b, "maxBatchSize"),
          LocalFiles.int(b, "maxTextBytes"),
          LocalFiles.int(b, "maxAttempts")
        ),
        o("fingerprints").arr.toVector.map { x =>
          LocalFiles.str(x, "logicalIndex") -> LocalFiles.str(x, "fingerprintId")
        },
        LocalFiles.int(o, "inputUnits")
      )
    }

  def writeManifest(m: RunManifest): Unit =
    LocalFiles.writeJson(
      manifestPath,
      ujson.Obj(
        "schemaVersion" -> "p8l1-local-run-manifest-v1",
        "label" -> LocalPreparation.FileLabel,
        "runId" -> m.runId,
        "inputDigest" -> m.inputDigest,
        "bounds" -> m.bounds.toJson,
        "fingerprints" -> ujson.Arr.from(m.fingerprints.map { case (i, f) =>
          ujson.Obj("logicalIndex" -> i, "fingerprintId" -> f)
        }),
        "inputUnits" -> m.inputUnits
      )
    )

  def get(index: LogicalIndex, key: String): Option[QueueItem] =
    LocalFiles.readJsonIfExists(itemPath(index, key)).map(fromJson)

  def put(item: QueueItem): Unit =
    LocalFiles.writeJson(itemPath(item.logicalIndex, item.vectorKey), toJson(item))

  /** Every item of `index`, sorted by vector key. */
  def items(index: LogicalIndex): Vector[QueueItem] =
    LocalFiles
      .jsonFiles(runDir.resolve("queue").resolve(index.name))
      .map(p => fromJson(LocalFiles.readJson(p)))
      .sortBy(_.vectorKey)

  /** Returns every stale `IN_PROGRESS` item to `PENDING`, keeping its attempt count. Call only
    * while holding the state lock, which proves the process that set them is gone.
    */
  def requeueStale(): Vector[QueueItem] =
    LogicalIndex.all.flatMap { index =>
      items(index).filter(_.state == QueueState.InProgress).map { item =>
        val back = item.copy(state = QueueState.Pending)
        put(back)
        back
      }
    }

  private def toJson(i: QueueItem): ujson.Obj = {
    val o = itemJson(i)
    if (i.sendAlone) o("sendAlone") = true
    o
  }

  private def itemJson(i: QueueItem): ujson.Obj = ujson.Obj(
    "schemaVersion" -> "p8l1-local-queue-item-v1",
    "label" -> LocalPreparation.FileLabel,
    "runId" -> i.runId,
    "logicalIndex" -> i.logicalIndex.name,
    "fingerprintId" -> i.fingerprintId,
    "vectorKey" -> i.vectorKey,
    "logicalDocumentId" -> i.logicalDocumentId,
    "chunkOrdinal" -> i.chunkOrdinal,
    "contentRevision" -> i.contentRevision,
    "state" -> i.state.wire,
    "attempts" -> i.attempts,
    "maxAttempts" -> i.maxAttempts,
    "reused" -> i.reused,
    "failures" -> ujson.Arr.from(i.failures.map { f =>
      ujson.Obj(
        "attempt" -> f.attempt,
        "permanent" -> f.permanent,
        "code" -> f.code,
        "detail" -> f.detail
      )
    })
  )

  private def fromJson(v: ujson.Value): QueueItem = {
    val o = v
    QueueItem(
      LocalFiles.str(o, "runId"),
      LogicalIndex
        .fromName(LocalFiles.str(o, "logicalIndex"))
        .getOrElse(throw new LocalStateCorrupt("unknown logical index in a queue item")),
      LocalFiles.str(o, "fingerprintId"),
      LocalFiles.str(o, "vectorKey"),
      LocalFiles.str(o, "logicalDocumentId"),
      LocalFiles.int(o, "chunkOrdinal"),
      LocalFiles.str(o, "contentRevision"),
      QueueState
        .fromWire(LocalFiles.str(o, "state"))
        .getOrElse(throw new LocalStateCorrupt("unknown queue state")),
      LocalFiles.int(o, "attempts"),
      LocalFiles.int(o, "maxAttempts"),
      LocalFiles.bool(o, "reused"),
      o("failures").arr.toVector.map { x =>
        val f = x
        FailureRecord(
          LocalFiles.int(f, "attempt"),
          LocalFiles.bool(f, "permanent"),
          LocalFiles.str(f, "code"),
          LocalFiles.str(f, "detail")
        )
      },
      o.obj.get("sendAlone") match {
        case Some(ujson.Bool(b)) => b
        case None                => false
        case _                   => throw new LocalStateCorrupt("sendAlone must be a boolean")
      }
    )
  }
}
