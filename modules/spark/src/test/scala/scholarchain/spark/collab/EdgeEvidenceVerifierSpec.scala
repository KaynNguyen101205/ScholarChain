package scholarchain.spark.collab

import scala.collection.mutable.ArrayBuffer

import org.apache.spark.sql.{Column, DataFrame, SparkSession}
import org.apache.spark.sql.functions._
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.spark.GraphExportReaderSpec
import scholarchain.spark.collab.CollabEdgeEvidenceVerifier._
import scholarchain.spark.collab.CollabTestSupport._
import scholarchain.spark.collab.IncompleteWorkPolicy._
import scholarchain.spark.collab.KnownGraph.{mentionId, workId, ResearcherOf}

/** SP-G4-1: the R4 verifier (`CollabEdgeEvidenceVerifier`) on materialized G4 runs. SYNTHETIC
  * fixtures, plus the tracked S2 J09 export (REAL_RESERIALIZED mention rows) with the SYNTHETIC
  * fixture mapping (SYNTHETIC_DERIVED; no real identity).
  *
  * Negative cases forge ONE table of an honest result and publish it through the unchanged writer,
  * so `readVerified` accepts the bytes and only the R4 checks can catch the defect; each case
  * asserts the exact failing edge set and that every other edge still verifies.
  *
  * Honest run (Core + W7 + W8, hand calculation in G4ResolvedPairsSpec): 16 edges (2020: 6, 2021:
  * 3, 2020-2021: 7) and 22 evidence rows.
  */
class EdgeEvidenceVerifierSpec extends AnyFunSuite with LocalSparkSuite {

  private lazy val dir = freshDir("r4")
  private var counter = 0
  private def fresh(name: String): java.nio.file.Path = {
    counter += 1
    dir.resolve(name + "-" + counter)
  }

  private val Works = KnownGraph.Core ++ Vector(KnownGraph.W7, G4ResolvedPairsSpec.W8)
  private val GraphRunId = "run-0000000000000000000000000006a5a1"

  private lazy val honest: CollabResult = {
    val r = ok(
      CollabGraph.build(
        spark,
        KnownGraph.inputOf(spark, Works),
        KnownGraph.mappingOf(Works),
        KnownGraph
          .config(GraphRunId, dir.resolve("cp").toString)
          .copy(incompleteWorkPolicy = Some(G4ResolvedPairs))
      )
    )
    assert(r.invariantsPassed, r.invariants.filterNot(_.passed).mkString("\n"))
    r
  }

  /** The honest edges: (window, letterA, letterB) -> edgeId. */
  private lazy val edgeIds: Map[(String, String, String), String] =
    rows(honest.table("coauthor-edges")).map { e =>
      (
        e.getAs[String]("window"),
        KnownGraph.letter(e.getAs[String]("researcherA")),
        KnownGraph.letter(e.getAs[String]("researcherB"))
      ) -> e.getAs[String]("edgeId")
    }.toMap

  private def key(window: String, a: String, b: String): String =
    window + " " + edgeIds((window, a, b))

  /** Re-opened bound inputs, built fresh (not the build's own datasets). */
  private def bound(
      works: Vector[KnownGraph.Work] = Works,
      mapping: Vector[MappingRow] = KnownGraph.mappingRows(Works),
      mappingRunId: String = KnownGraph.MappingRunId
  ): Bound =
    Bound.of(
      KnownGraph.inputOf(spark, works),
      FixtureMappingSource(
        mapping,
        mappingRunId,
        KnownGraph.UpstreamRunId,
        KnownGraph.Snapshot
      )
    )

  private def publish(r: CollabResult, name: String): org.apache.hadoop.fs.Path = {
    val out = fresh(name)
    val w = ok(CollabOutputs.write(spark, r, hadoopPath(out), Vector.empty))
    assertResult("COMPLETE")(w.status)
    hadoopPath(out.resolve("run=" + r.config.graphRunId))
  }

  private lazy val honestRun = publish(honest, "honest")

  /** The honest result with one table replaced; published by the unchanged writer. */
  private def forged(table: String)(f: DataFrame => DataFrame): CollabResult = {
    val r = honest
    new CollabResult(
      r.config,
      r.input,
      r.mapping,
      r.evidenceClass,
      r.tables.map(t => if (t.name == table) t.copy(frame = f(t.frame)) else t),
      r.counts,
      r.invariants,
      r.algorithms,
      r.shuffleEvidence,
      r.inputPartitions,
      Vector.empty,
      r.policy,
      r.lineage
    )
  }

