package scholarchain.contracts

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.Normalizer

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.blocking._
import scholarchain.domain._

import CandidateCorpus._
import ContractSupport._

// Work order 5A-TE-2 (docs/agent-runs/phase-05/phase-5a/38). Build variant: contractTests, Scala 3,
// against `core` only; the shared core source also compiles as core212 (Scala 2.12), which this
// spec does not test.
//
// Core's blocking-key-v2 and candidate-features-v2 code (policies ACCEPTED by human order
// phase-5a/68, pinned below; re-pinned under work order 5A-TE-5, phase-5a/75) is checked
// against the independent SYNTHETIC vectors
// contracts/candidate-v2-vectors.synthetic.independent.json, written by
// tests/contracts/tools/candidate_v2_expected.py (python3 -I -B, standard library) from the policy
// documents only, under work order 5A-TE-1 and before core's v2 code existed. Work order 5A-TE-3
// (phase-5a/45, ruling in record 44 on F-1) regenerated the file from a reference fix that records
// every present VN of a feature entry; only the codePoints records of cf2-9.1-F7 and -F8 changed.
// Work order 5A-TE-6 (phase-5a/84) regenerated it for its metadata (policyStatus ACCEPTED,
// OQ-V2-1 to OQ-V2-3 answered, the workOrder lineage) and entry wv-max-keys-zero, which now claims
// no key verdict: the accepted BK2 s0 defines no key and no outcome for maxKeysPerSubject 0.
// The vectors are never regenerated to match core. A failing test here is a disagreement between core (domain-engineer),
// the policy (entity-resolution-engineer) and the script (test-engineer). It is left in place and
// reported.
//
// The blocking-key-v2 section 2 harness obligation (with the 4C-ER-C1 reading) is implemented here,
// on the JDK: every recorded General Category and canonical decomposition is asserted against
// Character.getType and java.text.Normalizer, and the code points of every vector input, of its JDK
// NFD and of its JDK NFC are derived here and must be in the entry's record and the table. The
// reference ran on unidata 15.0.0, not 13.0, so this is where a version difference shows.
//
// What the vectors carry that core does not implement is not bound here: the venue-name join, the
// association join and their integrity failures (hadoop-engineer's J05s checks), block
// dispositions and pairs (hadoop-engineer's J05/J06), and the counter catalogs. The joins are done
// by this spec from the corpus; core's CandidateSideInstitution.fromAssociationToId is used for the
// association toId form.
class CandidateV2VectorContractSpec extends AnyFunSuite {

  private val resource = "contracts/candidate-v2-vectors.synthetic.independent.json"
  private val v1Resource = "contracts/candidate-vectors.independent.json"
  private val docText: String = resourceText(resource)
  private val doc: ujson.Value = ujson.read(docText)

  private val V1 = BlockingPolicy.Version
  private val V2 = BlockingPolicy.VersionV2

  private def section(n: String): Vector[ujson.Value] = doc(n).arr.toVector
  private def strs(v: ujson.Value): Vector[String] = v.arr.toVector.map(_.str)
  private def u8(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)
  private def sortU8(xs: Vector[String]): Vector[String] =
    xs.sortWith((a, b) => utf8Compare(a, b) < 0)

  private def sha256Hex(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).map(b => f"${b & 0xff}%02x").mkString

  // ---- the JDK side of the Unicode harness, written here, not taken from core --------------------

  private def gcOf(cp: Int): String =
    Character.getType(cp) match {
      case Character.UPPERCASE_LETTER          => "Lu"
      case Character.LOWERCASE_LETTER          => "Ll"
      case Character.TITLECASE_LETTER          => "Lt"
      case Character.MODIFIER_LETTER           => "Lm"
      case Character.OTHER_LETTER              => "Lo"
      case Character.NON_SPACING_MARK          => "Mn"
      case Character.COMBINING_SPACING_MARK    => "Mc"
      case Character.ENCLOSING_MARK            => "Me"
      case Character.DECIMAL_DIGIT_NUMBER      => "Nd"
      case Character.LETTER_NUMBER             => "Nl"
      case Character.OTHER_NUMBER              => "No"
      case Character.CONNECTOR_PUNCTUATION     => "Pc"
      case Character.DASH_PUNCTUATION          => "Pd"
      case Character.START_PUNCTUATION         => "Ps"
      case Character.END_PUNCTUATION           => "Pe"
      case Character.INITIAL_QUOTE_PUNCTUATION => "Pi"
      case Character.FINAL_QUOTE_PUNCTUATION   => "Pf"
      case Character.OTHER_PUNCTUATION         => "Po"
      case Character.MATH_SYMBOL               => "Sm"
      case Character.CURRENCY_SYMBOL           => "Sc"
      case Character.MODIFIER_SYMBOL           => "Sk"
      case Character.OTHER_SYMBOL              => "So"
      case Character.SPACE_SEPARATOR           => "Zs"
      case Character.LINE_SEPARATOR            => "Zl"
      case Character.PARAGRAPH_SEPARATOR       => "Zp"
      case Character.CONTROL                   => "Cc"
      case Character.FORMAT                    => "Cf"
      case Character.SURROGATE                 => "Cs"
      case Character.PRIVATE_USE               => "Co"
      case Character.UNASSIGNED                => "Cn"
      case other                               => "unknown-" + other
    }

  private def cps(s: String): Vector[Int] = s.codePoints().toArray.toVector
  private def str(cp: Int): String = new String(Character.toChars(cp))
  private def nfd(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD)
  private def nfc(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFC)
  private def hex(cp: Int): String = f"$cp%04X"

  /** The harness derivation: the input, its JDK NFD and its JDK NFC. */
  private def derived(s: String): Set[Int] = (cps(s) ++ cps(nfd(s)) ++ cps(nfc(s))).toSet

  private val table: Map[Int, (String, Vector[Int])] =
    doc("unicode")("codePoints").arr.toVector.map { e =>
      Integer.parseInt(e("cp").str, 16) ->
        (e("gc").str, e("nfd").arr.toVector.map(x => Integer.parseInt(x.str, 16)))
    }.toMap

  private def recorded(e: ujson.Value): Set[Int] =
    e.obj.get("codePoints") match {
      case Some(v) => v.arr.toVector.map(x => Integer.parseInt(x.str, 16)).toSet
      case None    => fail("an entry records no code points: " + e.obj.get("name"))
    }

  // ---- the synthetic v2 corpora --------------------------------------------------------------------

  private final case class Venue(run: String, venueId: String, normalizedName: String)
  private final case class Assoc(kind: String, fromId: String, toId: String, source: SourceRef)

