package scholarchain.spark

/** Which `policySha256` values the Scala 2.12 resolution reader accepts (policy
  * `researcher-resolution-v1` section 7.6, reader check (b)).
  *
  * Main source defines this trait and `ResolutionAcceptance.Production` only. The F-17 test-only
  * set (human order phase-5a/276 section 1) lives in `modules/spark/src/test/scala`, on the Test
  * classpath only, and main source cannot name it because sbt compiles main without that classpath.
  *
  * Two abstract members, so the trait is not a single-abstract-method type and no function literal
  * converts to it (record 349 finding 2): every implementation is a named or anonymous class, which
  * compiles to its own class file, and `ResolutionAcceptanceSpec` finds every main one.
  */
trait PolicyAcceptance extends Serializable {

  /** What the set is, for people only (for example in a test's message). */
  def setName: String

  /** True exactly when `policySha256`, in the hash form of policy section 2.1, is accepted. */
  def accepts(policySha256: String): Boolean
}

object ResolutionAcceptance {

  /** ACC as pinned in `modules/spark` (policy section 7.6: "with its accepted set pinned in
    * `modules/spark` under the same change rule"). Since work order 5A-SE-ACC (human order
    * phase-5a/556 section 2) it holds exactly the SHA-256 of the `researcher-resolution-v1` bytes
    * that the human acceptance record
    * `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md` accepts, in the
    * hash form the reader compares (`sha256:` and 64 lower-case hex digits, the form of
    * `policySha256` in `resolution-run-completion-v1`); until then it was empty. It holds no DRAFT
    * revision's SHA-256, so no run of a DRAFT label is read. Accepting this policy accepts no
    * scoring policy.
    *
    * Change rule: only a work order that cites the human acceptance record of exactly the bytes it
    * adds may add a value, and no DRAFT revision's SHA-256 is ever added. The set is a constant: it
    * reads no flag, environment variable, system property, configuration or file.
    */
  object Production extends PolicyAcceptance {

    val setName: String = "ResolutionAcceptance.Production"

    val Accepted: Set[String] = Set(
      // The accepted bytes of researcher-resolution-v1 (acceptance record above).
      "sha256:d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53"
    )

    def accepts(policySha256: String): Boolean =
      policySha256 != null && Accepted.contains(policySha256)
  }
}
