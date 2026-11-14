package scholarchain.domain

import org.scalatest.funsuite.AnyFunSuite

/** DRAFT `exact-identifier-v2` (spec D4, SHA-256 2bb67f10...ce44, work order 5A-DOM-EI2, record
  * 838; D6, SHA-256 3c90056e...9d80, work order 5A-DOM-876, record 885): the normalizer vectors of
  * section 11, checked by hand against the policy text. A1 to A37 (11.1, `arxiv`), S1 to S15 (11.3,
  * Semantic Scholar), G1 to G44 (11.4, `repository-url`; G40 to G44 and GitLab's documented
  * reserved lists are D6) and FP1 to FP7 (11.5, the K1 fixed-point rule). Every value is synthetic.
  * The code under test is unwired: no run, configuration or codec reaches it.
  *
  * Shared test source for the `core` and `core212` variants.
  */
class SourceIdentifierNormalizationV2DraftSpec extends AnyFunSuite {
  import IdentifierNamespaceV2Draft._
  import IdentifierContextV2Draft._

  private def n(ns: IdentifierNamespaceV2Draft, ctx: IdentifierContextV2Draft, raw: String) =
    SourceIdentifierNormalizationV2Draft.normalize(ns, ctx, raw)

  /** (vector ID, context, raw, expected). */
  private type Row = (String, IdentifierContextV2Draft, String, Option[String])

  private def check(ns: IdentifierNamespaceV2Draft, rows: Vector[Row]): Unit =
    rows.foreach { case (id, ctx, raw, expected) =>
      withClue(id + " " + ctx.label + " [" + raw + "]: ") {
        assertResult(expected)(n(ns, ctx, raw))
      }
    }

  /** Every result is a dedicated-context fixed point, a token and at most 512 units. */
  private def fixedPoints(ns: IdentifierNamespaceV2Draft, rows: Vector[Row]): Unit =
    rows.flatMap(_._4).foreach { v =>
      withClue(ns.wire + " " + v + ": ") {
        assertResult(Some(v))(n(ns, Dedicated, v))
        assert(Text.isToken(v) && v.length <= 512)
      }
    }

  // ---- 11.1 arxiv ----------------------------------------------------------------------------------

  private val A = Some("2101.00001")

  private val arxivRows: Vector[Row] = Vector(
    ("A1", Dedicated, "2101.00001", A),
    ("A2", Dedicated, "2101.00001v3", A),
    ("A3", Dedicated, "arXiv:2101.00001v2", A),
    ("A4", Dedicated, "ARXIV:2101.00001", A),
    ("A5", Link, "https://arxiv.org/abs/2101.00001v1", A),
    ("A6", Link, "http://arxiv.org/pdf/2101.00001v1.pdf", A),
    ("A7", Link, "https://export.arxiv.org/abs/0704.0001", Some("0704.0001")),
    ("A8", Link, "https://arxiv.org/abs/2101.00001/", A),
    ("A9", Dedicated, "1412.9999", Some("1412.9999")),
    ("A10", Dedicated, "0704.00001", None),
    ("A11", Dedicated, "1501.0001", None),
    ("A12", Dedicated, "0703.0001", None),
    ("A13", Dedicated, "2113.00001", None),
    ("A14", Dedicated, "2101.00000", None),
    ("A15", Dedicated, "2101.00001v0", None),
    ("A16", Dedicated, "2101.00001v01", None),
    ("A17", Dedicated, "hep-th/9901001", Some("hep-th/9901001")),
    ("A18", Dedicated, "math.GT/0309136", Some("math/0309136")),
    ("A19", Dedicated, "arXiv:hep-th/9901001v2", Some("hep-th/9901001")),
    ("A20", Link, "https://arxiv.org/abs/hep-th/9901001", Some("hep-th/9901001")),
    ("A21", Dedicated, "HEP-TH/9901001", Some("hep-th/9901001")),
    ("A22", Dedicated, "foo-bar/9901001", None),
    ("A23", Dedicated, "hep-th/0704001", None),
    ("A24", Dedicated, "hep-th/9107001", None),
    ("A25", Dedicated, "hep-th/9901000", None),
    ("A26", Link, "https://arxiv.org/abs/2101.00001?context=cs", None),
    ("A27", Link, "https://arxiv.org/abs/2101.00001#v2", None),
    ("A28", Link, "https://arxiv.org/a/smith_j_1", None),
    ("A29", Link, "https://ar5iv.labs.arxiv.org/html/2101.00001", None),
    ("A30", Link, "arXiv:2101.00001", None),
    ("A31", Dedicated, " 2101.00001", None),
    ("A32", Dedicated, "arXiv: 2101.00001", None),
    ("A33", Dedicated, "10.48550/arXiv.2101.00001", None),
    ("A34", Link, "https://arxiv.org/abs/2101.00001//", None),
    ("A35", Dedicated, "math.GTX/0309136", None),
    ("A36", Link, "https://arxiv.org/ABS/2101.00001", None),
    ("A37", Link, "https://arxiv.org/pdf/2101.00001.PDF", None)
  )

