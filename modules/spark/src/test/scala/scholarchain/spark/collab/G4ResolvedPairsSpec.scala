package scholarchain.spark.collab

import org.apache.spark.sql.{Dataset, SparkSession}
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{WireJson, WireValue}
import scholarchain.domain.WireValue._
import scholarchain.spark.{ResolutionReader, ResolutionRunFixture}
import scholarchain.spark.ResolutionReader.ReaderBounds
import scholarchain.spark.ResolutionRunFixture.{Rid, Snapshot}
import scholarchain.spark.collab.CollabGraphJob.Usage
import scholarchain.spark.collab.CollabTestSupport._
import scholarchain.spark.collab.IncompleteWorkPolicy._
import scholarchain.spark.collab.KnownGraph.{mentionId, workId, ResearcherOf}

/** SP-G4-1: the owner's real-input policy G4-RESOLVED-PAIRS-v0 (integration-02 record 00 section 2)
  * on SYNTHETIC fixtures. Expected values are hand calculations written next to each test, not
  * outputs of the code. SYNTHETIC evidence only: no real researcher identity.
  */
class G4ResolvedPairsSpec extends AnyFunSuite with LocalSparkSuite {

  import G4ResolvedPairsSpec._

  private lazy val dir = freshDir("g4")
  private var counter = 0

  private def cfg(policy: Option[String] = Some(G4ResolvedPairs)): CollabConfig = {
    counter += 1
    KnownGraph
      .config(
        "run-0000000000000000000000000006a4" + f"$counter%02x",
        dir.resolve("cp" + counter).toString
      )
      .copy(incompleteWorkPolicy = policy)
  }

  private def build(
      works: Vector[KnownGraph.Work],
      mapping: Vector[MappingRow],
      policy: Option[String] = Some(G4ResolvedPairs)
  ): CollabResult =
    ok(
      CollabGraph.build(
        spark,
        KnownGraph.inputOf(spark, works),
        KnownGraph.mapping(mapping),
        cfg(policy)
      )
    )

  private def passed(r: CollabResult): Unit =
    assert(r.invariantsPassed, r.invariants.filterNot(_.passed).mkString("\n"))

  private def letters(ids: Seq[String]): Vector[String] = ids.map(KnownGraph.letter).toVector.sorted

  private def edgeLetters(r: CollabResult, window: String): Vector[(String, String, Long)] =
    rowsIn(r.table("coauthor-edges"), window)
      .map(e =>
        (
          KnownGraph.letter(e.getAs[String]("researcherA")),
          KnownGraph.letter(e.getAs[String]("researcherB")),
          long(e, "weight")
        )
      )
      .sorted

  // ---- the owner's required fixture: one publication with A, B and U ----------------------------

