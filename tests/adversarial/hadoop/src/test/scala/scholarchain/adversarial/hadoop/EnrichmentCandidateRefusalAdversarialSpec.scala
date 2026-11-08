package scholarchain.adversarial.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._

// Phase 4H H5 (work order phase-4h/07, item 3): the candidate run (J05/J06) keeps refusing the new
// 4H inputs, before any write (next-slice-4h/06 A-1, policy S3). The module specs cover a candidate
// run with a Crossref source run, an OpenAlex source with a Crossref-bound identifier run, a
// REAL_RAW_EXTRACT J01 run with the main identifier run, and a raw-derived identifier run with the
// main DBLP run: each mixes one new input with otherwise unrelated upstreams. Not covered there,
// and covered here, are the two self-consistent chains, where every upstream agrees with every
// other, so no consistency check can be what refuses:
//   - the Crossref chain: a DBLP run, a Crossref J02 run and the identifier run bound to exactly
//     those two with source type CROSSREF;
//   - the raw chain: a REAL_RAW_EXTRACT J01 run, an OpenAlex run and the identifier run bound to
//     exactly those two.
// A control chain with the same records, a SYNTHETIC DBLP run and an OpenAlex source succeeds, so
// the refusals come from the new input alone. Every input is SYNTHETIC (the raw class is declared on
// synthetic records, which J01 does not check). Owner of any failure: hadoop-engineer.
class EnrichmentCandidateRefusalAdversarialSpec extends AnyFunSuite {
  private val ids = IdentifierAdversarialSupport
  private val cands = CandidateAdversarialSupport

  private val dblpRecords = CandidateAdversarialFixtures.edgeDblp.map(cands.dblpRecord)
  private val openAlexLines = CandidateAdversarialFixtures.edgeOpenAlex.map(cands.openAlexLine)

  private def dblp(label: String, evidence: EvidenceClass): DblpAdversarialSupport.Run = {
    val (root, input) =
      DblpAdversarialSupport.stage(
        label,
        "input.xml",
        DblpAdversarialSupport.document(dblpRecords*)
      )
    val params =
      DblpAdversarialSupport.paramsFor(root, input, snapshot = cands.DblpSnap, evidence = evidence)
    ids.requireSucceeded(DblpAdversarialSupport.runParams(root, params))
  }

  // Pinned to openalex-slice-v1 (4C-TE-2): the candidate run accepts only v1, so the SUCCEEDED
  // control needs a v1 chain; the refusals stay about the Crossref enrichment, not the label.
  private def openAlex(label: String): SourceAdversarialSupport.SRun =
    ids.requireSucceeded(
      ids.sourceUpstream(
        label,
        openAlexLines,
        cands.SourceSnap,
        openAlexPolicy = Some(SourceAdversarialSupport.OpenAlexV1)
      )
    )

  /** Synthetic Crossref lines under 10.5555/, under the shape-valid cohort snapshot label. */
  private def crossref(label: String): SourceAdversarialSupport.SRun = {
    val lines = Vector("10.5555/adv.cand.cr1", "10.5555/adv.cand.cr2").map(d =>
      CrossrefAdversarialSupport.cr(d)
    )
    val (root, input) =
      SourceAdversarialSupport.stage(label, cands.utf8(lines.map(_ + "\n").mkString))
    val params = SourceAdversarialSupport.paramsFor(
      root,
      input,
      snapshot = CrossrefAdversarialSupport.CrSnapshot,
      source = SourceType.Crossref
    )
    ids.requireSucceeded(SourceAdversarialSupport.runParams(root, params))
  }

  private def identifier(
      label: String,
      d: DblpAdversarialSupport.Run,
      s: SourceAdversarialSupport.SRun,
      source: SourceType
  ): ids.IRun = {
    val root = freshWorkDir(label)
    val params = ids
      .identifierParams(root, Vector(ids.up(d), ids.up(s)), snapshot = cands.IdentifierLabel)
      .copy(sourceType = source)
    val r = ids.IRun(root, params, IdentifierPipeline.run(params, IdentifierSeams.production))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    r
  }

