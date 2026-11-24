package scholarchain.services

import java.io.ByteArrayInputStream
import java.net.URI
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.util.concurrent.{CountDownLatch, TimeUnit}

import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.WireValue
import scholarchain.services.common.*
import scholarchain.services.evidence.EvidenceApi
import scholarchain.services.lifecycle.Probe
import scholarchain.services.query.*

/** P10-S1R1 repairs: F1 (job deadline vs worker race), F2 (ownership before the scan cap), F3
  * (transport checks inside unsupported fields), F4 (cascade, audit:all, full job store, chunked
  * 413) and F5 (graph integer tokens beyond 32 bits).
  */
final class RepairR1Spec extends AnyFunSuite with ServiceTestSupport {

  private val asyncBody =
    TestData.body(TestData.Rq1f, "execution" -> J.obj("mode" -> J.str("ASYNCHRONOUS")))
  private def err(p: Probe): Option[String] = p.str("error")

  // ------------------------------------------------------------------------------------- F1

  test("F1: JobStore never moves a terminal job back to a non-terminal state") {
    val clock = new ManualClock(1_800_000_000_000L)
    val store = new JobStore(60_000L, 10, clock, _ => ())
    val now = clock.millis()
    val job = Job(
      "job-" + "A" * 26,
      "qry-" + "A" * 26,
      "local-client",
      now,
      now,
      None,
      None,
      JobState.QUEUED,
      JobStage.QUEUED,
      None,
      0,
      None,
      None
    )
    assert(store.create(job))
    store.update(job.jobId)((j, t) =>
      j.copy(
        state = JobState.FAILED,
        stage = JobStage.DONE,
        completedAt = Some(t),
        error = Some(ApiError.workflowTimeout)
      )
    )
    val after = store.update(job.jobId)((j, t) =>
      j.copy(state = JobState.RUNNING, stage = JobStage.RUNTIME, startedAt = Some(t), attempts = 3)
    )
    assert(
      after.exists(j => j.state == JobState.FAILED && j.stage == JobStage.DONE && j.attempts == 0)
    )
    clock.advance(60_000L)
    assert(store.get(job.jobId).isEmpty) // terminal, so evictable
  }

  test(
    "F1: a deadline that lands between the worker's RUNNING CAS and its job update leaves the job FAILED"
  ) {
    val dir = freshDir("f1")
    val clock = new ManualClock(1_800_000_000_000L)
    val inHook = new CountDownLatch(1)
    val release = new CountDownLatch(1)
    val hooks: QueryHooks = _ => {
      inHook.countDown()
      release.await(30, TimeUnit.SECONDS)
    }
    val logs = new LogCapture
    val cfg = queryConfig(dir).copy(
      jobDeadlineMs = 60_000L,
      jobTtlSeconds = 60L,
      idempotencyTtlSeconds = 60L
    )
    val q = QueryApi.start(
      cfg,
      auth,
      QueryDeps(new FixtureRuntimeFactory(fixture), localStore(dir), clock, logs.sink, hooks)
    )
    withUnit(q) { q =>
      val a = post(q, asyncBody, bearer(clientToken))
      val jobId = a.str("jobId").get
      def job(): Probe = get(q, "/v1/jobs/" + jobId, bearer(clientToken))
      assert(inHook.await(10, TimeUnit.SECONDS)) // the worker won QUEUED -> RUNNING and is paused
      clock.advance(60_001L) // the deadline fires now: RUNNING -> ABANDONED, job FAILED
      assert(awaitTrue(job().str("state").contains("FAILED")))
      release.countDown() // the worker's RUNNING update now runs, then P9, then late persistence
      assert(logs.await("late_record_persisted"))
      val j = job()
      assert(j.str("state").contains("FAILED") && j.str("stage").contains("DONE"))
      assert(j.str("error", "error").contains("WORKFLOW_TIMEOUT"))
      val r = get(q, "/v1/jobs/" + jobId + "/result", bearer(clientToken))
      assert(r.status == 409 && err(r).contains("JOB_FAILED"))
      assert(r.str("details", "cause", "error").contains("WORKFLOW_TIMEOUT"))
      clock.advance(60_000L) // TTL after completion: the terminal job is evicted
      val gone = job()
      assert(gone.status == 404 && err(gone).contains("JOB_NOT_FOUND"))
    }
  }

  // ------------------------------------------------------------------------------------- F2

  private val ev = "ev1:" + "d" * 32

