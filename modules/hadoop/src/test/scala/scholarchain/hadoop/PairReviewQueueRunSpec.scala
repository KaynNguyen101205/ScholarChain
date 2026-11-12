package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  DecisionRunCompletion,
  PairReviewQueueItem,
  ResolutionWire,
  RunId,
  WireJson,
  WireValue
}
import scholarchain.matching.MatchScoringV1

import DecisionChainFixture.*
import DecisionRunFixture.ok

// The pair review-queue run's write path and reader (work order 5A-HE-J10-3, review 711 F2 and F3;
// JOBS.md, "The pair review-queue run"): a run directory that cannot be created is FAILED
// RUN_DIRECTORY_CREATE_FAILED with nothing created, as in J10 and J11; QUEUE_WRITE_FAILED at each
// write, with the partial state it leaves and `openQueue` refusing it; and `openQueue`'s strict
// completion check, member by member, against a committed queue run. The input is a decision run
// written by the core codecs holding one UNRESOLVED decision of core's function (a near-neutral
// WORK pair), bound for `Rid` and `Snapshot`.
class PairReviewQueueRunSpec extends AnyFunSuite {

  private def exists(p: Path): Boolean = Files.exists(p, LinkOption.NOFOLLOW_LINKS)

  private val QueueRid: RunId = DecisionRunFixture.runId(0x5a0e70L)

  private lazy val decisionRun: DecisionRunFixture.Written = {
    val line = DecisionStep
      .decide(work(), DecisionChainFixture.inputs, Rid)
      .fold(e => fail(e.toString), _.line)
    val w = DecisionRunFixture.write(
      caseDir("queue-run-decision").resolve("run"),
      Vector(DecisionRunFixture.partBytes(Vector(line))),
      run = Rid,
      snapshot = Snapshot,
      candidate = ResolutionChainFixture.candidateEntry,
      upstreamRoles = ResolutionChainFixture.roleEntries
    )
    val dc = ok(
      DecisionRunCompletion.create(
        w.completion.runId,
        w.completion.snapshot,
        MatchScoringV1.PolicyVersion,
        w.completion.evidenceClass,
        w.completion.files,
        w.completion.candidate,
        w.completion.upstreams,
        w.completion.records,
        w.completion.producer,
        w.completion.jobs
      )
    )
    val written = DecisionRunFixture.rewriteCompletion(w, dc)
    assert(DecisionRunGate.binds(DecisionRunGate.openDecisionRun(written.runDir), Rid, Snapshot))
    written
  }

  private def params(runRoot: Path): PairReviewQueueParams =
    PairReviewQueueParams(decisionRun.runDir, Rid, Snapshot, QueueRid, runRoot, BaseCommit)

  private def runDirOf(runRoot: Path): Path =
    runRoot.resolve("snapshot=" + Snapshot).resolve("run=" + QueueRid.value)

  /** The committed queue run every reader case starts from. */
  private lazy val committed: Path = {
    val q = PairReviewQueuePipeline.run(params(caseDir("queue-run-control").resolve("runs")))
    assert(q.outcome == RunOutcome.Succeeded, q.resultLine + " " + q.detail)
    q.runDir.get
  }

  test("the control: one UNRESOLVED decision gives one item, and openQueue opens the run") {
    val items = PairReviewQueuePipeline
      .openQueue(committed, QueueRid, Snapshot)
      .fold(m => fail(m), identity)
    assertResult(1)(items.size)
    assertResult(Rid)(items.head.decisionRunId)
    assertResult(QueueRid)(items.head.provenance.runId)
  }

  // ---- Review 719 finding 1: every decision line names the bound decision run -----------------

  private val OtherRid: RunId = DecisionRunFixture.runId(0x5a0d2aL)

