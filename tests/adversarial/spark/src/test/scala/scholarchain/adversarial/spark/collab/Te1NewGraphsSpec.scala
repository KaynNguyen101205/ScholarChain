package scholarchain.adversarial.spark.collab

import org.apache.spark.sql.{DataFrame, Row}
import org.apache.spark.sql.functions.col
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.collab._
import scholarchain.spark.collab.CollabTestSupport.{ok, rows}

/** TE-1, PHASE-06-LOCAL-PREP-01: known graphs that are NOT in the module specs, each with its hand
  * calculation in the comments, built in ONE run with one window per graph (graphs in different
  * windows cannot interact; every algorithm is per window). SYNTHETIC FIXTURE EVIDENCE.
  *
  * IDs keep name order (see Te1), so "smallest ID" is calculated on the names.
  *
  * Windows and graphs: 2001 star: s1..s4 = (S,L1) (S,L2) (S,L3) (S,L4) 2002 K4 + pendant: k1 =
  * (K1,K2,K3,K4); k2 = (P,K1) 2003 BFS tie: 6-cycle BS-BA-BY-BT-BB-BZ-BS from b1 (BS,BA) b2 (BZ,BS)
  * b3 (BA,BY) b4 (BZ,BB) b5 (BT,BY) b6 (BB,BT) 2004 LPA oscillation candidates: K2,3 {OP,OQ} x
  * {OX,OY,OZ} from o1..o6, and a heavy edge H1-H2 on h1, h2 (reversed), h3 2005 aliases: a1 = (R1,
  * R1~2, R2) (R1 twice through an alias); a2 = (R3~a, R3~b) (both mentions are R3) 2006 all
  * incomplete: i1 = (I1, ?U1); i2 = (I2, I3, ?U2); i3 = (I4, !I5) (REJECTED) 2007 large team: g1 =
  * GL01..GL12 (12 authors); g2 = GL08..GL01 (8 authors, reversed) 2010-2011, 2009-2012 boundaries:
  * q1 2009 (Q1,Q2); q2 2010 (Q2,Q1); q3 2011 (Q2,Q3); q4 2012 (Q3,Q4); q5 no year (Q4,Q5); q6 999
  * (Q5,Q6); q7 10000 (Q6,Q7) 1990 empty window: no work
  *
  * J08 pairs: every pair of every work in position order, plus the a1 and h2 pairs again reversed,
  * plus the a1 pairs again verbatim. Mapping: every mention, plus the three a1 rows verbatim again.
  */
class Te1NewGraphsSpec extends AnyFunSuite with LocalSparkSuite {
  import Te1._

  private def gl(i: Int): String = "GL%02d".format(i)

  private val Works: Vector[Work] = Vector(
    work("s1", 2001, "S", "L1"),
    work("s2", 2001, "S", "L2"),
    work("s3", 2001, "S", "L3"),
    work("s4", 2001, "S", "L4"),
    work("k1", 2002, "K1", "K2", "K3", "K4"),
    work("k2", 2002, "P", "K1"),
    work("b1", 2003, "BS", "BA"),
    work("b2", 2003, "BZ", "BS"),
    work("b3", 2003, "BA", "BY"),
    work("b4", 2003, "BZ", "BB"),
    work("b5", 2003, "BT", "BY"),
    work("b6", 2003, "BB", "BT"),
    work("o1", 2004, "OP", "OX"),
    work("o2", 2004, "OP", "OY"),
    work("o3", 2004, "OP", "OZ"),
    work("o4", 2004, "OX", "OQ"),
    work("o5", 2004, "OQ", "OY"),
    work("o6", 2004, "OZ", "OQ"),
    work("h1", 2004, "H1", "H2"),
    work("h2", 2004, "H2", "H1"),
    work("h3", 2004, "H1", "H2"),
    work("a1", 2005, "R1", "R1~2", "R2"),
    work("a2", 2005, "R3~a", "R3~b"),
    work("i1", 2006, "I1", "?U1"),
    work("i2", 2006, "I2", "I3", "?U2"),
    work("i3", 2006, "I4", "!I5"),
    Work("g1", Some(2007), (1 to 12).map(gl).toVector),
    Work("g2", Some(2007), (8 to 1 by -1).map(gl).toVector),
    work("q1", 2009, "Q1", "Q2"),
    work("q2", 2010, "Q2", "Q1"),
    work("q3", 2011, "Q2", "Q3"),
    work("q4", 2012, "Q3", "Q4"),
    Work("q5", None, Vector("Q4", "Q5")),
    work("q6", 999, "Q5", "Q6"),
    work("q7", 10000, "Q6", "Q7")
  )

