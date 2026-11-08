package scholarchain.hadoop

import java.nio.file.Files

import org.apache.hadoop.conf.Configuration
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{RunId, RunIdAllocator, SourceType}

// Phase 4H H3: the source and policy pairing of the identifier run (`04` §2, `06` A-1). Every
// (role, source, policy) pairing is decided by the completion codec and by the J03 record check;
// the candidate pins stay as they were. Upstream runs here are SYNTHETIC, except where a spec names
// the tracked Crossref part-01 (OBSERVED).
class IdentifierSourcePairingSpec extends AnyFunSuite {
  import IdentifierTestSupport.{runIdentifier, upstream}

  private val Dblp = UpstreamRole.DblpExtract
  private val Sn = UpstreamRole.SourceNormalize

  // ---- the sets -----------------------------------------------------------------------------------

  // Re-targeted in 4K (work order 4K-J34-HE-1, record 21 R-2): the role ORCID_CLAIMS accepts ORCID
  // only, and SOURCE_NORMALIZE still does not accept ORCID.
  test(
    "acceptedSources: DBLP; OPENALEX and CROSSREF for SOURCE_NORMALIZE; ORCID for ORCID_CLAIMS"
  ) {
    assertResult(Set(SourceType.Dblp))(IdentifierObservations.acceptedSources(Dblp))
    assertResult(Set(SourceType.OpenAlex, SourceType.Crossref))(
      IdentifierObservations.acceptedSources(Sn)
    )
    assertResult(Set(SourceType.Orcid))(
      IdentifierObservations.acceptedSources(UpstreamRole.OrcidClaims)
    )
  }

  test("policiesFor pairs each source with exactly its own label, and nothing else") {
    for (role <- UpstreamRole.values; source <- SourceType.values) {
      val expected = (role, source) match {
        case (UpstreamRole.DblpExtract, SourceType.Dblp) => Set("dblp-slice-v1", "dblp-slice-v2")
        case (UpstreamRole.SourceNormalize, SourceType.OpenAlex) =>
          Set("openalex-slice-v1", "openalex-slice-v2")
        case (UpstreamRole.SourceNormalize, SourceType.Crossref) => Set("crossref-slice-v1")
        case (UpstreamRole.OrcidClaims, SourceType.Orcid)        => Set("orcid-works-slice-v1")
        case _                                                   => Set.empty[String]
      }
      assertResult(expected, s"${role.wire} ${source.wire}")(
        IdentifierObservations.policiesFor(role, source)
      )
    }
    assertResult(Set.empty)(IdentifierObservations.policiesFor(Sn, null))
    // J02's default label for each source is among the accepted ones (4C-HE-1: OPENALEX also
    // keeps openalex-slice-v1, which J02 still produces on request).
    for (source <- IdentifierObservations.acceptedSources(Sn))
      assert(
        IdentifierObservations
          .policiesFor(Sn, source)
          .contains(SourceDispatch.policyVersion(source))
      )
  }

  test("the candidate pins are unchanged: OPENALEX only, and the two DBLP evidence classes") {
    assertResult(SourceType.OpenAlex)(IdentifierObservations.expectedSource(Sn))
    assertResult(SourceType.Dblp)(IdentifierObservations.expectedSource(Dblp))
    assertResult(Set("openalex-slice-v1"))(IdentifierObservations.acceptedPolicies(Sn))
    assertResult(Set("REAL_RESERIALIZED", "SYNTHETIC"))(UpstreamRoles.evidenceClasses(Dblp))
    assertResult(Set("REAL_API_SAMPLE", "SYNTHETIC"))(UpstreamRoles.evidenceClasses(Sn))
    assertResult(Set("openalex-slice-v1"))(
      CandidateUpstreams.acceptedPolicies(CandidateRole.SourceNormalize)
    )
    assertResult(Set("REAL_RESERIALIZED", "SYNTHETIC"))(
      CandidateUpstreams.evidenceClasses(CandidateRole.DblpExtract)
    )
  }