  private def verifyRun(run: org.apache.hadoop.fs.Path, b: Bound = bound()): Result =
    ok(CollabEdgeEvidenceVerifier.verify(spark, run, b))

  /** (failing edge key -> reasons), every failing edge. */
  private def failing(res: Result): Map[String, Vector[String]] =
    rows(res.perEdge.filter(col("status") === lit(EdgeFailed))).map { e =>
      (e.getAs[String]("window") + " " + e.getAs[String]("edgeId")) -> strings(e, "reasons")
    }.toMap

  private def onlyFailing(res: Result, keys: Set[String]): Map[String, Vector[String]] = {
    val f = failing(res)
    assertResult(keys, res.summary.render.mkString("\n"))(f.keySet)
    assertResult(StatusFail)(res.summary.status)
    assertResult(16L)(res.summary.totalEdges)
    assertResult(16L - keys.size)(res.summary.verifiedEdges)
    f
  }

  private val inW = (w: String) => col("window") === lit(w)
  private def isEdge(w: String, a: String, b: String): Column =
    inW(w) && col("edgeId") === lit(edgeIds((w, a, b)))

  // ---- positive ---------------------------------------------------------------------------------

  test("positive: every edge of the honest run verifies against re-opened inputs; PASS") {
    val res = verifyRun(honestRun)
    val s = res.summary
    assertResult(StatusPass, s.render.mkString("\n"))(s.status)
    assertResult((16L, 16L, 0L, 0L))(
      (s.totalEdges, s.verifiedEdges, s.failedEdges, s.orphanEvidenceKeys)
    )
    assertResult((22L, 0L))((s.evidenceRows, s.failingEvidenceRows))
    assert(s.violations.isEmpty)
    assert(s.lineage.forall(_.passed))
    assertResult(16L)(res.perEdge.count())
    assertResult(edgeIds.values.toSet)(rows(res.perEdge).map(_.getAs[String]("edgeId")).toSet)
  }

  test("positive on the S2 J09 export re-opened through GraphExportReader (SYNTHETIC mapping)") {
    // Hand calculation from the S2 fixture (S2EndToEndSpec): 10 works, 25 mentions, 38 J08 pairs,
    // one synthetic researcher per mention, ChenHW17 (2017, 3 mentions) with one UNRESOLVED
    // mention. Under G4 every work is INCLUDED; candidates 38; 2 pairs have the UNRESOLVED endpoint;
    // kept 36 (no self-pair, no consolidation). Edges: 1973-1999 1; 2000-2022 34 + 1 (ChenHW17) =
    // 35; 1973-2022 36: 72 edges, one evidence row each.
    val root = hadoopPath(GraphExportReaderSpec.fixtureRoot(GraphExportReaderSpec.S2))
    val mapping = FixtureMappingSource.fromTsv(resourcePath("collab/s2-fixture-mapping.tsv"))
    val windows =
      Vector(TimeWindowSpec(1973, 1999), TimeWindowSpec(2000, 2022), TimeWindowSpec(1973, 2022))
    val config = KnownGraph
      .config("run-0000000000000000000000000006a5b2", dir.resolve("s2-cp").toString)
      .copy(
        windows = windows,
        pathQueries = Vector.empty,
        suppliedPartition = None,
        comparisons = Vector.empty
      )
      .copy(incompleteWorkPolicy = Some(G4ResolvedPairs))
    val r = ok(CollabGraph.build(spark, ok(ExportInput.open(spark, root)), mapping, config))
    assert(r.invariantsPassed, r.invariants.filterNot(_.passed).mkString("\n"))
    assertResult("SYNTHETIC_DERIVED")(r.evidenceClass)
    assertResult(38L)(r.count("g4.mentionPairs.candidates"))
    assertResult(2L)(r.count("g4.mentionPairs." + PairUnresolvedEndpoint))
    assertResult(36L)(r.count("g4.mentionPairs." + PairKept))
    assertResult(1L)(r.count("g4.works.incomplete"))
    assertResult((1L, 35L, 36L))(
      (
        r.count("window.1973-1999.edges"),
        r.count("window.2000-2022.edges"),
        r.count("window.1973-2022.edges")
      )
    )
    val run = publish(r, "s2")
    // Fresh re-open of the export: the verifier never sees the build's datasets.
    val reopened = ok(ExportInput.open(spark, root))
    val res = ok(CollabEdgeEvidenceVerifier.verify(spark, run, Bound.of(reopened, mapping)))
    assertResult(StatusPass, res.summary.render.mkString("\n"))(res.summary.status)
    assertResult((72L, 72L, 72L))(
      (res.summary.totalEdges, res.summary.verifiedEdges, res.summary.evidenceRows)
    )
    assert(
      res.summary.lineage.exists(l => l.field == "j09.exportRunId" && l.passed && l.bound.isDefined)
    )
    // Wrong binding: the same graph run verified against the S1 export fails every edge.
    val s1 = ok(
      ExportInput.open(
        spark,
        hadoopPath(GraphExportReaderSpec.fixtureRoot(GraphExportReaderSpec.S1))
      )
    )
    val wrong = ok(CollabEdgeEvidenceVerifier.verify(spark, run, Bound.of(s1, mapping)))
    assertResult(StatusFail)(wrong.summary.status)
    assertResult(0L)(wrong.summary.verifiedEdges)
    assert(wrong.summary.lineage.exists(l => l.field == "j09.exportRunId" && !l.passed))
    assert(
      wrong.summary.violations.exists(v => v.category == EvidenceLineageMismatch && v.edges == 72L)
    )
  }

