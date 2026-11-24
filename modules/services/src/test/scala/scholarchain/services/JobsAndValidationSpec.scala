package scholarchain.services

import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.WireValue
import scholarchain.domain.WireValue.*
import scholarchain.services.common.J
import scholarchain.services.lifecycle.Probe
import scholarchain.services.query.FixtureRuntimeFactory

/** §13 asynchronous path, invalid JSON, unsupported constraints, bounds (§6.1, §6.2), evidence
  * options (§5.2) and researcher ambiguity.
  */
final class JobsAndValidationSpec extends AnyFunSuite with ServiceTestSupport {

  private def err(p: Probe): Option[String] = p.str("error")
  private def field(p: Probe): Option[String] = p.str("details", "field")
  private val asyncBody =
    TestData.body(TestData.Rq1f, "execution" -> J.obj("mode" -> J.str("ASYNCHRONOUS")))

  test(
    "asynchronous path: QUEUED -> RUNNING -> SUCCEEDED under a controllable gate, ordered timestamps"
  ) {
    val dir = freshDir("async")
    val gated = new GatedFactory(new FixtureRuntimeFactory(fixture))
    withUnit(startQuery(queryConfig(dir).copy(workers = 1), factory = gated)) { q =>
      val a = post(q, asyncBody, bearer(clientToken))
      assert(a.status == 202 && a.str("status").contains("QUEUED"))
      assert(a.header("Location") == a.str("statusUrl"))
      assert(gated.entered.tryAcquire(10, TimeUnit.SECONDS))
      val jobA = a.str("jobId").get
      def job(id: String): WireValue = get(q, "/v1/jobs/" + id, bearer(clientToken)).json.get
      val running = job(jobA)
      assert(
        J.strAt(running, "state").contains("RUNNING") && J
          .strAt(running, "stage")
          .contains("RUNTIME")
      )
      assert(
        J.strAt(running, "startedAt").isDefined && J.at(running, "lastRuntimeStage").contains(WNull)
      )
      assert(
        J.at(running, "resultUrl").contains(WNull) && J.at(running, "completedAt").contains(WNull)
      )
      val early = get(q, "/v1/jobs/" + jobA + "/result", bearer(clientToken))
      assert(early.status == 409 && err(early).contains("JOB_NOT_COMPLETE"))
      assert(
        early.header("Retry-After").contains("1") && early.json
          .flatMap(J.boolAt(_, "retryable"))
          .contains(true)
      )
      val b = post(q, asyncBody, bearer(clientToken))
      val jobB = b.str("jobId").get
      val queued = job(jobB)
      assert(
        J.strAt(queued, "state").contains("QUEUED") && J.strAt(queued, "stage").contains("QUEUED")
      )
      assert(J.at(queued, "startedAt").contains(WNull) && J.intAt(queued, "attempts").contains(0))
      gated.gate.countDown()
      Vector(jobA -> running, jobB -> queued).foreach { case (id, before) =>
        assert(awaitTrue(J.strAt(job(id), "state").contains("SUCCEEDED")))
        val done = job(id)
        val c = J.strAt(done, "createdAt").get
        val s = J.strAt(done, "startedAt").get
        val f = J.strAt(done, "completedAt").get
        val u = J.strAt(done, "updatedAt").get
        assert(c <= s && s <= f && f <= u && J.strAt(before, "updatedAt").get <= u)
        assert(
          J.strAt(done, "stage").contains("DONE") && J
            .strAt(done, "lastRuntimeStage")
            .contains("VERIFICATION")
        )
        assert(J.strAt(done, "resultUrl").contains("/v1/jobs/" + id + "/result"))
        val r = get(q, "/v1/jobs/" + id + "/result", bearer(clientToken))
        assert(
          r.status == 200 && r.str("mode").contains("asynchronous") && r.str("jobId").contains(id)
        )
      }
    }
  }