  private val Windows = Vector(
    TimeWindowSpec(2001, 2001),
    TimeWindowSpec(2002, 2002),
    TimeWindowSpec(2003, 2003),
    TimeWindowSpec(2004, 2004),
    TimeWindowSpec(2005, 2005),
    TimeWindowSpec(2006, 2006),
    TimeWindowSpec(2007, 2007),
    TimeWindowSpec(2010, 2011),
    TimeWindowSpec(2009, 2012),
    TimeWindowSpec(1990, 1990)
  )

  private val Queries = Vector(
    q("L1", "L4"),
    q("P", "K4"),
    q("BS", "BT"),
    q("BT", "BS"),
    q("R1", "R3"),
    q("R3", "R3"),
    q("Q1", "Q3"),
    q("Q1", "Q4"),
    q("Q1", "Q5"),
    q("I2", "I3"),
    q("GL12", "GL01"),
    q("H1", "OP")
  )

  private def isA1orH2(p: MentionPairIn): Boolean = p.workId == wid("a1") || p.workId == wid("h2")

  private lazy val result: CollabResult = {
    val base = pairRows(Works)
    val pairs = base ++
      base
        .filter(isA1orH2)
        .map(p => p.copy(mentionIdA = p.mentionIdB, mentionIdB = p.mentionIdA)) ++
      base.filter(_.workId == wid("a1"))
    val maps = mappingRows(Works)
    val dir = freshDir("graphs")
    ok(
      CollabGraph.build(
        spark,
        input(spark, workRows(Works), mentionRows(Works), Some(pairs)),
        Te1.mapping(maps ++ maps.filter(_.workId == wid("a1"))),
        config(runId(0x7e1c0003L), dir.resolve("cp").toString, Windows, Queries)
      )
    )
  }

  private def t(name: String): DataFrame = result.table(name)

  private def name(id: String): String = {
    // Inverse of Te1.rid: ASCII bytes of the name, then zero padding.
    val bytes = id.stripPrefix("scr1:").grouped(2).map(h => Integer.parseInt(h, 16).toByte)
    new String(bytes.filter(_ != 0).toArray, "US-ASCII")
  }
  private def wn(id: String): String = id.stripPrefix(wid(""))

  /** researcher name -> (P, C, T, M, M works, maxTeamSize, W, coreness) */
  private def metrics(
      w: String
  ): Map[String, (Long, Long, Long, Long, Vector[String], Long, Long, Long)] =
    inWindow(t("researcher-metrics"), w).map { r =>
      name(r.getAs[String]("researcherId")) -> (
        (
          lng(r, "works"),
          lng(r, "distinctCoauthors"),
          lng(r, "coauthorSlots"),
          lng(r, "maxCoauthors"),
          strs(r, "maxCoauthorWorkIds").map(wn),
          lng(r, "maxTeamSize"),
          lng(r, "weightedDegree"),
          lng(r, "coreness")
        )
      )
    }.toMap

  /** "A-B" -> (weight, first, last, works) */
  private def edges(w: String): Map[String, (Long, Long, Long, Vector[String])] =
    inWindow(t("coauthor-edges"), w).map { r =>
      (name(r.getAs[String]("researcherA")) + "-" + name(r.getAs[String]("researcherB"))) -> (
        (
          lng(r, "weight"),
          lng(r, "firstYear"),
          lng(r, "lastYear"),
          strs(r, "supportingWorkIds").map(wn)
        )
      )
    }.toMap

  private def components(w: String): Set[Set[String]] =
    inWindow(t("components"), w)
      .groupBy(_.getAs[String]("componentId"))
      .values
      .map(_.map(r => name(r.getAs[String]("researcherId"))).toSet)
      .toSet