  test("A/B/U: A-B kept and supported by the work; A-U and B-U excluded; 1 incomplete work") {
    // Hand calculation: w8 (2021) has mentions A, B, U; A and B ACCEPTED to two researchers, U
    // UNRESOLVED. Candidates A-B, A-U, B-U (3). A-B kept; A-U and B-U have an unresolved endpoint
    // (2). w8 is INCLUDED as RESOLVED_SUBSET (1 incomplete work, 0 complete). One contribution, no
    // consolidation, no self-pair. Edge A-B weight 1 in 2021-2021 and 2020-2021, none in 2020.
    val r = build(Vector(W8), KnownGraph.mappingRows(Vector(W8)))
    passed(r)
    assertResult(G4ResolvedPairs)(r.policy)
    assertResult(3L)(r.count("g4.mentionPairs.candidates"))
    assertResult(1L)(r.count("g4.mentionPairs." + PairKept))
    assertResult(2L)(r.count("g4.mentionPairs." + PairUnresolvedEndpoint))
    assertResult(2L)(
      r.count("g4.mentionPairs." + PairUnresolvedEndpoint + ".endpointStatus.UNRESOLVED")
    )
    assertResult(0L)(r.count("g4.mentionPairs." + PairCanonicalSelfPair))
    assertResult(0L)(r.count("g4.mentionPairs." + PairOnExcludedWork))
    assertResult(1L)(r.count("g4.works.incomplete"))
    assertResult(0L)(r.count("g4.works.complete"))
    assertResult(1L)(r.count("g4.workContributions"))
    assertResult(0L)(r.count("g4.workContributions.consolidatedDuplicateMentionPairs"))

    val cand = rows(r.table(CandidateTable)).map { c =>
      val pair = Set(c.getAs[String]("mentionIdA"), c.getAs[String]("mentionIdB"))
      pair -> c.getAs[String]("pairStatus")
    }.toMap
    val a = mentionId("w8", 0, "A")
    val b = mentionId("w8", 1, "B")
    val u = mentionId("w8", 2, "U")
    assertResult(
      Map(
        Set(a, b) -> PairKept,
        Set(a, u) -> PairUnresolvedEndpoint,
        Set(b, u) -> PairUnresolvedEndpoint
      )
    )(cand)
    assert(rows(r.table(CandidateTable)).forall(_.getAs[Boolean]("j08PairPresent")))

    assertResult(Vector.empty)(edgeLetters(r, "2020-2020"))
    assertResult(Vector(("A", "B", 1L)))(edgeLetters(r, "2021-2021"))
    assertResult(Vector(("A", "B", 1L)))(edgeLetters(r, "2020-2021"))
    val edge = rowsIn(r.table("coauthor-edges"), "2021-2021").head
    assertResult(Vector(workId("w8")))(strings(edge, "supportingWorkIds"))

    val wi = rows(r.table("work-inclusion")).head
    assertResult("INCLUDED")(wi.getAs[String]("status"))
    assertResult(CoverageResolvedSubset)(wi.getAs[String]("resolutionCoverage"))
    assertResult(1L)(long(wi, "unresolvedMentionCount"))
    assertResult(Vector(u))(strings(wi, "unresolvedMentionIds"))
    assertResult(G4ResolvedPairs)(wi.getAs[String]("incompleteWorkRule"))

    // U is evidence, never a node; team sizes are resolved-subset sizes.
    assertResult(Vector(u))(rows(r.table("unresolved-mentions")).map(_.getAs[String]("mentionId")))
    val nodes = rowsIn(r.table("researcher-metrics"), "2021-2021")
    assertResult(Vector("A", "B"))(letters(nodes.map(_.getAs[String]("researcherId"))))
    nodes.foreach { n =>
      assertResult(CoverageResolvedSubset)(n.getAs[String]("teamSizeBasis"))
      assertResult(2L)(long(n, "maxTeamSize"))
      assertResult(1L)(long(n, "resolvedSubsetWorks"))
    }
    val ws = rowsIn(r.table("window-summary"), "2021-2021").head
    assertResult(1L)(long(ws, "includedResolvedSubsetWorks"))
    assertResult(0L)(long(ws, "excludedWorks"))
    assert(
      rowsIn(r.table("semantic-summaries"), "2021-2021").exists(t =>
        t.getAs[String]("text").contains("resolved-subset team of 2 ACCEPTED researchers")
      )
    )

    // Edge evidence: one row per window holding the edge, naming w8 and the A-B J08 pair.
    val ev = rowsIn(r.table(EvidenceTable), "2021-2021")
    assertResult(1)(ev.size)
    assertResult((workId("w8"), Set(a, b)))(
      (
        ev.head.getAs[String]("workId"),
        Set(ev.head.getAs[String]("mentionIdA"), ev.head.getAs[String]("mentionIdB"))
      )
    )
    assertResult(edge.getAs[String]("edgeId"))(ev.head.getAs[String]("edgeId"))
  }

  test("the same A/B/U work under the historical fixture rule is still excluded entirely") {
    // FX-COMPLETE-WORK-1 (record 21, R2): w8 has a non-ACCEPTED mention, so it is EXCLUDED and
    // contributes no edge. Default and explicit FX selection give the same run, with no G4 table.
    Vector(None, Some(FixtureCompleteWork1)).foreach { policy =>
      val r = build(Vector(W8), KnownGraph.mappingRows(Vector(W8)), policy)
      passed(r)
      assertResult(FixtureCompleteWork1)(r.policy)
      assertResult(0L)(r.count("window.2021-2021.edges"))
      assertResult(1L)(r.count("works.excluded." + CollabModel.ExclusionIncomplete))
      assert(!r.tables.exists(t => t.name == EvidenceTable || t.name == CandidateTable))
      assert(!r.counts.exists(_._1.startsWith("g4.")))
      assertResult(19)(r.tables.size)
    }
  }

  // ---- canonical self-pair removal and within-work duplicate consolidation ----------------------

