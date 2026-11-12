// Diagnostic probe for work order 5A-TE-PROMOTE (708) item 2, not part of any sbt source root.
//
// It replays the order of operations in modules/hadoop/src/test/scala/scholarchain/hadoop/
// LocalRunSupervisor.scala (JavaProcessView): start a child, wait on ProcessHandle.onExit() of
// process.toHandle(), then read the exit code as `process.isAlive ? None : Some(exitValue)`. It
// counts how often that read sees no exit code even though onExit() already completed, and compares
// two orderings that wait on the Process itself (Process.waitFor and Process.onExit).
//
// Usage, writing nothing to disk:
//   /usr/lib/jvm/java-17-openjdk-amd64/bin/java -XX:-UsePerfData \
//     tests/adversarial/hadoop/tools/ProcessExitRaceProbe.java <iterations> <sleepSeconds> [spinners]
// `spinners` daemon threads busy-loop for the whole run, to load the CPU as a parallel `sbt check`
// does; 0 by default.
import java.util.concurrent.TimeUnit;

public final class ProcessExitRaceProbe {
  private static Process start(String sleepSeconds) throws Exception {
    Process p = new ProcessBuilder("/bin/sh", "-c", "sleep " + sleepSeconds + "; exit 0")
        .redirectErrorStream(true)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .start();
    p.getOutputStream().close();
    return p;
  }

  public static void main(String[] args) throws Exception {
    int n = Integer.parseInt(args[0]);
    String sleep = args[1];
    int spinners = args.length > 2 ? Integer.parseInt(args[2]) : 0;
    for (int t = 0; t < spinners; t++) {
      Thread spin = new Thread(() -> {
        long x = 0;
        while (true) x += System.nanoTime() & 1;
      });
      spin.setDaemon(true);
      spin.start();
    }
    int handleNone = 0, waitForNone = 0, processOnExitNone = 0;
    for (int i = 0; i < n; i++) {
      // As LocalRunSupervisor does it today.
      Process a = start(sleep);
      a.toHandle().onExit().get(60, TimeUnit.SECONDS);
      if (a.isAlive()) handleNone++;
      else if (a.exitValue() != 0) throw new AssertionError("exit " + a.exitValue());
      // Waiting on the Process.
      Process b = start(sleep);
      if (!b.waitFor(60, TimeUnit.SECONDS)) throw new AssertionError("timeout");
      if (b.isAlive()) waitForNone++;
      Process c = start(sleep);
      c.onExit().get(60, TimeUnit.SECONDS);
      if (c.isAlive()) processOnExitNone++;
    }
    System.out.println("java.version=" + System.getProperty("java.version"));
    System.out.println("iterations=" + n + " sleep=" + sleep + " spinners=" + spinners
        + " cpus=" + Runtime.getRuntime().availableProcessors());
    System.out.println("handle.onExit then process.isAlive=true (exitCode None): " + handleNone);
    System.out.println("process.waitFor then process.isAlive=true: " + waitForNone);
    System.out.println("process.onExit then process.isAlive=true: " + processOnExitNone);
  }
}
