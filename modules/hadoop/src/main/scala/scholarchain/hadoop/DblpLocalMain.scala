package scholarchain.hadoop

import java.io.PrintStream
import java.nio.file.{InvalidPathException, Path, Paths}

import scholarchain.domain.RunId

/** The Runtime entry point of one local DBLP pipeline run (J01, J07, J08 through `DblpPipeline`).
  *
  * Contract: this object only turns argv into [[PipelineParams]] and hands them, once, to
  * `DblpPipeline.run(params, PipelineSeams.production)`. It validates argv shape only. Paths, the
  * snapshot label, the base commit, the tree statement and the numeric ranges are the driver's to
  * accept or refuse, and a driver refusal keeps its own outcome and exit code. This object reads no
  * file and decodes no bytes (D9), and it creates no file or directory: a bad argv exits 2 before
  * the driver is called. Error messages name a flag, never a value.
  *
  * Required: `--input`, `--evidence-class`, `--snapshot`, `--run-id`, `--run-root`,
  * `--base-commit`, `--tree-statement`. Optional: `--split-bytes` (default 1 GiB, as
  * `RunnerArguments`), `--reducers` (default 2, JOBS.md), `--declarations`. The bounds are always
  * `PipelineBounds.design`.
  *
  * Exit: `result.outcome.exitCode` (0 succeeded, 2 refused, 3 to 6 failed), or 2 for a bad argv.
  *
  * Stdout is one line: `outcome=<wire> runDir=<dir> runCompletion=<state> detail=<text>`. The
  * detail is the driver's `result.detail`, emitted once, last, and never truncated. To keep the
  * line single, it is escaped reversibly: `\` becomes `\\`, LF `\n`, CR `\r`, U+2028 `\u2028`
  * and U+2029 `\u2029`. Nothing else changes.
  */
object DblpLocalMain {

  /** The exit code of a bad argv, equal to `RunOutcome.Refused.exitCode`. */
  val UsageExit: Int = RunOutcome.Refused.exitCode

  val DefaultSplitBytes: Long = 1L << 30
  val DefaultReducers: Int = 2

  private val Required =
    Vector(
      "--input",
      "--evidence-class",
      "--snapshot",
      "--run-id",
      "--run-root",
      "--base-commit",
      "--tree-statement"
    )
  private val Optional = Vector("--split-bytes", "--reducers", "--declarations")

  val usage: String =
    "usage: scholarchain.hadoop.DblpLocalMain --input <path> --evidence-class " +
      "REAL_RESERIALIZED|SYNTHETIC|REAL_RAW_EXTRACT --snapshot <label> --run-id <run-id> " +
      "--run-root <dir> --base-commit <sha> --tree-statement <text> [--split-bytes <n>] " +
      "[--reducers <n>] [--declarations <path>]"

  /** Pure argv parse. Every flag takes one value, and a value may not start with `--`. */
  def parse(args: Array[String]): Either[String, PipelineParams] = {
    val known = (Required ++ Optional).toSet

    def collect(index: Int, seen: Map[String, String]): Either[String, Map[String, String]] =
      if (index >= args.length) Right(seen)
      else {
        val name = args(index)
        if (name == null || !known.contains(name))
          Left("unknown argument at position " + index)
        else if (seen.contains(name)) Left("duplicate flag " + name)
        else if (index + 1 >= args.length || args(index + 1) == null)
          Left("missing value for " + name)
        else {
          val value = args(index + 1)
          if (value.isEmpty || value.startsWith("--")) Left("missing value for " + name)
          else collect(index + 2, seen.updated(name, value))
        }
      }

    def path(flags: Map[String, String], name: String): Either[String, Path] =
      try Right(Paths.get(flags(name)))
      catch { case _: InvalidPathException => Left(name + " is not a valid path") }

    def number[A](flags: Map[String, String], name: String, fallback: A)(
        read: String => Option[A]
    ): Either[String, A] =
      flags.get(name) match {
        case None       => Right(fallback)
        case Some(text) => read(text).toRight(name + " is not a number")
      }

    for {
      flags <- collect(0, Map.empty)
      _ <- Required
        .find(!flags.contains(_))
        .map(name => Left(name + " is required and has no default"))
        .getOrElse[Either[String, Unit]](Right(()))
      evidence <- EvidenceClass
        .fromWire(flags("--evidence-class"))
        .toRight("--evidence-class is not a known evidence class")
      runId <- RunId.parse(flags("--run-id")).left.map(_ => "--run-id is not a valid run ID")
      input <- path(flags, "--input")
      runRoot <- path(flags, "--run-root")
      declarations <-
        if (flags.contains("--declarations"))
          path(flags, "--declarations").map(declared => Option(declared))
        else Right(Option.empty[Path])
      splitBytes <- number(flags, "--split-bytes", DefaultSplitBytes)(_.toLongOption)
      reducers <- number(flags, "--reducers", DefaultReducers)(_.toIntOption)
    } yield PipelineParams(
      input,
      evidence,
      flags("--snapshot"),
      runId,
      runRoot,
      flags("--base-commit"),
      flags("--tree-statement"),
      splitBytes,
      reducers,
      declarations,
      PipelineBounds.design
    )
  }

  /** Escapes backslash, line feed, carriage return and the Unicode line separators, so the text
    * stays on one line and can be decoded back. See the object comment.
    */
  def singleLine(text: String): String =
    text
      .replace("\\", "\\\\")
      .replace("\n", "\\n")
      .replace("\r", "\\r")
      .replace("\u2028", "\\u2028")
      .replace("\u2029", "\\u2029")

  /** Parses, runs once through `runner`, prints one result line and returns the exit code. A parse
    * failure prints the reason and usage to `err`, never calls `runner`, and returns 2.
    */
  def execute(
      args: Array[String],
      runner: PipelineParams => PipelineResult,
      out: PrintStream,
      err: PrintStream
  ): Int =
    parse(args) match {
      case Left(message) =>
        err.println(message)
        err.println(usage)
        UsageExit
      case Right(params) =>
        val result = runner(params)
        out.println(
          "outcome=" + result.outcome.wire + " runDir=" + result.runDir +
            " runCompletion=" + result.runCompletion + " detail=" + singleLine(result.detail)
        )
        out.flush()
        result.outcome.exitCode
    }

  /** The production wiring: `DblpPipeline.run` with `PipelineSeams.production`. */
  def production(params: PipelineParams): PipelineResult =
    DblpPipeline.run(params, PipelineSeams.production)

  def main(args: Array[String]): Unit =
    System.exit(execute(args, production, System.out, System.err))
}
