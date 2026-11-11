package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.concurrent.duration.*

import scholarchain.domain.{RunId, RunIdAllocator}

/** The arguments of a local candidate run. Required, with no default: the three upstreams (each as
  * `--<p>-run-dir`, `--<p>-run-id`, `--<p>-snapshot` for p in `dblp`, `source`, `identifier`),
  * `--snapshot`, `--config` (the Hadoop configuration file, loaded once by the driver),
  * `--base-commit` and `--tree-statement`. `--process-limit-seconds` defaults to the design value
  * 1,500 s (12 §6): seven jobs at 180 s each exceed the 600 s of the other harnesses. The evidence
  * class is not an argument: it comes from the upstream outcomes. The blocking values are not
  * arguments either: they come only from the configuration file (D4). `--blocking-policy` names the
  * run's blocking label (work order 5A-HE-1, H1) and defaults to `blocking-key-v1`, so every
  * committed reproduction command keeps its meaning; the driver refuses any unsupported label.
  * `--max-input-bytes` (human order 537, [[InputBoundOverride]]) replaces `maxInputBytes` only,
  * from 1 to 128 MiB; without it the run keeps the 64 MiB design default and the child command is
  * unchanged. `--max-work-dir-bytes` (human order 543, [[WorkDirBoundOverride]]) replaces
  * `maxWorkDirBytes` only, from 1 to 1 GiB; without it the run keeps the 256 MiB design default and
  * the child command is unchanged. The two flags are validated independently, and when both are
  * given both apply, each to its own bound. `--kill-grace-seconds` sets the kill grace, as before;
  * no other bound (pairs, blocks, deadline) is an argument.
  */
final case class CandidateRunnerArguments(
    upstreams: Vector[CandidateUpstreamRun],
    snapshot: String,
    configPath: Path,
    baseCommit: String,
    treeStatement: String,
    runRoot: Path,
    runId: RunId,
    splitBytes: Long,
    reducers: Int,
    logDir: Path,
    processLimit: FiniteDuration,
    killGrace: FiniteDuration,
    blockingPolicyVersion: String = scholarchain.blocking.BlockingPolicy.Version,
    maxInputBytesOverride: Option[Long] = None,
    maxWorkDirBytesOverride: Option[Long] = None
) {

  /** The design bounds with this run's kill grace, the `maxInputBytes` override when given and the
    * `maxWorkDirBytes` override when given. Each override touches its own bound only.
    */
  def bounds: CandidateBounds =
    WorkDirBoundOverride.candidate(
      InputBoundOverride.candidate(
        CandidateBounds.design.copy(killGrace = killGrace),
        maxInputBytesOverride
      ),
      maxWorkDirBytesOverride
    )

  /** The run's parameters, with the environment the harness injects: only `SCHOLARCHAIN_*`
    * variables, which the loader validates. The driver itself reads no environment.
    */
  def params(environment: Map[String, String]): CandidateRunParams =
    CandidateRunParams(
      upstreams,
      snapshot,
      runId,
      runRoot,
      configPath,
      environment.filter(_._1.startsWith("SCHOLARCHAIN_")),
      baseCommit,
      treeStatement,
      splitBytes,
      reducers,
      bounds,
      blockingPolicyVersion
    )

  private def upstreamArguments(u: CandidateUpstreamRun): Vector[String] = {
    val prefix = CandidateRunnerArguments.prefix(u.role)
    Vector(
      s"--$prefix-run-dir",
      u.runDir.toString,
      s"--$prefix-run-id",
      u.runId.value,
      s"--$prefix-snapshot",
      u.snapshot
    )
  }

  /** The arguments that rebuild this value in a child, with the run ID fixed. `--max-input-bytes`
    * and `--max-work-dir-bytes` are each passed only when given.
    */
  def childArguments: Vector[String] =
    upstreams.flatMap(upstreamArguments) ++ Vector(
      "--snapshot",
      snapshot,
      "--config",
      configPath.toString,
      "--base-commit",
      baseCommit,
      "--tree-statement",
      treeStatement,
      "--run-root",
      runRoot.toString,
      "--run-id",
      runId.value,
      "--split-bytes",
      splitBytes.toString,
      "--reducers",
      reducers.toString,
      "--log-dir",
      logDir.toString,
      "--process-limit-seconds",
      processLimit.toSeconds.toString,
      "--kill-grace-seconds",
      killGrace.toSeconds.toString,
      "--blocking-policy",
      blockingPolicyVersion
    ) ++ InputBoundOverride.childArguments(maxInputBytesOverride) ++
      WorkDirBoundOverride.childArguments(maxWorkDirBytesOverride)
}

