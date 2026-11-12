package scholarchain.hadoop

import java.nio.charset.StandardCharsets

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.io.{LongWritable, NullWritable, Text}
import org.apache.hadoop.mapreduce.lib.output.MultipleOutputs
import org.apache.hadoop.mapreduce.{Mapper, Reducer}

import scholarchain.blocking.CandidateFeatures
import scholarchain.domain.{
  CandidateSide,
  CandidateSideIdentifier,
  CandidateSideInstitution,
  CandidateSides,
  Enc,
  ExactConflictId,
  ExactConflictKind,
  ExactGroupId,
  ExactIdentifierConflict,
  ExactIdentifierGroup,
  ExactIdentifierObservation,
  RunId,
  SourceAssociation,
  SourceAssociationKind,
  SourceRef,
  SourceSubjectKind,
  SourceType,
  ValidationError,
  Venue,
  WireJson,
  WireValue,
  WorkRecord
}

// J05i IdentifierAttachJob and J05s SubjectSummaryJob of the candidate run (12 §5.2 items 1 and 2,
// 14 A-7, 16 findings 3 and 4, 17 risk). Their contracts are in the 4E section of
// modules/hadoop/JOBS.md. Mappers and reducers are top-level with a public no-argument
// constructor, because Hadoop creates them by reflection.

/** Raising typed failures from a candidate task. */
private[hadoop] object CandidateTask {

  def integrity(
      conf: Configuration,
      attempt: String,
      reason: CandidateIntegrityReason,
      detail: String
  ): RuntimeException =
    TaskSignal.raise(conf, attempt, CandidateIntegrityReason.signal(reason, detail))

  def bound(
      conf: Configuration,
      attempt: String,
      kind: CandidateBoundKind,
      detail: String
  ): RuntimeException = TaskSignal.raise(conf, attempt, TaskSignal(kind.wire, detail))

  def first(errors: Vector[ValidationError]): String =
    errors.headOption.map(e => e.path + " " + e.message).getOrElse("no detail")

  def bytes(text: String): Long = text.getBytes(StandardCharsets.UTF_8).length.toLong

  /** None when `side` carries exactly the label pair of the run, otherwise the problem. */
  def labelProblem(side: CandidateSide, label: CandidateLabel): Option[String] =
    if (side.blockingPolicyVersion == label.blocking && side.featureSetVersion == label.features)
      None
    else
      Some(
        "carries the labels (" + side.blockingPolicyVersion + ", " + side.featureSetVersion +
          "), and the run is (" + label.blocking + ", " + label.features + ")"
      )
}

/** The hadoop-local `identifier-attachment-v1`: one J03 observation with the J04 group of its key
  * and the IDs of the K and M conflicts whose scope holds it (12 §5.2 item 1). Internal to the
  * candidate run: it is read only by J05s and is never a consumer output.
  */
final case class IdentifierAttachment(
    observation: ExactIdentifierObservation,
    groupId: Option[ExactGroupId],
    conflictK: Option[ExactConflictId],
    conflictM: Option[ExactConflictId]
)

object IdentifierAttachmentCodec {
  val SchemaVersion = "identifier-attachment-v1"

  private val Fields = Set("schemaVersion", "observation", "groupId", "conflictIdK", "conflictIdM")

  def render(a: IdentifierAttachment): String =
    WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "observation" -> ExactIdentifierObservation.toWire(a.observation),
        "groupId" -> Enc.optional(a.groupId)(g => Enc.str(g.value)),
        "conflictIdK" -> Enc.optional(a.conflictK)(c => Enc.str(c.value)),
        "conflictIdM" -> Enc.optional(a.conflictM)(c => Enc.str(c.value))
      )
    )

  private def optionalId[A](value: WireValue)(parse: String => Option[A]): Option[Option[A]] =
    value match {
      case WireValue.WNull         => Some(None)
      case WireValue.WString(text) => parse(text).map(Some(_))
      case _                       => None
    }

  /** The strict reading: exactly the five fields, the schema version, an observation that core
    * decodes and validates, and IDs of their kinds.
    */
  def parse(text: String): Either[String, IdentifierAttachment] =
    (for {
      tree <- WireJson.parse(text).toOption
      fields <- StrictJson.exactly(tree, Fields)
      version <- StrictJson.string(fields("schemaVersion")) if version == SchemaVersion
      observation <- ExactIdentifierObservation.decode(fields("observation")).toOption
      group <- optionalId(fields("groupId"))(ExactGroupId.parse(_).toOption)
      k <- optionalId(fields("conflictIdK"))(ExactConflictId.parse(_).toOption)
      m <- optionalId(fields("conflictIdM"))(ExactConflictId.parse(_).toOption)
    } yield IdentifierAttachment(observation, group, k, m))
      .toRight("not a strict " + SchemaVersion + " record")
}

/** The binding of a side to its own work (17 risk; 21 finding 3): core cannot bind a mention ID to
  * its source without the work, so the producer checks every side it builds, and the driver checks
  * the written `subjects` stream again.
  */
object CandidateBinding {

  /** The single SourceRef of a work line, as J05s requires it. */
  def sourceOf(work: WorkRecord): Option[SourceRef] =
    work.provenance.sources match {
      case Vector(only) if work.provenance.sourcesPointer.isEmpty => Some(only)
      case _                                                      => None
    }

  /** None when `side` is the side of `work` (position None) or of its author at `position`. */
  def problem(side: CandidateSide, work: WorkRecord, position: Option[Int]): Option[String] =
    sourceOf(work) match {
      case None                            => Some("the work has no single SourceRef")
      case Some(src) if side.source != src => Some("the side's source is not its work's SourceRef")
      case _ if side.normalizedTitle != work.normalizedTitle || side.year != work.year =>
        Some("the side's title or year is not its work's")
      case _ if side.authorNames != work.authors.map(_.normalizedName) =>
        Some("the side's author names are not its work's")
      case _ =>
        position match {
          case None =>
            if (side.subjectKind != SourceSubjectKind.Work || side.subjectId != work.workId.value)
              Some("the WORK side is not the work's own subject")
            else None
          case Some(p) =>
            if (p < 0 || p >= work.authors.size) Some("the position names no author")
            else {
              val m = work.authors(p)
              if (
                side.subjectKind != SourceSubjectKind.Mention || side.subjectId != m.mentionId.value
                || side.position != Some(p) || side.normalizedName != Some(m.normalizedName)
              ) Some("the MENTION side is not the work's author at position " + p)
              else None
            }
        }
    }

