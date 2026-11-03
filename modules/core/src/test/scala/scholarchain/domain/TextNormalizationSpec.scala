package scholarchain.domain

import java.io.File
import java.lang.reflect.Modifier
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths}
import java.text.Normalizer
import java.util.{Locale, Random}
import java.util.concurrent.TimeUnit

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Try

import scholarchain.domain.EitherSyntax._

import Fixtures.{ok, resource}

// Rules of text-normalization-v1, numbered as in work order 4B1-DOMAIN-1. Shared test source: it
// compiles and runs for core and core212. The expected outputs of the golden file were computed by a
// Python program that shares no code with the implementation.
class TextNormalizationSpec extends AnyFunSuite {

  private val goldenName = "domain/text-normalization-v1.synthetic.golden.json"
  private val goldenText = resource(goldenName)
  private val golden = ujson.read(goldenText)

  private case class TextCase(name: String, input: String, output: Option[String])
  private case class DoiOutput(normalized: String, wrapper: Option[String], shape: Boolean)
  private case class DoiCase(name: String, input: String, output: Option[DoiOutput])

  private def nullableStr(v: ujson.Value): String = if (v.isNull) null else v.str

  private def optStr(v: ujson.Value): Option[String] = Option(nullableStr(v))

  private def textCases(section: String): Vector[TextCase] =
    golden(section).arr.toVector.map { c =>
      TextCase(c("name").str, nullableStr(c("input")), optStr(c("output")))
    }

  private val doiCases: Vector[DoiCase] =
    golden("lexicalDoi").arr.toVector.map { c =>
      val output = c("output")
      DoiCase(
        c("name").str,
        nullableStr(c("input")),
        if (output.isNull) None
        else
          Some(
            DoiOutput(
              output("normalized").str,
              optStr(output("wrapper")),
              output("hasDoiShape").bool
            )
          )
      )
    }

  private val canonicalCases = textCases("canonical")
  private val foldedCases = textCases("folded")

  private val goldenInputs: Vector[String] =
    (canonicalCases.map(_.input) ++ foldedCases.map(_.input) ++ doiCases.map(_.input)).distinct

  private def cp(codePoint: Int): String = new String(Character.toChars(codePoint))

  // Written without a surrogate literal, so no tool or compiler stage rewrites the source text.
  private val highSurrogate: String = String.valueOf(0xd83d.toChar)
  private val lowSurrogate: String = String.valueOf(0xdc00.toChar)

  private def label(s: String): String =
    if (s == null) "null" else s.take(12).map(c => "\\u%04x".format(c.toInt)).mkString

  private def nfc(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFC)

  private val whitespaceCodePoints: Vector[Int] =
    (Vector(0x09, 0x0a, 0x0b, 0x0c, 0x0d, 0x20, 0x85, 0xa0, 0x1680) ++
      (0x2000 to 0x200a) ++
      Vector(0x2028, 0x2029, 0x202f, 0x205f, 0x3000)).toVector

  private val controlLikeNonWhitespace: Vector[Int] = Vector(0x1c, 0x1d, 0x1e, 0x1f)
  private val formatNonWhitespace: Vector[Int] = Vector(0x200b, 0x200c, 0x200d, 0xfeff, 0xad)

  private def parseCodePoint(text: String): Int =
    Integer.parseInt(text.stripPrefix("U+"), 16)

  private def strip(result: Either[Vector[ValidationError], LexicalDoi]) =
    result.toOption.map(d => DoiOutput(d.normalized, d.wrapper.map(_.prefix), d.hasDoiShape))

  // ---- The frozen file ---------------------------------------------------------------------------

  test("the golden file is marked synthetic, names the version, and shows code points in ASCII") {
    assert(goldenName.contains(".synthetic."))
    assert(golden("synthetic").bool)
    assertResult(TextNormalization.Version)(golden("version").str)
    assert(goldenText.forall(_ < 0x80))
    assert(goldenText.endsWith("}\n"))
  }

