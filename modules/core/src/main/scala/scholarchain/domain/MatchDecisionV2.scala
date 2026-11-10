package scholarchain.domain

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// `match-decision-v2` (policy `researcher-resolution-v1`, DRAFT, sections 3, 3.1 and 9; Appendix A.1
// and A.2). `match-decision-v1` (GraphRecords.scala) is frozen and unchanged. Shared source for
// core and core212.

/** The scoring members of a `match-decision-v2` record (policy section 3.1 and 9.1). Their values
  * are the scoring label's; this contract fixes only their structural types. On a pair kind:
  * `reasonCodes` tokens and `features` CandidateFeature values, each in any order and possibly
  * repeated; `score` a nullable finite number in [0, 1], never `-0`; `thresholdSetVersion` a
  * nullable version label; `adjudicationRef` a nullable token; `exactGroupIds` and
  * `exactConflictIds` distinct and sorted under UnsignedUtf8. On MENTION_RESEARCHER every one is
  * null or empty (`DecisionScoring.empty`). The record that holds a value validates it.
  */
final case class DecisionScoring(
    reasonCodes: Vector[String],
    features: Vector[CandidateFeature],
    score: Option[Double],
    thresholdSetVersion: Option[String],
    adjudicationRef: Option[String],
    exactGroupIds: Vector[ExactGroupId],
    exactConflictIds: Vector[ExactConflictId]
)

object DecisionScoring {
  val empty: DecisionScoring =
    DecisionScoring(Vector.empty, Vector.empty, None, None, None, Vector.empty, Vector.empty)
}

/** One `match-decision-v2` record.
  *
  * Structure (policy section 3.1). Every record carries all 24 wire members, a null one as JSON
  * null, in the order of `MatchDecisionV2.Members`. `decisionId` equals
  * `ResolutionIds.matchDecisionV2Id` over the record's own `subjectKind`, `leftId`, `rightId`
  * (stored order), `dblpSnapshot`, `openalexSnapshot`, `decisionPolicyVersion` and `inputDigest`.
  * Per kind:
  *   - MENTION_MENTION: both endpoints MentionId; WORK_WORK: both WorkId. Endpoints not equal (a
  *     self-pair does not decode). Either endpoint order DECODES and is kept: a reversed pair is a
  *     structurally valid record that X-11 judges. Required `candidateId` and `matchPath`; null
  *     `citedDecisionIds`, `anchorObservationIds` and `anchorGroupId`.
  *   - MENTION_RESEARCHER (derived, section 6.3): `leftId` a MentionId and `rightId` a ResearcherId
  *     (its current grammar), fixed by type; null `matchPath` and `candidateId`; non-empty
  *     `citedDecisionIds` (MatchDecisionV2Id) and `anchorObservationIds`, each distinct and sorted;
  *     nullable `anchorGroupId`; every scoring member null or empty.
  *
  * Producer and decoder (section 3, "Producer and decoder"). The producers `pair` and `derived`
  * refuse a pair that is not in `PairOrder` canonical order and compute the ID. The decoder
  * (`decode`, `read`, and the line reader `readLine`) keeps a reversed pair as stored. Only
  * `readLine` decides whether a line is a decision record: it also requires strict UTF-8 and the
  * canonical encoding (decode, then encode, gives the same bytes); `read` alone accepts any member
  * order and spelling.
  *
  * List normalization (record 302 finding 5; API behaviour, not a wire rule). `derived` is the one
  * producer that normalizes: OC-5 takes `citedDecisionIds` and `anchorObservationIds` as sets, so
  * it writes them distinct and sorted whatever order and repeats it is given. `pair` normalizes
  * nothing: `rulesFired`, `reasonCodes` and `features` keep their given order and repeats, and
  * `exactGroupIds` and `exactConflictIds` must already be distinct and sorted, or the result is a
  * Left. Every producer refuses null, `Some(null)` and a null list element with a Left and never
  * throws, so the encoder never meets a null.
  */
sealed abstract case class MatchDecisionV2(
    decisionId: MatchDecisionV2Id,
    subjectKind: DecisionSubjectKind,
    leftId: String,
    rightId: String,
    outcome: MatchOutcome,
    matchPath: Option[MatchPath],
    candidateId: Option[MatchCandidateId],
    decisionPolicyVersion: String,
    dblpSnapshot: String,
    openalexSnapshot: String,
    inputDigest: String,
    rulesFired: Vector[String],
    scoring: DecisionScoring,
    citedDecisionIds: Option[Vector[MatchDecisionV2Id]],
    anchorObservationIds: Option[Vector[ExactObservationId]],
    anchorGroupId: Option[ExactGroupId],
    provenance: Provenance
) {
  def schemaVersion: String = MatchDecisionV2.schemaVersion
}

