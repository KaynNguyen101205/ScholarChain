package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path}

import scala.concurrent.duration.*

import org.scalatest.funsuite.AnyFunSuite

// J11 in child JVMs (work order 5A-HE-I3): F-17 regressions 2 and 3 through `LocalResolutionRunner`,
// every DRAFT refusal reading the pinned DRAFT fixture `Draft`, never the live policy file, which
// is accepted since work order 5A-HE-ACC (so a DRAFT case passes `--policy-file` explicitly),
// regression 4 (every accepted runner flag ends REFUSED with X-9; the bypass names are
// INVALID_PARAMETER; no environment variable or system property selects an accepted set), and the
// copy-pass FIFO cases (JOBS.md, "Copy-pass cases", child), each within a bound so that a pass that
// opened a FIFO fails by the bound instead of hanging the suite. Each FIFO is made by `mkfifo` in
// the child's `betweenPasses` seam, never in this JVM.
class ResolutionRunnerSpec extends AnyFunSuite {
  import ResolutionChainFixture.*

  private def runnerArguments(c: Case, extra: Vector[String] = Vector.empty): Vector[String] =
    Vector(
      "--config",
      c.config.toString,
      "--run-id",
      c.params.runId.value,
      "--run-root",
      c.params.runRoot.toString,
      "--base-commit",
      BaseCommit,
      "--tree-statement",
      "synthetic test tree",
      "--log-dir",
      c.dir.resolve("logs").toString
    ) ++ extra

  private def noRunDirectory(c: Case): Unit =
    assert(!Files.exists(c.params.runRoot, LinkOption.NOFOLLOW_LINKS), "the run root exists")

  private def child(
      c: Case,
      main: String,
      arguments: Vector[String],
      environment: Map[String, String] = Map("LC_ALL" -> "C.UTF-8"),
      limit: FiniteDuration = 300.seconds
  ): (Int, Vector[String]) = {
    val logs = c.dir.resolve("logs-" + main.split('.').last)
    val run = LocalRunSupervisor.supervise(
      "scholarchain.hadoop." + main,
      arguments,
      logs.resolve("jvm-tmp"),
      logs,
      SupervisorLimits(limit, 5.seconds),
      environment
    )
    val stdout =
      new String(Files.readAllBytes(logs.resolve("child.stdout.txt")), StandardCharsets.UTF_8)
    val stderr =
      new String(Files.readAllBytes(logs.resolve("child.stderr.txt")), StandardCharsets.UTF_8)
    withClue(s"$main: $run; stdout: $stdout; stderr: ${stderr.take(3000)}") {
      assertResult(Termination.CleanExit)(run.termination)
    }
    (run.exitCode.get, stdout.split("\n").toVector)
  }

  private def resultLine(lines: Vector[String]): String =
    lines.find(_.startsWith("RESULT ")).getOrElse(fail("no RESULT line: " + lines))

  test("F-17 regression 2: LocalResolutionRunner with the DRAFT policy is REFUSED with X-9") {
    val c = prepare("runner-draft")
    val (exit, lines) =
      child(c, "LocalResolutionChild", runnerArguments(c, Vector("--policy-file", Draft.toString)))
    assertResult(2, lines)(exit)
    val line = resultLine(lines)
    assert(line.startsWith("RESULT outcome=REFUSED code=POLICY_REFUSED state=S4 "), line)
    assert(line.split("policyRefusals=")(1).split(",").contains("X-9"), line)
    noRunDirectory(c)
  }

  test("F-17 regression 3: LocalResolutionRunner with the stand-in policy is REFUSED with X-9") {
    val c = prepare("runner-stand-in")
    // An environment variable naming the stand-in's hash changes nothing (regression 4).
    val (exit, lines) = child(
      c,
      "LocalResolutionChild",
      runnerArguments(c, Vector("--policy-file", StandIn.toString)),
      Map(
        "LC_ALL" -> "C.UTF-8",
        "SCHOLARCHAIN_ACCEPTED_POLICY" -> SyntheticPolicyAcceptance.StandInSha256
      )
    )
    assertResult(2, lines)(exit)
    assertResult("RESULT outcome=REFUSED code=POLICY_REFUSED state=S4 policyRefusals=X-9")(
      resultLine(lines)
    )
    noRunDirectory(c)
  }