  test("11.1: arxiv vectors A1 to A37") {
    assertResult(37)(arxivRows.size)
    assertResult((1 to 37).map("A" + _).toVector)(arxivRows.map(_._1))
    check(Arxiv, arxivRows)
    fixedPoints(Arxiv, arxivRows)
  }

  test("2.1: URL forms are accepted in both contexts; bare and prefixed forms in dedicated only") {
    val urls = arxivRows.filter(r => r._2 == Link && r._3.startsWith("http"))
    urls.foreach { case (id, _, raw, expected) =>
      withClue(id + ": ")(assertResult(expected)(n(Arxiv, Dedicated, raw)))
    }
    val bareOrPrefixed = arxivRows.filter(r => r._2 == Dedicated && r._4.isDefined)
    assert(bareOrPrefixed.nonEmpty)
    bareOrPrefixed.foreach { case (id, _, raw, _) =>
      withClue(id + " in a link context: ")(assertResult(None)(n(Arxiv, Link, raw)))
    }
    // A30's text in its dedicated context
    assertResult(A)(n(Arxiv, Dedicated, "arXiv:2101.00001"))
  }

  test("2.1: grammar edges (synthetic, beyond the vectors)") {
    val rows: Vector[Row] = Vector(
      ("first 5-digit month", Dedicated, "1501.00001", Some("1501.00001")),
      ("month 00", Dedicated, "2100.00001", None),
      ("version 4 digits", Dedicated, "2101.00001v9999", A),
      ("version 5 digits", Dedicated, "2101.00001V10000", None),
      ("upper-case V", Dedicated, "2101.00001V2", A),
      ("old-style first month", Dedicated, "cs/9108001", Some("cs/9108001")),
      ("old-style last month", Dedicated, "math/0703999", Some("math/0703999")),
      ("old-style 0000", Dedicated, "math/0000001", None),
      ("old-style month 13", Dedicated, "math/9913001", None),
      ("old-style 6 digits", Dedicated, "math/990100", None),
      ("old-style archive with v", Dedicated, "solv-int/9901001v1", Some("solv-int/9901001")),
      ("class of one letter", Dedicated, "math.G/0309136", None),
      ("class with digit", Dedicated, "math.G1/0309136", None),
      (
        "class dropped in a URL",
        Link,
        "https://arxiv.org/abs/math.GT/0309136",
        Some("math/0309136")
      ),
      ("pdf path without .pdf", Link, "https://www.arxiv.org/pdf/2101.00001", A),
      (".pdf on an abs path", Link, "https://arxiv.org/abs/2101.00001.pdf", None),
      ("host case", Link, "HTTPS://ArXiv.Org/abs/2101.00001", A),
      ("port", Link, "https://arxiv.org:443/abs/2101.00001", None),
      ("userinfo", Link, "https://u@arxiv.org/abs/2101.00001", None),
      ("other path", Link, "https://arxiv.org/list/cs/2101", None),
      ("html path", Link, "https://arxiv.org/html/2101.00001", None),
      ("dot segment", Link, "https://arxiv.org/abs/./2101.00001", None),
      ("ftp scheme", Link, "ftp://arxiv.org/abs/2101.00001", None),
      ("non-ASCII digit", Dedicated, "2101.0000" + 0x0661.toChar, None),
      ("percent", Dedicated, "2101.00001%20", None),
      ("empty", Dedicated, "", None)
    )
    check(Arxiv, rows)
    fixedPoints(Arxiv, rows)
    assertResult(None)(n(Arxiv, Dedicated, null))
    assertResult(None)(n(null, Dedicated, "2101.00001"))
    assertResult(None)(n(Arxiv, null, "2101.00001"))
  }

