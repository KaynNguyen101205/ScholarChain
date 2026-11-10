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
    * `modules/spark` under the same change rule"). Empty while `researcher-resolution-v1` is DRAFT,
    * so no run of a DRAFT label is read.
    *
    * Change rule: only a work order that cites the human acceptance record of exactly the bytes it
    * adds may add a value, and no DRAFT revision's SHA-256 is ever added. The set is a constant: it
    * reads no environment variable, system property, configuration or file.
    */
  object Production extends PolicyAcceptance {

    val setName: String = "ResolutionAcceptance.Production"

    val Accepted: Set[String] = Set.empty

    def accepts(policySha256: String): Boolean =
      policySha256 != null && Accepted.contains(policySha256)
  }
}
