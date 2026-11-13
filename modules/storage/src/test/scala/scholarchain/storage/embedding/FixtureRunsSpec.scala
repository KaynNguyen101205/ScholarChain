package scholarchain.storage.embedding

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import EmbeddingTestSupport._
import LogicalIndex._

/** Runs A, B, C and D of record 002 section 2 against one state directory, each through a new
  * orchestrator instance (a restart), using the storage-test fake provider. The expected counts are
  * record 002's, fixed before implementation.
  */
class FixtureRunsSpec extends AnyFunSuite {

  private val fpA = fingerprint("fake-hash-a")
  private val fpB = fingerprint("fake-hash-b")
  private val fpC = fingerprint("fake-hash-c")

  private def configA = allWith(fpA)
  private def configC =
    providers(i => new FakeProvider(if (i == TopicInstitutionSummary) fpA else fpB))
  private def configD = providers {
    case ResearcherProfile       => new FakeProvider(fpC, outputDimension = Some(16))
    case TopicInstitutionSummary => new FakeProvider(fpA)
    case _                       => new FakeProvider(fpB)
  }

  private final case class Expected(
      input: Int,
      unique: Int,
      duplicates: Int,
      current: Int,
      calls: Int,
      written: Int,
      rejected: Int,
      created: Int,
      selectedChanged: Int,
      exit: Int
  )

  private val expectedA = Expected(6, 5, 1, 0, 5, 5, 0, 5, 5, 0)
  private val expectedB = Expected(6, 5, 1, 5, 0, 0, 0, 0, 0, 0)
  private val expectedC = Expected(6, 5, 1, 1, 4, 4, 0, 4, 4, 0)
  private val expectedD = Expected(6, 5, 1, 4, 1, 0, 1, 1, 0, 2)

  private def check(report: IngestionReport, e: Expected): Unit = {
    val o = report.overall
    assert(o.inputUnits == e.input, "input units")
    assert(o.uniqueUnits == e.unique, "unique units")
    assert(o.duplicateInputs == e.duplicates, "duplicate inputs")
    assert(o.alreadyCurrent == e.current, "already current")
    assert(o.embeddingCalls == e.calls, "embedding calls")
    assert(o.vectorsWritten == e.written, "vectors written")
    assert(o.rejected == e.rejected, "rejected")
    assert(o.generationsCreated == e.created, "generations created")
    assert(o.selectedGenerationChanged == e.selectedChanged, "selected generation changed")
    assert(report.exitCode == e.exit, "exit code")
    assert(report.success == (e.exit == 0))
  }

  private def run(dir: Path, n: Int, config: Map[LogicalIndex, EmbeddingProvider]) =
    right(new EmbeddingIngestion(dir).run(runId(n), fixtureUnits, config))

  private def selection(dir: Path): Map[LogicalIndex, String] = {
    val store = new LocalGenerationStore(dir)
    LogicalIndex.all.flatMap(i => store.selected(i).map(s => i -> s.generationId.value)).toMap
  }

  private def liveSets(dir: Path): Map[LogicalIndex, LiveSet] = {
    val store = new LocalGenerationStore(dir)
    LogicalIndex.all.flatMap(i => store.selected(i).map(s => i -> store.live(s.generationId))).toMap
  }

  private def generationCount(dir: Path): Int =
    LogicalIndex.all.map(i => new LocalGenerationStore(dir).generations(i).size).sum

  test("Runs A, B, C and D produce exactly the counts fixed in record 002") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      val units = fixtureUnits
      val hashes = units.map(_.contentRevision)

      // Run A
      val a = run(dir, 1, configA)
      check(a, expectedA)
      assert(a.rejections.isEmpty)
      assert(generationCount(dir) == 5)
      val selA = selection(dir)
      assert(selA.size == 5 && selA.values.forall(_.endsWith(fpA.id)))
      val liveA = liveSets(dir)
      assert(liveA.values.forall(_.entries.size == 1))
      assert(LogicalIndex.all.forall(i => a.index(i).outcome == CommitOutcome.Selected))
      LogicalIndex.all.foreach(i => assert(store.verify(store.selected(i).get.generationId).ok))

