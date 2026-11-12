package scholarchain.hadoop

import java.io.File
import java.net.{URL, URLClassLoader}
import java.nio.file.{Files, Path, Paths}
import java.util.concurrent.TimeUnit

import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*

// The outer limit of a local run, on the Test classpath, so it never enters the job jar.
//
// The offline wrapper's timeout sends one SIGTERM through unshare, sh, sbt and java, and proves
// nothing about any of them. This class is the isolated process boundary instead: it starts the
// pipeline in a child JVM and enforces the process limit from outside. It alone can claim that task
// threads stopped, because it observes the process exit.

/** How a supervised child ended. */
enum Termination(val wire: String) {

  /** The child exited by itself within the process limit. */
  case CleanExit extends Termination("CLEAN_EXIT")
  case TerminatedAfterTerm extends Termination("TERMINATED_AFTER_TERM")
  case TerminatedAfterKill extends Termination("TERMINATED_AFTER_KILL")

  /** After SIGKILL and a grace period, something recorded is still alive, or cannot be shown dead.
    */
  case TerminationUnconfirmed extends Termination("TERMINATION_UNCONFIRMED")
}

/** The process operations the supervisor uses. A seam, so that an unkillable process can be tested.
  */
trait ProcessView {
  def isAlive: Boolean
  def term(): Unit
  def force(): Unit

  /** True when the process ended within the wait. */
  def awaitExit(wait: FiniteDuration): Boolean
  def descendants: Vector[ProcessView]
  def exitCode: Option[Int]
}

final class JavaProcessView(handle: ProcessHandle, process: Option[Process]) extends ProcessView {
  def isAlive: Boolean = handle.isAlive
  def term(): Unit = handle.destroy()
  def force(): Unit = handle.destroyForcibly()

  /** With a Process, waits on the Process itself (record 713): on JDK 17 the handle's `onExit` and
    * the stage that records the Process's exit are unordered, so after the handle reports the exit
    * the Process can still be alive with no exit value. `waitFor` returns only once the Process has
    * recorded its exit, so `exitCode` is then readable. Without a Process (a descendant), the
    * handle is all there is.
    */
  def awaitExit(wait: FiniteDuration): Boolean =
    process match {
      case Some(p) => p.waitFor(wait.toNanos, TimeUnit.NANOSECONDS)
      case None    =>
        try {
          handle.onExit.get(wait.toMillis, TimeUnit.MILLISECONDS)
          true
        } catch { case _: java.util.concurrent.TimeoutException => !handle.isAlive }
    }

  def descendants: Vector[ProcessView] =
    handle.descendants.iterator.asScala.map(new JavaProcessView(_, None)).toVector

  def exitCode: Option[Int] = process.filterNot(_.isAlive).map(_.exitValue)
}

/** What the parent observed.
  *
  * @param recordedDescendants
  *   descendants recorded just before the first signal.
  * @param survivors
  *   how many of the child and those descendants were alive at the end.
  */
final case class SupervisedRun(
    termination: Termination,
    exitCode: Option[Int],
    recordedDescendants: Int,
    survivors: Int
) {

  /** The parent saw the process end, and everything it recorded is gone. */
  def processStopped: Boolean = survivors == 0 && termination != Termination.TerminationUnconfirmed

  /** The driver's kill states plus what only this parent can say. `KILL_CONFIRMED` is added when a
    * kill was requested and the exit was observed here, and never otherwise.
    */
  def confirmedKillStates(driver: Vector[KillState]): Vector[KillState] =
    if (!driver.contains(KillState.KillRequested)) driver
    else if (processStopped) driver :+ KillState.KillConfirmed
    else driver :+ KillState.KillUnconfirmed
}

/** The class path for a child JVM, using what this JVM already has. No build change is needed.
  *
  * Under plain `java -cp`, `java.class.path` is the class path. Under sbt it names only the
  * launcher, so the path comes from sbt's class loader layers: nearest first, ending at the layer
  * that holds the Scala library, because the layers above it are sbt's own.
  */
object ChildClasspath {

  private def fileOf(url: URL): String = Paths.get(url.toURI).toString

  def resolve(anchor: Class[?]): Vector[String] = {
    val own = fileOf(anchor.getProtectionDomain.getCodeSource.getLocation)
    val declared = sys.props
      .getOrElse("java.class.path", "")
      .split(File.pathSeparator)
      .toVector
      .filter(_.nonEmpty)
    if (declared.contains(own)) declared else fromLoaders(anchor.getClassLoader)
  }

  private def fromLoaders(start: ClassLoader): Vector[String] = {
    val out = Vector.newBuilder[String]
    var loader = start
    var done = false
    while (!done && loader != null) {
      loader match {
        case urls: URLClassLoader =>
          val files = urls.getURLs.toVector.filter(_.getProtocol == "file").map(fileOf)
          out ++= files
          done = files.exists(_.contains("scala-library"))
        case _ => ()
      }
      loader = loader.getParent
    }
    if (!done)
      throw new IllegalStateException("no class loader layer holds the Scala library")
    out.result().distinct
  }
}

