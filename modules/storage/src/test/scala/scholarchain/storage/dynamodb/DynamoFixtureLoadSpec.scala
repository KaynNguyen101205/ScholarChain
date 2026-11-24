package scholarchain.storage.dynamodb

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.common.*
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport

/** A bounded load of the fixture's six authorship decisions into EntityLinkCache. Every phase uses
  * a FRESH store instance over the retained fake, so idempotency comes from conditions and backend
  * state, never from an in-memory processed set.
  */
class DynamoFixtureLoadSpec extends AnyFunSuite {

  private val entries = F.authorships.map(a => EntityLinkEntry.fromAuthorship(a).toOption.get)
  private val table = TestSupport.tableNames(LogicalTable.EntityLinkCache)

  private def load(tables: InMemoryTables): Vector[ItemResult] = {
    val t = TestSupport.timing()
    val store = new EntityLinkCacheStore(tables, TestSupport.tableNames, t.retrier, t.clock)
    entries.map(store.put)
  }

  private def keyHashes(tables: InMemoryTables): Vector[(String, String)] =
    tables.items(table).map(i => i.keyText -> i.string(CommonAttributes.ContentHash).get)

  test(
    "clean load, identical repeat, interruption, fresh-instance recovery, and a further replay"
  ) {
    assert(entries.size == 6)
    val clean = TestSupport.freshTables()
    assert(WriteCounts.of(load(clean)) == WriteCounts(6, 0, 0, 0, 0))
    val expected = keyHashes(clean)
    assert(expected.size == 6)
    assert(WriteCounts.of(load(clean)) == WriteCounts(0, 6, 0, 0, 0))
    assert(keyHashes(clean) == expected)

    val tables = TestSupport.freshTables()
    tables.faults.crashAfterPersists(3)
    assertThrows[SimulatedCrash](load(tables))
    assert(tables.items(table).size == 3)
    tables.faults.clear()
    assert(WriteCounts.of(load(tables)) == WriteCounts(3, 3, 0, 0, 0))
    assert(WriteCounts.of(load(tables)) == WriteCounts(0, 6, 0, 0, 0))
    assert(keyHashes(tables) == expected)
  }

  test("a persisted write with a lost acknowledgement resolves as Unchanged with one retry") {
    val tables = TestSupport.freshTables()
    tables.faults.inject("ddb.put", Fault.LoseAcknowledgement)(
      _.contains(entries(2).mentionId.value)
    )
    val results = load(tables)
    assert(results(2).outcome == ItemOutcome.Unchanged && results(2).attempts == 2)
    assert(
      WriteCounts.of(results) == WriteCounts(
        created = 5,
        unchanged = 1,
        rejected = 0,
        retried = 1,
        failed = 0
      )
    )
    assert(tables.items(table).size == 6)
  }

  test("throttling past the elapsed bound fails only the affected item") {
    val tables = TestSupport.freshTables()
    tables.faults.inject("ddb.put", Fault.FailBefore(FailureClass.Throttled), times = 100)(
      _.contains(entries(0).mentionId.value)
    )
    val t = TestSupport.timing(maxAttempts = 100, maxElapsedMillis = 1000L)
    val store = new EntityLinkCacheStore(tables, TestSupport.tableNames, t.retrier, t.clock)
    val results = entries.map(store.put)
    assert(results(0).outcome.isInstanceOf[ItemOutcome.Failed])
    // Backoff 100, 200, 400 fits in 1000 ms; the next 800 would not.
    assert(results(0).attempts == 4)
    assert(t.sleeper.sleeps == Vector(100L, 200L, 400L))
    assert(
      WriteCounts.of(results) == WriteCounts(
        created = 5,
        unchanged = 0,
        rejected = 0,
        retried = 3,
        failed = 1
      )
    )
  }
}
