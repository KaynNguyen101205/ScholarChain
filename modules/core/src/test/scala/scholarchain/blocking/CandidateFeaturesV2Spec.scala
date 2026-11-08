package scholarchain.blocking

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._

import SideBuilders._
import SideBuildersV2._

/** `candidate-features-v2` (ACCEPTED by human order phase-5a/68, SHA-256 38ff0bb9...7fd8, work
  * order 5A-DOM-1), checked by hand against the policy text: the closed v2 catalogs (sections 3 and
  * 4), the venue features F1 to F10 (9.1), `affiliation.institutionInter` A1 to A6 (9.2), the
  * unchanged v1 entries, and the label pairs (10). Candidate generation only; not identity, not a
  * match: no feature is a score, and venue or affiliation disagreement or absence is never negative
  * evidence.
  *
  * Shared test source for the `core` and `core212` variants.
  */
class CandidateFeaturesV2Spec extends AnyFunSuite {
  import Fixtures.ok

  private def table(fs: Vector[CandidateFeature]): Vector[(String, String, Option[Long])] =
    fs.map(f => (f.name, f.status.wire, f.value))

  private val P = "PRESENT"
  private val NA = "NOT_APPLICABLE"
  private val ML = "MISSING_LEFT"
  private val MR = "MISSING_RIGHT"
  private val MB = "MISSING_BOTH"
  private val bySide = Vector(ML, MR, MB, P)

  private val d = dblp("journals/synthetic/F1")
  private val o = openAlex("W9200000001")
  private val title = "a fast aligner for short reads"

  test("v2 catalogs: 22 MENTION and 21 WORK entries in name order; the v1 catalogs unchanged") {
    val m = CandidateFeatures.mentionCatalogV2
    val w = CandidateFeatures.workCatalogV2
    assertResult(22)(m.size)
    assertResult(21)(w.size)
    assert(UnsignedUtf8.isStrictlyAscending(m.map(_.name)))
    assert(UnsignedUtf8.isStrictlyAscending(w.map(_.name)))
    assertResult(Some(m))(CandidateFeatures.catalog(F2, SourceSubjectKind.Mention))
    assertResult(Some(w))(CandidateFeatures.catalog(F2, SourceSubjectKind.Work))
    assertResult(Some(Vector.empty[FeatureSpec]))(
      CandidateFeatures.catalog(F2, SourceSubjectKind.Topic)
    )
    assertResult(Some(CandidateFeatures.workCatalog))(
      CandidateFeatures.catalog(F1, SourceSubjectKind.Work)
    )
    assertResult((22, 18))(
      (CandidateFeatures.mentionCatalog.size, CandidateFeatures.workCatalog.size)
    )
    // MENTION: only entry 1 changes, from NOT_APPLICABLE to MISSING by side then PRESENT
    assertResult(
      FeatureSpec(
        "affiliation.institutionInter",
        FeatureKind.Count,
        Vector(FeatureStatus.NotApplicable)
      )
    )(
      CandidateFeatures.mentionCatalog.head
    )
    assertResult(Vector("affiliation.institutionInter", "COUNT", bySide.mkString(",")))(
      Vector(m.head.name, m.head.kind.wire, m.head.allowed.map(_.wire).mkString(","))
    )
    assertResult(CandidateFeatures.mentionCatalog.tail)(m.tail)
    // WORK: entries 18 to 20 are new; the other 18 are the v1 entries in the same order
    assertResult(
      Vector(
        ("venue.equal", "FLAG", NA),
        ("venue.nameEqual", "FLAG", bySide.mkString(",")),
        ("venue.nameTokenInter", "COUNT", bySide.mkString(",")),
        ("venue.nameTokenUnion", "COUNT", bySide.mkString(",")),
        ("year.distance", "DISTANCE", bySide.mkString(","))
      )
    )(w.drop(16).map(s => (s.name, s.kind.wire, s.allowed.map(_.wire).mkString(","))))
    assertResult(CandidateFeatures.workCatalog)(w.take(17) ++ w.drop(20))
  }

