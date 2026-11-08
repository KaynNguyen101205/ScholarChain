package scholarchain.hadoop

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.io.{LongWritable, NullWritable, Text}
import org.apache.hadoop.mapreduce.lib.output.MultipleOutputs
import org.apache.hadoop.mapreduce.{Mapper, Reducer}

import scholarchain.domain.{
  Enc,
  ExactConflictKind,
  ExactIdentifierConflict,
  ExactIdentifierGroup,
  ExactIdentifierObservation,
  ExactMemberDigest,
  ExactObservationId,
  IdentifierNamespace,
  RunId,
  SourceType,
  ValidationError
}

// J03 ExactIdentifierIndexJob and J04 ExactIdentifierJoinJob. Their full contracts are the J03/J04
// section of modules/hadoop/JOBS.md. Mappers and reducers are top-level with a public no-argument
// constructor, because Hadoop creates them by reflection.

/** The job-configuration keys of J03 and J04. They carry run parameters to tasks, and they are not
  * application configuration keys (RR9). The identifier run ID, its label and the signals directory
  * use [[JobKeys]], because [[TaskSignal]] and `JobKeys.runId` read them there.
  */
object IdentifierJobKeys {
  private val Prefix = "scholarchain.identifier."

  def runIdKey(role: UpstreamRole): String = Prefix + role.wire + ".run.id"
  def snapshotKey(role: UpstreamRole): String = Prefix + role.wire + ".snapshot"

  /** The upstream policy label of the run, run-scoped: the label the DBLP pre-scan observed, or,
    * for SOURCE_NORMALIZE, the bound source's label: the OPENALEX run's recorded
    * `openalex-slice-v1` or `openalex-slice-v2`, or `crossref-slice-v1`.
    */
  def policyKey(role: UpstreamRole): String = Prefix + role.wire + ".policy"

  /** The source the run bound for a role, run-scoped (4H): `DBLP`, or `OPENALEX` or `CROSSREF` for
    * SOURCE_NORMALIZE. A task fails when it is missing or not a source the role accepts.
    */
  def sourceKey(role: UpstreamRole): String = Prefix + role.wire + ".source"

  val MaxObservationsPerRecord: String = Prefix + "max.observations.per.record"
  val MaxGroupValues: String = Prefix + "max.group.values"
  val MaxGroupBytes: String = Prefix + "max.group.bytes"
  val MemberLimit: String = Prefix + "max.group.observations"

  /** Phase 4K: set to `true` only when the run binds an ORCID_CLAIMS upstream. Only then does the
    * J04 observation mapper also emit the `L` family of `doi` observations.
    */
  val OrcidBound: String = Prefix + "orcid.bound"

  private def required(conf: Configuration, key: String): String =
    Option(conf.get(key)).getOrElse(throw new IllegalStateException("missing job setting " + key))

  def int(conf: Configuration, key: String): Int = required(conf, key).toInt
  def long(conf: Configuration, key: String): Long = required(conf, key).toLong

  def runId(conf: Configuration, key: String): RunId =
    RunId.parse(required(conf, key)) match {
      case Right(id)    => id
      case Left(errors) => throw new IllegalStateException(errors.mkString("; "))
    }

  /** The bound source of `role`: the value of [[sourceKey]], which must name a source the role
    * accepts (`IdentifierObservations.acceptedSources`). Anything else fails the task.
    */
  def source(conf: Configuration, role: UpstreamRole): SourceType = {
    val key = sourceKey(role)
    val wire = required(conf, key)
    SourceType
      .fromWire(wire)
      .filter(IdentifierObservations.acceptedSources(role).contains)
      .getOrElse(
        throw new IllegalStateException(
          "job setting " + key + " is not a source the " + role.wire + " role accepts"
        )
      )
  }

  /** The upstream facts a J03 task of `role` reads. */
  def context(conf: Configuration, role: UpstreamRole): UpstreamContext =
    UpstreamContext(
      role,
      source(conf, role),
      required(conf, snapshotKey(role)),
      runId(conf, runIdKey(role)),
      JobKeys.runId(conf),
      int(conf, MaxObservationsPerRecord),
      required(conf, policyKey(role))
    )
}

/** J03's and J04's named outputs. */
object IdentifierOutputs {
  val Observations: NamedOutput = NamedOutput("observations")
  val Rejects: NamedOutput = NamedOutput("rejects")
  val Stats: NamedOutput = NamedOutput("stats")
  val Groups: NamedOutput = NamedOutput("groups")
  val Conflicts: NamedOutput = NamedOutput("conflicts")

  val Index: Vector[NamedOutput] = Vector(Observations, Rejects, Stats)
  val Join: Vector[NamedOutput] = Vector(Groups, Conflicts, Stats)

  /** Phase 4K, J03, ORCID_CLAIMS upstream only: `orcid-doi-index-v1` lines. */
  val OrcidDoiIndex: NamedOutput = NamedOutput("orcid-doi-index")

  /** Phase 4K, J04, ORCID_CLAIMS upstream only: `orcid-doi-listing-v1` lines. */
  val OrcidDoiListings: NamedOutput = NamedOutput("orcid-doi-listings")

