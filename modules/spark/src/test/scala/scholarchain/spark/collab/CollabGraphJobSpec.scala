package scholarchain.spark.collab

import org.apache.spark.sql.functions.col
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.GraphExportReaderSpec
import scholarchain.spark.collab.CollabGraphJob.{Done, Refused, Usage}
import scholarchain.spark.collab.CollabTestSupport._

/** The CLI: argument parsing, the production resolver's fail-closed answers (missing arguments,
  * reader refusals; its G1 wiring is in `ResolutionMappingSourceSpec`), and an end-to-end run of
  * the test runner's sources through the same `run`.
  */
class CollabGraphJobSpec extends AnyFunSuite with LocalSparkSuite {

  private lazy val dir = freshDir("cli")
  private val s2 = GraphExportReaderSpec.fixtureRoot(GraphExportReaderSpec.S2).toString

  test("argument parsing rejects unknown, repeated and valueless flags") {
    assert(CollabGraphJob.parseArgs(Array("--nope", "x")).isLeft)
    assert(CollabGraphJob.parseArgs(Array("--out", "a", "--out", "b")).isLeft)
    assert(CollabGraphJob.parseArgs(Array("--out")).isLeft)
    assert(CollabGraphJob.parseArgs(Array("stray")).isLeft)
    assertResult(Right(Map("out" -> "a", "windows" -> "2020-2021")))(
      CollabGraphJob.parseArgs(Array("--out", "a", "--windows", "2020-2021"))
    )
  }

  test("F4: the limit flags and the bare authorization flag reach the configuration") {
    val base = Array("--windows", "2020-2021", "--checkpoint-dir", "cp")
    val defaults =
      ok(CollabGraphJob.parseArgs(base).flatMap(a => CollabGraphJob.configOf(spark, a)))
    assertResult(CollabConfig.DefaultMaxComponentIterations)(defaults.maxComponentIterations)
    assertResult(CollabConfig.DefaultMaxCorenessRounds)(defaults.maxCorenessRounds)
    assertResult(None)(defaults.maxPathWalkSteps)
    assert(!defaults.authorizeFixtureRuleOnRealInput)
    val set = ok(
      CollabGraphJob
        .parseArgs(
          base ++ Array(
            "--max-component-iterations",
            "7",
            "--max-coreness-rounds",
            "9",
            "--max-path-walk-steps",
            "4",
            "--authorize-fixture-rule-on-real-input",
            "--max-path-depth",
            "6"
          )
        )
        .flatMap(a => CollabGraphJob.configOf(spark, a))
    )
    assertResult((7, 9, Some(4), true, 6))(
      (
        set.maxComponentIterations,
        set.maxCorenessRounds,
        set.maxPathWalkSteps,
        set.authorizeFixtureRuleOnRealInput,
        set.maxPathDepth
      )
    )
    assert(
      CollabGraphJob
        .parseArgs(base ++ Array("--max-coreness-rounds", "x"))
        .flatMap(a => CollabGraphJob.configOf(spark, a))
        .isLeft
    )
    assert(
      CollabGraphJob
        .parseArgs(
          base ++ Array(
            "--authorize-fixture-rule-on-real-input",
            "--authorize-fixture-rule-on-real-input"
          )
        )
        .isLeft
    )
  }

  private def production(extra: String*): CollabGraphJob.Outcome =
    CollabGraphJob.run(
      spark,
      Array(
        "--export",
        s2,
        "--windows",
        "2020-2020,2021-2021,2020-2021",
        "--checkpoint-dir",
        dir.resolve("cp").toString,
        "--out",
        dir.resolve("prod-out").toString
      ) ++ extra,
      CollabGraphJob.ExportSource,
      CollabGraphJob.ProductionResolver,
      Vector.empty
    )

