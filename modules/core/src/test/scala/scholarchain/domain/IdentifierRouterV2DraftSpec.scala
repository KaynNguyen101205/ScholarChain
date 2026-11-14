package scholarchain.domain

import org.scalatest.funsuite.AnyFunSuite

/** DRAFT `exact-identifier-v2` (spec D4, SHA-256 2bb67f10...ce44, work order 5A-DOM-EI2, record
  * 838; D6, SHA-256 3c90056e...9d80, work order 5A-DOM-876, record 885): the router of section 4,
  * checked by hand against the policy text. Vectors R1 to R32 (11.2; R26 to R32 are the D6 location
  * objects outside `locations`, EI-PC-10), the outcome partition of each input kind with every
  * member reached, and the D4 rule that `doi` is observed from DBLP links and dedicated DOI fields
  * only. Every value is synthetic. The code under test is unwired: no run, configuration or codec
  * reaches it.
  *
  * Shared test source for the `core` and `core212` variants.
  */
class IdentifierRouterV2DraftSpec extends AnyFunSuite {
  import IdentifierNamespaceV2Draft._
  import RouteOutcomeV2Draft._
  import RouterCountersV2Draft._
  import RouterInputV2Draft._

  private def route(kind: RouterInputV2Draft, u: String): RouteOutcomeV2Draft =
    IdentifierRouterV2Draft.route(kind, u) match {
      case Right(o) => o
      case Left(e)  => fail("refused: " + e)
    }

  /** Routes one value and checks that its outcome lies in its kind's partition. */
  private def r(kind: RouterInputV2Draft, u: String): RouteOutcomeV2Draft = {
    val o = route(kind, u)
    assert(IdentifierRouterV2Draft.inPartition(kind, o), kind.label + " -> " + o)
    o
  }

  private def obs(ns: IdentifierNamespaceV2Draft, v: String): RouteOutcomeV2Draft =
    Observed(ns, v, viaDoiRoute = false)

  private def routed(ns: IdentifierNamespaceV2Draft, v: String): RouteOutcomeV2Draft =
    Observed(ns, v, viaDoiRoute = true)

  /** The observations of one subject whose fields are routed one by one. */
  private def observations(fields: Vector[(RouterInputV2Draft, String)]): Vector[(String, String)] =
    fields.map(f => r(f._1, f._2)).collect { case Observed(ns, v, _) => (ns.wire, v) }

  private def counters(fields: Vector[(RouterInputV2Draft, String)]): Vector[String] =
    fields.map(f => r(f._1, f._2)).collect { case Counted(c) => c }

  private val u0130 = 0x0130.toChar.toString

  /** 512 UTF-16 units; v1 lower-cases U+0130 to two units, so it has no v1 normalized form. */
  private val r16 = "10.9999/" + ("a" * 503) + u0130
  private val r18 = "10.48550/arXiv." + ("a" * 496) + u0130

  // ---- 11.2 ----------------------------------------------------------------------------------------

  test("R1 to R7: DOI routing, v1 doi and an unclassified link") {
    assertResult(routed(Arxiv, "2101.00001"))(
      r(DblpLink, "https://doi.org/10.48550/arXiv.2101.00001")
    )
    assertResult(routed(Arxiv, "hep-th/9901001"))(
      r(DedicatedDoiField, "https://doi.org/10.48550/arxiv.hep-th/9901001")
    )
    assertResult(Counted("NOT_NORMALIZED_ARXIV_DOI"))(
      r(DblpLink, "https://doi.org/10.48550/arXiv.2101.0001")
    )
    assertResult(routed(RepositoryUrl, "https://zenodo.org/records/9000001"))(
      r(DblpLink, "https://doi.org/10.5281/zenodo.9000001")
    )
    assertResult(Counted("NOT_NORMALIZED_ZENODO_DOI"))(
      r(DblpLink, "https://doi.org/10.5281/zenodo.09000001")
    )
    assertResult(obs(Doi, "10.9999/syn.0001"))(r(DblpLink, "https://doi.org/10.9999/SYN.0001"))
    assertResult(Counted("DBLP_LINKS_UNCLASSIFIED"))(r(DblpLink, "https://example.org/paper.pdf"))
  }

