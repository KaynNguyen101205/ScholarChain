package scholarchain.blocking

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._
import scholarchain.domain.WireValue._

/** Core against the second derivation: the vectors written by the retained independent generator
  * `modules/core/tools/gen_candidate_goldens.py` from the frozen policy documents. The generator
  * ran on Python `unicodedata` tables, so every code point it classified is first checked against
  * the JDK (Unicode 13.0): any difference fails, and nothing is filtered.
  *
  * Shared test source for the `core` and `core212` variants.
  */
class BlockingVectorsSpec extends AnyFunSuite {

  private val root: WObject =
    Fixtures
      .parse(Fixtures.resource("domain/candidate-blocking-vectors.synthetic.json"))
      .asInstanceOf[WObject]

  private def f(v: WireValue, k: String): WireValue = Fixtures.field(v.asInstanceOf[WObject], k)
  private def str(v: WireValue): String = v.asInstanceOf[WString].value
  private def optStr(v: WireValue): Option[String] =
    v match {
      case WNull => None
      case other => Some(str(other))
    }
  private def int(v: WireValue): Int = v.asInstanceOf[WNumber].text.toInt
  private def items(v: WireValue): Vector[WireValue] = v.asInstanceOf[WArray].items
  private def strs(v: WireValue): Vector[String] = items(v).map(str)
  private def family(v: WireValue): BlockingFamily = BlockingFamily.fromWire(str(v)).get

  private val sides: Map[String, CandidateSide] =
    f(root, "sides")
      .asInstanceOf[WObject]
      .fields
      .map { case (k, v) =>
        k -> Fixtures.ok(CandidateSide.decode(v))
      }
      .toMap

  private def section(name: String): Vector[WireValue] = items(f(root, name))

  private def hex(cp: Int): String = "U+%04X".format(cp)

  test("versions: core runs on JDK 17, which implements Unicode 13.0; the generator is recorded") {
    val javaVersion = System.getProperty("java.version")
    val spec = System.getProperty("java.specification.version")
    val g = f(root, "generator")
    info(
      "core JDK java.version=" + javaVersion + " java.specification.version=" + spec +
        " unicode=" + BlockingText.UnicodeVersion
    )
    info(
      "generator python=" + str(f(g, "python")) + " unicodedata=" + str(f(g, "unicodedata"))
    )
    assertResult("17")(spec)
    assertResult("13.0")(BlockingText.UnicodeVersion)
    // Unicode 13.0 exactly: U+08C7 and U+1FAD6 were added in 13.0, U+0870 and U+1FAD7 in 14.0.
    assertResult(Character.OTHER_LETTER.toInt)(Character.getType(0x08c7))
    assertResult(Character.OTHER_SYMBOL.toInt)(Character.getType(0x1fad6))
    assertResult(Character.UNASSIGNED.toInt)(Character.getType(0x0870))
    assertResult(Character.UNASSIGNED.toInt)(Character.getType(0x1fad7))
    assertResult(Vector("unicode" -> "13.0", "candidate-side" -> "candidate-side-v1"))(
      BlockingPolicy.binding
    )
  }

  test(
    "every code point the generator classified has the JDK's category and NFD; any difference fails"
  ) {
    val table = section("unicode")
    assert(table.nonEmpty)
    val differences = table.flatMap { e =>
      val cp = int(f(e, "codePoint"))
      val category = str(f(e, "category"))
      val nfd = items(f(e, "nfd")).map(int)
      val jdkCategory = BlockingText.categoryCode(cp)
      val jdkNfd = BlockingText.canonicalDecomposition(cp)
      (if (jdkCategory != category)
         Vector(hex(cp) + " category: generator " + category + ", JDK " + jdkCategory)
       else Vector()) ++
        (if (jdkNfd != nfd)
           Vector(hex(cp) + " NFD: generator " + nfd.map(hex) + ", JDK " + jdkNfd.map(hex))
         else Vector())
    }
    assertResult(Vector.empty[String])(differences)
    info("unicode code points compared: " + table.size)
  }

  test("the recorded set holds every code point the JDK derives from every classified input") {
    val recorded = section("unicode").map(e => int(f(e, "codePoint"))).toSet
    def derived(s: String): Set[Int] =
      (BlockingText.codePoints(s) ++ BlockingText.codePoints(BlockingText.nfd(s)) ++
        BlockingText.codePoints(BlockingText.nfc(s)) ++
        BlockingText.codePoints(BlockingText.bt(s))).toSet
    val inputs: Vector[String] =
      section("text").map(t => str(f(t, "input"))) ++
        sides.values.toVector.flatMap(s =>
          s.normalizedName.toVector ++ s.authorNames :+ s.normalizedTitle
        )
    val needed = inputs.flatMap(derived).toSet ++
      section("roots").flatMap(r => BlockingText.codePoints(str(f(r, "keyText")))).toSet
    val missing = (needed -- recorded).toVector.sorted.map(hex)
    assertResult(Vector.empty[String])(missing)
  }