  test(
    "w5 (D, E_alias_1, E_alias_2): one canonical self-pair dropped, two D-E pairs consolidated"
  ) {
    // Hand calculation: candidates D-E1, D-E2, E1-E2 (3). E1 and E2 both map to E: E1-E2 is a
    // canonical self-pair (1). D-E1 and D-E2 are kept (2) and name one canonical pair (D, E): 1
    // contribution, 1 consolidated duplicate mention pair. Edge D-E has weight 1 (one work), and two
    // evidence rows (one per kept mention pair), each with workMentionPairCount 2.
    val w5 = KnownGraph.Core.find(_.name == "w5").get
    val r = build(Vector(w5), KnownGraph.mappingRows(Vector(w5)))
    passed(r)
    assertResult(3L)(r.count("g4.mentionPairs.candidates"))
    assertResult(1L)(r.count("g4.mentionPairs." + PairCanonicalSelfPair))
    assertResult(2L)(r.count("g4.mentionPairs." + PairKept))
    assertResult(1L)(r.count("g4.workContributions"))
    assertResult(1L)(r.count("g4.workContributions.consolidatedDuplicateMentionPairs"))
    assertResult(1L)(r.count("g4.workContributions.withConsolidation"))
    assertResult(1L)(r.count("g4.works.complete"))
    assertResult(Vector(("D", "E", 1L)))(edgeLetters(r, "2021-2021"))
    val ev = rowsIn(r.table(EvidenceTable), "2021-2021")
    assertResult(2)(ev.size)
    assert(ev.forall(e => long(e, "workMentionPairCount") == 2L))
    assertResult(2)(
      ev.map(e => (e.getAs[String]("mentionIdA"), e.getAs[String]("mentionIdB"))).distinct.size
    )
    val self =
      rows(r.table(CandidateTable)).filter(_.getAs[String]("pairStatus") == PairCanonicalSelfPair)
    assertResult(Vector(ResearcherOf("E")))(self.map(_.getAs[String]("researcherIdA")))
    assert(self.forall(_.isNullAt(self.head.fieldIndex("canonicalResearcherA"))))
  }

  test("Core + W7 + W8 under G4: hand-calculated graph, counts and reconciliation") {
    // Hand calculation. Kept: w1 A-B A-C B-C (3), w2 D-E D-F E-F (3), w3 C-D (1), w4 A-B (1), w5
    // D-E twice (2), w8 A-B (1) = 11; excluded with U: w7 A-U, w8 A-U B-U = 3; self-pair w5 1;
    // candidates 15. Contributions 10, consolidated 1. Incomplete works w7, w8 = 2; complete w1-w6
    // = 6. 2021-2021 edges: C-D (w3), A-B (w4, w8; weight 2), D-E (w5) = 3; 2020-2020: A-B A-C B-C
    // D-E D-F E-F = 6; 2020-2021: A-B (3), A-C, B-C, C-D, D-E (2), D-F, E-F = 7. W7 contributes no
    // edge (its only pair has U) but keeps A as a node of 2021 via w4 anyway.
    val works = KnownGraph.Core ++ Vector(KnownGraph.W7, W8)
    val r = build(works, KnownGraph.mappingRows(works))
    passed(r)
    assertResult(15L)(r.count("g4.mentionPairs.candidates"))
    assertResult(11L)(r.count("g4.mentionPairs." + PairKept))
    assertResult(3L)(r.count("g4.mentionPairs." + PairUnresolvedEndpoint))
    assertResult(1L)(r.count("g4.mentionPairs." + PairCanonicalSelfPair))
    assertResult(10L)(r.count("g4.workContributions"))
    assertResult(2L)(r.count("g4.works.incomplete"))
    assertResult(6L)(r.count("g4.works.complete"))
    assertResult(Vector(("A", "B", 2L), ("C", "D", 1L), ("D", "E", 1L)))(
      edgeLetters(r, "2021-2021")
    )
    assertResult(6L)(r.count("window.2020-2020.edges"))
    assertResult(
      Vector(
        ("A", "B", 3L),
        ("A", "C", 1L),
        ("B", "C", 1L),
        ("C", "D", 1L),
        ("D", "E", 2L),
        ("D", "F", 1L),
        ("E", "F", 1L)
      )
    )(
      edgeLetters(r, "2020-2021")
    )
    // Edge evidence covers every edge in every window: rows = sum over windows of kept pairs.
    // 2020: 6 (w1 3, w2 3); 2021: 5 (w3 1, w4 1, w5 2, w8 1); 2020-2021: 11.
    assertResult(22L)(r.count("g4.edgeEvidence.rows"))
    assert(provenanceProblems(r).isEmpty, provenanceProblems(r).mkString("\n"))
  }

  // ---- every resolution status, integrity and malformed mappings ----------------------------------

