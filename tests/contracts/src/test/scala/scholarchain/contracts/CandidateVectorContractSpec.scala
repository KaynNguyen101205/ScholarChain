package scholarchain.contracts

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.Normalizer

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.blocking._
import scholarchain.domain._

import CandidateCorpus._
import ContractSupport._

// Work order 4E-TEST-CONTRACTS-B (step 2b, part B, of next-slice-4e/15). Build variant:
// contractTests, Scala 3, against `core` only; core212 is not tested here.
//
// Core's blocking-key-v1 and candidate-features-v1 code is checked against the frozen independent
// vectors contracts/candidate-vectors.independent.json, written by
// tests/contracts/tools/candidate_expected.py (python3 -I -B, standard library) from the frozen
// policy documents only, before core existed. The vectors are never regenerated to match core. A
// failing test here is a disagreement: core (domain-engineer), the policy
// (entity-resolution-engineer) or the script (test-engineer). It is left in place and reported.
//
// The blocking-key-v1 section 2 harness obligation is implemented here, on the JDK: every recorded
// General Category and canonical decomposition is asserted against Character.getType and
// java.text.Normalizer, and the code points of every vector input are derived here and must be in
// the recorded set. Nothing is skipped or filtered.
class CandidateVectorContractSpec extends AnyFunSuite {

  private val doc: ujson.Value =
    ujson.read(resourceText("contracts/candidate-vectors.independent.json"))

  private def section(n: String): Vector[ujson.Value] = doc(n).arr.toVector
  private def strs(v: ujson.Value): Vector[String] = v.arr.toVector.map(_.str)

  private val corpora: Map[String, Corpus] =
    section("corpora").map(corpus).map(c => c.name -> c).toMap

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

