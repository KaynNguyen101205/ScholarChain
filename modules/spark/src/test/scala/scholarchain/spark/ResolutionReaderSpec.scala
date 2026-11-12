package scholarchain.spark

import java.nio.file.{Files, Path}

import org.apache.spark.SparkException
import org.apache.spark.sql.SparkSession
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._
import scholarchain.spark.ResolutionReader.{ReaderBounds, RefusalCode, Refusal, ValidatedResolution}
import scholarchain.spark.ResolutionRunFixture._

/** In-process tests of the Scala 2.12 resolution reader (policy `researcher-resolution-v1` section
  * 7.6, readers (a) to (g); JOBS.md reader bounds and codes). Regular files, directories and
  * symbolic links only: no FIFO is created or opened in this JVM (FIFO cases are in
  * `ResolutionReaderFifoSpec`, each in a bounded child JVM). Every run is SYNTHETIC, written by
  * `ResolutionRunFixture` with the `core212` codecs under modules/spark/target, and is read through
  * the F-17 seam with `SyntheticResolutionAcceptance` unless a test names `open`.
  */
class ResolutionReaderSpec extends AnyFunSuite with BeforeAndAfterAll {

  private var spark: SparkSession = _

  private lazy val base: Path = sparkTarget.resolve("resolution-reader-spec")

  override def beforeAll(): Unit = {
    super.beforeAll()
    spark = SparkSession
      .builder()
      .appName("scholarchain-resolution-reader-spec")
      .master("local[2]")
      .config("spark.ui.enabled", "false")
      .config("spark.sql.shuffle.partitions", "3")
      .config("spark.default.parallelism", "3")
      .config("spark.driver.host", "127.0.0.1")
      .config("spark.driver.bindAddress", "127.0.0.1")
      .getOrCreate()
  }

  override def afterAll(): Unit =
    try if (spark != null) spark.stop()
    finally
      try deleteTree(base)
      finally super.afterAll()

  private def fresh(name: String): Path = {
    Files.createDirectories(base)
    Files.createTempDirectory(base, name + "-").resolve("run")
  }

  private def openSynthetic(
      runDir: Path,
      bounds: ReaderBounds = ReaderBounds.Production,
      runId: RunId = Rid,
      snapshot: String = Snapshot
  ): Either[Refusal, ValidatedResolution] =
    ResolutionReader.openWith(spark, runDir, runId, snapshot, SyntheticResolutionAcceptance, bounds)

  private def refusal(result: Either[Refusal, ValidatedResolution]): Refusal =
    result match {
      case Left(r)  => r
      case Right(_) => fail("expected a refusal, but the run was read")
    }

  private def accepted(result: Either[Refusal, ValidatedResolution]): ValidatedResolution =
    result match {
      case Left(r)  => fail("expected the run to be read, but: " + r)
      case Right(v) => v
    }

  private def assertCode(expected: RefusalCode)(result: Either[Refusal, ValidatedResolution]) =
    withClue(result.left.toOption.fold("read")(_.toString)) {
      assertResult(expected.wire)(refusal(result).code.wire)
    }

  private def counts(v: ValidatedResolution): Vector[Long] =
    Vector(
      v.authorships.count(),
      v.counts.count(),
      v.derivedDecisions.count(),
      v.membership.count(),
      v.researchers.count(),
      v.reviewItems.count()
    )

  private def withFiles(edit: Vector[(String, Array[Byte])] => Vector[(String, Array[Byte])]) =
    edit(defaultFiles)

  private def bytesOf(p: Path): Array[Byte] = Files.readAllBytes(p)

  private def sameLengthChange(p: Path): Unit = {
    val b = bytesOf(p)
    // The first byte is '{'; '[' keeps the length and changes the SHA-256.
    b(0) = '['.toByte
    Files.write(p, b)
  }

  private def linkInPlace(p: Path): Unit = {
    val target = p.resolveSibling("link-target-" + p.getFileName)
    Files.move(p, target)
    Files.createSymbolicLink(p, target)
  }

  /** Replaces `relative` with a symbolic link to a regular file at the run root, so no other entry
    * is added beside it.
    */
  private def linkOutside(w: Written, relative: String): Unit = {
    deleteTree(w.path(relative))
    Files.createSymbolicLink(w.path(relative), w.path("run-manifest.json"))
  }

  // ---------------------------------------------------------------------------------------------
  // The accepted control and what the reader exposes.

  test("control: a SYNTHETIC run under the stand-in is read, every artifact typed by its codec") {
    val w = write(fresh("control"))
    val v = accepted(openSynthetic(w.runDir))
    assertResult(Vector(2L, 1L, 1L, 3L, 1L, 3L))(counts(v))
    ResolutionArtifact.values.foreach(a =>
      assertResult(DefaultRecords(a), a.wire)(
        v.completion.artifacts.find(_.artifact == a).get.records
      )
    )
    assertResult(Rid)(v.completion.runId)
    assertResult(Snapshot)(v.completion.snapshot)
    assert(ResolutionOutcomeRule.accepts(v.outcome, Rid, Snapshot))
    assertResult(w.runDir.toAbsolutePath.toString)(v.runDir)
  }

  test("every record keeps its own provenance: the resolution run, its producer and its label") {
    val v = accepted(openSynthetic(write(fresh("provenance")).runDir))
    def wrong(p: Provenance): Boolean =
      p.runId != Rid || p.producer != ResolutionOutputs.Producer ||
        !p.policyVersion.contains(ResolutionOutputs.PolicyLabel)
    assertResult(0L)(v.authorships.filter(a => wrong(a.provenance)).count())
    assertResult(0L)(v.membership.filter(m => wrong(m.provenance)).count())
    assertResult(0L)(v.researchers.filter(r => wrong(r.provenance)).count())
    assertResult(0L)(v.reviewItems.filter(r => wrong(r.provenance)).count())
    assertResult(0L)(v.derivedDecisions.filter(d => wrong(d.provenance)).count())
    assertResult(0L)(v.counts.filter(c => wrong(c.provenance)).count())
  }

  test("IDs are classified by declared type: scr1, md2 and rqi1 values are read in their fields") {
    val v = accepted(openSynthetic(write(fresh("typed-ids")).runDir))
    // A MAPPED authorship names a researcher (scr1): the graph-export prefix test would refuse it.
    assertResult(1L)(
      v.authorships.filter(_.researcherId.exists(_.value.startsWith("scr1:"))).count()
    )
    assertResult(1L)(v.derivedDecisions.filter(_.decisionId.value.startsWith("md2:")).count())
    assertResult(3L)(v.reviewItems.filter(_.reviewItemId.value.startsWith("rqi1:")).count())
  }

  test("the single read is cached MEMORY_AND_DISK (record 353); after unpersist it recomputes") {
    val w = write(fresh("cache-level"))
    val v = accepted(openSynthetic(w.runDir))
    assertResult(org.apache.spark.storage.StorageLevel.MEMORY_AND_DISK)(v.cacheLevel)
    v.unpersist()
    // Unchanged files: the recompute re-reads, re-compares the digests and yields the same records.
    assertResult(Vector(2L, 1L, 1L, 3L, 1L, 3L))(counts(v))
    assertResult(1L)(v.authorships.filter(_.researcherId.isDefined).count())
  }

  test("an artifact with no record is listed with files [] and read as empty") {
    val files = withFiles(_.filterNot(_._1.contains("/review-items/")))
    val v = accepted(openSynthetic(write(fresh("empty-artifact"), files).runDir))
    assertResult(Vector(2L, 1L, 1L, 3L, 1L, 0L))(counts(v))
  }

  test("a symbolic link at the run directory is followed by step (i), as RR section 2.1 PE-2") {
    val w = write(fresh("run-link"))
    val link = w.runDir.resolveSibling("run-link")
    Files.createSymbolicLink(link, w.runDir)
    accepted(openSynthetic(link))
    // A chain of links to the run directory is followed too (D3).
    val chain = w.runDir.resolveSibling("run-link-2")
    Files.createSymbolicLink(chain, link)
    accepted(openSynthetic(chain))
  }

