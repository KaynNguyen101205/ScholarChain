package scholarchain.spark.collab

import java.nio.file.{Files, Path => JPath}

import org.apache.spark.sql.{Column, DataFrame}
import org.apache.spark.sql.functions._
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{IdHash, ResolutionUpstreamRole, WireJson, WireValue}
import scholarchain.domain.WireValue._
import scholarchain.spark.{ResolutionReader, ResolutionRunFixture}
import scholarchain.spark.ResolutionReader.ReaderBounds
import scholarchain.spark.ResolutionRunFixture.{Rid, Snapshot}
import scholarchain.spark.collab.CollabEdgeEvidenceVerifier._
import scholarchain.spark.collab.CollabTestSupport._
import scholarchain.spark.collab.G4Manifest.BlockKey
import scholarchain.spark.collab.IncompleteWorkPolicy._
import scholarchain.spark.collab.KnownGraph.{mentionId, workId, ResearcherOf}

/** SP-G4-1R (phase-06 integration-02, orchestrator record 09): feature tests of the repairs R1 to
  * R6 of the G4 policy, the v3-g4 manifest and the R4 verifier. Build variant `sparkAnalytics`,
  * Scala 2.12, `core212` only. SYNTHETIC fixtures; every expected value is a hand calculation
  * written next to its test.
  *
  * Fixture (work: year: mention rows), all mentions ACCEPTED to their letter:
  *   - y1: 2021: A, B, C with C's row dated 2020 (YEAR_MISMATCH). J08 pairs: A-B only. EXCLUDED by
  *     INCOMPLETE_INTEGRITY_REJECTED_MENTION alone (no rejected pair row).
  *   - y2: 2021: A, B, plus a dangling J08 row (A, a mention of no work). EXCLUDED by
  *     INCOMPLETE_INTEGRITY_REJECTED_PAIR alone.
  *   - y3: 2021: B, C. INCLUDED, COMPLETE: the only edge, B-C, in 2021-2021 and 2020-2021.
  *   - y4: 2021: no mention row. EXCLUDED by NO_AUTHOR_MENTIONS.
  *   - y5: two work rows (2020 and 2021, CONFLICTING_WORK): A, B (DANGLING_WORK). Not in
  *     work-inclusion; the verifier labels it WORK_ROW_INTEGRITY_REJECTED and
  *     INCOMPLETE_INTEGRITY_REJECTED_MENTION.
  *   - y6: 2021: A at position -1 (INVALID_POSITION), B, C; J08 pair B-C. EXCLUDED by
  *     INCOMPLETE_INTEGRITY_REJECTED_MENTION.
  * Candidates: y1 A-B, y2 A-B, y6 B-C on excluded works (3); y3 B-C kept (1). Works: complete 1
  * (y3), incomplete 0. Edges 2, evidence rows 2.
  */
class G4RepairSpec extends AnyFunSuite with LocalSparkSuite {

  private lazy val dir = freshDir("g4r")
  private var counter = 0
  private def fresh(name: String): JPath = {
    counter += 1
    dir.resolve(name + "-" + counter)
  }

  private val Up = KnownGraph.UpstreamRunId
  private def w(name: String, year: Int = 2021): WorkIn =
    WorkIn(workId(name), Some(year), "DBLP", "synthetic/" + name, Up, KnownGraph.UpstreamPolicy)
  private def m(work: String, pos: Int, raw: String, year: Int = 2021, at: Int = -99): MentionIn =
    MentionIn(
      workId(work),
      mentionId(work, pos, raw),
      if (at == -99) pos else at,
      Some(year),
      "synthetic/" + work,
      Up
    )
  private def pair(work: String, a: (Int, String), b: (Int, String)): MentionPairIn = {
    val x = mentionId(work, a._1, a._2)
    val y = mentionId(work, b._1, b._2)
    MentionPairIn(workId(work), if (x < y) x else y, if (x < y) y else x, Some(2021))
  }

  private val FxWorks = Vector(w("y1"), w("y2"), w("y3"), w("y4"), w("y5", 2020), w("y5"), w("y6"))
  private val FxMentions = Vector(
    m("y1", 0, "A"),
    m("y1", 1, "B"),
    m("y1", 2, "C", year = 2020),
    m("y2", 0, "A"),
    m("y2", 1, "B"),
    m("y3", 0, "B"),
    m("y3", 1, "C"),
    m("y5", 0, "A"),
    m("y5", 1, "B"),
    m("y6", 0, "A", at = -1),
    m("y6", 1, "B"),
    m("y6", 2, "C")
  )
  private val FxPairs = Vector(
    pair("y1", 0 -> "A", 1 -> "B"),
    pair("y2", 0 -> "A", 1 -> "B"),
    MentionPairIn(workId("y2"), mentionId("y2", 0, "A"), mentionId("yzz", 0, "H"), Some(2021)),
    pair("y3", 0 -> "B", 1 -> "C"),
    pair("y6", 1 -> "B", 2 -> "C")
  )
  private val FxMapping: Vector[MappingRow] = FxMentions.map { x =>
    val letter = Vector("A", "B", "C").find(l => x.mentionId == mentionIdOfRow(x, l)).get
    MappingRow(x.mentionId, x.workId, "ACCEPTED", Some(ResearcherOf(letter)))
  }
  private def mentionIdOfRow(x: MentionIn, letter: String): String = {
    val name = KnownGraph.workName(x.workId)
    (0 to 2).map(i => mentionId(name, i, letter)).find(_ == x.mentionId).getOrElse("")
  }

