package scholarchain.spark

import java.nio.file.{Files, Path, Paths}

/** The pinned DRAFT policy fixture of the Scala 2.12 reader's tests (work order 5A-SE-ACC; human
  * order phase-5a/556 section 2; acceptance record
  * `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md`, "Consequences").
  *
  * The live policy file is accepted, so every DRAFT and unaccepted-hash refusal regression of this
  * module reads this fixture instead: the exact bytes of the final DRAFT revision of
  * `researcher-resolution-v1` (A17d, `cf75487f…e627`). `Sha256` is the value the regressions name;
  * it is computed from the fixture's bytes on the Test classpath and must equal the pinned literal
  * `PinnedSha256`, so the fixture cannot drift. Test classpath only. SYNTHETIC test input: it is
  * not a policy any run may be read under.
  */
object DraftPolicyFixture {

  /** The fixture, relative to the Test classpath. */
  val Resource: String = "resolution/researcher-resolution-v1.draft-cf75487f.md"

  /** The pinned SHA-256 of the fixture's bytes: the final DRAFT revision (A17d) of the policy. */
  val PinnedSha256: String =
    "sha256:cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627"

  /** The SHA-256 of the policy file at commit `4aec975` (HEAD for this order): the A16 DRAFT. */
  val A16Sha256: String =
    "sha256:7c7b8abdfecef00c14e4a2a39c68ab5f73d61778854344042a9ef862ff17eef6"

  /** The DRAFT revision approved as the implementation specification (human order 276). */
  val ImplementationSpecSha256: String =
    "sha256:aaf3c621a68e7154af72764f4642442cf18c192b6d7442344f6278c6c8e5265e"

  /** Every DRAFT revision of the policy named by this module or by `modules/hadoop`'s pins. */
  val AllDraftSha256s: Vector[String] = Vector(
    ImplementationSpecSha256,
    A16Sha256,
    "sha256:b70802e658697268c928433f0791916cab3bfd8a4a6decd70c5df41a24bc5d87",
    "sha256:e59ddbe534cea75292c4525b1b3f8c5938a6072b8b9e57321fe4f1809a60f45d",
    PinnedSha256
  )

  /** The accepted SHA-256 (the human acceptance record), written out here independently of main.
    */
  val AcceptedSha256: String =
    "sha256:d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53"

  /** The fixture on the Test classpath. */
  def path: Path = {
    val url = getClass.getResource("/" + Resource)
    require(url != null, "the DRAFT fixture is not on the test classpath")
    Paths.get(url.toURI)
  }

  /** The fixture's bytes, read from the Test classpath. */
  def bytes: Array[Byte] = Files.readAllBytes(path)

  /** The fixture in this module's source tree. */
  def sourceFile: Path = ResolutionRunFixture.moduleRoot.resolve("src/test/resources/" + Resource)

  /** The SHA-256, in the reader's hash form, of the fixture's bytes as read; it must be the pin. */
  lazy val Sha256: String = {
    val read = ResolutionRunFixture.sha(bytes)
    require(read == PinnedSha256, "the DRAFT fixture hashes to " + read + ", not " + PinnedSha256)
    read
  }
}