  test("R8: one arXiv ID from two DBLP paths is two observations of one value") {
    val o = observations(
      Vector(
        DblpLink -> "https://arxiv.org/abs/2101.00001",
        DblpLink -> "https://doi.org/10.48550/arXiv.2101.00001"
      )
    )
    assertResult(Vector(("arxiv", "2101.00001"), ("arxiv", "2101.00001")))(o)
    // one distinct value on the subject, so no S conflict
    assertResult(1)(o.distinct.size)
  }

  test("R9, R10: OpenAlex locations feed the new namespaces; the work's own doi is v1's") {
    assertResult(obs(Arxiv, "2101.00001"))(
      r(OpenAlexLocation, "http://arxiv.org/abs/2101.00001v2")
    )
    assertResult(Vector(("doi", "10.9999/syn.0002"), ("arxiv", "2101.00002")))(
      observations(
        Vector(
          DedicatedDoiField -> "10.9999/syn.0002",
          OpenAlexLocation -> "https://arxiv.org/abs/2101.00002"
        )
      )
    )
  }

  test("R11 to R13 (D2): step 1 reads the raw value under v1 rules; steps 2 to 4 do not trim") {
    assertResult(obs(Doi, "10.9999/syn.0003"))(
      r(DedicatedDoiField, "https://doi.org/10.9999/SYN.0003 ")
    )
    assertResult(routed(Arxiv, "2101.00001"))(
      r(DblpLink, " https://doi.org/10.48550/arXiv.2101.00001")
    )
    assertResult(Counted("DBLP_LINKS_UNCLASSIFIED"))(
      r(DblpLink, " https://arxiv.org/abs/2101.00001")
    )
  }

  test("R14 to R18 (D3): the fall-through of step 1") {
    assertResult(512)(r16.length)
    assertResult(512)(r18.length)
    assertResult(None)(SourceIdentifierNormalization.normalize(IdentifierNamespace.Doi, r16))
    assert(TextNormalization.lexicalDoi(r16).toOption.exists(_.hasDoiShape))
    assertResult(Counted("NOT_NORMALIZED_DOI"))(
      r(DedicatedDoiField, "https://arxiv.org/abs/2101.00001")
    ) // R14
    assertResult(Counted("NOT_NORMALIZED_DOI"))(
      r(DedicatedDoiField, "https://github.com/owner/repo")
    ) // R15
    assertResult(Counted("NOT_NORMALIZED_DOI"))(r(DblpLink, r16)) // R16
    assertResult(Counted("NOT_NORMALIZED_DOI"))(r(DedicatedDoiField, r16)) // R17
    assertResult(Counted("NOT_NORMALIZED_DOI"))(r(DblpLink, r18)) // R18
  }

  test("R19 to R22 (D4, N1): a DOI in an OpenAlex location is counted, never a doi observation") {
    assertResult(Counted("LOCATION_URL_DOI_NOT_OBSERVED"))(
      r(OpenAlexLocation, "https://doi.org/10.9999/SYN.0004")
    ) // R19
    val r20 = Vector(
      DedicatedDoiField -> "10.9999/syn.0005",
      OpenAlexLocation -> "https://doi.org/10.9999/syn.0006"
    )
    // one doi value on the subject, so no S conflict
    assertResult(Vector(("doi", "10.9999/syn.0005")))(observations(r20))
    assertResult(Vector("LOCATION_URL_DOI_NOT_OBSERVED"))(counters(r20))
    val r21 = Vector(OpenAlexLocation -> "https://doi.org/10.9999/syn.0007")
    assertResult(Vector())(observations(r21)) // DX = {}, as under v1
    assertResult(Vector("LOCATION_URL_DOI_NOT_OBSERVED"))(counters(r21))
    val shared = OpenAlexLocation -> "https://doi.org/10.9999/syn.0008"
    val first = Vector(DedicatedDoiField -> "10.9999/syn.0009", shared)
    val second = Vector(DedicatedDoiField -> "10.9999/syn.0010", shared)
    assertResult(Vector(("doi", "10.9999/syn.0009")))(observations(first))
    assertResult(Vector(("doi", "10.9999/syn.0010")))(observations(second))
    // 10.9999/syn.0008 is observed on neither work, so no K conflict; counted once per work
    assert(!(observations(first) ++ observations(second)).exists(_._2 == "10.9999/syn.0008"))
    assertResult(Vector("LOCATION_URL_DOI_NOT_OBSERVED"))(counters(first))
    assertResult(Vector("LOCATION_URL_DOI_NOT_OBSERVED"))(counters(second))
  }