  private def summary(w: String): Row = {
    val Vector(s) = inWindow(t("window-summary"), w)
    s
  }

  private def path(w: String, s: String, d: String): Row = {
    val Vector(p) = inWindow(t("paths"), w).filter(r =>
      r.getAs[String]("sourceId") == rid(s) && r.getAs[String]("targetId") == rid(d)
    )
    p
  }

  private def evidence(w: String, s: String, d: String): Vector[Vector[String]] =
    inWindow(t("path-hops"), w)
      .filter(h => h.getAs[String]("sourceId") == rid(s) && h.getAs[String]("targetId") == rid(d))
      .sortBy(lng(_, "hopIndex"))
      .map(h => strs(h, "supportingWorkIds").map(wn))

  private def communities(w: String): Set[Set[String]] =
    inWindow(t("communities"), w)
      .groupBy(_.getAs[String]("communityId"))
      .values
      .map(_.map(r => name(r.getAs[String]("researcherId"))).toSet)
      .toSet

  test("the run builds and every invariant passes (including the J08 pair cross-check)") {
    val failed = result.invariants.filterNot(_.passed)
    assert(failed.isEmpty, failed.mkString("\n"))
  }

  test("star 2001: hub S has C 4, W 4, M 1 on all four tied works; leaves C 1; coreness 1") {
    // Edges S-Li, weight 1 each, first = last 2001, supported by si. Hub: P 4, C 4, T 4 (one
    // coauthor on each of 4 works), M 1 tied on s1..s4, team of 2, W 4. Leaf Li: P 1, C 1, T 1,
    // M 1 on si, W 1. Peeling at k = 1 removes every leaf, then S (degree 0): every coreness is 1.
    val w = "2001-2001"
    assertResult((1 to 4).map(i => "L" + i + "-S" -> ((1L, 2001L, 2001L, Vector("s" + i)))).toMap)(
      edges(w)
    )
    val m = metrics(w)
    assertResult((4L, 4L, 4L, 1L, Vector("s1", "s2", "s3", "s4"), 2L, 4L, 1L))(m("S"))
    (1 to 4).foreach(i => assertResult((1L, 1L, 1L, 1L, Vector("s" + i), 2L, 1L, 1L))(m("L" + i)))
    assertResult(Set(Set("L1", "L2", "L3", "L4", "S")))(components(w))
    // BFS from L1: layer 1 {S}; layer 2 {L2, L3, L4}, each with parent S. Path L1-S-L4.
    val p = path(w, "L1", "L4")
    assertResult("REACHABLE")(p.getAs[String]("status"))
    assertResult(Vector("L1", "S", "L4"))(strs(p, "path").map(name))
    assertResult(Vector(Vector("s1"), Vector("s4")))(evidence(w, "L1", "L4"))
    val s = summary(w)
    assertResult((5L, 4L, 4L, 8L, 8L, 1L, 0L))(
      (
        lng(s, "nodes"),
        lng(s, "edges"),
        lng(s, "totalWeight"),
        lng(s, "sumDegree"),
        lng(s, "sumWeightedDegree"),
        lng(s, "components"),
        lng(s, "singletons")
      )
    )
  }

  test("K4 plus pendant 2002: coreness 3 for K1..K4 and 1 for P; M 3 is a team of 4") {
    // k1 gives the 6 K4 edges, k2 gives K1-P; 7 edges of weight 1, sum C = 14.
    // K1: P 2 (k1, k2), C 4, T 3 + 1 = 4, M 3 on k1 (team 4), W 4. K2..K4: P 1, C 3, T 3, M 3, W 3.
    // P: P 1, C 1, T 1, M 1 on k2, W 1. Peeling: k = 1 removes P (degree 1); K1..K4 then have
    // degree 3, nothing goes at k = 2, all go at k = 3. Coreness K* = 3, P = 1.
    val w = "2002-2002"
    val m = metrics(w)
    assertResult((2L, 4L, 4L, 3L, Vector("k1"), 4L, 4L, 3L))(m("K1"))
    Vector("K2", "K3", "K4").foreach(k =>
      assertResult((1L, 3L, 3L, 3L, Vector("k1"), 4L, 3L, 3L), k)(m(k))
    )
    assertResult((1L, 1L, 1L, 1L, Vector("k2"), 2L, 1L, 1L))(m("P"))
    assertResult(Set("K1-K2", "K1-K3", "K1-K4", "K2-K3", "K2-K4", "K3-K4", "K1-P"))(edges(w).keySet)
    assertResult((1L, 2002L, 2002L, Vector("k2")))(edges(w)("K1-P"))
    val s = summary(w)
    assertResult((7L, 14L, 3L))((lng(s, "edges"), lng(s, "sumDegree"), lng(s, "maxCoreness")))
    // P -> K4: P-K1-K4, evidence [k2], [k1].
    assertResult(Vector("P", "K1", "K4"))(strs(path(w, "P", "K4"), "path").map(name))
    assertResult(Vector(Vector("k2"), Vector("k1")))(evidence(w, "P", "K4"))
  }

