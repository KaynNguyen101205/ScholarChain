package scholarchain.blocking

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._

import SideBuilders._
import SideBuildersV2._

/** `blocking-key-v2` (ACCEPTED by human order phase-5a/68, SHA-256 a742dfcb...428a, work order
  * 5A-DOM-1), checked by hand against the policy text: label-scoped families (sections 3, 7, 8),
  * the venue token pipeline and stoplist (5.3), the WV ladder (5.4) and its worked examples (14.1),
  * the RA key (6.2, 14.2), outcomes (8), `rootKeyText` (9, 14.3), the binding (10, 16 D3), v1
  * key-text byte-equality (3) and the vocabulary rule over the full v2 catalog. Candidate
  * generation only; not identity, not a match: a shared key is never evidence of identity and a
  * missing one is never evidence against it.
  *
  * Shared test source for the `core` and `core212` variants.
  */
class BlockingPolicyV2Spec extends AnyFunSuite {
  import Fixtures.ok

  private def keys(s: CandidateSide, f: BlockingFamily, level: Int): Vector[String] =
    ok(BlockingPolicy.keys(s, f, level))

  private def evaluate(s: CandidateSide, f: BlockingFamily, level: Int, b: BlockingKeyBounds) =
    ok(BlockingPolicy.evaluate(s, f, level, b))

  private val bounds = ok(BlockingKeyBounds.create(64, 4096, 100))

  private val d = dblp("journals/synthetic/V1")
  private val o = openAlex("W9100000001")
  private val o2 = openAlex("W9100000002")
  private val title = "a fast aligner for short reads"
  private val smith = Vector("smith, jane")

  private def wv(venue: String, year: Option[Int] = Some(2020), src: SourceRef = d) =
    work2(src, title, year, smith, Some(venue))

  private def ladder(s: CandidateSide): Vector[Vector[String]] =
    Vector(0, 1, 2).map(l => keys(s, BlockingFamily.WV, l))

  // ---- D1: label-scoped families; decoding is not iteration ---------------------------------------

  test("families: the v1 list and forKind are the seven v1 families; v2 has nine, label-scoped") {
    assertResult(Vector("R1", "RX", "RW", "W1", "W2", "W3", "WX"))(
      BlockingFamily.values.map(_.wire)
    )
    assertResult(BlockingFamily.values)(BlockingFamily.v1)
    assertResult(Vector("R1", "RX", "RW"))(
      BlockingFamily.forKind(SourceSubjectKind.Mention).map(_.wire)
    )
    assertResult(Vector("W1", "W2", "W3", "WX"))(
      BlockingFamily.forKind(SourceSubjectKind.Work).map(_.wire)
    )
    assertResult(Some(BlockingFamily.values))(BlockingFamily.forLabel(B1))
    assertResult(Some(Vector("R1", "RX", "RW", "RA", "W1", "W2", "W3", "WX", "WV")))(
      BlockingFamily.forLabel(B2).map(_.map(_.wire))
    )
    Vector(SourceSubjectKind.Mention, SourceSubjectKind.Work).foreach { k =>
      assertResult(Some(BlockingFamily.forKind(k)))(BlockingFamily.forKind(B1, k))
    }
    assertResult(Some(Vector("R1", "RX", "RW", "RA")))(
      BlockingFamily.forKind(B2, SourceSubjectKind.Mention).map(_.map(_.wire))
    )
    assertResult(Some(Vector("W1", "W2", "W3", "WX", "WV")))(
      BlockingFamily.forKind(B2, SourceSubjectKind.Work).map(_.map(_.wire))
    )
    // the level-0 invariant multiplies by these sizes (section 8): 3 and 4 under v1, 4 and 5 under v2
    assertResult((Some(3), Some(4)))(
      (
        BlockingFamily.forKind(B1, SourceSubjectKind.Mention).map(_.size),
        BlockingFamily.forKind(B1, SourceSubjectKind.Work).map(_.size)
      )
    )
    assertResult((Some(4), Some(5)))(
      (
        BlockingFamily.forKind(B2, SourceSubjectKind.Mention).map(_.size),
        BlockingFamily.forKind(B2, SourceSubjectKind.Work).map(_.size)
      )
    )
    assertResult(None)(BlockingFamily.forLabel("blocking-key-v3"))
    // record 46 Finding 1: an unsupported label is None for every kind, never an empty list that
    // a loop or the level-0 invariant would read as zero families (fail closed, as forLabel)
    Vector(
      "blocking-key-v3",
      "blocking-key-v2 ",
      " blocking-key-v1",
      "BLOCKING-KEY-V1",
      "",
      null
    ).foreach { label =>
      Vector(SourceSubjectKind.Mention, SourceSubjectKind.Work).foreach { k =>
        assertResult(None, s"$label ${k.wire}")(BlockingFamily.forKind(label, k))
      }
    }
    assertResult((SourceSubjectKind.Work, 2))(
      (BlockingFamily.WV.subjectKind, BlockingPolicy.lastLevel(BlockingFamily.WV))
    )
    assertResult((SourceSubjectKind.Mention, 0))(
      (BlockingFamily.RA.subjectKind, BlockingPolicy.lastLevel(BlockingFamily.RA))
    )
    assert(!BlockingFamily.belongsTo(B1, BlockingFamily.WV))
    assert(!BlockingFamily.belongsTo(B1, BlockingFamily.RA))
    assert(BlockingFamily.v1.forall(f => BlockingFamily.belongsTo(B2, f)))
  }

