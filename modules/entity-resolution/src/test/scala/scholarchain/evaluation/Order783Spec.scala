package scholarchain.evaluation

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{FeatureStatus, MatchOutcome, MatchPath}
import scholarchain.matching.GuardVariant

import TestSupport.*

/** Work order 5A-ER-EVAL-R8B (record 783):
  *   - item 3, the EV §6 ablations through the core scorer (`MatchScoringVariants`), with the
  *     frozen-cell self-check, one changed outcome per ablation, the "not computed" fallback and
  *     the label-free "decisions only" check;
  *   - item 4, review 780 P1-1: no HELD-OUT report on the EV §1.1 sets.
  * SYN fixtures only; no label file and no real run is read.
  */
class Order783Spec extends AnyFunSuite {

  private type F = (FeatureStatus, Option[Long])
  private def pv(v: Long): F = (FeatureStatus.Present, Some(v))

  private val run = SyntheticFixtures.runId("SYN-decision-run")
  private val Stub = Vector("L-ROUTED", "L-STUB-ABSTAIN")

  /** A decision as the evaluation reads it, from one SYN pair, without its label. */
  private def scored(s: SynPair): ScoredDecision = {
    val d = SyntheticFixtures.decision(s, run)
    ScoredDecision(
      d,
      s.kind,
      d.candidateId.get.value,
      Outcome.of(d.outcome),
      d.matchPath.get,
      d.rulesFired,
      d.scoring.reasonCodes,
      s.w,
      d.scoring.score,
      d.scoring.features,
      d.decisionId.value,
      run.value,
      d.provenance.sources
    )
  }

  private def pair(name: String): SynPair = SyntheticFixtures.Pairs.find(_.name == name).get

  /** A new SYN pair: a copy of `base` with its recorded rule, outcome, path, W and features. */
  private def syn(
      base: String,
      name: String,
      rules: Vector[String],
      outcome: MatchOutcome,
      path: MatchPath,
      w: Long,
      features: Vector[(String, F)]
  ): SynPair =
    pair(base).copy(
      name = name,
      rules = rules,
      outcome = outcome,
      path = path,
      w = w,
      features = features
    )

  private def spec(id: String): GuardVariant = Ablation.Specs.find(_.id == id).get.variant

  private def outcomeUnder(s: SynPair, id: String): Outcome =
    Ablation.outcome(scored(s), spec(id)).fold(m => fail(m), identity)

  private def title40 = Vector(
    "title.tokensEqual" -> pv(1),
    "title.tokenInter" -> pv(3),
    "title.tokenUnion" -> pv(3),
    "title.tokenCountLeft" -> pv(3),
    "title.tokenCountRight" -> pv(3)
  )

  // ---- the ablation set is EV §6's ------------------------------------------------------------------

  test("the seven ablations are EV §6's, in its order, and change the guard only") {
    val F = GuardVariant.Frozen
    assert(
      Ablation.Specs.map(_.variant) == Vector(
        GuardVariant(false, false, false, true, 10L),
        GuardVariant(false, true, true, true, 10L),
        GuardVariant(true, false, true, true, 10L),
        GuardVariant(true, true, false, true, 10L),
        GuardVariant(true, true, true, false, 10L),
        GuardVariant(true, true, true, false, 1L),
        GuardVariant(true, true, true, true, 15L)
      )
    )
    assert(F == GuardVariant(true, true, true, true, 10L))
    // The G_S values of (ii) and (iii) are the freeze grid's.
    assert(Ablation.Specs.drop(5).map(_.variant.supportingGroupMin) == Sensitivity.GsAblation)
    assert(Ablation.Specs.map(_.id).distinct.size == 7)
  }

  // ---- the frozen-cell self-check ---------------------------------------------------------------------

  test("self-check: the frozen guard variant reproduces every SYN decision's rule, W and outcome") {
    SyntheticFixtures.Pairs.foreach { s =>
      val d = scored(s)
      assert(Ablation.frozenProblem(d).isEmpty, s.name + ": " + Ablation.frozenProblem(d))
      val v = Ablation.evaluate(d, GuardVariant.Frozen).toOption.get
      assert(v.w == s.w && v.rule == s.rules.head, s.name)
      // The band-under-stub rule: a routed pair is UNRESOLVED.
      if (v.outcome.isEmpty) assert(d.outcome == Outcome.Unresolved, s.name)
    }
    Kind.ordered.foreach { k =>
      val items = SyntheticFixtures.Pairs.zipWithIndex.collect {
        case (s, i) if s.kind == k => (i + 1, scored(s))
      }
      assert(Ablation.selfCheck(items).isEmpty && Sensitivity.preCheck(items).isEmpty, k.token)
    }
  }

