package scholarchain.domain

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// `pair-review-queue-item-v1` of policy `match-scoring-v1` (DRAFT,
// modules/entity-resolution/policy/match-scoring-v1.md section 8), and the label constants of that
// policy that contracts in this package need. `review-queue-item-v1` (ResolutionRecords.scala) is
// frozen by RR's acceptance and unchanged. Shared source for core (Scala 3) and core212 (Scala 2.12).

/** The label constants of `match-scoring-v1` that the contracts cite (record 619 ruling N1: bound
  * to the label, never selectable by configuration, a flag, a property or an environment variable).
  */
object MatchScoringLabel {

  /** `decisionPolicyVersion` of every decision under this label. */
  val PolicyVersion: String = "match-scoring-v1"

  /** `thresholdSetVersion` of every decision under this label (section 6). */
  val ThresholdSetVersion: String = "match-thresholds-v1"

  /** The decision record's `provenance.producer` (section 7). */
  val DecisionProducer: String = "MatchDecisionJob"

  /** The queue item's `provenance.producer` (section 8). */
  val QueueProducer: String = "PairReviewQueueJob"

  /** The one tier-1 rule whose UNRESOLVED outcome is IDENTIFIER_NAME_NOT_COMPARABLE (section 8). */
  val OrcidNameUncomparableRule: String = "X-M-ORCID-SHARED-NAME-UNCOMPARABLE"

  /** The blocking and feature labels this label reads (section 0). */
  val BlockingPolicyVersion: String = "blocking-key-v1"
  val FeatureSetVersion: String = "candidate-features-v1"
}

/** The ID of one `pair-review-queue-item-v1`: `prq1:<32 lowercase hex>` (section 8). Like `md2` and
  * `rqi1`, the prefix is not added to the reserved prefixes: the dedicated type validates it.
  */
sealed abstract case class PairReviewQueueItemId(value: String) extends StableIdValue
object PairReviewQueueItemId extends IdCompanion[PairReviewQueueItemId]("pairReviewQueueItemId") {
  protected def wrap(value: String): PairReviewQueueItemId = new PairReviewQueueItemId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("prq1", value)) None else Some("must be prq1:<32 lowercase hex>")

  /** Tag of `prq1`. */
  val Tag: String = "scholarchain.pair-review-queue-item"

  /** `IdHash.id("prq1", "scholarchain.pair-review-queue-item", "v1", [decisionId])`. Total. */
  def of(decisionId: MatchDecisionV2Id): PairReviewQueueItemId =
    new PairReviewQueueItemId(IdHash.id("prq1", Tag, "v1", Vector(decisionId.value))) {}
}

/** The kind of a pair item: the decision's outcome (section 8). */
sealed abstract class PairReviewKind(val wire: String) extends WireEnum

object PairReviewKind extends WireEnumCompanion[PairReviewKind]("PairReviewKind") {
  case object PairConflict extends PairReviewKind("PAIR_CONFLICT")
  case object PairUnresolved extends PairReviewKind("PAIR_UNRESOLVED")

  val values: Vector[PairReviewKind] = Vector(PairConflict, PairUnresolved)
}

/** Why the pair needs a human, never which answer the system leans to (section 8). */
sealed abstract class PairQueueReason(val wire: String) extends WireEnum

object PairQueueReason extends WireEnumCompanion[PairQueueReason]("PairQueueReason") {
  case object IdentifierConflict extends PairQueueReason("IDENTIFIER_CONFLICT")
  case object IdentifierNameNotComparable extends PairQueueReason("IDENTIFIER_NAME_NOT_COMPARABLE")
  case object EvidenceInsufficient extends PairQueueReason("EVIDENCE_INSUFFICIENT")

  val values: Vector[PairQueueReason] =
    Vector(IdentifierConflict, IdentifierNameNotComparable, EvidenceInsufficient)
}