  test(
    "BFS tie 2003: the min-ID parent rule gives BS-BZ-BB-BT, not the lexicographic BS-BA-BY-BT"
  ) {
    // From BS: layer 1 {BA, BZ}; layer 2 {BY (parent BA), BB (parent BZ)}; layer 3 {BT}, whose
    // previous-layer neighbours are BB and BY: smallest-ID parent BB. Walk back BT <- BB <- BZ <- BS.
    // Two shortest paths exist (via BA-BY and via BZ-BB); the rule picks the second, though BA < BZ.
    // (A queue-order BFS that expands neighbours in sorted order, as oracle.py does, would pick
    // BS-BA-BY-BT here; record 02 and the implementation both state the smallest-ID parent rule.)
    val w = "2003-2003"
    val p = path(w, "BS", "BT")
    assertResult("REACHABLE")(p.getAs[String]("status"))
    assertResult(3L)(lng(p, "hops"))
    assertResult(Vector("BS", "BZ", "BB", "BT"))(strs(p, "path").map(name))
    assertResult(Vector(Vector("b2"), Vector("b4"), Vector("b6")))(evidence(w, "BS", "BT"))
    // Reverse: from BT, layer 1 {BB, BY}; layer 2 {BZ (parent BB), BA (parent BY)}; layer 3 {BS},
    // parents BA and BZ: smallest BA. Path BT-BY-BA-BS: not the reverse of the forward path.
    val r = path(w, "BT", "BS")
    assertResult(Vector("BT", "BY", "BA", "BS"))(strs(r, "path").map(name))
    assertResult(Vector(Vector("b5"), Vector("b3"), Vector("b1")))(evidence(w, "BT", "BS"))
    // A 6-cycle: every node P 2, C 2, T 2, M 1 tied on its two works, W 2, coreness 2.
    metrics(w).values.foreach { case (pp, c, tt, mm, mw, _, ww, core) =>
      assertResult((2L, 2L, 2L, 1L, 2, 2L, 2L))((pp, c, tt, mm, mw.size, ww, core))
    }
  }