  test("self-check: a rule, W or outcome the features do not give, or a live adjudication, fails") {
    val w07 = scored(pair("SYN-W07"))
    assert(
      Ablation.frozenProblem(w07.copy(rulesFired = Vector("P-REJECT"))).exists(_.contains("rule"))
    )
    assert(Ablation.frozenProblem(w07.copy(w = 45L)).exists(_.contains("POINTS=<W>")))
    assert(
      Ablation.frozenProblem(w07.copy(outcome = Outcome.Rejected)).exists(_.contains("outcome"))
    )
    val w09 = scored(pair("SYN-W09"))
    val live = w09.copy(rulesFired = Vector("P-LLM-BAND", "L-ROUTED", "L-REJECT"))
    assert(Ablation.frozenProblem(live).contains("ablation is defined only under the offline stub"))
    // A feature list that is not the catalog is refused by the core scorer, code only.
    val wrongKind = scored(pair("SYN-M03")).copy(kind = Kind.Work)
    val m = Ablation.frozenProblem(wrongKind).get
    assert(m == "the core scorer refused the recorded features: INVALID_FEATURE_LIST")
  }

  // ---- one changed outcome per ablation -----------------------------------------------------------------

  test(
    "all guards off, and the single-group guard off alone: SYN-W11 (TITLE alone, W = 40) accepts"
  ) {
    val w11 = pair("SYN-W11")
    assert(scored(w11).outcome == Outcome.Unresolved)
    assert(outcomeUnder(w11, "all-guards-off") == Outcome.Accepted)
    assert(outcomeUnder(w11, "single-group-guard-off") == Outcome.Accepted)
    assert(outcomeUnder(w11, "side-conflict-guard-off") == Outcome.Unresolved)
  }

  test("side-conflict guard off alone: two supporting groups with a side conflict accept") {
    val s = syn(
      "SYN-W11",
      "SYN-W-SIDE",
      "P-SIDE-CONFLICT-GUARD" +: Stub,
      MatchOutcome.Unresolved,
      MatchPath.LlmAdjudicated,
      50L,
      title40 ++ Vector("year.distance" -> pv(0), "exactId.conflictsLeft" -> pv(1))
    )
    assert(Ablation.frozenProblem(scored(s)).isEmpty)
    assert(outcomeUnder(s, "side-conflict-guard-off") == Outcome.Accepted)
    assert(outcomeUnder(s, "all-guards-off") == Outcome.Accepted)
    assert(outcomeUnder(s, "single-group-guard-off") == Outcome.Unresolved)
  }

  test("same-work position guard off alone: SYN-M09 (positions differ, W = 40) accepts") {
    val m09 = pair("SYN-M09")
    assert(scored(m09).outcome == Outcome.Unresolved)
    assert(outcomeUnder(m09, "same-work-position-guard-off") == Outcome.Accepted)
    assert(outcomeUnder(m09, "single-group-guard-off") == Outcome.Unresolved)
  }

  test("(i) named-row off with G_S 10: two weak AUTHORS hints (+10) support, so it accepts") {
    val s = syn(
      "SYN-W11",
      "SYN-W-WEAK-AUTHORS",
      "P-SINGLE-GROUP-GUARD" +: Stub,
      MatchOutcome.Unresolved,
      MatchPath.LlmAdjudicated,
      50L,
      title40 ++ Vector(
        "authors.keyInter" -> pv(5),
        "authors.keyUnion" -> pv(10),
        "authors.countLeft" -> pv(3),
        "authors.countRight" -> pv(3)
      )
    )
    assert(Ablation.frozenProblem(scored(s)).isEmpty)
    assert(outcomeUnder(s, "i-named-row-off-gs-10") == Outcome.Accepted)
    assert(outcomeUnder(s, "iii-named-row-on-gs-15") == Outcome.Unresolved)
  }

  test("(ii) named-row off with G_S 1: YEAR_DIST_1 (+3) supports beside an equal title") {
    val s = syn(
      "SYN-W11",
      "SYN-W-YEAR-1",
      "P-SINGLE-GROUP-GUARD" +: Stub,
      MatchOutcome.Unresolved,
      MatchPath.LlmAdjudicated,
      43L,
      title40 ++ Vector("year.distance" -> pv(1))
    )
    assert(Ablation.frozenProblem(scored(s)).isEmpty)
    assert(outcomeUnder(s, "ii-named-row-off-gs-1") == Outcome.Accepted)
    assert(outcomeUnder(s, "i-named-row-off-gs-10") == Outcome.Unresolved)
  }

