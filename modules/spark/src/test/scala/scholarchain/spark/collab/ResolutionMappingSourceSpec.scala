package scholarchain.spark.collab

import java.nio.file.{Files, Path => JPath}

import org.apache.spark.storage.StorageLevel
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._
import scholarchain.spark.{
  GraphExportReaderSpec,
  PolicyAcceptance,
  ResolutionAcceptance,
  ResolutionReader,
  ResolutionRunFixture,
  SyntheticResolutionAcceptance
}
import scholarchain.spark.ResolutionReader.{ReaderBounds, RefusalCode}
import scholarchain.spark.ResolutionRunFixture.{Output, Rid, Snapshot, Written}
import scholarchain.spark.collab.CollabGraphJob.{Refused, Usage}
import scholarchain.spark.collab.CollabTestSupport._
import scholarchain.spark.collab.ResolutionMappingSource.{ExtractionBinding, Refusal}

/** Gate G1 (phase-06 integration-01, SP-G1-1): `ResolutionMappingSource` over the Phase 5
  * `ResolutionReader`. SYNTHETIC evidence only: every resolution run here is written by
  * `ResolutionRunFixture` with the `core212` encoders, its AUTHORSHIPS lines are synthetic records
  * for the SYNTHETIC known graph (record 00 section 3), and the other five artifacts are the Phase
  * 5 golden vectors. Runs that state the accepted policy SHA-256 and REAL_SAMPLE_DERIVED do so only
  * so that `CollabGraph.build` reaches its binding and G4 checks; they are not real data and no
  * graph is built from them (no test here passes the fixture-rule authorization).
  */
class ResolutionMappingSourceSpec extends AnyFunSuite with LocalSparkSuite {

  import ResolutionMappingSourceSpec._

  private lazy val base: JPath = freshDir("g1")
  private var counter = 0

  private def runDir(name: String): JPath = {
    counter += 1
    base.resolve(name + "-" + counter)
  }

  /** A run over the known graph's mentions, bound by default to the known graph's DBLP upstream. */
  private def writeRun(
      name: String,
      authorshipBytes: Vector[Array[Byte]] = defaultAuthorshipFiles,
      policySha256: String = SyntheticResolutionAcceptance.StandInSha256,
      evidenceClass: String = "SYNTHETIC",
      dblp: ExtractionBinding = KgBinding
  ): Written =
    ResolutionRunFixture.write(
      runDir(name),
      files = filesWith(authorshipBytes),
      policySha256 = policySha256,
      upstreams = upstreamsBoundTo(dblp),
      evidenceClass = evidenceClass
    )

  private def openSynthetic(
      w: Written,
      runId: RunId = Rid,
      snapshot: String = Snapshot,
      expected: Option[ExtractionBinding] = Some(KgBinding),
      acceptance: PolicyAcceptance = SyntheticResolutionAcceptance
  ): Either[Refusal, ResolutionMappingSource] =
    ResolutionMappingSource.fromReader(
      ResolutionReader.openWith(
        spark,
        w.runDir,
        runId,
        snapshot,
        acceptance,
        ReaderBounds.Production
      ),
      expected
    )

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

  /** The adapter's rows (test-only bounded collect of a 16-row frame). */
  private def rowsOf(s: ResolutionMappingSource): Vector[MappingRow] =
    s.rows(spark).collect().toVector.sortBy(_.mentionId)

  private lazy val validRun: Written = writeRun("valid")

  /** A run that states the accepted policy SHA-256 and REAL_SAMPLE_DERIVED (SYNTHETIC bytes). */
  private lazy val productionLabelledRun: Written =
    writeRun(
      "production-labelled",
      policySha256 = MentionMapping.ProductionPolicySha256,
      evidenceClass = "REAL_SAMPLE_DERIVED"
    )

  private def productionLabelled(expected: Option[ExtractionBinding]): ResolutionMappingSource =
    opened(
      openSynthetic(productionLabelledRun, expected = expected, acceptance = ProductionSet)
    )

  private def cfg(name: String): CollabConfig =
    KnownGraph.config("run-000000000000000000000000000610a1", base.resolve(name).toString)

  // ---- opening identity and binding identity ----------------------------------------------------

  test("valid run with the matching DBLP_EXTRACT binding: provenance, binding and rows") {
    val s = opened(openSynthetic(validRun))
    // Opening identity (the J11 run) and binding identity (its DBLP_EXTRACT upstream) differ.
    assertResult(ExtractionBinding(KnownGraph.UpstreamRunId, KnownGraph.Snapshot))(s.binding)
    assert(Snapshot != s.binding.snapshot)
    val p = s.provenance
    assertResult(MentionMapping.KindResolution)(p.kind)
    assertResult(MentionMapping.ProductionPolicyLabel)(p.label)
    assertResult(MentionMapping.ProductionPolicyLabel)(p.policyVersion)
    assertResult("SYNTHETIC")(p.evidenceClass)
    assertResult(Rid.value)(p.mappingRunId)
    assertResult(KnownGraph.UpstreamRunId)(p.boundUpstreamRunId)
    assertResult(KnownGraph.Snapshot)(p.boundSnapshot)
    assertResult(expectedRows)(rowsOf(s))
    s.release()
  }

  test("provenance: RESOLUTION_RUN declared, no content digest, policy SHA-256 as validated") {
    val s = opened(openSynthetic(validRun))
    assertResult(MappingContent.OriginResolutionRun)(s.provenance.contentOrigin)
    assertResult(None)(s.provenance.contentSha256)
    assertResult(None)(MappingContent.problem(s.provenance))
    // The SHA-256 the reader's (b) accepted, copied from the completion; not the constant.
    assertResult(Some(SyntheticResolutionAcceptance.StandInSha256))(s.provenance.policySha256)
    assertResult(Some(validRun.completion.policySha256))(s.provenance.policySha256)
    assert(!s.provenance.policySha256.contains(MentionMapping.ProductionPolicySha256))
    s.release()
    val q = productionLabelled(Some(KgBinding))
    assertResult(Some(MentionMapping.ProductionPolicySha256))(q.provenance.policySha256)
    assertResult("REAL_SAMPLE_DERIVED")(q.provenance.evidenceClass)
    assertResult(None)(MentionMapping.labelProblem(q.provenance))
    q.release()
  }

