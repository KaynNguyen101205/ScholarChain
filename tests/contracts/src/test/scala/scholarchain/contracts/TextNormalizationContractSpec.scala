package scholarchain.contracts

import java.io.{ByteArrayOutputStream, File, PrintStream}
import java.nio.charset.StandardCharsets
import java.nio.file.Paths
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._

import ContractSupport._

// Independent tests of the stated text-normalization-v1 rules (work order 4B1-TEST-1), Scala 3
// against `core`. Expected values are worked out by hand from the rules or come from the separate
// Python implementation in tests/contracts/tools/gen_text_normalization_vectors.py. None comes from
// the code under test or from the module's own tests and golden file.
//
// The Scala 2.12 variant core212 is not reachable from contractTests. The module's shared spec
// covers it.
//
// A failing test here marks a defect in modules/core, owned by domain-engineer. Do not weaken it.
class TextNormalizationContractSpec extends AnyFunSuite {

  import TextNormalizationLocaleCases._

  private type Result[A] = Either[Vector[ValidationError], A]

  private val Whitespace: Vector[Int] =
    Vector(0x09, 0x0a, 0x0b, 0x0c, 0x0d, 0x20, 0x85, 0xa0, 0x1680) ++
      (0x2000 to 0x200a).toVector ++
      Vector(0x2028, 0x2029, 0x202f, 0x205f, 0x3000)
  private val WhitespaceSet: Set[Int] = Whitespace.toSet

  private val ListedNonWhitespace: Vector[Int] =
    Vector(0x1c, 0x1d, 0x1e, 0x1f, 0x200b, 0x200c, 0x200d, 0xfeff, 0xad)

  private def allScalars: Iterator[Int] =
    (0 to 0x10ffff).iterator.filterNot(c => c >= 0xd800 && c <= 0xdfff)

  private def str(codePoint: Int): String = new String(Character.toChars(codePoint))
  private def u(codePoint: Int): String = f"U+$codePoint%04X"
  private def nfc(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFC)
  private def labelled(s: String): String = if (s == null) "null" else s"[${hex(s)}]"

  private def noFindings(findings: Iterable[String]): Unit =
    assert(
      findings.isEmpty,
      findings.take(40).mkString(s"${findings.size} findings:\n", "\n", "\n")
    )

  private def differs[A](name: String, input: String, observed: Result[A], want: Option[A]) =
    if (observed.toOption == want && observed.isLeft == want.isEmpty) None
    else Some(s"$name ${labelled(input)}: expected $want, observed $observed")

  private def canonicalIs(input: String, want: String): Option[String] =
    differs("canonical", input, TextNormalization.canonical(input), Some(want))
  private def foldedIs(input: String, want: String): Option[String] =
    differs("folded", input, TextNormalization.folded(input), Some(want))

  private def checkDoi(
      input: String,
      normalized: String,
      wrapper: Option[DoiWrapper],
      shape: Boolean
  ): Option[String] =
    TextNormalization.lexicalDoi(input) match {
      case Left(errors) => Some(s"lexicalDoi ${labelled(input)}: unexpected Left $errors")
      case Right(doi)   =>
        val problems = Vector(
          if (doi.original == input) None else Some(s"original ${labelled(doi.original)}"),
          if (doi.normalized == normalized) None
          else Some(s"normalized ${labelled(doi.normalized)}"),
          if (doi.wrapper == wrapper) None else Some(s"wrapper ${doi.wrapper}"),
          if (doi.hasDoiShape == shape) None else Some(s"hasDoiShape ${doi.hasDoiShape}")
        ).flatten
        if (problems.isEmpty) None
        else Some(s"lexicalDoi ${labelled(input)}: ${problems.mkString(", ")}")
    }

  private def doiLeft(input: String): Option[String] =
    TextNormalization.lexicalDoi(input) match {
      case Left(errors) if errors.nonEmpty => None
      case other => Some(s"lexicalDoi ${labelled(input)}: expected a Left, observed $other")
    }

  // ---- version and API surface ----------------------------------------------------------------

  test("the version label is text-normalization-v1") {
    assertResult("text-normalization-v1")(TextNormalization.Version)
  }

  test("DoiWrapper.values holds exactly the five stated wrappers") {
    assertResult(
      Set[DoiWrapper](
        DoiWrapper.HttpsDoiOrg,
        DoiWrapper.HttpDoiOrg,
        DoiWrapper.HttpsDxDoiOrg,
        DoiWrapper.HttpDxDoiOrg,
        DoiWrapper.DoiScheme
      )
    )(DoiWrapper.values.toSet)
    assertResult(5)(DoiWrapper.values.size)
  }

  test("rule 9: the only DOI entry point takes one String, so no API can pick among several") {
    val doiMethods = TextNormalization.getClass.getMethods.toVector
      .filter(_.getName.toLowerCase(Locale.ROOT).contains("doi"))
    // A name with $ is the JVM form of a private member that the compiler had to widen, not API.
    assertResult(Vector("lexicalDoi"))(
      doiMethods.map(_.getName).filterNot(_.contains("$")).distinct
    )
    doiMethods.foreach { method =>
      assertResult(Vector[Class[?]](classOf[String]), method.toString)(
        method.getParameterTypes.toVector
      )
    }
  }

  // ---- whitespace predicate -------------------------------------------------------------------

  test("the stated whitespace list has 25 code points and each one is whitespace") {
    assertResult(25)(WhitespaceSet.size)
    noFindings(Whitespace.filterNot(TextNormalization.isWhitespace).map(u))
  }

  test("isWhitespace is false for every other code point, over the whole Unicode range") {
    val wrong = (0 to 0x10ffff).iterator
      .filter(cp => TextNormalization.isWhitespace(cp) != WhitespaceSet.contains(cp))
      .map(u)
      .toVector
    noFindings(wrong)
  }

  test("isWhitespace is false for the explicitly listed lookalikes") {
    val lookalikes =
      ListedNonWhitespace ++ Vector(0x180e, 0x2060, 0xb7, 0x00, 0x7f, 0x84, 0x86, 0x9f)
    noFindings(lookalikes.filter(TextNormalization.isWhitespace).map(u))
  }

  test("isWhitespace is false, and does not throw, for integers that are not code points") {
    val notCodePoints = Vector(-1, Int.MinValue, 0x110000, Int.MaxValue)
    noFindings(notCodePoints.filter(TextNormalization.isWhitespace).map(_.toString))
  }

  // ---- null and unpaired surrogates -----------------------------------------------------------

  test("null is a Left in all three functions and does not throw") {
    assert(left(TextNormalization.canonical(null)).nonEmpty)
    assert(left(TextNormalization.folded(null)).nonEmpty)
    assert(left(TextNormalization.lexicalDoi(null)).nonEmpty)
  }

  private val unpaired = Vector(
    "\ud800",
    "\udc00",
    "\udbff",
    "\udfff",
    "abc\ud83d",
    "\ude00abc",
    "a\ud83db",
    "a\ude00b",
    "\ude00\ud83d",
    "\ud83d\ud83d\ude00",
    "\ud83d\ude00\ude00",
    " \ud800 ",
    "10.1/\ud800",
    "\udc0010.1/a",
    "doi:\ud800"
  )

