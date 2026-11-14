package scholarchain.blocking

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._

import SideBuilders.{dblp, workIdOf}
import SideBuildersV3._

/** DRAFT `candidate-features-v3` (spec D2, SHA-256 ad665a3a...4a53, work order 5A-DOM-CF3, record
  * 826; no catalog entry, kind, name or allowed-status set changed in D4, SHA-256 b22f4e7f...cbfa,
  * record 838; D6, SHA-256 a7a0835f...2bdd, record 885, adds the five identifier entries and
  * renumbers WORK entries 14-32 to 16-19 and 23-37; D7, SHA-256 a0479ed8...f7b4, changes no catalog
  * entry), checked by hand against the policy text: the 29 and 37 entry catalogs in name order
  * (sections 3 and 4), the `CODE` kind and its validation (section 1, C5), the reference namespaces
  * and `RF` rules (2.1, 2.2), the citer sets (2.3), source class and completeness (2.5, 2.6, Q1 to
  * Q6, C1 to C7), side validation (section 7, C4), the vocabulary ban (section 13) and that the
  * DRAFT label is wired into nothing. Every value is synthetic.
  *
  * Shared test source for the `core` and `core212` variants.
  */
class CandidateFeaturesV3DraftCatalogSpec extends AnyFunSuite {
  import Fixtures.ok

  private val V3 = CandidateFeaturesV3Draft.Version

  private val mentionNames = Vector(
    "affiliation.institutionInter",
    "coauthor.keyInter",
    "coauthor.keyUnion",
    "exactId.conflictsLeft",
    "exactId.conflictsRight",
    "exactId.orcidDisjoint",
    "exactId.orcidShared",
    "name.familyEditDistance",
    "name.familyEqual",
    "name.firstGivenEqual",
    "name.foldedEqual",
    "name.initialsCompatible",
    "name.tokenInter",
    "name.tokenUnion",
    "position.left",
    "position.right",
    "record.completenessLeft",
    "record.completenessRight",
    "source.classLeft",
    "source.classRight",
    "teamSize.left",
    "teamSize.right",
    "work.citationDirectCite",
    "work.citationRefInter",
    "work.citationRefUnion",
    "work.exactIdShared",
    "work.titleTokenInter",
    "work.titleTokenUnion",
    "work.yearDistance"
  )

  private val workNames = Vector(
    "authors.countLeft",
    "authors.countRight",
    "authors.firstFamilyEqual",
    "authors.keyInter",
    "authors.keyUnion",
    "authors.positionalFamilyEqualCount",
    "citation.coCitedByInter",
    "citation.coCitedByUnion",
    "citation.directCite",
    "citation.refCountLeft",
    "citation.refCountRight",
    "citation.refInter",
    "citation.refUnion",
    "exactId.arxivDisjoint",
    "exactId.arxivShared",
    "exactId.conflictsLeft",
    "exactId.conflictsRight",
    "exactId.doiDisjoint",
    "exactId.doiShared",
    "exactId.repositoryShared",
    "exactId.s2CorpusShared",
    "exactId.s2PaperShared",
    "record.completenessLeft",
    "record.completenessRight",
    "source.classLeft",
    "source.classRight",
    "title.foldedEqual",
    "title.tokenCountLeft",
    "title.tokenCountRight",
    "title.tokenInter",
    "title.tokenUnion",
    "title.tokensEqual",
    "venue.equal",
    "venue.nameEqual",
    "venue.nameTokenInter",
    "venue.nameTokenUnion",
    "year.distance"
  )

  private val all5 = "NOT_APPLICABLE,MISSING_LEFT,MISSING_RIGHT,MISSING_BOTH,PRESENT"

  private def described(specs: Vector[FeatureSpecV3]): Vector[(String, String, String, String)] =
    specs.map(s =>
      (s.name, s.kind.wire, s.allowed.map(_.wire).mkString(","), s.codeTable.mkString(","))
    )

  // ---- catalog -------------------------------------------------------------------------------------

