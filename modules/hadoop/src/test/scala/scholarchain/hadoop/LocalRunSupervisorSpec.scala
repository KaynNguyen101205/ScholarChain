package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.concurrent.duration.*

import org.apache.hadoop.mapreduce.Job
import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.RunIdAllocator

import DblpTestSupport.*
import PipelineTestSupport.*

// Mains for the child JVMs of the specs below. Each is bounded, so a missed signal cannot leak one.

object SleepingChild {
  def main(args: Array[String]): Unit = {
    println("ready")
    Thread.sleep(30000L)
  }
}

object ExitingChild {
  def main(args: Array[String]): Unit = System.exit(args.head.toInt)
}

// Ignores SIGTERM, through the unsupported signal API, by reflection, so it compiles with -release.
object TermIgnoringChild {
  def main(args: Array[String]): Unit = {
    val signal = Class.forName("sun.misc.Signal")
    val handler = Class.forName("sun.misc.SignalHandler")
    val ignore = handler.getField("SIG_IGN").get(null)
    signal
      .getMethod("handle", signal, handler)
      .invoke(null, signal.getConstructor(classOf[String]).newInstance("TERM"), ignore)
    println("ready")
    System.out.flush()
    Thread.sleep(30000L)
  }
}

// Leaves a descendant behind: this JVM dies on SIGTERM and its child does not.
object SpawningChild {
  def main(args: Array[String]): Unit = {
    new ProcessBuilder("sleep", "20").start()
    println("ready")
    System.out.flush()
    Thread.sleep(30000L)
  }
}

// The pipeline with a mapper that ignores interrupts. After the driver returns, it reports whether
// that mapper's thread is still running, then leaves through System.exit.
object StubbornPipelineChild {
  def main(args: Array[String]): Unit = {
    val arguments =
      RunnerArguments.parse(args).fold(m => throw new IllegalArgumentException(m), identity)
    val runDir =
      LocalRunSupervisor.runDirOf(arguments.runRoot, arguments.snapshot, arguments.runId.value)
    val heartbeat = runDir.resolve("heartbeat")
    def beats: Long = if (Files.exists(heartbeat)) Files.size(heartbeat) else 0L
    // The driver's first look at the job waits, bounded, until the stubborn task has started. Then
    // the deadline passes while that task runs. The deadline also covers planning and submission,
    // so 10 s leaves room for a slow JVM start, and it still ends well inside the task's 25 s.
    val seams = PipelineSeams(
      control = (job: Job) =>
        new HadoopJobControl(job) {
          private var started = job.getJobName != JobNames.Extract
          override def isComplete: Boolean = {
            val limit = System.nanoTime + 60.seconds.toNanos
            while (!started && System.nanoTime - limit < 0L) {
              started = beats > 0L
              if (!started) Thread.sleep(50L)
            }
            super.isComplete
          }
        },
      customize = (name, job: Job) =>
        if (name == JobNames.Extract) {
          job.setMapperClass(classOf[StubbornExtractMapper])
          job.getConfiguration.set(StubbornExtractMapper.HeartbeatKey, heartbeat.toString)
        }
    )
    val result = DblpPipeline.run(
      arguments.params.copy(bounds = arguments.bounds.copy(deadline = 10.seconds)),
      seams
    )
    val atReturn = beats
    Thread.sleep(1000L)
    val later = beats
    LocalPipelineChild.print(result, System.out)
    println("heartbeat.at.return=" + atReturn)
    println("heartbeat.later=" + later)
    System.out.flush()
    System.exit(result.outcome.exitCode)
  }
}

class LocalRunSupervisorSpec extends AnyFunSuite {

  private def child(name: String): String = "scholarchain.hadoop." + name

  private def supervise(
      label: String,
      mainClass: String,
      limits: SupervisorLimits,
      arguments: Vector[String] = Vector.empty
  ): (SupervisedRun, Path) = {
    val root = freshRoot("supervise-" + label)
    val run = LocalRunSupervisor.supervise(
      child(mainClass),
      arguments,
      root.resolve("tmp"),
      root.resolve("logs"),
      limits
    )
    (run, root.resolve("logs"))
  }

