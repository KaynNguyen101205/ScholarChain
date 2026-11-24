package scholarchain.rag.embedding

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.SourceType
import scholarchain.storage.embedding.LogicalIndex

import RagEmbeddingTestSupport._

/** The frozen fixture p8-l1-fixture-v1 (record 002 section 2) and model configurations A, C, D. */
class FixtureAndConfigurationsSpec extends AnyFunSuite {

  private val fixtureSha = "9eb9f3816e7e93781b8a42540f1f0786591f4edd2e93e89c6fc9ab5063d8b4e2"

  // Fingerprint IDs computed by an independent implementation of storage's documented encoding.
  private val fpA = "efp1-17dabe1524521ee3ccf820793bde324d439ba047d74ae7966d4e3f0cba526384"
  private val fpB = "efp1-c646434a7880aa71234f7eb636e83a59163974065730e2eb55cf9a5c697ecaa0"
  private val fpC = "efp1-dc798d2d1992c4eacde824d094405446369a7b5f1db078004a9afee0ad190be3"

  test("the bundled fixture has the pinned SHA-256 and loads") {
    val bytes = right(FixtureV1.resourceBytes())
    assert(FixtureV1.sha256Hex(bytes) == fixtureSha)
    assert(FixtureV1.ExpectedSha256 == fixtureSha)
    val f = fixture
    assert(f.fixtureId == "p8-l1-fixture-v1")
    assert(f.sha256 == fixtureSha)
  }

  test("six units: one per logical index for units 1-5, unit 6 an exact duplicate of unit 1") {
    val f = fixture
    assert(f.units.map(_.number) == (1 to 6).toVector)
    assert(f.units.take(5).map(_.input.logicalIndex) == LogicalIndex.all)
    assert(f.units(5).input == f.units(0).input)
    assert(f.units(5).sourceRecordId == f.units(0).sourceRecordId)
    val units = fixtureUnits(runId(0xa))
    assert(units.map(_.unitNumber) == (1 to 6).toVector, "each unit is exactly one chunk")
    assert(units(5).workUnit == units(0).workUnit)
    assert(units.map(_.workUnit).distinct.size == 5)
    units.foreach(u => assert(u.workUnit.problems.isEmpty, u.workUnit.problems))
  }

  test("work units carry synthetic provenance, policies, local source pointers and IDs") {
    val run = runId(0xa)
    fixtureUnits(run).foreach { fu =>
      val u = fu.workUnit
      assert(u.renderPolicyVersion == "render-v1")
      assert(u.chunkPolicyVersion == "chunk-v1")
      assert(u.chunkOrdinal == 0)
      assert(u.provenance.runId == run)
      assert(u.provenance.producer == "rag-embedding-render")
      assert(u.provenance.policyVersion.contains("render-v1"))
      assert(u.provenance.textHash.contains(u.contentRevision))
      assert(u.provenance.sources.map(_.sourceType) == Vector(SourceType.ScholarchainDerived))
      assert(u.provenance.sources.map(_.snapshot) == Vector("p8-l1-fixture-v1"))
      assert(u.sourcePointer.startsWith("local-fixture:p8-l1-fixture-v1/synthetic-"))
      val ids = u.researcherIds.map(_.value) ++ u.workIds.map(_.value) ++ u.topicIds.map(_.value) ++
        u.institutionIds.map(_.value)
      ids.foreach(id => assert(id.matches("sc[rwti]1:0{31}[1-3]"), "synthetic ID " + id))
      assert(u.timeWindow.isDefined)
    }
    val byIndex = fixtureUnits(run).take(5).map(u => u.workUnit.logicalIndex -> u.workUnit).toMap
    assert(
      byIndex(LogicalIndex.CollaborationCommunity).communityIds == Vector("synthetic-community-c1")
    )
    assert(byIndex(LogicalIndex.CollaborationPath).researcherIds.size == 3)
    assert(
      byIndex(LogicalIndex.PaperAbstract).timeWindow.map(w => (w.startYear, w.endYear)) == Some(
        (2018, 2018)
      )
    )
  }