  /** The named outputs a job registers when the run binds an ORCID_CLAIMS upstream, in addition to
    * [[Index]] or [[Join]]. A run without one registers neither, so it is unchanged.
    */
  val OrcidIndex: Vector[NamedOutput] = Vector(OrcidDoiIndex)
  val OrcidJoin: Vector[NamedOutput] = Vector(OrcidDoiListings)
}

private[hadoop] object IdentifierTask {
  def raise(conf: Configuration, attempt: String, failure: IntegrityFailure): RuntimeException =
    TaskSignal.raise(conf, attempt, IntegrityFailure.signal(failure))

  def first(errors: Vector[ValidationError]): String =
    errors.headOption.map(e => e.path + " " + e.message).getOrElse("no detail")
}

/** J03 mapper. Input: `(offset, one gated upstream line)`. Output, as `(Text, Text)`:
  *   - each eligible observation: `(O␀namespace␀value␀observationId, observation line)`;
  *   - a record above `maxObservationsPerRecord`: `(R␀lineSha256, identifier-reject-v1 line)`, and
  *     no observation of it.
  *
  * An upstream integrity failure writes an INTEGRITY signal and fails the task. Subclasses fix the
  * role, so each gated file goes to the mapper of its own upstream.
  */
abstract class ObservationMapper(role: UpstreamRole)
    extends Mapper[LongWritable, Text, Text, Text] {
  private type Context = Mapper[LongWritable, Text, Text, Text]#Context

  private var upstream: UpstreamContext = null
  private val outKey = new Text
  private val outValue = new Text

  protected def observe(line: String, context: UpstreamContext): ObservationOutcome

  override protected def setup(context: Context): Unit =
    upstream = IdentifierJobKeys.context(context.getConfiguration, role)

  private def emit(key: String, value: String, context: Context): Unit = {
    outKey.set(key)
    outValue.set(value)
    context.write(outKey, outValue)
  }

  override protected def map(offset: LongWritable, line: Text, context: Context): Unit = {
    val outcome = observe(line.toString, upstream)
    outcome match {
      case Observed(observations, _) =>
        observations.foreach { o =>
          val line = ExactIdentifierObservation.write(o)
          emit(
            IdentifierKeys.key(
              IdentifierKeys.Observation,
              Vector(o.namespace.wire, o.normalizedValue, o.observationId.value)
            ),
            line,
            context
          )
          // The collision family: keyed by the observation ID alone, so two records at one
          // location meet in one reduce call whatever their values (08 §3, repair 4D-HADOOP-2).
          emit(
            IdentifierKeys.key(IdentifierKeys.Collision, Vector(o.observationId.value)),
            line,
            context
          )
        }
      case ClaimOutcome(index, _) =>
        index.foreach { case (mapKey, value) => emit(mapKey, value, context) }
      case RejectedObservationRecord(reject, _) =>
        emit(
          IdentifierKeys.key(IdentifierKeys.Reject, Vector(reject.lineSha256)),
          IdentifierRejectRecord.write(reject),
          context
        )
      case IntegrityFailed(failure) =>
        throw IdentifierTask.raise(
          context.getConfiguration,
          context.getTaskAttemptID.toString,
          failure
        )
    }
    TaskCounters(outcome.tally, name => context.getCounter(name.group, name.name))
  }
}

/** J03 mapper for J01 `works` lines (DBLP, the run's observed `dblp-slice-v1` or `-v2` label). */
class DblpObservationMapper extends ObservationMapper(UpstreamRole.DblpExtract) {
  protected def observe(line: String, context: UpstreamContext): ObservationOutcome =
    IdentifierObservations.dblpWork(line, context)
}

/** J03 mapper for J02 `assertions` lines, under the bound source and its paired policy: (OPENALEX,
  * the observed `openalex-slice-v1` or `openalex-slice-v2`) or (CROSSREF, `crossref-slice-v1`).
  */
class AssertionObservationMapper extends ObservationMapper(UpstreamRole.SourceNormalize) {
  protected def observe(line: String, context: UpstreamContext): ObservationOutcome =
    IdentifierObservations.assertion(line, context)
}

/** Phase 4K, J03 mapper for J02 `claims` lines (ORCID, `orcid-works-slice-v1`). An index-eligible
  * claim emits `(L␀doi␀value␀holder␀ordinal, orcid-doi-index-v1 line)`; every other claim emits
  * nothing and is counted by its DOI status. It never emits an `O`, `C` or `R` key, so no C5 output
  * changes.
  */
class OrcidClaimMapper extends ObservationMapper(UpstreamRole.OrcidClaims) {
  protected def observe(line: String, context: UpstreamContext): ObservationOutcome =
    OrcidClaimObservations.claim(line, context)
}

/** J03 reducer. Input: `(key, lines)`, grouped by `Text` bytes, keys in byte order. Partitioned on
  * the scope `(namespace, value)`, so one key's observations are contiguous on one reducer.
  *   - `O`: the distinct values of one observation ID, bounded by `maxGroupValues` and
  *     `maxGroupBytes`. One distinct value goes to `observations`; byte-identical repeats count
  *     IDENTICAL_REPEAT; two different values are FAILED OBSERVATION_ID_COLLISION.
  *   - `C`: every record of one observation ID, partitioned on the ID alone, so records of one ID
  *     with different values meet here. A second distinct record is FAILED
  *     OBSERVATION_ID_COLLISION, before J03 is published. Nothing is written or counted.
  *   - `R`: every value goes to `rejects`.
  *
  * `stats` gets one line per key `(namespace, value)`, a pure function of the key's observations,
  * written when the next key starts or in cleanup.
  */
