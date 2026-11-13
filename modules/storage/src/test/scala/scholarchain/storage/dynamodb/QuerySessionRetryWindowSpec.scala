package scholarchain.storage.dynamodb

import scala.collection.mutable.ArrayBuffer

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.common.*
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport

/** Finding N4: the QuerySession TTL must outlast the retry window, so a lost-acknowledgement retry
  * of `create` never re-reads its own session after expiry. Time moves only through the injected
  * ManualClock and RecordingSleeper; no test sleeps.
  */
class QuerySessionRetryWindowSpec extends AnyFunSuite {

  private val names = TestSupport.tableNames
  private val sessionTable = names(LogicalTable.QuerySession)

  private val session = QuerySession(
    F.queryId,
    ContentHash.ofText("Synthetic question about Synthetic Author Alpha?"),
    F.ConfigVersion,
    F.PromptVersion,
    F.ModelVersion,
    F.FusionPolicy
  )

  private def policy(attempts: Int, maxElapsed: Long, initial: Long = 100L, max: Long = 1000L) =
    RetryPolicy
      .create(attempts, maxElapsed, initial, max)
      .fold(e => fail(e.mkString("; ")), identity)

  private def retrierOf(p: RetryPolicy, startMillis: Long = TestSupport.FixedStartMillis) = {
    val clock = new ManualClock(startMillis)
    val sleeper = new RecordingSleeper(clock)
    (new Retrier(p, clock, sleeper), clock, sleeper)
  }

  private def construct(p: RetryPolicy, ttlSeconds: Long): Either[String, QuerySessionStore] = {
    val (retrier, clock, _) = retrierOf(p)
    try Right(new QuerySessionStore(TestSupport.freshTables(), names, retrier, clock, ttlSeconds))
    catch { case e: IllegalArgumentException => Left(e.getMessage) }
  }

  /** The table port with a simulated call duration: put call `i` (0-based) advances the clock by
    * `putMillis(i)` after the fake has acted, and every get records the clock time it ran at.
    */
  private final class TimedPort(
      underlying: InMemoryTables,
      clock: ManualClock,
      putMillis: Vector[Long]
  ) extends ConditionalTablePort {
    private var puts = 0
    val getTimes: ArrayBuffer[Long] = ArrayBuffer.empty
    def getItem(table: String, key: ItemKey): Either[StoreFailure, Option[Item]] = {
      getTimes += clock.nowMillis()
      underlying.getItem(table, key)
    }
    def putItem(table: String, item: Item, condition: Condition): Either[StoreFailure, WriteAck] = {
      val r = underlying.putItem(table, item, condition)
      clock.advance(putMillis.lift(puts).getOrElse(0L))
      puts += 1
      r
    }
    def updateItem(
        table: String,
        key: ItemKey,
        set: Map[String, AttrValue],
        condition: Condition
    ): Either[StoreFailure, WriteAck] = underlying.updateItem(table, key, set, condition)
    def query(
        table: String,
        partitionKey: String,
        sortKeyPrefix: Option[String],
        limit: Int
    ): Either[StoreFailure, Vector[Item]] =
      underlying.query(table, partitionKey, sortKeyPrefix, limit)
  }

  // ---- the inequality and its exact boundaries --------------------------------------------------

  test("minimumTtlSeconds is ceil((maxElapsedMillis + 1000) / 1000) whenever a retry is possible") {
    assert(QuerySessionStore.minimumTtlSeconds(policy(4, 60000L)) == 61L)
    assert(QuerySessionStore.minimumTtlSeconds(policy(4, 60001L)) == 62L)
    assert(QuerySessionStore.minimumTtlSeconds(policy(4, 59999L)) == 61L)
    assert(QuerySessionStore.minimumTtlSeconds(policy(4, 10000L)) == 11L)
    assert(QuerySessionStore.minimumTtlSeconds(policy(2, 0L, 0L, 0L)) == 1L)
    assert(
      QuerySessionStore.minimumTtlSeconds(policy(2, Long.MaxValue)) == Long.MaxValue / 1000L + 2L,
      "no overflow at the largest deadline"
    )
  }

  test("maxElapsedMillis 60000: 61 s is the smallest accepted TTL and 60 s the largest refused") {
    val p = policy(4, 60000L)
    assert(construct(p, 61L).isRight)
    val refused = construct(p, 60L).left.toOption.get
    Vector("ttlSeconds (60 s)", "at least 61 s", "maxElapsedMillis (60000 ms)", "maxAttempts 4")
      .foreach(n => assert(refused.contains(n), refused))
  }

  test("maxElapsedMillis 60001: 62 s is the smallest accepted TTL and 61 s the largest refused") {
    val p = policy(4, 60001L)
    assert(construct(p, 62L).isRight)
    val refused = construct(p, 61L).left.toOption.get
    assert(refused.contains("ttlSeconds (61 s)") && refused.contains("at least 62 s"), refused)
    assert(refused.contains("maxElapsedMillis (60001 ms)"), refused)
  }

  test("maxAttempts 1 allows any positive TTL: with no retry there is no self-write re-read") {
    assert(QuerySessionStore.minimumTtlSeconds(policy(1, 60000L)) == 1L)
    assert(QuerySessionStore.minimumTtlSeconds(RetryPolicy.noRetry) == 1L)
    assert(construct(policy(1, 60000L), 1L).isRight)
    assert(construct(RetryPolicy.noRetry, 1L).isRight)
    assert(construct(RetryPolicy.noRetry, 0L).left.toOption.exists(_.contains("must be positive")))
  }

