package scholarchain.spark.collab

import org.apache.spark.sql.{Column, DataFrame, Dataset, Encoders, Row, SparkSession}
import org.apache.spark.sql.execution.LogicalRDD
import org.apache.spark.sql.functions._
import org.apache.spark.sql.types.{IntegerType, StringType}

import scholarchain.spark.collab.CollabModel._

/** Materializes iterative state with its plan cut, so an iteration never re-analyzes the lineage of
  * the previous ones. Every `interval`-th iteration is a reliable checkpoint (written to the
  * checkpoint directory); the others are local checkpoints (executor block storage, memory and
  * disk). Limit: a local checkpoint has no lineage, so an executor lost between two reliable
  * checkpoints fails the job (fail closed; rerun). `interval = 1` makes every iteration reliable.
  *
  * Statistics (SP-G4-3): Spark 3.5's `checkpoint` and `localCheckpoint` copy the size estimate of
  * the plan they cut into the new leaf. Without row counts, Spark estimates a join whose sides have
  * no distinct keys as the PRODUCT of their sizes. An iteration that joins its state with a frame
  * derived from that state (coreness: `current LEFT JOIN peel`) therefore squares the carried
  * estimate every iteration, until the next checkpoint throws `ArithmeticException: BigInteger
  * would overflow supported range` (about 26 coreness rounds on the real B2 cohort). So each
  * returned frame is rebuilt on the SAME checkpointed RDD, output partitioning, output ordering and
  * constraints, with no carried statistics: its estimate is Spark's default for an RDD of unknown
  * size (`spark.sql.defaultSizeInBytes`), and every iteration's estimate is bounded by its own
  * fixed plan shape. Rows, partitioning and lineage cut are those of the checkpoint.
  *
  * Plan consequence: a size estimate selects only the join strategy here. The graph session sets
  * both broadcast thresholds to -1 and leaves `spark.sql.join.preferSortMergeJoin` at its default
  * (true), so every equi-join stays a sort-merge join on either estimate: the physical plan, its
  * exchanges and its row order do not change; only the logical estimate does.
  *
  * Limit: `LogicalRDD` is a Spark internal API (`org.apache.spark.sql.execution`), used as pinned
  * by the build (Spark 3.5.8). A checkpoint that does not yield a `LogicalRDD` leaf fails closed.
  */
final class IterationState(interval: Int) {
  def apply(df: DataFrame, iteration: Int): DataFrame = {
    val cut =
      if (iteration % interval == 0) df.checkpoint(eager = true)
      else df.localCheckpoint(eager = true)
    IterationState.withoutCarriedStatistics(cut)
  }

  /** Kept for callers; checkpointed blocks are released by Spark's context cleaner. */
  def release(df: DataFrame): Unit = ()
}

object IterationState {

  /** The checkpointed frame `cut` on a new leaf with the same output attributes, checkpointed RDD,
    * output partitioning, output ordering, streaming flag and constraints, and no carried
    * statistics.
    */
  def withoutCarriedStatistics(cut: DataFrame): DataFrame =
    cut.queryExecution.logical match {
      case leaf: LogicalRDD =>
        val session = cut.sparkSession
        val fresh = LogicalRDD(
          leaf.output,
          leaf.rdd,
          leaf.outputPartitioning,
          leaf.outputOrdering,
          leaf.isStreaming
        )(session, None, Some(leaf.constraints))
        new Dataset[Row](session, fresh, Encoders.row(fresh.schema))
      case other =>
        throw new IllegalStateException(
          "IterationState: a checkpoint did not yield a LogicalRDD leaf but " + other.nodeName
        )
    }
}

/** Per-window iterative graph algorithms over the undirected researcher graph, in Spark SQL. Every
  * frame is keyed by `window`, so all configured windows run in the same jobs. The only
  * driver-returning action is `count()`.
  *
  * Inputs:
  *   - nodes: (window, researcherId)
  *   - adjacency: (window, src, dst, weight, edgeId), both directions of every edge
  */
object GraphAlgorithms {

  final case class IterationResult(frame: DataFrame, iterations: Int, converged: Boolean)

