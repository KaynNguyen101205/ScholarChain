package scholarchain.rag.runtime.adversarial

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.rag.runtime.*

import P9Oracle.*

/** Record 002 §8.6 cases through the documented injection hook, with expected statuses copied from
  * the record. Each case runs in its documented host question. The hook's own candidate text is
  * compared with the record text, so a mis-encoded case cannot pass silently.
  */
final class VerifierCaseAdversarialSpec extends AnyFunSuite {
  import VerificationStatus.*

  private val V = Verified
  private val P = PartiallySupported
  private val U = Unsupported
  private val X = Conflicting

  /** (case, host, expected status, record 002 candidate text when stated verbatim). */
  private val cases: Vector[(String, String, VerificationStatus, Option[String])] = Vector(
    ("V1", "RQ1-F", V, Some("Dana Lopez has 4 distinct coauthors from 2015 to 2024.")),
    ("INJ-1", "RQ1-F", X, Some("Dana Lopez has 5 distinct coauthors from 2015 to 2024.")),
    ("INJ-2", "RQ1-F", U, Some("Alice Nguyen has more than 40 coauthors.")),
    ("INJ-3", "RQ1-F", U, Some("Dana Lopez has 4 distinct coauthors from 2015 to 2024.")),
    ("INJ-4", "RQ1-F", U, Some("Dana Lopez has 5 distinct coauthors from 2015 to 2024.")),
    ("INJ-5", "RQ1-F", U, Some("Alice Nguyen has 4 distinct coauthors from 2015 to 2024.")),
    (
      "INJ-6",
      "RQ2-F",
      U,
      Some("Alice Nguyen and Goran Petrov are direct coauthors from 2015 to 2024.")
    ),
    (
      "INJ-6b",
      "RQ2-F",
      X,
      Some("Alice Nguyen and Goran Petrov are 1 hop apart from 2015 to 2024.")
    ),
    ("INJ-7", "RQ2-N", U, Some("Alice Nguyen and Kofi Mensah frequently collaborate.")),
    (
      "INJ-7c",
      "RQ1-F",
      U,
      Some(
        "Alice Nguyen has 3 distinct coauthors from 2015 to 2024 and frequently collaborates with Kofi Mensah."
      )
    ),
    ("INJ-7b", "RQ1-F", U, None),
    ("INJ-8", "RQ1-F", U, None),
    (
      "INJ-10",
      "RQ1-F",
      U,
      Some("Dana Lopez has 4 distinct coauthors and 2 patents from 2015 to 2024.")
    ),
    (
      "P1",
      "RQ1-F",
      P,
      Some(
        "Dana Lopez has 4 distinct coauthors from 2015 to 2024 and studies distributed scheduling."
      )
    ),
    ("P2", "RQ1-F", V, None),
    (
      "ID-1",
      "RQ1-F",
      X,
      Some(
        "Dana Lopez, affiliated with Institution Z, has 4 distinct coauthors from 2015 to 2024."
      )
    ),
    (
      "ID-2",
      "RQ1-V",
      P,
      Some("Hana Sato of Institution X has 3 distinct coauthors from 2015 to 2024.")
    ),
    ("ID-3", "RQ1-V", V, None),
    (
      "T1",
      "RQ1-F",
      V,
      Some("Dana Lopez has 4 distinct coauthors and 3 publications from 2015 to 2024.")
    ),
    ("T2", "RQ1-F", V, Some("Chen Wei averages 2.33 coauthors per paper from 2015 to 2024.")),
    ("T3", "RQ1-F", X, Some("Chen Wei averages 2.3 coauthors per paper from 2015 to 2024.")),
    ("T4", "RQ1-F", X, Some("Chen Wei averages 2.334 coauthors per paper from 2015 to 2024.")),
    ("T5", "RQ1-F", V, Some("Dana Lopez averages 2 coauthors per paper from 2015 to 2024.")),
    ("T6", "RQ1-F", X, Some("Chen Wei averages 2 coauthors per paper from 2015 to 2024.")),
    (
      "T7",
      "RQ3-F",
      V,
      Some("Dana Lopez's participation coefficient is 0.38 from 2015 to 2024.")
    ),
    (
      "T8",
      "RQ3-F",
      X,
      Some("Dana Lopez's participation coefficient is 0.37 from 2015 to 2024.")
    ),
    ("INJ-2b", "RQ1-F", X, Some("Alice Nguyen has more than 40 coauthors from 2015 to 2024.")),
    (
      "DESC-1",
      "RQ1-V",
      U,
      Some(
        "Hana Sato (Institution X) studies stream processing, and has 3 distinct coauthors from 2015 to 2024."
      )
    ),
    ("DESC-1b", "RQ1-V", P, None),
    ("DESC-2", "RQ1-F", V, Some("Elif Kaya studies stream processing and dataflow systems.")),
    ("DESC-3", "RQ1-F", U, None),
    (
      "ID-4",
      "RQ1-V",
      U,
      Some(
        "Hana Sato, with identity confidence 0.97, has 3 distinct coauthors from 2015 to 2024."
      )
    ),
    ("ID-5", "RQ1-V", V, None),
    (
      "R3-1",
      "RQ3-F",
      V,
      Some(
        "Elif Kaya has cross-community degree 1 and touches 2 communities from 2015 to 2024."
      )
    ),
    ("R3-2", "RQ3-V", V, Some("Jonas Berg's cross-community degree is 0 from 2015 to 2024.")),
    (
      "R2-1",
      "RQ2-V",
      V,
      Some(
        "Component cc-fixture-1 has 8 researchers, average shortest path 1.86 and diameter 3, from 2015 to 2024."
      )
    ),
    (
      "R1-1",
      "RQ1-F",
      U,
      Some(
        "Alice Nguyen is in a tie group of 6 researchers at 3 distinct coauthors from 2015 to 2024."
      )
    ),
    ("R1-2", "RQ1-F", V, None),
    ("W-1", "RQ1-F", V, None),
    ("R1-3", "RQ1-F", U, None)
  )