  test("the fixture text is synthetic and labeled so") {
    val raw = new String(right(FixtureV1.resourceBytes()), StandardCharsets.UTF_8)
    assert(raw.contains("SYNTHETIC FIXTURE"))
    assert(raw.contains("no real abstract"))
    assert(raw.forall(_ < 128), "the fixture is ASCII")
    fixtureUnits(runId(1)).foreach { u =>
      assert(
        u.workUnit.text.contains("Synthetic") && u.workUnit.text.contains("ictional") ||
          u.workUnit.text.contains("Invented")
      )
    }
  }

  test("fixture input order does not change the work units") {
    val f = fixture
    val reordered = f.copy(units = f.units.reverse)
    val a = right(FixtureV1.workUnits(f, runId(1))).map(_.workUnit).toSet
    val b = right(FixtureV1.workUnits(reordered, runId(1))).map(_.workUnit).toSet
    assert(a == b)
  }

  test("altered fixture bytes are refused by the hash check and the strict parser") {
    val bytes = right(FixtureV1.resourceBytes())
    val text = new String(bytes, StandardCharsets.UTF_8)
    val altered = text.replace("Synthetic Researcher R2", "Synthetic Researcher RX")
    assert(
      left(FixtureV1.loadBytes(altered.getBytes(StandardCharsets.UTF_8))).head.contains("SHA-256")
    )
    val unknownKey = text.replaceFirst("\"unit\": 1,", "\"unit\": 1, \"extra\": true,")
    assert(
      left(FixtureV1.parse(unknownKey.getBytes(StandardCharsets.UTF_8))).head
        .contains("unknown key")
    )
    val badId = text.replaceFirst("scr1:00000000000000000000000000000001", "scr1:XYZ")
    assert(
      left(FixtureV1.parse(badId.getBytes(StandardCharsets.UTF_8))).head.contains("researcherId")
    )
    val wrongIndex = text.replaceFirst(
      "\"logicalIndex\": \"researcher-profile-v1\"",
      "\"logicalIndex\": \"paper-abstract-v1\""
    )
    assert(
      left(FixtureV1.parse(wrongIndex.getBytes(StandardCharsets.UTF_8))).head
        .contains("does not match")
    )
    assert(
      left(FixtureV1.parse("not json".getBytes(StandardCharsets.UTF_8))).head
        .contains("not valid JSON")
    )
  }

  test("configurations A, C and D match record 002 exactly") {
    import ModelConfigurations._
    import LogicalIndex._
    def model(c: ModelConfiguration, i: LogicalIndex) = (c.models(i).spec, c.models(i).fault)
    LogicalIndex.all.foreach { i =>
      assert(model(A, i) == (FakeModelSpec("fake-hash-a", "1", 8), FaultMode.Off))
      val expectedC =
        if (i == TopicInstitutionSummary) FakeModelSpec("fake-hash-a", "1", 8)
        else FakeModelSpec("fake-hash-b", "1", 8)
      assert(model(C, i) == (expectedC, FaultMode.Off))
      if (i == ResearcherProfile)
        assert(model(D, i) == (FakeModelSpec("fake-hash-c", "1", 8), FaultMode.WrongDimension(16)))
      else assert(model(D, i) == model(C, i))
      Vector(A, C, D).foreach { c =>
        assert(c.fingerprint(i).dimension == 8)
        assert(c.fingerprint(i).distanceMetric.wire == "cosine")
        assert(c.fingerprint(i).provider == "fake")
      }
    }
    assert(ModelConfigurations.all.map(_.name) == Vector("A", "C", "D"))
    assert(ModelConfigurations.named("B").isEmpty)
  }

  test("configuration fingerprint IDs: same dimension, different IDs, pinned values") {
    import ModelConfigurations._
    import LogicalIndex._
    LogicalIndex.all.foreach { i =>
      assert(A.fingerprint(i).id == fpA)
      assert(C.fingerprint(i).id == (if (i == TopicInstitutionSummary) fpA else fpB))
      assert(
        D.fingerprint(i).id ==
          (if (i == ResearcherProfile) fpC else if (i == TopicInstitutionSummary) fpA else fpB)
      )
    }
    assert(Set(fpA, fpB, fpC).size == 3)
    assert(A.fingerprint(ResearcherProfile).dimension == C.fingerprint(ResearcherProfile).dimension)
    assert(A.providers().values.forall(_.callCount == 0))
  }
}
