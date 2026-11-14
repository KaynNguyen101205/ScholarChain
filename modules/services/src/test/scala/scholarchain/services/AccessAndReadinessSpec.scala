package scholarchain.services

import java.util.concurrent.TimeUnit

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.services.common.*
import scholarchain.services.lifecycle.Probe
import scholarchain.services.query.{FixtureRuntimeFactory, QueryApi, QueryDeps}

/** AD-1 authentication, R3 ownership, readiness versus liveness, and the S7 graph result. */
final class AccessAndReadinessSpec extends AnyFunSuite with ServiceTestSupport {

  private def isUnauthenticated(p: Probe): Boolean =
    p.status == 401 && p.str("error").contains("UNAUTHENTICATED") &&
      p.header("WWW-Authenticate").contains("Bearer realm=\"scholarchain-local\"")

  test("401 for missing, malformed and unknown tokens; 403 for a missing scope") {
    val dir = freshDir("auth")
    val limitedToken = Hashes.hex(IdGen.randomBytes(32))
    val limitedAuth = LocalTokenAuth
      .fromJson(
        LocalTokenAuth.document(
          Vector(
            ("local-client", Hashes.sha256Hex(clientToken), LocalTokenAuth.defaultScopes),
            ("read-only", Hashes.sha256Hex(limitedToken), Vector(Scopes.QueryRead))
          )
        )
      )
      .get
    val q = QueryApi.start(
      queryConfig(dir),
      limitedAuth,
      QueryDeps(new FixtureRuntimeFactory(fixture), localStore(dir), Clock.system, _ => ())
    )
    withUnit(q) { q =>
      val body = TestData.body(TestData.Rq1f)
      assert(isUnauthenticated(post(q, body)))
      assert(isUnauthenticated(post(q, body, "Authorization" -> "Bearer short")))
      assert(isUnauthenticated(post(q, body, "Authorization" -> ("Basic " + clientToken))))
      assert(isUnauthenticated(post(q, body, bearer(Hashes.hex(IdGen.randomBytes(32))))))
      val f = post(q, body, bearer(limitedToken))
      assert(f.status == 403 && f.str("error").contains("FORBIDDEN"))
      assert(f.str("traceId").exists(_.matches("[0-9a-f]{32}")) && f.str("requestId").isDefined)
    }
  }

  test(
    "R3: another principal's job, result, explain and evidence answer exactly like unknown ones"
  ) {
    val dir = freshDir("owner")
    val q = startQuery(queryConfig(dir))
    val e = startEvidence(dir)
    try {
      val a = post(
        q,
        TestData.body(TestData.Rq1f, "execution" -> J.obj("mode" -> J.str("ASYNCHRONOUS"))),
        bearer(clientToken)
      )
      val jobId = a.str("jobId").get
      val qid = a.str("queryId").get
      val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
      while (
        !get(q, "/v1/jobs/" + jobId, bearer(clientToken))
          .str("state")
          .contains("SUCCEEDED") && System.nanoTime() < end
      )
        Thread.sleep(100)
      val result = get(q, "/v1/jobs/" + jobId + "/result", bearer(clientToken)).json.get
      val firstClaim = J.arrAt(result, "answer", "claims").head
      val evId = J.strVector(J.get(firstClaim, "evidenceIds").get).head
      val js = get(q, "/v1/jobs/" + jobId, bearer(otherToken))
      assert(js.status == 404 && js.str("error").contains("JOB_NOT_FOUND"))
      val jr = get(q, "/v1/jobs/" + jobId + "/result", bearer(otherToken))
      assert(jr.status == 404 && jr.str("error").contains("JOB_NOT_FOUND"))
      val unknown = get(q, "/v1/jobs/job-" + "0" * 26, bearer(otherToken))
      assert(
        unknown.status == 404 && unknown.str("error") == js.str("error") && unknown.str(
          "message"
        ) == js.str("message")
      )
      val x = get(e, "/v1/explain/" + qid, bearer(otherToken))
      assert(x.status == 404 && x.str("error").contains("QUERY_NOT_FOUND"))
      val evOther = get(e, "/v1/evidence/" + evId, bearer(otherToken))
      assert(evOther.status == 404 && evOther.str("error").contains("EVIDENCE_NOT_FOUND"))
      val evOwn = get(e, "/v1/evidence/" + evId, bearer(clientToken))
      assert(
        evOwn.status == 200 && J.strVector(
          J.get(evOwn.json.get, "inBundleOfQueryIds").get
        ) == Vector(qid)
      )
      assert(
        get(q, "/v1/jobs/not-a-job", bearer(clientToken)).str("error").contains("INVALID_JOB_ID")
      )
      assert(
        get(e, "/v1/evidence/ev1:XYZ", bearer(clientToken))
          .str("error")
          .contains("INVALID_EVIDENCE_ID")
      )
      assert(
        get(e, "/v1/explain/bad", bearer(clientToken)).str("error").contains("INVALID_QUERY_ID")
      )
    } finally {
      q.stop()
      e.stop()
    }
  }

