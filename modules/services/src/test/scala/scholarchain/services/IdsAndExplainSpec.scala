package scholarchain.services

import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.WireValue
import scholarchain.domain.WireValue.*
import scholarchain.rag.runtime.{
  FaultInjector,
  FaultMode,
  InjectionCases,
  PlanRequest,
  PortName,
  ReadLog,
  RuntimeConfig,
  RuntimePipeline
}
import scholarchain.services.common.*
import scholarchain.services.evidence.ExplainView
import scholarchain.services.lifecycle.{LifecycleScript, Probe}
import scholarchain.services.query.{
  FixtureRuntimeFactory,
  QueryApi,
  QueryDeps,
  RuntimeFactory,
  RuntimeRun
}

/** Request and trace IDs on every error class (§3), S1, R16(b)/S4 withholding, and evidence text
  * and record bounds (§6.2, R2).
  */
final class IdsAndExplainSpec extends AnyFunSuite with ServiceTestSupport {

  private val Rid = "rid.echo-1"
  private val Tid = "0af7651916cd43dd8448eb211c80319c"
  private val idHeaders = Vector("X-Request-Id" -> Rid, "X-Trace-Id" -> Tid)

  private def echoed(p: Probe, status: Int, code: String): Unit = {
    assert(p.status == status && p.str("error").contains(code), status.toString + " " + p.body)
    assert(idsEchoed(p, Some(Rid), Some(Tid)), status.toString + " " + p.headers)
    assert(
      p.str("dataMode").contains("SYNTHETIC_FIXTURE") && p
        .str("fixture")
        .contains("p9-l1-runtime-fixture-v1")
    )
  }

