package scholarchain.servicesit

import java.time.Instant

import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/** The ten assignment cases of record 000 §7 (assignment lines 1636-1646), checked over loopback
  * HTTP against the three units. Expected values are literals from records 002 §12, 006, 009, 011.
  */
final class AssignmentCasesIT extends AnyFunSuite with Matchers with BeforeAndAfterAll {
  private lazy val env = new Env("assign")
  override def afterAll(): Unit = env.close()

  private def checkRq1fAnswer(answer: ujson.Value, queryId: String): Unit = {
    answer("schemaVersion").str shouldBe "answer-response-v1"
    answer("queryId").str shouldBe queryId
    answer("abstained").bool shouldBe false
    answer("summary").str should startWith(Spec.SummaryPrefix)
    val rs = answer("researchers").arr.toVector
    rs.map(r =>
      (r("researcherId").str, r("displayName").str, r("value").num.toInt, r("rank").num.toInt)
    ) shouldBe
      Spec.RQ1FResearchers
    val c0 = answer("claims")(0)
    c0("claimId").str shouldBe "c-ranking"
    c0("verificationStatus").str shouldBe "VERIFIED"
    Json.strArr(c0("evidenceIds")) shouldBe Spec.CRankingEvidence
    Json.strArr(c0("evidenceIds")) should contain(Spec.EvMDW15)
    Spec.BundleIdRe.matches(answer("bundleId").str) shouldBe true
    Spec.AnswerHashRe.matches(answer("answerHash").str) shouldBe true
  }

  test("[A7-SYNC][002 §5.2, §12 step 5/9c] synchronous RQ1-F returns 200 with the gate I answer") {
    val r = env.post(Bodies.q(Spec.RQ1F))
    withClue(r) { r.status shouldBe 200 }
    val j = r.json
    j("schemaVersion").str shouldBe "p10-query-response-v1"
    j("mode").str shouldBe "synchronous"
    j("dataMode").str shouldBe Spec.DataMode
    j("fixture").str shouldBe Spec.Fixture
    val qid = j("queryId").str
    Spec.QueryIdRe.matches(qid) shouldBe true
    checkRq1fAnswer(j("answer"), qid)
    Json.isNull(j("abstentionReason")) shouldBe true
    j("links")("explain").str shouldBe "/v1/explain/" + qid
    j("links")("evidence").str shouldBe "/v1/evidence/{evidenceId}"
    // §5.2: evidence is present only when output.includeEvidence = true (default false).
    j.obj.contains("evidence") shouldBe false
    r.header("Content-Type").getOrElse("") should startWith("application/json")
  }

  test("[A7-SYNC][002 §5.2, §6.2] includeEvidence=true embeds bounded evidence items") {
    val r = env.post(Bodies.q(Spec.RQ1F, ",\"output\":{\"includeEvidence\":true}"))
    withClue(r) { r.status shouldBe 200 }
    val ev = r.json("evidence").arr.toVector
    ev should not be empty
    val ids = ev.map(_("evidenceId").str)
    ids should contain allElementsOf Spec.CRankingEvidence
    ev.foreach { e =>
      e.obj.get("text").collect { case ujson.Str(s) => s }.foreach(_.length should be <= 2000)
    }
  }

