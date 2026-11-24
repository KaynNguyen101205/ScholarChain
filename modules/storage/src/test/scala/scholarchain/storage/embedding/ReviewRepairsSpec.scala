package scholarchain.storage.embedding

// Feature tests for the P8-S2 repairs of code-review P8-CR1 findings F1, F2, F3, F4 and F7. Work
// order P8-S9 (P8-L2) replaced the pinned F2 limitation and F3 decision with tests of the PB1
// metadata-only update and the PB2 failure isolation (F3 stays as the tested fallback), and F1(b)
// now observes the switch pre-check (no fpB generation, nothing embedded).

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, StandardOpenOption}

import org.scalatest.funsuite.AnyFunSuite

import EmbeddingTestSupport._
import LogicalIndex._

class ReviewRepairsSpec extends AnyFunSuite {

  private val fpA = fingerprint("fake-hash-a")
  private val fpB = fingerprint("fake-hash-b")

  private val r1 = unit(ResearcherProfile, "researcher:R1", "Synthetic R1.")
  private val r2v1 = unit(ResearcherProfile, "researcher:R2", "Synthetic R2, first revision.")
  private val r2v2 = unit(ResearcherProfile, "researcher:R2", "Synthetic R2, second revision.")

  private def genA = GenerationId(ResearcherProfile, fpA.id)
  private def genB = GenerationId(ResearcherProfile, fpB.id)

  private def keys(store: LocalGenerationStore, id: GenerationId): Set[String] =
    store.live(id).entries.map(_.vectorKey).toSet

  private def blockedCode(o: CommitOutcome): Option[String] = o match {
    case b: CommitOutcome.Blocked => Some(b.code)
    case _                        => None
  }

  // ---- F1: a switch of selection starts from what is being served ---------------------------

  test("F1(a): switching back with partial input does not serve a superseded revision") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      right(new EmbeddingIngestion(dir).run(runId(1), Vector(r1, r2v1), allWith(fpA)))
      right(new EmbeddingIngestion(dir).run(runId(2), Vector(r1, r2v2), allWith(fpB)))
      assert(store.selected(ResearcherProfile).map(_.generationId) == Some(genB))
      val bLiveBefore = Files.readAllBytes(
        dir.resolve("indexes/" + ResearcherProfile.name + "/generations/" + fpB.id + "/live.json")
      )
      val aLiveBefore = store.live(genA)

      val provider = new FakeProvider(fpA)
      val report = right(
        new EmbeddingIngestion(dir).run(runId(3), Vector(r1), Map(ResearcherProfile -> provider))
      )
      val ri = report.index(ResearcherProfile)
      assert(blockedCode(ri.outcome) == Some(CommitOutcome.BlockCode.IncompleteRelativeToSelected))
      assert(ri.outcome.problems.exists(_.contains(r2v1.contentRevision)), ri.outcome.problems)
      assert(!report.success && report.exitCode == ExitCodes.CompletedWithRejections)
      assert(ri.counts.selectedGenerationChanged == 0 && ri.counts.embeddingCalls == 0)
      assert(ri.selectedBefore == Some(genB.value) && ri.selectedAfter == Some(genB.value))
      assert(
        report
          .toJson("indexes")
          .arr
          .find(_("logicalIndex").str == ResearcherProfile.name)
          .map(_("outcomeCode").str)
          .contains("incomplete-relative-to-selected")
      )

      // The selection, B's live set and A's committed live set are unchanged.
      assert(store.selected(ResearcherProfile).map(_.generationId) == Some(genB))
      assert(store.selected(ResearcherProfile).map(_.selectedByRunId) == Some(runId(2).value))
      val bLiveAfter = Files.readAllBytes(
        dir.resolve("indexes/" + ResearcherProfile.name + "/generations/" + fpB.id + "/live.json")
      )
      assert(bLiveAfter.sameElements(bLiveBefore))
      assert(store.live(genA) == aLiveBefore)
      assert(store.info(genA).flatMap(_.lastValidation).exists(!_.passed))
      assert(store.select(genA, runId(3).value).isLeft, "A is refused after its failed validation")

