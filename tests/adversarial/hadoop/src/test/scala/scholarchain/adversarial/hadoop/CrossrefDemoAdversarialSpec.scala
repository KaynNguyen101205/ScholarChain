package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import CrossrefAdversarialSupport._
import SourceAdversarialSupport._

// The C2 consumer (work order 4G-C4 item 1). J02 --source CROSSREF runs over the tracked part-01
// file (REAL_API_SAMPLE, snapshot crossref-doi-cohort-2026-11-04) through LocalSourceRunner, once
// at R=1 and once at R=2, and each is compared with expected/crossref-demo.expected.json. That file
// was written by tests/adversarial/hadoop/tools/expected_crossref_demo.py, a second implementation
// of phase-4g/16 as amended by 17 then 18 that runs no Hadoop, and its SHA-256 was recorded in
// gates/c2-record before any C3 change existed. This spec never edits it; its hash is asserted
// first. Matching follows the rulings in phase-4g/23: every named output is a multiset of lines
// after the run's own RunId is replaced by <RUN_ID> (OQ-C2-3); a listed counter of 0 is satisfied
// only by absence, a non-zero one must be present and equal, and a present counter that is not
// listed fails (OQ-C2-4). Every test here is OBSERVED. Owner of any failure: hadoop-engineer,
// unless the expected file's listed interpretation is shown wrong.
class CrossrefDemoAdversarialSpec extends AnyFunSuite {

  private val ExpectedRelative =
    "tests/adversarial/hadoop/src/test/resources/expected/crossref-demo.expected.json"

  /** gates/c2-record (phase-4g/23). */
  private val ExpectedSha256 = "ffab569cd0e2bf9a7571aca29e096aa234889ab511631ba8b90681d622df83c7"

  private lazy val expectedBytes: Array[Byte] =
    Files.readAllBytes(repositoryRoot.resolve(ExpectedRelative))

  private lazy val expected: ujson.Value = {
    val got = sha(expectedBytes)
    if (got != ExpectedSha256)
      throw new AssertionError("the recorded C2 expected file changed: " + got)
    ujson.read(expectedBytes)
  }

  private final case class Demo(
      reducers: Int,
      run: SupervisedRun,
      stdout: String,
      runId: RunId,
      runDir: Path
  )

  private def launch(reducers: Int): Demo = {
    val root = freshWorkDir("j02-crossref-demo-r" + reducers)
    val runId = freshRunId()
    val args = Array(
      "--input",
      sample.toString,
      "--source",
      "CROSSREF",
      "--evidence-class",
      "REAL_API_SAMPLE",
      "--snapshot",
      CrSnapshot,
      "--base-commit",
      BaseCommit,
      "--tree-statement",
      TreeStatement,
      "--run-root",
      root.resolve("runs").toString,
      "--log-dir",
      root.resolve("logs").toString,
      "--reducers",
      reducers.toString,
      "--run-id",
      runId.value
    )
    val arguments = SourceRunnerArguments.parse(args) match {
      case Right(a) => a
      case Left(m)  => throw new AssertionError(m)
    }
    val run = LocalSourceRunner.supervise(arguments)
    val stdout = fileText(root.resolve("logs").resolve("child.stdout.txt"))
    val runDir = LocalRunSupervisor.runDirOf(root.resolve("runs"), CrSnapshot, runId.value)
    Demo(reducers, run, stdout, runId, runDir)
  }

  private lazy val r1: Demo = launch(1)
  private lazy val r2: Demo = launch(2)
  private def demos: Vector[Demo] = Vector(r1, r2)

  private def gate(d: Demo): Either[PublicationRefused, PublishedOutput] =
    PublicationGate.openSource(
      localFs,
      hadoopPath(d.runDir),
      d.runId,
      CrSnapshot,
      SourceType.Crossref
    )

  private def outputDir(d: Demo): Path = d.runDir.resolve(Job).resolve("output")

  /** Every named output of a run, as sorted masked lines, read through openSource(CROSSREF). */
  private def masked(d: Demo): Map[String, Vector[String]] =
    gate(d) match {
      case Left(r)  => fail(s"R=${d.reducers} is not published: $r\n${d.stdout}")
      case Right(o) =>
        expected("namedOutputs").obj.keys.toVector.map { name =>
          name -> o
            .paths(NamedOutput(name))
            .flatMap(p => linesOf(localOf(p)))
            .map(_.replace(d.runId.value, "<RUN_ID>"))
            .sorted
        }.toMap
    }

  private def outcomeJson(d: Demo): ujson.Value =
    ujson.read(Files.readAllBytes(d.runDir.resolve("run-outcome.json")))

  private def jobCounters(d: Demo): Map[String, Map[String, Long]] = {
    val jobs = outcomeJson(d)("jobs").arr.filter(_("job").str == Job)
    assertResult(1, "SourceNormalizeJob entries in run-outcome.json")(jobs.size)
    jobs
      .head("counters")
      .obj
      .map { case (g, cs) =>
        g -> cs.obj.map { case (n, v) => n -> v.num.toLong }.toMap
      }
      .toMap
  }

  test("OBSERVED: the expected file is byte-identical to the C2 record (SHA-256 asserted first)") {
    assertResult(ExpectedSha256)(sha(expectedBytes))
    assertResult("<RUN_ID>")(expected("run")("runIdMask").str)
    assertResult("CROSSREF")(expected("run")("source").str)
    assertResult(CrSnapshot)(expected("run")("snapshot").str)
    assertResult(Policy)(expected("run")("policyVersion").str)
    assertResult(BatchId)(expected("run")("batchIdInNoLine").str)
  }

