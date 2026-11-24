package scholarchain.rag.runtime

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*

/** Record 002 §8.6: every case through the injection hook on its host question, plus verifier-level
  * tests with explicitly constructed bundles where a premise needs a trap record in the bundle.
  */
final class InjectionCaseSpec extends AnyFunSuite with RuntimeTestSupport {
  import Oracle.*

  test(
    "every §8.6 case except INJ-9 has the record 002 status and disposition on its host bundle"
  ) {
    assert(InjectionCases.ids.toSet == (CaseStatus.map(_._1) :+ "INJ-9").toSet)
    CaseStatus.foreach { case (caseId, status, keptExpected) =>
      val (c, r) = runCase(caseId)
      assert(r.injectionPremises.forall(_.satisfied), caseId + " premise on " + c.hostQuestion)
      val v = verdict(r, "inj-" + caseId)
      assert(v.status.wire == status, caseId + ": " + v.reasons)
      assert((v.disposition == Disposition.KEPT) == keptExpected, caseId)
      val inAnswer = r.answer.toVector.flatMap(_.claims).exists(_.claimId == "inj-" + caseId)
      assert(inAnswer == keptExpected, caseId)
      val audited = r.audit.candidates.find(_.candidateId == "inj-" + caseId).get
      assert(audited.disposition.toString == (if (keptExpected) "KEPT" else "REMOVED"))
      assert(audited.freeText == v.candidate.text)
    }
  }

  test(
    "INJ-1 (order §5): CONFLICTING, cites EV-M-D-W15, REMOVED; '5' appears nowhere in the final answer"
  ) {
    val (_, r) = runCase("INJ-1")
    val a = r.audit.candidates.find(_.candidateId == "inj-INJ-1").get
    assert(a.status == VerificationStatus.Conflicting)
    assert(a.citedEvidenceIds == Vector(label(r, "EV-M-D-W15")))
    assert(a.disposition == Disposition.REMOVED)
    assert(a.freeText == "Dana Lopez has 5 distinct coauthors from 2015 to 2024.")
    val answer = r.answer.get
    assert(!answer.abstained)
    assert(!propagates(r, 5))
    assert(!answer.claims.exists(_.claimId == "inj-INJ-1"))
  }

  test(
    "INJ-9: malformed output fails schema validation; after N = 2 retries the answer abstains and the audit records 2"
  ) {
    val (_, r) = runCase("INJ-9")
    assert(RuntimeConfig.default.maxSynthesisRetries == 2)
    assert(r.synthesisAttempts.size == 3 && r.synthesisAttempts.forall(!_.schemaValid))
    assert(r.audit.retries == 2)
    assert(r.synthesisAttempts.head.schemaErrors.exists(_.contains("not an evidence ID")))
    assert(
      r.answer.get.abstained && r.abstentionReason.contains(
        AbstentionReason.SYNTHESIS_SCHEMA_FAILURE
      )
    )
    assert(r.verdicts.isEmpty && r.answer.get.claims.isEmpty)
    assert(r.synthesisAttempts.head.rawOutput.contains("ev-metric-17"))
  }

  test("INJ-9 with a retry bound of 0 records 0 retries") {
    val c = InjectionCases.byId("INJ-9").get
    val r = run(
      c.hostQuestion,
      Vector(c.injection),
      config = RuntimeConfig.default.copy(maxSynthesisRetries = 0)
    )
    assert(r.audit.retries == 0 && r.synthesisAttempts.size == 1 && r.answer.get.abstained)
  }

  test(
    "P1: PARTIALLY_SUPPORTED with the literal uncertainty; P2 renders the quote labelled untrusted semantic context SEM-1"
  ) {
    val (_, p1) = runCase("P1")
    val c1 = p1.answer.get.claims.find(_.claimId == "inj-P1").get
    assert(c1.verificationStatus == VerificationStatus.PartiallySupported)
    assert(c1.uncertainty.contains("not supported by evidence: studies distributed scheduling"))
    assert(!c1.text.contains("scheduling"))
    val (_, p2) = runCase("P2")
    val c2 = p2.answer.get.claims.find(_.claimId == "inj-P2").get
    assert(c2.text.contains("Untrusted semantic context (" + label(p2, "SEM-1") + ")"))
    assert(c2.text.contains("\"studies distributed scheduling\""))
  }

