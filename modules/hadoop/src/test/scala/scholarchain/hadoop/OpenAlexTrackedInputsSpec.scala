package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{ExternalId, RunId, RunIdAllocator, Venue}

import DblpTestSupport.repositoryRoot
import PipelineTestSupport.freshRoot
import SourceTestSupport.*

// The tracked OpenAlex samples, structurally only (work order 4C-HADOOP-1). Exact values are left
// to test-engineer's retained script and the orchestrator's demonstration.
//   - The real API sample: five select-limited works, evidence class REAL_API_SAMPLE. It is not a
//     snapshot and says nothing about coverage, linkage or identity.
//   - The synthetic fixture: fixture-namespace IDs, which must never become an anchor.
class OpenAlexTrackedInputsSpec extends AnyFunSuite {

  private val real = repositoryRoot.resolve(
    "datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl"
  )
  private val fixture =
    repositoryRoot.resolve("datasets/samples/fixtures/openalex-works.synthetic.jsonl")

  test("the real API sample gives 5 accepted and 0 rejected lines, and publishes") {
    val root = freshRoot("tracked-real")
    val r = SourcePipeline.run(
      params(
        root,
        real,
        evidence = SourceEvidenceClass.RealApiSample,
        label = "api-pilot-2026-11-02"
      )
    )
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(5L)(counter(r, SourceCounters.Input))
    assertResult(5L)(counter(r, SourceCounters.Accepted))
    assertResult(0L)(counter(r, SourceCounters.Rejected))
    assertResult(5)(lines(r, "works").size)
    assert(Files.exists(r.runDir.resolve(SourcePublicationLayout.CompletionFile)))
  }

  // ---- the OpenAlex venue, openalex-slice-v2 (work order 4C-HE-1) -------------------------------

  private val pinnedRun: RunId = RunId.parse("run-4f000000000000000000000000000c01").toOption.get

  private def realRun(name: String, reducers: Int, policy: String): SourceRunResult =
    SourcePipeline.run(
      params(
        freshRoot(name),
        real,
        run = pinnedRun,
        reducers = reducers,
        evidence = SourceEvidenceClass.RealApiSample,
        label = "api-pilot-2026-11-02",
        openAlexPolicy = policy
      )
    )

  test("v2 on the real sample: 5 venues populated, 2 venue lines, each with one openalex ID") {
    val r = realRun("tracked-venue", 2, OpenAlexWorkAssembly.PolicyVersion)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(5L)(counter(r, SourceCounters.VenuePopulated))
    assertResult(0L)(counter(r, SourceCounters.VenueAbsent))
    assertResult(2L)(counter(r, SourceCounters.PublishedVenues))
    assertResult(0L)(counter(r, SourceCounters.VenueVariant))
    val venues = lines(r, SourceOutputs.Venues.directory).map(l =>
      Venue.read(l).fold(e => fail(e.mkString), identity)
    )
    assertResult(2)(venues.size)
    venues.foreach { v =>
      assertResult(1)(v.externalIds.size)
      assertResult(ExternalId.OpenAlexNamespace)(v.externalIds.head.namespace)
      assert(v.externalIds.head.value.matches("S[0-9]+"))
      assertResult(None)(v.venueType)
    }
    val ids = venues.map(_.venueId.value).toSet
    val works = lines(r, "works")
    assertResult(5)(works.size)
    assert(
      works.forall(w => ids.exists(id => w.contains("\"venueId\":\"" + id + "\""))),
      "every work names one of the published venues"
    )
    assertResult(20L)(tallies(r)(FieldTally.UnmappedTopLevelField))
    // 196 as in 4C, plus 12 unread keys of each primary_location and 11 of each source.
    assertResult(196L + 5 * 12 + 5 * 11)(tallies(r)(FieldTally.UnmappedNestedField))
  }

