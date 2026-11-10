package scholarchain.hadoop

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path}
import java.util.concurrent.TimeUnit

import scala.concurrent.duration.*

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.ResolutionArtifact

import ResolutionRunFixture.*

// Bounded subprocess tests of the resolution gate on actual file-system objects (RR section 2.1
// item 3; JOBS.md, "Bounded subprocess tests for the new gates", ResolutionGateFifoSpec; work order
// 383, I2b). Each case runs the gate in its own child JVM (ResolutionGateProbeMain) through
// LocalRunSupervisor.supervise with SupervisorLimits(30 s, 5 s) and LC_ALL=C.UTF-8, on a SYNTHETIC
// run written by ResolutionRunFixture whose upstreams are the real SYNTHETIC chain. A child that does
// not exit cleanly within the bound fails its test, so a gate that opened a FIFO fails by the bound
// instead of hanging the suite. Each FIFO is made by `mkfifo` through ProcessBuilder with no writer,
// never in process; when `mkfifo` cannot be started the test fails, never skips. Trees lie under
// modules/hadoop/target/resolution-probes/<case>/. No case expects the bound (D3). SYNTHETIC.
class ResolutionGateFifoSpec extends AnyFunSuite {

  private val limits = SupervisorLimits(30.seconds, 5.seconds)
  private val utf8Locale = Map("LC_ALL" -> "C.UTF-8")
  private val root: Path = RunnerArguments.targetRoot.resolve("resolution-probes")
  private lazy val chain: Chain = ResolutionRunFixture.chain

  private val a0 = part(ResolutionArtifact.Authorships, 0)

  /** Writes the SYNTHETIC run for `name`, lets `prepare` change it and runs the probe in a child
    * under the bound, which must exit cleanly; returns the result line's fields.
    */
  private def probe(
      name: String,
      mode: String,
      environment: Map[String, String] = utf8Locale,
      at: Written => Path = _.runDir
  )(prepare: Written => Unit): Map[String, String] = {
    val caseDir = root.resolve("resolution-" + name)
    DecisionRunFixture.deleteTree(caseDir)
    Files.createDirectories(caseDir)
    val w = write(caseDir.resolve("run"), chain.upstreams)
    prepare(w)
    val logs = caseDir.resolve("log")
    val arguments = Vector(at(w).toString, w.runId.value, w.snapshot, mode) ++
      (if (mode == "in-run") Vector(w.completionSha256) else Vector.empty)
    val run = LocalRunSupervisor.supervise(
      "scholarchain.hadoop.ResolutionGateProbeMain",
      arguments,
      caseDir.resolve("jvm-tmp"),
      logs,
      limits,
      environment
    )
    val stderr = new String(Files.readAllBytes(logs.resolve("child.stderr.txt")), "UTF-8")
    val stdout = new String(Files.readAllBytes(logs.resolve("child.stdout.txt")), "UTF-8")
      .split("\n")
      .toVector
    withClue(s"$name: $run; stdout: $stdout; stderr: ${stderr.take(2000)}") {
      assertResult(Termination.CleanExit)(run.termination)
      assertResult(Some(0))(run.exitCode)
    }
    val lines = stdout.filter(_.startsWith("PROBE "))
    assertResult(1, name)(lines.length)
    lines.head
      .split(" ")
      .drop(1)
      .map { f =>
        val i = f.indexOf('=')
        f.take(i) -> f.drop(i + 1)
      }
      .toMap
  }

  /** `mkfifo` with no writer, never in process. Fails the test, never skips, when it cannot run. */
  private def mkfifo(at: Path): Unit = {
    val process =
      try new ProcessBuilder("mkfifo", at.toString).redirectErrorStream(true).start()
      catch {
        case e: IOException => fail("mkfifo cannot be started, so this test cannot run: " + e)
      }
    process.getOutputStream.close()
    if (!process.waitFor(10, TimeUnit.SECONDS)) {
      process.destroyForcibly()
      fail("mkfifo did not finish within 10 s")
    }
    val output = new String(process.getInputStream.readAllBytes(), StandardCharsets.UTF_8)
    assertResult(0, "mkfifo " + at + ": " + output)(process.exitValue())
    assert(
      !Files.isRegularFile(at, LinkOption.NOFOLLOW_LINKS) &&
        !Files.isDirectory(at, LinkOption.NOFOLLOW_LINKS) &&
        Files.exists(at, LinkOption.NOFOLLOW_LINKS),
      "mkfifo made no special file at " + at
    )
  }

  private def fifoAt(p: Path): Unit = {
    DecisionRunFixture.deleteTree(p)
    mkfifo(p)
  }

  private def refused(f: Map[String, String], code: ResolutionRefusal): Unit = {
    assertResult(Some("REFUSED"), f)(f.get("result"))
    assertResult(Some(code.wire), f)(f.get("code"))
    assertResult(Some("UTF-8"), f)(f.get("encoding"))
  }

  // ---- the control -------------------------------------------------------------------------------

  test("control: the seam run is accepted under the test-only set; the public gate refuses it") {
    assertResult(Some("ACCEPTED"))(probe("control", "synthetic")(_ => ()).get("result"))
    refused(probe("control-public", "public")(_ => ()), ResolutionRefusal.PolicyNotAccepted)
  }

  // ---- the run directory (D3) ----------------------------------------------------------------------

