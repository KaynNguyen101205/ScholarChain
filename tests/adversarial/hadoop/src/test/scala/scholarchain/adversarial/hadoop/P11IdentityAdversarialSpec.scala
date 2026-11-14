package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.text.Normalizer

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.blocking.{BlockingFamily, BlockingPolicy, CandidateFeatures}
import scholarchain.domain._
import scholarchain.hadoop._

import DblpAdversarialSupport._

// Phase 11 slice P1, work order P11-P1-T1: requirement IDs P11-A04 and P11-A10 of record 002
// (revision 1a). CANDIDATE GENERATION ONLY: a blocking key or a feature is not an identity, a match
// or a decision (blocking-key-v1.md, candidate-features-v1.md headers), and nothing here asserts one.
//
// Mentions come from a real local run of DblpPipeline.run (J01) over an in-memory synthetic document.
// Every non-ASCII character in a string literal of this file is written as a backslash-u escape of
// four hex digits, so every code point is visible in review, and P11-A04 asserts the premise itself:
// the exact Cyrillic code points of `Confusable`, their Unicode script, and the NFC and NFD code
// point sequences of `Nfc` and `Nfd`, with the JDK only. Their J01 WorkRecords
// feed CandidateSide.forMention / forWork, then BlockingPolicy.keys and CandidateFeatures.compute.
//
// Expected values are derived by hand from the policy text, never from the code under test:
//   - blocking-key-v1.md section 2 (`bt`, tokens), section 3 (family, given, g1, i1), section 5
//     (FF, coFamilies), section 8 (key layouts and key sets, lines 130-146);
//   - candidate-features-v1.md sections 3 and 4 (catalog entries and their inputs).
// "Positional" is derived from that text: a rule is positional when its definition reads an
// author's position, not only the set of authors or the subject's own fields. In the MENTION
// catalog that is `position.left` and `position.right` ("Inputs: the left mention's `position`",
// candidate-features-v1.md:139-140). In the WORK catalog it is `authors.firstFamilyEqual` (reads
// FF, "the author at `position` 0", candidate-features-v1.md:177 with blocking-key-v1.md:98) and
// `authors.positionalFamilyEqualCount` ("the authors at position p of both works",
// candidate-features-v1.md:180). For keys, every MENTION family (R1, RX, RW) reads the subject's own
// name, its own identifiers, its work's identifiers and coFamilies, which is a set over "every
// entry of authors whose position differs from the mention's" (blocking-key-v1.md:99): none is
// positional. The WORK keys W1YA, W2A, W2AY, W3 and W3T read FF (blocking-key-v1.md:135-137), so
// they are positional by declaration; W1, W1Y and W2 are not.
// Any feature or key outside those sets that changes under a permutation is a finding.
//
// Canonical pair order for CandidateFeatures.compute uses `utf8Less` below (unsigned UTF-8 bytes,
// Utf8Order.scala:31-32 and candidate-features-v1.md:36), not PairOrder.
class P11IdentityAdversarialSpec extends AnyFunSuite {

  private def utf8Less(a: String, b: String): Boolean =
    java.util.Arrays.compareUnsigned(
      a.getBytes(StandardCharsets.UTF_8),
      b.getBytes(StandardCharsets.UTF_8)
    ) < 0

  // ---- names --------------------------------------------------------------------------------------

  private val Latin = "Alexey Ivanov"
  // U+0410 CYRILLIC CAPITAL LETTER A, U+0435 CYRILLIC SMALL LETTER IE (twice), U+0430 CYRILLIC
  // SMALL LETTER A, U+043E CYRILLIC SMALL LETTER O; every other code point is the Latin one.
  private val Confusable = "\u0410l\u0435x\u0435y Iv\u0430n\u043Ev"
  // NFC: U+00E9 and U+00FC precomposed. NFD: e + U+0301 and u + U+0308.
  private val Nfc = "Jos\u00E9 M\u00FCller"
  private val Nfd = "Jose\u0301 Mu\u0308ller"
  private val Co = "Maria Petrova"

