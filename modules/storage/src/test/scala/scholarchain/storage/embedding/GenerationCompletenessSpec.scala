package scholarchain.storage.embedding

// Feature tests for work order P8-S5 (PB3): the generation-completeness invariant and recovery
// after an interruption between a target generation's commit and its selection swap.
//
// Interruption seam (test-only, no production hook): the injectable EventClock. In
// `EmbeddingIngestion.processIndex` the first event-clock read after `store.commit` has written the
// target's live.json is the `generation-validated` event, which is appended before
// `store.select`. `BoundaryClock` fires there once: it either throws `SimulatedCrash` (an Error
// that nothing in storage catches, so the invocation ends with the commit persisted and the swap
// not done, as after process death; the OS lock is released in `run`'s finally, as the OS does
// for a dead process) or runs a tampering action and returns. Every restart uses fresh
// ingestion, store and queue instances over the same state directory. Synthetic text only.

import java.nio.file.{Files, Path}
import java.time.Instant

import org.scalatest.funsuite.AnyFunSuite

import EmbeddingTestSupport._
import LogicalIndex._

class GenerationCompletenessSpec extends AnyFunSuite {

  private val X: LogicalIndex = ResearcherProfile
  private val U: LogicalIndex = PaperAbstract

  private val fpA = fingerprint("fake-pb3-a")
  private val fpB = fingerprint("fake-pb3-b")

  private val genA = GenerationId(X, fpA.id)
  private val genB = GenerationId(X, fpB.id)
  private val genU = GenerationId(U, fpA.id)

  private def r(n: Int): EmbeddingWorkUnit =
    unit(X, "researcher:R" + n, "Synthetic PB3 R" + n + ".")
  private val r3v2 = unit(X, "researcher:R3", "Synthetic PB3 R3, second revision.")
  private val p1 = unit(U, "work:P1", "Synthetic PB3 unrelated work P1.")

  private val k1 = right(r(1).vectorKey)
  private val k2 = right(r(2).vectorKey)
  private val k3 = right(r(3).vectorKey)

  private val SetupRun = 1
  private val CrashRun = 2

  private final class SimulatedCrash
      extends Error("simulated process death between the commit and the selection swap")

  /** Fires `action` once, at the first event-clock read after `trigger` exists. */
  private final class BoundaryClock(trigger: Path, action: () => Unit) extends EventClock {
    var fired = false
    def now(): Instant = {
      if (!fired && Files.exists(trigger)) {
        fired = true
        action()
      }
      Instant.parse("2026-01-01T00:00:00Z")
    }
  }

  private def genDir(dir: Path, g: GenerationId): Path =
    dir
      .resolve("indexes")
      .resolve(g.logicalIndex.name)
      .resolve("generations")
      .resolve(g.fingerprintId)

  private def liveJson(dir: Path, g: GenerationId): Path = genDir(dir, g).resolve("live.json")
  private def genJson(dir: Path, g: GenerationId): Path = genDir(dir, g).resolve("generation.json")
  private def selectedJson(dir: Path, i: LogicalIndex): Path =
    dir.resolve("indexes").resolve(i.name).resolve("selected.json")

  private def rel(dir: Path, p: Path): String = dir.relativize(p).toString.replace('\\', '/')

  private def providersFor(x: EmbeddingFingerprint): Map[LogicalIndex, EmbeddingProvider] =
    Map(X -> new FakeProvider(x), U -> new FakeProvider(fpA))

  private def liveKeys(dir: Path, g: GenerationId): Set[String] =
    new LocalGenerationStore(dir).live(g).entries.map(_.vectorKey).toSet

  private def served(dir: Path, fp: EmbeddingFingerprint): Set[String] =
    right(LocalVectorQuery.query(dir, X, FakeProvider.vector(fp, r(3).text, 8), fp, 100))
      .map(_.vectorKey)
      .toSet

  private def eventsOf(dir: Path, run: Int): Vector[ujson.Obj] =
    LocalEventLog.read(dir, runId(run).value)._1

  /** The persisted evidence that must not change outside the target generation. */
  private final case class Kept(
      selectedX: Vector[Byte],
      genA: Map[String, Vector[Byte]],
      unrelated: Map[String, Vector[Byte]]
  )

  private def kept(dir: Path): Kept = Kept(
    Files.readAllBytes(selectedJson(dir, X)).toVector,
    snapshot(dir, Vector(rel(dir, genDir(dir, genA)) + "/")),
    snapshot(dir, Vector("indexes/" + U.name + "/"))
  )

