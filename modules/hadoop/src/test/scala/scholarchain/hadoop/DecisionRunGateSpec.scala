package scholarchain.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{DcListedFile, DecisionRunCompletion, WireValue}

import DecisionRunFixture.*

// DecisionRunGate.openDecisionRun in process (JOBS.md, "The decision-run gate" and "Bounded
// subprocess tests for the new gates"; RR section 2.1). Regular files, symbolic links and directories
// only: no in-process test creates or opens a FIFO (DecisionRunGateFifoSpec runs those in a child).
// Covers the control, the binding predicate, the byte bound (exact and one over, with the test-only
// override, and once at the real GB), malformed UTF-8 in Dc and in the outcome, every failure of
// J10's outcome rule, links and directories at each place, file identity, read order, BD-3's current
// state, the encoding guard and PublicationGate.open's DECISION_GATE_REQUIRED. SYNTHETIC.
class DecisionRunGateSpec extends AnyFunSuite {

  private val base: Path = RunnerArguments.targetRoot.resolve("resolution-gate-spec")

  private def fresh(name: String): Path = {
    val dir = base.resolve(name)
    deleteTree(dir)
    Files.createDirectories(dir)
    dir.resolve("run")
  }

  private def written(name: String, parts: Vector[Array[Byte]] = defaultParts): Written =
    write(fresh(name), parts)

  private def open(w: Written, bound: Long = DecisionRunGate.ByteBound): DecisionRunRead =
    DecisionRunGate.openDecisionRunWith(w.runDir, bound, "UTF-8")

  private def present(r: DecisionRunRead): DecisionRunRead.Present =
    r match {
      case p: DecisionRunRead.Present => p
      case other                      => fail("expected present, got " + other)
    }

  private def notStrict(r: DecisionRunRead, row: DecisionGateRow, at: String): Unit =
    r match {
      case DecisionRunRead.NotStrict(got, gotAt, _) =>
        assertResult(row)(got)
        assertResult(at)(gotAt)
      case other => fail(s"expected not strict at $row $at, got $other")
    }

  private def fileResult(p: DecisionRunRead.Present, path: String): DecisionListedRead =
    p.files.find(_.listed.path == path).getOrElse(fail("no result for " + path))

  private def absentBy(p: DecisionRunRead.Present, path: String, row: DecisionGateRow): Unit =
    fileResult(p, path) match {
      case a: DecisionListedRead.Absent => assertResult(row)(a.row)
      case other                        => fail(s"expected $path absent, got $other")
    }

  private def replaceWithDirectory(p: Path): Unit = {
    Files.delete(p)
    Files.createDirectory(p)
  }

  private def replaceWithLinkTo(p: Path, target: Path): Unit = {
    Files.delete(p)
    Files.createSymbolicLink(p, target)
  }

  private def rewriteOutcome(w: Written)(
      change: Vector[(String, WireValue)] => Vector[(String, WireValue)]
  ): Unit =
    Files.write(
      w.outcomePath,
      render(change(outcomeTree(w.runId, w.snapshot, sha256(w.completionBytes))))
    )

  /** `bytes` followed by ASCII spaces up to exactly `length` bytes (insignificant JSON whitespace:
    * neither Dc nor the outcome is read byte-canonically). Counted in bytes, not characters.
    */
  private def padTo(bytes: Array[Byte], length: Long): Array[Byte] = {
    assert(length >= bytes.length, s"cannot pad ${bytes.length} bytes to $length")
    bytes ++ Array.fill((length - bytes.length).toInt)(' '.toByte)
  }

  private def set(name: String, value: WireValue)(
      fields: Vector[(String, WireValue)]
  ): Vector[(String, WireValue)] =
    fields.map { case (k, v) => if (k == name) k -> value else k -> v }

  // ---- the control and binding ---------------------------------------------------------------------