  private val Alice = "Alice Anders"
  private val Bob = "Bob Brown"
  private val Carol = "Carol Chen"
  private val Dave = "Dave Dunn"
  private val PermutedTitle = "P11 A10 Permutation Work."

  private val records: Seq[String] = Seq(
    inproceedings("p11/a04/latin", Seq(Latin, Co), "P11 A04 Latin Work.", Some("2021")),
    inproceedings(
      "p11/a04/confusable",
      Seq(Confusable, Co),
      "P11 A04 Confusable Work.",
      Some("2021")
    ),
    inproceedings("p11/a04/latin-again", Seq(Latin, Co), "P11 A04 Repeat Work.", Some("2021")),
    inproceedings("p11/a04/nfc", Seq(Nfc, Co), "P11 A04 NFC Work.", Some("2021")),
    inproceedings("p11/a04/nfd", Seq(Nfd, Co), "P11 A04 NFD Work.", Some("2021")),
    inproceedings("p11/a10/u", Seq(Alice, Bob, Carol), PermutedTitle, Some("2019")),
    inproceedings("p11/a10/u-permuted", Seq(Carol, Alice, Bob), PermutedTitle, Some("2019")),
    inproceedings("p11/a10/v", Seq(Alice, Bob, Dave), "P11 A10 Partner Work.", Some("2018"))
  )

  private lazy val run: Run = {
    val r = runBytes("p11-identity", document(records*), snapshot = "p11-identity-synthetic")
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    r
  }

  private lazy val works: Map[String, WorkRecord] =
    published(run, JobNames.Extract, ExtractOutputs.Works).map { l =>
      val w = WorkRecord.read(l).fold(e => fail(e.mkString("; ") + ": " + l), identity)
      w.sourceRecordId -> w
    }.toMap

  private def work(key: String): WorkRecord = works.getOrElse(key, fail("no work " + key))

  private val Producer = "p11-test-engineer"

  private def right[A](e: Either[Vector[ValidationError], A]): A =
    e.fold(errors => fail(errors.mkString("; ")), identity)

  private def mentionSide(w: WorkRecord, position: Int): CandidateSide =
    right(CandidateSide.forMention(w, position, Vector.empty, Vector.empty, Producer, run.runId))

  private def workSide(w: WorkRecord): CandidateSide =
    right(CandidateSide.forWork(w, Vector.empty, Vector.empty, Producer, run.runId))

  private def position(w: WorkRecord, raw: String): Int =
    w.authors.find(_.rawName == raw).map(_.position).getOrElse(fail(raw + " not in " + w.workId))

  /** Every key of every level of every family of the side's kind, by (family, level). */
  private def keySets(side: CandidateSide): Map[(String, Int), Vector[String]] =
    BlockingFamily
      .forKind(side.subjectKind)
      .flatMap(f =>
        BlockingPolicy.levels(f).map(l => (f.wire, l) -> right(BlockingPolicy.keys(side, f, l)))
      )
      .toMap

  private def allKeys(side: CandidateSide): Set[String] = keySets(side).values.flatten.toSet

  // ---- P11-A04 ------------------------------------------------------------------------------------

