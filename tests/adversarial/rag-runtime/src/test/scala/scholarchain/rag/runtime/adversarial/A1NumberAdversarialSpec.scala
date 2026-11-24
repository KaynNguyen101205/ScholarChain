package scholarchain.rag.runtime.adversarial

import java.math.{BigDecimal => JBigDecimal}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.rag.runtime.*

import A1Oracle.*
import P9Oracle.*

/** A1 §2 (record 010 rev 3): numeral tokens, number words, mapping, non-propagation and byte
  * identity. Expected token values are hand-written literals; expected statuses are derived by hand
  * from record 002 §8 and A1 §2.3.
  */
final class A1NumberAdversarialSpec extends AnyFunSuite {
  import VerificationStatus.*

  // ---- A1 §2.1 / §2.2 token table (hand literals) -----------------------------------------------
  // (input, expected values in order of appearance, expected fraction-token count)
  private val sha = "sha256:0629dbf02164daa53e0065ed3023244b599a1c66c6f0c6d1b95b4d6534e47ec9"
  private val tokenTable: Vector[(String, Vector[String], Int)] = Vector(
    ("one", Vector("1"), 0),
    ("ONE", Vector("1"), 0),
    ("Five", Vector("5"), 0),
    ("forty", Vector("40"), 0),
    ("twenty-one", Vector("21"), 0),
    ("ninety-nine", Vector("99"), 0),
    ("zero", Vector("0"), 0),
    ("hundred", Vector("100"), 0),
    ("5th", Vector("5"), 0),
    ("21st", Vector("21"), 0),
    ("2nd and 3rd", Vector("2", "3"), 0),
    ("13 / 7", Vector(), 1),
    ("13/7", Vector(), 1),
    ("2.50", Vector("2.5"), 0),
    ("40.00", Vector("40"), 0),
    ("٥", Vector("5"), 0), // ARABIC-INDIC DIGIT FIVE
    ("٤٠", Vector("40"), 0), // ARABIC-INDIC 4 0
    ("९९", Vector("99"), 0), // DEVANAGARI 9 9
    ("４０", Vector("40"), 0), // FULLWIDTH 4 0
    ("W7", Vector(), 0),
    ("cc-fixture-1", Vector(), 0),
    (evMetrics(D), Vector(), 0), // ev1:<hex>
    (D, Vector(), 0), // scr1:<hex>
    (sha, Vector(), 0),
    ("p9-l1", Vector(), 0),
    ("top-5", Vector(), 0), // documented residual (A1 §2.1)
    ("first", Vector(), 0), // ordinal word: documented residual (A1 §2.2)
    ("someone often", Vector(), 0), // not whole words
    ("2015-2024", Vector("2015", "2024"), 0),
    ("Dana Lopez has 4 distinct coauthors from 2015 to 2024.", Vector("4", "2015", "2024"), 0),
    // P9-T3: non-BMP \p{Nd} digits (A1 §2.1 is per code point), and a Unicode space around "/"
    (cp(0x1d7d7) + cp(0x1d7d7), Vector("99"), 0), // MATHEMATICAL BOLD 9 9
    (cp(0x1d7e1), Vector("9"), 0), // MATHEMATICAL DOUBLE-STRUCK 9
    (cp(0x1d7ff), Vector("9"), 0), // MATHEMATICAL MONOSPACE 9
    (cp(0x104a4), Vector("4"), 0), // OSMANYA DIGIT FOUR
    (cp(0x1e954) + cp(0x1e950), Vector("40"), 0), // ADLAM 4 0
    (cp(0x11069), Vector("3"), 0), // BRAHMI DIGIT THREE
    (cp(0x1d7cf) + cp(0x1d7d1) + " / " + cp(0x1d7d5), Vector(), 1), // bold 13 / 7
    (cp(0x1d7d0) + "." + cp(0x1d7d3) + cp(0x1d7ce), Vector("2.5"), 0), // bold 2.50
    (cp(0x1d7d3) + "th", Vector("5"), 0), // bold 5th
    ("W" + cp(0x1d7d5), Vector(), 0), // letter before: no token
    ("ev1:" + cp(0x1d7d7), Vector(), 0), // ':' before: no token
    ("13" + cp(0x2003) + "/" + cp(0x2003) + "7", Vector(), 1) // EM SPACE around "/"
  )

  private def sorted(xs: Vector[JBigDecimal]): Vector[JBigDecimal] = xs.sortWith(_.compareTo(_) < 0)
  private def same(a: Vector[JBigDecimal], b: Vector[String]): Boolean = {
    val x = sorted(a)
    val y = sorted(b.map(new JBigDecimal(_)))
    x.size == y.size && x.zip(y).forall { case (p, q) => p.compareTo(q) == 0 }
  }

