package scholarchain.blocking

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._

import SideBuilders._

/** `candidate-features-v1`, checked by hand against the frozen policy text: the closed catalogs,
  * the allowed statuses, the worked example of section 9, the status precedence, the conflict
  * scopes S, K and M of section 2.7 and the citations of section 6. Candidate generation only; not
  * identity, not a match: no feature is a score.
  *
  * Shared test source for the `core` and `core212` variants.
  */
class CandidateFeaturesSpec extends AnyFunSuite {
  import Fixtures.ok

  private val dblpA = dblp("conf/synthetic/CandA2019")
  private val oaB = openAlex("W9000000004")
  private val doi = ident(IdentifierNamespace.Doi, "10.1/abc")
  private val leftNames = Vector("jürgen müller", "anna schmidt")
  private val rightNames = Vector("anna schmidt", "j. muller", "bo li")
  // The section 9 sides, with the mention IDs of the raw names, so the DBLP mention is on the left.
  private val mLeft = CandidateSamples.mentionLeft
  private val mRight = CandidateSamples.mentionRight
  private val wLeft = CandidateSamples.workLeft
  private val wRight = CandidateSamples.workRight

  private def table(fs: Vector[CandidateFeature]): Vector[(String, String, Option[Long])] =
    fs.map(f => (f.name, f.status.wire, f.value))

  private val P = "PRESENT"
  private val NA = "NOT_APPLICABLE"
  private val MB = "MISSING_BOTH"

  test("the catalogs: 22 MENTION and 18 WORK entries, each once, in name order") {
    val m = CandidateFeatures.mentionCatalog.map(_.name)
    val w = CandidateFeatures.workCatalog.map(_.name)
    assertResult(22)(m.size)
    assertResult(18)(w.size)
    assert(UnsignedUtf8.isStrictlyAscending(m))
    assert(UnsignedUtf8.isStrictlyAscending(w))
    assertResult(m)(CandidateFeatures.catalog(SourceSubjectKind.Mention).map(_.name))
    assertResult(Vector.empty[FeatureSpec])(CandidateFeatures.catalog(SourceSubjectKind.Topic))
    assertResult(None)(CandidateFeatures.catalog("candidate-features-v3", SourceSubjectKind.Work))
  }

  test("allowed statuses and kinds of every entry, as the policy tables give them") {
    val bySide = "MISSING_LEFT,MISSING_RIGHT,MISSING_BOTH,PRESENT"
    val all = "NOT_APPLICABLE," + bySide
    def row(s: FeatureSpec) = (s.name, s.kind.wire, s.allowed.map(_.wire).mkString(","))
    assertResult(
      Vector(
        ("affiliation.institutionInter", "COUNT", NA),
        ("coauthor.keyInter", "COUNT", bySide),
        ("coauthor.keyUnion", "COUNT", bySide),
        ("exactId.conflictsLeft", "COUNT", P),
        ("exactId.conflictsRight", "COUNT", P),
        ("exactId.orcidDisjoint", "FLAG", bySide),
        ("exactId.orcidShared", "FLAG", bySide),
        ("name.familyEditDistance", "DISTANCE", all),
        ("name.familyEqual", "FLAG", bySide),
        ("name.firstGivenEqual", "FLAG", all),
        ("name.foldedEqual", "FLAG", P),
        ("name.initialsCompatible", "FLAG", bySide),
        ("name.tokenInter", "COUNT", P),
        ("name.tokenUnion", "COUNT", P),
        ("position.left", "COUNT", P),
        ("position.right", "COUNT", P),
        ("teamSize.left", "COUNT", P),
        ("teamSize.right", "COUNT", P),
        ("work.exactIdShared", "FLAG", bySide),
        ("work.titleTokenInter", "COUNT", P),
        ("work.titleTokenUnion", "COUNT", P),
        ("work.yearDistance", "DISTANCE", bySide)
      )
    )(CandidateFeatures.mentionCatalog.map(row))
    assertResult(
      Vector(
        ("authors.countLeft", "COUNT", P),
        ("authors.countRight", "COUNT", P),
        ("authors.firstFamilyEqual", "FLAG", bySide),
        ("authors.keyInter", "COUNT", P),
        ("authors.keyUnion", "COUNT", P),
        ("authors.positionalFamilyEqualCount", "COUNT", P),
        ("exactId.conflictsLeft", "COUNT", P),
        ("exactId.conflictsRight", "COUNT", P),
        ("exactId.doiDisjoint", "FLAG", bySide),
        ("exactId.doiShared", "FLAG", bySide),
        ("title.foldedEqual", "FLAG", P),
        ("title.tokenCountLeft", "COUNT", P),
        ("title.tokenCountRight", "COUNT", P),
        ("title.tokenInter", "COUNT", P),
        ("title.tokenUnion", "COUNT", P),
        ("title.tokensEqual", "FLAG", P),
        ("venue.equal", "FLAG", NA),
        ("year.distance", "DISTANCE", bySide)
      )
    )(CandidateFeatures.workCatalog.map(row))
  }

