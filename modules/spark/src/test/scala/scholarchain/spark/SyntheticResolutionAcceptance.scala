package scholarchain.spark

/** F-17 (human order phase-5a/276 section 1): the test-only accepted-policy set of the Scala 2.12
  * resolution reader. It lives on the Test classpath only and holds exactly one value, the SHA-256
  * of the SYNTHETIC stand-in file `resolution/synthetic-policy-stand-in.txt` of this module's test
  * resources, which says that it is a test stand-in and not a policy. It never holds the SHA-256 of
  * any revision of `researcher-resolution-v1`: neither a DRAFT (`aaf3c621…5265e`, `7c7b8abd…eef6`,
  * `cf75487f…e627` and the others of `DraftPolicyFixture.AllDraftSha256s`) nor the accepted bytes
  * `d537eacd…fe53` (work order 5A-SE-ACC). Only tests pass it, through the
  * `ResolutionReader.openWith` seam; `ResolutionReader.open` always uses
  * `ResolutionAcceptance.Production`.
  */
object SyntheticResolutionAcceptance extends PolicyAcceptance {

  val setName: String = "F-17 test-only set"

  val StandInResource: String = "resolution/synthetic-policy-stand-in.txt"

  val StandInSha256: String =
    "sha256:faebb08e66833f0dc35cd3d5c46c2a38fc8641dc4da48d95577fa229707bcb4f"

  val Accepted: Set[String] = Set(StandInSha256)

  def accepts(policySha256: String): Boolean = Accepted.contains(policySha256)
}
