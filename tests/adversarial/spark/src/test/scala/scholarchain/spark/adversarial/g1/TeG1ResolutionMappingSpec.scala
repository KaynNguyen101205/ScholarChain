package scholarchain.spark.adversarial.g1

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path => JPath, Paths}
import java.security.MessageDigest

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.adversarial.spark.collab.{Te1, Te1ClaimingMapping, Te1Json}
import scholarchain.domain._
import scholarchain.domain.ResolutionRunSamples.OutcomeArgs
import scholarchain.domain.WireValue._
import scholarchain.spark.{
  GraphExportReaderSpec,
  ResolutionAcceptance,
  ResolutionReader,
  ResolutionRunFixture,
  SyntheticResolutionAcceptance
}
import scholarchain.spark.ResolutionReader.{ReaderBounds, RefusalCode}
import scholarchain.spark.collab._
import scholarchain.spark.collab.CollabGraphJob.{Refused, Usage}
import scholarchain.spark.collab.CollabTestSupport.{hadoopPath, ok}
import scholarchain.spark.collab.ResolutionMappingSource.{ExtractionBinding, Refusal}

import Te1Json._

/** TE-G1-1 (phase-06 integration-01, orchestrator record 06): independent adversarial tests of gate
  * G1, `ResolutionMappingSource` and its `CollabGraphJob.ProductionResolver` wiring (SP-G1-1).
  *
  * Build variant: `sparkAnalytics`, Scala 2.12, `core212` only. The package sits below
  * `scholarchain.spark` only so that one test (G1-03) can reach three `private[spark]` members: the
  * reader's F-17 seam `ResolutionReader.openWith`, its bounds `ResolutionReader.ReaderBounds`
  * (`ReaderBounds.Production`, passed to `openWith`), and the adapter's `ResolutionMappingSource.
  * fromReader`, which takes the seam's result, all with the test-only accepted set. Every other
  * case goes through the public production path (`ResolutionMappingSource.open`,
  * `ProductionResolver`, the CLI `run`).
  *
  * TE-PROJ-1 (orchestrator record 21): G1-17 now expects the SP-PROJ-1 outcome for a run that does
  * not cover the S2 export (MAPPING_PROJECTION_REFUSED, exit 3, nothing written) and keeps the G4
  * refusal on a run built to cover the S2 export exactly (its lines are SYNTHETIC; no authorization
  * is passed).
  *
  * SYNTHETIC FIXTURE EVIDENCE ONLY. Every resolution run is written here with the `core212`
  * encoders through `ResolutionRunFixture.write` (Phase 5 goldens for the five non-AUTHORSHIPS
  * artifacts); the AUTHORSHIPS records are this file's own, for this file's own works. Runs that
  * state the accepted policy SHA-256 and REAL_SAMPLE_DERIVED are synthetic bytes labelled so that
  * the production reader and `CollabGraph.build` reach their later checks; no real cohort artifact
  * is read. The one build that passes the G4 authorization does so on SYNTHETIC-class input only.
  *
  * Independence: expected rows come from TE-1's own fixture table (`Te1.mappingRows`), not from the
  * adapter or spark-engineer's spec; every code and origin literal is written out here; the
  * expected binding is the fixture's own DBLP_EXTRACT entry.
  *
  * Fixture (work: year: mentions). `X` is ACCEPTED to X; `^t` has a null resolution (UNCOVERED);
  * `?t` UNRESOLVED; `!t` REJECTED; `%t` CONFLICT:
  *   - g1/w1: 2020: A, B, ^u1
  *   - g1/w2: 2021: B, C, ?r1
  *   - g1/w3: 2021: A, !x1, %c1
  *   - g1/w4: 2020: C, D
  */
class TeG1ResolutionMappingSpec extends AnyFunSuite with LocalSparkSuite {

  // ---- literals (written out, never read from the implementation) -------------------------------

  private val KindResolution = "RESOLUTION"
  private val OriginResolutionRun = "RESOLUTION_RUN"
  private val PolicyLabel = "researcher-resolution-v1"
  private val Uncovered = "UNCOVERED"
  private val SourceRefused = "MAPPING_SOURCE_REFUSED"
  private val SourceUnavailable = "MAPPING_SOURCE_UNAVAILABLE"
  private val NotBound = "MAPPING_NOT_BOUND"
  private val UpstreamInvalid = "MAPPING_UPSTREAM_INVALID"
  private val G4 = "FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED"
  private val ProjectionRefused = "MAPPING_PROJECTION_REFUSED"
  private val InvalidConfig = "INVALID_CONFIG"
  private val LabelInvalid = "MAPPING_LABEL_INVALID"
  private val RowInvalid = "MAPPING_ROW_INVALID"
  private val RowMismatch = "MAPPING_ROW_MISMATCH"
  private val DigestInvalid = "MAPPING_CONTENT_DIGEST_INVALID"
  private val RealDerived = "REAL_SAMPLE_DERIVED"

  /** The one accepted production policy SHA-256, read from the pinned set (never a literal here).
    */
  private lazy val AcceptedSha: String = {
    assertResult(1)(ResolutionAcceptance.Production.Accepted.size)
    ResolutionAcceptance.Production.Accepted.head
  }

  // ---- identities --------------------------------------------------------------------------------

  /** The export's expected binding: TE-1's synthetic input upstream run and snapshot. */
  private val Export = ExtractionBinding(Te1.Upstream, Te1.Snapshot)

  /** The J11 run's OWN identity: its runId and a composite snapshot (never the export's). */
  private val J11Run: String = Te1.runId(0x6e11L)
  private val J11Snap: String = Te1.Snapshot + "__te-g1-openalex-v0"
  private val OtherRun: String = Te1.runId(0x6e12L)
  private val OtherSnap: String = "te-g1-other-extract-v0"

  private def rid(s: String): RunId = ok(RunId.parse(s))

  // ---- fixture -----------------------------------------------------------------------------------

