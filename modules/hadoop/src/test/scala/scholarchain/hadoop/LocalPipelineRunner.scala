package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.concurrent.duration.*

import scholarchain.domain.{RunId, RunIdAllocator}

/** The arguments of a local run. `--evidence-class`, `--snapshot`, `--base-commit` and
  * `--tree-statement` are required and have no default.
  */
final case class RunnerArguments(
    input: Path,
    evidenceClass: EvidenceClass,
    snapshot: String,
    baseCommit: String,
    treeStatement: String,
    runRoot: Path,
    runId: RunId,
    splitBytes: Long,
    reducers: Int,
    declarations: Option[Path],
    logDir: Path,
    processLimit: FiniteDuration,
    killGrace: FiniteDuration
) {

  def bounds: PipelineBounds = PipelineBounds.design.copy(killGrace = killGrace)

  def params: PipelineParams =
    PipelineParams(
      input,
      evidenceClass,
      snapshot,
      runId,
      runRoot,
      baseCommit,
      treeStatement,
      splitBytes,
      reducers,
      declarations,
      bounds
    )

  /** The arguments that rebuild this value in a child, with the run ID fixed. */
  def childArguments: Vector[String] =
    Vector(
      "--input",
      input.toString,
      "--evidence-class",
      evidenceClass.wire,
      "--snapshot",
      snapshot,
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
      killGrace.toSeconds.toString
    ) ++ declarations.toVector.flatMap(path => Vector("--declarations", path.toString))
}

object RunnerArguments {

  /** The only directory a local run may write under. */
  lazy val targetRoot: Path = DblpTestSupport.repositoryRoot.resolve("modules/hadoop/target")

  def parse(arguments: Array[String]): Either[String, RunnerArguments] = {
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
    for {
      _ <- Either.cond(arguments.length % 2 == 0, (), "arguments come in name and value pairs")
      input <- required("--input").map(absolute)
      evidenceName <- required("--evidence-class")
      evidence <- EvidenceClass.fromWire(evidenceName).toRight("unknown evidence class")
      snapshot <- required("--snapshot")
      // The driver's own rule, applied here first, because the parent builds the child's jvm-tmp
      // path from the snapshot label before the child ever runs.
      _ <- Either.cond(
        DblpPipeline.isSafeLabel(snapshot),
        (),
        "--snapshot must be a token of ASCII letters, digits, '.', '_' and '-'"
      )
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
      limitSeconds <- number(
        "--process-limit-seconds",
        LocalRunSupervisor.designLimits.processLimit.toSeconds
      )(_.toLong)
      graceSeconds <- number(
        "--kill-grace-seconds",
        LocalRunSupervisor.designLimits.killGrace.toSeconds
      )(_.toLong)
      logDir = pairs
        .get("--log-dir")
        .map(absolute)
        .getOrElse(runRoot.resolve("supervisor-logs").resolve(runId.value))
      _ <- Either.cond(logDir.startsWith(targetRoot), (), "--log-dir must lie under " + targetRoot)
    } yield RunnerArguments(
      input,
      evidence,
      snapshot,
      baseCommit,
      treeStatement,
      runRoot,
      runId,
      splitBytes,
      reducers,
      pairs.get("--declarations").map(absolute),
      logDir,
      limitSeconds.seconds,
      graceSeconds.seconds
    )
  }
}

/** The child JVM's main. It runs the pipeline and leaves through `System.exit` with the outcome's
  * exit code. That ends every thread in this JVM, including task threads, which is why only a
  * parent's observation of this exit can confirm that a kill took effect.
  */
object LocalPipelineChild {

  /** Writes a result as lines a test or a reader can use. */
  def print(result: PipelineResult, out: java.io.PrintStream): Unit = {
    out.println("run.dir=" + result.runDir)
    out.println("run.id=" + result.runId.value)
    out.println("outcome=" + result.outcome.wire)
    out.println("exitCode=" + result.outcome.exitCode)
    out.println("detail=" + result.detail)
    result.refusal.foreach(r => out.println(s"refusal=${r.code} offset=${r.offset} ${r.detail}"))
    out.println("kill.states=" + result.killStates.map(_.wire).mkString(","))
    out.println("pairs.published=" + result.pairsPublished)
    out.println("run.completion=" + result.runCompletion)
    out.println("work.dir.peak.bytes=" + result.peakWorkDirBytes)
    out.println("work.dir.overshoot.bytes=" + result.workDirOvershootBytes)
    out.println("max.group.distinct.values=" + result.maxGroupDistinctValues)
    result.teamFacts.foreach { facts =>
      out.println("teams=" + facts.teams)
      out.println("max.team.size=" + facts.maxTeamSize)
      out.println("largest.pair.expansion=" + facts.largestPairExpansion)
      out.println("pair.budget=" + facts.pairBudget.map(_.toString).getOrElse("overflow"))
    }
    for {
      report <- result.jobs
      _ = out.println(s"job ${report.job} id=${report.jobId} state=${report.finalState}")
      (group, values) <- report.counters.toVector.sortBy(_._1)
      (name, value) <- values.toVector.sortBy(_._1)
    } out.println(s"counter ${report.job} $group $name=$value")
  }

  def runAndExit(arguments: RunnerArguments, seams: PipelineSeams): Nothing = {
    val result = DblpPipeline.run(arguments.params, seams)
    print(result, System.out)
    System.out.flush()
    System.exit(result.outcome.exitCode)
    throw new IllegalStateException("System.exit returned")
  }

  def main(args: Array[String]): Unit =
    RunnerArguments.parse(args) match {
      case Right(arguments) => runAndExit(arguments, PipelineSeams.production)
      case Left(message)    =>
        System.err.println(message)
        System.exit(RunOutcome.Refused.exitCode)
    }
}

/** A supervised local run. Usage, with the Test class path on `-cp`:
  *
  * `java -cp <path> scholarchain.hadoop.LocalPipelineRunner --input <file> --evidence-class
  * REAL_RESERIALIZED|SYNTHETIC|REAL_RAW_EXTRACT --snapshot <label> --base-commit <sha>
  * --tree-statement <text> --run-root <under modules/hadoop/target> --log-dir <under
  * modules/hadoop/target>`
  *
  * It prints the child's output and what the parent observed, then exits with the child's code. A
  * child ended by the process limit gives 7, and a termination that cannot be confirmed gives 8.
  * Neither is a pipeline outcome: both are the harness's own.
  */
object LocalPipelineRunner {
  val ProcessLimitExit = 7
  val UnconfirmedExit = 8

  def supervise(arguments: RunnerArguments, childMain: String): SupervisedRun =
    LocalRunSupervisor.supervise(
      childMain,
      arguments.childArguments,
      LocalRunSupervisor
        .runDirOf(arguments.runRoot, arguments.snapshot, arguments.runId.value)
        .resolve(DblpPipeline.JvmTmpDirName),
      arguments.logDir,
      SupervisorLimits(arguments.processLimit, arguments.killGrace)
    )

  def main(args: Array[String]): Unit =
    RunnerArguments.parse(args) match {
      case Left(message) =>
        System.err.println(message)
        System.exit(RunOutcome.Refused.exitCode)
      case Right(arguments) =>
        val run =
          try supervise(arguments, "scholarchain.hadoop.LocalPipelineChild")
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
          case Termination.CleanExit              => run.exitCode.getOrElse(UnconfirmedExit)
          case Termination.TerminationUnconfirmed => UnconfirmedExit
          case _                                  => ProcessLimitExit
        })
    }
}