  test(
    "LPA 2004: K2,3 and a heavy edge (synchronous-oscillation shapes) converge to one community each"
  ) {
    // Synchronous LPA two-cycles on bipartite graphs: on K2,3 and on H1-H2 every node would copy
    // the other side's label each round. The implementation updates a hashed half per iteration.
    // Hand proof that a converged state is one community per component:
    //   H1-H2: each node's only neighbour is the other, so stability needs equal labels.
    //   K2,3: OP and OQ share the neighbourhood {OX, OY, OZ}. If OP and OQ had different labels,
    //   each of OX, OY, OZ must hold one of them (both score 1), and 3 leaves cannot split evenly,
    //   so OP or OQ would hold a label with fewer votes: unstable. So OP = OQ = L, then each leaf
    //   (score 2 for L) must hold L.
    // communityId is the smallest member: OP for K2,3, H1 for the pair.
    val conv = result.algorithms.toMap
    info(
      "communities.updates " + conv("communities.updates") + ", converged " + conv(
        "communities.converged"
      )
    )
    assertResult("true")(conv("communities.converged"))
    assert(conv("communities.updates").toInt < 50)
    val w = "2004-2004"
    assertResult(Set(Set("OP", "OQ", "OX", "OY", "OZ"), Set("H1", "H2")))(communities(w))
    val ids = inWindow(t("communities"), w)
      .map(r => name(r.getAs[String]("researcherId")) -> name(r.getAs[String]("communityId")))
      .toMap
    assertResult(Set("OP", "H1"))(ids.values.toSet)
    // The star (2001) is one community by the same argument (a leaf's only neighbour is S).
    assertResult(Set(Set("L1", "L2", "L3", "L4", "S")))(communities("2001-2001"))
    // Heavy edge: weight 3 on h1, h2 (reversed author order), h3; T = W = 3, M 1 tied on all three.
    assertResult((3L, 2004L, 2004L, Vector("h1", "h2", "h3")))(edges(w)("H1-H2"))
    assertResult((3L, 1L, 3L, 1L, Vector("h1", "h2", "h3"), 2L, 3L, 1L))(metrics(w)("H1"))
    // K2,3: OP, OQ degree 3; OX..OZ degree 2; peeling at k = 2 takes all: coreness 2 everywhere.
    Vector("OP", "OQ", "OX", "OY", "OZ").foreach(n => assertResult(2L, n)(metrics(w)(n)._8))
    // Components {OP..OZ} (5) and {H1, H2} (2): largest 5/7, no tie, H1 -> OP UNREACHABLE.
    val s = summary(w)
    assertResult((5L, 7L, 1L))(
      (
        lng(s, "largestComponentFractionNumerator"),
        lng(s, "largestComponentFractionDenominator"),
        lng(s, "largestComponentTieCount")
      )
    )
    assertResult(2L)(lng(s, "detectedCommunities"))
    assertResult("UNREACHABLE")(path(w, "H1", "OP").getAs[String]("status"))
  }

  test("aliases 2005: R1 twice on a1 counts once; a2's two R3 mentions make a node with C 0") {
    // a1: mentions R1, R1~2 -> R1, R2: team {R1, R2}, size 2. Edge R1-R2 weight 1 (no R1-R1 pair).
    // R1, R2: P 1, C 1, T 1, M 1 on a1, team 2, W 1, coreness 1.
    // a2: R3~a, R3~b -> team {R3}, size 1: no edge. R3: P 1, C 0, T 0, M 0 on a2, team 1, W 0,
    // coreness 0, a singleton component.
    val w = "2005-2005"
    assertResult(Map("R1-R2" -> ((1L, 2005L, 2005L, Vector("a1")))))(edges(w))
    val m = metrics(w)
    assertResult((1L, 1L, 1L, 1L, Vector("a1"), 2L, 1L, 1L))(m("R1"))
    assertResult((1L, 1L, 1L, 1L, Vector("a1"), 2L, 1L, 1L))(m("R2"))
    assertResult((1L, 0L, 0L, 0L, Vector("a2"), 1L, 0L, 0L))(m("R3"))
    assertResult(Set(Set("R1", "R2"), Set("R3")))(components(w))
    // Canonical authorships: (a1, R1) from 2 mentions, (a1, R2) from 1, (a2, R3) from 2.
    val ca =
      rows(t("canonical-authorships").filter(col("canonicalWorkId").isin(wid("a1"), wid("a2"))))
        .map(r =>
          (wn(r.getAs[String]("canonicalWorkId")), name(r.getAs[String]("researcherId"))) -> r
        )
        .toMap
    assertResult(Set(("a1", "R1"), ("a1", "R2"), ("a2", "R3")))(ca.keySet)
    assertResult(Vector(mid("a1", 0, "R1"), mid("a1", 1, "R1~2")).sorted)(
      strs(ca(("a1", "R1")), "supportingMentionIds")
    )
    assertResult(2L)(lng(ca(("a2", "R3")), "mentionCount"))
    // Paths: R1 -> R3 UNREACHABLE (both nodes, different components); R3 -> R3 REACHABLE in 0 hops.
    assertResult("UNREACHABLE")(path(w, "R1", "R3").getAs[String]("status"))
    val self = path(w, "R3", "R3")
    assertResult("REACHABLE")(self.getAs[String]("status"))
    assertResult(0L)(lng(self, "hops"))
    assertResult(Vector("R3"))(strs(self, "path").map(name))
    // Largest component 2 of 3 nodes; one singleton.
    val s = summary(w)
    assertResult((2L, 3L, 1L, 1L))(
      (
        lng(s, "largestComponentFractionNumerator"),
        lng(s, "largestComponentFractionDenominator"),
        lng(s, "largestComponentTieCount"),
        lng(s, "singletons")
      )
    )
  }