  test("every resolution status: only pairs with a non-ACCEPTED endpoint go; per-status counts") {
    // Hand calculation: w9 (2021) has A, B ACCEPTED, U UNRESOLVED, X CONFLICT, Y REJECTED, Z
    // UNCOVERED. 15 candidates; kept A-B (1); 14 with a non-ACCEPTED endpoint. Pairs with an
    // endpoint of each class: 5 each (that mention with the 5 others). w9 INCLUDED, RESOLVED_SUBSET,
    // one mention of each non-ACCEPTED class recorded.
    val w9 = KnownGraph.Work("w9", Some(2021), Vector("A", "B", "U", "X", "Y", "Z"))
    val status = Map("U" -> "UNRESOLVED", "X" -> "CONFLICT", "Y" -> "REJECTED", "Z" -> "UNCOVERED")
    val mapping = w9.mentions.zipWithIndex.map { case (raw, i) =>
      status.get(raw) match {
        case Some(s) => MappingRow(mentionId("w9", i, raw), workId("w9"), s, None)
        case None    =>
          MappingRow(mentionId("w9", i, raw), workId("w9"), "ACCEPTED", Some(ResearcherOf(raw)))
      }
    }
    val r = build(Vector(w9), mapping)
    passed(r)
    assertResult(15L)(r.count("g4.mentionPairs.candidates"))
    assertResult(1L)(r.count("g4.mentionPairs." + PairKept))
    assertResult(14L)(r.count("g4.mentionPairs." + PairUnresolvedEndpoint))
    Vector("UNRESOLVED", "CONFLICT", "REJECTED", "UNCOVERED").foreach { s =>
      assertResult(5L, s)(
        r.count("g4.mentionPairs." + PairUnresolvedEndpoint + ".endpointStatus." + s)
      )
      assertResult(1L, s)(r.count("g4.mentions.onIncludedWorks." + s))
    }
    assertResult(2L)(r.count("g4.mentions.acceptedOnIncludedWorks"))
    val wi = rows(r.table("work-inclusion")).head
    assertResult(("INCLUDED", CoverageResolvedSubset))(
      (wi.getAs[String]("status"), wi.getAs[String]("resolutionCoverage"))
    )
    Vector(
      "unresolvedMentionCount",
      "conflictMentionCount",
      "mappingRejectedMentionCount",
      "uncoveredMentionCount"
    )
      .foreach(c => assertResult(1L, c)(long(wi, c)))
    assert(strings(wi, "exclusionReasons").isEmpty)
    assertResult(Vector(("A", "B", 1L)))(edgeLetters(r, "2021-2021"))
    assertResult(4L)(rows(r.table("unresolved-mentions")).size.toLong)
  }

  test("malformed data is not an identity status: integrity-rejected rows exclude the whole work") {
    // Hand calculation: y1 (2021: A, B, C) with C's mention row dated 2020 (YEAR_MISMATCH): y1 is
    // EXCLUDED (INCOMPLETE_INTEGRITY_REJECTED_MENTION; the C pairs are DANGLING_MENTION too, so
    // INCOMPLETE_INTEGRITY_REJECTED_PAIR also applies); its valid A-B candidate is
    // PAIR_ON_EXCLUDED_WORK. y2 (2021: A, B) has an extra J08 row (A, H-of-another-work):
    // DANGLING_MENTION, so y2 is EXCLUDED (INCOMPLETE_INTEGRITY_REJECTED_PAIR) and A-B on y2 is
    // PAIR_ON_EXCLUDED_WORK. y3 (2021: B, C) is clean: B-C kept. No repair anywhere.
    val up = KnownGraph.UpstreamRunId
    def w(name: String) =
      WorkIn(workId(name), Some(2021), "DBLP", "synthetic/" + name, up, KnownGraph.UpstreamPolicy)
    def m(work: String, pos: Int, raw: String, year: Int) =
      MentionIn(workId(work), mentionId(work, pos, raw), pos, Some(year), "synthetic/" + work, up)
    val works = Vector(w("y1"), w("y2"), w("y3"))
    val mentions = Vector(
      m("y1", 0, "A", 2021),
      m("y1", 1, "B", 2021),
      m("y1", 2, "C", 2020),
      m("y2", 0, "A", 2021),
      m("y2", 1, "B", 2021),
      m("y3", 0, "B", 2021),
      m("y3", 1, "C", 2021)
    )
    val clique = KnownGraph.pairRows(
      Vector(
        KnownGraph.Work("y1", Some(2021), Vector("A", "B", "C")),
        KnownGraph.Work("y2", Some(2021), Vector("A", "B")),
        KnownGraph.Work("y3", Some(2021), Vector("B", "C"))
      )
    )
    val dangling =
      MentionPairIn(workId("y2"), mentionId("y2", 0, "A"), mentionId("yzz", 0, "H"), Some(2021))
    val mapping = mentions.map(x =>
      MappingRow(
        x.mentionId,
        x.workId,
        "ACCEPTED",
        Some(ResearcherOf(x.mentionId match {
          case id if id == mentionId("y1", 0, "A") || id == mentionId("y2", 0, "A") => "A"
          case id if id == mentionId("y3", 1, "C") || id == mentionId("y1", 2, "C") => "C"
          case _                                                                    => "B"
        }))
      )
    )
    val input = KnownGraph.input(spark, works, mentions, Some(clique :+ dangling))
    val r = ok(CollabGraph.build(spark, input, KnownGraph.mapping(mapping), cfg()))
    passed(r)
    val wi = rows(r.table("work-inclusion"))
      .map(x => KnownGraph.workName(x.getAs[String]("workId")) -> x)
      .toMap
    assertResult(("EXCLUDED", Vector(CollabModel.ExclusionIntegrity, ExclusionIntegrityPair)))(
      (wi("y1").getAs[String]("status"), strings(wi("y1"), "exclusionReasons"))
    )
    assertResult(("EXCLUDED", Vector(ExclusionIntegrityPair)))(
      (wi("y2").getAs[String]("status"), strings(wi("y2"), "exclusionReasons"))
    )
    assertResult("INCLUDED")(wi("y3").getAs[String]("status"))
    assertResult(2L)(r.count("g4.mentionPairs." + PairOnExcludedWork))
    assertResult(1L)(r.count("g4.mentionPairs." + PairKept))
    assertResult(1L)(r.count("works.excluded." + CollabModel.ExclusionIntegrity))
    assertResult(1L)(r.count("works.excluded." + ExclusionIntegrityPair))
    assertResult(2L)(r.count("works.withReason." + ExclusionIntegrityPair))
    assertResult(Vector(("B", "C", 1L)))(edgeLetters(r, "2021-2021"))
    assert(r.count("rejected.total") >= 3L)
  }

