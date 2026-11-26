package scholarchain.spark.collab

import scala.collection.mutable.ArrayBuffer

import org.apache.spark.sql.{Column, DataFrame, SparkSession}
import org.apache.spark.sql.execution.SparkPlan
import org.apache.spark.sql.execution.adaptive.AdaptiveSparkPlanExec
import org.apache.spark.sql.execution.exchange.{BroadcastExchangeLike, ShuffleExchangeLike}
import org.apache.spark.sql.functions._

import scholarchain.domain.{MentionId, ResearcherId, RunId, StableIds, TimeWindow, WorkId}
import scholarchain.spark.collab.CollabModel._

/** One output table of a graph run. `windowed` tables are written partitioned by `window`. */
final case class OutputTable(
    name: String,
    frame: DataFrame,
    windowed: Boolean,
    sortKeys: Seq[String]
)

/** One invariant: the run computes `actual` and compares it with `expected`. */
final case class InvariantResult(name: String, expected: Long, actual: Long) {
  def passed: Boolean = expected == actual
}

/** A built (not yet written) graph run. Every frame is lazy or checkpointed; nothing is on the
  * driver except the counts.
  */
final class CollabResult(
    val config: CollabConfig,
    val input: InputProvenance,
    val mapping: MappingProvenance,
    val evidenceClass: String,
    val tables: Vector[OutputTable],
    val counts: Vector[(String, Long)],
    val invariants: Vector[InvariantResult],
    val algorithms: Vector[(String, String)],
    val shuffleEvidence: Vector[(String, Int)],
    val inputPartitions: Vector[(String, Int)],
    persisted: Vector[DataFrame],
    /** The effective incomplete-work policy (SP-G4-1). The default keeps every existing
      * construction meaning the historical fixture rule.
      */
    val policy: String = IncompleteWorkPolicy.FixtureCompleteWork1,
    /** The bound-input lineage stamped on edge evidence; recorded for a G4 run only. */
    val lineage: Option[EvidenceLineage] = None
) {
  def isG4: Boolean = policy == IncompleteWorkPolicy.G4ResolvedPairs

  def table(name: String): DataFrame =
    tables
      .find(_.name == name)
      .map(_.frame)
      .getOrElse(throw new NoSuchElementException("no output table " + name))

  def count(name: String): Long =
    counts.find(_._1 == name).map(_._2).getOrElse(throw new NoSuchElementException(name))

  def invariantsPassed: Boolean = invariants.forall(_.passed)

  def release(): Unit = persisted.foreach(_.unpersist(blocking = false))
}

/** Builds the temporal weighted coauthorship graph and its analytics from mention-level input plus
  * a mention-to-researcher mapping, entirely in Spark.
  *
  * WHAT IT MEASURES, per closed year window (every metric names its window):
  *   - P works: distinct included canonical works of the researcher in the window.
  *   - C distinct coauthors: distinct neighbours in the window's graph.
  *   - T coauthor slots: sum over the researcher's works of (distinct canonical team size - 1).
  *   - A average coauthors per work: T / P, exact as coauthorSlots / works.
  *   - M max coauthors on one work, with EVERY tied work; maxTeamSize = M + 1 is the team size
  *     (authors), kept distinct from the coauthor count.
  *   - W collaboration weight: sum of incident edge weights (distinct shared works). Breadth (C),
  *     intensity (W) and team size (maxTeamSize, T) stay separate columns; no score combines them.
  *
  * CANONICALIZATION: mentions join the mapping on mentionId. A team is the set of DISTINCT
  * researchers of a canonical work, so two mentions of one researcher on one work count once and
  * make no self-pair. Canonical work = J09 workId (identity-v0): duplicate source works are not
  * merged because no work-merge contract exists. Under the fixture rule FX-COMPLETE-WORK-1 (record
  * 21) a work with an integrity-rejected mention row, a non-ACCEPTED mention or no author mentions
  * is excluded entirely from the graph and kept in the evidence tables with every applicable
  * reason. Under the explicitly selected owner policy G4-RESOLVED-PAIRS-v0 (SP-G4-1,
  * `IncompleteWorkPolicy`) identity status never excludes a work: a mention pair is kept only when
  * both mentions are ACCEPTED to two different researchers, the work keeps its other pairs, team
  * sizes (T, M, maxTeamSize, A) are RESOLVED-SUBSET measures, and the run adds the
  * `mention-pair-candidates` and `edge-evidence` tables (`edge-evidence-v0`, verified by
  * `CollabEdgeEvidenceVerifier`); integrity-rejected rows still exclude their whole work.
  *
  * DISTRIBUTION: the only driver-returning action is `count()`. Joins and aggregations are shuffles
  * (listed in `shuffleEvidence`); windows are assigned by a narrow `explode` over a literal window
  * array, never by a broadcast; `spark.sql.autoBroadcastJoinThreshold` is set to -1 so no join
  * collects a side to the driver, and runtime bloom filters (a driver-returning scalar subquery)
  * are off. Canonical authorships, edges and adjacency are reliable checkpoints; iterative state is
  * checkpointed every `checkpointInterval` iterations.
  */
object CollabGraph {

  val JobGroupId: String = "scholarchain.collab-graph"

  /** Exclusion reason -> window-summary column counting works for which it applies (R5). */
  val ReasonColumns: Seq[(String, String)] = Seq(
    ExclusionIntegrity -> "excludedIntegrityRejected",
    ExclusionIncomplete -> "excludedUnresolved",
    ExclusionConflict -> "excludedConflict",
    ExclusionMappingRejected -> "excludedMappingRejected",
    ExclusionUncovered -> "excludedUncovered",
    ExclusionNoMentions -> "excludedNoAuthorMentions"
  )

  /** G4 only (SP-G4-1): the extra window-summary reason column. */
  val G4ReasonColumns: Seq[(String, String)] =
    Seq(IncompleteWorkPolicy.ExclusionIntegrityPair -> "excludedIntegrityRejectedPair")

  /** Shuffle and broadcast exchanges in a frame's physical plan. Cached or checkpointed inputs are
    * leaves, so only the exchanges added by this frame count. Planning only; no job runs.
    */
  def planExchanges(df: DataFrame): (Int, Int) = {
    def walk(p: SparkPlan): (Int, Int) =
      p.collect {
        case a: AdaptiveSparkPlanExec => walk(a.inputPlan)
        case _: ShuffleExchangeLike   => (1, 0)
        case _: BroadcastExchangeLike => (0, 1)
      }.foldLeft((0, 0)) { case ((s, b), (x, y)) => (s + x, b + y) }
    walk(df.queryExecution.executedPlan)
  }

  /** Sets the session state the graph run relies on. It mutates the session configuration. */
  def prepareSession(spark: SparkSession, config: CollabConfig): Unit = {
    spark.conf.set("spark.sql.autoBroadcastJoinThreshold", "-1")
    spark.conf.set("spark.sql.adaptive.autoBroadcastJoinThreshold", "-1")
    // Spark 3.5 can inject a runtime bloom filter into a join: a scalar subquery that aggregates one
    // side and returns the filter to the driver. Off, so no query returns anything but a count.
    spark.conf.set("spark.sql.optimizer.runtime.bloomFilter.enabled", "false")
    spark.sparkContext.setCheckpointDir(config.checkpointDir)
  }

  /** Runs `body` in this object's job group, restoring the caller's group afterwards. */
  def inJobGroup[T](spark: SparkSession, group: String, description: String)(body: => T): T = {
    val sc = spark.sparkContext
    val previous =
      Vector("spark.jobGroup.id", "spark.job.description", "spark.job.interruptOnCancel")
        .map(key => key -> sc.getLocalProperty(key))
    sc.setJobGroup(group, description, interruptOnCancel = false)
    try body
    finally previous.foreach { case (key, value) => sc.setLocalProperty(key, value) }
  }

  def validateConfig(config: CollabConfig): Option[String] = {
    val problems = ArrayBuffer.empty[String]
    if (!RunId.isValid(config.graphRunId)) problems += "graphRunId must be run-<32 hex>"
    if (config.windows.isEmpty) problems += "at least one window is required"
    config.windows.foreach { w =>
      if (TimeWindow.create(w.startYear, w.endYear).isLeft)
        problems += "invalid window " + w.id + " (years 1000..9999, start <= end)"
    }
    if (config.windows.map(_.id).distinct.size != config.windows.size)
      problems += "windows must be distinct"
    config.comparisons.foreach { c =>
      if (!config.windows.contains(c.earlier) || !config.windows.contains(c.later))
        problems += "comparison " + c.id + " names a window that is not configured"
    }
    if (config.pathQueries.distinct.size != config.pathQueries.size)
      problems += "path queries must be distinct (a duplicate would repeat paths and path-hops rows)"
    config.maxPathWalkSteps.foreach { n =>
      if (n < 0) problems += "maxPathWalkSteps must be >= 0"
    }
    config.pathQueries.foreach { q =>
      if (q.source == null || q.source.isEmpty || q.target == null || q.target.isEmpty)
        problems += "a path query endpoint is empty"
    }
    config.suppliedPartition.foreach { p =>
      if (p.memberships.map(_._1).distinct.size != p.memberships.size)
        problems += "supplied partition lists a researcher twice"
      if (p.label == null || p.label.isEmpty) problems += "supplied partition needs a label"
    }
    if (config.lpa.maxIterations < 1) problems += "lpa.maxIterations must be >= 1"
    if (config.checkpointInterval < 1) problems += "checkpointInterval must be >= 1"
    if (config.maxComponentIterations < 1) problems += "maxComponentIterations must be >= 1"
    if (config.maxCorenessRounds < 1) problems += "maxCorenessRounds must be >= 1"
    if (config.maxPathDepth < 1) problems += "maxPathDepth must be >= 1"
    if (config.outputPartitions < 1) problems += "outputPartitions must be >= 1"
    if (config.checkpointDir == null || config.checkpointDir.isEmpty)
      problems += "checkpointDir is required"
    config.incompleteWorkPolicy.foreach { p =>
      if (!IncompleteWorkPolicy.Known.contains(p))
        problems += "unknown incomplete-work policy " + p + " (known: " +
          IncompleteWorkPolicy.Known.mkString(", ") + ")"
      else if (p == IncompleteWorkPolicy.G4ResolvedPairs && config.authorizeFixtureRuleOnRealInput)
        problems += "the fixture-rule authorization (--authorize-fixture-rule-on-real-input) " +
          "applies to " + IncompleteWorkRule + " only; it never selects or accompanies " +
          IncompleteWorkPolicy.G4ResolvedPairs
    }
    if (problems.isEmpty) None else Some(problems.mkString("; "))
  }

  /** The run's evidence class, from the input and mapping classes. */
  def evidenceClassOf(input: InputProvenance, mapping: MappingProvenance): String =
    if (input.evidenceClass == "SYNTHETIC") "SYNTHETIC"
    else if (mapping.kind == MentionMapping.KindFixture) "SYNTHETIC_DERIVED"
    else if (input.evidenceClass.startsWith("REAL")) "REAL_SAMPLE_DERIVED"
    else "UNCLASSIFIED"

  /** A plain statement of what the run's evidence is, from the input's and mapping's own classes.
    * It never calls synthetic input "real".
    */
  def evidenceNoteOf(input: InputProvenance, mapping: MappingProvenance): String = {
    val base = "input " + input.kind + " of evidence class " + input.evidenceClass + "; mapping " +
      mapping.kind + " " + mapping.label + " of evidence class " + mapping.evidenceClass
    evidenceClassOf(input, mapping) match {
      case "SYNTHETIC"         => base + "; synthetic input: never real researcher evidence"
      case "SYNTHETIC_DERIVED" =>
        base + "; real-derived mention rows with a SYNTHETIC mapping: not real integration and " +
          "no real researcher identity"
      case "REAL_SAMPLE_DERIVED" => base + "; real sample with a production mapping"
      case other                 => base + "; " + other
    }
  }

