package scholarchain.domain

// DRAFT policy exact-identifier-v2: arXiv, Semantic Scholar and repository-URL namespaces.
// The only specification is the DRAFT modules/entity-resolution/policy/exact-identifier-v2.md,
// revision D6 (SHA-256 3c90056e...9d80, owner entity-resolution-engineer; approved for the human in
// review record 886). It is NOT ACCEPTED and adopted by nothing (work order 5A-DOM-EI2, record 838;
// the D6 delta, work order 5A-DOM-876, record 885).
//
// UNWIRED. Nothing here is reachable from a run, a configuration or a codec. This file does not
// change IdentifierNamespace, SourceIdentifierNormalization (v1), ExactIdentifierRules (indexable,
// isEligible, keyProblem, the conflict tables or the WORK_FIELD paths), any record codec or any
// job. The four new namespaces exist only as values of [[IdentifierNamespaceV2Draft]], which no
// assertion, observation, group or conflict record can carry. Adoption needs every item of the
// spec's section 8.
//
// Identifier agreement is evidence inside a decision, never a decision by itself. These rules
// define what may be observed and how; they define no match.
//
// Build compatibility: shared source for `core` (Scala 3) and `core212` (Scala 2.12). Sealed
// abstract classes, case objects and plain string scanning only.

/** The eight indexable namespaces of the DRAFT `exact-identifier-v2` (spec section 3.1): the four
  * of `exact-identifier-v1`, with their v1 wire names, and four new ones, all subject WORK. The new
  * members are not [[IdentifierNamespace]] members: no record can carry them until adoption (spec
  * section 8 item 2).
  */
sealed abstract class IdentifierNamespaceV2Draft(val wire: String) extends java.io.Serializable {

  /** The v1 namespace of a v1 member; None for the four new namespaces. */
  def v1: Option[IdentifierNamespace]

  /** True for `arxiv`, `semantic-scholar-paper`, `semantic-scholar-corpus` and `repository-url`. */
  def isNew: Boolean = v1.isEmpty

  /** The counter `NOT_NORMALIZED_<NS>`, formed as the v1 J03 counters are: the wire name in ASCII
    * upper case with `-` replaced by `_`.
    */
  def notNormalizedCounter: String =
    "NOT_NORMALIZED_" + wire.map(c => if (c == '-') '_' else DraftAscii.upper(c))
}

object IdentifierNamespaceV2Draft {
  case object Doi extends IdentifierNamespaceV2Draft("doi") {
    def v1: Option[IdentifierNamespace] = Some(IdentifierNamespace.Doi)
  }
  case object OpenAlexWork extends IdentifierNamespaceV2Draft("openalex-work") {
    def v1: Option[IdentifierNamespace] = Some(IdentifierNamespace.OpenAlexWork)
  }
  case object Orcid extends IdentifierNamespaceV2Draft("orcid") {
    def v1: Option[IdentifierNamespace] = Some(IdentifierNamespace.Orcid)
  }
  case object OpenAlexAuthor extends IdentifierNamespaceV2Draft("openalex-author") {
    def v1: Option[IdentifierNamespace] = Some(IdentifierNamespace.OpenAlexAuthor)
  }
  case object Arxiv extends IdentifierNamespaceV2Draft("arxiv") {
    def v1: Option[IdentifierNamespace] = None
  }
  case object SemanticScholarPaper extends IdentifierNamespaceV2Draft("semantic-scholar-paper") {
    def v1: Option[IdentifierNamespace] = None
  }
  case object SemanticScholarCorpus extends IdentifierNamespaceV2Draft("semantic-scholar-corpus") {
    def v1: Option[IdentifierNamespace] = None
  }
  case object RepositoryUrl extends IdentifierNamespaceV2Draft("repository-url") {
    def v1: Option[IdentifierNamespace] = None
  }

  /** All eight, the four v1 namespaces first. */
  val values: Vector[IdentifierNamespaceV2Draft] = Vector(
    Doi,
    OpenAlexWork,
    Orcid,
    OpenAlexAuthor,
    Arxiv,
    SemanticScholarPaper,
    SemanticScholarCorpus,
    RepositoryUrl
  )

