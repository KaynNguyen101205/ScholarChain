package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import IdentifierAdversarialSupport._

// The real-sample demonstration: the tracked DBLP sample through the accepted DBLP driver
// (REAL_RESERIALIZED), the tracked OpenAlex API sample through the accepted J02 driver
// (REAL_API_SAMPLE), then the identifier run through LocalIdentifierRunner in a fresh directory,
// compared with expected/identifier-demo.expected.json. That file is written by
// tests/adversarial/hadoop/tools/expected_identifier_demo.py (python3 -I -B, standard library only),
// a second implementation of the frozen design that runs no Hadoop. Owner of any failure:
// hadoop-engineer, unless the expected file's listed interpretation is shown wrong.
//
// NOT LINKAGE YIELD: the OpenAlex DOIs were allowlisted from these same DBLP records, so every
// agreement shown here holds by construction.
class IdentifierDemoAdversarialSpec extends AnyFunSuite {

  private lazy val expected: ujson.Value = ujson.read(
    Files.readAllBytes(
      repositoryRoot.resolve(
        "tests/adversarial/hadoop/src/test/resources/expected/identifier-demo.expected.json"
      )
    )
  )

  private lazy val snaps = expected("snapshots")

  private lazy val dblp = {
    val input = repositoryRoot.resolve(expected("inputs")("dblp")("path").str)
    val root = freshWorkDir("j03-demo-dblp")
    val params = DblpAdversarialSupport.paramsFor(
      root,
      input,
      snapshot = snaps("dblp").str,
      evidence = EvidenceClass.RealReserialized
    )
    requireSucceeded(DblpAdversarialSupport.runParams(root, params))
  }

  private lazy val source = {
    val input = repositoryRoot.resolve(expected("inputs")("openalex")("path").str)
    val root = freshWorkDir("j03-demo-source")
    val params = SourceAdversarialSupport.paramsFor(
      root,
      input,
      snapshot = snaps("source").str,
      evidence = SourceEvidenceClass.RealApiSample,
      // Pinned to openalex-slice-v1 (4C-TE-2): identifier-demo.expected.json records
      // originPolicyVersion openalex-slice-v1 and is not re-frozen. J03 accepting v2 is covered
      // by IdentifierSyntheticAdversarialSpec and LabelPrescanAdversarialSpec.
      openAlexPolicy = Some(SourceAdversarialSupport.OpenAlexV1)
    )
    requireSucceeded(SourceAdversarialSupport.runParams(root, params))
  }

  private final case class Demo(run: SupervisedRun, stdout: String, runId: RunId, runDir: Path)

  private lazy val demo: Demo = {
    val root = freshWorkDir("j03-demo")
    val runId = freshRunId()
    val args = Array(
      "--dblp-run-dir",
      dblp.runDir.toString,
      "--dblp-run-id",
      dblp.runId.value,
      "--dblp-snapshot",
      dblp.snapshot,
      "--source-run-dir",
      source.runDir.toString,
      "--source-run-id",
      source.runId.value,
      "--source-snapshot",
      source.snapshot,
      "--snapshot",
      snaps("identifier").str,
      "--base-commit",
      BaseCommit,
      "--tree-statement",
      TreeStatement,
      "--run-root",
      root.resolve("runs").toString,
      "--log-dir",
      root.resolve("logs").toString,
      "--run-id",
      runId.value
    )
    val arguments =
      IdentifierRunnerArguments.parse(args).fold(m => throw new AssertionError(m), identity)
    val run = LocalIdentifierRunner.supervise(arguments)
    val stdout = fileText(root.resolve("logs").resolve("child.stdout.txt"))
    Demo(
      run,
      stdout,
      runId,
      LocalRunSupervisor.runDirOf(root.resolve("runs"), snaps("identifier").str, runId.value)
    )
  }

  private def gate: Either[PublicationRefused, IdentifierPublished] =
    PublicationGate.openIdentifier(
      DblpAdversarialSupport.localFs,
      DblpAdversarialSupport.hadoopPath(demo.runDir),
      demo.runId,
      snaps("identifier").str
    )

  private def lines(job: String, output: NamedOutput): Vector[String] =
    gate match {
      case Left(r)  => fail(s"the demo run is not published: $r\n${demo.stdout}")
      case Right(p) =>
        val out = if (job == Index) p.index else p.join
        out.paths(output).flatMap(path => linesOf(java.nio.file.Paths.get(path.toUri)))
    }

  /** `counter <job> <group> <name>=<value>` lines of the child's stdout. */
  private lazy val counters: Map[(String, String), Long] =
    demo.stdout.linesIterator.collect {
      case line if line.startsWith("counter ") =>
        val parts = line.split(" ", 4)
        val Array(name, value) = parts(3).split("=", 2)
        (parts(1), name) -> value.toLong
    }.toMap