  test("window boundaries: closed intervals, null and invalid years") {
    // [2010, 2011] holds q2 (2010) and q3 (2011) only: edges Q1-Q2 (q2) and Q2-Q3 (q3).
    assertResult(
      Map(
        "Q1-Q2" -> ((1L, 2010L, 2010L, Vector("q2"))),
        "Q2-Q3" -> ((1L, 2011L, 2011L, Vector("q3")))
      )
    )(edges("2010-2011"))
    // Q2 in 2010-2011: P 2, C 2, T 2, M 1 tied on q2 and q3, W 2, coreness 1.
    assertResult((2L, 2L, 2L, 1L, Vector("q2", "q3"), 2L, 2L, 1L))(metrics("2010-2011")("Q2"))
    // [2009, 2012] holds q1..q4: Q1-Q2 weight 2 (q1 2009, q2 2010), Q2-Q3 (q3), Q3-Q4 (q4).
    assertResult(
      Map(
        "Q1-Q2" -> ((2L, 2009L, 2010L, Vector("q1", "q2"))),
        "Q2-Q3" -> ((1L, 2011L, 2011L, Vector("q3"))),
        "Q3-Q4" -> ((1L, 2012L, 2012L, Vector("q4")))
      )
    )(edges("2009-2012"))
    // Q5 is only on q5 (no year) and q6 (invalid year): it is a node of no window.
    assertResult(Set("Q1", "Q2", "Q3", "Q4"))(metrics("2009-2012").keySet)
    assertResult(Set("Q1", "Q2", "Q3"))(metrics("2010-2011").keySet)
    assertResult(0L)(t("researcher-metrics").filter(col("researcherId") === rid("Q5")).count())
    assertResult((2L, 4L))(
      (lng(summary("2010-2011"), "inputWorks"), lng(summary("2009-2012"), "inputWorks"))
    )
    // Paths: Q1 -> Q4 is MISSING in 2010-2011 (Q4 only on 2012 and no-year works) and 3 hops in
    // 2009-2012; Q1 -> Q5 is MISSING in both, naming only Q5.
    val m1 = path("2010-2011", "Q1", "Q4")
    assertResult(("MISSING_RESEARCHER", Vector("Q4")))(
      (m1.getAs[String]("status"), strs(m1, "missingEndpoints").map(name))
    )
    assertResult(Vector("Q1", "Q2", "Q3", "Q4"))(
      strs(path("2009-2012", "Q1", "Q4"), "path").map(name)
    )
    Vector("2010-2011", "2009-2012").foreach { w =>
      val p = path(w, "Q1", "Q5")
      assertResult(("MISSING_RESEARCHER", Vector("Q5")), w)(
        (p.getAs[String]("status"), strs(p, "missingEndpoints").map(name))
      )
    }
    // Rejections: q6 (999) and q7 (10000) INVALID_YEAR; their 4 mentions DANGLING_WORK; their 2 J08
    // pairs DANGLING_MENTION. q5 (no year) is valid, counted as nullYear, in no window.
    assertResult(2L)(result.count("rejected.INVALID_YEAR"))
    assertResult(4L)(result.count("rejected.DANGLING_WORK"))
    assertResult(2L)(result.count("rejected.DANGLING_MENTION"))
    assertResult(8L)(result.count("rejected.total"))
    assertResult(1L)(result.count("works.nullYear"))
    val rejectedWorks = rows(t("rejected-records").filter(col("recordKind") === "WORK"))
      .map(r => wn(r.getAs[String]("recordKey")) -> r.getAs[String]("reason"))
      .toMap
    assertResult(Map("q6" -> "INVALID_YEAR", "q7" -> "INVALID_YEAR"))(rejectedWorks)
  }

