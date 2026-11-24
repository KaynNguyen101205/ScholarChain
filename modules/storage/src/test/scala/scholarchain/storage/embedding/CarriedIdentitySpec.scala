package scholarchain.storage.embedding

// Feature tests for work order P8-S8 (PB5): a chunk carried into a generation switch, absent from
// the run's input, must be held by the target under the selected generation's vector key (vector
// identity), not only at the selected content revision. The PB1 control at the end pins that a
// non-key metadata difference is not PB5: the switch selects, and since work order P8-S11 the
// carried chunk's served source-document metadata is reconciled to the selected generation's.

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.StableIds

import EmbeddingTestSupport._
import LogicalIndex._

class CarriedIdentitySpec extends AnyFunSuite {

  private val fpA = fingerprint("pb5-model-a")
  private val fpB = fingerprint("pb5-model-b")

  private val X = ResearcherProfile
  private val U = PaperAbstract

  /** documentType of R2 in the first run (the default for X) and the alternative identity. */
  private val T0 = "researcher-profile"
  private val T1 = "researcher-profile-pb5-alt"

  private val r1 = unit(X, "researcher:PB5-R1", "Synthetic PB5 R1.")
  private val r2t0 = unit(X, "researcher:PB5-R2", "Synthetic PB5 R2, one text.")
  private val r2t1 = r2t0.copy(documentType = T1)
  private val p1 = unit(U, "work:PB5-P1", "Synthetic PB5 unrelated paper P1.")

  private val k1 = right(r1.vectorKey)
  private val k2t0 = right(r2t0.vectorKey)
  private val k2t1 = right(r2t1.vectorKey)

  private def genA = GenerationId(X, fpA.id)
  private def genB = GenerationId(X, fpB.id)

  private def providers(x: EmbeddingFingerprint): Map[LogicalIndex, EmbeddingProvider] =
    Map(X -> new FakeProvider(x), U -> new FakeProvider(fpA))

  private def genDir(fp: EmbeddingFingerprint): String =
    "indexes/" + X.name + "/generations/" + fp.id + "/"

  private def selectedFile: String = "indexes/" + X.name + "/selected.json"

  private def blockedCode(o: CommitOutcome): Option[String] = o match {
    case b: CommitOutcome.Blocked => Some(b.code)
    case _                        => None
  }

  /** chunk -> (served key, documentType in the served vector's metadata) of X's selection. */
  private def served(store: LocalGenerationStore): Map[LogicalChunk, (String, Option[String])] = {
    val sel = store.selected(X).map(_.generationId).get
    store
      .live(sel)
      .entries
      .map { e =>
        e.chunk -> (e.vectorKey -> store
          .readVector(sel, e.vectorKey)
          .flatMap(
            _.metadata.str("documentType")
          ))
      }
      .toMap
  }

  // ---- step 1 of the repair: the key distinguishes the conflicting records -------------------

  test("PB5 key evidence: chk1 covers documentType, so the reproduced records have distinct keys") {
    // The exact inputs of test-engineer's Pb5CarriedIdentitySpec (record 048): R2 is logical
    // document adv-pb5-r2, ordinal 0, in researcher-profile-v1, with one text and two types.
    val text = "Synthetic PB5 researcher R2. Invented text for work order P8-T4."
    val rev = ContentRevision.of(text)
    def viaCore(documentType: String): String =
      right(StableIds.chunkId("adv-pb5-r2", X.name, documentType, Some(0), rev)).value
    def viaStorage(documentType: String): String =
      right(VectorKey.derive(X, "adv-pb5-r2", documentType, 0, rev))
    assert(viaStorage(T0) == viaCore(T0) && viaStorage(T1) == viaCore(T1))
    // The keys observed in record 048's Outcome.
    assert(viaCore(T0) == "chk1:f9f5e50118b02f59cd6cf72f6fb6d56d")
    assert(viaCore(T1) == "chk1:ee5723ddfaaae590694fe02a2fdf86f9")
    assert(viaCore(T0) != viaCore(T1))

    // The same holds for this spec's units: same logical chunk and revision, different keys; a
    // non-key field (sourcePointer) leaves the key unchanged (PB1 territory).
    assert(r2t0.logicalChunk == r2t1.logicalChunk)
    assert(r2t0.contentRevision == r2t1.contentRevision)
    assert(k2t0 != k2t1)
    assert(right(r2t0.copy(sourcePointer = "synthetic-fixture:moved").vectorKey) == k2t0)
    // The key does not involve the fingerprint, so it is comparable across generations.
    assert(Set(k1, k2t0, k2t1).size == 3)
  }