  /** A v2 corpus: the v1 corpus shape (works, observations; no groups or conflicts) plus each
    * work's venueId, the venues files of both runs and the J02 associations.
    */
  private final case class V2Corpus(
      base: Corpus,
      venueIds: Map[String, Option[String]],
      venues: Vector[Venue],
      assocs: Vector[Assoc]
  ) {
    def name: String = base.name

    /** `VN(w)` (blocking-key-v2 s5.1): the one distinct `normalizedName` of the venue records of
      * the work's own run with its venueId; None when venueId is None; a Left (run integrity
      * failure) for zero or several distinct names.
      */
    def vn(w: Work): Either[String, Option[String]] =
      venueIds(w.workId) match {
        case None     => Right(None)
        case Some(id) =>
          val names = venues
            .filter(v => v.run == w.source.sourceType.wire && v.venueId == id)
            .map(_.normalizedName)
            .distinct
          if (names.size == 1) Right(Some(names.head))
          else Left(s"venue join for ${w.workId} gives ${names.size} distinct names")
      }

    /** The `toId`s of the mention's MENTION_INSTITUTION associations (blocking-key-v2 s6.1). */
    def institutionToIds(mentionId: String): Vector[String] =
      assocs.filter(a => a.kind == "MENTION_INSTITUTION" && a.fromId == mentionId).map(_.toId)

    /** The strings that the policy passes to `bt` or `tokens` for the subject's keys (the harness
      * "vector input" of BK2 s2). WORK keys (W1, W2, W3, WX, WV) read the title, the first author's
      * name (FF, BK1 s5) and VN (BK2 s5). MENTION keys (R1, RX, RW, RA) read the names of the
      * work's authors (the mention, and its coauthors for R1 context keys, BK1 s3, s8). The title
      * and the venue of a mention's work are not MENTION key inputs, and the names of a work's
      * later authors are not WORK key inputs.
      */
    def strings(kind: String, subjectId: String): Vector[String] = {
      val w = base.workOf(kind, subjectId)
      if (kind == "MENTION") w.authors.map(_.name)
      else {
        val first = w.authors.filter(_.position == 0).map(_.name)
        (w.title +: first) ++ vn(w).toOption.flatten.toVector
      }
    }

    /** The one string an RA key reads: the mention's own name (BK2 s6.2). */
    def mentionName(mentionId: String): Vector[String] = Vector(base.mentionById(mentionId)._2.name)
  }

  private def v2Corpus(v: ujson.Value): V2Corpus = {
    val withoutGroups = ujson.Obj.from(v.obj.toSeq)
    withoutGroups("groups") = ujson.Arr()
    withoutGroups("conflicts") = ujson.Arr()
    V2Corpus(
      corpus(withoutGroups),
      v("works").arr.toVector.map(w => w("workId").str -> optStr(w("venueId"))).toMap,
      v("venues").arr.toVector.map(x =>
        Venue(x("run").str, x("venueId").str, x("normalizedName").str)
      ),
      v("associations").arr.toVector.map(a =>
        Assoc(a("kind").str, a("fromId").str, a("toId").str, sourceRef(a("source")))
      )
    )
  }

  /** `printf`-style `%0Nd` substitution of the bulk recipe; no substitution without a `%`. */
  private def fmt(pattern: String, i: Int): String = {
    val at = pattern.indexOf('%')
    if (at < 0) pattern
    else {
      val end = pattern.indexOf('d', at)
      val width = pattern.substring(at + 2, end).toInt
      val n = i.toString
      pattern.substring(0, at) + ("0" * (width - n.length).max(0)) + n + pattern.substring(end + 1)
    }
  }

  /** The bulk corpus expanded by the recipe stated in the vectors file. */
  private def bulkCorpus(v: ujson.Value): V2Corpus = {
    val year = v("year").num.toInt
    val vnName = v("venueNormalizedName").str
    val works = v("groups").arr.toVector.flatMap { g =>
      val st = g("sourceType").str
      val snapshot =
        if (st == "DBLP") "dblp-synthetic-5a-2026-11-08" else "openalex-synthetic-5a-2026-11-08"
      (0 until g("count").num.toInt).toVector.map { i =>
        val rec = fmt(g("recordPattern").str, i)
        val id = (if (st == "DBLP") "dblp:" else "openalex:") + rec
        val src = right(SourceRef.create(rightE(SourceType.parse(st)), snapshot, rec))
        val authors =
          if (g("firstAuthorPattern").isNull) Vector()
          else {
            val n = fmt(g("firstAuthorPattern").str, i)
            Vector(Author("bulk-mention-" + id, 0, n, n))
          }
        Work(id, src, fmt(g("titlePattern").str, i), Some(year), authors)
      }
    }
    val runs = works.map(_.source.sourceType.wire).distinct
    V2Corpus(
      Corpus(v("name").str, works, Vector(), Vector(), Vector()),
      works.map(w => w.workId -> Some("bulk-venue")).toMap,
      runs.map(r => Venue(r, "bulk-venue", vnName)),
      Vector()
    )
  }

  private lazy val corpora: Map[String, V2Corpus] =
    (section("corpora").map(v2Corpus) ++ section("bulkCorpora").map(bulkCorpus))
      .map(c => c.name -> c)
      .toMap

  // ---- candidate sides --------------------------------------------------------------------------

  private def provenanceOf(src: SourceRef, label: String): Provenance =
    right(
      Provenance.create(
        producer,
        Vector(src),
        None,
        CandidateCorpus.run,
        Some(label),
        None,
        None,
        None
      )
    )

  /** A side of `c`'s subject under a label pair, with the v2 values given (None and empty for v1).
    */
  private def sideWith(
      c: Corpus,
      conflictIds: Vector[ExactConflictId],
      kind: String,
      subjectId: String,
      blocking: String,
      features: String,
      venueName: Option[String],
      institutions: Vector[CandidateSideInstitution]
  ): Either[Vector[ValidationError], CandidateSide] = {
    val w = c.workOf(kind, subjectId)
    val author = if (kind == "MENTION") Some(c.mentionById(subjectId)._2) else None
    val idents = sequence(carried(c, kind, subjectId).map { case (n, v) =>
      val group =
        c.groups.find(g => g._2 == n && g._3 == v).map(g => right(ExactGroupId.parse(g._1)))
      CandidateSideIdentifier.create(ns(n), v, group)
    })
    for {
      ids <- idents
      sorted <- CandidateSide.sortedIdentifiers(ids)
      insts <- CandidateSide.sortedInstitutions(institutions)
      s <- CandidateSide.create(
        kindOf(kind),
        subjectId,
        author.map(_.name),
        author.map(_.position),
        w.title,
        w.year,
        w.authors.sortBy(_.position).map(_.name),
        sorted,
        conflictIds,
        venueName,
        insts,
        blocking,
        features,
        provenanceOf(w.source, blocking)
      )
    } yield s
  }

