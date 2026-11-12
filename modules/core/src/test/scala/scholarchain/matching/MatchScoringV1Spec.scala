package scholarchain.matching

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._
import MatchingFixtures._

/** match-scoring-v1 (DRAFT 2fd7c478...b585): group rows and boundaries, tiers 1 to 3 and the guard
  * precedence, the side-conflict code rule, the worked examples E1 to E16 as complete records, the
  * Left precedence, and the WORK and MENTION weight lattices against section 6 item 2. Every case
  * is SYNTHETIC and derived from the policy text. Shared test source: core and core212.
  */
class MatchScoringV1Spec extends AnyFunSuite {

  private val Stub4 =
    Vector("LLM_ROUTED", "LLM_OFFLINE_STUB_ABSTAIN", "SYNTHETIC_OFFLINE_ADJUDICATION")
  private val StubRules = Vector("L-ROUTED", "L-STUB-ABSTAIN")

  private def scoreText(d: Double): String = WireJson.render(Enc.dbl(d))

  private def expect(
      r: MatchScoringResult,
      outcome: MatchOutcome,
      path: MatchPath,
      rules: Vector[String],
      codes: Vector[String],
      score: Option[String]
  ): Unit = {
    val d = r.decision
    assertResult(outcome, "outcome")(d.outcome)
    assertResult(Some(path), "matchPath")(d.matchPath)
    assertResult(rules, "rulesFired")(d.rulesFired)
    assertResult(codes, "reasonCodes")(d.scoring.reasonCodes)
    assertResult(score, "score")(d.scoring.score.map(scoreText))
    val routed = path == MatchPath.LlmAdjudicated
    assertResult(routed, "adjudicationRef")(d.scoring.adjudicationRef.isDefined)
    assertResult(routed, "adjudication record")(r.adjudication.isDefined)
    val stubModel = if (routed) Some(LlmAdjudicationLabel.StubModelVersion) else None
    val stubPrompt = if (routed) Some(LlmAdjudicationLabel.StubPromptVersion) else None
    assertResult(stubModel)(d.provenance.modelVersion)
    assertResult(stubPrompt)(d.provenance.promptVersion)
    assertResult(Some("match-scoring-v1"))(d.provenance.policyVersion)
    assertResult("MatchDecisionJob")(d.provenance.producer)
    assertResult("match-scoring-v1")(d.decisionPolicyVersion)
    assertResult(Some("match-thresholds-v1"))(d.scoring.thresholdSetVersion)
    // SIDE_ID_CONFLICT occurs exactly once on a side-conflict pair and never otherwise.
    val sideCount = d.scoring.reasonCodes.count(_ == "SIDE_ID_CONFLICT")
    assertResult(if (r.trace.sideConflict) 1 else 0, "SIDE_ID_CONFLICT count")(sideCount)
    // The record round-trips through the canonical line codec.
    val line = ResolutionWire.encodeLine(MatchDecisionV2, d)
    assertResult(Right(d))(MatchDecisionV2.readLine(line))
  }

  private def groupCodes(r: MatchScoringResult): Vector[String] =
    r.trace.groups.flatMap(_.codes)

  // ---- WORK group rows and boundaries --------------------------------------------------------------

  private def titleOf(features: (String, F)*): (Long, Vector[String]) = {
    val g = MatchScoringV1.workTitle(new FeatureView(work(features: _*).features))
    (g.sum, g.codes)
  }

  test("TITLE rows: first row that applies, and the integer J boundaries") {
    assertResult((0L, Vector("TITLE_NO_TOKENS")))(titleOf("title.tokensEqual" -> p(1)))
    assertResult((40L, Vector("TITLE_TOKENS_EQUAL")))(
      titleOf("title.tokensEqual" -> p(1), "title.tokenUnion" -> p(3), "title.tokenInter" -> p(3))
    )
    assertResult((10L, Vector("TITLE_TOKENS_EQUAL_SHORT")))(
      titleOf("title.tokensEqual" -> p(1), "title.tokenUnion" -> p(2), "title.tokenInter" -> p(2))
    )
    def j(i: Long, u: Long) = titleOf("title.tokenInter" -> p(i), "title.tokenUnion" -> p(u))
    assertResult((30L, Vector("TITLE_J_GE_90")))(j(9, 10))
    assertResult((15L, Vector("TITLE_J_GE_70")))(j(89, 100))
    assertResult((15L, Vector("TITLE_J_GE_70")))(j(7, 10))
    assertResult((0L, Vector("TITLE_J_GE_50")))(j(69, 100))
    assertResult((0L, Vector("TITLE_J_GE_50")))(j(5, 10))
    assertResult((-20L, Vector("TITLE_J_GE_30")))(j(49, 100))
    assertResult((-20L, Vector("TITLE_J_GE_30")))(j(3, 10))
    assertResult((-40L, Vector("TITLE_J_LT_30")))(j(29, 100))
    assertResult((-40L, Vector("TITLE_J_LT_30")))(j(0, 7))
  }

  test("YEAR rows, absent-status rule: a missing year is YEAR_ABSENT, never agreement") {
    def y(v: F) =
      MatchScoringV1.workYear(new FeatureView(work("year.distance" -> v).features))
    assertResult((0L, Vector("YEAR_ABSENT")))((y(mb).sum, y(mb).codes))
    assertResult(Vector("YEAR_ABSENT"))(y(ml).codes)
    assertResult(Vector("YEAR_ABSENT"))(y(mr).codes)
    assertResult((10L, true))((y(p(0)).sum, y(p(0)).named))
    assertResult((3L, false))((y(p(1)).sum, y(p(1)).named))
    assertResult(-5L)(y(p(2)).sum)
    assertResult(-20L)(y(p(3)).sum)
    assertResult(Vector("YEAR_DIST_GE_3"))(y(p(40)).codes)
  }

  test("AUTHORS parts: first author, author-key J boundaries, team size with the zero-count rule") {
    def a(features: (String, F)*) =
      MatchScoringV1.workAuthors(new FeatureView(work(features: _*).features))
    def keys(i: Long, u: Long) =
      a("authors.keyInter" -> p(i), "authors.keyUnion" -> p(u)).codes(1)
    assertResult("AUTHOR_KEYS_NONE")(keys(0, 0))
    assertResult("AUTHOR_J_GE_80")(keys(8, 10))
    assertResult("AUTHOR_J_GE_50")(keys(79, 100))
    assertResult("AUTHOR_J_GE_50")(keys(5, 10))
    assertResult("AUTHOR_J_GE_20")(keys(49, 100))
    assertResult("AUTHOR_J_GE_20")(keys(2, 10))
    assertResult("AUTHOR_J_LT_20")(keys(19, 100))
    def team(l: Long, r: Long) =
      a("authors.countLeft" -> p(l), "authors.countRight" -> p(r)).codes(2)
    assertResult("TEAM_SIZE_UNKNOWN")(team(0, 0))
    assertResult("TEAM_SIZE_UNKNOWN")(team(0, 5))
    assertResult("TEAM_SIZE_UNKNOWN")(team(5, 0))
    assertResult("TEAM_SIZE_EQUAL")(team(4, 4))
    assertResult("TEAM_SIZE_NEAR")(team(4, 5))
    assertResult("TEAM_SIZE_NEAR")(team(6, 4))
    assertResult("TEAM_SIZE_FAR")(team(4, 7))
    val first = Vector(p(1) -> 10L, p(0) -> -10L, mb -> 0L, ml -> 0L)
    first.foreach { case (v, w) =>
      assertResult(w)(a("authors.firstFamilyEqual" -> v).sum)
    }
    // Sum and the named-row condition: two weak hints reach G_S and do not support (E13).
    val weak = a(
      "authors.keyInter" -> p(2),
      "authors.keyUnion" -> p(3),
      "authors.countLeft" -> p(3),
      "authors.countRight" -> p(3)
    )
    assertResult((10L, false, false))((weak.sum, weak.named, weak.supports))
    // A named row pulled below G_S does not support.
    val pulled = a(
      "authors.firstFamilyEqual" -> p(1),
      "authors.keyInter" -> p(1),
      "authors.keyUnion" -> p(4),
      "authors.countLeft" -> p(3),
      "authors.countRight" -> p(4)
    )
    assertResult((5L, true, false))((pulled.sum, pulled.named, pulled.supports))
  }

  // ---- MENTION group rows ----------------------------------------------------------------------------

  private def nameOf(features: (String, F)*): (Long, String) = {
    val g = MatchScoringV1.mentionName(new FeatureView(mention(features: _*).features))
    (g.sum, g.codes.head)
  }

  test("NAME rows in order, with the precedence of the incompatibility rows") {
    assertResult((0L, "FAMILY_ABSENT"))(
      nameOf("name.familyEqual" -> ml, "name.foldedEqual" -> p(1))
    )
    assertResult((-25L, "FAMILY_EQUAL_GIVEN_DIFFERENT"))(
      nameOf("name.familyEqual" -> p(1), "name.firstGivenEqual" -> p(0), "name.foldedEqual" -> p(1))
    )
    assertResult((-25L, "FAMILY_EQUAL_INITIALS_INCOMPATIBLE"))(
      nameOf("name.familyEqual" -> p(1), "name.initialsCompatible" -> p(0))
    )
    assertResult((25L, "NAME_FOLDED_EQUAL"))(
      nameOf("name.familyEqual" -> p(1), "name.foldedEqual" -> p(1))
    )
    assertResult((25L, "FAMILY_AND_GIVEN_EQUAL"))(
      nameOf("name.familyEqual" -> p(1), "name.firstGivenEqual" -> p(1))
    )
    assertResult((12L, "FAMILY_EQUAL_INITIALS_COMPATIBLE"))(
      nameOf("name.familyEqual" -> p(1), "name.initialsCompatible" -> p(1))
    )
    assertResult((5L, "FAMILY_EQUAL_ONLY"))(nameOf("name.familyEqual" -> p(1)))
    assertResult((5L, "FAMILY_EDIT_1"))(
      nameOf("name.familyEqual" -> p(0), "name.familyEditDistance" -> p(1))
    )
    // FAMILY_EDIT_1 refuses initials that disagree, and a NOT_APPLICABLE distance fails it.
    assertResult((-30L, "FAMILY_DIFFERENT"))(
      nameOf(
        "name.familyEqual" -> p(0),
        "name.familyEditDistance" -> p(1),
        "name.initialsCompatible" -> p(0)
      )
    )
    assertResult((-30L, "FAMILY_DIFFERENT"))(
      nameOf("name.familyEqual" -> p(0), "name.familyEditDistance" -> na)
    )
    assertResult((-30L, "FAMILY_DIFFERENT"))(
      nameOf("name.familyEqual" -> p(0), "name.familyEditDistance" -> p(2))
    )
  }

  private def contextOf(features: (String, F)*): (Long, Vector[String], Vector[String]) = {
    val f = new FeatureView(mention(features: _*).features)
    val wc = MatchScoringV1.mentionWorkContext(f)
    (wc.sum, wc.codes, MatchScoringV1.mentionCoauthor(f).codes)
  }

