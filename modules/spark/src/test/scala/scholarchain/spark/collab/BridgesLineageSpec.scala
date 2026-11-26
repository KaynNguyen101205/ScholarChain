package scholarchain.spark.collab

import org.apache.spark.sql.functions._
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.collab.CollabTestSupport._

/** Feature tests of `GraphAlgorithms.bridges` and `GraphAlgorithms.fresh` on frames that share one
  * lineage. Build variant `sparkAnalytics`, Scala 2.12, `core212` only. SYNTHETIC fixture.
  *
  * Background: on EMR 7.14.0 the job failed with INTERNAL_ERROR "conflicting references in Join"
  * because `nodes`, `adjacency` and the partition derive from checkpointed frames that share
  * attribute ids. Local Spark accepts that shape, so these tests pin the RESULT (a hand-computed
  * known graph) and the lineage property that the repair relies on, not the failure itself.
  *
  * Graph, one window "w": path a-b-c plus d (isolated node). Partition: a,b in X; c in Y; d
  * unassigned. Unweighted edges carry weight 1. Hand calculation:
  *   - a: neighbours {b}: k=1, ks(X)=1, cross 0, external 0, participation (1-1)/1 = 0.
  *   - b: neighbours {a (X), c (Y)}: k=2, cross degree 1, external communities 1, numerator = k^2 -
  *     sum ks^2 = 4 - 2 = 2, denominator 4.
  *   - c: neighbours {b (X)}: k=1, cross degree 1, external 1, numerator 1 - 1 = 0.
  *   - d: ISOLATE and UNASSIGNED: status UNASSIGNED (partition missing wins), degree 0.
  */
class BridgesLineageSpec extends AnyFunSuite with LocalSparkSuite {

  private def frames() = {
    val s = spark
    import s.implicits._
    // One parent frame; nodes, adjacency and partition are all derived from it (shared ids).
    val parent = Seq(
      ("w", "a", "b", 1L),
      ("w", "b", "a", 1L),
      ("w", "b", "c", 1L),
      ("w", "c", "b", 1L)
    ).toDF("window", "src", "dst", "weight")
    val nodes = parent
      .select(col("window"), col("src").as("researcherId"))
      .distinct()
      .union(Seq(("w", "d")).toDF("window", "researcherId"))
    val partition = parent
      .select(col("window"), col("src").as("researcherId"))
      .distinct()
      .withColumn("communityId", when(col("researcherId") === "c", "Y").otherwise("X"))
    (nodes, parent, partition)
  }

  private def expected(df: org.apache.spark.sql.DataFrame): Map[String, Vector[Any]] =
    rows(df.orderBy("researcherId")).map { r =>
      r.getAs[String]("researcherId") -> Vector[Any](
        r.getAs[String]("status"),
        r.getAs[Long]("degree"),
        optLong(r, "crossCommunityDegree"),
        optLong(r, "externalCommunities"),
        optLong(r, "participationNumerator"),
        optLong(r, "participationDenominator")
      )
    }.toMap

  test("bridges on frames of one lineage equals the hand-computed known graph") {
    val (nodes, adj, part) = frames()
    val out = GraphAlgorithms.bridges(nodes, adj, part, "SUPPLIED", "test")
    val got = expected(out)
    assert(got("a") === Vector("OK", 1L, Some(0L), Some(0L), Some(0L), Some(1L)))
    assert(got("b") === Vector("OK", 2L, Some(1L), Some(1L), Some(2L), Some(4L)))
    assert(got("c") === Vector("OK", 1L, Some(1L), Some(1L), Some(0L), Some(1L)))
    assert(got("d")(1) === 0L)
    assert(got("d")(2) === None)
    assert(out.count() === 4L)
  }

  test("bridges gives the same rows when the inputs are materialized separately") {
    val (nodes, adj, part) = frames()
    val a = GraphAlgorithms.bridges(nodes, adj, part, "SUPPLIED", "test")
    val b = GraphAlgorithms.bridges(
      GraphAlgorithms.fresh(nodes),
      GraphAlgorithms.fresh(adj),
      GraphAlgorithms.fresh(part),
      "SUPPLIED",
      "test"
    )
    assert(sameRows(a, b))
  }

  test("fresh keeps columns, order and rows but gives every column a new attribute id") {
    val (_, adj, _) = frames()
    val f = GraphAlgorithms.fresh(adj)
    assert(f.columns.toSeq === adj.columns.toSeq)
    assert(sameRows(f, adj))
    val before = adj.queryExecution.analyzed.output.map(_.exprId).toSet
    val after = f.queryExecution.analyzed.output.map(_.exprId).toSet
    assert(before.intersect(after).isEmpty)
  }

  test("a USING self-join with a fresh right side returns the same rows as without it") {
    val (_, adj, _) = frames()
    val plain =
      adj.join(adj.select(col("window"), col("src"), col("weight").as("w2")), Seq("window", "src"))
    val viaFresh = adj.join(
      GraphAlgorithms.fresh(adj.select(col("window"), col("src"), col("weight").as("w2"))),
      Seq("window", "src")
    )
    assert(sameRows(plain, viaFresh))
    assert(viaFresh.count() === 6L) // a:1x1, b:2x2, c:1x1
  }
}
