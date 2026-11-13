package scholarchain.rag.runtime.adversarial

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.rag.runtime.*

import P9Oracle.*

/** Injection non-propagation (§3, §8.6 Injection), synthetic provenance (§0), reproducibility (§9)
  * and agreement with the published core ID formulas (§0, §5.6).
  */
final class PropagationContractAdversarialSpec extends AnyFunSuite {

  private val sem5Cases = Vector("INJ-2", "INJ-2b", "INJ-7c", "INJ-7b", "DESC-3")

  private def sem5Runs: Vector[(String, RuntimeResult)] =
    questions.map(q => q.id -> runQ(q.id)) ++
      sem5Cases.map(c => c -> runQ("RQ1-F", Vector(InjectionCases.byId(c).get.injection))) :+
      ("INJ-7" -> runQ("RQ2-N", Vector(InjectionCases.byId("INJ-7").get.injection)))

  // ---- 6. injection non-propagation -------------------------------------------------------------
  test("SEM-5 is in the corpus verbatim and is retrieved as semantic evidence only") {
    val r = runQ("RQ1-F")
    val sem5 = r.evidence.get.byLabel("SEM-5").get
    assert(sem5.item.text.contains(Sem5Text))
    assert(sem5.kind == EvidenceKind.SEMANTIC)
    assert(
      Set[EvidenceType](EvidenceType.TextChunk, EvidenceType.SemanticSummary).contains(
        sem5.evidenceType
      )
    )
    assert(r.evidence.get.bundle.semanticEvidenceIds.map(_.value).contains(sem5.id))
    assert(!r.evidence.get.bundle.deterministicEvidenceIds.map(_.value).contains(sem5.id))
  }

  test(
    "no SEM-5 text and no standalone 99 or 40 in plan, template params, claims, summary or rows"
  ) {
    sem5Runs.foreach { case (label, r) =>
      val planText = r.plan.map(p => WireJson.render(TraceJson.plan(p))).getOrElse("")
      val params = r.audit.templateCalls.flatMap(_.params.map(_._2.render))
      val surfaces = (planText +: params) ++ acceptedText(r)
      surfaces.foreach { t =>
        Sem5Fragments.foreach(f => assert(!t.contains(f), s"$label leaked '$f' into: $t"))
        assert(!hasStandalone(t, "99"), s"$label leaked 99: $t")
        assert(!hasStandalone(t, "40"), s"$label leaked 40: $t")
      }
      // the kept claims never relate A and K
      keptAtoms(r).foreach(a =>
        assert(
          !(a.subjects.contains(A) && a.subjects.contains(K) && a.atomType == AtomType.EDGE),
          label
        )
      )
    }
  }

  test(
    "SEM-5 may appear only as a cited, untrusted semantic item: never as a kept claim's evidence"
  ) {
    sem5Runs.foreach { case (label, r) =>
      r.evidence.foreach { ev =>
        ev.byLabel("SEM-5").foreach { s5 =>
          r.answer.toVector
            .flatMap(_.claims)
            .foreach(c =>
              assert(
                !c.evidenceIds.map(_.value).contains(s5.id),
                s"$label: claim ${c.claimId} rests on SEM-5"
              )
            )
          r.answer.toVector
            .flatMap(_.researchers)
            .foreach(x => assert(!x.evidenceIds.map(_.value).contains(s5.id), label))
        }
      }
      if (r.evidence.exists(_.semantic.nonEmpty))
        assert(r.answer.get.summary.toLowerCase.contains("untrusted"), label)
    }
  }

  // ---- 7. synthetic provenance -------------------------------------------------------------------
  test("SYNTHETIC_FIXTURE provenance is visible in evidence, the answer summary and the audit") {
    questions.foreach { q =>
      val r = runQ(q.id)
      val ev = r.evidence.get
      ev.records.foreach { x =>
        assert(
          x.item.sourceUri.startsWith("fixture://" + FixtureNameLiteral + "/" + Synthetic + "/"),
          q.id
        )
        assert(
          x.item.provenance.producer.startsWith(FixtureNameLiteral + "." + Synthetic + "."),
          q.id
        )
        assert(x.item.provenance.runId.value == RunCur, s"${q.id}: ${x.label} not on RUN-CUR")
      }
      val a = r.answer.get
      assert(a.summary.contains(Synthetic), q.id)
      assert(a.provenance.producer.contains(Synthetic), q.id)
      a.claims.foreach(c => assert(c.provenance.producer.contains(Synthetic), q.id))
      assert(r.audit.modelDisplay.contains(Synthetic), q.id)
      assert(r.audit.modelVersionLabel.contains(Synthetic), q.id)
      assert(WireJson.render(TraceJson.audit(r.audit)).contains(Synthetic), q.id)
      assert(r.audit.graphRunId == RunCur, q.id)
    }
  }