  test("catalogs: 29 MENTION and 37 WORK entries, exactly the spec's names in name order") {
    val m = CandidateFeaturesV3Draft.mentionCatalog
    val w = CandidateFeaturesV3Draft.workCatalog
    assertResult(29)(m.size)
    assertResult(37)(w.size)
    assertResult(mentionNames)(m.map(_.name))
    assertResult(workNames)(w.map(_.name))
    assert(UnsignedUtf8.isStrictlyAscending(m.map(_.name)))
    assert(UnsignedUtf8.isStrictlyAscending(w.map(_.name)))
    assertResult(m)(CandidateFeaturesV3Draft.catalog(SourceSubjectKind.Mention))
    assertResult(w)(CandidateFeaturesV3Draft.catalog(SourceSubjectKind.Work))
    assertResult(Vector.empty[FeatureSpecV3])(
      CandidateFeaturesV3Draft.catalog(SourceSubjectKind.Topic)
    )
  }

  test("name order checks of sections 3 and 4 (unsigned UTF-8 byte order)") {
    def lt(x: String, y: String): Unit = assert(UnsignedUtf8.compare(x, y) < 0, x + " < " + y)
    lt("position.right", "record.completenessLeft")
    lt("record.completenessLeft", "record.completenessRight")
    lt("record.completenessRight", "source.classLeft")
    lt("source.classLeft", "source.classRight")
    lt("source.classRight", "teamSize.left")
    lt("teamSize.right", "work.citationDirectCite")
    lt("work.citationDirectCite", "work.citationRefInter")
    lt("work.citationRefInter", "work.citationRefUnion")
    lt("work.citationRefUnion", "work.exactIdShared")
    lt("authors.positionalFamilyEqualCount", "citation.coCitedByInter")
    lt("citation.coCitedByInter", "citation.coCitedByUnion")
    lt("citation.coCitedByUnion", "citation.directCite")
    lt("citation.directCite", "citation.refCountLeft")
    lt("citation.refCountLeft", "citation.refCountRight")
    lt("citation.refCountRight", "citation.refInter")
    lt("citation.refInter", "citation.refUnion")
    lt("citation.refUnion", "exactId.arxivDisjoint")
    // (D6) the identifier entries
    lt("exactId.arxivDisjoint", "exactId.arxivShared")
    lt("exactId.arxivShared", "exactId.conflictsLeft")
    lt("exactId.doiShared", "exactId.repositoryShared")
    lt("exactId.repositoryShared", "exactId.s2CorpusShared")
    lt("exactId.s2CorpusShared", "exactId.s2PaperShared")
    lt("exactId.s2PaperShared", "record.completenessLeft")
    lt("source.classRight", "title.foldedEqual")
  }

  test("the 7 new MENTION entries: kinds, allowed statuses and code tables") {
    assertResult(
      Vector(
        ("record.completenessLeft", "COUNT", "PRESENT", ""),
        ("record.completenessRight", "COUNT", "PRESENT", ""),
        ("source.classLeft", "CODE", "PRESENT", "1,2,3"),
        ("source.classRight", "CODE", "PRESENT", "1,2,3"),
        ("work.citationDirectCite", "FLAG", all5, ""),
        ("work.citationRefInter", "COUNT", all5, ""),
        ("work.citationRefUnion", "COUNT", all5, "")
      )
    )(described(CandidateFeaturesV3Draft.newMentionEntries))
  }

  test("the 16 new WORK entries: kinds, allowed statuses and code tables (D6: five FLAG entries)") {
    assertResult(
      Vector(
        ("citation.coCitedByInter", "COUNT", all5, ""),
        ("citation.coCitedByUnion", "COUNT", all5, ""),
        ("citation.directCite", "FLAG", all5, ""),
        ("citation.refCountLeft", "COUNT", "NOT_APPLICABLE,MISSING_LEFT,PRESENT", ""),
        ("citation.refCountRight", "COUNT", "NOT_APPLICABLE,MISSING_RIGHT,PRESENT", ""),
        ("citation.refInter", "COUNT", all5, ""),
        ("citation.refUnion", "COUNT", all5, ""),
        ("exactId.arxivDisjoint", "FLAG", all5, ""),
        ("exactId.arxivShared", "FLAG", all5, ""),
        ("exactId.repositoryShared", "FLAG", all5, ""),
        ("exactId.s2CorpusShared", "FLAG", all5, ""),
        ("exactId.s2PaperShared", "FLAG", all5, ""),
        ("record.completenessLeft", "COUNT", "PRESENT", ""),
        ("record.completenessRight", "COUNT", "PRESENT", ""),
        ("source.classLeft", "CODE", "PRESENT", "1,2,3"),
        ("source.classRight", "CODE", "PRESENT", "1,2,3")
      )
    )(described(CandidateFeaturesV3Draft.newWorkEntries))
    assertResult(16)(CandidateFeaturesV3Draft.newWorkEntries.size)
    assertResult(5)(CandidateFeaturesV3Draft.identifierEntries.size)
  }

