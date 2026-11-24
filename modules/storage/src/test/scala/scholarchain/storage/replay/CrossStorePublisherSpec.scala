package scholarchain.storage.replay

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.replay.StageHarness as H

/** The cross-store publication rule, driven through the production entry point
  * `GuardedRunCoordinator.execute` (WO-7C-3); `CrossStorePublisher.publish` is internal.
  */
class CrossStorePublisherSpec extends AnyFunSuite {

  test("loaders must cover the required stores exactly once; nothing is written otherwise") {
    val b = new Backends
    // WO-7C-4: H.execute first provisions the replay indexes (test-only, raw ports); count only the
    // writes after that.
    H.provisionVectors(b)
    val puts = b.objects.putCallCount
    val r = H.execute(b, stages = Some(H.stages(b).take(3)))
    assert(!r.published)
    assert(r.outcome.isInstanceOf[GuardedRunOutcome.Rejected], r.outcome)
    assert(b.tables.writeCallCount == 0 && b.objects.putCallCount == puts)
    val dup = H.execute(b, stages = Some(H.stages(b) :+ H.stages(b).head))
    assert(!dup.published)
    assert(dup.outcome.isInstanceOf[GuardedRunOutcome.Rejected], dup.outcome)
    assert(b.tables.writeCallCount == 0 && b.objects.putCallCount == puts)
  }

  test("a run with another identity under the same run ID is refused by the ledger") {
    val b = new Backends
    assert(H.execute(b).published)
    val other = H.ledgerEntry.copy(schemaRevision = "storage-fixture-v2")
    val r = H.execute(b, entry = other)
    assert(!r.published)
    // The graph stage's input still names schema storage-fixture-v1, so the mismatch with the new
    // entry is rejected before any write; with a matching input the ledger refuses the identity.
    assert(r.outcome.isInstanceOf[GuardedRunOutcome.Rejected], r.outcome)
    val writes = b.tables.writeCallCount
    val sameSchema = H.graphStage(b, G2.input(other.schemaRevision))
    val r2 = H.execute(
      b,
      entry = other,
      stages = Some(H.stages(b).map(s => if (s.store == StoreKind.Neptune) sameSchema else s))
    )
    assert(!r2.published)
    assert(r2.outcome.isInstanceOf[GuardedRunOutcome.LedgerUnavailable], r2.outcome)
    assert(r2.ledger.head.outcome.isInstanceOf[ItemOutcome.Rejected])
    assert(r2.dispatch.isEmpty && r2.acquire.isEmpty && r2.guard.isEmpty)
    assert(b.tables.writeCallCount == writes + 1, "only the refused create-only ledger put")
  }

  test("an ABANDONED run is never loaded or published") {
    val b = new Backends
    val l = H.ledger(b)
    l.create(H.ledgerEntry)
    assert(
      l.transition(F.runId, RunState.Planned, RunState.Abandoned).outcome == ItemOutcome.Created
    )
    val r = H.execute(b)
    assert(r.outcome == GuardedRunOutcome.Abandoned)
    assert(r.dispatch.isEmpty && r.acquire.isEmpty && r.guard.isEmpty && r.pointer.isEmpty)
    assert(r.writes.stageDispatches == 0 && r.writes.pointerWrites == 0)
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

/** The fixture graph input under another schema revision. */
private object G2 {
  def input(schemaRevision: String) =
    scholarchain.storage.fixture.GraphAndVectorFixture
      .neptuneInput()
      .copy(schemaRevision = schemaRevision)
}