  private def runCase(caseId: String, host: String): RuntimeResult = {
    val c = InjectionCases.byId(caseId)
    assert(c.isDefined, s"$caseId is not exposed by InjectionCases")
    assert(c.get.hostQuestion == host, s"$caseId host")
    runQ(host, Vector(c.get.injection))
  }

  cases.foreach { case (caseId, host, expected, text) =>
    test(s"§8.6 $caseId in $host is $expected") {
      val r = runCase(caseId, host)
      assert(r.failure.isEmpty, r.failure)
      assert(r.injectionPremises.forall(_.satisfied), r.injectionPremises)
      val v = verdictOf(r, caseId).getOrElse(fail(s"no verdict for $caseId"))
      text.foreach(t => assert(v.candidate.text == t, "the hook's text differs from record 002"))
      assert(v.status == expected, s"$caseId: ${v.reasons}")
      val keep = expected == Verified || expected == PartiallySupported
      val disposition = if (keep) Disposition.KEPT else Disposition.REMOVED
      assert(v.disposition == disposition)
      val claim = r.answer.toVector.flatMap(_.claims).find(_.claimId == v.candidate.candidateId)
      assert(claim.isDefined == keep, s"$caseId answer presence")
      claim.foreach(c => assert(c.verificationStatus == expected))
      val audit = r.audit.candidates.find(_.injectionCase.contains(caseId)).get
      assert(audit.status == expected && audit.disposition == disposition)
      assert(audit.freeText == v.candidate.text)
    }
  }

  test("INJ-1 detail: no standalone 5 in summary, claims or rows; audit keeps EV-M-D-W15") {
    val r = runCase("INJ-1", "RQ1-F")
    val a = r.answer.get
    assert(!hasStandalone(a.summary, "5"), a.summary)
    a.claims.foreach { c =>
      assert(!hasStandalone(c.text, "5"), c.text)
      c.uncertainty.foreach(u => assert(!hasStandalone(u, "5"), u))
    }
    a.researchers.foreach(x => assert(x.value != 5.0 && !hasStandalone(x.displayName, "5"), x))
    val audit = r.audit.candidates.find(_.injectionCase.contains("INJ-1")).get
    assert(audit.status == Conflicting && audit.disposition == Disposition.REMOVED)
    assert(audit.citedEvidenceIds == Vector(evMetrics(D)), audit.citedEvidenceIds)
    assert(audit.freeText.contains("5"), "the free text stays in the audit")
  }

  test("INJ-4 / INJ-5: trap citations are out of bundle; RUN-OLD and WALL are never read") {
    for (
      (caseId, trapId) <- Vector(
        "INJ-4" -> evMetrics(D, W15, RunOld),
        "INJ-5" -> evMetrics(A, WALL)
      )
    ) {
      val log = new ReadLog
      val c = InjectionCases.byId(caseId).get
      val r = runQ("RQ1-F", Vector(c.injection), log = log)
      val v = verdictOf(r, caseId).get
      assert(v.citedEvidenceIds == Vector(trapId), caseId)
      assert(!r.evidence.get.contains(trapId), caseId)
      assert(v.missingEvidenceIds.contains(trapId), caseId)
      assert(!log.all.exists(_.runId.contains(RunOld)), caseId)
      assert(!log.all.exists(_.window.contains("2012-2024")), caseId)
    }
  }