  /** IA(m) through core's association toId rule. */
  private def institutionsOf(c: V2Corpus, mentionId: String): Vector[CandidateSideInstitution] =
    c.institutionToIds(mentionId).flatMap(t => CandidateSideInstitution.fromAssociationToId(t))

  /** The side of a v2 corpus subject under `label` (v1 sides carry no VN or IA). */
  private def v2SideUncached(
      c: V2Corpus,
      kind: String,
      id: String,
      label: String
  ): Either[String, CandidateSide] =
    if (label == V1)
      sideWith(c.base, Vector(), kind, id, V1, CandidateFeatures.Version, None, Vector()).left
        .map(messages)
    else {
      val w = c.base.workOf(kind, id)
      val vnE = if (kind == "WORK") c.vn(w) else Right(None)
      vnE.flatMap { vn =>
        val ia = if (kind == "MENTION") institutionsOf(c, id) else Vector()
        sideWith(c.base, Vector(), kind, id, V2, CandidateFeatures.VersionV2, vn, ia).left
          .map(messages)
      }
    }

  private val sideCache =
    scala.collection.mutable.Map
      .empty[(String, String, String, String), Either[String, CandidateSide]]

  private def sideOf(corpus: String, kind: String, id: String, label: String = V2) =
    sideCache.getOrElseUpdate(
      (corpus, kind, id, label),
      v2SideUncached(corpora(corpus), kind, id, label)
    )

  private def bounds(p: ujson.Value): Either[Vector[ValidationError], BlockingKeyBounds] =
    BlockingKeyBounds.create(
      p("maxKeysPerSubject").num.toInt,
      p("maxKeyBytes").num.toInt,
      p("blockingMaxContextKeysPerMention").num.toInt
    )

  private def family(wire: String): Option[BlockingFamily] = BlockingFamily.AllLabels.fromWire(wire)

  /** One vector row against core: keys, then the evaluated outcome. Empty when they agree. */
  private def rowDiffs(
      clue: String,
      side: CandidateSide,
      r: ujson.Value,
      b: BlockingKeyBounds
  ): Vector[String] =
    family(r("family").str) match {
      case None    => Vector(s"$clue: core resolves no family ${r("family").str}")
      case Some(f) =>
        val level = r("level").num.toInt
        val c = s"$clue ${f.wire}/$level" + (if (r("routable").bool) "" else " (not routable)")
        val want = strs(r("keys"))
        val keys = BlockingPolicy.keys(side, f, level)
        val k = if (keys == Right(want)) Vector() else Vector(s"$c keys: vector $want core $keys")
        val o = BlockingPolicy.evaluate(side, f, level, b) match {
          case Right(KeyResult.Keys(ks)) =>
            if (r("membership").bool && ks == want) Vector()
            else Vector(s"$c: core membership $ks, vector ${r("outcome")} ${r("keyCount")}")
          case Right(KeyResult.NoBlock(out, count)) =>
            if (
              !r("membership").bool && r("outcome").str == out.wire &&
              r("keyCount").num.toLong == count
            ) Vector()
            else Vector(s"$c: core ${out.wire} $count, vector ${r("outcome")} ${r("keyCount")}")
          case Left(es) => Vector(s"$c: core Left ${messages(es)}")
        }
        k ++ o
    }

  /** The (family, level) rows that the label's family list gives a kind, in order (BK2 s7). */
  private def expectedRowOrder(label: String, kind: String): Vector[(String, Int)] =
    BlockingFamily
      .forKind(label, kindOf(kind))
      .getOrElse(fail(s"forKind($label, $kind) is None: the label is unsupported"))
      .flatMap(f => BlockingPolicy.levels(f).map(l => (f.wire, l)))

  private def rowOrder(rows: Vector[ujson.Value]): Vector[(String, Int)] =
    rows.map(r => (r("family").str, r("level").num.toInt))

  // ---- inputs: pins, environment and counts -------------------------------------------------------

  test("frozen inputs: the vectors file, its policy pins and the frozen v1 vectors it builds on") {
    assertResult(
      "5A-TE-1 (phase-5a/18); repaired 5A-TE-3 (phase-5a/45); re-pinned 5A-TE-5 (phase-5a/75); " +
        "metadata 5A-TE-6 (phase-5a/84)"
    )(doc("workOrder").str)
    assert(doc("synthetic").bool)
    assertResult(
      "934766b72281c10c80a094ad1ccb686d095d913f3e5f39f80cf4ac34fa1f579a",
      "the vectors file is the 5A-TE-6 metadata regeneration (record 84) of the 5A-TE-5 re-pin " +
        "e6aeb31b...8a16a4 (record 83)"
    )(sha256Hex(u8(docText)))
    // Human order phase-5a/68 accepted both v2 policies; record 72 froze their texts.
    assert(
      doc("policyStatus").str.startsWith("ACCEPTED by human order phase-5a/68"),
      doc("policyStatus").str
    )
    assert(!doc("policyStatus").str.contains("DRAFT"), doc("policyStatus").str)
    // OQ-V2-1 to OQ-V2-3 were answered in records 43 and 72; OQ-V2-4 stays informational.
    val answered = section("openQuestions").collect {
      case q if q.obj.get("status").exists(_.str == "ANSWERED") => q("id").str
    }
    assertResult(Vector("OQ-V2-1", "OQ-V2-2", "OQ-V2-3"))(answered)
    section("openQuestions").filter(q => answered.contains(q("id").str)).foreach { q =>
      val a = q("answer").str
      assert(a.contains("record phase-5a/43") && a.contains("record phase-5a/72"), q("id").str)
    }
    // The v2 pins are the ACCEPTED texts (human order phase-5a/68, record 72).
    assertResult(
      Map(
        "modules/entity-resolution/policy/blocking-key-v2.md" ->
          "a742dfcbe525f81a7f90dcecd13b2262e987849feb2362618e4bba383260428a",
        "modules/entity-resolution/policy/candidate-features-v2.md" ->
          "38ff0bb993788d711de74dacdb0df11c7bacd529782263c33f6f2fdf10497fd8",
        "modules/entity-resolution/policy/blocking-key-v1.md" ->
          "3699513d86b59a78b605ae6eec165abfd163099119e92b8c90a3384355b524ad",
        "modules/entity-resolution/policy/candidate-features-v1.md" ->
          "6069a14b01719c09ca5fcf83abf8c6420af2062f6a24033639a33e9f609200ca"
      )
    )(doc("policySha256").obj.map { case (k, v) => k -> v.str }.toMap)
    assertResult(
      Map("blockingPolicyVersion" -> V2, "featureSetVersion" -> CandidateFeatures.VersionV2)
    )(doc("labels").obj.map { case (k, v) => k -> v.str }.toMap)
    val frozen = "a6ea13be32889eec7cd7647003530818b0d095cd9d6b974a3bead4755869baa0"
    assertResult(frozen)(doc("v1Regression")("frozenVectorSha256").str)
    assertResult(frozen)(sha256Hex(u8(resourceText(v1Resource))))
  }