  test("§3: X-Request-Id and X-Trace-Id are echoed on every error class, in headers and body") {
    val dir = freshDir("ids")
    val limited = Hashes.hex(IdGen.randomBytes(32))
    val auth2 = LocalTokenAuth
      .fromJson(
        LocalTokenAuth.document(
          Vector(
            ("local-client", Hashes.sha256Hex(clientToken), LocalTokenAuth.defaultScopes),
            ("read-only", Hashes.sha256Hex(limited), Vector(Scopes.QueryRead))
          )
        )
      )
      .get
    val q = QueryApi.start(
      queryConfig(dir),
      auth2,
      QueryDeps(new FixtureRuntimeFactory(fixture), localStore(dir), Clock.system, _ => ())
    )
    val e = startEvidence(dir)
    val toggle = new ToggleFaults
    toggle.faults = Vector(PortName.METRICS_STORE -> FaultMode.FAIL)
    val failing = new ConfiguredFactory(RuntimeConfig.default, () => toggle.fresh(), fixture)
    val dirB = freshDir("ids-b")
    val qb = startQuery(
      queryConfig(dirB)
        .copy(maxRetries = 0, common = common("query-api").copy(breakerThreshold = 1)),
      factory = failing
    )
    val gated = new GatedFactory(new FixtureRuntimeFactory(fixture))
    val dirC = freshDir("ids-c")
    val qc = startQuery(
      queryConfig(dirC).copy(workers = 1, maxPendingJobs = 1, syncDeadlineMs = 300L),
      factory = gated
    )
    val dirD = freshDir("ids-d")
    val qd =
      startQuery(queryConfig(dirD).copy(common = common("query-api").copy(maxResponseBytes = 2000)))
    try {
      val body = TestData.body(TestData.Rq1f)
      val h = idHeaders :+ bearer(clientToken)
      echoed(post(q, "{", h*), 400, "INVALID_REQUEST")
      echoed(post(q, body, idHeaders*), 401, "UNAUTHENTICATED")
      echoed(post(q, body, (idHeaders :+ bearer(limited))*), 403, "FORBIDDEN")
      echoed(get(q, "/v1/jobs/job-" + "0" * 26, h*), 404, "JOB_NOT_FOUND")
      echoed(get(q, "/v1/unknown", h*), 404, "ROUTE_NOT_FOUND")
      echoed(get(q, "/v1/query", h*), 405, "METHOD_NOT_ALLOWED")
      post(q, body, (h :+ ("Idempotency-Key" -> "ids-k"))*)
      echoed(
        post(q, TestData.body(TestData.Rq3v), (h :+ ("Idempotency-Key" -> "ids-k"))*),
        409,
        "IDEMPOTENCY_KEY_REUSED"
      )
      echoed(post(q, TestData.body("x" * 17000), h*), 413, "PAYLOAD_TOO_LARGE")
      echoed(HttpProbeTest.post(q, body, "text/plain", h*), 415, "UNSUPPORTED_MEDIA_TYPE")
      echoed(post(q, TestData.body("What is the weather today?"), h*), 422, "UNSUPPORTED_PLAN")
      echoed(get(e, "/v1/explain/qry-" + "A" * 26, h*), 404, "QUERY_NOT_FOUND")
      echoed(post(qd, body, h*), 500, "INTERNAL_ERROR")
      echoed(post(qb, body, h*), 502, "DOWNSTREAM_FAILURE")
      echoed(post(qb, body, h*), 503, "DEPENDENCY_UNAVAILABLE")
      assert(
        post(
          qc,
          TestData.body(TestData.Rq1f, "execution" -> J.obj("mode" -> J.str("ASYNCHRONOUS"))),
          h*
        ).status == 202
      )
      assert(gated.entered.tryAcquire(10, TimeUnit.SECONDS))
      echoed(post(qc, body, h*), 429, "QUEUE_FULL")
      gated.gate.countDown()
      assert(awaitTrue(metric(qc, "p10_jobs_running{unit=\"query-api\"}") == 0L))
      val slow = new GatedFactory(new FixtureRuntimeFactory(fixture))
      val dirE = freshDir("ids-e")
      withUnit(startQuery(queryConfig(dirE).copy(syncDeadlineMs = 300L), factory = slow)) { qe =>
        echoed(post(qe, body, h*), 504, "WORKFLOW_TIMEOUT")
        slow.gate.countDown()
      }
      // Success responses carry the IDs in headers too.
      val ok = get(q, "/healthz", idHeaders*)
      assert(ok.header("X-Request-Id").contains(Rid) && ok.header("X-Trace-Id").contains(Tid))
    } finally {
      gated.gate.countDown()
      Vector(q, e, qb, qc, qd).foreach(_.stop())
    }
  }

  test("§3: traceparent parsing and replacement of invalid IDs") {
    withUnit(startGraph()) { g =>
      def trace(hs: (String, String)*): String = get(g, "/healthz", hs*).header("X-Trace-Id").get
      def rid(hs: (String, String)*): String = get(g, "/healthz", hs*).header("X-Request-Id").get
      val t = "4bf92f3577b34da6a3ce929d0e0e4736"
      assert(trace("traceparent" -> ("00-" + t + "-00f067aa0ba902b7-01")) == t)
      assert(trace("traceparent" -> ("00-" + t + "-00f067aa0ba902b7-01"), "X-Trace-Id" -> Tid) == t)
      Vector(
        "01-" + t + "-00f067aa0ba902b7-01",
        "00-" + "0" * 32 + "-00f067aa0ba902b7-01",
        "00-" + t + "-" + "0" * 16 + "-01",
        "00-" + t.toUpperCase + "-00f067aa0ba902b7-01",
        "00-" + t + "-00f067aa0ba902b7"
      ).foreach { tp =>
        assert(trace("traceparent" -> tp, "X-Trace-Id" -> Tid) == Tid, tp)
        val generated = trace("traceparent" -> tp)
        assert(generated.matches("[0-9a-f]{32}") && generated != t, tp)
      }
      Vector(Tid.toUpperCase, "abc", "0" * 32).foreach { x =>
        val generated = trace("X-Trace-Id" -> x)
        assert(generated.matches("[0-9a-f]{32}") && generated != x.toLowerCase, x)
      }
      assert(rid("X-Request-Id" -> "ok_id.1-2") == "ok_id.1-2")
      Vector("a" * 65, "bad id!").foreach { x =>
        val r = rid("X-Request-Id" -> x)
        assert(r != x && r.matches("[A-Za-z0-9._-]{1,64}"), x)
      }
    }
  }

