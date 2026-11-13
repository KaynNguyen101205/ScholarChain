package scholarchain.adversarial.embedding

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.embedding._

import Emb._

// Work order P8-T1 item 8. Claims attacked (EMBEDDING-LOCAL.md, "Manifest queue state machine" and
// "Bounds"): a transient failure is retried up to maxAttempts attempts per unit and run, counting
// the first; exhaustion is a transient rejection that is never marked successful; a permanent
// failure is never marked successful and, under the P8-L2 PB2 isolation policy (record
// docs/agent-runs/phase-08/p8-l2/001-orchestrator-plan-and-frozen-expectations.md section 3.2),
// a multi-unit batch failure is retried with each unit alone while a single-unit permanent failure
// has exactly 1 attempt; an ordinary exception is a transient failure; batch, text and unit bounds
// hold, and a refused run writes nothing.
class RetryBoundsSpec extends AnyFunSuite with TempDirs {

  private val f = fp()
  private val X = LogicalIndex.ResearcherProfile

  private def transientFirst(n: Int) = scripted(f) { (self, c, texts) =>
    if (c <= n) Left(EmbeddingFailure.Transient("p8t1 injected transient " + c))
    else Right(self.honest(texts))
  }

  test("claim: a transient failure that succeeds within the limit is written, attempts = 3") {
    val run = runId(0x8001)
    val dir = tempDir("retry-ok")
    val p = transientFirst(2)
    val report = ok(ingestion(dir).run(run, manyUnits(X, 1, run), all(p)))
    assert(report.success, report.render)
    assert(p.calls == 3)
    assert(report.overall.embeddingCalls == 3, "counted once per attempt")
    assert(report.overall.vectorsWritten == 1)
    assert(report.rejections.isEmpty)
    val q = queueItems(dir, run, X)
    assert(q.map(_.state) == Vector(QueueState.Succeeded))
    assert(q.head.attempts == 3)
    assert(q.head.failures.size == 2)
    assert(q.head.failures.forall(!_.permanent))
  }

  test("claim: a transient failure that exhausts the limit is a transient rejection, not success") {
    val run = runId(0x8002)
    val dir = tempDir("retry-exhaust")
    val p = transientFirst(3)
    val report = ok(ingestion(dir).run(run, manyUnits(X, 1, run), all(p)))
    assert(!report.success)
    assert(report.exitCode == 2)
    assert(p.calls == 3)
    assert(report.overall.embeddingCalls == 3)
    assert(report.overall.vectorsWritten == 0)
    assert(report.rejections.size == 1)
    val r = report.rejections.head
    assert(!r.permanent)
    assert(r.classification == "transient")
    assert(r.attempts == 3)
    assert(r.code == "provider-transient", r.toString)
    assert(queueItems(dir, run, X).head.state != QueueState.Succeeded)
    assert(allVectorFiles(dir).isEmpty)
    assert(new LocalGenerationStore(dir).selected(X).isEmpty)

    // The limit is per unit and run: invoking the same run again makes no further attempt.
    val p2 = honest(f)
    val again = ok(ingestion(dir).run(run, manyUnits(X, 1, run), all(p2)))
    assert(p2.calls == 0, "attempts at the limit are terminal in this run")
    assert(!again.success)
    // A new run ID starts a fresh attempt budget and succeeds.
    val run2 = runId(0x8003)
    val p3 = honest(f)
    val fresh = ok(ingestion(dir).run(run2, manyUnits(X, 1, run2), all(p3)))
    assert(fresh.success, fresh.render)
    assert(p3.calls == 1)
  }

  // Updated by work order P8-T5 (P8-L2). Before: "a permanent failure has exactly 1 attempt",
  // with each rejection at attempts 1 and 2 texts sent (decision F3). Now pinned to record 001
  // section 3.2 (PB2) and its section 4 expected-change note: a permanent failure of a call with
  // more than one unit is not attributed to any unit; each unit returns to PENDING and is sent
  // alone. With 2 units and every call permanent: 3 calls ([2], [1], [1]), 4 texts, each unit
  // attempts 2, both FAILED_PERMANENT, code provider-permanent.
  test(
    "claim: a permanent failure of a 2-unit batch is isolated per unit (3 calls, 4 texts, " +
      "2 attempts each) and is never marked successful"
  ) {
    val run = runId(0x8004)
    val dir = tempDir("permanent")
    val p = scripted(f) { (_, _, _) => Left(EmbeddingFailure.Permanent("p8t1 injected permanent")) }
    val report = ok(ingestion(dir).run(run, manyUnits(X, 2, run), all(p)))
    assert(!report.success)
    assert(report.rejections.size == 2)
    assert(
      report.rejections.forall(r =>
        r.permanent && r.attempts == 2 && r.code == "provider-permanent"
      ),
      report.render
    )
    assert(queueItems(dir, run, X).forall(_.state == QueueState.FailedPermanent))
    assert(queueItems(dir, run, X).forall(_.attempts == 2))
    assert(report.overall.vectorsWritten == 0)
    assert(p.calls == 3, "one batch call, then each unit alone")
    assert(p.batchSizes == Vector(2, 1, 1), p.batchSizes.toString)
    assert(p.sent.size == 4, "each unit sent once in the batch and once alone")
    assert(report.overall.embeddingCalls == 4)
  }