  test("the control: present, every listed file present with its SHA-256, lines split, bound") {
    val w = written("control")
    val p = present(open(w))
    assertResult(sha256(w.completionBytes))(p.completionSha256)
    assertResult(w.completion)(p.completion)
    assertResult("SYNTHETIC")(p.outcomeEvidenceClass)
    assertResult(w.paths)(p.files.map(_.listed.path))
    val first = fileResult(p, partPath(0)).asInstanceOf[DecisionListedRead.Present]
    assert(first.hasListedSha256)
    assertResult(Vector(decisionLine(0).toVector, decisionLine(1).toVector))(
      first.lines.map(_.toVector)
    )
    assert(DecisionRunGate.binds(p, w.runId, w.snapshot))
  }

  // Its own test (record 328 finding 4), so that a test JVM whose file-name encoding is not UTF-8
  // cancels only this check, never the control above.
  test("the public entry point reads under GB and this JVM's file-name encoding") {
    assume(System.getProperty("sun.jnu.encoding") == "UTF-8", "the test JVM must use UTF-8 names")
    val w = written("public-entry")
    assert(DecisionRunGate.binds(DecisionRunGate.openDecisionRun(w.runDir), w.runId, w.snapshot))
  }

  test("binding needs the entry's RunId and snapshot; another value leaves the run unbound") {
    val w = written("binding")
    val p = present(open(w))
    assert(!DecisionRunGate.binds(p, runId(0x99L), w.snapshot))
    assert(!DecisionRunGate.binds(p, w.runId, "another-snapshot"))
    assert(!DecisionRunGate.binds(DecisionRunRead.Absent, w.runId, w.snapshot))
  }

  test(
    "lines are returned whatever their hash: a changed file is present, unbound, its own lines"
  ) {
    val w = written("changed-file")
    val changed = partBytes(Vector(decisionLine(7)))
    Files.write(w.at(partPath(1)), changed)
    val p = present(open(w))
    val f = fileResult(p, partPath(1)).asInstanceOf[DecisionListedRead.Present]
    assert(!f.hasListedSha256)
    assertResult(sha256(changed))(f.sha256)
    assertResult(Vector(decisionLine(7).toVector))(f.lines.map(_.toVector))
    assert(!DecisionRunGate.binds(p, w.runId, w.snapshot))
  }

  test("line split: bytes after the last LF form one line; an empty file has none") {
    val w = written("lines", Vector(DecisionRunFixture.utf8("a\n\nb"), Array.emptyByteArray))
    val p = present(open(w))
    val a = fileResult(p, partPath(0)).asInstanceOf[DecisionListedRead.Present]
    assertResult(Vector("a", "", "b"))(a.lines.map(l => new String(l, "UTF-8")))
    val e = fileResult(p, partPath(1)).asInstanceOf[DecisionListedRead.Present]
    assertResult(Vector.empty)(e.lines)
  }

  test("a Dc that lists no file is present and binds") {
    val w = written("no-files", Vector.empty)
    val p = present(open(w))
    assert(p.files.isEmpty)
    assert(DecisionRunGate.binds(p, w.runId, w.snapshot))
  }

  // ---- the run directory, step (i) -----------------------------------------------------------------

  test("(i): an absent run directory, or a regular file there, is not strict; a link is followed") {
    val dir = fresh("run-directory")
    notStrict(
      DecisionRunGate.openDecisionRunWith(dir, DecisionRunGate.ByteBound, "UTF-8"),
      DecisionGateRow.RunDirectory,
      "."
    )
    Files.write(dir, Array[Byte](1))
    notStrict(
      DecisionRunGate.openDecisionRunWith(dir, DecisionRunGate.ByteBound, "UTF-8"),
      DecisionGateRow.RunDirectory,
      "."
    )
    val w = written("run-directory-target")
    val link = fresh("run-directory-link")
    Files.createSymbolicLink(link, w.runDir)
    val p = present(DecisionRunGate.openDecisionRunWith(link, DecisionRunGate.ByteBound, "UTF-8"))
    assert(DecisionRunGate.binds(p, w.runId, w.snapshot))
  }