  test("a malformed ACCEPTED mapping and a conflicting mapping still refuse the G4 run") {
    val bad = KnownGraph
      .mappingRows(Vector(W8))
      .map(x => if (x.mentionId == mentionId("w8", 0, "A")) x.copy(researcherId = None) else x)
    assertResult(Left(CollabRefusal.MappingRowInvalid))(
      CollabGraph
        .build(spark, KnownGraph.inputOf(spark, Vector(W8)), KnownGraph.mapping(bad), cfg())
        .left
        .map(_.code)
    )
    val twice = KnownGraph.mappingRows(Vector(W8)) :+ MappingRow(
      mentionId("w8", 2, "U"),
      workId("w8"),
      "CONFLICT",
      None
    )
    assertResult(Left(CollabRefusal.MappingConflict))(
      CollabGraph
        .build(spark, KnownGraph.inputOf(spark, Vector(W8)), KnownGraph.mapping(twice), cfg())
        .left
        .map(_.code)
    )
  }

  // ---- selection: explicit, never by the authorization flag, no silent default ------------------

  private def realInput(works: Vector[KnownGraph.Work]) = {
    val in = KnownGraph.inputOf(spark, works)
    in.copy(provenance =
      in.provenance.copy(kind = InputProvenance.KindJ09Export, evidenceClass = "REAL_RESERIALIZED")
    )
  }

  test("no silent default: a RESOLUTION mapping with no policy keeps the fixture-rule refusal") {
    val stub = ResolutionStub(KnownGraph.mappingRows(Vector(W8)))
    val none = CollabGraph.build(spark, realInput(Vector(W8)), stub, cfg(None))
    assertResult(Left(CollabRefusal.FixtureRuleOnRealInput))(none.left.map(_.code))
    val fx = CollabGraph.build(spark, realInput(Vector(W8)), stub, cfg(Some(FixtureCompleteWork1)))
    assertResult(Left(CollabRefusal.FixtureRuleOnRealInput))(fx.left.map(_.code))
    // Explicit G4 builds the real-labelled input; its manifest level is the G4 draft level.
    val g4 = ok(CollabGraph.build(spark, realInput(Vector(W8)), stub, cfg()))
    passed(g4)
    assertResult("REAL_SAMPLE_DERIVED")(g4.evidenceClass)
    val WObject(block) = CollabOutputs.integrationBlock(g4)
    val b = block.toMap
    assertResult(WString(CollabOutputs.G4RealInputLevel))(b("integrationLevel"))
    assertResult(WString(G4ResolvedPairs))(b("incompleteWorkRule"))
    assertResult(WBool(false))(b("fixtureRuleOnRealInputAuthorized"))
    assertResult(WArray(CollabOutputs.G4Limitations.map(WString)))(b("limitations"))
  }