  test("maxAttempts 1: a lost acknowledgement is Failed and the session is never re-read") {
    val (retrier, clock, _) = retrierOf(policy(1, 60000L))
    val tables = TestSupport.freshTables()
    tables.faults.inject("ddb.put", Fault.LoseAcknowledgement)()
    val port = new TimedPort(tables, clock, Vector.empty)
    val r = new QuerySessionStore(port, names, retrier, clock, 1L).create(session)
    assert(r.attempts == 1)
    assert(
      r.outcome.asInstanceOf[ItemOutcome.Failed].failure.failureClass == FailureClass.UnknownOutcome
    )
    assert(port.getTimes.isEmpty)
    assert(tables.items(sessionTable).size == 1, "the write itself persisted")
  }

  test("the bound is exact at every millisecond offset of the creation time") {
    // Expiry semantics do not depend on the retrier, so a no-retry store measures them for both
    // the minimum TTL and one second less. The latest permitted attempt start is t0 + 60000.
    val maxElapsed = 60000L
    val minimum = QuerySessionStore.minimumTtlSeconds(policy(4, maxElapsed))
    def visibleAtLatestStart(offset: Long, ttl: Long): Boolean = {
      val (retrier, clock, _) =
        retrierOf(RetryPolicy.noRetry, TestSupport.FixedStartMillis + offset)
      val store = new QuerySessionStore(TestSupport.freshTables(), names, retrier, clock, ttl)
      assert(store.create(session).outcome == ItemOutcome.Created)
      clock.advance(maxElapsed)
      store.get(F.queryId).toOption.get.isDefined
    }
    (0L to 999L).foreach(o => assert(visibleAtLatestStart(o, minimum), (o, minimum)))
    assert(!visibleAtLatestStart(999L, minimum - 1), "one second less fails at offset 999 ms")
  }

  // ---- end to end: lost acknowledgement retried at the latest permitted attempt start ---------

  /** A create whose first put persists, takes `firstPutMillis` and loses its acknowledgement; the
    * retry's put takes `retryPutMillis` before the read-back. Creation time is 999 ms past a
    * second, the worst case for floor rounding.
    */
  private def lostAckRun(ttl: Long, firstPutMillis: Long, retryPutMillis: Long) = {
    val p = policy(4, 60000L)
    val t0 = TestSupport.FixedStartMillis + 999L
    val (retrier, clock, sleeper) = retrierOf(p, t0)
    val tables = TestSupport.freshTables()
    tables.faults.inject("ddb.put", Fault.LoseAcknowledgement)()
    val port = new TimedPort(tables, clock, Vector(firstPutMillis, retryPutMillis))
    val store = new QuerySessionStore(port, names, retrier, clock, ttl)
    val result = store.create(session)
    (t0, result, port, sleeper, tables, store, clock)
  }

  test("accepted TTL: a lost acknowledgement retried at the latest permitted start is Unchanged") {
    val (t0, r, port, sleeper, tables, store, _) = lostAckRun(61L, 59900L, 0L)
    // Attempt 1 ran 59900 ms; the backoff before attempt 2 is 100 ms; 59900 + 100 = maxElapsed,
    // so attempt 2 starts at exactly t0 + 60000, the latest start the policy permits.
    assert(sleeper.sleeps == Vector(100L))
    assert(port.getTimes.toVector == Vector(t0 + 60000L))
    assert(r.attempts == 2)
    assert(r.outcome == ItemOutcome.Unchanged, r)
    val stored = tables.items(sessionTable)
    assert(stored.size == 1)
    assert(stored.head.get("createdAtMillis").contains(AttrValue.n(t0)))
    val expiresAt = Math.floorDiv(t0, 1000L) + 61L
    assert(stored.head.get("expiresAt").contains(AttrValue.n(expiresAt)))
    assert(expiresAt * 1000L == t0 + 60001L, "the expiry instant is 1 ms after the latest start")
    assert(store.get(F.queryId).toOption.flatten.isDefined)
  }

  test("an attempt that would start past maxElapsedMillis is never made") {
    val (_, r, port, sleeper, _, _, _) = lostAckRun(61L, 59901L, 0L)
    assert(r.attempts == 1)
    assert(r.outcome.isInstanceOf[ItemOutcome.Failed], r)
    assert(sleeper.sleeps.isEmpty && port.getTimes.isEmpty)
  }

  test(
    "residual: the check bounds attempt starts only; a final put outlasting the margin is Rejected"
  ) {
    // Margin at TTL 61 s and offset 999 ms: 61 * 1000 - 1000 - 60000 = 0 ms. A retry put that
    // takes 1 ms moves the read-back to the expiry instant. Nothing in RetryPolicy bounds it; the
    // adapter wiring must (STORAGE.md, QuerySession, per-call timeout).
    val (t0, r, port, _, _, _, _) = lostAckRun(61L, 59900L, 1L)
    assert(port.getTimes.toVector == Vector(t0 + 60001L))
    assert(r.outcome.asInstanceOf[ItemOutcome.Rejected].reason.contains("has expired"), r)
  }
}
