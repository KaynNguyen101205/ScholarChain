package scholarchain.matching

import scholarchain.domain._

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// The deterministic offline stub of policy `llm-adjudication-v1` (DRAFT) section 5, the only
// adjudicator this label authorizes, and the recompute function that resolves a stub
// `adjudicationRef` (section 4, "Resolving a ref"). Pure: no clock, randomness, network, file or
// environment. Shared source for core (Scala 3) and core212 (Scala 2.12).

/** One stub adjudication: the output object the stub builds directly (never serialized and
  * re-parsed) and the stub record of section 5. The record is not persisted; a reader recomputes
  * it.
  */
final case class StubAdjudication(output: LlmAdjudicationOutput, record: LlmAdjudicationRecord) {
  def adjudicationRef: String = record.adjudicationRef
}

object OfflineStubAdjudicator {

  /** The stub's one output: ABSTAIN with [INSUFFICIENT_EVIDENCE] (section 5, "Behaviour"). */
  val Verdict: AdjudicationVerdict = AdjudicationVerdict.Abstain
  val Reasons: Vector[AdjudicationReason] = Vector(AdjudicationReason.InsufficientEvidence)

  /** The stub adjudication over explicit values: the decision record's `candidateId`, kind,
    * endpoints, features and snapshots, `provenance.sources` (left then right) and
    * `provenance.runId` (the decision run), and the decision run's Dc labels and upstream
    * completion SHA-256s. It reads no feature value and no record text.
    */
  def adjudicate(
      candidateId: MatchCandidateId,
      kind: DecisionSubjectKind,
      leftId: String,
      rightId: String,
      features: Vector[CandidateFeature],
      dblpSnapshot: String,
      openalexSnapshot: String,
      blockingPolicyVersion: String,
      featureSetVersion: String,
      dblpExtractCompletionSha256: String,
      sourceNormalizeCompletionSha256: String,
      sources: Vector[SourceRef],
      decisionRunId: RunId
  ): Either[MatchingRefusal, StubAdjudication] =
    if (candidateId == null || sources == null || decisionRunId == null)
      Left(MatchingRefusal.invalid("null argument"))
    else {
      val L = LlmAdjudicationLabel
      val invalid = (es: Vector[ValidationError]) =>
        MatchingRefusal.fromErrors(MatchingRefusal.InvalidInput, es)
      for {
        hash <- AdjudicationKeys
          .inputHash(
            candidateId.value,
            kind,
            leftId,
            rightId,
            blockingPolicyVersion,
            featureSetVersion,
            features,
            dblpSnapshot,
            openalexSnapshot,
            dblpExtractCompletionSha256,
            sourceNormalizeCompletionSha256
          )
          .left
          .map(invalid)
        key <- AdjudicationKeys
          .cacheKey(hash, L.StubPromptVersion, None, L.StubModelVersion)
          .left
          .map(invalid)
        ref <- AdjudicationKeys.adjudicationRef(key).left.map(invalid)
        output <- LlmAdjudicationOutput
          .create(candidateId.value, leftId, rightId, Verdict, Reasons)
          .left
          .map(invalid)
        prov <- Provenance
          .create(
            L.StubProducer,
            sources,
            None,
            decisionRunId,
            Some(L.PolicyVersion),
            Some(L.StubModelVersion),
            Some(L.StubPromptVersion),
            None
          )
          .left
          .map(invalid)
        record <- LlmAdjudicationRecord
          .create(
            key,
            ref,
            hash,
            L.PolicyVersion,
            L.StubPromptVersion,
            None,
            L.StubModelVersion,
            candidateId,
            None,
            None,
            AdjudicationValidation.Valid,
            RecordedVerdict.of(Verdict),
            Reasons,
            AdjudicationEvidenceClass.SyntheticOffline,
            prov
          )
          .left
          .map(invalid)
      } yield StubAdjudication(output, record)
    }

  /** The stub adjudication of a candidate in decision run `decisionRunId`. The labels are Dc's, and
    * a candidate whose labels differ is refused (CANDIDATE_LABEL_MISMATCH). The sources are the
    * decision record's: [candidate left, candidate right].
    */
  def forCandidate(
      candidate: MatchCandidate,
      inputs: DecisionInputs,
      decisionRunId: RunId
  ): Either[MatchingRefusal, StubAdjudication] =
    if (candidate == null || inputs == null) Left(MatchingRefusal.invalid("null argument"))
    else
      AdjudicationKeys.inputHashOf(candidate, inputs).flatMap { _ =>
        MatchScoringDigest.decisionKind(candidate.subjectKind) match {
          case None => Left(MatchingRefusal.invalid("the candidate kind is not WORK or MENTION"))
          case Some(kind) =>
            adjudicate(
              candidate.candidateId,
              kind,
              candidate.leftId,
              candidate.rightId,
              candidate.features,
              inputs.dblpSnapshot,
              inputs.openalexSnapshot,
              inputs.blockingPolicyVersion,
              inputs.featureSetVersion,
              inputs.dblpExtractCompletionSha256,
              inputs.sourceNormalizeCompletionSha256,
              Vector(candidate.left, candidate.right),
              decisionRunId
            )
        }
      }

  /** Resolves the stub `adjudicationRef` of a decision record (section 4, "Resolving a ref"):
    * recomputes `inputHash`, `cacheKey` and the whole stub record from the record's `candidateId`,
    * `subjectKind`, endpoints, features, snapshots, `provenance.sources` and `provenance.runId`,
    * and from the decision run's Dc labels and upstream completion SHA-256s (`inputs`).
    * Right(record) exactly when the recomputed ref equals the stored one. A Left is a decision-run
    * integrity failure of the producer, not a missing entry: NOT_A_STUB_DECISION when the record
    * carries no ref or not the stub's model label, STUB_REF_MISMATCH when the ref does not
    * recompute or the record's snapshots differ from Dc's.
    */
  def resolveStubRef(
      decision: MatchDecisionV2,
      inputs: DecisionInputs
  ): Either[MatchingRefusal, LlmAdjudicationRecord] =
    if (decision == null || inputs == null) Left(MatchingRefusal.invalid("null argument"))
    else
      (decision.scoring.adjudicationRef, decision.candidateId) match {
        case (Some(stored), Some(candidateId))
            if decision.provenance.modelVersion.contains(LlmAdjudicationLabel.StubModelVersion) =>
          if (
            decision.dblpSnapshot != inputs.dblpSnapshot ||
            decision.openalexSnapshot != inputs.openalexSnapshot
          )
            Left(
              MatchingRefusal(
                MatchingRefusal.StubRefMismatch,
                "the decision's snapshots differ from its Dc's"
              )
            )
          else
            adjudicate(
              candidateId,
              decision.subjectKind,
              decision.leftId,
              decision.rightId,
              decision.scoring.features,
              decision.dblpSnapshot,
              decision.openalexSnapshot,
              inputs.blockingPolicyVersion,
              inputs.featureSetVersion,
              inputs.dblpExtractCompletionSha256,
              inputs.sourceNormalizeCompletionSha256,
              decision.provenance.sources,
              decision.provenance.runId
            ).flatMap { stub =>
              if (stub.adjudicationRef == stored) Right(stub.record)
              else
                Left(
                  MatchingRefusal(
                    MatchingRefusal.StubRefMismatch,
                    "the stored adjudicationRef does not recompute"
                  )
                )
            }
        case _ =>
          Left(
            MatchingRefusal(
              MatchingRefusal.NotAStubDecision,
              "the decision carries no stub adjudicationRef"
            )
          )
      }
}
