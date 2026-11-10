package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.concurrent.duration.*

import scholarchain.domain.{RunId, RunIdAllocator}

/** The arguments of a local resolution run (JOBS.md, J11 "Parameters"): exactly the flags
  * `--config`, `--policy-file`, `--run-id`, `--run-root`, `--base-commit`, `--tree-statement`,
  * `--log-dir`, `--reducers`, `--split-bytes`, `--process-limit-seconds` and
  * `--kill-grace-seconds`. Any other flag is INVALID_PARAMETER. No flag, environment variable or
  * system property selects an accepted set: the runner calls `ResolutionPipeline.run`, which uses
  * `ResolutionAcceptance.Production` only (F-17 regressions 3 and 4). Paths are passed as given;
  * the driver's step 2 checks them. `--policy-file` defaults to the policy at its default place.
  */
final case class ResolutionRunnerArguments(
    config: Path,
    policyFile: Path,
    runId: RunId,
    runRoot: Path,
    baseCommit: String,
    treeStatement: String,
    logDir: Path,
    reducers: Int,
    splitBytes: Long,
    processLimit: FiniteDuration,
    killGrace: FiniteDuration
) {

  def params: ResolutionRunParams =
    ResolutionRunParams(
      config,
      policyFile,
      runId,
      runRoot,
      baseCommit,
      treeStatement,
      splitBytes,
      reducers,
      ResolutionRunBounds.design.copy(killGrace = killGrace),
      Some(logDir)
    )

  def childArguments: Vector[String] =
    Vector(
      "--config",
      config.toString,
      "--policy-file",
      policyFile.toString,
      "--run-id",
      runId.value,
      "--run-root",
      runRoot.toString,
      "--base-commit",
      baseCommit,
      "--tree-statement",
      treeStatement,
      "--log-dir",
      logDir.toString,
      "--reducers",
      reducers.toString,
      "--split-bytes",
      splitBytes.toString,
      "--process-limit-seconds",
      processLimit.toSeconds.toString,
      "--kill-grace-seconds",
      killGrace.toSeconds.toString
    )
}

object ResolutionRunnerArguments {

  val Flags: Set[String] = Set(
    "--config",
    "--policy-file",
    "--run-id",
    "--run-root",
    "--base-commit",
    "--tree-statement",
    "--log-dir",
    "--reducers",
    "--split-bytes",
    "--process-limit-seconds",
    "--kill-grace-seconds"
  )

  def defaultPolicyFile: Path =
    DblpTestSupport.repositoryRoot.resolve(
      "modules/entity-resolution/policy/researcher-resolution-v1.md"
    )

  /** Left with INVALID_PARAMETER's detail for an unknown flag, a missing required flag, a value
    * that does not parse, or an odd argument count.
    */
  def parse(arguments: Array[String]): Either[String, ResolutionRunnerArguments] = {
    val names = arguments.grouped(2).collect { case Array(n, _) => n }.toVector
    val pairs = arguments.grouped(2).collect { case Array(n, v) => n -> v }.toMap
    def required(name: String): Either[String, String] =
      pairs.get(name).toRight(name + " is required and has no default")
    def number[A](name: String, fallback: A)(read: String => A): Either[String, A] =
      pairs.get(name) match {
        case None       => Right(fallback)
        case Some(text) =>
          try Right(read(text))
          catch { case _: NumberFormatException => Left(name + " is not a number") }
      }
    for {
      _ <- Either.cond(arguments.length % 2 == 0, (), "arguments come in name and value pairs")
      _ <- names.find(n => !Flags.contains(n)).toLeft(()).left.map(n => "unknown flag " + n)
      _ <- Either.cond(names.distinct.size == names.size, (), "a flag is given twice")
      config <- required("--config").map(Paths.get(_))
      policy = pairs.get("--policy-file").map(Paths.get(_)).getOrElse(defaultPolicyFile)
      runRoot <- required("--run-root").map(Paths.get(_))
      baseCommit <- required("--base-commit")
      tree <- required("--tree-statement")
      runId <- pairs.get("--run-id") match {
        case None       => Right(new RunIdAllocator().allocate())
        case Some(text) => RunId.parse(text).left.map(_.mkString("; "))
      }
      reducers <- number("--reducers", 2)(_.toInt)
      splitBytes <- number("--split-bytes", 1L << 30)(_.toLong)
      limit <- number(
        "--process-limit-seconds",
        LocalRunSupervisor.designLimits.processLimit.toSeconds
      )(
        _.toLong
      )
      grace <- number("--kill-grace-seconds", LocalRunSupervisor.designLimits.killGrace.toSeconds)(
        _.toLong
      )
      logDir = pairs
        .get("--log-dir")
        .map(Paths.get(_))
        .getOrElse(runRoot.resolve("supervisor-logs").resolve(runId.value))
    } yield ResolutionRunnerArguments(
      config,
      policy,
      runId,
      runRoot,
      baseCommit,
      tree,
      logDir,
      reducers,
      splitBytes,
      limit.seconds,
      grace.seconds
    )
  }
}

