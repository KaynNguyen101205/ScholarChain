package scholarchain.hadoop

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.util.concurrent.TimeUnit

import scala.concurrent.duration.*

import org.scalatest.funsuite.AnyFunSuite

import DecisionRunFixture.*

// Bounded subprocess tests of DecisionRunGate.openDecisionRun on actual file-system objects (RR
// section 2.1 item 3; JOBS.md, "Bounded subprocess tests for the new gates", the
// DecisionRunGateFifoSpec table). Each case runs the gate in its own child JVM
// (DecisionGateProbeMain) through LocalRunSupervisor.supervise with SupervisorLimits(30 s, 5 s) and
// LC_ALL=C.UTF-8. A child that does not exit cleanly within the bound fails its test, so a gate that
// opened a FIFO fails by the bound instead of hanging the suite. Each FIFO is made by `mkfifo`
// through ProcessBuilder with no writer, never in process; when `mkfifo` cannot be started the test
// fails, never skips. Trees lie under modules/hadoop/target/resolution-probes/<case>/. Since the
// link-following pre-read of D3 (record phase-5a/358), no case expects the bound: a link or a chain
// of links to a FIFO at the run directory is not strict by row (i) within it. SYNTHETIC.
class DecisionRunGateFifoSpec extends AnyFunSuite {

  private val limits = SupervisorLimits(30.seconds, 5.seconds)
  private val utf8Locale = Map("LC_ALL" -> "C.UTF-8")
  private val root: Path = RunnerArguments.targetRoot.resolve("resolution-probes")

  private val decisionsSegment = "MatchDecisionJob/output/decisions"

  /** What one child run left: how it ended, its stdout lines and its stderr. */
  private final case class ChildRun(run: SupervisedRun, stdout: Vector[String], stderr: String)

  /** Writes the SYNTHETIC tree for `name`, lets `prepare` change it and runs the probe on the run
    * directory in a child, under the bound.
    */
  private def child(
      name: String,
      environment: Map[String, String] = utf8Locale,
      target: Written => Path = _.runDir
  )(prepare: Written => Unit): ChildRun = {
    val caseDir = root.resolve(name)
    deleteTree(caseDir)
    Files.createDirectories(caseDir)
    val w = write(caseDir.resolve("run"))
    prepare(w)
    val logs = caseDir.resolve("log")
    val run = LocalRunSupervisor.supervise(
      "scholarchain.hadoop.DecisionGateProbeMain",
      Vector(target(w).toString),
      caseDir.resolve("jvm-tmp"),
      logs,
      limits,
      environment
    )
    val stderr = new String(Files.readAllBytes(logs.resolve("child.stderr.txt")), "UTF-8")
    val stdout = new String(Files.readAllBytes(logs.resolve("child.stdout.txt")), "UTF-8")
      .split("\n")
      .toVector
    ChildRun(run, stdout, stderr)
  }

