package scholarchain.rag.runtime.adversarial

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.rag.runtime.*

import A1Oracle.*
import P9Oracle.*

/** A1 §3 (default vectorLimit 30), A1 §6 (B-G at maxPathDepth 2, restating record 002 §5.5) and the
  * T1-R1 WALL ranking abstention. Expectations come from A1 rev 3 and record 002 rev 7 only.
  */
final class A1PlanPathAdversarialSpec extends AnyFunSuite {

  private def runReq(req: PlanRequest, qid: Option[String] = None): RuntimeResult =
    pipeline().run(req, Vector.empty, qid)

  private val semanticTemplates =
    Set(PlanTemplates.SemanticResearcherProfile, PlanTemplates.SemanticCommunitySummary)

  // ---- A1 §3 ---------------------------------------------------------------------------------
  test(
    "A1 §3: every §7 plan has the default vectorLimit 30; semantic template calls carry bound 30"
  ) {
    var semanticCalls = 0
    questions.foreach { q =>
      val r = runQ(q.id)
      assert(r.plan.get.vectorLimit == 30, q.id)
      r.audit.templateCalls.filter(c => semanticTemplates.contains(c.templateId)).foreach { c =>
        semanticCalls += 1
        val bounds = c.params.map(_._2).collect { case TemplateParam.Bound(v) => v }
        assert(bounds.contains(30), s"${q.id} ${c.templateId}: $bounds")
        assert(!bounds.contains(10), s"${q.id} ${c.templateId}: $bounds")
      }
      r.semantic.foreach(s => assert(s.items.size <= 7, q.id))
    }
    assert(semanticCalls > 0, "no semantic template call observed")
    assert(
      runQ("RQ1-F").audit.templateCalls.exists(c => semanticTemplates.contains(c.templateId)),
      "RQ1-F plans semantic retrieval (it retrieves SEM-5)"
    )
  }

  test("A1 §3: bundles, answer.json and answer hashes are the same at vectorLimit 30 and 10") {
    questions.foreach { q =>
      val d = runQ(q.id)
      val ten = runReq(request(q.id).copy(vectorLimit = Some(10)), Some(q.id))
      assert(ten.plan.get.vectorLimit == 10, q.id)
      assert(d.evidence.map(_.bundle.bundleId) == ten.evidence.map(_.bundle.bundleId), q.id)
      assert(
        d.evidence.map(_.semantic.map(_.id)) == ten.evidence.map(_.semantic.map(_.id)),
        q.id
      )
      assert(answerJson(d.answer) == answerJson(ten.answer), q.id)
      assert(d.answer.map(_.answerHash) == ten.answer.map(_.answerHash), q.id)
    }
  }

  // ---- A1 §6 / record 002 §5.5: B-G ----------------------------------------------------------
  private val bgText =
    "How connected are Bao Tran and Goran Petrov through their coauthors from 2015 to 2024?"

  private def bg(depth: Option[Int]): RuntimeResult =
    runReq(PlanRequest("qry-p9l1bgd" + depth.getOrElse(6), bgText, maxPathDepth = depth))

  test("record 002 §5.5 control: B-G at the default depth 6 is the FOUND path B-D-E-G, d = 3") {
    val r = bg(None)
    assert(r.failure.isEmpty, r.failure)
    assert(r.plan.get.maxPathDepth == 6)
    val p = keptAtoms(r).find(a => a.atomType == AtomType.DISTANCE_PATH && a.hops.isDefined)
    assert(p.exists(_.hops.get == Vector(B, D, E, G)), p)
    assert(p.exists(_.hopCount.contains(3)), p)
  }

  test("A1 §6: B-G at maxPathDepth 2 is NO_PATH_WITHIN_DEPTH, verified, never 'unconnected'") {
    val r = bg(Some(2))
    assert(r.failure.isEmpty, r.failure)
    assert(r.plan.get.maxPathDepth == 2 && r.plan.get.window == W15)
    val ev = r.evidence.get
    // EV-PATH-BG-W15 at depth 2: the core-formula ID with maxPathDepth=2, not the depth-6 one
    val pathId = evPath(B, G, 2)
    assert(ev.contains(pathId), ev.records.map(_.label))
    assert(!ev.contains(evPath(B, G, 6)))
    val rec = ev.byId(pathId)
    assert(rec.evidenceType == EvidenceType.GraphPath)
    assert(rec.item.provenance.runId.value == RunCur)
    rec.payload match {
      case EvidencePayload.Path(view) =>
        assert(view.outcome == PathOutcome.NO_PATH_WITHIN_DEPTH, view)
        assert(view.maxPathDepth == 2, view)
        assert(view.shortestPathCount == 0, view)
        assert(view.hopEdges.isEmpty, s"no hops: $view")
      case other => fail(s"EV-PATH-BG-W15 payload: $other")
    }
    // a VERIFIED kept claim cites it and states the bounded no-path
    val a = r.answer.get
    assert(!a.abstained)
    val claim = a.claims.find(_.evidenceIds.map(_.value).contains(pathId))
    assert(claim.exists(_.verificationStatus == VerificationStatus.Verified), a.claims)
    assert(
      keptAtoms(r).exists(x =>
        x.atomType == AtomType.DISTANCE_PATH &&
          x.pathOutcome.contains(PathOutcome.NO_PATH_WITHIN_DEPTH) && x.maxPathDepth.contains(2)
      ),
      keptAtoms(r)
    )
    val c = claim.get.text.toLowerCase
    assert(c.contains("path") && "depth\\D{0,12}2".r.findFirstIn(c).isDefined, claim.get.text)
    // the answer says this does not mean they are unconnected
    val all = answerStrings(a).mkString(" \n ").toLowerCase
    assert(all.contains("does not mean"), a.summary)
    // no FOUND path, hop count or "different components"
    assert(
      !keptAtoms(r).exists(x =>
        x.atomType == AtomType.DISTANCE_PATH &&
          (x.hops.isDefined || x.hopCount.isDefined ||
            x.pathOutcome.exists(_ != PathOutcome.NO_PATH_WITHIN_DEPTH))
      ),
      keptAtoms(r)
    )
    assert(!all.contains("different components"), all)
    assert("\\b3 hops?\\b".r.findFirstIn(all).isEmpty, all)
    assert(!all.contains("hop count"), all)
    // if component membership is stated, B and G are both in CC1 (EV-CC-1-W15)
    keptAtoms(r)
      .filter(x =>
        x.atomType == AtomType.COMPONENT_COMMUNITY &&
          x.members.exists(m => m.contains(B) || m.contains(G))
      )
      .foreach { x =>
        assert(x.scopeId.contains("cc-fixture-1"), x)
        assert(x.members.forall(m => m.contains(B) && m.contains(G)), x)
      }
  }

  // ---- T1-R1 ---------------------------------------------------------------------------------
  test(
    "T1-R1: a WALL (2012-2024) ranking abstains as POPULATION_UNAVAILABLE, not 'no metric records'"
  ) {
    val r = runReq(request("RQ1-V").copy(yearFrom = Some(2012), yearTo = Some(2024)), Some("RQ1-V"))
    assert(r.failure.isEmpty, r.failure)
    assert(r.plan.get.window == WALL)
    val a = r.answer.get
    assert(a.abstained, a.summary)
    assert(r.abstentionReason.contains(AbstentionReason.POPULATION_UNAVAILABLE), r.abstentionReason)
    assert(a.claims.isEmpty && a.researchers.isEmpty)
    assert(!a.summary.toLowerCase.contains("no metric records"), a.summary)
  }
}