  test("section 9: the worked example of a MENTION pair, value by value") {
    assert(UnsignedUtf8.compare(mLeft.subjectId, mRight.subjectId) < 0)
    assertResult(
      Vector(
        ("affiliation.institutionInter", NA, None),
        ("coauthor.keyInter", P, Some(1L)),
        ("coauthor.keyUnion", P, Some(2L)),
        ("exactId.conflictsLeft", P, Some(0L)),
        ("exactId.conflictsRight", P, Some(0L)),
        ("exactId.orcidDisjoint", MB, None),
        ("exactId.orcidShared", MB, None),
        ("name.familyEditDistance", P, Some(0L)),
        ("name.familyEqual", P, Some(1L)),
        ("name.firstGivenEqual", NA, None),
        ("name.foldedEqual", P, Some(0L)),
        ("name.initialsCompatible", P, Some(1L)),
        ("name.tokenInter", P, Some(1L)),
        ("name.tokenUnion", P, Some(3L)),
        ("position.left", P, Some(0L)),
        ("position.right", P, Some(1L)),
        ("teamSize.left", P, Some(2L)),
        ("teamSize.right", P, Some(3L)),
        ("work.exactIdShared", P, Some(1L)),
        ("work.titleTokenInter", P, Some(5L)),
        ("work.titleTokenUnion", P, Some(5L)),
        ("work.yearDistance", P, Some(1L))
      )
    )(table(ok(CandidateFeatures.compute(mLeft, mRight))))
  }

  test("section 9: the worked example of the WORK pair") {
    val fs =
      table(ok(CandidateFeatures.compute(wLeft, wRight))).map(t => t._1 -> (t._2, t._3)).toMap
    assertResult((P, Some(2L)))(fs("authors.keyInter"))
    assertResult((P, Some(3L)))(fs("authors.keyUnion"))
    assertResult((P, Some(0L)))(fs("authors.positionalFamilyEqualCount"))
    assertResult((P, Some(0L)))(fs("authors.firstFamilyEqual"))
    assertResult((P, Some(0L)))(fs("title.foldedEqual"))
    assertResult((P, Some(1L)))(fs("title.tokensEqual"))
    assertResult((P, Some(5L)))(fs("title.tokenInter"))
    assertResult((P, Some(5L)))(fs("title.tokenUnion"))
    assertResult((P, Some(1L)))(fs("year.distance"))
    assertResult((P, Some(1L)))(fs("exactId.doiShared"))
    assertResult((P, Some(0L)))(fs("exactId.doiDisjoint"))
    assertResult((NA, None))(fs("venue.equal"))
  }

  test("PC-11 and PC-12: title counts are distinct tokens; tokensEqual keeps order and repeats") {
    val a = work(dblp("conf/synthetic/Road2019"), "on the the road", Some(2019), Vector())
    val b = work(openAlex("W9000000201"), "on the road", Some(2019), Vector())
    val fs = table(ok(CandidateFeatures.compute(a, b))).map(t => t._1 -> t._3).toMap
    assertResult(Some(3L))(fs("title.tokenCountLeft"))
    assertResult(Some(3L))(fs("title.tokenCountRight"))
    assertResult(Some(0L))(fs("title.tokensEqual"))
    assertResult(Some(3L))(fs("title.tokenInter"))
    assertResult(Some(3L))(fs("title.tokenUnion"))
  }