  // ---- 11.3 Semantic Scholar -----------------------------------------------------------------------

  private val hex = "0123456789abcdef0123456789abcdef01234567"
  private val H = Some(hex)
  private val C = Some("9000001")

  private val paperRows: Vector[Row] = Vector(
    ("S1", Dedicated, hex, H),
    ("S2", Dedicated, "0123456789ABCDEF0123456789ABCDEF01234567", H),
    ("S3", Dedicated, "0123456789abcdef0123456789abcdef0123456", None),
    ("S4", Dedicated, "0123456789abcdef0123456789abcdef0123456g", None),
    ("S5", Link, "https://www.semanticscholar.org/paper/A-Synthetic-Title/" + hex, H),
    ("S6", Link, "https://www.semanticscholar.org/paper/" + hex, H),
    ("S7", Link, "https://www.semanticscholar.org/paper/x/y/" + hex, None),
    ("S13", Link, "https://www.semanticscholar.org/author/9000001", None),
    ("S14", Link, "https://www.semanticscholar.org/paper/" + hex + "?utm=x", None)
  )

  private val corpusRows: Vector[Row] = Vector(
    ("S8", Dedicated, "CorpusId:9000001", C),
    ("S9", Dedicated, "corpusid:9000001", C),
    ("S10", Dedicated, "CorpusId:09000001", None),
    ("S11", Dedicated, "CorpusId:0", None),
    ("S12", Link, "https://api.semanticscholar.org/CorpusID:9000001", C),
    ("S13", Link, "https://www.semanticscholar.org/author/9000001", None)
  )

  test("11.3: Semantic Scholar vectors S1 to S14") {
    assertResult((1 to 14).map("S" + _).toSet)((paperRows ++ corpusRows).map(_._1).toSet)
    check(SemanticScholarPaper, paperRows)
    check(SemanticScholarCorpus, corpusRows)
    fixedPoints(SemanticScholarPaper, paperRows)
    fixedPoints(SemanticScholarCorpus, corpusRows)
  }

  test("2.2: contexts, hosts and grammar edges (synthetic, beyond the vectors)") {
    check(
      SemanticScholarPaper,
      Vector(
        ("bare hex in a link context", Link, hex, None),
        ("URL in a dedicated context", Dedicated, "https://semanticscholar.org/paper/" + hex, H),
        ("41 hex", Dedicated, hex + "0", None),
        ("slug with a dot", Link, "https://www.semanticscholar.org/paper/a.b/" + hex, None),
        ("upper-case path literal", Link, "https://www.semanticscholar.org/Paper/" + hex, None),
        ("api host", Link, "https://api.semanticscholar.org/paper/" + hex, None)
      )
    )
    check(
      SemanticScholarCorpus,
      Vector(
        ("bare N in a dedicated corpus-ID field", Dedicated, "9000001", C),
        ("bare N in a link context", Link, "9000001", None),
        ("prefixed in a link context", Link, "CorpusId:9000001", None),
        ("15 digits", Dedicated, "123456789012345", Some("123456789012345")),
        ("16 digits", Dedicated, "1234567890123456", None),
        ("API prefix case", Link, "https://api.semanticscholar.org/corpusid:9000001", C),
        (
          "graph API",
          Link,
          "https://api.semanticscholar.org/graph/v1/paper/CorpusID:9000001",
          None
        ),
        ("www host", Link, "https://www.semanticscholar.org/CorpusID:9000001", None),
        ("space after colon", Dedicated, "CorpusId: 9000001", None)
      )
    )
  }

