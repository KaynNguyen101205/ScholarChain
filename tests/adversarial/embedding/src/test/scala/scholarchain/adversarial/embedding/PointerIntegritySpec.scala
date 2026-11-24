package scholarchain.adversarial.embedding

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.embedding._

import Emb._

// Work order P8-T1 item 10. Claims attacked (EMBEDDING-LOCAL.md, "On-disk layout", "Vector
// validation before write" and "Event log"): every live text pointer resolves and its hash
// verifies; a tampered stored document is detected by resolve, verify and put, and is never
// repaired; pointers are local:// and labeled local; every JSON file carries label and
// schemaVersion; metadata is compact and carries no long text.
class PointerIntegritySpec extends AnyFunSuite with TempDirs {

  private val f = fp()
  private val X = LogicalIndex.ResearcherProfile
  private val longText =
    ("Synthetic long document sentence for the P8-T1 metadata check. " * 30).trim

  private def populated(tag: String) = {
    val dir = tempDir(tag)
    val run = runId(0xa001)
    val units = corpus(run) :+ unit(LogicalIndex.PaperAbstract, "adv-long", longText, run)
    val report = ok(ingestion(dir).run(run, units, all(honest(f))))
    assert(report.success, report.render)
    (dir, run, units)
  }

  test("claim: every live vector's text pointer resolves and its hash verifies") {
    val (dir, _, units) = populated("pointers")
    val g = new LocalGenerationStore(dir)
    val docs = new LocalDocumentStore(dir)
    var checked = 0
    LogicalIndex.all.foreach { i =>
      val sel = g.selected(i).get
      val v = g.verify(sel.generationId)
      assert(v.ok, v.problems.toString)
      g.live(sel.generationId).entries.foreach { e =>
        val rec = g.readVector(sel.generationId, e.vectorKey).get
        val pointer = rec.metadata.str("textPointer").get
        assert(pointer == LocalTextPointer.Prefix + e.contentRevision.stripPrefix("sha256:"))
        assert(pointer.startsWith("local://documents/sha256/"))
        val text = docs.resolve(pointer, e.contentRevision).toOption.get
        assert(revisionOf(text) == e.contentRevision)
        assert(units.exists(u => u.text == text && key(u) == e.vectorKey))
        checked += 1
      }
    }
    assert(checked == 6)
  }

  test("claim: a tampered document is detected (resolve, verify, put) and never repaired") {
    val (dir, run, units) = populated("tamper")
    val target = units.head
    val file = documentFile(dir, target.contentRevision)
    val tampered = (target.text + " tampered").getBytes(StandardCharsets.UTF_8)
    Files.write(file, tampered)
    val docs = new LocalDocumentStore(dir)
    val pointer = LocalTextPointer.forRevision(target.contentRevision).value
    docs.resolve(pointer, target.contentRevision) match {
      case Left(e)  => assert(e.code == "document-hash-mismatch", e.toString)
      case Right(t) => fail("tampered text resolved: " + t)
    }
    val g = new LocalGenerationStore(dir)
    val sel = g.selected(X).get.generationId
    assert(!g.verify(sel).ok, "verify must report the tampered document")
    assert(docs.put(target.text).left.toOption.map(_.code) == Some("document-hash-mismatch"))
    assert(Files.readAllBytes(file).sameElements(tampered), "put must not repair")

    // A later ingestion of the same input must not silently repair it either.
    val run2 = runId(0xa002)
    ingestion(dir).run(run2, corpus(run2), all(honest(f)))
    assert(Files.readAllBytes(file).sameElements(tampered), "ingestion must not repair")
  }

  test(
    "claim: a new unit whose stored document address is already tampered is never selected unverified"
  ) {
    val dir = tempDir("tamper-before")
    val run = runId(0xa011)
    val u = unit(X, "adv-pre-tamper", "Synthetic text whose address is poisoned in advance", run)
    val file = documentFile(dir, u.contentRevision)
    Files.createDirectories(file.getParent)
    val junk = "poisoned bytes".getBytes(StandardCharsets.UTF_8)
    Files.write(file, junk)
    val report = ok(ingestion(dir).run(run, Vector(u), all(honest(f))))
    assert(Files.readAllBytes(file).sameElements(junk), "never repaired")
    val g = new LocalGenerationStore(dir)
    g.selected(X)
      .foreach(s => assert(g.verify(s.generationId).ok, "selected with a broken pointer"))
    assert(!report.success, "a unit whose text cannot be stored and verified is not a success")
  }