  test("tags: 18 distinct under v2; WV, WVA, WVAT and RA are new and equal no v1 tag") {
    def tags(fs: Vector[BlockingFamily]) =
      fs.flatMap(f => BlockingPolicy.levels(f).flatMap(l => BlockingFamily.tag(f, l)))
    val v1 = tags(BlockingFamily.v1)
    val v2 = tags(BlockingFamily.v2)
    assertResult(14)(v1.size)
    assertResult(18)(v2.size)
    assertResult(18)(v2.distinct.size)
    assertResult(Set("WV", "WVA", "WVAT", "RA"))(v2.toSet -- v1.toSet)
    assertResult(None)(BlockingFamily.tag(BlockingFamily.WV, 3))
    assertResult(None)(BlockingFamily.tag(BlockingFamily.RA, 1))
    assert(!BlockingFamily.citesExactGroup(BlockingFamily.WV))
    assert(!BlockingFamily.citesExactGroup(BlockingFamily.RA))
    assertResult(None)(
      BlockingPolicy.citedKey(BlockingFamily.RA, 0, "RA|openalex-institution|li|w|I9000001")
    )
  }

  test("decoding is not iteration: a v2 family name resolves only through AllLabels") {
    assertResult(None)(BlockingFamily.fromWire("WV"))
    assertResult(None)(BlockingFamily.fromWire("RA"))
    assertResult(Some(BlockingFamily.WV))(BlockingFamily.AllLabels.fromWire("WV"))
    assertResult(Some(BlockingFamily.RA))(BlockingFamily.AllLabels.fromWire("RA"))
    BlockingFamily.v1.foreach { f =>
      assertResult(Some(f))(BlockingFamily.AllLabels.fromWire(f.wire))
      assertResult(Some(f))(BlockingFamily.fromWire(f.wire))
    }
    assertResult(None)(BlockingFamily.AllLabels.fromWire("WVA"))
    assertResult(None)(BlockingFamily.AllLabels.fromWire("wv"))
    assert(BlockingFamily.AllLabels.parse("ZZ").isLeft)
    assertResult(9)(BlockingFamily.AllLabels.values.size)
    assertResult((BlockingFamily.v1 ++ BlockingFamily.v2).toSet)(
      BlockingFamily.AllLabels.values.toSet
    )
  }

  // ---- D2: the venue token pipeline (section 5.3) -------------------------------------------------

