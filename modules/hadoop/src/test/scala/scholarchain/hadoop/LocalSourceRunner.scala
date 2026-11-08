package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.concurrent.duration.*

import scholarchain.domain.{RunId, RunIdAllocator, SourceType}

/** The arguments of a local source run. `--source`, `--evidence-class`, `--snapshot`,
  * `--base-commit` and `--tree-statement` are required and have no default. `--openalex-policy`
  * selects an OPENALEX run's label, `openalex-slice-v2` by default (4C-HE-1).
  */
final case class SourceRunnerArguments(
    input: Path,
    source: SourceType,
    evidenceClass: SourceEvidenceClass,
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
    openAlexPolicy: Option[String] = None
) {

  def bounds: SourceBounds = SourceBounds.design.copy(killGrace = killGrace)

  def params: SourceRunParams =
    SourceRunParams(
      input,
      source,
      evidenceClass,
      snapshot,
      runId,
      runRoot,
      baseCommit,
      treeStatement,
      splitBytes,
      reducers,
      bounds,
      openAlexPolicy.getOrElse(SourceRunParams.UnsetOpenAlexPolicy)
    )

  /** The arguments that rebuild this value in a child, with the run ID fixed. */
  def childArguments: Vector[String] =
    Vector(
      "--input",
      input.toString,
      "--source",
      source.wire,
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
    ) ++ openAlexPolicy.toVector.flatMap(p => Vector("--openalex-policy", p))
}

object SourceRunnerArguments {

  def parse(arguments: Array[String]): Either[String, SourceRunnerArguments] = {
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
      input <- required("--input").map(absolute)
      sourceName <- required("--source")
      source <- SourceType.fromWire(sourceName).toRight("unknown source")
      evidenceName <- required("--evidence-class")
      evidence <- SourceEvidenceClass.fromWire(evidenceName).toRight("unknown evidence class")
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
      logDir = pairs
        .get("--log-dir")
        .map(absolute)
        .getOrElse(runRoot.resolve("supervisor-logs").resolve(runId.value))
      _ <- Either.cond(logDir.startsWith(targetRoot), (), "--log-dir must lie under " + targetRoot)
      // 4C-HE-3 C1: a present but empty or blank value is a usage error, never the unset marker,
      // so an unset shell variable cannot slip past the F6 refusal or silently select the default.
      _ <- Either.cond(
        pairs.get("--openalex-policy").forall(v => !v.isBlank),
        (),
        "--openalex-policy must not be empty or blank; omit it to use the source's default"
      )
    } yield SourceRunnerArguments(
      input,
      source,
      evidence,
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
      pairs.get("--openalex-policy")
    )
  }
}

/** The child JVM's main for a source run. It leaves through `System.exit` with the outcome's exit
  * code, which ends every thread of the JVM.
  */
object LocalSourceChild {

  def print(result: SourceRunResult, out: java.io.PrintStream): Unit = {
    out.println("run.dir=" + result.runDir)
    out.println("run.id=" + result.runId.value)
    out.println("outcome=" + result.outcome.wire)
    out.println("exitCode=" + result.outcome.exitCode)
    out.println("detail=" + result.detail)
    result.refusal.foreach(r => out.println(s"refusal=${r.code} offset=${r.offset} ${r.detail}"))
    out.println("kill.states=" + result.killStates.map(_.wire).mkString(","))
    out.println("source.published=" + result.sourcePublished)
    out.println("source.run.completion=" + result.sourceRunCompletion)
    out.println("work.dir.peak.bytes=" + result.peakWorkDirBytes)
    out.println("work.dir.overshoot.bytes=" + result.workDirOvershootBytes)
    out.println("max.group.distinct.values=" + result.maxGroupDistinctValues)
    for {
      report <- result.jobs
      _ = out.println(s"job ${report.job} id=${report.jobId} state=${report.finalState}")
      (group, values) <- report.counters.toVector.sortBy(_._1)
      (name, value) <- values.toVector.sortBy(_._1)
    } out.println(s"counter ${report.job} $group $name=$value")
  }

  def main(args: Array[String]): Unit =
    SourceRunnerArguments.parse(args) match {
      case Right(arguments) =>
        val result = SourcePipeline.run(arguments.params)
        print(result, System.out)
        System.out.flush()
        System.exit(result.outcome.exitCode)
      case Left(message) =>
        System.err.println(message)
        System.exit(RunOutcome.Refused.exitCode)
    }
}

/** A supervised local source run, on the Test class path. Usage:
  *
  * `java -cp <path> scholarchain.hadoop.LocalSourceRunner --input <file> --source
  * OPENALEX|CROSSREF|ORCID --evidence-class REAL_API_SAMPLE|SYNTHETIC --snapshot <label>
  * --base-commit <sha> --tree-statement <text> --run-root <under modules/hadoop/target> --log-dir
  * <under modules/hadoop/target>`. A CROSSREF snapshot is a `crossref-doi-cohort-YYYY-MM-DD` label.
  * An ORCID input is `orcid-works-input-v1` lines, built with `OrcidWorksInput.line`.
  *
  * It reuses [[LocalRunSupervisor]] unchanged. Exit codes are the child's, or the harness codes 7
  * (process limit) and 8 (termination unconfirmed), as for [[LocalPipelineRunner]].
  */
object LocalSourceRunner {

  def supervise(arguments: SourceRunnerArguments): SupervisedRun =
    LocalRunSupervisor.supervise(
      "scholarchain.hadoop.LocalSourceChild",
      arguments.childArguments,
      LocalRunSupervisor
        .runDirOf(arguments.runRoot, arguments.snapshot, arguments.runId.value)
        .resolve(SourcePipeline.JvmTmpDirName),
      arguments.logDir,
      SupervisorLimits(arguments.processLimit, arguments.killGrace)
    )

  def main(args: Array[String]): Unit =
    SourceRunnerArguments.parse(args) match {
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