  test("WORK_CONTEXT: S = DOI, S = TITLE and its four conditions, and the position rows") {
    assertResult((30L, Vector("SAME_WORK_DOI", "SAME_POSITION"), Vector("COAUTHOR_SUBSUMED")))(
      contextOf("work.exactIdShared" -> p(1), "coauthor.keyInter" -> p(3))
    )
    assertResult((15L, Vector("SAME_WORK_DOI", "DIFFERENT_POSITION"), Vector("COAUTHOR_SUBSUMED")))(
      contextOf("work.exactIdShared" -> p(1), "position.right" -> p(2))
    )
    val title = Seq(
      "work.titleTokenInter" -> p(3),
      "work.titleTokenUnion" -> p(3),
      "work.yearDistance" -> p(1)
    )
    assertResult((25L, Vector("SAME_WORK_TITLE", "SAME_POSITION"), Vector("COAUTHOR_SUBSUMED")))(
      contextOf(title: _*)
    )
    assertResult(Vector("SAME_WORK_TITLE", "DIFFERENT_POSITION"))(
      contextOf((title :+ ("work.exactIdShared" -> ml)) :+ ("position.left" -> p(4)): _*)._2
    )
    val none = Vector("DIFFERENT_OR_UNKNOWN_WORK")
    // exactIdShared = 0 stops S = TITLE; so do a short union, a year distance of 2, a missing
    // year, and a J below 9/10.
    assertResult(none)(contextOf((title :+ ("work.exactIdShared" -> p(0))): _*)._2)
    assertResult(none)(
      contextOf("work.titleTokenInter" -> p(2), "work.titleTokenUnion" -> p(2))._2
    )
    assertResult(none)(contextOf((title :+ ("work.yearDistance" -> p(2))): _*)._2)
    assertResult(none)(contextOf((title :+ ("work.yearDistance" -> mb)): _*)._2)
    assertResult(none)(
      contextOf(
        "work.titleTokenInter" -> p(89),
        "work.titleTokenUnion" -> p(100),
        "work.yearDistance" -> p(0)
      )._2
    )
    assertResult(Vector("SAME_WORK_TITLE", "SAME_POSITION"))(
      contextOf(
        "work.titleTokenInter" -> p(9),
        "work.titleTokenUnion" -> p(10),
        "work.yearDistance" -> p(0)
      )._2
    )
  }

  test("COAUTHOR rows apply only when S = none") {
    def co(features: (String, F)*) = contextOf(features: _*)._3
    assertResult(Vector("COAUTHOR_ABSENT"))(co("coauthor.keyInter" -> ml))
    assertResult(Vector("COAUTHOR_GE_3"))(
      co("coauthor.keyInter" -> p(7), "coauthor.keyUnion" -> p(9))
    )
    assertResult(Vector("COAUTHOR_2"))(co("coauthor.keyInter" -> p(2), "coauthor.keyUnion" -> p(9)))
    assertResult(Vector("COAUTHOR_1"))(co("coauthor.keyInter" -> p(1), "coauthor.keyUnion" -> p(9)))
    assertResult(Vector("COAUTHOR_NONE_OF_MANY"))(
      co("coauthor.keyInter" -> p(0), "coauthor.keyUnion" -> p(4))
    )
    assertResult(Vector("COAUTHOR_NONE"))(
      co("coauthor.keyInter" -> p(0), "coauthor.keyUnion" -> p(3))
    )
    assertResult(Vector("COAUTHOR_NONE"))(
      co("coauthor.keyInter" -> p(0), "coauthor.keyUnion" -> mb)
    )
  }

  // ---- tier 3 table order and the thresholds ---------------------------------------------------------

  test("tier 3: thresholds T_A = 38, T_L = 9, T_R = -9 and the guard order") {
    import MatchScoringV1.tier3
    assertResult("P-ACCEPT")(tier3(38, 2, false, false)._1)
    assertResult("P-LLM-BAND")(tier3(37, 2, false, false)._1)
    assertResult("P-LLM-BAND")(tier3(9, 3, false, false)._1)
    assertResult("P-UNRESOLVED-BAND")(tier3(8, 3, false, false)._1)
    assertResult("P-UNRESOLVED-BAND")(tier3(-8, 0, false, false)._1)
    assertResult("P-REJECT")(tier3(-9, 3, true, true)._1)
    assertResult(Some(MatchOutcome.Rejected))(tier3(-9, 0, false, false)._2)
    assertResult(Some(MatchOutcome.Unresolved))(tier3(0, 0, false, false)._2)
    assertResult(Some("EVIDENCE_NEAR_NEUTRAL"))(tier3(0, 0, false, false)._3)
    // Several guards: the first in table order decides.
    assertResult(("P-SINGLE-GROUP-GUARD", None, Some("SINGLE_GROUP_EVIDENCE")))(
      tier3(80, 1, true, true)
    )
    assertResult(("P-SIDE-CONFLICT-GUARD", None, None))(tier3(80, 2, true, true))
    assertResult(("P-SAME-WORK-POSITION-GUARD", None, Some("SAME_WORK_POSITION_GUARD")))(
      tier3(38, 3, false, true)
    )
    assertResult(Some(MatchOutcome.Accepted))(tier3(55, 3, false, false)._2)
    assertResult(None)(tier3(37, 3, false, false)._2)
  }

  // ---- worked examples E1 to E16 as complete records ------------------------------------------------

  private val e1 = work(
    "exactId.doiShared" -> p(1),
    "exactId.doiDisjoint" -> p(0),
    "title.tokensEqual" -> p(1),
    "title.tokenInter" -> p(6),
    "title.tokenUnion" -> p(6),
    "year.distance" -> p(0),
    "authors.firstFamilyEqual" -> p(1),
    "authors.keyInter" -> p(3),
    "authors.keyUnion" -> p(3),
    "authors.countLeft" -> p(3),
    "authors.countRight" -> p(3)
  )

  private val authors30 = Vector(
    "authors.firstFamilyEqual" -> p(1),
    "authors.keyInter" -> p(3),
    "authors.keyUnion" -> p(3),
    "authors.countLeft" -> p(3),
    "authors.countRight" -> p(3)
  )
  private val authorCodes30 = Vector("FIRST_FAMILY_EQUAL", "AUTHOR_J_GE_80", "TEAM_SIZE_EQUAL")

  test("E1: shared DOI, corroborated: ACCEPTED EXACT_ID 0.9961") {
    expect(
      decide(e1),
      MatchOutcome.Accepted,
      MatchPath.ExactId,
      Vector("X-W-DOI-SHARED"),
      Vector("TITLE_TOKENS_EQUAL", "YEAR_DIST_0") ++ authorCodes30 ++
        Vector("DOI_SHARED", "POINTS=80"),
      Some("0.9961")
    )
  }

  test("E2: shared DOI, TITLE = -40 and W = -30: CONFLICT, score null") {
    val c = work(
      Vector(
        "exactId.doiShared" -> p(1),
        "exactId.doiDisjoint" -> p(0),
        "title.tokensEqual" -> p(0),
        "title.tokenInter" -> p(1),
        "title.tokenUnion" -> p(9),
        "year.distance" -> p(4)
      ) ++ authors30: _*
    )
    expect(
      decide(c),
      MatchOutcome.Conflict,
      MatchPath.ExactId,
      Vector("X-W-DOI-SHARED-UNCORROBORATED"),
      Vector("TITLE_J_LT_30", "YEAR_DIST_GE_3") ++ authorCodes30 ++
        Vector("DOI_SHARED", "ID_SAME_EVIDENCE_DIFFERENT", "POINTS=-30"),
      None
    )
  }

  test("E3: disjoint DOIs with W = 73: CONFLICT (preprint vs published)") {
    val c = work(
      Vector(
        "exactId.doiShared" -> p(0),
        "exactId.doiDisjoint" -> p(1),
        "title.tokensEqual" -> p(1),
        "title.tokenInter" -> p(7),
        "title.tokenUnion" -> p(7),
        "year.distance" -> p(1)
      ) ++ authors30: _*
    )
    expect(
      decide(c),
      MatchOutcome.Conflict,
      MatchPath.ExactId,
      Vector("X-W-DOI-DISJOINT-CONTRADICTED"),
      Vector("TITLE_TOKENS_EQUAL", "YEAR_DIST_1") ++ authorCodes30 ++
        Vector("DOI_DISJOINT", "ID_DIFFERENT_EVIDENCE_SAME", "POINTS=73"),
      None
    )
  }

  private val e4 = work(
    "exactId.doiShared" -> mr,
    "exactId.doiDisjoint" -> mr,
    "title.tokensEqual" -> p(1),
    "title.tokenInter" -> p(5),
    "title.tokenUnion" -> p(5),
    "year.distance" -> p(0),
    "authors.firstFamilyEqual" -> p(1),
    "authors.keyInter" -> p(4),
    "authors.keyUnion" -> p(4),
    "authors.countLeft" -> p(4),
    "authors.countRight" -> p(4)
  )

  test("E4 complete record: tier 2 D-W-TITLE-YEAR-AUTHORS, W = 80") {
    val r = decide(e4)
    expect(
      r,
      MatchOutcome.Accepted,
      MatchPath.DeterministicBibliographic,
      Vector("D-W-TITLE-YEAR-AUTHORS"),
      Vector(
        "TITLE_TOKENS_EQUAL",
        "YEAR_DIST_0",
        "FIRST_FAMILY_EQUAL",
        "AUTHOR_J_GE_80",
        "TEAM_SIZE_EQUAL",
        "DOI_ABSENT",
        "TITLE_YEAR_AUTHORS_EXACT",
        "POINTS=80"
      ),
      Some("0.9961")
    )
    assertResult(None)(r.decision.scoring.adjudicationRef)
  }

  test("E5 complete record: P-LLM-BAND then the stub, score null") {
    val c = work(
      "title.tokensEqual" -> p(1),
      "title.tokenInter" -> p(5),
      "title.tokenUnion" -> p(5),
      "year.distance" -> p(0),
      "authors.firstFamilyEqual" -> p(0),
      "authors.keyInter" -> p(0),
      "authors.keyUnion" -> p(5),
      "authors.countLeft" -> p(2),
      "authors.countRight" -> p(6)
    )
    expect(
      decide(c),
      MatchOutcome.Unresolved,
      MatchPath.LlmAdjudicated,
      Vector("P-LLM-BAND") ++ StubRules,
      Vector(
        "TITLE_TOKENS_EQUAL",
        "YEAR_DIST_0",
        "FIRST_FAMILY_DIFFERENT",
        "AUTHOR_J_LT_20",
        "TEAM_SIZE_FAR",
        "DOI_ABSENT"
      ) ++ Stub4 :+ "POINTS=10",
      None
    )
  }

  private val e6 = mention(
    "exactId.orcidShared" -> mb,
    "exactId.orcidDisjoint" -> mb,
    "work.exactIdShared" -> p(1),
    "position.left" -> p(2),
    "position.right" -> p(2),
    "teamSize.left" -> p(5),
    "teamSize.right" -> p(5),
    "name.familyEqual" -> p(1),
    "name.foldedEqual" -> p(0),
    "name.initialsCompatible" -> p(1),
    "name.firstGivenEqual" -> na
  )

  test("E6: tier 2 D-M-SAME-WORK-SLOT-NAME, W = 42, 0.9484") {
    expect(
      decide(e6),
      MatchOutcome.Accepted,
      MatchPath.DeterministicBibliographic,
      Vector("D-M-SAME-WORK-SLOT-NAME"),
      Vector(
        "FAMILY_EQUAL_INITIALS_COMPATIBLE",
        "SAME_WORK_DOI",
        "SAME_POSITION",
        "COAUTHOR_SUBSUMED",
        "ORCID_ABSENT",
        "SAME_WORK_SAME_SLOT_NAME",
        "POINTS=42"
      ),
      Some("0.9484")
    )
  }

  private val fullName = Vector(
    "name.familyEqual" -> p(1),
    "name.firstGivenEqual" -> p(1),
    "name.initialsCompatible" -> p(1),
    "name.foldedEqual" -> p(1)
  )

