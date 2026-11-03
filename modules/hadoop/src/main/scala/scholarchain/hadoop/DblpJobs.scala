package scholarchain.hadoop

import java.nio.charset.StandardCharsets

import org.apache.hadoop.io.{LongWritable, NullWritable, Text}
import org.apache.hadoop.mapreduce.lib.output.MultipleOutputs
import org.apache.hadoop.mapreduce.{Mapper, Reducer}

import scholarchain.domain.{
  AuthorshipRecord,
  CoauthorPairCandidate,
  Enc,
  MentionId,
  PairOrder,
  Provenance,
  PublicationTeam,
  Venue,
  ValidationError,
  WireJson,
  WireValue,
  WorkRecord
}

// The mappers, reducers and partitioner of J01, J07 and J08. Each is top-level with a public
// no-argument constructor, because Hadoop creates them by reflection. Full job contracts, with
// reject and counter tables, are in modules/hadoop/JOBS.md.

private[hadoop] object JobFailure {
  def invalid(what: String, errors: Vector[ValidationError]): Nothing =
    throw new IllegalStateException(what + ": " + errors.mkString("; "))

  def line(fields: (String, WireValue)*): String = WireJson.render(Enc.obj(fields*))
}

/** Named outputs and map-key forms of J01. */
object ExtractOutputs {
  val Works: NamedOutput = NamedOutput("works")
  val Mentions: NamedOutput = NamedOutput("mentions")
  val Venues: NamedOutput = NamedOutput("venues")
  val Conflicts: NamedOutput = NamedOutput("conflicts")
  val Rejects: NamedOutput = NamedOutput("rejects")
  val Stats: NamedOutput = NamedOutput("stats")
  val All: Vector[NamedOutput] = Vector(Works, Mentions, Venues, Conflicts, Rejects, Stats)

  def workKey(work: WorkRecord): String = "W|" + work.workId.value
  def venueKey(venue: Venue): String = "V|" + venue.venueId.value
  def rejectKey(reject: RejectRecord): String = "R|" + reject.offset + "|" + reject.reason.wire
}

/** J01 mapper. Input: `(offset, FramedRecord)`. Output, as `(Text, Text)`: `(W|workId, work line)`
  * and, when the work has a venue, `(V|venueId, venue line)` for an accepted record, or
  * `(R|offset|reason, reject line)` for a rejected one. Every framed record gives exactly one
  * outcome, and it applies that outcome's counters.
  */
class DblpExtractMapper extends Mapper[LongWritable, FramedRecord, Text, Text] {
  private type Context = Mapper[LongWritable, FramedRecord, Text, Text]#Context

  private var extractor: DblpRecordExtractor = null
  private val outKey = new Text
  private val outValue = new Text

  override protected def setup(context: Context): Unit = {
    val conf = context.getConfiguration
    val plan = DblpRecordInputFormat.storedPlan(conf)
    extractor = ExtractionContext.create(
      JobNames.Extract,
      JobKeys.string(conf, JobKeys.Snapshot),
      JobKeys.runId(conf),
      plan.offsetBasis,
      plan.header.encoding,
      plan.entityTable,
      JobKeys.recordLimits(conf)
    ) match {
      case Right(value)  => new DblpRecordExtractor(value)
      case Left(message) => throw new IllegalStateException(message)
    }
  }

  private def emit(key: String, value: String, context: Context): Unit = {
    outKey.set(key)
    outValue.set(value)
    context.write(outKey, outValue)
  }

  override protected def map(
      offset: LongWritable,
      record: FramedRecord,
      context: Context
  ): Unit = {
    val outcome = extractor.extract(record)
    outcome match {
      case AcceptedRecord(work, venue, _) =>
        emit(ExtractOutputs.workKey(work), WorkRecord.write(work), context)
        venue.foreach(v => emit(ExtractOutputs.venueKey(v), Venue.write(v), context))
      case RejectedRecord(reject, _) =>
        emit(ExtractOutputs.rejectKey(reject), RejectRecord.write(reject), context)
    }
    TaskCounters(outcome.tally, name => context.getCounter(name.group, name.name))
  }
}