  /** Checks the written `subjects` stream of one part: each work side is followed by its mention
    * sides, in position order, each with the work's source and work context. O(1) state.
    */
  final class StreamCheck {
    private var work: CandidateSide = null
    private var next = 0
    private var sides = 0L

    def count: Long = sides

    def add(side: CandidateSide): Option[String] = {
      sides += 1L
      side.subjectKind match {
        case SourceSubjectKind.Work =>
          val unfinished =
            if (work != null && next != work.authorNames.size)
              Some("work " + work.subjectId + " is missing mention sides")
            else None
          work = side
          next = 0
          unfinished
        case SourceSubjectKind.Mention =>
          if (work == null) Some("a mention side precedes every work side")
          else if (side.source != work.source)
            Some("mention " + side.subjectId + " is bound to another source than its work")
          else if (
            side.normalizedTitle != work.normalizedTitle || side.year != work.year ||
            side.authorNames != work.authorNames
          ) Some("mention " + side.subjectId + " carries another work context")
          else if (!side.position.contains(next))
            Some("mention " + side.subjectId + " is out of position order")
          else {
            next += 1
            None
          }
        case other => Some("a side of kind " + other.wire)
      }
    }

    def finish(): Option[String] =
      if (work != null && next != work.authorNames.size)
        Some("work " + work.subjectId + " is missing mention sides")
      else None
  }
}

/** The venue-name join of `blocking-key-v2` section 5.1 (H3), as pure functions. `VN(w)` is the
  * `normalizedName` of the `venue-v1` records of the work's own bound run whose `venueId` equals
  * `w.venueId`, copied unchanged (consult 5A-ER-C2 condition). `venueId` is a join key inside one
  * run only: the maps are per upstream role and are never compared across sources. The `S` ID,
  * `venueType` and `recordType` are never read.
  */
object CandidateVenueJoin {

  /** venueId to normalizedName, per upstream role (DBLP_EXTRACT or SOURCE_NORMALIZE). */
  type Names = Map[CandidateRole, Map[String, String]]

  val empty: Names = Map.empty

  /** Adds one venue record of `role`. Two records of one `venueId` with one `normalizedName` are
    * legal (the counted VENUE_NAME_VARIANT and VENUE_VARIANT cases); two distinct names are a run
    * integrity failure.
    */
  def add(names: Names, role: CandidateRole, venue: Venue): Either[String, Names] = {
    val of = names.getOrElse(role, Map.empty[String, String])
    val id = venue.venueId.value
    of.get(id) match {
      case Some(name) if name != venue.normalizedName =>
        Left(role.wire + " venue " + id + " carries two distinct normalizedName values")
      case _ => Right(names.updated(role, of.updated(id, venue.normalizedName)))
    }
  }

  /** The upstream role a work of `source` comes from. */
  def roleOf(source: SourceType): Option[CandidateRole] =
    source match {
      case SourceType.Dblp     => Some(CandidateRole.DblpExtract)
      case SourceType.OpenAlex => Some(CandidateRole.SourceNormalize)
      case _                   => None
    }

  /** `VN(w)`: None when `w.venueId` is None; the joined name otherwise; Left when the present
    * `venueId` names no venue record of the work's own run.
    */
  def nameOf(names: Names, work: WorkRecord): Either[String, Option[String]] =
    work.venueId match {
      case None     => Right(None)
      case Some(id) =>
        roleOf(work.source)
          .flatMap(r => names.get(r).flatMap(_.get(id.value)))
          .map(Some(_))
          .toRight(
            "work " + work.workId.value + " names venue " + id.value +
              ", which no venue record of its own bound run has"
          )
    }
}

/** The institution value sets `IA(m)` of `blocking-key-v2` section 6.1 (H3), as pure functions,
  * with the hadoop-engineer integrity rules (consult 5A-ER-C2 OQ-V2-3): every `MENTION_INSTITUTION`
  * association whose `fromId` is a mention enters that mention's set, whatever its `toId`; one
  * naming no mention of the record its provenance names is ASSOCIATION_NOT_IN_RECORD; a `toId` of
  * any form other than `openalex:I<digits>` enters no key and is counted as unkeyed. A DBLP record
  * never has one (DBLP_INSTITUTION_PRESENT): J01 writes no institution.
  */
object CandidateInstitutionJoin {

  final case class Joined(byMention: Map[String, Vector[CandidateSideInstitution]], unkeyed: Long)

  def join(
      work: WorkRecord,
      source: SourceRef,
      associations: Vector[SourceAssociation]
  ): Either[(CandidateIntegrityReason, String), Joined] = {
    val mentions = work.authors.map(_.mentionId.value).toSet
    if (work.source == SourceType.Dblp && associations.nonEmpty)
      Left(
        (
          CandidateIntegrityReason.DblpInstitutionPresent,
          "DBLP work " + work.workId.value + " has an institution association"
        )
      )
    else
      associations
        .foldLeft[Either[(CandidateIntegrityReason, String), Joined]](
          Right(Joined(Map.empty, 0L))
        ) { (acc, a) =>
          acc.flatMap { j =>
            if (a.kind != SourceAssociationKind.MentionInstitution)
              Left(
                (
                  CandidateIntegrityReason.SchemaFailure,
                  "association " + a.associationId.value + " is not MENTION_INSTITUTION"
                )
              )
            else if (!mentions(a.fromId) || a.provenance.sources.headOption != Some(source))
              Left(
                (
                  CandidateIntegrityReason.AssociationNotInRecord,
                  "association " + a.associationId.value + " names no mention of record " +
                    source.recordId
                )
              )
            else
              CandidateSideInstitution.fromAssociationToId(a.toId) match {
                case None    => Right(j.copy(unkeyed = j.unkeyed + 1L))
                case Some(i) =>
                  Right(
                    j.copy(byMention =
                      j.byMention.updated(
                        a.fromId,
                        j.byMention.getOrElse(a.fromId, Vector.empty) :+ i
                      )
                    )
                  )
              }
          }
        }
  }
}

/** J05i's and J05s's named outputs. */
object CandidateSubjectOutputs {
  val Attachments: NamedOutput = NamedOutput("attachments")
  val Subjects: NamedOutput = NamedOutput("subjects")

  val Attach: Vector[NamedOutput] = Vector(Attachments)
  val Summary: Vector[NamedOutput] = Vector(Subjects)
}

/** What every candidate mapper shares: emitting a key, and raising typed failures. */
abstract class CandidateMapper extends Mapper[LongWritable, Text, Text, Text] {
  protected type Ctx = Mapper[LongWritable, Text, Text, Text]#Context

  private val outKey = new Text
  private val outValue = new Text

