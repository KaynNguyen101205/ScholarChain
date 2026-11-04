package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.util.{Arrays, Comparator, TreeMap}

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.io.{LongWritable, NullWritable, Text}
import org.apache.hadoop.mapreduce.lib.output.MultipleOutputs
import org.apache.hadoop.mapreduce.{Mapper, Reducer}

import scholarchain.domain.{
  AuthorMention,
  Enc,
  SourceAssociation,
  SourceIdentifierAssertion,
  WorkRecord
}

// J02 SourceNormalizeJob, OpenAlex only. Its full contract is the J02 section of
// modules/hadoop/JOBS.md. The mapper and reducer are top-level with a public no-argument
// constructor, because Hadoop creates them by reflection.

/** J02's name. It is also the `producer` of its records and the name of its directory. */
object SourceJobNames {
  val Normalize = "SourceNormalizeJob"
}

/** J02's job-configuration keys. They carry run parameters to tasks, and they are not application
  * configuration keys (RR9). The snapshot, run ID and signals directory use [[JobKeys]], because
  * [[TaskSignal]] and `JobKeys.runId` read them there.
  */
object SourceJobKeys {
  private val Prefix = "scholarchain.source."
  val InputPath: String = Prefix + "input.path"
  val SplitBytes: String = Prefix + "split.bytes"
  val Plan: String = Prefix + "plan.b64"
  val MaxDecompressedBytes: String = Prefix + "max.decompressed.bytes"
  val MaxRecordBytes: String = Prefix + "max.record.bytes"
  val MaxRecords: String = Prefix + "max.records"
  val MaxSplits: String = Prefix + "max.splits"
  val MaxJsonDepth: String = Prefix + "max.json.depth"
  val MaxAuthorsPerWork: String = Prefix + "max.authors.per.work"
  val MaxArrayMembers: String = Prefix + "max.array.members"
  val MaxAssertionsPerWork: String = Prefix + "max.assertions.per.work"
  val MaxAssociationsPerWork: String = Prefix + "max.associations.per.work"
  val MaxBundleBytes: String = Prefix + "max.bundle.bytes"
  val MaxRejectExcerptBytes: String = Prefix + "max.reject.excerpt.bytes"
  val MaxGroupValues: String = Prefix + "max.group.values"
  val MaxGroupBytes: String = Prefix + "max.group.bytes"

  private def required(conf: Configuration, key: String): String =
    Option(conf.get(key)).getOrElse(throw new IllegalStateException("missing job setting " + key))

  def string(conf: Configuration, key: String): String = required(conf, key)
  def long(conf: Configuration, key: String): Long = required(conf, key).toLong
  def int(conf: Configuration, key: String): Int = required(conf, key).toInt

  def setLimits(conf: Configuration, lines: JsonLinesLimits, records: OpenAlexLimits): Unit = {
    conf.setLong(MaxDecompressedBytes, lines.maxDecompressedBytes)
    conf.setInt(MaxRecordBytes, lines.maxRecordBytes)
    conf.setLong(MaxRecords, lines.maxRecords)
    conf.setInt(MaxSplits, lines.maxSplits)
    conf.setInt(MaxJsonDepth, records.maxJsonDepth)
    conf.setInt(MaxAuthorsPerWork, records.maxAuthorsPerWork)
    conf.setInt(MaxArrayMembers, records.maxArrayMembers)
    conf.setInt(MaxAssertionsPerWork, records.maxAssertionsPerWork)
    conf.setInt(MaxAssociationsPerWork, records.maxAssociationsPerWork)
    conf.setInt(MaxBundleBytes, records.maxBundleBytes)
    conf.setInt(MaxRejectExcerptBytes, records.maxRejectExcerptBytes)
  }

  def lineLimits(conf: Configuration): JsonLinesLimits =
    JsonLinesLimits(
      long(conf, MaxDecompressedBytes),
      int(conf, MaxRecordBytes),
      long(conf, MaxRecords),
      int(conf, MaxSplits)
    )

  def recordLimits(conf: Configuration): OpenAlexLimits =
    OpenAlexLimits(
      int(conf, MaxJsonDepth),
      int(conf, MaxAuthorsPerWork),
      int(conf, MaxArrayMembers),
      int(conf, MaxAssertionsPerWork),
      int(conf, MaxAssociationsPerWork),
      int(conf, MaxBundleBytes),
      int(conf, MaxRejectExcerptBytes)
    )
}

