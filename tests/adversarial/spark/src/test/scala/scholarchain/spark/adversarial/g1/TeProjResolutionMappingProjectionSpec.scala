package scholarchain.spark.adversarial.g1

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path => JPath, Paths}

import scala.collection.JavaConverters._

import org.apache.spark.sql.SparkSession
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.adversarial.spark.collab.{Te1, Te1Json}
import scholarchain.domain._
import scholarchain.domain.ResolutionRunSamples.OutcomeArgs
import scholarchain.domain.WireValue._
import scholarchain.spark.{ResolutionAcceptance, ResolutionRunFixture}
import scholarchain.spark.ResolutionReader.RefusalCode
import scholarchain.spark.collab._
import scholarchain.spark.collab.CollabGraphJob.{Done, Refused}
import scholarchain.spark.collab.CollabTestSupport.{hadoopPath, ok}
import scholarchain.spark.collab.ResolutionMappingProjection.{DeclaredSource, Diagnostics, Scope}
import scholarchain.spark.collab.ResolutionMappingSource.{ExtractionBinding, Refusal}

import Te1Json._

/** TE-PROJ-1 (phase-06 integration-01, orchestrator record 21): independent adversarial tests of
  * the SP-PROJ-1 LOCAL G1 mapping projection, `ResolutionMappingProjection`,
  * `ResolutionMappingSource.project` / `openProjected`, `CollabGraphJob.ProductionResolver` and the
  * DRAFT manifest revision `collab-graph-run-manifest-v2`, against the owner's list (record 17
  * section 4).
  *
  * Build variant: `sparkAnalytics`, Scala 2.12, `core212` only. Public API only; the package
  * matches the gate's `scholarchain.spark.adversarial.g1.*` filter.
  *
  * Expectations are this file's own, formed from the owner order (record 17 section 2), the
  * contracts (SourceRef, SourceType, AuthorshipRecord, Provenance, ResolutionUpstreamRole) and the
  * policy's statement that an authorship line cites exactly one `provenance.sources` entry of its
  * run of origin. Every code, category, rule and status literal is written out here. The
  * implementer's report (record 20) was not read before these tests were written.
  *
  * SYNTHETIC FIXTURE EVIDENCE ONLY. Each resolution run is written with the `core212` encoders
  * through `ResolutionRunFixture.write` (Phase 5 goldens for the five non-AUTHORSHIPS artifacts);
  * the AUTHORSHIPS lines are this file's own records. The runs state the accepted policy SHA-256
  * and REAL_SAMPLE_DERIVED so that the production reader opens them; their bytes are synthetic. No
  * real cohort artifact is read. The only builds that pass the fixture-rule authorization use the
  * SYNTHETIC TE-1 input.
  *
  * P-19 and P-20 (DEFECT-PROBE) are kept even when they fail: each exposes a gap in the v2 manifest
  * rule of `CollabOutputs.readVerified` (owner: spark-engineer), reported in TE-PROJ-1.
  *
  * Fixture (work: year: mentions). `X` is ACCEPTED to X; `^t` null resolution; `?t` UNRESOLVED;
  * `!t` REJECTED; `%t` CONFLICT. Export = these four works (11 mentions):
  *   - pj/w1: 2020: A, B, ^u1
  *   - pj/w2: 2021: B, C, ?r1
  *   - pj/w3: 2021: A, !x1, %c1
  *   - pj/w4: 2020: C, D
  */
class TeProjResolutionMappingProjectionSpec extends AnyFunSuite with LocalSparkSuite {

  // ---- literals (written out, never read from the implementation) -------------------------------

  private val Rule = "dblp-source-projection-v0"
  private val V0 = "collab-graph-run-manifest-v0"
  private val V1 = "collab-graph-run-manifest-v1"
  private val V2 = "collab-graph-run-manifest-v2"
  private val ProjectionRefused = "MAPPING_PROJECTION_REFUSED"
  private val ProjectionInvalid = "MAPPING_PROJECTION_INVALID"
  private val SourceRefused = "MAPPING_SOURCE_REFUSED"
  private val NotBound = "MAPPING_NOT_BOUND"
  private val RowMismatch = "MAPPING_ROW_MISMATCH"
  private val CoverageMismatch = "MAPPING_COVERAGE_MISMATCH"
  private val G4 = "FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED"
  private val Malformed = "VERIFY_MANIFEST_MALFORMED"
  private val ResolutionRun = "RESOLUTION_RUN"
  private val RealDerived = "REAL_SAMPLE_DERIVED"
  private val Uncovered = "UNCOVERED"

  private val RefCount = "SOURCE_REF_COUNT_INVALID"
  private val TypeUndeclared = "SOURCE_TYPE_UNDECLARED"
  private val NonDblpSnap = "NON_DBLP_SNAPSHOT_UNDECLARED"
  private val DblpSnap = "DBLP_SNAPSHOT_NOT_BOUND"
  private val NonDblpInExport = "NON_DBLP_ROW_IN_EXPORT"
  private val Duplicate = "DUPLICATE_DBLP_MAPPING"
  private val Unexpected = "UNEXPECTED_DBLP_MENTION"
  private val WorkMismatch = "DBLP_WORK_MISMATCH"
  private val Missing = "MISSING_DBLP_MAPPING"

  private val Categories: Vector[String] = Vector(
    RefCount,
    TypeUndeclared,
    NonDblpSnap,
    DblpSnap,
    NonDblpInExport,
    Duplicate,
    Unexpected,
    WorkMismatch,
    Missing
  )
  private val SourceCategories =
    Set(RefCount, TypeUndeclared, NonDblpSnap, DblpSnap, NonDblpInExport)
  private val CoverageCategories = Set(Duplicate, Unexpected, WorkMismatch)

  private val StatusNames: Set[String] =
    Set("ACCEPTED", "CONFLICT", "REJECTED", Uncovered, "UNRESOLVED")

  private lazy val AcceptedSha: String = {
    assertResult(1)(ResolutionAcceptance.Production.Accepted.size)
    ResolutionAcceptance.Production.Accepted.head
  }

  // ---- identities --------------------------------------------------------------------------------

  private def rid(s: String): RunId = ok(RunId.parse(s))

  /** The export's binding (TE-1's synthetic input upstream) = the run's DBLP_EXTRACT upstream. */
  private val Export = ExtractionBinding(Te1.Upstream, Te1.Snapshot)

  /** The run's SOURCE_NORMALIZE (OpenAlex J02) upstream. */
  private val OaRun: String = Te1.runId(0x9e0aL)
  private val OaSnap: String = "te-proj-openalex-v0"

  /** The J11 run's OWN identity, with a composite snapshot. */
  private val J11Run: String = Te1.runId(0x9e11L)
  private val J11Snap: String = Te1.Snapshot + "__" + OaSnap
  private val OtherRun: String = Te1.runId(0x9e12L)
  private val OtherSnap: String = "te-proj-other-extract-v0"

  // ---- fixture -----------------------------------------------------------------------------------

  private val Works: Vector[Te1.Work] = Vector(
    Te1.work("pj/w1", 2020, "A", "B", "^u1"),
    Te1.work("pj/w2", 2021, "B", "C", "?r1"),
    Te1.work("pj/w3", 2021, "A", "!x1", "%c1"),
    Te1.work("pj/w4", 2020, "C", "D")
  )
  private val ExtraWork: Te1.Work = Te1.work("pj/w5", 2021, "A", "E")

  private val ExpectedRows: Vector[MappingRow] = Te1.mappingRows(Works).sortBy(_.mentionId)

  private def input: CollabInput = Te1.inputOf(spark, Works)
  private def inputOf(ws: Vector[Te1.Work]): CollabInput = Te1.inputOf(spark, ws)

  private def withProvenance(in: CollabInput)(f: InputProvenance => InputProvenance) =
    in.copy(provenance = f(in.provenance))

  private def outcomeOf(raw: String): Option[MatchOutcome] =
    raw.headOption match {
      case Some('^') => None
      case Some('?') => Some(MatchOutcome.Unresolved)
      case Some('!') => Some(MatchOutcome.Rejected)
      case Some('%') => Some(MatchOutcome.Conflict)
      case _         => Some(MatchOutcome.Accepted)
    }

  private def src(t: SourceType, snapshot: String, record: String): SourceRef =
    ok(SourceRef.create(t, snapshot, record))