  test(
    "invalid JSON: truncated, wrong types, missing question give 400 INVALID_REQUEST with the field"
  ) {
    val dir = freshDir("invalid")
    val counting = new CountingFactory(new FixtureRuntimeFactory(fixture))
    withUnit(startQuery(queryConfig(dir), factory = counting)) { q =>
      val q1 = J.render(J.str(TestData.Rq1f))
      val cases = Vector(
        "{\"question\": " -> "$",
        "{\"question\": \"a\"} trailing" -> "$",
        "[]" -> "$",
        "\"just a string\"" -> "$",
        "{}" -> "question",
        "{\"question\": null}" -> "question",
        "{\"question\": 5}" -> "question",
        "{\"question\": " + q1 + ", \"question\": " + q1 + "}" -> "$",
        "{\"question\": " + q1 + ", \"constraints\": 5}" -> "constraints",
        "{\"question\": " + q1 + ", \"constraints\": {\"yearFrom\": \"2015\"}}" -> "constraints.yearFrom",
        "{\"question\": " + q1 + ", \"constraints\": {\"yearFrom\": 2015.0}}" -> "constraints.yearFrom",
        "{\"question\": " + q1 + ", \"constraints\": {\"yearTo\": 2147483648}}" -> "constraints.yearTo",
        "{\"question\": " + q1 + ", \"output\": {\"includeEvidence\": \"yes\"}}" -> "output.includeEvidence",
        "{\"question\": " + q1 + ", \"execution\": {\"mode\": \"FAST\"}}" -> "execution.mode",
        "{\"question\": " + q1 + ", \"analysis\": {\"operations\": [1]}}" -> "analysis.operations",
        "{\"question\": " + q1 + ", \"retrieval\": {\"templateIds\": \"tpl\"}}" -> "retrieval.templateIds"
      )
      cases.foreach { case (body, f) =>
        val p = post(q, body, bearer(clientToken))
        assert(p.status == 400 && err(p).contains("INVALID_REQUEST"), body)
        assert(field(p).contains(f), body + " -> " + field(p))
        assert(p.json.flatMap(J.at(_, "details", "queryId")).isEmpty)
      }
      val unknownTop =
        post(q, TestData.body(TestData.Rq1f, "extra" -> J.int(1)), bearer(clientToken))
      assert(
        unknownTop.status == 400 && err(unknownTop).contains("UNKNOWN_FIELD") && field(unknownTop)
          .contains("extra")
      )
      val unknownDeep = post(
        q,
        TestData.body(TestData.Rq1f, "output" -> J.obj("format" -> J.str("pdf"))),
        bearer(clientToken)
      )
      assert(
        unknownDeep.status == 400 && err(unknownDeep).contains("UNKNOWN_FIELD") && field(
          unknownDeep
        ).contains("output.format")
      )
      val invalidUtf8 = postBytes(
        q,
        Array[Byte]('{', '"', 'q', '"', ':', '"', 0xff.toByte, '"', '}'),
        jsonCt,
        bearer(clientToken)
      )
      assert(invalidUtf8.status == 400 && err(invalidUtf8).contains("INVALID_REQUEST"))
      assert(counting.runs.get == 0)
      // R8: blank or over-long questions are P9's decision (422 INVALID_PARAMETER on question).
      Vector("   ", "x" * 501).foreach { qtext =>
        val p = post(q, TestData.body(qtext), bearer(clientToken))
        assert(p.status == 422 && err(p).contains("UNSUPPORTED_PLAN"))
        assert(
          p.str("details", "planErrorCode").contains("INVALID_PARAMETER") && p
            .str("details", "planErrorField")
            .contains("question")
        )
      }
    }
  }

