package scholarchain.storage.embedding

// Work order P8-S9 (local order P8-L2): module tests of the PB1 metadata-only update, the PB2
// permanent-failure isolation and the switch pre-check, one test per row of record 001 section 4
// (docs/agent-runs/phase-08/p8-l2/001-orchestrator-plan-and-frozen-expectations.md), plus the
// design properties the rows rely on. Synthetic units and the storage-local fake provider only.

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{Provenance, RunId, SourceRef, SourceType, TimeWindow}

import EmbeddingTestSupport._
import LogicalIndex._

class P8l2PoliciesSpec extends AnyFunSuite {

  private val X = ResearcherProfile
  private val P = PaperAbstract
  private val fpA = fingerprint("fake-p8l2-a")
  private val fpB = fingerprint("fake-p8l2-b")
  private val genA = GenerationId(X, fpA.id)
  private val genB = GenerationId(X, fpB.id)

  private def r(n: Int): EmbeddingWorkUnit =
    unit(X, "researcher:L2-R" + n, "Synthetic P8-L2 researcher R" + n + ".")
  private val R1 = r(1)
  private val R2 = r(2)
  private val R3 = r(3)
  private val R1moved = R1.copy(sourcePointer = "synthetic-fixture:L2-R1-moved")

  private def w(n: Int): EmbeddingWorkUnit =
    unit(P, "work:W" + n, "Synthetic P8-L2 work W" + n + ".")
  private val W1 = w(1)
  private val W2 = w(2)
  private val W3 = w(3)
  private val Reason = "simulated unsupported input"

  private def key(u: EmbeddingWorkUnit): String = right(u.vectorKey)

  private def run(
      dir: Path,
      n: Int,
      units: Vector[EmbeddingWorkUnit],
      providers: Map[LogicalIndex, EmbeddingProvider],
      bounds: IngestionBounds = IngestionBounds.Default
  ): IngestionReport = right(new EmbeddingIngestion(dir, bounds).run(runId(n), units, providers))

  /** Every file except the per-run ones (`events/`, `runs/`). */
  private def outsidePerRun(dir: Path): Map[String, Vector[Byte]] =
    snapshot(dir, Vector("")).filterNot { case (k, _) =>
      k.startsWith("events/") || k.startsWith("runs/")
    }

  private def eventTypes(dir: Path, n: Int): Vector[String] =
    LocalEventLog.read(dir, runId(n).value)._1.map(_("eventType").str)

  private def blockedCode(o: CommitOutcome): Option[String] = o match {
    case b: CommitOutcome.Blocked => Some(b.code)
    case _                        => None
  }

  private def hitsA(dir: Path, text: String): Vector[QueryHit] =
    right(LocalVectorQuery.query(dir, X, FakeProvider.vector(fpA, text, 8), fpA, 10))

  private def pointerServed(dir: Path, u: EmbeddingWorkUnit): Option[String] =
    hitsA(dir, u.text).find(_.vectorKey == key(u)).flatMap(_.metadata.str("sourcePointer"))

  private def provenanceOfRun(recordId: String, producer: RunId): Provenance = right(
    Provenance.create(
      "p8l1-synthetic-fixture",
      Vector(right(SourceRef.create(SourceType.ScholarchainDerived, "synthetic-v1", recordId))),
      None,
      producer,
      Some(RenderPolicy),
      None,
      None,
      None
    )
  )

  // ---- PB1, record 001 section 4 rows 1-4 -----------------------------------------------------

  test("PB1 rows 1-4: metadata-only update, replay and a new run, with exact counts and bytes") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      // Row 1.
      val p1 = new FakeProvider(fpA)
      val rep1 = run(dir, 1, Vector(R1, R2), Map(X -> p1))
      assert(p1.calls == 1 && p1.batchSizes == Vector(2))
      val c1 = rep1.index(X).counts
      assert(c1.embeddingCalls == 2 && c1.vectorsWritten == 2)
      assert(rep1.index(X).outcome == CommitOutcome.Selected && rep1.exitCode == 0)
      val r1File = store.vectorPath(genA, key(R1))
      val r1Bytes = Files.readAllBytes(r1File)
      val r1Values = store.readVector(genA, key(R1)).get.values
      val vectorFilesAfter1 =
        snapshot(dir, Vector("indexes/")).keySet.filter(_.contains("/vectors/"))

