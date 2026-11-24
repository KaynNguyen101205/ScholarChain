package scholarchain.servicesit

import java.util.concurrent.{Callable, Executors, TimeUnit}

import scala.jdk.CollectionConverters.*

import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/** Idempotency: record 002 §6.3 as amended by R7 (a)-(d), S11, T1, U2, U4 and V5. */
final class IdempotencyIT extends AnyFunSuite with Matchers with BeforeAndAfterAll {
  private val factory = new ControlledFactory(Factories.production())
  private lazy val env =
    new Env(
      "idem",
      UnitOptions(factory = factory, startGraph = false, queryCfg = c => c.copy(workers = 4))
    )
  override def afterAll(): Unit = { factory.release(); env.close() }

  private def key(k: String) = "Idempotency-Key" -> k

  test(
    "[IDEM-409][002 §6.3] same key, different fingerprint: 409 IDEMPOTENCY_KEY_REUSED, even after completion"
  ) {
    val k = key("it-idem-fp-1")
    val a = env.post(Bodies.q(Spec.RQ1F), headers = Seq(k))
    withClue(a) { a.status shouldBe 200 }
    val runs = env.p9Runs
    val variants = Vector(
      Bodies.q(Spec.RQ1F, ",\"retrieval\":{\"graphLimit\":2}"),
      Bodies.q(Spec.RQ1F, ",\"output\":{\"includeEvidence\":true}"),
      Bodies.async(Spec.RQ1F),
      Bodies.q(Spec.Weather)
    )
    variants.foreach { b =>
      val r = env.post(b, headers = Seq(k))
      withClue(b + " -> " + r) {
        r.status shouldBe 409
        r.error shouldBe "IDEMPOTENCY_KEY_REUSED"
        r.json("retryable").bool shouldBe false
        r.header("Idempotency-Replayed") should not be Some("true")
      }
    }
    env.p9Runs shouldBe runs
  }

  test(
    "[IDEM-R7d][006 R7(d)] key order, whitespace and explicit service defaults replay the original"
  ) {
    val k = key("it-idem-canon-1")
    val original =
      "{\"question\":" + ujson.write(
        ujson.Str(Spec.RQ1F)
      ) + ",\"retrieval\":{\"graphLimit\":3,\"vectorLimit\":30}}"
    val a = env.post(original, headers = Seq(k))
    withClue(a) { a.status shouldBe 200 }
    val runs = env.p9Runs
    val q = ujson.write(ujson.Str(Spec.RQ1F))
    val equivalents = Vector(
      // key order
      "{\"retrieval\":{\"vectorLimit\":30,\"graphLimit\":3},\"question\":" + q + "}",
      // insignificant whitespace
      "{\n  \"question\" : " + q + " ,\n\t\"retrieval\" : { \"graphLimit\" : 3 , \"vectorLimit\" : 30 }\n}\n",
      // every service-owned default written explicitly, plus empty lists treated as absent
      "{\"question\":" + q + ",\"retrieval\":{\"graphLimit\":3,\"vectorLimit\":30,\"templateIds\":[]}," +
        "\"execution\":{\"mode\":\"SYNCHRONOUS\"}," +
        "\"output\":{\"includeEvidence\":false,\"includeScores\":true,\"includeUncertainty\":true}," +
        "\"constraints\":{\"topics\":[],\"institutions\":[],\"venues\":[]}," +
        "\"analysis\":{\"operations\":[]}}"
    )
    equivalents.foreach { b =>
      val r = env.post(b, headers = Seq(k))
      withClue(b + " -> " + r) {
        r.status shouldBe 200
        r.header("Idempotency-Replayed") shouldBe Some("true")
        r.body.toVector shouldBe a.body.toVector
      }
    }
    env.p9Runs shouldBe runs
  }

  test(
    "[IDEM-R7d][006 R7(d)] P9-owned fields are never defaulted: an explicit graphLimit is a new fingerprint"
  ) {
    val k = key("it-idem-p9owned-1")
    val a = env.post(Bodies.q(Spec.RQ1F), headers = Seq(k))
    withClue(a) { a.status shouldBe 200 }
    val r = env.post(Bodies.q(Spec.RQ1F, ",\"retrieval\":{\"graphLimit\":3}"), headers = Seq(k))
    withClue(r) { r.status shouldBe 409 }
    r.error shouldBe "IDEMPOTENCY_KEY_REUSED"
  }

  private def concurrent(n: Int, f: Int => Resp): Vector[Resp] = {
    val pool = Executors.newFixedThreadPool(n)
    try {
      val tasks = (0 until n).map(i => (new Callable[Resp] { def call(): Resp = f(i) }))
      pool.invokeAll(tasks.asJava, 120, TimeUnit.SECONDS).asScala.toVector.map(_.get())
    } finally pool.shutdownNow()
  }

