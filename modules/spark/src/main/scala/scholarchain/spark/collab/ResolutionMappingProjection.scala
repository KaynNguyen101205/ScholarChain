package scholarchain.spark.collab

import scala.util.Try

import org.apache.spark.rdd.RDD
import org.apache.spark.sql.{Column, DataFrame, SparkSession}
import org.apache.spark.sql.functions.{col, count, lit, when}
import org.apache.spark.storage.StorageLevel

import scholarchain.domain.{
  AuthorshipRecord,
  MatchOutcome,
  ResolutionUpstreamRole,
  RrcUpstream,
  SourceType
}
import scholarchain.domain.WireValue
import scholarchain.domain.WireValue._

/** One authorship row of a validated J11 run with the source class of its one `provenance.sources`
  * entry. Built on the executors; never returned to the driver.
  */
final case class SourcedMappingRow(
    mentionId: String,
    workId: String,
    resolution: String,
    researcherId: Option[String],
    sourceType: String,
    sourceClass: String
)

/** The LOCAL G1 mapping projection (SP-PROJ-1; owner order record 17 section 2, "A to D"): from a
  * fully validated `researcher-resolution-v1` run (J11) to the mapping rows of the DBLP mentions of
  * one J09 export.
  *
  * ORDER (owner order 2 A-D):
  *   - A. It starts only from a `ResolutionMappingSource`, which exists only over a
  *     `ResolutionReader.ValidatedResolution`: all six artifacts, every listed file, read, hashed,
  *     decoded and checked (a) to (g). No file or row is filtered before the reader returned Right,
  *     so an invalid record of any source, OpenAlex included, is still the reader's refusal.
  *   - B. Source per row: the row's `authorship-v1` `provenance.sources`, the schema's typed
  *     `SourceRef(sourceType: SourceType, snapshot, recordId)`. Policy `researcher-resolution-v1`
  *     section 7.6 ("Output provenance") and Appendix A.10 fix that an `authorship-v1` line's
  *     `sources` is "exactly the one `provenance.sources` entry of the mention's line", and X-7
  *     fixes that this entry's `sourceType` is the line's run of origin: `DBLP` for J01 (the
  *     `DBLP_EXTRACT` upstream), `OPENALEX` for J02 (the `SOURCE_NORMALIZE` upstream, "opened as an
  *     OpenAlex J02 run"). No ID prefix is read.
  *   - C. Exclusion: a row with exactly one entry of a DECLARED non-DBLP source, that is
  *     (`OPENALEX`, the snapshot of the completion's one `SOURCE_NORMALIZE` upstream), whose
  *     mentionId and workId are not in the J09 export, is excluded and counted by source type.
  *   - D. Every other row is either an in-scope DBLP row or an error: in scope exactly when it has
  *     one `DBLP` entry whose snapshot equals the `DBLP_EXTRACT` upstream's snapshot (which the
  *     adapter already bound to the J09 manifest's `run.upstream`). In-scope rows are checked for
  *     exact coverage of the export's mentions.
  *
  * ERROR CATEGORIES (each counted; any non-zero count refuses the projection, and an error row is
  * never counted as an exclusion). Rows, in this precedence, so the categories are disjoint:
  *   - SOURCE_REF_COUNT_INVALID: zero or several `sources` entries;
  *   - SOURCE_TYPE_UNDECLARED: one entry of a type that is neither DBLP nor a declared non-DBLP
  *     upstream's type;
  *   - NON_DBLP_SNAPSHOT_UNDECLARED: one OPENALEX entry whose snapshot is not the SOURCE_NORMALIZE
  *     upstream's;
  *   - DBLP_SNAPSHOT_NOT_BOUND: one DBLP entry whose snapshot is not the DBLP_EXTRACT upstream's;
  *   - NON_DBLP_ROW_IN_EXPORT: a declared non-DBLP row whose mentionId or workId is in the export;
  *   - DUPLICATE_DBLP_MAPPING: an in-scope DBLP row whose mentionId has more than one in-scope row;
  *   - UNEXPECTED_DBLP_MENTION: an in-scope DBLP row whose mentionId is not an export mention;
  *   - DBLP_WORK_MISMATCH: an in-scope DBLP row whose mentionId is an export mention under another
  *     workId (ambiguous). Export mentions:
  *   - MISSING_DBLP_MAPPING: an export mention with no in-scope DBLP row.
  *
  * WHAT PASSES. Rows keep mentionId, workId, researcherId as J11 wrote them; a null resolution is
  * UNCOVERED (policy section 6.3), every other status is unchanged; no identity component is
  * recomputed. With no error the in-scope DBLP rows are exactly the matched rows, one per export
  * mention.
  *
  * DISTRIBUTION. Classification is a narrow map over the reader's persisted records. Joins are
  * shuffles: for the projection's own jobs the session's broadcast thresholds are -1 and runtime
  * bloom filters are off, and the caller's values are restored afterwards. The only
  * driver-returning action is `count()`, in the job group `JobGroupId`.
  *
  * LIMITS. The rule is a Spark-local DRAFT (G5 open), not a shared contract. The source snapshot
  * comparison is the only binding the schema allows per row (`SourceRef` names a snapshot, not a
  * run); the run binding is the adapter's DBLP_EXTRACT check. No upstream run is reopened.
  */