  test("an unpaired surrogate is a Left in all three functions, in every position") {
    noFindings(unpaired.flatMap { input =>
      Vector(
        Option.when(TextNormalization.canonical(input).isRight)(s"canonical ${labelled(input)}"),
        Option.when(TextNormalization.folded(input).isRight)(s"folded ${labelled(input)}"),
        Option.when(TextNormalization.lexicalDoi(input).isRight)(s"lexicalDoi ${labelled(input)}")
      ).flatten
    })
  }

  test("a surrogate pair is well formed and is preserved") {
    noFindings(
      Vector(
        canonicalIs("a\ud83d\ude00b", "a\ud83d\ude00b"),
        canonicalIs(" \ud83d\ude00 ", "\ud83d\ude00"),
        foldedIs("\ud801\udc00", "\ud801\udc28"), // U+10400 lowers to U+10428
        checkDoi("10.1/\ud83d\ude00", "10.1/\ud83d\ude00", None, shape = true)
      ).flatten
    )
  }

  // ---- NFC ------------------------------------------------------------------------------------

  test("composed and decomposed forms become equal") {
    val groups = Vector(
      Vector("\u00e9", "e\u0301") -> "\u00e9",
      Vector("\u1ec5", "\u00ea\u0303", "e\u0302\u0303") -> "\u1ec5",
      Vector("\u00c5", "A\u030a", "\u212b") -> "\u00c5",
      Vector("\uac01", "\u1100\u1161\u11a8", "\uac00\u11a8") -> "\uac01",
      Vector("R\u00e9sum\u00e9", "Re\u0301sume\u0301") -> "R\u00e9sum\u00e9"
    )
    noFindings(groups.flatMap { case (forms, want) => forms.flatMap(canonicalIs(_, want)) })
  }

  test("reordered combining marks become equal") {
    val want = "\u1ea1\u0307" // a-dot-below, then a dot above that has nothing to compose with
    val forms = Vector("a\u0323\u0307", "a\u0307\u0323", "\u0227\u0323", "\u1ea1\u0307")
    noFindings(forms.flatMap(canonicalIs(_, want)))
    noFindings(forms.flatMap(foldedIs(_, want)))
    noFindings(
      Vector(
        canonicalIs("q\u0323\u0307", "q\u0323\u0307"),
        canonicalIs("q\u0307\u0323", "q\u0323\u0307")
      ).flatten
    )
  }

  test("NFC singletons apply, and only because NFC requires them") {
    val table = Vector(
      "\u212a" -> "K",
      "\u212b" -> "\u00c5",
      "\u2126" -> "\u03a9",
      "\u0340" -> "\u0300",
      "\u0341" -> "\u0301",
      "\u0343" -> "\u0313",
      "\u0344" -> "\u0308\u0301",
      "\u037e" -> ";",
      "\u0387" -> "\u00b7",
      "\u1fef" -> "`",
      "\uf900" -> "\u8c48",
      "\u1fbe" -> "\u03b9"
    )
    noFindings(table.flatMap { case (input, want) => canonicalIs(input, want) })
  }

  test("NFC is not a fixed recomposition: composition exclusions come out decomposed") {
    val table = Vector(
      "\u0958" -> "\u0915\u093c",
      "\ufb1d" -> "\u05d9\u05b4",
      "\u2adc" -> "\u2add\u0338"
    )
    noFindings(table.flatMap { case (input, want) => canonicalIs(input, want) })
  }

  // ---- whitespace boundaries in canonical -----------------------------------------------------

  test("every whitespace code point is removed at the start and at the end") {
    noFindings(Whitespace.flatMap { cp =>
      val ws = str(cp)
      Vector(
        canonicalIs(ws + "Qz", "Qz"),
        canonicalIs("Qz" + ws, "Qz"),
        canonicalIs(ws + "Qz" + ws, "Qz"),
        canonicalIs(ws + ws + "Qz" + ws + ws, "Qz")
      ).flatten
    })
  }

  test("every whitespace code point in the middle becomes one U+0020") {
    noFindings(Whitespace.flatMap { cp =>
      val ws = str(cp)
      Vector(
        canonicalIs("Qz" + ws + "Az", "Qz Az"),
        canonicalIs("Qz" + ws + ws + "Az", "Qz Az")
      ).flatten
    })
  }

  test("every ordered pair of whitespace code points collapses as one run") {
    noFindings(for {
      a <- Whitespace
      b <- Whitespace
      finding <- canonicalIs("Qz" + str(a) + str(b) + "Az", "Qz Az")
    } yield finding)
  }

  test("U+2000 and U+2001 are NFC singletons of U+2002 and U+2003 and still act as whitespace") {
    assertResult("\u2002")(nfc("\u2000"))
    assertResult("\u2003")(nfc("\u2001"))
    noFindings(
      Vector(
        canonicalIs("\u2000Qz\u2001", "Qz"),
        canonicalIs("Q\u2000z", "Q z"),
        canonicalIs("Q\u2001z", "Q z"),
        canonicalIs("Q\u2000\u2001z", "Q z"),
        foldedIs("Q\u2000Z", "q z")
      ).flatten
    )
  }

  test("mixed whitespace runs collapse, and separate runs stay separate") {
    noFindings(
      Vector(
        canonicalIs(" \t\r\n Qz", "Qz"),
        canonicalIs("a \t\u00a0\u2003\n\u3000b", "a b"),
        canonicalIs("a\u0085\u2028\u2029\u202f\u205f\u1680b", "a b"),
        canonicalIs("\u3000a\u00a0\u00a0b\tc\r\nd\u0085", "a b c d"),
        canonicalIs("a b", "a b")
      ).flatten
    )
  }

  test("the listed non-whitespace code points stay in place at the start, middle and end") {
    noFindings(ListedNonWhitespace.flatMap { cp =>
      val ch = str(cp)
      Vector(
        canonicalIs(ch + "Qz", ch + "Qz"),
        canonicalIs("Qz" + ch + "Az", "Qz" + ch + "Az"),
        canonicalIs("Qz" + ch, "Qz" + ch),
        canonicalIs(" " + ch + "Qz ", ch + "Qz"),
        canonicalIs("Qz " + ch + " Az", "Qz " + ch + " Az"),
        canonicalIs("Qz\u2003\u2003" + ch + "\u3000\u3000Az", "Qz " + ch + " Az")
      ).flatten
    })
  }

  test("canonical removes no control or format character") {
    val kept = Vector(0x00, 0x07, 0x1b, 0x7f, 0x80, 0x84, 0x86, 0x9f, 0x180e, 0x2060)
    noFindings(kept.flatMap(cp => canonicalIs("a" + str(cp) + "b", "a" + str(cp) + "b")))
  }

  // ---- blank inputs ---------------------------------------------------------------------------

  private val blankInputs: Vector[String] = Vector(
    "",
    " ",
    "   ",
    "\t\n\r",
    "\u3000\u2003\u00a0",
    "\u001c",
    "\u001d",
    "\u001e",
    "\u001f",
    "\u001c\u001d\u001e\u001f",
    "\u001c \u001f",
    " \u001c ",
    "\u2003\u001f\u2003\u001e"
  ) ++ Whitespace.map(str)