  private def text(path: Path): String =
    new String(Files.readAllBytes(path), StandardCharsets.UTF_8)

  private val fast = SupervisorLimits(5.seconds, 1.second)

  test("the child class path needs no build change, and holds no sbt jar") {
    val entries = ChildClasspath.resolve(classOf[JavaProcessView])
    assert(entries.exists(_.contains("test-classes")), entries)
    assert(entries.exists(_.contains("hadoop-client-api")), entries)
    assert(entries.exists(_.contains("hadoop-client-runtime")), entries)
    assert(entries.exists(_.contains("scala-library")), entries)
    assert(!entries.exists(_.contains(".sbt/boot")), entries)
    assert(!entries.exists(_.contains("sbt-launch")), entries)
  }

  test("a clean exit keeps its exit code, and the parent saw the process stop") {
    val (run, _) = supervise("clean", "ExitingChild", fast, Vector("3"))
    assertResult(Termination.CleanExit)(run.termination)
    assertResult(Some(3))(run.exitCode)
    assert(run.processStopped)
  }

  /** A Process whose exit the JDK has not yet recorded (record 713; the seam of
    * tests/adversarial/hadoop/tools/JavaProcessViewExitCodeProbe.java): alive, with no exit value,
    * until it is waited on, as JDK 17's ProcessImpl is between the handle's exit and its own
    * `hasExited` stage.
    */
  private final class LateRecordedProcess(code: Int) extends Process {
    private var recorded = false
    def getOutputStream: java.io.OutputStream = java.io.OutputStream.nullOutputStream()
    def getInputStream: java.io.InputStream = java.io.InputStream.nullInputStream()
    def getErrorStream: java.io.InputStream = java.io.InputStream.nullInputStream()
    def waitFor(): Int = synchronized { recorded = true; code }
    override def waitFor(timeout: Long, unit: java.util.concurrent.TimeUnit): Boolean =
      synchronized { recorded = true; true }
    def exitValue(): Int = synchronized {
      if (!recorded) throw new IllegalThreadStateException("process hasn't exited")
      code
    }
    override def isAlive: Boolean = synchronized(!recorded)
    def destroy(): Unit = ()
  }

  test(
    "record 713: an exited handle with a Process whose exit is not yet recorded keeps its code"
  ) {
    val real = new ProcessBuilder("/bin/sh", "-c", "exit 0")
      .redirectOutput(ProcessBuilder.Redirect.DISCARD)
      .redirectError(ProcessBuilder.Redirect.DISCARD)
      .start()
    real.getOutputStream.close()
    real.waitFor()
    val exited = real.toHandle
    assert(!exited.isAlive)
    // The view waits on the Process itself before it reads the exit value.
    val view = new JavaProcessView(exited, Some(new LateRecordedProcess(7)))
    assert(view.awaitExit(5.seconds))
    assertResult(Some(7))(view.exitCode)
    // And so does the supervisor: a clean exit keeps its code.
    val run = LocalRunSupervisor.enforce(
      new JavaProcessView(exited, Some(new LateRecordedProcess(7))),
      SupervisorLimits(5.seconds, 5.seconds)
    )
    assertResult(Termination.CleanExit)(run.termination)
    assertResult(Some(7))(run.exitCode)
    assert(run.processStopped)
  }

  test("past the limit, SIGTERM ends a child, with no force") {
    val limits = SupervisorLimits(2.seconds, 5.seconds)
    val (run, logs) = supervise("term", "SleepingChild", limits)
    assertResult(Termination.TerminatedAfterTerm, text(logs.resolve("child.stderr.txt")))(
      run.termination
    )
    assert(run.processStopped)
  }

  test("a child that ignores SIGTERM ends by force, after killGrace") {
    val limits = SupervisorLimits(3.seconds, 1.second)
    val (run, logs) = supervise("force", "TermIgnoringChild", limits)
    assert(text(logs.resolve("child.stdout.txt")).contains("ready"), "the handler was installed")
    assertResult(Termination.TerminatedAfterKill)(run.termination)
    assert(run.processStopped)
    assertResult(0)(run.survivors)
  }

