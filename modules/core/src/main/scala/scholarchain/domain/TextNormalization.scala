package scholarchain.domain

import java.text.Normalizer
import java.util.Locale

// Source-independent string normalization, version text-normalization-v1.
//
// Build compatibility: this file is shared source for the `core` (Scala 3) and `core212` (Scala
// 2.12) variants. It uses no syntax or library API that exists in only one of them.

/** The wrappers that [[TextNormalization.lexicalDoi]] recognizes. `prefix` is the wrapper in lower
  * case, and it matches a value without regard to ASCII letter case. The list is part of
  * `text-normalization-v1`: extending it needs a new version label.
  */
sealed abstract class DoiWrapper(val prefix: String) extends java.io.Serializable

object DoiWrapper {
  case object HttpsDoiOrg extends DoiWrapper("https://doi.org/")
  case object HttpDoiOrg extends DoiWrapper("http://doi.org/")
  case object HttpsDxDoiOrg extends DoiWrapper("https://dx.doi.org/")
  case object HttpDxDoiOrg extends DoiWrapper("http://dx.doi.org/")
  case object DoiScheme extends DoiWrapper("doi:")

  val values: Vector[DoiWrapper] =
    Vector(HttpsDoiOrg, HttpDoiOrg, HttpsDxDoiOrg, HttpDxDoiOrg, DoiScheme)
}

/** The lexical handling of one input string. Built only by [[TextNormalization.lexicalDoi]].
  *
  * `hasDoiShape` is a lexical flag. It is not identifier validation, not a DOI grammar, and not
  * registry evidence: a true value says only that `normalized` starts with `10.`, has at least one
  * character before the first `/` after that prefix, and has at least one character after that `/`.
  * Such a value may never have been registered, and a false value is not a verdict on the source.
  *
  * @param original
  *   exactly the input string, not trimmed
  * @param normalized
  *   the lexical result
  * @param wrapper
  *   the recognized wrapper that was removed, if any
  * @param hasDoiShape
  *   the lexical flag described above
  */
sealed abstract case class LexicalDoi(
    original: String,
    normalized: String,
    wrapper: Option[DoiWrapper],
    hasDoiShape: Boolean
)

/** Reusable, source-independent string normalization. Every function is pure and total: no input
  * causes an exception, including null, and a failure is a Left whose messages never echo the
  * input. The functions read no clock, randomness, environment, default locale, or network.
  *
  * This API returns new values. It never replaces a raw source string: a producer keeps `rawName`,
  * `title`, and the like as the source wrote them, and stores a result here alongside them.
  *
  * Accents, punctuation, and confusable characters stay distinct. There is no accent removal, no
  * transliteration, no NFKC or NFKD, no punctuation stripping, and no confusable mapping. NFC
  * singletons, such as U+212A KELVIN SIGN to `K`, apply because NFC requires them. These functions
  * do not parse any source format and decide nothing about identity.
  *
  * The whitespace set is written here as literals. NFC and lower-casing come from the running JDK,
  * so a value that uses code points the JDK's Unicode tables do not know keeps those code points.
  */
object TextNormalization {

  /** The version label of every rule in this object. Any change in behavior needs a new label. */
  val Version: String = "text-normalization-v1"

  private val DoiShapePrefix = "10."

  /** True for exactly these 25 code points, the Unicode `White_Space` property:
    *
    * U+0009 to U+000D, U+0020, U+0085, U+00A0, U+1680, U+2000 to U+200A, U+2028, U+2029, U+202F,
    * U+205F, and U+3000.
    *
    * False for everything else, explicitly including U+001C to U+001F, U+200B, U+200C, U+200D,
    * U+FEFF, and U+00AD. The set is written as literals so that it does not depend on JDK tables.
    * It differs from `Text.isBlank`, which uses JDK tables: that predicate also treats U+001C to
    * U+001F as blank and does not treat U+0085 as blank.
    */
  def isWhitespace(codePoint: Int): Boolean =
    (codePoint >= 0x0009 && codePoint <= 0x000d) ||
      codePoint == 0x0020 ||
      codePoint == 0x0085 ||
      codePoint == 0x00a0 ||
      codePoint == 0x1680 ||
      (codePoint >= 0x2000 && codePoint <= 0x200a) ||
      codePoint == 0x2028 ||
      codePoint == 0x2029 ||
      codePoint == 0x202f ||
      codePoint == 0x205f ||
      codePoint == 0x3000