  test("blank-only inputs are Left in canonical and folded, including U+001C alone") {
    noFindings(blankInputs.flatMap { input =>
      Vector(
        Option.when(TextNormalization.canonical(input).isRight)(s"canonical ${labelled(input)}"),
        Option.when(TextNormalization.folded(input).isRight)(s"folded ${labelled(input)}")
      ).flatten
    })
  }

  test("code points that Text.isBlank does not treat as blank are not blank here") {
    val notBlank = Vector(0x200b, 0x200c, 0x200d, 0xfeff, 0xad, 0x00, 0x7f, 0x2060)
    noFindings(notBlank.flatMap(cp => canonicalIs(str(cp), str(cp))))
  }

  test("an information separator beside a letter keeps the value non-blank and stays put") {
    noFindings(
      Vector(
        canonicalIs("\u001cQ", "\u001cQ"),
        canonicalIs("Q\u001f", "Q\u001f"),
        canonicalIs("\u001c Q", "\u001c Q")
      ).flatten
    )
  }

  test("canonical leaves case unchanged") {
    noFindings(
      Vector(
        canonicalIs("AbC", "AbC"),
        canonicalIs("I\u0130\u0131i", "I\u0130\u0131i"),
        canonicalIs("\u0391\u03a3", "\u0391\u03a3"),
        canonicalIs("\u1e9e", "\u1e9e")
      ).flatten
    )
  }

  // ---- folded and locale-sensitive cases ------------------------------------------------------

  test("folded applies the Locale.ROOT mapping to the locale-sensitive letters") {
    val table = Vector(
      "I" -> "i",
      "\u0130" -> "i\u0307",
      "\u0131" -> "\u0131",
      "i" -> "i",
      "\u0130I\u0131i" -> "i\u0307i\u0131i",
      "DIYARBAKIR" -> "diyarbakir",
      "I\u0307" -> "i\u0307"
    )
    noFindings(table.flatMap { case (input, want) => foldedIs(input, want) })
  }

  test("folded handles final and non-final Greek sigma") {
    val table = Vector(
      "\u0391\u03a3" -> "\u03b1\u03c2",
      "\u03a3\u0391" -> "\u03c3\u03b1",
      "\u0391\u03a3\u0391" -> "\u03b1\u03c3\u03b1",
      "\u03a3" -> "\u03c3",
      "\u0391\u03a3 \u0391\u03a3" -> "\u03b1\u03c2 \u03b1\u03c2",
      "\u03c2" -> "\u03c2",
      "\u03c3" -> "\u03c3",
      "\u03b1\u03c3" -> "\u03b1\u03c3"
    )
    noFindings(table.flatMap { case (input, want) => foldedIs(input, want) })
  }

  test("folded maps U+1E9E to U+00DF and leaves U+00DF alone, never to ss") {
    noFindings(
      Vector(
        foldedIs("\u1e9e", "\u00df"),
        foldedIs("\u00df", "\u00df"),
        foldedIs("STRA\u1e9eE", "stra\u00dfe"),
        foldedIs("Stra\u00dfe", "stra\u00dfe")
      ).flatten
    )
  }

  test("folded runs NFC after lowercasing, where only the lowercase form has a composite") {
    assert(nfc("J\u030c") == "J\u030c", "this input must be stable before lowercasing")
    noFindings(
      Vector(
        foldedIs("J\u030c", "\u01f0"),
        foldedIs("T\u0308", "\u1e97"),
        foldedIs("H\u0331", "\u1e96"),
        foldedIs("W\u030a", "\u1e98")
      ).flatten
    )
  }

  test("folded applies the canonical trimming, collapsing and NFC first") {
    noFindings(
      Vector(
        foldedIs("  A\u2003\n B  ", "a b"),
        foldedIs("E\u0301", "\u00e9"),
        foldedIs("\u212a", "k"),
        foldedIs("\u2126", "\u03c9")
      ).flatten
    )
  }

  test("folded fails exactly where canonical fails") {
    val inputs = Vector(null) ++ blankInputs ++ unpaired
    noFindings(inputs.flatMap { input =>
      Option.when(TextNormalization.folded(input).isRight)(s"folded ${labelled(input)}")
    })
  }

  // ---- semantic limits ------------------------------------------------------------------------

  private def distinctEverywhere(group: Vector[String]): Vector[String] = {
    val viaCanonical = group.map(s => right(TextNormalization.canonical(s), labelled(s)))
    val viaFolded = group.map(s => right(TextNormalization.folded(s), labelled(s)))
    Vector(
      Option.when(viaCanonical.distinct.size != group.size)(s"canonical merged ${group.map(hex)}"),
      Option.when(viaFolded.distinct.size != group.size)(s"folded merged ${group.map(hex)}")
    ).flatten
  }

  test("accents stay: an accented value never equals its base-letter value") {
    val pairs = Vector(
      Vector("r\u00e9sum\u00e9", "resume"),
      Vector("Nguy\u1ec5n", "Nguyen"),
      Vector("M\u00fcller", "Muller", "Mueller"),
      Vector("\u0110\u1eb7ng", "Dang"),
      Vector("\u00c5ngstr\u00f6m", "Angstrom"),
      Vector("na\u00efve", "naive"),
      Vector("S\u00e3o", "Sao"),
      Vector("\u0141ukasz", "Lukasz"),
      Vector("S\u00f8ren", "Soren")
    )
    noFindings(pairs.flatMap(distinctEverywhere))
    noFindings(
      Vector(
        foldedIs("Nguy\u1ec5n \u0110\u1eb7ng", "nguy\u1ec5n \u0111\u1eb7ng"),
        foldedIs("\u00c9", "\u00e9"),
        canonicalIs("\u0141", "\u0141")
      ).flatten
    )
  }

  test("Latin, Cyrillic and Greek look-alikes stay distinct") {
    val groups = Vector(
      Vector("a", "\u0430", "\u03b1"),
      Vector("A", "\u0410", "\u0391"),
      Vector("o", "\u043e", "\u03bf"),
      Vector("O", "\u041e", "\u039f"),
      Vector("e", "\u0435"),
      Vector("p", "\u0440", "\u03c1"),
      Vector("c", "\u0441"),
      Vector("H", "\u041d", "\u0397"),
      Vector("B", "\u0412", "\u0392"),
      Vector("K", "\u041a", "\u039a"),
      Vector("paypal", "p\u0430ypal"),
      Vector("i", "\u0131", "\u0456")
    )
    noFindings(groups.flatMap(distinctEverywhere))
    noFindings(
      Vector(foldedIs("\u0410", "\u0430"), foldedIs("\u0391", "\u03b1")).flatten
    )
  }

  test("punctuation look-alikes stay distinct and punctuation is not removed") {
    noFindings(
      Vector(
        Vector("-", "\u2010", "\u2011", "\u2013", "\u2014", "\u2212"),
        Vector("'", "\u2019", "\u02bc"),
        Vector("a.b", "a,b", "a b", "ab", "a-b")
      ).flatMap(distinctEverywhere)
    )
    noFindings(
      Vector(
        canonicalIs("O'Neil-Smith, Jr. (ed.): a/b & c!", "O'Neil-Smith, Jr. (ed.): a/b & c!"),
        foldedIs("O'Neil-Smith, Jr.", "o'neil-smith, jr.")
      ).flatten
    )
  }