  protected def emit(context: Ctx, family: Char, value: String, fields: String*): Unit = {
    CandidateKeys.problem(fields).foreach { p =>
      throw integrity(context, CandidateIntegrityReason.KeyRuleViolated, p)
    }
    outKey.set(CandidateKeys.key(family, fields*))
    outValue.set(value)
    context.write(outKey, outValue)
  }

  protected def count(context: Ctx, name: CounterName, amount: Long = 1L): Unit =
    context.getCounter(name.group, name.name).increment(amount)

  /** The run's blocking label (H1), from the job configuration. */
  protected def runLabel(context: Ctx): CandidateLabel =
    CandidateLabel.fromConf(context.getConfiguration)

  /** A side of this run: decoded by the codec its schema version names (`CandidateSides`), and
    * carrying exactly the run's label pair; INTEGRITY otherwise.
    */
  protected def runSide(context: Ctx, label: CandidateLabel, what: String)(
      result: Either[Vector[ValidationError], CandidateSide]
  ): CandidateSide = {
    val side = result match {
      case Right(s)     => s
      case Left(errors) =>
        throw integrity(
          context,
          CandidateIntegrityReason.UpstreamDecodeFailed,
          what + " did not decode: " + CandidateTask.first(errors)
        )
    }
    CandidateTask.labelProblem(side, label).foreach { p =>
      throw integrity(context, CandidateIntegrityReason.UnsupportedUpstreamPolicy, what + " " + p)
    }
    side
  }

  protected def integrity(
      context: Ctx,
      reason: CandidateIntegrityReason,
      detail: String
  ): RuntimeException =
    CandidateTask.integrity(
      context.getConfiguration,
      context.getTaskAttemptID.toString,
      reason,
      detail
    )

  protected def decoded[A](context: Ctx, what: String)(
      result: Either[Vector[ValidationError], A]
  ): A =
    result match {
      case Right(value) => value
      case Left(errors) =>
        throw integrity(
          context,
          CandidateIntegrityReason.UpstreamDecodeFailed,
          what + " did not decode: " + CandidateTask.first(errors)
        )
    }

  /** Provenance checks of a J03 or J04 record: the identifier run, its producer and policy. */
  protected def checkIdentifierProvenance(
      context: Ctx,
      what: String,
      producer: String,
      runId: RunId,
      policy: Option[String]
  ): Unit = {
    val expected = CandidateJobKeys.string(
      context.getConfiguration,
      CandidateJobKeys.runIdKey(CandidateRole.Identifier)
    )
    if (runId.value != expected)
      throw integrity(
        context,
        CandidateIntegrityReason.UpstreamSourceMismatch,
        what + " names another identifier run"
      )
    if (!policy.contains(IdentifierJobNames.PolicyVersion))
      throw integrity(
        context,
        CandidateIntegrityReason.UnsupportedUpstreamPolicy,
        what + " is not under " + IdentifierJobNames.PolicyVersion
      )
    if (producer != IdentifierJobNames.Index && producer != IdentifierJobNames.Join)
      throw integrity(
        context,
        CandidateIntegrityReason.UpstreamSourceMismatch,
        what + " has another producer"
      )
  }
}

/** What every candidate reducer shares. */
abstract class CandidateReducer extends Reducer[Text, Text, NullWritable, Text] {
  protected type Ctx = Reducer[Text, Text, NullWritable, Text]#Context

  protected var outputs: MultipleOutputs[NullWritable, Text] = null
  protected var runId: RunId = null

  /** The run's blocking label, read in setup before the catalog is touched (H1). */
  protected var label: CandidateLabel = null

  /** The job's counter catalog, touched with 0 in setup. It may read [[label]]. */
  protected def catalog: Vector[CounterName]

  /** True once the reduce loop has thrown. Cleanup then finishes no half-built scope, so a typed
    * failure is never followed by a second, misleading signal of the same task.
    */
  protected var broken = false

  /** Hadoop's `Reducer.run`, with the failure recorded before cleanup runs. */
  override def run(context: Ctx): Unit = {
    setup(context)
    try
      while (context.nextKey()) {
        reduce(context.getCurrentKey, context.getValues, context)
        context.getValues.iterator() match {
          case v: org.apache.hadoop.mapreduce.ReduceContext.ValueIterator[?] => v.resetBackupStore()
          case _                                                             => ()
        }
      }
    catch {
      case t: Throwable =>
        broken = true
        throw t
    } finally cleanup(context)
  }

  /** Finishes the scope still open at the end of the input. Not called after a failure. */
  protected def finishOpen(context: Ctx): Unit

  override protected def setup(context: Ctx): Unit = {
    outputs = new MultipleOutputs(context)
    runId = JobKeys.runId(context.getConfiguration)
    label = CandidateLabel.fromConf(context.getConfiguration)
    CandidateCounters.touch(catalog, c => context.getCounter(c.group, c.name))
  }

  protected def count(context: Ctx, name: CounterName, amount: Long = 1L): Unit =
    context.getCounter(name.group, name.name).increment(amount)

  protected def integrity(
      context: Ctx,
      reason: CandidateIntegrityReason,
      detail: String
  ): RuntimeException =
    CandidateTask.integrity(
      context.getConfiguration,
      context.getTaskAttemptID.toString,
      reason,
      detail
    )

  protected def bound(
      context: Ctx,
      kind: CandidateBoundKind,
      detail: String
  ): RuntimeException =
    CandidateTask.bound(context.getConfiguration, context.getTaskAttemptID.toString, kind, detail)

  protected def schema[A](context: Ctx, what: String)(
      result: Either[Vector[ValidationError], A]
  ): A =
    result match {
      case Right(value) => value
      case Left(errors) =>
        throw integrity(
          context,
          CandidateIntegrityReason.SchemaFailure,
          what + " was refused by its contract: " + CandidateTask.first(errors)
        )
    }

  /** The one value of a key. A second value is a typed failure. */
  protected def only(
      context: Ctx,
      values: java.lang.Iterable[Text],
      reason: CandidateIntegrityReason,
      what: String
  ): String = {
    val iterator = values.iterator()
    val first = iterator.next().toString
    if (iterator.hasNext) throw integrity(context, reason, what + " occurs more than once")
    first
  }

  override protected def cleanup(context: Ctx): Unit = {
    if (!broken) finishOpen(context)
    outputs.close()
  }
}

// ---- J05i -----------------------------------------------------------------------------------------

/** J05i mapper for J03 `observations`. Output: `(X␀ns␀value␀1␀st␀snap␀1␀recordId␀1␀observationId,
  * line)`, so every G, K and M record sorts before the observations it covers.
  */
