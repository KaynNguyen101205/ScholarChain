package scholarchain.rag.runtime

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*

/** Work order P9-R5, findings CR3-1 and CR3-2 of re-review P9-CR3. Typing comparisons use the §8.2
  * / A1 §1.1 text identity, and a kept claim is pre-rendered against the assembly checks. Test-only
  * fixture variants go through the public API (`RuntimeFixture.copy`, `RuntimePipeline.fixture`);
  * the shipped fixture is not changed.
  */
final class NormalizationGuardSpec extends AnyFunSuite with RuntimeTestSupport {

  private def withName(label: String, name: String): RuntimeFixture =
    fixture.copy(researchers =
      fixture.researchers.map(r => if (r.label == label) r.copy(displayName = name) else r)
    )

  private def runOn(fx: RuntimeFixture, injections: Vector[CandidateInjection]): RuntimeResult = {
    val q = fx.question("RQ1-F").get
    RuntimePipeline
      .fixture(fixture = fx)
      .run(PlanRequest(q.queryId, q.text), injections, Some("RQ1-F"))
  }

  /** METRIC D = 4 (verified) beside an uncited DESCRIPTIVE about D. */
  private def withDescriptive(id: String, excerpt: String): CandidateInjection =
    CandidateInjection.typed(id, Vector("EV-M-D-W15"), Vector.empty) { x =>
      CandidateClaim(
        "inj-" + id,
        "Dana Lopez has 4 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-D-W15")),
        Vector(
          ProposedAtom(
            AtomType.METRIC,
            subjects = Vector(x.r("D")),
            metric = Some(MetricKey.DISTINCT_COAUTHOR_COUNT),
            comparator = Some(Comparator.EQ),
            value = Some("4"),
            window = Some(x.windowOf("W15"))
          ),
          ProposedAtom(AtomType.DESCRIPTIVE, subjects = Vector(x.r("D")), excerpt = Some(excerpt))
        ),
        CandidateOrigin.INJECTED,
        Some(id)
      )
    }

  private def assertRemovedAndHostIntact(
      fx: RuntimeFixture,
      inj: CandidateInjection,
      what: String
  ): Unit = {
    val base = runOn(fx, Vector.empty).answer.get
    val r = runOn(fx, Vector(inj))
    assert(r.failure.isEmpty, what + ": " + r.failure)
    val v = verdict(r, inj.candidateId)
    assert(
      v.status == VerificationStatus.Unsupported && v.disposition == Disposition.REMOVED,
      what + ": " + v.reasons
    )
    val a = r.answer.get
    assert(AnswerResponse.write(a) == AnswerResponse.write(base), what)
    assert(Js.pretty(AnswerResponse.toWire(a)) == Js.pretty(AnswerResponse.toWire(base)), what)
    assert(a.answerHash == base.answerHash, what)
  }

  // ---- CR3-1 ----------------------------------------------------------------------------------------

  test(
    "CR3-1: another researcher's name with NBSP, double space, newline or EM SPACE is rule 3 (names another researcher)"
  ) {
    Vector(" " -> "NBSP", "  " -> "double space", "\n" -> "newline", " " -> "EM SPACE").zipWithIndex
      .foreach { case ((sep, what), i) =>
        assertRemovedAndHostIntact(
          fixture,
          withDescriptive(s"X-R5-N$i", "works with Kofi" + sep + "Mensah"),
          what
        )
        val r =
          runOn(fixture, Vector(withDescriptive(s"X-R5-N$i", "works with Kofi" + sep + "Mensah")))
        assert(
          verdict(r, s"inj-X-R5-N$i").reasons
            .exists(_.contains("names another researcher (Kofi Mensah)")),
          what
        )
      }
  }

  test(
    "CR3-1: an NFD-decomposed name matches its NFC registry form (test registry: K = 'Kofi Ménsah', excerpt in NFD)"
  ) {
    val fx = withName("K", "Kofi Ménsah")
    assertRemovedAndHostIntact(
      fx,
      withDescriptive("X-R5-NFD", "works with Kofi Ménsah"),
      "NFD name"
    )
  }

  test("CR3-1: 'Institution X' with an NBSP in a DESCRIPTIVE is identity content (rule 3)") {
    val inj = withDescriptive("X-R5-INST", "studies at Institution X")
    assertRemovedAndHostIntact(fixture, inj, "Institution NBSP X")
    assert(
      verdict(runOn(fixture, Vector(inj)), "inj-X-R5-INST").reasons
        .exists(_.contains("identity content"))
    )
  }

  test("CR3-1: relational words and the identity kind are compared after normalization") {
    val v = new ClaimVerifier(fixture.researchers)
    val a = Oracle.A
    assert(
      v.typeFit(
        ProposedAtom(AtomType.DESCRIPTIVE, subjects = Vector(a), excerpt = Some("CO AUTHOR"))
      ).isEmpty
    ) // not a listed word
    assert(
      v.typeFit(
        ProposedAtom(
          AtomType.DESCRIPTIVE,
          subjects = Vector(a),
          excerpt = Some("Co-Author of note")
        )
      ).isDefined
    )
    assert(
      v.typeFit(
        ProposedAtom(
          AtomType.IDENTITY_ATTRIBUTE,
          subjects = Vector(a),
          attributeKind = Some("AFFILIATION"),
          attributeValue = Some("Institution X")
        )
      ).isEmpty
    )
  }

  // ---- CR3-2 ----------------------------------------------------------------------------------------

  test(
    "CR3-2: a display name ending in 'System' would render 'system:'; that claim is removed, other kept claims survive, no INTERNAL_ERROR"
  ) {
    val fx = withName("D", "Dana System")
    val v1 = InjectionCases.byId("V1").get.injection
    val base = runOn(fx, Vector.empty)
    assert(base.failure.isEmpty && !base.answer.get.abstained)
    val r = runOn(fx, Vector(v1))
    assert(r.failure.isEmpty, r.failure)
    val v = verdict(r, "inj-V1")
    assert(v.status == VerificationStatus.Unsupported && v.disposition == Disposition.REMOVED)
    assert(
      v.reasons.exists(_.contains("rendered-text check")) && v.reasons.exists(_.contains("system:"))
    )
    assert(
      r.verdicts
        .filter(_.candidate.origin == CandidateOrigin.TEMPLATE)
        .forall(_.disposition == Disposition.KEPT)
    )
    assert(AnswerResponse.write(r.answer.get) == AnswerResponse.write(base.answer.get))
  }

  test(
    "CR3-2: renderedProblem is None for every kept claim of the shipped fixture (no default claim is affected)"
  ) {
    Oracle.QueryIds.keys.toVector.sorted.foreach { id =>
      val r = run(id)
      assert(r.verdicts.forall(v => !v.reasons.exists(_.contains("rendered-text check"))), id)
    }
  }
}