/** J01 reducer. Input: `(key, lines)`, grouped by `Text` bytes. Values are sorted by unsigned UTF-8
  * bytes before any decision or write, so the output does not depend on arrival order.
  *
  *   - `W|`: one distinct value goes to `works` and its mentions to `mentions`, and byte-equal
  *     repeats count DUPLICATE. Differing values all go to `conflicts`, none to `works`, and the
  *     group counts CONFLICT. No winner is chosen.
  *   - `V|`: each distinct `(venueId, name)` goes to `venues`. More than one counts
  *     VENUE_NAME_VARIANT. No name is chosen.
  *   - `R|`: every value goes to `rejects`.
  *
  * `stats` gets one line per group, a pure function of the group, so the line multiset does not
  * depend on the reducer count. More than `maxGroupValues` distinct values fails the job.
  */
class DblpExtractReducer extends Reducer[Text, Text, NullWritable, Text] {
  private type Context = Reducer[Text, Text, NullWritable, Text]#Context

  private var outputs: MultipleOutputs[NullWritable, Text] = null
  private var maxGroupValues = 0

  override protected def setup(context: Context): Unit = {
    outputs = new MultipleOutputs(context)
    maxGroupValues = JobKeys.int(context.getConfiguration, JobKeys.MaxGroupValues)
  }

  private def count(context: Context, name: CounterName, amount: Long): Unit =
    context.getCounter(name.group, name.name).increment(amount)

  private def collect(
      key: String,
      values: java.lang.Iterable[Text],
      context: Context
  ): SortedGroupValues = {
    val group = new SortedGroupValues(maxGroupValues)
    val iterator = values.iterator()
    while (iterator.hasNext)
      if (!group.add(iterator.next()))
        throw TaskSignal.raise(
          context.getConfiguration,
          context.getTaskAttemptID.toString,
          TaskSignal(
            BoundKind.GroupValues.wire,
            "key " + key + " has more than " + maxGroupValues + " distinct values"
          )
        )
    group
  }

  private def work(key: String, group: SortedGroupValues, context: Context): Unit = {
    val repeats = group.totalValues - group.distinctValues
    count(context, DblpCounters.Duplicate, repeats)
    val conflicted = group.distinctValues > 1
    val authors = group.sorted match {
      case Vector((line, _)) =>
        val parsed = WorkRecord.read(line) match {
          case Right(value) => value
          case Left(errors) => JobFailure.invalid("a work line", errors)
        }
        ExtractOutputs.Works.write(outputs, line)
        count(context, DblpCounters.PublishedWorks, 1L)
        parsed.authors.foreach(a =>
          ExtractOutputs.Mentions.write(
            outputs,
            scholarchain.domain.AuthorMention.write(a)
          )
        )
        count(context, DblpCounters.PublishedMentions, parsed.authors.size.toLong)
        parsed.authors.size.toLong
      case differing =>
        differing.foreach { case (line, _) => ExtractOutputs.Conflicts.write(outputs, line) }
        count(context, DblpCounters.Conflict, 1L)
        0L
    }
    ExtractOutputs.Stats.write(
      outputs,
      JobFailure.line(
        "kind" -> Enc.str("work"),
        "key" -> Enc.str(key),
        "values" -> Enc.long(group.totalValues),
        "distinct" -> Enc.int(group.distinctValues),
        "conflict" -> Enc.bool(conflicted),
        "authors" -> Enc.long(authors)
      )
    )
  }

  private def venue(key: String, group: SortedGroupValues, context: Context): Unit = {
    group.sorted.foreach { case (line, _) => ExtractOutputs.Venues.write(outputs, line) }
    if (group.distinctValues > 1) count(context, DblpCounters.VenueNameVariant, 1L)
    ExtractOutputs.Stats.write(
      outputs,
      JobFailure.line(
        "kind" -> Enc.str("venue"),
        "key" -> Enc.str(key),
        "values" -> Enc.long(group.totalValues),
        "distinct" -> Enc.int(group.distinctValues)
      )
    )
  }

  private def rejects(group: SortedGroupValues): Unit =
    group.sorted.foreach { case (line, occurrences) =>
      var i = 0L
      while (i < occurrences) {
        ExtractOutputs.Rejects.write(outputs, line)
        i += 1L
      }
    }

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Context
  ): Unit = {
    val text = key.toString
    val group = collect(text, values, context)
    if (text.startsWith("W|")) work(text, group, context)
    else if (text.startsWith("V|")) venue(text, group, context)
    else if (text.startsWith("R|")) rejects(group)
    else throw new IllegalStateException("a J01 key with no known form: " + text)
  }

  override protected def cleanup(context: Context): Unit = outputs.close()
}