  /** The integration level a run may claim (record 22). Never "integrated" while gates are open:
    * FIXTURE for SYNTHETIC evidence, SYNTHETIC_DERIVED for real-derived rows with a synthetic
    * mapping, NARROW_REAL_INPUT for a real input run under an explicit authorization.
    */
  def integrationLevelOf(evidenceClass: String): String =
    evidenceClass match {
      case "SYNTHETIC"           => "FIXTURE"
      case "SYNTHETIC_DERIVED"   => "SYNTHETIC_DERIVED"
      case "REAL_SAMPLE_DERIVED" => "NARROW_REAL_INPUT"
      case _                     => "UNCLASSIFIED"
    }

  /** The `ce1` edge ID, or null when an input is invalid (an invariant then fails). */
  def edgeIdOf(a: String, b: String, start: Int, end: Int): String =
    (for {
      ra <- ResearcherId.parse(a)
      rb <- ResearcherId.parse(b)
      w <- TimeWindow.create(start, end)
      id <- StableIds.coauthorEdgeId(ra, rb, w, EdgePolicyVersion)
    } yield id.value).fold(_ => null, identity)

  private val workIdValid = udf((s: String) => s != null && WorkId.isValid(s))
  private val mentionIdValid = udf((s: String) => s != null && MentionId.isValid(s))
  private val researcherIdValid = udf((s: String) => s != null && ResearcherId.isValid(s))
  private val edgeIdUdf = udf((a: String, b: String, s: Int, e: Int) => edgeIdOf(a, b, s, e))

  def build(
      spark: SparkSession,
      input: CollabInput,
      mapping: MentionMapping,
      config: CollabConfig
  ): Either[CollabRefusal, CollabResult] =
    validateConfig(config) match {
      case Some(problem) => Left(CollabRefusal(CollabRefusal.InvalidConfig, problem))
      case None          =>
        MentionMapping.labelProblem(mapping.provenance) match {
          case Some(problem) => Left(CollabRefusal(CollabRefusal.MappingLabelInvalid, problem))
          case None          =>
            val mp = mapping.provenance
            val contentProblem = MappingContent.problem(mp)
            if (contentProblem.isDefined)
              Left(CollabRefusal(CollabRefusal.MappingContentDigestInvalid, contentProblem.get))
            else if (
              mp.boundUpstreamRunId != input.provenance.upstreamRunId ||
              mp.boundSnapshot != input.provenance.snapshot
            )
              Left(
                CollabRefusal(
                  CollabRefusal.MappingNotBound,
                  "mapping is bound to " + mp.boundUpstreamRunId + " / " + mp.boundSnapshot +
                    ", input upstream is " + input.provenance.upstreamRunId + " / " +
                    input.provenance.snapshot
                )
              )
            else if (evidenceClassOf(input.provenance, mp) == "UNCLASSIFIED")
              Left(
                CollabRefusal(
                  CollabRefusal.EvidenceUnclassified,
                  "input evidence class " + input.provenance.evidenceClass + " with a " + mp.kind +
                    " mapping has no evidence class this run could claim"
                )
              )
            else if (
              config.incompleteWorkPolicy.forall(_ == IncompleteWorkRule) &&
              (mp.kind == MentionMapping.KindResolution ||
                evidenceClassOf(input.provenance, mp) == "REAL_SAMPLE_DERIVED") &&
              !config.authorizeFixtureRuleOnRealInput
            )
              Left(
                CollabRefusal(
                  CollabRefusal.FixtureRuleOnRealInput,
                  "a production (RESOLUTION) mapping or real input would be processed under the fixture rule " +
                    IncompleteWorkRule + ", which is not an accepted real-data policy (gate G4 " +
                    "open, record 22). Pass the explicit authorization " +
                    "(--authorize-fixture-rule-on-real-input) only for a human-authorized narrow " +
                    "real-input test; the run is then stamped NARROW_REAL_INPUT with its limits."
                )
              )
            else if (
              config.incompleteWorkPolicy.contains(IncompleteWorkPolicy.G4ResolvedPairs) &&
              input.pairs.isEmpty
            )
              Left(
                CollabRefusal(
                  CollabRefusal.PolicyPairsRequired,
                  IncompleteWorkPolicy.G4ResolvedPairs + " needs the input's J08 pairs table: " +
                    "every kept contribution names its J08 pair"
                )
              )
            else {
              val policy = config.incompleteWorkPolicy.getOrElse(IncompleteWorkRule)
              prepareSession(spark, config)
              inJobGroup(spark, JobGroupId, "CollabGraph.build")(
                new Builder(spark, input, mapping, config, policy).run()
              )
            }
        }
    }

