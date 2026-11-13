package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  DcJob,
  DcListedFile,
  DecisionRunCompletion,
  DecisionScoring,
  DecisionSubjectKind,
  MatchCandidateId,
  MatchDecisionV2,
  MatchOutcome,
  MatchPath,
  MentionId,
  Provenance,
  ResolutionWire,
  RunId,
  SourceRef,
  SourceType,
  StrictUtf8,
  WireJson,
  WireValue,
  WorkId
}

import DecisionRunFixture.*

// The README-layout export of a committed J10 decision run (JOBS.md, "The README layout export of a
// J10 run"; work orders 5A-HE-RB11, record 773, and 5A-HE-RB11-2, record 786). SYNTHETIC decision
// runs written by DecisionRunFixture with the core codecs: success (layout, byte-identical parts,
// manifest, the reader, determinism, the source left unchanged) and one test or more for each
// REFUSED and FAILED code of the step table, except two branches no test reaches: REFUSED
// PRECONDITION_FAILED, which only an unexpected exception before staging gives (no input or seam
// raises one), and the "two listed files share one file name" branch of UNSUPPORTED_SOURCE_PATH,
// which cannot be reached because Dc lists no path twice and every accepted path has one prefix.
// The failures after staging begin are reached through the DecisionExportSeams test seams.
class DecisionExportSpec extends AnyFunSuite {

  private val base: Path = RunnerArguments.targetRoot.resolve("decision-export-spec")
  private val Commit: String = "0123456789abcdef0123456789abcdef01234567"
  private val Thresholds: String = "synthetic-thresholds-v0"

  private def fresh(name: String): Path = {
    val dir = base.resolve(name)
    deleteTree(dir)
    Files.createDirectories(dir)
    dir
  }

  private def hex32(n: Long): String = f"$n%032x"

  /** One canonical decision line of the given kind, outcome and threshold label. */
  private def line(
      i: Int,
      kind: DecisionSubjectKind,
      outcome: MatchOutcome,
      thresholds: Option[String],
      run: RunId = DecisionRunId,
      policy: String = ScoringLabel
  ): Array[Byte] = {
    def id(n: Long): String =
      if (kind == DecisionSubjectKind.MentionMention) ok(MentionId.parse("mnt1:" + hex32(n))).value
      else ok(WorkId.parse("scw1:" + hex32(n))).value
    val provenance = ok(
      Provenance.create(
        DecisionJobNames.Decision,
        Vector(ok(SourceRef.create(SourceType.Dblp, DblpSnapshot, "synthetic/export-" + i))),
        None,
        run,
        Some(ScoringLabel),
        None,
        None,
        None
      )
    )
    val record = ok(
      MatchDecisionV2.pair(
        kind,
        id(2L * i + 0x200),
        id(2L * i + 0x201),
        outcome,
        MatchPath.Probabilistic,
        ok(MatchCandidateId.parse("mc1:" + hex32(0xe000L + i))),
        policy,
        DblpSnapshot,
        OpenAlexSnapshot,
        f"${0xf000L + i}%064x",
        Vector("synthetic-rule"),
        DecisionScoring.empty.copy(thresholdSetVersion = thresholds),
        provenance
      )
    )
    ResolutionWire.encodeLine(MatchDecisionV2, record)
  }

  private val MM = DecisionSubjectKind.MentionMention
  private val WW = DecisionSubjectKind.WorkWork

  /** Two parts: 2 and 3 lines, every outcome, both pair kinds, one null threshold label. */
  private def mixedParts: Vector[Array[Byte]] =
    Vector(
      partBytes(
        Vector(
          line(0, MM, MatchOutcome.Accepted, Some(Thresholds)),
          line(1, MM, MatchOutcome.Rejected, Some(Thresholds))
        )
      ),
      partBytes(
        Vector(
          line(2, WW, MatchOutcome.Conflict, None),
          line(3, MM, MatchOutcome.Unresolved, Some(Thresholds)),
          line(4, WW, MatchOutcome.Accepted, Some(Thresholds))
        )
      )
    )

  private def runOf(dir: Path, parts: Vector[Array[Byte]] = mixedParts): Written =
    write(dir.resolve("runs/snapshot=" + Snapshot + "/run=" + DecisionRunId.value), parts)

  private def params(w: Written, root: Path, run: RunId = DecisionRunId): DecisionExportParams =
    DecisionExportParams(w.runDir, run, w.snapshot, root, Commit)

