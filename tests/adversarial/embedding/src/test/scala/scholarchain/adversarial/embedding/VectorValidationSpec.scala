package scholarchain.adversarial.embedding

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.embedding._

import Emb._

// Work order P8-T1 item 5. Claims attacked (EMBEDDING-LOCAL.md, "Vector validation before write"
// and "Manifest queue state machine"): wrong dimension, NaN, +/-Infinity, an all-zero cosine
// vector, and malformed or oversize metadata are permanent rejections after 1 attempt; nothing is
// written, nothing is marked successful, nothing is selected; the checks run in the documented
// order.
class VectorValidationSpec extends AnyFunSuite with TempDirs {

  private val r1 = runId(0x5001)
  private val f = fp()
  private val X = LogicalIndex.ResearcherProfile

  private def badOutput(name: String, expectedCode: String)(
      mutate: Vector[Float] => Vector[Float]
  ): Unit =
    test(s"claim: provider output '$name' is rejected as $expectedCode, permanent, 1 attempt") {
      val dir = tempDir("bad-" + name)
      val p = scripted(f) { (self, _, texts) => Right(self.honest(texts).map(mutate)) }
      val u = unit(X, "adv-bad-" + name, "Synthetic text for bad output " + name, r1)
      val report = ok(ingestion(dir).run(r1, Vector(u), all(p)))
      assert(!report.success)
      assert(report.exitCode == 2)
      assert(report.rejections.size == 1, report.render)
      val r = report.rejections.head
      assert(r.code == expectedCode, report.render)
      assert(r.permanent)
      assert(r.attempts == 1)
      assert(r.vectorKey == Some(key(u)))
      assert(p.calls == 1, "a permanent rejection is never retried")
      assert(report.overall.embeddingCalls == 1)
      assert(report.overall.vectorsWritten == 0)
      assert(allVectorFiles(dir).isEmpty, "nothing may be written")
      val q = queueItems(dir, r1, X)
      assert(q.map(_.state) == Vector(QueueState.FailedPermanent))
      assert(q.head.attempts == 1)
      val g = new LocalGenerationStore(dir)
      assert(g.selected(X).isEmpty, "nothing may be selected")
      assert(g.generations(X).forall(!_.selectable))
      val query = LocalVectorQuery.query(dir, X, vec(f.modelId, 8, u.text), f, 1)
      assert(query.left.toOption.map(_.code) == Some("no-selected-generation"))
    }

  badOutput("dimension-7", "dimension-mismatch")(_.take(7))
  badOutput("dimension-9", "dimension-mismatch")(v => v :+ 0.5f)
  badOutput("dimension-16", "dimension-mismatch")(v => v ++ v)
  badOutput("nan", "non-finite-value")(_.updated(3, Float.NaN))
  badOutput("plus-infinity", "non-finite-value")(_.updated(0, Float.PositiveInfinity))
  badOutput("minus-infinity", "non-finite-value")(_.updated(7, Float.NegativeInfinity))
  badOutput("all-zero", "zero-vector-cosine")(v => Vector.fill(v.size)(0.0f))
  badOutput("negative-zero", "zero-vector-cosine")(v => Vector.fill(v.size)(-0.0f))
  badOutput("dimension-and-nan", "dimension-mismatch")(v => (v :+ 0.1f).updated(0, Float.NaN))

  test("claim: a provider that returns fewer vectors than texts never yields success or a write") {
    val dir = tempDir("bad-count")
    val p = scripted(f) { (_, _, _) => Right(Vector.empty) }
    val u = unit(X, "adv-count", "Synthetic text for a short answer", r1)
    val report = ok(ingestion(dir).run(r1, Vector(u), all(p)))
    assert(!report.success)
    assert(report.overall.vectorsWritten == 0)
    assert(report.rejections.nonEmpty)
    assert(allVectorFiles(dir).isEmpty)
    assert(new LocalGenerationStore(dir).selected(X).isEmpty)
    assert(!queueItems(dir, r1, X).exists(_.state == QueueState.Succeeded))
  }

  test("claim: an all-zero vector is accepted under euclidean (the zero check is cosine-only)") {
    val dir = tempDir("zero-euclid")
    val fe = fp(metric = DistanceMetric.Euclidean)
    val p = scripted(fe) { (_, _, texts) => Right(texts.map(_ => Vector.fill(8)(0.0f))) }
    val report =
      ok(ingestion(dir).run(r1, Vector(unit(X, "adv-zero", "Synthetic zero", r1)), all(p)))
    assert(report.success, report.render)
    assert(report.overall.vectorsWritten == 1)
  }

  test(
    "claim: filterable metadata over the 2 KB reference limit is rejected as metadata-oversize"
  ) {
    val dir = tempDir("meta-oversize")
    val many = (1 to 64).toVector.map(researcher)
    val u =
      unit(X, "adv-many-ids", "Synthetic document with many researcher IDs", r1, researchers = many)
    val p = honest(f)
    val report = ok(ingestion(dir).run(r1, Vector(u), all(p)))
    assert(report.rejections.map(_.code) == Vector("metadata-oversize"), report.render)
    assert(report.rejections.head.permanent)
    assert(report.overall.vectorsWritten == 0)
    assert(allVectorFiles(dir).isEmpty)
    assert(new LocalGenerationStore(dir).selected(X).isEmpty)
  }