/** A run limit found inside a J02 task. `MAX_GROUP_VALUES` has the wire value of
  * [[BoundKind.GroupValues]].
  */
enum SourceBoundKind(val wire: String) {
  case GroupValues extends SourceBoundKind(BoundKind.GroupValues.wire)
  case GroupBytes extends SourceBoundKind("MAX_GROUP_BYTES")
}

/** J02's named outputs and map-key forms. */
object SourceOutputs {
  val Works: NamedOutput = NamedOutput("works")
  val Mentions: NamedOutput = NamedOutput("mentions")
  val Assertions: NamedOutput = NamedOutput("assertions")
  val Associations: NamedOutput = NamedOutput("associations")
  val Institutions: NamedOutput = NamedOutput("institutions")
  val Topics: NamedOutput = NamedOutput("topics")
  val Conflicts: NamedOutput = NamedOutput("conflicts")
  val Rejects: NamedOutput = NamedOutput("rejects")
  val Stats: NamedOutput = NamedOutput("stats")
  val FieldTallies: NamedOutput = NamedOutput("field-tallies")

  val All: Vector[NamedOutput] = Vector(
    Works,
    Mentions,
    Assertions,
    Associations,
    Institutions,
    Topics,
    Conflicts,
    Rejects,
    Stats,
    FieldTallies
  )

  def rejectKey(reject: SourceRejectRecord): String =
    "R|" + reject.offset + "|" + reject.reason.wire

  def tallyKey(name: String): String = "F|" + name

  /** One `field-tallies` line. */
  def tallyLine(name: String, count: Long): String =
    JobFailure.line("tally" -> Enc.str(name), "count" -> Enc.long(count))
}

/** The distinct values of one reducer group, sorted by unsigned UTF-8 bytes, each with its count.
  * Repeats hold no memory. It is bounded by `maxDistinct` values and by `maxBytes` bytes of
  * distinct values, whatever the group's size.
  */
final class SourceGroupValues(maxDistinct: Int, maxBytes: Long) {
  private val values =
    new TreeMap[Array[Byte], java.lang.Long](new Comparator[Array[Byte]] {
      def compare(a: Array[Byte], b: Array[Byte]): Int = Arrays.compareUnsigned(a, b)
    })
  private var total = 0L
  private var bytes = 0L

  /** None when the value is kept, or the bound it would pass. Nothing is then buffered. */
  def add(value: Text): Option[SourceBoundKind] = {
    val copy = Arrays.copyOf(value.getBytes, value.getLength)
    total += 1L
    val count = values.get(copy)
    if (count != null) {
      values.put(copy, count + 1L)
      None
    } else if (values.size >= maxDistinct) Some(SourceBoundKind.GroupValues)
    else if (bytes + copy.length > maxBytes) Some(SourceBoundKind.GroupBytes)
    else {
      values.put(copy, 1L)
      bytes += copy.length
      None
    }
  }

  def totalValues: Long = total
  def distinctValues: Int = values.size
  def distinctBytes: Long = bytes

  def sorted: Vector[(String, Long)] = {
    val out = Vector.newBuilder[(String, Long)]
    values.forEach((b, count) => out += ((new String(b, StandardCharsets.UTF_8), count.longValue)))
    out.result()
  }
}

/** J02 mapper. Input: `(offset, FramedLine)`. Output, as `(Text, Text)`:
  *   - an accepted line: `(W|workId, source-bundle-v1)`, and each distinct `(I|institutionId,
  *     institution-v1)` and `(T|topicId, topic-v1)`;
  *   - a rejected line: `(R|offset|reason, source-reject-v1)`;
  *   - in cleanup, `(F|name, partial count)` for each nonzero field tally of the task.
  *
  * Every line gives exactly one outcome, and it applies that outcome's counters.
  */
class SourceNormalizeMapper extends Mapper[LongWritable, FramedLine, Text, Text] {
  private type Context = Mapper[LongWritable, FramedLine, Text, Text]#Context

  private var assembler: OpenAlexWorkAssembler = null
  private val tallies = new FieldTallies
  private val outKey = new Text
  private val outValue = new Text