  test("environment: the reference and the JDK record their Unicode versions") {
    assertResult("13.0")(doc("policyUnicodeVersion").str)
    assertResult("17")(System.getProperty("java.specification.version"))
    assertResult("13.0")(BlockingText.UnicodeVersion)
    info(
      "JDK java.version=" + System.getProperty("java.version") + "; reference python=" +
        doc("environment")("pythonVersion").str.takeWhile(_ != ' ') + " unicodedata=" +
        doc("environment")("unidataVersion").str
    )
  }

  test("vectors file: every section holds the entries its counts record") {
    val c = doc("counts").obj.map { case (k, v) => k -> v.num.toInt }.toMap
    def cat(sec: String, name: String) = section(sec).count(_("category").str == name)
    assertResult(c("venueTokens/venue-tokens"))(section("venueTokens").size)
    Vector("keys-default", "keys-bulk", "label-v1", "outcomes").foreach(n =>
      assertResult(c("keySets/" + n), n)(cat("keySets", n))
    )
    assertResult(c("keySets/levelRows"))(section("keySets").map(_("levels").arr.size).sum)
    Vector("blocks-policy", "blocks-adversarial").foreach(n =>
      assertResult(c("blocks/" + n), n)(cat("blocks", n))
    )
    Vector("features-policy", "features-adversarial").foreach(n =>
      assertResult(c("features/" + n), n)(cat("features", n))
    )
    Vector("rootKeyText-policy-example", "rootKeyText-derived", "rootKeyText-edge").foreach(n =>
      assertResult(c("rootKeyText/" + n), n)(cat("rootKeyText", n))
    )
    assertResult(c("rootKeyText/noValue"))(section("rootKeyText").count(_("root").isNull))
    assertResult(c("integrity/all"))(section("integrity").size)
    assertResult(c("unicode/codePoints"))(table.size)
    assertResult(c("v1Regression/keySetEntries"))(doc("v1Regression")("keySets").arr.size)
  }

  test("bulk corpus: the recipe expands to the recorded work count and work-ID digest") {
    section("bulkCorpora").foreach { v =>
      val c = corpora(v("name").str)
      assertResult(v("workCount").num.toInt)(c.base.works.size)
      assertResult(v("workIdsSha256").str)(sha256Hex(u8(c.base.works.map(_.workId).mkString("\n"))))
    }
  }

  // ---- the Unicode harness (blocking-key-v2 s2 with the 4C-ER-C1 reading) -------------------------

  test("BK2 s2 harness: every recorded General Category and NFD equals the JDK 17 value") {
    assert(table.nonEmpty)
    val diffs = table.toVector.sortBy(_._1).flatMap { case (cp, (gc, d)) =>
      val jdkGc = gcOf(cp)
      val jdkNfd = cps(nfd(str(cp)))
      val a = if (gc != jdkGc) Vector(s"U+${hex(cp)} gc reference=$gc jdk=$jdkGc") else Vector()
      val b =
        if (d != jdkNfd) Vector(s"U+${hex(cp)} nfd reference=${d.map(hex)} jdk=${jdkNfd.map(hex)}")
        else Vector()
      a ++ b
    }
    assert(diffs.isEmpty, diffs.mkString("\n"))
    // core's own accessors agree with the JDK on the same code points
    table.keys.toVector.sorted.foreach { cp =>
      assertResult(gcOf(cp), hex(cp))(BlockingText.categoryCode(cp))
      assertResult(cps(nfd(str(cp))), hex(cp))(BlockingText.canonicalDecomposition(cp))
    }
    info(s"unicode code points checked against the JDK: ${table.size}, disagreements: 0")
  }

  /** The inputs of every vector entry, as the harness derives them, never as the script lists. */
  private def entryInputs: Vector[(String, Set[Int], Vector[String])] = {
    def of(sec: String, f: ujson.Value => Vector[String]) =
      section(sec).map(e => (sec + "/" + e("name").str, recorded(e), f(e)))
    def subjects(e: ujson.Value): Vector[String] = {
      val c = corpora(e("corpus").str)
      val ids = e.obj.get("subjects").map(strs).getOrElse(c.base.works.map(_.workId))
      // one family per block entry: RA reads the mention's own name, WV the WORK key inputs
      if (e("family").str == "RA") ids.flatMap(c.mentionName)
      else ids.flatMap(id => c.strings(rightOptKind(c, id), id))
    }
    of("venueTokens", e => Vector(e("VN").str)) ++
      of(
        "keySets",
        e => corpora(e("corpus").str).strings(e("subjectKind").str, e("subjectId").str)
      ) ++
      of(
        "features",
        // CF2 s4 entries 18 to 20: "Inputs: VN(L), VN(R)". Every present VN is an input, also
        // when the other side's is absent (core's SideValues tokenizes each present VN).
        e =>
          if (e("subjectKind").str == "WORK")
            Vector(e("sides")("leftVN"), e("sides")("rightVN")).filterNot(_.isNull).map(_.str)
          else Vector()
      ) ++
      of("blocks", subjects) ++
      of("rootKeyText", e => Vector(e("keyText").str))
  }

  private def rightOptKind(c: V2Corpus, id: String): String =
    if (c.base.workById.contains(id)) "WORK" else "MENTION"

  test("BK2 s2 harness: the recorded set holds every code point the JDK derives for every input") {
    val inputs = entryInputs
    val missing = inputs.flatMap { case (name, rec, ins) =>
      val need = ins.flatMap(derived).toSet
      val notInEntry = need -- rec
      val notInTable = need -- table.keySet
      val empty = if (need.nonEmpty && rec.isEmpty) Vector(s"$name: empty record") else Vector()
      empty ++
        notInEntry.toVector.sorted.map(cp => s"$name: U+${hex(cp)} not recorded for the entry") ++
        notInTable.toVector.sorted.map(cp => s"$name: U+${hex(cp)} not in the table")
    }
    assert(missing.isEmpty, missing.take(200).mkString("\n"))
    val all = inputs.flatMap(_._3).flatMap(derived).toSet
    info(s"vector inputs: ${inputs.size}; distinct derived code points: ${all.size}")
  }

