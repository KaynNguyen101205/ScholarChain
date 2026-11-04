package scholarchain.hadoop

import scholarchain.domain.{Enc, RunId, SourceType, Text, WireJson}

/** Why J03 rejected one upstream record. A closed set of one value (08 §3 and §4): every other
  * upstream defect fails the run instead. Adding a value needs `identifier-reject-v2`.
  */
enum IdentifierRejectReason(val wire: String) {

  /** The record carries more eligible observations than `maxObservationsPerRecord`. */
  case TooManyObservations extends IdentifierRejectReason("TOO_MANY_OBSERVATIONS")
}

object IdentifierRejectReason {
  def fromWire(wire: String): Option[IdentifierRejectReason] = values.find(_.wire == wire)
}

/** `identifier-reject-v1`: the counted form of an upstream record J03 did not index. It is local to
  * `modules/hadoop`. It holds no path, offset, clock or host value, so it does not depend on how
  * the upstream output was laid out: the record is `(role, sourceType, snapshot, recordId,
  * originRunId)`, and `lineBytes` and `lineSha256` bind the exact upstream line.
  */
final case class IdentifierRejectRecord(
    reason: IdentifierRejectReason,
    job: String,
    role: UpstreamRole,
    sourceType: SourceType,
    snapshot: String,
    recordId: String,
    originRunId: RunId,
    observations: Long,
    maxObservationsPerRecord: Int,
    lineBytes: Long,
    lineSha256: String
)

object IdentifierRejectRecord {
  val SchemaVersion = "identifier-reject-v1"

  val Fields: Vector[String] = Vector(
    "schemaVersion",
    "reason",
    "job",
    "role",
    "sourceType",
    "snapshot",
    "recordId",
    "originRunId",
    "observations",
    "maxObservationsPerRecord",
    "lineBytes",
    "lineSha256"
  )

  def write(r: IdentifierRejectRecord): String =
    WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "reason" -> Enc.str(r.reason.wire),
        "job" -> Enc.str(r.job),
        "role" -> Enc.str(r.role.wire),
        "sourceType" -> Enc.str(r.sourceType.wire),
        "snapshot" -> Enc.str(r.snapshot),
        "recordId" -> Enc.str(r.recordId),
        "originRunId" -> Enc.str(r.originRunId.value),
        "observations" -> Enc.long(r.observations),
        "maxObservationsPerRecord" -> Enc.int(r.maxObservationsPerRecord),
        "lineBytes" -> Enc.long(r.lineBytes),
        "lineSha256" -> Enc.str(r.lineSha256)
      )
    )

  /** The strict reading: exactly the fields of [[Fields]], every value of its type and grammar. */
  def read(text: String): Either[String, IdentifierRejectRecord] =
    (for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, Fields.toSet)
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      reason <- StrictJson.string(fields("reason")).flatMap(IdentifierRejectReason.fromWire)
      job <- StrictJson.string(fields("job"))
      role <- StrictJson.string(fields("role")).flatMap(UpstreamRole.fromWire)
      source <- StrictJson.string(fields("sourceType")).flatMap(SourceType.fromWire)
      snapshot <- StrictJson.string(fields("snapshot")).filter(Text.isToken)
      recordId <- StrictJson.string(fields("recordId")).filter(Text.isToken)
      runId <- StrictJson.string(fields("originRunId")).flatMap(RunId.parse(_).toOption)
      observations <- StrictJson.count(fields("observations"))
      max <- StrictJson.count(fields("maxObservationsPerRecord")) if max.isValidInt
      bytes <- StrictJson.count(fields("lineBytes"))
      sha <- StrictJson.textHash(fields("lineSha256"))
    } yield IdentifierRejectRecord(
      reason,
      job,
      role,
      source,
      snapshot,
      recordId,
      runId,
      observations,
      max.toInt,
      bytes,
      sha
    )).toRight("not a valid " + SchemaVersion + " record")
}