  test(
    "the venue stoplist: 14 entries, sorted under UnsignedUtf8; the 17 title stopwords unchanged"
  ) {
    assertResult(
      Vector(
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
    )(BlockingText.VenueStoplist)
    assert(UnsignedUtf8.isStrictlyAscending(BlockingText.VenueStoplist))
    assertResult(17)(BlockingText.Stopwords.size)
    assert(BlockingText.VenueStoplist.intersect(BlockingText.Stopwords).isEmpty)
    // publisher words and `transactions` are not stoplisted
    Vector("acm", "ieee", "springer", "transactions").foreach(w =>
      assert(!BlockingText.VenueStoplist.contains(w), w)
    )
  }

  test("numeric venue tokens: all-Nd and ordinals, iterating code points (U+1D7CE is one digit)") {
    val bold0 = cps(0x1d7ce)
    val bold1 = cps(0x1d7cf)
    Vector("2019", "0", "25th", "1st", "2nd", "3rd", "11th", bold0, bold0 + bold1, bold0 + "th")
      .foreach(t => assert(BlockingText.isNumericVenueToken(t), t))
    assert(BlockingText.isNumericVenueToken(cps(0x0661, 0x0662) + "nd"))
    Vector("th", "st", "25x", "25sts", "st25", "25TH", "25t", "x" + bold0, "25th2", "a1st", "")
      .foreach(t => assert(!BlockingText.isNumericVenueToken(t), t))
    // U+1D7CE is two UTF-16 units: a Char-based digit test would wrongly keep it.
    assertResult(2)(bold0.length)
    assert(!bold0.toVector.forall(c => Character.isDigit(c)))
    assertResult("Nd")(BlockingText.categoryCode(0x1d7ce))
    assert(BlockingText.isOrdinal(bold0 + bold1 + "rd"))
    assert(!BlockingText.isOrdinal(bold0))
    // dropped in the pipeline, both as a number and as an ordinal
    val v = BlockingText.venue(bold0 + bold1 + " " + bold0 + "th annual conf on x systems")
    assertResult(Vector("x", "systems"))(v.significant)
    assertResult(Some("x systems"))(v.vs)
  }

  test("venue tokens: bt, separators, stopwords, the stoplist, VS of at most three tokens") {
    val v4 = BlockingText.venue("25th annual symposium on x|y systems")
    assertResult(Vector("25th", "annual", "symposium", "on", "x", "y", "systems"))(v4.tokens)
    assertResult(Vector("x", "y", "systems"))(v4.significant)
    assertResult(Some("x y systems"))(v4.vs)
    val full =
      BlockingText.venue("proceedings of the 2019 international conference on management of data")
    assertResult(Vector("management", "data"))(full.significant)
    assertResult(Some("lecture notes computer"))(
      BlockingText.venue("lecture notes in computer science").vs
    )
    // duplicates kept in venueSignificant; `_`, `|` and U+0000 separate
    assertResult(Vector("data", "data", "x", "y", "z"))(
      BlockingText.venue("data data x_y" + cps(0) + "z").significant
    )
    assertResult(None)(BlockingText.venue("proceedings").vs)
    assertResult(None)(BlockingText.venue("the 2nd intl workshop on").vs)
    assertResult(Some("muller"))(BlockingText.venue("müller").vs)
  }

  // ---- D2: WV keys, section 14.1 ------------------------------------------------------------------

  test("WV: the worked examples V1 to V4 of section 14.1") {
    val v1 = wv("bioinformatics")
    assertResult(
      Vector(
        Vector("WV|bioinformatics|2020"),
        Vector("WVA|bioinformatics|2020|smith"),
        Vector("WVAT|bioinformatics|2020|smith|fast")
      )
    )(ladder(v1))
    // V1': the OpenAlex work with the same name, year, first author and title: equal at every level
    assertResult(ladder(v1))(ladder(wv("bioinformatics", src = o)))
    assertResult(Vector("WV|sigmod|2019"))(
      keys(wv("sigmod conference", Some(2019)), BlockingFamily.WV, 0)
    )
    assertResult(Vector("WV|management data|2019"))(
      keys(
        wv(
          "proceedings of the 2019 international conference on management of data",
          Some(2019),
          o
        ),
        BlockingFamily.WV,
        0
      )
    )
    assertResult(Vector("WV|handbook graph theory|2018"))(
      keys(wv("handbook of graph theory", Some(2018)), BlockingFamily.WV, 0)
    )
    assertResult(Vector("WV|lecture notes computer|2018"))(
      keys(wv("lecture notes in computer science", Some(2018), o), BlockingFamily.WV, 0)
    )
    assertResult(Vector("WV|x y systems|2021"))(
      keys(wv("25th annual symposium on x|y systems", Some(2021)), BlockingFamily.WV, 0)
    )
  }

  test("WV: V5 to V8 - no VS, no year and no VN are NO_KEY; absent FF and s1 are `_`") {
    Vector(
      wv("proceedings"),
      wv("bioinformatics", None),
      work2(d, title, Some(2020), smith, None)
    ).foreach { s =>
      assertResult(Vector.empty[String])(keys(s, BlockingFamily.WV, 0))
      assertResult(KeyResult.NoBlock(NoBlockOutcome.NoKey, 0L))(
        evaluate(s, BlockingFamily.WV, 0, bounds)
      )
      // the v1 families are unaffected by the venue
      assertResult(keys(asV1(s), BlockingFamily.W1, 0))(keys(s, BlockingFamily.W1, 0))
    }
    val v8 = work2(d, "of the", Some(2020), Vector("0001"), Some("bioinformatics"))
    assertResult(
      Vector(
        Vector("WV|bioinformatics|2020"),
        Vector("WVA|bioinformatics|2020|_"),
        Vector("WVAT|bioinformatics|2020|_|_")
      )
    )(ladder(v8))
    assertResult(KeyResult.Keys(Vector("WVAT|bioinformatics|2020|_|_")))(
      evaluate(v8, BlockingFamily.WV, 2, bounds)
    )
  }

  test("WV: the F10 collision V9 keys all three works alike; V10 oversize routing") {
    val jos = "journal of systems"
    val all = Vector(wv(jos, Some(2021)), wv(jos, Some(2021), o), wv(jos, Some(2021), o2))
    all.foreach(s => assertResult(Vector("WV|systems|2021"))(keys(s, BlockingFamily.WV, 0)))
    assertResult(BlockDisposition.Expanded)(BlockDisposition.of(BlockingFamily.WV, 0, 3L, 3))
    assertResult(BlockDisposition.OversizeRekeyed)(
      BlockDisposition.of(BlockingFamily.WV, 0, 4L, 2)
    )
    assertResult(BlockDisposition.OversizeRekeyed)(
      BlockDisposition.of(BlockingFamily.WV, 1, 3L, 2)
    )
    assertResult(BlockDisposition.Expanded)(BlockDisposition.of(BlockingFamily.WV, 1, 2L, 2))
    assertResult(BlockDisposition.OversizeUnexpanded)(
      BlockDisposition.of(BlockingFamily.WV, 2, 3L, 2)
    )
    assertResult(BlockDisposition.OversizeUnexpanded)(
      BlockDisposition.of(BlockingFamily.RA, 0, 3L, 2)
    )
  }

  // ---- D2: RA keys, section 14.2 ------------------------------------------------------------------

  private val liWei = Vector("anna x", "li, wei")
  private val three = Vector(inst("I9000003"), inst("I9000001"), inst("I9000002"))

  test("RA: one key per institution, sorted; TOO_MANY_KEYS above maxKeysPerSubject") {
    val m = mention2(o, title, Some(2020), liWei, 1, three)
    assertResult(Vector("I9000001", "I9000002", "I9000003"))(m.institutions.map(_.value))
    val expected = Vector(
      "RA|openalex-institution|li|w|I9000001",
      "RA|openalex-institution|li|w|I9000002",
      "RA|openalex-institution|li|w|I9000003"
    )
    assertResult(expected)(keys(m, BlockingFamily.RA, 0))
    assertResult(KeyResult.Keys(expected))(evaluate(m, BlockingFamily.RA, 0, bounds))
    val two = ok(BlockingKeyBounds.create(2, 4096, 100))
    assertResult(KeyResult.NoBlock(NoBlockOutcome.TooManyKeys, 3L))(
      evaluate(m, BlockingFamily.RA, 0, two)
    )
    // R1, RX and RW are unchanged by RA's outcome and equal the v1 key texts
    Vector(BlockingFamily.R1, BlockingFamily.RX, BlockingFamily.RW).foreach { f =>
      BlockingPolicy.levels(f).foreach { l =>
        assertResult(keys(asV1(m), f, l), f.wire + l)(keys(m, f, l))
        assertResult(evaluate(asV1(m), f, l, two), f.wire + l)(evaluate(m, f, l, two))
      }
    }
  }

  test("RA: no institution, or no family, is NO_KEY; a DBLP mention always has empty IA") {
    val dblpWei = mention2(d, title, Some(2020), Vector("wei li"), 0)
    assertResult(KeyResult.NoBlock(NoBlockOutcome.NoKey, 0L))(
      evaluate(dblpWei, BlockingFamily.RA, 0, bounds)
    )
    val noFamily = mention2(o, title, Some(2020), Vector("0001"), 0, three)
    assertResult(None)(BlockingText.name("0001").family)
    assertResult(KeyResult.NoBlock(NoBlockOutcome.NoKey, 0L))(
      evaluate(noFamily, BlockingFamily.RA, 0, bounds)
    )
    // a mention with no given name keeps `_` for i1
    val single = mention2(o, title, Some(2020), Vector("li"), 0, Vector(inst("I1")))
    assertResult(Vector("RA|openalex-institution|li|_|I1"))(keys(single, BlockingFamily.RA, 0))
  }

  test("KEY_TOO_LONG applies to WV and RA; NO_FALLBACK_KEY and CONTEXT_KEY_OVERFLOW never do") {
    val tight = ok(BlockingKeyBounds.create(64, 20, 100))
    assertResult(KeyResult.NoBlock(NoBlockOutcome.KeyTooLong, 1L))(
      evaluate(wv("bioinformatics"), BlockingFamily.WV, 0, tight)
    )
    assertResult(KeyResult.NoBlock(NoBlockOutcome.KeyTooLong, 3L))(
      evaluate(mention2(o, title, Some(2020), liWei, 1, three), BlockingFamily.RA, 0, tight)
    )
    assert(
      CandidateCoverage
        .noBlockProblem(BlockingFamily.WV, 1, NoBlockOutcome.NoFallbackKey, 0L)
        .isDefined
    )
    assert(
      CandidateCoverage
        .noBlockProblem(BlockingFamily.RA, 0, NoBlockOutcome.ContextKeyOverflow, 2L)
        .isDefined
    )
    assert(
      CandidateCoverage.noBlockProblem(BlockingFamily.WV, 1, NoBlockOutcome.NoKey, 0L).isDefined
    )
    assertResult(None)(
      CandidateCoverage.noBlockProblem(BlockingFamily.RA, 0, NoBlockOutcome.TooManyKeys, 3L)
    )
    assertResult(None)(
      CandidateCoverage.noBlockProblem(BlockingFamily.WV, 2, NoBlockOutcome.KeyTooLong, 1L)
    )
  }

  // ---- label scoping and v1 byte equality (sections 3 and 8) --------------------------------------

  test("key evaluation is label-scoped: a v1 side has no WV or RA; a v2 side has all nine") {
    val v1Work = asV1(wv("bioinformatics"))
    val v1Mention = asV1(mention2(o, title, Some(2020), liWei, 1, three))
    val wvOnV1 = BlockingPolicy.keys(v1Work, BlockingFamily.WV, 0)
    assert(wvOnV1.isLeft)
    assert(wvOnV1.left.toOption.get.exists(_.message == "WV is not a family of blocking-key-v1"))
    assert(BlockingPolicy.keys(v1Mention, BlockingFamily.RA, 0).isLeft)
    assert(BlockingPolicy.evaluate(v1Work, BlockingFamily.WV, 0, bounds).isLeft)
    BlockingFamily.forKind(B2, SourceSubjectKind.Work).getOrElse(fail("v2 is supported")).foreach {
      f =>
        BlockingPolicy.levels(f).foreach(l => assert(BlockingPolicy.keys(wv("x"), f, l).isRight))
    }
    // a family of the other kind is still refused first
    assert(BlockingPolicy.keys(wv("x"), BlockingFamily.RA, 0).isLeft)
  }

  test("every v1-family key text is byte-equal under both labels for the same subject") {
    val doi = ident(IdentifierNamespace.Doi, "10.1/abc")
    val orcid = ident(IdentifierNamespace.Orcid, "0000-0002-1825-0097")
    val sides = Vector(
      wv("bioinformatics"),
      work2(
        o,
        "a survey of graph databases",
        Some(2019),
        Vector("anna schmidt", "j. muller"),
        Some("vldb"),
        Vector(doi)
      ),
      work2(d, "of the", None, Vector(), None),
      mention2(o, title, Some(2020), liWei, 1, three, Vector(doi, orcid)),
      mention2(
        d,
        "the theory of everything",
        Some(1999),
        Vector("jürgen müller", "anna schmidt", "bo li"),
        0,
        Vector(),
        Vector(doi)
      )
    )
    var compared = 0
    sides.foreach { s =>
      BlockingFamily.forKind(B1, s.subjectKind).getOrElse(fail("v1 is supported")).foreach { f =>
        BlockingPolicy.levels(f).foreach { l =>
          assertResult(keys(asV1(s), f, l), s.subjectId + " " + f.wire + l)(keys(s, f, l))
          compared += 1
        }
      }
    }
    assertResult(3 * 9 + 2 * 5)(compared)
  }

  // ---- rootKeyText, section 9 and 14.3 ------------------------------------------------------------

  test("rootKeyText under v2: the section 14.3 values") {
    def root(f: BlockingFamily, l: Int, k: String) = BlockingPolicy.rootKeyText(B2, f, l, k)
    assertResult(Right("WV|bioinformatics|2020"))(
      root(BlockingFamily.WV, 2, "WVAT|bioinformatics|2020|smith|fast")
    )
    assertResult(Right("WV|x y systems|2021"))(root(BlockingFamily.WV, 1, "WVA|x y systems|2021|_"))
    assertResult(Right("RA|openalex-institution|li|w|I9000001"))(
      root(BlockingFamily.RA, 0, "RA|openalex-institution|li|w|I9000001")
    )
    assertResult(Right("WV|proceedings|2020"))(root(BlockingFamily.WV, 0, "WV|proceedings|2020"))
    assertResult(Right(Vector("RA", "openalex-institution", "li", "_", "a|b")))(
      BlockingPolicy.components(B2, BlockingFamily.RA, 0, "RA|openalex-institution|li|_|a|b")
    )
    // every v1 family keeps its v1 root under v2
    assertResult(BlockingPolicy.rootKeyText(BlockingFamily.R1, 2, "R1C|muller|jurgen|schmidt"))(
      root(BlockingFamily.R1, 2, "R1C|muller|jurgen|schmidt")
    )
  }

  test("rootKeyText under v2: the section 14.3 refusals, and WV under blocking-key-v1") {
    def root(f: BlockingFamily, l: Int, k: String) = BlockingPolicy.rootKeyText(B2, f, l, k)
    Vector(
      (BlockingFamily.WV, 0, "WV|a b c d|2020"),
      (BlockingFamily.WV, 0, "WV|systems|_"),
      (BlockingFamily.WV, 1, "WVA|systems|2021|_|"),
      (BlockingFamily.WV, 3, "WVAT|systems|2021|_|_"),
      (BlockingFamily.RA, 0, "RA|ror|li|w|x"),
      (BlockingFamily.RA, 0, "RA|openalex-institution|li|w|"),
      (BlockingFamily.RA, 0, "RA|openalex-institution|li|ww|I1"),
      (BlockingFamily.WV, 0, "WVA|systems|2021"),
      (BlockingFamily.WV, 0, "WV| systems|2021")
    ).foreach { case (f, l, k) => assert(root(f, l, k).isLeft, k) }
    val v1 = BlockingPolicy.rootKeyText(B1, BlockingFamily.WV, 0, "WV|systems|2021")
    assert(v1.isLeft)
    assert(v1.left.toOption.get.exists(_.path == "family"))
    assert(BlockingPolicy.rootKeyText(BlockingFamily.WV, 0, "WV|systems|2021").isLeft)
    assert(
      BlockingPolicy.rootKeyText(BlockingFamily.RA, 0, "RA|openalex-institution|li|w|I1").isLeft
    )
    assert(BlockingPolicy.rootKeyText("blocking-key-v3", BlockingFamily.W1, 0, "W1|x").isLeft)
  }

  // ---- D3: labels and binding ---------------------------------------------------------------------

  test("supported labels and the v2 binding; the v1 binding is unchanged") {
    assertResult(Vector("blocking-key-v1", "blocking-key-v2"))(BlockingPolicy.supported)
    assertResult(Vector("unicode" -> "13.0", "candidate-side" -> "candidate-side-v1"))(
      BlockingPolicy.binding
    )
    assertResult(Some(BlockingPolicy.binding))(BlockingPolicy.bindingFor(B1))
    assertResult(
      Some(
        Vector(
          "unicode" -> "13.0",
          "candidate-side" -> "candidate-side-v2",
          "openalex-slice" -> "openalex-slice-v2"
        )
      )
    )(BlockingPolicy.bindingFor(B2))
    assertResult(None)(BlockingPolicy.bindingFor("blocking-key-v3"))
  }

  test("the Unicode harness: JDK category and normalization values are exposed for v2 inputs") {
    assertResult("Nd")(BlockingText.categoryCode(0x1d7ce))
    assertResult(Vector(0x1d7ce))(BlockingText.canonicalDecomposition(0x1d7ce))
    val name = "zürich " + cps(0x1d7ce) + "th " + cps(0x0301)
    assertResult(
      BlockingText.codePoints(java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD))
    )(
      BlockingText.codePoints(BlockingText.nfd(name))
    )
    assertResult(
      BlockingText.codePoints(java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFC))
    )(
      BlockingText.codePoints(BlockingText.nfc(name))
    )
    assertResult(Vector("zurich"))(BlockingText.venue(name).significant)
  }

  // ---- the vocabulary rule over the full v2 catalog (candidate-features-v2 section 8) -------------

  test("vocabulary: 22 MENTION and 21 WORK names, 9 families, 18 tags and the v2 labels") {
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
    val families = BlockingFamily.v2.map(_.wire)
    val tags = BlockingFamily.v2.flatMap(f =>
      BlockingPolicy.levels(f).flatMap(l => BlockingFamily.tag(f, l))
    )
    val features =
      CandidateFeatures.mentionCatalogV2.map(_.name) ++ CandidateFeatures.workCatalogV2.map(_.name)
    val labels = Vector(
      BlockingPolicy.VersionV2,
      CandidateFeatures.VersionV2,
      CandidateSideV2.schemaVersion,
      IdentifierNamespace.OpenAlexInstitution.wire
    )
    assertResult((22, 21, 9, 18))(
      (
        CandidateFeatures.mentionCatalogV2.size,
        CandidateFeatures.workCatalogV2.size,
        families.size,
        tags.size
      )
    )
    (families ++ tags ++ features ++ labels).foreach { n =>
      banned.foreach(b =>
        assert(!n.toLowerCase(java.util.Locale.ROOT).contains(b), n + " contains " + b)
      )
    }
  }
}
