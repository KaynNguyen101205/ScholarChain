package scholarchain.spark.collab

import java.nio.file.{Files, Path => JPath, Paths}

import org.apache.spark.storage.StorageLevel
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._
import scholarchain.domain.WireValue._
import scholarchain.spark.{GraphExportReaderSpec, ResolutionReader, ResolutionRunFixture}
import scholarchain.spark.ResolutionReader.{ReaderBounds, RefusalCode}
import scholarchain.spark.ResolutionRunFixture.{Rid, Snapshot, Written}
import scholarchain.spark.collab.CollabTestSupport._
import scholarchain.spark.collab.ResolutionMappingProjection._
import scholarchain.spark.collab.ResolutionMappingSource.{ExtractionBinding, Refusal}

/** SP-PROJ-1 (owner order record 17, sections 2 and 4): the LOCAL G1 mapping projection
  * `ResolutionMappingProjection`, applied by `ResolutionMappingSource.project` to a source that
  * `ResolutionReader` fully validated. SYNTHETIC evidence only: every run is written by
  * `ResolutionRunFixture` with the `core212` encoders over the SYNTHETIC known graph (record 00
  * section 3) plus synthetic OpenAlex and malformed-source authorships. Runs that state the
  * accepted policy SHA-256 and REAL_SAMPLE_DERIVED do so only to reach the production reader and
  * the graph's checks. The fixture-rule authorization is passed only on SYNTHETIC input (manifest
  * v2 test); no real artifact is read.
  */
class ResolutionMappingProjectionSpec extends AnyFunSuite with LocalSparkSuite {

  import ResolutionMappingProjectionSpec._
  import ResolutionMappingSourceSpec.{
    KgBinding,
    ProductionSet,
    Works,
    expectedRows,
    filesWith,
    lineOf,
    record,
    upstreamsBoundTo
  }

  private lazy val base: JPath = freshDir("proj")
  private var counter = 0

  private def next(name: String): JPath = {
    counter += 1
    base.resolve(name + "-" + counter)
  }

  /** A production-labelled SYNTHETIC run (accepted SHA, REAL_SAMPLE_DERIVED) bound to `dblp`. */
  private def writeRun(
      name: String,
      authorships: Vector[Array[Byte]],
      dblp: ExtractionBinding = KgBinding
  ): Written =
    ResolutionRunFixture.write(
      next(name),
      files = filesWith(authorships),
      policySha256 = MentionMapping.ProductionPolicySha256,
      upstreams = upstreamsBoundTo(dblp),
      evidenceClass = "REAL_SAMPLE_DERIVED"
    )

  /** The validated, bound, unprojected source (production set, through the reader's test seam). */
  private def opened(w: Written, expected: Option[ExtractionBinding] = Some(KgBinding)) =
    ResolutionMappingSource.fromReader(
      ResolutionReader
        .openWith(spark, w.runDir, Rid, Snapshot, ProductionSet, ReaderBounds.Production),
      expected
    ) match {
      case Right(s) => s
      case Left(f)  => fail("refused: " + f)
    }

  private def projected(r: Either[Refusal, ResolutionMappingSource]): ResolutionMappingSource =
    r match {
      case Right(s) => s
      case Left(f)  => fail("refused: " + f)
    }

  private def refused(r: Either[Refusal, ResolutionMappingSource]): Refusal =
    r match {
      case Left(f)  => f
      case Right(s) => s.release(); fail("expected a refusal, got " + s.provenance)
    }

  private def rowsOf(s: ResolutionMappingSource): Vector[MappingRow] =
    s.rows(spark).collect().toVector.sortBy(_.mentionId)

  private def kgInput(works: Vector[KnownGraph.Work] = Works): CollabInput =
    KnownGraph.inputOf(spark, works)

  /** The known graph's 16 DBLP lines in one file and the two legitimate OpenAlex lines in another.
    */
  private def mixedFiles: Vector[Array[Byte]] =
    Vector(
      Works
        .flatMap(w => w.mentions.zipWithIndex.flatMap { case (r, i) => lineOf(record(w, i, r)) })
        .toArray,
      (legitOpenAlexLine(0, accepted = true) ++ legitOpenAlexLine(1, accepted = false))
    )

  private lazy val mixedRun: Written = writeRun("mixed", mixedFiles)

  private def statusCounts(pairs: (String, Long)*): Vector[(String, Long)] = {
    val m = pairs.toMap
    Statuses.map(s => s -> m.getOrElse(s, 0L))
  }

  private def zeroErrors: Vector[(String, Long)] = ErrorCategories.map(_ -> 0L)

  // ---- A, B, C, D on a valid mixed-source run ------------------------------------------------

  test("valid mixed-source run: the reader validates everything, then DBLP rows are projected") {
    val s = opened(mixedRun)
    // A: the source exists only over a ValidatedResolution, and it holds EVERY record: the two
    // OpenAlex lines were read, hashed and decoded with the DBLP lines (nothing filtered first).
    val authorshipRecords = s.validated.completion.artifacts
      .find(_.artifact == ResolutionArtifact.Authorships)
      .get
      .records
    assertResult(18L)(authorshipRecords)
    assertResult(18L)(s.validated.authorships.count())
    assertResult(18)(rowsOf(s).size)
    val p = projected(ResolutionMappingSource.project(spark, s, kgInput()))
    val d = p.projection.get
    // The rows that pass: the 16 DBLP rows, exactly as J11 wrote them (canonical IDs, statuses).
    assertResult(expectedRows)(rowsOf(p))
    assertResult(rowsOf(s).filterNot(_.workId.startsWith("openalex:")))(rowsOf(p))
    // Diagnostics: exclusions by source, matched, statuses, every error category at zero.
    assertResult(RuleVersion)(d.ruleVersion)
    assertResult(18L)(d.totalRows)
    assertResult(Vector("OPENALEX" -> 2L))(d.excludedBySourceType)
    assertResult(16L)(d.inScopeDblpRows)
    assertResult(16L)(d.matchedRows)
    assertResult(16L)(d.exportMentions)
    assertResult(16L)(d.exportMentionsWithInScopeRows)
    assertResult(
      statusCounts(
        "ACCEPTED" -> 12L,
        "CONFLICT" -> 1L,
        "REJECTED" -> 1L,
        "UNCOVERED" -> 1L,
        "UNRESOLVED" -> 1L
      )
    )(d.projectedByStatus)
    assertResult(zeroErrors)(d.errors)
    assert(!d.hasErrors && d.reconciles, d.render.mkString("\n"))
    assertResult(Vector.fill(6)(true))(d.reconciliation.map(_._2))
    // The scope the rule read from the completion: DBLP_EXTRACT and SOURCE_NORMALIZE.
    assertResult(DeclaredSource("DBLP_EXTRACT", "DBLP", KgBinding.runId, KgBinding.snapshot))(
      d.scope.dblp
    )
    assertResult(
      Vector(DeclaredSource("SOURCE_NORMALIZE", "OPENALEX", SourceNormalizeRun, SnapOa))
    )(
      d.scope.nonDblp
    )
    // Provenance: unchanged apart from the recorded projection; the binding is the export's.
    assertResult(s.provenance.copy(projection = Some(d)))(p.provenance)
    assertResult(KgBinding)(p.binding)
    // Deterministic: a second projection of the same run gives the same diagnostics.
    assertResult(d)(projected(ResolutionMappingSource.project(spark, s, kgInput())).projection.get)
    s.release()
  }

