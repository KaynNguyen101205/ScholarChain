package scholarchain.spark.collab

import org.apache.spark.sql.{Dataset, SparkSession}

import scholarchain.spark.{ResolutionAcceptance, ResolutionAcceptanceV2}

/** One mention-to-researcher decision. `researcherId` is present exactly when `resolution` is
  * ACCEPTED, as in `authorship-v1`.
  */
final case class MappingRow(
    mentionId: String,
    workId: String,
    resolution: String,
    researcherId: Option[String]
)

/** Who produced a mapping, under which policy, bound to which upstream DBLP run.
  *
  * `kind` is FIXTURE or RESOLUTION. A FIXTURE mapping must carry label and policyVersion
  * `spark-fixture-mapping-v0`, no policy SHA-256, and evidence class SYNTHETIC. A RESOLUTION
  * mapping carries the same version-paired resolution label and policyVersion, with a hash in that
  * version's production accepted set. The v2 set holds the one owner-accepted v2 digest
  * (`ResolutionAcceptanceV2.ProductionV2`).
  *
  * `contentOrigin` and `contentSha256` bind the mapping's bytes (SP-7, `MappingContent`): a fixture
  * read from a TSV file is `TSV_FILE` with the SHA-256 of exactly the bytes parsed; rows built in
  * memory are `IN_MEMORY` and a resolution run is `RESOLUTION_RUN`, both with no digest. They are
  * distinct from `mappingRunId` and `policySha256`. The defaults (`IN_MEMORY`, no digest) keep
  * every existing eight-argument construction compiling with its original meaning.
  *
  * `projection` (SP-PROJ-1) is the diagnostics of the `ResolutionMappingProjection` rule that
  * selected the rows, present only on a projected `ResolutionMappingSource`. A run whose mapping
  * carries one publishes manifest revision `collab-graph-run-manifest-v2` with the rule and its
  * counts under `inputs.mapping.projection`; every other run publishes v1 exactly as before. The
  * default (none) keeps every existing construction compiling with its original meaning.
  */
final case class MappingProvenance(
    kind: String,
    label: String,
    policyVersion: String,
    policySha256: Option[String],
    evidenceClass: String,
    mappingRunId: String,
    boundUpstreamRunId: String,
    boundSnapshot: String,
    contentOrigin: String = MappingContent.OriginInMemory,
    contentSha256: Option[String] = None,
    projection: Option[ResolutionMappingProjection.Diagnostics] = None
)

/** The seam between canonical mapping and the graph. The graph job joins these rows to the
  * mention-level input in Spark; it never asks the J09 reader for researcher fields.
  *
  * Implementations:
  *   - `FixtureMappingSource` (src/test only): label `spark-fixture-mapping-v0`, SYNTHETIC.
  *   - `ResolutionMappingSource` (gate G1, phase-06 integration-01 SP-G1-1): the `authorship-v1`
  *     records of one version-paired resolution run read through the Phase 5 `ResolutionReader`,
  *     contentOrigin RESOLUTION_RUN, bound to the run's DBLP_EXTRACT upstream. Its production
  *     wiring is `CollabGraphJob.ProductionResolver`, which projects it onto the J09 export's DBLP
  *     mentions (`ResolutionMappingProjection`, SP-PROJ-1). A RESOLUTION mapping under the
  *     historical fixture rule is still refused by `CollabGraph.build` with
  *     FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED unless a human-authorized narrow real-input test
  *     passes the explicit authorization; it builds under the explicitly selected owner policy
  *     G4-RESOLVED-PAIRS-v0 (SP-G4-1, `IncompleteWorkPolicy`).
  */
trait MentionMapping {
  def provenance: MappingProvenance
  def rows(spark: SparkSession): Dataset[MappingRow]
}

object MentionMapping {

  val KindFixture: String = "FIXTURE"
  val KindResolution: String = "RESOLUTION"

  /** The accepted Phase 5 policy label. Only a RESOLUTION mapping may carry it. */
  val ProductionPolicyLabel: String = "researcher-resolution-v1"

  /** A distinct successor label; never admitted through the v1 accepted set. */
  val ProductionPolicyLabelV2: String = "researcher-resolution-v2"

  /** What `ProductionPolicySha256` is when the accepted set is empty. It is not in the hash form of
    * policy section 2.1, so `ResolutionAcceptance.Production` (hash-form values only) never accepts
    * it and `labelProblem` refuses a mapping that carries it. Declared before the values below that
    * use it, so it is set when they initialize.
    */
  val NoAcceptedPolicySha256: String = "(none accepted)"

  /** The accepted Phase 5 policy bytes' SHA-256 (record 04, D1), read from the one pinned set
    * `ResolutionAcceptance.Production` (today exactly one value, `sha256:d537eacd…fe53`) rather
    * than a second copy of the literal: F-17 (`ResolutionAcceptanceSpec`) allows the accepted
    * digest in `ResolutionAcceptance` alone among main sources and classes. It is the least value
    * of the set in sorted order, or `NoAcceptedPolicySha256` when the set is empty, so this object
    * initializes whatever the set holds (SP-G1-2, CR-G1-1 finding 2). `labelProblem` checks
    * membership in the set, never equality with this value; `ResolutionMappingSource` copies the
    * value the reader's acceptance check accepted, never this constant.
    */
  val ProductionPolicySha256: String = leastAccepted(ResolutionAcceptance.Production.Accepted)