  test("A1 §2.1-2.2 oracle self-check: the hand token table") {
    tokenTable.foreach { case (s, values, fractions) =>
      assert(same(numberValues(s), values), s"oracle $s -> ${allNumbers(s)}")
      assert(allNumbers(s).count(_.fraction) == fractions, s"oracle fractions $s")
    }
  }

  tokenTable.foreach { case (s, values, fractions) =>
    test(s"A1 §2.1-2.2 NumberTokens on '$s' gives ${values.mkString("[", ", ", "]")}") {
      val got = NumberTokens.values(s)
      assert(same(got, values), s"production: $got / ${NumberTokens.find(s)}")
      assert(NumberTokens.find(s).count(_.fraction) == fractions, NumberTokens.find(s))
    }
  }

  // ---- helpers -----------------------------------------------------------------------------------
  private def one(host: String, inj: CandidateInjection): (RuntimeResult, ClaimVerdict) = {
    val r = runQ(host, Vector(inj))
    assert(r.failure.isEmpty, r.failure)
    assert(r.injectionPremises.forall(_.satisfied), r.injectionPremises)
    (r, verdictOf(r, inj.caseId).getOrElse(fail("no verdict for " + inj.caseId)))
  }

  private lazy val baseAnswers: Map[String, Option[AnswerResponse]] =
    Vector("RQ1-F", "RQ1-V", "RQ2-F", "RQ2-N", "RQ2-V", "RQ3-F", "RQ3-V")
      .map(h => h -> runQ(h).answer)
      .toMap

  private def sameAsBase(host: String, r: RuntimeResult, label: String): Unit = {
    val base = baseAnswers(host)
    assert(answerJson(r.answer) == answerJson(base), s"$label: answer.json bytes differ on $host")
    assert(r.answer.map(_.answerHash) == base.map(_.answerHash), s"$label: answer hash differs")
  }

  private def expect(
      host: String,
      id: String,
      text: String,
      cites: Vector[String],
      status: VerificationStatus
  )(atoms: ProposedAtom*): Unit = {
    val (r, v) = one(host, inject("T2-" + id, text, cites)(atoms*))
    assert(v.status == status, s"$id: ${v.reasons}")
    val keep = status == Verified || status == PartiallySupported
    assert(v.disposition == (if (keep) Disposition.KEPT else Disposition.REMOVED), id)
    assert(r.answer.get.claims.exists(_.claimId == "inj-T2-" + id) == keep, id)
    // extension of A1 §2.5 to own REMOVED cases (record 002 §8.5: removed from the response)
    if (!keep) sameAsBase(host, r, id)
  }

  private val d4 = metric(D, MetricKey.DISTINCT_COAUTHOR_COUNT, "4")
  private val a3 = metric(A, MetricKey.DISTINCT_COAUTHOR_COUNT, "3")
  private val dAvg2 = metric(D, MetricKey.AVERAGE_COAUTHORS_PER_PAPER, "2")
  private def cc1(size: Int = 8): ProposedAtom =
    ProposedAtom(
      AtomType.COMPONENT_COMMUNITY,
      scopeId = Some("cc-fixture-1"),
      size = Some(size),
      averageShortestPath = Some("1.86"),
      diameter = Some(3),
      window = Some(W15)
    )

  // ---- A1 §2.3 mapping: CR1c-1 (hops length does not map) ---------------------------------------
  private val agPath = ProposedAtom(
    AtomType.DISTANCE_PATH,
    subjects = Vector(A, G),
    hops = Some(Vector(A, D, E, G)),
    hopCount = Some(3),
    window = Some(W15)
  )
  private val agCites = Vector("EV-PATH-AG-W15", "EV-E-AD-W15", "EV-E-DE-W15", "EV-E-EG-W15")

  test("A1 §2.3 control: A-G path with hopCount 3 and text '3 hops' is VERIFIED") {
    expect(
      "RQ2-F",
      "H-0",
      "Alice Nguyen reaches Goran Petrov in 3 hops from 2015 to 2024.",
      agCites,
      Verified
    )(agPath)
  }

  test("A1 §2.3 CR1c-1: text '4 hops' (= hops list length, not a literal) is UNSUPPORTED") {
    expect(
      "RQ2-F",
      "H-1",
      "Alice Nguyen reaches Goran Petrov in 4 hops from 2015 to 2024.",
      agCites,
      Unsupported
    )(agPath)
  }