  /** A decision run whose Dc and outcome name `OtherRid` and whose lines are `lines`, with Dc
    * naming `match-scoring-v1`; it binds for `OtherRid`.
    */
  private def decisionRunNaming(name: String, lines: Vector[Array[Byte]]): Path = {
    val w = DecisionRunFixture.write(
      caseDir(name).resolve("run"),
      Vector(DecisionRunFixture.partBytes(lines)),
      run = OtherRid,
      snapshot = Snapshot,
      candidate = ResolutionChainFixture.candidateEntry,
      upstreamRoles = ResolutionChainFixture.roleEntries
    )
    val dc = ok(
      DecisionRunCompletion.create(
        w.completion.runId,
        w.completion.snapshot,
        MatchScoringV1.PolicyVersion,
        w.completion.evidenceClass,
        w.completion.files,
        w.completion.candidate,
        w.completion.upstreams,
        w.completion.records,
        w.completion.producer,
        w.completion.jobs
      )
    )
    val written = DecisionRunFixture.rewriteCompletion(w, dc)
    assert(
      DecisionRunGate.binds(DecisionRunGate.openDecisionRun(written.runDir), OtherRid, Snapshot)
    )
    written.runDir
  }

  private def lineFor(candidate: scholarchain.domain.MatchCandidate, run: RunId): Array[Byte] =
    DecisionStep
      .decide(candidate, DecisionChainFixture.inputs, run)
      .fold(e => fail(e.toString), _.line)

  test(
    "DECISION_RUN_ID_MISMATCH: a decision line naming another RunId than Dc's; nothing written"
  ) {
    val cases = Vector(
      // Review 719's failure input: Dc names R2 (OtherRid), the line R1 (Rid).
      ("one-line", Vector(lineFor(work(), Rid)), "line 1"),
      // The first line names Dc's RunId, the second another: every line is checked.
      (
        "second-line",
        Vector(lineFor(mentionAt(1), OtherRid), lineFor(work(), Rid)),
        "line 2"
      )
    )
    cases.foreach { case (name, lines, at) =>
      val dir = decisionRunNaming("queue-run-id-mismatch-" + name, lines)
      val root = caseDir("queue-run-id-mismatch-" + name + "-queue").resolve("runs")
      val q = PairReviewQueuePipeline.run(
        PairReviewQueueParams(dir, OtherRid, Snapshot, QueueRid, root, BaseCommit)
      )
      withClue(name + ": " + q.resultLine + " " + q.detail) {
        assertResult(RunOutcome.Refused)(q.outcome)
        assertResult(Some(PairReviewQueuePipeline.Refusal.DecisionRunIdMismatch))(q.refusalCode)
        assertResult("RESULT outcome=REFUSED code=DECISION_RUN_ID_MISMATCH")(q.resultLine)
        assertResult(None)(q.failureReason)
        assertResult(None)(q.runDir)
        assertResult(None)(q.completionSha256)
        assert(q.detail.contains(at), q.detail)
        assert(q.detail.contains(Rid.value), q.detail)
        assert(!exists(root), "nothing may be written")
        assert(!exists(root.getParent.resolve("snapshot=" + Snapshot)))
      }
    }
    // The control: the same decision run shape, with every line naming Dc's RunId, succeeds.
    val dir = decisionRunNaming("queue-run-id-match", Vector(lineFor(work(), OtherRid)))
    val root = caseDir("queue-run-id-match-queue").resolve("runs")
    val q = PairReviewQueuePipeline.run(
      PairReviewQueueParams(dir, OtherRid, Snapshot, QueueRid, root, BaseCommit)
    )
    assertResult(RunOutcome.Succeeded, q.resultLine + " " + q.detail)(q.outcome)
    val items = PairReviewQueuePipeline
      .openQueue(q.runDir.get, QueueRid, Snapshot)
      .fold(m => fail(m), identity)
    assertResult(Vector(OtherRid))(items.map(_.decisionRunId))
  }

  // ---- F2: the run directory and the writes ---------------------------------------------------

  test("RUN_DIRECTORY_CREATE_FAILED: a run root that is a regular file; FAILED, nothing created") {
    val dir = caseDir("queue-run-create-failed")
    val root = dir.resolve("runs")
    val content = "a regular file, not a directory\n".getBytes(StandardCharsets.UTF_8)
    Files.write(root, content)
    val q = PairReviewQueuePipeline.run(params(root))
    withClue(q.resultLine + " " + q.detail) {
      assertResult(RunOutcome.Failed)(q.outcome)
      assertResult(Some(PairReviewQueuePipeline.Failure.RunDirectoryCreateFailed))(q.failureReason)
      assertResult(None)(q.refusalCode)
      assertResult(None)(q.runDir)
      assertResult(None)(q.completionSha256)
      assert(q.detail.startsWith("RUN_DIRECTORY_CREATE_FAILED: "))
      assertResult(
        "RESULT outcome=FAILED code=" + PairReviewQueuePipeline.Failure.RunDirectoryCreateFailed
      )(q.resultLine)
    }
    assert(Files.isRegularFile(root, LinkOption.NOFOLLOW_LINKS))
    assert(java.util.Arrays.equals(content, Files.readAllBytes(root)))
  }

