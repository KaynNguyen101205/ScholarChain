package scholarchain.matching

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.blocking.CandidateFeatures
import scholarchain.domain._
import MatchingFixtures._

/** Guard-variant evaluation for the er-evaluation-v1 section 6 ablation (work order 5A-DOM-R8,
  * record 778, Part A). Every case is SYNTHETIC: the MatchingFixtures and CandidateSamples
  * candidates, the worked examples E1 to E16 of match-scoring-v1 section 11 (as MatchScoringV1Spec
  * builds them), and the WORK and MENTION weight lattices of MatchScoringV1Spec, re-enumerated and
  * extended over the exact-ID flags, side conflicts and team sizes so that every tier and every
  * rule of tiers 1 to 3 is reached. The frozen scoring vectors' feature lists are digest inputs,
  * not catalogs, and serve as admission cases. Shared test source: core (Scala 3) and core212
  * (Scala 2.12).
  */
class MatchScoringVariantsSpec extends AnyFunSuite {

  import MatchScoringVariants.evaluateUnderVariant

  // ---- the EV section 6 ablation variants, as the policy text states them -------------------------

  private val Frozen = GuardVariant.Frozen
  private val AllGuardsOff = GuardVariant(false, false, false, true, 10L)
  private val SingleGroupOff = GuardVariant(false, true, true, true, 10L)
  private val SideConflictOff = GuardVariant(true, false, true, true, 10L)
  private val SameWorkPositionOff = GuardVariant(true, true, false, true, 10L)
  private val NamedOffMin10 = GuardVariant(true, true, true, false, 10L) // (i)
  private val NamedOffMin1 = GuardVariant(true, true, true, false, 1L) // (ii)
  private val NamedOnMin15 = GuardVariant(true, true, true, true, 15L) // (iii)

  private val ablations: Vector[(String, GuardVariant)] = Vector(
    "all guards off" -> AllGuardsOff,
    "single-group guard off" -> SingleGroupOff,
    "side-conflict guard off" -> SideConflictOff,
    "same-work position guard off" -> SameWorkPositionOff,
    "(i) named-row off, G_S 10" -> NamedOffMin10,
    "(ii) named-row off, G_S 1" -> NamedOffMin1,
    "(iii) named-row on, G_S 15" -> NamedOnMin15
  )

  private val GuardRules = Set(
    "P-ACCEPT",
    "P-SINGLE-GROUP-GUARD",
    "P-SIDE-CONFLICT-GUARD",
    "P-SAME-WORK-POSITION-GUARD"
  )

  private def eval(c: MatchCandidate, v: GuardVariant): VariantEvaluation =
    right(evaluateUnderVariant(c.subjectKind, c.features, v))

  private def ruleAndOutcome(e: VariantEvaluation): (String, Option[MatchOutcome]) =
    (e.rule, e.outcome)

  // ---- the corpus -------------------------------------------------------------------------------