  test("a descendant recorded before signalling is confirmed gone, not assumed gone") {
    val limits = SupervisorLimits(3.seconds, 1.second)
    val (run, logs) = supervise("descendant", "SpawningChild", limits)
    assert(text(logs.resolve("child.stdout.txt")).contains("ready"))
    assertResult(1)(run.recordedDescendants)
    assertResult(Termination.TerminatedAfterKill)(run.termination)
    assertResult(0)(run.survivors)
  }

  // A process that cannot be killed, which no real test can produce.
  private final class Unkillable extends ProcessView {
    var terms = 0
    var forces = 0
    def isAlive: Boolean = true
    def term(): Unit = terms += 1
    def force(): Unit = forces += 1
    def awaitExit(wait: FiniteDuration): Boolean = false
    def descendants: Vector[ProcessView] = Vector.empty
    def exitCode: Option[Int] = None
  }

  test("a process that survives SIGKILL is TERMINATION_UNCONFIRMED, after both signals") {
    val process = new Unkillable
    val run = LocalRunSupervisor.enforce(process, SupervisorLimits(1.milli, 1.milli))
    assertResult(Termination.TerminationUnconfirmed)(run.termination)
    assertResult(1)(process.terms)
    assertResult(1)(process.forces)
    assertResult(1)(run.survivors)
    assert(!run.processStopped)
  }

  test("KILL_CONFIRMED needs a kill request and an observed exit, and nothing else gives it") {
    val requested = Vector(KillState.KillRequested, KillState.KillAcknowledged)
    val stopped = SupervisedRun(Termination.CleanExit, Some(5), 0, 0)
    assertResult(requested :+ KillState.KillConfirmed)(stopped.confirmedKillStates(requested))
    assertResult(Vector.empty)(stopped.confirmedKillStates(Vector.empty))
    val alive = SupervisedRun(Termination.TerminationUnconfirmed, None, 0, 1)
    assertResult(requested :+ KillState.KillUnconfirmed)(alive.confirmedKillStates(requested))
  }

  private def arguments(root: Path, input: Path): RunnerArguments =
    RunnerArguments
      .parse(
        Array(
          "--input",
          input.toString,
          "--evidence-class",
          "SYNTHETIC",
          "--snapshot",
          "child-test",
          "--base-commit",
          baseCommit,
          "--tree-statement",
          treeStatement,
          "--run-root",
          root.resolve("runs").toString,
          "--log-dir",
          root.resolve("logs").toString,
          "--process-limit-seconds",
          "120",
          "--kill-grace-seconds",
          "5"
        )
      )
      .fold(m => throw new AssertionError(m), identity)

  test("a real pipeline runs in a child JVM, and its temporary directory is in the run directory") {
    val root = freshRoot("child-run")
    val parsed = arguments(root, repositoryRoot.resolve(fixture))
    val run = LocalPipelineRunner.supervise(parsed, "scholarchain.hadoop.LocalPipelineChild")
    val stdout = text(parsed.logDir.resolve("child.stdout.txt"))
    assertResult(Termination.CleanExit, stdout + text(parsed.logDir.resolve("child.stderr.txt")))(
      run.termination
    )
    assertResult(Some(0))(run.exitCode)
    assert(stdout.contains("outcome=SUCCEEDED"), stdout)
    // dblp-slice-v2 accepts the fixture's two articles, so the pair budget is 7 (24 A-5).
    assert(stdout.contains("pair.budget=7"), stdout)
    val runDir =
      LocalRunSupervisor.runDirOf(parsed.runRoot, parsed.snapshot, parsed.runId.value)
    assert(Files.isDirectory(runDir.resolve(DblpPipeline.JvmTmpDirName)))
    assert(
      PublicationGate
        .openPairs(localFileSystem, hadoopPath(runDir), parsed.runId, parsed.snapshot)
        .isRight
    )
  }

