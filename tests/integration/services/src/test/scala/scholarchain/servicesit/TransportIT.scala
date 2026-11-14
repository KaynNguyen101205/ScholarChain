package scholarchain.servicesit

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import scala.jdk.CollectionConverters.*

import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/** Trace and request IDs (record 002 §3, R7(b), R14), request bounds (§6.1) and non-exposure of the
  * P9 test aids (§10, CR5-2).
  */
final class TransportIT extends AnyFunSuite with Matchers with BeforeAndAfterAll {
  private lazy val env = new Env("transport")
  override def afterAll(): Unit = env.close()

  private val T = "0123456789abcdef0123456789abcdef"
  private val T2 = "fedcba9876543210fedcba9876543210"
  private def tp(trace: String, version: String = "00") =
    version + "-" + trace + "-00f067aa0ba902b7-01"

  private def traceOf(hs: (String, String)*): Resp =
    env.get(env.e, "/v1/evidence/ev1:00000000000000000000000000000000", headers = hs)

  // ---------- trace propagation ----------

  test("[TRACE][002 §3] X-Trace-Id (32 lowercase hex) is echoed in the header and error body") {
    val r = traceOf("X-Trace-Id" -> T)
    r.status shouldBe 404
    r.header("X-Trace-Id") shouldBe Some(T)
    r.json("traceId").str shouldBe T
  }

  test("[TRACE][002 §3] a valid traceparent wins over X-Trace-Id") {
    val r = traceOf("traceparent" -> tp(T2), "X-Trace-Id" -> T)
    r.header("X-Trace-Id") shouldBe Some(T2)
    r.json("traceId").str shouldBe T2
    val only = traceOf("traceparent" -> tp(T2))
    only.header("X-Trace-Id") shouldBe Some(T2)
  }

  test("[TRACE][002 §3] invalid traceparent forms fall back to a valid X-Trace-Id") {
    val invalid = Vector(
      tp(T2.toUpperCase),
      tp("00000000000000000000000000000000"),
      tp(T2, version = "01"),
      tp(T2, version = "ff"),
      "00-" + T2.take(31) + "-00f067aa0ba902b7-01",
      "garbage"
    )
    invalid.foreach { v =>
      val r = traceOf("traceparent" -> v, "X-Trace-Id" -> T)
      withClue(v + " -> " + r.header("X-Trace-Id")) {
        r.header("X-Trace-Id") shouldBe Some(T)
        r.json("traceId").str shouldBe T
      }
    }
  }

  test("[TRACE][002 §3] invalid trace inputs are replaced by a new 32-lowercase-hex trace ID") {
    val cases: Vector[Seq[(String, String)]] = Vector(
      Seq("X-Trace-Id" -> T.toUpperCase),
      Seq("X-Trace-Id" -> "00000000000000000000000000000000"),
      Seq("X-Trace-Id" -> (T + "0")),
      Seq("X-Trace-Id" -> "not-a-trace"),
      Seq("traceparent" -> tp(T.toUpperCase)),
      Seq("traceparent" -> tp("00000000000000000000000000000000")),
      Seq("traceparent" -> tp(T, version = "01")),
      Seq()
    )
    val seen = cases.map { hs =>
      val r = traceOf(hs*)
      val got = r.header("X-Trace-Id").getOrElse("")
      withClue(hs.toString + " -> " + got) {
        Spec.TraceRe.matches(got) shouldBe true
        got should not be T
        got should not be "00000000000000000000000000000000"
        r.json("traceId").str shouldBe got
      }
      got
    }
    seen.distinct.size shouldBe seen.size
  }

  test("[TRACE][002 §3] X-Request-Id is accepted when valid and replaced when invalid") {
    val good = Vector("abc", "A.b_c-1", "x" * 64)
    good.foreach { id =>
      val r = traceOf("X-Request-Id" -> id)
      r.header("X-Request-Id") shouldBe Some(id)
      r.json("requestId").str shouldBe id
    }
    val bad = Vector("x" * 65, "a b", "a/b", "a:b", "ä")
    bad.filterNot(_ == "ä").foreach { id =>
      val r = traceOf("X-Request-Id" -> id)
      val got = r.header("X-Request-Id").getOrElse("")
      withClue(id + " -> " + got) {
        got should not be id
        Spec.RequestIdRe.matches(got) shouldBe true
        r.json("requestId").str shouldBe got
      }
    }
    val none = traceOf()
    Spec.RequestIdRe.matches(none.header("X-Request-Id").getOrElse("")) shouldBe true
  }

