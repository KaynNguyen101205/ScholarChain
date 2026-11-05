package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.IdHash

import CrossrefTestSupport.*

// The downstream barrier (phase-4g/16 §6): a CROSSREF J02 run is never read by J03 or the candidate
// run, because `openSourceEvidence` stays OpenAlex-only. Crossref downstream integration is OUT OF
// SCOPE; these are refusal tests only. T-R1 and T-R2 bind a run of the tracked part-01 sample
// (REAL_API_SAMPLE, OBSERVED input); T-R3 repeats both with a SYNTHETIC run, to show that the
// barrier is the source, not the evidence class; T-R4 forges an OPENALEX completion and outcome
// over Crossref records; T-R5 pins the SOURCE_NORMALIZE evidence classes.
class CrossrefDownstreamRefusalSpec extends AnyFunSuite {
  import IdentifierTestSupport.runIdentifier

  private lazy val realRun: SourceRunResult = succeeded(runSample("refusal-real"))

  private lazy val syntheticRun: SourceRunResult = succeeded(
    runBytes(
      "refusal-synthetic",
      SourceTestSupport.jsonl(
        authored(
          "10.5555/s1",
          author("Alice", "Smith", """"ORCID":"https://orcid.org/0000-0002-1825-0097"""")
        ),
        line("10.5555/s2")
      )
    )
  )

  private def asUpstream(r: SourceRunResult, dir: Path = null): UpstreamRun =
    UpstreamRun(UpstreamRole.SourceNormalize, if (dir == null) r.runDir else dir, r.runId, snapshot)

  /** Every file below a run directory with its SHA-256, to show it was not changed. */
  private def digest(dir: Path): Vector[(String, String)] =
    PipelineTestSupport
      .regularFiles(dir)
      .map(f => dir.relativize(f).toString -> IdHash.hex(IdHash.sha256(Files.readAllBytes(f))))
      .sortBy(_._1)

  private def assertJ03Refused(r: IdentifierRunResult): Unit = {
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(IdentifierPipeline.Refusal.UpstreamRefused), r.detail)(r.refusal)
    assert(r.detail.contains("WRONG_SOURCE"), r.detail)
    assert(r.jobs.isEmpty)
    assert(!r.identifierPublished)
    assert(!Files.exists(IdentifierTestSupport.committed(r)))
  }

  private def j03(name: String, source: SourceRunResult): IdentifierRunResult = {
    val before = digest(source.runDir)
    val r = runIdentifier(name, Vector(asUpstream(source)))
    assertResult(before, "the Crossref run's bytes are unchanged")(digest(source.runDir))
    r
  }

  // ---- T-R1 ---------------------------------------------------------------------------------------

  test("T-R1 OBSERVED input: J03 bound to a committed Crossref J02 run is REFUSED, WRONG_SOURCE") {
    val crossref = realRun
    assert(openAs(crossref, scholarchain.domain.SourceType.Crossref).isRight)
    val gate = PublicationGate.openUpstream(
      PipelineTestSupport.localFileSystem,
      UpstreamRole.SourceNormalize,
      PipelineTestSupport.hadoopPath(crossref.runDir),
      crossref.runId,
      snapshot
    )
    assertResult(Some(PublicationRefusal.WrongSource))(gate.left.toOption.map(_.reason))
    assertJ03Refused(j03("refusal-tr1", crossref))
  }

  // ---- T-R2 ---------------------------------------------------------------------------------------

  private val open = CandidateTestSupport.Blocking(1000, 1000, 100)

  private def withCrossref(source: SourceRunResult)(
      runs: Vector[CandidateUpstreamRun]
  ): Vector[CandidateUpstreamRun] =
    runs.map(u =>
      if (u.role == CandidateRole.SourceNormalize)
        CandidateUpstreamRun(CandidateRole.SourceNormalize, source.runDir, source.runId, snapshot)
      else u
    )

