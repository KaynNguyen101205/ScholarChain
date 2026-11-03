package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scala.concurrent.duration._

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

// Coverage item 7, the process boundary: each outcome's exit code as observed by a parent, and the
// four kill states with KILL_CONFIRMED only from an observed child exit.
//
// Specification: design section 8 "Outer, the local harness": LocalRunSupervisor starts a child
// JVM, enforces the process limit with SIGTERM, killGrace, then SIGKILL, and confirms with
// isAlive. KILL_CONFIRMED means the isolated process exit was observed by its parent; only it
// claims that tasks stopped. KILL_ACKNOWLEDGED does not, because task threads may still run.
class DblpProcessAdversarialSpec extends AnyFunSuite {

  private val Main = "scholarchain.adversarial.hadoop.AdversarialPipelineChild"

  private val small = document(
    inproceedings("proc/1", Seq("Proc One", "Proc Two"), "Process One"),
    inproceedings("proc/2", Seq("Proc Three"), "Process Two")
  )

  private final case class Child(
      run: SupervisedRun,
      stdout: String,
      root: Path,
      elapsedMillis: Long
  ) {
    def field(name: String): Option[String] =
      stdout.linesIterator.collectFirst {
        case l if l.startsWith(name + "=") => l.drop(name.length + 1)
      }
    def driverKillStates: Vector[KillState] =
      field("kill.states").toVector.flatMap(_.split(",").filter(_.nonEmpty)).map { w =>
        KillState.values.find(_.wire == w).getOrElse(fail("unknown kill state " + w))
      }
  }

  private def child(
      mode: String,
      bytes: Array[Byte] = small,
      limits: SupervisorLimits = SupervisorLimits(180.seconds, 10.seconds)
  ): Child = {
    val (root, input) = stage("proc-" + mode, "input.xml", bytes)
    val runRoot = root.resolve("runs")
    val runId = freshRunId()
    val jvmTmp = LocalRunSupervisor
      .runDirOf(runRoot, Snapshot, runId.value)
      .resolve(DblpPipeline.JvmTmpDirName)
    val logs = root.resolve("logs")
    val heartbeat = root.resolve("heartbeat.txt")
    val started = System.nanoTime
    val run = LocalRunSupervisor.supervise(
      Main,
      Vector(mode, input.toString, runRoot.toString, runId.value, heartbeat.toString),
      jvmTmp,
      logs,
      limits
    )
    val elapsed = (System.nanoTime - started) / 1000000L
    val out =
      new String(Files.readAllBytes(logs.resolve("child.stdout.txt")), StandardCharsets.UTF_8)
    measure(
      s"process mode=$mode termination=${run.termination.wire} exit=${run.exitCode} " +
        s"recorded=${run.recordedDescendants} survivors=${run.survivors} elapsed=${elapsed}ms " +
        out.linesIterator
          .filter(l =>
            l.startsWith("outcome=") || l.startsWith("kill.") || l.startsWith("heartbeat.")
          )
          .mkString(" ")
    )
    Child(run, out, root, elapsed)
  }

  test("a parent observes each outcome's exit code from a real child JVM") {
    val expected = Vector(
      "succeed" -> 0,
      "refuse" -> 2,
      "fail" -> 3,
      "bound" -> 4,
      "timeout" -> 5,
      "unconfirmed" -> 6
    )
    val observed = expected.map { case (mode, _) =>
      val bytes =
        if (mode == "refuse") utf8(XmlDeclaration + "<dblp>\n<inproceedings key=\"cut\"") else small
      mode -> child(mode, bytes)
    }
    observed.zip(expected).foreach { case ((mode, c), (_, code)) =>
      withClue(mode + ": " + c.stdout) {
        assertResult(Termination.CleanExit)(c.run.termination)
        assertResult(Some(code))(c.run.exitCode)
        assertResult(Some(code.toString))(c.field("exitCode"))
        assert(!c.driverKillStates.contains(KillState.KillConfirmed))
      }
    }
    assertResult(Vector(KillState.KillRequested, KillState.KillAcknowledged))(
      observed(4)._2.driverKillStates
    )
    assertResult(Vector(KillState.KillRequested, KillState.KillUnconfirmed))(
      observed(5)._2.driverKillStates
    )
  }

  test(
    "KILL_CONFIRMED comes only from the parent's observed exit, after tasks outlived the driver"
  ) {
    val c = child("stubborn")
    val heartbeat = c.root.resolve("heartbeat.txt")
    withClue(c.stdout) {
      assertResult(Termination.CleanExit)(c.run.termination)
      val code = c.run.exitCode.getOrElse(fail("no exit code"))
      assert(
        code == RunOutcome.TimedOut.exitCode || code == RunOutcome.TimedOutKillUnconfirmed.exitCode,
        code
      )
      val driver = c.driverKillStates
      assert(driver.headOption.contains(KillState.KillRequested), driver)
      assert(
        !driver.contains(KillState.KillConfirmed),
        "the driver claimed a confirmation it cannot have"
      )
      // The stubborn task thread kept running after the driver returned, whatever the driver said.
      val atReturn = c.field("heartbeat.atDriverReturn").get.toLong
      val later = c.field("heartbeat.later").get.toLong
      assert(atReturn > 0L && later > atReturn, s"heartbeat $atReturn then $later")
      // After the parent saw the exit, nothing writes the heartbeat any more.
      val afterExit = Files.readAllLines(heartbeat).size
      Thread.sleep(1500)
      assertResult(afterExit)(Files.readAllLines(heartbeat).size)
      assert(c.run.processStopped)
      assertResult(driver :+ KillState.KillConfirmed)(c.run.confirmedKillStates(driver))
    }
  }

