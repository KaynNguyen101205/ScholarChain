package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._

// Work order 4F-TEST-4 item 4: the observed-label pre-scan of the identifier (J03) and candidate
// (J05) drivers, and the REAL_RAW_EXTRACT downstream refusal. Written from the frozen design
// (phase-4f 22 s4, as amended by 24 A-3, A-6 and A-7 and 26 B-4), the human evidence-class
// decision and ruling R-3c of phase-4f 39, and the J03 and J05 pre-scan paragraphs of
// modules/hadoop/JOBS.md. Never from hadoop-engineer's tests.
//
//   - the run's observed DBLP label is the single distinct `provenance.policyVersion` over every
//     J01 `works` line, every embedded mention and every `mentions` line; it must be in
//     {dblp-slice-v1, dblp-slice-v2}. More than one distinct label is INTEGRITY
//     UNSUPPORTED_UPSTREAM_POLICY: J03 is FAILED with run-outcome.json and no run-manifest.json;
//   - the observed label, never a constant, is recorded in the manifests and completions;
//   - J05 checks the identifier run's recorded upstreams again after its pre-scan, with its own
//     observed label: a recorded label that differs is REFUSED UPSTREAM_SET_INCONSISTENT, before
//     any write;
//   - a J01 run of class REAL_RAW_EXTRACT is not a valid identifier or candidate input in 4F: the
//     downstream accepted sets stay exactly REAL_RESERIALIZED and SYNTHETIC.
//
// Every upstream here is SYNTHETIC (or the synthetic records run under REAL_RAW_EXTRACT, which
// J01 does not check). A tamper works on a hash-consistent copy. Owner of any failure:
// hadoop-engineer.
class LabelPrescanAdversarialSpec extends AnyFunSuite {
  private val ids = IdentifierAdversarialSupport
  private val cands = CandidateAdversarialSupport

  private val V1 = "dblp-slice-v1"
  private val V2 = "dblp-slice-v2"

  private val dblpRecords = Seq(
    ids.dblpRecord(
      "conf/advlp/L1",
      Seq("Lia One" -> Some(ids.orcid("000000037500001")), "Leo Two" -> None),
      Seq("ee" -> "https://doi.org/10.5555/adv.l1")
    ),
    ids.dblpRecord(
      "conf/advlp/L2",
      Seq("Lou Three" -> None),
      Seq("ee" -> "https://doi.org/10.5555/adv.l2")
    )
  )
  private val oaLines = Seq(
    SourceAdversarialSupport.work(
      7500000001L,
      fields = Seq("doi" -> SourceAdversarialSupport.s("https://doi.org/10.5555/adv.l1"))
    )
  )

  private lazy val dblp = ids.requireSucceeded(ids.dblpUpstream("lp-dblp", dblpRecords))
  private lazy val source = ids.requireSucceeded(ids.sourceUpstream("lp-source", oaLines))
  private lazy val sourceV1 = ids.requireSucceeded(
    ids.sourceUpstream(
      "lp-source-v1",
      oaLines,
      openAlexPolicy = Some(SourceAdversarialSupport.OpenAlexV1)
    )
  )

  /** The label a J02 run recorded in its own run-manifest.json. */
  private def sourceLabel(r: SourceAdversarialSupport.SRun): String =
    ujson.read(fileText(r.runDir.resolve(DblpPipeline.RunManifestFile)))("policyVersion").str

  private def extractDir(run: Path, output: NamedOutput): Path =
    run.resolve(JobNames.Extract).resolve(PublicationLayout.OutputDirName).resolve(output.directory)

  private def worksOf(run: Path): Vector[WorkRecord] =
    ids.partFiles(extractDir(run, ExtractOutputs.Works)).flatMap(ids.linesOf).map(ids.readWork)

  private def mentionsOf(run: Path): Vector[AuthorMention] =
    ids.partFiles(extractDir(run, ExtractOutputs.Mentions)).flatMap(ids.linesOf).map { l =>
      AuthorMention.read(l).fold(e => throw new AssertionError(e.mkString), identity)
    }

  /** Every label the pre-scan collects: each work's own, each embedded mention's, each mention
    * line's.
    */
  private def labels(run: Path): Vector[Option[String]] =
    worksOf(run).flatMap(w =>
      w.provenance.policyVersion +: w.authors.map(_.provenance.policyVersion)
    ) ++
      mentionsOf(run).map(_.provenance.policyVersion)