  // -----------------------------------------------------------------------------------------------
  // Connected components: synchronous min-label propagation. Converges in (largest component
  // eccentricity + 1) iterations; `maxIterations` fails closed.

  def components(
      nodes: DataFrame,
      adjacency: DataFrame,
      maxIterations: Int,
      state: IterationState
  ): Either[CollabRefusal, IterationResult] = {
    val adj = adjacency.select("window", "src", "dst")
    var labels: DataFrame =
      nodes.select(col("window"), col("researcherId").as("id"), col("researcherId").as("label"))
    var held: DataFrame = null
    var iteration = 0
    var changed = 1L
    while (changed > 0L && iteration < maxIterations) {
      iteration += 1
      val neighbourMin = adj
        .join(
          labels.select(col("window"), col("id").as("dst"), col("label").as("nl")),
          Seq("window", "dst")
        )
        .groupBy(col("window"), col("src").as("id"))
        .agg(min("nl").as("nmin"))
      val next = labels
        .join(neighbourMin, Seq("window", "id"), "left")
        .select(
          col("window"),
          col("id"),
          col("label").as("old"),
          least(col("label"), coalesce(col("nmin"), col("label"))).as("label")
        )
      val materialized = state(next, iteration)
      changed = materialized.filter(col("old") =!= col("label")).count()
      state.release(held)
      held = materialized
      labels = materialized.select("window", "id", "label")
    }
    if (changed > 0L)
      Left(
        CollabRefusal(
          CollabRefusal.IterationLimit,
          "connected components did not converge within " + maxIterations + " iterations"
        )
      )
    else {
      val out = labels.select(
        col("window"),
        col("id").as("researcherId"),
        col("label").as("componentId")
      )
      Right(IterationResult(out, iteration, converged = true))
    }
  }

  // -----------------------------------------------------------------------------------------------
  // Coreness: batch k-core peeling, unweighted, on distinct neighbours. One shared k for every
  // window: in a round, every node of residual degree <= k is peeled with coreness k; a round
  // that peels nothing raises k by 1. Each window therefore follows the standard peeling order,
  // with idle rounds. `maxRounds` fails closed.

  def coreness(
      nodes: DataFrame,
      adjacency: DataFrame,
      maxRounds: Int,
      state: IterationState
  ): Either[CollabRefusal, IterationResult] = {
    val adj = adjacency.select("window", "src", "dst")
    var current: DataFrame = nodes.select(
      col("window"),
      col("researcherId").as("id"),
      lit(null).cast(IntegerType).as("coreness")
    )
    var held: DataFrame = null
    var k = 0
    var round = 0
    var remaining = 1L
    while (remaining > 0L && round < maxRounds) {
      round += 1
      val rem = current.filter(col("coreness").isNull).select("window", "id")
      val live = adj
        .join(rem.select(col("window"), col("id").as("src")), Seq("window", "src"), "left_semi")
        .join(rem.select(col("window"), col("id").as("dst")), Seq("window", "dst"), "left_semi")
      val degree = live.groupBy(col("window"), col("src").as("id")).agg(count(lit(1)).as("deg"))
      val peel = rem
        .join(degree, Seq("window", "id"), "left")
        .filter(coalesce(col("deg"), lit(0L)) <= lit(k.toLong))
        .select(col("window"), col("id"), lit(true).as("peeled"))
      val next = current
        .join(peel, Seq("window", "id"), "left")
        .select(
          col("window"),
          col("id"),
          when(col("coreness").isNull && col("peeled") === lit(true), lit(k))
            .otherwise(col("coreness"))
            .as("coreness"),
          coalesce(col("peeled"), lit(false)).as("peeled")
        )
      val materialized = state(next, round)
      val peeledNow = materialized.filter(col("peeled")).count()
      remaining = materialized.filter(col("coreness").isNull).count()
      state.release(held)
      held = materialized
      current = materialized.select("window", "id", "coreness")
      if (peeledNow == 0L) k += 1
    }
    if (remaining > 0L)
      Left(
        CollabRefusal(
          CollabRefusal.IterationLimit,
          "coreness peeling did not finish within " + maxRounds + " rounds"
        )
      )
    else
      Right(
        IterationResult(
          current.select(col("window"), col("id").as("researcherId"), col("coreness")),
          round,
          converged = true
        )
      )
  }

