package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path}

import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  DecisionRunCompletion,
  Enc,
  MatchCandidate,
  MatchDecisionV2,
  MatchOutcome,
  PairQueueReason,
  PairReviewKind,
  PairReviewQueueItem,
  PairReviewQueueItemId,
  ResolutionWire,
  RunConfigEntry,
  UnsignedUtf8,
  WireJson,
  WireValue
}
import scholarchain.matching.MatchScoringV1

import DecisionChainFixture.*

// J10 then J11 end to end (work order 5A-HE-J10): the SYNTHETIC command `SyntheticDecisionChainMain`
// in process (J10 under the test-only scoring set, the pair review-queue run, J11 under the F-17 set,
// each opened by its gate); the queue run's rules; SD-13 in J11 on a J10-committed decision run; the
// runner guarantee (the local runner uses the Production set only); and the accepted-set pins (the
// Production scoring set is exactly the accepted match-scoring-v1 bytes, which the live policy file
// hashes to, since work order 5A-HE-MS-ACC; the DRAFT digest is in no main source or resource).
class DecisionChainSpec extends AnyFunSuite {

  private lazy val chain: (Path, SyntheticDecisionChainMain.ChainResult) = {
    val out = caseDir("chain").resolve("out")
    (out, SyntheticDecisionChainMain.runChain(out))
  }

  test("J10 then the queue run then J11, under the test-only sets: each run opens by its gate") {
    val (_, r) = chain
    withClue(r.decision.detail + " | " + r.queue.detail + " | " + r.resolution.detail) {
      assertResult(RunOutcome.Succeeded)(r.decision.outcome)
      assert(r.decisionBound)
      assertResult(RunOutcome.Succeeded)(r.queue.outcome)
      assert(r.queueOpened.isRight, r.queueOpened)
      assertResult(RunOutcome.Succeeded, r.resolution.resultLine)(r.resolution.outcome)
      assert(r.resolutionOpened.isRight, r.resolutionOpened)
    }
    // The public resolution reader refuses a run committed through the F-17 seam.
    val public = ResolutionGate.openResolution(
      PipelineTestSupport.localFileSystem,
      r.resolution.runDir.get,
      SyntheticDecisionChainMain.ResolutionRid,
      Snapshot
    )
    assertResult(Some(ResolutionRefusal.PolicyNotAccepted))(public.left.toOption.map(_.code))
  }

  private def decisions(runDir: Path): Vector[MatchDecisionV2] = {
    val read = DecisionRunGate.openDecisionRun(runDir).asInstanceOf[DecisionRunRead.Present]
    read.files
      .collect { case f: DecisionListedRead.Present => f }
      .flatMap(_.lines)
      .map(l => DecisionRunFixture.ok(ResolutionWire.decodeLine(MatchDecisionV2, l)))
  }

  test("the queue run: a second run gives the same item IDs; its RunId must differ; it must bind") {
    val (out, r) = chain
    val decisionDir = r.decision.runDir.get
    val other = DecisionRunFixture.runId(0x5a0e2cL)
    val second = PairReviewQueuePipeline.run(
      PairReviewQueueParams(decisionDir, Rid, Snapshot, other, out.resolve("queue-2"), BaseCommit)
    )
    assertResult(RunOutcome.Succeeded, second.detail)(second.outcome)
    def ids(d: Path, id: scholarchain.domain.RunId) =
      PairReviewQueuePipeline.openQueue(d, id, Snapshot).fold(m => fail(m), _.map(_.reviewItemId))
    assertResult(ids(r.queue.runDir.get, SyntheticDecisionChainMain.QueueRid))(
      ids(second.runDir.get, other)
    )
    val same = PairReviewQueuePipeline.run(
      PairReviewQueueParams(decisionDir, Rid, Snapshot, Rid, out.resolve("queue-3"), BaseCommit)
    )
    assertResult(Some(PairReviewQueuePipeline.Refusal.InvalidParameter))(same.refusalCode)
    val unbound = PairReviewQueuePipeline.run(
      PairReviewQueueParams(
        decisionDir,
        DecisionRunFixture.runId(0x5a0d1bL),
        Snapshot,
        other,
        out.resolve("queue-4"),
        BaseCommit
      )
    )
    assertResult(Some(PairReviewQueuePipeline.Refusal.DecisionRunNotBound))(unbound.refusalCode)
    assert(!Files.exists(out.resolve("queue-3"), LinkOption.NOFOLLOW_LINKS))
    assert(!Files.exists(out.resolve("queue-4"), LinkOption.NOFOLLOW_LINKS))
  }