/** The limits of one supervised run. */
final case class SupervisorLimits(processLimit: FiniteDuration, killGrace: FiniteDuration)

object LocalRunSupervisor {

  /** The design's values, for bounded local testing only. */
  val designLimits: SupervisorLimits = SupervisorLimits(600.seconds, 10.seconds)

  /** Waits up to the process limit. Past it: record the descendants, SIGTERM, wait `killGrace`,
    * then SIGKILL to whatever recorded is still alive, wait `killGrace`, and confirm with
    * `isAlive`.
    */
  def enforce(child: ProcessView, limits: SupervisorLimits): SupervisedRun =
    if (child.awaitExit(limits.processLimit))
      SupervisedRun(Termination.CleanExit, child.exitCode, 0, 0)
    else {
      val recorded = child.descendants
      val everything = child +: recorded
      def alive = everything.filter(_.isAlive)
      child.term()
      child.awaitExit(limits.killGrace)
      if (alive.isEmpty)
        SupervisedRun(Termination.TerminatedAfterTerm, child.exitCode, recorded.size, 0)
      else {
        alive.foreach(_.force())
        everything.foreach(_.awaitExit(limits.killGrace))
        val survivors = alive.size
        val termination =
          if (survivors == 0) Termination.TerminatedAfterKill
          else Termination.TerminationUnconfirmed
        SupervisedRun(termination, child.exitCode, recorded.size, survivors)
      }
    }

  /** The bare JVM command of a child. `-XX:-UsePerfData` keeps the JVM from writing its performance
    * file to the shared temporary directory.
    */
  def command(mainClass: String, arguments: Vector[String], jvmTmp: Path): Vector[String] = {
    val java = Paths.get(sys.props("java.home"), "bin", "java").toString
    val classpath =
      ChildClasspath.resolve(classOf[JavaProcessView]).mkString(File.pathSeparator)
    Vector(
      java,
      "-Xmx1g",
      "-XX:-UsePerfData",
      "-Dfile.encoding=UTF-8",
      "-Djava.io.tmpdir=" + jvmTmp,
      "-cp",
      classpath,
      mainClass
    ) ++ arguments
  }

  /** Starts a child with `jvmTmp` as its working and temporary directory, sends its output to two
    * files in `logDir`, and enforces the limits. `environment` (Phase 5A, JOBS.md "Bounded
    * subprocess tests for the new gates") is put into the child's inherited environment, each entry
    * replacing a variable of that name; it is empty by default, so every existing caller starts its
    * child exactly as before. The decision-run probes pass `LC_ALL=C.UTF-8`.
    */
  def supervise(
      mainClass: String,
      arguments: Vector[String],
      jvmTmp: Path,
      logDir: Path,
      limits: SupervisorLimits,
      environment: Map[String, String] = Map.empty
  ): SupervisedRun = {
    // Both directories are checked before anything is created, normalized and by the real path of
    // their nearest existing ancestor, so `..` segments or a link cannot lead outside the target.
    Vector("jvm-tmp" -> jvmTmp, "log directory" -> logDir).foreach { case (role, path) =>
      containmentProblem(path).foreach(problem =>
        throw new IllegalArgumentException(s"the $role $problem")
      )
    }
    Files.createDirectories(jvmTmp)
    Files.createDirectories(logDir)
    val builder = new ProcessBuilder(command(mainClass, arguments, jvmTmp).asJava)
    builder.directory(jvmTmp.toFile)
    environment.foreach { case (name, value) => builder.environment().put(name, value) }
    builder.redirectOutput(logDir.resolve("child.stdout.txt").toFile)
    builder.redirectError(logDir.resolve("child.stderr.txt").toFile)
    val process = builder.start()
    process.getOutputStream.close()
    enforce(new JavaProcessView(process.toHandle, Some(process)), limits)
  }

  /** None when `path`, normalized, lies strictly under `modules/hadoop/target`, and so does the
    * real path of its nearest existing ancestor. Otherwise the reason. Nothing is written.
    */
  def containmentProblem(path: Path): Option[String] = {
    val root = RunnerArguments.targetRoot.toAbsolutePath.normalize
    val normalized = path.toAbsolutePath.normalize
    if (normalized == root || !normalized.startsWith(root))
      Some(s"$normalized is not under $root")
    else {
      val existing = Iterator
        .iterate(normalized)(_.getParent)
        .takeWhile(_ != null)
        .find(p => Files.exists(p, java.nio.file.LinkOption.NOFOLLOW_LINKS))
      existing match {
        case None                                => Some(s"$normalized has no existing ancestor")
        case Some(found) if !Files.exists(found) =>
          Some(s"$normalized meets a link that resolves nowhere at $found")
        case Some(found) =>
          val real = found.toRealPath()
          if (real.startsWith(root.toRealPath())) None
          else Some(s"$normalized resolves outside $root at $real")
      }
    }
  }

  /** The run directory's fixed path, which a parent needs before the child exists. */
  def runDirOf(runRoot: Path, snapshot: String, runId: String): Path =
    runRoot.resolve("snapshot=" + snapshot).resolve("run=" + runId)
}
