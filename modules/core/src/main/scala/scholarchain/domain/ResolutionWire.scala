package scholarchain.domain

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// Shared helpers and ID types of the contracts that policy `researcher-resolution-v1` (DRAFT,
// modules/entity-resolution/policy/researcher-resolution-v1.md) asks of shared modules/core. Shared
// source for the `core` (Scala 3) and `core212` (Scala 2.12) variants: it uses no syntax or library
// API that exists in only one of them, and no file, clock, locale or default charset.
//
// As for `sia1`, `eio1`, `mc1` and the other additive IDs, the prefixes `md2` and `rqi1` are
// deliberately NOT added to IdGrammar.ReservedPrefixes (policy section 9, "ID type, no reserved
// prefix"): every existing codec keeps its accepted input, and each dedicated type alone validates
// its values. A reader classifies an ID by the declared type of its field, never by a prefix test.

/** The ID of one `match-decision-v2` record: `md2:<32 lowercase hex>` (policy section 9 #3). */
sealed abstract case class MatchDecisionV2Id(value: String) extends StableIdValue
object MatchDecisionV2Id extends IdCompanion[MatchDecisionV2Id]("matchDecisionV2Id") {
  protected def wrap(value: String): MatchDecisionV2Id = new MatchDecisionV2Id(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("md2", value)) None else Some("must be md2:<32 lowercase hex>")
}

/** The ID of one `review-queue-item-v1` record: `rqi1:<32 lowercase hex>` (policy section 4.4). */
sealed abstract case class ReviewQueueItemId(value: String) extends StableIdValue
object ReviewQueueItemId extends IdCompanion[ReviewQueueItemId]("reviewQueueItemId") {
  protected def wrap(value: String): ReviewQueueItemId = new ReviewQueueItemId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("rqi1", value)) None else Some("must be rqi1:<32 lowercase hex>")
}

/** Strict UTF-8 decoding of bytes: malformed or unmappable input is refused, never replaced with
  * U+FFFD (policy section 7.6 readers (a) and (g); record 266 R-A). `new String(bytes, UTF_8)`
  * replaces silently, so no reader of these contracts may use it.
  */
object StrictUtf8 {

  def decode(bytes: Array[Byte]): Either[Vector[ValidationError], String] =
    if (bytes == null) Left(Vector(ValidationError("$", "bytes must not be null")))
    else {
      val decoder = StandardCharsets.UTF_8
        .newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
      try Right(decoder.decode(ByteBuffer.wrap(bytes)).toString)
      catch {
        case _: CharacterCodingException =>
          Left(Vector(ValidationError("$", "the bytes are not well-formed UTF-8")))
      }
    }
}

/** Lexical forms shared by the resolution contracts. Pure and total: no file is opened, no
  * attribute read and no path resolved.
  */
object ResolutionLex {
  import WireValue._

  /** Exactly 64 lowercase hex characters, no prefix (`componentDigest`, `inputDigest`). */
  def isHex64(s: String): Boolean = s != null && s.length == 64 && IdGrammar.isLowerHex(s, 0)

  /** True when `value` is null or `Some(null)`. The decoders never yield either, and the encoders
    * dereference the content of a `Some`, so every producer of these contracts refuses both with a
    * Left (record 302 finding 2). The test is on the boxed reference, so an `Option[Double]` or
    * `Option[Int]` holding a boxed null is caught instead of being unboxed to zero.
    */
  def isNullOption(value: Option[_]): Boolean = value == null || value.exists(_ == null)

  /** True when `values` is null or holds a null element, boxed primitives included. */
  def hasNull(values: Vector[_]): Boolean = values == null || values.exists(_ == null)

  /** Adds an error at `path` when `isNullOption(value)`. */
  def noNullOption(e: Errors, path: String, value: Option[_]): Unit =
    if (value == null) e.add(path, "must not be null")
    else e.when(value.exists(_ == null), path, "must not be Some(null)")