  /** The whole production accepted set, rendered deterministically (see `renderAccepted`), for
    * refusal messages.
    */
  val ProductionAcceptedRendered: String = renderAccepted(ResolutionAcceptance.Production.Accepted)

  /** The least value of an accepted set in sorted order; `NoAcceptedPolicySha256` when it is empty.
    * Never throws.
    */
  def leastAccepted(accepted: Set[String]): String =
    accepted.toVector.sorted.headOption.getOrElse(NoAcceptedPolicySha256)

  /** An accepted set for people: every value, sorted and joined by ", "; `NoAcceptedPolicySha256`
    * when it is empty. The same set always renders the same text, whatever its iteration order.
    */
  def renderAccepted(accepted: Set[String]): String =
    if (accepted.isEmpty) NoAcceptedPolicySha256 else accepted.toVector.sorted.mkString(", ")

  /** The fixture-only label of human decision 3. */
  val FixtureLabel: String = "spark-fixture-mapping-v0"

  /** What the production resolver needs to open the real mapping source (used in the
    * MAPPING_SOURCE_UNAVAILABLE refusal when an argument is missing). The name is historical: the
    * source is no longer pending, only its arguments can be.
    */
  val ResolutionPending: String =
    "ResolutionMappingSource needs a published researcher-resolution-v1 run (J11; producer " +
      "hadoop-engineer, semantics entity-resolution-engineer): --resolution-run <J11 run dir>, " +
      "--resolution-run-id <the J11 run's own runId> and --resolution-snapshot <the J11 run's own " +
      "(composite) snapshot>. The export is bound through the run's DBLP_EXTRACT upstream, never " +
      "through the J11 snapshot."

  /** The label and class checks that need no data. A RESOLUTION mapping's policy SHA-256 must be a
    * member of its version-paired production set; the historical v1 registry stays unchanged.
    */
  def labelProblem(p: MappingProvenance): Option[String] =
    if (p.kind == KindResolution && p.label == ProductionPolicyLabelV2) labelProblemV2(p)
    else
      labelProblemUnder(
        p,
        ResolutionAcceptance.Production.setName,
        ResolutionAcceptance.Production.accepts,
        ProductionAcceptedRendered
      )

  /** V2 has its own exact label/class and its own production acceptance holder. The legacy test
    * seam below remains v1-only and cannot substitute an accepted set for this branch.
    */
  private def labelProblemV2(p: MappingProvenance): Option[String] =
    if (p.policyVersion != ProductionPolicyLabelV2)
      Some("a v2 RESOLUTION mapping must carry policyVersion " + ProductionPolicyLabelV2)
    else if (!p.policySha256.exists(ResolutionAcceptanceV2.ProductionV2.accepts))
      Some("a v2 RESOLUTION mapping must carry a policy SHA-256 in its own accepted set")
    else if (p.evidenceClass != "REAL_SAMPLE_DERIVED")
      Some("a v2 RESOLUTION mapping must carry evidence class REAL_SAMPLE_DERIVED")
    else None

  /** `labelProblem` against a given acceptance: `accepts` decides membership, and `setName` and
    * `acceptedRendered` only name the set in the message. Production passes
    * `ResolutionAcceptance.Production` alone (`labelProblem`); tests pass other sets, for example
    * an empty one.
    */
  private[collab] def labelProblemUnder(
      p: MappingProvenance,
      setName: String,
      accepts: String => Boolean,
      acceptedRendered: String
  ): Option[String] =
    if (p.kind == KindFixture) {
      if (p.label != FixtureLabel)
        Some("a FIXTURE mapping must carry the label " + FixtureLabel + ", got " + p.label)
      else if (p.policyVersion != FixtureLabel)
        Some(
          "a FIXTURE mapping must carry the policyVersion " + FixtureLabel + ", got " +
            p.policyVersion
        )
      else if (p.policySha256.isDefined)
        Some("a FIXTURE mapping carries no policy SHA-256, got " + p.policySha256.get)
      else if (p.evidenceClass != "SYNTHETIC")
        Some("a FIXTURE mapping must be evidence class SYNTHETIC, got " + p.evidenceClass)
      else None
    } else if (p.kind == KindResolution) {
      if (p.label != ProductionPolicyLabel)
        Some(
          "a RESOLUTION mapping must carry the label " + ProductionPolicyLabel + ", got " +
            p.label
        )
      else if (p.policyVersion != ProductionPolicyLabel)
        Some(
          "a RESOLUTION mapping must carry the policyVersion " + ProductionPolicyLabel +
            ", got " + p.policyVersion
        )
      else if (!p.policySha256.exists(accepts))
        Some(
          "a RESOLUTION mapping must carry an accepted policy SHA-256 (" + setName + ": " +
            acceptedRendered + "), got " + p.policySha256.getOrElse("none")
        )
      else if (!p.evidenceClass.startsWith("REAL"))
        Some(
          "a RESOLUTION mapping must carry a real evidence class (REAL_...), got " + p.evidenceClass
        )
      else None
    } else Some("unknown mapping kind " + p.kind)
}
