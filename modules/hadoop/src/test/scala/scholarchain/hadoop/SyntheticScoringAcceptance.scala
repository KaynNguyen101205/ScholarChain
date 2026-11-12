package scholarchain.hadoop

// The test-only accepted scoring set of J10 (work order 5A-HE-J10; the F-17 pattern of human order
// phase-5a/276 section 1, as SD-13 states it in match-scoring-v1 section 9.1 item 3). On the Test
// classpath only, never in main source and never in any configuration file. It holds exactly one
// value: the SHA-256 of the DRAFT match-scoring-v1 bytes, pinned as the Test resource
// decision/match-scoring-v1.draft-2fd7c478.md. It lets SYNTHETIC chains run J10 end to end; the
// evidence-class guard refuses any non-SYNTHETIC input under it. `ScoringAcceptance.Production`
// (main source) holds only the accepted match-scoring-v1 bytes (work order 5A-HE-MS-ACC, human
// order phase-5a/728), never this DRAFT value, and this set never holds the accepted value: the
// live policy file is not accepted here, so SYNTHETIC chains read the DRAFT resource. SD-13 still
// refuses SYNTHETIC input under Production. DecisionChainSpec pins all of this (its accepted-set
// tests), and DecisionPipelineSpec pins the guard (work order 5A-HE-J10-3 corrected the spec name).

/** The test-only accepted scoring set. Synthetic tests pass it to `DecisionPipeline.runWith` only.
  */
object SyntheticScoringAcceptance extends ScoringPolicyAcceptance {

  /** The pinned DRAFT bytes, relative to the Test classpath. */
  val DraftResource: String = "decision/match-scoring-v1.draft-2fd7c478.md"

  /** The SHA-256 of the DRAFT match-scoring-v1 bytes (work order 5A-HE-J10 cites 2fd7c478…). */
  val DraftSha256: String =
    "sha256:2fd7c47806f628e62ad8cbaed6c40e12433e9f202ef7a887ea6a0402e9a0b585"

  val acceptedSha256s: Set[String] = Set(DraftSha256)
}
