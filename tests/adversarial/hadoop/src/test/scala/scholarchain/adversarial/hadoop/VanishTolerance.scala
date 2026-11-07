package scholarchain.adversarial.hadoop

import java.io.{IOException, UncheckedIOException}
import java.nio.file.{
  DirectoryIteratorException,
  FileVisitResult,
  Files,
  NoSuchFileException,
  Path,
  Paths,
  SimpleFileVisitor
}
import java.nio.file.attribute.BasicFileAttributes

import scala.collection.mutable
import scala.jdk.CollectionConverters._
import scala.util.DynamicVariable

import scholarchain.hadoop.LocalJobConfig

/** Walks and listings of live run directories, for work order 4J-0 (G-3: `next-slice-4j/06` A-3(e),
  * `08` B-1).
  *
  * Hadoop's local runner sets a job's terminal state before its cleanup deletes the job's staging
  * directory and its local job file, both under the run's `hadoop-tmp` (`phase-4j/02`). A test that
  * walks or lists a run directory in that window can meet an entry that vanishes between the
  * directory read and the per-entry read. R4 (`VanishingEntryWalkMechanismSpec`) shows that a bare
  * `Files.walk` throws there.
  *
  * The tolerance rule, applied by every helper here:
  *   - only a `NoSuchFileException`, bare or as the cause of an `UncheckedIOException` or a
  *     `DirectoryIteratorException`, on a path under the stated vanishable root is counted and
  *     skipped;
  *   - every other exception, and any vanish outside that root, is rethrown;
  *   - every call site that counted a vanish prints `ADVERSARIAL-MEASURE vanish site=<File:line>
  *     count=<n>`. Nothing is caught silently.
  *
  * The vanishable root is the run's `hadoop-tmp`, or the local runner's shared `/tmp/hadoop` where
  * a caller names it. Committed job output is not under either root: the local runner commits a job
  * before its terminal state, so a vanish there is a real failure and is rethrown.
  */
object VanishTolerance {

  /** The local runner's default scratch directory, outside any run. */
  val SharedLocalRunnerTmp: Path = Paths.get("/tmp/hadoop")

  enum Kind {
    case Directory, RegularFile, Other
  }

  /** One entry a walk visited, with the size its attributes reported at that moment. */
  final case class Entry(path: Path, kind: Kind, size: Long)

  /** The entries one walk visited, in walk order, and how many vanished under the root it named. */
  final case class Scan(entries: Vector[Entry], vanished: Long) {
    def files: Vector[Path] = entries.collect { case Entry(p, Kind.RegularFile, _) => p }
    def directories: Vector[Path] = entries.collect { case Entry(p, Kind.Directory, _) => p }

    /** The sum `walkFileTree` gives when `visitFile` adds each size: every non-directory entry. */
    def nonDirectoryBytes: Long =
      entries.iterator.filter(_.kind != Kind.Directory).map(_.size).sum

    def regularFileSizes: Vector[(Path, Long)] =
      entries.collect { case Entry(p, Kind.RegularFile, size) => p -> size }
  }

  private def normal(path: Path): Path = path.toAbsolutePath.normalize

  /** True when `path` is `root` or lies below it. */
  def within(path: Path, root: Path): Boolean = normal(path).startsWith(normal(root))

  /** The vanishable root for a walk or listing of `path`: the nearest enclosing `hadoop-tmp`, else
    * `/tmp/hadoop` when `path` lies below it, else the `hadoop-tmp` of `path` taken as a run
    * directory. For an output directory that last root does not exist, so nothing is tolerated.
    */
  def vanishableRootOf(path: Path): Path = {
    val p = normal(path)
    Iterator
      .iterate(p)(_.getParent)
      .takeWhile(_ != null)
      .find(a => a.getFileName != null && a.getFileName.toString == LocalJobConfig.ScratchDirName)
      .getOrElse(
        if (p.startsWith(SharedLocalRunnerTmp)) SharedLocalRunnerTmp
        else p.resolve(LocalJobConfig.ScratchDirName)
      )
  }

  private def missing(error: Throwable): Option[NoSuchFileException] = error match {
    case e: NoSuchFileException        => Some(e)
    case e: UncheckedIOException       => missingCause(e.getCause)
    case e: DirectoryIteratorException => missingCause(e.getCause)
    case _                             => None
  }

  private def missingCause(cause: Throwable): Option[NoSuchFileException] = cause match {
    case e: NoSuchFileException => Some(e)
    case _                      => None
  }

