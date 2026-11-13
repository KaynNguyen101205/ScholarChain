package scholarchain.domain

import java.time.DateTimeException
import java.time.Instant

// ---- Phase 5A additions (additive only; work order 5A-DOM-R8, record 778, Part B) -----------------
//
// `match-decision-v3`, the `decidedAt` successor of `match-decision-v2`, per the DRAFT contract
// specification modules/entity-resolution/policy/match-decision-v3-decided-at.md, SHA-256
// c9a6bac09867186e101f705e034f247005712c3453afef179f1705a416e94c7a. The semantics are
// entity-resolution-engineer's.
//
// DRAFT, NOT ADOPTED. Nothing writes, reads or binds this contract: J10, J11, the pair review-queue
// run and the frozen evaluator keep `match-decision-v2`, and this codec is in no registry
// (ResolutionContracts is unchanged). Adoption needs human acceptance of the specification and the
// further gates of its section 6 (record 776).
//
// `match-decision-v2` (MatchDecisionV2.scala, pinned by freeze 2ccedbb5) is unchanged: every
// shared member is validated, encoded and decoded by the v2 codec itself, and this file adds only
// `decidedAt`. `decidedAt` enters neither `decisionId` (still the `md2` ID) nor any digest.
//
// Pure: no clock is read anywhere. Shared source for core (Scala 3) and core212 (Scala 2.12).

/** The `decidedAt` value rules of specification section 2.3: the declared decision time of the run
  * that wrote the record.
  *
  * A JSON string of exactly 20 ASCII bytes matching
  * `[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z` (UTC, second precision, upper-case `T`
  * and `Z`, no fraction, no offset), such that `java.time.Instant.parse(v).toString == v` (which
  * refuses impossible dates, hour 24 and leap second 60), at or after `1970-01-01T00:00:00Z`. A
  * value is never normalized: a non-conforming one is refused, never truncated, rounded or
  * reformatted.
  */
object DecidedAt {

  /** The exact length in characters (and, being ASCII, in UTF-8 bytes). */
  val Length: Int = 20

  private val Shape =
    java.util.regex.Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z")

  private val ShapeMessage =
    "must be a UTC instant of exactly 20 ASCII characters, YYYY-MM-DDTHH:MM:SSZ (upper-case T " +
      "and Z, no fraction, no offset)"

  /** None when `value` conforms to section 2.3, otherwise the reason. Never throws. */
  def problem(value: String): Option[String] =
    if (value == null) Some("must not be null")
    else if (value.length != Length || !Shape.matcher(value).matches()) Some(ShapeMessage)
    else
      parse(value) match {
        case None => Some("is not a valid instant (impossible date or time): " + value)
        case Some(instant) if instant.toString != value =>
          Some(
            "does not round-trip through java.time.Instant (for example a leap second): " + value
          )
        case Some(instant) if instant.isBefore(Instant.EPOCH) =>
          Some("must be at or after 1970-01-01T00:00:00Z: " + value)
        case Some(_) => None
      }

  def isValid(value: String): Boolean = problem(value).isEmpty

  /** The instant of a conforming value, otherwise None. */
  def instant(value: String): Option[Instant] = if (isValid(value)) parse(value) else None

  private def parse(value: String): Option[Instant] =
    try Some(Instant.parse(value))
    catch { case _: DateTimeException => None }
}

/** One `match-decision-v3` record (specification section 2).
  *
  * `projection` is the record's v2 projection (section 2.5): the `match-decision-v2` record with
  * the same 24 shared members. Every rule of `MatchDecisionV2.validate` applies to it unchanged and
  * per kind; `decidedAt` adds the rule of [[DecidedAt]]. `decisionId` is the projection's, the
  * `md2` ID over the shared members, so it does not depend on `decidedAt`: one decision written as
  * v2 and as v3 has one ID.
  *
  * Wire members (25, `MatchDecisionV3.Members`): `MatchDecisionV2.Members` with `decidedAt`
  * inserted immediately before `provenance`, and `schemaVersion` = `match-decision-v3`.
  */
sealed abstract case class MatchDecisionV3(projection: MatchDecisionV2, decidedAt: String) {
  def schemaVersion: String = MatchDecisionV3.schemaVersion

  def decisionId: MatchDecisionV2Id = projection.decisionId
  def subjectKind: DecisionSubjectKind = projection.subjectKind
  def leftId: String = projection.leftId
  def rightId: String = projection.rightId
  def outcome: MatchOutcome = projection.outcome
  def matchPath: Option[MatchPath] = projection.matchPath
  def candidateId: Option[MatchCandidateId] = projection.candidateId
  def decisionPolicyVersion: String = projection.decisionPolicyVersion
  def dblpSnapshot: String = projection.dblpSnapshot
  def openalexSnapshot: String = projection.openalexSnapshot
  def inputDigest: String = projection.inputDigest
  def rulesFired: Vector[String] = projection.rulesFired
  def scoring: DecisionScoring = projection.scoring
  def citedDecisionIds: Option[Vector[MatchDecisionV2Id]] = projection.citedDecisionIds
  def anchorObservationIds: Option[Vector[ExactObservationId]] = projection.anchorObservationIds
  def anchorGroupId: Option[ExactGroupId] = projection.anchorGroupId
  def provenance: Provenance = projection.provenance
}

