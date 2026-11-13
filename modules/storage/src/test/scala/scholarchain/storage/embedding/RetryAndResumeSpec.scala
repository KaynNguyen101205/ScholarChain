package scholarchain.storage.embedding

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import EmbeddingTestSupport._
import LogicalIndex._

class RetryAndResumeSpec extends AnyFunSuite {

  private val fpA = fingerprint("fake-hash-a")
  private val fpB = fingerprint("fake-hash-b")

  private def papers(n: Int): Vector[EmbeddingWorkUnit] =
    (1 to n).toVector.map(i =>
      unit(PaperAbstract, "work:W" + i, "Synthetic summary of work W" + i + ".")
    )

  private def queueItems(dir: java.nio.file.Path, n: Int): Vector[QueueItem] =
    new ManifestQueue(dir, runId(n).value).items(PaperAbstract)

  test("a transient failure that later succeeds is retried within the bound") {
    withState { dir =>
      val provider = new FakeProvider(fpA, transientFailuresFirst = 1)
      val report =
        right(new EmbeddingIngestion(dir).run(runId(1), papers(3), Map(PaperAbstract -> provider)))
      assert(report.success && report.exitCode == 0)
      val c = report.overall
      assert(c.embeddingCalls == 6, "units are counted once per attempt")
      assert(c.vectorsWritten == 3 && c.rejected == 0)
      val items = queueItems(dir, 1)
      assert(items.forall(i => i.state == QueueState.Succeeded && i.attempts == 2))
      assert(items.forall(_.failures.map(_.code) == Vector("provider-transient")))
    }
  }

  test("a transient failure that never clears stops at the retry limit and is not successful") {
    withState { dir =>
      val units = papers(3)
      val bad = units(1).text
      val provider = new FakeProvider(fpA, maxBatchSize = 1, transientTexts = Set(bad))
      val bounds = IngestionBounds.Default.copy(maxAttempts = 3)
      val report = right(
        new EmbeddingIngestion(dir, bounds).run(runId(1), units, Map(PaperAbstract -> provider))
      )
      assert(provider.textsSent.count(_ == bad) == 3)
      assert(report.rejections.size == 1)
      val rej = report.rejections.head
      assert(!rej.permanent && rej.attempts == 3 && rej.code == "provider-transient")
      assert(rej.detail.contains("retry limit 3 reached"))
      val item = queueItems(dir, 1).find(_.vectorKey == right(units(1).vectorKey)).get
      assert(item.state == QueueState.FailedRetryable && item.attempts == 3 && !item.runnable)
      assert(item.failures.size == 3)
      val gid = GenerationId(PaperAbstract, fpA.id)
      val store = new LocalGenerationStore(dir)
      assert(!Files.exists(store.vectorPath(gid, right(units(1).vectorKey))))
      assert(store.selected(PaperAbstract).isEmpty, "an incomplete generation is never selected")
      assert(!store.info(gid).get.selectable)
      assert(report.exitCode == ExitCodes.CompletedWithRejections)
    }
  }

  test("a permanent failure takes one attempt, is never marked successful and is not retried") {
    withState { dir =>
      val units = papers(2)
      val bad = units(0).text
      val provider = new FakeProvider(fpA, maxBatchSize = 1, permanentTexts = Set(bad))
      val report =
        right(new EmbeddingIngestion(dir).run(runId(1), units, Map(PaperAbstract -> provider)))
      val rej = report.rejections.head
      assert(rej.permanent && rej.attempts == 1 && rej.code == "provider-permanent")
      assert(provider.textsSent.count(_ == bad) == 1)
      val item = queueItems(dir, 1).find(_.vectorKey == right(units(0).vectorKey)).get
      assert(item.state == QueueState.FailedPermanent)
      // Re-invoking the same run does not retry it and still reports it.
      val again = new FakeProvider(fpA)
      val resumed =
        right(new EmbeddingIngestion(dir).run(runId(1), units, Map(PaperAbstract -> again)))
      assert(again.calls == 0)
      assert(resumed.rejections.map(_.code) == Vector("provider-permanent"))
      assert(resumed.overall.reusedVectors == 1)
      assert(!resumed.success)
    }
  }

  test(
    "provider exceptions are transient; a wrong vector count is a permanent contract violation"
  ) {
    withState { dir =>
      val throwing = new FakeProvider(fpA, throwOnCall = Some(1))
      val ok =
        right(new EmbeddingIngestion(dir).run(runId(1), papers(2), Map(PaperAbstract -> throwing)))
      assert(ok.success && ok.overall.embeddingCalls == 4)
      val wrong = new FakeProvider(fpB, wrongCount = true)
      val bad =
        right(new EmbeddingIngestion(dir).run(runId(2), papers(2), Map(PaperAbstract -> wrong)))
      assert(bad.rejections.map(_.code).distinct == Vector("provider-contract-violation"))
      assert(bad.rejections.forall(r => r.permanent && r.attempts == 1))
    }
  }

