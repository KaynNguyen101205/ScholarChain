package scholarchain.storage.embedding

// LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7
// vector/object/RunLedger ports are NOT YET PUBLISHED.

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.time.Instant

/** The time source of the event log. Inject a fixed clock in tests. */
trait EventClock {
  def now(): Instant
}

object EventClock {
  val system: EventClock = new EventClock {
    def now(): Instant = Instant.now()
  }

  def fixed(instant: Instant): EventClock = new EventClock {
    def now(): Instant = instant
  }
}

/** One local event. `counts` keep their given order. */
final case class LocalEvent(
    runId: String,
    stage: String,
    eventType: String,
    logicalIndex: Option[String] = None,
    generationId: Option[String] = None,
    vectorKey: Option[String] = None,
    counts: Vector[(String, Long)] = Vector.empty,
    detail: Option[String] = None
)

/** The local event log: `<state>/events/<runId>.jsonl`, one JSON object per line, appended.
  *
  * Every line carries `label` = `LOCAL-ONLY, RunLedger-compatible, not the Phase 7 RunLedger
  * contract`, the run ID, a per-file sequence number, the stage, the event type, optional logical
  * index, generation and vector key, counts and a detail text, and `recordedAt` from the injected
  * clock. `recordedAt` is the only time field; determinism comparisons exclude it
  * (`LocalEventLog.TimeFields`). A crash can leave a torn last line; `read` skips a line that does
  * not parse and reports the number skipped. Before the next append a `\n` is written after a torn
  * line, so the next event stays parseable, and the next sequence number is one past the largest
  * parsed sequence and at least the line count, so a skipped line never causes a repeated number.
  */
final class LocalEventLog(stateDir: Path, clock: EventClock) {

  private def file(runId: String): Path = stateDir.resolve("events").resolve(runId + ".jsonl")

  private var sequences = Map.empty[String, Long]

  private def nextSequence(runId: String): Long = {
    val next = sequences.getOrElse(runId, LocalEventLog.nextSequenceOnDisk(stateDir, runId))
    sequences = sequences.updated(runId, next + 1)
    next
  }

  def append(event: LocalEvent): Unit = {
    val line = ujson.Obj(
      "label" -> LocalEventLog.Label,
      "schemaVersion" -> LocalEventLog.SchemaVersion,
      "runId" -> event.runId,
      "sequence" -> nextSequence(event.runId).toDouble,
      "recordedAt" -> clock.now().toString,
      "stage" -> event.stage,
      "eventType" -> event.eventType,
      "logicalIndex" -> LocalFiles.opt(event.logicalIndex),
      "generationId" -> LocalFiles.opt(event.generationId),
      "vectorKey" -> LocalFiles.opt(event.vectorKey),
      "counts" -> ujson.Obj.from(event.counts.map { case (k, n) => k -> ujson.Num(n.toDouble) }),
      "detail" -> LocalFiles.opt(event.detail)
    )
    LocalFiles.appendLine(file(event.runId), ujson.write(line))
  }
}

object LocalEventLog {
  val Label = "LOCAL-ONLY, RunLedger-compatible, not the Phase 7 RunLedger contract"
  val SchemaVersion = "p8l1-local-event-v1"

  /** Fields to drop before comparing two logs for determinism. */
  val TimeFields: Set[String] = Set("recordedAt")

  /** The parsed events of `runId` and the number of unparseable lines skipped. */
  def read(stateDir: Path, runId: String): (Vector[ujson.Obj], Int) = {
    val f = stateDir.resolve("events").resolve(runId + ".jsonl")
    if (!Files.isRegularFile(f)) (Vector.empty, 0)
    else {
      val lines = new String(Files.readAllBytes(f), StandardCharsets.UTF_8)
        .split("\n", -1)
        .toVector
        .filter(_.nonEmpty)
      val parsed = lines.map { l =>
        try
          ujson.read(l) match {
            case o: ujson.Obj => Some(o)
            case _            => None
          }
        catch { case scala.util.control.NonFatal(_) => None }
      }
      (parsed.flatten, parsed.count(_.isEmpty))
    }
  }

  /** The sequence number of the next event appended to `runId`'s log: one past the largest parsed
    * sequence, and never less than the number of non-empty lines (parsed plus skipped), so a torn
    * or unparseable line consumes a number and no sequence is ever repeated.
    */
  private[embedding] def nextSequenceOnDisk(stateDir: Path, runId: String): Long = {
    val (events, skipped) = read(stateDir, runId)
    val maxParsed = events.flatMap { e =>
      e.value.get("sequence") match {
        case Some(ujson.Num(n)) if n >= 0 && n == math.floor(n) => Some(n.toLong)
        case _                                                  => None
      }
    }
    val pastMax = if (maxParsed.isEmpty) 0L else maxParsed.max + 1
    math.max(pastMax, events.size.toLong + skipped)
  }

  /** `event` without its time fields, for determinism comparisons. */
  def withoutTime(event: ujson.Obj): ujson.Obj =
    ujson.Obj.from(event.value.iterator.filterNot { case (k, _) => TimeFields.contains(k) })
}
