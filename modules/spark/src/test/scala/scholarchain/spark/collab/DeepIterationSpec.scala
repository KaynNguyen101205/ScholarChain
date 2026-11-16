package scholarchain.spark.collab

import scala.collection.mutable

import org.apache.spark.sql.{DataFrame, Row}
import org.apache.spark.sql.execution.LogicalRDD
import org.apache.spark.sql.functions._
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.collab.CollabModel._
import scholarchain.spark.collab.CollabTestSupport._
import scholarchain.spark.collab.DeepIterationSpec.E

/** SP-G4-3 regression (SYNTHETIC graphs only): deep iterations must not accumulate plan-size
  * statistics.
  *
  * Defect (SP-G4-2 attempt 1, real B2): `Dataset.checkpoint` and `localCheckpoint` copy the size
  * estimate of the plan they cut into the new leaf. Without row counts, Spark 3.5 estimates a join
  * whose sides have no distinct keys as the product of their sizes. Each coreness round computes
  * `current LEFT JOIN peel`, where `peel` is a filtered projection of `current` with no distinct
  * keys, so the carried estimate is squared every round. After about 26 rounds it passes the
  * BigInteger range (2^31 bits) and the next checkpoint throws `ArithmeticException: BigInteger
  * would overflow supported range`.
  *
  * The other users of `IterationState`, as observed on the unfixed code (SP-G4-3):
  *   - label propagation joins `labels` with `votes JOIN labels` (no distinct keys on the join
  *     keys), so its estimate also compounds; unfixed, the chain below exhausted the heap inside
  *     the size estimation;
  *   - components joins `labels` with an aggregate keyed by (window, id); Spark 3.5 then estimates
  *     the join as `labels` alone, so the estimate does not compound and the unfixed code passed;
  *   - paths grow the estimate linearly (a join with the fixed adjacency, an anti join, a union),
  *     not by squaring.
  * Components and paths are covered here as deep runs of the reset frames, not as reproductions.
  *
  * The graphs need more iterations than the defect allows: a 64-node path plus an 8-clique for
  * coreness (40 rounds), a 40-node path for components (40 iterations), a weighted chain for label
  * propagation (50 updates at the production default), and a 33-node path for paths (32 BFS layers
  * and 32 walk steps). Expected values come from textbook facts (a path has coreness 1, an n-clique
  * n - 1, a path is one component whose smallest ID wins) and from an in-test replay of the
  * documented peeling and min-label rules.
  */
class DeepIterationSpec extends AnyFunSuite with LocalSparkSuite {

  private lazy val dir = freshDir("deep")

  override def beforeAll(): Unit = {
    super.beforeAll()
    // As CollabGraph.prepareSession: no broadcast, no runtime bloom filter.
    spark.conf.set("spark.sql.adaptive.autoBroadcastJoinThreshold", "-1")
    spark.conf.set("spark.sql.optimizer.runtime.bloomFilter.enabled", "false")
    spark.sparkContext.setCheckpointDir(dir.resolve("cp").toString)
  }

  private def ids(prefix: String, n: Int): Vector[String] =
    (0 until n).map(i => f"$prefix%s$i%03d").toVector

  private def path(window: String, prefix: String, n: Int, weight: Int => Long = _ => 1L) = {
    val v = ids(prefix, n)
    (0 until n - 1).map(i => E(window, v(i), v(i + 1), weight(i))).toVector
  }

  private def clique(window: String, prefix: String, n: Int): Vector[E] = {
    val v = ids(prefix, n)
    (for (i <- 0 until n; j <- i + 1 until n) yield E(window, v(i), v(j), 1L)).toVector
  }

  private def edgeId(e: E): String = "edge:" + e.window + ":" + e.a + ":" + e.b

  /** As CollabGraph's `persist`: an eager reliable checkpoint of the input, which keeps the input
    * plan's size estimate.
    */
  private def nodesOf(edges: Vector[E]): DataFrame = {
    val s = spark
    import s.implicits._
    edges
      .flatMap(e => Vector(e.window -> e.a, e.window -> e.b))
      .distinct
      .sorted
      .toDF("window", "researcherId")
      .checkpoint(eager = true)
  }

  private def adjacencyOf(edges: Vector[E]): DataFrame = {
    val s = spark
    import s.implicits._
    edges
      .flatMap(e =>
        Vector(
          (e.window, e.a, e.b, e.weight, edgeId(e)),
          (e.window, e.b, e.a, e.weight, edgeId(e))
        )
      )
      .toDF("window", "src", "dst", "weight", "edgeId")
      .checkpoint(eager = true)
  }

  private def neighbours(edges: Vector[E]): Map[(String, String), Set[String]] =
    edges
      .flatMap(e => Vector((e.window, e.a) -> e.b, (e.window, e.b) -> e.a))
      .groupBy(_._1)
      .map { case (k, vs) => k -> vs.map(_._2).toSet }