  test("(iii) named-row on with G_S 15: SYN-W07's YEAR (+10) no longer supports, so it is held") {
    val w07 = pair("SYN-W07")
    assert(scored(w07).outcome == Outcome.Accepted)
    assert(outcomeUnder(w07, "iii-named-row-on-gs-15") == Outcome.Unresolved)
    assert(outcomeUnder(w07, "ii-named-row-off-gs-1") == Outcome.Accepted)
  }

  // ---- wired into the evaluation and the report -----------------------------------------------------

  test("the synthetic run reports every ablation under the POST-HOC heading, with change counts") {
    val r = Runner.synthetic().fold(p => fail(p.mkString("; ")), identity)
    val set = r.sets.head
    val work = set.ablation.find(_._1 == Kind.Work).get._2.toOption.get
    val mention = set.ablation.find(_._1 == Kind.Mention).get._2.toOption.get
    assert(work.map(_.spec) == Ablation.Specs && mention.map(_.spec) == Ablation.Specs)
    def changed(cells: Vector[AblationCell], id: String) = cells.find(_.spec.id == id).get.changed
    // WORK: SYN-W11 accepts with the single-group guard off; SYN-W06 and SYN-W07 are held at
    // G_S 15 (YEAR +10). MENTION: SYN-M09 accepts with the position guard off.
    assert(changed(work, "all-guards-off") == 1 && changed(work, "single-group-guard-off") == 1)
    assert(changed(work, "iii-named-row-on-gs-15") == 2)
    assert(
      work.find(_.spec.id == "iii-named-row-on-gs-15").get.transitions ==
        Vector((Outcome.Accepted, Outcome.Unresolved) -> 2L)
    )
    assert(changed(mention, "same-work-position-guard-off") == 1)
    assert(
      changed(mention, "all-guards-off") == 1 && changed(mention, "side-conflict-guard-off") == 0
    )
    // Every ablation table has the kind's n; labels are the same as the headline's.
    Kind.ordered.foreach { k =>
      val head = set.kinds.find(_.kind == k).get.headline.table
      set.ablation.find(_._1 == k).get._2.toOption.get.foreach { c =>
        assert(c.metrics.table.total == head.total)
        Label.ordered.foreach(l => assert(c.metrics.table.rowTotal(l) == head.rowTotal(l)))
      }
    }
    val md = Report.markdown(r)
    assert(md.contains("## Threshold sensitivity: " + Sensitivity.Heading))
    assert(md.contains(Report.AblationStatement))
    assert(md.contains("#### SYN-b2 / WORK: ablation (A = 38, R = -9, T_L = 9)"))
    assert(
      md.contains("| (iii) named-row condition on, G_S = 15 | 2 | accepted to unresolved: 2 |")
    )
    assert(!md.contains("not computed: the core scorer") && !md.contains("mc1:"))
    val js = ujson.read(Report.json(r))
    val s = js("findings")(0)("sensitivityPostHoc")
    assert(s("heading").str == Sensitivity.Heading)
    assert(s("ablationStatement").str == Report.AblationStatement)
    assert(s("ablation")("WORK").arr.size == 7 && s("ablation")("MENTION").arr.size == 7)
    val iii = s("ablation")("WORK")(6)
    assert(iii("id").str == "iii-named-row-on-gs-15" && iii("variant")("G_S").num == 15)
    assert(iii("changed").num == 2 && iii("transitions")(0)("from").str == "accepted")
  }