  /** S1: a REMOVED candidate from P9's own verifier, via the INJ-1 hook. Test-only (§10). */
  private final class InjectingFactory extends RuntimeFactory {
    def adapter: String = "P9_SYNTHETIC_FIXTURE"
    def newRun(): RuntimeRun = {
      val pipeline =
        RuntimePipeline.fixture(RuntimeConfig.default, new FaultInjector, new ReadLog, fixture)
      (req: PlanRequest) =>
        pipeline.run(req, Vector(InjectionCases.byId("INJ-1").get.injection), None)
    }
  }

  test(
    "S1/T7: a candidate that is not a served claim is identified by index only and listed in notServed"
  ) {
    val dir = freshDir("s1")
    val q = startQuery(queryConfig(dir), factory = new InjectingFactory)
    val e = startEvidence(dir)
    try {
      val p = post(q, TestData.body(TestData.Rq1f), bearer(clientToken))
      assert(p.status == 200)
      val claimIds = J.arrAt(p.json.get, "answer", "claims").flatMap(J.strAt(_, "claimId"))
      assert(claimIds == Vector("c-ranking", "c-team-size"))
      val x = get(e, "/v1/explain/" + p.str("queryId").get, bearer(clientToken)).json.get
      val cands = J.arrAt(x, "runtime", "candidates")
      assert(cands.size == 3)
      assert(cands.map(c => J.intAt(c, "candidateIndex").get) == Vector(0, 1, 2))
      val withheld = cands.filter(c => J.get(c, "candidateId").isEmpty)
      assert(withheld.size == 1 && J.strAt(withheld.head, "disposition").contains("REMOVED"))
      assert(cands.flatMap(J.strAt(_, "candidateId")).toSet == claimIds.toSet)
      assert(J.strVector(J.get(x, "notServed").get).contains(ExplainView.CandidateIdPath))
      assert(
        !LifecycleScript.containsText(
          LifecycleScript.withoutNotServed(x),
          Vector("inj-INJ-1", "Dana Lopez has 5")
        )
      )
      assert(LifecycleScript.forbiddenKeys(x).isEmpty)
    } finally { q.stop(); e.stop() }
  }

  test(
    "R16(b)/S4: atomOutcomes serve only index, type, status; stages only stage, status, latencyMillis"
  ) {
    val dir = freshDir("s4")
    val q = startQuery(queryConfig(dir))
    val e = startEvidence(dir)
    try {
      val p = post(q, TestData.body(TestData.Rq1f), bearer(clientToken))
      val x = get(e, "/v1/explain/" + p.str("queryId").get, bearer(clientToken)).json.get
      val outcomes = J.arrAt(x, "runtime", "candidates").flatMap(c => J.arrAt(c, "atomOutcomes"))
      assert(outcomes.nonEmpty)
      assert(outcomes.forall(o => J.fields(o).map(_._1) == Vector("index", "type", "status")))
      val stages = J.arrAt(x, "runtime", "stages")
      assert(
        stages.nonEmpty && stages.forall(s =>
          J.fields(s).map(_._1) == Vector("stage", "status", "latencyMillis")
        )
      )
      val notServed = J.strVector(J.get(x, "notServed").get)
      Vector(
        "candidates[].reasons",
        "candidates[].untypedNumbers",
        "synthesisAttempts[].schemaErrors",
        "candidates[].atomOutcomes[].detail",
        "synthesisAttempts",
        "candidates[].freeText",
        "error.detail",
        "planError.message"
      ).foreach(n => assert(notServed.contains(n), n))
      assert(
        notServed == notServed.sorted.distinct && notServed.forall(
          ExplainView.WithholdablePaths.contains
        )
      )
      assert(!notServed.contains(ExplainView.CandidateIdPath))
      assert(LifecycleScript.forbiddenKeys(x).isEmpty)
      assert(
        J.strVector(J.get(x, "notAvailable").get) == Vector("scoreComponents", "indexesQueried")
      )
      assert(
        J.at(x, "runtime", "error").contains(WNull) && J
          .at(x, "runtime", "planError")
          .contains(WNull)
      )
      assert(J.boolAt(x, "service", "abandonedBySyncDeadline").contains(false))
      assert(J.boolAt(x, "service", "abandonedByJobDeadline").contains(false))
      assert(J.intAt(x, "service", "cacheHits").contains(0))
    } finally { q.stop(); e.stop() }
  }