  test("[A7-ASYNC][002 §5.3-§5.5, §12 steps 3-5] async lifecycle: 202, poll, SUCCEEDED, result") {
    val trace = "0af7651916cd43dd8448eb211c80319c"
    val r = env.post(Bodies.async(Spec.RQ1F), headers = Seq("X-Trace-Id" -> trace))
    withClue(r) { r.status shouldBe 202 }
    val j = r.json
    j("schemaVersion").str shouldBe "p10-job-accepted-v1"
    j("mode").str shouldBe "asynchronous"
    j("status").str shouldBe "QUEUED"
    j("dataMode").str shouldBe Spec.DataMode
    val qid = j("queryId").str
    val jid = j("jobId").str
    Spec.QueryIdRe.matches(qid) shouldBe true
    Spec.JobIdRe.matches(jid) shouldBe true
    j("statusUrl").str shouldBe "/v1/jobs/" + jid
    r.header("Location") shouldBe Some("/v1/jobs/" + jid)
    r.header("X-Trace-Id") shouldBe Some(trace)

    // Poll every 250 ms, at most 40 attempts (record 002 §12 step 4), checking monotone updatedAt.
    var last: ujson.Value = null
    var updated = Vector.empty[Instant]
    var attempts = 0
    while (attempts < 40 && (last == null || !Set("SUCCEEDED", "FAILED")(last("state").str))) {
      if (attempts > 0) Thread.sleep(250)
      val s = env.get(env.q, "/v1/jobs/" + jid)
      withClue(s) { s.status shouldBe 200 }
      last = s.json
      last("schemaVersion").str shouldBe "p10-job-status-v1"
      Set("QUEUED", "RUNNING", "SUCCEEDED", "FAILED") should contain(last("state").str)
      Set("QUEUED", "RUNTIME", "PERSIST", "DONE") should contain(last("stage").str)
      updated = updated :+ Instant.parse(last("updatedAt").str)
      attempts += 1
    }
    last("state").str shouldBe "SUCCEEDED"
    last("stage").str shouldBe "DONE"
    last("jobId").str shouldBe jid
    last("queryId").str shouldBe qid
    last("resultUrl").str shouldBe "/v1/jobs/" + jid + "/result"
    Json.isNull(last("error")) shouldBe true
    last("dataMode").str shouldBe Spec.DataMode
    val ts = Vector("createdAt", "startedAt", "completedAt", "updatedAt").map(k => last(k).str)
    ts.foreach(t => withClue(t) { Spec.TimestampRe.matches(t) shouldBe true })
    val Vector(c, s, d, _) = ts.map(Instant.parse)
    (c.compareTo(s) <= 0 && s.compareTo(d) <= 0) shouldBe true
    updated.zip(updated.drop(1)).foreach { case (a, b) => (a.compareTo(b) <= 0) shouldBe true }

    val res = env.get(env.q, "/v1/jobs/" + jid + "/result")
    withClue(res) { res.status shouldBe 200 }
    res.json("mode").str shouldBe "asynchronous"
    res.json("jobId").str shouldBe jid
    res.json("queryId").str shouldBe qid
    checkRq1fAnswer(res.json("answer"), qid)
  }

  test("[A7-ASYNC][002 §4, §5.5] /result of a QUEUED or RUNNING job is 409 JOB_NOT_COMPLETE") {
    val f = new ControlledFactory(Factories.production())
    val local =
      new Env("assign-gated", UnitOptions(factory = f, startEvidence = false, startGraph = false))
    try {
      f.hold()
      val r = local.post(Bodies.async(Spec.RQ1F))
      withClue(r) { r.status shouldBe 202 }
      val jid = r.json("jobId").str
      val s = local.get(local.q, "/v1/jobs/" + jid)
      Set("QUEUED", "RUNNING") should contain(s.json("state").str)
      Json.isNull(s.json("resultUrl")) shouldBe true
      Json.isNull(s.json("completedAt")) shouldBe true
      val res = local.get(local.q, "/v1/jobs/" + jid + "/result")
      withClue(res) { res.status shouldBe 409 }
      res.error shouldBe "JOB_NOT_COMPLETE"
      res.json("retryable").bool shouldBe true
      res.header("Retry-After") shouldBe defined
      f.release()
      local.pollJob(jid)("state").str shouldBe "SUCCEEDED"
    } finally { f.release(); local.close() }
  }

  test(
    "[A7-INVALID-JSON][002 §4, §6.1, R8] malformed JSON, wrong types, missing question give 400"
  ) {
    val cases = Vector(
      "{\"question\": \"x\"" -> "INVALID_REQUEST",
      "{" -> "INVALID_REQUEST",
      "" -> "INVALID_REQUEST",
      "not json" -> "INVALID_REQUEST",
      "[]" -> "INVALID_REQUEST",
      "\"just a string\"" -> "INVALID_REQUEST",
      "{\"question\": \"a\"} trailing" -> "INVALID_REQUEST",
      "{\"question\": \"a\", \"constraints\": []}" -> "INVALID_REQUEST",
      "{\"question\": \"a\", \"retrieval\": {\"graphLimit\": \"3\"}}" -> "INVALID_REQUEST",
      "{\"question\": \"a\", \"retrieval\": {\"graphLimit\": 3.5}}" -> "INVALID_REQUEST",
      "{\"question\": \"a\", \"output\": {\"includeEvidence\": \"yes\"}}" -> "INVALID_REQUEST",
      "{\"question\": \"a\", \"execution\": {\"mode\": \"BATCH\"}}" -> "INVALID_REQUEST"
    )
    cases.foreach { case (body, code) =>
      val r = env.post(body)
      withClue(body + " -> " + r) {
        r.status shouldBe 400
        r.error shouldBe code
        r.json("retryable").bool shouldBe false
      }
    }
  }

