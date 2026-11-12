package scholarchain.matching

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.config.MatchingConfig
import scholarchain.domain._
import MatchingFixtures._

/** The frozen identities and wire forms of match-scoring-v1 (DRAFT 2fd7c478...b585) and
  * llm-adjudication-v1 (DRAFT 8cb4affa...0c50): golden `inputDigest`, `inputHash`, `cacheKey` and
  * `adjudicationRef` values computed by modules/core/tools/gen_match_scoring_vectors.py
  * independently of this code; the stub's determinism and ref recompute; the codecs of
  * `llm-adjudication-output-v1`, `llm-adjudication-record-v1` and `pair-review-queue-item-v1`; and
  * the stated-configuration check. Shared test source: core and core212.
  */
class MatchingContractsSpec extends AnyFunSuite {

  private val in = member(vectors, "inputs")
  private def featureSet(name: String): Vector[CandidateFeature] =
    if (name == "work") vectorFeatures("workFeatures") else vectorFeatures("mentionFeatures")
  private def kindOf(s: String): DecisionSubjectKind = DecisionSubjectKind.fromWire(s).get
  private val workIn = member(in, "work")
  private val dblpSnapshot = str(member(workIn, "dblpSnapshot"))
  private val oaSnapshot = str(member(workIn, "openalexSnapshot"))
  private val blocking = str(member(workIn, "blocking"))
  private val featureLabel = str(member(workIn, "featureSet"))
  private val dblpSha = str(member(workIn, "dblpSha"))
  private val sourceSha = str(member(workIn, "sourceSha"))

  // ---- golden digests and keys ----------------------------------------------------------------

  items(member(vectors, "digests")).foreach { v =>
    val name = str(member(v, "name"))
    test("golden inputDigest: " + name) {
      val pre = ok(
        MatchScoringDigest.preimage(
          blocking,
          featureLabel,
          str(member(v, "candidateId")),
          kindOf(str(member(v, "kind"))),
          str(member(v, "leftId")),
          str(member(v, "rightId")),
          featureSet(str(member(v, "features"))),
          items(member(v, "groups")).map(str),
          items(member(v, "conflicts")).map(str),
          optStr(member(v, "ref")),
          optStr(member(v, "verdict"))
        )
      )
      assertResult(str(member(v, "preimagePrefixHex")))(hex(pre.take(120)))
      assertResult(str(member(v, "inputDigest")))(hex(IdHash.sha256(pre)))
    }
  }

  test("the inputDigest preimage starts with the exact bytes of section 7.1") {
    val pre = ok(
      MatchScoringDigest.preimage(
        "blocking-key-v1",
        "candidate-features-v1",
        "c",
        DecisionSubjectKind.WorkWork,
        "l",
        "r",
        Vector.empty,
        Vector.empty,
        Vector.empty,
        None,
        None
      )
    )
    val text = new String(pre, "UTF-8")
    assert(
      text.startsWith(
        "32:scholarchain.match-scoring-input,2:v1,16:match-scoring-v1,19:match-thresholds-v1,"
      )
    )
    assert(text.contains("1:c,9:WORK_WORK,1:l,1:r,1:0,1:0,1:0,0:,0:,"))
  }