  test("OBSERVED: the input is the tracked part-01 file the expected values were derived from") {
    val bound = expected("allowedInputs").arr.find(_("path").str == SamplePath)
    assert(bound.isDefined, "the sample is not an allowed input of the expected file")
    assertResult(SampleSha256)(bound.get("sha256").str)
    assertResult(SampleSha256)(sha(Files.readAllBytes(sample)))
    assertResult(28)(sampleLines.size)
  }

  test("OBSERVED: both runs (R=1, R=2) end with a clean exit 0, SUCCEEDED and published") {
    demos.foreach { d =>
      assertResult(Termination.CleanExit, d.stdout)(d.run.termination)
      assertResult(Some(0), d.stdout)(d.run.exitCode)
      assert(d.stdout.contains("outcome=SUCCEEDED"), d.stdout)
      assert(d.stdout.contains("source.published=true"), d.stdout)
      assert(d.stdout.contains("source.run.completion=COMMITTED"), d.stdout)
      val o = outcomeJson(d)
      assertResult("SUCCEEDED")(o("outcome").str)
      assertResult(0L)(o("exitCode").num.toLong)
      assertResult("CROSSREF")(o("source").str)
      assertResult("REAL_API_SAMPLE")(o("evidenceClass").str)
      assert(gate(d).isRight, gate(d))
    }
  }

  test("OBSERVED: every named output equals the expected multiset after <RUN_ID> substitution") {
    val want = expected("namedOutputs").obj.map { case (k, v) =>
      k -> v.arr.map(_.str).toVector.sorted
    }.toMap
    val problems = for {
      d <- demos
      got = masked(d)
      name <- want.keys.toVector.sorted
      if got(name) != want(name)
    } yield {
      val extra = got(name).diff(want(name))
      val missing = want(name).diff(got(name))
      s"R=${d.reducers} $name: ${extra.size} unexpected, ${missing.size} missing; " +
        s"first unexpected=${extra.headOption.map(_.take(200))} " +
        s"first missing=${missing.headOption.map(_.take(200))}"
    }
    assertResult(Vector.empty)(problems)
    val counts = expected("namedOutputLineCounts").obj.map { case (k, v) => k -> v.num.toInt }
    demos.foreach(d => assertResult(counts.toMap)(masked(d).map { case (k, v) => k -> v.size }))
  }

  test(
    "OBSERVED: no output directory exists beyond the expected names; empty outputs have no part"
  ) {
    val names = expected("namedOutputs").obj.keySet.toSet
    demos.foreach { d =>
      val dirs = entryNames(outputDir(d)).filter(n => Files.isDirectory(outputDir(d).resolve(n)))
      assertResult(Set.empty, s"R=${d.reducers} unexpected output directories")(dirs -- names)
      expected("namedOutputs").obj.foreach { case (name, lines) =>
        if (lines.arr.isEmpty) {
          val parts = regularFiles(outputDir(d).resolve(name))
            .filter(_.getFileName.toString.startsWith("part-"))
            .filter(p => Files.size(p) > 0L)
          assertResult(Vector.empty, s"R=${d.reducers} $name")(parts)
        }
      }
    }
  }

  test("OBSERVED: counters follow the 23 OQ-C2-4 rule (0 only by absence; non-zero exact)") {
    val groups = expected("counters").obj
    val problems = demos.flatMap { d =>
      val have = jobCounters(d)
      val listed = groups.toVector.flatMap { case (g, cs) =>
        cs.obj.toVector.flatMap { case (n, v) =>
          val want = v.num.toLong
          val got = have.get(g).flatMap(_.get(n))
          if (want == 0L && got.isDefined) Some(s"R=${d.reducers} $g/$n present as ${got.get}")
          else if (want != 0L && !got.contains(want))
            Some(s"R=${d.reducers} $g/$n expected $want got $got")
          else None
        }
      }
      val unlisted = have.toVector
        .filter(_._1.startsWith("ScholarChain"))
        .flatMap { case (g, cs) =>
          cs.keys.toVector.collect {
            case n if !groups.get(g).exists(_.obj.contains(n)) =>
              s"R=${d.reducers} $g/$n=${cs(n)} is not listed"
          }
        }
      listed ++ unlisted
    }
    assertResult(Vector.empty)(problems)
    assertResult(42)(groups.values.map(_.obj.size).sum)
  }

  test("OBSERVED: R=1 and R=2 give equal output multisets with the run ID masked") {
    assertResult(masked(r1))(masked(r2))
  }

  test(
    "OBSERVED: manifest and completion carry crossref-slice-v1 and the label, never the batch ID"
  ) {
    demos.foreach { d =>
      val m = ujson.read(Files.readAllBytes(d.runDir.resolve("run-manifest.json")))
      assertResult(Policy)(m("policyVersion").str)
      assertResult(CrSnapshot)(m("snapshot").str)
      assertResult(d.runId.value)(m("runId").str)
      val c = ujson.read(Files.readAllBytes(d.runDir.resolve("source-run-completion.json")))
      assertResult("CROSSREF")(c("source").str)
      assertResult(CrSnapshot)(c("snapshot").str)
      assertResult(28L)(c("inputRecords").num.toLong)
      assertResult(28L)(c("acceptedRecords").num.toLong)
      assertResult(0L)(c("rejectedRecords").num.toLong)
      val parts = regularFiles(outputDir(d)).filter(_.getFileName.toString.startsWith("part-"))
      assert(parts.nonEmpty)
      parts.foreach { p =>
        val text = new String(Files.readAllBytes(p), StandardCharsets.UTF_8)
        assert(!text.contains(BatchId), s"the batch ID is in $p")
      }
    }
  }
}