  private val fullName = Vector(
    "name.familyEqual" -> p(1),
    "name.firstGivenEqual" -> p(1),
    "name.initialsCompatible" -> p(1),
    "name.foldedEqual" -> p(1)
  )
  private val authors30 = Vector(
    "authors.firstFamilyEqual" -> p(1),
    "authors.keyInter" -> p(3),
    "authors.keyUnion" -> p(3),
    "authors.countLeft" -> p(3),
    "authors.countRight" -> p(3)
  )
  private val e4Features: Vector[(String, F)] = Vector(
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
  private val e11Features: Vector[(String, F)] = Vector(
    "title.tokensEqual" -> p(1),
    "title.tokenInter" -> p(3),
    "title.tokenUnion" -> p(3),
    "year.distance" -> ml
  )
  private val e12Features: Vector[(String, F)] = Vector(
    "work.exactIdShared" -> p(1),
    "position.left" -> p(1),
    "position.right" -> p(3)
  ) ++ fullName
  private val e13Features: Vector[(String, F)] = Vector(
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
  private val e14Features: Vector[(String, F)] = Vector(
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

  /** The worked examples E1 to E16 of match-scoring-v1 section 11, with MatchScoringV1Spec's
    * features.
    */
  private lazy val examples: Vector[(String, MatchCandidate)] = Vector(
    "E1" -> work(
      Vector(
        "exactId.doiShared" -> p(1),
        "exactId.doiDisjoint" -> p(0),
        "title.tokensEqual" -> p(1),
        "title.tokenInter" -> p(6),
        "title.tokenUnion" -> p(6),
        "year.distance" -> p(0)
      ) ++ authors30: _*
    ),
    "E2" -> work(
      Vector(
        "exactId.doiShared" -> p(1),
        "exactId.doiDisjoint" -> p(0),
        "title.tokensEqual" -> p(0),
        "title.tokenInter" -> p(1),
        "title.tokenUnion" -> p(9),
        "year.distance" -> p(4)
      ) ++ authors30: _*
    ),
    "E3" -> work(
      Vector(
        "exactId.doiShared" -> p(0),
        "exactId.doiDisjoint" -> p(1),
        "title.tokensEqual" -> p(1),
        "title.tokenInter" -> p(7),
        "title.tokenUnion" -> p(7),
        "year.distance" -> p(1)
      ) ++ authors30: _*
    ),
    "E4" -> work(e4Features: _*),
    "E5" -> work(
      "title.tokensEqual" -> p(1),
      "title.tokenInter" -> p(5),
      "title.tokenUnion" -> p(5),
      "year.distance" -> p(0),
      "authors.firstFamilyEqual" -> p(0),
      "authors.keyInter" -> p(0),
      "authors.keyUnion" -> p(5),
      "authors.countLeft" -> p(2),
      "authors.countRight" -> p(6)
    ),
    "E6" -> mention(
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
    ),
    "E7" -> mention(
      Vector(
        "work.exactIdShared" -> mb,
        "work.titleTokenInter" -> p(2),
        "work.titleTokenUnion" -> p(11),
        "work.yearDistance" -> p(2),
        "coauthor.keyInter" -> p(2),
        "coauthor.keyUnion" -> p(5)
      ) ++ fullName: _*
    ),
    "E8" -> mention(
      Vector(
        "work.exactIdShared" -> p(0),
        "coauthor.keyInter" -> p(0),
        "coauthor.keyUnion" -> p(6)
      ) ++ fullName: _*
    ),
    "E9" -> mention(
      "work.exactIdShared" -> p(1),
      "position.left" -> p(0),
      "position.right" -> p(3),
      "name.familyEqual" -> p(0),
      "name.foldedEqual" -> p(0),
      "name.familyEditDistance" -> p(5)
    ),
    "E10" -> mention(
      "exactId.orcidShared" -> p(1),
      "exactId.orcidDisjoint" -> p(0),
      "name.familyEqual" -> p(0),
      "name.foldedEqual" -> p(0),
      "name.familyEditDistance" -> p(4),
      "work.exactIdShared" -> p(1),
      "position.left" -> p(1),
      "position.right" -> p(1)
    ),
    "E11" -> work(e11Features: _*),
    "E12" -> mention(e12Features: _*),
    "E13" -> work(e13Features: _*),
    "E14" -> work(e14Features: _*),
    "E15" -> work(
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
    ),
    "E16" -> mention(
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
  )

  // The lattice rows of MatchScoringV1Spec, plus a 4-token equal title so that tier 2 is reachable.
  private val titleRows: Vector[Seq[(String, F)]] = Vector(
    Seq("title.tokenUnion" -> p(0)),
    Seq("title.tokensEqual" -> p(1), "title.tokenInter" -> p(3), "title.tokenUnion" -> p(3)),
    Seq("title.tokensEqual" -> p(1), "title.tokenInter" -> p(4), "title.tokenUnion" -> p(4)),
    Seq("title.tokensEqual" -> p(1), "title.tokenInter" -> p(2), "title.tokenUnion" -> p(2)),
    Seq("title.tokenInter" -> p(9), "title.tokenUnion" -> p(10)),
    Seq("title.tokenInter" -> p(7), "title.tokenUnion" -> p(10)),
    Seq("title.tokenInter" -> p(5), "title.tokenUnion" -> p(10)),
    Seq("title.tokenInter" -> p(3), "title.tokenUnion" -> p(10)),
    Seq("title.tokenInter" -> p(1), "title.tokenUnion" -> p(10))
  )
  private val yearRows: Vector[Seq[(String, F)]] =
    Vector(Seq("year.distance" -> mb)) ++ (0L to 3L).map(d => Seq("year.distance" -> p(d)))
  private val firstRows: Vector[Seq[(String, F)]] =
    Vector(p(1), p(0), mb).map(s => Seq("authors.firstFamilyEqual" -> s))
  private val keyRows: Vector[Seq[(String, F)]] = Vector(
    Seq("authors.keyUnion" -> p(0)),
    Seq("authors.keyInter" -> p(8), "authors.keyUnion" -> p(10)),
    Seq("authors.keyInter" -> p(5), "authors.keyUnion" -> p(10)),
    Seq("authors.keyInter" -> p(2), "authors.keyUnion" -> p(10)),
    Seq("authors.keyInter" -> p(1), "authors.keyUnion" -> p(10))
  )
  private val teamRows: Vector[Seq[(String, F)]] = Vector(
    Seq("authors.countLeft" -> p(0), "authors.countRight" -> p(3)),
    Seq("authors.countLeft" -> p(3), "authors.countRight" -> p(3)),
    Seq("authors.countLeft" -> p(3), "authors.countRight" -> p(4)),
    Seq("authors.countLeft" -> p(3), "authors.countRight" -> p(7))
  )
  private val sideRows: Vector[Seq[(String, F)]] =
    Vector(Seq.empty, Seq("exactId.conflictsLeft" -> p(1)))
  private val doiRows: Vector[Seq[(String, F)]] =
    Vector(Seq.empty, Seq("exactId.doiShared" -> p(1)), Seq("exactId.doiShared" -> p(0)))

  private lazy val workLattice: Vector[MatchCandidate] =
    for {
      t <- titleRows
      y <- yearRows
      fa <- firstRows
      k <- keyRows
      tm <- teamRows
      s <- sideRows
      d <- doiRows
    } yield work((t ++ y ++ fa ++ k ++ tm ++ s ++ d): _*)

  private val nameRows: Vector[Seq[(String, F)]] = Vector(
    Seq("name.familyEqual" -> ml),
    Seq(
      "name.familyEqual" -> p(1),
      "name.firstGivenEqual" -> p(0),
      "name.initialsCompatible" -> p(1)
    ),
    Seq("name.familyEqual" -> p(1), "name.initialsCompatible" -> p(0)),
    fullName,
    Seq(
      "name.familyEqual" -> p(1),
      "name.firstGivenEqual" -> p(1),
      "name.initialsCompatible" -> p(1)
    ),
    Seq("name.familyEqual" -> p(1), "name.initialsCompatible" -> p(1)),
    Seq("name.familyEqual" -> p(1), "name.initialsCompatible" -> ml),
    Seq(
      "name.familyEqual" -> p(0),
      "name.familyEditDistance" -> p(1),
      "name.initialsCompatible" -> p(1)
    ),
    Seq(
      "name.familyEqual" -> p(0),
      "name.familyEditDistance" -> p(3),
      "name.initialsCompatible" -> p(1)
    )
  )
  private val contextRows: Vector[Seq[(String, F)]] = Vector(
    Seq("work.exactIdShared" -> p(0)),
    Seq("work.exactIdShared" -> p(1)),
    Seq("work.exactIdShared" -> p(1), "position.right" -> p(1)),
    Seq(
      "work.titleTokenInter" -> p(3),
      "work.titleTokenUnion" -> p(3),
      "work.yearDistance" -> p(0)
    ),
    Seq(
      "work.titleTokenInter" -> p(3),
      "work.titleTokenUnion" -> p(3),
      "work.yearDistance" -> p(0),
      "position.right" -> p(1)
    )
  )
  private val coauthorRows: Vector[Seq[(String, F)]] = Vector(
    Seq("coauthor.keyInter" -> mb),
    Seq("coauthor.keyInter" -> p(3), "coauthor.keyUnion" -> p(6)),
    Seq("coauthor.keyInter" -> p(2), "coauthor.keyUnion" -> p(6)),
    Seq("coauthor.keyInter" -> p(1), "coauthor.keyUnion" -> p(6)),
    Seq("coauthor.keyInter" -> p(0), "coauthor.keyUnion" -> p(4)),
    Seq("coauthor.keyInter" -> p(0), "coauthor.keyUnion" -> p(2))
  )
  private val teamSizeRows: Vector[Seq[(String, F)]] = Vector(
    Seq("teamSize.left" -> p(4), "teamSize.right" -> p(5)),
    Seq("teamSize.left" -> p(4), "teamSize.right" -> p(4))
  )
  private val orcidRows: Vector[Seq[(String, F)]] =
    Vector(Seq.empty, Seq("exactId.orcidShared" -> p(1)), Seq("exactId.orcidShared" -> p(0)))

  private lazy val mentionLattice: Vector[MatchCandidate] =
    for {
      n <- nameRows
      (ctx, i) <- contextRows.zipWithIndex
      co <- if (i == 0) coauthorRows else Vector(Seq.empty[(String, F)])
      tm <- teamSizeRows
      s <- sideRows
      o <- orcidRows
    } yield mention((n ++ ctx ++ co ++ tm ++ s ++ o): _*)

  // The frozen scoring vectors' feature lists (match-scoring-vectors.synthetic.json) are 4-entry
  // digest inputs, not catalogs: no candidate carries them, so they are admission cases below.
  private lazy val samples: Vector[(String, MatchCandidate)] = Vector(
    "CandidateSamples.workCandidate" -> CandidateSamples.workCandidate,
    "CandidateSamples.mentionCandidate" -> CandidateSamples.mentionCandidate,
    "MatchingFixtures.work()" -> work(),
    "MatchingFixtures.mention()" -> mention()
  )

  private lazy val corpus: Vector[(String, MatchCandidate)] =
    samples ++ examples ++
      workLattice.zipWithIndex.map { case (c, i) => ("WORK cell " + i) -> c } ++
      mentionLattice.zipWithIndex.map { case (c, i) => ("MENTION cell " + i) -> c }

  // ---- GuardVariant.Frozen reproduces decide ------------------------------------------------------

  test("GuardVariant.Frozen is the label's guard set: every guard on, named rows, G_S = 10") {
    assertResult(GuardVariant(true, true, true, true, 10L))(GuardVariant.Frozen)
    assertResult(MatchScoringV1.G_S)(GuardVariant.Frozen.supportingGroupMin)
  }

  test("corpus size: 4 samples, 16 worked examples, 16,200 WORK and 1,080 MENTION cells") {
    assertResult(4)(samples.size)
    assertResult(16)(examples.size)
    assertResult(9 * 5 * 3 * 5 * 4 * 2 * 3)(workLattice.size)
    assertResult(16200)(workLattice.size)
    assertResult(9 * (6 + 4) * 2 * 2 * 3)(mentionLattice.size)
    assertResult(1080)(mentionLattice.size)
    assertResult(17300)(corpus.size)
  }

  test(
    "Frozen reproduces decide's tier, rule, pre-band outcome, path, W and support: 17,300 cases"
  ) {
    val rules = scala.collection.mutable.Set.empty[String]
    val tiers = scala.collection.mutable.Map.empty[Int, Int]
    var routed = 0
    corpus.foreach { case (name, c) =>
      val r = decide(c)
      val v = eval(c, Frozen)
      assertResult(r.trace.tier, name + " tier")(v.tier)
      assertResult(r.trace.decidingRule, name + " rule")(v.rule)
      assertResult(r.decision.rulesFired.head, name + " first rule")(v.rule)
      val preBand = if (r.trace.routedToBand) None else Some(r.decision.outcome)
      assertResult(preBand, name + " pre-band outcome")(v.outcome)
      val path =
        if (r.trace.routedToBand) MatchPath.Probabilistic else r.decision.matchPath.get
      assertResult(path, name + " path")(v.path)
      assertResult(r.trace.w, name + " W")(v.w)
      assertResult(r.trace.supportingGroups, name + " supporting groups")(v.supportingGroups)
      rules += v.rule
      tiers(v.tier) = tiers.getOrElse(v.tier, 0) + 1
      if (v.outcome.isEmpty) routed += 1
    }
    // Every rule of tiers 1 to 3 (Appendix A) is reached, so the comparison covers each of them.
    val expected = Set(
      "X-W-DOI-SHARED-SIDE-CONFLICT",
      "X-W-DOI-SHARED-UNCORROBORATED",
      "X-W-DOI-SHARED",
      "X-W-DOI-DISJOINT-CONTRADICTED",
      "X-W-DOI-DISJOINT",
      "X-M-ORCID-SHARED-SIDE-CONFLICT",
      "X-M-ORCID-SHARED-NAME-INCOMPATIBLE",
      "X-M-ORCID-SHARED-NAME-UNCOMPARABLE",
      "X-M-ORCID-SHARED",
      "X-M-ORCID-DISJOINT-CONTRADICTED",
      "X-M-ORCID-DISJOINT",
      "D-W-TITLE-YEAR-AUTHORS",
      "D-M-SAME-WORK-SLOT-NAME",
      "P-ACCEPT",
      "P-REJECT",
      "P-SINGLE-GROUP-GUARD",
      "P-SIDE-CONFLICT-GUARD",
      "P-SAME-WORK-POSITION-GUARD",
      "P-LLM-BAND",
      "P-UNRESOLVED-BAND"
    )
    assertResult(expected)(rules.toSet)
    assertResult(Set(1, 2, 3))(tiers.keySet.toSet)
    assert(routed > 0)
  }

  test("tier 3 under Frozen equals MatchScoringV1.tier3 at every boundary") {
    for {
      w <- -60L to 100L
      n <- 0 to 3
      side <- Vector(false, true)
      position <- Vector(false, true)
    } {
      val (rule, outcome, _) = MatchScoringV1.tier3(w, n, side, position)
      assertResult((rule, outcome), (w, n, side, position))(
        MatchScoringVariants.tier3Under(Frozen, w, n, side, position)
      )
    }
  }

  // ---- every ablation changes the guard only -------------------------------------------------------

  test("every EV section 6 ablation changes the tier-3 guard only, never tiers 1 and 2 or W") {
    ablations.foreach { case (label, variant) =>
      var changed = 0
      corpus.foreach { case (name, c) =>
        val f = eval(c, Frozen)
        val v = eval(c, variant)
        val at = label + ", " + name
        assertResult(f.tier, at + " tier")(v.tier)
        assertResult(f.w, at + " W")(v.w)
        assertResult(f.path, at + " path")(v.path)
        if (f.tier != 3) assertResult(ruleAndOutcome(f), at)(ruleAndOutcome(v))
        else if (ruleAndOutcome(f) != ruleAndOutcome(v)) {
          changed += 1
          // Only the W >= T_A rows depend on a guard; every other row depends on W alone.
          assert(f.w >= MatchScoringV1.T_A, at)
          assert(GuardRules(f.rule) && GuardRules(v.rule), at + ": " + f.rule + " -> " + v.rule)
        }
      }
      assert(changed > 0, label + " changes no corpus case")
    }
  }

  test("the guard switches do not change which groups support; the supporting-group rule does") {
    corpus.foreach { case (name, c) =>
      val f = eval(c, Frozen)
      Vector(AllGuardsOff, SingleGroupOff, SideConflictOff, SameWorkPositionOff).foreach { v =>
        assertResult(f.supportingGroups, name)(eval(c, v).supportingGroups)
      }
    }
  }

  // ---- one synthetic case per EV section 6 variant whose outcome differs from Frozen ---------------

  private def differs(
      c: MatchCandidate,
      variant: GuardVariant,
      frozen: (String, Option[MatchOutcome]),
      under: (String, Option[MatchOutcome])
  ): Unit = {
    assertResult(frozen, "Frozen")(ruleAndOutcome(eval(c, Frozen)))
    assertResult(under, "variant " + variant)(ruleAndOutcome(eval(c, variant)))
    assert(eval(c, Frozen).outcome != eval(c, variant).outcome)
  }

  private val accept = ("P-ACCEPT", Some(MatchOutcome.Accepted))

  test("all guards off: E11 (one supporting group, W = 40) is accepted") {
    differs(work(e11Features: _*), AllGuardsOff, ("P-SINGLE-GROUP-GUARD", None), accept)
  }

  test("all guards off: a side-conflict pair and a same-work position pair are accepted") {
    val side = work((e4Features :+ ("exactId.conflictsLeft" -> p(1))): _*)
    differs(side, AllGuardsOff, ("P-SIDE-CONFLICT-GUARD", None), accept)
    differs(mention(e12Features: _*), AllGuardsOff, ("P-SAME-WORK-POSITION-GUARD", None), accept)
  }

  test("single-group guard off alone: E11 is accepted") {
    differs(work(e11Features: _*), SingleGroupOff, ("P-SINGLE-GROUP-GUARD", None), accept)
  }

  test("side-conflict guard off alone: three supporting groups with a side conflict, W = 80") {
    val c = work((e4Features :+ ("exactId.conflictsLeft" -> p(1))): _*)
    assertResult(80L)(eval(c, Frozen).w)
    assertResult(3)(eval(c, Frozen).supportingGroups)
    differs(c, SideConflictOff, ("P-SIDE-CONFLICT-GUARD", None), accept)
    // The other single switches keep the guard.
    assertResult(("P-SIDE-CONFLICT-GUARD", None))(ruleAndOutcome(eval(c, SingleGroupOff)))
    assertResult(("P-SIDE-CONFLICT-GUARD", None))(ruleAndOutcome(eval(c, SameWorkPositionOff)))
  }

  test("same-work position guard off alone: E12 (W = 40, two supporting groups) is accepted") {
    val c = mention(e12Features: _*)
    assertResult(2)(eval(c, Frozen).supportingGroups)
    differs(c, SameWorkPositionOff, ("P-SAME-WORK-POSITION-GUARD", None), accept)
    assertResult(("P-SAME-WORK-POSITION-GUARD", None))(ruleAndOutcome(eval(c, SingleGroupOff)))
  }

  test("(i) named-row off with G_S 10: E13's weak AUTHORS hints (+10) support, so it accepts") {
    val c = work(e13Features: _*)
    assertResult(1)(eval(c, Frozen).supportingGroups)
    assertResult(2)(eval(c, NamedOffMin10).supportingGroups)
    differs(c, NamedOffMin10, ("P-SINGLE-GROUP-GUARD", None), accept)
  }

  test("(ii) named-row off with G_S 1: YEAR_DIST_1 (+3) supports beside an equal title") {
    val c = work(e11Features.filterNot(_._1 == "year.distance") :+ ("year.distance" -> p(1)): _*)
    assertResult(43L)(eval(c, Frozen).w)
    assertResult(1)(eval(c, Frozen).supportingGroups)
    assertResult(2)(eval(c, NamedOffMin1).supportingGroups)
    differs(c, NamedOffMin1, ("P-SINGLE-GROUP-GUARD", None), accept)
    // (i) keeps the minimum of 10, so YEAR (+3) still does not support there.
    assertResult(("P-SINGLE-GROUP-GUARD", None))(ruleAndOutcome(eval(c, NamedOffMin10)))
  }

  test("(iii) named-row on with G_S 15: E14's AUTHORS (+10) no longer supports, so it is held") {
    val c = work(e14Features: _*)
    assertResult(2)(eval(c, Frozen).supportingGroups)
    assertResult(1)(eval(c, NamedOnMin15).supportingGroups)
    differs(c, NamedOnMin15, accept, ("P-SINGLE-GROUP-GUARD", None))
  }

  // ---- admission: decide's check 3, same codes and details -------------------------------------------

  private def decideRefusal(c: MatchCandidate): MatchingRefusal =
    MatchScoringV1.decide(c, inputs, DecisionRun) match {
      case Left(r)  => r
      case Right(x) => fail("expected a Left, got " + x)
    }

  test("exact-ID flag pairs the catalog does not allow: the same Left as decide") {
    val pairs = Vector(p(0) -> p(0), p(1) -> p(1), p(1) -> mr, p(0) -> mb, ml -> p(0), ml -> mr)
    val cases = pairs.flatMap { case (s, d) =>
      Vector(
        work("exactId.doiShared" -> s, "exactId.doiDisjoint" -> d),
        mention("exactId.orcidShared" -> s, "exactId.orcidDisjoint" -> d)
      )
    }
    assertResult(12)(cases.size)
    cases.foreach { c =>
      val expected = decideRefusal(c)
      assertResult("INVALID_FEATURE_LIST")(expected.code)
      Vector(Frozen, AllGuardsOff, NamedOffMin1).foreach { v =>
        assertResult(Left(expected))(evaluateUnderVariant(c.subjectKind, c.features, v))
      }
    }
  }

  test("a list that is not the candidate-features-v1 catalog: INVALID_FEATURE_LIST") {
    val mentionBad =
      featuresOf(CandidateFeatures.mentionCatalog, mentionDefaults + ("position.left" -> ml))
    val workShort = work().features.tail
    val workAsMention = work().features
    val v2Work = workV2.features
    val cases = Vector(
      (SourceSubjectKind.Mention, mentionBad),
      (SourceSubjectKind.Work, workShort),
      (SourceSubjectKind.Mention, workAsMention),
      (SourceSubjectKind.Work, v2Work),
      (SourceSubjectKind.Work, vectorFeatures("workFeatures")),
      (SourceSubjectKind.Mention, vectorFeatures("mentionFeatures"))
    )
    cases.foreach { case (kind, features) =>
      val problems = MatchCandidate.featureProblems("candidate-features-v1", kind, features)
      assert(problems.nonEmpty)
      assertResult(Left(MatchingRefusal.fromErrors("INVALID_FEATURE_LIST", problems)))(
        evaluateUnderVariant(kind, features, Frozen)
      )
    }
  }

  test("a kind with no candidate-features-v1 catalog: INVALID_FEATURE_LIST, as decide words it") {
    Vector(SourceSubjectKind.Institution, SourceSubjectKind.Topic).foreach { kind =>
      assertResult(
        Left(
          MatchingRefusal(
            "INVALID_FEATURE_LIST",
            "the candidate-features-v1 catalog has no entry for the candidate's kind"
          )
        )
      )(evaluateUnderVariant(kind, work().features, Frozen))
    }
  }

  test("null arguments and a null feature are INVALID_INPUT, never an exception") {
    val f = work().features
    assertResult(Left("INVALID_INPUT"))(
      evaluateUnderVariant(null, f, Frozen).left.map(_.code)
    )
    assertResult(Left("INVALID_INPUT"))(
      evaluateUnderVariant(SourceSubjectKind.Work, null, Frozen).left.map(_.code)
    )
    assertResult(Left("INVALID_INPUT"))(
      evaluateUnderVariant(SourceSubjectKind.Work, f, null).left.map(_.code)
    )
    assertResult(Left("INVALID_INPUT"))(
      evaluateUnderVariant(SourceSubjectKind.Work, f.updated(0, null), Frozen).left.map(_.code)
    )
  }
}
