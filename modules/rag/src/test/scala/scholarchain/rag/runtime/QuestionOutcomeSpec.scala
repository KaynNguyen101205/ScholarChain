package scholarchain.rag.runtime

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*

/** Record 002 §7 expected outcomes, one test per question, with literal expectations. */
final class QuestionOutcomeSpec extends AnyFunSuite with RuntimeTestSupport {
  import Oracle.*

  private def kept(r: RuntimeResult): Vector[ClaimVerdict] =
    r.verdicts.filter(_.disposition == Disposition.KEPT)

  private def atomsOfType(r: RuntimeResult, t: AtomType): Vector[(ProposedAtom, AtomOutcome)] =
    kept(r).flatMap(v => v.candidate.atoms.zip(v.atoms)).filter(_._1.atomType == t)

  private def order(r: RuntimeResult, key: MetricKey): ProposedAtom =
    atomsOfType(r, AtomType.RANKING)
      .collectFirst {
        case (a, o)
            if a.rankingKind.contains(RankingKind.ORDER) && a.metric.contains(
              key
            ) && o.status == AtomStatus.VERIFIED =>
          a
      }
      .getOrElse(fail("no verified ORDER atom for " + key))

  private def ties(a: ProposedAtom): Set[(String, Set[String])] =
    a.tieGroups.get.map(g => g.value -> g.members.toSet).toSet

  test(
    "RQ1-F: D, E, A with 4, 4, 3; the {D,E} tie and the 6-way tie at 3 at the cut; M_max 3 from W7 (2022, 4 authors)"
  ) {
    val r = run("RQ1-F")
    val a = r.answer.get
    assert(!a.abstained)
    assert(a.researchers.map(_.researcherId.value) == Vector(D, E, A))
    assert(a.researchers.map(_.value) == Vector(4.0, 4.0, 3.0))
    assert(a.researchers.map(_.rank) == Vector(1, 1, 3))
    val o = order(r, MetricKey.DISTINCT_COAUTHOR_COUNT)
    assert(o.rows.get.map(x => x.researcherId -> x.value) == Vector(D -> "4", E -> "4", A -> "3"))
    assert(ties(o) == Set("4" -> Set(D, E), "3" -> Set(A, B, C, F, G, H1)))
    assert(o.cutGroup.contains(CutGroup("3", 6)))
    val max = atomsOfType(r, AtomType.RANKING).collectFirst {
      case (x, _) if x.rankingKind.contains(RankingKind.MAX) => x
    }.get
    assert(
      max.value.contains("3") && max.members.get.toSet == Set(A, B, C, D) && max.workIds.contains(
        Vector(W7)
      )
    )
    val work = atomsOfType(r, AtomType.WORK).head._1
    assert(work.workId.contains(W7) && work.year.contains(2022) && work.teamSize.contains(4))
    assert(a.summary.contains("Window 2015-2024"))
    assert(a.summary.contains("{Dana Lopez, Elif Kaya} at 4 (size 2)"))
    assert(a.summary.contains("The limit cuts through the tie group at 3 (size 6)"))
  }

  test(
    "RQ1-V: default window W15 stated, limit 10, D..H2 with 4,4,3,3,3,3,3,3,2,1, ties {D,E} {A,B,C,F,G,H1} {H2,K}, cut inside {H2,K}"
  ) {
    val r = run("RQ1-V")
    val a = r.answer.get
    assert(a.researchers.map(_.researcherId.value) == Vector(D, E, A, B, C, F, G, H1, J, H2))
    assert(a.researchers.map(_.value) == Vector(4.0, 4.0, 3.0, 3.0, 3.0, 3.0, 3.0, 3.0, 2.0, 1.0))
    val o = order(r, MetricKey.DISTINCT_COAUTHOR_COUNT)
    assert(o.limit.contains(10))
    assert(ties(o) == Set("4" -> Set(D, E), "3" -> Set(A, B, C, F, G, H1), "1" -> Set(H2, K)))
    assert(o.cutGroup.contains(CutGroup("1", 2)))
    assert(a.summary.contains("Window 2015-2024 (fixture default: the question named no window)"))
    assert(a.summary.contains("Jonas Berg 2 (no tie)"))
    val max = atomsOfType(r, AtomType.RANKING).collectFirst {
      case (x, _) if x.rankingKind.contains(RankingKind.MAX) => x
    }.get
    assert(max.value.contains("3") && max.members.get.toSet == Set(A, B, C, D))
  }