  test(
    "[A7-INVALID-JSON][R8] missing or non-string question: 400 INVALID_REQUEST, field question"
  ) {
    Vector(
      "{}",
      "{\"question\": 5}",
      "{\"question\": null}",
      "{\"question\": [\"a\"]}",
      "{\"question\": {}}"
    )
      .foreach { body =>
        val r = env.post(body)
        withClue(body + " -> " + r) {
          r.status shouldBe 400
          r.error shouldBe "INVALID_REQUEST"
          r.detail("field") shouldBe Some("question")
        }
      }
  }

  test(
    "[A7-INVALID-JSON][002 §6.1] an unknown field at any depth gives 400 UNKNOWN_FIELD with its path"
  ) {
    val cases = Vector(
      Bodies.q("a", ",\"colour\":1") -> "colour",
      Bodies.q("a", ",\"constraints\":{\"yearFrom\":2015,\"colour\":1}") -> "colour",
      Bodies.q("a", ",\"output\":{\"colour\":true}") -> "colour",
      Bodies.q("a", ",\"execution\":{\"mode\":\"SYNCHRONOUS\",\"priority\":1}") -> "priority"
    )
    cases.foreach { case (body, name) =>
      val r = env.post(body)
      withClue(body + " -> " + r) {
        r.status shouldBe 400
        r.error shouldBe "UNKNOWN_FIELD"
        r.detail("field").getOrElse("") should include(name)
      }
    }
  }

  test(
    "[A7-UNSUPPORTED][002 §6.1, T1 step 4] each known-but-unsupported field gives 422 UNSUPPORTED_CONSTRAINT"
  ) {
    val cases = Vector(
      ",\"constraints\":{\"topics\":[\"distributed systems\"]}" -> "constraints.topics",
      ",\"constraints\":{\"institutions\":[\"Institution X\"]}" -> "constraints.institutions",
      ",\"constraints\":{\"venues\":[\"VLDB\"]}" -> "constraints.venues",
      ",\"analysis\":{\"rankingMetric\":\"DISTINCT_COAUTHOR_COUNT\"}" -> "analysis.rankingMetric",
      ",\"analysis\":{\"includeTeamSize\":true}" -> "analysis.includeTeamSize",
      ",\"analysis\":{\"includeBridgeMetrics\":true}" -> "analysis.includeBridgeMetrics",
      ",\"analysis\":{\"includeCommunities\":true}" -> "analysis.includeCommunities",
      ",\"analysis\":{\"includePaths\":true}" -> "analysis.includePaths",
      ",\"output\":{\"includeUncertainty\":false}" -> "output.includeUncertainty"
    )
    val before = env.p9Runs
    cases.foreach { case (extra, field) =>
      val r = env.post(Bodies.q(Spec.RQ1F, extra))
      withClue(extra + " -> " + r) {
        r.status shouldBe 422
        r.error shouldBe "UNSUPPORTED_CONSTRAINT"
        r.json("retryable").bool shouldBe false
        r.detail("field") shouldBe Some(field)
        r.details.value.contains("queryId") shouldBe false // T1: before query ID assignment
        r.json("dataMode").str shouldBe Spec.DataMode
        r.json("fixture").str shouldBe Spec.Fixture
      }
    }
    env.p9Runs shouldBe before
  }

  test("[A7-UNSUPPORTED][002 §6.1] the assignment's full example body (README 2397) gives 422") {
    val body =
      """{
        |  "question": "Which researchers have the most distinct coauthors in distributed systems since 2015, which of them participated in the largest author teams, and which are the strongest bridges between collaboration communities?",
        |  "constraints": {
        |    "yearFrom": 2015,
        |    "yearTo": 2026,
        |    "topics": ["distributed systems"],
        |    "institutions": [],
        |    "venues": []
        |  },
        |  "analysis": {
        |    "rankingMetric": "DISTINCT_COAUTHOR_COUNT",
        |    "includeTeamSize": true,
        |    "includeBridgeMetrics": true,
        |    "includeCommunities": true,
        |    "includePaths": true
        |  },
        |  "retrieval": {
        |    "graphLimit": 100,
        |    "vectorLimit": 30,
        |    "maxPathDepth": 6
        |  },
        |  "output": {
        |    "includeEvidence": true,
        |    "includeScores": true,
        |    "includeUncertainty": true
        |  }
        |}""".stripMargin
    val r = env.post(body)
    withClue(r) { r.status shouldBe 422 }
    r.error shouldBe "UNSUPPORTED_CONSTRAINT"
    r.json("retryable").bool shouldBe false
    Set(
      "constraints.topics",
      "analysis.rankingMetric",
      "analysis.includeTeamSize",
      "analysis.includeBridgeMetrics",
      "analysis.includeCommunities",
      "analysis.includePaths"
    ) should contain(r.detail("field").getOrElse("<none>"))
  }

