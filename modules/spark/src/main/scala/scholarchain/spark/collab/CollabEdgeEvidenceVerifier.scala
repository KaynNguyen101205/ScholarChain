package scholarchain.spark.collab

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.{InvalidPathException, Paths}
import java.security.MessageDigest

import org.apache.hadoop.fs.{FileSystem, Path}
import org.apache.spark.sql.{Column, DataFrame, SparkSession}
import org.apache.spark.sql.functions._

import scholarchain.domain.{IdHash, MentionId, RunId, WireJson, WireValue, WorkId}
import scholarchain.domain.WireValue._

/** R4 (phase-05 record 881, integration-02 record 00 section 5): the exhaustive per-edge evidence
  * verifier of a MATERIALIZED G4 graph run (SP-G4-1). Scala 2.12, `core212` only.
  *
  * WHAT IT READS.
  *   - The graph run, only through `CollabOutputs.readVerified` (closed-world listing, digests,
  *     schemas, row counts, provenance), with the manifest bytes read before and after and required
  *     to be identical. The run must be `collab-graph-run-manifest-v3-g4` (policy
  *     G4-RESOLVED-PAIRS-v0): only that revision has the `edge-evidence-v0` representation;
  *     anything else is refused as R4_NOT_APPLICABLE (no evidence is invented for v0-v2 runs).
  *   - The BOUND inputs, re-opened independently by the caller and passed in: the J09 export
  *     (`ExportInput.open`, i.e. `GraphExportReader.open`, works, authorships and the J08 pairs
  *     table) and the J11 mapping (`ResolutionMappingSource.openProjected`: `ResolutionReader` plus
  *     the accepted DBLP projection), with the J11 run's own validated snapshot.
  *
  * "SAME BOUND RUN" means the correct linked run per artifact role, never equal run IDs across
  * roles: the manifest's recorded J09 export run and manifest SHA-256, DBLP_EXTRACT run and
  * snapshot, J11 run, J11 composite snapshot, mapping policy SHA-256 and projection rule must each
  * equal the re-opened artifact of that role (`LineageCheck`), and every evidence row's lineage
  * columns must equal the same bound identities and the run's graphRunId.
  *
  * CONTENT PINS (SP-G4-1R, R3; `contentLineageChecks`, reported apart from the identity roles): the
  * manifest's `evidence.lineage.resolutionCompletionSha256` must equal the SHA-256 of the J11
  * completion bytes the re-opening `ResolutionReader` validated, and
  * `evidence.lineage.dblpExtractCompletionSha256` the DBLP_EXTRACT upstream `completionSha256` that
  * re-opened completion states. A bound mapping that is not a `ResolutionMappingSource` has no pin
  * (null), so against a recorded pin it fails closed. A failed pin is a lineage failure of the run:
  * status FAIL, a `lineage content mismatch` note, and the per-edge results unchanged (the pins are
  * run-level, not stamped on evidence rows). LIMIT: the DBLP_EXTRACT pin compares a recorded
  * statement; no DBLP_EXTRACT run is reopened.
  *
  * POLICY RE-DERIVATION (SP-G4-1R, R1). The verifier re-derives the recorded policy's
  * (G4-RESOLVED-PAIRS-v0) work-level exclusions from the re-opened J09 input alone, never from the
  * run's own work-inclusion or candidate tables (`policyWorks`): a work is INCLUDED only when its
  * work row is valid (ID grammar, one distinct row, year in range or null) and it has no
  * integrity-rejected mention row (INCOMPLETE_INTEGRITY_REJECTED_MENTION: invalid mention ID,
  * conflicting mention, negative position, dangling work, year mismatch), no integrity-rejected J08
  * pair row (INCOMPLETE_INTEGRITY_REJECTED_PAIR: self-pair, dangling mention, year mismatch) and at
  * least one mention row (NO_AUTHOR_MENTIONS). Canonical authorship, the J08 pairs and the work
  * years the checks below use are taken from INCLUDED works only. Identity status (UNRESOLVED,
  * CONFLICT, REJECTED, UNCOVERED) never excludes a work, as under the policy.
  *
  * WHAT IT VERIFIES, for EVERY exported edge and EVERY evidence row, with distributed joins and
  * aggregations (no sampling, no aggregate-only check):
  *   - row level (reason codes `EVIDENCE_*`): the row names an exported edge with the same
  *     endpoints and window; its work is a J09 work that the policy INCLUDES
  *     (`EVIDENCE_WORK_EXCLUDED_BY_POLICY` otherwise; such a row also reports the facts the policy
  *     gives an excluded work none of: no year, no J08 pair, no canonical authorship), whose year
  *     equals the recorded year and lies in the edge's window; (workId, mentionIdA, mentionIdB) is
  *     a J08 pair of the export on an included work (mentionIdA < mentionIdB); both mentions are
  *     J09 authorships of that work; each has exactly one DISTINCT J11 mapping (workId, resolution,
  *     researcherId): identical duplicate rows count once, as the producer's de-duplication does,
  *     and two different rows are `EVIDENCE_MAPPING_AMBIGUOUS`; that mapping is on that work,
  *     ACCEPTED, and its researcher equals the recorded one; the two researchers differ (no
  *     self-pair) and are exactly the edge's endpoints; both endpoints have canonical authorship on
  *     the work (J09 authorship on an included work joined to an ACCEPTED J11 mapping); the lineage
  *     columns equal the bound identities; no row is duplicated;
  *   - edge level (`EDGE_*`): the edge has evidence; its row is unique; its ce1 ID recomputes from
  *     its endpoints and window; researcherA < researcherB; the window id is its bounds; weight =
  *     distinct evidence works; supportingWorkIds (no repeated work) = the evidence work set;
  *     firstYear and lastYear = min and max J09 year of the evidence works;
  *   - an evidence row whose (window, edgeId) is no exported edge is reported as an orphan key.
  *
  * OUTPUT: the per-edge table `edge-verification` (window, edgeId, endpoints, status VERIFIED or
  * FAILED, sorted reason codes, and a bounded PREVIEW of at most `MaxRefsPerEdge` failing evidence
  * references `workId mentionIdA mentionIdB: REASONS`, the first in sorted order), the COMPLETE
  * failing-evidence table `failing-evidence` (SP-G4-1R, R2: one row per failing evidence row, every
  * one, with its exact sorted row reasons; schema `FailingEvidenceColumns`), and a summary
  * (verified / total edges, the failing-evidence table and its row count, violations per category
  * with up to `maxListed` affected edge keys, lineage and content-pin checks). The status is PASS
  * only when every edge verified, no orphan evidence exists, every lineage and content-pin check
  * passed and there is at least one edge. With zero edges the status is NO_EDGES_NOT_VERIFIED: zero
  * edges exercise no positive per-edge verification and never pass.
  *
  * DRIVER: the manifest text, counts, and the bounded diagnostic lists (`limit(maxListed)` per
  * category) only; both tables stay distributed and are written by executors. LIMITS: the inputs
  * are trusted as their readers validated them; the manifest and graph files are unsigned; it
  * verifies the exported edges, not that every derivable contribution was exported (completeness is
  * a construction-time invariant of the run); the policy re-derivation covers the work-level
  * exclusions listed above and is exercised on SYNTHETIC fixtures only.
  */
object CollabEdgeEvidenceVerifier {