object MatchDecisionV2 extends WireCodec[MatchDecisionV2] {
  val typeName = "MatchDecisionV2"
  val schemaVersion = "match-decision-v2"

  /** The 24 wire members in their one canonical order (policy section 3.1; record 239 D-1). */
  val Members: Vector[String] = Vector(
    "schemaVersion",
    "decisionId",
    "subjectKind",
    "leftId",
    "rightId",
    "outcome",
    "matchPath",
    "candidateId",
    "decisionPolicyVersion",
    "dblpSnapshot",
    "openalexSnapshot",
    "inputDigest",
    "rulesFired",
    "reasonCodes",
    "features",
    "score",
    "thresholdSetVersion",
    "adjudicationRef",
    "exactGroupIds",
    "exactConflictIds",
    "citedDecisionIds",
    "anchorObservationIds",
    "anchorGroupId",
    "provenance"
  )

  /** The validated constructor the decoder uses. Not public: it accepts a reversed pair, and every
    * public factory is a producer, which must refuse one.
    */
  private[domain] def fromMembers(
      decisionId: MatchDecisionV2Id,
      subjectKind: DecisionSubjectKind,
      leftId: String,
      rightId: String,
      outcome: MatchOutcome,
      matchPath: Option[MatchPath],
      candidateId: Option[MatchCandidateId],
      decisionPolicyVersion: String,
      dblpSnapshot: String,
      openalexSnapshot: String,
      inputDigest: String,
      rulesFired: Vector[String],
      scoring: DecisionScoring,
      citedDecisionIds: Option[Vector[MatchDecisionV2Id]],
      anchorObservationIds: Option[Vector[ExactObservationId]],
      anchorGroupId: Option[ExactGroupId],
      provenance: Provenance
  ): Either[Vector[ValidationError], MatchDecisionV2] =
    Validated.build[MatchDecisionV2](
      new MatchDecisionV2(
        decisionId,
        subjectKind,
        leftId,
        rightId,
        outcome,
        matchPath,
        candidateId,
        decisionPolicyVersion,
        dblpSnapshot,
        openalexSnapshot,
        inputDigest,
        rulesFired,
        scoring,
        citedDecisionIds,
        anchorObservationIds,
        anchorGroupId,
        provenance
      ) {}
    )(validate)

  /** Producer of a pair decision (MENTION_MENTION or WORK_WORK). Refuses a pair that is not in
    * `PairOrder` canonical order (a reversed pair or a self-pair) and creates no record for it;
    * computes `decisionId` by the `md2` formula. Every other rule is the decoder's.
    */
  def pair(
      subjectKind: DecisionSubjectKind,
      leftId: String,
      rightId: String,
      outcome: MatchOutcome,
      matchPath: MatchPath,
      candidateId: MatchCandidateId,
      decisionPolicyVersion: String,
      dblpSnapshot: String,
      openalexSnapshot: String,
      inputDigest: String,
      rulesFired: Vector[String],
      scoring: DecisionScoring,
      provenance: Provenance
  ): Either[Vector[ValidationError], MatchDecisionV2] =
    if (subjectKind == null || !DecisionSubjectKind.isPairKind(subjectKind))
      Left(
        Vector(ValidationError("subjectKind", "a pair decision is MENTION_MENTION or WORK_WORK"))
      )
    else
      PairOrder.problem(leftId, rightId) match {
        case Some(message) =>
          Left(
            Vector(ValidationError("rightId", "a producer writes canonical pairs only: " + message))
          )
        case None =>
          ResolutionIds
            .matchDecisionV2Id(
              subjectKind,
              leftId,
              rightId,
              dblpSnapshot,
              openalexSnapshot,
              decisionPolicyVersion,
              inputDigest
            )
            .left
            .map(_.map(e => ValidationError("decisionId", e.path + ": " + e.message)))
            .flatMap { id =>
              fromMembers(
                id,
                subjectKind,
                leftId,
                rightId,
                outcome,
                Some(matchPath),
                Some(candidateId),
                decisionPolicyVersion,
                dblpSnapshot,
                openalexSnapshot,
                inputDigest,
                rulesFired,
                scoring,
                None,
                None,
                None,
                provenance
              )
            }
      }

