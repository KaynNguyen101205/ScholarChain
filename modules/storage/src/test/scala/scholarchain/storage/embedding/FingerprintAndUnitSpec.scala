package scholarchain.storage.embedding

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.config.VectorIndexes
import scholarchain.domain.{IdHash, StableIds}

import EmbeddingTestSupport._

class FingerprintAndUnitSpec extends AnyFunSuite {

  private val a = fingerprint("fake-hash-a")

  private def sha256Hex(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).map(b => f"${b & 0xff}%02x").mkString

  test("the five logical index names are exact and map one-to-one onto core VectorIndexes fields") {
    assert(
      LogicalIndex.all.map(_.name) == Vector(
        "researcher-profile-v1",
        "collaboration-community-v1",
        "paper-abstract-v1",
        "collaboration-path-v1",
        "topic-institution-summary-v1"
      )
    )
    val cfg = VectorIndexes("phys-r", "phys-c", "phys-a", "phys-p", "phys-t")
    assert(
      LogicalIndex.all.map(_.configuredName(cfg)) ==
        Vector("phys-r", "phys-c", "phys-a", "phys-p", "phys-t")
    )
    assert(LogicalIndex.all.forall(i => LogicalIndex.fromName(i.name).contains(i)))
    assert(LogicalIndex.fromName("researcher-profile-v2").isEmpty)
  }

  test("the fingerprint ID is SHA-256 of the documented framed canonical encoding") {
    val preimage =
      "39:scholarchain.p8l1.embedding-fingerprint,2:v1,4:fake,11:fake-hash-a,1:1,1:8," +
        "6:cosine,4:none,8:document,7:float32,9:render-v1,8:chunk-v1,"
    assert(
      EmbeddingFingerprint.canonicalEncoding(a).toVector ==
        preimage.getBytes(StandardCharsets.UTF_8).toVector
    )
    assert(a.id == "efp1-" + sha256Hex(preimage.getBytes(StandardCharsets.UTF_8)))
    assert(EmbeddingFingerprint.isId(a.id))
    assert(a.id == fingerprint("fake-hash-a").id)
  }

  test("every fingerprint field changes the ID, and equal dimension never makes two models equal") {
    val variants = Vector(
      a,
      a.copy(provider = "fake2"),
      a.copy(modelId = "fake-hash-b"),
      a.copy(modelVersion = "2"),
      a.copy(dimension = 9),
      a.copy(distanceMetric = DistanceMetric.Euclidean),
      a.copy(normalization = "l2"),
      a.copy(inputType = "query"),
      a.copy(renderPolicyVersion = "render-v2"),
      a.copy(chunkPolicyVersion = "chunk-v2")
    )
    assert(variants.map(_.id).distinct.size == variants.size)
    val b = fingerprint("fake-hash-b")
    assert(b.dimension == a.dimension)
    assert(b.id != a.id)
  }

  test("an invalid fingerprint is refused and has no ID") {
    assert(a.copy(dimension = 0).problems.nonEmpty)
    assert(a.copy(dimension = 4097).problems.nonEmpty)
    assert(a.copy(dimension = 1).problems.isEmpty)
    assert(a.copy(dimension = 4096).problems.isEmpty)
    assert(a.copy(modelId = "has space").problems.nonEmpty)
    assert(a.copy(distanceMetric = null).problems.nonEmpty)
    assert(a.copy(renderPolicyVersion = "render v1").problems.nonEmpty)
    intercept[IllegalArgumentException](a.copy(dimension = 0).id)
  }

  test("the content revision hashes the exact UTF-8 bytes with no normalization") {
    val composed = "café"
    val decomposed = "café"
    assert(ContentRevision.of(composed) != ContentRevision.of(decomposed))
    assert(ContentRevision.of("text") != ContentRevision.of("text "))
    assert(ContentRevision.of("text") != ContentRevision.of("text\n"))
    assert(
      ContentRevision.of(composed) == "sha256:" + sha256Hex(
        composed.getBytes(StandardCharsets.UTF_8)
      )
    )
    assert(ContentRevision.isWellFormed(ContentRevision.of(composed)))
  }