/** The child JVM's main for a resolution run: prints the RESULT line, the detail, the codes and the
  * pre-run counts, then leaves with the outcome's exit code. A parse failure is REFUSED
  * INVALID_PARAMETER with nothing read.
  */
object LocalResolutionChild {

  def print(r: ResolutionRunResult, out: java.io.PrintStream): Unit = {
    out.println(r.resultLine)
    out.println("detail=" + r.detail)
    out.println("refusalCounts=" + r.refusalCounts.map { case (k, v) => k + ":" + v }.mkString(","))
    r.failureReason.foreach(x => out.println("failure.reason=" + x))
    r.innerReason.foreach(x => out.println("inner.reason=" + x))
    r.boundKind.foreach(x => out.println("bound.kind=" + x))
    out.println("run.dir=" + r.runDir.fold("none")(_.toString))
    out.println("resolution.run.completion=" + r.resolutionRunCompletion.getOrElse("none"))
    out.println("resolution.published=" + r.resolutionPublished)
    r.preRunCounts.foreach(_.lines.foreach(out.println))
  }

  def main(args: Array[String]): Unit =
    ResolutionRunnerArguments.parse(args) match {
      case Left(message) =>
        System.out.println(
          "RESULT outcome=REFUSED code=" + ResolutionPipeline.Refusal.InvalidParameter +
            " state=null policyRefusals="
        )
        System.out.println("detail=" + message)
        System.out.flush()
        System.exit(RunOutcome.Refused.exitCode)
      case Right(arguments) =>
        val result = ResolutionPipeline.run(arguments.params)
        print(result, System.out)
        System.out.flush()
        System.exit(result.exitCode)
    }
}

/** A supervised local resolution run, on the Test class path (JOBS.md, J11; "Harness process limit
  * 600 s"). The child's JVM scratch lies below the log directory, never below the run directory, so
  * a refused run leaves no run directory. Exit codes are the child's, or the harness codes 7 and 8.
  */
object LocalResolutionRunner {

  def supervise(
      arguments: ResolutionRunnerArguments,
      environment: Map[String, String] = Map("LC_ALL" -> "C.UTF-8")
  ): SupervisedRun =
    LocalRunSupervisor.supervise(
      "scholarchain.hadoop.LocalResolutionChild",
      arguments.childArguments,
      arguments.logDir.resolve("jvm-tmp"),
      arguments.logDir,
      SupervisorLimits(arguments.processLimit, arguments.killGrace),
      environment
    )

  def main(args: Array[String]): Unit =
    ResolutionRunnerArguments.parse(args) match {
      case Left(message) =>
        System.out.println(
          "RESULT outcome=REFUSED code=" + ResolutionPipeline.Refusal.InvalidParameter +
            " state=null policyRefusals="
        )
        System.err.println(message)
        System.exit(RunOutcome.Refused.exitCode)
      case Right(arguments) =>
        val run = supervise(arguments)
        val stdout = arguments.logDir.resolve("child.stdout.txt")
        System.out.print(new String(Files.readAllBytes(stdout), StandardCharsets.UTF_8))
        System.out.println("supervisor.termination=" + run.termination.wire)
        System.out.println("supervisor.exitCode=" + run.exitCode.getOrElse("none"))
        System.out.flush()
        System.exit(run.termination match {
          case Termination.CleanExit => run.exitCode.getOrElse(LocalPipelineRunner.UnconfirmedExit)
          case Termination.TerminationUnconfirmed => LocalPipelineRunner.UnconfirmedExit
          case _                                  => LocalPipelineRunner.ProcessLimitExit
        })
    }
}

/** A child main for the copy-pass FIFO cases (JOBS.md, "Copy-pass cases", child): runs
  * `ResolutionPipeline.runWith` under `SyntheticPolicyAcceptance` with a `betweenPasses` seam that
  * replaces one file of the decision run by a FIFO made with `mkfifo` (no writer), so that a pass
  * that opened it would block until the parent's bound. Usage: `<config> <runRoot> <decisionRunDir>
  * <relative path to replace>`. Test classpath only.
  */
object SyntheticResolutionMain {

  private def mkfifo(at: Path): Unit = {
    Files.deleteIfExists(at)
    val p = new ProcessBuilder("mkfifo", at.toString).redirectErrorStream(true).start()
    p.getOutputStream.close()
    if (!p.waitFor(10, java.util.concurrent.TimeUnit.SECONDS) || p.exitValue() != 0)
      throw new IllegalStateException("mkfifo failed at " + at)
  }

  def main(args: Array[String]): Unit = {
    require(args.length == 4, "usage: <config> <runRoot> <decisionRunDir> <relative>")
    val config = Paths.get(args(0))
    val params = ResolutionChainFixture
      .params(config.getParent, config)
      .copy(runRoot = Paths.get(args(1)))
    val target = Paths.get(args(2)).resolve(args(3))
    val r = ResolutionPipeline.runWith(
      params,
      SyntheticPolicyAcceptance,
      ResolutionSeams(betweenPasses = _ => mkfifo(target))
    )
    LocalResolutionChild.print(r, System.out)
    System.out.flush()
    System.exit(r.exitCode)
  }
}
