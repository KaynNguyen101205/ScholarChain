package scholarchain.adversarial.embedding

import java.nio.file.Path

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunId
import scholarchain.storage.embedding._

import Emb._
import P8l2._

// Work order P8-T5 (local order P8-L2). Frozen expectations: record 001 section 3.2 (PB2 permanent
// failure isolation within a batch) and section 4, table "PB2", steps 1, 2, 3, 3' and 4. Written
// from that record and the public API before the implementation (order P8-S9, owner
// storage-engineer).
//
// Fixture (synthetic): index paper-abstract-v1 (P), fingerprint fpA, units W1, W2, W3 with logical
// document IDs work:W1..work:W3. The fake fails permanently on any call whose texts include W2's
// text and embeds every other call honestly. Provider maxBatchSize 4, default bounds unless stated.
class Pb2FailureIsolationSpec extends AnyFunSuite with TempDirs {

  private val P = LogicalIndex.PaperAbstract
  private val fpA = fp(modelId = "adv-p8l2-pb2-model-a")
  private val Producer = runId(0xd000)
  private val Reason = "p8t5 injected permanent failure: synthetic text W2 is unembeddable"

  private def w(n: Int): EmbeddingWorkUnit =
    unit(P, s"work:W$n", s"Synthetic P8-L2 PB2 work W$n. Invented abstract for P8-T5.", Producer)
  private val W1 = w(1)
  private val W2 = w(2)
  private val W3 = w(3)
  private val all3 = Vector(W1, W2, W3)

  private def badW2(): ScriptedProvider = scripted(fpA, maxBatchSize = 4) { (self, _, texts) =>
    if (texts.contains(W2.text)) Left(EmbeddingFailure.Permanent(Reason))
    else Right(self.honest(texts))
  }

  private def queueByDoc(dir: Path, run: RunId): Map[String, QueueItem] =
    queueItems(dir, run, P).map(i => i.logicalDocumentId -> i).toMap

  private val run1 = runId(0xd101)

  private final case class AfterStep2(
      dir: Path,
      rep1: IngestionReport,
      p1: ScriptedProvider,
      queue1: Map[String, QueueItem],
      outside1: Map[String, String],
      rep2: IngestionReport,
      p2: ScriptedProvider,
      outside2: Map[String, String]
  )

  /** Steps 1 and 2 of the PB2 table in a fresh state directory. */
  private def steps1and2(tag: String): AfterStep2 = {
    val dir = tempDir(tag)
    val p1 = badW2()
    val rep1 = ok(ingestion(dir).run(run1, all3, all(p1)))
    val queue1 = queueByDoc(dir, run1)
    val outside1 = outsidePerRun(dir)
    val p2 = badW2()
    val rep2 = ok(ingestion(dir).run(run1, all3, all(p2)))
    AfterStep2(dir, rep1, p1, queue1, outside1, rep2, p2, outsidePerRun(dir))
  }

  private lazy val main: AfterStep2 = steps1and2("pb2")

  test(
    "PB2 step 1 (record 001 s4): one bad text in a batch of 3 is isolated: calls 4, batches " +
      "[3,1,1,1], W1 and W3 written, W2 rejected alone, BLOCKED incomplete, exit 2"
  ) {
    val s = main
    val rep = s.rep1
    val c = new Checks
    c.same(s.p1.calls, 4, "provider calls")
    c.same(s.p1.batchSizes, Vector(3, 1, 1, 1), "batch sizes")
    c.same(s.p1.sent.size, 6, "texts sent")
    c.same(s.p1.sent.take(3).toSet, all3.map(_.text).toSet, "texts of the first batch")
    c.same(s.p1.sent.drop(3).sorted, all3.map(_.text).sorted, "texts sent alone")
    countIs(c, rep, "embeddingCalls", 6, P)
    countIs(c, rep, "vectorsWritten", 2, P)
    countIs(c, rep, "rejected", 1, P)
    c.same(rep.rejections.size, 1, "rejection entries")
    rep.rejections.headOption.foreach { r =>
      c.same(r.vectorKey, Some(key(W2)), "rejection vectorKey")
      c.same(r.logicalDocumentId, Some("work:W2"), "rejection logicalDocumentId")
      c.same(r.code, "provider-permanent", "rejection code")
      c.same(r.classification, "permanent", "rejection classification")
      c.same(r.attempts, 2, "rejection attempts")
      c.same(r.detail, Reason, "rejection detail (provider reason, no batch prefix)")
    }
    c.same(s.queue1.get("work:W1").map(_.state), Some(QueueState.Succeeded), "queue W1")
    c.same(s.queue1.get("work:W3").map(_.state), Some(QueueState.Succeeded), "queue W3")
    c.same(s.queue1.get("work:W2").map(_.state), Some(QueueState.FailedPermanent), "queue W2")
    c.same(s.queue1.get("work:W2").map(_.attempts), Some(2), "queue W2 attempts")
    c(s.queue1.values.forall(_.attempts <= IngestionBounds.Default.maxAttempts), "attempt budget")
    c.same(rep.index(P).outcome.wire, "BLOCKED", "outcome")
    c.same(blockedCode(rep.index(P).outcome), Some("incomplete"), "outcome code")
    c.same(new LocalGenerationStore(s.dir).selected(P), None, "selection")
    c.same(rep.exitCode, 2, "exit code")
    c.done(rep.render)
  }

