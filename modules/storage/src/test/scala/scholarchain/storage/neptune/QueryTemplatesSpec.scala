package scholarchain.storage.neptune

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport

class QueryTemplatesSpec extends AnyFunSuite {

  private val endpointA = Enc.str(F.edge.researcherA.value)
  private val endpointB = Enc.str(F.edge.researcherB.value)
  private val y2020 = Enc.int(2020)
  private val y2022 = Enc.int(2022)

  /** Example parameters of every template, as STORAGE.md shows them. */
  private val examples: Vector[(QueryTemplate, Map[String, WireValue], Map[String, Int])] = Vector(
    (
      QueryTemplates.collaboratorsInWindow,
      Map("researcherId" -> endpointA, "windowStartYear" -> y2020, "windowEndYear" -> y2022),
      Map("limit" -> 25)
    ),
    (QueryTemplates.coauthorEdgeEvidence, Map("edgeId" -> Enc.str(F.edge.edgeId.value)), Map.empty),
    (
      QueryTemplates.collaborationPath,
      Map(
        "fromResearcherId" -> endpointA,
        "toResearcherId" -> endpointB,
        "windowStartYear" -> y2020,
        "windowEndYear" -> y2022
      ),
      Map("maxDepth" -> 3, "limit" -> 10)
    ),
    (
      QueryTemplates.workMentions,
      Map("workId" -> Enc.str(F.workId(F.work2).value)),
      Map("limit" -> 10)
    ),
    (
      QueryTemplates.researcherWorks,
      Map("researcherId" -> endpointA, "fromYear" -> y2020, "toYear" -> y2022),
      Map("limit" -> 50)
    )
  )

  test("every template is read-only and declares exactly the parameters and bounds it uses") {
    assert(QueryTemplates.all.size == 5)
    QueryTemplates.all.foreach(t => assert(QueryTemplates.definitionProblems(t).isEmpty, t.name))
    assert(QueryTemplates.all.map(_.name).distinct.size == 5)
  }

  test("a template containing a write clause is detected") {
    Vector(
      "MERGE (n:Researcher {nodeId: $x}) RETURN n",
      "MATCH (n) SET n.x = 1",
      "MATCH (n) DETACH DELETE n",
      "create (n)",
      "CALL db.labels()"
    ).foreach(text => assert(QueryTemplates.writeClauses(text).nonEmpty, text))
    val bad =
      QueryTemplates.workMentions.copy(text = QueryTemplates.workMentions.text + " SET m.x = $y")
    assert(QueryTemplates.definitionProblems(bad).exists(_.contains("write clause SET")))
    assert(QueryTemplates.definitionProblems(bad).exists(_.contains("undeclared parameter y")))
  }

  test("every template returns the run of each row, so the runtime can gate by publication") {
    QueryTemplates.all.foreach { t =>
      val returned = t.text.substring(t.text.indexOf("RETURN"))
      val runColumn =
        if (t == QueryTemplates.collaborationPath) "| r.runId] AS edgeRunIds"
        else ".runId AS runId"
      assert(returned.contains(runColumn), t.name)
    }
  }

  test("the example bindings equal their golden file") {
    val bound = examples.map { case (t, p, b) =>
      QueryTemplates.bind(t, p, b).fold(e => fail(t.name + ": " + e.mkString("; ")), identity)
    }
    val wire = Enc.array(bound)(q =>
      Enc.obj(
        "template" -> Enc.str(q.template),
        "query" -> Enc.str(q.query),
        "parameters" -> q.parameters
      )
    )
    val m = TestSupport.goldenMismatch(
      "phase7a/golden/neptune/query-examples.json",
      CanonicalJson.pretty(wire)
    )
    assert(m.isEmpty, m)
    bound.foreach { q =>
      assert(!q.query.contains("{{"))
      assert(QueryTemplates.writeClauses(q.query).isEmpty)
    }
  }

  test(
    "binding rejects unknown, missing and ill-typed parameters, bad IDs and out-of-range bounds"
  ) {
    val t = QueryTemplates.collaboratorsInWindow
    val good =
      Map("researcherId" -> endpointA, "windowStartYear" -> y2020, "windowEndYear" -> y2022)
    def problems(p: Map[String, WireValue], b: Map[String, Int] = Map("limit" -> 10)) =
      QueryTemplates.bind(t, p, b).left.toOption.getOrElse(Vector.empty).mkString("\n")
    assert(QueryTemplates.bind(t, good, Map("limit" -> 10)).isRight)
    assert(problems(good + ("label" -> Enc.str("Researcher"))).contains("unknown parameter label"))
    assert(problems(good - "windowEndYear").contains("missing parameter windowEndYear"))
    assert(problems(good + ("researcherId" -> Enc.int(7))).contains("expected ResearcherId"))
    assert(
      problems(good + ("researcherId" -> Enc.str("Synthetic Author Alpha")))
        .contains("researcherId")
    )
    assert(problems(good + ("researcherId" -> Enc.str("x' OR 1=1"))).contains("researcherId"))
    assert(problems(good + ("windowStartYear" -> Enc.int(999))).contains("integer year"))
    assert(problems(good + ("windowStartYear" -> Enc.str("2020"))).contains("expected Year"))
    assert(
      problems(good + ("windowStartYear" -> Enc.int(2023)))
        .contains("windowStartYear is after windowEndYear")
    )
    assert(problems(good, Map("limit" -> 0)).contains("limit must be 1 to 100"))
    assert(problems(good, Map("limit" -> 101)).contains("limit must be 1 to 100"))
    assert(problems(good, Map.empty).contains("missing bound limit"))
    assert(problems(good, Map("limit" -> 5, "depth" -> 2)).contains("unknown bound depth"))
  }

  test("path depth is bounded and a path needs two different researchers") {
    val t = QueryTemplates.collaborationPath
    val p = Map(
      "fromResearcherId" -> endpointA,
      "toResearcherId" -> endpointB,
      "windowStartYear" -> y2020,
      "windowEndYear" -> y2022
    )
    assert(
      QueryTemplates
        .bind(t, p, Map("maxDepth" -> 4, "limit" -> 5))
        .left
        .toOption
        .get
        .exists(_.contains("maxDepth must be 1 to 3"))
    )
    assert(
      QueryTemplates
        .bind(t, p + ("toResearcherId" -> endpointA), Map("maxDepth" -> 2, "limit" -> 5))
        .left
        .toOption
        .get
        .contains("a path needs two different researchers")
    )
  }
}