  items(member(vectors, "keys")).foreach { v =>
    val name = str(member(v, "name"))
    test("golden inputHash, cacheKey and adjudicationRef: " + name) {
      val (cid, kind, l, r) =
        if (name == "work")
          (
            "mc1:" + ("0" * 29) + "a01",
            DecisionSubjectKind.WorkWork,
            "dblp:conf/synthetic/Golden2026",
            "openalex:W9000000001"
          )
        else
          (
            "mc1:" + ("0" * 29) + "b02",
            DecisionSubjectKind.MentionMention,
            "mnt1:" + ("1" * 32),
            "mnt1:" + ("2" * 32)
          )
      val pre = ok(
        AdjudicationKeys.inputPreimage(
          cid,
          kind,
          l,
          r,
          blocking,
          featureLabel,
          featureSet(str(member(v, "features"))),
          dblpSnapshot,
          oaSnapshot,
          dblpSha,
          sourceSha
        )
      )
      assertResult(str(member(v, "preimagePrefixHex")))(hex(pre.take(80)))
      val ih = hex(IdHash.sha256(pre))
      assertResult(str(member(v, "inputHash")))(ih)
      val stubKey = ok(
        AdjudicationKeys.cacheKey(
          ih,
          LlmAdjudicationLabel.StubPromptVersion,
          None,
          LlmAdjudicationLabel.StubModelVersion
        )
      )
      assertResult(str(member(v, "stubCacheKey")))(stubKey)
      assertResult(str(member(v, "stubRef")))(ok(AdjudicationKeys.adjudicationRef(stubKey)))
      val liveKey = ok(
        AdjudicationKeys.cacheKey(ih, "synthetic-prompt-v0", Some("ef" * 32), "synthetic-model-v0")
      )
      assertResult(str(member(v, "liveCacheKey")))(liveKey)
      assertResult(str(member(v, "liveRef")))(ok(AdjudicationKeys.adjudicationRef(liveKey)))
    }
  }

  test("the inputHash and cacheKey preimages start with the exact bytes of section 4") {
    val pre = ok(
      AdjudicationKeys.inputPreimage(
        "c",
        DecisionSubjectKind.MentionMention,
        "l",
        "r",
        "b",
        "f",
        Vector.empty,
        "s1",
        "s2",
        "h1",
        "h2"
      )
    )
    assert(
      new String(pre, "UTF-8")
        .startsWith("35:scholarchain.llm-adjudication-input,2:v1,1:c,15:MENTION_MENTION,")
    )
  }

  test("cacheKey refuses a prefixed or upper-case prompt SHA-256 and a non-hex inputHash") {
    val ih = "a" * 64
    assert(AdjudicationKeys.cacheKey(ih, "p-v0", Some("sha256:" + ("e" * 64)), "m-v0").isLeft)
    assert(AdjudicationKeys.cacheKey(ih, "p-v0", Some("E" * 64), "m-v0").isLeft)
    assert(AdjudicationKeys.cacheKey("A" * 64, "p-v0", None, "m-v0").isLeft)
    assert(AdjudicationKeys.cacheKey(ih, "p-v0", None, "m-v0").isRight)
    // The prompt bytes enter the key: a changed prompt SHA-256 under one label is another key.
    assert(
      AdjudicationKeys.cacheKey(ih, "p-v0", Some("e" * 64), "m-v0") !=
        AdjudicationKeys.cacheKey(ih, "p-v0", Some("f" * 64), "m-v0")
    )
    assert(AdjudicationKeys.adjudicationRef("x").isLeft)
  }

  test("the candidate-level functions equal the explicit-value functions") {
    val c = work(
      "title.tokensEqual" -> p(1),
      "title.tokenInter" -> p(3),
      "title.tokenUnion" -> p(3)
    )
    val explicit = ok(
      AdjudicationKeys.inputHash(
        c.candidateId.value,
        DecisionSubjectKind.WorkWork,
        c.leftId,
        c.rightId,
        inputs.blockingPolicyVersion,
        inputs.featureSetVersion,
        c.features,
        inputs.dblpSnapshot,
        inputs.openalexSnapshot,
        inputs.dblpExtractCompletionSha256,
        inputs.sourceNormalizeCompletionSha256
      )
    )
    assertResult(Right(explicit))(AdjudicationKeys.inputHashOf(c, inputs))
    val r = decide(c)
    val digest = ok(
      MatchScoringDigest.digest(
        inputs.blockingPolicyVersion,
        inputs.featureSetVersion,
        c.candidateId.value,
        DecisionSubjectKind.WorkWork,
        c.leftId,
        c.rightId,
        c.features,
        c.exactGroupIds.map(_.value),
        c.exactConflictIds.map(_.value),
        r.decision.scoring.adjudicationRef,
        Some("ABSTAIN")
      )
    )
    assertResult(digest)(r.decision.inputDigest)
    assertResult(r.adjudication.get.inputHash)(explicit)
  }