  test("D3: the run-directory pre-read follows links and reports only a non-directory") {
    val w = write(fresh("driver-d3"))
    val file = w.runDir.resolveSibling("a-file")
    Files.write(file, Array[Byte]('x'.toByte))
    val toFile = w.runDir.resolveSibling("link-to-file")
    Files.createSymbolicLink(toFile, file)
    val toLink = w.runDir.resolveSibling("link-to-link-to-file")
    Files.createSymbolicLink(toLink, toFile)
    val toDir = w.runDir.resolveSibling("link-to-dir")
    Files.createSymbolicLink(toDir, w.runDir)
    val dangling = w.runDir.resolveSibling("dangling")
    Files.createSymbolicLink(dangling, w.runDir.resolveSibling("nothing-here"))
    val loop = w.runDir.resolveSibling("loop")
    Files.createSymbolicLink(loop, loop)
    assertResult(Some("a regular file"))(ResolutionNio.runDirectoryPreRead(file))
    assertResult(Some("a regular file"))(ResolutionNio.runDirectoryPreRead(toFile))
    assertResult(Some("a regular file"))(ResolutionNio.runDirectoryPreRead(toLink))
    assertResult(None)(ResolutionNio.runDirectoryPreRead(w.runDir))
    assertResult(None)(ResolutionNio.runDirectoryPreRead(toDir))
    // No file of that name, a dangling link and a link loop are left to step (i).
    assertResult(None)(ResolutionNio.runDirectoryPreRead(w.runDir.resolveSibling("absent")))
    assertResult(None)(ResolutionNio.runDirectoryPreRead(dangling))
    assertResult(None)(ResolutionNio.runDirectoryPreRead(loop))
    // Through the reader each of those is RUN_DIRECTORY_NOT_OPENED; the non-directories by the
    // pre-read, which says so in the detail.
    Vector(file, toFile, toLink).foreach { p =>
      val r = refusal(openSynthetic(p))
      assertResult(RefusalCode.RunDirectoryNotOpened.wire, p)(r.code.wire)
      assert(r.detail.contains("pre-read"), r)
    }
    Vector(dangling, loop).foreach { p =>
      val r = refusal(openSynthetic(p))
      assertResult(RefusalCode.RunDirectoryNotOpened.wire, p)(r.code.wire)
      assert(!r.detail.contains("pre-read"), r)
    }
  }

  test(
    "D3 on the executor and (e) paths: readPartition and unlistedCheck called directly sort a " +
      "non-directory by the pre-read (record 388 finding 1)"
  ) {
    // `checkRun` refuses every non-directory first, so through `openWith` these two paths never
    // see one; each is called here directly with the run's own listed tasks.
    val w = write(fresh("executor-d3"))
    val tasks = ResolutionReader.listedTasks(w.completion)
    assert(tasks.nonEmpty)
    val file = w.runDir.resolveSibling("a-file")
    Files.write(file, Array[Byte]('x'.toByte))
    val toFile = w.runDir.resolveSibling("link-to-file")
    Files.createSymbolicLink(toFile, file)
    val toLink = w.runDir.resolveSibling("link-to-link-to-file")
    Files.createSymbolicLink(toLink, toFile)
    val max = ReaderBounds.Production.maxLineBytes
    def results(p: Path): Vector[ResolutionReader.FileResult] =
      ResolutionReader.readPartition(p.toString, tasks, max).collect {
        case f: ResolutionReader.FileResult => f
      }
    // Controls: the run directory itself, and a link to it, read every listed file and pass (e).
    Vector(w.runDir, w.runDir.resolveSibling("link-to-run")).foreach { p =>
      if (p != w.runDir) Files.createSymbolicLink(p, w.runDir)
      val rs = results(p)
      assertResult(tasks.map(_.path), p)(rs.map(_.path))
      assert(rs.forall(_.failure.isEmpty), rs)
      assertResult(Right(()), p)(ResolutionReader.unlistedCheck(p, tasks))
    }
    Vector(file, toFile, toLink).foreach { p =>
      val rs = results(p)
      assertResult(tasks.map(_.path), p)(rs.map(_.path))
      rs.foreach { r =>
        assertResult(Some(RefusalCode.RunDirectoryNotOpened.wire), r)(r.failure.map(_.wire))
        assert(r.detail.contains("pre-read"), r)
      }
      ResolutionReader.unlistedCheck(p, tasks) match {
        case Left(r) =>
          assertResult(RefusalCode.RunDirectoryNotOpened.wire, p)(r.code.wire)
          assert(r.detail.contains("pre-read"), r)
        case Right(_) => fail("(e) passed on a non-directory at " + p)
      }
    }
    // An absent run directory is left to step (i) on both paths: refused, not by the pre-read.
    val absent = w.runDir.resolveSibling("absent")
    assertResult(tasks.map(_.path))(results(absent).map(_.path))
    results(absent).foreach { r =>
      assertResult(Some(RefusalCode.RunDirectoryNotOpened.wire), r)(r.failure.map(_.wire))
      assert(!r.detail.contains("pre-read"), r)
    }
    ResolutionReader.unlistedCheck(absent, tasks) match {
      case Left(r) =>
        assertResult(RefusalCode.RunDirectoryNotOpened.wire)(r.code.wire)
        assert(!r.detail.contains("pre-read"), r)
      case Right(_) => fail("(e) passed on an absent run directory")
    }
  }

  test("the reader restores the caller's job group") {
    val sc = spark.sparkContext
    sc.setJobGroup("caller-group", "caller", interruptOnCancel = false)
    try {
      accepted(openSynthetic(write(fresh("job-group")).runDir))
      assertResult("caller-group")(sc.getLocalProperty("spark.jobGroup.id"))
    } finally sc.clearJobGroup()
  }

  // ---------------------------------------------------------------------------------------------
  // (a): the completion.

  test("(a) RUN_DIRECTORY_NOT_OPENED: an absent run directory, and a regular file at its name") {
    val absent = fresh("absent")
    assertCode(RefusalCode.RunDirectoryNotOpened)(openSynthetic(absent))
    val file = fresh("file-at-run")
    Files.createDirectories(file.getParent)
    Files.write(file, Array[Byte]('x'.toByte))
    assertCode(RefusalCode.RunDirectoryNotOpened)(openSynthetic(file))
  }

  test("(a) NOT_PUBLISHED: no final completion, with or without a staged or withdrawn one") {
    val w = write(fresh("not-published"))
    val bytes = w.completionBytes
    Files.delete(w.completionPath)
    assertCode(RefusalCode.NotPublished)(openSynthetic(w.runDir))
    Files.write(w.path("_resolution-run-completion.json.tmp"), bytes)
    assertCode(RefusalCode.NotPublished)(openSynthetic(w.runDir))
    Files.write(w.path("_resolution-run-completion.json.revoked"), bytes)
    assertCode(RefusalCode.NotPublished)(openSynthetic(w.runDir))
  }

  test("(a) COMPLETION_NOT_REGULAR: a symbolic link to a valid copy, and a directory") {
    val w = write(fresh("completion-link"))
    linkInPlace(w.completionPath)
    assertCode(RefusalCode.CompletionNotRegular)(openSynthetic(w.runDir))
    val d = write(fresh("completion-dir"))
    Files.delete(d.completionPath)
    Files.createDirectory(d.completionPath)
    assertCode(RefusalCode.CompletionNotRegular)(openSynthetic(d.runDir))
  }

  test("(a) COMPLETION_TOO_LARGE: exactly the bound is read, one byte more is refused") {
    val w = write(fresh("completion-bound"))
    val n = w.completionBytes.length.toLong
    accepted(openSynthetic(w.runDir, ReaderBounds.Production.copy(completion = n)))
    assertCode(RefusalCode.CompletionTooLarge)(
      openSynthetic(w.runDir, ReaderBounds.Production.copy(completion = n - 1L))
    )
  }