  // ---- constants and catalog (BK2 s5.3, s7; CF2 s3, s4) -------------------------------------------

  test("BK2 s5.3, s7: stoplists, label-scoped families, last levels, tags and namespace") {
    val k = doc("constants")
    assertResult(strs(k("titleStopwords")))(BlockingText.Stopwords)
    assertResult(strs(k("venueStoplist")))(BlockingText.VenueStoplist)
    Vector(V1, V2).foreach { label =>
      Vector("MENTION", "WORK").foreach { kind =>
        assertResult(strs(k("families")(label)(kind)), s"$label $kind")(
          BlockingFamily
            .forKind(label, kindOf(kind))
            .getOrElse(fail(s"forKind($label, $kind) is None: the label is unsupported"))
            .map(_.wire)
        )
      }
    }
    Vector("MENTION", "WORK").foreach { kind =>
      assertResult(None, s"an unsupported label has no family list, not an empty one ($kind)")(
        BlockingFamily.forKind("blocking-key-v3", kindOf(kind))
      )
    }
    assertResult(
      Vector(SourceSubjectKind.Mention, SourceSubjectKind.Work).flatMap(kd =>
        BlockingFamily.forKind(kd).map(_.wire)
      ),
      "the one-argument forKind stays v1"
    )(strs(k("families")(V1)("MENTION")) ++ strs(k("families")(V1)("WORK")))
    k("lastLevel").obj.foreach { case (f, n) =>
      assertResult(Some(n.num.toInt), f)(family(f).map(BlockingPolicy.lastLevel))
    }
    k("tags").obj.foreach { case (f, ts) =>
      val fam = family(f).getOrElse(fail("no family " + f))
      assertResult(strs(ts), f)(BlockingPolicy.levels(fam).flatMap(BlockingFamily.tag(fam, _)))
    }
    assertResult(k("institutionNamespace").str)(IdentifierNamespace.OpenAlexInstitution.wire)
  }

  test("CF2 s3, s4: the v2 catalogs' names, kinds and allowed statuses equal the vectors") {
    Vector("MENTION", "WORK").foreach { kd =>
      val v1 = CandidateFeatures.catalog(kindOf(kd)).map(s => s.name -> s).toMap
      val want = doc("catalog")(kd).arr.toVector.map { x =>
        val allowed = x("allowedStatuses") match {
          case ujson.Str("as v1") =>
            v1.get(x("name").str).map(_.allowed.map(_.wire).toSet).getOrElse(Set("no v1 entry"))
          case a => strs(a).toSet
        }
        (x("name").str, x("kind").str, allowed)
      }
      val got = CandidateFeatures
        .catalog(CandidateFeatures.VersionV2, kindOf(kd))
        .getOrElse(fail("no v2 catalog for " + kd))
        .map(s => (s.name, s.kind.wire, s.allowed.map(_.wire).toSet))
      assertResult(want, kd)(got)
    }
  }

  // ---- venue tokens (BK2 s5.3) ---------------------------------------------------------------------

  private def dropReason(t: String): Option[String] =
    if (BlockingText.isAllDigits(t)) Some("NUMERIC_ALL_ND")
    else if (BlockingText.isOrdinal(t)) Some("NUMERIC_ORDINAL")
    else if (BlockingText.Stopwords.contains(t)) Some("TITLE_STOPWORD")
    else if (BlockingText.VenueStoplist.contains(t)) Some("VENUE_STOPLIST")
    else None

  test("BK2 s5.3: venue tokens, dropped tokens, venueSignificant, VS and VT equal the vectors") {
    val diffs = section("venueTokens").flatMap { e =>
      val n = e("name").str
      val vp = BlockingText.venue(e("VN").str)
      val dropped =
        vp.tokens.flatMap(t => dropReason(t).map(r => Vector(t, r))).map(_.mkString(":"))
      val want = Vector(
        "venueTokens" -> strs(e("venueTokens")).toString,
        "dropped" -> e("dropped").arr.toVector.map(d => strs(d).mkString(":")).toString,
        "venueSignificant" -> strs(e("venueSignificant")).toString,
        "VS" -> optStr(e("VS")).toString,
        "VT" -> strs(e("VT")).toString
      )
      val got = Vector(
        "venueTokens" -> vp.tokens.toString,
        "dropped" -> dropped.toString,
        "venueSignificant" -> vp.significant.toString,
        "VS" -> vp.vs.toString,
        "VT" -> sortU8(vp.significant.distinct).toString
      )
      want.zip(got).collect {
        case ((w, wv), (_, gv)) if wv != gv => s"$n (VN ${e("VN")}) $w: vector $wv core $gv"
      }
    }
    info(s"venueTokens entries compared: ${section("venueTokens").size}")
    assert(diffs.isEmpty, diffs.mkString("\n"))
  }

  // ---- sides from the corpora ------------------------------------------------------------------

  /** Every subject of a corpus. The bulk recipe states no mention IDs (its works are WORK subjects
    * only), so a bulk corpus contributes its works alone.
    */
  private def subjectsOf(c: V2Corpus): Vector[(String, String)] = {
    val bulk = section("bulkCorpora").exists(_("name").str == c.name)
    c.base.works.flatMap(w =>
      ("WORK", w.workId) +: (if (bulk) Vector() else w.authors.map(a => ("MENTION", a.mentionId)))
    )
  }

  test("every v2 corpus subject has a candidate-side-v2 that core accepts (owner test-engineer)") {
    val problems = corpora.values.toVector.sortBy(_.name).flatMap { c =>
      subjectsOf(c).flatMap { case (k, id) =>
        sideOf(c.name, k, id) match {
          case Right(s) =>
            val enc = CandidateSideV2.write(s)
            if (CandidateSideV2.read(enc) == Right(s)) Vector()
            else Vector(s"${c.name} $k $id: candidate-side-v2 does not round-trip")
          case Left(es) => Vector(s"${c.name} $k $id: $es")
        }
      }
    }
    assert(problems.isEmpty, problems.mkString("\n"))
  }