  test("null resolution stays UNCOVERED in the projected set; IDs and other statuses unchanged") {
    val s = opened(mixedRun)
    val p = projected(ResolutionMappingSource.project(spark, s, kgInput()))
    val rows = rowsOf(p)
    val w3d = KnownGraph.mentionId("w3", 1, "D")
    assertResult(Vector(MappingRow(w3d, KnownGraph.workId("w3"), "UNCOVERED", None)))(
      rows.filter(_.mentionId == w3d)
    )
    // The OpenAlex null-resolution row is excluded, never counted as a projected UNCOVERED row.
    assertResult(1L)(p.projection.get.projectedByStatus.toMap.apply("UNCOVERED"))
    // Every projected row equals the J11 record field by field (no identity recomputed).
    val byMention = s.validated.authorships
      .filter(_.provenance.sources.head.sourceType == SourceType.Dblp)
      .map(a =>
        (a.mentionId.value, a.workId.value, a.resolution.map(_.wire), a.researcherId.map(_.value))
      )
      .collect()
      .toVector
      .sortBy(_._1)
    assertResult(byMention)(
      rows.map(r =>
        (
          r.mentionId,
          r.workId,
          if (r.resolution == "UNCOVERED") None else Some(r.resolution),
          r.researcherId
        )
      )
    )
    s.release()
  }

  test("an invalid out-of-scope (OpenAlex) record is still the reader's refusal") {
    // The invalid line is an OpenAlex authorship whose sourceType token is not a SourceType: the
    // reader refuses the whole run (RECORD_DECODE_FAILED) before any projection.
    val bad = new String(legitOpenAlexLine(0, accepted = true), "UTF-8")
      .replace("\"OPENALEX\"", "\"OPENALEX_\"")
      .getBytes("UTF-8")
    val run = writeRun("invalid-openalex", Vector(mixedFiles(0), bad))
    val f = refused(
      ResolutionMappingSource.openProjected(spark, run.runDir, Rid, Snapshot, kgInput())
    )
    assertResult(CollabRefusal.MappingSourceRefused)(f.code)
    assertResult(Some(RefusalCode.RecordDecodeFailed))(f.readerCode)
    assertResult(None)(f.projection)
    // Through the production resolver too.
    val viaResolver = CollabGraphJob.ProductionResolver.resolve(spark, resolverArgs(run), kgInput())
    assertResult(Left(CollabRefusal.MappingSourceRefused))(viaResolver.left.map(_.code))
    assert(viaResolver.left.get.detail.startsWith("RECORD_DECODE_FAILED: "), viaResolver)
    // A changed OpenAlex-only file is refused by the reader's digest check, not skipped.
    val run2 = writeRun("changed-openalex-file", mixedFiles)
    val oaFile = run2.path(ResolutionRunFixture.part(ResolutionArtifact.Authorships, 1))
    Files.write(oaFile, legitOpenAlexLine(0, accepted = true))
    val g =
      refused(ResolutionMappingSource.openProjected(spark, run2.runDir, Rid, Snapshot, kgInput()))
    assertResult(CollabRefusal.MappingSourceRefused)(g.code)
    assert(
      g.readerCode.contains(RefusalCode.WrongSize) || g.readerCode.contains(RefusalCode.WrongHash),
      g
    )
  }

  test("correct binding and exact coverage through the production path; G4 still refuses") {
    val in = kgInput()
    val s =
      projected(ResolutionMappingSource.openProjected(spark, mixedRun.runDir, Rid, Snapshot, in))
    assertResult(16L)(s.projection.get.matchedRows)
    s.release()
    CollabGraphJob.ProductionResolver.resolve(spark, resolverArgs(mixedRun), in) match {
      case Right(m: ResolutionMappingSource) =>
        assert(m.projection.isDefined)
        assertResult(expectedRows)(rowsOf(m))
        assertResult(Left(CollabRefusal.FixtureRuleOnRealInput))(
          CollabGraph.build(spark, in, m, cfg("g4")).left.map(_.code)
        )
        m.release()
      case other => fail(other.toString)
    }
  }

  test("wrong extraction run or snapshot: MAPPING_NOT_BOUND before and inside the projection") {
    val in = kgInput()
    Vector(
      "wrong extraction run" -> KgBinding.copy(runId = "run-00000000000000000000000000061abc"),
      "wrong extraction snapshot" -> KgBinding.copy(snapshot = "synthetic-other-extract-v0")
    ).foreach { case (k, b) =>
      val run = writeRun("unbound-" + k.replace(' ', '-'), mixedFiles, dblp = b)
      // Production path: the adapter's binding check refuses before any projection.
      val f = refused(ResolutionMappingSource.openProjected(spark, run.runDir, Rid, Snapshot, in))
      assertResult(CollabRefusal.MappingNotBound, k)(f.code)
      // A source opened without an expected binding is refused by `project` itself.
      val s = opened(run, expected = None)
      assertResult(CollabRefusal.MappingNotBound, k)(
        refused(ResolutionMappingSource.project(spark, s, in)).code
      )
      s.release()
    }
    // Bound run, but the DBLP rows cite another DBLP snapshot: an error, never in scope.
    val otherSnap = Works.flatMap(w =>
      w.mentions.zipWithIndex.flatMap { case (r, i) =>
        lineOf(
          withSources(
            record(w, i, r),
            Vector(src(SourceType.Dblp, "synthetic-other-extract-v0", w.name))
          )
        )
      }
    )
    val run = writeRun("dblp-rows-other-snapshot", Vector(otherSnap.toArray))
    val f = refused(ResolutionMappingSource.openProjected(spark, run.runDir, Rid, Snapshot, in))
    assertResult(CollabRefusal.MappingProjectionRefused)(f.code)
    val d = f.projection.get
    assertResult(16L)(d.error(DblpSnapshotNotBound))
    assertResult(16L)(d.error(MissingDblpMapping))
    assertResult(0L)(d.inScopeDblpRows)
    assertResult(0L)(d.excludedRows)
    assert(d.reconciles, d.render.mkString("\n"))
  }

  test("DBLP rows absent from the export, and missing expected mappings, are refused") {
    // The run holds w1..w7; the export holds w1..w6: the two w7 rows are unexpected.
    val f = refused(
      ResolutionMappingSource.openProjected(
        spark,
        mixedRun.runDir,
        Rid,
        Snapshot,
        kgInput(KnownGraph.Core)
      )
    )
    assertResult(CollabRefusal.MappingProjectionRefused)(f.code)
    val d = f.projection.get
    assertResult(2L)(d.error(UnexpectedDblpMention))
    assertResult(0L)(d.error(MissingDblpMapping))
    assertResult(14L)(d.matchedRows)
    assertResult(2L)(d.excludedRows)
    // The run holds w1..w6 only; the export holds w1..w7: the two w7 mentions are missing.
    val core = KnownGraph.Core.flatMap(w =>
      w.mentions.zipWithIndex.flatMap { case (r, i) => lineOf(record(w, i, r)) }
    )
    val coreRun = writeRun("core-only", Vector(core.toArray, mixedFiles(1)))
    val g = refused(
      ResolutionMappingSource.openProjected(spark, coreRun.runDir, Rid, Snapshot, kgInput())
    )
    assertResult(CollabRefusal.MappingProjectionRefused)(g.code)
    val e = g.projection.get
    assertResult(2L)(e.error(MissingDblpMapping))
    assertResult(0L)(e.error(UnexpectedDblpMention))
    assertResult(14L)(e.matchedRows)
    assertResult(16L)(e.exportMentions)
    // The refusal detail names every category with its count.
    ErrorCategories.foreach(c => assert(g.detail.contains(c + "="), c))
    assert(g.detail.contains(MissingDblpMapping + "=2"), g.detail)
    assert(g.toCollab.detail == g.detail)
  }