  test("R23 to R25 (D4, N1): routed location DOIs; a location DOI without a v1 form") {
    val r23 = r(OpenAlexLocation, "https://doi.org/10.48550/arXiv.2101.00003")
    assertResult(routed(Arxiv, "2101.00003"))(r23)
    // the same observation as the arXiv URL spelling in that field (R9)
    assertResult(obs(Arxiv, "2101.00003"))(r(OpenAlexLocation, "https://arxiv.org/abs/2101.00003"))
    assertResult(routed(RepositoryUrl, "https://zenodo.org/records/9000002"))(
      r(OpenAlexLocation, "https://doi.org/10.5281/zenodo.9000002")
    ) // R24
    assertResult(Counted("LOCATION_URL_DOI_NOT_OBSERVED"))(r(OpenAlexLocation, r16)) // R25
  }

  // ---- 11.2 (D6, OQ-EI-4, EI-PC-10): location objects outside `locations` -------------------------

  private def loc(landing: Option[String], pdf: Option[String]): OpenAlexLocationUrlsV2Draft =
    OpenAlexLocationUrlsV2Draft(landing, pdf)

  private def work(
      locations: Vector[OpenAlexLocationUrlsV2Draft],
      primary: Option[OpenAlexLocationUrlsV2Draft] = None,
      best: Option[OpenAlexLocationUrlsV2Draft] = None
  ): Vector[RoutedLocationV2Draft] =
    IdentifierRouterV2Draft.routeOpenAlexWork(
      OpenAlexWorkLocationsV2Draft(locations, primary, best)
    ) match {
      case Right(v) =>
        v.foreach(x => assert(IdentifierRouterV2Draft.inPartition(OpenAlexLocation, x.outcome)))
        v
      case Left(e) => fail("refused: " + e)
    }

  private def at(path: String, o: RouteOutcomeV2Draft) = RoutedLocationV2Draft(path, o)

  test("R26 (D6): a primary_location value equal to a locations value is a duplicate") {
    val u = "https://arxiv.org/abs/2101.00020"
    assertResult(
      Vector(
        at("locations[0].landing_page_url", obs(Arxiv, "2101.00020")),
        at("primary_location.landing_page_url", Counted("LOCATION_URL_DUPLICATE"))
      )
    )(work(Vector(loc(Some(u), None)), primary = Some(loc(Some(u), None))))
  }

  test("R27 (D6): a primary_location value outside locations is observed under its own path") {
    assertResult(
      Vector(
        at("locations[0].landing_page_url", obs(Arxiv, "2101.00099")),
        at("primary_location.pdf_url", obs(Arxiv, "2101.00021"))
      )
    )(
      work(
        Vector(loc(Some("https://arxiv.org/abs/2101.00099"), None)),
        primary = Some(loc(None, Some("https://arxiv.org/pdf/2101.00021v2")))
      )
    )
    // with no locations at all
    assertResult(Vector(at("primary_location.pdf_url", obs(Arxiv, "2101.00021"))))(
      work(Vector(), primary = Some(loc(None, Some("https://arxiv.org/pdf/2101.00021v2"))))
    )
  }

  test("R28 (D6): a null object or a null URL member offers nothing and is not counted") {
    assertResult(Vector())(work(Vector(), primary = Some(loc(None, None)), best = None))
    assertResult(Vector())(work(Vector(loc(None, None))))
  }

  test("R29 (D6): best_oa_location equal to primary_location is a duplicate of it") {
    val z = "https://zenodo.org/records/9000005"
    assertResult(
      Vector(
        at("primary_location.landing_page_url", obs(RepositoryUrl, z)),
        at("best_oa_location.landing_page_url", Counted("LOCATION_URL_DUPLICATE"))
      )
    )(work(Vector(), primary = Some(loc(Some(z), None)), best = Some(loc(Some(z), None))))
  }