  test(
    "[A7-UNSUPPORTED][R7(d), 002 §6.1] empty topics/institutions/venues are treated as absent (200)"
  ) {
    val r = env.post(
      Bodies.q(Spec.RQ1F, ",\"constraints\":{\"topics\":[],\"institutions\":[],\"venues\":[]}")
    )
    withClue(r) { r.status shouldBe 200 }
  }

  test("[A7-MISSING-EVIDENCE][002 §8, §12 10c] unknown evidence 404, malformed evidence 400") {
    val nf = env.get(env.e, "/v1/evidence/ev1:00000000000000000000000000000000")
    withClue(nf) { nf.status shouldBe 404 }
    nf.error shouldBe "EVIDENCE_NOT_FOUND"
    nf.json("retryable").bool shouldBe false
    Vector(
      "ev1:XYZ",
      "ev1:DB945B605D872CDB661E66347B42FB64",
      "ev2:db945b605d872cdb661e66347b42fb64",
      "ev1:db945b605d872cdb661e66347b42fb6",
      "ev1:db945b605d872cdb661e66347b42fb644",
      "db945b605d872cdb661e66347b42fb64"
    ).foreach { id =>
      val r = env.get(env.e, "/v1/evidence/" + id)
      withClue(id + " -> " + r) {
        r.status shouldBe 400
        r.error shouldBe "INVALID_EVIDENCE_ID"
      }
    }
  }

  test("[A7-MISSING-EVIDENCE][002 §4, §8] unknown and malformed query and job IDs") {
    val q404 = env.get(env.e, "/v1/explain/qry-00000000000000000000000000")
    withClue(q404) { q404.status shouldBe 404 }
    q404.error shouldBe "QUERY_NOT_FOUND"
    val q400 = env.get(env.e, "/v1/explain/qry-")
    withClue(q400) { q400.status shouldBe 400 }
    q400.error shouldBe "INVALID_QUERY_ID"
    val j404 = env.get(env.q, "/v1/jobs/job-00000000000000000000000000")
    withClue(j404) { j404.status shouldBe 404 }
    j404.error shouldBe "JOB_NOT_FOUND"
    val j404r = env.get(env.q, "/v1/jobs/job-00000000000000000000000000/result")
    withClue(j404r) { j404r.status shouldBe 404 }
    j404r.error shouldBe "JOB_NOT_FOUND"
    val j400 = env.get(env.q, "/v1/jobs/not-a-job")
    withClue(j400) { j400.status shouldBe 400 }
    j400.error shouldBe "INVALID_JOB_ID"
  }

  test(
    "[A7-IDEMPOTENT][002 §6.3, §12 9a] a keyed repeat replays byte for byte without a new P9 run"
  ) {
    val key = Seq("Idempotency-Key" -> "it-assign-sync-k1")
    val first = env.post(Bodies.q(Spec.RQ1F), headers = key)
    withClue(first) { first.status shouldBe 200 }
    first.header("Idempotency-Replayed") should not be Some("true")
    val runs = env.p9Runs
    val again = env.post(Bodies.q(Spec.RQ1F), headers = key)
    withClue(again) { again.status shouldBe 200 }
    again.body.toVector shouldBe first.body.toVector
    again.header("Idempotency-Replayed") shouldBe Some("true")
    env.p9Runs shouldBe runs
  }

  test(
    "[A7-IDEMPOTENT][002 §12 9a-9b] async keyed replay returns the same 202; changed body is 409"
  ) {
    val key = Seq("Idempotency-Key" -> "it-assign-async-k1")
    val first = env.post(Bodies.async(Spec.RQ1F), headers = key)
    withClue(first) { first.status shouldBe 202 }
    env.pollJob(first.json("jobId").str)("state").str shouldBe "SUCCEEDED"
    val runs = env.p9Runs
    val again = env.post(Bodies.async(Spec.RQ1F), headers = key)
    withClue(again) { again.status shouldBe 202 }
    again.body.toVector shouldBe first.body.toVector
    again.header("Idempotency-Replayed") shouldBe Some("true")
    env.p9Runs shouldBe runs
    val changed =
      env.post(Bodies.async(Spec.RQ1F, ",\"retrieval\":{\"graphLimit\":2}"), headers = key)
    withClue(changed) { changed.status shouldBe 409 }
    changed.error shouldBe "IDEMPOTENCY_KEY_REUSED"
    changed.json("retryable").bool shouldBe false
    Spec.TraceRe.matches(changed.json("traceId").str) shouldBe true
  }

