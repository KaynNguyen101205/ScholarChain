package scholarchain.storage.s3

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport

class S3RunReaderSpec extends AnyFunSuite {

  private val zones = TestSupport.zones

  private def published(): (InMemoryObjectStore, S3RunReader, PublishedRun) = {
    val store = new InMemoryObjectStore
    val report = new S3RunPublisher(store, zones, TestSupport.timing().retrier).publish(F.plan())
    assert(report.published)
    val reader = new S3RunReader(store, zones)
    (store, reader, reader.open(F.runId).toOption.get)
  }

  test("golden: the run manifest, the completion pointer and the object key listing") {
    val (store, _, run) = published()
    val manifest = F.plan().manifest.toOption.get
    assert(run.manifest == manifest)
    val keys = store.snapshot.map { case (ref, content) =>
      ref.key + " " + content.checksum + "\n"
    }.mkString
    val mismatches = Vector(
      TestSupport.goldenMismatch(
        "phase7a/golden/s3/run-manifest.json",
        manifest.bytes.decodeUtf8.toOption.get
      ),
      TestSupport.goldenMismatch(
        "phase7a/golden/s3/completion-pointer.json",
        run.pointer.bytes.decodeUtf8.toOption.get
      ),
      TestSupport.goldenMismatch("phase7a/golden/s3/object-keys.txt", keys)
    ).flatten
    assert(mismatches.isEmpty, mismatches.mkString("\n"))
  }

  test(
    "a reader opens a run only through its completion pointer and verifies the manifest checksum"
  ) {
    val (_, _, run) = published()
    assert(run.pointer.manifestChecksum == run.manifest.bytes.checksum)
    assert(run.pointer.artifactCount == run.manifest.artifacts.size.toLong)
    val other = RunId.format(Array.fill[Byte](16)(7)).toOption.get
    val (_, reader, _) = published()
    assert(reader.open(other).left.toOption.get.contains("no completion pointer"))
  }

  test("every artifact read is checked against the manifest checksum") {
    val (store, reader, run) = published()
    val works = ArtifactId.create(LogicalZone.Curated, "works").toOption.get
    assert(reader.read(run, works) == Right(ByteContent.utf8(F.file("works.jsonl"))))
    val entry = run.manifest.find(works).get
    store.replaceOutOfBand(
      ArtifactKeys.ref(zones, entry.zone, entry.relativeKey),
      ByteContent.utf8("tampered\n")
    )
    assert(reader.read(run, works).left.toOption.get.startsWith("checksum mismatch"))
  }

  test("a tampered manifest makes the run unreadable") {
    val (store, reader, _) = published()
    val ref =
      ArtifactKeys.ref(zones, LogicalZone.Reports, ArtifactKeys.manifestRelativeKey(F.runId))
    store.replaceOutOfBand(ref, ByteContent.utf8("{}\n"))
    assert(reader.open(F.runId).left.toOption.get.startsWith("manifest checksum"))
  }

  test("the edge's evidence pointer resolves to its complete supporting-work set") {
    val (_, reader, run) = published()
    val resolved = reader.resolveSupportingWorks(run, F.edge)
    assert(resolved == Right(Vector(F.workId(F.work1), F.workId(F.work2))))
    val resolvedWorks = F.works.filter(w => resolved.toOption.get.contains(w.workId))
    assert(resolvedWorks.size.toLong == F.edge.jointPublicationCount)
    assert(
      resolvedWorks.flatMap(_.year).sorted == Vector(
        F.edge.firstCollaborationYear,
        F.edge.lastCollaborationYear
      )
    )
  }

  test(
    "an edge produced by another run does not resolve in this run, even with an equal-size set"
  ) {
    val (_, reader, run) = published()
    val e = F.edge
    val run2 = RunId
      .format(IdHash.sha256(Utf8.encode("synthetic/phase7a/run-2")).take(RunId.ByteLength))
      .toOption
      .get
    val fromRun2 = CoauthorEdge
      .create(
        e.edgeId,
        e.researcherA,
        e.researcherB,
        e.windowStartYear,
        e.windowEndYear,
        e.jointPublicationCount,
        e.firstCollaborationYear,
        e.lastCollaborationYear,
        e.representativeWorkIds,
        e.supportingWorksPointer,
        None,
        e.policyVersion,
        F.provenanceWith(Vector(F.work1.recordId, F.work2.recordId), run = run2)
      )
      .toOption
      .get
    val refused = reader.resolveSupportingWorks(run, fromRun2)
    assert(refused.left.toOption.exists(_.contains("was produced by run " + run2.value)), refused)
  }

  test("an edge whose count disagrees with its supporting set does not resolve") {
    val (_, reader, run) = published()
    val e = F.edge
    val wrong = CoauthorEdge
      .create(
        e.edgeId,
        e.researcherA,
        e.researcherB,
        e.windowStartYear,
        e.windowEndYear,
        3L,
        e.firstCollaborationYear,
        e.lastCollaborationYear,
        e.representativeWorkIds,
        e.supportingWorksPointer,
        None,
        e.policyVersion,
        e.provenance
      )
      .toOption
      .get
    assert(
      reader.resolveSupportingWorks(run, wrong).left.toOption.get.contains("has 2 supporting works")
    )
    val dangling = CoauthorEdge
      .create(
        e.edgeId,
        e.researcherA,
        e.researcherB,
        e.windowStartYear,
        e.windowEndYear,
        e.jointPublicationCount,
        e.firstCollaborationYear,
        e.lastCollaborationYear,
        e.representativeWorkIds,
        Some("scholarchain-artifact://graph/no-such-artifact"),
        None,
        e.policyVersion,
        e.provenance
      )
      .toOption
      .get
    assert(reader.resolveSupportingWorks(run, dangling).left.toOption.get.contains("is not in run"))
  }

  test("manifest and pointer codecs reject unknown keys and wrong schema versions") {
    val (_, _, run) = published()
    val text = run.manifest.bytes.decodeUtf8.toOption.get
    assert(RunManifest.read(text) == Right(run.manifest))
    assert(
      RunManifest.read(text.replace("storage-run-manifest-v1", "storage-run-manifest-v9")).isLeft
    )
    assert(CompletionPointer.read(text).isLeft)
    val pointer = run.pointer.bytes.decodeUtf8.toOption.get
    assert(
      CompletionPointer.read(pointer.replace("\"runId\"", "\"extra\": 1,\n  \"runId\"")).isLeft
    )
  }
}
