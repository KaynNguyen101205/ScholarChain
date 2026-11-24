package scholarchain.adversarial.embedding

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.embedding._

import Emb._

// Work order P8-T1 item 4. Claims attacked (EMBEDDING-LOCAL.md, "Generations, selection, and
// already current"): already current needs the same complete fingerprint ID, never equal dimension
// alone; a new fingerprint builds a separate generation; the old generation is kept; an index with
// no input in the run is not touched even when its provider configuration changed.
class ModelChangeSpec extends AnyFunSuite with TempDirs {

  private val r1 = runId(0x4001)
  private val r2 = runId(0x4002)
  private val r3 = runId(0x4003)
  private val fa = fp(modelId = "adv-model-a")
  private val fb = fp(modelId = "adv-model-b")
  private val X = LogicalIndex.ResearcherProfile
  private val Y = LogicalIndex.TopicInstitutionSummary

  private def under(index: LogicalIndex) = "indexes/" + index.name

  test(
    "claim: same-dimension model change re-embeds, builds a separate generation, keeps the old"
  ) {
    val dir = tempDir("model-change")
    ok(ingestion(dir).run(r1, corpus(r1), all(honest(fa))))
    val g = new LocalGenerationStore(dir)
    val oldGen = gid(X, fa)
    val oldGenSnap = snapshot(dir, under = rel(dir, generationDir(dir, oldGen)))
    val ySnap = snapshot(dir, under = under(Y))
    assert(fa.dimension == fb.dimension)

    val pb = honest(fb)
    val pa = honest(fa)
    val providers: Map[LogicalIndex, EmbeddingProvider] =
      LogicalIndex.all.map(i => i -> (if (i == X) pb else pa)).toMap
    val report = ok(ingestion(dir).run(r2, corpus(r2), providers))
    assert(report.success, report.render)
    val cx = report.index(X).counts
    assert(cx.alreadyCurrent == 0, "equal dimension must not make a vector current")
    assert(cx.reusedVectors == 0)
    assert(cx.embeddingCalls == 1)
    assert(cx.vectorsWritten == 1)
    assert(cx.generationsCreated == 1)
    assert(cx.selectedGenerationChanged == 1)
    assert(pb.sent == Vector(corpus(r2).head.text))
    assert(pa.calls == 0, "the unchanged indexes are already current")
    assert(report.overall.alreadyCurrent == 4)

    assert(g.selected(X).map(_.generationId) == Some(gid(X, fb)))
    assert(g.generations(X).map(_.id).toSet == Set(oldGen, gid(X, fb)))
    val d = diff(oldGenSnap, snapshot(dir, under = rel(dir, generationDir(dir, oldGen))))
    assert(d.isEmpty, "old generation must stay byte-identical:\n" + d.mkString("\n"))
    assert(diff(ySnap, snapshot(dir, under = under(Y))).isEmpty, "unrelated index untouched")

    // The new generation holds only fingerprint-B vectors.
    val newLive = g.live(gid(X, fb)).entries
    assert(newLive.size == 1)
    newLive.foreach { e =>
      val v = g.readVector(gid(X, fb), e.vectorKey).get
      assert(v.fingerprintId == fb.id)
      assert(v.values == vec(fb.modelId, 8, corpus(r2).head.text))
    }
    // Query with the old model is refused at equal dimension.
    val q = LocalVectorQuery.query(dir, X, vec(fa.modelId, 8, corpus(r2).head.text), fa, 5)
    assert(q.left.toOption.map(_.code) == Some("fingerprint-mismatch"))
    val qb = LocalVectorQuery.query(dir, X, vec(fb.modelId, 8, corpus(r2).head.text), fb, 5)
    assert(qb.toOption.flatMap(_.headOption).map(_.vectorKey) == Some(key(corpus(r2).head)))
  }

  private val singleFieldChanges: Vector[(String, EmbeddingFingerprint)] = Vector(
    "modelVersion" -> fa.copy(modelVersion = "2"),
    "normalization" -> fa.copy(normalization = "none"),
    "inputType" -> fa.copy(inputType = "query"),
    "provider" -> fa.copy(provider = "adv2"),
    "distanceMetric" -> fa.copy(distanceMetric = DistanceMetric.Euclidean)
  )

  singleFieldChanges.foreach { case (field, changed) =>
    test(s"claim: a change of $field alone (same dimension) is never already current") {
      val dir = tempDir("field-" + field)
      ok(ingestion(dir).run(r1, corpus(r1), all(honest(fa))))
      val ySnap = snapshot(dir, under = under(Y))
      val p = honest(changed)
      // Only X has input; every index is configured with the changed fingerprint.
      val xUnits = corpus(r2).filter(_.logicalIndex == X)
      val report = ok(ingestion(dir).run(r2, xUnits, all(p)))
      assert(report.success, report.render)
      val cx = report.index(X).counts
      assert(cx.alreadyCurrent == 0)
      assert(cx.reusedVectors == 0)
      assert(cx.embeddingCalls == 1)
      assert(cx.generationsCreated == 1)
      assert(report.index(Y).outcome == CommitOutcome.NoInput)
      assert(diff(ySnap, snapshot(dir, under = under(Y))).isEmpty, "no-input index untouched")
      val g = new LocalGenerationStore(dir)
      assert(g.selected(X).map(_.generationId.fingerprintId) == Some(changed.id))
      assert(g.selected(Y).map(_.generationId.fingerprintId) == Some(fa.id))
    }
  }

  test("claim: switching back to an earlier fingerprint reuses its stored vectors, no new call") {
    val dir = tempDir("switch-back")
    val xUnits = (r: scholarchain.domain.RunId) => corpus(r).filter(_.logicalIndex == X)
    ok(ingestion(dir).run(r1, xUnits(r1), all(honest(fa))))
    ok(ingestion(dir).run(r2, xUnits(r2), all(honest(fb))))
    val p = honest(fa)
    val back = ok(ingestion(dir).run(r3, xUnits(r3), all(p)))
    assert(back.success, back.render)
    assert(p.calls == 0)
    assert(back.index(X).counts.reusedVectors == 1)
    assert(back.index(X).counts.generationsCreated == 0)
    val g = new LocalGenerationStore(dir)
    assert(g.selected(X).map(_.generationId) == Some(gid(X, fa)))
    assert(g.selected(X).map(_.selectedByRunId) == Some(r3.value))
  }
}