  override protected def setup(context: Context): Unit = {
    val conf = context.getConfiguration
    val plan = JsonLinesInputFormat.storedPlan(conf)
    assembler = SourceAssemblyContext.create(
      SourceJobNames.Normalize,
      JobKeys.string(conf, JobKeys.Snapshot),
      JobKeys.runId(conf),
      plan.offsetBasis,
      SourceJobKeys.recordLimits(conf)
    ) match {
      case Right(value)  => new OpenAlexWorkAssembler(value)
      case Left(message) => throw new IllegalStateException(message)
    }
  }

  private def emit(key: String, value: String, context: Context): Unit = {
    outKey.set(key)
    outValue.set(value)
    context.write(outKey, outValue)
  }

  override protected def map(offset: LongWritable, line: FramedLine, context: Context): Unit = {
    val outcome = assembler.assemble(line, tallies)
    outcome match {
      case AcceptedWork(workKey, bundle, institutions, topics, _) =>
        emit(workKey, bundle, context)
        institutions.foreach { case (k, v) => emit(k, v, context) }
        topics.foreach { case (k, v) => emit(k, v, context) }
      case RejectedLine(reject, _) =>
        emit(SourceOutputs.rejectKey(reject), SourceRejectRecord.write(reject), context)
    }
    TaskCounters(outcome.counters, name => context.getCounter(name.group, name.name))
  }

  override protected def cleanup(context: Context): Unit =
    tallies.nonZero.foreach { case (name, count) =>
      emit(SourceOutputs.tallyKey(name), count.toString, context)
    }
}

/** J02 reducer. Input: `(key, lines)`, grouped by `Text` bytes. Values are sorted by unsigned UTF-8
  * bytes before any decision or write, so output does not depend on arrival order.
  *
  *   - `W|`: one distinct bundle publishes its work to `works`, its mentions to `mentions`, its
  *     assertions to `assertions` and its associations to `associations`. Byte-equal repeats count
  *     DUPLICATE. Differing bundles all go to `conflicts`, nothing of them is published, and the
  *     group counts CONFLICT. No winner is chosen.
  *   - `I|` and `T|`: each distinct record is published. More than one counts a VARIANT.
  *   - `R|`: every value goes to `rejects`.
  *   - `F|`: summed while streaming, in constant memory, and written to `field-tallies`.
  *
  * `stats` gets one line per W, I and T group, a pure function of the group. A group above
  * `maxGroupValues` distinct values or `maxGroupBytes` bytes fails the job as BOUND_EXCEEDED.
  */
class SourceNormalizeReducer extends Reducer[Text, Text, NullWritable, Text] {
  private type Context = Reducer[Text, Text, NullWritable, Text]#Context

  private var outputs: MultipleOutputs[NullWritable, Text] = null
  private var maxGroupValues = 0
  private var maxGroupBytes = 0L

  override protected def setup(context: Context): Unit = {
    outputs = new MultipleOutputs(context)
    maxGroupValues = SourceJobKeys.int(context.getConfiguration, SourceJobKeys.MaxGroupValues)
    maxGroupBytes = SourceJobKeys.long(context.getConfiguration, SourceJobKeys.MaxGroupBytes)
  }

  private def count(context: Context, name: CounterName, amount: Long): Unit =
    context.getCounter(name.group, name.name).increment(amount)

  private def collect(
      key: String,
      values: java.lang.Iterable[Text],
      context: Context
  ): SourceGroupValues = {
    val group = new SourceGroupValues(maxGroupValues, maxGroupBytes)
    val iterator = values.iterator()
    while (iterator.hasNext)
      group.add(iterator.next()).foreach { bound =>
        val limit = bound match {
          case SourceBoundKind.GroupValues => s"$maxGroupValues distinct values"
          case SourceBoundKind.GroupBytes  => s"$maxGroupBytes bytes of distinct values"
        }
        throw TaskSignal.raise(
          context.getConfiguration,
          context.getTaskAttemptID.toString,
          TaskSignal(bound.wire, "key " + key + " has more than " + limit)
        )
      }
    group
  }