  private def writeRecord(store: QueryRecordStore, qid: String, principal: String): Unit = {
    val rec = J.obj(
      "schemaVersion" -> J.str("p10-query-record-v1"),
      "queryId" -> J.str(qid),
      "principal" -> J.str(principal),
      "evidence" -> J.arr(
        Vector(
          J.obj(
            "item" -> J
              .obj("evidenceId" -> J.str(ev), "evidenceType" -> J.str("METRIC"), "text" -> J.nul),
            "quarantined" -> J.bool(false),
            "record" -> J.obj(
              "label" -> J.str("EV-T"),
              "kind" -> J.str("DETERMINISTIC"),
              "payload" -> J.obj()
            )
          )
        )
      )
    )
    val res =
      store.put(qid, J.bytes(rec), Vector(ev), new CommitGuard, CallContext("0" * 31 + "1", "t"))
    assert(res == PutResult.Committed)
  }

  private def qid(prefix: Char, i: Int): String = "qry-" + prefix.toString * 25 + i

  private def evidenceUnit(dir: Path, store: QueryRecordStore, maxScan: Int): RunningUnit =
    EvidenceApi.start(
      EvidenceConfig(common("evidence-api"), dir, 2000L),
      auth,
      EvidenceApi.Deps(store, Clock.system, _ => (), maxScan)
    )

  test("F2: another principal's earlier entries no longer cause a false 404 under the scan cap") {
    val dir = freshDir("f2")
    val store = localStore(dir)
    (1 to 5).foreach(i =>
      writeRecord(store, qid('A', i), "local-other")
    ) // sort before the client's
    writeRecord(store, qid('Z', 1), "local-client")
    withUnit(evidenceUnit(dir, new LocalDirectoryRecordStore(dir), maxScan = 3)) { e =>
      val mine = get(e, "/v1/evidence/" + ev, bearer(clientToken))
      assert(mine.status == 200, mine.body)
      assert(J.strVector(J.get(mine.json.get, "inBundleOfQueryIds").get) == Vector(qid('Z', 1)))
      // The remaining cap (documented provisional limit): at most maxScan own records are read, so
      // the listing of a principal with more own entries is cut at the cap.
      val other = get(e, "/v1/evidence/" + ev, bearer(otherToken))
      assert(other.status == 200)
      assert(
        J.strVector(J.get(other.json.get, "inBundleOfQueryIds").get) == (1 to 3).map(qid('A', _))
      )
    }
    // A store without a per-principal index (the trait default) scans before ownership; under the cap
    // the client can still miss its own entry. This is the documented limit of such a store.
    val unindexed = new QueryRecordStore {
      private val inner = new LocalDirectoryRecordStore(dir)
      def put(
          q: String,
          r: Array[Byte],
          e: Vector[String],
          g: CommitGuard,
          c: CallContext
      ): PutResult =
        inner.put(q, r, e, g, c)
      def get(q: String, c: CallContext): Option[Array[Byte]] = inner.get(q, c)
      def queriesCiting(e: String, c: CallContext): Vector[String] = inner.queriesCiting(e, c)
      def ready(w: Boolean): Boolean = inner.ready(w)
    }
    withUnit(evidenceUnit(dir, unindexed, maxScan = 3)) { e =>
      assert(get(e, "/v1/evidence/" + ev, bearer(clientToken)).status == 404)
    }
    withUnit(evidenceUnit(dir, unindexed, maxScan = 1000)) { e =>
      assert(get(e, "/v1/evidence/" + ev, bearer(clientToken)).status == 200)
    }
  }

  // ------------------------------------------------------------------------------------- F3