/** One `pair-review-queue-item-v1` (match-scoring-v1 section 8).
  *
  * Members, all present, in the order of `Members`, null as JSON null. Rules checked here:
  *   - `reviewItemId` is `PairReviewQueueItemId.of(decisionId)`;
  *   - `kind` PAIR_CONFLICT exactly when `queueReason` is IDENTIFIER_CONFLICT;
  *   - `subjectKind` the decision wire token WORK_WORK or MENTION_MENTION (N10); both endpoints
  *     parse for it and are in `PairOrder` canonical order;
  *   - `leftSource` and `rightSource` cross-source (one DBLP, one OpenAlex);
  *   - `decisionPolicyVersion` `match-scoring-v1`, `thresholdSetVersion` `match-thresholds-v1`;
  *   - `features` exactly the `candidate-features-v1` catalog of the kind, in catalog order;
  *   - `exactGroupIds` and `exactConflictIds` strictly ascending under UnsignedUtf8;
  *   - `decisionRunId` differs from `provenance.runId`, which is the queue run's RunId (N10);
  *   - `provenance` exactly: producer `PairReviewQueueJob`, sources [leftSource, rightSource], no
  *     pointer, policy `match-scoring-v1`, and null model, prompt and text hash.
  *
  * It carries no score, POINTS value, matchPath, rulesFired, reasonCodes, adjudicationRef or
  * suggested answer: those members are not in the contract at all.
  */
sealed abstract case class PairReviewQueueItem(
    reviewItemId: PairReviewQueueItemId,
    kind: PairReviewKind,
    queueReason: PairQueueReason,
    decisionId: MatchDecisionV2Id,
    candidateId: MatchCandidateId,
    subjectKind: DecisionSubjectKind,
    leftId: String,
    rightId: String,
    leftSource: SourceRef,
    rightSource: SourceRef,
    decisionPolicyVersion: String,
    thresholdSetVersion: String,
    features: Vector[CandidateFeature],
    exactGroupIds: Vector[ExactGroupId],
    exactConflictIds: Vector[ExactConflictId],
    decisionRunId: RunId,
    provenance: Provenance
) {
  def schemaVersion: String = PairReviewQueueItem.schemaVersion
}

object PairReviewQueueItem extends WireCodec[PairReviewQueueItem] {
  val typeName = "PairReviewQueueItem"
  val schemaVersion = "pair-review-queue-item-v1"

  val Members: Vector[String] = Vector(
    "schemaVersion",
    "reviewItemId",
    "kind",
    "queueReason",
    "decisionId",
    "candidateId",
    "subjectKind",
    "leftId",
    "rightId",
    "leftSource",
    "rightSource",
    "decisionPolicyVersion",
    "thresholdSetVersion",
    "features",
    "exactGroupIds",
    "exactConflictIds",
    "decisionRunId",
    "provenance"
  )

  def create(
      reviewItemId: PairReviewQueueItemId,
      kind: PairReviewKind,
      queueReason: PairQueueReason,
      decisionId: MatchDecisionV2Id,
      candidateId: MatchCandidateId,
      subjectKind: DecisionSubjectKind,
      leftId: String,
      rightId: String,
      leftSource: SourceRef,
      rightSource: SourceRef,
      decisionPolicyVersion: String,
      thresholdSetVersion: String,
      features: Vector[CandidateFeature],
      exactGroupIds: Vector[ExactGroupId],
      exactConflictIds: Vector[ExactConflictId],
      decisionRunId: RunId,
      provenance: Provenance
  ): Either[Vector[ValidationError], PairReviewQueueItem] =
    Validated.build[PairReviewQueueItem](
      new PairReviewQueueItem(
        reviewItemId,
        kind,
        queueReason,
        decisionId,
        candidateId,
        subjectKind,
        leftId,
        rightId,
        leftSource,
        rightSource,
        decisionPolicyVersion,
        thresholdSetVersion,
        features,
        exactGroupIds,
        exactConflictIds,
        decisionRunId,
        provenance
      ) {}
    )(validate)