  test(
    "(i) pre-read (D3, follows links): a regular file at the run directory, or a link or a chain " +
      "of links to one, is never opened; a dangling link or a link loop is left to step (i)"
  ) {
    def detail(r: DecisionRunRead): String =
      r match {
        case DecisionRunRead.NotStrict(DecisionGateRow.RunDirectory, ".", d) => d
        case other => fail("expected not strict by row (i) at ., got " + other)
      }
    def preRead(dir: Path): String = {
      val d = detail(DecisionRunGate.openDecisionRunWith(dir, DecisionRunGate.ByteBound, "UTF-8"))
      assert(d.contains("pre-read reports a regular file") && d.contains("not opened"), d)
      d
    }
    val dir = fresh("run-directory-pre-read")
    Files.write(dir, Array[Byte](1))
    assertResult(Some("a regular file"))(NioRelativeRead.runDirectoryPreRead(dir))
    preRead(dir)
    // A link, and a chain of two links, to the regular file: the pre-read follows them as step (i)
    // would, and sorts the target with no open (the row and result are those of step (i)).
    val linkToRegular = fresh("run-directory-link-to-regular")
    Files.createSymbolicLink(linkToRegular, dir)
    assertResult(Some("a regular file"))(NioRelativeRead.runDirectoryPreRead(linkToRegular))
    preRead(linkToRegular)
    val chainToRegular = fresh("run-directory-chain-to-regular")
    Files.createSymbolicLink(chainToRegular, linkToRegular)
    assertResult(Some("a regular file"))(NioRelativeRead.runDirectoryPreRead(chainToRegular))
    preRead(chainToRegular)
    // A dangling link (no file of that name) and a link loop (a failed read) are left to step (i),
    // which does not open them.
    val dangling = fresh("run-directory-dangling-link")
    Files.createSymbolicLink(dangling, dangling.resolveSibling("no-such-target"))
    assertResult(None)(NioRelativeRead.runDirectoryPreRead(dangling))
    assert(
      detail(
        DecisionRunGate.openDecisionRunWith(dangling, DecisionRunGate.ByteBound, "UTF-8")
      ).startsWith("the run directory does not open: ")
    )
    val loop = fresh("run-directory-link-loop")
    Files.createSymbolicLink(loop, loop)
    assertResult(None)(NioRelativeRead.runDirectoryPreRead(loop))
    assert(
      detail(
        DecisionRunGate.openDecisionRunWith(loop, DecisionRunGate.ByteBound, "UTF-8")
      ).startsWith("the run directory does not open: ")
    )
    // No file of that name, a directory, and a link to a directory are left to step (i) as well.
    val missing = fresh("run-directory-missing")
    assertResult(None)(NioRelativeRead.runDirectoryPreRead(missing))
    val w = written("run-directory-pre-read-control")
    assertResult(None)(NioRelativeRead.runDirectoryPreRead(w.runDir))
    val linkToDirectory = fresh("run-directory-pre-read-link-to-directory")
    Files.createSymbolicLink(linkToDirectory, w.runDir)
    assertResult(None)(NioRelativeRead.runDirectoryPreRead(linkToDirectory))
  }

  // ---- the encoding guard --------------------------------------------------------------------------

  test("encoding guard: another sun.jnu.encoding stops before any read, never a classification") {
    val missing = fresh("encoding")
    assertResult(DecisionRunRead.EncodingUnsupported("ANSI_X3.4-1968"))(
      DecisionRunGate.openDecisionRunWith(missing, DecisionRunGate.ByteBound, "ANSI_X3.4-1968")
    )
    assertResult(DecisionRunRead.EncodingUnsupported("null"))(
      DecisionRunGate.openDecisionRunWith(missing, DecisionRunGate.ByteBound, null)
    )
    assertResult("FILE_NAME_ENCODING_UNSUPPORTED")(DecisionRunGate.EncodingStop)
  }

  // ---- the completion read (c) and the codec --------------------------------------------------------

  test("(c): no completion is absent; a link or a directory at its name is not strict") {
    val w = written("completion-absent")
    Files.delete(w.completionPath)
    assertResult(DecisionRunRead.Absent)(open(w))
    val l = written("completion-link")
    val elsewhere = l.runDir.resolveSibling("dc-elsewhere.json")
    Files.write(elsewhere, l.completionBytes)
    replaceWithLinkTo(l.completionPath, elsewhere)
    notStrict(open(l), DecisionGateRow.CompletionFirstRead, DecisionRunGate.CompletionName)
    val d = written("completion-directory")
    replaceWithDirectory(d.completionPath)
    notStrict(open(d), DecisionGateRow.CompletionFirstRead, DecisionRunGate.CompletionName)
  }