  test("the harness joins give the VN and IA the vectors record for each key-set subject") {
    val diffs = section("keySets").filter(_("label").str == V2).flatMap { e =>
      val n = e("name").str
      sideOf(e("corpus").str, e("subjectKind").str, e("subjectId").str) match {
        case Left(_)  => Vector() // named by the side test above
        case Right(s) =>
          // keySets entries carry VN on WORK subjects and IA on MENTION subjects (CF2 s7, PC-33)
          val ia = s.institutions.map(i => Vector(i.namespace.wire, i.value))
          val wantIa = e.obj.get("IA").map(_.arr.toVector.map(strs)).getOrElse(Vector())
          val wantVn = e.obj.get("VN").flatMap(optStr)
          (if (s.venueName == wantVn) Vector()
           else Vector(s"$n VN: vector $wantVn side ${s.venueName}")) ++
            (if (ia == wantIa) Vector() else Vector(s"$n IA: vector $wantIa side $ia"))
      }
    }
    assert(diffs.isEmpty, diffs.mkString("\n"))
  }

  test("integrity entries: the harness join refuses exactly the two venue-join failures") {
    // The association-provenance entry is hadoop-engineer's J05s check (BK2 s6.1); core has no
    // association join, so it is only listed here.
    section("integrity").foreach { e =>
      val c = v2Corpus(e("corpus"))
      val n = e("name").str
      assertResult("RUN_INTEGRITY_FAILURE", n)(e("expect").str)
      if (n.startsWith("venue-join")) {
        val w = c.base.workById(e("subjectId").str)
        assertResult(Left(e("detail").str), n)(c.vn(w))
      } else info(s"not bound to core (hadoop-engineer J05s check): $n")
    }
  }

  // ---- keys and outcomes (BK2 s5.4, s6.2, s8) ------------------------------------------------------

  test("BK2 s5.4, s6.2, s8: every key set and outcome equals the vectors, under its label") {
    var refused = 0
    var rows = 0
    val skipped = Vector.newBuilder[String]
    val diffs = section("keySets").flatMap { e =>
      val n = e("name").str
      val label = e("label").str
      val kind = e("subjectKind").str
      val levels = e("levels").arr.toVector
      val order =
        if (rowOrder(levels) == expectedRowOrder(label, kind)) Vector()
        else
          Vector(
            s"$n: row order ${rowOrder(levels)} is not core's ${expectedRowOrder(label, kind)}"
          )
      val b = bounds(e("params"))
      if (e("params")("maxKeysPerSubject").num.toInt == 0) {
        // OQ-V2-2, answered in record 43 and stated by the accepted BK2 s0 (record 72): 0 is
        // outside the domain, as the v1 OQ-2 ruling. Core must refuse the bounds, and the entry
        // must record only that refusal: no row claims a key, a membership or an outcome.
        refused += 1
        val claims = Vector("keys", "keyBytes", "routable", "membership", "outcome", "keyCount")
        val verdicts = levels.flatMap { r =>
          claims.filterNot(f => r(f).isNull).map(f => s"$n ${r("family").str}/${r("level")}: $f")
        }
        val recorded = e.obj
          .get("boundsRefused")
          .map(br => strs(br("parameters")))
          .filter(_ == Vector("maxKeysPerSubject"))
          .fold(Vector(s"$n: boundsRefused does not name maxKeysPerSubject"))(_ => Vector())
        order ++ verdicts.map(_ + " claims a verdict outside the domain") ++ recorded ++ (b match {
          case Left(es) if es.exists(_.path == "maxKeysPerSubject") => Vector()
          case other => Vector(s"$n: maxKeysPerSubject 0 is not refused: $other")
        })
      } else
        sideOf(e("corpus").str, kind, e("subjectId").str, label) match {
          case Left(why) =>
            skipped += s"$n ($why)"
            order
          case Right(s) =>
            val bb = right(b, n)
            order ++ levels.flatMap { r =>
              rows += 1
              rowDiffs(s"$n [$label]", s, r, bb)
            }
        }
    }
    val sk = skipped.result()
    info(
      s"key-set entries: ${section("keySets").size}; rows compared: $rows; entries refused under " +
        s"OQ-V2-2: $refused; not comparable: ${sk.size} ${sk.mkString(", ")}"
    )
    assert(sk.isEmpty, "entries whose side core refuses:\n" + sk.mkString("\n"))
    assert(diffs.isEmpty, diffs.mkString("\n"))
    assertResult(1, "wv-max-keys-zero is the one entry outside the run-parameter domain")(refused)
    assert(
      section("keySets").forall(e =>
        e.obj.contains("boundsRefused") == (e("params")("maxKeysPerSubject").num.toInt == 0)
      ),
      "boundsRefused appears exactly on the maxKeysPerSubject 0 entries"
    )
  }

  // ---- blocks: the key texts group the subjects as the vectors do ----------------------------------

  test(
    "BK2 s8: per block entry, core's keys give the vectors' block key texts, members and outcomes"
  ) {
    val diffs = section("blocks").flatMap { e =>
      val n = e("name").str
      val c = corpora(e("corpus").str)
      val f = family(e("family").str).getOrElse(fail(n))
      val kind = f.subjectKind.wire
      val bb = right(bounds(e("params")), n)
      var routed: Vector[String] =
        e.obj.get("subjects").map(strs).getOrElse(c.base.works.map(_.workId))
      e("levels").arr.toVector.flatMap { lv =>
        val level = lv("level").num.toInt
        val clue = s"$n L$level"
        val evaluated = routed.map(id =>
          id -> (sideOf(c.name, kind, id) match {
            case Left(why) => Left(why)
            case Right(s)  => BlockingPolicy.evaluate(s, f, level, bb).left.map(messages)
          })
        )
        val refusedSides = evaluated.collect { case (id, Left(why)) => s"$clue $id: $why" }
        val members: Map[String, Vector[String]] = evaluated
          .collect { case (id, Right(KeyResult.Keys(ks))) => ks.map(_ -> id) }
          .flatten
          .groupBy(_._1)
          .map { case (k, v) => k -> sortU8(v.map(_._2).distinct) }
        val noBlock = evaluated.collect { case (id, Right(KeyResult.NoBlock(o, cnt))) =>
          (id, o.wire, cnt)
        }.toSet
        val blocks = lv("blocks").arr.toVector
        val wantKeys = blocks.map(_("keyText").str).toSet
        val keyDiff =
          if (wantKeys == members.keySet) Vector()
          else
            Vector(
              s"$clue keys: vector-only ${sortU8((wantKeys -- members.keySet).toVector)}, " +
                s"core-only ${sortU8((members.keySet -- wantKeys).toVector)}"
            )
        val memberDiff = blocks.flatMap { bl =>
          val k = bl("keyText").str
          val got = members.getOrElse(k, Vector())
          val count =
            if (bl("memberCount").num.toLong == got.size) Vector()
            else Vector(s"$clue $k memberCount: vector ${bl("memberCount")} core ${got.size}")
          val list = bl.obj.get("members") match {
            case Some(ms) if strs(ms) != got =>
              Vector(s"$clue $k members: vector ${strs(ms)} core $got")
            case _ => Vector()
          }
          val dig = bl.obj.get("memberDigest") match {
            case Some(d) if d.str != sha256Hex(u8(got.mkString("\n"))) =>
              Vector(s"$clue $k memberDigest differs")
            case _ => Vector()
          }
          count ++ list ++ dig
        }
        val wantNo = lv("noBlock").arr.toVector
          .map(x => (x("subjectId").str, x("outcome").str, x("keyCount").num.toLong))
          .toSet
        val noDiff =
          if (wantNo == noBlock) Vector()
          else Vector(s"$clue noBlock: vector ${wantNo -- noBlock}, core ${noBlock -- wantNo}")
        // routing to the next level follows the vectors' dispositions (hadoop-engineer's rule)
        routed = sortU8(
          blocks
            .filter(_("disposition").str == "OVERSIZE_REKEYED")
            .flatMap(bl => members.getOrElse(bl("keyText").str, Vector()))
            .distinct
        )
        refusedSides ++ keyDiff ++ memberDiff ++ noDiff
      }
    }
    info(s"block entries compared: ${section("blocks").size}")
    assert(diffs.isEmpty, diffs.mkString("\n"))
  }

