package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scholarchain.domain.{IdHash, RunId, RunIdAllocator, SourceType, WireJson, WireValue}

// Shared helpers for the J02 CROSSREF specs (phase-4g/16 §8). Every line built here is SYNTHETIC
// and labelled DEFENSIVE where a spec uses it. The one tracked input is the 28-record Crossref
// DOI-cohort part-01 file, which is read only after its SHA-256 is checked (OBSERVED). Runs go
// under modules/hadoop/target only.
object CrossrefTestSupport {
  import DblpTestSupport.{runId as fixedRunId, utf8}
  import SourceTestSupport.{framed, testBounds}

  /** The snapshot label of the tracked cohort. The batch ID ends in `-b1` and is never a label. */
  val snapshot: String = "crossref-doi-cohort-2026-11-04"
  val batchId: String = "crossref-doi-cohort-2026-11-04-b1"

  val samplePath: String =
    "datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl"

  /** phase-4g/17 §13. */
  val sampleSha256: String =
    "sha256:0835aa5058077e2ebfcfbf87b3a10bb7f21973e2f5c84935a4f98d8cfd4b28ea"

  /** The OpenAlex real API sample, used only as a mislabelled input (T-R7). */
  val openAlexSamplePath: String =
    "datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl"

  /** The tracked part-01 file, after its SHA-256 is checked. A missing file or a different hash
    * fails; nothing is skipped.
    */
  lazy val sample: Path = {
    val path = DblpTestSupport.repositoryRoot.resolve(samplePath)
    if (!Files.isRegularFile(path))
      throw new AssertionError("the tracked sample is missing: " + path)
    val sha = "sha256:" + IdHash.hex(IdHash.sha256(Files.readAllBytes(path)))
    if (sha != sampleSha256)
      throw new AssertionError("the tracked sample changed: " + sha + " is not " + sampleSha256)
    path
  }

  lazy val sampleLines: Vector[String] =
    new String(Files.readAllBytes(sample), StandardCharsets.UTF_8).split("\n", -1).toVector match {
      case init :+ "" => init
      case all        => all
    }

  // ---- synthetic lines --------------------------------------------------------------------------

  /** A minimal valid Crossref works line, SYNTHETIC. `rest` follows the title. */
  def line(doi: String = "10.5555/c1", rest: String = ""): String = {
    val tail = if (rest.isEmpty) "" else "," + rest
    s"""{"DOI":"$doi","title":["T"]$tail}"""
  }

  /** One author object, SYNTHETIC. */
  def author(givenName: String, family: String, extra: String = ""): String = {
    val tail = if (extra.isEmpty) "" else "," + extra
    s"""{"given":"$givenName","family":"$family","sequence":"first",""" +
      s""""affiliation":[],"role":[{"vocabulary":"crossref","role":"author"}]$tail}"""
  }

  /** A line with an `author` array. */
  def authored(doi: String, authors: String*): String =
    line(doi, s""""author":[${authors.mkString(",")}]""")

  // ---- assembly without Hadoop ----------------------------------------------------------------

  def assembler(limits: OpenAlexLimits = SourceTestSupport.records): CrossrefWorkAssembler =
    new CrossrefWorkAssembler(
      SourceAssemblyContext
        .create(SourceJobNames.Normalize, snapshot, fixedRunId, OffsetBasis.FileByte, limits)
        .fold(m => throw new AssertionError(m), identity)
    )

  /** The outcome of one line of text, with the tallies it produced. */
  def assemble(
      text: String,
      limits: OpenAlexLimits = SourceTestSupport.records
  ): (CrossrefOutcome, CrossrefFieldTallies) = {
    val tallies = new CrossrefFieldTallies
    val framedLine = framed(utf8(text + "\n")).head
    (assembler(limits).assemble(framedLine, tallies), tallies)
  }

  def accepted(text: String, limits: OpenAlexLimits = SourceTestSupport.records): CrossrefAccepted =
    assemble(text, limits)._1 match {
      case a: CrossrefAccepted    => a
      case CrossrefRejected(r, _) =>
        throw new AssertionError(s"rejected ${r.reason.wire} at ${r.fieldPath}: $text")
    }