  private def relabelWork(w: WorkRecord, work: String, mentions: String): WorkRecord =
    ids.rebuildWork(
      w,
      provenance = ids.withPolicy(w.provenance, work),
      authors = w.authors.map(m => ids.mentionWith(m, ids.withPolicy(m.provenance, mentions)))
    )

  /** Rewrites, hash-consistently, the works and mentions of `keys` (all records when empty). */
  private def relabel(
      run: Path,
      keys: Set[String] = Set.empty,
      work: String,
      embedded: String,
      mentionLines: String
  ): Unit = {
    def chosen(recordId: String) = keys.isEmpty || keys(recordId)
    ids.tamperWorks(run)(_.map { l =>
      val w = ids.readWork(l)
      if (chosen(w.sourceRecordId)) WorkRecord.write(relabelWork(w, work, embedded)) else l
    })
    ids.tamper(run, JobNames.Extract, ExtractOutputs.Mentions.directory)(_.map { l =>
      val m = AuthorMention.read(l).fold(e => throw new AssertionError(e.mkString), identity)
      val recordId = m.provenance.sources.head.recordId
      if (chosen(recordId))
        AuthorMention.write(ids.mentionWith(m, ids.withPolicy(m.provenance, mentionLines)))
      else l
    })
  }

  private def manifestUpstreamPolicy(runDir: Path, role: String): Option[String] = {
    val m = ujson.read(fileText(runDir.resolve(DblpPipeline.RunManifestFile)))
    m("upstreams").arr.find(_("role").str == role).map(_("policyVersion").str)
  }

  private def completionUpstreamPolicy(file: Path, role: String): Option[String] =
    ujson
      .read(fileText(file))("upstreams")
      .arr
      .find(_("role").str == role)
      .map(_("policyVersion").str)

  private def identifierFailed(r: ids.IRun, reason: String): Unit = {
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult(Some(reason), r.describe)(r.result.failureReason)
    assertResult("NOT_STAGED", r.describe)(r.result.identifierRunCompletion)
    assert(!r.result.identifierPublished)
    assert(
      Files.isRegularFile(ids.outcomePath(r)),
      "J03's pre-scan failure writes run-outcome.json"
    )
    assertResult(Some("FAILED"))(DblpAdversarialSupport.str(ids.outcomeFields(r), "outcome"))
    assertResult(Some(reason))(DblpAdversarialSupport.str(ids.outcomeFields(r), "failureReason"))
    assert(
      !Files.exists(r.runDir.resolve(IdentifierPipeline.RunManifestFile)),
      "the pre-scan decides before run-manifest.json is written"
    )
    assert(!Files.exists(ids.committed(r)) && !Files.exists(ids.staged(r)))
    assert(!Files.exists(r.outputDir(ids.Index)), "J03 ran")
    assert(ids.openIdentifier(r).isLeft)
  }

  private def candidateRefusedBeforeAnyWrite(r: cands.CRun, code: String): Unit = {
    assertResult(RunOutcome.Refused, r.describe)(r.outcome)
    assertResult(Some(code), r.describe)(r.result.refusal)
    assert(!Files.exists(r.runDir), "no run directory")
    assert(!Files.exists(r.params.runRoot), "no run root")
    assert(r.result.jobs.isEmpty)
  }

  // ---- identifier driver -----------------------------------------------------------------------

  test("control: an untouched v2 upstream is observed and recorded as dblp-slice-v2") {
    val d = ids.copyRun(dblp.runDir, "lp-ctl-d")
    assertResult(Set(Some(V2)))(labels(d).toSet)
    val r = ids.runIdentifier("lp-ctl", Vector(ids.dblpRole(d, dblp.runId), ids.up(source)))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(Some(V2))(manifestUpstreamPolicy(r.runDir, "DBLP_EXTRACT"))
    assertResult(Some(V2))(completionUpstreamPolicy(ids.committed(r), "DBLP_EXTRACT"))
    val dblpObs = ids.observations(r).filter(_.source.sourceType == SourceType.Dblp)
    assert(dblpObs.nonEmpty)
    assertResult(Set(V2))(dblpObs.map(_.originPolicyVersion).toSet)
  }