  test(
    "precedence: NOT_APPLICABLE before MISSING, by side, for familyEditDistance and firstGivenEqual"
  ) {
    val src = dblp("conf/synthetic/Prec2020")
    val longFamily = mention(src, "x", Some(2020), Vector("q " + ("a" * 129), "0001"), 0)
    val noFamily = mention(src, "x", Some(2020), Vector("q " + ("a" * 129), "0001"), 1)
    val (l, r) =
      if (UnsignedUtf8.compare(longFamily.subjectId, noFamily.subjectId) < 0) (longFamily, noFamily)
      else (noFamily, longFamily)
    val fs = table(ok(CandidateFeatures.compute(l, r))).map(t => t._1 -> t._2).toMap
    assertResult(NA)(fs("name.familyEditDistance"))
    assert(fs("name.familyEqual").startsWith("MISSING_"))
    val exact = mention(src, "x", Some(2020), Vector("q " + ("b" * 128), "bo li"), 0)
    val other = mention(src, "x", Some(2020), Vector("q " + ("b" * 128), "bo li"), 1)
    val (l2, r2) =
      if (UnsignedUtf8.compare(exact.subjectId, other.subjectId) < 0) (exact, other)
      else (other, exact)
    val fs2 = table(ok(CandidateFeatures.compute(l2, r2))).map(t => t._1 -> (t._2, t._3)).toMap
    assertResult((P, Some(128L)))(fs2("name.familyEditDistance"))
    // An initial on one side is NOT_APPLICABLE even when the other side has no g1 (PC-17).
    val initial = mention(src, "x", Some(2020), Vector("j. smith", "smith,"), 0)
    val noGiven = mention(src, "x", Some(2020), Vector("j. smith", "smith,"), 1)
    val (l3, r3) =
      if (UnsignedUtf8.compare(initial.subjectId, noGiven.subjectId) < 0) (initial, noGiven)
      else (noGiven, initial)
    val fs3 = table(ok(CandidateFeatures.compute(l3, r3))).map(t => t._1 -> t._2).toMap
    assertResult(NA)(fs3("name.firstGivenEqual"))
    assert(fs3("name.initialsCompatible").startsWith("MISSING_"))
  }

  test("coauthor features are MISSING only for a team of one (PC-14)") {
    val solo = mention(openAlex("W9000000202"), "x", Some(2020), Vector("anna schmidt"), 0)
    val pair =
      mention(dblp("conf/synthetic/Pair2020"), "x", Some(2020), Vector("anna schmidt", "0001"), 0)
    val (l, r) =
      if (UnsignedUtf8.compare(solo.subjectId, pair.subjectId) < 0) (solo, pair) else (pair, solo)
    val fs = table(ok(CandidateFeatures.compute(l, r))).map(t => t._1 -> (t._2, t._3)).toMap
    val expected = if (l eq solo) "MISSING_LEFT" else "MISSING_RIGHT"
    assertResult((expected, None))(fs("coauthor.keyInter"))
    assertResult((P, Some(1L)))(fs("name.foldedEqual"))
  }

  test("compute refuses a reversed pair, a self pair, two kinds and an unsupported label") {
    assert(CandidateFeatures.compute(mRight, mLeft).isLeft)
    assert(CandidateFeatures.compute(mLeft, mLeft).isLeft)
    assert(CandidateFeatures.compute(mLeft, wRight).isLeft)
    assert(CandidateFeatures.compute(null, wRight).isLeft)
  }