  /** A JSON number token as RFC 8259 writes it: an optional `-`, an integer part with no leading
    * zero, an optional fraction and an optional exponent. Only a hand-built tree can hold any other
    * number text; the parser never yields one.
    */
  def isJsonNumber(text: String): Boolean =
    text != null && JsonNumber.pattern.matcher(text).matches()

  private val JsonNumber = "-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?".r

  /** A count in the one form of policy section 2.2 "Numeric forms" item (2): ASCII digits only,
    * with no sign, fraction, exponent or leading zero (`0` is `0`), within a signed 64-bit integer.
    * So `-0`, `00`, `1.0`, `1e0` and 9223372036854775808 are refused. None for any other text.
    */
  def countText(text: String): Option[Long] =
    if (
      text == null || text.isEmpty || text.length > 19 ||
      !text.forall(c => c >= '0' && c <= '9') || (text.length > 1 && text.charAt(0) == '0')
    ) None
    else {
      val n = BigInt(text)
      if (n.isValidLong) Some(n.toLong) else None
    }

  /** The decimal text of a count, as written by `countText`'s inverse. */
  def countString(n: Long): String = n.toString

  private def failAt(r: ObjReader, key: String, message: String): Nothing =
    throw new DecodeFailure(Vector(ValidationError(r.at(key), message)))

  private val CountMessage =
    "expected a count: a JSON number of ASCII digits with no sign, fraction, exponent or leading " +
      "zero, within a signed 64-bit integer"

  /** Reads a required count member strictly (never `ObjReader.long`, which accepts `-0`). */
  def count(r: ObjReader, key: String): Long =
    r.value(key) match {
      case WNumber(text) =>
        countText(text).getOrElse(failAt(r, key, CountMessage + ", got " + text))
      case other => failAt(r, key, CountMessage + ", got " + WireJson.describe(other))
    }

  /** A count member that may be JSON null. */
  def optCount(r: ObjReader, key: String): Option[Long] =
    r.value(key) match {
      case WNull => None
      case _     => Some(count(r, key))
    }

  /** A JSON array of counts. */
  def countVector(r: ObjReader, key: String): Vector[Long] =
    r.array(key).zipWithIndex.map {
      case (WNumber(text), i) =>
        countText(text).getOrElse(failAt(r, key + "[" + i + "]", CountMessage + ", got " + text))
      case (other, i) =>
        failAt(r, key + "[" + i + "]", CountMessage + ", got " + WireJson.describe(other))
    }

  /** A JSON array of IDs that may itself be JSON null. */
  def optIdVector[A](r: ObjReader, key: String, c: IdCompanion[A]): Option[Vector[A]] =
    r.value(key) match {
      case WNull => None
      case _     => Some(r.idVector(key, c))
    }

  /** A JSON array of strings that may itself be JSON null. */
  def optStrings(r: ObjReader, key: String): Option[Vector[String]] = r.optStringVector(key)

  /** None when `values` is strictly ascending under UnsignedUtf8 (so distinct), otherwise the
    * reason. Total: a null or ill-formed element is a reason, never an exception.
    */
  def ascendingProblem(values: Vector[String]): Option[String] =
    if (values == null) Some("must not be null")
    else if (values.exists(v => v == null || !Text.isWellFormed(v)))
      Some("must hold only well-formed strings")
    else if (!UnsignedUtf8.isStrictlyAscending(values))
      Some("must be distinct and sorted under unsigned UTF-8 byte order")
    else None

  def ascending(e: Errors, path: String, values: Vector[String]): Unit =
    ascendingProblem(values).foreach(m => e.add(path, m))

  def ascendingIds(e: Errors, path: String, values: Vector[_ <: StableIdValue]): Unit =
    if (values == null) e.add(path, "must not be null")
    else if (values.exists(_ == null)) e.add(path, "must not contain null elements")
    else ascending(e, path, values.map(_.value))

  /** The `runDir` lexical pin (policy section 7.6, record 239 A.9): as decoded from JSON, a string
    * that starts with `/`, contains no U+0000 and is well-formed UTF-16. No path is resolved.
    */
  def runDirProblem(s: String): Option[String] =
    if (s == null) Some("must not be null")
    else if (!Text.isWellFormed(s)) Some("must be well-formed (no unpaired surrogate)")
    else if (!s.startsWith("/")) Some("must be an absolute path starting with /")
    else if (s.indexOf('\u0000') >= 0) Some("must not contain U+0000")
    else None

