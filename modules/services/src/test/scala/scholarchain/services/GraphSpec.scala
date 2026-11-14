package scholarchain.services

import java.nio.charset.StandardCharsets
import java.util.Base64

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.WireValue
import scholarchain.services.common.J
import scholarchain.services.graph.FixtureGraphExplorationSource
import scholarchain.services.lifecycle.Probe

/** §9 with R11, R12: pagination, cursor misuse, parameter rules, edge types, directions and the
  * expansion bound.
  */
final class GraphSpec extends AnyFunSuite with ServiceTestSupport {

  private val Alice = "scr1:00000000000000000000000000000001"
  private def nb(params: String): String = "/v1/graph/nodes/" + Alice + "/neighbors" + params
  private def items(p: Probe): Vector[WireValue] = J.arrAt(p.json.get, "items")
  private def ids(p: Probe): Vector[String] = items(p).flatMap(J.strAt(_, "neighborId"))
  private def err(p: Probe): Option[String] = p.str("error")

  test(
    "pagination is stable, complete, and equal to one large page; each neighbour once at its smallest hop"
  ) {
    withUnit(startGraph()) { g =>
      val base = "?depth=3&edgeTypes=COAUTHORED_WITH,AUTHORED"
      val all = get(g, nb(base + "&limit=200"), bearer(clientToken))
      assert(all.status == 200 && all.json.flatMap(J.at(_, "nextCursor")).contains(J.nul))
      val full = items(all)
      assert(full.nonEmpty && ids(all).distinct == ids(all) && !ids(all).contains(Alice))
      def keys(v: Vector[WireValue]) = v.map(i =>
        (J.intAt(i, "hop").get, J.strAt(i, "edgeType").get, J.strAt(i, "neighborId").get)
      )
      assert(keys(full) == keys(full).sorted)
      def pageThrough(): Vector[WireValue] = {
        var out = Vector.empty[WireValue]
        var cursor: Option[String] = None
        var pages = 0
        var done = false
        while (!done && pages < 100) {
          val p = get(
            g,
            nb(base + "&limit=2" + cursor.fold("")(c => "&cursor=" + c)),
            bearer(clientToken)
          )
          assert(p.status == 200, p.body)
          assert(items(p).size <= 2)
          out = out ++ items(p)
          cursor = p.str("nextCursor")
          done = cursor.isEmpty
          pages += 1
        }
        out
      }
      val paged = pageThrough()
      assert(paged.map(J.render) == full.map(J.render))
      assert(pageThrough().map(J.render) == paged.map(J.render))
      // Hop 1 holds Alice's coauthors and authored in-window works; deeper items have a via node.
      assert(
        items(all)
          .filter(i => J.intAt(i, "hop").contains(1))
          .forall(i => J.strAt(i, "viaNodeId").contains(Alice))
      )
      assert(
        items(all)
          .filter(i => J.strAt(i, "edgeType").contains("COAUTHORED_WITH"))
          .forall(i => J.get(i, "jointPublicationCount").isDefined)
      )
      assert(
        items(all)
          .filter(i => J.strAt(i, "edgeType").contains("AUTHORED"))
          .forall(i => J.get(i, "jointPublicationCount").isEmpty)
      )
      assert(
        !ids(all).contains("scw1:00000000000000000000000000000f09")
      ) // W9 (2012) is outside the window
    }
  }

  test("cursor misuse gives 400 INVALID_CURSOR") {
    withUnit(startGraph()) { g =>
      val first = get(g, nb("?depth=2&limit=2"), bearer(clientToken))
      val c = first.str("nextCursor").get
      def bad(params: String): Unit = {
        val p = get(g, nb(params), bearer(clientToken))
        assert(p.status == 400 && err(p).contains("INVALID_CURSOR"), params + " " + p.body)
      }
      bad("?depth=2&limit=3&cursor=" + c)
      bad("?depth=3&limit=2&cursor=" + c)
      bad("?depth=2&limit=2&direction=out&cursor=" + c)
      bad("?depth=2&limit=2&edgeTypes=COAUTHORED_WITH,AUTHORED&cursor=" + c)
      bad("?depth=2&limit=2&cursor=%21%21%21")
      bad("?depth=2&limit=2&cursor=" + c + "%3D")
      val enc = Base64.getUrlEncoder.withoutPadding
      def b64(s: String) = enc.encodeToString(s.getBytes(StandardCharsets.UTF_8))
      val decoded = new String(Base64.getUrlDecoder.decode(c), StandardCharsets.UTF_8)
      bad("?depth=2&limit=2&cursor=" + b64("not json"))
      bad("?depth=2&limit=2&cursor=" + b64(decoded.replace("\"v\":1", "\"v\":2")))
      bad(
        "?depth=2&limit=2&cursor=" + b64(
          decoded.replace(
            "run-0000000000000000000000000000a901",
            "run-0000000000000000000000000000a900"
          )
        )
      )
      bad(
        "?depth=2&limit=2&cursor=" + b64(decoded.replaceAll("\"after\":\\[1,", "\"after\":[\"1\","))
      )
      // A well-formed cursor of the same request resumes.
      assert(get(g, nb("?depth=2&limit=2&cursor=" + c), bearer(clientToken)).status == 200)
    }
  }