class ObservationIndexReducer extends Reducer[Text, Text, NullWritable, Text] {
  private type Context = Reducer[Text, Text, NullWritable, Text]#Context

  private var outputs: MultipleOutputs[NullWritable, Text] = null
  private var maxGroupValues = 0
  private var maxGroupBytes = 0L
  private var currentScope: String = null
  private var currentFields: Vector[String] = Vector.empty
  private var currentObservations = 0L

  override protected def setup(context: Context): Unit = {
    outputs = new MultipleOutputs(context)
    maxGroupValues =
      IdentifierJobKeys.int(context.getConfiguration, IdentifierJobKeys.MaxGroupValues)
    maxGroupBytes =
      IdentifierJobKeys.long(context.getConfiguration, IdentifierJobKeys.MaxGroupBytes)
  }

  private def count(context: Context, name: CounterName, amount: Long): Unit =
    context.getCounter(name.group, name.name).increment(amount)

  private def flush(): Unit =
    if (currentScope != null) {
      IdentifierOutputs.Stats.write(
        outputs,
        JobFailure.line(
          "kind" -> Enc.str("key"),
          "namespace" -> Enc.str(currentFields(0)),
          "normalizedValue" -> Enc.str(currentFields(1)),
          "observations" -> Enc.long(currentObservations)
        )
      )
      currentScope = null
    }

  private def collect(key: String, values: java.lang.Iterable[Text], context: Context) = {
    val group = new SourceGroupValues(maxGroupValues, maxGroupBytes)
    val iterator = values.iterator()
    while (iterator.hasNext)
      group.add(iterator.next()).foreach { bound =>
        // A second distinct value under one observation ID is a collision whatever the bounds
        // say, so it is reported as INTEGRITY, never masked by a bound (10 N6).
        if (group.distinctValues >= 1) throw collision(key, context)
        throw TaskSignal.raise(
          context.getConfiguration,
          context.getTaskAttemptID.toString,
          TaskSignal(bound.wire, "an observation key holds more values than its bound")
        )
      }
    group
  }

  private def collision(key: String, context: Context): RuntimeException =
    IdentifierTask.raise(
      context.getConfiguration,
      context.getTaskAttemptID.toString,
      IntegrityFailure(
        IntegrityReason.ObservationIdCollision,
        "observation ID " + IdentifierKeys.fields(key).last + " is carried by two different records"
      )
    )

  // `C`: every record carried by one observation ID, whatever its value. It holds the first record's
  // bytes only and compares each further record with them, so memory is one record. A record with
  // other bytes is FAILED OBSERVATION_ID_COLLISION. It writes nothing and counts nothing:
  // byte-identical repeats are counted once, as IDENTICAL_REPEAT, by the `O` family.
  private def checkCollision(
      text: String,
      values: java.lang.Iterable[Text],
      context: Context
  ): Unit = {
    val iterator = values.iterator()
    val first = new Text(iterator.next())
    while (iterator.hasNext) if (iterator.next() != first) throw collision(text, context)
  }

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Context
  ): Unit = {
    val text = key.toString
    IdentifierKeys.family(text) match {
      case IdentifierKeys.Observation =>
        val scope = IdentifierKeys.scope(text)
        if (scope != currentScope) {
          flush()
          currentScope = scope
          currentFields = IdentifierKeys.fields(text)
          currentObservations = 0L
        }
        val group = collect(text, values, context)
        if (group.distinctValues != 1) throw collision(text, context)
        IdentifierOutputs.Observations.write(outputs, group.sorted.head._1)
        count(context, IdentifierCounters.PublishedObservations, 1L)
        count(context, IdentifierCounters.IdenticalRepeat, group.totalValues - 1L)
        currentObservations += 1L
      case IdentifierKeys.Collision =>
        flush()
        checkCollision(text, values, context)
      case IdentifierKeys.Reject =>
        flush()
        val iterator = values.iterator()
        while (iterator.hasNext) IdentifierOutputs.Rejects.write(outputs, iterator.next())
      case IdentifierKeys.Listing =>
        // Phase 4K: one ORCID claim key. `L` sorts before `O`, so no `O` scope is pending here
        // and the `stats` lines are written exactly as without ORCID.
        flush()
        val iterator = values.iterator()
        val first = new Text(iterator.next())
        if (iterator.hasNext)
          throw IdentifierTask.raise(
            context.getConfiguration,
            context.getTaskAttemptID.toString,
            IntegrityFailure(
              IntegrityReason.OrcidClaimKeyCollision,
              "one ORCID claim key reached J03 with more than one line"
            )
          )
        IdentifierOutputs.OrcidDoiIndex.write(outputs, first)
        count(context, IdentifierCounters.PublishedOrcidIndex, 1L)
      case other =>
        throw new IllegalStateException("a J03 key with no known family: " + other)
    }
  }

  override protected def cleanup(context: Context): Unit = {
    flush()
    outputs.close()
  }
}