  private def record(
      workId: String,
      mentionId: String,
      position: Int,
      year: Option[Int],
      researcher: Option[String],
      resolution: Option[MatchOutcome],
      sources: Vector[SourceRef],
      pointer: Option[String] = None
  ): AuthorshipRecord =
    ok(
      AuthorshipRecord.create(
        ok(WorkId.parse(workId)),
        ok(MentionId.parse(mentionId)),
        position,
        year,
        researcher.map(r => ok(ResearcherId.parse(r))),
        resolution,
        None,
        ok(
          Provenance.create(
            ResolutionOutputs.Producer,
            sources,
            pointer,
            rid(J11Run),
            Some(ResolutionOutputs.PolicyLabel),
            None,
            None,
            None
          )
        )
      )
    )

  private def lineOf(r: AuthorshipRecord): Array[Byte] =
    ResolutionWire.encodeLine(AuthorshipRecord, r) ++ Array[Byte](0x0a)

  private def work(name: String): Te1.Work = (Works :+ ExtraWork).find(_.name == name).get

  /** The DBLP line of mention `i` of `name`, under `snapshot` (default: the bound extraction). */
  private def dblp(
      name: String,
      i: Int,
      snapshot: String = Te1.Snapshot,
      workIdOverride: Option[String] = None,
      researcherOverride: Option[Option[String]] = None,
      sources: Option[Vector[SourceRef]] = None
  ): AuthorshipRecord = {
    val w = work(name)
    val raw = w.mentions(i)
    record(
      workIdOverride.getOrElse(Te1.wid(w.name)),
      Te1.mid(w.name, i, raw),
      i,
      w.year,
      researcherOverride.getOrElse(Te1.researcherOf(raw).map(Te1.rid)),
      outcomeOf(raw),
      sources.getOrElse(Vector(src(SourceType.Dblp, snapshot, "te-proj/" + w.name + "/" + i)))
    )
  }

  /** A DBLP line for a work outside the export (an unexpected mention). */
  private def dblpOutside(name: String, i: Int, raw: String, snapshot: String = Te1.Snapshot) =
    record(
      Te1.wid(name),
      Te1.mid(name, i, raw),
      i,
      Some(2020),
      Te1.researcherOf(raw).map(Te1.rid),
      outcomeOf(raw),
      Vector(src(SourceType.Dblp, snapshot, "te-proj/" + name + "/" + i))
    )

  /** An OpenAlex-work line `n`, ACCEPTED to `who`, with the given sources (default: one declared
    * OPENALEX entry).
    */
  private def oa(
      n: Int,
      who: String = "A",
      sources: Option[Vector[SourceRef]] = None,
      pointer: Option[String] = None,
      mentionIdOverride: Option[String] = None,
      workIdOverride: Option[String] = None
  ): AuthorshipRecord = {
    val wid = workIdOverride.getOrElse("openalex:W99" + "%05d".format(n))
    val mid =
      mentionIdOverride.getOrElse(ok(StableIds.mentionId(ok(WorkId.parse(wid)), 0, who)).value)
    record(
      wid,
      mid,
      0,
      Some(2021),
      Some(Te1.rid(who)),
      Some(MatchOutcome.Accepted),
      sources.getOrElse(Vector(src(SourceType.OpenAlex, OaSnap, "W99" + n))),
      pointer
    )
  }

  /** Every DBLP export line, in work order. */
  private def allDblp: Vector[AuthorshipRecord] =
    for {
      w <- Works
      i <- w.mentions.indices.toVector
    } yield dblp(w.name, i)

  private def bytesOf(rs: Vector[AuthorshipRecord]): Array[Byte] = rs.flatMap(lineOf).toArray

  // ---- runs --------------------------------------------------------------------------------------

  private val AuthorshipDir: String = ResolutionRunFixture.Output + "/authorships/"

  private def filesWith(authorships: Vector[Array[Byte]]): Vector[(String, Array[Byte])] =
    ResolutionRunFixture.defaultFiles.filterNot(_._1.startsWith(AuthorshipDir)) ++
      authorships.zipWithIndex.map { case (b, i) =>
        ResolutionRunFixture.part(ResolutionArtifact.Authorships, i) -> b
      }

  /** The Phase 5 sample upstreams with DBLP_EXTRACT and SOURCE_NORMALIZE set. */
  private def upstreams(
      dblpBinding: ExtractionBinding = Export,
      normalize: ExtractionBinding = ExtractionBinding(OaRun, OaSnap)
  ): Vector[RrcUpstream] =
    ResolutionRunSamples.upstreams.map { u =>
      if (u.role == ResolutionUpstreamRole.DblpExtract)
        u.copy(runId = rid(dblpBinding.runId), snapshot = dblpBinding.snapshot)
      else if (u.role == ResolutionUpstreamRole.SourceNormalize)
        u.copy(runId = rid(normalize.runId), snapshot = normalize.snapshot)
      else u
    }

  private lazy val base: JPath = freshDir("proj")
  private var counter = 0

  private def next(name: String): JPath = {
    counter += 1
    base.resolve(name + "-" + counter)
  }

  /** Writes a run; `files` are AUTHORSHIPS files, each a vector of records. */
  private def writeRun(
      name: String,
      files: Vector[Vector[AuthorshipRecord]],
      ups: Vector[RrcUpstream] = upstreams()
  ): ResolutionRunFixture.Written =
    writeRawRun(name, files.map(bytesOf), ups)

  private def writeRawRun(
      name: String,
      files: Vector[Array[Byte]],
      ups: Vector[RrcUpstream] = upstreams()
  ): ResolutionRunFixture.Written =
    ResolutionRunFixture.write(
      next(name),
      files = filesWith(files),
      policySha256 = AcceptedSha,
      completionRunId = rid(J11Run),
      completionSnapshot = J11Snap,
      outcome = (a: OutcomeArgs) => a.copy(runId = rid(J11Run), snapshot = J11Snap),
      upstreams = ups,
      evidenceClass = RealDerived
    )

  private def openProjected(
      w: ResolutionRunFixture.Written,
      in: CollabInput = input
  ): Either[Refusal, ResolutionMappingSource] =
    ResolutionMappingSource.openProjected(spark, w.runDir, rid(J11Run), J11Snap, in)

  private def openPlain(
      w: ResolutionRunFixture.Written,
      expected: Option[ExtractionBinding] = Some(Export)
  ): Either[Refusal, ResolutionMappingSource] =
    ResolutionMappingSource.open(spark, w.runDir, rid(J11Run), J11Snap, expected)

  private def opened(r: Either[Refusal, ResolutionMappingSource]): ResolutionMappingSource =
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

  private def persisted: Set[Int] = spark.sparkContext.getPersistentRDDs.keySet.toSet

  private def code(e: Either[CollabRefusal, _]): String = e.fold(_.code, _ => "RIGHT")

  private def resolverArgs(w: ResolutionRunFixture.Written): Map[String, String] =
    Map(
      "mapping-kind" -> "resolution",
      "resolution-run" -> w.runDir.toString,
      "resolution-run-id" -> J11Run,
      "resolution-snapshot" -> J11Snap
    )

  private def cfg(name: String, authorize: Boolean = false): CollabConfig =
    Te1
      .config(
        Te1.runId(0x9e1900L + counter.toLong),
        next("cp-" + name).toString,
        Vector(TimeWindowSpec(2020, 2020), TimeWindowSpec(2021, 2021), TimeWindowSpec(2020, 2021)),
        Vector(Te1.q("A", "D"))
      )
      .copy(authorizeFixtureRuleOnRealInput = authorize)

  // ---- independent checks of a diagnostics value -------------------------------------------------

  /** This file's own reconciliation, from the owner order's statement of the counts. */
  private def assertReconciles(d: Diagnostics, clue: Any): Unit = {
    val err = d.errors.toMap
    assertResult(Categories.toSet, clue)(err.keySet)
    assertResult(Categories.size, clue)(d.errors.size)
    assertResult(StatusNames, clue)(d.projectedByStatus.map(_._1).toSet)
    val excluded = d.excludedBySourceType.map(_._2).sum
    val sourceErrors = SourceCategories.toVector.map(err).sum
    val coverageErrors = CoverageCategories.toVector.map(err).sum
    assertResult(d.totalRows, clue)(excluded + d.inScopeDblpRows + sourceErrors)
    assertResult(d.inScopeDblpRows, clue)(d.matchedRows + coverageErrors)
    assertResult(d.exportMentions, clue)(err(Missing) + d.exportMentionsWithInScopeRows)
    assertResult(d.matchedRows, clue)(d.projectedByStatus.map(_._2).sum)
    assert(d.reconciles, clue + ": " + d.render.mkString("\n"))
    assert(d.reconciliation.nonEmpty && d.reconciliation.forall(_._2), clue)
  }