  /** The pure producer of section 8: exactly one item for one CONFLICT or UNRESOLVED pair decision
    * of `match-scoring-v1`, written by the queue run `queueRunId`. Left for an ACCEPTED or REJECTED
    * decision, a MENTION_RESEARCHER decision, a decision of another label, or a queue RunId equal
    * to the decision run's.
    */
  def fromDecision(
      decision: MatchDecisionV2,
      queueRunId: RunId
  ): Either[Vector[ValidationError], PairReviewQueueItem] =
    if (decision == null) Left(Vector(ValidationError("decision", "must not be null")))
    else if (queueRunId == null) Left(Vector(ValidationError("queueRunId", "must not be null")))
    else if (!DecisionSubjectKind.isPairKind(decision.subjectKind))
      Left(Vector(ValidationError("subjectKind", "a pair item needs a pair decision")))
    else if (decision.decisionPolicyVersion != MatchScoringLabel.PolicyVersion)
      Left(
        Vector(
          ValidationError("decisionPolicyVersion", "must be " + MatchScoringLabel.PolicyVersion)
        )
      )
    else if (decision.provenance.sources.size != 2)
      Left(Vector(ValidationError("provenance.sources", "must hold the pair's two sources")))
    else {
      val kindAndReason: Option[(PairReviewKind, PairQueueReason)] = decision.outcome match {
        case MatchOutcome.Conflict =>
          Some((PairReviewKind.PairConflict, PairQueueReason.IdentifierConflict))
        case MatchOutcome.Unresolved =>
          val reason =
            if (decision.rulesFired.contains(MatchScoringLabel.OrcidNameUncomparableRule))
              PairQueueReason.IdentifierNameNotComparable
            else PairQueueReason.EvidenceInsufficient
          Some((PairReviewKind.PairUnresolved, reason))
        case _ => None
      }
      kindAndReason match {
        case None =>
          Left(
            Vector(
              ValidationError("outcome", "only CONFLICT and UNRESOLVED decisions enter the queue")
            )
          )
        case Some((kind, reason)) =>
          val left = decision.provenance.sources(0)
          val right = decision.provenance.sources(1)
          for {
            candidateId <- decision.candidateId.toRight(
              Vector(ValidationError("candidateId", "is required on a pair decision"))
            )
            thresholds <- decision.scoring.thresholdSetVersion.toRight(
              Vector(ValidationError("thresholdSetVersion", "is required under this label"))
            )
            prov <- Provenance.create(
              MatchScoringLabel.QueueProducer,
              Vector(left, right),
              None,
              queueRunId,
              Some(MatchScoringLabel.PolicyVersion),
              None,
              None,
              None
            )
            item <- create(
              PairReviewQueueItemId.of(decision.decisionId),
              kind,
              reason,
              decision.decisionId,
              candidateId,
              decision.subjectKind,
              decision.leftId,
              decision.rightId,
              left,
              right,
              decision.decisionPolicyVersion,
              thresholds,
              decision.scoring.features,
              decision.scoring.exactGroupIds,
              decision.scoring.exactConflictIds,
              decision.provenance.runId,
              prov
            )
          } yield item
      }
    }