  private val Works: Vector[Te1.Work] = Vector(
    Te1.work("g1/w1", 2020, "A", "B", "^u1"),
    Te1.work("g1/w2", 2021, "B", "C", "?r1"),
    Te1.work("g1/w3", 2021, "A", "!x1", "%c1"),
    Te1.work("g1/w4", 2020, "C", "D")
  )

  /** TE-1's own expected rows (`^` is UNCOVERED there), sorted by mentionId. */
  private val ExpectedRows: Vector[MappingRow] = Te1.mappingRows(Works).sortBy(_.mentionId)

  private def outcomeOf(raw: String): Option[MatchOutcome] =
    raw.headOption match {
      case Some('^') => None
      case Some('?') => Some(MatchOutcome.Unresolved)
      case Some('!') => Some(MatchOutcome.Rejected)
      case Some('%') => Some(MatchOutcome.Conflict)
      case _         => Some(MatchOutcome.Accepted)
    }

  private def provenanceOf(source: SourceType, snapshot: String, record: String): Provenance =
    ok(
      Provenance.create(
        ResolutionOutputs.Producer,
        Vector(ok(SourceRef.create(source, snapshot, record))),
        None,
        rid(J11Run),
        Some(ResolutionOutputs.PolicyLabel),
        None,
        None,
        None
      )
    )

  private def record(w: Te1.Work, i: Int, raw: String): AuthorshipRecord =
    ok(
      AuthorshipRecord.create(
        ok(WorkId.parse(Te1.wid(w.name))),
        ok(MentionId.parse(Te1.mid(w.name, i, raw))),
        i,
        w.year,
        Te1.researcherOf(raw).map(r => ok(ResearcherId.parse(Te1.rid(r)))),
        outcomeOf(raw),
        None,
        provenanceOf(SourceType.Dblp, Te1.Snapshot, "te-g1/" + w.name)
      )
    )

  private def lineOf(r: AuthorshipRecord): Array[Byte] =
    ResolutionWire.encodeLine(AuthorshipRecord, r) ++ Array[Byte](0x0a)

  private def lineFor(work: String, i: Int): Array[Byte] = {
    val w = Works.find(_.name == work).get
    lineOf(record(w, i, w.mentions(i)))
  }

  /** Two AUTHORSHIPS files: w1, w2 then w3, w4. */
  private def authorshipFiles: Vector[Array[Byte]] = {
    def of(ws: Vector[Te1.Work]): Array[Byte] =
      ws.flatMap(w =>
        w.mentions.zipWithIndex.flatMap { case (raw, i) => lineOf(record(w, i, raw)) }
      ).toArray
    Vector(of(Works.take(2)), of(Works.drop(2)))
  }

  /** A non-DBLP (OpenAlex) authorship whose work is not in the export (decision D-1 territory). */
  private def openAlexLine: Array[Byte] = {
    val wid = ok(WorkId.parse("openalex:W7700001"))
    lineOf(
      ok(
        AuthorshipRecord.create(
          wid,
          ok(StableIds.mentionId(wid, 0, "A")),
          0,
          Some(2020),
          Some(ok(ResearcherId.parse(Te1.rid("A")))),
          Some(MatchOutcome.Accepted),
          None,
          provenanceOf(SourceType.OpenAlex, "te-g1-openalex-v0", "W7700001")
        )
      )
    )
  }

  private val AuthorshipDir: String = ResolutionRunFixture.Output + "/authorships/"

  /** TE-PROJ-1: one SYNTHETIC DBLP authorship line per mention of the tracked S2 export fixture
    * (read through the production export reader; the S2 rows are a tracked test resource, not a
    * cohort artifact), under the S2 extraction snapshot, every one ACCEPTED to a synthetic
    * researcher named by its position. Two AUTHORSHIPS files.
    */
  private def s2CoveringFiles(s2: GraphExportReaderSpec.Fixture): Vector[Array[Byte]] = {
    val in = ok(
      CollabGraphJob.ExportSource.open(
        spark,
        Map("export" -> GraphExportReaderSpec.fixtureRoot(s2).toString)
      )
    )
    val mentions = in.mentions.collect().toVector.sortBy(_.mentionId)
    assertResult(s2.mentions)(mentions.size.toLong)
    val lines = mentions.map { m =>
      lineOf(
        ok(
          AuthorshipRecord.create(
            ok(WorkId.parse(m.workId)),
            ok(MentionId.parse(m.mentionId)),
            m.position,
            m.year,
            Some(ok(ResearcherId.parse(Te1.rid("S" + m.position)))),
            Some(MatchOutcome.Accepted),
            None,
            provenanceOf(SourceType.Dblp, s2.snapshot, "te-g1/s2/" + m.position)
          )
        )
      )
    }
    val (a, b) = lines.splitAt(lines.size / 2)
    Vector(a.flatten.toArray, b.flatten.toArray)
  }

  private def filesWith(authorships: Vector[Array[Byte]]): Vector[(String, Array[Byte])] =
    ResolutionRunFixture.defaultFiles.filterNot(_._1.startsWith(AuthorshipDir)) ++
      authorships.zipWithIndex.map { case (b, i) =>
        ResolutionRunFixture.part(ResolutionArtifact.Authorships, i) -> b
      }

  /** The Phase 5 sample upstreams with DBLP_EXTRACT at `dblp` and any other role overridden. */
  private def upstreams(
      dblp: ExtractionBinding,
      others: Map[ResolutionUpstreamRole, ExtractionBinding] = Map.empty
  ): Vector[RrcUpstream] =
    ResolutionRunSamples.upstreams.map { u =>
      val to =
        if (u.role == ResolutionUpstreamRole.DblpExtract) Some(dblp) else others.get(u.role)
      to.fold(u)(b => u.copy(runId = rid(b.runId), snapshot = b.snapshot))
    }

  private lazy val base: JPath = freshDir("g1")
  private var counter = 0