/** Named outputs of J07. */
object TeamOutputs {
  val Teams: NamedOutput = NamedOutput("teams")
  val Authorships: NamedOutput = NamedOutput("authorships")
  val OversizeTeams: NamedOutput = NamedOutput("oversize-teams")
  val Stats: NamedOutput = NamedOutput("stats")
  val All: Vector[NamedOutput] = Vector(Teams, Authorships, OversizeTeams, Stats)

  /** One line per team, read by the driver for the pair budget. */
  def statsLine(workId: String, teamSize: Int): String =
    JobFailure.line("workId" -> Enc.str(workId), "teamSize" -> Enc.int(teamSize))
}

/** J07 mapper. Input: `(offset, work line)` from published `works`. Output: `(workId, work line)`.
  */
class PublicationTeamMapper extends Mapper[LongWritable, Text, Text, Text] {
  private type Context = Mapper[LongWritable, Text, Text, Text]#Context
  private val outKey = new Text

  override protected def map(offset: LongWritable, line: Text, context: Context): Unit = {
    val work = WorkRecord.read(line.toString) match {
      case Right(value) => value
      case Left(errors) => JobFailure.invalid("a published work line", errors)
    }
    outKey.set(work.workId.value)
    context.write(outKey, line)
    context.getCounter(DblpCounters.Input.group, DblpCounters.Input.name).increment(1L)
  }
}

/** J07 reducer. Input: `(workId, work lines)`. Exactly one work per key, or the job fails: J01
  * already published one. It writes the team to `teams`, an authorship per mention to `authorships`
  * in position order, and a `stats` line. A team above `teamReportThreshold` also goes to
  * `oversize-teams`. That is a report only: no team is ever truncated. Authorships are at the
  * parsing stage, so `researcherId`, `resolution` and `confidence` are all null.
  */
class PublicationTeamReducer extends Reducer[Text, Text, NullWritable, Text] {
  private type Context = Reducer[Text, Text, NullWritable, Text]#Context

  private var outputs: MultipleOutputs[NullWritable, Text] = null
  private var threshold = 0

  override protected def setup(context: Context): Unit = {
    outputs = new MultipleOutputs(context)
    threshold = JobKeys.int(context.getConfiguration, JobKeys.TeamReportThreshold)
  }

  private def count(context: Context, name: CounterName): Unit =
    context.getCounter(name.group, name.name).increment(1L)

  private def teamProvenance(work: WorkRecord): Either[Vector[ValidationError], Provenance] =
    Provenance.create(
      JobNames.Team,
      work.provenance.sources,
      None,
      work.provenance.runId,
      work.provenance.policyVersion,
      None,
      None,
      None
    )

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Context
  ): Unit = {
    val iterator = values.iterator()
    val line = iterator.next().toString
    if (iterator.hasNext)
      throw new IllegalStateException("more than one published work for " + key)
    val work = WorkRecord.read(line) match {
      case Right(value) => value
      case Left(errors) => JobFailure.invalid("a published work line", errors)
    }
    val provenance = teamProvenance(work) match {
      case Right(value) => value
      case Left(errors) => JobFailure.invalid("team provenance", errors)
    }
    val mentionIds: Vector[MentionId] = work.authors.map(_.mentionId)
    val team = PublicationTeam.create(
      work.workId,
      work.year,
      mentionIds,
      mentionIds.size,
      provenance
    ) match {
      case Right(value) => value
      case Left(errors) => JobFailure.invalid("a team", errors)
    }
    val teamLine = PublicationTeam.write(team)
    TeamOutputs.Teams.write(outputs, teamLine)
    work.authors.foreach { mention =>
      AuthorshipRecord.create(
        work.workId,
        mention.mentionId,
        mention.position,
        work.year,
        None,
        None,
        None,
        provenance
      ) match {
        case Right(value) => TeamOutputs.Authorships.write(outputs, AuthorshipRecord.write(value))
        case Left(errors) => JobFailure.invalid("an authorship", errors)
      }
    }
    TeamOutputs.Stats.write(outputs, TeamOutputs.statsLine(work.workId.value, team.teamSize))
    count(context, DblpCounters.Accepted)
    count(context, DblpCounters.Teams)
    if (team.teamSize == 0) count(context, DblpCounters.TeamsZeroAuthor)
    if (team.teamSize == 1) count(context, DblpCounters.TeamsSolo)
    if (team.teamSize > threshold) {
      TeamOutputs.OversizeTeams.write(outputs, teamLine)
      count(context, DblpCounters.OversizeAuthorTeam)
    }
  }

  override protected def cleanup(context: Context): Unit = outputs.close()
}