  test("(c): malformed UTF-8 or a lexical failure in Dc is not strict by the codec") {
    val w = written("completion-utf8")
    val bytes = w.completionBytes.clone()
    val at = new String(bytes, "UTF-8").indexOf(Snapshot)
    bytes(at) = 0xc3.toByte
    Files.write(w.completionPath, bytes)
    notStrict(open(w), DecisionGateRow.CompletionCodec, DecisionRunGate.CompletionName)
    val dots = written("completion-dot-segment")
    val text = new String(dots.completionBytes, "UTF-8")
      .replace(partPath(0), "MatchDecisionJob/output/../decisions/part-r-00000")
    Files.write(dots.completionPath, DecisionRunFixture.utf8(text))
    notStrict(open(dots), DecisionGateRow.CompletionCodec, DecisionRunGate.CompletionName)
  }

  test("byte bound on Dc: exactly the bound is read; one byte more is not strict") {
    val w = written("completion-bound")
    val n = w.completionBytes.length.toLong
    val outcomeLength = Files.size(w.outcomePath)
    val parts = (0 until 2).map(k => Files.size(w.at(partPath(k)))).max
    val bound = math.max(n, math.max(outcomeLength, parts))
    // Pad Dc with insignificant whitespace (Dc is not byte-canonical) to exactly the bound.
    val padded = padTo(w.completionBytes, bound)
    assertResult(bound)(padded.length.toLong)
    Files.write(w.completionPath, padded)
    rewriteOutcome(w)(set("decisionRunCompletionSha256", WireValue.WString(sha256(padded))))
    assert(present(open(w, bound)).files.nonEmpty)
    Files.write(w.completionPath, padTo(padded, bound + 1))
    notStrict(open(w, bound), DecisionGateRow.CompletionChannelRead, DecisionRunGate.CompletionName)
  }

  // ---- the outcome read (o) and J10's outcome rule ---------------------------------------------------

  test("(o): an outcome is never absent; a link or a directory at its name is not strict") {
    val w = written("outcome-absent")
    Files.delete(w.outcomePath)
    notStrict(open(w), DecisionGateRow.OutcomeFirstRead, DecisionRunGate.OutcomeName)
    val l = written("outcome-link")
    val elsewhere = l.runDir.resolveSibling("outcome-elsewhere.json")
    Files.copy(l.outcomePath, elsewhere)
    replaceWithLinkTo(l.outcomePath, elsewhere)
    notStrict(open(l), DecisionGateRow.OutcomeFirstRead, DecisionRunGate.OutcomeName)
    val d = written("outcome-directory")
    replaceWithDirectory(d.outcomePath)
    notStrict(open(d), DecisionGateRow.OutcomeFirstRead, DecisionRunGate.OutcomeName)
  }

  test("byte bound on the outcome: exactly the bound is read; one byte more is not strict") {
    val w = written("outcome-bound")
    val rendered = render(outcomeTree(w.runId, w.snapshot, sha256(w.completionBytes)))
    val parts = w.paths.map(p => Files.size(w.at(p))).max
    val bound =
      math.max(parts, math.max(rendered.length.toLong, w.completionBytes.length.toLong)) + 100
    // Padded by byte count (record 328 finding 4), so the length is exact whatever the text holds.
    val exact = padTo(rendered, bound)
    assertResult(bound)(exact.length.toLong)
    Files.write(w.outcomePath, exact)
    assert(present(open(w, bound)).files.nonEmpty)
    Files.write(w.outcomePath, padTo(exact, bound + 1))
    notStrict(open(w, bound), DecisionGateRow.OutcomeChannelRead, DecisionRunGate.OutcomeName)
  }