  test("identifierEvidenceClasses adds REAL_RAW_EXTRACT for DBLP_EXTRACT only (H-2)") {
    assertResult(Set("REAL_RESERIALIZED", "SYNTHETIC", "REAL_RAW_EXTRACT"))(
      UpstreamRoles.identifierEvidenceClasses(Dblp)
    )
    assertResult(UpstreamRoles.evidenceClasses(Sn))(UpstreamRoles.identifierEvidenceClasses(Sn))
  }

  // ---- the completion codec -----------------------------------------------------------------------

  private def record(role: UpstreamRole, source: SourceType, policy: String, evidence: String) =
    UpstreamRecord(
      role,
      source,
      DblpTestSupport.runId.value,
      "s",
      "/r",
      "sha256:" + "a" * 64,
      "sha256:" + "b" * 64,
      "sha256:" + "c" * 64,
      policy,
      evidence
    )

  private def completion(upstreams: UpstreamRecord*) =
    IdentifierRunCompletion(
      DblpTestSupport.runId.value,
      "s__t",
      IdentifierJobNames.All.map(_ -> ("sha256:" + "d" * 64)),
      upstreams.toVector,
      1,
      1,
      0,
      0,
      0,
      0,
      0
    )

  private def parses(upstreams: UpstreamRecord*): Boolean =
    IdentifierRunCompletionCodec
      .parse(IdentifierRunCompletionCodec.render(completion(upstreams*)))
      .isDefined

  test("codec: every (role, source, policy) pairing is accepted exactly when it is paired") {
    val policies =
      Vector(
        "dblp-slice-v1",
        "dblp-slice-v2",
        "openalex-slice-v1",
        "openalex-slice-v2",
        "crossref-slice-v1",
        "orcid-works-slice-v1",
        "other"
      )
    for (role <- UpstreamRole.values; source <- SourceType.values; policy <- policies) {
      val evidence = if (role == Dblp) "SYNTHETIC" else "REAL_API_SAMPLE"
      val accepted = IdentifierObservations.policiesFor(role, source).contains(policy)
      assertResult(accepted, s"${role.wire} ${source.wire} $policy")(
        parses(record(role, source, policy, evidence))
      )
    }
    assert(
      parses(
        record(Dblp, SourceType.Dblp, "dblp-slice-v2", "REAL_RAW_EXTRACT"),
        record(Sn, SourceType.Crossref, "crossref-slice-v1", "REAL_API_SAMPLE")
      )
    )
    assert(!parses(record(Sn, SourceType.Crossref, "crossref-slice-v1", "REAL_RAW_EXTRACT")))
    assert(!parses(record(Dblp, SourceType.Dblp, "dblp-slice-v2", "REAL_API_SAMPLE")))
  }

  // ---- the J03 record check -----------------------------------------------------------------------

  private lazy val crossrefRun: SourceRunResult = CrossrefTestSupport.succeeded(
    CrossrefTestSupport.runBytes(
      "pairing-crossref",
      SourceTestSupport.jsonl(
        CrossrefTestSupport.authored(
          "10.5555/p1",
          CrossrefTestSupport.author(
            "Alice",
            "Smith",
            """"ORCID":"https://orcid.org/0000-0002-1825-0097""""
          )
        )
      )
    )
  )

  private lazy val openAlexRun: SourceRunResult = IdentifierTestSupport.sourceRun(
    "pairing-openalex",
    IdentifierTestSupport.openAlexWork("W1", Some("10.5555/p1"), Vector())
  )

  private def context(r: SourceRunResult, source: SourceType, policy: String, snapshot: String) =
    UpstreamContext(
      Sn,
      source,
      snapshot,
      r.runId,
      new RunIdAllocator().allocate(),
      25000,
      policy
    )

  private def reasonOf(o: ObservationOutcome): Option[IntegrityReason] =
    o match {
      case IntegrityFailed(f) => Some(f.reason)
      case _                  => None
    }