object ResolutionMappingProjection {

  val RuleVersion: String = "dblp-source-projection-v0"

  val RuleStatus: String =
    "DRAFT Spark-local rule (SP-PROJ-1, owner order record 17 section 2); not a shared contract"

  val RuleText: String =
    "after ResolutionReader validated the whole J11 run: a row is in scope iff its one " +
      "provenance.sources entry is DBLP with the DBLP_EXTRACT upstream's snapshot; a row whose one " +
      "entry is OPENALEX with the SOURCE_NORMALIZE upstream's snapshot, outside the export, is " +
      "excluded and counted; every other row is an error; in-scope rows must cover the export's " +
      "mentions exactly, one row each; any error refuses"

  val JobGroupId: String = "scholarchain.collab-mapping-projection"

  val ClassInScopeDblp: String = "IN_SCOPE_DBLP"
  val ClassExcluded: String = "EXCLUDED_DECLARED_NON_DBLP"
  val ClassMatched: String = "MATCHED"

  val SourceRefCountInvalid: String = "SOURCE_REF_COUNT_INVALID"
  val SourceTypeUndeclared: String = "SOURCE_TYPE_UNDECLARED"
  val NonDblpSnapshotUndeclared: String = "NON_DBLP_SNAPSHOT_UNDECLARED"
  val DblpSnapshotNotBound: String = "DBLP_SNAPSHOT_NOT_BOUND"
  val NonDblpRowInExport: String = "NON_DBLP_ROW_IN_EXPORT"
  val DuplicateDblpMapping: String = "DUPLICATE_DBLP_MAPPING"
  val UnexpectedDblpMention: String = "UNEXPECTED_DBLP_MENTION"
  val DblpWorkMismatch: String = "DBLP_WORK_MISMATCH"
  val MissingDblpMapping: String = "MISSING_DBLP_MAPPING"

  /** Row errors decided by the source entry (and, for NON_DBLP_ROW_IN_EXPORT, by the export). */
  val SourceErrorCategories: Vector[String] = Vector(
    SourceRefCountInvalid,
    SourceTypeUndeclared,
    NonDblpSnapshotUndeclared,
    DblpSnapshotNotBound,
    NonDblpRowInExport
  )

  /** Row errors of in-scope DBLP rows against the export. */
  val CoverageErrorCategories: Vector[String] =
    Vector(DuplicateDblpMapping, UnexpectedDblpMention, DblpWorkMismatch)

  /** Every error category, in report order. MISSING_DBLP_MAPPING counts export mentions. */
  val ErrorCategories: Vector[String] =
    SourceErrorCategories ++ CoverageErrorCategories :+ MissingDblpMapping

  /** The projected statuses, sorted: the four wire outcomes and UNCOVERED (null). */
  val Statuses: Vector[String] =
    (MatchOutcome.values.map(_.wire) :+ ResolutionMappingSource.Uncovered).sorted

  /** The policy's pairing of upstream role and source type (X-7, section 7.6). */
  val DblpRole: ResolutionUpstreamRole = ResolutionUpstreamRole.DblpExtract
  val NonDblpRoles: Vector[(ResolutionUpstreamRole, SourceType)] =
    Vector(ResolutionUpstreamRole.SourceNormalize -> SourceType.OpenAlex)

  /** A source the run declares through one upstream: its role, the source type the policy pairs
    * with that role, and the upstream's run and snapshot.
    */
  final case class DeclaredSource(
      role: String,
      sourceType: String,
      runId: String,
      snapshot: String
  ) {
    def render: String = role + " " + sourceType + " " + runId + " / " + snapshot
  }