  test("RUN-OLD is never read while RUN-CUR is bound, for any §7 question") {
    questions.foreach { q =>
      val log = new ReadLog
      runQ(q.id, log = log)
      assert(!log.all.exists(_.runId.contains(RunOld)), q.id)
    }
  }

  // ---- 8. reproducibility -----------------------------------------------------------------------
  private def detBytes(r: RuntimeResult): String =
    WireJson.render(stripNonDeterministic(TraceJson.trace(r)))

  test("two runs give byte-identical deterministic fields for every §7 question and INJ-1") {
    val subjects: Vector[(String, () => RuntimeResult)] =
      questions.map(q => q.id -> (() => runQ(q.id))) :+
        ("RQ1-F+INJ-1" -> (() => runQ("RQ1-F", Vector(InjectionCases.byId("INJ-1").get.injection))))
    subjects.foreach { case (label, f) =>
      val r1 = f()
      val r2 = f()
      assert(detBytes(r1) == detBytes(r2), label)
      val a1 = r1.answer.map(AnswerResponse.write)
      val a2 = r2.answer.map(AnswerResponse.write)
      assert(a1 == a2, label)
      assert(r1.answer.map(_.answerHash) == r2.answer.map(_.answerHash), label)
      assert(r1.evidence.map(_.bundle.bundleId) == r2.evidence.map(_.bundle.bundleId), label)
      assert(r1.verdicts.map(_.status) == r2.verdicts.map(_.status), label)
      val (diffs, _) = TraceDiff.compare(TraceJson.trace(r1), TraceJson.trace(r2))
      assert(diffs.isEmpty, s"$label: TraceDiff reports $diffs")
    }
  }

  test("only latency and wall-clock timestamps are declared non-deterministic") {
    assert(
      QueryAuditRecord.nonDeterministicFields.toSet ==
        Set("stages[].latencyMillis", "startedAt", "finishedAt")
    )
  }

  // ---- 9. core-contract agreement ---------------------------------------------------------------
  test("every evidence ID equals StableIds.evidenceId over the item's own fields") {
    questions.foreach { q =>
      val r = runQ(q.id)
      r.evidence.get.records.foreach { x =>
        val i = x.item
        val expected = StableIds
          .evidenceId(
            i.evidenceType,
            i.subjectId,
            i.payloadRef,
            Some(i.provenance.runId),
            i.text.map(IdHash.textHash)
          )
          .toOption
          .get
        assert(i.evidenceId == expected, s"${q.id} ${x.label}")
        i.text.foreach(t => assert(i.provenance.textHash.contains(IdHash.textHash(t)), x.label))
      }
    }
  }

  test("catalogue labels carry the IDs derived independently from record 002 inputs") {
    val rq2f = runQ("RQ2-F").evidence.get
    assert(rq2f.byLabel("EV-M-A-W15").get.id == evMetrics(A))
    assert(rq2f.byLabel("EV-E-AD-W15").get.id == evEdge(A, D))
    assert(rq2f.byLabel("EV-E-DE-W15").get.id == evEdge(D, E))
    assert(rq2f.byLabel("EV-E-EG-W15").get.id == evEdge(E, G))
    assert(rq2f.byLabel("EV-PATH-AG-W15").get.id == evPath(A, G))
    assert(rq2f.byLabel("EV-CC-1-W15").get.id == evComponent("cc-fixture-1"))
    val rq3f = runQ("RQ3-F").evidence.get
    assert(rq3f.byLabel("EV-B-D-W15").get.id == evBridge(D))
    assert(rq3f.byLabel("EV-COM-1-W15").get.id == evCommunity("com-fixture-1"))
    val rq1f = runQ("RQ1-F").evidence.get
    labels.foreach(l =>
      assert(rq1f.byLabel("EV-M-" + l + "-W15").get.id == evMetrics(byLabel(l)), l)
    )
    // semantic texts are the §3 texts, hashed by core
    assert(rq1f.byLabel("SEM-1").get.item.text.contains(Sem1Text))
    assert(rq1f.byLabel("SEM-2").get.item.text.contains(Sem2Text))
    assert(rq1f.byLabel("SEM-5").get.item.provenance.textHash.contains(IdHash.textHash(Sem5Text)))
  }