  test("record check: each J02 line passes only under its own source and paired policy") {
    val cr = SourceTestSupport.lines(crossrefRun, SourceOutputs.Assertions.directory)
    val oa = SourceTestSupport.lines(openAlexRun, SourceOutputs.Assertions.directory)
    assert(cr.nonEmpty && oa.nonEmpty)
    val crSnap = CrossrefTestSupport.snapshot
    val oaSnap = DblpTestSupport.snapshot
    val ok = context(crossrefRun, SourceType.Crossref, "crossref-slice-v1", crSnap)
    cr.foreach(l =>
      assert(IdentifierObservations.assertion(l, ok).isInstanceOf[Observed], "CROSSREF paired")
    )
    oa.foreach(l =>
      assert(
        IdentifierObservations
          .assertion(l, context(openAlexRun, SourceType.OpenAlex, "openalex-slice-v2", oaSnap))
          .isInstanceOf[Observed],
        "OPENALEX paired, unchanged"
      )
    )
    val cases = Vector(
      // Crossref records under an OPENALEX context: the source check fires first.
      (cr, context(crossrefRun, SourceType.OpenAlex, "openalex-slice-v1", crSnap)) ->
        IntegrityReason.UpstreamSourceMismatch,
      // OpenAlex records under a CROSSREF context.
      (oa, context(openAlexRun, SourceType.Crossref, "crossref-slice-v1", oaSnap)) ->
        IntegrityReason.UpstreamSourceMismatch,
      // The right source, but the other source's policy as the run label.
      (cr, context(crossrefRun, SourceType.Crossref, "openalex-slice-v1", crSnap)) ->
        IntegrityReason.UnsupportedUpstreamPolicy,
      (oa, context(openAlexRun, SourceType.OpenAlex, "crossref-slice-v1", oaSnap)) ->
        IntegrityReason.UnsupportedUpstreamPolicy,
      // 4C-HE-1: an accepted OpenAlex label that is not the run's observed one still fails.
      (oa, context(openAlexRun, SourceType.OpenAlex, "openalex-slice-v1", oaSnap)) ->
        IntegrityReason.UnsupportedUpstreamPolicy,
      // A source the role does not accept, and none at all.
      (cr, context(crossrefRun, SourceType.Dblp, "crossref-slice-v1", crSnap)) ->
        IntegrityReason.UpstreamSourceMismatch,
      (cr, context(crossrefRun, null, "crossref-slice-v1", crSnap)) ->
        IntegrityReason.UpstreamSourceMismatch
    )
    cases.foreach { case ((lines, ctx), reason) =>
      lines.foreach(l =>
        assertResult(Some(reason), ctx.toString)(reasonOf(IdentifierObservations.assertion(l, ctx)))
      )
    }
  }

  test("the source job key: missing or not accepted fails the task; CROSSREF is read") {
    val conf = new Configuration(false)
    intercept[IllegalStateException](IdentifierJobKeys.source(conf, Sn))
    conf.set(IdentifierJobKeys.sourceKey(Sn), "DBLP")
    intercept[IllegalStateException](IdentifierJobKeys.source(conf, Sn))
    conf.set(IdentifierJobKeys.sourceKey(Sn), "crossref")
    intercept[IllegalStateException](IdentifierJobKeys.source(conf, Sn))
    conf.set(IdentifierJobKeys.sourceKey(Sn), "CROSSREF")
    assertResult(SourceType.Crossref)(IdentifierJobKeys.source(conf, Sn))
    conf.set(IdentifierJobKeys.sourceKey(Dblp), "CROSSREF")
    intercept[IllegalStateException](IdentifierJobKeys.source(conf, Dblp))
    assertResult("scholarchain.identifier.SOURCE_NORMALIZE.source")(IdentifierJobKeys.sourceKey(Sn))
  }

  // ---- the driver and the gate ---------------------------------------------------------------------