  // ---- coverage rule, directly -----------------------------------------------------------------

  test("PB5 coverage rule: a carried chunk must match the selected vector key, not only revision") {
    val c2 = r2t0.logicalChunk
    val selectedLive = Map(
      r1.logicalChunk -> LiveEntry(r1.logicalChunk, k1, r1.contentRevision),
      c2 -> LiveEntry(c2, k2t1, r2t1.contentRevision)
    )
    val sameIdentity = Vector(
      LiveEntry(r1.logicalChunk, k1, r1.contentRevision),
      LiveEntry(c2, k2t1, r2t1.contentRevision)
    )
    val otherIdentity = Vector(
      LiveEntry(r1.logicalChunk, k1, r1.contentRevision),
      LiveEntry(c2, k2t0, r2t0.contentRevision)
    )
    val inputR1 = Set(r1.logicalChunk)
    assert(EmbeddingIngestion.coverageProblems(genB, selectedLive, sameIdentity, inputR1).isEmpty)
    val problems = EmbeddingIngestion.coverageProblems(genB, selectedLive, otherIdentity, inputR1)
    assert(problems.size == 1, problems)
    assert(problems.head.startsWith(CommitOutcome.BlockCode.IncompleteRelativeToSelected + ": "))
    assert(problems.head.contains(k2t0) && problems.head.contains(k2t1), problems)
    assert(problems.head.contains("another vector identity"), problems)
    // A chunk in this run's input may carry another key: it is not a carried chunk.
    assert(
      EmbeddingIngestion
        .coverageProblems(genB, selectedLive, otherIdentity, inputR1 + c2)
        .isEmpty
    )
  }

  // ---- the PB5 scenario: blocked, previous selection byte-identical ----------------------------

  test("PB5: switching back with R2 carried under an obsolete key is blocked; fb stays served") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      val rep1 =
        right(new EmbeddingIngestion(dir).run(runId(1), Vector(r1, r2t0, p1), providers(fpA)))
      assert(rep1.success, rep1.render)
      val unrelatedAfter1 = snapshot(dir, Vector("indexes/" + U.name + "/"))
      val rep2 =
        right(new EmbeddingIngestion(dir).run(runId(2), Vector(r1, r2t1, p1), providers(fpB)))
      assert(rep2.success, rep2.render)
      assert(rep2.index(X).outcome == CommitOutcome.Selected)
      assert(
        served(store) == Map(
          r1.logicalChunk -> (k1, Some(T0)),
          r2t0.logicalChunk -> (k2t1, Some(T1))
        )
      )
      val allAfter2 = snapshot(dir, Vector(""))
      val genBAfter2 = snapshot(dir, Vector(genDir(fpB)))
      val selectedAfter2 = snapshot(dir, Vector(selectedFile))
      val aLiveAfter2 = store.live(genA)

      val pa = new FakeProvider(fpA)
      val report = right(
        new EmbeddingIngestion(dir)
          .run(runId(3), Vector(r1, p1), Map(X -> pa, U -> new FakeProvider(fpA)))
      )
      val ri = report.index(X)
      assert(blockedCode(ri.outcome) == Some(CommitOutcome.BlockCode.IncompleteRelativeToSelected))
      assert(ri.outcome.problems.size == 1, ri.outcome.problems)
      val problem = ri.outcome.problems.head
      assert(problem.contains(r2t0.logicalChunk.toString), problem)
      assert(problem.contains("vector key " + k2t0), problem)
      assert(problem.contains("selected generation's " + k2t1), problem)
      assert(!report.success && report.exitCode == ExitCodes.CompletedWithRejections)
      assert(pa.calls == 0 && ri.counts.embeddingCalls == 0)
      assert(ri.counts.selectedGenerationChanged == 0 && ri.counts.vectorsWritten == 0)
      assert(ri.selectedBefore == Some(genB.value) && ri.selectedAfter == Some(genB.value))
      assert(report.index(U).outcome == CommitOutcome.Unchanged)