  // -----------------------------------------------------------------------------------------------
  // Communities: weighted label propagation, partially asynchronous, deterministic for a seed.
  //
  // - Initial label: the node's own researcherId.
  // - Score of label l at node v: the sum of edge weights to neighbours currently labelled l.
  // - A node is STABLE when its current label has the maximum score, or it has no neighbour. A
  //   stable node keeps its label, so a tie with the maximum keeps the current label.
  // - An unstable node that is ACTIVE in this iteration moves to the maximum-score label; among
  //   tied labels it takes the one with the smallest sha2(seed:label), then the smallest label.
  // - ACTIVE: pmod(xxhash64(seed, iteration, window, id), 2) = 0. Updating only about half of the
  //   unstable nodes per iteration breaks the two-cycles that synchronous label propagation enters
  //   on a heavy edge (A takes B's label while B takes A's).
  // - Converged: an iteration in which no node is unstable. Then no label changes. Otherwise the
  //   run stops after `maxIterations` updates with converged = false; that is recorded, not hidden.
  //
  // Labels are arbitrary; the reported communityId is the smallest member researcherId, so two
  // partitions compare without label IDs.

  def labelPropagation(
      nodes: DataFrame,
      adjacency: DataFrame,
      params: LpaParams,
      state: IterationState
  ): IterationResult = {
    val adj = adjacency.select("window", "src", "dst", "weight")
    val seedText = params.seed.toString + ":"
    var labels: DataFrame =
      nodes.select(col("window"), col("researcherId").as("id"), col("researcherId").as("label"))
    var held: DataFrame = null
    var iteration = 0
    var converged = false
    var running = true
    var updates = 0
    while (running) {
      iteration += 1
      val votes = adj
        .join(
          labels.select(col("window"), col("id").as("dst"), col("label").as("vl")),
          Seq("window", "dst")
        )
        .groupBy(col("window"), col("src").as("id"), col("vl"))
        .agg(sum("weight").as("score"))
      val maxScore = votes.groupBy("window", "id").agg(max("score").as("maxScore"))
      val best = votes
        .join(maxScore, Seq("window", "id"))
        .filter(col("score") === col("maxScore"))
        .groupBy("window", "id")
        .agg(
          min(struct(sha2(concat(lit(seedText), col("vl")), 256).as("h"), col("vl").as("l")))
            .as("best")
        )
        .select(col("window"), col("id"), col("best.l").as("bestLabel"))
      val currentScore = votes
        .join(labels, Seq("window", "id"))
        .filter(col("vl") === col("label"))
        .select(col("window"), col("id"), col("score").as("currentScore"))
      val active =
        pmod(xxhash64(lit(params.seed), lit(iteration), col("window"), col("id")), lit(2L)) === lit(
          0L
        )
      val decided = labels
        .join(maxScore, Seq("window", "id"), "left")
        .join(best, Seq("window", "id"), "left")
        .join(currentScore, Seq("window", "id"), "left")
        .select(
          col("window"),
          col("id"),
          col("label"),
          col("bestLabel"),
          (col("maxScore").isNull || coalesce(col("currentScore"), lit(0L)) === col("maxScore"))
            .as("stable"),
          active.as("active")
        )
      val materialized = state(decided, iteration)
      val unstable = materialized.filter(!col("stable")).count()
      state.release(held)
      held = materialized
      if (unstable == 0L) {
        converged = true
        running = false
        labels = materialized.select("window", "id", "label")
      } else if (updates >= params.maxIterations) {
        running = false
        labels = materialized.select("window", "id", "label")
      } else {
        updates += 1
        labels = materialized.select(
          col("window"),
          col("id"),
          when(!col("stable") && col("active"), col("bestLabel"))
            .otherwise(col("label"))
            .as("label")
        )
      }
    }
    val canonical = labels
      .groupBy("window", "label")
      .agg(min("id").as("communityId"))
    val out = labels
      .join(canonical, Seq("window", "label"))
      .select(
        col("window"),
        col("id").as("researcherId"),
        col("communityId"),
        col("label").as("rawLabel")
      )
    IterationResult(out, updates, converged)
  }

