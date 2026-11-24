package scholarchain.storage.s3

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport

/** Bounded local load tests of ordinary S3 publication over the in-memory fake. Every recovery uses
  * a FRESH publisher over the retained fake, so idempotency comes from backend state and
  * conditions.
  */
class S3RunPublisherSpec extends AnyFunSuite {

  private val zones = TestSupport.zones
  private val artifactCount = F.plan().artifacts.size

  private def publisher(store: InMemoryObjectStore, maxAttempts: Int = 4) =
    new S3RunPublisher(store, zones, TestSupport.timing(maxAttempts = maxAttempts).retrier)

  private def reader(store: InMemoryObjectStore) = new S3RunReader(store, zones)

  private def reportsPrefix = zones(LogicalZone.Reports).prefix + "/"

  test("a clean load creates every artifact, then the manifest, then the completion pointer last") {
    val store = new InMemoryObjectStore
    val report = publisher(store).publish(F.plan())
    assert(report.published)
    assert(artifactCount == 6)
    assert(
      report.counts == WriteCounts(
        created = 8,
        unchanged = 0,
        rejected = 0,
        retried = 0,
        failed = 0
      )
    )
    val order = store.persistOrder
    assert(order.size == 8)
    assert(order.last.key.endsWith("/_COMPLETE.json"))
    assert(order(order.size - 2).key.endsWith("/manifest.json"))
    assert(order.dropRight(2).forall(r => !r.key.startsWith(reportsPrefix)))
    assert(reader(store).open(F.runId).isRight)
  }

  test("an identical repeat load with a fresh publisher is all Unchanged and writes nothing") {
    val store = new InMemoryObjectStore
    publisher(store).publish(F.plan())
    val before = store.snapshot
    val again = publisher(store).publish(F.plan())
    assert(again.published)
    assert(again.counts == WriteCounts(0, 8, 0, 0, 0))
    assert(store.snapshot == before)
    assert(store.persistOrder.size == 8)
  }

  test("the same immutable key with different content is rejected and the stored object is kept") {
    val store = new InMemoryObjectStore
    publisher(store).publish(F.plan())
    val before = store.snapshot
    val plan = F.plan()
    val changed = plan.copy(artifacts = plan.artifacts.map { a =>
      if (a.id.name == "works") a.copy(content = ByteContent.utf8(F.file("works.jsonl") + "\n"))
      else a
    })
    val report = publisher(store).publish(changed)
    assert(!report.published)
    assert(report.counts.rejected == 1)
    assert(report.manifest.isEmpty && report.completion.isEmpty)
    assert(report.artifacts.exists(_.outcome match {
      case ItemOutcome.Rejected(reason) => reason.startsWith("conflict:")
      case _                            => false
    }))
    assert(store.snapshot == before)
    // The earlier publication stays consumable with its original bytes.
    val run = reader(store).open(F.runId).toOption.get
    assert(
      reader(store).read(run, ArtifactId.create(LogicalZone.Curated, "works").toOption.get) ==
        Right(ByteContent.utf8(F.file("works.jsonl")))
    )
  }

  test("an invalid plan writes nothing") {
    val store = new InMemoryObjectStore
    val plan = F.plan()
    val bad = plan.copy(artifacts = plan.artifacts :+ plan.artifacts.head)
    val report = publisher(store).publish(bad)
    assert(!report.published)
    assert(store.putCallCount == 0)
    assert(report.counts.rejected == bad.artifacts.size)
  }

  test(
    "an interrupted load is not consumable, and a fresh publisher recovers it from backend state"
  ) {
    val store = new InMemoryObjectStore
    store.faults.crashAfterPersists(3)
    assertThrows[SimulatedCrash](publisher(store).publish(F.plan()))
    assert(store.persistOrder.size == 3)
    assert(reader(store).open(F.runId).left.toOption.get.contains("not consumable"))

    store.faults.clear()
    val recovery = publisher(store).publish(F.plan())
    assert(recovery.published)
    assert(
      recovery.counts == WriteCounts(
        created = 5,
        unchanged = 3,
        rejected = 0,
        retried = 0,
        failed = 0
      )
    )

    val replay = publisher(store).publish(F.plan())
    assert(replay.counts == WriteCounts(0, 8, 0, 0, 0))
    assert(store.persistOrder.size == 8)
  }

  test("a crash after the manifest and before the completion pointer leaves the run unconsumable") {
    val store = new InMemoryObjectStore
    store.faults.crashAfterPersists(artifactCount + 1)
    assertThrows[SimulatedCrash](publisher(store).publish(F.plan()))
    assert(store.persistOrder.last.key.endsWith("/manifest.json"))
    assert(reader(store).open(F.runId).isLeft)
    store.faults.clear()
    val recovery = publisher(store).publish(F.plan())
    assert(recovery.counts == WriteCounts(1, 7, 0, 0, 0))
    assert(reader(store).open(F.runId).isRight)
  }