  test("full-width letters stay distinct from ASCII") {
    noFindings(
      Vector(
        canonicalIs("\uff21\uff42", "\uff21\uff42"),
        foldedIs("\uff21", "\uff41"),
        foldedIs("\uff41", "\uff41")
      ).flatten
    )
    noFindings(distinctEverywhere(Vector("Ab", "\uff21\uff42")))
    noFindings(distinctEverywhere(Vector("a", "\uff41")))
  }

  test("ligatures stay ligatures") {
    val table = Vector(
      ("\ufb01", "\ufb01", "\ufb01"),
      ("\ufb02", "\ufb02", "\ufb02"),
      ("\ufb00", "\ufb00", "\ufb00"),
      ("\u00c6", "\u00c6", "\u00e6"),
      ("\u0152", "\u0152", "\u0153"),
      ("\u0132", "\u0132", "\u0133"),
      ("\u01c4", "\u01c4", "\u01c6")
    )
    noFindings(table.flatMap { case (input, viaCanonical, viaFolded) =>
      canonicalIs(input, viaCanonical).toVector ++ foldedIs(input, viaFolded).toVector
    })
  }

  test("compatibility characters are untouched: nothing here is NFKC or NFKD") {
    val keptByBoth =
      Vector(0xb2, 0xbd, 0xaa, 0xb5, 0x17f, 0x2103, 0x2460, 0x338f, 0x03d1, 0xfe4f, 0xff61)
    noFindings(keptByBoth.flatMap { cp =>
      canonicalIs(str(cp), str(cp)).toVector ++ foldedIs(str(cp), str(cp)).toVector
    })
    noFindings(foldedIs("\u2167", "\u2177"))
  }

  test("nothing is transliterated") {
    noFindings(
      Vector(
        canonicalIs("\u5c71\u7530 \uc774", "\u5c71\u7530 \uc774"),
        foldedIs("\u0416\u0443\u043a", "\u0436\u0443\u043a"),
        foldedIs("\u0393\u03b5", "\u03b3\u03b5")
      ).flatten
    )
  }

  // ---- default locale, in child JVMs ----------------------------------------------------------

  // contractTests runs suites in parallel in one JVM, so these tests never touch Locale.setDefault
  // here. Each one starts a JVM whose default locale is set on its command line. The first checks
  // show that the child's own default mapping differs from Locale.ROOT, so the child would expose
  // an implementation that used the default locale.
  private def classpathEntry(c: Class[?]): String =
    Paths.get(c.getProtectionDomain.getCodeSource.getLocation.toURI).toString

  private def runProbe(language: String, country: String): Map[String, String] = {
    val classpath = Vector(
      classOf[TextNormalizationLocaleProbe],
      TextNormalization.getClass,
      classOf[Option[?]],
      classOf[scala.runtime.TupleXXL]
    ).map(classpathEntry).distinct.mkString(File.pathSeparator)
    val command = java.util.List.of(
      Paths.get(sys.props("java.home"), "bin", "java").toString,
      "-Xshare:auto",
      "-Xmx64m",
      s"-Duser.language=$language",
      s"-Duser.country=$country",
      "-cp",
      classpath,
      "scholarchain.contracts.TextNormalizationLocaleProbe"
    )
    val process = new ProcessBuilder(command).redirectErrorStream(true).start()
    val output = new ByteArrayOutputStream
    val reader = new Thread(() => process.getInputStream.transferTo(output): Unit)
    reader.setDaemon(true)
    reader.start()
    val finished = process.waitFor(60L, TimeUnit.SECONDS)
    if (!finished) process.destroyForcibly()
    reader.join(5000L)
    val text = output.toString(StandardCharsets.US_ASCII)
    assert(finished, s"child JVM did not finish in 60 seconds:\n$text")
    assertResult(0, s"child JVM failed:\n$text")(process.exitValue)
    text.linesIterator
      .flatMap(_.split("\t", -1) match {
        case Array(key, value) => Some(key -> value)
        case _                 => None
      })
      .toMap
  }

  private def checkProbe(
      language: String,
      country: String,
      defaultOfI: String,
      defaultOfIGrave: String
  ): Unit = {
    val observed = runProbe(language, country)
    assertResult(Some(s"$language-$country"))(observed.get("locale"))
    assertResult(Some(hex(defaultOfI)), "the child's own default mapping of I")(
      observed.get("default-I")
    )
    assertResult(Some(hex(defaultOfIGrave)), "the child's own default mapping of U+00CC")(
      observed.get("default-I-grave")
    )
    noFindings(ExpectedLines.flatMap { case (key, want) =>
      Option.when(!observed.get(key).contains(want))(s"$key: want $want, got ${observed.get(key)}")
    })
  }

  test("results under a Turkish default locale equal the hand-derived ROOT results") {
    checkProbe("tr", "TR", "\u0131", "\u00ec")
  }

  test("results under an Azeri default locale equal the hand-derived ROOT results") {
    checkProbe("az", "AZ", "\u0131", "\u00ec")
  }

  test("results under a Lithuanian default locale equal the hand-derived ROOT results") {
    checkProbe("lt", "LT", "i", "i\u0307\u0300")
  }

  test("the same cases hold in this JVM") {
    val here = probeLines(TextNormalization.folded, TextNormalization.lexicalDoi).toMap
    noFindings(ExpectedLines.flatMap { case (key, want) =>
      Option.when(!here.get(key).contains(want))(s"$key: want $want, got ${here.get(key)}")
    })
  }

  // ---- determinism, idempotence and totality --------------------------------------------------

  private lazy val sampled: Vector[String] =
    (blankInputs ++ unpaired ++ textVectors("canonical").map(v =>
      decode(v("input").str)
    )).distinct ++
      FoldCases.map(_._1) ++ DoiCases.map(_.input) ++
      Vector("R\u00e9sum\u00e9 ", "\u0130stanbul", "\u03a3\u0391\u03a3", "J\u030c", "\ufb01n")

  test("repeated calls return equal results") {
    noFindings(sampled.flatMap { input =>
      Vector(
        Option
          .when(Vector.fill(4)(TextNormalization.canonical(input)).distinct.size != 1)("canonical"),
        Option.when(Vector.fill(4)(TextNormalization.folded(input)).distinct.size != 1)("folded"),
        Option.when(Vector.fill(4)(TextNormalization.lexicalDoi(input)).distinct.size != 1)(
          "lexicalDoi"
        )
      ).flatten.map(name => s"$name ${labelled(input)}")
    })
  }

  test("folded is idempotent on the sampled set") {
    assert(sampled.size > 400, sampled.size)
    noFindings(sampled.flatMap { input =>
      TextNormalization.folded(input).toOption.flatMap(once => foldedIs(once, once))
    })
  }

  test("folded is idempotent on every single scalar value") {
    noFindings(allScalars.flatMap { cp =>
      TextNormalization.folded(str(cp)).toOption.flatMap(once => foldedIs(once, once))
    }.toVector)
  }

  test("canonical is idempotent on the sampled set") {
    noFindings(sampled.flatMap { input =>
      TextNormalization.canonical(input).toOption.flatMap(once => canonicalIs(once, once))
    })
  }