  test(
    "the fixture authorization never selects or accompanies G4; unknown names and no pairs refuse"
  ) {
    val stub = ResolutionStub(KnownGraph.mappingRows(Vector(W8)))
    val both = CollabGraph.build(
      spark,
      realInput(Vector(W8)),
      stub,
      cfg().copy(authorizeFixtureRuleOnRealInput = true)
    )
    assertResult(Left(CollabRefusal.InvalidConfig))(both.left.map(_.code))
    val unknown =
      CollabGraph.build(spark, realInput(Vector(W8)), stub, cfg(Some("G4-RESOLVED-PAIRS-v9")))
    assertResult(Left(CollabRefusal.InvalidConfig))(unknown.left.map(_.code))
    val noPairs = KnownGraph.inputOf(spark, Vector(W8)).copy(pairs = None)
    assertResult(Left(CollabRefusal.PolicyPairsRequired))(
      CollabGraph.build(spark, noPairs, KnownGraph.mappingOf(Vector(W8)), cfg()).left.map(_.code)
    )
    // The authorization alone still selects the fixture rule, as before.
    val fx = ok(
      CollabGraph.build(
        spark,
        realInput(Vector(W8)),
        stub,
        cfg(None).copy(authorizeFixtureRuleOnRealInput = true)
      )
    )
    assertResult(FixtureCompleteWork1)(fx.policy)
  }

  test(
    "CLI: --incomplete-work-policy reaches the configuration; with the authorization it is usage"
  ) {
    val base = Array("--windows", "2020-2021", "--checkpoint-dir", "cp")
    val g4 = ok(
      CollabGraphJob
        .parseArgs(base ++ Array("--incomplete-work-policy", G4ResolvedPairs))
        .flatMap(a => CollabGraphJob.configOf(spark, a))
    )
    assertResult(Some(G4ResolvedPairs))(g4.incompleteWorkPolicy)
    assert(!g4.authorizeFixtureRuleOnRealInput)
    val none = ok(CollabGraphJob.parseArgs(base).flatMap(a => CollabGraphJob.configOf(spark, a)))
    assertResult(None)(none.incompleteWorkPolicy)
    val out = dir.resolve("cli-both").toString
    val outcome = CollabGraphJob.run(
      spark,
      Array(
        "--synthetic-known-graph",
        "w7",
        "--windows",
        "2021-2021",
        "--incomplete-work-policy",
        G4ResolvedPairs,
        "--authorize-fixture-rule-on-real-input",
        "--checkpoint-dir",
        dir.resolve("cli-cp").toString,
        "--out",
        out
      ),
      CollabGraphLocalRun.LocalInput,
      CollabGraphLocalRun.LocalResolver,
      Vector.empty
    )
    assert(outcome.isInstanceOf[Usage], outcome.message)
    assertResult(2)(outcome.exitCode)
  }

  // ---- manifest v3-g4 and compatibility -----------------------------------------------------------

  private def manifestOf(runDir: java.nio.file.Path): Map[String, WireValue] =
    WireJson.parse(
      new String(
        java.nio.file.Files.readAllBytes(runDir.resolve(CollabOutputs.ManifestFileName)),
        "UTF-8"
      )
    ) match {
      case Right(WObject(f)) => f.toMap
      case other             => fail("manifest: " + other)
    }

  private def rewrite(
      runDir: java.nio.file.Path,
      m: Map[String, WireValue],
      order: Vector[String]
  ): Unit = {
    val path = runDir.resolve(CollabOutputs.ManifestFileName)
    val crc = runDir.resolve("." + CollabOutputs.ManifestFileName + ".crc")
    java.nio.file.Files.deleteIfExists(crc)
    val fields =
      order.flatMap(k => m.get(k).map(k -> _)) ++ m.toVector.filterNot(kv => order.contains(kv._1))
    java.nio.file.Files.write(path, WireJson.render(WObject(fields)).getBytes("UTF-8"))
  }