  test("wrong J11 runId: the reader's WRONG_RUN_ID, typed, with its code kept in the detail") {
    val f = refused(openSynthetic(validRun, runId = ResolutionRunFixture.OtherRid))
    assertResult(CollabRefusal.MappingSourceRefused)(f.code)
    assertResult(Some(RefusalCode.WrongRunId))(f.readerCode)
    assert(f.toCollab.detail.startsWith("WRONG_RUN_ID: "), f.toCollab.detail)
  }

  test("wrong J11 snapshot: the reader's WRONG_SNAPSHOT") {
    val f = refused(openSynthetic(validRun, snapshot = "synthetic-other-snapshot"))
    assertResult(CollabRefusal.MappingSourceRefused)(f.code)
    assertResult(Some(RefusalCode.WrongSnapshot))(f.readerCode)
    assert(f.toCollab.detail.startsWith("WRONG_SNAPSHOT: "))
    // The extraction snapshot is not the J11 snapshot: opening with it is refused as well.
    assertResult(Some(RefusalCode.WrongSnapshot))(
      refused(openSynthetic(validRun, snapshot = KnownGraph.Snapshot)).readerCode
    )
  }

  test("adapter binding: wrong extraction runId or snapshot is MAPPING_NOT_BOUND") {
    val wrongRun = refused(
      openSynthetic(validRun, expected = Some(KgBinding.copy(runId = OtherUpstreamRunId)))
    )
    assertResult(CollabRefusal.MappingNotBound)(wrongRun.code)
    assertResult(None)(wrongRun.readerCode)
    assert(wrongRun.detail.contains(OtherUpstreamRunId), wrongRun.detail)
    val wrongSnapshot = refused(
      openSynthetic(validRun, expected = Some(KgBinding.copy(snapshot = "synthetic-other-v0")))
    )
    assertResult(CollabRefusal.MappingNotBound)(wrongSnapshot.code)
    // The J11 composite snapshot is never the binding snapshot.
    assertResult(CollabRefusal.MappingNotBound)(
      refused(openSynthetic(validRun, expected = Some(KgBinding.copy(snapshot = Snapshot)))).code
    )
    // A run bound to another extraction is refused against the known graph's export binding.
    val other = writeRun("other-extraction", dblp = ExtractionBinding(OtherUpstreamRunId, "x-v0"))
    assertResult(CollabRefusal.MappingNotBound)(refused(openSynthetic(other)).code)
    // Without an expected binding the adapter opens it and reports its own binding.
    val s = opened(openSynthetic(other, expected = None))
    assertResult(ExtractionBinding(OtherUpstreamRunId, "x-v0"))(s.binding)
    s.release()
  }

  test("CollabGraph.build keeps its own binding check: MAPPING_NOT_BOUND on run or snapshot") {
    val s = productionLabelled(expected = None)
    val in = KnownGraph.inputOf(spark, KnownGraph.Core :+ KnownGraph.W7)
    val wrongRun = in.copy(provenance = in.provenance.copy(upstreamRunId = OtherUpstreamRunId))
    val wrongSnap = in.copy(provenance = in.provenance.copy(snapshot = "synthetic-other-v0"))
    assertResult(Left(CollabRefusal.MappingNotBound))(
      CollabGraph.build(spark, wrongRun, s, cfg("cp-nb1")).left.map(_.code)
    )
    assertResult(Left(CollabRefusal.MappingNotBound))(
      CollabGraph.build(spark, wrongSnap, s, cfg("cp-nb2")).left.map(_.code)
    )
    s.release()
  }

  test("G4: a RESOLUTION mapping from the adapter is still refused without the authorization") {
    val s = productionLabelled(Some(KgBinding))
    val in = KnownGraph.inputOf(spark, KnownGraph.Core :+ KnownGraph.W7)
    val config = cfg("cp-g4")
    assert(!config.authorizeFixtureRuleOnRealInput)
    val r = CollabGraph.build(spark, in, s, config)
    assertResult(Left(CollabRefusal.FixtureRuleOnRealInput))(r.left.map(_.code))
    assert(r.left.get.detail.contains("FX-COMPLETE-WORK-1"))
    // Real-class input too (the known graph relabelled; no graph is built).
    val real = in.copy(provenance =
      in.provenance.copy(kind = InputProvenance.KindJ09Export, evidenceClass = "REAL_RESERIALIZED")
    )
    assertResult(Left(CollabRefusal.FixtureRuleOnRealInput))(
      CollabGraph.build(spark, real, s, config).left.map(_.code)
    )
    s.release()
  }

  test("a run accepted only by the test set cannot pass CollabGraph.build's label check") {
    val s = opened(openSynthetic(validRun))
    val in = KnownGraph.inputOf(spark, KnownGraph.Core :+ KnownGraph.W7)
    assertResult(Left(CollabRefusal.MappingLabelInvalid))(
      CollabGraph.build(spark, in, s, cfg("cp-label")).left.map(_.code)
    )
    s.release()
  }

  // ---- rows ---------------------------------------------------------------------------------------