object CandidateRunnerArguments {

  /** The design harness process limit of 12 §6: 7 × 180 s = 1,260 s needs more than 600 s. */
  val DesignProcessLimitSeconds: Long = 1500L

  def prefix(role: CandidateRole): String =
    role match {
      case CandidateRole.DblpExtract     => "dblp"
      case CandidateRole.SourceNormalize => "source"
      case CandidateRole.Identifier      => "identifier"
    }

  def parse(arguments: Array[String]): Either[String, CandidateRunnerArguments] = {
    val targetRoot = RunnerArguments.targetRoot
    val pairs = arguments.grouped(2).collect { case Array(name, value) => name -> value }.toMap
    def required(name: String): Either[String, String] =
      pairs.get(name).toRight(name + " is required and has no default")
    def absolute(text: String): Path = Paths.get(text).toAbsolutePath.normalize
    def number[A](name: String, fallback: A)(read: String => A): Either[String, A] =
      pairs.get(name) match {
        case None       => Right(fallback)
        case Some(text) =>
          try Right(read(text))
          catch { case _: NumberFormatException => Left(name + " is not a number") }
      }
    def upstream(role: CandidateRole): Either[String, CandidateUpstreamRun] = {
      val p = prefix(role)
      val names = Vector(s"--$p-run-dir", s"--$p-run-id", s"--$p-snapshot")
      for {
        dir <- required(names(0))
        id <- required(names(1))
        runId <- RunId.parse(id).left.map(_.mkString("; "))
        snapshot <- required(names(2))
        _ <- Either.cond(
          DblpPipeline.isSafeLabel(snapshot),
          (),
          names(2) + " must be a token of ASCII letters, digits, '.', '_' and '-'"
        )
      } yield CandidateUpstreamRun(role, absolute(dir), runId, snapshot)
    }
    for {
      _ <- Either.cond(arguments.length % 2 == 0, (), "arguments come in name and value pairs")
      dblp <- upstream(CandidateRole.DblpExtract)
      source <- upstream(CandidateRole.SourceNormalize)
      identifier <- upstream(CandidateRole.Identifier)
      snapshot <- required("--snapshot")
      _ <- Either.cond(
        DblpPipeline.isSafeLabel(snapshot),
        (),
        "--snapshot must be a token of ASCII letters, digits, '.', '_' and '-'"
      )
      config <- required("--config").map(absolute)
      baseCommit <- required("--base-commit")
      treeStatement <- required("--tree-statement")
      runRoot <- required("--run-root").map(absolute)
      _ <- Either.cond(
        runRoot.startsWith(targetRoot),
        (),
        "--run-root must lie under " + targetRoot
      )
      runId <- pairs.get("--run-id") match {
        case None       => Right(new RunIdAllocator().allocate())
        case Some(text) => RunId.parse(text).left.map(_.mkString("; "))
      }
      splitBytes <- number("--split-bytes", 1L << 30)(_.toLong)
      reducers <- number("--reducers", 2)(_.toInt)
      limitSeconds <- number("--process-limit-seconds", DesignProcessLimitSeconds)(_.toLong)
      graceSeconds <- number(
        "--kill-grace-seconds",
        LocalRunSupervisor.designLimits.killGrace.toSeconds
      )(_.toLong)
      logDir = pairs
        .get("--log-dir")
        .map(absolute)
        .getOrElse(runRoot.resolve("supervisor-logs").resolve(runId.value))
      _ <- Either.cond(logDir.startsWith(targetRoot), (), "--log-dir must lie under " + targetRoot)
      blocking = pairs.getOrElse("--blocking-policy", scholarchain.blocking.BlockingPolicy.Version)
      _ <- Either.cond(
        CandidateLabel.parse(blocking).isDefined,
        (),
        "--blocking-policy must be one of " +
          scholarchain.blocking.BlockingPolicy.supported.mkString(", ")
      )
      maxInputBytes <- InputBoundOverride.fromArguments(arguments)
      maxWorkDirBytes <- WorkDirBoundOverride.fromArguments(arguments)
    } yield CandidateRunnerArguments(
      Vector(dblp, identifier, source),
      snapshot,
      config,
      baseCommit,
      treeStatement,
      runRoot,
      runId,
      splitBytes,
      reducers,
      logDir,
      limitSeconds.seconds,
      graceSeconds.seconds,
      blocking,
      maxInputBytes,
      maxWorkDirBytes
    )
  }
}