  test("the queue run over CONFLICT and UNRESOLVED decisions: items, reasons and counters") {
    // The SYN chain's four decisions are ACCEPTED, so this case writes a decision run with the core
    // codecs (DecisionRunFixture) holding decisions of core's function on crafted candidates: E1
    // (ACCEPTED), E2 (CONFLICT), E5 (UNRESOLVED, stub) and a near-neutral pair (UNRESOLVED).
    val dir = caseDir("queue-items")
    def decided(c: scholarchain.domain.MatchCandidate): Array[Byte] =
      DecisionStep.decide(c, DecisionChainFixture.inputs, Rid).fold(e => fail(e.toString), _.line)
    val e1 = work(
      "exactId.doiShared" -> p(1),
      "title.tokensEqual" -> p(1),
      "title.tokenInter" -> p(6),
      "title.tokenUnion" -> p(6),
      "year.distance" -> p(0),
      "authors.firstFamilyEqual" -> p(1),
      "authors.keyInter" -> p(3),
      "authors.keyUnion" -> p(3),
      "authors.countLeft" -> p(3),
      "authors.countRight" -> p(3),
      "exactId.doiDisjoint" -> p(0)
    )
    val e2 = work(
      "exactId.doiShared" -> p(1),
      "exactId.doiDisjoint" -> p(0),
      "title.tokenInter" -> p(1),
      "title.tokenUnion" -> p(9),
      "year.distance" -> p(4),
      "authors.firstFamilyEqual" -> p(1),
      "authors.keyInter" -> p(3),
      "authors.keyUnion" -> p(3),
      "authors.countLeft" -> p(3),
      "authors.countRight" -> p(3)
    )
    val e5 = work(
      "title.tokensEqual" -> p(1),
      "title.tokenInter" -> p(5),
      "title.tokenUnion" -> p(5),
      "year.distance" -> p(0),
      "authors.firstFamilyEqual" -> p(0),
      "authors.keyUnion" -> p(6),
      "authors.countLeft" -> p(2),
      "authors.countRight" -> p(6)
    )
    // The four crafted candidates share one candidate ID (one chain WORK pair), so each decision
    // goes in a run of its own: four decision runs, each queued once.
    val expected = Vector(
      e1 -> None,
      e2 -> Some(scholarchain.domain.PairQueueReason.IdentifierConflict),
      e5 -> Some(scholarchain.domain.PairQueueReason.EvidenceInsufficient),
      work() -> Some(scholarchain.domain.PairQueueReason.EvidenceInsufficient)
    )
    expected.zipWithIndex.foreach { case ((candidate, reason), i) =>
      val w = DecisionRunFixture.write(
        dir.resolve("decision-" + i).resolve("run"),
        Vector(DecisionRunFixture.partBytes(Vector(decided(candidate)))),
        run = Rid,
        snapshot = Snapshot,
        candidate = ResolutionChainFixture.candidateEntry,
        upstreamRoles = ResolutionChainFixture.roleEntries
      )
      val dc = DecisionRunFixture.ok(
        scholarchain.domain.DecisionRunCompletion.create(
          w.completion.runId,
          w.completion.snapshot,
          scholarchain.matching.MatchScoringV1.PolicyVersion,
          w.completion.evidenceClass,
          w.completion.files,
          w.completion.candidate,
          w.completion.upstreams,
          w.completion.records,
          w.completion.producer,
          w.completion.jobs
        )
      )
      DecisionRunFixture.rewriteCompletion(w, dc)
      val queueRid = DecisionRunFixture.runId(0x5a0e30L + i)
      val q = PairReviewQueuePipeline.run(
        PairReviewQueueParams(
          w.runDir,
          Rid,
          Snapshot,
          queueRid,
          dir.resolve("queue-" + i),
          BaseCommit
        )
      )
      withClue("case " + i + ": " + q.detail) {
        assertResult(RunOutcome.Succeeded)(q.outcome)
        val items = PairReviewQueuePipeline
          .openQueue(q.runDir.get, queueRid, Snapshot)
          .fold(m => fail(m), identity)
        assertResult(reason)(items.headOption.map(_.queueReason))
        assertResult(1L)(q.count(PairReviewQueuePipeline.Counters.DecisionsRead))
        assertResult(if (reason.isEmpty) 1L else 0L)(
          q.count(PairReviewQueuePipeline.Counters.DecisionsNotQueued)
        )
      }
    }
    // A decision run that names another policy is refused UNSUPPORTED_DECISION_POLICY.
    val other = DecisionRunFixture.write(
      dir.resolve("decision-other").resolve("run"),
      run = Rid,
      snapshot = Snapshot
    )
    val refused = PairReviewQueuePipeline.run(
      PairReviewQueueParams(
        other.runDir,
        Rid,
        Snapshot,
        DecisionRunFixture.runId(0x5a0e3fL),
        dir.resolve("queue-other"),
        BaseCommit
      )
    )
    assertResult(Some(PairReviewQueuePipeline.Refusal.UnsupportedDecisionPolicy))(
      refused.refusalCode
    )
  }