  test("every canonical Right has no outer whitespace, single U+0020 runs, and is NFC") {
    noFindings(sampled.flatMap { input =>
      TextNormalization.canonical(input).toOption.flatMap { out =>
        val points = out.codePoints.toArray.toVector
        val outer = TextNormalization.isWhitespace(points.head) ||
          TextNormalization.isWhitespace(points.last)
        val foreign = points.exists(p => p != 0x20 && TextNormalization.isWhitespace(p))
        val isNfc = Normalizer.isNormalized(out, Normalizer.Form.NFC)
        Option.when(outer || foreign || out.contains("  ") || !isNfc)(
          s"${labelled(input)} gave ${labelled(out)}"
        )
      }
    })
  }

  test("every single scalar value matches the JDK reference for canonical and folded") {
    val blank = WhitespaceSet ++ Set(0x1c, 0x1d, 0x1e, 0x1f)
    noFindings(
      allScalars
        .filterNot(blank)
        .flatMap { cp =>
          val input = str(cp)
          val composed = nfc(input)
          canonicalIs(input, composed).toVector ++
            foldedIs(input, nfc(composed.toLowerCase(Locale.ROOT))).toVector
        }
        .toVector
    )
  }

  test("no UTF-16 code unit or scalar value alone makes any function throw") {
    val everyUnit = (0 to 0xffff).iterator.map(c => c.toChar.toString)
    val everySupplementary = (0x10000 to 0x10ffff).iterator.map(str)
    (everyUnit ++ everySupplementary).foreach { input =>
      TextNormalization.canonical(input)
      TextNormalization.folded(input)
      TextNormalization.lexicalDoi(input)
    }
    succeed
  }

  test("very long inputs are handled without an exception") {
    val spaces = " " * 1000000
    noFindings(
      Vector(
        canonicalIs("x" + spaces + "y", "x y"),
        foldedIs(spaces + "X" + spaces, "x"),
        doiLeft("a" * 1000000)
      ).flatten
    )
    assert(TextNormalization.canonical(spaces).isLeft)
  }

  // ---- errors ---------------------------------------------------------------------------------

  test("an error message does not echo the raw input") {
    val secret = "QxSecretFragmentZ7"
    val fails: Vector[(String, Result[?])] = Vector(
      "canonical surrogate" -> TextNormalization.canonical(secret + "\ud800"),
      "folded surrogate" -> TextNormalization.folded(secret + "\ud800"),
      "doi surrogate" -> TextNormalization.lexicalDoi("10.1/" + secret + "\ud800"),
      "doi space" -> TextNormalization.lexicalDoi("10.1/" + secret + " 10.2/" + secret),
      "doi control" -> TextNormalization.lexicalDoi("10.1/" + secret + "\u0000"),
      "doi length" -> TextNormalization.lexicalDoi(secret * 40)
    )
    val spoken = fails.flatMap { case (name, result) =>
      val errors = result.swap.toOption.getOrElse(fail(s"$name is not a Left"))
      val text = errors.map(e => e.path + " " + e.message).mkString(" | ")
      assert(errors.nonEmpty, name)
      Option.when(text.toLowerCase(Locale.ROOT).contains(secret.toLowerCase(Locale.ROOT)))(
        s"$name: $text"
      )
    }
    noFindings(spoken)
  }

  test("an error message does not echo blank, surrogate or empty-after-wrapper input") {
    val cases: Vector[(String, Result[?])] = Vector(
      "\u001c" -> TextNormalization.canonical("\u001c"),
      "\u2003\u001f" -> TextNormalization.folded("\u2003\u001f"),
      "\ud800" -> TextNormalization.canonical("\ud800"),
      "\ude00" -> TextNormalization.lexicalDoi("\ude00"),
      "https://doi.org/" -> TextNormalization.lexicalDoi("https://doi.org/"),
      "HTTP://DX.DOI.ORG/" -> TextNormalization.lexicalDoi("HTTP://DX.DOI.ORG/")
    )
    noFindings(cases.flatMap { case (raw, result) =>
      val errors = result.swap.toOption.getOrElse(fail(s"${hex(raw)} is not a Left"))
      Option.when(errors.exists(e => e.path.contains(raw) || e.message.contains(raw)))(hex(raw))
    })
  }

  // ---- lexicalDoi -----------------------------------------------------------------------------

  test("rule 4: each wrapper is removed and named") {
    val table = Vector(
      "https://doi.org/10.1/a" -> DoiWrapper.HttpsDoiOrg,
      "http://doi.org/10.1/a" -> DoiWrapper.HttpDoiOrg,
      "https://dx.doi.org/10.1/a" -> DoiWrapper.HttpsDxDoiOrg,
      "http://dx.doi.org/10.1/a" -> DoiWrapper.HttpDxDoiOrg,
      "doi:10.1/a" -> DoiWrapper.DoiScheme
    )
    assertResult(5)(table.size)
    noFindings(table.flatMap { case (input, wrapper) =>
      checkDoi(input, "10.1/a", Some(wrapper), shape = true)
    })
  }

  test("rule 4: wrappers match with ASCII letters in any case") {
    val table = Vector(
      "HTTPS://DOI.ORG/10.1/a" -> DoiWrapper.HttpsDoiOrg,
      "HtTpS://dOi.OrG/10.1/a" -> DoiWrapper.HttpsDoiOrg,
      "HTTP://DOI.ORG/10.1/a" -> DoiWrapper.HttpDoiOrg,
      "hTTp://Doi.orG/10.1/a" -> DoiWrapper.HttpDoiOrg,
      "HTTPS://DX.DOI.ORG/10.1/a" -> DoiWrapper.HttpsDxDoiOrg,
      "httpS://dX.doI.org/10.1/a" -> DoiWrapper.HttpsDxDoiOrg,
      "HTTP://DX.DOI.ORG/10.1/a" -> DoiWrapper.HttpDxDoiOrg,
      "Http://Dx.Doi.Org/10.1/a" -> DoiWrapper.HttpDxDoiOrg,
      "DOI:10.1/a" -> DoiWrapper.DoiScheme,
      "Doi:10.1/a" -> DoiWrapper.DoiScheme,
      "dOi:10.1/a" -> DoiWrapper.DoiScheme
    )
    noFindings(table.flatMap { case (input, wrapper) =>
      checkDoi(input, "10.1/a", Some(wrapper), shape = true)
    })
  }

  test("a bare value has no wrapper") {
    noFindings(
      Vector(
        checkDoi("10.1234/abc.def", "10.1234/abc.def", None, shape = true),
        checkDoi("10.1234/ABC.DEF", "10.1234/abc.def", None, shape = true)
      ).flatten
    )
  }

  test("rule 4: at most one wrapper is removed") {
    noFindings(
      Vector(
        checkDoi("doi:doi:10.1/a", "doi:10.1/a", Some(DoiWrapper.DoiScheme), shape = false),
        checkDoi(
          "https://doi.org/https://doi.org/10.1/a",
          "https://doi.org/10.1/a",
          Some(DoiWrapper.HttpsDoiOrg),
          shape = false
        ),
        checkDoi(
          "http://dx.doi.org/http://doi.org/10.1/a",
          "http://doi.org/10.1/a",
          Some(DoiWrapper.HttpDxDoiOrg),
          shape = false
        )
      ).flatten
    )
  }

