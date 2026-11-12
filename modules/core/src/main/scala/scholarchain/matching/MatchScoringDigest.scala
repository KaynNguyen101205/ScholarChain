package scholarchain.matching

import scholarchain.domain._

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// The `inputDigest` of policy `match-scoring-v1` (DRAFT) section 7.1 and the adjudication cache
// identity of policy `llm-adjudication-v1` (DRAFT) section 4. Every function is deterministic and
// timestamp independent: no RunId, clock, score, record text, locale or default charset enters a
// preimage. Framing is IdHash scheme `v1`. Shared source for core (Scala 3) and core212 (Scala 2.12).

/** The shared field writers of both preimages. */
private[matching] object DigestFields {

  /** The decimal count, then per feature in the given (catalog) order: name, status wire token, and
    * the canonical decimal value or the zero-length field when the status is not PRESENT.
    */
  def features(features: Vector[CandidateFeature]): Vector[String] =
    Vector(features.size.toString) ++ features.flatMap { f =>
      Vector(
        f.name,
        f.status.wire,
        if (f.status == FeatureStatus.Present) f.value.map(_.toString).getOrElse("") else ""
      )
    }

  def check(e: Errors, path: String, value: String): Unit =
    if (value == null) e.add(path, "must not be null")
    else if (!Text.isWellFormed(value)) e.add(path, "contains an unpaired surrogate")

  def checkFeatures(e: Errors, features: Vector[CandidateFeature]): Unit =
    if (ResolutionLex.hasNull(features)) e.add("features", "must not be or hold null")
}

/** `inputDigest` (match-scoring-v1 section 7.1): 64 lowercase hex of SHA-256 over
  * `IdHash.preimage("scholarchain.match-scoring-input", "v1", fields)`, with the fields
  *   1. `match-scoring-v1`; 2. `match-thresholds-v1`;
  *   3. `blockingPolicyVersion`, `featureSetVersion` (Dc's candidate entry);
  *   4. `candidateId`, the subject kind token `WORK_WORK` or `MENTION_MENTION`, `leftId`,
  *      `rightId`;
  *   5. the feature count and features (`DigestFields.features`);
  *   6. the count of `exactGroupIds` then each ID; the same for `exactConflictIds`;
  *   7. `adjudicationRef` or the zero-length field; the validated verdict token (`ACCEPT`,
  *      `REJECT`, `ABSTAIN` or `INVALID`) or the zero-length field.
  */
object MatchScoringDigest {

  val Tag: String = "scholarchain.match-scoring-input"
  val SchemeVersion: String = "v1"

  /** The preimage bytes over explicit values. Left only for a null or ill-formed argument or a kind
    * that is not a pair kind; it hashes what it is given.
    */
  def preimage(
      blockingPolicyVersion: String,
      featureSetVersion: String,
      candidateId: String,
      kind: DecisionSubjectKind,
      leftId: String,
      rightId: String,
      features: Vector[CandidateFeature],
      exactGroupIds: Vector[String],
      exactConflictIds: Vector[String],
      adjudicationRef: Option[String],
      verdictToken: Option[String]
  ): Either[Vector[ValidationError], Array[Byte]] = {
    val e = new Errors
    DigestFields.check(e, "blockingPolicyVersion", blockingPolicyVersion)
    DigestFields.check(e, "featureSetVersion", featureSetVersion)
    DigestFields.check(e, "candidateId", candidateId)
    e.when(
      kind == null || !DecisionSubjectKind.isPairKind(kind),
      "subjectKind",
      "must be WORK_WORK or MENTION_MENTION"
    )
    DigestFields.check(e, "leftId", leftId)
    DigestFields.check(e, "rightId", rightId)
    DigestFields.checkFeatures(e, features)
    if (ResolutionLex.hasNull(exactGroupIds)) e.add("exactGroupIds", "must not be or hold null")
    else exactGroupIds.foreach(DigestFields.check(e, "exactGroupIds", _))
    if (ResolutionLex.hasNull(exactConflictIds))
      e.add("exactConflictIds", "must not be or hold null")
    else exactConflictIds.foreach(DigestFields.check(e, "exactConflictIds", _))
    if (ResolutionLex.isNullOption(adjudicationRef)) e.add("adjudicationRef", "null")
    else adjudicationRef.foreach(DigestFields.check(e, "adjudicationRef", _))
    if (ResolutionLex.isNullOption(verdictToken)) e.add("verdictToken", "null")
    else
      verdictToken.foreach(t =>
        e.when(
          RecordedVerdict.fromWire(t).isEmpty,
          "verdictToken",
          "must be ACCEPT, REJECT, ABSTAIN or INVALID"
        )
      )
    val errors = e.result
    if (errors.nonEmpty) Left(errors)
    else {
      val fields =
        Vector(
          MatchScoringLabel.PolicyVersion,
          MatchScoringLabel.ThresholdSetVersion,
          blockingPolicyVersion,
          featureSetVersion,
          candidateId,
          kind.wire,
          leftId,
          rightId
        ) ++ DigestFields.features(features) ++
          Vector(exactGroupIds.size.toString) ++ exactGroupIds ++
          Vector(exactConflictIds.size.toString) ++ exactConflictIds ++
          Vector(adjudicationRef.getOrElse(""), verdictToken.getOrElse(""))
      Right(IdHash.preimage(Tag, SchemeVersion, fields))
    }
  }

