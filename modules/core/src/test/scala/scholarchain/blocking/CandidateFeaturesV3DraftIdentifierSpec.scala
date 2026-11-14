package scholarchain.blocking

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain._

import SideBuilders.workIdOf
import SideBuildersV3._

/** DRAFT `candidate-features-v3` D7 (SHA-256 a0479ed8...f7b4; D6 a7a0835f...2bdd plus IX18 and
  * IX19; work order 5A-DOM-876, record 885; consult advisories of record 893), written against the
  * DRAFT `exact-identifier-v2` D6 (3c90056e...9d80), checked by hand against the policy text: the
  * bound identifier label (section 2.7, PC-48, PC-49), the value sets and the `DX` differences
  * (2.8), the restated conflict scopes (2.9), the five identifier entries (section 4 entries 14,
  * 15, 20, 21, 22), the D6 invariants of 4.1, the side validation of section 7 (D6), the vectors
  * IX1 to IX17 of 9.7, and IX18 and IX19, the pair x × y of review record 886 F2 under both
  * bindings (named IX18 and IX19 as in CF3 D7). Every work's value sets are derived from its source
  * values through the DRAFT router, not typed in. Every value is synthetic. The code under test is
  * unwired: no run, configuration or codec reaches it.
  *
  * Shared test source for the `core` and `core212` variants.
  */
class CandidateFeaturesV3DraftIdentifierSpec extends AnyFunSuite {
  import CandidateFeaturesV3DraftIdentifierSpec.Work97
  import Fixtures.ok
  import IdentifierNamespaceV2Draft._

  private val DblpSnap = "synthetic-snapshot-cf3-9-7-dblp"
  private val OaSnap = "synthetic-snapshot-cf3-9-7-openalex"

  // ---- the works of section 9.7, routed from their source values ----------------------------------

  private def observedOf(outcomes: Vector[RouteOutcomeV2Draft]) =
    outcomes.collect { case RouteOutcomeV2Draft.Observed(ns, v, _) => (ns, v) }

  private def route(kind: RouterInputV2Draft, u: String): RouteOutcomeV2Draft =
    ok(IdentifierRouterV2Draft.route(kind, u))

  /** A DBLP work: every `sourceUrls[j]` routed as a DBLP link. Under v1, `DX` is every v1 `doi`
    * normalized value of a link (J03 v1).
    */
  private def dblpWork(key: String, urls: String*): Work97 =
    Work97(
      ok(SourceRef.create(SourceType.Dblp, DblpSnap, key)),
      observedOf(urls.toVector.map(route(RouterInputV2Draft.DblpLink, _))),
      UnsignedUtf8.sorted(
        urls.toVector
          .flatMap(SourceIdentifierNormalization.normalize(IdentifierNamespace.Doi, _).toList)
          .distinct
      )
    )

  /** An OpenAlex work: its `doi` as a dedicated DOI field and its location values through the
    * work-level routing (EI-PC-10). Under v1, `DX` is the v1 value of `doi`; v1 reads no location.
    */
  private def oaWork(
      w: String,
      doiField: Option[String],
      locations: Vector[String] = Vector(),
      primaryPdf: Option[String] = None
  ): Work97 = {
    val fromDoi = doiField.toVector.map(route(RouterInputV2Draft.DedicatedDoiField, _))
    val fromLocations = ok(
      IdentifierRouterV2Draft.routeOpenAlexWork(
        OpenAlexWorkLocationsV2Draft(
          locations.map(u => OpenAlexLocationUrlsV2Draft(Some(u), None)),
          primaryPdf.map(u => OpenAlexLocationUrlsV2Draft(None, Some(u))),
          None
        )
      )
    ).map(_.outcome)
    Work97(
      ok(SourceRef.create(SourceType.OpenAlex, OaSnap, w)),
      observedOf(fromDoi ++ fromLocations),
      doiField.toVector.flatMap(
        SourceIdentifierNormalization.normalize(IdentifierNamespace.Doi, _).toList
      )
    )
  }

  private val hex1 = "0123456789abcdef0123456789abcdef01234567"
  private val hex2 = "89abcdef0123456789abcdef0123456789abcdef"

  private val a = dblpWork("conf/syn/Lee21", "https://arxiv.org/abs/2101.00001")
  private val b = oaWork("W9000021", Some("https://doi.org/10.48550/arXiv.2101.00001"))
  private val c = dblpWork(
    "journals/syn/Lee22",
    "https://doi.org/10.9999/syn.0201",
    "https://arxiv.org/abs/2101.00005"
  )
  private val d = oaWork("W9000022", Some("10.48550/arxiv.2101.00005"))
  private val e = dblpWork("conf/syn/Kim21", "https://arxiv.org/abs/2101.00006")
  private val f =
    oaWork("W9000023", Some("10.9999/syn.0202"), Vector("https://arxiv.org/abs/2101.00007"))
  private val g = dblpWork("data/syn/Tool20", "https://github.com/Owner/Tool")
  private val h = oaWork(
    "W9000024",
    None,
    Vector("https://zenodo.org/records/9000003", "https://github.com/owner/tool.git")
  )
  private val i = dblpWork("data/syn/Tool21", "https://doi.org/10.5281/zenodo.9000004")
  private val j = oaWork("W9000025", None, Vector("https://gitlab.com/group/other"))
  private val k =
    dblpWork("conf/syn/Ng21", "https://www.semanticscholar.org/paper/" + hex1)
  private val l =
    oaWork("W9000026", None, Vector("https://api.semanticscholar.org/CorpusID:9000001"))
  private val m = dblpWork("conf/syn/Ito21", "https://doi.org/10.9999/syn.0203")
  private val n = oaWork("W9000027", None, Vector("https://doi.org/10.9999/syn.0203"))
  private val o = dblpWork("conf/syn/Ota21", "https://arxiv.org/abs/2101.00008")
  private val p =
    oaWork("W9000028", None, primaryPdf = Some("https://arxiv.org/pdf/2101.00008v1"))
  private val q = dblpWork("conf/syn/Pub21", "https://arxiv.org/abs/2101.00009")
  private val q2 = dblpWork("journals/syn/Pre21", "https://arxiv.org/abs/2101.00009")
  private val r = oaWork("W9000029", Some("10.48550/arxiv.2101.00009"))
  private val s = dblpWork("conf/syn/Abe21", "https://arxiv.org/abs/2101.00010")
  private val t = oaWork(
    "W9000030",
    Some("10.48550/arXiv.2101.00010"),
    Vector("https://arxiv.org/abs/2101.00011")
  )
  private val u = dblpWork(
    "conf/syn/Use21",
    "https://github.com/owner/tool",
    "https://gitlab.com/group/tool2"
  )
  private val v = dblpWork("conf/syn/Sato21", "https://doi.org/10.9999/syn.0204")
  private val w =
    oaWork("W9000031", None, Vector("https://www.semanticscholar.org/paper/" + hex2))
  private val w2 =
    oaWork("W9000032", None, Vector("https://www.semanticscholar.org/paper/" + hex2))
  private val x = dblpWork("journals/syn/Ode21", "https://doi.org/10.48550/arXiv.2101.00012")
  private val y = oaWork("W9000033", Some("10.48550/arxiv.2101.00012"))

