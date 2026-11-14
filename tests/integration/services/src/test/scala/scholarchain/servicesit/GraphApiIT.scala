package scholarchain.servicesit

import java.nio.charset.StandardCharsets
import java.util.Base64

import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/** graph-api: record 002 §9 as amended by R11 (parameter rules and cursor format), R12 and S7. */
final class GraphApiIT extends AnyFunSuite with Matchers with BeforeAndAfterAll {
  private lazy val env = new Env("graph", UnitOptions(startQuery = false, startEvidence = false))
  override def afterAll(): Unit = env.close()

  private def nb(node: String, params: String): Resp =
    env.get(
      env.g,
      "/v1/graph/nodes/" + node + "/neighbors" + (if (params.isEmpty) "" else "?" + params)
    )

  private def itemKey(i: ujson.Value): (Int, String, String) =
    (i("hop").num.toInt, i("edgeType").str, i("neighborId").str)

  /** All pages of a neighbour query, following nextCursor. */
  private def pages(node: String, params: String, max: Int = 500): Vector[ujson.Value] = {
    var out = Vector.empty[ujson.Value]
    var cursor: Option[String] = None
    var n = 0
    var done = false
    while (!done && n < max) {
      val r = nb(node, params + cursor.map("&cursor=" + _).getOrElse(""))
      withClue(r) { r.status shouldBe 200 }
      out = out ++ r.json("items").arr.toVector
      r.json("nextCursor") match {
        case ujson.Str(c) => cursor = Some(c)
        case _            => done = true
      }
      n += 1
    }
    done shouldBe true
    out
  }

  test("[G-NODE][002 §9] node lookups: researcher properties, unknown 404, malformed 400") {
    val a = env.get(env.g, "/v1/graph/nodes/" + Spec.Alice)
    withClue(a) { a.status shouldBe 200 }
    a.json("nodeId").str shouldBe Spec.Alice
    a.json("properties")("displayName").str shouldBe "Alice Nguyen"
    Vector("displayName", "institution", "identityConfidence").foreach(k =>
      a.json("properties").obj.contains(k) shouldBe true
    )
    a.json("dataMode").str shouldBe Spec.DataMode
    a.json("fixture").str shouldBe Spec.Fixture
    a.json.obj.contains("graphRunId") shouldBe true
    a.json.obj.contains("window") shouldBe true
    val w = env.get(env.g, "/v1/graph/nodes/" + Spec.AliceAuthored.head)
    withClue(w) { w.status shouldBe 200 }
    Vector("title", "year", "teamSize").foreach(k =>
      w.json("properties").obj.contains(k) shouldBe true
    )
    val unknown = env.get(env.g, "/v1/graph/nodes/scr1:ffffffffffffffffffffffffffffffff")
    withClue(unknown) { unknown.status shouldBe 404 }
    unknown.error shouldBe "NODE_NOT_FOUND"
    Vector("scr1:xyz", "scr2:00000000000000000000000000000001", "alice", "scw1:0f01").foreach {
      id =>
        val r = env.get(env.g, "/v1/graph/nodes/" + id)
        withClue(id + " -> " + r) {
          r.status shouldBe 400
          r.error shouldBe "INVALID_NODE_ID"
        }
    }
    val qs = env.get(env.g, "/v1/graph/nodes/" + Spec.Alice + "?depth=1")
    withClue(qs) { qs.status shouldBe 400 }
    qs.error shouldBe "UNKNOWN_PARAMETER"
  }

  test("[G-R12][009 S7] AUTHORED neighbours of Alice are exactly f01, f02, f03, f07 at hop 1") {
    val r = nb(Spec.Alice, "edgeTypes=AUTHORED")
    withClue(r) { r.status shouldBe 200 }
    val items = r.json("items").arr.toVector
    items.map(_("neighborId").str) shouldBe Spec.AliceAuthored
    items.foreach { i =>
      i("hop").num.toInt shouldBe 1
      i("edgeType").str shouldBe "AUTHORED"
      i("viaNodeId").str shouldBe Spec.Alice
    }
    Json.isNull(r.json("nextCursor")) shouldBe true
  }

  test("[G-ORDER][002 §9] items are ordered by hop, edge type, neighbour ID; each neighbour once") {
    val r = nb(Spec.Alice, "depth=3&edgeTypes=COAUTHORED_WITH,AUTHORED&limit=200")
    withClue(r) { r.status shouldBe 200 }
    val items = r.json("items").arr.toVector
    items.size should be > 4
    val keys = items.map(itemKey)
    keys shouldBe keys.sorted
    items.map(_("neighborId").str).distinct.size shouldBe items.size
    items.map(_("neighborId").str) should not contain Spec.Alice
    items.filter(_("edgeType").str == "COAUTHORED_WITH").foreach { i =>
      Vector(
        "jointPublicationCount",
        "firstCollaborationYear",
        "lastCollaborationYear",
        "representativeWorkIds"
      )
        .foreach(k => withClue(k) { i.obj.contains(k) shouldBe true })
    }
  }

