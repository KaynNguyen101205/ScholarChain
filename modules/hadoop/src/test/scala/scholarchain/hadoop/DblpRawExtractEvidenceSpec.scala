package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

// The REAL_RAW_EXTRACT evidence class (4F, human decision in phase-4f/39, ruling R-3c): a J01 run
// over the tracked raw subset (verbatim dump records, with the tracked declarations file) under
// REAL_RAW_EXTRACT succeeds through J07 and J08 and records its class; the identifier and candidate
// drivers keep accepting exactly REAL_RESERIALIZED and SYNTHETIC J01 runs, so a REAL_RAW_EXTRACT
// run is refused before any job. The raw subset is not representative of the corpus.
class DblpRawExtractEvidenceSpec extends AnyFunSuite {
  import DblpTestSupport.{repositoryRoot, snapshot}
  import PipelineTestSupport.*

  private val rawPath = "datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml"
  private val declarationsPath = "datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd"

  private def text(path: java.nio.file.Path): String =
    new String(Files.readAllBytes(path), StandardCharsets.UTF_8)

  private lazy val raw: PipelineResult = DblpPipeline.run(
    params(
      freshRoot("raw-extract"),
      repositoryRoot.resolve(rawPath),
      evidence = EvidenceClass.RealRawExtract,
      declarations = Some(repositoryRoot.resolve(declarationsPath))
    )
  )

  test("the evidence-class wire set is pinned, and only J01 gained REAL_RAW_EXTRACT") {
    assertResult(Vector("REAL_RESERIALIZED", "SYNTHETIC", "REAL_RAW_EXTRACT"))(
      EvidenceClass.values.toVector.map(_.wire)
    )
    EvidenceClass.values.foreach(c => assertResult(Some(c))(EvidenceClass.fromWire(c.wire)))
    assertResult(None)(EvidenceClass.fromWire("real_raw_extract"))
    assertResult(Set("REAL_RESERIALIZED", "SYNTHETIC"), "the identifier gate's DBLP set")(
      UpstreamRoles.evidenceClasses(UpstreamRole.DblpExtract)
    )
    assertResult(Set("REAL_RESERIALIZED", "SYNTHETIC"), "the candidate gate's DBLP set")(
      CandidateUpstreams.evidenceClasses(CandidateRole.DblpExtract)
    )
    assertResult(Set("REAL_API_SAMPLE", "SYNTHETIC"))(
      UpstreamRoles.evidenceClasses(UpstreamRole.SourceNormalize)
    )
    assertResult(Set("REAL_SAMPLE_DERIVED", "SYNTHETIC"))(
      CandidateUpstreams.evidenceClasses(CandidateRole.Identifier)
    )
  }

  test("the local runner accepts --evidence-class REAL_RAW_EXTRACT") {
    val root = freshRoot("raw-extract-arguments").toString + "/x"
    val parsed = RunnerArguments.parse(
      Array(
        "--input",
        "a.xml",
        "--evidence-class",
        "REAL_RAW_EXTRACT",
        "--snapshot",
        "s",
        "--base-commit",
        "c",
        "--tree-statement",
        "t",
        "--run-root",
        root
      )
    )
    assertResult(Some(EvidenceClass.RealRawExtract))(parsed.toOption.map(_.evidenceClass))
  }

  test("a J01 run over the raw subset under REAL_RAW_EXTRACT succeeds through J07 and J08") {
    assertResult(RunOutcome.Succeeded, raw.detail)(raw.outcome)
    assert(raw.pairsPublished)
    assertResult(Vector(JobNames.Extract, JobNames.Team, JobNames.Pairs))(raw.jobs.map(_.job))
    assertResult(32L)(report(raw, JobNames.Extract).counter(DblpCounters.Accepted))
    assertResult(32L)(report(raw, JobNames.Team).counter(DblpCounters.Teams))
    assertResult(Some(239L))(raw.teamFacts.flatMap(_.pairBudget))
    assertResult(239L)(report(raw, JobNames.Pairs).counter(DblpCounters.EmittedPair))
    assert(
      PublicationGate
        .openPairs(localFileSystem, hadoopPath(raw.runDir), raw.runId, snapshot)
        .isRight
    )
  }

  test("the manifest and the outcome record REAL_RAW_EXTRACT") {
    assertResult(RunOutcome.Succeeded, raw.detail)(raw.outcome)
    val manifest = text(raw.runDir.resolve(DblpPipeline.RunManifestFile))
    assert(manifest.contains("\"evidenceClass\":\"REAL_RAW_EXTRACT\""), manifest)
    assert(manifest.contains(declarationsPath), manifest)
    assert(outcomeFile(raw).contains("\"evidenceClass\":\"REAL_RAW_EXTRACT\""), outcomeFile(raw))
  }

  test("an identifier run bound to a REAL_RAW_EXTRACT J01 run is REFUSED before any job") {
    assertResult(RunOutcome.Succeeded, raw.detail)(raw.outcome)
    val r = IdentifierTestSupport.runIdentifier(
      "raw-extract-identifier",
      Vector(IdentifierTestSupport.upstream(raw))
    )
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(IdentifierPipeline.Refusal.UpstreamRefused))(r.refusal)
    assert(r.detail.contains(PublicationRefusal.OutcomeNotSucceeded.wire), r.detail)
    assert(
      r.detail.contains(
        "its evidence class REAL_RAW_EXTRACT is not accepted as a downstream input"
      ),
      r.detail
    )
    assert(r.jobs.isEmpty)
    assert(!Files.exists(r.runDir.resolve(IdentifierPipeline.RunManifestFile)))
    assert(!Files.exists(r.runDir.resolve(IdentifierPublicationLayout.CompletionFile)))
  }

  test("a candidate run with a REAL_RAW_EXTRACT J01 run is REFUSED, with no run directory") {
    assertResult(RunOutcome.Succeeded, raw.detail)(raw.outcome)
    val up = CandidateTestSupport.main.copy(dblp = raw)
    val r = CandidateTestSupport.runCandidate(
      "raw-extract-candidate",
      up,
      CandidateTestSupport.Blocking(1000, 1000, 100)
    )
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(CandidatePipeline.Refusal.UpstreamRefused))(r.refusal)
    assert(r.detail.startsWith("DBLP_EXTRACT"), r.detail)
    assert(r.detail.contains("REAL_RAW_EXTRACT is not accepted as a downstream input"), r.detail)
    assert(r.detail.contains(PublicationRefusal.OutcomeNotSucceeded.wire), r.detail)
    assert(r.jobs.isEmpty)
    assert(!Files.exists(r.runDir), "a refused candidate run writes nothing")
  }
}
