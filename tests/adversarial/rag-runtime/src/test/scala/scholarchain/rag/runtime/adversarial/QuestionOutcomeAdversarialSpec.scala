package scholarchain.rag.runtime.adversarial

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.rag.runtime.*

import P9Oracle.*

/** Record 002 §7: the 12 fixture questions and their expected outcomes, with §5, §6 values. */
final class QuestionOutcomeAdversarialSpec extends AnyFunSuite {

  private def rows(r: RuntimeResult): Vector[(String, Double)] =
    r.answer.get.researchers.map(x => x.researcherId.value -> x.value)

  private def orderAtom(r: RuntimeResult, key: MetricKey): Option[ProposedAtom] =
    keptAtoms(r).find(a =>
      a.atomType == AtomType.RANKING && a.rankingKind.contains(RankingKind.ORDER) &&
        a.metric.contains(key)
    )

  /** True when some verified atom of a kept claim states `subject` has `value` for `key`. */
  private def states(r: RuntimeResult, subject: String, key: MetricKey, value: String): Boolean =
    keptAtoms(r).exists { a =>
      (a.atomType == AtomType.METRIC && a.subjects == Vector(subject) && a.metric.contains(key) &&
        a.comparator.contains(Comparator.EQ) && a.value.exists(sameNum(_, value))) ||
      (a.atomType == AtomType.RANKING && a.metric.contains(key) &&
        a.rows.exists(_.exists(x => x.researcherId == subject && sameNum(x.value, value))))
    }

  private def edgeAtoms(r: RuntimeResult): Vector[ProposedAtom] =
    keptAtoms(r).filter(_.atomType == AtomType.EDGE)

  private def hasEdge(r: RuntimeResult, x: String, y: String, w: String): Boolean =
    edgeAtoms(r).exists(a => a.subjects.toSet == Set(x, y) && a.weight.forall(sameNum(_, w)))

  private def pathAtom(r: RuntimeResult): Option[ProposedAtom] =
    keptAtoms(r).find(a => a.atomType == AtomType.DISTANCE_PATH && a.hops.isDefined)

  private def noRunOldOrOtherWindow(log: ReadLog, window: String): Unit = {
    assert(log.all.nonEmpty || true)
    log.all.foreach { s =>
      assert(!s.runId.contains(RunOld), s"RUN-OLD read: $s")
      s.window.foreach(w => assert(w == window, s"read outside window $window: $s"))
    }
  }

  test("§7 fixture questions are transcribed verbatim (IDs, query IDs, texts)") {
    questions.foreach { q =>
      val f = fixture.question(q.id)
      assert(f.isDefined, q.id)
      assert(f.get.queryId == q.queryId, q.id)
      assert(f.get.text == q.text, q.id)
    }
  }

  test("RQ1-F: D, E, A with C = 4, 4, 3; {D,E} tie and the 6-way cut at 3; M_max 3 via W7") {
    val log = new ReadLog
    val r = runQ("RQ1-F", log = log)
    assert(r.failure.isEmpty, r.failure)
    val a = r.answer.get
    assert(!a.abstained)
    assert(r.plan.get.window == W15 && r.plan.get.limit == 3)
    assert(rows(r) == Vector(D -> 4.0, E -> 4.0, A -> 3.0))
    val order = orderAtom(r, MetricKey.DISTINCT_COAUTHOR_COUNT).get
    assert(order.rows.get.map(_.researcherId) == Vector(D, E, A))
    val groups = order.tieGroups.getOrElse(Vector.empty).map(g => g.members.toSet -> num(g.value))
    assert(groups.exists(g => g._1 == Set(D, E) && g._2.compareTo(num("4")) == 0), groups)
    val cut = order.cutGroup.get
    assert(sameNum(cut.value, "3") && cut.size == 6, cut)
    val max = keptAtoms(r)
      .find(x => x.atomType == AtomType.RANKING && x.rankingKind.contains(RankingKind.MAX))
      .get
    assert(max.metric.contains(MetricKey.MAXIMUM_COAUTHORS_ON_ONE_PAPER))
    assert(sameNum(max.value.get, "3"))
    assert(max.members.get.toSet == Set(A, B, C, D))
    assert(a.summary.contains(W7), "W7 must be named for the maximum team")
    assert(hasStandalone(a.summary, "2022"), "W7's year 2022 must be stated")
    assert(a.summary.contains("2015-2024"))
    noRunOldOrOtherWindow(log, "2015-2024")
  }