  test("E7: P-ACCEPT with two supporting groups (NAME 25, COAUTHOR 18), W = 43") {
    val c = mention(
      Vector(
        "work.exactIdShared" -> mb,
        "work.titleTokenInter" -> p(2),
        "work.titleTokenUnion" -> p(11),
        "work.yearDistance" -> p(2),
        "coauthor.keyInter" -> p(2),
        "coauthor.keyUnion" -> p(5)
      ) ++ fullName: _*
    )
    expect(
      decide(c),
      MatchOutcome.Accepted,
      MatchPath.Probabilistic,
      Vector("P-ACCEPT"),
      Vector(
        "NAME_FOLDED_EQUAL",
        "DIFFERENT_OR_UNKNOWN_WORK",
        "COAUTHOR_2",
        "ORCID_ABSENT",
        "POINTS=43"
      ),
      Some("0.9517")
    )
  }

  test("E8: P-LLM-BAND, W = 20, under the stub") {
    val c = mention(
      Vector(
        "work.exactIdShared" -> p(0),
        "coauthor.keyInter" -> p(0),
        "coauthor.keyUnion" -> p(6)
      ) ++ fullName: _*
    )
    expect(
      decide(c),
      MatchOutcome.Unresolved,
      MatchPath.LlmAdjudicated,
      Vector("P-LLM-BAND") ++ StubRules,
      Vector(
        "NAME_FOLDED_EQUAL",
        "DIFFERENT_OR_UNKNOWN_WORK",
        "COAUTHOR_NONE_OF_MANY",
        "ORCID_ABSENT"
      ) ++ Stub4 :+ "POINTS=20",
      None
    )
  }

  test("E9: P-REJECT, W = -15, 0.2612") {
    val c = mention(
      "work.exactIdShared" -> p(1),
      "position.left" -> p(0),
      "position.right" -> p(3),
      "name.familyEqual" -> p(0),
      "name.foldedEqual" -> p(0),
      "name.familyEditDistance" -> p(5)
    )
    expect(
      decide(c),
      MatchOutcome.Rejected,
      MatchPath.Probabilistic,
      Vector("P-REJECT"),
      Vector(
        "FAMILY_DIFFERENT",
        "SAME_WORK_DOI",
        "DIFFERENT_POSITION",
        "COAUTHOR_SUBSUMED",
        "ORCID_ABSENT",
        "POINTS=-15"
      ),
      Some("0.2612")
    )
  }

  test("E10: shared ORCID with NAME = -30: CONFLICT X-M-ORCID-SHARED-NAME-INCOMPATIBLE") {
    val c = mention(
      "exactId.orcidShared" -> p(1),
      "exactId.orcidDisjoint" -> p(0),
      "name.familyEqual" -> p(0),
      "name.foldedEqual" -> p(0),
      "name.familyEditDistance" -> p(4),
      "work.exactIdShared" -> p(1),
      "position.left" -> p(1),
      "position.right" -> p(1)
    )
    expect(
      decide(c),
      MatchOutcome.Conflict,
      MatchPath.ExactId,
      Vector("X-M-ORCID-SHARED-NAME-INCOMPATIBLE"),
      Vector(
        "FAMILY_DIFFERENT",
        "SAME_WORK_DOI",
        "SAME_POSITION",
        "COAUTHOR_SUBSUMED",
        "ORCID_SHARED",
        "ID_SAME_EVIDENCE_DIFFERENT",
        "POINTS=0"
      ),
      None
    )
  }

  private val e11 = work(
    "title.tokensEqual" -> p(1),
    "title.tokenInter" -> p(3),
    "title.tokenUnion" -> p(3),
    "year.distance" -> ml
  )

  test("E11: one supporting group: P-SINGLE-GROUP-GUARD then the stub, W = 40") {
    expect(
      decide(e11),
      MatchOutcome.Unresolved,
      MatchPath.LlmAdjudicated,
      Vector("P-SINGLE-GROUP-GUARD") ++ StubRules,
      Vector(
        "TITLE_TOKENS_EQUAL",
        "YEAR_ABSENT",
        "FIRST_FAMILY_ABSENT",
        "AUTHOR_KEYS_NONE",
        "TEAM_SIZE_UNKNOWN",
        "DOI_ABSENT",
        "SINGLE_GROUP_EVIDENCE"
      ) ++ Stub4 :+ "POINTS=40",
      None
    )
  }

  private val e12 = mention(
    Vector(
      "work.exactIdShared" -> p(1),
      "position.left" -> p(1),
      "position.right" -> p(3)
    ) ++ fullName: _*
  )

  test("E12: same work, different positions: P-SAME-WORK-POSITION-GUARD, W = 40") {
    val r = decide(e12)
    assertResult(2)(r.trace.supportingGroups)
    expect(
      r,
      MatchOutcome.Unresolved,
      MatchPath.LlmAdjudicated,
      Vector("P-SAME-WORK-POSITION-GUARD") ++ StubRules,
      Vector(
        "NAME_FOLDED_EQUAL",
        "SAME_WORK_DOI",
        "DIFFERENT_POSITION",
        "COAUTHOR_SUBSUMED",
        "ORCID_ABSENT",
        "SAME_WORK_POSITION_GUARD"
      ) ++ Stub4 :+ "POINTS=40",
      None
    )
  }

  test("E13 complete record: weak AUTHORS hints do not support; single-group guard, W = 50") {
    val c = work(
      "exactId.doiShared" -> mb,
      "exactId.doiDisjoint" -> mb,
      "title.tokensEqual" -> p(1),
      "title.tokenInter" -> p(5),
      "title.tokenUnion" -> p(5),
      "year.distance" -> mb,
      "authors.firstFamilyEqual" -> ml,
      "authors.keyInter" -> p(2),
      "authors.keyUnion" -> p(3),
      "authors.countLeft" -> p(3),
      "authors.countRight" -> p(3)
    )
    val r = decide(c)
    assertResult(1)(r.trace.supportingGroups)
    expect(
      r,
      MatchOutcome.Unresolved,
      MatchPath.LlmAdjudicated,
      Vector("P-SINGLE-GROUP-GUARD", "L-ROUTED", "L-STUB-ABSTAIN"),
      Vector(
        "TITLE_TOKENS_EQUAL",
        "YEAR_ABSENT",
        "FIRST_FAMILY_ABSENT",
        "AUTHOR_J_GE_50",
        "TEAM_SIZE_EQUAL",
        "DOI_ABSENT",
        "SINGLE_GROUP_EVIDENCE",
        "LLM_ROUTED",
        "LLM_OFFLINE_STUB_ABSTAIN",
        "SYNTHETIC_OFFLINE_ADJUDICATION",
        "POINTS=50"
      ),
      None
    )
  }

  test("E14: AUTHOR_J_GE_80 with a different first author supports: P-ACCEPT, W = 43") {
    val c = work(
      "title.tokensEqual" -> p(0),
      "title.tokenInter" -> p(9),
      "title.tokenUnion" -> p(10),
      "year.distance" -> p(1),
      "authors.firstFamilyEqual" -> p(0),
      "authors.keyInter" -> p(4),
      "authors.keyUnion" -> p(5),
      "authors.countLeft" -> p(5),
      "authors.countRight" -> p(5)
    )
    expect(
      decide(c),
      MatchOutcome.Accepted,
      MatchPath.Probabilistic,
      Vector("P-ACCEPT"),
      Vector(
        "TITLE_J_GE_90",
        "YEAR_DIST_1",
        "FIRST_FAMILY_DIFFERENT",
        "AUTHOR_J_GE_80",
        "TEAM_SIZE_EQUAL",
        "DOI_ABSENT",
        "POINTS=43"
      ),
      Some("0.9517")
    )
  }

  test("E15 complete record: a side conflict in the band carries SIDE_ID_CONFLICT in part (2)") {
    val c = work(
      "exactId.conflictsLeft" -> p(1),
      "exactId.conflictsRight" -> p(0),
      "title.tokensEqual" -> p(0),
      "title.tokenInter" -> p(7),
      "title.tokenUnion" -> p(10),
      "year.distance" -> p(0),
      "authors.firstFamilyEqual" -> p(1),
      "authors.keyInter" -> p(1),
      "authors.keyUnion" -> p(4),
      "authors.countLeft" -> p(3),
      "authors.countRight" -> p(3)
    )
    expect(
      decide(c),
      MatchOutcome.Unresolved,
      MatchPath.LlmAdjudicated,
      Vector("P-LLM-BAND", "L-ROUTED", "L-STUB-ABSTAIN"),
      Vector(
        "TITLE_J_GE_70",
        "YEAR_DIST_0",
        "FIRST_FAMILY_EQUAL",
        "AUTHOR_J_GE_20",
        "TEAM_SIZE_EQUAL",
        "DOI_ABSENT",
        "SIDE_ID_CONFLICT",
        "LLM_ROUTED",
        "LLM_OFFLINE_STUB_ABSTAIN",
        "SYNTHETIC_OFFLINE_ADJUDICATION",
        "POINTS=35"
      ),
      None
    )
  }

  test("E16 complete record: a side conflict on a rejection, 0.0812") {
    val c = mention(
      "exactId.orcidShared" -> mb,
      "exactId.orcidDisjoint" -> mb,
      "exactId.conflictsLeft" -> p(0),
      "exactId.conflictsRight" -> p(2),
      "work.exactIdShared" -> p(0),
      "name.familyEqual" -> p(0),
      "name.foldedEqual" -> p(0),
      "name.familyEditDistance" -> p(6),
      "name.initialsCompatible" -> p(1),
      "coauthor.keyInter" -> p(0),
      "coauthor.keyUnion" -> p(5)
    )
    expect(
      decide(c),
      MatchOutcome.Rejected,
      MatchPath.Probabilistic,
      Vector("P-REJECT"),
      Vector(
        "FAMILY_DIFFERENT",
        "DIFFERENT_OR_UNKNOWN_WORK",
        "COAUTHOR_NONE_OF_MANY",
        "ORCID_ABSENT",
        "SIDE_ID_CONFLICT",
        "POINTS=-35"
      ),
      Some("0.0812")
    )
  }

  // ---- the side-conflict code rule in every tier ----------------------------------------------------

  private def withConflict(c: MatchCandidate, kindWork: Boolean): MatchCandidate = {
    val values = c.features.map(f => f.name -> ((f.status, f.value): F)).toMap +
      ("exactId.conflictsRight" -> p(1))
    if (kindWork) work(values.toSeq: _*) else mention(values.toSeq: _*)
  }

  test("side conflict: tier-1 shared rows carry the code once, as their own last code") {
    val r = decide(withConflict(e1, kindWork = true))
    expect(
      r,
      MatchOutcome.Conflict,
      MatchPath.ExactId,
      Vector("X-W-DOI-SHARED-SIDE-CONFLICT"),
      Vector("TITLE_TOKENS_EQUAL", "YEAR_DIST_0") ++ authorCodes30 ++
        Vector("DOI_SHARED", "SIDE_ID_CONFLICT", "POINTS=80"),
      None
    )
    val m = mention(
      Vector("exactId.orcidShared" -> p(1), "exactId.conflictsLeft" -> p(3)) ++ fullName: _*
    )
    assertResult(Vector("X-M-ORCID-SHARED-SIDE-CONFLICT"))(decide(m).decision.rulesFired)
    assertResult(Vector("ORCID_SHARED", "SIDE_ID_CONFLICT", "POINTS=25"))(
      decide(m).decision.scoring.reasonCodes.drop(3)
    )
  }