  test("the golden file has the frozen number of cases, so none disappears unnoticed") {
    assertResult(48)(canonicalCases.size)
    assertResult(28)(foldedCases.size)
    assertResult(74)(doiCases.size)
  }

  test("the golden whitespace lists are the lists this spec states") {
    assertResult(whitespaceCodePoints)(
      golden("whitespace").arr.toVector.map(v => parseCodePoint(v.str))
    )
    assertResult((controlLikeNonWhitespace ++ formatNonWhitespace).sorted)(
      golden("notWhitespace").arr.toVector.map(v => parseCodePoint(v.str)).sorted
    )
  }

  test("JSON escapes in the golden file reach the tests as the intended code units") {
    assertResult(String.valueOf(0xd83d.toChar))(
      canonicalCases.find(_.name == "unpaired high surrogate").get.input
    )
    assertResult(cp(0x10400))(
      canonicalCases.find(_.name == "supplementary letter stays a pair").get.input
    )
    assert(canonicalCases.exists(c => c.input == null))
  }

  canonicalCases.foreach { c =>
    test("golden canonical: " + c.name) {
      assertResult(c.output, label(c.input))(TextNormalization.canonical(c.input).toOption)
    }
  }

  foldedCases.foreach { c =>
    test("golden folded: " + c.name) {
      assertResult(c.output, label(c.input))(TextNormalization.folded(c.input).toOption)
    }
  }

  doiCases.foreach { c =>
    test("golden lexicalDoi: " + c.name) {
      val result = TextNormalization.lexicalDoi(c.input)
      assertResult(c.output, label(c.input))(strip(result))
      result.toOption.foreach(d => assert(d.original eq c.input))
    }
  }

  // ---- Rule 1, version ---------------------------------------------------------------------------

  test("rule 1: the version label is text-normalization-v1 and is a valid version label") {
    assertResult("text-normalization-v1")(TextNormalization.Version)
    assert(Text.isVersionLabel(TextNormalization.Version))
  }

  // ---- Rule 2, whitespace predicate --------------------------------------------------------------

  test("rule 2: the predicate is true for exactly the 25 listed code points of all of Unicode") {
    assertResult(25)(whitespaceCodePoints.size)
    assertResult(whitespaceCodePoints)(
      (0 to Character.MAX_CODE_POINT).filter(TextNormalization.isWhitespace).toVector
    )
  }

  test("rule 2: the listed non-whitespace code points are false, and so is any non-code point") {
    (controlLikeNonWhitespace ++ formatNonWhitespace).foreach { c =>
      assert(!TextNormalization.isWhitespace(c), "U+" + Integer.toHexString(c))
    }
    Vector(-1, Int.MinValue, Int.MaxValue, Character.MAX_CODE_POINT + 1).foreach { c =>
      assert(!TextNormalization.isWhitespace(c))
    }
  }

  // ---- Rule 3, canonical -------------------------------------------------------------------------

  test("rule 3a: null is a Left at the whole-value path, without an exception") {
    assertResult(Vector(ValidationError("$", "must not be null")))(
      TextNormalization.canonical(null).errs
    )
  }

  test("rule 3b: every placement of an unpaired surrogate is a Left") {
    Vector(
      highSurrogate,
      lowSurrogate,
      "a" + highSurrogate,
      lowSurrogate + "a",
      "a" + highSurrogate + "b",
      " " + lowSurrogate + " ",
      lowSurrogate + highSurrogate
    ).foreach { s =>
      assertResult(Vector(ValidationError("$", "contains an unpaired surrogate")), label(s))(
        TextNormalization.canonical(s).errs
      )
    }
  }

  test("rule 3b: a well-formed surrogate pair is accepted") {
    assertResult(Right(cp(0x1f600)))(TextNormalization.canonical(cp(0x1f600)))
  }