/** J04 mapper. Input: `(offset, one J03 observations line)`. Each observation is emitted twice per
  * scope family that applies to its namespace (see [[IdentifierKeys]]):
  *   - `G`, every namespace: the exact-agreement group of `(namespace, value)`;
  *   - `K`, `doi` and `openalex-work`: KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT;
  *   - `M`, `orcid` and `openalex-author`: KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD;
  *   - `S`, every namespace: MULTIPLE_VALUES_ON_SUBJECT and the DUPLICATE count.
  *
  * Pass `A` carries an empty value and orders the scope by what it counts; pass `B` carries the
  * line and orders it by observationId.
  */
class ObservationJoinMapper extends Mapper[LongWritable, Text, Text, Text] {
  private type Context = Mapper[LongWritable, Text, Text, Text]#Context

  private val outKey = new Text
  private val outValue = new Text
  private val empty = new Text
  private var orcidBound = false

  override protected def setup(context: Context): Unit =
    orcidBound = context.getConfiguration.getBoolean(IdentifierJobKeys.OrcidBound, false)

  private def emit(key: String, value: Text, context: Context): Unit = {
    outKey.set(key)
    context.write(outKey, value)
  }

  override protected def map(offset: LongWritable, line: Text, context: Context): Unit = {
    val text = line.toString
    val o = ExactIdentifierObservation.read(text) match {
      case Right(value) => value
      case Left(errors) =>
        throw IdentifierTask.raise(
          context.getConfiguration,
          context.getTaskAttemptID.toString,
          IntegrityFailure(
            IntegrityReason.UpstreamDecodeFailed,
            "a J03 observations line did not decode: " + IdentifierTask.first(errors)
          )
        )
    }
    outValue.set(text)
    val ns = o.namespace.wire
    val v = o.normalizedValue
    val id = o.observationId.value
    val st = o.source.sourceType.wire
    val snap = o.source.snapshot
    val rec = o.source.recordId
    val subject = o.subjectId
    import IdentifierKeys.*
    def both(family: Char, scope: Vector[String], counted: Vector[String]): Unit = {
      emit(key(family, scope ++ Vector(CountPass) ++ counted :+ id), empty, context)
      emit(key(family, scope ++ Vector(MemberPass, id)), outValue, context)
    }
    both(Group, Vector(ns, v), Vector(st, subject))
    if (ExactConflictKind.applies(ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot, o.namespace))
      both(Records, Vector(ns, v, st, snap), Vector(rec, subject))
    if (ExactConflictKind.applies(ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord, o.namespace))
      both(RecordSubjects, Vector(ns, v, st, snap, rec), Vector(subject))
    both(SubjectValues, Vector(ns, st, snap, rec, subject), Vector(v))
    // Phase 4K: with an ORCID_CLAIMS upstream, every `doi` observation also reaches its listing
    // scope, so a listing record can name the key's observations and its C5 group.
    if (orcidBound && o.namespace == IdentifierNamespace.Doi) {
      emit(key(Listing, Vector(ns, v, CountPass, "0", st, subject, id)), empty, context)
      emit(key(Listing, Vector(ns, v, MemberPass, "0", id)), outValue, context)
    }
    context.getCounter(IdentifierCounters.Input.group, IdentifierCounters.Input.name).increment(1L)
    context
      .getCounter(IdentifierCounters.Accepted.group, IdentifierCounters.Accepted.name)
      .increment(1L)
  }
}

/** Phase 4K, J04 mapper for J03 `orcid-doi-index` lines. Each index-eligible ORCID claim emits
  * `(L␀doi␀value␀A␀1␀holder␀ordinal, empty)` and `(L␀doi␀value␀B␀1␀holder␀ordinal, index line)`. It
  * counts ORCID_INDEX_READ only: J04's `INPUT` and `ACCEPTED` stay the observations read.
  */
class OrcidListingJoinMapper extends Mapper[LongWritable, Text, Text, Text] {
  private type Context = Mapper[LongWritable, Text, Text, Text]#Context

  private val outKey = new Text
  private val empty = new Text
  private var runId: RunId = null

  override protected def setup(context: Context): Unit =
    runId = JobKeys.runId(context.getConfiguration)

  private def emit(key: String, value: Text, context: Context): Unit = {
    outKey.set(key)
    context.write(outKey, value)
  }

  override protected def map(offset: LongWritable, line: Text, context: Context): Unit = {
    val record = OrcidDoiIndexRecord.read(line.toString) match {
      case Right(value)  => value
      case Left(problem) =>
        throw IdentifierTask.raise(
          context.getConfiguration,
          context.getTaskAttemptID.toString,
          IntegrityFailure(
            IntegrityReason.UpstreamDecodeFailed,
            "a J03 orcid-doi-index line did not decode: " + problem
          )
        )
    }
    if (record.provenance.runId != runId)
      throw IdentifierTask.raise(
        context.getConfiguration,
        context.getTaskAttemptID.toString,
        IntegrityFailure(
          IntegrityReason.UpstreamSourceMismatch,
          "a J03 orcid-doi-index line names another identifier run"
        )
      )
    import IdentifierKeys.*
    val scope = Vector(IdentifierNamespace.Doi.wire, record.normalizedValue)
    val member =
      Vector("1", record.claim.orcid, OrcidListingKeys.ordinal(record.claim.putCodeOrdinal))
    emit(key(Listing, scope ++ Vector(CountPass) ++ member), empty, context)
    emit(key(Listing, scope ++ Vector(MemberPass) ++ member), line, context)
    context
      .getCounter(IdentifierCounters.OrcidIndexRead.group, IdentifierCounters.OrcidIndexRead.name)
      .increment(1L)
  }
}