  // ---- negative: missing evidence, binding, endpoint, window/year ---------------------------------

  test("negative: missing evidence for one edge is EDGE_WITHOUT_EVIDENCE for that edge only") {
    val run = publish(forged(EvidenceTable)(_.filter(!isEdge("2021-2021", "C", "D"))), "missing")
    val f = onlyFailing(verifyRun(run), Set(key("2021-2021", "C", "D")))
    assertResult(Vector(EdgeWithoutEvidence))(f(key("2021-2021", "C", "D")))
  }

  test(
    "negative: wrong run binding (J11 run, J11 snapshot, J09 export) fails lineage and every edge"
  ) {
    val other = verifyRun(honestRun, bound(mappingRunId = "run-0000000000000000000000000006abad"))
    assertResult(StatusFail)(other.summary.status)
    assertResult(0L)(other.summary.verifiedEdges)
    assertResult(Vector("j11.runId", "evidence.lineage.resolutionRunId"))(
      other.summary.lineage.filterNot(_.passed).map(_.field)
    )
    assert(failing(other).values.forall(_ == Vector(EvidenceLineageMismatch)))
    val snap = verifyRun(honestRun, bound().copy(resolutionSnapshot = Some("2026-10-03__other")))
    assertResult(Vector("j11.snapshot"))(snap.summary.lineage.filterNot(_.passed).map(_.field))
    assertResult(0L)(snap.summary.verifiedEdges)
    val b = bound()
    val export = b.copy(input =
      b.input.copy(provenance =
        b.input.provenance.copy(exportRunId = Some("run-0000000000000000000000000006abee"))
      )
    )
    val ex = verifyRun(honestRun, export)
    assertResult(Vector("j09.exportRunId", "evidence.lineage.exportRunId"))(
      ex.summary.lineage.filterNot(_.passed).map(_.field)
    )
    assertResult(0L)(ex.summary.verifiedEdges)
    // One evidence row naming another J11 run: only its edge fails, the lineage block passes.
    val row = publish(
      forged(EvidenceTable)(df =>
        df.withColumn(
          "resolutionRunId",
          when(isEdge("2021-2021", "C", "D"), lit("run-0000000000000000000000000006abad"))
            .otherwise(col("resolutionRunId"))
        )
      ),
      "row-lineage"
    )
    val rr = verifyRun(row)
    assert(rr.summary.lineage.forall(_.passed))
    assertResult(Vector(EvidenceLineageMismatch))(
      onlyFailing(rr, Set(key("2021-2021", "C", "D")))(key("2021-2021", "C", "D"))
    )
  }