  /** A projection refusal with exactly the non-zero categories `errs`, typed and reconciled. */
  private def assertRefusedWith(
      f: Refusal,
      errs: Map[String, Long],
      excluded: Long,
      clue: Any
  ): Diagnostics = {
    assertResult(ProjectionRefused, clue)(f.code)
    assertResult(None, clue)(f.readerCode)
    val d = f.projection.getOrElse(fail(clue + ": no diagnostics on " + f))
    assertResult(Categories.map(c => c -> errs.getOrElse(c, 0L)).toMap, clue)(d.errors.toMap)
    assert(d.hasErrors, clue)
    assertResult(excluded, clue)(d.excludedRows)
    assertReconciles(d, clue)
    // The detail lists EVERY category with its count, zeros included.
    Categories.foreach { c =>
      assert(f.detail.contains(c + "=" + errs.getOrElse(c, 0L)), clue + ": " + f.detail)
    }
    assert(f.detail.startsWith(Rule + " refused: "), clue + ": " + f.detail)
    assertResult(ProjectionRefused, clue)(f.toCollab.code)
    d
  }

  // ================================================================================================
  // (1) Valid mixed-source input; correct DBLP binding and exact export coverage.

  /** DBLP w1, w2 + one OpenAlex line; DBLP w3, w4; an OpenAlex-only file of two lines. */
  private def mixedFiles: Vector[Vector[AuthorshipRecord]] =
    Vector(
      allDblp.take(6) :+ oa(1),
      allDblp.drop(6),
      Vector(oa(2, "B"), oa(3, "Q"))
    )

  private lazy val mixedRun: ResolutionRunFixture.Written = writeRun("mixed", mixedFiles)

  test(
    "P-01 valid mixed-source run: exactly the export's DBLP rows, OpenAlex excluded and counted"
  ) {
    assertResult(11)(allDblp.size)
    val before = persisted
    val s = opened(openProjected(mixedRun))
    assertResult(Export)(s.binding)
    assertResult(ExpectedRows)(rowsOf(s))
    val d = s.projection.getOrElse(fail("no projection on a projected source"))
    assertResult(Some(d))(s.provenance.projection)
    assertResult(Rule)(d.ruleVersion)
    assertResult(14L)(d.totalRows)
    assertResult(Vector("OPENALEX" -> 3L))(d.excludedBySourceType)
    assertResult(3L)(d.excludedRows)
    assertResult(11L)(d.inScopeDblpRows)
    assertResult(11L)(d.matchedRows)
    assertResult(11L)(d.exportMentions)
    assertResult(11L)(d.exportMentionsWithInScopeRows)
    assertResult(
      Map("ACCEPTED" -> 7L, "CONFLICT" -> 1L, "REJECTED" -> 1L, Uncovered -> 1L, "UNRESOLVED" -> 1L)
    )(d.projectedByStatus.toMap)
    assert(!d.hasErrors, d.render)
    assertResult(0L)(d.errorRows)
    assertReconciles(d, "P-01")
    // The rule reads the declared sources from the completion's upstreams.
    assertResult(DeclaredSource("DBLP_EXTRACT", "DBLP", Export.runId, Export.snapshot))(
      d.scope.dblp
    )
    assertResult(Vector(DeclaredSource("SOURCE_NORMALIZE", "OPENALEX", OaRun, OaSnap)))(
      d.scope.nonDblp
    )
    // Everything else in the provenance is the unprojected adapter's, unchanged.
    val plain = opened(openPlain(mixedRun))
    assertResult(plain.provenance.copy(projection = Some(d)))(s.provenance)
    assertResult(ResolutionRun)(s.provenance.contentOrigin)
    assertResult(None)(s.provenance.contentSha256)
    // The unprojected source of the same run keeps all 14 rows (no silent filter in `open`).
    assertResult(14)(rowsOf(plain).size)
    plain.release()
    s.release()
    assertResult(before)(persisted)
  }

  test(
    "P-02 verification precedes projection: a defect only in a non-DBLP line or file is refused"
  ) {
    val good = mixedFiles
    val oaOnly = bytesOf(good(2))
    val ridB = Te1.rid("B")
    def sub(bytes: Array[Byte], from: String, to: String) =
      ResolutionRunFixture.replaced(bytes, from, to)
    // Lines that the codec cannot decode, placed ONLY in the OpenAlex-only file.
    val decodeCases: Vector[(String, Array[Byte])] = Vector(
      "OpenAlex ACCEPTED without researcher" ->
        sub(oaOnly, "\"researcherId\":\"" + ridB + "\"", "\"researcherId\":null"),
      "OpenAlex unknown source type wire" -> sub(oaOnly, "\"OPENALEX\"", "\"OPEN_ALEX\""),
      "OpenAlex lower-case resolution" -> sub(oaOnly, "\"ACCEPTED\"", "\"accepted\""),
      "OpenAlex truncated line" -> (oaOnly.take(oaOnly.length - 10) ++ Array[Byte](0x0a))
    )
    val before = persisted
    decodeCases.foreach { case (k, bad) =>
      val w = writeRawRun("oa-defect", Vector(bytesOf(good(0)), bytesOf(good(1)), bad))
      val f = refused(openProjected(w))
      assertResult(SourceRefused, k)(f.code)
      assertResult(Some(RefusalCode.RecordDecodeFailed), k)(f.readerCode)
      assertResult(None, k)(f.projection)
      // The production resolver surfaces the same reader refusal, never a projection result.
      val r = CollabGraphJob.ProductionResolver.resolve(spark, resolverArgs(w), input)
      assertResult(SourceRefused, k)(code(r))
      assert(r.left.get.detail.startsWith("RECORD_DECODE_FAILED: "), k + ": " + r)
    }
    // A listed OpenAlex-only file changed after publication (same length): the reader's WRONG_HASH.
    val changed = writeRun("oa-changed", good)
    val oaPath =
      changed.runDir.resolve(ResolutionRunFixture.part(ResolutionArtifact.Authorships, 2))
    val q = Te1.rid("Q")
    val now = Files.readAllBytes(oaPath)
    val after = ResolutionRunFixture.replaced(now, q, q.replace("scr1:51", "scr1:52"))
    assertResult(now.length)(after.length)
    Files.write(oaPath, after)
    val hc = refused(openProjected(changed))
    assertResult(SourceRefused)(hc.code)
    assertResult(Some(RefusalCode.WrongHash))(hc.readerCode)
    // An unlisted file holding only a valid OpenAlex line.
    val unlisted = writeRun("oa-unlisted", good)
    Files.write(unlisted.runDir.resolve(AuthorshipDir + "part-r-00007"), bytesOf(Vector(oa(7))))
    assertResult(Some(RefusalCode.UnlistedFile))(refused(openProjected(unlisted)).readerCode)
    // The listed OpenAlex-only file deleted.
    val deleted = writeRun("oa-deleted", good)
    Files.delete(
      deleted.runDir.resolve(ResolutionRunFixture.part(ResolutionArtifact.Authorships, 2))
    )
    assertResult(Some(RefusalCode.MissingFile))(refused(openProjected(deleted)).readerCode)
    // No reader cache is left behind by any refusal.
    assertResult(before)(persisted)
  }

  test("P-03 invalid out-of-scope input through the CLI: reader refusal, exit 3, nothing written") {
    val good = mixedFiles
    val bad = ResolutionRunFixture.replaced(bytesOf(good(2)), "\"OPENALEX\"", "\"OPEN_ALEX\"")
    val w = writeRawRun("cli-oa-defect", Vector(bytesOf(good(0)), bytesOf(good(1)), bad))
    val out = next("cli-out")
    val o = runCli(w, out, authorize = true)
    o match {
      case r @ Refused(refusal) =>
        assertResult(3)(r.exitCode)
        assertResult(SourceRefused)(refusal.code)
        assert(refusal.detail.startsWith("RECORD_DECODE_FAILED: "), refusal.detail)
      case other => fail(other.toString)
    }
    assert(!Files.exists(out))
  }