  // ---- the stub -----------------------------------------------------------------------------------

  private val band =
    work("title.tokensEqual" -> p(1), "title.tokenInter" -> p(3), "title.tokenUnion" -> p(3))

  test("the stub record is section 5's, deterministic, RunId-free in its keys") {
    val a = right(OfflineStubAdjudicator.forCandidate(band, inputs, DecisionRun))
    val b = right(OfflineStubAdjudicator.forCandidate(band, inputs, DecisionRun))
    val c = right(OfflineStubAdjudicator.forCandidate(band, inputs, OtherDecisionRun))
    assertResult(a)(b)
    assertResult(a.record.cacheKey)(c.record.cacheKey)
    assertResult(a.adjudicationRef)(c.adjudicationRef)
    assertResult(OtherDecisionRun)(c.record.provenance.runId)
    val rec = a.record
    assertResult("llm-adjudication-v1")(rec.policyVersion)
    assertResult("llm-offline-stub-noprompt-v1")(rec.promptVersion)
    assertResult(None)(rec.promptSha256)
    assertResult("llm-offline-stub-v1")(rec.modelVersion)
    assertResult(None)(rec.requestTextSha256)
    assertResult(None)(rec.rawOutputSha256)
    assertResult(AdjudicationValidation.Valid)(rec.validation)
    assertResult(RecordedVerdict.Abstain)(rec.verdict)
    assertResult(Vector(AdjudicationReason.InsufficientEvidence))(rec.reasons)
    assertResult(AdjudicationEvidenceClass.SyntheticOffline)(rec.evidenceClass)
    assertResult("LlmOfflineStubAdjudicator")(rec.provenance.producer)
    assertResult(Vector(band.left, band.right))(rec.provenance.sources)
    assertResult(None)(rec.provenance.textHash)
    // The stub's output object passes the validator as VALID ABSTAIN for both kinds.
    Vector(DecisionSubjectKind.WorkWork, DecisionSubjectKind.MentionMention).foreach { k =>
      val echo = AdjudicationRequestEcho(band.candidateId.value, band.leftId, band.rightId, k)
      val raw = Utf8.encode(LlmAdjudicationOutput.write(a.output))
      assertResult(Right(LlmValidationResult.Valid(a.output)))(
        LlmOutputValidator.validate(raw, echo)
      )
    }
  }

  test("a stub ref resolves by recomputation, and only then") {
    val r = decide(band)
    val d = r.decision
    assertResult(Right(r.adjudication.get))(OfflineStubAdjudicator.resolveStubRef(d, inputs))
    // Under another Dc (another upstream completion) the ref does not recompute.
    assertResult(Left("STUB_REF_MISMATCH"))(
      OfflineStubAdjudicator
        .resolveStubRef(d, inputsWith(sourceSha = "sha256:" + ("01" * 32)))
        .left
        .map(_.code)
    )
    // A tampered ref does not recompute.
    val tampered = ok(
      MatchDecisionV2.pair(
        d.subjectKind,
        d.leftId,
        d.rightId,
        d.outcome,
        d.matchPath.get,
        d.candidateId.get,
        d.decisionPolicyVersion,
        d.dblpSnapshot,
        d.openalexSnapshot,
        d.inputDigest,
        d.rulesFired,
        d.scoring.copy(adjudicationRef = Some("adj1:" + ("0" * 32))),
        d.provenance
      )
    )
    assertResult(Left("STUB_REF_MISMATCH"))(
      OfflineStubAdjudicator.resolveStubRef(tampered, inputs).left.map(_.code)
    )
    // A decision with no ref is not a stub decision.
    val plain = decide(work("title.tokenInter" -> p(5), "title.tokenUnion" -> p(10))).decision
    assertResult(Left("NOT_A_STUB_DECISION"))(
      OfflineStubAdjudicator.resolveStubRef(plain, inputs).left.map(_.code)
    )
  }