  private val works: Vector[(String, Work97)] = Vector(
    "a" -> a,
    "b" -> b,
    "c" -> c,
    "d" -> d,
    "e" -> e,
    "f" -> f,
    "g" -> g,
    "h" -> h,
    "i" -> i,
    "j" -> j,
    "k" -> k,
    "l" -> l,
    "m" -> m,
    "n" -> n,
    "o" -> o,
    "p" -> p,
    "q" -> q,
    "q'" -> q2,
    "r" -> r,
    "s" -> s,
    "t" -> t,
    "u" -> u,
    "v" -> v,
    "w" -> w,
    "w'" -> w2,
    "x" -> x,
    "y" -> y
  )

  // The conflicts of 9.7 under v2 ("No other conflict exists in either snapshot").
  private val k1 = IdentifierConflictV3Draft(
    ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot,
    Arxiv,
    SourceType.Dblp,
    DblpSnap,
    None,
    None,
    Some("2101.00009")
  )
  private val s1 = IdentifierConflictV3Draft(
    ExactConflictKind.MultipleValuesOnSubject,
    Arxiv,
    SourceType.OpenAlex,
    OaSnap,
    Some("W9000030"),
    Some("openalex:W9000030"),
    None
  )
  private val k2 = IdentifierConflictV3Draft(
    ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot,
    SemanticScholarPaper,
    SourceType.OpenAlex,
    OaSnap,
    None,
    None,
    Some(hex2)
  )
  private val conflictsV2 = Vector(k1, s1, k2)

  /** `C(x)` of a WORK under the v2 binding (section 2.9). */
  private def cV2(wk: Work97): Vector[IdentifierConflictV3Draft] =
    ok(
      ConflictScopesV3Draft.conflictSet(
        conflictsV2,
        SourceSubjectKind.Work,
        wk.subjectId,
        wk.source,
        wk.observations
      )
    )

  // ---- the works table ------------------------------------------------------------------------------

  test("9.7 works: AX, S2P, S2C, RU and DX under v2 and v1, derived through the router") {
    val zen3 = "https://zenodo.org/records/9000003"
    val tool = "https://github.com/owner/tool"
    // (AX, S2P, S2C, RU, DX v2, DX v1)
    type Row = (
        Vector[String],
        Vector[String],
        Vector[String],
        Vector[String],
        Vector[String],
        Vector[String]
    )
    val none = Vector.empty[String]
    def ax(vs: String*) = vs.toVector
    val expected: Map[String, Row] = Map(
      "a" -> ((ax("2101.00001"), none, none, none, none, none)),
      "b" -> ((ax("2101.00001"), none, none, none, none, ax("10.48550/arxiv.2101.00001"))),
      "c" -> ((ax("2101.00005"), none, none, none, ax("10.9999/syn.0201"), ax("10.9999/syn.0201"))),
      "d" -> ((ax("2101.00005"), none, none, none, none, ax("10.48550/arxiv.2101.00005"))),
      "e" -> ((ax("2101.00006"), none, none, none, none, none)),
      "f" -> ((ax("2101.00007"), none, none, none, ax("10.9999/syn.0202"), ax("10.9999/syn.0202"))),
      "g" -> ((none, none, none, ax(tool), none, none)),
      "h" -> ((none, none, none, ax(tool, zen3), none, none)),
      "i" -> ((
        none,
        none,
        none,
        ax("https://zenodo.org/records/9000004"),
        none,
        ax("10.5281/zenodo.9000004")
      )),
      "j" -> ((none, none, none, ax("https://gitlab.com/group/other"), none, none)),
      "k" -> ((none, ax(hex1), none, none, none, none)),
      "l" -> ((none, none, ax("9000001"), none, none, none)),
      "m" -> ((none, none, none, none, ax("10.9999/syn.0203"), ax("10.9999/syn.0203"))),
      "n" -> ((none, none, none, none, none, none)),
      "o" -> ((ax("2101.00008"), none, none, none, none, none)),
      "p" -> ((ax("2101.00008"), none, none, none, none, none)),
      "q" -> ((ax("2101.00009"), none, none, none, none, none)),
      "q'" -> ((ax("2101.00009"), none, none, none, none, none)),
      "r" -> ((ax("2101.00009"), none, none, none, none, ax("10.48550/arxiv.2101.00009"))),
      "s" -> ((ax("2101.00010"), none, none, none, none, none)),
      "t" -> ((
        ax("2101.00010", "2101.00011"),
        none,
        none,
        none,
        none,
        ax("10.48550/arxiv.2101.00010")
      )),
      "u" -> ((none, none, none, ax(tool, "https://gitlab.com/group/tool2"), none, none)),
      "v" -> ((none, none, none, none, ax("10.9999/syn.0204"), ax("10.9999/syn.0204"))),
      "w" -> ((none, ax(hex2), none, none, none, none)),
      "w'" -> ((none, ax(hex2), none, none, none, none)),
      "x" -> ((ax("2101.00012"), none, none, none, none, ax("10.48550/arxiv.2101.00012"))),
      "y" -> ((ax("2101.00012"), none, none, none, none, ax("10.48550/arxiv.2101.00012")))
    )
    assertResult(27)(works.size)
    works.foreach { case (name, wk) =>
      withClue(name + ": ") {
        val st = wk.sets
        assertResult(expected(name))(
          (st.arxiv, st.s2Paper, st.s2Corpus, st.repository, wk.dxV2, wk.dxV1)
        )
        // 2.8: DX under v2 is DX under v1 minus the routed-prefix values; no work gains a DOI
        assertResult(wk.dxV1.filterNot(ExactIdentifierRulesV2Draft.isRoutedDoi))(wk.dxV2)
      }
    }
  }

