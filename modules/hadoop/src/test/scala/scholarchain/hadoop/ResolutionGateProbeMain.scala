package scholarchain.hadoop

import java.nio.file.Paths

import scholarchain.domain.RunId

// The child main of ResolutionGateFifoSpec (JOBS.md, "Bounded subprocess tests for the new gates";
// RR section 2.1 item 3; work order 383, I2b). Test classpath only. It runs the resolution gate once
// on the run directory given as its first argument, prints the marker `PROBE-START` and then one
// result line, and exits 0. The parent runs it through LocalRunSupervisor.supervise under
// SupervisorLimits(30 s, 5 s), so a gate that opened a FIFO would block here and fail its test by
// the bound instead of hanging the suite. Arguments: <runDir> <runId> <snapshot> <mode> [<staged>],
// where mode is `public` (openResolution, ACC), `synthetic` (openResolutionWith under the test-only
// set) or `in-run` (openResolutionInRun under the test-only set, with the staged SHA-256).
object ResolutionGateProbeMain {

  /** The one line printed: space-separated `name=value` fields, values free of spaces. */
  def line(result: Either[ResolutionRefused, ResolutionPublished], encoding: String): String = {
    val fields = result match {
      case Left(r)  => Vector("result=REFUSED", "code=" + r.code.wire)
      case Right(_) => Vector("result=ACCEPTED")
    }
    ("PROBE" +: fields :+ ("encoding=" + String.valueOf(encoding).replace(' ', '_'))).mkString(" ")
  }

  def main(args: Array[String]): Unit = {
    require(
      args.length == 4 || args.length == 5,
      "usage: <runDir> <runId> <snapshot> <mode> [<staged>]"
    )
    val runDir = Paths.get(args(0))
    val runId =
      RunId.parse(args(1)).fold(e => throw new IllegalArgumentException(e.mkString), identity)
    val snapshot = args(2)
    val fs = PipelineTestSupport.localFileSystem
    // A marker before the gate call, so that a child stopped by the bound is known to have started
    // the call. It does not begin with "PROBE ", so it is never a result line.
    println("PROBE-START")
    System.out.flush()
    val result = args(3) match {
      case "public"    => ResolutionGate.openResolution(fs, runDir, runId, snapshot)
      case "synthetic" =>
        ResolutionGate.openResolutionWith(fs, runDir, runId, snapshot, SyntheticPolicyAcceptance)
      case "in-run" =>
        ResolutionGate.openResolutionInRun(
          fs,
          runDir,
          runId,
          snapshot,
          args(4),
          SyntheticPolicyAcceptance
        )
      case other => throw new IllegalArgumentException("unknown mode " + other)
    }
    println(line(result, System.getProperty("sun.jnu.encoding")))
    System.out.flush()
  }
}
