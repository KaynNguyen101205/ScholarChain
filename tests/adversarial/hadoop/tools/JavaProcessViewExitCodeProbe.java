// Deterministic diagnostic for work order 5A-TE-PROMOTE (708) item 2, not part of any sbt source
// root. It drives the compiled hadoop test class scholarchain.hadoop.JavaProcessView, unchanged,
// with a Process whose exit the JDK has not yet recorded while its ProcessHandle already reports
// the exit. In JDK 17, ProcessHandle.onExit() is completion(pid).handleAsync(..) while
// ProcessImpl's hasExited flag is set by a separate completion(pid).handle(..) dependent of the
// same future, so the two are unordered and this window exists for a real child.
//
// The fake Process models that window only: isAlive() is true and exitValue() throws until
// waitFor() is called; waitFor() then records exit 0, as ProcessImpl does once its own handler ran.
// Any view that waits on the Process (waitFor, waitFor(timeout) or Process.onExit()) reads Some(0);
// a view that waits on the handle and then reads Process.isAlive once reads None.
//
// Usage (writes nothing; classpath is the hadoop test and main classes and the Scala libraries):
//   /usr/lib/jvm/java-17-openjdk-amd64/bin/java -XX:-UsePerfData -cp <classpath> \
//     tests/adversarial/hadoop/tools/JavaProcessViewExitCodeProbe.java
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.TimeUnit;

import scala.Option;
import scala.concurrent.duration.FiniteDuration;
import scholarchain.hadoop.JavaProcessView;
import scholarchain.hadoop.LocalRunSupervisor;
import scholarchain.hadoop.SupervisedRun;
import scholarchain.hadoop.SupervisorLimits;

public final class JavaProcessViewExitCodeProbe {

  /** Exit not yet recorded: alive until waitFor() is called. */
  static final class LateRecordedProcess extends Process {
    private boolean recorded = false;

    @Override public OutputStream getOutputStream() { return OutputStream.nullOutputStream(); }
    @Override public InputStream getInputStream() { return InputStream.nullInputStream(); }
    @Override public InputStream getErrorStream() { return InputStream.nullInputStream(); }
    @Override public synchronized int waitFor() { recorded = true; return 0; }
    @Override public synchronized boolean waitFor(long t, TimeUnit u) { recorded = true; return true; }
    @Override public synchronized int exitValue() {
      if (!recorded) throw new IllegalThreadStateException("process hasn't exited");
      return 0;
    }
    @Override public synchronized boolean isAlive() { return !recorded; }
    @Override public void destroy() {}
  }

  public static void main(String[] args) throws Exception {
    Process real = new ProcessBuilder("/bin/sh", "-c", "exit 0")
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start();
    real.waitFor();
    ProcessHandle exitedHandle = real.toHandle();
    FiniteDuration wait = FiniteDuration.apply(5, TimeUnit.SECONDS);

    JavaProcessView view = new JavaProcessView(exitedHandle, Option.apply(new LateRecordedProcess()));
    System.out.println("handle.isAlive=" + exitedHandle.isAlive());
    System.out.println("view.awaitExit=" + view.awaitExit(wait));
    System.out.println("view.exitCode=" + view.exitCode());

    SupervisedRun run = LocalRunSupervisor.enforce(
        new JavaProcessView(exitedHandle, Option.apply(new LateRecordedProcess())),
        new SupervisorLimits(wait, wait));
    System.out.println("enforce.termination=" + run.termination().wire());
    System.out.println("enforce.exitCode=" + run.exitCode());

    // The same Process read by waiting on it first, as a corrected view would.
    LateRecordedProcess p = new LateRecordedProcess();
    boolean exited = p.waitFor(5, TimeUnit.SECONDS);
    System.out.println("waitFor-first exitCode=" + (exited && !p.isAlive() ? "Some(" + p.exitValue() + ")" : "None"));
  }
}