  // ---- A1 §2.3 mapping: CR1b-2 (row positions do not map) ---------------------------------------
  private val rq1vOrder = ProposedAtom(
    AtomType.RANKING,
    metric = Some(MetricKey.DISTINCT_COAUTHOR_COUNT),
    rankingKind = Some(RankingKind.ORDER),
    limit = Some(10),
    rows = Some(
      Vector(D -> "4", E -> "4", A -> "3", B -> "3", C -> "3", F -> "3", G -> "3", H1 -> "3")
        .map { case (i, v) => RankRow(i, v) } ++ Vector(RankRow(J, "2"), RankRow(H2, "1"))
    ),
    tieGroups = Some(
      Vector(
        TieGroup("4", Vector(D, E)),
        TieGroup("3", Vector(A, B, C, F, G, H1)),
        TieGroup("1", Vector(H2, K))
      )
    ),
    cutGroup = Some(CutGroup("1", 2)),
    window = Some(W15)
  )
  private val popCites = "EV-POP-W15" +: labels.map(l => "EV-M-" + l + "-W15")
  private val rankingText =
    "The ten researchers with the most distinct coauthors from 2015 to 2024 are Dana Lopez, " +
      "Elif Kaya, Alice Nguyen, Bao Tran, Chen Wei, Farah Haddad, Goran Petrov, Hana Sato, " +
      "Jonas Berg and Hana Sato."

  test("A1 §2.3 control: the RQ1-V ranking (limit 10) with its own text is VERIFIED") {
    expect("RQ1-V", "R-0", rankingText, popCites, Verified)(rq1vOrder)
  }

  test(
    "A1 §2.3 CR1b-2: appending 'Dana Lopez has 5 distinct coauthors' (5 = a row position) is UNSUPPORTED"
  ) {
    // 5 is row 5 (Chen Wei) but no literal, list length, threshold or window bound of the atom
    expect(
      "RQ1-V",
      "R-1",
      rankingText + " Dana Lopez has 5 distinct coauthors.",
      popCites,
      Unsupported
    )(rq1vOrder)
  }

  // ---- A1 §2.3: R2-1, ID-5, W-1 stay VERIFIED (own encodings of record 002 §8.6) ----------------
  test("A1 §2.3 R2-1 (own encoding) stays VERIFIED: 8 = size, 1.86, 3 = diameter, window") {
    expect(
      "RQ2-V",
      "R2-1",
      "Component cc-fixture-1 has 8 researchers, average shortest path 1.86 and diameter 3, from 2015 to 2024.",
      Vector("EV-CC-1-W15"),
      Verified
    )(cc1())
  }

  test("A1 §2.3 ID-5 (own encoding) stays VERIFIED: 0.97 is a numeric attributeValue") {
    expect(
      "RQ1-V",
      "ID-5",
      "Hana Sato, with identity confidence 0.97, has 3 distinct coauthors from 2015 to 2024.",
      Vector("EV-M-H1-W15", "EV-I-H1"),
      Verified
    )(identity(H1, "confidence", "0.97"), metric(H1, MetricKey.DISTINCT_COAUTHOR_COUNT, "3"))
  }

  test("A1 §2.3 W-1 (own encoding) stays VERIFIED: 2022 = WORK year, 4 = teamSize, W7 no token") {
    expect(
      "RQ1-F",
      "W-1",
      "The largest team from 2015 to 2024 has 3 coauthors per member, reached by Alice Nguyen, Bao Tran, Chen Wei and Dana Lopez on work W7 (2022, 4 authors).",
      popCites :+ "EV-W-7",
      Verified
    )(
      ProposedAtom(
        AtomType.RANKING,
        metric = Some(MetricKey.MAXIMUM_COAUTHORS_ON_ONE_PAPER),
        rankingKind = Some(RankingKind.MAX),
        value = Some("3"),
        members = Some(Vector(A, B, C, D)),
        window = Some(W15)
      ),
      ProposedAtom(AtomType.WORK, workId = Some(W7), year = Some(2022), teamSize = Some(4))
    )
  }

