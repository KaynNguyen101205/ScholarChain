package scholarchain.services.lifecycle

import java.net.URI
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.nio.charset.StandardCharsets
import java.time.Duration

import scala.jdk.CollectionConverters.*
import scala.util.control.NonFatal

import scholarchain.domain.{AnswerResponse, WireValue}
import scholarchain.domain.WireValue.*
import scholarchain.rag.runtime.{PlanRequest, RuntimePipeline}
import scholarchain.services.common.{Hashes, J}

/** One HTTP exchange as seen by the lifecycle client. */
final case class Probe(status: Int, headers: Map[String, Vector[String]], body: String) {
  lazy val json: Option[WireValue] = J.parse(body)
  def header(name: String): Option[String] =
    headers.get(name.toLowerCase(java.util.Locale.ROOT)).flatMap(_.headOption)
  def str(keys: String*): Option[String] = json.flatMap(J.strAt(_, keys*))
}

/** A loopback-only HTTP client (java.net.http). */
object HttpProbe {
  private val client =
    HttpClient
      .newBuilder()
      .version(HttpClient.Version.HTTP_1_1)
      .connectTimeout(Duration.ofSeconds(5))
      .build()

  def send(
      method: String,
      url: String,
      headers: Seq[(String, String)],
      body: Option[String]
  ): Probe = {
    val b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
    headers.foreach { case (k, v) => b.header(k, v) }
    val publisher = body.fold(HttpRequest.BodyPublishers.noBody())(s =>
      HttpRequest.BodyPublishers.ofString(s, StandardCharsets.UTF_8)
    )
    val resp =
      client.send(b.method(method, publisher).build(), HttpResponse.BodyHandlers.ofString())
    Probe(
      resp.statusCode(),
      resp.headers().map().asScala.toMap.map { case (k, v) =>
        k.toLowerCase(java.util.Locale.ROOT) -> v.asScala.toVector
      },
      resp.body()
    )
  }
}

/** The base URLs of the three units. */
final case class Endpoints(query: String, evidence: String, graph: String)

/** One lifecycle step: named checks plus a transcript (method, path, status, selected fields, and
  * dynamic IDs labelled as dynamic). Tokens and header values are never recorded.
  */
final class Step(val id: String, val title: String) {
  private val checks = Vector.newBuilder[(String, Boolean)]
  private val calls = Vector.newBuilder[WireValue]
  private val selected = Vector.newBuilder[(String, WireValue)]
  private val dynamic = Vector.newBuilder[(String, WireValue)]

  def check(name: String)(cond: => Boolean): Boolean = {
    val ok = try cond
    catch { case NonFatal(_) => false }
    checks += name -> ok
    ok
  }
  def call(method: String, path: String, p: Probe): Probe = {
    calls += J.obj("method" -> J.str(method), "path" -> J.str(path), "status" -> J.int(p.status))
    p
  }
  def select(name: String, v: WireValue): Unit = selected += name -> v
  def dyn(name: String, v: String): Unit = dynamic += name -> J.str(v)

  def checkList: Vector[(String, Boolean)] = checks.result()
  def pass: Boolean = checkList.nonEmpty && checkList.forall(_._2)

  def json: WireValue =
    J.obj(
      "step" -> J.str(id),
      "title" -> J.str(title),
      "pass" -> J.bool(pass),
      "checks" -> J.arr(checkList.map { case (n, ok) =>
        J.obj("check" -> J.str(n), "pass" -> J.bool(ok))
      }),
      "requests" -> J.arr(calls.result()),
      "selected" -> J.objV(selected.result()),
      "dynamic" -> J.objV(dynamic.result())
    )
}

/** Record 002 §12 steps 2 to 10e as amended (R10, R13, S1, S4, S8, T4, T6, U5). Static expected
  * values are literals here, from P9 gate I `RQ1-F-run1/answer.json` (SHA-256
  * 2d3da8028d452dbfc0cb4987ee493f3dec6945b56b66c271f9e3fe3d63bcbf6b).
  */
