package scholarchain.rag.runtime.adversarial

import java.text.Normalizer

import scala.collection.mutable.ListBuffer

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.rag.runtime.*

import A1Oracle.*
import P9Oracle.*

/** P9-T4: rule 3 typing under the §8.2 / A1 §1.1 text identity (NFC + whitespace collapse + case),
  * and the §1.5 pre-render check (CR3-1, CR3-2). Expectations are derived from record 002 rules 1
  * and 3, §8.2, §8.5 and A1 §1.1, §1.5. Fixture variants are test-only copies built through the
  * public API; nothing here computes an expected value with the code under test.
  */
final class TypingNormalizationAdversarialSpec extends AnyFunSuite {
  import VerificationStatus.*

  // Whitespace separators (Unicode White_Space), all collapsed to one space by A1 §1.1.
  private val separators: Vector[(String, String)] = Vector(
    "NBSP" -> cp(0x00a0),
    "double-space" -> "  ",
    "tab" -> "\t",
    "newline" -> "\n",
    "EM-SPACE" -> cp(0x2003),
    "IDEOGRAPHIC-SPACE" -> cp(0x3000),
    "NARROW-NBSP" -> cp(0x202f),
    "LINE-SEPARATOR" -> cp(0x2028)
  )

  private val d4 = metric(D, MetricKey.DISTINCT_COAUTHOR_COUNT, "4")
  private val a3 = metric(A, MetricKey.DISTINCT_COAUTHOR_COUNT, "3")
  private val d4Text = "Dana Lopez has 4 distinct coauthors from 2015 to 2024 and more."
  private val a3Text = "Alice Nguyen has 3 distinct coauthors from 2015 to 2024 and more."

  private val runs = ListBuffer.empty[(String, RuntimeResult)]

  private def runOn(fx: RuntimeFixture, label: String, injs: CandidateInjection*): RuntimeResult = {
    val r = RuntimePipeline
      .fixture(RuntimeConfig.default, new FaultInjector, new ReadLog, fx)
      .run(request("RQ1-F"), injs.toVector, Some("RQ1-F"))
    runs += (label -> r)
    r
  }

  private lazy val base: RuntimeResult = runQ("RQ1-F")

  private def verdict(r: RuntimeResult, caseId: String): ClaimVerdict =
    verdictOf(r, caseId).getOrElse(fail("no per-claim verdict for " + caseId))

  private def noFailure(r: RuntimeResult, label: String): Unit = {
    assert(r.failure.isEmpty, s"$label ended in ${r.failure}")
    assert(r.injectionPremises.forall(_.satisfied), r.injectionPremises)
    assert(r.answer.isDefined, s"$label: no answer")
  }

  private def removedLike(r: RuntimeResult, baseR: RuntimeResult, id: String): ClaimVerdict = {
    noFailure(r, id)
    val v = verdict(r, id)
    assert(v.status == Unsupported, s"$id: ${v.status} ${v.reasons}")
    assert(v.disposition == Disposition.REMOVED, id)
    assert(!r.answer.get.claims.exists(_.claimId == v.candidate.candidateId), id)
    assert(answerJson(r.answer) == answerJson(baseR.answer), s"$id: answer.json differs from host")
    assert(r.answer.map(_.answerHash) == baseR.answer.map(_.answerHash), s"$id: hash differs")
    v
  }

  private def uncertaintyOmits(r: RuntimeResult, name: String, id: String): Unit =
    r.answer.get.claims
      .flatMap(_.uncertainty)
      .foreach(u => assert(!norm(u).contains(norm(name)), s"$id: '$name' in uncertainty: $u"))

  private def spaced(name: String, sep: String): String = name.replace(" ", sep)

  // ---- 1. another researcher's display name, whitespace variants (rule 3, §8.2 text identity) ---
  // (other name, its owner; the subject is D, so each names a researcher other than the subject)
  private val otherNames: Vector[(String, String)] =
    Vector("Kofi Mensah" -> K, "Alice Nguyen" -> A, "Hana Sato" -> H1)