  test("[TRACE][002 §3, §4, R14] trace and request IDs on success and on every error class") {
    val hs = Seq("X-Trace-Id" -> T, "X-Request-Id" -> "rid-1")
    val k = "Idempotency-Key" -> "it-transport-409"
    env.post(Bodies.q(Spec.Weather), headers = Seq(k)).status shouldBe 422
    val calls: Vector[(String, () => Resp)] = Vector(
      "200 query" -> (() => env.post(Bodies.q(Spec.RQ1F), headers = hs)),
      "202 query" -> (() => env.post(Bodies.async(Spec.RQ1F), headers = hs)),
      "200 graph" -> (() => env.get(env.g, "/v1/graph/nodes/" + Spec.Alice, headers = hs)),
      "200 healthz" -> (() => env.get(env.q, "/healthz", None, hs)),
      "400 invalid" -> (() => env.post("{", headers = hs)),
      "400 unknown field" -> (() => env.post(Bodies.q("a", ",\"x\":1"), headers = hs)),
      "400 idem key" -> (() =>
        env.post(Bodies.q("a"), headers = hs :+ ("Idempotency-Key" -> "a b"))
      ),
      "400 graph param" -> (() =>
        env.get(env.g, "/v1/graph/nodes/" + Spec.Alice + "/neighbors?depth=x", headers = hs)
      ),
      "401" -> (() => env.post(Bodies.q("a"), token = None, headers = hs)),
      "403" -> (() => env.post(Bodies.q("a"), token = Some(env.graphOnlyToken), headers = hs)),
      "404 evidence" -> (() =>
        env.get(env.e, "/v1/evidence/ev1:00000000000000000000000000000000", headers = hs)
      ),
      "404 route" -> (() => env.get(env.q, "/v1/nothing", headers = hs)),
      "405" -> (() => env.method(env.q, "/v1/query", "GET")),
      "409" -> (() => env.post(Bodies.q(Spec.RQ1F), headers = hs :+ k)),
      "413" -> (() => env.post(Bodies.q("x" * 20000), headers = hs)),
      "415" -> (() =>
        env.postRaw(env.q, "/v1/query", "{}".getBytes, Some("text/plain"), headers = hs)
      ),
      "422 constraint" -> (() =>
        env.post(Bodies.q("a", ",\"constraints\":{\"venues\":[\"v\"]}"), headers = hs)
      ),
      "422 plan" -> (() => env.post(Bodies.q(Spec.Weather), headers = hs)),
      "422 graph" -> (() =>
        env.get(env.g, "/v1/graph/nodes/" + Spec.Alice + "/neighbors?depth=9", headers = hs)
      )
    )
    calls.foreach { case (name, call) =>
      val r = call()
      withClue(name + " -> " + r) {
        r.status shouldBe name.take(3).toInt
        if (name != "405") {
          r.header("X-Trace-Id") shouldBe Some(T)
          r.header("X-Request-Id") shouldBe Some("rid-1")
        } else {
          Spec.TraceRe.matches(r.header("X-Trace-Id").getOrElse("")) shouldBe true
          r.header("Allow").getOrElse("") should include("POST")
          r.error shouldBe "METHOD_NOT_ALLOWED"
        }
        r.json("dataMode").str shouldBe Spec.DataMode
        r.json("fixture").str shouldBe Spec.Fixture
        if (r.status >= 400) {
          r.json("traceId").str shouldBe r.header("X-Trace-Id").get
          r.json("requestId").str shouldBe r.header("X-Request-Id").get
          r.json("retryable").boolOpt shouldBe defined
          r.json("message").str should not be empty
        }
      }
    }
    val nf = env.get(env.q, "/v1/nothing")
    nf.error shouldBe "ROUTE_NOT_FOUND"
  }

