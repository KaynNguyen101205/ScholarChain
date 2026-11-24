package scholarchain.spark.adversarial.g4

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path => JPath}

import scala.collection.mutable.ArrayBuffer

import org.apache.spark.sql.{Column, DataFrame, SparkSession}
import org.apache.spark.sql.functions.{array, col, lit, when}
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.adversarial.spark.collab.{Te1, Te1Json}
import scholarchain.spark.collab._
import scholarchain.spark.collab.CollabEdgeEvidenceVerifier.{Bound, Result}
import scholarchain.spark.collab.CollabTestSupport.{hadoopPath, ok}

import Te1Json._

/** TE-G4-1 (phase-06 integration-02, orchestrator record 05) item 4: independent negative and
  * positive tests of the R4 per-edge evidence verifier `CollabEdgeEvidenceVerifier` (owner order
  * record 00 section 5).
  *
  * Build variant: `sparkAnalytics`, Scala 2.12, `core212` only. Public API only.
  *
  * Method. One G4 run is built and published from a SYNTHETIC J09-shaped input and a SYNTHETIC J11
  * run read through the production `ResolutionReader` and DBLP projection, so the four roles have
  * four different run IDs (graph run, J09 export run, DBLP_EXTRACT run, J11 run with a composite
  * snapshot). Each negative then either (a) re-binds the verifier to inputs that differ in exactly
  * one role or fact, leaving the run's bytes untouched, or (b) rewrites a copy of the run and
  * re-seals its unsigned manifest consistently (`TeG4.reseal`), and first asserts that
  * `CollabOutputs.readVerified` STILL ACCEPTS the copy, so only R4 can catch the defect. Every
  * negative asserts the exact failing (window, edgeId) keys and the exact reason-code set per edge;
  * every other edge must be VERIFIED with no reason.
  *
  * Reason codes and lineage role names are written out here. Expected reason sets were derived from
  * the owner's R4 list (resolve every evidence ID and supporting work through the bound lineage,
  * endpoints' canonical authorship from accepted J11 mappings, window/year, first/last year,
  * membership, distinct-work weight, J08 pairs, self-pairs, duplicates) and the verifier's
  * documented checks. The implementer's report (record 03) was not read before these tests were
  * written.
  *
  * DEFECT-PROBE R-09 is kept even if it fails (owner: spark-engineer): it exposes whether R4
  * accepts evidence from a work the G4 policy itself excludes.
  *
  * Fixture (work: year: mentions); w6's J08 pair row carries year 2019 (integrity-rejected):
  *   - r4/w1: 2020: A, B, ?U1
  *   - r4/w2: 2021: A, B, C
  *   - r4/w3: 2021: C, D, D~al
  *   - r4/w4: 2020: E, F
  *   - r4/w5: 2021: ^N1, ?U2
  *   - r4/w6: 2021: A, E (EXCLUDED: INCOMPLETE_INTEGRITY_REJECTED_PAIR)
  *
  * Edges: 2020-2020 AB[w1], EF[w4]; 2021-2021 AB, AC, BC [w2], CD[w3]; 2020-2021 AB[w1,w2], AC, BC,
  * CD, EF: 11 edges, 14 evidence rows.
  */
class TeG4R4VerifierSpec extends AnyFunSuite with LocalSparkSuite {
  import TeG4._

  // ---- literals ----------------------------------------------------------------------------------

  private val Pass = "PASS"
  private val Fail = "FAIL"
  private val NoEdges = "NO_EDGES_NOT_VERIFIED"
  private val Verified = "VERIFIED"
  private val Failed = "FAILED"

  private val EvWithoutEdge = "EVIDENCE_WITHOUT_EDGE"
  private val EvEndpointMismatch = "EVIDENCE_ENDPOINT_MISMATCH"
  private val EvWindowMismatch = "EVIDENCE_WINDOW_MISMATCH"
  private val EvYearMismatch = "EVIDENCE_WORK_YEAR_MISMATCH"
  private val EvOutsideWindow = "EVIDENCE_WORK_OUTSIDE_WINDOW"
  private val EvJ08Missing = "EVIDENCE_J08_PAIR_MISSING"
  private val EvMentionNotOnWork = "EVIDENCE_MENTION_NOT_ON_WORK"
  private val EvMappingMissing = "EVIDENCE_MAPPING_MISSING"
  private val EvNotAccepted = "EVIDENCE_MAPPING_NOT_ACCEPTED"
  private val EvRecordedMismatch = "EVIDENCE_RECORDED_MAPPING_MISMATCH"
  private val EvSelfPair = "EVIDENCE_SELF_PAIR"
  private val EvNotSupported = "EVIDENCE_ENDPOINT_NOT_SUPPORTED"
  private val EvAuthorshipMissing = "EVIDENCE_ENDPOINT_AUTHORSHIP_MISSING"
  private val EvLineage = "EVIDENCE_LINEAGE_MISMATCH"
  private val EvDuplicate = "EVIDENCE_DUPLICATE_ROW"
  private val EdWithoutEvidence = "EDGE_WITHOUT_EVIDENCE"
  private val EdIdMismatch = "EDGE_ID_MISMATCH"
  private val EdOrder = "EDGE_SELF_PAIR_OR_ORDER"
  private val EdWeight = "EDGE_WEIGHT_MISMATCH"
  private val EdDupContribution = "EDGE_DUPLICATE_CONTRIBUTION"
  private val EdSupporting = "EDGE_SUPPORTING_WORKS_MISMATCH"
  private val EdFirst = "EDGE_FIRST_YEAR_MISMATCH"
  private val EdLast = "EDGE_LAST_YEAR_MISMATCH"

