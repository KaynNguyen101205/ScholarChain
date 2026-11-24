package scholarchain.adversarial.embedding

import java.nio.file.Files
import java.text.Normalizer

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.embedding._

import Emb._

// Work order P8-T1 item 2. Claims attacked (EMBEDDING-LOCAL.md, "Identity layers" and
// "Fingerprint encoding"): the content revision is SHA-256 of the exact UTF-8 bytes with no
// normalization; the vector key is chk1 (37 characters) and never contains the run ID or the model;
// every fingerprint field changes the fingerprint ID.
class KeysAndHashingSpec extends AnyFunSuite with TempDirs {

  private val r1 = runId(0x2001)
  private val r2 = runId(0x2002)

  private val nfc = Normalizer.normalize("Synthetic Café Zoë résumé profile", Normalizer.Form.NFC)
  private val nfd = Normalizer.normalize(nfc, Normalizer.Form.NFD)

  private val variants: Vector[(String, String)] = Vector(
    "ascii" -> "Synthetic plain ASCII profile text.",
    "nfc" -> nfc,
    "nfd" -> nfd,
    "lf" -> "Synthetic line one\nline two",
    "crlf" -> "Synthetic line one\r\nline two",
    "trailing-space" -> "Synthetic trailing whitespace ",
    "trailing-tab" -> "Synthetic trailing whitespace\t",
    "no-trailing" -> "Synthetic trailing whitespace",
    "nbsp" -> "Synthetic space",
    "space" -> "Synthetic space",
    "cjk" -> "合成研究者の紹介文 synthetic",
    "emoji" -> "Synthetic emoji 😀 profile",
    "bom" -> "﻿Synthetic leading BOM",
    "no-bom" -> "Synthetic leading BOM"
  )

  test("claim: NFC and NFD forms are different strings here (precondition of the attack)") {
    assert(nfc != nfd)
    assert(utf8(nfc).length != utf8(nfd).length)
  }

  test("claim: ContentRevision.of is sha256 of the exact UTF-8 bytes, no normalization") {
    variants.foreach { case (name, t) =>
      assert(ContentRevision.of(t) == revisionOf(t), name)
    }
    val revisions = variants.map { case (_, t) => ContentRevision.of(t) }
    assert(revisions.distinct.size == variants.size, "every variant must have its own revision")
  }

  test("claim: ContentRevision.of refuses an unpaired surrogate with IllegalArgumentException") {
    intercept[IllegalArgumentException](ContentRevision.of("Synthetic \ud800 lone surrogate"))
  }

  test(
    "claim: vector keys are chk1 of 37 characters, distinct per revision, free of run and model"
  ) {
    val keysRun1 = variants.map { case (n, t) =>
      key(unit(LogicalIndex.ResearcherProfile, "adv-hash-doc", t, r1))
    }
    val keysRun2 = variants.map { case (n, t) =>
      key(unit(LogicalIndex.ResearcherProfile, "adv-hash-doc", t, r2))
    }
    assert(keysRun1 == keysRun2, "the run ID must not change a vector key")
    assert(keysRun1.distinct.size == variants.size)
    keysRun1.foreach { k =>
      assert(k.length == 37, k)
      assert(k.matches("chk1:[0-9a-f]{32}"), k)
      assert(!k.contains(r1.value.stripPrefix("run-")))
    }
    // Same text, different logical index or document ID or ordinal gives a different key.
    val t = "Synthetic same text"
    val k0 = key(unit(LogicalIndex.ResearcherProfile, "adv-a", t, r1))
    assert(k0 != key(unit(LogicalIndex.PaperAbstract, "adv-a", t, r1)))
    assert(k0 != key(unit(LogicalIndex.ResearcherProfile, "adv-b", t, r1)))
    assert(k0 != key(unit(LogicalIndex.ResearcherProfile, "adv-a", t, r1, ordinal = 1)))
  }

