package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import GraphExportTestSupport.*

// The J09 evidence-class pin (12 section 2.3, D-J2). GraphExportUpstream.EvidenceClasses is the
// explicit {REAL_RESERIALIZED, SYNTHETIC, REAL_RAW_EXTRACT}, read only by J09's opener. Every other
// set stays as it was, and this spec pins each one, beside the unchanged DblpRawExtractEvidenceSpec,
// IdentifierSourcePairingSpec and SourceEvidencePinSpec. SYNTHETIC and REAL_RAW_EXTRACT runs of the
// tracked seed fixture; the raw-extract run is labelled so only to exercise the class rule.
class GraphExportEvidencePinSpec extends AnyFunSuite {

  private val three = Set("REAL_RESERIALIZED", "SYNTHETIC", "REAL_RAW_EXTRACT")
  private val pinned = Set("REAL_RESERIALIZED", "SYNTHETIC")

  test("J09 accepts exactly {REAL_RESERIALIZED, SYNTHETIC, REAL_RAW_EXTRACT}") {
    assertResult(three)(GraphExportUpstream.EvidenceClasses)
  }

  test("every other evidence-class set is unchanged") {
    assertResult(pinned)(UpstreamRoles.evidenceClasses(UpstreamRole.DblpExtract))
    assertResult(Set("REAL_API_SAMPLE", "SYNTHETIC"))(
      UpstreamRoles.evidenceClasses(UpstreamRole.SourceNormalize)
    )
    assertResult(three)(UpstreamRoles.identifierEvidenceClasses(UpstreamRole.DblpExtract))
    assertResult(Set("REAL_API_SAMPLE", "SYNTHETIC"))(
      UpstreamRoles.identifierEvidenceClasses(UpstreamRole.SourceNormalize)
    )
    assertResult(pinned)(CandidateUpstreams.evidenceClasses(CandidateRole.DblpExtract))
    assertResult(Set("REAL_API_SAMPLE", "SYNTHETIC"))(
      CandidateUpstreams.evidenceClasses(CandidateRole.SourceNormalize)
    )
  }

  private lazy val raw =
    dblpRun("pin-raw", evidence = EvidenceClass.RealRawExtract)

  test("a REAL_RAW_EXTRACT run: J09's opener accepts it; the pinned readers still refuse it") {
    val r = raw
    val fs = PipelineTestSupport.localFileSystem
    val dir = PipelineTestSupport.hadoopPath(r.runDir)
    val opened = PublicationGate.openDblpRunForExport(fs, dir, r.runId, label)
    assert(opened.isRight, opened)
    assertResult("REAL_RAW_EXTRACT")(opened.toOption.get.evidenceClass)
    assertResult(Some(PublicationRefusal.OutcomeNotSucceeded))(
      reasonOf(PublicationGate.openDblpExtract(fs, dir, r.runId, label))
    )
    assertResult(Some(PublicationRefusal.OutcomeNotSucceeded))(
      reasonOf(PublicationGate.openUpstream(fs, UpstreamRole.DblpExtract, dir, r.runId, label))
    )
    val outcome = text(r.runDir.resolve(DblpPipeline.RunOutcomeFile))
    assert(RunOutcomeReader.dblp(outcome, r.runId, label).isLeft)
    assertResult(Right("REAL_RAW_EXTRACT"))(
      RunOutcomeReader.dblpAccepting(outcome, r.runId, label, GraphExportUpstream.EvidenceClasses)
    )
  }

  test("an export of a REAL_RAW_EXTRACT run carries that class") {
    val e = runExportOf("pin-raw-export", raw)
    assertResult(RunOutcome.Succeeded, e.detail)(e.outcome)
    assertResult(Some("REAL_RAW_EXTRACT"))(e.evidenceClass)
    assertResult("REAL_RAW_EXTRACT")(published(e).manifest.content.evidenceClass.wire)
  }

  test("a class outside the J09 set is refused by its opener: OUTCOME_NOT_SUCCEEDED") {
    val r = dblpRun("pin-other")
    Vector("REAL_API_SAMPLE", "REAL_SAMPLE_DERIVED", "UNKNOWN").foreach { other =>
      val copy = copyUpstream(r, "pin-other-copy")
      editOutcome(copy)(setField("evidenceClass", str(other)))
      val opened = PublicationGate.openDblpRunForExport(
        PipelineTestSupport.localFileSystem,
        PipelineTestSupport.hadoopPath(copy),
        r.runId,
        label
      )
      assertResult(Some(PublicationRefusal.OutcomeNotSucceeded), other)(reasonOf(opened))
    }
  }
}