  test("empty window 1990: a zero summary row, no node or edge rows, every query MISSING") {
    val s = summary("1990-1990")
    Vector(
      "inputWorks",
      "includedWorks",
      "excludedWorks",
      "nodes",
      "edges",
      "totalWeight",
      "components",
      "largestComponentSize",
      "largestComponentTieCount",
      "singletons",
      "detectedCommunities"
    )
      .foreach(f => assertResult(0L, f)(lng(s, f)))
    assert(isNull(s, "largestComponentFraction"), "0/0 is not a fraction")
    Vector(
      "researcher-metrics",
      "coauthor-edges",
      "components",
      "communities",
      "bridge-metrics",
      "path-hops"
    )
      .foreach(n => assertResult(0L, n)(t(n).filter(col("window") === "1990-1990").count()))
    val ps = inWindow(t("paths"), "1990-1990")
    assertResult(Queries.size)(ps.size)
    ps.foreach(p => assertResult("MISSING_RESEARCHER")(p.getAs[String]("status")))
  }

  test(
    "all-incomplete window 2006: 3 input works, 0 included, 3 excluded; no node; evidence kept"
  ) {
    // i1 (?U1) and i2 (?U2) hold UNRESOLVED mentions; i3 holds a REJECTED one. Every work is
    // incomplete under FX-COMPLETE-WORK-1 (record 21), so I1..I5 are nodes of no window.
    val s = summary("2006-2006")
    assertResult((3L, 0L, 3L, 0L, 0L))(
      (
        lng(s, "inputWorks"),
        lng(s, "includedWorks"),
        lng(s, "excludedWorks"),
        lng(s, "nodes"),
        lng(s, "edges")
      )
    )
    // Reason per work after SP-2 (one reason per cause, record 16), derived from the fixture:
    //   i1 = (I1, ?U1):     1 UNRESOLVED mention                -> INCOMPLETE_UNRESOLVED_MENTION
    //   i2 = (I2, I3, ?U2): 1 UNRESOLVED mention                -> INCOMPLETE_UNRESOLVED_MENTION
    //   i3 = (I4, !I5):     1 mention mapped REJECTED (mapping) -> INCOMPLETE_MAPPING_REJECTED_MENTION
    // No integrity-rejected row on any of them (years agree), no CONFLICT and no UNCOVERED.
    // Per-class counts (unresolved, conflict, mappingRejected, uncovered, integrityRejected):
    //   i1 (1, 0, 0, 0, 0); i2 (1, 0, 0, 0, 0); i3 (0, 0, 1, 0, 0).
    val inc = rows(t("work-inclusion").filter(col("workId").isin(wid("i1"), wid("i2"), wid("i3"))))
      .map(r => wn(r.getAs[String]("workId")) -> r)
      .toMap
    assertResult(Set("i1", "i2", "i3"))(inc.keySet)
    val expected = Map(
      "i1" -> (("INCOMPLETE_UNRESOLVED_MENTION", (1L, 0L, 0L, 0L, 0L))),
      "i2" -> (("INCOMPLETE_UNRESOLVED_MENTION", (1L, 0L, 0L, 0L, 0L))),
      "i3" -> (("INCOMPLETE_MAPPING_REJECTED_MENTION", (0L, 0L, 1L, 0L, 0L)))
    )
    expected.foreach { case (w, (reason, classCounts)) =>
      val r = inc(w)
      assertResult("EXCLUDED", w)(r.getAs[String]("status"))
      assertResult(reason, w)(r.getAs[String]("exclusionReason"))
      assertResult(classCounts, w)(
        (
          lng(r, "unresolvedMentionCount"),
          lng(r, "conflictMentionCount"),
          lng(r, "mappingRejectedMentionCount"),
          lng(r, "uncoveredMentionCount"),
          lng(r, "integrityRejectedMentionCount")
        )
      )
    }
    assertResult(0L)(
      t("canonical-authorships")
        .filter(col("canonicalWorkId").isin(wid("i1"), wid("i2"), wid("i3")))
        .count()
    )
    val ids = (1 to 5).map(i => rid("I" + i))
    assertResult(0L)(t("researcher-metrics").filter(col("researcherId").isin(ids: _*)).count())
    val un = rows(t("unresolved-mentions"))
      .map(r => r.getAs[String]("mentionId") -> r.getAs[String]("resolution"))
      .toMap
    assertResult(
      Map(
        mid("i1", 1, "?U1") -> "UNRESOLVED",
        mid("i2", 2, "?U2") -> "UNRESOLVED",
        mid("i3", 1, "!I5") -> "REJECTED"
      )
    )(un)
    // 7 mention rows of i1..i3 stay in the evidence table.
    assertResult(7L)(
      t("mention-evidence").filter(col("workId").isin(wid("i1"), wid("i2"), wid("i3"))).count()
    )
    val p = path("2006-2006", "I2", "I3")
    assertResult(("MISSING_RESEARCHER", Vector("I2", "I3")))(
      (p.getAs[String]("status"), strs(p, "missingEndpoints").map(name))
    )
  }