  private def assertKept(dir: Path, k: Kept, selectedXToo: Boolean): Unit = {
    if (selectedXToo)
      assert(Files.readAllBytes(selectedJson(dir, X)).toVector == k.selectedX, "X selected.json")
    assert(snapshot(dir, Vector(rel(dir, genDir(dir, genA)) + "/")) == k.genA, "generation A")
    assert(snapshot(dir, Vector("indexes/" + U.name + "/")) == k.unrelated, "unrelated index")
    assert(new LocalGenerationStore(dir).selected(U).map(_.generationId) == Some(genU))
  }

  /** A selected {R1, R2} under fpA (and P1 on the unrelated index); then the run CrashRun under fpB
    * over {R1, R2, R3} is interrupted between fb's commit and its selection swap.
    */
  private def setupAndCrash(dir: Path): Kept = {
    val setup = right(
      new EmbeddingIngestion(dir)
        .run(runId(SetupRun), Vector(r(1), r(2), p1), providersFor(fpA))
    )
    assert(setup.success, setup.render)
    val before = kept(dir)
    val clock = new BoundaryClock(liveJson(dir, genB), () => throw new SimulatedCrash)
    intercept[SimulatedCrash] {
      new EmbeddingIngestion(dir, clock = clock)
        .run(runId(CrashRun), Vector(r(1), r(2), r(3), p1), providersFor(fpB))
    }
    assert(clock.fired)
    // Precondition: fb committed {R1, R2, R3} with its manifest; the swap did not happen.
    val store = new LocalGenerationStore(dir)
    assert(liveKeys(dir, genB) == Set(k1, k2, k3))
    val info = store.info(genB).get
    assert(info.selectable && info.lastValidation.exists(_.passed))
    assert(
      info.manifest == Some(
        GenerationManifest.of(genB, runId(CrashRun).value, store.live(genB).entries)
      )
    )
    assert(info.manifest.map(_.liveCount) == Some(3))
    assertKept(dir, before, selectedXToo = true)
    val types = eventsOf(dir, CrashRun).map(_("eventType").str)
    assert(!types.contains("generation-validated") && !types.contains("generation-selected"))
    assert(served(dir, fpA) == Set(k1, k2))
    before
  }

  // ---- recovery after the commit/select interruption ----------------------------------------

  test("PB3: after a commit/select crash, a later rebuild with {R1, R2} selects exactly {R1, R2}") {
    withState { dir =>
      val before = setupAndCrash(dir)
      val p = new FakeProvider(fpB)
      val rep = right(
        new EmbeddingIngestion(dir)
          .run(runId(3), Vector(r(1), r(2), p1), Map(X -> p, U -> new FakeProvider(fpA)))
      )
      assert(rep.success, rep.render)
      val x = rep.index(X)
      assert(x.outcome == CommitOutcome.Selected)
      assert(x.counts.selectedGenerationChanged == 1 && x.counts.embeddingCalls == 0)
      assert(x.counts.reusedVectors == 2 && p.calls == 0)
      val store = new LocalGenerationStore(dir)
      assert(store.selected(X) == Some(SelectionPointer(genB, runId(3).value)))
      assert(liveKeys(dir, genB) == Set(k1, k2))
      assert(served(dir, fpB) == Set(k1, k2), "the leftover R3 is never served")
      assert(store.live(genB).retired.isEmpty, "a leftover is not a retired revision")
      assert(Files.isRegularFile(store.vectorPath(genB, k3)), "the leftover vector file is kept")
      assert(
        store.info(genB).flatMap(_.manifest) ==
          Some(GenerationManifest.of(genB, runId(3).value, store.live(genB).entries))
      )
      assert(store.verify(genB).ok, store.verify(genB).problems)
      val leftover = eventsOf(dir, 3).filter(_("eventType").str == "leftover-excluded")
      assert(leftover.map(_("vectorKey").str) == Vector(k3))
      assert(leftover.head("detail").str.contains("never served"))
      assertKept(dir, before, selectedXToo = false)
    }
  }

