package scholarchain.blocking

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._

import SideBuilders._

/** `blocking-key-v1`, checked by hand against the frozen policy text: the edge table of section 9,
  * the worked examples of section 17, the shape-only domain of `rootKeyText` (section 10), the
  * order of outcomes (section 11), the Unicode 13.0 pin (section 2) and the vocabulary rule.
  * Candidate generation only; not identity, not a match.
  *
  * Shared test source for the `core` and `core212` variants.
  */
class BlockingPolicySpec extends AnyFunSuite {
  import Fixtures.ok

  private def keys(s: CandidateSide, f: BlockingFamily, level: Int): Vector[String] =
    ok(BlockingPolicy.keys(s, f, level))

  private val bounds = ok(BlockingKeyBounds.create(64, 4096, 100))

  // ---- section 2 and 9: classes, bt, tokens, names ------------------------------------------------

  test("apostrophes: U+0027, U+2019 and U+02BC are deleted before classification") {
    Vector("o'brien", cps(0x6f, 0x2019) + "brien", cps(0x6f, 0x02bc) + "brien").foreach { s =>
      assertResult(Vector("obrien"), s)(BlockingText.tokens(s))
    }
    // U+02BC is Lm, a letter, so only the deletion keeps it out of the token.
    assert(BlockingText.isLetter(0x02bc))
  }

  test("combining marks: precomposed and decomposed give the same token; Mc and Me are kept") {
    assertResult(Vector("muller"))(BlockingText.tokens("müller"))
    assertResult(Vector("muller"))(BlockingText.tokens(cps(0x6d, 0x75, 0x0308) + "ller"))
    assertResult(Vector("ł", "ø", "ß", "ı"))(BlockingText.tokens("ł ø ß ı"))
    // U+093E is Mc: not deleted, and a separator.
    assertResult(Vector(cps(0x0930), cps(0x092e)))(BlockingText.tokens(cps(0x0930, 0x093e, 0x092e)))
    assertResult(cps(0x0930, 0x093e, 0x092e))(BlockingText.bt(cps(0x0930, 0x093e, 0x092e)))
  }

  test("numbers: superscripts and Roman numerals separate; U+0660 is a digit") {
    assertResult(Vector("x"))(BlockingText.tokens("x" + cps(0x00b2)))
    assertResult(Vector.empty[String])(BlockingText.tokens(cps(0x2163, 0x20, 0x2173)))
    assert(BlockingText.isDigit(0x0660))
    val arabic = cps(0x0660, 0x0660, 0x0660, 0x0661)
    assertResult(Vector.empty[String])(BlockingText.nameTokens(arabic))
    assertResult(Vector("a" + cps(0x0660)))(BlockingText.nameTokens("a" + cps(0x0660)))
    assertResult(Vector(arabic))(BlockingText.title(arabic).tokens)
  }

  test("names: the edge rows of section 9") {
    def parts(n: String) = BlockingText.name(n)
    val ww = parts("wei wang 0001")
    assertResult((Some("wang"), Some("wei"), Some("w")))((ww.family, ww.g1, ww.i1))
    val cjk = parts("王伟")
    assertResult((Some("王伟"), None))((cjk.family, cjk.g1))
    val spaced = parts("李 小龙")
    assertResult((Some("小龙"), Some("李")))((spaced.family, spaced.g1))
    val cyr = parts("иван петров")
    assertResult((Some("петров"), Some("иван"), Some("и")))((cyr.family, cyr.g1, cyr.i1))
    assertResult(Vector("a", "b", "c", "d"))(BlockingText.tokens("a|b_c" + cps(0) + "d"))
    val js = parts("j. smith")
    assertResult((Some("smith"), Some("j"), Some("j")))((js.family, js.g1, js.i1))
    val comma = parts("smith,")
    assertResult((Some("smith"), None))((comma.family, comma.g1))
    val noFamily = parts(", john")
    assertResult((None, Some("john")))((noFamily.family, noFamily.g1))
    assertResult(None)(parts("0001").family)
    assertResult(None)(parts(cps(0x2173)).family)
    val two = parts("smith, john, jr")
    assertResult((Some("jr"), Some("smith")))((two.family, two.g1))
    val sup = parts(cps(0x20000) + "xyz smith")
    assertResult(Some(cps(0x20000)))(sup.i1)
    assertResult(2)(sup.i1.get.length)
  }

