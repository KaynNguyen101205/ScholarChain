package scholarchain.storage.embedding

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, StandardOpenOption}
import java.time.Instant

import org.scalatest.funsuite.AnyFunSuite

import EmbeddingTestSupport._
import LogicalIndex._

class QueueEventsAndBoundsSpec extends AnyFunSuite {

  private val fpA = fingerprint("fake-hash-a")

  private def papers(n: Int): Vector[EmbeddingWorkUnit] =
    (1 to n).toVector.map(i =>
      unit(PaperAbstract, "work:W" + i, "Synthetic summary of work W" + i + ".")
    )

  private def item(key: String, state: QueueState, attempts: Int): QueueItem =
    QueueItem(
      runId(1).value,
      PaperAbstract,
      fpA.id,
      key,
      "work:W1",
      0,
      ContentRevision.of("x"),
      state,
      attempts,
      3,
      reused = false,
      Vector(FailureRecord(attempts, permanent = false, "provider-transient", "simulated"))
    )

  // ---- queue -------------------------------------------------------------------------------

  test("queue items round-trip through atomic writes and leave no temporary files") {
    withState { dir =>
      val q = new ManifestQueue(dir, runId(1).value)
      val i1 = item("chk1:" + "a" * 32, QueueState.Pending, 0)
      q.put(i1)
      q.put(i1.copy(state = QueueState.InProgress, attempts = 1))
      assert(q.get(PaperAbstract, i1.vectorKey).map(_.state) == Some(QueueState.InProgress))
      assert(countFiles(dir, ".tmp") == 0)
      val text = new String(
        Files.readAllBytes(
          dir.resolve(
            "runs/" + runId(1).value + "/queue/paper-abstract-v1/chk1_" + "a" * 32 + ".json"
          )
        ),
        StandardCharsets.UTF_8
      )
      assert(text.contains(LocalPreparation.FileLabel) && !text.contains("recordedAt"))
      val m = RunManifest(
        runId(1).value,
        "sha256:" + "0" * 64,
        IngestionBounds.Default,
        Vector("i" -> "f"),
        6
      )
      q.writeManifest(m)
      assert(q.readManifest().contains(m))
    }
  }

  test("stale in-progress items return to pending with their attempt count kept") {
    withState { dir =>
      val q = new ManifestQueue(dir, runId(1).value)
      val stale = item("chk1:" + "b" * 32, QueueState.InProgress, 2)
      val done = item("chk1:" + "c" * 32, QueueState.Succeeded, 1)
      val failed = item("chk1:" + "d" * 32, QueueState.FailedPermanent, 1)
      Vector(stale, done, failed).foreach(q.put)
      val back = q.requeueStale()
      assert(back.map(_.vectorKey) == Vector(stale.vectorKey))
      assert(q.get(PaperAbstract, stale.vectorKey).contains(stale.copy(state = QueueState.Pending)))
      assert(q.get(PaperAbstract, done.vectorKey).contains(done))
      assert(q.get(PaperAbstract, failed.vectorKey).contains(failed))
    }
  }

  test("runnable and terminal follow the state machine and the retry limit") {
    val k = "chk1:" + "e" * 32
    assert(item(k, QueueState.Pending, 0).runnable)
    assert(item(k, QueueState.FailedRetryable, 2).runnable)
    assert(!item(k, QueueState.FailedRetryable, 3).runnable)
    assert(item(k, QueueState.FailedRetryable, 3).terminal)
    assert(!item(k, QueueState.Succeeded, 1).runnable && item(k, QueueState.Succeeded, 1).terminal)
    assert(!item(k, QueueState.SkippedCurrent, 0).runnable)
    assert(!item(k, QueueState.FailedPermanent, 1).runnable)
    assert(
      !item(k, QueueState.InProgress, 1).runnable && !item(k, QueueState.InProgress, 1).terminal
    )
    assert(
      QueueState.all.map(_.wire) == Vector(
        "PENDING",
        "IN_PROGRESS",
        "SUCCEEDED",
        "SKIPPED_CURRENT",
        "FAILED_RETRYABLE",
        "FAILED_PERMANENT"
      )
    )
  }

  test("the state lock admits one invocation at a time") {
    withState { dir =>
      val held = right(StateLock.acquire(dir))
      try {
        assert(StateLock.acquire(dir).isLeft)
        new EmbeddingIngestion(dir).run(runId(1), papers(1), allWith(fpA)) match {
          case Left(r: IngestionRefusal.StateLocked) => assert(r.exitCode == ExitCodes.Refused)
          case other                                 => fail("expected StateLocked, got " + other)
        }
      } finally held.close()
      assert(right(new EmbeddingIngestion(dir).run(runId(1), papers(1), allWith(fpA))).success)
    }
  }

  // ---- event log ---------------------------------------------------------------------------

