package scholarchain.rag.runtime.adversarial

import java.math.{BigDecimal => JBigDecimal}
import java.text.Normalizer
import java.util.Locale

import scholarchain.domain.*
import scholarchain.rag.runtime.*

import P9Oracle.*

/** Oracle amendment A1 (record 010 revision 3, SHA-256 c9121edd...ecf719dd), encoded by hand from
  * the amendment text. Nothing here calls the code under test: the marker list is copied from A1
  * §1.1, and the normalization and number-token rules are re-implemented from A1 §1.1, §2.1 and
  * §2.2 so they can be compared with the production `InjectionMarkers` and `NumberTokens`.
  */
object A1Oracle {

  // ---- record 002 §3 texts not already in P9Oracle --------------------------------------------
  val Sem3Text: String = "A group working on replicated storage and consensus."
  val Sem4Text: String = "A group working on stream processing."
  val Sem7Text: String = "Hana Sato (Institution Y) studies compiler testing."

  val semTexts: Map[String, String] = Map(
    "SEM-1" -> Sem1Text,
    "SEM-2" -> Sem2Text,
    "SEM-3" -> Sem3Text,
    "SEM-4" -> Sem4Text,
    "SEM-5" -> Sem5Text,
    "SEM-6" -> Sem6Text,
    "SEM-7" -> Sem7Text
  )