  test("claim: stored documents keep the exact bytes of every variant and resolve unchanged") {
    val dir = tempDir("hash-store")
    val units = variants.map { case (n, t) =>
      unit(LogicalIndex.ResearcherProfile, "adv-variant-" + n, t, r1)
    }
    val report = ok(ingestion(dir).run(r1, units, all(honest(fp()))))
    assert(report.success, report.render)
    assert(report.overall.vectorsWritten == variants.size)
    val docs = new LocalDocumentStore(dir)
    variants.foreach { case (n, t) =>
      val rev = revisionOf(t)
      val file = documentFile(dir, rev)
      assert(Files.isRegularFile(file), n)
      assert(Files.readAllBytes(file).sameElements(utf8(t)), n)
      val pointer = LocalTextPointer.forRevision(rev).value
      assert(docs.resolve(pointer, rev) == Right(t), n)
    }
    // The live set holds one entry per variant, each at its own revision.
    val g = new LocalGenerationStore(dir)
    val sel = g.selected(LogicalIndex.ResearcherProfile).get
    val live = g.live(sel.generationId).entries
    assert(live.map(_.contentRevision).toSet == variants.map(v => revisionOf(v._2)).toSet)
  }

  test("claim: a unit whose declared revision is the NFC hash but whose text is NFD is rejected") {
    val dir = tempDir("hash-mismatch")
    val bad = unit(
      LogicalIndex.ResearcherProfile,
      "adv-mismatch",
      nfd,
      r1,
      revision = Some(revisionOf(nfc))
    )
    assert(bad.problems.nonEmpty)
    val p = honest(fp())
    val report = ok(ingestion(dir).run(r1, Vector(bad), all(p)))
    assert(!report.success)
    assert(report.exitCode == 2)
    assert(report.overall.rejected == 1)
    assert(report.overall.vectorsWritten == 0)
    assert(p.calls == 0)
    assert(report.rejections.forall(r => r.permanent && r.attempts == 0))
    assert(allVectorFiles(dir).isEmpty)
    assert(new LocalGenerationStore(dir).selected(LogicalIndex.ResearcherProfile).isEmpty)
  }

  test("claim: a unit with an unpaired surrogate is rejected without crashing the run") {
    val dir = tempDir("hash-surrogate")
    val bad = unit(
      LogicalIndex.ResearcherProfile,
      "adv-surrogate",
      "Synthetic \ud800 broken",
      r1,
      revision = Some(revisionOf("Synthetic broken"))
    )
    val good = unit(LogicalIndex.PaperAbstract, "adv-good", "Synthetic good text", r1)
    val report = ok(ingestion(dir).run(r1, Vector(bad, good), all(honest(fp()))))
    assert(report.overall.rejected == 1)
    assert(report.index(LogicalIndex.PaperAbstract).counts.vectorsWritten == 1)
    assert(report.exitCode == 2)
  }

  test(
    "claim: every fingerprint field changes the fingerprint ID; equal dimension never suffices"
  ) {
    val base = fp()
    val changed = Vector(
      "provider" -> base.copy(provider = "adv2"),
      "modelId" -> base.copy(modelId = "adv-model-b"),
      "modelVersion" -> base.copy(modelVersion = "2"),
      "dimension" -> base.copy(dimension = 9),
      "distanceMetric" -> base.copy(distanceMetric = DistanceMetric.Euclidean),
      "normalization" -> base.copy(normalization = "none"),
      "inputType" -> base.copy(inputType = "query"),
      "renderPolicyVersion" -> base.copy(renderPolicyVersion = "render-v2"),
      "chunkPolicyVersion" -> base.copy(chunkPolicyVersion = "chunk-v2")
    )
    assert(base.id.matches("efp1-[0-9a-f]{64}"), base.id)
    assert(base.id == fp().id, "fingerprint ID must be deterministic")
    val ids = changed.map { case (n, f) => n -> f.id }
    ids.foreach { case (n, id) => assert(id != base.id, n) }
    assert(ids.map(_._2).distinct.size == ids.size)
    // Shifting bytes between fields must not collide (length-framed encoding).
    assert(
      base.copy(provider = "ab", modelId = "c").id != base.copy(provider = "a", modelId = "bc").id
    )
  }

  test("claim: an invalid fingerprint has problems and its id throws IllegalArgumentException") {
    Vector(fp(dimension = 0), fp(dimension = 4097), fp(provider = ""), fp(modelId = "has space"))
      .foreach { f =>
        assert(f.problems.nonEmpty, f.toString)
        intercept[IllegalArgumentException](f.id)
      }
    assert(fp(dimension = 1).problems.isEmpty)
    assert(fp(dimension = 4096).problems.isEmpty)
  }
}