  test("rule 4: doi: inside a URL stays, and a URL inside doi: stays") {
    noFindings(
      Vector(
        checkDoi(
          "https://doi.org/doi:10.1/a",
          "doi:10.1/a",
          Some(DoiWrapper.HttpsDoiOrg),
          shape = false
        ),
        checkDoi(
          "doi:https://doi.org/10.1/a",
          "https://doi.org/10.1/a",
          Some(DoiWrapper.DoiScheme),
          shape = false
        ),
        checkDoi("x:doi:10.1/a", "x:doi:10.1/a", None, shape = false)
      ).flatten
    )
  }

  test("rule 4: non-ASCII look-alike letters do not match a wrapper") {
    val table = Vector(
      "do\u0131:10.1/a" -> "do\u0131:10.1/a", // dotless i
      "DO\u0131:10.1/a" -> "do\u0131:10.1/a",
      "d\u043ei:10.1/a" -> "d\u043ei:10.1/a", // Cyrillic o
      "d\u03bfi:10.1/a" -> "d\u03bfi:10.1/a", // Greek omicron
      "do\u0456:10.1/a" -> "do\u0456:10.1/a", // Cyrillic i
      "DO\u0130:10.1/a" -> "doi\u0307:10.1/a", // capital dotted i
      "http\u017f://doi.org/10.1/a" -> "http\u017f://doi.org/10.1/a", // long s
      "HTTP\u017f://DOI.ORG/10.1/a" -> "http\u017f://doi.org/10.1/a",
      "https://do\u0131.org/10.1/a" -> "https://do\u0131.org/10.1/a",
      "\u04bbttps://doi.org/10.1/a" -> "\u04bbttps://doi.org/10.1/a", // Cyrillic shha
      "\uff24\uff2f\uff29:10.1/a" -> "\uff44\uff4f\uff49:10.1/a", // full-width letters
      "doi\uff1a10.1/a" -> "doi\uff1a10.1/a", // full-width colon
      "https\uff1a//doi.org/10.1/a" -> "https\uff1a//doi.org/10.1/a"
    )
    noFindings(table.flatMap { case (input, want) =>
      val mustNotHoldShape = want.startsWith("10.")
      assert(!mustNotHoldShape, labelled(want))
      checkDoi(input, want, None, shape = false)
    })
  }

  test("rule 4: only the exact wrappers count, from the start of the value") {
    val unchanged = Vector(
      "https://doi.org" -> "https://doi.org",
      "https://www.doi.org/10.1/a" -> "https://www.doi.org/10.1/a",
      "https://doi.org:443/10.1/a" -> "https://doi.org:443/10.1/a",
      "ftp://doi.org/10.1/a" -> "ftp://doi.org/10.1/a",
      "doi.org/10.1/a" -> "doi.org/10.1/a",
      "dx.doi.org/10.1/a" -> "dx.doi.org/10.1/a",
      "https://dx.doi.org.example/10.1/a" -> "https://dx.doi.org.example/10.1/a",
      "https://doi.org.example/10.1/a" -> "https://doi.org.example/10.1/a",
      "//doi.org/10.1/a" -> "//doi.org/10.1/a",
      "info:doi/10.1/a" -> "info:doi/10.1/a",
      "doi/10.1/a" -> "doi/10.1/a",
      "xdoi:10.1/a" -> "xdoi:10.1/a"
    )
    noFindings(unchanged.flatMap { case (input, want) =>
      checkDoi(input, want, None, shape = false)
    })
    noFindings(
      Vector(
        checkDoi("doi:/10.1/a", "/10.1/a", Some(DoiWrapper.DoiScheme), shape = false),
        checkDoi("doi::10.1/a", ":10.1/a", Some(DoiWrapper.DoiScheme), shape = false),
        checkDoi("https://doi.org//10.1/a", "/10.1/a", Some(DoiWrapper.HttpsDoiOrg), shape = false)
      ).flatten
    )
  }

  test("rule 6: an empty value after a wrapper is a Left") {
    val inputs = Vector(
      "https://doi.org/",
      "http://doi.org/",
      "https://dx.doi.org/",
      "http://dx.doi.org/",
      "doi:",
      "DOI:",
      "HTTPS://DOI.ORG/",
      " doi: ",
      "\u2003https://doi.org/\u3000"
    )
    noFindings(inputs.flatMap(doiLeft))
  }

  test("rule 2: original keeps the exact input, untrimmed and not composed") {
    noFindings(
      Vector(
        checkDoi(" doi:10.1/A ", "10.1/a", Some(DoiWrapper.DoiScheme), shape = true),
        checkDoi("\t10.1/e\u0301\n", "10.1/\u00e9", None, shape = true),
        checkDoi(
          "HTTPS://DOI.ORG/10.1/\u212a",
          "10.1/k",
          Some(DoiWrapper.HttpsDoiOrg),
          shape = true
        )
      ).flatten
    )
  }

  test("rule 2: every whitespace code point is trimmed at both ends, with original intact") {
    noFindings(Whitespace.flatMap { cp =>
      val ws = str(cp)
      Vector(
        checkDoi(ws + "10.1/a", "10.1/a", None, shape = true),
        checkDoi("10.1/a" + ws, "10.1/a", None, shape = true),
        checkDoi(ws + ws + "doi:10.1/a" + ws, "10.1/a", Some(DoiWrapper.DoiScheme), shape = true)
      ).flatten
    })
  }

  test("rule 2: a listed non-whitespace code point is not trimmed") {
    noFindings(
      Vector(0x200b, 0x200c, 0x200d, 0xfeff, 0xad).flatMap { cp =>
        val ch = str(cp)
        Vector(
          checkDoi(ch + "10.1/a", ch + "10.1/a", None, shape = false),
          checkDoi("10.1/a" + ch, "10.1/a" + ch, None, shape = true)
        ).flatten
      }
    )
    noFindings(Vector(0x1c, 0x1d, 0x1e, 0x1f).flatMap { cp =>
      Vector(doiLeft(str(cp) + "10.1/a"), doiLeft("10.1/a" + str(cp))).flatten
    })
  }

  test("rule 3: internal whitespace is a Left for every whitespace code point") {
    noFindings(Whitespace.flatMap(cp => doiLeft("10.1/a" + str(cp) + "b")))
  }

  test("rule 3: a control character is a Left, in the middle and at the ends") {
    val controls = (0x00 to 0x1f).toVector ++ (0x7f to 0x9f).toVector
    val notTrimmed = controls.filterNot(WhitespaceSet)
    noFindings(controls.flatMap(cp => doiLeft("10.1/a" + str(cp) + "b")))
    noFindings(notTrimmed.flatMap(cp => doiLeft("10.1/a" + str(cp))))
    noFindings(notTrimmed.flatMap(cp => doiLeft(str(cp) + "10.1/a")))
  }

  test("rule 3: empty and blank values are a Left") {
    noFindings(Vector("", " ", "\t\n", "\u3000", "\u0085", "\u2003\u2003").flatMap(doiLeft))
  }

  test("rule 3: the token limit is 512 UTF-16 code units, checked on the trimmed value") {
    val limit = Limits.MaxTokenLength
    assertResult(512)(limit)
    val atLimit = "10.1/" + "a" * (limit - 5)
    assertResult(512)(atLimit.length)
    noFindings(
      Vector(
        checkDoi(atLimit, atLimit, None, shape = true),
        doiLeft(atLimit + "a"),
        checkDoi("  " + atLimit + "\u3000", atLimit, None, shape = true),
        doiLeft("  " + atLimit + "a  ")
      ).flatten
    )
  }