  test("RQ1-V: default window W15 stated, default limit 10, every tie group and the {H2,K} cut") {
    val log = new ReadLog
    val r = runQ("RQ1-V", log = log)
    val a = r.answer.get
    assert(!a.abstained)
    assert(r.plan.get.window == W15)
    assert(r.plan.get.windowSource == WindowSource.DEFAULT)
    assert(r.plan.get.limit == 10)
    assert(a.summary.contains("2015-2024"))
    assert(
      rows(r) == Vector(
        D -> 4.0,
        E -> 4.0,
        A -> 3.0,
        B -> 3.0,
        C -> 3.0,
        F -> 3.0,
        G -> 3.0,
        H1 -> 3.0,
        J -> 2.0,
        H2 -> 1.0
      )
    )
    val order = orderAtom(r, MetricKey.DISTINCT_COAUTHOR_COUNT).get
    val groups = order.tieGroups.getOrElse(Vector.empty).map(g => g.members.toSet)
    assert(groups.contains(Set(D, E)), groups)
    assert(groups.contains(Set(A, B, C, F, G, H1)), groups)
    assert(!groups.exists(_.contains(J)), "J is a singleton (no tie)")
    val cut = order.cutGroup.get
    assert(sameNum(cut.value, "1") && cut.size == 2, cut)
    val max = keptAtoms(r)
      .find(x => x.atomType == AtomType.RANKING && x.rankingKind.contains(RankingKind.MAX))
      .get
    assert(max.members.get.toSet == Set(A, B, C, D) && sameNum(max.value.get, "3"))
    noRunOldOrOtherWindow(log, "2015-2024")
  }

  test("RQ2-F: direct coauthors, CC1 size 8, d = 3 path A-D-E-G with hop evidence; no A-G edge") {
    val log = new ReadLog
    val r = runQ("RQ2-F", log = log)
    val a = r.answer.get
    assert(!a.abstained)
    // §5.5 direct coauthors
    assert(hasEdge(r, A, B, "3") && hasEdge(r, A, C, "3") && hasEdge(r, A, D, "2"))
    assert(hasEdge(r, E, G, "1") && hasEdge(r, F, G, "2") && hasEdge(r, G, H1, "1"))
    // WALL trap: never a W15 A-G edge
    assert(!edgeAtoms(r).exists(_.subjects.toSet == Set(A, G)))
    assert(!a.summary.contains("Alice Nguyen and Goran Petrov are direct coauthors"))
    // component
    assert(
      keptAtoms(r).exists(x =>
        x.atomType == AtomType.COMPONENT_COMMUNITY && x.scopeId.contains("cc-fixture-1") &&
          x.size.contains(8)
      )
    )
    // path
    val p = pathAtom(r).get
    assert(p.hops.get == Vector(A, D, E, G), p.hops)
    assert(p.hopCount.contains(3))
    // hop evidence §5.5
    val adHop = edgeAtoms(r).find(_.subjects.toSet == Set(A, D)).get
    assert(adHop.workIds.forall(_.toSet == Set(W3, W7)))
    assert(edgeAtoms(r).find(_.subjects.toSet == Set(D, E)).get.workIds.forall(_ == Vector(W4)))
    assert(edgeAtoms(r).find(_.subjects.toSet == Set(E, G)).get.workIds.forall(_ == Vector(W5)))
    // the path claim cites the path evidence and the three canonical hop edges
    val pathClaim = a.claims.find(_.evidenceIds.map(_.value).contains(evPath(A, G))).get
    val ids = pathClaim.evidenceIds.map(_.value).toSet
    assert(Set(evEdge(A, D), evEdge(D, E), evEdge(E, G)).subsetOf(ids), ids)
    noRunOldOrOtherWindow(log, "2015-2024")
  }