  /** A queue run whose `afterDirectory` seam occupies one name, so that one write fails. */
  private def writeFailed(name: String, occupy: Path => Unit): (PairReviewQueueResult, Path) = {
    val root = caseDir("queue-run-" + name).resolve("runs")
    val q = PairReviewQueuePipeline.runWith(params(root), "UTF-8", occupy)
    withClue(q.resultLine + " " + q.detail) {
      assertResult(RunOutcome.Failed)(q.outcome)
      assertResult(3)(q.outcome.exitCode)
      assert(q.detail.startsWith(PairReviewQueuePipeline.Failure.WriteFailed + ": "))
      assertResult(None)(q.refusalCode)
      // Review 719 finding 2: the reason is set, so the result line names it.
      assertResult(Some(PairReviewQueuePipeline.Failure.WriteFailed))(q.failureReason)
      assertResult("RESULT outcome=FAILED code=QUEUE_WRITE_FAILED")(q.resultLine)
      assertResult(Some(runDirOf(root)))(q.runDir)
      assertResult(None)(q.completionSha256)
    }
    val runDir = q.runDir.get
    // No completion was committed, so the reader refuses the partial run.
    assert(PairReviewQueuePipeline.openQueue(runDir, QueueRid, Snapshot).isLeft)
    (q, runDir)
  }

  private def itemsOf(runDir: Path): Path = runDir.resolve(PairReviewQueuePipeline.ItemsPath)
  private def stagedOf(runDir: Path): Path = runDir.resolve(PairReviewQueuePipeline.StagedName)
  private def completionOf(runDir: Path): Path =
    runDir.resolve(PairReviewQueuePipeline.CompletionName)

  test(
    "QUEUE_WRITE_FAILED at the items file: the run directory, no items of the run, nothing else"
  ) {
    val occupant = "occupant\n".getBytes(StandardCharsets.UTF_8)
    val (_, runDir) = writeFailed(
      "write-items",
      d => {
        Files.createDirectories(itemsOf(d).getParent)
        Files.write(itemsOf(d), occupant)
      }
    )
    assert(java.util.Arrays.equals(occupant, Files.readAllBytes(itemsOf(runDir))))
    assert(!exists(stagedOf(runDir)))
    assert(!exists(completionOf(runDir)))
  }

  test("QUEUE_WRITE_FAILED at the staged completion: the items file is left, no completion") {
    val (_, runDir) = writeFailed("write-staged", d => Files.write(stagedOf(d), Array[Byte](0x0a)))
    val lines = DecisionRunGate.splitLines(Files.readAllBytes(itemsOf(runDir)))
    assertResult(1)(lines.size)
    val item = ok(ResolutionWire.decodeLine(PairReviewQueueItem, lines.head))
    assertResult(QueueRid)(item.provenance.runId)
    assertResult(1L)(Files.size(stagedOf(runDir)))
    assert(!exists(completionOf(runDir)))
  }

  test("QUEUE_WRITE_FAILED at the commit: the items file and the staged completion are left") {
    val (_, runDir) = writeFailed(
      "write-commit",
      d => {
        Files.createDirectory(completionOf(d))
        Files.write(completionOf(d).resolve("occupant"), Array[Byte](0x0a))
      }
    )
    assert(Files.isRegularFile(itemsOf(runDir), LinkOption.NOFOLLOW_LINKS))
    val staged = Files.readAllBytes(stagedOf(runDir))
    val text = new String(staged, StandardCharsets.UTF_8)
    assert(text.contains("\"schemaVersion\":\"pair-review-queue-run-completion-v1\""), text)
    assert(Files.isDirectory(completionOf(runDir), LinkOption.NOFOLLOW_LINKS))
  }