  test("null resolution is UNCOVERED; ACCEPTED, REJECTED, UNRESOLVED and CONFLICT are kept") {
    val s = opened(openSynthetic(validRun))
    val rows = rowsOf(s)
    val byStatus = rows.groupBy(_.resolution).map { case (k, v) => k -> v.size }
    assertResult(
      Map("ACCEPTED" -> 12, "REJECTED" -> 1, "CONFLICT" -> 1, "UNCOVERED" -> 1, "UNRESOLVED" -> 1)
    )(byStatus)
    val uncovered = rows.filter(_.resolution == "UNCOVERED")
    assertResult(Vector(KnownGraph.mentionId("w3", 1, "D")))(uncovered.map(_.mentionId))
    assert(rows.forall(r => (r.resolution == "ACCEPTED") == r.researcherId.isDefined))
    assertResult(Some("UNRESOLVED"))(
      rows.find(_.mentionId == KnownGraph.mentionId("w7", 1, "U")).map(_.resolution)
    )
    // The pure row function: only a null resolution changes, to UNCOVERED.
    assertResult(MappingRow("m", "w", "UNCOVERED", None))(
      ResolutionMappingSource.rowOfFields("m", "w", None, None)
    )
    MatchOutcome.values.foreach { o =>
      val id = if (o == MatchOutcome.Accepted) Some("scr1:x") else None
      assertResult(MappingRow("m", "w", o.wire, id))(
        ResolutionMappingSource.rowOfFields("m", "w", Some(o.wire), id)
      )
    }
    s.release()
  }

  test("malformed ACCEPTED (and a researcher on another status) is refused by the reader") {
    val accepted = authorshipLine("w1", 0, "A")
    val researcher = KnownGraph.ResearcherOf("A")
    val noResearcher = ResolutionRunFixture.replaced(
      accepted,
      "\"researcherId\":\"" + researcher + "\"",
      "\"researcherId\":null"
    )
    val unresolvedWithResearcher =
      ResolutionRunFixture.replaced(accepted, "\"ACCEPTED\"", "\"UNRESOLVED\"")
    Vector(noResearcher, unresolvedWithResearcher).foreach { bad =>
      val files = defaultAuthorshipFiles
      val w = writeRun("malformed", Vector(bad ++ files(0), files(1)))
      val f = refused(openSynthetic(w))
      assertResult(CollabRefusal.MappingSourceRefused)(f.code)
      assertResult(Some(RefusalCode.RecordDecodeFailed))(f.readerCode)
    }
  }

  test("a malformed pair is never repaired by the adapter: CollabGraph refuses it") {
    // The adapter copies (resolution, researcherId) as it is; it never turns a broken pair into an
    // accepted or uncovered row.
    val brokenAccepted = ResolutionMappingSource.rowOfFields("m", "w", Some("ACCEPTED"), None)
    assertResult(MappingRow("m", "w", "ACCEPTED", None))(brokenAccepted)
    val brokenOther =
      ResolutionMappingSource.rowOfFields("m", "w", Some("UNRESOLVED"), Some("scr1:x"))
    assertResult(Some("scr1:x"))(brokenOther.researcherId)
    // Such a row (here on the fixture path, SYNTHETIC input) is MAPPING_ROW_INVALID.
    val works = KnownGraph.Core
    val good = KnownGraph.mappingRows(works)
    val bad = good.updated(
      0,
      ResolutionMappingSource.rowOfFields(good(0).mentionId, good(0).workId, Some("ACCEPTED"), None)
    )
    assertResult(Left(CollabRefusal.MappingRowInvalid))(
      CollabGraph
        .build(spark, KnownGraph.inputOf(spark, works), KnownGraph.mapping(bad), cfg("cp-ri"))
        .left
        .map(_.code)
    )
  }

  // ---- DBLP_EXTRACT upstream ----------------------------------------------------------------------

  test("exactly one DBLP_EXTRACT upstream: none or two is MAPPING_UPSTREAM_INVALID") {
    val ups = upstreamsBoundTo(KgBinding)
    val dblp = ups.filter(_.role == ResolutionUpstreamRole.DblpExtract)
    assertResult(1)(dblp.size)
    assertResult(Right(KgBinding))(ResolutionMappingSource.dblpExtractBinding(ups))
    val none = ResolutionMappingSource.dblpExtractBinding(
      ups.filterNot(_.role == ResolutionUpstreamRole.DblpExtract)
    )
    assertResult(Left(CollabRefusal.MappingUpstreamInvalid))(none.left.map(_.code))
    val two = ResolutionMappingSource.dblpExtractBinding(ups ++ dblp)
    assertResult(Left(CollabRefusal.MappingUpstreamInvalid))(two.left.map(_.code))
    // Not constructible through the codec: a completion naming DBLP_EXTRACT twice is malformed.
    val w = writeRun("duplicate-role")
    Files.write(
      w.completionPath,
      ResolutionRunFixture.replaced(
        w.completionBytes,
        "\"role\":\"IDENTIFIER\"",
        "\"role\":\"DBLP_EXTRACT\""
      )
    )
    val f = refused(openSynthetic(w))
    assertResult(Some(RefusalCode.MalformedRunCompletion))(f.readerCode)
  }

  // ---- production wiring --------------------------------------------------------------------------

  private def resolve(args: Map[String, String], in: CollabInput) =
    CollabGraphJob.ProductionResolver.resolve(spark, args, in)

  private def args(run: JPath, runId: String = Rid.value, snapshot: String = Snapshot) =
    Map(
      "mapping-kind" -> "resolution",
      "resolution-run" -> run.toString,
      "resolution-run-id" -> runId,
      "resolution-snapshot" -> snapshot
    )

  test("ProductionResolver: missing arguments remain MAPPING_SOURCE_UNAVAILABLE") {
    val in = KnownGraph.inputOf(spark, KnownGraph.Core)
    val all = resolve(Map("mapping-kind" -> "resolution"), in)
    assertResult(Left(CollabRefusal.MappingSourceUnavailable))(all.left.map(_.code))
    assert(
      all.left.get.detail
        .contains("Missing arguments: --resolution-run, --resolution-run-id, --resolution-snapshot")
    )
    val one = resolve(args(validRun.runDir) - "resolution-snapshot", in)
    assertResult(Left(CollabRefusal.MappingSourceUnavailable))(one.left.map(_.code))
    assert(one.left.get.detail.contains("Missing arguments: --resolution-snapshot."))
    // The old ambiguous flag name is not accepted: the J11 snapshot is --resolution-snapshot.
    assert(CollabGraphJob.parseArgs(Array("--snapshot", "2026-10-03")).isLeft)
    assertResult(Left(CollabRefusal.InvalidConfig))(
      resolve(args(validRun.runDir, runId = "not-a-run-id"), in).left.map(_.code)
    )
  }