  test("a fully consistent v1 upstream is accepted, and the observed v1 label is recorded") {
    val d = ids.copyRun(dblp.runDir, "lp-v1-d")
    relabel(d, work = V1, embedded = V1, mentionLines = V1)
    val seen = labels(d)
    assert(seen.size >= 6, seen)
    assertResult(Set(Some(V1)), "every work, embedded mention and mention line is v1")(seen.toSet)
    val r = ids.runIdentifier("lp-v1", Vector(ids.dblpRole(d, dblp.runId), ids.up(source)))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assert(r.result.identifierPublished)
    assert(ids.openIdentifier(r).isRight)
    assertResult(Some(V1), "the manifest records the observed label")(
      manifestUpstreamPolicy(r.runDir, "DBLP_EXTRACT")
    )
    assertResult(Some(V1), "the completion records the observed label")(
      completionUpstreamPolicy(ids.committed(r), "DBLP_EXTRACT")
    )
    // Re-targeted at 4C-TE-2: the OpenAlex upstream records the label its own run recorded, the
    // production default openalex-slice-v2 here (both labels: the test below).
    assertResult(Some(sourceLabel(source)))(
      completionUpstreamPolicy(ids.committed(r), "SOURCE_NORMALIZE")
    )
    val dblpObs = ids.observations(r).filter(_.source.sourceType == SourceType.Dblp)
    assert(dblpObs.nonEmpty)
    assertResult(Set(V1))(dblpObs.map(_.originPolicyVersion).toSet)
  }

  test("both OpenAlex labels are accepted; each is recorded as its own run recorded it (4C-TE-2)") {
    assertResult(SourceAdversarialSupport.OpenAlexV2)(sourceLabel(source))
    assertResult(SourceAdversarialSupport.OpenAlexV1)(sourceLabel(sourceV1))
    for ((s, label) <- Vector(source -> "lp-oa-v2", sourceV1 -> "lp-oa-v1")) {
      val want = sourceLabel(s)
      val r = ids.runIdentifier(label, Vector(ids.up(dblp), ids.up(s)))
      assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
      assert(r.result.identifierPublished)
      assertResult(Some(want), "manifest")(manifestUpstreamPolicy(r.runDir, "SOURCE_NORMALIZE"))
      assertResult(Some(want), "completion")(
        completionUpstreamPolicy(ids.committed(r), "SOURCE_NORMALIZE")
      )
      assertResult(Some(V2), "the DBLP label is independent")(
        completionUpstreamPolicy(ids.committed(r), "DBLP_EXTRACT")
      )
      val oaObs = ids.observations(r).filter(_.source.sourceType == SourceType.OpenAlex)
      assert(oaObs.nonEmpty)
      assertResult(Set(want))(oaObs.map(_.originPolicyVersion).toSet)
    }
  }

  test("mixed labels across records (one record all v1, one all v2) is FAILED INTEGRITY") {
    val d = ids.copyRun(dblp.runDir, "lp-mixed-d")
    relabel(d, Set("conf/advlp/L1"), work = V1, embedded = V1, mentionLines = V1)
    assertResult(Set(Some(V1), Some(V2)))(labels(d).toSet)
    identifierFailed(
      ids.runIdentifier("lp-mixed", Vector(ids.dblpRole(d, dblp.runId), ids.up(source))),
      "UNSUPPORTED_UPSTREAM_POLICY"
    )
  }

  test("a v2 work whose embedded mentions say v1 is FAILED INTEGRITY (24 A-6)") {
    val d = ids.copyRun(dblp.runDir, "lp-embedded-d")
    relabel(d, Set("conf/advlp/L1"), work = V2, embedded = V1, mentionLines = V2)
    identifierFailed(
      ids.runIdentifier("lp-embedded", Vector(ids.dblpRole(d, dblp.runId), ids.up(source))),
      "UNSUPPORTED_UPSTREAM_POLICY"
    )
  }

  test("only a mentions line under v1 is FAILED INTEGRITY, although no task reads it (26 B-4)") {
    val d = ids.copyRun(dblp.runDir, "lp-mline-d")
    relabel(d, Set("conf/advlp/L2"), work = V2, embedded = V2, mentionLines = V1)
    assertResult(Set(Some(V2)))(worksOf(d).map(_.provenance.policyVersion).toSet)
    identifierFailed(
      ids.runIdentifier("lp-mline", Vector(ids.dblpRole(d, dblp.runId), ids.up(source))),
      "UNSUPPORTED_UPSTREAM_POLICY"
    )
  }

  // ---- candidate driver --------------------------------------------------------------------------

  private lazy val up: cands.Up =
    cands.upstreams(
      "lp-cand",
      CandidateAdversarialFixtures.edgeDblp,
      CandidateAdversarialFixtures.edgeOpenAlex
    )