  test("PB3: after the crash, a later rebuild with {R1} only selects {R1, R2}, R2 carried") {
    withState { dir =>
      val before = setupAndCrash(dir)
      val rep =
        right(new EmbeddingIngestion(dir).run(runId(4), Vector(r(1), p1), providersFor(fpB)))
      assert(rep.success, rep.render)
      assert(rep.index(X).outcome == CommitOutcome.Selected)
      assert(rep.index(X).absentFromInput == Vector(r(2).logicalChunk))
      val store = new LocalGenerationStore(dir)
      assert(store.selected(X).map(_.generationId) == Some(genB))
      assert(liveKeys(dir, genB) == Set(k1, k2))
      assert(served(dir, fpB) == Set(k1, k2))
      assert(
        eventsOf(dir, 4)
          .filter(_("eventType").str == "leftover-excluded")
          .map(_("vectorKey").str) ==
          Vector(k3)
      )
      assertKept(dir, before, selectedXToo = false)
    }
  }

  test("PB3: resuming the interrupted run completes the switch with exactly its membership") {
    withState { dir =>
      val before = setupAndCrash(dir)
      val p = new FakeProvider(fpB)
      val rep = right(
        new EmbeddingIngestion(dir).run(
          runId(CrashRun),
          Vector(r(1), r(2), r(3), p1),
          Map(X -> p, U -> new FakeProvider(fpA))
        )
      )
      assert(rep.success, rep.render)
      assert(rep.index(X).outcome == CommitOutcome.Selected)
      assert(p.calls == 0, "the resume embeds nothing again")
      val store = new LocalGenerationStore(dir)
      assert(store.selected(X) == Some(SelectionPointer(genB, runId(CrashRun).value)))
      assert(liveKeys(dir, genB) == Set(k1, k2, k3))
      assert(served(dir, fpB) == Set(k1, k2, k3))
      assert(!eventsOf(dir, CrashRun).exists(_("eventType").str == "leftover-excluded"))
      assert(store.verify(genB).ok, store.verify(genB).problems)
      assertKept(dir, before, selectedXToo = false)
    }
  }

  test("PB3: a later rebuild with a new revision of R3 selects {R1, R2, R3'}; R3 is retired") {
    withState { dir =>
      setupAndCrash(dir)
      val rep =
        right(
          new EmbeddingIngestion(dir).run(runId(5), Vector(r(1), r(2), r3v2, p1), providersFor(fpB))
        )
      assert(rep.success, rep.render)
      val k3v2 = right(r3v2.vectorKey)
      assert(liveKeys(dir, genB) == Set(k1, k2, k3v2))
      assert(served(dir, fpB) == Set(k1, k2, k3v2))
      assert(new LocalGenerationStore(dir).live(genB).retired.map(_.vectorKey) == Vector(k3))
      assert(!eventsOf(dir, 5).exists(_("eventType").str == "leftover-excluded"))
    }
  }

  test("PB3: with no selection, the candidate is exactly this run's eligible input") {
    withState { dir =>
      val clock = new BoundaryClock(liveJson(dir, genB), () => throw new SimulatedCrash)
      intercept[SimulatedCrash] {
        new EmbeddingIngestion(dir, clock = clock)
          .run(runId(CrashRun), Vector(r(1), r(2), r(3)), Map(X -> new FakeProvider(fpB)))
      }
      val store = new LocalGenerationStore(dir)
      assert(store.selected(X).isEmpty && liveKeys(dir, genB) == Set(k1, k2, k3))
      val rep = right(
        new EmbeddingIngestion(dir)
          .run(runId(6), Vector(r(1), r(2)), Map(X -> new FakeProvider(fpB)))
      )
      assert(rep.success, rep.render)
      assert(store.selected(X) == Some(SelectionPointer(genB, runId(6).value)))
      assert(liveKeys(dir, genB) == Set(k1, k2))
      assert(served(dir, fpB) == Set(k1, k2))
    }
  }

  test("PB3: a failed rebuild after the crash keeps A selected byte-identical; R3 is not served") {
    withState { dir =>
      val before = setupAndCrash(dir)
      val r4 = unit(X, "researcher:R4", "Synthetic PB3 R4, refused by the provider.")
      val bad = new FakeProvider(fpB, maxBatchSize = 1, permanentTexts = Set(r4.text))
      val rep = right(
        new EmbeddingIngestion(dir)
          .run(runId(7), Vector(r(1), r(2), r4, p1), Map(X -> bad, U -> new FakeProvider(fpA)))
      )
      assert(!rep.success && rep.exitCode == ExitCodes.CompletedWithRejections)
      assert(rep.index(X).outcome.isInstanceOf[CommitOutcome.Blocked])
      assert(new LocalGenerationStore(dir).selected(X).map(_.generationId) == Some(genA))
      assert(served(dir, fpA) == Set(k1, k2))
      assert(new LocalGenerationStore(dir).select(genB, "manual").isLeft, "fb is not selectable")
      assertKept(dir, before, selectedXToo = true)
    }
  }