  test(
    "[A7-UNAUTH][002 §4, §7] missing, malformed and unknown tokens give 401 on every /v1 route"
  ) {
    val unknown = Tokens.fresh()
    val variants: Vector[Option[(String, String)]] = Vector(
      None,
      Some("Authorization" -> "Basic dXNlcjpwYXNz"),
      Some("Authorization" -> "Bearer"),
      Some("Authorization" -> "Bearer short"),
      Some("Authorization" -> ("bearer " + env.clientToken)),
      Some("Authorization" -> ("Bearer " + unknown)),
      Some("Authorization" -> ("Bearer " + env.clientToken + " extra")),
      Some("Authorization" -> ("Token " + env.clientToken))
    )
    val targets: Vector[(String, String, Boolean)] = Vector(
      (env.q, "/v1/query", true),
      (env.q, "/v1/jobs/job-00000000000000000000000000", false),
      (env.q, "/v1/jobs/job-00000000000000000000000000/result", false),
      (env.e, "/v1/evidence/" + Spec.FirstEvidence, false),
      (env.e, "/v1/explain/qry-00000000000000000000000000", false),
      (env.g, "/v1/graph/nodes/" + Spec.Alice, false),
      (env.g, "/v1/graph/nodes/" + Spec.Alice + "/neighbors", false)
    )
    for (v <- variants; (base, path, isPost) <- targets) {
      val hs = v.toSeq
      val r =
        if (isPost) env.post(Bodies.q(Spec.RQ1F), token = None, headers = hs)
        else env.get(base, path, token = None, headers = hs)
      withClue(s"$path with ${v.map(_._2.take(12))} -> $r") {
        r.status shouldBe 401
        r.error shouldBe "UNAUTHENTICATED"
        r.header("WWW-Authenticate") shouldBe Some(Spec.WwwAuthenticate)
        r.json("retryable").bool shouldBe false
      }
    }
  }

  test("[A7-UNAUTH][T1 step 1] authentication precedes body validation (401 for an invalid body)") {
    val r = env.post("{not json", token = None)
    withClue(r) { r.status shouldBe 401 }
    r.error shouldBe "UNAUTHENTICATED"
  }

  test("[A7-UNAUTH][002 §7] a valid token without the route's scope gives 403 FORBIDDEN") {
    val t = Some(env.graphOnlyToken)
    val checks = Vector(
      env.post(Bodies.q(Spec.RQ1F), token = t),
      env.get(env.q, "/v1/jobs/job-00000000000000000000000000", token = t),
      env.get(env.e, "/v1/evidence/" + Spec.FirstEvidence, token = t),
      env.get(env.e, "/v1/explain/qry-00000000000000000000000000", token = t)
    )
    checks.foreach { r =>
      withClue(r) {
        r.status shouldBe 403
        r.error shouldBe "FORBIDDEN"
        r.json("retryable").bool shouldBe false
      }
    }
    env.get(env.g, "/v1/graph/nodes/" + Spec.Alice, token = t).status shouldBe 200
  }