  test("not computed: a decision the frozen guard variant does not reproduce degrades the kind") {
    // SYN-W07's features give W = 40; the recorded W is 45. The grid's own check passes (P-ACCEPT
    // at W >= 38 accepts in the frozen cell), so only the core-scorer replay finds it.
    val odd = pair("SYN-W06").copy(name = "SYN-W15", features = pair("SYN-W07").features)
    assert(Sensitivity.selfCheck(Vector((15, scored(odd)))).isEmpty)
    assert(Ablation.selfCheck(Vector((15, scored(odd)))).nonEmpty)
    val r = Runner
      .synthetic(SyntheticFixtures.build(pairs = SyntheticFixtures.Pairs :+ odd))
      .fold(p => fail(p.mkString("; ")), identity)
    val set = r.sets.head
    Vector(set.grid, set.sweep).foreach { cells =>
      assert(cells.find(_._1 == Kind.Work).get._2.left.toOption.get.contains("failed on 1 of 15"))
      assert(cells.find(_._1 == Kind.Mention).get._2.isRight)
    }
    val reason = set.ablation.find(_._1 == Kind.Work).get._2.left.toOption.get
    assert(reason.contains("failed on 1 of 15") && reason.contains("headline is unaffected"))
    assert(!reason.contains("card") && !reason.contains("mc1:"))
    assert(set.ablation.find(_._1 == Kind.Mention).get._2.isRight)
    // The headline stands; card lines go to the private refusal list only.
    assert(set.kinds.find(_.kind == Kind.Work).get.headline.table.total == 15)
    val card = SyntheticFixtures.Pairs.size + 1
    assert(set.refusals.exists(l => l.contains(f"card $card%03d") && l.contains("POINTS=<W>")))
    val md = Report.markdown(r)
    assert(md.contains("#### SYN-b2 / WORK: ablation (A = 38, R = -9, T_L = 9)\n\nNot computed: "))
    assert(!md.contains(f"card $card%03d"))
    val js = ujson.read(Report.json(r))
    assert(js("findings")(0)("sensitivityPostHoc")("ablation")("WORK")("notComputed").str == reason)
  }

  // ---- the label-free "decisions only" check -------------------------------------------------------

  test("decisions only: per-ablation outcome-change counts from the features, no label read") {
    val decisions = SyntheticFixtures.Pairs.map(scored)
    val result = Ablation.decisionsOnly(decisions).fold(m => fail(m.mkString("; ")), identity)
    val work = result.find(_._1 == Kind.Work).get._2
    val mention = result.find(_._1 == Kind.Mention).get._2
    assert(work.map(_.spec) == Ablation.Specs && work.forall(_.pairs == 14))
    assert(mention.forall(_.pairs == 10))
    assert(work.map(_.changed) == Vector(1L, 1L, 0L, 0L, 0L, 0L, 2L))
    assert(mention.map(_.changed) == Vector(1L, 0L, 0L, 1L, 0L, 0L, 0L))
    // The same counts as the labeled run's ablation cells.
    val r = Runner.synthetic().toOption.get
    Kind.ordered.foreach { k =>
      val cells = r.sets.head.ablation.find(_._1 == k).get._2.toOption.get
      assert(cells.map(_.changed) == result.find(_._1 == k).get._2.map(_.changed))
    }
    // Over an opened decision run: the same counts, from the Dc and the decision files alone.
    val input = SyntheticFixtures.build()
    val b = input.freeze.sets.head.binding.get
    val opened = DecisionRuns
      .load(
        Mode.Synthetic,
        DecisionRunExpectation(input.set, b.baseRunId, b.baseCompletionSha256, b.dcSha256),
        input.dcBytes,
        p => input.files.get(p).toRight("")
      )
      .fold(m => fail(m.mkString("; ")), identity)
    assert(Ablation.decisionsOnly(opened) == Right(result))
    val text = Ablation.decisionsOnlyText(Right(result))
    assert(
      text.contains("WORK iii-named-row-on-gs-15: 2 of 14 change outcome (accepted->unresolved 2)")
    )
    assert(text.contains("MENTION same-work-position-guard-off: 1 of 10 change outcome"))
    assert(!text.contains("mc1:") && !text.contains("SYN-W") && !text.contains("card"))
  }

  test("decisions only: a failed self-check reports counts by reason, never an ID") {
    val decisions = SyntheticFixtures.Pairs.map(scored)
    val bad = decisions.updated(0, decisions(0).copy(w = 61L))
    val problems = Ablation.decisionsOnly(bad).left.toOption.get
    assert(
      problems == Vector("1 decision(s): the frozen guard variant does not reproduce POINTS=<W>")
    )
    val text = Ablation.decisionsOnlyText(Left(problems))
    assert(text.startsWith("ABLATION NOT COMPUTED") && !text.contains("mc1:"))
  }

  // ---- item 4 (review 780 P1-1): no HELD-OUT report on the EV §1.1 sets --------------------------

  private def realTree(): (SyntheticTreePaths, RealConstants) =
    SyntheticTree
      .writeWith(freshDir("o783-real-"), EvidenceClasses.Real, SyntheticTree.Options())
      .fold(m => fail(m), identity)

