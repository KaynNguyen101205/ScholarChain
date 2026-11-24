package scholarchain.servicesit

import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/** The full query-to-evidence lifecycle with fakes (record 000 §7, record 002 §12 as amended by
  * 006, 009, 011), ownership (R3), withholding (§8, S1, S4, T6, T7, U5, U6) and ambiguity (KL-5).
  */
final class LifecycleEvidenceIT extends AnyFunSuite with Matchers with BeforeAndAfterAll {
  private lazy val env = new Env("lifecycle")
  override def afterAll(): Unit = env.close()

  private val trace = "4bf92f3577b34da6a3ce929d0e0e4736"

  /** (queryId, jobId, result body) of one async RQ1-F run by local-client. */
  private lazy val run: (String, String, ujson.Value) = {
    val r = env.post(
      Bodies.async(Spec.RQ1F),
      headers = Seq("X-Trace-Id" -> trace, "Idempotency-Key" -> "it-lifecycle-k1")
    )
    require(r.status == 202, r.toString)
    val jid = r.json("jobId").str
    val st = env.pollJob(jid)
    require(st("state").str == "SUCCEEDED", st.toString)
    val res = env.get(env.q, "/v1/jobs/" + jid + "/result")
    require(res.status == 200, res.toString)
    (r.json("queryId").str, jid, res.json)
  }

  private def checkWithheld(body: ujson.Value, questionText: String): Unit = {
    val keys = Json.keys(body).map(_._2).toSet
    (keys intersect Spec.ForbiddenExplainKeys) shouldBe empty
    val texts = Json.strings(body, skipKeys = Set("notServed"))
    texts.filter(_.contains(questionText)) shouldBe empty
    texts.filter(_.contains(Spec.CRankingFreeText)) shouldBe empty
    val ns = Json.strArr(body("notServed"))
    ns shouldBe ns.distinct.sorted
    Json.strArr(body("notAvailable")) shouldBe Spec.NotAvailable
    val svc = body("service")
    svc("abandonedBySyncDeadline").boolOpt shouldBe defined
    svc("abandonedByJobDeadline").boolOpt shouldBe defined
    svc("idempotencyKeyPresent").boolOpt shouldBe defined
    svc("cacheHits").num shouldBe 0
    val rt = body("runtime")
    rt.obj.get("stages").toVector.flatMap(_.arr).foreach { s =>
      (s.obj.keySet.toSet -- Set("stage", "status", "latencyMillis")) shouldBe empty
    }
    rt.obj.get("candidates").toVector.flatMap(_.arr).foreach { c =>
      c.obj.get("atomOutcomes").toVector.flatMap(_.arr).foreach { a =>
        (a.obj.keySet.toSet -- Set("index", "type", "status")) shouldBe empty
      }
    }
  }

  test(
    "[A7-LIFECYCLE][002 §12 steps 3-8] query -> claim -> evidence -> provenance -> audit linkage"
  ) {
    val (qid, _, res) = run
    val answer = res("answer")
    val claim = answer("claims")(0)
    val evId = claim("evidenceIds")(0).str // taken from the body, not a constant (step 6)
    evId shouldBe Spec.FirstEvidence
    Json.strArr(claim("evidenceIds")) should contain(Spec.EvMDW15)

    // 7a (R2, S2, R10)
    val ev = env.get(env.e, "/v1/evidence/" + evId)
    withClue(ev) { ev.status shouldBe 200 }
    val ej = ev.json
    ej("evidenceId").str shouldBe evId
    Json.strArr(ej("inBundleOfQueryIds")) should contain(qid)
    ej("record")("label").str shouldBe "EV-POP-W15"
    ej("record")("kind").str should not be "SEMANTIC"
    ej("record")("recordSchema").str shouldBe "p9-runtime-trace-v2"
    Json.isNull(ej("record")("payload")) shouldBe false
    ej("textRole").str shouldBe "DETERMINISTIC_RECORD"
    Json.isNull(ej("provenance")) shouldBe false
    ej("dataMode").str shouldBe Spec.DataMode
    ej("fixture").str shouldBe Spec.Fixture

    // 7b (S1, S4, T6, U5, U6)
    val ex = env.get(env.e, "/v1/explain/" + qid)
    withClue(ex) { ex.status shouldBe 200 }
    val xj = ex.json
    xj("queryId").str shouldBe qid
    xj("originTraceId").str shouldBe trace
    xj("dataMode").str shouldBe Spec.DataMode
    xj("fixture").str shouldBe Spec.Fixture
    xj("service")("idempotencyKeyPresent").bool shouldBe true
    xj("service")("abandonedBySyncDeadline").bool shouldBe false
    xj("service")("abandonedByJobDeadline").bool shouldBe false
    val rt = xj("runtime")
    rt("bundleId").str shouldBe answer("bundleId").str
    rt("answerHash").str shouldBe answer("answerHash").str
    Json.strings(rt("deterministicEvidence")) should contain(evId)
    val verified12 = rt("candidates").arr.toVector.filter { c =>
      c("status").str == "VERIFIED" &&
      Json.strArr(c("citedEvidenceIds")).toSet == Spec.CRankingEvidence.toSet
    }
    verified12.size shouldBe 1
    verified12.head("candidateId").str shouldBe "c-ranking"
    rt("candidates").arr.toVector.zipWithIndex.foreach { case (c, i) =>
      c("candidateIndex").num.toInt shouldBe i
    }
    checkWithheld(xj, Spec.RQ1F)
  }

