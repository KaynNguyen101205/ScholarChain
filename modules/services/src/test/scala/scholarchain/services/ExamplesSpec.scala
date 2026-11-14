package scholarchain.services

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.WireValue
import scholarchain.domain.WireValue.*
import scholarchain.services.common.J
import scholarchain.services.query.QueryRequest

/** R17 canonical examples under src/test/resources/p10-examples/, compared structurally with live
  * in-process responses (S12, T7, T8, U3, V2).
  */
final class ExamplesSpec extends AnyFunSuite with ServiceTestSupport {

  private def example(name: String): WireValue = J.parse(Examples.resource(name)).get

  test("R17: all ten example files exist, parse, and hold no placeholder") {
    assert(Examples.files.size == 10)
    Examples.files.foreach { f =>
      val text = Examples.resource(f)
      assert(J.parse(text).isDefined, f)
      assert(!Examples.hasPlaceholder(text), f)
      assert(f == "query-request.json" || text.contains("\"SYNTHETIC_FIXTURE\""), f)
    }
  }

  test("R17: the request example decodes through the real validator, with no unsupported field") {
    val text = Examples.resource("query-request.json")
    val v = QueryRequest.validate(text)
    assert(v.isRight, v)
    val q = v.toOption.get
    assert(q.firstUnsupported.isEmpty && !q.asynchronous && q.graphLimit.contains(3))
    assert(q.fingerprint == QueryRequest.validate(Examples.request).toOption.get.fingerprint)
  }

  test("R17: every response example matches a live in-process response structurally") {
    val dir = freshDir("examples")
    val q = startQuery(queryConfig(dir))
    val e = startEvidence(dir)
    val g = startGraph()
    try {
      def same(name: String, live: String, own: Option[String]): Unit = {
        val diffs = Examples.compare(example(name), J.parse(live).get, own)
        assert(diffs.isEmpty, name + ": " + diffs.mkString("; "))
      }
      val sync = post(q, Examples.resource("query-request.json"), bearer(clientToken))
      assert(sync.status == 200)
      same("query-response-sync.json", sync.body, sync.str("queryId"))
      val acc = post(q, Examples.asyncBody, bearer(clientToken))
      assert(acc.status == 202)
      same("job-accepted.json", acc.body, acc.str("queryId"))
      val jobId = acc.str("jobId").get
      assert(
        awaitTrue(
          get(q, "/v1/jobs/" + jobId, bearer(clientToken)).str("state").contains("SUCCEEDED")
        )
      )
      same(
        "job-status.json",
        get(q, "/v1/jobs/" + jobId, bearer(clientToken)).body,
        acc.str("queryId")
      )
      val error = post(q, Examples.weather, bearer(clientToken))
      assert(error.status == 422)
      same("error.json", error.body, None)
      val ev = get(e, "/v1/evidence/" + Examples.evidenceId, bearer(clientToken))
      assert(ev.status == 200)
      same("evidence.json", ev.body, None)
      val x = get(e, "/v1/explain/" + sync.str("queryId").get, bearer(clientToken))
      assert(x.status == 200)
      same("explain.json", x.body, sync.str("queryId"))
      same("graph-node.json", get(g, Examples.nodePath, bearer(clientToken)).body, None)
      same("graph-neighbors.json", get(g, Examples.neighborsPath, bearer(clientToken)).body, None)
      same("ready.json", get(q, "/readyz").body, None)
    } finally { q.stop(); e.stop(); g.stop() }
  }

  test("R17: a drifted example fails the structural compare") {
    val base = example("job-status.json")
    val own = J.strAt(base, "queryId")
    assert(Examples.compare(base, base, own).isEmpty)
    def edit(v: WireValue, key: String, to: WireValue): WireValue = v match {
      case WObject(fs) => WObject(fs.map { case (k, x) => if (k == key) k -> to else k -> x })
      case other       => other
    }
    def drop(v: WireValue, key: String): WireValue = v match {
      case WObject(fs) => WObject(fs.filterNot(_._1 == key))
      case other       => other
    }
    assert(
      Examples.compare(edit(base, "stage", J.str("PERSIST")), base, own).nonEmpty
    ) // static value
    assert(Examples.compare(drop(base, "lastRuntimeStage"), base, own).nonEmpty) // key set
    assert(Examples.compare(edit(base, "attempts", J.str("1")), base, own).nonEmpty) // JSON type
    assert(
      Examples.compare(edit(base, "createdAt", J.str("yesterday")), base, own).nonEmpty
    ) // pattern
    assert(
      Examples.compare(base, edit(base, "jobId", J.str("job-123")), own).nonEmpty
    ) // live pattern
    assert(Examples.compare(base, base, Some("qry-" + "Z" * 26)).nonEmpty) // V2 own query ID
    val ev = example("evidence.json")
    // A dynamic array path: its length is not compared, its elements are.
    assert(
      Examples
        .compare(ev, edit(ev, "inBundleOfQueryIds", J.strs(Vector("qry-" + "A" * 26))), None)
        .isEmpty
    )
    assert(
      Examples
        .compare(ev, edit(ev, "inBundleOfQueryIds", J.strs(Vector("not-a-query"))), None)
        .nonEmpty
    )
    // A normal array path is compared element-wise with equal length (S12).
    assert(Examples.compare(ev, edit(ev, "quarantineMarkers", J.strs(Vector("x"))), None).nonEmpty)
    val x = example("explain.json")
    assert(
      Examples
        .compare(x, edit(x, "notServed", J.strs(Vector("anything"))), J.strAt(x, "queryId"))
        .nonEmpty
    )
  }
}