  private def fxInput = KnownGraph.input(spark, FxWorks, FxMentions, Some(FxPairs))

  /** For FX-COMPLETE-WORK-1 runs: without y2's dangling J08 row (FX fails its own pair cross-check
    * invariant on an integrity-rejected pair row, pre-existing behavior outside this order).
    */
  private def fxCleanInput =
    KnownGraph.input(
      spark,
      FxWorks,
      FxMentions,
      Some(FxPairs.filterNot(_.mentionIdB == mentionId("yzz", 0, "H")))
    )
  private def fxMapping(rows: Vector[MappingRow] = FxMapping) = KnownGraph.mapping(rows)

  private def cfg(id: String, policy: Option[String]): CollabConfig =
    KnownGraph
      .config(id, fresh("cp").toString)
      .copy(incompleteWorkPolicy = policy)

  private lazy val honest: CollabResult = {
    val r = ok(
      CollabGraph.build(
        spark,
        fxInput,
        fxMapping(),
        cfg("run-0000000000000000000000000006b001", Some(G4ResolvedPairs))
      )
    )
    assert(r.invariantsPassed, r.invariants.filterNot(_.passed).mkString("\n"))
    r
  }

  private def publish(r: CollabResult, name: String): JPath = {
    val out = fresh(name)
    val written = ok(CollabOutputs.write(spark, r, hadoopPath(out), Vector.empty))
    assertResult("COMPLETE")(written.status)
    out.resolve("run=" + r.config.graphRunId)
  }

  private lazy val honestRun: JPath = publish(honest, "honest")

