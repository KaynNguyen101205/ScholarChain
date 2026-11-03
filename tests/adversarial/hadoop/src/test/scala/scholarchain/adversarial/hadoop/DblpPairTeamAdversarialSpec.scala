package scholarchain.adversarial.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

// Coverage item 5, pairs and teams, on real jobs through DblpPipeline.run.
//
// Specification: design section 6 (J07 and J08, pair budget from accepted teams with exact Long
// arithmetic, zero-author and solo teams included as 0, J08 not submitted above maxPairsTotal,
// J08 mappers throw past maxPairsPerTask), section 7 (publication), amendment 7 (no silent
// truncation of teams or pairs). Pair counts are n(n-1)/2, computed by hand below.
class DblpPairTeamAdversarialSpec extends AnyFunSuite {

  private def names(prefix: String, n: Int): Seq[String] =
    (1 to n).map(i => f"$prefix Author $i%04d")

  private def team(key: String, n: Int): String = inproceedings(key, names(key, n), "Team " + key)

  // ---- teams of 0, 1, 2, 3, 5, 100, 101 and 200 -----------------------------------------------

  private val sizes = Vector(0, 1, 2, 3, 5, 100, 101, 200)
  private val teamRecords = sizes.map { n =>
    if (n == 3) inproceedings("pt/3", Seq("Same Name", "Same Name", "Other Name"), "Team pt/3")
    else team(s"pt/$n", n)
  }
  // 0 + 0 + 1 + 3 + 10 + 4950 + 5050 + 19900
  private val expectedPairs = 29914L
  private lazy val teamsRun = runBytes("pairs-teams", utf8(documentText(teamRecords)))

  private def parse[A](codec: WireCodec[A], lines: Vector[String]): Vector[A] =
    lines.map(l => codec.read(l).fold(e => fail(s"$e: $l"), identity))

  test("hand counts: teams, solo and zero-author teams, oversize report, mentions and pairs") {
    val r = teamsRun
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(412L)(r.extract(DblpCounters.Mentions))
    assertResult(8L)(r.team(DblpCounters.Teams))
    assertResult(1L)(r.team(DblpCounters.TeamsZeroAuthor))
    assertResult(1L)(r.team(DblpCounters.TeamsSolo))
    assertResult(2L)(r.team(DblpCounters.OversizeAuthorTeam))
    assertResult(expectedPairs)(r.pairs(DblpCounters.EmittedPair))
    assertResult(0L)(r.pairs(DblpCounters.Duplicate))
    assertResult(Some(TeamFacts(8L, 200L, 19900L, Some(expectedPairs))))(r.result.teamFacts)
    val oversize = parse(PublicationTeam, published(r, JobNames.Team, TeamOutputs.OversizeTeams))
    assertResult(Set("dblp:pt/101", "dblp:pt/200"))(oversize.map(_.workId.value).toSet)
    // A report only: the oversize teams are whole in `teams` too.
    val teams = parse(PublicationTeam, published(r, JobNames.Team, TeamOutputs.Teams))
    assertResult(sizes.map(n => s"dblp:pt/$n" -> n).toMap)(
      teams.map(t => t.workId.value -> t.teamSize).toMap
    )
    teams.foreach(t => assertResult(t.teamSize)(t.mentionIds.size))
  }

  test("every pair is canonical, distinct, and carries its mentions' positions and its team size") {
    val r = teamsRun
    val mentions = parse(AuthorMention, published(r, JobNames.Extract, ExtractOutputs.Mentions))
    assertResult(412)(mentions.size)
    val position = mentions.map(m => m.mentionId -> m.position).toMap
    val pairs = parse(CoauthorPairCandidate, publishedPairLines(r))
    assertResult(expectedPairs.toInt)(pairs.size)
    assertResult(pairs.size)(pairs.map(p => (p.workId, p.mentionIdA, p.mentionIdB)).distinct.size)
    pairs.foreach { p =>
      assert(UnsignedUtf8.compare(p.mentionIdA.value, p.mentionIdB.value) < 0, p)
      assertResult(position(p.mentionIdA))(p.positionA)
      assertResult(position(p.mentionIdB))(p.positionB)
      assertResult(p.workId.value.stripPrefix("dblp:pt/").toInt)(p.teamSize)
    }
    val perWork = pairs.groupBy(_.workId.value).view.mapValues(_.size.toLong).toMap
    sizes.foreach { n =>
      assertResult((n.toLong * (n - 1)) / 2, s"team $n")(perWork.getOrElse(s"dblp:pt/$n", 0L))
    }
    // The repeated name in pt/3 is two mentions, so three pairs.
    assertResult(3)(mentions.count(_.workId.value == "dblp:pt/3"))
  }

  test("authorships: one per mention, in position order, with no identity asserted") {
    val r = teamsRun
    val authorships = parse(AuthorshipRecord, published(r, JobNames.Team, TeamOutputs.Authorships))
    assertResult(412)(authorships.size)
    assert(
      authorships.forall(a =>
        a.researcherId.isEmpty && a.resolution.isEmpty && a.confidence.isEmpty
      )
    )
    val teams = parse(PublicationTeam, published(r, JobNames.Team, TeamOutputs.Teams))
    val byWork = authorships.groupBy(_.workId)
    teams.foreach { t =>
      val own = byWork.getOrElse(t.workId, Vector.empty).sortBy(_.position)
      assertResult(t.mentionIds)(own.map(_.mentionId))
      assertResult((0 until t.teamSize).toVector)(own.map(_.position))
    }
  }