  private def substituted(record: ujson.Value): ujson.Value =
    ujson.read(
      ujson
        .write(record)
        .replace("<ID_RUN>", demo.runId.value)
        .replace("<DBLP_RUN>", dblp.runId.value)
        .replace("<SOURCE_RUN>", source.runId.value)
    )

  private def byId(ls: Vector[String], key: String): Map[String, ujson.Value] =
    ls.map(l => ujson.read(l)).map(v => v(key).str -> v).toMap

  test("the tracked inputs are the ones the expected file was computed from") {
    Vector("dblp", "openalex").foreach { k =>
      val e = expected("inputs")(k)
      val bytes = Files.readAllBytes(repositoryRoot.resolve(e("path").str))
      assertResult(e("bytes").num.toLong, k)(bytes.length.toLong)
      assertResult(e("sha256").str, k)(sha(bytes))
    }
  }

  test("the demonstration succeeds through LocalIdentifierRunner and is REAL_SAMPLE_DERIVED") {
    assertResult(Some(0), demo.stdout)(demo.run.exitCode)
    assert(demo.stdout.contains("outcome=SUCCEEDED"), demo.stdout)
    assert(demo.stdout.contains("evidence.class=" + expected("evidenceClass").str), demo.stdout)
    assert(demo.stdout.contains("identifier.run.completion=COMMITTED"), demo.stdout)
    assert(gate.isRight, gate)
  }

  test("every expected J03 and J04 counter equals the job's") {
    val wrong = Vector(Index, Join).flatMap { job =>
      expected("counters")(job).obj.toVector.collect {
        case (name, v) if counters.getOrElse((job, name), 0L) != v.num.toLong =>
          s"$job $name expected ${v.num.toLong} got ${counters.getOrElse((job, name), 0L)}"
      }
    }
    assert(wrong.isEmpty, wrong.mkString("\n"))
  }

  test("line counts per output") {
    val outs = Map(
      s"$Index/observations" -> (Index, IdentifierOutputs.Observations),
      s"$Index/rejects" -> (Index, IdentifierOutputs.Rejects),
      s"$Index/stats" -> (Index, IdentifierOutputs.Stats),
      s"$Join/groups" -> (Join, IdentifierOutputs.Groups),
      s"$Join/conflicts" -> (Join, IdentifierOutputs.Conflicts),
      s"$Join/stats" -> (Join, IdentifierOutputs.Stats)
    )
    val wrong = expected("lineCounts").obj.toVector.collect {
      case (k, v) if lines(outs(k)._1, outs(k)._2).size.toLong != v.num.toLong =>
        s"$k expected ${v.num.toLong} got ${lines(outs(k)._1, outs(k)._2).size}"
    }
    assert(wrong.isEmpty, wrong.mkString("\n"))
  }

  test("every observation record equals the independently computed one") {
    val got = byId(lines(Index, IdentifierOutputs.Observations), "observationId")
    val want = expected("observations").arr
      .map(o => o("observationId").str -> substituted(o("record")))
      .toMap
    assertResult(want.keySet)(got.keySet)
    val wrong = want.collect { case (id, v) if got(id) != v => s"$id\n want $v\n got  ${got(id)}" }
    assert(wrong.isEmpty, wrong.mkString("\n"))
  }

  test(
    "every group record equals the independently computed one, members and sourcePaths included"
  ) {
    val got = byId(lines(Join, IdentifierOutputs.Groups), "groupId")
    val want = expected("groups").arr.map(g => g("groupId").str -> substituted(g("record"))).toMap
    assertResult(want.keySet)(got.keySet)
    val wrong = want.collect { case (id, v) if got(id) != v => s"$id\n want $v\n got  ${got(id)}" }
    assert(wrong.isEmpty, wrong.mkString("\n"))
    measure(
      "j03/j04 demo groups " + expected("groups").arr
        .map(g =>
          s"${g("namespace").str}:${g("normalizedValue").str}/${g("subjectCount").num.toLong}"
        )
        .mkString(" ")
    )
  }

  test("every conflict record equals the independently computed one") {
    val got = byId(lines(Join, IdentifierOutputs.Conflicts), "conflictId")
    val want =
      expected("conflicts").arr.map(c => c("conflictId").str -> substituted(c("record"))).toMap
    assertResult(want.keySet)(got.keySet)
    val wrong = want.collect { case (id, v) if got(id) != v => s"$id\n want $v\n got  ${got(id)}" }
    assert(wrong.isEmpty, wrong.mkString("\n"))
  }
}