  def rejected(
      text: String,
      limits: OpenAlexLimits = SourceTestSupport.records
  ): SourceRejectRecord =
    assemble(text, limits)._1 match {
      case CrossrefRejected(r, _) => r
      case _: CrossrefAccepted    => throw new AssertionError("accepted: " + text)
    }

  def tallies(text: String): Map[String, Long] = assemble(text)._2.nonZero.toMap

  def bundleOf(a: CrossrefAccepted): SourceBundle.Parsed =
    SourceBundle.read(a.bundle).fold(m => throw new AssertionError(m), identity)

  // ---- runs -----------------------------------------------------------------------------------

  def params(
      root: Path,
      input: Path,
      evidence: SourceEvidenceClass = SourceEvidenceClass.Synthetic,
      label: String = snapshot,
      run: RunId = new RunIdAllocator().allocate(),
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      source: SourceType = SourceType.Crossref
  ): SourceRunParams =
    SourceTestSupport.params(
      root,
      input,
      testBounds,
      run,
      splitBytes,
      reducers,
      evidence,
      label,
      source
    )

  /** Runs CROSSREF over bytes, under a fresh root. */
  def runBytes(
      name: String,
      bytes: Array[Byte],
      evidence: SourceEvidenceClass = SourceEvidenceClass.Synthetic,
      run: RunId = new RunIdAllocator().allocate(),
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      seams: SourceSeams = SourceSeams.production
  ): SourceRunResult = {
    val root = PipelineTestSupport.freshRoot(name)
    val input = PipelineTestSupport.writeInput(root, "input.jsonl", bytes)
    SourcePipeline.run(params(root, input, evidence, snapshot, run, splitBytes, reducers), seams)
  }

  /** Runs CROSSREF over the tracked part-01 file, as REAL_API_SAMPLE. */
  def runSample(
      name: String,
      run: RunId = new RunIdAllocator().allocate(),
      splitBytes: Long = 1L << 30,
      reducers: Int = 2
  ): SourceRunResult =
    SourcePipeline.run(
      params(
        PipelineTestSupport.freshRoot(name),
        sample,
        SourceEvidenceClass.RealApiSample,
        snapshot,
        run,
        splitBytes,
        reducers
      )
    )

  def succeeded(r: SourceRunResult): SourceRunResult = {
    if (r.outcome != RunOutcome.Succeeded)
      throw new AssertionError(s"expected SUCCEEDED, got ${r.outcome.wire}: ${r.detail}")
    r
  }

  def openAs(r: SourceRunResult, source: SourceType, label: String = snapshot) =
    PublicationGate.openSource(
      PipelineTestSupport.localFileSystem,
      PipelineTestSupport.hadoopPath(r.runDir),
      r.runId,
      label,
      source
    )

  /** Every named output of a CROSSREF run, each as a sorted vector of lines. */
  def multisets(r: SourceRunResult): Map[String, Vector[String]] =
    SourceOutputs.CrossrefAll
      .map(o => o.directory -> SourceTestSupport.lines(r, o.directory).sorted)
      .toMap

  /** The same, with the run's own RunId replaced by `<RUN_ID>` (phase-4g/23 OQ-C2-3). */
  def masked(r: SourceRunResult): Map[String, Vector[String]] =
    multisets(r).map { case (k, v) => k -> v.map(_.replace(r.runId.value, "<RUN_ID>")).sorted }

  /** Every `ScholarChain*` user counter of the J02 report, as `(group, name) -> value`. */
  def userCounters(r: SourceRunResult): Map[(String, String), Long] =
    SourceTestSupport
      .report(r)
      .counters
      .toVector
      .filter(_._1.startsWith("ScholarChain"))
      .flatMap { case (g, cs) => cs.map { case (n, v) => (g, n) -> v } }
      .toMap

  /** Every byte under the run directory, as text, for a sentinel search. It first waits until the
    * run's local-runner cleanup is over (4J-0, E6).
    */
  def allRunText(r: SourceRunResult): String = {
    PipelineTestSupport.settledRun(r.runDir)
    PipelineTestSupport
      .regularFiles(r.runDir)
      .map(f => new String(Files.readAllBytes(f), StandardCharsets.UTF_8))
      .mkString("\n")
  }

  def field(line: String, name: String): Option[WireValue] =
    WireJson.parse(line).toOption.flatMap {
      case WireValue.WObject(fields) => fields.toMap.get(name)
      case _                         => None
    }
}