class AttachObservationMapper extends CandidateMapper {
  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val text = line.toString
    val o = decoded(context, "a J03 observation")(ExactIdentifierObservation.read(text))
    checkIdentifierProvenance(
      context,
      "observation " + o.observationId.value,
      o.provenance.producer,
      o.provenance.runId,
      o.provenance.policyVersion
    )
    val s = o.source
    emit(
      context,
      CandidateKeys.Attach,
      text,
      o.namespace.wire,
      o.normalizedValue,
      "1",
      s.sourceType.wire,
      s.snapshot,
      "1",
      s.recordId,
      "1",
      o.observationId.value
    )
    count(context, CandidateCounters.Input)
    count(context, CandidateCounters.InputObservations)
  }
}

/** J05i mapper for J04 `groups`. Output: `(X␀ns␀value␀0, line)`. */
class AttachGroupMapper extends CandidateMapper {
  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val text = line.toString
    val g = decoded(context, "a J04 group")(ExactIdentifierGroup.read(text))
    checkIdentifierProvenance(
      context,
      "group " + g.groupId.value,
      g.provenance.producer,
      g.provenance.runId,
      g.provenance.policyVersion
    )
    emit(context, CandidateKeys.Attach, text, g.namespace.wire, g.normalizedValue, "0")
    count(context, CandidateCounters.Input)
    count(context, CandidateCounters.InputGroups)
  }
}

/** J05i mapper for J04 `conflicts`. K: `(X␀ns␀value␀1␀st␀snap␀0, line)`; M:
  * `(X␀ns␀value␀1␀st␀snap␀1␀recordId␀0, line)`. S conflicts are J05s's: skipped here and counted.
  */
class AttachConflictMapper extends CandidateMapper {
  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val text = line.toString
    val c = decoded(context, "a J04 conflict")(ExactIdentifierConflict.read(text))
    checkIdentifierProvenance(
      context,
      "conflict " + c.conflictId.value,
      c.provenance.producer,
      c.provenance.runId,
      c.provenance.policyVersion
    )
    count(context, CandidateCounters.Input)
    def value: String = c.normalizedValue.getOrElse(
      throw integrity(
        context,
        CandidateIntegrityReason.SchemaFailure,
        "conflict " + c.conflictId.value + " has no value scope"
      )
    )
    c.kind match {
      case ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot =>
        emit(
          context,
          CandidateKeys.Attach,
          text,
          c.namespace.wire,
          value,
          "1",
          c.sourceType.wire,
          c.snapshot,
          "0"
        )
        count(context, CandidateCounters.InputConflictsK)
      case ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord =>
        val record = c.recordId.getOrElse(
          throw integrity(
            context,
            CandidateIntegrityReason.SchemaFailure,
            "M conflict " + c.conflictId.value + " has no record scope"
          )
        )
        emit(
          context,
          CandidateKeys.Attach,
          text,
          c.namespace.wire,
          value,
          "1",
          c.sourceType.wire,
          c.snapshot,
          "1",
          record,
          "0"
        )
        count(context, CandidateCounters.InputConflictsM)
      case ExactConflictKind.MultipleValuesOnSubject =>
        count(context, CandidateCounters.SkippedConflictsS)
    }
  }
}

/** J05i reducer. Input: `(key, line)`, keys in byte order, partitioned on `(ns, value)`. One value
  * scope is processed across consecutive reduce calls: its G group, then per (st, snap) its K
  * conflict, then per record its M conflict, then the observations. Memory is O(1): the current
  * group, K and M IDs and the counts of each scope. Each observation goes to `attachments` with its
  * group ID and its K and M conflict IDs. A group or conflict with no observation after it is
  * ORPHAN_EXACT_RECORD, and a count that differs from the record's is EXACT_COUNT_MISMATCH.
  */
class AttachReducer extends CandidateReducer {
  protected def catalog: Vector[CounterName] = CandidateCounters.AttachCatalog

  private final class Scoped(val id: String, val record: ExactIdentifierConflict, val at: String) {
    var seen = 0L
  }

  private var scope: String = null
  private var group: ExactIdentifierGroup = null
  private var groupSeen = 0L
  private var observations = 0L
  private var k: Scoped = null
  private var m: Scoped = null

  private def finishScoped(s: Scoped, kind: String, context: Ctx): Unit =
    if (s != null) {
      if (s.seen == 0L)
        throw integrity(
          context,
          CandidateIntegrityReason.OrphanExactRecord,
          kind + " conflict " + s.id + " has no observation in its scope"
        )
      if (s.seen != s.record.observationCount)
        throw integrity(
          context,
          CandidateIntegrityReason.ExactCountMismatch,
          kind + " conflict " + s.id + " counts " + s.record.observationCount + " observations, " +
            s.seen + " were read"
        )
    }

  private def finishK(context: Ctx): Unit = { finishScoped(k, "K", context); k = null }
  private def finishM(context: Ctx): Unit = { finishScoped(m, "M", context); m = null }

  private def finishScope(context: Ctx): Unit =
    if (scope != null) {
      finishK(context)
      finishM(context)
      if (group != null) {
        if (groupSeen == 0L)
          throw integrity(
            context,
            CandidateIntegrityReason.OrphanExactRecord,
            "group " + group.groupId.value + " has no observation in its scope"
          )
        if (groupSeen != group.memberCount)
          throw integrity(
            context,
            CandidateIntegrityReason.ExactCountMismatch,
            "group " + group.groupId.value + " counts " + group.memberCount + " observations, " +
              groupSeen + " were read"
          )
      } else if (observations > 0L) count(context, CandidateCounters.SingleSubjectValues)
      scope = null
      group = null
      groupSeen = 0L
      observations = 0L
    }

