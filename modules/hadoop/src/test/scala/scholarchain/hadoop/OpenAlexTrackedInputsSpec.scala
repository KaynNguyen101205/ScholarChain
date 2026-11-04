package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunIdAllocator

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