  // ---- codecs and frozen wire examples -----------------------------------------------------------

  private val lines = member(vectors, "goldenLines")
  private val dblpRef = ok(SourceRef.decode(member(in, "dblpRef")))
  private val oaRef = ok(SourceRef.decode(member(in, "oaRef")))

  test("frozen stub record line (llm-adjudication-record-v1)") {
    val stub = right(
      OfflineStubAdjudicator.adjudicate(
        ok(MatchCandidateId.parse("mc1:" + ("0" * 29) + "a01")),
        DecisionSubjectKind.WorkWork,
        "dblp:conf/synthetic/Golden2026",
        "openalex:W9000000001",
        vectorFeatures("workFeatures"),
        dblpSnapshot,
        oaSnapshot,
        blocking,
        featureLabel,
        dblpSha,
        sourceSha,
        Vector(dblpRef, oaRef),
        ok(RunId.parse(str(member(in, "decisionRunId"))))
      )
    )
    val golden = str(member(lines, "stubRecord"))
    assertResult(golden)(LlmAdjudicationRecord.write(stub.record))
    assertResult(Right(stub.record))(LlmAdjudicationRecord.readLine(Utf8.encode(golden)))
    assertResult(LlmAdjudicationRecord.Members)(
      LlmAdjudicationRecord.toWire(stub.record) match {
        case WireValue.WObject(fs) => fs.map(_._1)
        case _                     => Vector.empty
      }
    )
    assertResult(str(member(lines, "stubOutput")))(LlmAdjudicationOutput.write(stub.output))
    assertResult(Right(stub.output))(LlmAdjudicationOutput.read(str(member(lines, "stubOutput"))))
  }

  test("the record codec refuses a stub record that is not section 5's, and a broken ref") {
    val golden = str(member(lines, "stubRecord"))
    val bad = Vector(
      golden.replace("\"promptSha256\":null", "\"promptSha256\":\"" + ("e" * 64) + "\""),
      golden.replace("\"verdict\":\"ABSTAIN\"", "\"verdict\":\"REJECT\""),
      golden.replace("\"validation\":\"VALID\"", "\"validation\":\"NOT_JSON\""),
      golden.replace("\"reasons\":[\"INSUFFICIENT_EVIDENCE\"]", "\"reasons\":[]"),
      golden.replace(
        "\"policyVersion\":\"llm-adjudication-v1\",\"promptVersion\"",
        "\"policyVersion\":\"llm-adjudication-v2\",\"promptVersion\""
      ),
      golden.replace(golden.split("\"adjudicationRef\":\"")(1).take(37), "adj1:" + ("0" * 32)),
      golden.replace("\"producer\":\"LlmOfflineStubAdjudicator\"", "\"producer\":\"Other\"")
    )
    bad.zipWithIndex.foreach { case (t, i) =>
      assert(LlmAdjudicationRecord.read(t).isLeft, "case " + i)
    }
    // Not canonical (members reordered) is not a record line, though it reads as JSON.
    val reordered =
      golden.replace("{\"schemaVersion\":\"llm-adjudication-record-v1\",", "{").dropRight(1) +
        ",\"schemaVersion\":\"llm-adjudication-record-v1\"}"
    assert(LlmAdjudicationRecord.read(reordered).isRight)
    assert(LlmAdjudicationRecord.readLine(Utf8.encode(reordered)).isLeft)
  }