  test("(a) COMPLETION_TOO_LARGE at the real bound of 67,108,864 bytes (one byte more)") {
    assertResult(67108864L)(ResolutionReader.CompletionBound)
    val w = write(fresh("completion-real-bound"))
    try {
      val padding = Array.fill[Byte](
        (ResolutionReader.CompletionBound + 1L).toInt - w.completionBytes.length
      )(' '.toByte)
      Files.write(w.completionPath, w.completionBytes ++ padding)
      assertResult(ResolutionReader.CompletionBound + 1L)(Files.size(w.completionPath))
      assertCode(RefusalCode.CompletionTooLarge)(openSynthetic(w.runDir))
    } finally Files.deleteIfExists(w.completionPath)
  }

  test("(a) MALFORMED_RUN_COMPLETION: not JSON, a missing or added member, malformed UTF-8") {
    val w = write(fresh("completion-malformed"))
    val good = w.completionBytes
    Files.write(w.completionPath, Utf8.encode("not json"))
    assertCode(RefusalCode.MalformedRunCompletion)(openSynthetic(w.runDir))
    Files.write(w.completionPath, replaced(good, "\"producer\":\"ResearcherResolutionJob\",", ""))
    assertCode(RefusalCode.MalformedRunCompletion)(openSynthetic(w.runDir))
    Files.write(w.completionPath, insertedAfter(good, "{", Utf8.encode("\"extra\":1,")))
    assertCode(RefusalCode.MalformedRunCompletion)(openSynthetic(w.runDir))
    // 0xFF inside an upstream runDir, which no rule compares: a decoder that replaced it with
    // U+FFFD would accept the completion; the strict UTF-8 entry point refuses it.
    val malformed = insertedAfter(good, "\"runDir\":\"/synthetic/runs/", Array[Byte](0xff.toByte))
    Files.write(w.completionPath, malformed)
    assertCode(RefusalCode.MalformedRunCompletion)(openSynthetic(w.runDir))
    Files.write(w.completionPath, good)
    accepted(openSynthetic(w.runDir))
  }

  test("(a) a completion with insignificant whitespace and another member order still reads") {
    val w = write(fresh("completion-whitespace"))
    Files.write(w.completionPath, Utf8.encode(" \n") ++ w.completionBytes ++ Utf8.encode("\n"))
    accepted(openSynthetic(w.runDir))
  }

  test("(a) WRONG_RUN_ID and WRONG_SNAPSHOT: the completion must name the run and snapshot asked") {
    val w = write(fresh("wrong-run"))
    assertCode(RefusalCode.WrongRunId)(openSynthetic(w.runDir, runId = OtherRid))
    assertCode(RefusalCode.WrongSnapshot)(openSynthetic(w.runDir, snapshot = "another-snapshot"))
    val other = write(fresh("completion-other-run"), completionRunId = OtherRid)
    assertCode(RefusalCode.WrongRunId)(openSynthetic(other.runDir))
    val snap = write(fresh("completion-other-snapshot"), completionSnapshot = "another-snapshot")
    assertCode(RefusalCode.WrongSnapshot)(openSynthetic(snap.runDir))
  }

  // ---------------------------------------------------------------------------------------------
  // (g): the outcome, judged only by ResolutionOutcomeRule.check.

  test("(g) OUTCOME_NOT_READABLE: absent (committed with no outcome), a directory, a link") {
    val absent = write(fresh("outcome-absent"))
    Files.delete(absent.outcomePath)
    assertCode(RefusalCode.OutcomeNotReadable)(openSynthetic(absent.runDir))
    val dir = write(fresh("outcome-dir"))
    Files.delete(dir.outcomePath)
    Files.createDirectory(dir.outcomePath)
    assertCode(RefusalCode.OutcomeNotReadable)(openSynthetic(dir.runDir))
    val link = write(fresh("outcome-link"))
    linkInPlace(link.outcomePath)
    assertCode(RefusalCode.OutcomeNotReadable)(openSynthetic(link.runDir))
  }

  test("(g) OUTCOME_NOT_READABLE: not JSON, an added member, malformed UTF-8, over the bound") {
    val w = write(fresh("outcome-malformed"))
    val good = w.outcomeBytes
    Files.write(w.outcomePath, Utf8.encode("{"))
    assertCode(RefusalCode.OutcomeNotReadable)(openSynthetic(w.runDir))
    Files.write(w.outcomePath, insertedAfter(good, "{", Utf8.encode("\"extra\":1,")))
    assertCode(RefusalCode.OutcomeNotReadable)(openSynthetic(w.runDir))
    Files.write(
      w.outcomePath,
      insertedAfter(good, "\"jobId\":\"job_local", Array[Byte](0xc3.toByte))
    )
    assertCode(RefusalCode.OutcomeNotReadable)(openSynthetic(w.runDir))
    Files.write(w.outcomePath, good)
    val n = good.length.toLong
    accepted(openSynthetic(w.runDir, ReaderBounds.Production.copy(outcome = n)))
    assertCode(RefusalCode.OutcomeNotReadable)(
      openSynthetic(w.runDir, ReaderBounds.Production.copy(outcome = n - 1L))
    )
  }

  private def ruleRefusal(
      name: String,
      expected: ResolutionOutcomeRefusal
  )(edit: ResolutionRunSamples.OutcomeArgs => ResolutionRunSamples.OutcomeArgs): Unit = {
    val w = write(fresh(name), outcome = edit)
    val decoded = ResolutionFixtures.ok(ResolutionRunOutcome.readBytes(w.outcomeBytes))
    // The reader's result is exactly the shared rule's, with no condition of its own.
    assertResult(Some(expected))(ResolutionOutcomeRule.check(decoded, Rid, Snapshot))
    val r = refusal(openSynthetic(w.runDir))
    assertResult(RefusalCode.OutcomeNotSucceeded.wire)(r.code.wire)
    assertResult(Some(expected))(r.outcomeRule)
  }

  test("(g) OUTCOME_NOT_SUCCEEDED: an outcome naming another run, or another snapshot") {
    ruleRefusal("outcome-other-run", ResolutionOutcomeRefusal.WrongRun)(_.copy(runId = OtherRid))
    ruleRefusal("outcome-other-snapshot", ResolutionOutcomeRefusal.WrongSnapshot)(
      _.copy(snapshot = "another-snapshot")
    )
  }

  test("(g) OUTCOME_NOT_SUCCEEDED: FAILED X-10, REVOKED, and REVOCATION_FAILED outcomes") {
    ruleRefusal("outcome-x10", ResolutionOutcomeRefusal.NotSucceeded)(_ =>
      ResolutionRunSamples.failedX10Args.copy(policySha256 =
        SyntheticResolutionAcceptance.StandInSha256
      )
    )
    ruleRefusal("outcome-revoked", ResolutionOutcomeRefusal.NotSucceeded)(_ =>
      ResolutionRunSamples.boundRevokedArgs.copy(policySha256 =
        SyntheticResolutionAcceptance.StandInSha256
      )
    )
    ruleRefusal("outcome-revocation-failed", ResolutionOutcomeRefusal.NotSucceeded)(
      _.copy(
        outcome = ResolutionOutcomeKind.Failed,
        exitCode = 3L,
        detail = "the in-run check refused after the commit and the withdrawal failed",
        failureReason = Some("RESOLUTION_CHECK_REFUSED"),
        innerReason = Some("WRONG_HASH"),
        resolutionRunCompletion = ResolutionCompletionState.RevocationFailed,
        resolutionPublished = true
      )
    )
  }

  private def codecRefuses(bytes: Array[Byte], rule: String): Unit =
    ResolutionRunOutcome.readBytes(bytes) match {
      case Left(errors) => assert(errors.exists(_.message.startsWith(rule + ":")), errors)
      case Right(_)     => fail("the outcome codec decodes bytes that break " + rule)
    }

  private val notStaged: ResolutionRunSamples.OutcomeArgs => ResolutionRunSamples.OutcomeArgs =
    _.copy(
      outcome = ResolutionOutcomeKind.Failed,
      exitCode = 3L,
      failureReason = Some("RUN_PROTOCOL_FAILED"),
      resolutionRunCompletion = ResolutionCompletionState.NotStaged,
      resolutionPublished = false,
      resolutionRunCompletionSha256 = None
    )