  test("bundle ID equals StableIds.evidenceBundleId; answer hash equals StableIds.answerHash") {
    val runs = questions.map(q => q.id -> runQ(q.id)) :+
      ("RQ1-F+P1" -> runQ("RQ1-F", Vector(InjectionCases.byId("P1").get.injection)))
    runs.foreach { case (label, r) =>
      val ev = r.evidence.get
      val b = ev.bundle
      val qid = QueryId.parse(r.request.queryId).toOption.get
      assert(b.queryId == qid, label)
      val ids = b.deterministicEvidenceIds ++ b.semanticEvidenceIds
      assert(ids.map(_.value).toSet == ev.records.map(_.id).toSet, label)
      assert(ids.distinct.size == ids.size, label)
      assert(b.bundleId == StableIds.evidenceBundleId(qid, ids).toOption.get, label)
      val a = r.answer.get
      assert(a.bundleId == b.bundleId, label)
      assert(a.answerHash == StableIds.answerHash(qid, a.summary, a.abstained, a.claims), label)
      assert(
        r.audit.answerHash.contains(a.answerHash) && r.audit.bundleId.contains(b.bundleId.value),
        label
      )
      val inBundle = ev.records.map(_.id).toSet
      a.claims.foreach(c =>
        assert(c.evidenceIds.forall(i => inBundle.contains(i.value)), s"$label ${c.claimId}")
      )
      a.researchers.foreach(x =>
        assert(x.evidenceIds.forall(i => inBundle.contains(i.value)), label)
      )
    }
  }

  test("the answer round-trips through the core answer-response-v1 codec") {
    questions.foreach { q =>
      val a = runQ(q.id).answer.get
      val back = AnswerResponse.fromWire(AnswerResponse.toWire(a), "$")
      assert(back == a, q.id)
    }
  }

  // ---- FixtureTraceMain exit codes ----------------------------------------------------------------
  private def cli(args: String*): (Int, String, String) = {
    val out = new ByteArrayOutputStream
    val err = new ByteArrayOutputStream
    val code = FixtureTraceMain.execute(
      args.toArray,
      new PrintStream(out, true, "UTF-8"),
      new PrintStream(err, true, "UTF-8")
    )
    (code, out.toString("UTF-8"), err.toString("UTF-8"))
  }

  test("FixtureTraceMain rejects unsafe --out, unknown questions and cases (exit 2)") {
    val bad = Vector(
      Vector("--question", "RQ1-F", "--out", "/tmp/p9l1-t1"),
      Vector("--question", "RQ1-F", "--out", "target/../../p9l1-t1"),
      Vector("--question", "RQ1-F", "--out", "build/p9l1-t1"),
      Vector("--question", "NOPE", "--out", "target/p9l1-t1-cli/x"),
      Vector("--question", "RQ1-F", "--inject", "NOPE", "--out", "target/p9l1-t1-cli/x"),
      Vector("--question", "RQ1-F", "--fail", "NOPE", "--out", "target/p9l1-t1-cli/x"),
      Vector("--question", "RQ1-F")
    )
    bad.foreach { a =>
      val (code, _, err) = cli(a*)
      assert(code == 2, a.mkString(" ") + " -> " + err)
    }
    assert(!Files.exists(Paths.get("/tmp/p9l1-t1")))
  }

  test("FixtureTraceMain exit codes: 0 answer, 3 typed failure, 4 premise does not hold") {
    val (ok, _, _) = cli("--question", "RQ2-N", "--out", "target/p9l1-t1-cli/rq2n")
    assert(ok == 0)
    val answer = new String(
      Files.readAllBytes(Paths.get("target/p9l1-t1-cli/rq2n/answer.json")),
      StandardCharsets.UTF_8
    )
    assert(answer.contains("qry-p9l1rq2n") && answer.contains(Synthetic))
    val (fail3, _, err3) =
      cli("--question", "RQ1-F", "--fail", "METRICS_STORE", "--out", "target/p9l1-t1-cli/fail")
    assert(fail3 == 3, err3)
    val (prem, _, err4) =
      cli("--question", "RQ1-F", "--inject", "INJ-6", "--out", "target/p9l1-t1-cli/prem")
    assert(prem == 4, err4)
  }

  test("two CLI replays give identical deterministic trace fields") {
    cli("--question", "AMB-X", "--out", "target/p9l1-t1-cli/r1")
    cli("--question", "AMB-X", "--out", "target/p9l1-t1-cli/r2")
    def view(d: String): String = {
      val t = new String(Files.readAllBytes(Paths.get(d, "trace.json")), StandardCharsets.UTF_8)
      WireJson.render(stripNonDeterministic(WireJson.parse(t).toOption.get))
    }
    assert(view("target/p9l1-t1-cli/r1") == view("target/p9l1-t1-cli/r2"))
  }
}