  test("P11-A04 Latin and Cyrillic look-alike names: distinct normalizedName, mentionId and keys") {
    // Fixture properties, checked with the JDK only, written as code point numbers.
    def cps(s: String): Vector[Int] = s.codePoints.toArray.toVector
    assert(Latin != Confusable)
    assertResult(Latin.length)(Confusable.length)
    // Confusable differs from Latin at exactly these indices, by exactly these Cyrillic letters,
    // in place of exactly these Latin letters; every other code point is equal.
    val cyrillic = Map(0 -> 0x0410, 2 -> 0x0435, 4 -> 0x0435, 9 -> 0x0430, 11 -> 0x043e)
    val replaced =
      Map(0 -> 'A'.toInt, 2 -> 'e'.toInt, 4 -> 'e'.toInt, 9 -> 'a'.toInt, 11 -> 'o'.toInt)
    val (lc, cc) = (cps(Latin), cps(Confusable))
    assertResult(lc.size)(cc.size)
    assertResult(cyrillic)(lc.indices.filter(i => lc(i) != cc(i)).map(i => i -> cc(i)).toMap)
    assertResult(replaced)(cyrillic.keys.map(i => i -> lc(i)).toMap)
    cyrillic.values.foreach { cp =>
      assertResult(Character.UnicodeScript.CYRILLIC, Integer.toHexString(cp))(
        Character.UnicodeScript.of(cp)
      )
    }
    cc.indices.filterNot(cyrillic.contains).filter(i => Character.isLetter(cc(i))).foreach { i =>
      assertResult(Character.UnicodeScript.LATIN, i)(Character.UnicodeScript.of(cc(i)))
    }
    // Nfc holds the precomposed U+00E9 and U+00FC; Nfd holds e + U+0301 and u + U+0308.
    assertResult(cps("Jos") ++ Vector(0x00e9) ++ cps(" M") ++ Vector(0x00fc) ++ cps("ller"))(
      cps(Nfc)
    )
    assertResult(
      cps("Jose") ++ Vector(0x0301) ++ cps(" Mu") ++ Vector(0x0308) ++ cps("ller")
    )(cps(Nfd))
    assert(
      !java.util.Arrays.equals(
        Nfc.getBytes(StandardCharsets.UTF_8),
        Nfd.getBytes(StandardCharsets.UTF_8)
      )
    )
    assert(Nfc != Nfd)
    assertResult(Nfc)(Normalizer.normalize(Nfd, Normalizer.Form.NFC))

    val latin = work("p11/a04/latin")
    val confusable = work("p11/a04/confusable")
    val again = work("p11/a04/latin-again")
    val nfc = work("p11/a04/nfc")
    val nfd = work("p11/a04/nfd")
    // J01 keeps rawName exact (DblpFieldAssembly R2; JOBS J01).
    assertResult(Latin)(latin.authors(0).rawName)
    assertResult(Confusable)(confusable.authors(0).rawName)
    assertResult(Nfd)(nfd.authors(0).rawName)

    // normalizedName = folded(rawName): NFC, whitespace collapse, toLowerCase(Locale.ROOT), NFC
    // (blocking-key-v1.md:33). By hand: U+0410 lowers to U+0430; I lowers to i.
    val latinFolded = "alexey ivanov"
    val confusableFolded = "\u0430l\u0435x\u0435y iv\u0430n\u043Ev"
    val josefFolded = "jos\u00E9 m\u00FCller"
    assertResult(latinFolded)(latin.authors(0).normalizedName)
    assertResult(confusableFolded)(confusable.authors(0).normalizedName)
    assertResult(latinFolded)(again.authors(0).normalizedName)
    assertResult(josefFolded)(nfc.authors(0).normalizedName)
    assertResult(josefFolded)(nfd.authors(0).normalizedName)

    // Keys by hand (blocking-key-v1.md sections 2, 3, 5 and 8). bt deletes no Cyrillic letter: U+0430,
    // U+0435 and U+043E have no canonical decomposition and are letters (Ll), so the family token
    // keeps them. For the NFC/NFD name, bt applies NFD, deletes the Mn marks and recomposes, giving
    // "jose muller". The only coauthor is Maria Petrova, so coFamilies = {petrova}. No J03 value
    // is given, so RX and RW are empty.
    val iv = "iv\u0430n\u043Ev"
    val al = "\u0430l\u0435x\u0435y"
    val expectedLatin =
      Set("R1|ivanov|a", "R1F|ivanov|alexey", "R1C|ivanov|alexey|petrova")
    val expectedConfusable =
      Set("R1|" + iv + "|\u0430", "R1F|" + iv + "|" + al, "R1C|" + iv + "|" + al + "|petrova")
    val expectedJosef = Set("R1|muller|j", "R1F|muller|jose", "R1C|muller|jose|petrova")

    val kLatin = allKeys(mentionSide(latin, 0))
    val kConfusable = allKeys(mentionSide(confusable, 0))
    val kAgain = allKeys(mentionSide(again, 0))
    val kNfc = allKeys(mentionSide(nfc, 0))
    val kNfd = allKeys(mentionSide(nfd, 0))
    assertResult(expectedLatin)(kLatin)
    assertResult(expectedConfusable)(kConfusable)
    // The confusable pair shares no key at any level.
    assertResult(Set.empty)(kLatin.intersect(kConfusable))
    // Positive control, same test: a byte-identical name and a canonically equivalent (NFD) name
    // give equal keys, so a key derivation that returned unique values would fail here.
    assertResult(kLatin)(kAgain)
    assertResult(expectedJosef)(kNfc)
    assertResult(kNfc)(kNfd)

    // Mention IDs: mnt1:H(workId, position, rawName) (StableIds.scala:11). The J01 IDs differ; and
    // with work and position held fixed, the confusable raw name alone still gives another ID.
    assert(latin.authors(0).mentionId != confusable.authors(0).mentionId)
    val swapped = right(StableIds.mentionId(latin.workId, 0, Confusable))
    assert(swapped != latin.authors(0).mentionId)
    measure(s"p11-a04 latin=$kLatin confusable=$kConfusable nfc=$kNfc nfd=$kNfd")
  }

