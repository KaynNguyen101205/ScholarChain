package scholarchain.adversarial.embedding

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.embedding._

import Emb._

// Work order P8-T1 item 3. Claims attacked (EMBEDDING-LOCAL.md, "Key and collision policy" and
// "Identity layers"): changed text gets a new revision and key and retires the old one without
// deleting it; one live entry per logical chunk; within one run, conflicting inputs for one chunk
// are all rejected as input-conflict; a key that holds a different chunk or revision is a permanent
// key-collision and the stored file is unchanged; a logical document ID that contains the run ID or
// the content revision is rejected.
class RevisionCollisionSpec extends AnyFunSuite with TempDirs {

  private val r1 = runId(0x3001)
  private val r2 = runId(0x3002)
  private val r3 = runId(0x3003)
  private val f = fp()
  private val X = LogicalIndex.ResearcherProfile
  private val t1 = "Synthetic revision one of document D."
  private val t2 = "Synthetic revision two of document D."

  test(
    "claim: changed text gets a new key, retires the old revision, keeps its file, one live entry"
  ) {
    val dir = tempDir("rev-change")
    val u1 = unit(X, "adv-doc-d", t1, r1)
    val other = unit(X, "adv-doc-e", "Synthetic document E.", r1)
    ok(ingestion(dir).run(r1, Vector(u1, other), all(honest(f))))
    val g = new LocalGenerationStore(dir)
    val genId = gid(X, f)
    val k1 = key(u1)
    val k1Bytes = Files.readAllBytes(g.vectorPath(genId, k1))

    val u2 = unit(X, "adv-doc-d", t2, r2)
    val k2 = key(u2)
    assert(k1 != k2)
    val p = honest(f)
    val report = ok(
      ingestion(dir).run(r2, Vector(u2, unit(X, "adv-doc-e", "Synthetic document E.", r2)), all(p))
    )
    assert(report.success, report.render)
    assert(p.sent == Vector(t2), "only the changed text is embedded")
    val c = report.index(X).counts
    assert(c.revisionsRetired == 1)
    assert(c.vectorsWritten == 1)
    assert(c.alreadyCurrent == 1)
    assert(g.selected(X).map(_.generationId) == Some(genId), "same fingerprint, same generation")

    val live = g.live(genId)
    val forD = live.entries.filter(_.chunk.logicalDocumentId == "adv-doc-d")
    assert(forD.map(_.vectorKey) == Vector(k2), "exactly one live entry, at the new revision")
    assert(live.entries.map(_.chunk).distinct.size == live.entries.size)
    val retired = live.retired.filter(_.vectorKey == k1)
    assert(retired.size == 1)
    assert(retired.head.replacedByKey == k2)
    assert(retired.head.retiredByRunId == r2.value)
    assert(
      Files.readAllBytes(g.vectorPath(genId, k1)).sameElements(k1Bytes),
      "old vector kept as is"
    )

    val (events, _) = LocalEventLog.read(dir, r2.value)
    assert(events.exists(e => e.value.get("eventType").exists(_.str == "revision-retired")))

    val hits = LocalVectorQuery.query(dir, X, vec(f.modelId, 8, t1), f, 100)
    assert(hits.isRight)
    assert(!hits.toOption.get.exists(_.vectorKey == k1), "a retired revision is never returned")
  }

  test("claim: reverting to an earlier revision reuses the identical stored vector, no collision") {
    val dir = tempDir("rev-revert")
    ok(ingestion(dir).run(r1, Vector(unit(X, "adv-doc-d", t1, r1)), all(honest(f))))
    ok(ingestion(dir).run(r2, Vector(unit(X, "adv-doc-d", t2, r2)), all(honest(f))))
    val p = honest(f)
    val back = ok(ingestion(dir).run(r3, Vector(unit(X, "adv-doc-d", t1, r3)), all(p)))
    assert(back.success, back.render)
    assert(!back.rejections.exists(_.code == "key-collision"))
    assert(p.calls == 0, "the identical vector is already stored in the target generation")
    assert(back.overall.reusedVectors == 1)
    val g = new LocalGenerationStore(dir)
    val live = g.live(gid(X, f)).entries
    assert(live.map(_.vectorKey) == Vector(key(unit(X, "adv-doc-d", t1, r3))))
  }

  test("claim: two inputs for one chunk with different text in one run are all input-conflict") {
    val dir = tempDir("conflict-text")
    val p = honest(f)
    val a = unit(X, "adv-doc-d", t1, r1)
    val b = unit(X, "adv-doc-d", t2, r1)
    val okUnit = unit(LogicalIndex.PaperAbstract, "adv-paper", "Synthetic paper.", r1)
    val report = ok(ingestion(dir).run(r1, Vector(a, okUnit, b), all(p)))
    val rx = report.rejections.filter(_.logicalIndex.contains(X.name))
    assert(rx.size == 2, report.render)
    assert(rx.forall(r => r.code == "input-conflict" && r.permanent && r.attempts == 0))
    assert(!p.sent.contains(t1) && !p.sent.contains(t2))
    assert(report.exitCode == 2)
    val c = report.index(X).counts
    assert(c.inputUnits == 2)
    assert(c.inputUnits == c.uniqueUnits + c.duplicateInputs + c.rejected, report.render)
    assert(new LocalGenerationStore(dir).selected(X).isEmpty)
    assert(report.index(LogicalIndex.PaperAbstract).outcome == CommitOutcome.Selected)
  }