  private def next(name: String): JPath = {
    counter += 1
    base.resolve(name + "-" + counter)
  }

  private def writeRun(
      name: String,
      authorships: Vector[Array[Byte]] = authorshipFiles,
      policySha256: String = AcceptedSha,
      evidenceClass: String = RealDerived,
      j11Run: String = J11Run,
      j11Snap: String = J11Snap,
      ups: Vector[RrcUpstream] = upstreams(Export),
      outcome: OutcomeArgs => OutcomeArgs = identity
  ): ResolutionRunFixture.Written =
    ResolutionRunFixture.write(
      next(name),
      files = filesWith(authorships),
      policySha256 = policySha256,
      completionRunId = rid(j11Run),
      completionSnapshot = j11Snap,
      outcome = (a: OutcomeArgs) => outcome(a.copy(runId = rid(j11Run), snapshot = j11Snap)),
      upstreams = ups,
      evidenceClass = evidenceClass
    )

  /** The public production path: production reader, production accepted set. */
  private def openProd(
      w: ResolutionRunFixture.Written,
      runId: String = J11Run,
      snapshot: String = J11Snap,
      expected: Option[ExtractionBinding] = Some(Export)
  ): Either[Refusal, ResolutionMappingSource] =
    ResolutionMappingSource.open(spark, w.runDir, rid(runId), snapshot, expected)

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

  private def code(e: Either[CollabRefusal, _]): String = e.fold(_.code, _ => "RIGHT")

  private lazy val validRun: ResolutionRunFixture.Written = writeRun("valid")

  private def input: CollabInput = Te1.inputOf(spark, Works)

  private def withProvenance(in: CollabInput)(f: InputProvenance => InputProvenance) =
    in.copy(provenance = f(in.provenance))

  private def cfg(name: String, authorize: Boolean = false): CollabConfig =
    Te1
      .config(
        Te1.runId(0x6e1900L + counter.toLong),
        next("cp-" + name).toString,
        Vector(TimeWindowSpec(2020, 2020), TimeWindowSpec(2021, 2021), TimeWindowSpec(2020, 2021)),
        Vector(Te1.q("A", "D"))
      )
      .copy(authorizeFixtureRuleOnRealInput = authorize)

  private def resolve(args: Map[String, String], in: CollabInput) =
    CollabGraphJob.ProductionResolver.resolve(spark, args, in)

  private def resolverArgs(
      w: ResolutionRunFixture.Written,
      runId: String = J11Run,
      snapshot: String = J11Snap
  ): Map[String, String] =
    Map(
      "mapping-kind" -> "resolution",
      "resolution-run" -> w.runDir.toString,
      "resolution-run-id" -> runId,
      "resolution-snapshot" -> snapshot
    )

  private def persisted: Set[Int] = spark.sparkContext.getPersistentRDDs.keySet.toSet

  private def utf8(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)

  private def mySha(bytes: Array[Byte]): String =
    "sha256:" + MessageDigest
      .getInstance("SHA-256")
      .digest(bytes)
      .map(b => "%02x".format(b & 0xff))
      .mkString

  // ================================================================================================
  // Requirement 1 and 6: valid run, matching binding; the adapter is fed by ResolutionReader.

  test("G1-01 valid run, matching DBLP_EXTRACT binding, public production open: rows and binding") {
    val s = opened(openProd(validRun))
    assertResult(Export)(s.binding)
    assert(s.binding.snapshot != J11Snap)
    // The validated value is the reader's own result for this run's completion.
    assertResult(validRun.completion)(s.validated.completion)
    assertResult(J11Run)(s.validated.completion.runId.value)
    val rows = rowsOf(s)
    assertResult(ExpectedRows)(rows)
    assertResult(s.validated.authorships.count())(rows.size.toLong)
    s.release()
  }

  test(
    "G1-02 rows: null is UNCOVERED, the four outcomes keep their value, researcher iff ACCEPTED"
  ) {
    val s = opened(openProd(validRun))
    val rows = rowsOf(s)
    assertResult(
      Map("ACCEPTED" -> 7, Uncovered -> 1, "UNRESOLVED" -> 1, "REJECTED" -> 1, "CONFLICT" -> 1)
    )(rows.groupBy(_.resolution).map { case (k, v) => k -> v.size })
    assertResult(Vector(Te1.mid("g1/w1", 2, "^u1")))(
      rows.filter(_.resolution == Uncovered).map(_.mentionId)
    )
    assert(rows.forall(r => (r.resolution == "ACCEPTED") == r.researcherId.isDefined), rows)
    assertResult(rows.map(_.mentionId).distinct)(rows.map(_.mentionId))
    // The pure row function over every (resolution, researcher) combination: only a null
    // resolution changes (to UNCOVERED); the researcher is copied, never added or dropped.
    val statuses: Vector[Option[String]] =
      None +: MatchOutcome.values.toVector.map(o => Some(o.wire))
    for {
      st <- statuses
      who <- Vector(None, Some(Te1.rid("A")))
    } assertResult(MappingRow("m", "w", st.getOrElse(Uncovered), who), st -> who)(
      ResolutionMappingSource.rowOfFields("m", "w", st, who)
    )
    s.release()
  }

