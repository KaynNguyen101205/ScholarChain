package scholarchain.matching

import scholarchain.config.MatchingConfig
import scholarchain.domain.{MatchScoringLabel, ValidationError}

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// The configuration check of policy `match-scoring-v1` (DRAFT) section 6, "Configuration", under
// record 619 rulings N1 and N2: the `matching.*` fields may only STATE the label's values. They
// decide nothing, select nothing and change nothing. Shared source for core (Scala 3) and core212
// (Scala 2.12).

object MatchScoringConfig {

  /** The values a configuration must state under `match-scoring-v1` (section 6 table, README
    * example under this label; SD-2 and SD-6). Label constants, never read from configuration.
    */
  val StatedPolicyVersion: String = MatchScoringLabel.PolicyVersion
  val StatedAcceptThreshold: Double = 0.93
  val StatedRejectThreshold: Double = 0.35
  val StatedLlmBandMin: Double = 0.65
  val StatedLlmBandMax: Double = 0.93

  /** The problems of a stated configuration, empty when it states exactly this label's values. Each
    * threshold is compared with `java.lang.Double.compare`, so 0.93 must be the binary64 value of
    * the literal 0.93 (−0.0, NaN and any other value are problems). A problem names the
    * configuration path and the required value, never the stated value. J10 calls this before any
    * write and refuses the run with INVALID_PARAMETER when it is non-empty (hadoop-engineer).
    */
  def statedConfigurationProblems(
      policyVersion: String,
      acceptThreshold: Double,
      rejectThreshold: Double,
      llmBandMin: Double,
      llmBandMax: Double
  ): Vector[ValidationError] = {
    def threshold(path: String, stated: Double, required: Double): Option[ValidationError] =
      if (java.lang.Double.compare(stated, required) == 0) None
      else Some(ValidationError(path, "must state " + required + " under " + StatedPolicyVersion))
    val policy =
      if (policyVersion == StatedPolicyVersion) None
      else Some(ValidationError("matching.policyVersion", "must state " + StatedPolicyVersion))
    (policy.toVector ++
      threshold("matching.acceptThreshold", acceptThreshold, StatedAcceptThreshold) ++
      threshold("matching.rejectThreshold", rejectThreshold, StatedRejectThreshold) ++
      threshold("matching.llmBandMin", llmBandMin, StatedLlmBandMin) ++
      threshold("matching.llmBandMax", llmBandMax, StatedLlmBandMax)).toVector
  }

  /** The same check over a loaded `MatchingConfig` (the blocking bounds are not read). */
  def statedConfigurationProblems(matching: MatchingConfig): Vector[ValidationError] =
    if (matching == null) Vector(ValidationError("matching", "must not be null"))
    else
      statedConfigurationProblems(
        matching.policyVersion,
        matching.acceptThreshold,
        matching.rejectThreshold,
        matching.llmBandMin,
        matching.llmBandMax
      )
}