  test("rule 3c: canonically equivalent strings have one canonical form") {
    Vector(
      ("e\u0301", "\u00e9"),
      ("a\u0307\u0323", "a\u0323\u0307"),
      ("\u1100\u1161", "\uac00"),
      ("\u212b", "A\u030a"),
      ("\u1e69", "s\u0307\u0323")
    ).foreach { case (one, other) =>
      assertResult(TextNormalization.canonical(other), label(one))(
        TextNormalization.canonical(one)
      )
    }
  }

  test("rule 3d: every whitespace code point is trimmed at both ends and collapses inside") {
    whitespaceCodePoints.foreach { c =>
      val w = cp(c)
      val clue = "U+" + Integer.toHexString(c)
      assertResult(Right("a"), clue)(TextNormalization.canonical(w + "a" + w))
      assertResult(Right("a"), clue)(TextNormalization.canonical(w + w + "a" + w + w))
      assertResult(Right("a b"), clue)(TextNormalization.canonical("a" + w + "b"))
      assertResult(Right("a b"), clue)(TextNormalization.canonical("a" + w + w + " " + w + "b"))
      assert(TextNormalization.canonical(w).isLeft, clue)
    }
  }

  test("rule 3d: a run of all 25 code points becomes one U+0020") {
    val run = whitespaceCodePoints.map(cp).mkString
    assertResult(Right("a b"))(TextNormalization.canonical(run + "a" + run + "b" + run))
    assert(TextNormalization.canonical(run).isLeft)
  }

  test("rule 3d: the listed non-whitespace code points stay at both ends and inside") {
    (controlLikeNonWhitespace ++ formatNonWhitespace).foreach { c =>
      val n = cp(c)
      val clue = "U+" + Integer.toHexString(c)
      assertResult(Right("a" + n + "b"), clue)(TextNormalization.canonical("a" + n + "b"))
      assertResult(Right(n + "a" + n), clue)(TextNormalization.canonical(n + "a" + n))
      assertResult(Right(n + "a" + n), clue)(TextNormalization.canonical(" " + n + "a" + n + "\t"))
      assertResult(Right("a " + n + " b"), clue)(
        TextNormalization.canonical("a\u00a0" + n + "\u3000b")
      )
    }
  }

  test("rule 3e: blank is judged by Text.isBlank on the result, not by the whitespace predicate") {
    assert(Text.isBlank("\u001c"))
    assert(!Text.isBlank("\u0085"))
    assertResult(Vector(ValidationError("$", "must not be blank")))(
      TextNormalization.canonical("\u001c").errs
    )
    // U+0085 is not blank to Text.isBlank, but it is whitespace, so it trims to the empty string.
    assertResult(Vector(ValidationError("$", "must not be blank")))(
      TextNormalization.canonical("\u0085").errs
    )
    assertResult(Vector(ValidationError("$", "must not be blank")))(
      TextNormalization.canonical("").errs
    )
    assert(TextNormalization.canonical("\u001c \u001d").isLeft)
    assertResult(Right("\u200b"))(TextNormalization.canonical("\u200b"))
  }

  test("rule 3f: letter case is unchanged") {
    assertResult(Right("ADA Example \u00c9"))(TextNormalization.canonical(" ADA  Example \u00c9"))
  }

  test("rule 3: the result is NFC and canonical is idempotent on every golden value") {
    canonicalCases.flatMap(_.output).foreach { value =>
      assertResult(value, label(value))(nfc(value))
      assertResult(Right(value), label(value))(TextNormalization.canonical(value))
    }
  }

  // ---- Rule 4, folded ----------------------------------------------------------------------------

  test("rule 4: folded rejects exactly what canonical rejects") {
    (Vector("x") ++ goldenInputs).foreach { input =>
      assertResult(TextNormalization.canonical(input).isLeft, label(input))(
        TextNormalization.folded(input).isLeft
      )
    }
    assertResult(TextNormalization.canonical(null).errs)(TextNormalization.folded(null).errs)
  }

