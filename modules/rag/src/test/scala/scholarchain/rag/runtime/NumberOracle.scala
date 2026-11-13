package scholarchain.rag.runtime

import java.math.{BigDecimal => JBigDecimal}
import java.text.Normalizer
import java.util.Locale

/** Numeral tokens and number words per oracle amendment A1 §2.1 and §2.2 (record 010 rev 3),
  * written as a character scanner, independently of the production regex in `NumberTokens`.
  * Fractions carry no value (they are untyped, rule 6) and are skipped.
  */
object NumberOracle {
  private val unitWords = Vector(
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
  private val tenWords = Map(
    "twenty" -> 20,
    "thirty" -> 30,
    "forty" -> 40,
    "fifty" -> 50,
    "sixty" -> 60,
    "seventy" -> 70,
    "eighty" -> 80,
    "ninety" -> 90
  )
  private val scaleWords = Map("hundred" -> 100, "thousand" -> 1000, "million" -> 1000000)

  private def wordValue(w: String): Option[Int] =
    if (unitWords.contains(w)) Some(unitWords.indexOf(w))
    else tenWords.get(w).orElse(scaleWords.get(w))

  def values(text: String): Vector[JBigDecimal] = {
    val t = Normalizer.normalize(text, Normalizer.Form.NFC)
    val out = Vector.newBuilder[JBigDecimal]
    def digitsFrom(k: Int): Int = {
      var e = k
      while (e < t.length && Character.isDigit(t.charAt(e))) e += 1
      e
    }
    def number(a: Int, b: Int): JBigDecimal =
      new JBigDecimal(
        t.substring(a, b)
          .map(c => if (Character.isDigit(c)) ('0' + Character.digit(c, 10)).toChar else c)
      )
    var i = 0
    while (i < t.length) {
      val c = t.charAt(i)
      val p = if (i > 0) t.charAt(i - 1) else ' '
      val pp = if (i > 1) t.charAt(i - 2) else ' '
      val blocked =
        Character.isLetter(p) || Character.isDigit(p) || ":./_".indexOf(
          p
        ) >= 0 || (p == '-' && Character.isLetter(pp))
      if (Character.isDigit(c) && !blocked) {
        val e = digitsFrom(i)
        if (e + 1 < t.length && t.charAt(e) == '.' && Character.isDigit(t.charAt(e + 1))) {
          val e2 = digitsFrom(e + 1)
          out += number(i, e2)
          i = e2
        } else {
          var k = e
          while (k < t.length && Character.isWhitespace(t.charAt(k))) k += 1
          if (k < t.length && t.charAt(k) == '/') {
            var m = k + 1
            while (m < t.length && Character.isWhitespace(t.charAt(m))) m += 1
            if (m < t.length && Character.isDigit(t.charAt(m))) i = digitsFrom(m)
            else { out += number(i, e); i = e }
          } else { out += number(i, e); i = e }
        }
      } else if (Character.isDigit(c)) i = digitsFrom(i)
      else i += 1
    }
    """\p{L}+(?:-\p{L}+)*""".r.findAllIn(t).foreach { raw =>
      val parts = raw.toLowerCase(Locale.ROOT).split("-").toVector
      val unit = if (parts.size == 2) unitWords.indexOf(parts(1)) else -1
      if (parts.size == 2 && tenWords.contains(parts(0)) && unit >= 1 && unit <= 9)
        out += JBigDecimal.valueOf((tenWords(parts(0)) + unit).toLong)
      else parts.flatMap(wordValue).foreach(v => out += JBigDecimal.valueOf(v.toLong))
    }
    out.result()
  }

  /** A1 §2.4: some text holds a token or word equal to `v`, or some row value equals `v`. */
  def hasValue(texts: Vector[String], rowValues: Vector[Double], v: Int): Boolean = {
    val bv = JBigDecimal.valueOf(v.toLong)
    texts.exists(t => values(t).exists(_.compareTo(bv) == 0)) || rowValues.contains(v.toDouble)
  }
}