object MatchDecisionV3 extends WireCodec[MatchDecisionV3] {
  import WireValue._

  val typeName = "MatchDecisionV3"
  val schemaVersion = "match-decision-v3"

  /** The 25 wire members in their one canonical order (section 2.1). */
  val Members: Vector[String] = MatchDecisionV2.Members.init ++ Vector("decidedAt", "provenance")

  /** The shared members other than `schemaVersion`, in wire order. */
  private val SharedMembers: Vector[String] = MatchDecisionV2.Members.tail

  // ---- the lift and the projection (section 2.5) --------------------------------------------------

  /** The lift `v3(d, t)`: `d`'s 24 members and `decidedAt = t`. A Right exactly when `d` is not
    * null and `t` conforms to section 2.3. `toV2(lift(d, t)) == d`.
    */
  def lift(
      d: MatchDecisionV2,
      decidedAt: String
  ): Either[Vector[ValidationError], MatchDecisionV3] =
    Validated.build[MatchDecisionV3](new MatchDecisionV3(d, decidedAt) {})(validate)

  /** The v2 projection `v2(r)`: total on every record. `lift(toV2(r), r.decidedAt) == Right(r)`. */
  def toV2(r: MatchDecisionV3): MatchDecisionV2 = r.projection

  // ---- producers (section 4: mirror the v2 producers) ---------------------------------------------

  /** The v2 producer `MatchDecisionV2.pair`, then the lift. A Left lists the v2 refusal and a
    * non-conforming `decidedAt` together; never throws.
    */
  def pair(
      subjectKind: DecisionSubjectKind,
      leftId: String,
      rightId: String,
      outcome: MatchOutcome,
      matchPath: MatchPath,
      candidateId: MatchCandidateId,
      decisionPolicyVersion: String,
      dblpSnapshot: String,
      openalexSnapshot: String,
      inputDigest: String,
      rulesFired: Vector[String],
      scoring: DecisionScoring,
      decidedAt: String,
      provenance: Provenance
  ): Either[Vector[ValidationError], MatchDecisionV3] =
    liftResult(
      MatchDecisionV2.pair(
        subjectKind,
        leftId,
        rightId,
        outcome,
        matchPath,
        candidateId,
        decisionPolicyVersion,
        dblpSnapshot,
        openalexSnapshot,
        inputDigest,
        rulesFired,
        scoring,
        provenance
      ),
      decidedAt
    )

  /** The v2 producer `MatchDecisionV2.derived` (MENTION_RESEARCHER), then the lift. */
  def derived(
      mentionId: MentionId,
      researcherId: ResearcherId,
      componentDigest: String,
      citedDecisionIds: Vector[MatchDecisionV2Id],
      anchorObservationIds: Vector[ExactObservationId],
      anchorGroupId: Option[ExactGroupId],
      dblpSnapshot: String,
      openalexSnapshot: String,
      decidedAt: String,
      provenance: Provenance
  ): Either[Vector[ValidationError], MatchDecisionV3] =
    liftResult(
      MatchDecisionV2.derived(
        mentionId,
        researcherId,
        componentDigest,
        citedDecisionIds,
        anchorObservationIds,
        anchorGroupId,
        dblpSnapshot,
        openalexSnapshot,
        provenance
      ),
      decidedAt
    )

  private def decidedAtErrors(decidedAt: String): Vector[ValidationError] =
    DecidedAt.problem(decidedAt).map(m => ValidationError("decidedAt", m)).toVector

  private def liftResult(
      v2: Either[Vector[ValidationError], MatchDecisionV2],
      decidedAt: String
  ): Either[Vector[ValidationError], MatchDecisionV3] =
    v2 match {
      case Left(errors) => Left(errors ++ decidedAtErrors(decidedAt))
      case Right(d)     => lift(d, decidedAt)
    }

  // ---- validation and the codec -------------------------------------------------------------------

  /** The v2 validator on the shared members plus the section 2.3 rule. */
  def validate(v: MatchDecisionV3): Vector[ValidationError] =
    if (v.projection == null)
      Vector(ValidationError("$", "the match-decision-v2 members must not be null")) ++
        decidedAtErrors(v.decidedAt)
    else MatchDecisionV2.validate(v.projection) ++ decidedAtErrors(v.decidedAt)

  /** The v2 encoding of the shared members, unchanged, with `decidedAt` before `provenance`. */
  protected def encodeFields(v: MatchDecisionV3): Vector[(String, WireValue)] = {
    val shared = MatchDecisionV2.toWire(v.projection) match {
      case WObject(fields) => fields.filterNot(_._1 == "schemaVersion")
      case other           =>
        throw new IllegalStateException("the v2 encoder wrote " + WireJson.describe(other))
    }
    val (before, after) = shared.span(_._1 != "provenance")
    before ++ Vector("decidedAt" -> Enc.str(v.decidedAt)) ++ after
  }

