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
  SourceType,
  WorkRecord
}

// J02 SourceNormalizeJob, OpenAlex, (Phase 4G) Crossref and (Phase 4K) ORCID. Its full contract
// is the J02 section of modules/hadoop/JOBS.md, with its Crossref and ORCID subsections. The mapper
// and reducer are top-level with a public no-argument constructor, because Hadoop creates them by
// reflection. The source is carried to every task by the job key `scholarchain.source.type`; a
// missing or unknown value fails the task, so the run is FAILED and nothing is published.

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

  /** The source of the run, as its SourceType wire value: OPENALEX or CROSSREF (phase-4g/16 §6), or
    * ORCID (Phase 4K).
    */
  val SourceTypeKey: String = Prefix + "type"

  /** The OpenAlex policy label of the run (`openalex-slice-v1` or `openalex-slice-v2`). Set only
    * for an OPENALEX run.
    */
  val OpenAlexPolicyKey: String = Prefix + "openalex.policy"

  /** The OpenAlex label a task applies. A missing key, or a value J02 does not produce, is a defect
    * that fails the task.
    */
  def openAlexPolicy(conf: Configuration): String = {
    val label = required(conf, OpenAlexPolicyKey)
    if (OpenAlexWorkAssembly.PolicyVersions.contains(label)) label
    else throw new IllegalStateException("job setting " + OpenAlexPolicyKey + " is unknown")
  }

  private def required(conf: Configuration, key: String): String =
    Option(conf.get(key)).getOrElse(throw new IllegalStateException("missing job setting " + key))

  def string(conf: Configuration, key: String): String = required(conf, key)
  def long(conf: Configuration, key: String): Long = required(conf, key).toLong
  def int(conf: Configuration, key: String): Int = required(conf, key).toInt

  /** The source a task reads. A missing key, or a value that is not a source J02 reads, is a defect
    * that fails the task.
    */
  def source(conf: Configuration): SourceType = {
    val wire = required(conf, SourceTypeKey)
    SourceType
      .fromWire(wire)
      .filter(SourceDispatch.isSupported)
      .getOrElse(throw new IllegalStateException("job setting " + SourceTypeKey + " is unknown"))
  }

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

/** The sources J02 reads, and what each source selects (phase-4g/16 §6). */
object SourceDispatch {

  /** The sources J02 reads. Any other is refused before any write as `UNSUPPORTED_SOURCE`. ORCID
    * was added in Phase 4K.
    */
  val Supported: Vector[SourceType] =
    Vector(SourceType.OpenAlex, SourceType.Crossref, SourceType.Orcid)

  def isSupported(source: SourceType): Boolean = source != null && Supported.contains(source)

  /** The default policy label of a supported source. An OPENALEX run may select the older
    * `openalex-slice-v1` (run parameter `openAlexPolicy`); see [[SourceRunParams.policyVersion]].
    */
  def policyVersion(source: SourceType): String =
    source match {
      case SourceType.Crossref => CrossrefWorkAssembly.PolicyVersion
      case SourceType.OpenAlex => OpenAlexWorkAssembly.PolicyVersion
      case SourceType.Orcid    => OrcidWorksAssembly.PolicyVersion
      case other => throw new IllegalStateException("J02 does not read " + String.valueOf(other))
    }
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

  /** CROSSREF (F-4, H-G4): venue-v1 records named by `container-title`; and OPENALEX under
    * `openalex-slice-v2`: venue-v1 records named by `primary_location.source.display_name`.
    */
  val Venues: NamedOutput = NamedOutput("venues")

  /** The OPENALEX named outputs under `openalex-slice-v1`. Unchanged. */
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

  /** The CROSSREF named outputs: the OPENALEX set plus `venues`. */
  val CrossrefAll: Vector[NamedOutput] = All :+ Venues

  /** ORCID only (Phase 4K): `orcid-work-claim-v1` records, one per work summary. */
  val Claims: NamedOutput = NamedOutput("claims")

  /** The ORCID named outputs: `claims`, `conflicts` (orcid-claim-bundle-v1), `rejects`, `stats`.
    */
  val OrcidAll: Vector[NamedOutput] = Vector(Claims, Conflicts, Rejects, Stats)

  /** The OPENALEX named outputs under `openalex-slice-v2`: the v1 set plus `venues`. */
  val OpenAlexV2All: Vector[NamedOutput] = All :+ Venues