  test("S15 (EI-PC-4): a paperId and a CorpusId fall in two namespaces, never compared") {
    // L has only SP = {S1 value}, R has only SC = {9000001}. Each value is refused by the other
    // namespace, so neither namespace holds a value on both sides: absence in both, never a
    // difference. The annex flags of section 7.2 (s2PaperShared, s2CorpusShared) are not
    // implemented by this order (see the report).
    val left = hex
    val right = "CorpusId:9000001"
    assertResult(H)(n(SemanticScholarPaper, Dedicated, left))
    assertResult(None)(n(SemanticScholarCorpus, Dedicated, left))
    assertResult(C)(n(SemanticScholarCorpus, Dedicated, right))
    assertResult(None)(n(SemanticScholarPaper, Dedicated, right))
    val sp = (Vector(left).flatMap(n(SemanticScholarPaper, Dedicated, _)), Vector.empty[String])
    val sc = (Vector.empty[String], Vector(right).flatMap(n(SemanticScholarCorpus, Dedicated, _)))
    assert(sp._1.nonEmpty && sp._2.isEmpty)
    assert(sc._1.isEmpty && sc._2.nonEmpty)
  }

  // ---- 11.4 repository-url -------------------------------------------------------------------------

  private val gitlabA = "https://gitlab.com/" + ("a" * 245) + "/"

  private val repoRows: Vector[(String, String, Option[String])] = Vector(
    ("G1", "https://github.com/Owner-1/My.Repo", Some("https://github.com/owner-1/my.repo")),
    ("G2", "http://www.github.com/owner/repo.git", Some("https://github.com/owner/repo")),
    ("G3", "https://github.com/owner/repo/", Some("https://github.com/owner/repo")),
    ("G4", "https://github.com/owner/repo/tree/main/sub", None),
    ("G5", "https://github.com/owner", None),
    ("G6", "https://github.com/topics/nlp", None),
    ("G7", "https://github.com/-owner/repo", None),
    ("G8", "https://github.com/owner/repo.git.git", None),
    ("G9", "git@github.com:owner/repo.git", None),
    ("G10", "https://github.com/owner/repo#readme", None),
    ("G11", "https://github.com:443/owner/repo", None),
    ("G12", "https://user@github.com/owner/repo", None),
    ("G13", "https://github.com/owner/repo%20x", None),
    ("G14", "https://gitlab.com/Group/Sub/Project", Some("https://gitlab.com/Group/Sub/Project")),
    ("G15", "https://gitlab.com/group/project.git", Some("https://gitlab.com/group/project")),
    ("G16", "https://gitlab.com/group/project/-/tree/main", None),
    ("G17", "https://bitbucket.org/workspace/repo", Some("https://bitbucket.org/workspace/repo")),
    ("G18", "https://bitbucket.org/workspace/repo/src/master/", None),
    ("G19", "https://zenodo.org/record/9000001", Some("https://zenodo.org/records/9000001")),
    ("G20", "https://zenodo.org/records/9000001", Some("https://zenodo.org/records/9000001")),
    (
      "G21",
      "https://zenodo.org/doi/10.5281/zenodo.9000001",
      Some("https://zenodo.org/records/9000001")
    ),
    ("G22", "https://zenodo.org/records/09000001", None),
    ("G23", "https://sandbox.zenodo.org/records/1", None),
    ("G24", "https://zenodo.org/badge/latestdoi/9000001", None),
    ("G25", "https://GitHub.com/owner/repo", Some("https://github.com/owner/repo")),
    ("G26", gitlabA + ("b" * 247), Some(gitlabA + ("b" * 247))),
    ("G27", gitlabA + ("b" * 248), None),
    ("G28", gitlabA + ("b" * 247) + ".git", Some(gitlabA + ("b" * 247))),
    ("G29", "https://github.com/Owner/Repo.GIT", Some("https://github.com/owner/repo")),
    ("G30", "https://gitlab.com/group/project.GIT", None),
    (
      "G31",
      "https://bitbucket.org/workspace/repo.git",
      Some("https://bitbucket.org/workspace/repo")
    ),
    ("G32", "https://github.com/owner/repo.git/", Some("https://github.com/owner/repo")),
    ("G33", "https://bitbucket.org/workspace/repo.git.git", None),
    ("G34", "http://gitlab.com/" + ("a" * 245) + "/" + ("b" * 248), None),
    ("G35", "https://gitlab.com/Explore/project", None),
    ("G36", "https://bitbucket.org/DASHBOARD/repo", None),
    ("G37", "https://zenodo.org/Records/9000001", None),
    ("G38", "https://doi.org/10.5281/zenodo.9000001", None),
    ("G39", "10.5281/zenodo.9000001", None),
    ("G40", "https://gitlab.com/uploads/project", None),
    ("G41", "https://gitlab.com/group/raw", None),
    ("G42", "https://gitlab.com/group/info/lfs/objects", None),
    ("G43", "https://gitlab.com/group/Blob", None),
    ("G44", "https://gitlab.com/environments/folders", None)
  )