  test("every error category is counted, exclusions stay separate, and nothing is returned") {
    val w = (n: String) => Works.find(_.name == n).get
    def dblp(work: String, i: Int): AuthorshipRecord = record(w(work), i, w(work).mentions(i))
    val lines = Vector.newBuilder[Array[Byte]]
    // w1: 3 rows + a second row for w1/0/A (UNRESOLVED): DUPLICATE_DBLP_MAPPING x2.
    (0 until 3).foreach(i => lines += lineOf(dblp("w1", i)))
    // w2: 3 matched rows.
    (0 until 3).foreach(i => lines += lineOf(dblp("w2", i)))
    // w3: C matched; D's mention under w4's workId: DBLP_WORK_MISMATCH.
    lines += lineOf(dblp("w3", 0))
    lines += lineOf(withWork(dblp("w3", 1), KnownGraph.workId("w4")))
    // w4: no rows: MISSING_DBLP_MAPPING x2.
    // w5: D cites another DBLP snapshot (DBLP_SNAPSHOT_NOT_BOUND, and its mention is missing).
    lines += lineOf(
      withSources(dblp("w5", 0), Vector(src(SourceType.Dblp, "synthetic-other-extract-v0", "w5")))
    )
    (1 until 3).foreach(i => lines += lineOf(dblp("w5", i)))
    // w6: matched.
    lines += lineOf(dblp("w6", 0))
    // w7 (not in the export): UNEXPECTED_DBLP_MENTION x2.
    (0 until 2).foreach(i => lines += lineOf(dblp("w7", i)))
    // Two legitimate OpenAlex rows: excluded.
    lines += legitOpenAlexLine(0, accepted = true)
    lines += legitOpenAlexLine(1, accepted = false)
    // OpenAlex with an undeclared snapshot, a CROSSREF row, a row with no source entry and one with
    // two, and an OpenAlex row on an export work.
    lines += lineOf(openAlex(2, Vector(src(SourceType.OpenAlex, "openalex-undeclared-v0", "W2"))))
    lines += lineOf(openAlex(3, Vector(src(SourceType.Crossref, "crossref-v0", "W3"))))
    lines += lineOf(openAlex(4, Vector.empty))
    lines += lineOf(
      openAlex(
        5,
        Vector(
          src(SourceType.OpenAlex, SnapOa, "W5"),
          src(SourceType.Dblp, KgBinding.snapshot, "W5")
        )
      )
    )
    lines += lineOf(onExportWork())
    val dup = lineOf(withStatus(dblp("w1", 0), Some(MatchOutcome.Unresolved), None))
    val run = writeRun("every-error", Vector(lines.result().flatten.toArray, dup))
    val in = kgInput(KnownGraph.Core)
    val before = spark.sparkContext.getPersistentRDDs.keySet.toSet
    val f = refused(ResolutionMappingSource.openProjected(spark, run.runDir, Rid, Snapshot, in))
    assertResult(CollabRefusal.MappingProjectionRefused)(f.code)
    assertResult(None)(f.readerCode)
    val d = f.projection.get
    assertResult(
      Vector(
        SourceRefCountInvalid -> 2L,
        SourceTypeUndeclared -> 1L,
        NonDblpSnapshotUndeclared -> 1L,
        DblpSnapshotNotBound -> 1L,
        NonDblpRowInExport -> 1L,
        DuplicateDblpMapping -> 2L,
        UnexpectedDblpMention -> 2L,
        DblpWorkMismatch -> 1L,
        MissingDblpMapping -> 3L
      )
    )(d.errors)
    assertResult(22L)(d.totalRows)
    // Only the two legitimate OpenAlex rows are exclusions; error rows never are.
    assertResult(Vector("OPENALEX" -> 2L))(d.excludedBySourceType)
    assertResult(6L)(d.sourceErrorRows)
    assertResult(14L)(d.inScopeDblpRows)
    assertResult(5L)(d.coverageErrorRows)
    assertResult(9L)(d.matchedRows)
    assertResult(14L)(d.exportMentions)
    assertResult(11L)(d.exportMentionsWithInScopeRows)
    assertResult(statusCounts("ACCEPTED" -> 7L, "CONFLICT" -> 1L, "REJECTED" -> 1L))(
      d.projectedByStatus
    )
    assert(d.reconciles, d.render.mkString("\n"))
    assert(d.hasErrors)
    // The detail lists every category with its count.
    d.errors.foreach { case (c, n) => assert(f.detail.contains(c + "=" + n), c) }
    // The refusal released the reader's cache and the projection's own frame.
    assert(spark.sparkContext.getPersistentRDDs.keySet.toSet.subsetOf(before))
    // And the resolver returns the same typed refusal, no mapping.
    val r = CollabGraphJob.ProductionResolver.resolve(spark, resolverArgs(run), in)
    assertResult(Left(CollabRefusal.MappingProjectionRefused))(r.left.map(_.code))
    assertResult(f.detail)(r.left.get.detail)
  }

  test("source classes: the pure rule") {
    val scope = Scope(
      DeclaredSource("DBLP_EXTRACT", "DBLP", "run-a", "dblp-snap"),
      Vector(DeclaredSource("SOURCE_NORMALIZE", "OPENALEX", "run-b", "oa-snap"))
    )
    assertResult(ClassInScopeDblp)(sourceClassOf(Seq("DBLP" -> "dblp-snap"), scope))
    assertResult(DblpSnapshotNotBound)(sourceClassOf(Seq("DBLP" -> "oa-snap"), scope))
    assertResult(ClassExcluded)(sourceClassOf(Seq("OPENALEX" -> "oa-snap"), scope))
    assertResult(NonDblpSnapshotUndeclared)(sourceClassOf(Seq("OPENALEX" -> "dblp-snap"), scope))
    assertResult(SourceTypeUndeclared)(sourceClassOf(Seq("CROSSREF" -> "oa-snap"), scope))
    assertResult(SourceRefCountInvalid)(sourceClassOf(Seq.empty, scope))
    assertResult(SourceRefCountInvalid)(
      sourceClassOf(Seq("DBLP" -> "dblp-snap", "DBLP" -> "dblp-snap"), scope)
    )
    // The scope needs exactly one DBLP_EXTRACT and one SOURCE_NORMALIZE upstream.
    val ups = upstreamsBoundTo(KgBinding)
    assert(scopeOf(ups).isRight)
    assert(scopeOf(ups.filterNot(_.role == ResolutionUpstreamRole.SourceNormalize)).isLeft)
    assert(scopeOf(ups ++ ups.filter(_.role == ResolutionUpstreamRole.DblpExtract)).isLeft)
  }