  test("G1-03 provenance: RESOLUTION_RUN declared, no digest, the policy SHA the reader accepted") {
    val s = opened(openProd(validRun))
    val p = s.provenance
    assertResult(KindResolution)(p.kind)
    assertResult(PolicyLabel)(p.label)
    assertResult(PolicyLabel)(p.policyVersion)
    assertResult(Some(AcceptedSha))(p.policySha256)
    assertResult(RealDerived)(p.evidenceClass)
    assertResult(J11Run)(p.mappingRunId)
    assertResult(Export.runId)(p.boundUpstreamRunId)
    assertResult(Export.snapshot)(p.boundSnapshot)
    assertResult(OriginResolutionRun)(p.contentOrigin)
    assertResult(None)(p.contentSha256)
    assertResult(None)(MappingContent.problem(p))
    assertResult(None)(MentionMapping.labelProblem(p))
    s.release()
    // Through the F-17 seam with the test-only set: the completion's stand-in SHA-256 is what the
    // adapter records (no constant substituted), and CollabGraph.build's label rule refuses it.
    val standIn = writeRun(
      "stand-in",
      policySha256 = SyntheticResolutionAcceptance.StandInSha256,
      evidenceClass = "SYNTHETIC"
    )
    val seam = opened(
      ResolutionMappingSource.fromReader(
        ResolutionReader.openWith(
          spark,
          standIn.runDir,
          rid(J11Run),
          J11Snap,
          SyntheticResolutionAcceptance,
          ReaderBounds.Production
        ),
        Some(Export)
      )
    )
    assertResult(Some(SyntheticResolutionAcceptance.StandInSha256))(seam.provenance.policySha256)
    assertResult("SYNTHETIC")(seam.provenance.evidenceClass)
    assertResult(OriginResolutionRun)(seam.provenance.contentOrigin)
    assertResult(LabelInvalid)(code(CollabGraph.build(spark, input, seam, cfg("label"))))
    seam.release()
    // The same run through the public production open is refused by the reader's check (b).
    val f = refused(openProd(standIn))
    assertResult(SourceRefused)(f.code)
    assertResult(Some(RefusalCode.PolicyNotAccepted))(f.readerCode)
  }

  test(
    "G1-04 the reader decides the bytes: unlisted, swapped and appended AUTHORSHIPS are refused"
  ) {
    // An extra file holding a valid authorship (an injected mention): a directory-scanning parser
    // would read it; the reader's check (e) refuses it.
    val unlisted = writeRun("unlisted")
    val injected = unlisted.runDir.resolve(AuthorshipDir + "part-r-00009")
    Files.write(injected, openAlexLine)
    val u = refused(openProd(unlisted))
    assertResult(SourceRefused)(u.code)
    assertResult(Some(RefusalCode.UnlistedFile))(u.readerCode)
    assert(u.toCollab.detail.startsWith("UNLISTED_FILE: "), u.toCollab.detail)
    // The two listed AUTHORSHIPS files swapped: identical row multiset, other bytes per path.
    val swapped = writeRun("swapped")
    val a = swapped.runDir.resolve(ResolutionRunFixture.part(ResolutionArtifact.Authorships, 0))
    val b = swapped.runDir.resolve(ResolutionRunFixture.part(ResolutionArtifact.Authorships, 1))
    val (ab, bb) = (Files.readAllBytes(a), Files.readAllBytes(b))
    Files.write(a, bb)
    Files.write(b, ab)
    val sw = refused(openProd(swapped))
    assertResult(SourceRefused)(sw.code)
    assert(
      Set[Option[RefusalCode]](Some(RefusalCode.WrongSize), Some(RefusalCode.WrongHash))(
        sw.readerCode
      ),
      sw
    )
    // A valid line appended to a listed file.
    val appended = writeRun("appended")
    val first =
      appended.runDir.resolve(ResolutionRunFixture.part(ResolutionArtifact.Authorships, 0))
    Files.write(first, Files.readAllBytes(first) ++ lineFor("g1/w4", 0))
    assertResult(Some(RefusalCode.WrongSize))(refused(openProd(appended)).readerCode)
  }

  test("G1-05 rows come from the pinned read: a listed file changed after open never yields rows") {
    val w = writeRun("changed-after-open")
    val s = opened(openProd(w))
    val n = rowsOf(s).size.toLong
    assertResult(ExpectedRows.size.toLong)(n)
    s.release()
    // Same length, other bytes: one researcher hex digit changed in the first listed file.
    val f = w.runDir.resolve(ResolutionRunFixture.part(ResolutionArtifact.Authorships, 0))
    val before = Files.readAllBytes(f)
    val ridA = Te1.rid("A")
    val after = ResolutionRunFixture.replaced(before, ridA, ridA.replace("scr1:41", "scr1:5a"))
    assertResult(before.length)(after.length)
    Files.write(f, after)
    // The cache release is asynchronous; until the blocks are gone a count may still see the
    // validated rows, and once they are gone the re-read must fail the job.
    var failure: Option[Throwable] = None
    var tries = 0
    while (failure.isEmpty && tries < 100) {
      tries += 1
      try {
        assertResult(n)(s.rows(spark).count())
        Thread.sleep(100L)
      } catch {
        case e: org.apache.spark.SparkException => failure = Some(e)
      }
    }
    assert(failure.isDefined, "the changed file was re-read without failing after " + tries)
    val messages = Iterator
      .iterate(failure.get)(_.getCause)
      .takeWhile(_ != null)
      .map(t => String.valueOf(t.getMessage))
      .mkString("\n")
    assert(messages.contains("listed file changed after validation"), messages)
  }

  // ================================================================================================
  // Requirement 4: malformed records.