  test("2.9: the conflicts of 9.7 and their scopes; no other conflict contains a work") {
    assertResult(Vector(k1))(cV2(q))
    assertResult(Vector(k1))(cV2(q2))
    assertResult(Vector(s1))(cV2(t))
    assertResult(Vector(k2))(cV2(w))
    assertResult(Vector(k2))(cV2(w2))
    works.filterNot(x => Set("q", "q'", "t", "w", "w'").contains(x._1)).foreach { case (nm, wk) =>
      withClue(nm + ": ")(assertResult(Vector())(cV2(wk)))
    }
  }

  // ---- WORK pairs IX1 to IX14, IX18, IX19 ------------------------------------------------------------

  private val title = "a synthetic study of identifiers"
  private val authors = Vector("maria lopez", "ana chen")

  private def conflictIds(count: Int): Vector[ExactConflictId] =
    (1 to count).toVector.map(i => ok(ExactConflictId.parse("exc1:" + f"$i%032x")))

  /** The WIDV identifiers of a work under a binding: its `DX` and, for OpenAlex, its own work ID.
    */
  private def widv(
      wk: Work97,
      binding: IdentifierBindingV3Draft
  ): Vector[CandidateSideIdentifier] = {
    val dx = if (binding == V2) wk.dxV2 else wk.dxV1
    val oaId =
      if (wk.source.sourceType == SourceType.OpenAlex)
        Vector(SideBuilders.ident(IdentifierNamespace.OpenAlexWork, wk.source.recordId))
      else Vector()
    dx.map(SideBuilders.ident(IdentifierNamespace.Doi, _)) ++ oaId
  }

  /** The `candidate-side-v2` WORK side of a work under a binding: `DX`/`WIDV` and `C(x)` of that
    * binding. A `-v2` conflict has no ID scheme yet, so `C(x)` is carried by stand-in `exc1` IDs of
    * the same count; only the count is read (`exactId.conflicts*`).
    */
  private def workSide(wk: Work97, binding: IdentifierBindingV3Draft): CandidateSide = {
    val conflicts = if (binding == V2) cV2(wk).size else 0
    ok(
      CandidateSide.create(
        SourceSubjectKind.Work,
        wk.subjectId,
        None,
        None,
        title,
        Some(2021),
        authors,
        ok(CandidateSide.sortedIdentifiers(widv(wk, binding))),
        conflictIds(conflicts),
        None,
        Vector(),
        SideBuildersV2.B2,
        SideBuildersV2.F2,
        SideBuildersV2.prov2(wk.source)
      )
    )
  }

  private def workExtras(
      wk: Work97,
      side: CandidateSide,
      binding: IdentifierBindingV3Draft
  ): SideExtrasV3 =
    ok(
      SideExtrasV3.create(
        SourceSubjectKind.Work,
        wk.subjectId,
        wk.source,
        None,
        None,
        ok(CompletenessChecklist.fromSide(side, false, true)),
        binding,
        if (binding == V2) Some(wk.sets) else None
      )
    )

  private def workPair(
      lw: Work97,
      rw: Work97,
      binding: IdentifierBindingV3Draft
  ): Map[String, CandidateFeature] = {
    assert(UnsignedUtf8.compare(lw.subjectId, rw.subjectId) < 0, "listed left is canonical left")
    val (ls, rs) = (workSide(lw, binding), workSide(rw, binding))
    ok(
      CandidateFeaturesV3Draft.compute(
        ls,
        rs,
        workExtras(lw, ls, binding),
        workExtras(rw, rs, binding)
      )
    ).map(x => x.name -> x).toMap
  }

  /** The column order of the 9.7 WORK table. */
  private val ixColumns = Vector(
    "exactId.arxivDisjoint",
    "exactId.arxivShared",
    "exactId.repositoryShared",
    "exactId.s2CorpusShared",
    "exactId.s2PaperShared",
    "exactId.doiDisjoint",
    "exactId.doiShared",
    "exactId.conflictsLeft",
    "exactId.conflictsRight"
  )

  private def ix(lw: Work97, rw: Work97, binding: IdentifierBindingV3Draft): Vector[Cell] =
    cells(workPair(lw, rw, binding), ixColumns)

  test("IX1, IX2: a × b, one pair under both bindings; the routed arXiv DOI leaves DX") {
    assertResult(Vector(P(0), P(1), MB, MB, MB, MB, MB, P(0), P(0)))(ix(a, b, V2))
    assertResult(Vector(NA, NA, NA, NA, NA, ML, ML, P(0), P(0)))(ix(a, b, V1))
  }

  test("IX3, IX4: c × d; under v1 the preprint's arXiv DOI gives doiDisjoint 1") {
    assertResult(Vector(P(0), P(1), MB, MB, MB, MR, MR, P(0), P(0)))(ix(c, d, V2))
    assertResult(Vector(NA, NA, NA, NA, NA, P(1), P(0), P(0), P(0)))(ix(c, d, V1))
  }