  /** Producer of one derived MENTION_RESEARCHER decision (policy section 6.3, OC-5): outcome
    * ACCEPTED; `matchPath` and `candidateId` null; `decisionPolicyVersion`
    * `researcher-resolution-v1`; `rulesFired` the rung-2 pair of section 7.5; `citedDecisionIds`
    * and `anchorObservationIds` taken as sets and written distinct and sorted under UnsignedUtf8;
    * `inputDigest` the OC-5 digest over those values; `decisionId` the `md2` formula; every scoring
    * member null or empty. The snapshots are the bound J01 and J02 own snapshots.
    */
  def derived(
      mentionId: MentionId,
      researcherId: ResearcherId,
      componentDigest: String,
      citedDecisionIds: Vector[MatchDecisionV2Id],
      anchorObservationIds: Vector[ExactObservationId],
      anchorGroupId: Option[ExactGroupId],
      dblpSnapshot: String,
      openalexSnapshot: String,
      provenance: Provenance
  ): Either[Vector[ValidationError], MatchDecisionV2] = {
    val e = new Errors
    e.when(mentionId == null, "leftId", "must not be null")
    e.when(researcherId == null, "rightId", "must not be null")
    e.when(citedDecisionIds == null || citedDecisionIds.contains(null), "citedDecisionIds", "null")
    e.when(
      anchorObservationIds == null || anchorObservationIds.contains(null),
      "anchorObservationIds",
      "null"
    )
    if (e.result.nonEmpty) Left(e.result)
    else {
      val cited = sortedIds(citedDecisionIds)
      val observations = sortedIds(anchorObservationIds)
      val rules = ResolutionOutputs.Rung2RulesFired
      val policy = ResolutionOutputs.PolicyLabel
      for {
        digest <- ResolutionIds.mappingInputDigest(
          componentDigest,
          cited,
          rules,
          observations,
          anchorGroupId,
          researcherId
        )
        id <- ResolutionIds
          .matchDecisionV2Id(
            DecisionSubjectKind.MentionResearcher,
            mentionId.value,
            researcherId.value,
            dblpSnapshot,
            openalexSnapshot,
            policy,
            digest
          )
          .left
          .map(_.map(x => ValidationError("decisionId", x.path + ": " + x.message)))
        record <- fromMembers(
          id,
          DecisionSubjectKind.MentionResearcher,
          mentionId.value,
          researcherId.value,
          MatchOutcome.Accepted,
          None,
          None,
          policy,
          dblpSnapshot,
          openalexSnapshot,
          digest,
          rules,
          DecisionScoring.empty,
          Some(cited),
          Some(observations),
          anchorGroupId,
          provenance
        )
      } yield record
    }
  }

  private def sortedIds[A <: StableIdValue](ids: Vector[A]): Vector[A] = {
    val byValue = ids.map(id => (id.value, id)).toMap
    UnsignedUtf8.sorted(byValue.keys.toVector).map(byValue)
  }

  /** None when `value` is a valid ID of the endpoint type, otherwise the reason. */
  private def endpointProblem(c: IdCompanion[_], value: String): Option[String] =
    c.parse(value) match {
      case Right(_)     => None
      case Left(errors) => Some(errors.map(_.message).mkString("; "))
    }

