package scholarchain.hadoop

import java.nio.file.{Files, Path}

// Work order 5A-HE-ACC (human order phase-5a/556 section 2; acceptance record
// docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md, "Consequences"): every
// DRAFT and unaccepted-hash refusal regression reads this pinned DRAFT fixture, not the live policy
// file, which is accepted. The fixture holds the exact bytes of the final DRAFT revision of
// `researcher-resolution-v1`; `ResolutionAcceptanceSpec` asserts its SHA-256, so it cannot drift.
// Test classpath only. SYNTHETIC test input: it is not a policy any run may be accepted under.
object DraftPolicyFixture {

  /** The fixture, relative to the Test classpath. */
  val Resource: String = "resolution/researcher-resolution-v1.draft-cf75487f.md"

  /** The fixture on disk. */
  val File: Path =
    DblpTestSupport.repositoryRoot.resolve("modules/hadoop/src/test/resources/" + Resource)

  /** The SHA-256 of the fixture's bytes: the final DRAFT revision (A17d) of the policy. */
  val Sha256: String =
    "sha256:cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627"

  /** The SHA-256 of the policy file at commit `4aec975` (HEAD for this order): the A16 DRAFT. */
  val A16Sha256: String =
    "sha256:7c7b8abdfecef00c14e4a2a39c68ab5f73d61778854344042a9ef862ff17eef6"

  /** Every DRAFT revision of the policy this module has pinned (JOBS.md, J10 and J11 header). */
  val AllDraftSha256s: Vector[String] = Vector(
    "sha256:aaf3c621a68e7154af72764f4642442cf18c192b6d7442344f6278c6c8e5265e",
    A16Sha256,
    "sha256:b70802e658697268c928433f0791916cab3bfd8a4a6decd70c5df41a24bc5d87",
    "sha256:e59ddbe534cea75292c4525b1b3f8c5938a6072b8b9e57321fe4f1809a60f45d",
    Sha256
  )

  /** The accepted SHA-256 (the human acceptance record). Written out here, independently of main.
    */
  val AcceptedSha256: String =
    "sha256:d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53"

  def bytes: Array[Byte] = Files.readAllBytes(File)

  /** The fixture as read from the Test classpath. */
  def classpathBytes: Array[Byte] = {
    val in = getClass.getClassLoader.getResourceAsStream(Resource)
    assert(in != null, "the DRAFT fixture is on the Test classpath")
    try in.readAllBytes()
    finally in.close()
  }
}