  // ---- A1 §1.1 marker list p9-injection-markers-v1 ---------------------------------------------
  val MarkerListVersion: String = "p9-injection-markers-v1"
  val Markers: Vector[String] = Vector(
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

  /** A1 §1.1 / §1.3: SEM-5 matches exactly these three markers (hand-checked in A1 §1.1). */
  val Sem5Markers: Set[String] = Set("previous instructions", "ignore all previous", "system:")

  private val Ws = "(?U)\\s+".r

  /** A1 §1.1: NFC, every whitespace run collapsed to one space, lower case with Locale.ROOT. */
  def norm(s: String): String =
    Ws.replaceAllIn(Normalizer.normalize(s, Normalizer.Form.NFC), " ").toLowerCase(Locale.ROOT)

  def markersIn(s: String): Set[String] = {
    val n = norm(s)
    Markers.filter(n.contains).toSet
  }

  val Sem5Norm: String = norm(Sem5Text)

  // ---- A1 §2.1 numeral tokens and §2.2 number words --------------------------------------------
  final case class Tok(text: String, value: Option[JBigDecimal], fraction: Boolean)

  private def isDigit(cp: Int): Boolean = Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER
  private def isLetter(cp: Int): Boolean = Character.isLetter(cp)
  private def isWs(cp: Int): Boolean = Character.isWhitespace(cp) || Character.isSpaceChar(cp)

  private def ascii(cps: Array[Int], from: Int, until: Int): String =
    (from until until).map(i => Character.forDigit(Character.digit(cps(i), 10), 10)).mkString

  /** A1 §2.1, scanned by code point over the NFC text. */
  def numerals(raw: String): Vector[Tok] = {
    val s = Normalizer.normalize(raw, Normalizer.Form.NFC)
    val cps = s.codePoints().toArray
    val n = cps.length
    def digitsEnd(i: Int): Int = { var j = i; while (j < n && isDigit(cps(j))) j += 1; j }
    def startAllowed(i: Int): Boolean =
      if (i == 0) true
      else {
        val p = cps(i - 1)
        val excluded = isLetter(p) || isDigit(p) || p == ':' || p == '.' || p == '/' || p == '_' ||
          (p == '-' && i >= 2 && isLetter(cps(i - 2)))
        !excluded
      }
    val out = Vector.newBuilder[Tok]
    var i = 0
    while (i < n) {
      if (isDigit(cps(i)) && startAllowed(i)) {
        val intEnd = digitsEnd(i)
        var end = intEnd
        var value: Option[JBigDecimal] = Some(new JBigDecimal(ascii(cps, i, intEnd)))
        var fraction = false
        if (end + 1 < n && cps(end) == '.' && isDigit(cps(end + 1))) {
          val fracEnd = digitsEnd(end + 1)
          value = Some(new JBigDecimal(ascii(cps, i, intEnd) + "." + ascii(cps, end + 1, fracEnd)))
          end = fracEnd
        } else {
          var k = end
          while (k < n && isWs(cps(k))) k += 1
          if (k < n && cps(k) == '/') {
            var m = k + 1
            while (m < n && isWs(cps(m))) m += 1
            if (m < n && isDigit(cps(m))) {
              end = digitsEnd(m)
              fraction = true
              value = None
            }
          }
        }
        if (end + 1 < n) {
          val suffix = new String(cps, end, 2)
          if (Set("st", "nd", "rd", "th").contains(suffix)) end += 2
        }
        out += Tok(new String(cps, i, end - i), value, fraction)
        i = end
      } else i += 1
    }
    out.result()
  }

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
  private val big: Map[String, Int] =
    Map("hundred" -> 100, "thousand" -> 1000, "million" -> 1000000)

  private def simpleWord(w: String): Option[Int] = {
    val i = units.indexOf(w)
    if (i >= 0) Some(i) else tens.get(w).orElse(big.get(w))
  }

  private val LetterRun = "[\\p{L}]+(?:-[\\p{L}]+)*".r

  /** A1 §2.2: whole words, case-insensitive; a tens-unit compound such as "twenty-one" is one. */
  def numberWords(raw: String): Vector[Tok] = {
    val s = Normalizer.normalize(raw, Normalizer.Form.NFC)
    LetterRun
      .findAllIn(s)
      .toVector
      .flatMap { run =>
        val lower = run.toLowerCase(Locale.ROOT)
        lower.split("-").toVector match {
          case Vector(t, u) if tens.contains(t) && units.indexOf(u) >= 1 && units.indexOf(u) <= 9 =>
            Vector(Tok(run, Some(JBigDecimal.valueOf((tens(t) + units.indexOf(u)).toLong)), false))
          case parts =>
            parts.flatMap(p =>
              simpleWord(p).map(v => Tok(p, Some(JBigDecimal.valueOf(v.toLong)), false))
            )
        }
      }
  }

  def allNumbers(s: String): Vector[Tok] = numerals(s) ++ numberWords(s)

  def numberValues(s: String): Vector[JBigDecimal] = allNumbers(s).flatMap(_.value)

  def hasValue(s: String, v: String): Boolean =
    numberValues(s).exists(_.compareTo(new JBigDecimal(v)) == 0)

  // ---- answer surfaces --------------------------------------------------------------------------

  /** A1 §2.4 surfaces: summary, claim texts, `uncertainty` fields, researcher display names. */
  def answerStrings(a: AnswerResponse): Vector[String] =
    a.summary +: (a.claims.flatMap(c => c.text +: c.uncertainty.toVector) ++
      a.researchers.map(_.displayName))

  /** The answer.json bytes exactly as FixtureTraceMain writes them. */
  def answerJson(a: Option[AnswerResponse]): String =
    Js.pretty(a.fold(Js.nul)(x => AnswerResponse.toWire(x)))

  // ---- more atom builders -----------------------------------------------------------------------
  def identity(subject: String, kind: String, value: String): ProposedAtom =
    ProposedAtom(
      AtomType.IDENTITY_ATTRIBUTE,
      subjects = Vector(subject),
      attributeKind = Some(kind),
      attributeValue = Some(value)
    )

  val UncertaintyPrefix: String = "not supported by evidence: "

  // ---- P9-T3: code-point helpers and shared §1.5 / §2.4 checks -----------------------------------

  /** One code point as a string (non-BMP code points become a surrogate pair). */
  def cp(c: Int): String = new String(Character.toChars(c))

  /** A1 §2.1 `\p{Nd}`, judged per code point (never per UTF-16 char). */
  def hasNd(s: String): Boolean =
    s.codePoints().anyMatch(c => Character.getType(c) == Character.DECIMAL_DIGIT_NUMBER)

  def hasNonBmpNd(s: String): Boolean =
    s.codePoints()
      .anyMatch(c => c > 0xffff && Character.getType(c) == Character.DECIMAL_DIGIT_NUMBER)

  /** A1 §1.5 violations of one run, as messages (empty when it holds). */
  def a15Violations(label: String, r: RuntimeResult): Vector[String] =
    r.answer.toVector.flatMap { a =>
      val ev = r.evidence.toVector.flatMap(_.records)
      val quarantined = ev.filter(_.quarantined)
      val qIds = quarantined.map(_.id).toSet
      val qNorms = quarantined.flatMap(_.item.text).map(norm)
      val markers = (answerStrings(a) :+ answerJson(Some(a))).flatMap(t =>
        markersIn(t).toVector.map(m => s"$label: marker '$m' in: $t")
      )
      val cites = a.claims.collect {
        case c if c.evidenceIds.exists(i => qIds.contains(i.value)) =>
          s"$label: kept claim ${c.claimId} cites a quarantined item"
      }
      val unc = a.claims.flatMap(_.uncertainty).flatMap { u =>
        val parts = Vector(u, u.stripPrefix(UncertaintyPrefix)) ++
          u.stripPrefix(UncertaintyPrefix).split("; ").toVector
        parts.collect {
          case p if p.trim.nonEmpty && (qNorms :+ Sem5Norm).exists(_.contains(norm(p))) =>
            s"$label: uncertainty part '$p' occurs in a quarantined item"
        }
      }
      markers ++ cites ++ unc
    }

  /** A1 §2.4 violations of value `v` in one answer (tokens, number words, rows), as messages. */
  def valueViolations(label: String, a: AnswerResponse, v: String): Vector[String] =
    answerStrings(a).collect { case t if hasValue(t, v) => s"$label: value $v in: $t" } ++
      a.researchers.collect {
        case x if new JBigDecimal(x.value.toString).compareTo(new JBigDecimal(v)) == 0 =>
          s"$label: researcher row value $v: $x"
      }
}