  /** What the rule reads from the completion: the DBLP source and the declared non-DBLP sources. */
  final case class Scope(dblp: DeclaredSource, nonDblp: Vector[DeclaredSource]) {
    def nonDblpSnapshot(sourceType: String): Option[String] =
      nonDblp.find(_.sourceType == sourceType).map(_.snapshot)
  }

  /** The scope of a completion's upstreams: exactly one entry for each role the rule reads. */
  def scopeOf(upstreams: Vector[RrcUpstream]): Either[String, Scope] = {
    def one(role: ResolutionUpstreamRole, t: SourceType): Either[String, DeclaredSource] =
      upstreams.filter(_.role == role) match {
        case Vector(u) => Right(DeclaredSource(role.wire, t.wire, u.runId.value, u.snapshot))
        case other     =>
          Left(
            "the resolution run completion must name exactly one " + role.wire +
              " upstream, found " + other.size
          )
      }
    for {
      d <- one(DblpRole, SourceType.Dblp)
      n <- NonDblpRoles.foldLeft[Either[String, Vector[DeclaredSource]]](Right(Vector.empty)) {
        case (acc, (r, t)) => acc.flatMap(v => one(r, t).map(v :+ _))
      }
    } yield Scope(d, n)
  }

  /** The source class of one row, from its `(sourceType wire, snapshot)` entries. Pure. */
  def sourceClassOf(refs: Seq[(String, String)], scope: Scope): String =
    refs match {
      case Seq((t, s)) =>
        if (t == SourceType.Dblp.wire) {
          if (s == scope.dblp.snapshot) ClassInScopeDblp else DblpSnapshotNotBound
        } else
          scope.nonDblpSnapshot(t) match {
            case Some(declared) if declared == s => ClassExcluded
            case Some(_)                         => NonDblpSnapshotUndeclared
            case None                            => SourceTypeUndeclared
          }
      case _ => SourceRefCountInvalid
    }

  /** The label a row's source type is reported under: the one entry's type, else NONE or MULTIPLE.
    */
  def sourceTypeLabel(refs: Seq[(String, String)]): String =
    refs match {
      case Seq((t, _)) => t
      case Seq()       => "NONE"
      case _           => "MULTIPLE"
    }

  private def refsOf(a: AuthorshipRecord): Vector[(String, String)] =
    a.provenance.sources.map(s => (s.sourceType.wire, s.snapshot))

  /** Every record with its source class, in a narrow map. */
  def sourcedRows(authorships: RDD[AuthorshipRecord], scope: Scope): RDD[SourcedMappingRow] =
    authorships.map { a =>
      val refs = refsOf(a)
      val r = ResolutionMappingSource.rowOf(a)
      SourcedMappingRow(
        r.mentionId,
        r.workId,
        r.resolution,
        r.researcherId,
        sourceTypeLabel(refs),
        sourceClassOf(refs, scope)
      )
    }

  /** The projected rows: the in-scope DBLP records as `MappingRow`s, in a narrow filter and map.
    * Only a projection with no error is ever used, so they are exactly the matched rows.
    */
  def projectedRows(authorships: RDD[AuthorshipRecord], scope: Scope): RDD[MappingRow] =
    authorships
      .filter(a => sourceClassOf(refsOf(a), scope) == ClassInScopeDblp)
      .map(ResolutionMappingSource.rowOf)

  // ---- diagnostics ------------------------------------------------------------------------------