  test(
    "parameter rules (R11): 400 by type or name, 422 by bound, unsupported edge types, unknown parameters"
  ) {
    withUnit(startGraph()) { g =>
      def check(params: String, status: Int, code: String, f: Option[String] = None): Unit = {
        val p = get(g, nb(params), bearer(clientToken))
        assert(p.status == status && err(p).contains(code), params + " -> " + p.body)
        f.foreach(x => assert(p.str("details", "field").contains(x), params))
      }
      check("?depth=abc", 400, "INVALID_PARAMETER", Some("depth"))
      check("?depth=1.5", 400, "INVALID_PARAMETER", Some("depth"))
      check("?depth=0", 422, "BOUND_VIOLATION", Some("depth"))
      check("?depth=4", 422, "BOUND_VIOLATION", Some("depth"))
      check("?limit=x", 400, "INVALID_PARAMETER", Some("limit"))
      check("?limit=0", 422, "BOUND_VIOLATION", Some("limit"))
      check("?limit=201", 422, "BOUND_VIOLATION", Some("limit"))
      check("?direction=sideways", 400, "INVALID_PARAMETER", Some("direction"))
      check("?edgeTypes=FOO", 400, "INVALID_PARAMETER", Some("edgeTypes"))
      check("?edgeTypes=", 400, "INVALID_PARAMETER")
      check("?edgeTypes=COAUTHORED_WITH,", 400, "INVALID_PARAMETER", Some("edgeTypes"))
      Vector("HAS_TOPIC", "AFFILIATED_WITH", "PUBLISHED_IN").foreach { t =>
        check("?edgeTypes=" + t, 422, "UNSUPPORTED_EDGE_TYPE", Some("edgeTypes"))
      }
      check("?foo=1", 400, "UNKNOWN_PARAMETER", Some("foo"))
      check("?depth=1&depth=2", 400, "INVALID_PARAMETER", Some("depth"))
      // Control: valid parameters succeed.
      assert(get(g, nb("?limit=200&depth=3"), bearer(clientToken)).status == 200)
    }
  }

  test(
    "directions: COAUTHORED_WITH is undirected; AUTHORED runs researcher -> work; node lookups by ID only"
  ) {
    withUnit(startGraph()) { g =>
      val sets = Vector("in", "out", "both").map(d =>
        ids(get(g, nb("?direction=" + d), bearer(clientToken)))
      )
      assert(sets.distinct.size == 1 && sets.head.nonEmpty)
      val w1 = "/v1/graph/nodes/scw1:00000000000000000000000000000f01/neighbors?edgeTypes=AUTHORED"
      assert(
        ids(get(g, w1 + "&direction=in", bearer(clientToken))) == Vector(
          "scr1:00000000000000000000000000000001",
          "scr1:00000000000000000000000000000002",
          "scr1:00000000000000000000000000000003"
        )
      )
      assert(ids(get(g, w1 + "&direction=out", bearer(clientToken))).isEmpty)
      assert(ids(get(g, nb("?edgeTypes=AUTHORED&direction=in"), bearer(clientToken))).isEmpty)
      val work =
        get(g, "/v1/graph/nodes/scw1:00000000000000000000000000000f07", bearer(clientToken))
      assert(
        work.str("nodeType").contains("WORK") && J
          .intAt(work.json.get, "properties", "teamSize")
          .contains(4)
      )
      val unknown =
        get(g, "/v1/graph/nodes/scr1:ffffffffffffffffffffffffffffffff", bearer(clientToken))
      assert(unknown.status == 404 && err(unknown).contains("NODE_NOT_FOUND"))
      val unknownNb = get(
        g,
        "/v1/graph/nodes/scr1:ffffffffffffffffffffffffffffffff/neighbors",
        bearer(clientToken)
      )
      assert(unknownNb.status == 404 && err(unknownNb).contains("NODE_NOT_FOUND"))
      Vector("Alice%20Nguyen", "scr1:XYZ", "orcid:0000-0002-1825-0097", "scr1:" + "0" * 31)
        .foreach { id =>
          val p = get(g, "/v1/graph/nodes/" + id, bearer(clientToken))
          assert(p.status == 400 && err(p).contains("INVALID_NODE_ID"), id)
        }
      val qs = get(g, "/v1/graph/nodes/" + Alice + "?depth=1", bearer(clientToken))
      assert(qs.status == 400 && err(qs).contains("UNKNOWN_PARAMETER"))
      val noScope = get(g, "/v1/graph/nodes/" + Alice)
      assert(noScope.status == 401)
    }
  }

  test("the expansion bound: more visited nodes than the bound gives 422 BOUND_VIOLATION") {
    withUnit(startGraph(port = new FixtureGraphExplorationSource(fixture, maxVisited = 3))) { g =>
      val p = get(g, nb("?depth=3"), bearer(clientToken))
      assert(p.status == 422 && err(p).contains("BOUND_VIOLATION"))
      assert(p.json.flatMap(J.boolAt(_, "retryable")).contains(false))
    }
  }
}