  private def text(p: java.nio.file.Path) =
    new String(Files.readAllBytes(p), StandardCharsets.UTF_8)

  /** A REAL-classed SYN tree whose freeze manifest pins `from` replaced by `to` (an EV §1.1
    * membership digest), with the authorization re-cited and its held-out member `first`.
    */
  private def onEvSet(
      from: RealConstants => String,
      to: String,
      constants: RealConstants => RealConstants,
      first: Option[String]
  ): (SyntheticTreePaths, RealConstants) = {
    val (t, c) = realTree()
    val old = text(t.freeze)
    assert(old.split(from(c), -1).length == 2, "the digest occurs once in the freeze manifest")
    val bytes = old.replace(from(c), to).getBytes(StandardCharsets.UTF_8)
    Files.write(t.freeze, bytes)
    SyntheticTree.rewriteAuthorization(
      t,
      _.copy(
        freezeManifestSha256 = Digests.sha256Hex(bytes),
        heldOutResultFreezeSha256 = Some(first),
        labelsSeenDuringTuning = Some(false)
      )
    )
    (t, constants(c))
  }

  private def evaluate(t: SyntheticTreePaths, c: RealConstants) = {
    val session = new EvaluationSession(Mode.Evaluate, c)
    (Runner.fromFiles(session, t.authorization, t.freeze, t.repoRoot, t.reportDir), session)
  }

  private val FourE = "3f1e11fa075ba1db5e480dcdc1bce8c490ce7727745fdc155de7a57d514849a4"

  test("P1-1: a null held-out member on the b2 set is refused at E2, before any return file") {
    val (t, c) = onEvSet(
      _.b2Membership,
      FreezeManifest.Real.B2Membership,
      _.copy(b2Membership = FreezeManifest.Real.B2Membership),
      None
    )
    val (o, session) = evaluate(t, c)
    assert(o.status == 1 && o.codes == Vector(Codes.HeldOutAlreadyPublished -> 1), o.details)
    assert(o.step.contains("E2") && !o.labelsRead)
    assert(!session.events.exists(_.startsWith("RETURN_FILE_HASHED")))
    assert(!Files.exists(t.reportDir))
    val console = o.codes.map(_._1)
    assert(console == Vector("HELD_OUT_RESULT_ALREADY_PUBLISHED"))
  }

  test("P1-1: a null held-out member on the 4e set is refused too; a named first freeze is not") {
    val (u, d) = onEvSet(
      _ => SyntheticFixtures.hex64("SYN-4e-membership"),
      FourE,
      _.copy(fourEMembershipPrefix = FourE.take(8), fourEMembershipSuffix = FourE.takeRight(4)),
      None
    )
    val (o, _) = evaluate(u, d)
    assert(
      o.codes == Vector(Codes.HeldOutAlreadyPublished -> 1) && o.step.contains("E2"),
      o.details
    )
    // Naming the first published freeze manifest passes E2: the run goes on to E3, where this SYN
    // tree's package (whose membership is not the real b2 digest) is refused, before any label.
    val (v, e) = onEvSet(
      _.b2Membership,
      FreezeManifest.Real.B2Membership,
      _.copy(b2Membership = FreezeManifest.Real.B2Membership),
      Some(Digests.sha256Hex("SYN-first-published-freeze"))
    )
    val (p, _) = evaluate(v, e)
    assert(!p.codes.exists(_._1 == Codes.HeldOutAlreadyPublished) && !p.labelsRead, p.details)
    assert(!p.step.contains("E2"), p.step)
  }

  test("P1-1: SYN sets keep the R7 rule; the help text states the refusal") {
    val (t, c) = realTree()
    val freeze = FreezeManifest.parseWith(Files.readAllBytes(t.freeze), Mode.Evaluate, c)
    assert(!PublishedHeldOut.pinsEvaluationSets(freeze.toOption.get))
    val real = freeze.toOption.get
    val b2 = real.sets.head.copy(membershipSha256 = FreezeManifest.Real.B2Membership)
    assert(PublishedHeldOut.pinsEvaluationSets(real.copy(sets = Vector(b2))))
    val fourE = real.sets(1).copy(membershipSha256 = FourE)
    assert(PublishedHeldOut.pinsEvaluationSets(real.copy(sets = Vector(real.sets.head, fourE))))
    assert(EvaluationCli.HeldOut.contains(Codes.HeldOutAlreadyPublished))
    assert(EvaluationCli.Help.contains("record 766"))
  }
}
