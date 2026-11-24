package scholarchain.hadoop

import java.nio.ByteBuffer
import java.nio.charset.{CharacterCodingException, CodingErrorAction, StandardCharsets}

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.io.{LongWritable, NullWritable, Text}
import org.apache.hadoop.mapreduce.lib.output.MultipleOutputs
import org.apache.hadoop.mapreduce.{Mapper, Reducer}

import scholarchain.domain.{
  AuthorshipRecord,
  CoauthorPairCandidate,
  ExportTable,
  GraphExportPartitions,
  Provenance,
  PublicationTeam,
  SourceType,
  ValidationError,
  WorkRecord
}

// J09 GraphCandidateExportJob (Phase 4J): the mappers, the partitioner and the reducer. Each class
// is top-level with a public no-argument constructor, because Hadoop creates them by reflection.
// The full contract is the J09 section of modules/hadoop/JOBS.md.
//
// Rows are the upstream lines byte for byte. Nothing here builds, edits or drops a row: a mapper
// decodes a line only to check it and to build its key, and the reducer writes the value it
// received. Any inconsistency fails the job with a typed INTEGRITY signal; there is no reject
// output.

/** Configuration keys of J09. Values reach a task only through these. */
object GraphExportKeys {
  private val Prefix = "scholarchain.export."
  val UpstreamRunId: String = Prefix + "upstream.run.id"
  val UpstreamSnapshot: String = Prefix + "upstream.snapshot"
  val UpstreamPolicy: String = Prefix + "upstream.policy"
}

/** J09's closed counter catalog (12 section 5): `ScholarChainIngest` INPUT, and
  * `ScholarChainExport` `INPUT_<T>`, `EXPORTED_<T>`, MENTIONS_IN_TEAMS, TEAMS_ZERO_AUTHOR,
  * TEAMS_SOLO and NULL_YEAR_WORKS: 13 in all. Per-partition counts never come from counters; the
  * driver counts lines of hash-verified files.
  */
object GraphExportCounters {
  val ExportGroup = "ScholarChainExport"

  private def named(name: String, unit: String) = CounterName(ExportGroup, name, unit)

  /** Every upstream line a mapper read, all four tables. */
  val Input: CounterName = DblpCounters.Input

  private def suffix(table: ExportTable): String = table.wire.toUpperCase(java.util.Locale.ROOT)

  /** Lines of one table a mapper read and keyed. */
  def input(table: ExportTable): CounterName = named("INPUT_" + suffix(table), "rows")

  /** Lines of one table the reducer wrote, each the value it received. */
  def exported(table: ExportTable): CounterName = named("EXPORTED_" + suffix(table), "rows")

  /** The sum of `teamSize` over the team rows the reducer wrote. */
  val MentionsInTeams: CounterName = named("MENTIONS_IN_TEAMS", "mentions")
  val TeamsZeroAuthor: CounterName = named("TEAMS_ZERO_AUTHOR", "teams")
  val TeamsSolo: CounterName = named("TEAMS_SOLO", "teams")
  val NullYearWorks: CounterName = named("NULL_YEAR_WORKS", "works")

  val Catalog: Vector[CounterName] =
    Vector(Input) ++ ExportTable.values.map(input) ++ ExportTable.values.map(exported) ++
      Vector(MentionsInTeams, TeamsZeroAuthor, TeamsSolo, NullYearWorks)
}

/** The typed failure reasons of a J09 run that reached its run directory (FAILED, 12 section 6.1).
  * The first five are INTEGRITY signals of a task; the others are the driver's.
  */
enum GraphExportFailure(val wire: String) {

  /** A mapper line that is not strict UTF-8, does not decode, or is not its codec's canonical
    * encoding.
    */
  case UpstreamDecodeFailed extends GraphExportFailure("UPSTREAM_DECODE_FAILED")

  /** A row whose RunId, policy label, source or source snapshot is not the upstream's. */
  case UpstreamSourceMismatch extends GraphExportFailure("UPSTREAM_SOURCE_MISMATCH")

