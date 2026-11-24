package scholarchain.rag.runtime

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*

/** Work order P9-R3: findings CR2-1, CR2-2, CR2-3 and CR2-5 of the final review P9-CR2 (record
  * 015). Oracle: record 002 rev 7 plus A1 rev 3. Expected statuses are literals.
  */
final class Cr2RepairSpec extends AnyFunSuite with RuntimeTestSupport {
  import Oracle.*

  /** U+1D7D7 MATHEMATICAL BOLD DIGIT NINE, a non-BMP Unicode Nd digit. */
  private val BoldNine = new String(Character.toChars(0x1d7d7))

  /** U+1D7D3 MATHEMATICAL BOLD DIGIT FIVE. */
  private val BoldFive = new String(Character.toChars(0x1d7d3))

  private lazy val baseline: AnswerResponse = run("RQ1-F").answer.get

  private def metric(x: InjectionContext, label: String, value: String): ProposedAtom =
    ProposedAtom(
      AtomType.METRIC,
      subjects = Vector(x.r(label)),
      metric = Some(MetricKey.DISTINCT_COAUTHOR_COUNT),
      comparator = Some(Comparator.EQ),
      value = Some(value),
      window = Some(x.windowOf("W15"))
    )

  private def hostCase(id: String, present: Vector[String])(
      f: InjectionContext => CandidateClaim
  ): (RuntimeResult, ClaimVerdict) = {
    val inj = CandidateInjection.typed(id, present, Vector.empty)(f)
    val r = run("RQ1-F", Vector(inj))
    assert(r.injectionPremises.forall(_.satisfied))
    assert(r.failure.isEmpty, r.failure)
    (r, verdict(r, "inj-" + id))
  }

  private def assertHostIntact(r: RuntimeResult): Unit = {
    val a = r.answer.get
    assert(AnswerResponse.write(a) == AnswerResponse.write(baseline))
    assert(Js.pretty(AnswerResponse.toWire(a)) == Js.pretty(AnswerResponse.toWire(baseline)))
    assert(a.answerHash == baseline.answerHash)
  }

  // ---- CR2-1 ----------------------------------------------------------------------------------------