  /** The typed, deterministic summary of one projection (driver-side counts only).
    *
    * `excludedBySourceType` has one entry per declared non-DBLP source type; `projectedByStatus`
    * one per status of `Statuses` (over the matched rows); `errors` one per `ErrorCategories`
    * entry, in that order, all present. `exportMentions` counts the export's distinct mentionIds.
    */
  final case class Diagnostics(
      ruleVersion: String,
      scope: Scope,
      exportRunId: Option[String],
      exportManifestSha256: Option[String],
      totalRows: Long,
      excludedBySourceType: Vector[(String, Long)],
      inScopeDblpRows: Long,
      matchedRows: Long,
      exportMentions: Long,
      exportMentionsWithInScopeRows: Long,
      projectedByStatus: Vector[(String, Long)],
      errors: Vector[(String, Long)]
  ) {
    def error(category: String): Long = errors.find(_._1 == category).map(_._2).getOrElse(0L)
    def excludedRows: Long = excludedBySourceType.map(_._2).sum
    def sourceErrorRows: Long = SourceErrorCategories.map(error).sum
    def coverageErrorRows: Long = CoverageErrorCategories.map(error).sum
    def errorRows: Long = sourceErrorRows + coverageErrorRows
    def hasErrors: Boolean = errors.exists(_._2 != 0L)

    /** The explicit reconciliation; every check must hold. */
    def reconciliation: Vector[(String, Boolean)] =
      Vector(
        "totalRows = excludedRows + inScopeDblpRows + sourceErrorRows" ->
          (totalRows == excludedRows + inScopeDblpRows + sourceErrorRows),
        "inScopeDblpRows = matchedRows + coverageErrorRows" ->
          (inScopeDblpRows == matchedRows + coverageErrorRows),
        "exportMentions = MISSING_DBLP_MAPPING + exportMentionsWithInScopeRows" ->
          (exportMentions == error(MissingDblpMapping) + exportMentionsWithInScopeRows),
        "matchedRows <= exportMentionsWithInScopeRows" ->
          (matchedRows <= exportMentionsWithInScopeRows),
        "sum(projectedByStatus) = matchedRows" -> (projectedByStatus.map(_._2).sum == matchedRows),
        "no error: matchedRows = exportMentions = inScopeDblpRows" ->
          (hasErrors || (matchedRows == exportMentions && matchedRows == inScopeDblpRows))
      )

    def reconciles: Boolean = reconciliation.forall(_._2)

    /** One line per fact, in a fixed order. */
    def render: Vector[String] = {
      def kv(xs: Vector[(String, Long)]): String =
        xs.map { case (k, v) => k + "=" + v }.mkString(" ")
      Vector(
        "rule=" + ruleVersion,
        "dblpSource=" + scope.dblp.render,
        "excludedSources=" + scope.nonDblp.map(_.render).mkString("; "),
        "export=" + exportRunId.getOrElse("none") + " manifest " +
          exportManifestSha256.getOrElse("none"),
        "totalRows=" + totalRows,
        "excludedRows=" + excludedRows + " (" + kv(excludedBySourceType) + ")",
        "inScopeDblpRows=" + inScopeDblpRows,
        "matchedRows=" + matchedRows,
        "exportMentions=" + exportMentions,
        "exportMentionsWithInScopeRows=" + exportMentionsWithInScopeRows,
        "projectedByStatus " + kv(projectedByStatus),
        "errorRows=" + errorRows + " (source " + sourceErrorRows + ", coverage " +
          coverageErrorRows + "); missingExportMentions=" + error(MissingDblpMapping),
        "errors " + kv(errors)
      ) ++ reconciliation.map { case (n, ok) =>
        "reconciliation " + (if (ok) "PASS " else "FAIL ") + n
      }
    }

    /** The refusal detail: every error category with its count, then the counts. */
    def refusalDetail: String =
      ruleVersion + " refused: " + errors.map { case (k, v) => k + "=" + v }.mkString(", ") +
        "; totalRows=" + totalRows + ", excludedRows=" + excludedRows + " (" +
        excludedBySourceType.map { case (k, v) => k + "=" + v }.mkString(", ") +
        "), inScopeDblpRows=" + inScopeDblpRows + ", matchedRows=" + matchedRows +
        ", exportMentions=" + exportMentions + ", sourceErrorRows=" + sourceErrorRows +
        ", coverageErrorRows=" + coverageErrorRows +
        (if (reconciles) ""
         else
           "; reconciliation failed: " +
             reconciliation.filterNot(_._2).map(_._1).mkString("; "))
  }

  /** The SQL settings the projection's own jobs run under; the caller's values are restored. */
  private val SessionSettings: Vector[(String, String)] = Vector(
    "spark.sql.autoBroadcastJoinThreshold" -> "-1",
    "spark.sql.adaptive.autoBroadcastJoinThreshold" -> "-1",
    "spark.sql.optimizer.runtime.bloomFilter.enabled" -> "false"
  )

  private def inProjectionSession[T](spark: SparkSession)(body: => T): T = {
    val explicit = spark.conf.getAll
    val previous = SessionSettings.map { case (k, _) => k -> explicit.get(k) }
    SessionSettings.foreach { case (k, v) => spark.conf.set(k, v) }
    try CollabGraph.inJobGroup(spark, JobGroupId, "ResolutionMappingProjection")(body)
    finally
      previous.foreach {
        case (k, Some(v)) => spark.conf.set(k, v)
        case (k, None)    => spark.conf.unset(k)
      }
  }