  test("labels: two allowed pairs; the v2 binding pins candidate-side-v2 and blocking-key-v2") {
    assertResult(Vector(B1 -> F1, B2 -> F2))(CandidateFeatures.labelPairs)
    assert(CandidateFeatures.isLabelPair(B1, F1))
    assert(CandidateFeatures.isLabelPair(B2, F2))
    assert(!CandidateFeatures.isLabelPair(B1, F2))
    assert(!CandidateFeatures.isLabelPair(B2, F1))
    assertResult(Some(CandidateFeatures.binding))(CandidateFeatures.bindingFor(F1))
    assertResult(
      Some(Vector("candidate-side" -> "candidate-side-v2", "blocking-key" -> "blocking-key-v2"))
    )(CandidateFeatures.bindingFor(F2))
    assertResult(None)(CandidateFeatures.bindingFor("candidate-features-v3"))
  }

  // ---- section 9.1: venue features ------------------------------------------------------------

  private def venueRows(left: Option[String], right: Option[String]) = {
    val a = work2(d, title, Some(2020), Vector("smith, jane"), left)
    val b = work2(o, title, Some(2021), Vector("smith, jane"), right)
    val (l, r) = ordered(a, b)
    assert(l eq a, "the DBLP side is on the left by PairOrder")
    table(ok(CandidateFeatures.compute(l, r))).filter(_._1.startsWith("venue."))
  }

  private def rows(st: String, eq: Option[Long], inter: Option[Long], union: Option[Long]) =
    Vector(
      ("venue.equal", NA, None),
      ("venue.nameEqual", st, eq),
      ("venue.nameTokenInter", st, inter),
      ("venue.nameTokenUnion", st, union)
    )

  private def present(eq: Long, inter: Long, union: Long) =
    rows(P, Some(eq), Some(inter), Some(union))

  test("F1 to F6: present names; equality of the stored names and the token-set counts") {
    assertResult(present(1, 1, 1))(venueRows(Some("bioinformatics"), Some("bioinformatics")))
    assertResult(present(0, 0, 3))(
      venueRows(
        Some("sigmod conference"),
        Some("proceedings of the 2019 international conference on management of data")
      )
    )
    assertResult(present(0, 0, 7))(
      venueRows(Some("handbook of graph theory"), Some("lecture notes in computer science"))
    )
    assertResult(present(0, 3, 3))(
      venueRows(Some("data and knowledge engineering"), Some("data & knowledge engineering"))
    )
    assertResult(present(0, 1, 5))(
      venueRows(Some("data knowl. eng."), Some("data & knowledge engineering"))
    )
    // F6: no VS (NO_KEY for WV) but VN is present, so every venue feature is PRESENT
    assertResult(present(1, 0, 0))(venueRows(Some("proceedings"), Some("proceedings")))
  }

  test("F7 to F10: MISSING by side only for an absent VN; the F10 collision agrees fully") {
    assertResult(rows(ML, None, None, None))(venueRows(None, Some("bioinformatics")))
    assertResult(rows(MR, None, None, None))(venueRows(Some("bioinformatics"), None))
    assertResult(rows(MB, None, None, None))(venueRows(None, None))
    assertResult(present(1, 1, 1))(
      venueRows(Some("journal of systems"), Some("journal of systems"))
    )
  }

  test("the venue features do not read the year or VS: V6 (no year) is PRESENT") {
    val a = work2(d, title, None, Vector("smith, jane"), Some("bioinformatics"))
    val b = work2(o, title, None, Vector("smith, jane"), Some("bioinformatics"))
    val fs = table(ok(CandidateFeatures.compute(a, b))).map(t => t._1 -> (t._2, t._3)).toMap
    assertResult((P, Some(1L)))(fs("venue.nameEqual"))
    assertResult((MB, None))(fs("year.distance"))
  }

  // ---- section 9.2: affiliation.institutionInter ----------------------------------------------

  private val i1 = inst("I9000001")
  private val i2 = inst("I9000002")
  private val i3 = inst("I9000003")

  private def inter(a: CandidateSide, b: CandidateSide): (String, String, Option[Long]) = {
    val (l, r) = ordered(a, b)
    table(ok(CandidateFeatures.compute(l, r))).head
  }

  private def openAlexMention(n: Int, insts: Vector[CandidateSideInstitution]) =
    mention2(openAlex("W92000001%02d".format(n)), title, Some(2020), Vector("li, wei"), 0, insts)

  private val dblpMention = mention2(d, title, Some(2020), Vector("wei li"), 0)

