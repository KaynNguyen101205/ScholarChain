package scholarchain.storage.embedding

import java.time.Instant

import org.scalatest.funsuite.AnyFunSuite

import EmbeddingTestSupport._
import LogicalIndex._

class DeterminismSpec extends AnyFunSuite {

  private val fp = fingerprint("fake-hash-a")

  private def units: Vector[EmbeddingWorkUnit] =
    fixtureUnits ++ (0 until 12).map(i =>
      unit(PaperAbstract, "work:W" + (i + 10), "Synthetic summary of work W" + (i + 10) + ".")
    )

  /** A fixed, documented permutation (reverse, then interleave halves). */
  private def reorder[A](xs: Vector[A]): Vector[A] = {
    val r = xs.reverse
    val (h1, h2) = r.splitAt(r.size / 2)
    h2.zipAll(h1, null.asInstanceOf[A], null.asInstanceOf[A]).flatMap { case (x, y) =>
      Vector(x, y).filter(_ != null)
    }
  }

  test("input reordering and a different clock give byte-identical state, reports and events") {
    withState { dir1 =>
      withState { dir2 =>
        val input = units
        val shuffled = reorder(input)
        assert(shuffled.toSet == input.toSet && shuffled != input)
        val r1 = right(
          new EmbeddingIngestion(
            dir1,
            clock = EventClock.fixed(Instant.parse("2026-01-01T00:00:00Z"))
          )
            .run(runId(7), input, allWith(fp))
        )
        val r2 = right(
          new EmbeddingIngestion(
            dir2,
            clock = EventClock.fixed(Instant.parse("2027-06-30T12:00:00Z"))
          )
            .run(runId(7), shuffled, allWith(fp))
        )
        assert(r1.render == r2.render)
        val prefixes = Vector("indexes/", "documents/", "runs/")
        val s1 = snapshot(dir1, prefixes)
        assert(s1.nonEmpty)
        assert(s1 == snapshot(dir2, prefixes))
        val e1 = LocalEventLog.read(dir1, runId(7).value)._1
        val e2 = LocalEventLog.read(dir2, runId(7).value)._1
        assert(e1.map(_("recordedAt")) != e2.map(_("recordedAt")))
        assert(e1.map(LocalEventLog.withoutTime) == e2.map(LocalEventLog.withoutTime))
      }
    }
  }

  test("an interrupted and resumed run ends with the same vectors, live sets and documents") {
    withState { dir1 =>
      withState { dir2 =>
        right(new EmbeddingIngestion(dir1).run(runId(8), units, allWith(fp)))
        val crashing = providers {
          case PaperAbstract => new FakeProvider(fp, maxBatchSize = 4, interruptOnCall = Some(2))
          case _             => new FakeProvider(fp)
        }
        intercept[InterruptedException](new EmbeddingIngestion(dir2).run(runId(8), units, crashing))
        val resumed = right(new EmbeddingIngestion(dir2).run(runId(8), reorder(units), allWith(fp)))
        assert(resumed.success)
        val prefixes = Vector("indexes/", "documents/")
        assert(snapshot(dir1, prefixes) == snapshot(dir2, prefixes))
      }
    }
  }

  test("a second process invocation of the same input under a new run ID changes nothing") {
    withState { dir =>
      right(new EmbeddingIngestion(dir).run(runId(9), units, allWith(fp)))
      val before = snapshot(dir, Vector("indexes/", "documents/"))
      val again = right(new EmbeddingIngestion(dir).run(runId(10), reorder(units), allWith(fp)))
      assert(again.overall.embeddingCalls == 0 && again.overall.vectorsWritten == 0)
      assert(again.overall.alreadyCurrent == again.overall.uniqueUnits)
      assert(snapshot(dir, Vector("indexes/", "documents/")) == before)
    }
  }
}
