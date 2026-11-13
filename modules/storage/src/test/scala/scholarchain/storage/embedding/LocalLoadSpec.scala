package scholarchain.storage.embedding

import org.scalatest.funsuite.AnyFunSuite

import EmbeddingTestSupport._

/** Bounded local load test: 5,000 synthetic units (1,000 per logical index) in a temporary state
  * directory, fake provider, no network. It reports units and wall time and requires a second run
  * to embed 0. Wall time is reported, not asserted, because it depends on the machine.
  */
class LocalLoadSpec extends AnyFunSuite {

  private val UnitsPerIndex = 1000
  private val fp = fingerprint("fake-hash-load", dimension = 64)

  private def units: Vector[EmbeddingWorkUnit] =
    LogicalIndex.all.flatMap { index =>
      (0 until UnitsPerIndex).map { i =>
        unit(
          index,
          "load:" + index.name + ":" + i,
          "Synthetic load unit " + i + " of " + index.name + ". Synthetic text only."
        )
      }
    }

  test("5,000 synthetic units load within bounds, and a second run embeds 0") {
    withState { dir =>
      val input = units
      assert(input.size == 5000)
      val bounds = IngestionBounds.Default.copy(maxUnitsPerRun = 5000, maxBatchSize = 64)

      val t0 = System.nanoTime()
      val first = right(new EmbeddingIngestion(dir, bounds).run(runId(1), input, allWith(fp)))
      val firstMs = (System.nanoTime() - t0) / 1000000L

      val t1 = System.nanoTime()
      val second = right(new EmbeddingIngestion(dir, bounds).run(runId(2), input, allWith(fp)))
      val secondMs = (System.nanoTime() - t1) / 1000000L

      val vectorFiles =
        countFiles(dir.resolve("indexes"), ".json") - 5 * 3 // minus generation, live, selected
      val documentFiles = countFiles(dir.resolve("documents"), ".txt")
      val line =
        "P8-S1 LOAD-TEST units=" + input.size + " run1.embeddingCalls=" +
          first.overall.embeddingCalls + " run1.vectorsWritten=" + first.overall.vectorsWritten +
          " run1.wallMs=" + firstMs + " run2.alreadyCurrent=" + second.overall.alreadyCurrent +
          " run2.embeddingCalls=" + second.overall.embeddingCalls + " run2.vectorsWritten=" +
          second.overall.vectorsWritten + " run2.wallMs=" + secondMs + " vectorFiles=" +
          vectorFiles + " documentFiles=" + documentFiles
      info(line)
      println(line)

      assert(first.success && first.exitCode == 0)
      assert(first.overall.uniqueUnits == 5000 && first.overall.embeddingCalls == 5000)
      assert(first.overall.vectorsWritten == 5000 && first.overall.generationsCreated == 5)
      assert(first.overall.selectedGenerationChanged == 5)
      assert(vectorFiles == 5000 && documentFiles == 5000)
      assert(second.success)
      assert(second.overall.embeddingCalls == 0 && second.overall.vectorsWritten == 0)
      assert(second.overall.alreadyCurrent == 5000)
      assert(
        second.overall.generationsCreated == 0 && second.overall.selectedGenerationChanged == 0
      )
      val store = new LocalGenerationStore(dir)
      LogicalIndex.all.foreach { i =>
        val v = store.verify(store.selected(i).get.generationId)
        assert(v.ok && v.liveCount == UnitsPerIndex)
      }
    }
  }
}
