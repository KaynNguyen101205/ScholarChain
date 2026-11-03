package scholarchain.hadoop.spike

import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path, Paths}

import scala.annotation.tailrec
import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*
import scala.util.Using

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.{Path => HadoopPath}
import org.apache.hadoop.io.{IntWritable, LongWritable, Text}
import org.apache.hadoop.mapreduce.lib.input.{FileInputFormat, TextInputFormat}
import org.apache.hadoop.mapreduce.lib.output.{FileOutputFormat, TextOutputFormat}
import org.apache.hadoop.mapreduce.{Job, JobStatus, Mapper}

// A tiny LocalJobRunner execution spike, kept on the Test classpath so it never enters the job jar.
//
// It proves local Hadoop execution only. It does not satisfy the DBLP parser requirement, the
// two-job Phase 4 gate, or EMR compatibility. It reads no dataset. Its fixed word-count output
// carries no provenance columns, and it has no reject format.
//
// Job contract: TextInputFormat, SpikeTokenMapper or a supplied mapper with the same types,
// (Text, IntWritable) map output grouped by Text, SpikeLetterPartitioner, 2 reducers, no combiner,
// SpikeSumReducer, TextOutputFormat. Paths and bounds are enforced in run.

// Everything observed from one submitted job. succeeded is true only for a job in state SUCCEEDED
// that did not time out and whose output is within the bound. failure explains a false value.
// partFiles is empty when the output was refused for its size.
final case class SpikeOutcome(
    jobId: String,
    finalState: String,
    succeeded: Boolean,
    timedOut: Boolean,
    counters: Map[String, Map[String, Long]],
    partFiles: Map[String, Vector[String]],
    successMarker: Boolean,
    outputBytes: Long,
    failure: Option[String]
)

// One compared value. The strings are the printed forms, so a mismatch reads directly.
final case class SpikeCheck(name: String, expected: String, observed: String) {
  def matches: Boolean = expected == observed
}

// Thrown before submission, with nothing written, when a run must not start.
final class SpikeRefused(message: String) extends RuntimeException(message)

final class SpikeVerificationFailed(val mismatches: Vector[SpikeCheck])
    extends RuntimeException(s"verification failed with ${mismatches.size} mismatches")

object LocalJobSpike {

  type MapperClass = Class[? <: Mapper[LongWritable, Text, Text, IntWritable]]

  val DefaultDeadline: FiniteDuration = 120.seconds
  val MaxInputBytes: Long = 4096L
  val MaxOutputBytes: Long = 4096L
  val KillGrace: FiniteDuration = 10.seconds

  val InputLines: Vector[String] = Vector("alpha beta alpha", "omega beta alpha", "zeta")

  val TaskCounterGroup = "org.apache.hadoop.mapreduce.TaskCounter"

  val ExpectedCounters: Vector[(String, String, Long)] = Vector(
    (TaskCounterGroup, "MAP_INPUT_RECORDS", 3L),
    (TaskCounterGroup, "MAP_OUTPUT_RECORDS", 7L),
    (TaskCounterGroup, "REDUCE_INPUT_GROUPS", 4L),
    (TaskCounterGroup, "REDUCE_INPUT_RECORDS", 7L),
    (TaskCounterGroup, "REDUCE_OUTPUT_RECORDS", 4L),
    (SpikeCounters.Group, SpikeCounters.ReduceTasksFinished, 2L)
  )

  val ExpectedPartFiles: Map[String, Vector[String]] = Map(
    "part-r-00000" -> Vector("alpha\t3", "beta\t2"),
    "part-r-00001" -> Vector("omega\t1", "zeta\t1")
  )

  private val PollInterval = 100.millis

  // The only directory a work directory may lie under. It comes from where this class was loaded,
  // so the JVM's working directory has no effect.
  lazy val targetRoot: Path = {
    val location = classOf[SpikeTokenMapper].getProtectionDomain.getCodeSource.getLocation
    targetRootFrom(Paths.get(location.toURI))
      .getOrElse(throw new SpikeRefused(s"no build root above the class location $location"))
  }