  test("run directory: a FIFO, a link to one and a chain of links to one are not opened (D3)") {
    refused(
      probe("run-fifo", "public") { w =>
        DecisionRunFixture.deleteTree(w.runDir)
        mkfifo(w.runDir)
      },
      ResolutionRefusal.RunDirectoryNotOpened
    )
    refused(
      probe("run-link-fifo", "public") { w =>
        val target = w.runDir.resolveSibling("run-fifo-target")
        mkfifo(target)
        DecisionRunFixture.deleteTree(w.runDir)
        Files.createSymbolicLink(w.runDir, target)
      },
      ResolutionRefusal.RunDirectoryNotOpened
    )
    refused(
      probe("run-chain-fifo", "public") { w =>
        val target = w.runDir.resolveSibling("run-fifo-target")
        mkfifo(target)
        val middle = w.runDir.resolveSibling("run-fifo-middle")
        Files.createSymbolicLink(middle, target)
        DecisionRunFixture.deleteTree(w.runDir)
        Files.createSymbolicLink(w.runDir, middle)
      },
      ResolutionRefusal.RunDirectoryNotOpened
    )
  }

  test(
    "run directory: a parent link to a directory whose final name is a FIFO is not opened (D3)"
  ) {
    // Record phase-5a/397 finding 2: the case the decision gate's FIFO spec has, for openResolution.
    // runDir is <case>/parent-link/run, where parent-link is a link to <case>/parent-real, in which
    // `run` is a FIFO with no writer.
    refused(
      probe(
        "run-parent-link-fifo",
        "public",
        at = w => w.runDir.resolveSibling("parent-link").resolve("run")
      ) { w =>
        val real = w.runDir.resolveSibling("parent-real")
        Files.createDirectory(real)
        mkfifo(real.resolve("run"))
        Files.createSymbolicLink(w.runDir.resolveSibling("parent-link"), real)
      },
      ResolutionRefusal.RunDirectoryNotOpened
    )
  }

  // ---- (a) and (g) -------------------------------------------------------------------------------

  test("(a): a FIFO at the completion is COMPLETION_NOT_REGULAR within the bound") {
    refused(
      probe("completion-fifo", "public")(w => fifoAt(w.completionPath)),
      ResolutionRefusal.CompletionNotRegular
    )
  }

  test("(g): a FIFO at the outcome is OUTCOME_NOT_READABLE within the bound") {
    refused(
      probe("outcome-fifo", "public")(w => fifoAt(w.outcomePath)),
      ResolutionRefusal.OutcomeNotReadable
    )
  }

  // ---- Jobs ----------------------------------------------------------------------------------------

  test(
    "Jobs: a FIFO at job-completion.json, at the job segment or at output is JOB_COMPLETION_NOT_REGULAR"
  ) {
    refused(
      probe("job-completion-fifo", "synthetic")(w => fifoAt(w.jobCompletionPath)),
      ResolutionRefusal.JobCompletionNotRegular
    )
    refused(
      probe("job-segment-fifo", "synthetic")(w => fifoAt(w.at(Job))),
      ResolutionRefusal.JobCompletionNotRegular
    )
    refused(
      probe("output-segment-fifo", "synthetic")(w => fifoAt(w.output)),
      ResolutionRefusal.JobCompletionNotRegular
    )
  }

  // ---- (c) and (e) ---------------------------------------------------------------------------------

  test(
    "(c): a FIFO at an artifact directory holding a listed file, or at a listed part, is FILE_NOT_REGULAR"
  ) {
    for (a <- Vector(ResolutionArtifact.Authorships, ResolutionArtifact.DerivedDecisions))
      refused(
        probe("artifact-segment-fifo-" + dirOf(a), "synthetic")(w =>
          fifoAt(w.output.resolve(dirOf(a)))
        ),
        ResolutionRefusal.FileNotRegular
      )
    refused(
      probe("listed-part-fifo", "synthetic")(w => fifoAt(w.at(a0))),
      ResolutionRefusal.FileNotRegular
    )
  }

  test("(e) D8: a FIFO, or a link to one, at a sidecar name is UNLISTED_ENTRY, never opened") {
    val sidecar = Output + "/authorships/.part-r-00000.crc"
    refused(
      probe("sidecar-fifo", "synthetic")(w => fifoAt(w.at(sidecar))),
      ResolutionRefusal.UnlistedEntry
    )
    refused(
      probe("sidecar-link-fifo", "synthetic") { w =>
        val target = w.runDir.resolveSibling("sidecar-fifo-target")
        mkfifo(target)
        DecisionRunFixture.deleteTree(w.at(sidecar))
        Files.createSymbolicLink(w.at(sidecar), target)
      },
      ResolutionRefusal.UnlistedEntry
    )
  }

  // ---- (p), in run ---------------------------------------------------------------------------------

  test("(p): a FIFO at _SUCCESS, at an unlisted top-level name and in rejects/ (in run)") {
    refused(
      probe("success-fifo", "in-run")(w => fifoAt(w.output.resolve("_SUCCESS"))),
      ResolutionRefusal.SuccessMarkerNotRegular
    )
    refused(
      probe("top-level-fifo", "in-run")(w => mkfifo(w.output.resolve("extra-fifo"))),
      ResolutionRefusal.UnlistedEntry
    )
    refused(
      probe("rejects-fifo", "in-run") { w =>
        Files.createDirectories(w.output.resolve("rejects"))
        mkfifo(w.output.resolve("rejects/part-r-00000"))
      },
      ResolutionRefusal.UnlistedEntry
    )
  }

  // ---- the encoding guard ----------------------------------------------------------------------------

  test("a child started with LC_ALL=C stops FILE_NAME_ENCODING_UNSUPPORTED before any read") {
    val f = probe("encoding-c", "public", Map("LC_ALL" -> "C"))(w => fifoAt(w.completionPath))
    assertResult(Some("REFUSED"), f)(f.get("result"))
    assertResult(Some(ResolutionRefusal.FileNameEncodingUnsupported.wire), f)(f.get("code"))
    assert(!f.get("encoding").contains("UTF-8"), f)
  }
}