  test("D6 renumbering: the spec's WORK entry numbers 1 to 37, and D5's 14-32 are 16-19, 23-37") {
    val w = CandidateFeaturesV3Draft.workCatalog.map(_.name)
    def number(name: String): Int = w.indexOf(name) + 1
    assertResult(14)(number("exactId.arxivDisjoint"))
    assertResult(15)(number("exactId.arxivShared"))
    assertResult(20)(number("exactId.repositoryShared"))
    assertResult(21)(number("exactId.s2CorpusShared"))
    assertResult(22)(number("exactId.s2PaperShared"))
    // every D5 entry 14 to 32 moves exactly as the D6 change log lists it
    val d5To14 = Vector(
      "exactId.conflictsLeft" -> 16,
      "exactId.conflictsRight" -> 17,
      "exactId.doiDisjoint" -> 18,
      "exactId.doiShared" -> 19,
      "record.completenessLeft" -> 23,
      "record.completenessRight" -> 24,
      "source.classLeft" -> 25,
      "source.classRight" -> 26,
      "title.foldedEqual" -> 27,
      "title.tokenCountLeft" -> 28,
      "title.tokenCountRight" -> 29,
      "title.tokenInter" -> 30,
      "title.tokenUnion" -> 31,
      "title.tokensEqual" -> 32,
      "venue.equal" -> 33,
      "venue.nameEqual" -> 34,
      "venue.nameTokenInter" -> 35,
      "venue.nameTokenUnion" -> 36,
      "year.distance" -> 37
    )
    assertResult(19)(d5To14.size)
    d5To14.zipWithIndex.foreach { case ((name, d6), i) =>
      withClue(name + " (D5 entry " + (14 + i) + "): ") { assertResult(d6)(number(name)) }
    }
    // entries 1 to 13 keep their numbers
    assertResult(workNames.take(13))(w.take(13))
  }

  test("every v2 entry keeps its name, kind and allowed statuses (section 0)") {
    def lifted(s: FeatureSpec) = (s.name, s.kind.wire, s.allowed.map(_.wire).mkString(","), "")
    val m = described(CandidateFeaturesV3Draft.mentionCatalog)
    val w = described(CandidateFeaturesV3Draft.workCatalog)
    val newM = CandidateFeaturesV3Draft.newMentionEntries.map(_.name).toSet
    val newW = CandidateFeaturesV3Draft.newWorkEntries.map(_.name).toSet
    assertResult(CandidateFeatures.mentionCatalogV2.map(lifted))(m.filterNot(x => newM(x._1)))
    assertResult(CandidateFeatures.workCatalogV2.map(lifted))(w.filterNot(x => newW(x._1)))
    assertResult((22, 21))(
      (CandidateFeatures.mentionCatalogV2.size, CandidateFeatures.workCatalogV2.size)
    )
  }

  test("section 13: no name, kind, namespace, class name or label contains a banned word") {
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
    val words =
      CandidateFeaturesV3Draft.mentionCatalog.map(_.name) ++
        CandidateFeaturesV3Draft.workCatalog.map(_.name) ++
        FeatureKindV3.values.map(_.wire) ++
        ReferenceNamespace.values.map(_.wire) ++
        SourceClass.values.map(_.wire) ++
        Vector(V3, "candidate-side-v3", "blocking-key-v3") ++
        Vector("AX", "S2P", "S2C", "RU")
    assertResult(29 + 37 + 4 + 3 + 3 + 3 + 4)(words.size)
    for (word <- words; b <- banned)
      assert(!word.toLowerCase(java.util.Locale.ROOT).contains(b), word + " contains " + b)
  }

  // ---- the CODE kind (section 1, C5) ---------------------------------------------------------------

  test("CODE: a value outside the closed table is invalid; codes have no order") {
    val classLeft = CandidateFeaturesV3Draft.workCatalog.find(_.name == "source.classLeft").get
    assertResult(FeatureKindV3.Code)(classLeft.kind)
    Vector(1L, 2L, 3L).foreach(v => assertResult(None)(classLeft.valueProblem(v)))
    Vector(0L, 4L, -1L, 100L).foreach(v => assert(classLeft.valueProblem(v).isDefined))
    assertResult(Vector("COUNT", "FLAG", "DISTANCE", "CODE"))(FeatureKindV3.values.map(_.wire))
    assertResult(
      Vector(FeatureKindV3.Count, FeatureKindV3.Flag, FeatureKindV3.Distance)
    )(FeatureKind.values.map(FeatureKindV3.of))
    // FLAG and COUNT rules unchanged from v1
    val flag = CandidateFeaturesV3Draft.workCatalog.find(_.name == "citation.directCite").get
    assert(flag.valueProblem(2L).isDefined)
    assertResult(None)(flag.valueProblem(1L))
  }