  private def conflictOf(context: Ctx, line: String): ExactIdentifierConflict =
    ExactIdentifierConflict.read(line) match {
      case Right(c)     => c
      case Left(errors) =>
        throw integrity(
          context,
          CandidateIntegrityReason.UpstreamDecodeFailed,
          "a J04 conflict did not decode in J05i: " + CandidateTask.first(errors)
        )
    }

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Ctx
  ): Unit = {
    val text = key.toString
    val here = CandidateKeys.scope(text)
    if (here != scope) {
      finishScope(context)
      scope = here
    }
    val f = CandidateKeys.fields(text)
    val line = only(context, values, CandidateIntegrityReason.DuplicateUpstreamRecord, "a key")
    f(2) match {
      case "0" =>
        group = ExactIdentifierGroup.read(line) match {
          case Right(g)     => g
          case Left(errors) =>
            throw integrity(
              context,
              CandidateIntegrityReason.UpstreamDecodeFailed,
              "a J04 group did not decode in J05i: " + CandidateTask.first(errors)
            )
        }
      case _ =>
        val at = f(3) + CandidateKeys.Separator + f(4)
        f(5) match {
          case "0" =>
            finishK(context)
            finishM(context)
            val c = conflictOf(context, line)
            k = new Scoped(c.conflictId.value, c, at)
          case _ =>
            val atRecord = at + CandidateKeys.Separator + f(6)
            if (k != null && k.at != at) finishK(context)
            if (m != null && m.at != atRecord) finishM(context)
            f(7) match {
              case "0" =>
                val c = conflictOf(context, line)
                m = new Scoped(c.conflictId.value, c, atRecord)
              case _ => attach(line, context)
            }
        }
    }
  }

  private def contains(s: Scoped, o: ExactIdentifierObservation): Boolean =
    CandidateFeatures.conflictContains(s.record, o.subjectKind, o.subjectId, o.source, Vector(o))

  private def attach(line: String, context: Ctx): Unit = {
    val o = ExactIdentifierObservation.read(line) match {
      case Right(value) => value
      case Left(errors) =>
        throw integrity(
          context,
          CandidateIntegrityReason.UpstreamDecodeFailed,
          "a J03 observation did not decode in J05i: " + CandidateTask.first(errors)
        )
    }
    observations += 1L
    val groupId = Option(group).map(_.groupId)
    if (group != null) {
      groupSeen += 1L
      count(context, CandidateCounters.AttachedGroup)
    }
    val conflictK = Option(k).map { s =>
      if (!contains(s, o))
        throw integrity(
          context,
          CandidateIntegrityReason.ExactCountMismatch,
          "K conflict " + s.id + " does not contain observation " + o.observationId.value
        )
      s.seen += 1L
      count(context, CandidateCounters.AttachedConflictK)
      s.record.conflictId
    }
    val conflictM = Option(m).map { s =>
      if (!contains(s, o))
        throw integrity(
          context,
          CandidateIntegrityReason.ExactCountMismatch,
          "M conflict " + s.id + " does not contain observation " + o.observationId.value
        )
      s.seen += 1L
      count(context, CandidateCounters.AttachedConflictM)
      s.record.conflictId
    }
    CandidateSubjectOutputs.Attachments.write(
      outputs,
      IdentifierAttachmentCodec.render(IdentifierAttachment(o, groupId, conflictK, conflictM))
    )
    count(context, CandidateCounters.Accepted)
  }

  protected def finishOpen(context: Ctx): Unit = finishScope(context)
}

// ---- J05s -----------------------------------------------------------------------------------------

/** J05s mapper for the published works of one upstream role. Output: `(R␀st␀snap␀recordId␀0, work
  * line)`. The work line must carry exactly one SourceRef, equal to (its source, the upstream
  * snapshot, its `sourceRecordId`), the upstream run, and a policy its role accepts that equals the
  * run's label (`CandidateJobKeys.policyKey`); otherwise INTEGRITY.
  */
abstract class WorkSubjectMapper(role: CandidateRole) extends CandidateMapper {
  private val upstream: UpstreamRole = CandidateRole.upstreamRole(role).get
  private val source: SourceType = IdentifierObservations.expectedSource(upstream)
  private var accepted: Set[String] = null
  private val counter: CounterName =
    if (role == CandidateRole.DblpExtract) CandidateCounters.InputDblpWorks
    else CandidateCounters.InputSourceWorks

  override protected def setup(context: Ctx): Unit =
    accepted = CandidateUpstreams.acceptedPolicies(role, runLabel(context))

  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val text = line.toString
    val work = decoded(context, "a " + role.wire + " work line")(WorkRecord.read(text))
    val conf = context.getConfiguration
    val snapshot = CandidateJobKeys.string(conf, CandidateJobKeys.snapshotKey(role))
    val runId = CandidateJobKeys.string(conf, CandidateJobKeys.runIdKey(role))
    val policy = CandidateJobKeys.string(conf, CandidateJobKeys.policyKey(role))
    val expected = SourceRef.create(source, snapshot, work.sourceRecordId).toOption
    if (work.source != source || CandidateBinding.sourceOf(work) != expected || expected.isEmpty)
      throw integrity(
        context,
        CandidateIntegrityReason.UpstreamSourceMismatch,
        "work " + work.workId.value + " does not carry exactly its own " + role.wire + " SourceRef"
      )
    if (work.provenance.runId.value != runId)
      throw integrity(
        context,
        CandidateIntegrityReason.UpstreamSourceMismatch,
        "work " + work.workId.value + " names another " + role.wire + " run"
      )
    if (!work.provenance.policyVersion.exists(p => accepted.contains(p) && p == policy))
      throw integrity(
        context,
        CandidateIntegrityReason.UnsupportedUpstreamPolicy,
        "work " + work.workId.value + " is not under " + policy
      )
    val s = expected.get
    emit(context, CandidateKeys.Record, text, s.sourceType.wire, s.snapshot, s.recordId, "0")
    count(context, CandidateCounters.Input)
    count(context, counter)
  }
}

/** J05s mapper for J01 `works`. */
class DblpWorkSubjectMapper extends WorkSubjectMapper(CandidateRole.DblpExtract)

/** J05s mapper for J02 `works`. */
class SourceWorkSubjectMapper extends WorkSubjectMapper(CandidateRole.SourceNormalize)

/** J05s mapper for J05i `attachments`. Output: `(R␀st␀snap␀recordId␀2␀observationId, line)`, keyed
  * by the observation's single SourceRef; `workId` is never parsed (14 A-7).
  */
class AttachmentSubjectMapper extends CandidateMapper {
  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val text = line.toString
    val a = IdentifierAttachmentCodec.parse(text) match {
      case Right(value)  => value
      case Left(message) =>
        throw integrity(context, CandidateIntegrityReason.SchemaFailure, message)
    }
    val s = a.observation.source
    emit(
      context,
      CandidateKeys.Record,
      text,
      s.sourceType.wire,
      s.snapshot,
      s.recordId,
      "2",
      a.observation.observationId.value
    )
    count(context, CandidateCounters.Input)
    count(context, CandidateCounters.InputAttached)
  }
}

/** J05s mapper for J04 `conflicts`. Only S conflicts are used, keyed by their own `sourceType`,
  * `snapshot` and `recordId` scalars (14 A-7): `(R␀st␀snap␀recordId␀1␀conflictId, line)`.
  */