  private val LineageRoles: Vector[String] = Vector(
    "j09.exportRunId",
    "j09.manifestSha256",
    "dblpExtract.runId",
    "dblpExtract.snapshot",
    "mapping.kind",
    "j11.runId",
    "j11.snapshot",
    "j11.policySha256",
    "j11.boundUpstreamRunId",
    "j11.boundSnapshot",
    "j11.projectionRule",
    "evidence.lineage.exportRunId",
    "evidence.lineage.resolutionRunId"
  )

  // ---- fixture -----------------------------------------------------------------------------------

  private val Works: Vector[Te1.Work] = Vector(
    Te1.work("r4/w1", 2020, "A", "B", "?U1"),
    Te1.work("r4/w2", 2021, "A", "B", "C"),
    Te1.work("r4/w3", 2021, "C", "D", "D~al"),
    Te1.work("r4/w4", 2020, "E", "F"),
    Te1.work("r4/w5", 2021, "^N1", "?U2"),
    Te1.work("r4/w6", 2021, "A", "E")
  )
  private def wid(n: String): String = Te1.wid("r4/" + n)
  private def mid(n: String, i: Int, raw: String): String = Te1.mid("r4/" + n, i, raw)
  private val W6 = wid("w6")
  private def pairs(p: Vector[MentionPairIn]): Option[Vector[MentionPairIn]] =
    Some(p.map(x => if (x.workId == W6) x.copy(year = Some(2019)) else x))

  private val Y20 = TimeWindowSpec(2020, 2020)
  private val Y21 = TimeWindowSpec(2021, 2021)
  private val All = TimeWindowSpec(2020, 2021)
  private def rid(x: String): String = Te1.rid(x)
  private def key(a: String, b: String, w: TimeWindowSpec): (String, String) =
    (w.id, edgeId(a, b, w))

  private val AllKeys: Set[(String, String)] = Set(
    key("A", "B", Y20),
    key("E", "F", Y20),
    key("A", "B", Y21),
    key("A", "C", Y21),
    key("B", "C", Y21),
    key("C", "D", Y21),
    key("A", "B", All),
    key("A", "C", All),
    key("B", "C", All),
    key("C", "D", All),
    key("E", "F", All)
  )

  private val GraphRun: String = Te1.runId(0x64a40001L)

  private lazy val base: JPath = freshDir("r4")
  private var counter = 0
  private def next(name: String): JPath = {
    counter += 1
    base.resolve(name + "-" + counter)
  }

  private val opened = ArrayBuffer.empty[ResolutionMappingSource]

  override def afterAll(): Unit =
    try opened.foreach(_.release())
    finally super.afterAll()

  private lazy val input: CollabInput = inputOf(spark, Works, pairs = pairs)
  private lazy val j11 = writeJ11(next("j11"), Works)
  private lazy val source: ResolutionMappingSource = {
    val s = openJ11(spark, j11, input)
    opened += s
    s
  }
  private lazy val good: Bound = Bound(input, source, Some(J11Snap))

  /** The published G4 run: graph run, J09 export run, DBLP_EXTRACT run, J11 run all different. */
  private lazy val baseRun: JPath = {
    val r = ok(
      CollabGraph.build(
        spark,
        input,
        source,
        config(GraphRun, next("cp").toString, Windows3, Some(G4))
      )
    )
    try {
      assert(r.invariantsPassed, r.invariants.filterNot(_.passed).mkString("\n"))
      write(spark, r, next("out"))
    } finally r.release()
  }

  // ---- verification helpers ----------------------------------------------------------------------

  private def r4(dir: JPath, bound: Bound = good): Result =
    CollabEdgeEvidenceVerifier.verify(spark, hadoopPath(dir), bound) match {
      case Right(r) => r
      case Left(f)  => fail("R4 refused: " + f)
    }

  /** (window, edgeId) -> (status, sorted reasons, failing refs) for every PRESENT edge. */
  private def perEdge(r: Result): Map[(String, String), (String, Vector[String], Vector[String])] =
    r.perEdge
      .filter(col("edgePresent"))
      .collect()
      .toVector
      .map { x =>
        (x.getAs[String]("window"), x.getAs[String]("edgeId")) -> (
          x.getAs[String]("status"),
          Te1.strs(x, "reasons").sorted,
          Te1.strs(x, "failingEvidenceRefs")
        )
      }
      .toMap