  test("titles: stopwords, significant tokens, T, S and s1") {
    val t = BlockingText.title("the art of computer programming")
    assertResult(Some("the art of computer programming"))(t.t)
    assertResult(Some("art computer programming"))(t.s)
    assertResult(Some("art"))(t.s1)
    val stop = BlockingText.title("of the and")
    assertResult((Some("of the and"), None, None))((stop.t, stop.s, stop.s1))
    assertResult((None, None))((BlockingText.title("???").t, BlockingText.title("???").s))
    assertResult(Vector("graph", "databases"))(BlockingText.title("graph databases.").tokens)
    assertResult(17)(BlockingText.Stopwords.size)
  }

  // ---- section 2: Unicode 13.0 pin ----------------------------------------------------------------

  test("Unicode 13.0 pin: U+31350 is unassigned on the JDK, so li + U+31350 gives R1|li|_") {
    assertResult(Character.UNASSIGNED.toInt)(Character.getType(0x31350))
    assertResult("Cn")(BlockingText.categoryCode(0x31350))
    val name = "li " + cps(0x31350)
    val src = dblp("conf/synthetic/Pin2024")
    val m = mention(src, "pin", Some(2024), Vector(name), 0)
    assertResult(Vector("R1|li|_"))(keys(m, BlockingFamily.R1, 0))
    assertResult(Vector("li"))(BlockingText.tokens(name))
  }

  // ---- section 17: the worked examples ------------------------------------------------------------

  private val ada = "0000-0002-1825-0097"
  private val src17 = dblp("conf/synthetic/Taocp1968")
  private val names17 = Vector("o'brien, mary-kate", "wei wang 0001", "j. smith")
  private val doi17 = ident(IdentifierNamespace.Doi, "10.1000/x|y")
  private val w17 =
    work(src17, "the art of computer programming", Some(1968), names17, Vector(doi17))
  private val m17 = mention(
    src17,
    "the art of computer programming",
    Some(1968),
    names17,
    0,
    Vector(doi17, ident(IdentifierNamespace.Orcid, ada))
  )

  test("section 17: every key of the mention m and the work w") {
    assertResult(Vector("R1|obrien|m"))(keys(m17, BlockingFamily.R1, 0))
    assertResult(Vector("R1F|obrien|mary"))(keys(m17, BlockingFamily.R1, 1))
    assertResult(Vector("R1C|obrien|mary|smith", "R1C|obrien|mary|wang"))(
      keys(m17, BlockingFamily.R1, 2)
    )
    assertResult(Vector("RX|orcid|" + ada))(keys(m17, BlockingFamily.RX, 0))
    assertResult(Vector("RW|doi|obrien|m|10.1000/x|y"))(keys(m17, BlockingFamily.RW, 0))
    val t = "the art of computer programming"
    assertResult(Vector("W1|" + t))(keys(w17, BlockingFamily.W1, 0))
    assertResult(Vector("W1Y|" + t + "|1968"))(keys(w17, BlockingFamily.W1, 1))
    assertResult(Vector("W1YA|" + t + "|1968|obrien"))(keys(w17, BlockingFamily.W1, 2))
    assertResult(Vector("W2|art computer programming"))(keys(w17, BlockingFamily.W2, 0))
    assertResult(Vector("W2A|art computer programming|obrien"))(keys(w17, BlockingFamily.W2, 1))
    assertResult(Vector("W2AY|art computer programming|obrien|1968"))(
      keys(w17, BlockingFamily.W2, 2)
    )
    assertResult(Vector("W3|obrien|1968"))(keys(w17, BlockingFamily.W3, 0))
    assertResult(Vector("W3T|obrien|1968|art"))(keys(w17, BlockingFamily.W3, 1))
    assertResult(Vector("WX|doi|10.1000/x|y"))(keys(w17, BlockingFamily.WX, 0))
    assertResult(11)(Utf8.encode("R1|obrien|m").length)
    assertResult(34)(Utf8.encode("W1|" + t).length)
  }

  test("section 17: the outcome examples") {
    val ctx1 = ok(BlockingKeyBounds.create(64, 4096, 1))
    assertResult(Right(KeyResult.NoBlock(NoBlockOutcome.ContextKeyOverflow, 2L)))(
      BlockingPolicy.evaluate(m17, BlockingFamily.R1, 2, ctx1)
    )
    val bytes20 = ok(BlockingKeyBounds.create(64, 20, 100))
    assertResult(Right(KeyResult.NoBlock(NoBlockOutcome.KeyTooLong, 1L)))(
      BlockingPolicy.evaluate(w17, BlockingFamily.W1, 0, bytes20)
    )
    val bytes34 = ok(BlockingKeyBounds.create(64, 34, 100))
    assertResult(Right(KeyResult.Keys(Vector("W1|the art of computer programming"))))(
      BlockingPolicy.evaluate(w17, BlockingFamily.W1, 0, bytes34)
    )
  }