  test("CLI over S2: reader, binding and usage refusals come before the projection, unchanged") {
    // The refusals TE-G1 G1-17 asserts after its first line, re-checked with the projection in the
    // resolver: none of them reaches the projection, so codes and exit codes are unchanged.
    val s2 = GraphExportReaderSpec.S2
    val bound =
      writeRun("s2-bound-cli", mixedFiles, dblp = ExtractionBinding(s2.upstreamRunId, s2.snapshot))
    def cli(
        run: Written,
        runId: String,
        snap: Option[String],
        extra: Vector[String] = Vector.empty
    ) = {
      val out = next("s2-cli-out")
      val argv = Vector(
        "--export",
        GraphExportReaderSpec.fixtureRoot(s2).toString,
        "--mapping-kind",
        "resolution",
        "--resolution-run",
        run.runDir.toString,
        "--resolution-run-id",
        runId
      ) ++ snap.toVector.flatMap(v => Vector("--resolution-snapshot", v)) ++ extra ++ Vector(
        "--windows",
        "2020-2021",
        "--checkpoint-dir",
        next("s2-cli-cp").toString,
        "--out",
        out.toString
      )
      val o = CollabGraphJob.run(
        spark,
        argv.toArray,
        CollabGraphJob.ExportSource,
        CollabGraphJob.ProductionResolver,
        Vector.empty
      )
      assert(!Files.exists(out), "an output directory was written: " + out)
      o
    }
    def refusedWith(o: CollabGraphJob.Outcome, c: String, prefix: String = ""): Unit =
      o match {
        case r @ CollabGraphJob.Refused(refusal) =>
          assertResult(3)(r.exitCode)
          assertResult(c)(refusal.code)
          assert(refusal.detail.startsWith(prefix), refusal.detail)
        case other => fail(other.toString)
      }
    def usage(o: CollabGraphJob.Outcome, text: String): Unit =
      o match {
        case u @ CollabGraphJob.Usage(p) =>
          assertResult(2)(u.exitCode)
          assert(p.contains(text), p)
        case other => fail(other.toString)
      }
    refusedWith(
      cli(bound, ResolutionRunFixture.OtherRid.value, Some(Snapshot)),
      CollabRefusal.MappingSourceRefused,
      "WRONG_RUN_ID: "
    )
    refusedWith(
      cli(bound, Rid.value, Some(s2.snapshot)),
      CollabRefusal.MappingSourceRefused,
      "WRONG_SNAPSHOT: "
    )
    refusedWith(cli(mixedRun, Rid.value, Some(Snapshot)), CollabRefusal.MappingNotBound)
    refusedWith(cli(bound, Rid.value, None), CollabRefusal.MappingSourceUnavailable)
    usage(cli(bound, "not-a-run-id", Some(Snapshot)), "--resolution-run-id is not a RunId")
    usage(
      cli(bound, Rid.value, Some(Snapshot), Vector("--snapshot", s2.snapshot)),
      "unknown flag --snapshot"
    )
    // And the first line of G1-17, under SP-PROJ-1: the bound run's rows are not S2's, so the
    // projection refuses (exit 3, nothing written) before G4.
    refusedWith(cli(bound, Rid.value, Some(Snapshot)), CollabRefusal.MappingProjectionRefused)
  }

  // ---- graph-side checks are unchanged ---------------------------------------------------------

  test("graph-side checks still apply to a projected mapping: row mismatch, coverage, G4") {
    val s = projected(
      ResolutionMappingSource.openProjected(spark, mixedRun.runDir, Rid, Snapshot, kgInput())
    )
    // G4 without the authorization, whatever the input class.
    assertResult(Left(CollabRefusal.FixtureRuleOnRealInput))(
      CollabGraph.build(spark, kgInput(), s, cfg("g4-proj")).left.map(_.code)
    )
    // SYNTHETIC input, authorized only to reach the row checks: a projected mapping built for
    // w1..w7 against an input of w1..w6 is still MAPPING_ROW_MISMATCH.
    assertResult(Left(CollabRefusal.MappingRowMismatch))(
      CollabGraph.build(spark, kgInput(KnownGraph.Core), s, authorized("mismatch")).left.map(_.code)
    )
    s.release()
    // A run of w1..w6, projected onto w1..w6, built against w1..w7: MAPPING_COVERAGE_MISMATCH.
    val core = KnownGraph.Core.flatMap(w =>
      w.mentions.zipWithIndex.flatMap { case (r, i) => lineOf(record(w, i, r)) }
    )
    val coreRun = writeRun("core-for-coverage", Vector(core.toArray, mixedFiles(1)))
    val c = projected(
      ResolutionMappingSource.openProjected(
        spark,
        coreRun.runDir,
        Rid,
        Snapshot,
        kgInput(KnownGraph.Core)
      )
    )
    assertResult(Left(CollabRefusal.MappingCoverageMismatch))(
      CollabGraph.build(spark, kgInput(), c, authorized("coverage")).left.map(_.code)
    )
    c.release()
  }

  // ---- distribution ----------------------------------------------------------------------------

  test("the projection runs count jobs only, no broadcast, and restores the session settings") {
    val recorder = new NoCollectSpec.JobRecorder
    val sc = spark.sparkContext
    spark.conf.set("spark.sql.autoBroadcastJoinThreshold", "12345")
    val keys = Vector(
      "spark.sql.autoBroadcastJoinThreshold",
      "spark.sql.adaptive.autoBroadcastJoinThreshold",
      "spark.sql.optimizer.runtime.bloomFilter.enabled"
    )
    val before = keys.map(k => k -> spark.conf.getAll.get(k))
    sc.addSparkListener(recorder)
    try {
      val s = opened(mixedRun)
      projected(ResolutionMappingSource.project(spark, s, kgInput()))
      s.release()
      val deadline = System.nanoTime() + 30L * 1000L * 1000L * 1000L
      while (recorder.inGroup(JobGroupId).isEmpty && System.nanoTime() < deadline) Thread.sleep(20L)
      Thread.sleep(200L)
      val jobs = recorder.inGroup(JobGroupId)
      assert(jobs.nonEmpty)
      val collecting = jobs.filter(n => Collecting.exists(n.startsWith))
      assert(collecting.isEmpty, collecting.mkString("\n"))
      val executions =
        recorder.all.filter(_.group == JobGroupId).map(_.executionId).filter(_.nonEmpty).distinct
      val broadcast = executions.filter(id =>
        Option(recorder.plans.get(id)).exists(_.contains("BroadcastExchange"))
      )
      assert(broadcast.isEmpty, broadcast)
    } finally {
      sc.removeSparkListener(recorder)
    }
    assertResult(before)(keys.map(k => k -> spark.conf.getAll.get(k)))
    assertResult(Some("12345"))(spark.conf.getAll.get("spark.sql.autoBroadcastJoinThreshold"))
    spark.conf.set("spark.sql.autoBroadcastJoinThreshold", "-1")
  }

  // ---- recording: manifest revision v2 ---------------------------------------------------------