  // -----------------------------------------------------------------------------------------------
  // Selected-pair shortest paths: multi-source BFS, unweighted hops, with the smallest-ID parent
  // among the previous layer's neighbours (deterministic tie-break). Status:
  //   MISSING_RESEARCHER: an endpoint is not a node of the window (it may exist elsewhere, or not
  //     be a researcher at all, such as an unresolved mention);
  //   UNREACHABLE: both endpoints are nodes, in different components;
  //   REACHABLE: a shortest path is found (0 hops when source = target);
  //   BEYOND_MAX_DEPTH: same component, but not reached within `maxDepth` hops.

  final case class PathResult(paths: DataFrame, hops: DataFrame, bfsLayers: Int, walkSteps: Int)

  def shortestPaths(
      spark: SparkSession,
      queries: DataFrame,
      nodes: DataFrame,
      components: DataFrame,
      adjacency: DataFrame,
      edges: DataFrame,
      maxDepth: Int,
      state: IterationState,
      maxWalkSteps: Int = -1
  ): Either[CollabRefusal, PathResult] = {
    // The walk back needs exactly `hops` steps, so with the default (maxDepth) it cannot exceed
    // its limit; a separate, lower limit exists so the fail-closed path is reachable and tested.
    val walkLimit = if (maxWalkSteps < 0) maxDepth else maxWalkSteps
    val adj = adjacency.select("window", "src", "dst")
    val comp = components.select("window", "researcherId", "componentId")
    val classified = queries
      .join(
        comp.select(col("window"), col("researcherId").as("sourceId"), col("componentId").as("sc")),
        Seq("window", "sourceId"),
        "left"
      )
      .join(
        comp.select(col("window"), col("researcherId").as("targetId"), col("componentId").as("tc")),
        Seq("window", "targetId"),
        "left"
      )
      .select(
        col("window"),
        col("sourceId"),
        col("targetId"),
        filter(
          array(
            when(col("sc").isNull, col("sourceId")),
            when(col("tc").isNull && col("targetId") =!= col("sourceId"), col("targetId"))
          ),
          (x: Column) => x.isNotNull
        ).as("missingEndpoints"),
        when(col("sc").isNull || col("tc").isNull, lit(MissingResearcher))
          .when(col("sc") =!= col("tc"), lit(Unreachable))
          .otherwise(lit("SEARCH"))
          .as("pre")
      )
      .checkpoint(eager = true)
    val search =
      classified.filter(col("pre") === lit("SEARCH")).select("window", "sourceId", "targetId")

    // BFS layers. visited: (window, sourceId, node, dist, parent)
    var visited: DataFrame = search
      .select("window", "sourceId")
      .distinct()
      .select(
        col("window"),
        col("sourceId"),
        col("sourceId").as("node"),
        lit(0).as("dist"),
        lit(null).cast(StringType).as("parent")
      )
    var frontier = visited
    var heldVisited: DataFrame = null
    var heldFrontier: DataFrame = null
    var depth = 0
    var searching = true
    var step = 0
    while (searching && depth < maxDepth) {
      step += 1
      val left = search
        .join(
          visited.select(col("window"), col("sourceId"), col("node").as("targetId")),
          Seq("window", "sourceId", "targetId"),
          "left_anti"
        )
        .count()
      if (left == 0L) searching = false
      else {
        depth += 1
        val next = frontier
          .select(col("window"), col("sourceId"), col("node").as("src"))
          .join(adj, Seq("window", "src"))
          .select(col("window"), col("sourceId"), col("dst").as("node"), col("src").as("parent"))
          .join(
            visited.select("window", "sourceId", "node"),
            Seq("window", "sourceId", "node"),
            "left_anti"
          )
          .groupBy("window", "sourceId", "node")
          .agg(min("parent").as("parent"))
          .select(col("window"), col("sourceId"), col("node"), lit(depth).as("dist"), col("parent"))
        val nextM = state(next, step)
        val found = nextM.count()
        if (found == 0L) {
          searching = false
          state.release(nextM)
        } else {
          val union = state(visited.unionByName(nextM), step)
          union.count()
          state.release(heldVisited)
          state.release(heldFrontier)
          heldVisited = union
          heldFrontier = nextM
          visited = union
          frontier = nextM
        }
      }
    }

    // Walk back from each reached target to its source along parent pointers.
    val reached = search.join(
      visited.select(col("window"), col("sourceId"), col("node").as("targetId"), col("dist")),
      Seq("window", "sourceId", "targetId")
    )
    var walk: DataFrame = reached.select(
      col("window"),
      col("sourceId"),
      col("targetId"),
      col("dist"),
      col("targetId").as("cur"),
      array(col("targetId")).as("path")
    )
    var heldWalk: DataFrame = null
    var walkSteps = 0
    val parents =
      visited.select(col("window"), col("sourceId"), col("node").as("cur"), col("parent"))
    var pending = walk.filter(col("cur") =!= col("sourceId")).count()
    while (pending > 0L && walkSteps < walkLimit) {
      walkSteps += 1
      val stepped = walk
        .join(parents, Seq("window", "sourceId", "cur"), "left")
        .select(
          col("window"),
          col("sourceId"),
          col("targetId"),
          col("dist"),
          when(col("cur") === col("sourceId"), col("cur")).otherwise(col("parent")).as("cur"),
          when(col("cur") === col("sourceId"), col("path"))
            .otherwise(concat(array(col("parent")), col("path")))
            .as("path")
        )
      val m = state(stepped, walkSteps)
      state.release(heldWalk)
      heldWalk = m
      walk = m
      pending = walk.filter(col("cur") =!= col("sourceId")).count()
    }
    if (pending > 0L)
      Left(
        CollabRefusal(
          CollabRefusal.IterationLimit,
          "path reconstruction did not reach the source within " + walkLimit + " steps"
        )
      )
    else {
      val paths = classified
        .join(
          walk.select("window", "sourceId", "targetId", "dist", "path"),
          Seq("window", "sourceId", "targetId"),
          "left"
        )
        .select(
          col("window"),
          col("sourceId"),
          col("targetId"),
          when(col("pre") =!= lit("SEARCH"), col("pre"))
            .when(col("path").isNotNull, lit(Reachable))
            .otherwise(lit(BeyondMaxDepth))
            .as("status"),
          col("dist").as("hops"),
          col("path"),
          col("missingEndpoints")
        )
      val hops = paths
        .filter(col("status") === lit(Reachable) && col("hops") > lit(0))
        .select(
          col("window"),
          col("sourceId"),
          col("targetId"),
          col("path"),
          explode(sequence(lit(0), col("hops") - lit(1))).as("hopIndex")
        )
        .select(
          col("window"),
          col("sourceId"),
          col("targetId"),
          col("hopIndex"),
          element_at(col("path"), col("hopIndex") + lit(1)).as("fromId"),
          element_at(col("path"), col("hopIndex") + lit(2)).as("toId")
        )
        .withColumn("researcherA", least(col("fromId"), col("toId")))
        .withColumn("researcherB", greatest(col("fromId"), col("toId")))
        .join(
          edges.select(
            "window",
            "researcherA",
            "researcherB",
            "edgeId",
            "weight",
            "supportingWorkIds"
          ),
          Seq("window", "researcherA", "researcherB"),
          "left"
        )
        .select(
          "window",
          "sourceId",
          "targetId",
          "hopIndex",
          "fromId",
          "toId",
          "edgeId",
          "weight",
          "supportingWorkIds"
        )
      Right(PathResult(paths, hops, depth, walkSteps))
    }
  }

