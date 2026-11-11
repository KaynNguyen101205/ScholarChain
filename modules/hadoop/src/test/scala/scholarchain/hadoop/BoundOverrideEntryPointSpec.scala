package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path}

import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunIdAllocator

// The run-bound overrides through the runners' real entry points (record 540 F2, human order 543):
// `scholarchain.hadoop.LocalIdentifierRunner` and `scholarchain.hadoop.LocalCandidateRunner` are
// started as their own JVM, by main class and arguments, as the b2 lane starts them with
// `java -cp <Test class path>`. The test JVM supervises that process with LocalRunSupervisor; its
// own temporary and log directory lies outside the run root and the log directory the runner is
// given.
//
//   - Refusal: an invalid or repeated --max-input-bytes (both runners) or --max-work-dir-bytes (the
//     candidate runner) exits 2, names the flag and its usage on stderr, and creates neither the
//     configured run root nor the configured log directory, nor any file under the case directory
//     but the inputs written before the call.
//   - The same assertion is not vacuous: a success through the same entry point and the same
//     layout populates that run root (the run directory and its manifest) and that log directory.
//   - The child round trip: the effective values reach the child, which prints them after its own
//     lines, and the run manifest and outcome record them.
//
// SYNTHETIC inputs, under modules/hadoop/target only.
class BoundOverrideEntryPointSpec extends AnyFunSuite {

  private val InputFlag = InputBoundOverride.Flag
  private val WorkDirFlag = WorkDirBoundOverride.Flag

  /** One entry-point case: the inputs, the run root and log directory the runner is given, and the
    * harness directory (outside both) where the test keeps the runner's own output.
    */
  private final case class Case(dir: Path) {
    val inputs: Path = dir.resolve("inputs")
    val runRoot: Path = dir.resolve("run-root")
    val logDir: Path = dir.resolve("log-dir")
    val harness: Path = dir.resolve("harness")
  }

  private def newCase(name: String): Case = {
    val c = Case(PipelineTestSupport.freshRoot(name))
    Files.createDirectories(c.inputs)
    c
  }

  private final case class Exit(code: Int, stdout: Vector[String], stderr: String)

  /** Starts `main` as its own JVM with `arguments`, and waits for it under a bounded limit. */
  private def entryPoint(c: Case, main: String, arguments: Vector[String]): Exit = {
    val run = LocalRunSupervisor.supervise(
      "scholarchain.hadoop." + main,
      arguments,
      c.harness.resolve("jvm-tmp"),
      c.harness,
      SupervisorLimits(600.seconds, 5.seconds)
    )
    val stdout =
      new String(Files.readAllBytes(c.harness.resolve("child.stdout.txt")), StandardCharsets.UTF_8)
    val stderr =
      new String(Files.readAllBytes(c.harness.resolve("child.stderr.txt")), StandardCharsets.UTF_8)
    withClue(s"$main: $run; stdout: $stdout; stderr: ${stderr.take(3000)}") {
      assertResult(Termination.CleanExit)(run.termination)
    }
    Exit(run.exitCode.get, stdout.split("\n").toVector.filter(_.nonEmpty), stderr)
  }

  /** Every regular file and directory under the case directory, relative, except the harness. */
  private def written(c: Case): Vector[String] = {
    val stream = Files.walk(c.dir)
    try
      stream.iterator.asScala
        .filterNot(p => p == c.dir || p.startsWith(c.harness))
        .map(p => c.dir.relativize(p).toString)
        .toVector
        .sorted
    finally stream.close()
  }

  /** Runs `main` with `arguments` (built, with any input written, before the call) and asserts the
    * refusal: exit 2 with the flag and usage on stderr, no supervised child, and no new path under
    * the case directory outside the harness; the run root and log directory do not exist.
    */
  private def refusedWritingNothing(
      c: Case,
      main: String,
      arguments: Vector[String],
      flag: String,
      usage: String
  ): Unit = {
    val before = written(c)
    assert(before.forall(_.startsWith("inputs")), before)
    val exit = entryPoint(c, main, arguments)
    withClue(s"stdout: ${exit.stdout}; stderr: ${exit.stderr}") {
      assertResult(RunOutcome.Refused.exitCode)(exit.code)
      assertResult(2)(exit.code)
      assert(exit.stderr.contains(flag), "the refusal names the flag")
      assert(exit.stderr.contains(usage), "the refusal carries the usage")
      assert(!exit.stdout.exists(_.startsWith("supervisor.")), "no child was supervised")
    }
    assert(!Files.exists(c.runRoot, LinkOption.NOFOLLOW_LINKS), "the run root was created")
    assert(!Files.exists(c.logDir, LinkOption.NOFOLLOW_LINKS), "the log directory was created")
    assertResult(before, "nothing new lies under the case directory outside the harness")(
      written(c)
    )
  }

  private def text(path: Path): String =
    new String(Files.readAllBytes(path), StandardCharsets.UTF_8)

  private def recorded(name: String, json: String): Vector[Long] =
    s"\"$name\":(\\d+)".r.findAllMatchIn(json).map(_.group(1).toLong).toVector