  test("G1-06 malformed authorship pairs are refused typed, never accepted or uncovered rows") {
    val accepted = lineFor("g1/w1", 0) // A, ACCEPTED, researcher A
    val uncovered = lineFor("g1/w1", 2) // ^u1, null resolution
    val ridA = Te1.rid("A")
    def sub(bytes: Array[Byte], from: String, to: String) =
      ResolutionRunFixture.replaced(bytes, from, to)
    val cases: Vector[(String, Array[Byte])] = Vector(
      "ACCEPTED without researcher" ->
        sub(accepted, "\"researcherId\":\"" + ridA + "\"", "\"researcherId\":null"),
      "UNRESOLVED with researcher" -> sub(accepted, "\"ACCEPTED\"", "\"UNRESOLVED\""),
      "REJECTED with researcher" -> sub(accepted, "\"ACCEPTED\"", "\"REJECTED\""),
      "null resolution with researcher" ->
        sub(accepted, "\"resolution\":\"ACCEPTED\"", "\"resolution\":null"),
      "explicit UNCOVERED wire value" -> sub(accepted, "\"ACCEPTED\"", "\"UNCOVERED\""),
      "lower-case accepted" -> sub(accepted, "\"ACCEPTED\"", "\"accepted\""),
      "null resolution made ACCEPTED" ->
        sub(uncovered, "\"resolution\":null", "\"resolution\":\"ACCEPTED\"")
    )
    val before = persisted
    cases.foreach { case (k, bad) =>
      val files = authorshipFiles
      val w = writeRun("malformed", authorships = Vector(bad ++ files(0), files(1)))
      val f = refused(openProd(w))
      assertResult(SourceRefused, k)(f.code)
      assertResult(Some(RefusalCode.RecordDecodeFailed), k)(f.readerCode)
      assert(f.toCollab.detail.startsWith("RECORD_DECODE_FAILED: "), k)
    }
    // A reader refusal leaves no cached read behind.
    assertResult(before)(persisted)
    // Were a broken pair ever to reach the build, it is MAPPING_ROW_INVALID, never repaired.
    val good = Te1.mappingRows(Works)
    Vector(
      ResolutionMappingSource.rowOfFields("m", "w", Some("ACCEPTED"), None),
      ResolutionMappingSource.rowOfFields("m", "w", None, Some(ridA)),
      ResolutionMappingSource.rowOfFields("m", "w", Some("REJECTED"), Some(ridA))
    ).foreach { broken =>
      val rows =
        good.updated(0, broken.copy(mentionId = good(0).mentionId, workId = good(0).workId))
      assertResult(RowInvalid, broken)(
        code(CollabGraph.build(spark, input, Te1.mapping(rows), cfg("row-invalid")))
      )
    }
  }

  // ================================================================================================
  // Requirement 5 and 6: opening identity versus binding identity.

  test("G1-07 opening identity: wrong J11 runId or snapshot is the reader's typed refusal") {
    val wrongRun = refused(openProd(validRun, runId = OtherRun))
    assertResult(SourceRefused)(wrongRun.code)
    assertResult(Some(RefusalCode.WrongRunId))(wrongRun.readerCode)
    assert(wrongRun.toCollab.detail.startsWith("WRONG_RUN_ID: "))
    // The export's upstream run ID is not the J11 run ID.
    assertResult(Some(RefusalCode.WrongRunId))(
      refused(openProd(validRun, runId = Export.runId)).readerCode
    )
    val wrongSnap = refused(openProd(validRun, snapshot = "te-g1-wrong-snapshot"))
    assertResult(Some(RefusalCode.WrongSnapshot))(wrongSnap.readerCode)
    assert(wrongSnap.toCollab.detail.startsWith("WRONG_SNAPSHOT: "))
    // The extraction snapshot is never the J11 snapshot, and a prefix of the composite is not it.
    assertResult(Some(RefusalCode.WrongSnapshot))(
      refused(openProd(validRun, snapshot = Export.snapshot)).readerCode
    )
  }

  test(
    "G1-08 binding identity: wrong extraction runId or snapshot, or the composite, never binds"
  ) {
    Vector(
      "wrong extraction runId" -> Export.copy(runId = OtherRun),
      "wrong extraction snapshot" -> Export.copy(snapshot = OtherSnap),
      "composite J11 snapshot as extraction snapshot" -> Export.copy(snapshot = J11Snap),
      "J11 runId as extraction runId" -> Export.copy(runId = J11Run),
      "J11 identity as extraction binding" -> ExtractionBinding(J11Run, J11Snap)
    ).foreach { case (k, expected) =>
      val f = refused(openProd(validRun, expected = Some(expected)))
      assertResult(NotBound, k)(f.code)
      assertResult(None, k)(f.readerCode)
    }
    // No expected binding: the run opens and reports its DBLP_EXTRACT entry, not its own identity.
    val s = opened(openProd(validRun, expected = None))
    assertResult(Export)(s.binding)
    // CollabGraph.build repeats the check against the input on its own.
    Vector(
      withProvenance(input)(_.copy(upstreamRunId = OtherRun)),
      withProvenance(input)(_.copy(snapshot = OtherSnap)),
      withProvenance(input)(_.copy(snapshot = J11Snap))
    ).foreach(in => assertResult(NotBound)(code(CollabGraph.build(spark, in, s, cfg("nb")))))
    s.release()
  }

  test(
    "G1-09 adversarial runs: a J11 snapshot equal to the export's does not bind; composite does"
  ) {
    // J11's own snapshot equals the export snapshot, but DBLP_EXTRACT names another snapshot.
    val sameSnap = writeRun(
      "j11-snapshot-equals-export",
      j11Snap = Export.snapshot,
      ups = upstreams(Export.copy(snapshot = OtherSnap))
    )
    val f1 = refused(openProd(sameSnap, snapshot = Export.snapshot))
    assertResult(NotBound)(f1.code)
    // J11's own runId equals the export's upstream run, but DBLP_EXTRACT names another run.
    val sameRun = writeRun(
      "j11-run-equals-export-upstream",
      j11Run = Export.runId,
      ups = upstreams(Export.copy(runId = OtherRun))
    )
    assertResult(NotBound)(refused(openProd(sameRun, runId = Export.runId)).code)
    // DBLP_EXTRACT snapshot equals the export's, its run ID differs.
    val sameExtractSnap =
      writeRun("extract-snapshot-only", ups = upstreams(Export.copy(runId = OtherRun)))
    assertResult(NotBound)(refused(openProd(sameExtractSnap)).code)
    // DBLP_EXTRACT run ID equals the export's, its snapshot differs.
    val sameExtractRun =
      writeRun("extract-run-only", ups = upstreams(Export.copy(snapshot = OtherSnap)))
    assertResult(NotBound)(refused(openProd(sameExtractRun)).code)
    // The J11 snapshot is a composite that differs from the export snapshot and the J11 run ID is
    // its own: the run binds through DBLP_EXTRACT alone.
    val s = opened(openProd(validRun))
    assert(J11Snap != Export.snapshot && J11Run != Export.runId)
    assertResult(Export)(s.binding)
    s.release()
    // A J11 run whose own snapshot equals the extraction snapshot AND whose DBLP_EXTRACT matches
    // still binds: equality of the two snapshots is not itself refused.
    val equalBoth = writeRun("j11-snapshot-equals-bound", j11Snap = Export.snapshot)
    val t = opened(openProd(equalBoth, snapshot = Export.snapshot))
    assertResult(Export)(t.binding)
    t.release()
  }