  private def work(key: String, group: SourceGroupValues, context: Context): Unit = {
    count(context, SourceCounters.Duplicate, group.totalValues - group.distinctValues)
    val conflicted = group.distinctValues > 1
    val (authors, assertions, associations) = group.sorted match {
      case Vector((line, _)) =>
        val parsed = SourceBundle.read(line) match {
          case Right(value)  => value
          case Left(message) =>
            throw new IllegalStateException("a bundle line did not read back: " + message)
        }
        val ids = parsed.assertions.map(_.assertionId.value)
        if (ids.distinct.size != ids.size)
          throw new IllegalStateException("a bundle holds one assertion ID twice: " + key)
        SourceOutputs.Works.write(outputs, WorkRecord.write(parsed.work))
        parsed.work.authors.foreach(a =>
          SourceOutputs.Mentions.write(outputs, AuthorMention.write(a))
        )
        parsed.assertions.foreach(a =>
          SourceOutputs.Assertions.write(outputs, SourceIdentifierAssertion.write(a))
        )
        parsed.associations.foreach(a =>
          SourceOutputs.Associations.write(outputs, SourceAssociation.write(a))
        )
        count(context, SourceCounters.PublishedWorks, 1L)
        count(context, SourceCounters.PublishedMentions, parsed.work.authors.size.toLong)
        count(context, SourceCounters.PublishedAssertions, parsed.assertions.size.toLong)
        count(context, SourceCounters.PublishedAssociations, parsed.associations.size.toLong)
        (
          parsed.work.authors.size.toLong,
          parsed.assertions.size.toLong,
          parsed.associations.size.toLong
        )
      case differing =>
        differing.foreach { case (line, _) => SourceOutputs.Conflicts.write(outputs, line) }
        count(context, SourceCounters.Conflict, 1L)
        count(context, SourceCounters.ConflictBundles, differing.size.toLong)
        (0L, 0L, 0L)
    }
    SourceOutputs.Stats.write(
      outputs,
      JobFailure.line(
        "kind" -> Enc.str("work"),
        "key" -> Enc.str(key),
        "values" -> Enc.long(group.totalValues),
        "distinct" -> Enc.int(group.distinctValues),
        "conflict" -> Enc.bool(conflicted),
        "authors" -> Enc.long(authors),
        "assertions" -> Enc.long(assertions),
        "associations" -> Enc.long(associations)
      )
    )
  }

  private def entity(
      kind: String,
      key: String,
      group: SourceGroupValues,
      output: NamedOutput,
      published: CounterName,
      variant: CounterName,
      context: Context
  ): Unit = {
    group.sorted.foreach { case (line, _) => output.write(outputs, line) }
    count(context, published, group.distinctValues.toLong)
    if (group.distinctValues > 1) count(context, variant, 1L)
    SourceOutputs.Stats.write(
      outputs,
      JobFailure.line(
        "kind" -> Enc.str(kind),
        "key" -> Enc.str(key),
        "values" -> Enc.long(group.totalValues),
        "distinct" -> Enc.int(group.distinctValues)
      )
    )
  }

  private def rejects(group: SourceGroupValues): Unit =
    group.sorted.foreach { case (line, occurrences) =>
      var i = 0L
      while (i < occurrences) {
        SourceOutputs.Rejects.write(outputs, line)
        i += 1L
      }
    }

  // Summed while streaming: F| groups are exempt from the distinct-value buffer.
  private def tally(key: String, values: java.lang.Iterable[Text]): Unit = {
    val name = key.substring(2)
    if (!FieldTally.isKnown(name))
      throw new IllegalStateException("a field tally outside the catalog: " + name)
    var sum = 0L
    val iterator = values.iterator()
    while (iterator.hasNext) sum = Math.addExact(sum, iterator.next().toString.toLong)
    if (sum > 0L) SourceOutputs.FieldTallies.write(outputs, SourceOutputs.tallyLine(name, sum))
  }

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Context
  ): Unit = {
    val text = key.toString
    if (text.startsWith("F|")) tally(text, values)
    else {
      val group = collect(text, values, context)
      if (text.startsWith("W|")) work(text, group, context)
      else if (text.startsWith("I|"))
        entity(
          "institution",
          text,
          group,
          SourceOutputs.Institutions,
          SourceCounters.PublishedInstitutions,
          SourceCounters.InstitutionVariant,
          context
        )
      else if (text.startsWith("T|"))
        entity(
          "topic",
          text,
          group,
          SourceOutputs.Topics,
          SourceCounters.PublishedTopics,
          SourceCounters.TopicVariant,
          context
        )
      else if (text.startsWith("R|")) rejects(group)
      else throw new IllegalStateException("a J02 key with no known form: " + text)
    }
  }

  override protected def cleanup(context: Context): Unit = outputs.close()
}