      // Served state: fb, R2 under the t1 key with documentType t1; pointer and fb byte-identical.
      assert(store.selected(X).map(_.generationId) == Some(genB))
      assert(store.selected(X).map(_.selectedByRunId) == Some(runId(2).value))
      assert(
        served(store) ==
          Map(r1.logicalChunk -> (k1, Some(T0)), r2t0.logicalChunk -> (k2t1, Some(T1)))
      )
      assert(snapshot(dir, Vector(selectedFile)) == selectedAfter2)
      assert(snapshot(dir, Vector(genDir(fpB))) == genBAfter2)
      assert(snapshot(dir, Vector("indexes/" + U.name + "/")) == unrelatedAfter1)
      // fa's committed live set is unchanged; its failed validation is recorded.
      assert(store.live(genA) == aLiveAfter2)
      assert(store.live(genA).entries.map(_.vectorKey).toSet == Set(k1, k2t0))
      assert(store.info(genA).flatMap(_.lastValidation).exists(!_.passed))
      // Nothing deleted; both R2 vectors stay in their generations.
      val gone = allAfter2.keySet.diff(snapshot(dir, Vector("")).keySet)
      assert(gone.isEmpty, gone)
      assert(Files.isRegularFile(store.vectorPath(genA, k2t0)))
      assert(Files.isRegularFile(store.vectorPath(genB, k2t1)))
      assert(store.generations(X).map(_.id).toSet == Set(genA, genB))