  test("IX5 to IX10 under v2") {
    assertResult(Vector(P(1), P(0), MB, MB, MB, ML, ML, P(0), P(0)))(ix(e, f, V2)) // IX5
    assertResult(Vector(MB, MB, P(1), MB, MB, MB, MB, P(0), P(0)))(ix(g, h, V2)) // IX6
    assertResult(Vector(MB, MB, P(0), MB, MB, MB, MB, P(0), P(0)))(ix(i, j, V2)) // IX7
    assertResult(Vector(MB, MB, MB, ML, MR, MB, MB, P(0), P(0)))(ix(k, l, V2)) // IX8 (S15)
    assertResult(Vector(MB, MB, MB, MB, MB, MR, MR, P(0), P(0)))(ix(m, n, V2)) // IX9
    assertResult(Vector(P(0), P(1), MB, MB, MB, MB, MB, P(0), P(0)))(ix(o, p, V2)) // IX10
  }

  test(
    "IX7 note: under v1, i has DX = {10.5281/zenodo.9000004} and the DOI entries MISSING_RIGHT"
  ) {
    assertResult(Vector(MR, MR))(
      cells(workPair(i, j, V1), Vector("exactId.doiDisjoint", "exactId.doiShared"))
    )
  }

  test("IX9 note: n's location DOI is counted, never observed, under both bindings") {
    assertResult(Vector(MR, MR))(
      cells(workPair(m, n, V1), Vector("exactId.doiDisjoint", "exactId.doiShared"))
    )
  }

  test("IX10 note: p's AX comes from primary_location (EI-PC-10); D5 would have given {}") {
    assertResult(Vector("2101.00008"))(p.sets.arxiv)
    assert(p.observed.nonEmpty)
  }

  test("IX11 to IX14 under v2: the restated conflict scopes enter exactId.conflicts*") {
    assertResult(Vector(P(0), P(1), MB, MB, MB, MB, MB, P(1), P(0)))(ix(q, r, V2)) // IX11
    assertResult(Vector(P(0), P(1), MB, MB, MB, MB, MB, P(0), P(1)))(ix(s, t, V2)) // IX12
    assertResult(Vector(MB, MB, P(1), MB, MB, MB, MB, P(0), P(0)))(ix(u, h, V2)) // IX13
    assertResult(Vector(MB, MB, MB, MB, ML, MR, MR, P(0), P(1)))(ix(v, w, V2)) // IX14
  }

  test("IX11, IX12 notes: under v1 the conflict counts are 0 (no arxiv namespace, no location)") {
    val counts = Vector("exactId.conflictsLeft", "exactId.conflictsRight")
    assertResult(Vector(P(0), P(0)))(cells(workPair(q, r, V1), counts))
    assertResult(Vector(P(0), P(0)))(cells(workPair(s, t, V1), counts))
  }

  test("IX18 (F2, review 886): x × y under exact-identifier-v2") {
    assertResult(Vector(P(0), P(1), MB, MB, MB, MB, MB, P(0), P(0)))(ix(x, y, V2))
  }

  test("IX19 (F2, review 886): x × y under exact-identifier-v1") {
    assertResult(Vector(NA, NA, NA, NA, NA, P(0), P(1), P(0), P(0)))(ix(x, y, V1))
  }

  // ---- MENTION pairs and one side: IX15 to IX17 ------------------------------------------------------

  /** A mention at position 0 of each work, named so that the listed left is the canonical left. */
  private def mentionPair(
      lw: Work97,
      rw: Work97,
      binding: IdentifierBindingV3Draft
  ): Map[String, CandidateFeature] = {
    val (ln, rn) = listedNames(lw.source, 0, rw.source, 0)
    def side(wk: Work97, name: String) =
      SideBuildersV2.mention2(
        wk.source,
        title,
        Some(2021),
        Vector(name),
        0,
        Vector(),
        widv(wk, binding)
      )
    val (ls, rs) = (side(lw, ln), side(rw, rn))
    // 2.9: a mention's C(x) never holds its work's conflicts (k1 is a K conflict: WORKs only)
    Vector(ls -> lw, rs -> rw).foreach { case (sd, wk) =>
      val obs = wk.observed.map { case (ns, vl) =>
        IdentifierObservationV3Draft(SourceSubjectKind.Mention, sd.subjectId, ns, vl, wk.source)
      }
      assertResult(Vector())(
        ok(
          ConflictScopesV3Draft.conflictSet(
            conflictsV2,
            SourceSubjectKind.Mention,
            sd.subjectId,
            wk.source,
            obs
          )
        )
      )
      assertResult(Vector())(sd.conflictIds)
    }
    def extras(sd: CandidateSide) =
      ok(
        SideExtrasV3.create(
          SourceSubjectKind.Mention,
          sd.subjectId,
          sd.source,
          None,
          None,
          ok(CompletenessChecklist.fromSide(sd, false, true)),
          binding,
          None
        )
      )
    ok(CandidateFeaturesV3Draft.compute(ls, rs, extras(ls), extras(rs))).map(z => z.name -> z).toMap
  }

  test("IX15: mentions on q × r under v2: conflicts 0 and 0, work.exactIdShared MISSING_LEFT") {
    val fs = mentionPair(q, r, V2)
    assertResult(Vector(P(0), P(0), ML))(
      cells(fs, Vector("exactId.conflictsLeft", "exactId.conflictsRight", "work.exactIdShared"))
    )
    assertResult(29)(fs.size)
  }

  test("IX16: mentions on x × y: work.exactIdShared PRESENT 1 under v1, MISSING_LEFT under v2") {
    assertResult(Vector(P(1)))(cells(mentionPair(x, y, V1), Vector("work.exactIdShared")))
    assertResult(Vector(ML))(cells(mentionPair(x, y, V2), Vector("work.exactIdShared")))
    // no MENTION entry reads AX: nothing replaces the lost value
    assert(!mentionPair(x, y, V2).keys.exists(_.contains("arxiv")))
  }