  /** Exactly the `failing` edges failed, each with exactly its reason set; every other edge of
    * `keys` verified with no reason; the summary agrees.
    */
  private def assertOnly(
      r: Result,
      failing: Map[(String, String), Set[String]],
      keys: Set[(String, String)] = AllKeys,
      orphans: Long = 0L
  ): Unit = {
    val got = perEdge(r)
    assertResult(keys, "present edges")(got.keySet)
    got.foreach { case (k, (status, reasons, _)) =>
      failing.get(k) match {
        case Some(want) =>
          assertResult(Failed, k)(status)
          assertResult(want.toVector.sorted, k)(reasons)
        case None =>
          assertResult((Verified, Vector.empty[String]), k)((status, reasons))
      }
    }
    val s = r.summary
    assertResult(keys.size.toLong)(s.totalEdges)
    assertResult(failing.size.toLong)(s.failedEdges)
    assertResult((keys.size - failing.size).toLong)(s.verifiedEdges)
    assertResult(orphans)(s.orphanEvidenceKeys)
    if (failing.nonEmpty || orphans > 0L) assertResult(Fail)(s.status)
    // Violations: per code, the affected present edges are exactly the expected ones.
    val byCode = failing.toVector.flatMap { case (k, rs) => rs.map(_ -> k) }.groupBy(_._1)
    byCode.foreach { case (code, ks) =>
      val v = s.violations.find(_.category == code).getOrElse(fail("no violation " + code))
      val listed = v.affectedEdgeKeys.toSet
      ks.map(_._2).foreach(k => assert(listed.contains(k._1 + " " + k._2), code + ": " + listed))
    }
    if (orphans == 0L)
      assertResult(byCode.keySet, "violation categories")(s.violations.map(_.category).toSet)
  }

  private def lineageFailures(r: Result): Set[String] =
    r.summary.lineage.filterNot(_.passed).map(_.field).toSet

  // ---- tampering helpers -------------------------------------------------------------------------

  private def edgeIs(a: String, b: String, w: TimeWindowSpec): Column =
    col("window") === w.id && col("researcherA") === rid(a) && col("researcherB") === rid(b)

  private def typed(df: DataFrame, c: String, v: Any): Column =
    (if (v == null) lit(null) else lit(v)).cast(df.schema(c).dataType)

  /** Sets columns on the rows matching `cond` (decided once, before any column changes). */
  private def setWhere(df: DataFrame, cond: Column, sets: (String, Any)*): DataFrame = {
    val flagged = df.withColumn("__t", cond)
    sets
      .foldLeft(flagged) { case (d, (c, v)) =>
        val value = v match {
          case column: Column => column
          case other          => typed(df, c, other)
        }
        d.withColumn(c, when(col("__t"), value).otherwise(col(c)))
      }
      .drop("__t")
  }

  /** A copy of the base run with each (table, rewrite) applied and the manifest re-sealed. The copy
    * must still pass `readVerified`.
    */
  private def tampered(name: String, from: JPath = baseRun)(
      edits: (String, DataFrame => DataFrame)*
  ): JPath = {
    val dir = copyTree(from, next(name).resolve("run"))
    edits.foreach { case (table, f) => reseal(spark, dir, table, next(name + "-scratch"))(f) }
    CollabOutputs.readVerified(spark, hadoopPath(dir)) match {
      case Right(_) => dir
      case Left(f)  => fail("readVerified must still accept the re-sealed copy: " + f)
    }
  }

  /** (mentionIdA, researcherIdA, mentionIdB, researcherIdB) in mention-ID order. */
  private def ordered(m1: String, r1: String, m2: String, r2: String): Seq[(String, Any)] =
    if (m1 < m2)
      Seq("mentionIdA" -> m1, "researcherIdA" -> r1, "mentionIdB" -> m2, "researcherIdB" -> r2)
    else Seq("mentionIdA" -> m2, "researcherIdA" -> r2, "mentionIdB" -> m1, "researcherIdB" -> r1)

  // ================================================================================================
  // Positive: full coverage on the untouched run.