  /** Classifies every record and counts every class against the export. Counts only. */
  def diagnose(
      spark: SparkSession,
      authorships: RDD[AuthorshipRecord],
      scope: Scope,
      input: CollabInput
  ): Diagnostics =
    inProjectionSession(spark) {
      import spark.implicits._
      val sourced = spark.createDataset(sourcedRows(authorships, scope)).toDF()
      val exportPairs = input.mentions
        .toDF()
        .select("mentionId", "workId")
        .filter(col("mentionId").isNotNull && col("workId").isNotNull)
        .distinct()
      val exportMentionIds = exportPairs.select("mentionId").distinct()
      val exportWorkIds = input.works
        .toDF()
        .select("workId")
        .union(input.mentions.toDF().select("workId"))
        .filter(col("workId").isNotNull)
        .distinct()
      val inScope = col("sourceClass") === lit(ClassInScopeDblp)
      val excluded = col("sourceClass") === lit(ClassExcluded)
      val perMention =
        sourced.filter(inScope).groupBy("mentionId").agg(count(lit(1)).as("__rowsForMention"))
      val classified: DataFrame = sourced
        .join(exportMentionIds.withColumn("__inMention", lit(true)), Seq("mentionId"), "left")
        .join(exportWorkIds.withColumn("__inWork", lit(true)), Seq("workId"), "left")
        .join(exportPairs.withColumn("__inPair", lit(true)), Seq("mentionId", "workId"), "left")
        .join(perMention, Seq("mentionId"), "left")
        .withColumn(
          "category",
          when(
            excluded && (col("__inMention").isNotNull || col("__inWork").isNotNull),
            lit(NonDblpRowInExport)
          )
            .when(excluded, lit(ClassExcluded))
            .when(inScope && col("__rowsForMention") > 1L, lit(DuplicateDblpMapping))
            .when(inScope && col("__inMention").isNull, lit(UnexpectedDblpMention))
            .when(inScope && col("__inPair").isNull, lit(DblpWorkMismatch))
            .when(inScope, lit(ClassMatched))
            .otherwise(col("sourceClass"))
        )
        .select("mentionId", "workId", "resolution", "sourceType", "sourceClass", "category")
        .persist(StorageLevel.MEMORY_AND_DISK)
      try {
        def n(c: Column): Long = classified.filter(c).count()
        val category = col("category")
        val total = classified.count()
        val excludedBy = scope.nonDblp.map(s =>
          s.sourceType -> n(
            category === lit(ClassExcluded) && col("sourceType") === lit(s.sourceType)
          )
        )
        val inScopeRows = n(inScope)
        val matched = category === lit(ClassMatched)
        val matchedRows = n(matched)
        val byStatus = Statuses.map(s => s -> n(matched && col("resolution") === lit(s)))
        val inScopeIds = sourced.filter(inScope).select("mentionId").distinct()
        val exportMentions = exportMentionIds.count()
        val missing = exportMentionIds.join(inScopeIds, Seq("mentionId"), "left_anti").count()
        val withInScope = exportMentionIds.join(inScopeIds, Seq("mentionId"), "left_semi").count()
        val rowErrors =
          (SourceErrorCategories ++ CoverageErrorCategories).map(c => c -> n(category === lit(c)))
        Diagnostics(
          ruleVersion = RuleVersion,
          scope = scope,
          exportRunId = input.provenance.exportRunId,
          exportManifestSha256 = input.provenance.manifestSha256,
          totalRows = total,
          excludedBySourceType = excludedBy,
          inScopeDblpRows = inScopeRows,
          matchedRows = matchedRows,
          exportMentions = exportMentions,
          exportMentionsWithInScopeRows = withInScope,
          projectedByStatus = byStatus,
          errors = rowErrors :+ (MissingDblpMapping -> missing)
        )
      } finally {
        classified.unpersist(blocking = false)
        ()
      }
    }

  // ---- recording: the manifest revision v2 block --------------------------------------------------