  // ---- P11-A10 ------------------------------------------------------------------------------------

  private val PositionalMention = Set("position.left", "position.right")
  private val PositionalWork = Set("authors.firstFamilyEqual", "authors.positionalFamilyEqualCount")

  /** Features seen from the subject `ownLeft` side: when the subject of interest is the right side,
    * every Left/Right name and MISSING_LEFT/MISSING_RIGHT status is swapped back.
    */
  private def oriented(
      fs: Vector[CandidateFeature],
      subjectIsLeft: Boolean
  ): Map[String, String] = {
    def swapName(n: String): String =
      if (n.endsWith("Left")) n.stripSuffix("Left") + "Right"
      else if (n.endsWith("Right")) n.stripSuffix("Right") + "Left"
      else if (n.endsWith(".left")) n.stripSuffix(".left") + ".right"
      else if (n.endsWith(".right")) n.stripSuffix(".right") + ".left"
      else n
    def swapStatus(s: String): String = s match {
      case "MISSING_LEFT"  => "MISSING_RIGHT"
      case "MISSING_RIGHT" => "MISSING_LEFT"
      case other           => other
    }
    fs.map { f =>
      val name = if (subjectIsLeft) f.name else swapName(f.name)
      val status = if (subjectIsLeft) f.status.wire else swapStatus(f.status.wire)
      name -> (status + ":" + f.value.map(_.toString).getOrElse("-"))
    }.toMap
  }

  /** Features of the pair (x, y), seen with x as the "left" subject. */
  private def features(x: CandidateSide, y: CandidateSide): Map[String, String] =
    if (utf8Less(x.subjectId, y.subjectId)) oriented(right(CandidateFeatures.compute(x, y)), true)
    else oriented(right(CandidateFeatures.compute(y, x)), false)