  test("rule 4: lower-casing happens after canonical, and composes again afterwards") {
    assertResult(Right("\u00e9 \u00e9"))(TextNormalization.folded(" E\u0301\t\u00c9 "))
    assertResult(Right("i\u0307"))(TextNormalization.folded("I\u0307"))
    // No precomposed capital exists, so only the NFC after lower-casing can compose this pair.
    assertResult(Right("J\u030c"))(TextNormalization.canonical("J\u030c"))
    assertResult(Right("\u01f0"))(TextNormalization.folded("J\u030c"))
    assertResult(Right("\u03b1\u03c2 \u03c3\u03b1"))(
      TextNormalization.folded("\u0391\u03a3 \u03a3\u0391")
    )
  }

  private def foldsStably(input: String): Boolean =
    TextNormalization.folded(input).forall(v => TextNormalization.folded(v) == Right(v))

  test("rule 4: folded is idempotent on every code point of Unicode, alone") {
    val scalars = (0 to Character.MAX_CODE_POINT).filterNot(c => c >= 0xd800 && c <= 0xdfff)
    assertResult(Vector.empty[Int])(scalars.filterNot(c => foldsStably(cp(c))).toVector)
  }

  test("rule 4: folded is idempotent for every cased letter followed by a combining mark") {
    val cased = (0 to 0x1ffff).filter { c =>
      Character.isUpperCase(c) || Character.isTitleCase(c) || Character.isLowerCase(c)
    }
    val inputs = for {
      base <- cased
      mark <- 0x0300 to 0x036f
    } yield cp(base) + cp(mark)
    assertResult(Vector.empty[String])(inputs.filterNot(foldsStably).map(label).toVector)
  }

  test("rule 4: folded is idempotent on every golden value") {
    (canonicalCases ++ foldedCases)
      .flatMap(c => TextNormalization.folded(c.input).toOption)
      .foreach { value =>
        assertResult(Right(value), label(value))(TextNormalization.folded(value))
      }
  }

  // ---- Rule 5, lexical DOI -----------------------------------------------------------------------

  test("rule 5: the wrapper list is exactly the five stated wrappers, in lower case") {
    assertResult(
      Vector(
        "https://doi.org/",
        "http://doi.org/",
        "https://dx.doi.org/",
        "http://dx.doi.org/",
        "doi:"
      )
    )(DoiWrapper.values.map(_.prefix))
  }

  test("rule 5: the golden file exercises every wrapper") {
    assertResult(DoiWrapper.values.map(_.prefix).toSet)(
      doiCases.flatMap(_.output).flatMap(_.wrapper).toSet
    )
  }

  test("rule 5a: null and unpaired surrogates are a Left") {
    assertResult(Vector(ValidationError("$", "must not be null")))(
      TextNormalization.lexicalDoi(null).errs
    )
    assertResult(Vector(ValidationError("$", "contains an unpaired surrogate")))(
      TextNormalization.lexicalDoi("10.1/" + highSurrogate).errs
    )
    assertResult(Vector(ValidationError("$", "contains an unpaired surrogate")))(
      TextNormalization.lexicalDoi(lowSurrogate).errs
    )
  }

  test("rule 5: original is exactly the input, not trimmed, not lower-cased, not NFC") {
    val input = " \u00a0DOI:10.1/E\u0301\u2003\n"
    val doi = ok(TextNormalization.lexicalDoi(input))
    assert(doi.original eq input)
    assertResult("10.1/\u00e9")(doi.normalized)
    assertResult(Some(DoiWrapper.DoiScheme))(doi.wrapper)
    assert(doi.hasDoiShape)
  }

  test("rule 5b: every whitespace code point is trimmed, with the same predicate as canonical") {
    whitespaceCodePoints.foreach { c =>
      val w = cp(c)
      assertResult(Some("10.1/x"), "U+" + Integer.toHexString(c))(
        TextNormalization.lexicalDoi(w + "10.1/x" + w).toOption.map(_.normalized)
      )
    }
  }

  test("rule 5b: a wrapper is found after trimming and after NFC") {
    assertResult(Some(Some(DoiWrapper.DoiScheme)))(
      TextNormalization.lexicalDoi("\u3000doi:10.1/x").toOption.map(_.wrapper)
    )
  }

