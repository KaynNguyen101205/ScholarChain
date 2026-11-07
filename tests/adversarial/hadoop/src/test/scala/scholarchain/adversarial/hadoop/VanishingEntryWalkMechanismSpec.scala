package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path}
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.{AtomicBoolean, AtomicReference}

import scala.util.control.NonFatal

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.FileSystem
import org.scalatest.funsuite.AnyFunSuite

import AdversarialHadoopSupport._
import DblpAdversarialSupport.{hadoopPath, measure, regularFiles}

/** R4, the mechanism test of work order 4J-0 (plan `next-slice-4j/03` §4 item 1, as amended by `06`
  * A-3(a), `08` B-1 and `10` C-3).
  *
  * The proposed race: Hadoop's `LocalJobRunner$Job.run` sets SUCCEEDED before its cleanup deletes,
  * under the run's `hadoop-tmp`, the job's staging `<jobid>` directory (@361) and the local job
  * file `<jobid>.xml` with its `.crc` (@374) (`phase-4j/02`, `03` K4). A test helper that walks the
  * run directory in that window can meet an entry that vanishes between the directory read and the
  * per-entry read. This spec reproduces only that window, without a job: one thread deletes a
  * scratch-like tree while the test thread calls the helpers on it. It deletes a superset of the
  * real targets: the staging `<jobid>` directory and the whole local `<jobid>` tree, attempt
  * directories included, not only its job file. The mechanism shown is a concurrent
  * `FileUtil.fullyDelete` under a bare `Files.walk` (case 1 before the hardening).
  *
  * Before the hardening (4J-0 step 1, `phase-4j/01`), the cases called the unmodified helpers: case
  * 1 threw `UncheckedIOException` caused by `NoSuchFileException` on trial 0 in both runs, and case
  * 2 did not throw. Since the hardening (4J-0 step 2) the same calls reach the tolerant walks of
  * `VanishTolerance`, and this spec stays in the suite as their regression test.
  *
  * The deleter uses `FileSystem.getLocal(conf).delete(path, true)`. Both receivers of the cleanup
  * deletes in `LocalJobRunner$Job.run`, the runner's `fs` and the job's `localFs`, are assigned
  * from `FileSystem.getLocal` in their constructors (Hadoop 3.4.2, `javap -c`). The pipeline's
  * configuration (`LocalJobConfig.forRun`) sets `fs.defaultFS` to `file:///` and no `fs.file.impl`,
  * so that call returns `LocalFileSystem`. Its `delete` sends a directory to
  * `RawLocalFileSystem.delete`, which calls `FileUtil.fullyDelete`. The cached instance is shared
  * with the rest of the JVM, so this spec never closes it.
  *
  * The two cases, each bounded at `TrialCap` trials and `TimeCapSeconds`, whichever comes first,
  * and each stopping at its first throw:
  *   - case 1, `DblpAdversarialSupport.regularFiles`, a bare `Files.walk` iterator before the
  *     hardening and `VanishTolerance.walkTolerant` since;
  *   - case 2, `FillBeforeFinalCheckControl.walk`, a `walkFileTree` that overrode only
  *     `visitFileFailed` before the hardening, and since then is tolerant in `visitFileFailed` and
  *     `postVisitDirectory` alike, for a vanish under the run's `hadoop-tmp` only.
  *
  * The assertion is that the helper never throws. A green result does not depend on the race
  * happening: a trial in which the deletion finishes before or after every walk passes as well, and
  * nothing asserts that a vanish occurred. The `ADVERSARIAL-MEASURE` lines report how many walks
  * overlapped a deletion and how many vanished entries the hardened walks counted, so a reader can
  * tell an exercised green from an unexercised one.
  *
  * What a red result shows: the JDK walk machinery, called through the named helper, can throw on
  * an entry that `LocalFileSystem.delete` removes concurrently. It does not show that the
  * historical I6 failure came from this race.
  *
  * Deletion scope, a narrow, stated exception to `AdversarialHadoopSupport.scala:11-12` (these
  * tests never delete directories): this spec deletes only the trees it created inside its own
  * `freshWorkDir`, namely each trial's scratch subtrees and then that trial's directory. It deletes
  * nothing else, and it leaves its `freshWorkDir` itself in place.
  */
class VanishingEntryWalkMechanismSpec extends AnyFunSuite {
  import VanishingEntryWalkMechanismSpec._

  test("R4 case 1: regularFiles never throws while LocalFileSystem.delete removes scratch") {
    val o = runCase(
      "regularFiles",
      root => regularFiles(root).size.toLong,
      _.allFiles.toLong,
      _.stableFiles.toLong,
      TrialCap,
      TimeCapSeconds
    )
    measure(o.line)
    o.printSites()
    // Failure text uses the masked line only, so no absolute local path reaches a report.
    assertResult(None, "the trial setup or the deleter failed")(o.setupProblem.map(o.masked))
    val threw = o.firstThrow.isDefined
    assert(!threw, "regularFiles threw on a vanishing entry: " + o.line)
  }