  test(
    "the queue run over the SYN chain: its four ACCEPTED decisions give no item, every one read"
  ) {
    // The chain's decisions are all ACCEPTED (JOBS.md, J10 "Residuals"), so this queue run is empty
    // by construction: the sort, reasons and no-lean checks run over the built decision run of the
    // next test (work order 5A-HE-J10-2, R2), not here.
    val (_, r) = chain
    val ds = decisions(r.decision.runDir.get)
    assertResult(4)(ds.size)
    assert(ds.forall(_.outcome == MatchOutcome.Accepted), ds.map(_.outcome))
    val items = PairReviewQueuePipeline
      .openQueue(r.queue.runDir.get, SyntheticDecisionChainMain.QueueRid, Snapshot)
      .fold(m => fail(m), identity)
    assertResult(Vector.empty)(items)
    assertResult(
      PairReviewQueuePipeline.Counters.Catalog.map(c =>
        c -> (if (c == "DECISIONS_READ" || c == "DECISIONS_NOT_QUEUED") 4L else 0L)
      )
    )(r.queue.counts)
    assertResult(0L)(Files.size(r.queue.runDir.get.resolve(PairReviewQueuePipeline.ItemsPath)))
  }

  // ---- the queue run over a decision run built for it (work order 5A-HE-J10-2, R2, A1, A2) -------

  private def decidedLine(c: MatchCandidate): DecidedLine =
    DecisionStep.decide(c, DecisionChainFixture.inputs, Rid).fold(e => fail(e.toString), identity)

  /** Writes a decision run of `parts` (lines, no LF) bound for `Rid` and `Snapshot`, whose Dc names
    * `match-scoring-v1` and `dcEvidence` and whose outcome names `outcomeEvidence`.
    */
  private def builtRun(
      dir: Path,
      parts: Vector[Vector[Array[Byte]]],
      dcEvidence: String = DecisionRunFixture.Evidence,
      outcomeEvidence: String = DecisionRunFixture.Evidence
  ): DecisionRunFixture.Written = {
    val w = DecisionRunFixture.write(
      dir.resolve("decision").resolve("run"),
      parts.map(DecisionRunFixture.partBytes),
      run = Rid,
      snapshot = Snapshot,
      candidate = ResolutionChainFixture.candidateEntry,
      upstreamRoles = ResolutionChainFixture.roleEntries
    )
    val dc = DecisionRunFixture.ok(
      DecisionRunCompletion.create(
        w.completion.runId,
        w.completion.snapshot,
        MatchScoringV1.PolicyVersion,
        dcEvidence,
        w.completion.files,
        w.completion.candidate,
        w.completion.upstreams,
        w.completion.records,
        w.completion.producer,
        w.completion.jobs
      )
    )
    val written = DecisionRunFixture.rewriteCompletion(w, dc)
    if (outcomeEvidence != DecisionRunFixture.Evidence)
      Files.write(
        written.outcomePath,
        DecisionRunFixture.render(
          DecisionRunFixture
            .outcomeTree(dc.runId, dc.snapshot, DecisionRunFixture.sha256(written.completionBytes))
            .map { case (k, v) =>
              if (k == "evidenceClass") k -> Enc.str(outcomeEvidence) else k -> v
            }
        )
      )
    assert(
      DecisionRunGate.binds(DecisionRunGate.openDecisionRun(written.runDir), Rid, Snapshot),
      "the built decision run must bind"
    )
    written
  }