  test("11.4: repository-url vectors G1 to G44, in both contexts") {
    assertResult((1 to 44).map("G" + _).toVector)(repoRows.map(_._1))
    val rows: Vector[Row] =
      repoRows.flatMap { case (id, raw, expected) =>
        Vector((id, Link, raw, expected), (id, Dedicated, raw, expected))
      }
    check(RepositoryUrl, rows)
    fixedPoints(RepositoryUrl, rows)
  }

  test("1: the 512-unit bound is on the normalized form, never truncated (G26 to G28, G34)") {
    val g26 = repoRows(25)._2
    val g27 = repoRows(26)._2
    val g28 = repoRows(27)._2
    val g34 = repoRows(33)._2
    assertResult(512)(g26.length)
    assertResult(513)(g27.length)
    assertResult(516)(g28.length)
    assertResult(512)(g34.length)
    assertResult(512)(n(RepositoryUrl, Link, g28).get.length)
    // G34's https form is G27: 513 units, refused
    assertResult(g27)("https" + g34.substring(4))
  }

  test("2.3: grammar edges (synthetic, beyond the vectors)") {
    check(
      RepositoryUrl,
      Vector(
        (
          "GitHub owner 39",
          Link,
          "https://github.com/" + ("o" * 39) + "/r",
          Some("https://github.com/" + ("o" * 39) + "/r")
        ),
        ("GitHub owner 40", Link, "https://github.com/" + ("o" * 40) + "/r", None),
        ("GitHub owner ends in -", Link, "https://github.com/owner-/repo", None),
        ("GitHub owner with _", Link, "https://github.com/ow_ner/repo", None),
        ("GitHub repo 101", Link, "https://github.com/o/" + ("r" * 101), None),
        ("GitHub repo ..git", Link, "https://github.com/o/..git", None),
        ("GitHub reserved, upper case", Link, "https://github.com/Settings/repo", None),
        ("GitHub two trailing /", Link, "https://github.com/owner/repo//", None),
        ("GitHub query", Link, "https://github.com/owner/repo?tab=x", None),
        ("gist host", Link, "https://gist.github.com/owner/abc", None),
        ("raw host", Link, "https://raw.githubusercontent.com/owner/repo", None),
        ("git scheme", Link, "git://github.com/owner/repo", None),
        (
          "GitLab 20 segments",
          Link,
          "https://gitlab.com/" + Vector.fill(20)("g").mkString("/"),
          Some("https://gitlab.com/" + Vector.fill(20)("g").mkString("/"))
        ),
        (
          "GitLab 21 segments",
          Link,
          "https://gitlab.com/" + Vector.fill(21)("g").mkString("/"),
          None
        ),
        ("GitLab one segment", Link, "https://gitlab.com/group", None),
        ("GitLab .atom", Link, "https://gitlab.com/group/project.ATOM", None),
        ("GitLab segment starts with .", Link, "https://gitlab.com/group/.hidden", None),
        ("GitLab reserved -", Link, "https://gitlab.com/-/project", None),
        ("GitLab www", Link, "https://www.gitlab.com/g/p", Some("https://gitlab.com/g/p")),
        (
          "Bitbucket keeps case",
          Link,
          "https://www.bitbucket.org/Work/Repo",
          Some("https://bitbucket.org/Work/Repo")
        ),
        ("Bitbucket workspace 63", Link, "https://bitbucket.org/" + ("w" * 63) + "/r", None),
        ("Bitbucket .GIT", Link, "https://bitbucket.org/w/repo.GIT", None),
        ("Bitbucket downloads", Link, "https://bitbucket.org/w/r/downloads", None),
        (
          "Zenodo 12 digits",
          Link,
          "https://www.zenodo.org/records/123456789012",
          Some("https://zenodo.org/records/123456789012")
        ),
        ("Zenodo 13 digits", Link, "https://zenodo.org/records/1234567890123", None),
        (
          "Zenodo trailing /",
          Link,
          "http://zenodo.org/record/9000001/",
          Some("https://zenodo.org/records/9000001")
        ),
        ("Zenodo communities", Link, "https://zenodo.org/communities/x", None),
        (
          "Zenodo DOI path, upper case",
          Link,
          "https://zenodo.org/doi/10.5281/ZENODO.9000001",
          None
        ),
        ("dx.doi.org Zenodo DOI", Link, "https://dx.doi.org/10.5281/zenodo.9000001", None),
        ("doi: Zenodo DOI", Dedicated, "doi:10.5281/zenodo.9000001", None),
        ("non-ASCII host letter", Link, "https://bitbuc" + 0x212a.toChar + "et.org/w/r", None),
        ("bare host", Link, "https://github.com", None),
        ("host only and /", Link, "https://github.com/", None)
      )
    )
  }