/** Named outputs and the map key of J08. */
object PairOutputs {
  val Pairs: NamedOutput = NamedOutput("pairs")
  val Stats: NamedOutput = NamedOutput("stats")
  val All: Vector[NamedOutput] = Vector(Pairs, Stats)

  def key(pair: CoauthorPairCandidate): String =
    pair.workId.value + "|" + pair.mentionIdA.value + "|" + pair.mentionIdB.value

  /** Where the `workId` ends in a key. It is found from the end, because a work ID may hold `|` and
    * a mention ID, by its grammar, cannot.
    */
  def workIdLength(key: Text): Int = {
    val bytes = key.getBytes
    var i = key.getLength - 1
    var bars = 0
    while (i >= 0 && bars < 2) {
      if (bytes(i) == '|') bars += 1
      if (bars < 2) i -= 1
    }
    if (bars < 2) throw new IllegalStateException("a J08 key with no pair: " + key)
    i
  }
}

/** Partitions J08 on `workId` only, so all pairs of a work reach one reducer. */
class WorkIdPartitioner extends StableKeyPartitioner {
  override protected def partitionLength(key: Text): Int = PairOutputs.workIdLength(key)
}

/** J08 mapper. Input: `(offset, team line)` from published `teams`. Output: `(workId|mentionIdA|
  * mentionIdB, pair line)` for every unordered pair, in `PairOrder.canonicalizeIds` order, with
  * positions following their mentions. Teams of 0 and 1 give no pairs. It streams, holding no list
  * of pairs. Emitting past `maxPairsPerTask` fails the job, and it never drops a pair to fit.
  */
class CoauthorPairMapper extends Mapper[LongWritable, Text, Text, Text] {
  private type Context = Mapper[LongWritable, Text, Text, Text]#Context

  private val outKey = new Text
  private val outValue = new Text
  private var maxPairs = 0L
  private var emitted = 0L

  override protected def setup(context: Context): Unit =
    maxPairs = JobKeys.long(context.getConfiguration, JobKeys.MaxPairsPerTask)

  private def emit(
      team: PublicationTeam,
      provenance: Provenance,
      first: Int,
      second: Int,
      context: Context
  ): Unit = {
    val x = team.mentionIds(first)
    val y = team.mentionIds(second)
    val (a, b) = PairOrder.canonicalizeIds(x, y) match {
      case Right(value) => value
      case Left(errors) => JobFailure.invalid("a pair", errors)
    }
    val (positionA, positionB) = if (a == x) (first, second) else (second, first)
    val pair = CoauthorPairCandidate.create(
      a,
      b,
      team.workId,
      team.year,
      positionA,
      positionB,
      team.teamSize,
      provenance
    ) match {
      case Right(value) => value
      case Left(errors) => JobFailure.invalid("a pair", errors)
    }
    if (emitted >= maxPairs)
      throw TaskSignal.raise(
        context.getConfiguration,
        context.getTaskAttemptID.toString,
        TaskSignal(
          BoundKind.PairsPerTask.wire,
          "work " + team.workId.value + " with team size " + team.teamSize +
            " passes maxPairsPerTask " + maxPairs
        )
      )
    emitted += 1L
    outKey.set(PairOutputs.key(pair))
    outValue.set(CoauthorPairCandidate.write(pair))
    context.write(outKey, outValue)
  }