  // ---- F3: openQueue's strict completion check --------------------------------------------------

  private type Fields = Vector[(String, WireValue)]

  private lazy val completionFields: Fields =
    WireJson
      .parse(new String(Files.readAllBytes(completionOf(committed)), StandardCharsets.UTF_8))
      .toOption
      .collect { case WireValue.WObject(f) => f }
      .getOrElse(fail("the queue completion is not a JSON object"))

  private def s(v: String): WireValue = WireValue.WString(v)
  private def n(v: Long): WireValue = WireValue.WNumber(v.toString)

  private def set(name: String, v: WireValue): Fields => Fields =
    _.map { case (k, x) => if (k == name) k -> v else k -> x }

  private def inner(name: String, change: Fields => Fields): Fields => Fields =
    _.map {
      case (k, WireValue.WObject(f)) if k == name => k -> WireValue.WObject(change(f))
      case other                                  => other
    }

  /** A copy of the committed queue run whose completion is `change` of the committed members. */
  private def variant(name: String, change: Fields => Fields): Path = {
    val to = caseDir("queue-open-" + name).resolve("run")
    Files.createDirectories(itemsOf(to).getParent)
    Files.copy(itemsOf(committed), itemsOf(to))
    val text = WireJson.render(WireValue.WObject(change(completionFields))) + "\n"
    Files.write(completionOf(to), text.getBytes(StandardCharsets.UTF_8))
    to
  }

  private def refused(name: String, change: Fields => Fields, fragment: String): Unit =
    PairReviewQueuePipeline.openQueue(variant(name, change), QueueRid, Snapshot) match {
      case Right(_)      => fail(name + ": accepted; expected a refusal naming " + fragment)
      case Left(message) => assert(message.contains(fragment), name + ": " + message)
    }

  test("openQueue: an unchanged copy opens, byte for byte the committed completion") {
    val same = variant("same", identity)
    assert(
      java.util.Arrays.equals(
        Files.readAllBytes(completionOf(committed)),
        Files.readAllBytes(completionOf(same))
      )
    )
    assert(PairReviewQueuePipeline.openQueue(same, QueueRid, Snapshot).isRight)
  }

  test("openQueue: the exact member set, in order") {
    refused("extra-member", _ :+ ("extra" -> s("x")), "members")
    refused("missing-member", _.filterNot(_._1 == "baseCommit"), "members")
    refused("reordered", f => f.drop(1) :+ f.head, "members")
  }

  test("openQueue: schema, RunId, snapshot, producer, policyVersion, evidenceClass, baseCommit") {
    refused("schema", set("schemaVersion", s("pair-review-queue-run-completion-v2")), "schema")
    refused("run-id", set("runId", s(Rid.value)), "another RunId")
    refused("snapshot", set("snapshot", s("another-snapshot")), "another snapshot")
    refused("producer", set("producer", s("MatchDecisionJob")), "producer")
    refused("policy", set("policyVersion", s("match-scoring-v2")), "policyVersion")
    refused("evidence", set("evidenceClass", s("MIXED")), "evidenceClass")
    refused("base-commit", set("baseCommit", s("A" * 40)), "baseCommit")
    refused("base-commit-short", set("baseCommit", s("a" * 39)), "baseCommit")
  }

  test("openQueue: decisionRun: members, RunId, snapshot, runDir and completionSha256") {
    refused("dr-extra", inner("decisionRun", _ :+ ("extra" -> s("x"))), "decisionRun members")
    refused(
      "dr-missing",
      inner("decisionRun", _.filterNot(_._1 == "runDir")),
      "decisionRun members"
    )
    refused("dr-run-id", inner("decisionRun", set("runId", s("not-a-run-id"))), "decisionRun.runId")
    refused(
      "dr-run-id-queue",
      inner("decisionRun", set("runId", s(QueueRid.value))),
      "decisionRun.runId"
    )
    refused(
      "dr-snapshot",
      inner("decisionRun", set("snapshot", s("another-snapshot"))),
      "decisionRun.snapshot"
    )
    refused(
      "dr-run-dir",
      inner("decisionRun", set("runDir", s("relative/run"))),
      "decisionRun.runDir"
    )
    refused(
      "dr-sha",
      inner("decisionRun", set("completionSha256", s("sha256:xyz"))),
      "decisionRun.completionSha256"
    )
    // Another valid decision RunId: every item names the decision run it came from.
    refused(
      "dr-other-run",
      inner("decisionRun", set("runId", s(DecisionRunFixture.runId(0x5a0d1bL).value))),
      "another decision run"
    )
  }

