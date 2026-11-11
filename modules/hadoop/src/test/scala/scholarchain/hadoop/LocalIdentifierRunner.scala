package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.concurrent.duration.*

import scholarchain.domain.{RunId, RunIdAllocator, SourceType}

/** The arguments of a local identifier run. `--snapshot`, `--base-commit` and `--tree-statement`
  * are required and have no default. Each upstream is given by its run directory, RunId and
  * snapshot: `--dblp-run-dir`, `--dblp-run-id`, `--dblp-snapshot` for DBLP_EXTRACT, and
  * `--source-run-dir`, `--source-run-id`, `--source-snapshot` for SOURCE_NORMALIZE. At least one
  * upstream is required. The evidence class is not an argument: it comes from the upstream
  * outcomes. `--source-type` (4H) names the SOURCE_NORMALIZE source, `OPENALEX` (the default) or
  * `CROSSREF`; any other value is refused. Since 4K, `--orcid-run-dir`, `--orcid-run-id` and
  * `--orcid-snapshot` give the ORCID_CLAIMS upstream (record 21 R-2), whose source is always ORCID.
  * `--max-input-bytes` (human order 537, [[InputBoundOverride]]) replaces `maxInputBytes` only,
  * from 1 to 128 MiB; without it the run keeps the 64 MiB design default and the child command is
  * unchanged.
  */
final case class IdentifierRunnerArguments(
    upstreams: Vector[UpstreamRun],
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
    sourceType: SourceType = SourceType.OpenAlex,
    maxInputBytesOverride: Option[Long] = None
) {

  /** The design bounds with this run's kill grace, and the `maxInputBytes` override when given. */
  def bounds: IdentifierBounds =
    InputBoundOverride.identifier(
      IdentifierBounds.design.copy(killGrace = killGrace),
      maxInputBytesOverride
    )

  def params: IdentifierRunParams =
    IdentifierRunParams(
      upstreams,
      snapshot,
      runId,
      runRoot,
      baseCommit,
      treeStatement,
      splitBytes,
      reducers,
      bounds,
      sourceType
    )

  private def upstreamArguments(u: UpstreamRun): Vector[String] = {
    val prefix = IdentifierRunnerArguments.prefix(u.role)
    Vector(
      s"--$prefix-run-dir",
      u.runDir.toString,
      s"--$prefix-run-id",
      u.runId.value,
      s"--$prefix-snapshot",
      u.snapshot
    )
  }

  /** The arguments that rebuild this value in a child, with the run ID fixed. `--source-type` is
    * passed only when it is not the default, so an OPENALEX child command is unchanged, and
    * `--max-input-bytes` only when it was given.
    */
  def childArguments: Vector[String] =
    upstreams.flatMap(upstreamArguments) ++ (
      if (sourceType == SourceType.OpenAlex) Vector.empty
      else Vector("--source-type", sourceType.wire)
    ) ++ Vector(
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
    ) ++ InputBoundOverride.childArguments(maxInputBytesOverride)
}

object IdentifierRunnerArguments {

  def prefix(role: UpstreamRole): String =
    role match {
      case UpstreamRole.DblpExtract     => "dblp"
      case UpstreamRole.SourceNormalize => "source"
      case UpstreamRole.OrcidClaims     => "orcid"
    }

  def parse(arguments: Array[String]): Either[String, IdentifierRunnerArguments] = {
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
    def upstream(role: UpstreamRole): Either[String, Option[UpstreamRun]] = {
      val p = prefix(role)
      val names = Vector(s"--$p-run-dir", s"--$p-run-id", s"--$p-snapshot")
      names.count(pairs.contains) match {
        case 0 => Right(None)
        case 3 =>
          for {
            runId <- RunId.parse(pairs(names(1))).left.map(_.mkString("; "))
            snapshot = pairs(names(2))
            _ <- Either.cond(
              DblpPipeline.isSafeLabel(snapshot),
              (),
              names(2) + " must be a token of ASCII letters, digits, '.', '_' and '-'"
            )
          } yield Some(UpstreamRun(role, absolute(pairs(names(0))), runId, snapshot))
        case _ => Left(names.mkString(", ") + " are given together or not at all")
      }
    }
    for {
      _ <- Either.cond(arguments.length % 2 == 0, (), "arguments come in name and value pairs")
      dblp <- upstream(UpstreamRole.DblpExtract)
      source <- upstream(UpstreamRole.SourceNormalize)
      orcid <- upstream(UpstreamRole.OrcidClaims)
      ups = dblp.toVector ++ source.toVector ++ orcid.toVector
      _ <- Either.cond(ups.nonEmpty, (), "at least one upstream run is required")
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
      sourceType <- pairs.get("--source-type") match {
        case None       => Right(SourceType.OpenAlex)
        case Some(text) =>
          SourceType
            .fromWire(text)
            .filter(IdentifierObservations.acceptedSources(UpstreamRole.SourceNormalize))
            .toRight("--source-type must be OPENALEX or CROSSREF")
      }
      maxInputBytes <- InputBoundOverride.fromArguments(arguments)
    } yield IdentifierRunnerArguments(
      ups,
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
      sourceType,
      maxInputBytes
    )
  }
}

