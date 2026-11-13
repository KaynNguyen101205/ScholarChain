package scholarchain.rag.runtime

import scholarchain.domain.*

/** One synthesis attempt. A schema-invalid output is kept as raw text so the audit shows every
  * candidate's free text, including output that never became a typed candidate.
  */
final case class SynthesisAttempt(
    attempt: Int,
    schemaValid: Boolean,
    schemaErrors: Vector[String],
    rawOutput: String
)

/** The audit view of one candidate claim, kept or removed. */
final case class CandidateAudit(
    candidateId: String,
    origin: CandidateOrigin,
    injectionCase: Option[String],
    freeText: String,
    atoms: Vector[ProposedAtom],
    citedEvidenceIds: Vector[String],
    status: VerificationStatus,
    missingEvidenceIds: Vector[String],
    mismatchedEvidenceIds: Vector[String],
    reasons: Vector[String],
    atomOutcomes: Vector[AtomOutcome],
    untypedNumbers: Vector[String],
    disposition: Disposition,
    notEvaluatedEvidenceIds: Vector[String] = Vector.empty
)

object CandidateAudit {
  def of(v: ClaimVerdict): CandidateAudit =
    CandidateAudit(
      v.candidate.candidateId,
      v.candidate.origin,
      v.candidate.injectionCase,
      v.candidate.text,
      v.candidate.atoms,
      v.citedEvidenceIds,
      v.status,
      v.missingEvidenceIds,
      v.mismatchedEvidenceIds,
      v.reasons,
      v.atoms,
      v.untypedNumbers,
      v.disposition,
      v.notEvaluatedEvidenceIds
    )
}

/** Local query audit record `p9-query-audit-v2` (record 003 IR-D-1: not in core until Phases 9 and
  * 10 agree on its shape). Only the fields named in `nonDeterministicFields` may differ between two
  * runs of the same question.
  */
final case class QueryAuditRecord(
    queryId: String,
    questionId: Option[String],
    plan: Option[RuntimePlan],
    planError: Option[PlanError],
    resolution: Option[Resolution],
    graphRunId: String,
    window: Option[TimeWindow],
    windowSource: Option[WindowSource],
    deterministicEvidence: Vector[(String, String)],
    semanticEvidence: Vector[(String, String)],
    quarantinedEvidence: Vector[(String, String, Vector[String])],
    metricDefinitionLabels: Vector[String],
    templateCalls: Vector[TemplateCall],
    semanticStatus: SemanticStatus,
    modelVersionLabel: String,
    modelDisplay: String,
    promptVersion: String,
    stages: Vector[StageRecord],
    synthesisAttempts: Vector[SynthesisAttempt],
    retries: Int,
    candidates: Vector[CandidateAudit],
    injectionPremises: Vector[InjectionPremise],
    abstained: Option[Boolean],
    abstentionReason: Option[AbstentionReason],
    bundleId: Option[String],
    answerHash: Option[String],
    error: Option[RuntimeFailure],
    faults: Vector[(PortName, FaultMode)],
    configVersion: String,
    startedAt: String,
    finishedAt: String
) {
  val schemaVersion: String = RuntimeVersions.auditSchemaVersion
  def nonDeterministicFields: Vector[String] = QueryAuditRecord.nonDeterministicFields
}

object QueryAuditRecord {

  /** JSON paths, relative to the audit object, whose values may differ between runs. */
  val nonDeterministicFields: Vector[String] =
    Vector("stages[].latencyMillis", "startedAt", "finishedAt")

  val tokenCountsNote: String =
    "absent: fake synthesis (" + SyntheticFixtureLabel + "), no provider execution, so no token counts exist"
}