/** J04 reducer. Input: `(key, values)`, grouped by `Text` bytes, keys in byte order, partitioned on
  * the scope prefix. One scope is processed across consecutive reduce calls: its `A` keys first,
  * counting in constant memory, then its `B` keys in observationId order. At most `memberLimit`
  * observations are buffered; past that the scope is oversize, and the member digest is streamed
  * with `ExactMemberDigest.Builder`. A scope is finished when the next one starts, or in cleanup.
  *   - `G`: 2 or more distinct subjects give one `exact-identifier-group-v1` to `groups`; one
  *     subject counts SINGLE_SUBJECT_KEYS.
  *   - `K`, `M`, `S`: the conflict of the family, when its condition holds, to `conflicts`.
  *
  * No candidate pair is ever emitted. A contract refusal is FAILED SCHEMA_FAILURE.
  */
class ObservationJoinReducer extends Reducer[Text, Text, NullWritable, Text] {
  private type Context = Reducer[Text, Text, NullWritable, Text]#Context

  private var outputs: MultipleOutputs[NullWritable, Text] = null
  private var memberLimit = 0
  private var runId: RunId = null
  private var state: ScopeState = null

  private final class ScopeState(val scope: String, val family: Char, val fields: Vector[String]) {
    var counted = 0L
    var members = 0L
    var entities = 0L
    var lastEntity: String = null
    var records = 0L
    var lastRecord: String = null
    var sources = Set.empty[String]
    var buffer = Vector.empty[ExactIdentifierObservation]
    var builder: ExactMemberDigest.Builder = null
  }

  override protected def setup(context: Context): Unit = {
    outputs = new MultipleOutputs(context)
    memberLimit = IdentifierJobKeys.int(context.getConfiguration, IdentifierJobKeys.MemberLimit)
    runId = JobKeys.runId(context.getConfiguration)
    count(context, IdentifierCounters.EmittedPair, 0L)
  }

  private def count(context: Context, name: CounterName, amount: Long): Unit =
    context.getCounter(name.group, name.name).increment(amount)

  private def integrity(context: Context, reason: IntegrityReason, detail: String) =
    IdentifierTask.raise(
      context.getConfiguration,
      context.getTaskAttemptID.toString,
      IntegrityFailure(reason, detail)
    )

  private def schema[A](context: Context, what: String)(
      result: Either[Vector[ValidationError], A]
  ): A =
    result match {
      case Right(value) => value
      case Left(errors) =>
        throw integrity(
          context,
          IntegrityReason.SchemaFailure,
          what + " was refused by its contract: " + IdentifierTask.first(errors)
        )
    }

  private def onlyValue(key: String, values: java.lang.Iterable[Text], context: Context): String = {
    val iterator = values.iterator()
    val first = iterator.next().toString
    var repeats = 0L
    while (iterator.hasNext) {
      if (iterator.next().toString != first)
        throw integrity(
          context,
          IntegrityReason.ObservationIdCollision,
          "an observation ID reached J04 with two different records"
        )
      repeats += 1L
    }
    count(context, IdentifierCounters.IdenticalRepeat, repeats)
    first
  }

  private def countPass(s: ScopeState, rest: Vector[String]): Unit = {
    s.counted += 1L
    s.family match {
      case IdentifierKeys.Group =>
        s.sources += rest(0)
        val entity = rest(0) + IdentifierKeys.Separator + rest(1)
        if (entity != s.lastEntity) { s.entities += 1L; s.lastEntity = entity }
      case IdentifierKeys.Records =>
        if (rest(0) != s.lastRecord) { s.records += 1L; s.lastRecord = rest(0) }
        val entity = rest(0) + IdentifierKeys.Separator + rest(1)
        if (entity != s.lastEntity) { s.entities += 1L; s.lastEntity = entity }
      case _ =>
        if (rest(0) != s.lastEntity) { s.entities += 1L; s.lastEntity = rest(0) }
    }
  }

  private def memberPass(s: ScopeState, line: String, context: Context): Unit = {
    val o = ExactIdentifierObservation.read(line) match {
      case Right(value) => value
      case Left(errors) =>
        throw integrity(
          context,
          IntegrityReason.UpstreamDecodeFailed,
          "a J03 observation did not decode in J04: " + IdentifierTask.first(errors)
        )
    }
    s.members += 1L
    if (s.builder == null && s.members <= memberLimit) s.buffer = s.buffer :+ o
    else {
      if (s.builder == null) {
        s.builder =
          if (s.family == IdentifierKeys.Group) ExactMemberDigest.groupBuilder()
          else ExactMemberDigest.conflictBuilder()
        s.buffer.foreach(b => add(s, b.observationId, context))
        s.buffer = Vector.empty
      }
      add(s, o.observationId, context)
    }
  }