  // ---- the invariant at select ---------------------------------------------------------------

  test("PB3 invariant: live.json changed at the commit/select boundary blocks the switch") {
    withState { dir =>
      right(
        new EmbeddingIngestion(dir).run(runId(SetupRun), Vector(r(1), r(2), p1), providersFor(fpA))
      )
      val before = kept(dir)
      // At the boundary the live set on disk loses R3, so it no longer matches the manifest.
      val tamper = () => {
        val o = ujson.read(Files.readAllBytes(liveJson(dir, genB)))
        val remaining = o("entries").arr.filterNot(_("vectorKey").str == k3)
        o("entries") = ujson.Arr.from(remaining)
        o("liveCount") = ujson.Num(remaining.size.toDouble)
        LocalFiles.writeJson(liveJson(dir, genB), o)
      }
      val clock = new BoundaryClock(liveJson(dir, genB), tamper)
      val rep = right(
        new EmbeddingIngestion(dir, clock = clock)
          .run(runId(CrashRun), Vector(r(1), r(2), r(3), p1), providersFor(fpB))
      )
      assert(clock.fired)
      assert(!rep.success && rep.exitCode == ExitCodes.CompletedWithRejections)
      rep.index(X).outcome match {
        case b: CommitOutcome.Blocked =>
          assert(b.code == CommitOutcome.BlockCode.SelectRefused)
          assert(b.problems.exists(_.startsWith(LocalGenerationStore.ManifestMismatch + ":")), b)
        case other => fail("expected BLOCKED, got " + other)
      }
      assert(rep.index(X).selectedAfter == Some(genA.value))
      assert(new LocalGenerationStore(dir).info(genB).flatMap(_.lastValidation).exists(!_.passed))
      assertKept(dir, before, selectedXToo = true)
      assert(served(dir, fpA) == Set(k1, k2))

      // A later full rebuild under fb recommits and selects exactly its membership.
      val again =
        right(
          new EmbeddingIngestion(dir).run(runId(8), Vector(r(1), r(2), r(3), p1), providersFor(fpB))
        )
      assert(again.success, again.render)
      assert(new LocalGenerationStore(dir).selected(X).map(_.generationId) == Some(genB))
      assert(liveKeys(dir, genB) == Set(k1, k2, k3) && served(dir, fpB) == Set(k1, k2, k3))
      assert(new LocalGenerationStore(dir).verify(genB).ok)
    }
  }

  test("PB3 invariant: a crash between live.json and generation.json of a target blocks select") {
    // The state is built by writing, over the crashed generation's live.json, the exact bytes a
    // later {R1, R2} commit writes (taken from a second state directory with the same history),
    // while generation.json keeps the crash run's manifest: the state a crash between the two
    // writes of that later commit leaves.
    withState { other =>
      setupAndCrash(other)
      right(new EmbeddingIngestion(other).run(runId(3), Vector(r(1), r(2), p1), providersFor(fpB)))
      val laterLive = Files.readAllBytes(liveJson(other, genB))
      withState { dir =>
        val before = setupAndCrash(dir)
        LocalFiles.writeAtomic(liveJson(dir, genB), laterLive)
        val store = new LocalGenerationStore(dir)
        assert(liveKeys(dir, genB) == Set(k1, k2))
        val refused = store.select(genB, "manual")
        assert(
          refused.left.toOption.exists(_.startsWith(LocalGenerationStore.ManifestMismatch)),
          refused
        )
        assert(refused.left.toOption.exists(_.contains(runId(CrashRun).value)), refused)
        assert(!store.verify(genB).ok)
        assertKept(dir, before, selectedXToo = true)

        // Recovery: the later rebuild recommits {R1, R2} and selects it.
        val rep =
          right(
            new EmbeddingIngestion(dir).run(runId(3), Vector(r(1), r(2), p1), providersFor(fpB))
          )
        assert(rep.success, rep.render)
        assert(store.selected(X).map(_.generationId) == Some(genB))
        assert(liveKeys(dir, genB) == Set(k1, k2) && served(dir, fpB) == Set(k1, k2))
        assert(store.verify(genB).ok, store.verify(genB).problems)
        assert(Files.readAllBytes(liveJson(dir, genB)).sameElements(laterLive))
      }
    }
  }