  /** The four new namespaces (spec section 2). */
  val added: Vector[IdentifierNamespaceV2Draft] = values.filter(_.isNew)
}

/** The context a value reaches a normalizer from (spec section 1, "Contexts").
  *
  *   - `Dedicated`: a field whose provider documents it as holding exactly one identifier of the
  *     namespace, for example a future `WorkRecord.arxivId`, or a corpus-ID field for
  *     `semantic-scholar-corpus`. Every form of the namespace is accepted.
  *   - `Link`: a field that holds URLs of any kind (DBLP `sourceUrls[j]`, OpenAlex
  *     `locations[k].landing_page_url` and `.pdf_url`, and (D6) the `landing_page_url` and
  *     `pdf_url` of `primary_location` and `best_oa_location`). Only the URL forms are accepted.
  */
sealed abstract class IdentifierContextV2Draft(val label: String) extends java.io.Serializable

object IdentifierContextV2Draft {
  case object Dedicated extends IdentifierContextV2Draft("dedicated")
  case object Link extends IdentifierContextV2Draft("link")

  val values: Vector[IdentifierContextV2Draft] = Vector(Dedicated, Link)
}

/** ASCII-only helpers. Nothing here uses JDK case mapping, which also maps non-ASCII letters (for
  * example U+212A KELVIN SIGN to `k`).
  */
private[domain] object DraftAscii {

  def lower(c: Char): Char = if (c >= 'A' && c <= 'Z') (c + ('a' - 'A')).toChar else c

  def upper(c: Char): Char = if (c >= 'a' && c <= 'z') (c - ('a' - 'A')).toChar else c

  def fold(s: String): String = s.map(lower)

  def equalsIgnoringCase(a: String, b: String): Boolean =
    a.length == b.length && (0 until a.length).forall(i => lower(a.charAt(i)) == lower(b.charAt(i)))

  def startsWithIgnoringCase(value: String, prefix: String): Boolean =
    value.length >= prefix.length && equalsIgnoringCase(value.substring(0, prefix.length), prefix)

  def endsWithIgnoringCase(value: String, suffix: String): Boolean =
    value.length >= suffix.length &&
      equalsIgnoringCase(value.substring(value.length - suffix.length), suffix)

  def isDigit(c: Char): Boolean = c >= '0' && c <= '9'

  def isLetter(c: Char): Boolean = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')

  def isHex(c: Char): Boolean = isDigit(c) || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F')

  def isDigits(s: String): Boolean = s.nonEmpty && s.forall(isDigit)

  /** 1 to `max` decimal digits with no leading zero, so `0` is refused. */
  def isPositiveNumber(s: String, max: Int): Boolean =
    isDigits(s) && s.length <= max && s.charAt(0) != '0'
}

/** The URL form of spec section 1: `scheme "://" authority path`, with `scheme` `http` or `https`
  * (ASCII case-insensitive). `authority` is the text after `://` up to the first `/` or the end.
  */
private[domain] final case class DraftUrl(authority: String, path: String) {

  /** True when the authority equals one of `hosts`, ASCII case-insensitively. An authority with
    * userinfo or a port equals no listed host.
    */
  def hostIn(hosts: Vector[String]): Boolean =
    hosts.exists(h => DraftAscii.equalsIgnoringCase(authority, h))

  /** The path segments after the URL-form checks of spec section 1, or None when they refuse the
    * path: a query (`?`), a fragment (`#`), an empty segment (`//` inside the path), a `.` or `..`
    * segment, or two or more trailing `/`. Exactly one trailing `/` is removed first. An empty path
    * gives no segments.
    */
  def segments: Option[Vector[String]] =
    if (path.indexOf('?') >= 0 || path.indexOf('#') >= 0) None
    else {
      val trimmed = if (path.endsWith("/")) path.substring(0, path.length - 1) else path
      if (trimmed.isEmpty) Some(Vector.empty[String])
      else {
        val parts = trimmed.substring(1).split("/", -1).toVector
        if (parts.exists(p => p.isEmpty || p == "." || p == "..")) None else Some(parts)
      }
    }
}

