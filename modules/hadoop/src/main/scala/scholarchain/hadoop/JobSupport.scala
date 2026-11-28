package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.{Arrays, Comparator, TreeMap}

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.{FileSystem, Path}
import org.apache.hadoop.io.compress.DefaultCodec
import org.apache.hadoop.io.{NullWritable, Text}
import org.apache.hadoop.mapreduce.lib.output.{LazyOutputFormat, MultipleOutputs, TextOutputFormat}
import org.apache.hadoop.mapreduce.{Job, Partitioner}

import scholarchain.domain.{Enc, RunId, WireJson, WireValue}

// What the three jobs share. Each job's contract is in modules/hadoop/JOBS.md.

/** Job names. Each is also the `producer` of its records and the name of its directory. */
object JobNames {
  val Extract = "DblpExtractJob"
  val Team = "PublicationTeamJob"
  val Pairs = "CoauthorPairExpansionJob"
}

/** Configuration keys of the jobs. Values reach a task only through these. */
object JobKeys {
  private val Prefix = "scholarchain.dblp."
  val InputPath: String = Prefix + "input.path"
  val SplitBytes: String = Prefix + "split.bytes"
  val DeclarationsPath: String = Prefix + "declarations.path"
  val Plan: String = Prefix + "plan.b64"
  val Snapshot: String = Prefix + "snapshot"
  val RunIdKey: String = Prefix + "run.id"
  val SignalsDir: String = Prefix + "signals.dir"
  val MaxGroupValues: String = Prefix + "max.group.values"
  val TeamReportThreshold: String = Prefix + "team.report.threshold"
  val MaxPairsPerTask: String = Prefix + "max.pairs.per.task"
  val MaxDecompressedBytes: String = Prefix + "max.decompressed.bytes"
  val MaxRecordBytes: String = Prefix + "max.record.bytes"
  val MaxResyncBytes: String = Prefix + "max.resync.bytes"
  val MaxPrologBytes: String = Prefix + "max.prolog.bytes"
  val MaxXmlDepth: String = Prefix + "max.xml.depth"
  val MaxEntityCount: String = Prefix + "max.entity.count"
  val MaxEntityValueCodePoints: String = Prefix + "max.entity.value.code.points"
  val MaxEntityTableBytes: String = Prefix + "max.entity.table.bytes"
  val MaxEntityRefsPerRecord: String = Prefix + "max.entity.refs.per.record"
  val MaxRejectExcerptBytes: String = Prefix + "max.reject.excerpt.bytes"

  private def required(conf: Configuration, key: String): String =
    Option(conf.get(key)).getOrElse(throw new IllegalStateException("missing job setting " + key))

  def string(conf: Configuration, key: String): String = required(conf, key)
  def long(conf: Configuration, key: String): Long = required(conf, key).toLong
  def int(conf: Configuration, key: String): Int = required(conf, key).toInt

  def runId(conf: Configuration): RunId =
    RunId.parse(required(conf, RunIdKey)) match {
      case Right(id)    => id
      case Left(errors) => throw new IllegalStateException(errors.mkString("; "))
    }

  def setLimits(
      conf: Configuration,
      framing: FramingLimits,
      entities: EntityLimits,
      records: RecordLimits
  ): Unit = {
    conf.setLong(MaxDecompressedBytes, framing.maxDecompressedBytes)
    conf.setInt(MaxRecordBytes, framing.maxRecordBytes)
    conf.setLong(MaxResyncBytes, framing.maxResyncBytes)
    conf.setInt(MaxPrologBytes, framing.maxPrologBytes)
    conf.setInt(MaxXmlDepth, framing.maxXmlDepth)
    conf.setInt(MaxEntityCount, entities.maxEntityCount)
    conf.setInt(MaxEntityValueCodePoints, entities.maxEntityValueCodePoints)
    conf.setInt(MaxEntityTableBytes, entities.maxEntityTableBytes)
    conf.setInt(MaxEntityRefsPerRecord, records.maxEntityRefsPerRecord)
    conf.setInt(MaxRejectExcerptBytes, records.maxRejectExcerptBytes)
  }

  def framingLimits(conf: Configuration): FramingLimits =
    FramingLimits(
      long(conf, MaxDecompressedBytes),
      int(conf, MaxRecordBytes),
      long(conf, MaxResyncBytes),
      int(conf, MaxPrologBytes),
      int(conf, MaxXmlDepth)
    )

