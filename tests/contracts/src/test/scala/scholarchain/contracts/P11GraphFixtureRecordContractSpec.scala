package scholarchain.contracts

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._

import ContractSupport._

// Phase 11 slice P1, work order P11-P1-T1: requirement ID P11-A07 of record 002 (revision 1a).
//
// AN ARTIFACT WELL-FORMEDNESS CHECK, NOT A VALUE-CORRECTNESS CHECK. It loads the P11-F05 artifact
// contracts/p11/g1-expected.independent.json ("FIXTURE EXPECTATION, NOT OBSERVED"), builds every G1
// and G2 edge row through CoauthorEdge.create and every metric row through ResearcherMetrics.create,
// and asserts that each validates and round-trips byte-stably through the core codec. The
// validators also accept wrong values (for example maximumCoauthorsOnOnePaper 3 for A, CR-0 F-4),
// so a passing build says nothing about whether the values are right. The last test compares the
// artifact, value for value, with a second hand transcription of record 003 sections 3.2 and 4
// written below: that checks transcription, not graph semantics.
//
// Not re-asserted here, because existing tests cover them: self-pair and reversed pair on a coauthor
// edge (tests/contracts/.../AdversarialContractSpec.scala:33-83, IndependentIdVectorSpec.scala:166,
// modules/core/.../domain/PairOrderSpec.scala:77); edge window and representative works
// (RuleContractSpec.scala:82-169); C > T, M > T, W < C and componentSize 0
// (RuleContractSpec.scala:545-572); VERIFIED with empty evidence (ValidationSpec.scala:1365).
//
// No graph metric, component, path, community, bridge or coreness is computed here: there is no
// producer at baseline 234cc8c (record 004), and none is substituted.
class P11GraphFixtureRecordContractSpec extends AnyFunSuite {

  private val ArtifactName = "contracts/p11/g1-expected.independent.json"
  private lazy val doc: ujson.Value = ujson.read(resourceText(ArtifactName))
  private def fixture(name: String): ujson.Value = doc("fixtures")(name)
  private lazy val construction = doc("recordConstruction")

  private def bytes(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)

  // ---- record construction -------------------------------------------------------------------------

  private def researcher(f: ujson.Value, label: String): ResearcherId =
    right(ResearcherId.parse(f("researchers")(label).str), label)

  private def work(f: ujson.Value, label: String): WorkId =
    right(WorkId.parse(f("works")(label)("workId").str), label)

  private def provenance(f: ujson.Value, workLabels: Vector[String]): Provenance = {
    val sources = workLabels.map { w =>
      right(SourceRef.create(SourceType.Dblp, f("snapshot").str, f("works")(w)("recordId").str))
    }
    right(
      Provenance.create(
        construction("producer").str,
        sources,
        None,
        right(RunId.parse(construction("runId").str)),
        Some(construction("policyVersion").str),
        None,
        None,
        None
      )
    )
  }

  private def window(f: ujson.Value): (Int, Int) =
    (f("window")("startYear").num.toInt, f("window")("endYear").num.toInt)

  /** The works a researcher label appears on: by authors (G1) or by resolved mentions (G2). */
  private def worksOf(f: ujson.Value, r: String): Vector[String] =
    f("works").obj.toVector.collect {
      case (w, v) if v.obj.contains("authors") && v("authors").arr.exists(_.str == r) => w
      case (w, v)
          if v.obj.contains("mentions") &&
            v("mentions").arr.exists(m => f("resolution")(m.str).str == r) =>
        w
    }.sorted

  private def strings(v: ujson.Value): Vector[String] = v.arr.map(_.str).toVector

  private def edgeOf(f: ujson.Value, e: ujson.Value, first: Int, last: Int): CoauthorEdge = {
    val a = researcher(f, e("a").str)
    val b = researcher(f, e("b").str)
    val (ws, we) = window(f)
    val policy = construction("policyVersion").str
    // The edge ID is an input the validator recomputes; it is built through its own formula, which
    // IndependentIdVectorSpec checks against independent vectors. It is not a value under test.
    val id = right(StableIds.coauthorEdgeId(a, b, right(TimeWindow.create(ws, we)), policy))
    val works = strings(e("works"))
    right(
      CoauthorEdge.create(
        id,
        a,
        b,
        ws,
        we,
        e("jointPublicationCount").num.toLong,
        first,
        last,
        works.map(work(f, _)),
        None,
        None,
        policy,
        provenance(f, works)
      ),
      e.toString
    )
  }