private[domain] object DraftUrl {

  /** The URL form of `raw`, or None when it does not begin with `http://` or `https://` (ASCII
    * case-insensitive).
    */
  def parse(raw: String): Option[DraftUrl] = {
    val start =
      if (DraftAscii.startsWithIgnoringCase(raw, "https://")) 8
      else if (DraftAscii.startsWithIgnoringCase(raw, "http://")) 7
      else -1
    if (start < 0) None
    else {
      val rest = raw.substring(start)
      val slash = rest.indexOf('/')
      if (slash < 0) Some(DraftUrl(rest, ""))
      else Some(DraftUrl(rest.substring(0, slash), rest.substring(slash)))
    }
  }
}

/** The DRAFT normalizer `source-identifier-normalization-v2` (spec sections 1 and 2). For `doi`,
  * `openalex-work`, `orcid` and `openalex-author` it is `source-identifier-normalization-v1`
  * exactly, whatever the context: §1's character refusal does not bind them. For the four new
  * namespaces it applies, in order: the character refusal of §1, the grammar of the namespace in
  * the given context, and the 512-unit refusal of §1 on the normalized form, last. A refused value
  * is None, never repaired: no percent-decoding, Unicode normalization, trimming or entity
  * decoding.
  *
  * Total: a null namespace, context or value gives None. Every Some is a fixed point of the
  * dedicated-context normalizer of its namespace and a `Text.isToken` value of at most 512 UTF-16
  * units.
  */
object SourceIdentifierNormalizationV2Draft {
  import IdentifierNamespaceV2Draft._
  import IdentifierContextV2Draft._

  /** The DRAFT label. NOT ACCEPTED, adopted by nothing. The v1 object and its `Version` are
    * unchanged.
    */
  val Version: String = "source-identifier-normalization-v2"

  /** The 512-unit bound on a normalized form of a new namespace (spec section 1). */
  val MaxNormalizedLength: Int = 512

  // ---- arXiv (section 2.1) ----------------------------------------------------------------------

  val ArxivHosts: Vector[String] = Vector("arxiv.org", "www.arxiv.org", "export.arxiv.org")

  /** The closed old-style archive list of section 2.1, folded. The policy owner's list: arXiv's
    * pages give no complete enumeration (D6, record 878, OQ-EI-3 closed). An archive outside it is
    * refused, which is abstention.
    */
  val ArxivOldStyleArchives: Vector[String] = Vector(
    "acc-phys",
    "adap-org",
    "alg-geom",
    "ao-sci",
    "astro-ph",
    "atom-ph",
    "bayes-an",
    "chao-dyn",
    "chem-ph",
    "cmp-lg",
    "comp-gas",
    "cond-mat",
    "cs",
    "dg-ga",
    "funct-an",
    "gr-qc",
    "hep-ex",
    "hep-lat",
    "hep-ph",
    "hep-th",
    "math",
    "math-ph",
    "mtrl-th",
    "nlin",
    "nucl-ex",
    "nucl-th",
    "patt-sol",
    "physics",
    "plasm-ph",
    "q-alg",
    "q-bio",
    "quant-ph",
    "solv-int",
    "supr-con"
  )

  private val ArxivPrefix = "arxiv:"

  // ---- Semantic Scholar (section 2.2) -----------------------------------------------------------

  val SemanticScholarPaperHosts: Vector[String] =
    Vector("www.semanticscholar.org", "semanticscholar.org")

  val SemanticScholarCorpusHosts: Vector[String] = Vector("api.semanticscholar.org")

  private val CorpusPrefix = "corpusid:"

  // ---- repository URL (section 2.3) -------------------------------------------------------------

  val GitHubHosts: Vector[String] = Vector("github.com", "www.github.com")
  val GitLabHosts: Vector[String] = Vector("gitlab.com", "www.gitlab.com")
  val BitbucketHosts: Vector[String] = Vector("bitbucket.org", "www.bitbucket.org")
  val ZenodoHosts: Vector[String] = Vector("zenodo.org", "www.zenodo.org")

  val RepositoryHosts: Vector[String] = GitHubHosts ++ GitLabHosts ++ BitbucketHosts ++ ZenodoHosts

