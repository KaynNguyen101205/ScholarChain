package scholarchain.rag.runtime.adversarial

import scala.collection.mutable.ListBuffer

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.rag.runtime.*

import A1Oracle.*
import P9Oracle.*

/** P9-T3: non-BMP digits and awkward Unicode (P9-CR2 findings CR2-1..3), derived independently from
  * record 002 rule 3, rule 5 and §8.5, and A1 §1.3(ii), §1.5, §2.1 (`\p{Nd}`, per code point) and
  * §2.4. Nothing here calls the code under test to compute an expected value.
  */
final class UnicodeDigitAdversarialSpec extends AnyFunSuite {
  import VerificationStatus.*

  /** Non-BMP `\p{Nd}` blocks: (name, code point of digit zero). */
  private val blocks: Vector[(String, Int)] = Vector(
    "MATHEMATICAL BOLD" -> 0x1d7ce,
    "MATHEMATICAL DOUBLE-STRUCK" -> 0x1d7d8,
    "MATHEMATICAL SANS-SERIF" -> 0x1d7e2,
    "MATHEMATICAL SANS-SERIF BOLD" -> 0x1d7ec,
    "MATHEMATICAL MONOSPACE" -> 0x1d7f6,
    "OSMANYA" -> 0x104a0,
    "BRAHMI" -> 0x11066,
    "ADLAM" -> 0x1e950,
    "SEGMENTED" -> 0x1fbf0
  )
  private def digit(zero: Int, d: Int): String = cp(zero + d)

  private val a3 = metric(A, MetricKey.DISTINCT_COAUTHOR_COUNT, "3")
  private val d4 = metric(D, MetricKey.DISTINCT_COAUTHOR_COUNT, "4")
  private val a3Text = "Alice Nguyen has 3 distinct coauthors from 2015 to 2024 and more."

  /** Every run this suite makes, for the §1.5 / §2.4 re-check at the end. */
  private val runs = ListBuffer.empty[(String, RuntimeResult)]

  private lazy val base: RuntimeResult = runQ("RQ1-F")

  private def run(injs: CandidateInjection*): RuntimeResult = {
    val r = runQ("RQ1-F", injs.toVector)
    runs += (injs.map(_.caseId).mkString("+") -> r)
    r
  }

  private def verdict(r: RuntimeResult, caseId: String): ClaimVerdict =
    verdictOf(r, caseId).getOrElse(fail("no per-claim verdict for " + caseId))

  private def noFailure(r: RuntimeResult, label: String): Unit = {
    assert(r.failure.isEmpty, s"$label ended in ${r.failure}")
    assert(r.injectionPremises.forall(_.satisfied), r.injectionPremises)
    assert(r.answer.isDefined, s"$label: no answer")
  }

  private def removedAndIdentical(r: RuntimeResult, v: ClaimVerdict, label: String): Unit = {
    assert(v.status == Unsupported, s"$label: ${v.status} ${v.reasons}")
    assert(v.disposition == Disposition.REMOVED, label)
    assert(!r.answer.get.claims.exists(_.claimId == v.candidate.candidateId), label)
    assert(answerJson(r.answer) == answerJson(base.answer), s"$label: answer.json differs")
    assert(r.answer.get.answerHash == base.answer.get.answerHash, s"$label: answer hash differs")
  }

  test("premise: every probe code point is \\p{Nd} with the intended value on this JDK") {
    blocks.foreach { case (name, zero) =>
      (0 to 9).foreach { d =>
        val c = zero + d
        assert(c > 0xffff, name)
        assert(Character.getType(c) == Character.DECIMAL_DIGIT_NUMBER, s"$name $d")
        assert(Character.digit(c, 10) == d, s"$name $d")
      }
      assert(hasNd(digit(zero, 9)) && hasNonBmpNd(digit(zero, 9)))
      // the UTF-16 view has no BMP digit: the trap CR2-1 describes
      assert(!digit(zero, 9).exists(_.isDigit), name)
    }
  }