  test("J10's outcome rule: malformed UTF-8 and each failing value make the Dc not strict") {
    val w = written("outcome-rule")
    def refused(
        name: String
    )(change: Vector[(String, WireValue)] => Vector[(String, WireValue)]) = {
      rewriteOutcome(w)(change)
      withClue(name)(notStrict(open(w), DecisionGateRow.OutcomeRule, DecisionRunGate.OutcomeName))
    }
    refused("schemaVersion")(set("schemaVersion", WireValue.WString("decision-run-outcome-v2")))
    refused("runId")(set("runId", WireValue.WString(runId(0x77L).value)))
    refused("snapshot")(set("snapshot", WireValue.WString("another-snapshot")))
    refused("outcome")(set("outcome", WireValue.WString("FAILED")))
    refused("exitCode 3")(set("exitCode", WireValue.WNumber("3")))
    refused("exitCode text 0.0")(set("exitCode", WireValue.WNumber("0.0")))
    refused("exitCode string")(set("exitCode", WireValue.WString("0")))
    refused("REVOCATION_FAILED")(
      set("decisionRunCompletion", WireValue.WString("REVOCATION_FAILED"))
    )
    refused("STAGED_NOT_COMMITTED")(
      set("decisionRunCompletion", WireValue.WString("STAGED_NOT_COMMITTED"))
    )
    refused("decisionPublished")(set("decisionPublished", WireValue.WBool(false)))
    refused("evidenceClass")(set("evidenceClass", WireValue.WString("REAL_RAW_EXTRACT")))
    refused("missing member")(_.filterNot(_._1 == "startedAt"))
    refused("added member")(_ :+ ("acceptedPolicy" -> WireValue.WString("x")))
    // The accepted control again, then two byte-level failures.
    rewriteOutcome(w)(identity)
    assert(present(open(w)).files.nonEmpty)
    val good = render(outcomeTree(w.runId, w.snapshot, sha256(w.completionBytes)))
    val bad = good.clone()
    bad(new String(good, "UTF-8").indexOf("SUCCEEDED")) = 0xff.toByte
    Files.write(w.outcomePath, bad)
    notStrict(open(w), DecisionGateRow.OutcomeRule, DecisionRunGate.OutcomeName)
    val text = new String(good, "UTF-8")
    Files.write(
      w.outcomePath,
      DecisionRunFixture.utf8(text.stripSuffix("}") + ",\"outcome\":\"SUCCEEDED\"}")
    )
    notStrict(open(w), DecisionGateRow.OutcomeRule, DecisionRunGate.OutcomeName)
  }

  test(
    "Q-3: two jobs elements with one job value make the outcome unreadable, so the Dc is not strict"
  ) {
    val w = written("outcome-repeated-job")
    rewriteOutcomeJobs(w, repeatedJobs)
    open(w) match {
      case DecisionRunRead.NotStrict(row, at, detail) =>
        assertResult(DecisionGateRow.OutcomeRule)(row)
        assertResult(DecisionRunGate.OutcomeName)(at)
        assert(detail.contains("two jobs elements have the job value MatchDecisionJob"), detail)
      case other => fail("expected not strict, got " + other)
    }
    assert(!DecisionRunGate.binds(open(w), w.runId, w.snapshot))
    // Equal strings only: a repeat later in the list, after a distinct name, is found too.
    rewriteOutcomeJobs(
      w,
      Vector(
        jobReport("EarlierJob", "job_local_0001"),
        jobReport(DecisionJobNames.Decision, "job_local_0002"),
        jobReport("EarlierJob", "job_local_0003")
      )
    )
    notStrict(open(w), DecisionGateRow.OutcomeRule, DecisionRunGate.OutcomeName)
    // Controls: one element, two distinct names (names differing only in case), and none, pass.
    Vector(
      Vector(jobReport(DecisionJobNames.Decision, "job_local_0001")),
      Vector(
        jobReport(DecisionJobNames.Decision, "job_local_0001"),
        jobReport("MATCHDECISIONJOB", "job_local_0002")
      ),
      Vector.empty
    ).foreach { jobs =>
      rewriteOutcomeJobs(w, jobs)
      withClue(jobs)(assert(DecisionRunGate.binds(present(open(w)), w.runId, w.snapshot)))
    }
  }