  private final class Builder(
      spark: SparkSession,
      input: CollabInput,
      mapping: MentionMapping,
      config: CollabConfig,
      policy: String
  ) {
    import spark.implicits._

    /** SP-G4-1: the owner's real-input rule G4-RESOLVED-PAIRS-v0; otherwise the historical fixture
      * rule FX-COMPLETE-WORK-1, whose code path below is unchanged.
      */
    private val g4: Boolean = policy == IncompleteWorkPolicy.G4ResolvedPairs
    private val lineage: EvidenceLineage =
      EvidenceLineage.of(config.graphRunId, input.provenance, mapping)

    private val mp = mapping.provenance
    private val held = ArrayBuffer.empty[DataFrame]
    private val counts = ArrayBuffer.empty[(String, Long)]
    private val invariants = ArrayBuffer.empty[InvariantResult]
    private val algorithms = ArrayBuffer.empty[(String, String)]
    private val shuffles = ArrayBuffer.empty[(String, Int)]
    private val state = new IterationState(config.checkpointInterval)
    private val runId = lit(config.graphRunId)

    /** Materializes an intermediate frame as an eager reliable checkpoint. Persisting is not
      * enough: a persisted frame keeps its whole logical plan, and Catalyst re-analyzes that
      * lineage on every later query, which dominated driver time in the local runs. A checkpoint
      * cuts the plan to one leaf.
      */
    private def persist(df: DataFrame): DataFrame = df.checkpoint(eager = true)

    private def checkpointed(name: String, df: DataFrame): DataFrame = {
      shuffles += name -> exchanges(df)
      df.checkpoint(eager = true)
    }

    private var broadcasts = 0

    private def exchanges(df: DataFrame): Int = {
      val (shuffle, broadcast) = planExchanges(df)
      broadcasts += broadcast
      shuffle
    }

    private def counted(name: String, df: DataFrame): Long = {
      val n = df.count()
      counts += name -> n
      n
    }

    private def zero(name: String, violations: DataFrame): Unit =
      invariants += InvariantResult(name, 0L, violations.count())

    private def equal(name: String, expected: Long, actual: Long): Unit =
      invariants += InvariantResult(name, expected, actual)

    private def bothWays(a: DataFrame, b: DataFrame): DataFrame =
      a.exceptAll(b).union(b.exceptAll(a))

    private val windowArray: Column = array(config.windows.map { w =>
      struct(lit(w.id).as("id"), lit(w.startYear).as("start"), lit(w.endYear).as("end"))
    }: _*)

    /** Rows with a year, one copy per configured window containing it (narrow explode). */
    private def inWindows(df: DataFrame): DataFrame =
      df.filter(col("year").isNotNull)
        .withColumn(
          "w",
          explode(
            filter(windowArray, (x: Column) => col("year") >= x("start") && col("year") <= x("end"))
          )
        )
        .withColumn("window", col("w.id"))
        .withColumn("windowStart", col("w.start"))
        .withColumn("windowEnd", col("w.end"))
        .drop("w")

    private val runEvidenceClass: String = evidenceClassOf(input.provenance, mp)

    /** The closing sentence of every semantic summary: what kind of evidence it rests on. */
    private val provenanceSentence: String =
      if (!g4)
        " Evidence class " + runEvidenceClass + "; mapping " + mp.kind + " " + mp.label +
          " (policy " + mp.policyVersion + "); a work is excluded entirely when a mention row is " +
          "integrity-rejected, when a mention is mapped UNRESOLVED, CONFLICT, REJECTED or UNCOVERED, " +
          "or when it has no author mentions, under fixture rule " + IncompleteWorkRule + " (" +
          "not an accepted real-data policy); graph run " + config.graphRunId + "."
      else
        " Evidence class " + runEvidenceClass + "; mapping " + mp.kind + " " + mp.label +
          " (policy " + mp.policyVersion + "); under " + IncompleteWorkPolicy.G4ResolvedPairs +
          " (owner-authorized Spark-local draft, not a published policy) a coauthor pair is kept " +
          "only when both mentions are ACCEPTED to two different researchers, pairs with a " +
          "non-ACCEPTED mention are excluded while the work keeps its other pairs, canonical " +
          "self-pairs are dropped and duplicate pairs within a work count once; works with an " +
          "integrity-rejected row or no author mentions are excluded; team sizes are over the " +
          "resolved subset of each work; DBLP works only (identity-v0, no work-link-v1); graph run " +
          config.graphRunId + "."

    /** Tables built from input and mapping evidence only; the rest derive from the canonical graph
      * and also carry metricVersion.
      */
    private val evidenceTables: Set[String] =
      Set("mention-evidence", "unresolved-mentions", "work-inclusion", "rejected-records")

    /** Adds every missing row-provenance column (record 15, B2). Existing columns are kept. */
    private def withProvenance(name: String, df: DataFrame): DataFrame = {
      val wanted: Seq[(String, Column)] = Seq(
        "graphRunId" -> runId,
        "mappingKind" -> lit(mp.kind),
        "mappingLabel" -> lit(mp.label),
        "mappingPolicyVersion" -> lit(mp.policyVersion),
        "mappingRunId" -> lit(mp.mappingRunId),
        "evidenceClass" -> lit(runEvidenceClass)
      ) ++ (if (evidenceTables.contains(name)) Seq.empty
            else Seq("metricVersion" -> lit(MetricVersion)))
      wanted.foldLeft(df) { case (acc, (c, v)) =>
        if (acc.columns.contains(c)) acc else acc.withColumn(c, v)
      }
    }

    private def mappingColumns: Seq[Column] = Seq(
      lit(mp.kind).as("mappingKind"),
      lit(mp.label).as("mappingLabel"),
      lit(mp.policyVersion).as("mappingPolicyVersion"),
      lit(mp.mappingRunId).as("mappingRunId")
    )

    def run(): Either[CollabRefusal, CollabResult] = {
      // ---- works ---------------------------------------------------------------------------------
      val worksRaw = input.works.toDF()
      counted("input.workRows", worksRaw)
      val worksDistinct = persist(worksRaw.dropDuplicates())
      val nWorksDistinct = counted("input.workRowsDistinct", worksDistinct)
      val workConflicts = worksDistinct
        .groupBy("workId")
        .agg(count(lit(1)).as("n"))
        .filter(col("n") > 1)
        .select(col("workId"), lit(true).as("conflict"))
      val worksChecked = persist(
        worksDistinct
          .join(workConflicts, Seq("workId"), "left")
          .withColumn(
            "reason",
            when(!workIdValid(col("workId")), lit(RejectInvalidWorkId))
              .when(col("conflict") === lit(true), lit(RejectConflictingWork))
              .when(
                col("year").isNotNull && (col("year") < lit(MinYear) || col("year") > lit(MaxYear)),
                lit(RejectInvalidYear)
              )
          )
          .drop("conflict")
      )
      val validWorks = persist(worksChecked.filter(col("reason").isNull).drop("reason"))
      val nValidWorks = counted("works.valid", validWorks)
      val nRejectedWorks = counted("works.rejected", worksChecked.filter(col("reason").isNotNull))
      equal("works: distinct rows = valid + rejected", nWorksDistinct, nValidWorks + nRejectedWorks)
      counted("works.nullYear", validWorks.filter(col("year").isNull))

      // ---- mentions ------------------------------------------------------------------------------
      val mentionsRaw = input.mentions.toDF()
      counted("input.mentionRows", mentionsRaw)
      val mentionsDistinct = persist(mentionsRaw.dropDuplicates())
      val nMentionsDistinct = counted("input.mentionRowsDistinct", mentionsDistinct)
      val mentionConflicts = mentionsDistinct
        .groupBy("mentionId")
        .agg(count(lit(1)).as("n"))
        .filter(col("n") > 1)
        .select(col("mentionId"), lit(true).as("conflict"))
      val workYears =
        validWorks.select(col("workId"), col("year").as("workYear"), lit(true).as("workPresent"))
      val mentionsChecked = persist(
        mentionsDistinct
          .join(mentionConflicts, Seq("mentionId"), "left")
          .join(workYears, Seq("workId"), "left")
          .withColumn(
            "reason",
            when(!mentionIdValid(col("mentionId")), lit(RejectInvalidMentionId))
              .when(col("conflict") === lit(true), lit(RejectConflictingMention))
              .when(col("position") < lit(0), lit(RejectInvalidPosition))
              .when(col("workPresent").isNull, lit(RejectDanglingWork))
              .when(!(col("year") <=> col("workYear")), lit(RejectYearMismatch))
          )
          .drop("conflict", "workYear", "workPresent")
      )
      val validMentions = persist(mentionsChecked.filter(col("reason").isNull).drop("reason"))
      val nValidMentions = counted("mentions.valid", validMentions)
      val nRejectedMentions =
        counted("mentions.rejected", mentionsChecked.filter(col("reason").isNotNull))
      equal(
        "mentions: distinct rows = valid + rejected",
        nMentionsDistinct,
        nValidMentions + nRejectedMentions
      )

      // ---- pairs (optional cross-check input) ----------------------------------------------------
      val pairsChecked: Option[DataFrame] = input.pairs.map { pairs =>
        val raw = pairs.toDF()
        counted("input.pairRows", raw)
        val normalized = raw
          .select(
            col("workId"),
            least(col("mentionIdA"), col("mentionIdB")).as("mentionIdA"),
            greatest(col("mentionIdA"), col("mentionIdB")).as("mentionIdB"),
            col("year")
          )
          .dropDuplicates()
        val present = validMentions.select("workId", "mentionId")
        persist(
          normalized
            .join(
              present.select(col("workId"), col("mentionId").as("mentionIdA"), lit(true).as("aOk")),
              Seq("workId", "mentionIdA"),
              "left"
            )
            .join(
              present.select(col("workId"), col("mentionId").as("mentionIdB"), lit(true).as("bOk")),
              Seq("workId", "mentionIdB"),
              "left"
            )
            .join(workYears.select("workId", "workYear"), Seq("workId"), "left")
            .withColumn(
              "reason",
              when(col("mentionIdA") === col("mentionIdB"), lit(RejectSelfPair))
                .when(col("aOk").isNull || col("bOk").isNull, lit(RejectDanglingMention))
                .when(!(col("year") <=> col("workYear")), lit(RejectYearMismatch))
            )
            .drop("aOk", "bOk", "workYear")
        )
      }
      pairsChecked.foreach(p => counted("input.pairRowsDistinctNormalized", p))
      val validPairs = pairsChecked.map(p => persist(p.filter(col("reason").isNull).drop("reason")))

      val rejectedParts = Vector(
        worksChecked
          .filter(col("reason").isNotNull)
          .select(
            lit("WORK").as("recordKind"),
            col("workId").as("recordKey"),
            col("workId"),
            col("reason")
          ),
        mentionsChecked
          .filter(col("reason").isNotNull)
          .select(
            lit("MENTION").as("recordKind"),
            col("mentionId").as("recordKey"),
            col("workId"),
            col("reason")
          )
      ) ++ pairsChecked.toVector.map(
        _.filter(col("reason").isNotNull).select(
          lit("PAIR").as("recordKind"),
          concat_ws(" ", col("mentionIdA"), col("mentionIdB")).as("recordKey"),
          col("workId"),
          col("reason")
        )
      )
      val rejected = persist(
        rejectedParts.reduce(_ unionByName _).withColumn("graphRunId", runId)
      )
      counted("rejected.total", rejected)
      RejectReasons.foreach(r =>
        counted("rejected." + r, rejected.filter(col("reason") === lit(r)))
      )

      // ---- mapping -------------------------------------------------------------------------------
      val mapRaw = mapping.rows(spark).toDF()
      counted("mapping.rows", mapRaw)
      val mapDistinct = persist(mapRaw.dropDuplicates())
      counted("mapping.rowsDistinct", mapDistinct)
      val accepted = col("resolution") === lit(Accepted)
      val invalidMapping = mapDistinct.filter(
        col("mentionId").isNull || col("workId").isNull || col("resolution").isNull ||
          !col("resolution").isin(Resolutions: _*) ||
          (accepted && !researcherIdValid(col("researcherId"))) ||
          (!accepted && col("researcherId").isNotNull)
      )
      val nInvalidMapping = invalidMapping.count()
      if (nInvalidMapping > 0L)
        return Left(
          CollabRefusal(
            CollabRefusal.MappingRowInvalid,
            nInvalidMapping + " mapping row(s) break the ACCEPTED-iff-researcherId rule or grammar"
          )
        )
      val nConflicts = mapDistinct
        .groupBy("mentionId")
        .agg(count(lit(1)).as("n"))
        .filter(col("n") > 1)
        .count()
      if (nConflicts > 0L)
        return Left(
          CollabRefusal(
            CollabRefusal.MappingConflict,
            nConflicts + " mention(s) have more than one distinct mapping row"
          )
        )
      val nMismatch = mapDistinct
        .join(
          mentionsDistinct.select("mentionId", "workId"),
          Seq("mentionId", "workId"),
          "left_anti"
        )
        .count()
      if (nMismatch > 0L)
        return Left(
          CollabRefusal(
            CollabRefusal.MappingRowMismatch,
            nMismatch + " mapping row(s) name a (mentionId, workId) that is not in the input"
          )
        )
      val nUncovered = validMentions.join(mapDistinct, Seq("mentionId"), "left_anti").count()
      if (nUncovered > 0L)
        return Left(
          CollabRefusal(
            CollabRefusal.MappingCoverageMismatch,
            nUncovered + " valid mention(s) have no mapping row"
          )
        )
      counted("mapping.accepted", mapDistinct.filter(accepted))
      counted("mapping.nonAccepted", mapDistinct.filter(!accepted))

      // ---- evidence, work inclusion, canonical authorship ----------------------------------------
      val evidence = validMentions.join(
        mapDistinct.select("mentionId", "resolution", "researcherId"),
        Seq("mentionId")
      )
      // Per-reason IDs and counts are DISTINCT mentions (record 26, N1).
      def classCount(cls: String): Column =
        countDistinct(when(col("resolution") === lit(cls), col("mentionId")))
      def classIds(cls: String): Column =
        sort_array(collect_set(when(col("resolution") === lit(cls), col("mentionId"))))
      val perWorkColumns: Seq[Column] = Seq(
        count(lit(1)).as("mentionCount"),
        sum(when(accepted, lit(1L)).otherwise(lit(0L))).as("acceptedMentionCount"),
        sum(when(!accepted, lit(1L)).otherwise(lit(0L))).as("nonAcceptedMentionCount"),
        countDistinct(col("researcherId")).as("distinctResearcherCount")
      ) ++ NonAcceptedClasses.flatMap { case (cls, _, countColumn, idColumn) =>
        Seq(classCount(cls).as(countColumn), classIds(cls).as(idColumn))
      }
      val perWork = evidence.groupBy("workId").agg(perWorkColumns.head, perWorkColumns.tail: _*)
      // FX-COMPLETE-WORK-1 (record 21: fixture rule selected by the continuation of 2026-11-13; not
      // an accepted real-data policy; the real rule is PENDING, D4). R1-R3 exclude a work entirely;
      // R4 orders the reasons; R5 keeps every applicable reason with its affected mention IDs and
      // per-class counts (CollabModel.IncompleteWorkRuleDetail).
      val rejectedPerWork = mentionsChecked
        .filter(col("reason").isNotNull && col("workId").isNotNull)
        .groupBy("workId")
        .agg(
          // R1 is decided on ROWS, nulls included (record 28, B2): a rejected row whose mentionId
          // is null still makes its work incomplete. The distinct non-null IDs and their count are
          // for reporting; null-ID rows are counted separately so they stay visible.
          count(lit(1)).as("integrityRejectedRowCount"),
          sum(when(col("mentionId").isNull, lit(1L)).otherwise(lit(0L)))
            .as("integrityRejectedNullIdRowCount"),
          countDistinct(col("mentionId")).as("integrityRejectedMentionCount"),
          sort_array(collect_set(col("mentionId"))).as("integrityRejectedMentionIds")
        )
      // R3, read literally (record 26): NO_AUTHOR_MENTIONS only for a work with zero mention rows
      // of any validity in the input; a work whose rows were all rejected has rows (R1 applies).
      val rowsPerWork = mentionsDistinct
        .filter(col("workId").isNotNull)
        .groupBy("workId")
        .agg(count(lit(1)).as("inputMentionRowCount"))
      // G4 only: integrity-rejected J08 pair rows per work (malformed data, never repaired).
      val rejectedPairsPerWork: Option[DataFrame] =
        if (!g4) None
        else
          pairsChecked.map(
            _.filter(col("reason").isNotNull && col("workId").isNotNull)
              .groupBy("workId")
              .agg(count(lit(1)).as("integrityRejectedPairRowCount"))
          )
      val rejectedPairRows = coalesce(col("integrityRejectedPairRowCount"), lit(0L))
      val rejectedRows = coalesce(col("integrityRejectedRowCount"), lit(0L))
      val rejectedN = coalesce(col("integrityRejectedMentionCount"), lit(0L))
      val unresolvedN = coalesce(col("nonAcceptedMentionCount"), lit(0L))
      val mentionN = coalesce(col("mentionCount"), lit(0L))
      def classN(column: String): Column = coalesce(col(column), lit(0L))
      def ids(column: String): Column = coalesce(col(column), array().cast("array<string>"))
      // Every applicable reason, in precedence order (R4, R5). Any other non-ACCEPTED value cannot
      // pass MAPPING_ROW_INVALID; it is still caught by the last mapping test, fail closed.
      val otherNonAccepted =
        unresolvedN > NonAcceptedClasses.map(c => classN(c._3)).reduce(_ + _)
      // G4: identity status never excludes a work; only malformed data and R3 do.
      val applicableG4: Seq[Column] = Seq(
        when(rejectedRows > lit(0L), lit(ExclusionIntegrity)),
        when(rejectedPairRows > lit(0L), lit(IncompleteWorkPolicy.ExclusionIntegrityPair)),
        when(
          coalesce(col("inputMentionRowCount"), lit(0L)) === lit(0L),
          lit(ExclusionNoMentions)
        )
      )
      val applicable: Seq[Column] =
        Seq(when(rejectedRows > lit(0L), lit(ExclusionIntegrity))) ++
          NonAcceptedClasses.map { case (_, why, countColumn, _) =>
            when(
              classN(countColumn) > lit(0L) || (lit(
                why == ExclusionIncomplete
              ) && otherNonAccepted),
              lit(why)
            )
          } :+ when(
            coalesce(col("inputMentionRowCount"), lit(0L)) === lit(0L),
            lit(ExclusionNoMentions)
          )
      val reasons =
        filter(array((if (g4) applicableG4 else applicable): _*), (x: Column) => x.isNotNull)
      val inclusionJoined = validWorks
        .join(perWork, Seq("workId"), "left")
        .join(rejectedPerWork, Seq("workId"), "left")
        .join(rowsPerWork, Seq("workId"), "left")
      val inclusionBase =
        rejectedPairsPerWork.fold(inclusionJoined)(p =>
          inclusionJoined.join(p, Seq("workId"), "left")
        )
      // G4 columns: pair-integrity rows and the work's resolution coverage.
      val g4InclusionColumns: Seq[Column] =
        if (!g4) Seq.empty
        else
          Seq(
            rejectedPairRows.as("integrityRejectedPairRowCount"),
            when(mentionN === lit(0L), lit(IncompleteWorkPolicy.CoverageNoMentions))
              .when(unresolvedN > lit(0L), lit(IncompleteWorkPolicy.CoverageResolvedSubset))
              .otherwise(lit(IncompleteWorkPolicy.CoverageComplete))
              .as("resolutionCoverage")
          )
      val workInclusion = persist(
        inclusionBase
          .withColumn("reasons", reasons)
          .select(
            Seq(
              col("workId"),
              col("workId").as("canonicalWorkId"),
              lit(WorkCanonicalizer).as("workCanonicalizer"),
              col("year"),
              mentionN.as("mentionCount"),
              coalesce(col("acceptedMentionCount"), lit(0L)).as("acceptedMentionCount"),
              unresolvedN.as("nonAcceptedMentionCount")
            ) ++ NonAcceptedClasses.flatMap { case (_, _, countColumn, idColumn) =>
              Seq(classN(countColumn).as(countColumn), ids(idColumn).as(idColumn))
            } ++ Seq(
              rejectedRows.as("integrityRejectedRowCount"),
              coalesce(col("integrityRejectedNullIdRowCount"), lit(0L))
                .as("integrityRejectedNullIdRowCount"),
              rejectedN.as("integrityRejectedMentionCount"),
              ids("integrityRejectedMentionIds").as("integrityRejectedMentionIds"),
              coalesce(col("distinctResearcherCount"), lit(0L)).as("distinctResearcherCount"),
              when(size(col("reasons")) > lit(0), lit("EXCLUDED"))
                .otherwise(lit("INCLUDED"))
                .as("status"),
              when(size(col("reasons")) > lit(0), element_at(col("reasons"), 1))
                .as("exclusionReason"),
              col("reasons").as("exclusionReasons"),
              lit(policy).as("incompleteWorkRule"),
              col("source"),
              col("sourceRecordId"),
              col("upstreamRunId"),
              col("upstreamPolicyVersion"),
              runId.as("graphRunId")
            ) ++ g4InclusionColumns: _*
          )
      )
      val nIncludedWorks =
        counted("works.included", workInclusion.filter(col("status") === "INCLUDED"))
      val nExcludedWorks =
        counted("works.excluded", workInclusion.filter(col("status") === "EXCLUDED"))
      val policyReasons =
        if (g4) IncompleteWorkPolicy.G4ExclusionReasons else ExclusionReasons
      policyReasons.foreach { r =>
        counted("works.excluded." + r, workInclusion.filter(col("exclusionReason") === lit(r)))
      }
      // R5: works for which each reason applies, primary or not.
      policyReasons.foreach { r =>
        counted(
          "works.withReason." + r,
          workInclusion.filter(array_contains(col("exclusionReasons"), r))
        )
      }
      if (!g4)
        zero(
          "no INCLUDED work has a rejected mention row, a non-ACCEPTED mention or zero mentions",
          workInclusion.filter(
            col("status") === "INCLUDED" && (col("integrityRejectedRowCount") > lit(0L) ||
              col("nonAcceptedMentionCount") > lit(0L) || col("mentionCount") === lit(0L))
          )
        )
      else {
        zero(
          "G4: no INCLUDED work has an integrity-rejected mention or J08 pair row or zero mentions",
          workInclusion.filter(
            col("status") === "INCLUDED" && (col("integrityRejectedRowCount") > lit(0L) ||
              col("integrityRejectedPairRowCount") > lit(0L) || col("mentionCount") === lit(0L))
          )
        )
        zero(
          "G4: a work is RESOLVED_SUBSET iff it has a non-ACCEPTED mention",
          workInclusion.filter(
            (col("nonAcceptedMentionCount") > lit(0L)) =!=
              (col("resolutionCoverage") === lit(IncompleteWorkPolicy.CoverageResolvedSubset))
          )
        )
        counted(
          "g4.works.complete",
          workInclusion.filter(
            col("status") === "INCLUDED" &&
              col("resolutionCoverage") === lit(IncompleteWorkPolicy.CoverageComplete)
          )
        )
        counted(
          "g4.works.incomplete",
          workInclusion.filter(
            col("status") === "INCLUDED" &&
              col("resolutionCoverage") === lit(IncompleteWorkPolicy.CoverageResolvedSubset)
          )
        )
        counted(
          "g4.works.excludedWithNonAcceptedMention",
          workInclusion.filter(
            col("status") === "EXCLUDED" && col("nonAcceptedMentionCount") > lit(0L)
          )
        )
      }
      equal("works: valid = included + excluded", nValidWorks, nIncludedWorks + nExcludedWorks)

      val mentionEvidence = persist(
        evidence
          .join(
            workInclusion.select(
              col("workId"),
              col("canonicalWorkId"),
              col("status").as("workStatus"),
              col("exclusionReason"),
              col("exclusionReasons")
            ),
            Seq("workId")
          )
          .select(
            Seq(
              col("workId"),
              col("canonicalWorkId"),
              col("mentionId"),
              col("position"),
              col("year"),
              col("resolution"),
              col("researcherId"),
              col("workStatus"),
              col("exclusionReason"),
              col("exclusionReasons"),
              col("sourceRecordId"),
              col("upstreamRunId")
            ) ++ mappingColumns ++ Seq(runId.as("graphRunId")): _*
          )
      )
      shuffles += "mention-evidence" -> exchanges(mentionEvidence)
      val unresolved = mentionEvidence.filter(!accepted)
      val nOnIncluded =
        counted(
          "mentions.onIncludedWorks",
          mentionEvidence.filter(col("workStatus") === "INCLUDED")
        )
      val nOnExcluded =
        counted(
          "mentions.onExcludedWorks",
          mentionEvidence.filter(col("workStatus") === "EXCLUDED")
        )
      counted("mentions.nonAccepted", unresolved)
      equal(
        "mentions: valid = on included works + on excluded works",
        nValidMentions,
        nOnIncluded + nOnExcluded
      )
      if (!g4)
        zero(
          "mentions on included works are all ACCEPTED",
          mentionEvidence.filter(col("workStatus") === "INCLUDED" && !accepted)
        )
      // G4: accepted mentions on INCLUDED works are the canonical authorships; the non-ACCEPTED
      // mentions of INCLUDED works stay as evidence only (resolution coverage).
      val nAcceptedOnIncluded =
        if (!g4) nOnIncluded
        else {
          IncompleteWorkPolicy.NonAcceptedStatuses.foreach { cls =>
            counted(
              "g4.mentions.onIncludedWorks." + cls,
              mentionEvidence.filter(col("workStatus") === "INCLUDED" && col("resolution") === cls)
            )
          }
          counted(
            "g4.mentions.acceptedOnIncludedWorks",
            mentionEvidence.filter(col("workStatus") === "INCLUDED" && accepted)
          )
        }

      val canonicalAuthorships = checkpointed(
        "canonical-authorships",
        mentionEvidence
          .filter(
            if (g4) col("workStatus") === "INCLUDED" && accepted
            else col("workStatus") === "INCLUDED"
          )
          .groupBy("canonicalWorkId", "researcherId", "year")
          .agg(
            sort_array(collect_list(col("mentionId"))).as("supportingMentionIds"),
            count(lit(1)).as("mentionCount")
          )
          .select(
            Seq(
              col("canonicalWorkId"),
              col("researcherId"),
              col("year"),
              col("supportingMentionIds"),
              col("mentionCount"),
              lit(WorkCanonicalizer).as("workCanonicalizer")
            ) ++ mappingColumns ++ Seq(runId.as("graphRunId")): _*
          )
      )
      counted("canonicalAuthorships", canonicalAuthorships)
      equal(
        "accepted mentions on included works = supporting mentions of canonical authorships",
        nAcceptedOnIncluded,
        canonicalAuthorships.select(explode(col("supportingMentionIds"))).count()
      )
      zero(
        "canonical authorships are distinct per (work, researcher)",
        canonicalAuthorships
          .groupBy("canonicalWorkId", "researcherId")
          .agg(count(lit(1)).as("n"))
          .filter(col("n") > 1)
      )

      // ---- windows, teams, edges -----------------------------------------------------------------
      val windowed = inWindows(
        canonicalAuthorships.select(
          col("canonicalWorkId").as("workId"),
          col("researcherId"),
          col("year")
        )
      )
      val teams = windowed.groupBy("window", "workId").agg(count(lit(1)).as("teamSize"))
      // Under G4 `teamSize` is the RESOLVED-SUBSET team size: distinct ACCEPTED researchers.
      val authoredBase = windowed.join(teams, Seq("window", "workId"))
      val authored = persist(
        if (!g4) authoredBase
        else
          authoredBase.join(
            workInclusion.select(col("workId"), col("resolutionCoverage")),
            Seq("workId")
          )
      )
      zero(
        "no windowed authorship on an excluded work",
        authored.join(
          workInclusion.filter(col("status") === "EXCLUDED").select("workId"),
          Seq("workId"),
          "left_semi"
        )
      )

      val edgesBase = authored
        .select(
          col("window"),
          col("windowStart"),
          col("windowEnd"),
          col("workId"),
          col("year"),
          col("researcherId").as("researcherA")
        )
        .join(
          authored.select(col("window"), col("workId"), col("researcherId").as("researcherB")),
          Seq("window", "workId")
        )
        .filter(col("researcherA") < col("researcherB"))
        .groupBy("window", "windowStart", "windowEnd", "researcherA", "researcherB")
        .agg(
          countDistinct(col("workId")).as("weight"),
          min("year").as("firstYear"),
          max("year").as("lastYear"),
          sort_array(collect_set(col("workId"))).as("supportingWorkIds")
        )
      val edges = checkpointed(
        "coauthor-edges",
        edgesBase.select(
          Seq(
            col("window"),
            col("windowStart"),
            col("windowEnd"),
            edgeIdUdf(col("researcherA"), col("researcherB"), col("windowStart"), col("windowEnd"))
              .as("edgeId"),
            col("researcherA"),
            col("researcherB"),
            col("weight"),
            col("firstYear"),
            col("lastYear"),
            col("supportingWorkIds"),
            lit(EdgePolicyVersion).as("edgePolicyVersion"),
            lit(MetricVersion).as("metricVersion")
          ) ++ mappingColumns ++ Seq(runId.as("graphRunId")): _*
        )
      )
      zero(
        "edges: canonical order a < b, no self-pair",
        edges.filter(col("researcherA") >= col("researcherB"))
      )
      zero(
        "edges: weight = number of supporting works",
        edges.filter(col("weight") =!= size(col("supportingWorkIds")))
      )
      zero(
        "edges: first/last year inside the window",
        edges.filter(
          col("firstYear") < col("windowStart") || col("lastYear") > col("windowEnd") ||
            col("firstYear") > col("lastYear")
        )
      )
      zero("edges: ce1 edge ID present", edges.filter(col("edgeId").isNull))
      zero(
        "edges: one row per (window, a, b)",
        edges
          .groupBy("window", "researcherA", "researcherB")
          .agg(count(lit(1)).as("n"))
          .filter(col("n") > 1)
      )

      // ---- G4: mention-pair candidates, work contributions, edge evidence -----------------------
      val g4Tables: Vector[OutputTable] =
        if (!g4) Vector.empty
        else g4Evidence(workInclusion, mentionEvidence, validPairs.get, canonicalAuthorships, edges)

      val adjacency = checkpointed(
        "adjacency",
        edges
          .select(
            col("window"),
            col("researcherA").as("src"),
            col("researcherB").as("dst"),
            col("weight"),
            col("edgeId")
          )
          .unionByName(
            edges.select(
              col("window"),
              col("researcherB").as("src"),
              col("researcherA").as("dst"),
              col("weight"),
              col("edgeId")
            )
          )
          .repartition(col("window"), col("src"))
      )

      // ---- node metrics --------------------------------------------------------------------------
      val nodeColumns: Seq[Column] = Seq(
        countDistinct(col("workId")).as("works"),
        sum(col("teamSize") - lit(1L)).as("coauthorSlots"),
        max(col("teamSize") - lit(1L)).as("maxCoauthors"),
        sort_array(collect_list(col("workId"))).as("workIds")
      ) ++ (if (!g4) Seq.empty
            else
              Seq(
                sum(
                  when(
                    col("resolutionCoverage") === lit(IncompleteWorkPolicy.CoverageResolvedSubset),
                    lit(1L)
                  ).otherwise(lit(0L))
                ).as("resolvedSubsetWorks")
              ))
      val nodeBase = persist(
        authored
          .groupBy("window", "windowStart", "windowEnd", "researcherId")
          .agg(nodeColumns.head, nodeColumns.tail: _*)
      )
      shuffles += "researcher-metrics.base" -> exchanges(nodeBase)
      val maxWorks = authored
        .join(
          nodeBase.select("window", "researcherId", "maxCoauthors"),
          Seq("window", "researcherId")
        )
        .filter(col("teamSize") - lit(1L) === col("maxCoauthors"))
        .groupBy("window", "researcherId")
        .agg(sort_array(collect_list(col("workId"))).as("maxCoauthorWorkIds"))
      val degree = adjacency
        .groupBy(col("window"), col("src").as("researcherId"))
        .agg(count(lit(1)).as("distinctCoauthors"), sum("weight").as("weightedDegree"))
      val nodes = persist(nodeBase.select("window", "researcherId"))

      // ---- components ----------------------------------------------------------------------------
      val components =
        GraphAlgorithms.components(nodes, adjacency, config.maxComponentIterations, state) match {
          case Left(r)  => return Left(r)
          case Right(c) =>
            algorithms += "components.method" -> "synchronous min-label propagation (unweighted)"
            algorithms += "components.iterations" -> c.iterations.toString
            algorithms += "components.converged" -> c.converged.toString
            c.frame
        }
      val componentSizes = persist(
        components.groupBy("window", "componentId").agg(count(lit(1)).as("componentSize"))
      )
      val componentFrame = checkpointed(
        "components",
        components
          .join(componentSizes, Seq("window", "componentId"))
          .select(
            col("window"),
            col("researcherId"),
            col("componentId"),
            col("componentSize"),
            runId.as("graphRunId")
          )
      )

      // ---- coreness ------------------------------------------------------------------------------
      val coreness =
        GraphAlgorithms.coreness(nodes, adjacency, config.maxCorenessRounds, state) match {
          case Left(r)  => return Left(r)
          case Right(c) =>
            algorithms += "coreness.method" -> "batch k-core peeling, unweighted, distinct neighbours"
            algorithms += "coreness.rounds" -> c.iterations.toString
            c.frame
        }
      val corenessFrame = checkpointed("coreness", coreness)

      // ---- communities ---------------------------------------------------------------------------
      val lpa = GraphAlgorithms.labelPropagation(nodes, adjacency, config.lpa, state)
      algorithms += "communities.method" ->
        "weighted label propagation, partially asynchronous (spark-sql, no GraphX)"
      algorithms += "communities.weighted" -> "true (score = sum of edge weights = distinct shared works)"
      algorithms += "communities.seed" -> config.lpa.seed.toString
      algorithms += "communities.maxIterations" -> config.lpa.maxIterations.toString
      algorithms += "communities.tieRule" ->
        ("a node whose current label ties the maximum keeps it; otherwise the maximum-score label " +
          "with the smallest sha2('<seed>:'+label), then the smallest label")
      algorithms += "communities.activation" ->
        "pmod(xxhash64(seed, iteration, window, researcherId), 2) = 0 updates in that iteration"
      algorithms += "communities.updates" -> lpa.iterations.toString
      algorithms += "communities.converged" -> lpa.converged.toString
      algorithms += "communities.labelIndependentId" -> "communityId = smallest member researcherId"
      val communities = checkpointed(
        "communities",
        lpa.frame.select(
          col("window"),
          col("researcherId"),
          col("communityId"),
          col("rawLabel"),
          lit("weighted-lpa-v0").as("method"),
          lit(config.lpa.seed).as("seed"),
          lit(lpa.iterations).as("updates"),
          lit(lpa.converged).as("converged"),
          runId.as("graphRunId")
        )
      )

      // ---- researcher metrics --------------------------------------------------------------------
      val metrics = checkpointed(
        "researcher-metrics",
        nodeBase
          .join(maxWorks, Seq("window", "researcherId"))
          .join(degree, Seq("window", "researcherId"), "left")
          .join(
            componentFrame.select("window", "researcherId", "componentId", "componentSize"),
            Seq("window", "researcherId")
          )
          .join(corenessFrame, Seq("window", "researcherId"))
          .join(
            communities.select("window", "researcherId", "communityId"),
            Seq("window", "researcherId")
          )
          .select(
            Seq(
              col("window"),
              col("windowStart"),
              col("windowEnd"),
              col("researcherId"),
              col("works"),
              coalesce(col("distinctCoauthors"), lit(0L)).as("distinctCoauthors"),
              col("coauthorSlots"),
              when(
                col("works") > lit(0L),
                col("coauthorSlots").cast("double") / col("works").cast("double")
              )
                .otherwise(lit(0.0))
                .as("avgCoauthorsPerWork"),
              col("maxCoauthors"),
              (col("maxCoauthors") + lit(1L)).as("maxTeamSize"),
              col("maxCoauthorWorkIds"),
              coalesce(col("weightedDegree"), lit(0L)).as("weightedDegree"),
              col("workIds"),
              col("componentId"),
              col("componentSize"),
              col("coreness"),
              col("communityId"),
              lit(MetricVersion).as("metricVersion")
            ) ++ (if (!g4) Seq.empty
                  else
                    Seq(
                      lit(IncompleteWorkPolicy.CoverageResolvedSubset).as("teamSizeBasis"),
                      col("resolvedSubsetWorks")
                    )) ++ mappingColumns ++ Seq(runId.as("graphRunId")): _*
          )
      )
      zero(
        "nodes: P >= 1, M <= C <= W, M <= T, maxTeamSize = M + 1",
        metrics.filter(
          col("works") < lit(1L) || col("maxCoauthors") > col("distinctCoauthors") ||
            col("distinctCoauthors") > col("weightedDegree") ||
            col("maxCoauthors") > col("coauthorSlots") ||
            col("maxTeamSize") =!= col("maxCoauthors") + lit(1L)
        )
      )
      zero(
        if (!g4)
          "nodes: W = T under FX-COMPLETE-WORK-1 (every coauthor slot is a resolved researcher)"
        else
          "nodes: W = T under G4-RESOLVED-PAIRS-v0 (both count resolved-subset coauthor slots)",
        metrics.filter(col("weightedDegree") =!= col("coauthorSlots"))
      )
      zero(
        "nodes: 0 <= coreness <= C",
        metrics.filter(
          col("coreness").isNull || col("coreness") < lit(0) ||
            col("coreness") > col("distinctCoauthors")
        )
      )
      zero(
        "nodes are ACCEPTED researchers",
        metrics.join(
          mapDistinct.filter(accepted).select("researcherId"),
          Seq("researcherId"),
          "left_anti"
        )
      )
      zero(
        "components: every node exactly once",
        bothWays(nodes, componentFrame.select("window", "researcherId"))
      )
      zero(
        "components: no edge joins two components",
        edges
          .join(
            componentFrame.select(
              col("window"),
              col("researcherId").as("researcherA"),
              col("componentId").as("ca")
            ),
            Seq("window", "researcherA")
          )
          .join(
            componentFrame.select(
              col("window"),
              col("researcherId").as("researcherB"),
              col("componentId").as("cb")
            ),
            Seq("window", "researcherB")
          )
          .filter(col("ca") =!= col("cb"))
      )
      zero(
        "communities: every node exactly once",
        bothWays(nodes, communities.select("window", "researcherId"))
      )

      // ---- paths ---------------------------------------------------------------------------------
      val queryRows = for {
        w <- config.windows
        q <- config.pathQueries
      } yield (w.id, q.source, q.target)
      val queries = queryRows.toDF("window", "sourceId", "targetId")
      val paths = GraphAlgorithms.shortestPaths(
        spark,
        queries,
        nodes,
        componentFrame,
        adjacency,
        edges,
        config.maxPathDepth,
        state,
        config.maxPathWalkSteps.getOrElse(config.maxPathDepth)
      ) match {
        case Left(r)  => return Left(r)
        case Right(p) =>
          algorithms += "paths.method" ->
            "multi-source BFS over selected pairs, unweighted hops, smallest-ID parent"
          algorithms += "paths.bfsLayers" -> p.bfsLayers.toString
          algorithms += "paths.walkSteps" -> p.walkSteps.toString
          algorithms += "paths.maxDepth" -> config.maxPathDepth.toString
          p
      }
      val pathFrame = checkpointed("paths", paths.paths.withColumn("graphRunId", runId))
      val hopFrame = checkpointed("path-hops", paths.hops.withColumn("graphRunId", runId))
      zero(
        "paths: REACHABLE has hops = |path| - 1",
        pathFrame.filter(
          col("status") === lit(Reachable) && (col("hops").isNull || size(col("path")) =!= col(
            "hops"
          ) + lit(1))
        )
      )
      zero(
        "paths: every hop names an edge with supporting works",
        hopFrame.filter(col("edgeId").isNull)
      )

      // ---- bridges -------------------------------------------------------------------------------
      val supplied: Option[DataFrame] = config.suppliedPartition.map { sp =>
        val rows = for {
          w <- config.windows
          (r, c) <- sp.memberships
        } yield (w.id, r, c)
        rows.toDF("window", "researcherId", "communityId")
      }
      val detectedPartition = communities.select("window", "researcherId", "communityId")
      val bridgeParts =
        supplied.toVector.map(s =>
          GraphAlgorithms
            .bridges(nodes, adjacency, s, PartitionSupplied, config.suppliedPartition.get.label)
        ) :+ GraphAlgorithms.bridges(
          nodes,
          adjacency,
          detectedPartition,
          PartitionDetected,
          "weighted-lpa-v0"
        )
      val bridges =
        checkpointed(
          "bridge-metrics",
          bridgeParts.reduce(_ unionByName _).withColumn("graphRunId", runId)
        )
      zero(
        "bridges: degree = C for every node and partition",
        bridges
          .join(
            GraphAlgorithms.fresh(metrics.select("window", "researcherId", "distinctCoauthors")),
            Seq("window", "researcherId")
          )
          .filter(col("degree") =!= col("distinctCoauthors"))
      )
      val comparisons = supplied.toVector.map(s =>
        GraphAlgorithms.comparePartitions(
          detectedPartition,
          "DETECTED:weighted-lpa-v0",
          // The supplied partition lists researchers for every window; only window nodes compare.
          s.join(GraphAlgorithms.fresh(nodes), Seq("window", "researcherId"), "left_semi"),
          "SUPPLIED:" + config.suppliedPartition.get.label
        )
      )
      val comparisonFrame = comparisons
        .reduceOption(_ unionByName _)
        .map(c => checkpointed("partition-comparison", c.withColumn("graphRunId", runId)))

      // ---- per-window and per-community summaries ------------------------------------------------
      val windowsFrame = config.windows
        .map(w => (w.id, w.startYear, w.endYear))
        .toDF("window", "windowStart", "windowEnd")
      val reasonCountColumns: Seq[Column] =
        (ReasonColumns ++ (if (!g4) Seq.empty else G4ReasonColumns)).map { case (reason, column) =>
          sum(when(array_contains(col("exclusionReasons"), reason), lit(1L)).otherwise(lit(0L)))
            .as(column)
        } ++ (if (!g4) Seq.empty
              else
                Seq(
                  sum(
                    when(
                      col("status") === "INCLUDED" &&
                        col("resolutionCoverage") ===
                        lit(IncompleteWorkPolicy.CoverageResolvedSubset),
                      lit(1L)
                    ).otherwise(lit(0L))
                  ).as("includedResolvedSubsetWorks")
                ))
      val workCounts =
        inWindows(
          workInclusion.select(
            (Seq("workId", "year", "status", "exclusionReasons") ++
              (if (g4) Seq("resolutionCoverage") else Seq.empty)).map(col): _*
          )
        )
          .groupBy("window")
          .agg(
            count(lit(1)).as("inputWorks"),
            (Seq(
              sum(when(col("status") === "INCLUDED", lit(1L)).otherwise(lit(0L)))
                .as("includedWorks"),
              sum(when(col("status") === "EXCLUDED", lit(1L)).otherwise(lit(0L)))
                .as("excludedWorks")
            ) ++ reasonCountColumns): _*
          )
      val nodeAgg = metrics
        .groupBy("window")
        .agg(
          count(lit(1)).as("nodes"),
          sum("distinctCoauthors").as("sumDegree"),
          sum("weightedDegree").as("sumWeightedDegree"),
          sum("coauthorSlots").as("sumCoauthorSlots"),
          max("coreness").as("maxCoreness")
        )
      val edgeAgg =
        edges.groupBy("window").agg(count(lit(1)).as("edges"), sum("weight").as("totalWeight"))
      val compAgg = componentSizes
        .groupBy("window")
        .agg(
          count(lit(1)).as("components"),
          max("componentSize").as("largestComponentSize"),
          sum(when(col("componentSize") === lit(1L), lit(1L)).otherwise(lit(0L))).as("singletons"),
          sum("componentSize").as("componentNodes")
        )
      val tie = componentSizes
        .join(
          GraphAlgorithms.fresh(compAgg.select("window", "largestComponentSize")),
          Seq("window")
        )
        .filter(col("componentSize") === col("largestComponentSize"))
        .groupBy("window")
        .agg(count(lit(1)).as("largestComponentTieCount"))
      val commAgg = communities
        .groupBy("window")
        .agg(countDistinct(col("communityId")).as("detectedCommunities"))
      def z(name: String): Column = coalesce(col(name), lit(0L)).as(name)
      val windowSummary = checkpointed(
        "window-summary",
        windowsFrame
          .join(GraphAlgorithms.fresh(workCounts), Seq("window"), "left")
          .join(GraphAlgorithms.fresh(nodeAgg), Seq("window"), "left")
          .join(GraphAlgorithms.fresh(edgeAgg), Seq("window"), "left")
          .join(GraphAlgorithms.fresh(compAgg), Seq("window"), "left")
          .join(GraphAlgorithms.fresh(tie), Seq("window"), "left")
          .join(GraphAlgorithms.fresh(commAgg), Seq("window"), "left")
          .select(
            (Seq(
              col("window"),
              col("windowStart"),
              col("windowEnd"),
              z("inputWorks"),
              z("includedWorks"),
              z("excludedWorks"),
              z("excludedIntegrityRejected"),
              z("excludedUnresolved"),
              z("excludedConflict"),
              z("excludedMappingRejected"),
              z("excludedUncovered"),
              z("excludedNoAuthorMentions"),
              z("nodes"),
              z("edges"),
              z("totalWeight"),
              z("sumDegree"),
              z("sumWeightedDegree"),
              z("sumCoauthorSlots"),
              z("components"),
              z("componentNodes"),
              z("largestComponentSize"),
              z("largestComponentTieCount"),
              coalesce(col("largestComponentSize"), lit(0L))
                .as("largestComponentFractionNumerator"),
              coalesce(col("nodes"), lit(0L)).as("largestComponentFractionDenominator"),
              when(
                coalesce(col("nodes"), lit(0L)) > lit(0L),
                col("largestComponentSize").cast("double") / col("nodes").cast("double")
              )
                .as("largestComponentFraction"),
              z("singletons"),
              coalesce(col("maxCoreness"), lit(0)).as("maxCoreness"),
              z("detectedCommunities"),
              lit(NodeInclusionRule).as("nodeInclusionRule"),
              lit(policy).as("incompleteWorkRule"),
              runId.as("graphRunId")
            ) ++ (if (!g4) Seq.empty
                  else
                    Seq(z("excludedIntegrityRejectedPair"), z("includedResolvedSubsetWorks")))): _*
          )
      )
      zero(
        "window: sum C = 2 |E|",
        windowSummary.filter(col("sumDegree") =!= col("edges") * lit(2L))
      )
      zero(
        "window: sum W = 2 sum weight",
        windowSummary.filter(col("sumWeightedDegree") =!= col("totalWeight") * lit(2L))
      )
      zero(
        "window: component sizes sum to nodes",
        windowSummary.filter(col("componentNodes") =!= col("nodes"))
      )
      zero(
        "window: input works = included + excluded",
        windowSummary.filter(col("inputWorks") =!= col("includedWorks") + col("excludedWorks"))
      )

      val componentSummary = checkpointed(
        "component-summary",
        componentSizes
          .join(
            GraphAlgorithms.fresh(compAgg.select("window", "largestComponentSize")),
            Seq("window")
          )
          .join(GraphAlgorithms.fresh(tie), Seq("window"))
          .select(
            col("window"),
            col("componentId"),
            col("componentSize"),
            (col("componentSize") === col("largestComponentSize")).as("isLargest"),
            col("largestComponentTieCount"),
            (col("componentSize") === lit(1L)).as("isSingleton"),
            runId.as("graphRunId")
          )
      )

      val commOf = communities.select("window", "researcherId", "communityId")
      val commEdges = edges
        .select("window", "researcherA", "researcherB", "weight")
        .join(
          GraphAlgorithms.fresh(
            commOf.select(
              col("window"),
              col("researcherId").as("researcherA"),
              col("communityId").as("ca")
            )
          ),
          Seq("window", "researcherA")
        )
        .join(
          GraphAlgorithms.fresh(
            commOf.select(
              col("window"),
              col("researcherId").as("researcherB"),
              col("communityId").as("cb")
            )
          ),
          Seq("window", "researcherB")
        )
      val internal = commEdges
        .filter(col("ca") === col("cb"))
        .groupBy(col("window"), col("ca").as("communityId"))
        .agg(count(lit(1)).as("internalEdges"), sum("weight").as("internalWeight"))
      val cross = commEdges
        .filter(col("ca") =!= col("cb"))
        .select(col("window"), col("ca").as("communityId"), col("weight"))
        .unionByName(
          commEdges
            .filter(col("ca") =!= col("cb"))
            .select(col("window"), col("cb").as("communityId"), col("weight"))
        )
        .groupBy("window", "communityId")
        .agg(count(lit(1)).as("crossEdges"), sum("weight").as("crossWeight"))
      val communitySummary = checkpointed(
        "community-summary",
        commOf
          .groupBy("window", "communityId")
          .agg(count(lit(1)).as("communitySize"))
          .join(GraphAlgorithms.fresh(internal), Seq("window", "communityId"), "left")
          .join(GraphAlgorithms.fresh(cross), Seq("window", "communityId"), "left")
          .select(
            col("window"),
            col("communityId"),
            col("communitySize"),
            z("internalEdges"),
            z("internalWeight"),
            z("crossEdges"),
            z("crossWeight"),
            runId.as("graphRunId")
          )
      )
      zero(
        "communities: sizes sum to nodes",
        communitySummary
          .groupBy("window")
          .agg(sum("communitySize").as("s"))
          .join(GraphAlgorithms.fresh(windowSummary.select("window", "nodes")), Seq("window"))
          .filter(col("s") =!= col("nodes"))
      )
      zero(
        "communities: internal + cross/2 edges = edges",
        communitySummary
          .groupBy("window")
          .agg(sum("internalEdges").as("i"), sum("crossEdges").as("c"))
          .join(GraphAlgorithms.fresh(windowSummary.select("window", "edges")), Seq("window"))
          .filter(col("i") * lit(2L) + col("c") =!= col("edges") * lit(2L))
      )

      // ---- temporal comparison -------------------------------------------------------------------
      def side(window: String, prefix: String): DataFrame =
        metrics
          .filter(col("window") === lit(window))
          .select(
            col("researcherId"),
            col("works").as(prefix + "Works"),
            col("distinctCoauthors").as(prefix + "DistinctCoauthors"),
            col("weightedDegree").as(prefix + "WeightedDegree"),
            col("coreness").as(prefix + "Coreness")
          )
      def edgeSide(window: String, prefix: String): DataFrame =
        edges
          .filter(col("window") === lit(window))
          .select(
            col("researcherA"),
            col("researcherB"),
            col("weight").as(prefix + "Weight"),
            col("supportingWorkIds").as(prefix + "SupportingWorkIds")
          )
      val researcherTemporal = config.comparisons
        .map { c =>
          side(c.earlier.id, "earlier")
            .join(
              GraphAlgorithms.fresh(side(c.later.id, "later")),
              Seq("researcherId"),
              "full_outer"
            )
            .withColumn(
              "status",
              when(col("earlierWorks").isNotNull && col("laterWorks").isNotNull, lit("CONTINUING"))
                .when(col("earlierWorks").isNotNull, lit("EXITED"))
                .otherwise(lit("ENTERED"))
            )
            .withColumn("comparison", lit(c.id))
            .withColumn("earlierWindow", lit(c.earlier.id))
            .withColumn("laterWindow", lit(c.later.id))
        }
        .reduceOption(_ unionByName _)
        .map(df => checkpointed("researcher-temporal", df.withColumn("graphRunId", runId)))
      val edgeTemporal = config.comparisons
        .map { c =>
          edgeSide(c.earlier.id, "earlier")
            .join(
              GraphAlgorithms.fresh(edgeSide(c.later.id, "later")),
              Seq("researcherA", "researcherB"),
              "full_outer"
            )
            .withColumn(
              "status",
              when(
                col("earlierWeight").isNotNull && col("laterWeight").isNotNull,
                lit("CONTINUING")
              )
                .when(col("earlierWeight").isNotNull, lit("ENDED"))
                .otherwise(lit("NEW"))
            )
            .withColumn("earlierWeight", coalesce(col("earlierWeight"), lit(0L)))
            .withColumn("laterWeight", coalesce(col("laterWeight"), lit(0L)))
            .withColumn("comparison", lit(c.id))
            .withColumn("earlierWindow", lit(c.earlier.id))
            .withColumn("laterWindow", lit(c.later.id))
        }
        .reduceOption(_ unionByName _)
        .map(df => checkpointed("edge-temporal", df.withColumn("graphRunId", runId)))

      // ---- J08 pair cross-check ------------------------------------------------------------------
      validPairs.foreach { pairs =>
        val acceptedMap = mapDistinct.filter(accepted).select("mentionId", "researcherId")
        val mapped = pairs
          .join(
            GraphAlgorithms.fresh(
              workInclusion.filter(col("status") === "INCLUDED").select("workId")
            ),
            Seq("workId"),
            "left_semi"
          )
          .join(
            GraphAlgorithms.fresh(
              acceptedMap.select(col("mentionId").as("mentionIdA"), col("researcherId").as("ra"))
            ),
            Seq("mentionIdA")
          )
          .join(
            GraphAlgorithms.fresh(
              acceptedMap.select(col("mentionId").as("mentionIdB"), col("researcherId").as("rb"))
            ),
            Seq("mentionIdB")
          )
          .filter(col("ra") =!= col("rb"))
          .select(
            col("workId"),
            least(col("ra"), col("rb")).as("a"),
            greatest(col("ra"), col("rb")).as("b")
          )
          .distinct()
        val ca =
          canonicalAuthorships.select(col("canonicalWorkId").as("workId"), col("researcherId"))
        val derived = ca
          .select(col("workId"), col("researcherId").as("a"))
          .join(
            GraphAlgorithms.fresh(ca.select(col("workId"), col("researcherId").as("b"))),
            Seq("workId")
          )
          .filter(col("a") < col("b"))
          .distinct()
        zero(
          "J08 pairs mapped through ACCEPTED mentions (self-pairs dropped, deduplicated) = researcher pairs per work",
          bothWays(mapped, derived)
        )
      }

      // ---- semantic summaries (PROPOSAL for Phase 8; computed values only) -----------------------
      val researcherText = metrics.select(
        col("window"),
        lit("RESEARCHER_WINDOW").as("subjectKind"),
        col("researcherId").as("subjectId"),
        format_string(
          if (!g4)
            "Researcher %s in window %s (closed years %d-%d): %d works (P); %d distinct coauthors (C); " +
              "%d coauthor slots (T); average coauthors per work %d/%d (A); at most %d coauthors on one " +
              "work (M), a team of %d authors, on %s; collaboration weight %d distinct shared works (W); " +
              "component %s of %d researchers; coreness %d; detected community %s."
          else
            "Researcher %s in window %s (closed years %d-%d): %d works (P); %d distinct resolved " +
              "coauthors (C); %d resolved-subset coauthor slots (T); average resolved coauthors " +
              "per work %d/%d (A); at most %d resolved coauthors on one work (M), a " +
              "resolved-subset team of %d ACCEPTED " +
              "researchers (not a complete author-team size), on %s; collaboration weight %d " +
              "distinct shared works (W); component %s of %d researchers; coreness %d; detected " +
              "community %s.",
          col("researcherId"),
          col("window"),
          col("windowStart"),
          col("windowEnd"),
          col("works"),
          col("distinctCoauthors"),
          col("coauthorSlots"),
          col("coauthorSlots"),
          col("works"),
          col("maxCoauthors"),
          col("maxTeamSize"),
          array_join(col("maxCoauthorWorkIds"), ", "),
          col("weightedDegree"),
          col("componentId"),
          col("componentSize"),
          col("coreness"),
          col("communityId")
        ).as("text"),
        col("workIds").as("evidenceWorkIds")
      )
      val edgeText = edges.select(
        col("window"),
        lit("EDGE_WINDOW").as("subjectKind"),
        col("edgeId").as("subjectId"),
        format_string(
          "Researchers %s and %s coauthored %d distinct works in window %s (first %d, last %d): %s.",
          col("researcherA"),
          col("researcherB"),
          col("weight"),
          col("window"),
          col("firstYear"),
          col("lastYear"),
          array_join(col("supportingWorkIds"), ", ")
        ).as("text"),
        col("supportingWorkIds").as("evidenceWorkIds")
      )
      // WINDOW rows cite the window's included works. At real scale this is one large array per
      // window; a pointer to work-inclusion would replace it (recorded risk).
      val includedByWindow = inWindows(
        workInclusion.filter(col("status") === "INCLUDED").select("workId", "year")
      ).groupBy("window")
        .agg(sort_array(collect_list(col("workId"))).as("includedWorkIds"))
      val windowText = windowSummary
        .join(GraphAlgorithms.fresh(includedByWindow), Seq("window"), "left")
        .select(
          col("window"),
          lit("WINDOW").as("subjectKind"),
          col("window").as("subjectId"),
          format_string(
            if (!g4)
              "Window %s (closed years %d-%d): %d input works, %d included, %d excluded by fixture rule %s " +
                "(works per cause, every applicable cause counted: integrity-rejected mention %d, " +
                "unresolved mention %d, conflict mention %d, mapping-rejected mention %d, uncovered " +
                "mention %d, no author mentions %d); %d researcher " +
                "nodes; %d edges of total weight %d; %d components, the largest has %d of %d nodes (%d " +
                "component(s) tied for largest); %d singletons; max coreness %d; %d detected communities."
            else
              "Window %s (closed years %d-%d): %d input works, %d included, %d excluded under policy %s " +
                "(identity status never excludes a work; per-class exclusion counts integrity-rejected " +
                "mention %d, unresolved %d, conflict %d, mapping-rejected %d, uncovered %d are works " +
                "excluded for that cause, no author mentions %d); %d researcher " +
                "nodes; %d edges of total weight %d; %d components, the largest has %d of %d nodes (%d " +
                "component(s) tied for largest); %d singletons; max coreness %d; %d detected communities.",
            col("window"),
            col("windowStart"),
            col("windowEnd"),
            col("inputWorks"),
            col("includedWorks"),
            col("excludedWorks"),
            col("incompleteWorkRule"),
            col("excludedIntegrityRejected"),
            col("excludedUnresolved"),
            col("excludedConflict"),
            col("excludedMappingRejected"),
            col("excludedUncovered"),
            col("excludedNoAuthorMentions"),
            col("nodes"),
            col("edges"),
            col("totalWeight"),
            col("components"),
            col("largestComponentSize"),
            col("nodes"),
            col("largestComponentTieCount"),
            col("singletons"),
            col("maxCoreness"),
            col("detectedCommunities")
          ).as("text0"),
          coalesce(col("includedWorkIds"), array().cast("array<string>")).as("evidenceWorkIds"),
          (if (!g4) lit("")
           else
             format_string(
               " %d included works have a non-ACCEPTED mention and contribute their resolved " +
                 "subset only (RESOLVED_SUBSET); %d works are excluded for an integrity-rejected J08 " +
                 "pair row.",
               col("includedResolvedSubsetWorks"),
               col("excludedIntegrityRejectedPair")
             )).as("textG4")
        )
        .select(
          col("window"),
          col("subjectKind"),
          col("subjectId"),
          concat(col("text0"), col("textG4")).as("text"),
          col("evidenceWorkIds")
        )
      val summaries = checkpointed(
        "semantic-summaries",
        researcherText
          .unionByName(edgeText)
          .unionByName(windowText)
          .withColumn("text", concat(col("text"), lit(provenanceSentence)))
          .withColumn("summaryVersion", lit(SummaryVersion))
          .withColumn("graphRunId", runId)
      )

      // ---- per-window counts for the manifest ----------------------------------------------------
      config.windows.foreach { w =>
        val p = "window." + w.id + "."
        val inW = col("window") === lit(w.id)
        val wc = inWindows(workInclusion.select("workId", "year", "status")).filter(inW)
        counted(p + "inputWorks", wc)
        counted(p + "includedWorks", wc.filter(col("status") === "INCLUDED"))
        counted(p + "excludedWorks", wc.filter(col("status") === "EXCLUDED"))
        counted(p + "nodes", metrics.filter(inW))
        counted(p + "edges", edges.filter(inW))
        counted(p + "totalWeight", edges.filter(inW).select(explode(col("supportingWorkIds"))))
      }

      val tables = Vector(
        OutputTable(
          "mention-evidence",
          mentionEvidence,
          windowed = false,
          Seq("workId", "position")
        ),
        OutputTable("unresolved-mentions", unresolved, windowed = false, Seq("workId", "position")),
        OutputTable("work-inclusion", workInclusion, windowed = false, Seq("workId")),
        OutputTable(
          "canonical-authorships",
          canonicalAuthorships,
          windowed = false,
          Seq("canonicalWorkId", "researcherId")
        ),
        OutputTable(
          "rejected-records",
          rejected,
          windowed = false,
          Seq("recordKind", "recordKey", "reason")
        ),
        OutputTable("coauthor-edges", edges, windowed = true, Seq("researcherA", "researcherB")),
        OutputTable("researcher-metrics", metrics, windowed = true, Seq("researcherId")),
        OutputTable("components", componentFrame, windowed = true, Seq("researcherId")),
        OutputTable("component-summary", componentSummary, windowed = true, Seq("componentId")),
        OutputTable("communities", communities, windowed = true, Seq("researcherId")),
        OutputTable("community-summary", communitySummary, windowed = true, Seq("communityId")),
        OutputTable(
          "bridge-metrics",
          bridges,
          windowed = true,
          Seq("partitionKind", "researcherId")
        ),
        OutputTable("paths", pathFrame, windowed = true, Seq("sourceId", "targetId")),
        OutputTable(
          "path-hops",
          hopFrame,
          windowed = true,
          Seq("sourceId", "targetId", "hopIndex")
        ),
        OutputTable("window-summary", windowSummary, windowed = true, Seq("window")),
        OutputTable(
          "semantic-summaries",
          summaries,
          windowed = true,
          Seq("subjectKind", "subjectId")
        )
      ) ++
        comparisonFrame.toVector.map(f =>
          OutputTable("partition-comparison", f, windowed = true, Seq("partitionX"))
        ) ++
        researcherTemporal.toVector.map(f =>
          OutputTable("researcher-temporal", f, windowed = false, Seq("comparison", "researcherId"))
        ) ++
        edgeTemporal.toVector.map(f =>
          OutputTable(
            "edge-temporal",
            f,
            windowed = false,
            Seq("comparison", "researcherA", "researcherB")
          )
        ) ++ g4Tables

      val provenanced = tables.map(t => t.copy(frame = withProvenance(t.name, t.frame)))

      equal(
        "plans: no broadcast exchange in any recorded stage frame (no join side reaches the driver)",
        0L,
        broadcasts.toLong
      )

      val inputPartitions = Vector(
        "input.works" -> input.works.rdd.getNumPartitions,
        "input.mentions" -> input.mentions.rdd.getNumPartitions,
        "adjacency" -> adjacency.rdd.getNumPartitions,
        "canonical-authorships" -> canonicalAuthorships.rdd.getNumPartitions,
        "coauthor-edges" -> edges.rdd.getNumPartitions
      ) ++ input.pairs.toVector.map(p => "input.pairs" -> p.rdd.getNumPartitions)

      Right(
        new CollabResult(
          config,
          input.provenance,
          mp,
          evidenceClassOf(input.provenance, mp),
          provenanced,
          counts.toVector,
          invariants.toVector,
          algorithms.toVector,
          shuffles.toVector,
          inputPartitions,
          held.toVector,
          policy,
          if (g4) Some(lineage) else None
        )
      )
    }

    /** G4-RESOLVED-PAIRS-v0 (SP-G4-1): the mention-pair candidates of every work, their statuses,
      * the work contributions and the Spark-local edge evidence (`edge-evidence-v0`), with the
      * policy's counts and invariants. Everything stays distributed: joins and aggregations are
      * shuffles and the only driver-returning action is `count()`.
      *
      * Candidates are DERIVED from the valid mentions of each work (the self-join below), as the
      * graph's own edges are (canonical-authorship self-join); each candidate is matched to its J08
      * pair of the input's pairs table, and the invariants below require the two sets to agree on
      * every INCLUDED work, so every kept contribution names its J08 pair.
      */
    private def g4Evidence(
        workInclusion: DataFrame,
        mentionEvidence: DataFrame,
        validPairs: DataFrame,
        canonicalAuthorships: DataFrame,
        edges: DataFrame
    ): Vector[OutputTable] = {
      import IncompleteWorkPolicy._
      val m =
        mentionEvidence.select("workId", "mentionId", "resolution", "researcherId", "workStatus")
      val endA = m.select(
        col("workId"),
        col("mentionId").as("mentionIdA"),
        col("resolution").as("resolutionA"),
        col("researcherId").as("researcherIdA"),
        col("workStatus")
      )
      val endB = m.select(
        col("workId"),
        col("mentionId").as("mentionIdB"),
        col("resolution").as("resolutionB"),
        col("researcherId").as("researcherIdB")
      )
      val j08 = validPairs.select(
        col("workId"),
        col("mentionIdA"),
        col("mentionIdB"),
        lit(true).as("j08PairPresent")
      )
      val included = col("workStatus") === "INCLUDED"
      val bothAccepted =
        col("resolutionA") === lit(Accepted) && col("resolutionB") === lit(Accepted)
      val status =
        when(!included, lit(PairOnExcludedWork))
          .when(!bothAccepted, lit(PairUnresolvedEndpoint))
          .when(col("researcherIdA") === col("researcherIdB"), lit(PairCanonicalSelfPair))
          .otherwise(lit(PairKept))
      val candidates = checkpointed(
        CandidateTable,
        endA
          .join(GraphAlgorithms.fresh(endB), Seq("workId"))
          .filter(col("mentionIdA") < col("mentionIdB"))
          .join(
            GraphAlgorithms.fresh(workInclusion.select(col("workId"), col("year").as("workYear"))),
            Seq("workId")
          )
          .join(GraphAlgorithms.fresh(j08), Seq("workId", "mentionIdA", "mentionIdB"), "left")
          .withColumn("pairStatus", status)
          .select(
            col("workId"),
            col("workYear"),
            col("workStatus"),
            col("mentionIdA"),
            col("mentionIdB"),
            col("resolutionA"),
            col("resolutionB"),
            col("researcherIdA"),
            col("researcherIdB"),
            col("pairStatus"),
            when(
              col("pairStatus") === lit(PairKept),
              least(col("researcherIdA"), col("researcherIdB"))
            )
              .as("canonicalResearcherA"),
            when(
              col("pairStatus") === lit(PairKept),
              greatest(col("researcherIdA"), col("researcherIdB"))
            ).as("canonicalResearcherB"),
            coalesce(col("j08PairPresent"), lit(false)).as("j08PairPresent"),
            lit(policy).as("incompleteWorkPolicy"),
            runId.as("graphRunId")
          )
      )
      val nCandidates = counted("g4.mentionPairs.candidates", candidates)
      val byStatus = PairStatuses.map { st =>
        st -> counted("g4.mentionPairs." + st, candidates.filter(col("pairStatus") === lit(st)))
      }.toMap
      equal(
        "G4: mention-pair candidates = on excluded works + unresolved endpoint + canonical " +
          "self-pair + kept",
        nCandidates,
        PairStatuses.map(byStatus).sum
      )
      // Per non-ACCEPTED status: excluded candidates with >= 1 endpoint of that status (a pair
      // with two different non-ACCEPTED endpoints counts under both).
      NonAcceptedStatuses.foreach { st =>
        counted(
          "g4.mentionPairs." + PairUnresolvedEndpoint + ".endpointStatus." + st,
          candidates.filter(
            col("pairStatus") === lit(PairUnresolvedEndpoint) &&
              (col("resolutionA") === lit(st) || col("resolutionB") === lit(st))
          )
        )
      }
      counted("g4.mentionPairs.j08Matched", candidates.filter(col("j08PairPresent")))
      counted("g4.j08Pairs.valid", validPairs)
      val includedWorks = workInclusion.filter(col("status") === "INCLUDED").select("workId")
      zero(
        "G4: on INCLUDED works the mention-pair candidates are exactly the valid J08 pairs",
        bothWays(
          candidates.filter(included).select("workId", "mentionIdA", "mentionIdB"),
          validPairs
            .join(GraphAlgorithms.fresh(includedWorks), Seq("workId"), "left_semi")
            .select("workId", "mentionIdA", "mentionIdB")
        )
      )
      zero(
        "G4: a kept candidate has two ACCEPTED endpoints, two different researchers and its J08 pair",
        candidates.filter(
          col("pairStatus") === lit(PairKept) && (!bothAccepted ||
            col("researcherIdA").isNull || col("researcherIdA") === col("researcherIdB") ||
            !col("j08PairPresent"))
        )
      )

      // ---- contributions: kept pairs of one work naming one canonical pair count once ----------
      val kept = candidates.filter(col("pairStatus") === lit(PairKept))
      val contributions = persist(
        kept
          .groupBy("workId", "workYear", "canonicalResearcherA", "canonicalResearcherB")
          .agg(count(lit(1)).as("workMentionPairCount"))
      )
      val nContributions = counted("g4.workContributions", contributions)
      // Counted independently of the grouping above: every kept pair after the first (smallest
      // mention IDs) of its (work, canonical pair) is a consolidated duplicate.
      val rank = org.apache.spark.sql.expressions.Window
        .partitionBy("workId", "canonicalResearcherA", "canonicalResearcherB")
        .orderBy(col("mentionIdA"), col("mentionIdB"))
      val nConsolidated = counted(
        "g4.workContributions.consolidatedDuplicateMentionPairs",
        kept.withColumn("__rank", row_number().over(rank)).filter(col("__rank") > lit(1))
      )
      counted(
        "g4.workContributions.withConsolidation",
        contributions.filter(col("workMentionPairCount") > lit(1L))
      )
      equal(
        "G4: kept mention pairs = work contributions + consolidated duplicate mention pairs",
        byStatus(PairKept),
        nContributions + nConsolidated
      )
      val ca = canonicalAuthorships.select(col("canonicalWorkId").as("workId"), col("researcherId"))
      zero(
        "G4: work contributions = researcher pairs per work of the canonical authorships",
        bothWays(
          contributions.select(
            col("workId"),
            col("canonicalResearcherA").as("a"),
            col("canonicalResearcherB").as("b")
          ),
          ca.select(col("workId"), col("researcherId").as("a"))
            .join(
              GraphAlgorithms.fresh(ca.select(col("workId"), col("researcherId").as("b"))),
              Seq("workId")
            )
            .filter(col("a") < col("b"))
            .distinct()
        )
      )

      // ---- edge evidence: one row per (window, edge, work, kept mention pair) --------------------
      def litOpt(v: Option[String]): Column = v.map(lit).getOrElse(lit(null).cast("string"))
      val perWindow = inWindows(
        kept
          .join(
            GraphAlgorithms.fresh(
              contributions.select(
                "workId",
                "canonicalResearcherA",
                "canonicalResearcherB",
                "workMentionPairCount"
              )
            ),
            Seq("workId", "canonicalResearcherA", "canonicalResearcherB")
          )
          .withColumn("year", col("workYear"))
      )
      val evidence = checkpointed(
        EvidenceTable,
        perWindow
          .join(
            GraphAlgorithms.fresh(
              edges.select(
                col("window"),
                col("researcherA").as("canonicalResearcherA"),
                col("researcherB").as("canonicalResearcherB"),
                col("edgeId")
              )
            ),
            Seq("window", "canonicalResearcherA", "canonicalResearcherB"),
            "left"
          )
          .select(
            col("window"),
            col("windowStart"),
            col("windowEnd"),
            col("edgeId"),
            col("canonicalResearcherA").as("researcherA"),
            col("canonicalResearcherB").as("researcherB"),
            col("workId"),
            col("workYear"),
            col("mentionIdA"),
            col("mentionIdB"),
            col("resolutionA"),
            col("resolutionB"),
            col("researcherIdA"),
            col("researcherIdB"),
            col("j08PairPresent"),
            col("workMentionPairCount"),
            lit(policy).as("incompleteWorkPolicy"),
            lit(EvidenceVersion).as("edgeEvidenceVersion"),
            litOpt(lineage.exportRunId).as("exportRunId"),
            litOpt(lineage.exportManifestSha256).as("exportManifestSha256"),
            lit(lineage.dblpExtractRunId).as("dblpExtractRunId"),
            lit(lineage.dblpExtractSnapshot).as("dblpExtractSnapshot"),
            lit(lineage.resolutionRunId).as("resolutionRunId"),
            litOpt(lineage.resolutionSnapshot).as("resolutionSnapshot"),
            litOpt(lineage.resolutionPolicySha256).as("resolutionPolicySha256"),
            litOpt(lineage.projectionRule).as("projectionRule"),
            runId.as("graphRunId")
          )
      )
      counted("g4.edgeEvidence.rows", evidence)
      zero(
        "G4 edge evidence: every row names an exported edge",
        evidence.filter(col("edgeId").isNull)
      )
      zero(
        "G4 edge evidence: every exported edge has evidence",
        edges
          .select("window", "edgeId")
          .join(GraphAlgorithms.fresh(evidence), Seq("window", "edgeId"), "left_anti")
      )
      val perEdge = evidence
        .groupBy("window", "edgeId")
        .agg(
          countDistinct(col("workId")).as("evidenceWorks"),
          sort_array(collect_set(col("workId"))).as("evidenceWorkIds"),
          min(col("workYear")).as("evidenceFirstYear"),
          max(col("workYear")).as("evidenceLastYear")
        )
      zero(
        "G4 edge evidence: weight, supportingWorkIds and first/last year equal the evidence",
        edges
          .join(GraphAlgorithms.fresh(perEdge), Seq("window", "edgeId"))
          .filter(
            col("weight") =!= col("evidenceWorks") ||
              !(sort_array(col("supportingWorkIds")) <=> col("evidenceWorkIds")) ||
              !(col("firstYear") <=> col("evidenceFirstYear")) ||
              !(col("lastYear") <=> col("evidenceLastYear"))
          )
      )
      Vector(
        OutputTable(
          CandidateTable,
          candidates,
          windowed = false,
          Seq("workId", "mentionIdA", "mentionIdB")
        ),
        OutputTable(
          EvidenceTable,
          evidence,
          windowed = true,
          Seq("edgeId", "workId", "mentionIdA", "mentionIdB")
        )
      )
    }
  }
}