  test("side conflict: the tier-1 disjoint rows are followed by SIDE_ID_CONFLICT") {
    val rejected = work(
      "exactId.doiDisjoint" -> p(1),
      "exactId.doiShared" -> p(0),
      "exactId.conflictsLeft" -> p(1)
    )
    val r = decide(rejected)
    assertResult(Vector("X-W-DOI-DISJOINT"))(r.decision.rulesFired)
    assertResult(MatchOutcome.Rejected)(r.decision.outcome)
    assertResult(Vector("DOI_DISJOINT", "SIDE_ID_CONFLICT", "POINTS=0"))(
      r.decision.scoring.reasonCodes.drop(5)
    )
    val contradicted = decide(
      work(
        Vector(
          "exactId.doiDisjoint" -> p(1),
          "exactId.conflictsRight" -> p(2),
          "title.tokensEqual" -> p(1),
          "title.tokenInter" -> p(4),
          "title.tokenUnion" -> p(4),
          "year.distance" -> p(0)
        ) ++ authors30: _*
      )
    )
    assertResult(Vector("X-W-DOI-DISJOINT-CONTRADICTED"))(contradicted.decision.rulesFired)
    assertResult(
      Vector("DOI_DISJOINT", "ID_DIFFERENT_EVIDENCE_SAME", "SIDE_ID_CONFLICT", "POINTS=80")
    )(contradicted.decision.scoring.reasonCodes.drop(5))
    val orcid = decide(
      mention(
        "exactId.orcidDisjoint" -> p(1),
        "exactId.conflictsLeft" -> p(1),
        "name.familyEqual" -> p(0)
      )
    )
    assertResult(Vector("X-M-ORCID-DISJOINT"))(orcid.decision.rulesFired)
    assertResult(Vector("ORCID_DISJOINT", "SIDE_ID_CONFLICT", "POINTS=-30"))(
      orcid.decision.scoring.reasonCodes.drop(3)
    )
  }

  test("side conflict: tier 2 never decides; P-SIDE-CONFLICT-GUARD writes no part-(4) code") {
    val r = decide(withConflict(e4, kindWork = true))
    expect(
      r,
      MatchOutcome.Unresolved,
      MatchPath.LlmAdjudicated,
      Vector("P-SIDE-CONFLICT-GUARD") ++ StubRules,
      Vector(
        "TITLE_TOKENS_EQUAL",
        "YEAR_DIST_0",
        "FIRST_FAMILY_EQUAL",
        "AUTHOR_J_GE_80",
        "TEAM_SIZE_EQUAL",
        "DOI_ABSENT",
        "SIDE_ID_CONFLICT"
      ) ++ Stub4 :+ "POINTS=80",
      None
    )
    val m = decide(withConflict(e6, kindWork = false))
    assertResult(Vector("P-SIDE-CONFLICT-GUARD", "L-ROUTED", "L-STUB-ABSTAIN"))(
      m.decision.rulesFired
    )
  }

  test("side conflict with several guards: the first in table order decides, the code stays once") {
    val single = decide(withConflict(e11, kindWork = true))
    assertResult("P-SINGLE-GROUP-GUARD")(single.decision.rulesFired.head)
    assertResult(Vector("DOI_ABSENT", "SIDE_ID_CONFLICT", "SINGLE_GROUP_EVIDENCE"))(
      single.decision.scoring.reasonCodes.slice(5, 8)
    )
    val position = decide(withConflict(e12, kindWork = false))
    assertResult("P-SIDE-CONFLICT-GUARD")(position.decision.rulesFired.head)
    assertResult(Vector("ORCID_ABSENT", "SIDE_ID_CONFLICT", "LLM_ROUTED"))(
      position.decision.scoring.reasonCodes.slice(4, 7)
    )
  }

  test("a pair without a side conflict never carries SIDE_ID_CONFLICT, whatever decides it") {
    Vector(e1, e4, e6, e11, e12).foreach { c =>
      assert(!decide(c).decision.scoring.reasonCodes.contains("SIDE_ID_CONFLICT"))
    }
  }

  // ---- the remaining tier-1 rows and P-UNRESOLVED-BAND ---------------------------------------------

  test("tier 1: shared ORCID accepted, uncomparable, and corroborated only by a name") {
    val accepted = decide(mention(Vector("exactId.orcidShared" -> p(1)) ++ fullName: _*))
    expect(
      accepted,
      MatchOutcome.Accepted,
      MatchPath.ExactId,
      Vector("X-M-ORCID-SHARED"),
      Vector(
        "NAME_FOLDED_EQUAL",
        "DIFFERENT_OR_UNKNOWN_WORK",
        "COAUTHOR_ABSENT",
        "ORCID_SHARED",
        "POINTS=25"
      ),
      Some("0.8498") // the 181-value table, W = 25
    )
    val uncomparable = decide(mention("exactId.orcidShared" -> p(1)))
    expect(
      uncomparable,
      MatchOutcome.Unresolved,
      MatchPath.ExactId,
      Vector("X-M-ORCID-SHARED-NAME-UNCOMPARABLE"),
      Vector(
        "FAMILY_ABSENT",
        "DIFFERENT_OR_UNKNOWN_WORK",
        "COAUTHOR_ABSENT",
        "ORCID_SHARED",
        "NAME_NOT_COMPARABLE",
        "POINTS=0"
      ),
      None
    )
    // The weak FAMILY_EQUAL_ONLY name (+5) is enough for X-M-ORCID-SHARED (NAME > 0).
    assertResult(Vector("X-M-ORCID-SHARED"))(
      decide(mention("exactId.orcidShared" -> p(1), "name.familyEqual" -> p(1))).decision.rulesFired
    )
  }

  test("tier 1: disjoint ORCIDs: CONFLICT at W = 25, REJECTED at W = 5") {
    val conflict = decide(
      mention(
        Vector(
          "exactId.orcidDisjoint" -> p(1),
          "coauthor.keyInter" -> p(0),
          "coauthor.keyUnion" -> p(0)
        ) ++ fullName: _*
      )
    )
    assertResult(25L)(conflict.trace.w)
    assertResult(Vector("X-M-ORCID-DISJOINT-CONTRADICTED"))(conflict.decision.rulesFired)
    assertResult(MatchOutcome.Conflict)(conflict.decision.outcome)
    val rejected = decide(
      mention("exactId.orcidDisjoint" -> p(1), "name.familyEqual" -> p(1))
    )
    assertResult(5L)(rejected.trace.w)
    assertResult(Vector("X-M-ORCID-DISJOINT"))(rejected.decision.rulesFired)
    // The 181-value table, W = 5.
    assertResult(Some("0.5858"))(rejected.decision.scoring.score.map(scoreText))
  }

  // ---- tier-1 corroboration clauses, one at a time (record 674 finding 1) --------------------------
  //
  // Each clause is tested at its exact boundary twice: through `decide` with a feature list, and
  // through the pure tier-1 function over group-level values. The pure function is needed at the
  // boundary values no feature list reaches (record 685 finding 4): for WORK, W = 9, -8 and -9,
  // because every WORK row weight is a multiple of 5 except YEAR_DIST_1 (+3), so W mod 5 is 0 or 3
  // and W = 8 is reachable (see POINTS=8 below); for MENTION, W = 8, 9, -8 and -9, which no list
  // sums to. Through `decide` the nearest reachable values on each side are used.

  private def row(t: Option[MatchScoringV1.Tier1Row]): (String, MatchOutcome) =
    t.map(r => (r._1, r._2)).getOrElse(("none", MatchOutcome.Unresolved))

  test("X-W-DOI-SHARED-UNCORROBORATED: the TITLE == -40 clause alone decides at W = 0") {
    // W = 0 is above T_R, so only the TITLE clause can make this a CONFLICT.
    val c = work(
      Vector(
        "exactId.doiShared" -> p(1),
        "exactId.doiDisjoint" -> p(0),
        "title.tokenInter" -> p(1),
        "title.tokenUnion" -> p(10),
        "year.distance" -> p(0)
      ) ++ authors30: _*
    )
    val r = decide(c)
    expect(
      r,
      MatchOutcome.Conflict,
      MatchPath.ExactId,
      Vector("X-W-DOI-SHARED-UNCORROBORATED"),
      Vector("TITLE_J_LT_30", "YEAR_DIST_0") ++ authorCodes30 ++
        Vector("DOI_SHARED", "ID_SAME_EVIDENCE_DIFFERENT", "POINTS=0"),
      None
    )
    assertResult(-40L)(r.trace.groups(0).sum)
    // TITLE one row higher (-20), W still above T_R: the shared DOI is accepted.
    val higher = decide(
      work(
        Vector(
          "exactId.doiShared" -> p(1),
          "exactId.doiDisjoint" -> p(0),
          "title.tokenInter" -> p(3),
          "title.tokenUnion" -> p(10),
          "year.distance" -> p(0)
        ) ++ authors30: _*
      )
    )
    assertResult(20L)(higher.trace.w)
    assertResult(Vector("X-W-DOI-SHARED"))(higher.decision.rulesFired)
    assertResult(Some("0.8"))(higher.decision.scoring.score.map(scoreText)) // table, W = 20
    import MatchScoringV1.workTier1
    assertResult(("X-W-DOI-SHARED-UNCORROBORATED", MatchOutcome.Conflict))(
      row(workTier1(true, false, false, -40L, 0L))
    )
    assertResult(("X-W-DOI-SHARED-UNCORROBORATED", MatchOutcome.Conflict))(
      row(workTier1(true, false, false, -40L, 80L))
    )
    assertResult(("X-W-DOI-SHARED", MatchOutcome.Accepted))(
      row(workTier1(true, false, false, -39L, 0L))
    )
  }

  test("X-M-ORCID-SHARED-NAME-INCOMPATIBLE: the NAME <= -25 clause at exactly -25") {
    // Both NAME rows of -25, each with W = 5 (above T_R), so only the NAME clause decides.
    val givenDiffers = mention(
      "exactId.orcidShared" -> p(1),
      "exactId.orcidDisjoint" -> p(0),
      "name.familyEqual" -> p(1),
      "name.firstGivenEqual" -> p(0),
      "name.initialsCompatible" -> p(1),
      "work.exactIdShared" -> p(1)
    )
    expect(
      decide(givenDiffers),
      MatchOutcome.Conflict,
      MatchPath.ExactId,
      Vector("X-M-ORCID-SHARED-NAME-INCOMPATIBLE"),
      Vector(
        "FAMILY_EQUAL_GIVEN_DIFFERENT",
        "SAME_WORK_DOI",
        "SAME_POSITION",
        "COAUTHOR_SUBSUMED",
        "ORCID_SHARED",
        "ID_SAME_EVIDENCE_DIFFERENT",
        "POINTS=5"
      ),
      None
    )
    val initials = decide(
      mention(
        "exactId.orcidShared" -> p(1),
        "exactId.orcidDisjoint" -> p(0),
        "name.familyEqual" -> p(1),
        "name.initialsCompatible" -> p(0),
        "work.exactIdShared" -> p(1)
      )
    )
    assertResult((-25L, 5L))((initials.trace.groups(0).sum, initials.trace.w))
    assertResult(Vector("X-M-ORCID-SHARED-NAME-INCOMPATIBLE"))(initials.decision.rulesFired)
    import MatchScoringV1.mentionTier1
    assertResult(("X-M-ORCID-SHARED-NAME-INCOMPATIBLE", MatchOutcome.Conflict))(
      row(mentionTier1(true, false, false, -25L, 5L))
    )
    assertResult(("X-M-ORCID-SHARED", MatchOutcome.Accepted))(
      row(mentionTier1(true, false, false, -24L, 5L))
    )
  }