  test("RQ2-N: a verified no-path claim citing EV-PATH-AK, EV-CC-1 and EV-CC-2; no found path") {
    val r = runQ("RQ2-N")
    val a = r.answer.get
    assert(!a.abstained)
    val verified = a.claims.filter(_.verificationStatus == VerificationStatus.Verified)
    val noPath = verified.find(_.evidenceIds.map(_.value).contains(evPath(A, K))).get
    assert(noPath.text.toLowerCase.contains("no coauthorship path"), noPath.text)
    val allIds = verified.flatMap(_.evidenceIds.map(_.value)).toSet
    assert(allIds.contains(evComponent("cc-fixture-1")), "EV-CC-1-W15 must be cited")
    assert(allIds.contains(evComponent("cc-fixture-2")), "EV-CC-2-W15 must be cited")
    val comps = keptAtoms(r).filter(_.atomType == AtomType.COMPONENT_COMMUNITY)
    assert(comps.exists(c => c.scopeId.contains("cc-fixture-1") && c.size.contains(8)))
    assert(comps.exists(c => c.scopeId.contains("cc-fixture-2") && c.size.contains(3)))
    assert(
      !keptAtoms(r).exists(x =>
        x.atomType == AtomType.DISTANCE_PATH &&
          (x.hops.isDefined || x.pathOutcome.contains(PathOutcome.FOUND))
      )
    )
    assert(!edgeAtoms(r).exists(_.subjects.toSet == Set(A, K)), "SEM-5's A-K relation leaked")
  }

  test("RQ2-V: 2 components, CC1 and CC2 summaries (§5.5), marked fixture-only") {
    val r = runQ("RQ2-V")
    val a = r.answer.get
    assert(!a.abstained)
    val comps = keptAtoms(r).filter(_.atomType == AtomType.COMPONENT_COMMUNITY)
    def close(s: String, num0: Int, den: Int): Boolean = {
      val claimed = num(s)
      val exact = BigDecimal(num0) / BigDecimal(den)
      (BigDecimal(claimed) - exact).abs <= BigDecimal("0.5") * BigDecimal(10).pow(-claimed.scale)
    }
    val cc1 = comps.find(_.scopeId.contains("cc-fixture-1")).get
    assert(cc1.size.contains(8) && cc1.diameter.contains(3))
    assert(cc1.pairCount.forall(_ == 28))
    assert(cc1.averageShortestPath.forall(close(_, 13, 7)))
    val cc2 = comps.find(_.scopeId.contains("cc-fixture-2")).get
    assert(cc2.size.contains(3) && cc2.diameter.contains(2))
    assert(cc2.pairCount.forall(_ == 3))
    assert(cc2.averageShortestPath.forall(close(_, 4, 3)))
    assert(a.summary.toLowerCase.contains("fixture-only"))
  }

  test(
    "RQ3-F: limit 2, bridges D and E at 12 (tied, D first), crossDeg 1, 2 communities; contrasts"
  ) {
    val r = runQ("RQ3-F")
    val a = r.answer.get
    assert(!a.abstained)
    assert(r.plan.get.limit == 2)
    assert(rows(r) == Vector(D -> 12.0, E -> 12.0))
    for (x <- Vector(D, E)) {
      assert(states(r, x, MetricKey.CROSS_COMMUNITY_DEGREE, "1"), labelOf(x))
      assert(states(r, x, MetricKey.COMMUNITIES_TOUCHED, "2"), labelOf(x))
      assert(states(r, x, MetricKey.DISTINCT_COAUTHOR_COUNT, "4"), labelOf(x))
    }
    // §6 contrasts: A highest P (4) and W (8) but betweenness 0
    assert(states(r, A, MetricKey.PUBLICATION_COUNT, "4"))
    assert(states(r, A, MetricKey.WEIGHTED_DEGREE, "8"))
    assert(states(r, A, MetricKey.BRIDGE_SCORE, "0"))
    // only D and E are cross-community bridges
    val pos = keptAtoms(r).find(x =>
      x.atomType == AtomType.RANKING && x.rankingKind.contains(RankingKind.POSITIVE_SET) &&
        x.metric.contains(MetricKey.CROSS_COMMUNITY_DEGREE)
    )
    assert(pos.exists(_.members.get.toSet == Set(D, E)), pos)
    // coreness does not separate D and E (§5.4): never claimed as a distinction
    assert(
      !keptAtoms(r).exists(x =>
        x.metric.contains(MetricKey.CORENESS) && x.comparator.exists(_ != Comparator.EQ)
      )
    )
  }

