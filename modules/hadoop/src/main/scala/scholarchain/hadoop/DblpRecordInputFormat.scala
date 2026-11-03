package scholarchain.hadoop

import java.io.{IOException, InputStream}
import java.nio.charset.StandardCharsets
import java.util.Base64

import scala.jdk.CollectionConverters.*

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.Path
import org.apache.hadoop.io.LongWritable
import org.apache.hadoop.mapreduce.lib.input.{FileSplit, TextInputFormat}
import org.apache.hadoop.mapreduce.{
  InputFormat,
  InputSplit,
  JobContext,
  RecordReader,
  TaskAttemptContext
}

import scholarchain.domain.{Enc, WireJson, WireValue}

/** A refusal from the planning scan, carried through `getSplits`, whose signature can only throw.
  * The driver unwraps it into a typed outcome, so it never reaches a caller as a stack trace.
  */
final class PlanningRefused(val refusal: RunRefusal) extends IOException(refusal.toString)

/** A `FramingPlan` as it travels in the job configuration. The whole form is Base64, because a root
  * key may hold bytes that a configuration file cannot carry.
  */
object FramingPlanCodec {

  private def hex(text: String): String =
    text.getBytes(StandardCharsets.UTF_16BE).map(b => f"${b & 0xff}%02x").mkString

  private def unhex(text: String): String =
    new String(
      text.grouped(2).map(pair => Integer.parseInt(pair, 16).toByte).toArray,
      StandardCharsets.UTF_16BE
    )

  private def optional(value: Option[String]): WireValue = Enc.optional(value)(Enc.str)

  def encode(plan: FramingPlan): String = {
    val tree = Enc.obj(
      "offsetBasis" -> Enc.str(plan.offsetBasis.wire),
      "encoding" -> Enc.str(plan.header.encoding.xmlName),
      "declaredEncoding" -> optional(plan.header.declaredEncoding),
      "bomPresent" -> Enc.bool(plan.header.bomPresent),
      "rootName" -> optional(plan.header.rootName),
      "rootKey" -> Enc.str(hex(plan.header.rootKey)),
      "rootOffset" -> Enc.long(plan.header.rootOffset),
      "doctypeName" -> optional(plan.header.doctype.map(_.name)),
      "doctypePublicId" -> optional(plan.header.doctype.flatMap(_.publicId)),
      "doctypeSystemId" -> optional(plan.header.doctype.flatMap(_.systemId)),
      "entityTable" -> Enc.str(plan.entityTable.canonical),
      "totalBytes" -> Enc.long(plan.totalBytes),
      "recordCount" -> Enc.long(plan.recordCount),
      "oversizeRecordCount" -> Enc.long(plan.oversizeRecordCount),
      "ranges" -> Enc.array(plan.ranges)(range =>
        Enc.array(Vector(range.start, range.length))(Enc.long)
      )
    )
    Base64.getEncoder.encodeToString(WireJson.render(tree).getBytes(StandardCharsets.UTF_8))
  }

  private def fail(message: String): Nothing =
    throw new IllegalStateException("unreadable plan in the job configuration: " + message)

  def decode(text: String, limits: EntityLimits): FramingPlan = {
    val json = new String(Base64.getDecoder.decode(text), StandardCharsets.UTF_8)
    val fields = WireJson.parse(json) match {
      case Right(WireValue.WObject(values)) => values.toMap
      case other                            => fail(other.toString)
    }
    def string(name: String): String = fields.get(name) match {
      case Some(WireValue.WString(value)) => value
      case other                          => fail(name + " is " + other)
    }
    def optionalString(name: String): Option[String] = fields.get(name) match {
      case Some(WireValue.WString(value)) => Some(value)
      case Some(WireValue.WNull)          => None
      case other                          => fail(name + " is " + other)
    }
    def long(name: String): Long = fields.get(name) match {
      case Some(WireValue.WNumber(value)) => value.toLong
      case other                          => fail(name + " is " + other)
    }
    val encoding = DocumentEncoding
      .fromDeclared(string("encoding"))
      .getOrElse(fail("unknown encoding"))
    val basis = OffsetBasis.fromWire(string("offsetBasis")).getOrElse(fail("unknown basis"))
    val table = EntityTable.parseCanonical(string("entityTable"), limits) match {
      case Right(value)  => value
      case Left(refusal) => fail(refusal.toString)
    }
    val doctype = optionalString("doctypeName").map(name =>
      DoctypeIdentifiers(name, optionalString("doctypePublicId"), optionalString("doctypeSystemId"))
    )
    val ranges = fields.get("ranges") match {
      case Some(WireValue.WArray(items)) =>
        items.map {
          case WireValue.WArray(
                Vector(WireValue.WNumber(start), WireValue.WNumber(length))
              ) =>
            RecordRange(start.toLong, length.toLong)
          case other => fail("range is " + other)
        }
      case other => fail("ranges is " + other)
    }
    val bom = fields.get("bomPresent") match {
      case Some(WireValue.WBool(value)) => value
      case other                        => fail("bomPresent is " + other)
    }
    FramingPlan(
      DocumentHeader(
        encoding,
        optionalString("declaredEncoding"),
        bom,
        optionalString("rootName"),
        unhex(string("rootKey")),
        long("rootOffset"),
        doctype
      ),
      table,
      basis,
      long("totalBytes"),
      long("recordCount"),
      long("oversizeRecordCount"),
      ranges
    )
  }
}