  test("storage recomputes the content revision and rejects a mismatch") {
    val u = unit(LogicalIndex.PaperAbstract, "work:W1", "Synthetic summary.")
    assert(u.problems.isEmpty)
    val wrong = u.copy(contentRevision = ContentRevision.of("other text"))
    assert(wrong.problems.exists(_.contains("does not match the text")))
    val malformed = u.copy(contentRevision = "sha256:ABC")
    assert(malformed.problems.exists(_.contains("contentRevision must be")))
    val provenanceHash = u.copy(provenance =
      right(
        scholarchain.domain.Provenance.create(
          "p8l1-synthetic-fixture",
          u.provenance.sources,
          None,
          renderRun,
          Some(RenderPolicy),
          None,
          None,
          Some(ContentRevision.of("different"))
        )
      )
    )
    assert(provenanceHash.problems.exists(_.contains("provenance.textHash")))
  }

  test("the vector key is core chk1 over document, index, type, ordinal and revision only") {
    val u = unit(LogicalIndex.ResearcherProfile, "researcher:R1", "Synthetic R1.")
    val key = right(u.vectorKey)
    val expected = right(
      StableIds.chunkId(
        "researcher:R1",
        "researcher-profile-v1",
        "researcher-profile",
        Some(0),
        u.contentRevision
      )
    ).value
    assert(key == expected)
    assert(key.startsWith("chk1:") && key.length == 37)
    assert(VectorKey.isWellFormed(key))
    // A different provenance run never changes the key.
    val otherRun = u.copy(provenance =
      right(
        scholarchain.domain.Provenance.create(
          "p8l1-synthetic-fixture",
          u.provenance.sources,
          None,
          runId(999),
          Some(RenderPolicy),
          None,
          None,
          None
        )
      )
    )
    assert(right(otherRun.vectorKey) == key)
    // Changed text gives a new revision and a new key; ordinal is part of the key.
    val changed = unit(LogicalIndex.ResearcherProfile, "researcher:R1", "Synthetic R1, revised.")
    assert(right(changed.vectorKey) != key)
    assert(right(u.copy(chunkOrdinal = 1).vectorKey) != key)
    assert(!VectorKey.isWellFormed("") && !VectorKey.isWellFormed("k" * 1025))
    assert(VectorKey.isWellFormed("k") && VectorKey.isWellFormed("k" * 1024))
  }

  test("a logical document ID may not carry the run ID or the content revision") {
    val u = unit(LogicalIndex.PaperAbstract, "work:W1", "Synthetic summary.")
    assert(
      u.copy(logicalDocumentId = "work:W1:" + renderRun.value).problems.exists(_.contains("run ID"))
    )
    val withHash = u.copy(logicalDocumentId = "work:" + ContentRevision.hex(u.contentRevision))
    assert(withHash.problems.exists(_.contains("content revision")))
  }

  test("structural validation reports every bad field") {
    val u = unit(LogicalIndex.PaperAbstract, "work:W1", "Synthetic summary.")
    assert(u.copy(chunkOrdinal = -1).problems.nonEmpty)
    assert(u.copy(text = "   ", contentRevision = ContentRevision.of("   ")).problems.nonEmpty)
    assert(u.copy(text = "a\ud800b").problems.exists(_.contains("well-formed")))
    assert(u.copy(logicalIndex = null).problems.nonEmpty)
    assert(u.copy(communityIds = Vector("c1", "c1")).problems.exists(_.contains("duplicates")))
    assert(u.copy(sourcePointer = "has space").problems.nonEmpty)
    assert(u.copy(provenance = null).problems.nonEmpty)
    assert(IdHash.textHash("x") == ContentRevision.of("x"))
  }
}
