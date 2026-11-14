package scholarchain.services

import java.nio.file.Path
import java.util.concurrent.{CountDownLatch, TimeUnit}
import java.util.concurrent.atomic.{AtomicBoolean, AtomicInteger}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.rag.runtime.{FaultInjector, FaultMode, PortName, RuntimeConfig, StageName}
import scholarchain.services.common.*
import scholarchain.services.graph.{
  FixtureGraphExplorationSource,
  GraphExplorationPort,
  GraphNode,
  NeighborOutcome,
  NeighborQuery
}
import scholarchain.services.lifecycle.Probe
import scholarchain.services.query.FixtureRuntimeFactory

/** §13 timeout and downstream failure, retry accounting, idempotency release and TTL, U2, U4/V3,
  * store and graph timeouts, and breaker transitions with readiness (§11).
  */
final class FailureAndRetrySpec extends AnyFunSuite with ServiceTestSupport {

  private val QueryIdRe = "qry-[0-9A-Z]{26}"
  private def err(p: Probe): Option[String] = p.str("error")
  private def retryable(p: Probe): Option[Boolean] = p.json.flatMap(J.boolAt(_, "retryable"))
  private val asyncBody =
    TestData.body(TestData.Rq1f, "execution" -> J.obj("mode" -> J.str("ASYNCHRONOUS")))

  private def failing(toggle: ToggleFaults): ConfiguredFactory =
    new ConfiguredFactory(RuntimeConfig.default, () => toggle.fresh(), fixture)

  private def metricsFail: ToggleFaults = {
    val t = new ToggleFaults
    t.faults = Vector(PortName.METRICS_STORE -> FaultMode.FAIL)
    t
  }