  /** The closed reserved first-segment lists of section 2.3, compared ASCII case-insensitively on
    * every host (EI-PC-13). The GitHub and Bitbucket lists are the policy owner's lists, not
    * documented by those hosts (D6, record 878): a refusal on them is abstention only.
    */
  val GitHubReserved: Vector[String] = Vector(
    "about",
    "account",
    "apps",
    "blog",
    "collections",
    "contact",
    "enterprise",
    "events",
    "explore",
    "features",
    "issues",
    "join",
    "login",
    "logout",
    "marketplace",
    "new",
    "notifications",
    "organizations",
    "orgs",
    "pricing",
    "pulls",
    "search",
    "security",
    "settings",
    "site",
    "sponsors",
    "topics",
    "trending"
  )

  /** GitLab's documented reserved top-level group names (D6, record 878; 39 names), compared with
    * the first segment. `-` and `.well-known` are already refused by the segment grammar and are
    * listed so that the list is the documented one.
    */
  val GitLabReserved: Vector[String] = Vector(
    "-",
    ".well-known",
    "404.html",
    "422.html",
    "500.html",
    "502.html",
    "503.html",
    "admin",
    "api",
    "apple-touch-icon.png",
    "assets",
    "dashboard",
    "deploy.html",
    "explore",
    "favicon.ico",
    "favicon.png",
    "files",
    "groups",
    "health_check",
    "help",
    "import",
    "jwt",
    "login",
    "oauth",
    "profile",
    "projects",
    "public",
    "robots.txt",
    "s",
    "search",
    "sitemap",
    "sitemap.xml",
    "sitemap.xml.gz",
    "slash-command-logo.png",
    "snippets",
    "unsubscribes",
    "uploads",
    "users",
    "v2"
  )

  /** GitLab's documented reserved project names (D6, record 878; 21 names), refused as the last
    * segment. A name holding `/` is compared with the same number of trailing segments joined by
    * `/`, whenever the path has at least that many segments. ASCII case-insensitive, after the one
    * `.git` removal of step 4.
    */
  val GitLabReservedProjectNames: Vector[String] = Vector(
    "-",
    "badges",
    "blame",
    "blob",
    "builds",
    "commits",
    "create",
    "create_dir",
    "edit",
    "environments/folders",
    "files",
    "find_file",
    "gitlab-lfs/objects",
    "info/lfs/objects",
    "new",
    "preview",
    "raw",
    "refs",
    "tree",
    "update",
    "wikis"
  )

  val BitbucketReserved: Vector[String] = Vector("account", "dashboard", "product", "repo", "site")

  /** The normalized form of a Zenodo record `N`. */
  val ZenodoRecordPrefix: String = "https://zenodo.org/records/"

  /** True when `n` is a Zenodo record number: 1 to 12 decimal digits with no leading zero. */
  def isZenodoNumber(n: String): Boolean = n != null && DraftAscii.isPositiveNumber(n, 12)

  // ---- the normalizer ---------------------------------------------------------------------------

  /** The normalized value of `raw` in `namespace` from `context`, or None when it is refused. */
  def normalize(
      namespace: IdentifierNamespaceV2Draft,
      context: IdentifierContextV2Draft,
      raw: String
  ): Option[String] =
    if (namespace == null || context == null || raw == null) None
    else
      namespace.v1 match {
        case Some(v1) => SourceIdentifierNormalization.normalize(v1, raw)
        case None     =>
          if (refusedCharacters(raw)) None
          else {
            val result = namespace match {
              case Arxiv                 => arxiv(context, raw)
              case SemanticScholarPaper  => semanticScholarPaper(context, raw)
              case SemanticScholarCorpus => semanticScholarCorpus(context, raw)
              case RepositoryUrl         => repositoryUrl(raw)
              case _                     => None
            }
            result.filter(v => v.length <= MaxNormalizedLength && Text.isToken(v))
          }
      }

  /** The character refusal of section 1, which binds the four new namespaces only: any non-ASCII
    * code point, whitespace (U+0009 to U+000D, U+0020), control character, or any of `\`, `%`, `"`,
    * `<`, `>`.
    */
  def refusedCharacters(raw: String): Boolean =
    raw.exists(c => c < '!' || c > '~' || c == '\\' || c == '%' || c == '"' || c == '<' || c == '>')