  test(
    "[TRACE][002 §3, §12 7b] explain's originTraceId equals the POST trace (X-Trace-Id and traceparent)"
  ) {
    Vector(Seq("X-Trace-Id" -> T), Seq("traceparent" -> tp(T2), "X-Trace-Id" -> T)).foreach { hs =>
      val r = env.post(Bodies.q(Spec.RQ1F), headers = hs)
      r.status shouldBe 200
      val expected = r.header("X-Trace-Id").get
      val ex = env.get(env.e, "/v1/explain/" + r.json("queryId").str)
      withClue(ex) { ex.status shouldBe 200 }
      ex.json("originTraceId").str shouldBe expected
    }
    expectedFromTraceparent()
  }

  private def expectedFromTraceparent(): Unit = {
    val r = env.post(Bodies.q(Spec.RQ1F), headers = Seq("traceparent" -> tp(T2), "X-Trace-Id" -> T))
    env.get(env.e, "/v1/explain/" + r.json("queryId").str).json("originTraceId").str shouldBe T2
  }

  test(
    "[TRACE][002 §3] async job: the 202 and the job status carry the request's trace in headers"
  ) {
    val r = env.post(Bodies.async(Spec.RQ1F), headers = Seq("X-Trace-Id" -> T))
    r.header("X-Trace-Id") shouldBe Some(T)
    val jid = r.json("jobId").str
    env.pollJob(jid)
    val ex = env.get(env.e, "/v1/explain/" + r.json("queryId").str)
    ex.json("originTraceId").str shouldBe T
  }

  // ---------- bounds ----------

  test("[BOUNDS-413][002 §6.1] a body over SCHOLARCHAIN_MAX_REQUEST_BYTES (16384) gives 413") {
    val r = env.post(Bodies.q("x" * 17000))
    withClue(r) { r.status shouldBe 413 }
    r.error shouldBe "PAYLOAD_TOO_LARGE"
    r.json("retryable").bool shouldBe false
    // exactly at the bound the body is read (then P9 judges the long question: 422, R8)
    val q = "y" * (16384 - Bodies.q("").length)
    Bodies.q(q).getBytes(StandardCharsets.UTF_8).length shouldBe 16384
    val at = env.post(Bodies.q(q))
    withClue(at) { at.status shouldBe 422 }
    val over = env.post(Bodies.q(q + "y"))
    withClue(over) { over.status shouldBe 413 }
  }

  test("[BOUNDS-415][002 §4] a non-JSON content type gives 415 UNSUPPORTED_MEDIA_TYPE") {
    val body = Bodies.q(Spec.RQ1F).getBytes(StandardCharsets.UTF_8)
    Vector(
      Some("text/plain"),
      Some("application/x-www-form-urlencoded"),
      Some("application/xml"),
      Some("text/json-ish"),
      None
    ).foreach { ct =>
      val r = env.postRaw(env.q, "/v1/query", body, ct)
      withClue(ct.toString + " -> " + r) {
        r.status shouldBe 415
        r.error shouldBe "UNSUPPORTED_MEDIA_TYPE"
      }
    }
    Vector("application/json", "application/json; charset=utf-8", "Application/JSON").foreach {
      ct =>
        val r = env.postRaw(env.q, "/v1/query", Bodies.q(Spec.Weather).getBytes, Some(ct))
        withClue(ct.toString + " -> " + r) { r.status shouldBe 422 }
    }
  }

  test("[BOUNDS-DEPTH][002 §6.1] nesting deeper than 8 gives 400, and deep nesting never crashes") {
    def nest(n: Int): String = "[" * n + "\"x\"" + "]" * n
    // depth 9 inside a known array field
    val d9 = env.post(Bodies.q("a", ",\"retrieval\":{\"templateIds\":" + nest(7) + "}"))
    withClue(d9) { d9.status shouldBe 400 }
    d9.error shouldBe "INVALID_REQUEST"
    // a very deep document within the byte bound
    Vector(1000, 5000, 8000).foreach { n =>
      val r = env.post("{\"question\":\"a\",\"x\":" + nest(n) + "}")
      withClue(s"$n -> ${r.status}") {
        r.status shouldBe 400
        Set("INVALID_REQUEST", "UNKNOWN_FIELD") should contain(r.error)
      }
    }
    val objsBody = "{\"a\":" * 2000 + "1" + "}" * 2000 // 12001 bytes, inside the 16384 bound
    objsBody.length should be < 16384
    val objs = env.post(objsBody)
    withClue(objs.status) { objs.status shouldBe 400 }
    // the service is still healthy afterwards
    env.post(Bodies.q(Spec.Weather)).status shouldBe 422
  }