  test("claim: a missing document resolves to document-missing; malformed pointers are invalid") {
    val (dir, _, units) = populated("missing")
    val target = units(1)
    val pointer = LocalTextPointer.forRevision(target.contentRevision).value
    Files.delete(documentFile(dir, target.contentRevision))
    val docs = new LocalDocumentStore(dir)
    assert(
      docs.resolve(pointer, target.contentRevision).left.toOption.map(_.code) == Some(
        "document-missing"
      )
    )
    val hex = target.contentRevision.stripPrefix("sha256:")
    Vector(
      "s3://bucket/documents/sha256/" + hex,
      "local://documents/sha256/" + hex.toUpperCase,
      "local://documents/sha256/" + hex.take(63),
      "local://documents/sha256/../../../etc/passwd",
      "local://documents/sha1/" + hex,
      ""
    ).foreach { p =>
      val r = docs.resolve(p, target.contentRevision)
      assert(r.isLeft, p)
    }
    // A pointer that does not address the expected revision is refused.
    val other = units(2).contentRevision
    assert(docs.resolve(LocalTextPointer.forRevision(other).value, target.contentRevision).isLeft)
  }

  test(
    "claim: every persisted JSON file carries label and schemaVersion; pointers are labeled local"
  ) {
    val (dir, run, _) = populated("labels")
    val json = files(dir).filter(_.toString.endsWith(".json"))
    assert(json.nonEmpty)
    json.foreach { p =>
      val o = ujson.read(Files.readAllBytes(p)).obj
      assert(o.contains("label"), rel(dir, p))
      assert(o.contains("schemaVersion"), rel(dir, p))
    }
    val (events, _) = LocalEventLog.read(dir, run.value)
    assert(events.nonEmpty)
    events.foreach { e =>
      assert(
        e("label").str == "LOCAL-ONLY, RunLedger-compatible, not the Phase 7 RunLedger contract"
      )
      assert(e("schemaVersion").str == "p8l1-local-event-v1")
    }
    assert(LocalTextPointer.Label.contains("LOCAL-ONLY"))
    assert(LocalTextPointer.Label.toLowerCase.contains("not an s3"))
    val all =
      files(dir).map(p => new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).mkString
    assert(!all.contains("s3://"), "no state file may name an S3 location")
    assert(!all.toLowerCase.contains("arn:aws"), "no state file may name an AWS resource")
  }

  test("claim: vector metadata is compact - no string over 512 characters, no full long text") {
    val (dir, _, _) = populated("compact")
    val g = new LocalGenerationStore(dir)
    val gidP = g.selected(LogicalIndex.PaperAbstract).get.generationId
    val longKey = key(unit(LogicalIndex.PaperAbstract, "adv-long", longText, runId(0xa001)))
    val rec = g.readVector(gidP, longKey).get
    assert(longText.length > 1500)
    val metaJson = ujson.write(rec.metadata.toJson)
    assert(!metaJson.contains(longText.take(600)), "long text leaked into metadata")
    rec.metadata.values.values.foreach {
      case MetadataValue.Str(s)      => assert(s.length <= 512)
      case MetadataValue.StrList(xs) => xs.foreach(s => assert(s.length <= 512))
      case _                         => ()
    }
    Vector(
      "logicalDocumentId",
      "chunkOrdinal",
      "contentRevision",
      "textPointer",
      "sourcePointer",
      "fingerprintId",
      "runId",
      "renderPolicyVersion",
      "chunkPolicyVersion",
      "logicalIndex",
      "documentType",
      "modelId",
      "modelVersion"
    ).foreach(k => assert(rec.metadata.values.contains(k), k))
  }
}