  test(
    "R-00 positive: every exported edge verifies through the bound lineage (PASS, 11/11, 14 rows)"
  ) {
    val r = r4(baseRun)
    assertOnly(r, Map.empty)
    val s = r.summary
    assertResult(Pass)(s.status)
    assert(s.passed)
    assertResult((11L, 11L, 0L, 14L, 0L))(
      (s.totalEdges, s.verifiedEdges, s.failedEdges, s.evidenceRows, s.failingEvidenceRows)
    )
    assertResult(11L)(s.edgeTableRows)
    assertResult(V3G4)(s.manifestSchemaVersion)
    assertResult(GraphRun)(s.graphRunId)
    assertResult(Vector.empty)(s.violations)
    // Every role, recorded and bound, is the identity this file chose; four distinct run IDs.
    assertResult(LineageRoles)(s.lineage.map(_.field))
    assert(s.lineage.forall(_.passed), s.render.mkString("\n"))
    val recorded = s.lineage.map(l => l.field -> l.recorded).toMap
    assertResult(
      Map(
        "j09.exportRunId" -> Some(ExportRun),
        "j09.manifestSha256" -> Some(ExportSha),
        "dblpExtract.runId" -> Some(DblpRun),
        "dblpExtract.snapshot" -> Some(DblpSnap),
        "mapping.kind" -> Some("RESOLUTION"),
        "j11.runId" -> Some(J11Run),
        "j11.snapshot" -> Some(J11Snap),
        "j11.policySha256" -> Some(AcceptedSha),
        "j11.boundUpstreamRunId" -> Some(DblpRun),
        "j11.boundSnapshot" -> Some(DblpSnap),
        "j11.projectionRule" -> Some(ProjectionRule),
        "evidence.lineage.exportRunId" -> Some(ExportRun),
        "evidence.lineage.resolutionRunId" -> Some(J11Run)
      )
    )(recorded)
    assertResult(4)(Set(GraphRun, ExportRun, DblpRun, J11Run).size)
    // Bound.of derives the J11 snapshot from the reader-validated completion.
    assertResult(Some(J11Snap))(Bound.of(input, source).resolutionSnapshot)
    // The per-edge table covers exactly the exported edges, with their evidence counts.
    val pe = r.perEdge.collect().toVector
    assert(pe.forall(_.getAs[Boolean]("edgePresent")))
    val ab = pe.find(x => x.getAs[String]("edgeId") == edgeId("A", "B", All)).get
    assertResult((2L, 2L))((Te1.lng(ab, "evidenceRows"), Te1.lng(ab, "evidenceWorks")))
  }

  test("R-00b written output: per-edge table and summary; an existing output is refused") {
    val r = r4(baseRun)
    val out = next("r4-out")
    val (path, sha) = ok(CollabEdgeEvidenceVerifier.write(spark, r, hadoopPath(out)))
    val bytes = Files.readAllBytes(out.resolve("r4-verification-summary.json"))
    assertResult(sha)(sha256(bytes))
    val j = parse(new String(bytes, StandardCharsets.UTF_8))
    assertResult(Pass)((j / "status").str)
    assertResult((11L, 11L))(((j / "totalEdges").long, (j / "verifiedEdges").long))
    assertResult(11L)(spark.read.parquet(out.resolve("edge-verification").toString).count())
    assert(path.toString.endsWith("r4-verification-summary.json"))
    assertResult("R4_OUTPUT_EXISTS")(
      CollabEdgeEvidenceVerifier.write(spark, r, hadoopPath(out)).fold(_.code, _ => "RIGHT")
    )
  }

  // ================================================================================================
  // Missing evidence.

  test("R-01 missing evidence: an edge with no evidence row; a supporting work without evidence") {
    val dir = tampered("missing")(
      EvidenceTable -> { df =>
        df.filter(
          !edgeIs("C", "D", Y21) &&
            !(edgeIs("A", "B", All) && col("workId") === wid("w1"))
        )
      }
    )
    val r = r4(dir)
    assertOnly(
      r,
      Map(
        key("C", "D", Y21) -> Set(EdWithoutEvidence),
        key("A", "B", All) -> Set(EdWeight, EdSupporting, EdFirst)
      )
    )
    assertResult(11L)(r.summary.evidenceRows)
  }

  test(
    "R-02 missing evidence (re-bound): the bound J08 pairs lack the pair an evidence row names"
  ) {
    val pairA = mid("w4", 0, "E")
    val pairB = mid("w4", 1, "F")
    val noEF = inputOf(
      spark,
      Works,
      pairs =
        p => pairs(p).map(_.filterNot(x => Set(x.mentionIdA, x.mentionIdB) == Set(pairA, pairB)))
    )
    val r = r4(baseRun, Bound(noEF, source, Some(J11Snap)))
    assertOnly(
      r,
      Map(key("E", "F", Y20) -> Set(EvJ08Missing), key("E", "F", All) -> Set(EvJ08Missing))
    )
    assert(lineageFailures(r).isEmpty)
  }

  // ================================================================================================
  // Wrong run binding.

  private def rebound(f: MappingProvenance => MappingProvenance): MentionMapping =
    Rebound(f(source.provenance), sp => source.rows(sp))