class ConflictSubjectMapper extends CandidateMapper {
  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val text = line.toString
    val c = decoded(context, "a J04 conflict")(ExactIdentifierConflict.read(text))
    checkIdentifierProvenance(
      context,
      "conflict " + c.conflictId.value,
      c.provenance.producer,
      c.provenance.runId,
      c.provenance.policyVersion
    )
    count(context, CandidateCounters.Input)
    if (c.kind == ExactConflictKind.MultipleValuesOnSubject) {
      val record = c.recordId.getOrElse(
        throw integrity(
          context,
          CandidateIntegrityReason.SchemaFailure,
          "S conflict " + c.conflictId.value + " has no record scope"
        )
      )
      emit(
        context,
        CandidateKeys.Record,
        text,
        c.sourceType.wire,
        c.snapshot,
        record,
        "1",
        c.conflictId.value
      )
      count(context, CandidateCounters.InputConflictsS)
    }
  }
}

/** J05s mapper for J02 `associations`, `blocking-key-v2` only (H3). Every line decodes as
  * `source-association-v1` (UPSTREAM_DECODE_FAILED), names the bound OpenAlex run and J02 as its
  * producer, under the run's OpenAlex pin (UNSUPPORTED_UPSTREAM_POLICY), with exactly one SourceRef
  * of the bound OpenAlex snapshot (UPSTREAM_SOURCE_MISMATCH). A `MENTION_INSTITUTION` association
  * is keyed by that SourceRef, `(R␀OPENALEX␀snap␀recordId␀3␀associationId, line)`; any other kind
  * is counted SKIPPED_ASSOCIATIONS and never emitted. Never wired under `blocking-key-v1`.
  */
class AssociationSubjectMapper extends CandidateMapper {
  private var snapshot: String = null
  private var runId: String = null
  private var policy: String = null

  override protected def setup(context: Ctx): Unit = {
    val conf = context.getConfiguration
    val role = CandidateRole.SourceNormalize
    if (!runLabel(context).isV2)
      throw integrity(
        context,
        CandidateIntegrityReason.UnsupportedUpstreamPolicy,
        "J02 associations are read under blocking-key-v2 only"
      )
    snapshot = CandidateJobKeys.string(conf, CandidateJobKeys.snapshotKey(role))
    runId = CandidateJobKeys.string(conf, CandidateJobKeys.runIdKey(role))
    policy = CandidateJobKeys.string(conf, CandidateJobKeys.policyKey(role))
  }

  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val text = line.toString
    val a = decoded(context, "a J02 association")(SourceAssociation.read(text))
    val p = a.provenance
    if (p.runId.value != runId || p.producer != SourceJobNames.Normalize)
      throw integrity(
        context,
        CandidateIntegrityReason.UpstreamSourceMismatch,
        "association " + a.associationId.value + " names another run or producer"
      )
    if (!p.policyVersion.contains(policy))
      throw integrity(
        context,
        CandidateIntegrityReason.UnsupportedUpstreamPolicy,
        "association " + a.associationId.value + " is not under " + policy
      )
    val s = p.sources match {
      case Vector(only)
          if p.sourcesPointer.isEmpty && only.sourceType == SourceType.OpenAlex &&
            only.snapshot == snapshot =>
        only
      case _ =>
        throw integrity(
          context,
          CandidateIntegrityReason.UpstreamSourceMismatch,
          "association " + a.associationId.value + " does not carry exactly one SourceRef of " +
            "the bound OpenAlex snapshot"
        )
    }
    count(context, CandidateCounters.Input)
    count(context, CandidateCounters.InputAssociations)
    if (a.kind != SourceAssociationKind.MentionInstitution)
      count(context, CandidateCounters.SkippedAssociations)
    else {
      emit(
        context,
        CandidateKeys.Record,
        text,
        s.sourceType.wire,
        s.snapshot,
        s.recordId,
        "3",
        a.associationId.value
      )
      count(context, CandidateCounters.InputMentionInstitutions)
    }
  }
}

/** J05s reducer. Input: `(key, line)` partitioned on (st, snap, recordId); in each record the work
  * line comes first, then its S conflicts, then its attached observations, then (under
  * `blocking-key-v2` only) its `MENTION_INSTITUTION` associations. It buffers one record, at most
  * `maxGroupBytes` (BOUND_EXCEEDED MAX_GROUP_BYTES), and writes the side lines of the run's label
  * to `subjects`: the work side, then one side per mention in position order, each built only
  * through core (`CandidateSide.forWork` and `forMention` under v1, `forWorkV2` and `forMentionV2`
  * under v2) and checked against its work (SIDE_BINDING_MISMATCH), and written by
  * `CandidateSides.write`, so a v1 side is `candidate-side-v1`, byte for byte as before, and a v2
  * side `candidate-side-v2`. A side above `maxSummaryBytes` is BOUND_EXCEEDED. An observation or S
  * conflict whose subject is not the work or one of its mentions is
  * OBSERVATION_SUBJECT_NOT_IN_RECORD, and one with no work line is ORPHAN_OBSERVATION. Under v2 it
  * also loads the venue names of both upstreams from the listed side inputs (re-hashed,
  * SIDE_INPUT_CHANGED) and applies the integrity rules of [[CandidateVenueJoin]] and
  * [[CandidateInstitutionJoin]].
  */
class SubjectReducer extends CandidateReducer {
  protected def catalog: Vector[CounterName] = CandidateCounters.subjectsCatalog(label)

  private var maxGroupBytes = 0L
  private var maxSummaryBytes = 0L

  private var scope: String = null
  private var work: WorkRecord = null
  private var conflicts = Vector.empty[ExactIdentifierConflict]
  private var attachments = Vector.empty[IdentifierAttachment]
  private var associations = Vector.empty[SourceAssociation]
  private var buffered = 0L
  private var venues: CandidateVenueJoin.Names = CandidateVenueJoin.empty

  override protected def setup(context: Ctx): Unit = {
    super.setup(context)
    val conf = context.getConfiguration
    maxGroupBytes = CandidateJobKeys.long(conf, CandidateJobKeys.MaxGroupBytes)
    maxSummaryBytes = CandidateJobKeys.long(conf, CandidateJobKeys.MaxSummaryBytes)
    if (label.isV2) loadVenues(conf, context)
    else if (CandidateJobKeys.venueInputs(conf).nonEmpty)
      throw integrity(
        context,
        CandidateIntegrityReason.UnsupportedUpstreamPolicy,
        "venue inputs are read under blocking-key-v2 only"
      )
  }

  private def expectedProducer(role: CandidateRole): String =
    if (role == CandidateRole.DblpExtract) JobNames.Extract else SourceJobNames.Normalize

