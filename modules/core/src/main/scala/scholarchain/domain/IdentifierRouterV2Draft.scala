package scholarchain.domain

// DRAFT policy exact-identifier-v2, section 4: the link and DOI router. Specification: the DRAFT
// modules/entity-resolution/policy/exact-identifier-v2.md, revision D4 (SHA-256 2bb67f10...ce44,
// owner entity-resolution-engineer). NOT ACCEPTED, adopted by nothing (work order 5A-DOM-EI2,
// record 838).
//
// UNWIRED. No job, codec or configuration calls this router. J03 keeps exact-identifier-v1 and its
// own DOI handling (including DBLP_LINKS_NOT_DOI, which is not part of this partition). An outcome
// here is an in-memory value: there is no observation-v2 record and no counter group.
//
// Build compatibility: shared source for `core` (Scala 3) and `core212` (Scala 2.12).

/** The input kinds of the router (spec section 4 and section 1, "Contexts"). */
sealed abstract class RouterInputV2Draft(val label: String) extends java.io.Serializable

object RouterInputV2Draft {

  /** A DBLP `sourceUrls[j]` value (link context). */
  case object DblpLink extends RouterInputV2Draft("DBLP sourceUrls[j]")

  /** An OpenAlex `locations[k].landing_page_url` or `.pdf_url` value (link context). */
  case object OpenAlexLocation extends RouterInputV2Draft("OpenAlex locations[k] URL")

  /** A dedicated DOI field value: OpenAlex `doi` or `ids.doi`, or Crossref `DOI`. */
  case object DedicatedDoiField extends RouterInputV2Draft("dedicated DOI field")

  val values: Vector[RouterInputV2Draft] = Vector(DblpLink, OpenAlexLocation, DedicatedDoiField)
}

/** The one outcome of one routed value: an observation in one namespace, or one counter. */
sealed abstract class RouteOutcomeV2Draft extends java.io.Serializable

object RouteOutcomeV2Draft {

  /** An observation of `(namespace, value)`. `viaDoiRoute` is true exactly when step 1a or 1b
    * decided it, so that its origin namespace is `doi` (spec section 4, "A routed observation
    * records its origin namespace").
    */
  final case class Observed(
      namespace: IdentifierNamespaceV2Draft,
      value: String,
      viaDoiRoute: Boolean
  ) extends RouteOutcomeV2Draft

  /** No observation; the value is counted under `counter`. */
  final case class Counted(counter: String) extends RouteOutcomeV2Draft
}

/** The counters of the router (spec section 4 and section 8 item 4). `NOT_NORMALIZED_<NS>` of a new
  * namespace is `IdentifierNamespaceV2Draft.notNormalizedCounter`.
  */
object RouterCountersV2Draft {

  /** v1's meaning, exactly: a dedicated DOI field value, or a DOI-shaped DBLP link value, that step
    * 1 does not take.
    */
  val NotNormalizedDoi: String = "NOT_NORMALIZED_DOI"

  /** A DOI under `10.48550/arxiv.` whose rest is not a bare arXiv `ID VER` (step 1a). */
  val NotNormalizedArxivDoi: String = "NOT_NORMALIZED_ARXIV_DOI"

  /** A DOI under `10.5281/zenodo.` whose rest is not a Zenodo number (step 1b). */
  val NotNormalizedZenodoDoi: String = "NOT_NORMALIZED_ZENODO_DOI"

  /** A DBLP link value that no step classifies (step 5). */
  val DblpLinksUnclassified: String = "DBLP_LINKS_UNCLASSIFIED"

  /** An OpenAlex location value that no step classifies (step 5). */
  val LocationUrlUnclassified: String = "LOCATION_URL_UNCLASSIFIED"

  /** A DOI-shaped OpenAlex location value that steps 1a and 1b do not decide, with or without a v1
    * normalized form (step 1c and the fall-through, D4).
    */
  val LocationUrlDoiNotObserved: String = "LOCATION_URL_DOI_NOT_OBSERVED"

  val NotNormalizedArxiv: String = IdentifierNamespaceV2Draft.Arxiv.notNormalizedCounter
  val NotNormalizedSemanticScholarPaper: String =
    IdentifierNamespaceV2Draft.SemanticScholarPaper.notNormalizedCounter
  val NotNormalizedSemanticScholarCorpus: String =
    IdentifierNamespaceV2Draft.SemanticScholarCorpus.notNormalizedCounter
  val NotNormalizedRepositoryUrl: String =
    IdentifierNamespaceV2Draft.RepositoryUrl.notNormalizedCounter

  /** `NOT_NORMALIZED_<NS>` of the four new namespaces. */
  val NotNormalizedNew: Vector[String] = Vector(
    NotNormalizedArxiv,
    NotNormalizedSemanticScholarPaper,
    NotNormalizedSemanticScholarCorpus,
    NotNormalizedRepositoryUrl
  )
}

/** The router of spec section 4. The first step that applies decides, and every input ends in
  * exactly one outcome of its kind's partition ([[possibleNamespaces]], [[possibleCounters]]).
  */
object IdentifierRouterV2Draft {
  import IdentifierNamespaceV2Draft._
  import RouteOutcomeV2Draft._
  import RouterCountersV2Draft._
  import RouterInputV2Draft._

  private val ArxivDoiPrefix = "10.48550/arxiv."
  private val ZenodoDoiPrefix = "10.5281/zenodo."

