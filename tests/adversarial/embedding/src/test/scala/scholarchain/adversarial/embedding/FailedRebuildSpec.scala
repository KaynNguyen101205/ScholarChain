package scholarchain.adversarial.embedding

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.embedding._

import Emb._

// Work order P8-T1 item 9. Claims attacked (EMBEDDING-LOCAL.md, "Generations, selection, and
// already current"): a failed or incomplete generation is retained, marked not selectable
// (selectable false, lastValidation.passed false), and the previous selection and live set stay;
// a later run under the same fingerprint completes the generation and reuses its written vectors.
class FailedRebuildSpec extends AnyFunSuite with TempDirs {

  private val fa = fp(modelId = "adv-model-a")
  private val fb = fp(modelId = "adv-model-b")
  private val X = LogicalIndex.ResearcherProfile

  test("claim: a failed rebuild leaves the previous generation selected and byte-identical") {
    val dir = tempDir("failed-rebuild")
    val r1 = runId(0x9001)
    val r2 = runId(0x9002)
    val r3 = runId(0x9003)
    ok(ingestion(dir).run(r1, manyUnits(X, 3, r1), all(honest(fa))))
    val g = new LocalGenerationStore(dir)
    val genA = gid(X, fa)
    val genASnap = snapshot(dir, under = rel(dir, generationDir(dir, genA)))
    val selectedBytes = java.nio.file.Files.readAllBytes(
      dir.resolve("indexes").resolve(X.name).resolve("selected.json")
    )
    val probe = vec(fa.modelId, 8, manyUnits(X, 3, r1)(1).text)
    val hitsBefore = LocalVectorQuery.query(dir, X, probe, fa, 10)

    val units2 = manyUnits(X, 3, r2)
    val poisoned = units2(1).text
    val bad = scripted(fb) { (self, _, texts) =>
      Right(
        texts.map(t =>
          if (t == poisoned) self.honest(Vector(t)).head :+ 0.25f else self.honest(Vector(t)).head
        )
      )
    }
    val failed = ok(ingestion(dir).run(r2, units2, all(bad)))
    assert(!failed.success)
    assert(failed.exitCode == 2)
    assert(failed.rejections.map(_.code) == Vector("dimension-mismatch"))
    val ix = failed.index(X)
    assert(ix.outcome.wire == "BLOCKED")
    assert(ix.selectedAfter == ix.selectedBefore)
    assert(ix.counts.selectedGenerationChanged == 0)

    assert(g.selected(X).map(_.generationId) == Some(genA))
    assert(g.selected(X).map(_.selectedByRunId) == Some(r1.value))
    assert(
      java.nio.file.Files
        .readAllBytes(dir.resolve("indexes").resolve(X.name).resolve("selected.json"))
        .sameElements(selectedBytes)
    )
    val d = diff(genASnap, snapshot(dir, under = rel(dir, generationDir(dir, genA))))
    assert(d.isEmpty, d.mkString("\n"))
    val infoB = g.generations(X).find(_.id == gid(X, fb))
    assert(infoB.isDefined, "the failed generation is retained for inspection")
    assert(!infoB.get.selectable)
    assert(infoB.get.lastValidation.exists(!_.passed), infoB.toString)
    assert(LocalVectorQuery.query(dir, X, probe, fa, 10) == hitsBefore)
    assert(LocalVectorQuery.query(dir, X, vec(fb.modelId, 8, poisoned), fb, 10).isLeft)

    // A later run under the same fingerprint completes it, reusing the two written vectors.
    val good = honest(fb)
    val done = ok(ingestion(dir).run(r3, manyUnits(X, 3, r3), all(good)))
    assert(done.success, done.render)
    assert(good.calls == 1)
    assert(good.sent == Vector(poisoned))
    assert(done.index(X).counts.reusedVectors == 2)
    assert(done.index(X).counts.generationsCreated == 0)
    assert(g.selected(X).map(_.generationId) == Some(gid(X, fb)))
    assert(g.generations(X).find(_.id == gid(X, fb)).exists(_.selectable))
    // The superseded generation is still on disk.
    assert(diff(genASnap, snapshot(dir, under = rel(dir, generationDir(dir, genA)))).isEmpty)
  }

  test("claim: a failed update inside the selected generation keeps the old live set") {
    val dir = tempDir("failed-update")
    val r1 = runId(0x9011)
    val r2 = runId(0x9012)
    val u1 = unit(X, "adv-doc-d", "Synthetic revision one.", r1)
    ok(ingestion(dir).run(r1, Vector(u1), all(honest(fa))))
    val genA = gid(X, fa)
    val genRel = rel(dir, generationDir(dir, genA))
    // The live set (live.json) and the stored vectors are the claim; generation.json may record
    // the failed validation attempt (lastValidation) and is checked separately below.
    def liveAndVectors() =
      snapshot(dir, under = genRel).filterNot(_._1.endsWith("/generation.json")) ++
        snapshot(dir, under = "indexes/" + X.name).filter(_._1.endsWith("/selected.json"))
    val before = liveAndVectors()
    assert(before.keys.exists(_.endsWith("/live.json")))
    val p = scripted(fa) { (_, _, _) => Left(EmbeddingFailure.Permanent("p8t1 injected")) }
    val rep = ok(
      ingestion(dir).run(r2, Vector(unit(X, "adv-doc-d", "Synthetic revision two.", r2)), all(p))
    )
    assert(!rep.success)
    val after = liveAndVectors()
    assert(diff(before, after).isEmpty, diff(before, after).mkString("\n"))
    val g = new LocalGenerationStore(dir)
    assert(g.selected(X).map(_.generationId) == Some(genA))
    assert(
      g.generations(X).find(_.id == genA).exists(_.selectable),
      "the selected generation must stay selectable"
    )
    assert(g.live(genA).entries.map(_.vectorKey) == Vector(key(u1)))
    val hits = LocalVectorQuery.query(dir, X, vec(fa.modelId, 8, u1.text), fa, 5).toOption.get
    assert(hits.map(_.vectorKey) == Vector(key(u1)))
  }

  test("claim: a rebuild that exhausts transient retries is blocked and leaves the selection") {
    val dir = tempDir("failed-transient")
    val r1 = runId(0x9021)
    val r2 = runId(0x9022)
    ok(ingestion(dir).run(r1, manyUnits(X, 2, r1), all(honest(fa))))
    val p = scripted(fb) { (_, _, _) => Left(EmbeddingFailure.Transient("p8t1 injected")) }
    val rep = ok(ingestion(dir).run(r2, manyUnits(X, 2, r2), all(p)))
    assert(!rep.success)
    val g = new LocalGenerationStore(dir)
    assert(g.selected(X).map(_.generationId) == Some(gid(X, fa)))
    assert(g.generations(X).find(_.id == gid(X, fb)).forall(!_.selectable))
  }
}