  test("ProductionResolver: reader refusals are MAPPING_SOURCE_REFUSED with the reader's code") {
    val in = KnownGraph.inputOf(spark, KnownGraph.Core)
    val missing = resolve(args(base.resolve("no-such-run")), in)
    assertResult(Left(CollabRefusal.MappingSourceRefused))(missing.left.map(_.code))
    assert(missing.left.get.detail.startsWith("RUN_DIRECTORY_NOT_OPENED: "))
    // Production wiring uses the production accepted set: the test stand-in is not accepted.
    val policy = resolve(args(validRun.runDir), in)
    assertResult(Left(CollabRefusal.MappingSourceRefused))(policy.left.map(_.code))
    assert(policy.left.get.detail.startsWith("POLICY_NOT_ACCEPTED: "), policy.left.get.detail)
    assert(
      resolve(
        args(productionLabelledRun.runDir, runId = ResolutionRunFixture.OtherRid.value),
        in
      ).left.get.detail
        .startsWith("WRONG_RUN_ID: ")
    )
  }

  test("ProductionResolver: the adapter, bound to the export's upstream; else MAPPING_NOT_BOUND") {
    val in = KnownGraph.inputOf(spark, KnownGraph.Core :+ KnownGraph.W7)
    resolve(args(productionLabelledRun.runDir), in) match {
      case Right(s: ResolutionMappingSource) =>
        assertResult(KgBinding)(s.binding)
        assertResult(MappingContent.OriginResolutionRun)(s.provenance.contentOrigin)
        assertResult(None)(s.provenance.contentSha256)
        // And the graph still refuses under gate G4.
        assertResult(Left(CollabRefusal.FixtureRuleOnRealInput))(
          CollabGraph.build(spark, in, s, cfg("cp-pr")).left.map(_.code)
        )
        s.release()
      case other => fail(other.toString)
    }
    val elsewhere = in.copy(provenance = in.provenance.copy(upstreamRunId = OtherUpstreamRunId))
    assertResult(Left(CollabRefusal.MappingNotBound))(
      resolve(args(productionLabelledRun.runDir), elsewhere).left.map(_.code)
    )
  }

  test(
    "CLI over the S2 export: a run not covering it is MAPPING_PROJECTION_REFUSED; a covering " +
      "run reaches G4; nothing is written"
  ) {
    // SP-PROJ-1 (intended behaviour change): the production resolver now projects the validated
    // run onto the export. A run bound to the S2 upstream whose DBLP rows are the known graph's
    // (they cite the known graph's snapshot, and none is an S2 mention) is refused by the
    // projection, before G4.
    val s2 = GraphExportReaderSpec.S2
    val run = writeRun(
      "s2-bound",
      policySha256 = MentionMapping.ProductionPolicySha256,
      evidenceClass = "REAL_SAMPLE_DERIVED",
      dblp = ExtractionBinding(s2.upstreamRunId, s2.snapshot)
    )
    def cli(run: Written, name: String): CollabGraphJob.Outcome =
      CollabGraphJob.run(
        spark,
        s2Argv(run, name),
        CollabGraphJob.ExportSource,
        CollabGraphJob.ProductionResolver,
        Vector.empty
      )
    cli(run, "s2") match {
      case r @ Refused(refusal) =>
        assertResult(3)(r.exitCode)
        assertResult(CollabRefusal.MappingProjectionRefused)(refusal.code)
        assert(
          refusal.detail.contains(ResolutionMappingProjection.DblpSnapshotNotBound + "=16"),
          refusal.detail
        )
        assert(
          refusal.detail.contains(ResolutionMappingProjection.MissingDblpMapping + "=25"),
          refusal.detail
        )
      case other => fail(other.toString)
    }
    assert(!Files.exists(base.resolve("out-s2")))
    // A run whose DBLP rows cover S2's 25 mentions exactly: the projection passes and G4 refuses.
    cli(s2CoveringRun("s2-covering"), "s2-covering") match {
      case r @ Refused(refusal) =>
        assertResult(3)(r.exitCode)
        assertResult(CollabRefusal.FixtureRuleOnRealInput)(refusal.code)
      case other => fail(other.toString)
    }
    assert(!Files.exists(base.resolve("out-s2-covering")))
    val out = base.resolve("s2-out")
    // The old flag is a usage error (exit 2), never silently ignored.
    CollabGraphJob.run(
      spark,
      Array("--snapshot", "2026-10-03", "--windows", "2020-2021", "--out", out.toString),
      CollabGraphJob.ExportSource,
      CollabGraphJob.ProductionResolver,
      Vector.empty
    ) match {
      case u @ Usage(p) =>
        assertResult(2)(u.exitCode)
        assert(p.contains("unknown flag --snapshot"))
      case other => fail(other.toString)
    }
  }

  // ---- SP-G1-2: the reader cache is released after CollabGraph.build (CR-G1-1 finding 1) ----------

  /** Wraps a resolver and keeps the mapping it returned, so a test can look at it after the run. */
  private final class Capturing(inner: CollabGraphJob.MappingResolver)
      extends CollabGraphJob.MappingResolver {
    var captured: Vector[MentionMapping] = Vector.empty
    var levelsAtResolve: Vector[StorageLevel] = Vector.empty
    def resolve(
        spark: org.apache.spark.sql.SparkSession,
        args: Map[String, String],
        input: CollabInput
    ): Either[CollabRefusal, MentionMapping] = {
      val r = inner.resolve(spark, args, input)
      r.foreach { m =>
        captured :+= m
        m match {
          case s: ResolutionMappingSource => levelsAtResolve :+= s.validated.cacheLevel
          case _                          => ()
        }
      }
      r
    }
  }

  private def s2Argv(run: Written, name: String): Array[String] = {
    val s2 = GraphExportReaderSpec.S2
    Array(
      "--export",
      GraphExportReaderSpec.fixtureRoot(s2).toString,
      "--mapping-kind",
      "resolution",
      "--resolution-run",
      run.runDir.toString,
      "--resolution-run-id",
      Rid.value,
      "--resolution-snapshot",
      Snapshot,
      "--windows",
      "2020-2021",
      "--checkpoint-dir",
      base.resolve("cp-" + name).toString,
      "--out",
      base.resolve("out-" + name).toString
    )
  }

