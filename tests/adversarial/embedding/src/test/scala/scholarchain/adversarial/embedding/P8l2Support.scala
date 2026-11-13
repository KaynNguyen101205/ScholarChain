package scholarchain.adversarial.embedding

// Independent test-engineer helpers for work order P8-T5 (local order P8-L2).
//
// Written from docs/agent-runs/phase-08/p8-l2/001-orchestrator-plan-and-frozen-expectations.md
// (sections 3 and 4) and the public storage API only. They compile against symbols that exist at
// HEAD eed8da8, so a "before" run fails on behaviour, not on compilation: the new count
// `metadataUpdated` is read from `IngestionReport.toJson` by key, and an absent key is a failed
// expectation, never a default of 0.

import java.nio.file.Path

import scholarchain.domain.RunId
import scholarchain.storage.embedding._

import Emb._

object P8l2 {

  /** Collects every failed expectation of one test, so a report names all of them at once. */
  final class Checks {
    private val failed = Vector.newBuilder[String]
    def apply(ok: Boolean, what: => String): Unit = if (!ok) failed += what
    def same[A](actual: A, expected: A, what: String): Unit =
      if (actual != expected) failed += what + ": expected " + expected + ", got " + actual
    def done(context: => String): Unit = {
      val f = failed.result()
      if (f.nonEmpty) throw new AssertionError(f.mkString("", "\n", "\n") + context)
    }
  }

  /** The JSON counts object of the whole invocation, or of one index when `index` is given. */
  private def countsJson(report: IngestionReport, index: Option[LogicalIndex]): ujson.Obj = {
    val j = report.toJson
    index match {
      case None    => j("overall").obj
      case Some(i) =>
        j("indexes").arr
          .find(_("logicalIndex").str == i.name)
          .map(_("counts").obj)
          .getOrElse(throw new AssertionError("no index entry " + i.name + " in the report JSON"))
    }
  }

  /** A count read by key from `report.toJson`; `None` when the key is absent. */
  def count(
      report: IngestionReport,
      key: String,
      index: Option[LogicalIndex] = None
  ): Option[Long] =
    countsJson(report, index).value.get(key).map(_.num.toLong)

  /** Checks a count by key in `overall` and in the index entry, treating absence as a failure. */
  def countIs(
      c: Checks,
      report: IngestionReport,
      key: String,
      expected: Long,
      index: LogicalIndex
  ): Unit = {
    c.same(count(report, key), Some(expected), "overall." + key)
    c.same(count(report, key, Some(index)), Some(expected), index.name + ".counts." + key)
  }

  /** True for the per-run files, which the frozen byte-identity rows exclude. */
  def perRun(relative: String): Boolean =
    relative.startsWith("events/") || relative.startsWith("runs/") ||
      relative.startsWith("queue/")

  /** Content digests of every file outside `events/`, `runs/` and `queue/`. */
  def outsidePerRun(dir: Path): Map[String, String] =
    snapshot(dir).filterNot { case (k, _) => perRun(k) }

  /** Event types of one run's local event log, in file order. */
  def eventTypes(dir: Path, run: RunId): Vector[String] =
    LocalEventLog.read(dir, run.value)._1.map(o => o.value.get("eventType").fold("")(_.str))

  /** Providers keyed by index: `byIndex` where given, otherwise `default`. */
  def providers(
      default: EmbeddingProvider,
      byIndex: (LogicalIndex, EmbeddingProvider)*
  ): Map[LogicalIndex, EmbeddingProvider] = {
    val m = byIndex.toMap
    LogicalIndex.all.map(i => i -> m.getOrElse(i, default)).toMap
  }

  def blockedCode(o: CommitOutcome): Option[String] = o match {
    case b: CommitOutcome.Blocked => Some(b.code)
    case _                        => None
  }
}