  test(
    "METRICS_STORE FAIL: 502 DOWNSTREAM_FAILURE after 1 + maxRetries attempts, counted everywhere"
  ) {
    val dir = freshDir("fail502")
    val factory = failing(metricsFail)
    val cfg = queryConfig(dir).copy(maxRetries = 2)
    val q = startQuery(cfg, factory = factory)
    val e = startEvidence(dir)
    try {
      val p =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "X-Request-Id" -> "rid-502")
      assert(
        p.status == 502 && err(p).contains("DOWNSTREAM_FAILURE") && retryable(p).contains(true)
      )
      assert(
        p.str("details", "stage").contains("METRICS") && p
          .str("details", "runtimeCode")
          .contains("DEPENDENCY_FAILURE")
      )
      assert(p.header("Retry-After").isEmpty && idsEchoed(p, Some("rid-502"), None))
      assert(factory.runs.get == 3)
      assert(metric(q, "p10_p9_runs_total{unit=\"query-api\"}") == 3L)
      assert(metric(q, "p10_p9_retries_total{unit=\"query-api\"}") == 2L)
      // S5: a failed P9 run is persisted; explain shows the attempts.
      val x = get(e, "/v1/explain/" + p.str("details", "queryId").get, bearer(clientToken))
      assert(x.status == 200)
      assert(
        J.intAt(x.json.get, "service", "attempts").contains(3) && J
          .intAt(x.json.get, "service", "retries")
          .contains(2)
      )
      assert(J.strAt(x.json.get, "service", "error").contains("DOWNSTREAM_FAILURE"))
      assert(J.strAt(x.json.get, "runtime", "error", "code").contains("DEPENDENCY_FAILURE"))
    } finally { q.stop(); e.stop() }
  }

  test(
    "HANG with a lowered stage timeout (internal factory): 504 DOWNSTREAM_TIMEOUT after 1 + maxRetries"
  ) {
    val dir = freshDir("hang")
    val factory = new ConfiguredFactory(
      RuntimeConfig.default.withTimeout(StageName.METRICS, 200L),
      () => new FaultInjector().set(PortName.METRICS_STORE, FaultMode.HANG),
      fixture
    )
    withUnit(startQuery(queryConfig(dir), factory = factory)) { q =>
      val p = post(q, TestData.body(TestData.Rq1f), bearer(clientToken))
      assert(
        p.status == 504 && err(p).contains("DOWNSTREAM_TIMEOUT") && retryable(p).contains(true)
      )
      assert(
        p.str("details", "stage").contains("METRICS") && p
          .str("details", "runtimeCode")
          .contains("STAGE_TIMEOUT")
      )
      assert(p.str("details", "queryId").exists(_.matches(QueryIdRe)))
      assert(factory.runs.get == 2)
    }
  }

  test(
    "a retryable failure releases the key: the same key executes again after the dependency recovers"
  ) {
    val dir = freshDir("release")
    val toggle = metricsFail
    val factory = failing(toggle)
    withUnit(startQuery(queryConfig(dir).copy(maxRetries = 0), factory = factory)) { q =>
      val a =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "rel-1")
      assert(a.status == 502)
      toggle.faults = Vector.empty
      val b =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "rel-1")
      assert(b.status == 200 && b.header("Idempotency-Replayed").isEmpty)
      assert(b.str("queryId") != a.str("details", "queryId"))
      assert(factory.runs.get == 2)
    }
  }

  test("idempotency TTL expiry (injected clock): the same key executes again with a new query ID") {
    val dir = freshDir("ttl")
    val clock = new ManualClock(1_800_000_000_000L)
    val counting = new CountingFactory(new FixtureRuntimeFactory(fixture))
    val cfg = queryConfig(dir).copy(idempotencyTtlSeconds = 60L, jobTtlSeconds = 60L)
    withUnit(startQuery(cfg, factory = counting, clock = clock)) { q =>
      val a =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "ttl-1")
      val b =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "ttl-1")
      assert(a.status == 200 && b.body == a.body && counting.runs.get == 1)
      clock.advance(59_000L)
      assert(
        post(
          q,
          TestData.body(TestData.Rq1f),
          bearer(clientToken),
          "Idempotency-Key" -> "ttl-1"
        ).body == a.body
      )
      clock.advance(1_001L)
      val c =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "ttl-1")
      assert(
        c.status == 200 && c.header("Idempotency-Replayed").isEmpty && c.str("queryId") != a.str(
          "queryId"
        )
      )
      assert(counting.runs.get == 2)
    }
  }

  test(
    "idempotency store full of live entries: 503 IDEMPOTENCY_STORE_FULL with Retry-After; unkeyed requests run"
  ) {
    val dir = freshDir("idemfull")
    val clock = new ManualClock(1_800_000_000_000L)
    val cfg = queryConfig(dir).copy(idempotencyMaxEntries = 1, idempotencyTtlSeconds = 60L)
    withUnit(startQuery(cfg, clock = clock)) { q =>
      assert(
        post(
          q,
          TestData.body(TestData.Rq1f),
          bearer(clientToken),
          "Idempotency-Key" -> "f-1"
        ).status == 200
      )
      val full =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "f-2")
      assert(
        full.status == 503 && err(full).contains("IDEMPOTENCY_STORE_FULL") && retryable(full)
          .contains(true)
      )
      assert(full.header("Retry-After").contains("60"))
      assert(post(q, TestData.body(TestData.Rq1f), bearer(clientToken)).status == 200)
      clock.advance(60_000L)
      assert(
        post(
          q,
          TestData.body(TestData.Rq1f),
          bearer(clientToken),
          "Idempotency-Key" -> "f-2"
        ).status == 200
      )
    }
  }

  test(
    "U2: an async job that fails retryably keeps its stored 202; a new key creates a new job that runs"
  ) {
    val dir = freshDir("u2")
    val toggle = metricsFail
    val factory = failing(toggle)
    withUnit(startQuery(queryConfig(dir).copy(maxRetries = 0), factory = factory)) { q =>
      val a = post(q, asyncBody, bearer(clientToken), "Idempotency-Key" -> "u2-1")
      val jobId = a.str("jobId").get
      assert(
        awaitTrue(get(q, "/v1/jobs/" + jobId, bearer(clientToken)).str("state").contains("FAILED"))
      )
      val st = get(q, "/v1/jobs/" + jobId, bearer(clientToken))
      assert(st.str("error", "error").contains("DOWNSTREAM_FAILURE"))
      assert(st.json.flatMap(J.boolAt(_, "error", "retryable")).contains(true))
      assert(J.intAt(st.json.get, "error", "httpStatus").contains(502))
      val runs = factory.runs.get
      val replay = post(q, asyncBody, bearer(clientToken), "Idempotency-Key" -> "u2-1")
      assert(
        replay.status == 202 && replay.body == a.body && replay
          .header("Idempotency-Replayed")
          .contains("true")
      )
      assert(factory.runs.get == runs)
      toggle.faults = Vector.empty
      val b = post(q, asyncBody, bearer(clientToken), "Idempotency-Key" -> "u2-2")
      val jobB = b.str("jobId").get
      assert(jobB != jobId)
      assert(
        awaitTrue(
          get(q, "/v1/jobs/" + jobB, bearer(clientToken)).str("state").contains("SUCCEEDED")
        )
      )
      assert(factory.runs.get == runs + 1)
    }
  }

  /** Wraps a store; the first `conflicts` puts report Conflict without writing. */
  private final class ConflictingStore(inner: QueryRecordStore, conflicts: Int)
      extends QueryRecordStore {
    private val left = new AtomicInteger(conflicts)
    def put(
        q: String,
        r: Array[Byte],
        e: Vector[String],
        g: CommitGuard,
        c: CallContext
    ): PutResult =
      if (left.getAndDecrement() > 0) PutResult.Conflict else inner.put(q, r, e, g, c)
    def get(q: String, c: CallContext): Option[Array[Byte]] = inner.get(q, c)
    def queriesCiting(e: String, c: CallContext): Vector[String] = inner.queriesCiting(e, c)
    def ready(w: Boolean): Boolean = inner.ready(w)
  }

  test(
    "U4/V3: a write conflict is 500 INTERNAL_ERROR (not retryable), releases the key, and fails an async job"
  ) {
    val dir = freshDir("u4")
    val counting = new CountingFactory(new FixtureRuntimeFactory(fixture))
    val store = new ConflictingStore(localStore(dir), 2)
    withUnit(startQuery(queryConfig(dir), factory = counting, store = store)) { q =>
      val a =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "u4-1")
      assert(a.status == 500 && err(a).contains("INTERNAL_ERROR") && retryable(a).contains(false))
      assert(a.str("details", "queryId").exists(_.matches(QueryIdRe)))
      val j = post(q, asyncBody, bearer(clientToken))
      val jobId = j.str("jobId").get
      assert(
        awaitTrue(get(q, "/v1/jobs/" + jobId, bearer(clientToken)).str("state").contains("FAILED"))
      )
      val st = get(q, "/v1/jobs/" + jobId, bearer(clientToken))
      assert(st.str("error", "error").contains("INTERNAL_ERROR"))
      assert(st.json.flatMap(J.boolAt(_, "error", "retryable")).contains(false))
      // Released (U4): the same key executes again.
      val b =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "u4-1")
      assert(b.status == 200 && b.header("Idempotency-Replayed").isEmpty)
      assert(counting.runs.get == 3)
    }
  }

  /** A store whose writes (or reads) block until released; the delegate still honours the guard. */
  private final class BlockingStore(inner: QueryRecordStore, blockPut: Boolean, blockRead: Boolean)
      extends QueryRecordStore {
    val release = new CountDownLatch(1)
    val putResults = new java.util.concurrent.ConcurrentLinkedQueue[PutResult]()
    def put(
        q: String,
        r: Array[Byte],
        e: Vector[String],
        g: CommitGuard,
        c: CallContext
    ): PutResult = {
      if (blockPut) release.await(30, TimeUnit.SECONDS)
      val res = inner.put(q, r, e, g, c)
      putResults.add(res)
      res
    }
    def get(q: String, c: CallContext): Option[Array[Byte]] = {
      if (blockRead) release.await(30, TimeUnit.SECONDS)
      inner.get(q, c)
    }
    def queriesCiting(e: String, c: CallContext): Vector[String] = {
      if (blockRead) release.await(30, TimeUnit.SECONDS)
      inner.queriesCiting(e, c)
    }
    def ready(w: Boolean): Boolean = inner.ready(w)
  }

  test(
    "store timeout: 504 STORE_TIMEOUT, key released, and (I-m) the late write never makes a record appear"
  ) {
    val dir = freshDir("storetimeout")
    val store = new BlockingStore(localStore(dir), blockPut = true, blockRead = false)
    val cfg = queryConfig(dir).copy(storeTimeoutMs = 200L)
    val q = startQuery(cfg, store = store)
    val e = startEvidence(dir)
    try {
      val p =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "st-1")
      assert(p.status == 504 && err(p).contains("STORE_TIMEOUT") && retryable(p).contains(true))
      val qid = p.str("details", "queryId").get
      val async = post(q, asyncBody, bearer(clientToken))
      val jobId = async.str("jobId").get
      assert(
        awaitTrue(get(q, "/v1/jobs/" + jobId, bearer(clientToken)).str("state").contains("FAILED"))
      )
      val st = get(q, "/v1/jobs/" + jobId, bearer(clientToken))
      assert(
        st.str("error", "error").contains("STORE_TIMEOUT") && st.json
          .flatMap(J.boolAt(_, "error", "retryable"))
          .contains(true)
      )
      store.release.countDown()
      assert(awaitTrue(store.putResults.size >= 2))
      assert(store.putResults.toArray.forall(_ == PutResult.Aborted))
      val x = get(e, "/v1/explain/" + qid, bearer(clientToken))
      assert(x.status == 404 && err(x).contains("QUERY_NOT_FOUND"))
      // The key was released: the same key executes now that writes go through.
      val again =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "st-1")
      assert(again.status == 200 && again.str("queryId") != Some(qid))
    } finally { q.stop(); e.stop() }
  }

  test("evidence-api store timeout: evidence and explain give 504 STORE_TIMEOUT") {
    val dir = freshDir("evtimeout")
    localStore(dir)
    val store =
      new BlockingStore(new LocalDirectoryRecordStore(dir), blockPut = false, blockRead = true)
    withUnit(startEvidence(dir, store = store, timeoutMs = 200L)) { e =>
      val a = get(e, "/v1/evidence/ev1:" + "1" * 32, bearer(clientToken))
      assert(a.status == 504 && err(a).contains("STORE_TIMEOUT") && retryable(a).contains(true))
      val b = get(e, "/v1/explain/qry-" + "A" * 26, bearer(clientToken))
      assert(b.status == 504 && err(b).contains("STORE_TIMEOUT"))
      store.release.countDown()
    }
  }

  test("graph timeout: 504 GRAPH_TIMEOUT for node and neighbours") {
    val release = new CountDownLatch(1)
    val inner = new FixtureGraphExplorationSource(fixture)
    val slow = new GraphExplorationPort {
      def adapter: String = inner.adapter
      def graphRunId: String = inner.graphRunId
      def window: (Int, Int) = inner.window
      def servedEdgeTypes: Set[String] = inner.servedEdgeTypes
      def node(id: String, ctx: CallContext): Option[GraphNode] = {
        release.await(30, TimeUnit.SECONDS)
        inner.node(id, ctx)
      }
      def neighbors(q: NeighborQuery, ctx: CallContext): NeighborOutcome = {
        release.await(30, TimeUnit.SECONDS)
        inner.neighbors(q, ctx)
      }
    }
    try
      withUnit(startGraph(port = slow, timeoutMs = 200L)) { g =>
        val a = get(g, "/v1/graph/nodes/scr1:00000000000000000000000000000001", bearer(clientToken))
        assert(a.status == 504 && err(a).contains("GRAPH_TIMEOUT") && retryable(a).contains(true))
        val b = get(
          g,
          "/v1/graph/nodes/scr1:00000000000000000000000000000001/neighbors",
          bearer(clientToken)
        )
        assert(b.status == 504 && err(b).contains("GRAPH_TIMEOUT"))
        assert(metric(g, "p10_timeouts_total{unit=\"graph-api\",kind=\"graph\"}") == 2L)
      }
    finally release.countDown()
  }

  test(
    "breaker unit: closed -> open -> half-open (one trial) -> closed, and half-open -> open (injected clock)"
  ) {
    val clock = new ManualClock(0L)
    val b = new Breaker("t", 2, 1000L, clock)
    assert(b.current == Breaker.State.CLOSED && b.acquire().isEmpty)
    b.failure()
    assert(b.current == Breaker.State.CLOSED)
    b.success()
    b.failure()
    assert(b.current == Breaker.State.CLOSED) // success reset the consecutive count
    b.failure()
    assert(b.current == Breaker.State.OPEN && b.acquire().contains(1000L))
    clock.advance(400L)
    assert(b.acquire().contains(600L))
    clock.advance(600L)
    assert(b.current == Breaker.State.HALF_OPEN)
    assert(b.acquire().isEmpty) // the trial
    assert(b.acquire().nonEmpty) // a second caller waits for the trial
    b.success()
    assert(b.current == Breaker.State.CLOSED && b.acquire().isEmpty)
    b.failure(); b.failure()
    clock.advance(1000L)
    assert(b.acquire().isEmpty)
    b.failure()
    assert(b.current == Breaker.State.OPEN)
    clock.advance(1000L)
    assert(b.acquire().isEmpty)
    b.neutral() // the trial ended without a verdict: the slot is free again
    assert(b.acquire().isEmpty)
  }

  test(
    "runtime breaker over HTTP: opens, fails fast with 503 + Retry-After, readyz 503 while open, closes on a trial"
  ) {
    val dir = freshDir("breaker")
    val clock = new ManualClock(1_800_000_000_000L)
    val toggle = metricsFail
    val factory = failing(toggle)
    val cfg = queryConfig(dir).copy(
      maxRetries = 0,
      common = common("query-api").copy(breakerThreshold = 2, breakerOpenMs = 30000L)
    )
    withUnit(startQuery(cfg, factory = factory, clock = clock)) { q =>
      assert(post(q, TestData.body(TestData.Rq1f), bearer(clientToken)).status == 502)
      assert(post(q, TestData.body(TestData.Rq1f), bearer(clientToken)).status == 502)
      val open =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "br-1")
      assert(
        open.status == 503 && err(open).contains("DEPENDENCY_UNAVAILABLE") && retryable(open)
          .contains(true)
      )
      assert(
        open.header("Retry-After").contains("30") && open
          .str("details", "retryAfterSeconds")
          .isEmpty
      )
      assert(J.intAt(open.json.get, "details", "retryAfterSeconds").contains(30))
      assert(open.str("details", "queryId").exists(_.matches(QueryIdRe)))
      assert(factory.runs.get == 2)
      assert(get(q, "/healthz").status == 200)
      val r = get(q, "/readyz")
      assert(r.status == 503 && r.str("status").contains("NOT_READY"))
      assert(
        J.arrAt(r.json.get, "checks")
          .exists(c =>
            J.strAt(c, "name").contains("runtime") && J.strAt(c, "status").contains("OPEN")
          )
      )
      assert(metric(q, "p10_breaker_state{unit=\"query-api\",breaker=\"runtime\"}") == 1L)
      clock.advance(30_000L)
      assert(metric(q, "p10_breaker_state{unit=\"query-api\",breaker=\"runtime\"}") == 2L)
      assert(get(q, "/readyz").status == 200)
      toggle.faults = Vector.empty
      // The released key executes as the half-open trial; success closes the breaker.
      assert(
        post(
          q,
          TestData.body(TestData.Rq1f),
          bearer(clientToken),
          "Idempotency-Key" -> "br-1"
        ).status == 200
      )
      assert(metric(q, "p10_breaker_state{unit=\"query-api\",breaker=\"runtime\"}") == 0L)
      // Open again, then a failing trial reopens it.
      toggle.faults = Vector(PortName.METRICS_STORE -> FaultMode.FAIL)
      post(q, TestData.body(TestData.Rq1f), bearer(clientToken))
      post(q, TestData.body(TestData.Rq1f), bearer(clientToken))
      assert(post(q, TestData.body(TestData.Rq1f), bearer(clientToken)).status == 503)
      clock.advance(30_000L)
      assert(post(q, TestData.body(TestData.Rq1f), bearer(clientToken)).status == 502)
      assert(post(q, TestData.body(TestData.Rq1f), bearer(clientToken)).status == 503)
      assert(get(q, "/readyz").status == 503)
    }
  }
}