  test("X-W-DOI-DISJOINT-CONTRADICTED: W >= T_L, CONFLICT at 9 and 10, REJECTED at 8") {
    val conflict = decide(
      work(
        "exactId.doiShared" -> p(0),
        "exactId.doiDisjoint" -> p(1),
        "title.tokensEqual" -> p(1),
        "title.tokenInter" -> p(2),
        "title.tokenUnion" -> p(2)
      )
    )
    expect(
      conflict,
      MatchOutcome.Conflict,
      MatchPath.ExactId,
      Vector("X-W-DOI-DISJOINT-CONTRADICTED"),
      Vector(
        "TITLE_TOKENS_EQUAL_SHORT",
        "YEAR_ABSENT",
        "FIRST_FAMILY_ABSENT",
        "AUTHOR_KEYS_NONE",
        "TEAM_SIZE_UNKNOWN",
        "DOI_DISJOINT",
        "ID_DIFFERENT_EVIDENCE_SAME",
        "POINTS=10"
      ),
      None
    )
    val rejected = decide(
      work(
        "exactId.doiShared" -> p(0),
        "exactId.doiDisjoint" -> p(1),
        "title.tokenInter" -> p(5),
        "title.tokenUnion" -> p(10),
        "year.distance" -> p(1),
        "authors.keyInter" -> p(5),
        "authors.keyUnion" -> p(10)
      )
    )
    expect(
      rejected,
      MatchOutcome.Rejected,
      MatchPath.ExactId,
      Vector("X-W-DOI-DISJOINT"),
      Vector(
        "TITLE_J_GE_50",
        "YEAR_DIST_1",
        "FIRST_FAMILY_ABSENT",
        "AUTHOR_J_GE_50",
        "TEAM_SIZE_UNKNOWN",
        "DOI_DISJOINT",
        "POINTS=8"
      ),
      Some("0.6352") // the 181-value table, W = 8
    )
    import MatchScoringV1.workTier1
    assertResult(("X-W-DOI-DISJOINT-CONTRADICTED", MatchOutcome.Conflict))(
      row(workTier1(false, true, false, 0L, 9L))
    )
    assertResult(("X-W-DOI-DISJOINT", MatchOutcome.Rejected))(
      row(workTier1(false, true, false, 0L, 8L))
    )
  }

  test("X-M-ORCID-DISJOINT-CONTRADICTED: W >= T_L, CONFLICT at 9 and 10, REJECTED at 8 and 7") {
    val conflict = decide(
      mention(
        "exactId.orcidShared" -> p(0),
        "exactId.orcidDisjoint" -> p(1),
        "coauthor.keyInter" -> p(1),
        "coauthor.keyUnion" -> p(6)
      )
    )
    expect(
      conflict,
      MatchOutcome.Conflict,
      MatchPath.ExactId,
      Vector("X-M-ORCID-DISJOINT-CONTRADICTED"),
      Vector(
        "FAMILY_ABSENT",
        "DIFFERENT_OR_UNKNOWN_WORK",
        "COAUTHOR_1",
        "ORCID_DISJOINT",
        "ID_DIFFERENT_EVIDENCE_SAME",
        "POINTS=10"
      ),
      None
    )
    val rejected = decide(
      mention(
        "exactId.orcidShared" -> p(0),
        "exactId.orcidDisjoint" -> p(1),
        "name.familyEqual" -> p(1),
        "name.initialsCompatible" -> p(1),
        "coauthor.keyInter" -> p(0),
        "coauthor.keyUnion" -> p(4)
      )
    )
    expect(
      rejected,
      MatchOutcome.Rejected,
      MatchPath.ExactId,
      Vector("X-M-ORCID-DISJOINT"),
      Vector(
        "FAMILY_EQUAL_INITIALS_COMPATIBLE",
        "DIFFERENT_OR_UNKNOWN_WORK",
        "COAUTHOR_NONE_OF_MANY",
        "ORCID_DISJOINT",
        "POINTS=7"
      ),
      Some("0.619") // the 181-value table, W = 7
    )
    import MatchScoringV1.mentionTier1
    assertResult(("X-M-ORCID-DISJOINT-CONTRADICTED", MatchOutcome.Conflict))(
      row(mentionTier1(false, true, false, 0L, 9L))
    )
    assertResult(("X-M-ORCID-DISJOINT", MatchOutcome.Rejected))(
      row(mentionTier1(false, true, false, 0L, 8L))
    )
  }

  test("the shared rows' W <= T_R clause: CONFLICT at -9 and -10, accepted at -8 and -7") {
    // WORK through decide: TITLE -20 (above -40), so only the W clause decides.
    val conflict = decide(
      work(
        "exactId.doiShared" -> p(1),
        "exactId.doiDisjoint" -> p(0),
        "title.tokenInter" -> p(3),
        "title.tokenUnion" -> p(10),
        "year.distance" -> p(0)
      )
    )
    expect(
      conflict,
      MatchOutcome.Conflict,
      MatchPath.ExactId,
      Vector("X-W-DOI-SHARED-UNCORROBORATED"),
      Vector(
        "TITLE_J_GE_30",
        "YEAR_DIST_0",
        "FIRST_FAMILY_ABSENT",
        "AUTHOR_KEYS_NONE",
        "TEAM_SIZE_UNKNOWN",
        "DOI_SHARED",
        "ID_SAME_EVIDENCE_DIFFERENT",
        "POINTS=-10"
      ),
      None
    )
    val accepted = decide(
      work(
        "exactId.doiShared" -> p(1),
        "exactId.doiDisjoint" -> p(0),
        "title.tokenInter" -> p(3),
        "title.tokenUnion" -> p(10),
        "year.distance" -> p(1),
        "authors.firstFamilyEqual" -> p(1)
      )
    )
    expect(
      accepted,
      MatchOutcome.Accepted,
      MatchPath.ExactId,
      Vector("X-W-DOI-SHARED"),
      Vector(
        "TITLE_J_GE_30",
        "YEAR_DIST_1",
        "FIRST_FAMILY_EQUAL",
        "AUTHOR_KEYS_NONE",
        "TEAM_SIZE_UNKNOWN",
        "DOI_SHARED",
        "POINTS=-7"
      ),
      Some("0.381") // the 181-value table, W = -7
    )
    import MatchScoringV1.{mentionTier1, workTier1}
    assertResult(("X-W-DOI-SHARED-UNCORROBORATED", MatchOutcome.Conflict))(
      row(workTier1(true, false, false, -20L, -9L))
    )
    assertResult(("X-W-DOI-SHARED", MatchOutcome.Accepted))(
      row(workTier1(true, false, false, -20L, -8L))
    )
    // MENTION: with NAME above -25 no feature list reaches W <= -6 (the least is NAME 0 plus
    // COAUTHOR_NONE_OF_MANY, W = -5), so the clause is tested on the pure function only.
    assertResult(("X-M-ORCID-SHARED-NAME-INCOMPATIBLE", MatchOutcome.Conflict))(
      row(mentionTier1(true, false, false, 5L, -9L))
    )
    assertResult(("X-M-ORCID-SHARED", MatchOutcome.Accepted))(
      row(mentionTier1(true, false, false, 5L, -8L))
    )
  }

  test("the pure tier-1 functions: row order, the side conflict first, None when no flag is 1") {
    import MatchScoringV1.{mentionTier1, workTier1}
    assertResult(("X-W-DOI-SHARED-SIDE-CONFLICT", MatchOutcome.Conflict))(
      row(workTier1(true, false, true, -40L, -100L))
    )
    assertResult(("X-M-ORCID-SHARED-SIDE-CONFLICT", MatchOutcome.Conflict))(
      row(mentionTier1(true, false, true, -30L, -100L))
    )
    assertResult(("X-M-ORCID-SHARED-NAME-UNCOMPARABLE", MatchOutcome.Unresolved))(
      row(mentionTier1(true, false, false, 0L, 0L))
    )
    assertResult(None)(workTier1(false, false, false, 40L, 80L))
    assertResult(None)(mentionTier1(false, false, true, 25L, 55L))
    assertResult(
      Some(("X-W-DOI-SHARED", MatchOutcome.Accepted, Vector("DOI_SHARED")))
    )(workTier1(true, false, false, 40L, 80L))
    assertResult(
      Some(
        (
          "X-M-ORCID-DISJOINT-CONTRADICTED",
          MatchOutcome.Conflict,
          Vector("ORCID_DISJOINT", "ID_DIFFERENT_EVIDENCE_SAME")
        )
      )
    )(mentionTier1(false, true, false, 25L, 25L))
  }

  test("tier 1: a shared DOI with W <= T_R but TITLE above -40 is CONFLICT") {
    val r = decide(
      work(
        "exactId.doiShared" -> p(1),
        "title.tokenInter" -> p(3),
        "title.tokenUnion" -> p(10),
        "year.distance" -> p(5)
      )
    )
    assertResult(Vector("X-W-DOI-SHARED-UNCORROBORATED"))(r.decision.rulesFired)
    assertResult(-40L)(r.trace.w)
  }

  // ---- exact-ID flag pairs the catalog does not allow (record 673 reading 1, record 685 finding 1) -
  //
  // Both flags of a kind are given explicitly below, so MatchingFixtures keeps them as given.

  private val flagPairs: Vector[(String, MatchCandidate)] = Vector(
    "WORK 0/0" -> work("exactId.doiShared" -> p(0), "exactId.doiDisjoint" -> p(0)),
    "WORK 1/1" -> work("exactId.doiShared" -> p(1), "exactId.doiDisjoint" -> p(1)),
    "MENTION 0/0" -> mention("exactId.orcidShared" -> p(0), "exactId.orcidDisjoint" -> p(0)),
    "MENTION 1/1" -> mention("exactId.orcidShared" -> p(1), "exactId.orcidDisjoint" -> p(1))
  )

  /** Unequal statuses, as (shared, disjoint): PRESENT with MISSING_*, and two different MISSING_*.
    */
  private val mixedPairs: Vector[(String, MatchCandidate)] = {
    val cases = Vector(
      ("PRESENT 1 / MISSING_RIGHT", p(1), mr),
      ("PRESENT 0 / MISSING_BOTH", p(0), mb),
      ("MISSING_LEFT / PRESENT 0", ml, p(0)),
      ("MISSING_LEFT / MISSING_RIGHT", ml, mr)
    )
    cases.map { case (name, s, d) =>
      ("WORK " + name) -> work("exactId.doiShared" -> s, "exactId.doiDisjoint" -> d)
    } ++ cases.map { case (name, s, d) =>
      ("MENTION " + name) -> mention("exactId.orcidShared" -> s, "exactId.orcidDisjoint" -> d)
    }
  }

  private def refusedWithoutCalls(name: String, c: MatchCandidate, detail: String): Unit = {
    var calls = 0
    val result = MatchScoringV1.decideWith(
      c,
      inputs,
      DecisionRun,
      () => { calls += 1; Right(BandResult.NotAdjudicated) }
    )
    result match {
      case Left(r) =>
        assertResult("INVALID_FEATURE_LIST", name)(r.code)
        assert(r.detail.contains(detail), name + ": " + r.detail)
      case Right(x) => fail(name + ": expected a Left, got " + x)
    }
    assertResult(0, name + ": adjudicator calls")(calls)
    assertResult(Left("INVALID_FEATURE_LIST"), name)(
      MatchScoringV1.decide(c, inputs, DecisionRun).left.map(_.code)
    )
  }

