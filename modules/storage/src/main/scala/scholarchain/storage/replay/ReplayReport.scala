package scholarchain.storage.replay

import scholarchain.domain.*
import scholarchain.storage.common.*

/** One expected-versus-actual observation. */
final case class ReplayRow(
    store: String,
    step: String,
    metric: String,
    expected: String,
    actual: String
) {
  def matches: Boolean = expected == actual
}

/** A deterministic replay report: no clock, no host, no path; rows in the order they were added.
  * JSON is pretty canonical JSON; markdown is one table row per observation.
  */
final case class ReplayReport(title: String, notes: Vector[String], rows: Vector[ReplayRow]) {

  def allMatch: Boolean = rows.forall(_.matches)

  def toWire: WireValue =
    Enc.obj(
      "schemaVersion" -> Enc.str(ReplayReport.SchemaVersion),
      "title" -> Enc.str(title),
      "notes" -> Enc.strings(notes),
      "rowCount" -> Enc.int(rows.size),
      "mismatchCount" -> Enc.int(rows.count(!_.matches)),
      "rows" -> Enc.array(rows) { r =>
        Enc.obj(
          "store" -> Enc.str(r.store),
          "step" -> Enc.str(r.step),
          "metric" -> Enc.str(r.metric),
          "expected" -> Enc.str(r.expected),
          "actual" -> Enc.str(r.actual),
          "match" -> Enc.bool(r.matches)
        )
      }
    )

  def toJson: String = CanonicalJson.pretty(toWire)

  private def cell(s: String): String = s.replace("|", "\\|").replace("\n", " ")

  def toMarkdown: String = {
    val sb = new StringBuilder
    sb ++= "# " + title + "\n\n"
    notes.foreach(n => sb ++= "- " + n + "\n")
    sb ++= "\nRows: " + rows.size + ". Mismatches: " + rows.count(!_.matches) + ".\n\n"
    sb ++= "| Store | Step | Metric | Expected | Actual | Match |\n"
    sb ++= "|---|---|---|---|---|---|\n"
    rows.foreach { r =>
      sb ++= "| " + Vector(
        r.store,
        r.step,
        r.metric,
        r.expected,
        r.actual,
        if (r.matches) "yes" else "NO"
      )
        .map(cell)
        .mkString(" | ") + " |\n"
    }
    sb.toString
  }
}

object ReplayReport {
  val SchemaVersion = "storage-replay-report-v1"

  /** A compact, order-independent digest of a key set: `<n> keys, sha256:...` over the sorted keys
    * joined by newlines.
    */
  def keySetDigest(keys: Iterable[String]): String = {
    val sorted = UnsignedUtf8.sorted(keys.toVector)
    sorted.size.toString + " keys, " + ContentHash.ofText(sorted.mkString("\n"))
  }

  def counts(c: WriteCounts): String =
    "created=" + c.created + " unchanged=" + c.unchanged + " rejected=" + c.rejected + " retried=" +
      c.retried + " failed=" + c.failed
}
