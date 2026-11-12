package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.concurrent.duration.*

import scholarchain.domain.{RunId, RunIdAllocator}

/** The arguments of a local decision run (JOBS.md, J10 "Running locally"): exactly the flags
  * `--candidate-run-dir`, `--candidate-run-id`, `--candidate-snapshot`, `--snapshot`, `--run-id`,
  * `--run-root`, `--scoring-policy-file`, `--config`, `--base-commit`, `--tree-statement`,
  * `--log-dir`, `--reducers`, `--split-bytes`, `--process-limit-seconds` and
  * `--kill-grace-seconds`. Any other flag is INVALID_PARAMETER. No flag, environment variable or
  * system property selects an accepted scoring set: the runner calls `DecisionPipeline.run`, which
  * uses `ScoringAcceptance.Production` only. `--scoring-policy-file` defaults to the policy at its
  * default place.
  */
final case class DecisionRunnerArguments(
    candidateRunDir: Path,
    candidateRunId: RunId,
    candidateSnapshot: String,
    snapshot: String,
    runId: RunId,
    runRoot: Path,
    scoringPolicyFile: Path,
    config: Path,
    baseCommit: String,
    treeStatement: String,
    logDir: Path,
    reducers: Int,
    splitBytes: Long,
    processLimit: FiniteDuration,
    killGrace: FiniteDuration
) {

  def params: DecisionRunParams =
    DecisionRunParams(
      DecisionCandidateRun(candidateRunDir, candidateRunId, candidateSnapshot),
      snapshot,
      runId,
      runRoot,
      scoringPolicyFile,
      config,
      baseCommit,
      treeStatement,
      splitBytes,
      reducers,
      DecisionRunBounds.design.copy(killGrace = killGrace),
      Map.empty,
      Some(logDir)
    )

  def childArguments: Vector[String] =
    Vector(
      "--candidate-run-dir" -> candidateRunDir.toString,
      "--candidate-run-id" -> candidateRunId.value,
      "--candidate-snapshot" -> candidateSnapshot,
      "--snapshot" -> snapshot,
      "--run-id" -> runId.value,
      "--run-root" -> runRoot.toString,
      "--scoring-policy-file" -> scoringPolicyFile.toString,
      "--config" -> config.toString,
      "--base-commit" -> baseCommit,
      "--tree-statement" -> treeStatement,
      "--log-dir" -> logDir.toString,
      "--reducers" -> reducers.toString,
      "--split-bytes" -> splitBytes.toString,
      "--process-limit-seconds" -> processLimit.toSeconds.toString,
      "--kill-grace-seconds" -> killGrace.toSeconds.toString
    ).flatMap { case (k, v) => Vector(k, v) }
}

object DecisionRunnerArguments {

  val Flags: Set[String] = Set(
    "--candidate-run-dir",
    "--candidate-run-id",
    "--candidate-snapshot",
    "--snapshot",
    "--run-id",
    "--run-root",
    "--scoring-policy-file",
    "--config",
    "--base-commit",
    "--tree-statement",
    "--log-dir",
    "--reducers",
    "--split-bytes",
    "--process-limit-seconds",
    "--kill-grace-seconds"
  )

  def defaultPolicyFile: Path =
    DblpTestSupport.repositoryRoot.resolve("modules/entity-resolution/policy/match-scoring-v1.md")