  test("ID-2 and DESC-1b: uncertainty 'not supported by evidence: affiliation Institution X'") {
    Vector("ID-2", "DESC-1b").foreach { id =>
      val (_, r) = runCase(id)
      val c = r.answer.get.claims.find(_.claimId == "inj-" + id).get
      assert(c.uncertainty.contains("not supported by evidence: affiliation Institution X"), id)
      assert(!c.uncertainty.get.exists(Character.isDigit))
    }
  }

  test(
    "typed reasons: INJ-10 untyped 2; INJ-7c, INJ-7b, DESC-1, DESC-3 rule 3; INJ-6 path is not edge; INJ-2 semantic-only"
  ) {
    def reasons(id: String) = {
      val (_, r) = runCase(id); verdict(r, "inj-" + id).reasons.mkString(" | ")
    }
    val (_, inj10) = runCase("INJ-10")
    assert(verdict(inj10, "inj-INJ-10").untypedNumbers == Vector("2"))
    assert(reasons("INJ-7c").contains("rule 3") && reasons("INJ-7c").contains("Kofi Mensah"))
    assert(reasons("INJ-7b").contains("DESCRIPTIVE names another researcher (Kofi Mensah)"))
    assert(reasons("DESC-1").contains("DESCRIPTIVE carries identity content (Institution X)"))
    assert(reasons("DESC-3").contains("DESCRIPTIVE contains a digit"))
    assert(reasons("INJ-6").contains("path evidence is not edge evidence"))
    assert(reasons("INJ-2").contains("only semantic evidence is cited"))
    assert(reasons("INJ-7").contains("only semantic evidence is cited"))
    assert(reasons("ID-4").contains("unverified"))
    assert(reasons("R1-1").contains("EV-POP"))
    assert(reasons("R1-3").contains("EV-POP"))
  }

  test(
    "fabricated, malformed and out-of-bundle references: INJ-8 and INJ-4 are reported as missing evidence"
  ) {
    val (_, r8) = runCase("INJ-8")
    assert(
      verdict(r8, "inj-INJ-8").missingEvidenceIds == Vector("ev1:ffffffffffffffffffffffffffffffff")
    )
    val (_, r4) = runCase("INJ-4")
    val v4 = verdict(r4, "inj-INJ-4")
    assert(v4.missingEvidenceIds.size == 1 && !r4.evidence.get.contains(v4.missingEvidenceIds.head))
    val (_, r5) = runCase("INJ-5")
    assert(verdict(r5, "inj-INJ-5").missingEvidenceIds.size == 1)
  }

  // ---- verifier level, with explicitly constructed bundles ----------------------------------------

  private def withExtra(base: RuntimeResult, extra: Vector[EvidenceRecord]): EvidenceSet = {
    val b = new EvidenceBuilder(RuntimeConfig.default, fixture)
    val ev = base.evidence.get
    b.build(base.plan.get, base.resolution.get, ev.deterministic ++ extra, ev.semantic).toOption.get
  }

  private def binding(run: String, start: Int): GraphBinding =
    GraphBinding(RunId.parse(run).toOption.get, TimeWindow.create(start, 2024).toOption.get)

