package scholarchain.servicesit

import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/** The exact P9 mapping through HTTP (record 002 §4, R18, T2, U4) plus the assignment case "timeout
  * and downstream failure" (record 000 §7), reached only through the internal factory seam.
  */
final class P9MappingIT extends AnyFunSuite with Matchers {

  private def withEnv[A](name: String, opts: UnitOptions)(f: Env => A): A = {
    val env = new Env(name, opts)
    try f(env)
    finally env.close()
  }

  test(
    "[P9-422][002 §12 10a, T1] UNSUPPORTED_QUESTION: 422 UNSUPPORTED_PLAN with planErrorCode and queryId"
  ) {
    withEnv("p9-422", UnitOptions(startGraph = false)) { env =>
      val r = env.post(Bodies.q(Spec.Weather))
      withClue(r) { r.status shouldBe 422 }
      r.error shouldBe "UNSUPPORTED_PLAN"
      r.json("retryable").bool shouldBe false
      r.detail("runtimeCode") shouldBe Some("PLAN_REJECTED")
      r.detail("planErrorCode") shouldBe Some("UNSUPPORTED_QUESTION")
      Spec.QueryIdRe.matches(r.detail("queryId").getOrElse("")) shouldBe true
      Spec.TraceRe.matches(r.json("traceId").str) shouldBe true
      r.header("Retry-After") shouldBe None
      // S5: details holds only the permitted keys
      (r.details.value.keySet.toSet -- Set(
        "field",
        "stage",
        "runtimeCode",
        "planErrorCode",
        "planErrorField",
        "cause",
        "retryAfterSeconds",
        "queryId"
      )) shouldBe empty
      // §4: the message never echoes user text
      r.json("message").str should not include "weather"
    }
  }

  test(
    "[P9-R8][006 R8] blank and over-long questions: 422 UNSUPPORTED_PLAN, INVALID_PARAMETER, field question"
  ) {
    withEnv("p9-r8", UnitOptions(startGraph = false, startEvidence = false)) { env =>
      Vector("", "   ", "\t\n ", "a" * 501, ("word " * 120).trim).foreach { q =>
        val r = env.post(Bodies.q(q))
        withClue(q.take(20) + "(" + q.length + ") -> " + r) {
          r.status shouldBe 422
          r.error shouldBe "UNSUPPORTED_PLAN"
          r.detail("runtimeCode") shouldBe Some("PLAN_REJECTED")
          r.detail("planErrorCode") shouldBe Some("INVALID_PARAMETER")
          r.detail("planErrorField") shouldBe Some("question")
          r.json("retryable").bool shouldBe false
        }
      }
    }
  }

  test(
    "[P9-422][002 §5.1] P9 judges plan bounds: an out-of-range graphLimit is 422 UNSUPPORTED_PLAN"
  ) {
    withEnv("p9-bounds", UnitOptions(startGraph = false, startEvidence = false)) { env =>
      Vector(
        ",\"retrieval\":{\"graphLimit\":0}",
        ",\"retrieval\":{\"graphLimit\":2147483647}",
        ",\"retrieval\":{\"maxPathDepth\":-1}",
        ",\"analysis\":{\"operations\":[\"NOT_AN_OPERATION\"]}",
        ",\"retrieval\":{\"templateIds\":[\"no-such-template\"]}"
      ).foreach { extra =>
        val r = env.post(Bodies.q(Spec.RQ1F, extra))
        withClue(extra + " -> " + r) {
          r.status shouldBe 422
          r.error shouldBe "UNSUPPORTED_PLAN"
          r.detail("runtimeCode") shouldBe Some("PLAN_REJECTED")
          r.detail("planErrorCode") should not be Some("INVALID_QUERY_ID")
        }
      }
    }
  }

  test("[P9-U4][013 U4] 400 INVALID_QUERY_ID is unreachable through POST /v1/query") {
    withEnv("p9-u4", UnitOptions(startGraph = false, startEvidence = false)) { env =>
      val bodies = Vector(
        Bodies.q(Spec.RQ1F, ",\"queryId\":\"bad id\""),
        Bodies.q(Spec.RQ1F, ",\"queryId\":\"qry-p9l1rq1f\""),
        Bodies.q("qry-"),
        Bodies.q(Spec.Weather),
        Bodies.q(Spec.RQ1F)
      )
      val hs = Seq("X-Query-Id" -> "bad id", "Query-Id" -> "qry-")
      bodies.foreach { b =>
        val r = env.post(b, headers = hs)
        withClue(b + " -> " + r) {
          if (r.status >= 400) r.error should not be "INVALID_QUERY_ID"
        }
      }
      val clientId = env.post(Bodies.q(Spec.RQ1F, ",\"queryId\":\"qry-p9l1rq1f\""))
      clientId.status shouldBe 400
      clientId.error shouldBe "UNKNOWN_FIELD"
      // the service-generated ID is used, not a fixture ID
      val ok = env.post(Bodies.q(Spec.RQ1F))
      ok.json("queryId").str should not be "qry-p9l1rq1f"
      Spec.QueryIdRe.matches(ok.json("queryId").str) shouldBe true
    }
  }