  test("IX17: side Q7, K = 6 under v1 (K4 = 1), K = 5 under v2 (DX = {}); SC = 1 under both") {
    val q7 = dblpWork("journals/syn/Q7", "https://doi.org/10.48550/arXiv.2101.00013")
    def kOf(binding: IdentifierBindingV3Draft): Long = {
      val dx = if (binding == V2) q7.dxV2 else q7.dxV1
      val side = SideBuildersV2.work2(
        q7.source,
        title,
        Some(2021),
        Vector("maria lopez", "ana chen"),
        Some("synthetic venue"),
        dx.map(SideBuilders.ident(IdentifierNamespace.Doi, _))
      )
      ok(CompletenessChecklist.fromSide(side, true, true)).value
    }
    assertResult(6L)(kOf(V1))
    assertResult(5L)(kOf(V2))
    assertResult(Some(SourceClass.CuratedBibliography))(
      SourceClass.forSourceType(q7.source.sourceType)
    )
  }

  // ---- 4.1 (D6) invariants and section 2.7 -----------------------------------------------------------

  private val identifierNames = CandidateFeaturesV3Draft.identifierEntries.map(_.name)

  test("4.1 (D6): identifier invariants over every canonical pair of the 9.7 works") {
    var checked = 0
    for {
      (_, lw) <- works
      (_, rw) <- works
      if UnsignedUtf8.compare(lw.subjectId, rw.subjectId) < 0
      binding <- IdentifierBindingV3Draft.values
    } {
      val fs = workPair(lw, rw, binding)
      def st(nm: String) = fs(nm).status
      withClue(lw.subjectId + " x " + rw.subjectId + " " + binding.label + ": ") {
        if (binding == V1)
          assert(identifierNames.forall(nm => st(nm) == FeatureStatus.NotApplicable))
        else {
          assert(identifierNames.forall(nm => st(nm) != FeatureStatus.NotApplicable))
          // the status depends only on which sides' sets are empty, never on comparability
          Vector[(String, WorkIdentifierSetsV3Draft => Vector[String])](
            "exactId.arxivDisjoint" -> (_.arxiv),
            "exactId.arxivShared" -> (_.arxiv),
            "exactId.repositoryShared" -> (_.repository),
            "exactId.s2CorpusShared" -> (_.s2Corpus),
            "exactId.s2PaperShared" -> (_.s2Paper)
          ).foreach { case (nm, sel) =>
            val (le, re) = (sel(lw.sets).isEmpty, sel(rw.sets).isEmpty)
            val expected =
              if (le && re) FeatureStatus.MissingBoth
              else if (le) FeatureStatus.MissingLeft
              else if (re) FeatureStatus.MissingRight
              else FeatureStatus.Present
            assertResult(expected)(st(nm))
          }
          // no DX element has a routed prefix under v2
          assert(!(lw.dxV2 ++ rw.dxV2).exists(ExactIdentifierRulesV2Draft.isRoutedDoi))
        }
        assertResult(st("exactId.arxivDisjoint"))(st("exactId.arxivShared"))
        if (st("exactId.arxivShared") == FeatureStatus.Present)
          assertResult(1L)(
            fs("exactId.arxivDisjoint").value.get + fs("exactId.arxivShared").value.get
          )
        fs.values.foreach(z => assertResult(z.status == FeatureStatus.Present)(z.value.isDefined))
      }
      checked += 1
    }
    assertResult(27 * 26 / 2 * 2)(checked)
  }

  test("4.1 (D6): comparability of section 2.4 does not reach the identifier entries") {
    // two OpenAlex sides (comparable) and a DBLP x OpenAlex pair (not comparable) with one shared
    // arxiv value: the citation entries differ, the identifier entries do not
    val sets =
      ok(WorkIdentifierSetsV3Draft.create(Vector("2101.00001"), Vector(), Vector(), Vector()))
    val oa1 = workX2(oa("W9000041", OaSnap), sets)
    val oa2 = workX2(oa("W9000042", OaSnap), sets)
    val db = workX2(SideBuilders.dblp("conf/syn/Cmp21"), sets)
    val comparable = features(oa1, oa2)
    val crossSource = features(db, oa1)
    assertResult(NA)(cells(crossSource, Vector("citation.refInter")).head)
    assert(cells(comparable, Vector("citation.refInter")).head != NA)
    assertResult(cells(comparable, identifierNames))(cells(crossSource, identifierNames))
    assertResult(Vector(P(0), P(1), MB, MB, MB))(cells(crossSource, identifierNames))
  }

  test("2.7 (PC-48, PC-49): v1 binding gives NOT_APPLICABLE; a pair never mixes two bindings") {
    val v1Side = workX(oa("W9000041", OaSnap), None, None)
    val v1Other = workX(oa("W9000042", OaSnap), None, None)
    assertResult(Vector.fill(5)(NA))(cells(features(v1Side, v1Other), identifierNames))
    val v2Other = workX2(oa("W9000042", OaSnap), WorkIdentifierSetsV3Draft.empty)
    val mixed = CandidateFeaturesV3Draft.newFeatures(v1Side, v2Other)
    assert(mixed.isLeft)
    assert(mixed.fold(es => es.exists(_.path == "right.identifierBinding"), _ => false))
    // the labels, and nothing else
    assertResult(Vector("exact-identifier-v1", "exact-identifier-v2"))(
      IdentifierBindingV3Draft.values.map(_.label)
    )
    assertResult(Some(V2))(IdentifierBindingV3Draft.fromLabel("exact-identifier-v2"))
    assertResult(None)(IdentifierBindingV3Draft.fromLabel("exact-identifier-v3"))
    assertResult(None)(IdentifierBindingV3Draft.fromLabel(null))
  }