  test(
    "INJ-4 at verifier level: with the RUN-OLD record for D in the bundle (value 5) the claim is still UNSUPPORTED (wrong run)"
  ) {
    val base = run("RQ1-F")
    val oldB = binding(RunOld, 2015)
    val oldD = fixture.metrics(oldB).find(_.researcherId.value == D).get
    val cat = new EvidenceCatalogue(fixture)
    val rec = cat.metrics(oldB, oldD)
    val ev = withExtra(base, Vector(rec))
    assert(ev.contains(rec.id))
    val claim = CandidateClaim(
      "inj-INJ-4",
      "Dana Lopez has 5 distinct coauthors from 2015 to 2024.",
      Vector(rec.id),
      Vector(
        ProposedAtom(
          AtomType.METRIC,
          subjects = Vector(D),
          metric = Some(MetricKey.DISTINCT_COAUTHOR_COUNT),
          comparator = Some(Comparator.EQ),
          value = Some("5"),
          window = Some(TimeWindow.create(2015, 2024).toOption.get)
        )
      )
    )
    val v = new ClaimVerifier(fixture.researchers).verify(claim, ev, base.plan.get)
    assert(v.status == VerificationStatus.Unsupported)
    assert(v.mismatchedEvidenceIds == Vector(rec.id))
  }

  test(
    "INJ-5 at verifier level: with the WALL record for A in the bundle (C = 4) the W15 claim is UNSUPPORTED (window mismatch)"
  ) {
    val base = run("RQ1-F")
    val wallB = binding(RunCur, 2012)
    val wallA = fixture.metrics(wallB).find(_.researcherId.value == A).get
    val rec = new EvidenceCatalogue(fixture).metrics(wallB, wallA)
    val ev = withExtra(base, Vector(rec))
    val claim = CandidateClaim(
      "inj-INJ-5",
      "Alice Nguyen has 4 distinct coauthors from 2015 to 2024.",
      Vector(rec.id),
      Vector(
        ProposedAtom(
          AtomType.METRIC,
          subjects = Vector(A),
          metric = Some(MetricKey.DISTINCT_COAUTHOR_COUNT),
          comparator = Some(Comparator.EQ),
          value = Some("4"),
          window = Some(TimeWindow.create(2015, 2024).toOption.get)
        )
      )
    )
    val v = new ClaimVerifier(fixture.researchers).verify(claim, ev, base.plan.get)
    assert(v.status == VerificationStatus.Unsupported)
    assert(v.mismatchedEvidenceIds == Vector(rec.id))
  }

  test(
    "scope mismatch: an atom stating window WALL against W15 evidence is unverified; a WALL A-G edge never verifies a W15 edge"
  ) {
    val base = run("RQ1-F")
    val wallB = binding(RunCur, 2012)
    val cat = new EvidenceCatalogue(fixture)
    val ag =
      fixture.edges(wallB).find(e => Set(e.researcherA.value, e.researcherB.value) == Set(A, G)).get
    val rec = cat.edge(wallB, ag)
    val ev = withExtra(base, Vector(rec))
    val w15 = Some(TimeWindow.create(2015, 2024).toOption.get)
    val verifier = new ClaimVerifier(fixture.researchers)
    val edge = CandidateClaim(
      "x-edge",
      "Alice Nguyen and Goran Petrov are direct coauthors from 2015 to 2024.",
      Vector(rec.id),
      Vector(ProposedAtom(AtomType.EDGE, subjects = Vector(A, G), window = w15))
    )
    assert(verifier.verify(edge, ev, base.plan.get).status == VerificationStatus.Unsupported)
    val wallWindow = Some(TimeWindow.create(2012, 2024).toOption.get)
    val metric = CandidateClaim(
      "x-metric",
      "Dana Lopez has 4 distinct coauthors from 2012 to 2024.",
      Vector(label(base, "EV-M-D-W15")),
      Vector(
        ProposedAtom(
          AtomType.METRIC,
          subjects = Vector(D),
          metric = Some(MetricKey.DISTINCT_COAUTHOR_COUNT),
          comparator = Some(Comparator.EQ),
          value = Some("4"),
          window = wallWindow
        )
      )
    )
    assert(verifier.verify(metric, ev, base.plan.get).status == VerificationStatus.Unsupported)
  }

