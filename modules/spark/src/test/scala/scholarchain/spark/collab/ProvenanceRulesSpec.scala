package scholarchain.spark.collab

import org.scalatest.funsuite.AnyFunSuite

/** Mapping label and policy rules (record 15, N2), evidence class and note (N1), and duplicate path
  * queries (N6). Pure functions; no Spark session.
  */
class ProvenanceRulesSpec extends AnyFunSuite {

  private val fixture = MappingProvenance(
    kind = MentionMapping.KindFixture,
    label = MentionMapping.FixtureLabel,
    policyVersion = MentionMapping.FixtureLabel,
    policySha256 = None,
    evidenceClass = "SYNTHETIC",
    mappingRunId = "run-00000000000000000000000000060602",
    boundUpstreamRunId = "run-00000000000000000000000000060601",
    boundSnapshot = "s"
  )

  private val resolution = fixture.copy(
    kind = MentionMapping.KindResolution,
    label = MentionMapping.ProductionPolicyLabel,
    policyVersion = MentionMapping.ProductionPolicyLabel,
    policySha256 = Some(MentionMapping.ProductionPolicySha256),
    evidenceClass = "REAL_SAMPLE"
  )

  test("N2: a FIXTURE mapping needs the fixture label and policyVersion and no production sha256") {
    assertResult(None)(MentionMapping.labelProblem(fixture))
    val bad = Vector(
      fixture.copy(label = MentionMapping.ProductionPolicyLabel),
      fixture.copy(label = "other-fixture"),
      fixture.copy(policyVersion = MentionMapping.ProductionPolicyLabel),
      fixture.copy(policySha256 = Some(MentionMapping.ProductionPolicySha256)),
      fixture.copy(evidenceClass = "REAL_RESERIALIZED")
    )
    bad.foreach(p => assert(MentionMapping.labelProblem(p).isDefined, p.toString))
  }

  test("N2: a RESOLUTION mapping needs researcher-resolution-v1 and the accepted policy sha256") {
    assertResult(None)(MentionMapping.labelProblem(resolution))
    val bad = Vector(
      resolution.copy(label = MentionMapping.FixtureLabel),
      resolution.copy(policyVersion = "researcher-resolution-v2"),
      resolution.copy(policySha256 = None),
      resolution.copy(policySha256 = Some("sha256:" + ("0" * 64))),
      resolution.copy(kind = "OTHER")
    )
    bad.foreach(p => assert(MentionMapping.labelProblem(p).isDefined, p.toString))
  }

  private def input(kind: String, evidenceClass: String) =
    InputProvenance(kind, None, None, None, "run-x", "s", "DBLP", evidenceClass, None, "p", "u")

  test("N1: evidence class and note follow the input's own class; synthetic is never called real") {
    val synthExport = input(InputProvenance.KindJ09Export, "SYNTHETIC")
    assertResult("SYNTHETIC")(CollabGraph.evidenceClassOf(synthExport, fixture))
    val note = CollabGraph.evidenceNoteOf(synthExport, fixture)
    assert(!note.toLowerCase.contains("real-derived") && !note.contains("real mention"), note)
    assert(note.contains("evidence class SYNTHETIC"), note)

    val realExport = input(InputProvenance.KindJ09Export, "REAL_RESERIALIZED")
    assertResult("SYNTHETIC_DERIVED")(CollabGraph.evidenceClassOf(realExport, fixture))
    assert(CollabGraph.evidenceNoteOf(realExport, fixture).contains("not real integration"))
    assertResult("REAL_SAMPLE_DERIVED")(CollabGraph.evidenceClassOf(realExport, resolution))
    assertResult("SYNTHETIC")(
      CollabGraph.evidenceClassOf(input(InputProvenance.KindFlatSynthetic, "SYNTHETIC"), fixture)
    )
  }

  test("N6: duplicate path queries are refused by the configuration check") {
    val base = KnownGraph.config("run-00000000000000000000000000060695", "cp")
    assertResult(None)(CollabGraph.validateConfig(base))
    val dup = base.copy(pathQueries = base.pathQueries ++ base.pathQueries.take(1))
    assert(CollabGraph.validateConfig(dup).exists(_.contains("path queries must be distinct")))
  }

  test("F3: a RESOLUTION mapping must carry a real evidence class; SYNTHETIC is refused") {
    assert(MentionMapping.labelProblem(resolution.copy(evidenceClass = "SYNTHETIC")).isDefined)
    assert(MentionMapping.labelProblem(resolution.copy(evidenceClass = "synthetic")).isDefined)
    assertResult(None)(MentionMapping.labelProblem(resolution.copy(evidenceClass = "REAL_SAMPLE")))
  }

  test("C: the integration level is never 'integrated' while gates are open") {
    assertResult("FIXTURE")(CollabGraph.integrationLevelOf("SYNTHETIC"))
    assertResult("SYNTHETIC_DERIVED")(CollabGraph.integrationLevelOf("SYNTHETIC_DERIVED"))
    assertResult("NARROW_REAL_INPUT")(CollabGraph.integrationLevelOf("REAL_SAMPLE_DERIVED"))
    assertResult(Vector("G1", "G2", "G3", "G4", "G5", "G6"))(CollabModel.OpenGates)
    assert(CollabModel.IncompleteWorkRuleStatus.contains("NOT_ACCEPTED_REAL_DATA_POLICY"))
    Vector("R1", "R2", "R3", "R4", "R5", "R6").foreach(r =>
      assert(CollabModel.IncompleteWorkRuleDetail.contains(r + ":"), r)
    )
    assert(!CollabModel.IncompleteWorkRuleDetail.contains("pending human confirmation"))
  }
}