  test("[IDEM-V5][002 §6.3, V5] 8 concurrent identical keyed sync requests: exactly one P9 run") {
    val k = key("it-idem-conc-sync")
    val before = env.p9Runs
    val factoryBefore = factory.runs.get
    factory.delayMs = 800L
    val rs =
      try concurrent(8, _ => env.post(Bodies.q(Spec.RQ1F), headers = Seq(k)))
      finally factory.delayMs = 0L
    val ok = rs.filter(_.status == 200)
    val inProgress = rs.filter(_.status == 409)
    withClue(rs.mkString("\n")) {
      (ok.size + inProgress.size) shouldBe 8
      ok should not be empty
      ok.map(_.body.toVector).distinct.size shouldBe 1
      inProgress.foreach { r =>
        r.error shouldBe "IDEMPOTENCY_IN_PROGRESS"
        r.json("retryable").bool shouldBe true
        r.header("Retry-After") shouldBe Some("1")
      }
      ok.count(_.header("Idempotency-Replayed").contains("true")) shouldBe ok.size - 1
    }
    env.p9Runs - before shouldBe 1L
    factory.runs.get - factoryBefore shouldBe 1
    // after completion a further identical request replays the stored 200
    val after = env.post(Bodies.q(Spec.RQ1F), headers = Seq(k))
    after.status shouldBe 200
    after.header("Idempotency-Replayed") shouldBe Some("true")
    after.body.toVector shouldBe ok.head.body.toVector
  }

  test(
    "[IDEM-V5][002 §6.3, U2, V5] 10 concurrent identical keyed async requests: one run, one jobId"
  ) {
    val k = key("it-idem-conc-async")
    val before = env.p9Runs
    factory.delayMs = 500L
    val rs =
      try concurrent(10, _ => env.post(Bodies.async(Spec.RQ1F), headers = Seq(k)))
      finally factory.delayMs = 0L
    val accepted = rs.filter(_.status == 202)
    withClue(rs.mkString("\n")) {
      rs.foreach(r => Set(202, 409) should contain(r.status))
      accepted should not be empty
      accepted.map(_.json("jobId").str).distinct.size shouldBe 1
      accepted.map(_.body.toVector).distinct.size shouldBe 1
      rs.filter(_.status == 409).foreach(_.error shouldBe "IDEMPOTENCY_IN_PROGRESS")
    }
    env.pollJob(accepted.head.json("jobId").str)("state").str shouldBe "SUCCEEDED"
    env.p9Runs - before shouldBe 1L
  }

  test("[IDEM-SCOPE][002 §6.3] the same key under a different principal does not collide") {
    val k = key("it-idem-shared-key")
    val before = env.p9Runs
    val a = env.post(Bodies.q(Spec.RQ1F), headers = Seq(k))
    val b = env.post(Bodies.q(Spec.RQ1F), token = Some(env.otherToken), headers = Seq(k))
    withClue(a.toString + "\n" + b) {
      a.status shouldBe 200
      b.status shouldBe 200
    }
    b.header("Idempotency-Replayed") should not be Some("true")
    a.json("queryId").str should not be b.json("queryId").str
    env.p9Runs - before shouldBe 2L
    // a different body under the other principal's same key is not a conflict with local-client's
    val c = env.post(
      Bodies.q(Spec.Weather),
      token = Some(env.otherToken),
      headers = Seq(key("it-idem-k-other"))
    )
    c.status shouldBe 422
    val d = env.post(Bodies.q(Spec.Weather), headers = Seq(key("it-idem-k-other")))
    withClue(d) { d.status shouldBe 422 }
    d.header("Idempotency-Replayed") should not be Some("true")
  }

  test(
    "[IDEM-R7b][006 R7(b)] replay with a different X-Trace-Id: body keeps the original IDs, headers the new"
  ) {
    val k = key("it-idem-trace-1")
    val t1 = "11111111111111111111111111111111"
    val t2 = "22222222222222222222222222222222"
    val a = env.post(
      Bodies.q(Spec.Weather),
      headers = Seq(k, "X-Trace-Id" -> t1, "X-Request-Id" -> "req-one")
    )
    withClue(a) { a.status shouldBe 422 }
    a.json("traceId").str shouldBe t1
    a.json("requestId").str shouldBe "req-one"
    val b = env.post(
      Bodies.q(Spec.Weather),
      headers = Seq(k, "X-Trace-Id" -> t2, "X-Request-Id" -> "req-two")
    )
    withClue(b) { b.status shouldBe 422 }
    b.body.toVector shouldBe a.body.toVector
    b.json("traceId").str shouldBe t1
    b.json("requestId").str shouldBe "req-one"
    b.header("X-Trace-Id") shouldBe Some(t2)
    b.header("X-Request-Id") shouldBe Some("req-two")
    b.header("Idempotency-Replayed") shouldBe Some("true")
    b.header("Idempotency-Original-Trace-Id") shouldBe Some(t1)
  }