      // The query path serves the same identities.
      val q = FakeProvider.vector(fpB, r2t1.text, 8)
      val hits = right(LocalVectorQuery.query(dir, X, q, fpB, 10))
      assert(
        hits.map(h => h.vectorKey -> h.metadata.str("documentType")).toMap ==
          Map(k1 -> Some(T0), k2t1 -> Some(T1))
      )
      val events = LocalEventLog.read(dir, runId(3).value)._1
      assert(
        events.exists(e =>
          e("eventType").str == "generation-validation-failed" &&
            e("detail").str.startsWith("incomplete-relative-to-selected") &&
            e("detail").str.contains(k2t1)
        )
      )
      assert(!events.exists(_("eventType").str == "generation-selected"))
    }
  }

  // ---- positive switches: carried chunks that match by key ------------------------------------

  test("PB5 positive: a switch whose carried chunk matches the selected key selects") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      right(new EmbeddingIngestion(dir).run(runId(1), Vector(r1, r2t0, p1), providers(fpA)))
      right(new EmbeddingIngestion(dir).run(runId(2), Vector(r1, r2t0, p1), providers(fpB)))
      assert(store.selected(X).map(_.generationId) == Some(genB))
      val pa = new FakeProvider(fpA)
      val report = right(
        new EmbeddingIngestion(dir)
          .run(runId(3), Vector(r1, p1), Map(X -> pa, U -> new FakeProvider(fpA)))
      )
      assert(report.success, report.render)
      assert(report.index(X).outcome == CommitOutcome.Selected)
      assert(pa.calls == 0)
      assert(store.selected(X).map(_.generationId) == Some(genA))
      assert(
        served(store) ==
          Map(r1.logicalChunk -> (k1, Some(T0)), r2t0.logicalChunk -> (k2t0, Some(T0)))
      )
    }
  }

  test("PB5 positive: after a documentType change, a full switch then a carried switch select") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      right(new EmbeddingIngestion(dir).run(runId(1), Vector(r1, r2t0, p1), providers(fpA)))
      right(new EmbeddingIngestion(dir).run(runId(2), Vector(r1, r2t1, p1), providers(fpB)))
      // The partial switch back is blocked (PB5); a full-input switch embeds R2 under t1 in fa.
      val blocked = right(new EmbeddingIngestion(dir).run(runId(3), Vector(r1, p1), providers(fpA)))
      assert(blockedCode(blocked.index(X).outcome).contains("incomplete-relative-to-selected"))
      val pa = new FakeProvider(fpA)
      val full = right(
        new EmbeddingIngestion(dir)
          .run(runId(4), Vector(r1, r2t1, p1), Map(X -> pa, U -> new FakeProvider(fpA)))
      )
      assert(full.success, full.render)
      assert(full.index(X).outcome == CommitOutcome.Selected)
      assert(pa.textsSent == Vector(r2t1.text))
      assert(full.index(X).counts.revisionsRetired == 1)
      assert(store.live(genA).retired.map(_.vectorKey) == Vector(k2t0))
      assert(store.selected(X).map(_.generationId) == Some(genA))
      assert(
        served(store) ==
          Map(r1.logicalChunk -> (k1, Some(T0)), r2t0.logicalChunk -> (k2t1, Some(T1)))
      )
      assert(store.readVector(genA, k2t1).map(_.fingerprintId) == Some(fpA.id))

      // Now fb holds R2 under the same key t1 that fa serves: a carried switch to fb selects.
      val pb = new FakeProvider(fpB)
      val carried = right(
        new EmbeddingIngestion(dir)
          .run(runId(5), Vector(r1, p1), Map(X -> pb, U -> new FakeProvider(fpA)))
      )
      assert(carried.success, carried.render)
      assert(carried.index(X).outcome == CommitOutcome.Selected)
      assert(pb.calls == 0)
      assert(store.selected(X).map(_.generationId) == Some(genB))
      assert(
        served(store) ==
          Map(r1.logicalChunk -> (k1, Some(T0)), r2t0.logicalChunk -> (k2t1, Some(T1)))
      )
      assert(store.verify(genA).ok && store.verify(genB).ok)
    }
  }

  test("PB5 in-place update: the selected generation carries its own served entries") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      right(new EmbeddingIngestion(dir).run(runId(1), Vector(r1, r2t1, p1), providers(fpA)))
      val r1v2 = unit(X, "researcher:PB5-R1", "Synthetic PB5 R1, second revision.")
      val report = right(new EmbeddingIngestion(dir).run(runId(2), Vector(r1v2), providers(fpA)))
      assert(report.success, report.render)
      assert(report.index(X).outcome == CommitOutcome.LiveSetUpdated)
      assert(
        served(store) ==
          Map(
            r1.logicalChunk -> (right(r1v2.vectorKey), Some(T0)),
            r2t0.logicalChunk -> (k2t1, Some(T1))
          )
      )
    }
  }

  // ---- PB1 control (not PB5) ------------------------------------------------------------------

  test(
    "PB1 control (not PB5): a non-key sourcePointer difference keeps the key; the switch selects " +
      "and the carried chunk serves fb's sourcePointer with fa's key, vector file and model fields"
  ) {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      val r2moved = r2t0.copy(sourcePointer = "synthetic-fixture:moved")
      assert(right(r2moved.vectorKey) == k2t0)
      right(new EmbeddingIngestion(dir).run(runId(1), Vector(r1, r2t0, p1), providers(fpA)))
      right(new EmbeddingIngestion(dir).run(runId(2), Vector(r1, r2moved, p1), providers(fpB)))
      assert(
        store.readVector(genB, k2t0).flatMap(_.metadata.str("sourcePointer")) ==
          Some(r2moved.sourcePointer)
      )
      val aFile = Files.readAllBytes(store.vectorPath(genA, k2t0)).toVector
      val pa = new FakeProvider(fpA)
      val report = right(
        new EmbeddingIngestion(dir)
          .run(runId(3), Vector(r1, p1), Map(X -> pa, U -> new FakeProvider(fpA)))
      )
      // P8-S11 (record 016 s3): same identity, so the carried chunk is accepted under fa's key,
      // and its served source-document metadata is reconciled to fb's (the selected generation),
      // through a new metadata record of fa; fa's vector file is never rewritten.
      assert(report.success, report.render)
      assert(report.index(X).outcome == CommitOutcome.Selected)
      assert(pa.calls == 0 && report.index(X).counts.metadataUpdated == 1)
      assert(store.selected(X).map(_.generationId) == Some(genA))
      assert(
        served(store) ==
          Map(r1.logicalChunk -> (k1, Some(T0)), r2t0.logicalChunk -> (k2t0, Some(T0)))
      )
      // The vector file keeps its own run-1 metadata, byte for byte.
      assert(
        store.readVector(genA, k2t0).flatMap(_.metadata.str("sourcePointer")) ==
          Some(r2t0.sourcePointer)
      )
      assert(Files.readAllBytes(store.vectorPath(genA, k2t0)).toVector == aFile)
      // The served (effective) metadata.
      val hit = right(
        LocalVectorQuery.query(dir, X, FakeProvider.vector(fpA, r2t0.text, 8), fpA, 10)
      ).find(_.vectorKey == k2t0)
      assert(hit.flatMap(_.metadata.str("sourcePointer")) == Some(r2moved.sourcePointer))
      assert(hit.flatMap(_.metadata.str("documentType")) == Some(T0))
      assert(hit.flatMap(_.metadata.str("modelId")) == Some(fpA.modelId))
      assert(hit.flatMap(_.metadata.str("fingerprintId")) == Some(fpA.id))
      assert(hit.flatMap(_.metadata.str("runId")) == Some(runId(3).value))
    }
  }
}