  private final case class MetricInput(
      r: String,
      p: Long,
      c: Long,
      t: Long,
      average: Double,
      m: Long,
      mWorks: Vector[String],
      w: Long,
      componentId: String,
      componentSize: Long,
      coreness: Option[Int],
      betweenness: Option[Double]
  )

  private def metricsOf(f: ujson.Value, in: MetricInput): ResearcherMetrics = {
    val (ws, we) = window(f)
    right(
      ResearcherMetrics.create(
        researcher(f, in.r),
        in.p,
        in.c,
        in.t,
        in.average,
        in.m,
        in.mWorks.map(work(f, _)),
        in.w,
        in.componentId,
        in.componentSize,
        None,
        in.betweenness,
        in.betweenness.map(_ => construction("bridgeMeasureName").str),
        in.coreness,
        ws,
        we,
        construction("metricVersion").str,
        0L,
        provenance(f, worksOf(f, in.r))
      ),
      in.toString
    )
  }

  private def g1MetricInputs: Vector[MetricInput] =
    fixture("G1")("metrics").arr.toVector.map { m =>
      MetricInput(
        m("r").str,
        m("P").num.toLong,
        m("C").num.toLong,
        m("T").num.toLong,
        m("A_r").num,
        m("M").num.toLong,
        strings(m("mWorks")),
        m("W").num.toLong,
        m("componentId").str,
        m("componentSize").num.toLong,
        Some(m("coreness").num.toInt),
        Some(m("betweenness").num)
      )
    }

  private def g2MetricInputs: Vector[MetricInput] = {
    val f = fixture("G2")
    val d = f("derivedForRecordShape")
    f("metrics").arr.toVector.map { m =>
      val r = m("r").str
      MetricInput(
        r,
        m("P").num.toLong,
        m("C").num.toLong,
        m("T").num.toLong,
        d("averageCoauthorsPerPaper")(r).num,
        m("M").num.toLong,
        strings(d("mWorks")(r)),
        m("W").num.toLong,
        d("componentId")(r).str,
        d("componentSize")(r).num.toLong,
        None,
        None
      )
    }
  }

  private def g1Edges: Vector[CoauthorEdge] = {
    val f = fixture("G1")
    f("edges").arr.toVector.map { e =>
      edgeOf(f, e, e("firstCollaborationYear").num.toInt, e("lastCollaborationYear").num.toInt)
    }
  }

  private def g2Edges: Vector[CoauthorEdge] = {
    val f = fixture("G2")
    val d = f("derivedForRecordShape")
    f("edges").arr.toVector.map { e =>
      edgeOf(
        f,
        e,
        d("edgeFirstCollaborationYear").num.toInt,
        d("edgeLastCollaborationYear").num.toInt
      )
    }
  }

  /** Write, read back, write again: equal records and byte-equal text. */
  private def assertRoundTrip[A](codec: WireCodec[A], value: A): Unit = {
    val text = codec.write(value)
    val back = right(codec.read(text), text)
    assertResult(value, text)(back)
    assert(java.util.Arrays.equals(bytes(text), bytes(codec.write(back))), text)
  }

  // ---- tests ---------------------------------------------------------------------------------------

  test(
    "P11-A07 artifact well-formedness: labelled FIXTURE EXPECTATION, NOT OBSERVED; AS-1..AS-8 UNCONFIRMED"
  ) {
    assertResult("FIXTURE EXPECTATION, NOT OBSERVED")(doc("status").str)
    assertResult("234cc8ccafaa29a6a35791bcc91c0465b687d8df")(doc("baselineCommit").str)
    assertResult("2166c8fd39242137256df9762322ae84d45298086cb034e11f8401f0f9913c95")(
      doc("derivedFrom")("recordSha256").str
    )
    val assumptions = doc("assumptions").arr.toVector
    assertResult((1 to 8).map("AS-" + _).toVector)(assumptions.map(_("id").str))
    assumptions.foreach(a => assertResult("UNCONFIRMED", a("id").str)(a("status").str))
    assert(doc("notEvidenceOf").str.contains("No graph production code exists"))
    // Exactly one artifact of this name on the class path.
    assertResult(1)(resourceLocations(ArtifactName).size)
  }

  test("P11-A07 artifact well-formedness: every edge row builds, validates and round-trips") {
    val edges = g1Edges ++ g2Edges
    assertResult(5)(edges.size)
    edges.foreach(e => assertRoundTrip(CoauthorEdge, e))
  }