  test("G1-10 upstreams of other roles that name the export never bind the run") {
    val others = ResolutionUpstreamRole.values.filterNot(_ == ResolutionUpstreamRole.DblpExtract)
    assertResult(4)(others.size)
    val dblpElsewhere = ExtractionBinding(OtherRun, OtherSnap)
    (others.map(r => r.wire -> Map(r -> Export)) :+ ("all four" -> others.map(_ -> Export).toMap))
      .foreach { case (k, over) =>
        val w = writeRun("role-" + k.replace(' ', '-'), ups = upstreams(dblpElsewhere, over))
        val f = refused(openProd(w))
        assertResult(NotBound, k)(f.code)
        assert(f.detail.contains(dblpElsewhere.runId), k + ": " + f.detail)
        // Without an expected binding the adapter reports the DBLP_EXTRACT entry only.
        val s = opened(openProd(w, expected = None))
        assertResult(dblpElsewhere, k)(s.binding)
        s.release()
      }
    // The in-memory guard: zero or two DBLP_EXTRACT entries is MAPPING_UPSTREAM_INVALID.
    val ups = upstreams(Export)
    val dblp = ups.filter(_.role == ResolutionUpstreamRole.DblpExtract)
    assertResult(Left(UpstreamInvalid))(
      ResolutionMappingSource.dblpExtractBinding(ups.diff(dblp)).left.map(_.code)
    )
    assertResult(Left(UpstreamInvalid))(
      ResolutionMappingSource.dblpExtractBinding(ups ++ dblp).left.map(_.code)
    )
    assertResult(Right(Export))(ResolutionMappingSource.dblpExtractBinding(ups.reverse))
  }

  test("G1-11 a binding refusal after the reader accepted releases the reader's cached read") {
    val before = persisted
    assertResult(NotBound)(
      refused(openProd(validRun, expected = Some(Export.copy(snapshot = OtherSnap)))).code
    )
    assertResult(before)(persisted)
    val s = opened(openProd(validRun))
    assert(persisted.size > before.size, "an accepted run keeps its cached read")
    s.release()
    assertResult(before)(persisted)
  }

  // ================================================================================================
  // Production wiring.

  test("G1-12 ProductionResolver: bound adapter from the export provenance, typed refusals") {
    val in = input
    resolve(resolverArgs(validRun), in) match {
      case Right(s: ResolutionMappingSource) =>
        assertResult(Export)(s.binding)
        assertResult(OriginResolutionRun)(s.provenance.contentOrigin)
        assertResult(None)(s.provenance.contentSha256)
        assertResult(ExpectedRows)(rowsOf(s))
        s.release()
      case other => fail(other.toString)
    }
    // The expected binding is the input's upstream: another input snapshot or run is not bound.
    assertResult(NotBound)(
      code(resolve(resolverArgs(validRun), withProvenance(in)(_.copy(snapshot = OtherSnap))))
    )
    assertResult(NotBound)(
      code(resolve(resolverArgs(validRun), withProvenance(in)(_.copy(upstreamRunId = OtherRun))))
    )
    // The extraction snapshot passed as --resolution-snapshot is the reader's WRONG_SNAPSHOT.
    val asExtract = resolve(resolverArgs(validRun, snapshot = Export.snapshot), in)
    assertResult(SourceRefused)(code(asExtract))
    assert(asExtract.left.get.detail.startsWith("WRONG_SNAPSHOT: "))
    // Reader refusals keep their code first in the detail.
    val unpublished = writeRun("unpublished")
    Files.delete(unpublished.completionPath)
    val np = resolve(resolverArgs(unpublished), in)
    assertResult(SourceRefused)(code(np))
    assert(np.left.get.detail.startsWith("NOT_PUBLISHED: "), np)
    val standIn =
      writeRun("stand-in-prod", policySha256 = SyntheticResolutionAcceptance.StandInSha256)
    assert(resolve(resolverArgs(standIn), in).left.get.detail.startsWith("POLICY_NOT_ACCEPTED: "))
    val failed = writeRun(
      "failed-outcome",
      outcome = _ =>
        ResolutionRunSamples.failedX10Args.copy(
          runId = rid(J11Run),
          snapshot = J11Snap,
          policySha256 = AcceptedSha
        )
    )
    val fo = resolve(resolverArgs(failed), in)
    assertResult(SourceRefused)(code(fo))
    assert(fo.left.get.detail.startsWith("OUTCOME_NOT_SUCCEEDED: "), fo)
    val missingDir =
      resolve(resolverArgs(validRun) + ("resolution-run" -> next("absent").toString), in)
    assert(missingDir.left.get.detail.startsWith("RUN_DIRECTORY_NOT_OPENED: "), missingDir)
    assertResult(InvalidConfig)(code(resolve(resolverArgs(validRun, runId = "run-xyz"), in)))
  }