  test("R-03 wrong run binding: each role re-bound alone fails its lineage role and every edge") {
    val ip = input.provenance
    val other = Te1.runId(0x64a4ffffL)
    val cases: Vector[(String, Bound, Set[String])] = Vector(
      (
        "J09 export run",
        good.copy(input = input.copy(provenance = ip.copy(exportRunId = Some(other)))),
        Set("j09.exportRunId", "evidence.lineage.exportRunId")
      ),
      (
        "J09 export manifest",
        good.copy(input =
          input.copy(provenance = ip.copy(manifestSha256 = Some("sha256:" + "0" * 64)))
        ),
        Set("j09.manifestSha256")
      ),
      (
        "DBLP_EXTRACT run",
        Bound(
          input.copy(provenance = ip.copy(upstreamRunId = other)),
          rebound(_.copy(boundUpstreamRunId = other)),
          Some(J11Snap)
        ),
        Set("dblpExtract.runId", "j11.boundUpstreamRunId")
      ),
      (
        "DBLP_EXTRACT snapshot",
        Bound(
          input.copy(provenance = ip.copy(snapshot = "te-g4-other-extract")),
          rebound(_.copy(boundSnapshot = "te-g4-other-extract")),
          Some(J11Snap)
        ),
        Set("dblpExtract.snapshot", "j11.boundSnapshot")
      ),
      (
        "J11 run",
        Bound(input, rebound(_.copy(mappingRunId = other)), Some(J11Snap)),
        Set("j11.runId", "evidence.lineage.resolutionRunId")
      ),
      (
        "J11 run given the DBLP_EXTRACT run ID (role confusion)",
        Bound(input, rebound(_.copy(mappingRunId = DblpRun)), Some(J11Snap)),
        Set("j11.runId", "evidence.lineage.resolutionRunId")
      ),
      (
        "J11 composite snapshot",
        good.copy(resolutionSnapshot = Some(DblpSnap)),
        Set("j11.snapshot")
      ),
      ("J11 snapshot absent", good.copy(resolutionSnapshot = None), Set("j11.snapshot")),
      (
        "J11 policy",
        Bound(input, rebound(_.copy(policySha256 = Some("sha256:" + "1" * 64))), Some(J11Snap)),
        Set("j11.policySha256")
      )
    )
    cases.foreach { case (name, bound, roles) =>
      val r = r4(baseRun, bound)
      assertResult(roles, name)(lineageFailures(r))
      assertResult(Fail, name)(r.summary.status)
      assertResult((11L, 0L, 14L), name)(
        (r.summary.failedEdges, r.summary.verifiedEdges, r.summary.failingEvidenceRows)
      )
      perEdge(r).foreach { case (k, (st, reasons, _)) =>
        assertResult((Failed, Vector(EvLineage)), name + " " + k)((st, reasons))
      }
      assert(r.summary.notes.exists(_.contains("lineage mismatch")), name)
    }
  }

  test(
    "R-04 wrong run binding per evidence row: one lineage column per edge, manifest consistent"
  ) {
    val shaX = "sha256:" + "2" * 64
    val dir = tampered("row-lineage")(
      EvidenceTable -> { df =>
        Seq[(Column, (String, Any))](
          edgeIs("A", "B", Y20) -> ("resolutionRunId" -> DblpRun),
          edgeIs("E", "F", Y20) -> ("resolutionSnapshot" -> DblpSnap),
          edgeIs("A", "C", Y21) -> ("exportRunId" -> J11Run),
          edgeIs("B", "C", Y21) -> ("dblpExtractRunId" -> ExportRun),
          edgeIs("C", "D", Y21) -> ("dblpExtractSnapshot" -> J11Snap),
          edgeIs("A", "C", All) -> ("exportManifestSha256" -> shaX),
          edgeIs("B", "C", All) -> ("resolutionPolicySha256" -> shaX),
          edgeIs("C", "D", All) -> ("projectionRule" -> null),
          edgeIs("E", "F", All) -> ("incompleteWorkPolicy" -> FX),
          (edgeIs("A", "B", All) && col("workId") === wid("w2")) ->
            ("edgeEvidenceVersion" -> "edge-evidence-v1")
        ).foldLeft(df) { case (d, (cond, set)) => setWhere(d, cond, set) }
      }
    )
    val r = r4(dir)
    assert(lineageFailures(r).isEmpty, "the manifest lineage is untouched")
    val failing = (AllKeys - key("A", "B", Y21)).map(_ -> Set(EvLineage)).toMap
    assertResult(10)(failing.size)
    assertOnly(r, failing)
    val refs = perEdge(r)(key("A", "B", All))._3
    assertResult(
      Vector(
        wid("w2") + " " + Vector(mid("w2", 0, "A"), mid("w2", 1, "B")).sorted.mkString(" ") +
          ": " + EvLineage
      )
    )(refs)
  }

  // ================================================================================================
  // Wrong endpoint.

  test(
    "R-05 wrong endpoint: an edge and its evidence re-pointed to a researcher without authorship"
  ) {
    val newId = edgeId("A", "D", Y21)
    val dir = tampered("endpoint")(
      "coauthor-edges" -> { df =>
        setWhere(df, edgeIs("A", "C", Y21), "researcherB" -> rid("D"), "edgeId" -> newId)
      },
      EvidenceTable -> { df =>
        val swap = (c: String) => when(col(c) === rid("C"), lit(rid("D"))).otherwise(col(c))
        val cond = edgeIs("A", "C", Y21)
        setWhere(
          df,
          cond,
          "researcherB" -> lit(rid("D")),
          "researcherIdA" -> swap("researcherIdA"),
          "researcherIdB" -> swap("researcherIdB"),
          "edgeId" -> newId
        )
      },
      // Row-only: an evidence row names another endpoint than its edge.
      EvidenceTable -> { df => setWhere(df, edgeIs("E", "F", Y20), "researcherB" -> rid("G")) }
    )
    val keys = AllKeys - key("A", "C", Y21) + key("A", "D", Y21)
    assertOnly(
      r4(dir),
      Map(
        key("A", "D", Y21) -> Set(EvAuthorshipMissing, EvNotSupported, EvRecordedMismatch),
        key("E", "F", Y20) -> Set(EvEndpointMismatch)
      ),
      keys
    )
  }