  /** A production-labelled run bound to the S2 upstream whose DBLP rows cover the S2 export's 25
    * mentions exactly (null resolution, one DBLP source entry of the S2 snapshot), so that the
    * projection passes and the graph's own checks are reached. Test-only bounded collect of the
    * export's 25 mention rows.
    */
  private def s2CoveringRun(name: String): Written = {
    val s2 = GraphExportReaderSpec.S2
    val in = ok(ExportInput.open(spark, hadoopPath(GraphExportReaderSpec.fixtureRoot(s2))))
    val mentions = in.mentions.collect().toVector.sortBy(_.mentionId)
    assertResult(25)(mentions.size)
    val lines = mentions.zipWithIndex.flatMap { case (m, i) =>
      lineOf(s2Record(m, i, s2.snapshot)).toVector
    }
    writeRun(
      name,
      authorshipBytes = Vector(lines.toArray),
      policySha256 = MentionMapping.ProductionPolicySha256,
      evidenceClass = "REAL_SAMPLE_DERIVED",
      dblp = ExtractionBinding(s2.upstreamRunId, s2.snapshot)
    )
  }

  private def s2BoundRun(name: String, policySha256: String, evidenceClass: String): Written = {
    val s2 = GraphExportReaderSpec.S2
    writeRun(
      name,
      policySha256 = policySha256,
      evidenceClass = evidenceClass,
      dblp = ExtractionBinding(s2.upstreamRunId, s2.snapshot)
    )
  }

  test("CLI: the ResolutionMappingSource cache is released after a build refusal (G4, exit 3)") {
    // SP-PROJ-1: a run covering the S2 export, so the projected mapping reaches CollabGraph.build.
    val run = s2CoveringRun("release-g4")
    val capturing = new Capturing(CollabGraphJob.ProductionResolver)
    val outcome = CollabGraphJob.run(
      spark,
      s2Argv(run, "release-g4"),
      CollabGraphJob.ExportSource,
      capturing,
      Vector.empty
    )
    outcome match {
      case r @ Refused(refusal) =>
        assertResult(3)(r.exitCode)
        assertResult(CollabRefusal.FixtureRuleOnRealInput)(refusal.code)
      case other => fail(other.toString)
    }
    assert(!Files.exists(base.resolve("out-release-g4")))
    capturing.captured match {
      case Vector(s: ResolutionMappingSource) =>
        // Control: cached when the resolver returned it; released once the run returned.
        assertResult(Vector(StorageLevel.MEMORY_AND_DISK))(capturing.levelsAtResolve)
        assertResult(StorageLevel.NONE)(s.validated.cacheLevel)
      case other => fail("expected one ResolutionMappingSource, got " + other)
    }
  }

  test("CLI: a projection refusal returns no mapping and leaves no cached reader records") {
    val run =
      s2BoundRun("release-proj", MentionMapping.ProductionPolicySha256, "REAL_SAMPLE_DERIVED")
    val capturing = new Capturing(CollabGraphJob.ProductionResolver)
    CollabGraphJob.run(
      spark,
      s2Argv(run, "release-proj"),
      CollabGraphJob.ExportSource,
      capturing,
      Vector.empty
    ) match {
      case r @ Refused(refusal) =>
        assertResult(3)(r.exitCode)
        assertResult(CollabRefusal.MappingProjectionRefused)(refusal.code)
      case other => fail(other.toString)
    }
    assertResult(Vector.empty)(capturing.captured)
    assert(!Files.exists(base.resolve("out-release-proj")))
    // The mapping side alone (the J09 export reader keeps its own cache on the CLI path, as
    // before): with the export already open, the refused resolve leaves no new persisted RDD.
    val in = ok(
      ExportInput.open(
        spark,
        hadoopPath(GraphExportReaderSpec.fixtureRoot(GraphExportReaderSpec.S2))
      )
    )
    val before = spark.sparkContext.getPersistentRDDs.keySet.toSet
    val args = Map(
      "mapping-kind" -> "resolution",
      "resolution-run" -> run.runDir.toString,
      "resolution-run-id" -> Rid.value,
      "resolution-snapshot" -> Snapshot
    )
    assertResult(Left(CollabRefusal.MappingProjectionRefused))(
      CollabGraphJob.ProductionResolver.resolve(spark, args, in).left.map(_.code)
    )
    assert(spark.sparkContext.getPersistentRDDs.keySet.toSet.subsetOf(before))
  }

  test("CLI: the cache is released after a label refusal too; the refusal code is unchanged") {
    // A run accepted only by the test set, opened through the seam by a test resolver: build
    // refuses it with MAPPING_LABEL_INVALID, and the run still releases the cache.
    val run = s2BoundRun("release-label", SyntheticResolutionAcceptance.StandInSha256, "SYNTHETIC")
    val seam = new CollabGraphJob.MappingResolver {
      def resolve(
          spark: org.apache.spark.sql.SparkSession,
          args: Map[String, String],
          input: CollabInput
      ): Either[CollabRefusal, MentionMapping] =
        openSynthetic(run, expected = None).left.map(_.toCollab)
    }
    val capturing = new Capturing(seam)
    CollabGraphJob.run(
      spark,
      s2Argv(run, "release-label"),
      CollabGraphJob.ExportSource,
      capturing,
      Vector.empty
    ) match {
      case r @ Refused(refusal) =>
        assertResult(3)(r.exitCode)
        assertResult(CollabRefusal.MappingLabelInvalid)(refusal.code)
      case other => fail(other.toString)
    }
    capturing.captured match {
      case Vector(s: ResolutionMappingSource) =>
        assertResult(Vector(StorageLevel.MEMORY_AND_DISK))(capturing.levelsAtResolve)
        assertResult(StorageLevel.NONE)(s.validated.cacheLevel)
      case other => fail("expected one ResolutionMappingSource, got " + other)
    }
  }

