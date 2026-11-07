package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{IdHash, SourceType}

import CrossrefTestSupport.*

// The downstream barrier (phase-4g/16 §6), as re-targeted in Phase 4H (`next-slice-4h/04` §2, §7):
// J03 and J04 now read a CROSSREF J02 run when the identifier run binds the CROSSREF source type,
// and refuse it under any other; the candidate run (J05/J06) keeps refusing it, because
// `openUpstream` and `openSourceEvidence` stay OpenAlex-only (S3). T-R1 and T-R2 bind a run of the
// tracked part-01 sample (REAL_API_SAMPLE, OBSERVED input); T-R3 repeats both with a SYNTHETIC run;
// T-R4 forges an OPENALEX completion and outcome over Crossref records, and its mirror a CROSSREF
// one over OpenAlex records; a policy forgery relabels Crossref records; T-R5 pins the
// SOURCE_NORMALIZE evidence classes. A refused candidate run writes nothing.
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

  /** Every file below a run directory with its SHA-256, to show it was not changed. Each digest
    * first waits until the run's local-runner cleanup is over (4J-0, E5). `dir` is always a run
    * directory a pipeline ran in, never a copy.
    */
  private def digest(dir: Path): Vector[(String, String)] = {
    PipelineTestSupport.settledRun(dir)
    PipelineTestSupport
      .regularFiles(dir)
      .map(f => dir.relativize(f).toString -> IdHash.hex(IdHash.sha256(Files.readAllBytes(f))))
      .sortBy(_._1)
  }

  private def assertJ03Refused(r: IdentifierRunResult): Unit = {
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(IdentifierPipeline.Refusal.UpstreamRefused), r.detail)(r.refusal)
    assert(r.detail.contains("WRONG_SOURCE"), r.detail)
    assert(r.jobs.isEmpty)
    assert(!r.identifierPublished)
    assert(!Files.exists(IdentifierTestSupport.committed(r)))
  }

  private def assertJ03Succeeded(r: IdentifierRunResult): Unit = {
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assert(r.identifierPublished)
    assertResult(
      Vector(IdentifierJobNames.Index, IdentifierJobNames.Join),
      "J03 and J04 ran"
    )(r.jobs.map(_.job))
    val published = IdentifierTestSupport.openIdentifier(r).fold(x => fail(x.toString), identity)
    assertResult(Vector(("SOURCE_NORMALIZE", "CROSSREF", "crossref-slice-v1")))(
      published.completion.upstreams.map(u => (u.role.wire, u.source.wire, u.policyVersion))
    )
    assert(IdentifierTestSupport.observations(r).nonEmpty)
  }

  /** J03 over one Crossref upstream, with the given source type. The upstream is never changed. */
  private def j03(
      name: String,
      source: SourceRunResult,
      sourceType: SourceType = SourceType.OpenAlex,
      dir: Path = null
  ): IdentifierRunResult = {
    val before = digest(source.runDir)
    val r = IdentifierPipeline.run(
      IdentifierTestSupport
        .params(PipelineTestSupport.freshRoot(name), Vector(asUpstream(source, dir)))
        .copy(sourceType = sourceType)
    )
    assertResult(before, "the Crossref run's bytes are unchanged")(digest(source.runDir))
    r
  }

  // ---- T-R1 ---------------------------------------------------------------------------------------

  test("T-R1 OBSERVED input: J03 bound to a committed Crossref J02 run as CROSSREF is SUCCEEDED") {
    val crossref = realRun
    assert(openAs(crossref, scholarchain.domain.SourceType.Crossref).isRight)
    // The candidate's opener stays OpenAlex-only (S3).
    val gate = PublicationGate.openUpstream(
      PipelineTestSupport.localFileSystem,
      UpstreamRole.SourceNormalize,
      PipelineTestSupport.hadoopPath(crossref.runDir),
      crossref.runId,
      snapshot
    )
    assertResult(Some(PublicationRefusal.WrongSource))(gate.left.toOption.map(_.reason))
    assertJ03Succeeded(j03("refusal-tr1", crossref, SourceType.Crossref))
  }

  test("T-R1b OBSERVED input: J03 bound to the Crossref run as OPENALEX is REFUSED, WRONG_SOURCE") {
    assertJ03Refused(j03("refusal-tr1b", realRun))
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

  test("T-R3 DEFENSIVE: a SYNTHETIC Crossref run is read by J03 as CROSSREF, refused by J05/J06") {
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
    assertJ03Succeeded(j03("refusal-tr3-j03", syntheticRun, SourceType.Crossref))
    assertJ03Refused(j03("refusal-tr3-j03-openalex", syntheticRun))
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

  // ---- T-R4 mirror and the policy forgery (4H) -----------------------------------------------------

  private def assertIntegrity(r: IdentifierRunResult, reason: IntegrityReason): Unit = {
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(reason.wire), r.detail)(r.failureReason)
    assert(r.detail.startsWith("INTEGRITY " + reason.wire), r.detail)
    assert(!r.identifierPublished)
    assert(!Files.exists(IdentifierTestSupport.committed(r)))
    assert(IdentifierTestSupport.openIdentifier(r).isLeft)
  }

  private lazy val openAlexRun: SourceRunResult = IdentifierTestSupport.sourceRun(
    "refusal-openalex",
    IdentifierTestSupport.openAlexWork("W1", Some("10.5555/s1"), Vector())
  )

  test("T-R4 mirror: a forged CROSSREF completion and outcome over OpenAlex records is FAILED") {
    val copy = IdentifierTestSupport.copyRun(openAlexRun.runDir, "refusal-tr4-mirror")
    val completion = copy.resolve(SourcePublicationLayout.CompletionFile)
    val parsed = SourceRunCompletionCodec
      .parse(new String(Files.readAllBytes(completion), StandardCharsets.UTF_8))
      .getOrElse(fail("the source completion did not parse"))
    Files.write(
      completion,
      SourceRunCompletionCodec
        .render(parsed.copy(source = "CROSSREF"))
        .getBytes(StandardCharsets.UTF_8)
    )
    val outcome = copy.resolve(SourcePipeline.RunOutcomeFile)
    val text = new String(Files.readAllBytes(outcome), StandardCharsets.UTF_8)
    assert(text.contains("\"source\":\"OPENALEX\""))
    Files.write(
      outcome,
      text
        .replace("\"source\":\"OPENALEX\"", "\"source\":\"CROSSREF\"")
        .getBytes(StandardCharsets.UTF_8)
    )
    val up = UpstreamRun(
      UpstreamRole.SourceNormalize,
      copy,
      openAlexRun.runId,
      DblpTestSupport.snapshot
    )
    val gate = PublicationGate.openIdentifierUpstream(
      PipelineTestSupport.localFileSystem,
      UpstreamRole.SourceNormalize,
      SourceType.Crossref,
      PipelineTestSupport.hadoopPath(copy),
      openAlexRun.runId,
      DblpTestSupport.snapshot
    )
    assert(gate.isRight, "the forgery passes the gate, so the record check is what refuses")
    val r = IdentifierPipeline.run(
      IdentifierTestSupport
        .params(PipelineTestSupport.freshRoot("refusal-tr4-mirror-j03"), Vector(up))
        .copy(sourceType = SourceType.Crossref)
    )
    assertIntegrity(r, IntegrityReason.UpstreamSourceMismatch)
  }

  test("policy forgery: Crossref records relabelled openalex-slice-v1 are FAILED, policy") {
    Vector(realRun -> "refusal-policy-real", syntheticRun -> "refusal-policy-synthetic").foreach {
      case (source, name) =>
        val copy = IdentifierTestSupport.copyRun(source.runDir, name)
        IdentifierTestSupport.tamperAssertions(copy)(
          _.map(
            _.replace(
              "\"policyVersion\":\"crossref-slice-v1\"",
              "\"policyVersion\":\"openalex-slice-v1\""
            )
          )
        )
        val r = j03(name + "-j03", source, SourceType.Crossref, copy)
        assertIntegrity(r, IntegrityReason.UnsupportedUpstreamPolicy)
    }
  }

  // ---- S3: the candidate run with a Crossref-bound identifier run ---------------------------------

  test(
    "S3: a candidate run with an OpenAlex source and a Crossref-bound identifier run is REFUSED"
  ) {
    val main = CandidateTestSupport.main
    val crossrefBound = IdentifierPipeline.run(
      IdentifierTestSupport
        .params(
          PipelineTestSupport.freshRoot("refusal-s3-identifier"),
          Vector(IdentifierTestSupport.upstream(main.dblp), asUpstream(realRun))
        )
        .copy(sourceType = SourceType.Crossref)
    )
    assertResult(RunOutcome.Succeeded, crossrefBound.detail)(crossrefBound.outcome)
    val before = digest(crossrefBound.runDir)
    val r = CandidateTestSupport.runCandidate(
      "refusal-s3-candidate",
      main.copy(identifier = crossrefBound),
      open
    )
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(CandidatePipeline.Refusal.UpstreamSetInconsistent), r.detail)(r.refusal)
    assert(r.jobs.isEmpty)
    assert(!Files.exists(r.runDir), "a refused candidate run writes nothing")
    assertResult(before)(digest(crossrefBound.runDir))
  }

  // ---- T-R5 ---------------------------------------------------------------------------------------

  test("T-R5: the SOURCE_NORMALIZE evidence classes are exactly {REAL_API_SAMPLE, SYNTHETIC}") {
    val pinned = Set("REAL_API_SAMPLE", "SYNTHETIC")
    assertResult(pinned)(UpstreamRoles.evidenceClasses(UpstreamRole.SourceNormalize))
    assertResult(pinned)(CandidateUpstreams.evidenceClasses(CandidateRole.SourceNormalize))
  }

}