  test(
    "manifest v3-g4: written for G4, read back verified; FX runs keep v1; tampers are malformed"
  ) {
    val r = build(Vector(W8), KnownGraph.mappingRows(Vector(W8)))
    val out = dir.resolve("manifest-v3")
    val written = ok(CollabOutputs.write(spark, r, hadoopPath(out), Vector.empty))
    assertResult("COMPLETE")(written.status)
    val run = out.resolve("run=" + r.config.graphRunId)
    val m = manifestOf(run)
    assertResult(Some(WString(CollabOutputs.ManifestSchemaVersionV3G4)))(m.get("schemaVersion"))
    val WObject(block) = m(G4Manifest.BlockKey)
    val b = block.toMap
    assertResult(WString(G4ResolvedPairs))(b("policy"))
    val WObject(counts) = b("counts")
    assertResult(WNumber("2"))(counts.toMap.apply("pairsExcludedUnresolvedEndpoint"))
    assertResult(WNumber("1"))(counts.toMap.apply("worksIncomplete"))
    val WObject(scope) = b("workScope")
    assertResult(WBool(false))(scope.toMap.apply("workLinkV1Applied"))
    assertResult(WBool(false))(scope.toMap.apply("crossSourceWorkDeduplication"))
    val WObject(sc) = m("scope")
    assertResult(WString(G4ResolvedPairs))(sc.toMap.apply("incompleteWorkRule"))
    val frames = ok(CollabOutputs.readVerified(spark, hadoopPath(run)))
    assert(frames.contains(EvidenceTable) && frames.contains(CandidateTable))
    assertResult(Right("NOT_APPLICABLE(IN_MEMORY)"))(
      CollabOutputs.inspectMappingContent(spark, hadoopPath(run)).map(_.render)
    )

    // The FX run of the same input stays v1, with no policy block.
    val fx = build(Vector(W8), KnownGraph.mappingRows(Vector(W8)), None)
    val fxOut = dir.resolve("manifest-fx")
    ok(CollabOutputs.write(spark, fx, hadoopPath(fxOut), Vector.empty))
    val fm = manifestOf(fxOut.resolve("run=" + fx.config.graphRunId))
    assertResult(Some(WString(CollabOutputs.ManifestSchemaVersion)))(fm.get("schemaVersion"))
    assert(!fm.contains(G4Manifest.BlockKey))

    val order = m.keys.toVector
    def tampered(name: String)(edit: Map[String, WireValue] => Map[String, WireValue]): String = {
      val copy = dir.resolve("tamper-" + name)
      copyTree(run, copy)
      rewrite(copy, edit(m), order)
      CollabOutputs.readVerified(spark, hadoopPath(copy)).fold(_.code, _ => "VERIFIED")
    }
    val malformed = CollabRefusal.VerifyManifestMalformed
    assertResult("VERIFIED")(tampered("identity")(identity))
    assertResult(malformed)(
      tampered("relabel-v1")(_ + ("schemaVersion" -> WString(CollabOutputs.ManifestSchemaVersion)))
    )
    assertResult(malformed)(
      tampered("relabel-v2")(
        _ + ("schemaVersion" -> WString(CollabOutputs.ManifestSchemaVersionV2))
      )
    )
    assertResult(malformed)(tampered("no-block")(_ - G4Manifest.BlockKey))
    def blockEdit(f: Map[String, WireValue] => Map[String, WireValue])(mm: Map[String, WireValue]) =
      mm + (G4Manifest.BlockKey -> WObject(f(b).toVector))
    assertResult(malformed)(
      tampered("counts")(
        blockEdit(x =>
          x + ("counts" -> WObject((counts.toMap + ("pairsKept" -> WNumber("5"))).toVector))
        )
      )
    )
    assertResult(malformed)(
      tampered("policy")(blockEdit(_ + ("policy" -> WString(FixtureCompleteWork1))))
    )
    val WObject(evb) = b("evidence")
    val WObject(lin) = evb.toMap.apply("lineage")
    assertResult(malformed)(
      tampered("lineage")(
        blockEdit(x =>
          x + ("evidence" -> WObject(
            (evb.toMap + ("lineage" -> WObject(
              (lin.toMap + ("resolutionRunId" -> WString(
                "run-00000000000000000000000000000bad"
              ))).toVector
            ))).toVector
          ))
        )
      )
    )
    assertResult(malformed)(
      tampered("worklink")(
        blockEdit(x =>
          x + ("workScope" -> WObject(
            (scope.toMap + ("workLinkV1Applied" -> WBool(true))).toVector
          ))
        )
      )
    )
  }

  // ---- the production adapter: a synthetic J11 run through ResolutionReader + projection ----------

