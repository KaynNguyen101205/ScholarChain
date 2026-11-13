package scholarchain.storage.replay

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.replay.StageHarness as H

class CrossStorePublisherSpec extends AnyFunSuite {

  test("loaders must cover the required stores exactly once; nothing is written otherwise") {
    val b = new Backends
    val r = H.coordinator(b).publish(H.ledgerEntry, H.stages(b).take(3))
    assert(!r.published)
    assert(b.tables.writeCallCount == 0 && b.objects.putCallCount == 0)
    val dup = H.coordinator(b).publish(H.ledgerEntry, H.stages(b) :+ H.stages(b).head)
    assert(!dup.published)
  }

  test("a run with another identity under the same run ID is refused by the ledger") {
    val b = new Backends
    assert(H.coordinator(b).publish(H.ledgerEntry, H.stages(b)).published)
    val other = H.ledgerEntry.copy(schemaRevision = "storage-fixture-v2")
    val r = H.coordinator(b).publish(other, H.stages(b))
    assert(!r.published)
    assert(r.ledger.head.outcome.isInstanceOf[ItemOutcome.Rejected])
  }

  test("an ABANDONED run is never loaded or published") {
    val b = new Backends
    val l = H.ledger(b)
    l.create(H.ledgerEntry)
    assert(
      l.transition(F.runId, RunState.Planned, RunState.Abandoned).outcome == ItemOutcome.Created
    )
    val r = H.coordinator(b).publish(H.ledgerEntry, H.stages(b))
    assert(r.state == CrossStoreState.NotPublished(Vector("run is ABANDONED")))
    assert(r.stages.isEmpty)
    assert(H.coordinator(b).isPublished(H.ledgerEntry) == Right(false))
  }

  test("the publication pointer pins the run, plan hash, ledger identity and publication order") {
    val text = H.coordinator(new Backends).pointerBytes(H.ledgerEntry).decodeUtf8.toOption.get
    assert(text.contains("\"planHash\": \"" + H.ledgerEntry.planHash + "\""))
    assert(text.contains("\"ledgerContentHash\": \"" + H.ledgerEntry.contentHash + "\""))
    val order = CrossStorePublisher.PublicationOrder.map(_.wire)
    assert(order == Vector("S3", "NEPTUNE", "S3_VECTORS", "DYNAMODB"))
  }
}