  test("2.8, PC-50: the four sets are not carried values; the v2 entries ignore them") {
    val ls = workSide(a, V2)
    val rs = workSide(b, V2)
    val withSets = ok(
      CandidateFeaturesV3Draft.compute(ls, rs, workExtras(a, ls, V2), workExtras(b, rs, V2))
    )
    val v2 = ok(CandidateFeatures.compute(ls, rs))
    val v2Names = v2.map(_.name).toSet
    assertResult(v2)(withSets.filter(z => v2Names.contains(z.name)))
    // a Left fails here (record 893, V2)
    assertResult(Vector[ExactGroupId]())(ok(CandidateFeatures.exactGroupIds(ls, rs)))
  }

  // ---- section 7 (D6): side validation ---------------------------------------------------------------

  test("7 (D6): the identifier sets of a side under each binding") {
    val src = oa("W9000041", OaSnap)
    val id = workIdOf(src)
    def make(
        kind: SourceSubjectKind,
        subject: String,
        binding: IdentifierBindingV3Draft,
        sets: Option[WorkIdentifierSetsV3Draft]
    ) = SideExtrasV3.create(kind, subject, src, None, None, anyK, binding, sets)
    val empty = Some(WorkIdentifierSetsV3Draft.empty)
    assert(make(SourceSubjectKind.Work, id, V1, None).isRight)
    assert(make(SourceSubjectKind.Work, id, V1, empty).isLeft)
    assert(make(SourceSubjectKind.Work, id, V2, empty).isRight)
    assert(make(SourceSubjectKind.Work, id, V2, None).isLeft)
    val mention = mentionX(src, 0, "ana lopez", None).subjectId
    assert(make(SourceSubjectKind.Mention, mention, V2, None).isRight)
    assert(make(SourceSubjectKind.Mention, mention, V2, empty).isLeft)
    assert(make(SourceSubjectKind.Mention, mention, V1, None).isRight)
    assert(make(SourceSubjectKind.Work, id, null, None).isLeft)
    assert(make(SourceSubjectKind.Work, id, V2, null).isLeft)
  }

  test("7 (D6): each set element is a dedicated-context fixed point, strictly ascending") {
    def sets(ax: Vector[String], sp: Vector[String], sc: Vector[String], ru: Vector[String]) =
      WorkIdentifierSetsV3Draft.create(ax, sp, sc, ru)
    val nil = Vector.empty[String]
    assert(
      sets(
        Vector("2101.00001", "math/0309136"),
        Vector(hex1),
        Vector("9000001"),
        Vector("https://github.com/owner/repo")
      ).isRight
    )
    assert(sets(Vector("2101.00001v2"), nil, nil, nil).isLeft) // FP5: not a normalized form
    assert(sets(Vector("https://arxiv.org/abs/2101.00001"), nil, nil, nil).isLeft)
    assert(sets(Vector("2101.00002", "2101.00001"), nil, nil, nil).isLeft) // descending
    assert(sets(Vector("2101.00001", "2101.00001"), nil, nil, nil).isLeft) // repeated
    assert(sets(nil, Vector(hex1.toUpperCase(java.util.Locale.ROOT)), nil, nil).isLeft)
    assert(sets(nil, nil, Vector("CorpusId:9000001"), nil).isLeft)
    assert(sets(nil, nil, nil, Vector("https://github.com/Owner/Repo")).isLeft)
    assert(sets(nil, nil, nil, null).isLeft)
    // fromObservations reads the four new namespaces only, distinct and ascending
    val built = ok(
      WorkIdentifierSetsV3Draft.fromObservations(
        Vector(
          Arxiv -> "2101.00002",
          Doi -> "10.9999/syn.0001",
          Arxiv -> "2101.00001",
          Arxiv -> "2101.00002"
        )
      )
    )
    assertResult(Vector("2101.00001", "2101.00002"))(built.arxiv)
    assertResult(WorkIdentifierSetsV3Draft.empty)(
      ok(WorkIdentifierSetsV3Draft.fromObservations(Vector()))
    )
  }

  test("7 (D6): compute refuses a routed-prefix DX or WIDV value under a v2 binding only") {
    // x under v1 carries DX = {10.48550/arxiv.2101.00012}; with a v2 binding that side is invalid
    val ls = workSide(x, V1)
    val rs = workSide(y, V1)
    val lx = ok(
      SideExtrasV3.create(
        SourceSubjectKind.Work,
        x.subjectId,
        x.source,
        None,
        None,
        ok(CompletenessChecklist.fromSide(ls, false, true)),
        V2,
        Some(x.sets)
      )
    )
    val rx = workExtras(y, rs, V2)
    val refused = CandidateFeaturesV3Draft.compute(ls, rs, lx, rx)
    assert(refused.isLeft)
    assert(refused.fold(es => es.exists(_.path == "left.identifiers"), _ => false))
    assert(
      CandidateFeaturesV3Draft.compute(ls, rs, workExtras(x, ls, V1), workExtras(y, rs, V1)).isRight
    )
  }

  // ---- section 2.9: the restated scopes and the refused conflicts -------------------------------------

  test("2.9: conflict kinds by namespace (exact-identifier-v2 section 3.1)") {
    import ExactConflictKind._
    import ConflictScopesV3Draft.applies
    val s = IdentifierNamespaceV2Draft.values.filter(ns => applies(MultipleValuesOnSubject, ns))
    val kk =
      IdentifierNamespaceV2Draft.values.filter(ns => applies(KeyOnMultipleRecordsOfOneSnapshot, ns))
    val mm =
      IdentifierNamespaceV2Draft.values.filter(ns => applies(KeyOnMultipleSubjectsOfOneRecord, ns))
    assertResult(IdentifierNamespaceV2Draft.values.filterNot(_ == RepositoryUrl))(s)
    assertResult(Vector(Doi, OpenAlexWork, Arxiv, SemanticScholarPaper, SemanticScholarCorpus))(kk)
    assertResult(Vector(Orcid, OpenAlexAuthor))(mm)
    // the v1 namespaces keep v1's table
    IdentifierNamespaceV2Draft.values.filterNot(_.isNew).foreach { ns =>
      ExactConflictKind.values.foreach { kind =>
        assertResult(ExactConflictKind.applies(kind, ns.v1.get))(applies(kind, ns))
      }
    }
    assert(!applies(null, Arxiv) && !applies(MultipleValuesOnSubject, null))
  }