  test("negative: wrong endpoint in the edge table and in a recorded evidence mapping") {
    val run = publish(
      forged("coauthor-edges")(df =>
        df.withColumn(
          "researcherB",
          when(isEdge("2021-2021", "A", "B"), lit(ResearcherOf("C"))).otherwise(col("researcherB"))
        )
      ),
      "endpoint"
    )
    val f = onlyFailing(verifyRun(run), Set(key("2021-2021", "A", "B")))
    Vector(
      EdgeIdMismatch,
      EvidenceEndpointMismatch,
      EvidenceEndpointNotSupported,
      EvidenceAuthorshipMissing
    )
      .foreach(code => assert(f(key("2021-2021", "A", "B")).contains(code), f))
    val rec = publish(
      forged(EvidenceTable)(df =>
        df.withColumn(
          "researcherIdA",
          when(isEdge("2021-2021", "D", "E"), lit(ResearcherOf("G")))
            .otherwise(col("researcherIdA"))
        )
      ),
      "recorded"
    )
    assertResult(Vector(EvidenceRecordedMappingMismatch))(
      onlyFailing(verifyRun(rec), Set(key("2021-2021", "D", "E")))(key("2021-2021", "D", "E"))
    )
    // A bound J11 mapping that names another researcher for one mention: its edges fail.
    val remapped = KnownGraph
      .mappingRows(Works)
      .map(m =>
        if (m.mentionId == mentionId("w3", 0, "C")) m.copy(researcherId = Some(ResearcherOf("G")))
        else m
      )
    val byMapping = verifyRun(honestRun, bound(mapping = remapped))
    assertResult(Set(key("2021-2021", "C", "D"), key("2020-2021", "C", "D")))(
      failing(byMapping).keySet
    )
    assert(failing(byMapping).values.forall(_.contains(EvidenceEndpointNotSupported)))
  }

  test("negative: wrong window or year (row year, row moved to another window, edge window)") {
    val year = publish(
      forged(EvidenceTable)(df =>
        df.withColumn(
          "workYear",
          when(isEdge("2021-2021", "C", "D"), lit(2020)).otherwise(col("workYear"))
        )
      ),
      "year"
    )
    assertResult(Vector(EvidenceWorkYearMismatch))(
      onlyFailing(verifyRun(year), Set(key("2021-2021", "C", "D")))(key("2021-2021", "C", "D"))
    )
    // The w4 evidence of A-B 2021 relabelled as evidence of A-B 2020 (a work of 2021).
    val w4 = col("workId") === lit(workId("w4"))
    val moved = publish(
      forged(EvidenceTable)(df =>
        df.withColumn(
          "edgeId",
          when(isEdge("2021-2021", "A", "B") && w4, lit(edgeIds(("2020-2020", "A", "B"))))
            .otherwise(col("edgeId"))
        ).withColumn(
          "windowStart",
          when(col("edgeId") === lit(edgeIds(("2020-2020", "A", "B"))), lit(2020))
            .otherwise(col("windowStart"))
        ).withColumn(
          "windowEnd",
          when(col("edgeId") === lit(edgeIds(("2020-2020", "A", "B"))), lit(2020))
            .otherwise(col("windowEnd"))
        ).withColumn(
          "window",
          when(col("edgeId") === lit(edgeIds(("2020-2020", "A", "B"))), lit("2020-2020"))
            .otherwise(col("window"))
        )
      ),
      "moved"
    )
    val m =
      onlyFailing(verifyRun(moved), Set(key("2020-2020", "A", "B"), key("2021-2021", "A", "B")))
    Vector(
      EvidenceWorkOutsideWindow,
      EdgeWeightMismatch,
      EdgeSupportingWorksMismatch,
      EdgeLastYearMismatch
    )
      .foreach(c => assert(m(key("2020-2020", "A", "B")).contains(c), m))
    Vector(EdgeWeightMismatch, EdgeSupportingWorksMismatch).foreach(c =>
      assert(m(key("2021-2021", "A", "B")).contains(c), m)
    )
    val edgeWindow = publish(
      forged("coauthor-edges")(df =>
        df.withColumn(
          "windowEnd",
          when(isEdge("2020-2021", "E", "F"), lit(2022)).otherwise(col("windowEnd"))
        )
      ),
      "edge-window"
    )
    val ew = onlyFailing(verifyRun(edgeWindow), Set(key("2020-2021", "E", "F")))(
      key("2020-2021", "E", "F")
    )
    Vector(EdgeWindowInvalid, EdgeIdMismatch, EvidenceWindowMismatch).foreach(c =>
      assert(ew.contains(c), ew)
    )
  }

  // ---- negative: tampered weight, years, duplicates, self-pair, fabricated evidence ---------------