  private def queueOver(dir: Path, w: DecisionRunFixture.Written, tag: Long) = {
    val queueRid = DecisionRunFixture.runId(tag)
    val root = dir.resolve("queue")
    (
      queueRid,
      root,
      PairReviewQueuePipeline.run(
        PairReviewQueueParams(w.runDir, Rid, Snapshot, queueRid, root, BaseCommit)
      )
    )
  }

  private def completionFields(runDir: Path): Map[String, WireValue] =
    WireJson
      .parse(
        new String(
          Files.readAllBytes(runDir.resolve(PairReviewQueuePipeline.CompletionName)),
          StandardCharsets.UTF_8
        )
      )
      .toOption
      .collect { case WireValue.WObject(f) => f.toMap }
      .getOrElse(fail("the queue completion is not a JSON object"))

  // MS section 11 feature lists: E5 (the stub band), E10, the uncomparable shared ORCID of core's
  // tier-1 test, E7 and E16, and a near-neutral MENTION.
  private val e5Features: Vector[(String, DecisionChainFixture.F)] = Vector(
    "title.tokensEqual" -> p(1),
    "title.tokenInter" -> p(5),
    "title.tokenUnion" -> p(5),
    "year.distance" -> p(0),
    "authors.firstFamilyEqual" -> p(0),
    "authors.keyInter" -> p(0),
    "authors.keyUnion" -> p(6),
    "authors.countLeft" -> p(2),
    "authors.countRight" -> p(6)
  )
  private val e10Features: Vector[(String, DecisionChainFixture.F)] = Vector(
    "exactId.orcidShared" -> p(1),
    "exactId.orcidDisjoint" -> p(0),
    "name.familyEqual" -> p(0),
    "name.foldedEqual" -> p(0),
    "name.familyEditDistance" -> p(4),
    "work.exactIdShared" -> p(1),
    "position.left" -> p(1),
    "position.right" -> p(1)
  )
  private val e7Features: Vector[(String, DecisionChainFixture.F)] = Vector(
    "work.titleTokenInter" -> p(2),
    "work.titleTokenUnion" -> p(11),
    "work.yearDistance" -> p(2),
    "name.familyEqual" -> p(1),
    "name.firstGivenEqual" -> p(1),
    "name.initialsCompatible" -> p(1),
    "name.foldedEqual" -> p(1),
    "coauthor.keyInter" -> p(2),
    "coauthor.keyUnion" -> p(4)
  )
  private val e16Features: Vector[(String, DecisionChainFixture.F)] = Vector(
    "exactId.conflictsRight" -> p(2),
    "work.exactIdShared" -> p(0),
    "name.familyEqual" -> p(0),
    "name.foldedEqual" -> p(0),
    "name.familyEditDistance" -> p(6),
    "name.initialsCompatible" -> p(1),
    "coauthor.keyInter" -> p(0),
    "coauthor.keyUnion" -> p(5)
  )