  /** Replay of the documented batch peeling rule (one shared k; a round that peels nothing raises
    * k): the rounds it needs and the coreness it assigns.
    */
  private def peelReference(edges: Vector[E]): (Map[(String, String), Int], Int) = {
    val adj = neighbours(edges)
    val core = mutable.Map.empty[(String, String), Int]
    var k = 0
    var rounds = 0
    while (core.size < adj.size) {
      rounds += 1
      val rem = adj.keySet -- core.keySet
      val peel = rem.filter { case key @ (w, _) =>
        adj(key).count(n => rem.contains(w -> n)) <= k
      }
      peel.foreach(p => core(p) = k)
      if (peel.isEmpty) k += 1
    }
    (core.toMap, rounds)
  }

  /** Replay of synchronous min-label propagation: iterations including the confirming one. */
  private def componentsReference(edges: Vector[E]): (Map[(String, String), String], Int) = {
    val adj = neighbours(edges)
    var labels = adj.keys.map(k => k -> k._2).toMap
    var iterations = 0
    var changed = true
    while (changed) {
      iterations += 1
      val next = labels.map { case (key @ (w, _), l) =>
        key -> (adj(key).map(n => labels(w -> n)) + l).min
      }
      changed = next != labels
      labels = next
    }
    (labels, iterations)
  }

  private def byKey(df: DataFrame): Map[(String, String), Row] =
    rows(df).map(r => (r.getAs[String]("window"), r.getAs[String]("researcherId")) -> r).toMap

  // ---------------------------------------------------------------------------------------------
  // IterationState itself

  test("IterationState returns the checkpointed rows with no inherited size estimate") {
    val s = spark
    import s.implicits._
    val base = (1 to 50).map(i => ("w", "n" + i, i.toLong)).toDF("window", "id", "v")
    // A hash-partitioned input, so the kept output partitioning is observable.
    val df = base.repartition(3, col("window"), col("id"))
    val state = new IterationState(3)
    val defaultSize = BigInt(spark.sessionState.conf.defaultSizeInBytes)
    for (iteration <- Seq(1, 2, 3)) {
      val out = state(df, iteration)
      val plain = df.localCheckpoint(eager = true)
      val (leaf, plainLeaf) = (out.queryExecution.logical, plain.queryExecution.logical) match {
        case (a: LogicalRDD, b: LogicalRDD) => (a, b)
        case other                          => fail("expected LogicalRDD leaves, got " + other)
      }
      assertResult(defaultSize, "no estimate carried over")(leaf.stats.sizeInBytes)
      assertResult(None)(leaf.stats.rowCount)
      // The lineage stays cut: the leaf RDD is a checkpoint, reliable on every interval-th
      // iteration (a checkpoint file) and local otherwise.
      assert(leaf.rdd.isCheckpointed)
      assertResult(iteration % 3 == 0, "reliable on the interval")(
        leaf.rdd.getCheckpointFile.isDefined
      )
      assertResult(plainLeaf.outputPartitioning)(leaf.outputPartitioning)
      assertResult(plainLeaf.outputOrdering)(leaf.outputOrdering)
      assertResult(plainLeaf.constraints)(leaf.constraints)
      assertResult(df.schema)(out.schema)
      assert(sameRows(df, out))
    }
  }

  test("40 self-join iterations keep the estimate bounded and the values exact") {
    val s = spark
    import s.implicits._
    var cur: DataFrame =
      (1 to 30).map(i => ("w", f"n$i%02d", i.toLong)).toDF("window", "id", "v")
    val state = new IterationState(5)
    val defaultBits = BigInt(spark.sessionState.conf.defaultSizeInBytes).bitLength
    for (iteration <- 1 to 40) {
      // `cur` LEFT JOIN a filtered projection of `cur`, the shape of `current LEFT JOIN peel` in
      // every coreness round. Neither side has distinct keys (an aggregate would have them, and
      // Spark 3.5 then estimates the join as the other side alone), so the estimate is the product.
      val derived =
        cur.filter(col("v") > lit(0L)).select(col("window"), col("id"), col("v").as("m"))
      val next = cur
        .join(derived, Seq("window", "id"), "left")
        .select(col("window"), col("id"), (col("m") + lit(1L)).as("v"))
      cur = state(next, iteration)
      val bits = cur.queryExecution.optimizedPlan.stats.sizeInBytes.bitLength
      assert(bits <= defaultBits, "iteration " + iteration + ": estimate has " + bits + " bits")
    }
    val got = rows(cur).map(r => r.getAs[String]("id") -> r.getAs[Long]("v")).toMap
    assertResult((1 to 30).map(i => f"n$i%02d" -> (i + 40).toLong).toMap)(got)
  }

  // ---------------------------------------------------------------------------------------------
  // The iterative algorithms, past the depth the defect allowed