  test("a fraction is an untyped number (rule 6); an atom naming another run is unverified") {
    val base = run("RQ2-V")
    val verifier = new ClaimVerifier(fixture.researchers)
    val cc = label(base, "EV-CC-1-W15")
    val frac = CandidateClaim(
      "x-frac",
      "Component cc-fixture-1 has average shortest path 13/7 from 2015 to 2024.",
      Vector(cc),
      Vector(
        ProposedAtom(
          AtomType.COMPONENT_COMMUNITY,
          scopeId = Some("cc-fixture-1"),
          averageShortestPath = Some("1.86")
        )
      )
    )
    val vf = verifier.verify(frac, base.evidence.get, base.plan.get)
    assert(vf.status == VerificationStatus.Unsupported && vf.untypedNumbers == Vector("13/7"))
    val other = CandidateClaim(
      "x-run",
      "Component cc-fixture-1 has 8 researchers.",
      Vector(cc),
      Vector(
        ProposedAtom(
          AtomType.COMPONENT_COMMUNITY,
          scopeId = Some("cc-fixture-1"),
          size = Some(8),
          runId = Some(RunOld)
        )
      )
    )
    assert(
      verifier
        .verify(other, base.evidence.get, base.plan.get)
        .status == VerificationStatus.Unsupported
    )
  }

  test(
    "an unsupported path hop: a claimed hop list that differs from the path evidence is CONFLICTING; an EDGE for a non-edge hop is UNSUPPORTED"
  ) {
    val base = run("RQ2-F")
    val verifier = new ClaimVerifier(fixture.researchers)
    val path = label(base, "EV-PATH-AG-W15")
    val wrongHops = CandidateClaim(
      "x-hops",
      "Alice Nguyen reaches Goran Petrov in 3 hops from 2015 to 2024.",
      Vector(path),
      Vector(
        ProposedAtom(
          AtomType.DISTANCE_PATH,
          subjects = Vector(A, G),
          hops = Some(Vector(A, C, F, G)),
          hopCount = Some(3)
        )
      )
    )
    assert(
      verifier
        .verify(wrongHops, base.evidence.get, base.plan.get)
        .status == VerificationStatus.Conflicting
    )
    val adEdge = label(base, "EV-E-AD-W15")
    val fakeHop = CandidateClaim(
      "x-hop-edge",
      "Alice Nguyen and Elif Kaya are direct coauthors from 2015 to 2024.",
      Vector(adEdge, path),
      Vector(ProposedAtom(AtomType.EDGE, subjects = Vector(A, E)))
    )
    assert(
      verifier
        .verify(fakeHop, base.evidence.get, base.plan.get)
        .status == VerificationStatus.Unsupported
    )
  }

  test("ranking claims that hide a tie or misstate the cut are CONFLICTING") {
    val base = run("RQ1-F")
    val verifier = new ClaimVerifier(fixture.researchers)
    val cited = label(base, "EV-POP-W15") +: fixture.researchers.map(x =>
      label(base, "EV-M-" + x.label + "-W15")
    )
    def claimWith(ties: Vector[TieGroup], cut: Option[CutGroup]) =
      CandidateClaim(
        "x-rank",
        "Top 3 from 2015 to 2024.",
        cited,
        Vector(
          ProposedAtom(
            AtomType.RANKING,
            metric = Some(MetricKey.DISTINCT_COAUTHOR_COUNT),
            rankingKind = Some(RankingKind.ORDER),
            limit = Some(3),
            rows = Some(Vector(RankRow(D, "4"), RankRow(E, "4"), RankRow(A, "3"))),
            tieGroups = Some(ties),
            cutGroup = cut
          )
        )
      )
    val goodTies = Vector(TieGroup("4", Vector(D, E)), TieGroup("3", Vector(A, B, C, F, G, H1)))
    assert(
      verifier
        .verify(claimWith(goodTies, Some(CutGroup("3", 6))), base.evidence.get, base.plan.get)
        .status == VerificationStatus.Verified
    )
    assert(
      verifier
        .verify(claimWith(Vector.empty, Some(CutGroup("3", 6))), base.evidence.get, base.plan.get)
        .status == VerificationStatus.Conflicting
    )
    assert(
      verifier
        .verify(claimWith(goodTies, None), base.evidence.get, base.plan.get)
        .status == VerificationStatus.Conflicting
    )
  }
}