  val VerifierVersion: String = "r4-edge-evidence-verifier-v0"
  val JobGroupId: String = "scholarchain.collab-r4-verifier"
  val SummaryFileName: String = "r4-verification-summary.json"
  val PerEdgeTable: String = "edge-verification"
  val FailingEvidenceTable: String = "failing-evidence"
  val MaxRefsPerEdge: Int = 10
  val DefaultMaxListed: Int = 50

  val StatusPass: String = "PASS"
  val StatusFail: String = "FAIL"
  val StatusNoEdges: String = "NO_EDGES_NOT_VERIFIED"
  val EdgeVerified: String = "VERIFIED"
  val EdgeFailed: String = "FAILED"

  /** Refusals (the run or its inputs could not be verified at all). */
  val RefusalNotApplicable: String = "R4_NOT_APPLICABLE"
  val RefusalPairsUnavailable: String = "R4_J08_PAIRS_UNAVAILABLE"
  val RefusalManifestChanged: String = "R4_MANIFEST_CHANGED_DURING_VERIFY"
  val RefusalOutputExists: String = "R4_OUTPUT_EXISTS"

  // ---- evidence-row reasons -------------------------------------------------------------------
  val EvidenceWithoutEdge = "EVIDENCE_WITHOUT_EDGE"
  val EvidenceEndpointMismatch = "EVIDENCE_ENDPOINT_MISMATCH"
  val EvidenceWindowMismatch = "EVIDENCE_WINDOW_MISMATCH"
  val EvidenceWorkNotInExport = "EVIDENCE_WORK_NOT_IN_EXPORT"
  val EvidenceWorkYearAmbiguous = "EVIDENCE_WORK_YEAR_AMBIGUOUS"
  val EvidenceWorkYearMismatch = "EVIDENCE_WORK_YEAR_MISMATCH"
  val EvidenceWorkOutsideWindow = "EVIDENCE_WORK_OUTSIDE_WINDOW"
  val EvidencePairOrderInvalid = "EVIDENCE_PAIR_ORDER_INVALID"
  val EvidenceJ08PairMissing = "EVIDENCE_J08_PAIR_MISSING"
  val EvidenceMentionNotOnWork = "EVIDENCE_MENTION_NOT_ON_WORK"
  val EvidenceMappingMissing = "EVIDENCE_MAPPING_MISSING"
  val EvidenceMappingAmbiguous = "EVIDENCE_MAPPING_AMBIGUOUS"
  val EvidenceMappingNotAccepted = "EVIDENCE_MAPPING_NOT_ACCEPTED"
  val EvidenceRecordedMappingMismatch = "EVIDENCE_RECORDED_MAPPING_MISMATCH"
  val EvidenceSelfPair = "EVIDENCE_SELF_PAIR"
  val EvidenceEndpointNotSupported = "EVIDENCE_ENDPOINT_NOT_SUPPORTED"
  val EvidenceAuthorshipMissing = "EVIDENCE_ENDPOINT_AUTHORSHIP_MISSING"
  val EvidenceLineageMismatch = "EVIDENCE_LINEAGE_MISMATCH"
  val EvidenceDuplicateRow = "EVIDENCE_DUPLICATE_ROW"
  val EvidenceWorkExcludedByPolicy = "EVIDENCE_WORK_EXCLUDED_BY_POLICY"

  /** Verifier-local exclusion label of a J09 work whose own work row is integrity-rejected (the
    * producer lists it in rejected-records, never in work-inclusion).
    */
  val WorkRowRejected: String = "WORK_ROW_INTEGRITY_REJECTED"

  // ---- edge reasons -----------------------------------------------------------------------------
  val EdgeWithoutEvidence = "EDGE_WITHOUT_EVIDENCE"
  val EdgeDuplicateRow = "EDGE_DUPLICATE_ROW"
  val EdgeIdMismatch = "EDGE_ID_MISMATCH"
  val EdgeSelfPairOrOrder = "EDGE_SELF_PAIR_OR_ORDER"
  val EdgeWindowInvalid = "EDGE_WINDOW_INVALID"
  val EdgeWeightMismatch = "EDGE_WEIGHT_MISMATCH"
  val EdgeDuplicateContribution = "EDGE_DUPLICATE_CONTRIBUTION"
  val EdgeSupportingWorksMismatch = "EDGE_SUPPORTING_WORKS_MISMATCH"
  val EdgeFirstYearMismatch = "EDGE_FIRST_YEAR_MISMATCH"
  val EdgeLastYearMismatch = "EDGE_LAST_YEAR_MISMATCH"

  /** Every reason code, in report order. */
  val ReasonCodes: Vector[String] = Vector(
    EvidenceWithoutEdge,
    EvidenceEndpointMismatch,
    EvidenceWindowMismatch,
    EvidenceWorkNotInExport,
    EvidenceWorkYearAmbiguous,
    EvidenceWorkYearMismatch,
    EvidenceWorkOutsideWindow,
    EvidencePairOrderInvalid,
    EvidenceJ08PairMissing,
    EvidenceMentionNotOnWork,
    EvidenceMappingMissing,
    EvidenceMappingAmbiguous,
    EvidenceMappingNotAccepted,
    EvidenceRecordedMappingMismatch,
    EvidenceSelfPair,
    EvidenceEndpointNotSupported,
    EvidenceAuthorshipMissing,
    EvidenceLineageMismatch,
    EvidenceDuplicateRow,
    EvidenceWorkExcludedByPolicy,
    EdgeWithoutEvidence,
    EdgeDuplicateRow,
    EdgeIdMismatch,
    EdgeSelfPairOrOrder,
    EdgeWindowInvalid,
    EdgeWeightMismatch,
    EdgeDuplicateContribution,
    EdgeSupportingWorksMismatch,
    EdgeFirstYearMismatch,
    EdgeLastYearMismatch
  )

  /** The re-opened bound inputs. `resolutionSnapshot` is the J11 run's own validated snapshot. */
  final case class Bound(
      input: CollabInput,
      mapping: MentionMapping,
      resolutionSnapshot: Option[String]
  )

  object Bound {

    /** The bound inputs with the J11 snapshot of a `ResolutionMappingSource` (None otherwise). */
    def of(input: CollabInput, mapping: MentionMapping): Bound =
      Bound(
        input,
        mapping,
        EvidenceLineage.of("unused", input.provenance, mapping).resolutionSnapshot
      )
  }

  /** One role's identity: what the manifest recorded against the re-opened artifact. */
  final case class LineageCheck(field: String, recorded: Option[String], bound: Option[String]) {
    def passed: Boolean = recorded == bound
  }

  final case class Violation(category: String, edges: Long, affectedEdgeKeys: Vector[String])

  /** The columns of the complete failing-evidence table (R2). */
  val FailingEvidenceColumns: Vector[(String, String)] = Vector(
    "window" -> "the evidence row's window id",
    "edgeId" -> "the evidence row's edge ID",
    "edgePresent" -> "whether (window, edgeId) is an exported edge (false: orphan evidence key)",
    "researcherA" -> "the evidence row's researcherA",
    "researcherB" -> "the evidence row's researcherB",
    "workId" -> "the evidence row's supporting work",
    "mentionIdA" -> "the evidence row's mentionIdA",
    "mentionIdB" -> "the evidence row's mentionIdB",
    "evidenceRef" -> "workId mentionIdA mentionIdB",
    "rowReasons" -> "every row-level reason code of this row, sorted",
    "workPolicyExclusionReasons" ->
      "the re-derived policy exclusion reasons of the row's work (empty: INCLUDED or not in J09)",
    "graphRunId" -> "the verified graph run",
    "verifierVersion" -> "the verifier version"
  )