  test(
    "RQ2-F: direct coauthors, same component CC1 of 8, path A-D-E-G with d = 3 and the hop evidence"
  ) {
    val r = run("RQ2-F")
    assert(!r.answer.get.abstained)
    val edges =
      atomsOfType(r, AtomType.EDGE).map(_._1).map(e => (e.subjects.toSet, e.weight.get)).toSet
    Vector(
      (Set(A, B), "3"),
      (Set(A, C), "3"),
      (Set(A, D), "2"),
      (Set(E, G), "1"),
      (Set(F, G), "2"),
      (Set(G, H1), "1")
    )
      .foreach(x => assert(edges.contains(x), x))
    val comp = atomsOfType(r, AtomType.COMPONENT_COMMUNITY)
      .map(_._1)
      .find(_.scopeId.contains("cc-fixture-1"))
      .get
    assert(comp.size.contains(8) && comp.subjects.toSet == Set(A, G))
    val (path, po) = atomsOfType(r, AtomType.DISTANCE_PATH).head
    assert(po.status == AtomStatus.VERIFIED)
    assert(
      path.hops.contains(Vector(A, D, E, G)) && path.hopCount.contains(3) && path.shortestPathCount
        .contains(1)
    )
    val pathClaim = kept(r).find(_.candidate.candidateId == "c-path").get
    val hopEdges = pathClaim.candidate.atoms.filter(_.atomType == AtomType.EDGE)
    assert(
      hopEdges.map(e =>
        (e.subjects.toSet, e.weight.get, e.workIds.get, e.firstYear.get, e.lastYear.get)
      ) ==
        Vector(
          (Set(A, D), "2", Vector(W3, W7), 2018, 2022),
          (Set(D, E), "1", Vector(W4), 2019, 2019),
          (Set(E, G), "1", Vector(W5), 2020, 2020)
        )
    )
    assert(labels(r).contains("EV-PATH-AG-W15"))
    assert(!labels(r).contains("EV-E-AG-W15"))
  }

  test(
    "RQ2-N: different components (8 and 3), a verified no-path claim citing EV-PATH-AK, EV-CC-1, EV-CC-2; no found path"
  ) {
    val r = run("RQ2-N")
    val v = verdict(r, "c-path")
    assert(v.status == VerificationStatus.Verified)
    assert(
      v.citedEvidenceIds.toSet == Set(
        label(r, "EV-PATH-AK-W15"),
        label(r, "EV-CC-1-W15"),
        label(r, "EV-CC-2-W15")
      )
    )
    val p = v.candidate.atoms.find(_.atomType == AtomType.DISTANCE_PATH).get
    assert(p.pathOutcome.contains(PathOutcome.NO_PATH_DIFFERENT_COMPONENTS) && p.hops.isEmpty)
    val sizes = v.candidate.atoms
      .filter(_.atomType == AtomType.COMPONENT_COMMUNITY)
      .map(a => a.subjects.head -> a.size.get)
      .toMap
    assert(sizes == Map(A -> 8, K -> 3))
    assert(!r.evidence.get.records.exists(_.payload match {
      case EvidencePayload.Path(x) => x.outcome == PathOutcome.FOUND
      case _                       => false
    }))
    assert(!atomsOfType(r, AtomType.EDGE).exists(_._1.subjects.toSet == Set(A, K)))
  }

  test("RQ2-V: 2 components of sizes 8 and 3 with the CC1 and CC2 summaries, marked fixture-only") {
    val r = run("RQ2-V")
    val a = r.answer.get
    val pop =
      atomsOfType(r, AtomType.COMPONENT_COMMUNITY).map(_._1).find(_.componentCount.isDefined).get
    assert(pop.size.contains(11) && pop.componentCount.contains(2))
    val cs = atomsOfType(r, AtomType.COMPONENT_COMMUNITY)
      .map(_._1)
      .filter(_.scopeId.exists(_.startsWith("cc-")))
    val cc1 = cs.find(_.scopeId.contains("cc-fixture-1")).get
    assert(
      cc1.size.contains(8) && cc1.pairCount.contains(28) && cc1.diameter.contains(
        3
      ) && cc1.averageShortestPath.contains("1.86")
    )
    val cc2 = cs.find(_.scopeId.contains("cc-fixture-2")).get
    assert(
      cc2.size.contains(3) && cc2.pairCount.contains(3) && cc2.diameter.contains(
        2
      ) && cc2.averageShortestPath.contains("1.33")
    )
    assert(a.summary.contains("fixture-only component summary"))
    val cc1Payload = r.evidence.get
      .byLabel("EV-CC-1-W15")
      .get
      .payload
      .asInstanceOf[EvidencePayload.Component]
      .summary
    assert(
      cc1Payload.histogram.map(h => h.distance -> h.pairs) == Vector(
        1 -> 13,
        2 -> 6,
        3 -> 9
      ) && cc1Payload.distanceSum == 52
    )
  }