  private def withSource(name: String, ups: Vector[UpstreamRun], source: SourceType) =
    IdentifierPipeline.run(
      IdentifierTestSupport
        .params(PipelineTestSupport.freshRoot(name), ups)
        .copy(sourceType = source)
    )

  test("a source type the role does not accept is REFUSED UPSTREAM_SET_INVALID before any write") {
    Vector(null, SourceType.Dblp, SourceType.OpenCitations, SourceType.Orcid).foreach { s =>
      val r = withSource("pairing-bad-source", Vector(upstream(openAlexRun)), s)
      assertResult(RunOutcome.Refused, String.valueOf(s))(r.outcome)
      assertResult(Some(IdentifierPipeline.Refusal.UpstreamSetInvalid))(r.refusal)
      assert(!Files.exists(r.runDir), "nothing is written")
    }
  }

  test("a second source or DBLP upstream is UPSTREAM_SET_INVALID (R5 unchanged)") {
    val cr = CrossrefTestSupport.succeeded(
      CrossrefTestSupport.runBytes(
        "pairing-second",
        SourceTestSupport.jsonl(CrossrefTestSupport.line("10.5555/p2"))
      )
    )
    val crUp = UpstreamRun(Sn, cr.runDir, cr.runId, CrossrefTestSupport.snapshot)
    val crUp2 =
      UpstreamRun(Sn, crossrefRun.runDir, crossrefRun.runId, CrossrefTestSupport.snapshot)
    val two = withSource("pairing-two-sources", Vector(crUp, crUp2), SourceType.Crossref)
    assertResult(Some(IdentifierPipeline.Refusal.UpstreamSetInvalid))(two.refusal)
    assert(!Files.exists(two.runDir))
    val d = IdentifierTestSupport.dblpRun(
      "pairing-dblp",
      IdentifierTestSupport.dblpWork("conf/p/1", Vector(), Vector())
    )
    val d2 = IdentifierTestSupport.dblpRun(
      "pairing-dblp-2",
      IdentifierTestSupport.dblpWork("conf/p/2", Vector(), Vector())
    )
    val twoDblp =
      withSource("pairing-two-dblp", Vector(upstream(d), upstream(d2), crUp), SourceType.Crossref)
    assertResult(Some(IdentifierPipeline.Refusal.UpstreamSetInvalid))(twoDblp.refusal)
    assert(!Files.exists(twoDblp.runDir))
  }

  private def openAs(role: UpstreamRole, source: SourceType, r: SourceRunResult, label: String) =
    PublicationGate.openIdentifierUpstream(
      PipelineTestSupport.localFileSystem,
      role,
      source,
      PipelineTestSupport.hadoopPath(r.runDir),
      r.runId,
      label
    )

  test(
    "openIdentifierUpstream: the bound source is read as itself, and every mismatch is refused"
  ) {
    val cr = CrossrefTestSupport.snapshot
    val oa = DblpTestSupport.snapshot
    assert(openAs(Sn, SourceType.Crossref, crossrefRun, cr).isRight)
    assert(openAs(Sn, SourceType.OpenAlex, openAlexRun, oa).isRight)
    Vector(
      openAs(Sn, SourceType.OpenAlex, crossrefRun, cr),
      openAs(Sn, SourceType.Crossref, openAlexRun, oa),
      openAs(Sn, SourceType.Dblp, crossrefRun, cr),
      openAs(Sn, null, crossrefRun, cr),
      openAs(Dblp, SourceType.Crossref, crossrefRun, cr)
    ).foreach(g =>
      assertResult(Some(PublicationRefusal.WrongSource), g.toString)(g.left.toOption.map(_.reason))
    )
    // The candidate's opener is unchanged: OPENALEX only.
    val candidate = PublicationGate.openUpstream(
      PipelineTestSupport.localFileSystem,
      Sn,
      PipelineTestSupport.hadoopPath(crossrefRun.runDir),
      crossrefRun.runId,
      cr
    )
    assertResult(Some(PublicationRefusal.WrongSource))(candidate.left.toOption.map(_.reason))
  }