  /** One key reached the reducer more than once, with byte-equal values. */
  case DuplicateRow extends GraphExportFailure("DUPLICATE_ROW")

  /** One key reached the reducer more than once, with different values. */
  case ConflictingRow extends GraphExportFailure("CONFLICTING_ROW")

  /** A work's rows are not one work, one team, its authorships at 0..n-1 and its n(n-1)/2 pairs,
    * each consistent with the team and the work's year.
    */
  case ExportRowMismatch extends GraphExportFailure("EXPORT_ROW_MISMATCH")

  /** A driver output invariant failed: counters, per-table or per-partition line counts, the export
    * file layout, or the exported lines against the pre-scanned upstream lines.
    */
  case InvariantMismatch extends GraphExportFailure("INVARIANT_MISMATCH")

  /** An upstream changed or was withdrawn after the run directory was created (U2 or U3). */
  case UpstreamChanged extends GraphExportFailure("UPSTREAM_CHANGED")

  /** The run directory could not be created, other than by an existing leaf (19 S-4). */
  case RunDirectoryCreateFailed extends GraphExportFailure("RUN_DIRECTORY_CREATE_FAILED")

  /** The in-run check refused the committed export after the commit; the commit is withdrawn. */
  case ExportCheckRefused extends GraphExportFailure("EXPORT_CHECK_REFUSED")
}

object GraphExportFailure {
  def fromWire(wire: String): Option[GraphExportFailure] = values.find(_.wire == wire)

  /** The task-side reasons, carried by an INTEGRITY signal. */
  val TaskReasons: Vector[GraphExportFailure] =
    Vector(
      UpstreamDecodeFailed,
      UpstreamSourceMismatch,
      DuplicateRow,
      ConflictingRow,
      ExportRowMismatch
    )

  def signal(reason: GraphExportFailure, detail: String): TaskSignal =
    TaskSignal(IntegrityFailure.Kind, reason.wire + ": " + detail)

  /** The task-side reason of an INTEGRITY signal, from the start of its detail. */
  def reasonOf(signal: TaskSignal): Option[GraphExportFailure] =
    if (signal.kind != IntegrityFailure.Kind) None
    else TaskReasons.find(r => signal.detail.startsWith(r.wire + ":"))
}

/** One decoded upstream row of an exported table. */
sealed trait GraphExportRow {
  def table: ExportTable
  def workId: String
  def year: Option[Int]
  def provenances: Vector[Provenance]
}

object GraphExportRow {
  final case class Work(value: WorkRecord) extends GraphExportRow {
    def table: ExportTable = ExportTable.Works
    def workId: String = value.workId.value
    def year: Option[Int] = value.year
    def provenances: Vector[Provenance] = value.provenance +: value.authors.map(_.provenance)
  }

  final case class Team(value: PublicationTeam) extends GraphExportRow {
    def table: ExportTable = ExportTable.Teams
    def workId: String = value.workId.value
    def year: Option[Int] = value.year
    def provenances: Vector[Provenance] = Vector(value.provenance)
  }

  final case class Authorship(value: AuthorshipRecord) extends GraphExportRow {
    def table: ExportTable = ExportTable.Authorships
    def workId: String = value.workId.value
    def year: Option[Int] = value.year
    def provenances: Vector[Provenance] = Vector(value.provenance)
  }

  final case class Pair(value: CoauthorPairCandidate) extends GraphExportRow {
    def table: ExportTable = ExportTable.Pairs
    def workId: String = value.workId.value
    def year: Option[Int] = value.year
    def provenances: Vector[Provenance] = Vector(value.provenance)
  }

  private def first(errors: Vector[ValidationError]): String =
    errors.headOption.map(e => e.path + " " + e.message).getOrElse("no detail")

  private def canonical[T](
      codec: scholarchain.domain.WireCodec[T],
      text: String
  ): Either[String, T] =
    codec.read(text) match {
      case Left(errors) => Left("does not decode as " + codec.schemaVersion + ": " + first(errors))
      case Right(value) =>
        if (codec.write(value) == text) Right(value)
        else Left("is not the canonical encoding of " + codec.schemaVersion)
    }