  final case class Summary(
      status: String,
      graphRunId: String,
      manifestSchemaVersion: String,
      manifestSha256: String,
      edgeTableRows: Long,
      totalEdges: Long,
      verifiedEdges: Long,
      failedEdges: Long,
      orphanEvidenceKeys: Long,
      evidenceRows: Long,
      failingEvidenceRows: Long,
      lineage: Vector[LineageCheck],
      violations: Vector[Violation],
      notes: Vector[String],
      contentLineage: Vector[LineageCheck] = Vector.empty
  ) {
    def passed: Boolean = status == StatusPass

    /** One line per fact, in a fixed order. */
    def render: Vector[String] =
      Vector(
        "verifier=" + VerifierVersion,
        "status=" + status,
        "graphRunId=" + graphRunId,
        "manifest=" + manifestSchemaVersion + " " + manifestSha256,
        "edges verified " + verifiedEdges + " / " + totalEdges + " (failed " + failedEdges +
          ", edge-table rows " + edgeTableRows + ", orphan evidence keys " + orphanEvidenceKeys +
          ")",
        "evidence rows " + evidenceRows + " (failing " + failingEvidenceRows + ", all in table " +
          FailingEvidenceTable + ")"
      ) ++ lineage.map(l =>
        "lineage " + (if (l.passed) "PASS " else "FAIL ") + l.field + " recorded=" +
          l.recorded.getOrElse("null") + " bound=" + l.bound.getOrElse("null")
      ) ++ contentLineage.map(l =>
        "lineage-content " + (if (l.passed) "PASS " else "FAIL ") + l.field + " recorded=" +
          l.recorded.getOrElse("null") + " bound=" + l.bound.getOrElse("null")
      ) ++ violations.map(v =>
        "violation " + v.category + " edges=" + v.edges + " " + v.affectedEdgeKeys.mkString(", ")
      ) ++ notes.map("note " + _)
  }

  /** `failingEvidence`: the complete failing-evidence table (R2), distributed. */
  final case class Result(summary: Summary, perEdge: DataFrame, failingEvidence: DataFrame)

  private val SessionSettings: Vector[(String, String)] = Vector(
    "spark.sql.autoBroadcastJoinThreshold" -> "-1",
    "spark.sql.adaptive.autoBroadcastJoinThreshold" -> "-1",
    "spark.sql.optimizer.runtime.bloomFilter.enabled" -> "false"
  )

  private def inVerifierSession[T](spark: SparkSession)(body: => T): T = {
    val explicit = spark.conf.getAll
    val previous = SessionSettings.map { case (k, _) => k -> explicit.get(k) }
    SessionSettings.foreach { case (k, v) => spark.conf.set(k, v) }
    try CollabGraph.inJobGroup(spark, JobGroupId, "CollabEdgeEvidenceVerifier")(body)
    finally
      previous.foreach {
        case (k, Some(v)) => spark.conf.set(k, v)
        case (k, None)    => spark.conf.unset(k)
      }
  }

  private def readBytes(fs: FileSystem, path: Path): Option[Array[Byte]] =
    if (!fs.exists(path)) None
    else {
      val in = fs.open(path)
      try {
        val out = new ByteArrayOutputStream()
        val buffer = new Array[Byte](1 << 16)
        var n = in.read(buffer)
        while (n >= 0) {
          out.write(buffer, 0, n)
          n = in.read(buffer)
        }
        Some(out.toByteArray)
      } finally in.close()
    }

  private def sha256(bytes: Array[Byte]): String =
    "sha256:" + IdHash.hex(MessageDigest.getInstance("SHA-256").digest(bytes))

  private def objOf(v: Option[WireValue]): Map[String, WireValue] =
    v match {
      case Some(WObject(f)) => f.toMap
      case _                => Map.empty
    }

  private def strOf(m: Map[String, WireValue], k: String): Option[String] =
    m.get(k) match {
      case Some(WString(s)) => Some(s)
      case _                => None
    }

  private def litOpt(v: Option[String]): Column = v.map(lit).getOrElse(lit(null).cast("string"))

  /** Null-safe "differs". */
  private def differs(a: Column, b: Column): Column = !(a <=> b)

  /** The non-null codes of the given (condition, code) list, as one array column. */
  private def reasonsOf(checks: Seq[(Column, String)]): Column =
    filter(
      array(checks.map { case (c, code) => when(coalesce(c, lit(false)), lit(code)) }: _*),
      (x: Column) => x.isNotNull
    )

  /** Verifies the materialized run at `runDir` against the re-opened bound inputs. */
  def verify(
      spark: SparkSession,
      runDir: Path,
      bound: Bound,
      maxListed: Int = DefaultMaxListed
  ): Either[CollabRefusal, Result] = {
    val fs = runDir.getFileSystem(spark.sparkContext.hadoopConfiguration)
    val dir = fs.makeQualified(runDir)
    val manifestPath = new Path(dir, CollabOutputs.ManifestFileName)
    val before = readBytes(fs, manifestPath)
    CollabOutputs.readVerified(spark, dir).flatMap { frames =>
      val after = readBytes(fs, manifestPath)
      if (before.isEmpty || after.isEmpty || !java.util.Arrays.equals(before.get, after.get))
        Left(
          CollabRefusal(
            RefusalManifestChanged,
            "the manifest bytes changed between the read and the verification of the run"
          )
        )
      else
        WireJson.parse(new String(after.get, StandardCharsets.UTF_8)) match {
          case Right(WObject(fields)) =>
            val m = fields.toMap
            val version = strOf(m, "schemaVersion").getOrElse("(none)")
            if (version != CollabOutputs.ManifestSchemaVersionV3G4)
              Left(
                CollabRefusal(
                  RefusalNotApplicable,
                  "R4 verifies " + CollabOutputs.ManifestSchemaVersionV3G4 + " runs, which record " +
                    "the " + IncompleteWorkPolicy.EvidenceVersion + " evidence; this run is " +
                    version + " and holds no per-edge evidence (none is invented)"
                )
              )
            else if (bound.input.pairs.isEmpty)
              Left(
                CollabRefusal(
                  RefusalPairsUnavailable,
                  "the bound input has no J08 pairs table to resolve evidence against"
                )
              )
            else
              Right(
                inVerifierSession(spark)(
                  check(spark, m, sha256(after.get), frames, bound, math.max(0, maxListed))
                )
              )
          case _ =>
            Left(
              CollabRefusal(CollabRefusal.VerifyManifestMalformed, "the manifest is not an object")
            )
        }
    }
  }