  /** The canonical form of `raw`, with letter case unchanged:
    *
    *   1. null is a Left, and so is an unpaired surrogate.
    *   1. Apply NFC.
    *   1. Remove leading and trailing [[isWhitespace]] code points, and replace each internal run
    *      of them with one U+0020.
    *   1. A result for which `Text.isBlank` holds is a Left.
    */
  def canonical(raw: String): Either[Vector[ValidationError], String] =
    inputProblem(raw) match {
      case Some(message) => failure(message)
      case None          =>
        val result = collapseWhitespace(nfc(raw))
        if (Text.isBlank(result)) failure("must not be blank") else Right(result)
    }

  /** [[canonical]], then `toLowerCase(Locale.ROOT)`, then NFC. Idempotent: applying this function
    * to a Right value returns the same value.
    */
  def folded(raw: String): Either[Vector[ValidationError], String] =
    canonical(raw).map(lowerNfc)

  /** The lexical handling of one DOI-like input string. This is lexical handling, not a verdict: a
    * non-DOI string such as an ordinary landing-page URL is a Right with no wrapper and
    * `hasDoiShape` false. See [[LexicalDoi]] for what `hasDoiShape` does not mean.
    *
    *   1. null is a Left, and so is an unpaired surrogate.
    *   1. Apply NFC, then remove leading and trailing [[isWhitespace]] code points.
    *   1. A value that is not a `Text.isToken` is a Left. This rejects internal whitespace, control
    *      characters, and an over-long value.
    *   1. Remove at most one wrapper of [[DoiWrapper]] from the start of the value, without regard
    *      to ASCII letter case. There is no recursive unwrapping.
    *   1. Apply `toLowerCase(Locale.ROOT)`, then NFC.
    *   1. An empty result is a Left.
    *
    * There is no percent decoding and no removal of trailing punctuation, query, or fragment. Each
    * call takes one string and returns one result: nothing here accepts several DOI values or picks
    * one of them.
    */
  def lexicalDoi(raw: String): Either[Vector[ValidationError], LexicalDoi] =
    inputProblem(raw) match {
      case Some(message) => failure(message)
      case None          =>
        val value = trimWhitespace(nfc(raw))
        val errors = new Errors
        errors.token("$", value)
        if (errors.result.nonEmpty) Left(errors.result)
        else {
          val wrapper = DoiWrapper.values.find(w => startsWithIgnoringAsciiCase(value, w.prefix))
          val body = wrapper.fold(value)(w => value.substring(w.prefix.length))
          val normalized = lowerNfc(body)
          if (normalized.isEmpty) failure("has no value after the wrapper")
          else Right(new LexicalDoi(raw, normalized, wrapper, hasDoiShape(normalized)) {})
        }
    }

  private def failure[A](message: String): Either[Vector[ValidationError], A] =
    Left(Vector(ValidationError("$", message)))

  private def inputProblem(raw: String): Option[String] =
    if (raw == null) Some("must not be null")
    else if (!Text.isWellFormed(raw)) Some("contains an unpaired surrogate")
    else None

  private def nfc(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFC)

  private def lowerNfc(s: String): String = nfc(s.toLowerCase(Locale.ROOT))

  private def collapseWhitespace(s: String): String = {
    val out = new java.lang.StringBuilder(s.length)
    var pendingSpace = false
    var i = 0
    while (i < s.length) {
      val cp = s.codePointAt(i)
      if (isWhitespace(cp)) pendingSpace = out.length > 0
      else {
        if (pendingSpace) out.append(' ')
        pendingSpace = false
        out.appendCodePoint(cp)
      }
      i += Character.charCount(cp)
    }
    out.toString
  }

  private def trimWhitespace(s: String): String = {
    var start = 0
    while (start < s.length && isWhitespace(s.codePointAt(start)))
      start += Character.charCount(s.codePointAt(start))
    var end = s.length
    while (end > start && isWhitespace(s.codePointBefore(end)))
      end -= Character.charCount(s.codePointBefore(end))
    s.substring(start, end)
  }

  // Written by hand, because String.regionMatches(true, ...) and any lower-casing of the value also
  // match non-ASCII letters: U+0131, U+0130, and U+017F would pass as `i`, `i`, and `s`.
  private def startsWithIgnoringAsciiCase(value: String, lowerCasePrefix: String): Boolean = {
    def asciiLower(c: Char): Char = if (c >= 'A' && c <= 'Z') (c + ('a' - 'A')).toChar else c
    value.length >= lowerCasePrefix.length &&
    (0 until lowerCasePrefix.length).forall(i =>
      asciiLower(value.charAt(i)) == lowerCasePrefix.charAt(i)
    )
  }

  private def hasDoiShape(normalized: String): Boolean = {
    val slash = normalized.indexOf('/', DoiShapePrefix.length)
    normalized.startsWith(DoiShapePrefix) &&
    slash > DoiShapePrefix.length &&
    slash < normalized.length - 1
  }
}