  // Walks up to the checkout's build root. The class location alone cannot name the target
  // directory: tests load from modules/hadoop/target, but sbt's runMain loads from a jar copied to
  // <build root>/target/bg-jobs, so both are accepted and only the build root is trusted.
  def targetRootFrom(classLocation: Path): Option[Path] =
    Iterator
      .iterate(classLocation)(_.getParent)
      .takeWhile(_ != null)
      .find { directory =>
        Files.isRegularFile(directory.resolve("build.sbt")) &&
        Files.isDirectory(directory.resolve("modules").resolve("hadoop").resolve("src"))
      }
      .map(_.resolve("modules").resolve("hadoop").resolve("target"))

  def outputDir(workDir: Path): Path = workDir.resolve("output")

  // Runs one real job and returns what it observed. Refusals throw SpikeRefused before anything is
  // written. A failed, killed or timed-out job is a failing outcome. Any other exception, such as a
  // failed submission, propagates.
  def run(
      workDir: Path,
      inputLines: Seq[String],
      mapperClass: MapperClass,
      deadline: FiniteDuration
  ): SpikeOutcome = {
    if (deadline <= Duration.Zero) throw new SpikeRefused(s"deadline $deadline is not positive")
    val input = inputLines.map(_ + "\n").mkString.getBytes(StandardCharsets.UTF_8)
    if (input.length > MaxInputBytes)
      throw new SpikeRefused(s"input is ${input.length} bytes, above the $MaxInputBytes byte bound")
    val root = checkedWorkDir(workDir)

    val inputDir = root.resolve("input")
    val output = outputDir(root)
    Files.createDirectories(inputDir)
    Files.write(inputDir.resolve("input.txt"), input)

    val job = Job.getInstance(configuration(root), "scholarchain-local-job-spike")
    try {
      job.setInputFormatClass(classOf[TextInputFormat])
      job.setMapperClass(mapperClass)
      job.setMapOutputKeyClass(classOf[Text])
      job.setMapOutputValueClass(classOf[IntWritable])
      job.setPartitionerClass(classOf[SpikeLetterPartitioner])
      job.setReducerClass(classOf[SpikeSumReducer])
      job.setNumReduceTasks(2)
      job.setOutputKeyClass(classOf[Text])
      job.setOutputValueClass(classOf[IntWritable])
      job.setOutputFormatClass(classOf[TextOutputFormat[Text, IntWritable]])
      FileInputFormat.addInputPath(job, new HadoopPath(inputDir.toUri))
      FileOutputFormat.setOutputPath(job, new HadoopPath(output.toUri))

      job.submit()
      val timedOut = !awaitCompletion(job, deadline)
      if (timedOut) {
        job.killJob()
        awaitCompletion(job, KillGrace)
      }
      observe(job, output, timedOut)
    } finally job.close()
  }

  // Every compared value, matching or not. The expected result is fixed by the work order.
  def comparison(outcome: SpikeOutcome): Vector[SpikeCheck] = {
    def lines(values: Vector[String]) = values.mkString(" | ").replace("\t", "<TAB>")
    val counters = ExpectedCounters.map { case (group, name, value) =>
      val observed = outcome.counters.get(group).flatMap(_.get(name))
      SpikeCheck(s"$group $name", value.toString, observed.fold("absent")(_.toString))
    }
    val partFiles = ExpectedPartFiles.toVector.sortBy(_._1).map { case (name, value) =>
      SpikeCheck(name, lines(value), outcome.partFiles.get(name).fold("absent")(lines))
    }
    Vector(
      SpikeCheck("final state", "SUCCEEDED", outcome.finalState),
      SpikeCheck("success flag", "true", outcome.succeeded.toString),
      SpikeCheck("timed-out flag", "false", outcome.timedOut.toString),
      SpikeCheck("_SUCCESS present", "true", outcome.successMarker.toString),
      SpikeCheck(
        "part file names",
        ExpectedPartFiles.keys.toVector.sorted.mkString(", "),
        outcome.partFiles.keys.toVector.sorted.mkString(", ")
      )
    ) ++ counters ++ partFiles
  }