  private def fullWorkFeatures(): Vector[CandidateFeature] = {
    val title = "a synthetic catalog check"
    val l = SideBuildersV2.work2(dblp("conf/syn/C5"), title, Some(2020), Vector("ana lopez"), None)
    val r = SideBuildersV2.work2(
      oa("W9300005", "synthetic-snapshot-2"),
      title,
      Some(2020),
      Vector("ana lopez"),
      None
    )
    val kl = ok(CompletenessChecklist.fromSide(l, false, true))
    val kr = ok(CompletenessChecklist.fromSide(r, false, true))
    ok(
      CandidateFeaturesV3Draft.compute(
        l,
        r,
        workX(l.source, None, None, kl),
        workX(r.source, None, None, kr)
      )
    )
  }

  test("C5: a decoded source.classLeft with value 0 or 4 is an invalid feature") {
    val good = fullWorkFeatures()
    assertResult(Vector())(CandidateFeaturesV3Draft.featureProblems(SourceSubjectKind.Work, good))
    val at = good.indexWhere(_.name == "source.classLeft")
    Vector(0L, 4L).foreach { v =>
      val decoded =
        ok(
          CandidateFeature.read(
            "{\"name\":\"source.classLeft\",\"status\":\"PRESENT\",\"value\":" + v + "}"
          )
        )
      val problems =
        CandidateFeaturesV3Draft.featureProblems(SourceSubjectKind.Work, good.updated(at, decoded))
      assertResult(1)(problems.size)
      assert(problems.head.message.contains("code table"))
    }
  }

  test("featureProblems: names, order, statuses and kinds are checked") {
    val good = fullWorkFeatures()
    val na = ok(CandidateFeature.create("source.classRight", FeatureStatus.NotApplicable, None))
    val at = good.indexWhere(_.name == "source.classRight")
    assert(
      CandidateFeaturesV3Draft
        .featureProblems(SourceSubjectKind.Work, good.updated(at, na))
        .exists(_.message.contains("not allowed"))
    )
    assert(CandidateFeaturesV3Draft.featureProblems(SourceSubjectKind.Work, good.reverse).nonEmpty)
    assert(CandidateFeaturesV3Draft.featureProblems(SourceSubjectKind.Mention, good).nonEmpty)
    assert(CandidateFeaturesV3Draft.featureProblems(SourceSubjectKind.Topic, good).nonEmpty)
    val two = ok(CandidateFeature.create("citation.directCite", FeatureStatus.Present, Some(2L)))
    val dc = good.indexWhere(_.name == "citation.directCite")
    assert(
      CandidateFeaturesV3Draft
        .featureProblems(SourceSubjectKind.Work, good.updated(dc, two))
        .nonEmpty
    )
    // assemble refuses parts that are not their catalogs
    assert(CandidateFeaturesV3Draft.assemble(SourceSubjectKind.Work, good, Vector()).isLeft)
  }

  // ---- reference namespaces and RF (sections 2.1 and 2.2) ------------------------------------------

  test("2.1: RNS is fixed by source type; any other source type has none") {
    assertResult(Some(ReferenceNamespace.DblpKey))(
      ReferenceNamespace.forSourceType(SourceType.Dblp)
    )
    assertResult(Some(ReferenceNamespace.OpenAlexWork))(
      ReferenceNamespace.forSourceType(SourceType.OpenAlex)
    )
    assertResult(Some(ReferenceNamespace.Doi))(
      ReferenceNamespace.forSourceType(SourceType.Crossref)
    )
    Vector(SourceType.Orcid, SourceType.SemanticScholar, SourceType.Arxiv).foreach { t =>
      assertResult(None)(ReferenceNamespace.forSourceType(t))
    }
    assertResult(Vector("dblp-key", "openalex-work", "doi"))(ReferenceNamespace.values.map(_.wire))
  }

