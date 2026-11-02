package scholarchain.domain

// Validation vocabulary shared by every record, ID, and codec in scholarchain.domain.
//
// Build compatibility: this file is shared source for the `core` (Scala 3) and `core212`
// (Scala 2.12) variants. It uses no syntax or library API that exists in only one of them.

/** One precise validation failure. `path` names the field (for example `provenance.runId`), or `$`
  * when the failure concerns the whole value.
  */
final case class ValidationError(path: String, message: String) {
  override def toString: String = path + ": " + message
}

/** Contract-wide numeric and text limits. They are properties of the wire format, not tunable
  * thresholds, so they live in core.
  */
object Limits {

  /** Largest count accepted. 2^53 is the largest magnitude at which ujson writes a Long as a bare
    * JSON number, so every count has the same wire type (a number, never a quoted string).
    */
  val MaxCount: Long = 1L << 53

  /** A year is a four-digit calendar year. This is a structural bound, not a data-quality policy.
    */
  val MinYear: Int = 1000
  val MaxYear: Int = 9999

  /** Longest opaque identifier token, in UTF-16 code units. */
  val MaxTokenLength: Int = 512

  /** Longest version label, in UTF-16 code units. */
  val MaxVersionLength: Int = 128
}

/** Character-level predicates. All of them reject unpaired surrogates, because such a string has no
  * UTF-8 form and would collide with other strings once hashed or compared as bytes.
  */
object Text {

  def isWellFormed(s: String): Boolean = {
    var i = 0
    var ok = true
    while (ok && i < s.length) {
      val c = s.charAt(i)
      if (Character.isHighSurrogate(c)) {
        if (i + 1 < s.length && Character.isLowSurrogate(s.charAt(i + 1))) i += 2
        else ok = false
      } else if (Character.isLowSurrogate(c)) ok = false
      else i += 1
    }
    ok
  }

  private def isSpaceLike(cp: Int): Boolean =
    Character.isWhitespace(cp) || Character.isSpaceChar(cp)

  def hasWhitespaceOrControl(s: String): Boolean = {
    var i = 0
    var found = false
    while (!found && i < s.length) {
      val cp = s.codePointAt(i)
      if (isSpaceLike(cp) || Character.isISOControl(cp)) found = true
      i += Character.charCount(cp)
    }
    found
  }

  def isBlank(s: String): Boolean = {
    var i = 0
    var blank = true
    while (blank && i < s.length) {
      val cp = s.codePointAt(i)
      if (!isSpaceLike(cp)) blank = false
      i += Character.charCount(cp)
    }
    blank
  }

  /** An opaque token: non-empty, bounded, well formed, and free of whitespace and control
    * characters. It states nothing about any source's own grammar.
    */
  def isToken(s: String): Boolean =
    s.nonEmpty && s.length <= Limits.MaxTokenLength && isWellFormed(s) && !hasWhitespaceOrControl(s)

  /** A version label such as `policy-v1`: ASCII letters, digits, dot, underscore, and hyphen. */
  def isVersionLabel(s: String): Boolean = {
    def lead(c: Char) = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
    def rest(c: Char) = lead(c) || c == '.' || c == '_' || c == '-'
    s.nonEmpty && s.length <= Limits.MaxVersionLength && lead(s.charAt(0)) && s.forall(rest)
  }

  /** `sha256:` followed by 64 lowercase hex characters. */
  def isTextHash(s: String): Boolean = {
    val prefix = "sha256:"
    s.length == prefix.length + 64 && s.startsWith(prefix) && IdGrammar.isLowerHex(s, prefix.length)
  }
}

/** Collects validation failures. Validators are written as straight-line code against one of these,
  * and report every failure rather than the first.
  */
final class Errors {
  private val buffer = scala.collection.mutable.ArrayBuffer.empty[ValidationError]

  def add(path: String, message: String): Unit = buffer += ValidationError(path, message)

  def when(bad: Boolean, path: String, message: String): Unit = if (bad) add(path, message)

  def addAll(prefix: String, errors: Vector[ValidationError]): Unit =
    errors.foreach { e =>
      add(if (e.path == "$") prefix else prefix + "." + e.path, e.message)
    }

  /** Required text: present, well formed, and not blank. */
  def text(path: String, value: String): Unit =
    if (value == null) add(path, "must not be null")
    else if (!Text.isWellFormed(value)) add(path, "contains an unpaired surrogate")
    else if (Text.isBlank(value)) add(path, "must not be blank")