  test("openQueue: records and counts, against the items") {
    refused("records", set("records", n(2L)), "records differs")
    refused("records-text", set("records", s("1")), "records")
    refused("counts-missing", inner("counts", _.dropRight(1)), "counts members")
    refused("counts-extra", inner("counts", _ :+ ("EXTRA" -> n(0L))), "counts members")
    refused("counts-not-count", inner("counts", set("DECISIONS_READ", n(-1L))), "counts members")
    refused(
      "counts-kind",
      inner(
        "counts",
        set("ITEMS_PAIR_CONFLICT", n(1L)).andThen(set("ITEMS_PAIR_UNRESOLVED", n(0L)))
      ),
      "counts differ from the items"
    )
    refused(
      "counts-reason",
      inner(
        "counts",
        set("REASON_IDENTIFIER_CONFLICT", n(1L)).andThen(set("REASON_EVIDENCE_INSUFFICIENT", n(0L)))
      ),
      "counts differ from the items"
    )
    refused(
      "counts-read",
      inner("counts", set("DECISIONS_READ", n(2L))),
      "counts differ from the items"
    )
  }

  // ---- Review 719 finding 3: files, the items file and the items' queue run --------------------

  /** `change` of the one `files` entry's members. */
  private def entry(change: Fields => Fields): Fields => Fields =
    _.map {
      case ("files", WireValue.WArray(Vector(WireValue.WObject(f)))) =>
        "files" -> WireValue.WArray(Vector(WireValue.WObject(change(f))))
      case other => other
    }

  /** A `files` member listing `bytes` exactly as the writer does. */
  private def listing(bytes: Array[Byte]): WireValue =
    WireValue.WArray(
      Vector(
        WireValue.WObject(
          Vector(
            "path" -> s(PairReviewQueuePipeline.ItemsPath),
            "bytes" -> n(bytes.length.toLong),
            "sha256" -> s(DecisionRunGate.sha256Of(bytes))
          )
        )
      )
    )

  /** A copy of the committed queue run whose items file is `bytes`, listed by size and SHA-256 in a
    * completion otherwise the committed one, so that the size and hash checks pass.
    */
  private def relisted(name: String, bytes: Array[Byte]): Path = {
    val to = caseDir("queue-open-" + name).resolve("run")
    Files.createDirectories(itemsOf(to).getParent)
    Files.write(itemsOf(to), bytes)
    val text = WireJson.render(WireValue.WObject(set("files", listing(bytes))(completionFields)))
    Files.write(completionOf(to), (text + "\n").getBytes(StandardCharsets.UTF_8))
    to
  }

  private def refusedItems(name: String, bytes: Array[Byte], fragment: String): Unit =
    PairReviewQueuePipeline.openQueue(relisted(name, bytes), QueueRid, Snapshot) match {
      case Right(_)      => fail(name + ": accepted; expected a refusal naming " + fragment)
      case Left(message) => assert(message.contains(fragment), name + ": " + message)
    }

  private lazy val committedItems: Array[Byte] = Files.readAllBytes(itemsOf(committed))

  test("openQueue: the files shape") {
    val one = completionFields.find(_._1 == "files").get._2
    val theEntry = one match {
      case WireValue.WArray(Vector(e)) => e
      case other                       => fail("files is not one entry: " + other)
    }
    val fragment = "no single items file"
    refused("files-empty", set("files", WireValue.WArray(Vector.empty)), fragment)
    refused("files-two", set("files", WireValue.WArray(Vector(theEntry, theEntry))), fragment)
    refused("files-object", set("files", theEntry), fragment)
    refused("files-entry-extra", entry(_ :+ ("extra" -> s("x"))), fragment)
    refused("files-entry-missing", entry(_.filterNot(_._1 == "sha256")), fragment)
    refused("files-entry-not-object", set("files", WireValue.WArray(Vector(s("x")))), fragment)
  }

