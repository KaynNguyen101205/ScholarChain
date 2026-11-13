package scholarchain.storage.s3

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.common.*
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport

class ArtifactKeysSpec extends AnyFunSuite {

  test("an artifact pointer names a stable identity and parses back") {
    val id = F.supportingWorksArtifact
    assert(id.pointer == "scholarchain-artifact://graph/coauthor-supporting-works/window=2020-2022")
    assert(ArtifactId.fromPointer(id.pointer) == Right(id))
  }

  test("malformed pointers and names are rejected") {
    assert(ArtifactId.fromPointer("s3://bucket/key").isLeft)
    assert(ArtifactId.fromPointer("scholarchain-artifact://nowhere/x").isLeft)
    assert(ArtifactId.fromPointer("scholarchain-artifact://graph/").isLeft)
    assert(ArtifactId.create(LogicalZone.Graph, "../escape").isLeft)
    assert(ArtifactId.create(LogicalZone.Graph, "a//b").isLeft)
    assert(ArtifactId.create(LogicalZone.Graph, "white space").isLeft)
  }

  test("a version key separates the stable name from the run-specific version") {
    val key = ArtifactKeys.artifactRelativeKey(
      F.coauthorEdgesArtifact,
      F.SchemaRevision,
      F.runId,
      "part-00000.jsonl"
    )
    assert(
      key == "coauthor-edges/window=2020-2022/schema=storage-fixture-v1/run=" + F.runId.value + "/part-00000.jsonl"
    )
    assert(key.startsWith(F.coauthorEdgesArtifact.name + "/"))
    val ref = ArtifactKeys.ref(TestSupport.zones, LogicalZone.Graph, key)
    assert(ref == ObjectRef("local-fixture-bucket", "zone-graph/" + key))
  }

  test("manifest and completion pointer keys live in the reports zone, per run") {
    assert(
      ArtifactKeys.manifestRelativeKey(F.runId) == "runs/run=" + F.runId.value + "/manifest.json"
    )
    assert(
      ArtifactKeys.completionRelativeKey(F.runId) == "runs/run=" + F.runId.value + "/_COMPLETE.json"
    )
  }
}