  /** The lineage checks: recorded (manifest) against bound (re-opened) identity, per role. */
  def lineageChecks(m: Map[String, WireValue], bound: Bound): Vector[LineageCheck] = {
    val inputs = objOf(m.get("inputs"))
    val mapping = objOf(inputs.get("mapping"))
    val lin = objOf(objOf(objOf(m.get(G4Manifest.BlockKey)).get("evidence")).get("lineage"))
    val ip = bound.input.provenance
    val mp = bound.mapping.provenance
    Vector(
      LineageCheck("j09.exportRunId", strOf(inputs, "exportRunId"), ip.exportRunId),
      LineageCheck("j09.manifestSha256", strOf(inputs, "manifestSha256"), ip.manifestSha256),
      LineageCheck("dblpExtract.runId", strOf(inputs, "upstreamRunId"), Some(ip.upstreamRunId)),
      LineageCheck("dblpExtract.snapshot", strOf(inputs, "snapshot"), Some(ip.snapshot)),
      LineageCheck("mapping.kind", strOf(mapping, "kind"), Some(mp.kind)),
      LineageCheck("j11.runId", strOf(mapping, "mappingRunId"), Some(mp.mappingRunId)),
      LineageCheck("j11.snapshot", strOf(lin, "resolutionSnapshot"), bound.resolutionSnapshot),
      LineageCheck("j11.policySha256", strOf(mapping, "policySha256"), mp.policySha256),
      LineageCheck(
        "j11.boundUpstreamRunId",
        strOf(mapping, "boundUpstreamRunId"),
        Some(mp.boundUpstreamRunId)
      ),
      LineageCheck("j11.boundSnapshot", strOf(mapping, "boundSnapshot"), Some(mp.boundSnapshot)),
      LineageCheck(
        "j11.projectionRule",
        strOf(lin, "projectionRule"),
        mp.projection.map(_.ruleVersion)
      ),
      LineageCheck(
        "evidence.lineage.exportRunId",
        strOf(lin, "exportRunId"),
        ip.exportRunId
      ),
      LineageCheck(
        "evidence.lineage.resolutionRunId",
        strOf(lin, "resolutionRunId"),
        Some(mp.mappingRunId)
      )
    )
  }

  /** The content pins (R3): recorded (manifest `evidence.lineage`) against the pins of the
    * re-opened J11 run (`EvidenceLineage.completionPinsOf`).
    */
  def contentLineageChecks(m: Map[String, WireValue], bound: Bound): Vector[LineageCheck] = {
    val lin = objOf(objOf(objOf(m.get(G4Manifest.BlockKey)).get("evidence")).get("lineage"))
    val (completion, dblpCompletion) = EvidenceLineage.completionPinsOf(bound.mapping)
    Vector(
      LineageCheck("j11.completionSha256", strOf(lin, "resolutionCompletionSha256"), completion),
      LineageCheck(
        "dblpExtract.completionSha256",
        strOf(lin, "dblpExtractCompletionSha256"),
        dblpCompletion
      )
    )
  }

  private val workIdOk = udf((s: String) => s != null && WorkId.isValid(s))
  private val mentionIdOk = udf((s: String) => s != null && MentionId.isValid(s))

  /** R1: the policy's work-level exclusions re-derived from the re-opened J09 input alone (works,
    * mention rows, J08 pair rows), never from the graph run's tables. One row per distinct non-null
    * J09 workId: `policyExclusionReasons` (sorted in precedence order: WORK_ROW_INTEGRITY_REJECTED,
    * INCOMPLETE_INTEGRITY_REJECTED_MENTION, INCOMPLETE_INTEGRITY_REJECTED_PAIR,
    * NO_AUTHOR_MENTIONS), `policyIncluded` (no reason) and `policyYear` (the work year, INCLUDED
    * works only). Rules, as the G4 policy states them: a work row is valid when its ID is
    * well-formed, it is the work's one distinct row and its year is null or within [MinYear,
    * MaxYear]; a mention row is integrity-rejected for an invalid mention ID, a mention ID with two
    * distinct rows, a negative position, a work that is not a valid work, or a year that differs
    * from the work's; a J08 pair row (normalized to least/greatest mention ID, distinct) is
    * integrity-rejected as a self-pair, for a mention that is not a valid mention of its work, or
    * for a year that differs from the work's; NO_AUTHOR_MENTIONS is a work with no mention row of
    * any validity.
    */
  private[collab] def policyWorks(input: CollabInput): DataFrame = {
    def ok(c: Column): Column = coalesce(c, lit(false))
    val worksDistinct = input.works.toDF().dropDuplicates()
    val workConflicts = worksDistinct
      .groupBy("workId")
      .agg(count(lit(1)).as("n"))
      .filter(col("n") > lit(1L))
      .select(col("workId"), lit(true).as("workConflict"))
    val validWorks = worksDistinct
      .join(GraphAlgorithms.fresh(workConflicts), Seq("workId"), "left")
      .filter(
        workIdOk(col("workId")) && col("workConflict").isNull &&
          (col("year").isNull ||
            (col("year") >= lit(CollabModel.MinYear) && col("year") <= lit(CollabModel.MaxYear)))
      )
      .select(col("workId"), col("year").as("validYear"), lit(true).as("workValid"))
    val mentionsDistinct = input.mentions.toDF().dropDuplicates()
    val mentionConflicts = mentionsDistinct
      .groupBy("mentionId")
      .agg(count(lit(1)).as("n"))
      .filter(col("n") > lit(1L))
      .select(col("mentionId"), lit(true).as("mentionConflict"))
    val mentionsChecked = mentionsDistinct
      .join(GraphAlgorithms.fresh(mentionConflicts), Seq("mentionId"), "left")
      .join(GraphAlgorithms.fresh(validWorks), Seq("workId"), "left")
      .withColumn(
        "mentionRejected",
        !mentionIdOk(col("mentionId")) || ok(col("mentionConflict")) ||
          ok(col("position") < lit(0)) || col("workValid").isNull ||
          !(col("year") <=> col("validYear"))
      )
    val validMentions =
      mentionsChecked.filter(!col("mentionRejected")).select("workId", "mentionId").distinct()
    val rejectedMentionWorks = mentionsChecked
      .filter(col("mentionRejected") && col("workId").isNotNull)
      .select("workId")
      .distinct()
      .withColumn("rejectedMention", lit(true))
    val mentionWorks = mentionsDistinct
      .filter(col("workId").isNotNull)
      .select("workId")
      .distinct()
      .withColumn("hasMention", lit(true))
    val rejectedPairWorks = input.pairs match {
      case None        => None
      case Some(pairs) =>
        Some(
          pairs
            .toDF()
            .select(
              col("workId"),
              least(col("mentionIdA"), col("mentionIdB")).as("mentionIdA"),
              greatest(col("mentionIdA"), col("mentionIdB")).as("mentionIdB"),
              col("year")
            )
            .dropDuplicates()
            .join(
              GraphAlgorithms.fresh(
                validMentions.select(
                  col("workId"),
                  col("mentionId").as("mentionIdA"),
                  lit(true).as("aOk")
                )
              ),
              Seq("workId", "mentionIdA"),
              "left"
            )
            .join(
              GraphAlgorithms.fresh(
                validMentions.select(
                  col("workId"),
                  col("mentionId").as("mentionIdB"),
                  lit(true).as("bOk")
                )
              ),
              Seq("workId", "mentionIdB"),
              "left"
            )
            .join(
              GraphAlgorithms.fresh(validWorks.select("workId", "validYear")),
              Seq("workId"),
              "left"
            )
            .filter(
              col("workId").isNotNull && (ok(col("mentionIdA") === col("mentionIdB")) ||
                col("aOk").isNull || col("bOk").isNull || !(col("year") <=> col("validYear")))
            )
            .select("workId")
            .distinct()
            .withColumn("rejectedPair", lit(true))
        )
    }
    val joined = worksDistinct
      .filter(col("workId").isNotNull)
      .select("workId")
      .distinct()
      .join(GraphAlgorithms.fresh(validWorks), Seq("workId"), "left")
      .join(GraphAlgorithms.fresh(rejectedMentionWorks), Seq("workId"), "left")
      .join(GraphAlgorithms.fresh(mentionWorks), Seq("workId"), "left")
    val withPairs = rejectedPairWorks.fold(
      joined.withColumn("rejectedPair", lit(null).cast("boolean"))
    )(p => joined.join(GraphAlgorithms.fresh(p), Seq("workId"), "left"))
    val reasons = filter(
      array(
        when(col("workValid").isNull, lit(WorkRowRejected)),
        when(ok(col("rejectedMention")), lit(IncompleteWorkPolicy.ExclusionIntegrityMention)),
        when(ok(col("rejectedPair")), lit(IncompleteWorkPolicy.ExclusionIntegrityPair)),
        when(col("hasMention").isNull, lit(IncompleteWorkPolicy.ExclusionNoMentions))
      ),
      (x: Column) => x.isNotNull
    )
    withPairs
      .withColumn("policyExclusionReasons", reasons)
      .select(
        col("workId"),
        (size(col("policyExclusionReasons")) === lit(0)).as("policyIncluded"),
        col("policyExclusionReasons"),
        when(size(col("policyExclusionReasons")) === lit(0), col("validYear")).as("policyYear")
      )
  }

