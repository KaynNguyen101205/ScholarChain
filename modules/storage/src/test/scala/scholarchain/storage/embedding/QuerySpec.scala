package scholarchain.storage.embedding

import org.scalatest.funsuite.AnyFunSuite

import EmbeddingTestSupport._
import LogicalIndex._

/** Fake-contract evidence only: the fake vectors carry no semantic meaning. */
class QuerySpec extends AnyFunSuite {

  private val fpA = fingerprint("fake-hash-a")
  private val fpB = fingerprint("fake-hash-b")

  private val units =
    (1 to 5).toVector.map(i =>
      unit(PaperAbstract, "work:W" + i, "Synthetic summary of work W" + i + ".")
    )

  test("a query with a different fingerprint of equal dimension is refused with a typed error") {
    withState { dir =>
      right(new EmbeddingIngestion(dir).run(runId(1), units, allWith(fpA)))
      val q = FakeProvider.vector(fpB, units(0).text, 8)
      LocalVectorQuery.query(dir, PaperAbstract, q, fpB, 3) match {
        case Left(e @ QueryError.FingerprintMismatch(sel, qf)) =>
          assert(sel == fpA.id && qf == fpB.id && e.code == "fingerprint-mismatch")
        case other => fail("expected a fingerprint mismatch, got " + other)
      }
    }
  }

  test("brute-force cosine top-k returns the exact unit first, scores descending, ties by key") {
    withState { dir =>
      right(new EmbeddingIngestion(dir).run(runId(1), units, allWith(fpA)))
      units.foreach { u =>
        val hits = right(
          LocalVectorQuery.query(dir, PaperAbstract, FakeProvider.vector(fpA, u.text, 8), fpA, 5)
        )
        assert(hits.head.vectorKey == right(u.vectorKey))
        assert(math.abs(hits.head.score - 1.0) < 1e-6)
        assert(hits.map(_.rank) == (1 to 5).toVector)
        assert(hits.map(_.score) == hits.map(_.score).sorted.reverse)
        val store = new LocalDocumentStore(dir)
        assert(right(store.resolve(hits.head.textPointer, hits.head.contentRevision)) == u.text)
      }
    }
  }

  test("euclidean generations rank by ascending distance") {
    withState { dir =>
      val e = fingerprint("fake-hash-e", metric = DistanceMetric.Euclidean)
      right(new EmbeddingIngestion(dir).run(runId(1), units, allWith(e)))
      val hits = right(
        LocalVectorQuery.query(dir, PaperAbstract, FakeProvider.vector(e, units(2).text, 8), e, 5)
      )
      assert(hits.head.vectorKey == right(units(2).vectorKey) && hits.head.score == 0.0)
      assert(hits.map(_.score) == hits.map(_.score).sorted)
    }
  }

  test("invalid queries are refused: no selection, dimension, non-finite, zero, topK bounds") {
    withState { dir =>
      val q = FakeProvider.vector(fpA, "x", 8)
      assert(
        LocalVectorQuery
          .query(dir, PaperAbstract, q, fpA, 1)
          .left
          .exists(_.code == "no-selected-generation")
      )
      right(new EmbeddingIngestion(dir).run(runId(1), units, allWith(fpA)))
      def code(v: Vector[Float], k: Int = 1) =
        LocalVectorQuery.query(dir, PaperAbstract, v, fpA, k).left.map(_.code)
      assert(code(q.take(7)) == Left("invalid-query"))
      assert(code(q.updated(0, Float.NaN)) == Left("invalid-query"))
      assert(code(q.updated(1, Float.PositiveInfinity)) == Left("invalid-query"))
      assert(code(Vector.fill(8)(0f)) == Left("invalid-query"))
      assert(code(q, 0) == Left("invalid-query"))
      assert(code(q, 101) == Left("invalid-query"))
      assert(code(q, 100).isRight)
    }
  }
}
