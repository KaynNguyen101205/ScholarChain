package scholarchain.hadoop

import java.nio.charset.StandardCharsets

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.{FileSystem, Path as HadoopPath}
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat
import org.apache.hadoop.mapreduce.{Job, TaskCounter}
import scholarchain.domain.RunIdAllocator

/** The arguments of [[YarnDblpExtractRunner]]. `--input` and `--output` are Hadoop path URIs
  * (`s3://...`) or absolute local paths. `--output` must not exist. `--framework` is `yarn` by
  * default. `local` exists only so a test can run the same code without a cluster, and it needs
  * `--scratch`, a local directory for Hadoop's scratch files.
  */
final case class YarnExtractArguments(
    input: String,
    output: String,
    demoRunId: String,
    framework: String,
    reducers: Int,
    splitBytes: Long,
    scratch: Option[String]
)

object YarnExtractArguments {
  private val DemoRunIdPattern = "[A-Za-z0-9._-]{8,64}".r
  private val Known = Set(
    "--input",
    "--output",
    "--demo-run-id",
    "--framework",
    "--reducers",
    "--split-bytes",
    "--scratch"
  )

  private def pairs(
      rest: List[String],
      found: Map[String, String]
  ): Either[String, Map[String, String]] =
    rest match {
      case Nil                                             => Right(found)
      case key :: _ if !Known.contains(key)                => Left("unknown argument " + key)
      case key :: _ if found.contains(key)                 => Left("repeated argument " + key)
      case key :: value :: tail if !value.startsWith("--") =>
        pairs(tail, found + (key -> value))
      case key :: _ => Left("argument " + key + " has no value")
    }

  private def required(found: Map[String, String], key: String): Either[String, String] =
    found.get(key).filter(_.nonEmpty).toRight("missing required argument " + key)

  def parse(args: Seq[String]): Either[String, YarnExtractArguments] =
    for {
      found <- pairs(args.toList, Map.empty)
      input <- required(found, "--input")
      output <- required(found, "--output")
      demo <- required(found, "--demo-run-id")
      _ <- Either.cond(
        DemoRunIdPattern.matches(demo),
        (),
        "--demo-run-id must be 8 to 64 characters of letters, digits, '.', '_' or '-'"
      )
      framework = found.getOrElse("--framework", "yarn")
      _ <- Either.cond(
        framework == "yarn" || framework == "local",
        (),
        "--framework must be yarn or local"
      )
      reducers <- found
        .get("--reducers")
        .fold[Either[String, Int]](Right(2))(value =>
          value.toIntOption.filter(n => n >= 1 && n <= 64).toRight("--reducers must be 1 to 64")
        )
      split <- found
        .get("--split-bytes")
        .fold[Either[String, Long]](Right(1L << 30))(value =>
          value.toLongOption.filter(_ >= 1024L).toRight("--split-bytes must be at least 1024")
        )
      _ <- Either.cond(input != output, (), "--input and --output must differ")
      _ <- Either.cond(
        framework == "local" || !found.contains("--scratch"),
        (),
        "--scratch applies to --framework local only"
      )
      _ <- Either.cond(
        framework == "yarn" || found.contains("--scratch"),
        (),
        "--framework local needs --scratch"
      )
    } yield YarnExtractArguments(
      input,
      output,
      demo,
      framework,
      reducers,
      split,
      found.get("--scratch")
    )
}

/** What one run observed. `outputLines` maps each J01 named output directory to its line count. */
final case class YarnExtractResult(
    success: Boolean,
    applicationId: String,
    mapInputRecords: Long,
    reduceOutputRecords: Long,
    input: Long,
    accepted: Long,
    rejected: Long,
    outputLines: Map[String, Long]
)

/** Runs J01 (`DblpExtractJob`) once as a real MapReduce job. With `--framework yarn` it submits to
  * the cluster that the Hadoop configuration on the classpath names (on EMR, YARN), reading and
  * writing `s3://` paths. It is a separate demonstration, not part of the Local runners. It writes
  * no completion record and no gate file, so nothing downstream (J02 and later) can take its output
  * as a published run. Validation limits are the production ones.
  *
  * Exit status is 2 for refused arguments, and 1 when the output exists or the job fails.
  */
object YarnDblpExtractRunner {

  private val Snapshot = "yarn-demo"

  private def toPath(location: String): HadoopPath =
    if (location.contains("://")) new HadoopPath(location)
    else new HadoopPath(java.nio.file.Paths.get(location).toAbsolutePath.normalize.toUri)