  test("claim: a malformed unit (non-token source pointer) is rejected, permanent, never written") {
    val dir = tempDir("meta-malformed")
    val u = unit(X, "adv-bad-pointer", "Synthetic text", r1, sourcePointer = Some("has a space"))
    assert(u.problems.nonEmpty)
    val report = ok(ingestion(dir).run(r1, Vector(u), all(honest(f))))
    assert(report.overall.rejected == 1)
    assert(report.rejections.head.permanent)
    assert(allVectorFiles(dir).isEmpty)
  }

  // ---- direct writes through the fake vector sink ------------------------------------------

  private def seeded(): (java.nio.file.Path, LocalGenerationStore, GenerationId, StoredVector) = {
    val dir = tempDir("direct")
    val u = unit(X, "adv-direct", "Synthetic direct write seed", r1)
    ok(ingestion(dir).run(r1, Vector(u), all(honest(f))))
    val g = new LocalGenerationStore(dir)
    val id = gid(X, f)
    (dir, g, id, g.readVector(id, key(u)).get)
  }

  private val freshKey = "chk1:" + "e" * 32

  private def refused(expected: String)(
      build: StoredVector => StoredVector
  )(implicit pos: org.scalactic.source.Position): Unit = {
    val (_, g, id, rec) = seeded()
    val candidate = build(rec)
    g.writeVector(id, f, candidate) match {
      case Left(r) => assert(r.code == expected, r.toString)
      case other   => fail(s"expected $expected, got $other")
    }
    if (
      candidate.vectorKey != null && candidate.vectorKey.nonEmpty && candidate.vectorKey.length <= 1024
    )
      assert(!Files.exists(g.vectorPath(id, candidate.vectorKey)), "nothing written")
  }

  private def meta(rec: StoredVector)(f: Map[String, MetadataValue] => Map[String, MetadataValue]) =
    rec.copy(vectorKey = freshKey, metadata = VectorMetadata(f(rec.metadata.values)))

  test("claim: control - a consistent record at a fresh key is written") {
    val (_, g, id, rec) = seeded()
    assert(g.writeVector(id, f, rec.copy(vectorKey = freshKey)) == Right(WriteOutcome.Written))
  }

  test("claim: key length outside 1..1024 is key-invalid") {
    refused("key-invalid")(_.copy(vectorKey = ""))
    refused("key-invalid")(_.copy(vectorKey = "k" * 1025))
  }

  test(
    "claim: a record of another fingerprint is fingerprint-mismatch, before the dimension check"
  ) {
    refused("fingerprint-mismatch")(r =>
      r.copy(
        vectorKey = freshKey,
        fingerprintId = fp(modelId = "other").id,
        values = r.values.take(3)
      )
    )
  }

  test("claim: a writeVector call whose fingerprint is not the generation's is refused") {
    val (_, g, id, rec) = seeded()
    val other = fp(modelId = "adv-other")
    assert(
      g.writeVector(id, other, rec.copy(vectorKey = freshKey, fingerprintId = other.id)).isLeft
    )
    assert(!Files.exists(g.vectorPath(id, freshKey)))
  }

  test("claim: declared record dimension disagreeing with the values is dimension-mismatch") {
    refused("dimension-mismatch")(r => r.copy(vectorKey = freshKey, dimension = 9))
  }

  test("claim: check order - non-finite is reported before zero and metadata problems") {
    refused("non-finite-value")(r =>
      meta(r)(_ - "textPointer").copy(values = Vector.fill(8)(0.0f).updated(2, Float.NaN))
    )
  }

  test("claim: an unknown metadata key is metadata-invalid") {
    refused("metadata-invalid")(meta(_)(_ + ("unexpectedKey" -> MetadataValue.Str("x"))))
  }

  test("claim: a missing non-filterable metadata key is metadata-invalid") {
    refused("metadata-invalid")(meta(_)(_ - "textPointer"))
  }

  test("claim: metadata that disagrees with the record (contentRevision) is metadata-invalid") {
    refused("metadata-invalid")(
      meta(_)(_ + ("contentRevision" -> MetadataValue.Str(revisionOf("other"))))
    )
  }

  test("claim: metadata that disagrees with the record (chunkOrdinal) is metadata-invalid") {
    refused("metadata-invalid")(meta(_)(_ + ("chunkOrdinal" -> MetadataValue.Num(5))))
  }

  test("claim: more than 50 metadata keys is metadata-oversize (size and count before schema)") {
    refused("metadata-oversize")(
      meta(_)(m => m ++ (1 to 51).map(i => s"extra$i" -> MetadataValue.Str("x")))
    )
  }

  test("claim: filterable metadata over 2 KB is metadata-oversize") {
    val ids = (1 to 80).toVector.map(i => researcher(i).value)
    refused("metadata-oversize")(meta(_)(_ + ("researcherIds" -> MetadataValue.StrList(ids))))
  }

  test("claim: a metadata string longer than 512 characters is refused and never written") {
    val (_, g, id, rec) = seeded()
    val long = "local-adv:" + "y" * 600
    val candidate = meta(rec)(_ + ("sourcePointer" -> MetadataValue.Str(long)))
    val result = g.writeVector(id, f, candidate)
    assert(
      result.left.toOption.map(_.code).exists(Set("metadata-oversize", "metadata-invalid")),
      result.toString
    )
    assert(!Files.exists(g.vectorPath(id, freshKey)))
  }
}