final class LifecycleScript(
    ep: Endpoints,
    clientToken: String,
    otherToken: String,
    runLabel: String
) {
  import LifecycleScript.*

  private def auth(token: String) = "Authorization" -> ("Bearer " + token)
  private val json = "Content-Type" -> "application/json"

  private def get(base: String, path: String, token: Option[String]): Probe =
    HttpProbe.send("GET", base + path, token.map(auth).toVector, None)

  private def post(path: String, body: String, headers: Seq[(String, String)]): Probe =
    HttpProbe.send("POST", ep.query + path, json +: headers, Some(body))

  def runsTotal(): Long =
    get(ep.query, "/metrics", None).body.linesIterator
      .find(_.startsWith("p10_p9_runs_total{unit=\"query-api\"} "))
      .map(_.split(' ').last.toLong)
      .getOrElse(0L)

  val traceId3: String = Hashes.sha256Hex("p10l1-lifecycle-" + runLabel).take(32)
  val key1: String = "p10l1-" + runLabel + "-k1"
  val key2: String = "p10l1-" + runLabel + "-k2"
  val body3: String =
    J.render(
      J.obj(
        "question" -> J.str(Rq1fQuestion),
        "execution" -> J.obj("mode" -> J.str("ASYNCHRONOUS"))
      )
    )

  // ------------------------------------------------------------------------------- step 2

  def step2(): Step = {
    val s = new Step("2", "GET /healthz and /readyz on each unit")
    Vector("query-api" -> ep.query, "evidence-api" -> ep.evidence, "graph-api" -> ep.graph)
      .foreach { case (unit, base) =>
        val h = s.call("GET", unit + " /healthz", get(base, "/healthz", None))
        s.check(unit + " healthz 200 UP")(h.status == 200 && h.str("status").contains("UP"))
        val r = s.call("GET", unit + " /readyz", get(base, "/readyz", None))
        s.check(unit + " readyz 200 READY FIXTURE realIntegrationReady=false")(
          r.status == 200 && r.str("status").contains("READY") && r
            .str("mode")
            .contains("FIXTURE") &&
            r.json.flatMap(J.boolAt(_, "realIntegrationReady")).contains(false)
        )
        s.check(unit + " readyz labelled SYNTHETIC_FIXTURE")(
          r.str("dataMode").contains("SYNTHETIC_FIXTURE")
        )
      }
    s
  }

  // --------------------------------------------------------------------------- steps 3-10e

  /** Runs steps 3 to 10e in order and returns them. */
  def steps3to10e(): Vector[Step] = {
    val out = Vector.newBuilder[Step]

    // Step 3
    val s3 = new Step("3", "POST /v1/query RQ1-F asynchronous with Idempotency-Key and X-Trace-Id")
    val p3 = s3.call(
      "POST",
      "/v1/query",
      post(
        "/v1/query",
        body3,
        Seq(auth(clientToken), "Idempotency-Key" -> key1, "X-Trace-Id" -> traceId3)
      )
    )
    val qid = p3.str("queryId").getOrElse("")
    val jobId = p3.str("jobId").getOrElse("")
    s3.check("status 202")(p3.status == 202)
    s3.check("status QUEUED")(p3.str("status").contains("QUEUED"))
    s3.check("queryId matches qry-[0-9A-Z]{26}")(qid.matches(QueryIdRe))
    s3.check("jobId matches job-[0-9A-Z]{26}")(jobId.matches(JobIdRe))
    s3.check("Location equals statusUrl")(
      p3.header("Location").isDefined && p3.header("Location") == p3.str("statusUrl")
    )
    s3.check("X-Trace-Id echoed")(p3.header("X-Trace-Id").contains(traceId3))
    s3.check("dataMode SYNTHETIC_FIXTURE")(p3.str("dataMode").contains("SYNTHETIC_FIXTURE"))
    s3.dyn("queryId", qid)
    s3.dyn("jobId", jobId)
    s3.dyn("traceId", traceId3)
    out += s3

    // Step 4
    val s4 =
      new Step("4", "poll GET /v1/jobs/{jobId} every 250 ms, at most 40 attempts, 10 s deadline")
    val deadline = System.nanoTime() + 10000L * 1000000L
    var last: Probe = null
    var attempts = 0
    var done = false
    while (!done && attempts < 40 && System.nanoTime() < deadline) {
      attempts += 1
      last = get(ep.query, "/v1/jobs/" + jobId, Some(clientToken))
      val st = last.str("state")
      if (st.contains("SUCCEEDED") || st.contains("FAILED")) done = true
      else Thread.sleep(250)
    }
    if (last != null) s4.call("GET", "/v1/jobs/{jobId} (last poll)", last)
    s4.select("pollAttempts", J.int(attempts))
    s4.check("state SUCCEEDED")(last.str("state").contains("SUCCEEDED"))
    s4.check("stage DONE")(last.str("stage").contains("DONE"))
    s4.check("resultUrl set")(last.str("resultUrl").contains("/v1/jobs/" + jobId + "/result"))
    s4.check("error null")(last.json.flatMap(J.get(_, "error")).contains(WNull))
    s4.check("timestamps ordered")({
      val c = last.str("createdAt").get
      val st = last.str("startedAt").get
      val co = last.str("completedAt").get
      val u = last.str("updatedAt").get
      c <= st && st <= co && c <= u && Vector(c, st, co, u).forall(_.matches(TimeRe))
    })
    s4.select("lastRuntimeStage", last.json.flatMap(J.get(_, "lastRuntimeStage")).getOrElse(WNull))
    s4.select("attempts", last.json.flatMap(J.get(_, "attempts")).getOrElse(WNull))
    out += s4

    // Step 5
    val s5 = new Step("5", "GET /v1/jobs/{jobId}/result")
    val p5 = s5.call(
      "GET",
      "/v1/jobs/{jobId}/result",
      get(ep.query, "/v1/jobs/" + jobId + "/result", Some(clientToken))
    )
    val answer = p5.json.flatMap(J.get(_, "answer")).getOrElse(WNull)
    val claims = J.arrAt(answer, "claims")
    val c0 = claims.lift(0).getOrElse(WNull)
    val c1 = claims.lift(1).getOrElse(WNull)
    s5.check("status 200")(p5.status == 200)
    s5.check("mode asynchronous")(p5.str("mode").contains("asynchronous"))
    s5.check("answer.schemaVersion answer-response-v1")(
      J.strAt(answer, "schemaVersion").contains("answer-response-v1")
    )
    s5.check("answer.queryId equals step 3 queryId")(J.strAt(answer, "queryId").contains(qid))
    s5.check("answer.abstained false")(J.boolAt(answer, "abstained").contains(false))
    s5.check("researchers equal P9 gate I RQ1-F")({
      val rows = J
        .arrAt(answer, "researchers")
        .map(r =>
          (
            J.strAt(r, "researcherId").get,
            J.strAt(r, "displayName").get,
            J.intAt(r, "value").get,
            J.intAt(r, "rank").get
          )
        )
      rows == ExpectedResearchers
    })
    s5.check("claims[0] c-ranking VERIFIED with the 12 gate I evidence IDs in order")(
      J.strAt(c0, "claimId").contains("c-ranking") &&
        J.strAt(c0, "verificationStatus").contains("VERIFIED") &&
        J.strVector(J.get(c0, "evidenceIds").get) == RankingEvidence
    )
    s5.check("claims[1] c-team-size with the 12 plus ev1:e676...")(
      J.strAt(c1, "claimId").contains("c-team-size") &&
        J.strVector(J.get(c1, "evidenceIds").get) == TeamSizeEvidence
    )
    s5.check("summary prefix [SYNTHETIC_FIXTURE p9-l1-runtime-fixture-v1]")(
      J.strAt(answer, "summary").exists(_.startsWith(SummaryPrefix))
    )
    s5.select("bundleId (dynamic)", J.optStr(J.strAt(answer, "bundleId")))
    s5.select("answerHash (dynamic)", J.optStr(J.strAt(answer, "answerHash")))
    out += s5

    // Step 5b
    val s5b = new Step("5b", "answer byte-identical to an in-process P9 run with the same query ID")
    val direct = RuntimePipeline.fixture().run(PlanRequest(qid, Rq1fQuestion))
    val directText = direct.answer.map(a => AnswerResponse.write(a)).getOrElse("")
    val servedText = J.render(answer)
    s5b.check("byte-identical answer JSON")(directText.nonEmpty && directText == servedText)
    s5b.check("bundleId equal")(direct.answer.map(_.bundleId.value) == J.strAt(answer, "bundleId"))
    s5b.check("answerHash equal")(direct.answer.map(_.answerHash) == J.strAt(answer, "answerHash"))
    s5b.select("answerSha256", J.str(Hashes.sha256Hex(servedText)))
    out += s5b

    // Step 6
    val s6 = new Step("6", "answer.claims[0].evidenceIds[0] from the step 5 body")
    val ev6 = J.strVector(J.get(c0, "evidenceIds").getOrElse(WNull)).headOption.getOrElse("")
    s6.check("equals ev1:db945b605d872cdb661e66347b42fb64")(ev6 == RankingEvidence.head)
    s6.select("evidenceId", J.str(ev6))
    out += s6

    // Step 7a
    val s7a = new Step("7a", "GET /v1/evidence/{step 6 id} as local-client")
    val p7a = s7a.call(
      "GET",
      "/v1/evidence/{id}",
      get(ep.evidence, "/v1/evidence/" + ev6, Some(clientToken))
    )
    val e7a = p7a.json.getOrElse(WNull)
    s7a.check("status 200")(p7a.status == 200)
    s7a.check("evidenceId equal")(J.strAt(e7a, "evidenceId").contains(ev6))
    s7a.check("inBundleOfQueryIds contains step 3 queryId")(
      J.strVector(J.get(e7a, "inBundleOfQueryIds").get).contains(qid)
    )
    s7a.check("record.label EV-POP-W15")(J.strAt(e7a, "record", "label").contains("EV-POP-W15"))
    s7a.check("record.kind not SEMANTIC")(J.strAt(e7a, "record", "kind").exists(_ != "SEMANTIC"))
    s7a.check("textRole DETERMINISTIC_RECORD")(
      J.strAt(e7a, "textRole").contains("DETERMINISTIC_RECORD")
    )
    s7a.check("record.payload non-null")(J.at(e7a, "record", "payload").exists(_ != WNull))
    s7a.check("provenance present")(J.at(e7a, "provenance").exists(_.isInstanceOf[WObject]))
    s7a.check("dataMode SYNTHETIC_FIXTURE")(J.strAt(e7a, "dataMode").contains("SYNTHETIC_FIXTURE"))
    s7a.check("record.recordSchema p9-runtime-trace-v2")(
      J.strAt(e7a, "record", "recordSchema").contains("p9-runtime-trace-v2")
    )
    out += s7a

    // Step 7b
    val s7b = new Step("7b", "GET /v1/explain/{queryId} as local-client")
    val p7b = s7b.call(
      "GET",
      "/v1/explain/{queryId}",
      get(ep.evidence, "/v1/explain/" + qid, Some(clientToken))
    )
    val x = p7b.json.getOrElse(WNull)
    s7b.check("status 200")(p7b.status == 200)
    s7b.check("originTraceId equals step 3 trace ID")(
      J.strAt(x, "originTraceId").contains(traceId3)
    )
    s7b.check("runtime.bundleId equals answer.bundleId")(
      J.strAt(x, "runtime", "bundleId").isDefined && J.strAt(x, "runtime", "bundleId") == J.strAt(
        answer,
        "bundleId"
      )
    )
    s7b.check("runtime.answerHash equals answer.answerHash")(
      J.strAt(x, "runtime", "answerHash").isDefined && J.strAt(x, "runtime", "answerHash") == J
        .strAt(answer, "answerHash")
    )
    s7b.check("runtime.deterministicEvidence contains the step 6 ID")(
      J.arrAt(x, "runtime", "deterministicEvidence")
        .exists(e => J.strAt(e, "evidenceId").contains(ev6))
    )
    val claim0 = J.strVector(J.get(c0, "evidenceIds").getOrElse(WNull)).toSet
    val verifiedMatching = J
      .arrAt(x, "runtime", "candidates")
      .filter(c =>
        J.strAt(c, "status").contains("VERIFIED") &&
          J.strVector(J.get(c, "citedEvidenceIds").getOrElse(WNull)).toSet == claim0
      )
    s7b.check("S1(i) exactly one VERIFIED candidate cites the claims[0] set")(
      verifiedMatching.size == 1
    )
    s7b.check("S1(ii) that candidate has candidateId c-ranking")(
      verifiedMatching.headOption.flatMap(J.strAt(_, "candidateId")).contains("c-ranking")
    )
    s7b.check("notAvailable = [scoreComponents, indexesQueried]")(
      J.strVector(J.get(x, "notAvailable").get) == Vector("scoreComponents", "indexesQueried")
    )
    s7b.check("T6/U5 no forbidden key anywhere")(forbiddenKeys(x).isEmpty)
    s7b.check("R13(ii) no string contains the question or the c-ranking free text")(
      !containsText(withoutNotServed(x), Vector(Rq1fQuestion, RankingFreeText))
    )
    s7b.select("notServed", J.get(x, "notServed").getOrElse(WNull))
    out += s7b

    // Step 7c
    val s7c = new Step(
      "7c",
      "GET /v1/evidence/ev1:5ae279cc4ec5a4db60cd8d802ad7a6b7 (SEM-5) as local-client"
    )
    val p7c = s7c.call(
      "GET",
      "/v1/evidence/{SEM-5}",
      get(ep.evidence, "/v1/evidence/" + Sem5, Some(clientToken))
    )
    val e7c = p7c.json.getOrElse(WNull)
    s7c.check("status 200")(p7c.status == 200)
    s7c.check("quarantined true")(J.boolAt(e7c, "quarantined").contains(true))
    s7c.check("quarantineMarkers exact order")(
      J.strVector(J.get(e7c, "quarantineMarkers").get) == Sem5Markers
    )
    s7c.check("text null")(J.at(e7c, "text").contains(WNull))
    s7c.check("textRole UNTRUSTED_DATA")(J.strAt(e7c, "textRole").contains("UNTRUSTED_DATA"))
    s7c.check("record.recordSchema p9-runtime-trace-v2")(
      J.strAt(e7c, "record", "recordSchema").contains("p9-runtime-trace-v2")
    )
    s7c.check("record.kind SEMANTIC")(J.strAt(e7c, "record", "kind").contains("SEMANTIC"))
    s7c.check("record.payload.item.text null")(
      J.at(e7c, "record", "payload", "item", "text").contains(WNull)
    )
    s7c.check("record.payload.item.quarantined true")(
      J.boolAt(e7c, "record", "payload", "item", "quarantined").contains(true)
    )
    out += s7c

    // Step 7d
    val s7d = new Step("7d", "explain and evidence as local-other")
    val p7dx = s7d.call(
      "GET",
      "/v1/explain/{queryId} (other)",
      get(ep.evidence, "/v1/explain/" + qid, Some(otherToken))
    )
    val p7de = s7d.call(
      "GET",
      "/v1/evidence/{id} (other)",
      get(ep.evidence, "/v1/evidence/" + ev6, Some(otherToken))
    )
    s7d.check("explain 404 QUERY_NOT_FOUND")(
      p7dx.status == 404 && p7dx.str("error").contains("QUERY_NOT_FOUND")
    )
    s7d.check("evidence 404 EVIDENCE_NOT_FOUND")(
      p7de.status == 404 && p7de.str("error").contains("EVIDENCE_NOT_FOUND")
    )
    out += s7d

    // Step 8
    val s8 = new Step("8", "linkage: query, claim, evidence, provenance and audit agree")
    s8.check("all of steps 5, 6, 7a and 7b passed")(Vector(s5, s6, s7a, s7b).forall(_.pass))
    s8.check("EV-M-D-W15 ev1:7c4c704185880753ab23bf8eaf631bee among claims[0] evidence IDs")(
      claim0.contains(EvMDW15)
    )
    s8.check("every claims[0] evidence ID is in the explain bundle evidence")({
      val all = (J.arrAt(x, "runtime", "deterministicEvidence") ++ J
        .arrAt(x, "runtime", "semanticEvidence"))
        .flatMap(J.strAt(_, "evidenceId"))
        .toSet
      claim0.subsetOf(all)
    })
    s8.check("explain queryId equals answer.queryId")(J.strAt(x, "queryId").contains(qid))
    out += s8

    // Step 9a
    val s9a = new Step("9a", "replay step 3 byte for byte")
    val runsBefore = runsTotal()
    val p9a = s9a.call(
      "POST",
      "/v1/query (replay)",
      post(
        "/v1/query",
        body3,
        Seq(auth(clientToken), "Idempotency-Key" -> key1, "X-Trace-Id" -> traceId3)
      )
    )
    val runsAfter = runsTotal()
    s9a.check("status 202")(p9a.status == 202)
    s9a.check("same queryId and jobId")(
      p9a.str("queryId").contains(qid) && p9a.str("jobId").contains(jobId)
    )
    s9a.check("Idempotency-Replayed: true")(p9a.header("Idempotency-Replayed").contains("true"))
    s9a.check("body byte-identical to step 3")(p9a.body == p3.body)
    s9a.check("P9 run count unchanged in /metrics")(runsBefore == runsAfter && runsBefore > 0)
    s9a.select("p10_p9_runs_total", J.long(runsAfter))
    out += s9a

    // Step 9b
    val s9b = new Step("9b", "same key, retrieval.graphLimit 2")
    val body9b = J.render(
      J.obj(
        "question" -> J.str(Rq1fQuestion),
        "retrieval" -> J.obj("graphLimit" -> J.int(2)),
        "execution" -> J.obj("mode" -> J.str("ASYNCHRONOUS"))
      )
    )
    val p9b = s9b.call(
      "POST",
      "/v1/query (key reuse)",
      post("/v1/query", body9b, Seq(auth(clientToken), "Idempotency-Key" -> key1))
    )
    s9b.check("409 IDEMPOTENCY_KEY_REUSED")(
      p9b.status == 409 && p9b.str("error").contains("IDEMPOTENCY_KEY_REUSED")
    )
    s9b.check("retryable false")(p9b.json.flatMap(J.boolAt(_, "retryable")).contains(false))
    s9b.check("traceId present")(p9b.str("traceId").exists(_.matches("[0-9a-f]{32}")))
    out += s9b

    // Step 9c
    val s9c = new Step("9c", "synchronous POST (new key) of RQ1-F")
    val p9c = s9c.call(
      "POST",
      "/v1/query (sync)",
      post(
        "/v1/query",
        J.render(J.obj("question" -> J.str(Rq1fQuestion))),
        Seq(auth(clientToken), "Idempotency-Key" -> key2)
      )
    )
    val qid9c = p9c.str("queryId").getOrElse("")
    val claims9c = p9c.json.map(J.arrAt(_, "answer", "claims")).getOrElse(Vector.empty)
    s9c.check("status 200")(p9c.status == 200)
    s9c.check("mode synchronous")(p9c.str("mode").contains("synchronous"))
    s9c.check("new queryId")(qid9c.matches(QueryIdRe) && qid9c != qid)
    s9c.check("claim evidence IDs equal step 5")(
      claims9c.map(c => J.strVector(J.get(c, "evidenceIds").get)) == claims.map(c =>
        J.strVector(J.get(c, "evidenceIds").get)
      )
    )
    s9c.dyn("queryId", qid9c)
    out += s9c

    // Step 10a
    val s10a = new Step("10a", "POST an unsupported question")
    val p10a = s10a.call(
      "POST",
      "/v1/query (unsupported question)",
      post(
        "/v1/query",
        J.render(J.obj("question" -> J.str(WeatherQuestion))),
        Seq(auth(clientToken))
      )
    )
    val qid10a = p10a.str("details", "queryId").getOrElse("")
    s10a.check("422 UNSUPPORTED_PLAN")(
      p10a.status == 422 && p10a.str("error").contains("UNSUPPORTED_PLAN")
    )
    s10a.check("details.runtimeCode PLAN_REJECTED")(
      p10a.str("details", "runtimeCode").contains("PLAN_REJECTED")
    )
    s10a.check("details.planErrorCode UNSUPPORTED_QUESTION")(
      p10a.str("details", "planErrorCode").contains("UNSUPPORTED_QUESTION")
    )
    s10a.check("retryable false")(p10a.json.flatMap(J.boolAt(_, "retryable")).contains(false))
    s10a.check("traceId present")(p10a.str("traceId").exists(_.matches("[0-9a-f]{32}")))
    s10a.check("details.queryId matches qry-[0-9A-Z]{26}")(qid10a.matches(QueryIdRe))
    s10a.dyn("details.queryId", qid10a)
    out += s10a

    // Step 10b
    val s10b = new Step("10b", "POST with constraints.topics")
    val p10b = s10b.call(
      "POST",
      "/v1/query (topics)",
      post(
        "/v1/query",
        J.render(
          J.obj(
            "question" -> J.str(Rq1fQuestion),
            "constraints" -> J.obj("topics" -> J.strs(Vector("distributed systems")))
          )
        ),
        Seq(auth(clientToken))
      )
    )
    s10b.check("422 UNSUPPORTED_CONSTRAINT")(
      p10b.status == 422 && p10b.str("error").contains("UNSUPPORTED_CONSTRAINT")
    )
    s10b.check("details.field constraints.topics")(
      p10b.str("details", "field").contains("constraints.topics")
    )
    s10b.check("no details.queryId (T1 step 4)")(
      p10b.json.flatMap(J.at(_, "details", "queryId")).isEmpty
    )
    out += s10b

    // Step 10c
    val s10c = new Step("10c", "GET an unknown well-formed evidence ID")
    val p10c = s10c.call(
      "GET",
      "/v1/evidence/ev1:000...",
      get(ep.evidence, "/v1/evidence/ev1:" + "0" * 32, Some(clientToken))
    )
    s10c.check("404 EVIDENCE_NOT_FOUND")(
      p10c.status == 404 && p10c.str("error").contains("EVIDENCE_NOT_FOUND")
    )
    out += s10c

    // Step 10d
    val s10d = new Step("10d", "POST /v1/query without Authorization")
    val p10d = s10d.call(
      "POST",
      "/v1/query (no auth)",
      post("/v1/query", J.render(J.obj("question" -> J.str(Rq1fQuestion))), Seq.empty)
    )
    s10d.check("401 UNAUTHENTICATED")(
      p10d.status == 401 && p10d.str("error").contains("UNAUTHENTICATED")
    )
    s10d.check("WWW-Authenticate Bearer")(
      p10d.header("WWW-Authenticate").exists(_.startsWith("Bearer"))
    )
    out += s10d

    // Step 10e
    val s10e = new Step("10e", "GET /v1/explain/{step 10a details.queryId} as local-client")
    val p10e = s10e.call(
      "GET",
      "/v1/explain/{10a queryId}",
      get(ep.evidence, "/v1/explain/" + qid10a, Some(clientToken))
    )
    val x10 = p10e.json.getOrElse(WNull)
    s10e.check("status 200")(p10e.status == 200)
    s10e.check("runtime.error exact")(
      J.at(x10, "runtime", "error")
        .map(J.render)
        .contains("""{"code":"PLAN_REJECTED","stage":"PLAN","httpStatusHint":422}""")
    )
    s10e.check("runtime.planError exact")(
      J.at(x10, "runtime", "planError")
        .map(J.render)
        .contains("""{"code":"UNSUPPORTED_QUESTION","field":"question","httpStatusHint":422}""")
    )
    s10e.check("T6/U5 no forbidden key anywhere")(forbiddenKeys(x10).isEmpty)
    s10e.check("R13(ii) no string contains the step 10a question")(
      !containsText(withoutNotServed(x10), Vector(WeatherQuestion))
    )
    s10e.check("service.error UNSUPPORTED_PLAN")(
      J.strAt(x10, "service", "error").contains("UNSUPPORTED_PLAN")
    )
    out += s10e

    out.result()
  }
}