  /** Strict UTF-8, no replacement. */
  def utf8(bytes: Array[Byte], length: Int): Option[String] =
    try
      Some(
        StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(bytes, 0, length))
          .toString
      )
    catch { case _: CharacterCodingException => None }

  /** A line of `table`, decoded with that table's core codec, which must re-encode it to the same
    * text (12 section 3.1). Left names the rule, never the line.
    */
  def decode(table: ExportTable, text: String): Either[String, GraphExportRow] =
    table match {
      case ExportTable.Works       => canonical(WorkRecord, text).map(Work(_))
      case ExportTable.Teams       => canonical(PublicationTeam, text).map(Team(_))
      case ExportTable.Authorships => canonical(AuthorshipRecord, text).map(Authorship(_))
      case ExportTable.Pairs       => canonical(CoauthorPairCandidate, text).map(Pair(_))
    }

  /** The partition label of a row's year, Left for a year outside the contract's range. */
  def partition(row: GraphExportRow): Either[String, String] =
    GraphExportPartitions.label(row.year).left.map(first)

  /** None when every provenance of `row` names the upstream RunId and policy, and every source
    * reference is DBLP at the upstream snapshot (with at least one reference). Otherwise the rule.
    */
  def sourceProblem(
      row: GraphExportRow,
      runId: String,
      snapshot: String,
      policy: String
  ): Option[String] = {
    val works = row match {
      case Work(w) if w.source != SourceType.Dblp => Some("the work's source is not DBLP")
      case _                                      => None
    }
    works.orElse(
      row.provenances.iterator
        .map { p =>
          if (p.runId.value != runId) Some("a provenance names another RunId")
          else if (!p.policyVersion.contains(policy)) Some("a provenance names another policy")
          else if (p.sources.isEmpty) Some("a provenance names no source")
          else if (p.sources.exists(_.sourceType != SourceType.Dblp))
            Some("a source reference is not DBLP")
          else if (p.sources.exists(_.snapshot != snapshot))
            Some("a source reference names another snapshot")
          else None
        }
        .collectFirst { case Some(problem) => problem }
    )
  }

  /** The tag of a table in a map key: works 1, teams 2, authorships 3, pairs 4. */
  def tag(table: ExportTable): Char =
    table match {
      case ExportTable.Works       => '1'
      case ExportTable.Teams       => '2'
      case ExportTable.Authorships => '3'
      case ExportTable.Pairs       => '4'
    }

  def tableOf(tag: Char): Option[ExportTable] = ExportTable.values.find(t => this.tag(t) == tag)

  /** `workId NUL tag NUL subkey`: the subkey is empty for a work and a team, the 10-digit position
    * of an authorship, and `mentionIdA NUL mentionIdB` of a pair. A work's keys are contiguous and
    * sorted: NUL sorts before every byte a work ID can hold.
    */
  def mapKey(row: GraphExportRow): String = {
    val sub = row match {
      case Authorship(a) => f"${a.position}%010d"
      case Pair(p)       => p.mentionIdA.value + "\u0000" + p.mentionIdB.value
      case _             => ""
    }
    row.workId + "\u0000" + tag(row.table) + "\u0000" + sub
  }
}

/** The checks of one work's rows, in key order, as the reducer streams them (12 section 5): exactly
  * one work, then one team with the work's year and the work's mention IDs in author order, then
  * exactly `teamSize` authorships at positions 0..n-1 matching the team, with null `researcherId`,
  * `resolution` and `confidence`, then exactly n(n-1)/2 pairs whose endpoints and positions match
  * the team; every row's year is the work's. A pure value, so a spec can drive it without Hadoop.
  */
final class GraphExportWorkScope(val workId: String) {
  import GraphExportRow.*

  private var work: Option[WorkRecord] = None
  private var team: Option[PublicationTeam] = None
  private var nextPosition = 0
  private var pairs = 0L

  private def mismatch(detail: String): Either[(GraphExportFailure, String), Unit] =
    Left((GraphExportFailure.ExportRowMismatch, "work " + workId + ": " + detail))