  test("a LIVE_MODEL record shape is readable; INVALID carries no reasons") {
    val stub = right(OfflineStubAdjudicator.forCandidate(band, inputs, DecisionRun)).record
    def live(
        validation: AdjudicationValidation,
        verdict: RecordedVerdict,
        reasons: Vector[AdjudicationReason],
        raw: Option[String]
    ) =
      LlmAdjudicationRecord.create(
        stub.cacheKey,
        stub.adjudicationRef,
        stub.inputHash,
        "llm-adjudication-v1",
        "synthetic-prompt-v0",
        Some("e" * 64),
        "synthetic-model-v0",
        stub.candidateId,
        Some("sha256:" + ("1" * 64)),
        raw,
        validation,
        verdict,
        reasons,
        AdjudicationEvidenceClass.LiveModel,
        stub.provenance
      )
    val rawHash = Some("sha256:" + ("2" * 64))
    assert(
      live(
        AdjudicationValidation.Valid,
        RecordedVerdict.Reject,
        Vector(AdjudicationReason.RecordsContradict),
        rawHash
      ).isRight
    )
    assert(
      live(AdjudicationValidation.NotJson, RecordedVerdict.Invalid, Vector.empty, rawHash).isRight
    )
    assert(
      live(AdjudicationValidation.Transport, RecordedVerdict.Invalid, Vector.empty, None).isRight
    )
    assert(live(AdjudicationValidation.NotJson, RecordedVerdict.Invalid, Vector.empty, None).isLeft)
    assert(
      live(
        AdjudicationValidation.NotJson,
        RecordedVerdict.Invalid,
        Vector(AdjudicationReason.TitleAgrees),
        rawHash
      ).isLeft
    )
    assert(
      live(AdjudicationValidation.Valid, RecordedVerdict.Invalid, Vector.empty, rawHash).isLeft
    )
    assert(
      live(AdjudicationValidation.NotJson, RecordedVerdict.Abstain, Vector.empty, rawHash).isLeft
    )
    // A live record keeps the received reasons order (N11) and refuses a repeat.
    val order = Vector(AdjudicationReason.YearDisagrees, AdjudicationReason.TitleDisagrees)
    assertResult(order)(
      right(live(AdjudicationValidation.Valid, RecordedVerdict.Reject, order, rawHash)).reasons
    )
    assert(
      live(
        AdjudicationValidation.Valid,
        RecordedVerdict.Reject,
        Vector(AdjudicationReason.TitleDisagrees, AdjudicationReason.TitleDisagrees),
        rawHash
      ).isLeft
    )
  }

  test("the output codec: member set, enums, at most six distinct reasons") {
    val golden = str(member(lines, "stubOutput"))
    assert(LlmAdjudicationOutput.read(golden.replace("ABSTAIN", "MAYBE")).isLeft)
    assert(LlmAdjudicationOutput.read(golden.replace("]}", "],\"x\":1}")).isLeft)
    assert(
      LlmAdjudicationOutput
        .read(golden.replace("[\"INSUFFICIENT_EVIDENCE\"]", "[\"TITLE_AGREES\",\"TITLE_AGREES\"]"))
        .isLeft
    )
    assertResult(
      Vector("schemaVersion", "candidateId", "leftId", "rightId", "verdict", "reasons")
    )(LlmAdjudicationOutput.Members)
  }

  // ---- pair-review-queue-item-v1 --------------------------------------------------------------------

  test("frozen queue item line (pair-review-queue-item-v1)") {
    val golden = str(member(lines, "queueItem"))
    val item = ok(PairReviewQueueItem.readLine(Utf8.encode(golden)))
    assertResult(golden)(PairReviewQueueItem.write(item))
    assertResult(PairReviewQueueItemId.of(item.decisionId))(item.reviewItemId)
    assertResult(PairReviewQueueItem.Members)(
      PairReviewQueueItem.toWire(item) match {
        case WireValue.WObject(fs) => fs.map(_._1)
        case _                     => Vector.empty
      }
    )
    Vector("score", "matchPath", "rulesFired", "reasonCodes", "adjudicationRef", "outcome")
      .foreach(m => assert(!PairReviewQueueItem.Members.contains(m), m))
  }

