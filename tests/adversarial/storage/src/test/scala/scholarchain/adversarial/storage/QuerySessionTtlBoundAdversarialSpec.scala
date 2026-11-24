package scholarchain.adversarial.storage

import scala.collection.mutable.ArrayBuffer

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*

import AdversarialStorageSupport.*

// Work order T1 (Phase 7B), Part C.1: an independent check of finding N4, the construction-time
// refusal of a QuerySession TTL shorter than the retry window.
//
// Every minimum below is derived BY HAND in the comments, from STORAGE.md "QuerySession" (expiry
// from `expiresAt = floorDiv(t0, 1000) + ttlSeconds`; readers treat `expiresAt <= now` in seconds
// as absent; a create over an expired item is Rejected) and the RetryPolicy semantics in
// Retry.scala's scaladoc (an attempt n >= 2 starts only if elapsed + backoffBefore(n) <=
// maxElapsedMillis, so no attempt starts later than t0 + maxElapsedMillis). Nothing here calls
// `QuerySessionStore.minimumTtlSeconds` or `ttlProblem`. Owner of any production defect these
// expose: storage-engineer.
//
// Hand derivation. Write t0 = 1000k + r with r in [0, 999]. The session is visible at time t iff
// floorDiv(t, 1000) < k + ttl, that is iff t < 1000(k + ttl) = t0 - r + 1000 ttl. A retry (the
// only attempt that can re-read the session it wrote) starts at the latest at t0 + m, where m is
// maxElapsedMillis. Visibility at that instant for every r needs t0 + m < t0 - 999 + 1000 ttl,
// i.e. 1000 ttl >= m + 1000, so the smallest accepted ttl is ceil((m + 1000) / 1000). With
// maxAttempts 1 there is no retry, so any positive ttl is safe.
class QuerySessionTtlBoundAdversarialSpec extends AnyFunSuite {

  private def store(
      policy: RetryPolicy,
      ttl: Long,
      clock: ManualClock = new ManualClock(StartMillis)
  ) =
    new QuerySessionStore(
      tables(),
      tableNames,
      new Retrier(policy, clock, new RecordingSleeper(clock)),
      clock,
      ttl
    )

  private def policy(attempts: Int, elapsed: Long, initial: Long, max: Long): RetryPolicy =
    ok(RetryPolicy.create(attempts, elapsed, initial, max))

  private def refused(p: RetryPolicy, ttl: Long): Unit = {
    val e = intercept[IllegalArgumentException](store(p, ttl))
    assert(e.getMessage.contains("ttlSeconds"), e.getMessage)
  }

  // Policy A: maxAttempts 3, maxElapsedMillis 5000. 1000 ttl >= 6000 gives ttl >= 6; ttl 5 gives
  // 5000 < 6000. At ttl 5 with r = 999 the expiry instant is t0 - 999 + 5000 = t0 + 4001, before
  // the latest start t0 + 5000.
  private val policyA = policy(3, 5000L, 100L, 1000L)

  // Policy B: maxAttempts 2, maxElapsedMillis 12345 (not a whole second). 1000 ttl >= 13345 gives
  // ttl >= 13.345, so 14; ttl 13 gives 13000 < 13345.
  private val policyB = policy(2, 12345L, 50L, 400L)

  test("N4: construction succeeds at the hand-derived minimum and fails one second below") {
    store(policyA, 6L)
    refused(policyA, 5L)
    store(policyB, 14L)
    refused(policyB, 13L)
    // Larger TTLs stay accepted.
    store(policyA, 7L)
    store(policyB, 3600L)
  }

  test("N4: with maxAttempts 1 a TTL of 1 second is accepted, whatever maxElapsedMillis is") {
    store(policy(1, 60000L, 100L, 1000L), 1L)
    store(policy(1, 0L, 0L, 0L), 1L)
    store(RetryPolicy.noRetry, 1L)
    // A non-positive TTL is still refused (STORAGE.md: the caller sets a positive ttlSeconds).
    intercept[IllegalArgumentException](store(RetryPolicy.noRetry, 0L))
  }

