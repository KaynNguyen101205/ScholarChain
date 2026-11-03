package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Paths}

import scala.concurrent.duration._

import scholarchain.domain.RunId
import scholarchain.hadoop._

/** A child JVM main for the process-boundary tests. It runs the public driver once in the mode
  * named by its first argument, prints what the driver returned, and exits with the outcome's exit
  * code. Two modes never run the driver: `hang` waits forever, and `ignore-term` also blocks its
  * own shutdown, so SIGTERM cannot end it.
  *
  * Arguments: mode, input, run root, run ID, heartbeat file or "-".
  */
object AdversarialPipelineChild {

  private def lineCount(path: java.nio.file.Path): Long =
    if (!Files.exists(path)) 0L else Files.readAllLines(path).size.toLong

  /** Holds the driver's first completion check until the stubborn mapper has really started. */
  private final class AfterHeartbeat(inner: JobControl, heartbeat: java.nio.file.Path)
      extends JobControl {
    @volatile private var started = false
    def submit(): Unit = inner.submit()
    def isComplete: Boolean = {
      if (!started) {
        val until = System.nanoTime + 60L * 1000000000L
        while (!Files.exists(heartbeat) && System.nanoTime < until) Thread.sleep(50)
        started = true
      }
      inner.isComplete
    }
    def succeeded: Boolean = inner.succeeded
    def kill(): Unit = inner.kill()
    def jobId: String = inner.jobId
    def finalState: String = inner.finalState
    def counters: Map[String, Map[String, Long]] = inner.counters
  }

  def main(args: Array[String]): Unit = {
    val Array(mode, input, runRoot, runIdText, heartbeatText) = args
    mode match {
      case "hang" =>
        System.out.println("child.mode=hang")
        System.out.flush()
        while (true) Thread.sleep(1000)
      case "ignore-term" =>
        Runtime.getRuntime.addShutdownHook(new Thread(() => Thread.sleep(120000)))
        System.out.println("child.mode=ignore-term")
        System.out.flush()
        while (true) Thread.sleep(1000)
      case _ => ()
    }
    val heartbeat = Paths.get(heartbeatText).toAbsolutePath
    val base = PipelineBounds.design
    val extract = JobNames.Extract
    val (bounds, seams) = mode match {
      case "succeed" | "refuse" => (base, PipelineSeams.production)
      case "fail"               =>
        (
          base,
          AdversarialSeams.forJob(
            extract,
            customize = _.setMapperClass(classOf[AdvThrowingExtractMapper])
          )
        )
      case "bound"   => (base.copy(maxPairsTotal = 0L), PipelineSeams.production)
      case "timeout" =>
        (
          base.copy(deadline = 2.seconds),
          AdversarialSeams.forJob(extract, control = _ => new KillAcknowledgingControl)
        )
      case "unconfirmed" =>
        (
          base.copy(deadline = 2.seconds, killGrace = 1.second),
          AdversarialSeams.forJob(extract, control = _ => new NeverCompletingControl)
        )
      // The deadline covers planning and submission too (design section 8), and this child is a
      // cold JVM that may run beside other suites. 20 s leaves planning and submission far inside
      // it, so the driver reaches its own kill request. AfterHeartbeat holds the first completion
      // check until the mapper has really started, so a late map start cannot skip the kill
      // either. The mapper ignores interrupts for 40 s from its start, which is after the driver
      // returns at the deadline plus at most killGrace, so the proof below still holds: the task
      // outlives the driver, and only the parent's observed exit stops it.
      case "stubborn" =>
        (
          base.copy(deadline = 20.seconds, killGrace = 2.seconds),
          AdversarialSeams.forJob(
            extract,
            control = inner => new AfterHeartbeat(inner, heartbeat),
            customize = { job =>
              job.setMapperClass(classOf[AdvStubbornExtractMapper])
              AdversarialSeams.setConf(job, AdversarialKeys.Heartbeat -> heartbeat.toString)
            }
          )
        )
      // F6: the fifth argument is the directory a fault moves things aside into.
      case f6 if f6.startsWith("f6-") =>
        val fault = PostCommitFault.values
          .find(f => "f6-" + f.wire == f6)
          .getOrElse(throw new IllegalArgumentException("unknown mode " + f6))
        val runDir = Paths
          .get(runRoot)
          .resolve("snapshot=" + DblpAdversarialSupport.Snapshot)
          .resolve("run=" + runIdText)
        (base, PostCommitFaultControl.seams(runDir, heartbeat, fault, _ => ()))
      case other => throw new IllegalArgumentException("unknown mode " + other)
    }
    val runId =
      RunId.parse(runIdText).fold(e => throw new IllegalArgumentException(e.toString), identity)
    val params = PipelineParams(
      input = Paths.get(input),
      evidenceClass = EvidenceClass.Synthetic,
      snapshot = DblpAdversarialSupport.Snapshot,
      runId = runId,
      runRoot = Paths.get(runRoot),
      baseCommit = DblpAdversarialSupport.BaseCommit,
      treeStatement = DblpAdversarialSupport.TreeStatement,
      splitBytes = 1L << 30,
      reducers = 2,
      declarations = None,
      bounds = bounds
    )
    val result = DblpPipeline.run(params, seams)
    System.out.println("outcome=" + result.outcome.wire)
    System.out.println("exitCode=" + result.outcome.exitCode)
    System.out.println("kill.states=" + result.killStates.map(_.wire).mkString(","))
    if (mode == "stubborn") {
      val atReturn = lineCount(heartbeat)
      Thread.sleep(1500)
      System.out.println("heartbeat.atDriverReturn=" + atReturn)
      System.out.println("heartbeat.later=" + lineCount(heartbeat))
    }
    System.out.flush()
    System.exit(result.outcome.exitCode)
  }
}