  test("negative: tampered weight, firstYear and lastYear are each caught on their edge") {
    val weight = publish(
      forged("coauthor-edges")(
        _.withColumn(
          "weight",
          when(isEdge("2020-2021", "A", "B"), lit(4L)).otherwise(col("weight"))
        )
      ),
      "weight"
    )
    assertResult(Vector(EdgeWeightMismatch))(
      onlyFailing(verifyRun(weight), Set(key("2020-2021", "A", "B")))(key("2020-2021", "A", "B"))
    )
    val first = publish(
      forged("coauthor-edges")(
        _.withColumn(
          "firstYear",
          when(isEdge("2020-2021", "D", "E"), lit(2019)).otherwise(col("firstYear"))
        )
      ),
      "first"
    )
    assertResult(Vector(EdgeFirstYearMismatch))(
      onlyFailing(verifyRun(first), Set(key("2020-2021", "D", "E")))(key("2020-2021", "D", "E"))
    )
    val last = publish(
      forged("coauthor-edges")(
        _.withColumn(
          "lastYear",
          when(isEdge("2020-2021", "D", "E"), lit(2020)).otherwise(col("lastYear"))
        )
      ),
      "last"
    )
    assertResult(Vector(EdgeLastYearMismatch))(
      onlyFailing(verifyRun(last), Set(key("2020-2021", "D", "E")))(key("2020-2021", "D", "E"))
    )
  }

  test("negative: a duplicate contribution and a duplicate evidence row") {
    val dupWork = publish(
      forged("coauthor-edges")(df =>
        df.withColumn(
          "supportingWorkIds",
          when(
            isEdge("2021-2021", "A", "B"),
            concat(col("supportingWorkIds"), array(lit(workId("w4"))))
          ).otherwise(col("supportingWorkIds"))
        ).withColumn(
          "weight",
          when(isEdge("2021-2021", "A", "B"), lit(3L)).otherwise(col("weight"))
        )
      ),
      "dup-work"
    )
    val d =
      onlyFailing(verifyRun(dupWork), Set(key("2021-2021", "A", "B")))(key("2021-2021", "A", "B"))
    assertResult(Vector(EdgeDuplicateContribution, EdgeWeightMismatch).sorted)(d)
    val dupRow = publish(
      forged(EvidenceTable)(df => df.unionByName(df.filter(isEdge("2021-2021", "C", "D")))),
      "dup-row"
    )
    assertResult(Vector(EvidenceDuplicateRow))(
      onlyFailing(verifyRun(dupRow), Set(key("2021-2021", "C", "D")))(key("2021-2021", "C", "D"))
    )
  }

  test("negative: a canonical self-pair contributed as evidence is EVIDENCE_SELF_PAIR") {
    val e1 = mentionId("w5", 1, "E_alias_1")
    val e2 = mentionId("w5", 2, "E_alias_2")
    val (lo, hi) = if (e1 < e2) (e1, e2) else (e2, e1)
    val run = publish(
      forged(EvidenceTable)(df =>
        df.withColumn(
          "mentionIdA",
          when(isEdge("2021-2021", "D", "E"), lit(lo)).otherwise(col("mentionIdA"))
        ).withColumn(
          "mentionIdB",
          when(isEdge("2021-2021", "D", "E"), lit(hi)).otherwise(col("mentionIdB"))
        ).dropDuplicates()
      ),
      "self"
    )
    val f = onlyFailing(verifyRun(run), Set(key("2021-2021", "D", "E")))(key("2021-2021", "D", "E"))
    Vector(EvidenceSelfPair, EvidenceEndpointNotSupported).foreach(c => assert(f.contains(c), f))
  }

  test(
    "negative: fabricated evidence (no J08 pair, no mention, no mapping) and a missing J08 pair"
  ) {
    val fake = mentionId("w99", 0, "Q")
    val run = publish(
      forged(EvidenceTable)(df =>
        df.withColumn(
          "mentionIdB",
          when(isEdge("2021-2021", "C", "D"), greatest(col("mentionIdA"), lit(fake)))
            .otherwise(col("mentionIdB"))
        ).withColumn(
          "mentionIdA",
          when(isEdge("2021-2021", "C", "D"), least(col("mentionIdA"), lit(fake)))
            .otherwise(col("mentionIdA"))
        )
      ),
      "fabricated"
    )
    val f = onlyFailing(verifyRun(run), Set(key("2021-2021", "C", "D")))(key("2021-2021", "C", "D"))
    Vector(EvidenceJ08PairMissing, EvidenceMentionNotOnWork, EvidenceMappingMissing).foreach(c =>
      assert(f.contains(c), f)
    )
    // The bound J09 export without the w3 J08 pair: the honest run's C-D edges fail on that alone.
    val b = bound()
    val w3 = workId("w3")
    val noPair =
      b.copy(input = b.input.copy(pairs = b.input.pairs.map(_.filter(p => p.workId != w3))))
    val np = verifyRun(honestRun, noPair)
    assertResult(Set(key("2021-2021", "C", "D"), key("2020-2021", "C", "D")))(failing(np).keySet)
    assert(failing(np).values.forall(_ == Vector(EvidenceJ08PairMissing)))
  }