  test("large team 2007: K12 with an 8-author overlap; 66 edges, weight 94, coreness 11") {
    // g1: C(12,2) = 66 pairs; g2: C(8,2) = 28 pairs, all inside GL01..GL08, so 28 edges weigh 2 and
    // 38 weigh 1: total 66 + 28 = 94; sum C = 132; sum W = 188.
    // GL01..GL08: P 2, C 11, T 11 + 7 = 18, M 11 on g1 (team 12), W 7 x 2 + 4 x 1 = 18.
    // GL09..GL12: P 1, C 11, T 11, M 11 on g1, W 11. K12: coreness 11 everywhere.
    val w = "2007-2007"
    val s = summary(w)
    assertResult((12L, 66L, 94L, 132L, 188L, 1L, 11L))(
      (
        lng(s, "nodes"),
        lng(s, "edges"),
        lng(s, "totalWeight"),
        lng(s, "sumDegree"),
        lng(s, "sumWeightedDegree"),
        lng(s, "components"),
        lng(s, "maxCoreness")
      )
    )
    val m = metrics(w)
    (1 to 8).foreach(i =>
      assertResult((2L, 11L, 18L, 11L, Vector("g1"), 12L, 18L, 11L), gl(i))(m(gl(i)))
    )
    (9 to 12).foreach(i =>
      assertResult((1L, 11L, 11L, 11L, Vector("g1"), 12L, 11L, 11L), gl(i))(m(gl(i)))
    )
    val e = edges(w)
    assertResult((2L, 2007L, 2007L, Vector("g1", "g2")))(e("GL01-GL08"))
    assertResult((1L, 2007L, 2007L, Vector("g1")))(e("GL08-GL09"))
    assertResult(Vector("GL12", "GL01"))(strs(path(w, "GL12", "GL01"), "path").map(name))
  }

  test("input counts: duplicated and reversed J08 pairs and duplicated mapping rows collapse") {
    // Pairs per work, C(n, 2): star 4; k 6 + 1; b 6; o 6; h 3; a1 3, a2 1; i 1 + 3 + 1; g 66 + 28;
    // q1..q7 7. Total 4 + 7 + 6 + 9 + 4 + 5 + 94 + 7 = 136. Extra: a1 and h2 reversed (3 + 1) and
    // a1 verbatim (3): 143 rows, 136 after normalization.
    assertResult(143L)(result.count("input.pairRows"))
    assertResult(136L)(result.count("input.pairRowsDistinctNormalized"))
    // Mentions: star 8, k 6, b 12, o 12, h 6, a 5, i 7, g 20, q 14 = 90; mapping 90 + 3 verbatim.
    assertResult(90L)(result.count("input.mentionRows"))
    assertResult(93L)(result.count("mapping.rows"))
    assertResult(90L)(result.count("mapping.rowsDistinct"))
    // 3 non-ACCEPTED (?U1, ?U2, !I5); 4 mentions rejected (q6, q7); 7 on excluded works i1..i3.
    assertResult(3L)(result.count("mapping.nonAccepted"))
    assertResult(86L)(result.count("mentions.valid"))
    assertResult(7L)(result.count("mentions.onExcludedWorks"))
    assertResult(79L)(result.count("mentions.onIncludedWorks"))
    // Canonical authorships: 79 included mentions minus a1's alias duplicate (1) minus a2's
    // second R3 mention (1) = 77.
    assertResult(77L)(result.count("canonicalAuthorships"))
  }
}
