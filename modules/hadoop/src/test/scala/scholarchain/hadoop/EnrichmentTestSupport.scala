package scholarchain.hadoop

import java.nio.file.Path

import scholarchain.domain.{RunId, RunIdAllocator, SourceType}

// Phase 4H: the tracked-input runs of the Crossref identifier and enrichment specs (`06` A-2, `07`
// F1). Every upstream is built here from tracked inputs, in fresh roots under modules/hadoop/target:
// the S2 real sample (REAL_RESERIALIZED), the S1 raw subset with its declarations DTD
// (REAL_RAW_EXTRACT), and the Crossref cohort part-01 (REAL_API_SAMPLE). The labels are exactly those
// of policy §2.1. No run tree under target/4h is read, and no expected file of tests/** is read.
object EnrichmentTestSupport {
  import PipelineTestSupport.{freshRoot, params as dblpParams}

  val rawPath = "datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml"
  val declarationsPath = "datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd"

  private def succeeded[A](what: String, outcome: RunOutcome, detail: String, value: A): A =
    if (outcome == RunOutcome.Succeeded) value
    else throw new AssertionError(s"$what did not succeed: ${outcome.wire} $detail")

  /** The S2 J01/J07/J08 run, REAL_RESERIALIZED, snapshot `2026-10-03`. */
  def s2Dblp(name: String, run: RunId = new RunIdAllocator().allocate()): PipelineResult = {
    val root = freshRoot(name)
    val r = DblpPipeline.run(
      dblpParams(
        root,
        DblpTestSupport.repositoryRoot.resolve(PipelineTestSupport.realSample),
        evidence = EvidenceClass.RealReserialized,
        label = EnrichmentInputs.S2DblpLabel,
        run = run
      )
    )
    succeeded("the S2 J01 run", r.outcome, r.detail, r)
  }

  /** The S1 J01/J07/J08 run over the raw subset, REAL_RAW_EXTRACT, snapshot `2026-10-03-raw-s1`. */
  def s1Dblp(
      name: String,
      run: RunId = new RunIdAllocator().allocate(),
      input: String = rawPath,
      evidence: EvidenceClass = EvidenceClass.RealRawExtract
  ): PipelineResult = {
    val root = freshRoot(name)
    val r = DblpPipeline.run(
      dblpParams(
        root,
        DblpTestSupport.repositoryRoot.resolve(input),
        evidence = evidence,
        label = EnrichmentInputs.S1DblpLabel,
        run = run,
        declarations =
          if (input == rawPath) Some(DblpTestSupport.repositoryRoot.resolve(declarationsPath))
          else None
      )
    )
    succeeded("the S1 J01 run", r.outcome, r.detail, r)
  }

  /** The Crossref J02 run over the tracked part-01, REAL_API_SAMPLE. */
  def crossref(
      name: String,
      run: RunId = new RunIdAllocator().allocate(),
      reducers: Int = 2
  ): SourceRunResult =
    CrossrefTestSupport.succeeded(CrossrefTestSupport.runSample(name, run, reducers = reducers))

  def dblpUpstream(r: PipelineResult, label: String): UpstreamRun =
    UpstreamRun(UpstreamRole.DblpExtract, r.runDir, r.runId, label)

  def crossrefUpstream(r: SourceRunResult): UpstreamRun =
    UpstreamRun(UpstreamRole.SourceNormalize, r.runDir, r.runId, CrossrefTestSupport.snapshot)

  /** An identifier run with the CROSSREF source type, under its policy label. */
  def identifier(
      name: String,
      upstreams: Vector[UpstreamRun],
      label: String,
      run: RunId = new RunIdAllocator().allocate(),
      reducers: Int = 2,
      root: Option[Path] = None
  ): IdentifierRunResult =
    IdentifierPipeline.run(
      IdentifierTestSupport
        .params(
          root.getOrElse(freshRoot(name)),
          upstreams,
          run = run,
          reducers = reducers,
          runLabel = label
        )
        .copy(sourceType = SourceType.Crossref)
    )

  def requireSucceeded(r: IdentifierRunResult): IdentifierRunResult =
    succeeded("the identifier run", r.outcome, r.detail, r)

  /** The five tracked-input runs, built once per test JVM. */
  final case class Tracked(
      s2: PipelineResult,
      s1: PipelineResult,
      crossref: SourceRunResult,
      irS2: IdentifierRunResult,
      irS1: IdentifierRunResult
  )

  lazy val tracked: Tracked = {
    val s2 = s2Dblp("4h-s2")
    val s1 = s1Dblp("4h-s1")
    val cr = crossref("4h-crossref")
    val irS2 = requireSucceeded(
      identifier(
        "4h-ir-s2",
        Vector(dblpUpstream(s2, EnrichmentInputs.S2DblpLabel), crossrefUpstream(cr)),
        EnrichmentInputs.S2Label
      )
    )
    val irS1 = requireSucceeded(
      identifier(
        "4h-ir-s1",
        Vector(dblpUpstream(s1, EnrichmentInputs.S1DblpLabel), crossrefUpstream(cr)),
        EnrichmentInputs.S1Label
      )
    )
    Tracked(s2, s1, cr, irS2, irS1)
  }

  /** A report request over two identifier runs, with the tracked provenance and policy files. */
  def request(irS2: IdentifierRunResult, irS1: IdentifierRunResult, out: Path) =
    LocalEnrichmentReport.Request(
      irS2.runDir,
      irS2.runId,
      irS1.runDir,
      irS1.runId,
      out,
      DblpTestSupport.repositoryRoot.resolve(EnrichmentInputs.ProvenancePath),
      EnrichmentInputs.ProvenanceSha256,
      DblpTestSupport.repositoryRoot.resolve(EnrichmentPolicy.PolicyPath),
      EnrichmentPolicy.PolicySha256
    )

  def gateOf(r: IdentifierRunResult, label: String) =
    PublicationGate.openIdentifier(
      PipelineTestSupport.localFileSystem,
      PipelineTestSupport.hadoopPath(r.runDir),
      r.runId,
      label
    )
}