  test("rule 5c: every internal whitespace code point is a Left") {
    whitespaceCodePoints.foreach { c =>
      assert(
        TextNormalization.lexicalDoi("10.1/a" + cp(c) + "b").isLeft,
        "U+" + Integer.toHexString(c)
      )
    }
  }

  test("rule 5c: control characters are a Left anywhere, because they are never trimmed") {
    (Vector(0x00, 0x01, 0x7f, 0x80, 0x9f) ++ controlLikeNonWhitespace).foreach { c =>
      val control = cp(c)
      val clue = "U+" + Integer.toHexString(c)
      assert(TextNormalization.lexicalDoi("10.1/a" + control + "b").isLeft, clue)
      assert(TextNormalization.lexicalDoi(control + "10.1/x").isLeft, clue)
      assert(TextNormalization.lexicalDoi("10.1/x" + control).isLeft, clue)
    }
  }

  test("rule 5c: format characters are token characters and stay") {
    formatNonWhitespace.foreach { c =>
      val f = cp(c)
      assertResult(Some("10.1/a" + f + "b"), "U+" + Integer.toHexString(c))(
        TextNormalization.lexicalDoi("10.1/a" + f + "b").toOption.map(_.normalized)
      )
    }
  }

  test("rule 5c: the token limit applies to the trimmed value, wrapper included") {
    val atLimit = "10.1/" + ("a" * (Limits.MaxTokenLength - 5))
    assertResult(Limits.MaxTokenLength)(atLimit.length)
    assertResult(Some(atLimit))(TextNormalization.lexicalDoi(atLimit).toOption.map(_.normalized))
    assert(TextNormalization.lexicalDoi(atLimit + "a").isLeft)
    assertResult(Some(atLimit))(
      TextNormalization.lexicalDoi("  " + atLimit + "  ").toOption.map(_.normalized)
    )
    assert(TextNormalization.lexicalDoi("doi:" + atLimit).isLeft)
  }

  test("rule 5c: the token limit is judged after NFC and trimming") {
    val decomposed = "10.1/" + ("a" * (Limits.MaxTokenLength - 6)) + "e\u0301"
    assertResult(Limits.MaxTokenLength + 1)(decomposed.length)
    assertResult(Some(Limits.MaxTokenLength))(
      TextNormalization.lexicalDoi(decomposed).toOption.map(_.normalized.length)
    )
  }

  test("rule 5c: lower-casing may lengthen a value past the token limit, and no rule rejects it") {
    val input = "\u0130" * Limits.MaxTokenLength
    assertResult(Some(2 * Limits.MaxTokenLength))(
      TextNormalization.lexicalDoi(input).toOption.map(_.normalized.length)
    )
  }

  test("rule 5d: every wrapper unwraps in every ASCII letter case tried") {
    DoiWrapper.values.foreach { w =>
      val alternating = w.prefix.zipWithIndex.map { case (c, i) =>
        if (i % 2 == 0) Character.toUpperCase(c) else c
      }.mkString
      Vector(w.prefix, w.prefix.toUpperCase(Locale.ROOT), alternating).foreach { prefix =>
        val doi = ok(TextNormalization.lexicalDoi(prefix + "10.1/X"))
        assertResult(Some(w), prefix)(doi.wrapper)
        assertResult("10.1/x", prefix)(doi.normalized)
        assert(doi.hasDoiShape, prefix)
      }
    }
  }

  test("rule 5d: at most one wrapper comes off, for every ordered pair of wrappers") {
    for {
      outer <- DoiWrapper.values
      inner <- DoiWrapper.values
    } {
      val doi = ok(TextNormalization.lexicalDoi(outer.prefix + inner.prefix + "10.1/x"))
      assertResult(Some(outer))(doi.wrapper)
      assertResult(inner.prefix + "10.1/x")(doi.normalized)
      assert(!doi.hasDoiShape)
    }
  }