  /** The named outputs of one supported source, under its policy label. */
  def of(source: SourceType, policy: String): Vector[NamedOutput] =
    if (source == SourceType.Crossref) CrossrefAll
    else if (source == SourceType.Orcid) OrcidAll
    else if (OpenAlexWorkAssembly.mapsVenue(policy)) OpenAlexV2All
    else All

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
  *   - an accepted OPENALEX line: `(W|workId, source-bundle-v1)`, and each distinct
  *     `(I|institutionId, institution-v1)` and `(T|topicId, topic-v1)`; under `openalex-slice-v2`
  *     also `(V|venueId, venue-v1)` when it has a venue;
  *   - an accepted CROSSREF line: `(W|workId, source-bundle-v1)`, and `(V|venueId, venue-v1)` when
  *     it has a venue;
  *   - a rejected line: `(R|offset|reason, source-reject-v1)`;
  *   - in cleanup, `(F|name, partial count)` for each nonzero field tally of the task;
  *   - an accepted ORCID line: `(O|holder iD, orcid-claim-bundle-v1)` only. ORCID has no field
  *     tallies, so an ORCID task emits no `F|` key.
  *
  * The assembler is chosen by the job key `scholarchain.source.type`. Every line gives exactly one
  * outcome, and it applies that outcome's counters.
  */
class SourceNormalizeMapper extends Mapper[LongWritable, FramedLine, Text, Text] {
  private type Context = Mapper[LongWritable, FramedLine, Text, Text]#Context

  private var assembler: OpenAlexWorkAssembler = null
  private var crossref: CrossrefWorkAssembler = null
  private var orcid: OrcidWorksAssembler = null
  private val tallies = new FieldTallies
  private val crossrefTallies = new CrossrefFieldTallies
  private val outKey = new Text
  private val outValue = new Text

  override protected def setup(context: Context): Unit = {
    val conf = context.getConfiguration
    val source = SourceJobKeys.source(conf)
    val plan = JsonLinesInputFormat.storedPlan(conf)
    SourceAssemblyContext.create(
      SourceJobNames.Normalize,
      JobKeys.string(conf, JobKeys.Snapshot),
      JobKeys.runId(conf),
      plan.offsetBasis,
      SourceJobKeys.recordLimits(conf)
    ) match {
      case Right(value) =>
        if (source == SourceType.Crossref) crossref = new CrossrefWorkAssembler(value)
        else if (source == SourceType.Orcid) orcid = new OrcidWorksAssembler(value)
        else assembler = new OpenAlexWorkAssembler(value, SourceJobKeys.openAlexPolicy(conf))
      case Left(message) => throw new IllegalStateException(message)
    }
  }

  private def emit(key: String, value: String, context: Context): Unit = {
    outKey.set(key)
    outValue.set(value)
    context.write(outKey, outValue)
  }

  override protected def map(offset: LongWritable, line: FramedLine, context: Context): Unit =
    if (orcid != null) mapOrcid(line, context)
    else if (crossref != null) mapCrossref(line, context)
    else {
      val outcome = assembler.assemble(line, tallies)
      outcome match {
        case AcceptedWork(workKey, bundle, institutions, topics, _, venue) =>
          emit(workKey, bundle, context)
          institutions.foreach { case (k, v) => emit(k, v, context) }
          topics.foreach { case (k, v) => emit(k, v, context) }
          venue.foreach { case (k, v) => emit(k, v, context) }
        case RejectedLine(reject, _) =>
          emit(SourceOutputs.rejectKey(reject), SourceRejectRecord.write(reject), context)
      }
      TaskCounters(outcome.counters, name => context.getCounter(name.group, name.name))
    }

  private def mapCrossref(line: FramedLine, context: Context): Unit = {
    val outcome = crossref.assemble(line, crossrefTallies)
    outcome match {
      case CrossrefAccepted(workKey, bundle, venue, _) =>
        emit(workKey, bundle, context)
        venue.foreach { case (k, v) => emit(k, v, context) }
      case CrossrefRejected(reject, _) =>
        emit(SourceOutputs.rejectKey(reject), SourceRejectRecord.write(reject), context)
    }
    TaskCounters(outcome.counters, name => context.getCounter(name.group, name.name))
  }

  private def mapOrcid(line: FramedLine, context: Context): Unit = {
    val outcome = orcid.assemble(line)
    outcome match {
      case OrcidAccepted(recordKey, bundle, _, _) => emit(recordKey, bundle, context)
      case OrcidRejected(reject, _)               =>
        emit(SourceOutputs.rejectKey(reject), SourceRejectRecord.write(reject), context)
    }
    TaskCounters(outcome.counters, name => context.getCounter(name.group, name.name))
  }