  test("2.1: element normalization per namespace; the DBLP placeholder is dropped") {
    import ReferenceNamespace._
    assertResult(Some("W9100011"))(normalize(OpenAlexWork, "https://openalex.org/W9100011"))
    assertResult(None)(normalize(OpenAlexWork, "fixture-openalex:W1"))
    assertResult(None)(normalize(OpenAlexWork, "A9100011"))
    assertResult(Some("10.9999/syn.0003"))(normalize(Doi, "https://doi.org/10.9999/SYN.0003"))
    assertResult(None)(normalize(Doi, "not a doi"))
    assertResult(Some("conf/syn/X19"))(normalize(DblpKey, "conf/syn/X19"))
    assertResult(None)(normalize(DblpKey, "..."))
    assertResult(None)(normalize(DblpKey, "conf/syn/X 19"))
    assertResult(None)(normalize(DblpKey, ""))
    assertResult(None)(normalize(DblpKey, null))
    assert(isFixedPoint(Doi, "10.9999/syn.0003"))
    assert(!isFixedPoint(Doi, "10.9999/SYN.0003"))
    assert(!isFixedPoint(OpenAlexWork, "https://openalex.org/W9100011"))
  }

  test("2.2 (PC-37, PC-44): absent RF for no slice, missing field, empty list, nothing kept") {
    val src = oa("W9000001", "synthetic-snapshot-cf3")
    def rf(reads: Boolean, raw: Option[Vector[String]]) =
      ok(CandidateFeaturesV3Draft.referenceSet(src, reads, raw))
    assertResult(None)(rf(false, Some(Vector("W9100011"))))
    assertResult(None)(rf(true, None))
    assertResult(None)(rf(true, Some(Vector())))
    assertResult(None)(rf(true, Some(Vector("fixture-openalex:W1", "", "https://openalex.org/"))))
    assertResult(None)(rf(true, Some(Vector("W9000001"))))
    assertResult(None)(rf(true, Some(Vector("https://openalex.org/W9000001", "W9000001"))))
    assertResult(Some(Vector(ow("W9100011"), ow("W9100012"))))(
      rf(true, Some(Vector("W9100012", "W9000001", "https://openalex.org/W9100011", "W9100012")))
    )
    assert(CandidateFeaturesV3Draft.referenceSet(dblp("conf/syn/Q1"), true, None).isRight)
    val orcid =
      ok(SourceRef.create(SourceType.Orcid, "synthetic-snapshot-cf3", "0000-0002-1825-0097"))
    assert(CandidateFeaturesV3Draft.referenceSet(orcid, true, Some(Vector("x"))).isLeft)
    assertResult(Right(doi("10.9999/syn.0001")))(
      CandidateFeaturesV3Draft.ownOf(crossref("10.9999/syn.0001", "synthetic-snapshot-cf3"))
    )
    assert(
      CandidateFeaturesV3Draft.ownOf(crossref("10.9999/SYN.0001", "synthetic-snapshot-cf3")).isLeft
    )
  }

  test("2.3: citerSets refuses mixed snapshots, a repeated OWN and inconsistent RFs") {
    val s = "synthetic-snapshot-cf3"
    val x = oa("W9000001", s)
    val y = oa("W9000002", s)
    val rfX = Some(Vector(ow("W9000002")))
    assert(
      CandidateFeaturesV3Draft
        .citerSets(Vector(x -> rfX, y -> None), sliceReadsReferences = true)
        .isRight
    )
    assert(
      CandidateFeaturesV3Draft
        .citerSets(
          Vector(x -> rfX, oa("W9000002", "synthetic-other") -> None),
          sliceReadsReferences = true
        )
        .isLeft
    )
    assert(
      CandidateFeaturesV3Draft
        .citerSets(Vector(x -> rfX, x -> None), sliceReadsReferences = true)
        .isLeft
    )
    assert(
      CandidateFeaturesV3Draft
        .citerSets(Vector(x -> rfX, y -> None), sliceReadsReferences = false)
        .isLeft
    )
    assert(
      CandidateFeaturesV3Draft
        .citerSets(
          Vector(x -> Some(Vector(ow("W9000001"))), y -> None),
          sliceReadsReferences = true
        )
        .isLeft
    )
    assert(
      CandidateFeaturesV3Draft
        .citerSets(
          Vector(x -> Some(Vector[ReferenceElement]()), y -> None),
          sliceReadsReferences = true
        )
        .isLeft
    )
    assertResult(Right(Vector(ow("W9000001") -> None, ow("W9000002") -> None)))(
      CandidateFeaturesV3Draft.citerSets(Vector(x -> None, y -> None), sliceReadsReferences = false)
    )
    assertResult(Right(Vector()))(
      CandidateFeaturesV3Draft.citerSets(Vector(), sliceReadsReferences = true)
    )
  }