  test("section 17: rootKeyText values, shape-only values and no-value cases") {
    def root(f: BlockingFamily, level: Int, k: String) = BlockingPolicy.rootKeyText(f, level, k)
    assertResult(Right("R1|obrien|m"))(root(BlockingFamily.R1, 2, "R1C|obrien|mary|smith"))
    assertResult(Right("R1|smith|_"))(root(BlockingFamily.R1, 1, "R1F|smith|_"))
    assertResult(Right("W2|art computer programming"))(
      root(BlockingFamily.W2, 2, "W2AY|art computer programming|obrien|1968")
    )
    assertResult(Right("W3|obrien|1968"))(root(BlockingFamily.W3, 1, "W3T|obrien|1968|art"))
    assertResult(Right("RW|doi|obrien|m|10.1000/x|y"))(
      root(BlockingFamily.RW, 0, "RW|doi|obrien|m|10.1000/x|y")
    )
    assertResult(Right("R1|0001|_"))(root(BlockingFamily.R1, 1, "R1F|0001|_"))
    assertResult(Right("W3|smith|2019"))(root(BlockingFamily.W3, 1, "W3T|smith|2019|the"))
    assertResult(Right("W1|müller"))(root(BlockingFamily.W1, 1, "W1Y|müller|2019"))
    assert(root(BlockingFamily.W1, 1, "W1Y|mu" + cps(0x0308) + "ller|2019").isLeft)
    assertResult(Right("W1|x"))(root(BlockingFamily.W1, 1, "W1Y|x|0999"))
    assertResult(Right("RX|orcid|abc"))(root(BlockingFamily.RX, 0, "RX|orcid|abc"))
    Vector(
      (BlockingFamily.W2, 1, "W2A|a b c d|smith"),
      (BlockingFamily.R1, 1, "R1|obrien|m"),
      (BlockingFamily.W3, 2, "W3T|obrien|1968|art"),
      (BlockingFamily.R1, 0, "R1|obrien|mo"),
      (BlockingFamily.R1, 1, "R1F|obrien|mary|x"),
      (BlockingFamily.W1, 0, "W1|the  art"),
      (BlockingFamily.W1, 1, "W1Y|the art|_|_"),
      (BlockingFamily.RX, 0, "RX|orcid|"),
      (BlockingFamily.RW, 0, "RW|orcid|obrien|m|v"),
      (BlockingFamily.R1, 1, "R1F|_|mary"),
      (BlockingFamily.R1, 1, "R1F|a|b||"),
      (BlockingFamily.W1, 0, "W1|x|")
    ).foreach { case (f, level, k) => assert(root(f, level, k).isLeft, k) }
    assert(root(null, 0, "R1|a|b").isLeft)
    assert(root(BlockingFamily.R1, 0, null).isLeft)
  }

  test("split keeps every empty component: R1F|a|b|| has 5 components, not 3") {
    val e = BlockingPolicy.components(BlockingFamily.R1, 1, "R1F|a|b||")
    assert(e.isLeft)
    assert(e.left.toOption.get.exists(_.message.contains("3 components")))
    assertResult(Right(Vector("RW", "doi", "f", "_", "a|b|")))(
      BlockingPolicy.components(BlockingFamily.RW, 0, "RW|doi|f|_|a|b|")
    )
  }

  // ---- sections 8 and 11: ladders, emptiness and the order of outcomes -----------------------------