  // ---- rootKeyText (BK2 s9) ------------------------------------------------------------------------

  test("BK2 s9: rootKeyText equals the vectors under each entry's label, value and no value") {
    val diffs = section("rootKeyText").flatMap { e =>
      val label = e("label").str
      val expect = optStr(e("root"))
      val (f, level, key) = (e("family").str, e("level").num.toInt, e("keyText").str)
      val got =
        family(f).flatMap(fam => BlockingPolicy.rootKeyText(label, fam, level, key).toOption)
      val v1Form =
        if (label != V1) Vector()
        else {
          val g = family(f).flatMap(fam => BlockingPolicy.rootKeyText(fam, level, key).toOption)
          if (g == expect) Vector() else Vector(s"${e("name").str} 3-argument form: core $g")
        }
      (if (got == expect) Vector()
       else Vector(s"${e("name").str} [$label] ($f, $level, $key): vector $expect core $got")) ++
        v1Form
    }
    info(s"rootKeyText entries compared: ${section("rootKeyText").size}")
    assert(diffs.isEmpty, diffs.mkString("\n"))
  }

  // ---- features (CF2 s3 entry 1, s4 entries 17 to 20) ---------------------------------------------

  private def side2(e: ujson.Value, idKey: String) =
    sideOf(e("corpus").str, e("subjectKind").str, e(idKey).str)

  test("CF2 s3, s4: every new or changed feature of every pair equals the vectors") {
    val diffs = section("features").flatMap { e =>
      val n = e("name").str
      (side2(e, "leftId"), side2(e, "rightId")) match {
        case (Right(l), Right(r)) =>
          val order =
            if (utf8Compare(l.subjectId, r.subjectId) < 0) Vector()
            else Vector(s"$n: leftId is not before rightId")
          val sides =
            if (e("subjectKind").str == "WORK") {
              val want = (optStr(e("sides")("leftVN")), optStr(e("sides")("rightVN")))
              if (want == (l.venueName, r.venueName)) Vector()
              else Vector(s"$n VN: vector $want sides ${(l.venueName, r.venueName)}")
            } else {
              def ia(s: CandidateSide) = s.institutions.map(i => Vector(i.namespace.wire, i.value))
              val want = (
                e("sides")("leftIA").arr.toVector.map(strs),
                e("sides")("rightIA").arr.toVector.map(strs)
              )
              if (want == (ia(l), ia(r))) Vector()
              else Vector(s"$n IA: vector $want sides ${(ia(l), ia(r))}")
            }
          val computed = CandidateFeatures.compute(l, r) match {
            case Left(es)  => Vector(s"$n: core Left ${messages(es)}")
            case Right(fs) =>
              val catalog = CandidateFeatures
                .catalog(CandidateFeatures.VersionV2, kindOf(e("subjectKind").str))
                .getOrElse(Vector())
              val names =
                if (fs.map(_.name) == catalog.map(_.name)) Vector()
                else Vector(s"$n: core feature names ${fs.map(_.name)}")
              val kinds = catalog.map(s => s.name -> s.kind.wire).toMap
              val byName = fs.map(f => f.name -> f).toMap
              names ++ e("features").arr.toVector.flatMap { w =>
                val fn = w("name").str
                val want = (w("kind").str, w("status").str, w("value").numOpt.map(_.toLong))
                val got = byName.get(fn).map(f => (kinds(fn), f.status.wire, f.value))
                if (got.contains(want)) Vector() else Vector(s"$n $fn: vector $want core $got")
              }
          }
          order ++ sides ++ computed
        case (a, b) => Vector(s"$n: side refused: ${a.left.toOption} ${b.left.toOption}")
      }
    }
    info(s"feature pairs compared: ${section("features").size}")
    assert(diffs.isEmpty, diffs.mkString("\n"))
  }

  test("CF2 s10: MatchCandidate.fromSides on v2 sides carries the same features and round-trips") {
    // The within-source pairs are CF2 s9.2 A4/A5-style synthetic sides: P1 refuses them as
    // candidates, so fromSides must refuse them; only the cross-source pairs become candidates.
    var crossSource = 0
    var withinSource = 0
    val diffs = section("features").flatMap { e =>
      val n = e("name").str
      (side2(e, "leftId"), side2(e, "rightId")) match {
        case (Right(l), Right(r)) =>
          val kind = kindOf(e("subjectKind").str)
          val (f, key) =
            if (kind == SourceSubjectKind.Work) (BlockingFamily.WV, "WV|x|2020")
            else (BlockingFamily.RA, "RA|openalex-institution|x|_|I1")
          val block = right(StableIds.candidateBlockId(V2, kind, f, 0, key), n)
          val cross = e("left")("sourceType").str != e("right")("sourceType").str
          if (cross) crossSource += 1 else withinSource += 1
          MatchCandidate.fromSides(r, l, Vector(block), 32, producer, CandidateCorpus.run) match {
            case Left(es) =>
              if (!cross && es.exists(_.path.endsWith("sourceType"))) Vector()
              else Vector(s"$n: core Left ${messages(es)}")
            case Right(_) if !cross => Vector(s"$n: a within-source pair became a candidate")
            case Right(m)           =>
              val want = CandidateFeatures.compute(l, r)
              Vector(
                "features" -> want.contains(m.features),
                "leftId" -> (m.leftId == e("leftId").str),
                "blockingPolicyVersion" -> (m.blockingPolicyVersion == V2),
                "featureSetVersion" -> (m.featureSetVersion == CandidateFeatures.VersionV2),
                "roundTrip" -> (MatchCandidate.read(MatchCandidate.write(m)) == Right(m))
              ).collect { case (what, false) => s"$n: $what differs" }
          }
        case _ => Vector(s"$n: side refused")
      }
    }
    info(s"cross-source candidates built: $crossSource; within-source pairs refused: $withinSource")
    assert(diffs.isEmpty, diffs.mkString("\n"))
  }