  // ---- source class and completeness (sections 2.5, 2.6, 9.3) --------------------------------------

  test("2.5: source classes are nominal codes fixed by source type") {
    assertResult(
      Vector(
        (1L, "CURATED_BIBLIOGRAPHY", "DBLP"),
        (2L, "PUBLISHER_DEPOSIT", "CROSSREF"),
        (3L, "AGGREGATED_INDEX", "OPENALEX")
      )
    )(SourceClass.values.map(c => (c.code, c.wire, c.sourceType.wire)))
    assertResult(Vector(1L, 2L, 3L))(SourceClass.codeTable)
    assertResult(None)(SourceClass.forSourceType(SourceType.Orcid))
  }

  private val q1 =
    CompletenessChecklist.of(
      Some(2020),
      Vector("ana lopez", "bo chen", "carl diaz"),
      true,
      true,
      true
    )
  private val q2 =
    CompletenessChecklist.of(Some(2021), Vector("maria lopez", ", ana"), false, false, true)
  private val q3 = CompletenessChecklist.of(None, Vector(), true, true, false)
  private val q4 = CompletenessChecklist.of(Some(2019), Vector("ana lopez"), true, true, true)
  private val q5 = CompletenessChecklist.of(Some(2018), Vector("ana lopez"), false, false, true)
  private val q6 =
    CompletenessChecklist.of(Some(2021), Vector("maria lopez", "plato"), false, false, true)

  test("Q1 to Q6: checklist items and K") {
    def bits(k: CompletenessChecklist) = k.items.map(b => if (b) 1 else 0)
    assertResult(Vector(1, 1, 1, 1, 1, 1))(bits(q1))
    assertResult(Vector(1, 1, 0, 0, 0, 1))(bits(q2))
    assertResult(Vector(0, 0, 0, 1, 1, 0))(bits(q3))
    assertResult(Vector(1, 1, 1, 1, 1, 1))(bits(q4))
    assertResult(Vector(1, 1, 1, 0, 0, 1))(bits(q5))
    assertResult(Vector(1, 1, 1, 0, 0, 1))(bits(q6))
    assertResult(Vector(6L, 3L, 2L, 6L, 4L, 4L))(Vector(q1, q2, q3, q4, q5, q6).map(_.value))
  }

  test("B1 (D2): 'has a family' is blocking-key-v1 section 3") {
    assertResult(Some("plato"))(BlockingText.name("plato").family)
    assertResult(None)(BlockingText.name(", ana").family)
    assertResult(None)(BlockingText.name("0001").family)
    assert(
      CompletenessChecklist.of(Some(2021), Vector("王伟"), false, false, false).allAuthorsHaveFamily
    )
    assert(
      !CompletenessChecklist
        .of(Some(2021), Vector("0001"), false, false, false)
        .allAuthorsHaveFamily
    )
  }

  test("K from a candidate-side-v2 side equals K from its values") {
    val ids = Vector(SideBuilders.ident(IdentifierNamespace.Doi, "10.9999/syn.q1"))
    val side = SideBuildersV2.work2(
      dblp("conf/syn/Q1"),
      "a synthetic paper",
      Some(2020),
      Vector("ana lopez", "bo chen", "carl diaz"),
      Some("syn venue"),
      ids
    )
    assertResult(Right(q1))(CompletenessChecklist.fromSide(side, true, true))
    val m = SideBuildersV2.mention2(
      oa("W9300002", "synthetic-snapshot-2"),
      "a synthetic paper",
      Some(2021),
      Vector("maria lopez", ", ana"),
      0
    )
    assertResult(Right(q2))(CompletenessChecklist.fromSide(m, false, true))
    // K5 on a MENTION side is the new VN presence value: Q2 with a venue is 4
    assertResult(4L)(ok(CompletenessChecklist.fromSide(m, true, true)).value)
  }

  private val qSnap = "synthetic-snapshot-2"
  private val side1 = workX(dblp("conf/syn/Q1"), None, None, q1)
  private val side2 = workX(oa("W9300002", qSnap), None, None, q2)
  private val side3 = workX(oa("W9300003", qSnap), None, None, q3)
  private val side4 = workX(crossref("10.9999/syn.q4", "synthetic-snapshot-3"), None, None, q4)
  private val side5 = workX(dblp("conf/syn/Q5"), None, None, q5)
  private val side6 = workX(oa("W9300006", qSnap), None, None, q6)