  /** The tolerance rule: `error` is a vanish of `path`, and both `path` and the file the exception
    * names, when it names one, lie under `root`.
    */
  def vanishedUnder(error: Throwable, path: Path, root: Path): Boolean =
    missing(error).exists { e =>
      within(path, root) && Option(e.getFile).forall(f => within(Paths.get(f), root))
    }

  // ---- reporting -------------------------------------------------------------------------------

  private val collector = new DynamicVariable[Option[mutable.Map[String, Long]]](None)

  /** Runs `body` with this thread's vanish reports summed per site instead of printed, and returns
    * the sums. R4 uses it so thousands of walks give one line per site, not one line per walk.
    */
  def collecting[A](body: => A): (A, Map[String, Long]) = {
    val sums = mutable.Map.empty[String, Long]
    val result = collector.withValue(Some(sums))(body)
    (result, sums.toMap)
  }

  /** Prints the measure line of one site. */
  def printSite(site: String, count: Long): Unit =
    if (count > 0L) DblpAdversarialSupport.measure(s"vanish site=$site count=$count")

  private val selfPrefix = "scholarchain.adversarial.hadoop.VanishTolerance$"

  // Walk helpers that only pass a call through. The site is the first frame past them.
  private val passThroughPrefixes =
    Vector(selfPrefix, "scholarchain.adversarial.hadoop.FillBeforeFinalCheckControl$")

  /** The calling site as `File:line`: the first project frame outside this object, the shared
    * `*Support.scala` helpers and the pass-through walk helpers; else the first outside this
    * object.
    */
  private def callSite(): String = {
    val ours = new Throwable().getStackTrace.toVector
      .filter(_.getClassName.startsWith("scholarchain.adversarial."))
    def passThrough(f: StackTraceElement): Boolean =
      passThroughPrefixes.exists(f.getClassName.startsWith) ||
        Option(f.getFileName).exists(_.endsWith("Support.scala"))
    val caller = ours
      .find(f => !passThrough(f))
      .orElse(ours.find(f => !f.getClassName.startsWith(selfPrefix)))
    caller.map(f => s"${f.getFileName}:${f.getLineNumber}").getOrElse("unknown:0")
  }

  /** Records `count` vanishes at the calling site: printed now, or summed inside `collecting`. */
  def report(count: Long): Unit =
    if (count > 0L) {
      val site = callSite()
      collector.value match {
        case Some(sums) => sums.update(site, sums.getOrElse(site, 0L) + count)
        case None       => printSite(site, count)
      }
    }

  // ---- walks, listings and reads ----------------------------------------------------------------

  private def kindOf(attributes: BasicFileAttributes): Kind =
    if (attributes.isDirectory) Kind.Directory
    else if (attributes.isRegularFile) Kind.RegularFile
    else Kind.Other

  /** One `walkFileTree` of `root`, links not followed, in the order `Files.walk` gives. A vanish
    * under `vanishableUnder`, in `visitFileFailed` or `postVisitDirectory`, is counted and the walk
    * continues. Any other failure is rethrown. Nothing is printed.
    */
  def scan(root: Path, vanishableUnder: Path): Scan = {
    val entries = Vector.newBuilder[Entry]
    var vanished = 0L
    def tolerate(path: Path, error: IOException): FileVisitResult =
      if (vanishedUnder(error, path, vanishableUnder)) {
        vanished += 1L
        FileVisitResult.CONTINUE
      } else throw error
    Files.walkFileTree(
      root,
      new SimpleFileVisitor[Path] {
        override def preVisitDirectory(dir: Path, attributes: BasicFileAttributes) = {
          entries += Entry(dir, Kind.Directory, attributes.size)
          FileVisitResult.CONTINUE
        }
        override def visitFile(file: Path, attributes: BasicFileAttributes) = {
          entries += Entry(file, kindOf(attributes), attributes.size)
          FileVisitResult.CONTINUE
        }
        override def visitFileFailed(file: Path, error: IOException) = tolerate(file, error)
        override def postVisitDirectory(dir: Path, error: IOException) =
          if (error == null) FileVisitResult.CONTINUE else tolerate(dir, error)
      }
    )
    Scan(entries.result(), vanished)
  }

  /** `scan`, with the vanish count reported at the calling site. */
  def walkTolerant(root: Path, vanishableUnder: Path): Scan = {
    val s = scan(root, vanishableUnder)
    report(s.vanished)
    s
  }