  test("[A7-HEALTH-READY][002 §11, R14] healthz and readyz of each unit in fixture mode") {
    Vector(env.q -> "query-api", env.e -> "evidence-api", env.g -> "graph-api").foreach {
      case (base, unit) =>
        val h = env.get(base, "/healthz", token = None)
        withClue(h) { h.status shouldBe 200 }
        h.json("status").str shouldBe "UP"
        h.json("unit").str shouldBe unit
        h.json("schemaVersion").str shouldBe "p10-health-v1"
        h.json("dataMode").str shouldBe Spec.DataMode
        h.json("fixture").str shouldBe Spec.Fixture
        val r = env.get(base, "/readyz", token = None)
        withClue(r) { r.status shouldBe 200 }
        r.json("schemaVersion").str shouldBe "p10-ready-v1"
        r.json("unit").str shouldBe unit
        r.json("status").str shouldBe "READY"
        r.json("mode").str shouldBe "FIXTURE"
        r.json("realIntegrationReady").bool shouldBe false
        r.json("checks").arr.foreach(c => c("status").str shouldBe "UP")
        val m = env.get(base, "/metrics", token = None)
        m.status shouldBe 200
        m.text.linesIterator.toVector should contain(
          "p10_service_info{unit=\"" + unit +
            "\",dataMode=\"SYNTHETIC_FIXTURE\",fixture=\"p9-l1-runtime-fixture-v1\"} 1"
        )
    }
    val qa = env.get(env.q, "/readyz", token = None).json
    qa("checks").arr.map(c => c("name").str -> c("adapter").str).toMap shouldBe Map(
      "runtime" -> "P9_SYNTHETIC_FIXTURE",
      "recordStore" -> "LOCAL_DIRECTORY_PROVISIONAL"
    )
    qa("limits").arr should not be empty
    env.get(env.g, "/readyz", token = None).json("checks")(0)("adapter").str shouldBe
      "FIXTURE_GRAPH_PROVISIONAL"
  }

  test(
    "[A7-HEALTH-READY][002 §11, R9] store DOWN: healthz 200 and readyz 503 NOT_READY on query and evidence"
  ) {
    val local = new Env("assign-ready", UnitOptions(startGraph = false))
    try {
      local.queryStore.down = true
      local.evidenceStore.down = true
      Vector(local.q -> "query-api", local.e -> "evidence-api").foreach { case (base, unit) =>
        val h = local.get(base, "/healthz", token = None)
        withClue(h) { h.status shouldBe 200 }
        h.json("status").str shouldBe "UP"
        val r = local.get(base, "/readyz", token = None)
        withClue(r) { r.status shouldBe 503 }
        r.json("status").str shouldBe "NOT_READY"
        r.json("unit").str shouldBe unit
        r.json("realIntegrationReady").bool shouldBe false
        r.json("checks").arr.find(_("name").str == "recordStore").map(_("status").str) shouldBe
          Some("DOWN")
      }
      local.queryStore.down = false
      local.evidenceStore.down = false
      local.get(local.q, "/readyz", token = None).status shouldBe 200
      local.get(local.e, "/readyz", token = None).status shouldBe 200
    } finally local.close()
  }

  test(
    "[A7-HEALTH-READY][002 §11] an open breaker: healthz 200, readyz 503 OPEN, calls fail fast 503"
  ) {
    val local = new Env(
      "assign-breaker",
      UnitOptions(
        startQuery = false,
        evidenceCfg =
          c => c.copy(common = c.common.copy(breakerThreshold = 2, breakerOpenMs = 60000L)),
        graphCfg = c =>
          c.copy(
            common = c.common.copy(breakerThreshold = 2, breakerOpenMs = 60000L),
            graphTimeoutMs = 150L
          )
      )
    )
    try {
      local.evidenceStore.throwOnRead = true
      val fails = (1 to 3).map(_ => local.get(local.e, "/v1/evidence/" + Spec.FirstEvidence))
      fails.foreach(r => withClue(r) { Set(503, 504) should contain(r.status) })
      val last = fails.last
      last.status shouldBe 503
      last.error shouldBe "DEPENDENCY_UNAVAILABLE"
      last.json("retryable").bool shouldBe true
      last.header("Retry-After") shouldBe defined
      local.get(local.e, "/healthz", token = None).status shouldBe 200
      val ready = local.get(local.e, "/readyz", token = None)
      withClue(ready) { ready.status shouldBe 503 }
      ready.json("checks").arr.find(_("name").str == "recordStore").map(_("status").str) shouldBe
        Some("OPEN")

      local.graphPort.sleepMs = 1000L
      val g1 = local.get(local.g, "/v1/graph/nodes/" + Spec.Alice)
      withClue(g1) { g1.status shouldBe 504 }
      g1.error shouldBe "GRAPH_TIMEOUT"
      g1.json("retryable").bool shouldBe true
      local.get(local.g, "/v1/graph/nodes/" + Spec.Alice).status shouldBe 504
      val g3 = local.get(local.g, "/v1/graph/nodes/" + Spec.Alice)
      withClue(g3) { g3.status shouldBe 503 }
      g3.error shouldBe "DEPENDENCY_UNAVAILABLE"
      local.get(local.g, "/healthz", token = None).status shouldBe 200
      val gr = local.get(local.g, "/readyz", token = None)
      gr.status shouldBe 503
      gr.json("checks")(0)("status").str shouldBe "OPEN"
    } finally local.close()
  }
}
