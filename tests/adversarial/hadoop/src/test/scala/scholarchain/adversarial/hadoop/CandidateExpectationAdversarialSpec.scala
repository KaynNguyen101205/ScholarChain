package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import CandidateAdversarialSupport._

// Whole-run comparisons with the independent expectations of
// tests/contracts/tools/candidate_expected.py (run mode), which derives every block, coverage
// line, candidate (features and IDs), link, overflow record and counter of a candidate run from
// the committed upstream outputs, the frozen policy documents and next-slice-4e/19, 14 and 12, and
// reads hadoop's JOBS.md and CandidateCounters.scala for the file layout and counter names only.
//
// Two groups of runs:
//   - the bounded offline demonstration of 12 s9 (runs (a) and (b), 12 s6 design run parameters)
//     over fresh upstream runs of the two TRACKED REAL SAMPLES, with the labels of the P3 baseline
//     runs, so every ID equals the committed expectation computed from real-r1, openalex-r1 and
//     identifier-r1 under modules/hadoop/target/4e/baseline. Real record shapes only: not scale,
//     skew, blocking recall, reduction ratio or linkage quality;
//   - SYNTHETIC fixtures (CandidateAdversarialFixtures) for the P2 cap and the oversize ladder.
//
// A difference is reported in full and left failing. Owner: hadoop-engineer, unless the
// expectation's reading is shown wrong against the policy or JOBS.md (test-engineer). Counters
// whose value JOBS.md does not state (five catalog counters of J05i and J05s, after repair
// 4E-TEST-R2) are compared in a separate test, as interpretations; every other counter, every
// README counter included, is value-asserted.
class CandidateExpectationAdversarialSpec extends AnyFunSuite {

  // ---- the real-sample demonstration --------------------------------------------------------

  private val DemoDblpSnap = "2026-10-03"
  private val DemoSourceSnap = "api-pilot-2026-11-02"
  private val DemoIdentifierSnap = DemoDblpSnap + "__" + DemoSourceSnap

  private lazy val demoUp: Up = {
    import IdentifierAdversarialSupport._
    val dRoot = freshWorkDir("cand-demo-dblp")
    val dInput = repositoryRoot.resolve("datasets/samples/dblp-real/dblp-real-sample.xml")
    val d = requireSucceeded(
      DblpAdversarialSupport.runParams(
        dRoot,
        DblpAdversarialSupport.paramsFor(
          dRoot,
          dInput,
          snapshot = DemoDblpSnap,
          evidence = EvidenceClass.RealReserialized
        )
      )
    )
    val sRoot = freshWorkDir("cand-demo-source")
    val sInput =
      repositoryRoot.resolve("datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl")
    val s = requireSucceeded(
      SourceAdversarialSupport.runParams(
        sRoot,
        SourceAdversarialSupport.paramsFor(
          sRoot,
          sInput,
          snapshot = DemoSourceSnap,
          evidence = SourceEvidenceClass.RealApiSample,
          // Pinned to openalex-slice-v1 (4C-TE-2): the candidate run accepts only v1, and the
          // frozen demo expectations were computed on a v1 source run.
          openAlexPolicy = Some(SourceAdversarialSupport.OpenAlexV1)
        )
      )
    )
    val i =
      runIdentifier("cand-demo-identifier", Vector(up(d), up(s)), snapshot = DemoIdentifierSnap)
    if (i.outcome != RunOutcome.Succeeded) throw new AssertionError(i.describe)
    Up(d, s, i)
  }

  private val demoConfigs = Map(
    // Byte-identical copies of the orchestrator's step 7 profiles (repair 4E-TEST-R2, final review
    // 30 finding 1): sha256 53135da6... and fedee463..., as the expectation files record. No test
    // reads under docs/agent-runs.
    "a" -> committedConfig("demo-a.conf"),
    "b" -> committedConfig("demo-b.conf")
  )