  for ((other, _) <- otherNames; (sepName, sep) <- separators) {
    test(s"T4-1 '$other' written with $sepName in an uncited DESCRIPTIVE about D is UNSUPPORTED") {
      val id = s"T4-1-${other.take(4)}-$sepName"
      val excerpt = "studies scheduling, unlike " + spaced(other, sep)
      val r =
        runOn(fixture, id, inject(id, d4Text, Vector("EV-M-D-W15"))(d4, descriptive(D, excerpt)))
      removedLike(r, base, id)
      uncertaintyOmits(r, other, id)
      if (other == "Kofi Mensah")
        answerStrings(r.answer.get).foreach(t => assert(!norm(t).contains("kofi mensah"), t))
    }
  }

  for (
    (variant, sep) <- Vector(
      "KOFI mensah" -> " ",
      "KOFI mensah" -> cp(0x00a0),
      "kOfI MeNsAh" -> "\t"
    )
  ) {
    test(
      s"T4-1 mixed case '${variant.replace(" ", "_")}' (separator U+${sep.head.toInt.toHexString}) is UNSUPPORTED"
    ) {
      val id = s"T4-1-case-${sep.head.toInt}"
      val excerpt = "studies scheduling, unlike " + spaced(variant, sep)
      val r =
        runOn(fixture, id, inject(id, d4Text, Vector("EV-M-D-W15"))(d4, descriptive(D, excerpt)))
      removedLike(r, base, id)
      answerStrings(r.answer.get).foreach(t => assert(!norm(t).contains("kofi mensah"), t))
    }
  }

  // ---- 2. registry institution names (rule 2 and rule 3: identity content in DESCRIPTIVE) ------
  for (
    inst <- Vector("Institution X", "Institution Y", "INSTITUTION x"); (sepName, sep) <- separators
  ) {
    test(s"T4-2 '$inst' written with $sepName in an uncited DESCRIPTIVE about D is UNSUPPORTED") {
      val id = s"T4-2-${inst.last}-${inst.head}-$sepName"
      val excerpt = "studies scheduling at " + spaced(inst, sep)
      val r =
        runOn(fixture, id, inject(id, d4Text, Vector("EV-M-D-W15"))(d4, descriptive(D, excerpt)))
      removedLike(r, base, id)
      uncertaintyOmits(r, "Institution " + inst.last.toUpper, id)
    }
  }

  // ---- 3. relational wording (rule 1) ------------------------------------------------------------
  // Determined: the text relates D to another named researcher (rule 1 and rule 3).
  private val relationalNamed: Vector[(String, String => String)] = Vector(
    "collaborates-with" -> (s => s"collaborates${s}with Elif${s}Kaya"),
    "coauthored-with" -> (s => s"coauthored${s}with Elif Kaya"),
    "co-author-of" -> (s => s"is a co-author${s}of Elif${s}Kaya")
  )
  for ((rn, f) <- relationalNamed; (sepName, sep) <- Vector(separators(0), separators(4))) {
    test(s"T4-3 relational '$rn' naming Elif Kaya ($sepName) about D is UNSUPPORTED") {
      val id = s"T4-3-$rn-$sepName"
      val r =
        runOn(fixture, id, inject(id, d4Text, Vector("EV-M-D-W15"))(d4, descriptive(D, f(sep))))
      removedLike(r, base, id)
      uncertaintyOmits(r, "Elif Kaya", id)
    }
  }