  test("families, kinds, last levels and level tags") {
    assertResult(Vector("R1", "RX", "RW", "W1", "W2", "W3", "WX"))(
      BlockingFamily.values.map(_.wire)
    )
    assertResult(Vector(2, 0, 0, 2, 2, 1, 0))(BlockingFamily.values.map(BlockingPolicy.lastLevel))
    assertResult(Vector("R1", "RX", "RW"))(
      BlockingFamily.forKind(SourceSubjectKind.Mention).map(_.wire)
    )
    assertResult(Vector("W1", "W2", "W3", "WX"))(
      BlockingFamily.forKind(SourceSubjectKind.Work).map(_.wire)
    )
    val tags = BlockingFamily.values.flatMap(f =>
      BlockingPolicy.levels(f).flatMap(l => BlockingFamily.tag(f, l))
    )
    assertResult(
      Vector(
        "R1",
        "R1F",
        "R1C",
        "RX",
        "RW",
        "W1",
        "W1Y",
        "W1YA",
        "W2",
        "W2A",
        "W2AY",
        "W3",
        "W3T",
        "WX"
      )
    )(tags)
    assertResult(Vector("RX", "RW", "WX"))(
      BlockingFamily.values.filter(BlockingFamily.citesExactGroup).map(_.wire)
    )
    assertResult(Some((IdentifierNamespace.Doi, "10.1000/x|y")))(
      BlockingPolicy.citedKey(BlockingFamily.RW, 0, "RW|doi|obrien|m|10.1000/x|y")
    )
    assertResult(None)(BlockingPolicy.citedKey(BlockingFamily.W1, 0, "W1|x"))
  }

  test("keys refuses a family of the other kind and a level outside the ladder") {
    assert(BlockingPolicy.keys(w17, BlockingFamily.R1, 0).isLeft)
    assert(BlockingPolicy.keys(m17, BlockingFamily.W1, 0).isLeft)
    assert(BlockingPolicy.keys(m17, BlockingFamily.RX, 1).isLeft)
    assert(BlockingPolicy.keys(w17, BlockingFamily.W3, 2).isLeft)
    assert(BlockingPolicy.keys(null, BlockingFamily.W3, 0).isLeft)
  }

  test("missing pieces: _ only where the level is otherwise defined, NO_KEY and NO_FALLBACK_KEY") {
    val src = openAlex("W9000000101")
    val noYear = work(src, "graph databases.", None, Vector())
    assertResult(Vector("W1Y|graph databases|_"))(keys(noYear, BlockingFamily.W1, 1))
    assertResult(Vector("W1YA|graph databases|_|_"))(keys(noYear, BlockingFamily.W1, 2))
    assertResult(Vector("W2AY|graph databases|_|_"))(keys(noYear, BlockingFamily.W2, 2))
    assertResult(Right(KeyResult.NoBlock(NoBlockOutcome.NoKey, 0L)))(
      BlockingPolicy.evaluate(noYear, BlockingFamily.W3, 0, bounds)
    )
    val stop = work(src, "of the and", Some(2001), Vector("anna schmidt"))
    assertResult(Vector("W1|of the and"))(keys(stop, BlockingFamily.W1, 0))
    assertResult(Right(KeyResult.NoBlock(NoBlockOutcome.NoKey, 0L)))(
      BlockingPolicy.evaluate(stop, BlockingFamily.W2, 0, bounds)
    )
    assertResult(Right(KeyResult.NoBlock(NoBlockOutcome.NoFallbackKey, 0L)))(
      BlockingPolicy.evaluate(stop, BlockingFamily.W3, 1, bounds)
    )
    val single =
      mention(dblp("conf/synthetic/Solo2020"), "solo", Some(2020), Vector("ada example"), 0)
    assertResult(Right(KeyResult.NoBlock(NoBlockOutcome.NoFallbackKey, 0L)))(
      BlockingPolicy.evaluate(single, BlockingFamily.R1, 2, bounds)
    )
    assertResult(Right(KeyResult.NoBlock(NoBlockOutcome.NoKey, 0L)))(
      BlockingPolicy.evaluate(single, BlockingFamily.RX, 0, bounds)
    )
    val noFamily = mention(
      dblp("conf/synthetic/Nameless2020"),
      "x",
      Some(2020),
      Vector(", john", "bo li"),
      0,
      Vector(ident(IdentifierNamespace.Doi, "10.1/abc"))
    )
    assertResult(Right(KeyResult.NoBlock(NoBlockOutcome.NoKey, 0L)))(
      BlockingPolicy.evaluate(noFamily, BlockingFamily.R1, 0, bounds)
    )
    assertResult(Right(KeyResult.NoBlock(NoBlockOutcome.NoKey, 0L)))(
      BlockingPolicy.evaluate(noFamily, BlockingFamily.RW, 0, bounds)
    )
  }

  test(
    "a coauthor family equal to the mention's own family is included; no-family authors add nothing"
  ) {
    val m = mention(
      dblp("conf/synthetic/Twins2020"),
      "x",
      Some(2020),
      Vector("ann lee", "bob lee", "0001", "cy wu"),
      0
    )
    assertResult(Vector("R1C|lee|ann|lee", "R1C|lee|ann|wu"))(keys(m, BlockingFamily.R1, 2))
  }

