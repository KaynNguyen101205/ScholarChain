package scholarchain.storage.embedding

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import EmbeddingTestSupport._
import LogicalIndex._

class RevisionAndConflictSpec extends AnyFunSuite {

  private val fpA = fingerprint("fake-hash-a")
  private val fpB = fingerprint("fake-hash-b")

  private val r1 = unit(ResearcherProfile, "researcher:R1", "Synthetic R1, first revision.")
  private val r1v2 = unit(ResearcherProfile, "researcher:R1", "Synthetic R1, second revision.")
  private val r2 = unit(ResearcherProfile, "researcher:R2", "Synthetic R2.")

  test("changed text under the same fingerprint gets a new key; the old revision is retired") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      right(new EmbeddingIngestion(dir).run(runId(1), Vector(r1, r2), allWith(fpA)))
      val gid = GenerationId(ResearcherProfile, fpA.id)
      val oldKey = right(r1.vectorKey)
      val newKey = right(r1v2.vectorKey)
      assert(oldKey != newKey)

      val report = right(new EmbeddingIngestion(dir).run(runId(2), Vector(r1v2, r2), allWith(fpA)))
      val c = report.index(ResearcherProfile).counts
      assert(c.embeddingCalls == 1 && c.vectorsWritten == 1 && c.alreadyCurrent == 1)
      assert(
        c.revisionsRetired == 1 && c.selectedGenerationChanged == 0 && c.generationsCreated == 0
      )
      assert(report.index(ResearcherProfile).outcome == CommitOutcome.LiveSetUpdated)
      assert(report.success)

      val live = store.live(gid)
      assert(live.entries.map(_.vectorKey).toSet == Set(newKey, right(r2.vectorKey)))
      assert(live.retired.map(r => (r.vectorKey, r.replacedByKey)) == Vector((oldKey, newKey)))
      assert(Files.exists(store.vectorPath(gid, oldKey)), "the old revision is kept, not deleted")
      val retiredEvents = LocalEventLog
        .read(dir, runId(2).value)
        ._1
        .filter(_("eventType").str == "revision-retired")
      assert(retiredEvents.map(_("vectorKey").str) == Vector(oldKey))

