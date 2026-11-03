package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path, Paths, StandardOpenOption}
import java.util.concurrent.atomic.AtomicLong

import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*
import scala.util.Using

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.{FileSystem, Path => HadoopPath}
import org.apache.hadoop.io.{LongWritable, Text}
import org.apache.hadoop.mapreduce.{Mapper, Reducer}

import scholarchain.domain.{RunId, RunIdAllocator}

// Test mappers and reducers, top-level for Hadoop's reflection. Each sleep or hold is finite, so a
// missed kill cannot leak a thread forever.

// Sleeps past any test deadline. The sleep is interruptible, so a kill ends it.
class SlowExtractMapper extends Mapper[LongWritable, FramedRecord, Text, Text] {
  override protected def map(
      offset: LongWritable,
      record: FramedRecord,
      context: Mapper[LongWritable, FramedRecord, Text, Text]#Context
  ): Unit = Thread.sleep(30000L)
}

// As SlowExtractMapper, but it first creates a marker file, so a test can wait until the task runs.
class MarkedSlowExtractMapper extends Mapper[LongWritable, FramedRecord, Text, Text] {
  override protected def map(
      offset: LongWritable,
      record: FramedRecord,
      context: Mapper[LongWritable, FramedRecord, Text, Text]#Context
  ): Unit = {
    Files.write(
      Paths.get(context.getConfiguration.get(MarkedSlowExtractMapper.MarkerKey)),
      Array[Byte](1)
    )
    Thread.sleep(30000L)
  }
}

object MarkedSlowExtractMapper {
  val MarkerKey = "scholarchain.test.started"
}

class ThrowingExtractMapper extends Mapper[LongWritable, FramedRecord, Text, Text] {
  override protected def map(
      offset: LongWritable,
      record: FramedRecord,
      context: Mapper[LongWritable, FramedRecord, Text, Text]#Context
  ): Unit = throw new IllegalStateException("mapper failure on purpose")
}

// Ignores interrupts for a bounded time and appends a byte to a heartbeat file, so another thread
// or process can see whether it is still running after its job reported complete.
class StubbornExtractMapper extends Mapper[LongWritable, FramedRecord, Text, Text] {
  override protected def map(
      offset: LongWritable,
      record: FramedRecord,
      context: Mapper[LongWritable, FramedRecord, Text, Text]#Context
  ): Unit = {
    val heartbeat = Paths.get(context.getConfiguration.get(StubbornExtractMapper.HeartbeatKey))
    val expiry = System.nanoTime + 25.seconds.toNanos
    while (System.nanoTime - expiry < 0L) {
      Files.write(
        heartbeat,
        Array[Byte](1),
        StandardOpenOption.CREATE,
        StandardOpenOption.APPEND
      )
      try Thread.sleep(50L)
      catch { case _: InterruptedException => () }
    }
  }
}

object StubbornExtractMapper {
  val HeartbeatKey = "scholarchain.test.heartbeat"
}

// Writes real pair lines, then fails, so a failed run holds physical pair bytes.
class FailingAfterWritePairReducer extends CoauthorPairReducer {
  private var calls = 0

  override protected def reduce(
      key: Text,
      values: java.lang.Iterable[Text],
      context: Reducer[Text, Text, org.apache.hadoop.io.NullWritable, Text]#Context
  ): Unit = {
    super.reduce(key, values, context)
    calls += 1
    if (calls >= 2) throw new IllegalStateException("reducer failure on purpose")
  }

  override protected def cleanup(
      context: Reducer[Text, Text, org.apache.hadoop.io.NullWritable, Text]#Context
  ): Unit = ()
}

object PipelineTestSupport {
  import DblpTestSupport.*

  private val sequence = new AtomicLong(0L)

  val realSample = "datasets/samples/dblp-real/dblp-real-sample.xml"
  val fixture = "datasets/samples/fixtures/dblp-seed-works.synthetic.xml"

  val baseCommit = "0000000000000000000000000000000000000000"
  val treeStatement = "test run on a working tree"