  test("a stubborn mapper: the job's acknowledgement is not confirmation, the parent's exit is") {
    val root = freshRoot("stubborn")
    val input = writeInput(root, "input.xml", utf8(doc(inproceedings("a/1"))))
    val parsed = arguments(root, input)
    val run = LocalPipelineRunner.supervise(parsed, child("StubbornPipelineChild"))
    val stdout = text(parsed.logDir.resolve("child.stdout.txt"))
    def value(name: String): String =
      stdout.linesIterator.find(_.startsWith(name + "=")).map(_.drop(name.length + 1)).getOrElse {
        fail(name + " is missing: " + stdout + text(parsed.logDir.resolve("child.stderr.txt")))
      }

    // The child's driver: the deadline passed and a kill was requested. Under load the job may not
    // report complete within killGrace, and design section 8 then gives outcome 6, not 5. Either
    // outcome must come with its own kill states and exit code, and neither may claim confirmation.
    val outcomes = Map(
      "TIMED_OUT" -> (5, "KILL_REQUESTED,KILL_ACKNOWLEDGED"),
      "TIMED_OUT_KILL_UNCONFIRMED" -> (6, "KILL_REQUESTED,KILL_UNCONFIRMED")
    )
    val outcome = value("outcome")
    assert(outcomes.contains(outcome), stdout)
    val (exitCode, killStates) = outcomes(outcome)
    assertResult(killStates)(value("kill.states"))
    assert(!stdout.contains("KILL_CONFIRMED"), stdout)

    // Neither the acknowledgement nor its absence proved anything: the task thread kept running
    // after the driver returned.
    assert(value("heartbeat.later").toLong > value("heartbeat.at.return").toLong, stdout)

    // Only the parent, which saw the process end, can confirm.
    assertResult(Termination.CleanExit)(run.termination)
    assertResult(Some(exitCode))(run.exitCode)
    val driverStates =
      killStates.split(",").toVector.map(wire => KillState.values.find(_.wire == wire).get)
    assert(!driverStates.contains(KillState.KillConfirmed))
    assertResult(driverStates :+ KillState.KillConfirmed)(run.confirmedKillStates(driverStates))

    // And the exit really did end it: the heartbeat stops growing.
    val runDir =
      LocalRunSupervisor.runDirOf(parsed.runRoot, parsed.snapshot, parsed.runId.value)
    val heartbeat = runDir.resolve("heartbeat")
    val atExit = Files.size(heartbeat)
    Thread.sleep(500L)
    assertResult(atExit)(Files.size(heartbeat))
  }

  test("a child past the process limit is ended by the parent, and the run stays unpublished") {
    val root = freshRoot("process-limit")
    val input = writeInput(root, "input.xml", utf8(doc(inproceedings("a/1"))))
    val parsed = arguments(root, input).copy(processLimit = 3.seconds, killGrace = 2.seconds)
    val run = LocalPipelineRunner.supervise(parsed, child("HangingPipelineChild"))
    assert(run.termination != Termination.CleanExit, run)
    assert(run.processStopped, run)
    val runDir =
      LocalRunSupervisor.runDirOf(parsed.runRoot, parsed.snapshot, parsed.runId.value)
    assert(!Files.exists(runDir.resolve(PublicationLayout.RunCompletionFile)))
  }

  test("arguments: the evidence class, snapshot and base commit have no default") {
    val root = freshRoot("arguments").toString + "/x"
    val valid = Vector(
      "--input" -> "a.xml",
      "--evidence-class" -> "SYNTHETIC",
      "--snapshot" -> "s",
      "--base-commit" -> "c",
      "--tree-statement" -> "t",
      "--run-root" -> root
    )
    def parse(pairs: Vector[(String, String)]) =
      RunnerArguments.parse(pairs.flatMap { case (a, b) => Vector(a, b) }.toArray)
    assert(parse(valid).isRight)
    valid.foreach { case (name, _) =>
      assert(parse(valid.filterNot(_._1 == name)).isLeft, name)
    }
    assert(parse(valid.updated(1, "--evidence-class" -> "OTHER")).isLeft)
    assert(parse(valid.updated(5, "--run-root" -> "/somewhere/else")).isLeft)
    assert(RunnerArguments.parse(Array("--input")).isLeft)
  }