  test("R4 case 2: FillBeforeFinalCheckControl.walk never throws while scratch is deleted") {
    val o = runCase(
      "fillWalk",
      root => FillBeforeFinalCheckControl.walk(root),
      t => t.allFiles.toLong * FileBytes,
      t => t.stableFiles.toLong * FileBytes,
      TrialCap,
      TimeCapSeconds
    )
    measure(o.line)
    o.printSites()
    assertResult(None, "the trial setup or the deleter failed")(o.setupProblem.map(o.masked))
    val threw = o.firstThrow.isDefined
    assert(!threw, "FillBeforeFinalCheckControl.walk threw: " + o.line)
  }
}

object VanishingEntryWalkMechanismSpec {

  /** At most this many trials per case, before and after the hardening. */
  val TrialCap = 1000

  /** The time cap per case: 10 s in the suite after the hardening (`06` A-3(a), `08` B-1). The
    * pre-fix mechanism run of 4J-0 used 60 s. The loop honours both caps either way.
    */
  val TimeCapSeconds = 10L

  /** Every file in a trial tree has this size, so a byte total is a file count times this. */
  val FileBytes = 64

  /** One trial's tree. `runDir` is walked, and survives. `volatileRoots` are deleted, in order. */
  final case class Trial(
      runDir: Path,
      volatileRoots: Vector[Path],
      stableFiles: Int,
      volatileFiles: Int
  ) {
    def allFiles: Int = stableFiles + volatileFiles
  }

  final case class Thrown(trial: Int, error: Throwable)

  final case class Outcome(
      label: String,
      trials: Int,
      elapsedMs: Long,
      walks: Long,
      concurrentWalks: Long,
      partialWalks: Long,
      vanishSites: Map[String, Long],
      firstThrow: Option[Thrown],
      setupProblem: Option[String],
      masked: String => String
  ) {
    def vanished: Long = vanishSites.values.sum

    def line: String = {
      val thrown = firstThrow match {
        case None    => "firstThrowTrial=none"
        case Some(t) =>
          s"firstThrowTrial=${t.trial} ${describe(t.error, masked)}"
      }
      s"r4 case=$label trialCap=$TrialCap timeCapSeconds=$TimeCapSeconds trials=$trials " +
        s"elapsedMs=$elapsedMs walks=$walks concurrentWalks=$concurrentWalks " +
        s"partialWalks=$partialWalks vanished=$vanished " +
        s"setupProblem=${setupProblem.map(masked)} $thrown"
    }

    /** One `vanish site=... count=...` line per site the hardened walks counted at. */
    def printSites(): Unit =
      vanishSites.toVector.sorted.foreach { case (site, n) => VanishTolerance.printSite(site, n) }
  }

  private def frame(f: StackTraceElement): String =
    s"${f.getClassName}.${f.getMethodName}:${f.getLineNumber}"

  private def top5(t: Throwable): String = t.getStackTrace.take(5).map(frame).mkString(" | ")

  /** The exception class, its cause class, both top-5 stacks and the first project frame. */
  def describe(t: Throwable, masked: String => String): String = {
    val cause = Option(t.getCause)
    val projectFrame =
      t.getStackTrace.find(_.getClassName.startsWith("scholarchain.")).map(frame)
    s"exception=${t.getClass.getName} cause=${cause.map(_.getClass.getName).getOrElse("none")} " +
      s"top5=[${top5(t)}] causeTop5=[${cause.map(top5).getOrElse("")}] " +
      s"firstProjectFrame=${projectFrame.getOrElse("none")} " +
      s"message=${masked(String.valueOf(t.getMessage))}"
  }

  private def put(path: Path): Unit = {
    Files.createDirectories(path.getParent)
    Files.write(path, Array.fill[Byte](FileBytes)('x'.toByte))
  }

  /** A run directory shaped like a local run just after a job: three files that survive the
    * cleanup, and a `hadoop-tmp` holding a staging job directory and a local job directory, 34
    * files up to eight levels deep, with Hadoop's hidden `.crc` siblings.
    */
  def buildTree(base: Path, index: Int): Trial = {
    val runDir = base.resolve(f"trial-$index%04d")
    // The scratch name the pipeline uses, read from production so the tree has the real name.
    val scratch = runDir.resolve(scholarchain.hadoop.LocalJobConfig.ScratchDirName)
    val job = s"job_local${index}_0001"
    val stable = Vector(
      runDir.resolve("run-manifest.json"),
      runDir.resolve("pairs").resolve("output").resolve("part-r-00000"),
      runDir.resolve("pairs").resolve("output").resolve(".part-r-00000.crc")
    )
    val staging = scratch.resolve("staging").resolve("adv").resolve(".staging").resolve(job)
    val stagingFiles =
      Seq(
        "job.xml",
        "job.split",
        "job.splitmetainfo",
        "libjars/a.jar",
        "libjars/b.jar",
        "libjars/c.jar"
      )
        .flatMap { name =>
          val file = staging.resolve(name)
          Seq(file, file.resolveSibling("." + file.getFileName + ".crc"))
        }
    val local = scratch.resolve("local").resolve("localRunner").resolve("adv").resolve(job)
    val mapFiles = (0 until 4).flatMap { m =>
      val output = local.resolve(s"attempt_local${index}_0001_m_00000${m}_0").resolve("output")
      Seq("file.out", "file.out.index", ".file.out.crc", ".file.out.index.crc").map(output.resolve)
    }
    val reduceFiles = (0 until 2).flatMap { r =>
      val attempt = local.resolve(s"attempt_local${index}_0001_r_00000${r}_0")
      Seq(attempt.resolve("spill0.out"), attempt.resolve(".spill0.out.crc"))
    }
    val jobFiles = Seq(local.resolve(job + ".xml"), local.resolve("." + job + ".xml.crc"))
    val volatileFiles = stagingFiles ++ mapFiles ++ reduceFiles ++ jobFiles
    (stable ++ volatileFiles).foreach(put)
    Trial(runDir, Vector(staging, local), stable.size, volatileFiles.size)
  }

