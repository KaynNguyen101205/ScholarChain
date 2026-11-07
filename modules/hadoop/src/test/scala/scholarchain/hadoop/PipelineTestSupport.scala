package scholarchain.hadoop

import java.io.{IOException, UncheckedIOException}
import java.nio.charset.StandardCharsets
import java.nio.file.{
  DirectoryIteratorException,
  FileVisitResult,
  Files,
  LinkOption,
  NoSuchFileException,
  Path,
  Paths,
  SimpleFileVisitor,
  StandardOpenOption
}
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.atomic.AtomicLong

import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*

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

  // ---- tolerant walks of live run directories (work order 4J-0, H1) ------------------------------
  //
  // Hadoop's local runner sets a job's terminal state before its cleanup deletes the job's staging
  // directory and its local job file, both under the run's `hadoop-tmp` (`phase-4j/02`). A walk of
  // a run directory in that window can meet an entry that vanishes between the directory read and
  // the per-entry read, and a bare `Files.walk` then throws (R4, `phase-4j/01`).
  //
  // The tolerance rule: only a `NoSuchFileException`, bare or as the cause of an
  // `UncheckedIOException` or a `DirectoryIteratorException`, is counted and skipped, and only when
  // the path, and the file the exception names, lie strictly below a run's `hadoop-tmp` at, below
  // or above the walked root, or strictly below `/tmp/hadoop` when the walked root is there. Every
  // other exception, and any vanish outside those roots, is rethrown. A count above 0 prints one
  // greppable `HADOOP-WALK-VANISHED` line naming the calling site.

  /** The local runner's default scratch directory, outside any run. */
  val SharedLocalRunnerTmp: Path = Paths.get("/tmp/hadoop")

  enum EntryKind {
    case Directory, RegularFile, Other
  }

  /** One entry a walk visited, with the kind and size its attributes reported at that moment. */
  final case class WalkEntry(path: Path, kind: EntryKind, size: Long)

  /** The entries one walk visited, in `Files.walk` order, and how many vanished on the way. */
  final case class TreeWalk(entries: Vector[WalkEntry], vanished: Long) {
    def files: Vector[Path] = entries.collect { case WalkEntry(p, EntryKind.RegularFile, _) => p }
    def directories: Vector[Path] =
      entries.collect { case WalkEntry(p, EntryKind.Directory, _) => p }
    def regularFileSizes: Vector[(Path, Long)] =
      entries.collect { case WalkEntry(p, EntryKind.RegularFile, size) => p -> size }
    def regularFileBytes: Long = regularFileSizes.iterator.map(_._2).sum
  }

  private def normal(path: Path): Path = path.toAbsolutePath.normalize

  /** The nearest ancestor of `path`, itself excluded, named as a run's Hadoop scratch. */
  private def scratchAbove(path: Path): Option[Path] =
    Iterator
      .iterate(normal(path).getParent)(_.getParent)
      .takeWhile(_ != null)
      .find(a => a.getFileName != null && a.getFileName.toString == LocalJobConfig.ScratchDirName)

  /** True when `path` may vanish during a walk rooted at `root` (the tolerance rule above). */
  def vanishable(path: Path, root: Path): Boolean = {
    val p = normal(path)
    val r = normal(root)
    scratchAbove(p).exists(s => s.startsWith(r) || r.startsWith(s)) ||
    (r.startsWith(SharedLocalRunnerTmp) && p.startsWith(SharedLocalRunnerTmp) &&
      p != SharedLocalRunnerTmp)
  }

  private def missing(error: Throwable): Option[NoSuchFileException] = error match {
    case e: NoSuchFileException  => Some(e)
    case e: UncheckedIOException => Option(e.getCause).collect { case n: NoSuchFileException => n }
    case e: DirectoryIteratorException =>
      Option(e.getCause).collect { case n: NoSuchFileException => n }
    case _ => None
  }

  /** The tolerance rule: `error` is a vanish of `path` that a walk rooted at `root` may skip. */
  def vanishedUnder(error: Throwable, path: Path, root: Path): Boolean =
    missing(error).exists { e =>
      vanishable(path, root) && Option(e.getFile).forall(f => vanishable(Paths.get(f), root))
    }

  /** The calling site as `File:line`: the first frame of this package outside the shared support
    * objects; else the first outside this object.
    */
  private def callSite(): String = {
    val ours = new Throwable().getStackTrace.toVector
      .filter(_.getClassName.startsWith("scholarchain.hadoop."))
    def support(f: StackTraceElement): Boolean =
      Option(f.getFileName).exists(_.endsWith("TestSupport.scala"))
    ours
      .find(f => !support(f))
      .orElse(ours.find(f => !Option(f.getFileName).contains("PipelineTestSupport.scala")))
      .map(f => s"${f.getFileName}:${f.getLineNumber}")
      .getOrElse("unknown:0")
  }

  /** Prints the greppable vanish line of one operation, when it counted any. */
  def reportVanished(op: String, count: Long): Unit =
    if (count > 0L) println(s"HADOOP-WALK-VANISHED op=$op site=${callSite()} count=$count")

  private def kindOf(attributes: BasicFileAttributes): EntryKind =
    if (attributes.isDirectory) EntryKind.Directory
    else if (attributes.isRegularFile) EntryKind.RegularFile
    else EntryKind.Other

  /** The visitor of one tolerant walk. A vanish, in `visitFileFailed` or `postVisitDirectory`, is
    * counted and the walk continues; any other failure is rethrown. `afterFile` runs after each
    * non-directory entry is recorded; only `TolerantWalkSpec` passes one.
    */
  final class TolerantVisitor(root: Path, afterFile: Path => Unit = _ => ())
      extends SimpleFileVisitor[Path] {
    private val entries = Vector.newBuilder[WalkEntry]
    private var vanished = 0L

    def result: TreeWalk = TreeWalk(entries.result(), vanished)

    private def tolerate(path: Path, error: IOException): FileVisitResult =
      if (vanishedUnder(error, path, root)) {
        vanished += 1L
        FileVisitResult.CONTINUE
      } else throw error

    override def preVisitDirectory(dir: Path, attributes: BasicFileAttributes): FileVisitResult = {
      entries += WalkEntry(dir, EntryKind.Directory, attributes.size)
      FileVisitResult.CONTINUE
    }

    override def visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult = {
      entries += WalkEntry(file, kindOf(attributes), attributes.size)
      afterFile(file)
      FileVisitResult.CONTINUE
    }

    override def visitFileFailed(file: Path, error: IOException): FileVisitResult =
      tolerate(file, error)

    override def postVisitDirectory(dir: Path, error: IOException): FileVisitResult =
      if (error == null) FileVisitResult.CONTINUE else tolerate(dir, error)
  }

  /** One `walkFileTree` of `root`, links not followed, under the tolerance rule. Prints nothing. */
  def scanTolerant(root: Path, afterFile: Path => Unit = _ => ()): TreeWalk = {
    val visitor = new TolerantVisitor(root, afterFile)
    Files.walkFileTree(root, visitor)
    visitor.result
  }

  /** `scanTolerant`, with any vanish count printed for the calling site. */
  def walkTolerant(root: Path): TreeWalk = {
    val walk = scanTolerant(root)
    reportVanished("walk", walk.vanished)
    walk
  }

  def regularFiles(root: Path): Vector[Path] =
    if (!Files.exists(root)) Vector.empty
    else walkTolerant(root).files

  /** The entries of `walk`, a walk rooted at `root`, that are directories when re-statted with
    * links followed (`Files.isDirectory`), in walk order, and how many of them vanished between the
    * walk and the re-stat (work order 4J-0-HE-3). A walked directory or link that is no longer a
    * directory is re-statted without following links. If it is gone under the tolerance rule it is
    * counted and left out. If it is gone anywhere else, or that stat fails another way, the failure
    * is rethrown. One still present, such as a link whose target is not a directory, is left out
    * uncounted. A walked regular file is never re-statted. Prints nothing.
    */
  def liveDirectories(root: Path, walk: TreeWalk): (Vector[Path], Long) = {
    var vanished = 0L
    val directories = walk.entries.filter { entry =>
      val path = entry.path
      Files.isDirectory(path) || {
        if (entry.kind != EntryKind.RegularFile)
          try {
            Files.readAttributes(path, classOf[BasicFileAttributes], LinkOption.NOFOLLOW_LINKS)
            ()
          } catch {
            case e: NoSuchFileException if vanishedUnder(e, path, root) => vanished += 1L
          }
        false
      }
    }
    (directories.map(_.path), vanished)
  }

  /** How `settledRun` decides that a run's scratch is done. */
  enum Settle {

    /** No regular file under the scratch: the rule the finalization specs' fill already used. */
    case ScratchEmpty

    /** No file under the scratch that the local runner's post-completion cleanup deletes. */
    case CleanupDone
  }

  /** Regular files under `scratch` that the local runner's post-completion cleanup deletes
    * (`phase-4j/02`, Hadoop 3.4.2): anything in a job's staging directory
    * `staging/<user><id>/.staging/<job>/`, and the local job file
    * `local/localRunner/<user>/<job>/<job>.xml` with its `.crc`. A failed attempt's leftovers are
    * not deleted by that cleanup.
    */
  def pendingCleanup(scratch: Path, walk: TreeWalk): Vector[Path] =
    walk.files.filter { f =>
      val names = scratch.relativize(f).iterator.asScala.map(_.toString).toVector
      val staged = names.headOption.contains("staging") && names.contains(".staging")
      val localJobFile = names.size == 5 && names(0) == "local" && names(1) == "localRunner" &&
        (names(4) == names(3) + ".xml" || names(4) == "." + names(3) + ".xml.crc")
      staged || localJobFile
    }

  /** How a settle ended: the last of the two agreeing run-directory walks, the attempts it took,
    * and the vanishes its walks counted on the way.
    */
  final case class Settled(walk: TreeWalk, attempts: Int, vanished: Long)

  /** Waits until the scratch of `runDir` meets `settle` with no vanish, two consecutive walks of
    * the run directory agree entry for entry with no vanish, and the scratch still meets `settle`.
    * A failed attempt restarts from the first step after 10 ms. After `bound` it throws "the run
    * directory did not settle". Use it only on a run directory a pipeline ran in, never on a copy.
    *
    * `onAttempt` is a test hook, called with the attempt number after each unsettled attempt that
    * is followed by another, before the pause and the next attempt. The default does nothing. An
    * exception it throws propagates to the caller.
    */
  def settledRun(
      runDir: Path,
      settle: Settle = Settle.CleanupDone,
      bound: FiniteDuration = 120.seconds,
      onAttempt: Int => Unit = _ => ()
  ): Settled = {
    val scratch = runDir.resolve(LocalJobConfig.ScratchDirName)
    var vanished = 0L
    def quiet(root: Path): Option[TreeWalk] = {
      val walk = scanTolerant(root)
      vanished += walk.vanished
      Some(walk).filter(_.vanished == 0L)
    }
    def scratchDone: Boolean =
      if (!Files.exists(scratch)) true
      else
        quiet(scratch).exists { walk =>
          settle match {
            case Settle.ScratchEmpty => walk.files.isEmpty
            case Settle.CleanupDone  => pendingCleanup(scratch, walk).isEmpty
          }
        }
    def signature(walk: TreeWalk): Vector[(Path, EntryKind, Long)] =
      walk.entries.map(e => (e.path, e.kind, if (e.kind == EntryKind.Directory) 0L else e.size))
    def once(): Option[TreeWalk] =
      if (!scratchDone) None
      else
        (quiet(runDir), quiet(runDir)) match {
          case (Some(first), Some(second))
              if signature(first) == signature(second) && scratchDone =>
            Some(second)
          case _ => None
        }
    val until = System.nanoTime + bound.toNanos
    var attempts = 1
    var settled = once()
    while (settled.isEmpty && System.nanoTime - until < 0L) {
      onAttempt(attempts)
      Thread.sleep(10L)
      attempts += 1
      settled = once()
    }
    reportVanished("settle", vanished)
    settled match {
      case Some(walk) => Settled(walk, attempts, vanished)
      case None       =>
        val left =
          if (!Files.exists(scratch)) Vector.empty
          else scanTolerant(scratch).files.map(scratch.relativize(_).toString)
        throw new IllegalStateException(
          s"the run directory did not settle in ${bound.toSeconds} s after $attempts attempts: " +
            s"settle=$settle, vanished=$vanished, scratchFiles=$left"
        )
    }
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

  /** Copies a directory tree, so one published run can be tampered with many ways. The walk and
    * each copy follow the tolerance rule: an entry that vanished below the run's scratch is counted
    * and skipped, and any other failure is rethrown.
    */
  def copyTree(from: Path, to: Path): Unit =
    copyEntries(from, to, walkTolerant(from))

  /** The copy step of `copyTree`, over a walk already taken. Returns the entries it skipped. */
  def copyEntries(from: Path, to: Path, walk: TreeWalk): Long = {
    var skipped = 0L
    walk.entries.foreach { entry =>
      val source = entry.path
      val target = to.resolve(from.relativize(source).toString)
      if (entry.kind == EntryKind.Directory) Files.createDirectories(target)
      else
        try {
          if (Files.isDirectory(source)) Files.createDirectories(target)
          else Files.copy(source, target)
        } catch {
          case e: IOException if vanishedUnder(e, source, from) => skipped += 1L
        }
    }
    reportVanished("copy", skipped)
    skipped
  }

  def outcomeFile(result: PipelineResult): String =
    new String(
      Files.readAllBytes(result.runDir.resolve(DblpPipeline.RunOutcomeFile)),
      StandardCharsets.UTF_8
    )
}