  // Every mismatch between the outcome and the expected result. Empty means verified.
  def verify(outcome: SpikeOutcome): Vector[SpikeCheck] = comparison(outcome).filterNot(_.matches)

  // Runs, prints the full evidence to out, and throws unless the result verifies. The only way this
  // returns is a verified outcome, so a caller's exit status comes from the verified result.
  def runVerified(
      workDir: Path,
      inputLines: Seq[String],
      mapperClass: MapperClass,
      deadline: FiniteDuration,
      out: PrintStream
  ): SpikeOutcome = {
    val outcome = run(workDir, inputLines, mapperClass, deadline)
    val mismatches = verify(outcome)
    print(outcome, out)
    if (mismatches.nonEmpty) throw new SpikeVerificationFailed(mismatches)
    outcome
  }

  // Usage: hadoop/Test/runMain scholarchain.hadoop.spike.LocalJobSpike <absolute fresh directory>
  // Failure leaves as an exception, not sys.exit, because sbt runs this inside its own JVM. sbt and
  // a plain java launcher both turn the exception into a non-zero exit status.
  def main(args: Array[String]): Unit = args match {
    case Array(directory) =>
      val out = System.out
      out.println(s"java.version=${sys.props("java.version")}")
      out.println(s"java.home=${sys.props("java.home")}")
      runVerified(
        Paths.get(directory),
        InputLines,
        classOf[SpikeTokenMapper],
        DefaultDeadline,
        out
      )
      out.flush()
    case _ => throw new SpikeRefused("expected one argument: an absolute fresh work directory")
  }

  // Every check happens before the first write, and nothing here deletes anything.
  private def checkedWorkDir(workDir: Path): Path = {
    if (!workDir.isAbsolute) throw new SpikeRefused(s"work directory $workDir is not absolute")
    val root = workDir.normalize
    if (root == targetRoot || !root.startsWith(targetRoot))
      throw new SpikeRefused(s"work directory $root is not under $targetRoot")

    // The lexical check above cannot see a symbolic link inside the target directory.
    val existing = Iterator
      .iterate(root)(_.getParent)
      .find(Files.exists(_, LinkOption.NOFOLLOW_LINKS))
      .getOrElse(throw new SpikeRefused(s"no existing ancestor of $root"))
    // Without following links, a dangling or looping link is itself the path found. It has no real
    // path, and neither does a path that continues below a file.
    if (!Files.exists(existing))
      throw new SpikeRefused(s"work directory $root cannot be resolved at link $existing")
    if (existing != root && !Files.isDirectory(existing))
      throw new SpikeRefused(s"work directory $root cannot be resolved below file $existing")
    if (!existing.toRealPath().startsWith(targetRoot.toRealPath()))
      throw new SpikeRefused(s"work directory $root resolves outside $targetRoot")

    val output = outputDir(root)
    if (Files.exists(output, LinkOption.NOFOLLOW_LINKS))
      throw new SpikeRefused(s"output path $output already exists")
    if (Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
      if (!Files.isDirectory(root)) throw new SpikeRefused(s"$root is not a directory")
      val occupied = Using.resource(Files.list(root))(_.findAny().isPresent)
      if (occupied) throw new SpikeRefused(s"work directory $root is not empty")
    }
    root
  }

  private def configuration(root: Path): Configuration = {
    val hadoopTmp = root.resolve("hadoop-tmp")
    val conf = new Configuration()
    conf.set("mapreduce.framework.name", "local")
    conf.set("fs.defaultFS", "file:///")
    conf.set("hadoop.tmp.dir", hadoopTmp.toString)
    conf.set("mapreduce.cluster.local.dir", hadoopTmp.resolve("local").toString)
    conf.set("mapreduce.jobtracker.staging.root.dir", hadoopTmp.resolve("staging").toString)
    conf.set("mapreduce.cluster.temp.dir", hadoopTmp.resolve("cluster-temp").toString)
    conf.setInt("mapreduce.local.map.tasks.maximum", 1)
    conf.setInt("mapreduce.local.reduce.tasks.maximum", 2)
    conf.setInt("mapreduce.task.io.sort.mb", 16)
    conf
  }