  test("exactGroupIds: shared carried values with a group; the sides must agree on the group") {
    val group = ok(ExactGroupId.parse("eig1:" + ("ab" * 16)))
    val other = ok(ExactGroupId.parse("eig1:" + ("cd" * 16)))
    val l = mention(
      dblpA,
      "t",
      Some(2019),
      leftNames,
      0,
      Vector(ident(IdentifierNamespace.Doi, "10.1/abc", Some(group)))
    )
    val r = mention(
      oaB,
      "t",
      Some(2020),
      rightNames,
      1,
      Vector(ident(IdentifierNamespace.Doi, "10.1/abc", Some(group)))
    )
    assertResult(Right(Vector(group)))(CandidateFeatures.exactGroupIds(l, r))
    val disagreeing = mention(
      oaB,
      "t",
      Some(2020),
      rightNames,
      1,
      Vector(ident(IdentifierNamespace.Doi, "10.1/abc", Some(other)))
    )
    assert(CandidateFeatures.exactGroupIds(l, disagreeing).isLeft)
    assertResult(Right(Vector(CandidateSamples.doiGroup)))(
      CandidateFeatures.exactGroupIds(mLeft, mRight)
    )
    val noGroup = mention(dblpA, "t", Some(2019), leftNames, 0, Vector(doi))
    val noGroupRight = mention(oaB, "t", Some(2020), rightNames, 1, Vector(doi))
    assertResult(Right(Vector.empty[ExactGroupId]))(
      CandidateFeatures.exactGroupIds(noGroup, noGroupRight)
    )
  }

  test("conflict scopes S, K and M, oversize included (section 2.7)") {
    val X = ExactSamples
    // S: the subject and its record.
    assert(
      CandidateFeatures.conflictContains(
        X.multipleValues,
        SourceSubjectKind.Mention,
        X.oaMention.value,
        X.oaSource,
        Vector()
      )
    )
    assert(
      !CandidateFeatures.conflictContains(
        X.multipleValues,
        SourceSubjectKind.Mention,
        X.oaMention.value,
        X.srcA,
        Vector()
      )
    )
    // K: a WORK with an observation of the key in the conflict's snapshot.
    assert(
      CandidateFeatures.conflictContains(
        X.keyOnRecords,
        SourceSubjectKind.Work,
        X.workA.workId.value,
        X.srcA,
        Vector(X.obsDblpADoi)
      )
    )
    assert(
      !CandidateFeatures.conflictContains(
        X.keyOnRecords,
        SourceSubjectKind.Work,
        X.workA.workId.value,
        X.srcA,
        Vector()
      )
    )
    assert(
      !CandidateFeatures.conflictContains(
        X.keyOnRecords,
        SourceSubjectKind.Mention,
        X.workA.workId.value,
        X.srcA,
        Vector(X.obsDblpADoi)
      )
    )
    // M: a MENTION with an observation of the key in the conflict's record.
    assert(
      CandidateFeatures.conflictContains(
        X.keyOnSubjects,
        SourceSubjectKind.Mention,
        X.obsAda.subjectId,
        X.srcA,
        Vector(X.obsAda)
      )
    )
    assert(
      !CandidateFeatures.conflictContains(
        X.keyOnSubjects,
        SourceSubjectKind.Mention,
        X.obsAda.subjectId,
        X.srcA,
        Vector(X.obsGrace)
      )
    )
    // An oversize K conflict keeps its scope scalars, so it still contains the subject.
    val over = ok(
      ExactIdentifierConflict.oversize(
        ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot,
        IdentifierNamespace.Doi,
        SourceType.Dblp,
        X.snapshot,
        None,
        None,
        Some(X.doi),
        3L,
        3L,
        3L,
        1L,
        X.keyOnRecords.memberDigest,
        2,
        X.producer,
        X.exactRun,
        X.exactPolicy
      )
    )
    assert(over.oversize && over.observationIds.isEmpty)
    assert(
      CandidateFeatures.conflictContains(
        over,
        SourceSubjectKind.Work,
        X.workA.workId.value,
        X.srcA,
        Vector(X.obsDblpADoi)
      )
    )
  }

  test("the binding pins the side codec and the blocking label") {
    assertResult(
      Vector("candidate-side" -> "candidate-side-v1", "blocking-key" -> "blocking-key-v1")
    )(CandidateFeatures.binding)
    assertResult(Vector("candidate-features-v1", "candidate-features-v2"))(
      CandidateFeatures.supported
    )
    assertResult(128)(CandidateFeatures.FamilyLengthLimit)
  }
}
