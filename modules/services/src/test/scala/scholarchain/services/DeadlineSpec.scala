package scholarchain.services

import java.nio.charset.StandardCharsets
import java.util.concurrent.{CountDownLatch, TimeUnit}
import java.util.concurrent.atomic.AtomicLong

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.WireValue
import scholarchain.services.common.*
import scholarchain.services.lifecycle.Probe
import scholarchain.services.query.FixtureRuntimeFactory

/** Deadlines and late runs: U1 (a)/(b), T3 (a)/(b), V1 with the I-o latch-gated store, and I-n. */
final class DeadlineSpec extends AnyFunSuite with ServiceTestSupport {

  private val QueryIdRe = "qry-[0-9A-Z]{26}"
  private val asyncBody =
    TestData.body(TestData.Rq1f, "execution" -> J.obj("mode" -> J.str("ASYNCHRONOUS")))

  private def await(cond: => Boolean, seconds: Int = 20): Boolean = {
    val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds.toLong)
    while (!cond && System.nanoTime() < end) Thread.sleep(50)
    cond
  }

  private def record(store: LocalDirectoryRecordStore, qid: String): Option[WireValue] =
    store
      .get(qid, CallContext("0" * 31 + "1", "t"))
      .flatMap(b => J.parse(new String(b, StandardCharsets.UTF_8)))

  test("U1(a): a synchronous request that expires in the queue never runs and leaves no record") {
    val dir = freshDir("u1a")
    val store = localStore(dir)
    val gated = new GatedFactory(new FixtureRuntimeFactory(fixture))
    val cfg = queryConfig(dir).copy(workers = 1, syncDeadlineMs = 400L)
    withUnit(startQuery(cfg, factory = gated, store = store)) { q =>
      assert(post(q, asyncBody, bearer(clientToken)).status == 202)
      assert(gated.entered.tryAcquire(10, TimeUnit.SECONDS))
      val p = post(q, TestData.body(TestData.Rq1f), bearer(clientToken))
      assert(p.status == 504 && p.str("error").contains("WORKFLOW_TIMEOUT"))
      assert(p.json.flatMap(J.boolAt(_, "retryable")).contains(true))
      val qid = p.str("details", "queryId").get
      assert(qid.matches(QueryIdRe))
      assert(metric(q, "p10_sync_expired_queued_total{unit=\"query-api\"}") == 1L)
      gated.gate.countDown()
      assert(await(metric(q, "p10_jobs_running{unit=\"query-api\"}") == 0L && gated.runs.get == 1))
      Thread.sleep(300)
      assert(gated.runs.get == 1)
      assert(record(store, qid).isEmpty)
    }
  }

  test(
    "U1(b)/R6: a synchronous run past its deadline is not interrupted and is persisted with its flag"
  ) {
    val dir = freshDir("u1b")
    val store = localStore(dir)
    val gated = new GatedFactory(new FixtureRuntimeFactory(fixture))
    val cfg = queryConfig(dir).copy(syncDeadlineMs = 400L)
    withUnit(startQuery(cfg, factory = gated, store = store)) { q =>
      val p = post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "u1b")
      assert(p.status == 504 && p.str("error").contains("WORKFLOW_TIMEOUT"))
      val qid = p.str("details", "queryId").get
      assert(record(store, qid).isEmpty)
      gated.gate.countDown()
      assert(await(record(store, qid).nonEmpty))
      val r = record(store, qid).get
      assert(J.boolAt(r, "abandonedBySyncDeadline").contains(true))
      assert(J.boolAt(r, "abandonedByJobDeadline").contains(false))
      assert(metric(q, "p10_sync_abandoned_total{unit=\"query-api\"}") == 1L)
      // The released key executes again with a new query ID.
      val again =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "u1b")
      assert(again.status == 200 && !again.str("queryId").contains(qid))
    }
  }

  test(
    "T3(b) and I-n: a running job past its deadline stays FAILED WORKFLOW_TIMEOUT after late persistence"
  ) {
    val dir = freshDir("t3b")
    val store = localStore(dir)
    val gated = new GatedFactory(new FixtureRuntimeFactory(fixture))
    val cfg = queryConfig(dir).copy(jobDeadlineMs = 400L)
    withUnit(startQuery(cfg, factory = gated, store = store)) { q =>
      val a = post(q, asyncBody, bearer(clientToken))
      val jobId = a.str("jobId").get
      val qid = a.str("queryId").get
      def job(): Probe = get(q, "/v1/jobs/" + jobId, bearer(clientToken))
      assert(await(job().str("state").contains("FAILED")))
      assert(job().str("error", "error").contains("WORKFLOW_TIMEOUT"))
      gated.gate.countDown()
      assert(await(record(store, qid).nonEmpty))
      assert(J.boolAt(record(store, qid).get, "abandonedByJobDeadline").contains(true))
      val after = job()
      assert(
        after.str("state").contains("FAILED") && after
          .str("error", "error")
          .contains("WORKFLOW_TIMEOUT")
      )
      assert(after.json.flatMap(J.get(_, "resultUrl")).contains(J.nul))
      val res = get(q, "/v1/jobs/" + jobId + "/result", bearer(clientToken))
      assert(res.status == 409 && res.str("error").contains("JOB_FAILED"))
      assert(res.str("details", "cause", "error").contains("WORKFLOW_TIMEOUT"))
      assert(metric(q, "p10_job_abandoned_total{unit=\"query-api\"}") == 1L)
    }
  }

  test(
    "T3(a): a queued job past its deadline is FAILED WORKFLOW_TIMEOUT with attempts 0 and never runs"
  ) {
    val dir = freshDir("t3a")
    val store = localStore(dir)
    val gated = new GatedFactory(new FixtureRuntimeFactory(fixture))
    val cfg = queryConfig(dir).copy(workers = 1, jobDeadlineMs = 400L)
    withUnit(startQuery(cfg, factory = gated, store = store)) { q =>
      assert(post(q, asyncBody, bearer(clientToken)).status == 202)
      assert(gated.entered.tryAcquire(10, TimeUnit.SECONDS))
      val b = post(q, asyncBody, bearer(clientToken))
      val jobB = b.str("jobId").get
      def job(): Probe = get(q, "/v1/jobs/" + jobB, bearer(clientToken))
      assert(await(job().str("state").contains("FAILED")))
      val j = job()
      assert(j.str("error", "error").contains("WORKFLOW_TIMEOUT"))
      assert(J.intAt(j.json.get, "attempts").contains(0))
      assert(j.json.flatMap(J.get(_, "startedAt")).contains(J.nul))
      gated.gate.countDown()
      Thread.sleep(500)
      assert(gated.runs.get == 1)
      assert(record(store, b.str("queryId").get).isEmpty)
    }
  }

  /** I-o: a store that records the clock instant its write was entered (step 8 is done by then) and
    * blocks until the test has observed the deadline firing. `failWrites` makes the write fail.
    */
  private final class LatchedStore(
      inner: QueryRecordStore,
      clock: Clock,
      failWrites: Boolean = false
  ) extends QueryRecordStore {
    val entered = new AtomicLong(0L)
    val release = new CountDownLatch(1)
    def put(
        q: String,
        r: Array[Byte],
        e: Vector[String],
        g: CommitGuard,
        c: CallContext
    ): PutResult = {
      entered.compareAndSet(0L, clock.nanos())
      release.await(60, TimeUnit.SECONDS)
      if (failWrites) PutResult.Failed else inner.put(q, r, e, g, c)
    }
    def get(q: String, c: CallContext): Option[Array[Byte]] = inner.get(q, c)
    def queriesCiting(e: String, c: CallContext): Vector[String] = inner.queriesCiting(e, c)
    def ready(w: Boolean): Boolean = inner.ready(w)
  }

  private def stored(inner: LocalDirectoryRecordStore, qid: String): WireValue =
    record(inner, qid).get

  test(
    "V1 with I-o: a deadline that fires inside the step 10 write has no effect once step 8 completed"
  ) {
    val dir = freshDir("v1")
    val clock = new ManualClock(1_800_000_000_000L)
    val inner = localStore(dir)
    val latched = new LatchedStore(inner, clock)
    val logs = new LogCapture
    val deadlineMs = 60000L
    // The store timeout is real time and far longer than the test; deadlines follow the manual clock.
    val cfg = queryConfig(dir).copy(syncDeadlineMs = deadlineMs, storeTimeoutMs = 30000L)
    withUnit(startQuery(cfg, store = latched, clock = clock, logs = logs)) { q =>
      val sent = clock.nanos()
      val holder = new java.util.concurrent.atomic.AtomicReference[Probe]()
      val t =
        new Thread(() => holder.set(post(q, TestData.body(TestData.Rq1f), bearer(clientToken))))
      t.start()
      assert(awaitTrue(latched.entered.get != 0L))
      val stepEight = latched.entered.get
      clock.advance(deadlineMs + 1L)
      // The test observes the deadline instant: the sweeper fired after COMPLETED had won.
      assert(logs.await("deadline_after_completion"))
      latched.release.countDown()
      t.join(60000)
      val p = holder.get
      val responded = clock.nanos()
      assert(p.status == 200, p.body)
      assert(stepEight - sent < deadlineMs * 1000000L) // step 8 finished before the deadline
      assert(responded - sent > deadlineMs * 1000000L) // the response came after it
      val r = stored(inner, p.str("queryId").get)
      assert(J.boolAt(r, "abandonedBySyncDeadline").contains(false))
      assert(J.boolAt(r, "abandonedByJobDeadline").contains(false))
      assert(metric(q, "p10_sync_abandoned_total{unit=\"query-api\"}") == 0L)
      assert(logs.events("sync_deadline_abandoned").isEmpty)
    }
  }

  test("V1 asynchronous twin: a job deadline inside the step 10 write leaves the job SUCCEEDED") {
    val dir = freshDir("v1async")
    val clock = new ManualClock(1_800_000_000_000L)
    val inner = localStore(dir)
    val latched = new LatchedStore(inner, clock)
    val logs = new LogCapture
    val cfg = queryConfig(dir).copy(jobDeadlineMs = 60000L, storeTimeoutMs = 30000L)
    withUnit(startQuery(cfg, store = latched, clock = clock, logs = logs)) { q =>
      val a = post(q, asyncBody, bearer(clientToken))
      val jobId = a.str("jobId").get
      assert(awaitTrue(latched.entered.get != 0L))
      clock.advance(60001L)
      assert(logs.await("deadline_after_completion"))
      latched.release.countDown()
      assert(
        await(get(q, "/v1/jobs/" + jobId, bearer(clientToken)).str("state").contains("SUCCEEDED"))
      )
      val res = get(q, "/v1/jobs/" + jobId + "/result", bearer(clientToken))
      assert(res.status == 200 && res.str("jobId").contains(jobId))
      val r = stored(inner, a.str("queryId").get)
      assert(J.boolAt(r, "abandonedByJobDeadline").contains(false))
      assert(J.boolAt(r, "abandonedBySyncDeadline").contains(false))
      assert(metric(q, "p10_job_abandoned_total{unit=\"query-api\"}") == 0L)
    }
  }

  test(
    "I-n: an abandoned job whose late write fails keeps WORKFLOW_TIMEOUT; the failure is logged and counted"
  ) {
    val dir = freshDir("in")
    val clock = new ManualClock(1_800_000_000_000L)
    val inner = localStore(dir)
    val failingStore = new LatchedStore(inner, clock, failWrites = true)
    failingStore.release.countDown()
    val gated = new GatedFactory(new FixtureRuntimeFactory(fixture))
    val logs = new LogCapture
    val cfg = queryConfig(dir).copy(jobDeadlineMs = 60000L)
    withUnit(startQuery(cfg, factory = gated, store = failingStore, clock = clock, logs = logs)) {
      q =>
        val a = post(q, asyncBody, bearer(clientToken))
        val jobId = a.str("jobId").get
        assert(gated.entered.tryAcquire(10, TimeUnit.SECONDS))
        clock.advance(60001L)
        def job(): Probe = get(q, "/v1/jobs/" + jobId, bearer(clientToken))
        assert(await(job().str("state").contains("FAILED")))
        assert(job().str("error", "error").contains("WORKFLOW_TIMEOUT"))
        gated.gate.countDown()
        assert(logs.await("late_persist_failed"))
        assert(metric(q, "p10_late_persist_failures_total{unit=\"query-api\"}") == 1L)
        val after = job()
        assert(
          after.str("state").contains("FAILED") && after
            .str("error", "error")
            .contains("WORKFLOW_TIMEOUT")
        )
        assert(record(inner, a.str("queryId").get).isEmpty)
        assert(metric(q, "p10_job_abandoned_total{unit=\"query-api\"}") == 1L)
    }
  }
}
