package scholarchain.storage.common

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

import scholarchain.domain.IdHash
import scholarchain.domain.Text
import scholarchain.domain.UnsignedUtf8
import scholarchain.domain.Utf8
import scholarchain.domain.WireJson
import scholarchain.domain.WireValue
import scholarchain.domain.WireValue.*

/** The canonical serialization behind every storage content hash.
  *
  * Rules (storage-canonical-json-v1):
  *   - The value is a core `WireValue` tree, so numbers keep their exact text and no number is ever
  *     re-read as a Double.
  *   - Object keys are sorted by unsigned UTF-8 byte order (core `UnsignedUtf8`), recursively. A
  *     repeated key is a programming error and throws IllegalArgumentException; JSON parsed through
  *     core `WireJson.parse` cannot contain one.
  *   - Array order is preserved: arrays are ordered data.
  *   - Strings are escaped as ujson escapes them, without Unicode escaping, and encoded as UTF-8.
  *   - The compact form has no whitespace. The pretty form, used for human-readable stored files,
  *     has two-space indentation, `": "` after a key, and one trailing newline.
  *
  * A content hash is `sha256:` plus 64 lowercase hex characters of SHA-256 over the UTF-8 bytes of
  * the compact form (the same shape as core `IdHash.textHash`). The pretty form is never hashed as
  * a record identity; stored files are hashed over their exact bytes by [[ContentHash.ofBytes]].
  */
object CanonicalJson {

  val Version = "storage-canonical-json-v1"

  /** The same tree with every object's keys in unsigned UTF-8 order. */
  def canonical(value: WireValue): WireValue =
    value match {
      case WObject(fields) =>
        val names = fields.map(_._1)
        if (names.distinct.size != names.size)
          throw new IllegalArgumentException(
            "canonical JSON: repeated key in " + names.mkString("[", ", ", "]")
          )
        WObject(
          fields
            .sortWith((a, b) => UnsignedUtf8.compare(a._1, b._1) < 0)
            .map { case (k, v) => (k, canonical(v)) }
        )
      case WArray(items) => WArray(items.map(canonical))
      case other         => other
    }

  /** Compact canonical text. */
  def render(value: WireValue): String = WireJson.render(canonical(value))

  /** Pretty canonical text with a trailing newline. */
  def pretty(value: WireValue): String = {
    val sb = new java.lang.StringBuilder
    prettyInto(canonical(value), sb, 0)
    sb.append('\n')
    sb.toString
  }

  private def escaped(s: String): String = ujson.write(ujson.Str(s))

  private def indent(sb: java.lang.StringBuilder, level: Int): Unit = {
    var i = 0
    while (i < level) {
      sb.append("  ")
      i += 1
    }
  }

  private def prettyInto(value: WireValue, sb: java.lang.StringBuilder, level: Int): Unit =
    value match {
      case WObject(fields) if fields.isEmpty => sb.append("{}")
      case WArray(items) if items.isEmpty    => sb.append("[]")
      case WObject(fields)                   =>
        sb.append("{\n")
        fields.zipWithIndex.foreach { case ((k, v), i) =>
          indent(sb, level + 1)
          sb.append(escaped(k)).append(": ")
          prettyInto(v, sb, level + 1)
          if (i < fields.size - 1) sb.append(',')
          sb.append('\n')
        }
        indent(sb, level)
        sb.append('}')
      case WArray(items) =>
        sb.append("[\n")
        items.zipWithIndex.foreach { case (v, i) =>
          indent(sb, level + 1)
          prettyInto(v, sb, level + 1)
          if (i < items.size - 1) sb.append(',')
          sb.append('\n')
        }
        indent(sb, level)
        sb.append(']')
      case other => sb.append(WireJson.render(other))
    }
}

/** SHA-256 content checksums, always written `sha256:<64 lowercase hex>`. */
object ContentHash {

  val Prefix = "sha256:"

  def ofBytes(bytes: Array[Byte]): String = Prefix + IdHash.hex(IdHash.sha256(bytes))

  /** Over the UTF-8 bytes of the text. Equal to core `IdHash.textHash`. */
  def ofText(text: String): String = IdHash.textHash(text)

  /** Over the compact canonical form of the tree. */
  def ofWire(value: WireValue): String = ofText(CanonicalJson.render(value))

  def isValid(hash: String): Boolean = hash != null && Text.isTextHash(hash)

  /** The 64 hex characters after the prefix. */
  def hexOf(hash: String): String = hash.substring(Prefix.length)
}

/** Immutable bytes with value equality and a lazily computed checksum. */
final class ByteContent private (private val bytes: Array[Byte]) {

  def size: Int = bytes.length

  def toArray: Array[Byte] = bytes.clone()

  lazy val checksum: String = ContentHash.ofBytes(bytes)

  /** Strict UTF-8 decoding: malformed input is a Left, never a replacement character. */
  def decodeUtf8: Either[String, String] = {
    val decoder = StandardCharsets.UTF_8
      .newDecoder()
      .onMalformedInput(CodingErrorAction.REPORT)
      .onUnmappableCharacter(CodingErrorAction.REPORT)
    try Right(decoder.decode(ByteBuffer.wrap(bytes)).toString)
    catch { case e: CharacterCodingException => Left("content is not valid UTF-8: " + e) }
  }

  override def equals(other: Any): Boolean =
    other match {
      case that: ByteContent => java.util.Arrays.equals(bytes, that.bytes)
      case _                 => false
    }

  override def hashCode: Int = java.util.Arrays.hashCode(bytes)

  override def toString: String = "ByteContent(" + bytes.length + " bytes, " + checksum + ")"
}

object ByteContent {

  def apply(bytes: Array[Byte]): ByteContent = new ByteContent(bytes.clone())

  /** Strict UTF-8 encoding through core `Utf8`: an unpaired surrogate throws. */
  def utf8(text: String): ByteContent = new ByteContent(Utf8.encode(text))
}
