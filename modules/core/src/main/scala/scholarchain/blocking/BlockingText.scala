package scholarchain.blocking

import java.text.Normalizer

// Policy blocking-key-v1, sections 2 to 5 and candidate-features-v1 section 2.4: the character
// classes, the blocking text transform `bt`, tokens, names, titles and the Levenshtein distance.
// Policy blocking-key-v2 section 5.3 adds the venue tokens, the numeric-token rule and the venue
// stoplist (modules/entity-resolution/policy/blocking-key-v2.md); every v1 rule is unchanged.
// The only specification is modules/entity-resolution/policy/blocking-key-v1.md (owner
// entity-resolution-engineer). This file implements it and decides nothing.
//
// Candidate generation only; not identity, not a match.
//
// Unicode: blocking-key-v1 is defined by Unicode 13.0, the data of the pinned JDK 17, whose
// `Character` and `java.text.Normalizer` implement it. Every class is read per code point with
// `Character.getType(int)`, never with a `char` overload.
//
// Build compatibility: shared source for `core` (Scala 3) and `core212` (Scala 2.12). Plain loops,
// sealed abstract classes and pattern-match tables only; no Scala 3 `enum`, no `Option.when`,
// `distinctBy`, `toIntOption` or Java streams.

/** The name values of policy section 3. `family`, `g1` and `i1` are absent exactly where the policy
  * says so. `tokens` is the whole name token list `nameTokens(bt(n))`.
  */
final case class NameParts(
    family: Option[String],
    givenTokens: Vector[String],
    g1: Option[String],
    i1: Option[String],
    tokens: Vector[String]
) {

  /** The first code points of the elements of `given`, in order (candidate-features-v1 2.2). */
  def initials: Vector[String] = givenTokens.map(BlockingText.firstCodePoint)
}

/** The title values of policy section 4. `t`, `s` and `s1` are the policy's `T`, `S` and `s1`. */
final case class TitleParts(
    tokens: Vector[String],
    significant: Vector[String],
    t: Option[String],
    s: Option[String],
    s1: Option[String]
)

/** The venue values of `blocking-key-v2` section 5.3, for a stored folded venue name `VN`. `tokens`
  * is `tokens(VN)`; `significant` is `venueSignificant`, after numeric-token, title stopword and
  * venue-stoplist removal, in order with duplicates kept; `vs` is `VS`, its first three elements
  * joined by U+0020, absent exactly when `significant` is empty.
  */
final case class VenueParts(
    tokens: Vector[String],
    significant: Vector[String],
    vs: Option[String]
)

/** The text rules of `blocking-key-v1` and `blocking-key-v2`. Pure: no clock, locale, environment
  * or corpus state. Every function takes non-null, well-formed text; the records validate text
  * before it reaches here.
  */
object BlockingText {

  /** The Unicode version that defines `blocking-key-v1` (policy section 2). */
  val UnicodeVersion: String = "13.0"

  /** The 17 stopwords of policy section 4, compared by exact string equality. */
  val Stopwords: Vector[String] = Vector(
    "a",
    "an",
    "the",
    "of",
    "for",
    "and",
    "in",
    "on",
    "to",
    "with",
    "via",
    "by",
    "from",
    "at",
    "toward",
    "towards",
    "using"
  )

  /** The two-letter Unicode General Category of a code point, from `Character.getType(int)`. */
  def categoryCode(codePoint: Int): String = {
    val t = Character.getType(codePoint)
    if (t == Character.UPPERCASE_LETTER) "Lu"
    else if (t == Character.LOWERCASE_LETTER) "Ll"
    else if (t == Character.TITLECASE_LETTER) "Lt"
    else if (t == Character.MODIFIER_LETTER) "Lm"
    else if (t == Character.OTHER_LETTER) "Lo"
    else if (t == Character.NON_SPACING_MARK) "Mn"
    else if (t == Character.COMBINING_SPACING_MARK) "Mc"
    else if (t == Character.ENCLOSING_MARK) "Me"
    else if (t == Character.DECIMAL_DIGIT_NUMBER) "Nd"
    else if (t == Character.LETTER_NUMBER) "Nl"
    else if (t == Character.OTHER_NUMBER) "No"
    else if (t == Character.CONNECTOR_PUNCTUATION) "Pc"
    else if (t == Character.DASH_PUNCTUATION) "Pd"
    else if (t == Character.START_PUNCTUATION) "Ps"
    else if (t == Character.END_PUNCTUATION) "Pe"
    else if (t == Character.INITIAL_QUOTE_PUNCTUATION) "Pi"
    else if (t == Character.FINAL_QUOTE_PUNCTUATION) "Pf"
    else if (t == Character.OTHER_PUNCTUATION) "Po"
    else if (t == Character.MATH_SYMBOL) "Sm"
    else if (t == Character.CURRENCY_SYMBOL) "Sc"
    else if (t == Character.MODIFIER_SYMBOL) "Sk"
    else if (t == Character.OTHER_SYMBOL) "So"
    else if (t == Character.SPACE_SEPARATOR) "Zs"
    else if (t == Character.LINE_SEPARATOR) "Zl"
    else if (t == Character.PARAGRAPH_SEPARATOR) "Zp"
    else if (t == Character.CONTROL) "Cc"
    else if (t == Character.FORMAT) "Cf"
    else if (t == Character.SURROGATE) "Cs"
    else if (t == Character.PRIVATE_USE) "Co"
    else "Cn"
  }