  test("rule 5d: letters that only case-map to ASCII do not match a wrapper") {
    Vector("do\u0131:10.1/x", "DO\u0130:10.1/x", "http\u017f://doi.org/10.1/x").foreach { input =>
      assertResult(None, label(input))(ok(TextNormalization.lexicalDoi(input)).wrapper)
    }
  }

  test("rule 5d: a wrapper matches only at the start of the value") {
    val doi = ok(TextNormalization.lexicalDoi("x:doi:10.1/x"))
    assertResult(None)(doi.wrapper)
    assertResult("x:doi:10.1/x")(doi.normalized)
  }

  test("rule 5e: lower-casing uses the root rules, then NFC applies again") {
    assertResult(Some("10.1/\u00e9"))(
      TextNormalization.lexicalDoi("10.1/E\u0301").toOption.map(_.normalized)
    )
    assertResult(Some("10.1/title.i"))(
      TextNormalization.lexicalDoi("DOI:10.1/TITLE.I").toOption.map(_.normalized)
    )
    assertResult(Some("10.1/\u01f0"))(
      TextNormalization.lexicalDoi("10.1/J\u030c").toOption.map(_.normalized)
    )
  }

  test("rule 5f: nothing left after the wrapper is a Left") {
    DoiWrapper.values.foreach { w =>
      assertResult(Vector(ValidationError("$", "has no value after the wrapper")), w.prefix)(
        TextNormalization.lexicalDoi(w.prefix).errs
      )
    }
  }

  test("rule 5g: no percent decoding and no trimming of punctuation, query, or fragment") {
    Vector("10.1/a%2fb", "10.1/x.", "10.1/x,", "10.1/x)", "10.1/x?a=b", "10.1/x#f").foreach { s =>
      assertResult(Some(s))(TextNormalization.lexicalDoi(s).toOption.map(_.normalized))
    }
  }

  test("rule 5h: hasDoiShape is decided on the normalized value") {
    assert(ok(TextNormalization.lexicalDoi("doi:10.1/x")).hasDoiShape)
    assert(!ok(TextNormalization.lexicalDoi("doi:doi:10.1/x")).hasDoiShape)
    assert(!ok(TextNormalization.lexicalDoi("10./x")).hasDoiShape)
    assert(!ok(TextNormalization.lexicalDoi("10.1/")).hasDoiShape)
    assert(!ok(TextNormalization.lexicalDoi("10.1")).hasDoiShape)
    assert(!ok(TextNormalization.lexicalDoi("10.")).hasDoiShape)
    assert(ok(TextNormalization.lexicalDoi("10.1//")).hasDoiShape)
  }

  test("rule 5: a non-DOI string is handled lexically, with no verdict") {
    val input = "https://Example.invalid/Paper/1"
    val doi = ok(TextNormalization.lexicalDoi(input))
    assertResult("https://example.invalid/paper/1")(doi.normalized)
    assertResult(None)(doi.wrapper)
    assert(!doi.hasDoiShape)
    assertResult(input)(doi.original)
  }

  test("rule 5: the public surface is the five named members, so no value can pick a DOI") {
    val owner = TextNormalization.getClass
    val members = owner.getDeclaredMethods.toVector
      .filter(m => Modifier.isPublic(m.getModifiers) && !m.isSynthetic)
      .map(_.getName)
      .filterNot(_.contains("$"))
      .sorted
    assertResult(Vector("Version", "canonical", "folded", "isWhitespace", "lexicalDoi"))(members)
    val single = owner.getDeclaredMethod("lexicalDoi", classOf[String])
    assertResult(classOf[Either[_, _]])(single.getReturnType)
  }

  // ---- Semantic limits ---------------------------------------------------------------------------