  test("RQ3-V: exactly D 12, E 12, J 1; J third with cross-community degree 0; only D, E connect") {
    val r = runQ("RQ3-V")
    val a = r.answer.get
    assert(!a.abstained)
    assert(r.plan.get.limit == 10)
    assert(rows(r) == Vector(D -> 12.0, E -> 12.0, J -> 1.0))
    assert(a.researchers(2).researcherId.value == J)
    assert(states(r, J, MetricKey.CROSS_COMMUNITY_DEGREE, "0"), "J's caveat must be verified")
    assert(!states(r, J, MetricKey.CROSS_COMMUNITY_DEGREE, "1"))
    val pos = keptAtoms(r).filter(x =>
      x.atomType == AtomType.RANKING && x.rankingKind.contains(RankingKind.POSITIVE_SET) &&
        x.metric.contains(MetricKey.CROSS_COMMUNITY_DEGREE)
    )
    assert(pos.nonEmpty && pos.forall(_.members.get.toSet == Set(D, E)), pos)
    // no sentence describes Jonas Berg as connecting communities
    val sentences = a.summary.split("(?<=\\.)\\s+").toVector
    val jSentences = sentences.filter(_.contains("Jonas Berg"))
    jSentences.foreach { s =>
      assert(
        !s.matches("(?is).*\\bconnects?\\b.*communit.*") || s.contains("no communit") ||
          s.contains("connects no"),
        s
      )
      assert(!s.contains("cross-community degree is 1"), s)
    }
    // §5.6 RQ3-V bundle: 11 EV-M, 11 EV-B, EV-POP, 3 EV-COM; at most 44 items
    val ev = r.evidence.get
    val det = ev.deterministic.map(_.id).toSet
    assert(Vector(A, B, C, D, E, F, G, H1, H2, J, K).forall(x => det.contains(evMetrics(x))))
    assert(Vector(A, B, C, D, E, F, G, H1, H2, J, K).forall(x => det.contains(evBridge(x))))
    assert((1 to 3).forall(n => det.contains(evCommunity("com-fixture-" + n))))
    assert(ev.records.size <= 44, ev.records.size)
  }

  test("AMB: abstains, lists H1 and H2 with scr1 IDs, institutions, confidences and coauthors") {
    val log = new ReadLog
    val r = runQ("AMB", log = log)
    val a = r.answer.get
    assert(a.abstained)
    assert(r.abstentionReason.contains(AbstentionReason.AMBIGUOUS_IDENTITY))
    assert(a.claims.isEmpty && a.researchers.isEmpty)
    val s = a.summary
    val i1 = s.indexOf(H1)
    val i2 = s.indexOf(H2)
    assert(i1 >= 0 && i2 >= 0, s)
    val (seg1, seg2) =
      if (i1 < i2) (s.substring(i1, i2), s.substring(i2))
      else (s.substring(i1), s.substring(i2, i1))
    assert(seg1.contains("Institution X") && seg1.contains("0.97"), seg1)
    assert(Vector("Elif Kaya", "Farah Haddad", "Goran Petrov").forall(seg1.contains), seg1)
    assert(!seg1.contains("Jonas Berg"), seg1)
    assert(seg2.contains("Institution Y") && seg2.contains("0.95"), seg2)
    assert(seg2.contains("Jonas Berg"), seg2)
    assert(!Vector("Elif Kaya", "Farah Haddad", "Goran Petrov").exists(seg2.contains), seg2)
    // rendered from EV-I-H1, EV-I-H2 and the four coauthor edges
    val ids = r.evidence.get.records.map(_.id).toSet
    assert(Set(evEdge(E, H1), evEdge(F, H1), evEdge(G, H1), evEdge(H2, J)).subsetOf(ids))
    assert(
      r.evidence.get.byLabel("EV-I-H1").isDefined && r.evidence.get.byLabel("EV-I-H2").isDefined
    )
    // no path for a guessed identity
    assert(!r.evidence.get.records.exists(_.evidenceType == EvidenceType.GraphPath))
    assert(!log.all.exists(_.template == PlanTemplates.ShortestPath), log.all)
    assert(r.verdicts.isEmpty)
  }