  test("R30 (D6): a DOI in primary_location is a location DOI: counted, never observed as doi") {
    assertResult(
      Vector(
        at("primary_location.landing_page_url", Counted("LOCATION_URL_DOI_NOT_OBSERVED"))
      )
    )(work(Vector(), primary = Some(loc(Some("https://doi.org/10.9999/SYN.0020"), None))))
  }

  test("R31 (D6): raw texts that differ are both offered; one distinct value, no S conflict") {
    val o = work(
      Vector(loc(Some("https://arxiv.org/abs/2101.00022"), None)),
      primary = Some(loc(Some("http://arxiv.org/abs/2101.00022v2"), None))
    )
    assertResult(
      Vector(
        at("locations[0].landing_page_url", obs(Arxiv, "2101.00022")),
        at("primary_location.landing_page_url", obs(Arxiv, "2101.00022"))
      )
    )(o)
    assertResult(1)(o.map(_.outcome).distinct.size)
  }

  test("R32 (D6): a best_oa_location value outside locations can add an arxiv S conflict") {
    val o = work(
      Vector(loc(Some("https://arxiv.org/abs/2101.00023"), None)),
      best = Some(loc(None, Some("https://arxiv.org/pdf/2101.00024")))
    )
    assertResult(
      Vector(
        at("locations[0].landing_page_url", obs(Arxiv, "2101.00023")),
        at("best_oa_location.pdf_url", obs(Arxiv, "2101.00024"))
      )
    )(o)
    // two distinct arxiv values on one subject: an arxiv S conflict
    assertResult(2)(
      o.collect { case RoutedLocationV2Draft(_, Observed(Arxiv, v, _)) => v }.distinct.size
    )
  }

  test("EI-PC-10: offer order, no de-duplication among locations, every value routed alike") {
    val a = "https://arxiv.org/abs/2101.00030"
    val d = "https://doi.org/10.48550/arXiv.2101.00031"
    val o = work(
      Vector(loc(Some(a), Some(a)), loc(Some(d), None)),
      primary = Some(loc(Some(d), Some(a))),
      best = Some(loc(Some("https://example.org/x"), Some("https://example.org/x")))
    )
    assertResult(
      Vector(
        at("locations[0].landing_page_url", obs(Arxiv, "2101.00030")),
        at("locations[0].pdf_url", obs(Arxiv, "2101.00030")),
        at("locations[1].landing_page_url", routed(Arxiv, "2101.00031")),
        at("primary_location.landing_page_url", Counted("LOCATION_URL_DUPLICATE")),
        at("primary_location.pdf_url", Counted("LOCATION_URL_DUPLICATE")),
        at("best_oa_location.landing_page_url", Counted("LOCATION_URL_UNCLASSIFIED")),
        at("best_oa_location.pdf_url", Counted("LOCATION_URL_DUPLICATE"))
      )
    )(o)
    // each offered value has the outcome of route(OpenAlexLocation, u)
    assertResult(r(OpenAlexLocation, d))(o(2).outcome)
    // the test is byte equality of raw text: a case difference is not a duplicate
    assertResult(
      Vector(
        at("locations[0].landing_page_url", obs(Arxiv, "2101.00030")),
        at("primary_location.landing_page_url", obs(Arxiv, "2101.00030"))
      )
    )(
      work(
        Vector(loc(Some(a), None)),
        primary = Some(loc(Some("HTTPS://arxiv.org/abs/2101.00030"), None))
      )
    )
    // when the two objects are members of locations, the result equals D5's (all duplicates)
    val members =
      work(Vector(loc(Some(a), Some(d))), Some(loc(Some(a), Some(d))), Some(loc(Some(a), None)))
    assertResult(Vector(obs(Arxiv, "2101.00030"), routed(Arxiv, "2101.00031")))(
      members.map(_.outcome).collect { case x: Observed => x }
    )
    assertResult(3)(members.count(_.outcome == Counted(LocationUrlDuplicate)))
  }

  test("routeOpenAlexWork refuses null input") {
    assert(IdentifierRouterV2Draft.routeOpenAlexWork(null).isLeft)
    assert(
      IdentifierRouterV2Draft
        .routeOpenAlexWork(OpenAlexWorkLocationsV2Draft(null, None, None))
        .isLeft
    )
    assert(
      IdentifierRouterV2Draft
        .routeOpenAlexWork(OpenAlexWorkLocationsV2Draft(Vector(null), None, None))
        .isLeft
    )
    assert(
      IdentifierRouterV2Draft
        .routeOpenAlexWork(OpenAlexWorkLocationsV2Draft(Vector(), null, None))
        .isLeft
    )
  }