  /** The namespaces an input kind can be observed in (spec section 4, the outcome partition). */
  def possibleNamespaces(kind: RouterInputV2Draft): Vector[IdentifierNamespaceV2Draft] =
    kind match {
      case DedicatedDoiField => Vector(Doi, Arxiv, RepositoryUrl)
      case DblpLink          =>
        Vector(Doi, Arxiv, SemanticScholarPaper, SemanticScholarCorpus, RepositoryUrl)
      case OpenAlexLocation =>
        Vector(Arxiv, SemanticScholarPaper, SemanticScholarCorpus, RepositoryUrl)
    }

  /** The counters an input kind can end in (spec section 4, the outcome partition). */
  def possibleCounters(kind: RouterInputV2Draft): Vector[String] =
    kind match {
      case DedicatedDoiField =>
        Vector(NotNormalizedDoi, NotNormalizedArxivDoi, NotNormalizedZenodoDoi)
      case DblpLink =>
        Vector(NotNormalizedDoi, NotNormalizedArxivDoi, NotNormalizedZenodoDoi) ++
          NotNormalizedNew :+ DblpLinksUnclassified
      case OpenAlexLocation =>
        Vector(LocationUrlDoiNotObserved, NotNormalizedArxivDoi, NotNormalizedZenodoDoi) ++
          NotNormalizedNew :+ LocationUrlUnclassified
    }

  /** True when `outcome` lies in the partition of `kind`. */
  def inPartition(kind: RouterInputV2Draft, outcome: RouteOutcomeV2Draft): Boolean =
    outcome match {
      case Observed(ns, _, _) => possibleNamespaces(kind).contains(ns)
      case Counted(c)         => possibleCounters(kind).contains(c)
    }

  /** The outcome of the value `u` of an input of `kind`. A null kind or value is refused: neither
    * is an input of the router.
    */
  def route(
      kind: RouterInputV2Draft,
      u: String
  ): Either[Vector[ValidationError], RouteOutcomeV2Draft] =
    if (kind == null) Left(Vector(ValidationError("kind", "is required")))
    else if (u == null) Left(Vector(ValidationError("value", "must not be null")))
    else Right(decide(kind, u))

  private def decide(kind: RouterInputV2Draft, u: String): RouteOutcomeV2Draft =
    // Step 1 reads the raw value under source-identifier-normalization-v1; section 1's character
    // refusal does not apply to u here.
    SourceIdentifierNormalization.normalize(IdentifierNamespace.Doi, u) match {
      case Some(d) =>
        if (d.startsWith(ArxivDoiPrefix))
          SourceIdentifierNormalizationV2Draft.arxivBare(d.substring(ArxivDoiPrefix.length)) match {
            case Some(a) => Observed(Arxiv, a, viaDoiRoute = true)
            case None    => Counted(NotNormalizedArxivDoi)
          }
        else if (d.startsWith(ZenodoDoiPrefix)) {
          val n = d.substring(ZenodoDoiPrefix.length)
          if (SourceIdentifierNormalizationV2Draft.isZenodoNumber(n))
            Observed(
              RepositoryUrl,
              SourceIdentifierNormalizationV2Draft.ZenodoRecordPrefix + n,
              viaDoiRoute = true
            )
          else Counted(NotNormalizedZenodoDoi)
        } else
          // Step 1c: doi is observed from a DBLP link or a dedicated DOI field only (D4, N1).
          kind match {
            case OpenAlexLocation => Counted(LocationUrlDoiNotObserved)
            case _                => Observed(Doi, d, viaDoiRoute = false)
          }
      case None =>
        // The fall-through: a dedicated DOI field never reaches steps 2 to 5, and a DOI-shaped
        // link value with no v1 normalized form stops here.
        kind match {
          case DedicatedDoiField                  => Counted(NotNormalizedDoi)
          case OpenAlexLocation if isDoiShaped(u) => Counted(LocationUrlDoiNotObserved)
          case DblpLink if isDoiShaped(u)         => Counted(NotNormalizedDoi)
          case _                                  => hostSteps(kind, u)
        }
    }

  /** `lexicalDoi(u)` is a Right with `hasDoiShape`. */
  private def isDoiShaped(u: String): Boolean =
    TextNormalization.lexicalDoi(u) match {
      case Right(lexical) => lexical.hasDoiShape
      case Left(_)        => false
    }

  /** Steps 2 to 5: select a namespace by scheme and host; its normalizer alone decides. */
  private def hostSteps(kind: RouterInputV2Draft, u: String): RouteOutcomeV2Draft = {
    import SourceIdentifierNormalizationV2Draft._
    val selected: Option[IdentifierNamespaceV2Draft] = DraftUrl.parse(u).flatMap { url =>
      if (url.hostIn(ArxivHosts)) Some(Arxiv)
      else if (url.hostIn(SemanticScholarPaperHosts)) Some(SemanticScholarPaper)
      else if (url.hostIn(SemanticScholarCorpusHosts)) Some(SemanticScholarCorpus)
      else if (url.hostIn(RepositoryHosts)) Some(RepositoryUrl)
      else None
    }
    selected match {
      case Some(ns) =>
        normalize(ns, IdentifierContextV2Draft.Link, u) match {
          case Some(v) => Observed(ns, v, viaDoiRoute = false)
          case None    => Counted(ns.notNormalizedCounter)
        }
      case None =>
        if (kind == OpenAlexLocation) Counted(LocationUrlUnclassified)
        else Counted(DblpLinksUnclassified)
    }
  }
}
