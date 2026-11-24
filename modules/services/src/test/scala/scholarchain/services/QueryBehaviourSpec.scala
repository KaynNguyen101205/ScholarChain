package scholarchain.services

import java.util.concurrent.{Callable, Executors, TimeUnit}

import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.rag.runtime.{FaultInjector, RuntimeConfig}
import scholarchain.services.common.J
import scholarchain.services.lifecycle.Probe
import scholarchain.services.query.FixtureRuntimeFactory

/** Part A behaviour tests of query-api: the context-budget 429, QUEUE_FULL, idempotent replay with
  * one P9 run and 8 concurrent duplicates (V5), and §10 non-exposure over HTTP.
  */
final class QueryBehaviourSpec extends AnyFunSuite with ServiceTestSupport {

  private val QueryIdRe = "qry-[0-9A-Z]{26}"

  test(
    "429 CONTEXT_BUDGET_EXCEEDED end to end: RQ3-V with maxBundleItems = 40 via the internal factory"
  ) {
    val dir = freshDir("budget")
    val factory = new ConfiguredFactory(
      RuntimeConfig.default.copy(maxBundleItems = 40),
      () => new FaultInjector,
      fixture
    )
    withUnit(startQuery(queryConfig(dir), factory = factory)) { q =>
      val p =
        post(q, TestData.body(TestData.Rq3v), bearer(clientToken), "Idempotency-Key" -> "budget-1")
      assert(p.status == 429)
      assert(p.str("error").contains("CONTEXT_BUDGET_EXCEEDED"))
      assert(p.json.flatMap(J.boolAt(_, "retryable")).contains(false))
      assert(p.header("Retry-After").isEmpty)
      assert(p.str("details", "stage").contains("EVIDENCE"))
      assert(p.str("details", "runtimeCode").contains("BUNDLE_OVER_BUDGET"))
      assert(p.str("details", "queryId").exists(_.matches(QueryIdRe)))
      assert(p.json.flatMap(J.at(_, "details", "retryAfterSeconds")).isEmpty)
      assert(
        p.str("dataMode").contains("SYNTHETIC_FIXTURE") && p
          .str("fixture")
          .contains("p9-l1-runtime-fixture-v1")
      )
      assert(factory.runs.get == 1)
      // A stored final outcome (R7(a)): the replay is byte-identical and runs nothing.
      val r =
        post(q, TestData.body(TestData.Rq3v), bearer(clientToken), "Idempotency-Key" -> "budget-1")
      assert(
        r.status == 429 && r.body == p.body && r.header("Idempotency-Replayed").contains("true")
      )
      assert(factory.runs.get == 1)
    }
  }