  private def candidate(label: String, ups: Vector[CandidateUpstreamRun]): cands.CRun =
    cands.runCommitted(label, ups, cands.committedConfig("p2-cap2.conf"))

  private def identifierRole(dir: Path, i: ids.IRun): CandidateUpstreamRun =
    CandidateUpstreamRun(CandidateRole.Identifier, dir, i.runId, i.params.snapshot)

  private def dblpRole(dir: Path): CandidateUpstreamRun =
    CandidateUpstreamRun(CandidateRole.DblpExtract, dir, up.dblp.runId, up.dblp.snapshot)

  test("candidate control: untouched upstreams succeed and record dblp-slice-v2") {
    val r = candidate("lp-cand-ctl", up.runs)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(Some(V2))(completionUpstreamPolicy(cands.committed(r), "DBLP_EXTRACT"))
    assertResult(Some(V2))(manifestUpstreamPolicy(r.runDir, "DBLP_EXTRACT"))
  }

  test("candidate: a fully consistent v1 chain is accepted and records the observed v1 label") {
    val d = ids.copyRun(up.dblp.runDir, "lp-cand-v1-d")
    relabel(d, work = V1, embedded = V1, mentionLines = V1)
    assertResult(Set(Some(V1)))(labels(d).toSet)
    val i = ids.runIdentifier(
      "lp-cand-v1-identifier",
      Vector(ids.dblpRole(d, up.dblp.runId, up.dblp.snapshot), ids.up(up.source)),
      snapshot = cands.IdentifierLabel
    )
    assertResult(RunOutcome.Succeeded, i.describe)(i.outcome)
    assertResult(Some(V1))(completionUpstreamPolicy(ids.committed(i), "DBLP_EXTRACT"))
    val r = candidate("lp-cand-v1", Vector(dblpRole(d), up.runs(1), identifierRole(i.runDir, i)))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(Some(V1), "the candidate completion records the observed label")(
      completionUpstreamPolicy(cands.committed(r), "DBLP_EXTRACT")
    )
    assertResult(Some(V1), "the candidate manifest records the observed label")(
      manifestUpstreamPolicy(r.runDir, "DBLP_EXTRACT")
    )
  }

  test(
    "candidate: a recorded label that differs from its own pre-scan is UPSTREAM_SET_INCONSISTENT"
  ) {
    // The identifier run's completion says the DBLP upstream was observed as v1; the DBLP upstream
    // itself is all v2. Every other field is equal, so only the second check, after the pre-scan,
    // can see it. The unedited copy is the control: a copy alone is accepted.
    val plain = ids.copyRun(up.identifier.runDir, "lp-cand-mismatch-ctl-i")
    val ctl = candidate(
      "lp-cand-mismatch-ctl",
      Vector(up.runs(0), up.runs(1), identifierRole(plain, up.identifier))
    )
    assertResult(RunOutcome.Succeeded, ctl.describe)(ctl.outcome)

    val edited = ids.copyRun(up.identifier.runDir, "lp-cand-mismatch-i")
    val completion = edited.resolve(IdentifierPublicationLayout.CompletionFile)
    val text = fileText(completion)
    val needle = "\"policyVersion\":\"" + V2 + "\""
    assertResult(1, text)(text.split(java.util.regex.Pattern.quote(needle), -1).length - 1)
    Files.write(completion, cands.utf8(text.replace(needle, "\"policyVersion\":\"" + V1 + "\"")))
    assertResult(Some(V1))(completionUpstreamPolicy(completion, "DBLP_EXTRACT"))
    assertResult(Set(Some(V2)))(labels(up.dblp.runDir).toSet)
    candidateRefusedBeforeAnyWrite(
      candidate(
        "lp-cand-mismatch",
        Vector(up.runs(0), up.runs(1), identifierRole(edited, up.identifier))
      ),
      "UPSTREAM_SET_INCONSISTENT"
    )
  }

  // ---- REAL_RAW_EXTRACT is not a downstream input in 4F ------------------------------------------

  private def dblpRunAs(label: String, evidence: EvidenceClass): DblpAdversarialSupport.Run = {
    val (root, input) =
      DblpAdversarialSupport.stage(
        label,
        "input.xml",
        DblpAdversarialSupport.document(dblpRecords*)
      )
    val params =
      DblpAdversarialSupport.paramsFor(root, input, snapshot = ids.DblpSnap, evidence = evidence)
    ids.requireSucceeded(DblpAdversarialSupport.runParams(root, params))
  }