  private lazy val demo: Map[String, CRun] =
    demoConfigs.map { case (k, c) => k -> runCommitted("cand-demo-" + k, demoUp.runs, c) }

  // ---- the synthetic expectation runs -------------------------------------------------------

  // name -> (upstreams, committed configuration, run parameters, reducers, expectation file)
  private def syntheticSpec(name: String): (Up, String, CandidateBounds, Int, String) = {
    import CandidateAdversarialFixtures._
    val inline2 = testBounds.copy(maxInlineBlockIds = 2)
    name match {
      case "p2-cap1"          => (p2, "p2-cap1", p2Bounds, 2, name)
      case "p2-cap2"          => (p2, "p2-cap2", p2Bounds, 2, name)
      case "p2-cap3"          => (p2, "p2-cap3", p2Bounds, 2, name)
      case "p2-keys1"         => (p2, "p2-cap3", p2Bounds.copy(maxKeysPerSubject = 1), 2, name)
      case "p2-keybytes14"    => (p2, "p2-cap3", p2Bounds.copy(maxKeyBytes = 14), 2, name)
      case "ladder-ctx100"    => (ladder, "ladder-ctx100", inline2, 2, name)
      case "ladder-ctx100-r3" => (ladder, "ladder-ctx100", inline2, 3, "ladder-ctx100")
      case "ladder-ctx1"      => (ladder, "ladder-ctx1", inline2, 2, name)
      case "edge"             => (edge, "p2-cap3", testBounds, 2, name)
    }
  }

  private lazy val synthetic: Map[String, CRun] = Map(
    "p2-cap1" -> CandidateAdversarialFixtures.p2Cap1,
    "p2-cap2" -> CandidateAdversarialFixtures.p2Cap2,
    "p2-cap3" -> CandidateAdversarialFixtures.p2Cap3
  ).withDefault { name =>
    val (up, config, bounds, reducers, _) = syntheticSpec(name)
    val root = freshWorkDir("cand-exp-" + name)
    val p = params(root, up.runs, committedConfig(config + ".conf"), bounds, reducers = reducers)
    CRun(root, p, CandidatePipeline.run(p))
  }

  private val cache = scala.collection.concurrent.TrieMap.empty[String, CRun]

  private def expectedName(name: String): String =
    if (name.length == 1) s"candidate-demo-$name.expected.json"
    else s"candidate-synthetic-${syntheticSpec(name)._5}.expected.json"

  private def runOf(name: String): CRun =
    if (name.length == 1) demo(name) else cache.getOrElseUpdate(name, synthetic(name))

  private val names =
    Vector(
      "a",
      "b",
      "p2-cap1",
      "p2-cap2",
      "p2-cap3",
      "p2-keys1",
      "p2-keybytes14",
      "ladder-ctx100",
      "ladder-ctx100-r3",
      "ladder-ctx1",
      "edge"
    )

  test("the demonstration inputs are the tracked samples, unchanged since the baseline") {
    // The fresh upstream files hold exactly the line counts the expectation was computed from.
    val e = expectedFile(expectedName("a"))
    val dirs = Map(
      "DblpExtractJob" -> demoUp.dblp.runDir,
      "SourceNormalizeJob" -> demoUp.source.runDir,
      "ExactIdentifierIndexJob" -> demoUp.identifier.runDir,
      "ExactIdentifierJoinJob" -> demoUp.identifier.runDir
    )
    // Per (job, output): the part layout depends on the reducer count, the lines do not.
    def output(x: ujson.Value): (String, String) = (x("job").str, x("path").str.takeWhile(_ != '/'))
    val want = e("upstream")("computedFrom").arr.toVector
      .groupMapReduce(output)(_("lines").num.toLong)(_ + _)
    assertResult(7)(want.size)
    want.foreach { case ((job, out), n) =>
      val dir = dirs(job).resolve(job).resolve("output").resolve(out)
      assertResult(n, s"$job/$out")(partFiles(dir).map(f => linesOf(f).size.toLong).sum)
    }
    assertResult(DemoIdentifierSnap)(demoUp.identifier.params.snapshot)
  }

