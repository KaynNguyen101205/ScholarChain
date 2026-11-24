package scholarchain.spark.collab

import java.nio.file.{Files, Paths}

import org.apache.spark.sql.functions.col
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.WireJson
import scholarchain.domain.WireValue._
import scholarchain.spark.GraphExportReaderSpec
import scholarchain.spark.collab.CollabTestSupport._

/** End to end on the tracked S2 J09 export (REAL_RESERIALIZED mention rows) through the unchanged
  * `GraphExportReader.open`, with the SYNTHETIC fixture mapping `collab/s2-fixture-mapping.tsv`.
  * The run is SYNTHETIC_DERIVED: it is NOT real integration, and no researcher identity here is a
  * real one. Expected values are hand calculations from the fixture (one synthetic researcher per
  * mention; ChenHW17 has one UNRESOLVED mention and is excluded):
  *   - 10 works, 25 mentions, 38 J08 pairs; 9 works included, 1 excluded; 22 mentions on included
  *     works, 3 on the excluded one; 22 canonical authorships; 35 researcher pairs.
  *   - 1973-1999: works 1973, 1978, 1981, 1983, 1988: 6 nodes, 1 edge, 5 components (largest 2), 4
  *     singletons.
  *   - 2000-2022: works 2002 (3), 2005 (1), 2007 (5), 2022 (7) included, 2017 excluded: 16 nodes, 3
  *     + 10 + 21 = 34 edges, 4 components (largest 7), 1 singleton; cliques have coreness n - 1.
  *   - 1973-2022: 22 nodes, 35 edges, 9 components, 5 singletons.
  */
class S2EndToEndSpec extends AnyFunSuite with LocalSparkSuite {

  private lazy val dir = freshDir("s2")
  private val root = GraphExportReaderSpec.fixtureRoot(GraphExportReaderSpec.S2)
  private lazy val mapping =
    FixtureMappingSource.fromTsv(resourcePath("collab/s2-fixture-mapping.tsv"))

  private val windows =
    Vector(TimeWindowSpec(1973, 1999), TimeWindowSpec(2000, 2022), TimeWindowSpec(1973, 2022))

  private def rid(hex: String) = "scr1:" + ("0" * 28) + hex

  private lazy val config = CollabConfig(
    graphRunId = "run-00000000000000000000000000060661",
    windows = windows,
    pathQueries = Vector(
      PathQuery(rid("5218"), rid("5212")),
      PathQuery(rid("520b"), rid("5212")),
      PathQuery(rid("5204"), rid("5205")),
      PathQuery(rid("5210"), rid("5211"))
    ),
    suppliedPartition = None,
    comparisons = Vector(WindowComparison(windows(0), windows(1))),
    lpa = CollabConfig.DefaultLpa,
    checkpointDir = dir.resolve("cp").toString,
    checkpointInterval = 3,
    maxComponentIterations = CollabConfig.DefaultMaxComponentIterations,
    maxCorenessRounds = CollabConfig.DefaultMaxCorenessRounds,
    maxPathDepth = CollabConfig.DefaultMaxPathDepth,
    outputPartitions = 2
  )

  private lazy val input = ok(ExportInput.open(spark, hadoopPath(root)))
  private lazy val result = ok(CollabGraph.build(spark, input, mapping, config))

  test("the S2 export opens through the unchanged reader; provenance is the export's") {
    val p = input.provenance
    assertResult(InputProvenance.KindJ09Export)(p.kind)
    assertResult(Some(GraphExportReaderSpec.S2.manifestSha256))(p.manifestSha256)
    assertResult(Some(GraphExportReaderSpec.S2.exportRunId))(p.exportRunId)
    assertResult(GraphExportReaderSpec.S2.upstreamRunId)(p.upstreamRunId)
    assertResult("REAL_RESERIALIZED")(p.evidenceClass)
    assertResult(10L)(input.works.count())
    assertResult(25L)(input.mentions.count())
    assertResult(38L)(input.pairs.get.count())
  }