  test("P11-A07 artifact well-formedness: every metric row builds, validates and round-trips") {
    val metrics = (g1MetricInputs.map(metricsOf(fixture("G1"), _)) ++
      g2MetricInputs.map(metricsOf(fixture("G2"), _)))
    assertResult(7)(metrics.size)
    metrics.foreach(m => assertRoundTrip(ResearcherMetrics, m))
    // Observation for the report, not an assertion (contract observation CR-0 F-4): the validator
    // also accepts A with M = 3, the team size of p1, which record 003 NC-G1-2 calls wrong.
    val wrong = g1MetricInputs.find(_.r == "A").get.copy(m = 3L)
    val accepted = ResearcherMetrics
      .create(
        researcher(fixture("G1"), "A"),
        wrong.p,
        wrong.c,
        wrong.t,
        wrong.average,
        wrong.m,
        wrong.mWorks.map(work(fixture("G1"), _)),
        wrong.w,
        wrong.componentId,
        wrong.componentSize,
        None,
        wrong.betweenness,
        wrong.betweenness.map(_ => construction("bridgeMeasureName").str),
        wrong.coreness,
        2020,
        2020,
        construction("metricVersion").str,
        0L,
        provenance(fixture("G1"), worksOf(fixture("G1"), "A"))
      )
      .isRight
    println(
      "P11-OBSERVATION researcher-metrics-v1 accepts M_A=3 (wrong per record 003): " + accepted
    )
  }

  // A second, independent hand transcription of record 003 sections 3.2 and 4.
  private val R003G1Edges: Set[(String, String, Long, Vector[String], Int, Int)] = Set(
    ("A", "B", 2L, Vector("p1", "p2"), 2020, 2020),
    ("A", "C", 1L, Vector("p1"), 2020, 2020),
    ("B", "C", 1L, Vector("p1"), 2020, 2020),
    ("C", "D", 1L, Vector("p3"), 2020, 2020)
  )

  // r -> (P, C, T, A_r, M, M works, W, component size, coreness, betweenness)
  private val R003G1Metrics
      : Map[String, (Long, Long, Long, Double, Long, Vector[String], Long, Long, Int, Double)] =
    Map(
      "A" -> (2L, 2L, 3L, 1.5, 2L, Vector("p1"), 3L, 4L, 2, 0.0),
      "B" -> (2L, 2L, 3L, 1.5, 2L, Vector("p1"), 3L, 4L, 2, 0.0),
      "C" -> (2L, 3L, 3L, 1.5, 2L, Vector("p1"), 3L, 4L, 2, 2.0),
      "D" -> (1L, 1L, 1L, 1.0, 1L, Vector("p3"), 1L, 4L, 1, 0.0),
      "E" -> (1L, 0L, 0L, 0.0, 0L, Vector("p4"), 0L, 1L, 0, 0.0)
    )