  test("openQueue: the listed path") {
    val fragment = "the listed path is not"
    refused(
      "path-other",
      entry(set("path", s("PairReviewQueueJob/output/items/part-00001"))),
      fragment
    )
    refused(
      "path-absolute",
      entry(set("path", s("/" + PairReviewQueuePipeline.ItemsPath))),
      fragment
    )
    refused("path-not-string", entry(set("path", n(0L))), fragment)
  }

  test("openQueue: the items file's size and SHA-256") {
    val size = committedItems.length.toLong
    refused("bytes-more", entry(set("bytes", n(size + 1L))), "another size")
    refused("bytes-less", entry(set("bytes", n(size - 1L))), "another size")
    refused("bytes-text", entry(set("bytes", s(size.toString))), "another size")
    refused("sha-other", entry(set("sha256", s("sha256:" + "0" * 64))), "another SHA-256")
    refused("sha-form", entry(set("sha256", s("0" * 64))), "another SHA-256")
    // The file itself changed under an unchanged listing: one byte flipped, the same size.
    val flipped = committedItems.clone()
    flipped(0) = (flipped(0) ^ 0x01).toByte
    val to = variant("sha-file-flipped", identity)
    Files.write(itemsOf(to), flipped)
    PairReviewQueuePipeline.openQueue(to, QueueRid, Snapshot) match {
      case Right(_)      => fail("a flipped items file opened")
      case Left(message) => assert(message.contains("another SHA-256"), message)
    }
  }

  test("openQueue: a re-listed unchanged items file opens (the relisting control)") {
    val same = relisted("relisted-same", committedItems)
    assert(
      java.util.Arrays.equals(
        Files.readAllBytes(completionOf(committed)),
        Files.readAllBytes(completionOf(same))
      )
    )
    assert(PairReviewQueuePipeline.openQueue(same, QueueRid, Snapshot).isRight)
  }

  test("openQueue: the final LF") {
    assertResult(0x0a.toByte)(committedItems.last)
    refusedItems("lf-missing", committedItems.dropRight(1), "bytes after the last LF")
    refusedItems(
      "lf-trailing",
      committedItems ++ "{}".getBytes(StandardCharsets.UTF_8),
      "bytes after the last LF"
    )
  }

  test("openQueue: line decoding") {
    val fragment = "an item line does not decode"
    refusedItems("decode-empty-object", "{}\n".getBytes(StandardCharsets.UTF_8), fragment)
    refusedItems("decode-not-utf8", Array[Byte](0xff.toByte, 0x0a), fragment)
    refusedItems("decode-blank-line", committedItems ++ Array[Byte](0x0a), fragment)
    // A decodable item followed by one not canonical: a space after its opening brace.
    val spaced = "{ " + new String(committedItems, StandardCharsets.UTF_8).drop(1)
    refusedItems("decode-not-canonical", spaced.getBytes(StandardCharsets.UTF_8), fragment)
  }

  test("openQueue: an item naming another queue run") {
    // The same decision run queued by another queue RunId: identical items but for
    // `provenance.runId`, under this run's completion.
    val otherQueue = DecisionRunFixture.runId(0x5a0e71L)
    val q = PairReviewQueuePipeline.run(
      PairReviewQueueParams(
        decisionRun.runDir,
        Rid,
        Snapshot,
        otherQueue,
        caseDir("queue-run-other-queue").resolve("runs"),
        BaseCommit
      )
    )
    assertResult(RunOutcome.Succeeded, q.resultLine + " " + q.detail)(q.outcome)
    val foreign = Files.readAllBytes(itemsOf(q.runDir.get))
    assert(!java.util.Arrays.equals(committedItems, foreign))
    val item = ok(ResolutionWire.decodeLine(PairReviewQueueItem, foreign.dropRight(1)))
    assertResult(otherQueue)(item.provenance.runId)
    assertResult(Rid)(item.decisionRunId)
    refusedItems("other-queue-run", foreign, "an item names another queue run")
  }
}
