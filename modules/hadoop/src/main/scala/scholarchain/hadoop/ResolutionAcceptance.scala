package scholarchain.hadoop

import scholarchain.domain.IdHash

// Phase 5A, obligation 4, plan I2a (JOBS.md, "F-17: the test-only accepted-policy set"). ACC of policy
// `researcher-resolution-v1` (RR), section 2.2 and X-9: the accepted set of policy SHA-256 values,
// pinned here in main source. Since work order 5A-HE-ACC (human order phase-5a/556 section 2) it
// holds exactly the SHA-256 of the RR bytes that the human acceptance record
// docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md accepts; until then it
// was empty. Only a work order that cites the human acceptance record of exactly the bytes it adds
// may change it, and no DRAFT revision's SHA-256 is ever added. Nothing here reads a flag, an
// environment variable, a system property or a configuration member: the accepted set is a
// constant of this source.

/** The job names of J11, the resolution run, in run order (JOBS.md, "The `jobs` member of both
  * completions"). Until the order that implements J11's computation adds earlier internal jobs, the
  * list is `[ResearcherResolutionJob]`. `ResolutionPipeline.JobNames`, when that driver exists, is
  * this value. `PublicationGate.open` refuses each of them.
  */
object ResolutionJobNames {
  val Resolution: String = "ResearcherResolutionJob"
  val All: Vector[String] = Vector(Resolution)
}

/** An accepted-policy set. Main source defines this trait and `ResolutionAcceptance.Production`
  * only; the J11 driver and gate take one as a `private[hadoop]` parameter on their F-17 seams
  * (`runWith`, `openResolutionWith`), and their public entry points use `Production`.
  */
trait PolicyAcceptance {

  /** The accepted SHA-256 values, each `sha256:` and 64 lowercase hex characters. */
  def acceptedSha256s: Set[String]

  final def accepts(policySha256: String): Boolean = acceptedSha256s.contains(policySha256)
}

object ResolutionAcceptance {

  /** ACC: exactly the SHA-256 of the RR bytes accepted by the human acceptance record
    * `docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md` (human order
    * phase-5a/556 section 2; work order 5A-HE-ACC). It holds no DRAFT revision's SHA-256. Accepting
    * RR accepts no scoring policy: RR makes no pairwise decision.
    */
  object Production extends PolicyAcceptance {
    val acceptedSha256s: Set[String] = Set(
      // The accepted bytes of researcher-resolution-v1 (acceptance record above).
      "sha256:d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53"
    )
  }

  /** The SHA-256 of a policy file's exact bytes, in RR's one hash form (section 2.1, "Hash forms"):
    * the value X-9 checks, the header records and RRC `policySha256` carries. The Status row is
    * never read.
    */
  def policySha256(policyBytes: Array[Byte]): String =
    "sha256:" + IdHash.hex(IdHash.sha256(policyBytes))

  /** The policy clause of X-9 (RR section 11): true when the SHA-256 is not in `acceptance`. The
    * other clauses of X-9 (the identity options and `maxClusterMembers` of CFG) are the rule
    * function's, in modules/core, a later order.
    */
  def policyClauseHolds(policySha256: String, acceptance: PolicyAcceptance): Boolean =
    !acceptance.accepts(policySha256)

  /** The same, on the policy file's bytes as read once by the run. */
  def policyClauseHoldsFor(policyBytes: Array[Byte], acceptance: PolicyAcceptance): Boolean =
    policyClauseHolds(policySha256(policyBytes), acceptance)
}