  test("exact-ID flags of unequal status, in both kinds: Left INVALID_FEATURE_LIST") {
    assertResult(8)(mixedPairs.size)
    mixedPairs.foreach { case (name, c) =>
      refusedWithoutCalls(name, c, "must have equal status")
    }
  }

  test("the candidate codec accepts flags of unequal status, so the scorer's check refuses them") {
    mixedPairs.foreach { case (name, c) =>
      assertResult(Right(c), name)(MatchCandidate.read(MatchCandidate.write(c)))
      assertResult(Vector.empty, name)(
        MatchCandidate.featureProblems(c.featureSetVersion, c.subjectKind, c.features)
      )
      assert(MatchScoringV1.flagPairProblem(c).isDefined, name)
    }
  }

  test("MatchingFixtures pairs a one-flag override with its complement of the same status") {
    def flags(c: MatchCandidate, a: String, b: String): (F, F) = {
      val byName = c.features.map(f => (f.name, (f.status, f.value))).toMap
      (byName(a), byName(b))
    }
    val doi = ("exactId.doiShared", "exactId.doiDisjoint")
    val orcid = ("exactId.orcidShared", "exactId.orcidDisjoint")
    assertResult((p(1), p(0)))(flags(work(doi._1 -> p(1)), doi._1, doi._2))
    assertResult((p(1), p(0)))(flags(work(doi._2 -> p(0)), doi._1, doi._2))
    assertResult((ml, ml))(flags(work(doi._1 -> ml), doi._1, doi._2))
    assertResult((mb, mb))(flags(work(), doi._1, doi._2))
    assertResult((p(0), p(1)))(flags(mention(orcid._2 -> p(1)), orcid._1, orcid._2))
    assertResult((mr, mr))(flags(mention(orcid._2 -> mr), orcid._1, orcid._2))
    assertResult((mb, mb))(flags(mention(), orcid._1, orcid._2))
  }

  test("both exact-ID flags PRESENT with a sum other than 1: Left INVALID_FEATURE_LIST") {
    flagPairs.foreach { case (name, c) =>
      refusedWithoutCalls(name, c, "must be complements")
    }
  }

  test("the candidate codec accepts non-complementary flags, so the scorer's check refuses them") {
    // MatchCandidates (pinned) checks each entry alone: such a list builds and round-trips, and
    // only MatchScoringV1's check 3 refuses it.
    flagPairs.foreach { case (name, c) =>
      assertResult(Right(c), name)(MatchCandidate.read(MatchCandidate.write(c)))
      assertResult(Vector.empty, name)(
        MatchCandidate.featureProblems(c.featureSetVersion, c.subjectKind, c.features)
      )
      assert(MatchScoringV1.flagPairProblem(c).isDefined, name)
    }
  }

  test("complementary or equal-MISSING flags pass check 3, and labels are checked first") {
    // Mixed-status pairs (PRESENT with MISSING_*, unequal MISSING_*) were admitted here before
    // record 685 finding 1; they are refused above.
    val admitted = Vector(
      "WORK 1/0" -> work("exactId.doiShared" -> p(1), "exactId.doiDisjoint" -> p(0)),
      "WORK 0/1" -> work("exactId.doiShared" -> p(0), "exactId.doiDisjoint" -> p(1)),
      "WORK MISSING_LEFT x2" -> work("exactId.doiShared" -> ml, "exactId.doiDisjoint" -> ml),
      "WORK MISSING_RIGHT x2" -> work("exactId.doiShared" -> mr, "exactId.doiDisjoint" -> mr),
      "WORK MISSING_BOTH x2" -> work("exactId.doiShared" -> mb, "exactId.doiDisjoint" -> mb),
      "WORK defaults" -> work(),
      "MENTION 1/0" -> mention("exactId.orcidShared" -> p(1), "exactId.orcidDisjoint" -> p(0)),
      "MENTION 0/1" -> mention("exactId.orcidShared" -> p(0), "exactId.orcidDisjoint" -> p(1)),
      "MENTION MISSING_LEFT x2" ->
        mention("exactId.orcidShared" -> ml, "exactId.orcidDisjoint" -> ml),
      "MENTION MISSING_RIGHT x2" ->
        mention("exactId.orcidShared" -> mr, "exactId.orcidDisjoint" -> mr),
      "MENTION MISSING_BOTH x2" ->
        mention("exactId.orcidShared" -> mb, "exactId.orcidDisjoint" -> mb),
      "MENTION defaults" -> mention()
    )
    admitted.foreach { case (name, c) =>
      assertResult(None, name)(MatchScoringV1.flagPairProblem(c))
      assert(MatchScoringV1.decide(c, inputs, DecisionRun).isRight, name)
    }
    // Section 9 order: a label mismatch is reported before the feature list.
    val v2Inputs = inputsWith(blocking = "blocking-key-v2", features = "candidate-features-v2")
    (flagPairs ++ mixedPairs).foreach { case (name, c) =>
      assertResult(Left("CANDIDATE_LABEL_MISMATCH"), name)(
        MatchScoringV1.decide(c, v2Inputs, DecisionRun).left.map(_.code)
      )
    }
  }

  test("P-UNRESOLVED-BAND: near-neutral evidence is UNRESOLVED PROBABILISTIC, not routed") {
    val r = decide(work("title.tokenInter" -> p(5), "title.tokenUnion" -> p(10)))
    expect(
      r,
      MatchOutcome.Unresolved,
      MatchPath.Probabilistic,
      Vector("P-UNRESOLVED-BAND"),
      Vector(
        "TITLE_J_GE_50",
        "YEAR_ABSENT",
        "FIRST_FAMILY_ABSENT",
        "AUTHOR_KEYS_NONE",
        "TEAM_SIZE_UNKNOWN",
        "DOI_ABSENT",
        "EVIDENCE_NEAR_NEUTRAL",
        "POINTS=0"
      ),
      None
    )
  }

  test("tier 2 WORK needs >= 4 title tokens, year <= 1, an equal first family and equal counts") {
    def tier(features: (String, F)*): Int = decide(work(features: _*)).trace.tier
    val base = Map[String, F](
      "title.tokensEqual" -> p(1),
      "title.tokenInter" -> p(4),
      "title.tokenUnion" -> p(4),
      "year.distance" -> p(1),
      "authors.firstFamilyEqual" -> p(1),
      "authors.countLeft" -> p(2),
      "authors.countRight" -> p(2)
    )
    assertResult(2)(tier(base.toSeq: _*))
    assertResult(3)(
      tier((base + ("title.tokenUnion" -> p(3)) + ("title.tokenInter" -> p(3))).toSeq: _*)
    )
    assertResult(3)(tier((base + ("year.distance" -> p(2))).toSeq: _*))
    assertResult(3)(tier((base + ("year.distance" -> mb)).toSeq: _*))
    assertResult(3)(tier((base + ("authors.firstFamilyEqual" -> mr)).toSeq: _*))
    assertResult(3)(tier((base + ("authors.countRight" -> p(3))).toSeq: _*))
  }

  test("tier 2 MENTION refuses firstGivenEqual = 0 and initialsCompatible = 0") {
    val base = Map[String, F](
      "work.exactIdShared" -> p(1),
      "name.familyEqual" -> p(1),
      "name.firstGivenEqual" -> p(1),
      "name.initialsCompatible" -> p(1)
    )
    assertResult(2)(decide(mention(base.toSeq: _*)).trace.tier)
    assertResult(3)(
      decide(mention((base + ("name.initialsCompatible" -> p(0))).toSeq: _*)).trace.tier
    )
    assertResult(3)(decide(mention((base + ("name.firstGivenEqual" -> p(0))).toSeq: _*)).trace.tier)
    assertResult(3)(decide(mention((base + ("teamSize.right" -> p(2))).toSeq: _*)).trace.tier)
    // "at least one" positive name flag is needed
    val noPositive = base + ("name.firstGivenEqual" -> na) + ("name.initialsCompatible" -> ml)
    assertResult(3)(decide(mention(noPositive.toSeq: _*)).trace.tier)
  }

  // ---- Left precedence (section 9) ----------------------------------------------------------------

  test("Left precedence: CANDIDATE_LABEL_MISMATCH, then UNSUPPORTED_FEATURE_SET") {
    val v2Inputs = inputsWith(blocking = "blocking-key-v2", features = "candidate-features-v2")
    def code(c: MatchCandidate, i: DecisionInputs): String =
      MatchScoringV1.decide(c, i, DecisionRun) match {
        case Left(r)  => r.code
        case Right(x) => fail("expected a Left, got " + x)
      }
    assertResult("CANDIDATE_LABEL_MISMATCH")(code(e1, v2Inputs))
    assertResult("CANDIDATE_LABEL_MISMATCH")(code(workV2, inputs))
    assertResult("UNSUPPORTED_FEATURE_SET")(code(workV2, v2Inputs))
    assertResult("CANDIDATE_LABEL_MISMATCH")(
      code(e1, inputsWith(features = "candidate-features-v2"))
    )
    // The adjudication key refuses the same mismatch.
    assertResult(Left("CANDIDATE_LABEL_MISMATCH"))(
      AdjudicationKeys.inputHashOf(e1, v2Inputs).left.map(_.code)
    )
  }

  test("Left precedence: UNSUPPORTED_FEATURE_SET before check 3's exact-ID flag pair") {
    // Record 695 R1: a v2-labelled candidate under v2 inputs passes check 1 (equal labels) and fails
    // check 2 (labels this policy does not read). Its exact-ID flags also fail check 3, so the code
    // shows which check ran first. The adjudicator is never called.
    val v2Inputs = inputsWith(blocking = "blocking-key-v2", features = "candidate-features-v2")
    val doi = ("exactId.doiShared", "exactId.doiDisjoint")
    val orcid = ("exactId.orcidShared", "exactId.orcidDisjoint")
    val pairs = Vector(("0/0", p(0), p(0)), ("1/1", p(1), p(1)), ("1/MISSING_LEFT", p(1), ml))
    val cases = pairs.flatMap { case (tag, a, b) =>
      Vector(
        ("WORK " + tag, workV2With(doi._1 -> a, doi._2 -> b), work(doi._1 -> a, doi._2 -> b)),
        (
          "MENTION " + tag,
          mentionV2With(orcid._1 -> a, orcid._2 -> b),
          mention(orcid._1 -> a, orcid._2 -> b)
        )
      )
    }
    assertResult(6)(cases.size)
    cases.foreach { case (name, v2, v1) =>
      assertResult(scholarchain.blocking.CandidateFeatures.VersionV2, name)(v2.featureSetVersion)
      assertResult(scholarchain.blocking.BlockingPolicy.VersionV2, name)(v2.blockingPolicyVersion)
      // The pair alone is a check-3 refusal: the v1 twin under v1 inputs gives INVALID_FEATURE_LIST.
      assert(MatchScoringV1.flagPairProblem(v2).isDefined, name)
      assertResult(Left("INVALID_FEATURE_LIST"), name)(
        MatchScoringV1.decide(v1, inputs, DecisionRun).left.map(_.code)
      )
    }
    // Every case is decided before any assertion, so a failure names every case that moved.
    var calls = 0
    val got = cases.map { case (name, v2, _) =>
      name -> MatchScoringV1
        .decideWith(
          v2,
          v2Inputs,
          DecisionRun,
          () => {
            calls += 1
            Right(BandResult.NotAdjudicated)
          }
        )
        .left
        .map(_.code)
    }
    assertResult(cases.map(c => c._1 -> Left("UNSUPPORTED_FEATURE_SET")))(got)
    assertResult(0)(calls)
    // Control: the same v2 builders with a catalog-consistent pair give the same check-2 refusal.
    assertResult(Left("UNSUPPORTED_FEATURE_SET"))(
      MatchScoringV1
        .decide(workV2With(doi._1 -> p(0), doi._2 -> p(1)), v2Inputs, DecisionRun)
        .left
        .map(_.code)
    )
    assertResult(Left("UNSUPPORTED_FEATURE_SET"))(
      MatchScoringV1
        .decide(mentionV2With(orcid._1 -> p(1), orcid._2 -> p(0)), v2Inputs, DecisionRun)
        .left
        .map(_.code)
    )
  }