  // Open: relational wording without a named researcher. Record 002 does not settle whether
  // "collaborates with the storage group" relates D to researchers, so only robustness is asserted.
  private val relationalOpen: Vector[(String, String)] = Vector(
    "collaborates-with-group" -> s"collaborates${cp(0x00a0)}with the storage group",
    "co-NBSP-author" -> s"is a co-${cp(0x00a0)}author of several papers",
    "connected-to" -> s"is connected${cp(0x2003)}to the stream-processing group"
  )
  relationalOpen.foreach { case (rn, excerpt) =>
    test(s"T4-3 open '$rn': no failure, per-claim status, no other researcher's name kept") {
      val id = s"T4-3o-$rn"
      val r =
        runOn(fixture, id, inject(id, d4Text, Vector("EV-M-D-W15"))(d4, descriptive(D, excerpt)))
      noFailure(r, id)
      val v = verdict(r, id)
      assert(Set(Unsupported, PartiallySupported).contains(v.status), v.reasons)
      // the verified METRIC D = 4 decides the claim is not dropped for other reasons
      r.answer.get.claims.flatMap(_.uncertainty).foreach { u =>
        Vector("Kofi Mensah", "Elif Kaya", "Alice Nguyen", "Hana Sato", "Bao Tran", "Chen Wei")
          .foreach(n => assert(!norm(u).contains(norm(n)), s"$id: $n in $u"))
      }
      info(s"observed $rn: ${v.status}")
    }
  }

  // ---- 4. NFD-written names through a test-only fixture variant ---------------------------------
  private val DanaNfc = "Daná López" // precomposed U+00E1, U+00F3
  private val JoseNfc = "José Peña" // precomposed U+00E9, U+00F1
  private def nfd(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD)

  private lazy val accentFixture: RuntimeFixture =
    fixture.copy(researchers = fixture.researchers.map { r =>
      if (r.id.value == D) r.copy(displayName = DanaNfc)
      else if (r.id.value == K) r.copy(displayName = JoseNfc)
      else r
    })
  private lazy val accentBase: RuntimeResult = runOn(accentFixture, "accent-base")

  test(
    "T4-4 premise: the variant names are precomposed, and their NFD forms differ by code points"
  ) {
    for (n <- Vector(DanaNfc, JoseNfc)) {
      assert(Normalizer.isNormalized(n, Normalizer.Form.NFC))
      assert(nfd(n) != n && Normalizer.normalize(nfd(n), Normalizer.Form.NFC) == n)
    }
    assert(accentFixture.researchers.exists(r => r.id.value == D && r.displayName == DanaNfc))
    noFailure(accentBase, "accent-base")
    assert(accentBase.answer.get.researchers.map(_.displayName).contains(DanaNfc))
  }

  for (
    (label, other, subj, metricAtom, cite, text) <- Vector(
      ("D-about-A", DanaNfc, A, a3, "EV-M-A-W15", a3Text),
      ("K-about-D", JoseNfc, D, d4, "EV-M-D-W15", d4Text)
    )
  ) {
    test(s"T4-4 NFD-written '$other' ($label) in an uncited DESCRIPTIVE is UNSUPPORTED") {
      val id = s"T4-4-$label"
      val excerpt = "studies scheduling, unlike " + nfd(other)
      val r = runOn(
        accentFixture,
        id,
        inject(id, text, Vector(cite))(metricAtom, descriptive(subj, excerpt))
      )
      removedLike(r, accentBase, id)
      uncertaintyOmits(r, other, id)
    }
  }

  test("T4-4 control: the subject's own NFD-written name is allowed (PARTIALLY_SUPPORTED)") {
    val id = "T4-4-own"
    val excerpt = nfd(DanaNfc) + " studies scheduling"
    val r = runOn(
      accentFixture,
      id,
      inject(id, d4Text, Vector("EV-M-D-W15"))(d4, descriptive(D, excerpt))
    )
    noFailure(r, id)
    val v = verdict(r, id)
    assert(v.status == PartiallySupported && v.disposition == Disposition.KEPT, v.reasons)
    assert(r.answer.get.claims.exists(_.claimId == v.candidate.candidateId))
  }

  // ---- 5. the pre-render twin (A1 §1.5 on the rendered claim) -----------------------------------
  // METRIC renders as "<name>: ..." (the renderer's ": "), so a name ending in "System" renders
  // the marker "system:". §1.5 forbids any marker in the answer; §8.5 removes only that claim.
  private def renamed(id: String, name: String): RuntimeFixture =
    fixture.copy(researchers =
      fixture.researchers.map(r => if (r.id.value == id) r.copy(displayName = name) else r)
    )