  def entityLimits(conf: Configuration): EntityLimits =
    EntityLimits(
      int(conf, MaxEntityCount),
      int(conf, MaxEntityValueCodePoints),
      int(conf, MaxEntityTableBytes)
    )

  def recordLimits(conf: Configuration): RecordLimits =
    RecordLimits(int(conf, MaxEntityRefsPerRecord), int(conf, MaxRejectExcerptBytes))
}

/** The settings every job of a local run uses. Every Hadoop scratch path lies under `runDir`, so a
  * job leaves nothing in the shared temporary directory.
  */
object LocalJobConfig {
  val ScratchDirName = "hadoop-tmp"

  /** System property that selects the MapReduce framework of a run: `local` (the default) or
    * `yarn`.
    */
  val FrameworkProperty = "scholarchain.hadoop.framework"

  /** System property naming the directory that holds `yarn-site.xml` and `mapred-site.xml` of the
    * cluster (default `/etc/hadoop/conf`). Only read when the framework is `yarn`.
    */
  val ClusterConfDirProperty = "scholarchain.hadoop.cluster.conf.dir"

  /** Environment variable with the same meaning. The runners start their work in a child JVM that
    * inherits the environment but not `-D` options, so a chain script selects the framework through
    * this variable. The name deliberately does NOT start with `SCHOLARCHAIN_`: the configuration
    * loader refuses every `SCHOLARCHAIN_` variable it does not document (run 20, stage `cand`).
    */
  val FrameworkEnv = "SC_HADOOP_FRAMEWORK"

  /** `yarn` only when the property or the variable says exactly `yarn`; any other value, or none,
    * keeps the local runner.
    */
  def yarnRequested: Boolean =
    Option(System.getProperty(FrameworkProperty)).contains("yarn") || Option(
      System.getenv(FrameworkEnv)
    ).contains("yarn")

  /** The `hdfs://<name node>` URI (no trailing slash) when `<dir>/core-site.xml` names an HDFS
    * default file system, otherwise `None` (the caller keeps the local default file system and a
    * staging directory under the run directory).
    */
  private[hadoop] def clusterHdfs(dir: String): Option[String] = {
    val f = java.nio.file.Paths.get(dir, "core-site.xml")
    if (!java.nio.file.Files.isRegularFile(f)) None
    else {
      val probe = new Configuration(false)
      probe.addResource(new org.apache.hadoop.fs.Path(f.toUri))
      Option(probe.get("fs.defaultFS"))
        .map(_.trim.stripSuffix("/"))
        .filter(u => u.startsWith("hdfs://") && u.length > "hdfs://".length)
    }
  }

  def forRun(runDir: java.nio.file.Path): Configuration = {
    val scratch = runDir.resolve(ScratchDirName)
    val conf = new Configuration()
    if (yarnRequested) {
      // The ResourceManager address and the container settings come from the cluster's own files. core-site.xml
      // is not read, so the default file system stays the local one that the run directory lives on.
      val dir = Option(System.getProperty(ClusterConfDirProperty)).getOrElse("/etc/hadoop/conf")
      Seq("yarn-site.xml", "mapred-site.xml").foreach { name =>
        val f = java.nio.file.Paths.get(dir, name)
        if (java.nio.file.Files.isRegularFile(f))
          conf.addResource(new org.apache.hadoop.fs.Path(f.toUri))
      }
      conf.set("mapreduce.framework.name", "yarn")
      // The job's staging area (job.xml, split meta info, jar) is read by the NodeManager localizer, which is another
      // user than the submitter. On the node's local disk it is private to the submitter (run 12 and 15:
      // "job.splitmetainfo does not exist"), so it goes to the cluster's HDFS when core-site.xml names one. The URI of
      // that HDFS is also the default file system: the YARN client checks every staging path against it (a local default
      // with an HDFS staging path fails with "Wrong FS"). Every data path of the runners is a fully qualified file: URI,
      // so job inputs and outputs stay on the local disk.
      val hdfs = clusterHdfs(dir)
      conf.set("fs.defaultFS", hdfs.getOrElse("file:///"))
      conf.set(
        "yarn.app.mapreduce.am.staging-dir",
        hdfs.map(_ + "/tmp/hadoop-yarn/staging").getOrElse(scratch.resolve("yarn-staging").toString)
      )
      // The local runner never retries; a YARN task or application master would. A bound or integrity refusal must end the job.
      conf.setInt("mapreduce.map.maxattempts", 1)
      conf.setInt("mapreduce.reduce.maxattempts", 1)
      conf.setInt("mapreduce.am.max-attempts", 1)
      conf.setBoolean("mapreduce.job.ubertask.enable", false)
      // Containers write into run directories on the local disk that the submitter created: open the mode mask.
      conf.set("fs.permissions.umask-mode", "000")
    } else {
      conf.set("mapreduce.framework.name", "local")
    }
    if (!yarnRequested) conf.set("fs.defaultFS", "file:///")
    conf.set("hadoop.tmp.dir", scratch.toString)
    conf.set("mapreduce.cluster.local.dir", scratch.resolve("local").toString)
    conf.set("mapreduce.jobtracker.staging.root.dir", scratch.resolve("staging").toString)
    conf.set("mapreduce.cluster.temp.dir", scratch.resolve("cluster-temp").toString)
    conf.setInt("mapreduce.local.map.tasks.maximum", 1)
    conf.setInt("mapreduce.local.reduce.tasks.maximum", 2)
    conf.setInt("mapreduce.task.io.sort.mb", 16)
    conf
  }