  test("[G-PAGE][002 §9] paging to the end equals one large page, with no duplicates") {
    val params = "depth=3&edgeTypes=COAUTHORED_WITH,AUTHORED"
    val big = nb(Spec.Alice, params + "&limit=200")
    withClue(big) { big.status shouldBe 200 }
    Json.isNull(big.json("nextCursor")) shouldBe true
    val all = big.json("items").arr.toVector
    for (limit <- Vector(1, 2, 3, 5)) {
      val paged = pages(Spec.Alice, params + "&limit=" + limit)
      withClue("limit=" + limit) {
        paged.map(itemKey) shouldBe all.map(itemKey)
        paged shouldBe all
        paged.map(_("neighborId").str).distinct.size shouldBe paged.size
      }
    }
    val one = nb(Spec.Alice, params + "&limit=2")
    one.json("items").arr.size shouldBe 2
  }

  test("[G-DIRECTION][002 §9] COAUTHORED_WITH is undirected: in, out, both give the same set") {
    val sets = Vector("in", "out", "both").map { d =>
      val r = nb(Spec.Alice, "direction=" + d + "&depth=2")
      withClue(r) { r.status shouldBe 200 }
      r.json("items").arr.toVector.map(itemKey)
    }
    sets(0) should not be empty
    sets(1) shouldBe sets(0)
    sets(2) shouldBe sets(0)
    val default = nb(Spec.Alice, "")
    default.json("items").arr.toVector.map(_("edgeType").str).distinct shouldBe Vector(
      "COAUTHORED_WITH"
    )
    default.json("items").arr.toVector.map(_("hop").num.toInt).distinct shouldBe Vector(1)
  }

  test("[G-CURSOR][R11] reusing a cursor with any changed parameter gives 400 INVALID_CURSOR") {
    val base = "depth=2&edgeTypes=COAUTHORED_WITH&limit=1&direction=both"
    val first = nb(Spec.Alice, base)
    withClue(first) { first.status shouldBe 200 }
    val cursor = first.json("nextCursor").str
    nb(Spec.Alice, base + "&cursor=" + cursor).status shouldBe 200
    val changed = Vector(
      Spec.Alice -> "depth=3&edgeTypes=COAUTHORED_WITH&limit=1&direction=both",
      Spec.Alice -> "depth=2&edgeTypes=COAUTHORED_WITH&limit=2&direction=both",
      Spec.Alice -> "depth=2&edgeTypes=COAUTHORED_WITH,AUTHORED&limit=1&direction=both",
      Spec.Alice -> "depth=2&edgeTypes=COAUTHORED_WITH&limit=1&direction=in",
      Spec.HanaX -> base
    )
    changed.foreach { case (node, p) =>
      val r = nb(node, p + "&cursor=" + cursor)
      withClue(node + "?" + p + " -> " + r) {
        r.status shouldBe 400
        r.error shouldBe "INVALID_CURSOR"
      }
    }
    // Sorted edge types share the fingerprint (R11: "sorted edgeTypes").
    val reordered =
      nb(Spec.Alice, "depth=2&edgeTypes=AUTHORED,COAUTHORED_WITH&limit=1&direction=both")
    val cur2 = reordered.json("nextCursor").str
    val swapped = nb(
      Spec.Alice,
      "depth=2&edgeTypes=COAUTHORED_WITH,AUTHORED&limit=1&direction=both&cursor=" + cur2
    )
    withClue(swapped) { swapped.status shouldBe 200 }
  }

  private def b64(s: String): String =
    Base64.getUrlEncoder.withoutPadding.encodeToString(s.getBytes(StandardCharsets.UTF_8))