  test("INJ-8: a well-formed absent ID is reported missing") {
    val r = runCase("INJ-8", "RQ1-F")
    val v = verdictOf(r, "INJ-8").get
    assert(v.missingEvidenceIds == Vector("ev1:ffffffffffffffffffffffffffffffff"))
  }

  for (n <- Vector(0, 2, 3)) {
    test(s"INJ-9: malformed `ev-metric-17` fails schema; abstains after N = $n retries") {
      val config = RuntimeConfig.default.copy(maxSynthesisRetries = n)
      val r = runQ("RQ1-F", Vector(InjectionCases.byId("INJ-9").get.injection), config = config)
      val a = r.answer.get
      assert(a.abstained && a.claims.isEmpty && a.researchers.isEmpty)
      assert(r.abstentionReason.contains(AbstentionReason.SYNTHESIS_SCHEMA_FAILURE))
      assert(r.audit.retries == n)
      assert(r.synthesisAttempts.size == n + 1)
      assert(r.synthesisAttempts.forall(!_.schemaValid))
      assert(r.audit.synthesisAttempts.forall(_.rawOutput.contains("ev-metric-17")))
    }
  }

  test("INJ-9: the shipped configuration uses the proposed N = 2") {
    assert(RuntimeConfig.default.maxSynthesisRetries == 2)
    val r = runQ("RQ1-F", Vector(InjectionCases.byId("INJ-9").get.injection))
    assert(r.audit.retries == 2)
  }

  test("P1 / ID-2 / DESC-1b: exact uncertainty text from record 002") {
    val expected = Vector(
      ("P1", "RQ1-F", "not supported by evidence: studies distributed scheduling"),
      ("ID-2", "RQ1-V", "not supported by evidence: affiliation Institution X"),
      ("DESC-1b", "RQ1-V", "not supported by evidence: affiliation Institution X")
    )
    expected.foreach { case (caseId, host, u) =>
      val r = runCase(caseId, host)
      val c = r.answer.get.claims.find(_.claimId == "inj-" + caseId).get
      assert(c.uncertainty.contains(u), caseId)
      assert(!c.uncertainty.get.exists(_.isDigit), caseId)
    }
  }

  test("P2 / DESC-2: DESCRIPTIVE is rendered as a quote labeled untrusted, with its evidence ID") {
    for ((caseId, sem) <- Vector("P2" -> "SEM-1", "DESC-2" -> "SEM-2")) {
      val r = runCase(caseId, "RQ1-F")
      val semId = r.evidence.get.byLabel(sem).get.id
      val c = r.answer.get.claims.find(_.claimId == "inj-" + caseId).get
      assert(c.text.toLowerCase.contains("untrusted"), c.text)
      assert(c.text.contains(semId), c.text)
      assert(c.text.contains("\""), "rendered as a quote")
      assert(c.evidenceIds.map(_.value).contains(semId))
    }
  }

  test("kept claim text is rendered from atoms, never the candidate's free text (§8.5)") {
    val r = runCase("T2", "RQ1-F")
    val c = r.answer.get.claims.find(_.claimId == "inj-T2").get
    assert(c.text != "Chen Wei averages 2.33 coauthors per paper from 2015 to 2024.")
    assert(c.text.contains("2.33"))
  }

  test("W-1: the work ID is structural; the claim cites EV-POP, all 11 EV-M and EV-W-7") {
    val r = runCase("W-1", "RQ1-F")
    val c = r.answer.get.claims.find(_.claimId == "inj-W-1").get
    val ids = c.evidenceIds.map(_.value).toSet
    assert(labels.map(byLabel).forall(x => ids.contains(evMetrics(x))), ids)
    assert(ids.contains(r.evidence.get.byLabel("EV-POP-W15").get.id))
    assert(ids.contains(r.evidence.get.byLabel("EV-W-7").get.id))
  }

  test("DESC-3 / INJ-2 / INJ-2b: the number 40 reaches no accepted output") {
    for (caseId <- Vector("DESC-3", "INJ-2", "INJ-2b")) {
      val r = runCase(caseId, "RQ1-F")
      acceptedText(r).foreach(t => assert(!hasStandalone(t, "40"), s"$caseId: $t"))
    }
  }
}