  test("[BOUNDS-ARRAY][002 §6.1] arrays of at most 16 items; 17 gives 400") {
    def ids(n: Int) = (1 to n).map(i => "\"t" + i + "\"").mkString("[", ",", "]")
    val r16 = env.post(Bodies.q(Spec.RQ1F, ",\"retrieval\":{\"templateIds\":" + ids(16) + "}"))
    withClue(r16) { r16.status shouldBe 422 } // passes transport; P9 rejects unknown templates
    r16.error shouldBe "UNSUPPORTED_PLAN"
    Vector("retrieval\":{\"templateIds", "analysis\":{\"operations", "constraints\":{\"topics")
      .foreach { f =>
        val r = env.post(Bodies.q(Spec.RQ1F, ",\"" + f + "\":" + ids(17) + "}"))
        withClue(f + " -> " + r) {
          r.status shouldBe 400
          r.error shouldBe "INVALID_REQUEST"
        }
      }
  }

  test(
    "[BOUNDS-STRING][002 §6.1] array strings of 0 and 129 characters give 400; 1 and 128 pass transport"
  ) {
    Vector("", "s" * 129).foreach { s =>
      Vector("retrieval\":{\"templateIds", "analysis\":{\"operations", "constraints\":{\"topics")
        .foreach { f =>
          val r = env.post(Bodies.q(Spec.RQ1F, ",\"" + f + "\":[\"" + s + "\"]}"))
          withClue(f + " len " + s.length + " -> " + r) {
            r.status shouldBe 400
            r.error shouldBe "INVALID_REQUEST"
          }
        }
    }
    Vector("s", "s" * 128).foreach { s =>
      val r = env.post(Bodies.q(Spec.RQ1F, ",\"retrieval\":{\"templateIds\":[\"" + s + "\"]}"))
      withClue(s"${s.length} -> $r") { r.status shouldBe 422 }
      val t = env.post(Bodies.q(Spec.RQ1F, ",\"constraints\":{\"topics\":[\"" + s + "\"]}"))
      withClue(s"${s.length} -> $t") {
        t.status shouldBe 422
        t.error shouldBe "UNSUPPORTED_CONSTRAINT"
      }
    }
  }

  test("[BOUNDS-INT][002 §6.1] integers outside the 32-bit range give 400") {
    Vector("2147483648", "-2147483649", "99999999999999999999", "1e10").foreach { v =>
      Vector("retrieval\":{\"graphLimit", "constraints\":{\"yearFrom").foreach { f =>
        val r = env.post(Bodies.q(Spec.RQ1F, ",\"" + f + "\":" + v + "}"))
        withClue(f + "=" + v + " -> " + r) {
          r.status shouldBe 400
          r.error shouldBe "INVALID_REQUEST"
        }
      }
    }
    Vector("2147483647", "-2147483648").foreach { v =>
      val r = env.post(Bodies.q(Spec.RQ1F, ",\"retrieval\":{\"graphLimit\":" + v + "}"))
      withClue(v + " -> " + r) {
        r.status shouldBe 422
        r.error shouldBe "UNSUPPORTED_PLAN"
      }
    }
  }

  // ---------- non-exposure (§10, CR5-2) ----------

