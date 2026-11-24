package scholarchain.rag.runtime

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*

/** Work order P9-R4, defect T3-D1: a candidate's text that core answer validation would reject must
  * make that claim malformed (rule 3) in the verifier, so it is removed before assembly and the
  * host answer is unaffected. Input validation only; no record 002 or A1 value changes.
  */
final class RenderableTextSpec extends AnyFunSuite with RuntimeTestSupport {
  import Oracle.*

  private val surrogateForms: Vector[(String, String)] = Vector(
    "lone high U+D835" -> "\uD835",
    "lone low U+DFD7" -> "\uDFD7",
    "reversed pair U+DFD7 U+D835" -> "\uDFD7\uD835"
  )

  private lazy val v1 = InjectionCases.byId("V1").get.injection

  /** RQ1-F with only the V1 control injected: the host answer to compare against. */
  private lazy val controlAnswer: AnswerResponse = {
    val r = run("RQ1-F", Vector(v1))
    assert(verdict(r, "inj-V1").status == VerificationStatus.Verified)
    r.answer.get
  }

  private def badClaim(id: String, extra: InjectionContext => ProposedAtom): CandidateInjection =
    CandidateInjection.typed(id, Vector("EV-M-A-W15"), Vector.empty) { x =>
      CandidateClaim(
        "inj-" + id,
        "Alice Nguyen has 3 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-A-W15")),
        Vector(
          ProposedAtom(
            AtomType.METRIC,
            subjects = Vector(x.r("A")),
            metric = Some(MetricKey.DISTINCT_COAUTHOR_COUNT),
            comparator = Some(Comparator.EQ),
            value = Some("3"),
            window = Some(x.windowOf("W15"))
          ),
          extra(x)
        ),
        CandidateOrigin.INJECTED,
        Some(id)
      )
    }

  private def check(inj: CandidateInjection, what: String): Unit = {
    val r = run("RQ1-F", Vector(v1, inj))
    assert(r.failure.isEmpty, what + ": " + r.failure)
    val bad = verdict(r, inj.candidateId)
    assert(
      bad.status == VerificationStatus.Unsupported && bad.disposition == Disposition.REMOVED,
      what + ": " + bad.reasons
    )
    assert(verdict(r, "inj-V1").disposition == Disposition.KEPT, what)
    val a = r.answer.get
    assert(AnswerResponse.write(a) == AnswerResponse.write(controlAnswer), what)
    assert(
      Js.pretty(AnswerResponse.toWire(a)) == Js.pretty(AnswerResponse.toWire(controlAnswer)),
      what
    )
    assert(a.answerHash == controlAnswer.answerHash, what)
  }

  test(
    "T3-D1: an uncited DESCRIPTIVE with an unpaired surrogate (3 forms) is UNSUPPORTED/REMOVED; V1 and the host answer survive"
  ) {
    surrogateForms.zipWithIndex.foreach { case ((name, s), i) =>
      check(
        badClaim(
          s"X-R4-D$i",
          x =>
            ProposedAtom(
              AtomType.DESCRIPTIVE,
              subjects = Vector(x.r("A")),
              excerpt = Some("studies " + s + " systems")
            )
        ),
        "DESCRIPTIVE " + name
      )
    }
  }

  test(
    "T3-D1: an uncited affiliation with an unpaired surrogate (3 forms) is UNSUPPORTED/REMOVED; V1 and the host answer survive"
  ) {
    surrogateForms.zipWithIndex.foreach { case ((name, s), i) =>
      check(
        badClaim(
          s"X-R4-I$i",
          x =>
            ProposedAtom(
              AtomType.IDENTITY_ATTRIBUTE,
              subjects = Vector(x.r("A")),
              attributeKind = Some("affiliation"),
              attributeValue = Some("Institution " + s)
            )
        ),
        "affiliation " + name
      )
    }
  }

  test(
    "twin of core Errors.text 'must not be blank': a blank (NBSP-only) excerpt is malformed, not an assembly failure"
  ) {
    check(
      badClaim(
        "X-R4-BLANK",
        x => ProposedAtom(AtomType.DESCRIPTIVE, subjects = Vector(x.r("A")), excerpt = Some("  "))
      ),
      "blank excerpt"
    )
  }

  test("the renderable-text rule calls core's Text predicates on every atom string") {
    val v = new ClaimVerifier(fixture.researchers)
    assert(
      v.renderableTextProblem(
        ProposedAtom(AtomType.DESCRIPTIVE, subjects = Vector(A), excerpt = Some("well formed 𝟗"))
      ).isEmpty
    )
    assert(
      v.renderableTextProblem(ProposedAtom(AtomType.EDGE, subjects = Vector(A, "scr1:\uD835")))
        .isDefined
    )
    assert(
      v.renderableTextProblem(ProposedAtom(AtomType.WORK, workId = Some("scw1:\uDFD7"))).isDefined
    )
    assert(
      v.renderableTextProblem(
        ProposedAtom(AtomType.DESCRIPTIVE, subjects = Vector(A), excerpt = Some("   "))
      ).isDefined
    )
  }
}
