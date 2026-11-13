package scholarchain.storage.fixture

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.SyntheticFixture as F

class SyntheticFixtureSpec extends AnyFunSuite {

  private def lines(name: String): Vector[String] =
    TestSupport.readText(TestSupport.testResource("phase7a/fixture/" + name)).linesIterator.toVector

  private def decodeAll[A](name: String, codec: WireCodec[A]): Vector[A] =
    lines(name).map(l => codec.read(l).fold(e => fail(name + ": " + e.mkString("; ")), identity))

  test("every fixture file equals the builder output byte for byte") {
    val mismatches = F.files.flatMap { case (path, text) => TestSupport.goldenMismatch(path, text) }
    assert(mismatches.isEmpty, mismatches.mkString("\n"))
  }

  test("the stored fixture decodes through the core codecs into the builder's records") {
    assert(decodeAll("works.jsonl", WorkRecord) == F.works)
    assert(decodeAll("researchers.jsonl", CanonicalResearcher) == F.researchers)
    assert(decodeAll("authorships.jsonl", AuthorshipRecord) == F.authorships)
    assert(decodeAll("coauthor-edges.jsonl", CoauthorEdge) == Vector(F.edge))
    assert(decodeAll("supporting-works.jsonl", SupportingWorks) == Vector(F.supportingWorks))
    assert(decodeAll("evidence.jsonl", EvidenceItem) == Vector(F.edgeEvidence, F.textEvidence))
    assert(decodeAll("evidence-bundles.jsonl", EvidenceBundle) == Vector(F.bundle))
    val counts = SuppliedGraphCounts.read(
      TestSupport.readText(TestSupport.testResource("phase7a/fixture/graph-counts.json"))
    )
    assert(counts == Right(F.graphCounts))
  }

  test("every source key is clearly synthetic") {
    assert(F.workSpecs.forall(_.recordId.startsWith("synthetic/phase7a/")))
    assert(Vector(F.alpha, F.beta, F.delta).forall(_.key.startsWith("synthetic/phase7a/")))
    val sources =
      (F.works.map(_.provenance) ++ F.researchers.map(_.provenance) ++ Vector(F.edge.provenance))
        .flatMap(_.sources)
    assert(
      sources.nonEmpty && sources.forall(s =>
        s.recordId.startsWith("synthetic/phase7a/") && s.snapshot == F.Snapshot
      )
    )
    assert(F.works.forall(_.title.startsWith("Synthetic")))
  }

  test("explicit window, schema revision, run ID and resolution-policy revision") {
    assert(F.window.startYear == 2020 && F.window.endYear == 2022)
    assert(F.runId.value.startsWith("run-"))
    assert(F.edge.policyVersion == F.ResolutionPolicy)
    assert((F.works.map(_.provenance) :+ F.edge.provenance).forall(_.runId == F.runId))
    assert(
      (F.works.map(_.provenance) :+ F.edge.provenance)
        .forall(_.policyVersion.contains(F.ResolutionPolicy))
    )
    val descriptor = TestSupport.readText(TestSupport.testResource("phase7a/fixture/fixture.json"))
    Vector(F.runId.value, F.Snapshot, F.SchemaRevision, F.ResolutionPolicy).foreach(v =>
      assert(descriptor.contains(v))
    )
  }

  test("a repeated collaboration: at least two joint works inside the window") {
    val joint = F.works.filter { w =>
      val authors = F.authorships.filter(_.workId == w.workId).flatMap(_.researcherId).toSet
      authors.contains(F.edge.researcherA) && authors.contains(F.edge.researcherB)
    }
    assert(joint.size >= 2)
    assert(joint.flatMap(_.year).forall(y => y >= F.window.startYear && y <= F.window.endYear))
    assert(F.edge.jointPublicationCount == joint.size.toLong)
  }

  test("the unresolved mention is kept as mention evidence with no resolved identity") {
    val u = F.unresolvedAuthorship
    assert(u.researcherId.isEmpty)
    assert(u.resolution.contains(MatchOutcome.Unresolved))
    val mention = F.works.flatMap(_.authors).find(_.mentionId == u.mentionId).get
    assert(mention.rawName == F.unresolvedRawName)
    assert(mention.sourceAuthorIds.isEmpty)
    assert(!F.researchers.exists(_.displayName == F.unresolvedRawName))
  }

  test("one isolated researcher has no coauthor edge") {
    val endpoints = Set(F.edge.researcherA, F.edge.researcherB)
    val isolated = F.researchers.map(_.researcherId).filterNot(endpoints.contains)
    assert(isolated == Vector(F.researcherId(F.delta)))
  }

  test("the edge uses core identity and points to its complete supporting-work set") {
    assert(PairOrder.isCanonical(F.edge.researcherA.value, F.edge.researcherB.value))
    assert(
      StableIds.coauthorEdgeId(
        F.edge.researcherA,
        F.edge.researcherB,
        F.window,
        F.ResolutionPolicy
      ) == Right(F.edge.edgeId)
    )
    assert(F.edge.supportingWorksPointer.contains(F.supportingWorksArtifact.pointer))
    assert(F.supportingWorks.workIds.size.toLong == F.edge.jointPublicationCount)
    assert(F.supportingWorks.workIds == Vector(F.workId(F.work1), F.workId(F.work2)))
  }

  test("supplied graph counts are validated, not computed") {
    assert(GraphCountCheck.problems(F.graphCounts, F.graphInput).isEmpty)
  }

  test("the semantic document is content-addressed through core chunkId and textHash") {
    assert(F.documentTextHash == IdHash.textHash(F.documentText))
    assert(
      StableIds.chunkId(
        F.researcherId(F.alpha).value,
        F.Snapshot,
        F.DocumentType,
        None,
        F.documentTextHash
      ) ==
        Right(F.chunkId)
    )
    assert(F.textEvidence.provenance.textHash.contains(F.documentTextHash))
  }

  test("synthetic vectors are deterministic, finite, of fixed dimension and not zero") {
    F.vectorSeeds.foreach { seed =>
      val v = F.syntheticVector(seed)
      assert(v == F.syntheticVector(seed))
      assert(v.size == F.VectorDimension)
      assert(v.forall(x => !x.isNaN && !x.isInfinite && x >= -1.0 && x <= 0.875))
      assert(v.exists(_ != 0.0))
    }
    assert(F.syntheticVector(F.vectorSeeds(0)) != F.syntheticVector(F.vectorSeeds(1)))
  }

  test("the evidence bundle uses core identity") {
    assert(
      StableIds.evidenceBundleId(
        F.queryId,
        Vector(F.edgeEvidence.evidenceId, F.textEvidence.evidenceId)
      ) ==
        Right(F.bundle.bundleId)
    )
  }
}