  test("A1 and A2: an empty IA on the DBLP side is MISSING on that side, by PairOrder") {
    val oaSides = (1 to 40).map(n => openAlexMention(n, Vector(i1))).toVector
    val dblpLeft = oaSides.filter(s => ordered(dblpMention, s)._1 eq dblpMention)
    val dblpRight = oaSides.filterNot(s => ordered(dblpMention, s)._1 eq dblpMention)
    assert(dblpLeft.nonEmpty && dblpRight.nonEmpty, "both orders are exercised")
    dblpLeft.foreach(s =>
      assertResult(("affiliation.institutionInter", ML, None))(inter(dblpMention, s))
    )
    dblpRight.foreach(s =>
      assertResult(("affiliation.institutionInter", MR, None))(inter(dblpMention, s))
    )
  }

  test("A3 to A5: MISSING_BOTH, and PRESENT on synthetic sides with institutions on both") {
    assertResult(("affiliation.institutionInter", MB, None))(
      inter(dblpMention, openAlexMention(1, Vector()))
    )
    val synthetic = mention2(d, title, Some(2020), Vector("wei li"), 0, Vector(i1, i2))
    assertResult(("affiliation.institutionInter", P, Some(1L)))(
      inter(synthetic, openAlexMention(1, Vector(i2, i3)))
    )
    assertResult(("affiliation.institutionInter", P, Some(0L)))(
      inter(
        mention2(d, title, Some(2020), Vector("wei li"), 0, Vector(i1)),
        openAlexMention(1, Vector(i3))
      )
    )
  }

  test(
    "A6: a mention whose RA keys are withheld still carries its full IA; features are pair-local"
  ) {
    val m = openAlexMention(2, Vector(i1, i2, i3))
    val two = ok(BlockingKeyBounds.create(2, 4096, 100))
    assertResult(KeyResult.NoBlock(NoBlockOutcome.TooManyKeys, 3L))(
      ok(BlockingPolicy.evaluate(m, BlockingFamily.RA, 0, two))
    )
    assertResult(3)(m.institutions.size)
    val (st, value) = {
      val t = inter(dblpMention, m)
      (t._2, t._3)
    }
    assert(st == ML || st == MR, st)
    assertResult(None)(value)
  }

  // ---- unchanged entries and label pairs ------------------------------------------------------

  private def toV2(
      s: CandidateSide,
      venue: Option[String],
      insts: Vector[CandidateSideInstitution]
  ): CandidateSide =
    ok(
      CandidateSide.create(
        s.subjectKind,
        s.subjectId,
        s.normalizedName,
        s.position,
        s.normalizedTitle,
        s.year,
        s.authorNames,
        s.identifiers,
        s.conflictIds,
        venue,
        insts,
        B2,
        F2,
        prov2(s.source)
      )
    )

  test("the candidate-features-v1 section 9 example under v2: every other entry is unchanged") {
    import CandidateSamples._
    val v1m = table(ok(CandidateFeatures.compute(mentionLeft, mentionRight)))
    val v2m = table(
      ok(
        CandidateFeatures.compute(
          toV2(mentionLeft, None, Vector()),
          toV2(mentionRight, None, Vector())
        )
      )
    )
    assertResult(("affiliation.institutionInter", NA, None))(v1m.head)
    assertResult(("affiliation.institutionInter", MB, None))(v2m.head)
    assertResult(v1m.tail)(v2m.tail)
    val v1w = table(ok(CandidateFeatures.compute(workLeft, workRight)))
    val v2w = table(
      ok(CandidateFeatures.compute(toV2(workLeft, None, Vector()), toV2(workRight, None, Vector())))
    )
    assertResult(21)(v2w.size)
    assertResult(v1w)(v2w.take(17) ++ v2w.drop(20))
    assertResult(rows(MB, None, None, None).tail)(v2w.slice(17, 20))
  }

  test("compute refuses sides of two label pairs") {
    import CandidateSamples._
    val v2Right = toV2(mentionRight, None, Vector())
    assert(CandidateFeatures.compute(mentionLeft, v2Right).isLeft)
    assert(CandidateFeatures.compute(toV2(mentionLeft, None, Vector()), mentionRight).isLeft)
    assert(CandidateFeatures.compute(toV2(mentionLeft, None, Vector()), v2Right).isRight)
  }
}