  test("EI-PC-12: no input kind is a relation field, so no routed value is an explicit link") {
    // the three kinds are exactly the self-asserted fields of section 4; Crossref relation and
    // arXiv metadata are read by no kind
    assertResult(Vector(DblpLink, OpenAlexLocation, DedicatedDoiField))(RouterInputV2Draft.values)
    assert(
      !RouterInputV2Draft.values.exists(
        _.label.toLowerCase(java.util.Locale.ROOT).contains("relation")
      )
    )
  }

  // ---- the outcome partition -----------------------------------------------------------------------

  private val hex = "0123456789abcdef0123456789abcdef01234567"

  /** Inputs that between them reach every member of every kind's partition. */
  private val reach: Vector[(RouterInputV2Draft, String)] = Vector(
    DedicatedDoiField -> "10.9999/syn.0001",
    DedicatedDoiField -> "doi:10.48550/arXiv.2101.00001",
    DedicatedDoiField -> "10.5281/zenodo.9000001",
    DedicatedDoiField -> "https://arxiv.org/abs/2101.00001",
    DedicatedDoiField -> "10.48550/arxiv.2101.0001",
    DedicatedDoiField -> "10.5281/zenodo.x",
    DblpLink -> "https://dx.doi.org/10.9999/syn.0001",
    DblpLink -> "https://arxiv.org/abs/2101.00001",
    DblpLink -> ("https://www.semanticscholar.org/paper/" + hex),
    DblpLink -> "https://api.semanticscholar.org/CorpusID:9000001",
    DblpLink -> "https://github.com/owner/repo",
    DblpLink -> r16,
    DblpLink -> "https://doi.org/10.48550/arXiv.2101.0001",
    DblpLink -> "https://doi.org/10.5281/zenodo.09000001",
    DblpLink -> "https://arxiv.org/a/smith_j_1",
    DblpLink -> "https://www.semanticscholar.org/author/9000001",
    DblpLink -> "https://api.semanticscholar.org/CorpusID:0",
    DblpLink -> "https://github.com/owner/repo/tree/main/sub",
    DblpLink -> "https://example.org/paper.pdf",
    OpenAlexLocation -> "https://arxiv.org/pdf/2101.00001v1.pdf",
    OpenAlexLocation -> ("https://semanticscholar.org/paper/x-y/" + hex),
    OpenAlexLocation -> "https://api.semanticscholar.org/corpusid:9000001",
    OpenAlexLocation -> "https://zenodo.org/record/9000001",
    OpenAlexLocation -> "https://doi.org/10.9999/syn.0004",
    OpenAlexLocation -> "https://doi.org/10.48550/arXiv.0703.0001",
    OpenAlexLocation -> "https://doi.org/10.5281/zenodo.",
    OpenAlexLocation -> "https://arxiv.org/abs/2101.00001?x",
    OpenAlexLocation -> ("https://www.semanticscholar.org/paper/" + hex + "/x/y"),
    OpenAlexLocation -> "https://api.semanticscholar.org/graph/v1/paper/x",
    OpenAlexLocation -> "https://gitlab.com/Explore/project",
    OpenAlexLocation -> "https://example.org/landing"
  )

  /** (D6) LOCATION_URL_DUPLICATE is assigned before step 1 by the work-level routing only. */
  private val duplicateReach: Vector[RouteOutcomeV2Draft] =
    work(
      Vector(loc(Some("https://example.org/landing"), None)),
      primary = Some(loc(Some("https://example.org/landing"), None))
    )
      .map(_.outcome)

  test("4: every outcome lies in its kind's partition, and every member is reached") {
    assertResult(Vector(Counted(LocationUrlUnclassified), Counted(LocationUrlDuplicate)))(
      duplicateReach
    )
    RouterInputV2Draft.values.foreach { kind =>
      val outcomes = reach.filter(_._1 == kind).map(x => r(kind, x._2)) ++
        (if (kind == OpenAlexLocation) duplicateReach else Vector.empty[RouteOutcomeV2Draft])
      withClue(kind.label + ": ") {
        assertResult(IdentifierRouterV2Draft.possibleNamespaces(kind).toSet)(
          outcomes.collect { case Observed(ns, _, _) => ns }.toSet
        )
        assertResult(IdentifierRouterV2Draft.possibleCounters(kind).toSet)(
          outcomes.collect { case Counted(c) => c }.toSet
        )
      }
    }
  }

