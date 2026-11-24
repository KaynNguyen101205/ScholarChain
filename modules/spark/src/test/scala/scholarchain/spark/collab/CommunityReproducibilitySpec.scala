package scholarchain.spark.collab

import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.functions.col
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.collab.CollabTestSupport._
import scholarchain.spark.collab.KnownGraph.letter

/** Repartitioned input gives equivalent results, and label propagation is reproducible for a seed
  * (SYNTHETIC core fixture). Partitions are compared without label IDs. A different seed is run and
  * its outcome reported, never asserted to a hardcoded community set.
  */
class CommunityReproducibilitySpec extends AnyFunSuite with LocalSparkSuite {

  private lazy val dir = freshDir("repro")

  private def build(runId: String, cp: String, partitions: Int, seed: Long): CollabResult =
    ok(
      CollabGraph.build(
        spark,
        KnownGraph.inputOf(spark, KnownGraph.Core, partitions),
        KnownGraph.mappingOf(KnownGraph.Core, partitions),
        KnownGraph.config(runId, dir.resolve(cp).toString, lpa = LpaParams(seed, 50))
      )
    )

  private lazy val base = build("run-00000000000000000000000000060640", "cp-base", 2, 0L)

  private lazy val repartitioned: CollabResult = {
    val previous = spark.conf.get("spark.sql.shuffle.partitions")
    spark.conf.set("spark.sql.shuffle.partitions", "7")
    try {
      val r = build("run-00000000000000000000000000060640", "cp-repart", 5, 0L)
      // Materialize every table under the changed setting before it is restored.
      r.tables.foreach(t => t.frame.count())
      r
    } finally spark.conf.set("spark.sql.shuffle.partitions", previous)
  }

  /** Label propagation alone with seed 1, on the base run's own nodes and adjacency. */
  private lazy val otherSeed: GraphAlgorithms.IterationResult = {
    val nodes = base.table("researcher-metrics").select("window", "researcherId")
    val edges = base.table("coauthor-edges")
    val adjacency = edges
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
    GraphAlgorithms.labelPropagation(nodes, adjacency, LpaParams(1L, 50), new IterationState(3))
  }

  private def canonical(r: CollabResult, t: String): DataFrame = r.table(t).drop("graphRunId")

  test("repartitioned input (5 input partitions, 7 shuffle partitions) gives identical outputs") {
    assert(
      repartitioned.invariantsPassed,
      repartitioned.invariants.filterNot(_.passed).mkString("\n")
    )
    repartitioned.tables.map(_.name).foreach { t =>
      assert(
        sameRows(canonical(base, t), canonical(repartitioned, t)),
        t + " differs after repartition"
      )
    }
    assertResult(base.counts)(repartitioned.counts)
  }

  test("same seed: label propagation is reproducible (label-independent comparison)") {
    val cmp = GraphAlgorithms.comparePartitions(
      base.table("communities"),
      "base",
      repartitioned.table("communities"),
      "repartitioned"
    )
    rows(cmp).foreach(r => assert(r.getAs[Boolean]("identical"), r.toString))
    assertResult(
      base.algorithms.filter(_._1.startsWith("communities")).toMap
    )(repartitioned.algorithms.filter(_._1.startsWith("communities")).toMap)
  }

  test("seed 1: outcome reported and structure validated; no hardcoded communities") {
    info(
      "seed 0: " + base.algorithms
        .filter(a => a._1 == "communities.updates" || a._1 == "communities.converged")
        .mkString(", ")
    )
    info("seed 1: updates " + otherSeed.iterations + ", converged " + otherSeed.converged)
    val seed1 = otherSeed.frame
    // Coverage: every node of every window has exactly one community.
    val nodes = base.table("researcher-metrics").select("window", "researcherId")
    assertResult(0L)(nodes.exceptAll(seed1.select("window", "researcherId")).count())
    assertResult(0L)(seed1.select("window", "researcherId").exceptAll(nodes).count())
    val cmp =
      rows(GraphAlgorithms.comparePartitions(base.table("communities"), "seed0", seed1, "seed1"))
    cmp.foreach { r =>
      info(
        r.getAs[String]("window") + ": seed 0 and seed 1 partitions identical = " + r
          .getAs[Boolean]("identical")
      )
    }
    for (w <- KnownGraph.Windows.map(_.id)) {
      val groups = rowsIn(seed1, w)
        .groupBy(r => letter(r.getAs[String]("communityId")))
        .map { case (c, rs) => c -> rs.map(r => letter(r.getAs[String]("researcherId"))).sorted }
      groups.foreach { case (c, m) => assertResult(m.min, "communityId = smallest member")(c) }
      info(
        w + " seed 1 communities: " + groups.values
          .map(_.mkString("{", ",", "}"))
          .toVector
          .sorted
          .mkString(" ")
      )
    }
  }

  test("the communities output carries method, seed, updates and convergence on every row") {
    val c = base.table("communities")
    assertResult(0L)(c.filter(col("method") =!= "weighted-lpa-v0" || col("seed") =!= 0L).count())
    assertResult(1L)(c.select("updates", "converged").distinct().count())
  }
}