  def validate(v: MatchDecisionV2): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.decisionId == null, "decisionId", "must not be null")
    e.when(v.subjectKind == null, "subjectKind", "must not be null")
    e.when(v.leftId == null, "leftId", "must not be null")
    e.when(v.rightId == null, "rightId", "must not be null")
    e.when(v.outcome == null, "outcome", "must not be null")
    ResolutionLex.noNullOption(e, "matchPath", v.matchPath)
    ResolutionLex.noNullOption(e, "candidateId", v.candidateId)
    e.versionLabel("decisionPolicyVersion", v.decisionPolicyVersion)
    e.token("dblpSnapshot", v.dblpSnapshot)
    e.token("openalexSnapshot", v.openalexSnapshot)
    e.when(!ResolutionLex.isHex64(v.inputDigest), "inputDigest", "must be 64 lowercase hex")
    e.tokens("rulesFired", v.rulesFired)
    e.when(v.scoring == null, "scoring", "must not be null")
    ResolutionLex.noNullOption(e, "citedDecisionIds", v.citedDecisionIds)
    ResolutionLex.noNullOption(e, "anchorObservationIds", v.anchorObservationIds)
    ResolutionLex.noNullOption(e, "anchorGroupId", v.anchorGroupId)
    e.when(v.provenance == null, "provenance", "is required")
    if (e.result.isEmpty) {
      val s = v.scoring
      e.tokens("reasonCodes", s.reasonCodes)
      e.when(ResolutionLex.hasNull(s.features), "features", "must not hold null")
      ResolutionLex.noNullOption(e, "score", s.score)
      if (!ResolutionLex.isNullOption(s.score)) e.optConfidence("score", s.score)
      e.optVersionLabel("thresholdSetVersion", s.thresholdSetVersion)
      e.optToken("adjudicationRef", s.adjudicationRef)
      ResolutionLex.ascendingIds(e, "exactGroupIds", s.exactGroupIds)
      ResolutionLex.ascendingIds(e, "exactConflictIds", s.exactConflictIds)
      if (DecisionSubjectKind.isPairKind(v.subjectKind)) pairRules(e, v)
      else researcherRules(e, v)
    }
    if (e.result.isEmpty)
      ResolutionIds.matchDecisionV2Id(
        v.subjectKind,
        v.leftId,
        v.rightId,
        v.dblpSnapshot,
        v.openalexSnapshot,
        v.decisionPolicyVersion,
        v.inputDigest
      ) match {
        case Right(expected) =>
          e.when(
            expected != v.decisionId,
            "decisionId",
            "is not the md2 function of the record's members; expected " + expected.value
          )
        case Left(errors) => e.addAll("decisionId", errors)
      }
    e.result
  }

  private def pairRules(e: Errors, v: MatchDecisionV2): Unit = {
    val c: IdCompanion[_] =
      if (v.subjectKind == DecisionSubjectKind.MentionMention) MentionId else WorkId
    endpointProblem(c, v.leftId).foreach(m => e.add("leftId", m))
    endpointProblem(c, v.rightId).foreach(m => e.add("rightId", m))
    e.when(
      v.leftId == v.rightId,
      "rightId",
      "self-pair: a pair decision links two different subjects"
    )
    e.when(v.candidateId.isEmpty, "candidateId", "is required on a pair decision")
    e.when(v.matchPath.isEmpty, "matchPath", "is required on a pair decision")
    e.when(v.citedDecisionIds.isDefined, "citedDecisionIds", "must be null on a pair decision")
    e.when(
      v.anchorObservationIds.isDefined,
      "anchorObservationIds",
      "must be null on a pair decision"
    )
    e.when(v.anchorGroupId.isDefined, "anchorGroupId", "must be null on a pair decision")
  }

  private def researcherRules(e: Errors, v: MatchDecisionV2): Unit = {
    endpointProblem(MentionId, v.leftId).foreach(m => e.add("leftId", m))
    endpointProblem(ResearcherId, v.rightId).foreach(m => e.add("rightId", m))
    e.when(v.matchPath.isDefined, "matchPath", "must be null on MENTION_RESEARCHER")
    e.when(v.candidateId.isDefined, "candidateId", "must be null on MENTION_RESEARCHER")
    v.citedDecisionIds match {
      case None      => e.add("citedDecisionIds", "is required on MENTION_RESEARCHER")
      case Some(ids) =>
        e.nonEmpty("citedDecisionIds", ids)
        ResolutionLex.ascendingIds(e, "citedDecisionIds", ids)
    }
    v.anchorObservationIds match {
      case None      => e.add("anchorObservationIds", "is required on MENTION_RESEARCHER")
      case Some(ids) =>
        e.nonEmpty("anchorObservationIds", ids)
        ResolutionLex.ascendingIds(e, "anchorObservationIds", ids)
    }
    val s = v.scoring
    e.when(s.reasonCodes.nonEmpty, "reasonCodes", "must be empty on MENTION_RESEARCHER")
    e.when(s.features.nonEmpty, "features", "must be empty on MENTION_RESEARCHER")
    e.when(s.score.isDefined, "score", "must be null on MENTION_RESEARCHER")
    e.when(
      s.thresholdSetVersion.isDefined,
      "thresholdSetVersion",
      "must be null on MENTION_RESEARCHER"
    )
    e.when(s.adjudicationRef.isDefined, "adjudicationRef", "must be null on MENTION_RESEARCHER")
    e.when(s.exactGroupIds.nonEmpty, "exactGroupIds", "must be empty on MENTION_RESEARCHER")
    e.when(s.exactConflictIds.nonEmpty, "exactConflictIds", "must be empty on MENTION_RESEARCHER")
  }

  protected def encodeFields(v: MatchDecisionV2): Vector[(String, WireValue)] =
    Vector(
      "decisionId" -> Enc.str(v.decisionId.value),
      "subjectKind" -> Enc.str(v.subjectKind.wire),
      "leftId" -> Enc.str(v.leftId),
      "rightId" -> Enc.str(v.rightId),
      "outcome" -> Enc.str(v.outcome.wire),
      "matchPath" -> Enc.optional(v.matchPath)(p => Enc.str(p.wire)),
      "candidateId" -> Enc.optional(v.candidateId)(c => Enc.str(c.value)),
      "decisionPolicyVersion" -> Enc.str(v.decisionPolicyVersion),
      "dblpSnapshot" -> Enc.str(v.dblpSnapshot),
      "openalexSnapshot" -> Enc.str(v.openalexSnapshot),
      "inputDigest" -> Enc.str(v.inputDigest),
      "rulesFired" -> Enc.strings(v.rulesFired),
      "reasonCodes" -> Enc.strings(v.scoring.reasonCodes),
      "features" -> Enc.array(v.scoring.features)(f => CandidateFeature.toWire(f)),
      "score" -> Enc.optional(v.scoring.score)(Enc.dbl),
      "thresholdSetVersion" -> Enc.optional(v.scoring.thresholdSetVersion)(Enc.str),
      "adjudicationRef" -> Enc.optional(v.scoring.adjudicationRef)(Enc.str),
      "exactGroupIds" -> Enc.ids(v.scoring.exactGroupIds),
      "exactConflictIds" -> Enc.ids(v.scoring.exactConflictIds),
      "citedDecisionIds" -> Enc.optional(v.citedDecisionIds)(Enc.ids),
      "anchorObservationIds" -> Enc.optional(v.anchorObservationIds)(Enc.ids),
      "anchorGroupId" -> Enc.optional(v.anchorGroupId)(g => Enc.str(g.value)),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): MatchDecisionV2 = {
    val decisionId = r.id("decisionId", MatchDecisionV2Id)
    val subjectKind = r.enumValue("subjectKind", DecisionSubjectKind)
    val leftId = r.string("leftId")
    val rightId = r.string("rightId")
    val outcome = r.enumValue("outcome", MatchOutcome)
    val matchPath = r.optEnumValue("matchPath", MatchPath)
    val candidateId = r.optId("candidateId", MatchCandidateId)
    val decisionPolicyVersion = r.string("decisionPolicyVersion")
    val dblpSnapshot = r.string("dblpSnapshot")
    val openalexSnapshot = r.string("openalexSnapshot")
    val inputDigest = r.string("inputDigest")
    val rulesFired = r.stringVector("rulesFired")
    val reasonCodes = r.stringVector("reasonCodes")
    val features = r.recordVector("features", CandidateFeature)
    val score = r.optDouble("score")
    val thresholdSetVersion = r.optString("thresholdSetVersion")
    val adjudicationRef = r.optString("adjudicationRef")
    val exactGroupIds = r.idVector("exactGroupIds", ExactGroupId)
    val exactConflictIds = r.idVector("exactConflictIds", ExactConflictId)
    val citedDecisionIds = ResolutionLex.optIdVector(r, "citedDecisionIds", MatchDecisionV2Id)
    val anchorObservationIds =
      ResolutionLex.optIdVector(r, "anchorObservationIds", ExactObservationId)
    val anchorGroupId = r.optId("anchorGroupId", ExactGroupId)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      fromMembers(
        decisionId,
        subjectKind,
        leftId,
        rightId,
        outcome,
        matchPath,
        candidateId,
        decisionPolicyVersion,
        dblpSnapshot,
        openalexSnapshot,
        inputDigest,
        rulesFired,
        DecisionScoring(
          reasonCodes,
          features,
          score,
          thresholdSetVersion,
          adjudicationRef,
          exactGroupIds,
          exactConflictIds
        ),
        citedDecisionIds,
        anchorObservationIds,
        anchorGroupId,
        provenance
      )
    )
  }

  /** A decision line (policy section 3): Right exactly when the bytes, LF excluded, are strict
    * UTF-8, decode under every structural rule of section 3.1, and are the canonical encoding of
    * the decoded record. Anything else is not a decision record (X-7).
    */
  def readLine(line: Array[Byte]): Either[Vector[ValidationError], MatchDecisionV2] =
    ResolutionWire.decodeLine(this, line)
}