  /** The bare form `ID VER` of `r`, as section 4 step 1a reads the rest of an arXiv DataCite DOI:
    * §1's character refusal applies, and a prefixed or URL form is refused.
    */
  def arxivBare(r: String): Option[String] =
    if (r == null || refusedCharacters(r)) None else arxivIdVersion(r)

  private def arxiv(context: IdentifierContextV2Draft, raw: String): Option[String] =
    DraftUrl.parse(raw) match {
      case Some(url) =>
        if (!url.hostIn(ArxivHosts)) None
        else
          url.segments.flatMap { segs =>
            if (segs.size < 2) None
            else {
              val rest = segs.tail.mkString("/")
              segs.head match {
                case "abs" => arxivIdVersion(rest)
                case "pdf" =>
                  arxivIdVersion(if (rest.endsWith(".pdf")) rest.dropRight(4) else rest)
                case _ => None
              }
            }
          }
      case None =>
        if (context != Dedicated) None
        else if (DraftAscii.startsWithIgnoringCase(raw, ArxivPrefix))
          arxivIdVersion(raw.substring(ArxivPrefix.length))
        else arxivIdVersion(raw)
    }

  /** `ID VER`: a new-style or old-style ID, then an optional version, which is dropped. */
  private def arxivIdVersion(s: String): Option[String] = {
    val v = math.max(s.lastIndexOf('v'), s.lastIndexOf('V'))
    val hasVersion = v > 0 && DraftAscii.isDigits(s.substring(v + 1))
    if (hasVersion && !DraftAscii.isPositiveNumber(s.substring(v + 1), 4)) None
    else {
      val id = if (hasVersion) s.substring(0, v) else s
      if (id.indexOf('/') >= 0) arxivOldStyle(id) else arxivNewStyle(id)
    }
  }

  private def month(mm: String): Boolean = mm >= "01" && mm <= "12"

  /** `YYMM "." NUMBER` (section 2.1). */
  private def arxivNewStyle(id: String): Option[String] =
    if (id.length < 9 || id.charAt(4) != '.') None
    else {
      val yymm = id.substring(0, 4)
      val number = id.substring(5)
      val digitsOk = DraftAscii.isDigits(yymm) && DraftAscii.isDigits(number)
      val lengthOk = if (yymm <= "1412") number.length == 4 else number.length == 5
      if (
        digitsOk && month(yymm.substring(2)) && yymm >= "0704" && lengthOk &&
        number.exists(_ != '0')
      ) Some(id)
      else None
    }

  /** `ARCHIVE [ "." CLASS ] "/" YYMMNNN` (section 2.1): the archive folded, the class dropped. */
  private def arxivOldStyle(id: String): Option[String] = {
    val slash = id.indexOf('/')
    val left = id.substring(0, slash)
    val number = id.substring(slash + 1)
    val dot = left.indexOf('.')
    val archive = DraftAscii.fold(if (dot < 0) left else left.substring(0, dot))
    val classOk =
      dot < 0 || {
        val cls = left.substring(dot + 1)
        cls.length == 2 && cls.forall(DraftAscii.isLetter)
      }
    val yymm = if (number.length == 7) number.substring(0, 4) else ""
    val numberOk =
      number.length == 7 && DraftAscii.isDigits(number) && month(yymm.substring(2)) &&
        ((yymm >= "9108" && yymm <= "9912") || (yymm >= "0001" && yymm <= "0703")) &&
        number.substring(4) != "000"
    if (classOk && numberOk && ArxivOldStyleArchives.contains(archive))
      Some(archive + "/" + number)
    else None
  }

  private def isHex40(h: String): Boolean = h.length == 40 && h.forall(DraftAscii.isHex)