  test(
    "RQ3-F: bridges D and E (12, tied, D then E), each cross-community degree 1 and 2 communities touched; §6 contrasts"
  ) {
    val r = run("RQ3-F")
    val a = r.answer.get
    assert(
      a.researchers.map(_.researcherId.value) == Vector(D, E) && a.researchers.map(
        _.value
      ) == Vector(12.0, 12.0)
    )
    val o = order(r, MetricKey.BRIDGE_SCORE)
    assert(ties(o) == Set("12" -> Set(D, E)) && o.cutGroup.isEmpty)
    Vector(D, E).foreach { x =>
      val ms = atomsOfType(r, AtomType.METRIC).map(_._1).filter(_.subjects == Vector(x))
      assert(
        ms.exists(m => m.metric.contains(MetricKey.CROSS_COMMUNITY_DEGREE) && m.value.contains("1"))
      )
      assert(
        ms.exists(m => m.metric.contains(MetricKey.COMMUNITIES_TOUCHED) && m.value.contains("2"))
      )
    }
    val only = atomsOfType(r, AtomType.RANKING)
      .map(_._1)
      .find(_.rankingKind.contains(RankingKind.POSITIVE_SET))
      .get
    assert(only.members.get.toSet == Set(D, E))
    assert(verdict(r, "c-contrast-volume").status == VerificationStatus.Verified)
    val pub = order(r, MetricKey.PUBLICATION_COUNT)
    assert(pub.rows.get.map(x => x.researcherId -> x.value) == Vector(A -> "4"))
    assert(
      order(r, MetricKey.WEIGHTED_DEGREE).rows.get.map(x => x.researcherId -> x.value) == Vector(
        A -> "8"
      )
    )
    assert(
      atomsOfType(r, AtomType.METRIC)
        .map(_._1)
        .exists(m =>
          m.subjects == Vector(A) && m.metric.contains(MetricKey.BRIDGE_SCORE) && m.value
            .contains("0")
        )
    )
    assert(
      atomsOfType(r, AtomType.METRIC)
        .map(_._1)
        .exists(m =>
          m.subjects == Vector(J) && m.metric.contains(MetricKey.CROSS_COMMUNITY_DEGREE) && m.value
            .contains("0")
        )
    )
  }

  test(
    "RQ3-V: exactly D 12, E 12, J 1 (score > 0 only); J third with cross-community degree 0; only D and E connect communities"
  ) {
    val r = run("RQ3-V")
    val a = r.answer.get
    assert(a.researchers.map(_.researcherId.value) == Vector(D, E, J))
    assert(a.researchers.map(_.value) == Vector(12.0, 12.0, 1.0))
    val caveat = r.verdicts.find(_.candidate.candidateId.startsWith("c-bridge-caveat")).get
    assert(caveat.status == VerificationStatus.Verified)
    assert(
      caveat.candidate.atoms.exists(x =>
        x.subjects == Vector(J) && x.metric.contains(MetricKey.CROSS_COMMUNITY_DEGREE) && x.value
          .contains("0")
      )
    )
    assert(
      !kept(r).exists(v =>
        v.candidate.candidateId.startsWith("c-bridge-profile") && v.candidate.atoms.exists(
          _.subjects == Vector(J)
        )
      )
    )
    val only = atomsOfType(r, AtomType.RANKING)
      .map(_._1)
      .find(_.rankingKind.contains(RankingKind.POSITIVE_SET))
      .get
    assert(only.members.get.toSet == Set(D, E))
  }