  private val kAndClass =
    Vector(
      "record.completenessLeft",
      "record.completenessRight",
      "source.classLeft",
      "source.classRight"
    )

  test("C1, C2, C3, C6, C7: completeness and source class of WORK pairs") {
    assertResult(Vector(P(6), P(3), P(1), P(3)))(cells(features(side1, side2), kAndClass))
    assertResult(Vector(P(4), P(2), P(1), P(3)))(cells(features(side5, side3), kAndClass))
    assertResult(Vector(P(6), P(3), P(2), P(3)))(cells(features(side4, side2), kAndClass))
    assertResult(Vector(P(6), P(4), P(1), P(3)))(cells(features(side1, side6), kAndClass))
    assertResult(Vector(P(6), P(4), P(2), P(3)))(cells(features(side4, side6), kAndClass))
  }

  test("C1 on MENTION sides: K of the mentions' works and SC of their sources") {
    val l = mentionX(dblp("conf/syn/Q1"), 0, "ana lopez", None, q1)
    val r = mentionX(oa("W9300002", qSnap), 0, "maria lopez", None, q2)
    val (x, y) = if (UnsignedUtf8.compare(l.subjectId, r.subjectId) < 0) (l, r) else (r, l)
    val expected =
      if (x eq l) Vector(P(6), P(3), P(1), P(3)) else Vector(P(3), P(6), P(3), P(1))
    assertResult(expected)(cells(features(x, y), kAndClass))
  }

  // ---- side validation (section 7, C4) -------------------------------------------------------------

  test("C4: a side with source type ORCID or SEMANTIC_SCHOLAR is invalid") {
    val orcid =
      ok(SourceRef.create(SourceType.Orcid, "synthetic-snapshot-cf3", "0000-0002-1825-0097"))
    val s2 = ok(SourceRef.create(SourceType.SemanticScholar, "synthetic-snapshot-cf3", "9900001"))
    Vector(orcid, s2).foreach { src =>
      val r =
        SideExtrasV3.create(
          SourceSubjectKind.Work,
          "openalex:W9000001",
          src,
          None,
          None,
          anyK,
          V1,
          None
        )
      assert(r.isLeft)
      assert(r.fold(es => es.exists(_.path == "source.sourceType"), _ => false))
    }
    val s2Work =
      SideExtrasV3.create(SourceSubjectKind.Work, workIdOf(s2), s2, None, None, anyK, V1, None)
    assert(s2Work.isLeft)
  }

  test("section 7: RF, CB and OWN rules of a side") {
    val src = oa("W9000007", "synthetic-snapshot-cf3")
    val id = workIdOf(src)
    def make(rf: Refs, cb: Refs, kind: SourceSubjectKind = SourceSubjectKind.Work) =
      SideExtrasV3.create(kind, id, src, rf, cb, anyK, V1, None)
    assert(make(Some(Vector(ow("W9100016"))), Some(Vector())).isRight)
    assert(make(None, None).isRight)
    // RF present but empty
    assert(make(Some(Vector()), None).isLeft)
    // D2: RF or CB containing the side's own OWN
    assert(make(Some(Vector(ow("W9000007"), ow("W9100016"))), None).isLeft)
    assert(make(None, Some(Vector(ow("W9000007")))).isLeft)
    // wrong namespace, value not a fixed point
    assert(make(Some(Vector(doi("10.9999/syn.0001"))), None).isLeft)
    assert(make(Some(Vector(ow("https://openalex.org/W9100016"))), None).isLeft)
    // not strictly ascending, repeated
    assert(make(Some(Vector(ow("W9100017"), ow("W9100016"))), None).isLeft)
    assert(make(Some(Vector(ow("W9100016"), ow("W9100016"))), None).isLeft)
    // subject must be the work of the source
    assert(
      SideExtrasV3
        .create(SourceSubjectKind.Work, "openalex:W9000008", src, None, None, anyK, V1, None)
        .isLeft
    )
    // DBLP: the placeholder is not a key
    val d = dblp("conf/syn/A20")
    assert(
      SideExtrasV3
        .create(
          SourceSubjectKind.Work,
          workIdOf(d),
          d,
          Some(Vector(dk("..."))),
          None,
          anyK,
          V1,
          None
        )
        .isLeft
    )
    // Crossref OWN must be a fixed point of the doi rule
    val upper = crossref("10.9999/SYN.0001", "synthetic-snapshot-cf3")
    assert(
      SideExtrasV3
        .create(SourceSubjectKind.Work, workIdOf(upper), upper, None, None, anyK, V1, None)
        .isLeft
    )
    // MENTION: no CB, K2 is 1
    val m = mentionX(src, 0, "ana lopez", None)
    assert(
      SideExtrasV3
        .create(SourceSubjectKind.Mention, m.subjectId, src, None, Some(Vector()), anyK, V1, None)
        .isLeft
    )
    val noTeam = CompletenessChecklist.of(Some(2020), Vector(), false, false, false)
    assert(
      SideExtrasV3
        .create(SourceSubjectKind.Mention, m.subjectId, src, None, None, noTeam, V1, None)
        .isLeft
    )
    assert(SideExtrasV3.create(SourceSubjectKind.Topic, id, src, None, None, anyK, V1, None).isLeft)
    assert(make(null, None).isLeft)
  }