  test(
    "P11-A10 reordered authors: fallback ID changes; mention keys and non-positional features do not"
  ) {
    val u = work("p11/a10/u")
    val p = work("p11/a10/u-permuted")
    val v = work("p11/a10/v")
    // The permutation: same title, year and name multiset, another sequence.
    assertResult(u.normalizedTitle)(p.normalizedTitle)
    assertResult(u.year)(p.year)
    assertResult(u.authors.map(_.normalizedName).sorted)(p.authors.map(_.normalizedName).sorted)
    assert(u.authors.map(_.normalizedName) != p.authors.map(_.normalizedName))

    // Premise: the fallback work ID hashes the author sequence in order (StableIds.scala:9-10,
    // "author 0, ..."). Already covered at contract level by IndependentIdVectorSpec.scala:116; it
    // is restated here only as the premise of this fixture.
    def fallback(w: WorkRecord): WorkId =
      right(
        StableIds.workIdFallback(
          SourceType.Dblp,
          w.normalizedTitle,
          w.year,
          w.authors.map(_.normalizedName)
        )
      )
    assert(fallback(u) != fallback(p))

    // Per-mention keys: equal for each name, wherever it sits.
    val alicePattern = Set(
      "R1|anders|a",
      "R1F|anders|alice",
      "R1C|anders|alice|brown",
      "R1C|anders|alice|chen"
    )
    assertResult(alicePattern)(allKeys(mentionSide(u, position(u, Alice))))
    Vector(Alice, Bob, Carol).foreach { name =>
      assertResult(keySets(mentionSide(u, position(u, name))), name)(
        keySets(mentionSide(p, position(p, name)))
      )
    }
    // Mention IDs do change, because position is an ID input (StableIds.scala:11).
    assert(u.authors(0).mentionId != p.authors(position(p, Alice)).mentionId)

    // Work keys, positive control: W1 does not read FF; W3 does (FF = anders in u, chen in p).
    val ku = keySets(workSide(u))
    val kp = keySets(workSide(p))
    assertResult(Vector("W1|p11 a10 permutation work"))(ku(("W1", 0)))
    assertResult(ku(("W1", 0)))(kp(("W1", 0)))
    assertResult(ku(("W1", 1)))(kp(("W1", 1)))
    assertResult(ku(("W2", 0)))(kp(("W2", 0)))
    assertResult(Vector("W3|anders|2019"))(ku(("W3", 0)))
    assertResult(Vector("W3|chen|2019"))(kp(("W3", 0)))

    // MENTION pair features: each name of u (and of p) against each mention of v.
    var positionalChanged = 0
    for {
      name <- Vector(Alice, Bob, Carol)
      y <- v.authors.indices
    } {
      val fu = features(mentionSide(u, position(u, name)), mentionSide(v, y))
      val fp = features(mentionSide(p, position(p, name)), mentionSide(v, y))
      assertResult(CandidateFeatures.mentionCatalog.map(_.name).toSet, name)(fu.keySet)
      val clue = s"$name against v position $y"
      assertResult(fu -- PositionalMention, clue)(fp -- PositionalMention)
      if (PositionalMention.exists(k => fu(k) != fp(k))) positionalChanged += 1
    }
    // Every name moved (positions 0, 1, 2 become 1, 2, 0), so all nine pairs see their own
    // position change.
    assertResult(9)(positionalChanged)
    // Hand values for Alice(u) against Alice(v): CK(u) = {brown|b, chen|c}, CK(v) = {brown|b,
    // dunn|d}: inter 1, union 3; team sizes 3 and 3; own position 0 in u, 1 in p.
    val aliceU = features(mentionSide(u, 0), mentionSide(v, 0))
    val aliceP = features(mentionSide(p, position(p, Alice)), mentionSide(v, 0))
    assertResult("PRESENT:1")(aliceU("coauthor.keyInter"))
    assertResult("PRESENT:3")(aliceU("coauthor.keyUnion"))
    assertResult("PRESENT:1")(aliceU("name.foldedEqual"))
    assertResult("PRESENT:0")(aliceU("position.left"))
    assertResult("PRESENT:1")(aliceP("position.left"))

    // WORK pair features: u and p against v.
    val wu = features(workSide(u), workSide(v))
    val wp = features(workSide(p), workSide(v))
    assertResult(CandidateFeatures.workCatalog.map(_.name).toSet)(wu.keySet)
    assertResult(wu -- PositionalWork)(wp -- PositionalWork)
    // By hand: FF(u) = anders = FF(v); FF(p) = chen. Positions 0 and 1 agree between u and v
    // (anders, brown), none between p and v.
    assertResult("PRESENT:1")(wu("authors.firstFamilyEqual"))
    assertResult("PRESENT:0")(wp("authors.firstFamilyEqual"))
    assertResult("PRESENT:2")(wu("authors.positionalFamilyEqualCount"))
    assertResult("PRESENT:0")(wp("authors.positionalFamilyEqualCount"))
    measure(s"p11-a10 mentionPairs=9 workPair u=$wu p=$wp")
  }
}
