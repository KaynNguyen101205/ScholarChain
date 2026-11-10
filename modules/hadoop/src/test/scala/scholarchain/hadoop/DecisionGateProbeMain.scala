package scholarchain.hadoop

import java.nio.file.Paths

// The child main of DecisionRunGateFifoSpec (JOBS.md, "Bounded subprocess tests for the new gates";
// RR section 2.1 item 3). Test classpath only. It runs DecisionRunGate.openDecisionRun once, on the
// run directory given as its one argument, prints the marker `PROBE-START` and then one result line,
// and exits 0. The parent runs it through LocalRunSupervisor.supervise under SupervisorLimits(30 s,
// 5 s), so a gate that opened a FIFO would block here and fail its test by the bound instead of
// hanging the suite.
object DecisionGateProbeMain {

  /** The one line printed: space-separated `name=value` fields, values free of spaces. */
  def line(read: DecisionRunRead, encoding: String): String = {
    def clean(s: String) = s.replace(' ', '_')
    val fields = read match {
      case DecisionRunRead.EncodingUnsupported(e) =>
        Vector("result=ENCODING_UNSUPPORTED", "stop=" + DecisionRunGate.EncodingStop)
      case DecisionRunRead.NotStrict(row, at, _) =>
        Vector("result=NOT_STRICT", "row=" + row.wire, "at=" + clean(at))
      case DecisionRunRead.Absent     => Vector("result=ABSENT")
      case p: DecisionRunRead.Present =>
        val files = p.files.map {
          case a: DecisionListedRead.Absent =>
            clean(a.listed.path) + ":ABSENT:" + a.row.wire
          case f: DecisionListedRead.Present =>
            clean(f.listed.path) + ":PRESENT:" + (if (f.hasListedSha256) "SHA_OK"
                                                  else "SHA_DIFFERS")
        }
        Vector(
          "result=PRESENT",
          "binds=" + DecisionRunGate.binds(read, p.completion.runId, p.completion.snapshot),
          "files=" + (if (files.isEmpty) "-" else files.mkString(","))
        )
    }
    ("PROBE" +: fields :+ ("encoding=" + clean(String.valueOf(encoding)))).mkString(" ")
  }

  def main(args: Array[String]): Unit = {
    require(args.length == 1, "usage: DecisionGateProbeMain <runDir>")
    // A marker before the gate call, so that a child stopped by the bound is known to have started
    // the call (record 328 finding 1). It does not begin with "PROBE ", so it is never a result line.
    println("PROBE-START")
    System.out.flush()
    val read = DecisionRunGate.openDecisionRun(Paths.get(args(0)))
    println(line(read, System.getProperty("sun.jnu.encoding")))
    System.out.flush()
  }
}