  names.foreach { name =>
    test(s"run $name: the outcome, and the recorded configuration and run parameters") {
      val e = expectedFile(expectedName(name))
      val r = runOf(name)
      assertResult(e("expectedOutcome")("outcome").str, r.describe)(r.outcome.wire)
      val rec = jsonFile(outcomePath(r))("recorded")
      Vector(
        "blockingMaxBlockSize",
        "blockingMaxCandidatesPerMention",
        "blockingMaxContextKeysPerMention",
        "configVersion"
      ).foreach(k => assertResult(e("config")(k), k)(rec(k)))
      assertResult(e("config")("sha256"))(rec("configSha256"))
      assertResult(e("runParameters")("maxKeysPerSubject"))(rec("maxKeysPerSubject"))
      assertResult(e("runParameters")("maxKeyBytes"))(rec("maxKeyBytes"))
      assertResult(e("runParameters")("maxInlineBlockIds"))(rec("maxInlineBlockIds"))
    }

    test(s"run $name: every block, coverage line, candidate, link and overflow record") {
      val e = expectedFile(expectedName(name))
      val r = runOf(name)
      val diffs = differences(r, e)
      measure(s"candidate expectation $name: ${diffs.size} difference(s); summary ${e("summary")}")
      assert(diffs.isEmpty, diffs.mkString("\n"))
    }

    test(s"run $name: every counter whose meaning JOBS.md states") {
      val (stated, _) = counterDifferences(runOf(name), expectedFile(expectedName(name)))
      assert(stated.isEmpty, stated.mkString("\n"))
    }

    // JOBS.md does not state these values, so a different reading is not a defect of either side.
    // The test requires each such counter to be reported, and records every disagreement with the
    // expectation's reading as a measurement for hadoop-engineer to state in JOBS.md.
    test(s"run $name: every counter the expectation interprets is reported (readings measured)") {
      val e = expectedFile(expectedName(name))
      val r = runOf(name)
      val (_, interpreted) = counterDifferences(r, e)
      interpreted.foreach(d => measure(s"candidate interpreted counter $name: $d"))
      val absent = interpreted.filter(_.endsWith("actual absent"))
      assert(absent.isEmpty, absent.mkString("\n"))
    }
  }

  test("the comparison is not vacuous: one changed feature value, block member or link is seen") {
    val r = CandidateAdversarialFixtures.p2Cap3
    val e = expectedFile(expectedName("p2-cap3"))
    assert(differences(r, e).isEmpty)
    val f = ujson.read(ujson.write(e))
    val feature = f("stagedCandidates")(0)("features").arr.find(_("status").str == "PRESENT").get
    feature("value") = feature("value").num + 1
    assert(differences(r, f).exists(_.startsWith("staged candidate ")))
    val b = ujson.read(ujson.write(e))
    val block = b("blocks").arr.find(_("members").arr.size >= 2).get
    block("members") = ujson.Arr.from(block("members").arr.drop(1))
    assert(differences(r, b).exists(_.startsWith("block ")))
    val l = ujson.read(ujson.write(e))
    l("links") = ujson.Arr.from(l("links").arr.drop(1))
    assert(differences(r, l).exists(_.startsWith("links")))
  }

  test("demo (a) and (b) differ only in the recorded configuration on these samples") {
    // With blockingMaxBlockSize 2 and a cap of 1 the real samples still form no oversize block and
    // no overflow (every key there holds at most 2 subjects, and every mention has at most one
    // cross-source partner): 12 s9's "run (b) exercises the oversize ladder and P2" does not hold
    // for these samples; the synthetic runs carry those cases.
    val a = expectedFile(expectedName("a"))
    val b = expectedFile(expectedName("b"))
    assertResult(a("summary"))(b("summary"))
    assertResult(ujson.Arr())(b("overflow"))
    assert(b("blocks").arr.forall(x => !x("oversize").bool))
  }
}