  private def check(
      spark: SparkSession,
      m: Map[String, WireValue],
      manifestSha: String,
      frames: Map[String, DataFrame],
      bound: Bound,
      maxListed: Int
  ): Result = {
    val graphRunId = strOf(m, "graphRunId").getOrElse("")
    val lineage = lineageChecks(m, bound)
    val contentLineage = contentLineageChecks(m, bound)
    val ip = bound.input.provenance
    val mp = bound.mapping.provenance
    val accepted = lit(CollabModel.Accepted)

    val edges = frames("coauthor-edges")
    val evidence = frames(IncompleteWorkPolicy.EvidenceTable)

    // ---- the re-opened bound inputs ---------------------------------------------------------------
    // R1: the policy's work-level exclusions, re-derived from the bound J09 input; canonical
    // authorship, J08 pairs and work years come from INCLUDED works only.
    val policy = policyWorks(bound.input).localCheckpoint(eager = true)
    val includedWorks = policy.filter(col("policyIncluded")).select("workId")
    val works = bound.input.works
      .toDF()
      .groupBy("workId")
      .agg(
        min(col("year")).as("j09YearMin"),
        max(col("year")).as("j09YearMax"),
        sum(when(col("year").isNull, lit(1L)).otherwise(lit(0L))).as("j09NullYears"),
        count(lit(1)).as("j09WorkRows")
      )
      .select(
        col("workId"),
        lit(true).as("j09WorkPresent"),
        (col("j09YearMin") =!= col("j09YearMax") ||
          (col("j09NullYears") > lit(0L) && col("j09NullYears") < col("j09WorkRows")))
          .as("j09YearAmbiguous")
      )
      .join(
        GraphAlgorithms.fresh(
          policy.select(
            col("workId"),
            col("policyIncluded"),
            col("policyExclusionReasons").as("workPolicyExclusionReasons"),
            col("policyYear").as("j09Year")
          )
        ),
        Seq("workId"),
        "left"
      )
    val mentions = bound.input.mentions.toDF().select("workId", "mentionId").distinct()
    val pairs = bound.input.pairs.get
      .toDF()
      .select(
        col("workId"),
        least(col("mentionIdA"), col("mentionIdB")).as("mentionIdA"),
        greatest(col("mentionIdA"), col("mentionIdB")).as("mentionIdB")
      )
      .join(GraphAlgorithms.fresh(includedWorks), Seq("workId"), "left_semi")
      .distinct()
      .withColumn("j08PairFound", lit(true))
    val mappingRows = bound.mapping.rows(spark).toDF()
    val mapByMention = mappingRows
      .groupBy("mentionId")
      .agg(
        size(collect_set(struct(col("workId"), col("resolution"), col("researcherId"))))
          .as("mapVariants"),
        min(col("workId")).as("mapWork"),
        min(col("resolution")).as("mapRes"),
        min(col("researcherId")).as("mapRid")
      )
    val canonical = mentions
      .join(GraphAlgorithms.fresh(includedWorks), Seq("workId"), "left_semi")
      .join(
        GraphAlgorithms.fresh(
          mappingRows
            .filter(col("resolution") === accepted)
            .select(col("mentionId"), col("workId").as("mWork"), col("researcherId"))
        ),
        Seq("mentionId")
      )
      .filter(col("mWork") === col("workId"))
      .select("workId", "researcherId")
      .distinct()

    // ---- evidence rows ------------------------------------------------------------------------
    val edgeKeys = edges
      .groupBy("window", "edgeId")
      .agg(
        count(lit(1)).as("edgeRowCount"),
        min(col("researcherA")).as("eA"),
        min(col("researcherB")).as("eB"),
        min(col("windowStart")).as("eStart"),
        min(col("windowEnd")).as("eEnd")
      )
    val dupKey = Seq("window", "edgeId", "workId", "mentionIdA", "mentionIdB")
    val dupCounts = evidence.groupBy(dupKey.map(col): _*).agg(count(lit(1)).as("dupCount"))
    def endpoint(suffix: String): DataFrame =
      mapByMention.select(
        col("mentionId").as("mentionId" + suffix),
        col("mapVariants").as("mapVariants" + suffix),
        col("mapWork").as("mapWork" + suffix),
        col("mapRes").as("mapRes" + suffix),
        col("mapRid").as("mapRid" + suffix)
      )
    def onWork(suffix: String): DataFrame =
      mentions.select(
        col("workId"),
        col("mentionId").as("mentionId" + suffix),
        lit(true).as("onWork" + suffix)
      )
    val joined = evidence
      .join(GraphAlgorithms.fresh(edgeKeys), Seq("window", "edgeId"), "left")
      .join(dupCounts, dupKey, "left")
      .join(GraphAlgorithms.fresh(works), Seq("workId"), "left")
      .join(GraphAlgorithms.fresh(pairs), Seq("workId", "mentionIdA", "mentionIdB"), "left")
      .join(GraphAlgorithms.fresh(onWork("A")), Seq("workId", "mentionIdA"), "left")
      .join(GraphAlgorithms.fresh(onWork("B")), Seq("workId", "mentionIdB"), "left")
      .join(GraphAlgorithms.fresh(endpoint("A")), Seq("mentionIdA"), "left")
      .join(GraphAlgorithms.fresh(endpoint("B")), Seq("mentionIdB"), "left")
      .withColumn("edgeA", coalesce(col("eA"), col("researcherA")))
      .withColumn("edgeB", coalesce(col("eB"), col("researcherB")))
      .withColumn("edgeStart", coalesce(col("eStart"), col("windowStart")))
      .withColumn("edgeEnd", coalesce(col("eEnd"), col("windowEnd")))
      .join(
        GraphAlgorithms.fresh(
          canonical.select(col("workId"), col("researcherId").as("edgeA"), lit(true).as("caA"))
        ),
        Seq("workId", "edgeA"),
        "left"
      )
      .join(
        GraphAlgorithms.fresh(
          canonical.select(col("workId"), col("researcherId").as("edgeB"), lit(true).as("caB"))
        ),
        Seq("workId", "edgeB"),
        "left"
      )
    val lineageMismatch =
      differs(col("graphRunId"), lit(graphRunId)) ||
        differs(col("incompleteWorkPolicy"), lit(IncompleteWorkPolicy.G4ResolvedPairs)) ||
        differs(col("edgeEvidenceVersion"), lit(IncompleteWorkPolicy.EvidenceVersion)) ||
        differs(col("exportRunId"), litOpt(ip.exportRunId)) ||
        differs(col("exportManifestSha256"), litOpt(ip.manifestSha256)) ||
        differs(col("dblpExtractRunId"), lit(ip.upstreamRunId)) ||
        differs(col("dblpExtractSnapshot"), lit(ip.snapshot)) ||
        differs(col("dblpExtractRunId"), lit(mp.boundUpstreamRunId)) ||
        differs(col("dblpExtractSnapshot"), lit(mp.boundSnapshot)) ||
        differs(col("resolutionRunId"), lit(mp.mappingRunId)) ||
        differs(col("resolutionSnapshot"), litOpt(bound.resolutionSnapshot)) ||
        differs(col("resolutionPolicySha256"), litOpt(mp.policySha256)) ||
        differs(col("projectionRule"), litOpt(mp.projection.map(_.ruleVersion)))
    val rowReasons = reasonsOf(
      Seq(
        col("edgeRowCount").isNull -> EvidenceWithoutEdge,
        (col("edgeRowCount").isNotNull &&
          (differs(col("researcherA"), col("eA")) || differs(col("researcherB"), col("eB")))) ->
          EvidenceEndpointMismatch,
        ((col("edgeRowCount").isNotNull &&
          (differs(col("windowStart"), col("eStart")) || differs(col("windowEnd"), col("eEnd")))) ||
          differs(
            col("window"),
            concat(col("windowStart").cast("string"), lit("-"), col("windowEnd").cast("string"))
          )) -> EvidenceWindowMismatch,
        col("j09WorkPresent").isNull -> EvidenceWorkNotInExport,
        coalesce(col("j09YearAmbiguous"), lit(false)) -> EvidenceWorkYearAmbiguous,
        (col("j09WorkPresent").isNotNull && differs(col("workYear"), col("j09Year"))) ->
          EvidenceWorkYearMismatch,
        (col("j09Year").isNull || col("j09Year") < col("edgeStart") ||
          col("j09Year") > col("edgeEnd")) -> EvidenceWorkOutsideWindow,
        !coalesce(col("mentionIdA") < col("mentionIdB"), lit(false)) -> EvidencePairOrderInvalid,
        col("j08PairFound").isNull -> EvidenceJ08PairMissing,
        (col("onWorkA").isNull || col("onWorkB").isNull) -> EvidenceMentionNotOnWork,
        (col("mapVariantsA").isNull || col("mapVariantsB").isNull ||
          differs(col("mapWorkA"), col("workId")) || differs(col("mapWorkB"), col("workId"))) ->
          EvidenceMappingMissing,
        (coalesce(col("mapVariantsA"), lit(0)) > lit(1) ||
          coalesce(col("mapVariantsB"), lit(0)) > lit(1)) -> EvidenceMappingAmbiguous,
        (differs(col("mapResA"), accepted) || differs(col("mapResB"), accepted)) ->
          EvidenceMappingNotAccepted,
        (differs(col("researcherIdA"), col("mapRidA")) ||
          differs(col("researcherIdB"), col("mapRidB")) ||
          differs(col("resolutionA"), col("mapResA")) ||
          differs(col("resolutionB"), col("mapResB"))) -> EvidenceRecordedMappingMismatch,
        ((col("mapRidA").isNotNull && col("mapRidA") <=> col("mapRidB")) ||
          col("researcherA") <=> col("researcherB")) -> EvidenceSelfPair,
        (differs(least(col("mapRidA"), col("mapRidB")), col("edgeA")) ||
          differs(greatest(col("mapRidA"), col("mapRidB")), col("edgeB"))) ->
          EvidenceEndpointNotSupported,
        (col("caA").isNull || col("caB").isNull) -> EvidenceAuthorshipMissing,
        lineageMismatch -> EvidenceLineageMismatch,
        (coalesce(col("dupCount"), lit(1L)) > lit(1L)) -> EvidenceDuplicateRow,
        (col("j09WorkPresent").isNotNull && !coalesce(col("policyIncluded"), lit(false))) ->
          EvidenceWorkExcludedByPolicy
      )
    )
    val checkedRows = joined
      .withColumn("rowReasons", rowReasons)
      .withColumn(
        "evidenceRef",
        concat_ws(" ", col("workId"), col("mentionIdA"), col("mentionIdB"))
      )
      .select(
        col("window"),
        col("edgeId"),
        col("edgeRowCount").isNotNull.as("edgePresent"),
        col("researcherA"),
        col("researcherB"),
        col("workId"),
        col("mentionIdA"),
        col("mentionIdB"),
        col("j09Year"),
        col("rowReasons"),
        col("evidenceRef"),
        coalesce(col("workPolicyExclusionReasons"), array().cast("array<string>"))
          .as("workPolicyExclusionReasons")
      )
      .localCheckpoint(eager = true)
    val failingRow = size(col("rowReasons")) > lit(0)
    val evidenceAgg = checkedRows
      .groupBy("window", "edgeId")
      .agg(
        count(lit(1)).as("evidenceRows"),
        countDistinct(col("workId")).as("evidenceWorks"),
        sort_array(collect_set(col("workId"))).as("evidenceWorkIds"),
        min(col("j09Year")).as("evidenceFirstYear"),
        max(col("j09Year")).as("evidenceLastYear"),
        array_distinct(flatten(collect_list(col("rowReasons")))).as("rowReasonsAll"),
        sort_array(
          collect_set(
            when(
              failingRow,
              concat(col("evidenceRef"), lit(": "), array_join(col("rowReasons"), ","))
            )
          )
        ).as("failingRefs"),
        sum(when(failingRow, lit(1L)).otherwise(lit(0L))).as("failingEvidenceRows"),
        min(col("researcherA")).as("vA"),
        min(col("researcherB")).as("vB")
      )

    // ---- edges --------------------------------------------------------------------------------
    val edgeIdOf = udf((a: String, b: String, s: Int, e: Int) => CollabGraph.edgeIdOf(a, b, s, e))
    val noEvidence = col("evidenceRows").isNull
    val edgeReasons = reasonsOf(
      Seq(
        noEvidence -> EdgeWithoutEvidence,
        differs(
          edgeIdOf(col("researcherA"), col("researcherB"), col("windowStart"), col("windowEnd")),
          col("edgeId")
        ) -> EdgeIdMismatch,
        !coalesce(col("researcherA") < col("researcherB"), lit(false)) -> EdgeSelfPairOrOrder,
        differs(
          col("window"),
          concat(col("windowStart").cast("string"), lit("-"), col("windowEnd").cast("string"))
        ) -> EdgeWindowInvalid,
        (!noEvidence && differs(col("weight").cast("long"), col("evidenceWorks"))) ->
          EdgeWeightMismatch,
        (size(col("supportingWorkIds")) =!= size(array_distinct(col("supportingWorkIds")))) ->
          EdgeDuplicateContribution,
        (!noEvidence && differs(
          sort_array(array_distinct(col("supportingWorkIds"))),
          col("evidenceWorkIds")
        )) -> EdgeSupportingWorksMismatch,
        (!noEvidence && differs(col("firstYear"), col("evidenceFirstYear"))) ->
          EdgeFirstYearMismatch,
        (!noEvidence && differs(col("lastYear"), col("evidenceLastYear"))) -> EdgeLastYearMismatch
      )
    )
    val presentEdges = edges
      .join(GraphAlgorithms.fresh(evidenceAgg), Seq("window", "edgeId"), "left")
      .withColumn("edgeReasons", edgeReasons)
      .groupBy("window", "edgeId")
      .agg(
        count(lit(1)).as("edgeRows"),
        min(col("researcherA")).as("researcherA"),
        min(col("researcherB")).as("researcherB"),
        array_distinct(flatten(collect_list(col("edgeReasons")))).as("edgeReasonsAll"),
        max(coalesce(col("evidenceRows"), lit(0L))).as("evidenceRows"),
        max(coalesce(col("evidenceWorks"), lit(0L))).as("evidenceWorks"),
        max(coalesce(col("failingEvidenceRows"), lit(0L))).as("failingEvidenceRows"),
        first(col("rowReasonsAll"), ignoreNulls = true).as("rowReasonsAll"),
        first(col("failingRefs"), ignoreNulls = true).as("failingRefs")
      )
      .select(
        col("window"),
        col("edgeId"),
        col("researcherA"),
        col("researcherB"),
        lit(true).as("edgePresent"),
        col("edgeRows"),
        col("evidenceRows"),
        col("evidenceWorks"),
        col("failingEvidenceRows"),
        sort_array(
          array_distinct(
            concat(
              col("edgeReasonsAll"),
              coalesce(col("rowReasonsAll"), array().cast("array<string>")),
              when(col("edgeRows") > lit(1L), array(lit(EdgeDuplicateRow)))
                .otherwise(array().cast("array<string>"))
            )
          )
        ).as("reasons"),
        coalesce(col("failingRefs"), array().cast("array<string>")).as("failingRefsAll")
      )
    val orphans = evidenceAgg
      .join(
        GraphAlgorithms.fresh(edges.select("window", "edgeId").distinct()),
        Seq("window", "edgeId"),
        "left_anti"
      )
      .select(
        col("window"),
        col("edgeId"),
        col("vA").as("researcherA"),
        col("vB").as("researcherB"),
        lit(false).as("edgePresent"),
        lit(0L).as("edgeRows"),
        col("evidenceRows"),
        col("evidenceWorks"),
        col("failingEvidenceRows"),
        sort_array(col("rowReasonsAll")).as("reasons"),
        col("failingRefs").as("failingRefsAll")
      )
    val perEdge = presentEdges
      .unionByName(orphans)
      .select(
        col("window"),
        col("edgeId"),
        col("researcherA"),
        col("researcherB"),
        col("edgePresent"),
        col("edgeRows"),
        col("evidenceRows"),
        col("evidenceWorks"),
        col("failingEvidenceRows"),
        when(size(col("reasons")) === lit(0), lit(EdgeVerified))
          .otherwise(lit(EdgeFailed))
          .as("status"),
        col("reasons"),
        slice(col("failingRefsAll"), 1, MaxRefsPerEdge).as("failingEvidenceRefs"),
        lit(graphRunId).as("graphRunId"),
        lit(VerifierVersion).as("verifierVersion")
      )
      .localCheckpoint(eager = true)

    // ---- the complete failing-evidence table (R2): every failing row, its exact reasons ----------
    val failingEvidence = checkedRows
      .filter(failingRow)
      .select(
        col("window"),
        col("edgeId"),
        col("edgePresent"),
        col("researcherA"),
        col("researcherB"),
        col("workId"),
        col("mentionIdA"),
        col("mentionIdB"),
        col("evidenceRef"),
        sort_array(col("rowReasons")).as("rowReasons"),
        col("workPolicyExclusionReasons"),
        lit(graphRunId).as("graphRunId"),
        lit(VerifierVersion).as("verifierVersion")
      )

    // ---- summary (counts; bounded diagnostics only) --------------------------------------------
    val present = col("edgePresent")
    val totalEdges = perEdge.filter(present).count()
    val verified = perEdge.filter(present && col("status") === lit(EdgeVerified)).count()
    val failed = perEdge.filter(present && col("status") === lit(EdgeFailed)).count()
    val orphanKeys = perEdge.filter(!present).count()
    val evidenceRows = checkedRows.count()
    val failingRows = checkedRows.filter(failingRow).count()
    val edgeTableRows = edges.count()
    val violations = ReasonCodes.flatMap { code =>
      val affected = perEdge.filter(array_contains(col("reasons"), code))
      val n = affected.count()
      if (n == 0L) None
      else {
        val keys =
          if (maxListed == 0) Vector.empty[String]
          else
            affected
              .select(concat_ws(" ", col("window"), col("edgeId")).as("k"))
              .orderBy("k")
              .limit(maxListed)
              .collect()
              .toVector
              .map(_.getString(0))
        Some(Violation(code, n, keys))
      }
    }
    val lineageOk = lineage.forall(_.passed)
    val contentOk = contentLineage.forall(_.passed)
    val status =
      if (!lineageOk || !contentOk || failed > 0L || orphanKeys > 0L) StatusFail
      else if (totalEdges == 0L) StatusNoEdges
      else StatusPass
    val notes = Vector(
      "the run was read through CollabOutputs.readVerified; manifest bytes identical before and after",
      "every exported edge and every evidence row was checked; nothing was sampled"
    ) ++ (if (totalEdges == 0L)
            Vector(
              "zero exported edges: no positive per-edge verification was exercised; never PASS"
            )
          else Vector.empty) ++
      (if (!lineageOk)
         Vector(
           "lineage mismatch: the bound inputs are not the runs this graph run recorded; " +
             "failing roles: " + lineage.filterNot(_.passed).map(_.field).mkString(", ")
         )
       else Vector.empty) ++
      (if (!contentOk)
         Vector(
           "lineage content mismatch: the re-opened J11 run is not, by content, the run this " +
             "graph run recorded; failing pins: " +
             contentLineage.filterNot(_.passed).map(_.field).mkString(", ")
         )
       else Vector.empty)
    Result(
      Summary(
        status = status,
        graphRunId = graphRunId,
        manifestSchemaVersion = strOf(m, "schemaVersion").getOrElse(""),
        manifestSha256 = manifestSha,
        edgeTableRows = edgeTableRows,
        totalEdges = totalEdges,
        verifiedEdges = verified,
        failedEdges = failed,
        orphanEvidenceKeys = orphanKeys,
        evidenceRows = evidenceRows,
        failingEvidenceRows = failingRows,
        lineage = lineage,
        violations = violations,
        notes = notes,
        contentLineage = contentLineage
      ),
      perEdge,
      failingEvidence
    )
  }