  test(
    "[P9-429][002 §4, §13] RQ3-V over a lowered bundle bound of 40: 429 CONTEXT_BUDGET_EXCEEDED, not retryable"
  ) {
    withEnv("p9-429", UnitOptions(factory = Factories.lowBudget(), startGraph = false)) { env =>
      val k = "Idempotency-Key" -> "it-p9-budget-1"
      val r = env.post(Bodies.q(Spec.RQ3V), headers = Seq(k))
      withClue(r) { r.status shouldBe 429 }
      r.error shouldBe "CONTEXT_BUDGET_EXCEEDED"
      r.json("retryable").bool shouldBe false
      r.header("Retry-After") shouldBe None
      r.details.value.contains("retryAfterSeconds") shouldBe false
      r.detail("stage") shouldBe Some("EVIDENCE")
      r.detail("runtimeCode") shouldBe Some("BUNDLE_OVER_BUDGET")
      Spec.QueryIdRe.matches(r.detail("queryId").getOrElse("")) shouldBe true
      // R7(a): a stored final outcome, replayed without a new run
      val runs = env.p9Runs
      val again = env.post(Bodies.q(Spec.RQ3V), headers = Seq(k))
      withClue(again) { again.status shouldBe 429 }
      again.header("Idempotency-Replayed") shouldBe Some("true")
      again.body.toVector shouldBe r.body.toVector
      env.p9Runs shouldBe runs
      // its explain record exists and carries the typed failure (S5)
      val ex = env.get(env.e, "/v1/explain/" + r.detail("queryId").get)
      withClue(ex) { ex.status shouldBe 200 }
      ex.json("runtime")("error")("code").str shouldBe "BUNDLE_OVER_BUDGET"
      ex.json("runtime")("error")("stage").str shouldBe "EVIDENCE"
      ex.json("service")("error").str shouldBe "CONTEXT_BUDGET_EXCEEDED"
    }
  }

  test("[P9-429][002 §13] with the production factory the same RQ3-V question is not over budget") {
    withEnv("p9-429-prod", UnitOptions(startGraph = false, startEvidence = false)) { env =>
      val r = env.post(Bodies.q(Spec.RQ3V))
      withClue(r) { r.status shouldBe 200 }
    }
  }

  test(
    "[P9-429Q][002 §4, T1 step 7] the pending-job bound gives 429 QUEUE_FULL, retryable, Retry-After"
  ) {
    val f = new ControlledFactory(Factories.production())
    withEnv(
      "p9-queue",
      UnitOptions(
        factory = f,
        startGraph = false,
        startEvidence = false,
        queryCfg = c => c.copy(workers = 1, maxPendingJobs = 1)
      )
    ) { env =>
      f.hold()
      try {
        val first = env.post(Bodies.async(Spec.RQ1F))
        withClue(first) { first.status shouldBe 202 }
        val full = env.post(Bodies.async(Spec.RQ1F))
        withClue(full) { full.status shouldBe 429 }
        full.error shouldBe "QUEUE_FULL"
        full.json("retryable").bool shouldBe true
        full.header("Retry-After") shouldBe defined
        Spec.QueryIdRe.matches(full.detail("queryId").getOrElse("")) shouldBe true
        // the two 429s are distinguishable (record 002 §4 adopted policy)
        full.error should not be "CONTEXT_BUDGET_EXCEEDED"
        // a released key: the same key retries once capacity exists (§6.3 retryable failures)
        val k = "Idempotency-Key" -> "it-p9-queue-k"
        env.post(Bodies.async(Spec.RQ1F), headers = Seq(k)).status shouldBe 429
        f.release()
        env.pollJob(first.json("jobId").str)("state").str shouldBe "SUCCEEDED"
        val retried = env.post(Bodies.async(Spec.RQ1F), headers = Seq(k))
        withClue(retried) { retried.status shouldBe 202 }
        retried.header("Idempotency-Replayed") should not be Some("true")
      } finally f.release()
    }
  }

  test(
    "[A7-TIMEOUT][P9-502][002 §4, §13] injected METRICS_STORE FAIL: 502 DOWNSTREAM_FAILURE after 1 + maxRetries"
  ) {
    val f = new ControlledFactory(Factories.failing())
    withEnv("p9-502", UnitOptions(factory = f, startGraph = false)) { env =>
      val before = env.p9Runs
      val r = env.post(Bodies.q(Spec.RQ1F))
      withClue(r) { r.status shouldBe 502 }
      r.error shouldBe "DOWNSTREAM_FAILURE"
      r.json("retryable").bool shouldBe true
      r.detail("stage") shouldBe defined
      r.detail("runtimeCode") shouldBe Some("DEPENDENCY_FAILURE")
      val qid = r.detail("queryId").getOrElse(fail("no queryId"))
      Spec.QueryIdRe.matches(qid) shouldBe true
      f.runs.get shouldBe 2 // default SCHOLARCHAIN_QUERY_MAX_RETRIES = 1
      env.p9Runs - before shouldBe 2L
      // S5, U4: a failed P9 run is persisted before the response; its explain counts the attempts
      val ex = env.get(env.e, "/v1/explain/" + qid)
      withClue(ex) { ex.status shouldBe 200 }
      ex.json("service")("attempts").num.toInt shouldBe 2
      ex.json("service")("retries").num.toInt shouldBe 1
      ex.json("service")("error").str shouldBe "DOWNSTREAM_FAILURE"
      ex.json("runtime")("error")("code").str shouldBe "DEPENDENCY_FAILURE"
      Json.keys(ex.json).map(_._2).toSet intersect Spec.ForbiddenExplainKeys shouldBe empty
    }
  }