  test("manifest v2: a projected run records the rule and its counts; readVerified accepts it") {
    val in = kgInput()
    val s =
      projected(ResolutionMappingSource.openProjected(spark, mixedRun.runDir, Rid, Snapshot, in))
    val built = ok(CollabGraph.build(spark, in, s, authorized("v2")))
    val out = next("v2-out")
    val w = ok(CollabOutputs.write(spark, built, hadoopPath(out), Vector("sp-proj" -> "v2")))
    s.release()
    assertResult("COMPLETE")(w.status)
    val dir = Paths.get(w.runDir.toUri)
    val m = manifestOf(dir)
    assertResult(WString(CollabOutputs.ManifestSchemaVersionV2))(field(m, "schemaVersion"))
    val p = at(m, "inputs", "mapping", "projection")
    assertResult(WString(RuleVersion))(field(p, "rule"))
    assertResult(WString(RuleStatus))(field(p, "ruleStatus"))
    val counts = field(p, "counts")
    assertResult(WNumber("18"))(field(counts, "totalRows"))
    assertResult(WNumber("2"))(field(counts, "excludedRows"))
    assertResult(WNumber("16"))(field(counts, "matchedRows"))
    assertResult(WNumber("0"))(field(counts, "errorRows"))
    assertResult(WNumber("2"))(field(field(p, "excludedBySourceType"), "OPENALEX"))
    assertResult(WNumber("1"))(field(field(p, "projectedByStatus"), "UNCOVERED"))
    ErrorCategories.foreach(c => assertResult(WNumber("0"), c)(field(field(p, "errors"), c)))
    assertResult(WNumber("16"))(field(field(m, "counts"), "mapping.rows"))
    assertResult(WString(KgBinding.runId))(field(field(p, "dblpSource"), "runId"))
    assert(CollabOutputs.readVerified(spark, hadoopPath(dir)).isRight)
    assertResult(Right(MappingContent.NotApplicable(MappingContent.OriginResolutionRun)))(
      CollabOutputs.inspectMappingContent(spark, hadoopPath(dir))
    )
    // Tampered v2 manifests are malformed.
    def code(p: JPath) = CollabOutputs.readVerified(spark, hadoopPath(p)).left.map(_.code)
    val malformed = Left(CollabRefusal.VerifyManifestMalformed)
    def editProjection(name: String)(
        f: PartialFunction[(String, WireValue), Option[(String, WireValue)]]
    ) =
      derived(dir, name)(t => editPath(t, Vector("inputs", "mapping", "projection"))(f))
    assertResult(malformed)(
      code(
        derived(dir, "no-projection")(t =>
          editPath(t, Vector("inputs", "mapping")) { case ("projection", _) =>
            None
          }
        )
      )
    )
    assertResult(malformed)(code(editProjection("rule") { case ("rule", _) =>
      Some("rule" -> WString("other-v0"))
    }))
    assertResult(malformed)(
      code(
        derived(dir, "error")(t =>
          editPath(t, Vector("inputs", "mapping", "projection", "errors")) {
            case (MissingDblpMapping, _) => Some(MissingDblpMapping -> WNumber("1"))
          }
        )
      )
    )
    assertResult(malformed)(
      code(
        derived(dir, "matched")(t =>
          editPath(t, Vector("inputs", "mapping", "projection", "counts")) {
            case ("matchedRows", _) => Some("matchedRows" -> WNumber("15"))
          }
        )
      )
    )
    assertResult(malformed)(
      code(
        derived(dir, "mapping-rows")(t =>
          editPath(t, Vector("counts")) { case ("mapping.rows", _) =>
            Some("mapping.rows" -> WNumber("18"))
          }
        )
      )
    )
    assertResult(malformed)(code(editProjection("recon") { case ("reconciliation", _) =>
      Some(
        "reconciliation" -> WArray(
          Vector(WObject(Vector("check" -> WString("x"), "passed" -> WBool(false))))
        )
      )
    }))
    assertResult(malformed)(code(editProjection("dblp-source") { case ("dblpSource", WObject(fs)) =>
      Some("dblpSource" -> WObject(fs.map {
        case ("snapshot", _) => "snapshot" -> WString("other")
        case kv              => kv
      }))
    }))
    // The untouched copy still verifies (the edits, not the copying, are what is refused).
    assertResult(Right(()))(code(derived(dir, "control")(identity)).map(_ => ()))
  }

  test("manifest: an unprojected mapping still publishes v1; a misplaced projection is refused") {
    val in = kgInput()
    // A FIXTURE mapping carrying a projection record cannot be published (nothing is written).
    val s =
      projected(ResolutionMappingSource.openProjected(spark, mixedRun.runDir, Rid, Snapshot, in))
    val d = s.projection.get
    s.release()
    val fixture = KnownGraph.mappingOf(Works)
    val claiming = new MentionMapping {
      def provenance: MappingProvenance = fixture.provenance.copy(projection = Some(d))
      def rows(spark: org.apache.spark.sql.SparkSession) = fixture.rows(spark)
    }
    val built = ok(CollabGraph.build(spark, in, claiming, cfg("fixture-claim")))
    val out = next("fixture-claim-out")
    assertResult(Left(CollabRefusal.MappingProjectionInvalid))(
      CollabOutputs.write(spark, built, hadoopPath(out), Vector.empty).left.map(_.code)
    )
    assert(!Files.exists(out))
    // The publishing rule, pure.
    val resolution = MappingProvenance(
      MentionMapping.KindResolution,
      MentionMapping.ProductionPolicyLabel,
      MentionMapping.ProductionPolicyLabel,
      Some(MentionMapping.ProductionPolicySha256),
      "REAL_SAMPLE_DERIVED",
      Rid.value,
      KgBinding.runId,
      KgBinding.snapshot,
      MappingContent.OriginResolutionRun,
      None,
      Some(d)
    )
    // SP-PROJ-2: the rule also reads the build input's provenance and the mapping's row count.
    def publishing(p: MappingProvenance) = publishingProblem(p, in.provenance, Some(d.matchedRows))
    assertResult(None)(publishing(resolution))
    assertResult(None)(publishing(resolution.copy(projection = None)))
    assert(publishing(resolution.copy(boundSnapshot = "other")).isDefined)
    assert(
      publishing(resolution.copy(contentOrigin = MappingContent.OriginInMemory)).isDefined
    )
    val withError = d.copy(errors = d.errors.map {
      case (MissingDblpMapping, _) => MissingDblpMapping -> 1L
      case kv                      => kv
    })
    assert(publishing(resolution.copy(projection = Some(withError))).isDefined)
    // A fixture mapping without a projection: v1, as before.
    val v1 = ok(CollabGraph.build(spark, in, fixture, cfg("fixture-v1")))
    val w = ok(CollabOutputs.write(spark, v1, hadoopPath(next("fixture-v1-out")), Vector.empty))
    assertResult(WString(CollabOutputs.ManifestSchemaVersion))(
      field(manifestOf(Paths.get(w.runDir.toUri)), "schemaVersion")
    )
    assert(at(manifestOf(Paths.get(w.runDir.toUri)), "inputs", "mapping") match {
      case WObject(fs) => !fs.exists(_._1 == "projection")
      case _           => false
    })
  }

  // ---- SP-PROJ-2 (record 25): repairs R1 to R4 -------------------------------------------------

  /** A SYNTHETIC input carrying a J09-style export identity (FLAT_SYNTHETIC has none of its own).
    */
  private def withExport(in: CollabInput, run: String = ExportRunA, sha: String = ExportShaA) =
    in.copy(provenance = in.provenance.copy(exportRunId = Some(run), manifestSha256 = Some(sha)))