  // ---- output -------------------------------------------------------------------------------------

  def summaryJson(s: Summary): WireValue = {
    def num(n: Long): WireValue = WNumber(n.toString)
    def opt(v: Option[String]): WireValue = v.map(WString).getOrElse(WNull)
    WObject(
      Vector(
        "verifier" -> WString(VerifierVersion),
        "requirement" -> WString(
          "R4 (phase-05 record 881; integration-02 record 00 section 5): every exported edge's " +
            "evidence resolves, through the recorded bound lineage, to the J09 export, its J08 " +
            "pairs and the J11 ACCEPTED mappings naming the edge's endpoints and window"
        ),
        "status" -> WString(s.status),
        "graphRunId" -> WString(s.graphRunId),
        "manifestSchemaVersion" -> WString(s.manifestSchemaVersion),
        "manifestSha256" -> WString(s.manifestSha256),
        "edgeTableRows" -> num(s.edgeTableRows),
        "totalEdges" -> num(s.totalEdges),
        "verifiedEdges" -> num(s.verifiedEdges),
        "failedEdges" -> num(s.failedEdges),
        "orphanEvidenceKeys" -> num(s.orphanEvidenceKeys),
        "evidenceRows" -> num(s.evidenceRows),
        "failingEvidenceRows" -> num(s.failingEvidenceRows),
        "failingEvidence" -> WObject(
          Vector(
            "table" -> WString(FailingEvidenceTable),
            "rows" -> num(s.failingEvidenceRows),
            "completeness" -> WString(
              "every failing evidence row with its exact row reasons; the per-edge table's " +
                "failingEvidenceRefs is a preview of at most " + MaxRefsPerEdge + " per edge"
            ),
            "perEdgePreviewLimit" -> num(MaxRefsPerEdge.toLong),
            "columns" -> WArray(FailingEvidenceColumns.map { case (n, d) =>
              WObject(Vector("name" -> WString(n), "meaning" -> WString(d)))
            })
          )
        ),
        "lineage" -> WArray(s.lineage.map { l =>
          WObject(
            Vector(
              "role" -> WString(l.field),
              "recorded" -> opt(l.recorded),
              "bound" -> opt(l.bound),
              "passed" -> WBool(l.passed)
            )
          )
        }),
        "contentLineage" -> WArray(s.contentLineage.map { l =>
          WObject(
            Vector(
              "pin" -> WString(l.field),
              "recorded" -> opt(l.recorded),
              "bound" -> opt(l.bound),
              "passed" -> WBool(l.passed)
            )
          )
        }),
        "violations" -> WArray(s.violations.map { v =>
          WObject(
            Vector(
              "category" -> WString(v.category),
              "edges" -> num(v.edges),
              "affectedEdgeKeysListed" -> WArray(v.affectedEdgeKeys.map(WString))
            )
          )
        }),
        "reasonCodes" -> WArray(ReasonCodes.map(WString)),
        "notes" -> WArray(s.notes.map(WString))
      )
    )
  }