  test("negative: evidence for an edge that was not exported is an orphan key; FAIL") {
    val orphanId = CollabGraph.edgeIdOf(ResearcherOf("A"), ResearcherOf("G"), 2021, 2021)
    val run = publish(
      forged(EvidenceTable)(df =>
        df.unionByName(df.filter(isEdge("2021-2021", "C", "D")).withColumn("edgeId", lit(orphanId)))
      ),
      "orphan"
    )
    val res = verifyRun(run)
    assertResult(StatusFail)(res.summary.status)
    assertResult((1L, 16L, 16L))(
      (res.summary.orphanEvidenceKeys, res.summary.totalEdges, res.summary.verifiedEdges)
    )
    assertResult(Map("2021-2021 " + orphanId -> Vector(EvidenceWithoutEdge)))(failing(res))
  }

  // ---- zero edges, not applicable, CLI ------------------------------------------------------------

  test("zero edges: NO_EDGES_NOT_VERIFIED, never PASS; a fixture-rule run is R4_NOT_APPLICABLE") {
    // W7 alone (A, U): its one candidate has the UNRESOLVED endpoint, so no edge is exported.
    val w7 = Vector(KnownGraph.W7)
    val r = ok(
      CollabGraph.build(
        spark,
        KnownGraph.inputOf(spark, w7),
        KnownGraph.mappingOf(w7),
        KnownGraph
          .config("run-0000000000000000000000000006a5c1", dir.resolve("cp0").toString)
          .copy(incompleteWorkPolicy = Some(G4ResolvedPairs))
      )
    )
    val res = verifyRun(publish(r, "zero"), bound(w7, KnownGraph.mappingRows(w7)))
    assertResult(StatusNoEdges)(res.summary.status)
    assert(!res.summary.passed)
    assertResult((0L, 0L))((res.summary.totalEdges, res.summary.evidenceRows))
    assert(res.summary.notes.exists(_.contains("no positive per-edge verification")))
    val fx = ok(
      CollabGraph.build(
        spark,
        KnownGraph.inputOf(spark, w7),
        KnownGraph.mappingOf(w7),
        KnownGraph.config("run-0000000000000000000000000006a5c2", dir.resolve("cp1").toString)
      )
    )
    assertResult(Left(RefusalNotApplicable))(
      CollabEdgeEvidenceVerifier
        .verify(spark, publish(fx, "fx"), bound(w7, KnownGraph.mappingRows(w7)))
        .left
        .map(_.code)
    )
  }

  test(
    "CLI: exit 0 on PASS with a written summary, 1 on FAIL, 3 when the output exists, 2 on usage"
  ) {
    def opener(b: Bound): BoundOpener = new BoundOpener {
      def open(spark: SparkSession, args: Map[String, String]) = Right((b, () => ()))
    }
    val lines = ArrayBuffer.empty[String]
    val out = fresh("cli-out")
    val argv = Array("--graph-run", honestRun.toString, "--out", out.toString)
    assertResult(0)(CollabEdgeEvidenceVerifier.run(spark, argv, opener(bound()), lines += _))
    assert(java.nio.file.Files.isRegularFile(out.resolve(SummaryFileName)))
    assert(lines.exists(_.startsWith("status=PASS")), lines.mkString("\n"))
    assert(spark.read.parquet(out.resolve(PerEdgeTable).toString).count() == 16L)
    assertResult(3)(CollabEdgeEvidenceVerifier.run(spark, argv, opener(bound()), lines += _))
    val bad = bound(mappingRunId = "run-0000000000000000000000000006abad")
    assertResult(1)(
      CollabEdgeEvidenceVerifier.run(
        spark,
        Array("--graph-run", honestRun.toString, "--out", fresh("cli-fail").toString),
        opener(bad),
        lines += _
      )
    )
    assertResult(2)(
      CollabEdgeEvidenceVerifier.run(spark, Array("--graph-run"), opener(bound()), lines += _)
    )
    assertResult(2)(
      CollabEdgeEvidenceVerifier.run(spark, Array("--nope", "x"), opener(bound()), lines += _)
    )
  }
}