  /** Re-projects every column under a new alias, so the returned frame carries fresh attribute ids.
    * Joining a frame with another frame derived from the same (checkpointed) parent on the shared
    * ids is rejected by some Spark 3.5 builds (observed on EMR 7.14.0: INTERNAL_ERROR "conflicting
    * references in Join"). The right side of a USING join is wrapped with this; values, column
    * names and the join result are unchanged.
    */
  def fresh(df: DataFrame): DataFrame =
    df.select(df.columns.toSeq.map(c => col("`" + c.replace("`", "``") + "`").as(c)): _*)

  // -----------------------------------------------------------------------------------------------
  // Bridge metrics against a partition (window, researcherId, communityId).
  //
  // For a node v of degree k (distinct neighbours) and k_s neighbours in community s:
  //   crossCommunityDegree = number of neighbours outside v's community (unweighted);
  //   crossCommunityWeight = sum of edge weights to those neighbours;
  //   externalCommunities  = number of distinct other communities among the neighbours;
  //   participation        = 1 - sum_s (k_s / k)^2, unweighted, v's own community included,
  //                          stored exactly as participationNumerator / participationDenominator
  //                          = (k^2 - sum_s k_s^2) / k^2.
  // Conventions:
  //   ISOLATE (k = 0): degree 0, cross 0, external 0, participation null.
  //   UNASSIGNED (v has no community in the partition): every bridge value null.
  //   An unassigned NEIGHBOUR counts as its own singleton community and is reported in
  //   unassignedNeighbours.
  // Limits: participation depends entirely on the partition; it says nothing about edge weights
  // (crossCommunityWeight carries those), and on a supplied partition it measures position
  // against that supplied grouping only, not against any discovered structure.