  test("(g) OUTCOME_NOT_READABLE: a NOT_STAGED outcome that says published (R9, BD-W9; D7)") {
    // Control: the same NOT_STAGED outcome, not published, decodes and the rule refuses it.
    ruleRefusal("outcome-not-staged-control", ResolutionOutcomeRefusal.NotSucceeded)(notStaged)
    val w = write(fresh("outcome-not-staged"), outcome = notStaged)
    val published =
      replaced(w.outcomeBytes, "\"resolutionPublished\":false", "\"resolutionPublished\":true")
    codecRefuses(published, "R9")
    Files.write(w.outcomePath, published)
    val r = refusal(openSynthetic(w.runDir))
    assertResult(RefusalCode.OutcomeNotReadable.wire, r)(r.code.wire)
    assertResult(None)(r.outcomeRule)
    assert(r.detail.contains("R9"), r)
  }

  test("(g) OUTCOME_NOT_READABLE: an outcome with a repeated jobs[].job (R10, BD-W11; D7)") {
    val other = ResolutionRunSamples.job().copy(job = "OtherResolutionJob")
    val twoJobs: ResolutionRunSamples.OutcomeArgs => ResolutionRunSamples.OutcomeArgs =
      _.copy(jobs = Vector(ResolutionRunSamples.job(), other))
    // Control: two distinct job names decode, and the succeeded run is read.
    val control = write(fresh("outcome-jobs-distinct"), outcome = twoJobs)
    accepted(openSynthetic(control.runDir))
    val w = write(fresh("outcome-jobs-same-name"), outcome = twoJobs)
    val same =
      replaced(
        w.outcomeBytes,
        "\"job\":\"OtherResolutionJob\"",
        "\"job\":\"ResearcherResolutionJob\""
      )
    codecRefuses(same, "R10")
    Files.write(w.outcomePath, same)
    val r = refusal(openSynthetic(w.runDir))
    assertResult(RefusalCode.OutcomeNotReadable.wire, r)(r.code.wire)
    assertResult(None)(r.outcomeRule)
    assert(r.detail.contains("R10"), r)
  }

  test(
    "(g) a repeated jobs[].job is OUTCOME_NOT_READABLE, never OUTCOME_NOT_SUCCEEDED, on an outcome " +
      "the rule would refuse (policy section 7.6 Q-3, human order 453 section 1; core R10)"
  ) {
    val other = ResolutionRunSamples.job().copy(job = "OtherResolutionJob")
    val notSucceeded: ResolutionRunSamples.OutcomeArgs => ResolutionRunSamples.OutcomeArgs =
      a => notStaged(a).copy(jobs = Vector(ResolutionRunSamples.job(), other))
    // Control: with two distinct job names the outcome decodes and the rule refuses it, so the
    // reader's answer would be OUTCOME_NOT_SUCCEEDED if it judged the outcome by its states.
    ruleRefusal("q3-not-succeeded-control", ResolutionOutcomeRefusal.NotSucceeded)(notSucceeded)
    val w = write(fresh("q3-not-succeeded-same-name"), outcome = notSucceeded)
    val same =
      replaced(
        w.outcomeBytes,
        "\"job\":\"OtherResolutionJob\"",
        "\"job\":\"ResearcherResolutionJob\""
      )
    codecRefuses(same, "R10")
    Files.write(w.outcomePath, same)
    val r = refusal(openSynthetic(w.runDir))
    assertResult(RefusalCode.OutcomeNotReadable.wire, r)(r.code.wire)
    assertResult(None)(r.outcomeRule)
    assert(r.detail.contains("R10"), r)
  }

  test("(g) the outcome's resolutionRunCompletionSha256 is recorded only, never compared (BD-1)") {
    val w = write(
      fresh("outcome-other-sha"),
      outcome = _.copy(resolutionRunCompletionSha256 = Some(IdHash.textHash("other bytes")))
    )
    accepted(openSynthetic(w.runDir))
  }

  // ---------------------------------------------------------------------------------------------
  // (b): the accepted set.

  test(
    "(b) POLICY_NOT_ACCEPTED: open uses the production set, which holds only the accepted hash " +
      "(work order 5A-SE-ACC), never the stand-in's"
  ) {
    val w = write(fresh("production"))
    assertCode(RefusalCode.PolicyNotAccepted)(ResolutionReader.open(spark, w.runDir, Rid, Snapshot))
    accepted(openSynthetic(w.runDir))
  }

  test(
    "(b) POLICY_NOT_ACCEPTED: the pinned DRAFT fixture's hash and any other hash under the " +
      "test-only set"
  ) {
    val draft = write(fresh("draft-hash"), policySha256 = DraftSha256)
    assertCode(RefusalCode.PolicyNotAccepted)(openSynthetic(draft.runDir))
    assertCode(RefusalCode.PolicyNotAccepted)(
      ResolutionReader.open(spark, draft.runDir, Rid, Snapshot)
    )
    val other = write(fresh("other-hash"), policySha256 = IdHash.textHash("another policy"))
    assertCode(RefusalCode.PolicyNotAccepted)(openSynthetic(other.runDir))
  }

  // ---------------------------------------------------------------------------------------------
  // (c): the listed files.

  private def listedTotal(w: Written): Long = w.files.map(_._2.length.toLong).sum

  test("(c) RESOLUTION_LIMIT_EXCEEDED: the listed-bytes bound, exact and one byte more") {
    val w = write(fresh("listed-bound"))
    val total = listedTotal(w)
    accepted(openSynthetic(w.runDir, ReaderBounds.Production.copy(listedBytes = total)))
    assertCode(RefusalCode.ResolutionLimitExceeded)(
      openSynthetic(w.runDir, ReaderBounds.Production.copy(listedBytes = total - 1L))
    )
  }

  private def withListedBytes(path: String, bytes: Long)(as: Vector[RrcArtifact]) =
    as.map(a => a.copy(files = a.files.map(f => if (f.path == path) f.copy(bytes = bytes) else f)))

  test("(c) RESOLUTION_LIMIT_EXCEEDED at the real bound of 268,435,456 bytes, before any read") {
    assertResult(268435456L)(ResolutionReader.ListedBytesBound)
    // The counts file is listed with the length that makes the sum exactly the bound + 1, so the
    // run is refused before any read (read, it would be WRONG_SIZE).
    val others = defaultFiles.map(_._2.length.toLong).sum - countLine.length.toLong
    val small = write(
      fresh("listed-real-bound"),
      editArtifacts = withListedBytes(
        part(ResolutionArtifact.Counts),
        ResolutionReader.ListedBytesBound + 1L - others
      )
    )
    assertCode(RefusalCode.ResolutionLimitExceeded)(openSynthetic(small.runDir))
    val exact = write(
      fresh("listed-real-bound-exact"),
      editArtifacts = withListedBytes(
        part(ResolutionArtifact.Counts),
        ResolutionReader.ListedBytesBound - others
      )
    )
    assertCode(RefusalCode.WrongSize)(openSynthetic(exact.runDir))
    // A sum past Long.MaxValue is refused as exceeding the bound, never wrapped.
    val overflow = write(
      fresh("listed-overflow"),
      editArtifacts = as =>
        withListedBytes(part(ResolutionArtifact.Counts), Long.MaxValue)(
          withListedBytes(part(ResolutionArtifact.Researchers), Long.MaxValue)(as)
        )
    )
    assertCode(RefusalCode.ResolutionLimitExceeded)(openSynthetic(overflow.runDir))
  }