  private def exportRun(w: Written, root: Path): DecisionExportResult =
    DecisionExport.run(params(w, root))

  private def target(root: Path): Path =
    DecisionExport.exportDirOf(root, ScoringLabel, DecisionRunId)

  private def listing(dir: Path): Vector[String] = {
    val s = Files.walk(dir)
    try
      scala.jdk.CollectionConverters
        .IteratorHasAsScala(s.iterator())
        .asScala
        .map(p => dir.relativize(p).toString)
        .toVector
        .sorted
    finally s.close()
  }

  /** Every regular file below `dir`, with its SHA-256. */
  private def state(dir: Path): Vector[(String, String)] =
    listing(dir).map(r => r -> dir.resolve(r)).collect {
      case (r, p) if Files.isRegularFile(p) => r -> sha256(Files.readAllBytes(p))
    }

  private def refusedWith(r: DecisionExportResult, code: String): Unit = {
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(code), r.detail)(r.refusalCode)
    assertResult(2)(r.exitCode)
  }

  private def manifestTree(dir: Path): Map[String, WireValue] =
    StrictUtf8
      .decode(Files.readAllBytes(dir.resolve(DecisionExport.ManifestName)))
      .flatMap(WireJson.parse)
      .toOption
      .collect { case WireValue.WObject(fields) => fields.toMap }
      .getOrElse(fail("the manifest is not a JSON object"))

  test("success: the README layout, byte-identical parts, the manifest and the reader") {
    val dir = fresh("success")
    val w = runOf(dir)
    val before = state(w.runDir)
    val root = dir.resolve("export")
    val r = exportRun(w, root)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(0)(r.exitCode)
    val out = target(root)
    assertResult(Some(out))(r.exportDir)
    assert(
      out.toString.endsWith(
        "/export/match-decisions/policy=" + ScoringLabel + "/run_id=" + DecisionRunId.value
      )
    )
    // Exactly the manifest and the two parts; no staging directory is left beside the target.
    assertResult(Vector("", DecisionExport.ManifestName, "part-r-00000", "part-r-00001"))(
      listing(out)
    )
    assertResult(Vector("run_id=" + DecisionRunId.value))(
      listing(out.getParent).filterNot(_.contains("/")).filter(_.nonEmpty)
    )
    // Each part is byte-identical to the listed source file and has Dc's SHA-256 and byte count.
    w.completion.files.zip(Vector("part-r-00000", "part-r-00001")).foreach { case (listed, name) =>
      val exported = Files.readAllBytes(out.resolve(name))
      assert(java.util.Arrays.equals(exported, Files.readAllBytes(w.at(listed.path))))
      assertResult(listed.sha256)(sha256(exported))
      assertResult(listed.bytes)(exported.length.toLong)
    }
    // The counts by outcome and kind, and the threshold labels.
    val t = r.tally.getOrElse(fail("no tally"))
    assertResult(5L)(t.records)
    assertResult(w.completion.records)(t.records)
    assertResult(
      Vector("ACCEPTED" -> 2L, "REJECTED" -> 1L, "UNRESOLVED" -> 1L, "CONFLICT" -> 1L)
    )(t.byOutcome)
    assertResult(
      Vector("MENTION_MENTION" -> 3L, "WORK_WORK" -> 2L, "MENTION_RESEARCHER" -> 0L)
    )(t.byKind)
    assertResult(Vector(None -> 1L, Some(Thresholds) -> 4L))(t.thresholdSetVersions)
    assertResult(Vector(2L, 3L))(r.files.map(_.records))
    // The manifest names the source run and its Dc SHA-256.
    val m = manifestTree(out)
    assertResult(DecisionExport.ManifestMembers)(
      WireJson
        .parse(
          new String(
            Files.readAllBytes(out.resolve(DecisionExport.ManifestName)),
            StandardCharsets.UTF_8
          )
        )
        .toOption
        .collect { case WireValue.WObject(f) => f.map(_._1) }
        .getOrElse(Vector.empty)
    )
    val source = m("sourceRun") match {
      case WireValue.WObject(f) => f.toMap
      case _                    => fail("sourceRun")
    }
    assertResult(WireValue.WString(sha256(w.completionBytes)))(source("completionSha256"))
    assertResult(WireValue.WString(DecisionRunId.value))(source("runId"))
    assertResult(WireValue.WString(w.runDir.toString))(source("runDir"))
    assertResult(WireValue.WString(Evidence))(m("evidenceClass"))
    assertResult(WireValue.WString(ScoringLabel))(m("decisionPolicyVersion"))
    // The reader verifies the published directory.
    val opened = DecisionExport.openExport(out, DecisionRunId, ScoringLabel)
    assertResult(r.manifestSha256)(opened.map(_.manifestSha256).toOption)
    assertResult(Right(r.files))(opened.map(_.files))
    // The decision run is unchanged.
    assertResult(before)(state(w.runDir))
  }

  test("determinism: two exports of one run have identical manifests and parts") {
    val dir = fresh("determinism")
    val w = runOf(dir)
    val a = exportRun(w, dir.resolve("export-a"))
    val b = exportRun(w, dir.resolve("export-b"))
    assertResult(RunOutcome.Succeeded)(a.outcome)
    assertResult(RunOutcome.Succeeded)(b.outcome)
    assertResult(a.manifestSha256)(b.manifestSha256)
    assertResult(state(target(dir.resolve("export-a"))))(state(target(dir.resolve("export-b"))))
  }

  test("a run whose Dc lists no file exports the manifest alone") {
    val dir = fresh("empty")
    val w = runOf(dir, Vector.empty)
    val r = exportRun(w, dir.resolve("export"))
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(Vector("", DecisionExport.ManifestName))(listing(target(dir.resolve("export"))))
    assertResult(Some(0L))(r.tally.map(_.records))
  }

  test("refusal on a hash mismatch: a listed file changed after the commit; nothing is written") {
    val dir = fresh("hash")
    val w = runOf(dir)
    val p = w.at(w.paths(1))
    val bytes = Files.readAllBytes(p)
    // Same length, one byte changed inside the inputDigest hex of the first line.
    val at = new String(bytes, StandardCharsets.UTF_8).indexOf("\"inputDigest\":\"") + 16
    bytes(at) = (if (bytes(at) == '0'.toByte) '1' else '0').toByte
    Files.write(p, bytes)
    val root = dir.resolve("export")
    val r = exportRun(w, root)
    refusedWith(r, DecisionExport.Refusal.HashMismatch)
    assert(r.detail.contains(w.paths(1)))
    assert(!Files.exists(root))
    // A file of another length is the same refusal.
    Files.write(p, partBytes(Vector(line(2, WW, MatchOutcome.Conflict, None))))
    refusedWith(exportRun(w, root), DecisionExport.Refusal.HashMismatch)
    assert(!Files.exists(root))
  }

  test("refusal on an existing target: never overwrites an export, or an empty directory") {
    val dir = fresh("existing")
    val w = runOf(dir)
    val root = dir.resolve("export")
    assertResult(RunOutcome.Succeeded)(exportRun(w, root).outcome)
    val first = state(target(root))
    val again = exportRun(w, root)
    refusedWith(again, DecisionExport.Refusal.TargetExists)
    assertResult(first)(state(target(root)))
    val root2 = dir.resolve("export-2")
    Files.createDirectories(target(root2))
    refusedWith(exportRun(w, root2), DecisionExport.Refusal.TargetExists)
    assertResult(Vector(""))(listing(target(root2)))
    assert(!Files.exists(DecisionExport.stagingDirOf(root2, ScoringLabel, DecisionRunId)))
  }

  test("refusal on a non-committed run: no Dc, a staged Dc only, a revoked Dc") {
    val dir = fresh("uncommitted")
    val w = runOf(dir)
    val root = dir.resolve("export")
    Seq(
      "_" + DecisionRunGate.CompletionName + ".tmp",
      "_" + DecisionRunGate.CompletionName + ".revoked"
    ).foreach { name =>
      Files.move(w.completionPath, w.runDir.resolve(name))
      val r = exportRun(w, root)
      refusedWith(r, DecisionExport.Refusal.NotCommitted)
      assert(!Files.exists(root))
      Files.move(w.runDir.resolve(name), w.completionPath)
    }
    Files.delete(w.completionPath)
    refusedWith(exportRun(w, root), DecisionExport.Refusal.NotCommitted)
    assert(!Files.exists(root))
  }

  test("refusal when the gate does not read the run strictly: a failed decision outcome") {
    val dir = fresh("not-strict")
    val w = runOf(dir)
    Files.write(
      w.outcomePath,
      render(outcomeTree(w.runId, w.snapshot, sha256(w.completionBytes)).map {
        case ("outcome", _) => "outcome" -> WireValue.WString("FAILED")
        case other          => other
      })
    )
    val r = exportRun(w, dir.resolve("export"))
    refusedWith(r, DecisionExport.Refusal.NotStrict)
    assert(r.detail.startsWith(DecisionGateRow.OutcomeRule.wire))
    assert(!Files.exists(dir.resolve("export")))
  }

  test("refusal when the asked-for RunId or snapshot is not Dc's") {
    val dir = fresh("not-bound")
    val w = runOf(dir)
    refusedWith(
      DecisionExport.run(params(w, dir.resolve("export"), runId(0x5a0d11L))),
      DecisionExport.Refusal.NotBound
    )
    refusedWith(
      DecisionExport.run(params(w, dir.resolve("export")).copy(decisionSnapshot = "other-label")),
      DecisionExport.Refusal.NotBound
    )
    assert(!Files.exists(dir.resolve("export")))
  }

  test("refusal when a decision line names another run") {
    val dir = fresh("run-id")
    val other = runId(0x5a0d99L)
    val w = runOf(dir, Vector(partBytes(Vector(line(0, MM, MatchOutcome.Accepted, None, other)))))
    refusedWith(exportRun(w, dir.resolve("export")), DecisionExport.Refusal.RunIdMismatch)
  }

  test("refusal when the staging directory is occupied; the leftover is untouched") {
    val dir = fresh("staging")
    val w = runOf(dir)
    val root = dir.resolve("export")
    val staging = DecisionExport.stagingDirOf(root, ScoringLabel, DecisionRunId)
    Files.createDirectories(staging)
    Files.write(staging.resolve("leftover"), "x".getBytes(StandardCharsets.UTF_8))
    refusedWith(exportRun(w, root), DecisionExport.Refusal.StagingOccupied)
    assertResult(Vector("", "leftover"))(listing(staging))
    assert(!Files.exists(target(root)))
  }

  test("failure when the source changes after staging: nothing published, staging removed") {
    val dir = fresh("source-changed")
    val w = runOf(dir)
    val root = dir.resolve("export")
    val r = DecisionExport.runWith(
      params(w, root),
      "UTF-8",
      DecisionExportSeams(afterStaged =
        _ =>
          Files.write(w.at(w.paths(0)), partBytes(Vector(line(9, MM, MatchOutcome.Accepted, None))))
      )
    )
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(DecisionExport.Failure.SourceChanged))(r.failureReason)
    assertResult(3)(r.exitCode)
    assert(!Files.exists(target(root)))
    assert(!Files.exists(DecisionExport.stagingDirOf(root, ScoringLabel, DecisionRunId)))
  }

  test("refusals before any read: parameters, unsafe paths, the encoding guard") {
    val dir = fresh("params")
    val w = runOf(dir)
    val root = dir.resolve("export")
    refusedWith(
      DecisionExport.run(params(w, root).copy(baseCommit = "abc")),
      DecisionExport.Refusal.InvalidParameter
    )
    refusedWith(
      DecisionExport.run(params(w, w.runDir.resolve("export"))),
      DecisionExport.Refusal.UnsafeRunPath
    )
    refusedWith(
      DecisionExport.run(params(w, dir.resolve("a b"))),
      DecisionExport.Refusal.UnsafeRunPath
    )
    refusedWith(
      DecisionExport.runWith(params(w, root), "ANSI_X3.4-1968"),
      DecisionExport.Refusal.FileNameEncoding
    )
    assert(!Files.exists(root))
    assert(!Files.exists(w.runDir.resolve("export")))
  }

  test("openExport refuses a changed part, an unlisted file and another RunId") {
    val dir = fresh("reader")
    val w = runOf(dir)
    val root = dir.resolve("export")
    assertResult(RunOutcome.Succeeded)(exportRun(w, root).outcome)
    val out = target(root)
    assert(DecisionExport.openExport(out, DecisionRunId, ScoringLabel).isRight)
    assert(DecisionExport.openExport(out, runId(0x5a0d11L), ScoringLabel).isLeft)
    Files.write(out.resolve("stray"), Array.emptyByteArray)
    assert(DecisionExport.openExport(out, DecisionRunId, ScoringLabel).isLeft)
    Files.delete(out.resolve("stray"))
    assert(DecisionExport.openExport(out, DecisionRunId, ScoringLabel).isRight)
    val part = out.resolve("part-r-00001")
    Files.write(part, partBytes(Vector(line(2, WW, MatchOutcome.Accepted, None))))
    assert(DecisionExport.openExport(out, DecisionRunId, ScoringLabel).isLeft)
  }

  test("the runner's flags: exactly five, each required, the export root under target") {
    val dir = fresh("runner")
    val w = runOf(dir)
    val root = dir.resolve("export")
    val full = Array(
      "--decision-run-dir",
      w.runDir.toString,
      "--decision-run-id",
      DecisionRunId.value,
      "--decision-snapshot",
      Snapshot,
      "--export-root",
      root.toString,
      "--base-commit",
      Commit
    )
    val parsed = DecisionExportRunnerArguments.parse(full)
    assertResult(Right(params(w, root)))(parsed.map(_.params))
    assert(DecisionExportRunnerArguments.parse(full ++ Array("--reducers", "1")).isLeft)
    assert(DecisionExportRunnerArguments.parse(full.dropRight(2)).isLeft)
    assert(DecisionExportRunnerArguments.parse(full ++ Array("--base-commit", Commit)).isLeft)
    assert(
      DecisionExportRunnerArguments
        .parse(full.updated(7, "/tmp/scholarchain-export"))
        .left
        .exists(_.contains("must lie under"))
    )
    val text = new java.io.ByteArrayOutputStream()
    val r = DecisionExport.run(parsed.toOption.get.params)
    LocalDecisionExportRunner.print(r, new java.io.PrintStream(text, true, "UTF-8"))
    val printed = text.toString("UTF-8")
    assert(printed.startsWith("RESULT outcome=SUCCEEDED code=none"))
    assert(printed.contains("outcome.CONFLICT=1"))
    assert(printed.contains("source.completion.sha256=" + sha256(w.completionBytes)))
  }

  // Work order 5A-HE-RB11-2 (record 786; review 785 F1 to F3).

  private def staging(root: Path): Path =
    DecisionExport.stagingDirOf(root, ScoringLabel, DecisionRunId)

  private def failedWith(r: DecisionExportResult, reason: String): Unit = {
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(reason), r.detail)(r.failureReason)
    assertResult(None)(r.refusalCode)
    assertResult(3)(r.exitCode)
  }

  /** Dc with the given files, records and jobs, everything else as `dc`. */
  private def recreate(
      dc: DecisionRunCompletion,
      files: Vector[DcListedFile],
      records: Long,
      jobs: Vector[DcJob]
  ): DecisionRunCompletion =
    ok(
      DecisionRunCompletion.create(
        dc.runId,
        dc.snapshot,
        dc.decisionPolicyVersion,
        dc.evidenceClass,
        files,
        dc.candidate,
        dc.upstreams,
        records,
        dc.producer,
        jobs
      )
    )

  /** The export of `w` into `<dir>/export` is REFUSED with `code`, writes nothing and leaves the
    * decision run unchanged.
    */
  private def refusedUnwritten(dir: Path, w: Written, code: String): DecisionExportResult = {
    val before = state(w.runDir)
    val r = exportRun(w, dir.resolve("export"))
    refusedWith(r, code)
    assert(!Files.exists(dir.resolve("export")))
    assertResult(before)(state(w.runDir))
    r
  }

  test("F3 refusal DECISION_RUN_NOT_J10: Dc's jobs are not exactly [MatchDecisionJob]") {
    val other = DcJob("OtherJob", "sha256:" + "a" * 64)
    // Another job instead of J10's, and J10's job followed by another.
    Seq("other", "extra").foreach { name =>
      val dir = fresh("not-j10-" + name)
      val w0 = runOf(dir)
      val jobs = if (name == "other") Vector(other) else w0.completion.jobs :+ other
      val w = rewriteCompletion(
        w0,
        recreate(w0.completion, w0.completion.files, w0.completion.records, jobs)
      )
      refusedUnwritten(dir, w, DecisionExport.Refusal.NotJ10)
    }
  }

  test("F3 refusal DECISION_FILE_ABSENT: a listed part file is missing") {
    val dir = fresh("file-absent")
    val w = runOf(dir)
    Files.delete(w.at(w.paths(0)))
    val r = refusedUnwritten(dir, w, DecisionExport.Refusal.FileAbsent)
    assert(r.detail.startsWith(w.paths(0)))
  }

  test("F3 refusal DECISION_EVIDENCE_CLASS_MISMATCH: the outcome's class is not Dc's") {
    val dir = fresh("evidence")
    val w = runOf(dir)
    Files.write(
      w.outcomePath,
      render(outcomeTree(w.runId, w.snapshot, sha256(w.completionBytes)).map {
        case ("evidenceClass", _) => "evidenceClass" -> WireValue.WString("REAL_SAMPLE_DERIVED")
        case other                => other
      })
    )
    val r = refusedUnwritten(dir, w, DecisionExport.Refusal.EvidenceClassMismatch)
    assert(r.detail.contains("REAL_SAMPLE_DERIVED"))
  }

  test("F3 refusal UNSUPPORTED_SOURCE_PATH: a listed path is not a decisions part-r file") {
    val dir = fresh("source-path")
    val w0 = runOf(dir)
    val odd = "MatchDecisionJob/output/decisions/part-00001"
    Files.move(w0.at(w0.paths(1)), w0.at(odd))
    val files = w0.completion.files.map(f => if (f.path == w0.paths(1)) f.copy(path = odd) else f)
    val w = rewriteCompletion(
      w0,
      recreate(w0.completion, files, w0.completion.records, w0.completion.jobs)
    )
    val r = refusedUnwritten(dir, w, DecisionExport.Refusal.UnsupportedSourcePath)
    assert(r.detail.startsWith(odd))
  }

  test("F3 refusal DECISION_RECORD_NOT_READABLE: a line that does not decode, bytes after the LF") {
    val notJson = fresh("not-readable-line")
    refusedUnwritten(
      notJson,
      runOf(notJson, Vector(partBytes(Vector(utf8("{}"))))),
      DecisionExport.Refusal.RecordNotReadable
    )
    val trailing = fresh("not-readable-trailing")
    val r = refusedUnwritten(
      trailing,
      runOf(trailing, Vector(line(0, MM, MatchOutcome.Accepted, None))),
      DecisionExport.Refusal.RecordNotReadable
    )
    assert(r.detail.contains("bytes after the last LF"))
  }

  test("F3 refusal DECISION_POLICY_MISMATCH: a line names another decision policy") {
    val dir = fresh("policy")
    val w = runOf(
      dir,
      Vector(
        partBytes(
          Vector(
            line(0, MM, MatchOutcome.Accepted, None),
            line(1, MM, MatchOutcome.Accepted, None, policy = "synthetic-other-policy-v0")
          )
        )
      )
    )
    val r = refusedUnwritten(dir, w, DecisionExport.Refusal.PolicyMismatch)
    assert(r.detail.contains("line 2"))
  }

  test("F3 refusal DUPLICATE_DECISION_ID: one decision in two part files") {
    val dir = fresh("duplicate")
    val one = partBytes(Vector(line(0, MM, MatchOutcome.Accepted, None)))
    val w = runOf(dir, Vector(one, one))
    refusedUnwritten(dir, w, DecisionExport.Refusal.DuplicateDecisionId)
  }

  test("F3 refusal DECISION_RECORD_COUNT_MISMATCH: Dc records one line more than the files hold") {
    val dir = fresh("record-count")
    val w0 = runOf(dir)
    val w = rewriteCompletion(
      w0,
      recreate(w0.completion, w0.completion.files, w0.completion.records + 1, w0.completion.jobs)
    )
    refusedUnwritten(dir, w, DecisionExport.Refusal.RecordCountMismatch)
  }

  test("F3 refusal EXPORT_TARGET_EXISTS: a symbolic link at the target, live or dangling") {
    val dir = fresh("target-link")
    val w = runOf(dir)
    val elsewhere = Files.createDirectories(dir.resolve("elsewhere"))
    Seq("live" -> elsewhere, "dangling" -> dir.resolve("missing")).foreach { case (name, to) =>
      val root = dir.resolve("export-" + name)
      Files.createDirectories(target(root).getParent)
      Files.createSymbolicLink(target(root), to)
      refusedWith(exportRun(w, root), DecisionExport.Refusal.TargetExists)
      assert(Files.isSymbolicLink(target(root)))
      assertResult(to)(Files.readSymbolicLink(target(root)))
      assert(!Files.exists(staging(root), java.nio.file.LinkOption.NOFOLLOW_LINKS))
    }
    assertResult(Vector(""))(listing(elsewhere))
  }

  test("F3 failure EXPORT_DIRECTORY_CREATE_FAILED: a file where match-decisions must be") {
    val dir = fresh("directory-create")
    val w = runOf(dir)
    val root = Files.createDirectories(dir.resolve("export"))
    Files.write(root.resolve(DecisionExport.LayoutRoot), utf8("x"))
    val r = exportRun(w, root)
    failedWith(r, DecisionExport.Failure.DirectoryCreateFailed)
    assertResult(None)(r.exportDir)
    assertResult(Vector("", DecisionExport.LayoutRoot))(listing(root))
    assert(Files.isRegularFile(root.resolve(DecisionExport.LayoutRoot)))
  }

  test("F3 failures EXPORT_WRITE_FAILED and EXPORT_COPY_MISMATCH: staging removed, no target") {
    val cases = Seq(
      (
        "write",
        DecisionExport.Failure.WriteFailed,
        "part-r-00000",
        (f: Path) => Files.delete(f)
      ),
      (
        "copy",
        DecisionExport.Failure.CopyMismatch,
        "part-r-00001",
        (f: Path) => Files.write(f, utf8("x"), java.nio.file.StandardOpenOption.APPEND)
      ),
      (
        "copy-manifest",
        DecisionExport.Failure.CopyMismatch,
        DecisionExport.ManifestName,
        (f: Path) => Files.write(f, utf8(" "), java.nio.file.StandardOpenOption.APPEND)
      )
    )
    cases.foreach { case (name, reason, file, act) =>
      val dir = fresh("staging-" + name)
      val w = runOf(dir)
      val before = state(w.runDir)
      val root = dir.resolve("export")
      val r = DecisionExport.runWith(
        params(w, root),
        "UTF-8",
        DecisionExportSeams(afterWrite = f => if (f.getFileName.toString == file) act(f))
      )
      failedWith(r, reason)
      assert(r.detail.contains(file), r.detail)
      assert(!Files.exists(target(root)))
      assert(!Files.exists(staging(root)))
      assertResult(before)(state(w.runDir))
    }
  }

  test("F1: a target that appears during the rename is REFUSED EXPORT_TARGET_EXISTS, untouched") {
    val dir = fresh("rename-race")
    val w = runOf(dir)
    val elsewhere = Files.createDirectories(dir.resolve("elsewhere"))
    val appear: Seq[(String, Path => Unit, Path => Unit)] = Seq(
      (
        "non-empty-directory",
        t => Files.write(Files.createDirectory(t).resolve("theirs"), utf8("theirs")),
        t => assertResult(Vector("", "theirs"))(listing(t))
      ),
      (
        "file",
        t => Files.write(t, utf8("theirs")),
        t => assertResult("theirs")(new String(Files.readAllBytes(t), StandardCharsets.UTF_8))
      ),
      (
        "link",
        t => Files.createSymbolicLink(t, elsewhere),
        t => assertResult(elsewhere)(Files.readSymbolicLink(t))
      )
    )
    appear.foreach { case (name, create, unchanged) =>
      val root = dir.resolve("export-" + name)
      val r = DecisionExport.runWith(
        params(w, root),
        "UTF-8",
        DecisionExportSeams(beforeRename = create)
      )
      refusedWith(r, DecisionExport.Refusal.TargetExists)
      assert(r.detail.contains("appeared during the rename"), r.detail)
      unchanged(target(root))
      assert(!Files.exists(staging(root)))
      assertResult(Vector("run_id=" + DecisionRunId.value))(
        listing(target(root).getParent).filterNot(_.contains("/")).filter(_.nonEmpty)
      )
    }
    assertResult(Vector(""))(listing(elsewhere))
  }

  test("F1 residual, pinned: an empty directory that appears before the rename is replaced") {
    val dir = fresh("rename-empty")
    val w = runOf(dir)
    val root = dir.resolve("export")
    val r = DecisionExport.runWith(
      params(w, root),
      "UTF-8",
      DecisionExportSeams(beforeRename = t => Files.createDirectory(t))
    )
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(Vector("", DecisionExport.ManifestName, "part-r-00000", "part-r-00001"))(
      listing(target(root))
    )
  }

  test("F1 and F3 failure EXPORT_PUBLISH_FAILED: the move fails and nothing is at the target") {
    val dir = fresh("publish")
    val w = runOf(dir)
    val root = dir.resolve("export")
    val r = DecisionExport.runWith(
      params(w, root),
      "UTF-8",
      DecisionExportSeams(beforeRename = _ => deleteTree(staging(root)))
    )
    failedWith(r, DecisionExport.Failure.PublishFailed)
    assert(!Files.exists(target(root), java.nio.file.LinkOption.NOFOLLOW_LINKS))
    assert(!Files.exists(staging(root)))
  }

  test("F3 failure EXPORT_VERIFY_FAILED: the published directory changed before openExport") {
    val dir = fresh("verify")
    val w = runOf(dir)
    val root = dir.resolve("export")
    val r = DecisionExport.runWith(
      params(w, root),
      "UTF-8",
      DecisionExportSeams(afterRename = t => Files.write(t.resolve("stray"), utf8("x")))
    )
    failedWith(r, DecisionExport.Failure.VerifyFailed)
    assertResult(Some(target(root)))(r.exportDir)
    assertResult(None)(r.manifestSha256)
    // Published but not verified, and left in place.
    assertResult(
      Vector("", DecisionExport.ManifestName, "part-r-00000", "part-r-00001", "stray")
    )(listing(target(root)))
    assert(DecisionExport.openExport(target(root), DecisionRunId, ScoringLabel).isLeft)
  }

  test("F2: an export root that contains the run directory is refused; the run is unchanged") {
    val dir = fresh("overlap-ancestor")
    val root = dir.resolve("export")
    // Review 785 F2's first input: the run directory is the export's policy= directory, so the
    // staging directory would be created inside the run.
    val w = write(root.resolve("match-decisions/policy=" + ScoringLabel), mixedParts)
    val before = state(w.runDir)
    val r = exportRun(w, root)
    refusedWith(r, DecisionExport.Refusal.UnsafeRunPath)
    assert(r.detail.contains("the decision run directory lies inside the export root"), r.detail)
    refusedWith(exportRun(w, dir), DecisionExport.Refusal.UnsafeRunPath)
    refusedWith(exportRun(w, w.runDir), DecisionExport.Refusal.UnsafeRunPath)
    assertResult(before)(state(w.runDir))
    assert(listing(w.runDir).forall(!_.contains("_staging")))
  }

  test("F2: an export root through a symbolic link to the run directory is refused") {
    val dir = fresh("overlap-link")
    val w = runOf(dir)
    val before = state(w.runDir)
    val link = Files.createSymbolicLink(dir.resolve("link-to-run"), w.runDir)
    // Review 785 F2's second input: the root is a link to the run, or lies below one.
    Seq(link, link.resolve("export"), link.resolve("MatchDecisionJob")).foreach { root =>
      val r = exportRun(w, root)
      refusedWith(r, DecisionExport.Refusal.UnsafeRunPath)
      assert(r.detail.contains("the export root lies inside the decision run directory"), r.detail)
    }
    assertResult(before)(state(w.runDir))
    assert(listing(w.runDir).forall(p => !p.contains("_staging") && !p.contains("match-decisions")))
  }

  test("F2: a path through any symbolic link is refused, before and after the gate pass") {
    val dir = fresh("links")
    val w = runOf(dir)
    val before = state(w.runDir)
    val elsewhere = Files.createDirectories(dir.resolve("elsewhere"))
    // The export root below a link to an unrelated directory.
    val out = Files.createSymbolicLink(dir.resolve("link-out"), elsewhere)
    val r1 = exportRun(w, out.resolve("export"))
    refusedWith(r1, DecisionExport.Refusal.UnsafeRunPath)
    assert(r1.detail.contains("the export root traverses the symbolic link " + out), r1.detail)
    // The run directory reached through a link.
    val runLink = Files.createSymbolicLink(dir.resolve("run-link"), w.runDir)
    val r2 = DecisionExport.run(params(w, dir.resolve("export")).copy(decisionRunDir = runLink))
    refusedWith(r2, DecisionExport.Refusal.UnsafeRunPath)
    assert(r2.detail.contains("the decision run directory traverses the symbolic link"), r2.detail)
    // match-decisions below a real export root is a link: to an unrelated directory, to the run.
    Seq("unrelated" -> elsewhere, "run" -> w.runDir).foreach { case (name, to) =>
      val root = Files.createDirectories(dir.resolve("export-" + name))
      Files.createSymbolicLink(root.resolve(DecisionExport.LayoutRoot), to)
      val r = exportRun(w, root)
      refusedWith(r, DecisionExport.Refusal.UnsafeRunPath)
      assert(r.detail.contains("traverses the symbolic link"), r.detail)
    }
    assertResult(Vector(""))(listing(elsewhere))
    assertResult(before)(state(w.runDir))
    assert(!Files.exists(dir.resolve("export")))
  }
}