  test("a child's JVM writes no performance file to the shared temporary directory") {
    val command =
      LocalRunSupervisor.command("x", Vector.empty, Paths.get("/tmp-under-test"))
    assert(command.contains("-XX:-UsePerfData"))
    assert(command.contains("-Djava.io.tmpdir=/tmp-under-test"))
  }

  test(
    "F3: a snapshot label that is not path-safe is refused by the harness, with nothing written"
  ) {
    val root = freshRoot("f3-snapshot")
    val escape = "x/../../../../../../../tmp/scholarchain-f3-escape-" + System.nanoTime
    Vector(escape, "a b", "..", "-x", "a,b", "").foreach { label =>
      val parsed = RunnerArguments.parse(
        Array(
          "--input",
          root.resolve("input.xml").toString,
          "--evidence-class",
          "SYNTHETIC",
          "--snapshot",
          label,
          "--base-commit",
          baseCommit,
          "--tree-statement",
          treeStatement,
          "--run-root",
          root.resolve("runs").toString
        )
      )
      assert(parsed.isLeft, label)
    }
    assert(!Files.exists(root), "parsing wrote nothing")
    assert(!Files.exists(Paths.get("/tmp").resolve(escape.split("/").last)))
  }

  test("F3: the supervisor creates no jvm-tmp or log directory outside the target") {
    val target = RunnerArguments.targetRoot
    val outside = "scholarchain-f3-outside-" + System.nanoTime
    val escaping = target.resolve("a/../../../../tmp").resolve(outside)
    val inside = freshRoot("f3-inside")
    def attempt(jvmTmp: Path, logs: Path): String =
      intercept[IllegalArgumentException](
        LocalRunSupervisor.supervise("x", Vector.empty, jvmTmp, logs, fast)
      ).getMessage
    assert(attempt(escaping, inside.resolve("logs")).contains("jvm-tmp"))
    assert(attempt(inside.resolve("tmp"), escaping).contains("log directory"))
    assert(attempt(target, inside.resolve("logs")).contains("is not under"))
    assert(!Files.exists(escaping.normalize))
    assert(!Files.exists(inside), "the inside directory was not created either")
  }

  test("F3: a link inside the target that leads outside it is refused, by its real path") {
    val root = Files.createDirectories(freshRoot("f3-link"))
    val link = Files.createSymbolicLink(root.resolve("link"), Paths.get("/tmp"))
    val through = link.resolve("scholarchain-f3-through-" + System.nanoTime)
    val message = intercept[IllegalArgumentException](
      LocalRunSupervisor.supervise("x", Vector.empty, through, root.resolve("logs"), fast)
    ).getMessage
    assert(message.contains("resolves outside"), message)
    assert(!Files.exists(through))
    assert(!Files.exists(root.resolve("logs")))
  }

  test("run IDs in a child are fixed by the parent") {
    val root = freshRoot("run-id")
    val parsed = arguments(root, repositoryRoot.resolve(fixture))
    val id = new RunIdAllocator().allocate()
    val again = RunnerArguments.parse(parsed.copy(runId = id).childArguments.toArray)
    assertResult(Right(id))(again.map(_.runId))
  }
}

// A pipeline that hangs in its mapper, under a deadline far past the process limit.
object HangingPipelineChild {
  def main(args: Array[String]): Unit = {
    val arguments =
      RunnerArguments.parse(args).fold(m => throw new IllegalArgumentException(m), identity)
    val seams = PipelineSeams.production.copy(customize =
      (name, job: Job) =>
        if (name == JobNames.Extract) job.setMapperClass(classOf[SlowExtractMapper])
    )
    LocalPipelineChild.runAndExit(arguments, seams)
  }
}