  test(
    "F3: transport checks run inside known-but-unsupported fields before the 422, and keep the key"
  ) {
    val dir = freshDir("f3")
    val counting = new CountingFactory(new FixtureRuntimeFactory(fixture))
    withUnit(startQuery(queryConfig(dir), factory = counting)) { q =>
      val nested = "{\"question\":\"q\",\"analysis\":{\"includePaths\":{\"maxBundleItems\":40}}}"
      val p = post(q, nested, bearer(clientToken), "Idempotency-Key" -> "f3-key")
      assert(p.status == 400 && err(p).contains("UNKNOWN_FIELD"))
      assert(p.str("details", "field").contains("analysis.includePaths.maxBundleItems"))
      def field(body: String): (Int, Option[String], Option[String]) = {
        val r = post(q, body, bearer(clientToken))
        (r.status, err(r), r.str("details", "field"))
      }
      val qq = J.render(J.str(TestData.Rq1f))
      assert(
        field("{\"question\":" + qq + ",\"analysis\":{\"includePaths\":\"yes\"}}") ==
          (400, Some("INVALID_REQUEST"), Some("analysis.includePaths"))
      )
      assert(
        field("{\"question\":" + qq + ",\"analysis\":{\"rankingMetric\":5}}") ==
          (400, Some("INVALID_REQUEST"), Some("analysis.rankingMetric"))
      )
      assert(
        field("{\"question\":" + qq + ",\"analysis\":{\"rankingMetric\":\"" + "m" * 129 + "\"}}") ==
          (400, Some("INVALID_REQUEST"), Some("analysis.rankingMetric"))
      )
      assert(
        field(
          "{\"question\":" + qq + ",\"analysis\":{\"rankingMetric\":[\"" + "m" * 200 + "\"]}}"
        )._1 == 400
      )
      assert(
        field("{\"question\":" + qq + ",\"retrieval\":{\"graphLimit\":{\"a\":1}}}") ==
          (400, Some("UNKNOWN_FIELD"), Some("retrieval.graphLimit.a"))
      )
      assert(
        field("{\"question\":" + qq + ",\"constraints\":{\"topics\":[{\"inject\":1}]}}") ==
          (400, Some("UNKNOWN_FIELD"), Some("constraints.topics[0].inject"))
      )
      assert(
        field("{\"question\":" + qq + ",\"analysis\":{\"includePaths\":true}}") ==
          (422, Some("UNSUPPORTED_CONSTRAINT"), Some("analysis.includePaths"))
      )
      assert(counting.runs.get == 0)
      // The 400 did not consume the key: a corrected request with the same key executes.
      val ok =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "f3-key")
      assert(ok.status == 200 && ok.header("Idempotency-Replayed").isEmpty)
      assert(counting.runs.get == 1)
    }
  }

  // ------------------------------------------------------------------------------------- F4

  test(
    "F4 R7(c): evicting a job evicts its idempotency entry; the same key then runs with a new jobId"
  ) {
    val dir = freshDir("f4cascade")
    val cfg = queryConfig(dir).copy(jobMaxEntries = 1, idempotencyMaxEntries = 1)
    withUnit(startQuery(cfg)) { q =>
      def done(id: String) =
        awaitTrue(get(q, "/v1/jobs/" + id, bearer(clientToken)).str("state").contains("SUCCEEDED"))
      val a = post(q, asyncBody, bearer(clientToken), "Idempotency-Key" -> "cascade")
      val jobA = a.str("jobId").get
      assert(done(jobA))
      val replay = post(q, asyncBody, bearer(clientToken), "Idempotency-Key" -> "cascade")
      assert(
        replay.str("jobId").contains(jobA) && replay.header("Idempotency-Replayed").contains("true")
      )
      val b = post(q, asyncBody, bearer(clientToken)) // evicts the terminal job A (store of 1)
      assert(b.status == 202 && done(b.str("jobId").get))
      assert(get(q, "/v1/jobs/" + jobA, bearer(clientToken)).status == 404)
      val again = post(q, asyncBody, bearer(clientToken), "Idempotency-Key" -> "cascade")
      assert(again.status == 202 && again.header("Idempotency-Replayed").isEmpty)
      assert(again.str("jobId").exists(id => id != jobA && id.matches("job-[0-9A-Z]{26}")))
    }
  }

  test(
    "F4: audit:all sees another principal's explain and evidence; without it the answer is 404"
  ) {
    val dir = freshDir("f4audit")
    val auditor = Hashes.hex(IdGen.randomBytes(32))
    val auth3 = LocalTokenAuth
      .fromJson(
        LocalTokenAuth.document(
          Vector(
            ("local-client", Hashes.sha256Hex(clientToken), LocalTokenAuth.defaultScopes),
            ("local-other", Hashes.sha256Hex(otherToken), LocalTokenAuth.defaultScopes),
            (
              "local-auditor",
              Hashes.sha256Hex(auditor),
              Vector(Scopes.AuditRead, Scopes.EvidenceRead, Scopes.AuditAll)
            )
          )
        )
      )
      .get
    val q = startQuery(queryConfig(dir))
    val e = EvidenceApi.start(
      EvidenceConfig(common("evidence-api"), dir, 2000L),
      auth3,
      EvidenceApi.Deps(new LocalDirectoryRecordStore(dir), Clock.system, _ => ())
    )
    try {
      val p = post(q, TestData.body(TestData.Rq1f), bearer(clientToken))
      val qidC = p.str("queryId").get
      val evId =
        J.strVector(J.get(J.arrAt(p.json.get, "answer", "claims").head, "evidenceIds").get).head
      val x = get(e, "/v1/explain/" + qidC, bearer(auditor))
      assert(x.status == 200 && x.str("queryId").contains(qidC))
      val evA = get(e, "/v1/evidence/" + evId, bearer(auditor))
      assert(
        evA.status == 200 && J
          .strVector(J.get(evA.json.get, "inBundleOfQueryIds").get)
          .contains(qidC)
      )
      assert(get(e, "/v1/explain/" + qidC, bearer(otherToken)).status == 404)
      assert(get(e, "/v1/evidence/" + evId, bearer(otherToken)).status == 404)
    } finally { q.stop(); e.stop() }
  }

  test("F4: a job store full of live jobs gives 429 QUEUE_FULL and releases the key") {
    val dir = freshDir("f4full")
    val gated = new GatedFactory(new FixtureRuntimeFactory(fixture))
    val cfg = queryConfig(dir).copy(jobMaxEntries = 1, idempotencyMaxEntries = 1, workers = 1)
    withUnit(startQuery(cfg, factory = gated)) { q =>
      val a = post(q, asyncBody, bearer(clientToken))
      assert(gated.entered.tryAcquire(10, TimeUnit.SECONDS))
      val full = post(q, asyncBody, bearer(clientToken), "Idempotency-Key" -> "full-key")
      assert(full.status == 429 && err(full).contains("QUEUE_FULL"))
      assert(
        full.json.flatMap(J.boolAt(_, "retryable")).contains(true) && full
          .header("Retry-After")
          .contains("1")
      )
      assert(full.str("details", "queryId").exists(_.matches("qry-[0-9A-Z]{26}")))
      gated.gate.countDown()
      assert(
        awaitTrue(
          get(q, "/v1/jobs/" + a.str("jobId").get, bearer(clientToken))
            .str("state")
            .contains("SUCCEEDED")
        )
      )
      val again = post(q, asyncBody, bearer(clientToken), "Idempotency-Key" -> "full-key")
      assert(again.status == 202 && again.header("Idempotency-Replayed").isEmpty)
    }
  }

  test(
    "F4: a chunked body with no Content-Length is read to limit + 1 bytes and refused with 413"
  ) {
    val dir = freshDir("f4chunked")
    withUnit(startQuery(queryConfig(dir))) { q =>
      def chunked(body: Array[Byte]): Int = {
        // An InputStream publisher has an unknown length, so the client sends Transfer-Encoding:
        // chunked and no Content-Length.
        val req = HttpRequest
          .newBuilder(URI.create(q.baseUrl + "/v1/query"))
          .header("Content-Type", "application/json")
          .header("Authorization", "Bearer " + clientToken)
          .POST(HttpRequest.BodyPublishers.ofInputStream(() => new ByteArrayInputStream(body)))
          .build()
        HttpClient.newHttpClient().send(req, HttpResponse.BodyHandlers.ofString()).statusCode()
      }
      val big = TestData.body("x" * 20000).getBytes(StandardCharsets.UTF_8)
      assert(chunked(big) == 413)
      val atLimit = TestData.body("w" * (16384 - 15)).getBytes(StandardCharsets.UTF_8)
      assert(atLimit.length == 16384)
      assert(chunked(atLimit) == 422) // passes transport; P9 rejects the 16369-character question
      val small = TestData.body(TestData.Rq1f).getBytes(StandardCharsets.UTF_8)
      assert(chunked(small) == 200)
    }
  }

  // ------------------------------------------------------------------------------------- F5

  test(
    "F5/R11: an integer token beyond 32 bits is 422 BOUND_VIOLATION; a non-integer token is 400"
  ) {
    withUnit(startGraph()) { g =>
      def status(params: String): (Int, Option[String]) = {
        val p = get(
          g,
          "/v1/graph/nodes/scr1:00000000000000000000000000000001/neighbors?" + params,
          bearer(clientToken)
        )
        (p.status, err(p))
      }
      Vector(
        "limit=99999999999",
        "depth=99999999999999999999",
        "depth=-99999999999",
        "limit=" + "9" * 200
      )
        .foreach(p => assert(status(p) == (422, Some("BOUND_VIOLATION")), p))
      Vector("limit=1e3", "depth=1.0", "limit=0x10", "depth=--1", "limit=").foreach(p =>
        assert(status(p) == (400, Some("INVALID_PARAMETER")), p)
      )
      assert(status("limit=+5")._1 == 200 && status("depth=+2")._1 == 200)
    }
  }
}