  test(
    "the downstream DBLP evidence-class sets are unchanged: REAL_RESERIALIZED and SYNTHETIC only"
  ) {
    assertResult(Some(EvidenceClass.RealRawExtract))(EvidenceClass.fromWire("REAL_RAW_EXTRACT"))
    assertResult(Set("REAL_RESERIALIZED", "SYNTHETIC"))(
      UpstreamRoles.evidenceClasses(UpstreamRole.DblpExtract)
    )
    assertResult(Set("REAL_API_SAMPLE", "SYNTHETIC"))(
      UpstreamRoles.evidenceClasses(UpstreamRole.SourceNormalize)
    )
  }

  // Re-targeted at 4H H5 (phase-4h/07, H-2 and H-3 of phase-4h/00, next-slice-4h/06 A-1): a
  // REAL_RAW_EXTRACT J01 run is a valid upstream of an identifier run only. The 4F refusal became
  // SUCCEEDED; the candidate refusals below and the downstream evidence-set pin above are unchanged.

  /** The same OpenAlex lines declared REAL_API_SAMPLE, so no upstream class is SYNTHETIC. */
  private lazy val realClassSource: SourceAdversarialSupport.SRun = {
    val (root, input) =
      SourceAdversarialSupport.stage("lp-real-source", ids.utf8(oaLines.map(_ + "\n").mkString))
    val params = SourceAdversarialSupport.paramsFor(
      root,
      input,
      snapshot = ids.SourceSnap,
      evidence = SourceEvidenceClass.RealApiSample
    )
    ids.requireSucceeded(SourceAdversarialSupport.runParams(root, params))
  }

  private def upstreamOf(r: ids.IRun, role: String, field: String): Option[String] =
    ujson
      .read(fileText(ids.committed(r)))("upstreams")
      .arr
      .find(_("role").str == role)
      .map(_(field).str)

  private def manifestUpstreamClass(r: ids.IRun, role: String): Option[String] =
    ujson
      .read(fileText(r.runDir.resolve(IdentifierPipeline.RunManifestFile)))("upstreams")
      .arr
      .find(_("role").str == role)
      .map(_("evidenceClass").str)

  test(
    "an identifier run bound to a REAL_RAW_EXTRACT J01 run is SUCCEEDED (H-2), the raw class " +
      "recorded and the derived class REAL_SAMPLE_DERIVED (H-3)"
  ) {
    val raw = dblpRunAs("lp-raw-dblp", EvidenceClass.RealRawExtract)
    assertResult(Some("REAL_RAW_EXTRACT"))(
      DblpAdversarialSupport.str(DblpAdversarialSupport.manifest(raw), "evidenceClass")
    )
    val r = ids.runIdentifier("lp-raw-identifier", Vector(ids.up(raw), ids.up(realClassSource)))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(None, r.describe)(r.result.refusal)
    assertResult(Some(IdentifierEvidenceClass.RealSampleDerived), r.describe)(
      r.result.evidenceClass
    )
    assert(Files.exists(ids.committed(r)) && !Files.exists(ids.staged(r)))
    assert(r.result.identifierPublished)
    assert(ids.openIdentifier(r).isRight, ids.openIdentifier(r))
    // The upstream class is recorded as it is, in the completion and the manifest, with the run.
    assertResult(Some("REAL_RAW_EXTRACT"))(upstreamOf(r, "DBLP_EXTRACT", "evidenceClass"))
    assertResult(Some(raw.runId.value))(upstreamOf(r, "DBLP_EXTRACT", "runId"))
    assertResult(Some(V2))(upstreamOf(r, "DBLP_EXTRACT", "policyVersion"))
    assertResult(Some("REAL_API_SAMPLE"))(upstreamOf(r, "SOURCE_NORMALIZE", "evidenceClass"))
    assertResult(Some("REAL_RAW_EXTRACT"))(manifestUpstreamClass(r, "DBLP_EXTRACT"))
    assertResult(Some("REAL_SAMPLE_DERIVED"))(
      DblpAdversarialSupport.str(ids.outcomeFields(r), "evidenceClass")
    )
    // Identifier runs only: the public openDblpExtract still refuses the raw run (06 A-1).
    assert(
      PublicationGate
        .openDblpExtract(
          DblpAdversarialSupport.localFs,
          DblpAdversarialSupport.hadoopPath(raw.runDir),
          raw.runId,
          raw.snapshot
        )
        .isLeft
    )

    // The control: the same records under SYNTHETIC give the same observations, groups and
    // conflicts once each run's own RunIds are masked, so the class changes nothing but itself.
    val twin = dblpRunAs("lp-raw-twin", EvidenceClass.Synthetic)
    val ok =
      ids.runIdentifier("lp-raw-twin-identifier", Vector(ids.up(twin), ids.up(realClassSource)))
    assertResult(RunOutcome.Succeeded, ok.describe)(ok.outcome)
    assertResult(Some(IdentifierEvidenceClass.Synthetic), ok.describe)(ok.result.evidenceClass)
    assertResult(Some("SYNTHETIC"))(upstreamOf(ok, "DBLP_EXTRACT", "evidenceClass"))
    def outputs(i: ids.IRun, dblpRun: RunId): Map[String, Vector[String]] =
      ids.masked(i).map { case (k, v) => k -> v.map(_.replace(dblpRun.value, "<DBLP>")).sorted }
    assert(ids.observations(r).nonEmpty)
    assertResult(outputs(ok, twin.runId))(outputs(r, raw.runId))

    // With a SYNTHETIC source upstream the derived class is SYNTHETIC, whatever the DBLP class.
    val mixed = ids.runIdentifier("lp-raw-synthetic-source", Vector(ids.up(raw), ids.up(source)))
    assertResult(RunOutcome.Succeeded, mixed.describe)(mixed.outcome)
    assertResult(Some(IdentifierEvidenceClass.Synthetic), mixed.describe)(
      mixed.result.evidenceClass
    )
    assertResult(Some("REAL_RAW_EXTRACT"))(upstreamOf(mixed, "DBLP_EXTRACT", "evidenceClass"))
  }

