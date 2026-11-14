package scholarchain.spark.collab

import org.apache.spark.sql.{Dataset, SparkSession}
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.WireValue._
import scholarchain.spark.collab.CollabTestSupport._

/** Record 23 part C: a real-input run must not silently apply the fixture incomplete-work rule. The
  * input here is the SYNTHETIC known graph RELABELLED as real (REAL_RESERIALIZED), with a test-only
  * RESOLUTION mapping stub: it exercises the gate only and is no evidence of anything real. The
  * production `ResolutionMappingSource` meets the same gate (`ResolutionMappingSourceSpec`).
  */
class RealInputGateSpec extends AnyFunSuite with LocalSparkSuite {

  private lazy val dir = freshDir("realinput")

  /** Test-only stand-in for the pending ResolutionMappingSource: fixture rows, production labels.
    */
  private final case class ResolutionStub(rowsSeq: Vector[MappingRow]) extends MentionMapping {
    val provenance: MappingProvenance = MappingProvenance(
      kind = MentionMapping.KindResolution,
      label = MentionMapping.ProductionPolicyLabel,
      policyVersion = MentionMapping.ProductionPolicyLabel,
      policySha256 = Some(MentionMapping.ProductionPolicySha256),
      evidenceClass = "REAL_SAMPLE",
      mappingRunId = KnownGraph.MappingRunId,
      boundUpstreamRunId = KnownGraph.UpstreamRunId,
      boundSnapshot = KnownGraph.Snapshot
    )
    def rows(spark: SparkSession): Dataset[MappingRow] = {
      import spark.implicits._
      spark.createDataset(rowsSeq)
    }
  }

  private def realInput = {
    val in = KnownGraph.inputOf(spark, KnownGraph.Core :+ KnownGraph.W7)
    in.copy(provenance =
      in.provenance.copy(kind = InputProvenance.KindJ09Export, evidenceClass = "REAL_RESERIALIZED")
    )
  }

  private val stub = ResolutionStub(KnownGraph.mappingRows(KnownGraph.Core :+ KnownGraph.W7))

  private def cfg(authorized: Boolean) =
    KnownGraph
      .config("run-00000000000000000000000000060696", dir.resolve("cp").toString)
      .copy(authorizeFixtureRuleOnRealInput = authorized)

  test("without the explicit authorization, real input under the fixture rule is refused") {
    val r = CollabGraph.build(spark, realInput, stub, cfg(authorized = false))
    assertResult(Left(CollabRefusal.FixtureRuleOnRealInput))(r.left.map(_.code))
    assert(r.left.get.detail.contains("FX-COMPLETE-WORK-1"))
  }

  test("with the authorization the run is stamped NARROW_REAL_INPUT with its limitations") {
    val built = ok(CollabGraph.build(spark, realInput, stub, cfg(authorized = true)))
    assertResult("REAL_SAMPLE_DERIVED")(built.evidenceClass)
    assert(built.invariantsPassed, built.invariants.filterNot(_.passed).mkString("\n"))
    val WObject(block) = CollabOutputs.integrationBlock(built)
    val b = block.toMap
    assertResult(WString("NARROW_REAL_INPUT"))(b("integrationLevel"))
    assertResult(WBool(true))(b("fixtureRuleOnRealInputAuthorized"))
    assertResult(WArray(CollabModel.OpenGates.map(WString)))(b("openGates"))
    val WArray(limits) = b("limitations")
    assertResult(CollabModel.NarrowRealInputLimitations.map(WString))(limits)
    assert(!b.values.exists {
      case WString(v) => v.toLowerCase.contains("integrated analytics")
      case _          => false
    })
  }

  private def inputOfClass(evidenceClass: String) = {
    val in = KnownGraph.inputOf(spark, KnownGraph.Core :+ KnownGraph.W7)
    in.copy(provenance =
      in.provenance.copy(kind = InputProvenance.KindJ09Export, evidenceClass = evidenceClass)
    )
  }

  test("N4: a RESOLUTION mapping without the authorization is refused whatever the input class") {
    Vector("SYNTHETIC", "REAL_RESERIALIZED").foreach { cls =>
      val r = CollabGraph.build(spark, inputOfClass(cls), stub, cfg(authorized = false))
      assertResult(Left(CollabRefusal.FixtureRuleOnRealInput), cls)(r.left.map(_.code))
    }
  }

  test(
    "N4: an input class that gives no claimable evidence class is refused as EVIDENCE_UNCLASSIFIED"
  ) {
    // A RESOLUTION mapping over input of an unknown class: evidence class UNCLASSIFIED.
    val r = CollabGraph.build(spark, inputOfClass("OTHER"), stub, cfg(authorized = true))
    assertResult(Left(CollabRefusal.EvidenceUnclassified))(r.left.map(_.code))
    assertResult("UNCLASSIFIED")(
      CollabGraph.evidenceClassOf(inputOfClass("OTHER").provenance, stub.provenance)
    )
  }
}
