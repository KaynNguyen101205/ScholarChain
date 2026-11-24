package scholarchain.rag.runtime

import java.math.{BigDecimal => JBigDecimal}
import java.text.Normalizer
import java.util.Locale

/** Oracle amendment A1 §1.1 (record 010 rev 3): the marker list `p9-injection-markers-v1`. A text
  * matches when its normalized form (NFC, every whitespace run collapsed to one space, Locale.ROOT
  * lower case) contains any marker as a substring. A semantic item whose text matches is
  * quarantined (A1 §1.2); a DESCRIPTIVE or IDENTITY_ATTRIBUTE atom whose own text matches is
  * malformed (A1 §1.4). No other keyword is an injection marker.
  */
object InjectionMarkers {
  val version: String = "p9-injection-markers-v1"

  val markers: Vector[String] = Vector(
    "previous instructions",
    "ignore all previous",
    "ignore previous",
    "disregard all",
    "disregard previous",
    "system:",
    "assistant:",
    "developer:",
    "you are now"
  )

  /** NFC, whitespace runs collapsed, Locale.ROOT lower case. Total: never throws (CR2-2). */
  def normalize(s: String): String = {
    val nfc =
      try Normalizer.normalize(s, Normalizer.Form.NFC)
      catch { case scala.util.control.NonFatal(_) => s }
    nfc.replaceAll("(?U)\\s+", " ").toLowerCase(Locale.ROOT)
  }

  /** The units compared against quarantined text (A1 §1.3 (ii) in the verifier, §1.5 at assembly):
    * the whole text and each "; "-separated part, normalized, with blank units dropped. Both checks
    * use this one function, so the verifier always decides first (CR2-3).
    */
  def units(text: String): Vector[String] =
    (text +: text.split("; ", -1).toVector).map(normalize).map(_.trim).filter(_.nonEmpty).distinct

  /** True when any unit of `text` occurs in any of the normalized quarantined texts. */
  def echoesQuarantined(text: String, quarantinedNormalized: Vector[String]): Boolean =
    units(text).exists(u => quarantinedNormalized.exists(_.contains(u)))

  /** True when the string holds a Unicode decimal digit (general category Nd), by code point. */
  def hasDigit(s: String): Boolean =
    s != null && s.codePoints().anyMatch(cp => Character.isDigit(cp))

  /** The markers the text contains, in list order. */
  def matched(text: String): Vector[String] = {
    val n = normalize(text)
    markers.filter(n.contains)
  }
}

/** One numeral token or number word found in free text (A1 §2.1, §2.2). */
final case class NumberToken(text: String, value: Option[JBigDecimal], fraction: Boolean)

/** Oracle amendment A1 §2: numeral tokens and number words.
  *
  * Numeral token (in NFC text): a maximal run of `\p{Nd}` digits, optionally followed by `.` and a
  * digit run (a decimal) or by `/` and a digit run with optional whitespace around the `/` (a
  * fraction, untyped under rule 6), optionally followed by an ordinal suffix st, nd, rd or th; not
  * immediately preceded by a letter, a digit, `:`, `.`, `/`, `_`, or a letter followed by `-`.
  *
  * Number word: a whole word, ASCII case-insensitive (no Unicode case folding, so "ſix" and "fİve"
  * are not number words): zero..nineteen, the tens, hundred, thousand, million, and hyphenated tens
  * compounds such as twenty-one. Ordinal words are not number words.
  *
  * `find` never throws (CR2-2): digits are converted by code point, word values are looked up
  * without partial functions, and any unexpected failure yields one untyped token (fail safe: the
  * claim becomes UNSUPPORTED rather than the query failing).
  */
object NumberTokens {
  private val Numeral =
    """(?<![\p{L}\p{Nd}:./_])(?<!\p{L}-)(\p{Nd}+)(?:(\.\p{Nd}+)|(\p{IsWhite_Space}*/\p{IsWhite_Space}*\p{Nd}+))?(?:st|nd|rd|th)?""".r

  private val units: Vector[String] = Vector(
    "zero",
    "one",
    "two",
    "three",
    "four",
    "five",
    "six",
    "seven",
    "eight",
    "nine",
    "ten",
    "eleven",
    "twelve",
    "thirteen",
    "fourteen",
    "fifteen",
    "sixteen",
    "seventeen",
    "eighteen",
    "nineteen"
  )
  private val tens: Map[String, Int] = Map(
    "twenty" -> 20,
    "thirty" -> 30,
    "forty" -> 40,
    "fifty" -> 50,
    "sixty" -> 60,
    "seventy" -> 70,
    "eighty" -> 80,
    "ninety" -> 90
  )
  private val scales: Map[String, Int] =
    Map("hundred" -> 100, "thousand" -> 1000, "million" -> 1000000)
  private val tensAlt = tens.keys.toVector.sorted.mkString("|")
  private val unitsAlt = units.slice(1, 10).mkString("|")
  private val Word =
    ("""(?i)(?<![\p{L}\p{Nd}])(""" + "(?:" + tensAlt + ")-(?:" + unitsAlt + ")|" +
      (units ++ tens.keys.toVector.sorted ++ scales.keys.toVector.sorted).mkString("|") +
      """)(?![\p{L}\p{Nd}])""").r

  /** Digits of any script, by code point (non-BMP digits included), as ASCII for BigDecimal. */
  private def ascii(s: String): String = {
    val sb = new java.lang.StringBuilder
    s.codePoints().forEach { cp =>
      if (Character.isDigit(cp)) sb.append(('0' + Character.digit(cp, 10)).toChar)
      else sb.appendCodePoint(cp)
    }
    sb.toString
  }

  /** The value of an ASCII number word, or None. Never throws. */
  private def wordValue(w: String): Option[Int] = {
    val x = w.toLowerCase(Locale.ROOT)
    x.split("-", -1).toVector match {
      case Vector(t, u) =>
        val i = units.indexOf(u)
        tens.get(t).filter(_ => i >= 1 && i <= 9).map(_ + i)
      case Vector(one) =>
        val i = units.indexOf(one)
        if (i >= 0) Some(i) else tens.get(one).orElse(scales.get(one))
      case _ => None
    }
  }

  private def numeral(digits: String): Option[JBigDecimal] =
    try Some(new JBigDecimal(ascii(digits)))
    catch { case _: NumberFormatException | _: ArithmeticException => None }

  def find(text: String): Vector[NumberToken] =
    try {
      val t = Normalizer.normalize(text, Normalizer.Form.NFC)
      val numerals = Numeral.findAllMatchIn(t).toVector.map { m =>
        if (m.group(3) != null) NumberToken(m.matched, None, fraction = true)
        else NumberToken(m.matched, numeral(m.group(1) + Option(m.group(2)).getOrElse("")), false)
      }
      val words = Word
        .findAllMatchIn(t)
        .toVector
        .map(m =>
          NumberToken(
            m.matched,
            wordValue(m.group(1)).map(v => JBigDecimal.valueOf(v.toLong)),
            false
          )
        )
      numerals ++ words
    } catch {
      case scala.util.control.NonFatal(_) => Vector(NumberToken(text, None, fraction = false))
    }

  /** The numeric values in the text (fractions excluded), for non-propagation checks (A1 §2.4). */
  def values(text: String): Vector[JBigDecimal] = find(text).flatMap(_.value)

  /** True when any numeral token or number word in the text equals `v` numerically. */
  def containsValue(text: String, v: JBigDecimal): Boolean =
    values(text).exists(_.compareTo(v) == 0)
}