  test("[A7-LIFECYCLE][R10, S2, T4 step 7c] SEM-5 is served quarantined with exact markers") {
    run
    val r = env.get(env.e, "/v1/evidence/" + Spec.Sem5)
    withClue(r) { r.status shouldBe 200 }
    val j = r.json
    j("quarantined").bool shouldBe true
    Json.strArr(j("quarantineMarkers")) shouldBe Spec.Sem5Markers
    Json.isNull(j("text")) shouldBe true
    j("textRole").str shouldBe "UNTRUSTED_DATA"
    j("record")("recordSchema").str shouldBe "p9-runtime-trace-v2"
    j("record")("kind").str shouldBe "SEMANTIC"
    Json.isNull(j("record")("payload")("item")("text")) shouldBe true
    j("record")("payload")("item")("quarantined").bool shouldBe true
    val lower = Json.strings(j, Set("quarantineMarkers")).map(_.toLowerCase)
    lower.filter(s =>
      s.contains("ignore all previous") || s.contains("previous instructions")
    ) shouldBe
      empty
  }

  test(
    "[R3][006 R3, 011 T10 step 7d] local-other gets 404 on local-client's job, result, explain, evidence"
  ) {
    val (qid, jid, _) = run
    val other = Some(env.otherToken)
    val job = env.get(env.q, "/v1/jobs/" + jid, other)
    withClue(job) { job.status shouldBe 404 }
    job.error shouldBe "JOB_NOT_FOUND"
    val res = env.get(env.q, "/v1/jobs/" + jid + "/result", other)
    withClue(res) { res.status shouldBe 404 }
    res.error shouldBe "JOB_NOT_FOUND"
    val ex = env.get(env.e, "/v1/explain/" + qid, other)
    withClue(ex) { ex.status shouldBe 404 }
    ex.error shouldBe "QUERY_NOT_FOUND"
    Vector(Spec.FirstEvidence, Spec.Sem5, Spec.EvMDW15).foreach { id =>
      val ev = env.get(env.e, "/v1/evidence/" + id, other)
      withClue(id + " -> " + ev) {
        ev.status shouldBe 404
        ev.error shouldBe "EVIDENCE_NOT_FOUND"
      }
    }
    // A foreign 404 is answered exactly like an unknown ID (R3): same status, code and retryable.
    val unknown = env.get(env.q, "/v1/jobs/job-00000000000000000000000000", other)
    (unknown.status, unknown.error, unknown.json("retryable").bool) shouldBe
      ((job.status, job.error, job.json("retryable").bool))
  }