  // BK2 section 5.1: the venue records of the two bound runs, each checked against its own run.
  private def loadVenues(conf: Configuration, context: Ctx): Unit =
    CandidateJobKeys.venueInputs(conf).foreach { case (role, path, sha) =>
      val p = new org.apache.hadoop.fs.Path(path)
      val fs = PublicationIo.raw(p.getFileSystem(conf))
      val bytes = {
        val in = fs.open(p)
        try in.readAllBytes()
        finally in.close()
      }
      if (
        "sha256:" + scholarchain.domain.IdHash.hex(scholarchain.domain.IdHash.sha256(bytes)) != sha
      )
        throw integrity(
          context,
          CandidateIntegrityReason.SideInputChanged,
          "a " + role.wire + " venues file differs from its listed hash"
        )
      val runId = CandidateJobKeys.string(conf, CandidateJobKeys.runIdKey(role))
      val policy = CandidateJobKeys.string(conf, CandidateJobKeys.policyKey(role))
      // Strict UTF-8 (order 458, NIT-3): these are another run's published bytes, and no gate
      // or pre-scan decodes them first (both only hash them), so malformed input is refused here,
      // never replaced by U+FFFD before `Venue.read`.
      val text = scholarchain.domain.StrictUtf8.decode(bytes) match {
        case Right(value) => value
        case Left(_)      =>
          throw integrity(
            context,
            CandidateIntegrityReason.UpstreamDecodeFailed,
            "a " + role.wire + " venues file is not well-formed UTF-8"
          )
      }
      text.split("\n").filter(_.nonEmpty).foreach { line =>
        val v = Venue.read(line) match {
          case Right(value) => value
          case Left(errors) =>
            throw integrity(
              context,
              CandidateIntegrityReason.UpstreamDecodeFailed,
              "a " + role.wire + " venue did not decode: " + CandidateTask.first(errors)
            )
        }
        if (v.provenance.runId.value != runId || v.provenance.producer != expectedProducer(role))
          throw integrity(
            context,
            CandidateIntegrityReason.UpstreamSourceMismatch,
            "venue " + v.venueId.value + " names another " + role.wire + " run or producer"
          )
        if (!v.provenance.policyVersion.contains(policy))
          throw integrity(
            context,
            CandidateIntegrityReason.UnsupportedUpstreamPolicy,
            "venue " + v.venueId.value + " is not under " + policy
          )
        venues = CandidateVenueJoin.add(venues, role, v) match {
          case Right(next)   => next
          case Left(message) =>
            throw integrity(context, CandidateIntegrityReason.VenueJoinFailed, message)
        }
      }
    }

  /** The MENTION side of the author at `position`. A seam for the binding specs only: production
    * builds it through `CandidateSide.forMention`, which binds the mention to its work's source.
    */
  protected def mentionSide(
      work: WorkRecord,
      position: Int,
      identifiers: Vector[CandidateSideIdentifier],
      conflictIds: Vector[ExactConflictId],
      runId: RunId
  ): Either[Vector[ValidationError], CandidateSide] =
    CandidateSide.forMention(
      work,
      position,
      identifiers,
      conflictIds,
      CandidateJobNames.Subjects,
      runId
    )