  private def add(s: ScopeState, id: ExactObservationId, context: Context): Unit =
    s.builder.add(id) match {
      case Right(_)     => ()
      case Left(errors) =>
        throw integrity(
          context,
          IntegrityReason.SchemaFailure,
          "the member digest refused an observation ID: " + IdentifierTask.first(errors)
        )
    }

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Context
  ): Unit = {
    val text = key.toString
    if (IdentifierKeys.family(text) == IdentifierKeys.Listing) {
      finish(context)
      listingReduce(text, values, context)
    } else c5Reduce(text, values, context)
  }

  // ---- Phase 4K: the ORCID listing scope `L` (policy orcid-doi-listing-join-v1 §5) -------------

  private final class ListingState(val scope: String, val value: String) {
    var observations = 0L
    var subjects = 0L
    var lastSubject: String = null
    var bySource = scala.collection.immutable.TreeMap.empty[String, (Long, Long)]
    var listings = 0L
    var holders = 0L
    var lastHolder: String = null
    var memberObservations = 0L
    var memberListings = 0L
    var decided = false
    var oversize = false
    var leastObservationId: String = null
    var observationBuffer = Vector.empty[ListingObservation]
    var listingBuffer = Vector.empty[ListingMember]
    val group: ExactMemberDigest.Builder = ExactMemberDigest.groupBuilder()
    val digest = new OrcidListingKeys.Digest
  }

  private var listing: ListingState = null

  private def single(
      values: java.lang.Iterable[Text],
      reason: IntegrityReason,
      context: Context
  ): String = {
    val iterator = values.iterator()
    val first = iterator.next().toString
    if (iterator.hasNext)
      throw integrity(context, reason, "a listing-scope key reached J04 with more than one line")
    first
  }

  private def listingReduce(
      text: String,
      values: java.lang.Iterable[Text],
      context: Context
  ): Unit = {
    val scope = IdentifierKeys.scope(text)
    val all = IdentifierKeys.fields(text)
    if (listing == null || listing.scope != scope) {
      finishListing(context)
      listing = new ListingState(scope, all(1))
    }
    val s = listing
    val pass = all(2)
    val kind = all(3)
    val reason =
      if (kind == "0") IntegrityReason.ObservationIdCollision
      else IntegrityReason.OrcidClaimKeyCollision
    val line = single(values, reason, context)
    (pass, kind) match {
      case (IdentifierKeys.CountPass, "0") =>
        s.observations += 1L
        val st = all(4)
        val subject = st + IdentifierKeys.Separator + all(5)
        val (n, m) = s.bySource.getOrElse(st, (0L, 0L))
        val fresh = subject != s.lastSubject
        if (fresh) { s.subjects += 1L; s.lastSubject = subject }
        s.bySource = s.bySource.updated(st, (if (fresh) n + 1L else n, m + 1L))
      case (IdentifierKeys.CountPass, "1") =>
        s.listings += 1L
        if (all(4) != s.lastHolder) { s.holders += 1L; s.lastHolder = all(4) }
      case (IdentifierKeys.MemberPass, _) if s.listings == 0L =>
        // A key with no listing writes nothing. Its observations are still counted, so the scope's
        // two passes can be checked against each other.
        if (kind == "0") s.memberObservations += 1L else s.memberListings += 1L
      case (IdentifierKeys.MemberPass, "0") =>
        decide(s)
        val o = ExactIdentifierObservation.read(line) match {
          case Right(value) => value
          case Left(errors) =>
            throw integrity(
              context,
              IntegrityReason.UpstreamDecodeFailed,
              "a J03 observation did not decode in a listing scope: " + IdentifierTask.first(errors)
            )
        }
        s.memberObservations += 1L
        s.group.add(o.observationId) match {
          case Right(_)     => ()
          case Left(errors) =>
            throw integrity(
              context,
              IntegrityReason.SchemaFailure,
              "the group digest refused an observation ID: " + IdentifierTask.first(errors)
            )
        }
        s.digest.observation(o.observationId.value)
        // Pass B delivers a key's observations in ascending observation-ID order, so the first is
        // the least under UnsignedUtf8 (policy §5.1 N3).
        if (s.leastObservationId == null) s.leastObservationId = o.observationId.value
        if (!s.oversize)
          s.observationBuffer = s.observationBuffer :+ ListingObservation(
            o.observationId.value,
            o.source.sourceType,
            o.source.snapshot,
            o.source.recordId,
            o.subjectId,
            o.originRunId,
            o.originPolicyVersion
          )
      case (IdentifierKeys.MemberPass, "1") =>
        decide(s)
        val r = OrcidDoiIndexRecord.read(line) match {
          case Right(value)  => value
          case Left(problem) =>
            throw integrity(
              context,
              IntegrityReason.UpstreamDecodeFailed,
              "a J03 orcid-doi-index line did not decode in J04: " + problem
            )
        }
        s.memberListings += 1L
        val sha = OrcidListingKeys.lineSha256(line)
        s.digest.listing(r.claim.orcid, r.claim.putCodeOrdinal, sha)
        if (!s.oversize)
          s.listingBuffer = s.listingBuffer :+ ListingMember(
            r.claim.orcid,
            r.claim.putCodeOrdinal,
            r.source.snapshot,
            r.claim.provenance.runId,
            r.claim.provenance.policyVersion.getOrElse(""),
            r.claim.sourceKind.wire,
            r.claim.assertionOriginKind.wire,
            r.claim.year,
            sha
          )
      case _ => throw new IllegalStateException("a J04 listing key with no known pass")
    }
  }

  private def decide(s: ListingState): Unit =
    if (!s.decided) {
      s.decided = true
      s.oversize = s.observations + s.listings > memberLimit
    }

  private def finishListing(context: Context): Unit =
    if (listing != null) {
      val s = listing
      listing = null
      if (s.observations != s.memberObservations || s.listings != s.memberListings)
        throw integrity(
          context,
          IntegrityReason.SchemaFailure,
          s"a listing scope counted ${s.observations} observations and ${s.listings} listings, " +
            s"and listed ${s.memberObservations} and ${s.memberListings}"
        )
      if (s.listings > 0L) writeListing(s, context)
    }

  private def writeListing(s: ListingState, context: Context): Unit = {
    val memberDigest = s.digest.result
    val groupId =
      if (s.subjects < 2L) None
      else
        Some(
          schema(context, "a listing's group ID") {
            scholarchain.domain.StableIds.exactIdentifierGroupId(
              IdentifierNamespace.Doi,
              s.value,
              s.observations,
              s.group.result
            )
          }.value
        )
    val provenance = schema(context, "a listing provenance") {
      if (s.oversize)
        scholarchain.domain.Provenance.create(
          IdentifierJobNames.Join,
          Vector.empty,
          Some(OrcidListingKeys.pointer(memberDigest)),
          runId,
          Some(IdentifierJobNames.ListingPolicyVersion),
          None,
          None,
          None
        )
      else {
        val refs = (s.observationBuffer.map(o =>
          scholarchain.domain.SourceRef.create(o.sourceType, o.snapshot, o.recordId)
        ) ++ s.listingBuffer.map(l =>
          scholarchain.domain.SourceRef.create(SourceType.Orcid, l.snapshot, l.orcid)
        )).map(r => schema(context, "a listing source reference")(r))
        scholarchain.domain.Provenance.create(
          IdentifierJobNames.Join,
          scholarchain.domain.ExactIdentifierRules.sortedSources(refs),
          None,
          runId,
          Some(IdentifierJobNames.ListingPolicyVersion),
          None,
          None,
          None
        )
      }
    }
    val record = OrcidDoiListingRecord(
      s.value,
      s.listings,
      s.holders,
      s.observations,
      s.subjects,
      s.bySource.toVector.map { case (st, (n, m)) => ListingSourceCount(sourceOf(st), n, m) },
      groupId,
      if (s.subjects == 1L) Option(s.leastObservationId) else None,
      memberLimit,
      s.oversize,
      memberDigest,
      s.observationBuffer,
      s.listingBuffer,
      provenance
    )
    IdentifierOutputs.OrcidDoiListings.write(outputs, OrcidDoiListingRecord.write(record))
    val dblp = s.bySource.contains(SourceType.Dblp.wire)
    count(context, IdentifierCounters.OrcidDoiKeys, 1L)
    count(context, IdentifierCounters.OrcidListingsJoined, s.listings)
    if (dblp) count(context, IdentifierCounters.OrcidDoiKeysWithDblp, 1L)
    if (s.bySource.contains(SourceType.Crossref.wire))
      count(context, IdentifierCounters.OrcidDoiKeysWithCrossref, 1L)
    if (s.bySource.contains(SourceType.OpenAlex.wire))
      count(context, IdentifierCounters.OrcidDoiKeysWithOpenAlex, 1L)
    if (s.observations == 0L) {
      count(context, IdentifierCounters.OrcidOnlyDoiKeys, 1L)
      count(context, IdentifierCounters.OrcidClaimsOrcidOnly, s.listings)
    }
    if (dblp) count(context, IdentifierCounters.OrcidClaimsWithDblpWork, s.listings)
    if (s.holders >= 2L) count(context, IdentifierCounters.OrcidDoiKeysMultiHolder, 1L)
    count(context, IdentifierCounters.OrcidRepeatListings, s.listings - s.holders)
    if (s.oversize) count(context, IdentifierCounters.OversizeOrcidListing, 1L)
  }

  private def c5Reduce(
      text: String,
      values: java.lang.Iterable[Text],
      context: Context
  ): Unit = {
    finishListing(context)
    val scope = IdentifierKeys.scope(text)
    if (state == null || state.scope != scope) {
      finish(context)
      val family = IdentifierKeys.family(text)
      state = new ScopeState(
        scope,
        family,
        IdentifierKeys.fields(text).take(IdentifierKeys.scopeFields(family))
      )
    }
    val all = IdentifierKeys.fields(text)
    val n = IdentifierKeys.scopeFields(state.family)
    val rest = all.drop(n + 1)
    all(n) match {
      case IdentifierKeys.CountPass =>
        onlyValue(text, values, context)
        countPass(state, rest)
      case IdentifierKeys.MemberPass =>
        memberPass(state, onlyValue(text, values, context), context)
      case other => throw new IllegalStateException("a J04 key with no known pass: " + other)
    }
  }

  private def stat(fields: (String, scholarchain.domain.WireValue)*): Unit =
    IdentifierOutputs.Stats.write(outputs, JobFailure.line(fields*))

  private def finish(context: Context): Unit =
    if (state != null) {
      val s = state
      state = null
      if (s.counted != s.members)
        throw integrity(
          context,
          IntegrityReason.SchemaFailure,
          s"a scope counted ${s.counted} observations and listed ${s.members}"
        )
      s.family match {
        case IdentifierKeys.Group          => finishGroup(s, context)
        case IdentifierKeys.Records        => finishRecords(s, context)
        case IdentifierKeys.RecordSubjects => finishRecordSubjects(s, context)
        case IdentifierKeys.SubjectValues  => finishSubject(s, context)
        case other => throw new IllegalStateException("a J04 scope family " + other)
      }
    }

  private def namespaceOf(wire: String): IdentifierNamespace =
    IdentifierNamespace.fromWire(wire).getOrElse(throw new IllegalStateException("namespace"))

  private def sourceOf(wire: String): SourceType =
    SourceType.fromWire(wire).getOrElse(throw new IllegalStateException("source"))

  private def finishGroup(s: ScopeState, context: Context): Unit = {
    count(context, IdentifierCounters.ValueKeys, 1L)
    if (s.entities < 2L) count(context, IdentifierCounters.SingleSubjectKeys, 1L)
    else {
      val group = schema(context, "a group") {
        if (s.builder == null)
          ExactIdentifierGroup.fromObservations(
            s.buffer,
            memberLimit,
            IdentifierJobNames.Join,
            runId,
            IdentifierJobNames.PolicyVersion
          )
        else
          ExactIdentifierGroup.oversize(
            namespaceOf(s.fields(0)),
            s.fields(1),
            s.members,
            s.entities,
            s.builder.result,
            memberLimit,
            IdentifierJobNames.Join,
            runId,
            IdentifierJobNames.PolicyVersion
          )
      }
      IdentifierOutputs.Groups.write(outputs, ExactIdentifierGroup.write(group))
      count(context, IdentifierCounters.Groups, 1L)
      if (s.sources.size >= 2) count(context, IdentifierCounters.GroupsCrossSource, 1L)
      if (group.oversize) count(context, IdentifierCounters.OversizeExactGroup, 1L)
    }
    if (s.members >= 2L)
      stat(
        "kind" -> Enc.str("key"),
        "namespace" -> Enc.str(s.fields(0)),
        "normalizedValue" -> Enc.str(s.fields(1)),
        "observations" -> Enc.long(s.members),
        "subjects" -> Enc.long(s.entities),
        "sources" -> Enc.int(s.sources.size)
      )
  }

  private def conflict(
      s: ScopeState,
      kind: ExactConflictKind,
      namespace: IdentifierNamespace,
      sourceType: SourceType,
      snapshot: String,
      recordId: Option[String],
      subjectId: Option[String],
      value: Option[String],
      subjects: Long,
      records: Long,
      values: Long,
      context: Context
  ): Unit = {
    val record = schema(context, "a conflict") {
      if (s.builder == null)
        ExactIdentifierConflict.fromObservations(
          kind,
          s.buffer,
          memberLimit,
          IdentifierJobNames.Join,
          runId,
          IdentifierJobNames.PolicyVersion
        )
      else
        ExactIdentifierConflict.oversize(
          kind,
          namespace,
          sourceType,
          snapshot,
          recordId,
          subjectId,
          value,
          s.members,
          subjects,
          records,
          values,
          s.builder.result,
          memberLimit,
          IdentifierJobNames.Join,
          runId,
          IdentifierJobNames.PolicyVersion
        )
    }
    IdentifierOutputs.Conflicts.write(outputs, ExactIdentifierConflict.write(record))
    count(context, IdentifierCounters.Conflict, 1L)
    count(context, IdentifierCounters.conflicts(kind), 1L)
    if (record.oversize) count(context, IdentifierCounters.OversizeExactConflict, 1L)
    stat(
      "kind" -> Enc.str("conflict"),
      "conflictKind" -> Enc.str(kind.wire),
      "namespace" -> Enc.str(namespace.wire),
      "observations" -> Enc.long(s.members),
      "subjects" -> Enc.long(subjects),
      "records" -> Enc.long(records),
      "values" -> Enc.long(values)
    )
  }

  private def finishRecords(s: ScopeState, context: Context): Unit =
    if (s.records >= 2L)
      conflict(
        s,
        ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot,
        namespaceOf(s.fields(0)),
        sourceOf(s.fields(2)),
        s.fields(3),
        None,
        None,
        Some(s.fields(1)),
        s.entities,
        s.records,
        1L,
        context
      )

  private def finishRecordSubjects(s: ScopeState, context: Context): Unit =
    if (s.entities >= 2L)
      conflict(
        s,
        ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord,
        namespaceOf(s.fields(0)),
        sourceOf(s.fields(2)),
        s.fields(3),
        Some(s.fields(4)),
        None,
        Some(s.fields(1)),
        s.entities,
        1L,
        1L,
        context
      )

  private def finishSubject(s: ScopeState, context: Context): Unit = {
    count(context, IdentifierCounters.SubjectKeys, 1L)
    count(context, IdentifierCounters.Duplicate, s.members - s.entities)
    if (s.entities >= 2L)
      conflict(
        s,
        ExactConflictKind.MultipleValuesOnSubject,
        namespaceOf(s.fields(0)),
        sourceOf(s.fields(1)),
        s.fields(2),
        Some(s.fields(3)),
        Some(s.fields(4)),
        None,
        1L,
        1L,
        s.entities,
        context
      )
  }

  override protected def cleanup(context: Context): Unit = {
    finish(context)
    finishListing(context)
    outputs.close()
  }
}