  test("the process limit: SIGTERM ends a plain hang, SIGKILL ends a child that blocks SIGTERM") {
    val limits = SupervisorLimits(3.seconds, 2.seconds)
    val hang = child("hang", limits = limits)
    assertResult(Termination.TerminatedAfterTerm)(hang.run.termination)
    assertResult(0)(hang.run.survivors)
    assert(hang.run.processStopped)
    val stubborn = child("ignore-term", limits = limits)
    assertResult(Termination.TerminatedAfterKill)(stubborn.run.termination)
    assertResult(0)(stubborn.run.survivors)
    assert(stubborn.run.processStopped)
    // The supervisor waited the limit, then at least one grace before SIGKILL.
    assert(stubborn.elapsedMillis >= 3000L + 2000L - 200L, stubborn.elapsedMillis)
    val requested = Vector(KillState.KillRequested)
    assertResult(requested :+ KillState.KillConfirmed)(stubborn.run.confirmedKillStates(requested))
  }

  test("a process that cannot be seen to end gives TERMINATION_UNCONFIRMED and KILL_UNCONFIRMED") {
    final class Immortal extends ProcessView {
      var terms = 0
      var forces = 0
      def isAlive: Boolean = true
      def term(): Unit = terms += 1
      def force(): Unit = forces += 1
      def awaitExit(wait: FiniteDuration): Boolean = {
        Thread.sleep(math.min(wait.toMillis, 50L)); false
      }
      def descendants: Vector[ProcessView] = Vector.empty
      def exitCode: Option[Int] = None
    }
    val immortal = new Immortal
    val run = LocalRunSupervisor.enforce(immortal, SupervisorLimits(10.millis, 10.millis))
    assertResult(Termination.TerminationUnconfirmed)(run.termination)
    assertResult(1)(run.survivors)
    assert(!run.processStopped)
    assertResult(1)(immortal.terms)
    assertResult(1)(immortal.forces)
    val requested = Vector(KillState.KillRequested)
    assertResult(requested :+ KillState.KillUnconfirmed)(run.confirmedKillStates(requested))
  }

  // A child whose working directory is its own empty directory under modules/hadoop/target, so a
  // path the driver resolves against the working directory lands where this test can see it,
  // and never in the repository root. The design puts every scratch path under the run directory.
  test("a space or a comma in a run path: run or refused, and nothing outside the run directory") {
    val cases = Vector(
      ("input with a space", "in put.xml", "runs"),
      ("input with a comma", "in,put.xml", "runs"),
      ("run root with a space", "input.xml", "run root"),
      ("run root with a comma", "input.xml", "run,root")
    )
    val observed = cases.map { case (name, inputName, runRootName) =>
      val (root, input) = stage("proc-path", inputName, small)
      val runRoot = root.resolve(runRootName)
      val runId = freshRunId()
      val jvmTmp =
        LocalRunSupervisor
          .runDirOf(runRoot, Snapshot, runId.value)
          .resolve(DblpPipeline.JvmTmpDirName)
      Files.createDirectories(jvmTmp)
      val cwd = Files.createDirectories(root.resolve("cwd"))
      val logs = Files.createDirectories(root.resolve("logs"))
      val args = Vector("succeed", input.toString, runRoot.toString, runId.value, "-")
      val builder = new ProcessBuilder(
        scala.jdk.CollectionConverters
          .SeqHasAsJava(LocalRunSupervisor.command(Main, args, jvmTmp))
          .asJava
      )
      builder.directory(cwd.toFile)
      builder.redirectOutput(logs.resolve("child.stdout.txt").toFile)
      builder.redirectError(logs.resolve("child.stderr.txt").toFile)
      val process = builder.start()
      process.getOutputStream.close()
      val run = LocalRunSupervisor.enforce(
        new JavaProcessView(process.toHandle, Some(process)),
        SupervisorLimits(180.seconds, 10.seconds)
      )
      val stray = regularFiles(cwd).map(cwd.relativize(_).toString) ++
        entryNames(cwd).toVector.map("entry:" + _)
      val out = fileText(logs.resolve("child.stdout.txt"))
      measure(
        s"path case=$name exit=${run.exitCode} cwdEntries=${entryNames(cwd).toVector.sorted} " +
          out.linesIterator.filter(_.startsWith("outcome=")).mkString
      )
      (name, run, stray)
    }
    // Every case is judged before the test fails, so one defect does not hide another.
    val problems = observed.flatMap { case (name, run, stray) =>
      val exit =
        if (
          run.termination == Termination.CleanExit && (run.exitCode.contains(0) || run.exitCode
            .contains(2))
        )
          Vector.empty
        else Vector(s"$name: ${run.termination.wire} exit ${run.exitCode}, expected 0 or 2")
      val written =
        if (stray.isEmpty) Vector.empty
        else Vector(s"$name: written relative to the working directory: $stray")
      exit ++ written
    }
    assertResult(Vector.empty)(problems)
  }

  test("an exit with no kill request adds no kill state") {
    val clean = SupervisedRun(Termination.CleanExit, Some(0), 0, 0)
    assertResult(Vector.empty)(clean.confirmedKillStates(Vector.empty))
    val after = SupervisedRun(Termination.TerminatedAfterKill, Some(137), 0, 0)
    assertResult(Vector.empty)(after.confirmedKillStates(Vector.empty))
  }
}
