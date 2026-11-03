package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.{Path => HadoopPath}
import org.apache.hadoop.io.{LongWritable, Text}
import org.apache.hadoop.mapreduce.lib.input.{FileInputFormat, TextInputFormat}
import org.apache.hadoop.mapreduce.lib.output.{FileOutputFormat, TextOutputFormat}
import org.apache.hadoop.mapreduce.{Job, JobStatus, Mapper, Partitioner, Reducer}
import org.scalatest.funsuite.AnyFunSuite

import AdversarialHadoopSupport._

// A job that shares nothing with the spike: its own mapper, partitioner, reducer and submission,
// with different key and value types and a different computation.
//
// Input lines are "<color> <reading>". Output is, per color, how many readings there were and the
// largest. Colors with an even name length go to reducer 0 and odd lengths to reducer 1.
//
// Derived by hand from the input below:
//   red:   5, 11, 3  count=3 max=11  length 3, reducer 1
//   blue:  7, 1      count=2 max=7   length 4, reducer 0
//   green: 2         count=1 max=2   length 5, reducer 1
// That gives 6 map input and output records, 3 groups, 6 reduce input and 3 reduce output records.
// part-r-00000 holds blue. part-r-00001 holds green then red, in key order.
object IndependentJob {
  val Input: Vector[String] = Vector("red 5", "blue 7", "red 11", "green 2", "blue 1", "red 3")
  val CounterGroup = "scholarchain.adversarial.hadoop"
  val ReduceTasksDone = "REDUCE_TASKS_DONE"
  val Deadline: Long = 120L * 1000L * 1000L * 1000L
}

class ReadingMapper extends Mapper[LongWritable, Text, Text, LongWritable] {
  override protected def map(
      offset: LongWritable,
      line: Text,
      context: Mapper[LongWritable, Text, Text, LongWritable]#Context
  ): Unit =
    line.toString.split(" ") match {
      case Array(color, reading) =>
        context.write(new Text(color), new LongWritable(reading.toLong))
      case _ => throw new IllegalArgumentException(s"malformed line at offset $offset")
    }
}

class NameLengthParityPartitioner extends Partitioner[Text, LongWritable] {
  override def getPartition(key: Text, value: LongWritable, partitions: Int): Int =
    key.getLength % partitions
}

class CountAndMaxReducer extends Reducer[Text, LongWritable, Text, Text] {
  override protected def reduce(
      key: Text,
      readings: java.lang.Iterable[LongWritable],
      context: Reducer[Text, LongWritable, Text, Text]#Context
  ): Unit = {
    var count = 0L
    var largest = Long.MinValue
    val each = readings.iterator()
    while (each.hasNext) {
      count += 1L
      largest = math.max(largest, each.next().get)
    }
    context.write(key, new Text(s"count=$count max=$largest"))
  }

  override protected def cleanup(
      context: Reducer[Text, LongWritable, Text, Text]#Context
  ): Unit =
    context.getCounter(IndependentJob.CounterGroup, IndependentJob.ReduceTasksDone).increment(1L)
}

class IndependentJobSpec extends AnyFunSuite {

  private def hadoopPath(path: Path): HadoopPath = new HadoopPath(path.toUri)

  // Every location Hadoop would otherwise take from its defaults points below `root`.
  private def localConfiguration(root: Path): Configuration = {
    val configuration = new Configuration()
    configuration.set("mapreduce.framework.name", "local")
    configuration.set("fs.defaultFS", "file:///")
    configuration.set("hadoop.tmp.dir", root.resolve("tmp").toString)
    configuration.set("mapreduce.cluster.local.dir", root.resolve("local").toString)
    configuration.set("mapreduce.jobtracker.staging.root.dir", root.resolve("staging").toString)
    configuration.set("mapreduce.cluster.temp.dir", root.resolve("cluster-temp").toString)
    configuration.setInt("mapreduce.task.io.sort.mb", 8)
    configuration
  }

  // Bounded by a deadline, because waitForCompletion could block this suite without limit.
  private def submitAndWait(job: Job): Unit = {
    job.submit()
    val limit = System.nanoTime + IndependentJob.Deadline
    while (!job.isComplete && System.nanoTime < limit) Thread.sleep(50L)
    if (!job.isComplete) {
      job.killJob()
      fail("the independent job did not finish before its deadline")
    }
  }