  test("coreness: 40 peeling rounds (64-node path + 8-clique) finish with exact coreness") {
    val edges = path("deep-a", "p", 64) ++ clique("deep-b", "c", 8)
    val (expected, expectedRounds) = peelReference(edges)
    assertResult(40)(expectedRounds)
    ids("p", 64).foreach(p => assertResult(1)(expected("deep-a" -> p)))
    ids("c", 8).foreach(c => assertResult(7)(expected("deep-b" -> c)))
    val result = ok(
      GraphAlgorithms.coreness(nodesOf(edges), adjacencyOf(edges), 1000, new IterationState(5))
    )
    assertResult(expectedRounds)(result.iterations)
    assert(result.converged)
    val got = byKey(result.frame)
    assertResult(expected.keySet)(got.keySet)
    expected.foreach { case (k, c) => assertResult(c, k.toString)(got(k).getAs[Int]("coreness")) }
  }

  test("components: 40 min-label iterations (40-node path) converge to the smallest ID") {
    val edges = path("deep-a", "q", 40) ++ path("deep-b", "r", 3)
    val (expected, expectedIterations) = componentsReference(edges)
    assertResult(40)(expectedIterations)
    val result = ok(
      GraphAlgorithms.components(nodesOf(edges), adjacencyOf(edges), 100, new IterationState(5))
    )
    assertResult(expectedIterations)(result.iterations)
    val got = byKey(result.frame)
    assertResult(expected.keySet)(got.keySet)
    expected.foreach { case (k, c) =>
      assertResult(c, k.toString)(got(k).getAs[String]("componentId"))
    }
    assertResult(Set("q000", "r000"))(got.values.map(_.getAs[String]("componentId")).toSet)
  }

  test("label propagation: a deep weighted chain runs past the defect's depth, reproducibly") {
    // Weight i + 1 on edge (i, i + 1): every interior node prefers its right neighbour, so labels
    // travel one hop at a time and the run needs many iterations.
    val edges = path("deep-a", "l", 24, i => (i + 1).toLong)
    val nodes = nodesOf(edges)
    val adjacency = adjacencyOf(edges)
    def run(): GraphAlgorithms.IterationResult =
      GraphAlgorithms.labelPropagation(nodes, adjacency, LpaParams(0L, 50), new IterationState(5))
    val first = run()
    val second = run()
    info("updates " + first.iterations + ", converged " + first.converged)
    // Unfixed, the compounding estimate exhausted the heap before this run finished.
    assert(first.iterations >= 12, "the chain must exercise the deep path")
    assertResult((first.iterations, first.converged))((second.iterations, second.converged))
    assert(sameRows(first.frame, second.frame))
    val got = rows(first.frame)
    assertResult(ids("l", 24).toSet)(got.map(_.getAs[String]("researcherId")).toSet)
    got.groupBy(_.getAs[String]("rawLabel")).values.foreach { members =>
      val min = members.map(_.getAs[String]("researcherId")).min
      members.foreach(m => assertResult(min)(m.getAs[String]("communityId")))
    }
    // On this chain a stable state is a single label, so convergence means one community.
    if (first.converged) assertResult(1)(got.map(_.getAs[String]("communityId")).distinct.size)
  }

  test("paths: 32 BFS layers and 32 walk steps on a 33-node path reconstruct the exact path") {
    val s = spark
    import s.implicits._
    val edges = path("deep-a", "s", 33)
    val v = ids("s", 33)
    val nodes = nodesOf(edges)
    val components = nodes.select(col("window"), col("researcherId"), lit("s000").as("componentId"))
    val edgeFrame = edges
      .map(e => (e.window, e.a, e.b, edgeId(e), e.weight, Seq("work:" + e.a)))
      .toDF("window", "researcherA", "researcherB", "edgeId", "weight", "supportingWorkIds")
    val queries =
      Seq(("deep-a", v.head, v.last), ("deep-a", v.last, v.head), ("deep-a", v(5), v(5)))
        .toDF("window", "sourceId", "targetId")
    val result = ok(
      GraphAlgorithms.shortestPaths(
        spark,
        queries,
        nodes,
        components,
        adjacencyOf(edges),
        edgeFrame,
        maxDepth = 50,
        state = new IterationState(5)
      )
    )
    val got = rows(result.paths)
      .map(r =>
        (r.getAs[String]("sourceId"), r.getAs[String]("targetId")) ->
          (r.getAs[String]("status"), r.getAs[Int]("hops"), r.getAs[Seq[String]]("path").toVector)
      )
      .toMap
    assertResult((Reachable, 32, v))(got(v.head -> v.last))
    assertResult((Reachable, 32, v.reverse))(got(v.last -> v.head))
    assertResult((Reachable, 0, Vector(v(5))))(got(v(5) -> v(5)))
    assertResult(32)(result.walkSteps)
    assertResult(64L)(result.hops.count())
    assertResult(0L)(result.hops.filter(col("edgeId").isNull).count())
  }
}

object DeepIterationSpec {

  /** An undirected edge of one window. */
  final case class E(window: String, a: String, b: String, weight: Long)
}