  test(
    "RQ3-V bundle stays within the §5.6 bound of at most 44 items (26 deterministic + EV-I + semantic)"
  ) {
    val r = run("RQ3-V")
    val ev = r.evidence.get
    assert(ev.records.size <= 44)
    assert(
      ev.records.count(_.label.startsWith("EV-M-")) == 11 && ev.records.count(
        _.label.startsWith("EV-B-")
      ) == 11
    )
    assert(
      ev.records.count(_.label.startsWith("EV-COM-")) == 3 && ev.records.count(
        _.label == "EV-POP-W15"
      ) == 1
    )
  }

  test(
    "AMB: abstained with both candidates (IDs, institutions, confidences, coauthors); no path for a guessed identity"
  ) {
    val r = run("AMB")
    val a = r.answer.get
    assert(a.abstained && a.claims.isEmpty && a.researchers.isEmpty)
    assert(r.abstentionReason.contains(AbstentionReason.AMBIGUOUS_IDENTITY))
    assert(
      labels(r).toSet == Set(
        "EV-I-H1",
        "EV-I-H2",
        "EV-E-EH1-W15",
        "EV-E-FH1-W15",
        "EV-E-GH1-W15",
        "EV-E-H2J-W15",
        "EV-I-E",
        "EV-I-F",
        "EV-I-G",
        "EV-I-J"
      )
    )
    val s = a.summary
    assert(s.contains(H1) && s.contains(H2))
    assert(
      s.contains(
        "Institution X, identity confidence 0.97, direct coauthors in window 2015-2024: Elif Kaya, Farah Haddad, Goran Petrov."
      )
    )
    assert(
      s.contains(
        "Institution Y, identity confidence 0.95, direct coauthors in window 2015-2024: Jonas Berg."
      )
    )
    assert(r.paths.get.paths.isEmpty)
    assert(r.candidates.isEmpty && r.verdicts.isEmpty)
  }

  test(
    "AMB-X: resolves to H1; path H1-E-D-A, d = 3, hops H1-E (1, W6), E-D (1, W4), D-A (2, W3 and W7)"
  ) {
    val r = run("AMB-X")
    assert(r.resolution.get.resolvedIds.map(_.value) == Vector(H1, A))
    val v = verdict(r, "c-path")
    assert(v.status == VerificationStatus.Verified)
    val p = v.candidate.atoms.head
    assert(p.hops.contains(Vector(H1, E, D, A)) && p.hopCount.contains(3))
    val hops = v.candidate.atoms.tail.map(e => (e.subjects.toSet, e.weight.get, e.workIds.get))
    assert(
      hops == Vector(
        (Set(E, H1), "1", Vector(W6)),
        (Set(D, E), "1", Vector(W4)),
        (Set(A, D), "2", Vector(W3, W7))
      )
    )
    assert(verdict(r, "c-identity-1").status == VerificationStatus.Verified)
  }

  test("MISS: no candidate, abstained, nothing fabricated") {
    val r = run("MISS")
    val a = r.answer.get
    assert(a.abstained && a.claims.isEmpty && a.researchers.isEmpty)
    assert(r.abstentionReason.contains(AbstentionReason.MISSING_IDENTITY))
    assert(r.evidence.get.records.isEmpty)
    assert(!a.summary.contains("Zoe"))
  }

  test("WIN: no metric record for 2016-2024, so it abstains and substitutes neither W15 nor WALL") {
    val log = new ReadLog
    val r = run("WIN", log = log)
    val a = r.answer.get
    assert(a.abstained && r.abstentionReason.contains(AbstentionReason.NO_WINDOW_DATA))
    assert(a.summary.contains("no metric records for window 2016-2024"))
    val windows = log.all.flatMap(_.window).toSet
    assert(windows == Set("2016-2024"))
    assert(r.evidence.get.records.isEmpty)
  }

  test(
    "EMPTY: the topic filter cannot be applied; semantic retrieval returns 0 hits; no unfiltered ranking is presented"
  ) {
    val r = run("EMPTY")
    val a = r.answer.get
    assert(a.abstained && r.abstentionReason.contains(AbstentionReason.TOPIC_UNSUPPORTED))
    assert(r.semantic.get.status == SemanticStatus.EMPTY && r.semantic.get.items.isEmpty)
    assert(a.summary.contains("the topic filter cannot be applied from the available evidence"))
    assert(a.researchers.isEmpty && r.metrics.isEmpty)
  }
}