  test("Q-3: the repeated-job check precedes the value checks, whatever else the outcome holds") {
    val w = written("outcome-repeated-job-first")
    Files.write(
      w.outcomePath,
      render(outcomeTree(w.runId, w.snapshot, sha256(w.completionBytes)).map { case (k, v) =>
        if (k == "jobs") k -> WireValue.WArray(repeatedJobs)
        else if (k == "outcome") k -> WireValue.WString("FAILED")
        else k -> v
      })
    )
    open(w) match {
      case DecisionRunRead.NotStrict(DecisionGateRow.OutcomeRule, _, detail) =>
        assert(detail.contains("not a strict decision-run-outcome-v1 record"), detail)
        assert(!detail.contains("SUCCEEDED"), detail)
      case other => fail("expected not strict by the outcome rule, got " + other)
    }
  }

  test("the outcome rule reads no other member: a REAL_SAMPLE_DERIVED class and any detail pass") {
    val w = written("outcome-other-members")
    rewriteOutcome(w)(fields =>
      set("decisionRunCompletionSha256", WireValue.WString("sha256:" + "0" * 64))(
        set("detail", WireValue.WString("anything"))(
          set("evidenceClass", WireValue.WString("REAL_SAMPLE_DERIVED"))(fields)
        )
      )
    )
    assertResult("REAL_SAMPLE_DERIVED")(present(open(w)).outcomeEvidenceClass)
  }

  // ---- segments (ii) and files (iii) to (v) ---------------------------------------------------------

  test("(ii): a link at a segment is absent; a regular file there is not strict") {
    val w = written("segment-link")
    val decisions = w.at("MatchDecisionJob/output/decisions")
    val moved = w.runDir.resolveSibling("decisions-moved")
    Files.move(decisions, moved)
    Files.createSymbolicLink(decisions, moved)
    val p = present(open(w))
    absentBy(p, partPath(0), DecisionGateRow.SegmentRead)
    absentBy(p, partPath(1), DecisionGateRow.SegmentRead)
    assert(!DecisionRunGate.binds(p, w.runId, w.snapshot))
    val r = written("segment-regular")
    val seg = r.at("MatchDecisionJob/output/decisions")
    DecisionRunFixture.deleteTree(seg)
    Files.write(seg, Array[Byte](1))
    notStrict(open(r), DecisionGateRow.SegmentRead, "MatchDecisionJob/output/decisions")
  }

  test("(ii): a missing segment is absent, at the first segment whose read finds no name") {
    val w = written("segment-missing")
    DecisionRunFixture.deleteTree(w.at("MatchDecisionJob"))
    val p = present(open(w))
    fileResult(p, partPath(0)) match {
      case a: DecisionListedRead.Absent => assertResult("MatchDecisionJob")(a.at)
      case other                        => fail(other.toString)
    }
  }

  test("(iii): a missing file or a link at it is absent; a directory at it is not strict") {
    val w = written("file-missing")
    Files.delete(w.at(partPath(1)))
    absentBy(present(open(w)), partPath(1), DecisionGateRow.FileFirstRead)
    val l = written("file-link")
    val elsewhere = l.runDir.resolveSibling("part-elsewhere")
    Files.copy(l.at(partPath(0)), elsewhere)
    replaceWithLinkTo(l.at(partPath(0)), elsewhere)
    val p = present(open(l))
    absentBy(p, partPath(0), DecisionGateRow.FileFirstRead)
    assert(!DecisionRunGate.binds(p, l.runId, l.snapshot))
    val d = written("file-directory")
    replaceWithDirectory(d.at(partPath(1)))
    notStrict(open(d), DecisionGateRow.FileFirstRead, partPath(1))
  }

  test("byte bound on a listed file: exactly the bound is present; one byte more is not strict") {
    val big = partBytes(Vector.fill(40)(decisionLine(3)))
    val w = written("file-bound", Vector(big))
    val bound =
      math.max(big.length.toLong, math.max(w.completionBytes.length, Files.size(w.outcomePath)))
    assertResult(big.length.toLong)(bound)
    assert(DecisionRunGate.binds(open(w, bound), w.runId, w.snapshot))
    Files.write(w.at(partPath(0)), big :+ 0x0a.toByte)
    notStrict(open(w, bound), DecisionGateRow.FileChannelRead, partPath(0))
  }