  test("2.9: a repository-url conflict or an M conflict in a new namespace refuses the binding") {
    val repoS = IdentifierConflictV3Draft(
      ExactConflictKind.MultipleValuesOnSubject,
      RepositoryUrl,
      SourceType.Dblp,
      DblpSnap,
      Some("conf/syn/Use21"),
      Some(u.subjectId),
      None
    )
    val repoK =
      k1.copy(namespace = RepositoryUrl, normalizedValue = Some("https://github.com/owner/tool"))
    val arxivM = k1.copy(
      kind = ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord,
      recordId = Some("conf/syn/Pub21")
    )
    val routedDoiK = k1.copy(namespace = Doi, normalizedValue = Some("10.48550/arxiv.2101.00009"))
    Vector(repoS, repoK, arxivM, routedDoiK).foreach { bad =>
      withClue(bad.toString + ": ") {
        assert(ConflictScopesV3Draft.conflictProblem(bad).isDefined)
        assert(
          ConflictScopesV3Draft
            .conflictSet(
              conflictsV2 :+ bad,
              SourceSubjectKind.Work,
              u.subjectId,
              u.source,
              u.observations
            )
            .isLeft
        )
      }
    }
    conflictsV2.foreach(z => assertResult(None)(ConflictScopesV3Draft.conflictProblem(z)))
  }

  /** Refused (Left) through conflictSet, never thrown, and never counted (record 893, V3). */
  private def refusedForScalars(bad: IdentifierConflictV3Draft, missing: String*): Unit = {
    val problem = ConflictScopesV3Draft.conflictProblem(bad)
    assert(problem.isDefined)
    missing.foreach(m => assert(problem.get.contains(m), problem.get))
    val set = ConflictScopesV3Draft.conflictSet(
      conflictsV2 :+ bad,
      SourceSubjectKind.Work,
      q.subjectId,
      q.source,
      q.observations
    )
    assert(set.isLeft)
    assert(
      !ConflictScopesV3Draft.contains(
        bad,
        SourceSubjectKind.Work,
        q.subjectId,
        q.source,
        q.observations
      )
    )
  }

  test("2.9 (V3): an S conflict lacking subjectId or recordId is refused, never thrown") {
    refusedForScalars(s1.copy(subjectId = None), "subjectId")
    refusedForScalars(s1.copy(recordId = None), "recordId")
    refusedForScalars(s1.copy(subjectId = None, recordId = None), "subjectId", "recordId")
    assertResult(None)(ConflictScopesV3Draft.conflictProblem(s1))
  }

  test("2.9 (V3): a K conflict lacking normalizedValue is refused, never thrown") {
    refusedForScalars(k1.copy(normalizedValue = None), "normalizedValue")
    refusedForScalars(k2.copy(normalizedValue = None), "normalizedValue")
    assertResult(None)(ConflictScopesV3Draft.conflictProblem(k1))
  }

  test("2.9 (V3): an M conflict lacking normalizedValue or recordId is refused, never thrown") {
    val orcidM = IdentifierConflictV3Draft(
      ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord,
      Orcid,
      SourceType.OpenAlex,
      OaSnap,
      Some("W9000041"),
      None,
      Some("0000-0002-1825-0097")
    )
    assertResult(None)(ConflictScopesV3Draft.conflictProblem(orcidM))
    refusedForScalars(orcidM.copy(normalizedValue = None), "normalizedValue")
    refusedForScalars(orcidM.copy(recordId = None), "recordId")
  }

  test("2.9 (V3): null members are refused, never thrown") {
    Vector(
      k1.copy(recordId = null),
      k1.copy(subjectId = null),
      k1.copy(normalizedValue = null),
      k1.copy(snapshot = null),
      k1.copy(sourceType = null)
    ).foreach(bad => refusedForScalars(bad))
  }

  private val unpaired = 0xd800.toChar.toString

  test("F1 (record 895): create refuses an unpaired surrogate or a null value; never throws") {
    val nil = Vector.empty[String]
    Vector(
      Vector(unpaired, "2101.00001"),
      Vector("2101.00001", unpaired),
      Vector(unpaired, unpaired + "x"),
      Vector(null, "2101.00001"),
      Vector("2101.00001", null),
      Vector("not-arxiv-b", "not-arxiv-a")
    ).foreach { values =>
      withClue(values.toString + ": ") {
        assert(WorkIdentifierSetsV3Draft.create(values, nil, nil, nil).isLeft)
        assert(WorkIdentifierSetsV3Draft.create(nil, values, nil, nil).isLeft)
        assert(WorkIdentifierSetsV3Draft.create(nil, nil, values, nil).isLeft)
        assert(WorkIdentifierSetsV3Draft.create(nil, nil, nil, values).isLeft)
      }
    }
    // valid sets are unchanged
    assert(
      WorkIdentifierSetsV3Draft.create(Vector("2101.00001", "2101.00002"), nil, nil, nil).isRight
    )
  }

  test(
    "F1 (record 895): fromObservations refuses null or unpaired-surrogate values before sorting"
  ) {
    Vector(
      Vector(Arxiv -> unpaired, Arxiv -> "2101.00001"),
      Vector(RepositoryUrl -> "https://github.com/owner/repo", RepositoryUrl -> unpaired),
      Vector(SemanticScholarPaper -> unpaired, SemanticScholarPaper -> hex1),
      Vector(SemanticScholarCorpus -> "9000001", SemanticScholarCorpus -> ""),
      Vector(Arxiv -> null, Arxiv -> "2101.00001"),
      Vector(Arxiv -> "2101.00001", Doi -> null)
    ).foreach { obs =>
      withClue(obs.toString + ": ") {
        assert(WorkIdentifierSetsV3Draft.fromObservations(obs).isLeft)
      }
    }
    // a value outside the four namespaces is not read, as before
    assertResult(Vector("2101.00001"))(
      ok(
        WorkIdentifierSetsV3Draft.fromObservations(
          Vector(Arxiv -> "2101.00001", Doi -> "10.9999/syn.0001")
        )
      ).arxiv
    )
  }