  test("4: the partition of each input kind, as section 4 lists it") {
    import IdentifierRouterV2Draft.{possibleCounters, possibleNamespaces}
    assertResult(Vector("doi", "arxiv", "repository-url"))(
      possibleNamespaces(DedicatedDoiField).map(_.wire)
    )
    assertResult(
      Vector("NOT_NORMALIZED_DOI", "NOT_NORMALIZED_ARXIV_DOI", "NOT_NORMALIZED_ZENODO_DOI")
    )(
      possibleCounters(DedicatedDoiField)
    )
    assertResult(Vector("doi") ++ IdentifierNamespaceV2Draft.added.map(_.wire))(
      possibleNamespaces(DblpLink).map(_.wire)
    )
    val newCounters = Vector(
      "NOT_NORMALIZED_ARXIV",
      "NOT_NORMALIZED_SEMANTIC_SCHOLAR_PAPER",
      "NOT_NORMALIZED_SEMANTIC_SCHOLAR_CORPUS",
      "NOT_NORMALIZED_REPOSITORY_URL"
    )
    assertResult(
      Vector("NOT_NORMALIZED_DOI", "NOT_NORMALIZED_ARXIV_DOI", "NOT_NORMALIZED_ZENODO_DOI") ++
        newCounters :+ "DBLP_LINKS_UNCLASSIFIED"
    )(possibleCounters(DblpLink))
    assertResult(IdentifierNamespaceV2Draft.added)(possibleNamespaces(OpenAlexLocation))
    assertResult(
      Vector(
        "LOCATION_URL_DOI_NOT_OBSERVED",
        "NOT_NORMALIZED_ARXIV_DOI",
        "NOT_NORMALIZED_ZENODO_DOI"
      ) ++ newCounters ++ Vector("LOCATION_URL_UNCLASSIFIED", "LOCATION_URL_DUPLICATE")
    )(possibleCounters(OpenAlexLocation))
    // never NOT_NORMALIZED_DOI and never doi on a location; v1's DBLP_LINKS_NOT_DOI is in no part
    assert(!possibleCounters(OpenAlexLocation).contains(NotNormalizedDoi))
    assert(!possibleNamespaces(OpenAlexLocation).contains(Doi))
    assert(
      !RouterInputV2Draft.values.exists(k => possibleCounters(k).contains("DBLP_LINKS_NOT_DOI"))
    )
  }

  /** Every link-shaped input of this spec, routed under every kind. */
  private val corpus: Vector[String] =
    reach.map(_._2) ++ Vector(
      "https://doi.org/10.9999/SYN.0003 ",
      " https://doi.org/10.48550/arXiv.2101.00001",
      " https://arxiv.org/abs/2101.00001",
      "10.48550/arxiv.hep-th/9901001v3",
      "https://doi.org/10.48550/arXiv.arXiv:2101.00001",
      "https://doi.org/10.48550/arXiv.https://arxiv.org/abs/2101.00001",
      "https://zenodo.org/doi/10.5281/zenodo.9000001",
      "https://bitbucket.org/workspace/repo",
      "HTTPS://GITHUB.COM/Owner/Repo",
      "https://github.com:443/owner/repo",
      "ftp://github.com/owner/repo",
      "10.9999/syn",
      "",
      r18
    )

