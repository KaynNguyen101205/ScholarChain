package scholarchain.rag.runtime

/** Label carried by every Phase 9 local fake and fixture output. */
val SyntheticFixtureLabel: String = "SYNTHETIC_FIXTURE"

/** The one fixture this slice reads: record 002 revision 7, encoded under
  * `modules/rag/src/main/resources/runtime/p9-l1-runtime-fixture-v1/`.
  */
val FixtureName: String = "p9-l1-runtime-fixture-v1"

/** Versions of every prompt, schema and component this slice writes into an audit or a trace. */
object RuntimeVersions {
  val plannerVersion: String = "p9-query-planner-v2"
  val resolverVersion: String = "p9-researcher-resolver-v1"
  val verifierVersion: String = "p9-claim-verification-v2"
  val promptVersion: String = "answer-synthesis-v2"
  val plannerDescriptionVersion: String = "query-planner-v2"
  val verifierDescriptionVersion: String = "claim-verification-v2"
  val candidateSchemaVersion: String = "p9-synthesis-candidates-v2"
  val auditSchemaVersion: String = "p9-query-audit-v2"
  val traceSchemaVersion: String = "p9-runtime-trace-v2"

  /** Shown to people. A fake response is never a provider execution. */
  val fakeModelDisplay: String = "fake-synthesis-v1 (SYNTHETIC_FIXTURE)"

  /** The same identity as a core version label (letters, digits, '.', '_', '-'). */
  val fakeModelVersionLabel: String = "fake-synthesis-v1.SYNTHETIC_FIXTURE"
}