  /** A COMPLETE v2 run of the mixed-source projection onto `withExport(kgInput())`. */
  private lazy val publishedV2: JPath = {
    val in = withExport(kgInput())
    val s =
      projected(ResolutionMappingSource.openProjected(spark, mixedRun.runDir, Rid, Snapshot, in))
    try {
      val built = ok(CollabGraph.build(spark, in, s, authorized("sp-proj-2-v2")))
      try {
        val w = ok(
          CollabOutputs.write(spark, built, hadoopPath(next("sp-proj-2-v2-out")), Vector())
        )
        assertResult("COMPLETE")(w.status)
        Paths.get(w.runDir.toUri)
      } finally built.release()
    } finally s.release()
  }

  /** A path-safe name: no Hadoop path-list or glob character (a comma is one). */
  private def slug(k: String): String = k.replaceAll("[^A-Za-z0-9.-]", "-")

  private def verifyCode(p: JPath): Either[String, Unit] =
    CollabOutputs.readVerified(spark, hadoopPath(p)).left.map(_.code).map(_ => ())

  /** Sets (Some) or removes (None) the value at `path` of a JSON object tree; a missing key is
    * added at the end of its object.
    */
  private def setAt(v: WireValue, path: List[String], value: Option[WireValue]): WireValue =
    (v, path) match {
      case (WObject(fs), k :: Nil) =>
        val kept = fs.flatMap(kv => if (kv._1 == k) value.map(k -> _).toVector else Vector(kv))
        WObject(if (fs.exists(_._1 == k)) kept else kept ++ value.map(k -> _).toVector)
      case (WObject(fs), k :: rest) =>
        WObject(fs.map { case (n, x) => if (n == k) n -> setAt(x, rest, value) else n -> x })
      case (other, _) => other
    }

  private val Pj: List[String] = List("inputs", "mapping", "projection")
  private def n(x: Long): WireValue = WNumber(x.toString)

  /** Each edit on a fresh copy of `publishedV2`: the readVerified code, or VERIFIED. */
  private def tampered(name: String, edits: (List[String], Option[WireValue])*): String =
    verifyCode(
      derived(publishedV2, slug(name))(t =>
        edits.foldLeft(t) { case (m, (p, v)) => setAt(m, p, v) }
      )
    )
      .fold(identity, _ => "VERIFIED")

  private val Malformed: String = CollabRefusal.VerifyManifestMalformed

  test("SP-PROJ-2 R3: the v2 block records the export identity; readVerified checks it") {
    val m = manifestOf(publishedV2)
    assertResult(WString(CollabOutputs.ManifestSchemaVersionV2))(field(m, "schemaVersion"))
    val e = at(m, "inputs", "mapping", "projection", "export")
    assertResult(WString(ExportRunA))(field(e, "exportRunId"))
    assertResult(WString(ExportShaA))(field(e, "manifestSha256"))
    assertResult(WString(ExportRunA))(at(m, "inputs", "exportRunId"))
    assertResult(WString(ExportShaA))(at(m, "inputs", "manifestSha256"))
    assertResult(Right(()))(verifyCode(publishedV2))
    val ex = Pj :+ "export"
    val cases = Vector(
      "export run changed" -> Seq((ex :+ "exportRunId") -> Some(WString(ExportRunB))),
      "export sha changed" -> Seq((ex :+ "manifestSha256") -> Some(WString(ExportShaB))),
      "export run null" -> Seq((ex :+ "exportRunId") -> Some(WNull)),
      "export run a number" -> Seq((ex :+ "exportRunId") -> Some(n(1))),
      "export run removed" -> Seq((ex :+ "exportRunId") -> None),
      "export sha removed" -> Seq((ex :+ "manifestSha256") -> None),
      "export block removed" -> Seq(ex -> None),
      "export block null" -> Seq(ex -> Some(WNull)),
      "input export run changed" -> Seq(List("inputs", "exportRunId") -> Some(WString(ExportRunB))),
      "input export sha null" -> Seq(List("inputs", "manifestSha256") -> Some(WNull)),
      "input export run removed" -> Seq(List("inputs", "exportRunId") -> None)
    )
    cases.foreach { case (k, edits) =>
      assertResult(Malformed, k)(tampered("r3-" + slug(k), edits: _*))
    }
    // LIMIT (stated): a rewrite that changes both records consistently is not detected.
    assertResult("VERIFIED")(
      tampered(
        "r3-consistent",
        (ex :+ "exportRunId") -> Some(WString(ExportRunB)),
        List("inputs", "exportRunId") -> Some(WString(ExportRunB))
      )
    )
    // The unchanged copy verifies (the control).
    assertResult("VERIFIED")(tampered("r3-control"))
  }

  test("SP-PROJ-2 R3: write refuses a projection of another export or of another row count") {
    val in = withExport(kgInput())
    val s =
      projected(ResolutionMappingSource.openProjected(spark, mixedRun.runDir, Rid, Snapshot, in))
    val d = s.projection.get
    assertResult((Some(ExportRunA), Some(ExportShaA)))((d.exportRunId, d.exportManifestSha256))
    def refusedWrite(k: String, r: CollabResult): Unit = {
      val out = next("r3-write-refused")
      val w = CollabOutputs.write(spark, r, hadoopPath(out), Vector.empty)
      assertResult(Left(CollabRefusal.MappingProjectionInvalid), k)(w.left.map(_.code))
      assert(!Files.exists(out), k + ": something was written")
    }
    // The projection was made on export A; the build is on another export of the same upstream
    // (the graph's binding check passes, so only the publishing rule can see it).
    Vector(
      "another export run" -> withExport(kgInput(), run = ExportRunB),
      "another export manifest" -> withExport(kgInput(), sha = ExportShaB),
      "an input with no export identity" -> kgInput()
    ).foreach { case (k, other) =>
      val r = ok(CollabGraph.build(spark, other, s, authorized("r3-" + slug(k))))
      try {
        refusedWrite(k, r)
        val problem = publishingProblem(r.mapping, r.input, Some(d.matchedRows))
        assert(problem.exists(_.contains("is not the build input's export")), k + ": " + problem)
      } finally r.release()
    }
    // The same export: the mapping's row count must equal matchedRows.
    val r = ok(CollabGraph.build(spark, in, s, authorized("r3-rows")))
    s.release()
    try {
      assertResult(16L)(r.count("mapping.rows"))
      def withCounts(c: Vector[(String, Long)]): CollabResult =
        new CollabResult(
          r.config,
          r.input,
          r.mapping,
          r.evidenceClass,
          r.tables,
          c,
          r.invariants,
          r.algorithms,
          r.shuffleEvidence,
          r.inputPartitions,
          Vector.empty
        )
      val changed = r.counts.map { case (k, v) => if (k == "mapping.rows") k -> 15L else k -> v }
      refusedWrite("mapping.rows 15", withCounts(changed))
      refusedWrite("mapping.rows absent", withCounts(r.counts.filterNot(_._1 == "mapping.rows")))
      // Pure: the same rule.
      assertResult(None)(publishingProblem(r.mapping, r.input, Some(16L)))
      assert(publishingProblem(r.mapping, r.input, Some(15L)).exists(_.contains("matchedRows 16")))
      assert(publishingProblem(r.mapping, r.input, None).isDefined)
      // Control: the rebuilt result with its own counts is published COMPLETE.
      val w =
        ok(CollabOutputs.write(spark, withCounts(r.counts), hadoopPath(next("r3-ok")), Vector()))
      assertResult("COMPLETE")(w.status)
      assertResult(Right(()))(verifyCode(Paths.get(w.runDir.toUri)))
    } finally r.release()
  }