  private def runDirIn(root: Path): Path = {
    val runs = Files.walk(root)
    try
      runs.iterator.asScala
        .filter(p => p.getFileName.toString.startsWith("run=") && Files.isDirectory(p))
        .toVector match {
        case Vector(one) => one
        case other       => fail("expected one run directory under " + root + ": " + other)
      }
    finally runs.close()
  }

  // ---- the identifier runner (J03/J04) -----------------------------------------------------------

  private val o1 = IdentifierTestSupport.orcid("000000021825009")

  private lazy val dblp = IdentifierTestSupport.dblpRun(
    "ep-dblp",
    IdentifierTestSupport
      .dblpWork("conf/ep/1", Vector("Ann A" -> Some(o1)), Vector("https://doi.org/10.5555/ep1"))
  )

  private lazy val openAlex = IdentifierTestSupport.sourceRun(
    "ep-openalex",
    IdentifierTestSupport.openAlexWork("W1", Some("10.5555/ep1"), Vector(("Ann A", None, Some(o1))))
  )

  private def identifierArgs(c: Case, extra: String*): Vector[String] =
    Vector(IdentifierTestSupport.upstream(dblp), IdentifierTestSupport.upstream(openAlex))
      .flatMap { u =>
        val p = IdentifierRunnerArguments.prefix(u.role)
        Vector(
          s"--$p-run-dir",
          u.runDir.toString,
          s"--$p-run-id",
          u.runId.value,
          s"--$p-snapshot",
          u.snapshot
        )
      } ++ Vector(
      "--snapshot",
      IdentifierTestSupport.label,
      "--base-commit",
      PipelineTestSupport.baseCommit,
      "--tree-statement",
      PipelineTestSupport.treeStatement,
      "--run-root",
      c.runRoot.toString,
      "--log-dir",
      c.logDir.toString,
      "--run-id",
      new RunIdAllocator().allocate().value
    ) ++ extra

  test(
    "LocalIdentifierRunner main: an invalid or repeated --max-input-bytes exits 2, writes nothing"
  ) {
    Vector(
      Vector(InputFlag, "0"),
      Vector(InputFlag, "-1"),
      Vector(InputFlag, "134217729"),
      Vector(InputFlag, "64MiB"),
      Vector(InputFlag, "5", InputFlag, "5")
    ).foreach { extra =>
      val c = newCase("ep-id-refused")
      withClue(extra.mkString(" ")) {
        refusedWritingNothing(
          c,
          "LocalIdentifierRunner",
          identifierArgs(c, extra*),
          InputFlag,
          InputBoundOverride.usage
        )
      }
    }
  }

  test("LocalIdentifierRunner main: the same layout is populated on success, with the override") {
    val c = newCase("ep-id-success")
    val exit = entryPoint(c, "LocalIdentifierRunner", identifierArgs(c, InputFlag, "134217728"))
    withClue(exit.stdout.mkString("\n") + exit.stderr) {
      assertResult(0)(exit.code)
      assert(exit.stdout.contains("outcome=SUCCEEDED"))
      assert(exit.stdout.contains("max.input.bytes=134217728"))
      assert(exit.stdout.contains("max.input.bytes.override=true"))
      assert(
        !exit.stdout.exists(_.startsWith("max.work.dir.bytes")),
        "the identifier has no such line"
      )
    }
    assert(Files.isRegularFile(c.logDir.resolve("child.stdout.txt")))
    val runDir = runDirIn(c.runRoot)
    assertResult(Vector(134217728L))(
      recorded("maxInputBytes", text(runDir.resolve(IdentifierPipeline.RunManifestFile)))
    )
  }

  test("LocalIdentifierRunner main: --max-work-dir-bytes is not its flag and changes nothing") {
    val c = newCase("ep-id-workdir")
    val exit = entryPoint(c, "LocalIdentifierRunner", identifierArgs(c, WorkDirFlag, "1"))
    withClue(exit.stdout.mkString("\n") + exit.stderr) {
      assertResult(0)(exit.code)
      assert(exit.stdout.contains("outcome=SUCCEEDED"))
    }
    val manifest = text(runDirIn(c.runRoot).resolve(IdentifierPipeline.RunManifestFile))
    assertResult(Vector(IdentifierBounds.design.maxWorkDirBytes))(
      recorded("maxWorkDirBytes", manifest)
    )
  }

  // ---- the candidate runner (J05/J06) ------------------------------------------------------------

  private def candidateArgs(c: Case, extra: String*): Vector[String] = {
    val config =
      CandidateTestSupport.writeConfig(
        c.inputs,
        CandidateTestSupport.Blocking(1000, 1000, 100).text
      )
    CandidateTestSupport.main.runs.flatMap { u =>
      val p = CandidateRunnerArguments.prefix(u.role)
      Vector(
        s"--$p-run-dir",
        u.runDir.toString,
        s"--$p-run-id",
        u.runId.value,
        s"--$p-snapshot",
        u.snapshot
      )
    } ++ Vector(
      "--snapshot",
      CandidateTestSupport.label,
      "--config",
      config.toString,
      "--base-commit",
      PipelineTestSupport.baseCommit,
      "--tree-statement",
      PipelineTestSupport.treeStatement,
      "--run-root",
      c.runRoot.toString,
      "--log-dir",
      c.logDir.toString,
      "--run-id",
      new RunIdAllocator().allocate().value
    ) ++ extra
  }

