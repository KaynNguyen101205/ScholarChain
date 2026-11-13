package scholarchain.storage.embedding

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import EmbeddingTestSupport._

class DocumentStoreSpec extends AnyFunSuite {

  private val text = "Synthetic researcher R1 profile, café → R2."

  test("put stores the exact UTF-8 bytes under a pointer labeled local, and resolve returns them") {
    withState { dir =>
      val store = new LocalDocumentStore(dir)
      val pointer = right(store.put(text))
      val revision = ContentRevision.of(text)
      assert(pointer.value == "local://documents/sha256/" + ContentRevision.hex(revision))
      assert(pointer.value.startsWith(LocalTextPointer.Scheme))
      assert(LocalTextPointer.Label.contains("LOCAL-ONLY"))
      assert(LocalTextPointer.Label.contains("not an S3 location"))
      assert(right(store.resolve(pointer.value, revision)) == text)
      val file = dir.resolve("documents/sha256/" + ContentRevision.hex(revision) + ".txt")
      assert(Files.readAllBytes(file).toVector == text.getBytes(StandardCharsets.UTF_8).toVector)
      // Idempotent: a second put verifies and does not rewrite.
      assert(right(store.put(text)) == pointer)
    }
  }

  test("a tampered stored text is detected on resolve and never repaired by put") {
    withState { dir =>
      val store = new LocalDocumentStore(dir)
      val pointer = right(store.put(text))
      val revision = ContentRevision.of(text)
      val file = dir.resolve("documents/sha256/" + ContentRevision.hex(revision) + ".txt")
      Files.write(file, "Tampered text.".getBytes(StandardCharsets.UTF_8))
      store.resolve(pointer.value, revision) match {
        case Left(e: DocumentStoreError.HashMismatch) => assert(e.detail.contains("hashes to"))
        case other                                    => fail("expected HashMismatch, got " + other)
      }
      assert(store.put(text).left.exists(_.isInstanceOf[DocumentStoreError.HashMismatch]))
      assert(new String(Files.readAllBytes(file), StandardCharsets.UTF_8) == "Tampered text.")
    }
  }

  test("missing, malformed, non-local and mismatched pointers are refused") {
    withState { dir =>
      val store = new LocalDocumentStore(dir)
      val revision = ContentRevision.of(text)
      val pointer = LocalTextPointer.forRevision(revision).value
      assert(
        store.resolve(pointer, revision).left.exists(_.isInstanceOf[DocumentStoreError.Missing])
      )
      assert(
        store
          .resolve("s3://bucket/key", revision)
          .left
          .exists(_.isInstanceOf[DocumentStoreError.InvalidPointer])
      )
      assert(
        store
          .resolve("local://documents/sha256/../../etc/passwd", revision)
          .left
          .exists(_.isInstanceOf[DocumentStoreError.InvalidPointer])
      )
      right(store.put(text))
      val other = ContentRevision.of("other")
      assert(
        store.resolve(pointer, other).left.exists(_.isInstanceOf[DocumentStoreError.HashMismatch])
      )
    }
  }
}