  // ================================================================================================
  // (2) Incorrect extraction run and snapshot.

  test("P-04 incorrect extraction run or snapshot at the binding is MAPPING_NOT_BOUND, no rows") {
    val before = persisted
    Vector(
      "export upstream run differs" -> withProvenance(input)(_.copy(upstreamRunId = OtherRun)),
      "export snapshot differs" -> withProvenance(input)(_.copy(snapshot = OtherSnap)),
      "export snapshot is the J11 composite" -> withProvenance(input)(_.copy(snapshot = J11Snap)),
      "export snapshot is the OpenAlex snapshot" -> withProvenance(input)(
        _.copy(snapshot = OaSnap)
      ),
      "export run is the OpenAlex run" -> withProvenance(input)(_.copy(upstreamRunId = OaRun))
    ).foreach { case (k, in) =>
      val f = refused(openProjected(mixedRun, in))
      assertResult(NotBound, k)(f.code)
      assertResult(None, k)(f.projection)
    }
    // The run's DBLP_EXTRACT names another run, or another snapshot.
    Vector(
      "DBLP_EXTRACT run differs" -> Export.copy(runId = OtherRun),
      "DBLP_EXTRACT snapshot differs" -> Export.copy(snapshot = OtherSnap)
    ).foreach { case (k, b) =>
      val w = writeRun("dblp-extract", mixedFiles, upstreams(dblpBinding = b))
      assertResult(NotBound, k)(refused(openProjected(w)).code)
      // `project` on a source opened without an expected binding repeats the check.
      val s = opened(openPlain(w, expected = None))
      assertResult(b, k)(s.binding)
      val p = ResolutionMappingSource.project(spark, s, input)
      assert(p.isLeft, k)
      assertResult(NotBound, k)(p.left.get.code)
      s.release()
    }
    // SOURCE_NORMALIZE naming the export's extraction does not bind anything.
    val swapped = writeRun(
      "normalize-is-export",
      Vector(allDblp),
      upstreams(dblpBinding = ExtractionBinding(OtherRun, OtherSnap), normalize = Export)
    )
    assertResult(NotBound)(refused(openProjected(swapped)).code)
    assertResult(before)(persisted)
  }

  test("P-05 a DBLP row under a wrong snapshot is an error, never in scope or excluded") {
    // Every DBLP row under another snapshot (the extraction binding itself is right).
    val all = writeRun("all-wrong-snap", Vector(allDblp.map(r => reSnap(r, OtherSnap)) :+ oa(1)))
    val d = assertRefusedWith(
      refused(openProjected(all)),
      Map(DblpSnap -> 11L, Missing -> 11L),
      1L,
      "all wrong"
    )
    assertResult(0L)(d.inScopeDblpRows)
    assertResult(0L)(d.matchedRows)
    // One row under the J11 composite snapshot; one under the OpenAlex upstream's snapshot.
    Vector("composite J11 snapshot" -> J11Snap, "OpenAlex upstream snapshot" -> OaSnap).foreach {
      case (k, snap) =>
        val rs = allDblp.updated(10, dblp("pj/w4", 1, snapshot = snap))
        val w = writeRun("one-wrong-snap", Vector(rs))
        val dd =
          assertRefusedWith(refused(openProjected(w)), Map(DblpSnap -> 1L, Missing -> 1L), 0L, k)
        assertResult(10L, k)(dd.matchedRows)
    }
  }

  private def reSnap(r: AuthorshipRecord, snap: String): AuthorshipRecord =
    record(
      r.workId.value,
      r.mentionId.value,
      r.position,
      r.year,
      r.researcherId.map(_.value),
      r.resolution,
      r.provenance.sources.map(s => src(s.sourceType, snap, s.recordId))
    )

  // ================================================================================================
  // (3) DBLP rows absent from the export; missing expected DBLP mappings.

  test("P-06 DBLP rows absent from the export are UNEXPECTED or WORK_MISMATCH, never matched") {
    // The export lacks w4 (2 mentions) that the run maps.
    val sub = assertRefusedWith(
      refused(openProjected(mixedRun, inputOf(Works.take(3)))),
      Map(Unexpected -> 2L),
      3L,
      "export subset"
    )
    assertResult(9L)(sub.matchedRows)
    // A DBLP mention of a work that is not in the export, and a new mention on an export work.
    val extra = writeRun(
      "unexpected",
      Vector(allDblp :+ dblpOutside("pj/w9", 0, "E") :+ dblpOutside("pj/w4", 7, "F"))
    )
    // dblpOutside("pj/w4", 7, ...) names the export work w4 but a mention the export lacks.
    assertRefusedWith(refused(openProjected(extra)), Map(Unexpected -> 2L), 0L, "unexpected")
    // An export mention whose row names another export work, or a work outside the export.
    Vector("another export work" -> Te1.wid("pj/w1"), "a work outside" -> Te1.wid("pj/w9"))
      .foreach { case (k, wid) =>
        val rs = allDblp.updated(6, dblp("pj/w3", 0, workIdOverride = Some(wid)))
        val w = writeRun("work-mismatch", Vector(rs))
        val d = assertRefusedWith(refused(openProjected(w)), Map(WorkMismatch -> 1L), 0L, k)
        assertResult(10L, k)(d.matchedRows)
        assertResult(11L, k)(d.exportMentionsWithInScopeRows)
      }
  }

  test("P-07 missing expected DBLP mappings are MISSING_DBLP_MAPPING, counted per export mention") {
    val one = writeRun("missing-one", Vector(allDblp.patch(4, Nil, 1) :+ oa(1)))
    val d1 = assertRefusedWith(refused(openProjected(one)), Map(Missing -> 1L), 1L, "one")
    assertResult(10L)(d1.matchedRows)
    assertResult(10L)(d1.exportMentionsWithInScopeRows)
    // The export has a fifth work the run does not map.
    assertRefusedWith(
      refused(openProjected(mixedRun, inputOf(Works :+ ExtraWork))),
      Map(Missing -> 2L),
      3L,
      "export superset"
    )
    // A run with OpenAlex rows only.
    val oaOnly = writeRun("oa-only", Vector(Vector(oa(1), oa(2, "B"))))
    val d3 = assertRefusedWith(refused(openProjected(oaOnly)), Map(Missing -> 11L), 2L, "oa only")
    assertResult(0L)(d3.inScopeDblpRows)
  }

  // ================================================================================================
  // (4) Null resolution remains UNCOVERED; canonical IDs and other statuses unchanged.

  test("P-08 projected rows keep J11's researcher IDs and statuses; null resolution is UNCOVERED") {
    // J11 gives every ACCEPTED DBLP mention its OWN researcher (two mentions of "A" get two IDs)
    // and gives an OpenAlex mention one of them: the projection must neither merge nor recompute.
    val owned: Vector[AuthorshipRecord] = allDblp.zipWithIndex.map { case (r, k) =>
      if (r.resolution.contains(MatchOutcome.Accepted))
        record(
          r.workId.value,
          r.mentionId.value,
          r.position,
          r.year,
          Some(Te1.rid("R" + k)),
          r.resolution,
          r.provenance.sources
        )
      else r
    }
    // A second null resolution: w4's D.
    val rs = owned.updated(
      10,
      record(
        owned(10).workId.value,
        owned(10).mentionId.value,
        1,
        Some(2020),
        None,
        None,
        owned(10).provenance.sources
      )
    )
    val w = writeRun("owned-ids", Vector(rs :+ oa(1, "R0") :+ oa(2, "R3")))
    val s = opened(openProjected(w))
    val expected = rs
      .map(r =>
        MappingRow(
          r.mentionId.value,
          r.workId.value,
          r.resolution.map(_.wire).getOrElse("UNCOVERED"),
          r.researcherId.map(_.value)
        )
      )
      .sortBy(_.mentionId)
    assertResult(expected)(rowsOf(s))
    val d = s.projection.get
    assertResult(
      Map("ACCEPTED" -> 6L, "CONFLICT" -> 1L, "REJECTED" -> 1L, Uncovered -> 2L, "UNRESOLVED" -> 1L)
    )(d.projectedByStatus.toMap)
    assertResult(2L)(d.excludedRows)
    assertReconciles(d, "P-08")
    // The UNCOVERED rows carry no researcher; the ACCEPTED rows carry exactly J11's.
    assert(rowsOf(s).filter(_.resolution == Uncovered).forall(_.researcherId.isEmpty))
    assertResult(6)(rowsOf(s).flatMap(_.researcherId).distinct.size)
    s.release()
  }