  test(
    "§6.1: every known-but-unsupported field gives 422 UNSUPPORTED_CONSTRAINT; the assignment example body too"
  ) {
    val dir = freshDir("unsupported")
    val counting = new CountingFactory(new FixtureRuntimeFactory(fixture))
    withUnit(startQuery(queryConfig(dir), factory = counting)) { q =>
      val cases: Vector[((String, WireValue), String)] = Vector(
        ("constraints" -> J.obj(
          "topics" -> J.strs(Vector("distributed systems"))
        )) -> "constraints.topics",
        ("constraints" -> J.obj(
          "institutions" -> J.strs(Vector("Institution X"))
        )) -> "constraints.institutions",
        ("constraints" -> J.obj("venues" -> J.strs(Vector("SOSP")))) -> "constraints.venues",
        ("analysis" -> J.obj(
          "rankingMetric" -> J.str("DISTINCT_COAUTHOR_COUNT")
        )) -> "analysis.rankingMetric",
        ("analysis" -> J.obj("includeTeamSize" -> J.bool(true))) -> "analysis.includeTeamSize",
        ("analysis" -> J.obj(
          "includeBridgeMetrics" -> J.bool(false)
        )) -> "analysis.includeBridgeMetrics",
        ("analysis" -> J.obj(
          "includeCommunities" -> J.bool(true)
        )) -> "analysis.includeCommunities",
        ("analysis" -> J.obj("includePaths" -> J.bool(true))) -> "analysis.includePaths",
        ("output" -> J.obj("includeUncertainty" -> J.bool(false))) -> "output.includeUncertainty"
      )
      cases.foreach { case (extra, f) =>
        val p = post(q, TestData.body(TestData.Rq1f, extra), bearer(clientToken))
        assert(p.status == 422 && err(p).contains("UNSUPPORTED_CONSTRAINT"), f)
        assert(field(p).contains(f) && p.json.flatMap(J.boolAt(_, "retryable")).contains(false), f)
        assert(p.json.flatMap(J.at(_, "details", "queryId")).isEmpty, f)
      }
      // Empty lists are treated as absent and do not reject.
      val empty = post(
        q,
        TestData.body(TestData.Rq1f, "constraints" -> J.obj("topics" -> J.strs(Vector.empty))),
        bearer(clientToken)
      )
      assert(empty.status == 200)
      // The assignment's full example request body (course README lines 2397-2423), verbatim.
      val assignment =
        """{"question": "Which researchers have the most distinct coauthors in distributed systems since 2015, which of them participated in the largest author teams, and which are the strongest bridges between collaboration communities?",
          | "constraints": {"yearFrom": 2015, "yearTo": 2026, "topics": ["distributed systems"], "institutions": [], "venues": []},
          | "analysis": {"rankingMetric": "DISTINCT_COAUTHOR_COUNT", "includeTeamSize": true, "includeBridgeMetrics": true, "includeCommunities": true, "includePaths": true},
          | "retrieval": {"graphLimit": 100, "vectorLimit": 30, "maxPathDepth": 6},
          | "output": {"includeEvidence": true, "includeScores": true, "includeUncertainty": true}}""".stripMargin
      val a = post(q, assignment, bearer(clientToken), "Idempotency-Key" -> "assignment-1")
      assert(
        a.status == 422 && err(a).contains("UNSUPPORTED_CONSTRAINT") && field(a).contains(
          "constraints.topics"
        )
      )
      // A stored outcome (R7(a)): the replay is byte-identical.
      val r = post(q, assignment, bearer(clientToken), "Idempotency-Key" -> "assignment-1")
      assert(
        r.status == 422 && r.body == a.body && r.header("Idempotency-Replayed").contains("true")
      )
      assert(counting.runs.get == 1)
    }
  }