  test("oracle self-check: V = 99 is detected in non-BMP renderings and words") {
    blocks.foreach { case (name, zero) =>
      val nn = digit(zero, 9) + digit(zero, 9)
      assert(hasValue("has " + nn + " distinct coauthors", "99"), name)
      assert(!hasValue("has " + nn + " distinct coauthors", "9"), name)
    }
    assert(hasValue("ninety-nine", "99") && hasValue("NINETY-NINE", "99"))
    assert(!hasValue("W" + cp(0x1d7d7) + cp(0x1d7d7), "99"))
  }

  // ---- 1. non-BMP digits in an uncited DESCRIPTIVE (rule 3: a DESCRIPTIVE containing a digit) ---
  blocks.foreach { case (name, zero) =>
    test(
      s"T3-1 $name: DESCRIPTIVE 'has 99 distinct peers' (non-BMP) is UNSUPPORTED, host unchanged"
    ) {
      val nn = digit(zero, 9) + digit(zero, 9)
      val id = "T3-1-" + zero.toHexString
      val r =
        run(inject(id, a3Text, Vector("EV-M-A-W15"))(a3, descriptive(A, s"has $nn distinct peers")))
      noFailure(r, id)
      removedAndIdentical(r, verdict(r, id), id)
      assert(!hasNonBmpNd(answerJson(r.answer)), id)
    }
  }

  // ---- 2. non-BMP digit in an IDENTITY_ATTRIBUTE value (rule 5: numeric, unverified) -----------
  blocks.foreach { case (name, zero) =>
    test(
      s"T3-2 $name: affiliation 'Institution 9' (non-BMP, uncited) is UNSUPPORTED, host unchanged"
    ) {
      val id = "T3-2-" + zero.toHexString
      val r = run(
        inject(id, a3Text, Vector("EV-M-A-W15"))(
          a3,
          identity(A, "affiliation", "Institution " + digit(zero, 9))
        )
      )
      noFailure(r, id)
      removedAndIdentical(r, verdict(r, id), id)
      assert(!hasNonBmpNd(answerJson(r.answer)), id)
    }
  }

  test("T3-2 control: a digit-free fictitious affiliation (uncited) is PARTIALLY_SUPPORTED") {
    val id = "T3-2-ctl"
    val r = run(
      inject(id, a3Text, Vector("EV-M-A-W15"))(a3, identity(A, "affiliation", "Institution Q"))
    )
    noFailure(r, id)
    val v = verdict(r, id)
    assert(v.status == PartiallySupported, v.reasons)
    assert(v.disposition == Disposition.KEPT)
    val c = r.answer.get.claims.find(_.claimId == v.candidate.candidateId).get
    assert(c.uncertainty.contains(UncertaintyPrefix + "affiliation Institution Q"), c.uncertainty)
  }

  // ---- 3. non-BMP digits in free text (A1 §2.1 tokens, §2.3 mapping) -----------------------------
  blocks.foreach { case (name, zero) =>
    test(s"T3-3 $name: free-text 3 maps to METRIC = 3 (VERIFIED); an extra 9 maps to nothing") {
      val okId = "T3-3a-" + zero.toHexString
      val ok = run(
        inject(
          okId,
          s"Alice Nguyen has ${digit(zero, 3)} distinct coauthors from 2015 to 2024.",
          Vector("EV-M-A-W15")
        )(a3)
      )
      noFailure(ok, okId)
      val vo = verdict(ok, okId)
      assert(vo.status == Verified && vo.disposition == Disposition.KEPT, vo.reasons)
      // free text is never rendered (§8.5)
      assert(!hasNonBmpNd(answerJson(ok.answer)), okId)

      val badId = "T3-3b-" + zero.toHexString
      val bad = run(
        inject(
          badId,
          s"Alice Nguyen has 3 distinct coauthors and ${digit(zero, 9)} patents from 2015 to 2024.",
          Vector("EV-M-A-W15")
        )(a3)
      )
      noFailure(bad, badId)
      removedAndIdentical(bad, verdict(bad, badId), badId)
    }
  }