  def bridges(
      nodes: DataFrame,
      adjacency: DataFrame,
      partition: DataFrame,
      partitionKind: String,
      partitionLabel: String
  ): DataFrame = {
    // Every side of every join below is re-projected under fresh column names (a new alias, hence a
    // new attribute id), so no two join inputs share an attribute id even when `nodes`, `adjacency`
    // and `partition` derive from one parent frame. Some Spark 3.5 builds (observed on EMR 7.14.0)
    // reject the shared-id form with INTERNAL_ERROR "conflicting references in Join". The join
    // conditions are explicit and the result is identical to the previous natural-key joins.
    val part = partition.select(
      col("window").as("pWindow"),
      col("researcherId").as("pResearcherId"),
      col("communityId").as("pCommunityId")
    )
    val assigned = nodes
      .select(col("window").as("nWindow"), col("researcherId").as("nResearcherId"))
      .join(
        part,
        col("nWindow") === col("pWindow") && col("nResearcherId") === col("pResearcherId"),
        "left"
      )
      .select(
        col("nWindow").as("window"),
        col("nResearcherId").as("researcherId"),
        col("pCommunityId").as("communityId")
      )
    val srcSide = assigned.select(
      col("window").as("sWindow"),
      col("researcherId").as("sResearcherId"),
      col("communityId").as("srcComm")
    )
    val dstSide = assigned.select(
      col("window").as("dWindow"),
      col("researcherId").as("dResearcherId"),
      col("communityId").as("dstRaw")
    )
    val adj = adjacency.select(
      col("window").as("aWindow"),
      col("src").as("aSrc"),
      col("dst").as("aDst"),
      col("weight").as("aWeight")
    )
    val withComms = adj
      .join(srcSide, col("aWindow") === col("sWindow") && col("aSrc") === col("sResearcherId"))
      .join(dstSide, col("aWindow") === col("dWindow") && col("aDst") === col("dResearcherId"))
      .select(
        col("aWindow").as("window"),
        col("aSrc").as("src"),
        col("aDst").as("dst"),
        col("aWeight").as("weight"),
        col("srcComm"),
        col("dstRaw")
      )
      .withColumn("unassigned", col("dstRaw").isNull)
      .withColumn("dstComm", coalesce(col("dstRaw"), concat(lit("unassigned:"), col("dst"))))
    val perComm = withComms
      .groupBy("window", "src", "srcComm", "dstComm")
      .agg(
        count(lit(1)).as("ks"),
        sum("weight").as("ws"),
        sum(when(col("unassigned"), lit(1L)).otherwise(lit(0L))).as("us")
      )
    val external = col("dstComm") =!= col("srcComm")
    val perNode = perComm
      .groupBy(col("window"), col("src").as("researcherId"))
      .agg(
        sum("ks").as("degree"),
        sum(when(external, col("ks")).otherwise(lit(0L))).as("crossCommunityDegree"),
        sum(when(external, col("ws")).otherwise(lit(0L))).as("crossCommunityWeight"),
        sum(when(external, lit(1L)).otherwise(lit(0L))).as("externalCommunities"),
        sum(col("ks") * col("ks")).as("sumSquares"),
        sum("us").as("unassignedNeighbours")
      )
    val k = coalesce(col("degree"), lit(0L))
    val perNodeR = perNode.select(
      col("window").as("qWindow"),
      col("researcherId").as("qResearcherId"),
      col("degree"),
      col("crossCommunityDegree"),
      col("crossCommunityWeight"),
      col("externalCommunities"),
      col("sumSquares"),
      col("unassignedNeighbours")
    )
    assigned
      .join(
        perNodeR,
        col("window") === col("qWindow") && col("researcherId") === col("qResearcherId"),
        "left"
      )
      .select(
        col("window"),
        lit(partitionKind).as("partitionKind"),
        lit(partitionLabel).as("partitionLabel"),
        col("researcherId"),
        col("communityId"),
        when(col("communityId").isNull, lit(BridgeUnassigned))
          .when(k === lit(0L), lit(BridgeIsolate))
          .otherwise(lit(BridgeOk))
          .as("status"),
        k.as("degree"),
        when(col("communityId").isNull, lit(null).cast("long"))
          .otherwise(coalesce(col("crossCommunityDegree"), lit(0L)))
          .as("crossCommunityDegree"),
        when(col("communityId").isNull, lit(null).cast("long"))
          .otherwise(coalesce(col("crossCommunityWeight"), lit(0L)))
          .as("crossCommunityWeight"),
        when(col("communityId").isNull, lit(null).cast("long"))
          .otherwise(coalesce(col("externalCommunities"), lit(0L)))
          .as("externalCommunities"),
        coalesce(col("unassignedNeighbours"), lit(0L)).as("unassignedNeighbours"),
        when(col("communityId").isNull || k === lit(0L), lit(null).cast("long"))
          .otherwise(k * k - col("sumSquares"))
          .as("participationNumerator"),
        when(col("communityId").isNull || k === lit(0L), lit(null).cast("long"))
          .otherwise(k * k)
          .as("participationDenominator"),
        when(col("communityId").isNull || k === lit(0L), lit(null).cast("double"))
          .otherwise((k * k - col("sumSquares")).cast("double") / (k * k).cast("double"))
          .as("participation")
      )
  }