  test("G1-13 ProductionResolver: missing arguments name them; the old snapshot key is not one") {
    val in = input
    val none = resolve(Map("mapping-kind" -> "resolution"), in)
    assertResult(SourceUnavailable)(code(none))
    assert(
      none.left.get.detail.contains(
        "Missing arguments: --resolution-run, --resolution-run-id, --resolution-snapshot."
      ),
      none
    )
    // The old `snapshot` key, even holding the right J11 snapshot, does not stand in for
    // --resolution-snapshot; nothing is opened.
    val old = resolve(resolverArgs(validRun) - "resolution-snapshot" + ("snapshot" -> J11Snap), in)
    assertResult(SourceUnavailable)(code(old))
    assert(old.left.get.detail.contains("Missing arguments: --resolution-snapshot."), old)
    Vector("resolution-run", "resolution-run-id").foreach { k =>
      val r = resolve(resolverArgs(validRun) - k, in)
      assertResult(SourceUnavailable, k)(code(r))
      assert(r.left.get.detail.contains("Missing arguments: --" + k + "."), r)
    }
    // The CLI parser: --snapshot is unknown, a repeated --resolution-snapshot is refused.
    assertResult(Left("unknown flag --snapshot"))(
      CollabGraphJob.parseArgs(Array("--snapshot", J11Snap))
    )
    assert(
      CollabGraphJob
        .parseArgs(Array("--resolution-snapshot", J11Snap, "--resolution-snapshot", Te1.Snapshot))
        .isLeft
    )
  }

  // ================================================================================================
  // G4.

  test("G1-14 G4: a resolver-built RESOLUTION mapping is refused without the authorization") {
    val in = input
    val inputs: Vector[(String, CollabInput)] = Vector(
      "SYNTHETIC flat" -> in,
      "J09 REAL_RESERIALIZED" -> withProvenance(in)(
        _.copy(kind = InputProvenance.KindJ09Export, evidenceClass = "REAL_RESERIALIZED")
      ),
      "J09 REAL_RAW_EXTRACT" -> withProvenance(in)(
        _.copy(kind = InputProvenance.KindJ09Export, evidenceClass = "REAL_RAW_EXTRACT")
      )
    )
    val s = resolve(resolverArgs(validRun), in) match {
      case Right(m: ResolutionMappingSource) => m
      case other                             => fail(other.toString)
    }
    inputs.foreach { case (k, i) =>
      val config = cfg("g4")
      assert(!config.authorizeFixtureRuleOnRealInput)
      val r = CollabGraph.build(spark, i, s, config)
      assertResult(G4, k)(code(r))
      assert(r.left.get.detail.contains("--authorize-fixture-rule-on-real-input"), k)
    }
    s.release()
    // Only the boolean flag sets the authorization; spoofed forms are usage errors, absence is false.
    assert(CollabGraphJob.parseArgs(Array("--authorize-fixture-rule-on-real-input=true")).isLeft)
    assert(
      CollabGraphJob.parseArgs(Array("--authorize-fixture-rule-on-real-input", "false")).isLeft
    )
    assert(CollabGraphJob.parseArgs(Array("--authorize-fixture-rule-on-real-inpu")).isLeft)
    val noFlag = ok(
      CollabGraphJob.configOf(
        spark,
        ok(CollabGraphJob.parseArgs(Array("--windows", "2020-2021", "--checkpoint-dir", "x")))
      )
    )
    assert(!noFlag.authorizeFixtureRuleOnRealInput)
  }

  test("G1-15 G4 positive control on SYNTHETIC input: only the authorization passes; manifest") {
    // SYNTHETIC-class input only (never real input). Shows that the refusal in G1-14 is G4 and that
    // the explicit authorization is what passes it; the published mapping block is then checked.
    val s = opened(openProd(validRun))
    val in = input
    assertResult("SYNTHETIC")(in.provenance.evidenceClass)
    val r = ok(CollabGraph.build(spark, in, s, cfg("authorized", authorize = true)))
    val out = next("published")
    val w =
      ok(CollabOutputs.write(spark, r, hadoopPath(out), Vector("te-g1" -> "positive-control")))
    val dir = Paths.get(w.runDir.toUri)
    val manifest =
      parse(new String(Files.readAllBytes(dir.resolve(CollabOutputs.ManifestFileName)), "UTF-8"))
    val mb = manifest / "inputs" / "mapping"
    assertResult(KindResolution)((mb / "kind").str)
    assertResult(PolicyLabel)((mb / "label").str)
    assertResult(AcceptedSha)((mb / "policySha256").str)
    assertResult(J11Run)((mb / "mappingRunId").str)
    assertResult(Export.runId)((mb / "boundUpstreamRunId").str)
    assertResult(Export.snapshot)((mb / "boundSnapshot").str)
    assertResult(OriginResolutionRun)((mb / "contentOrigin").str)
    assertResult(WNull)(mb / "contentSha256")
    assert(CollabOutputs.readVerified(spark, hadoopPath(dir)).isRight)
    assertResult(Right(MappingContent.NotApplicable(OriginResolutionRun)))(
      CollabOutputs.inspectMappingContent(spark, hadoopPath(dir))
    )
    s.release()
  }

  test("G1-16 no silent scope filter: a non-DBLP authorship is a row and the build refuses it") {
    val files = authorshipFiles
    val w = writeRun("openalex-extra", authorships = Vector(files(0) ++ openAlexLine, files(1)))
    val s = opened(openProd(w))
    val rows = rowsOf(s)
    assertResult(ExpectedRows.size + 1)(rows.size)
    assert(rows.exists(_.workId == "openalex:W7700001"))
    // Fail closed (SYNTHETIC input, authorization given only to reach the row checks): refused as
    // a mismatch, never dropped.
    assertResult(RowMismatch)(
      code(CollabGraph.build(spark, input, s, cfg("mismatch", authorize = true)))
    )
    s.release()
  }

  // ================================================================================================
  // CLI exit codes over the tracked S2 export fixture (no authorization flag anywhere).