  test("SYNTHETIC_DERIVED run: invariants pass, including the J08 pair cross-check") {
    assertResult("SYNTHETIC_DERIVED")(result.evidenceClass)
    assert(result.invariantsPassed, result.invariants.filterNot(_.passed).mkString("\n"))
    assert(result.invariants.exists(_.name.startsWith("J08 pairs mapped")))
    assertResult(0L)(result.count("rejected.total"))
  }

  test("B2: every output table carries graphRunId, mapping columns and evidenceClass, non-null") {
    assertResult(Vector.empty[String])(provenanceProblems(result))
    assertResult(0L)(
      result.table("coauthor-edges").filter(col("evidenceClass") =!= "SYNTHETIC_DERIVED").count()
    )
    val note = CollabGraph.evidenceNoteOf(result.input, result.mapping)
    assert(note.contains("REAL_RESERIALIZED") && note.contains("not real integration"), note)
  }

  test("counts: works, mentions, exclusion by FX-COMPLETE-WORK-1, canonical authorships") {
    assertResult(10L)(result.count("works.valid"))
    assertResult(9L)(result.count("works.included"))
    assertResult(1L)(result.count("works.excluded"))
    assertResult(25L)(result.count("mentions.valid"))
    assertResult(22L)(result.count("mentions.onIncludedWorks"))
    assertResult(3L)(result.count("mentions.onExcludedWorks"))
    assertResult(1L)(result.count("mentions.nonAccepted"))
    assertResult(22L)(result.count("canonicalAuthorships"))
    assertResult(0L)(result.count("works.nullYear"))
    val Vector(x) = rows(result.table("work-inclusion").filter(col("status") === "EXCLUDED"))
    assertResult("dblp:conf/igarss/ChenHW17")(x.getAs[String]("workId"))
  }

  test("per window: nodes, edges, weight, components, largest, singletons, coreness") {
    val expected = Map(
      "1973-1999" -> Vector(6L, 1L, 1L, 5L, 2L, 4L, 5L, 5L, 0L),
      "2000-2022" -> Vector(16L, 34L, 34L, 4L, 7L, 1L, 5L, 4L, 1L),
      "1973-2022" -> Vector(22L, 35L, 35L, 9L, 7L, 5L, 10L, 9L, 1L)
    )
    expected.foreach { case (w, e) =>
      val Vector(s) = rowsIn(result.table("window-summary"), w)
      withClue(w + ": ") {
        assertResult(e)(
          Vector(
            "nodes",
            "edges",
            "totalWeight",
            "components",
            "largestComponentSize",
            "singletons",
            "inputWorks",
            "includedWorks",
            "excludedWorks"
          ).map(long(s, _))
        )
        assertResult(1L)(long(s, "largestComponentTieCount"))
      }
    }
    val core = rowsIn(result.table("researcher-metrics"), "2000-2022")
      .map(r => long(r, "componentSize") -> long(r, "coreness"))
      .distinct
      .toMap
    assertResult(Map(1L -> 0L, 3L -> 2L, 5L -> 4L, 7L -> 6L))(core)
  }

  test("paths: reachable, unreachable and missing (an excluded work's researchers are not nodes)") {
    val got = rows(result.table("paths")).map { r =>
      (
        r.getAs[String]("window"),
        r.getAs[String]("sourceId").takeRight(4),
        r.getAs[String]("targetId").takeRight(4)
      ) ->
        (r.getAs[String]("status"), optLong(r, "hops"))
    }.toMap
    assertResult(("REACHABLE", Some(1L)))(got(("2000-2022", "5218", "5212")))
    assertResult(("UNREACHABLE", None))(got(("2000-2022", "520b", "5212")))
    assertResult(("MISSING_RESEARCHER", None))(got(("1973-1999", "520b", "5212")))
    assertResult(("REACHABLE", Some(1L)))(got(("1973-1999", "5204", "5205")))
    assertResult(("MISSING_RESEARCHER", None))(got(("2000-2022", "5204", "5205")))
    windows.foreach(w => assertResult(("MISSING_RESEARCHER", None))(got((w.id, "5210", "5211"))))
  }