  test("(c) MISSING_FILE: a removed file, a link at the file, a link at or absence of a segment") {
    val removed = write(fresh("missing"))
    Files.delete(removed.path(part(ResolutionArtifact.Membership)))
    assertCode(RefusalCode.MissingFile)(openSynthetic(removed.runDir))
    val fileLink = write(fresh("file-link"))
    linkInPlace(fileLink.path(part(ResolutionArtifact.Membership)))
    assertCode(RefusalCode.MissingFile)(openSynthetic(fileLink.runDir))
    val segmentLink = write(fresh("segment-link"))
    linkInPlace(segmentLink.path(Output + "/membership"))
    assertCode(RefusalCode.MissingFile)(openSynthetic(segmentLink.runDir))
    val jobLink = write(fresh("job-link"))
    linkInPlace(jobLink.path(Job))
    assertCode(RefusalCode.MissingFile)(openSynthetic(jobLink.runDir))
    val segmentAbsent = write(fresh("segment-absent"))
    deleteTree(segmentAbsent.path(Output + "/membership"))
    assertCode(RefusalCode.MissingFile)(openSynthetic(segmentAbsent.runDir))
  }

  test("(c) FILE_NOT_REGULAR: a directory at a file, a regular file at a segment") {
    val dir = write(fresh("dir-at-file"))
    Files.delete(dir.path(part(ResolutionArtifact.Researchers)))
    Files.createDirectory(dir.path(part(ResolutionArtifact.Researchers)))
    assertCode(RefusalCode.FileNotRegular)(openSynthetic(dir.runDir))
    val file = write(fresh("file-at-segment"))
    deleteTree(file.path(Output + "/researchers"))
    Files.write(file.path(Output + "/researchers"), Array[Byte]('x'.toByte))
    assertCode(RefusalCode.FileNotRegular)(openSynthetic(file.runDir))
  }

  test("(c) WRONG_SIZE: one byte appended or removed; WRONG_HASH: one byte changed") {
    val longer = write(fresh("longer"))
    val p = longer.path(part(ResolutionArtifact.Counts))
    Files.write(p, bytesOf(p) ++ LF)
    assertCode(RefusalCode.WrongSize)(openSynthetic(longer.runDir))
    val shorter = write(fresh("shorter"))
    val q = shorter.path(part(ResolutionArtifact.Counts))
    Files.write(q, bytesOf(q).dropRight(1))
    assertCode(RefusalCode.WrongSize)(openSynthetic(shorter.runDir))
    val changed = write(fresh("changed"))
    sameLengthChange(changed.path(part(ResolutionArtifact.Counts)))
    assertCode(RefusalCode.WrongHash)(openSynthetic(changed.runDir))
  }

  test("(c) the first failing listed file in UnsignedUtf8 path order decides") {
    val a = part(ResolutionArtifact.Authorships, 0)
    val b = part(ResolutionArtifact.Authorships, 1)
    val first = write(fresh("order-hash-first"))
    sameLengthChange(first.path(a))
    Files.delete(first.path(b))
    assertCode(RefusalCode.WrongHash)(openSynthetic(first.runDir))
    val second = write(fresh("order-missing-first"))
    Files.delete(second.path(a))
    sameLengthChange(second.path(b))
    assertCode(RefusalCode.MissingFile)(openSynthetic(second.runDir))
    // Across artifacts: authorships/... sorts before review-items/...
    val across = write(fresh("order-across"))
    Files.delete(across.path(part(ResolutionArtifact.ReviewItems)))
    sameLengthChange(across.path(b))
    assertCode(RefusalCode.WrongHash)(openSynthetic(across.runDir))
  }

  // ---------------------------------------------------------------------------------------------
  // (d): LF counts.

  private def withRecords(a: ResolutionArtifact, records: Long)(as: Vector[RrcArtifact]) =
    as.map(x => if (x.artifact == a) x.copy(records = records) else x)

  test("(d) COMPLETION_MISMATCH: records one more or one fewer than the LF count") {
    val more =
      write(fresh("records-more"), editArtifacts = withRecords(ResolutionArtifact.Membership, 4L))
    assertCode(RefusalCode.CompletionMismatch)(openSynthetic(more.runDir))
    val fewer =
      write(fresh("records-fewer"), editArtifacts = withRecords(ResolutionArtifact.Membership, 2L))
    assertCode(RefusalCode.CompletionMismatch)(openSynthetic(fewer.runDir))
  }

  test("(d) COMPLETION_MISMATCH: bytes after the last LF, even when the LF count matches") {
    val unterminated = withFiles(_.map { case (p, b) =>
      if (p == part(ResolutionArtifact.Researchers)) p -> (b ++ Utf8.encode("{}")) else p -> b
    })
    val w = write(fresh("unterminated"), unterminated)
    assertCode(RefusalCode.CompletionMismatch)(openSynthetic(w.runDir))
  }

  // ---------------------------------------------------------------------------------------------
  // (e): unlisted entries in a directory that holds a listed file.

  test(
    "(e) UNLISTED_FILE: a regular file, a directory or another file's sidecar beside a listed file"
  ) {
    val file = write(fresh("unlisted-file"))
    Files.write(file.path(Output + "/authorships/part-r-99999"), Array.empty[Byte])
    assertCode(RefusalCode.UnlistedFile)(openSynthetic(file.runDir))
    val dir = write(fresh("unlisted-dir"))
    Files.createDirectory(dir.path(Output + "/membership/nested"))
    assertCode(RefusalCode.UnlistedFile)(openSynthetic(dir.runDir))
    val sidecar = write(fresh("unlisted-sidecar"))
    Files.write(sidecar.path(Output + "/counts/.part-r-99999.crc"), Array.empty[Byte])
    assertCode(RefusalCode.UnlistedFile)(openSynthetic(sidecar.runDir))
    val link = write(fresh("unlisted-link"))
    Files.createSymbolicLink(
      link.path(Output + "/counts/part-r-00001"),
      link.path(part(ResolutionArtifact.Counts))
    )
    assertCode(RefusalCode.UnlistedFile)(openSynthetic(link.runDir))
  }

  test("(e) only directories that hold a listed file are inspected (BD-3 current state)") {
    val w = write(fresh("bd3-state"), withFiles(_.filterNot(_._1.contains("/review-items/"))))
    // A listed file's sidecar is accepted (the control has one in authorships).
    // Outside the artifact directories, and in an artifact directory listed with files [].
    Files.createDirectories(w.path(Output + "/rejects"))
    Files.write(w.path(Output + "/rejects/part-r-00000"), Array[Byte]('x'.toByte))
    Files.createDirectories(w.path(Output + "/review-items"))
    Files.write(w.path(Output + "/review-items/part-r-00000"), Array[Byte]('x'.toByte))
    Files.delete(w.path(Output + "/_SUCCESS"))
    Files.write(w.path("extra-at-run-root"), Array[Byte]('x'.toByte))
    accepted(openSynthetic(w.runDir))
  }

  private val authorshipsDir: String = Output + "/authorships"
  private val membershipDir: String = Output + "/membership"
  private val countsDir: String = Output + "/counts"
  private val sidecar0: String = ".part-r-00000.crc"

  test(
    "(e) D8: a sidecar name holding a directory or a link is UNLISTED_ENTRY; a regular one reads"
  ) {
    val dir = write(fresh("sidecar-dir"))
    deleteTree(dir.path(authorshipsDir + "/" + sidecar0))
    Files.createDirectory(dir.path(authorshipsDir + "/" + sidecar0))
    assertCode(RefusalCode.UnlistedEntry)(openSynthetic(dir.runDir))
    val link = write(fresh("sidecar-link"))
    linkOutside(link, authorshipsDir + "/" + sidecar0)
    assertCode(RefusalCode.UnlistedEntry)(openSynthetic(link.runDir))
    val dangling = write(fresh("sidecar-dangling"))
    Files.delete(dangling.path(authorshipsDir + "/" + sidecar0))
    Files.createSymbolicLink(
      dangling.path(authorshipsDir + "/" + sidecar0),
      dangling.path("nothing-here")
    )
    assertCode(RefusalCode.UnlistedEntry)(openSynthetic(dangling.runDir))
    // Control: a regular sidecar in another directory that holds a listed file is accepted.
    val regular = write(fresh("sidecar-regular"))
    Files.write(regular.path(membershipDir + "/" + sidecar0), Array[Byte](1, 2))
    accepted(openSynthetic(regular.runDir))
  }

