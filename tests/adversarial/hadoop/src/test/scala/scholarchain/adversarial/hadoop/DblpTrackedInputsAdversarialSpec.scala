package scholarchain.adversarial.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

// Coverage item 10, the two tracked inputs through the public driver, checked against design
// section 13 and against this test's own count of each file, written out below.
//
// datasets/samples/dblp-real/dblp-real-sample.xml, REAL_RESERIALIZED, snapshot 2026-10-03:
//   10 inproceedings. Authors per record 7, 2, 3, 1, 3, 1, 5, 1, 1, 1 = 25 mentions.
//   Pairs 21 + 1 + 3 + 0 + 3 + 0 + 10 + 0 + 0 + 0 = 38. Solo teams 5. Largest team 7.
//   ee values under https://doi.org/: records 1, 3, 5, 7 and 9, so 5 DOIs; the other five are
//   ACM landing pages, not DOI-shaped. Venues DAC and IGARSS. One orcid attribute.
//   The root's own attributes are not on a record.
// datasets/samples/fixtures/dblp-seed-works.synthetic.xml, SYNTHETIC, snapshot fixture-synthetic,
// under dblp-slice-v2 (phase-4f 22 section 3), where `article` is an accepted type:
//   6 records, all accepted: inproceedings 1, 3, 4, 6 and article 2, 5. Mentions
//   3 + 2 + 1 + 2 + 2 + 2 = 12. Pairs 3 + 1 + 0 + 1 + 1 + 1 = 7. Every ee is under
//   https://fixture.invalid/, so no DOI. ee values 1 + 2 + 0 + 1 + 1 + 2 = 7. orcid attributes
//   3 + 2 = 5. One <pages>. Work 4 has no year. The articles have no `journal`, so they have no
//   venue; one venue, "Fixture Workshop". Solo teams 1. No rejects.
//   These are the "after" values of test-engineer's T1 file dblp-types-fixture.expected.json
//   (work order 4F-T1, SHA-256 recorded in phase-4f gates/t1-record), and the fixture test below
//   also checks every counter and outcome scalar that file lists.
class DblpTrackedInputsAdversarialSpec extends AnyFunSuite {

  private def tracked(path: String, evidence: EvidenceClass, snapshot: String): Run = {
    val input = repositoryRoot.resolve(path)
    val root = freshWorkDir("tracked")
    val params = paramsFor(root, input, snapshot = snapshot, evidence = evidence)
    runParams(root, params)
  }

  private lazy val real =
    tracked(
      "datasets/samples/dblp-real/dblp-real-sample.xml",
      EvidenceClass.RealReserialized,
      "2026-10-03"
    )
  private lazy val fixture =
    tracked(
      "datasets/samples/fixtures/dblp-seed-works.synthetic.xml",
      EvidenceClass.Synthetic,
      "fixture-synthetic"
    )

  private def works(r: Run): Map[String, WorkRecord] =
    published(r, JobNames.Extract, ExtractOutputs.Works).map { l =>
      val w = WorkRecord.read(l).fold(e => fail(e.toString), identity)
      w.sourceRecordId -> w
    }.toMap

  private def manifestMatchesInput(r: Run, evidence: String): Unit = {
    val m = manifest(r)
    assertResult(Some(evidence))(str(m, "evidenceClass"))
    assertResult(Some("sha256:" + sha256Hex(Files.readAllBytes(r.input))))(str(m, "inputSha256"))
    assertResult(Some(Files.size(r.input)))(num(m, "inputBytes"))
    assertResult(Some("text-normalization-v1"))(str(m, "normalizationVersion"))
    assertResult(Some("dblp-slice-v2"))(str(m, "policyVersion"))
  }