  test(
    "G1-17 CLI: projection, G4, reader, binding and usage refusals keep exit codes; nothing written"
  ) {
    val s2 = GraphExportReaderSpec.S2
    val s2Binding = ExtractionBinding(s2.upstreamRunId, s2.snapshot)
    val composite = s2.snapshot + "__te-g1-openalex-v0"
    val bound = writeRun("s2-bound", j11Snap = composite, ups = upstreams(s2Binding))
    def argv(
        run: ResolutionRunFixture.Written,
        runId: String = J11Run,
        snap: Option[String] = Some(composite),
        extra: Vector[String] = Vector.empty
    ): (Array[String], JPath) = {
      val out = next("cli-out")
      val a = Vector(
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
        next("cli-cp").toString,
        "--out",
        out.toString
      )
      (a.toArray, out)
    }
    def runCli(a: (Array[String], JPath)): CollabGraphJob.Outcome = {
      val o = CollabGraphJob.run(
        spark,
        a._1,
        CollabGraphJob.ExportSource,
        CollabGraphJob.ProductionResolver,
        Vector.empty
      )
      assert(!Files.exists(a._2), "an output directory was written: " + a._2)
      o
    }
    def refusedWith(o: CollabGraphJob.Outcome, c: String, prefix: String = ""): Unit =
      o match {
        case r @ Refused(refusal) =>
          assertResult(3)(r.exitCode)
          assertResult(c)(refusal.code)
          assert(refusal.detail.startsWith(prefix), refusal.detail)
        case other => fail(other.toString)
      }
    def usage(o: CollabGraphJob.Outcome, text: String): Unit =
      o match {
        case u @ Usage(p) =>
          assertResult(2)(u.exitCode)
          assert(p.contains(text), p)
        case other => fail(other.toString)
      }
    // TE-PROJ-1: `bound` binds to S2 through DBLP_EXTRACT but its AUTHORSHIPS are this file's g1
    // works under the TE-1 snapshot, so it does not cover the S2 export. Under the SP-PROJ-1
    // projection (owner order record 17) that is MAPPING_PROJECTION_REFUSED before the build, with
    // every row DBLP_SNAPSHOT_NOT_BOUND (11 g1 mentions) and every S2 mention missing (25).
    val notCovering = runCli(argv(bound))
    refusedWith(notCovering, ProjectionRefused, "dblp-source-projection-v0 refused: ")
    val d = notCovering.asInstanceOf[Refused].refusal.detail
    assert(d.contains("DBLP_SNAPSHOT_NOT_BOUND=" + ExpectedRows.size), d)
    assert(d.contains("MISSING_DBLP_MAPPING=" + s2.mentions), d)
    assert(d.contains("excludedRows=0"), d)
    // G4 is kept on a run whose AUTHORSHIPS cover the S2 export exactly (one DBLP row per S2
    // mention, under the S2 extraction snapshot): the projection passes and the build refuses G4
    // because no authorization is given.
    val covering = writeRun(
      "s2-covering",
      authorships = s2CoveringFiles(s2),
      j11Snap = composite,
      ups = upstreams(s2Binding)
    )
    refusedWith(runCli(argv(covering)), G4)
    refusedWith(runCli(argv(bound, runId = OtherRun)), SourceRefused, "WRONG_RUN_ID: ")
    refusedWith(runCli(argv(bound, snap = Some(s2.snapshot))), SourceRefused, "WRONG_SNAPSHOT: ")
    refusedWith(runCli(argv(validRun, snap = Some(J11Snap))), NotBound)
    refusedWith(runCli(argv(bound, snap = None)), SourceUnavailable)
    usage(runCli(argv(bound, runId = "not-a-run-id")), "--resolution-run-id is not a RunId")
    usage(runCli(argv(bound, extra = Vector("--snapshot", s2.snapshot))), "unknown flag --snapshot")
    usage(
      runCli(argv(bound, snap = None, extra = Vector("--snapshot", composite))),
      "unknown flag --snapshot"
    )
  }

  // ================================================================================================
  // SP-7 behaviour unchanged.

  test("G1-18 SP-7 unchanged: TSV_FILE and IN_MEMORY as before; RESOLUTION_RUN rules hold") {
    val rows = Te1.mappingRows(Works)
    val text = Vector(
      "# mapping-run-id: " + Te1.MappingRun,
      "# bound-upstream-run-id: " + Te1.Upstream,
      "# bound-snapshot: " + Te1.Snapshot
    ) ++ rows.map(r =>
      Vector(r.mentionId, r.workId, r.resolution, r.researcherId.getOrElse("")).mkString("\t")
    )
    val bytes = utf8(text.mkString("\n") + "\n")
    val f = next("mapping").resolve("m.tsv")
    Files.createDirectories(f.getParent)
    Files.write(f, bytes)
    val tsv = FixtureMappingSource.fromTsv(f)
    assertResult("TSV_FILE")(tsv.provenance.contentOrigin)
    assertResult(Some(mySha(bytes)))(tsv.provenance.contentSha256)
    assertResult(rows)(tsv.mappingRows)
    val mem = Te1.mapping(rows)
    assertResult("IN_MEMORY")(mem.provenance.contentOrigin)
    assertResult(None)(mem.provenance.contentSha256)
    assertResult("RIGHT")(code(CollabGraph.build(spark, input, mem, cfg("in-memory"))))
    // The adapter's provenance cannot claim a digest or another origin, and a FIXTURE mapping
    // cannot claim RESOLUTION_RUN.
    val s = opened(openProd(validRun))
    val p = s.provenance
    s.release()
    Vector(
      p.copy(contentSha256 = Some(mySha(bytes))),
      p.copy(contentOrigin = "TSV_FILE", contentSha256 = Some(mySha(bytes))),
      p.copy(contentOrigin = "TSV_FILE"),
      mem.provenance.copy(contentOrigin = OriginResolutionRun)
    ).foreach { claimed =>
      assert(MappingContent.problem(claimed).isDefined, claimed)
      assertResult(DigestInvalid, claimed)(
        code(
          CollabGraph.build(
            spark,
            input,
            Te1ClaimingMapping(rows, claimed),
            cfg("claim", authorize = true)
          )
        )
      )
    }
  }

}