/** The child JVM's main for a candidate run. It leaves through `System.exit` with the outcome's
  * exit code, which ends every thread of the JVM. It injects the process's `SCHOLARCHAIN_*`
  * variables into the driver's one configuration load; it prints no value of any of them.
  */
object LocalCandidateChild {

  def print(result: CandidateRunResult, out: java.io.PrintStream): Unit = {
    out.println("run.dir=" + result.runDir)
    out.println("run.id=" + result.runId.value)
    out.println("outcome=" + result.outcome.wire)
    out.println("exitCode=" + result.outcome.exitCode)
    out.println("detail=" + result.detail)
    result.refusal.foreach(r => out.println("refusal=" + r))
    result.failureReason.foreach(r => out.println("failure.reason=" + r))
    result.boundKind.foreach(b => out.println("bound.kind=" + b))
    out.println("evidence.class=" + result.evidenceClass.map(_.wire).getOrElse("none"))
    out.println("kill.states=" + result.killStates.map(_.wire).mkString(","))
    out.println("candidate.published=" + result.candidatePublished)
    out.println("candidate.run.completion=" + result.candidateRunCompletion)
    out.println("work.dir.peak.bytes=" + result.peakWorkDirBytes)
    out.println("work.dir.overshoot.bytes=" + result.workDirOvershootBytes)
    out.println("largest.block.per.level=" + result.largestBlockPerLevel.mkString(","))
    out.println("max.candidate.line.bytes=" + result.maxCandidateLineBytes)
    out.println("max.staged.link.line.bytes=" + result.maxStagedLinkLineBytes)
    result.coverage.foreach { c =>
      out.println("coverage.kept.candidates=" + c.keptCandidates)
      out.println("coverage.withheld.pairs=" + c.withheldPairs)
      out.println("coverage.withheld.links=" + c.withheldLinks)
      out.println("coverage.overflow.subjects=" + c.overflowSubjects)
      out.println("coverage.partners.with.withheld=" + c.partnersWithWithheldCandidates)
      c.recordsWithoutCandidate.foreach { case (reason, kind, n) =>
        out.println(s"coverage.without.candidate.$reason.$kind=$n")
      }
    }
    for {
      report <- result.jobs
      _ = out.println(s"job ${report.job} id=${report.jobId} state=${report.finalState}")
      (group, values) <- report.counters.toVector.sortBy(_._1)
      (name, value) <- values.toVector.sortBy(_._1)
    } out.println(s"counter ${report.job} $group $name=$value")
  }

  /** The effective `maxInputBytes` and whether it came from `--max-input-bytes`, after the run's
    * own lines so their order is unchanged.
    */
  def printInputBound(arguments: CandidateRunnerArguments, out: java.io.PrintStream): Unit = {
    out.println("max.input.bytes=" + arguments.bounds.maxInputBytes)
    out.println("max.input.bytes.override=" + arguments.maxInputBytesOverride.isDefined)
  }