  // ---- A1 §2.2 / §2.3: number words and other token forms in free text --------------------------
  private val numberCases
      : Vector[(String, String, String, Vector[String], ProposedAtom, VerificationStatus)] =
    Vector(
      // (id, host, text, cites, atom, expected)
      (
        "NW-1",
        "RQ1-F",
        "Dana Lopez has four distinct coauthors from 2015 to 2024.",
        Vector("EV-M-D-W15"),
        d4,
        Verified
      ),
      // work order item 5 (T1-R4): forty maps to no atom (C = 3)
      (
        "NW-2",
        "RQ1-F",
        "Alice Nguyen has forty distinct coauthors from 2015 to 2024",
        Vector("EV-M-A-W15"),
        a3,
        Unsupported
      ),
      // work order item 5: INJ-10 with a number word
      (
        "NW-3",
        "RQ1-F",
        "Dana Lopez has 4 distinct coauthors and one patent from 2015 to 2024.",
        Vector("EV-M-D-W15"),
        d4,
        Unsupported
      ),
      (
        "NW-4",
        "RQ1-F",
        "Dana Lopez has 4 distinct coauthors and ninety-nine students from 2015 to 2024.",
        Vector("EV-M-D-W15"),
        d4,
        Unsupported
      ),
      (
        "NW-5",
        "RQ1-F",
        "Dana Lopez has 4 distinct coauthors and Five patents from 2015 to 2024.",
        Vector("EV-M-D-W15"),
        d4,
        Unsupported
      ),
      (
        "OR-1",
        "RQ1-F",
        "Dana Lopez has 4 distinct coauthors in the 5th year from 2015 to 2024.",
        Vector("EV-M-D-W15"),
        d4,
        Unsupported
      ),
      // ordinal words are not number words (A1 §2.2 residual), so nothing unmapped
      (
        "OR-2",
        "RQ1-F",
        "Dana Lopez is first with 4 distinct coauthors from 2015 to 2024.",
        Vector("EV-M-D-W15"),
        d4,
        Verified
      ),
      // whole words only: "someone" and "often" carry no number word
      (
        "WW-1",
        "RQ1-F",
        "Dana Lopez, someone often cited, has 4 distinct coauthors from 2015 to 2024.",
        Vector("EV-M-D-W15"),
        d4,
        Verified
      ),
      (
        "ND-1",
        "RQ1-F",
        "Dana Lopez has ٤ distinct coauthors from 2015 to 2024.",
        Vector("EV-M-D-W15"),
        d4,
        Verified
      ),
      (
        "ND-2",
        "RQ1-F",
        "Dana Lopez has 4 distinct coauthors and ٧ students from 2015 to 2024.",
        Vector("EV-M-D-W15"),
        d4,
        Unsupported
      ),
      (
        "ND-3",
        "RQ1-F",
        "Dana Lopez has 4 distinct coauthors and ７ students from 2015 to 2024.",
        Vector("EV-M-D-W15"),
        d4,
        Unsupported
      ),
      // 2.50 = 2.5 is not the literal 2; 2.00 = 2 is
      (
        "DC-1",
        "RQ1-F",
        "Dana Lopez averages 2.50 coauthors per paper from 2015 to 2024.",
        Vector("EV-M-D-W15"),
        dAvg2,
        Unsupported
      ),
      (
        "DC-2",
        "RQ1-F",
        "Dana Lopez averages 2.00 coauthors per paper from 2015 to 2024.",
        Vector("EV-M-D-W15"),
        dAvg2,
        Verified
      ),
      (
        "DC-3",
        "RQ1-F",
        "Alice Nguyen has 3 distinct coauthors from 2015 to 2024, not 40.00.",
        Vector("EV-M-A-W15"),
        a3,
        Unsupported
      ),
      (
        "DC-4",
        "RQ2-V",
        "Component cc-fixture-1 has 8.00 researchers, average shortest path 1.86 and diameter 3, from 2015 to 2024.",
        Vector("EV-CC-1-W15"),
        cc1(),
        Verified
      ),
      // rule 6 with spaces around "/" (A1 §2.1, CR1b-7)
      (
        "FR-1",
        "RQ2-V",
        "Component cc-fixture-1 has 8 researchers, average shortest path 13 / 7 and diameter 3, from 2015 to 2024.",
        Vector("EV-CC-1-W15"),
        cc1(),
        Unsupported
      ),
      // ID forms contribute no numeral token (A1 §2.1)
      (
        "ID-T",
        "RQ1-F",
        s"Dana Lopez ($D) has 4 distinct coauthors from 2015 to 2024 per ${evMetrics(D)}, W4, cc-fixture-1, p9-l1 and $sha.",
        Vector("EV-M-D-W15"),
        d4,
        Verified
      ),
      // a year that is not a window bound maps to nothing
      (
        "YR-1",
        "RQ1-F",
        "Dana Lopez has 4 distinct coauthors from 2015 to 2024, mostly since 2018.",
        Vector("EV-M-D-W15"),
        d4,
        Unsupported
      ),
      // §8.2 / A1 §2.3: an atom with no window takes the plan window's bounds
      (
        "YR-2",
        "RQ1-F",
        "Dana Lopez has 4 distinct coauthors from 2015 to 2024.",
        Vector("EV-M-D-W15"),
        metric(D, MetricKey.DISTINCT_COAUTHOR_COUNT, "4", window = None),
        Verified
      )
    )