  test("non-finite and all-zero provider vectors are permanent rejections") {
    withState { dir =>
      val units = papers(3)
      val provider =
        new FakeProvider(fpA, nanTexts = Set(units(0).text), zeroTexts = Set(units(1).text))
      val report =
        right(new EmbeddingIngestion(dir).run(runId(1), units, Map(PaperAbstract -> provider)))
      assert(report.rejections.map(_.code).toSet == Set("non-finite-value", "zero-vector-cosine"))
      assert(report.rejections.forall(r => r.permanent && r.attempts == 1))
      assert(report.overall.vectorsWritten == 1)
    }
  }

  test(
    "a failed rebuild keeps the previous selection and leaves the failed generation unselectable"
  ) {
    withState { dir =>
      val units = papers(3)
      val store = new LocalGenerationStore(dir)
      right(new EmbeddingIngestion(dir).run(runId(1), units, allWith(fpA)))
      val before = store.selected(PaperAbstract)
      val failing = new FakeProvider(fpB, maxBatchSize = 1, permanentTexts = Set(units(2).text))
      val report =
        right(new EmbeddingIngestion(dir).run(runId(2), units, Map(PaperAbstract -> failing)))
      assert(report.index(PaperAbstract).counts.generationsCreated == 1)
      assert(report.index(PaperAbstract).counts.vectorsWritten == 2)
      assert(report.index(PaperAbstract).outcome.isInstanceOf[CommitOutcome.Blocked])
      assert(store.selected(PaperAbstract) == before)
      val failed = store.info(GenerationId(PaperAbstract, fpB.id)).get
      assert(!failed.selectable && failed.lastValidation.exists(!_.passed))
      assert(store.select(GenerationId(PaperAbstract, fpB.id), "manual").isLeft)
      // Queries still use the previous generation and model.
      val q = FakeProvider.vector(fpA, units(0).text, 8)
      assert(
        right(LocalVectorQuery.query(dir, PaperAbstract, q, fpA, 1)).head.vectorKey == right(
          units(0).vectorKey
        )
      )
      // A repaired provider completes the same generation, reusing the two written vectors.
      val fixed = new FakeProvider(fpB)
      val repaired =
        right(new EmbeddingIngestion(dir).run(runId(3), units, Map(PaperAbstract -> fixed)))
      assert(repaired.success)
      assert(repaired.overall.reusedVectors == 2 && repaired.overall.embeddingCalls == 1)
      assert(
        store.selected(PaperAbstract).map(_.generationId) == Some(
          GenerationId(PaperAbstract, fpB.id)
        )
      )
    }
  }

  test(
    "an interrupted run resumes: stale items return to pending with attempts kept; none re-embedded"
  ) {
    withState { dir =>
      val units = papers(6)
      val crashing = new FakeProvider(fpA, maxBatchSize = 2, interruptOnCall = Some(2))
      intercept[InterruptedException](
        new EmbeddingIngestion(dir).run(runId(1), units, Map(PaperAbstract -> crashing))
      )
      val states = queueItems(dir, 1).groupBy(_.state).map { case (s, xs) => s -> xs.size }
      assert(
        states == Map(
          QueueState.Succeeded -> 2,
          QueueState.InProgress -> 2,
          QueueState.Pending -> 2
        )
      )
      val succeededBefore =
        queueItems(dir, 1).filter(_.state == QueueState.Succeeded).map(_.vectorKey).toSet
      val interrupted = queueItems(dir, 1).filter(_.state == QueueState.InProgress)
      assert(interrupted.forall(_.attempts == 1))

      val resumedProvider = new FakeProvider(fpA, maxBatchSize = 2)
      val report = right(
        new EmbeddingIngestion(dir).run(runId(1), units, Map(PaperAbstract -> resumedProvider))
      )
      assert(report.success)
      val c = report.overall
      assert(c.reusedVectors == 2 && c.embeddingCalls == 4 && c.vectorsWritten == 4)
      val sentKeys = units
        .filter(u => resumedProvider.textsSent.contains(u.text))
        .map(u => right(u.vectorKey))
        .toSet
      assert(sentKeys.intersect(succeededBefore).isEmpty, "succeeded items are never re-embedded")
      val after = queueItems(dir, 1).map(i => i.vectorKey -> i).toMap
      interrupted.foreach(i => assert(after(i.vectorKey).attempts == 2))
      assert(after.values.forall(_.state == QueueState.Succeeded))
      val events = LocalEventLog.read(dir, runId(1).value)._1.map(_("eventType").str)
      assert(events.contains("run-resumed") && events.contains("stale-in-progress-requeued"))
      val gid = GenerationId(PaperAbstract, fpA.id)
      assert(new LocalGenerationStore(dir).live(gid).entries.size == 6)
    }
  }

  test("resuming a run ID with different input is refused before any write") {
    withState { dir =>
      right(new EmbeddingIngestion(dir).run(runId(1), papers(2), allWith(fpA)))
      new EmbeddingIngestion(dir).run(runId(1), papers(3), allWith(fpA)) match {
        case Left(r: IngestionRefusal.RunInputMismatch) => assert(r.exitCode == ExitCodes.Refused)
        case other                                      => fail("expected a refusal, got " + other)
      }
      new EmbeddingIngestion(dir).run(runId(1), papers(2), allWith(fpB)) match {
        case Left(_: IngestionRefusal.RunInputMismatch) => ()
        case other                                      => fail("expected a refusal, got " + other)
      }
    }
  }
}