  /** The `inputs.mapping.projection` block of a `collab-graph-run-manifest-v2` manifest.
    *
    * `export` (SP-PROJ-2, CR-PROJ-1 finding 2) is the identity of the J09 export the rule projected
    * onto: `exportRunId` and `manifestSha256`, each the input provenance's value or null (a
    * FLAT_SYNTHETIC input has neither). Both the publishing rule and `manifestProblem` require it
    * to equal the run's own input record (`inputs.exportRunId`, `inputs.manifestSha256`).
    */
  def manifestBlock(d: Diagnostics): WireValue = {
    def opt(s: Option[String]): WireValue = s.map(WString).getOrElse(WNull)
    def num(n: Long): WireValue = WNumber(n.toString)
    def counts(xs: Vector[(String, Long)]): WireValue =
      WObject(xs.map { case (k, v) => k -> num(v) })
    def source(s: DeclaredSource): WireValue =
      WObject(
        Vector(
          "role" -> WString(s.role),
          "sourceType" -> WString(s.sourceType),
          "runId" -> WString(s.runId),
          "snapshot" -> WString(s.snapshot)
        )
      )
    WObject(
      Vector(
        "rule" -> WString(d.ruleVersion),
        "ruleStatus" -> WString(RuleStatus),
        "ruleText" -> WString(RuleText),
        "export" -> WObject(
          Vector(
            "exportRunId" -> opt(d.exportRunId),
            "manifestSha256" -> opt(d.exportManifestSha256)
          )
        ),
        "dblpSource" -> source(d.scope.dblp),
        "excludedSources" -> WArray(d.scope.nonDblp.map(source)),
        "counts" -> counts(
          Vector(
            "totalRows" -> d.totalRows,
            "excludedRows" -> d.excludedRows,
            "inScopeDblpRows" -> d.inScopeDblpRows,
            "matchedRows" -> d.matchedRows,
            "exportMentions" -> d.exportMentions,
            "exportMentionsWithInScopeRows" -> d.exportMentionsWithInScopeRows,
            "errorRows" -> d.errorRows
          )
        ),
        "excludedBySourceType" -> counts(d.excludedBySourceType),
        "projectedByStatus" -> counts(d.projectedByStatus),
        "errors" -> counts(d.errors),
        "reconciliation" -> WArray(d.reconciliation.map { case (name, ok) =>
          WObject(Vector("check" -> WString(name), "passed" -> WBool(ok)))
        })
      )
    )
  }

  /** The publishing rule of a projection record (checked by `CollabOutputs.write` before anything
    * is created): only on a RESOLUTION, RESOLUTION_RUN mapping, with no error, reconciled, with its
    * DBLP source equal to the mapping's binding, and (SP-PROJ-2, CR-PROJ-1 finding 2) with its
    * export identity (`exportRunId`, `exportManifestSha256`, both optional) equal to the build
    * input's provenance (`input.exportRunId`, `input.manifestSha256`), and its `matchedRows` equal
    * to the mapping's row count as the build counted it (`mappingRows`, the run's `mapping.rows`;
    * none recorded is a problem). A projection made on one export and published with a build on
    * another is refused here; two inputs whose identities are both absent (FLAT_SYNTHETIC) are not
    * told apart.
    */
  def publishingProblem(
      p: MappingProvenance,
      input: InputProvenance,
      mappingRows: Option[Long]
  ): Option[String] =
    p.projection.flatMap { d =>
      def render(run: Option[String], sha: Option[String]): String =
        run.getOrElse("none") + " manifest " + sha.getOrElse("none")
      if (p.kind != MentionMapping.KindResolution)
        Some("a projection is recorded only for a RESOLUTION mapping, got kind " + p.kind)
      else if (p.contentOrigin != MappingContent.OriginResolutionRun)
        Some("a projection is recorded only for a RESOLUTION_RUN mapping, got " + p.contentOrigin)
      else if (d.ruleVersion != RuleVersion) Some("unknown projection rule " + d.ruleVersion)
      else if (d.hasErrors) Some("a projection with errors is never published: " + d.refusalDetail)
      else if (!d.reconciles) Some("the projection does not reconcile: " + d.refusalDetail)
      else if (
        d.scope.dblp.runId != p.boundUpstreamRunId || d.scope.dblp.snapshot != p.boundSnapshot
      )
        Some(
          "the projection's DBLP source " + d.scope.dblp.render + " is not the mapping binding " +
            p.boundUpstreamRunId + " / " + p.boundSnapshot
        )
      else if (d.exportRunId != input.exportRunId || d.exportManifestSha256 != input.manifestSha256)
        Some(
          "the projection's export " + render(d.exportRunId, d.exportManifestSha256) +
            " is not the build input's export " + render(input.exportRunId, input.manifestSha256)
        )
      else
        mappingRows match {
          case Some(n) if n == d.matchedRows => None
          case Some(n)                       =>
            Some(
              "the projection's matchedRows " + d.matchedRows + " is not the mapping's row count " +
                "(mapping.rows) " + n
            )
          case None => Some("the mapping's row count (mapping.rows) is not recorded")
        }
    }