  /** Writes the per-edge table, the complete failing-evidence table (distributed, by its own
    * partitions) and the summary under `out` (which must not exist).
    */
  def write(spark: SparkSession, r: Result, out: Path): Either[CollabRefusal, (Path, String)] = {
    val fs = out.getFileSystem(spark.sparkContext.hadoopConfiguration)
    val dir = fs.makeQualified(out)
    if (fs.exists(dir)) Left(CollabRefusal(RefusalOutputExists, "output exists: " + dir))
    else {
      CollabGraph.inJobGroup(spark, JobGroupId, "CollabEdgeEvidenceVerifier.write") {
        r.perEdge
          .repartition(1)
          .sortWithinPartitions("window", "edgeId")
          .write
          .mode("errorifexists")
          .parquet(new Path(dir, PerEdgeTable).toString)
        r.failingEvidence
          .sortWithinPartitions("window", "edgeId", "evidenceRef")
          .write
          .mode("errorifexists")
          .parquet(new Path(dir, FailingEvidenceTable).toString)
      }
      val bytes = WireJson.render(summaryJson(r.summary)).getBytes(StandardCharsets.UTF_8)
      val path = new Path(dir, SummaryFileName)
      val os = fs.create(path, false)
      try os.write(bytes)
      finally os.close()
      Right((path, sha256(bytes)))
    }
  }