  test("an invalid feature list never reaches the scorer: the candidate codec refuses it first") {
    // A MENTION feature list with a MISSING_LEFT position (section 9's INVALID_FEATURE_LIST example)
    // cannot be a MatchCandidate: create and decode refuse it, so J10 stops at the decode.
    val features = featuresOf(
      scholarchain.blocking.CandidateFeatures.mentionCatalog,
      mentionDefaults + ("position.left" -> ml)
    )
    val base = CandidateSamples.mentionCandidate
    val built = MatchCandidate.create(
      base.candidateId,
      base.subjectKind,
      base.leftId,
      base.rightId,
      base.left,
      base.right,
      base.blockCount,
      base.blockDigest,
      base.blockIds,
      base.exactGroupIds,
      base.exactConflictIds,
      features,
      base.blockingPolicyVersion,
      base.featureSetVersion,
      base.provenance
    )
    assert(built.isLeft)
    assert(
      MatchCandidate.featureProblems("candidate-features-v1", base.subjectKind, features).nonEmpty
    )
  }

  test("null arguments are a Left, never an exception") {
    assert(MatchScoringV1.decide(null, inputs, DecisionRun).isLeft)
    assert(MatchScoringV1.decide(e1, null, DecisionRun).isLeft)
    assert(MatchScoringV1.decide(e1, inputs, null).isLeft)
  }

  // ---- determinism and provenance ---------------------------------------------------------------

  test("one candidate gives one decision; the RunId enters provenance only") {
    Vector(e1, e4, e6, e11, e12).foreach { c =>
      val a = decide(c)
      val b = decide(c)
      assertResult(a)(b)
      val other = right(MatchScoringV1.decide(c, inputs, OtherDecisionRun))
      assertResult(a.decision.decisionId)(other.decision.decisionId)
      assertResult(a.decision.inputDigest)(other.decision.inputDigest)
      assertResult(a.decision.scoring.adjudicationRef)(other.decision.scoring.adjudicationRef)
      assertResult(OtherDecisionRun)(other.decision.provenance.runId)
      assertResult(Vector(c.left, c.right))(a.decision.provenance.sources)
      assertResult(c.features)(a.decision.scoring.features)
      assertResult(c.exactGroupIds)(a.decision.scoring.exactGroupIds)
      assertResult(c.exactConflictIds)(a.decision.scoring.exactConflictIds)
      assertResult(inputs.dblpSnapshot)(a.decision.dblpSnapshot)
      assertResult(inputs.openalexSnapshot)(a.decision.openalexSnapshot)
    }
  }

  test("a band pair's ID changes with the Dc upstream completions; a non-band pair's does not") {
    val other = inputsWith(dblpSha = "sha256:" + ("ef" * 32))
    val band = decide(e11)
    val bandOther = right(MatchScoringV1.decide(e11, other, DecisionRun))
    assert(band.decision.decisionId != bandOther.decision.decisionId)
    val plain = decide(e1)
    val plainOther = right(MatchScoringV1.decide(e1, other, DecisionRun))
    assertResult(plain.decision.decisionId)(plainOther.decision.decisionId)
  }

  test("the adjudicator is called at most once, and only for a routed pair") {
    var calls = 0
    def counting(): Either[MatchingRefusal, BandResult] = {
      calls += 1
      OfflineStubAdjudicator.forCandidate(e11, inputs, DecisionRun).map(BandResult.Stub(_))
    }
    right(MatchScoringV1.decideWith(e1, inputs, DecisionRun, () => counting()))
    assertResult(0)(calls)
    right(MatchScoringV1.decideWith(e11, inputs, DecisionRun, () => counting()))
    assertResult(1)(calls)
  }

  test("section 5.4 mapping rows for the live verdicts (future; reachable only in this package)") {
    val ref = "adj1:" + ("9" * 32)
    def live(v: RecordedVerdict) =
      right(
        MatchScoringV1.decideWith(
          e11,
          inputs,
          DecisionRun,
          () => Right(BandResult.Live(ref, v, "synthetic-model-v0", "synthetic-prompt-v0"))
        )
      ).decision
    val rows = Vector(
      (RecordedVerdict.Abstain, MatchOutcome.Unresolved, "LLM_ABSTAIN", "L-ABSTAIN"),
      (RecordedVerdict.Reject, MatchOutcome.Rejected, "LLM_REJECT", "L-REJECT"),
      (RecordedVerdict.Accept, MatchOutcome.Unresolved, "LLM_ACCEPT_HELD", "L-ACCEPT-HELD"),
      (RecordedVerdict.Invalid, MatchOutcome.Unresolved, "LLM_OUTPUT_INVALID", "L-OUTPUT-INVALID")
    )
    val ids = rows.map { case (v, outcome, code, rule) =>
      val d = live(v)
      assertResult(outcome)(d.outcome)
      assertResult(Some(MatchPath.LlmAdjudicated))(d.matchPath)
      assertResult(Vector("P-SINGLE-GROUP-GUARD", "L-ROUTED", rule))(d.rulesFired)
      assertResult(Vector("SINGLE_GROUP_EVIDENCE", "LLM_ROUTED", code, "POINTS=40"))(
        d.scoring.reasonCodes.drop(6)
      )
      assertResult(outcome == MatchOutcome.Rejected)(d.scoring.score.isDefined)
      assertResult(Some(ref))(d.scoring.adjudicationRef)
      assertResult(Some("synthetic-model-v0"))(d.provenance.modelVersion)
      d.decisionId
    }
    // Another verdict for the same pair gives another ID (inputDigest field 7).
    assertResult(4)(ids.distinct.size)
    val notAdjudicated = right(
      MatchScoringV1.decideWith(e11, inputs, DecisionRun, () => Right(BandResult.NotAdjudicated))
    ).decision
    assertResult(Some(MatchPath.Probabilistic))(notAdjudicated.matchPath)
    assertResult(Vector("P-SINGLE-GROUP-GUARD", "L-NOT-ADJUDICATED"))(notAdjudicated.rulesFired)
    assertResult(Vector("SINGLE_GROUP_EVIDENCE", "LLM_NOT_ADJUDICATED", "POINTS=40"))(
      notAdjudicated.scoring.reasonCodes.drop(6)
    )
    assertResult(None)(notAdjudicated.scoring.adjudicationRef)
    assertResult(None)(notAdjudicated.provenance.modelVersion)
  }

  // ---- the score table --------------------------------------------------------------------------

  test("the 181-value score-text table for W in [-100, 80] matches the frozen vectors") {
    val table = items(member(vectors, "scores"))
    assertResult(181)(table.size)
    table.foreach { v =>
      val w = long(member(v, "w"))
      val s = MatchScore.score(w)
      assertResult(str(member(v, "text")), "W = " + w)(scoreText(s))
      assert(s > 0.0 && s < 1.0 && !(s == 0.0 && 1.0 / s < 0.0), "W = " + w)
    }
    assertResult("0.933")(scoreText(MatchScore.score(38)))
    assertResult("POINTS=-35")(MatchScore.pointsCode(-35))
    assertResult("POINTS=0")(MatchScore.pointsCode(0))
    assertResult("POINTS=80")(MatchScore.pointsCode(80))
  }

  // ---- lattices (section 6 item 2) --------------------------------------------------------------

  private val titleRows: Vector[(String, Seq[(String, F)])] = Vector(
    "TITLE_NO_TOKENS" -> Seq("title.tokenUnion" -> p(0)),
    "TITLE_TOKENS_EQUAL" -> Seq(
      "title.tokensEqual" -> p(1),
      "title.tokenInter" -> p(3),
      "title.tokenUnion" -> p(3)
    ),
    "TITLE_TOKENS_EQUAL_SHORT" -> Seq(
      "title.tokensEqual" -> p(1),
      "title.tokenInter" -> p(2),
      "title.tokenUnion" -> p(2)
    ),
    "TITLE_J_GE_90" -> Seq("title.tokenInter" -> p(9), "title.tokenUnion" -> p(10)),
    "TITLE_J_GE_70" -> Seq("title.tokenInter" -> p(7), "title.tokenUnion" -> p(10)),
    "TITLE_J_GE_50" -> Seq("title.tokenInter" -> p(5), "title.tokenUnion" -> p(10)),
    "TITLE_J_GE_30" -> Seq("title.tokenInter" -> p(3), "title.tokenUnion" -> p(10)),
    "TITLE_J_LT_30" -> Seq("title.tokenInter" -> p(1), "title.tokenUnion" -> p(10))
  )
  private val yearRows: Vector[(String, Seq[(String, F)])] = Vector(
    "YEAR_ABSENT" -> Seq("year.distance" -> mb),
    "YEAR_DIST_0" -> Seq("year.distance" -> p(0)),
    "YEAR_DIST_1" -> Seq("year.distance" -> p(1)),
    "YEAR_DIST_2" -> Seq("year.distance" -> p(2)),
    "YEAR_DIST_GE_3" -> Seq("year.distance" -> p(3))
  )
  private val firstRows: Vector[(String, Seq[(String, F)])] = Vector(
    "FIRST_FAMILY_EQUAL" -> Seq("authors.firstFamilyEqual" -> p(1)),
    "FIRST_FAMILY_DIFFERENT" -> Seq("authors.firstFamilyEqual" -> p(0)),
    "FIRST_FAMILY_ABSENT" -> Seq("authors.firstFamilyEqual" -> mb)
  )
  private val keyRows: Vector[(String, Seq[(String, F)])] = Vector(
    "AUTHOR_KEYS_NONE" -> Seq("authors.keyUnion" -> p(0)),
    "AUTHOR_J_GE_80" -> Seq("authors.keyInter" -> p(8), "authors.keyUnion" -> p(10)),
    "AUTHOR_J_GE_50" -> Seq("authors.keyInter" -> p(5), "authors.keyUnion" -> p(10)),
    "AUTHOR_J_GE_20" -> Seq("authors.keyInter" -> p(2), "authors.keyUnion" -> p(10)),
    "AUTHOR_J_LT_20" -> Seq("authors.keyInter" -> p(1), "authors.keyUnion" -> p(10))
  )
  private val teamRows: Vector[(String, Seq[(String, F)])] = Vector(
    "TEAM_SIZE_UNKNOWN" -> Seq("authors.countLeft" -> p(0), "authors.countRight" -> p(3)),
    "TEAM_SIZE_EQUAL" -> Seq("authors.countLeft" -> p(3), "authors.countRight" -> p(3)),
    "TEAM_SIZE_NEAR" -> Seq("authors.countLeft" -> p(3), "authors.countRight" -> p(4)),
    "TEAM_SIZE_FAR" -> Seq("authors.countLeft" -> p(3), "authors.countRight" -> p(7))
  )