  test("rule 3: the limit applies before the wrapper is removed") {
    val fits = "https://doi.org/" + "a" * (512 - 16)
    assertResult(512)(fits.length)
    noFindings(
      Vector(
        checkDoi(fits, "a" * 496, Some(DoiWrapper.HttpsDoiOrg), shape = false),
        doiLeft(fits + "a")
      ).flatten
    )
  }

  test("rule 3: the limit applies after NFC, whichever way NFC moves the length") {
    val shrinks = "10.1/" + "a" * 506 + "e\u0301" // 513 raw, 512 composed
    val grows = "10.1/" + "a" * 506 + "\u0958" // 512 raw, 513 composed
    assertResult(513)(shrinks.length)
    assertResult(512)(grows.length)
    noFindings(
      Vector(
        checkDoi(shrinks, "10.1/" + "a" * 506 + "\u00e9", None, shape = true),
        doiLeft(grows)
      ).flatten
    )
  }

  test("rule 3: the limit counts UTF-16 code units, not code points") {
    val pair = "\ud83d\ude00"
    val atLimit = pair * 256
    assertResult(512)(atLimit.length)
    noFindings(
      Vector(checkDoi(atLimit, atLimit, None, shape = false), doiLeft(atLimit + "a")).flatten
    )
  }

  test("rule 3: the limit does not apply to the lowercased result, which may grow") {
    val input = "\u0130" * 512
    noFindings(checkDoi(input, "i\u0307" * 512, None, shape = false))
  }

  test("rule 5: lowercasing is Locale.ROOT, and NFC follows it") {
    noFindings(
      Vector(
        checkDoi("10.1/ABC", "10.1/abc", None, shape = true),
        checkDoi("10.1/I", "10.1/i", None, shape = true),
        checkDoi("10.1/\u0130", "10.1/i\u0307", None, shape = true),
        checkDoi("10.1/\u0131", "10.1/\u0131", None, shape = true),
        checkDoi("10.1/\u0391\u03a3", "10.1/\u03b1\u03c2", None, shape = true),
        checkDoi("10.1/\u1e9e", "10.1/\u00df", None, shape = true),
        checkDoi("10.1/\u00df", "10.1/\u00df", None, shape = true),
        checkDoi("10.1/J\u030c", "10.1/\u01f0", None, shape = true),
        checkDoi("10.1/\ud801\udc00", "10.1/\ud801\udc28", None, shape = true)
      ).flatten
    )
  }

  test("rule 7: percent escapes are not decoded") {
    noFindings(
      Vector(
        checkDoi("10.1/a%2Fb", "10.1/a%2fb", None, shape = true),
        checkDoi("10.1/%41", "10.1/%41", None, shape = true),
        checkDoi("doi:10.1/a%20b", "10.1/a%20b", Some(DoiWrapper.DoiScheme), shape = true),
        checkDoi("10.1%2Fa", "10.1%2fa", None, shape = false),
        checkDoi("%31%30.1/a", "%31%30.1/a", None, shape = false),
        checkDoi(
          "https%3A%2F%2Fdoi.org%2F10.1",
          "https%3a%2f%2fdoi.org%2f10.1",
          None,
          shape = false
        )
      ).flatten
    )
  }

  test("rule 7: trailing punctuation, query and fragment stay") {
    noFindings(
      Vector(
        checkDoi("10.1/a.", "10.1/a.", None, shape = true),
        checkDoi("10.1/a,", "10.1/a,", None, shape = true),
        checkDoi("10.1/a;", "10.1/a;", None, shape = true),
        checkDoi("10.1/a)", "10.1/a)", None, shape = true),
        checkDoi("10.1/a?b=C", "10.1/a?b=c", None, shape = true),
        checkDoi("10.1/a#Frag", "10.1/a#frag", None, shape = true),
        checkDoi(
          "https://doi.org/10.1/a.?x=1#y",
          "10.1/a.?x=1#y",
          Some(DoiWrapper.HttpsDoiOrg),
          shape = true
        )
      ).flatten
    )
  }

  test("rule 8: hasDoiShape at its boundaries") {
    val table = Vector(
      "10./x" -> false,
      "10.1/" -> false,
      "10.1" -> false,
      "10." -> false,
      "10" -> false,
      "1" -> false,
      "10.//" -> false,
      "10.//x" -> false,
      "10.1//" -> true,
      "10.1/x" -> true,
      "10.a/b" -> true,
      "10.1/x/y" -> true,
      "10.1.2/x" -> true,
      "10.\ud83d\ude00/\ud83d\ude00" -> true,
      "10.\u0301/\u0301" -> true,
      "11.1/x" -> false,
      "1.1/x" -> false,
      "010.1/x" -> false,
      "x10.1/y" -> false,
      "10,1/x" -> false,
      "10-1/x" -> false,
      "\uff11\uff10.1/x" -> false,
      "10\uff0e1/x" -> false
    )
    noFindings(table.flatMap { case (input, shape) =>
      TextNormalization.lexicalDoi(input) match {
        case Right(doi) if doi.hasDoiShape == shape => None
        case other => Some(s"${labelled(input)}: want shape $shape, observed $other")
      }
    })
  }

  test("rule 8: the shape is judged on the normalized value") {
    noFindings(
      Vector(
        checkDoi("doi:10.1/x", "10.1/x", Some(DoiWrapper.DoiScheme), shape = true),
        checkDoi("doi:11.1/x", "11.1/x", Some(DoiWrapper.DoiScheme), shape = false),
        checkDoi("https://doi.org/10.1/", "10.1/", Some(DoiWrapper.HttpsDoiOrg), shape = false),
        checkDoi("  10.1/x  ", "10.1/x", None, shape = true)
      ).flatten
    )
  }

  test("rule 8: a landing-page URL is a Right with no wrapper and no shape") {
    noFindings(
      Vector(
        checkDoi(
          "https://example.org/article/10.1/x",
          "https://example.org/article/10.1/x",
          None,
          shape = false
        ),
        checkDoi(
          "HTTPS://Publisher.Example/DOI/10.1/X?src=Y",
          "https://publisher.example/doi/10.1/x?src=y",
          None,
          shape = false
        )
      ).flatten
    )
  }

  test("rule 9: two DOIs separated by whitespace are a Left") {
    val inputs = Vector(
      "10.1/a 10.2/b",
      "10.1/a\t10.2/b",
      "10.1/a\n10.2/b",
      "10.1/a\r\n10.2/b",
      "10.1/a\u00a010.2/b",
      "10.1/a\u200310.2/b",
      "10.1/a\u202810.2/b",
      "doi:10.1/a doi:10.2/b",
      "https://doi.org/10.1/a https://doi.org/10.2/b",
      "10.1/a, 10.2/b"
    )
    noFindings(inputs.flatMap(doiLeft))
  }

  test("rule 9: nothing splits a single token, so a comma-joined pair stays one value") {
    noFindings(checkDoi("10.1/a,10.2/b", "10.1/a,10.2/b", None, shape = true))
  }