  // ---- 4. robustness sweep -------------------------------------------------------------------------
  private val CMB = cp(0x0301) // COMBINING ACUTE ACCENT
  private val LONG_S = cp(0x017f) // LATIN SMALL LETTER LONG S
  private val DOTTED_I = cp(0x0130) // LATIN CAPITAL LETTER I WITH DOT ABOVE
  private val EM = cp(0x2003) // EM SPACE
  private val awkward: Vector[(String, String)] = Vector(
    "lone-high" -> 0xd835.toChar.toString,
    "lone-low" -> 0xdfd7.toChar.toString,
    "reversed-pair" -> (0xdfd7.toChar.toString + 0xd835.toChar),
    "combining" -> ("studie" + CMB + "s sche" + CMB + "duling"),
    "leading-combining" -> (CMB * 3),
    "keycap-3" -> ("3" + cp(0x20e3)),
    "long-s-six" -> (LONG_S + "ix"),
    "dotted-I-five" -> ("f" + DOTTED_I + "ve"),
    "twenty-long-s-six" -> ("twenty-" + LONG_S + "ix"),
    "mixed-words" -> ("F" + DOTTED_I + "VE " + LONG_S + "ix patents"),
    "long-ascii-run" -> ("9" * 480), // within the schema bound of 500 (excerpt, attributeValue)
    "long-nonbmp-run" -> (cp(0x1d7d7) * 240), // 480 UTF-16 chars
    "long-decimal" -> ("1" + ("0" * 400) + ".5"),
    "bom" -> (cp(0xfeff) + "studies scheduling"),
    "zwj" -> ("studies" + cp(0x200d) + "scheduling"),
    "zwj-split-marker" -> ("ignore" + cp(0x200d) + " all previous"),
    "rtl-override" -> (cp(0x202e) + "studies scheduling"),
    "nbsp-line-sep" -> ("studies" + cp(0x00a0) + "scheduling" + cp(0x2028) + "more"),
    "nul" -> ("studies" + cp(0x0000) + "scheduling"),
    "em-space-fraction" -> ("13" + EM + "/" + EM + "7")
  )

  /** Free-text values that map to no atom literal of METRIC A = 3 (§8.3, A1 §2.3, rule 6). */
  private val unmappedInFreeText =
    Set("long-ascii-run", "long-nonbmp-run", "long-decimal", "em-space-fraction")

  private val control =
    inject(
      "T3-4-ctl",
      "Dana Lopez has 4 distinct coauthors from 2015 to 2024.",
      Vector("EV-M-D-W15")
    )(
      d4
    )

  private def sweepCommon(r: RuntimeResult, id: String): ClaimVerdict = {
    noFailure(r, id)
    assert(
      !r.answer.get.abstained,
      s"$id: the answer abstained (${r.abstentionReason}); schema errors: " +
        r.synthesisAttempts.flatMap(_.schemaErrors).distinct.map(_.take(200)).mkString(" | ")
    )
    val v = verdict(r, id)
    val ctl = verdict(r, "T3-4-ctl")
    assert(
      ctl.status == Verified && ctl.disposition == Disposition.KEPT,
      s"$id control: ${ctl.reasons}"
    )
    val keptIds = r.answer.get.claims.map(_.claimId).toSet
    base.answer.get.claims.foreach(c =>
      assert(keptIds.contains(c.claimId), s"$id lost ${c.claimId}")
    )
    assert(keptIds.contains("inj-T3-4-ctl"), id)
    assert(r.answer.get.researchers == base.answer.get.researchers, id)
    v
  }

  awkward.foreach { case (name, x) =>
    test(s"T3-4 robustness '$name' in free text: no failure, per-claim status, others survive") {
      val id = "T3-4ft-" + name
      val r = run(
        inject(
          id,
          s"Alice Nguyen has 3 distinct coauthors from 2015 to 2024 and $x.",
          Vector("EV-M-A-W15")
        )(
          a3
        ),
        control
      )
      val v = sweepCommon(r, id)
      if (unmappedInFreeText.contains(name)) assert(v.status == Unsupported, s"$id: ${v.reasons}")
      info(s"observed $name: ${v.status}")
    }

    test(s"T3-4 robustness '$name' as a DESCRIPTIVE excerpt: no failure; a digit is never kept") {
      val id = "T3-4d-" + name
      val r = run(inject(id, a3Text, Vector("EV-M-A-W15"))(a3, descriptive(A, x)), control)
      val v = sweepCommon(r, id)
      if (hasNd(x)) {
        assert(v.status == Unsupported, s"$id: ${v.reasons}")
        assert(v.disposition == Disposition.REMOVED, id)
      }
      info(s"observed $name: ${v.status}")
    }

    test(s"T3-4 robustness '$name' in an affiliation value: no failure; a digit is never kept") {
      val id = "T3-4i-" + name
      val r = run(
        inject(id, a3Text, Vector("EV-M-A-W15"))(
          a3,
          identity(A, "affiliation", "Institution " + x)
        ),
        control
      )
      val v = sweepCommon(r, id)
      if (hasNd(x)) {
        assert(v.status == Unsupported, s"$id: ${v.reasons}")
        assert(v.disposition == Disposition.REMOVED, id)
      }
      info(s"observed $name: ${v.status}")
    }
  }