  test("QUEUE_FULL is 429, retryable, with Retry-After and details.queryId; the key is released") {
    val dir = freshDir("queue")
    val gated = new GatedFactory(new FixtureRuntimeFactory(fixture))
    val cfg = queryConfig(dir).copy(workers = 1, maxPendingJobs = 1)
    withUnit(startQuery(cfg, factory = gated)) { q =>
      val async =
        TestData.body(TestData.Rq1f, "execution" -> J.obj("mode" -> J.str("ASYNCHRONOUS")))
      val first = post(q, async, bearer(clientToken))
      assert(first.status == 202)
      assert(gated.entered.tryAcquire(10, TimeUnit.SECONDS))
      val full =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "qf-1")
      assert(full.status == 429)
      assert(full.str("error").contains("QUEUE_FULL"))
      assert(full.json.flatMap(J.boolAt(_, "retryable")).contains(true))
      assert(full.header("Retry-After").contains("1"))
      assert(full.str("details", "queryId").exists(_.matches(QueryIdRe)))
      gated.gate.countDown()
      // The retryable failure released the key: the same key executes now.
      var again: Probe = null
      val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
      while ((again == null || again.status == 429) && System.nanoTime() < deadline) {
        Thread.sleep(100)
        again =
          post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "qf-1")
      }
      assert(again.status == 200, again.body)
    }
  }

  test(
    "idempotent replay: byte-identical body, one P9 run, original trace header; a changed body is 409"
  ) {
    val dir = freshDir("replay")
    val counting = new CountingFactory(new FixtureRuntimeFactory(fixture))
    withUnit(startQuery(queryConfig(dir), factory = counting)) { q =>
      val trace = "1234567890abcdef1234567890abcdef"
      val a = post(
        q,
        TestData.body(TestData.Rq1f),
        bearer(clientToken),
        "Idempotency-Key" -> "k-1",
        "X-Trace-Id" -> trace
      )
      assert(a.status == 200)
      // Same body with a different key order, whitespace and explicit defaults: same fingerprint.
      val equivalent =
        """{ "output": {"includeScores": true, "includeEvidence": false},
          |  "execution": {"mode": "SYNCHRONOUS"}, "question": """.stripMargin + J.render(
          J.str(TestData.Rq1f)
        ) + "}"
      val b = post(q, equivalent, bearer(clientToken), "Idempotency-Key" -> "k-1")
      assert(b.status == 200 && b.body == a.body)
      assert(b.header("Idempotency-Replayed").contains("true"))
      assert(b.header("Idempotency-Original-Trace-Id").contains(trace))
      assert(b.header("X-Trace-Id").exists(_ != trace))
      assert(b.str("queryId") == a.str("queryId"))
      assert(counting.runs.get == 1)
      val c = post(
        q,
        TestData.body(TestData.Rq1f, "retrieval" -> J.obj("graphLimit" -> J.int(2))),
        bearer(clientToken),
        "Idempotency-Key" -> "k-1"
      )
      assert(c.status == 409 && c.str("error").contains("IDEMPOTENCY_KEY_REUSED"))
      assert(c.json.flatMap(J.boolAt(_, "retryable")).contains(false))
      // Keys of different principals never collide.
      val d = post(q, TestData.body(TestData.Rq1f), bearer(otherToken), "Idempotency-Key" -> "k-1")
      assert(d.status == 200 && d.str("queryId") != a.str("queryId"))
      assert(counting.runs.get == 2)
    }
  }

  test("V5: 8 concurrent identical keyed requests cause exactly one P9 run") {
    val dir = freshDir("v5")
    val gated = new GatedFactory(new FixtureRuntimeFactory(fixture))
    withUnit(startQuery(queryConfig(dir), factory = gated)) { q =>
      val pool = Executors.newFixedThreadPool(8)
      try {
        val start = new java.util.concurrent.CountDownLatch(1)
        val futures = (1 to 8).map { _ =>
          pool.submit(new Callable[Probe] {
            def call(): Probe = {
              start.await()
              post(
                q,
                TestData.body(TestData.Rq1f),
                bearer(clientToken),
                "Idempotency-Key" -> "v5-key"
              )
            }
          })
        }
        start.countDown()
        assert(gated.entered.tryAcquire(20, TimeUnit.SECONDS))
        // Let every duplicate reach the reservation step before the run is released.
        Thread.sleep(500)
        gated.gate.countDown()
        val responses = futures.map(_.get(60, TimeUnit.SECONDS)).toVector
        assert(gated.runs.get == 1)
        val originals =
          responses.filter(r => r.status == 200 && r.header("Idempotency-Replayed").isEmpty)
        val replays = responses.filter(r =>
          r.status == 200 && r.header("Idempotency-Replayed").contains("true")
        )
        val inProgress = responses.filter(r =>
          r.status == 409 && r.str("error").contains("IDEMPOTENCY_IN_PROGRESS")
        )
        assert(originals.size == 1)
        assert(
          originals.size + replays.size + inProgress.size == 8,
          responses.map(_.status).toString
        )
        inProgress.foreach { r =>
          assert(r.header("Retry-After").contains("1"))
          assert(r.json.flatMap(J.boolAt(_, "retryable")).contains(true))
        }
        replays.foreach(r => assert(r.body == originals.head.body))
        // After completion, a replay returns the stored outcome without a run.
        val after =
          post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "v5-key")
        assert(after.status == 200 && after.body == originals.head.body)
        assert(gated.runs.get == 1)
      } finally pool.shutdownNow()
    }
  }

  test(
    "§10: P9 test aids are not reachable over HTTP (body fields, query string, ignored headers)"
  ) {
    val dir = freshDir("nonexposure")
    val counting = new CountingFactory(new FixtureRuntimeFactory(fixture))
    withUnit(startQuery(queryConfig(dir), factory = counting)) { q =>
      Vector("maxBundleItems", "timeoutMs", "inject", "faults").foreach { f =>
        val p = post(q, TestData.body(TestData.Rq1f, f -> J.int(1)), bearer(clientToken))
        assert(
          p.status == 400 && p.str("error").contains("UNKNOWN_FIELD") && p
            .str("details", "field")
            .contains(f),
          f
        )
      }
      val nested = post(
        q,
        TestData.body(TestData.Rq1f, "retrieval" -> J.obj("maxBundleItems" -> J.int(1))),
        bearer(clientToken)
      )
      assert(
        nested.status == 400 && nested.str("details", "field").contains("retrieval.maxBundleItems")
      )
      val qs = scholarchain.services.lifecycle.HttpProbe.send(
        "POST",
        q.baseUrl + "/v1/query?maxBundleItems=1",
        Seq(jsonCt, bearer(clientToken)),
        Some(TestData.body(TestData.Rq1f))
      )
      assert(qs.status == 400 && qs.str("error").contains("UNKNOWN_PARAMETER"))
      assert(counting.runs.get == 0)
      val plain = post(q, TestData.body(TestData.Rq1f), bearer(clientToken))
      val withHeaders = post(
        q,
        TestData.body(TestData.Rq1f),
        bearer(clientToken),
        "X-Max-Bundle-Items" -> "1",
        "X-Timeout-Ms" -> "1",
        "X-Inject" -> "INJ-1",
        "X-Fault" -> "METRICS_STORE=FAIL"
      )
      assert(plain.status == 200 && withHeaders.status == 200)
      def normalized(p: Probe): String = {
        val qid = p.str("queryId").get
        val bid = p.str("answer", "bundleId").get
        val hash = p.str("answer", "answerHash").get
        p.body.replace(qid, "QID").replace(bid, "BID").replace(hash, "HASH")
      }
      assert(normalized(plain) == normalized(withHeaders))
    }
  }

  test("§10: src/main contains no P9 replay aid and never sets the bundle bound") {
    val main = moduleDir.resolve("src").resolve("main")
    val files = java.nio.file.Files
      .walk(main)
      .iterator()
      .asScala
      .filter(_.toString.endsWith(".scala"))
      .toVector
    assert(files.nonEmpty)
    val forbidden = Vector(
      "CandidateInjection",
      "InjectionCases",
      "FixtureTraceMain",
      "withTimeout",
      "maxBundleItems"
    )
    val hits = for {
      f <- files
      text = java.nio.file.Files.readString(f)
      t <- forbidden if text.contains(t)
    } yield main.relativize(f).toString + ":" + t
    assert(hits.isEmpty, hits.mkString(", "))
  }
}