  // ================================================================================================
  // (5) Diagnostics: exclusions versus every error category; reconciliation; no mapping on error.

  test(
    "P-09 every error category at once: exact counts, exclusions separate, reconciled, refused"
  ) {
    val wM = Te1.wid("pj/w1")
    val files = Vector(
      // Base DBLP rows: w4's D dropped (MISSING 1), w3's A moved to w1 (WORK_MISMATCH 1), w2's B
      // written twice (DUPLICATE 2).
      allDblp.patch(10, Nil, 1).updated(6, dblp("pj/w3", 0, workIdOverride = Some(wM))) :+
        dblp("pj/w2", 0),
      Vector(
        dblpOutside("pj/w9", 0, "E"), // UNEXPECTED 1
        oa(11, sources = Some(Vector.empty), pointer = Some("te-proj-pointer")), // REF_COUNT
        oa(
          12,
          sources = Some(
            Vector(src(SourceType.Dblp, Te1.Snapshot, "x"), src(SourceType.OpenAlex, OaSnap, "y"))
          )
        ), // REF_COUNT
        oa(13, sources = Some(Vector(src(SourceType.Crossref, OaSnap, "c")))), // TYPE_UNDECLARED
        oa(
          14,
          sources = Some(Vector(src(SourceType.OpenAlex, Te1.Snapshot, "d")))
        ), // NON_DBLP_SNAP
        dblpOutside("pj/w8", 0, "G", snapshot = J11Snap), // DBLP_SNAPSHOT_NOT_BOUND
        oa(15, mentionIdOverride = Some(Te1.mid("pj/w1", 0, "A"))), // NON_DBLP_ROW_IN_EXPORT
        oa(16, workIdOverride = Some(Te1.wid("pj/w4"))), // NON_DBLP_ROW_IN_EXPORT
        oa(17), // excluded
        oa(18, "B") // excluded
      )
    )
    val w = writeRun("all-errors", files)
    val before = persisted
    val f = refused(openProjected(w))
    val errs = Map(
      RefCount -> 2L,
      TypeUndeclared -> 1L,
      NonDblpSnap -> 1L,
      DblpSnap -> 1L,
      NonDblpInExport -> 2L,
      Duplicate -> 2L,
      Unexpected -> 1L,
      WorkMismatch -> 1L,
      Missing -> 1L
    )
    val d = assertRefusedWith(f, errs, 2L, "all errors")
    assertResult(21L)(d.totalRows)
    assertResult(Vector("OPENALEX" -> 2L))(d.excludedBySourceType)
    assertResult(12L)(d.inScopeDblpRows)
    assertResult(8L)(d.matchedRows)
    assertResult(11L)(d.exportMentions)
    assertResult(10L)(d.exportMentionsWithInScopeRows)
    assertResult(7L)(d.sourceErrorRows)
    assertResult(4L)(d.coverageErrorRows)
    assertResult(11L)(d.errorRows)
    assertResult(
      Map("ACCEPTED" -> 4L, "CONFLICT" -> 1L, "REJECTED" -> 1L, Uncovered -> 1L, "UNRESOLVED" -> 1L)
    )(d.projectedByStatus.toMap)
    assert(f.detail.contains("totalRows=21"), f.detail)
    assert(f.detail.contains("excludedRows=2"), f.detail)
    // No mapping, no cache left.
    assertResult(before)(persisted)
    // The production resolver refuses the same way; nothing is returned.
    val r = CollabGraphJob.ProductionResolver.resolve(spark, resolverArgs(w), input)
    assertResult(ProjectionRefused)(code(r))
    Categories.foreach(c => assert(r.left.get.detail.contains(c + "=" + errs(c)), c))
    assertResult(before)(persisted)
  }

  test("P-10 one category at a time: an error row is never counted as an exclusion") {
    val legit = oa(30, "L") // one legitimate exclusion in every case
    val m0 = Te1.mid("pj/w1", 0, "A")
    def replacing(at: Int, r: AuthorshipRecord) = allDblp.updated(at, r)
    val cases: Vector[(String, Vector[AuthorshipRecord], Map[String, Long])] = Vector(
      (
        "zero sources (pointer) on an export mention",
        replacing(0, withPointer(dblp("pj/w1", 0))),
        Map(RefCount -> 1L, Missing -> 1L)
      ),
      (
        "two in-scope DBLP sources on an export mention",
        replacing(
          0,
          dblp(
            "pj/w1",
            0,
            sources = Some(
              Vector(
                src(SourceType.Dblp, Te1.Snapshot, "a"),
                src(SourceType.Dblp, Te1.Snapshot, "b")
              )
            )
          )
        ),
        Map(RefCount -> 1L, Missing -> 1L)
      ),
      (
        "DBLP plus OPENALEX sources on an export mention",
        replacing(
          0,
          dblp(
            "pj/w1",
            0,
            sources = Some(
              Vector(src(SourceType.Dblp, Te1.Snapshot, "a"), src(SourceType.OpenAlex, OaSnap, "b"))
            )
          )
        ),
        Map(RefCount -> 1L, Missing -> 1L)
      ),
      (
        "OPENALEX with the DBLP snapshot",
        allDblp :+ oa(31, sources = Some(Vector(src(SourceType.OpenAlex, Te1.Snapshot, "o")))),
        Map(NonDblpSnap -> 1L)
      ),
      (
        "OPENALEX with the composite J11 snapshot",
        allDblp :+ oa(32, sources = Some(Vector(src(SourceType.OpenAlex, J11Snap, "o")))),
        Map(NonDblpSnap -> 1L)
      ),
      (
        "ARXIV with the OpenAlex snapshot",
        allDblp :+ oa(33, sources = Some(Vector(src(SourceType.Arxiv, OaSnap, "x")))),
        Map(TypeUndeclared -> 1L)
      ),
      (
        "SCHOLARCHAIN_DERIVED source",
        allDblp :+ oa(
          34,
          sources = Some(Vector(src(SourceType.ScholarchainDerived, Te1.Snapshot, "s")))
        ),
        Map(TypeUndeclared -> 1L)
      ),
      (
        "an export mention cited as DBLP under the OpenAlex snapshot",
        replacing(0, dblp("pj/w1", 0, snapshot = OaSnap)),
        Map(DblpSnap -> 1L, Missing -> 1L)
      ),
      (
        "declared OPENALEX row naming a J09 mention",
        allDblp :+ oa(35, mentionIdOverride = Some(m0)),
        Map(NonDblpInExport -> 1L)
      ),
      (
        "declared OPENALEX row on a J09 work",
        allDblp :+ oa(36, workIdOverride = Some(Te1.wid("pj/w2"))),
        Map(NonDblpInExport -> 1L)
      ),
      (
        "declared OPENALEX row replacing a J09 mention's DBLP row",
        replacing(0, oa(37, mentionIdOverride = Some(m0), workIdOverride = Some(Te1.wid("pj/w1")))),
        Map(NonDblpInExport -> 1L, Missing -> 1L)
      ),
      (
        "duplicate DBLP mentionId, another researcher",
        allDblp :+ dblp("pj/w1", 0, researcherOverride = Some(Some(Te1.rid("Z")))),
        Map(Duplicate -> 2L)
      ),
      (
        "duplicate DBLP mentionId, identical line",
        allDblp :+ dblp("pj/w4", 0),
        Map(Duplicate -> 2L)
      ),
      (
        "duplicate DBLP mentionId, one copy under another export work",
        allDblp :+ dblp("pj/w1", 1, workIdOverride = Some(Te1.wid("pj/w2"))),
        Map(Duplicate -> 2L)
      )
    )
    cases.foreach { case (k, rows, errs) =>
      // The legitimate exclusion sits in its own file.
      val w = writeRun("one-category", Vector(rows, Vector(legit)))
      val d = assertRefusedWith(refused(openProjected(w)), errs, 1L, k)
      assertResult(Vector("OPENALEX" -> 1L), k)(d.excludedBySourceType)
      assertResult(rows.size.toLong + 1L, k)(d.totalRows)
    }
  }