  override protected def cleanup(context: Context): Unit =
    if (orcid == null)
      (if (crossref != null) crossrefTallies.nonZero else tallies.nonZero).foreach {
        case (name, count) => emit(SourceOutputs.tallyKey(name), count.toString, context)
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
  *   - `V|` (OPENALEX under `openalex-slice-v2` only): each distinct venue record is published to
  *     `venues`, counting PUBLISHED_VENUES, and more than one counts VENUE_VARIANT. No record is
  *     chosen. One `stats` line `{"kind":"venue","key","values","distinct"}` per group.
  *   - `R|`: every value goes to `rejects`.
  *   - `F|`: summed while streaming, in constant memory, and written to `field-tallies`.
  *
  * `stats` gets one line per W, I and T group, a pure function of the group. A group above
  * `maxGroupValues` distinct values or `maxGroupBytes` bytes fails the job as BOUND_EXCEEDED.
  *
  * CROSSREF runs (job key `scholarchain.source.type`) use the Crossref catalogs, increment a
  * counter only by a non-zero amount, and add:
  *   - `V|`: each distinct venue record is published to `venues`. More than one counts
  *     VENUE_VARIANT; no DUPLICATE is counted and no record is chosen. One `stats` line
  *     `{"kind":"venue","key","values","distinct"}` per group;
  *   - a W bundle that holds an association, or an assertion outside {doi, orcid, ror}, fails the
  *     job, as does a tally name outside the Crossref catalog.
  *
  * ORCID runs (Phase 4K) use the ORCID catalog, increment a counter only by a non-zero amount, and
  * read only two key forms:
  *   - `O|holder`: one distinct bundle publishes its claims to `claims`, in ordinal order.
  *     Byte-equal repeats count DUPLICATE. Differing bundles all go to `conflicts`, nothing of that
  *     record is published, and the group counts CONFLICT. One `stats` line
  *     `{"kind":"record","key","values","distinct","conflict","claims"}` per group;
  *   - `R|`: every value goes to `rejects`.
  * Any other key, `F|` included, fails the job. Failure messages never name a record key.
  */
class SourceNormalizeReducer extends Reducer[Text, Text, NullWritable, Text] {
  private type Context = Reducer[Text, Text, NullWritable, Text]#Context

  private var outputs: MultipleOutputs[NullWritable, Text] = null
  private var maxGroupValues = 0
  private var maxGroupBytes = 0L
  private var crossref = false
  private var orcid = false

  override protected def setup(context: Context): Unit = {
    val source = SourceJobKeys.source(context.getConfiguration)
    crossref = source == SourceType.Crossref
    orcid = source == SourceType.Orcid
    outputs = new MultipleOutputs(context)
    maxGroupValues = SourceJobKeys.int(context.getConfiguration, SourceJobKeys.MaxGroupValues)
    maxGroupBytes = SourceJobKeys.long(context.getConfiguration, SourceJobKeys.MaxGroupBytes)
  }

  private def count(context: Context, name: CounterName, amount: Long): Unit =
    context.getCounter(name.group, name.name).increment(amount)

  // CROSSREF: a counter is created only by a non-zero amount (phase-4g/23 OQ-C2-4).
  private def countNonZero(context: Context, name: CounterName, amount: Long): Unit =
    if (amount != 0L) count(context, name, amount)

  // `shown` names the group in a bound signal. ORCID groups pass a fixed text, because an ORCID
  // record key holds a holder iD.
  private def collect(
      key: String,
      values: java.lang.Iterable[Text],
      context: Context,
      shown: Option[String] = None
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
          TaskSignal(bound.wire, shown.getOrElse("key " + key) + " has more than " + limit)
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

  private def crossrefWork(key: String, group: SourceGroupValues, context: Context): Unit = {
    countNonZero(context, CrossrefCounters.Duplicate, group.totalValues - group.distinctValues)
    val conflicted = group.distinctValues > 1
    val (authors, assertions) = group.sorted match {
      case Vector((line, _)) =>
        val parsed = SourceBundle.read(line) match {
          case Right(value)  => value
          case Left(message) =>
            throw new IllegalStateException("a bundle line did not read back: " + message)
        }
        val ids = parsed.assertions.map(_.assertionId.value)
        if (ids.distinct.size != ids.size)
          throw new IllegalStateException("a bundle holds one assertion ID twice: " + key)
        if (parsed.associations.nonEmpty)
          throw new IllegalStateException("a Crossref bundle holds an association: " + key)
        parsed.assertions.foreach { a =>
          if (CrossrefCounters.assertions(a.namespace).isEmpty)
            throw new IllegalStateException(
              "a Crossref bundle holds an assertion outside {doi, orcid, ror}: " + key
            )
        }
        SourceOutputs.Works.write(outputs, WorkRecord.write(parsed.work))
        parsed.work.authors.foreach(a =>
          SourceOutputs.Mentions.write(outputs, AuthorMention.write(a))
        )
        parsed.assertions.foreach(a =>
          SourceOutputs.Assertions.write(outputs, SourceIdentifierAssertion.write(a))
        )
        countNonZero(context, CrossrefCounters.PublishedWorks, 1L)
        countNonZero(context, CrossrefCounters.PublishedMentions, parsed.work.authors.size.toLong)
        countNonZero(context, CrossrefCounters.PublishedAssertions, parsed.assertions.size.toLong)
        (parsed.work.authors.size.toLong, parsed.assertions.size.toLong)
      case differing =>
        differing.foreach { case (line, _) => SourceOutputs.Conflicts.write(outputs, line) }
        countNonZero(context, CrossrefCounters.Conflict, 1L)
        countNonZero(context, CrossrefCounters.ConflictBundles, differing.size.toLong)
        (0L, 0L)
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
        "associations" -> Enc.long(0L)
      )
    )
  }

  private def venue(key: String, group: SourceGroupValues, context: Context): Unit = {
    group.sorted.foreach { case (line, _) => SourceOutputs.Venues.write(outputs, line) }
    countNonZero(context, CrossrefCounters.PublishedVenues, group.distinctValues.toLong)
    if (group.distinctValues > 1) countNonZero(context, CrossrefCounters.VenueVariant, 1L)
    SourceOutputs.Stats.write(
      outputs,
      JobFailure.line(
        "kind" -> Enc.str("venue"),
        "key" -> Enc.str(key),
        "values" -> Enc.long(group.totalValues),
        "distinct" -> Enc.int(group.distinctValues)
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
    if (!(if (crossref) CrossrefFieldTally.isKnown(name) else FieldTally.isKnown(name)))
      throw new IllegalStateException("a field tally outside the catalog: " + name)
    var sum = 0L
    val iterator = values.iterator()
    while (iterator.hasNext) sum = Math.addExact(sum, iterator.next().toString.toLong)
    if (sum > 0L) SourceOutputs.FieldTallies.write(outputs, SourceOutputs.tallyLine(name, sum))
  }

  private def orcidRecord(key: String, group: SourceGroupValues, context: Context): Unit = {
    countNonZero(context, OrcidCounters.Duplicate, group.totalValues - group.distinctValues)
    val conflicted = group.distinctValues > 1
    val claims = group.sorted match {
      case Vector((line, _)) =>
        val parsed = OrcidClaimBundle.read(line) match {
          case Right(value)  => value
          case Left(message) =>
            throw new IllegalStateException("an ORCID claim bundle did not read back: " + message)
        }
        if (OrcidWorksAssembly.recordKey(parsed.orcid) != key)
          throw new IllegalStateException("an ORCID claim bundle is under another record key")
        parsed.claims.foreach(c =>
          SourceOutputs.Claims.write(outputs, scholarchain.domain.OrcidWorkClaim.write(c))
        )
        countNonZero(context, OrcidCounters.PublishedRecords, 1L)
        countNonZero(context, OrcidCounters.PublishedClaims, parsed.claims.size.toLong)
        parsed.claims.size.toLong
      case differing =>
        differing.foreach { case (line, _) => SourceOutputs.Conflicts.write(outputs, line) }
        countNonZero(context, OrcidCounters.Conflict, 1L)
        countNonZero(context, OrcidCounters.ConflictBundles, differing.size.toLong)
        0L
    }
    SourceOutputs.Stats.write(
      outputs,
      JobFailure.line(
        "kind" -> Enc.str("record"),
        "key" -> Enc.str(key),
        "values" -> Enc.long(group.totalValues),
        "distinct" -> Enc.int(group.distinctValues),
        "conflict" -> Enc.bool(conflicted),
        "claims" -> Enc.long(claims)
      )
    )
  }

  private def reduceOrcid(text: String, values: java.lang.Iterable[Text], context: Context): Unit =
    if (text.startsWith("O|"))
      orcidRecord(text, collect(text, values, context, Some("an ORCID record group")), context)
    else if (text.startsWith("R|")) rejects(collect(text, values, context))
    else throw new IllegalStateException("an ORCID J02 key with no known form")

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Context
  ): Unit = {
    val text = key.toString
    if (orcid) reduceOrcid(text, values, context)
    else if (text.startsWith("F|")) tally(text, values)
    else if (crossref) {
      val group = collect(text, values, context)
      if (text.startsWith("W|")) crossrefWork(text, group, context)
      else if (text.startsWith("V|")) venue(text, group, context)
      else if (text.startsWith("R|")) rejects(group)
      else throw new IllegalStateException("a Crossref J02 key with no known form: " + text)
    } else {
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
      else if (text.startsWith("V|"))
        entity(
          "venue",
          text,
          group,
          SourceOutputs.Venues,
          SourceCounters.PublishedVenues,
          SourceCounters.VenueVariant,
          context
        )
      else if (text.startsWith("R|")) rejects(group)
      else throw new IllegalStateException("a J02 key with no known form: " + text)
    }
  }

  override protected def cleanup(context: Context): Unit = outputs.close()
}
