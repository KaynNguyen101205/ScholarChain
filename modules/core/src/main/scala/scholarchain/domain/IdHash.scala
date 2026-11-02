package scholarchain.domain

import java.security.MessageDigest

/** The one place where a stable-ID preimage is framed and hashed.
  *
  * Framing (scheme `v1`). The preimage is a sequence of fields. Each field is written as
  * `<utf8ByteLength>:<utf8 bytes>,` where the length is a decimal number of UTF-8 bytes. The first
  * field is the domain tag, the second is the scheme version, and the formula's own fields follow
  * in the documented order. A field is never joined by a delimiter, because a delimiter can occur
  * inside a field, and the length prefix makes every field boundary unambiguous. An absent optional
  * field is the zero-length field `0:,`. Integers are written as decimal text. Doubles, timestamps,
  * wall clocks, and JSON text never enter a preimage.
  *
  * Hash. SHA-256 over the preimage bytes, through `java.security.MessageDigest`. A stable ID keeps
  * the first 128 bits as 32 lowercase hex characters. A text hash keeps the whole digest.
  */
object IdHash {

  /** One framed field: `<utf8ByteLength>:<utf8 bytes>,`. Primitive: throws NullPointerException for
    * null and IllegalArgumentException for an unpaired surrogate (see `Utf8.encode`). Every public
    * function that returns an Either validates its text before it reaches here.
    */
  def field(value: String): Array[Byte] = {
    val body = Utf8.encode(value)
    val head = Utf8.encode(body.length.toString + ":")
    val out = new Array[Byte](head.length + body.length + 1)
    System.arraycopy(head, 0, out, 0, head.length)
    System.arraycopy(body, 0, out, head.length, body.length)
    out(out.length - 1) = ','.toByte
    out
  }

  /** The preimage: tag, scheme version, then the formula's fields. */
  def preimage(tag: String, schemeVersion: String, fields: Vector[String]): Array[Byte] = {
    val parts = (Vector(tag, schemeVersion) ++ fields).map(field)
    val out = new Array[Byte](parts.map(_.length).sum)
    var offset = 0
    parts.foreach { part =>
      System.arraycopy(part, 0, out, offset, part.length)
      offset += part.length
    }
    out
  }

  def sha256(bytes: Array[Byte]): Array[Byte] = MessageDigest.getInstance("SHA-256").digest(bytes)

  def hex(bytes: Array[Byte]): String = {
    val digits = "0123456789abcdef"
    val sb = new java.lang.StringBuilder(bytes.length * 2)
    bytes.foreach { b =>
      sb.append(digits.charAt((b >> 4) & 0xf))
      sb.append(digits.charAt(b & 0xf))
    }
    sb.toString
  }

  /** First 128 bits of SHA-256 as 32 lowercase hex characters. */
  def digest128(preimage: Array[Byte]): String = hex(sha256(preimage).take(16))

  /** `<prefix>:<32 hex>` for the given formula. */
  def id(prefix: String, tag: String, schemeVersion: String, fields: Vector[String]): String =
    prefix + ":" + digest128(preimage(tag, schemeVersion, fields))

  /** `sha256:<64 hex>` over the UTF-8 bytes of the text itself. Not framed: it identifies content.
    */
  def textHash(text: String): String = "sha256:" + hex(sha256(Utf8.encode(text)))
}