  test(
    "bounds: 413, 415, nesting, array and string bounds, and the response bound (500, never truncated)"
  ) {
    val dir = freshDir("bounds")
    withUnit(startQuery(queryConfig(dir))) { q =>
      val big = TestData.body("x" * 16400)
      val p413 = post(q, big, bearer(clientToken))
      assert(p413.status == 413 && err(p413).contains("PAYLOAD_TOO_LARGE"))
      val exact = TestData.body("y" * 100).getBytes(StandardCharsets.UTF_8)
      assert(postBytes(q, exact, jsonCt, bearer(clientToken)).status != 413)
      val p415 =
        HttpProbeTest.post(q, TestData.body(TestData.Rq1f), "text/plain", bearer(clientToken))
      assert(p415.status == 415 && err(p415).contains("UNSUPPORTED_MEDIA_TYPE"))
      val noCt = postBytes(
        q,
        TestData.body(TestData.Rq1f).getBytes(StandardCharsets.UTF_8),
        bearer(clientToken)
      )
      assert(noCt.status == 415)
      val charsetOk = HttpProbeTest.post(
        q,
        TestData.body("What is the weather today?"),
        "application/json; charset=UTF-8",
        bearer(clientToken)
      )
      assert(charsetOk.status == 422)
      val latin = HttpProbeTest.post(
        q,
        TestData.body(TestData.Rq1f),
        "application/json; charset=latin1",
        bearer(clientToken)
      )
      assert(latin.status == 415)
      val deep = "{\"question\":\"x\",\"constraints\":{\"topics\":[[[[[[[[\"a\"]]]]]]]]}}"
      val pDeep = post(q, deep, bearer(clientToken))
      assert(
        pDeep.status == 400 && err(pDeep).contains("INVALID_REQUEST") && field(pDeep).contains("$")
      )
      val seventeen = TestData.body(
        TestData.Rq1f,
        "constraints" -> J.obj("topics" -> J.strs((1 to 17).map("t" + _)))
      )
      val pArr = post(q, seventeen, bearer(clientToken))
      assert(pArr.status == 400 && field(pArr).contains("constraints.topics"))
      val sixteen = TestData.body(
        TestData.Rq1f,
        "constraints" -> J.obj("topics" -> J.strs((1 to 16).map("t" + _)))
      )
      assert(post(q, sixteen, bearer(clientToken)).status == 422)
      val longStr =
        TestData.body(TestData.Rq1f, "analysis" -> J.obj("operations" -> J.strs(Vector("x" * 129))))
      assert(field(post(q, longStr, bearer(clientToken))).contains("analysis.operations"))
      val emptyStr =
        TestData.body(TestData.Rq1f, "retrieval" -> J.obj("templateIds" -> J.strs(Vector(""))))
      assert(field(post(q, emptyStr, bearer(clientToken))).contains("retrieval.templateIds"))
    }
    // §6.2: a response over SCHOLARCHAIN_MAX_RESPONSE_BYTES is 500 and never sent truncated.
    val dir2 = freshDir("respbound")
    val cfg = queryConfig(dir2).copy(common = common("query-api").copy(maxResponseBytes = 2000))
    withUnit(startQuery(cfg)) { q =>
      val p =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "rb-1")
      assert(p.status == 500 && err(p).contains("INTERNAL_ERROR"))
      assert(p.json.isDefined && !p.body.contains("answer"))
      assert(p.str("details", "queryId").exists(_.matches("qry-[0-9A-Z]{26}")))
      val replay =
        post(q, TestData.body(TestData.Rq1f), bearer(clientToken), "Idempotency-Key" -> "rb-1")
      assert(replay.status == 500 && replay.body == p.body)
      val a = post(q, asyncBody, bearer(clientToken))
      val jobId = a.str("jobId").get
      assert(
        awaitTrue(get(q, "/v1/jobs/" + jobId, bearer(clientToken)).str("state").contains("FAILED"))
      )
      val st = get(q, "/v1/jobs/" + jobId, bearer(clientToken))
      assert(st.str("error", "error").contains("INTERNAL_ERROR"))
      assert(
        get(q, "/v1/jobs/" + jobId + "/result", bearer(clientToken))
          .str("error")
          .contains("JOB_FAILED")
      )
    }
  }

  test(
    "§5.2: includeEvidence embeds bounded items; includeScores=false omits score; quarantined text is null"
  ) {
    val dir = freshDir("evopts")
    withUnit(startQuery(queryConfig(dir))) { q =>
      val plain = post(q, TestData.body(TestData.Rq1f), bearer(clientToken))
      assert(plain.status == 200 && plain.json.flatMap(J.get(_, "evidence")).isEmpty)
      val withEv = post(
        q,
        TestData.body(TestData.Rq1f, "output" -> J.obj("includeEvidence" -> J.bool(true))),
        bearer(clientToken)
      )
      val items = J.arrAt(withEv.json.get, "evidence")
      assert(items.nonEmpty && items.forall(i => J.get(i, "score").isDefined))
      // Every claim evidence ID is embedded (the bundle holds every cited item).
      val claimIds = J
        .arrAt(withEv.json.get, "answer", "claims")
        .flatMap(c => J.strVector(J.get(c, "evidenceIds").get))
        .toSet
      assert(claimIds.nonEmpty && claimIds.subsetOf(items.flatMap(J.strAt(_, "evidenceId")).toSet))
      val sem5 = items
        .find(i => J.strAt(i, "evidenceId").contains("ev1:5ae279cc4ec5a4db60cd8d802ad7a6b7"))
        .get
      assert(J.boolAt(sem5, "quarantined").contains(true) && J.at(sem5, "text").contains(WNull))
      assert(J.strAt(sem5, "textRole").contains("UNTRUSTED_DATA"))
      val other = items.filter(i =>
        J.strAt(i, "textRole").contains("UNTRUSTED_DATA") && !J
          .boolAt(i, "quarantined")
          .contains(true)
      )
      assert(other.nonEmpty && other.forall(i => J.strAt(i, "text").exists(_.length <= 2000)))
      val noScores = post(
        q,
        TestData.body(
          TestData.Rq1f,
          "output" -> J.obj("includeEvidence" -> J.bool(true), "includeScores" -> J.bool(false))
        ),
        bearer(clientToken)
      )
      val items2 = J.arrAt(noScores.json.get, "evidence")
      assert(items2.size == items.size && items2.forall(i => J.get(i, "score").isEmpty))
      // The answer itself is unchanged by the output options (no service rewrite).
      def norm(p: Probe) = J
        .render(J.get(p.json.get, "answer").get)
        .replace(p.str("queryId").get, "Q")
        .replace(p.str("answer", "bundleId").get, "B")
        .replace(p.str("answer", "answerHash").get, "H")
      assert(norm(plain) == norm(withEv) && norm(withEv) == norm(noScores))
    }
  }

  test(
    "researcher ambiguity: AMB gives 200 abstained AMBIGUOUS_IDENTITY and keeps both Hana Sato IDs"
  ) {
    val dir = freshDir("amb")
    withUnit(startQuery(queryConfig(dir))) { q =>
      val amb =
        "How connected are Hana Sato and Alice Nguyen through their coauthors from 2015 to 2024?"
      val p = post(q, TestData.body(amb), bearer(clientToken))
      assert(p.status == 200, p.body)
      assert(p.json.flatMap(J.boolAt(_, "answer", "abstained")).contains(true))
      assert(p.str("abstentionReason").contains("AMBIGUOUS_IDENTITY"))
      val summary = p.str("answer", "summary").get
      assert(
        summary.contains("scr1:00000000000000000000000000000008") && summary.contains(
          "scr1:00000000000000000000000000000009"
        )
      )
      assert(
        J.arrAt(p.json.get, "answer", "claims").isEmpty && J
          .arrAt(p.json.get, "answer", "researchers")
          .isEmpty
      )
    }
    withUnit(startGraph()) { g =>
      val h1 = get(g, "/v1/graph/nodes/scr1:00000000000000000000000000000008", bearer(clientToken))
      val h2 = get(g, "/v1/graph/nodes/scr1:00000000000000000000000000000009", bearer(clientToken))
      assert(
        h1.str("properties", "displayName").contains("Hana Sato") && h2
          .str("properties", "displayName")
          .contains("Hana Sato")
      )
      assert(h1.str("properties", "institution") != h2.str("properties", "institution"))
    }
  }
}

/** A POST with an explicit Content-Type. */
object HttpProbeTest {
  def post(
      u: scholarchain.services.common.RunningUnit,
      body: String,
      ct: String,
      headers: (String, String)*
  ): Probe =
    scholarchain.services.lifecycle.HttpProbe.send(
      "POST",
      u.baseUrl + "/v1/query",
      ("Content-Type" -> ct) +: headers,
      Some(body)
    )
}