  /** Forwards to a table port. The first put on the session table persists, takes `firstPutMillis`
    * on the clock and then loses its acknowledgement. Records each put's time.
    */
  private final class LostAckPort(
      inner: ConditionalTablePort,
      clock: ManualClock,
      table: String,
      firstPutMillis: Long
  ) extends ConditionalTablePort {
    val putTimes: ArrayBuffer[Long] = ArrayBuffer.empty
    val getTimes: ArrayBuffer[Long] = ArrayBuffer.empty

    def putItem(t: String, item: Item, condition: Condition): Either[StoreFailure, WriteAck] = {
      putTimes += clock.nowMillis()
      val result = inner.putItem(t, item, condition)
      if (t == table && putTimes.size == 1) {
        assert(result == Right(WriteAck.Applied), result)
        clock.advance(firstPutMillis)
        Left(StoreFailure.unknownOutcome("adversarial: acknowledgement lost after persisting"))
      } else result
    }

    def getItem(t: String, key: ItemKey): Either[StoreFailure, Option[Item]] = {
      getTimes += clock.nowMillis()
      inner.getItem(t, key)
    }

    def updateItem(
        t: String,
        key: ItemKey,
        set: Map[String, AttrValue],
        condition: Condition
    ): Either[StoreFailure, WriteAck] = inner.updateItem(t, key, set, condition)

    def query(
        t: String,
        partitionKey: String,
        sortKeyPrefix: Option[String],
        limit: Int
    ): Either[StoreFailure, Vector[Item]] = inner.query(t, partitionKey, sortKeyPrefix, limit)
  }

  private val session = QuerySession(
    ok(QueryId.parse("qry-adv0n4t01")),
    ContentHash.ofText("n4 question"),
    "adv-config-v1",
    "adv-prompt-v1",
    "adv-model-v1",
    "adv-fusion-v1"
  )

  private final case class LostAckRun(
      result: ItemResult,
      t0: Long,
      port: LostAckPort,
      sleeper: RecordingSleeper,
      clock: ManualClock,
      store: QuerySessionStore,
      backend: InMemoryTables
  )

  // Policy C for the end-to-end case: maxAttempts 2, maxElapsedMillis 5000, first backoff 100 ms.
  // Hand minimum: ceil(6000 / 1000) = 6 s. t0 = StartMillis + 999 (StartMillis is a whole
  // second), the worst rounding: expiresAt = StartMillis/1000 + 6, expiry instant
  // StartMillis + 6000 = t0 + 5001. If the first put takes 4900 ms, then elapsed 4900 + backoff
  // 100 = 5000 <= 5000, so the retry starts at exactly t0 + 5000, the latest start the policy
  // permits, 1 ms before expiry.
  private def lostAck(firstPutMillis: Long): LostAckRun = {
    val clock = new ManualClock(StartMillis)
    clock.advance(999L)
    val t0 = clock.nowMillis()
    val backend = tables()
    val port =
      new LostAckPort(backend, clock, tableNames(LogicalTable.QuerySession), firstPutMillis)
    val sleeper = new RecordingSleeper(clock)
    val s = new QuerySessionStore(
      port,
      tableNames,
      new Retrier(policy(2, 5000L, 100L, 1000L), clock, sleeper),
      clock,
      6L
    )
    LostAckRun(s.create(session), t0, port, sleeper, clock, s, backend)
  }

  test("N4: a lost acknowledgement retried at the latest permitted start resolves Unchanged") {
    val run = lostAck(4900L)
    assert(run.result.outcome == ItemOutcome.Unchanged, run.result)
    assert(run.result.attempts == 2, run.result)
    assert(run.sleeper.sleeps == Vector(100L))
    // The retry's put and its read-back happen at t0 + 5000 exactly.
    assert(run.port.putTimes.toVector == Vector(run.t0, run.t0 + 5000L))
    assert(run.port.getTimes.toVector == Vector(run.t0 + 5000L))
    assert(run.backend.items(tableNames(LogicalTable.QuerySession)).size == 1)
    // The session is visible to readers at that instant, and the margin is exactly zero: one
    // millisecond later (t0 + 5001) it has expired. So 6 s is the tight minimum for this policy.
    assert(ok(run.store.get(session.queryId)).isDefined)
    run.clock.advance(1L)
    assert(ok(run.store.get(session.queryId)).isEmpty)
  }

  test("N4: one millisecond more on the first put and no retry may start, so the create Fails") {
    // elapsed 4901 + backoff 100 = 5001 > 5000: the Retrier stops after one attempt.
    val run = lostAck(4901L)
    assert(isFailed(run.result.outcome), run.result)
    assert(run.result.attempts == 1, run.result)
    assert(run.sleeper.sleeps.isEmpty)
    assert(run.port.putTimes.toVector == Vector(run.t0))
  }
}