  test("one case at the real GB: a file of exactly 67,108,864 bytes is present; GB + 1 is not") {
    assertResult(67108864L)(DecisionRunGate.ByteBound)
    val w = written("real-gb", Vector(Array.emptyByteArray))
    val gb = new Array[Byte](DecisionRunGate.ByteBound.toInt)
    java.util.Arrays.fill(gb, 'x'.toByte)
    Files.write(w.at(partPath(0)), gb)
    val listed = DcListedFile(partPath(0), gb.length.toLong, sha256(gb))
    val dc = ok(
      DecisionRunCompletion.create(
        w.completion.runId,
        w.completion.snapshot,
        w.completion.decisionPolicyVersion,
        w.completion.evidenceClass,
        Vector(listed),
        w.completion.candidate,
        w.completion.upstreams,
        1L,
        w.completion.producer,
        w.completion.jobs
      )
    )
    val v = rewriteCompletion(w, dc)
    val p = present(open(v))
    assertResult(gb.length.toLong)(
      fileResult(p, partPath(0)).asInstanceOf[DecisionListedRead.Present].length
    )
    assert(DecisionRunGate.binds(p, v.runId, v.snapshot))
    val out = Files.newOutputStream(v.at(partPath(0)), java.nio.file.StandardOpenOption.APPEND)
    try out.write('x'.toInt)
    finally out.close()
    notStrict(open(v), DecisionGateRow.FileChannelRead, partPath(0))
  }

  test("identity: two listed paths that are hard links to one file are not strict at the later") {
    val w = written("hard-links")
    Files.delete(w.at(partPath(1)))
    Files.createLink(w.at(partPath(1)), w.at(partPath(0)))
    val bytes = Files.readAllBytes(w.at(partPath(0)))
    val dc = ok(
      DecisionRunCompletion.create(
        w.completion.runId,
        w.completion.snapshot,
        w.completion.decisionPolicyVersion,
        w.completion.evidenceClass,
        w.paths.map(p => DcListedFile(p, bytes.length.toLong, sha256(bytes))),
        w.completion.candidate,
        w.completion.upstreams,
        w.completion.records,
        w.completion.producer,
        w.completion.jobs
      )
    )
    notStrict(open(rewriteCompletion(w, dc)), DecisionGateRow.SharedFileKey, partPath(1))
  }

  test("read order: files are read in UnsignedUtf8 path order, whatever Dc's member order") {
    val w = write(fresh("order"), defaultParts, reverseListing = true)
    assertResult(w.paths.reverse)(w.completion.files.map(_.path))
    assertResult(w.paths)(present(open(w)).files.map(_.listed.path))
    replaceWithDirectory(w.at(partPath(0)))
    replaceWithDirectory(w.at(partPath(1)))
    notStrict(open(w), DecisionGateRow.FileFirstRead, partPath(0))
  }

  // ---- BD-3's current state ------------------------------------------------------------------------

  test(
    "BD-3 current state: an unlisted decision part, or no _SUCCESS, is still present and bound"
  ) {
    val w = written("bd3")
    Files.write(
      w.at("MatchDecisionJob/output/decisions/part-r-99999"),
      partBytes(Vector(decisionLine(9)))
    )
    assert(DecisionRunGate.binds(open(w), w.runId, w.snapshot))
    Files.delete(w.at("MatchDecisionJob/output/_SUCCESS"))
    val p = present(open(w))
    assertResult(w.paths)(p.files.map(_.listed.path))
    assert(DecisionRunGate.binds(p, w.runId, w.snapshot))
  }

  // ---- PublicationGate.open ------------------------------------------------------------------------

  test("PublicationGate.open refuses MatchDecisionJob: DECISION_GATE_REQUIRED") {
    val w = written("open-refused")
    assertResult(DecisionRunCompletion.Producer)(DecisionJobNames.Decision)
    val r = PublicationGate.open(
      PipelineTestSupport.localFileSystem,
      PipelineTestSupport.hadoopPath(w.at("MatchDecisionJob/output")),
      DecisionJobNames.Decision,
      w.runId,
      w.snapshot
    )
    assertResult(Some(PublicationRefusal.DecisionGateRequired))(r.left.toOption.map(_.reason))
    assertResult(Some("DECISION_GATE_REQUIRED"))(r.left.toOption.map(_.reason.wire))
  }
}