  test("O1 (record 895): null or unpaired-surrogate elements are refused, never thrown") {
    val unpaired = 0xd800.toChar.toString
    val src = oa("W9000007", "synthetic-snapshot-cf3")
    val id = workIdOf(src)
    def make(rf: Refs, cb: Refs) =
      SideExtrasV3.create(SourceSubjectKind.Work, id, src, rf, cb, anyK, V1, None)
    val bad = Vector(
      Vector(ow(unpaired), ow("W9100016")),
      Vector(ow("W9100016"), ow(unpaired)),
      Vector(ow(null), ow("W9100016")),
      Vector(ow("W9100016"), ow(null)),
      Vector(ReferenceElement(null, "W9100016"), ow("W9100017"))
    )
    bad.foreach { elements =>
      withClue(elements.toString + ": ") {
        assert(make(Some(elements), None).isLeft)
        assert(make(None, Some(elements)).isLeft)
        assert(!ReferenceElement.isStrictlyAscending(elements))
      }
    }
    assert(!ReferenceElement.isStrictlyAscending(null))
    assert(!ReferenceElement.isStrictlyAscending(Vector(null, ow("W9100016"))))
    assert(ReferenceElement.isStrictlyAscending(Vector(ow("W9100016"), ow("W9100017"))))
    // citerSets: a reference list of two or more with such an element is refused, not thrown
    val s = "synthetic-snapshot-cf3-o1"
    bad.foreach { elements =>
      withClue(elements.toString + ": ") {
        assert(
          CandidateFeaturesV3Draft
            .citerSets(Vector(oa("W9000001", s) -> Some(elements)), sliceReadsReferences = true)
            .isLeft
        )
      }
    }
    // valid sides are unchanged
    assert(make(Some(Vector(ow("W9100016"), ow("W9100017"))), Some(Vector())).isRight)
  }

  // ---- unwired -------------------------------------------------------------------------------------

  test("the DRAFT label is wired into nothing: allowlists, label pairs, bindings, side codecs") {
    assertResult("candidate-features-v3")(V3)
    assert(!CandidateFeatures.supported.contains(V3))
    assert(!CandidateFeatures.labelPairs.exists(_._2 == V3))
    assertResult(None)(CandidateFeatures.bindingFor(V3))
    assertResult(None)(CandidateFeatures.catalog(V3, SourceSubjectKind.Work))
    assert(!BlockingPolicy.supported.contains("blocking-key-v3"))
    assert(!CandidateFeatures.isLabelPair("blocking-key-v3", V3))
    assert(!CandidateFeatures.isLabelPair(BlockingPolicy.VersionV2, V3))
    assertResult(
      Vector(
        BlockingPolicy.Version -> CandidateFeatures.Version,
        BlockingPolicy.VersionV2 -> CandidateFeatures.VersionV2
      )
    )(CandidateFeatures.labelPairs)
    val src = oa("W9000001", "synthetic-snapshot-2")
    val side = CandidateSide.create(
      SourceSubjectKind.Work,
      workIdOf(src),
      None,
      None,
      "a synthetic paper",
      Some(2020),
      Vector("ana lopez"),
      Vector(),
      Vector(),
      None,
      Vector(),
      BlockingPolicy.VersionV2,
      V3,
      SideBuildersV2.prov2(src)
    )
    assert(side.isLeft)
  }
}