  test(
    "releasingMapping: releases after a result, a refusal or a throw; other mappings untouched"
  ) {
    def fresh(): ResolutionMappingSource = opened(openSynthetic(validRun))
    val ok1 = fresh()
    assertResult(StorageLevel.MEMORY_AND_DISK)(ok1.validated.cacheLevel)
    // A success: the body's value is returned unchanged.
    assertResult(Right(42))(CollabGraphJob.releasingMapping(ok1)(Right(42)))
    assertResult(StorageLevel.NONE)(ok1.validated.cacheLevel)
    // A refusal: returned unchanged.
    val refused1 = fresh()
    val refusal = CollabRefusal(CollabRefusal.MappingRowInvalid, "x")
    assertResult(Left(refusal))(CollabGraphJob.releasingMapping(refused1)(Left(refusal)))
    assertResult(StorageLevel.NONE)(refused1.validated.cacheLevel)
    // A throw: propagated, and the cache is still released.
    val thrown = fresh()
    val e = intercept[IllegalStateException] {
      CollabGraphJob.releasingMapping(thrown)(throw new IllegalStateException("boom"))
    }
    assertResult("boom")(e.getMessage)
    assertResult(StorageLevel.NONE)(thrown.validated.cacheLevel)
    // The released source stays usable: its rows recompute from the re-checked files.
    assertResult(expectedRows)(rowsOf(thrown))
    // Any other MentionMapping is left alone (the trait has no release hook).
    val fixture = KnownGraph.mapping(KnownGraph.mappingRows(KnownGraph.Core))
    assertResult("unchanged")(CollabGraphJob.releasingMapping(fixture)("unchanged"))
    thrown.release()
  }

  // ---- SP-G1-2: the policy SHA-256 constant on any accepted set (CR-G1-1 finding 2) --------------

  private val ShaA = "sha256:" + ("a" * 64)
  private val ShaB = "sha256:" + ("b" * 64)

  private def resolutionProvenance(sha: Option[String]): MappingProvenance =
    MappingProvenance(
      kind = MentionMapping.KindResolution,
      label = MentionMapping.ProductionPolicyLabel,
      policyVersion = MentionMapping.ProductionPolicyLabel,
      policySha256 = sha,
      evidenceClass = "REAL_SAMPLE_DERIVED",
      mappingRunId = Rid.value,
      boundUpstreamRunId = KnownGraph.UpstreamRunId,
      boundSnapshot = KnownGraph.Snapshot
    )

  private val fixtureProvenance: MappingProvenance =
    resolutionProvenance(None).copy(
      kind = MentionMapping.KindFixture,
      label = MentionMapping.FixtureLabel,
      policyVersion = MentionMapping.FixtureLabel,
      evidenceClass = "SYNTHETIC"
    )

  test("empty accepted set: no throw; the constant is a non-hash marker; RESOLUTION refused") {
    val empty = Set.empty[String]
    assertResult(MentionMapping.NoAcceptedPolicySha256)(MentionMapping.leastAccepted(empty))
    assertResult(MentionMapping.NoAcceptedPolicySha256)(MentionMapping.renderAccepted(empty))
    assert(!MentionMapping.NoAcceptedPolicySha256.startsWith("sha256:"))
    assert(!ResolutionAcceptance.Production.accepts(MentionMapping.NoAcceptedPolicySha256))
    def under(p: MappingProvenance) =
      MentionMapping.labelProblemUnder(
        p,
        "EmptySet",
        empty.contains,
        MentionMapping.renderAccepted(empty)
      )
    // Fixture mappings are unaffected by the accepted set.
    assertResult(None)(under(fixtureProvenance))
    // Every RESOLUTION mapping is refused, and the message names the empty set deterministically.
    Vector(Some(MentionMapping.NoAcceptedPolicySha256), Some(ShaA), None).foreach { sha =>
      val problem = under(resolutionProvenance(sha))
      assert(problem.exists(_.contains("(EmptySet: (none accepted))")), problem)
    }
  }

  test("accepted set rendering is deterministic and names every value; membership decides") {
    val ab = Set(ShaA, ShaB)
    val ba = Set(ShaB, ShaA)
    assertResult(ShaA + ", " + ShaB)(MentionMapping.renderAccepted(ab))
    assertResult(MentionMapping.renderAccepted(ab))(MentionMapping.renderAccepted(ba))
    assertResult(ShaA)(MentionMapping.leastAccepted(ba))
    def under(p: MappingProvenance) =
      MentionMapping.labelProblemUnder(p, "Two", ab.contains, MentionMapping.renderAccepted(ab))
    // Both members are accepted, not only the least one.
    assertResult(None)(under(resolutionProvenance(Some(ShaA))))
    assertResult(None)(under(resolutionProvenance(Some(ShaB))))
    val other = under(resolutionProvenance(Some("sha256:" + ("c" * 64))))
    assert(other.exists(_.contains("(Two: " + ShaA + ", " + ShaB + ")")), other)
  }

  test("production: the constant is a member of ResolutionAcceptance.Production; same semantics") {
    val accepted = ResolutionAcceptance.Production.Accepted
    assert(accepted.nonEmpty)
    assert(accepted.contains(MentionMapping.ProductionPolicySha256))
    assertResult(MentionMapping.leastAccepted(accepted))(MentionMapping.ProductionPolicySha256)
    assertResult(MentionMapping.renderAccepted(accepted))(MentionMapping.ProductionAcceptedRendered)
    // labelProblem is labelProblemUnder the production set, and membership is Production.accepts.
    val cases = Vector(
      resolutionProvenance(Some(MentionMapping.ProductionPolicySha256)),
      resolutionProvenance(Some(SyntheticResolutionAcceptance.StandInSha256)),
      resolutionProvenance(Some(ShaA)),
      resolutionProvenance(None),
      fixtureProvenance
    )
    cases.foreach { p =>
      assertResult(
        MentionMapping.labelProblemUnder(
          p,
          ResolutionAcceptance.Production.setName,
          ResolutionAcceptance.Production.accepts,
          MentionMapping.ProductionAcceptedRendered
        )
      )(MentionMapping.labelProblem(p))
      assertResult(
        p.kind == MentionMapping.KindFixture ||
          p.policySha256.exists(ResolutionAcceptance.Production.accepts)
      )(MentionMapping.labelProblem(p).isEmpty)
    }
    val refusedStandIn =
      MentionMapping.labelProblem(
        resolutionProvenance(Some(SyntheticResolutionAcceptance.StandInSha256))
      )
    assert(
      refusedStandIn.exists(
        _.contains(
          "(" + ResolutionAcceptance.Production.setName + ": " +
            MentionMapping.ProductionAcceptedRendered + ")"
        )
      ),
      refusedStandIn
    )
  }