  test(
    "R-06 wrong endpoint (re-bound): the bound J11 maps an evidence mention to another researcher"
  ) {
    val mB1 = mid("w1", 1, "B")
    val moved = Rebound(
      source.provenance,
      sp => {
        import sp.implicits._
        val z = rid("Z")
        source
          .rows(sp)
          .toDF()
          .withColumn(
            "researcherId",
            when(col("mentionId") === mB1, lit(z)).otherwise(col("researcherId"))
          )
          .as[MappingRow]
      }
    )
    val r = r4(baseRun, Bound(input, moved, Some(J11Snap)))
    assert(lineageFailures(r).isEmpty)
    val want = Set(EvRecordedMismatch, EvNotSupported, EvAuthorshipMissing)
    assertOnly(r, Map(key("A", "B", Y20) -> want, key("A", "B", All) -> want))
    // Only the w1 row of the all-years edge fails; its reference names it.
    val refs = perEdge(r)(key("A", "B", All))._3
    assertResult(1)(refs.size)
    assert(refs.head.startsWith(wid("w1") + " "), refs)
  }

  // ================================================================================================
  // Wrong window or year.

  test("R-07 wrong window/year (re-bound): the bound J09 gives a supporting work another year") {
    val moved = Works.map(w => if (w.name == "r4/w4") w.copy(year = Some(2021)) else w)
    val r = r4(baseRun, Bound(inputOf(spark, moved, pairs = pairs), source, Some(J11Snap)))
    assert(lineageFailures(r).isEmpty)
    assertOnly(
      r,
      Map(
        key("E", "F", Y20) -> Set(EvYearMismatch, EvOutsideWindow, EdFirst, EdLast),
        key("E", "F", All) -> Set(EvYearMismatch, EdFirst, EdLast)
      )
    )
  }

  test(
    "R-08 wrong window/year (re-sealed): recorded year, window bounds, contribution in the wrong window"
  ) {
    val ab20 = edgeId("A", "B", Y20)
    val dir = tampered("window")(
      EvidenceTable -> { df =>
        val cd = setWhere(
          df,
          edgeIs("C", "D", Y21) && col("mentionIdA") === Vector(
            mid("w3", 0, "C"),
            mid("w3", 1, "D")
          ).min &&
            col("mentionIdB") === Vector(mid("w3", 0, "C"), mid("w3", 1, "D")).max,
          "workYear" -> 2022
        )
        val ef = setWhere(cd, edgeIs("E", "F", All), "windowStart" -> 2019)
        // The 2021 contribution of A-B copied into the 2020-2020 window's edge.
        val moved = setWhere(
          ef.filter(edgeIs("A", "B", Y21)),
          lit(true),
          "window" -> Y20.id,
          "windowStart" -> 2020,
          "windowEnd" -> 2020,
          "edgeId" -> ab20
        )
        ef.unionByName(moved)
      },
      "coauthor-edges" -> { df =>
        setWhere(
          df,
          edgeIs("A", "B", Y20),
          "weight" -> 2L,
          "supportingWorkIds" -> array(lit(wid("w1")), lit(wid("w2"))),
          "lastYear" -> 2021
        )
      }
    )
    assertOnly(
      r4(dir),
      Map(
        key("C", "D", Y21) -> Set(EvYearMismatch),
        key("E", "F", All) -> Set(EvWindowMismatch),
        key("A", "B", Y20) -> Set(EvOutsideWindow)
      )
    )
  }

  // ================================================================================================
  // Adversarial evidence.

  test(
    "R-09 DEFECT-PROBE: an edge supported only by a work G4 excludes (integrity-rejected J08 pair) fails R4"
  ) {
    val ae = edgeId("A", "E", Y21)
    val (mA6, mE6) = (mid("w6", 0, "A"), mid("w6", 1, "E"))
    val dir = tampered("excluded-work")(
      "coauthor-edges" -> { df =>
        df.unionByName(
          setWhere(
            df.filter(edgeIs("A", "B", Y21)),
            lit(true),
            "researcherB" -> rid("E"),
            "edgeId" -> ae,
            "supportingWorkIds" -> array(lit(W6))
          )
        )
      },
      EvidenceTable -> { df =>
        df.unionByName(
          setWhere(
            df.filter(edgeIs("A", "B", Y21)),
            lit(true),
            (Seq[(String, Any)]("researcherB" -> rid("E"), "edgeId" -> ae, "workId" -> W6) ++
              ordered(mA6, rid("A"), mE6, rid("E"))): _*
          )
        )
      }
    )
    val r = r4(dir)
    val got = perEdge(r)
    assert(got.contains(key("A", "E", Y21)))
    assertResult(Failed, "an edge whose only supporting work is EXCLUDED by the policy")(
      got(key("A", "E", Y21))._1
    )
    assert(r.summary.status != Pass)
  }