  private def chain(
      d: DblpAdversarialSupport.Run,
      s: SourceAdversarialSupport.SRun,
      i: ids.IRun
  ): Vector[CandidateUpstreamRun] =
    Vector(
      CandidateUpstreamRun(CandidateRole.DblpExtract, d.runDir, d.runId, d.snapshot),
      CandidateUpstreamRun(CandidateRole.SourceNormalize, s.runDir, s.runId, s.snapshot),
      CandidateUpstreamRun(CandidateRole.Identifier, i.runDir, i.runId, i.params.snapshot)
    )

  private def candidate(label: String, ups: Vector[CandidateUpstreamRun]): cands.CRun =
    cands.runCommitted(label, ups, cands.committedConfig("p2-cap2.conf"))

  /** Refused before any write: no run directory, no run root, so no manifest; no job; and every
    * upstream tree byte-identical.
    */
  private def refusedBeforeAnyWrite(
      label: String,
      ups: Vector[CandidateUpstreamRun],
      code: String,
      details: Seq[String]
  ): cands.CRun = {
    // Each upstream's own post-completion cleanup must be over before the first snapshot (4J-0).
    ups.foreach(u => VanishTolerance.awaitScratchSettled(u.runDir))
    val before = ups.map(u => ids.treeDigest(u.runDir))
    val r = candidate(label, ups)
    assertResult(RunOutcome.Refused, r.describe)(r.outcome)
    assertResult(Some(code), r.describe)(r.result.refusal)
    assert(details.exists(r.result.detail.contains), r.describe)
    assert(!Files.exists(r.runDir), "no run directory")
    assert(!Files.exists(r.params.runRoot), "no run root")
    assert(!Files.exists(cands.manifestPath(r)), "no manifest")
    assert(r.result.jobs.isEmpty, r.describe)
    assertResult(before)(ups.map(u => ids.treeDigest(u.runDir)))
    r
  }

  test("control: the same records as a SYNTHETIC DBLP and OpenAlex chain give a SUCCEEDED run") {
    val d = dblp("ecr-ctl-dblp", EvidenceClass.Synthetic)
    val s = openAlex("ecr-ctl-openalex")
    val i = identifier("ecr-ctl-identifier", d, s, SourceType.OpenAlex)
    val r = candidate("ecr-ctl", chain(d, s, i))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
  }

  test(
    "DEFENSIVE: the self-consistent Crossref chain (DBLP, Crossref J02, CROSSREF identifier run) " +
      "is REFUSED before any write"
  ) {
    val d = dblp("ecr-cr-dblp", EvidenceClass.Synthetic)
    val s = crossref("ecr-cr-source")
    val i = identifier("ecr-cr-identifier", d, s, SourceType.Crossref)
    val r = refusedBeforeAnyWrite(
      "ecr-cr",
      chain(d, s, i),
      "UPSTREAM_REFUSED",
      Seq("WRONG_SOURCE")
    )
    ids.measure("4h candidate crossref chain refusal: " + r.describe)
  }

  test(
    "DEFENSIVE: the self-consistent raw chain (REAL_RAW_EXTRACT J01, OpenAlex, identifier run) is " +
      "REFUSED before any write"
  ) {
    val d = dblp("ecr-raw-dblp", EvidenceClass.RealRawExtract)
    val s = openAlex("ecr-raw-openalex")
    val i = identifier("ecr-raw-identifier", d, s, SourceType.OpenAlex)
    val r = refusedBeforeAnyWrite(
      "ecr-raw",
      chain(d, s, i),
      "UPSTREAM_REFUSED",
      Seq("REAL_RAW_EXTRACT is not accepted as a downstream input")
    )
    ids.measure("4h candidate raw chain refusal: " + r.describe)
  }

  test(
    "DEFENSIVE: the raw and Crossref chain together (REAL_RAW_EXTRACT J01, Crossref J02, CROSSREF " +
      "identifier run) is REFUSED before any write"
  ) {
    val d = dblp("ecr-both-dblp", EvidenceClass.RealRawExtract)
    val s = crossref("ecr-both-source")
    val i = identifier("ecr-both-identifier", d, s, SourceType.Crossref)
    refusedBeforeAnyWrite(
      "ecr-both",
      chain(d, s, i),
      "UPSTREAM_REFUSED",
      Seq("WRONG_SOURCE", "REAL_RAW_EXTRACT is not accepted as a downstream input")
    )
  }
}