  test("G4 over a projected ResolutionMappingSource: every J11 status, lineage and R4 PASS") {
    // The ResolutionMappingSourceSpec status table: w2 E REJECTED, w2 F CONFLICT, w3 D UNCOVERED
    // (null), w7 U UNRESOLVED, every other mention ACCEPTED. Hand calculation: candidates w1 3, w2
    // 3, w3 1, w4 1, w5 3, w7 1 = 12; unresolved endpoint w2 3 + w3 1 + w7 1 = 5 (REJECTED 2,
    // CONFLICT 2, UNCOVERED 1, UNRESOLVED 1); self-pair w5 1; kept w1 3 + w4 1 + w5 2 = 6;
    // contributions 5, consolidated 1; incomplete works w2, w3, w7. Edges: 2020 A-B A-C B-C;
    // 2021 A-B D-E; 2020-2021 A-B (2) A-C B-C D-E: 9.
    import ResolutionMappingSourceSpec._
    val written = ResolutionRunFixture.write(
      dir.resolve("j11-run"),
      files = filesWith(defaultAuthorshipFiles),
      policySha256 = MentionMapping.ProductionPolicySha256,
      upstreams = upstreamsBoundTo(KgBinding),
      evidenceClass = "REAL_SAMPLE_DERIVED"
    )
    val input = KnownGraph.inputOf(spark, Works)
    val opened = ok(
      ResolutionMappingSource.fromReader(
        ResolutionReader
          .openWith(spark, written.runDir, Rid, Snapshot, ProductionSet, ReaderBounds.Production),
        Some(KgBinding)
      )
    )
    val source = ok(ResolutionMappingSource.project(spark, opened, input))
    try {
      val r = ok(CollabGraph.build(spark, input, source, cfg()))
      passed(r)
      assertResult(12L)(r.count("g4.mentionPairs.candidates"))
      assertResult(5L)(r.count("g4.mentionPairs." + PairUnresolvedEndpoint))
      Vector("REJECTED" -> 2L, "CONFLICT" -> 2L, "UNCOVERED" -> 1L, "UNRESOLVED" -> 1L).foreach {
        case (s, n) =>
          assertResult(n, s)(
            r.count("g4.mentionPairs." + PairUnresolvedEndpoint + ".endpointStatus." + s)
          )
      }
      assertResult(1L)(r.count("g4.mentionPairs." + PairCanonicalSelfPair))
      assertResult(6L)(r.count("g4.mentionPairs." + PairKept))
      assertResult(5L)(r.count("g4.workContributions"))
      assertResult(1L)(r.count("g4.workContributions.consolidatedDuplicateMentionPairs"))
      assertResult(3L)(r.count("g4.works.incomplete"))
      assertResult(9L)(
        Vector("2020-2020", "2021-2021", "2020-2021")
          .map(w => r.count("window." + w + ".edges"))
          .sum
      )
      val l = r.lineage.get
      assertResult(Some(Snapshot))(l.resolutionSnapshot)
      assertResult(Rid.value)(l.resolutionRunId)
      assertResult((KnownGraph.UpstreamRunId, KnownGraph.Snapshot))(
        (l.dblpExtractRunId, l.dblpExtractSnapshot)
      )
      assertResult(Some(ResolutionMappingProjection.RuleVersion))(l.projectionRule)
      val out = dir.resolve("adapter-run")
      assertResult("COMPLETE")(
        ok(CollabOutputs.write(spark, r, hadoopPath(out), Vector.empty)).status
      )
      val runDir = hadoopPath(out.resolve("run=" + r.config.graphRunId))
      val res = ok(
        CollabEdgeEvidenceVerifier.verify(
          spark,
          runDir,
          CollabEdgeEvidenceVerifier.Bound.of(input, source)
        )
      )
      assertResult(CollabEdgeEvidenceVerifier.StatusPass, res.summary.render.mkString("\n"))(
        res.summary.status
      )
      assertResult((9L, 9L, 0L))(
        (res.summary.totalEdges, res.summary.verifiedEdges, res.summary.failedEdges)
      )
      assert(
        res.summary.lineage.exists(c => c.field == "j11.snapshot" && c.recorded.contains(Snapshot))
      )
    } finally source.release()
  }
}

object G4ResolvedPairsSpec {

  /** The owner's required fixture: one publication with A, B (ACCEPTED, different researchers) and
    * U (UNRESOLVED). SYNTHETIC.
    */
  val W8: KnownGraph.Work = KnownGraph.Work("w8", Some(2021), Vector("A", "B", "U"))

  /** Test-only RESOLUTION-labelled stub (as RealInputGateSpec's): fixture rows, production labels.
    */
  final case class ResolutionStub(rowsSeq: Vector[MappingRow]) extends MentionMapping {
    val provenance: MappingProvenance = MappingProvenance(
      kind = MentionMapping.KindResolution,
      label = MentionMapping.ProductionPolicyLabel,
      policyVersion = MentionMapping.ProductionPolicyLabel,
      policySha256 = Some(MentionMapping.ProductionPolicySha256),
      evidenceClass = "REAL_SAMPLE",
      mappingRunId = KnownGraph.MappingRunId,
      boundUpstreamRunId = KnownGraph.UpstreamRunId,
      boundSnapshot = KnownGraph.Snapshot
    )
    def rows(spark: SparkSession): Dataset[MappingRow] = {
      import spark.implicits._
      spark.createDataset(rowsSeq)
    }
  }

  /** Copies a run directory (test-only, small trees). */
  def copyTree(from: java.nio.file.Path, to: java.nio.file.Path): Unit = {
    val stream = java.nio.file.Files.walk(from)
    try
      stream.forEach { p =>
        val target = to.resolve(from.relativize(p).toString)
        if (java.nio.file.Files.isDirectory(p)) java.nio.file.Files.createDirectories(target)
        else java.nio.file.Files.copy(p, target)
      }
    finally stream.close()
  }
}