  /** The digest over explicit values: 64 lowercase hex. */
  def digest(
      blockingPolicyVersion: String,
      featureSetVersion: String,
      candidateId: String,
      kind: DecisionSubjectKind,
      leftId: String,
      rightId: String,
      features: Vector[CandidateFeature],
      exactGroupIds: Vector[String],
      exactConflictIds: Vector[String],
      adjudicationRef: Option[String],
      verdictToken: Option[String]
  ): Either[Vector[ValidationError], String] =
    preimage(
      blockingPolicyVersion,
      featureSetVersion,
      candidateId,
      kind,
      leftId,
      rightId,
      features,
      exactGroupIds,
      exactConflictIds,
      adjudicationRef,
      verdictToken
    ).map(bytes => IdHash.hex(IdHash.sha256(bytes)))

  /** The decision kind token of a candidate kind: WORK is WORK_WORK, MENTION is MENTION_MENTION. */
  def decisionKind(kind: SourceSubjectKind): Option[DecisionSubjectKind] =
    kind match {
      case SourceSubjectKind.Work    => Some(DecisionSubjectKind.WorkWork)
      case SourceSubjectKind.Mention => Some(DecisionSubjectKind.MentionMention)
      case _                         => None
    }

  /** The digest of a candidate under the Dc labels, with the adjudication of field 7. */
  def forCandidate(
      candidate: MatchCandidate,
      inputs: DecisionInputs,
      adjudicationRef: Option[String],
      verdictToken: Option[String]
  ): Either[Vector[ValidationError], String] =
    decisionKind(candidate.subjectKind) match {
      case None       => Left(Vector(ValidationError("subjectKind", "must be WORK or MENTION")))
      case Some(kind) =>
        digest(
          inputs.blockingPolicyVersion,
          inputs.featureSetVersion,
          candidate.candidateId.value,
          kind,
          candidate.leftId,
          candidate.rightId,
          candidate.features,
          candidate.exactGroupIds.map(_.value),
          candidate.exactConflictIds.map(_.value),
          adjudicationRef,
          verdictToken
        )
    }
}

/** The cache identity of `llm-adjudication-v1` section 4: `inputHash`, `cacheKey` and
  * `adjudicationRef`.
  */
object AdjudicationKeys {

  val InputTag: String = "scholarchain.llm-adjudication-input"
  val CacheTag: String = "scholarchain.llm-adjudication-cache"
  val SchemeVersion: String = "v1"

  /** The `inputHash` preimage over explicit values, fields in order: (1) `candidateId`, the kind
    * token, `leftId`, `rightId`; (2) `blockingPolicyVersion`, `featureSetVersion` from Dc's
    * candidate entry; (3) the feature count and features; (4) `dblpSnapshot`, `openalexSnapshot`;
    * (5) Dc's DBLP_EXTRACT then SOURCE_NORMALIZE `completionSha256`, exactly as Dc records them.
    */
  def inputPreimage(
      candidateId: String,
      kind: DecisionSubjectKind,
      leftId: String,
      rightId: String,
      blockingPolicyVersion: String,
      featureSetVersion: String,
      features: Vector[CandidateFeature],
      dblpSnapshot: String,
      openalexSnapshot: String,
      dblpExtractCompletionSha256: String,
      sourceNormalizeCompletionSha256: String
  ): Either[Vector[ValidationError], Array[Byte]] = {
    val e = new Errors
    DigestFields.check(e, "candidateId", candidateId)
    e.when(
      kind == null || !DecisionSubjectKind.isPairKind(kind),
      "subjectKind",
      "must be WORK_WORK or MENTION_MENTION"
    )
    DigestFields.check(e, "leftId", leftId)
    DigestFields.check(e, "rightId", rightId)
    DigestFields.check(e, "blockingPolicyVersion", blockingPolicyVersion)
    DigestFields.check(e, "featureSetVersion", featureSetVersion)
    DigestFields.checkFeatures(e, features)
    DigestFields.check(e, "dblpSnapshot", dblpSnapshot)
    DigestFields.check(e, "openalexSnapshot", openalexSnapshot)
    DigestFields.check(e, "dblpExtractCompletionSha256", dblpExtractCompletionSha256)
    DigestFields.check(e, "sourceNormalizeCompletionSha256", sourceNormalizeCompletionSha256)
    val errors = e.result
    if (errors.nonEmpty) Left(errors)
    else
      Right(
        IdHash.preimage(
          InputTag,
          SchemeVersion,
          Vector(
            candidateId,
            kind.wire,
            leftId,
            rightId,
            blockingPolicyVersion,
            featureSetVersion
          ) ++
            DigestFields.features(features) ++
            Vector(
              dblpSnapshot,
              openalexSnapshot,
              dblpExtractCompletionSha256,
              sourceNormalizeCompletionSha256
            )
        )
      )
  }

