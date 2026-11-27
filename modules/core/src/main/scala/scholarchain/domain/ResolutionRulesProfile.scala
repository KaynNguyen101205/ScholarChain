package scholarchain.domain

/** Closed version profiles for shared Scala 3/core212 resolution computation. A profile defines
  * contract semantics, never acceptance: the producer and consumer still require their own
  * exact-byte accepted-policy evidence.
  */
sealed abstract class ResolutionRulesProfile(
    val policyVersion: String,
    val completionSchemaVersion: String,
    val candidateSchemaVersion: String,
    val dblpLabels: Set[String],
    val openAlexLabels: Set[String]
) {
  final val producer: String = "ResearcherResolutionJob"
  final val rung2RulesFired: Vector[String] =
    Vector(policyVersion + "/S-4.2", "SOURCE_AUTHOR_KEY")

  final def permitsEvidence(role: ResolutionUpstreamRole, evidenceClass: String): Boolean =
    this match {
      case ResolutionRulesProfile.V1 => true
      case ResolutionRulesProfile.V2 =>
        val expected = role match {
          case ResolutionUpstreamRole.DblpExtract     => "REAL_RAW_EXTRACT"
          case ResolutionUpstreamRole.SourceNormalize => "REAL_API_SAMPLE"
          case _                                      => "REAL_SAMPLE_DERIVED"
        }
        evidenceClass == expected
    }
}

object ResolutionRulesProfile {
  case object V1
      extends ResolutionRulesProfile(
        "researcher-resolution-v1",
        "resolution-run-completion-v1",
        "candidate-run-completion-v1",
        Set("dblp-slice-v1", "dblp-slice-v2"),
        Set("openalex-slice-v1", "openalex-slice-v2")
      )

  case object V2
      extends ResolutionRulesProfile(
        "researcher-resolution-v2",
        "resolution-run-completion-v2",
        "candidate-run-completion-v2",
        Set("dblp-slice-v2"),
        Set("openalex-slice-v1")
      )
}
