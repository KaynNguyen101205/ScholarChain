package scholarchain.hadoop

import java.nio.charset.{Charset, StandardCharsets}

import scholarchain.domain.{WireEnum, WireEnumCompanion}

// Run-level results. A record-level problem is a RejectRecord and the run continues. Everything in
// this file ends the run before any job exists, because the framing or the input cannot be trusted.
// `detail` is a fixed description written by this code. It never holds a path or input text.

/** The reason of a `FRAMING_FAILED` refusal. */
enum FramingReason(val wire: String) {

  /** EOF inside a record, comment, CDATA, PI, tag, or an open prolog construct, or with the root
    * open. A stream that cannot be read to its end counts too. Unknown content may be missing.
    */
  case DocumentTruncated extends FramingReason("DOCUMENT_TRUNCATED")

  /** Non-whitespace content directly in the root. This covers text, CDATA, a DOCTYPE, and an end
    * tag that does not close the root: between records only whitespace, comments and PIs may
    * appear.
    */
  case TopLevelText extends FramingReason("TOP_LEVEL_TEXT")

  /** An element, text, or other markup after the root closed. */
  case ContentAfterRoot extends FramingReason("CONTENT_AFTER_ROOT")

  /** The input ended, or held something that cannot start a root, before any root element. */
  case NoRoot extends FramingReason("NO_ROOT")

  /** No close tag within `maxRecordBytes + maxResyncBytes` of the record's first byte. */
  case ResyncLimitExceeded extends FramingReason("RESYNC_LIMIT_EXCEEDED")

  /** More than `maxXmlDepth` open elements in one record. */
  case DepthLimitExceeded extends FramingReason("DEPTH_LIMIT_EXCEEDED")

  /** More than `maxPrologBytes` before the end of the root start tag. */
  case PrologLimitExceeded extends FramingReason("PROLOG_LIMIT_EXCEEDED")

  /** A compressed stream yielded more than `maxDecompressedBytes`. */
  case DecompressedLimitExceeded extends FramingReason("DECOMPRESSED_LIMIT_EXCEEDED")
}

/** Why an entity declaration, or a table as a whole, was refused. */
enum EntityRefusal(val wire: String) {

  /** `SYSTEM`, `PUBLIC` or `NDATA`. Such an identifier is never opened. */
  case ExternalEntity extends EntityRefusal("EXTERNAL_ENTITY")

  /** A parameter entity declaration or reference, including a `%` inside an entity value. */
  case ParameterEntity extends EntityRefusal("PARAMETER_ENTITY")

  /** An entity value holding `&name;`, or a character reference that resolves to `&`. */
  case NestedReference extends EntityRefusal("NESTED_REFERENCE")

  /** An entity value holding `<`, or a character reference that resolves to `<`. */
  case MarkupInValue extends EntityRefusal("MARKUP_IN_VALUE")

  /** A second declaration with a different value, or any declaration of a predefined name. */
  case Redefinition extends EntityRefusal("REDEFINITION")

  /** More than `maxEntityCount` distinct entities. */
  case TooManyEntities extends EntityRefusal("TOO_MANY_ENTITIES")

  /** A value above `maxEntityValueCodePoints`. */
  case ValueTooLong extends EntityRefusal("VALUE_TOO_LONG")

  /** A canonical table or a declarations file above `maxEntityTableBytes`. */
  case TableTooLarge extends EntityRefusal("TABLE_TOO_LARGE")

  /** Anything else this reader cannot accept. It fails closed rather than skip content. */
  case MalformedDeclaration extends EntityRefusal("MALFORMED_DECLARATION")
}

/** Where a set of entity declarations came from. */
enum DeclarationSource(val wire: String) {
  case InternalSubset extends DeclarationSource("INTERNAL_SUBSET")
  case DeclarationsFile extends DeclarationSource("DECLARATIONS_FILE")
  case CanonicalTable extends DeclarationSource("CANONICAL_TABLE")
}

/** A result that ends the run. `code` is the outcome's name, and `offset` is the byte offset where
  * the problem was found, in the stream's own basis, or in the file for a declarations file.
  */
sealed trait RunRefusal {
  def code: String
  def offset: Long
  def detail: String
}