  test(
    "P11-A07 the artifact holds exactly the record 003 section 3.2 and 4 values (transcription)"
  ) {
    val g1 = fixture("G1")
    assertResult((2020, 2020))(window(g1))
    assertResult(Set("A", "B", "C", "D", "E"))(g1("researchers").obj.keySet.toSet)
    assertResult(
      Map(
        "p1" -> Vector("A", "B", "C"),
        "p2" -> Vector("A", "B"),
        "p3" -> Vector("C", "D"),
        "p4" -> Vector("E")
      )
    )(g1("works").obj.map { case (w, v) => w -> strings(v("authors")) }.toMap)
    // Placeholder IDs sort as their labels (unsigned UTF-8, written here with the JDK only).
    val ids = Vector("A", "B", "C", "D", "E").map(l => g1("researchers")(l).str)
    ids.zip(ids.tail).foreach { case (x, y) => assert(utf8Compare(x, y) < 0, (x, y)) }

    val ml = g1("mentionLevel")
    assertResult(Map("p1" -> 3, "p2" -> 2, "p3" -> 2, "p4" -> 1))(
      ml("teamSizes").obj.map { case (k, v) => k -> v.num.toInt }.toMap
    )
    assertResult((4, 1, 0, 5))(
      (
        ml("teams").num.toInt,
        ml("soloTeams").num.toInt,
        ml("zeroAuthorTeams").num.toInt,
        ml("mentionPairs").num.toInt
      )
    )

    assertResult(R003G1Edges)(g1("edges").arr.map { e =>
      (
        e("a").str,
        e("b").str,
        e("jointPublicationCount").num.toLong,
        strings(e("works")),
        e("firstCollaborationYear").num.toInt,
        e("lastCollaborationYear").num.toInt
      )
    }.toSet)
    assertResult(4)(g1("edges").arr.size)
    assertResult(Vector("E"))(strings(g1("noEdgeFor")))
    val checks = g1("edgeChecks")
    assertResult((4, 5, 5, 10))(
      (
        checks("edgeCount").num.toInt,
        checks("sumOfWeights").num.toInt,
        checks("mentionPairs").num.toInt,
        checks("sumOfWeightedDegree").num.toInt
      )
    )

    assertResult(R003G1Metrics)(g1("metrics").arr.map { m =>
      m("r").str -> (
        m("P").num.toLong,
        m("C").num.toLong,
        m("T").num.toLong,
        m("A_r").num,
        m("M").num.toLong,
        strings(m("mWorks")),
        m("W").num.toLong,
        m("componentSize").num.toLong,
        m("coreness").num.toInt,
        m("betweenness").num
      )
    }.toMap)
    assertResult(5)(g1("metrics").arr.size)

    val conn = g1("connectivity")
    assertResult(Vector(Vector("A", "B", "C", "D"), Vector("E")))(
      conn("components").arr.map(strings).toVector
    )
    assertResult((2, 1, 0.8))(
      (
        conn("componentCount").num.toInt,
        conn("singletonCount").num.toInt,
        conn("largestComponentFraction").num
      )
    )
    val d = conn("distances").arr.map(x => (x("from").str, x("to").str) -> x).toMap
    assertResult(2)(d(("A", "D"))("d").num.toInt)
    assertResult(Vector("A", "C", "D"))(strings(d(("A", "D"))("uniquePath")))
    assertResult(2)(d(("B", "D"))("d").num.toInt)
    assertResult(Vector("C"))(strings(d(("B", "D"))("via")))
    assertResult(1)(d(("A", "B"))("d").num.toInt)
    assert(d(("A", "E"))("d").isNull, "d(A, E) is undefined, never a number")
    assertResult(0)(d(("A", "A"))("d").num.toInt)
    assertResult(5)(d.size)

    val br = g1("bridges")
    assertResult(Vector("C"))(strings(br("articulationPoints")))
    assertResult(Vector(Vector("C", "D")))(br("graphBridges").arr.map(strings).toVector)
    assertResult(Map("A" -> 0.0, "B" -> 0.0, "C" -> 2.0, "D" -> 0.0, "E" -> 0.0))(
      br("betweenness").obj.map { case (k, v) => k -> v.num }.toMap
    )
    assertResult(Map("A" -> 2, "B" -> 2, "C" -> 2, "D" -> 1, "E" -> 0))(
      g1("coreness").obj.collect { case (k, v) if k != "assumptions" => k -> v.num.toInt }.toMap
    )
    assert(!g1("communityInvariants")("partitionAsserted").bool)
    assertResult(Vector("NC-G1-1", "NC-G1-2", "NC-G1-3"))(
      g1("negativeControls").arr.map(_("id").str).toVector
    )

    val g2 = fixture("G2")
    assertResult((2021, 2021))(window(g2))
    assertResult(Map("q1" -> Vector("m1", "m2", "m3"), "q2" -> Vector("m4", "m5")))(
      g2("works").obj.map { case (w, v) => w -> strings(v("mentions")) }.toMap
    )
    assertResult(Map("m1" -> "R1", "m2" -> "R1", "m4" -> "R1", "m3" -> "R2", "m5" -> "R2"))(
      g2("resolution").obj.map { case (k, v) => k -> v.str }.toMap
    )
    assertResult((4, 1))((g2("mentionPairs").num.toInt, g2("selfPairsDropped").num.toInt))
    assertResult(Vector(("R1", "R2", 2L, Vector("q1", "q2"))))(g2("edges").arr.toVector.map { e =>
      (e("a").str, e("b").str, e("jointPublicationCount").num.toLong, strings(e("works")))
    })
    assert(g2("noEdgeWithEqualEndpoints").bool)
    assertResult(Map("R1" -> (2L, 1L, 2L, 1L, 2L), "R2" -> (2L, 1L, 2L, 1L, 2L)))(
      g2("metrics").arr.map { m =>
        m("r").str -> (
          m("P").num.toLong,
          m("C").num.toLong,
          m("T").num.toLong,
          m("M").num.toLong,
          m("W").num.toLong
        )
      }.toMap
    )
    assertResult((3L, 2L))(
      (
        g2("withoutAS1AS2")("jointPublicationCount").num.toLong,
        g2("withoutAS1AS2")("M_R1").num.toLong
      )
    )
  }
}