  test("limits: accents, confusables, and compatibility forms stay distinct after folding") {
    Vector(
      ("Muller", "M\u00fcller"),
      ("Muller", "Mueller"),
      ("resume", "r\u00e9sum\u00e9"),
      ("A", "\u0410"),
      ("A", "\u0391"),
      ("i", "\u0131"),
      ("fi", "\ufb01"),
      ("A", "\uff21"),
      ("1", "\u2460"),
      ("O'Brien", "OBrien"),
      ("O'Brien", "O\u2019Brien"),
      ("a-b", "a\u2010b"),
      ("ss", "\u00df")
    ).foreach { case (one, other) =>
      val left = TextNormalization.folded(one)
      assert(left != TextNormalization.folded(other), label(one) + " vs " + label(other))
    }
  }

  test("limits: NFC singletons do apply, because NFC requires them") {
    assertResult(TextNormalization.folded("k"))(TextNormalization.folded("\u212a"))
    assertResult(TextNormalization.folded("\u00e5"))(TextNormalization.folded("\u212b"))
  }

  test("totality: no error message echoes the input") {
    val marker = "ZQXMARKER"
    Vector(
      (marker + highSurrogate, TextNormalization.canonical(marker + highSurrogate).errs),
      (marker + highSurrogate, TextNormalization.folded(marker + highSurrogate).errs),
      (marker + lowSurrogate, TextNormalization.lexicalDoi(marker + lowSurrogate).errs),
      (marker + " x", TextNormalization.lexicalDoi(marker + " x").errs),
      (marker + "\u0001", TextNormalization.lexicalDoi(marker + "\u0001").errs),
      (marker * 100, TextNormalization.lexicalDoi(marker * 100).errs)
    ).foreach { case (input, errors) =>
      assert(errors.nonEmpty, label(input))
      assert(!errors.exists(_.toString.contains(marker)), label(input))
    }
  }

  test("totality and invariants hold on 20000 seeded hostile strings") {
    val fragments = Vector(
      " ",
      "\t",
      "\u00a0",
      "\u0085",
      "\u2000",
      "\u2029",
      "\u3000",
      "\u200b",
      "\ufeff",
      "\u001c",
      "\u00ad",
      "\u0000",
      "a",
      "I",
      "\u0130",
      "\u0131",
      "\u03a3",
      "\u0391",
      "e",
      "E",
      "\u0301",
      "\u0323",
      "\u0307",
      "\u212a",
      "\u1e9e",
      cp(0x10400),
      highSurrogate,
      lowSurrogate,
      "doi:",
      "DOI:",
      "https://doi.org/",
      "10.",
      "/",
      "10.1/x"
    )
    val random = new Random(4101L)
    (0 until 20000).foreach { _ =>
      val input =
        Vector.fill(random.nextInt(10))(fragments(random.nextInt(fragments.size))).mkString
      val clue = label(input)
      val canonical = TextNormalization.canonical(input)
      val folded = TextNormalization.folded(input)
      val doi = TextNormalization.lexicalDoi(input)
      assertResult(canonical.isLeft, clue)(folded.isLeft)
      canonical.foreach { value =>
        assert(Text.isWellFormed(value), clue)
        assert(!Text.isBlank(value), clue)
        assertResult(value, clue)(nfc(value))
        assert(!value.startsWith(" ") && !value.endsWith(" ") && !value.contains("  "), clue)
        assert(!value.exists(c => c != ' ' && TextNormalization.isWhitespace(c.toInt)), clue)
        assertResult(Right(value), clue)(TextNormalization.canonical(value))
      }
      folded.foreach { value =>
        assertResult(value, clue)(nfc(value))
        assertResult(Right(value), clue)(TextNormalization.folded(value))
      }
      doi.foreach { value =>
        assert(value.original eq input, clue)
        assert(value.normalized.nonEmpty, clue)
        assertResult(value.normalized, clue)(nfc(value.normalized))
      }
    }
  }

  test("determinism: repeated calls agree on every golden input") {
    goldenInputs.foreach { input =>
      assertResult(1, label(input))(
        Vector.fill(5)(TextNormalizationLocaleProbe.evaluate(input)).distinct.size
      )
    }
  }

  // ---- Default locale ----------------------------------------------------------------------------