  test("F-17 regression 4: every accepted runner flag ends REFUSED with X-9 (in process)") {
    val c = prepare("runner-flags")
    // Each combination names a policy file that is not accepted: the DRAFT fixture or the stand-in
    // (work order 5A-HE-ACC: the default, the live policy file, is accepted, so no combination
    // relies on it to be refused).
    val combinations: Vector[Vector[String]] = Vector(
      Vector("--policy-file", Draft.toString),
      Vector("--policy-file", StandIn.toString),
      Vector("--policy-file", Draft.toString, "--reducers", "1", "--split-bytes", "1024"),
      Vector(
        "--reducers",
        "4",
        "--process-limit-seconds",
        "120",
        "--kill-grace-seconds",
        "3",
        "--policy-file",
        Draft.toString
      ),
      Vector("--policy-file", StandIn.toString, "--split-bytes", "4096", "--reducers", "2")
    )
    // Without `--policy-file` the runner reads the live policy file at its default place.
    assertResult(LivePolicy)(
      ResolutionRunnerArguments.parse(runnerArguments(c).toArray).fold(m => fail(m), _.policyFile)
    )
    val property = "scholarchain.accepted.policy"
    System.setProperty(property, SyntheticPolicyAcceptance.StandInSha256)
    try
      combinations.foreach { extra =>
        val parsed = ResolutionRunnerArguments.parse(runnerArguments(c, extra).toArray)
        val r = ResolutionPipeline.run(parsed.fold(m => fail(m), identity).params)
        assertResult(Vector("X-9"), extra.mkString(" ") + ": " + r.detail)(r.policyRefusals)
        noRunDirectory(c)
      }
    finally System.clearProperty(property)
    Vector(
      "--accepted-policy",
      "--accept-policy",
      "--test-acceptance",
      "--synthetic-acceptance",
      "--policy-sha256"
    ).foreach { flag =>
      val parsed =
        ResolutionRunnerArguments.parse(
          runnerArguments(c, Vector(flag, SyntheticPolicyAcceptance.StandInSha256)).toArray
        )
      assert(parsed.isLeft, flag)
    }
    // The child refuses a bypass name as INVALID_PARAMETER, with nothing read.
    val (exit, lines) = child(
      c,
      "LocalResolutionChild",
      runnerArguments(c, Vector("--test-acceptance", SyntheticPolicyAcceptance.StandInSha256))
    )
    assertResult(2)(exit)
    assertResult("RESULT outcome=REFUSED code=INVALID_PARAMETER state=null policyRefusals=")(
      resultLine(lines)
    )
    // A configuration with an added member naming an acceptance cannot be read (operational).
    val text = new String(Files.readAllBytes(c.config), StandardCharsets.UTF_8)
    val added = c.dir.resolve("config-added.json")
    Files.write(
      added,
      text
        .replaceFirst(
          "\\{",
          "{\"acceptedPolicySha256\":\"" + SyntheticPolicyAcceptance.StandInSha256 + "\","
        )
        .getBytes(StandardCharsets.UTF_8)
    )
    val r = ResolutionPipeline.run(c.params.copy(config = added))
    assertResult(Some(ResolutionPipeline.Refusal.ConfigUnreadable), r.detail)(r.refusalCode)
    assert(r.policyRefusals.isEmpty)
    noRunDirectory(c)
  }

  // ---- the copy-pass FIFO cases (child) ----------------------------------------------------------

  private def copyFifo(name: String, relative: Case => String, token: String): Unit = {
    val c = prepare("copy-fifo-" + name)
    val (exit, lines) = child(
      c,
      "SyntheticResolutionMain",
      Vector(
        c.config.toString,
        c.params.runRoot.toString,
        c.decision.runDir.toString,
        relative(c)
      ),
      limit = 120.seconds
    )
    assertResult(3, lines)(exit)
    assert(lines.contains("failure.reason=" + token), lines)
    assert(lines.contains("resolution.run.completion=NOT_STAGED"), lines)
    assert(lines.contains("resolution.published=false"), lines)
  }

  test("copy pass (child): a FIFO at the completion is COPY_PASS_COMPLETION_NOT_PRESENT") {
    copyFifo(
      "completion",
      _ => DecisionRunGate.CompletionName,
      ResolutionPipeline.Failure.CopyPassCompletionNotPresent
    )
  }

  test("copy pass (child): a FIFO at the outcome is COPY_PASS_OUTCOME_NOT_ACCEPTED") {
    copyFifo(
      "outcome",
      _ => DecisionRunGate.OutcomeName,
      ResolutionPipeline.Failure.CopyPassOutcomeNotAccepted
    )
  }

  test("copy pass (child): a FIFO at a listed file is COPY_PASS_FILE_NOT_PRESENT") {
    copyFifo("file", _.decision.paths(1), ResolutionPipeline.Failure.CopyPassFileNotPresent)
  }
}