  test("2.3 (D6, OQ-EI-3): GitLab's documented reserved lists, entry for entry") {
    import SourceIdentifierNormalizationV2Draft._
    assertResult(
      Vector(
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
    )(GitLabReserved)
    assertResult(39)(GitLabReserved.size)
    assertResult(
      Vector(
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
    )(GitLabReservedProjectNames)
    assertResult(21)(GitLabReservedProjectNames.size)
    // the GitHub and Bitbucket lists are unchanged by D6 (host-undocumented; refusal = abstention)
    assertResult(28)(GitHubReserved.size)
    assertResult(Vector("account", "dashboard", "product", "repo", "site"))(BitbucketReserved)
  }

  test("2.3 (D6): every reserved GitLab first segment is refused, in any ASCII case") {
    import SourceIdentifierNormalizationV2Draft.GitLabReserved
    GitLabReserved.foreach { name =>
      Vector(name, name.toUpperCase(java.util.Locale.ROOT)).foreach { first =>
        withClue(first + ": ") {
          assertResult(None)(n(RepositoryUrl, Link, "https://gitlab.com/" + first + "/project"))
        }
      }
      // the same text as a later, non-final segment is not a first segment
      if (name != "-" && name != ".well-known")
        assertResult(Some("https://gitlab.com/group/" + name + "/project"))(
          n(RepositoryUrl, Link, "https://gitlab.com/group/" + name + "/project")
        )
    }
  }

  test("2.3 (D6): every reserved GitLab project name is refused as the trailing segments") {
    import SourceIdentifierNormalizationV2Draft.GitLabReservedProjectNames
    GitLabReservedProjectNames.foreach { name =>
      withClue(name + ": ") {
        assertResult(None)(n(RepositoryUrl, Link, "https://gitlab.com/group/" + name))
        // ASCII case-insensitive (EI-PC-13), and compared after the one .git removal of step 4
        assertResult(None)(
          n(
            RepositoryUrl,
            Link,
            "https://gitlab.com/group/" + name.toUpperCase(java.util.Locale.ROOT)
          )
        )
        assertResult(None)(n(RepositoryUrl, Link, "https://gitlab.com/group/" + name + ".git"))
        // not the last segment: only the trailing segments are compared
        if (name != "-")
          assertResult(Some("https://gitlab.com/group/" + name + "/project"))(
            n(RepositoryUrl, Link, "https://gitlab.com/group/" + name + "/project")
          )
      }
    }
    // a multi-segment name needs all its segments: partial trailing matches are accepted
    assertResult(Some("https://gitlab.com/group/lfs/objects"))(
      n(RepositoryUrl, Link, "https://gitlab.com/group/lfs/objects")
    )
    assertResult(Some("https://gitlab.com/group/folders"))(
      n(RepositoryUrl, Link, "https://gitlab.com/group/folders")
    )
    assertResult(Some("https://gitlab.com/group/rawdata"))(
      n(RepositoryUrl, Link, "https://gitlab.com/group/rawdata")
    )
    // the GitHub and Bitbucket grammars do not read GitLab's project-name list
    assertResult(Some("https://github.com/owner/raw"))(
      n(RepositoryUrl, Link, "https://github.com/owner/raw")
    )
    assertResult(Some("https://bitbucket.org/workspace/blob"))(
      n(RepositoryUrl, Link, "https://bitbucket.org/workspace/blob")
    )
  }

  // ---- 11.5 K1 fixed-point test --------------------------------------------------------------------

  test("11.5: K1 fixed-point vectors FP1 to FP7, in the dedicated context") {
    import ExactIdentifierRulesV2Draft.keyProblem
    assertResult(None)(keyProblem(Arxiv, "math/0309136")) // FP1
    assertResult(None)(keyProblem(SemanticScholarPaper, hex)) // FP2
    assertResult(None)(keyProblem(SemanticScholarCorpus, "9000001")) // FP3
    assertResult(None)(keyProblem(RepositoryUrl, "https://gitlab.com/Group/Sub/Project")) // FP4
    assert(keyProblem(Arxiv, "2101.00001v2").isDefined) // FP5
    assertResult(A)(n(Arxiv, Dedicated, "2101.00001v2"))
    assert(keyProblem(Doi, "10.48550/arxiv.2101.00001").isDefined) // FP6
    assert(keyProblem(Doi, "10.5281/zenodo.9000001").isDefined) // FP7
    // FP6 and FP7 are v1 fixed points: v1's K1 is unchanged and passes them
    assertResult(None)(
      ExactIdentifierRules.keyProblem(IdentifierNamespace.Doi, "10.48550/arxiv.2101.00001")
    )
    assertResult(None)(
      ExactIdentifierRules.keyProblem(IdentifierNamespace.Doi, "10.5281/zenodo.9000001")
    )
  }

  test("1 (F1): K1 never uses a link context, which would refuse the bare keys") {
    assertResult(None)(n(Arxiv, Link, "math/0309136"))
    assertResult(None)(n(SemanticScholarPaper, Link, hex))
    assertResult(None)(n(SemanticScholarCorpus, Link, "9000001"))
    assertResult(Some("https://gitlab.com/Group/Sub/Project"))(
      n(RepositoryUrl, Link, "https://gitlab.com/Group/Sub/Project")
    )
  }

  test("1: K1 of the v1 namespaces is v1's; a doi key with a routed prefix fails in -v2 records") {
    import ExactIdentifierRulesV2Draft.keyProblem
    assertResult(None)(keyProblem(Doi, "10.9999/syn.0001"))
    assert(keyProblem(Doi, "10.9999/SYN.0001").isDefined)
    assert(keyProblem(Doi, "10.5281/zenodo.abc").isDefined)
    assertResult(None)(keyProblem(OpenAlexWork, "W9000001"))
    assert(keyProblem(OpenAlexWork, "https://openalex.org/W9000001").isDefined)
    assertResult(None)(keyProblem(Orcid, "0000-0002-1825-0097"))
    assertResult(None)(keyProblem(OpenAlexAuthor, "A9000001"))
    assert(keyProblem(RepositoryUrl, "https://github.com/Owner/Repo").isDefined)
    assert(keyProblem(SemanticScholarPaper, hex.toUpperCase(java.util.Locale.ROOT)).isDefined)
    assertResult(None)(keyProblem(null, "x"))
    assertResult(None)(keyProblem(Arxiv, null))
  }

  // ---- section 1: character refusal and unchanged v1 normalization ---------------------------------

  test("1: the character refusal binds the four new namespaces only") {
    Vector(" ", "\t", "\\", "%", "\"", "<", ">", 0x7f.toChar.toString, 0xe9.toChar.toString)
      .foreach { bad =>
        withClue("[" + bad + "]: ") {
          assertResult(None)(n(Arxiv, Dedicated, "2101.00001" + bad))
          assertResult(None)(n(SemanticScholarCorpus, Dedicated, "9000001" + bad))
          assertResult(None)(n(RepositoryUrl, Link, "https://github.com/owner/repo" + bad))
          assertResult(None)(n(SemanticScholarPaper, Dedicated, hex + bad))
        }
      }
    // doi keeps source-identifier-normalization-v1: trimmed, folded, never refused for a space
    val doiRaw = "https://doi.org/10.9999/SYN.0003 "
    assertResult(Some("10.9999/syn.0003"))(n(Doi, Link, doiRaw))
    assertResult(SourceIdentifierNormalization.normalize(IdentifierNamespace.Doi, doiRaw))(
      n(Doi, Dedicated, doiRaw)
    )
    assertResult(Some("W9000001"))(n(OpenAlexWork, Link, "https://openalex.org/W9000001"))
  }

  test("namespaces: eight indexable, wire names and NOT_NORMALIZED_<NS> counters") {
    assertResult(
      Vector(
        "doi",
        "openalex-work",
        "orcid",
        "openalex-author",
        "arxiv",
        "semantic-scholar-paper",
        "semantic-scholar-corpus",
        "repository-url"
      )
    )(IdentifierNamespaceV2Draft.values.map(_.wire))
    assertResult(Vector(Arxiv, SemanticScholarPaper, SemanticScholarCorpus, RepositoryUrl))(
      IdentifierNamespaceV2Draft.added
    )
    assertResult(ExactIdentifierRules.indexable)(IdentifierNamespaceV2Draft.values.flatMap(_.v1))
    IdentifierNamespaceV2Draft.values.flatMap(x => x.v1.map(v => (x, v))).foreach { case (x, v) =>
      assertResult(v.wire)(x.wire)
    }
    assertResult(
      Vector(
        "NOT_NORMALIZED_DOI",
        "NOT_NORMALIZED_OPENALEX_WORK",
        "NOT_NORMALIZED_ORCID",
        "NOT_NORMALIZED_OPENALEX_AUTHOR",
        "NOT_NORMALIZED_ARXIV",
        "NOT_NORMALIZED_SEMANTIC_SCHOLAR_PAPER",
        "NOT_NORMALIZED_SEMANTIC_SCHOLAR_CORPUS",
        "NOT_NORMALIZED_REPOSITORY_URL"
      )
    )(IdentifierNamespaceV2Draft.values.map(_.notNormalizedCounter))
  }

  test("the DRAFT is wired into nothing: v1 namespaces, normalizer and K1 are unchanged") {
    assertResult("source-identifier-normalization-v1")(SourceIdentifierNormalization.Version)
    assertResult("source-identifier-normalization-v2")(SourceIdentifierNormalizationV2Draft.Version)
    IdentifierNamespaceV2Draft.added.foreach { x =>
      assertResult(None)(IdentifierNamespace.fromWire(x.wire))
    }
    assertResult(
      Vector(
        IdentifierNamespace.Doi,
        IdentifierNamespace.OpenAlexWork,
        IdentifierNamespace.Orcid,
        IdentifierNamespace.OpenAlexAuthor
      )
    )(ExactIdentifierRules.indexable)
    // v1 still observes the routed DOIs as doi, and still refuses a link-only arXiv URL as doi
    assert(ExactIdentifierRules.isEligible(IdentifierNamespace.Doi, "10.48550/arXiv.2101.00001"))
    assert(ExactIdentifierRules.isEligible(IdentifierNamespace.Doi, "10.5281/zenodo.9000001"))
    assert(
      !ExactIdentifierRules.isEligible(IdentifierNamespace.Doi, "https://arxiv.org/abs/2101.00001")
    )
  }
}