  // -----------------------------------------------------------------------------------------------
  // Label-independent partition comparison, per window, from the contingency table: two
  // partitions of the same node set are identical iff the number of non-empty (x, y) cells equals
  // both community counts. Nodes present in only one partition are counted separately.

  def comparePartitions(
      x: DataFrame,
      xName: String,
      y: DataFrame,
      yName: String
  ): DataFrame = {
    val xs = x.select(col("window"), col("researcherId"), col("communityId").as("cx"))
    val ys = y.select(col("window"), col("researcherId"), col("communityId").as("cy"))
    val joined = xs.join(ys, Seq("window", "researcherId"), "full_outer")
    joined
      .groupBy("window")
      .agg(
        sum(when(col("cx").isNotNull && col("cy").isNotNull, lit(1L)).otherwise(lit(0L)))
          .as("commonNodes"),
        sum(when(col("cy").isNull, lit(1L)).otherwise(lit(0L))).as("onlyInX"),
        sum(when(col("cx").isNull, lit(1L)).otherwise(lit(0L))).as("onlyInY"),
        countDistinct(col("cx")).as("xCommunities"),
        countDistinct(col("cy")).as("yCommunities"),
        countDistinct(col("cx"), col("cy")).as("jointCells")
      )
      .select(
        col("window"),
        lit(xName).as("partitionX"),
        lit(yName).as("partitionY"),
        col("commonNodes"),
        col("onlyInX"),
        col("onlyInY"),
        col("xCommunities"),
        col("yCommunities"),
        col("jointCells"),
        (col("onlyInX") === lit(0L) && col("onlyInY") === lit(0L) &&
          col("jointCells") === col("xCommunities") && col("jointCells") === col("yCommunities"))
          .as("identical")
      )
  }
}