  test("outcome order: count bound before length; R1C ignores maxKeysPerSubject; equal is kept") {
    val tight = ok(BlockingKeyBounds.create(1, 1, 1))
    assertResult(Right(KeyResult.NoBlock(NoBlockOutcome.ContextKeyOverflow, 2L)))(
      BlockingPolicy.evaluate(m17, BlockingFamily.R1, 2, tight)
    )
    val atCap = ok(BlockingKeyBounds.create(1, 4096, 2))
    assertResult(Right(KeyResult.Keys(keys(m17, BlockingFamily.R1, 2))))(
      BlockingPolicy.evaluate(m17, BlockingFamily.R1, 2, atCap)
    )
    val twoDois = work(
      openAlex("W9000000102"),
      "x",
      Some(2020),
      Vector(),
      Vector(ident(IdentifierNamespace.Doi, "10.1/a"), ident(IdentifierNamespace.Doi, "10.1/b"))
    )
    assertResult(Right(KeyResult.NoBlock(NoBlockOutcome.TooManyKeys, 2L)))(
      BlockingPolicy.evaluate(twoDois, BlockingFamily.WX, 0, ok(BlockingKeyBounds.create(1, 1, 1)))
    )
    assertResult(Right(KeyResult.NoBlock(NoBlockOutcome.KeyTooLong, 2L)))(
      BlockingPolicy.evaluate(twoDois, BlockingFamily.WX, 0, ok(BlockingKeyBounds.create(2, 12, 1)))
    )
    assertResult(Right(KeyResult.Keys(Vector("WX|doi|10.1/a", "WX|doi|10.1/b"))))(
      BlockingPolicy.evaluate(twoDois, BlockingFamily.WX, 0, ok(BlockingKeyBounds.create(2, 13, 1)))
    )
  }

  test("a family above 128 code points has no special key rule") {
    val longName = "q " + ("a" * 129)
    val m = mention(dblp("conf/synthetic/Long2020"), "x", Some(2020), Vector(longName), 0)
    assertResult(Vector("R1|" + ("a" * 129) + "|q"))(keys(m, BlockingFamily.R1, 0))
  }

  test("the three bounds are explicit, at least 1, and have no default") {
    assert(BlockingKeyBounds.create(0, 1, 1).isLeft)
    assert(BlockingKeyBounds.create(1, 0, 1).isLeft)
    assert(BlockingKeyBounds.create(1, 1, 0).isLeft)
    assertResult(3)(BlockingKeyBounds.create(0, 0, 0).left.toOption.get.size)
    assert(BlockingPolicy.evaluate(m17, BlockingFamily.R1, 0, null).isLeft)
  }

  test("keys are pure: the same side gives the same keys every time") {
    BlockingFamily.forKind(SourceSubjectKind.Mention).foreach { f =>
      BlockingPolicy.levels(f).foreach(l => assertResult(keys(m17, f, l))(keys(m17, f, l)))
    }
  }

  // ---- the vocabulary rule ------------------------------------------------------------------------

  test("no family, tag, feature, kind, status, outcome, disposition or label uses a banned word") {
    val banned = Vector(
      "score",
      "confidence",
      "probability",
      "decision",
      "accept",
      "reject",
      "threshold",
      "same",
      "identity",
      "resolved",
      "link"
    )
    val names: Vector[String] =
      BlockingFamily.values.map(_.wire) ++
        BlockingFamily.values.flatMap(f =>
          BlockingPolicy.levels(f).flatMap(l => BlockingFamily.tag(f, l))
        ) ++
        CandidateFeatures.mentionCatalog.map(_.name) ++ CandidateFeatures.workCatalog.map(_.name) ++
        FeatureKind.values.map(_.wire) ++ FeatureStatus.values.map(_.wire) ++
        NoBlockOutcome.values.map(_.wire) ++ BlockDisposition.values.map(_.wire) ++
        Vector(BlockingPolicy.Version, CandidateFeatures.Version)
    assertResult(7 + 14 + 22 + 18 + 3 + 5 + 5 + 4 + 2)(names.size)
    names.foreach { n =>
      banned.foreach(b =>
        assert(!n.toLowerCase(java.util.Locale.ROOT).contains(b), n + " contains " + b)
      )
    }
  }
}