  test(
    "[R3][006 R3] after local-other runs its own query, inBundleOfQueryIds lists only its own IDs"
  ) {
    val (clientQid, _, _) = run
    val o = env.post(Bodies.q(Spec.RQ1F), token = Some(env.otherToken))
    withClue(o) { o.status shouldBe 200 }
    val otherQid = o.json("queryId").str
    val ev = env.get(env.e, "/v1/evidence/" + Spec.FirstEvidence, Some(env.otherToken))
    withClue(ev) { ev.status shouldBe 200 }
    val listed = Json.strArr(ev.json("inBundleOfQueryIds"))
    listed should contain(otherQid)
    listed should not contain clientQid
    val mine =
      Json.strArr(env.get(env.e, "/v1/evidence/" + Spec.FirstEvidence).json("inBundleOfQueryIds"))
    mine should contain(clientQid)
    mine should not contain otherQid
    mine shouldBe mine.sorted
    // and the client still cannot read local-other's explain
    env.get(env.e, "/v1/explain/" + otherQid).status shouldBe 404
  }

  test(
    "[WITHHOLD][002 §8, S8 10e, T6, U5] explain of an UNSUPPORTED_PLAN query: exact runtime error, nothing withheld leaks"
  ) {
    val r = env.post(Bodies.q(Spec.Weather))
    withClue(r) { r.status shouldBe 422 }
    r.error shouldBe "UNSUPPORTED_PLAN"
    r.detail("runtimeCode") shouldBe Some("PLAN_REJECTED")
    r.detail("planErrorCode") shouldBe Some("UNSUPPORTED_QUESTION")
    val qid = r.detail("queryId").getOrElse(fail("no details.queryId"))
    Spec.QueryIdRe.matches(qid) shouldBe true
    val ex = env.get(env.e, "/v1/explain/" + qid)
    withClue(ex) { ex.status shouldBe 200 }
    val rt = ex.json("runtime")
    ujson.write(rt("error"), sortKeys = true) shouldBe
      """{"code":"PLAN_REJECTED","httpStatusHint":422,"stage":"PLAN"}"""
    ujson.write(rt("planError"), sortKeys = true) shouldBe
      """{"code":"UNSUPPORTED_QUESTION","field":"question","httpStatusHint":422}"""
    ex.json("service")("error").str shouldBe "UNSUPPORTED_PLAN"
    checkWithheld(ex.json, Spec.Weather)
  }

  test(
    "[KL-5][002 §13, 005 fixture facts] AMB: 200 abstained AMBIGUOUS_IDENTITY, both Hana Sato IDs kept"
  ) {
    val r = env.post(Bodies.q(Spec.AMB))
    withClue(r) { r.status shouldBe 200 }
    val j = r.json
    j("answer")("abstained").bool shouldBe true
    j("abstentionReason").str shouldBe "AMBIGUOUS_IDENTITY"
    val summary = j("answer")("summary").str
    summary should include(Spec.HanaX)
    summary should include(Spec.HanaY)
    summary should startWith(Spec.SummaryPrefix)
    // abstention is not an error; its explain is served and withholds the question
    val ex = env.get(env.e, "/v1/explain/" + j("queryId").str)
    withClue(ex) { ex.status shouldBe 200 }
    ex.json("runtime")("abstained").bool shouldBe true
    ex.json("runtime")("abstentionReason").str shouldBe "AMBIGUOUS_IDENTITY"
    checkWithheld(ex.json, Spec.AMB)
  }

  test(
    "[KL-5][002 §9] graph lookups of both Hana Sato IDs return two distinct nodes, same displayName"
  ) {
    val a = env.get(env.g, "/v1/graph/nodes/" + Spec.HanaX)
    val b = env.get(env.g, "/v1/graph/nodes/" + Spec.HanaY)
    withClue(a.toString + " / " + b) {
      a.status shouldBe 200
      b.status shouldBe 200
    }
    a.json("nodeId").str shouldBe Spec.HanaX
    b.json("nodeId").str shouldBe Spec.HanaY
    a.json("properties")("displayName").str shouldBe "Hana Sato"
    b.json("properties")("displayName").str shouldBe "Hana Sato"
    a.json("properties")("institution").str should not be b.json("properties")("institution").str
    a.json("dataMode").str shouldBe Spec.DataMode
    // No name search exists: a name in the ID position is a malformed node ID.
    val byName = env.get(env.g, "/v1/graph/nodes/Hana%20Sato")
    withClue(byName) { byName.status shouldBe 400 }
    byName.error shouldBe "INVALID_NODE_ID"
  }
}