  test(
    "production CLI: resolution mapping needs its three arguments; a reader refusal is typed"
  ) {
    production("--mapping-kind", "resolution") match {
      case r @ Refused(refusal) =>
        assertResult(3)(r.exitCode)
        assertResult(CollabRefusal.MappingSourceUnavailable)(refusal.code)
        assert(
          refusal.detail.contains("--resolution-run, --resolution-run-id, --resolution-snapshot")
        )
        assert(refusal.detail.contains(GraphExportReaderSpec.S2.upstreamRunId))
        info(refusal.detail)
      case other => fail(other.toString)
    }
    production(
      "--mapping-kind",
      "resolution",
      "--resolution-run",
      "/nonexistent/j11-run",
      "--resolution-run-id",
      "run-00000000000000000000000000000000",
      "--resolution-snapshot",
      "2026-10-03"
    ) match {
      case r @ Refused(refusal) =>
        // G1: the production resolver now opens ResolutionMappingSource; the reader refuses.
        assertResult(3)(r.exitCode)
        assertResult(CollabRefusal.MappingSourceRefused)(refusal.code)
        assert(refusal.detail.startsWith("RUN_DIRECTORY_NOT_OPENED: "), refusal.detail)
      case other => fail(other.toString)
    }
    assert(!java.nio.file.Files.exists(dir.resolve("prod-out")))
  }

  test("production CLI: fixture mappings are test-only; usage errors exit 2") {
    production("--mapping-kind", "fixture") match {
      case u @ Usage(p) =>
        assertResult(2)(u.exitCode)
        assert(p.contains("test-only"))
      case other => fail(other.toString)
    }
    CollabGraphJob.run(
      spark,
      Array("--out", "x"),
      CollabGraphJob.ExportSource,
      CollabGraphJob.ProductionResolver,
      Vector.empty
    ) match {
      case Usage(p) => assert(p.contains("--windows"))
      case other    => fail(other.toString)
    }
    CollabGraphJob.run(
      spark,
      Array(
        "--windows",
        "2021-2020",
        "--checkpoint-dir",
        "cp",
        "--out",
        "x",
        "--export",
        s2,
        "--mapping-kind",
        "resolution"
      ),
      CollabGraphJob.ExportSource,
      CollabGraphJob.ProductionResolver,
      Vector.empty
    ) match {
      case Refused(r) => assertResult(CollabRefusal.MappingSourceUnavailable)(r.code)
      case other      => fail(other.toString)
    }
  }

  test(
    "local runner sources through CollabGraphJob.run: known graph with path and partition files"
  ) {
    val out = dir.resolve("known-out")
    val outcome = CollabGraphJob.run(
      spark,
      Array(
        "--synthetic-known-graph",
        "w7",
        "--windows",
        "2020-2020,2021-2021,2020-2021",
        "--compare",
        "2020-2020>2021-2021",
        "--path-pairs-file",
        resourcePath("collab/known-graph-path-pairs.tsv").toString,
        "--supplied-partition-file",
        resourcePath("collab/known-graph-supplied-partition.tsv").toString,
        "--supplied-partition-label",
        "reference-ABC-DEF-G",
        "--graph-run-id",
        "run-00000000000000000000000000060670",
        "--checkpoint-dir",
        dir.resolve("cp-known").toString,
        "--out",
        out.toString
      ),
      CollabGraphLocalRun.LocalInput,
      CollabGraphLocalRun.LocalResolver,
      Vector("runner" -> "CollabGraphJobSpec")
    )
    outcome match {
      case d @ Done(w) =>
        assertResult(0)(d.exitCode)
        assertResult("COMPLETE")(w.status)
        val bridges = spark.read.parquet(
          CollabOutputs.tablePath(w.runDir, "bridge-metrics").toString + "/window=2020-2021"
        )
        val c = rows(
          bridges.filter(
            col("partitionKind") === "SUPPLIED" &&
              col("researcherId") === KnownGraph.ResearcherOf("C")
          )
        )
        assertResult(Vector((4L, 9L)))(
          c.map(r => (long(r, "participationNumerator"), long(r, "participationDenominator")))
        )
      case other => fail(other.toString)
    }
  }
}