  /** Map output compression with `DefaultCodec`, uncompressed final output, and no speculation. No
    * job sets a combiner: repeats must reach a reducer to be counted.
    */
  def applyCommon(job: Job, reducers: Int): Unit = {
    val conf = job.getConfiguration
    conf.setBoolean("mapreduce.map.output.compress", true)
    conf.setClass(
      "mapreduce.map.output.compress.codec",
      classOf[DefaultCodec],
      classOf[org.apache.hadoop.io.compress.CompressionCodec]
    )
    conf.setBoolean("mapreduce.output.fileoutputformat.compress", false)
    conf.setBoolean("mapreduce.map.speculative", false)
    conf.setBoolean("mapreduce.reduce.speculative", false)
    // Ships the assembly jar to the containers when the framework is yarn; harmless for the local runner.
    job.setJarByClass(classOf[StableKeyPartitioner])
    job.setNumReduceTasks(reducers)
    job.setMapOutputKeyClass(classOf[Text])
    job.setMapOutputValueClass(classOf[Text])
    job.setOutputKeyClass(classOf[NullWritable])
    job.setOutputValueClass(classOf[Text])
    job.setPartitionerClass(classOf[StableKeyPartitioner])
    LazyOutputFormat.setOutputFormatClass(
      job,
      classOf[TextOutputFormat[NullWritable, Text]]
    )
  }

  def addNamedOutputs(job: Job, outputs: Vector[NamedOutput]): Unit =
    outputs.foreach { output =>
      MultipleOutputs.addNamedOutput(
        job,
        output.hadoopName,
        classOf[TextOutputFormat[NullWritable, Text]],
        classOf[NullWritable],
        classOf[Text]
      )
    }
}

/** One named output. `directory` is where its part files lie under the job's output. `hadoopName`
  * is the same name with only letters and digits, which is all `MultipleOutputs` accepts.
  */
final case class NamedOutput(directory: String) {
  val hadoopName: String = directory.filter(_.isLetterOrDigit)

  def write(outputs: MultipleOutputs[NullWritable, Text], line: Text): Unit =
    outputs.write(hadoopName, NullWritable.get, line, directory + "/part")

  def write(outputs: MultipleOutputs[NullWritable, Text], line: String): Unit =
    write(outputs, new Text(line))
}

/** Partition from the first 8 bytes of SHA-256 of the partition key, so a file's content depends on
  * the reducer count and on nothing else. Hash partitioning on a JVM hash is not used: it is not a
  * documented, stable function of the key. Subclasses choose the part of the key that counts.
  */
class StableKeyPartitioner extends Partitioner[Text, Text] {
  private val digest = MessageDigest.getInstance("SHA-256")

  /** The length of the key's prefix to partition on. The default is the whole key. */
  protected def partitionLength(key: Text): Int = key.getLength

  override def getPartition(key: Text, value: Text, numPartitions: Int): Int = {
    digest.reset()
    digest.update(key.getBytes, 0, partitionLength(key))
    val hash = digest.digest()
    var prefix = 0L
    var i = 0
    while (i < 8) {
      prefix = (prefix << 8) | (hash(i) & 0xffL)
      i += 1
    }
    java.lang.Long.remainderUnsigned(prefix, numPartitions.toLong).toInt
  }
}