  test(
    "LocalCandidateRunner main: an invalid or repeated --max-input-bytes exits 2, writes nothing"
  ) {
    Vector(
      Vector(InputFlag, "0"),
      Vector(InputFlag, "-1"),
      Vector(InputFlag, "134217729"),
      Vector(InputFlag, "1e6"),
      Vector(InputFlag, "110100480", InputFlag, "110100480"),
      // A valid work-directory override does not rescue an invalid input override.
      Vector(WorkDirFlag, "1073741824", InputFlag, "134217729")
    ).foreach { extra =>
      val c = newCase("ep-cand-input-refused")
      withClue(extra.mkString(" ")) {
        refusedWritingNothing(
          c,
          "LocalCandidateRunner",
          candidateArgs(c, extra*),
          InputFlag,
          InputBoundOverride.usage
        )
      }
    }
  }

  test(
    "LocalCandidateRunner main: an invalid or repeated --max-work-dir-bytes exits 2, writes nothing"
  ) {
    Vector(
      Vector(WorkDirFlag, "0"),
      Vector(WorkDirFlag, "-1"),
      Vector(WorkDirFlag, "1073741825"),
      Vector(WorkDirFlag, "1GiB"),
      Vector(WorkDirFlag, "1073741824", WorkDirFlag, "1073741824"),
      // A valid input override does not rescue an invalid work-directory override.
      Vector(InputFlag, "110100480", WorkDirFlag, "1073741825")
    ).foreach { extra =>
      val c = newCase("ep-cand-workdir-refused")
      withClue(extra.mkString(" ")) {
        refusedWritingNothing(
          c,
          "LocalCandidateRunner",
          candidateArgs(c, extra*),
          WorkDirFlag,
          WorkDirBoundOverride.usage
        )
      }
    }
  }

  test("LocalCandidateRunner main: both flags reach the child, which prints and records them") {
    val c = newCase("ep-cand-both")
    val exit = entryPoint(
      c,
      "LocalCandidateRunner",
      candidateArgs(c, InputFlag, "110100480", WorkDirFlag, "1073741824")
    )
    val lines = exit.stdout
    withClue(lines.mkString("\n") + exit.stderr) {
      assertResult(0)(exit.code)
      assert(lines.contains("outcome=SUCCEEDED"))
      assert(lines.contains("candidate.run.completion=COMMITTED"))
      // The four bound lines come together, after the run's own lines and before the supervisor's.
      val at = lines.indexOf("max.input.bytes=110100480")
      assert(at > 0)
      assertResult(
        Vector(
          "max.input.bytes=110100480",
          "max.input.bytes.override=true",
          "max.work.dir.bytes=1073741824",
          "max.work.dir.bytes.override=true"
        )
      )(lines.slice(at, at + 4))
      assert(lines.indexWhere(_.startsWith("counter ")) < at, "after the run's own lines")
      assertResult("supervisor.termination=CLEAN_EXIT")(lines(at + 4))
    }
    // The configured run root and log directory are populated by the same entry point.
    assert(Files.isRegularFile(c.logDir.resolve("child.stdout.txt")))
    val runDir = runDirIn(c.runRoot)
    val manifest = text(runDir.resolve(CandidatePipeline.RunManifestFile))
    assertResult(Vector(110100480L))(recorded("maxInputBytes", manifest))
    assertResult(Vector(1073741824L))(recorded("maxWorkDirBytes", manifest))
    assertResult(Vector(1073741824L))(
      recorded("maxWorkDirBytes", text(runDir.resolve(CandidatePipeline.RunOutcomeFile)))
    )
  }

  test("LocalCandidateRunner main: a work-dir bound below the run's use stops it BOUND_EXCEEDED") {
    val c = newCase("ep-cand-below")
    val exit = entryPoint(c, "LocalCandidateRunner", candidateArgs(c, WorkDirFlag, "4096"))
    val lines = exit.stdout
    withClue(lines.mkString("\n") + exit.stderr) {
      assertResult(RunOutcome.BoundExceeded.exitCode)(exit.code)
      assert(lines.contains("outcome=BOUND_EXCEEDED"))
      assert(
        lines.exists(l =>
          l.startsWith("detail=") && l.contains("the work directory passed maxWorkDirBytes 4096")
        )
      )
      assert(lines.contains("candidate.published=false"))
      assert(lines.contains("max.input.bytes=67108864"))
      assert(lines.contains("max.input.bytes.override=false"))
      assert(lines.contains("max.work.dir.bytes=4096"))
      assert(lines.contains("max.work.dir.bytes.override=true"))
    }
    val runDir = runDirIn(c.runRoot)
    assertResult(Vector(4096L))(
      recorded("maxWorkDirBytes", text(runDir.resolve(CandidatePipeline.RunOutcomeFile)))
    )
  }
}