  test("PB3 invariant: the selected generation's crash between its two writes is recommitted") {
    withState { dir =>
      right(
        new EmbeddingIngestion(dir).run(runId(SetupRun), Vector(r(1), r(2), p1), providersFor(fpA))
      )
      val oldInfo = Files.readAllBytes(genJson(dir, genA))
      val r4 = unit(X, "researcher:R4", "Synthetic PB3 R4.")
      val upd = right(
        new EmbeddingIngestion(dir).run(runId(9), Vector(r4), Map(X -> new FakeProvider(fpA)))
      )
      assert(upd.index(X).outcome == CommitOutcome.LiveSetUpdated)
      // Restoring generation.json leaves the state of a crash after live.json was written.
      LocalFiles.writeAtomic(genJson(dir, genA), oldInfo)
      val store = new LocalGenerationStore(dir)
      val k4 = right(r4.vectorKey)
      assert(liveKeys(dir, genA) == Set(k1, k2, k4))
      assert(!store.verify(genA).ok)
      assert(store.select(genA, "manual").left.toOption.exists(_.startsWith("manifest-mismatch")))

      // Resuming the run validates and recommits the unchanged live set, restoring the manifest.
      val p = new FakeProvider(fpA)
      val resumed = right(new EmbeddingIngestion(dir).run(runId(9), Vector(r4), Map(X -> p)))
      assert(resumed.success, resumed.render)
      assert(resumed.index(X).outcome == CommitOutcome.LiveSetUpdated && p.calls == 0)
      assert(liveKeys(dir, genA) == Set(k1, k2, k4))
      assert(store.verify(genA).ok, store.verify(genA).problems)
      assert(store.info(genA).flatMap(_.manifest).map(_.committedByRunId) == Some(runId(9).value))
      // A further run with the same input is unchanged again.
      val again = right(new EmbeddingIngestion(dir).run(runId(10), Vector(r4), Map(X -> p)))
      assert(again.index(X).outcome == CommitOutcome.Unchanged)
    }
  }

  test("PB3 invariant: select refuses a committed generation with no recorded manifest") {
    withState { dir =>
      right(
        new EmbeddingIngestion(dir).run(runId(1), Vector(r(1)), Map(X -> new FakeProvider(fpA)))
      )
      right(
        new EmbeddingIngestion(dir).run(runId(2), Vector(r(1)), Map(X -> new FakeProvider(fpB)))
      )
      val store = new LocalGenerationStore(dir)
      assert(store.selected(X).map(_.generationId) == Some(genB))
      assert(store.select(genA, "manual").isRight, "A is complete against its manifest")
      right(store.select(genB, "manual"))
      val o = ujson.read(Files.readAllBytes(genJson(dir, genA)))
      o("manifest") = ujson.Null
      LocalFiles.writeJson(genJson(dir, genA), o)
      val selected = Files.readAllBytes(selectedJson(dir, X))
      val refused = store.select(genA, "manual")
      assert(refused.left.toOption.exists(_.contains("no commit manifest")), refused)
      assert(Files.readAllBytes(selectedJson(dir, X)).sameElements(selected), "nothing written")
    }
  }

  test("PB3 manifest: the membership digest is order-independent and covers every field") {
    val e1 = LiveEntry(r(1).logicalChunk, k1, r(1).contentRevision)
    val e2 = LiveEntry(r(2).logicalChunk, k2, r(2).contentRevision)
    val d = GenerationManifest.membershipDigest(X, Vector(e1, e2))
    assert(d.matches("sha256:[0-9a-f]{64}"))
    assert(GenerationManifest.membershipDigest(X, Vector(e2, e1)) == d)
    val variants = Vector(
      GenerationManifest.membershipDigest(U, Vector(e1, e2)),
      GenerationManifest.membershipDigest(X, Vector(e1)),
      GenerationManifest.membershipDigest(X, Vector(e1, e2.copy(vectorKey = k3))),
      GenerationManifest
        .membershipDigest(X, Vector(e1, e2.copy(contentRevision = "sha256:" + "0" * 64))),
      GenerationManifest
        .membershipDigest(X, Vector(e1, e2.copy(chunk = e2.chunk.copy(ordinal = 1)))),
      GenerationManifest.membershipDigest(X, Vector.empty)
    )
    assert(variants.distinct.size == variants.size && !variants.contains(d))
  }
}