      // Row 2.
      val p2 = new FakeProvider(fpA)
      val rep2 = run(dir, 2, Vector(R1moved, R2), Map(X -> p2))
      val c2 = rep2.index(X).counts
      assert(p2.calls == 0 && p2.textsSent.isEmpty)
      assert(c2.embeddingCalls == 0 && c2.vectorsWritten == 0 && c2.alreadyCurrent == 1)
      assert(c2.metadataUpdated == 1 && c2.reusedVectors == 0 && c2.revisionsRetired == 0)
      assert(c2.generationsCreated == 0 && c2.selectedGenerationChanged == 0)
      assert(rep2.index(X).outcome == CommitOutcome.LiveSetUpdated && rep2.exitCode == 0)
      assert(rep2.overall.metadataUpdated == 1 && rep2.rejections.isEmpty)
      assert(Files.readAllBytes(r1File).sameElements(r1Bytes), "R1's vector file was rewritten")
      assert(store.readVector(genA, key(R1)).get.values == r1Values)
      assert(
        snapshot(dir, Vector("indexes/")).keySet.filter(_.contains("/vectors/")) ==
          vectorFilesAfter1
      )
      assert(pointerServed(dir, R1moved) == Some(R1moved.sourcePointer))
      assert(pointerServed(dir, R2) == Some(R2.sourcePointer))
      assert(eventTypes(dir, 2).count(_ == "metadata-updated") == 1)
      val after2 = outsidePerRun(dir)

      // Row 3: the same run again.
      val p3 = new FakeProvider(fpA)
      val rep3 = run(dir, 2, Vector(R1moved, R2), Map(X -> p3))
      assert(p3.calls == 0 && rep3.index(X).counts.vectorsWritten == 0 && rep3.exitCode == 0)
      assert(outsidePerRun(dir) == after2)