  private def semanticScholarPaper(context: IdentifierContextV2Draft, raw: String): Option[String] =
    DraftUrl.parse(raw) match {
      case Some(url) =>
        if (!url.hostIn(SemanticScholarPaperHosts)) None
        else
          url.segments.flatMap { segs =>
            val hex =
              if (segs.size == 2 && segs.head == "paper") Some(segs(1))
              else if (
                segs.size == 3 && segs.head == "paper" &&
                segs(1).forall(c => DraftAscii.isLetter(c) || DraftAscii.isDigit(c) || c == '-')
              ) Some(segs(2))
              else None
            hex.filter(isHex40).map(DraftAscii.fold)
          }
      case None =>
        if (context == Dedicated && isHex40(raw)) Some(DraftAscii.fold(raw)) else None
    }

  private def corpusNumber(n: String): Option[String] =
    if (DraftAscii.isPositiveNumber(n, 15)) Some(n) else None

  private def semanticScholarCorpus(
      context: IdentifierContextV2Draft,
      raw: String
  ): Option[String] =
    DraftUrl.parse(raw) match {
      case Some(url) =>
        if (!url.hostIn(SemanticScholarCorpusHosts)) None
        else
          url.segments.flatMap { segs =>
            if (segs.size == 1 && DraftAscii.startsWithIgnoringCase(segs.head, CorpusPrefix))
              corpusNumber(segs.head.substring(CorpusPrefix.length))
            else None
          }
      case None =>
        if (context != Dedicated) None
        else if (DraftAscii.startsWithIgnoringCase(raw, CorpusPrefix))
          corpusNumber(raw.substring(CorpusPrefix.length))
        else corpusNumber(raw)
    }

  /** Step 4: removes one trailing lower-case `.git` from the last segment. On GitHub the path is
    * already folded (step 3), so a raw `.GIT` is removed too; on GitLab and Bitbucket it is not.
    */
  private def removeGit(segs: Vector[String]): Vector[String] = {
    val last = segs.last
    if (last.endsWith(".git")) segs.init :+ last.substring(0, last.length - 4) else segs
  }

  private def segmentChars(s: String, lowerOnly: Boolean): Boolean =
    s.forall { c =>
      DraftAscii.isDigit(c) || c == '_' || c == '.' || c == '-' ||
      (if (lowerOnly) c >= 'a' && c <= 'z' else DraftAscii.isLetter(c))
    }

  private def reserved(first: String, list: Vector[String]): Boolean =
    list.exists(r => DraftAscii.equalsIgnoringCase(first, r))

  /** True when the trailing segments of `segs` equal a reserved GitLab project name (D6): a name of
    * `k` segments is compared with the last `k` segments joined by `/`, when there are at least
    * `k`.
    */
  private def reservedGitLabProject(segs: Vector[String]): Boolean =
    GitLabReservedProjectNames.exists { name =>
      val k = name.split("/", -1).length
      segs.size >= k && DraftAscii.equalsIgnoringCase(segs.takeRight(k).mkString("/"), name)
    }

  private def keptCaseSegment(s: String, max: Int): Boolean =
    s.nonEmpty && s.length <= max && segmentChars(s, lowerOnly = false) &&
      s.charAt(0) != '-' && s.charAt(0) != '.'

