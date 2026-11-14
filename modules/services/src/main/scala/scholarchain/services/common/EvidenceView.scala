package scholarchain.services.common

import scholarchain.domain.WireValue
import scholarchain.domain.WireValue.*

/** The served view of one evidence item (record 002 §6.2, §8, R2, S2). It is built from the stored
  * core `EvidenceItem` wire object, the P9 record kind and the P9 quarantine flag. Text is
  * untrusted data: it is bounded, served only as a JSON string, and withheld (null) when
  * quarantined.
  */
object EvidenceView {
  val MaxTextChars = 2000
  val MaxRecordBytes = 8192
  val RecordSchema = "p9-runtime-trace-v2"

  def textRole(kind: String): String =
    if (kind == "SEMANTIC") "UNTRUSTED_DATA" else "DETERMINISTIC_RECORD"

  /** (text, truncated) under the §6.2 bound; a surrogate pair is never split. */
  def boundedText(text: Option[String], quarantined: Boolean): (WireValue, Boolean) =
    if (quarantined) (J.nul, false)
    else
      text match {
        case None                                => (J.nul, false)
        case Some(t) if t.length <= MaxTextChars => (J.str(t), false)
        case Some(t)                             =>
          val cut =
            if (Character.isHighSurrogate(t.charAt(MaxTextChars - 1))) MaxTextChars - 1
            else MaxTextChars
          (J.str(t.substring(0, cut)), true)
      }

  /** The item fields shared by the query response's embedded evidence and the evidence route. */
  def itemFields(
      item: WireValue,
      kind: String,
      quarantined: Boolean,
      markers: Vector[String],
      includeScore: Boolean
  ): Vector[(String, WireValue)] = {
    def f(k: String): WireValue = J.get(item, k).getOrElse(J.nul)
    val (text, truncated) = boundedText(J.strAt(item, "text"), quarantined)
    Vector(
      Some("evidenceId" -> f("evidenceId")),
      Some("evidenceType" -> f("evidenceType")),
      Some("subjectId" -> f("subjectId")),
      Some("payloadRef" -> f("payloadRef")),
      Some("workId" -> f("workId")),
      Some("sourceUri" -> f("sourceUri")),
      Some("chunkId" -> f("chunkId")),
      Some("graphPath" -> f("graphPath")),
      Option.when(includeScore)("score" -> f("score")),
      Some("text" -> text),
      Some("textTruncated" -> J.bool(truncated)),
      Some("textRole" -> J.str(textRole(kind))),
      Some("quarantined" -> J.bool(quarantined)),
      Some("quarantineMarkers" -> J.strs(markers)),
      Some("provenance" -> f("provenance"))
    ).flatten
  }

  /** R2/S2/T4: the P9 record view without the duplicated `evidence`, tagged with its schema. For a
    * quarantined item `payload.item.text` is null. Over 8192 bytes, `payload` becomes null.
    */
  def recordView(record: WireValue, quarantined: Boolean): (WireValue, Boolean) = {
    val keep = Vector(
      "label",
      "kind",
      "definition",
      "fixtureOnlyDefinition",
      "untrustedSemanticContext",
      "quarantined",
      "quarantineMarkers",
      "window",
      "payload"
    )
    def nullItemText(p: WireValue): WireValue = p match {
      case WObject(fs) =>
        WObject(fs.map {
          case ("item", WObject(item)) =>
            "item" -> WObject(item.map {
              case ("text", _) => "text" -> J.nul
              case other       => other
            })
          case other => other
        })
      case other => other
    }
    val fields = keep.map { k =>
      val v = J.get(record, k).getOrElse(J.nul)
      k -> (if (k == "payload" && quarantined) nullItemText(v) else v)
    }
    val full = J.objV(("recordSchema" -> J.str(RecordSchema)) +: fields)
    if (J.bytes(full).length <= MaxRecordBytes) (full, false)
    else
      (
        J.objV(("recordSchema" -> J.str(RecordSchema)) +: fields.map {
          case ("payload", _) => "payload" -> J.nul
          case other          => other
        }),
        true
      )
  }
}
