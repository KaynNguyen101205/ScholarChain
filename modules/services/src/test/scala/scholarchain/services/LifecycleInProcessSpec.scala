package scholarchain.services

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.services.common.{IdGen, StartupRefusal}
import scholarchain.services.evidence.EvidenceApi
import scholarchain.services.lifecycle.{Endpoints, LifecycleScript, LocalLifecycleMain, Step}

/** §13 "Full query-to-evidence lifecycle with fakes": the record 002 §12 sequence in-process over
  * real loopback sockets with all three units (steps 2, 2b, 3-10e, 11), plus log redaction.
  */
final class LifecycleInProcessSpec extends AnyFunSuite with ServiceTestSupport {

  private def failures(steps: Vector[Step]): String =
    steps
      .filterNot(_.pass)
      .map(s => s.id + ": " + s.checkList.filterNot(_._2).map(_._1).mkString("; "))
      .mkString(" | ")

  test("record 002 §12 lifecycle over loopback with query-api, evidence-api and graph-api") {
    val dir = freshDir("lifecycle")
    val qLogs = new LogCapture
    val eLogs = new LogCapture
    val gLogs = new LogCapture
    val q = startQuery(queryConfig(dir), logs = qLogs)
    val e = startEvidence(dir, eLogs)
    val g = startGraph(logs = gLogs)
    val ports = Vector(q.port, e.port, g.port)
    try {
      val script = new LifecycleScript(
        Endpoints(q.baseUrl, e.baseUrl, g.baseUrl),
        clientToken,
        otherToken,
        "it-" + IdGen.base32x26()
      )
      val s2 = script.step2()
      assert(s2.pass, failures(Vector(s2)))

      // Step 2b: a second evidence-api over a missing record directory refuses before binding.
      val missing = dir.resolve("does-not-exist")
      val refusal = intercept[StartupRefusal] {
        EvidenceApi.startFromEnv(
          Map(
            "SCHOLARCHAIN_SERVICE_MODE" -> "fixture",
            "SCHOLARCHAIN_EVIDENCE_PORT" -> "0",
            "SCHOLARCHAIN_RECORD_DIR" -> missing.toString
          )
        )
      }
      assert(refusal.getMessage.contains("SCHOLARCHAIN_RECORD_DIR"))
      assert(!refusal.getMessage.contains(missing.toString))

      val steps = script.steps3to10e()
      assert(
        steps.map(_.id) == Vector(
          "3",
          "4",
          "5",
          "5b",
          "6",
          "7a",
          "7b",
          "7c",
          "7d",
          "8",
          "9a",
          "9b",
          "9c",
          "10a",
          "10b",
          "10c",
          "10d",
          "10e"
        )
      )
      assert(steps.forall(_.pass), failures(steps))
    } finally {
      q.stop()
      e.stop()
      g.stop()
    }
    // Step 11: the ports are free after the units stop.
    Thread.sleep(200)
    assert(ports.forall(LocalLifecycleMain.portFree), ports.toString)
    // Log redaction: no token, no Authorization value, no question text.
    val all = (qLogs.all ++ eLogs.all ++ gLogs.all).mkString("\n")
    assert(!all.contains(clientToken) && !all.contains(otherToken))
    assert(!all.contains("Bearer"))
    assert(
      !all.contains(LifecycleScript.Rq1fQuestion) && !all.contains(LifecycleScript.WeatherQuestion)
    )
    assert(qLogs.all.exists(_.contains("\"questionSha256Prefix\"")))
  }
}