  test("SP-PROJ-2 R1: v2 exclusions must agree with the declared sources (TE P-19)") {
    val ebs = Pj :+ "excludedBySourceType"
    val es = Pj :+ "excludedSources"
    val oa = WObject(
      Vector(
        "role" -> WString("SOURCE_NORMALIZE"),
        "sourceType" -> WString("OPENALEX"),
        "runId" -> WString(SourceNormalizeRun),
        "snapshot" -> WString(SnapOa)
      )
    )
    def withType(t: WireValue): WireValue = oa match {
      case WObject(fs) =>
        WObject(fs.map { case (k, v) => if (k == "sourceType") k -> t else k -> v })
      case other => other
    }
    val cases = Vector(
      "an exclusion moved to an undeclared type, sum kept" -> Seq(
        (ebs :+ "OPENALEX") -> Some(n(1)),
        (ebs :+ "CROSSREF") -> Some(n(1))
      ),
      "the excluded type renamed, sum kept" -> Seq(
        (ebs :+ "OPENALEX") -> None,
        (ebs :+ "CROSSREF") -> Some(n(2))
      ),
      "excludedSources emptied, rows still excluded" -> Seq(es -> Some(WArray(Vector.empty))),
      "the declared type renamed" -> Seq(es -> Some(WArray(Vector(withType(WString("CROSSREF")))))),
      "a declared source twice" -> Seq(es -> Some(WArray(Vector(oa, oa)))),
      "a declared source without a type" -> Seq(es -> Some(WArray(Vector(WObject(Vector.empty))))),
      "a declared source type not a string" -> Seq(es -> Some(WArray(Vector(withType(n(1)))))),
      "a declared source not an object" -> Seq(es -> Some(WArray(Vector(WString("OPENALEX"))))),
      "excludedSources not an array" -> Seq(es -> Some(oa)),
      "excludedSources removed" -> Seq(es -> None),
      "excludedBySourceType emptied" -> Seq(ebs -> Some(WObject(Vector.empty))),
      "excludedBySourceType emptied with counts re-summed" -> Seq(
        ebs -> Some(WObject(Vector.empty)),
        (Pj ++ List("counts", "excludedRows")) -> Some(n(0)),
        (Pj ++ List("counts", "totalRows")) -> Some(n(16))
      ),
      "a negative exclusion count" -> Seq((ebs :+ "OPENALEX") -> Some(n(-2)))
    )
    val results = cases.map { case (k, edits) => k -> tampered("r1-" + slug(k), edits: _*) }
    results.foreach { case (k, v) => assertResult(Malformed, k)(v) }
    // Consistent records verify: zero exclusions of the declared type (counts re-summed) ...
    assertResult("VERIFIED")(
      tampered(
        "r1-zero-declared",
        (ebs :+ "OPENALEX") -> Some(n(0)),
        (Pj ++ List("counts", "excludedRows")) -> Some(n(0)),
        (Pj ++ List("counts", "totalRows")) -> Some(n(16))
      )
    )
    // ... and, a stated LIMIT (internal consistency only), no declared source with no exclusion
    // at all, although the writer always declares SOURCE_NORMALIZE.
    assertResult("VERIFIED")(
      tampered(
        "r1-none-declared",
        es -> Some(WArray(Vector.empty)),
        ebs -> Some(WObject(Vector.empty)),
        (Pj ++ List("counts", "excludedRows")) -> Some(n(0)),
        (Pj ++ List("counts", "totalRows")) -> Some(n(16))
      )
    )
  }

  test("SP-PROJ-2 R2: a projection block under any revision but v2 is refused (TE P-20)") {
    val sv = List("schemaVersion")
    val V1 = CollabOutputs.ManifestSchemaVersion
    val V0 = CollabOutputs.ManifestSchemaVersionV0
    val withBlock = Vector(
      "relabelled v1" -> Seq(sv -> Some(WString(V1))),
      "relabelled v1 with an error recorded" -> Seq(
        sv -> Some(WString(V1)),
        (Pj ++ List("errors", MissingDblpMapping)) -> Some(n(5))
      ),
      "relabelled v1 with a null block" -> Seq(sv -> Some(WString(V1)), Pj -> Some(WNull)),
      "relabelled v0" -> Seq(sv -> Some(WString(V0))),
      "relabelled to an unknown revision" -> Seq(
        sv -> Some(WString("collab-graph-run-manifest-v3"))
      ),
      "revision not a string" -> Seq(sv -> Some(n(2))),
      "revision removed" -> Seq(sv -> None)
    )
    withBlock.foreach { case (k, edits) =>
      assertResult(Malformed, k)(tampered("r2-" + slug(k), edits: _*))
    }
    // STILL ACCEPTED, unchanged, once the block is gone: v1 under the v1 rules, v0 under its
    // original rules, and (CR-6 F3, open: no revision allow-list here) an unknown, non-string or
    // absent revision under no revision rule. Pinned so that a later change is visible.
    Vector(
      "v1 without the block" -> Some(WString(V1)),
      "v0 without the block" -> Some(WString(V0)),
      "unknown revision without the block" -> Some(WString("collab-graph-run-manifest-v3")),
      "non-string revision without the block" -> Some(n(2)),
      "no revision and no block" -> None
    ).foreach { case (k, v) =>
      assertResult("VERIFIED", k)(tampered("r2-" + slug(k), sv -> v, Pj -> None))
    }
    // v2 itself still needs its block.
    assertResult(Malformed)(tampered("r2-v2-without-block", Pj -> None))
  }

  test("SP-PROJ-2 R4: a projection that throws releases the reader cache; the throwable is kept") {
    val session = spark
    import session.implicits._
    val sc = spark.sparkContext
    def persistent: Set[Int] = sc.getPersistentRDDs.keySet.toSet
    val in = kgInput()
    // Every projection job reads the export's mentions; this input fails on the executors.
    val throwing = in.copy(mentions = in.mentions.map { m =>
      if (m != null) throw new IllegalStateException("sp-proj-2 planted failure")
      m
    })
    val before = persistent
    // Sensitivity control: an opened source does hold a persisted cache until released.
    val control = opened(mixedRun)
    assert((persistent -- before).nonEmpty, "the reader persisted nothing")
    control.release()
    assert(persistent.subsetOf(before))
    val e = intercept[Throwable](
      ResolutionMappingSource.openProjected(spark, mixedRun.runDir, Rid, Snapshot, throwing)
    )
    val chain = Iterator.iterate(e)(_.getCause).takeWhile(_ != null).toVector
    assert(
      chain.exists(t => String.valueOf(t.getMessage).contains("sp-proj-2 planted failure")),
      chain.map(_.toString).mkString("\n")
    )
    assert(persistent.subsetOf(before), "the reader cache was left persisted")
    // The same run still projects afterwards (nothing left half-released).
    val ok2 =
      projected(ResolutionMappingSource.openProjected(spark, mixedRun.runDir, Rid, Snapshot, in))
    assertResult(16L)(ok2.projection.get.matchedRows)
    ok2.release()
  }