      // A query never returns two revisions of one logical chunk.
      val q = FakeProvider.vector(fpA, r1.text, 8)
      val hits = right(LocalVectorQuery.query(dir, ResearcherProfile, q, fpA, 10))
      assert(hits.map(_.chunk).distinct.size == hits.size && hits.size == 2)
      assert(!hits.exists(_.vectorKey == oldKey))
      assert(store.verify(gid).ok)
    }
  }

  test("units absent from the input are kept live and reported, never deleted") {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      right(new EmbeddingIngestion(dir).run(runId(1), Vector(r1, r2), allWith(fpA)))
      val report = right(new EmbeddingIngestion(dir).run(runId(2), Vector(r1), allWith(fpA)))
      val ri = report.index(ResearcherProfile)
      assert(ri.counts.absentFromInput == 1)
      assert(ri.absentFromInput == Vector(r2.logicalChunk))
      assert(ri.outcome == CommitOutcome.Unchanged)
      val gid = GenerationId(ResearcherProfile, fpA.id)
      assert(store.live(gid).entries.map(_.chunk).toSet == Set(r1.logicalChunk, r2.logicalChunk))
      assert(Files.exists(store.vectorPath(gid, right(r2.vectorKey))))
      val events = LocalEventLog.read(dir, runId(2).value)._1.map(_("eventType").str)
      assert(events.contains("absent-from-input-retained"))
    }
  }

  test("two inputs of one logical chunk with different text are a rejected input conflict") {
    withState { dir =>
      val provider = new FakeProvider(fpA)
      val report = right(
        new EmbeddingIngestion(dir).run(
          runId(1),
          Vector(r1, r1v2, r2),
          Map(ResearcherProfile -> provider)
        )
      )
      val c = report.index(ResearcherProfile).counts
      assert(c.inputUnits == 3 && c.uniqueUnits == 1 && c.duplicateInputs == 0 && c.rejected == 2)
      assert(report.rejections.map(_.code) == Vector("input-conflict", "input-conflict"))
      assert(report.rejections.forall(r => r.permanent && r.attempts == 0))
      assert(!provider.textsSent.contains(r1.text) && !provider.textsSent.contains(r1v2.text))
      assert(report.index(ResearcherProfile).outcome.isInstanceOf[CommitOutcome.Blocked])
      assert(new LocalGenerationStore(dir).selected(ResearcherProfile).isEmpty)
      assert(report.exitCode == ExitCodes.CompletedWithRejections)
      // The same text with different fields is also a conflict, not a duplicate.
      val other = r2.copy(sourcePointer = "synthetic-fixture:other")
      val second = right(
        new EmbeddingIngestion(dir).run(runId(2), Vector(r2, other), allWith(fpA))
      )
      assert(second.rejections.map(_.code).distinct == Vector("input-conflict"))
      assert(second.overall.duplicateInputs == 0)
    }
  }

  test(
    "an existing vector key holding different text is a collision; the file is not overwritten"
  ) {
    withState { dir =>
      val store = new LocalGenerationStore(dir)
      val gid = store.create(ResearcherProfile, fpA, runId(1).value).id
      // Plant a vector for researcher:R2 at researcher:R1's key.
      val key = right(r1.vectorKey)
      val planted = StoredVector(
        key,
        r2.logicalChunk,
        r2.contentRevision,
        fpA.id,
        8,
        FakeProvider.vector(fpA, r2.text, 8),
        VectorMetadataSchema.forUnit(
          r2,
          fpA,
          fpA.id,
          LocalTextPointer.forRevision(r2.contentRevision),
          runId(1).value
        ),
        r2.provenance
      )
      assert(store.writeVector(gid, fpA, planted) == Right(WriteOutcome.Written))
      val before = Files.readAllBytes(store.vectorPath(gid, key)).toVector
      val provider = new FakeProvider(fpA)
      val report =
        right(
          new EmbeddingIngestion(dir).run(runId(2), Vector(r1), Map(ResearcherProfile -> provider))
        )
      assert(report.rejections.map(_.code) == Vector("key-collision"))
      assert(provider.calls == 0)
      assert(Files.readAllBytes(store.vectorPath(gid, key)).toVector == before)
      assert(
        LocalEventLog.read(dir, runId(2).value)._1.exists(_("eventType").str == "key-collision")
      )
      assert(!report.success)
    }
  }

  test("switching back to an earlier model reuses its generation without re-embedding") {
    withState { dir =>
      val units = Vector(r1, r2)
      right(new EmbeddingIngestion(dir).run(runId(1), units, allWith(fpA)))
      right(new EmbeddingIngestion(dir).run(runId(2), units, allWith(fpB)))
      val back = allWith(fpA)
      val report = right(new EmbeddingIngestion(dir).run(runId(3), units, back))
      val c = report.index(ResearcherProfile).counts
      assert(c.embeddingCalls == 0 && c.reusedVectors == 2 && c.alreadyCurrent == 0)
      assert(c.selectedGenerationChanged == 1 && c.generationsCreated == 0)
      assert(
        new LocalGenerationStore(dir).selected(ResearcherProfile).map(_.generationId) ==
          Some(GenerationId(ResearcherProfile, fpA.id))
      )
    }
  }

  test("a unit whose policy versions differ from the fingerprint's is rejected") {
    withState { dir =>
      val stale =
        unit(PaperAbstract, "work:W1", "Synthetic W1.").copy(renderPolicyVersion = "render-v0")
      val report = right(new EmbeddingIngestion(dir).run(runId(1), Vector(stale), allWith(fpA)))
      assert(report.rejections.map(_.code) == Vector("policy-version-mismatch"))
      assert(report.overall.embeddingCalls == 0)
    }
  }
}