  test("claim: same text but different fields for one chunk in one run are input-conflict") {
    val dir = tempDir("conflict-fields")
    val a = unit(X, "adv-doc-d", t1, r1)
    val b = unit(X, "adv-doc-d", t1, r1, researchers = Vector(researcher(7)))
    val p = honest(f)
    val report = ok(ingestion(dir).run(r1, Vector(a, b), all(p)))
    assert(report.rejections.count(_.code == "input-conflict") == 2, report.render)
    assert(p.calls == 0)
    assert(report.overall.vectorsWritten == 0)
    assert(report.overall.duplicateInputs == 0, "a field difference is not an exact duplicate")
  }

  test("claim: an exact duplicate counts as a duplicate input and is embedded once") {
    val dir = tempDir("dup")
    val a = unit(X, "adv-doc-d", t1, r1)
    val p = honest(f)
    val report = ok(ingestion(dir).run(r1, Vector(a, a, a), all(p)))
    assert(report.success)
    assert(report.overall.inputUnits == 3)
    assert(report.overall.uniqueUnits == 1)
    assert(report.overall.duplicateInputs == 2)
    assert(report.overall.embeddingCalls == 1)
    assert(p.sent == Vector(t1))
  }

  test(
    "claim: a stored key holding a different chunk is a permanent key-collision; file unchanged"
  ) {
    val dir = tempDir("collision-stored")
    val d1 = unit(X, "adv-doc-d", t1, r1)
    val e = unit(X, "adv-doc-e", "Synthetic document E.", r1)
    ok(ingestion(dir).run(r1, Vector(d1, e), all(honest(f))))
    val g = new LocalGenerationStore(dir)
    val genId = gid(X, f)
    val liveBefore = g.live(genId)

    // Plant, at the key that D's next revision will need, a vector record of chunk E.
    val d2 = unit(X, "adv-doc-d", t2, r2)
    val kNew = key(d2)
    val eJson = ujson.read(Files.readAllBytes(g.vectorPath(genId, key(e))))
    eJson("vectorKey") = kNew
    val planted = ujson.write(eJson).getBytes(StandardCharsets.UTF_8)
    Files.write(g.vectorPath(genId, kNew), planted)
    assert(g.readVector(genId, kNew).map(_.chunk.logicalDocumentId) == Some("adv-doc-e"))

    val report = ok(
      ingestion(dir)
        .run(r2, Vector(d2, unit(X, "adv-doc-e", "Synthetic document E.", r2)), all(honest(f)))
    )
    val coll = report.rejections.filter(_.code == "key-collision")
    assert(coll.size == 1, report.render)
    assert(coll.head.permanent)
    assert(coll.head.vectorKey == Some(kNew))
    assert(report.exitCode == 2)
    assert(Files.readAllBytes(g.vectorPath(genId, kNew)).sameElements(planted), "never overwritten")
    assert(g.live(genId) == liveBefore, "the live set keeps D at revision one")
  }

  test("claim: writeVector refuses a different chunk at an existing key and never overwrites") {
    val dir = tempDir("collision-direct")
    val d1 = unit(X, "adv-doc-d", t1, r1)
    val e = unit(X, "adv-doc-e", "Synthetic document E.", r1)
    ok(ingestion(dir).run(r1, Vector(d1, e), all(honest(f))))
    val g = new LocalGenerationStore(dir)
    val genId = gid(X, f)
    val recD = g.readVector(genId, key(d1)).get
    val recE = g.readVector(genId, key(e)).get
    val pathD = g.vectorPath(genId, key(d1))
    val before = Files.readAllBytes(pathD)
    g.writeVector(genId, f, recE.copy(vectorKey = key(d1))) match {
      case Left(r) => assert(r.code == "key-collision", r.toString)
      case other   => fail("expected key-collision, got " + other)
    }
    assert(g.writeVector(genId, f, recD) == Right(WriteOutcome.AlreadyPresent))
    assert(Files.readAllBytes(pathD).sameElements(before))
  }

  test("claim: a logical document ID that contains the run ID is rejected and nothing is written") {
    val dir = tempDir("docid-run")
    val bad = unit(X, "adv-doc-" + r1.value, t1, r1)
    assert(bad.problems.exists(_.contains("run ID")), bad.problems.toString)
    val p = honest(f)
    val report = ok(ingestion(dir).run(r1, Vector(bad), all(p)))
    assert(report.overall.rejected == 1)
    assert(report.rejections.head.permanent)
    assert(p.calls == 0)
    assert(allVectorFiles(dir).isEmpty)
    assert(report.exitCode == 2)
  }

  test("claim: a logical document ID that contains the content revision is rejected") {
    val dir = tempDir("docid-rev")
    val hex = revisionOf(t1).stripPrefix("sha256:")
    val bad = unit(X, "adv-doc-" + hex, t1, r1)
    assert(bad.problems.nonEmpty)
    val p = honest(f)
    val report = ok(ingestion(dir).run(r1, Vector(bad), all(p)))
    assert(report.overall.rejected == 1)
    assert(p.calls == 0)
    assert(allVectorFiles(dir).isEmpty)
  }
}
