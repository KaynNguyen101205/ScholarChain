package scholarchain.spark.collab

/** Spark-local flat rows and settings of the temporal collaboration graph (Phase 6 local
  * preparation, PHASE-06-LOCAL-PREP-01). Scala 2.12, `core212` only.
  *
  * No core record is shuffled here: every input is projected into these flat rows first, and every
  * output is a DataFrame of primitive columns. The output schemas are Spark-local and labelled
  * `collab-metrics-v0` DRAFT. They are not published `modules/core` contracts; a Phase 7 consumer
  * needs a domain-engineer contract first.
  */
object CollabModel {

  /** The Spark-local output schema label. DRAFT, not a published contract. */
  val MetricVersion: String = "collab-metrics-v0"

  /** The policy label folded into every `ce1` coauthor edge ID. */
  val EdgePolicyVersion: String = "collab-graph-v0"

  /** v0 work canonicalization: the canonical work is the J09 workId itself. No work-merge contract
    * (`work-link-v1`) is published, so duplicate source works are NOT merged.
    */
  val WorkCanonicalizer: String = "identity-v0"

  /** The fixture incomplete-work rule (record 21, superseding FX-COMPLETE-WORK-0 of record 08; the
    * w1-w7 results under -0 and -1 are identical). Fixture and local preparation only.
    */
  val IncompleteWorkRule: String = "FX-COMPLETE-WORK-1"
  val IncompleteWorkRuleStatus: String =
    "FIXTURE_RULE_SELECTED_BY_CONTINUATION_2026-11-13 (record 21); NOT_ACCEPTED_REAL_DATA_POLICY; " +
      "real rule PENDING (D4, entity-resolution-engineer)"

  /** R1: a work with >= 1 integrity-rejected mention row (YEAR_MISMATCH, CONFLICTING_MENTION_ROWS,
    * ...). Named apart from the mapping class REJECTED.
    */
  val ExclusionIntegrity: String = "INCOMPLETE_INTEGRITY_REJECTED_MENTION"

  /** R2: one reason per non-ACCEPTED mapping class. UNRESOLVED keeps the record 08 / 13 reason. */
  val ExclusionIncomplete: String = "INCOMPLETE_UNRESOLVED_MENTION"
  val ExclusionConflict: String = "INCOMPLETE_CONFLICT_MENTION"
  val ExclusionMappingRejected: String = "INCOMPLETE_MAPPING_REJECTED_MENTION"
  val ExclusionUncovered: String = "INCOMPLETE_UNCOVERED_MENTION"

  /** Mapping class -> (exclusion reason, per-work count column, per-work mention-ID column), in
    * precedence order (R4).
    */
  val NonAcceptedClasses: Vector[(String, String, String, String)] = Vector(
    ("UNRESOLVED", ExclusionIncomplete, "unresolvedMentionCount", "unresolvedMentionIds"),
    ("CONFLICT", ExclusionConflict, "conflictMentionCount", "conflictMentionIds"),
    (
      "REJECTED",
      ExclusionMappingRejected,
      "mappingRejectedMentionCount",
      "mappingRejectedMentionIds"
    ),
    ("UNCOVERED", ExclusionUncovered, "uncoveredMentionCount", "uncoveredMentionIds")
  )

  /** R3: a work with no author-mention row. */
  val ExclusionNoMentions: String = "NO_AUTHOR_MENTIONS"

  /** Every exclusion reason, in precedence order (R4). */
  val ExclusionReasons: Vector[String] =
    (ExclusionIntegrity +: NonAcceptedClasses.map(_._2)) :+ ExclusionNoMentions

