package scholarchain.storage.dynamodb

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.common.*
import scholarchain.storage.fixture.TestSupport

class TablesAndBatchSpec extends AnyFunSuite {

  private val table = "local-batch-test"

  private def item(i: Int, value: String = "v"): Item =
    Item.of(
      KeySchema.PartitionKey -> AttrValue.S("P#" + i),
      KeySchema.SortKey -> AttrValue.S("S"),
      "value" -> AttrValue.S(value)
    )

  test("conditional put is create-only, and a false condition writes nothing") {
    val t = new InMemoryTables(Set(table))
    assert(
      t.putItem(table, item(1), Condition.AttributeNotExists(KeySchema.PartitionKey)) == Right(
        WriteAck.Applied
      )
    )
    assert(
      t.putItem(table, item(1, "other"), Condition.AttributeNotExists(KeySchema.PartitionKey)) ==
        Right(WriteAck.ConditionFailed)
    )
    assert(t.items(table) == Vector(item(1)))
  }

  test("a put without a condition overwrites, as the documentation states") {
    val t = new InMemoryTables(Set(table))
    t.putItem(table, item(1), Condition.Always)
    t.putItem(table, item(1, "other"), Condition.Always)
    assert(t.items(table) == Vector(item(1, "other")))
  }

  test("conditional update is compare-and-set and cannot change the key") {
    val t = new InMemoryTables(Set(table))
    t.putItem(table, item(1), Condition.Always)
    val key = ItemKey("P#1", "S")
    val cas = Condition.AttributeEquals("value", AttrValue.S("v"))
    assert(
      t.updateItem(table, key, Map("value" -> AttrValue.S("w")), cas) == Right(WriteAck.Applied)
    )
    assert(
      t.updateItem(table, key, Map("value" -> AttrValue.S("x")), cas) == Right(
        WriteAck.ConditionFailed
      )
    )
    assert(t.getItem(table, key).toOption.flatten.flatMap(_.string("value")).contains("w"))
    assert(
      t.updateItem(table, key, Map(KeySchema.SortKey -> AttrValue.S("T")), Condition.Always).isLeft
    )
  }

  test("query is bounded, ordered by sort key and filtered by prefix") {
    val t = new InMemoryTables(Set(table))
    Vector("B#2", "A#1", "B#1").foreach(sk =>
      t.putItem(
        table,
        Item.of(KeySchema.PartitionKey -> AttrValue.S("P"), KeySchema.SortKey -> AttrValue.S(sk)),
        Condition.Always
      )
    )
    def sks(r: Either[StoreFailure, Vector[Item]]) =
      r.toOption.get.flatMap(_.string(KeySchema.SortKey))
    assert(sks(t.query(table, "P", None, 10)) == Vector("A#1", "B#1", "B#2"))
    assert(sks(t.query(table, "P", Some("B#"), 1)) == Vector("B#1"))
    assert(t.query(table, "P", None, 0).isLeft)
    assert(t.query(table, "P", None, ConditionalTablePort.MaxQueryLimit + 1).isLeft)
  }

  test("an unknown table is a permanent failure") {
    val t = new InMemoryTables(Set(table))
    assert(
      t.getItem("missing", ItemKey("p", "s"))
        .left
        .toOption
        .get
        .failureClass == FailureClass.PermanentValidation
    )
  }

  private def driver(t: BatchWritePort, maxAttempts: Int = 4, maxElapsed: Long = 10000L) = {
    val timing = TestSupport.timing(maxAttempts = maxAttempts, maxElapsedMillis = maxElapsed)
    (new BatchPutDriver(t, table, timing.retrier), timing)
  }

  test("a batch of more than 25 requests is rejected whole before any call") {
    val t = new InMemoryTables(Set(table))
    val (d, _) = driver(t)
    val result = d.put((1 to 26).toVector.map(i => item(i)))
    assert(result.calls == 0 && t.batchCallCount == 0)
    assert(result.counts == WriteCounts(0, 0, 26, 0, 0))
    // The fake enforces the same documented rule for a direct call.
    assert(t.batchPut(table, (1 to 26).toVector.map(i => item(i))).isLeft)
    assert(d.put((1 to 25).toVector.map(i => item(i))).counts.created == 25)
  }

  test("a batch with two requests for one item is rejected whole") {
    val t = new InMemoryTables(Set(table))
    val (d, _) = driver(t)
    val result = d.put(Vector(item(1), item(2), item(1, "dup")))
    assert(result.counts.rejected == 3 && t.batchCallCount == 0)
    assert(t.batchPut(table, Vector(item(1), item(1, "dup"))).isLeft)
    assert(t.items(table).isEmpty)
  }

  test("UnprocessedItems are resent with backoff until the batch completes") {
    val t = new InMemoryTables(Set(table))
    t.leaveUnprocessed(3)
    t.leaveUnprocessed(1)
    val (d, timing) = driver(t)
    val result = d.put((1 to 5).toVector.map(i => item(i)))
    assert(result.calls == 3 && t.batchCallCount == 3)
    assert(result.stopReason.isEmpty)
    assert(
      result.counts == WriteCounts(
        created = 5,
        unchanged = 0,
        rejected = 0,
        retried = 0 + 0 + 1 + 1 + 2,
        failed = 0
      )
    )
    assert(result.results.map(_.attempts) == Vector(1, 1, 2, 2, 3))
    assert(timing.sleeper.sleeps == Vector(100L, 200L))
    assert(t.items(table).size == 5)
  }

  test("items still unprocessed at the attempt bound are Failed, the rest are written") {
    val t = new InMemoryTables(Set(table))
    t.leaveUnprocessed(2, times = 10)
    val (d, _) = driver(t, maxAttempts = 3)
    val result = d.put((1 to 4).toVector.map(i => item(i)))
    assert(result.stopReason.contains(StopReason.AttemptsExhausted))
    assert(result.counts.created == 2 && result.counts.failed == 2)
    assert(t.items(table).size == 2)
  }

  test("items still unprocessed at the elapsed-time bound are Failed") {
    val t = new InMemoryTables(Set(table))
    t.leaveUnprocessed(1, times = 10)
    val (d, timing) = driver(t, maxAttempts = 10, maxElapsed = 250L)
    val result = d.put(Vector(item(1), item(2)))
    assert(result.stopReason.contains(StopReason.ElapsedExhausted))
    assert(result.counts.failed == 1)
    assert(timing.sleeper.sleeps == Vector(100L))
  }

  test(
    "a lost acknowledgement on a batch resends it; the overwrite with identical items is harmless"
  ) {
    val t = new InMemoryTables(Set(table))
    t.faults.inject("ddb.batch", Fault.LoseAcknowledgement)()
    val (d, _) = driver(t)
    val items = Vector(item(1), item(2))
    val result = d.put(items)
    assert(result.calls == 2)
    assert(result.counts.created == 2 && result.counts.failed == 0)
    assert(t.items(table) == items)
  }
}