  test("(e) the least violation path decides, with the count; no unbounded name list is kept") {
    // UNLISTED_ENTRY at authorships/.part-r-00000.crc is less than UNLISTED_FILE at counts/....
    val entry = write(fresh("violation-entry-first"))
    linkOutside(entry, authorshipsDir + "/" + sidecar0)
    Files.write(entry.path(countsDir + "/part-r-99999"), Array.empty[Byte])
    val e = refusal(openSynthetic(entry.runDir))
    assertResult(RefusalCode.UnlistedEntry.wire, e)(e.code.wire)
    assert(e.detail.startsWith(authorshipsDir + "/" + sidecar0 + ":"), e)
    assert(e.detail.contains("(2 violation(s))"), e)
    // The other way round: UNLISTED_FILE at authorships/-x is less than UNLISTED_ENTRY at counts/.
    val file = write(fresh("violation-file-first"))
    Files.write(file.path(authorshipsDir + "/-x"), Array.empty[Byte])
    Files.createDirectory(file.path(countsDir + "/" + sidecar0))
    val f = refusal(openSynthetic(file.runDir))
    assertResult(RefusalCode.UnlistedFile.wire, f)(f.code.wire)
    assert(f.detail.startsWith(authorshipsDir + "/-x:"), f)
    // Many unlisted names: one path and the count, never the list.
    val many = write(fresh("violation-many"))
    (0 until 2000).foreach(i =>
      Files.write(many.path(membershipDir + "/u-%05d".format(i)), Array.empty[Byte])
    )
    val m = refusal(openSynthetic(many.runDir))
    assertResult(RefusalCode.UnlistedFile.wire, m)(m.code.wire)
    assert(m.detail.startsWith(membershipDir + "/u-00000:"), m)
    assert(m.detail.contains("(2000 violation(s))"), m)
    assert(!m.detail.contains("u-00001"), m)
  }

  private val injected = new java.io.IOException("injected failing read")

  /** The production reads of (e), with each directory's entries reordered by `order` and the type
    * read of the entries in `failAt` (directory path, name) throwing.
    */
  private def injectedReads(
      order: Vector[String] => Vector[String],
      failAt: Set[(String, String)] = Set.empty,
      enumerationFailsAt: Set[String] = Set.empty
  ): ResolutionReader.UnlistedReads =
    ResolutionReader.UnlistedReads(
      (handle, dirPath) => {
        val names =
          order(ResolutionReader.UnlistedReads.Production.enumerate(handle, dirPath).toVector)
        if (enumerationFailsAt.contains(dirPath))
          names.iterator.take(1) ++ Iterator.continually[String](throw injected).take(1)
        else names.iterator
      },
      (handle, dirPath, name) =>
        if (failAt.contains((dirPath, name))) throw injected
        else ResolutionReader.UnlistedReads.Production.entryType(handle, dirPath, name)
    )

  private val orders: Vector[(String, Vector[String] => Vector[String])] = Vector(
    "as the stream gives them" -> identity,
    "sorted" -> (_.sorted),
    "reversed" -> (_.sorted.reverse),
    "rotated" -> (v => if (v.isEmpty) v else v.sorted.tail :+ v.sorted.head)
  )

  test("(e) READ_FAILED at the lesser of two failed sidecar reads, beside a lesser unlisted file") {
    // JOBS.md (e) required regression (W-S1, record 366 finding 5): two sidecar type reads that
    // throw, in two directories that hold listed files, and an unlisted file whose path is less
    // than both; READ_FAILED names the lesser failed path, whatever order the streams give.
    val w = write(fresh("failed-reads"))
    Files.write(w.path(membershipDir + "/" + sidecar0), Array[Byte](1))
    Files.write(w.path(authorshipsDir + "/-unlisted"), Array.empty[Byte])
    val tasks = ResolutionReader.listedTasks(w.completion)
    val runDir = w.runDir.toAbsolutePath
    assert(UnsignedUtf8.compare(authorshipsDir + "/-unlisted", authorshipsDir + "/" + sidecar0) < 0)
    // Control without injection: the unlisted file decides.
    assertResult(RefusalCode.UnlistedFile.wire)(
      ResolutionReader.unlistedCheck(runDir, tasks).left.get.code.wire
    )
    val failAt = Set(authorshipsDir -> sidecar0, membershipDir -> sidecar0)
    orders.foreach { case (name, order) =>
      val r = ResolutionReader.unlistedCheckWith(runDir, tasks, injectedReads(order, failAt))
      withClue(name + ": " + r) {
        assertResult(RefusalCode.ReadFailed.wire)(r.left.get.code.wire)
        assert(r.left.get.detail.startsWith(authorshipsDir + "/" + sidecar0 + ":"))
        assert(r.left.get.detail.contains("(2 failed read(s), 1 violation(s))"))
      }
    }
    // Only the membership read fails: still READ_FAILED, at that path, over the lesser violation.
    orders.foreach { case (name, order) =>
      val r = ResolutionReader.unlistedCheckWith(
        runDir,
        tasks,
        injectedReads(order, Set(membershipDir -> sidecar0))
      )
      withClue(name + ": " + r) {
        assertResult(RefusalCode.ReadFailed.wire)(r.left.get.code.wire)
        assert(r.left.get.detail.startsWith(membershipDir + "/" + sidecar0 + ":"))
      }
    }
  }

  test("(e) an enumeration that throws is READ_FAILED at its directory and does not stop (e)") {
    val w = write(fresh("failed-enumeration"))
    Files.write(w.path(authorshipsDir + "/" + sidecar0 + "x"), Array.empty[Byte])
    val tasks = ResolutionReader.listedTasks(w.completion)
    val runDir = w.runDir.toAbsolutePath
    orders.foreach { case (name, order) =>
      // counts fails; the failing directory decides over the lesser unlisted file in authorships.
      val one = ResolutionReader.unlistedCheckWith(
        runDir,
        tasks,
        injectedReads(order, enumerationFailsAt = Set(countsDir))
      )
      // A failed sidecar read in authorships and failed enumerations in counts and membership:
      // the sidecar's path is the least of the three failed-read paths.
      val two = ResolutionReader.unlistedCheckWith(
        runDir,
        tasks,
        injectedReads(
          order,
          failAt = Set(authorshipsDir -> sidecar0),
          enumerationFailsAt = Set(countsDir, membershipDir)
        )
      )
      withClue(name + ": " + one + " / " + two) {
        assertResult(RefusalCode.ReadFailed.wire)(one.left.get.code.wire)
        assert(one.left.get.detail.startsWith(countsDir + ":"))
        assert(one.left.get.detail.contains("1 violation(s)"))
        assertResult(RefusalCode.ReadFailed.wire)(two.left.get.code.wire)
        assert(two.left.get.detail.startsWith(authorshipsDir + "/" + sidecar0 + ":"))
        assert(two.left.get.detail.contains("(3 failed read(s)"))
      }
    }
  }

  // ---------------------------------------------------------------------------------------------
  // (f): every line decodes under its artifact's codec.

  private def withLine(path: String, bytes: Array[Byte]) =
    withFiles(_.map { case (p, b) => if (p == path) p -> bytes else p -> b })

  test("(f) RECORD_DECODE_FAILED: a non-canonical line, malformed UTF-8, an empty line") {
    val spaced = replaced(researcherLine, "{\"schemaVersion\"", "{ \"schemaVersion\"")
    val w = write(fresh("non-canonical"), withLine(part(ResolutionArtifact.Researchers), spaced))
    assertCode(RefusalCode.RecordDecodeFailed)(openSynthetic(w.runDir))
    val bad = insertedAfter(researcherLine, "\"displayName\":\"", Array[Byte](0xff.toByte))
    val m = write(fresh("line-utf8"), withLine(part(ResolutionArtifact.Researchers), bad))
    assertCode(RefusalCode.RecordDecodeFailed)(openSynthetic(m.runDir))
    val empty = write(
      fresh("empty-line"),
      withLine(part(ResolutionArtifact.Researchers), researcherLine ++ LF)
    )
    assertCode(RefusalCode.RecordDecodeFailed)(openSynthetic(empty.runDir))
  }