  val IncompleteWorkRuleDetail: String =
    "FX-COMPLETE-WORK-1 (fixture rule, not accepted real-data policy). R1: a work with >= 1 " +
      "integrity-rejected mention row (counted as rows, a row with a null mention ID included) is " +
      "excluded entirely (INCOMPLETE_INTEGRITY_REJECTED_MENTION). " +
      "R2: a work with >= 1 mention whose mapping is not ACCEPTED is excluded entirely " +
      "(UNRESOLVED: INCOMPLETE_UNRESOLVED_MENTION; CONFLICT: INCOMPLETE_CONFLICT_MENTION; REJECTED: " +
      "INCOMPLETE_MAPPING_REJECTED_MENTION; UNCOVERED: INCOMPLETE_UNCOVERED_MENTION). R3: a work with " +
      "no author-mention rows is excluded as NO_AUTHOR_MENTIONS. R4: the primary reason " +
      "(exclusionReason) is the first applicable in the order integrity, unresolved, conflict, " +
      "mapping-rejected, uncovered, no mentions. R5: every applicable reason is kept " +
      "(exclusionReasons, in precedence order) with the affected mention IDs per reason and the " +
      "per-class counts; evidence rows stay in mention-evidence and rejected-records. R6: a valid " +
      "single-author work by an accepted researcher is INCLUDED and its researcher is a node, even " +
      "when isolated."

  /** Integration stamping (record 22). Every gate is open in this baseline. */
  val OpenGates: Vector[String] = Vector("G1", "G2", "G3", "G4", "G5", "G6")
  val WorkCanonicalization: String = "IDENTITY_V0_NO_ACCEPTED_WORK_LINK"
  val NarrowRealInputLimitations: Vector[String] = Vector(
    "DBLP-identity works: no accepted work deduplication (G3 open)",
    "incomplete works handled by the fixture rule FX-COMPLETE-WORK-1, not an accepted policy (G4 open)",
    "Spark-local DRAFT output schemas collab-metrics-v0 (G5 open)",
    "local execution only (G6 open)",
    "narrow real-input test: never canonical, integrated or accepted analytics"
  )

  val NodeInclusionRule: String =
    "researcher r is a node of window w iff r has >= 1 canonical authorship on an included work " +
      "whose year lies in w; a researcher with only solo works is a node of degree 0; unresolved " +
      "mentions are never nodes"

  val WindowSemantics: String =
    "closed interval [startYear, endYear] on the work year; a work with no year is in no window " +
      "and is counted in the manifest"

  val SummaryVersion: String = "collab-summary-v0-PROPOSAL"

  // Resolution values of a mapping row. ACCEPTED rows carry a researcher; the others do not.
  val Accepted: String = "ACCEPTED"
  val Resolutions: Vector[String] =
    Vector(Accepted, "UNRESOLVED", "CONFLICT", "REJECTED", "UNCOVERED")

  // Path statuses. The three graph cases stay distinct (record 02).
  val Reachable: String = "REACHABLE"
  val Unreachable: String = "UNREACHABLE"
  val MissingResearcher: String = "MISSING_RESEARCHER"
  val BeyondMaxDepth: String = "BEYOND_MAX_DEPTH"

  // Bridge-row statuses.
  val BridgeOk: String = "OK"
  val BridgeIsolate: String = "ISOLATE"
  val BridgeUnassigned: String = "UNASSIGNED"

  val PartitionSupplied: String = "SUPPLIED"
  val PartitionDetected: String = "DETECTED"

  // Rejected-record reasons (integrity violations; the run continues without the record).
  val RejectConflictingWork: String = "CONFLICTING_WORK_ROWS"
  val RejectInvalidWorkId: String = "INVALID_WORK_ID"
  val RejectInvalidYear: String = "INVALID_YEAR"
  val RejectInvalidMentionId: String = "INVALID_MENTION_ID"
  val RejectConflictingMention: String = "CONFLICTING_MENTION_ROWS"
  val RejectInvalidPosition: String = "INVALID_POSITION"
  val RejectDanglingWork: String = "DANGLING_WORK"
  val RejectYearMismatch: String = "YEAR_MISMATCH"
  val RejectSelfPair: String = "SELF_PAIR"
  val RejectDanglingMention: String = "DANGLING_MENTION"

  val RejectReasons: Vector[String] = Vector(
    RejectConflictingWork,
    RejectInvalidWorkId,
    RejectInvalidYear,
    RejectInvalidMentionId,
    RejectConflictingMention,
    RejectInvalidPosition,
    RejectDanglingWork,
    RejectYearMismatch,
    RejectSelfPair,
    RejectDanglingMention
  )