  /** Reads `decidedAt` as a JSON string, then decodes the 24 shared members with the v2 decoder
    * itself and lifts. An absent, null or non-string `decidedAt`, an unknown member, or any v2
    * refusal is a decode failure.
    */
  protected def decodeFields(r: ObjReader): MatchDecisionV3 = {
    val shared = SharedMembers.map(k => (k, r.value(k)))
    val decidedAt = r.value("decidedAt") match {
      case WString(s) => s
      case other      =>
        throw new DecodeFailure(
          Vector(
            ValidationError(
              r.at("decidedAt"),
              "expected a string, got " + WireJson.describe(other)
            )
          )
        )
    }
    r.finish()
    val v2 = MatchDecisionV2.fromWire(
      WObject(("schemaVersion" -> (WString(MatchDecisionV2.schemaVersion): WireValue)) +: shared),
      r.path
    )
    built(r)(lift(v2, decidedAt))
  }

  /** A v3 decision line (section 3 rule 2): Right exactly when the bytes, LF excluded, are strict
    * UTF-8, decode under every rule of section 2, and are the canonical encoding of the decoded
    * record. A `match-decision-v2` line is refused (its schema version is not this codec's).
    */
  def readLine(line: Array[Byte]): Either[Vector[ValidationError], MatchDecisionV3] =
    ResolutionWire.decodeLine(this, line)
}

/** A decision line read by the version-dispatching reader (section 3 rule 3), with its version. A
  * v2 record has no `decidedAt` (absent, not null), and this reader never fills one: a consumer
  * that needs a time for a v2 record uses the SD-5 run-level `startedAt`/`endedAt` interval and
  * labels it as such.
  */
sealed abstract class MatchDecisionLine extends Product with Serializable {

  /** The schema version of the line, `match-decision-v2` or `match-decision-v3`. */
  def schemaVersion: String

  /** The `md2` ID, the same for a v2 record and its lift. */
  def decisionId: MatchDecisionV2Id

  /** The record's v2 form (section 2.5): the record itself for v2, the projection for v3. Two lines
    * of either version denote the same decision content exactly when their projections are equal,
    * byte for byte when encoded by `MatchDecisionV2`.
    */
  def projection: MatchDecisionV2
}

object MatchDecisionLine {
  import WireValue._

  final case class V2(record: MatchDecisionV2) extends MatchDecisionLine {
    def schemaVersion: String = MatchDecisionV2.schemaVersion
    def decisionId: MatchDecisionV2Id = record.decisionId
    def projection: MatchDecisionV2 = record
  }

  final case class V3(record: MatchDecisionV3) extends MatchDecisionLine {
    def schemaVersion: String = MatchDecisionV3.schemaVersion
    def decisionId: MatchDecisionV2Id = record.decisionId
    def projection: MatchDecisionV2 = record.projection
  }

  /** The versions this reader dispatches on; anything else is refused. */
  val supportedSchemaVersions: Vector[String] =
    Vector(MatchDecisionV2.schemaVersion, MatchDecisionV3.schemaVersion)

  private val LF: Byte = 0x0a

  /** Reads `schemaVersion` first, then applies exactly one line reader: `MatchDecisionV2.readLine`
    * (unchanged) or `MatchDecisionV3.readLine`. A missing, non-string or unsupported
    * `schemaVersion` is refused. Never throws.
    */
  def readLine(line: Array[Byte]): Either[Vector[ValidationError], MatchDecisionLine] =
    schemaVersionOf(line).flatMap { version =>
      if (version == MatchDecisionV2.schemaVersion) MatchDecisionV2.readLine(line).map(V2(_))
      else if (version == MatchDecisionV3.schemaVersion) MatchDecisionV3.readLine(line).map(V3(_))
      else
        Left(
          Vector(
            ValidationError(
              "schemaVersion",
              "unsupported schema version \"" + version + "\" for a match decision line; " +
                "supported: " + supportedSchemaVersions.mkString("[", ", ", "]")
            )
          )
        )
    }

  /** The `schemaVersion` member of a line, read before any other member. */
  private def schemaVersionOf(line: Array[Byte]): Either[Vector[ValidationError], String] =
    if (line == null) Left(Vector(ValidationError("$", "line must not be null")))
    else if (line.contains(LF)) Left(Vector(ValidationError("$", "a line holds no LF byte")))
    else
      StrictUtf8.decode(line).flatMap(WireJson.parse).flatMap {
        case WObject(fields) =>
          fields.find(_._1 == "schemaVersion") match {
            case Some((_, WString(version))) => Right(version)
            case Some((_, other))            =>
              Left(
                Vector(
                  ValidationError(
                    "schemaVersion",
                    "expected a string, got " + WireJson.describe(other)
                  )
                )
              )
            case None => Left(Vector(ValidationError("schemaVersion", "required key is missing")))
          }
        case other =>
          Left(
            Vector(ValidationError("$", "expected an object, got " + WireJson.describe(other)))
          )
      }
}