  /** (name, line, outcome, rules, reason or None): six decisions of core's function, distinct
    * candidate IDs, four queued with all three reasons, two not queued.
    */
  private lazy val built: Vector[(String, DecidedLine, Option[PairQueueReason])] = {
    val cases = Vector(
      (
        "E5-band",
        work(e5Features*),
        MatchOutcome.Unresolved,
        Vector("P-LLM-BAND", "L-ROUTED", "L-STUB-ABSTAIN"),
        Some(PairQueueReason.EvidenceInsufficient)
      ),
      (
        "E10",
        mentionAt(1, e10Features*),
        MatchOutcome.Conflict,
        Vector("X-M-ORCID-SHARED-NAME-INCOMPATIBLE"),
        Some(PairQueueReason.IdentifierConflict)
      ),
      (
        "orcid-uncomparable",
        mentionAt(2, "exactId.orcidShared" -> p(1), "exactId.orcidDisjoint" -> p(0)),
        MatchOutcome.Unresolved,
        Vector("X-M-ORCID-SHARED-NAME-UNCOMPARABLE"),
        Some(PairQueueReason.IdentifierNameNotComparable)
      ),
      (
        "near-neutral",
        mentionAt(3),
        MatchOutcome.Unresolved,
        Vector("P-UNRESOLVED-BAND"),
        Some(PairQueueReason.EvidenceInsufficient)
      ),
      ("E7", mentionAt(4, e7Features*), MatchOutcome.Accepted, Vector("P-ACCEPT"), None),
      ("E16", mentionAt(5, e16Features*), MatchOutcome.Rejected, Vector("P-REJECT"), None)
    )
    cases.map { case (name, candidate, outcome, rules, reason) =>
      val d = decidedLine(candidate)
      withClue(name + ": " + d.decision.scoring.reasonCodes) {
        assertResult(outcome)(d.decision.outcome)
        assertResult(rules)(d.decision.rulesFired)
      }
      (name, d, reason)
    }
  }

  private def reviewId(d: DecidedLine): String =
    PairReviewQueueItemId.of(d.decision.decisionId).value

  test("the queue run over a built decision run: sorted, three reasons, seven counters, no lean") {
    val dir = caseDir("queue-built")
    // Distinct candidate IDs; lines listed in descending reviewItemId order over two part files.
    assertResult(built.size)(built.map(_._2.decision.candidateId).distinct.size)
    val listed =
      built.sortWith((a, b) => UnsignedUtf8.compare(reviewId(a._2), reviewId(b._2)) > 0)
    val w = builtRun(dir, Vector(listed.take(3).map(_._2.line), listed.drop(3).map(_._2.line)))
    assertResult(2)(w.paths.size)
    val readOrder = decisions(w.runDir).map(_.decisionId)
    assertResult(listed.map(_._2.decision.decisionId))(readOrder)
    val queued = listed.filter(_._3.isDefined)
    val queuedReadIds = queued.map(q => reviewId(q._2))
    val sortedIds = queuedReadIds.sortWith((a, b) => UnsignedUtf8.compare(a, b) < 0)
    assertResult(4)(queued.size)
    assert(queuedReadIds != sortedIds, "the lines must be listed out of reviewItemId order")

    val (queueRid, _, q) = queueOver(dir, w, 0x5a0e40L)
    assertResult(RunOutcome.Succeeded, q.detail)(q.outcome)
    val items = PairReviewQueuePipeline
      .openQueue(q.runDir.get, queueRid, Snapshot)
      .fold(m => fail(m), identity)
    // The sorted order: by reviewItemId under UnsignedUtf8, not the read order.
    assertResult(sortedIds)(items.map(_.reviewItemId.value))
    // All three queue reasons, each on its decision, and the kind of each.
    val reasonOf = queued.map(q => q._2.decision.decisionId -> q._3.get).toMap
    assertResult(reasonOf)(items.map(i => i.decisionId -> i.queueReason).toMap)
    assertResult(PairQueueReason.values.toSet)(items.map(_.queueReason).toSet)
    items.foreach { i =>
      assertResult(
        if (i.queueReason == PairQueueReason.IdentifierConflict) PairReviewKind.PairConflict
        else PairReviewKind.PairUnresolved
      )(i.kind)
      assertResult(queueRid)(i.provenance.runId)
      assertResult(Rid)(i.decisionRunId)
    }
    // All seven queue counters, in catalog order, in the result and in the completion.
    val expected = Vector(
      "DECISIONS_READ" -> 6L,
      "DECISIONS_NOT_QUEUED" -> 2L,
      "ITEMS_PAIR_CONFLICT" -> 1L,
      "ITEMS_PAIR_UNRESOLVED" -> 3L,
      "REASON_IDENTIFIER_CONFLICT" -> 1L,
      "REASON_IDENTIFIER_NAME_NOT_COMPARABLE" -> 1L,
      "REASON_EVIDENCE_INSUFFICIENT" -> 2L
    )
    assertResult(PairReviewQueuePipeline.Counters.Catalog)(expected.map(_._1))
    assertResult(expected)(q.counts)
    val fields = completionFields(q.runDir.get)
    assertResult(Some(WireValue.WObject(expected.map { case (k, v) => k -> Enc.long(v) })))(
      fields.get("counts")
    )
    assertResult(Some(Enc.long(4L)))(fields.get("records"))
    // A1: the completion's evidence class is Dc's.
    assertResult(Some(Enc.str(w.completion.evidenceClass)))(fields.get("evidenceClass"))
    // The no-lean text check, on non-empty bytes.
    val bytes = Files.readAllBytes(q.runDir.get.resolve(PairReviewQueuePipeline.ItemsPath))
    assert(bytes.nonEmpty)
    assertResult(4)(bytes.count(_ == 0x0a))
    val text = new String(bytes, StandardCharsets.UTF_8)
    Vector(
      "\"score\"",
      "matchPath",
      "rulesFired",
      "reasonCodes",
      "adjudicationRef",
      "POINTS=",
      "\"outcome\"",
      "ACCEPT",
      "REJECT",
      "adj1:",
      "P-LLM-BAND",
      "L-STUB",
      "X-M-ORCID",
      "LLM_"
    ).foreach(s => assert(!text.contains(s), s))
    // The band item: the E5 decision was adjudicated by the stub; its item carries no model, no
    // prompt, and the queue producer.
    val band = built.find(_._1 == "E5-band").get._2.decision
    assert(band.scoring.adjudicationRef.isDefined)
    val bandItem = items.find(_.decisionId == band.decisionId).getOrElse(fail("no band item"))
    assertResult(None)(bandItem.provenance.modelVersion)
    assertResult(None)(bandItem.provenance.promptVersion)
    assertResult("PairReviewQueueJob")(bandItem.provenance.producer)
    assert(text.contains("\"modelVersion\":null"))
    assert(text.contains("\"promptVersion\":null"))
  }