  test("(f) RECORD_DECODE_FAILED: an ID in a field of another declared type, or a wrong contract") {
    val scr1 = "scr1:25b9e3678f9c8f0f19cc591772822393"
    val md2 = "md2:0065a767fad5e4d53297d3adfab3129d"
    val asResearcher =
      replaced(authorshipMapped, "\"researcherId\":\"" + scr1, "\"researcherId\":\"" + md2)
    val a = write(
      fresh("typed-researcher"),
      withLine(part(ResolutionArtifact.Authorships, 0), asResearcher)
    )
    assertCode(RefusalCode.RecordDecodeFailed)(openSynthetic(a.runDir))
    val asMention = replaced(
      membershipMapped,
      "\"mentionId\":\"mnt1:4e664b8f8029e18266e154a51436c727\"",
      "\"mentionId\":\"rqi1:7a733ad7c5584ad6307b996fd2e51e6e\""
    )
    val b = write(fresh("typed-mention"), withLine(part(ResolutionArtifact.Membership), asMention))
    assertCode(RefusalCode.RecordDecodeFailed)(openSynthetic(b.runDir))
    val wrongContract =
      write(fresh("wrong-contract"), withLine(part(ResolutionArtifact.Counts), researcherLine))
    assertCode(RefusalCode.RecordDecodeFailed)(openSynthetic(wrongContract.runDir))
  }

  test("(f) the line bound: the longest line is read at exactly the bound, one byte less refuses") {
    val w = write(fresh("line-bound"))
    val longest = w.files
      .flatMap(f => new String(f._2, "UTF-8").split("\n").map(s => Utf8.encode(s).length))
      .max
    assertResult(countLine.length - 1)(longest)
    accepted(openSynthetic(w.runDir, ReaderBounds.Production.copy(maxLineBytes = longest)))
    assertCode(RefusalCode.RecordDecodeFailed)(
      openSynthetic(w.runDir, ReaderBounds.Production.copy(maxLineBytes = longest - 1))
    )
    assertResult(8388608)(ResolutionReader.MaxLineBytes)
  }

  test("(f) a derived decision of another subject kind decodes: the reader adds no kind rule") {
    val other = line(MatchDecisionV2, "match-decision-v2-mention-mention")
    val w = write(fresh("kind"), withLine(part(ResolutionArtifact.DerivedDecisions), other))
    val v = accepted(openSynthetic(w.runDir))
    assertResult(1L)(
      v.derivedDecisions.filter(_.subjectKind != DecisionSubjectKind.MentionResearcher).count()
    )
  }

  // ---------------------------------------------------------------------------------------------
  // The order of the checks: each refusal below holds with a later check failing too.

  test("order: (a) before (g), (g) before (b), (b) before (c)") {
    val ag = write(fresh("order-a-g"), completionRunId = OtherRid)
    Files.delete(ag.outcomePath)
    assertCode(RefusalCode.WrongRunId)(openSynthetic(ag.runDir))
    val gb = write(
      fresh("order-g-b"),
      policySha256 = DraftSha256,
      outcome = _ => ResolutionRunSamples.failedX10Args.copy(policySha256 = DraftSha256)
    )
    assertCode(RefusalCode.OutcomeNotSucceeded)(openSynthetic(gb.runDir))
    val bc = write(fresh("order-b-c"), policySha256 = DraftSha256)
    Files.delete(bc.path(part(ResolutionArtifact.Counts)))
    assertCode(RefusalCode.PolicyNotAccepted)(openSynthetic(bc.runDir))
  }

  test(
    "order: the listed-bytes bound before any file read; (c) before (d), (d) before (e), (e) before (f)"
  ) {
    val limit = write(fresh("order-limit"))
    Files.delete(limit.path(part(ResolutionArtifact.Counts)))
    assertCode(RefusalCode.ResolutionLimitExceeded)(
      openSynthetic(limit.runDir, ReaderBounds.Production.copy(listedBytes = 1L))
    )
    val cd =
      write(fresh("order-c-d"), editArtifacts = withRecords(ResolutionArtifact.Membership, 4L))
    sameLengthChange(cd.path(part(ResolutionArtifact.Counts)))
    assertCode(RefusalCode.WrongHash)(openSynthetic(cd.runDir))
    val de =
      write(fresh("order-d-e"), editArtifacts = withRecords(ResolutionArtifact.Membership, 4L))
    Files.write(de.path(Output + "/membership/part-r-99999"), Array.empty[Byte])
    assertCode(RefusalCode.CompletionMismatch)(openSynthetic(de.runDir))
    val spaced = replaced(researcherLine, "{\"schemaVersion\"", "{ \"schemaVersion\"")
    val ef = write(fresh("order-e-f"), withLine(part(ResolutionArtifact.Researchers), spaced))
    Files.write(ef.path(Output + "/researchers/part-r-99999"), Array.empty[Byte])
    assertCode(RefusalCode.UnlistedFile)(openSynthetic(ef.runDir))
  }

  // ---------------------------------------------------------------------------------------------
  // After validation: a re-read of a changed file fails the job, never yields its rows.

  test(
    "a listed file changed after validation fails the recomputing job (ListedFileChangedException)"
  ) {
    val w = write(fresh("re-read"))
    val v = accepted(openSynthetic(w.runDir))
    assertResult(1L)(v.counts.count())
    v.unpersist()
    sameLengthChange(w.path(part(ResolutionArtifact.Counts)))
    val e = intercept[SparkException](v.counts.count())
    def chain(t: Throwable): Vector[Throwable] =
      if (t == null) Vector.empty else t +: chain(t.getCause)
    assert(
      chain(e).exists(_.isInstanceOf[ResolutionReader.ListedFileChangedException]) ||
        e.getMessage.contains("listed file changed after validation"),
      e.toString
    )
  }

  test("a re-read that fails for another cause names that cause, not a change (349 finding 4)") {
    val w = write(fresh("re-read-run-dir"))
    val v = accepted(openSynthetic(w.runDir))
    v.unpersist()
    val moved = w.runDir.resolveSibling("moved-away")
    Files.move(w.runDir, moved)
    try {
      val e = intercept[SparkException](v.researchers.count())
      def chain(t: Throwable): Vector[Throwable] =
        if (t == null) Vector.empty else t +: chain(t.getCause)
      val typed = chain(e).collectFirst { case r: ResolutionReader.ListedFileRereadException => r }
      typed match {
        case Some(r) =>
          assert(!r.isInstanceOf[ResolutionReader.ListedFileChangedException], r)
          assertResult(RefusalCode.RunDirectoryNotOpened.wire)(r.code.wire)
        case None =>
          assert(e.getMessage.contains("listed file not re-read as validated"), e.toString)
          assert(e.getMessage.contains(RefusalCode.RunDirectoryNotOpened.wire), e.toString)
          assert(!e.getMessage.contains("changed after validation"), e.toString)
      }
    } finally Files.move(moved, w.runDir)
    // The exception a re-read result gives, for each code a re-read can give.
    def result(code: RefusalCode) =
      ResolutionReader.FileResult("p", "AUTHORSHIPS", Some(code), "why", -1L, "", 0L, false)
    Vector(RefusalCode.WrongSize, RefusalCode.WrongHash).foreach(c =>
      assert(
        ResolutionReader
          .rereadFailure(result(c))
          .isInstanceOf[
            ResolutionReader.ListedFileChangedException
          ]
      )
    )
    Vector(
      RefusalCode.RunDirectoryNotOpened,
      RefusalCode.FileNameEncodingUnsupported,
      RefusalCode.MissingFile,
      RefusalCode.FileNotRegular,
      RefusalCode.ReadFailed
    ).foreach { c =>
      val x = ResolutionReader.rereadFailure(result(c))
      assert(!x.isInstanceOf[ResolutionReader.ListedFileChangedException], c)
      assert(x.getMessage.contains(c.wire), x)
    }
  }