      // Row 4: a new run ID with the same input.
      val p4 = new FakeProvider(fpA)
      val rep4 = run(dir, 3, Vector(R1moved, R2), Map(X -> p4))
      val c4 = rep4.index(X).counts
      assert(p4.calls == 0 && c4.alreadyCurrent == 2 && c4.metadataUpdated == 0)
      assert(rep4.index(X).outcome == CommitOutcome.Unchanged && rep4.exitCode == 0)
      assert(outsidePerRun(dir) == after2)
      assert(pointerServed(dir, R1moved) == Some(R1moved.sourcePointer))
      assert(store.verify(genA).ok)
    }
  }

  test("PB1: metadataUpdated is the last count, present in JSON when 0, and summed") {
    val pairs = IngestionCounts(metadataUpdated = 3).asPairs
    assert(pairs.last == ("metadataUpdated" -> 3L))
    assert(
      pairs.map(_._1).init == Vector(
        "inputUnits",
        "uniqueUnits",
        "duplicateInputs",
        "alreadyCurrent",
        "embeddingCalls",
        "vectorsWritten",
        "rejected",
        "generationsCreated",
        "selectedGenerationChanged",
        "reusedVectors",
        "revisionsRetired",
        "absentFromInput"
      )
    )
    assert(IngestionCounts().toJson("metadataUpdated").num == 0.0)
    assert(
      (IngestionCounts(metadataUpdated = 1) + IngestionCounts(metadataUpdated =
        2
      )).metadataUpdated == 3
    )
  }

  test("PB1: a change of both run IDs alone is never a metadata-only update") {
    withState { dir =>
      val a = R1.copy(provenance = provenanceOfRun(R1.logicalDocumentId, runId(0x101)))
      val b = R1.copy(provenance = provenanceOfRun(R1.logicalDocumentId, runId(0x102)))
      run(dir, 1, Vector(a, R2), allWith(fpA))
      val before = outsidePerRun(dir)
      val p = new FakeProvider(fpA)
      // Run 2's metadata runId and the unit's Provenance.runId both differ from run 1's.
      val rep = run(dir, 2, Vector(b, R2), Map(X -> p))
      val c = rep.index(X).counts
      assert(p.calls == 0 && c.alreadyCurrent == 2 && c.metadataUpdated == 0)
      assert(rep.index(X).outcome == CommitOutcome.Unchanged && rep.exitCode == 0)
      assert(outsidePerRun(dir) == before)
    }
  }

  test("PB1: each listed non-key field alone is a metadata-only update served by the query") {
    val window = right(TimeWindow.create(2001, 2004))
    val changes
        : Vector[(String, EmbeddingWorkUnit => EmbeddingWorkUnit, VectorMetadata => Boolean)] =
      Vector(
        (
          "sourcePointer",
          _.copy(sourcePointer = "synthetic-fixture:other"),
          _.str("sourcePointer") == Some("synthetic-fixture:other")
        ),
        (
          "researcherIds",
          _.copy(researcherIds = Vector(researcher("L2-x"))),
          _.values.get("researcherIds") ==
            Some(MetadataValue.StrList(Vector(researcher("L2-x").value)))
        ),
        (
          "communityIds",
          _.copy(communityIds = Vector("community-L2")),
          _.values.get("communityIds") == Some(MetadataValue.StrList(Vector("community-L2")))
        ),
        (
          "workIds",
          _.copy(workIds = Vector(work("L2-w"))),
          _.values.get("workIds") == Some(MetadataValue.StrList(Vector(work("L2-w").value)))
        ),
        (
          "topicIds",
          _.copy(topicIds = Vector(topic("L2-t"))),
          _.values.get("topicIds") == Some(MetadataValue.StrList(Vector(topic("L2-t").value)))
        ),
        (
          "institutionIds",
          _.copy(institutionIds = Vector(institution("L2-i"))),
          _.values.get("institutionIds") ==
            Some(MetadataValue.StrList(Vector(institution("L2-i").value)))
        ),
        (
          "timeWindow",
          _.copy(timeWindow = Some(window)),
          m =>
            m.values.get("startYear") == Some(MetadataValue.Num(2001L)) &&
              m.values.get("endYear") == Some(MetadataValue.Num(2004L))
        ),
        (
          "provenance",
          u =>
            u.copy(provenance =
              right(
                Provenance.create(
                  "p8l2-other-producer",
                  Vector(
                    right(SourceRef.create(SourceType.ScholarchainDerived, "synthetic-v2", "x"))
                  ),
                  None,
                  renderRun,
                  Some(RenderPolicy),
                  None,
                  None,
                  None
                )
              )
            ),
          _ => true
        )
      )
    changes.foreach { case (field, change, shown) =>
      withState { dir =>
        run(dir, 1, Vector(R1, R2), allWith(fpA))
        val changed = change(R1)
        assert(key(changed) == key(R1), field)
        val p = new FakeProvider(fpA)
        val rep = run(dir, 2, Vector(changed, R2), Map(X -> p))
        val c = rep.index(X).counts
        assert(p.calls == 0 && c.metadataUpdated == 1 && c.alreadyCurrent == 1, field)
        assert(rep.index(X).outcome == CommitOutcome.LiveSetUpdated, field)
        val hit = hitsA(dir, R1.text).find(_.vectorKey == key(R1)).get
        assert(shown(hit.metadata), field + ": " + hit.metadata.toJson)
        val store = new LocalGenerationStore(dir)
        val entry = store.live(genA).byChunk(R1.logicalChunk)
        assert(store.readLive(genA, entry).get.provenance == changed.provenance, field)
        assert(store.verify(genA).ok, field)
      }
    }
  }

  test("PB1: a non-selected target reuses its vector with new metadata and is selected") {
    withState { dir =>
      run(dir, 1, Vector(R1, R2), allWith(fpA))
      run(dir, 2, Vector(R1, R2), allWith(fpB))
      val store = new LocalGenerationStore(dir)
      assert(store.selected(X).map(_.generationId) == Some(genB))
      val aBefore =
        snapshot(dir, Vector("indexes/" + X.name + "/generations/" + fpA.id + "/vectors/"))
      val p = new FakeProvider(fpA)
      val rep = run(dir, 3, Vector(R1moved, R2), Map(X -> p))
      val c = rep.index(X).counts
      assert(p.calls == 0 && c.reusedVectors == 2 && c.metadataUpdated == 1)
      assert(c.alreadyCurrent == 0 && c.vectorsWritten == 0)
      assert(rep.index(X).outcome == CommitOutcome.Selected && rep.exitCode == 0)
      assert(store.selected(X).map(_.generationId) == Some(genA))
      assert(pointerServed(dir, R1moved) == Some(R1moved.sourcePointer))
      assert(
        snapshot(dir, Vector("indexes/" + X.name + "/generations/" + fpA.id + "/vectors/")) ==
          aBefore
      )
      assert(store.verify(genA).ok)
      // fpB keeps R1's old metadata: B was not part of this run.
      // fpB is no longer selected, so it is not queried.
      assert(
        LocalVectorQuery
          .query(dir, X, FakeProvider.vector(fpB, R1.text, 8), fpB, 10)
          .left
          .toOption
          .map(_.code) == Some("fingerprint-mismatch")
      )
      assert(
        store
          .readLive(genB, store.live(genB).byChunk(R1.logicalChunk))
          .flatMap(_.metadata.str("sourcePointer")) == Some(R1.sourcePointer)
      )
    }
  }

  test("PB1: reverting the change is another update; the record is create-only and immutable") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      run(dir, 1, Vector(R1), allWith(fpA))
      run(dir, 2, Vector(R1moved), allWith(fpA))
      val ref2 = store.live(genA).entries.head.metadataRecord.get
      val recordFile = store.metadataRecordPath(genA, ref2).toOption.get
      val recordBytes = Files.readAllBytes(recordFile)
      assert(MetadataRecord.refOfBytes(recordBytes) == ref2)
      val rep = run(dir, 3, Vector(R1), allWith(fpA))
      assert(rep.index(X).counts.metadataUpdated == 1)
      assert(pointerServed(dir, R1) == Some(R1.sourcePointer))
      val ref3 = store.live(genA).entries.head.metadataRecord.get
      assert(ref3 != ref2)
      assert(Files.readAllBytes(recordFile).sameElements(recordBytes), "a record was rewritten")
      assert(store.verify(genA).ok)
    }
  }

  test("PB1: an altered metadata record is detected by verify, query and the next commit") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      run(dir, 1, Vector(R1, R2), allWith(fpA))
      run(dir, 2, Vector(R1moved, R2), allWith(fpA))
      val ref = store.live(genA).byChunk(R1.logicalChunk).metadataRecord.get
      val file = store.metadataRecordPath(genA, ref).toOption.get
      val text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8)
      Files.write(
        file,
        text
          .replace(R1moved.sourcePointer, "synthetic-fixture:tampered")
          .getBytes(StandardCharsets.UTF_8)
      )
      assert(store.verify(genA).problems.exists(_.contains("it was altered")), store.verify(genA))
      assert(store.readLive(genA, store.live(genA).byChunk(R1.logicalChunk)).isEmpty)
      assert(!hitsA(dir, R1.text).exists(_.vectorKey == key(R1)), "an altered record was served")
      // Select refuses it (PB3 invariant via validateLiveSet).
      assert(store.select(genA, "manual").left.exists(_.startsWith("manifest-mismatch")))
      val tampered = Files.readAllBytes(file)
      // Replaying run 2 would write the same record again: the create-only write refuses to
      // overwrite the altered file, so the commit is blocked and nothing is repaired in place.
      val replay = run(dir, 2, Vector(R1moved, R2), allWith(fpA))
      assert(blockedCode(replay.index(X).outcome) == Some("validation-failed"), replay.render)
      assert(replay.index(X).outcome.problems.exists(_.contains("never overwritten")))
      assert(replay.exitCode == 2 && Files.readAllBytes(file).sameElements(tampered))
      // A new run writes a new record, recommits a valid live set and serves its metadata.
      val again = R1.copy(sourcePointer = "synthetic-fixture:L2-R1-third")
      val rep = run(dir, 3, Vector(again, R2), allWith(fpA))
      assert(rep.success, rep.render)
      assert(rep.index(X).counts.metadataUpdated == 1)
      assert(pointerServed(dir, again) == Some(again.sourcePointer))
      assert(store.verify(genA).ok)
      assert(Files.readAllBytes(file).sameElements(tampered), "the altered file is kept as is")
    }
  }

  test("PB1 byte compatibility: no update writes no new field; the digest covers a reference") {
    withState { dir =>
      run(dir, 1, Vector(R1, R2), allWith(fpA))
      val live = new String(
        Files.readAllBytes(
          dir.resolve("indexes/" + X.name + "/generations/" + fpA.id + "/live.json")
        ),
        StandardCharsets.UTF_8
      )
      assert(!live.contains("metadataRecord"))
      assert(
        !Files.exists(dir.resolve("indexes/" + X.name + "/generations/" + fpA.id + "/metadata"))
      )
      val queueText = new ManifestQueue(dir, runId(1).value)
        .items(X)
        .map(i => i.sendAlone)
      assert(queueText.forall(!_))
      val queueFiles = snapshot(dir, Vector("runs/" + runId(1).value + "/queue/"))
      assert(
        queueFiles.values.forall(b =>
          !new String(b.toArray, StandardCharsets.UTF_8).contains("sendAlone")
        )
      )
    }
    val c = R1.logicalChunk
    val plain = LiveEntry(c, key(R1), R1.contentRevision)
    val withRef = plain.copy(metadataRecord = Some("sha256:" + "0" * 64))
    // The P8-L1 digest: the fourth field is the content revision alone.
    val l1 = "sha256:" + scholarchain.domain.IdHash.hex(
      scholarchain.domain.IdHash.sha256(
        scholarchain.domain.IdHash.preimage(
          GenerationManifest.DigestTag,
          "v1",
          Vector(X.name, "1", c.logicalDocumentId, "0", key(R1), R1.contentRevision)
        )
      )
    )
    assert(GenerationManifest.membershipDigest(X, Vector(plain)) == l1)
    assert(GenerationManifest.membershipDigest(X, Vector(withRef)) != l1)
    assert(
      GenerationManifest.membershipDigest(X, Vector(withRef)) !=
        GenerationManifest.membershipDigest(
          X,
          Vector(withRef.copy(metadataRecord = Some("sha256:" + "1" * 64)))
        )
    )
  }

  // ---- PB2, record 001 section 4 rows 1, 2, 3, 3' and 4 -----------------------------------------

  private def badW2(maxBatchSize: Int = 4) =
    new FakeProvider(fpA, maxBatchSize = maxBatchSize, permanentTexts = Set(W2.text))

  private def queueByDoc(dir: Path, n: Int): Map[String, QueueItem] =
    new ManifestQueue(dir, runId(n).value).items(P).map(i => i.logicalDocumentId -> i).toMap

  /** Runs and checks PB2 rows 1 and 2 in `dir`. */
  private def pb2Rows1and2(dir: Path): Unit = {
    val p1 = badW2()
    val rep1 = run(dir, 1, Vector(W1, W2, W3), Map(P -> p1))
    // Row 1.
    assert(p1.calls == 4 && p1.batchSizes == Vector(3, 1, 1, 1) && p1.textsSent.size == 6)
    val c1 = rep1.index(P).counts
    assert(c1.embeddingCalls == 6 && c1.vectorsWritten == 2 && c1.rejected == 1)
    assert(rep1.rejections.size == 1)
    val rej = rep1.rejections.head
    assert(rej.vectorKey == Some(key(W2)) && rej.logicalDocumentId == Some("work:W2"))
    assert(rej.chunkOrdinal == Some(0) && rej.code == "provider-permanent")
    assert(rej.permanent && rej.classification == "permanent" && rej.attempts == 2)
    assert(rej.detail == Reason)
    val q1 = queueByDoc(dir, 1)
    assert(
      q1("work:W1").state == QueueState.Succeeded && q1("work:W3").state == QueueState.Succeeded
    )
    assert(q1("work:W2").state == QueueState.FailedPermanent && q1("work:W2").attempts == 2)
    assert(q1.values.forall(_.sendAlone))
    assert(blockedCode(rep1.index(P).outcome) == Some("incomplete"))
    assert(new LocalGenerationStore(dir).selected(P).isEmpty && rep1.exitCode == 2)
    assert(eventTypes(dir, 1).count(_ == "batch-failure-isolated") == 1)
    val after1 = outsidePerRun(dir)
    // Row 2: the same run again.
    val p2 = badW2()
    val rep2 = run(dir, 1, Vector(W1, W2, W3), Map(P -> p2))
    assert(p2.calls == 0)
    assert(
      rep2.rejections.map(r => (r.logicalDocumentId, r.code, r.attempts, r.detail)) ==
        Vector((Some("work:W2"), "provider-permanent", 2, Reason))
    )
    assert(rep2.exitCode == 2 && outsidePerRun(dir) == after1)
  }

  test("PB2 rows 1-3: isolation, replay without calls, then a run without W2 reuses and selects") {
    withState { dir =>
      pb2Rows1and2(dir)
      // Row 3.
      val p = badW2()
      val rep = run(dir, 2, Vector(W1, W3), Map(P -> p))
      val c = rep.index(P).counts
      assert(p.calls == 0 && c.reusedVectors == 2 && c.vectorsWritten == 0)
      assert(rep.index(P).outcome == CommitOutcome.Selected && rep.exitCode == 0)
      assert(
        new LocalGenerationStore(dir).selected(P).map(_.generationId) ==
          Some(GenerationId(P, fpA.id))
      )
    }
  }

  test("PB2 row 3': a new run with W1, W2, W3 sends W2 alone once and reuses W1, W3") {
    withState { dir =>
      pb2Rows1and2(dir)
      val p = badW2()
      val rep = run(dir, 2, Vector(W1, W2, W3), Map(P -> p))
      val c = rep.index(P).counts
      assert(p.calls == 1 && p.batchSizes == Vector(1) && p.textsSent == Vector(W2.text))
      assert(c.reusedVectors == 2 && c.embeddingCalls == 1 && c.vectorsWritten == 0)
      assert(
        rep.rejections.map(r => (r.logicalDocumentId, r.permanent, r.attempts, r.detail)) ==
          Vector((Some("work:W2"), true, 1, Reason))
      )
      assert(rep.exitCode == 2)
    }
  }

  test("PB2 row 4: with maxAttempts 1 the batch cannot be isolated (F3 fallback)") {
    withState { dir =>
      val p = badW2()
      val rep =
        run(dir, 1, Vector(W1, W2, W3), Map(P -> p), IngestionBounds.Default.copy(maxAttempts = 1))
      assert(p.calls == 1 && p.batchSizes == Vector(3))
      assert(rep.rejections.size == 3)
      assert(
        rep.rejections.forall(r =>
          r.permanent && r.code == "provider-permanent" && r.attempts == 1 &&
            r.detail == "batch-level failure applied to all 3 units of the batch: " + Reason
        )
      )
      assert(queueByDoc(dir, 1).values.forall(i => i.state == QueueState.FailedPermanent))
      assert(rep.exitCode == 2)
    }
  }

  test("PB2: the send-alone mark is durable across an interruption") {
    withState { dir =>
      val crashing =
        new FakeProvider(
          fpA,
          maxBatchSize = 4,
          permanentTexts = Set(W2.text),
          interruptOnCall = Some(2)
        )
      intercept[InterruptedException](
        new EmbeddingIngestion(dir).run(runId(1), Vector(W1, W2, W3), Map(P -> crashing))
      )
      assert(crashing.batchSizes == Vector(3, 1))
      val q = queueByDoc(dir, 1)
      assert(q.values.forall(_.sendAlone) && q.values.count(_.state == QueueState.InProgress) == 1)
      val files = snapshot(dir, Vector("runs/" + runId(1).value + "/queue/"))
      assert(
        files.values.forall(b =>
          new String(b.toArray, StandardCharsets.UTF_8).contains("\"sendAlone\":true")
        )
      )
      val p = badW2()
      val rep = run(dir, 1, Vector(W1, W2, W3), Map(P -> p))
      assert(p.batchSizes == Vector(1, 1, 1))
      val after = queueByDoc(dir, 1)
      assert(after("work:W2").state == QueueState.FailedPermanent)
      assert(
        after("work:W1").state == QueueState.Succeeded && after(
          "work:W3"
        ).state == QueueState.Succeeded
      )
      assert(after.values.forall(_.attempts <= IngestionBounds.Default.maxAttempts))
      assert(rep.rejections.map(_.detail) == Vector(Reason) && rep.exitCode == 2)
    }
  }

  test("PB2: a transient batch failure is retried whole (P8-L1 behaviour)") {
    withState { dir =>
      val p = new FakeProvider(fpA, maxBatchSize = 4, transientFailuresFirst = 1)
      val rep = run(dir, 1, Vector(W1, W2, W3), Map(P -> p))
      assert(p.batchSizes == Vector(3, 3) && rep.success)
      assert(queueByDoc(dir, 1).values.forall(i => i.attempts == 2 && !i.sendAlone))
    }
  }

  // ---- Switch, record 001 section 4 rows 1-5 ----------------------------------------------------

  test("Switch rows 1-5: blocked before embedding, replayed, then a permitted switch") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      // Row 1.
      val rep1 = run(dir, 1, Vector(R1, R2), allWith(fpA))
      assert(rep1.index(X).outcome == CommitOutcome.Selected)
      val genADir = "indexes/" + X.name + "/generations/" + fpA.id + "/"
      val selectedFile = "indexes/" + X.name + "/selected.json"
      val aFiles = snapshot(dir, Vector(genADir, selectedFile))
      val bDir = dir.resolve("indexes/" + X.name + "/generations/" + fpB.id)

      // Row 2.
      val pb2 = new FakeProvider(fpB)
      val rep2 = run(dir, 2, Vector(R1, R3), Map(X -> pb2))
      val c2 = rep2.index(X).counts
      assert(pb2.calls == 0 && c2.embeddingCalls == 0 && c2.vectorsWritten == 0)
      assert(c2.generationsCreated == 0 && !Files.exists(bDir))
      assert(blockedCode(rep2.index(X).outcome) == Some("incomplete-relative-to-selected"))
      assert(rep2.index(X).outcome.problems.exists(_.contains(R2.logicalDocumentId)))
      assert(store.selected(X).map(_.generationId) == Some(genA))
      assert(snapshot(dir, Vector(genADir, selectedFile)) == aFiles)
      assert(rep2.exitCode == 2)
      assert(new ManifestQueue(dir, runId(2).value).items(X).isEmpty)
      assert(
        !Files.exists(
          dir.resolve("documents/sha256/" + ContentRevision.hex(R3.contentRevision) + ".txt")
        )
      )
      assert(eventTypes(dir, 2).contains("switch-blocked-before-embedding"))

      // Row 3: the same run again.
      val pb3 = new FakeProvider(fpB)
      val rep3 = run(dir, 2, Vector(R1, R3), Map(X -> pb3))
      assert(pb3.calls == 0 && rep3.index(X).counts.embeddingCalls == 0)
      assert(blockedCode(rep3.index(X).outcome) == Some("incomplete-relative-to-selected"))
      assert(!Files.exists(bDir) && snapshot(dir, Vector(genADir, selectedFile)) == aFiles)
      assert(rep3.exitCode == 2)

      // Row 4: the permitted switch.
      val pb4 = new FakeProvider(fpB)
      val rep4 = run(dir, 3, Vector(R1, R2, R3), Map(X -> pb4))
      val c4 = rep4.index(X).counts
      assert(pb4.calls == 1 && pb4.batchSizes == Vector(3))
      assert(c4.embeddingCalls == 3 && c4.vectorsWritten == 3 && c4.generationsCreated == 1)
      assert(rep4.index(X).outcome == CommitOutcome.Selected && rep4.exitCode == 0)
      assert(store.selected(X).map(_.generationId) == Some(genB))

      // Row 5.
      val qA = LocalVectorQuery.query(dir, X, FakeProvider.vector(fpA, R1.text, 8), fpA, 5)
      assert(qA.left.toOption.map(_.code) == Some("fingerprint-mismatch"))
      val qB = LocalVectorQuery.query(dir, X, FakeProvider.vector(fpB, R1.text, 8), fpB, 5)
      assert(qB.exists(_.map(_.vectorKey).toSet == Set(key(R1), key(R2), key(R3))))
    }
  }

  test("Switch pre-check: only the uncovered index is blocked; an existing target is unchanged") {
    withState { dir =>
      run(dir, 1, Vector(R1), allWith(fpB))
      run(dir, 2, Vector(R1, R2), allWith(fpA))
      val bDir = "indexes/" + X.name + "/generations/" + fpB.id + "/"
      val bLiveAndVectors =
        snapshot(dir, Vector(bDir)).filterNot(_._1.endsWith("/generation.json"))
      val pb = new FakeProvider(fpB)
      val pa = new FakeProvider(fpA)
      val rep = run(dir, 3, Vector(R1, R3, W1), Map(X -> pb, P -> pa))
      assert(pb.calls == 0 && pa.textsSent == Vector(W1.text))
      assert(blockedCode(rep.index(X).outcome) == Some("incomplete-relative-to-selected"))
      assert(rep.index(P).outcome == CommitOutcome.Selected)
      assert(
        snapshot(dir, Vector(bDir)).filterNot(_._1.endsWith("/generation.json")) == bLiveAndVectors
      )
      val store = new LocalGenerationStore(dir)
      assert(store.info(genB).flatMap(_.lastValidation).exists(!_.passed))
      assert(store.selected(X).map(_.generationId) == Some(genA))
    }
  }

  test("Switch pre-check: a target holding the absent chunk under the selected key is permitted") {
    withState { dir =>
      run(dir, 1, Vector(R1, R2), allWith(fpB))
      run(dir, 2, Vector(R1, R2), allWith(fpA))
      val pb = new FakeProvider(fpB)
      val rep = run(dir, 3, Vector(R1, R3), Map(X -> pb))
      assert(pb.textsSent == Vector(R3.text))
      assert(rep.index(X).outcome == CommitOutcome.Selected && rep.exitCode == 0)
      val store = new LocalGenerationStore(dir)
      assert(store.live(genB).entries.map(_.vectorKey).toSet == Set(key(R1), key(R2), key(R3)))
    }
  }
}