  override protected def map(offset: LongWritable, line: Text, context: Context): Unit = {
    val team = PublicationTeam.read(line.toString) match {
      case Right(value) => value
      case Left(errors) => JobFailure.invalid("a published team line", errors)
    }
    val provenance = Provenance.create(
      JobNames.Pairs,
      team.provenance.sources,
      None,
      team.provenance.runId,
      team.provenance.policyVersion,
      None,
      None,
      None
    ) match {
      case Right(value) => value
      case Left(errors) => JobFailure.invalid("pair provenance", errors)
    }
    var first = 0
    while (first < team.teamSize) {
      var second = first + 1
      while (second < team.teamSize) {
        emit(team, provenance, first, second, context)
        second += 1
      }
      first += 1
    }
    context.getCounter(DblpCounters.Input.group, DblpCounters.Input.name).increment(1L)
  }
}

/** J08 reducer. Input: `(workId|mentionIdA|mentionIdB, pair lines)`. It writes one line to `pairs`.
  * Byte-equal repeats count DUPLICATE. Differing values fail the job, and it holds only the first
  * value. `stats` gets one line per run of keys for a work, as `(workId, pairs)`.
  */
class CoauthorPairReducer extends Reducer[Text, Text, NullWritable, Text] {
  private type Context = Reducer[Text, Text, NullWritable, Text]#Context

  private var outputs: MultipleOutputs[NullWritable, Text] = null
  private var currentWork: String = null
  private var pairsOfWork = 0L

  override protected def setup(context: Context): Unit =
    outputs = new MultipleOutputs(context)

  private def flushWork(): Unit =
    if (currentWork != null)
      PairOutputs.Stats.write(
        outputs,
        JobFailure.line("workId" -> Enc.str(currentWork), "pairs" -> Enc.long(pairsOfWork))
      )

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Context
  ): Unit = {
    val iterator = values.iterator()
    val first = new Text(iterator.next())
    var repeats = 0L
    while (iterator.hasNext) {
      if (iterator.next() != first)
        throw new IllegalStateException("differing pair values for " + key)
      repeats += 1L
    }
    PairOutputs.Pairs.write(outputs, first)
    val work = new String(key.getBytes, 0, PairOutputs.workIdLength(key), StandardCharsets.UTF_8)
    if (work != currentWork) {
      flushWork()
      currentWork = work
      pairsOfWork = 0L
    }
    pairsOfWork += 1L
    def add(name: CounterName, amount: Long): Unit =
      context.getCounter(name.group, name.name).increment(amount)
    add(DblpCounters.EmittedPair, 1L)
    add(DblpCounters.Accepted, 1L)
    add(DblpCounters.Duplicate, repeats)
  }

  override protected def cleanup(context: Context): Unit = {
    flushWork()
    outputs.close()
  }
}

/** The pair budget. All arithmetic is exact, and an overflow is a breach, never a wrapped value. */
object PairBudget {

  enum Breach {
    case Overflow(teamSize: Long)
    case AboveLimit(total: Long, limit: Long)
  }

  /** `n(n-1)/2`, or None on overflow of the product. Teams of 0 and 1 give 0. */
  def pairsOf(teamSize: Long): Option[Long] =
    if (teamSize < 0L) None
    else if (teamSize < 2L) Some(0L)
    else
      try Some(Math.multiplyExact(teamSize, teamSize - 1L) / 2L)
      catch { case _: ArithmeticException => None }

  /** Sums teams one at a time, holding no list. After an overflow it ignores further teams. */
  final class Accumulator {
    private var sum = 0L
    private var overflow: Option[Breach] = None
    private var teams = 0L
    private var largest = 0L

    def add(teamSize: Long): Unit =
      if (overflow.isEmpty) {
        teams += 1L
        largest = Math.max(largest, teamSize)
        pairsOf(teamSize) match {
          case None        => overflow = Some(Breach.Overflow(teamSize))
          case Some(pairs) =>
            try sum = Math.addExact(sum, pairs)
            catch { case _: ArithmeticException => overflow = Some(Breach.Overflow(teamSize)) }
        }
      }

    def teamCount: Long = teams
    def largestTeam: Long = largest

    def result(limit: Long): Either[Breach, Long] =
      overflow match {
        case Some(breach)        => Left(breach)
        case None if sum > limit => Left(Breach.AboveLimit(sum, limit))
        case None                => Right(sum)
      }
  }

  def total(teamSizes: Iterator[Long], limit: Long): Either[Breach, Long] = {
    val accumulator = new Accumulator
    teamSizes.foreach(accumulator.add)
    accumulator.result(limit)
  }
}