  def optText(path: String, value: Option[String]): Unit =
    if (value == null) add(path, "must not be null") else value.foreach(v => text(path, v))

  def texts(path: String, values: Vector[String]): Unit =
    if (values == null) add(path, "must not be null")
    else values.zipWithIndex.foreach { case (v, i) => text(path + "[" + i + "]", v) }

  def token(path: String, value: String): Unit =
    if (value == null) add(path, "must not be null")
    else if (!Text.isToken(value))
      add(
        path,
        "must be a non-empty token with no whitespace or control characters, at most " +
          Limits.MaxTokenLength + " characters"
      )

  def optToken(path: String, value: Option[String]): Unit =
    if (value == null) add(path, "must not be null") else value.foreach(v => token(path, v))

  def tokens(path: String, values: Vector[String]): Unit =
    if (values == null) add(path, "must not be null")
    else values.zipWithIndex.foreach { case (v, i) => token(path + "[" + i + "]", v) }

  def versionLabel(path: String, value: String): Unit =
    if (value == null) add(path, "must not be null")
    else if (!Text.isVersionLabel(value))
      add(path, "must be a version label of ASCII letters, digits, '.', '_' and '-'")

  def optVersionLabel(path: String, value: Option[String]): Unit =
    if (value == null) add(path, "must not be null") else value.foreach(v => versionLabel(path, v))

  def textHash(path: String, value: String): Unit =
    if (value == null) add(path, "must not be null")
    else if (!Text.isTextHash(value))
      add(path, "must be sha256: followed by 64 lowercase hex characters")

  def optTextHash(path: String, value: Option[String]): Unit =
    if (value == null) add(path, "must not be null") else value.foreach(v => textHash(path, v))

  /** A count: 0 <= n <= 2^53. */
  def count(path: String, value: Long): Unit =
    if (value < 0L || value > Limits.MaxCount)
      add(path, "must be between 0 and " + Limits.MaxCount + " inclusive, got " + value)

  def year(path: String, value: Int): Unit =
    if (value < Limits.MinYear || value > Limits.MaxYear)
      add(
        path,
        "must be a year between " + Limits.MinYear + " and " + Limits.MaxYear + ", got " + value
      )

  def optYear(path: String, value: Option[Int]): Unit =
    if (value == null) add(path, "must not be null") else value.foreach(v => year(path, v))

  private def isNegativeZero(d: Double): Boolean = d == 0.0 && 1.0 / d < 0.0

  /** A finite number. Negative zero is rejected so that no value has two textual forms. */
  def finite(path: String, value: Double): Unit =
    if (value.isNaN || value.isInfinite) add(path, "must be finite, got " + value)
    else if (isNegativeZero(value)) add(path, "must not be negative zero")

  /** A finite confidence in [0, 1]. NaN and both infinities fail. */
  def confidence(path: String, value: Double): Unit =
    if (value.isNaN || value.isInfinite) add(path, "must be finite, got " + value)
    else if (value < 0.0 || value > 1.0) add(path, "must be in [0, 1], got " + value)
    else if (isNegativeZero(value)) add(path, "must not be negative zero")

  def optConfidence(path: String, value: Option[Double]): Unit =
    if (value == null) add(path, "must not be null") else value.foreach(v => confidence(path, v))

  def nonEmpty[A](path: String, values: Vector[A]): Unit =
    if (values == null) add(path, "must not be null")
    else if (values.isEmpty) add(path, "must not be empty")

  /** No duplicates and no null element. */
  def distinct[A](path: String, values: Vector[A]): Unit =
    if (values != null) {
      if (values.exists(_ == null)) add(path, "must not contain null elements")
      else if (values.distinct.size != values.size) add(path, "must not contain duplicates")
    }

  def result: Vector[ValidationError] = buffer.toVector
}

/** Turns "construct, then validate" into one expression. The candidate never escapes unless the
  * validator accepts it, so a public API built on this cannot hand out an invalid value.
  */
object Validated {

  def build[T](
      candidate: => T
  )(validate: T => Vector[ValidationError]): Either[Vector[ValidationError], T] =
    try {
      val value = candidate
      val errors = validate(value)
      if (errors.isEmpty) Right(value) else Left(errors)
    } catch {
      // A null reaching a validator is a caller error. It must not escape as an exception.
      case _: NullPointerException =>
        Left(Vector(ValidationError("$", "a required field or element is null")))
    }
}