  test("F2 (record 895): Some(null), empty or non-token scope values count as missing") {
    Vector(Some(null), Some(""), Some("a b"), Some(unpaired)).foreach { bad =>
      withClue(bad.toString + ": ") {
        refusedForScalars(k1.copy(normalizedValue = bad), "normalizedValue")
        refusedForScalars(s1.copy(subjectId = bad), "subjectId")
        refusedForScalars(s1.copy(recordId = bad), "recordId")
        val orcidM = IdentifierConflictV3Draft(
          ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord,
          Orcid,
          SourceType.OpenAlex,
          OaSnap,
          Some("W9000041"),
          None,
          Some("0000-0002-1825-0097")
        )
        refusedForScalars(orcidM.copy(normalizedValue = bad), "normalizedValue")
        refusedForScalars(orcidM.copy(recordId = bad), "recordId")
        // a member the kind does not read is still refused when present but not a token
        refusedForScalars(k1.copy(subjectId = bad), "subjectId")
        refusedForScalars(s1.copy(normalizedValue = bad), "normalizedValue")
      }
    }
  }

  test("F2 (record 895): an empty or non-token snapshot is refused") {
    Vector("", "a b", unpaired).foreach { snap =>
      withClue("[" + snap + "]: ") {
        refusedForScalars(k1.copy(snapshot = snap), "snapshot")
        refusedForScalars(s1.copy(snapshot = snap), "snapshot")
      }
    }
    conflictsV2.foreach(z => assertResult(None)(ConflictScopesV3Draft.conflictProblem(z)))
  }

  test("2.9: S by subject and source, K for WORKs of the snapshot, M for MENTIONs of the record") {
    // S: the subject and its source must both match
    assert(
      ConflictScopesV3Draft.contains(s1, SourceSubjectKind.Work, t.subjectId, t.source, Vector())
    )
    assert(
      !ConflictScopesV3Draft.contains(
        s1,
        SourceSubjectKind.Work,
        r.subjectId,
        r.source,
        r.observations
      )
    )
    // K: a MENTION is never in a K conflict; another snapshot is not in its scope
    assert(
      !ConflictScopesV3Draft.contains(
        k1,
        SourceSubjectKind.Mention,
        q.subjectId,
        q.source,
        q.observations
      )
    )
    val otherSnap =
      ok(SourceRef.create(SourceType.Dblp, "synthetic-snapshot-cf3-9-7-other", "conf/syn/Pub21"))
    val otherObs = q.observations.map(z => z.copy(source = otherSnap))
    assert(
      !ConflictScopesV3Draft.contains(k1, SourceSubjectKind.Work, q.subjectId, otherSnap, otherObs)
    )
    // M: an orcid conflict on one record contains a MENTION observed on that record only
    val src = ok(SourceRef.create(SourceType.OpenAlex, OaSnap, "W9000041"))
    val mention = mentionX(src, 0, "ana lopez", None).subjectId
    val orcidM = IdentifierConflictV3Draft(
      ExactConflictKind.KeyOnMultipleSubjectsOfOneRecord,
      Orcid,
      SourceType.OpenAlex,
      OaSnap,
      Some("W9000041"),
      None,
      Some("0000-0002-1825-0097")
    )
    val mObs =
      Vector(
        IdentifierObservationV3Draft(
          SourceSubjectKind.Mention,
          mention,
          Orcid,
          "0000-0002-1825-0097",
          src
        )
      )
    assertResult(None)(ConflictScopesV3Draft.conflictProblem(orcidM))
    assert(ConflictScopesV3Draft.contains(orcidM, SourceSubjectKind.Mention, mention, src, mObs))
    val elsewhere = ok(SourceRef.create(SourceType.OpenAlex, OaSnap, "W9000042"))
    assert(
      !ConflictScopesV3Draft.contains(
        orcidM,
        SourceSubjectKind.Mention,
        mention,
        src,
        mObs.map(z => z.copy(source = elsewhere))
      )
    )
  }

  test("unwired (D6): no blocking label states an identifier binding; v1 contracts unchanged") {
    assert(!BlockingPolicy.supported.contains("blocking-key-v3"))
    assertResult(None)(CandidateFeatures.bindingFor(CandidateFeaturesV3Draft.Version))
    assertResult(Set("doi", "openalex-work", "orcid", "openalex-author"))(
      IdentifierNamespace.values.filter(ExactIdentifierRules.isIndexable).map(_.wire).toSet
    )
    // the v1 applicability table is unchanged: no K conflict on a v1 MENTION namespace
    assert(
      !ExactConflictKind.applies(
        ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot,
        IdentifierNamespace.Orcid
      )
    )
  }
}

object CandidateFeaturesV3DraftIdentifierSpec {
  import Fixtures.ok
  import IdentifierNamespaceV2Draft.Doi

  /** One work of 9.7: its source, its v2 observations (from the router), its v2 and v1 `DX`. */
  final case class Work97(
      source: SourceRef,
      observed: Vector[(IdentifierNamespaceV2Draft, String)],
      dxV1: Vector[String]
  ) {
    def subjectId: String = workIdOf(source)
    def dxV2: Vector[String] = UnsignedUtf8.sorted(observed.filter(_._1 == Doi).map(_._2).distinct)
    def sets: WorkIdentifierSetsV3Draft = ok(WorkIdentifierSetsV3Draft.fromObservations(observed))
    def observations: Vector[IdentifierObservationV3Draft] =
      observed.map { case (ns, v) =>
        IdentifierObservationV3Draft(SourceSubjectKind.Work, subjectId, ns, v, source)
      }
  }
}