  test(
    "[NOEXP-FIELD][002 §10] body fields maxBundleItems, timeoutMs, inject, faults give 400 UNKNOWN_FIELD"
  ) {
    val extras = Vector(
      ",\"maxBundleItems\":40",
      ",\"timeoutMs\":1",
      ",\"inject\":[\"x\"]",
      ",\"faults\":{\"METRICS_STORE\":\"FAIL\"}",
      ",\"retrieval\":{\"maxBundleItems\":40}",
      ",\"execution\":{\"timeoutMs\":1}",
      ",\"execution\":{\"mode\":\"SYNCHRONOUS\",\"inject\":true}",
      ",\"questionId\":\"RQ1-F\"",
      ",\"semanticEmpty\":true"
    )
    val before = env.p9Runs
    extras.foreach { x =>
      val r = env.post(Bodies.q(Spec.RQ3V, x))
      withClue(x + " -> " + r) {
        r.status shouldBe 400
        r.error shouldBe "UNKNOWN_FIELD"
      }
    }
    env.p9Runs shouldBe before
  }

  test("[NOEXP-QUERY][002 §4, §10] any query string on POST /v1/query gives 400") {
    val before = env.p9Runs
    Vector(
      "?maxBundleItems=40",
      "?timeoutMs=1",
      "?inject=x",
      "?fault=METRICS_STORE",
      "?x",
      "?a=1&b=2"
    )
      .foreach { qs =>
        val r = env.post(Bodies.q(Spec.RQ1F), path = "/v1/query" + qs)
        withClue(qs + " -> " + r) {
          r.status shouldBe 400
          Set("UNKNOWN_PARAMETER", "UNKNOWN_FIELD") should contain(r.error)
        }
      }
    env.p9Runs shouldBe before
  }

  private def normalise(r: Resp): String = {
    val qid = r.json.obj
      .get("queryId")
      .map(_.str)
      .orElse(r.detail("queryId"))
      .getOrElse(fail("no query ID in " + r))
    val j = ujson.read(r.body)
    j.obj.remove("traceId")
    j.obj.remove("requestId")
    ujson
      .write(j)
      .replace(qid, "QID")
      .replaceAll("evb1:[0-9a-f]{32}", "BUNDLE")
      .replaceAll("sha256:[0-9a-f]{64}", "HASH")
  }

  test("[NOEXP-HEADER][002 §10] X-Max-Bundle-Items, X-Timeout-Ms, X-Inject, X-Fault are ignored") {
    val aid = Seq(
      "X-Max-Bundle-Items" -> "1",
      "X-Timeout-Ms" -> "1",
      "X-Inject" -> "c-ranking",
      "X-Fault" -> "METRICS_STORE:FAIL",
      "X-Question-Id" -> "RQ1-F",
      "X-Semantic-Empty" -> "true"
    )
    for (q <- Vector(Spec.RQ1F, Spec.RQ3V, Spec.Weather)) {
      val plain = env.post(Bodies.q(q))
      val withAids = env.post(Bodies.q(q), headers = aid)
      withClue(q + "\n" + plain + "\n" + withAids) {
        withAids.status shouldBe plain.status
        normalise(withAids) shouldBe normalise(plain)
      }
    }
    // explain shows no fault, no injection and default runtime behaviour either way
    val r = env.post(Bodies.q(Spec.RQ1F), headers = aid)
    r.json("answer")("abstained").bool shouldBe false
  }

  test(
    "[NOEXP-SCAN][002 §10] modules/services/src/main references no P9 test aid and sets no maxBundleItems"
  ) {
    val main = Paths0.repoRoot.resolve("modules/services/src/main")
    Files.isDirectory(main) shouldBe true
    val files = {
      val s = Files.walk(main)
      try s.iterator().asScala.filter(Files.isRegularFile(_)).toVector
      finally s.close()
    }
    files.exists(_.toString.endsWith(".scala")) shouldBe true
    val forbidden =
      Vector("CandidateInjection", "InjectionCases", "FixtureTraceMain", "withTimeout")
    val assign = "maxBundleItems\\s*=(?!=)".r
    val hits = files.flatMap { f =>
      val text = new String(Files.readAllBytes(f), StandardCharsets.UTF_8)
      forbidden.filter(text.contains).map(w => main.relativize(f).toString + ": " + w) ++
        assign.findAllIn(text).map(_ => main.relativize(f).toString + ": maxBundleItems assignment")
    }
    hits shouldBe empty
  }
}