  test(
    "R-10 adversarial rows: foreign J08 pair, self-pair, non-ACCEPTED mention, edge ID, endpoint order"
  ) {
    val (mA1, mB1, mU1) = (mid("w1", 0, "A"), mid("w1", 1, "B"), mid("w1", 2, "?U1"))
    val (mC3, mD3, mDx3) = (mid("w3", 0, "C"), mid("w3", 1, "D"), mid("w3", 2, "D~al"))
    val bc21 = edgeId("B", "C", Y21)
    val dir = tampered("adversarial")(
      EvidenceTable -> { df =>
        // (a) A-B 2021 (w2) names w1's A-B J08 pair, recorded researchers kept consistent.
        val a = setWhere(df, edgeIs("A", "B", Y21), ordered(mA1, rid("A"), mB1, rid("B")): _*)
        // (b) one C-D 2021 row (the C-D mention pair) re-pointed to the D-D~al self-pair.
        val cd = Vector(mC3, mD3)
        val b = setWhere(
          a,
          edgeIs("C", "D", Y21) && col("mentionIdA") === cd.min && col("mentionIdB") === cd.max,
          ordered(mD3, rid("D"), mDx3, rid("D")): _*
        )
        // (c) A-B 2020 (w1) through the UNRESOLVED mention, recorded as ACCEPTED to B.
        val c = setWhere(b, edgeIs("A", "B", Y20), ordered(mA1, rid("A"), mU1, rid("B")): _*)
        // (d) B-C 2020-2021 relabelled with the 2021 window's edge ID.
        setWhere(c, edgeIs("B", "C", All), "edgeId" -> bc21)
      },
      "coauthor-edges" -> { df =>
        val d = setWhere(df, edgeIs("B", "C", All), "edgeId" -> bc21)
        // (e) A-C 2020-2021 with its endpoints swapped (the edge ID kept).
        setWhere(d, edgeIs("A", "C", All), "researcherA" -> rid("C"), "researcherB" -> rid("A"))
      }
    )
    val keys = AllKeys - key("B", "C", All) + ((All.id, bc21))
    assertOnly(
      r4(dir),
      Map(
        key("A", "B", Y21) -> Set(EvJ08Missing, EvMappingMissing, EvMentionNotOnWork),
        key("C", "D", Y21) -> Set(EvNotSupported, EvSelfPair),
        key("A", "B", Y20) -> Set(EvNotSupported, EvNotAccepted, EvRecordedMismatch),
        (All.id, bc21) -> Set(EdIdMismatch),
        key("A", "C", All) -> Set(EdIdMismatch, EdOrder, EvEndpointMismatch, EvNotSupported)
      ),
      keys
    )
  }

  test(
    "R-11 duplicates: inflated weight with a repeated work, a duplicated row, an orphan evidence key"
  ) {
    val ef21 = edgeId("E", "F", Y21)
    val dir = tampered("duplicates")(
      "coauthor-edges" -> { df =>
        setWhere(
          df,
          edgeIs("A", "B", Y21),
          "weight" -> 2L,
          "supportingWorkIds" -> array(lit(wid("w2")), lit(wid("w2")))
        )
      },
      EvidenceTable -> { df =>
        val dup = df.unionByName(df.filter(edgeIs("E", "F", Y20)))
        val orphan = setWhere(
          df.filter(edgeIs("E", "F", Y20)),
          lit(true),
          "window" -> Y21.id,
          "windowStart" -> 2021,
          "windowEnd" -> 2021,
          "edgeId" -> ef21
        )
        dup.unionByName(orphan)
      }
    )
    val r = r4(dir)
    assertOnly(
      r,
      Map(
        key("A", "B", Y21) -> Set(EdDupContribution, EdWeight),
        key("E", "F", Y20) -> Set(EvDuplicate)
      ),
      orphans = 1L
    )
    val orphan = r.perEdge.filter(!col("edgePresent")).collect().toVector
    assertResult(Vector((Y21.id, ef21)))(
      orphan.map(x => (x.getAs[String]("window"), x.getAs[String]("edgeId")))
    )
    assert(Te1.strs(orphan.head, "reasons").contains(EvWithoutEdge))
    val v = r.summary.violations.find(_.category == EvWithoutEdge).get
    assert(v.affectedEdgeKeys.contains(Y21.id + " " + ef21), v)
  }

  // ================================================================================================
  // Zero edges, not-applicable runs, refusals and the CLI.

  private val ZeroWorks = Vector(Te1.work("r4z/w1", 2020, "A", "?U"), Te1.work("r4z/w2", 2020, "G"))
  private lazy val zeroInput = inputOf(spark, ZeroWorks)
  private lazy val zeroMapping = fixtureMapping(ZeroWorks)
  private lazy val zeroRun: JPath = {
    val r = ok(
      CollabGraph.build(
        spark,
        zeroInput,
        zeroMapping,
        config(Te1.runId(0x64a40002L), next("zcp").toString, Vector(Y20), Some(G4))
      )
    )
    try write(spark, r, next("zout"))
    finally r.release()
  }