  test("the queue item of a decision: kinds, reasons, provenance and the queue RunId (N10)") {
    val conflict = decide(
      work("exactId.doiShared" -> p(1), "title.tokenInter" -> p(1), "title.tokenUnion" -> p(10))
    ).decision
    val uncomparable = decide(mention("exactId.orcidShared" -> p(1))).decision
    val stub = decide(band).decision
    val near = decide(work("title.tokenInter" -> p(5), "title.tokenUnion" -> p(10))).decision
    val accepted = decide(
      work(
        "exactId.doiShared" -> p(1),
        "title.tokensEqual" -> p(1),
        "title.tokenInter" -> p(4),
        "title.tokenUnion" -> p(4)
      )
    ).decision
    def item(d: MatchDecisionV2) = ok(PairReviewQueueItem.fromDecision(d, QueueRun))
    assertResult((PairReviewKind.PairConflict, PairQueueReason.IdentifierConflict))(
      (item(conflict).kind, item(conflict).queueReason)
    )
    assertResult((PairReviewKind.PairUnresolved, PairQueueReason.IdentifierNameNotComparable))(
      (item(uncomparable).kind, item(uncomparable).queueReason)
    )
    assertResult(PairQueueReason.EvidenceInsufficient)(item(stub).queueReason)
    assertResult(PairQueueReason.EvidenceInsufficient)(item(near).queueReason)
    assert(PairReviewQueueItem.fromDecision(accepted, QueueRun).isLeft)
    val i = item(stub)
    assertResult(DecisionRun)(i.decisionRunId)
    assertResult(QueueRun)(i.provenance.runId)
    assertResult("PairReviewQueueJob")(i.provenance.producer)
    assertResult(None)(i.provenance.modelVersion)
    assertResult(None)(i.provenance.promptVersion)
    assertResult(Vector(i.leftSource, i.rightSource))(i.provenance.sources)
    assertResult("WORK_WORK")(i.subjectKind.wire)
    assertResult(stub.scoring.features)(i.features)
    // A second queue run: same reviewItemId, its own provenance.runId.
    val again = ok(PairReviewQueueItem.fromDecision(stub, runId("5a0e21")))
    assertResult(i.reviewItemId)(again.reviewItemId)
    assert(i.provenance.runId != again.provenance.runId)
    // The queue run's RunId must differ from the decision run's.
    assert(PairReviewQueueItem.fromDecision(stub, DecisionRun).isLeft)
    // Round trip.
    val line = ResolutionWire.encodeLine(PairReviewQueueItem, i)
    assertResult(Right(i))(PairReviewQueueItem.readLine(line))
    assertResult(
      Vector(
        "pair-review-queue-item-v1",
        "llm-adjudication-record-v1",
        "llm-adjudication-output-v1"
      )
    )(
      MatchingContracts.schemaVersions
    )
  }

  test(
    "a WORK_WORK queue item never carries IDENTIFIER_NAME_NOT_COMPARABLE (record 673 reading 5)"
  ) {
    val work = ok(PairReviewQueueItem.fromDecision(decide(band).decision, QueueRun))
    assertResult(("WORK_WORK", PairQueueReason.EvidenceInsufficient))(
      (work.subjectKind.wire, work.queueReason)
    )
    def withReason(i: PairReviewQueueItem, reason: PairQueueReason) =
      PairReviewQueueItem.create(
        i.reviewItemId,
        i.kind,
        reason,
        i.decisionId,
        i.candidateId,
        i.subjectKind,
        i.leftId,
        i.rightId,
        i.leftSource,
        i.rightSource,
        i.decisionPolicyVersion,
        i.thresholdSetVersion,
        i.features,
        i.exactGroupIds,
        i.exactConflictIds,
        i.decisionRunId,
        i.provenance
      )
    val refused = withReason(work, PairQueueReason.IdentifierNameNotComparable)
    assertResult(Left(Vector("queueReason")))(refused.left.map(_.map(_.path)))
    assertResult(Right(work))(withReason(work, PairQueueReason.EvidenceInsufficient))
    // The decoder refuses the same line.
    val line = PairReviewQueueItem.write(work)
    assert(PairReviewQueueItem.readLine(Utf8.encode(line)).isRight)
    assert(line.contains("\"EVIDENCE_INSUFFICIENT\""))
    val edited = line.replace("\"EVIDENCE_INSUFFICIENT\"", "\"IDENTIFIER_NAME_NOT_COMPARABLE\"")
    assert(PairReviewQueueItem.readLine(Utf8.encode(edited)).isLeft)
    // The MENTION_MENTION item of X-M-ORCID-SHARED-NAME-UNCOMPARABLE keeps the reason.
    val mentionItem = ok(
      PairReviewQueueItem.fromDecision(
        decide(mention("exactId.orcidShared" -> p(1))).decision,
        QueueRun
      )
    )
    assertResult(("MENTION_MENTION", PairQueueReason.IdentifierNameNotComparable))(
      (mentionItem.subjectKind.wire, mentionItem.queueReason)
    )
    assertResult(Right(mentionItem))(
      withReason(mentionItem, PairQueueReason.IdentifierNameNotComparable)
    )
  }