  test("real sample: design section 13 row and this test's own counts") {
    val r = real
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    manifestMatchesInput(r, "REAL_RESERIALIZED")
    assertResult(Some("dblp-real-sample"))(str(manifest(r), "rootElement"))
    assertResult(10L)(r.extract(DblpCounters.Input))
    assertResult(10L)(r.extract(DblpCounters.Accepted))
    assertResult(0L)(r.extract(DblpCounters.Rejected))
    assertResult(25L)(r.extract(DblpCounters.Mentions))
    assertResult(5L)(r.extract(DblpCounters.DoiPopulated))
    assertResult(5L)(r.extract(DblpCounters.DoiNotShaped))
    assertResult(1L)(r.extract(DblpCounters.AuthorOrcidAssertions))
    assertResult(0L)(r.extract(DblpCounters.UnmappedAttribute))
    assertResult(38L)(r.pairs(DblpCounters.EmittedPair))
    assertResult(Some(TeamFacts(10L, 7L, 21L, Some(38L))))(r.result.teamFacts)
    assertResult(5L)(r.team(DblpCounters.TeamsSolo))
    assertResult(25)(published(r, JobNames.Extract, ExtractOutputs.Mentions).size)
    assertResult(38)(publishedPairLines(r).size)
    assertResult(Vector.empty)(published(r, JobNames.Extract, ExtractOutputs.Rejects))
    val byKey = works(r)
    assertResult(
      Set(
        "10.1145/3489517.3530546",
        "10.1109/igarss.2017.8127922",
        "10.1109/igarss.2002.1026518",
        "10.1109/igarss.2007.4422913",
        "10.1145/1065579.1065685"
      )
    )(byKey.values.flatMap(_.doi).toSet)
    val duan = byKey("conf/dac/DuanWLL0ZM22")
    assertResult(7)(duan.authors.size)
    assertResult(Vector("0000-0002-3950-3209"))(duan.authors.head.sourceAuthorIds)
    assertResult(("Hai Jin 0001", "hai jin 0001", None))(
      (duan.authors(4).rawName, duan.authors(4).normalizedName, duan.authors(4).homonymSuffix)
    )
    assertResult(Some(2022))(duan.year)
    val venues = published(r, JobNames.Extract, ExtractOutputs.Venues).map(l =>
      Venue.read(l).fold(e => fail(e.toString), _.name)
    )
    assertResult(Vector("DAC", "IGARSS"))(venues.sorted)
  }

  private lazy val fixtureT1: ujson.Value =
    ujson.read(
      fileText(
        repositoryRoot.resolve(
          "tests/adversarial/hadoop/src/test/resources/expected/dblp-types-fixture.expected.json"
        )
      )
    )