  // Added by work order P8-T5: the single-unit half of record 001 section 3.2 keeps the old
  // "exactly 1 attempt" claim for a call with one unit.
  test("claim: a permanent failure of a single-unit call has exactly 1 attempt") {
    val run = runId(0x800c)
    val dir = tempDir("permanent-single")
    val p = scripted(f) { (_, _, _) => Left(EmbeddingFailure.Permanent("p8t1 injected permanent")) }
    val report = ok(ingestion(dir).run(run, manyUnits(X, 1, run), all(p)))
    assert(!report.success)
    assert(
      report.rejections.map(r => (r.permanent, r.attempts, r.code, r.detail)) ==
        Vector((true, 1, "provider-permanent", "p8t1 injected permanent")),
      report.render
    )
    assert(p.calls == 1)
    assert(queueItems(dir, run, X).map(_.state) == Vector(QueueState.FailedPermanent))
  }

  test(
    "claim: an ordinary exception from the provider is a transient failure, retried to the limit"
  ) {
    val run = runId(0x8005)
    val dir = tempDir("exception")
    val p = scripted(f) { (_, _, _) => throw new IllegalStateException("p8t1 injected exception") }
    val report = ok(ingestion(dir).run(run, manyUnits(X, 1, run), all(p)))
    assert(p.calls == 3)
    assert(report.rejections.size == 1)
    assert(!report.rejections.head.permanent)
    assert(report.rejections.head.attempts == 3)
    assert(!report.success)
  }

  test("claim: maxAttempts = 1 allows exactly one attempt for a transient failure") {
    val run = runId(0x8006)
    val dir = tempDir("attempts-1")
    val p = transientFirst(1)
    val report = ok(
      ingestion(dir, IngestionBounds.Default.copy(maxAttempts = 1))
        .run(run, manyUnits(X, 1, run), all(p))
    )
    assert(p.calls == 1)
    assert(report.rejections.map(r => (r.permanent, r.attempts)) == Vector((false, 1)))
  }

  test("claim: no provider call carries more than min(bounds, provider) texts") {
    val run = runId(0x8007)
    val units = manyUnits(X, 5, run)
    val d1 = tempDir("batch-2")
    val p1 = honest(f, maxBatchSize = 3)
    ok(ingestion(d1, IngestionBounds.Default.copy(maxBatchSize = 2)).run(run, units, all(p1)))
    assert(p1.batchSizes.forall(_ <= 2), p1.batchSizes.toString)
    assert(p1.sent.size == 5)
    val d2 = tempDir("batch-1")
    val p2 = honest(f, maxBatchSize = 1)
    ok(ingestion(d2).run(run, units, all(p2)))
    assert(p2.batchSizes == Vector.fill(5)(1))
  }

  test(
    "claim: text over maxTextBytes (UTF-8 bytes) is text-too-large with 0 attempts; equal is accepted"
  ) {
    val run = runId(0x8008)
    val dir = tempDir("text-bytes")
    val exact = "é" * 32 // 64 UTF-8 bytes, 32 characters
    val over = "é" * 32 + "a" // 65 bytes
    assert(utf8(exact).length == 64 && utf8(over).length == 65)
    val p = honest(f)
    val units = Vector(unit(X, "adv-exact", exact, run), unit(X, "adv-over", over, run))
    val report =
      ok(ingestion(dir, IngestionBounds.Default.copy(maxTextBytes = 64)).run(run, units, all(p)))
    val rej = report.rejections
    assert(rej.size == 1, report.render)
    assert(rej.head.code == "text-too-large")
    assert(rej.head.attempts == 0)
    assert(rej.head.permanent)
    assert(rej.head.logicalDocumentId == Some("adv-over"))
    assert(p.sent == Vector(exact))
  }

  test("claim: more units than maxUnitsPerRun is refused (exit 3) before any write") {
    val run = runId(0x8009)
    val dir = tempDir("too-many")
    val p = honest(f)
    val r = ingestion(dir, IngestionBounds.Default.copy(maxUnitsPerRun = 3))
      .run(run, manyUnits(X, 4, run), all(p))
    assert(r.left.toOption.map(_.code) == Some("too-many-units"))
    assert(r.left.toOption.map(_.exitCode) == Some(3))
    assert(p.calls == 0)
    assert(files(dir).isEmpty, files(dir).toString)
  }

  test(
    "claim: bounds outside their documented ceilings are refused (invalid-bounds) before any write"
  ) {
    val run = runId(0x800a)
    val bad = Vector(
      IngestionBounds.Default.copy(maxAttempts = 0),
      IngestionBounds.Default.copy(maxAttempts = 11),
      IngestionBounds.Default.copy(maxBatchSize = 501),
      IngestionBounds.Default.copy(maxTextBytes = 1048577),
      IngestionBounds.Default.copy(maxUnitsPerRun = 100001),
      IngestionBounds.Default.copy(maxUnitsPerRun = 0)
    )
    bad.foreach { b =>
      val dir = tempDir("bounds")
      val r = ingestion(dir, b).run(run, manyUnits(X, 1, run), all(honest(f)))
      assert(r.left.toOption.map(_.code) == Some("invalid-bounds"), b.toString)
      assert(files(dir).isEmpty)
    }
    assert(IngestionBounds.Default == IngestionBounds(10000, 32, 16384, 3))
  }

  test("claim: a missing provider for an index with input is refused before any write") {
    val run = runId(0x800b)
    val dir = tempDir("missing-provider")
    val r = ingestion(dir).run(run, corpus(run), Map(X -> honest(f)))
    assert(r.left.toOption.map(_.code) == Some("missing-provider"))
    assert(files(dir).isEmpty)
    assert(!Files.exists(dir.resolve("runs")))
  }
}