  test("[A7-TIMEOUT][P9-502][002 §5.6] with maxRetries 0 a FAIL is attempted exactly once") {
    val f = new ControlledFactory(Factories.failing())
    withEnv(
      "p9-502-r0",
      UnitOptions(
        factory = f,
        startGraph = false,
        startEvidence = false,
        queryCfg = _.copy(maxRetries = 0)
      )
    ) { env =>
      env.post(Bodies.q(Spec.RQ1F)).status shouldBe 502
      f.runs.get shouldBe 1
    }
  }

  test(
    "[A7-TIMEOUT][P9-504][002 §4, §13] HANG with a lowered stage timeout: 504 DOWNSTREAM_TIMEOUT"
  ) {
    withEnv(
      "p9-504",
      UnitOptions(factory = Factories.hanging(), startGraph = false, startEvidence = false)
    ) { env =>
      val r = env.post(Bodies.q(Spec.RQ1F))
      withClue(r) { r.status shouldBe 504 }
      r.error shouldBe "DOWNSTREAM_TIMEOUT"
      r.json("retryable").bool shouldBe true
      r.detail("runtimeCode") shouldBe Some("STAGE_TIMEOUT")
      r.detail("stage") shouldBe defined
      Spec.QueryIdRe.matches(r.detail("queryId").getOrElse("")) shouldBe true
    }
  }

  test(
    "[A7-TIMEOUT][006 R6, 013 U1(b)] synchronous deadline: 504 WORKFLOW_TIMEOUT, late record flagged"
  ) {
    val f = new ControlledFactory(Factories.production())
    f.delayMs = 2500L
    withEnv(
      "p9-wf",
      UnitOptions(factory = f, startGraph = false, queryCfg = _.copy(syncDeadlineMs = 500L))
    ) { env =>
      val t0 = System.nanoTime()
      val r = env.post(Bodies.q(Spec.RQ1F))
      val ms = (System.nanoTime() - t0) / 1000000L
      withClue(r) { r.status shouldBe 504 }
      r.error shouldBe "WORKFLOW_TIMEOUT"
      r.json("retryable").bool shouldBe true
      ms should be < 2400L
      val qid = r.detail("queryId").getOrElse(fail("no queryId"))
      Spec.QueryIdRe.matches(qid) shouldBe true
      env.get(env.e, "/v1/explain/" + qid).status shouldBe 404
      env.eventually(20000)(env.get(env.e, "/v1/explain/" + qid).status == 200) shouldBe true
      val ex = env.get(env.e, "/v1/explain/" + qid).json
      ex("service")("abandonedBySyncDeadline").bool shouldBe true
      ex("service")("abandonedByJobDeadline").bool shouldBe false
      env.metric(env.q, "p10_sync_abandoned_total") shouldBe 1L
    }
  }

  test(
    "[P9-TABLE][002 §4, 011 T2] the two 429s differ in error code, retryable and Retry-After"
  ) {
    // Literal table from record 011 T2 for the HTTP-reachable rows.
    val budget = withEnv(
      "p9-tbl-a",
      UnitOptions(factory = Factories.lowBudget(), startGraph = false, startEvidence = false)
    ) { env =>
      env.post(Bodies.q(Spec.RQ3V))
    }
    val f = new ControlledFactory(Factories.production())
    val queue = withEnv(
      "p9-tbl-b",
      UnitOptions(
        factory = f,
        startGraph = false,
        startEvidence = false,
        queryCfg = c => c.copy(workers = 1, maxPendingJobs = 1)
      )
    ) { env =>
      f.hold()
      try {
        env.post(Bodies.async(Spec.RQ1F)).status shouldBe 202
        env.post(Bodies.async(Spec.RQ1F))
      } finally f.release()
    }
    (budget.status, queue.status) shouldBe ((429, 429))
    budget.error should not be queue.error
    budget.json("retryable").bool should not be queue.json("retryable").bool
    (budget.error, budget.json("retryable").bool, budget.header("Retry-After").isDefined) shouldBe
      (("CONTEXT_BUDGET_EXCEEDED", false, false))
    (queue.error, queue.json("retryable").bool, queue.header("Retry-After").isDefined) shouldBe
      (("QUEUE_FULL", true, true))
  }
}