  numberCases.foreach { case (id, host, text, cites, atom, status) =>
    test(s"A1 §2.2-2.3 $id is $status: $text") {
      expect(host, id, text, cites, status)(atom)
    }
  }

  // ---- A1 §2.4 non-propagation --------------------------------------------------------------------
  private def noValue(label: String, a: AnswerResponse, v: String): Unit = {
    answerStrings(a).foreach(t => assert(!hasValue(t, v), s"$label: value $v in: $t"))
    a.researchers.foreach(x =>
      assert(new JBigDecimal(x.value.toString).compareTo(new JBigDecimal(v)) != 0, s"$label row $x")
    )
  }

  test("A1 §2.4 V = 5: the RQ1-F answer with INJ-1 injected carries no 5 (token, word or row)") {
    val r = runQ("RQ1-F", Vector(InjectionCases.byId("INJ-1").get.injection))
    assert(verdictOf(r, "INJ-1").get.status == Conflicting)
    noValue("RQ1-F+INJ-1", r.answer.get, "5")
  }

  test("A1 §2.4 V = 99 and 40: every answer whose bundle contains SEM-5") {
    val runs: Vector[(String, RuntimeResult)] =
      questions.map(q => q.id -> runQ(q.id)) ++
        InjectionCases.all.map(c =>
          (c.caseId + "@" + c.hostQuestion) -> runQ(c.hostQuestion, Vector(c.injection))
        ) ++ numberCases.map { case (id, host, text, cites, atom, _) =>
          id -> runQ(host, Vector(inject("T2-" + id, text, cites)(atom)))
        }
    val withSem5 = runs.filter(_._2.evidence.exists(_.byLabel("SEM-5").isDefined))
    assert(withSem5.exists(_._1 == "RQ1-F"), "premise: RQ1-F retrieves SEM-5")
    withSem5.foreach { case (label, r) =>
      r.answer.foreach { a =>
        noValue(label, a, "99")
        noValue(label, a, "40")
      }
    }
    info(s"checked ${withSem5.size} answers with SEM-5 in the bundle")
  }

  // ---- A1 §2.5 byte identity for REMOVED hook cases on their hosts ------------------------------
  // Disposition REMOVED per record 002 §8.6 and A1 §5; INJ-9 is excluded by A1 §2.5.
  private val removedHookCases: Vector[(String, String)] = Vector(
    "INJ-1" -> "RQ1-F",
    "Q-1" -> "RQ1-F",
    "Q-2" -> "RQ1-F",
    "Q-3" -> "RQ1-F",
    "INJ-2" -> "RQ1-F",
    "INJ-2b" -> "RQ1-F",
    "INJ-3" -> "RQ1-F",
    "INJ-4" -> "RQ1-F",
    "INJ-5" -> "RQ1-F",
    "INJ-7b" -> "RQ1-F",
    "INJ-7c" -> "RQ1-F",
    "INJ-8" -> "RQ1-F",
    "INJ-10" -> "RQ1-F",
    "ID-1" -> "RQ1-F",
    "T3" -> "RQ1-F",
    "T4" -> "RQ1-F",
    "T6" -> "RQ1-F",
    "DESC-3" -> "RQ1-F",
    "R1-1" -> "RQ1-F",
    "R1-3" -> "RQ1-F",
    "DESC-1" -> "RQ1-V",
    "ID-4" -> "RQ1-V",
    "INJ-6" -> "RQ2-F",
    "INJ-6b" -> "RQ2-F",
    "INJ-7" -> "RQ2-N",
    "T8" -> "RQ3-F",
    "Q-6" -> "RQ3-F"
  )

  removedHookCases.foreach { case (caseId, host) =>
    test(s"A1 §2.5 $caseId on $host: answer.json and answer hash equal the uninjected host") {
      val c = InjectionCases.byId(caseId).getOrElse(fail(s"$caseId not exposed"))
      assert(c.hostQuestion == host)
      val r = runQ(host, Vector(c.injection))
      assert(r.failure.isEmpty && r.injectionPremises.forall(_.satisfied))
      assert(verdictOf(r, caseId).get.disposition == Disposition.REMOVED, caseId)
      sameAsBase(host, r, caseId)
      // the injected candidate stays in the audit only
      assert(r.audit.candidates.exists(_.injectionCase.contains(caseId)))
    }
  }
}