final case class FramingFailed(reason: FramingReason, offset: Long, detail: String)
    extends RunRefusal {
  val code = "FRAMING_FAILED"
}

final case class UnsupportedEncoding(offset: Long, detail: String) extends RunRefusal {
  val code = "UNSUPPORTED_ENCODING"
}

final case class UnsupportedCompression(offset: Long, detail: String) extends RunRefusal {
  val code = "UNSUPPORTED_COMPRESSION"
}

/** Bytes after the last complete gzip member that do not begin another complete, valid member.
  * `offset` is a compressed offset: the position in the `.gz` file of the first such byte.
  */
final case class TrailingCompressedBytes(offset: Long, detail: String) extends RunRefusal {
  val code = "TRAILING_COMPRESSED_BYTES"
}

/** A path that Hadoop would split, re-encode or substitute, or one that is not absolute. Hadoop
  * reads a comma in a directory setting as a list separator, and re-encodes a space as `%20` when
  * it looks up map output, so neither can be handed to it. `offset` is the index of the character
  * in the path, and `detail` names it.
  */
final case class UnsafeRunPath(role: String, offset: Long, detail: String) extends RunRefusal {
  val code = "UNSAFE_RUN_PATH"
}

/** The rule every path handed to Hadoop must meet: absolute, and only ASCII letters, digits and
  * `/ . _ - =`. Anything else is refused before any write, rather than escaped, because each Hadoop
  * setting has its own parsing and none of them documents an escape that is safe for all.
  */
object HadoopPathSafety {

  private def allowed(c: Char): Boolean =
    (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') ||
      c == '/' || c == '.' || c == '_' || c == '-' || c == '='

  /** None when `path` may be handed to Hadoop, otherwise the refusal. */
  def check(role: String, path: java.nio.file.Path): Option[UnsafeRunPath] =
    if (!path.isAbsolute) Some(UnsafeRunPath(role, 0L, s"the $role is not an absolute path"))
    else {
      val text = path.toString
      text.indexWhere(c => !allowed(c)) match {
        case -1    => None
        case index =>
          val c = text.charAt(index)
          val shown = if (c >= 0x20 && c < 0x7f) s" '$c'" else ""
          Some(
            UnsafeRunPath(
              role,
              index.toLong,
              f"the $role holds U+${c.toInt}%04X$shown at index $index, which Hadoop may split, " +
                "re-encode or substitute"
            )
          )
      }
    }
}

final case class EntityTableRefused(
    reason: EntityRefusal,
    source: DeclarationSource,
    offset: Long,
    detail: String
) extends RunRefusal {
  val code = "ENTITY_TABLE_REFUSED"
}

/** The basis of every offset in a run's rejects and keys. */
sealed abstract class OffsetBasis(val wire: String) extends WireEnum

object OffsetBasis extends WireEnumCompanion[OffsetBasis]("OffsetBasis") {

  /** A byte position in the input file. */
  case object FileByte extends OffsetBasis("FILE_BYTE")

  /** A byte position in the decompressed stream. It says nothing about the compressed file. */
  case object DecompressedStream extends OffsetBasis("DECOMPRESSED_STREAM")

  val values: Vector[OffsetBasis] = Vector(FileByte, DecompressedStream)
}

/** The encodings the byte-level scanner may read. All are ASCII compatible, so every XML delimiter
  * is one byte and cannot occur inside a multi-byte character. This is a fact about UTF-8 and the
  * two single-byte encodings, and it is why nothing else is read here. The real dump's encoding
  * remains unverified.
  */
enum DocumentEncoding(val xmlName: String, val charset: Charset) {
  case Utf8 extends DocumentEncoding("UTF-8", StandardCharsets.UTF_8)
  case Iso88591 extends DocumentEncoding("ISO-8859-1", StandardCharsets.ISO_8859_1)
  case UsAscii extends DocumentEncoding("US-ASCII", StandardCharsets.US_ASCII)
}

object DocumentEncoding {

  /** The encoding named by an XML declaration, ignoring ASCII case. An alias is not recognized. */
  def fromDeclared(name: String): Option[DocumentEncoding] =
    values.find(_.xmlName.equalsIgnoreCase(name))
}