  test(
    "PB2 step 2 (record 001 s4): run 1 again makes 0 calls, W2 stays rejected with attempts 2, " +
      "exit 2, state unchanged"
  ) {
    val s = main
    val rep = s.rep2
    val c = new Checks
    c.same(s.p2.calls, 0, "provider calls")
    c.same(
      rep.rejections.map(r => (r.logicalDocumentId, r.code, r.attempts)),
      Vector(
        (Some("work:W2"), "provider-permanent", 2)
      ),
      "rejections"
    )
    c.same(rep.exitCode, 2, "exit code")
    c.same(diff(s.outside1, s.outside2), Vector.empty[String], "diff after step 1 vs step 2")
    c.done(rep.render)
  }

  test(
    "PB2 step 3 (record 001 s4): a new run with W1, W3 reuses both vectors, 0 calls, SELECTED"
  ) {
    val s = main
    val run2 = runId(0xd102)
    val p = badW2()
    val rep = ok(ingestion(s.dir).run(run2, Vector(W1, W3), all(p)))
    val c = new Checks
    c.same(p.calls, 0, "provider calls")
    countIs(c, rep, "reusedVectors", 2, P)
    countIs(c, rep, "vectorsWritten", 0, P)
    countIs(c, rep, "embeddingCalls", 0, P)
    c.same(rep.index(P).outcome, CommitOutcome.Selected, "outcome")
    c.same(rep.exitCode, 0, "exit code")
    c.same(
      new LocalGenerationStore(s.dir).selected(P).map(_.generationId),
      Some(gid(P, fpA)),
      "selection"
    )
    c.done(rep.render)
  }

  test(
    "PB2 step 3' (record 001 s4): a new run with W1, W2, W3 sends W2 alone once, reuses W1, W3, " +
      "exit 2"
  ) {
    val s = steps1and2("pb2-step3prime")
    val run2b = runId(0xd103)
    val p = badW2()
    val rep = ok(ingestion(s.dir).run(run2b, all3, all(p)))
    val c = new Checks
    c.same(p.calls, 1, "provider calls")
    c.same(p.batchSizes, Vector(1), "batch sizes")
    c.same(p.sent, Vector(W2.text), "texts sent")
    countIs(c, rep, "reusedVectors", 2, P)
    countIs(c, rep, "embeddingCalls", 1, P)
    countIs(c, rep, "vectorsWritten", 0, P)
    c.same(
      rep.rejections.map(r => (r.logicalDocumentId, r.permanent, r.attempts, r.detail)),
      Vector((Some("work:W2"), true, 1, Reason)),
      "rejections"
    )
    c.same(rep.exitCode, 2, "exit code")
    c.done(rep.render)
  }

  test(
    "PB2 step 4 (record 001 s3.2, s4): with maxAttempts 1 a batch failure cannot be isolated: " +
      "calls 1, all 3 FAILED_PERMANENT, attempts 1, batch-level detail (F3 fallback)"
  ) {
    val dir = tempDir("pb2-max1")
    val run = runId(0xd104)
    val p = badW2()
    val rep =
      ok(ingestion(dir, IngestionBounds.Default.copy(maxAttempts = 1)).run(run, all3, all(p)))
    val c = new Checks
    c.same(p.calls, 1, "provider calls")
    c.same(p.batchSizes, Vector(3), "batch sizes")
    c.same(rep.rejections.size, 3, "rejections")
    rep.rejections.foreach { r =>
      val id = r.logicalDocumentId.getOrElse("?")
      c(r.permanent && r.code == "provider-permanent", id + " not provider-permanent: " + r)
      c.same(r.attempts, 1, id + " attempts")
      c(r.detail.contains(Reason) && r.detail != Reason, id + " detail not batch-level: " + r)
      c(r.detail.contains("batch"), id + " detail has no batch scope: " + r.detail)
    }
    c.same(
      queueItems(dir, run, P).map(_.state).toSet,
      Set[QueueState](QueueState.FailedPermanent),
      "queue states"
    )
    c.same(rep.exitCode, 2, "exit code")
    c.done(rep.render)
  }