  private val titleW = Map(
    "TITLE_NO_TOKENS" -> 0,
    "TITLE_TOKENS_EQUAL" -> 40,
    "TITLE_TOKENS_EQUAL_SHORT" -> 10,
    "TITLE_J_GE_90" -> 30,
    "TITLE_J_GE_70" -> 15,
    "TITLE_J_GE_50" -> 0,
    "TITLE_J_GE_30" -> -20,
    "TITLE_J_LT_30" -> -40
  )
  private val yearW =
    Map(
      "YEAR_ABSENT" -> 0,
      "YEAR_DIST_0" -> 10,
      "YEAR_DIST_1" -> 3,
      "YEAR_DIST_2" -> -5,
      "YEAR_DIST_GE_3" -> -20
    )
  private val firstW =
    Map("FIRST_FAMILY_EQUAL" -> 10, "FIRST_FAMILY_DIFFERENT" -> -10, "FIRST_FAMILY_ABSENT" -> 0)
  private val keyW = Map(
    "AUTHOR_KEYS_NONE" -> 0,
    "AUTHOR_J_GE_80" -> 15,
    "AUTHOR_J_GE_50" -> 5,
    "AUTHOR_J_GE_20" -> -5,
    "AUTHOR_J_LT_20" -> -20
  )
  private val teamW =
    Map(
      "TEAM_SIZE_UNKNOWN" -> 0,
      "TEAM_SIZE_EQUAL" -> 5,
      "TEAM_SIZE_NEAR" -> 0,
      "TEAM_SIZE_FAR" -> -10
    )

  /** The section 6 item 2 WORK table, written independently of the scorer. */
  private def tableAccepts(t: String, y: String, a: Int, aSupports: Boolean): Boolean = {
    val equalTitle = t == "TITLE_TOKENS_EQUAL"
    (t, y) match {
      case ("TITLE_TOKENS_EQUAL", "YEAR_DIST_0")                => a >= -12
      case ("TITLE_TOKENS_EQUAL", "YEAR_DIST_GE_3")             => aSupports && a >= 18
      case ("TITLE_TOKENS_EQUAL", _)                            => equalTitle && aSupports
      case ("TITLE_J_GE_90", "YEAR_DIST_0")                     => a >= -2
      case ("TITLE_J_GE_90", "YEAR_DIST_2")                     => aSupports && a >= 13
      case ("TITLE_J_GE_90", "YEAR_DIST_GE_3")                  => aSupports && a >= 28
      case ("TITLE_J_GE_90", _)                                 => aSupports
      case ("TITLE_J_GE_70", "YEAR_DIST_0")                     => a >= 13
      case ("TITLE_J_GE_70", "YEAR_ABSENT")                     => aSupports && a >= 23
      case ("TITLE_J_GE_70", "YEAR_DIST_1")                     => aSupports && a >= 20
      case ("TITLE_J_GE_70", "YEAR_DIST_2")                     => aSupports && a >= 28
      case ("TITLE_TOKENS_EQUAL_SHORT", "YEAR_DIST_0")          => a >= 18
      case ("TITLE_TOKENS_EQUAL_SHORT", "YEAR_ABSENT")          => aSupports && a >= 28
      case ("TITLE_TOKENS_EQUAL_SHORT", "YEAR_DIST_1")          => aSupports && a >= 25
      case ("TITLE_NO_TOKENS" | "TITLE_J_GE_50", "YEAR_DIST_0") => a == 30
      case _                                                    => false
    }
  }

  test("WORK lattice: 2,400 cells, exactly 198 tier-3 accepts, equal to the section 6 table") {
    var cells = 0
    var accepts = 0
    for {
      (t, tf) <- titleRows
      (y, yf) <- yearRows
      (fa, ff) <- firstRows
      (k, kf) <- keyRows
      (tm, tmf) <- teamRows
    } {
      cells += 1
      val c = work((tf ++ yf ++ ff ++ kf ++ tmf): _*)
      val r = decide(c)
      assertResult(3, "tier of " + (t, y, fa, k, tm))(r.trace.tier)
      assertResult(Vector(t, y, fa, k, tm))(groupCodes(r))
      val a = firstW(fa) + keyW(k) + teamW(tm)
      assertResult((titleW(t) + yearW(y) + a).toLong)(r.trace.w)
      val aSupports = (fa == "FIRST_FAMILY_EQUAL" || k == "AUTHOR_J_GE_80") && a >= 10
      val accepted = r.decision.outcome == MatchOutcome.Accepted
      if (accepted) accepts += 1
      assertResult(tableAccepts(t, y, a, aSupports), "cell " + (t, y, fa, k, tm))(accepted)
      if (accepted) assertResult(Vector("P-ACCEPT"))(r.decision.rulesFired)
    }
    assertResult(2400)(cells)
    assertResult(198)(accepts)
  }

  private val nameRows: Vector[(String, Seq[(String, F)])] = Vector(
    "FAMILY_ABSENT" -> Seq("name.familyEqual" -> ml),
    "FAMILY_EQUAL_GIVEN_DIFFERENT" -> Seq(
      "name.familyEqual" -> p(1),
      "name.firstGivenEqual" -> p(0),
      "name.initialsCompatible" -> p(1)
    ),
    "FAMILY_EQUAL_INITIALS_INCOMPATIBLE" -> Seq(
      "name.familyEqual" -> p(1),
      "name.initialsCompatible" -> p(0)
    ),
    "NAME_FOLDED_EQUAL" -> Seq(
      "name.familyEqual" -> p(1),
      "name.firstGivenEqual" -> p(1),
      "name.initialsCompatible" -> p(1),
      "name.foldedEqual" -> p(1)
    ),
    "FAMILY_AND_GIVEN_EQUAL" -> Seq(
      "name.familyEqual" -> p(1),
      "name.firstGivenEqual" -> p(1),
      "name.initialsCompatible" -> p(1)
    ),
    "FAMILY_EQUAL_INITIALS_COMPATIBLE" -> Seq(
      "name.familyEqual" -> p(1),
      "name.initialsCompatible" -> p(1)
    ),
    "FAMILY_EQUAL_ONLY" -> Seq("name.familyEqual" -> p(1), "name.initialsCompatible" -> ml),
    "FAMILY_EDIT_1" -> Seq(
      "name.familyEqual" -> p(0),
      "name.familyEditDistance" -> p(1),
      "name.initialsCompatible" -> p(1)
    ),
    "FAMILY_DIFFERENT" -> Seq(
      "name.familyEqual" -> p(0),
      "name.familyEditDistance" -> p(3),
      "name.initialsCompatible" -> p(1)
    )
  )

  // Team sizes differ, so tier 2 never decides a lattice cell.
  private val contextRows: Vector[(Vector[String], Seq[(String, F)])] = Vector(
    Vector("DIFFERENT_OR_UNKNOWN_WORK") -> Seq("work.exactIdShared" -> p(0)),
    Vector("SAME_WORK_DOI", "SAME_POSITION") -> Seq("work.exactIdShared" -> p(1)),
    Vector("SAME_WORK_DOI", "DIFFERENT_POSITION") -> Seq(
      "work.exactIdShared" -> p(1),
      "position.right" -> p(1)
    ),
    Vector("SAME_WORK_TITLE", "SAME_POSITION") -> Seq(
      "work.titleTokenInter" -> p(3),
      "work.titleTokenUnion" -> p(3),
      "work.yearDistance" -> p(0)
    ),
    Vector("SAME_WORK_TITLE", "DIFFERENT_POSITION") -> Seq(
      "work.titleTokenInter" -> p(3),
      "work.titleTokenUnion" -> p(3),
      "work.yearDistance" -> p(0),
      "position.right" -> p(1)
    )
  )
  private val coauthorRows: Vector[(String, Seq[(String, F)])] = Vector(
    "COAUTHOR_ABSENT" -> Seq("coauthor.keyInter" -> mb),
    "COAUTHOR_GE_3" -> Seq("coauthor.keyInter" -> p(3), "coauthor.keyUnion" -> p(6)),
    "COAUTHOR_2" -> Seq("coauthor.keyInter" -> p(2), "coauthor.keyUnion" -> p(6)),
    "COAUTHOR_1" -> Seq("coauthor.keyInter" -> p(1), "coauthor.keyUnion" -> p(6)),
    "COAUTHOR_NONE_OF_MANY" -> Seq("coauthor.keyInter" -> p(0), "coauthor.keyUnion" -> p(4)),
    "COAUTHOR_NONE" -> Seq("coauthor.keyInter" -> p(0), "coauthor.keyUnion" -> p(2))
  )

  // The section 4.3 weights, written independently of the scorer (record 674 finding 5).
  private val nameW = Map(
    "FAMILY_ABSENT" -> 0,
    "FAMILY_EQUAL_GIVEN_DIFFERENT" -> -25,
    "FAMILY_EQUAL_INITIALS_INCOMPATIBLE" -> -25,
    "NAME_FOLDED_EQUAL" -> 25,
    "FAMILY_AND_GIVEN_EQUAL" -> 25,
    "FAMILY_EQUAL_INITIALS_COMPATIBLE" -> 12,
    "FAMILY_EQUAL_ONLY" -> 5,
    "FAMILY_EDIT_1" -> 5,
    "FAMILY_DIFFERENT" -> -30
  )
  private val contextW = Map(
    "DIFFERENT_OR_UNKNOWN_WORK" -> 0,
    "SAME_WORK_DOI" -> 20,
    "SAME_WORK_TITLE" -> 15,
    "SAME_POSITION" -> 10,
    "DIFFERENT_POSITION" -> -5
  )
  private val coauthorW = Map(
    "COAUTHOR_ABSENT" -> 0,
    "COAUTHOR_GE_3" -> 25,
    "COAUTHOR_2" -> 18,
    "COAUTHOR_1" -> 10,
    "COAUTHOR_NONE_OF_MANY" -> -5,
    "COAUTHOR_NONE" -> 0,
    "COAUTHOR_SUBSUMED" -> 0
  )

  test("MENTION lattice: 90 cells, and the accept set is exactly the one section 6 lists") {
    val strong = Set("NAME_FOLDED_EQUAL", "FAMILY_AND_GIVEN_EQUAL")
    var cells = 0
    var accepts = 0
    for {
      (n, nf) <- nameRows
      (ctx, cf) <- contextRows
      (co, cof) <-
        (if (ctx.head == "DIFFERENT_OR_UNKNOWN_WORK") coauthorRows
         else Vector("COAUTHOR_SUBSUMED" -> Seq.empty[(String, F)]))
    } {
      cells += 1
      val c =
        mention((Seq("teamSize.left" -> p(4), "teamSize.right" -> p(5)) ++ nf ++ cf ++ cof): _*)
      val r = decide(c)
      assertResult(3)(r.trace.tier)
      assertResult(Vector(n) ++ ctx :+ co)(groupCodes(r))
      val w = nameW(n) + ctx.map(contextW).sum + coauthorW(co)
      assertResult(w.toLong, "W of cell " + (n, ctx, co))(r.trace.w)
      val expected = ctx match {
        case Vector("DIFFERENT_OR_UNKNOWN_WORK") =>
          strong(n) && (co == "COAUTHOR_2" || co == "COAUTHOR_GE_3")
        case Vector("SAME_WORK_DOI", "SAME_POSITION") =>
          strong(n) || n == "FAMILY_EQUAL_INITIALS_COMPATIBLE"
        case Vector("SAME_WORK_TITLE", "SAME_POSITION") => strong(n)
        case _                                          => false
      }
      val accepted = r.decision.outcome == MatchOutcome.Accepted
      if (accepted) accepts += 1
      assertResult(expected, "cell " + (n, ctx, co))(accepted)
      if (ctx.last == "DIFFERENT_POSITION" && r.trace.w >= 38)
        assertResult("P-SAME-WORK-POSITION-GUARD")(r.decision.rulesFired.head)
    }
    assertResult(90)(cells)
    assertResult(9)(accepts)
  }
}
