package scholarchain.storage.common

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.fixture.SyntheticFixture as F

class GraphCountCheckSpec extends AnyFunSuite {

  private def counts(
      researchers: Long = 3,
      works: Long = 3,
      mentions: Long = 6,
      unresolved: Long = 1,
      edges: Long = 1,
      isolated: Long = 1,
      weight: Long = 2
  ): SuppliedGraphCounts =
    SuppliedGraphCounts
      .create(
        researchers,
        works,
        mentions,
        unresolved,
        edges,
        isolated,
        Vector(F.edge.edgeId -> weight)
      )
      .toOption
      .get

  test("the supplied fixture counts agree with the fixture records") {
    assert(GraphCountCheck.problems(F.graphCounts, F.graphInput).isEmpty)
    assert(F.graphCounts == counts())
  }

  test("every supplied count that disagrees is reported by name") {
    val problems =
      GraphCountCheck.problems(counts(researchers = 4, isolated = 0, unresolved = 0), F.graphInput)
    assert(problems.exists(_.startsWith("researcherNodes")))
    assert(problems.exists(_.startsWith("isolatedResearchers")))
    assert(problems.exists(_.startsWith("unresolvedMentions")))
  }

  test(
    "a supplied weight different from jointPublicationCount is reported, and nothing is recomputed"
  ) {
    val problems = GraphCountCheck.problems(counts(weight = 3), F.graphInput)
    assert(problems.exists(_.contains("supplied weight 3")))
  }

  test("an incomplete or unknown supporting-work set is reported") {
    val partial = SupportingWorks(F.edge.edgeId, Vector(F.workId(F.work1)))
    val p1 =
      GraphCountCheck.problems(F.graphCounts, F.graphInput.copy(supportingWorks = Vector(partial)))
    assert(p1.exists(_.contains("1 supporting works")))
    val withoutWork2 = F.graphInput.copy(works = F.works.filterNot(_.workId == F.workId(F.work2)))
    val p2 = GraphCountCheck.problems(counts(works = 2), withoutWork2)
    assert(p2.exists(_.contains("is not in the load")))
    val p3 =
      GraphCountCheck.problems(F.graphCounts, F.graphInput.copy(supportingWorks = Vector.empty))
    assert(p3.exists(_.contains("no supporting-work set")))
  }

  test("a supporting work that does not list both endpoints as accepted authors is reported") {
    val work3 = SupportingWorks(F.edge.edgeId, Vector(F.workId(F.work1), F.workId(F.work3)))
    val problems =
      GraphCountCheck.problems(F.graphCounts, F.graphInput.copy(supportingWorks = Vector(work3)))
    assert(problems.exists(_.contains("does not list both endpoints")))
  }

  test("supplied counts round-trip through their codec, and malformed input is rejected") {
    val text = SuppliedGraphCounts.write(F.graphCounts)
    assert(SuppliedGraphCounts.read(text) == Right(F.graphCounts))
    assert(SuppliedGraphCounts.create(-1, 0, 0, 0, 0, 0, Vector.empty).isLeft)
    val twice = Vector(F.edge.edgeId -> 2L, F.edge.edgeId -> 2L)
    assert(SuppliedGraphCounts.create(0, 0, 0, 0, 0, 0, twice).isLeft)
    assert(
      SuppliedGraphCounts.read(text.replace("\"coauthorEdges\":1", "\"coauthorEdges\":1.5")).isLeft
    )
  }
}