  private def withPointer(r: AuthorshipRecord): AuthorshipRecord =
    record(
      r.workId.value,
      r.mentionId.value,
      r.position,
      r.year,
      r.researcherId.map(_.value),
      r.resolution,
      Vector.empty,
      Some("te-proj-pointer")
    )

  test("P-11 the source class table, its scope, and equal upstream snapshots") {
    val scope =
      Scope(
        DeclaredSource("DBLP_EXTRACT", "DBLP", "r", "D"),
        Vector(DeclaredSource("SOURCE_NORMALIZE", "OPENALEX", "o", "O"))
      )
    val table: Vector[(Seq[(String, String)], String)] = Vector(
      Seq("DBLP" -> "D") -> "IN_SCOPE_DBLP",
      Seq("DBLP" -> "O") -> DblpSnap,
      Seq("DBLP" -> "D2") -> DblpSnap,
      Seq("OPENALEX" -> "O") -> "EXCLUDED_DECLARED_NON_DBLP",
      Seq("OPENALEX" -> "D") -> NonDblpSnap,
      Seq("CROSSREF" -> "O") -> TypeUndeclared,
      Seq("dblp" -> "D") -> TypeUndeclared,
      Seq("ORCID" -> "D") -> TypeUndeclared,
      Seq.empty[(String, String)] -> RefCount,
      Seq("DBLP" -> "D", "DBLP" -> "D") -> RefCount,
      Seq("OPENALEX" -> "O", "OPENALEX" -> "O") -> RefCount,
      Seq("DBLP" -> "D", "OPENALEX" -> "O") -> RefCount
    )
    table.foreach { case (refs, expected) =>
      assertResult(expected, refs)(ResolutionMappingProjection.sourceClassOf(refs, scope))
    }
    // With equal snapshots the source type alone decides.
    val same = scope.copy(nonDblp = Vector(scope.nonDblp.head.copy(snapshot = "D")))
    assertResult("EXCLUDED_DECLARED_NON_DBLP")(
      ResolutionMappingProjection.sourceClassOf(Seq("OPENALEX" -> "D"), same)
    )
    assertResult("IN_SCOPE_DBLP")(
      ResolutionMappingProjection.sourceClassOf(Seq("DBLP" -> "D"), same)
    )
    // scopeOf reads the roles, not the order, and needs exactly one of each role it reads. A
    // completion without exactly one is reachable only in memory (the codec admits each role
    // once); `project` maps such a Left to MAPPING_UPSTREAM_INVALID.
    val ups = upstreams()
    assertResult(Right(Export.runId))(
      ResolutionMappingProjection.scopeOf(ups.reverse).map(_.dblp.runId)
    )
    val sn = ups.filter(_.role == ResolutionUpstreamRole.SourceNormalize)
    assert(ResolutionMappingProjection.scopeOf(ups.diff(sn)).isLeft)
    assert(ResolutionMappingProjection.scopeOf(ups ++ sn).isLeft)
    val de = ups.filter(_.role == ResolutionUpstreamRole.DblpExtract)
    assert(ResolutionMappingProjection.scopeOf(ups.diff(de)).isLeft)
    assert(ResolutionMappingProjection.scopeOf(ups ++ de).isLeft)
    // End to end: the OpenAlex upstream shares the extraction snapshot.
    val w = writeRun(
      "equal-snapshots",
      Vector(
        allDblp :+ oa(40, sources = Some(Vector(src(SourceType.OpenAlex, Te1.Snapshot, "e"))))
      ),
      upstreams(normalize = ExtractionBinding(OaRun, Te1.Snapshot))
    )
    val s = opened(openProjected(w))
    assertResult(ExpectedRows)(rowsOf(s))
    assertResult(Vector("OPENALEX" -> 1L))(s.projection.get.excludedBySourceType)
    s.release()
  }

  // ================================================================================================
  // (6) Manifest v2: rule and counts recorded; v0 and v1 still verify; tampered v2 refused.

  private def readManifest(dir: JPath): WireValue =
    parse(new String(Files.readAllBytes(dir.resolve(CollabOutputs.ManifestFileName)), "UTF-8"))

  private def sidecar(file: JPath): JPath =
    file.resolveSibling("." + file.getFileName.toString + ".crc")

  private def edit(v: WireValue, path: List[String], to: Option[WireValue]): WireValue =
    (v, path) match {
      case (WObject(fs), k :: Nil) =>
        to match {
          case Some(x) if fs.exists(_._1 == k) =>
            WObject(fs.map(f => if (f._1 == k) k -> x else f))
          case Some(x) => WObject(fs :+ (k -> x))
          case None    => WObject(fs.filterNot(_._1 == k))
        }
      case (WObject(fs), k :: rest) =>
        WObject(fs.map(f => if (f._1 == k) k -> edit(f._2, rest, to) else f))
      case _ => throw new IllegalStateException("cannot edit " + path)
    }

  private def copyTree(src: JPath, name: String): JPath = {
    val copy = next(name).resolve("run")
    val s = Files.walk(src)
    try
      s.iterator().asScala.foreach { p =>
        val target = copy.resolve(src.relativize(p).toString)
        if (Files.isDirectory(p)) Files.createDirectories(target)
        else {
          Files.createDirectories(target.getParent)
          Files.copy(p, target)
        }
      }
    finally s.close()
    copy
  }

  private def rewriteManifest(dir: JPath)(f: WireValue => WireValue): Unit = {
    val m = dir.resolve(CollabOutputs.ManifestFileName)
    Files.write(m, WireJson.render(f(readManifest(dir))).getBytes(StandardCharsets.UTF_8))
    Files.deleteIfExists(sidecar(m))
    ()
  }

  private def verified(dir: JPath) = CollabOutputs.readVerified(spark, hadoopPath(dir))

  private def publish(name: String, mapping: MentionMapping, in: CollabInput = input): JPath = {
    assertResult("SYNTHETIC")(in.provenance.evidenceClass)
    val r = ok(CollabGraph.build(spark, in, mapping, cfg(name, authorize = true)))
    val w =
      try ok(CollabOutputs.write(spark, r, hadoopPath(next(name)), Vector("te-proj" -> name)))
      finally r.release()
    Paths.get(w.runDir.toUri)
  }

  /** A published v2 run of the mixed-source projection (SYNTHETIC input, authorized). */
  private lazy val v2Dir: JPath = {
    val s = opened(openProjected(mixedRun))
    try publish("v2", s)
    finally s.release()
  }

  private def longs(v: WireValue): Map[String, Long] =
    v.fields.map { case (k, x) => k -> new Nav(x).long }.toMap

  test("P-12 a projected run publishes manifest v2 with the rule and its counts; it verifies") {
    val m = readManifest(v2Dir)
    assertResult(V2)((m / "schemaVersion").str)
    val mb = m / "inputs" / "mapping"
    assertResult("RESOLUTION")((mb / "kind").str)
    assertResult(ResolutionRun)((mb / "contentOrigin").str)
    assertResult(Export.runId)((mb / "boundUpstreamRunId").str)
    assertResult(Export.snapshot)((mb / "boundSnapshot").str)
    val p = mb / "projection"
    assertResult(Rule)((p / "rule").str)
    assert((p / "ruleStatus").str.contains("DRAFT"), (p / "ruleStatus").str)
    assert((p / "ruleText").str.nonEmpty)
    val fields = Vector("role", "sourceType", "runId", "snapshot")
    val ds = p / "dblpSource"
    assertResult(Vector("DBLP_EXTRACT", "DBLP", Export.runId, Export.snapshot))(
      fields.map(k => (ds / k).str)
    )
    val ex = (p / "excludedSources").items
    assertResult(1)(ex.size)
    assertResult(Vector("SOURCE_NORMALIZE", "OPENALEX", OaRun, OaSnap))(
      fields.map(k => (ex.head / k).str)
    )
    assertResult(
      Map(
        "totalRows" -> 14L,
        "excludedRows" -> 3L,
        "inScopeDblpRows" -> 11L,
        "matchedRows" -> 11L,
        "exportMentions" -> 11L,
        "exportMentionsWithInScopeRows" -> 11L,
        "errorRows" -> 0L
      )
    )(longs(p / "counts"))
    assertResult(Map("OPENALEX" -> 3L))(longs(p / "excludedBySourceType"))
    assertResult(Categories.map(_ -> 0L).toMap)(longs(p / "errors"))
    assertResult(
      Map("ACCEPTED" -> 7L, "CONFLICT" -> 1L, "REJECTED" -> 1L, Uncovered -> 1L, "UNRESOLVED" -> 1L)
    )(longs(p / "projectedByStatus"))
    val recon = (p / "reconciliation").items
    assert(recon.nonEmpty && recon.forall(x => (x / "passed").bool))
    assertResult(11L)((m / "counts" / "mapping.rows").long)
    assert(verified(v2Dir).isRight, verified(v2Dir).left.map(_.toString))
    assertResult(Right(MappingContent.NotApplicable(ResolutionRun)))(
      CollabOutputs.inspectMappingContent(spark, hadoopPath(v2Dir))
    )
  }