  test("health versus readiness: store DOWN keeps /healthz 200 and makes /readyz 503") {
    val dir = freshDir("ready")
    val down = new QueryRecordStore {
      def put(
          q: String,
          r: Array[Byte],
          e: Vector[String],
          g: CommitGuard,
          c: CallContext
      ): PutResult = PutResult.Failed
      def get(q: String, c: CallContext): Option[Array[Byte]] =
        throw new java.io.IOException("down")
      def queriesCiting(e: String, c: CallContext): Vector[String] =
        throw new java.io.IOException("down")
      def ready(write: Boolean): Boolean = false
    }
    withUnit(startQuery(queryConfig(dir), store = down)) { q =>
      val h = get(q, "/healthz")
      assert(h.status == 200 && h.str("status").contains("UP"))
      val r = get(q, "/readyz")
      assert(r.status == 503 && r.str("status").contains("NOT_READY"))
      val checks = J
        .arrAt(r.json.get, "checks")
        .map(c => J.strAt(c, "name").get -> J.strAt(c, "status").get)
        .toMap
      assert(checks("recordStore") == "DOWN" && checks("runtime") == "UP")
      assert(J.boolAt(r.json.get, "realIntegrationReady").contains(false))
      assert(
        get(q, "/metrics").body.contains(
          "p10_service_info{unit=\"query-api\",dataMode=\"SYNTHETIC_FIXTURE\",fixture=\"p9-l1-runtime-fixture-v1\"} 1"
        )
      )
    }
  }

  test(
    "routing: unknown route 404 ROUTE_NOT_FOUND; wrong method 405 with Allow; IDs echoed on errors"
  ) {
    withUnit(startGraph()) { g =>
      val nf = get(
        g,
        "/v1/nope",
        "X-Request-Id" -> "req.abc-1",
        "X-Trace-Id" -> "abcdefabcdefabcdefabcdefabcdef12"
      )
      assert(nf.status == 404 && nf.str("error").contains("ROUTE_NOT_FOUND"))
      assert(
        nf.header("X-Request-Id").contains("req.abc-1") && nf.str("requestId").contains("req.abc-1")
      )
      assert(nf.header("X-Trace-Id").contains("abcdefabcdefabcdefabcdefabcdef12"))
      val m = scholarchain.services.lifecycle.HttpProbe.send(
        "POST",
        g.baseUrl + "/healthz",
        Seq.empty,
        Some("{}")
      )
      assert(m.status == 405 && m.header("Allow").contains("GET"))
      val tp = get(
        g,
        "/healthz",
        "traceparent" -> "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01"
      )
      assert(tp.header("X-Trace-Id").contains("4bf92f3577b34da6a3ce929d0e0e4736"))
    }
  }

  test(
    "S7/R12: AUTHORED neighbours of Alice Nguyen are exactly W1, W2, W3, W7 at hop 1 (W9 excluded)"
  ) {
    withUnit(startGraph()) { g =>
      val p = get(
        g,
        "/v1/graph/nodes/scr1:00000000000000000000000000000001/neighbors?edgeTypes=AUTHORED",
        bearer(clientToken)
      )
      assert(p.status == 200, p.body)
      val items = J.arrAt(p.json.get, "items")
      assert(
        items.map(i => J.strAt(i, "neighborId").get) == Vector(
          "scw1:00000000000000000000000000000f01",
          "scw1:00000000000000000000000000000f02",
          "scw1:00000000000000000000000000000f03",
          "scw1:00000000000000000000000000000f07"
        )
      )
      assert(items.forall(i => J.intAt(i, "hop").contains(1)))
      val h1 = get(g, "/v1/graph/nodes/scr1:00000000000000000000000000000008", bearer(clientToken))
      val h2 = get(g, "/v1/graph/nodes/scr1:00000000000000000000000000000009", bearer(clientToken))
      assert(h1.status == 200 && h2.status == 200)
      assert(h1.str("properties", "displayName") == h2.str("properties", "displayName"))
      assert(h1.str("nodeId") != h2.str("nodeId"))
    }
  }
}