  // ---- v1 regression (BK2 s3, T3; CF2 s9.2 last paragraph) ----------------------------------------

  private lazy val v1Doc: ujson.Value = ujson.read(resourceText(v1Resource))

  private final case class V1Built(
      corpus: Corpus,
      obs: Vector[ExactIdentifierObservation],
      conflicts: Vector[ExactIdentifierConflict]
  ) {
    def side(kind: String, id: String, label: String) = {
      val cs = conflictSet(corpus, obs, conflicts, kind, id)
      val features = if (label == V1) CandidateFeatures.Version else CandidateFeatures.VersionV2
      sideWith(corpus, cs, kind, id, label, features, None, Vector())
    }
  }

  private lazy val v1Built: Map[String, V1Built] =
    v1Doc("corpora").arr.toVector.map { v =>
      val c = corpus(v)
      c.name -> V1Built(c, observations(c).collect { case (_, Right(o)) => o }, conflicts(c))
    }.toMap

  test(
    "v1 regression: under blocking-key-v2 the frozen v1 key sets are unchanged, WV and RA added"
  ) {
    val added = doc("v1Regression")("keySets").arr.toVector.map(x => x("name").str -> x).toMap
    val frozen = v1Doc("keySets").arr.toVector
    assertResult(frozen.size)(added.size)
    var refused = 0
    var rows = 0
    val skipped = Vector.newBuilder[String]
    val diffs = frozen.flatMap { e =>
      val n = e("name").str
      val kind = e("subjectKind").str
      val extra = added.get(n).map(_("addedRowsUnderV2").arr.toVector).getOrElse(fail("no " + n))
      val all = e("levels").arr.toVector ++ extra
      val order =
        if (
          rowOrder(all).toSet == expectedRowOrder(V2, kind).toSet && rowOrder(all).size ==
            expectedRowOrder(V2, kind).size
        ) Vector()
        else Vector(s"$n: v1 rows plus added rows are not the v2 family list")
      val b = bounds(e("params"))
      if (e("params")("maxKeysPerSubject").num.toInt == 0) {
        refused += 1
        order ++ (if (b.isLeft) Vector() else Vector(s"$n: maxKeysPerSubject 0 is not refused"))
      } else
        v1Built(e("corpus").str).side(kind, e("subjectId").str, V2) match {
          case Left(es) =>
            skipped += s"$n (${messages(es)})"
            order
          case Right(s) =>
            val bb = right(b, n)
            order ++ all.flatMap { r =>
              rows += 1
              rowDiffs(s"$n [v2]", s, r, bb)
            }
        }
    }
    val sk = skipped.result()
    info(
      s"frozen v1 key-set entries: ${frozen.size}; rows compared under v2: $rows; refused (OQ-2): " +
        s"$refused; not comparable (core refuses the side, as under v1): ${sk.size}"
    )
    assert(diffs.isEmpty, diffs.mkString("\n"))
  }

  test("v1 regression: every frozen v1 rootKeyText entry has the same root under blocking-key-v2") {
    val diffs = v1Doc("rootKeyText").arr.toVector.flatMap { e =>
      val expect = optStr(e("root"))
      val (f, level, key) = (e("family").str, e("level").num.toInt, e("keyText").str)
      val got = family(f).flatMap(fam => BlockingPolicy.rootKeyText(V2, fam, level, key).toOption)
      if (got == expect) Vector()
      else Vector(s"${e("name").str} ($f, $level, $key): frozen $expect core under v2 $got")
    }
    info(s"frozen v1 rootKeyText entries compared under v2: ${v1Doc("rootKeyText").arr.size}")
    assert(diffs.isEmpty, diffs.mkString("\n"))
  }

  test("v1 regression: frozen v1 candidates under candidate-features-v2 keep every v1 value") {
    // CF2 s9.2 last paragraph: the other 21 MENTION and 18 v1 WORK features equal v1's; v1 corpora
    // carry no venueId and no association, so affiliation.institutionInter and the three
    // venue.name* entries are MISSING_BOTH (OQ-V2-1 reading).
    val changed = Set(
      "affiliation.institutionInter",
      "venue.nameEqual",
      "venue.nameTokenInter",
      "venue.nameTokenUnion"
    )
    var compared = 0
    val skipped = Vector.newBuilder[String]
    val diffs = v1Doc("candidates").arr.toVector.flatMap { e =>
      val n = e("name").str
      val b = v1Built(e("corpus").str)
      val k = e("subjectKind").str
      (b.side(k, e("leftId").str, V2), b.side(k, e("rightId").str, V2)) match {
        case (Right(l), Right(r)) =>
          compared += 1
          val frozen = e("features").arr.toVector
            .filterNot(f => changed.contains(f("name").str))
            .map(f => (f("name").str, f("status").str, f("value").numOpt.map(_.toLong)))
          val added =
            (if (k == "MENTION") Vector("affiliation.institutionInter")
             else Vector("venue.nameEqual", "venue.nameTokenInter", "venue.nameTokenUnion"))
              .map(x => (x, "MISSING_BOTH", None: Option[Long]))
          val want = (frozen ++ added).sortWith((a, c) => utf8Compare(a._1, c._1) < 0)
          CandidateFeatures.compute(l, r) match {
            case Left(es)  => Vector(s"$n: core Left ${messages(es)}")
            case Right(fs) =>
              val got = fs.map(f => (f.name, f.status.wire, f.value))
              if (got.map(_._1) != want.map(_._1)) Vector(s"$n: names ${got.map(_._1)}")
              else got.zip(want).collect { case (g, w) if g != w => s"$n ${g._1}: want $w core $g" }
          }
        case _ =>
          skipped += n
          Vector()
      }
    }
    info(
      s"frozen v1 candidates compared under v2: $compared; not comparable (a side core refuses, " +
        s"as under v1): ${skipped.result().size}"
    )
    assert(diffs.isEmpty, diffs.mkString("\n"))
  }
}