/** The distinct values of one reducer group, sorted by unsigned UTF-8 bytes, each with its count.
  * Repeats hold no memory, so the buffer is bounded by `maxGroupValues` distinct values whatever
  * the group's size. A venue used by a million works holds one value here.
  */
final class SortedGroupValues(maxDistinct: Int) {
  private val values =
    new TreeMap[Array[Byte], java.lang.Long](new Comparator[Array[Byte]] {
      def compare(a: Array[Byte], b: Array[Byte]): Int = Arrays.compareUnsigned(a, b)
    })
  private var total = 0L

  /** Adds one value. False when it would pass the bound, and nothing is then buffered. */
  def add(value: Text): Boolean = {
    val bytes = Arrays.copyOf(value.getBytes, value.getLength)
    total += 1L
    val count = values.get(bytes)
    if (count != null) {
      values.put(bytes, count + 1L)
      true
    } else if (values.size >= maxDistinct) false
    else {
      values.put(bytes, 1L)
      true
    }
  }

  def totalValues: Long = total
  def distinctValues: Int = values.size

  /** The distinct values in order, each with how many times it occurred. */
  def sorted: Vector[(String, Long)] = {
    val out = Vector.newBuilder[(String, Long)]
    values.forEach((bytes, count) =>
      out += ((new String(bytes, StandardCharsets.UTF_8), count.longValue))
    )
    out.result()
  }
}

/** A run limit found inside a task. */
enum BoundKind(val wire: String) {
  case GroupValues extends BoundKind("MAX_GROUP_VALUES")
  case PairsPerTask extends BoundKind("MAX_PAIRS_PER_TASK")
}

/** What a task must report to the driver. In local mode a failed task's message and counters do not
  * reliably reach the client, so a task writes one small file to the job's signals directory before
  * it fails. That directory is outside the job's output, so it can never be published.
  *
  * @param kind
  *   a `BoundKind` wire value, or `READER_REFUSAL`.
  * @param detail
  *   the offending work, size or refusal. It holds no input text beyond an identifier.
  */
final case class TaskSignal(kind: String, detail: String)

object TaskSignal {
  val ReaderRefusal = "READER_REFUSAL"

  private def render(signal: TaskSignal): String =
    WireJson.render(
      Enc.obj("kind" -> Enc.str(signal.kind), "detail" -> Enc.str(signal.detail))
    )

  private def field(fields: Vector[(String, WireValue)], name: String): Option[String] =
    fields.collectFirst { case (`name`, WireValue.WString(value)) => value }

  /** Writes a signal and returns the exception that fails the task. */
  def raise(conf: Configuration, attempt: String, signal: TaskSignal): RuntimeException = {
    val path = new Path(JobKeys.string(conf, JobKeys.SignalsDir), signal.kind + "-" + attempt)
    val stream = path.getFileSystem(conf).create(path, true)
    try stream.write(render(signal).getBytes(StandardCharsets.UTF_8))
    finally stream.close()
    new IllegalStateException(signal.kind + ": " + signal.detail)
  }

  /** Every signal in a signals directory, sorted by file name. */
  def read(conf: Configuration, directory: Path): Vector[TaskSignal] = {
    val fs: FileSystem = directory.getFileSystem(conf)
    if (!fs.exists(directory)) Vector.empty
    else
      fs.listStatus(directory)
        .toVector
        .filter(status => !status.getPath.getName.startsWith("."))
        .sortBy(_.getPath.getName)
        .flatMap { status =>
          val stream = fs.open(status.getPath)
          val text =
            try new String(stream.readAllBytes(), StandardCharsets.UTF_8)
            finally stream.close()
          WireJson.parse(text).toOption.collect { case WireValue.WObject(fields) =>
            TaskSignal(field(fields, "kind").getOrElse(""), field(fields, "detail").getOrElse(""))
          }
        }
  }
}

/** Applies a [[CounterTally]] to a task's Hadoop counters. */
object TaskCounters {
  def apply(
      tally: CounterTally,
      counter: CounterName => org.apache.hadoop.mapreduce.Counter
  ): Unit =
    tally.values.foreach { case (name, amount) => counter(name).increment(amount) }
}
