package scholarchain.adversarial.embedding

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.embedding._

import Emb._

// Work order P8-T1 item 6. Claims attacked (EMBEDDING-LOCAL.md, "Query check"): a query whose
// fingerprint ID differs from the selected generation's is refused even at equal dimension; a
// wrong dimension, non-finite values, an all-zero cosine vector, topK outside 1..100 and a missing
// selection are refused; ranking is cosine descending with ties broken by key.
class QueryCompatibilitySpec extends AnyFunSuite with TempDirs {

  private val r1 = runId(0x6001)
  private val fa = fp(modelId = "adv-model-a")
  private val X = LogicalIndex.ResearcherProfile

  private lazy val state = {
    val d = tempDir("query")
    val us = manyUnits(X, 4, r1) ++ Vector(
      unit(X, "adv-twin-1", "Synthetic identical twin text.", r1),
      unit(X, "adv-twin-2", "Synthetic identical twin text.", r1)
    )
    val report = ok(ingestion(d).run(r1, us, all(honest(fa))))
    assert(report.success, report.render)
    (d, us)
  }
  private def dir = state._1
  private def units = state._2

  private def q(v: Vector[Float], f: EmbeddingFingerprint = fa, k: Int = 10) =
    LocalVectorQuery.query(dir, X, v, f, k)

  private def code(r: Either[QueryError, Vector[QueryHit]]): Option[String] =
    r.left.toOption.map(_.code)

  test("claim: a compatible query returns the exact text's vector first with cosine ~ 1") {
    val target = units(2)
    val hits = q(vec(fa.modelId, 8, target.text)).toOption.get
    assert(hits.head.vectorKey == key(target))
    assert(math.abs(hits.head.score - 1.0) < 1e-6)
    assert(hits.map(_.rank) == (1 to hits.size).toVector)
    assert(hits.map(_.score) == hits.map(_.score).sortBy(-_))
  }

  test("claim: equal scores break ties by vector key") {
    val twins = units.takeRight(2)
    val hits = q(vec(fa.modelId, 8, twins.head.text)).toOption.get
    val top2 = hits.take(2)
    assert(top2.map(_.vectorKey).toSet == twins.map(key).toSet)
    assert(top2(0).score == top2(1).score)
    assert(top2(0).vectorKey < top2(1).vectorKey)
  }

  Vector(
    "modelId" -> fa.copy(modelId = "adv-model-b"),
    "modelVersion" -> fa.copy(modelVersion = "2"),
    "normalization" -> fa.copy(normalization = "none"),
    "inputType" -> fa.copy(inputType = "query"),
    "provider" -> fa.copy(provider = "adv2")
  ).foreach { case (field, other) =>
    test(s"claim: a query fingerprint differing only in $field is refused at equal dimension") {
      val r = q(vec(other.modelId, 8, units.head.text), other)
      assert(code(r) == Some("fingerprint-mismatch"), r.toString)
      r match {
        case Left(QueryError.FingerprintMismatch(sel, qry)) =>
          assert(sel == fa.id && qry == other.id)
        case x => fail(x.toString)
      }
    }
  }

  test("claim: a query vector of the wrong dimension is refused (invalid-query)") {
    val v = vec(fa.modelId, 8, units.head.text)
    assert(code(q(v.take(7))) == Some("invalid-query"))
    assert(code(q(v :+ 0.1f)) == Some("invalid-query"))
    assert(code(q(Vector.empty)) == Some("invalid-query"))
  }

  test("claim: a query fingerprint of another dimension is refused") {
    val f16 = fp(modelId = fa.modelId, dimension = 16)
    val r = q(vec(fa.modelId, 16, units.head.text), f16)
    assert(code(r).exists(Set("fingerprint-mismatch", "invalid-query")), r.toString)
  }

  test("claim: NaN, infinite and all-zero cosine query vectors are refused") {
    val v = vec(fa.modelId, 8, units.head.text)
    assert(code(q(v.updated(1, Float.NaN))) == Some("invalid-query"))
    assert(code(q(v.updated(1, Float.PositiveInfinity))) == Some("invalid-query"))
    assert(code(q(v.updated(1, Float.NegativeInfinity))) == Some("invalid-query"))
    assert(code(q(Vector.fill(8)(0.0f))) == Some("invalid-query"))
  }

  test("claim: topK must be in 1..100") {
    val v = vec(fa.modelId, 8, units.head.text)
    assert(code(q(v, k = 0)) == Some("invalid-query"))
    assert(code(q(v, k = -1)) == Some("invalid-query"))
    assert(code(q(v, k = 101)) == Some("invalid-query"))
    assert(q(v, k = 1).toOption.get.size == 1)
    assert(q(v, k = 100).toOption.get.size == units.size)
  }

  test("claim: an index without a selection is refused (no-selected-generation)") {
    val r = LocalVectorQuery.query(dir, LogicalIndex.PaperAbstract, vec(fa.modelId, 8, "x"), fa, 1)
    assert(code(r) == Some("no-selected-generation"))
  }

  test("claim: an invalid query fingerprint is refused, never thrown") {
    val r = LocalVectorQuery.query(dir, X, vec(fa.modelId, 8, "x"), fp(dimension = 0), 1)
    assert(code(r) == Some("invalid-query"))
  }
}