/** Input format of J01. Key: the record's offset, on the plan's offset basis. Value: a
  * [[FramedRecord]], which never leaves the task, so it needs no serialization.
  *
  * `getSplits` runs `FramingPlanner` once. Its first call scans the whole input and stores the plan
  * in the job's configuration. The driver makes that call itself, before submission, so a framing
  * failure stops the run before a job exists. Job submission's own call finds the plan and does not
  * scan again. A refusal surfaces as [[PlanningRefused]].
  *
  * Physical splits are the plan's ranges, so each starts at a proven record boundary and no reader
  * synchronizes. A compressed input has one range, whose `FileSplit` holds decompressed offsets.
  */
class DblpRecordInputFormat extends InputFormat[LongWritable, FramedRecord] {

  private def scan(conf: Configuration): FramingPlan = {
    val path = new Path(JobKeys.string(conf, JobKeys.InputPath))
    val fs = path.getFileSystem(conf)
    val framing = JobKeys.framingLimits(conf)
    val entities = JobKeys.entityLimits(conf)
    def refused(refusal: RunRefusal): Nothing = throw new PlanningRefused(refusal)
    val declarations = Option(conf.get(JobKeys.DeclarationsPath)).map { location =>
      val file = new Path(location)
      val stream = file.getFileSystem(conf).open(file)
      try EntityTable.readDeclarations(stream, entities).fold(r => refused(r), identity)
      finally stream.close()
    }
    val raw: InputStream = fs.open(path)
    try {
      val plan = DblpInput
        .open(path.getName, raw)
        .flatMap(input =>
          FramingPlanner.plan(
            input,
            framing,
            entities,
            JobKeys.long(conf, JobKeys.SplitBytes),
            declarations
          )
        )
      plan.fold(r => refused(r), identity)
    } finally raw.close()
  }

  /** The plan of this job, scanning for it only if no call has yet. */
  private def planOf(context: JobContext): FramingPlan = {
    val conf = context.getConfiguration
    Option(conf.get(JobKeys.Plan)) match {
      case Some(stored) => FramingPlanCodec.decode(stored, JobKeys.entityLimits(conf))
      case None         =>
        val plan = scan(conf)
        conf.set(JobKeys.Plan, FramingPlanCodec.encode(plan))
        plan
    }
  }

  override def getSplits(context: JobContext): java.util.List[InputSplit] = {
    val path = new Path(JobKeys.string(context.getConfiguration, JobKeys.InputPath))
    planOf(context).ranges
      .map(range => new FileSplit(path, range.start, range.length, Array.empty[String]): InputSplit)
      .asJava
  }

  override def createRecordReader(
      split: InputSplit,
      context: TaskAttemptContext
  ): RecordReader[LongWritable, FramedRecord] = new DblpRecordReader
}

object DblpRecordInputFormat {

  /** The plan stored by the first `getSplits`, for the driver. */
  def storedPlan(conf: Configuration): FramingPlan =
    FramingPlanCodec.decode(JobKeys.string(conf, JobKeys.Plan), JobKeys.entityLimits(conf))
}

/** Yields the framed records of one proven range. A plain input seeks to the range's start. A
  * compressed input cannot seek, so it reads from the stream's start and discards up to the range.
  * A refusal here means the input changed after planning. It fails the task through a signal, which
  * the driver reports as a typed result.
  */
final class DblpRecordReader extends RecordReader[LongWritable, FramedRecord] {
  private var raw: org.apache.hadoop.fs.FSDataInputStream = null
  private var reader: FramedRecordReader = null
  private var attemptContext: TaskAttemptContext = null
  private val key = new LongWritable
  private var value: FramedRecord = null
  private var range = RecordRange(0L, 0L)

  override def initialize(split: InputSplit, context: TaskAttemptContext): Unit = {
    attemptContext = context
    val conf = context.getConfiguration
    val fileSplit = split.asInstanceOf[FileSplit]
    val plan = DblpRecordInputFormat.storedPlan(conf)
    val limits = JobKeys.framingLimits(conf)
    val path = fileSplit.getPath
    range = RecordRange(fileSplit.getStart, fileSplit.getLength)
    raw = path.getFileSystem(conf).open(path)
    val input = DblpInput.open(path.getName, raw).fold(r => throw refusal(r), identity)
    val streamOffset =
      if (input.codec.splittable) {
        raw.seek(range.start)
        range.start
      } else 0L
    reader = new FramedRecordReader(
      input.stream,
      streamOffset,
      plan.header,
      range,
      limits,
      input.streamByteLimit(limits)
    )
  }

  private def refusal(found: RunRefusal): RuntimeException =
    TaskSignal.raise(
      attemptContext.getConfiguration,
      attemptContext.getTaskAttemptID.toString,
      TaskSignal(
        TaskSignal.ReaderRefusal,
        found.code + " at offset " + found.offset + ": " + found.detail
      )
    )

  override def nextKeyValue(): Boolean =
    reader.next() match {
      case Left(found)        => throw refusal(found)
      case Right(None)        => false
      case Right(Some(frame)) =>
        key.set(frame.offset)
        value = frame
        true
    }

  override def getCurrentKey: LongWritable = key
  override def getCurrentValue: FramedRecord = value

  override def getProgress: Float =
    if (range.length <= 0L || value == null) 0f
    else Math.min(1f, (value.offset - range.start).toFloat / range.length.toFloat)

  override def close(): Unit = if (raw != null) raw.close()
}

/** Lines of published files. It differs from `TextInputFormat` in one way: a predecessor with no
  * published file for this input gives no splits, rather than the error for a missing input path.
  */
class PublishedLinesInputFormat extends TextInputFormat {
  override protected def listStatus(
      context: JobContext
  ): java.util.List[org.apache.hadoop.fs.FileStatus] =
    if (org.apache.hadoop.mapreduce.lib.input.FileInputFormat.getInputPaths(context).isEmpty)
      java.util.Collections.emptyList()
    else super.listStatus(context)
}