  /** The lexical part of the listed-path rule (policy section 2.1, item 1 of "Lexical codec checks
    * and file-system gate checks"), for one path as decoded from JSON: non-empty, well-formed,
    * split at `/` into segments none of which is empty, `.` or `..`, no segment containing U+0000,
    * and not equal to `ownName` (the completion's own file name). Every other code point, control
    * characters included, is lexically legal. Repeats across paths are checked by the caller.
    */
  def listedPathProblem(path: String, ownName: String): Option[String] =
    if (path == null) Some("must not be null")
    else if (path.isEmpty) Some("must not be empty")
    else if (!Text.isWellFormed(path)) Some("must be well-formed (no unpaired surrogate)")
    else if (path.indexOf('\u0000') >= 0) Some("must not contain U+0000")
    else {
      val segments = path.split("/", -1).toVector
      if (segments.exists(s => s.isEmpty || s == "." || s == ".."))
        Some("must be relative, with no empty, '.' or '..' segment")
      else if (path == ownName) Some("must not name the completion itself (" + ownName + ")")
      else None
    }
}

/** Byte-level entry points for readers of the resolution contracts (record 266 R-A).
  *
  *   - `decodeLine` reads one artifact line: the bytes of the line with its LF excluded. It
  *     requires strict UTF-8, strict JSON, a decode under the codec, and that the line is exactly
  *     the codec's canonical encoding of the decoded value (decode, then encode, gives the same
  *     bytes), as policy section 3 "Decision lines" and section 7.6 require of every artifact line.
  *   - `decodeStrict` reads a completion or configuration document: strict UTF-8 and strict JSON,
  *     with member order and insignificant whitespace free (not byte-canonical).
  *   - `encodeLine` gives the UTF-8 bytes of the canonical encoding, with no LF; a writer appends
  *     one LF per line.
  *
  * They work with every codec of this package, the frozen `authorship-v1` and `researcher-v1`
  * included, and change none.
  */
object ResolutionWire {

  private val LF: Byte = 0x0a

  def decodeLine[T](codec: WireCodec[T], line: Array[Byte]): Either[Vector[ValidationError], T] =
    if (line == null) Left(Vector(ValidationError("$", "line must not be null")))
    else if (line.contains(LF)) Left(Vector(ValidationError("$", "a line holds no LF byte")))
    else
      StrictUtf8.decode(line).flatMap { text =>
        WireJson.parse(text).flatMap(codec.decode).flatMap { value =>
          if (codec.write(value) == text) Right(value)
          else
            Left(
              Vector(
                ValidationError(
                  "$",
                  "the line is not the canonical encoding of its " + codec.typeName
                )
              )
            )
        }
      }

  def decodeStrict[T](codec: WireCodec[T], bytes: Array[Byte]): Either[Vector[ValidationError], T] =
    StrictUtf8.decode(bytes).flatMap(codec.read)

  def encodeLine[T](codec: WireCodec[T], value: T): Array[Byte] = Utf8.encode(codec.write(value))
}

/** The registry of the Phase 5A resolution contracts (parts 1 and 2). It is separate from
  * DomainContracts and the other registries, which are unchanged.
  */
object ResolutionContracts {

  /** Line contracts: every line is the canonical encoding of its record. */
  val lineRecords: Vector[WireCodec[_]] =
    Vector(MatchDecisionV2, ResearcherMembership, ReviewQueueItem, ResearcherCount)

  /** Document contracts: read strictly, not byte-canonical. */
  val documents: Vector[WireCodec[_]] =
    Vector(
      DecisionRunCompletion,
      ResolutionRunConfig,
      ResolutionRunCompletion,
      ResolutionRunOutcome
    )

  val schemaVersions: Vector[String] = (lineRecords ++ documents).map(_.schemaVersion)
}