  private val ok: Either[(GraphExportFailure, String), Unit] = Right(())

  def accept(row: GraphExportRow): Either[(GraphExportFailure, String), Unit] =
    if (row.workId != workId) mismatch("a row names another work")
    else
      row match {
        case Work(w) =>
          if (work.isDefined) mismatch("a second work row")
          else { work = Some(w); ok }
        case Team(t) =>
          work match {
            case None                      => mismatch("a team with no work row before it")
            case Some(_) if team.isDefined => mismatch("a second team row")
            case Some(w)                   =>
              val ids = t.mentionIds
              if (t.year != w.year) mismatch("the team's year is not the work's")
              else if (t.teamSize != ids.size) mismatch("teamSize is not the number of mention IDs")
              else if (ids.distinct.size != ids.size) mismatch("the team repeats a mention ID")
              else if (ids != w.authors.map(_.mentionId))
                mismatch("the team's mention IDs are not the work's authors in order")
              else { team = Some(t); ok }
          }
        case Authorship(a) =>
          (work, team) match {
            case (Some(w), Some(t)) =>
              if (pairs > 0L) mismatch("an authorship after a pair")
              else if (a.position != nextPosition)
                mismatch("authorship position " + a.position + " where " + nextPosition + " is due")
              else if (a.position >= t.teamSize) mismatch("more authorships than teamSize")
              else if (a.mentionId != t.mentionIds(a.position))
                mismatch("an authorship's mention ID is not the team's at its position")
              else if (a.year != w.year) mismatch("an authorship's year is not the work's")
              else if (a.researcherId.isDefined || a.resolution.isDefined || a.confidence.isDefined)
                mismatch("an authorship carries a researcherId, resolution or confidence")
              else { nextPosition += 1; ok }
            case _ => mismatch("an authorship with no work and team before it")
          }
        case Pair(p) =>
          (work, team) match {
            case (Some(w), Some(t)) =>
              val n = t.teamSize
              def at(position: Int) =
                if (position >= 0 && position < n) Some(t.mentionIds(position)) else None
              if (nextPosition != n) mismatch("a pair before every authorship")
              else if (p.teamSize != n) mismatch("a pair's teamSize is not the team's")
              else if (p.positionA == p.positionB) mismatch("a pair joins one position to itself")
              else if (
                !at(p.positionA).contains(p.mentionIdA) || !at(p.positionB).contains(p.mentionIdB)
              )
                mismatch("a pair's endpoints are not the team's mentions at its positions")
              else if (p.year != w.year) mismatch("a pair's year is not the work's")
              else { pairs += 1L; ok }
            case _ => mismatch("a pair with no work and team before it")
          }
      }

  /** Called when the work's keys end. */
  def finish(): Either[(GraphExportFailure, String), Unit] =
    (work, team) match {
      case (None, _)          => mismatch("rows with no work row")
      case (Some(_), None)    => mismatch("a work with no team row")
      case (Some(_), Some(t)) =>
        val n = t.teamSize.toLong
        if (nextPosition.toLong != n) mismatch(s"$nextPosition authorships for teamSize $n")
        else if (pairs != n * (n - 1L) / 2L) mismatch(s"$pairs pairs for teamSize $n")
        else ok
    }
}

/** J09 mapper of one table. Input: `(offset, line)` from the upstream's published files of that
  * table. Output: `(workId NUL tag NUL subkey, line)`, the value byte for byte. It decodes the line
  * (strict UTF-8, the table's codec, canonical re-encode) and checks its RunId, policy, source and
  * snapshot against the upstream's; a failure is an INTEGRITY signal, never a dropped line.
  */