  test(
    "PB2 (record 001 s3.2): the send-alone mark is durable: after an interruption the resume " +
      "sends every unit alone and W2 fails with the provider reason"
  ) {
    val dir = tempDir("pb2-durable")
    val run = runId(0xd105)
    val first = scripted(fpA, maxBatchSize = 4) { (self, c, texts) =>
      if (c == 2) throw new InterruptedException("p8t5 injected fatal interruption")
      if (texts.contains(W2.text)) Left(EmbeddingFailure.Permanent(Reason))
      else Right(self.honest(texts))
    }
    val c = new Checks
    val interrupted =
      try {
        ingestion(dir).run(run, all3, all(first))
        false
      } catch { case _: InterruptedException => true }
    c(interrupted, "the first invocation was not interrupted at call 2")
    c.same(first.batchSizes, Vector(3, 1), "batch sizes before the interruption")
    val p = badW2()
    val rep = ok(ingestion(dir).run(run, all3, all(p)))
    c.same(p.batchSizes, Vector(1, 1, 1), "resume batch sizes")
    val q = queueByDoc(dir, run)
    c.same(q.get("work:W1").map(_.state), Some(QueueState.Succeeded), "queue W1")
    c.same(q.get("work:W3").map(_.state), Some(QueueState.Succeeded), "queue W3")
    c.same(q.get("work:W2").map(_.state), Some(QueueState.FailedPermanent), "queue W2")
    c(q.values.forall(_.attempts <= IngestionBounds.Default.maxAttempts), "attempt budget")
    c.same(rep.rejections.map(_.detail), Vector(Reason), "rejection detail")
    c.same(rep.exitCode, 2, "exit code")
    c.done(rep.render)
  }

  test(
    "PB2 (record 001 s3.2): the attempt budget is never exceeded: a unit at maxAttempts is not " +
      "isolated"
  ) {
    val dir = tempDir("pb2-budget")
    val run = runId(0xd106)
    val p = scripted(fpA, maxBatchSize = 4) { (self, c, texts) =>
      if (c == 1) Left(EmbeddingFailure.Transient("p8t5 injected transient"))
      else if (texts.contains(W2.text)) Left(EmbeddingFailure.Permanent(Reason))
      else Right(self.honest(texts))
    }
    val rep =
      ok(ingestion(dir, IngestionBounds.Default.copy(maxAttempts = 2)).run(run, all3, all(p)))
    val c = new Checks
    c.same(p.batchSizes, Vector(3, 3), "batch sizes")
    c.same(rep.rejections.size, 3, "rejections")
    c(rep.rejections.forall(r => r.permanent && r.attempts == 2), "rejections: " + rep.rejections)
    c(queueItems(dir, run, P).forall(_.attempts <= 2), "attempt budget")
    c.same(rep.exitCode, 2, "exit code")
    c.done(rep.render)
  }

  test("PB2 (record 001 s3.2): transient failures keep their L1 behaviour, batch retried whole") {
    val dir = tempDir("pb2-transient")
    val run = runId(0xd107)
    val p = scripted(fpA, maxBatchSize = 4) { (self, c, texts) =>
      if (c == 1) Left(EmbeddingFailure.Transient("p8t5 injected transient"))
      else Right(self.honest(texts))
    }
    val rep = ok(ingestion(dir).run(run, all3, all(p)))
    val c = new Checks
    c.same(p.batchSizes, Vector(3, 3), "batch sizes")
    countIs(c, rep, "embeddingCalls", 6, P)
    countIs(c, rep, "vectorsWritten", 3, P)
    c.same(queueItems(dir, run, P).map(_.attempts).toSet, Set(2), "attempts")
    c.same(rep.exitCode, 0, "exit code")
    c.done(rep.render)
  }
}