  // ---- SP-G1-2: the cohort probe writes only into this checkout (CR-G1-1 finding 3) --------------

  private def lookAlikeCheckout(name: String): JPath = {
    val other = base.resolve(name)
    val module = other.resolve("modules/spark")
    Files.createDirectories(module.resolve("src/main/scala/scholarchain/spark"))
    Files.write(
      module.resolve("src/main/scala/scholarchain/spark/ResolutionReader.scala"),
      "// look-alike\n".getBytes("UTF-8")
    )
    Files.createDirectories(module.resolve("target/scala-2.12/test-classes"))
    Files.createDirectories(other.resolve(ResolutionMappingCohortProbe.ProbeTail))
    other
  }

  test("probe output guard: anchored on the repository the probe runs in") {
    val own = ResolutionMappingCohortProbe.ownRepositoryRoot
    // Independent of the probe: the repository found from this module's test resources.
    assertResult(ResolutionRunFixture.repositoryRoot.toRealPath())(own)
    val ownRoot = own.resolve(ResolutionMappingCohortProbe.ProbeTail)
    val inside = ownRoot.resolve("sp-g1-2-never-written.txt")
    assertResult(ownRoot)(ResolutionMappingCohortProbe.allowedRootOf(inside))
    assertResult(inside)(ResolutionMappingCohortProbe.outputTargetOf(inside).out)
    assert(!Files.exists(inside))
    // SP-PROJ-1: the root is g1-proj; the earlier g1 directory is no longer writable by the probe.
    assertResult("modules/spark/target/phase06-int/g1-proj")(ResolutionMappingCohortProbe.ProbeTail)
    intercept[IllegalArgumentException](
      ResolutionMappingCohortProbe.allowedRootOf(
        own.resolve("modules/spark/target/phase06-int/g1/x.txt")
      )
    )
  }

  test("probe output guard: sbt's forked runMain copy under <repo>/target/bg-jobs anchors there") {
    // SP-PROJ-1: a forked Test/runMain loads the tests jar from <repo>/target/bg-jobs/...; the
    // anchor is that repository only when it holds this module's reader source.
    val other = lookAlikeCheckout("bg-jobs")
    val jar = other.resolve(
      "target/bg-jobs/sbt_00000000/job-1/target/0a0b0c0d/01020304/sparkanalytics_2.12-tests.jar"
    )
    assertResult(other.toRealPath())(ResolutionMappingCohortProbe.repositoryRootOf(jar))
    // Without the module's reader source the same layout is never the anchor (the walk goes on
    // up; this fixture tree lies inside this checkout's modules/spark/target, so it ends there).
    val bare = base.resolve("bg-jobs-bare")
    Files.createDirectories(bare.resolve("target/bg-jobs"))
    val own = ResolutionRunFixture.repositoryRoot.toRealPath()
    assertResult(own)(
      ResolutionMappingCohortProbe.repositoryRootOf(
        bare.resolve("target/bg-jobs/sbt_1/job-1/target/a/b/x-tests.jar")
      )
    )
    // A bg-jobs directory that is not directly under <repo>/target is not an anchor either.
    assertResult(own)(
      ResolutionMappingCohortProbe.repositoryRootOf(other.resolve("bg-jobs/sbt_1/x-tests.jar"))
    )
    // Outside any module tree, nothing is an anchor.
    intercept[IllegalStateException](
      ResolutionMappingCohortProbe.repositoryRootOf(
        java.nio.file.Paths.get("/target/bg-jobs/x.jar")
      )
    )
  }

  test("probe output guard: a look-alike checkout, traversal or the root itself is refused") {
    val other = lookAlikeCheckout("look-alike")
    val otherOut = other.resolve(ResolutionMappingCohortProbe.ProbeTail).resolve("x.txt")
    // The layout the old guard accepted is present: the look-alike is a module tree of its own.
    assertResult(other.toRealPath())(
      ResolutionMappingCohortProbe.repositoryRootOf(
        other.resolve("modules/spark/target/scala-2.12/test-classes")
      )
    )
    assertResult(otherOut.getParent.toRealPath())(
      ResolutionMappingCohortProbe.outputTargetIn(other, otherOut).root
    )
    // But the probe runs in this checkout, so the look-alike is refused.
    val e =
      intercept[IllegalArgumentException](ResolutionMappingCohortProbe.allowedRootOf(otherOut))
    assert(e.getMessage.contains("this checkout's"), e.getMessage)
    val ownRoot =
      ResolutionMappingCohortProbe.ownRepositoryRoot.resolve(ResolutionMappingCohortProbe.ProbeTail)
    Vector(
      ownRoot,
      ownRoot.resolve("../g1-sibling/x.txt"),
      ownRoot.resolve("../../../../../x.txt"),
      ownRoot.getParent.resolve("g1x/x.txt")
    ).foreach { p =>
      intercept[IllegalArgumentException](ResolutionMappingCohortProbe.allowedRootOf(p))
    }
  }