  /** The v2-only rule `CollabOutputs.readVerified` applies to a manifest: the projection block is
    * present, names this rule, records no error, and its counts reconcile with one another, with
    * the mapping binding and with the run's own `mapping.rows` count. Left is the problem.
    *
    * SP-PROJ-2 adds, all refused as malformed:
    *   - (TE P-19) the exclusions must agree with the declared sources the block records:
    *     `excludedSources` is an array of objects, each with a string `sourceType`, no type twice;
    *     the keys of `excludedBySourceType` are exactly those source types (its counts are
    *     non-negative integers summing to `excludedRows`, as before); and `excludedRows > 0` needs
    *     a non-empty `excludedSources`. A count moved to an undeclared type, or exclusions kept
    *     after `excludedSources` is emptied, is refused;
    *   - (CR-PROJ-1 finding 2) `export.exportRunId` and `export.manifestSha256`, each a string or
    *     null, equal the manifest's own `inputs.exportRunId` and `inputs.manifestSha256` (present,
    *     string or null).
    * LIMITS: internal consistency only. The manifest is unsigned, so a rewrite that keeps every
    * relation (counts, keys, identities) is not detected, and nothing here reopens the export or
    * the J11 run; `ruleStatus`, `ruleText` and the other `excludedSources` fields are not checked.
    */
  def manifestProblem(manifest: Map[String, WireValue]): Option[String] = {
    def obj(v: Option[WireValue], what: String): Either[String, Map[String, WireValue]] =
      v match {
        case Some(WObject(f)) => Right(f.toMap)
        case _                => Left("v2 manifest: " + what + " is not an object")
      }
    def str(m: Map[String, WireValue], k: String, what: String): Either[String, String] =
      m.get(k) match {
        case Some(WString(s)) => Right(s)
        case _                => Left("v2 manifest: " + what + "." + k + " is not a string")
      }
    def long(v: Option[WireValue], what: String): Either[String, Long] =
      v match {
        case Some(WNumber(t)) if t.nonEmpty && t.forall(_.isDigit) =>
          Try(t.toLong).toOption.toRight("v2 manifest: " + what + " is out of range")
        case _ => Left("v2 manifest: " + what + " is not a non-negative integer")
      }
    def longs(m: Map[String, WireValue], what: String): Either[String, Map[String, Long]] =
      m.toVector.foldLeft[Either[String, Map[String, Long]]](Right(Map.empty)) {
        case (acc, (k, v)) => acc.flatMap(r => long(Some(v), what + "." + k).map(n => r + (k -> n)))
      }
    def optStr(m: Map[String, WireValue], k: String, what: String): Either[String, Option[String]] =
      m.get(k) match {
        case Some(WString(s)) => Right(Some(s))
        case Some(WNull)      => Right(None)
        case _                => Left("v2 manifest: " + what + "." + k + " is not a string or null")
      }
    def check(ok: Boolean, problem: => String): Either[String, Unit] =
      if (ok) Right(()) else Left("v2 manifest: " + problem)
    val result = for {
      inputs <- obj(manifest.get("inputs"), "inputs")
      mapping <- obj(inputs.get("mapping"), "inputs.mapping")
      p <- obj(mapping.get("projection"), "inputs.mapping.projection")
      kind <- str(mapping, "kind", "inputs.mapping")
      origin <- str(mapping, "contentOrigin", "inputs.mapping")
      boundRun <- str(mapping, "boundUpstreamRunId", "inputs.mapping")
      boundSnap <- str(mapping, "boundSnapshot", "inputs.mapping")
      _ <- check(kind == MentionMapping.KindResolution, "a projection needs a RESOLUTION mapping")
      _ <- check(
        origin == MappingContent.OriginResolutionRun,
        "a projection needs a RESOLUTION_RUN mapping"
      )
      rule <- str(p, "rule", "projection")
      _ <- check(rule == RuleVersion, "unknown projection rule " + rule)
      dblp <- obj(p.get("dblpSource"), "projection.dblpSource")
      dRun <- str(dblp, "runId", "projection.dblpSource")
      dSnap <- str(dblp, "snapshot", "projection.dblpSource")
      _ <- check(
        dRun == boundRun && dSnap == boundSnap,
        "the projection's DBLP source is not the mapping binding"
      )
      exportBlock <- obj(p.get("export"), "projection.export")
      eRun <- optStr(exportBlock, "exportRunId", "projection.export")
      eSha <- optStr(exportBlock, "manifestSha256", "projection.export")
      inRun <- optStr(inputs, "exportRunId", "inputs")
      inSha <- optStr(inputs, "manifestSha256", "inputs")
      _ <- check(
        eRun == inRun && eSha == inSha,
        "the projection's export " + eRun.getOrElse("null") + " / " + eSha.getOrElse("null") +
          " is not the run's input export " + inRun.getOrElse("null") + " / " +
          inSha.getOrElse("null")
      )
      c <- obj(p.get("counts"), "projection.counts").flatMap(longs(_, "projection.counts"))
      excludedBy <- obj(p.get("excludedBySourceType"), "projection.excludedBySourceType")
        .flatMap(longs(_, "projection.excludedBySourceType"))
      byStatus <- obj(p.get("projectedByStatus"), "projection.projectedByStatus")
        .flatMap(longs(_, "projection.projectedByStatus"))
      errors <- obj(p.get("errors"), "projection.errors").flatMap(longs(_, "projection.errors"))
      keys = Vector(
        "totalRows",
        "excludedRows",
        "inScopeDblpRows",
        "matchedRows",
        "exportMentions",
        "exportMentionsWithInScopeRows",
        "errorRows"
      )
      _ <- check(keys.forall(c.contains), "projection.counts needs " + keys.mkString(", "))
      _ <- check(
        errors.keySet == ErrorCategories.toSet,
        "projection.errors must list exactly " + ErrorCategories.mkString(", ")
      )
      _ <- check(
        errors.values.forall(_ == 0L) && c("errorRows") == 0L,
        "a published projection records no error"
      )
      _ <- check(
        byStatus.keySet == Statuses.toSet,
        "projection.projectedByStatus must list exactly " + Statuses.mkString(", ")
      )
      _ <- check(
        excludedBy.values.sum == c("excludedRows"),
        "excludedBySourceType does not sum to excludedRows"
      )
      declared <- p.get("excludedSources") match {
        case Some(WArray(items)) =>
          items.foldLeft[Either[String, Vector[String]]](Right(Vector.empty)) {
            case (acc, WObject(f)) =>
              acc.flatMap(v =>
                str(f.toMap, "sourceType", "projection.excludedSources[]").map(v :+ _)
              )
            case (acc, _) =>
              acc.flatMap(_ => Left("v2 manifest: projection.excludedSources[] is not an object"))
          }
        case _ => Left("v2 manifest: projection.excludedSources is not an array")
      }
      _ <- check(
        declared.distinct.size == declared.size,
        "projection.excludedSources names a source type twice: " + declared.mkString(", ")
      )
      _ <- check(
        excludedBy.keySet == declared.toSet,
        "the excludedBySourceType keys (" + excludedBy.keySet.toVector.sorted.mkString(", ") +
          ") are not exactly the source types of excludedSources (" +
          declared.sorted.mkString(", ") + ")"
      )
      _ <- check(
        c("excludedRows") == 0L || declared.nonEmpty,
        "excludedRows " + c("excludedRows") + " with no declared excluded source"
      )
      _ <- check(
        c("totalRows") == c("excludedRows") + c("inScopeDblpRows"),
        "totalRows != excludedRows + inScopeDblpRows"
      )
      _ <- check(
        c("inScopeDblpRows") == c("matchedRows") && c("matchedRows") == c("exportMentions") &&
          c("exportMentions") == c("exportMentionsWithInScopeRows"),
        "inScopeDblpRows, matchedRows, exportMentions and exportMentionsWithInScopeRows differ"
      )
      _ <- check(byStatus.values.sum == c("matchedRows"), "projectedByStatus != matchedRows")
      runCounts <- obj(manifest.get("counts"), "counts")
      mappingRows <- long(runCounts.get("mapping.rows"), "counts.mapping.rows")
      _ <- check(mappingRows == c("matchedRows"), "counts.mapping.rows != projection matchedRows")
      recon <- p.get("reconciliation") match {
        case Some(WArray(items)) => Right(items)
        case _                   => Left("v2 manifest: projection.reconciliation is not an array")
      }
      _ <- check(
        recon.nonEmpty && recon.forall {
          case WObject(f) => f.toMap.get("passed").contains(WBool(true))
          case _          => false
        },
        "a projection reconciliation check did not pass"
      )
    } yield ()
    result.left.toOption
  }
}