  /** Letter: General Category Lu, Ll, Lt, Lm or Lo. */
  def isLetter(codePoint: Int): Boolean = {
    val t = Character.getType(codePoint)
    t == Character.UPPERCASE_LETTER || t == Character.LOWERCASE_LETTER ||
    t == Character.TITLECASE_LETTER || t == Character.MODIFIER_LETTER ||
    t == Character.OTHER_LETTER
  }

  /** Digit: General Category Nd. */
  def isDigit(codePoint: Int): Boolean =
    Character.getType(codePoint) == Character.DECIMAL_DIGIT_NUMBER

  /** A separator is every code point that is neither a letter nor a digit. */
  def isLetterOrDigit(codePoint: Int): Boolean = isLetter(codePoint) || isDigit(codePoint)

  /** The code points of `s`, in order. */
  def codePoints(s: String): Vector[Int] = {
    val b = Vector.newBuilder[Int]
    var i = 0
    while (i < s.length) {
      val cp = s.codePointAt(i)
      b += cp
      i += Character.charCount(cp)
    }
    b.result()
  }

  def fromCodePoints(cps: Vector[Int]): String = {
    val sb = new java.lang.StringBuilder
    cps.foreach(cp => sb.appendCodePoint(cp))
    sb.toString
  }

  /** The canonical decomposition of a code point: the NFD of the one-code-point string. */
  def canonicalDecomposition(codePoint: Int): Vector[Int] =
    codePoints(nfd(fromCodePoints(Vector(codePoint))))

  def nfd(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD)

  def nfc(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFC)

  /** The number of code points of `s`; a supplementary code point counts as one. */
  def codePointLength(s: String): Int = s.codePointCount(0, s.length)

  /** The first code point of a non-empty `s`, as a one-code-point string. */
  def firstCodePoint(s: String): String = new String(Character.toChars(s.codePointAt(0)))

  private def isApostrophe(cp: Int): Boolean = cp == 0x0027 || cp == 0x2019 || cp == 0x02bc