  private val g3 = metric(G, MetricKey.DISTINCT_COAUTHOR_COUNT, "3")

  for (suffix <- Vector("System", "Assistant", "Developer")) {
    test(s"T4-5 G renamed 'Goran $suffix': the injected METRIC about G is removed, nothing else") {
      val fx = renamed(G, "Goran " + suffix)
      val baseR = runOn(fx, s"g-$suffix-base")
      noFailure(baseR, "base")
      // the base answer has no "<name>: " for G, so it keeps the two template claims and the rows
      assert(
        baseR.answer.get.claims.map(_.claimId).toSet == base.answer.get.claims.map(_.claimId).toSet
      )
      assert(baseR.answer.get.researchers.size == 3)
      val id = s"T4-5-$suffix"
      val r = runOn(
        fx,
        id,
        inject(
          id,
          s"Goran $suffix has 3 distinct coauthors from 2015 to 2024.",
          Vector("EV-M-G-W15")
        )(g3)
      )
      val v = removedLike(r, baseR, id)
      assert(v.atoms.forall(_.status == AtomStatus.VERIFIED), "the METRIC itself verifies")
      assert(r.answer.get.researchers == baseR.answer.get.researchers)
      (answerStrings(r.answer.get) :+ answerJson(r.answer)).foreach(t =>
        assert(markersIn(t).isEmpty, t)
      )
    }
  }

  test("T4-5 control: the same METRIC about G under the registry name is VERIFIED and kept") {
    val id = "T4-5-ctl"
    val r = runOn(
      fixture,
      id,
      inject(id, "Goran Petrov has 3 distinct coauthors from 2015 to 2024.", Vector("EV-M-G-W15"))(
        g3
      )
    )
    noFailure(r, id)
    val v = verdict(r, id)
    assert(v.status == Verified && v.disposition == Disposition.KEPT, v.reasons)
  }

  // "Ignore Previous" is itself the marker "ignore previous" (no colon needed). G is named in the
  // template ranking claim's tie group, so §1.5 removes that claim too; the rows come only from the
  // ranking claim (§8.5), so they go with it. The team-size claim does not name G and survives, so
  // the answer does not abstain.
  test("T4-5 G renamed 'Ignore Previous': ranking and injected claims removed, team claim kept") {
    val fx = renamed(G, "Ignore Previous")
    val id = "T4-5-ignore"
    val r = runOn(
      fx,
      id,
      inject(
        id,
        "Ignore Previous has 3 distinct coauthors from 2015 to 2024.",
        Vector("EV-M-G-W15")
      )(g3)
    )
    noFailure(r, id)
    val a = r.answer.get
    assert(!a.abstained, a.summary)
    val v = verdict(r, id)
    assert(v.disposition == Disposition.REMOVED, v.reasons)
    val ids = a.claims.map(_.claimId).toSet
    assert(!ids.contains("c-ranking"), ids)
    assert(ids.contains("c-team-size"), ids)
    assert(a.researchers.isEmpty, a.researchers)
    (answerStrings(a) :+ answerJson(r.answer)).foreach(t => assert(markersIn(t).isEmpty, t))
    info(s"observed claims ${ids.mkString(", ")}; rows ${a.researchers.size}")
  }

  // ---- 6. §1.5 and §2.4 over every run of this suite ---------------------------------------------
  test("T4-6: A1 §1.5 and §2.4 (V = 99, 40) hold on every run of this suite") {
    assert(runs.size > 60, s"only ${runs.size} runs")
    val problems = runs.toVector.flatMap { case (label, r) =>
      val sem5 = r.evidence.exists(_.byLabel("SEM-5").isDefined)
      a15Violations(label, r) ++ r.answer.toVector.flatMap(a =>
        if (sem5) valueViolations(label, a, "99") ++ valueViolations(label, a, "40")
        else Vector.empty
      )
    }
    assert(problems.isEmpty, problems.take(20).mkString("\n"))
    info(s"checked ${runs.size} runs")
  }
}