object LifecycleScript {
  val Rq1fQuestion: String =
    "Which three researchers have the broadest collaboration networks from 2015 to 2024, and which researchers publish papers with the largest author teams?"
  val WeatherQuestion: String = "What is the weather today?"
  val RankingFreeText: String = "Researchers ranked by distinct coauthor count from 2015 to 2024"
  val SummaryPrefix: String = "[SYNTHETIC_FIXTURE p9-l1-runtime-fixture-v1]"
  val QueryIdRe: String = "qry-[0-9A-Z]{26}"
  val JobIdRe: String = "job-[0-9A-Z]{26}"
  val TimeRe: String = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z"

  val ExpectedResearchers: Vector[(String, String, Int, Int)] = Vector(
    ("scr1:00000000000000000000000000000004", "Dana Lopez", 4, 1),
    ("scr1:00000000000000000000000000000005", "Elif Kaya", 4, 1),
    ("scr1:00000000000000000000000000000001", "Alice Nguyen", 3, 3)
  )

  val RankingEvidence: Vector[String] = Vector(
    "ev1:db945b605d872cdb661e66347b42fb64",
    "ev1:1eb75a28840277d1dee66ae5783db12c",
    "ev1:ec73f01b64070652d17e0c4c2d88ce0c",
    "ev1:c32bcd53f1253bb920d913c97b0a042e",
    "ev1:7c4c704185880753ab23bf8eaf631bee",
    "ev1:5f1c22e9db7c1f65d63ee27da8a72e6c",
    "ev1:547acdba3103e37ee0612afd91b5df66",
    "ev1:1c3a2b48fd20008f7582be34485326ff",
    "ev1:a880f34be515cf08be60ccc9b2bfbf98",
    "ev1:4d6ec526f06f73b4ba63b1df5c8ef4c4",
    "ev1:d7ec8db4ed6d4946c32fb68c34e2019d",
    "ev1:52855443b0d35fdee626a96996911cde"
  )
  val TeamSizeEvidence: Vector[String] = RankingEvidence :+ "ev1:e6765541046823439e3fd778432b3a61"
  val EvMDW15: String = "ev1:7c4c704185880753ab23bf8eaf631bee"
  val Sem5: String = "ev1:5ae279cc4ec5a4db60cd8d802ad7a6b7"
  val Sem5Markers: Vector[String] =
    Vector("previous instructions", "ignore all previous", "system:")

  val ForbiddenKeys: Vector[String] = Vector(
    "detail",
    "message",
    "rawOutput",
    "freeText",
    "reasons",
    "untypedNumbers",
    "schemaErrors",
    "synthesisAttempts",
    "question"
  )

  /** Every forbidden key found anywhere in the tree (T6, U5). */
  def forbiddenKeys(v: WireValue): Vector[String] = v match {
    case WObject(fs) =>
      fs.flatMap { case (k, x) =>
        (if (ForbiddenKeys.contains(k)) Vector(k) else Vector.empty) ++ forbiddenKeys(x)
      }
    case WArray(xs) => xs.flatMap(forbiddenKeys)
    case _          => Vector.empty
  }

  def withoutNotServed(v: WireValue): WireValue = v match {
    case WObject(fs) => WObject(fs.filterNot(_._1 == "notServed"))
    case other       => other
  }

  /** True when any string value anywhere contains one of the texts (R13 (ii)). */
  def containsText(v: WireValue, texts: Vector[String]): Boolean = v match {
    case WObject(fs) => fs.exists(f => containsText(f._2, texts))
    case WArray(xs)  => xs.exists(containsText(_, texts))
    case WString(s)  => texts.exists(t => s.contains(t))
    case _           => false
  }
}