  test("probe output guard: a link inside the root that leaves it, or dangles, is refused") {
    val other = lookAlikeCheckout("links")
    val root = other.resolve(ResolutionMappingCohortProbe.ProbeTail)
    val elsewhere = Files.createDirectories(base.resolve("links-elsewhere"))
    val out = Files.createSymbolicLink(root.resolve("out"), elsewhere)
    val e = intercept[IllegalArgumentException](
      ResolutionMappingCohortProbe.outputTargetIn(other, out.resolve("x.txt"))
    )
    assert(e.getMessage.contains("this checkout's"), e.getMessage)
    val dangling = Files.createSymbolicLink(root.resolve("dangling"), base.resolve("no-such"))
    intercept[IllegalArgumentException](
      ResolutionMappingCohortProbe.outputTargetIn(other, dangling)
    )
    // A link inside the root that stays inside it is followed and accepted.
    val sub = Files.createDirectories(root.resolve("sub"))
    val inner = Files.createSymbolicLink(root.resolve("inner"), sub)
    assertResult(sub.toRealPath().resolve("x.txt"))(
      ResolutionMappingCohortProbe.outputTargetIn(other, inner.resolve("x.txt")).out
    )
  }
}

object ResolutionMappingSourceSpec {

  val KgBinding: ExtractionBinding =
    ExtractionBinding(KnownGraph.UpstreamRunId, KnownGraph.Snapshot)
  val OtherUpstreamRunId: String = "run-00000000000000000000000000061abc"

  /** The production accepted set, passed through the test seam for production-labelled fixtures. */
  val ProductionSet: PolicyAcceptance = ResolutionAcceptance.Production

  /** The Phase 5 core upstreams with DBLP_EXTRACT set to `b`. */
  def upstreamsBoundTo(b: ExtractionBinding): Vector[RrcUpstream] =
    ResolutionRunSamples.upstreams.map(u =>
      if (u.role == ResolutionUpstreamRole.DblpExtract)
        u.copy(runId = ok(RunId.parse(b.runId)), snapshot = b.snapshot)
      else u
    )

  /** The synthetic status of each known-graph mention: one of each non-ACCEPTED class. */
  def statusOf(work: String, raw: String): (Option[MatchOutcome], Option[String]) =
    (work, raw) match {
      case ("w2", "E") => (Some(MatchOutcome.Rejected), None)
      case ("w2", "F") => (Some(MatchOutcome.Conflict), None)
      case ("w3", "D") => (None, None)
      case _           =>
        KnownGraph.mappedLetter(raw) match {
          case Some(l) => (Some(MatchOutcome.Accepted), Some(KnownGraph.ResearcherOf(l)))
          case None    => (Some(MatchOutcome.Unresolved), None)
        }
    }

  val Works: Vector[KnownGraph.Work] = KnownGraph.Core :+ KnownGraph.W7

  def record(w: KnownGraph.Work, position: Int, raw: String): AuthorshipRecord = {
    val (resolution, researcher) = statusOf(w.name, raw)
    val provenance = ok(
      Provenance.create(
        ResolutionOutputs.Producer,
        Vector(
          ok(SourceRef.create(SourceType.Dblp, KnownGraph.Snapshot, "synthetic/phase06/" + w.name))
        ),
        None,
        Rid,
        Some(ResolutionOutputs.PolicyLabel),
        None,
        None,
        None
      )
    )
    ok(
      AuthorshipRecord.create(
        ok(WorkId.parse(KnownGraph.workId(w.name))),
        ok(MentionId.parse(KnownGraph.mentionId(w.name, position, raw))),
        position,
        w.year,
        researcher.map(r => ok(ResearcherId.parse(r))),
        resolution,
        None,
        provenance
      )
    )
  }

  def lineOf(r: AuthorshipRecord): Array[Byte] =
    ResolutionWire.encodeLine(AuthorshipRecord, r) ++ ResolutionRunFixture.LF

  /** A null-resolution authorship of one export mention, citing one DBLP entry of `snapshot`. */
  def s2Record(m: MentionIn, i: Int, snapshot: String): AuthorshipRecord =
    ok(
      AuthorshipRecord.create(
        ok(WorkId.parse(m.workId)),
        ok(MentionId.parse(m.mentionId)),
        m.position,
        m.year,
        None,
        None,
        None,
        ok(
          Provenance.create(
            ResolutionOutputs.Producer,
            Vector(ok(SourceRef.create(SourceType.Dblp, snapshot, "synthetic/s2/" + i))),
            None,
            Rid,
            Some(ResolutionOutputs.PolicyLabel),
            None,
            None,
            None
          )
        )
      )
    )

  def authorshipLine(work: String, position: Int, raw: String): Array[Byte] =
    lineOf(record(Works.find(_.name == work).get, position, raw))

  /** Two AUTHORSHIPS files: w1-w4, then w5-w7. */
  def defaultAuthorshipFiles: Vector[Array[Byte]] = {
    val lines = for {
      w <- Works
      (raw, i) <- w.mentions.zipWithIndex
    } yield (w.name, lineOf(record(w, i, raw)))
    val (a, b) = lines.partition(l => Set("w1", "w2", "w3", "w4").contains(l._1))
    Vector(a.flatMap(_._2.toVector).toArray, b.flatMap(_._2.toVector).toArray)
  }

  /** `ResolutionRunFixture.defaultFiles` with its AUTHORSHIPS files replaced by `authorships`. */
  def filesWith(authorships: Vector[Array[Byte]]): Vector[(String, Array[Byte])] =
    ResolutionRunFixture.defaultFiles.filterNot(_._1.startsWith(Output + "/authorships/")) ++
      authorships.zipWithIndex.map { case (bytes, i) =>
        ResolutionRunFixture.part(ResolutionArtifact.Authorships, i) -> bytes
      }

  /** The rows the adapter must give, computed from the status table, not from the adapter. */
  def expectedRows: Vector[MappingRow] =
    (for {
      w <- Works
      (raw, i) <- w.mentions.zipWithIndex
    } yield {
      val (resolution, researcher) = statusOf(w.name, raw)
      MappingRow(
        KnownGraph.mentionId(w.name, i, raw),
        KnownGraph.workId(w.name),
        resolution.map(_.wire).getOrElse("UNCOVERED"),
        researcher
      )
    }).sortBy(_.mentionId)
}
