package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.concurrent.duration.*

import scholarchain.domain.{RunId, RunIdAllocator}

/** The arguments of a local J09 run. `--upstream-run-dir`, `--upstream-run-id`, `--snapshot`,
  * `--base-commit`, `--tree-statement` and `--run-root` are required and have no default. The
  * snapshot is J09's own and must be the upstream's label. There is no evidence-class argument: the
  * class is the upstream's.
  *
  * The child JVM's temporary and working directory is `<log-dir>/jvm-tmp`, outside the J09 run
  * directory (16 C-2, 17 M1): `--log-dir` must not lie inside
  * `<run-root>/snapshot=<label>/run=<id>`, so a refused run leaves no path under the run directory.
  * This departs, on purpose, from the `<runDir>/jvm-tmp` of [[LocalPipelineRunner]] and
  * [[LocalIdentifierRunner]].
  */
final case class GraphExportRunnerArguments(
    upstreamRunDir: Path,
    upstreamRunId: RunId,
    snapshot: String,
    baseCommit: String,
    treeStatement: String,
    runRoot: Path,
    runId: RunId,
    splitBytes: Long,
    reducers: Int,
    logDir: Path,
    processLimit: FiniteDuration,
    killGrace: FiniteDuration,
    maxExportBytes: Long
) {

  def bounds: GraphExportBounds =
    GraphExportBounds.design.copy(killGrace = killGrace, maxExportBytes = maxExportBytes)

  def params: GraphExportParams =
    GraphExportParams(
      ExportUpstreamRun(upstreamRunDir, upstreamRunId),
      snapshot,
      runId,
      runRoot,
      baseCommit,
      treeStatement,
      splitBytes,
      reducers,
      bounds
    )

  /** The J09 run directory, which the runner never creates. */
  def runDir: Path =
    LocalRunSupervisor.runDirOf(runRoot, snapshot, runId.value).toAbsolutePath.normalize

  /** The child's temporary directory, under the log directory. */
  def jvmTmp: Path = logDir.resolve(GraphExportRunnerArguments.JvmTmpDirName)

  /** The arguments that rebuild this value in a child, with the run ID fixed. */
  def childArguments: Vector[String] =
    Vector(
      "--upstream-run-dir",
      upstreamRunDir.toString,
      "--upstream-run-id",
      upstreamRunId.value,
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
      killGrace.toSeconds.toString,
      "--max-export-bytes",
      maxExportBytes.toString
    )
}

object GraphExportRunnerArguments {
  val JvmTmpDirName = "jvm-tmp"

  def parse(arguments: Array[String]): Either[String, GraphExportRunnerArguments] = {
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
    for {
      _ <- Either.cond(arguments.length % 2 == 0, (), "arguments come in name and value pairs")
      upstreamDir <- required("--upstream-run-dir").map(absolute)
      upstreamId <- required("--upstream-run-id").flatMap(t =>
        RunId.parse(t).left.map(_.mkString("; "))
      )
      snapshot <- required("--snapshot")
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
      maxExportBytes <- number("--max-export-bytes", GraphExportBounds.design.maxExportBytes)(
        _.toLong
      )
      logDir = pairs
        .get("--log-dir")
        .map(absolute)
        .getOrElse(runRoot.resolve("supervisor-logs").resolve(runId.value))
      _ <- Either.cond(logDir.startsWith(targetRoot), (), "--log-dir must lie under " + targetRoot)
      runDir = LocalRunSupervisor.runDirOf(runRoot, snapshot, runId.value).toAbsolutePath.normalize
      _ <- Either.cond(
        !logDir.startsWith(runDir),
        (),
        "--log-dir must lie outside the J09 run directory " + runDir
      )
    } yield GraphExportRunnerArguments(
      upstreamDir,
      upstreamId,
      snapshot,
      baseCommit,
      treeStatement,
      runRoot,
      runId,
      splitBytes,
      reducers,
      logDir,
      limitSeconds.seconds,
      graceSeconds.seconds,
      maxExportBytes
    )
  }
}

/** The child JVM's main for a J09 run. It leaves through `System.exit` with the outcome's exit
  * code, which ends every thread of the JVM.
  */
object LocalGraphExportChild {

  def print(result: GraphExportRunResult, out: java.io.PrintStream): Unit = {
    out.println("run.dir=" + result.runDir)
    out.println("run.id=" + result.runId.value)
    out.println("outcome=" + result.outcome.wire)
    out.println("exitCode=" + result.outcome.exitCode)
    out.println("detail=" + result.detail)
    result.refusal.foreach(r => out.println("refusal=" + r))
    result.innerReason.foreach(r => out.println("inner.reason=" + r))
    result.identity.foreach(i => out.println("count.identity=" + i.wire))
    result.failureReason.foreach(r => out.println("failure.reason=" + r.wire))
    result.boundKind.foreach(b => out.println("bound=" + b.wire))
    out.println("evidence.class=" + result.evidenceClass.getOrElse("none"))
    out.println("kill.states=" + result.killStates.map(_.wire).mkString(","))
    out.println("export.published=" + result.exportPublished)
    out.println("export.run.completion=" + result.exportRunCompletion)
    out.println("export.manifest.sha256=" + result.exportManifestSha256.getOrElse("none"))
    out.println("export.bytes=" + result.exportBytes.map(_.toString).getOrElse("none"))
    out.println("work.dir.peak.bytes=" + result.peakWorkDirBytes)
    out.println("work.dir.overshoot.bytes=" + result.workDirOvershootBytes)
    for {
      report <- result.jobs
      _ = out.println(s"job ${report.job} id=${report.jobId} state=${report.finalState}")
      (group, values) <- report.counters.toVector.sortBy(_._1)
      (name, value) <- values.toVector.sortBy(_._1)
    } out.println(s"counter ${report.job} $group $name=$value")
  }

  def main(args: Array[String]): Unit =
    GraphExportRunnerArguments.parse(args) match {
      case Right(arguments) =>
        val result = GraphExportPipeline.run(arguments.params)
        print(result, System.out)
        System.out.flush()
        System.exit(result.outcome.exitCode)
      case Left(message) =>
        System.err.println(message)
        System.exit(RunOutcome.Refused.exitCode)
    }
}

/** A supervised local J09 run, on the Test class path. Usage:
  *
  * `java -cp <path> scholarchain.hadoop.LocalGraphExportRunner --upstream-run-dir <committed DBLP
  * run dir> --upstream-run-id <id> --snapshot <the upstream's label> --base-commit <40-hex sha>
  * --tree-statement <text> --run-root <under modules/hadoop/target> [--run-id <id>] [--log-dir
  * <under modules/hadoop/target, outside the run directory>]`
  *
  * It reuses [[LocalRunSupervisor]] unchanged, with the child's temporary directory under the log
  * directory. Exit codes are the child's, or the harness codes 7 (process limit) and 8 (termination
  * unconfirmed), as for [[LocalPipelineRunner]].
  */
object LocalGraphExportRunner {

  def supervise(arguments: GraphExportRunnerArguments): SupervisedRun =
    LocalRunSupervisor.supervise(
      "scholarchain.hadoop.LocalGraphExportChild",
      arguments.childArguments,
      arguments.jvmTmp,
      arguments.logDir,
      SupervisorLimits(arguments.processLimit, arguments.killGrace)
    )

  def main(args: Array[String]): Unit =
    GraphExportRunnerArguments.parse(args) match {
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