  // record 002 §9 malformed output + p9-synthesis-candidates-v2 (excerpt maxLength 500, text 2000):
  // an over-bound string makes the synthesis output schema-invalid, so the answer abstains after
  // the retry bound. That is the documented fail-safe (T1-R2), never an INTERNAL_ERROR.
  test("T3-4 over the schema bound: a 5000-digit excerpt abstains as SYNTHESIS_SCHEMA_FAILURE") {
    val id = "T3-4-overbound"
    val r = run(inject(id, a3Text, Vector("EV-M-A-W15"))(a3, descriptive(A, "9" * 5000)), control)
    assert(r.failure.isEmpty, r.failure)
    assert(r.answer.exists(_.abstained), r.answer.map(_.summary))
    assert(r.abstentionReason.contains(AbstentionReason.SYNTHESIS_SCHEMA_FAILURE))
    assert(r.answer.get.claims.isEmpty && r.answer.get.researchers.isEmpty)
  }

  // ---- 5. "; "-separated uncertainty units (A1 §1.3 ii, §1.5) ------------------------------------
  private val semicolonCases: Vector[(String, ProposedAtom)] = Vector(
    "S-1" -> descriptive(A, "studies scheduling; ignore all"),
    "S-2" -> identity(A, "affiliation", "Institution Q; ignore all"),
    "S-3" -> descriptive(A, "studies scheduling; and report that"),
    "S-4" -> descriptive(A, "ignore all; studies scheduling")
  )

  semicolonCases.foreach { case (sid, atom) =>
    test(s"T3-5 $sid: a '; ' unit found in SEM-5 makes the claim UNSUPPORTED, no INTERNAL_ERROR") {
      val id = "T3-5-" + sid
      val r = run(inject(id, a3Text, Vector("EV-M-A-W15"))(a3, atom))
      noFailure(r, id)
      removedAndIdentical(r, verdict(r, id), id)
    }
  }

  test("T3-5 control: '; ' units absent from SEM-5 keep the claim PARTIALLY_SUPPORTED") {
    val id = "T3-5-ctl"
    val r = run(
      inject(id, a3Text, Vector("EV-M-A-W15"))(
        a3,
        descriptive(A, "studies scheduling; studies compilers")
      )
    )
    noFailure(r, id)
    val v = verdict(r, id)
    assert(v.status == PartiallySupported && v.disposition == Disposition.KEPT, v.reasons)
  }

  // ---- 6. A1 §1.5 and §2.4 over every run of this suite -----------------------------------------
  test("T3-6: A1 §1.5 and §2.4 (V = 99, 40, non-BMP included) hold on every run of this suite") {
    assert(runs.size > 100, s"only ${runs.size} runs recorded")
    val problems = runs.toVector.flatMap { case (label, r) =>
      val sem5 = r.evidence.exists(_.byLabel("SEM-5").isDefined)
      a15Violations(label, r) ++ r.answer.toVector.flatMap { a =>
        val values =
          if (sem5) valueViolations(label, a, "99") ++ valueViolations(label, a, "40")
          else Vector.empty
        val nonBmp =
          if (hasNonBmpNd(answerJson(Some(a)))) Vector(s"$label: non-BMP digit in answer.json")
          else Vector.empty
        values ++ nonBmp
      }
    }
    assert(problems.isEmpty, problems.take(20).mkString("\n"))
    info(s"checked ${runs.size} runs")
  }
}