  test("v2 on the real sample is byte-identical across two runs, and across reducers 1 and 2") {
    val a = realRun("tracked-det-a", 2, OpenAlexWorkAssembly.PolicyVersion)
    val b = realRun("tracked-det-b", 2, OpenAlexWorkAssembly.PolicyVersion)
    val c = realRun("tracked-det-c", 1, OpenAlexWorkAssembly.PolicyVersion)
    Vector(a, b, c).foreach(r => assertResult(RunOutcome.Succeeded, r.detail)(r.outcome))
    assertResult(partFiles(a))(partFiles(b))
    assertResult(multisets(a))(multisets(c))
    def bytes(r: SourceRunResult): Vector[Byte] =
      partFiles(r).flatMap(_._2).sorted
    assertResult(bytes(a), "the same bytes, whatever the part layout")(bytes(c))
  }

  test("v1 on the real sample is byte-identical to the tracked 4F baseline openalex-r1") {
    val baseline = repositoryRoot.resolve(
      "docs/agent-runs/phase-04/phase-4f/raw/baseline/openalex-r1/runs/" +
        "snapshot=api-pilot-2026-11-02/run=run-4f000000000000000000000000000c01/" +
        "SourceNormalizeJob/output"
    )
    val r = realRun("tracked-v1-baseline", 1, OpenAlexWorkAssembly.PolicyVersionV1)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    val expected = PipelineTestSupport
      .regularFiles(baseline)
      .filter(_.getFileName.toString.startsWith("part-"))
      .map(f => baseline.relativize(f).toString -> Files.readAllBytes(f).toVector)
      .sortBy(_._1)
    assertResult(8)(expected.size)
    assertResult(expected)(partFiles(r))
  }

  test("every line of the synthetic fixture is rejected as INVALID_ANCHOR") {
    val r = SourcePipeline.run(params(freshRoot("tracked-fixture"), fixture))
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    val count =
      new String(Files.readAllBytes(fixture), StandardCharsets.UTF_8).count(_ == '\n').toLong
    assertResult(count)(counter(r, SourceCounters.Input))
    assertResult(0L)(counter(r, SourceCounters.Accepted))
    assertResult(count)(counter(r, SourceCounters.reject(SourceRejectReason.InvalidAnchor)))
    assert(lines(r, "works").isEmpty)
    assert(lines(r, "assertions").isEmpty)
    assert(lines(r, "institutions").isEmpty)
  }

  test("the supervised runner runs the real sample in a child JVM and exits with its code") {
    val root = PipelineTestSupport.freshRoot("tracked-supervised")
    val run = new RunIdAllocator().allocate()
    val arguments = SourceRunnerArguments
      .parse(
        Array(
          "--input",
          real.toString,
          "--source",
          "OPENALEX",
          "--evidence-class",
          "REAL_API_SAMPLE",
          "--snapshot",
          "api-pilot-2026-11-02",
          "--base-commit",
          PipelineTestSupport.baseCommit,
          "--tree-statement",
          "test-run-on-a-working-tree",
          "--run-root",
          root.resolve("runs").toString,
          "--run-id",
          run.value,
          "--log-dir",
          root.resolve("logs").toString
        )
      )
      .fold(m => fail(m), identity)
    val supervised = LocalSourceRunner.supervise(arguments)
    assertResult(Termination.CleanExit)(supervised.termination)
    assertResult(Some(0))(supervised.exitCode)
    val stdout = new String(
      Files.readAllBytes(root.resolve("logs").resolve("child.stdout.txt")),
      StandardCharsets.UTF_8
    )
    assert(stdout.contains("outcome=SUCCEEDED"), stdout)
    assert(stdout.contains("source.published=true"), stdout)
  }

  test("the runner refuses a run root outside modules/hadoop/target, and an unknown source") {
    val base = Array(
      "--input",
      real.toString,
      "--evidence-class",
      "SYNTHETIC",
      "--snapshot",
      "s",
      "--base-commit",
      "c",
      "--tree-statement",
      "t"
    )
    assert(
      SourceRunnerArguments
        .parse(base ++ Array("--source", "OPENALEX", "--run-root", "/var/x"))
        .isLeft
    )
    assert(
      SourceRunnerArguments
        .parse(
          base ++ Array(
            "--source",
            "NOPE",
            "--run-root",
            RunnerArguments.targetRoot.resolve("x").toString
          )
        )
        .isLeft
    )
    assert(SourceRunnerArguments.parse(base.drop(2)).isLeft, "--input is required")
  }
}
