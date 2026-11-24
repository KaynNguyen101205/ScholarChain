package scholarchain.storage.embedding

// LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7
// vector/object/RunLedger ports are NOT YET PUBLISHED.

import java.nio.ByteBuffer
import java.nio.charset.{CharacterCodingException, CodingErrorAction, StandardCharsets}
import java.nio.file.{Files, Path}

import scholarchain.domain.IdHash

/** A pointer into the local document store: `local://documents/sha256/<64 hex>`. It is LOCAL ONLY:
  * it names a file under the state directory and never an S3 object.
  */
final case class LocalTextPointer(value: String) {
  override def toString: String = value
}

object LocalTextPointer {
  val Scheme = "local://"
  val Prefix = "local://documents/sha256/"
  val Label = "LOCAL-ONLY local document pointer; not an S3 location"

  def forRevision(contentRevision: String): LocalTextPointer =
    LocalTextPointer(Prefix + ContentRevision.hex(contentRevision))

  /** The 64 hex characters the pointer addresses, or the reason it is not a local pointer. */
  def hexOf(pointer: String): Either[String, String] =
    if (pointer == null || !pointer.startsWith(Prefix))
      Left("not a local document pointer (expected " + Prefix + "<64 hex>)")
    else {
      val hex = pointer.substring(Prefix.length)
      if (hex.length == 64 && hex.forall(c => (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')))
        Right(hex)
      else Left("malformed local document pointer")
    }
}

sealed abstract class DocumentStoreError(val code: String) {
  def detail: String
  override def toString: String = code + ": " + detail
}

object DocumentStoreError {
  final case class InvalidPointer(detail: String) extends DocumentStoreError("invalid-pointer")
  final case class Missing(detail: String) extends DocumentStoreError("document-missing")

  /** The stored bytes do not hash to the address or to the expected revision. */
  final case class HashMismatch(detail: String) extends DocumentStoreError("document-hash-mismatch")
  final case class NotUtf8(detail: String) extends DocumentStoreError("document-not-utf8")
}

/** Full text, stored separately from vector metadata, content-addressed by its revision under
  * `<state>/documents/sha256/<hex>.txt` as the exact UTF-8 bytes. A stored file is written once and
  * never overwritten; `put` of an existing address verifies the stored bytes first, and `resolve`
  * always recomputes the hash.
  */
final class LocalDocumentStore(stateDir: Path) {
  private val root = stateDir.resolve("documents").resolve("sha256")

  private def fileOf(hex: String): Path = root.resolve(hex + ".txt")

  /** Stores `text` and returns its pointer. Left when an existing file at the address has been
    * altered (it is never repaired by overwriting).
    */
  def put(text: String): Either[DocumentStoreError, LocalTextPointer] = {
    val bytes = text.getBytes(StandardCharsets.UTF_8)
    val revision = ContentRevision.of(text)
    val pointer = LocalTextPointer.forRevision(revision)
    val file = fileOf(ContentRevision.hex(revision))
    if (Files.isRegularFile(file)) {
      val stored = "sha256:" + IdHash.hex(IdHash.sha256(Files.readAllBytes(file)))
      if (stored == revision) Right(pointer)
      else
        Left(
          DocumentStoreError.HashMismatch(
            "stored document at " + pointer + " hashes to " + stored + "; it was altered"
          )
        )
    } else {
      LocalFiles.writeAtomic(file, bytes)
      Right(pointer)
    }
  }

  /** Reads the text at `pointer`, recomputes SHA-256 of the stored bytes and requires it to equal
    * both the pointer address and `expectedRevision`.
    */
  def resolve(pointer: String, expectedRevision: String): Either[DocumentStoreError, String] =
    LocalTextPointer.hexOf(pointer) match {
      case Left(reason) => Left(DocumentStoreError.InvalidPointer(reason))
      case Right(hex)   =>
        if (!ContentRevision.isWellFormed(expectedRevision))
          Left(DocumentStoreError.InvalidPointer("expected revision is not sha256:<64 hex>"))
        else if (ContentRevision.hex(expectedRevision) != hex)
          Left(
            DocumentStoreError.HashMismatch(
              "pointer " + pointer + " does not address revision " + expectedRevision
            )
          )
        else {
          val file = fileOf(hex)
          if (!Files.isRegularFile(file)) Left(DocumentStoreError.Missing(pointer))
          else {
            val bytes = Files.readAllBytes(file)
            val actual = "sha256:" + IdHash.hex(IdHash.sha256(bytes))
            if (actual != expectedRevision)
              Left(
                DocumentStoreError.HashMismatch(
                  "stored text at " + pointer + " hashes to " + actual + ", expected " +
                    expectedRevision
                )
              )
            else
              try
                Right(
                  StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString
                )
              catch {
                case e: CharacterCodingException =>
                  Left(DocumentStoreError.NotUtf8(pointer + ": " + e.getMessage))
              }
          }
        }
    }
}