  private def keep(s: String, p: Int => Boolean): String = {
    val sb = new java.lang.StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
      val cp = s.codePointAt(i)
      if (p(cp)) sb.appendCodePoint(cp)
      i += Character.charCount(cp)
    }
    sb.toString
  }

  /** The blocking text transform: delete U+0027, U+2019 and U+02BC; apply NFD; delete every code
    * point of category Mn; apply NFC. It changes no letter case and deletes nothing else.
    */
  def bt(s: String): String = {
    val noApostrophes = keep(s, cp => !isApostrophe(cp))
    val decomposed = nfd(noApostrophes)
    val noMarks = keep(decomposed, cp => Character.getType(cp) != Character.NON_SPACING_MARK)
    nfc(noMarks)
  }

  /** The maximal non-empty runs of letter and digit code points in `bt(s)`, in order, duplicates
    * kept. Every separator ends a run and belongs to no token.
    */
  def tokens(s: String): Vector[String] = {
    val text = bt(s)
    val out = Vector.newBuilder[String]
    val run = new java.lang.StringBuilder
    var i = 0
    while (i < text.length) {
      val cp = text.codePointAt(i)
      if (isLetterOrDigit(cp)) run.appendCodePoint(cp)
      else if (run.length > 0) {
        out += run.toString
        run.setLength(0)
      }
      i += Character.charCount(cp)
    }
    if (run.length > 0) out += run.toString
    out.result()
  }

  /** True when every code point of a non-empty `s` is a digit (Nd). */
  def isAllDigits(s: String): Boolean = s.nonEmpty && codePoints(s).forall(isDigit)

  /** The 14-entry venue stoplist of `blocking-key-v2` section 5.3 (PC-26), sorted under
    * UnsignedUtf8 and compared by exact string equality. A policy constant of that label.
    */
  val VenueStoplist: Vector[String] = Vector(
    "annual",
    "conf",
    "conference",
    "int",
    "international",
    "intl",
    "j",
    "journal",
    "proc",
    "proceedings",
    "symp",
    "symposium",
    "workshop",
    "workshops"
  )

  /** The two-code-point ordinal suffixes `st`, `nd`, `rd` and `th`, as code point pairs. */
  private val OrdinalSuffixes: Vector[(Int, Int)] =
    Vector((0x0073, 0x0074), (0x006e, 0x0064), (0x0072, 0x0064), (0x0074, 0x0068))

  /** An ordinal token (`blocking-key-v2` section 5.3): one or more Nd code points followed by
    * exactly one of `st`, `nd`, `rd`, `th`, and nothing else. Iterates code points, never UTF-16
    * units: a supplementary Nd code point is one digit.
    */
  def isOrdinal(token: String): Boolean = {
    val cps = codePoints(token)
    val n = cps.size
    n >= 3 && OrdinalSuffixes.contains((cps(n - 2), cps(n - 1))) &&
    cps.take(n - 2).forall(isDigit)
  }

  /** A numeric venue token (PC-25): all digits (every code point Nd), or an ordinal. */
  def isNumericVenueToken(token: String): Boolean = isAllDigits(token) || isOrdinal(token)

  /** `blocking-key-v2` section 5.3, for a stored folded venue name `v`, used as it is. */
  def venue(v: String): VenueParts = {
    val all = tokens(v)
    val significant = all
      .filterNot(isNumericVenueToken)
      .filterNot(tok => Stopwords.contains(tok) || VenueStoplist.contains(tok))
    VenueParts(
      all,
      significant,
      if (significant.isEmpty) None else Some(significant.take(3).mkString(" "))
    )
  }

  /** `tokens(x)` without the tokens whose code points are all digits. */
  def nameTokens(x: String): Vector[String] = tokens(x).filterNot(isAllDigits)

  /** Policy section 3, for a stored `normalizedName` `n`, used as it is. */
  def name(n: String): NameParts = {
    val b = bt(n)
    val commas = codePoints(b).count(_ == 0x002c)
    val (family, givenTokens) =
      if (commas == 1) {
        val at = b.indexOf(',')
        val familyTokens = nameTokens(b.substring(0, at))
        (familyTokens.lastOption, nameTokens(b.substring(at + 1)))
      } else {
        val all = nameTokens(b)
        if (all.isEmpty) (None, Vector.empty[String]) else (Some(all.last), all.init)
      }
    val g1 = givenTokens.headOption
    NameParts(family, givenTokens, g1, g1.map(firstCodePoint), nameTokens(b))
  }

  /** Policy section 4, for a stored `normalizedTitle` `t`, used as it is. */
  def title(t: String): TitleParts = {
    val all = tokens(t)
    val significant = all.filterNot(tok => Stopwords.contains(tok))
    TitleParts(
      all,
      significant,
      if (all.isEmpty) None else Some(all.mkString(" ")),
      if (significant.isEmpty) None else Some(significant.take(3).mkString(" ")),
      significant.headOption
    )
  }

  /** The year text `Y`: four ASCII digits. `work-v1` limits a year to 1000..9999. */
  def yearText(year: Option[Int]): Option[String] = year.map(_.toString)

  /** The least number of single-code-point insertions, deletions and substitutions, each costing 1,
    * that turn `a` into `b` (candidate-features-v1 2.4). No transposition.
    */
  def levenshtein(a: String, b: String): Int = {
    val x = codePoints(a)
    val y = codePoints(b)
    var previous = Array.tabulate(y.size + 1)(j => j)
    var i = 1
    while (i <= x.size) {
      val current = new Array[Int](y.size + 1)
      current(0) = i
      var j = 1
      while (j <= y.size) {
        val substitution = previous(j - 1) + (if (x(i - 1) == y(j - 1)) 0 else 1)
        current(j) = math.min(math.min(previous(j) + 1, current(j - 1) + 1), substitution)
        j += 1
      }
      previous = current
      i += 1
    }
    previous(y.size)
  }
}