  // True when the job completed within the limit. This loop is the only wait on a job.
  private def awaitCompletion(job: Job, limit: FiniteDuration): Boolean = {
    val expiry = System.nanoTime + limit.toNanos
    @tailrec def poll(): Boolean =
      if (job.isComplete) true
      else if (System.nanoTime - expiry >= 0) false
      else {
        Thread.sleep(PollInterval.toMillis)
        poll()
      }
    poll()
  }

  private def observe(job: Job, output: Path, timedOut: Boolean): SpikeOutcome = {
    val complete = job.isComplete
    val state = job.getJobState
    val outputBytes = totalBytes(output)
    val withinBound = outputBytes <= MaxOutputBytes

    val failure =
      if (timedOut && !complete) Some(s"timed out, and the kill was not confirmed in $KillGrace")
      else if (timedOut) Some(s"timed out, final state $state")
      else if (state != JobStatus.State.SUCCEEDED) Some(s"job ended in state $state")
      else if (!withinBound) Some(s"output is $outputBytes bytes, above $MaxOutputBytes")
      else None

    SpikeOutcome(
      jobId = job.getJobID.toString,
      finalState = state.name,
      succeeded = failure.isEmpty,
      timedOut = timedOut,
      counters = counters(job),
      partFiles = if (withinBound) readPartFiles(output) else Map.empty,
      successMarker = Files.exists(output.resolve("_SUCCESS")),
      outputBytes = outputBytes,
      failure = failure
    )
  }

  private def counters(job: Job): Map[String, Map[String, Long]] =
    job.getCounters.asScala.map { group =>
      group.getName -> group.asScala.map(c => c.getName -> c.getValue).toMap
    }.toMap

  private def totalBytes(output: Path): Long =
    if (!Files.exists(output)) 0L
    else
      Using.resource(Files.walk(output)) {
        _.iterator.asScala.filter(Files.isRegularFile(_)).map(Files.size(_)).sum
      }

  private def readPartFiles(output: Path): Map[String, Vector[String]] =
    if (!Files.exists(output)) Map.empty
    else
      Using.resource(Files.list(output)) {
        _.iterator.asScala
          .filter(_.getFileName.toString.startsWith("part-"))
          .map { file =>
            val lines = Files.readAllLines(file, StandardCharsets.UTF_8).asScala.toVector
            file.getFileName.toString -> lines
          }
          .toMap
      }

  private def print(outcome: SpikeOutcome, out: PrintStream): Unit = {
    out.println(s"job.id=${outcome.jobId}")
    out.println(s"job.finalState=${outcome.finalState}")
    out.println(s"job.succeeded=${outcome.succeeded}")
    out.println(s"job.timedOut=${outcome.timedOut}")
    out.println(s"job.failure=${outcome.failure.getOrElse("none")}")
    out.println(s"output.bytes=${outcome.outputBytes}")
    out.println(s"output._SUCCESS=${outcome.successMarker}")
    for {
      (group, values) <- outcome.counters.toVector.sortBy(_._1)
      (name, value) <- values.toVector.sortBy(_._1)
    } out.println(s"counter $group $name=$value")
    outcome.partFiles.toVector.sortBy(_._1).foreach { case (name, lines) =>
      out.println(s"part-file $name (${lines.size} lines)")
      lines.foreach(out.println)
    }
    val checks = comparison(outcome)
    checks.foreach { check =>
      val verdict = if (check.matches) "match" else "MISMATCH"
      out.println(
        s"check $verdict ${check.name} expected=${check.expected} observed=${check.observed}"
      )
    }
    out.println(s"verification mismatches=${checks.count(!_.matches)}")
  }
}
