package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import GraphExportTestSupport.*

// The J09 local runner (16 C-2, 17 M1, 19 S-4, S-8): its child JVM's temporary and working
// directory lies under its `--log-dir`, which must lie outside the J09 run directory, and the runner
// never creates the run directory. So a refused supervised run leaves no path under the run
// directory, harness included, and the runRoot listing is unchanged. SYNTHETIC seed upstream.
class LocalGraphExportRunnerSpec extends AnyFunSuite {

  private lazy val upstream = dblpRun("runner-up")

  private def arguments(root: Path, extra: (String, String)*): Array[String] = {
    val base = Vector(
      "--upstream-run-dir" -> upstream.runDir.toString,
      "--upstream-run-id" -> upstream.runId.value,
      "--snapshot" -> label,
      "--base-commit" -> PipelineTestSupport.baseCommit,
      "--tree-statement" -> PipelineTestSupport.treeStatement,
      "--run-root" -> root.resolve("export-runs").toString,
      "--log-dir" -> root.resolve("logs").toString,
      "--process-limit-seconds" -> "300",
      "--kill-grace-seconds" -> "5"
    ).toMap ++ extra.toMap
    base.toVector.flatMap { case (k, v) => Vector(k, v) }.toArray
  }

  test("the child's jvm-tmp is under --log-dir; a --log-dir inside the run directory is refused") {
    val root = PipelineTestSupport.freshRoot("runner-args")
    val parsed = GraphExportRunnerArguments.parse(arguments(root)).toOption.get
    assert(parsed.jvmTmp.startsWith(parsed.logDir))
    assert(!parsed.jvmTmp.startsWith(parsed.runDir) && !parsed.logDir.startsWith(parsed.runDir))
    val run = allocate()
    val runDir =
      root.resolve("export-runs").resolve("snapshot=" + label).resolve("run=" + run.value)
    val inside = GraphExportRunnerArguments.parse(
      arguments(root, "--run-id" -> run.value, "--log-dir" -> runDir.resolve("logs").toString)
    )
    assert(inside.isLeft && inside.left.toOption.get.contains("outside the J09 run directory"))
    assert(GraphExportRunnerArguments.parse(arguments(root, "--snapshot" -> "bad label")).isLeft)
    assert(!Files.exists(root), "parsing writes nothing")
  }

  test("a supervised refused run leaves no path under the run directory, harness included") {
    val root = PipelineTestSupport.freshRoot("runner-refused")
    val parsed = GraphExportRunnerArguments
      .parse(arguments(root, "--upstream-run-id" -> allocate().value))
      .toOption
      .get
    Files.createDirectories(parsed.runRoot)
    val before = listing(parsed.runRoot)
    val supervised = LocalGraphExportRunner.supervise(parsed)
    assertResult(Termination.CleanExit)(supervised.termination)
    assertResult(Some(RunOutcome.Refused.exitCode))(supervised.exitCode)
    val stdout = new String(
      Files.readAllBytes(parsed.logDir.resolve("child.stdout.txt")),
      StandardCharsets.UTF_8
    )
    assert(stdout.contains("refusal=UPSTREAM_REFUSED"), stdout)
    assert(stdout.contains("inner.reason=WRONG_RUN_ID"), stdout)
    assert(!Files.exists(parsed.runDir), "the J09 run directory does not exist")
    assertResult(before)(listing(parsed.runRoot))
    assert(Files.isDirectory(parsed.jvmTmp), "the child's jvm-tmp is under the log directory")
  }
}