  /** The inputs of every vector entry, as the harness derives them, never as the script lists. */
  private def entryInputs: Vector[(String, Set[Int], Vector[String])] = {
    def of(sec: String, f: ujson.Value => Vector[String]) =
      section(sec).map(e => (sec + "/" + e("name").str, recorded(e), f(e)))
    of("text", e => Vector(e("input").str)) ++
      of("names", e => Vector(e("normalizedName").str)) ++
      of("titles", e => Vector(e("normalizedTitle").str)) ++
      of(
        "keySets",
        e => corpora(e("corpus").str).strings(e("subjectKind").str, e("subjectId").str)
      ) ++
      of(
        "candidates",
        e => {
          val c = corpora(e("corpus").str)
          val k = e("subjectKind").str
          c.strings(k, e("leftId").str) ++ c.strings(k, e("rightId").str)
        }
      ) ++
      of("rootKeyText", e => Vector(e("keyText").str))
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

  test("BK s2 harness: every recorded General Category and NFD equals the JDK's") {
    assert(table.nonEmpty)
    val diffs = table.toVector.sortBy(_._1).flatMap { case (cp, (gc, d)) =>
      val jdkGc = gcOf(cp)
      val jdkNfd = cps(nfd(str(cp)))
      val a = if (gc != jdkGc) Vector(s"U+${hex(cp)} gc reference=$gc jdk=$jdkGc") else Vector()
      val b =
        if (d != jdkNfd)
          Vector(
            s"U+${hex(cp)} nfd reference=${d.map(hex)} jdk=${jdkNfd.map(hex)}"
          )
        else Vector()
      a ++ b
    }
    assert(diffs.isEmpty, diffs.mkString("\n"))
    // core's own accessors agree with the JDK on the same code points
    table.keys.foreach { cp =>
      assertResult(gcOf(cp), hex(cp))(BlockingText.categoryCode(cp))
      assertResult(cps(nfd(str(cp))), hex(cp))(BlockingText.canonicalDecomposition(cp))
    }
    info(s"unicode code points checked against the JDK: ${table.size}")
  }

  test("BK s2 harness: the recorded set holds every code point the JDK derives for every input") {
    val missing = entryInputs.flatMap { case (name, rec, inputs) =>
      val need = inputs.flatMap(derived).toSet
      val notInEntry = need -- rec
      val notInTable = need -- table.keySet
      val empty = if (need.nonEmpty && rec.isEmpty) Vector(s"$name: empty record") else Vector()
      empty ++
        notInEntry.toVector.sorted.map(cp => s"$name: U+${hex(cp)} not recorded for the entry") ++
        notInTable.toVector.sorted.map(cp => s"$name: U+${hex(cp)} not in the table")
    }
    assert(missing.isEmpty, missing.take(50).mkString("\n"))
    val all = entryInputs.flatMap(_._3).flatMap(derived).toSet
    info(s"vector inputs: ${entryInputs.size}; distinct derived code points: ${all.size}")
  }

  // ---- policy sections 2 to 4: text, names, titles ---------------------------------------------

  test("BK s2: bt and tokens equal the vectors") {
    section("text").foreach { e =>
      val in = e("input").str
      assertResult(e("bt").str, e("name").str)(BlockingText.bt(in))
      assertResult(strs(e("tokens")), e("name").str)(BlockingText.tokens(in))
    }
  }

  test("BK s3: family, given, g1, i1, initials and the name token list equal the vectors") {
    section("names").foreach { e =>
      val n = e("name").str
      val np = BlockingText.name(e("normalizedName").str)
      assertResult(optStr(e("family")), n)(np.family)
      assertResult(strs(e("given")), n)(np.givenTokens)
      assertResult(optStr(e("g1")), n)(np.g1)
      assertResult(optStr(e("i1")), n)(np.i1)
      assertResult(strs(e("initials")), n)(np.initials)
      assertResult(strs(e("nameTokens")), n)(np.tokens)
      assertResult(e("bt").str, n)(BlockingText.bt(e("normalizedName").str))
      assertResult(e("familyCodePoints").numOpt.map(_.toInt), n)(
        np.family.map(BlockingText.codePointLength)
      )
    }
  }

  test("BK s4: title tokens, significant tokens, T, S and s1 equal the vectors") {
    section("titles").foreach { e =>
      val n = e("name").str
      val tp = BlockingText.title(e("normalizedTitle").str)
      assertResult(strs(e("titleTokens")), n)(tp.tokens)
      assertResult(strs(e("significant")), n)(tp.significant)
      assertResult(optStr(e("T")), n)(tp.t)
      assertResult(optStr(e("S")), n)(tp.s)
      assertResult(optStr(e("s1")), n)(tp.s1)
      assertResult(strs(e("TT")), n)(tp.tokens.distinct.sortWith((a, b) => utf8Compare(a, b) < 0))
    }
    assertResult(strs(doc("stopwords")))(BlockingText.Stopwords)
  }

  // ---- sides from the corpora ------------------------------------------------------------------

  private final case class Built(
      corpus: Corpus,
      obsResults: Vector[(Obs, Either[Vector[ValidationError], ExactIdentifierObservation])],
      conflicts: Vector[ExactIdentifierConflict],
      idMap: Map[String, String]
  ) {
    val obs: Vector[ExactIdentifierObservation] = obsResults.collect { case (_, Right(o)) => o }
    def conflictSet(kind: String, id: String): Vector[ExactConflictId] =
      CandidateCorpus.conflictSet(corpus, obs, conflicts, kind, id)
    def side(kind: String, id: String): Either[Vector[ValidationError], CandidateSide] =
      CandidateCorpus.side(corpus, conflictSet(kind, id), kind, id)
  }

  private lazy val built: Map[String, Built] = corpora.map { case (n, c) =>
    val cs = conflicts(c)
    n -> Built(c, observations(c), cs, conflictIdOf(c, cs))
  }

  private def sideOf(corpus: String, kind: String, id: String) = built(corpus).side(kind, id)

  private def subjectsOf(c: Corpus): Vector[(String, String)] =
    c.works.flatMap(w => ("WORK", w.workId) +: w.authors.map(a => ("MENTION", a.mentionId)))

  /** The subjects whose side core refuses. Each is reported by the two tests below and named by
    * every comparison that cannot run for it; nothing is dropped silently.
    */
  private lazy val unbuildable: Set[(String, String)] =
    built.values.toVector.flatMap { b =>
      subjectsOf(b.corpus).collect {
        case (k, id) if b.side(k, id).isLeft => (b.corpus.name, id)
      }
    }.toSet

  test("every corpus observation is a core J03 observation (vector inputs, owner test-engineer)") {
    val problems = built.values.toVector.flatMap(b =>
      b.obsResults.collect { case (o, Left(es)) => s"${b.corpus.name} $o: ${messages(es)}" }
    )
    assert(problems.isEmpty, problems.mkString("\n"))
  }

  test("every corpus subject has a candidate-side-v1 that core accepts (owner test-engineer)") {
    val problems = built.values.toVector.flatMap { b =>
      subjectsOf(b.corpus).flatMap { case (k, id) =>
        b.side(k, id) match {
          case Right(_) => Vector()
          case Left(es) => Vector(s"${b.corpus.name} $k $id: ${messages(es)}")
        }
      }
    }
    assert(problems.isEmpty, problems.mkString("\n"))
  }

  /** Runs `f` on the two sides, or names the entry as not comparable. */
  private def withSides(e: ujson.Value)(
      f: (CandidateSide, CandidateSide) => Vector[String]
  ): Either[String, Vector[String]] = {
    val c = e("corpus").str
    val k = e("subjectKind").str
    (sideOf(c, k, e("leftId").str), sideOf(c, k, e("rightId").str)) match {
      case (Right(l), Right(r)) => Right(f(l, r))
      case _                    => Left(e("name").str)
    }
  }

  private def report(name: String, results: Vector[Either[String, Vector[String]]]): Unit = {
    val skipped = results.collect { case Left(n) => n }
    val diffs = results.collect { case Right(d) => d }.flatten
    info(
      s"$name: compared ${results.size - skipped.size}, not comparable ${skipped.size}" +
        (if (skipped.isEmpty) "" else skipped.mkString(" (", ", ", ")"))
    )
    assert(diffs.isEmpty, diffs.mkString("\n"))
  }

  // ---- policy sections 8 and 11: keys and outcomes ----------------------------------------------

  private def family(wire: String): BlockingFamily = rightE(BlockingFamily.parse(wire))

  test("BK s8, s11: every key set and outcome equals the vectors (OQ-2: 0 is refused)") {
    var refused = 0
    var rows = 0
    val results = section("keySets").map { e =>
      val n = e("name").str
      val p = e("params")
      val bounds = BlockingKeyBounds.create(
        p("maxKeysPerSubject").num.toInt,
        p("maxKeyBytes").num.toInt,
        p("blockingMaxContextKeysPerMention").num.toInt
      )
      if (p("maxKeysPerSubject").num.toInt == 0) {
        // Orchestrator ruling on OQ-2: 0 is outside the admitted domain (12 s6). Core refuses
        // it, so these vectors' keys are not compared.
        refused += 1
        Right(bounds match {
          case Left(es) if es.exists(_.path == "maxKeysPerSubject") => Vector()
          case other => Vector(s"$n: maxKeysPerSubject 0 is not refused: $other")
        })
      } else
        sideOf(e("corpus").str, e("subjectKind").str, e("subjectId").str) match {
          case Left(_)  => Left(n)
          case Right(s) =>
            val b = right(bounds, n)
            Right(e("levels").arr.toVector.flatMap { r =>
              rows += 1
              val f = family(r("family").str)
              val level = r("level").num.toInt
              val clue = s"$n ${f.wire}/$level"
              val want = strs(r("keys"))
              val keys = BlockingPolicy.keys(s, f, level)
              val k =
                if (keys == Right(want)) Vector()
                else Vector(s"$clue keys: vector $want core $keys")
              val o = BlockingPolicy.evaluate(s, f, level, b) match {
                case Right(KeyResult.Keys(ks)) =>
                  if (r("membership").bool && ks == want) Vector()
                  else
                    Vector(s"$clue: core membership $ks, vector ${r("outcome")} ${r("keyCount")}")
                case Right(KeyResult.NoBlock(out, count)) =>
                  if (
                    !r("membership").bool && r("outcome").str == out.wire &&
                    r("keyCount").num.toLong == count
                  ) Vector()
                  else
                    Vector(
                      s"$clue: core ${out.wire} $count, vector ${r("outcome")} ${r("keyCount")}"
                    )
                case Left(es) => Vector(s"$clue: core Left ${messages(es)}")
              }
              k ++ o
            })
        }
    }
    info(s"key-set rows compared: $rows; entries refused under OQ-2: $refused")
    assertResult(4, "the four max-keys-per-subject-zero entries")(refused)
    report("keySets", results)
  }

  test("BK s11: every evaluation parameter below 1 is refused (no default, 12 s6)") {
    assert(BlockingKeyBounds.create(0, 1, 1).isLeft)
    assert(BlockingKeyBounds.create(1, 0, 1).isLeft)
    assert(BlockingKeyBounds.create(1, 1, 0).isLeft)
    assert(BlockingKeyBounds.create(-1, 1, 1).isLeft)
    assert(BlockingKeyBounds.create(1, 1, 1).isRight)
  }

  // ---- policy section 10: rootKeyText -----------------------------------------------------------

  test("BK s10: rootKeyText equals the vectors, value and no value") {
    val diffs = section("rootKeyText").flatMap { e =>
      val expect = optStr(e("root"))
      val got = BlockingFamily.fromWire(e("family").str) match {
        case None    => None
        case Some(f) =>
          BlockingPolicy.rootKeyText(f, e("level").num.toInt, e("keyText").str).toOption
      }
      if (got == expect) Vector()
      else
        Vector(
          s"${e("name").str} (${e("family").str}, ${e("level")}, ${e("keyText")}): vector $expect core $got"
        )
    }
    info(s"rootKeyText entries compared: ${section("rootKeyText").size}")
    assert(diffs.isEmpty, diffs.mkString("\n"))
  }

  // ---- candidate-features-v1 ----------------------------------------------------------------------

  private def featureTuples(fs: Vector[CandidateFeature]): Vector[(String, String, Option[Long])] =
    fs.map(f => (f.name, f.status.wire, f.value))

  private def vectorTuples(e: ujson.Value): Vector[(String, String, Option[Long])] =
    e("features").arr.toVector.map(f =>
      (f("name").str, f("status").str, f("value").numOpt.map(_.toLong))
    )

  private def featureDiffs(
      n: String,
      got: Vector[(String, String, Option[Long])],
      e: ujson.Value
  ): Vector[String] = {
    val want = vectorTuples(e)
    if (got.map(_._1) != want.map(_._1)) Vector(s"$n: feature names differ")
    else
      got.zip(want).collect {
        case (g, w) if g != w => s"$n ${g._1}: vector ${w._2} ${w._3} core ${g._2} ${g._3}"
      }
  }

  test("CF s3, s4: every feature of every candidate equals the vectors") {
    report(
      "features",
      section("candidates").map { e =>
        withSides(e) { (l, r) =>
          CandidateFeatures.compute(l, r) match {
            case Right(fs) => featureDiffs(e("name").str, featureTuples(fs), e)
            case Left(es)  => Vector(s"${e("name").str}: core Left ${messages(es)}")
          }
        }
      }
    )
  }

  test("CF s1: kinds and allowed statuses of the catalog equal the vectors") {
    Vector("MENTION", "WORK").foreach { k =>
      val want = doc("catalog")(k).arr.toVector.map(x =>
        (x("name").str, x("kind").str, strs(x("allowedStatuses")).toSet)
      )
      val got = CandidateFeatures
        .catalog(kindOf(k))
        .map(s => (s.name, s.kind.wire, s.allowed.map(_.wire).toSet))
      assertResult(want, k)(got)
    }
  }

  test("CF s2.7, s6: exactGroupIds and exactConflictIds equal the vectors (conflicts via core)") {
    report(
      "citations",
      section("candidates").map { e =>
        val n = e("name").str
        val b = built(e("corpus").str)
        withSides(e) { (l, r) =>
          val groups = CandidateFeatures.exactGroupIds(l, r).map(_.map(_.value))
          val g =
            if (groups == Right(strs(e("exactGroupIds")))) Vector()
            else Vector(s"$n groups: vector ${strs(e("exactGroupIds"))} core $groups")
          val want =
            strs(e("exactConflictIds")).map(b.idMap).sortWith((a, c) => utf8Compare(a, c) < 0)
          val got = CandidateFeatures.exactConflictIds(l, r).map(_.value)
          g ++ (if (got == want) Vector() else Vector(s"$n conflicts: vector $want core $got"))
        }
      }
    )
  }

  test(
    "CF and C1: MatchCandidate.fromSides carries the vectors' features, groups, conflicts and mc1"
  ) {
    report(
      "fromSides",
      section("candidates").map { e =>
        val n = e("name").str
        val k = e("subjectKind").str
        withSides(e) { (l, r) =>
          val block = right(
            StableIds.candidateBlockId(
              BlockingPolicy.Version,
              kindOf(k),
              if (k == "WORK") BlockingFamily.W1 else BlockingFamily.R1,
              0,
              if (k == "WORK") "W1|x" else "R1|x|_"
            )
          )
          // given in reverse order: fromSides puts them in PairOrder
          MatchCandidate.fromSides(r, l, Vector(block), 32, producer, CandidateCorpus.run) match {
            case Left(es) => Vector(s"$n: core Left ${messages(es)}")
            case Right(m) =>
              val checks = Vector(
                "leftId" -> (m.leftId == e("leftId").str),
                "rightId" -> (m.rightId == e("rightId").str),
                "mc1" -> (m.candidateId.value == e("mc1")("id").str),
                "groups" -> (m.exactGroupIds.map(_.value) == strs(e("exactGroupIds"))),
                "left" -> (m.left == sourceRef(e("left"))),
                "right" -> (m.right == sourceRef(e("right"))),
                "roundTrip" -> (MatchCandidate.read(MatchCandidate.write(m)) == Right(m))
              ).collect { case (what, false) => s"$n: $what differs" }
              checks ++ featureDiffs(n, featureTuples(m.features), e)
          }
        }
      }
    )
  }

  test("not comparable candidates are exactly those that involve a subject core refuses") {
    val involved = section("candidates").filter { e =>
      val c = e("corpus").str
      unbuildable.contains((c, e("leftId").str)) || unbuildable.contains((c, e("rightId").str))
    }
    info(
      s"subjects refused: ${unbuildable.size} ${unbuildable.toVector.sorted.mkString(", ")}; " +
        s"candidates involving them: ${involved.map(_("name").str).mkString(", ")}"
    )
    section("candidates").foreach { e =>
      assertResult(!involved.contains(e), e("name").str)(withSides(e)((_, _) => Vector()).isRight)
    }
  }

  // ---- cbk1 and mc1 (12 s4; orchestrator ruling on OQ-1) ------------------------------------------

  private def sha256Hex(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).map(b => f"${b & 0xff}%02x").mkString

  private def frame(fields: Vector[String]): Array[Byte] =
    fields.flatMap { f =>
      val b = f.getBytes(StandardCharsets.UTF_8)
      (b.length.toString + ":").getBytes(StandardCharsets.UTF_8) ++ b ++ ",".getBytes(
        StandardCharsets.UTF_8
      )
    }.toArray

  private def checkFraming(v: ujson.Value): Unit = {
    val pre = frame(Vector(v("tag").str, v("schemeVersion").str) ++ strs(v("fields")))
    assertResult(v("preimageHex").str)(pre.map(b => f"${b & 0xff}%02x").mkString)
    assertResult(v("sha256").str)(sha256Hex(pre))
    assertResult(v("prefix").str + ":" + v("sha256").str.take(32))(v("id").str)
  }

  private def cbk1(v: ujson.Value): String = {
    val f = strs(v("fields"))
    right(
      StableIds.candidateBlockId(f(0), kindOf(f(1)), family(f(2)), f(3).toInt, f(4)),
      v("name").str
    ).value
  }

  test(
    "cbk1: every block ID and root block ID equals the vectors (tag scholarchain.candidate-block)"
  ) {
    val vs = section("ids").filter(_("prefix").str == "cbk1")
    assert(vs.nonEmpty)
    vs.foreach { v =>
      checkFraming(v)
      assertResult(doc("idFraming")("cbk1")("tag").str)(v("tag").str)
      assertResult(v("id").str, v("name").str)(cbk1(v))
      v.obj.get("rootBlockId").foreach { r =>
        checkFraming(r)
        assertResult(r("id").str, v("name").str)(cbk1(r))
      }
    }
  }

  test("mc1: every candidate ID equals the vectors (tag scholarchain.match-candidate)") {
    val byName = section("candidates").map(e => e("name").str -> e).toMap
    val vs = section("ids").filter(_("prefix").str == "mc1")
    assertResult(byName.size)(vs.size)
    vs.foreach { v =>
      checkFraming(v)
      val e = byName(v("name").str)
      val f = strs(v("fields"))
      val id = right(
        StableIds.matchCandidateId(
          kindOf(f(0)),
          f(1),
          f(2),
          sourceRef(e("left")),
          sourceRef(e("right")),
          f(7),
          f(8)
        )
      )
      assertResult(v("id").str, v("name").str)(id.value)
    }
  }

  test("frozen inputs: the vector file and the two policy documents are the frozen ones") {
    assertResult("4E-TEST-CONTRACTS-A")(doc("workOrder").str)
    assertResult(
      Map(
        "modules/entity-resolution/policy/blocking-key-v1.md" ->
          "3699513d86b59a78b605ae6eec165abfd163099119e92b8c90a3384355b524ad",
        "modules/entity-resolution/policy/candidate-features-v1.md" ->
          "6069a14b01719c09ca5fcf83abf8c6420af2062f6a24033639a33e9f609200ca"
      )
    )(doc("frozenPolicySha256").obj.map { case (k, v) => k -> v.str }.toMap)
    assertResult(
      "a6ea13be32889eec7cd7647003530818b0d095cd9d6b974a3bead4755869baa0",
      "the vector file is the part-A file as repaired by 4E-TEST-CONTRACTS-R1"
    )(
      sha256Hex(
        resourceText("contracts/candidate-vectors.independent.json").getBytes(
          StandardCharsets.UTF_8
        )
      )
    )
  }
}