  /** `op` on `path`, or `None`, counted at the calling site, when `path` vanished under the root.
    */
  def tolerating[A](path: Path, vanishableUnder: Path)(op: => A): Option[A] =
    try Some(op)
    catch {
      case e: Exception if vanishedUnder(e, path, vanishableUnder) =>
        report(1L)
        None
    }

  def readTolerant(file: Path, vanishableUnder: Path): Option[Array[Byte]] =
    tolerating(file, vanishableUnder)(Files.readAllBytes(file))

  /** The entry names of `directory`, empty when it is not a directory. A listing that fails because
    * the directory vanished under the root is counted and gives no names.
    */
  def listNamesTolerant(directory: Path, vanishableUnder: Path): Set[String] =
    if (!Files.isDirectory(directory)) Set.empty
    else
      tolerating(directory, vanishableUnder) {
        val listing = Files.list(directory)
        try listing.iterator.asScala.map(_.getFileName.toString).toSet
        finally listing.close()
      }.getOrElse(Set.empty)

  // ---- settling --------------------------------------------------------------------------------

  /** The default bound of `awaitScratchSettled`, in seconds. */
  val SettleBoundSeconds = 120L

  /** Regular files under `scratch` that the local runner's post-completion cleanup deletes
    * (`phase-4j/02`, Hadoop 3.4.2): anything in a job's staging directory
    * `staging/<user><id>/.staging/<job>/`, and the local job file `local/localRunner/<user>/<job>/
    * <job>.xml` with its `.crc`. Other files, such as a failed attempt's leftovers, are not deleted
    * by that cleanup and do not hold up settling.
    */
  def pendingCleanup(scratch: Path, s: Scan): Vector[Path] =
    s.files.filter { f =>
      val names = scratch.relativize(f).iterator.asScala.map(_.toString).toVector
      val staged = names.headOption.contains("staging") && names.contains(".staging")
      val localJobFile = names.size == 5 && names(0) == "local" && names(1) == "localRunner" &&
        (names(4) == names(3) + ".xml" || names(4) == "." + names(3) + ".xml.crc")
      staged || localJobFile
    }

  /** How a settle ended: the attempts it took, and the vanishes its walks counted on the way. */
  final case class Settled(attempts: Int, vanished: Long)

  /** Waits until a run directory's scratch has no pending cleanup target and no vanish, two
    * consecutive walks of the run directory agree with no vanish, and the scratch still has no
    * pending target. A walk that meets a vanish makes the attempt fail, and each failed attempt
    * restarts from the first step. It fails loudly after `boundSeconds`. Use it only on a run
    * directory a pipeline ran in, never on a copy, whose scratch nothing deletes.
    *
    * `onAttempt` is a test hook, called with the attempt number after each unsettled attempt that
    * is followed by another, before the pause and the next attempt. The default does nothing. An
    * exception it throws propagates to the caller.
    */
  def awaitScratchSettled(
      runDir: Path,
      boundSeconds: Long = SettleBoundSeconds,
      onAttempt: Int => Unit = _ => ()
  ): Settled = {
    val scratch = runDir.resolve(LocalJobConfig.ScratchDirName)
    var vanished = 0L
    def quiet(root: Path): Option[Scan] =
      if (!Files.exists(root)) Some(Scan(Vector.empty, 0L))
      else {
        val s = scan(root, scratch)
        vanished += s.vanished
        Some(s).filter(_.vanished == 0L)
      }
    def noPending: Boolean = quiet(scratch).exists(s => pendingCleanup(scratch, s).isEmpty)
    def signature(s: Scan): Vector[(Path, Kind, Long)] =
      s.entries.map(e => (e.path, e.kind, if (e.kind == Kind.Directory) 0L else e.size))
    def once(): Boolean =
      noPending && {
        val first = quiet(runDir)
        val second = quiet(runDir)
        first.isDefined && second.isDefined && signature(first.get) == signature(second.get) &&
        noPending
      }
    val until = System.nanoTime + boundSeconds * 1000000000L
    var attempts = 1
    var settled = once()
    while (!settled && System.nanoTime < until) {
      onAttempt(attempts)
      attempts += 1
      Thread.sleep(10L)
      settled = once()
    }
    report(vanished)
    if (!settled) {
      val pending = Option
        .when(Files.exists(scratch))(pendingCleanup(scratch, scan(scratch, scratch)))
        .getOrElse(Vector.empty)
        .map(scratch.relativize(_).toString)
      throw new AssertionError(
        s"the run directory did not settle in $boundSeconds s after $attempts attempts: " +
          s"pendingCleanup=$pending"
      )
    }
    Settled(attempts, vanished)
  }
}
