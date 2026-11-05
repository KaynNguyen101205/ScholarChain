package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

// The REAL_RAW_EXTRACT evidence class (4F, human decision in phase-4f/39, ruling R-3c): a J01 run
// over the tracked raw subset (verbatim dump records, with the tracked declarations file) under
// REAL_RAW_EXTRACT succeeds through J07 and J08 and records its class. Since 4H (human decision H-2,
// `next-slice-4h/06` A-1) the identifier run accepts it, through its own opener only; the public
// `openDblpExtract` and the candidate run keep accepting exactly REAL_RESERIALIZED and SYNTHETIC J01
// runs, so the candidate run refuses a REAL_RAW_EXTRACT run, or an identifier run derived from one,
// before any write. The raw subset is not representative of the corpus.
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

  test("an identifier run bound to a REAL_RAW_EXTRACT J01 run is SUCCEEDED (H-2, H-3)") {
    assertResult(RunOutcome.Succeeded, raw.detail)(raw.outcome)
    val r = rawIdentifier
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(Some(IdentifierEvidenceClass.RealSampleDerived), "H-3")(r.evidenceClass)
    assertResult(Vector(IdentifierJobNames.Index, IdentifierJobNames.Join))(r.jobs.map(_.job))
    val published = IdentifierTestSupport.openIdentifier(r).fold(x => fail(x.toString), identity)
    assertResult(Vector(("DBLP_EXTRACT", "REAL_RAW_EXTRACT")), "the upstream's own class")(
      published.completion.upstreams.map(u => (u.role.wire, u.evidenceClass))
    )
    assert(
      text(r.runDir.resolve(IdentifierPipeline.RunManifestFile))
        .contains("\"evidenceClass\":\"REAL_RAW_EXTRACT\"")
    )
  }

  /** An identifier run over the raw J01 run alone, built once. */
  private lazy val rawIdentifier: IdentifierRunResult = IdentifierTestSupport.runIdentifier(
    "raw-extract-identifier",
    Vector(IdentifierTestSupport.upstream(raw))
  )

  test(
    "the public openDblpExtract and the candidate's opener still refuse a REAL_RAW_EXTRACT run"
  ) {
    assertResult(RunOutcome.Succeeded, raw.detail)(raw.outcome)
    val detail = "its evidence class REAL_RAW_EXTRACT is not accepted as a downstream input"
    val viaPublic =
      PublicationGate.openDblpExtract(localFileSystem, hadoopPath(raw.runDir), raw.runId, snapshot)
    assertResult(Some(PublicationRefusal.OutcomeNotSucceeded))(
      viaPublic.left.toOption.map(_.reason)
    )
    assert(viaPublic.left.exists(_.detail.contains(detail)))
    val candidate = PublicationGate.openUpstream(
      localFileSystem,
      UpstreamRole.DblpExtract,
      hadoopPath(raw.runDir),
      raw.runId,
      snapshot
    )
    assertResult(Some(PublicationRefusal.OutcomeNotSucceeded))(
      candidate.left.toOption.map(_.reason)
    )
    val identifier = PublicationGate.openIdentifierUpstream(
      localFileSystem,
      UpstreamRole.DblpExtract,
      scholarchain.domain.SourceType.Dblp,
      hadoopPath(raw.runDir),
      raw.runId,
      snapshot
    )
    assertResult(Some("REAL_RAW_EXTRACT"))(identifier.toOption.map(_.evidenceClass))
  }

  test(
    "the explicit candidate pin: the candidate DBLP classes stay REAL_RESERIALIZED and SYNTHETIC"
  ) {
    assertResult(Set("REAL_RESERIALIZED", "SYNTHETIC"))(
      CandidateUpstreams.evidenceClasses(CandidateRole.DblpExtract)
    )
    assertResult(Set("REAL_RESERIALIZED", "SYNTHETIC", "REAL_RAW_EXTRACT"), "identifier only")(
      UpstreamRoles.identifierEvidenceClasses(UpstreamRole.DblpExtract)
    )
  }

  test(
    "a candidate run with a REAL_RAW_EXTRACT-derived identifier run is REFUSED before any write"
  ) {
    val main = CandidateTestSupport.main
    val derived = IdentifierTestSupport.runIdentifier(
      "raw-extract-derived-identifier",
      Vector(IdentifierTestSupport.upstream(raw), IdentifierTestSupport.upstream(main.source))
    )
    assertResult(RunOutcome.Succeeded, derived.detail)(derived.outcome)
    val r = CandidateTestSupport.runCandidate(
      "raw-extract-derived-candidate",
      main.copy(identifier = derived),
      CandidateTestSupport.Blocking(1000, 1000, 100)
    )
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(CandidatePipeline.Refusal.UpstreamSetInconsistent), r.detail)(r.refusal)
    assert(r.jobs.isEmpty)
    assert(!Files.exists(r.runDir), "a refused candidate run writes nothing")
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