  test("4 (D4, N1): doi is observed from DBLP links and dedicated DOI fields only, as under v1") {
    corpus.foreach { u =>
      val v1 = SourceIdentifierNormalization.normalize(IdentifierNamespace.Doi, u)
      RouterInputV2Draft.values.foreach { kind =>
        withClue(kind.label + " [" + u + "]: ") {
          val o = r(kind, u)
          o match {
            case Observed(Doi, d, via) =>
              assert(kind != OpenAlexLocation)
              assertResult(v1)(Some(d))
              assert(!ExactIdentifierRulesV2Draft.isRoutedDoi(d))
              assert(!via)
            case Observed(ns, v, via) =>
              // a routed observation exactly when v1 gives a routed DOI
              assertResult(v1.exists(ExactIdentifierRulesV2Draft.isRoutedDoi))(via)
              assert(SourceIdentifierNormalizationV2Draft.isFixedPoint(ns, v))
              assertResult(None)(ExactIdentifierRulesV2Draft.keyProblem(ns, v))
            case Counted(_) => ()
          }
          // DX gains nothing: a v1 doi value without a routed prefix is observed exactly on the
          // v1 sources
          v1.filterNot(ExactIdentifierRulesV2Draft.isRoutedDoi).foreach { d =>
            if (kind == OpenAlexLocation) assertResult(Counted(LocationUrlDoiNotObserved))(o)
            else assertResult(obs(Doi, d))(o)
          }
        }
      }
    }
  }

  test("1, 4 (F2): a dedicated DOI field never reaches steps 2 to 5") {
    corpus.foreach { u =>
      withClue("[" + u + "]: ") {
        r(DedicatedDoiField, u) match {
          case Observed(ns, _, via) =>
            assert(Set[IdentifierNamespaceV2Draft](Doi, Arxiv, RepositoryUrl).contains(ns))
            assertResult(ns != Doi)(via)
          case Counted(c) =>
            assert(Set(NotNormalizedDoi, NotNormalizedArxivDoi, NotNormalizedZenodoDoi).contains(c))
        }
      }
    }
  }

  test("4, step 1a: only the bare form of the rest of an arXiv DOI is accepted") {
    assertResult(routed(Arxiv, "hep-th/9901001"))(r(DblpLink, "10.48550/arxiv.hep-th/9901001v3"))
    assertResult(Counted(NotNormalizedArxivDoi))(
      r(DblpLink, "https://doi.org/10.48550/arXiv.arXiv:2101.00001")
    )
    assertResult(Counted(NotNormalizedArxivDoi))(
      r(DblpLink, "https://doi.org/10.48550/arXiv.https://arxiv.org/abs/2101.00001")
    )
    assertResult(Counted(NotNormalizedArxivDoi))(
      r(OpenAlexLocation, "10.48550/arxiv.2101.00001%20")
    )
  }

  test("4, steps 2 to 5: the host selects; a selected namespace's refusal never falls through") {
    assertResult(Counted("NOT_NORMALIZED_REPOSITORY_URL"))(
      r(DblpLink, "https://gitlab.com/" + ("a" * 245) + "/" + ("b" * 248))
    ) // G27
    assertResult(Counted("NOT_NORMALIZED_REPOSITORY_URL"))(
      r(DblpLink, "http://gitlab.com/" + ("a" * 245) + "/" + ("b" * 248))
    ) // G34
    assertResult(Counted("NOT_NORMALIZED_SEMANTIC_SCHOLAR_PAPER"))(
      r(DblpLink, "https://www.semanticscholar.org/author/9000001")
    ) // S13
    assertResult(obs(RepositoryUrl, "https://github.com/owner/repo"))(
      r(DblpLink, "HTTPS://GITHUB.COM/Owner/Repo")
    )
    // userinfo or a port equals no listed host: unclassified
    assertResult(Counted(DblpLinksUnclassified))(r(DblpLink, "https://github.com:443/owner/repo"))
    assertResult(Counted(LocationUrlUnclassified))(
      r(OpenAlexLocation, "https://user@arxiv.org/abs/2101.00001")
    )
    assertResult(Counted(DblpLinksUnclassified))(r(DblpLink, "ftp://github.com/owner/repo"))
    // a non-ASCII letter that JDK case mapping would read as k selects no host
    assertResult(Counted(DblpLinksUnclassified))(
      r(DblpLink, "https://bitbuc" + 0x212a.toChar + "et.org/w/r")
    )
    // a selected host whose value holds a space is refused by its normalizer, not unclassified
    assertResult(Counted("NOT_NORMALIZED_ARXIV"))(r(DblpLink, "https://arxiv.org/abs/2101 00001"))
  }

  test("route refuses a null kind or value") {
    assert(IdentifierRouterV2Draft.route(null, "10.9999/syn.0001").isLeft)
    assert(IdentifierRouterV2Draft.route(DblpLink, null).isLeft)
  }
}