  test("R-12 a zero-edge G4 run is never PASS; orphan evidence in it fails") {
    val r = r4(zeroRun, Bound.of(zeroInput, zeroMapping))
    assertResult(NoEdges)(r.summary.status)
    assert(!r.summary.passed)
    assertResult((0L, 0L, 0L, 0L))(
      (
        r.summary.totalEdges,
        r.summary.verifiedEdges,
        r.summary.evidenceRows,
        r.summary.orphanEvidenceKeys
      )
    )
    assert(r.summary.notes.exists(_.contains("zero exported edges")), r.summary.notes)
    assertResult(V3G4)((manifestOf(zeroRun) / "schemaVersion").str)
    // An evidence row with no edge, re-sealed into the zero-edge run.
    val zeroGraph = (manifestOf(zeroRun) / "graphRunId").str
    val ab = edgeId("A", "B", Y20)
    val dir = tampered("zero-orphan", from = zeroRun)(
      EvidenceTable -> { df =>
        val donor = ok(CollabOutputs.readVerified(spark, hadoopPath(baseRun)))(EvidenceTable)
          .filter(col("edgeId") === ab)
          .withColumn("graphRunId", lit(zeroGraph))
        df.unionByName(donor)
      }
    )
    val o = r4(dir, Bound.of(zeroInput, zeroMapping))
    assertResult(Fail)(o.summary.status)
    assertResult((0L, 1L))((o.summary.totalEdges, o.summary.orphanEvidenceKeys))
  }

  private lazy val fxRun: JPath = {
    val r = ok(
      CollabGraph.build(
        spark,
        zeroInput,
        zeroMapping,
        config(Te1.runId(0x64a40003L), next("fxcp").toString, Vector(Y20), None)
      )
    )
    try write(spark, r, next("fxout"))
    finally r.release()
  }

  test(
    "R-13 refusals: a pre-G4 revision has no evidence to verify; bound input without J08 pairs"
  ) {
    assertResult(V1)((manifestOf(fxRun) / "schemaVersion").str)
    def code(e: Either[CollabRefusal, _]) = e.fold(_.code, _ => "RIGHT")
    assertResult("R4_NOT_APPLICABLE")(
      code(
        CollabEdgeEvidenceVerifier.verify(
          spark,
          hadoopPath(fxRun),
          Bound.of(zeroInput, zeroMapping)
        )
      )
    )
    assertResult("R4_J08_PAIRS_UNAVAILABLE")(
      code(
        CollabEdgeEvidenceVerifier.verify(
          spark,
          hadoopPath(baseRun),
          good.copy(input = input.copy(pairs = None))
        )
      )
    )
    // A run readVerified refuses is never verified.
    val broken = copyTree(baseRun, next("broken").resolve("run"))
    rewriteManifest(broken)(m =>
      edit(m, List(BlockKey, "policy"), Some(scholarchain.domain.WireValue.WString(FX)))
    )
    assertResult(Malformed)(
      code(CollabEdgeEvidenceVerifier.verify(spark, hadoopPath(broken), good))
    )
  }

  private final class Opener(result: Either[CollabRefusal, Bound])
      extends CollabEdgeEvidenceVerifier.BoundOpener {
    def open(
        spark: SparkSession,
        args: Map[String, String]
    ): Either[CollabRefusal, (Bound, () => Unit)] = result.map(b => (b, () => ()))
  }

  test("R-14 CLI exit codes: 0 PASS, 1 FAIL and zero edges, 2 usage, 3 refusal") {
    def run(dir: JPath, opener: Opener, extra: String*): Int = {
      val lines = ArrayBuffer.empty[String]
      val argv = Vector("--graph-run", dir.toString, "--out", next("cli-out").toString) ++ extra
      CollabEdgeEvidenceVerifier.run(spark, argv.toArray, opener, l => lines += l)
    }
    val goodOpener = new Opener(Right(good))
    assertResult(0)(run(baseRun, goodOpener))
    val broken = tampered("cli-missing")(EvidenceTable -> (df => df.filter(!edgeIs("E", "F", Y20))))
    assertResult(1)(run(broken, goodOpener))
    assertResult(1)(run(zeroRun, new Opener(Right(Bound.of(zeroInput, zeroMapping)))))
    assertResult(2)(run(baseRun, goodOpener, "--max-listed", "x"))
    assertResult(2)(
      CollabEdgeEvidenceVerifier.run(
        spark,
        Array("--graph-run", baseRun.toString),
        goodOpener,
        _ => ()
      )
    )
    assertResult(3)(
      run(baseRun, new Opener(Left(CollabRefusal("MAPPING_SOURCE_REFUSED", "synthetic"))))
    )
    assertResult(3)(run(fxRun, new Opener(Right(Bound.of(zeroInput, zeroMapping)))))
  }
}