/** The child JVM's main for an identifier run. It leaves through `System.exit` with the outcome's
  * exit code, which ends every thread of the JVM.
  */
object LocalIdentifierChild {

  def print(result: IdentifierRunResult, out: java.io.PrintStream): Unit = {
    out.println("run.dir=" + result.runDir)
    out.println("run.id=" + result.runId.value)
    out.println("outcome=" + result.outcome.wire)
    out.println("exitCode=" + result.outcome.exitCode)
    out.println("detail=" + result.detail)
    result.refusal.foreach(r => out.println("refusal=" + r))
    result.failureReason.foreach(r => out.println("failure.reason=" + r))
    out.println("evidence.class=" + result.evidenceClass.map(_.wire).getOrElse("none"))
    out.println("kill.states=" + result.killStates.map(_.wire).mkString(","))
    out.println("identifier.published=" + result.identifierPublished)
    out.println("identifier.run.completion=" + result.identifierRunCompletion)
    out.println("work.dir.peak.bytes=" + result.peakWorkDirBytes)
    out.println("work.dir.overshoot.bytes=" + result.workDirOvershootBytes)
    out.println("max.key.observations=" + result.maxKeyObservations)
    out.println("max.group.subjects=" + result.maxGroupSubjects)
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
  def printInputBound(arguments: IdentifierRunnerArguments, out: java.io.PrintStream): Unit = {
    out.println("max.input.bytes=" + arguments.bounds.maxInputBytes)
    out.println("max.input.bytes.override=" + arguments.maxInputBytesOverride.isDefined)
  }

  def main(args: Array[String]): Unit =
    IdentifierRunnerArguments.parse(args) match {
      case Right(arguments) =>
        val result = IdentifierPipeline.run(arguments.params)
        print(result, System.out)
        printInputBound(arguments, System.out)
        System.out.flush()
        System.exit(result.outcome.exitCode)
      case Left(message) =>
        System.err.println(message)
        System.exit(RunOutcome.Refused.exitCode)
    }
}

/** A supervised local identifier run, on the Test class path. Usage:
  *
  * `java -cp <path> scholarchain.hadoop.LocalIdentifierRunner --dblp-run-dir <dir> --dblp-run-id
  * <id> --dblp-snapshot <label> --source-run-dir <dir> --source-run-id <id> --source-snapshot
  * <label> [--source-type OPENALEX|CROSSREF] [--orcid-run-dir <dir> --orcid-run-id <id>
  * --orcid-snapshot <label>] --snapshot <label> --base-commit <sha> --tree-statement <text>
  * --run-root <under modules/hadoop/target> --log-dir <under modules/hadoop/target>
  * [--max-input-bytes <1 to 134217728>]`
  *
  * It reuses [[LocalRunSupervisor]] unchanged. Exit codes are the child's, or the harness codes 7
  * (process limit) and 8 (termination unconfirmed), as for [[LocalPipelineRunner]].
  */
object LocalIdentifierRunner {

  def supervise(arguments: IdentifierRunnerArguments): SupervisedRun =
    LocalRunSupervisor.supervise(
      "scholarchain.hadoop.LocalIdentifierChild",
      arguments.childArguments,
      LocalRunSupervisor
        .runDirOf(arguments.runRoot, arguments.snapshot, arguments.runId.value)
        .resolve(IdentifierPipeline.JvmTmpDirName),
      arguments.logDir,
      SupervisorLimits(arguments.processLimit, arguments.killGrace)
    )

  def main(args: Array[String]): Unit =
    IdentifierRunnerArguments.parse(args) match {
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
