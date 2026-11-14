package scholarchain.spark.collab

import org.apache.spark.sql.functions.{col, lit, udf}
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.collab.CollabTestSupport._
import scholarchain.spark.collab.KnownGraph.letter

/** Feature tests for every fail-closed or report path (record 15, B3), on the SYNTHETIC core
  * fixture w1-w6. Each limit is set through the public configuration.
  */
class FailClosedSpec extends AnyFunSuite with LocalSparkSuite {

  private lazy val dir = freshDir("failclosed")

  private def config(runId: String, name: String): CollabConfig =
    KnownGraph.config(runId, dir.resolve(name).toString)

  private def build(cfg: CollabConfig): Either[CollabRefusal, CollabResult] =
    CollabGraph.build(
      spark,
      KnownGraph.inputOf(spark, KnownGraph.Core),
      KnownGraph.mappingOf(KnownGraph.Core),
      cfg
    )

  test("components: ITERATION_LIMIT when maxComponentIterations is below the diameter") {
    // In 2020-2021 the component {A..F} needs more than one min-label round (A-C-D-F).
    val r = build(
      config("run-00000000000000000000000000060690", "cp-comp").copy(maxComponentIterations = 1)
    )
    assertResult(Left(CollabRefusal.IterationLimit))(r.left.map(_.code))
    assert(r.left.get.detail.contains("connected components"))
  }

  test("coreness: ITERATION_LIMIT when maxCorenessRounds stops the peeling early") {
    // Peeling needs k = 0 (G), then k = 1 idle, then k = 2: more than one round.
    val r =
      build(config("run-00000000000000000000000000060691", "cp-core").copy(maxCorenessRounds = 1))
    assertResult(Left(CollabRefusal.IterationLimit))(r.left.map(_.code))
    assert(r.left.get.detail.contains("coreness"))
  }

  test("paths: ITERATION_LIMIT when the walk back is limited below the hop count") {
    // A -> F in 2020-2021 has 3 hops, so a 2-step walk cannot reach A.
    val r = build(
      config("run-00000000000000000000000000060692", "cp-walk").copy(maxPathWalkSteps = Some(2))
    )
    assertResult(Left(CollabRefusal.IterationLimit))(r.left.map(_.code))
    assert(r.left.get.detail.contains("path reconstruction"))
  }

  test("config: duplicate path queries and a negative walk limit are refused (INVALID_CONFIG)") {
    val base = config("run-00000000000000000000000000060693", "cp-dup")
    val dup = base.copy(pathQueries = base.pathQueries :+ base.pathQueries.head)
    assertResult(Left(CollabRefusal.InvalidConfig))(build(dup).left.map(_.code))
    assertResult(Left(CollabRefusal.InvalidConfig))(
      build(base.copy(maxPathWalkSteps = Some(-1))).left.map(_.code)
    )
  }

  // One full build with maxPathDepth 1 and one label propagation update.
  private lazy val limited: CollabResult = ok(
    build(
      config("run-00000000000000000000000000060694", "cp-limited")
        .copy(maxPathDepth = 1, lpa = LpaParams(0L, 1))
    )
  )

  test("paths: BEYOND_MAX_DEPTH for A -> F in 2020-2021 with maxPathDepth 1; A -> C still found") {
    assert(limited.invariantsPassed, limited.invariants.filterNot(_.passed).mkString("\n"))
    val p = rowsIn(limited.table("paths"), "2020-2021").map { r =>
      (letter(r.getAs[String]("sourceId")), letter(r.getAs[String]("targetId"))) ->
        (r.getAs[String]("status"), optLong(r, "hops"))
    }.toMap
    assertResult(("BEYOND_MAX_DEPTH", None))(p(("A", "F")))
    assertResult(("REACHABLE", Some(1L)))(p(("A", "C")))
    assertResult(("UNREACHABLE", None))(p(("A", "G")))
  }

  test("communities: label propagation stopped at maxIterations reports converged = false") {
    // Seed 0 needs 4 updates on this fixture (KnownGraphSpec), so 1 update cannot converge.
    assertResult(Some("false"))(limited.algorithms.toMap.get("communities.converged"))
    assertResult(Some("1"))(limited.algorithms.toMap.get("communities.updates"))
    val c = limited.table("communities")
    assertResult(0L)(c.filter(col("converged") =!= lit(false) || col("updates") =!= lit(1)).count())
    // The partition is still complete: every node has exactly one community.
    assert(limited.invariants.exists(_.name == "communities: every node exactly once"))
  }

  test("manifest: INVARIANT_FAILED status and CLI exit code 1") {
    val failing = new CollabResult(
      limited.config,
      limited.input,
      limited.mapping,
      limited.evidenceClass,
      limited.tables,
      limited.counts,
      limited.invariants :+ InvariantResult("forced failure (FailClosedSpec)", 0L, 1L),
      limited.algorithms,
      limited.shuffleEvidence,
      limited.inputPartitions,
      Vector.empty
    )
    val written = ok(
      CollabOutputs.write(spark, failing, hadoopPath(dir.resolve("out-invariant")), Vector.empty)
    )
    assertResult("INVARIANT_FAILED")(written.status)
    assertResult(1)(CollabGraphJob.Done(written).exitCode)
    val text = new String(
      java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(written.manifestPath.toUri)),
      "UTF-8"
    )
    assert(text.contains("\"status\":\"INVARIANT_FAILED\""))
    assert(text.contains("forced failure (FailClosedSpec)"))
  }

  test("manifest: READBACK_FAILED status and CLI exit code 1 when a table does not read back") {
    // A table whose rows change on every evaluation cannot equal what was written.
    val tick = udf(() => System.nanoTime()).asNondeterministic()
    val unstable = OutputTable(
      "probe-unstable",
      spark.range(4).select(col("id"), tick().as("t")),
      windowed = false,
      Seq("id")
    )
    val drifting = new CollabResult(
      limited.config,
      limited.input,
      limited.mapping,
      limited.evidenceClass,
      limited.tables :+ unstable,
      limited.counts,
      limited.invariants,
      limited.algorithms,
      limited.shuffleEvidence,
      limited.inputPartitions,
      Vector.empty
    )
    val written = ok(
      CollabOutputs.write(spark, drifting, hadoopPath(dir.resolve("out-readback")), Vector.empty)
    )
    assertResult("READBACK_FAILED")(written.status)
    assert(!written.readbackPassed)
    assertResult(1)(CollabGraphJob.Done(written).exitCode)
  }

}