  test(
    "a candidate run bound to a REAL_RAW_EXTRACT J01 run is REFUSED UPSTREAM_REFUSED, before any write"
  ) {
    val records = CandidateAdversarialFixtures.edgeDblp.map(cands.dblpRecord)
    def run(label: String, evidence: EvidenceClass) = {
      val (root, input) =
        DblpAdversarialSupport.stage(label, "input.xml", DblpAdversarialSupport.document(records*))
      val params =
        DblpAdversarialSupport.paramsFor(
          root,
          input,
          snapshot = cands.DblpSnap,
          evidence = evidence
        )
      ids.requireSucceeded(DblpAdversarialSupport.runParams(root, params))
    }
    def role(r: DblpAdversarialSupport.Run) =
      CandidateUpstreamRun(CandidateRole.DblpExtract, r.runDir, r.runId, r.snapshot)
    val raw = run("lp-cand-raw-dblp", EvidenceClass.RealRawExtract)
    candidateRefusedBeforeAnyWrite(
      candidate("lp-cand-raw", Vector(role(raw), up.runs(1), up.runs(2))),
      "UPSTREAM_REFUSED"
    )
    // The control: a SYNTHETIC twin passes the gates and is stopped only later, at the field check
    // against the identifier run's recorded DBLP run (another run ID), so the gate refused the class.
    val twin = run("lp-cand-raw-twin", EvidenceClass.Synthetic)
    candidateRefusedBeforeAnyWrite(
      candidate("lp-cand-raw-twin", Vector(role(twin), up.runs(1), up.runs(2))),
      "UPSTREAM_SET_INCONSISTENT"
    )
  }

  // Added at 4H H5 (phase-4h/07): the explicit candidate pin. H-2 widened the identifier set only.
  test(
    "the candidate DBLP evidence classes stay exactly REAL_RESERIALIZED and SYNTHETIC; only " +
      "identifier runs accept REAL_RAW_EXTRACT"
  ) {
    assertResult(Set("REAL_RESERIALIZED", "SYNTHETIC"))(
      CandidateUpstreams.evidenceClasses(CandidateRole.DblpExtract)
    )
    assertResult(Set("REAL_RESERIALIZED", "SYNTHETIC"))(
      UpstreamRoles.evidenceClasses(UpstreamRole.DblpExtract)
    )
    assertResult(Set("REAL_RESERIALIZED", "SYNTHETIC", "REAL_RAW_EXTRACT"))(
      UpstreamRoles.identifierEvidenceClasses(UpstreamRole.DblpExtract)
    )
    assert(!CandidateUpstreams.evidenceClasses(CandidateRole.DblpExtract)("REAL_RAW_EXTRACT"))
  }
}