  test(
    "§6.2/R2: evidence text is cut at 2000 with textTruncated; a record over 8192 bytes loses its payload"
  ) {
    val dir = freshDir("trunc")
    val store = localStore(dir)
    val qid = "qry-" + "TRUNC0000000000000000000AB"
    val evId = "ev1:" + "c" * 32
    val longText = "t" * 1999 + "😀" + "u" * 600 // a surrogate pair straddles the cut
    val bigPayload = J.obj(
      "kind" -> J.str("population"),
      "members" -> J.strs((1 to 400).map(i => f"scr1:$i%032x"))
    )
    val record = J.obj(
      "schemaVersion" -> J.str("p10-query-record-v1"),
      "queryId" -> J.str(qid),
      "principal" -> J.str("local-client"),
      "evidence" -> J.arr(
        Vector(
          J.obj(
            "item" -> J.obj(
              "evidenceId" -> J.str(evId),
              "evidenceType" -> J.str("TEXT_CHUNK"),
              "subjectId" -> J.str("s"),
              "payloadRef" -> J.str("p"),
              "workId" -> J.nul,
              "sourceUri" -> J.str("fixture://x"),
              "chunkId" -> J.nul,
              "graphPath" -> J.nul,
              "score" -> WNumber("0.5"),
              "text" -> J.str(longText),
              "provenance" -> J.obj("schemaVersion" -> J.str("provenance-v1"))
            ),
            "quarantined" -> J.bool(false),
            "record" -> J.obj(
              "label" -> J.str("EV-TEST"),
              "kind" -> J.str("DETERMINISTIC"),
              "definition" -> J.str("d"),
              "fixtureOnlyDefinition" -> J.bool(true),
              "untrustedSemanticContext" -> J.bool(false),
              "quarantined" -> J.bool(false),
              "quarantineMarkers" -> J.strs(Vector.empty),
              "window" -> J.nul,
              "evidence" -> J.obj(),
              "payload" -> bigPayload
            )
          )
        )
      )
    )
    val ctx = CallContext(Tid, Rid)
    assert(
      store.put(qid, J.bytes(record), Vector(evId), new CommitGuard, ctx) == PutResult.Committed
    )
    withUnit(startEvidence(dir)) { e =>
      val p = get(e, "/v1/evidence/" + evId, bearer(clientToken))
      assert(p.status == 200, p.body)
      val text = p.str("text").get
      assert(text.length == 1999 && text == "t" * 1999) // the cut never splits the surrogate pair
      assert(p.json.flatMap(J.boolAt(_, "textTruncated")).contains(true))
      assert(p.json.flatMap(J.boolAt(_, "recordTruncated")).contains(true))
      assert(J.at(p.json.get, "record", "payload").contains(WNull))
      assert(
        J.strAt(p.json.get, "record", "label").contains("EV-TEST") && J
          .at(p.json.get, "record", "evidence")
          .isEmpty
      )
      assert(J.strVector(J.get(p.json.get, "inBundleOfQueryIds").get) == Vector(qid))
      assert(get(e, "/v1/evidence/" + evId, bearer(otherToken)).status == 404)
    }
    val (exact, cut) = EvidenceView.boundedText(Some("a" * 2000), quarantined = false)
    assert(exact == J.str("a" * 2000) && !cut)
    assert(EvidenceView.boundedText(Some("secret"), quarantined = true) == (J.nul, false))
  }
}