  private def assertCandidateRefused(source: SourceRunResult, name: String): Unit = {
    val before = digest(source.runDir)
    val r = CandidateTestSupport.runCandidate(
      name,
      CandidateTestSupport.main,
      open,
      order = withCrossref(source)
    )
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(CandidatePipeline.Refusal.UpstreamRefused), r.detail)(r.refusal)
    assert(r.detail.contains("WRONG_SOURCE"), r.detail)
    assert(r.jobs.isEmpty)
    assert(!Files.exists(r.runDir), "a refused candidate run writes nothing")
    assertResult(before)(digest(source.runDir))
  }

  /** A committed candidate run of the SYNTHETIC main fixture, built once. */
  private lazy val candidate: CandidateRunResult =
    CandidateTestSupport.succeeded(
      CandidateTestSupport.runCandidate("refusal-candidate", CandidateTestSupport.main, open)
    )

  /** A copy of the committed candidate run whose completion names `source` as its source run. */
  private def candidateNaming(source: SourceRunResult, name: String): Path = {
    val copy = IdentifierTestSupport.copyRun(candidate.runDir, name)
    val file = copy.resolve(CandidatePublicationLayout.CompletionFile)
    val parsed = CandidateRunCompletionCodec
      .parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8))
      .getOrElse(fail("the candidate completion did not parse"))
    val changed = parsed.copy(upstreams =
      parsed.upstreams.map(u =>
        if (u.role == CandidateRole.SourceNormalize)
          u.copy(runId = source.runId.value, snapshot = snapshot, runDir = source.runDir.toString)
        else u
      )
    )
    Files.write(file, CandidateRunCompletionCodec.render(changed).getBytes(StandardCharsets.UTF_8))
    copy
  }

  private def assertGateRefusesCrossref(source: SourceRunResult, name: String): Unit = {
    assert(CandidateTestSupport.openCandidate(candidate).isRight, "the untouched run passes")
    val copy = candidateNaming(source, name)
    val opened = CandidateGate.openCandidate(
      PipelineTestSupport.localFileSystem,
      PipelineTestSupport.hadoopPath(copy),
      candidate.runId,
      CandidateTestSupport.label
    )
    val refused = opened.left.toOption.getOrElse(fail("the gate accepted a Crossref source"))
    assertResult(PublicationRefusal.UpstreamRefused)(refused.reason)
    assert(refused.detail.contains("WRONG_SOURCE"), refused.detail)
  }

  test("T-R2 OBSERVED input: a candidate run with a Crossref source run is REFUSED") {
    assertCandidateRefused(realRun, "refusal-tr2-run")
  }

  test("T-R2 OBSERVED input: reopenUpstreams refuses a completion that names a Crossref run") {
    assertGateRefusesCrossref(realRun, "refusal-tr2-gate")
  }

  // ---- T-R3 ---------------------------------------------------------------------------------------

  test("T-R3 DEFENSIVE: a SYNTHETIC Crossref run is refused the same way by J03 and J05/J06") {
    assertResult(Some(SourceEvidenceClass.Synthetic.wire))(
      """"evidenceClass":"([A-Z_]+)"""".r
        .findFirstMatchIn(
          new String(
            Files.readAllBytes(syntheticRun.runDir.resolve(SourcePipeline.RunOutcomeFile)),
            StandardCharsets.UTF_8
          )
        )
        .map(_.group(1))
    )
    assertJ03Refused(j03("refusal-tr3-j03", syntheticRun))
    assertCandidateRefused(syntheticRun, "refusal-tr3-run")
    assertGateRefusesCrossref(syntheticRun, "refusal-tr3-gate")
  }

  // ---- T-R4 ---------------------------------------------------------------------------------------

  /** A copy of a Crossref run whose completion and outcome claim OPENALEX. The records still say
    * CROSSREF, and the output bytes and their hashes are untouched.
    */
  private def forged(source: SourceRunResult, name: String): Path = {
    val copy = IdentifierTestSupport.copyRun(source.runDir, name)
    val completion = copy.resolve(SourcePublicationLayout.CompletionFile)
    val parsed = SourceRunCompletionCodec
      .parse(new String(Files.readAllBytes(completion), StandardCharsets.UTF_8))
      .getOrElse(fail("the source completion did not parse"))
    Files.write(
      completion,
      SourceRunCompletionCodec
        .render(parsed.copy(source = "OPENALEX"))
        .getBytes(StandardCharsets.UTF_8)
    )
    val outcome = copy.resolve(SourcePipeline.RunOutcomeFile)
    val text = new String(Files.readAllBytes(outcome), StandardCharsets.UTF_8)
    assert(text.contains("\"source\":\"CROSSREF\""))
    Files.write(
      outcome,
      text
        .replace("\"source\":\"CROSSREF\"", "\"source\":\"OPENALEX\"")
        .getBytes(StandardCharsets.UTF_8)
    )
    copy
  }

  test("T-R4: a forged OPENALEX completion and outcome over Crossref records is FAILED INTEGRITY") {
    Vector(realRun -> "refusal-tr4-real", syntheticRun -> "refusal-tr4-synthetic").foreach {
      case (source, name) =>
        val copy = forged(source, name)
        val gate = PublicationGate.openUpstream(
          PipelineTestSupport.localFileSystem,
          UpstreamRole.SourceNormalize,
          PipelineTestSupport.hadoopPath(copy),
          source.runId,
          snapshot
        )
        assert(gate.isRight, "the forgery passes the gate, so the record check is what refuses")
        val r = runIdentifier(name + "-j03", Vector(asUpstream(source, copy)))
        val reason = IntegrityReason.UpstreamSourceMismatch.wire
        assertResult(RunOutcome.Failed, r.detail)(r.outcome)
        assertResult(Some(reason), r.detail)(r.failureReason)
        assert(r.detail.startsWith("INTEGRITY " + reason), r.detail)
        assert(!r.identifierPublished)
        assert(!Files.exists(IdentifierTestSupport.committed(r)))
        assert(IdentifierTestSupport.openIdentifier(r).isLeft)
    }
  }

  // ---- T-R5 ---------------------------------------------------------------------------------------

  test("T-R5: the SOURCE_NORMALIZE evidence classes are exactly {REAL_API_SAMPLE, SYNTHETIC}") {
    val pinned = Set("REAL_API_SAMPLE", "SYNTHETIC")
    assertResult(pinned)(UpstreamRoles.evidenceClasses(UpstreamRole.SourceNormalize))
    assertResult(pinned)(CandidateUpstreams.evidenceClasses(CandidateRole.SourceNormalize))
  }

}