  test(
    "A1: the queue completion's evidence class is Dc's; one differing from the outcome's refuses"
  ) {
    val line = built.find(_._1 == "E10").get._2.line
    val real = "REAL_SAMPLE_DERIVED"
    val cases = Vector(
      ("dc-synthetic-outcome-real", DecisionRunFixture.Evidence, real),
      ("dc-real-outcome-synthetic", real, DecisionRunFixture.Evidence)
    )
    cases.zipWithIndex.foreach { case ((name, dcClass, outcomeClass), i) =>
      val dir = caseDir("queue-a1-" + name)
      val w = builtRun(dir, Vector(Vector(line)), dcClass, outcomeClass)
      val (_, root, q) = queueOver(dir, w, 0x5a0e50L + i)
      withClue(name + ": " + q.detail) {
        assertResult(RunOutcome.Refused)(q.outcome)
        assertResult(Some(PairReviewQueuePipeline.Refusal.EvidenceClassMismatch))(q.refusalCode)
        assertResult(None)(q.runDir)
        assert(!Files.exists(root, LinkOption.NOFOLLOW_LINKS))
      }
    }
    val dir = caseDir("queue-a1-both-real")
    val w = builtRun(dir, Vector(Vector(line)), real, real)
    val (_, _, q) = queueOver(dir, w, 0x5a0e5fL)
    assertResult(RunOutcome.Succeeded, q.detail)(q.outcome)
    assertResult(Some(Enc.str(real)))(completionFields(q.runDir.get).get("evidenceClass"))
  }