  // Locale.setDefault is process-wide, and suites here run in parallel in one JVM, so even a restored
  // change would race with them. The Turkish default exists only in a child JVM, and this JVM's
  // default is never written. The control line proves that the child's default really is Turkish.
  private val probeTimeoutSeconds = 120L

  private def locationOf(c: Class[_]): String =
    Paths.get(c.getProtectionDomain.getCodeSource.getLocation.toURI).toString

  private def probeClasspath: String = {
    val loader = getClass.getClassLoader
    val scala3Library =
      Try[Class[_]](Class.forName("scala.runtime.Scala3RunTime", false, loader)).toOption
    val classes = Vector[Class[_]](
      TextNormalizationLocaleProbe.getClass,
      TextNormalization.getClass,
      classOf[scala.Product]
    ) ++ scala3Library.toVector
    classes.map(locationOf).distinct.mkString(File.pathSeparator)
  }

  private def runProbe(
      languageArguments: Vector[String],
      inputs: Vector[String]
  ): Vector[String] = {
    val javaBinary = Paths.get(System.getProperty("java.home"), "bin", "java").toString
    val mainClass = TextNormalizationLocaleProbe.getClass.getName.stripSuffix("$")
    val command = new java.util.ArrayList[String]()
    (Vector(javaBinary, "-Xmx128m") ++ languageArguments ++
      Vector("-cp", probeClasspath, mainClass) ++
      inputs.map(TextNormalizationLocaleProbe.encode)).foreach(a => command.add(a))
    val stdout = Files.createTempFile("text-normalization-probe", ".out")
    val stderr = Files.createTempFile("text-normalization-probe", ".err")
    try {
      val process = new ProcessBuilder(command)
        .redirectOutput(stdout.toFile)
        .redirectError(stderr.toFile)
        .start()
      val finished = process.waitFor(probeTimeoutSeconds, TimeUnit.SECONDS)
      if (!finished) process.destroyForcibly()
      val errors = new String(Files.readAllBytes(stderr), StandardCharsets.UTF_8)
      assert(finished, "the probe JVM did not finish in time")
      assertResult(0, errors)(process.exitValue())
      new String(Files.readAllBytes(stdout), StandardCharsets.UTF_8).split("\\R").toVector
    } finally {
      Files.deleteIfExists(stdout)
      Files.deleteIfExists(stderr)
    }
  }

  test("a Turkish default locale in a child JVM changes no result on any golden input") {
    val before = Locale.getDefault
    val inputs = goldenInputs ++ Vector("TITLE I", "DOI:10.1/I", "HTTPS://DOI.ORG/10.1/I")
    val lines = runProbe(Vector("-Duser.language=tr", "-Duser.country=TR"), inputs)
    assertResult("locale tr-TR")(lines.head)
    assertResult("control " + TextNormalizationLocaleProbe.encode("\u0131"))(lines(1))
    assertResult(inputs.size)(lines.size - 2)
    assertResult(inputs.map(TextNormalizationLocaleProbe.evaluate))(lines.drop(2))
    assertResult(before)(Locale.getDefault)
  }
}

/** The main class of the child JVM above. It writes only ASCII hex, so that its output does not
  * depend on the child's default charset. It loads no JSON library: the parent passes the inputs.
  */
object TextNormalizationLocaleProbe {

  def encode(s: String): String =
    if (s == null) "n"
    else "s" + s.map(c => Integer.toHexString(c.toInt + 0x10000).substring(1)).mkString

  def decode(argument: String): String =
    if (argument == "n") null
    else argument.drop(1).grouped(4).map(h => Integer.parseInt(h, 16).toChar).mkString

  def evaluate(input: String): String =
    encode(
      TextNormalization.canonical(input).toString + "|" +
        TextNormalization.folded(input).toString + "|" +
        TextNormalization.lexicalDoi(input).toString
    )

  def main(args: Array[String]): Unit = {
    println("locale " + Locale.getDefault.toLanguageTag)
    println("control " + encode("I".toLowerCase(Locale.getDefault)))
    args.foreach(argument => println(evaluate(decode(argument))))
  }
}