abstract class GraphExportMapper(table: ExportTable)
    extends Mapper[LongWritable, Text, Text, Text] {
  private type Context = Mapper[LongWritable, Text, Text, Text]#Context

  private val outKey = new Text
  private var runId: String = null
  private var snapshot: String = null
  private var policy: String = null

  override protected def setup(context: Context): Unit = {
    val conf = context.getConfiguration
    runId = JobKeys.string(conf, GraphExportKeys.UpstreamRunId)
    snapshot = JobKeys.string(conf, GraphExportKeys.UpstreamSnapshot)
    policy = JobKeys.string(conf, GraphExportKeys.UpstreamPolicy)
  }

  private def integrity(context: Context, reason: GraphExportFailure, detail: String): Nothing =
    throw TaskSignal.raise(
      context.getConfiguration,
      context.getTaskAttemptID.toString,
      GraphExportFailure.signal(reason, table.wire + " line at offset " + detail)
    )

  override protected def map(offset: LongWritable, line: Text, context: Context): Unit = {
    val at = offset.get.toString
    val text = GraphExportRow
      .utf8(line.getBytes, line.getLength)
      .getOrElse(integrity(context, GraphExportFailure.UpstreamDecodeFailed, at + " is not UTF-8"))
    val row = GraphExportRow.decode(table, text) match {
      case Right(value)  => value
      case Left(problem) =>
        integrity(context, GraphExportFailure.UpstreamDecodeFailed, at + " " + problem)
    }
    GraphExportRow.sourceProblem(row, runId, snapshot, policy).foreach { problem =>
      integrity(context, GraphExportFailure.UpstreamSourceMismatch, at + ": " + problem)
    }
    outKey.set(GraphExportRow.mapKey(row))
    context.write(outKey, line)
    context
      .getCounter(GraphExportCounters.Input.group, GraphExportCounters.Input.name)
      .increment(1L)
    val input = GraphExportCounters.input(table)
    context.getCounter(input.group, input.name).increment(1L)
  }
}

class WorksExportMapper extends GraphExportMapper(ExportTable.Works)
class TeamsExportMapper extends GraphExportMapper(ExportTable.Teams)
class AuthorshipsExportMapper extends GraphExportMapper(ExportTable.Authorships)
class PairsExportMapper extends GraphExportMapper(ExportTable.Pairs)

object GraphExportMappers {
  def of(table: ExportTable): Class[? <: GraphExportMapper] =
    table match {
      case ExportTable.Works       => classOf[WorksExportMapper]
      case ExportTable.Teams       => classOf[TeamsExportMapper]
      case ExportTable.Authorships => classOf[AuthorshipsExportMapper]
      case ExportTable.Pairs       => classOf[PairsExportMapper]
    }
}

/** Partitions J09 on the bytes before the first NUL, the work ID, so every row of a work reaches
  * one reducer, by the stable SHA-256 partition of [[StableKeyPartitioner]].
  */
class WorkScopePartitioner extends StableKeyPartitioner {
  override protected def partitionLength(key: Text): Int = {
    val bytes = key.getBytes
    var i = 0
    while (i < key.getLength && bytes(i) != 0) i += 1
    i
  }
}

/** J09 reducer. Input: `(workId NUL tag NUL subkey, upstream lines)`, in key order, so a work's
  * rows arrive together: the work, its team, its authorships by position, its pairs by mention IDs.
  * A key with more than one value is DUPLICATE_ROW (all byte-equal) or CONFLICTING_ROW. Each value
  * is decoded, checked by [[GraphExportWorkScope]], and written unchanged to
  * `<table>/year=<label>/part-r-NNNNN`. It streams: it holds one work's team, never a list of rows.
  */
class GraphExportReducer extends Reducer[Text, Text, NullWritable, Text] {
  private type Context = Reducer[Text, Text, NullWritable, Text]#Context

  private var outputs: MultipleOutputs[NullWritable, Text] = null
  private var scope: GraphExportWorkScope = null

  // Set before a failure is signalled, and on any Throwable that leaves `reduce` (an I/O failure of
  // a MultipleOutputs write, for example). Reducer.run calls cleanup in a finally block, and a
  // second signal of the same attempt would replace the first, so cleanup then checks nothing more.
  // So a task that fails mid-work on anything else never reports the open work as an
  // EXPORT_ROW_MISMATCH integrity claim: it fails with the exception it raised.
  private var failed = false