  private val root: Path = freshWorkDir("independent-job")
  private def output: Path = root.resolve("output")

  // Names that default Hadoop paths would leave in the shared temporary directories or in the
  // JVM's working directory, recorded before the job.
  private def hadoopNames(directory: String): Set[String] =
    entryNames(Paths.get(directory)).filter(n => n.startsWith("hadoop") || n.startsWith("mapred"))
  private val temporaryDirectories = Vector("/tmp", sys.props("java.io.tmpdir")).distinct
  private def outsideSnapshot: Map[String, Set[String]] =
    temporaryDirectories.map(d => d -> hadoopNames(d)).toMap +
      ("working directory" -> entryNames(Paths.get(sys.props("user.dir"))))

  private lazy val before: Map[String, Set[String]] = outsideSnapshot

  private lazy val finished: Job = {
    before
    Files.createDirectories(root.resolve("input"))
    Files.write(
      root.resolve("input").resolve("readings.txt"),
      IndependentJob.Input.mkString("", "\n", "\n").getBytes(StandardCharsets.UTF_8)
    )

    val job = Job.getInstance(localConfiguration(root), "adversarial-independent-job")
    job.setInputFormatClass(classOf[TextInputFormat])
    job.setMapperClass(classOf[ReadingMapper])
    job.setMapOutputKeyClass(classOf[Text])
    job.setMapOutputValueClass(classOf[LongWritable])
    job.setPartitionerClass(classOf[NameLengthParityPartitioner])
    job.setReducerClass(classOf[CountAndMaxReducer])
    job.setNumReduceTasks(2)
    job.setOutputKeyClass(classOf[Text])
    job.setOutputValueClass(classOf[Text])
    job.setOutputFormatClass(classOf[TextOutputFormat[Text, Text]])
    FileInputFormat.addInputPath(job, hadoopPath(root.resolve("input")))
    FileOutputFormat.setOutputPath(job, hadoopPath(output))
    submitAndWait(job)
    job
  }

  private def taskCounter(name: String): Long =
    finished.getCounters.findCounter(TaskCounterGroup, name).getValue

  test("the job succeeds in the local runner with 2 reduce tasks") {
    assert(finished.isSuccessful)
    assertResult(JobStatus.State.SUCCEEDED)(finished.getJobState)
    assert(finished.getJobID.toString.startsWith("job_local"), finished.getJobID)
    assertResult(2)(finished.getNumReduceTasks)
    assertResult(2L)(
      finished.getCounters
        .findCounter(IndependentJob.CounterGroup, IndependentJob.ReduceTasksDone)
        .getValue
    )
  }

  test("the counters match the hand derivation") {
    assertResult(6L)(taskCounter("MAP_INPUT_RECORDS"))
    assertResult(6L)(taskCounter("MAP_OUTPUT_RECORDS"))
    assertResult(3L)(taskCounter("REDUCE_INPUT_GROUPS"))
    assertResult(6L)(taskCounter("REDUCE_INPUT_RECORDS"))
    assertResult(3L)(taskCounter("REDUCE_OUTPUT_RECORDS"))
  }

  test("the output files match the hand derivation byte for byte") {
    assert(finished.isSuccessful)
    assertResult(Set("_SUCCESS", "part-r-00000", "part-r-00001"))(visibleEntryNames(output))
    assertResult("blue\tcount=2 max=7\n")(fileText(output.resolve("part-r-00000")))
    assertResult("green\tcount=1 max=2\nred\tcount=3 max=11\n")(
      fileText(output.resolve("part-r-00001"))
    )
  }

  test("everything the job wrote is below a fresh directory in modules/hadoop/target") {
    assert(finished.isSuccessful)
    assert(root.toRealPath().startsWith(hadoopTarget.toRealPath()))
    assert(root.getParent.getFileName.toString == "adversarial-hadoop")
    assert(Files.isDirectory(root.resolve("staging")), entryNames(root))
    assert(Files.isDirectory(root.resolve("local")), entryNames(root))
  }

  test("the job left nothing in the shared temporary directories or the working directory") {
    assert(finished.isSuccessful)
    assertResult(before)(outsideSnapshot)
  }
}