  test("a persisted write with a lost acknowledgement is retried and resolved as Unchanged") {
    val store = new InMemoryObjectStore
    store.faults.inject("s3.put", Fault.LoseAcknowledgement)(_.contains("/works/"))
    val report = publisher(store).publish(F.plan())
    assert(report.published)
    val works = report.artifacts.find(_.key.contains("/works/")).get
    assert(works.outcome == ItemOutcome.Unchanged)
    assert(works.attempts == 2)
    assert(
      report.counts == WriteCounts(
        created = 7,
        unchanged = 1,
        rejected = 0,
        retried = 1,
        failed = 0
      )
    )
    assert(store.persistOrder.size == 8)
  }

  test("transient failures beyond the attempt bound fail the item and block publication") {
    val store = new InMemoryObjectStore
    store.faults.inject("s3.put", Fault.FailBefore(FailureClass.Transient), times = 10)(
      _.contains("/authorships/")
    )
    val report = publisher(store, maxAttempts = 3).publish(F.plan())
    assert(!report.published)
    val item = report.artifacts.find(_.key.contains("/authorships/")).get
    assert(item.attempts == 3)
    assert(item.outcome.isInstanceOf[ItemOutcome.Failed])
    assert(report.counts.failed == 1 && report.counts.retried == 2)
    assert(report.manifest.isEmpty && report.completion.isEmpty)
    assert(!store.persistOrder.exists(_.key.startsWith(reportsPrefix)))
  }

  test("a permanent store failure is rejected after one attempt") {
    val store = new InMemoryObjectStore
    store.faults.inject("s3.put", Fault.FailBefore(FailureClass.PermanentValidation))(
      _.contains("/works/")
    )
    val report = publisher(store).publish(F.plan())
    val item = report.artifacts.find(_.key.contains("/works/")).get
    assert(item.attempts == 1)
    assert(item.outcome.isInstanceOf[ItemOutcome.Rejected])
    assert(!report.published)
  }

  private def rawEvidencePlan(expected: ByteContent): RunPlan = {
    val plan = F.plan()
    val raw = EvidenceRef(LogicalZone.Raw, "dblp/synthetic/phase7a/source.xml", expected.checksum)
    plan.copy(artifacts = plan.artifacts.map { a =>
      if (a.id == F.coauthorEdgesArtifact) a.copy(evidenceRefs = a.evidenceRefs :+ raw) else a
    })
  }

  private val rawBytes = ByteContent.utf8("<synthetic>phase7a</synthetic>\n")
  private val rawRef =
    ObjectRef("local-fixture-bucket", "zone-raw/dblp/synthetic/phase7a/source.xml")

  test("a missing evidence object blocks publication; no manifest or pointer is written") {
    val store = new InMemoryObjectStore
    val report = publisher(store).publish(rawEvidencePlan(rawBytes))
    assert(!report.published)
    assert(report.state match {
      case PublicationState.NotPublished(rs) => rs.exists(_.startsWith("evidence object missing"))
      case _                                 => false
    })
    assert(!store.persistOrder.exists(_.key.startsWith(reportsPrefix)))
    assert(reader(store).open(F.runId).isLeft)

    // Once the evidence exists, a fresh publisher completes the run from the retained state.
    store.putIfAbsent(rawRef, rawBytes)
    val recovery = publisher(store).publish(rawEvidencePlan(rawBytes))
    assert(recovery.published)
    assert(recovery.counts == WriteCounts(2, 6, 0, 0, 0))
  }

  test("a checksum-mismatched evidence object blocks publication") {
    val store = new InMemoryObjectStore
    store.putIfAbsent(rawRef, ByteContent.utf8("<synthetic>changed</synthetic>\n"))
    val report = publisher(store).publish(rawEvidencePlan(rawBytes))
    assert(!report.published)
    assert(report.state match {
      case PublicationState.NotPublished(rs) =>
        rs.exists(_.startsWith("evidence checksum mismatch"))
      case _ => false
    })
    assert(!store.persistOrder.exists(_.key.startsWith(reportsPrefix)))
  }

  test("an artifact corrupted between its write and verification blocks publication") {
    val store = new InMemoryObjectStore
    val supporting = F.plan().artifacts.find(_.id == F.supportingWorksArtifact).get
    val ref = ArtifactKeys.ref(zones, LogicalZone.Graph, F.plan().relativeKeyOf(supporting))
    // A port that acknowledges the write, after which the stored bytes change out of band.
    val corrupting = new ObjectStorePort {
      def putIfAbsent(r: ObjectRef, c: ByteContent) = {
        val result = store.putIfAbsent(r, c)
        if (r == ref) store.replaceOutOfBand(r, ByteContent.utf8("{}\n"))
        result
      }
      def get(r: ObjectRef) = store.get(r)
      def list(b: String, p: String, n: Int) = store.list(b, p, n)
    }
    val report =
      new S3RunPublisher(corrupting, zones, TestSupport.timing().retrier).publish(F.plan())
    assert(report.counts.created == artifactCount)
    assert(!report.published)
    assert(report.state match {
      case PublicationState.NotPublished(rs) =>
        rs.exists(_.startsWith("artifact checksum mismatch"))
      case _ => false
    })
    assert(report.manifest.isEmpty && report.completion.isEmpty)
  }
}