  test("[G-CURSOR][R11] garbage and forged cursors give 400 INVALID_CURSOR") {
    val base = "depth=2&edgeTypes=COAUTHORED_WITH&limit=1"
    val first = nb(Spec.Alice, base)
    val real = first.json("nextCursor").str
    val decoded = ujson.read(new String(Base64.getUrlDecoder.decode(real), StandardCharsets.UTF_8))
    decoded("v").num shouldBe 1
    val fp = decoded("fp").str
    val run = decoded("run").str
    def forged(key: String, value: ujson.Value): String = {
      val v = ujson.read(ujson.write(decoded))
      v.obj(key) = value
      b64(ujson.write(v))
    }
    def S(s: String): ujson.Value = ujson.Str(s)
    def N(n: Int): ujson.Value = ujson.Num(n.toDouble)
    val garbage = Vector(
      "!!!!",
      "abc",
      "%20",
      b64("not json"),
      b64("[]"),
      b64("{}"),
      forged("v", N(2)),
      forged("v", S("1")),
      forged("run", S(run + "x")),
      forged("fp", S(fp.reverse)),
      forged("after", ujson.Arr(S("1"), S("COAUTHORED_WITH"), S(Spec.Alice))),
      forged("after", ujson.Arr(N(1), N(2), N(3))),
      forged("after", ujson.Arr(N(1), S("COAUTHORED_WITH"))),
      forged("after", ujson.Null),
      real + "A",
      real.dropRight(3)
    )
    garbage.foreach { c =>
      val r = nb(Spec.Alice, base + "&cursor=" + c)
      withClue(c + " -> " + r) {
        r.status shouldBe 400
        r.error shouldBe "INVALID_CURSOR"
        r.json("retryable").bool shouldBe false
      }
    }
    // A well-formed `after` key not in the result set resumes after its sort position (R11).
    val resumed =
      nb(Spec.Alice, base + "&cursor=" + forged("after", ujson.Arr(N(1), S("AAAA"), S("scr1:0"))))
    withClue(resumed) { resumed.status shouldBe 200 }
  }

  test(
    "[G-BOUNDS][R11] depth and limit: non-integer 400 INVALID_PARAMETER, out of range 422 BOUND_VIOLATION"
  ) {
    val bad400 = Vector(
      "depth=abc" -> "depth",
      "depth=1.5" -> "depth",
      "depth=" -> "depth",
      "limit=x" -> "limit",
      "limit=2e1" -> "limit",
      "direction=up" -> "direction",
      "direction=BOTH" -> "direction",
      "edgeTypes=FOO" -> "edgeTypes",
      "edgeTypes=COAUTHORED_WITH,FOO" -> "edgeTypes",
      "edgeTypes=coauthored_with" -> "edgeTypes"
    )
    bad400.foreach { case (p, field) =>
      val r = nb(Spec.Alice, p)
      withClue(p + " -> " + r) {
        r.status shouldBe 400
        r.error shouldBe "INVALID_PARAMETER"
        r.detail("field") shouldBe Some(field)
        r.json("retryable").bool shouldBe false
      }
    }
    val bad422 = Vector("depth=0", "depth=4", "depth=-1", "limit=0", "limit=201", "limit=-5")
    bad422.foreach { p =>
      val r = nb(Spec.Alice, p)
      withClue(p + " -> " + r) {
        r.status shouldBe 422
        r.error shouldBe "BOUND_VIOLATION"
        r.json("retryable").bool shouldBe false
      }
    }
    Vector("depth=1", "depth=3", "limit=1", "limit=200").foreach { p =>
      withClue(p) { nb(Spec.Alice, p).status shouldBe 200 }
    }
  }

  test("[G-BOUNDS][R11] an integer beyond 32 bits is an out-of-range integer (422), not a crash") {
    Vector("limit=99999999999", "depth=99999999999999999999").foreach { p =>
      val r = nb(Spec.Alice, p)
      withClue(p + " -> " + r) {
        r.status shouldBe 422
        r.error shouldBe "BOUND_VIOLATION"
      }
    }
  }

  test("[G-EDGE][002 §9, R11] allowlisted but unserved edge types give 422 UNSUPPORTED_EDGE_TYPE") {
    Vector("HAS_TOPIC", "AFFILIATED_WITH", "PUBLISHED_IN", "COAUTHORED_WITH,HAS_TOPIC").foreach {
      t =>
        val r = nb(Spec.Alice, "edgeTypes=" + t)
        withClue(t + " -> " + r) {
          r.status shouldBe 422
          r.error shouldBe "UNSUPPORTED_EDGE_TYPE"
          r.json("retryable").bool shouldBe false
        }
    }
  }

  test("[G-PARAM][002 §4, §9, §10] any other parameter gives 400 UNKNOWN_PARAMETER") {
    Vector(
      "foo=bar",
      "maxBundleItems=40",
      "timeoutMs=1",
      "inject=x",
      "fault=METRICS_STORE",
      "depth=1&Depth=2"
    )
      .foreach { p =>
        val r = nb(Spec.Alice, p)
        withClue(p + " -> " + r) {
          r.status shouldBe 400
          r.error shouldBe "UNKNOWN_PARAMETER"
        }
      }
  }

  test("[G-NODE][002 §9] neighbors of an unknown node is 404, of a malformed node 400") {
    val r = nb("scr1:ffffffffffffffffffffffffffffffff", "")
    withClue(r) { r.status shouldBe 404 }
    r.error shouldBe "NODE_NOT_FOUND"
    val m = nb("scr1:nothex", "")
    withClue(m) { m.status shouldBe 400 }
    m.error shouldBe "INVALID_NODE_ID"
  }
}