  /** `child`, which must exit cleanly within the bound, with its one result line as fields. */
  private def probe(
      name: String,
      environment: Map[String, String] = utf8Locale,
      target: Written => Path = _.runDir
  )(prepare: Written => Unit): Map[String, String] = {
    val c = child(name, environment, target)(prepare)
    withClue(s"$name: ${c.run}; stderr: ${c.stderr.take(2000)}") {
      assertResult(Termination.CleanExit)(c.run.termination)
      assertResult(Some(0))(c.run.exitCode)
    }
    val lines = c.stdout.filter(_.startsWith("PROBE "))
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
      !Files.isRegularFile(at, java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
        !Files.isDirectory(at, java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
        Files.exists(at, java.nio.file.LinkOption.NOFOLLOW_LINKS),
      "mkfifo made no special file at " + at
    )
  }

  private def fifoAt(p: Path): Unit = {
    deleteTree(p)
    mkfifo(p)
  }

  private def linkAt(p: Path, w: Written): Unit = {
    val target = w.runDir.resolveSibling("link-target-" + p.getFileName)
    Files.move(p, target)
    Files.createSymbolicLink(p, target)
  }

  private def directoryAt(p: Path): Unit = {
    deleteTree(p)
    Files.createDirectory(p)
  }

  private def regularAt(p: Path): Unit = {
    deleteTree(p)
    Files.write(p, Array[Byte]('x'.toByte))
  }

  private def notStrict(f: Map[String, String], row: DecisionGateRow, at: String): Unit = {
    assertResult(Some("NOT_STRICT"), f)(f.get("result"))
    assertResult(Some(row.wire), f)(f.get("row"))
    assertResult(Some(at), f)(f.get("at"))
    assertResult(Some("UTF-8"), f)(f.get("encoding"))
  }

  private def files(f: Map[String, String]): Map[String, String] = {
    assertResult(Some("PRESENT"), f)(f.get("result"))
    f("files")
      .split(",")
      .map { e =>
        val i = e.indexOf(':')
        e.take(i) -> e.drop(i + 1)
      }
      .toMap
  }

  private val p0 = partPath(0)
  private val p1 = partPath(1)

  // ---- the regular-file control ------------------------------------------------------------------

  test("control: regular completion, outcome, segments and files are present and bound") {
    val f = probe("control")(_ => ())
    assertResult(Some("true"), f)(f.get("binds"))
    assertResult(Map(p0 -> "PRESENT:SHA_OK", p1 -> "PRESENT:SHA_OK"))(files(f))
    assertResult(Some("UTF-8"))(f.get("encoding"))
  }

  // ---- at the run directory itself (record 328 finding 1) ----------------------------------------

  test("run directory: a FIFO is not strict by row (i), never opened, within the bound") {
    notStrict(
      probe("run-directory-fifo") { w =>
        deleteTree(w.runDir)
        mkfifo(w.runDir)
      },
      DecisionGateRow.RunDirectory,
      "."
    )
  }

  // D3 of record phase-5a/358 (BD-RDL adopted): the pre-read follows links, so a symbolic link at
  // the run directory, or a chain of links, to a FIFO is sorted by row (i) without any open and the
  // child exits cleanly within the bound. Before D3 the first case was the pinned residual (it
  // blocked step (i) until the bound); a regression to the NOFOLLOW_LINKS pre-read fails it by the
  // bound. What remains is the swap race between the pre-read and the open, which is not tested.
  test("run directory: a symbolic link to a FIFO is not strict by row (i) within the bound (D3)") {
    val f = probe("run-directory-link-fifo") { w =>
      val target = w.runDir.resolveSibling("run-fifo-target")
      mkfifo(target)
      deleteTree(w.runDir)
      Files.createSymbolicLink(w.runDir, target)
    }
    notStrict(f, DecisionGateRow.RunDirectory, ".")
  }

  test("run directory: a chain of two links ending at a FIFO is not strict by row (i) (D3)") {
    val f = probe("run-directory-chain-fifo") { w =>
      val target = w.runDir.resolveSibling("run-fifo-target")
      mkfifo(target)
      val middle = w.runDir.resolveSibling("run-fifo-middle-link")
      Files.createSymbolicLink(middle, target)
      deleteTree(w.runDir)
      Files.createSymbolicLink(w.runDir, middle)
    }
    notStrict(f, DecisionGateRow.RunDirectory, ".")
  }

  test("run directory: a parent that is a link to a directory whose final name is a FIFO (D3)") {
    // The probe is given <case>/parent-link/run, where parent-link is a link to <case>/real and
    // <case>/real/run is a FIFO: a link strictly above the last component cannot block.
    val caseDir = root.resolve("run-directory-parent-link-fifo")
    val f = probe(
      "run-directory-parent-link-fifo",
      target = _ => caseDir.resolve("parent-link").resolve("run")
    ) { _ =>
      val real = caseDir.resolve("real")
      Files.createDirectories(real)
      mkfifo(real.resolve("run"))
      Files.createSymbolicLink(caseDir.resolve("parent-link"), real)
    }
    notStrict(f, DecisionGateRow.RunDirectory, ".")
  }

  // ---- at the completion's name ------------------------------------------------------------------

  test("completion: a FIFO is not strict by the (c) first read, within the bound") {
    notStrict(
      probe("completion-fifo")(w => fifoAt(w.completionPath)),
      DecisionGateRow.CompletionFirstRead,
      DecisionRunGate.CompletionName
    )
  }

  test("completion: a symbolic link is not strict") {
    notStrict(
      probe("completion-link")(w => linkAt(w.completionPath, w)),
      DecisionGateRow.CompletionFirstRead,
      DecisionRunGate.CompletionName
    )
  }

  test("completion: a directory is not strict") {
    notStrict(
      probe("completion-directory")(w => directoryAt(w.completionPath)),
      DecisionGateRow.CompletionFirstRead,
      DecisionRunGate.CompletionName
    )
  }

  test("completion: missing is absent") {
    val f = probe("completion-missing")(w => Files.delete(w.completionPath))
    assertResult(Some("ABSENT"), f)(f.get("result"))
  }

  // ---- at the outcome's name ---------------------------------------------------------------------

  test("outcome: a FIFO is not strict by the (o) first read, within the bound") {
    notStrict(
      probe("outcome-fifo")(w => fifoAt(w.outcomePath)),
      DecisionGateRow.OutcomeFirstRead,
      DecisionRunGate.OutcomeName
    )
  }

  test("outcome: a symbolic link is not strict") {
    notStrict(
      probe("outcome-link")(w => linkAt(w.outcomePath, w)),
      DecisionGateRow.OutcomeFirstRead,
      DecisionRunGate.OutcomeName
    )
  }

  test("outcome: a directory is not strict") {
    notStrict(
      probe("outcome-directory")(w => directoryAt(w.outcomePath)),
      DecisionGateRow.OutcomeFirstRead,
      DecisionRunGate.OutcomeName
    )
  }

  test("outcome: missing is not strict, never absent") {
    notStrict(
      probe("outcome-missing")(w => Files.delete(w.outcomePath)),
      DecisionGateRow.OutcomeFirstRead,
      DecisionRunGate.OutcomeName
    )
  }

  // ---- at a directory segment --------------------------------------------------------------------

  test("segment: a FIFO is not strict by the (ii) relative read, within the bound") {
    notStrict(
      probe("segment-fifo")(w => fifoAt(w.at(decisionsSegment))),
      DecisionGateRow.SegmentRead,
      decisionsSegment
    )
  }

  test("segment: a symbolic link is absent") {
    val f = probe("segment-link")(w => linkAt(w.at(decisionsSegment), w))
    assertResult(Some("false"), f)(f.get("binds"))
    assertResult(
      Map(p0 -> "ABSENT:SEGMENT_READ", p1 -> "ABSENT:SEGMENT_READ")
    )(files(f))
  }

  test("segment: a regular file is not strict") {
    notStrict(
      probe("segment-regular")(w => regularAt(w.at(decisionsSegment))),
      DecisionGateRow.SegmentRead,
      decisionsSegment
    )
  }

  test("segment: missing is absent") {
    val f = probe("segment-missing")(w => deleteTree(w.at(decisionsSegment)))
    assertResult(Some("false"), f)(f.get("binds"))
    assertResult(
      Map(p0 -> "ABSENT:SEGMENT_READ", p1 -> "ABSENT:SEGMENT_READ")
    )(files(f))
  }

  // ---- at a listed file --------------------------------------------------------------------------

  test("listed file: a FIFO is not strict by the (iii) first read, within the bound") {
    notStrict(
      probe("file-fifo")(w => fifoAt(w.at(p0))),
      DecisionGateRow.FileFirstRead,
      p0
    )
  }

  test("listed file: a symbolic link is absent") {
    val f = probe("file-link")(w => linkAt(w.at(p0), w))
    assertResult(Some("false"), f)(f.get("binds"))
    assertResult(Map(p0 -> "ABSENT:FILE_FIRST_READ", p1 -> "PRESENT:SHA_OK"))(files(f))
  }

  test("listed file: a directory is not strict") {
    notStrict(
      probe("file-directory")(w => directoryAt(w.at(p1))),
      DecisionGateRow.FileFirstRead,
      p1
    )
  }

  test("listed file: missing is absent") {
    val f = probe("file-missing")(w => Files.delete(w.at(p1)))
    assertResult(Some("false"), f)(f.get("binds"))
    assertResult(Map(p0 -> "PRESENT:SHA_OK", p1 -> "ABSENT:FILE_FIRST_READ"))(files(f))
  }

  // ---- identity and the encoding guard -----------------------------------------------------------

  test("two listed paths that are hard links to one file are not strict") {
    val f = probe("hard-links") { w =>
      val bytes = Files.readAllBytes(w.at(p0))
      Files.delete(w.at(p1))
      Files.createLink(w.at(p1), w.at(p0))
      val dc = ok(
        scholarchain.domain.DecisionRunCompletion.create(
          w.completion.runId,
          w.completion.snapshot,
          w.completion.decisionPolicyVersion,
          w.completion.evidenceClass,
          w.paths.map(p => scholarchain.domain.DcListedFile(p, bytes.length.toLong, sha256(bytes))),
          w.completion.candidate,
          w.completion.upstreams,
          w.completion.records,
          w.completion.producer,
          w.completion.jobs
        )
      )
      rewriteCompletion(w, dc)
    }
    notStrict(f, DecisionGateRow.SharedFileKey, p1)
  }

  test("a child started with LC_ALL=C stops FILE_NAME_ENCODING_UNSUPPORTED, nothing classified") {
    val f = probe("encoding-c", Map("LC_ALL" -> "C")) { w =>
      // A FIFO at the completion: a gate that read anything before the guard would classify it.
      fifoAt(w.completionPath)
    }
    assertResult(Some("ENCODING_UNSUPPORTED"), f)(f.get("result"))
    assertResult(Some("FILE_NAME_ENCODING_UNSUPPORTED"), f)(f.get("stop"))
    assert(!f.get("encoding").contains("UTF-8"), f)
    assert(!f.contains("row"), f)
  }
}