  private def hold(line: String, context: Ctx): Unit = {
    buffered += CandidateTask.bytes(line)
    if (buffered > maxGroupBytes)
      throw bound(
        context,
        CandidateBoundKind.GroupBytes,
        "one source record holds more than maxGroupBytes " + maxGroupBytes
      )
  }

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Ctx
  ): Unit = {
    val text = key.toString
    val here = CandidateKeys.scope(text)
    if (here != scope) {
      finish(context)
      scope = here
    }
    val f = CandidateKeys.fields(text)
    f(3) match {
      case "0" =>
        val line =
          only(context, values, CandidateIntegrityReason.SubjectIdCollision, "a work record")
        hold(line, context)
        work = WorkRecord.read(line) match {
          case Right(w)     => w
          case Left(errors) =>
            throw integrity(
              context,
              CandidateIntegrityReason.UpstreamDecodeFailed,
              "a work line did not decode in J05s: " + CandidateTask.first(errors)
            )
        }
      case "1" =>
        val line =
          only(context, values, CandidateIntegrityReason.DuplicateUpstreamRecord, "an S conflict")
        hold(line, context)
        conflicts = conflicts :+ (ExactIdentifierConflict.read(line) match {
          case Right(c)     => c
          case Left(errors) =>
            throw integrity(
              context,
              CandidateIntegrityReason.UpstreamDecodeFailed,
              "an S conflict did not decode in J05s: " + CandidateTask.first(errors)
            )
        })
      case "2" =>
        val line =
          only(context, values, CandidateIntegrityReason.DuplicateUpstreamRecord, "an observation")
        hold(line, context)
        attachments = attachments :+ (IdentifierAttachmentCodec.parse(line) match {
          case Right(a)      => a
          case Left(message) =>
            throw integrity(context, CandidateIntegrityReason.SchemaFailure, message)
        })
      case "3" if label.isV2 =>
        val line =
          only(context, values, CandidateIntegrityReason.DuplicateUpstreamRecord, "an association")
        hold(line, context)
        associations = associations :+ (SourceAssociation.read(line) match {
          case Right(a)     => a
          case Left(errors) =>
            throw integrity(
              context,
              CandidateIntegrityReason.UpstreamDecodeFailed,
              "an association did not decode in J05s: " + CandidateTask.first(errors)
            )
        })
      case other =>
        throw integrity(
          context,
          CandidateIntegrityReason.KeyRuleViolated,
          "a J05s key of kind " + other + " under " + label.blocking
        )
    }
  }

  private def notInRecord(context: Ctx, what: String): RuntimeException =
    integrity(
      context,
      CandidateIntegrityReason.ObservationSubjectNotInRecord,
      what + " is neither the work nor one of its mentions"
    )

  private def finish(context: Ctx): Unit =
    if (scope != null) {
      val w = work
      val cs = conflicts
      val as = attachments
      val links = associations
      scope = null
      work = null
      conflicts = Vector.empty
      attachments = Vector.empty
      associations = Vector.empty
      buffered = 0L
      if (w == null) {
        if (cs.isEmpty && as.isEmpty && links.nonEmpty)
          throw integrity(
            context,
            CandidateIntegrityReason.AssociationNotInRecord,
            "an institution association names a source record that no published work has"
          )
        throw integrity(
          context,
          CandidateIntegrityReason.OrphanObservation,
          "an observation or S conflict names a source record that no published work has"
        )
      }
      build(w, cs, as, links, context)
    }

  /** The `candidate-side-v2` MENTION side of the author at `position`, with its institution set. */
  protected def mentionSideV2(
      work: WorkRecord,
      position: Int,
      institutions: Vector[CandidateSideInstitution],
      identifiers: Vector[CandidateSideIdentifier],
      conflictIds: Vector[ExactConflictId],
      runId: RunId
  ): Either[Vector[ValidationError], CandidateSide] =
    CandidateSide.forMentionV2(
      work,
      position,
      institutions,
      identifiers,
      conflictIds,
      CandidateJobNames.Subjects,
      runId
    )

  private def build(
      w: WorkRecord,
      cs: Vector[ExactIdentifierConflict],
      as: Vector[IdentifierAttachment],
      links: Vector[SourceAssociation],
      context: Ctx
  ): Unit = {
    val src = CandidateBinding
      .sourceOf(w)
      .getOrElse(
        throw integrity(
          context,
          CandidateIntegrityReason.UpstreamSourceMismatch,
          "work " + w.workId.value + " has no single SourceRef"
        )
      )
    val workId = w.workId.value
    val mentionIds = w.authors.map(_.mentionId.value).toSet
    as.foreach { a =>
      val o = a.observation
      val inRecord = o.subjectKind match {
        case SourceSubjectKind.Work    => o.subjectId == workId
        case SourceSubjectKind.Mention => mentionIds(o.subjectId)
        case _                         => false
      }
      if (!inRecord || o.source != src)
        throw notInRecord(context, "observation " + o.observationId.value)
    }
    cs.foreach { c =>
      val subject = c.subjectId.getOrElse("")
      val kind =
        if (subject == workId) Some(SourceSubjectKind.Work)
        else if (mentionIds(subject)) Some(SourceSubjectKind.Mention)
        else None
      val contained = kind.exists(k =>
        k == c.subjectKind && CandidateFeatures.conflictContains(c, k, subject, src, Vector.empty)
      )
      if (!contained) throw notInRecord(context, "S conflict " + c.conflictId.value)
      count(context, CandidateCounters.AttachedConflictS)
    }
    def identifiers(of: Vector[IdentifierAttachment]): Vector[CandidateSideIdentifier] =
      of.map { a =>
        schema(context, "a side identifier")(
          CandidateSideIdentifier.create(
            a.observation.namespace,
            a.observation.normalizedValue,
            a.groupId
          )
        )
      }
    def conflictIds(subject: String, of: Vector[IdentifierAttachment]): Vector[ExactConflictId] =
      cs.filter(_.subjectId.contains(subject)).map(_.conflictId) ++
        of.flatMap(a => a.conflictK.toVector ++ a.conflictM.toVector)
    val ownWork = as.filter(_.observation.subjectId == workId)
    val workIdentifiers = identifiers(ownWork)
    // BK2 sections 5.1 and 6.1, v2 only: the venue name and the institution sets.
    val venueName =
      if (!label.isV2) None
      else
        CandidateVenueJoin.nameOf(venues, w) match {
          case Right(name)   => name
          case Left(message) =>
            throw integrity(context, CandidateIntegrityReason.VenueJoinFailed, message)
        }
    val institutions =
      if (!label.isV2) CandidateInstitutionJoin.Joined(Map.empty, 0L)
      else
        CandidateInstitutionJoin.join(w, src, links) match {
          case Right(joined)           => joined
          case Left((reason, message)) => throw integrity(context, reason, message)
        }
    val workSide = schema(context, "a WORK side")(
      if (label.isV2)
        CandidateSide.forWorkV2(
          w,
          venueName,
          workIdentifiers,
          conflictIds(workId, ownWork),
          CandidateJobNames.Subjects,
          runId
        )
      else
        CandidateSide.forWork(
          w,
          workIdentifiers,
          conflictIds(workId, ownWork),
          CandidateJobNames.Subjects,
          runId
        )
    )
    write(workSide, w, None, context)
    count(context, CandidateCounters.SidesWork)
    if (workSide.venueName.isDefined) count(context, CandidateCounters.WorkSidesWithVenueName)
    w.authors.indices.foreach { p =>
      val m = w.authors(p).mentionId.value
      val own = as.filter(a =>
        a.observation.subjectKind == SourceSubjectKind.Mention && a.observation.subjectId == m
      )
      val ids = identifiers(own) ++ workIdentifiers
      val side = schema(context, "a MENTION side")(
        if (label.isV2)
          mentionSideV2(
            w,
            p,
            institutions.byMention.getOrElse(m, Vector.empty),
            ids,
            conflictIds(m, own),
            runId
          )
        else mentionSide(w, p, ids, conflictIds(m, own), runId)
      )
      if (side.source.sourceType == SourceType.Dblp && side.institutions.nonEmpty)
        throw integrity(
          context,
          CandidateIntegrityReason.DblpInstitutionPresent,
          "DBLP mention side " + side.subjectId + " carries an institution"
        )
      write(side, w, Some(p), context)
      count(context, CandidateCounters.SidesMention)
      if (side.institutions.nonEmpty) count(context, CandidateCounters.MentionSidesWithInstitutions)
    }
    if (institutions.unkeyed > 0L)
      count(context, CandidateCounters.UnkeyedInstitutions, institutions.unkeyed)
    count(context, CandidateCounters.Accepted)
  }

  private def write(
      side: CandidateSide,
      w: WorkRecord,
      position: Option[Int],
      context: Ctx
  ): Unit = {
    CandidateBinding.problem(side, w, position).foreach { p =>
      throw integrity(
        context,
        CandidateIntegrityReason.SideBindingMismatch,
        side.subjectId + ": " + p
      )
    }
    CandidateTask.labelProblem(side, label).foreach { p =>
      throw integrity(
        context,
        CandidateIntegrityReason.SchemaFailure,
        "side " + side.subjectId + " " + p
      )
    }
    // `CandidateSides.write`: a v1 side through `candidate-side-v1`, unchanged; a v2 side through
    // `candidate-side-v2`, which keeps `venueName` and `institutions` (`CandidateSide.write` would
    // drop them).
    val line = CandidateSides.write(side)
    if (CandidateTask.bytes(line) > maxSummaryBytes)
      throw bound(
        context,
        CandidateBoundKind.SummaryBytes,
        "the side of " + side.subjectId + " holds more than maxSummaryBytes " + maxSummaryBytes
      )
    CandidateSubjectOutputs.Subjects.write(outputs, line)
  }

  protected def finishOpen(context: Ctx): Unit = finish(context)
}
