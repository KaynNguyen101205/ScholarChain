package scholarchain.hadoop

// F-17 (human order phase-5a/276 section 1; JOBS.md, "F-17: the test-only accepted-policy set"). The
// test-only accepted-policy set, on the Test classpath only, never in main source and never in any
// configuration file. It holds exactly one value: the SHA-256 of the SYNTHETIC stand-in file
// src/test/resources/resolution/synthetic-policy-stand-in.txt, whose text says that it is a test
// stand-in and not a policy. It never holds the SHA-256 of any revision of researcher-resolution-v1,
// the DRAFT one included, so no code path commits a run under a DRAFT hash.
// ResolutionAcceptanceSpec pins all of this.

/** The test-only accepted set of F-17. Synthetic tests pass it to the `private[hadoop]` seams only.
  */
object SyntheticPolicyAcceptance extends PolicyAcceptance {

  /** The stand-in file, relative to the Test classpath. */
  val StandInResource: String = "resolution/synthetic-policy-stand-in.txt"

  /** The SHA-256 of the stand-in's bytes, written out so that no file, flag or setting supplies it.
    */
  val StandInSha256: String =
    "sha256:5056e9e9ec9e00ce80db016e4bad2b57a68c8a0b34592e89959f2639148409a1"

  val acceptedSha256s: Set[String] = Set(StandInSha256)
}
