package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{IdentifierNamespace, RunIdAllocator}

import DblpTestSupport.repositoryRoot
import IdentifierTestSupport.*

// The tracked real samples, STRUCTURALLY only (work order 4D-HADOOP-1): a DBLP run on the
// re-serialized DBLP sample (REAL_RESERIALIZED) and a J02 run on the select-limited OpenAlex API
// sample (REAL_API_SAMPLE), then the identifier run. It asserts SUCCEEDED and the publication
// rules. Exact values are left to test-engineer's retained script and the orchestrator's
// demonstration. The OpenAlex DOIs were allowlisted from these same DBLP records, so any agreement
// here is by construction and is NOT linkage yield, coverage or identity.
class IdentifierRealSampleSpec extends AnyFunSuite {

  private val dblpLabel = "dblp-real-2026-10-03"
  private val openAlexLabel = "api-pilot-2026-11-02"

  private lazy val dblp = {
    val root = PipelineTestSupport.freshRoot("real-dblp")
    val r = DblpPipeline.run(
      PipelineTestSupport.params(
        root,
        repositoryRoot.resolve(PipelineTestSupport.realSample),
        evidence = EvidenceClass.RealReserialized,
        label = dblpLabel
      )
    )
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    r
  }

  private lazy val openAlex = {
    val root = PipelineTestSupport.freshRoot("real-openalex")
    val r = SourcePipeline.run(
      SourceTestSupport.params(
        root,
        repositoryRoot.resolve(
          "datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl"
        ),
        evidence = SourceEvidenceClass.RealApiSample,
        label = openAlexLabel
      )
    )
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    r
  }

  private def upstreams = Vector(
    UpstreamRun(UpstreamRole.DblpExtract, dblp.runDir, dblp.runId, dblpLabel),
    UpstreamRun(UpstreamRole.SourceNormalize, openAlex.runDir, openAlex.runId, openAlexLabel)
  )

  private val runLabel = dblpLabel + "__" + openAlexLabel

  private lazy val result = {
    val root = PipelineTestSupport.freshRoot("real-identifier")
    IdentifierPipeline.run(params(root, upstreams, runLabel = runLabel))
  }

  test("the identifier run over both real samples SUCCEEDS and is REAL_SAMPLE_DERIVED") {
    assertResult(RunOutcome.Succeeded, result.detail)(result.outcome)
    assertResult(Some(IdentifierEvidenceClass.RealSampleDerived))(result.evidenceClass)
    assert(result.identifierPublished)
    val published = PublicationGate
      .openIdentifier(
        PipelineTestSupport.localFileSystem,
        PipelineTestSupport.hadoopPath(result.runDir),
        result.runId,
        runLabel
      )
      .fold(r => throw new AssertionError(r.toString), identity)
    assertResult(Vector("REAL_RESERIALIZED", "REAL_API_SAMPLE"))(
      published.completion.upstreams.map(_.evidenceClass)
    )
    assertResult(Vector(dblpLabel, openAlexLabel))(published.completion.upstreams.map(_.snapshot))
    assertResult(0L)(published.completion.emittedPairs)
  }

  test("structure: every record decodes, keeps its upstream snapshot, and states agreement only") {
    val obs = observations(result)
    assert(obs.nonEmpty)
    assert(obs.forall(o => Set(dblpLabel, openAlexLabel).contains(o.source.snapshot)))
    assert(obs.forall(_.provenance.policyVersion.contains(IdentifierJobNames.PolicyVersion)))
    assert(
      obs.map(_.namespace).toSet.subsetOf(scholarchain.domain.ExactIdentifierRules.indexable.toSet)
    )
    groups(result).foreach { g =>
      assert(g.subjectCount >= 2L)
      assert(g.provenance.policyVersion.contains(IdentifierJobNames.PolicyVersion))
    }
    conflicts(result).foreach(c => assert(c.observationCount >= 2L))
    assert(rejects(result).isEmpty)
    assertResult(0L)(join(result, IdentifierCounters.EmittedPair))
    assert(
      groups(result).exists(_.namespace == IdentifierNamespace.Doi),
      "DOI agreement exists by construction"
    )
  }

  test("the supervised runner runs the identifier run in a child JVM and exits with its code") {
    val root = PipelineTestSupport.freshRoot("real-supervised")
    val arguments = IdentifierRunnerArguments
      .parse(
        Array(
          "--dblp-run-dir",
          dblp.runDir.toString,
          "--dblp-run-id",
          dblp.runId.value,
          "--dblp-snapshot",
          dblpLabel,
          "--source-run-dir",
          openAlex.runDir.toString,
          "--source-run-id",
          openAlex.runId.value,
          "--source-snapshot",
          openAlexLabel,
          "--snapshot",
          runLabel,
          "--base-commit",
          PipelineTestSupport.baseCommit,
          "--tree-statement",
          "test-run-on-a-working-tree",
          "--run-root",
          root.resolve("runs").toString,
          "--run-id",
          new RunIdAllocator().allocate().value,
          "--log-dir",
          root.resolve("logs").toString
        )
      )
      .fold(m => fail(m), identity)
    val supervised = LocalIdentifierRunner.supervise(arguments)
    assertResult(Termination.CleanExit)(supervised.termination)
    assertResult(Some(0))(supervised.exitCode)
    val stdout = new String(
      Files.readAllBytes(root.resolve("logs").resolve("child.stdout.txt")),
      StandardCharsets.UTF_8
    )
    assert(stdout.contains("outcome=SUCCEEDED"), stdout)
    assert(stdout.contains("identifier.published=true"), stdout)
    assert(stdout.contains("evidence.class=REAL_SAMPLE_DERIVED"), stdout)
  }

  test("the runner refuses no upstream, a partial upstream, and a run root outside target") {
    val base = Array("--snapshot", "s", "--base-commit", "c", "--tree-statement", "t")
    val root = Array("--run-root", RunnerArguments.targetRoot.resolve("x").toString)
    assert(IdentifierRunnerArguments.parse(base ++ root).isLeft, "an upstream is required")
    assert(
      IdentifierRunnerArguments
        .parse(base ++ root ++ Array("--dblp-run-dir", "/x", "--dblp-run-id", dblp.runId.value))
        .isLeft
    )
    val full = Array(
      "--dblp-run-dir",
      "/x",
      "--dblp-run-id",
      dblp.runId.value,
      "--dblp-snapshot",
      "s"
    )
    assert(IdentifierRunnerArguments.parse(base ++ full ++ Array("--run-root", "/var/x")).isLeft)
    assert(IdentifierRunnerArguments.parse(base ++ full ++ root).isRight)
  }
}