  /** The honest result with tables replaced, published by the unchanged writer. */
  private def forged(edits: (String, DataFrame => DataFrame)*): CollabResult = {
    val r = honest
    val byName = edits.toMap
    new CollabResult(
      r.config,
      r.input,
      r.mapping,
      r.evidenceClass,
      r.tables.map(t => byName.get(t.name).fold(t)(f => t.copy(frame = f(t.frame)))),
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

  private def bound(rows: Vector[MappingRow] = FxMapping): Bound =
    Bound.of(fxInput, fxMapping(rows))

  private def verifyRun(run: JPath, b: Bound = bound()): Result =
    ok(CollabEdgeEvidenceVerifier.verify(spark, hadoopPath(run), b))

  private def edgeIs(window: String, a: String, b: String): Column =
    col("window") === lit(window) && col("researcherA") === lit(ResearcherOf(a)) &&
      col("researcherB") === lit(ResearcherOf(b))

  private def key(window: String, a: String, b: String): String = {
    val Array(s, e) = window.split("-").map(_.toInt)
    window + " " + CollabGraph.edgeIdOf(ResearcherOf(a), ResearcherOf(b), s, e)
  }

  /** (window edgeId) -> (status, reasons) of every present edge. */
  private def perEdge(r: Result): Map[String, (String, Vector[String])] =
    rows(r.perEdge.filter(col("edgePresent"))).map { e =>
      (e.getAs[String]("window") + " " + e.getAs[String]("edgeId")) ->
        ((e.getAs[String]("status"), strings(e, "reasons").sorted))
    }.toMap

  /** An edge row and its one evidence row, copied from B-C in `window` and re-pointed. */
  private def addEdge(window: String, a: String, b: String, work: String)(
      edges: DataFrame
  ): DataFrame = {
    val Array(s, e) = window.split("-").map(_.toInt)
    edges.unionByName(
      edges
        .filter(edgeIs(window, "B", "C"))
        .withColumn("researcherA", lit(ResearcherOf(a)))
        .withColumn("researcherB", lit(ResearcherOf(b)))
        .withColumn("edgeId", lit(CollabGraph.edgeIdOf(ResearcherOf(a), ResearcherOf(b), s, e)))
        .withColumn("supportingWorkIds", array(lit(workId(work))))
    )
  }
  private def addEvidence(
      window: String,
      a: (String, String),
      b: (String, String),
      work: String
  )(ev: DataFrame): DataFrame = {
    val Array(s, e) = window.split("-").map(_.toInt)
    val ((ma, la), (mb, lb)) = if (a._1 < b._1) (a, b) else (b, a)
    ev.unionByName(
      ev.filter(edgeIs(window, "B", "C"))
        .withColumn("researcherA", lit(ResearcherOf(Vector(a._2, b._2).min)))
        .withColumn("researcherB", lit(ResearcherOf(Vector(a._2, b._2).max)))
        .withColumn(
          "edgeId",
          lit(
            CollabGraph.edgeIdOf(
              ResearcherOf(Vector(a._2, b._2).min),
              ResearcherOf(Vector(a._2, b._2).max),
              s,
              e
            )
          )
        )
        .withColumn("workId", lit(workId(work)))
        .withColumn("mentionIdA", lit(ma))
        .withColumn("mentionIdB", lit(mb))
        .withColumn("researcherIdA", lit(ResearcherOf(la)))
        .withColumn("researcherIdB", lit(ResearcherOf(lb)))
    )
  }

  private def verified(run: JPath): String =
    CollabOutputs.readVerified(spark, hadoopPath(run)).fold(_.code, _ => "VERIFIED")

  // ---- manifest editing (order-preserving; test-only) ---------------------------------------------

  private def manifestOf(run: JPath): WireValue =
    ok(
      WireJson.parse(
        new String(Files.readAllBytes(run.resolve(CollabOutputs.ManifestFileName)), "UTF-8")
      )
    )

  private def edit(v: WireValue, path: List[String], value: Option[WireValue]): WireValue =
    (v, path) match {
      case (WObject(fs), k :: Nil) =>
        value match {
          case Some(x) if fs.exists(_._1 == k) =>
            WObject(fs.map { case (kk, vv) => if (kk == k) kk -> x else kk -> vv })
          case Some(x) => WObject(fs :+ (k -> x))
          case None    => WObject(fs.filterNot(_._1 == k))
        }
      case (WObject(fs), k :: rest) =>
        WObject(fs.map { case (kk, vv) => if (kk == k) kk -> edit(vv, rest, value) else kk -> vv })
      case _ => v
    }
  private def set(path: String*)(x: WireValue)(v: WireValue): WireValue =
    edit(v, path.toList, Some(x))
  private def drop(path: String*)(v: WireValue): WireValue = edit(v, path.toList, None)
  private def dropOutputs(tables: String*)(v: WireValue): WireValue =
    v match {
      case WObject(fs) =>
        WObject(fs.map {
          case ("outputs", WArray(items)) =>
            "outputs" -> WArray(items.filterNot {
              case WObject(o) =>
                o.exists(kv =>
                  kv._1 == "table" && tables.contains(kv._2 match {
                    case WString(t) => t
                    case _          => ""
                  })
                )
              case _ => false
            })
          case other => other
        })
      case other => other
    }
  private def num(v: WireValue, path: String*): Long =
    path.foldLeft(v) {
      case (WObject(fs), k) => fs.find(_._1 == k).map(_._2).getOrElse(WNull)
      case (_, _)           => WNull
    } match {
      case WNumber(t) => t.toLong
      case other      => fail("not a number: " + other)
    }
  private def str(v: WireValue, path: String*): WireValue =
    path.foldLeft(v) {
      case (WObject(fs), k) => fs.find(_._1 == k).map(_._2).getOrElse(WNull)
      case (_, _)           => WNull
    }

  /** A copy of `run` with its manifest rewritten by `fs` (left to right). */
  private def tampered(run: JPath, name: String)(fs: (WireValue => WireValue)*): JPath = {
    val copy = fresh("tamper-" + name)
    G4ResolvedPairsSpec.copyTree(run, copy)
    Files.deleteIfExists(copy.resolve("." + CollabOutputs.ManifestFileName + ".crc"))
    val edited = fs.foldLeft(manifestOf(run))((v, f) => f(v))
    Files.write(
      copy.resolve(CollabOutputs.ManifestFileName),
      WireJson.render(edited).getBytes("UTF-8")
    )
    copy
  }

  private def deleteTree(p: JPath): Unit = {
    val s = Files.walk(p)
    try {
      val all = scala.collection.JavaConverters.asScalaIterator(s.iterator()).toVector
      all.reverse.foreach(Files.delete)
    } finally s.close()
  }

  private val Excluded = EvidenceWorkExcludedByPolicy

  // ================================================================================================
  // R1: the verifier re-derives the policy's work-level exclusions.

  test("R1 positive: the re-derived exclusions equal the producer's work-inclusion; PASS") {
    val r = verifyRun(honestRun)
    assertResult(StatusPass, r.summary.render.mkString("\n"))(r.summary.status)
    assertResult((2L, 2L, 2L, 0L))(
      (
        r.summary.totalEdges,
        r.summary.verifiedEdges,
        r.summary.evidenceRows,
        r.summary.failingEvidenceRows
      )
    )
    assertResult(0L)(r.failingEvidence.count())
    val derived = rows(CollabEdgeEvidenceVerifier.policyWorks(fxInput)).map { x =>
      KnownGraph.workName(x.getAs[String]("workId")) ->
        ((x.getAs[Boolean]("policyIncluded"), strings(x, "policyExclusionReasons")))
    }.toMap
    // Hand calculation (fixture comment).
    assertResult(
      Map(
        "y1" -> ((false, Vector(ExclusionIntegrityMention))),
        "y2" -> ((false, Vector(ExclusionIntegrityPair))),
        "y3" -> ((true, Vector.empty[String])),
        "y4" -> ((false, Vector(ExclusionNoMentions))),
        "y5" -> ((false, Vector(WorkRowRejected, ExclusionIntegrityMention))),
        "y6" -> ((false, Vector(ExclusionIntegrityMention)))
      )
    )(derived)
    // The producer agrees on every work it lists (y5's rows are rejected-records, not listed).
    val produced = rows(honest.table("work-inclusion")).map { x =>
      KnownGraph.workName(x.getAs[String]("workId")) ->
        ((x.getAs[String]("status") == "INCLUDED", strings(x, "exclusionReasons")))
    }.toMap
    assertResult(Set("y1", "y2", "y3", "y4", "y6"))(produced.keySet)
    produced.foreach { case (k, v) => assertResult(derived(k), k)(v) }
    assertResult(3L)(honest.count("g4.mentionPairs." + PairOnExcludedWork))
  }

  test(
    "R1 negative: evidence citing a work excluded for a rejected mention row, a rejected J08 " +
      "pair row or no author mentions fails with EVIDENCE_WORK_EXCLUDED_BY_POLICY"
  ) {
    val run = publish(
      forged(
        "coauthor-edges" -> (addEdge("2021-2021", "A", "B", "y1") _)
          .andThen(addEdge("2020-2021", "A", "B", "y2"))
          .andThen(addEdge("2021-2021", "A", "C", "y4")),
        EvidenceTable -> (addEvidence(
          "2021-2021",
          mentionId("y1", 0, "A") -> "A",
          mentionId("y1", 1, "B") -> "B",
          "y1"
        ) _)
          .andThen(
            addEvidence(
              "2020-2021",
              mentionId("y2", 0, "A") -> "A",
              mentionId("y2", 1, "B") -> "B",
              "y2"
            )
          )
          .andThen(
            addEvidence(
              "2021-2021",
              mentionId("y4", 0, "A") -> "A",
              mentionId("y4", 1, "C") -> "C",
              "y4"
            )
          )
      ),
      "excluded"
    )
    val r = verifyRun(run)
    val got = perEdge(r)
    // y1 and y2: every J09 fact holds except that the policy EXCLUDES the work, so the work has no
    // policy year (year and window checks, edge first/last year), no J08 pair on an included work
    // and no canonical authorship. Before R1 both edges VERIFIED.
    val onExcluded = Vector(
      EdgeFirstYearMismatch,
      EdgeLastYearMismatch,
      EvidenceAuthorshipMissing,
      EvidenceJ08PairMissing,
      Excluded,
      EvidenceWorkOutsideWindow,
      EvidenceWorkYearMismatch
    ).sorted
    assertResult((EdgeFailed, onExcluded), "rejected mention row")(
      got(key("2021-2021", "A", "B"))
    )
    assertResult((EdgeFailed, onExcluded), "rejected J08 pair row")(
      got(key("2020-2021", "A", "B"))
    )
    val noMentions = got(key("2021-2021", "A", "C"))
    assertResult(EdgeFailed)(noMentions._1)
    assert(noMentions._2.contains(Excluded), noMentions)
    assertResult((EdgeVerified, Vector.empty[String]))(got(key("2021-2021", "B", "C")))
    assertResult((EdgeVerified, Vector.empty[String]))(got(key("2020-2021", "B", "C")))
    assertResult(StatusFail)(r.summary.status)
    assertResult(Some(3L))(r.summary.violations.find(_.category == Excluded).map(_.edges))
    // The failing-evidence table names each excluded work's re-derived reason.
    val byWork = rows(r.failingEvidence).map { x =>
      KnownGraph.workName(x.getAs[String]("workId")) -> strings(x, "workPolicyExclusionReasons")
    }.toMap
    assertResult(
      Map(
        "y1" -> Vector(ExclusionIntegrityMention),
        "y2" -> Vector(ExclusionIntegrityPair),
        "y4" -> Vector(ExclusionNoMentions)
      )
    )(byWork)
  }

  // ================================================================================================
  // R2: every failing evidence reference is preserved, distributed.

  test("R2: all failing evidence rows, with exact reasons, in the failing-evidence table") {
    // 11 fabricated rows on B-C 2021 (y3): the real B mention paired with a mention Q_i that is no
    // J09 mention. Hand calculation per row: J08 pair missing, Q_i not on the work, no mapping for
    // Q_i (missing, so not ACCEPTED and not the recorded researcher), and the bound researchers
    // (B and none) do not support the edge's B-C endpoints. The real row still verifies.
    val realB = mentionId("y3", 0, "B")
    val fakes = (0 until 11).map(i => mentionId("y3", 10 + i, "Q")).toVector
    val run = publish(
      forged(EvidenceTable -> { ev =>
        fakes.foldLeft(ev) { (d, q) =>
          addEvidence("2021-2021", realB -> "B", q -> "C", "y3")(ev)
            .filter(col("mentionIdA") === lit(Vector(realB, q).min))
            .filter(col("mentionIdB") === lit(Vector(realB, q).max))
            .unionByName(d)
        }
      }),
      "many"
    )
    val r = verifyRun(run)
    val want = Vector(
      EvidenceEndpointNotSupported,
      EvidenceJ08PairMissing,
      EvidenceMappingMissing,
      EvidenceMappingNotAccepted,
      EvidenceMentionNotOnWork,
      EvidenceRecordedMappingMismatch
    ).sorted
    val bc = key("2021-2021", "B", "C")
    val edge = rows(
      r.perEdge.filter(concat_ws(" ", col("window"), col("edgeId")) === lit(bc))
    ).head
    assertResult(11L)(long(edge, "failingEvidenceRows"))
    assertResult(MaxRefsPerEdge)(strings(edge, "failingEvidenceRefs").size)
    val table = rows(r.failingEvidence)
    assertResult(11)(table.size)
    assertResult(11L)(r.summary.failingEvidenceRows)
    val refs = fakes.map { q =>
      val (a, b) = if (realB < q) (realB, q) else (q, realB)
      workId("y3") + " " + a + " " + b
    }.toSet
    assertResult(refs)(table.map(_.getAs[String]("evidenceRef")).toSet)
    table.foreach { x =>
      assertResult(want, x.getAs[String]("evidenceRef"))(strings(x, "rowReasons"))
      assertResult(bc)(x.getAs[String]("window") + " " + x.getAs[String]("edgeId"))
      assert(x.getAs[Boolean]("edgePresent"))
      assertResult(Vector.empty[String])(strings(x, "workPolicyExclusionReasons"))
    }
    // The preview is a subset of the complete table, with the same reasons.
    val full = table
      .map(x => x.getAs[String]("evidenceRef") + ": " + strings(x, "rowReasons").mkString(","))
      .toSet
    strings(edge, "failingEvidenceRefs").foreach { p =>
      val (ref, reasons) = p.splitAt(p.indexOf(": "))
      assert(full.exists(_.startsWith(ref + ": ")), p)
      assertResult(want)(reasons.drop(2).split(",").toVector.sorted)
    }
    // Written: the table holds every row; the summary records the table and its row count.
    val out = fresh("r2-out")
    val (path, _) = ok(CollabEdgeEvidenceVerifier.write(spark, r, hadoopPath(out)))
    val back = spark.read.parquet(out.resolve(FailingEvidenceTable).toString)
    assertResult(11L)(back.count())
    assertResult(refs)(rows(back).map(_.getAs[String]("evidenceRef")).toSet)
    val summary =
      ok(WireJson.parse(new String(Files.readAllBytes(out.resolve(SummaryFileName)), "UTF-8")))
    assertResult(WString(FailingEvidenceTable))(str(summary, "failingEvidence", "table"))
    assertResult(11L)(num(summary, "failingEvidence", "rows"))
    assert(path.toString.endsWith(SummaryFileName))
  }

  // ================================================================================================
  // R3: the J11 completion is pinned by content.

  private def j11Run(
      name: String,
      upstreams: Vector[scholarchain.domain.RrcUpstream] => Vector[
        scholarchain.domain.RrcUpstream
      ] = identity
  ): ResolutionRunFixture.Written = {
    import ResolutionMappingSourceSpec._
    ResolutionRunFixture.write(
      fresh(name),
      files = filesWith(defaultAuthorshipFiles),
      policySha256 = MentionMapping.ProductionPolicySha256,
      upstreams = upstreams(upstreamsBoundTo(KgBinding)),
      evidenceClass = "REAL_SAMPLE_DERIVED"
    )
  }

  private def projected(
      w: ResolutionRunFixture.Written,
      input: CollabInput
  ): ResolutionMappingSource = {
    import ResolutionMappingSourceSpec._
    val opened = ok(
      ResolutionMappingSource.fromReader(
        ResolutionReader
          .openWith(spark, w.runDir, Rid, Snapshot, ProductionSet, ReaderBounds.Production),
        Some(KgBinding)
      )
    )
    ok(ResolutionMappingSource.project(spark, opened, input))
  }

  private def withUpstream(role: ResolutionUpstreamRole, sha: String)(
      us: Vector[scholarchain.domain.RrcUpstream]
  ): Vector[scholarchain.domain.RrcUpstream] =
    us.map(u => if (u.role == role) u.copy(completionSha256 = sha) else u)

  test(
    "R3: the J11 completion SHA-256 is recorded, compared by the verifier, and a content " +
      "mismatch with identical run identity fails as a lineage failure"
  ) {
    import ResolutionMappingSourceSpec._
    val works = ResolutionMappingSourceSpec.Works
    val input = KnownGraph.inputOf(spark, works)
    val run1 = j11Run("j11")
    val fileSha = "sha256:" + IdHash.hex(IdHash.sha256(Files.readAllBytes(run1.completionPath)))
    val dblpStated = upstreamsBoundTo(KgBinding)
      .find(_.role == ResolutionUpstreamRole.DblpExtract)
      .get
      .completionSha256
    val source = projected(run1, input)
    try {
      // The reader keeps the SHA-256 of exactly the completion bytes it validated.
      assertResult(fileSha)(source.validated.completionSha256)
      assertResult(ResolutionRunFixture.sha(run1.completionBytes))(fileSha)
      val r = ok(
        CollabGraph.build(
          spark,
          input,
          source,
          cfg("run-0000000000000000000000000006b0a1", Some(G4ResolvedPairs))
        )
      )
      assert(r.invariantsPassed)
      assertResult(Some(fileSha))(r.lineage.get.resolutionCompletionSha256)
      assertResult(Some(dblpStated))(r.lineage.get.dblpExtractCompletionSha256)
      val run = publish(r, "j11-graph")
      val lin = str(manifestOf(run), BlockKey, "evidence", "lineage")
      assertResult(WString(fileSha))(str(lin, "resolutionCompletionSha256"))
      assertResult(WString(dblpStated))(str(lin, "dblpExtractCompletionSha256"))
      val pass = ok(
        CollabEdgeEvidenceVerifier.verify(spark, hadoopPath(run), Bound.of(input, source))
      )
      assertResult(StatusPass, pass.summary.render.mkString("\n"))(pass.summary.status)
      assertResult(Vector("j11.completionSha256", "dblpExtract.completionSha256"))(
        pass.summary.contentLineage.map(_.field)
      )
      assert(pass.summary.contentLineage.forall(_.passed))

      // Same run ID, snapshot, policy and DBLP binding; another completion (a SOURCE_NORMALIZE
      // upstream SHA differs): every identity role and every edge pass, the content pin fails.
      def against(w: ResolutionRunFixture.Written): Summary = {
        val other = projected(w, input)
        try
          ok(
            CollabEdgeEvidenceVerifier.verify(spark, hadoopPath(run), Bound.of(input, other))
          ).summary
        finally other.release()
      }
      val s1 = against(
        j11Run(
          "j11-other-content",
          withUpstream(ResolutionUpstreamRole.SourceNormalize, IdHash.textHash("other SN"))
        )
      )
      assert(s1.lineage.forall(_.passed), s1.render.mkString("\n"))
      assertResult((9L, 9L))((s1.totalEdges, s1.verifiedEdges))
      assertResult(Set("j11.completionSha256"))(
        s1.contentLineage.filterNot(_.passed).map(_.field).toSet
      )
      assertResult(StatusFail)(s1.status)
      assert(s1.notes.exists(_.startsWith("lineage content mismatch")), s1.notes)
      // The DBLP_EXTRACT completion the J11 run states differs: both pins fail.
      val s2 = against(
        j11Run(
          "j11-other-dblp",
          withUpstream(ResolutionUpstreamRole.DblpExtract, IdHash.textHash("other DBLP"))
        )
      )
      assert(s2.lineage.forall(_.passed))
      assertResult(Set("j11.completionSha256", "dblpExtract.completionSha256"))(
        s2.contentLineage.filterNot(_.passed).map(_.field).toSet
      )
      assertResult(StatusFail)(s2.status)
      // A mapping without a completion (not a ResolutionMappingSource) fails closed.
      val stub = verifyRunWith(
        run,
        Bound(input, KnownGraph.mapping(source.rows(spark).collect().toVector), Some(Snapshot))
      )
      assert(stub.contentLineage.exists(c => !c.passed && c.bound.isEmpty))
      assertResult(StatusFail)(stub.status)
      // readVerified: a pin removed or blanked while the J11 snapshot stays, or malformed.
      Vector(
        "pin null" -> set(BlockKey, "evidence", "lineage", "resolutionCompletionSha256")(WNull) _,
        "pin missing" -> drop(BlockKey, "evidence", "lineage", "dblpExtractCompletionSha256") _,
        "pin malformed" -> set(BlockKey, "evidence", "lineage", "resolutionCompletionSha256")(
          WString("sha256:XYZ")
        ) _
      ).foreach { case (name, f) =>
        assertResult(CollabRefusal.VerifyManifestMalformed, name)(verified(tampered(run, name)(f)))
      }
    } finally source.release()
  }

  private def verifyRunWith(run: JPath, b: Bound): Summary =
    ok(CollabEdgeEvidenceVerifier.verify(spark, hadoopPath(run), b)).summary

  test("R3: a fixture-mapping G4 run records null pins and they pass against a fixture bound") {
    val lin = str(manifestOf(honestRun), BlockKey, "evidence", "lineage")
    assertResult(WNull)(str(lin, "resolutionCompletionSha256"))
    assertResult(WNull)(str(lin, "dblpExtractCompletionSha256"))
    val s = verifyRun(honestRun).summary
    assert(s.contentLineage.forall(c => c.passed && c.recorded.isEmpty && c.bound.isEmpty))
  }

  // ================================================================================================
  // R4: pre-G4 revisions refuse G4 relabels; historical manifests unchanged.

  private lazy val fxRun: JPath = publish(
    ok(
      CollabGraph.build(
        spark,
        fxCleanInput,
        fxMapping(),
        cfg("run-0000000000000000000000000006b002", None)
      )
    ),
    "fx"
  )

  test("R4: a G4 run relabelled v0, v1 or v2 with its block removed is refused") {
    val malformed = CollabRefusal.VerifyManifestMalformed
    val noBlock = drop(BlockKey) _
    val g4Tables = dropOutputs(EvidenceTable, CandidateTable) _
    def rev(v: String) = set("schemaVersion")(WString(v)) _
    val fxRule = set("scope", "incompleteWorkRule")(WString(FixtureCompleteWork1)) _
    Vector(
      "v1, G4 rule, no G4 outputs" -> Seq(
        rev(CollabOutputs.ManifestSchemaVersion),
        noBlock,
        g4Tables
      ),
      "v1, FX rule, G4 outputs" -> Seq(rev(CollabOutputs.ManifestSchemaVersion), noBlock, fxRule),
      "v0, G4 rule" -> Seq(rev(CollabOutputs.ManifestSchemaVersionV0), noBlock),
      "v0, FX rule, G4 outputs" -> Seq(rev(CollabOutputs.ManifestSchemaVersionV0), noBlock, fxRule),
      "v0, no rule, G4 outputs" -> Seq(
        rev(CollabOutputs.ManifestSchemaVersionV0),
        noBlock,
        drop("scope", "incompleteWorkRule") _
      ),
      "v2, G4 rule" -> Seq(rev(CollabOutputs.ManifestSchemaVersionV2), noBlock),
      "v1, rule not a string" -> Seq(
        rev(CollabOutputs.ManifestSchemaVersion),
        noBlock,
        g4Tables,
        set("scope", "incompleteWorkRule")(WNumber("1")) _
      )
    ).foreach { case (name, fs) =>
      assertResult(malformed, name)(verified(tampered(honestRun, "r4")(fs: _*)))
    }
    // What remains accepted (CR-6 F3; unsigned manifest): an unknown or absent revision with the
    // block removed, and a fully consistent downgrade (FX rule, G4 tables removed with their
    // files). The R4 verifier refuses such a run as R4_NOT_APPLICABLE.
    assertResult("VERIFIED")(
      verified(tampered(honestRun, "v9")(rev("collab-graph-run-manifest-v9"), noBlock))
    )
    assertResult("VERIFIED")(verified(tampered(honestRun, "norev")(drop("schemaVersion"), noBlock)))
    val full = tampered(honestRun, "full-downgrade")(
      rev(CollabOutputs.ManifestSchemaVersion),
      noBlock,
      fxRule,
      g4Tables
    )
    deleteTree(full.resolve(EvidenceTable))
    deleteTree(full.resolve(CandidateTable))
    assertResult("VERIFIED")(verified(full))
    assertResult(Left(RefusalNotApplicable))(
      CollabEdgeEvidenceVerifier.verify(spark, hadoopPath(full), bound()).left.map(_.code)
    )
  }

  test("R4: historical FX manifests keep verifying (v1, v1 as v0, v0 FX-COMPLETE-WORK-0)") {
    assertResult(CollabOutputs.ManifestSchemaVersion)(
      str(manifestOf(fxRun), "schemaVersion") match {
        case WString(v) => v
        case other      => other.toString
      }
    )
    def rev(v: String) = set("schemaVersion")(WString(v)) _
    assertResult("VERIFIED")(verified(fxRun))
    assertResult("VERIFIED")(
      verified(tampered(fxRun, "as-v0")(rev(CollabOutputs.ManifestSchemaVersionV0)))
    )
    // The label of the historical local-prep v0 runs 60680 to 60683.
    assertResult("VERIFIED")(
      verified(
        tampered(fxRun, "v0-fx0")(
          rev(CollabOutputs.ManifestSchemaVersionV0),
          set("scope", "incompleteWorkRule")(WString("FX-COMPLETE-WORK-0"))
        )
      )
    )
    assertResult("VERIFIED")(
      verified(
        tampered(fxRun, "v0-norule")(
          rev(CollabOutputs.ManifestSchemaVersionV0),
          drop("scope", "incompleteWorkRule")
        )
      )
    )
    // v1 was never written under FX-COMPLETE-WORK-0, nor under G4.
    assertResult(CollabRefusal.VerifyManifestMalformed)(
      verified(
        tampered(fxRun, "v1-fx0")(set("scope", "incompleteWorkRule")(WString("FX-COMPLETE-WORK-0")))
      )
    )
    assertResult(CollabRefusal.VerifyManifestMalformed)(
      verified(
        tampered(fxRun, "v1-g4")(set("scope", "incompleteWorkRule")(WString(G4ResolvedPairs)))
      )
    )
  }

  // ================================================================================================
  // R5: readVerified cross-checks the table-confirmable v3-g4 counts.

  test(
    "R5: v3-g4 counts that a verified table recounts must equal it (VERIFY_ROW_COUNT_MISMATCH)"
  ) {
    val m0 = manifestOf(honestRun)
    def c(k: String): Long = num(m0, BlockKey, "counts", k)
    // Hand calculation: candidates 4 (3 on excluded works, 1 kept); works complete 1, incomplete 0.
    assertResult((4L, 3L, 0L, 0L, 1L, 1L, 0L))(
      (
        c("mentionPairCandidates"),
        c("pairsOnExcludedWorks"),
        c("pairsExcludedUnresolvedEndpoint"),
        c("pairsExcludedCanonicalSelfPair"),
        c("pairsKept"),
        c("worksComplete"),
        c("worksIncomplete")
      )
    )
    def setCount(k: String, n: Long) = set(BlockKey, "counts", k)(WNumber(n.toString)) _
    val mismatch = CollabRefusal.VerifyRowCountMismatch
    assertResult("VERIFIED")(verified(tampered(honestRun, "r5-identity")()))
    Vector(
      "worksComplete + 1" -> Seq(setCount("worksComplete", 2L)),
      "worksIncomplete + 1" -> Seq(setCount("worksIncomplete", 1L)),
      // The reconciliation still holds: one candidate moved between two statuses.
      "status moved" -> Seq(
        setCount("pairsOnExcludedWorks", 2L),
        setCount("pairsExcludedCanonicalSelfPair", 1L)
      ),
      "candidates + 1 with on-excluded + 1" -> Seq(
        setCount("mentionPairCandidates", 5L),
        setCount("pairsOnExcludedWorks", 4L)
      )
    ).foreach { case (name, fs) =>
      assertResult(mismatch, name)(verified(tampered(honestRun, "r5")(fs: _*)))
    }
  }

  // ================================================================================================
  // R6: the NITs.

  test("R6: the G4 researcher summary says distinct resolved coauthors; FX text is unchanged") {
    def text(r: CollabResult): String =
      rows(
        r.table("semantic-summaries")
          .filter(
            col("subjectKind") === "RESEARCHER_WINDOW" && col("subjectId") === ResearcherOf("B") &&
              col("window") === "2021-2021"
          )
      ).head.getAs[String]("text")
    val g4 = text(honest)
    assert(g4.contains("1 distinct resolved coauthors (C)"), g4)
    assert(!g4.contains("distinct coauthors (C)"), g4)
    val fx = ok(
      CollabGraph.build(
        spark,
        fxCleanInput,
        fxMapping(),
        cfg("run-0000000000000000000000000006b003", None)
      )
    )
    try {
      val t = text(fx)
      assert(t.contains("distinct coauthors (C)") && !t.contains("resolved"), t)
    } finally fx.release()
  }

  test(
    "R6: exactly one DISTINCT J11 mapping per mention: identical duplicates pass, two different " +
      "rows are EVIDENCE_MAPPING_AMBIGUOUS"
  ) {
    val b3 = mentionId("y3", 0, "B")
    val row = FxMapping.find(_.mentionId == b3).get
    val dup = verifyRun(honestRun, bound(FxMapping :+ row))
    assertResult(StatusPass, dup.summary.render.mkString("\n"))(dup.summary.status)
    val two =
      verifyRun(honestRun, bound(FxMapping :+ row.copy(researcherId = Some(ResearcherOf("G")))))
    val got = perEdge(two)
    Vector("2021-2021", "2020-2021").foreach { win =>
      val (status, reasons) = got(key(win, "B", "C"))
      assertResult(EdgeFailed)(status)
      assert(reasons.contains(EvidenceMappingAmbiguous), reasons)
    }
  }
}