  /** The S2 run written once, whichever test asks first. */
  private lazy val writtenRun: CollabOutputs.Written = ok(
    CollabOutputs.write(
      spark,
      result,
      hadoopPath(dir.resolve("out")),
      Vector("runner" -> "S2EndToEndSpec")
    )
  )

  test("outputs and manifest: written, read back, labelled SYNTHETIC_DERIVED") {
    val written = writtenRun
    assertResult("COMPLETE")(written.status)
    val text = new String(Files.readAllBytes(Paths.get(written.manifestPath.toUri)), "UTF-8")
    val WObject(fields) = ok(WireJson.parse(text))
    val f = fields.toMap
    assertResult(WString("SYNTHETIC_DERIVED"))(f("evidenceClass"))
    assertResult(WString("COMPLETE"))(f("status"))
    val WObject(inputs) = f("inputs")
    assertResult(WString(GraphExportReaderSpec.S2.manifestSha256))(
      inputs.toMap.apply("manifestSha256")
    )
    val WObject(map) = inputs.toMap.apply("mapping")
    assertResult(WString("spark-fixture-mapping-v0"))(map.toMap.apply("label"))
    assertResult(WString("SYNTHETIC"))(map.toMap.apply("evidenceClass"))
    // SP-7, revision v1: the TSV's exact bytes are bound; the FIXTURE policy digest stays null.
    assertResult(WString("collab-graph-run-manifest-v1"))(f("schemaVersion"))
    assertResult(WString("TSV_FILE"))(map.toMap.apply("contentOrigin"))
    val tsvSha = "sha256:" + java.security.MessageDigest
      .getInstance("SHA-256")
      .digest(Files.readAllBytes(resourcePath("collab/s2-fixture-mapping.tsv")))
      .map(b => "%02x".format(b & 0xff))
      .mkString
    assertResult(WString(tsvSha))(map.toMap.apply("contentSha256"))
    assertResult(WNull)(map.toMap.apply("policySha256"))
    val WArray(invs) = f("invariants")
    assert(invs.forall {
      case WObject(i) => i.toMap.apply("passed") == WBool(true); case _ => false
    })
    val WArray(outs) = f("outputs")
    assert(outs.nonEmpty)
    outs.foreach {
      case WObject(o) =>
        val fields = o.toMap
        assert(fields.get("schema").exists {
          case WArray(cols) => cols.nonEmpty
          case _            => false
        })
        assert(fields.get("files").exists {
          case WArray(files) => files.nonEmpty
          case _             => false
        })
      case other => fail(other.toString)
    }
    info("S2 manifest " + written.manifestPath + " " + written.manifestSha256)
  }

  test(
    "readVerified on the self-contained S2 run: its own 18 tables, each with its declared rows"
  ) {
    // No supplied partition here, so no partition-comparison table: 18 tables, not 19.
    val frames =
      ok(CollabOutputs.readVerified(spark, hadoopPath(Paths.get(writtenRun.runDir.toUri))))
    assertResult(18)(frames.size)
    assertResult(result.tables.map(_.name).toSet)(frames.keySet)
    assert(!frames.contains("partition-comparison"))
    val WObject(fields) = ok(
      WireJson.parse(
        new String(Files.readAllBytes(Paths.get(writtenRun.manifestPath.toUri)), "UTF-8")
      )
    )
    val WArray(outs) = fields.toMap.apply("outputs")
    outs.foreach {
      case WObject(o) =>
        val m = o.toMap
        val WString(t) = m("table")
        val WNumber(r) = m("rows")
        assertResult(r.toLong, t)(frames(t).count())
        assert(sameRows(result.table(t), frames(t)), t)
      case other => fail(other.toString)
    }
  }
}