  test("[IDEM-R7b][006 R7(b)] the same rule on a replayed 200 and a replayed 202") {
    val t1 = "33333333333333333333333333333333"
    val t2 = "44444444444444444444444444444444"
    for (
      (body, k, status) <- Vector(
        (Bodies.q(Spec.RQ1F), "it-idem-trace-200", 200),
        (Bodies.async(Spec.RQ1F), "it-idem-trace-202", 202)
      )
    ) {
      val a = env.post(body, headers = Seq(key(k), "X-Trace-Id" -> t1))
      withClue(a) { a.status shouldBe status }
      if (status == 202) env.pollJob(a.json("jobId").str)
      val b = env.post(body, headers = Seq(key(k), "X-Trace-Id" -> t2))
      withClue(b) { b.status shouldBe status }
      b.body.toVector shouldBe a.body.toVector
      b.header("X-Trace-Id") shouldBe Some(t2)
      b.header("Idempotency-Original-Trace-Id") shouldBe Some(t1)
      b.header("Idempotency-Replayed") shouldBe Some("true")
      // explain keeps the originating trace, not the replay's
      val qid = a.json("queryId").str
      env.eventually(5000)(env.get(env.e, "/v1/explain/" + qid).status == 200) shouldBe true
      env.get(env.e, "/v1/explain/" + qid).json("originTraceId").str shouldBe t1
    }
  }

  test("[IDEM-R7a][006 R7(a), T1] 400, 401, 413 and 415 never consume a key") {
    val k = key("it-idem-r7a-1")
    env.post("{bad json", headers = Seq(k)).status shouldBe 400
    env.post(Bodies.q(Spec.RQ1F), token = None, headers = Seq(k)).status shouldBe 401
    env
      .postRaw(
        env.q,
        "/v1/query",
        Bodies.q(Spec.RQ1F).getBytes("UTF-8"),
        Some("text/plain"),
        headers = Seq(k)
      )
      .status shouldBe 415
    env.post(Bodies.q("x" * 20000), headers = Seq(k)).status shouldBe 413
    env.post(Bodies.q(Spec.RQ1F, ",\"colour\":1"), headers = Seq(k)).status shouldBe 400
    val r = env.post(Bodies.q(Spec.Weather), headers = Seq(k))
    withClue(r) { r.status shouldBe 422 }
    r.error shouldBe "UNSUPPORTED_PLAN"
    r.header("Idempotency-Replayed") should not be Some("true")
  }

  test(
    "[IDEM-R7a][006 R7(a)] UNSUPPORTED_CONSTRAINT and UNSUPPORTED_PLAN outcomes are stored and replayed"
  ) {
    for (
      (body, k) <- Vector(
        Bodies.q(Spec.RQ1F, ",\"constraints\":{\"topics\":[\"x\"]}") -> "it-idem-store-uc",
        Bodies.q(Spec.Weather) -> "it-idem-store-up"
      )
    ) {
      val a = env.post(body, headers = Seq(key(k)))
      a.status shouldBe 422
      val runs = env.p9Runs
      val b = env.post(body, headers = Seq(key(k)))
      withClue(b) { b.status shouldBe 422 }
      b.header("Idempotency-Replayed") shouldBe Some("true")
      b.body.toVector shouldBe a.body.toVector
      env.p9Runs shouldBe runs
    }
  }

  test("[IDEM-KEY][002 §6.3] Idempotency-Key format: 1-128 of [A-Za-z0-9._:-], otherwise 400") {
    Vector("a b", "k/1", "k?1", "x" * 129, "k\"1", "k,1").foreach { bad =>
      val r = env.post(Bodies.q(Spec.Weather), headers = Seq(key(bad)))
      withClue(bad + " -> " + r) {
        r.status shouldBe 400
        r.error shouldBe "INVALID_IDEMPOTENCY_KEY"
      }
    }
    val ok = ("Ab0._:-" * 19).take(128)
    val r = env.post(Bodies.q(Spec.Weather), headers = Seq(key(ok)))
    withClue(r) { r.status shouldBe 422 }
    val one = env.post(Bodies.q(Spec.Weather), headers = Seq(key("z")))
    withClue(one) { one.status shouldBe 422 }
  }
}

/** S11/§6.3: a retryable failure releases the key, so the same key executes again. */
final class IdempotencyReleaseIT extends AnyFunSuite with Matchers {
  test("[IDEM-RELEASE][002 §6.3, S11] a 502 releases the key; the corrected retry executes") {
    val f = new ControlledFactory(Factories.failing())
    val env = new Env("idem-release", UnitOptions(factory = f, startGraph = false))
    try {
      val k = "Idempotency-Key" -> "it-idem-release-1"
      val a = env.post(Bodies.q(Spec.RQ1F), headers = Seq(k))
      withClue(a) { a.status shouldBe 502 }
      a.error shouldBe "DOWNSTREAM_FAILURE"
      f.delegate.set(Factories.production())
      val runs = env.p9Runs
      val b = env.post(Bodies.q(Spec.RQ1F), headers = Seq(k))
      withClue(b) { b.status shouldBe 200 }
      b.header("Idempotency-Replayed") should not be Some("true")
      env.p9Runs should be > runs
    } finally env.close()
  }
}