  val MinYear: Int = 1000
  val MaxYear: Int = 9999
}

/** One input work. `year` None is valid and puts the work in no window. */
final case class WorkIn(
    workId: String,
    year: Option[Int],
    source: String,
    sourceRecordId: String,
    upstreamRunId: String,
    upstreamPolicyVersion: String
)

/** One input author mention of one work (mention level, no researcher). */
final case class MentionIn(
    workId: String,
    mentionId: String,
    position: Int,
    year: Option[Int],
    sourceRecordId: String,
    upstreamRunId: String
)

/** One input mention pair (J08/J09 `pairs`), any endpoint order. Used only for the cross-check. */
final case class MentionPairIn(
    workId: String,
    mentionIdA: String,
    mentionIdB: String,
    year: Option[Int]
)

/** Where the input came from. Recorded in the run manifest. */
final case class InputProvenance(
    kind: String,
    root: Option[String],
    manifestSha256: Option[String],
    exportRunId: Option[String],
    upstreamRunId: String,
    snapshot: String,
    source: String,
    evidenceClass: String,
    exportPolicyVersion: Option[String],
    upstreamPolicyVersion: String,
    workUniverse: String
)

object InputProvenance {
  val KindJ09Export: String = "J09_EXPORT"
  val KindFlatSynthetic: String = "FLAT_SYNTHETIC"
}

/** The flat input of one graph run. `pairs` is optional; when present it is cross-checked. */
final case class CollabInput(
    works: org.apache.spark.sql.Dataset[WorkIn],
    mentions: org.apache.spark.sql.Dataset[MentionIn],
    pairs: Option[org.apache.spark.sql.Dataset[MentionPairIn]],
    provenance: InputProvenance
)

/** A closed year interval. */
final case class TimeWindowSpec(startYear: Int, endYear: Int) {
  def id: String = startYear.toString + "-" + endYear.toString
}

object TimeWindowSpec {

  /** Parses `2020-2021`. */
  def parse(text: String): Either[String, TimeWindowSpec] = {
    val parts = text.trim.split("-", -1)
    if (parts.length != 2) Left("window must be <start>-<end>: " + text)
    else
      try Right(TimeWindowSpec(parts(0).toInt, parts(1).toInt))
      catch { case _: NumberFormatException => Left("window years must be integers: " + text) }
  }
}

/** A selected shortest-path query. Endpoints are any strings; a non-node is MISSING_RESEARCHER. */
final case class PathQuery(source: String, target: String)

/** An externally supplied partition, used only for supplied-partition bridge metrics. It is never
  * described as discovered.
  */
final case class SuppliedPartition(label: String, memberships: Vector[(String, String)])

/** Weighted label propagation settings. */
final case class LpaParams(seed: Long, maxIterations: Int)

/** Earlier and later windows of one temporal comparison. */
final case class WindowComparison(earlier: TimeWindowSpec, later: TimeWindowSpec) {
  def id: String = earlier.id + ">" + later.id
}

final case class CollabConfig(
    graphRunId: String,
    windows: Vector[TimeWindowSpec],
    pathQueries: Vector[PathQuery],
    suppliedPartition: Option[SuppliedPartition],
    comparisons: Vector[WindowComparison],
    lpa: LpaParams,
    checkpointDir: String,
    checkpointInterval: Int,
    maxComponentIterations: Int,
    maxCorenessRounds: Int,
    maxPathDepth: Int,
    outputPartitions: Int,
    maxPathWalkSteps: Option[Int] = None,
    authorizeFixtureRuleOnRealInput: Boolean = false,
    /** The selected incomplete-work policy (SP-G4-1): None keeps the historical fixture rule
      * FX-COMPLETE-WORK-1 with its unchanged real-input refusal; `Some(name)` must name one of
      * `IncompleteWorkPolicy.Known`. G4-RESOLVED-PAIRS-v0 is applied only when named here.
      */
    incompleteWorkPolicy: Option[String] = None
)