  private def configuration(args: YarnExtractArguments): Configuration =
    if (args.framework == "local")
      LocalJobConfig.forRun(java.nio.file.Paths.get(args.scratch.get).toAbsolutePath.normalize)
    else {
      val conf = new Configuration()
      conf.set("mapreduce.framework.name", "yarn")
      conf
    }

  /** The driver's J01 setup, with a plain or local configuration in place of
    * `LocalJobConfig.forRun`, and no declarations file.
    */
  private def extractJob(args: YarnExtractArguments, output: HadoopPath): Job = {
    val job = Job.getInstance(configuration(args), "scholarchain-j01-" + args.demoRunId)
    job.setJarByClass(classOf[DblpExtractMapper])
    LocalJobConfig.applyCommon(job, args.reducers)
    FileOutputFormat.setOutputPath(job, output)
    val conf = job.getConfiguration
    val bounds = PipelineBounds.design
    conf.set(JobKeys.Snapshot, Snapshot)
    conf.set(JobKeys.RunIdKey, new RunIdAllocator().allocate().value)
    conf.set(
      JobKeys.SignalsDir,
      new HadoopPath(output.getParent, output.getName + "-signals").toString
    )
    job.setInputFormatClass(classOf[DblpRecordInputFormat])
    job.setMapperClass(classOf[DblpExtractMapper])
    job.setReducerClass(classOf[DblpExtractReducer])
    conf.set(JobKeys.InputPath, toPath(args.input).toString)
    conf.setLong(JobKeys.SplitBytes, args.splitBytes)
    conf.setInt(JobKeys.MaxGroupValues, bounds.maxGroupValues)
    JobKeys.setLimits(conf, bounds.framing, bounds.entities, bounds.records)
    LocalJobConfig.addNamedOutputs(job, ExtractOutputs.All)
    job
  }

  private def countLines(fs: FileSystem, directory: HadoopPath): Long =
    if (!fs.exists(directory)) 0L
    else
      fs.listStatus(directory)
        .filter(status => status.isFile && status.getPath.getName.startsWith("part-"))
        .map { status =>
          val in = fs.open(status.getPath)
          try
            new String(in.readAllBytes(), StandardCharsets.UTF_8)
              .split("\n")
              .count(_.nonEmpty)
              .toLong
          finally in.close()
        }
        .sum

  /** Runs the job. A job failure is a result with `success` false. An output that exists throws
    * `IllegalArgumentException` before anything is submitted.
    */
  def run(args: YarnExtractArguments): YarnExtractResult = {
    val output = toPath(args.output)
    val job = extractJob(args, output)
    val fs = output.getFileSystem(job.getConfiguration)
    if (fs.exists(output)) throw new IllegalArgumentException("output already exists: " + output)
    val ok = job.waitForCompletion(true)
    val counters = job.getCounters
    def task(name: TaskCounter): Long = counters.findCounter(name).getValue
    def named(name: CounterName): Long = counters.findCounter(name.group, name.name).getValue
    val lines =
      if (ok)
        ExtractOutputs.All
          .map(o => o.directory -> countLines(fs, new HadoopPath(output, o.directory)))
          .toMap
      else Map.empty[String, Long]
    YarnExtractResult(
      success = ok,
      applicationId = job.getJobID.toString.replaceFirst("^job_", "application_"),
      mapInputRecords = task(TaskCounter.MAP_INPUT_RECORDS),
      reduceOutputRecords = task(TaskCounter.REDUCE_OUTPUT_RECORDS),
      input = named(DblpCounters.Input),
      accepted = named(DblpCounters.Accepted),
      rejected = named(DblpCounters.Rejected),
      outputLines = lines
    )
  }

  def report(args: YarnExtractArguments, result: YarnExtractResult): Seq[String] =
    Seq(
      "demoRunId=" + args.demoRunId,
      "framework=" + args.framework,
      "applicationId=" + result.applicationId,
      "success=" + result.success,
      "MAP_INPUT_RECORDS=" + result.mapInputRecords,
      "REDUCE_OUTPUT_RECORDS=" + result.reduceOutputRecords,
      "INPUT=" + result.input,
      "ACCEPTED=" + result.accepted,
      "REJECTED=" + result.rejected
    ) ++ result.outputLines.toSeq.sortBy(_._1).map { case (name, count) =>
      "output." + name + ".lines=" + count
    }

  def main(argv: Array[String]): Unit =
    YarnExtractArguments.parse(argv.toSeq) match {
      case Left(message) =>
        System.err.println("refused: " + message)
        sys.exit(2)
      case Right(args) =>
        val result =
          try run(args)
          catch {
            case e: Exception =>
              System.err.println("failed: " + e)
              sys.exit(1)
          }
        report(args, result).foreach(println)
        if (!result.success) sys.exit(1)
    }
}