  test("every event is labeled LOCAL-ONLY and RunLedger-compatible, with run, stage and counts") {
    withState { dir =>
      val clock = EventClock.fixed(Instant.parse("2026-11-12T00:00:00Z"))
      right(new EmbeddingIngestion(dir, clock = clock).run(runId(1), papers(2), allWith(fpA)))
      right(new EmbeddingIngestion(dir, clock = clock).run(runId(1), papers(2), allWith(fpA)))
      val (events, skipped) = LocalEventLog.read(dir, runId(1).value)
      assert(skipped == 0 && events.nonEmpty)
      assert(
        LocalEventLog.Label == "LOCAL-ONLY, RunLedger-compatible, not the Phase 7 RunLedger contract"
      )
      events.foreach { e =>
        assert(e("label").str == LocalEventLog.Label)
        assert(e("runId").str == runId(1).value)
        assert(e("recordedAt").str == "2026-11-12T00:00:00Z")
        assert(e("stage").str.nonEmpty && e("eventType").str.nonEmpty)
      }
      assert(events.map(_("sequence").num.toInt) == events.indices.toVector)
      val types = events.map(_("eventType").str)
      assert(types.count(_ == "run-finished") == 2 && types.contains("generation-selected"))
      val finished = events.filter(_("eventType").str == "run-finished").head
      assert(finished("counts")("vectorsWritten").num == 2.0)
      assert(
        LocalEventLog.withoutTime(finished).value.keySet == finished.value.keySet.toSet
          .diff(Set("recordedAt"))
      )
    }
  }

  test("a torn last event line is skipped and counted, not fatal") {
    withState { dir =>
      right(new EmbeddingIngestion(dir).run(runId(1), papers(1), allWith(fpA)))
      val f = dir.resolve("events/" + runId(1).value + ".jsonl")
      val n = LocalEventLog.read(dir, runId(1).value)._1.size
      Files.write(
        f,
        "{\"label\":\"LOCAL-ON".getBytes(StandardCharsets.UTF_8),
        StandardOpenOption.APPEND
      )
      val (events, skipped) = LocalEventLog.read(dir, runId(1).value)
      assert(events.size == n && skipped == 1)
    }
  }

  // ---- bounds ------------------------------------------------------------------------------

  test("bounds have documented defaults and fixed ceilings") {
    assert(IngestionBounds.Default == IngestionBounds(10000, 32, 16384, 3))
    assert(IngestionBounds.Default.problems.isEmpty)
    assert(IngestionBounds(0, 32, 16384, 3).problems.nonEmpty)
    assert(IngestionBounds(10000, 501, 16384, 3).problems.nonEmpty)
    assert(IngestionBounds(10000, 32, 1048577, 3).problems.nonEmpty)
    assert(IngestionBounds(10000, 32, 16384, 11).problems.nonEmpty)
  }

  private def refusedWithoutWrites(
      dir: Path,
      result: Either[IngestionRefusal, IngestionReport],
      code: String
  ): Unit = {
    result match {
      case Left(r) => assert(r.code == code && r.exitCode == ExitCodes.Refused)
      case other   => fail("expected refusal " + code + ", got " + other)
    }
    assert(!Files.exists(dir.resolve("runs")) && !Files.exists(dir.resolve("indexes")))
  }

  test(
    "invalid bounds, too many units and missing or invalid providers are refused before writes"
  ) {
    withState { dir =>
      refusedWithoutWrites(
        dir,
        new EmbeddingIngestion(dir, IngestionBounds(0, 1, 1, 1))
          .run(runId(1), papers(1), allWith(fpA)),
        "invalid-bounds"
      )
      refusedWithoutWrites(
        dir,
        new EmbeddingIngestion(dir, IngestionBounds.Default.copy(maxUnitsPerRun = 3))
          .run(runId(1), papers(4), allWith(fpA)),
        "too-many-units"
      )
      refusedWithoutWrites(
        dir,
        new EmbeddingIngestion(dir)
          .run(runId(1), papers(1), Map(ResearcherProfile -> new FakeProvider(fpA))),
        "missing-provider"
      )
      refusedWithoutWrites(
        dir,
        new EmbeddingIngestion(dir).run(runId(1), papers(1), allWith(fpA.copy(dimension = 0))),
        "invalid-provider"
      )
    }
  }

  test("a text over maxTextBytes is rejected without a provider call, and batches stay bounded") {
    withState { dir =>
      val units = papers(10) :+ unit(PaperAbstract, "work:BIG", "x" * 101)
      val provider = new FakeProvider(fpA, maxBatchSize = 4)
      val bounds = IngestionBounds.Default.copy(maxBatchSize = 3, maxTextBytes = 100)
      val report = right(
        new EmbeddingIngestion(dir, bounds).run(runId(1), units, Map(PaperAbstract -> provider))
      )
      assert(report.rejections.map(r => (r.code, r.attempts)) == Vector(("text-too-large", 0)))
      assert(!provider.textsSent.contains("x" * 101))
      assert(provider.batchSizes.forall(_ <= 3) && provider.batchSizes.sum == 10)
      assert(report.index(PaperAbstract).outcome.isInstanceOf[CommitOutcome.Blocked])
      assert(report.exitCode == ExitCodes.CompletedWithRejections)
    }
  }

  test("an index with no input in the run is not touched even when its provider changed") {
    withState { dir =>
      val r1 = unit(ResearcherProfile, "researcher:R1", "Synthetic R1.")
      right(new EmbeddingIngestion(dir).run(runId(1), Vector(r1), allWith(fpA)))
      val before = snapshot(dir, Vector("indexes/researcher-profile-v1/"))
      val report = right(
        new EmbeddingIngestion(dir).run(runId(2), papers(1), allWith(fingerprint("fake-hash-b")))
      )
      assert(report.index(ResearcherProfile).outcome == CommitOutcome.NoInput)
      assert(report.index(ResearcherProfile).counts == IngestionCounts())
      assert(snapshot(dir, Vector("indexes/researcher-profile-v1/")) == before)
    }
  }
}