  test("P-13 v1 and v0 still verify: unprojected and fixture runs publish v1 without projection") {
    // An unprojected resolution source on a DBLP-only run still publishes v1, without the block.
    val dblpOnly = writeRun("dblp-only", Vector(allDblp))
    val plain = opened(openPlain(dblpOnly))
    val v1Res =
      try publish("v1-resolution", plain)
      finally plain.release()
    val m1 = readManifest(v1Res)
    assertResult(V1)((m1 / "schemaVersion").str)
    assert(!(m1 / "inputs" / "mapping").has("projection"))
    assert(verified(v1Res).isRight, verified(v1Res).left.map(_.toString))
    // A fixture mapping publishes v1; relabelled v0 it reads under the v0 rules.
    val v1Fix = publish("v1-fixture", Te1.mapping(Te1.mappingRows(Works)))
    assertResult(V1)((readManifest(v1Fix) / "schemaVersion").str)
    assert(verified(v1Fix).isRight)
    val v0 = copyTree(v1Fix, "v0")
    rewriteManifest(v0)(m =>
      edit(
        edit(
          edit(m, List("schemaVersion"), Some(WString(V0))),
          List("inputs", "mapping", "contentOrigin"),
          None
        ),
        List("inputs", "mapping", "contentSha256"),
        None
      )
    )
    assertResult(V0)((readManifest(v0) / "schemaVersion").str)
    assert(verified(v0).isRight, verified(v0).left.map(_.toString))
  }

  private val Pj: List[String] = List("inputs", "mapping", "projection")
  private def num(n: Long): WireValue = WNumber(n.toString)

  test("P-14 a tampered v2 manifest is refused by readVerified") {
    val pj = Pj
    val cases: Vector[(String, WireValue => WireValue)] = Vector(
      "projection removed" -> (m => edit(m, pj, None)),
      "projection null" -> (m => edit(m, pj, Some(WNull))),
      "rule renamed" -> (m => edit(m, pj :+ "rule", Some(WString("dblp-source-projection-v1")))),
      "matchedRows changed" -> (m => edit(m, pj ++ List("counts", "matchedRows"), Some(num(10)))),
      "excludedRows changed" -> (m => edit(m, pj ++ List("counts", "excludedRows"), Some(num(2)))),
      "totalRows changed" -> (m => edit(m, pj ++ List("counts", "totalRows"), Some(num(15)))),
      "errorRows non-zero" -> (m => edit(m, pj ++ List("counts", "errorRows"), Some(num(1)))),
      "an error count non-zero" -> (m => edit(m, pj ++ List("errors", Missing), Some(num(1)))),
      "an error category removed" -> (m => edit(m, pj ++ List("errors", Duplicate), None)),
      "an error category added" -> (m =>
        edit(m, pj ++ List("errors", "OTHER_ERROR"), Some(num(0)))
      ),
      "excludedBySourceType does not sum" -> (m =>
        edit(m, pj ++ List("excludedBySourceType", "OPENALEX"), Some(num(4)))
      ),
      "a status count changed" -> (m =>
        edit(m, pj ++ List("projectedByStatus", Uncovered), Some(num(2)))
      ),
      "a status removed" -> (m => edit(m, pj ++ List("projectedByStatus", Uncovered), None)),
      "dblpSource run changed" -> (m =>
        edit(m, pj ++ List("dblpSource", "runId"), Some(WString(OtherRun)))
      ),
      "dblpSource snapshot is the composite" -> (m =>
        edit(m, pj ++ List("dblpSource", "snapshot"), Some(WString(J11Snap)))
      ),
      "a reconciliation check failed" -> (m =>
        edit(
          m,
          pj :+ "reconciliation",
          Some(WArray(Vector(WObject(Vector("check" -> WString("x"), "passed" -> WBool(false))))))
        )
      ),
      "reconciliation empty" -> (m => edit(m, pj :+ "reconciliation", Some(WArray(Vector.empty)))),
      "a count written as a string" -> (m =>
        edit(m, pj ++ List("counts", "matchedRows"), Some(WString("11")))
      ),
      "a count negative" -> (m => edit(m, pj ++ List("counts", "errorRows"), Some(num(-1)))),
      "mapping.rows changed" -> (m => edit(m, List("counts", "mapping.rows"), Some(num(10)))),
      "kind FIXTURE" -> (m => edit(m, List("inputs", "mapping", "kind"), Some(WString("FIXTURE"))))
    )
    assert(verified(v2Dir).isRight)
    cases.foreach { case (k, f) =>
      val c = copyTree(v2Dir, "tamper")
      rewriteManifest(c)(f)
      val r = verified(c)
      assert(r.isLeft, k + ": a tampered v2 manifest verified")
      assertResult(Malformed, k)(r.left.get.code)
    }
    // An untouched copy (sidecar removed as by every rewrite) still verifies: the control.
    val control = copyTree(v2Dir, "control")
    rewriteManifest(control)(identity)
    assert(verified(control).isRight, verified(control).left.map(_.toString))
  }

  /** Each tamper applied to a fresh copy of the v2 run; the readVerified code or VERIFIED. */
  private def verifyTampered(cases: Vector[(String, WireValue => WireValue)]) =
    cases.map { case (k, f) =>
      val c = copyTree(v2Dir, "tamper")
      rewriteManifest(c)(f)
      k -> verified(c).fold(_.code, _ => "VERIFIED")
    }

  test(
    "P-19 DEFECT-PROBE a v2 record whose exclusions contradict its declared sources is refused"
  ) {
    // Owner order record 17 section 2: only legitimate non-DBLP rows of a DECLARED source are
    // exclusions; an error is never counted as an exclusion. The rule the same manifest records
    // (`excludedSources`, `ruleText`) makes a CROSSREF row SOURCE_TYPE_UNDECLARED, an error, yet
    // these tampers record CROSSREF (or, with `excludedSources` emptied, every OPENALEX row) as
    // excluded with zero errors and keep every sum. A verified v2 record must not say that.
    val pj = Pj
    val results = verifyTampered(
      Vector(
        "an exclusion moved to an undeclared source type, sums kept" -> (m =>
          edit(
            edit(m, pj ++ List("excludedBySourceType", "OPENALEX"), Some(num(2))),
            pj ++ List("excludedBySourceType", "CROSSREF"),
            Some(num(1))
          )
        ),
        "excludedSources emptied, 3 rows still excluded" -> (m =>
          edit(m, pj :+ "excludedSources", Some(WArray(Vector.empty)))
        )
      )
    )
    info(results.map { case (k, v) => k + " -> " + v }.mkString("; "))
    results.foreach { case (k, v) => assertResult(Malformed, k)(v) }
  }

  test("P-20 DEFECT-PROBE a v2 manifest relabelled v1 keeps no unverified projection record") {
    // The writer publishes a projection only under v2 (CollabOutputs.revisionOf), and v1 has no
    // projection field. Relabelling a v2 manifest v1 while keeping its block (here with a
    // non-zero error count that v2 would refuse) must not verify, or a reader of the v1 run sees
    // an unchecked projection record.
    val pj = Pj
    val results = verifyTampered(
      Vector(
        "v2 relabelled v1, block kept" -> (m => edit(m, List("schemaVersion"), Some(WString(V1)))),
        "v2 relabelled v1, block kept with an error recorded" -> (m =>
          edit(
            edit(m, List("schemaVersion"), Some(WString(V1))),
            pj ++ List("errors", Missing),
            Some(num(5))
          )
        )
      )
    )
    info(results.map { case (k, v) => k + " -> " + v }.mkString("; "))
    results.foreach { case (k, v) => assertResult(Malformed, k)(v) }
  }