  override protected def setup(context: Context): Unit =
    outputs = new MultipleOutputs(context)

  private def count(context: Context, name: CounterName, amount: Long = 1L): Unit =
    context.getCounter(name.group, name.name).increment(amount)

  private def fail(context: Context, failure: (GraphExportFailure, String)): Nothing = {
    failed = true
    throw TaskSignal.raise(
      context.getConfiguration,
      context.getTaskAttemptID.toString,
      GraphExportFailure.signal(failure._1, failure._2)
    )
  }

  private def close(context: Context): Unit =
    if (scope != null) scope.finish().left.foreach(f => fail(context, f))

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Context
  ): Unit =
    try reduceKey(key, values, context)
    catch {
      case e: Throwable =>
        failed = true
        throw e
    }

  private def reduceKey(key: Text, values: java.lang.Iterable[Text], context: Context): Unit = {
    val bytes = key.getBytes
    val length = key.getLength
    var firstNul = 0
    while (firstNul < length && bytes(firstNul) != 0) firstNul += 1
    val workId = new String(bytes, 0, firstNul, StandardCharsets.UTF_8)
    val table =
      if (firstNul + 2 < length && bytes(firstNul + 2) == 0)
        GraphExportRow.tableOf(bytes(firstNul + 1).toChar)
      else None
    val iterator = values.iterator()
    val first = new Text(iterator.next())
    var repeats = 0
    var differs = false
    while (iterator.hasNext) {
      if (iterator.next() != first) differs = true
      repeats += 1
    }
    if (repeats > 0)
      fail(
        context,
        (
          if (differs) GraphExportFailure.ConflictingRow else GraphExportFailure.DuplicateRow,
          "work " + workId + ": one key reached the reducer " + (repeats + 1) + " times"
        )
      )
    val t = table.getOrElse(
      fail(
        context,
        (GraphExportFailure.ExportRowMismatch, "work " + workId + ": a key with no table tag")
      )
    )
    if (scope == null || scope.workId != workId) {
      close(context)
      scope = new GraphExportWorkScope(workId)
    }
    val row = GraphExportRow
      .utf8(first.getBytes, first.getLength)
      .toRight("is not UTF-8")
      .flatMap(GraphExportRow.decode(t, _)) match {
      case Right(value)  => value
      case Left(problem) =>
        fail(
          context,
          (GraphExportFailure.UpstreamDecodeFailed, "work " + workId + ": a row " + problem)
        )
    }
    scope.accept(row).left.foreach(f => fail(context, f))
    val label = GraphExportRow.partition(row) match {
      case Right(value)  => value
      case Left(problem) =>
        fail(context, (GraphExportFailure.UpstreamDecodeFailed, "work " + workId + ": " + problem))
    }
    outputs.write(
      GraphExportLayout.tableOutput(t).hadoopName,
      NullWritable.get,
      first,
      GraphExportLayout.partBase(t, label)
    )
    count(context, GraphExportCounters.exported(t))
    row match {
      case GraphExportRow.Work(w) =>
        if (w.year.isEmpty) count(context, GraphExportCounters.NullYearWorks)
      case GraphExportRow.Team(team) =>
        count(context, GraphExportCounters.MentionsInTeams, team.teamSize.toLong)
        if (team.teamSize == 0) count(context, GraphExportCounters.TeamsZeroAuthor)
        if (team.teamSize == 1) count(context, GraphExportCounters.TeamsSolo)
      case _ => ()
    }
  }

  override protected def cleanup(context: Context): Unit =
    try if (!failed) close(context)
    finally outputs.close()
}

/** Reads the upstream binding a task needs from its configuration. */
private[hadoop] object GraphExportJobSettings {
  def set(conf: Configuration, runId: String, snapshot: String, policy: String): Unit = {
    conf.set(GraphExportKeys.UpstreamRunId, runId)
    conf.set(GraphExportKeys.UpstreamSnapshot, snapshot)
    conf.set(GraphExportKeys.UpstreamPolicy, policy)
  }
}