  // ---- bounds -------------------------------------------------------------------------------------

  private def assertNoPublishedPairs(r: Run): Unit = {
    assert(!r.result.pairsPublished, r.describe)
    assert(publishedPairs(r).isLeft, r.describe)
    assert(!Files.exists(r.runDir.resolve(PublicationLayout.RunCompletionFile)))
    measure(
      s"pairs-bound outcome=${r.outcome.wire} detail=${r.result.detail} " +
        s"physicalPairFiles=${physicalPartFiles(r, JobNames.Pairs, PairOutputs.Pairs.directory).size} " +
        s"physicalPairLines=${physicalLines(r, JobNames.Pairs, PairOutputs.Pairs.directory).size} " +
        s"budget=${r.result.teamFacts.flatMap(_.pairBudget)}"
    )
  }

  test("a giant team beyond the design's maxPairsTotal: BOUND_EXCEEDED and J08 never submitted") {
    // 1500 x 1499 / 2 = 1,124,250 > 1,000,000 (R4). Design bounds, no override.
    val r =
      runBytes("pairs-giant", utf8(documentText(Seq(team("pt/giant", 1500), team("pt/two", 2)))))
    assertResult(RunOutcome.BoundExceeded, r.describe)(r.outcome)
    assertResult(4)(r.outcome.exitCode)
    assertResult(Vector(JobNames.Extract, JobNames.Team))(r.result.jobs.map(_.job))
    assert(
      !Files.exists(r.outputDir(JobNames.Pairs)),
      "J08 left output although it was never submitted"
    )
    // The teams are whole, never truncated to fit.
    val teams = parse(PublicationTeam, published(r, JobNames.Team, TeamOutputs.Teams))
    assertResult(Map("dblp:pt/giant" -> 1500, "dblp:pt/two" -> 2))(
      teams.map(t => t.workId.value -> t.teamSize).toMap
    )
    assertNoPublishedPairs(r)
  }

  test("maxPairsTotal: one pair above refuses J08, exactly at the budget passes") {
    // 50 x 49 / 2 = 1225, plus 1 for a team of two: 1226.
    val doc = utf8(documentText(Seq(team("pt/fifty", 50), team("pt/pair", 2))))
    val over =
      runBytes("pairs-total-over", doc, bounds = PipelineBounds.design.copy(maxPairsTotal = 1225L))
    assertResult(RunOutcome.BoundExceeded, over.describe)(over.outcome)
    assert(!over.result.jobs.exists(_.job == JobNames.Pairs))
    assertNoPublishedPairs(over)
    val at =
      runBytes("pairs-total-at", doc, bounds = PipelineBounds.design.copy(maxPairsTotal = 1226L))
    assertResult(RunOutcome.Succeeded, at.describe)(at.outcome)
    assertResult(1226)(publishedPairLines(at).size)
  }

  test("maxPairsPerTask: one team above the per-task bound fails J08 with nothing published") {
    val doc = utf8(documentText(Seq(team("pt/task", 50))))
    val over =
      runBytes("pairs-task-over", doc, bounds = PipelineBounds.design.copy(maxPairsPerTask = 1224L))
    assertResult(RunOutcome.BoundExceeded, over.describe)(over.outcome)
    assert(over.result.jobs.exists(_.job == JobNames.Pairs), "the per-task bound is J08's own")
    assertNoPublishedPairs(over)
    val at =
      runBytes("pairs-task-at", doc, bounds = PipelineBounds.design.copy(maxPairsPerTask = 1225L))
    assertResult(RunOutcome.Succeeded, at.describe)(at.outcome)
    assertResult(1225)(publishedPairLines(at).size)
  }

  test("PairBudget: n(n-1)/2 by hand, exact Long arithmetic, overflow is a breach") {
    assertResult(Vector(0L, 0L, 1L, 3L, 6L, 10L).map(Some(_)))(
      (0 to 5).map(n => PairBudget.pairsOf(n.toLong)).toVector
    )
    assertResult(Some(19900L))(PairBudget.pairsOf(200L))
    // 3037000500 x 3037000499 = 9223372033963249500 fits in a Long; halved, 4611686016981624750.
    assertResult(Some(4611686016981624750L))(PairBudget.pairsOf(3037000500L))
    // 3037000501 x 3037000500 = 9223372040037250500 > Long.MaxValue, so the product overflows.
    assertResult(None)(PairBudget.pairsOf(3037000501L))
    val acc = new PairBudget.Accumulator
    Vector(0L, 1L, 2L, 3L, 5L).foreach(acc.add)
    assertResult(5L)(acc.teamCount)
    assertResult(5L)(acc.largestTeam)
    assertResult(Right(14L))(acc.result(14L))
    assertResult(Left(PairBudget.Breach.AboveLimit(14L, 13L)))(acc.result(13L))
    // Two halves of the largest product still fit; a third overflows the sum.
    val sum = new PairBudget.Accumulator
    sum.add(3037000500L)
    sum.add(3037000500L)
    assertResult(Right(9223372033963249500L))(sum.result(Long.MaxValue))
    sum.add(3037000500L)
    assert(sum.result(Long.MaxValue).isLeft)
  }
}