  test("a decomposed wrapper letter is composed first, so it is no longer a wrapper") {
    noFindings(checkDoi("do\u0301i:10.1/a", "d\u00f3i:10.1/a", None, shape = false))
  }

  // ---- vectors from the separate Python implementation ----------------------------------------

  private val resource = "contracts/text-normalization-vectors.independent.json"
  private lazy val doc: ujson.Value = ujson.read(resourceText(resource))
  private def textVectors(key: String): Vector[ujson.Value] = doc(key).arr.toVector

  private def decode(units: String): String =
    if (units.isEmpty) "" else new String(units.split(" ").map(Integer.parseInt(_, 16).toChar))

  private def wrapperFromName(name: ujson.Value): Option[DoiWrapper] =
    if (name.isNull) None
    else Some(DoiWrapper.values.find(_.toString == name.str).getOrElse(fail(s"wrapper $name")))

  test("the vector file is present once, synthetic, of this version, and of the expected size") {
    assertResult(1, resourceLocations(resource))(resourceLocations(resource).size)
    assert(resourceLocations(resource).head.contains("/tests/contracts/"))
    assert(doc("synthetic").bool)
    assertResult("text-normalization-v1")(doc("version").str)
    assert(textVectors("canonical").size >= 450, textVectors("canonical").size)
    assert(textVectors("folded").size >= 450, textVectors("folded").size)
    assert(textVectors("lexicalDoi").size >= 350, textVectors("lexicalDoi").size)
    assertResult(Whitespace)(doc("whitespace").arr.toVector.map(v => Integer.parseInt(v.str, 16)))
    assertResult(ListedNonWhitespace)(
      doc("notWhitespace").arr.toVector.map(v => Integer.parseInt(v.str, 16))
    )
  }

  private def replayText(key: String, function: String => Result[String]): Unit =
    noFindings(textVectors(key).flatMap { v =>
      val input = decode(v("input").str)
      val want = if (v("expected").isNull) None else Some(decode(v("expected").str))
      differs(v("name").str, input, function(input), want)
    })

  test("canonical agrees with every independent vector") {
    replayText("canonical", TextNormalization.canonical)
  }

  test("folded agrees with every independent vector") {
    replayText("folded", TextNormalization.folded)
  }

  test("lexicalDoi agrees with every independent vector") {
    noFindings(textVectors("lexicalDoi").flatMap { v =>
      val input = decode(v("input").str)
      if (v("left").bool) doiLeft(input).map(v("name").str + ": " + _)
      else
        checkDoi(
          input,
          decode(v("normalized").str),
          wrapperFromName(v("wrapper")),
          v("hasDoiShape").bool
        ).map(v("name").str + ": " + _)
    })
  }

  test("the vector set exercises each kind of outcome") {
    val dois = textVectors("lexicalDoi")
    val rights = dois.filterNot(_("left").bool)
    assert(dois.count(_("left").bool) >= 50)
    assert(rights.count(_("hasDoiShape").bool) >= 20)
    assertResult(DoiWrapper.values.map(_.toString).toSet)(
      rights.flatMap(v => if (v("wrapper").isNull) None else Some(v("wrapper").str)).toSet
    )
    assert(textVectors("canonical").count(_("expected").isNull) >= 40)
  }
}

// Cases for the child JVMs and the expected values, all worked out by hand from the rules.
object TextNormalizationLocaleCases {

  final case class DoiCase(input: String, normalized: String, wrapper: String, shape: Boolean)

  val FoldCases: Vector[(String, String)] = Vector(
    "I" -> "i",
    "TITLE" -> "title",
    "\u0130" -> "i\u0307",
    "\u0131" -> "\u0131",
    "I\u0307" -> "i\u0307",
    "\u0391\u03a3" -> "\u03b1\u03c2",
    "\u03a3\u0391" -> "\u03c3\u03b1",
    "\u1e9e" -> "\u00df",
    "\u00df" -> "\u00df",
    "\u00cc" -> "\u00ec",
    "\u00cd" -> "\u00ed",
    "\u0128" -> "\u0129",
    "J\u0301" -> "j\u0301"
  )

  val DoiCases: Vector[DoiCase] = Vector(
    DoiCase("DOI:10.1/I", "10.1/i", "DoiScheme", shape = true),
    DoiCase("HTTPS://DOI.ORG/10.1/TITLE", "10.1/title", "HttpsDoiOrg", shape = true),
    DoiCase("HTTP://DX.DOI.ORG/10.1/\u0130", "10.1/i\u0307", "HttpDxDoiOrg", shape = true),
    DoiCase("HTTP://DOI.ORG/10.1/\u00cc", "10.1/\u00ec", "HttpDoiOrg", shape = true),
    DoiCase("DO\u0130:10.1/I", "doi\u0307:10.1/i", "none", shape = false)
  )

  def hex(s: String): String = s.toVector.map(c => f"${c.toInt}%04X").mkString(" ")

  private def wrapperLabel(wrapper: Option[DoiWrapper]): String = wrapper match {
    case None                           => "none"
    case Some(DoiWrapper.HttpsDoiOrg)   => "HttpsDoiOrg"
    case Some(DoiWrapper.HttpDoiOrg)    => "HttpDoiOrg"
    case Some(DoiWrapper.HttpsDxDoiOrg) => "HttpsDxDoiOrg"
    case Some(DoiWrapper.HttpDxDoiOrg)  => "HttpDxDoiOrg"
    case Some(DoiWrapper.DoiScheme)     => "DoiScheme"
  }

  private def doiLine(normalized: String, wrapper: String, shape: Boolean): String =
    s"${hex(normalized)}|$wrapper|$shape"

  val ExpectedLines: Vector[(String, String)] =
    FoldCases.zipWithIndex.map { case ((_, want), i) => s"fold-$i" -> hex(want) } ++
      DoiCases.zipWithIndex.map { case (c, i) =>
        s"doi-$i" -> doiLine(c.normalized, c.wrapper, c.shape)
      }

  def probeLines(
      folded: String => Either[Vector[ValidationError], String],
      lexicalDoi: String => Either[Vector[ValidationError], LexicalDoi]
  ): Vector[(String, String)] =
    FoldCases.zipWithIndex.map { case ((input, _), i) =>
      s"fold-$i" -> folded(input).fold(_ => "LEFT", hex)
    } ++ DoiCases.zipWithIndex.map { case (c, i) =>
      s"doi-$i" -> lexicalDoi(c.input).fold(
        _ => "LEFT",
        d => doiLine(d.normalized, wrapperLabel(d.wrapper), d.hasDoiShape)
      )
    }
}

// Runs in a child JVM started with a non-ROOT default locale. The two default-* lines deliberately
// use the default-locale overload, to prove what that JVM's default mapping is.
class TextNormalizationLocaleProbe

object TextNormalizationLocaleProbe {
  import TextNormalizationLocaleCases._

  def main(args: Array[String]): Unit = {
    val out = new PrintStream(System.out, true, "US-ASCII")
    out.println("locale\t" + Locale.getDefault.toLanguageTag)
    out.println("default-I\t" + hex("I".toLowerCase))
    out.println("default-I-grave\t" + hex("\u00cc".toLowerCase))
    probeLines(TextNormalization.folded, TextNormalization.lexicalDoi).foreach {
      case (key, value) =>
        out.println(key + "\t" + value)
    }
  }
}