  test("text vectors: bt, tokens, the name values and the title values") {
    val text = section("text")
    assert(text.size >= 40)
    text.foreach { t =>
      val input = str(f(t, "input"))
      assertResult(str(f(t, "bt")), input)(BlockingText.bt(input))
      assertResult(strs(f(t, "tokens")), input)(BlockingText.tokens(input))
      val n = f(t, "name")
      val np = BlockingText.name(input)
      assertResult(optStr(f(n, "family")), input)(np.family)
      assertResult(strs(f(n, "given")), input)(np.givenTokens)
      assertResult(optStr(f(n, "g1")), input)(np.g1)
      assertResult(optStr(f(n, "i1")), input)(np.i1)
      assertResult(strs(f(n, "tokens")), input)(np.tokens)
      val ti = f(t, "title")
      val tp = BlockingText.title(input)
      assertResult(strs(f(ti, "tokens")), input)(tp.tokens)
      assertResult(strs(f(ti, "significant")), input)(tp.significant)
      assertResult(optStr(f(ti, "T")), input)(tp.t)
      assertResult(optStr(f(ti, "S")), input)(tp.s)
      assertResult(optStr(f(ti, "s1")), input)(tp.s1)
    }
  }

  test("key vectors: K(subject, family, level) for every side, family and level") {
    val keys = section("keys")
    assertResult(
      sides.values.map(s => BlockingFamily.forKind(s.subjectKind).map(_.lastLevel + 1).sum).sum
    )(
      keys.size
    )
    keys.foreach { k =>
      val side = sides(str(f(k, "side")))
      val fam = family(f(k, "family"))
      val level = int(f(k, "level"))
      assertResult(Right(strs(f(k, "keys"))), str(f(k, "side")) + " " + fam.wire + " " + level)(
        BlockingPolicy.keys(side, fam, level)
      )
    }
  }

  test("outcome vectors: the order of section 11 under four sets of bounds") {
    val outcomes = section("outcomes")
    val seen = scala.collection.mutable.Set.empty[String]
    outcomes.foreach { o =>
      val side = sides(str(f(o, "side")))
      val fam = family(f(o, "family"))
      val level = int(f(o, "level"))
      val bounds = Fixtures.ok(
        BlockingKeyBounds.create(
          int(f(o, "maxKeysPerSubject")),
          int(f(o, "maxKeyBytes")),
          int(f(o, "maxContextKeysPerMention"))
        )
      )
      val r = f(o, "result").asInstanceOf[WObject]
      val expected: KeyResult =
        if (r.fields.exists(_._1 == "keys")) KeyResult.Keys(strs(f(r, "keys")))
        else
          KeyResult.NoBlock(
            NoBlockOutcome.fromWire(str(f(r, "outcome"))).get,
            int(f(r, "keyCount")).toLong
          )
      seen += (expected match {
        case KeyResult.Keys(_)       => "KEYS"
        case KeyResult.NoBlock(n, _) => n.wire
      })
      assertResult(Right(expected), o.toString)(BlockingPolicy.evaluate(side, fam, level, bounds))
    }
    assertResult(Set("KEYS") ++ NoBlockOutcome.values.map(_.wire))(seen.toSet)
  }

  test("root vectors: rootKeyText has a value exactly where the generator found one") {
    val roots = section("roots")
    assert(roots.size > 100)
    roots.foreach { r =>
      val fam = family(f(r, "family"))
      val level = int(f(r, "level"))
      val keyText = str(f(r, "keyText"))
      optStr(f(r, "root")) match {
        case Some(root) =>
          assertResult(Right(root), fam.wire + " " + level + " " + keyText)(
            BlockingPolicy.rootKeyText(fam, level, keyText)
          )
        case None =>
          assert(BlockingPolicy.rootKeyText(fam, level, keyText).isLeft, keyText)
      }
    }
  }

  test("feature vectors: every catalog entry, exactGroupIds and exactConflictIds") {
    val pairs = section("features")
    assert(pairs.size >= 20)
    pairs.foreach { p =>
      val left = sides(str(f(p, "left")))
      val right = sides(str(f(p, "right")))
      val label = str(f(p, "left")) + "/" + str(f(p, "right"))
      val expected = items(f(p, "features")).map(x => Fixtures.ok(CandidateFeature.decode(x)))
      assertResult(Right(expected), label)(CandidateFeatures.compute(left, right))
      assertResult(Right(strs(f(p, "exactGroupIds"))), label)(
        CandidateFeatures.exactGroupIds(left, right).map(_.map(_.value))
      )
      assertResult(strs(f(p, "exactConflictIds")), label)(
        CandidateFeatures.exactConflictIds(left, right).map(_.value)
      )
    }
  }

  test("Levenshtein vectors over code points") {
    section("levenshtein").foreach { v =>
      val a = str(f(v, "a"))
      val b = str(f(v, "b"))
      assertResult(int(f(v, "distance")), a + "/" + b)(BlockingText.levenshtein(a, b))
    }
  }

  test("every side in the vectors is a valid candidate-side-v1 that writes back byte for byte") {
    assert(sides.size >= 40)
    f(root, "sides").asInstanceOf[WObject].fields.foreach { case (k, v) =>
      assertResult(WireJson.render(v), k)(CandidateSide.write(sides(k)))
    }
  }
}
