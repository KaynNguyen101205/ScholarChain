package scholarchain.matching

import scholarchain.domain._

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// The decision-run inputs that policies `match-scoring-v1` and `llm-adjudication-v1` (both DRAFT)
// read from Dc (`decision-run-completion-v1`). J10 knows these values before it writes Dc, so the
// scoring functions take them as one small value; `fromCompletion` reads them from a written Dc.
// Shared source for core (Scala 3) and core212 (Scala 2.12).

/** Why a matching function produced nothing. `code` is a stable token; J10 reports every one as
  * INTEGRITY `DECISION_NOT_PRODUCED` (match-scoring-v1 section 9). `detail` names fields, never
  * record text.
  */
final case class MatchingRefusal(code: String, detail: String) {
  override def toString: String = code + ": " + detail
}

object MatchingRefusal {

  /** The Dc label pair is not (blocking-key-v1, candidate-features-v1) (section 0). */
  val UnsupportedFeatureSet: String = "UNSUPPORTED_FEATURE_SET"

  /** The candidate's labels differ from Dc's candidate entry (section 0, domain note N7). */
  val CandidateLabelMismatch: String = "CANDIDATE_LABEL_MISMATCH"

  /** The feature list is not exactly the catalog, or a status is not allowed (section 0.1). */
  val InvalidFeatureList: String = "INVALID_FEATURE_LIST"

  /** A null, malformed or otherwise unusable argument. */
  val InvalidInput: String = "INVALID_INPUT"

  /** A stub ref that does not recompute, or a decision that is not a stub band decision
    * (llm-adjudication-v1 section 4, "Resolving a ref").
    */
  val StubRefMismatch: String = "STUB_REF_MISMATCH"
  val NotAStubDecision: String = "NOT_A_STUB_DECISION"

  /** The decision record could not be built (a contract rule of `match-decision-v2`). */
  val DecisionNotBuilt: String = "DECISION_NOT_BUILT"

  def invalid(detail: String): MatchingRefusal = MatchingRefusal(InvalidInput, detail)

  def fromErrors(code: String, errors: Vector[ValidationError]): MatchingRefusal =
    MatchingRefusal(code, errors.map(_.toString).mkString("; "))
}

/** The values of one decision run's Dc that the decision and the adjudication key read:
  *   - `dblpSnapshot` and `openalexSnapshot`: the snapshots of Dc's DBLP_EXTRACT and
  *     SOURCE_NORMALIZE entries (match-scoring-v1 section 7);
  *   - `blockingPolicyVersion` and `featureSetVersion`: Dc's `candidate` entry (section 0, N7);
  *   - `dblpExtractCompletionSha256` and `sourceNormalizeCompletionSha256`: the `completionSha256`
  *     of Dc's DBLP_EXTRACT and SOURCE_NORMALIZE entries, exactly as Dc records them (`sha256:` and
  *     64 lowercase hex; llm-adjudication-v1 section 4 field 5).
  */
sealed abstract case class DecisionInputs(
    dblpSnapshot: String,
    openalexSnapshot: String,
    blockingPolicyVersion: String,
    featureSetVersion: String,
    dblpExtractCompletionSha256: String,
    sourceNormalizeCompletionSha256: String
)

object DecisionInputs {

  def create(
      dblpSnapshot: String,
      openalexSnapshot: String,
      blockingPolicyVersion: String,
      featureSetVersion: String,
      dblpExtractCompletionSha256: String,
      sourceNormalizeCompletionSha256: String
  ): Either[Vector[ValidationError], DecisionInputs] =
    Validated.build[DecisionInputs](
      new DecisionInputs(
        dblpSnapshot,
        openalexSnapshot,
        blockingPolicyVersion,
        featureSetVersion,
        dblpExtractCompletionSha256,
        sourceNormalizeCompletionSha256
      ) {}
    )(validate)

  def validate(v: DecisionInputs): Vector[ValidationError] = {
    val e = new Errors
    e.token("dblpSnapshot", v.dblpSnapshot)
    e.token("openalexSnapshot", v.openalexSnapshot)
    e.versionLabel("blockingPolicyVersion", v.blockingPolicyVersion)
    e.versionLabel("featureSetVersion", v.featureSetVersion)
    e.textHash("dblpExtractCompletionSha256", v.dblpExtractCompletionSha256)
    e.textHash("sourceNormalizeCompletionSha256", v.sourceNormalizeCompletionSha256)
    e.result
  }

  /** The values of a written Dc. */
  def fromCompletion(dc: DecisionRunCompletion): Either[Vector[ValidationError], DecisionInputs] =
    if (dc == null) Left(Vector(ValidationError("$", "the completion must not be null")))
    else {
      def role(r: DcRole): Either[Vector[ValidationError], DcRoleEntry] =
        dc.upstreams
          .find(_.role == r)
          .toRight(Vector(ValidationError("upstreams", "has no " + r.wire + " entry")))
      for {
        dblp <- role(DcRole.DblpExtract)
        source <- role(DcRole.SourceNormalize)
        inputs <- create(
          dblp.snapshot,
          source.snapshot,
          dc.candidate.blockingPolicyVersion,
          dc.candidate.featureSetVersion,
          dblp.completionSha256,
          source.completionSha256
        )
      } yield inputs
    }
}