  // ---- configuration: a stated-value check only (rulings N1, N2) --------------------------------------

  test(
    "statedConfigurationProblems: exactly the label's stated values, compared with Double.compare"
  ) {
    val good =
      MatchScoringConfig.statedConfigurationProblems("match-scoring-v1", 0.93, 0.35, 0.65, 0.93)
    assertResult(Vector.empty)(good)
    def paths(
        pv: String = "match-scoring-v1",
        a: Double = 0.93,
        r: Double = 0.35,
        lo: Double = 0.65,
        hi: Double = 0.93
    ) = MatchScoringConfig.statedConfigurationProblems(pv, a, r, lo, hi).map(_.path)
    assertResult(Vector("matching.policyVersion"))(paths(pv = "match-scoring-v2"))
    assertResult(Vector("matching.policyVersion"))(paths(pv = null))
    assertResult(Vector("matching.acceptThreshold"))(paths(a = Math.nextUp(0.93)))
    assertResult(Vector("matching.rejectThreshold"))(paths(r = Double.NaN))
    assertResult(Vector("matching.llmBandMin"))(paths(lo = 0.6))
    assertResult(Vector("matching.llmBandMax"))(paths(hi = 0.92))
    assertResult(4)(paths("match-scoring-v1", 0.8, 0.2, 0.3, 0.7).size)
    // No message echoes the stated value.
    val ps = MatchScoringConfig.statedConfigurationProblems(
      "zz-sentinel-label",
      0.123456,
      0.35,
      0.65,
      0.93
    )
    assert(!ps.mkString.contains("zz-sentinel-label") && !ps.mkString.contains("0.123456"), ps)
    val cfg = MatchingConfig("match-scoring-v1", 0.93, 0.35, 0.65, 0.93, 1, 1, 1)
    assertResult(Vector.empty)(MatchScoringConfig.statedConfigurationProblems(cfg))
    assertResult(Vector("matching.acceptThreshold"))(
      MatchScoringConfig.statedConfigurationProblems(cfg.copy(acceptThreshold = 0.94)).map(_.path)
    )
    // The thresholds the check states are the score of the integer cut points (section 6).
    assertResult(0.933)(MatchScore.score(MatchScoringV1.T_A))
    assert(MatchScore.score(MatchScoringV1.T_A - 1) < MatchScoringConfig.StatedAcceptThreshold)
    assert(MatchScore.score(MatchScoringV1.T_L) >= MatchScoringConfig.StatedLlmBandMin)
    assert(MatchScore.score(MatchScoringV1.T_L - 1) < MatchScoringConfig.StatedLlmBandMin)
    assert(MatchScore.score(MatchScoringV1.T_R) < MatchScoringConfig.StatedRejectThreshold)
    assert(MatchScore.score(MatchScoringV1.T_R + 1) >= MatchScoringConfig.StatedRejectThreshold)
  }
}