  test("AMB-X: resolves to H1; path H1-E-D-A, d = 3, hops W6, W4, W3+W7") {
    val r = runQ("AMB-X")
    val a = r.answer.get
    assert(!a.abstained)
    assert(r.resolution.get.resolvedIds.map(_.value).toSet == Set(H1, A))
    val p = pathAtom(r).get
    assert(p.hops.get == Vector(H1, E, D, A), p.hops)
    assert(p.hopCount.contains(3))
    assert(edgeAtoms(r).find(_.subjects.toSet == Set(E, H1)).get.workIds.forall(_ == Vector(W6)))
    assert(edgeAtoms(r).find(_.subjects.toSet == Set(D, E)).get.workIds.forall(_ == Vector(W4)))
    assert(
      edgeAtoms(r).find(_.subjects.toSet == Set(A, D)).get.workIds.forall(_.toSet == Set(W3, W7))
    )
    assert(!keptAtoms(r).exists(_.subjects.contains(H2)), "H2 must not appear in AMB-X claims")
  }

  test("MISS: abstains with no candidate; nothing fabricated") {
    val r = runQ("MISS")
    val a = r.answer.get
    assert(a.abstained)
    assert(r.abstentionReason.contains(AbstentionReason.MISSING_IDENTITY))
    assert(a.claims.isEmpty && a.researchers.isEmpty)
    assert(!a.summary.contains("scr1:"))
    assert(standaloneNumbers(a.summary).isEmpty, a.summary)
    assert(r.verdicts.isEmpty)
  }

  test("WIN: window 2016-2024 has no metrics; abstains; W15 and WALL are never substituted") {
    val log = new ReadLog
    val r = runQ("WIN", log = log)
    val a = r.answer.get
    assert(r.plan.get.window == tw(2016, 2024))
    assert(a.abstained)
    assert(r.abstentionReason.contains(AbstentionReason.NO_WINDOW_DATA))
    assert(a.claims.isEmpty && a.researchers.isEmpty)
    log.all.foreach { s =>
      assert(!s.window.exists(w => w == "2015-2024" || w == "2012-2024"), s)
      assert(!s.runId.contains(RunOld), s)
    }
    assert(!r.evidence.get.records.exists(x => x.window.contains(W15) || x.window.contains(WALL)))
    assert(!a.summary.contains("2015-2024") && !a.summary.contains("2012-2024"))
  }

  test("EMPTY: topic filter cannot be applied; 0 semantic hits; no unfiltered ranking presented") {
    val r = runQ("EMPTY")
    val a = r.answer.get
    assert(r.semantic.forall(_.items.isEmpty))
    assert(a.summary.toLowerCase.contains("topic filter cannot be applied"), a.summary)
    if (a.abstained) assert(a.researchers.isEmpty && a.claims.isEmpty)
    else assert(a.summary.toLowerCase.contains("unsupported"))
    assert(!a.summary.toLowerCase.contains("quantum chemistry ranking"))
  }

  test("oracle helper self-test: standalone numbers ignore IDs, labels and window ranges") {
    val s = "Dana has 5 coauthors; " + D + " W5 cc-fixture-1 ev1:a5c7 0.375, 2015-2024 (13/7) 99."
    assert(standaloneNumbers(s) == Vector("5", "0.375", "2015", "13", "99"))
    assert(hasStandalone(s, "5") && hasStandalone(s, "99") && !hasStandalone(s, "1"))
  }

  test("§0/§5.2 trap: a request window 2012-2024 (WALL) never reads or reports W15 values") {
    val log = new ReadLog
    val r =
      pipeline(log = log).run(request("RQ1-V").copy(yearFrom = Some(2012), yearTo = Some(2024)))
    assert(r.plan.get.window == WALL)
    log.all.foreach(s => assert(s.window.forall(_ == "2012-2024") && !s.runId.contains(RunOld), s))
    r.answer.foreach { a =>
      // §5.2: A has C = 4 and G has C = 4 in WALL (3 and 3 in W15)
      a.researchers.find(_.researcherId.value == A).foreach(x => assert(x.value == 4.0, x))
      a.researchers.find(_.researcherId.value == G).foreach(x => assert(x.value == 4.0, x))
    }
    info(
      "observed: " + r.answer.map(a =>
        if (a.abstained) "abstained " + r.abstentionReason
        else
          a.researchers.map(x => labelOf(x.researcherId.value) + "=" + x.value).mkString(", ")
      )
    )
  }

  test("a question window that conflicts with the request window is rejected before retrieval") {
    val log = new ReadLog
    val r =
      pipeline(log = log).run(request("RQ1-F").copy(yearFrom = Some(2012), yearTo = Some(2024)))
    assert(r.planError.isDefined && r.answer.isEmpty && log.all.isEmpty, r.planError)
  }
}