object CollabConfig {
  val DefaultLpa: LpaParams = LpaParams(seed = 0L, maxIterations = 50)
  val DefaultCheckpointInterval: Int = 5
  val DefaultMaxComponentIterations: Int = 100
  val DefaultMaxCorenessRounds: Int = 1000
  val DefaultMaxPathDepth: Int = 50
  val DefaultOutputPartitions: Int = 2
}

/** A fail-closed refusal of the whole run. Callers and tests assert `code`. */
final case class CollabRefusal(code: String, detail: String)

object CollabRefusal {
  val InvalidConfig: String = "INVALID_CONFIG"
  val MappingSourceUnavailable: String = "MAPPING_SOURCE_UNAVAILABLE"

  /** G1: `ResolutionReader` refused the resolution run; the detail starts with the reader's code.
    */
  val MappingSourceRefused: String = "MAPPING_SOURCE_REFUSED"

  /** G1: the resolution run completion does not name exactly one DBLP_EXTRACT upstream. */
  val MappingUpstreamInvalid: String = "MAPPING_UPSTREAM_INVALID"

  /** SP-PROJ-1: the DBLP projection of a validated resolution run onto a J09 export found errors
    * (`ResolutionMappingProjection`); the detail lists every error category with its count.
    */
  val MappingProjectionRefused: String = "MAPPING_PROJECTION_REFUSED"

  /** SP-PROJ-1: a projection record that the manifest revision v2 publishing rule refuses. */
  val MappingProjectionInvalid: String = "MAPPING_PROJECTION_INVALID"
  val MappingLabelInvalid: String = "MAPPING_LABEL_INVALID"
  val MappingNotBound: String = "MAPPING_NOT_BOUND"
  val MappingRowInvalid: String = "MAPPING_ROW_INVALID"
  val MappingConflict: String = "MAPPING_CONFLICT"
  val MappingRowMismatch: String = "MAPPING_ROW_MISMATCH"
  val MappingCoverageMismatch: String = "MAPPING_COVERAGE_MISMATCH"

  /** Revision v1 publishing rule (SP-7): a TSV_FILE mapping without a well-formed content digest, a
    * digest on another origin, or an unknown origin. Refused before any output is written.
    */
  val MappingContentDigestInvalid: String = "MAPPING_CONTENT_DIGEST_INVALID"
  val IterationLimit: String = "ITERATION_LIMIT"
  val InputRefused: String = "INPUT_REFUSED"
  val OutputExists: String = "OUTPUT_EXISTS"
  val OutputInvalid: String = "OUTPUT_INVALID"
  val FixtureRuleOnRealInput: String = "FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED"

  /** SP-G4-1: G4-RESOLVED-PAIRS-v0 needs the J08 pairs table of the input (its evidence names the
    * contributing J08 pair of every kept contribution); an input without pairs is refused.
    */
  val PolicyPairsRequired: String = "POLICY_PAIRS_REQUIRED"

  /** SP-G4-1: a G4 result whose policy record (tables, lineage) the v3 publishing rule refuses. */
  val PolicyRecordInvalid: String = "POLICY_RECORD_INVALID"
  val EvidenceUnclassified: String = "EVIDENCE_UNCLASSIFIED"
  val VerifyPathInvalid: String = "VERIFY_PATH_INVALID"
  val VerifyStatusNotComplete: String = "VERIFY_STATUS_NOT_COMPLETE"
  val VerifyRowCountMismatch: String = "VERIFY_ROW_COUNT_MISMATCH"
  val VerifySchemaMismatch: String = "VERIFY_SCHEMA_MISMATCH"
  val VerifyProvenanceMismatch: String = "VERIFY_PROVENANCE_MISMATCH"
  val VerifyChangedDuringRead: String = "VERIFY_CHANGED_DURING_READ"
  val VerifyUnreadFile: String = "VERIFY_UNREAD_FILE"
  val VerifyNotPublished: String = "VERIFY_NOT_PUBLISHED"
  val VerifyManifestMalformed: String = "VERIFY_MANIFEST_MALFORMED"
  val VerifyMissingFile: String = "VERIFY_MISSING_FILE"
  val VerifyUnlistedFile: String = "VERIFY_UNLISTED_FILE"
  val VerifyDigestMismatch: String = "VERIFY_DIGEST_MISMATCH"
}