  test("the source outcome rule: OPENALEX by default, the bound source when given") {
    val text = new String(
      Files.readAllBytes(crossrefRun.runDir.resolve(SourcePipeline.RunOutcomeFile)),
      "UTF-8"
    )
    val snap = CrossrefTestSupport.snapshot
    assertResult(Right("SYNTHETIC"))(
      RunOutcomeReader.source(text, crossrefRun.runId, snap, SourceType.Crossref)
    )
    assert(
      RunOutcomeReader
        .source(text, crossrefRun.runId, snap)
        .left
        .exists(_.contains("its source is not OPENALEX"))
    )
    assert(RunOutcomeReader.source(text, crossrefRun.runId, snap, SourceType.Dblp).isLeft)
  }

  test("an OPENALEX identifier run records OPENALEX, and a CROSSREF one records CROSSREF") {
    val d = IdentifierTestSupport.dblpRun(
      "pairing-dblp-doi",
      IdentifierTestSupport.dblpWork("conf/p/3", Vector(), Vector("https://doi.org/10.5555/p1"))
    )
    val oa = runIdentifier("pairing-oa-run", Vector(upstream(d), upstream(openAlexRun)))
    assertResult(RunOutcome.Succeeded, oa.detail)(oa.outcome)
    assertResult(Vector("DBLP", "OPENALEX"))(
      IdentifierTestSupport.openIdentifier(oa).toOption.get.completion.upstreams.map(_.source.wire)
    )
    val crUp = UpstreamRun(Sn, crossrefRun.runDir, crossrefRun.runId, CrossrefTestSupport.snapshot)
    val cr = withSource("pairing-cr-run", Vector(upstream(d), crUp), SourceType.Crossref)
    assertResult(RunOutcome.Succeeded, cr.detail)(cr.outcome)
    val published = IdentifierTestSupport.openIdentifier(cr).toOption.get
    assertResult(Vector(("DBLP", "dblp-slice-v2"), ("CROSSREF", "crossref-slice-v1")))(
      published.completion.upstreams.map(u => (u.source.wire, u.policyVersion))
    )
    assert(IdentifierTestSupport.groups(cr).exists(_.normalizedValue == "10.5555/p1"))
  }

  // ---- the runner ----------------------------------------------------------------------------------

  private def runnerArgs(extra: String*): Array[String] = {
    val root = RunnerArguments.targetRoot.resolve("h2-test-runs/pairing-runner")
    (Vector(
      "--source-run-dir",
      root.resolve("s").toString,
      "--source-run-id",
      DblpTestSupport.runId.value,
      "--source-snapshot",
      "s",
      "--snapshot",
      "x",
      "--base-commit",
      "c",
      "--tree-statement",
      "t",
      "--run-root",
      root.toString
    ) ++ extra).toArray
  }

  test("runner: --source-type defaults to OPENALEX, takes CROSSREF, and refuses anything else") {
    val default = IdentifierRunnerArguments.parse(runnerArgs()).fold(m => fail(m), identity)
    assertResult(SourceType.OpenAlex)(default.sourceType)
    assertResult(SourceType.OpenAlex)(default.params.sourceType)
    assert(
      !default.childArguments.contains("--source-type"),
      "an OPENALEX child command is unchanged"
    )
    val crossref =
      IdentifierRunnerArguments
        .parse(runnerArgs("--source-type", "CROSSREF"))
        .fold(m => fail(m), identity)
    assertResult(SourceType.Crossref)(crossref.params.sourceType)
    assert(crossref.childArguments.containsSlice(Vector("--source-type", "CROSSREF")))
    assertResult(Right(crossref))(IdentifierRunnerArguments.parse(crossref.childArguments.toArray))
    Vector("DBLP", "crossref", "OPENCITATIONS", "").foreach { bad =>
      assert(IdentifierRunnerArguments.parse(runnerArgs("--source-type", bad)).isLeft, bad)
    }
  }
}
