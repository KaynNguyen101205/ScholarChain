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
// datasets/samples/fixtures/dblp-seed-works.synthetic.xml, SYNTHETIC, snapshot fixture-synthetic:
//   6 records: inproceedings 1, 3, 4, 6 and article 2, 5. Mentions 3 + 1 + 2 + 2 = 8. Pairs
//   3 + 0 + 1 + 1 = 5. Every ee is under https://fixture.invalid/, so no DOI. ee values on
//   inproceedings: 1 + 0 + 1 + 2 = 4. orcid attributes on accepted records: 3. One <pages>.
//   Work 4 has no year. One venue, "Fixture Workshop". Solo teams 1.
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
    assertResult(Some("dblp-slice-v1"))(str(m, "policyVersion"))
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

  test("fixture: design section 13 row and this test's own counts") {
    val r = fixture
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    manifestMatchesInput(r, "SYNTHETIC")
    assertResult(6L)(r.extract(DblpCounters.Input))
    assertResult(4L)(r.extract(DblpCounters.Accepted))
    assertResult(2L)(r.extract(DblpCounters.Rejected))
    assertResult(2L)(r.extract(DblpCounters.reject(RejectReason.UnsupportedRecordType)))
    assertResult(2L)(r.extract(DblpCounters.recordType("article")))
    assertResult(8L)(r.extract(DblpCounters.Mentions))
    assertResult(0L)(r.extract(DblpCounters.DoiPopulated))
    assertResult(4L)(r.extract(DblpCounters.DoiNotShaped))
    assertResult(4L)(r.extract(DblpCounters.LinkValuesInspected))
    assertResult(3L)(r.extract(DblpCounters.AuthorOrcidAssertions))
    assertResult(1L)(r.extract(DblpCounters.UnmappedChildElement))
    assertResult(5L)(r.pairs(DblpCounters.EmittedPair))
    assertResult(Some(TeamFacts(4L, 3L, 3L, Some(5L))))(r.result.teamFacts)
    assertResult(1L)(r.team(DblpCounters.TeamsSolo))
    val rejects = published(r, JobNames.Extract, ExtractOutputs.Rejects).map(l =>
      RejectRecord.read(l).fold(e => fail(e.toString), identity)
    )
    assertResult(Vector(Some("article"), Some("article")))(rejects.map(_.tag))
    val byKey = works(r)
    assertResult(
      Set(
        "fixture/synthetic/work-0001",
        "fixture/synthetic/work-0003",
        "fixture/synthetic/work-0004",
        "fixture/synthetic/work-0006"
      )
    )(byKey.keySet)
    assert(byKey.values.forall(_.doi.isEmpty))
    assertResult(None)(byKey("fixture/synthetic/work-0004").year)
    assertResult(2)(byKey("fixture/synthetic/work-0006").sourceUrls.size)
    assertResult(Vector("9999-9999-9999-0001", "9999-9999-9999-0002", "9999-9999-9999-000X"))(
      byKey("fixture/synthetic/work-0001").authors.flatMap(_.sourceAuthorIds)
    )
    assertResult(1)(published(r, JobNames.Extract, ExtractOutputs.Venues).size)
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
      assert(stdout.linesIterator.contains("pair.budget=5"))
    }
  }
}