  private def spin(nanos: Long): Unit = {
    val until = System.nanoTime + nanos
    while (System.nanoTime < until) ()
  }

  /** Runs one case: per trial, a fresh tree, a deleter thread and a walking test thread. The walk
    * repeats until the deleter is done, then runs once more on the settled tree; a walk that ends
    * at or past `timeCapSeconds` is the trial's last. The loop stops at the first throw, at the
    * first setup problem, at `trialCap` trials or at `timeCapSeconds`. Vanishes the walks count are
    * summed per site, so the spec prints one line per site.
    */
  def runCase(
      label: String,
      call: Path => Long,
      full: Trial => Long,
      settled: Trial => Long,
      trialCap: Int,
      timeCapSeconds: Long
  ): Outcome = {
    val base = Files.createDirectories(freshWorkDir("r4-" + label))
    val masked: String => String = text =>
      text.replace(base.toString, "<work>").replace(repositoryRoot.toString, "<repo>")
    val fs = FileSystem.getLocal(new Configuration())
    val start = System.nanoTime
    val deadline = start + timeCapSeconds * 1000000000L
    var trials = 0
    var walks = 0L
    var concurrentWalks = 0L
    var partialWalks = 0L
    val vanishSites = scala.collection.mutable.Map.empty[String, Long]
    var thrown: Option[Thrown] = None
    var problem: Option[String] = None
    while (thrown.isEmpty && problem.isEmpty && trials < trialCap && System.nanoTime < deadline) {
      val index = trials
      val trial = buildTree(base, index)
      val ready = new CountDownLatch(1)
      val done = new AtomicBoolean(false)
      val deleterFailure = new AtomicReference[Throwable](null)
      val deleteResults = new AtomicReference[Vector[Boolean]](Vector.empty)
      val deleter = new Thread(
        () =>
          try {
            ready.await()
            // A phase offset of 0 to 375 microseconds, fixed by the trial index, so the trials
            // start the deletion at different points of the walk.
            spin((index % 16) * 25000L)
            deleteResults.set(trial.volatileRoots.map(root => fs.delete(hadoopPath(root), true)))
          } catch {
            case t: Throwable => deleterFailure.set(t)
          } finally done.set(true),
        s"r4-deleter-$label-$index"
      )
      deleter.setDaemon(true)
      deleter.start()
      ready.countDown()
      var last = false
      while (!last && thrown.isEmpty) {
        val concurrent = !done.get
        try {
          val (measured, sites) = VanishTolerance.collecting(call(trial.runDir))
          sites.foreach { case (site, n) =>
            vanishSites.update(site, vanishSites.getOrElse(site, 0L) + n)
          }
          walks += 1
          if (concurrent) concurrentWalks += 1
          if (measured != full(trial) && measured != settled(trial)) partialWalks += 1
        } catch {
          case NonFatal(e) => thrown = Some(Thrown(index, e))
        }
        // The time cap is checked after each walk, so a trial walks at least once and a blocked
        // deleter cannot keep this loop spinning past the cap. The join below then reports a
        // deleter still blocked as a setup problem.
        last = !concurrent || System.nanoTime >= deadline
      }
      deleter.join(30000L)
      if (deleter.isAlive) problem = Some(s"trial $index: the deleter did not finish in 30 s")
      else if (deleterFailure.get != null)
        problem = Some(s"trial $index: the deleter threw ${deleterFailure.get}")
      else if (deleteResults.get != Vector(true, true))
        problem = Some(s"trial $index: delete returned ${deleteResults.get}")
      else if (trial.volatileRoots.exists(Files.exists(_)))
        problem = Some(s"trial $index: a deleted root still exists")
      // The trial's own directory, created above inside this spec's freshWorkDir.
      if (!deleter.isAlive) fs.delete(hadoopPath(trial.runDir), true)
      trials += 1
    }
    Outcome(
      label,
      trials,
      (System.nanoTime - start) / 1000000L,
      walks,
      concurrentWalks,
      partialWalks,
      vanishSites.toMap,
      thrown,
      problem,
      masked
    )
  }
}