  // ---- CLI ----------------------------------------------------------------------------------------

  val Flags: Set[String] = Set(
    "graph-run",
    "export",
    "resolution-run",
    "resolution-run-id",
    "resolution-snapshot",
    "out",
    "max-listed"
  )

  /** Re-opens the bound inputs from the arguments. Returns them and the release action. */
  trait BoundOpener {
    def open(
        spark: SparkSession,
        args: Map[String, String]
    ): Either[CollabRefusal, (Bound, () => Unit)]
  }

  /** Production: the J09 export through `ExportInput.open` (`GraphExportReader`), the J11 run
    * through `ResolutionMappingSource.openProjected` (`ResolutionReader` + the DBLP projection onto
    * that same export). The J11 snapshot is the reader-validated completion's own.
    */
  object ProductionOpener extends BoundOpener {
    def open(
        spark: SparkSession,
        args: Map[String, String]
    ): Either[CollabRefusal, (Bound, () => Unit)] = {
      val missing =
        Vector("export", "resolution-run", "resolution-run-id", "resolution-snapshot")
          .filterNot(args.contains)
      if (missing.nonEmpty)
        Left(
          CollabRefusal(
            CollabRefusal.InvalidConfig,
            "missing " + missing.map("--" + _).mkString(", ")
          )
        )
      else
        for {
          input <- ExportInput.open(spark, new Path(args("export")))
          runId <- RunId
            .parse(args("resolution-run-id"))
            .left
            .map(e =>
              CollabRefusal(CollabRefusal.InvalidConfig, "--resolution-run-id: " + e.mkString("; "))
            )
          runDir <-
            try Right(Paths.get(args("resolution-run")))
            catch {
              case e: InvalidPathException =>
                Left(
                  CollabRefusal(CollabRefusal.InvalidConfig, "--resolution-run: " + e.getMessage)
                )
            }
          source <- ResolutionMappingSource
            .openProjected(spark, runDir, runId, args("resolution-snapshot"), input)
            .left
            .map(_.toCollab)
        } yield (Bound.of(input, source), () => source.release())
    }
  }

  /** Runs the verifier CLI; returns the exit code: 0 PASS, 1 FAIL or NO_EDGES_NOT_VERIFIED, 2
    * usage, 3 refusal. Every line printed goes to `log`.
    */
  def run(
      spark: SparkSession,
      argv: Array[String],
      opener: BoundOpener,
      log: String => Unit
  ): Int = {
    val parsed: Either[String, Map[String, String]] = {
      val pairs = argv.grouped(2).toVector
      pairs.collectFirst {
        case Array(k, _) if !k.startsWith("--") || !Flags.contains(k.drop(2)) => "unknown flag " + k
        case Array(k) => "flag " + k + " needs a value"
      } match {
        case Some(e) => Left(e)
        case None    =>
          val m = pairs.map(p => p(0).drop(2) -> p(1))
          if (m.map(_._1).distinct.size != m.size) Left("repeated flag") else Right(m.toMap)
      }
    }
    parsed match {
      case Left(problem) =>
        log("usage: " + problem); 2
      case Right(args) if !args.contains("graph-run") || !args.contains("out") =>
        log("usage: --graph-run and --out are required"); 2
      case Right(args) =>
        val maxListed =
          scala.util.Try(args.getOrElse("max-listed", DefaultMaxListed.toString).toInt).toOption
        if (maxListed.isEmpty) { log("usage: --max-listed must be an integer"); 2 }
        else
          opener.open(spark, args) match {
            case Left(r) =>
              log("refused " + r.code + ": " + r.detail)
              if (r.code == CollabRefusal.InvalidConfig) 2 else 3
            case Right((bound, release)) =>
              try
                verify(spark, new Path(args("graph-run")), bound, maxListed.get)
                  .flatMap(res =>
                    write(spark, res, new Path(args("out"))).map(w => (res, w))
                  ) match {
                  case Left(r) =>
                    log("refused " + r.code + ": " + r.detail); 3
                  case Right((res, (path, sha))) =>
                    res.summary.render.foreach(log)
                    log("summary " + path + " " + sha)
                    if (res.summary.passed) 0 else 1
                }
              finally release()
          }
    }
  }

  def main(argv: Array[String]): Unit = {
    val spark = SparkSession.builder().appName("scholarchain-collab-r4-verifier").getOrCreate()
    val code =
      try run(spark, argv, ProductionOpener, line => System.err.println(line))
      finally spark.stop()
    if (code != 0) sys.exit(code)
  }
}