  test("SP-PROJ-2 R4: releasingOnThrow rethrows the original throwable, never masks it") {
    var released = 0
    val original = new IllegalStateException("original")
    val e = intercept[IllegalStateException](
      ResolutionMappingSource.releasingOnThrow(() => released += 1)(throw original)
    )
    assert(e eq original)
    assertResult(1)(released)
    // A failing release is attached as suppressed; the original is what propagates.
    val original2 = new IllegalArgumentException("original 2")
    val e2 = intercept[IllegalArgumentException](
      ResolutionMappingSource.releasingOnThrow(() => throw new RuntimeException("release failed"))(
        throw original2
      )
    )
    assert(e2 eq original2)
    assertResult(Vector("release failed"))(e2.getSuppressed.toVector.map(_.getMessage))
    // No throw: the result is returned and nothing is released.
    assertResult(5)(ResolutionMappingSource.releasingOnThrow(() => released += 1)(5))
    assertResult(1)(released)
  }

  // ---- helpers ---------------------------------------------------------------------------------

  private def resolverArgs(w: Written): Map[String, String] =
    Map(
      "mapping-kind" -> "resolution",
      "resolution-run" -> w.runDir.toString,
      "resolution-run-id" -> Rid.value,
      "resolution-snapshot" -> Snapshot
    )

  private def cfg(name: String): CollabConfig =
    KnownGraph.config("run-0000000000000000000000000006a0a1", next("cp-" + name).toString)

  private def authorized(name: String): CollabConfig =
    cfg(name).copy(authorizeFixtureRuleOnRealInput = true)

  private def manifestOf(dir: JPath): WireValue =
    ok(
      WireJson.parse(
        new String(Files.readAllBytes(dir.resolve(CollabOutputs.ManifestFileName)), "UTF-8")
      )
    )

  private def field(v: WireValue, k: String): WireValue =
    v match {
      case WObject(fs) => fs.find(_._1 == k).map(_._2).getOrElse(fail("no field " + k))
      case other       => fail("not an object: " + other)
    }

  private def at(v: WireValue, path: String*): WireValue = path.foldLeft(v)(field)

  private def editPath(v: WireValue, path: Vector[String])(
      f: PartialFunction[(String, WireValue), Option[(String, WireValue)]]
  ): WireValue =
    v match {
      case WObject(fs) if path.isEmpty =>
        WObject(fs.flatMap(kv => if (f.isDefinedAt(kv)) f(kv).toVector else Vector(kv)))
      case WObject(fs) =>
        WObject(fs.map { case (k, x) =>
          if (k == path.head) k -> editPath(x, path.tail)(f) else k -> x
        })
      case other => other
    }

  private def derived(dir: JPath, name: String)(f: WireValue => WireValue): JPath = {
    val to = next("derived-" + name)
    GraphExportReaderSpec.copyTree(dir, to)
    val m = to.resolve(CollabOutputs.ManifestFileName)
    val tree = ok(WireJson.parse(new String(Files.readAllBytes(m), "UTF-8")))
    Files.write(m, WireJson.render(f(tree)).getBytes("UTF-8"))
    Files.deleteIfExists(m.resolveSibling("." + CollabOutputs.ManifestFileName + ".crc"))
    to
  }
}

object ResolutionMappingProjectionSpec {

  import ResolutionMappingSourceSpec.lineOf

  /** Result-stage call sites that return data to the driver (as `NoCollectSpec`). */
  val Collecting: Vector[String] = Vector(
    "collect at ",
    "collectAsList at ",
    "take at ",
    "head at ",
    "first at ",
    "toLocalIterator at ",
    "reduce at ",
    "fold at ",
    "aggregate at ",
    "treeAggregate at ",
    "treeReduce at ",
    "countByKey at ",
    "countByValue at ",
    "isEmpty at ",
    "tail at "
  )

  private val sourceNormalize: RrcUpstream =
    ResolutionRunSamples.upstreams.find(_.role == ResolutionUpstreamRole.SourceNormalize).get

  /** The SOURCE_NORMALIZE upstream's snapshot and run in the fixture's completion. */
  val SnapOa: String = sourceNormalize.snapshot
  val SourceNormalizeRun: String = sourceNormalize.runId.value

  /** SP-PROJ-2: two export identities of the same upstream (SYNTHETIC values, test-only). */
  val ExportRunA: String = "run-000000000000000000000000006e0a01"
  val ExportRunB: String = "run-000000000000000000000000006e0b01"
  val ExportShaA: String = "sha256:" + "a" * 64
  val ExportShaB: String = "sha256:" + "b" * 64

  def src(t: SourceType, snapshot: String, record: String): SourceRef =
    ok(SourceRef.create(t, snapshot, "synthetic/proj/" + record))

  private def provenance(sources: Vector[SourceRef]): Provenance =
    ok(
      Provenance.create(
        ResolutionOutputs.Producer,
        sources,
        if (sources.isEmpty) Some(Rid.value) else None,
        Rid,
        Some(ResolutionOutputs.PolicyLabel),
        None,
        None,
        None
      )
    )

  private def rebuild(
      a: AuthorshipRecord,
      workId: WorkId = null,
      researcherId: Option[ResearcherId] = null,
      resolution: Option[MatchOutcome] = null,
      prov: Provenance = null
  ): AuthorshipRecord =
    ok(
      AuthorshipRecord.create(
        Option(workId).getOrElse(a.workId),
        a.mentionId,
        a.position,
        a.year,
        Option(researcherId).getOrElse(a.researcherId),
        Option(resolution).getOrElse(a.resolution),
        None,
        Option(prov).getOrElse(a.provenance)
      )
    )

  def withSources(a: AuthorshipRecord, sources: Vector[SourceRef]): AuthorshipRecord =
    rebuild(a, prov = provenance(sources))

  def withWork(a: AuthorshipRecord, work: String): AuthorshipRecord =
    rebuild(a, workId = ok(WorkId.parse(work)))

  def withStatus(
      a: AuthorshipRecord,
      resolution: Option[MatchOutcome],
      researcher: Option[ResearcherId]
  ): AuthorshipRecord = rebuild(a, researcherId = researcher, resolution = resolution)

  /** A synthetic OpenAlex authorship at `position` of `openalex:W7700001`, with these sources. */
  def openAlex(
      position: Int,
      sources: Vector[SourceRef],
      accepted: Boolean = false
  ): AuthorshipRecord = {
    val wid = ok(WorkId.parse("openalex:W7700001"))
    ok(
      AuthorshipRecord.create(
        wid,
        ok(StableIds.mentionId(wid, position, "OA" + position)),
        position,
        Some(2020),
        if (accepted) Some(ok(ResearcherId.parse(KnownGraph.ResearcherOf("A")))) else None,
        if (accepted) Some(MatchOutcome.Accepted) else None,
        None,
        provenance(sources)
      )
    )
  }

  /** A legitimate OpenAlex line: one OPENALEX entry with the SOURCE_NORMALIZE snapshot. */
  def legitOpenAlexLine(position: Int, accepted: Boolean): Array[Byte] =
    lineOf(openAlex(position, Vector(src(SourceType.OpenAlex, SnapOa, "W" + position)), accepted))

  /** An OpenAlex-sourced row (legitimate snapshot) on the export's work w6: NON_DBLP_ROW_IN_EXPORT.
    */
  def onExportWork(): AuthorshipRecord = {
    val wid = ok(WorkId.parse(KnownGraph.workId("w6")))
    ok(
      AuthorshipRecord.create(
        wid,
        ok(StableIds.mentionId(wid, 5, "Z")),
        5,
        Some(2021),
        None,
        None,
        None,
        provenance(Vector(src(SourceType.OpenAlex, SnapOa, "W6")))
      )
    )
  }
}