  /** A directory for one test, under the module's target, that does not exist yet. */
  def freshRoot(label: String): Path =
    repositoryRoot
      .resolve("modules/hadoop/target/h2-test-runs")
      .resolve(s"$label-${System.nanoTime}-${sequence.incrementAndGet()}")

  def testBounds: PipelineBounds =
    PipelineBounds.design.copy(deadline = 60.seconds, killGrace = 5.seconds)

  def writeInput(root: Path, name: String, bytes: Array[Byte]): Path = {
    Files.createDirectories(root)
    Files.write(root.resolve(name), bytes)
  }

  def params(
      root: Path,
      input: Path,
      bounds: PipelineBounds = testBounds,
      evidence: EvidenceClass = EvidenceClass.Synthetic,
      label: String = snapshot,
      run: RunId = new RunIdAllocator().allocate(),
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      declarations: Option[Path] = None
  ): PipelineParams =
    PipelineParams(
      input,
      evidence,
      label,
      run,
      root.resolve("runs"),
      baseCommit,
      treeStatement,
      splitBytes,
      reducers,
      declarations,
      bounds
    )

  /** Runs a document through the real jobs. */
  def runDocument(
      label: String,
      xml: String,
      bounds: PipelineBounds = testBounds,
      seams: PipelineSeams = PipelineSeams.production
  ): PipelineResult = {
    val root = freshRoot(label)
    DblpPipeline.run(params(root, writeInput(root, "input.xml", utf8(xml)), bounds), seams)
  }

  def regularFiles(root: Path): Vector[Path] =
    if (!Files.exists(root)) Vector.empty
    else
      Using.resource(Files.walk(root)) {
        _.iterator.asScala.filter(Files.isRegularFile(_, LinkOption.NOFOLLOW_LINKS)).toVector
      }

  def outputDir(result: PipelineResult, job: String): Path =
    result.runDir.resolve(job).resolve(PublicationLayout.OutputDirName)

  /** Every line of one named output, in file order, files sorted by name. */
  def lines(result: PipelineResult, job: String, output: String): Vector[String] = {
    val files = regularFiles(outputDir(result, job).resolve(output))
      .filter(_.getFileName.toString.startsWith("part-"))
      .sortBy(_.getFileName.toString)
    files.flatMap(Files.readAllLines(_, StandardCharsets.UTF_8).asScala.toVector)
  }

  /** Part files as `(path below the output directory, bytes)`, sorted. */
  def partFiles(result: PipelineResult, job: String): Vector[(String, Vector[Byte])] = {
    val root = outputDir(result, job)
    regularFiles(root)
      .filter(_.getFileName.toString.startsWith("part-"))
      .map(file => root.relativize(file).toString -> Files.readAllBytes(file).toVector)
      .sortBy(_._1)
  }

  val AllOutputs: Vector[(String, String)] =
    ExtractOutputs.All.map(o => JobNames.Extract -> o.directory) ++
      TeamOutputs.All.map(o => JobNames.Team -> o.directory) ++
      PairOutputs.All.map(o => JobNames.Pairs -> o.directory)

  /** Each output's lines as a sorted vector, so two runs compare as multisets. */
  def lineMultisets(result: PipelineResult): Map[(String, String), Vector[String]] =
    AllOutputs.map(key => key -> lines(result, key._1, key._2).sorted).toMap

  def report(result: PipelineResult, job: String): JobReport =
    result.jobs.find(_.job == job).getOrElse(throw new AssertionError("no report for " + job))

  def localFileSystem: FileSystem = FileSystem.getLocal(new Configuration())

  def hadoopPath(path: Path): HadoopPath = new HadoopPath(path.toUri)

  /** Copies a directory tree, so one published run can be tampered with many ways. */
  def copyTree(from: Path, to: Path): Unit =
    Using.resource(Files.walk(from)) {
      _.iterator.asScala.foreach { source =>
        val target = to.resolve(from.relativize(source).toString)
        if (Files.isDirectory(source)) Files.createDirectories(target)
        else Files.copy(source, target)
      }
    }

  def outcomeFile(result: PipelineResult): String =
    new String(
      Files.readAllBytes(result.runDir.resolve(DblpPipeline.RunOutcomeFile)),
      StandardCharsets.UTF_8
    )
}