  test("fixture: design section 13 row and this test's own counts") {
    val r = fixture
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    manifestMatchesInput(r, "SYNTHETIC")
    assertResult(6L)(r.extract(DblpCounters.Input))
    assertResult(6L)(r.extract(DblpCounters.Accepted))
    assertResult(0L)(r.extract(DblpCounters.Rejected))
    assertResult(0L)(r.extract(DblpCounters.reject(RejectReason.UnsupportedRecordType)))
    assertResult(2L)(r.extract(DblpCounters.recordType("article")))
    assertResult(4L)(r.extract(DblpCounters.recordType("inproceedings")))
    assertResult(12L)(r.extract(DblpCounters.Mentions))
    assertResult(0L)(r.extract(DblpCounters.DoiPopulated))
    assertResult(6L)(r.extract(DblpCounters.DoiNotShaped))
    assertResult(7L)(r.extract(DblpCounters.LinkValuesInspected))
    assertResult(5L)(r.extract(DblpCounters.AuthorOrcidAssertions))
    assertResult(1L)(r.extract(DblpCounters.UnmappedChildElement))
    assertResult(7L)(r.pairs(DblpCounters.EmittedPair))
    assertResult(Some(TeamFacts(6L, 3L, 3L, Some(7L))))(r.result.teamFacts)
    assertResult(1L)(r.team(DblpCounters.TeamsSolo))
    assertResult(12)(published(r, JobNames.Extract, ExtractOutputs.Mentions).size)
    assertResult(7)(publishedPairLines(r).size)
    assertResult(Vector.empty)(published(r, JobNames.Extract, ExtractOutputs.Rejects))
    val byKey = works(r)
    assertResult((1 to 6).map(i => f"fixture/synthetic/work-$i%04d").toSet)(byKey.keySet)
    assert(byKey.values.forall(_.doi.isEmpty))
    assertResult(None)(byKey("fixture/synthetic/work-0004").year)
    assertResult(2)(byKey("fixture/synthetic/work-0006").sourceUrls.size)
    assertResult(Vector("9999-9999-9999-0001", "9999-9999-9999-0002", "9999-9999-9999-000X"))(
      byKey("fixture/synthetic/work-0001").authors.flatMap(_.sourceAuthorIds)
    )
    Vector("fixture/synthetic/work-0002", "fixture/synthetic/work-0005").foreach { k =>
      assertResult(Some("article"), k)(byKey(k).recordType)
      assertResult(None, k)(byKey(k).venueId)
      assertResult(2, k)(byKey(k).authors.size)
    }
    assertResult(Vector("9999-9999-9999-0001", "9999-9999-9999-0003"))(
      byKey("fixture/synthetic/work-0002").authors.flatMap(_.sourceAuthorIds)
    )
    assertResult(1)(published(r, JobNames.Extract, ExtractOutputs.Venues).size)

    // The T1 row: every counter the expected file lists for fixture-r1 equals this run's ("after";
    // null is absent, and absent is 0 only where the file says so), and so do the outcome scalars.
    val t1 = fixtureT1("runs").arr.find(_("name").str == "fixture-r1").get
    val listed = for {
      (job, groups) <- t1("counters").obj.toVector
      (group, names) <- groups.obj.toVector
      (name, entry) <- names.obj.toVector
    } yield (job, group, name, entry)
    assert(listed.size > 60, listed.size)
    val wrong = listed.flatMap { case (job, group, name, entry) =>
      val got = r.report(job).get.counters.get(group).flatMap(_.get(name))
      val absentIsZero = entry.obj.get("absentEqualsZero").exists(_.bool)
      val ok = entry("after") match {
        case ujson.Null => got.isEmpty || (absentIsZero && got.contains(0L))
        case n          => got.contains(n.num.toLong)
      }
      if (ok) None else Some(s"$job/$group/$name want ${entry("after")} got $got")
    }
    assertResult(Vector.empty)(wrong)
    val scalars = t1("outcomeScalars")
    val same = t1("unchangedOutcomeScalars")
    assertResult(
      Some(
        TeamFacts(
          scalars("teams")("after").num.toLong,
          same("maxTeamSize").num.toLong,
          same("largestPairExpansion").num.toLong,
          Some(scalars("pairBudget")("after").num.toLong)
        )
      )
    )(r.result.teamFacts)
  }

  test("the fixture through the local harness: a supervised child exits 0 with a clean exit") {
    val root = freshWorkDir("tracked-harness")
    val args = RunnerArguments(
      input = repositoryRoot.resolve("datasets/samples/fixtures/dblp-seed-works.synthetic.xml"),
      evidenceClass = EvidenceClass.Synthetic,
      snapshot = "fixture-synthetic",
      baseCommit = BaseCommit,
      treeStatement = TreeStatement,
      runRoot = root.resolve("runs"),
      runId = freshRunId(),
      splitBytes = 1L << 30,
      reducers = 2,
      declarations = None,
      logDir = root.resolve("logs"),
      processLimit = LocalRunSupervisor.designLimits.processLimit,
      killGrace = LocalRunSupervisor.designLimits.killGrace
    )
    val supervised = LocalPipelineRunner.supervise(args, "scholarchain.hadoop.LocalPipelineChild")
    val stdout = fileText(root.resolve("logs").resolve("child.stdout.txt"))
    withClue(stdout) {
      assertResult(Termination.CleanExit)(supervised.termination)
      assertResult(Some(0))(supervised.exitCode)
      assert(stdout.linesIterator.contains("outcome=SUCCEEDED"))
      // dblp-slice-v2: the two articles add 2 pairs to the fixture's 5 (T1 fixture pairBudget 5 -> 7).
      assert(stdout.linesIterator.contains("pair.budget=7"))
    }
  }
}