  test("A2: a repeated decisionId or reviewItemId fails the queue run INTEGRITY, nothing written") {
    val conflict = built.find(_._1 == "E10").get._2.line
    val accepted = built.find(_._1 == "E7").get._2.line
    val other = built.find(_._1 == "near-neutral").get._2.line
    val cases = Vector(
      // A queued decision listed twice: its item's reviewItemId repeats.
      (
        "queued",
        Vector(Vector(conflict, other), Vector(conflict)),
        PairReviewQueuePipeline.Integrity.DuplicateReviewItemId
      ),
      // A decision that is not queued listed twice: its decisionId repeats.
      (
        "not-queued",
        Vector(Vector(accepted), Vector(other, accepted)),
        PairReviewQueuePipeline.Integrity.DuplicateDecisionId
      )
    )
    cases.zipWithIndex.foreach { case ((name, parts, reason), i) =>
      val dir = caseDir("queue-a2-" + name)
      val w = builtRun(dir, parts)
      val (_, root, q) = queueOver(dir, w, 0x5a0e60L + i)
      withClue(name + ": " + q.detail) {
        assertResult(RunOutcome.Failed)(q.outcome)
        assertResult(3)(q.outcome.exitCode)
        assertResult(Some(reason))(q.failureReason)
        assertResult(None)(q.refusalCode)
        assert(q.detail.startsWith("INTEGRITY " + reason + ": "), q.detail)
        assertResult("RESULT outcome=FAILED code=" + reason)(q.resultLine)
        assertResult(None)(q.runDir)
        assert(!Files.exists(root, LinkOption.NOFOLLOW_LINKS))
      }
    }
    assertResult(Vector("DUPLICATE_DECISION_ID", "DUPLICATE_REVIEW_ITEM_ID"))(
      PairReviewQueuePipeline.Integrity.Reasons
    )
  }

  test("SD-13 in J11: a J10-committed SYNTHETIC decision run under Production is refused at 8a") {
    val (out, r) = chain
    val dir = out.resolve("sd13-j11")
    Files.createDirectories(dir)
    val entry = RunConfigEntry(r.decision.runDir.get.toAbsolutePath.toString, Rid.value, Snapshot)
    val config = ResolutionChainFixture.Slots(Vector(entry)).write(dir.resolve("config.json"))
    val params = ResolutionChainFixture.params(
      dir,
      config,
      runId = DecisionRunFixture.runId(0x5a0f1bL),
      policyFile = ResolutionChainFixture.LivePolicy
    )
    val p = ResolutionPipeline.run(params)
    assertResult(Some(ResolutionPipeline.Refusal.ProductionSyntheticInput), p.detail)(p.refusalCode)
    assertResult(Vector.empty)(p.policyRefusals)
    assert(!Files.exists(params.runRoot, LinkOption.NOFOLLOW_LINKS))
  }

  test("the runner guarantee: the local runner, in a child JVM, uses the Production set only") {
    val dir = caseDir("runner")
    val c = candidateRun
    def arguments(extra: Vector[String]): Array[String] =
      (Vector(
        "--candidate-run-dir",
        c.runDir.toString,
        "--candidate-run-id",
        c.runId.value,
        "--candidate-snapshot",
        c.snapshot,
        "--snapshot",
        Snapshot,
        "--run-id",
        Rid.value,
        "--run-root",
        dir.resolve("runs").toString,
        "--config",
        Config.toString,
        "--base-commit",
        BaseCommit,
        "--tree-statement",
        "synthetic test tree; work order 5A-HE-J10",
        "--log-dir",
        dir.resolve("logs").toString,
        "--scoring-policy-file",
        DraftPolicy.toString
      ) ++ extra).toArray
    val parsed = DecisionRunnerArguments.parse(arguments(Vector.empty)).fold(m => fail(m), identity)
    val run = LocalDecisionRunner.supervise(parsed)
    val stdout = new String(
      Files.readAllBytes(parsed.logDir.resolve("child.stdout.txt")),
      StandardCharsets.UTF_8
    )
    assertResult(Termination.CleanExit, stdout)(run.termination)
    assertResult(Some(RunOutcome.Refused.exitCode), stdout)(run.exitCode)
    assert(
      stdout.contains(
        "RESULT outcome=REFUSED code=" + DecisionPipeline.Refusal.ProductionSyntheticInput
      ),
      stdout
    )
    assert(!Files.exists(dir.resolve("runs"), LinkOption.NOFOLLOW_LINKS))
    // No flag selects an accepted set.
    Vector(
      "--accepted-policy",
      "--test-acceptance",
      "--scoring-policy-sha256",
      "--synthetic-acceptance"
    )
      .foreach(flag =>
        assert(DecisionRunnerArguments.parse(arguments(Vector(flag, "x"))).isLeft, flag)
      )
    // Without the flag, the runner reads the live policy file at its default place.
    val noPolicy = arguments(Vector.empty).dropRight(2)
    assertResult(LivePolicy)(
      DecisionRunnerArguments.parse(noPolicy).fold(m => fail(m), _.scoringPolicyFile)
    )
  }