  test(
    "P-15 the v2 publishing rule in write: a bad projection record is refused, nothing written"
  ) {
    val s = opened(openProjected(mixedRun))
    val r = ok(CollabGraph.build(spark, input, s, cfg("publish-rule", authorize = true)))
    s.release()
    val d = r.mapping.projection.get
    def withMapping(p: MappingProvenance): CollabResult =
      new CollabResult(
        r.config,
        r.input,
        p,
        r.evidenceClass,
        r.tables,
        r.counts,
        r.invariants,
        r.algorithms,
        r.shuffleEvidence,
        r.inputPartitions,
        Vector.empty
      )
    val errs = d.errors.map { case (k, v) => if (k == Missing) k -> 1L else k -> v }
    val cases: Vector[(String, MappingProvenance)] = Vector(
      "errors recorded" -> r.mapping.copy(projection = Some(d.copy(errors = errs))),
      "not reconciled" -> r.mapping.copy(projection = Some(d.copy(matchedRows = 10L))),
      "unknown rule" -> r.mapping.copy(projection = Some(d.copy(ruleVersion = "x-v9"))),
      "DBLP source not the binding" -> r.mapping.copy(projection =
        Some(d.copy(scope = d.scope.copy(dblp = d.scope.dblp.copy(runId = OtherRun))))
      ),
      "projection on a FIXTURE mapping" ->
        Te1.mapping(Te1.mappingRows(Works)).provenance.copy(projection = Some(d))
    )
    cases.foreach { case (k, p) =>
      val out = next("publish-refused")
      val w = CollabOutputs.write(spark, withMapping(p), hadoopPath(out), Vector.empty)
      assertResult(ProjectionInvalid, k)(code(w))
      assert(!Files.exists(out), k)
    }
    r.release()
  }

  // ================================================================================================
  // (7) MAPPING_ROW_MISMATCH and the G4 refusal are not weakened.

  test(
    "P-16 graph-side checks still apply to a projected mapping: mismatch, coverage, binding, G4"
  ) {
    val s = opened(openProjected(mixedRun))
    // Projected onto the four works, built against three (same binding): the w4 rows mismatch.
    assertResult(RowMismatch)(
      code(CollabGraph.build(spark, inputOf(Works.take(3)), s, cfg("mm", authorize = true)))
    )
    // Built against five works: w5's mentions have no mapping row.
    assertResult(CoverageMismatch)(
      code(CollabGraph.build(spark, inputOf(Works :+ ExtraWork), s, cfg("cov", authorize = true)))
    )
    // Another extraction binding on the input.
    assertResult(NotBound)(
      code(
        CollabGraph.build(
          spark,
          withProvenance(input)(_.copy(snapshot = OtherSnap)),
          s,
          cfg("nb", authorize = true)
        )
      )
    )
    // G4: no authorization, on the SYNTHETIC input and on J09-classed input.
    Vector(
      input,
      withProvenance(input)(
        _.copy(kind = InputProvenance.KindJ09Export, evidenceClass = "REAL_RESERIALIZED")
      )
    ).foreach(in => assertResult(G4)(code(CollabGraph.build(spark, in, s, cfg("g4")))))
    s.release()
    // The unprojected source of the mixed run still fails closed (OpenAlex rows are rows).
    val plain = opened(openPlain(mixedRun))
    assertResult(RowMismatch)(
      code(CollabGraph.build(spark, input, plain, cfg("plain", authorize = true)))
    )
    plain.release()
    // The production resolver projects: its mapping carries the diagnostics.
    CollabGraphJob.ProductionResolver.resolve(spark, resolverArgs(mixedRun), input) match {
      case Right(m: ResolutionMappingSource) =>
        assertResult(Some(3L))(m.projection.map(_.excludedRows))
        assertResult(ExpectedRows)(rowsOf(m))
        assertResult(G4)(code(CollabGraph.build(spark, input, m, cfg("resolver-g4"))))
        m.release()
      case other => fail(other.toString)
    }
  }

  // ================================================================================================
  // (8) Further adversarial cases: CLI end to end, session settings, upstream guards.

  /** A test-only input source: the SYNTHETIC TE-1 input of `ws`. */
  private final class SyntheticSource(ws: Vector[Te1.Work]) extends CollabGraphJob.InputSource {
    def open(spark: SparkSession, args: Map[String, String]): Either[CollabRefusal, CollabInput] =
      Right(Te1.inputOf(spark, ws))
  }

  private def runCli(
      w: ResolutionRunFixture.Written,
      out: JPath,
      authorize: Boolean,
      ws: Vector[Te1.Work] = Works
  ): CollabGraphJob.Outcome =
    CollabGraphJob.run(
      spark,
      (Vector(
        "--mapping-kind",
        "resolution",
        "--resolution-run",
        w.runDir.toString,
        "--resolution-run-id",
        J11Run,
        "--resolution-snapshot",
        J11Snap,
        "--windows",
        "2020-2021",
        "--checkpoint-dir",
        next("cli-cp").toString,
        "--out",
        out.toString
      ) ++ (if (authorize) Vector("--authorize-fixture-rule-on-real-input") else Vector.empty)).toArray,
      new SyntheticSource(ws),
      CollabGraphJob.ProductionResolver,
      Vector("te-proj" -> "cli")
    )

  test("P-17 CLI on SYNTHETIC input: projection refusal exit 3; G4 exit 3; authorized v2 exit 0") {
    val before = persisted
    // A run with a missing export mention.
    val missing = writeRun("cli-missing", Vector(allDblp.patch(0, Nil, 1) :+ oa(1)))
    val o1 = next("cli-out")
    runCli(missing, o1, authorize = true) match {
      case r @ Refused(f) =>
        assertResult(3)(r.exitCode)
        assertResult(ProjectionRefused)(f.code)
        assert(f.detail.contains(Missing + "=1"), f.detail)
      case other => fail(other.toString)
    }
    assert(!Files.exists(o1))
    // The mixed run, no authorization: G4, exit 3, nothing written.
    val o2 = next("cli-out")
    runCli(mixedRun, o2, authorize = false) match {
      case r @ Refused(f) =>
        assertResult(3)(r.exitCode)
        assertResult(G4)(f.code)
      case other => fail(other.toString)
    }
    assert(!Files.exists(o2))
    // Both refusals released the reader's cache.
    assertResult(before)(persisted)
    // The mixed run, authorized, on SYNTHETIC input only: a COMPLETE v2 run that verifies.
    val o3 = next("cli-out")
    runCli(mixedRun, o3, authorize = true) match {
      case d @ Done(w) =>
        assertResult(0)(d.exitCode)
        val dir = Paths.get(w.runDir.toUri)
        assertResult(V2)((readManifest(dir) / "schemaVersion").str)
        assert(verified(dir).isRight)
      case other => fail(other.toString)
    }
  }

  test("P-18 the projection restores the caller's SQL settings, on success and on refusal") {
    val keys = Vector(
      "spark.sql.autoBroadcastJoinThreshold",
      "spark.sql.adaptive.autoBroadcastJoinThreshold",
      "spark.sql.optimizer.runtime.bloomFilter.enabled"
    )
    val saved = keys.map(k => k -> spark.conf.getAll.get(k))
    try {
      spark.conf.set(keys(0), "12345")
      spark.conf.unset(keys(1))
      spark.conf.set(keys(2), "true")
      val expected = keys.map(k => k -> spark.conf.getAll.get(k))
      val s = opened(openProjected(mixedRun))
      assertResult(expected)(keys.map(k => k -> spark.conf.getAll.get(k)))
      s.release()
      refused(openProjected(mixedRun, inputOf(Works.take(3))))
      assertResult(expected)(keys.map(k => k -> spark.conf.getAll.get(k)))
    } finally
      saved.foreach {
        case (k, Some(v)) => spark.conf.set(k, v)
        case (k, None)    => spark.conf.unset(k)
      }
  }
}