      // Queries keep serving R2 at revision 2.
      val q = FakeProvider.vector(fpB, r2v2.text, 8)
      val hits = right(LocalVectorQuery.query(dir, ResearcherProfile, q, fpB, 10))
      assert(hits.map(_.vectorKey).toSet == Set(right(r1.vectorKey), right(r2v2.vectorKey)))
      assert(
        right(LocalVectorQuery.query(dir, ResearcherProfile, q, fpA, 10).swap).code ==
          "fingerprint-mismatch"
      )
      val events = LocalEventLog.read(dir, runId(3).value)._1
      assert(
        events.exists(e =>
          e("eventType").str == "generation-validation-failed" &&
            e("detail").str.startsWith("incomplete-relative-to-selected")
        )
      )
      assert(!events.exists(_("eventType").str == "generation-selected"))
    }
  }

  test("F1(b): selecting a new model with partial input keeps every served chunk retrievable") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      right(new EmbeddingIngestion(dir).run(runId(1), Vector(r1, r2v1), allWith(fpA)))
      val report = right(new EmbeddingIngestion(dir).run(runId(2), Vector(r1), allWith(fpB)))
      val ri = report.index(ResearcherProfile)
      assert(blockedCode(ri.outcome) == Some(CommitOutcome.BlockCode.IncompleteRelativeToSelected))
      assert(ri.outcome.problems.exists(_.contains("missing from the candidate")))
      assert(report.exitCode == ExitCodes.CompletedWithRejections)
      assert(ri.counts.selectedGenerationChanged == 0)
      // P8-L2 switch pre-check: the switch is blocked before embedding, so no fpB generation is
      // created and nothing is embedded or written (P8-L1: generationsCreated 1, vectorsWritten 1).
      assert(ri.counts.generationsCreated == 0 && ri.counts.vectorsWritten == 0)
      assert(ri.counts.embeddingCalls == 0)
      assert(ri.counts.absentFromInput == 1 && ri.absentFromInput == Vector(r2v1.logicalChunk))

      assert(store.selected(ResearcherProfile).map(_.generationId) == Some(genA))
      assert(keys(store, genA) == Set(right(r1.vectorKey), right(r2v1.vectorKey)))
      // P8-L1: fpB existed, not selectable, with a failed validation. Now it is never created.
      assert(store.info(genB).isEmpty)
      assert(
        !Files.exists(dir.resolve("indexes/" + ResearcherProfile.name + "/generations/" + fpB.id))
      )
      assert(store.live(genB) == LiveSet.empty)
      val q = FakeProvider.vector(fpA, r2v1.text, 8)
      val hits = right(LocalVectorQuery.query(dir, ResearcherProfile, q, fpA, 10))
      assert(hits.head.vectorKey == right(r2v1.vectorKey))
    }
  }

  test("F1 positive: a full-input switch selects, embedding only the new revision") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      right(new EmbeddingIngestion(dir).run(runId(1), Vector(r1, r2v1), allWith(fpA)))
      right(new EmbeddingIngestion(dir).run(runId(2), Vector(r1, r2v2), allWith(fpB)))
      // A partial switch back is blocked first (F1(a)); the full switch then succeeds.
      right(new EmbeddingIngestion(dir).run(runId(3), Vector(r1), allWith(fpA)))
      val provider = new FakeProvider(fpA)
      val report = right(
        new EmbeddingIngestion(dir)
          .run(runId(4), Vector(r1, r2v2), Map(ResearcherProfile -> provider))
      )
      assert(report.success, report.render)
      val c = report.index(ResearcherProfile).counts
      assert(report.index(ResearcherProfile).outcome == CommitOutcome.Selected)
      assert(c.selectedGenerationChanged == 1 && c.generationsCreated == 0)
      assert(c.embeddingCalls == 1 && c.reusedVectors == 1 && c.revisionsRetired == 1)
      assert(provider.textsSent == Vector(r2v2.text))
      assert(store.selected(ResearcherProfile).map(_.generationId) == Some(genA))
      assert(keys(store, genA) == Set(right(r1.vectorKey), right(r2v2.vectorKey)))
      assert(store.live(genA).retired.map(_.vectorKey) == Vector(right(r2v1.vectorKey)))
      assert(store.info(genA).flatMap(_.lastValidation).exists(_.passed))
      assert(store.verify(genA).ok)
    }
  }

  test("F1 positive: a switch whose input adds chunks and revises one selects") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      val r3 = unit(ResearcherProfile, "researcher:R3", "Synthetic R3.")
      right(new EmbeddingIngestion(dir).run(runId(1), Vector(r1, r2v1), allWith(fpA)))
      val report =
        right(new EmbeddingIngestion(dir).run(runId(2), Vector(r1, r2v2, r3), allWith(fpB)))
      assert(report.success, report.render)
      assert(report.index(ResearcherProfile).outcome == CommitOutcome.Selected)
      assert(store.selected(ResearcherProfile).map(_.generationId) == Some(genB))
      assert(
        keys(store, genB) ==
          Set(right(r1.vectorKey), right(r2v2.vectorKey), right(r3.vectorKey))
      )
    }
  }

  // ---- PB1 (formerly the F2 pinned limitation): metadata-only update ------------------------

  test("PB1 (replaces F2 pinned limitation): a metadata-only change is recorded with 0 calls") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      right(new EmbeddingIngestion(dir).run(runId(1), Vector(r1), allWith(fpA)))
      val vectorFile = store.vectorPath(genA, right(r1.vectorKey))
      val vectorBytes = Files.readAllBytes(vectorFile)
      val changed = r1.copy(sourcePointer = "synthetic-fixture:moved")
      assert(right(changed.vectorKey) == right(r1.vectorKey), "the key does not see metadata")
      val provider = new FakeProvider(fpA)
      val report = right(
        new EmbeddingIngestion(dir)
          .run(runId(2), Vector(changed), Map(ResearcherProfile -> provider))
      )
      assert(report.success && report.exitCode == ExitCodes.Success)
      val c = report.index(ResearcherProfile).counts
      // P8-L1 (F2): alreadyCurrent 1, outcome UNCHANGED, and run 1's metadata kept being served.
      assert(c.alreadyCurrent == 0 && c.metadataUpdated == 1)
      assert(c.embeddingCalls == 0 && c.vectorsWritten == 0 && c.reusedVectors == 0)
      assert(report.index(ResearcherProfile).outcome == CommitOutcome.LiveSetUpdated)
      assert(provider.calls == 0)
      // The vector file is never rewritten: it keeps run 1's bytes and metadata.
      assert(Files.readAllBytes(vectorFile).sameElements(vectorBytes))
      val stored = store.readVector(genA, right(r1.vectorKey)).get
      assert(stored.metadata.str("sourcePointer") == Some(r1.sourcePointer))
      assert(stored.metadata.str("runId") == Some(runId(1).value))
      // The live entry references a metadata record, and the served chunk carries its metadata.
      val entry = store.live(genA).entries.head
      assert(entry.metadataRecord.isDefined)
      val served = store.readLive(genA, entry).get
      assert(served.metadata.str("sourcePointer") == Some(changed.sourcePointer))
      assert(served.metadata.str("runId") == Some(runId(2).value))
      assert(served.values == stored.values)
      assert(store.verify(genA).ok)
    }
  }

  // ---- PB2 (formerly the F3 pinned decision): permanent failure isolation -------------------

  private def threePapers = Vector(
    unit(PaperAbstract, "work:W1", "Synthetic W1."),
    unit(PaperAbstract, "work:W2", "Synthetic W2."),
    unit(PaperAbstract, "work:W3", "Synthetic W3.")
  )

  test("PB2 (replaces F3 pinned decision): one bad text in a batch of 3 is isolated per unit") {
    withState { dir =>
      val units = threePapers
      val provider = new FakeProvider(fpA, maxBatchSize = 4, permanentTexts = Set(units(1).text))
      val report =
        right(new EmbeddingIngestion(dir).run(runId(1), units, Map(PaperAbstract -> provider)))
      // P8-L1 (F3): 1 call of 3, 3 rejections with the batch-level detail, attempts 1 each.
      assert(provider.calls == 4 && provider.batchSizes == Vector(3, 1, 1, 1))
      assert(report.rejections.size == 1)
      val r = report.rejections.head
      assert(r.vectorKey == Some(right(units(1).vectorKey)))
      assert(r.logicalDocumentId == Some("work:W2") && r.chunkOrdinal == Some(0))
      assert(r.code == "provider-permanent" && r.permanent && r.attempts == 2)
      assert(r.detail == "simulated unsupported input")
      val c = report.index(PaperAbstract).counts
      assert(c.embeddingCalls == 6 && c.vectorsWritten == 2 && c.rejected == 1)
      assert(blockedCode(report.index(PaperAbstract).outcome) == Some("incomplete"))
      assert(new LocalGenerationStore(dir).selected(PaperAbstract).isEmpty)
      // A single-unit batch names no batch scope; under a new run ID only W2 is sent, once.
      val single = new FakeProvider(fpA, maxBatchSize = 1, permanentTexts = Set(units(1).text))
      val rep2 = right(
        new EmbeddingIngestion(dir).run(runId(2), units, Map(PaperAbstract -> single))
      )
      assert(rep2.rejections.map(_.detail) == Vector("simulated unsupported input"))
      assert(single.textsSent == Vector(units(1).text) && rep2.rejections.head.attempts == 1)
    }
  }

  test("F3 fallback: a unit at maxAttempts is not isolated and keeps the batch-level detail") {
    withState { dir =>
      val units = threePapers
      val provider = new FakeProvider(fpA, maxBatchSize = 4, permanentTexts = Set(units(1).text))
      val report = right(
        new EmbeddingIngestion(dir, IngestionBounds.Default.copy(maxAttempts = 1))
          .run(runId(1), units, Map(PaperAbstract -> provider))
      )
      assert(provider.calls == 1 && provider.batchSizes == Vector(3))
      assert(report.rejections.size == 3)
      assert(
        report.rejections.forall(r =>
          r.code == "provider-permanent" && r.permanent && r.attempts == 1 &&
            r.detail == "batch-level failure applied to all 3 units of the batch: " +
            "simulated unsupported input"
        ),
        report.render
      )
      val items = new ManifestQueue(dir, runId(1).value).items(PaperAbstract)
      assert(items.map(_.state).toSet == Set[QueueState](QueueState.FailedPermanent))
      assert(items.forall(!_.sendAlone))
      assert(blockedCode(report.index(PaperAbstract).outcome) == Some("incomplete"))
    }
  }

  // ---- F4: select refuses a generation whose last validation failed --------------------------

  test("F4: select refuses a never-committed generation and one whose last validation failed") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      val fpC = fingerprint("fake-hash-c")
      val genC = store.create(ResearcherProfile, fpC, runId(9).value).id
      assert(
        store.select(genC, runId(9).value) == Left("generation " + genC + " is not selectable")
      )
      assert(store.select(GenerationId(ResearcherProfile, "efp1-none"), "r").isLeft)

      right(new EmbeddingIngestion(dir).run(runId(1), Vector(r1), allWith(fpA)))
      right(new EmbeddingIngestion(dir).run(runId(2), Vector(r1), allWith(fpB)))
      assert(store.selected(ResearcherProfile).map(_.generationId) == Some(genB))
      // A committed generation A fails its next validation.
      val r1v2 = unit(ResearcherProfile, "researcher:R1", "Synthetic R1, second revision.")
      val failing = new FakeProvider(fpA, permanentTexts = Set(r1v2.text))
      val failed = right(
        new EmbeddingIngestion(dir)
          .run(runId(3), Vector(r1v2), Map(ResearcherProfile -> failing))
      )
      assert(!failed.success)
      val infoA = store.info(genA).get
      assert(infoA.selectable, "A keeps its committed live set")
      assert(infoA.lastValidation.exists(v => !v.passed && v.runId == runId(3).value))
      val selectedBytes =
        Files.readAllBytes(dir.resolve("indexes/" + ResearcherProfile.name + "/selected.json"))
      val refused = store.select(genA, runId(3).value)
      assert(refused.left.toOption.exists(_.contains("last validation")), refused)
      assert(
        Files
          .readAllBytes(dir.resolve("indexes/" + ResearcherProfile.name + "/selected.json"))
          .sameElements(selectedBytes),
        "a refused select writes nothing"
      )
      // A later passing commit makes A selectable again and the run selects it.
      val ok = right(new EmbeddingIngestion(dir).run(runId(4), Vector(r1v2), allWith(fpA)))
      assert(ok.success, ok.render)
      assert(store.selected(ResearcherProfile).map(_.generationId) == Some(genA))
      assert(store.info(genA).flatMap(_.lastValidation).exists(_.passed))
    }
  }

  // ---- F7: torn event-log line ---------------------------------------------------------------

  test("F7: a torn last line never swallows the next event, and sequences never repeat") {
    withState { dir =>
      val rid = runId(1).value
      val log = new LocalEventLog(dir, EventClock.system)
      (1 to 3).foreach(i => log.append(LocalEvent(rid, "test", "e" + i)))
      val f = dir.resolve("events/" + rid + ".jsonl")
      Files.write(
        f,
        "{\"label\":\"LOCAL-ON".getBytes(StandardCharsets.UTF_8),
        StandardOpenOption.APPEND
      )
      // A new process appends after the torn line.
      val after = new LocalEventLog(dir, EventClock.system)
      after.append(LocalEvent(rid, "test", "e4"))
      after.append(LocalEvent(rid, "test", "e5"))
      val (events, skipped) = LocalEventLog.read(dir, rid)
      assert(skipped == 1)
      assert(events.map(_("eventType").str) == Vector("e1", "e2", "e3", "e4", "e5"))
      assert(events.map(_("sequence").num.toLong) == Vector(0L, 1L, 2L, 4L, 5L))
      val text = new String(Files.readAllBytes(f), StandardCharsets.UTF_8)
      assert(text.endsWith("\n") && text.contains("{\"label\":\"LOCAL-ON\n"))

      // A log whose torn line already swallowed an event: numbering continues past the maximum.
      val third = new LocalEventLog(dir, EventClock.system)
      third.append(LocalEvent(rid, "test", "e6"))
      val seqs = LocalEventLog.read(dir, rid)._1.map(_("sequence").num.toLong)
      assert(seqs.distinct == seqs && seqs.last == 6L)
    }
  }

  test("F7: an older log with a swallowed line still gets unique sequence numbers") {
    withState { dir =>
      val rid = runId(2).value
      val f = dir.resolve("events/" + rid + ".jsonl")
      Files.createDirectories(f.getParent)
      // Sequence 1 was torn and sequence 2 was appended onto it (the pre-repair behaviour), so the
      // parsed events are 0 and 3 only: a count-based number would repeat 3.
      def line(n: Int) = "{\"runId\":\"" + rid + "\",\"sequence\":" + n + ",\"eventType\":\"x\"}"
      val content = line(0) + "\n" + "{\"torn" + line(2) + "\n" + line(3) + "\n"
      Files.write(f, content.getBytes(StandardCharsets.UTF_8))
      assert(LocalEventLog.nextSequenceOnDisk(dir, rid) == 4L)
      new LocalEventLog(dir, EventClock.system).append(LocalEvent(rid, "test", "next"))
      val seqs = LocalEventLog.read(dir, rid)._1.map(_("sequence").num.toLong)
      assert(seqs == Vector(0L, 3L, 4L))
    }
  }

  test("F7: an ingestion resumed after a torn line logs every event with unique sequences") {
    withState { dir =>
      val units = Vector(unit(PaperAbstract, "work:W1", "Synthetic W1."))
      right(new EmbeddingIngestion(dir).run(runId(5), units, allWith(fpA)))
      val f = dir.resolve("events/" + runId(5).value + ".jsonl")
      Files.write(f, "{\"torn".getBytes(StandardCharsets.UTF_8), StandardOpenOption.APPEND)
      val before = LocalEventLog.read(dir, runId(5).value)._1.size
      right(new EmbeddingIngestion(dir).run(runId(5), units, allWith(fpA)))
      val (events, skipped) = LocalEventLog.read(dir, runId(5).value)
      assert(skipped == 1)
      val types = events.drop(before).map(_("eventType").str)
      assert(types.head == "run-resumed" && types.last == "run-finished")
      val seqs = events.map(_("sequence").num.toLong)
      assert(seqs.distinct == seqs && seqs == seqs.sorted)
    }
  }
}