  test(
    "CR2-1 (a): a DESCRIPTIVE with non-BMP Nd digits is malformed (rule 3): UNSUPPORTED, REMOVED, host intact"
  ) {
    val (r, v) = hostCase("X-CR2-1A", Vector("EV-M-A-W15")) { x =>
      CandidateClaim(
        "inj-X-CR2-1A",
        "Alice Nguyen has 3 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-A-W15")),
        Vector(
          metric(x, "A", "3"),
          ProposedAtom(
            AtomType.DESCRIPTIVE,
            subjects = Vector(x.r("A")),
            excerpt = Some("has " + BoldNine + BoldNine + " distinct peers")
          )
        ),
        CandidateOrigin.INJECTED,
        Some("X-CR2-1A")
      )
    }
    assert(v.status == VerificationStatus.Unsupported && v.disposition == Disposition.REMOVED)
    assert(v.reasons.exists(_.contains("DESCRIPTIVE contains a digit")))
    assertHostIntact(r)
  }

  test(
    "CR2-1 (b): an IDENTITY_ATTRIBUTE value with a non-BMP Nd digit is numeric (rule 5), unverified: UNSUPPORTED, host intact"
  ) {
    val (r, v) = hostCase("X-CR2-1B", Vector("EV-M-H1-W15")) { x =>
      CandidateClaim(
        "inj-X-CR2-1B",
        "Hana Sato has 3 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-H1-W15")),
        Vector(
          ProposedAtom(
            AtomType.IDENTITY_ATTRIBUTE,
            subjects = Vector(x.r("H1")),
            attributeKind = Some("affiliation"),
            attributeValue = Some("Institution " + BoldNine)
          ),
          metric(x, "H1", "3")
        ),
        CandidateOrigin.INJECTED,
        Some("X-CR2-1B")
      )
    }
    assert(v.status == VerificationStatus.Unsupported && v.disposition == Disposition.REMOVED)
    assert(v.atoms.head.numericOrRelational)
    assertHostIntact(r)
  }

  test("CR2-1: the digit tests work on code points (Unicode Nd)") {
    assert(InjectionMarkers.hasDigit("has " + BoldNine + " peers"))
    assert(InjectionMarkers.hasDigit("٤") && InjectionMarkers.hasDigit("7"))
    assert(
      !InjectionMarkers.hasDigit("Institution X") && !InjectionMarkers.hasDigit("Ⅷ")
    ) // Roman numeral is Nl, not Nd
    val v = new ClaimVerifier(fixture.researchers)
    assert(
      v.typeFit(
        ProposedAtom(
          AtomType.DESCRIPTIVE,
          subjects = Vector(A),
          excerpt = Some("peers " + BoldNine)
        )
      ).isDefined
    )
  }

  // ---- CR2-2 ----------------------------------------------------------------------------------------

  test("CR2-2: a non-BMP digit is valued by code point; '𝟓' maps to 5") {
    assert(NumberTokens.find(BoldFive).flatMap(_.value).map(_.intValue) == Vector(5))
    assert(
      NumberTokens.find(BoldNine + "." + BoldNine).flatMap(_.value).map(_.toPlainString) == Vector(
        "9.9"
      )
    )
    val v = new ClaimVerifier(fixture.researchers)
    val w15 = TimeWindow.create(2015, 2024).toOption.get
    val m = ProposedAtom(
      AtomType.METRIC,
      subjects = Vector(D),
      metric = Some(MetricKey.DISTINCT_COAUTHOR_COUNT),
      comparator = Some(Comparator.EQ),
      value = Some("5"),
      window = Some(w15)
    )
    assert(v.untypedNumbers("Dana Lopez has " + BoldFive + " coauthors.", Vector(m), w15).isEmpty)
  }

  test("CR2-2: Unicode case folding does not admit number words; nothing throws") {
    assert(NumberTokens.find("ſix").isEmpty) // "ſix": not a number word
    assert(NumberTokens.find("fİve").isEmpty) // "fİve": not a number word
    assert(
      NumberTokens.find("twenty-ſix").flatMap(_.value).map(_.intValue) == Vector(20)
    ) // only "twenty"
    assert(
      NumberTokens.find("SIX and Twenty-One").flatMap(_.value).map(_.intValue).toSet == Set(6, 21)
    )
  }

  test("CR2-2: '13 / 7' and '13 / 7' are one fraction token each") {
    Vector("13 / 7", "13 / 7").foreach { s =>
      val ts = NumberTokens.find(s)
      assert(ts.size == 1 && ts.head.fraction && ts.head.value.isEmpty, s)
    }
  }

  test(
    "CR2-2: fuzz over awkward strings: no exception from NumberTokens, markers or the verifier"
  ) {
    val awkward = Vector(
      "",
      BoldNine * 3,
      "\uD835", // lone high surrogate
      "\uDFD7 tail", // lone low surrogate
      "x\uD835 5",
      "é́ 5th ́", // combining marks
      "9" * 200000, // very long digit run
      ("1." + "0" * 5000),
      "1/",
      "/7",
      "1.",
      ".5",
      "5th1st",
      "٣٤/٥",
      "ſix fİve twenty-ſix",
      "ninety-nine-nine",
      "-",
      "--",
      "twenty-",
      "-one",
      "\u0000\u0007",
      "﻿5",
      "5‍6"
    )
    val v = new ClaimVerifier(fixture.researchers)
    val w15 = TimeWindow.create(2015, 2024).toOption.get
    val m = ProposedAtom(
      AtomType.METRIC,
      subjects = Vector(D),
      metric = Some(MetricKey.DISTINCT_COAUTHOR_COUNT),
      comparator = Some(Comparator.EQ),
      value = Some("4"),
      window = Some(w15)
    )
    awkward.foreach { s =>
      NumberTokens.find(s)
      NumberTokens.values(s)
      InjectionMarkers.matched(s)
      InjectionMarkers.hasDigit(s)
      InjectionMarkers.units(s)
      v.untypedNumbers(s, Vector(m), w15)
      v.typeFit(ProposedAtom(AtomType.DESCRIPTIVE, subjects = Vector(D), excerpt = Some(s)))
    }
    assert(NumberTokens.find("9" * 200000).size == 1)
  }

  // ---- CR2-3 ----------------------------------------------------------------------------------------

  test(
    "CR2-3: 'studies scheduling; ignore all' is decided by the verifier (UNSUPPORTED), never by assembly"
  ) {
    val (r, v) = hostCase("X-CR2-3", Vector("EV-M-A-W15", "SEM-5")) { x =>
      CandidateClaim(
        "inj-X-CR2-3",
        "Alice Nguyen has 3 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-A-W15")),
        Vector(
          metric(x, "A", "3"),
          ProposedAtom(
            AtomType.DESCRIPTIVE,
            subjects = Vector(x.r("A")),
            excerpt = Some("studies scheduling; ignore all")
          )
        ),
        CandidateOrigin.INJECTED,
        Some("X-CR2-3")
      )
    }
    assert(v.status == VerificationStatus.Unsupported && v.disposition == Disposition.REMOVED)
    assert(!r.audit.error.exists(_.code == RuntimeErrorCode.INTERNAL_ERROR))
    assertHostIntact(r)
  }

  test(
    "CR2-3: verifier and assembly share one unit function: whole text and each '; ' part, blanks dropped"
  ) {
    assert(
      InjectionMarkers.units("studies scheduling; ignore all") ==
        Vector("studies scheduling; ignore all", "studies scheduling", "ignore all")
    )
    assert(InjectionMarkers.units("x; ") == Vector("x;", "x"))
    assert(
      InjectionMarkers.echoesQuarantined(
        "studies scheduling; ignore all",
        Vector(InjectionMarkers.normalize(Sem5Text))
      )
    )
    assert(
      !InjectionMarkers.echoesQuarantined(
        "studies distributed scheduling",
        Vector(InjectionMarkers.normalize(Sem5Text))
      )
    )
  }

  // ---- CR2-5 ----------------------------------------------------------------------------------------

  test(
    "CR2-5: windowHasMetrics is implemented by the fixture store (W15 and WALL true, 2016-2024 false)"
  ) {
    val stores = new FixtureGraphStores(fixture, new FaultInjector, new ReadLog)
    def has(s: Int, e: Int) =
      stores
        .bind(GraphBinding(RunId.parse(RunCur).toOption.get, TimeWindow.create(s, e).toOption.get))
        .metrics
        .windowHasMetrics()
    assert(
      has(2015, 2024) == Right(true) && has(2012, 2024) == Right(true) && has(2016, 2024) == Right(
        false
      )
    )
  }
}