  /** Section 2.3, steps 1 to 6 (the caller applies step 1 and step 7). The host selects the
    * grammar. The URL forms are the same in both contexts.
    */
  private def repositoryUrl(raw: String): Option[String] =
    DraftUrl.parse(raw).flatMap { url =>
      url.segments.flatMap { parsed =>
        if (parsed.isEmpty) None
        else if (url.hostIn(GitHubHosts)) {
          val segs = removeGit(parsed.map(DraftAscii.fold))
          if (segs.size != 2) None
          else {
            val owner = segs(0)
            val repo = segs(1)
            val ownerOk =
              owner.nonEmpty && owner.length <= 39 &&
                owner.forall(c => (c >= 'a' && c <= 'z') || DraftAscii.isDigit(c) || c == '-') &&
                !owner.startsWith("-") && !owner.endsWith("-") && !reserved(owner, GitHubReserved)
            val repoOk =
              repo.nonEmpty && repo.length <= 100 && segmentChars(repo, lowerOnly = true) &&
                repo != "." && repo != ".." && !DraftAscii.endsWithIgnoringCase(repo, ".git")
            if (ownerOk && repoOk) Some("https://github.com/" + owner + "/" + repo) else None
          }
        } else if (url.hostIn(GitLabHosts)) {
          val segs = removeGit(parsed)
          val last = segs.last
          val ok =
            segs.size >= 2 && segs.size <= 20 && segs.forall(s => keptCaseSegment(s, 255)) &&
              !reserved(segs.head, GitLabReserved) && !reservedGitLabProject(segs) &&
              !DraftAscii.endsWithIgnoringCase(last, ".git") &&
              !DraftAscii.endsWithIgnoringCase(last, ".atom")
          if (ok) Some("https://gitlab.com/" + segs.mkString("/")) else None
        } else if (url.hostIn(BitbucketHosts)) {
          val segs = removeGit(parsed)
          val ok =
            segs.size == 2 && keptCaseSegment(segs(0), 62) && keptCaseSegment(segs(1), 128) &&
              !reserved(segs(0), BitbucketReserved) &&
              !DraftAscii.endsWithIgnoringCase(segs(1), ".git")
          if (ok) Some("https://bitbucket.org/" + segs.mkString("/")) else None
        } else if (url.hostIn(ZenodoHosts)) {
          val number = parsed match {
            case Vector("record", n)                => Some(n)
            case Vector("records", n)               => Some(n)
            case Vector("doi", "10.5281", zenodoId) =>
              if (zenodoId.startsWith("zenodo.")) Some(zenodoId.substring(7)) else None
            case _ => None
          }
          number.filter(isZenodoNumber).map(ZenodoRecordPrefix + _)
        } else None
      }
    }

  /** True when `value` would be a group or conflict key of `namespace`: a fixed point of the
    * dedicated-context normalizer (spec section 1, "Context of the K1 fixed-point test").
    */
  def isFixedPoint(namespace: IdentifierNamespaceV2Draft, value: String): Boolean =
    value != null && normalize(namespace, Dedicated, value).contains(value)
}

/** The K1 ruling of Phase 4D carried over to the DRAFT `exact-identifier-v2` (spec section 1 and
  * vectors FP1 to FP7). Unwired: `ExactIdentifierRules.keyProblem` is unchanged and still governs
  * every `-v1` record.
  */
object ExactIdentifierRulesV2Draft {

  /** The two `doi` prefixes that section 4 routes out of `doi` (steps 1a and 1b). */
  val RoutedDoiPrefixes: Vector[String] = Vector("10.48550/arxiv.", "10.5281/zenodo.")

  /** True when a normalized DOI `d` starts with a routed prefix. */
  def isRoutedDoi(d: String): Boolean = d != null && RoutedDoiPrefixes.exists(p => d.startsWith(p))

  /** None when `value` is a key of `namespace` in a `-v2` group or conflict record, otherwise the
    * reason:
    *
    *   - a new namespace: `normalize(namespace, v) == Some(v)` in the dedicated context, never a
    *     link context;
    *   - `openalex-work`, `orcid`, `openalex-author`: v1's K1, unchanged;
    *   - `doi`: v1's K1, and also not starting with a routed prefix, because section 4 never makes
    *     a `doi` observation with either prefix.
    *
    * A null namespace or value is left to the null checks of the caller, as in v1.
    */
  def keyProblem(namespace: IdentifierNamespaceV2Draft, value: String): Option[String] =
    if (namespace == null || value == null) None
    else
      namespace.v1 match {
        case Some(v1) =>
          ExactIdentifierRules.keyProblem(v1, value).orElse {
            if (namespace == IdentifierNamespaceV2Draft.Doi && isRoutedDoi(value))
              Some(
                "must not start with a routed prefix (" + RoutedDoiPrefixes.mkString(", ") +
                  "): exact-identifier-v2 never observes such a doi value"
              )
            else None
          }
        case None =>
          if (SourceIdentifierNormalizationV2Draft.isFixedPoint(namespace, value)) None
          else
            Some(
              "must be a normalized " + namespace.wire + " key: a fixed point of " +
                SourceIdentifierNormalizationV2Draft.Version + " in the dedicated context"
            )
      }
}