  test("record 353: every record survives a shuffle and a disk-only persist (Java serialization)") {
    val sc = spark.sparkContext
    assert(
      sc.getConf
        .get("spark.serializer", "org.apache.spark.serializer.JavaSerializer")
        .endsWith("JavaSerializer")
    )
    val w = write(fresh("shuffle"))
    val v = accepted(openSynthetic(w.runDir))
    def survives[T: scala.reflect.ClassTag](
        name: String,
        rdd: org.apache.spark.rdd.RDD[T]
    ): Unit = {
      val direct = rdd.collect().toVector
      val shuffled = rdd.repartition(3).collect().toVector
      val disk = rdd.persist(org.apache.spark.storage.StorageLevel.DISK_ONLY)
      val fromDisk =
        try disk.collect().toVector
        finally disk.unpersist(blocking = true)
      assert(direct.nonEmpty, name)
      assertResult(direct.toSet, name)(shuffled.toSet)
      assertResult(direct.size, name)(shuffled.size)
      assertResult(direct, name)(fromDisk)
    }
    survives("authorships", v.authorships)
    survives("counts", v.counts)
    survives("derivedDecisions", v.derivedDecisions)
    survives("membership", v.membership)
    survives("researchers", v.researchers)
    survives("reviewItems", v.reviewItems)
    // The single read's own elements (file results and lines), as a spilled block holds them.
    val tasks = ResolutionReader.listedTasks(w.completion)
    val elements = ResolutionReader.readFiles(
      sc,
      w.runDir.toAbsolutePath.toString,
      tasks,
      ResolutionReader.MaxLineBytes
    )
    survives("elements", elements)
    // A key that holds a WireEnum value groups across the shuffle as before it.
    val byKind = v.derivedDecisions.map(d => d.subjectKind -> 1L).reduceByKey(_ + _).collect()
    assertResult(Vector(DecisionSubjectKind.MentionResearcher -> 1L))(byKind.toVector)
    assert(byKind.head._1 eq DecisionSubjectKind.MentionResearcher)
  }

  test("a refused run leaves no persisted RDD behind (record 349 NIT 6)") {
    val sc = spark.sparkContext
    val before = sc.getPersistentRDDs.keySet
    val unlisted = write(fresh("unpersist-unlisted"))
    Files.write(unlisted.path(countsDir + "/part-r-99999"), Array.empty[Byte])
    assertCode(RefusalCode.UnlistedFile)(openSynthetic(unlisted.runDir))
    val spaced = replaced(researcherLine, "{\"schemaVersion\"", "{ \"schemaVersion\"")
    val decode =
      write(fresh("unpersist-decode"), withLine(part(ResolutionArtifact.Researchers), spaced))
    assertCode(RefusalCode.RecordDecodeFailed)(openSynthetic(decode.runDir))
    val missing = write(fresh("unpersist-missing"))
    Files.delete(missing.path(part(ResolutionArtifact.Counts)))
    assertCode(RefusalCode.MissingFile)(openSynthetic(missing.runDir))
    assertResult(Set.empty[Int])(sc.getPersistentRDDs.keySet -- before)
    // Control: an accepted run keeps its cached read until unpersist.
    val v = accepted(openSynthetic(write(fresh("unpersist-control")).runDir))
    assertResult(1)((sc.getPersistentRDDs.keySet -- before).size)
    v.unpersist()
    assertResult(Set.empty[Int])(sc.getPersistentRDDs.keySet -- before)
  }

  test("read-failure codes (W-S1; record 349 finding 5): (a), (g) and a listed file's read") {
    import ResolutionNio.{FileFailure, First}
    val boom = new java.io.IOException("injected")
    val (a, g, c) = (
      ResolutionReader.completionReadCode _,
      ResolutionReader.outcomeReadCode _,
      ResolutionReader.listedReadCode _
    )
    // failure -> (a), (c); (g) is OUTCOME_NOT_READABLE for every one.
    val table: Vector[(FileFailure, RefusalCode, Option[RefusalCode])] = Vector(
      (
        FileFailure.FirstRead(First.Missing),
        RefusalCode.NotPublished,
        Some(RefusalCode.MissingFile)
      ),
      (
        FileFailure.FirstRead(First.Link),
        RefusalCode.CompletionNotRegular,
        Some(RefusalCode.MissingFile)
      ),
      (
        FileFailure.FirstRead(First.Directory),
        RefusalCode.CompletionNotRegular,
        Some(RefusalCode.FileNotRegular)
      ),
      (
        FileFailure.FirstRead(First.Other("a FIFO")),
        RefusalCode.CompletionNotRegular,
        Some(RefusalCode.FileNotRegular)
      ),
      (
        FileFailure.FirstRead(First.Failed(boom)),
        RefusalCode.ReadFailed,
        Some(RefusalCode.ReadFailed)
      ),
      (FileFailure.Open(boom), RefusalCode.CompletionNotRegular, Some(RefusalCode.FileNotRegular)),
      (
        FileFailure.SecondRead("NoSuchFileException"),
        RefusalCode.CompletionNotRegular,
        Some(RefusalCode.FileNotRegular)
      ),
      (
        FileFailure.SecondRead("IOException"),
        RefusalCode.CompletionNotRegular,
        Some(RefusalCode.FileNotRegular)
      ),
      (FileFailure.Channel(boom), RefusalCode.ReadFailed, Some(RefusalCode.ReadFailed)),
      // A listed file's read never stops at a bound: past its listed bytes it is WRONG_SIZE.
      (FileFailure.PassedBound(1L), RefusalCode.CompletionTooLarge, None)
    )
    table.foreach { case (f, inA, inC) =>
      assertResult(inA.wire, f)(a(f).wire)
      assertResult(RefusalCode.OutcomeNotReadable.wire, f)(g(f).wire)
      inC.foreach(code => assertResult(code.wire, f)(c(f).wire))
    }
    // A second attribute read that throws, NoSuchFileException included (which `first` reports as
    // Missing), is SecondRead, on a real regular file after a real first read and open.
    val w = write(fresh("second-read"))
    ResolutionNio.openRunDirectory(w.runDir.toAbsolutePath) match {
      case Left(why)     => fail(why)
      case Right(handle) =>
        try
          Vector[First](First.Missing, First.Failed(boom)).foreach { second =>
            var bodyRan = false
            val r = ResolutionNio.withRegularReads(
              handle,
              ResolutionReader.CompletionName,
              (_, _) => second
            ) { _ =>
              bodyRan = true
              Right(())
            }
            assert(!bodyRan, second)
            r match {
              case Left(f @ FileFailure.SecondRead(_)) =>
                assertResult(RefusalCode.CompletionNotRegular.wire)(a(f).wire)
                assertResult(RefusalCode.FileNotRegular.wire)(c(f).wire)
                assertResult(RefusalCode.OutcomeNotReadable.wire)(g(f).wire)
              case other => fail(second + ": " + other)
            }
          }
        finally ResolutionNio.closeQuietly(handle)
    }
  }

  test("every reader code is distinct and named as in JOBS.md openResolution where both apply") {
    val wires = RefusalCode.values.map(_.wire)
    assertResult(wires.distinct)(wires)
    Vector(
      "RUN_DIRECTORY_NOT_OPENED",
      "NOT_PUBLISHED",
      "COMPLETION_NOT_REGULAR",
      "COMPLETION_TOO_LARGE",
      "MALFORMED_RUN_COMPLETION",
      "WRONG_RUN_ID",
      "WRONG_SNAPSHOT",
      "OUTCOME_NOT_READABLE",
      "OUTCOME_NOT_SUCCEEDED",
      "POLICY_NOT_ACCEPTED",
      "RESOLUTION_LIMIT_EXCEEDED",
      "MISSING_FILE",
      "FILE_NOT_REGULAR",
      "WRONG_SIZE",
      "WRONG_HASH",
      "COMPLETION_MISMATCH",
      "UNLISTED_FILE",
      "UNLISTED_ENTRY",
      "RECORD_DECODE_FAILED",
      "READ_FAILED",
      "FILE_NAME_ENCODING_UNSUPPORTED"
    ).foreach(c => assert(wires.contains(c), c))
  }
}