  def validate(v: PairReviewQueueItem): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.reviewItemId == null, "reviewItemId", "must not be null")
    e.when(v.kind == null, "kind", "must not be null")
    e.when(v.queueReason == null, "queueReason", "must not be null")
    e.when(v.decisionId == null, "decisionId", "must not be null")
    e.when(v.candidateId == null, "candidateId", "must not be null")
    e.when(v.subjectKind == null, "subjectKind", "must not be null")
    e.when(v.leftId == null, "leftId", "must not be null")
    e.when(v.rightId == null, "rightId", "must not be null")
    e.when(v.leftSource == null, "leftSource", "must not be null")
    e.when(v.rightSource == null, "rightSource", "must not be null")
    e.when(
      v.decisionPolicyVersion != MatchScoringLabel.PolicyVersion,
      "decisionPolicyVersion",
      "must be " + MatchScoringLabel.PolicyVersion
    )
    e.when(
      v.thresholdSetVersion != MatchScoringLabel.ThresholdSetVersion,
      "thresholdSetVersion",
      "must be " + MatchScoringLabel.ThresholdSetVersion
    )
    e.when(ResolutionLex.hasNull(v.features), "features", "must not be or hold null")
    e.when(ResolutionLex.hasNull(v.exactGroupIds), "exactGroupIds", "must not be or hold null")
    e.when(
      ResolutionLex.hasNull(v.exactConflictIds),
      "exactConflictIds",
      "must not be or hold null"
    )
    e.when(v.decisionRunId == null, "decisionRunId", "must not be null")
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      e.when(
        v.reviewItemId != PairReviewQueueItemId.of(v.decisionId),
        "reviewItemId",
        "is not the prq1 function of decisionId"
      )
      e.when(
        (v.kind == PairReviewKind.PairConflict) !=
          (v.queueReason == PairQueueReason.IdentifierConflict),
        "queueReason",
        "IDENTIFIER_CONFLICT is the reason of exactly the PAIR_CONFLICT items"
      )
      // Record 673 reading 5 (ER advisory): the reason comes only from the MENTION rule
      // X-M-ORCID-SHARED-NAME-UNCOMPARABLE, so a WORK_WORK item never carries it.
      e.when(
        v.subjectKind == DecisionSubjectKind.WorkWork &&
          v.queueReason == PairQueueReason.IdentifierNameNotComparable,
        "queueReason",
        "IDENTIFIER_NAME_NOT_COMPARABLE is a MENTION_MENTION reason only"
      )
      if (!DecisionSubjectKind.isPairKind(v.subjectKind))
        e.add("subjectKind", "must be WORK_WORK or MENTION_MENTION")
      else {
        val c: IdCompanion[_] =
          if (v.subjectKind == DecisionSubjectKind.MentionMention) MentionId else WorkId
        val lp = c.parse(v.leftId).left.toOption.map(_.map(_.message).mkString("; "))
        val rp = c.parse(v.rightId).left.toOption.map(_.map(_.message).mkString("; "))
        lp.foreach(m => e.add("leftId", m))
        rp.foreach(m => e.add("rightId", m))
        if (lp.isEmpty && rp.isEmpty)
          PairOrder.problem(v.leftId, v.rightId).foreach(m => e.add("rightId", m))
        val sourceKind =
          if (v.subjectKind == DecisionSubjectKind.MentionMention) SourceSubjectKind.Mention
          else SourceSubjectKind.Work
        MatchCandidate
          .featureProblems(MatchScoringLabel.FeatureSetVersion, sourceKind, v.features)
          .foreach(x => e.add(x.path, x.message))
      }
      e.when(
        !CandidateRules.isCrossSource(v.leftSource.sourceType, v.rightSource.sourceType),
        "rightSource",
        "one source is DBLP and the other OpenAlex"
      )
      ResolutionLex.ascendingIds(e, "exactGroupIds", v.exactGroupIds)
      ResolutionLex.ascendingIds(e, "exactConflictIds", v.exactConflictIds)
      e.when(
        v.decisionRunId == v.provenance.runId,
        "provenance.runId",
        "is the queue run's RunId, distinct from decisionRunId"
      )
      val p = v.provenance
      e.when(
        p.producer != MatchScoringLabel.QueueProducer,
        "provenance.producer",
        "must be " + MatchScoringLabel.QueueProducer
      )
      e.when(
        p.sources != Vector(v.leftSource, v.rightSource),
        "provenance.sources",
        "must be [leftSource, rightSource]"
      )
      e.when(p.sourcesPointer.isDefined, "provenance.sourcesPointer", "must be null")
      e.when(
        !p.policyVersion.contains(MatchScoringLabel.PolicyVersion),
        "provenance.policyVersion",
        "must be " + MatchScoringLabel.PolicyVersion
      )
      e.when(p.modelVersion.isDefined, "provenance.modelVersion", "must be null")
      e.when(p.promptVersion.isDefined, "provenance.promptVersion", "must be null")
      e.when(p.textHash.isDefined, "provenance.textHash", "must be null")
    }
    e.result
  }

  protected def encodeFields(v: PairReviewQueueItem): Vector[(String, WireValue)] =
    Vector(
      "reviewItemId" -> Enc.str(v.reviewItemId.value),
      "kind" -> Enc.str(v.kind.wire),
      "queueReason" -> Enc.str(v.queueReason.wire),
      "decisionId" -> Enc.str(v.decisionId.value),
      "candidateId" -> Enc.str(v.candidateId.value),
      "subjectKind" -> Enc.str(v.subjectKind.wire),
      "leftId" -> Enc.str(v.leftId),
      "rightId" -> Enc.str(v.rightId),
      "leftSource" -> SourceRef.toWire(v.leftSource),
      "rightSource" -> SourceRef.toWire(v.rightSource),
      "decisionPolicyVersion" -> Enc.str(v.decisionPolicyVersion),
      "thresholdSetVersion" -> Enc.str(v.thresholdSetVersion),
      "features" -> Enc.array(v.features)(f => CandidateFeature.toWire(f)),
      "exactGroupIds" -> Enc.ids(v.exactGroupIds),
      "exactConflictIds" -> Enc.ids(v.exactConflictIds),
      "decisionRunId" -> Enc.str(v.decisionRunId.value),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): PairReviewQueueItem = {
    val reviewItemId = r.id("reviewItemId", PairReviewQueueItemId)
    val kind = r.enumValue("kind", PairReviewKind)
    val queueReason = r.enumValue("queueReason", PairQueueReason)
    val decisionId = r.id("decisionId", MatchDecisionV2Id)
    val candidateId = r.id("candidateId", MatchCandidateId)
    val subjectKind = r.enumValue("subjectKind", DecisionSubjectKind)
    val leftId = r.string("leftId")
    val rightId = r.string("rightId")
    val leftSource = r.record("leftSource", SourceRef)
    val rightSource = r.record("rightSource", SourceRef)
    val decisionPolicyVersion = r.string("decisionPolicyVersion")
    val thresholdSetVersion = r.string("thresholdSetVersion")
    val features = r.recordVector("features", CandidateFeature)
    val exactGroupIds = r.idVector("exactGroupIds", ExactGroupId)
    val exactConflictIds = r.idVector("exactConflictIds", ExactConflictId)
    val decisionRunId = r.id("decisionRunId", RunId)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        reviewItemId,
        kind,
        queueReason,
        decisionId,
        candidateId,
        subjectKind,
        leftId,
        rightId,
        leftSource,
        rightSource,
        decisionPolicyVersion,
        thresholdSetVersion,
        features,
        exactGroupIds,
        exactConflictIds,
        decisionRunId,
        provenance
      )
    )
  }

  /** A queue line: strict UTF-8, decodes, and is the canonical encoding of the decoded item. */
  def readLine(line: Array[Byte]): Either[Vector[ValidationError], PairReviewQueueItem] =
    ResolutionWire.decodeLine(this, line)
}

/** The registry of the match-scoring and adjudication contracts. Separate from the other
  * registries, which are unchanged.
  */
object MatchingContracts {
  val lineRecords: Vector[WireCodec[_]] =
    Vector(PairReviewQueueItem, LlmAdjudicationRecord)

  /** Read only through the strict validator; the codec writes the stub's object. */
  val modelOutputs: Vector[WireCodec[_]] = Vector(LlmAdjudicationOutput)

  val schemaVersions: Vector[String] = (lineRecords ++ modelOutputs).map(_.schemaVersion)
}
