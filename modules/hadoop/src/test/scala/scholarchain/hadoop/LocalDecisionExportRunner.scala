package scholarchain.hadoop

import java.nio.file.{Path, Paths}

import scholarchain.domain.RunId

/** The arguments of a local README-layout export of one committed J10 decision run (JOBS.md, "The
  * README layout export of a J10 run"): exactly the flags `--decision-run-dir`,
  * `--decision-run-id`, `--decision-snapshot`, `--export-root` and `--base-commit`, each required,
  * none with a default. Any other flag, a repeated flag or an odd argument count is
  * INVALID_PARAMETER. The export root must lie under modules/hadoop/target, like every local
  * runner's output.
  */
final case class DecisionExportRunnerArguments(
    decisionRunDir: Path,
    decisionRunId: RunId,
    decisionSnapshot: String,
    exportRoot: Path,
    baseCommit: String
) {
  def params: DecisionExportParams =
    DecisionExportParams(decisionRunDir, decisionRunId, decisionSnapshot, exportRoot, baseCommit)
}

object DecisionExportRunnerArguments {

  val Flags: Vector[String] = Vector(
    "--decision-run-dir",
    "--decision-run-id",
    "--decision-snapshot",
    "--export-root",
    "--base-commit"
  )

  def parse(arguments: Array[String]): Either[String, DecisionExportRunnerArguments] = {
    val names = arguments.grouped(2).collect { case Array(n, _) => n }.toVector
    val pairs = arguments.grouped(2).collect { case Array(n, v) => n -> v }.toMap
    def required(name: String): Either[String, String] =
      pairs.get(name).toRight(name + " is required and has no default")
    def absolute(text: String): Path = Paths.get(text).toAbsolutePath.normalize
    for {
      _ <- Either.cond(arguments.length % 2 == 0, (), "arguments come in name and value pairs")
      _ <- names.find(n => !Flags.contains(n)).toLeft(()).left.map(n => "unknown flag " + n)
      _ <- Either.cond(names.distinct.size == names.size, (), "a flag is given twice")
      runDir <- required("--decision-run-dir").map(absolute)
      runId <- required("--decision-run-id").flatMap(t => RunId.parse(t).left.map(_.mkString("; ")))
      snapshot <- required("--decision-snapshot")
      exportRoot <- required("--export-root").map(absolute)
      _ <- Either.cond(
        exportRoot.startsWith(RunnerArguments.targetRoot),
        (),
        "--export-root must lie under " + RunnerArguments.targetRoot
      )
      baseCommit <- required("--base-commit")
    } yield DecisionExportRunnerArguments(runDir, runId, snapshot, exportRoot, baseCommit)
  }
}

/** The local export entry point, on the Test class path. It runs in process: the export starts no
  * MapReduce job and every read is bounded by the decision-run gate's GB. It prints the RESULT
  * line, the paths, the source binding, the counts and each file's SHA-256, then leaves with the
  * outcome's exit code (0, 2 REFUSED or 3 FAILED).
  *
  * {{{
  * sbt "hadoop/Test/runMain scholarchain.hadoop.LocalDecisionExportRunner
  *   --decision-run-dir <J10 run dir> --decision-run-id <RunId> --decision-snapshot <snapshot>
  *   --export-root <dir under modules/hadoop/target> --base-commit <40 hex>"
  * }}}
  */
object LocalDecisionExportRunner {

  def print(r: DecisionExportResult, out: java.io.PrintStream): Unit = {
    out.println(r.resultLine)
    out.println("detail=" + r.detail)
    r.refusalCode.foreach(c => out.println("refusal.code=" + c))
    r.failureReason.foreach(c => out.println("failure.reason=" + c))
    out.println("export.dir=" + r.exportDir.fold("none")(_.toString))
    out.println(
      "export.manifest=" + r.exportDir.fold("none")(_.resolve(DecisionExport.ManifestName).toString)
    )
    out.println("export.manifest.sha256=" + r.manifestSha256.getOrElse("none"))
    r.source.foreach { s =>
      out.println("source.run.id=" + s.runId)
      out.println("source.snapshot=" + s.snapshot)
      out.println("source.run.dir=" + s.runDir)
      out.println("source.completion.sha256=" + s.completionSha256)
      out.println("source.evidence.class=" + s.evidenceClass)
      out.println("decision.policy.version=" + s.decisionPolicyVersion)
    }
    r.tally.foreach { t =>
      t.thresholdSetVersions.foreach { case (v, n) =>
        out.println("threshold.set.version." + v.getOrElse("null") + "=" + n)
      }
      out.println("records=" + t.records)
      t.byOutcome.foreach { case (o, n) => out.println("outcome." + o + "=" + n) }
      t.byKind.foreach { case (k, n) => out.println("kind." + k + "=" + n) }
      t.byKindAndOutcome.foreach { case (k, xs) =>
        xs.foreach { case (o, n) => out.println("kind." + k + ".outcome." + o + "=" + n) }
      }
    }
    r.files.foreach { f =>
      out.println(
        "file." + f.path + " source=" + f.sourcePath + " bytes=" + f.bytes + " records=" +
          f.records + " sha256=" + f.sha256
      )
    }
  }

  def main(args: Array[String]): Unit =
    DecisionExportRunnerArguments.parse(args) match {
      case Left(message) =>
        System.out.println(
          "RESULT outcome=REFUSED code=" + DecisionExport.Refusal.InvalidParameter
        )
        System.out.println("detail=" + message)
        System.out.flush()
        System.exit(RunOutcome.Refused.exitCode)
      case Right(arguments) =>
        val result = DecisionExport.run(arguments.params)
        print(result, System.out)
        System.out.flush()
        System.exit(result.exitCode)
    }
}