  /** `inputHash` over explicit values: 64 lowercase hex. */
  def inputHash(
      candidateId: String,
      kind: DecisionSubjectKind,
      leftId: String,
      rightId: String,
      blockingPolicyVersion: String,
      featureSetVersion: String,
      features: Vector[CandidateFeature],
      dblpSnapshot: String,
      openalexSnapshot: String,
      dblpExtractCompletionSha256: String,
      sourceNormalizeCompletionSha256: String
  ): Either[Vector[ValidationError], String] =
    inputPreimage(
      candidateId,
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
    ).map(bytes => IdHash.hex(IdHash.sha256(bytes)))

  /** `inputHash` of a candidate under its decision run's Dc values. The labels are Dc's; when the
    * candidate's own labels differ, nothing is computed (CANDIDATE_LABEL_MISMATCH, section 4 field
    * 2, domain note N7).
    */
  def inputHashOf(
      candidate: MatchCandidate,
      inputs: DecisionInputs
  ): Either[MatchingRefusal, String] =
    if (candidate == null || inputs == null) Left(MatchingRefusal.invalid("null argument"))
    else if (
      candidate.blockingPolicyVersion != inputs.blockingPolicyVersion ||
      candidate.featureSetVersion != inputs.featureSetVersion
    )
      Left(
        MatchingRefusal(
          MatchingRefusal.CandidateLabelMismatch,
          "the candidate's blockingPolicyVersion or featureSetVersion differs from Dc's candidate entry"
        )
      )
    else
      MatchScoringDigest.decisionKind(candidate.subjectKind) match {
        case None => Left(MatchingRefusal.invalid("the candidate kind is not WORK or MENTION"))
        case Some(kind) =>
          inputHash(
            candidate.candidateId.value,
            kind,
            candidate.leftId,
            candidate.rightId,
            inputs.blockingPolicyVersion,
            inputs.featureSetVersion,
            candidate.features,
            inputs.dblpSnapshot,
            inputs.openalexSnapshot,
            inputs.dblpExtractCompletionSha256,
            inputs.sourceNormalizeCompletionSha256
          ).left.map(MatchingRefusal.fromErrors(MatchingRefusal.InvalidInput, _))
      }

  /** `cacheKey`: 64 lowercase hex of SHA-256 over `IdHash.preimage("scholarchain.llm-adjudication-
    * cache", "v1", [inputHash, promptVersion, promptSha256 or the zero-length field, modelVersion,
    * llm-adjudication-v1])`. The policy version is the label constant, never a parameter.
    * `promptSha256` is bare 64 lowercase hex: a `sha256:`-prefixed or upper-case form is a Left.
    */
  def cacheKey(
      inputHash: String,
      promptVersion: String,
      promptSha256: Option[String],
      modelVersion: String
  ): Either[Vector[ValidationError], String] = {
    val e = new Errors
    e.when(!ResolutionLex.isHex64(inputHash), "inputHash", "must be 64 lowercase hex")
    e.versionLabel("promptVersion", promptVersion)
    if (ResolutionLex.isNullOption(promptSha256)) e.add("promptSha256", "null")
    else
      promptSha256.foreach(h =>
        e.when(!ResolutionLex.isHex64(h), "promptSha256", "must be 64 lowercase hex, no prefix")
      )
    e.versionLabel("modelVersion", modelVersion)
    val errors = e.result
    if (errors.nonEmpty) Left(errors)
    else
      Right(
        IdHash.hex(
          IdHash.sha256(
            IdHash.preimage(
              CacheTag,
              SchemeVersion,
              Vector(
                inputHash,
                promptVersion,
                promptSha256.getOrElse(""),
                modelVersion,
                LlmAdjudicationLabel.PolicyVersion
              )
            )
          )
        )
      )
  }

  /** `adjudicationRef`: `adj1:` and the first 32 hex characters of `cacheKey`. */
  def adjudicationRef(cacheKey: String): Either[Vector[ValidationError], String] =
    if (!ResolutionLex.isHex64(cacheKey))
      Left(Vector(ValidationError("cacheKey", "must be 64 lowercase hex")))
    else Right(LlmAdjudicationLabel.RefPrefix + cacheKey.substring(0, 32))
}
