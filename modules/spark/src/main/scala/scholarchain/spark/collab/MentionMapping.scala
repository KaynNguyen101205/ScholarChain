package scholarchain.spark.collab

import org.apache.spark.sql.{Dataset, SparkSession}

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
  * mapping must carry label and policyVersion `researcher-resolution-v1` and the accepted policy
  * SHA-256.
  *
  * `contentOrigin` and `contentSha256` bind the mapping's bytes (SP-7, `MappingContent`): a fixture
  * read from a TSV file is `TSV_FILE` with the SHA-256 of exactly the bytes parsed; rows built in
  * memory are `IN_MEMORY` and a resolution run is `RESOLUTION_RUN`, both with no digest. They are
  * distinct from `mappingRunId` and `policySha256`. The defaults (`IN_MEMORY`, no digest) keep
  * every existing eight-argument construction compiling with its original meaning.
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
    contentSha256: Option[String] = None
)

/** The seam between canonical mapping and the graph. The graph job joins these rows to the
  * mention-level input in Spark; it never asks the J09 reader for researcher fields.
  *
  * Implementations:
  *   - `FixtureMappingSource` (src/test only): label `spark-fixture-mapping-v0`, SYNTHETIC.
  *   - `ResolutionMappingSource`: PENDING. It wraps the Phase 5 `ResolutionReader`, which is not in
  *     baseline 234cc8c (human decision 1, record 07). See `MentionMapping.ResolutionPending`.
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

  /** The accepted Phase 5 policy bytes' SHA-256 (record 04, D1). Recorded, not checked here. */
  val ProductionPolicySha256: String =
    "sha256:d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53"

  /** The fixture-only label of human decision 3. */
  val FixtureLabel: String = "spark-fixture-mapping-v0"

  /** Why the real mapping source cannot be bound in this baseline. */
  val ResolutionPending: String =
    "ResolutionMappingSource is PENDING: it needs the Phase 5 ResolutionReader and the " +
      "researcher-resolution-v1 contracts (commits f4771b2 and 6b9f5c9), which are not in " +
      "baseline 234cc8c (record 07, decision 1). Producer: hadoop-engineer (J11 run), semantics " +
      "entity-resolution-engineer."

  /** The label and class checks that need no data. */
  def labelProblem(p: MappingProvenance): Option[String] =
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
      else if (!p.policySha256.contains(ProductionPolicySha256))
        Some(
          "a RESOLUTION mapping must carry the accepted policy SHA-256 " +
            ProductionPolicySha256 + ", got " + p.policySha256.getOrElse("none")
        )
      else if (!p.evidenceClass.startsWith("REAL"))
        Some(
          "a RESOLUTION mapping must carry a real evidence class (REAL_...), got " + p.evidenceClass
        )
      else None
    } else Some("unknown mapping kind " + p.kind)
}