  test(
    "accepted-set pins: Production is exactly the accepted MS; the test-only set is exactly the DRAFT"
  ) {
    assertResult(Set(AcceptedSha256))(ScoringAcceptance.Production.acceptedSha256s)
    assertResult(Set(SyntheticScoringAcceptance.DraftSha256))(
      SyntheticScoringAcceptance.acceptedSha256s
    )
    assert(AcceptedSha256 != SyntheticScoringAcceptance.DraftSha256)
    val pinned = Files.readAllBytes(DraftPolicy)
    assertResult(SyntheticScoringAcceptance.DraftSha256)(ScoringAcceptance.policySha256(pinned))
    val resource =
      getClass.getClassLoader.getResourceAsStream(SyntheticScoringAcceptance.DraftResource)
    val onClasspath =
      try resource.readAllBytes()
      finally resource.close()
    assert(java.util.Arrays.equals(pinned, onClasspath))
    // Production refuses the DRAFT bytes; the test-only set refuses the accepted bytes.
    assert(!ScoringAcceptance.Production.accepts(SyntheticScoringAcceptance.DraftSha256))
    assert(!ScoringAcceptance.Production.accepts(ScoringAcceptance.policySha256(pinned)))
    assert(!SyntheticScoringAcceptance.accepts(AcceptedSha256))
    // Arbitrary and near-miss values are refused.
    val hexAccepted = AcceptedSha256.stripPrefix("sha256:")
    Vector(
      "sha256:" + "0" * 64,
      hexAccepted,
      "sha256:" + hexAccepted.toUpperCase,
      "SHA256:" + hexAccepted,
      "sha256:" + hexAccepted.dropRight(1) + "0",
      AcceptedSha256 + " ",
      ""
    ).foreach(v => assert(!ScoringAcceptance.Production.accepts(v), v))
    // Neither the DRAFT digest nor the test-only set's name appears in main source or resources;
    // of the main files, only DecisionPipeline.scala holds the accepted digest.
    val hex = SyntheticScoringAcceptance.DraftSha256.stripPrefix("sha256:")
    val main = DblpTestSupport.repositoryRoot.resolve("modules/hadoop/src/main")
    val walk = Files.walk(main)
    val files =
      try walk.iterator().asScala.filter(Files.isRegularFile(_)).toVector
      finally walk.close()
    assert(files.nonEmpty)
    files.foreach { f =>
      val text = new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1).toLowerCase
      assert(!text.contains(hex), f)
      assert(!text.contains("syntheticscoringacceptance"), f)
    }
    assertResult(Vector("DecisionPipeline.scala"))(
      files
        .filter(f =>
          new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1).toLowerCase
            .contains(hexAccepted)
        )
        .map(_.getFileName.toString)
    )
  }

  test("the accepted MS hash is the live policy file's bytes, and Production accepts the file") {
    val live = Files.readAllBytes(LivePolicy)
    assertResult(AcceptedSha256)(ScoringAcceptance.policySha256(live))
    assert(ScoringAcceptance.Production.accepts(ScoringAcceptance.policySha256(live)))
    // The live file is not the DRAFT resource.
    assert(!java.util.Arrays.equals(live, Files.readAllBytes(DraftPolicy)))
  }

  test("the J10 decisions the chain committed decode as items or are ACCEPTED or REJECTED") {
    val (_, r) = chain
    val ds = decisions(r.decision.runDir.get)
    ds.foreach { d =>
      val item = PairReviewQueueItem.fromDecision(d, SyntheticDecisionChainMain.QueueRid)
      if (d.outcome == MatchOutcome.Accepted || d.outcome == MatchOutcome.Rejected)
        assert(item.isLeft)
      else assert(item.isRight, item)
    }
  }
}