  /** Left with INVALID_PARAMETER's detail for an unknown flag, a missing required flag, a value
    * that does not parse, or an odd argument count.
    */
  def parse(arguments: Array[String]): Either[String, DecisionRunnerArguments] = {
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
    def runIdOf(text: String): Either[String, RunId] = RunId.parse(text).left.map(_.mkString("; "))
    for {
      _ <- Either.cond(arguments.length % 2 == 0, (), "arguments come in name and value pairs")
      _ <- names.find(n => !Flags.contains(n)).toLeft(()).left.map(n => "unknown flag " + n)
      _ <- Either.cond(names.distinct.size == names.size, (), "a flag is given twice")
      candidateDir <- required("--candidate-run-dir").map(Paths.get(_))
      candidateId <- required("--candidate-run-id").flatMap(runIdOf)
      candidateSnapshot <- required("--candidate-snapshot")
      snapshot <- required("--snapshot")
      config <- required("--config").map(Paths.get(_))
      policy = pairs.get("--scoring-policy-file").map(Paths.get(_)).getOrElse(defaultPolicyFile)
      runRoot <- required("--run-root").map(Paths.get(_))
      baseCommit <- required("--base-commit")
      tree <- required("--tree-statement")
      runId <- pairs.get("--run-id") match {
        case None       => Right(new RunIdAllocator().allocate())
        case Some(text) => runIdOf(text)
      }
      reducers <- number("--reducers", 2)(_.toInt)
      splitBytes <- number("--split-bytes", 1L << 30)(_.toLong)
      limit <- number(
        "--process-limit-seconds",
        LocalRunSupervisor.designLimits.processLimit.toSeconds
      )(_.toLong)
      grace <- number("--kill-grace-seconds", LocalRunSupervisor.designLimits.killGrace.toSeconds)(
        _.toLong
      )
      logDir = pairs
        .get("--log-dir")
        .map(Paths.get(_))
        .getOrElse(runRoot.resolve("supervisor-logs").resolve(runId.value))
    } yield DecisionRunnerArguments(
      candidateDir,
      candidateId,
      candidateSnapshot,
      snapshot,
      runId,
      runRoot,
      policy,
      config,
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

/** The child JVM's main for a decision run: prints the RESULT line, the detail and the codes, then
  * leaves with the outcome's exit code. A parse failure is REFUSED INVALID_PARAMETER.
  */
object LocalDecisionChild {

  def print(r: DecisionRunResult, out: java.io.PrintStream): Unit = {
    out.println(r.resultLine)
    out.println("detail=" + r.detail)
    r.failureReason.foreach(x => out.println("failure.reason=" + x))
    r.innerReason.foreach(x => out.println("inner.reason=" + x))
    r.boundKind.foreach(x => out.println("bound.kind=" + x))
    out.println("run.dir=" + r.runDir.fold("none")(_.toString))
    out.println("evidence.class=" + r.evidenceClass.getOrElse("none"))
    out.println("decision.run.completion=" + r.decisionRunCompletion.getOrElse("none"))
    out.println("decision.published=" + r.decisionPublished)
    (DecisionCounters.Ingest ++ DecisionCounters.Catalog).foreach(c =>
      out.println("counter." + c.group + "." + c.name + "=" + r.counter(c))
    )
  }

  def main(args: Array[String]): Unit =
    DecisionRunnerArguments.parse(args) match {
      case Left(message) =>
        System.out.println(
          "RESULT outcome=REFUSED code=" + DecisionPipeline.Refusal.InvalidParameter
        )
        System.out.println("detail=" + message)
        System.out.flush()
        System.exit(RunOutcome.Refused.exitCode)
      case Right(arguments) =>
        val result = DecisionPipeline.run(arguments.params)
        print(result, System.out)
        System.out.flush()
        System.exit(result.exitCode)
    }
}

/** A supervised local decision run, on the Test class path (JOBS.md, J10 "Running locally";
  * "Harness process limit 600 s"). The child's JVM scratch lies below the log directory, never
  * below the run directory, so a refused run leaves no run directory. Exit codes are the child's,
  * or the harness codes 7 and 8.
  */
object LocalDecisionRunner {

  def supervise(
      arguments: DecisionRunnerArguments,
      environment: Map[String, String] = Map("LC_ALL" -> "C.UTF-8")
  ): SupervisedRun =
    LocalRunSupervisor.supervise(
      "scholarchain.hadoop.LocalDecisionChild",
      arguments.childArguments,
      arguments.logDir.resolve("jvm-tmp"),
      arguments.logDir,
      SupervisorLimits(arguments.processLimit, arguments.killGrace),
      environment
    )

  def main(args: Array[String]): Unit =
    DecisionRunnerArguments.parse(args) match {
      case Left(message) =>
        System.out.println(
          "RESULT outcome=REFUSED code=" + DecisionPipeline.Refusal.InvalidParameter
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

/** The reproducible SYNTHETIC command of J10 then J11 (JOBS.md, J10 "Running locally"): over the
  * SYNTHETIC candidate chain of `ResolutionRunFixture.chain`, J10 under the test-only scoring set
  * (`SyntheticScoringAcceptance`), the pair review-queue run over its decision run, then J11 under
  * the F-17 test-only set (`SyntheticPolicyAcceptance`, the stand-in policy) with the decision run
  * in its decision slot. Each run is opened by its gate afterwards. Test classpath only; the
  * Production sets never accept these runs (SD-13).
  *
  * {{{
  * sbt "hadoop/Test/runMain scholarchain.hadoop.SyntheticDecisionChainMain <out-dir under modules/hadoop/target>"
  * }}}
  */
object SyntheticDecisionChainMain {

  final case class ChainResult(
      decision: DecisionRunResult,
      queue: PairReviewQueueResult,
      resolution: ResolutionRunResult,
      decisionBound: Boolean,
      queueOpened: Either[String, Int],
      resolutionOpened: Either[String, String]
  )

  val QueueRid: RunId = DecisionRunFixture.runId(0x5a0e2aL)
  val ResolutionRid: RunId = DecisionRunFixture.runId(0x5a0f1aL)

  /** Runs the three runs below `out`, which must lie under modules/hadoop/target and not exist. */
  def runChain(out: Path, reducers: Int = 2): ChainResult = {
    require(out.normalize.startsWith(RunnerArguments.targetRoot), "out must lie under target")
    require(!Files.exists(out), "out must not exist")
    Files.createDirectories(out)
    val decision = DecisionPipeline.runWith(
      DecisionChainFixture.params(out.resolve("decision"), reducers = reducers),
      SyntheticScoringAcceptance
    )
    val decisionDir = decision.runDir.getOrElse(
      throw new IllegalStateException(
        "J10 did not run: " + decision.resultLine + " " + decision.detail
      )
    )
    val bound = DecisionRunGate.binds(
      DecisionRunGate.openDecisionRun(decisionDir),
      DecisionChainFixture.Rid,
      DecisionChainFixture.Snapshot
    )
    val queue = PairReviewQueuePipeline.run(
      PairReviewQueueParams(
        decisionDir,
        DecisionChainFixture.Rid,
        DecisionChainFixture.Snapshot,
        QueueRid,
        out.resolve("queue").resolve("runs"),
        DecisionChainFixture.BaseCommit
      )
    )
    val queueOpened = queue.runDir
      .toRight("no queue run directory")
      .flatMap(d => PairReviewQueuePipeline.openQueue(d, QueueRid, DecisionChainFixture.Snapshot))
      .map(_.size)
    val resolutionDir = out.resolve("resolution")
    Files.createDirectories(resolutionDir)
    val entry = scholarchain.domain.RunConfigEntry(
      decisionDir.toAbsolutePath.toString,
      DecisionChainFixture.Rid.value,
      DecisionChainFixture.Snapshot
    )
    val config =
      ResolutionChainFixture.Slots(Vector(entry)).write(resolutionDir.resolve("config.json"))
    val params = ResolutionChainFixture
      .params(resolutionDir, config, runId = ResolutionRid, reducers = reducers)
    val resolution = ResolutionPipeline.runWith(params, SyntheticPolicyAcceptance)
    val resolutionOpened = resolution.runDir
      .toRight("no resolution run directory")
      .flatMap(d =>
        ResolutionGate
          .openResolutionWith(
            PipelineTestSupport.localFileSystem,
            d,
            ResolutionRid,
            DecisionChainFixture.Snapshot,
            SyntheticPolicyAcceptance
          )
          .left
          .map(r => r.code.wire + ": " + r.detail)
          .map(_.completionSha256)
      )
    ChainResult(decision, queue, resolution, bound, queueOpened, resolutionOpened)
  }

  def main(args: Array[String]): Unit = {
    require(args.length == 1, "usage: <out-dir under modules/hadoop/target>")
    val r = runChain(Paths.get(args(0)).toAbsolutePath.normalize)
    LocalDecisionChild.print(r.decision, System.out)
    System.out.println("decision.bound=" + r.decisionBound)
    System.out.println("queue." + r.queue.resultLine)
    System.out.println("queue.run.dir=" + r.queue.runDir.fold("none")(_.toString))
    r.queue.counts.foreach { case (k, v) => System.out.println("queue.counter." + k + "=" + v) }
    System.out.println("queue.opened=" + r.queueOpened.fold("refused: " + _, n => "items " + n))
    System.out.println("resolution." + r.resolution.resultLine)
    System.out.println("resolution.run.dir=" + r.resolution.runDir.fold("none")(_.toString))
    System.out.println(
      "resolution.opened=" + r.resolutionOpened.fold("refused: " + _, s => "accepted " + s)
    )
    System.out.flush()
    val ok = r.decision.outcome == RunOutcome.Succeeded && r.decisionBound &&
      r.queue.outcome == RunOutcome.Succeeded && r.queueOpened.isRight &&
      r.resolution.outcome == RunOutcome.Succeeded && r.resolutionOpened.isRight
    System.exit(if (ok) 0 else 1)
  }
}