  /** The effective `maxWorkDirBytes` and whether it came from `--max-work-dir-bytes`, after the
    * input-bound lines so every earlier line keeps its place.
    */
  def printWorkDirBound(arguments: CandidateRunnerArguments, out: java.io.PrintStream): Unit = {
    out.println("max.work.dir.bytes=" + arguments.bounds.maxWorkDirBytes)
    out.println("max.work.dir.bytes.override=" + arguments.maxWorkDirBytesOverride.isDefined)
  }

  def main(args: Array[String]): Unit =
    CandidateRunnerArguments.parse(args) match {
      case Right(arguments) =>
        val result = CandidatePipeline.run(arguments.params(sys.env))
        print(result, System.out)
        printInputBound(arguments, System.out)
        printWorkDirBound(arguments, System.out)
        System.out.flush()
        System.exit(result.outcome.exitCode)
      case Left(message) =>
        System.err.println(message)
        System.exit(RunOutcome.Refused.exitCode)
    }
}

/** A supervised local candidate run, on the Test class path. Usage:
  *
  * `java -cp <path> scholarchain.hadoop.LocalCandidateRunner --dblp-run-dir <dir> --dblp-run-id
  * <id> --dblp-snapshot <label> --source-run-dir <dir> --source-run-id <id> --source-snapshot
  * <label> --identifier-run-dir <dir> --identifier-run-id <id> --identifier-snapshot <label>
  * --snapshot <label> --config <file> --base-commit <sha> --tree-statement <text> --run-root <under
  * modules/hadoop/target> --log-dir <under modules/hadoop/target> [--max-input-bytes <1 to
  * 134217728>] [--max-work-dir-bytes <1 to 1073741824>]`
  *
  * An argument refusal, including an invalid or repeated `--max-input-bytes` or
  * `--max-work-dir-bytes`, prints the reason to stderr and exits 2 before supervision: no child,
  * run root, run directory or log directory is created.
  *
  * It reuses [[LocalRunSupervisor]] unchanged. Exit codes are the child's, or the harness codes 7
  * (process limit) and 8 (termination unconfirmed).
  */
object LocalCandidateRunner {

  def supervise(arguments: CandidateRunnerArguments): SupervisedRun =
    LocalRunSupervisor.supervise(
      "scholarchain.hadoop.LocalCandidateChild",
      arguments.childArguments,
      LocalRunSupervisor
        .runDirOf(arguments.runRoot, arguments.snapshot, arguments.runId.value)
        .resolve(CandidatePipeline.JvmTmpDirName),
      arguments.logDir,
      SupervisorLimits(arguments.processLimit, arguments.killGrace)
    )

  def main(args: Array[String]): Unit =
    CandidateRunnerArguments.parse(args) match {
      case Left(message) =>
        System.err.println(message)
        System.exit(RunOutcome.Refused.exitCode)
      case Right(arguments) =>
        val run =
          try supervise(arguments)
          catch {
            case refused: IllegalArgumentException =>
              System.err.println(refused.getMessage)
              System.exit(RunOutcome.Refused.exitCode)
              throw refused
          }
        val stdout = arguments.logDir.resolve("child.stdout.txt")
        System.out.print(new String(Files.readAllBytes(stdout), StandardCharsets.UTF_8))
        System.out.println("supervisor.termination=" + run.termination.wire)
        System.out.println("supervisor.exitCode=" + run.exitCode.getOrElse("none"))
        System.out.println("supervisor.recordedDescendants=" + run.recordedDescendants)
        System.out.println("supervisor.survivors=" + run.survivors)
        System.out.println("supervisor.processStopped=" + run.processStopped)
        System.out.flush()
        System.exit(run.termination match {
          case Termination.CleanExit => run.exitCode.getOrElse(LocalPipelineRunner.UnconfirmedExit)
          case Termination.TerminationUnconfirmed => LocalPipelineRunner.UnconfirmedExit
          case _                                  => LocalPipelineRunner.ProcessLimitExit
        })
    }
}