      // Run B: same fixture and configuration, a new orchestrator instance.
      val providersB = configA
      val b = run(dir, 2, providersB)
      check(b, expectedB)
      assert(providersB.values.forall(_.asInstanceOf[FakeProvider].calls == 0))
      assert(selection(dir) == selA)
      assert(liveSets(dir) == liveA, "keys, text hashes and per-index counts are unchanged")
      assert(generationCount(dir) == 5)
      val queueB = new ManifestQueue(dir, runId(2).value)
      assert(
        LogicalIndex.all.flatMap(queueB.items).map(_.state).forall(_ == QueueState.SkippedCurrent)
      )
      assert(LogicalIndex.all.forall(i => b.index(i).outcome == CommitOutcome.Unchanged))

      // Run C: four indexes change model at the same dimension; topic/institution keeps A.
      val aLiveFiles = LogicalIndex.all.map { i =>
        i -> Files
          .readAllBytes(dir.resolve("indexes/" + i.name + "/generations/" + fpA.id + "/live.json"))
          .toVector
      }.toMap
      val c = run(dir, 3, configC)
      check(c, expectedC)
      assert(generationCount(dir) == 9)
      val selC = selection(dir)
      assert(selC(TopicInstitutionSummary) == selA(TopicInstitutionSummary))
      assert(c.index(TopicInstitutionSummary).outcome == CommitOutcome.Unchanged)
      assert(c.index(TopicInstitutionSummary).counts.alreadyCurrent == 1)
      Vector(ResearcherProfile, CollaborationCommunity, PaperAbstract, CollaborationPath).foreach {
        i =>
          assert(selC(i) == GenerationId(i, fpB.id).value)
          assert(c.index(i).outcome == CommitOutcome.Selected)
          val old = store.info(GenerationId(i, fpA.id)).get
          assert(old.selectable, "the Run A generation is retained for inspection")
      }
      LogicalIndex.all.foreach { i =>
        val bytes = Files
          .readAllBytes(
            dir.resolve("indexes/" + i.name + "/generations/" + fpA.id + "/live.json")
          )
          .toVector
        assert(bytes == aLiveFiles(i), "Run A generations are untouched")
      }
      val liveC = liveSets(dir)
      assert(liveC.values.flatMap(_.entries.map(_.contentRevision)).toSet == hashes.toSet)
      LogicalIndex.all.foreach(i => assert(store.verify(store.selected(i).get.generationId).ok))

      // Query check after Run C (fake-contract evidence only).
      val r1 = units.head
      val qA = FakeProvider.vector(fpA, r1.text, 8)
      LocalVectorQuery.query(dir, ResearcherProfile, qA, fpA, 1) match {
        case Left(QueryError.FingerprintMismatch(sel, q)) =>
          assert(sel == fpB.id && q == fpA.id)
        case other => fail("expected a fingerprint mismatch, got " + other)
      }
      val qB = FakeProvider.vector(fpB, r1.text, 8)
      val hits = right(LocalVectorQuery.query(dir, ResearcherProfile, qB, fpB, 1))
      assert(hits.map(_.vectorKey) == Vector(right(r1.vectorKey)))

      // Run D: researcher-profile gets a faulty 16-value provider under a new fingerprint.
      val d = run(dir, 4, configD)
      check(d, expectedD)
      assert(generationCount(dir) == 10)
      assert(selection(dir) == selC, "every selection stays")
      val rp = d.index(ResearcherProfile)
      assert(rp.outcome.isInstanceOf[CommitOutcome.Blocked])
      assert(rp.selectedAfter.contains(GenerationId(ResearcherProfile, fpB.id).value))
      val failedGen = store.info(GenerationId(ResearcherProfile, fpC.id)).get
      assert(!failedGen.selectable)
      assert(failedGen.lastValidation.exists(!_.passed))
      assert(d.rejections.size == 1)
      val rej = d.rejections.head
      assert(rej.code == "dimension-mismatch" && rej.permanent && rej.attempts == 1)
      assert(rej.vectorKey.contains(right(r1.vectorKey)))
      assert(liveSets(dir) == liveC)
      assert(liveSets(dir).values.flatMap(_.entries.map(_.contentRevision)).toSet == hashes.toSet)
      assert(d.exitCode == ExitCodes.CompletedWithRejections)
    }
  }
}
