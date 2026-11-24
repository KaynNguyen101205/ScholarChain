package scholarchain.storage.common

import java.nio.file.Files

import scala.jdk.CollectionConverters.*
import scala.util.matching.Regex

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.fixture.TestSupport

/** Source-text checks of the cloud-disabled default and of the storage package boundary, run on the
  * `.scala` files under `src/main/scala`. A separate check reports any other file and every
  * symbolic link under `src/main` (another language, another source root, or a link), allowing only
  * `src/main/scala/.gitkeep`.
  *
  * Scope of the claim: the detectors guard against ordinary and accidental source-level
  * dependencies and against the forms enumerated below. They are not a proof against adversarially
  * constructed source, and the known evasion classes are listed under Limits.
  *
  * Enumerated forms (each is reported):
  *   - Cloud: a main source, in any of the scanned packages including `embedding`, that contains
  *     one of the listed AWS SDK, endpoint, ARN, URL or credential-variable tokens, or an AWS
  *     Region name.
  *   - D1 packages: on a copy with comments and literals blanked, the word `package` not followed
  *     by an identifier character starts a clause, whose text runs from the next non-blank
  *     character to the end of that line, with backticks around a simple identifier removed (a
  *     backticked segment containing a dot or a space keeps its backticks and is an unknown
  *     package). A file is reported unless it has exactly one clause, the clause is exactly one of
  *     `scholarchain.storage.{common,s3,dynamodb,neptune,vectors,replay,embedding}`, and the file
  *     sits in that package's directory. A `package object` is reported as an unknown package.
  *   - D2 Phase 7A to embedding: in a file that is not an embedding file (one D1 clause
  *     `scholarchain.storage.embedding` and the matching directory), the detector reports
  *     - the words `storage.embedding` (in an import, export, qualified or `_root_` name);
  *     - an importer that opens `scholarchain` or `scholarchain.storage` by a wildcard, `given`,
  *       selector braces or a Scala 3 rename;
  *     - an importer that is `scholarchain` or `scholarchain.storage` itself;
  *     - an importer whose first path segment is `storage` or `embedding`;
  *     - an importer whose selector braces name `scholarchain`, `storage` or `embedding` as the
  *       original name of a selector, renamed or not, under any qualifier including `_root_`;
  *     - an importer without braces whose last path segment, before an optional `as` rename and
  *       after a trailing `.*`, `._` or `.given` is removed, is `scholarchain`, `storage` or
  *       `embedding`.
  *     - The importer rules apply to `import` and `export` clauses, after backticks and a leading
  *       `_root_.` are removed. Each D2 rule runs on the raw text, comments included, and on a copy
  *       with comments blanked (line breaks kept). Reports are de-duplicated by file, rule and
  *       line, keeping the text from the blanked copy.
  *     - Exempt: one import of at most the six reviewed symbols in
  *       `vectors/P8CrosswalkAdapter.scala` (INT-01 record 004 section 4.2, step S7). The N4
  *       fixtures check that the enumerated variants of that import, and the same import in another
  *       file, are reported, and a tree without the adapter also passes.
  *     - References from `embedding` to the Phase 7A packages are not restricted here, because D13
  *       and D-6 are open.
  *   - D3 provider: `extends`, `with` or `new` followed by an optionally qualified
  *     `EmbeddingProvider`, `extends ..., EmbeddingProvider` within one line, and
  *     `EmbeddingProvider with`, matched on the raw text and on a copy with comments and literals
  *     blanked and backticks removed. On that copy, the word `EmbeddingProvider` inside a template
  *     header from `extends` to its end (a `{`, `}` or `;`, a `:` ending the line, or a line break
  *     that does not continue the parent list) is also reported.
  *
  * Each rule is a pure detector over `(relativePath, text)` pairs, with `/` as the path separator.
  * The same detectors run on the real main sources and on inert string fixtures defined below,
  * which are not compiled.
  *
  * Limits:
  *   - These are source-text checks only. They are not proof of runtime network behaviour.
  *   - Known evasion classes, none of which is detected:
  *     - aliases, in the same file or elsewhere: a type or value alias (for example
  *       `type P = EmbeddingProvider` and then `extends P`), an import alias created in another
  *       file or in a form not enumerated above, and any import alias in an embedding file (D2 does
  *       not run on embedding files);
  *     - qualifiers in D3 that contain non-ASCII characters or `$`;
  *     - transitive reach through the adapter's public signatures or through an export the adapter
  *       makes (the adapter ceiling bounds only the embedding names written in it);
  *     - names built at run time: reflection, string concatenation, configuration values;
  *     - lexer approximations of the blanker, which handles nested block comments, single-line and
  *       triple-quoted strings, and character literals of the shape `'x'` or `'\escape'`. Known
  *       misreads are a backticked identifier that contains a quote, and `$"` or nested quotes in
  *       interpolated strings. Text it misreads is still covered by the raw D2 and D3 scans, but
  *       not by the forms that only the blanked copy reveals, and D1 reads the blanked copy alone;
  *     - the Scala 3.6+ given syntax (for example `given EmbeddingProvider:` with an indented
  *       body), which no D3 pattern matches; storage is on Scala 3.3.9;
  *     - other constructions outside the enumerated forms, including the line-based ends of import
  *       clauses and template headers.
  *   - Other build inputs are not scanned: generated sources, and sources that other sbt settings
  *     add.
  *   - Symbolic links under `src/main` are reported, not followed: no walk descends into a linked
  *     directory.
  *   - Comments are scanned on purpose, as in the original check, and the raw D2 and D3 scans also
  *     cover string literals, so prose in a comment or a string that matches a rule (for example
  *     "with EmbeddingProvider" or an import example in Scaladoc) is a false positive.
  */
class CloudDisabledSpec extends AnyFunSuite {

  private lazy val mainRoot = TestSupport.moduleDir.resolve("src/main/scala")

  private lazy val sources: Vector[(String, String)] =
    Files
      .walk(mainRoot)
      .iterator()
      .asScala
      .filter(p => Files.isRegularFile(p) && p.toString.endsWith(".scala"))
      .map(p =>
        mainRoot.relativize(p).toString.replace(java.io.File.separatorChar, '/') ->
          TestSupport.readText(p)
      )
      .toVector
      .sortBy(_._1)

  private lazy val srcMain = TestSupport.moduleDir.resolve("src/main")

  private def relativeToSrcMain(p: java.nio.file.Path): String =
    srcMain.relativize(p).toString.replace(java.io.File.separatorChar, '/')

  /** Every regular file and every symbolic link under `src/main` (the walk does not follow links),
    * as a path relative to it with `/` as the separator.
    */
  private lazy val srcMainFiles: Vector[String] =
    Files
      .walk(srcMain)
      .iterator()
      .asScala
      .filter(p => Files.isRegularFile(p) || Files.isSymbolicLink(p))
      .map(relativeToSrcMain)
      .toVector
      .sorted

  /** The symbolic links under `src/main`, as paths relative to it. */
  private lazy val srcMainLinks: Set[String] =
    Files
      .walk(srcMain)
      .iterator()
      .asScala
      .filter(p => Files.isSymbolicLink(p))
      .map(relativeToSrcMain)
      .toSet

  /** The paths (relative to `src/main`) that the `.scala` scan of `src/main/scala` does not read:
    * every path in `links`, and every other path except the allowed `scala/.gitkeep`.
    */
  private def unscannedFiles(relPaths: Vector[String], links: Set[String]): Vector[String] =
    relPaths.filter(p =>
      links.contains(p) ||
        !(p == "scala/.gitkeep" || (p.startsWith("scala/") && p.endsWith(".scala")))
    )

  private val forbidden = Vector(
    "software.amazon" -> "AWS SDK v2 import",
    "com.amazonaws" -> "AWS SDK v1 import",
    "amazonaws.com" -> "AWS endpoint",
    "arn:aws" -> "ARN",
    "http://" -> "URL",
    "https://" -> "URL",
    "AWS_ACCESS_KEY" -> "credential variable",
    "AWS_SECRET" -> "credential variable",
    "AWS_PROFILE" -> "credential variable"
  )

  private val region =
    "\\b(us|eu|ap|sa|ca|me|af|il|mx)-(east|west|north|south|central|northeast|southeast|northwest|southwest)-[0-9]\\b".r

  // ---- Cloud detectors (the original token and Region scans, unchanged in matching) ----

  private def cloudHits(srcs: Vector[(String, String)]): Vector[String] =
    for {
      (file, text) <- srcs
      (needle, what) <- forbidden
      if text.contains(needle)
    } yield file + ": " + what + " (" + needle + ")"

  private def regionHits(srcs: Vector[(String, String)]): Vector[String] =
    srcs.flatMap { case (file, text) => region.findAllIn(text).map(file + ": " + _) }

  // ---- Package boundary detectors ----

  private val storagePrefix = "scholarchain.storage."
  private val p7aNames = Vector("common", "s3", "dynamodb", "neptune", "vectors", "replay")
  private val knownPackages: Set[String] = (p7aNames :+ "embedding").map(storagePrefix + _).toSet
  private val embeddingPackage = storagePrefix + "embedding"
  private val embeddingDir = "scholarchain/storage/embedding/"

  private val adapterPath = "scholarchain/storage/vectors/P8CrosswalkAdapter.scala"
  private val adapterSymbols = Set(
    "EmbeddingWorkUnit",
    "GenerationManifest",
    "LogicalIndex",
    "LookupOutcome",
    "MetadataRecord",
    "VerifiedMembership"
  )

  /** The keyword `package` as a whole word: not preceded or followed by an identifier character. */
  private val packageKeyword: Regex = "(?<![A-Za-z0-9_$])package(?![A-Za-z0-9_$])".r

  /** D1 clauses, read on a copy with comments and literals blanked: each `package` keyword, with
    * the text from the next non-blank character to the end of that line, with backticks around a
    * simple identifier removed.
    */
  private def packageClauses(text: String): Vector[String] = {
    val code = blankComments(text, blankLiterals = true)
    packageKeyword
      .findAllMatchIn(code)
      .map { m =>
        val from = code.indexWhere(c => !c.isWhitespace, m.end)
        if (from < 0) ""
        else {
          val eol = code.indexOf('\n', from)
          code
            .substring(from, if (eol < 0) code.length else eol)
            .replaceAll("`([A-Za-z_][A-Za-z0-9_$]*)`", "$1")
            .trim
        }
      }
      .toVector
  }

  private def directoryOf(path: String): String = path.substring(0, path.lastIndexOf('/') + 1)

  private def lineOf(text: String, index: Int): Int = text.substring(0, index).count(_ == '\n') + 1

  private def oneLine(s: String): String = s.split("\\s+").filter(_.nonEmpty).mkString(" ")

  /** A character literal of the shape `'x'` or `'\escape'`. An apostrophe that does not start one
    * (a Scala 3 quote such as `'{` or `'[`, or a symbol-like `'name`) is left as it is.
    */
  private val charLiteral: Regex =
    "'(?:[^'\\\\\\n\\r]|\\\\(?:u+[0-9A-Fa-f]{4}|[0-7]{1,3}|[btnfr\"'\\\\]))'".r

  /** A copy of `text` of the same length in which `//` line comments and `/* */` block comments
    * (nested) are replaced by spaces, line breaks kept. Single-line strings, triple-quoted strings
    * and character literals (see `charLiteral`) are skipped, so that `//` or a quote inside them is
    * not taken as code. With `blankLiterals` the contents of those literals are blanked as well,
    * their delimiters kept.
    */
  private def blankComments(text: String, blankLiterals: Boolean): String = {
    val out = text.toCharArray
    val n = text.length
    def blank(from: Int, to: Int): Unit = {
      var k = from
      while (k < to) {
        if (out(k) != '\n') out(k) = ' '
        k += 1
      }
    }
    def literal(from: Int, to: Int): Unit = if (blankLiterals) blank(from, to)
    var i = 0
    while (i < n) {
      if (text.startsWith("//", i)) {
        val j = text.indexOf('\n', i)
        val e = if (j < 0) n else j
        blank(i, e)
        i = e
      } else if (text.startsWith("/*", i)) {
        var depth = 1
        var j = i + 2
        while (j < n && depth > 0) {
          if (text.startsWith("/*", j)) { depth += 1; j += 2 }
          else if (text.startsWith("*/", j)) { depth -= 1; j += 2 }
          else j += 1
        }
        blank(i, j)
        i = j
      } else if (text.startsWith("\"\"\"", i)) {
        val j = text.indexOf("\"\"\"", i + 3)
        var e = if (j < 0) n else j + 3
        while (e < n && text.charAt(e) == '"') e += 1
        literal(i + 3, math.max(i + 3, e - 3))
        i = e
      } else if (text.charAt(i) == '"') {
        var j = i + 1
        while (j < n && text.charAt(j) != '"' && text.charAt(j) != '\n')
          j += (if (text.charAt(j) == '\\') 2 else 1)
        val e = math.min(j, n)
        literal(i + 1, e)
        i = math.min(e + 1, n)
      } else if (text.charAt(i) == '\'') {
        charLiteral.findPrefixMatchOf(text.subSequence(i, n)) match {
          case Some(m) =>
            literal(i + 1, i + m.end - 1)
            i += m.end
          case None => i += 1
        }
      } else i += 1
    }
    new String(out)
  }

  /** D1: reports a file unless it has one package clause, an exactly known name, and a matching
    * directory.
    */
  private def packageViolations(srcs: Vector[(String, String)]): Vector[String] =
    srcs.flatMap { case (file, text) =>
      packageClauses(text) match {
        case Vector()  => Vector(file + ": [D1] missing package clause")
        case Vector(p) =>
          val unknown =
            if (knownPackages.contains(p)) Vector.empty
            else Vector(file + ": [D1] unknown package " + p)
          val expectedDir = p.replace('.', '/') + "/"
          val misplaced =
            if (directoryOf(file) == expectedDir) Vector.empty
            else
              Vector(
                file + ": [D1] package " + p + " does not match directory " + directoryOf(file)
              )
          unknown ++ misplaced
        case many =>
          Vector(
            file + ": [D1] " + many.size + " package clauses (chained or nested): " +
              many.mkString(", ")
          )
      }
    }

  /** Treated as an embedding file when its one D1 clause and its directory both name `embedding`.
    */
  private def isEmbeddingFile(file: String, text: String): Boolean =
    packageClauses(text) == Vector(embeddingPackage) && directoryOf(file) == embeddingDir

  /** One import or export clause: keyword, character span, and its top-level importers. */
  private final case class Clause(keyword: String, start: Int, end: Int, importers: Vector[String])

  private val clauseKeyword: Regex = "\\b(import|export)\\b".r

  /** The end of a clause: a `;`, a `}` closing an enclosing block, or a line break at brace depth
    * zero that does not follow `,` or `.`, is not followed by a leading `.`, and comes after some
    * clause text.
    */
  private def clauseEnd(text: String, from: Int): Int = {
    var i = from
    var depth = 0
    var last = ','
    var done = false
    while (!done && i < text.length) {
      val c = text.charAt(i)
      if (c == '{') depth += 1
      else if (c == '}') { if (depth == 0) done = true else depth -= 1 }
      else if (depth == 0 && c == ';') done = true
      else if (depth == 0 && c == '\n' && last != ',' && last != '.') {
        val next = text.indexWhere(ch => !ch.isWhitespace, i)
        done = next < 0 || text.charAt(next) != '.'
      }
      if (!done) {
        if (!c.isWhitespace) last = c
        i += 1
      }
    }
    i
  }

  private def importersOf(body: String): Vector[String] = {
    val parts = Vector.newBuilder[String]
    val current = new StringBuilder
    var depth = 0
    body.foreach { c =>
      if (c == ',' && depth == 0) {
        parts += current.result().trim
        current.clear()
      } else {
        if (c == '{') depth += 1 else if (c == '}') depth -= 1
        current += c
      }
    }
    parts += current.result().trim
    parts.result().filter(_.nonEmpty)
  }

  private def clausesOf(text: String): Vector[Clause] =
    clauseKeyword
      .findAllMatchIn(text)
      .map { m =>
        val end = clauseEnd(text, m.end)
        Clause(m.group(1), m.start, end, importersOf(text.substring(m.end, end)))
      }
      .toVector

  /** `storage.embedding` as words, with optional whitespace and backticks around the dot. */
  private val embeddingRef: Regex = "\\bstorage`?\\s*\\.\\s*`?embedding\\b".r

  /** An importer that opens `scholarchain` or `scholarchain.storage` by wildcard, `given`, selector
    * braces or a Scala 3 rename.
    */
  private val parentScope: Regex =
    ("^(?:_root_\\s*\\.\\s*)?`?scholarchain`?(?:\\s*\\.\\s*`?storage`?)?" +
      "(?:\\s*\\.\\s*(?:\\*|_(?![A-Za-z0-9_$])|given\\b|\\{)|\\s+as\\b)").r

  private val rootPrefix: Regex = "^_root_\\s*\\.\\s*".r

  /** The importer without backticks and without a leading `_root_.`. */
  private def importerPath(imp: String): String =
    rootPrefix.replaceFirstIn(imp.replace("`", "").trim, "")

  private val parentPackages = Set("scholarchain", "scholarchain.storage")
  private val relativeHeads = Set("storage", "embedding")
  private val boundaryNames = Set("scholarchain", "storage", "embedding")

  /** The identifier at the start of `s`, after leading whitespace. */
  private def identHead(s: String): String =
    s.trim.takeWhile(c => c.isLetterOrDigit || c == '_' || c == '$')

  /** The original names of the selectors inside the importer's braces. */
  private def selectorOriginals(path: String): Vector[String] = {
    val open = path.indexOf('{')
    val close = path.lastIndexOf('}')
    if (open < 0) Vector.empty
    else
      path
        .substring(open + 1, if (close > open) close else path.length)
        .split(",")
        .toVector
        .map(identHead)
  }

  private val renameSuffix: Regex = "\\s+as\\s+[A-Za-z0-9_$]+\\s*$".r

  private val selectorSuffix: Regex = "\\s*\\.\\s*(?:\\*|_|given)\\s*$".r

  /** The last path segment of an importer without braces, before an optional `as` rename and after
    * a trailing `.*`, `._` or `.given` is removed.
    */
  private def lastSegment(path: String): String = {
    val p = selectorSuffix.replaceFirstIn(renameSuffix.replaceFirstIn(path.trim, ""), "")
    identHead(p.substring(p.lastIndexOf('.') + 1))
  }

  /** Which enumerated D2 importer rule matches, if one does. */
  private def importerProblem(imp: String): Option[String] = {
    val path = importerPath(imp)
    val head = identHead(path)
    if (parentScope.findFirstIn(path).isDefined) Some("opens the parent scope")
    else if (parentPackages.contains(path.filterNot(_.isWhitespace)))
      Some("names the parent package itself")
    else if (relativeHeads.contains(head)) Some("continues a relative path from " + head)
    else if (path.contains('{'))
      selectorOriginals(path)
        .find(boundaryNames.contains)
        .map("selects " + _ + " in selector braces")
    else Some(lastSegment(path)).filter(boundaryNames.contains).map("takes a path ending in " + _)
  }

  private val authorizedImport: Regex =
    "scholarchain\\.storage\\.embedding\\.(?:\\{([^{}]*)\\}|([A-Za-z][A-Za-z0-9]*))".r

  /** The reviewed adapter import: one importer of plain identifiers from the six symbols. */
  private def isAuthorizedAdapterImport(c: Clause): Boolean =
    c.keyword == "import" && (c.importers match {
      case Vector(imp) =>
        imp.filterNot(_.isWhitespace) match {
          case authorizedImport(braced, single) =>
            val selectors =
              if (braced != null) braced.split(",", -1).toVector else Vector(single)
            selectors.nonEmpty && selectors.forall(adapterSymbols.contains)
          case _ => false
        }
      case _ => false
    })

  /** One D2 report: the rule, its line, and the matched text. */
  private final case class Hit(rule: String, line: Int, text: String)

  private def embeddingHits(text: String): Vector[Hit] = {
    val refs = embeddingRef
      .findAllMatchIn(text)
      .map(m =>
        Hit("reference to the embedding package", lineOf(text, m.start), oneLine(m.matched))
      )
      .toVector
    val imports = for {
      c <- clausesOf(text)
      imp <- c.importers
      why <- importerProblem(imp)
    } yield Hit(c.keyword + " " + why, lineOf(text, c.start), oneLine(imp))
    refs ++ imports
  }

  /** D2: reports the enumerated forms in files outside `embedding`. The authorized adapter import
    * is blanked out (line breaks kept) before the scan. The scan runs on a comment-blanked copy of
    * the same length and on the raw text, so line numbers agree, and the union is de-duplicated by
    * rule and line, keeping the blanked copy's text.
    */
  private def p7aEmbeddingViolations(srcs: Vector[(String, String)]): Vector[String] =
    srcs.flatMap { case (file, text) =>
      if (isEmbeddingFile(file, text)) Vector.empty
      else {
        val scanned =
          if (file != adapterPath) text
          else
            clausesOf(text).find(isAuthorizedAdapterImport) match {
              case Some(c) =>
                text.substring(0, c.start) +
                  text.substring(c.start, c.end).map(ch => if (ch == '\n') ch else ' ') +
                  text.substring(c.end)
              case None => text
            }
        val uncommented = blankComments(scanned, blankLiterals = false)
        (embeddingHits(uncommented) ++ embeddingHits(scanned))
          .distinctBy(h => (h.rule, h.line))
          .sortBy(_.line)
          .map(h => file + ": [D2] " + h.rule + " at line " + h.line + ": " + h.text)
      }
    }

  private val qualifiedProvider = "(?:[A-Za-z_][A-Za-z0-9_]*\\s*\\.\\s*)*EmbeddingProvider\\b"

  private val providerUse: Vector[Regex] = Vector(
    ("\\b(?:extends|with|new)\\s+" + qualifiedProvider).r,
    ("\\bextends\\b[^{}=;\\n]*,\\s*" + qualifiedProvider).r,
    "\\bEmbeddingProvider\\s+with\\b".r
  )

  private val extendsKeyword: Regex = "\\bextends\\b".r
  private val providerWord: Regex = "\\bEmbeddingProvider\\b".r
  private val endsWithWith: Regex = "(?s).*\\bwith".r
  private val continuationStart: Regex = "^(?:with\\b|,|\\.)".r

  /** The end of the template header that starts at `from` (just after `extends`): a `{`, `}` or `;`
    * outside brackets, a `:` ending its line, or a line break outside brackets after which the
    * parent list does not continue. It continues when the header so far is empty or ends with `,`
    * or `with`, or when the next non-blank text starts with `with`, `,` or `.`.
    */
  private def headerEnd(text: String, from: Int): Int = {
    var i = from
    var depth = 0
    var end = -1
    while (end < 0 && i < text.length) {
      val c = text.charAt(i)
      if (c == '(' || c == '[') depth += 1
      else if (c == ')' || c == ']') depth = math.max(0, depth - 1)
      else if (depth == 0 && (c == '{' || c == '}' || c == ';')) end = i
      else if (depth == 0 && c == ':') {
        val eol = text.indexOf('\n', i)
        if (text.substring(i + 1, if (eol < 0) text.length else eol).trim.isEmpty) end = i
      } else if (depth == 0 && c == '\n') {
        val sofar = text.substring(from, i).trim
        val next = text.indexWhere(ch => !ch.isWhitespace, i)
        val continues =
          sofar.isEmpty || sofar.endsWith(",") || endsWithWith.matches(sofar) ||
            (next >= 0 && continuationStart.findPrefixOf(text.substring(next)).isDefined)
        if (!continues) end = i
      }
      i += 1
    }
    if (end < 0) text.length else end
  }

  private def headerHits(code: String): Vector[(Int, String)] =
    extendsKeyword
      .findAllMatchIn(code)
      .flatMap { m =>
        val end = headerEnd(code, m.end)
        providerWord
          .findFirstMatchIn(code.substring(m.end, end))
          .map(p => m.start -> code.substring(m.start, m.end + p.end))
      }
      .toVector

  /** D3: reports the enumerated forms of implementing or instantiating `EmbeddingProvider`. */
  private def providerViolations(srcs: Vector[(String, String)]): Vector[String] =
    srcs.flatMap { case (file, text) =>
      val code = blankComments(text, blankLiterals = true).replace('`', ' ')
      (Vector(text, code)
        .flatMap(t => providerUse.flatMap(_.findAllMatchIn(t)))
        .map(m => m.start -> m.matched) ++ headerHits(code))
        .distinctBy(_._1)
        .sortBy(_._1)
        .map { case (at, matched) =>
          file + ": [D3] implements or instantiates EmbeddingProvider at line " +
            lineOf(text, at) + ": " + oneLine(matched)
        }
    }

  private def boundaryViolations(srcs: Vector[(String, String)]): Vector[String] =
    packageViolations(srcs) ++ p7aEmbeddingViolations(srcs) ++ providerViolations(srcs)

  private def allViolations(srcs: Vector[(String, String)]): Vector[String] =
    cloudHits(srcs) ++ regionHits(srcs) ++ boundaryViolations(srcs)

  // ---- Inert fixtures: string data only, never compiled and never called ----

  private def fx(path: String, text: String): (String, String) =
    ("scholarchain/storage/" + path) -> text.stripMargin

  private val authorizedImportText =
    """import scholarchain.storage.embedding.{
      |  EmbeddingWorkUnit,
      |  GenerationManifest,
      |  LogicalIndex,
      |  LookupOutcome,
      |  MetadataRecord,
      |  VerifiedMembership
      |}"""

  private def adapterFixture(body: String): (String, String) =
    fx(
      "vectors/P8CrosswalkAdapter.scala",
      "package scholarchain.storage.vectors\n\n" + body.stripMargin + "\n"
    )

  private val n1 = fx(
    "s3/InjectedReader.scala",
    """package scholarchain.storage.s3
      |
      |import scholarchain.storage.embedding.LocalGenerationStore
      |
      |object InjectedReader
      |"""
  )

  private val n2 = Vector(
    fx(
      "neptune/QualifiedReader.scala",
      """package scholarchain.storage.neptune
        |
        |object QualifiedReader {
        |  val query = scholarchain.storage.embedding.LocalVectorQuery
        |}
        |"""
    ),
    fx(
      "neptune/RootReader.scala",
      """package scholarchain.storage.neptune
        |
        |object RootReader {
        |  type T = _root_.scholarchain.storage.embedding.X
        |}
        |"""
    )
  )

  private val n3 = Vector(
    fx(
      "replay/Wildcard.scala",
      """package scholarchain.storage.replay
        |
        |import scholarchain.storage.*
        |
        |object Wildcard
        |"""
    ),
    fx(
      "replay/SelectorRename.scala",
      """package scholarchain.storage.replay
        |
        |import scholarchain.storage.{embedding => e}
        |
        |object SelectorRename
        |"""
    ),
    fx(
      "replay/ParentRename.scala",
      """package scholarchain.storage.replay
        |
        |import scholarchain.{storage => s}
        |
        |object ParentRename
        |"""
    ),
    fx(
      "replay/Scala3Rename.scala",
      """package scholarchain.storage.replay
        |
        |import scholarchain.storage as s
        |
        |object Scala3Rename
        |"""
    ),
    fx(
      "replay/Scala2Wildcard.scala",
      """package scholarchain.storage.replay
        |
        |import scholarchain.storage._
        |
        |object Scala2Wildcard
        |"""
    ),
    fx(
      "replay/Exported.scala",
      """package scholarchain.storage.replay
        |
        |object Exported {
        |  export scholarchain.storage.*
        |}
        |"""
    ),
    fx(
      "replay/SecondImporter.scala",
      """package scholarchain.storage.replay
        |
        |import scholarchain.domain.RunId, scholarchain.storage.{replay, embedding}
        |
        |object SecondImporter
        |"""
    )
  )

  /** F1: two-step parent-scope forms. Each fixture names the D2 rule that must report it. */
  private val n3TwoStep: Vector[((String, String), Vector[String])] = Vector(
    fx(
      "s3/Leak.scala",
      """package scholarchain.storage.s3
        |import scholarchain.storage
        |import storage.{embedding => e}
        |object Leak { type S = e.LocalGenerationStore }
        |"""
    ) -> Vector(
      "import names the parent package itself at line 2",
      "import continues a relative path from storage at line 3"
    ),
    fx(
      "s3/LeakWildcard.scala",
      """package scholarchain.storage.s3
        |
        |import scholarchain.storage
        |import storage.*
        |
        |object LeakWildcard {
        |  type S = embedding.LocalGenerationStore
        |}
        |"""
    ) -> Vector(
      "import names the parent package itself at line 3",
      "import continues a relative path from storage at line 4"
    ),
    fx(
      "s3/BareRoot.scala",
      """package scholarchain.storage.s3
        |
        |import scholarchain
        |
        |object BareRoot
        |"""
    ) -> Vector("import names the parent package itself at line 3: scholarchain"),
    fx(
      "s3/BareSecondImporter.scala",
      """package scholarchain.storage.s3
        |
        |import scholarchain.domain.RunId, scholarchain.storage
        |
        |object BareSecondImporter
        |"""
    ) -> Vector("import names the parent package itself at line 3: scholarchain.storage"),
    fx(
      "s3/RootBare.scala",
      """package scholarchain.storage.s3
        |
        |import _root_.scholarchain.storage
        |
        |object RootBare
        |"""
    ) -> Vector("import names the parent package itself at line 3"),
    fx(
      "s3/BacktickBare.scala",
      """package scholarchain.storage.s3
        |
        |import `scholarchain`.`storage`
        |
        |object BacktickBare
        |"""
    ) -> Vector("import names the parent package itself at line 3"),
    fx(
      "s3/RootBacktickBare.scala",
      """package scholarchain.storage.s3
        |
        |import _root_ . `scholarchain`
        |
        |object RootBacktickBare
        |"""
    ) -> Vector("import names the parent package itself at line 3"),
    fx(
      "s3/RelativeEmbedding.scala",
      """package scholarchain.storage.s3
        |
        |import embedding.LocalGenerationStore
        |
        |object RelativeEmbedding
        |"""
    ) -> Vector("import continues a relative path from embedding at line 3"),
    fx(
      "s3/BacktickRelative.scala",
      """package scholarchain.storage.s3
        |
        |import `storage`.{embedding as e}
        |
        |object BacktickRelative
        |"""
    ) -> Vector("import continues a relative path from storage at line 3"),
    fx(
      "s3/RootBacktickRelative.scala",
      """package scholarchain.storage.s3
        |
        |import _root_.`embedding`.X
        |
        |object RootBacktickRelative
        |"""
    ) -> Vector("import continues a relative path from embedding at line 3"),
    fx(
      "s3/ExportRelative.scala",
      """package scholarchain.storage.s3
        |
        |object ExportRelative {
        |  export storage.*
        |}
        |"""
    ) -> Vector("export continues a relative path from storage at line 4")
  )

  /** Review 2 N1: selector originals and last path segments that name a boundary package. Each
    * fixture has its exact expected D2 reports, after the `[D2] ` tag.
    */
  private val n3Aliases: Vector[((String, String), Vector[String])] = Vector(
    fx(
      "s3/Leak2.scala",
      """package scholarchain.storage.s3
        |import _root_.{scholarchain => sc}
        |import sc.storage as st
        |object Leak2 { type S = st.embedding.LocalGenerationStore }
        |"""
    ) -> Vector(
      "import selects scholarchain in selector braces at line 2: _root_.{scholarchain => sc}",
      "import takes a path ending in storage at line 3: sc.storage as st"
    ),
    fx(
      "s3/Leak2As.scala",
      """package scholarchain.storage.s3
        |import _root_.{scholarchain as sc}
        |import sc.{storage => st}
        |object Leak2As { type S = st.embedding.LocalGenerationStore }
        |"""
    ) -> Vector(
      "import selects scholarchain in selector braces at line 2: _root_.{scholarchain as sc}",
      "import selects storage in selector braces at line 3: sc.{storage => st}"
    ),
    fx(
      "s3/SelectEmbedding.scala",
      """package scholarchain.storage.s3
        |
        |import x.{embedding}
        |
        |object SelectEmbedding
        |"""
    ) -> Vector("import selects embedding in selector braces at line 3: x.{embedding}"),
    fx(
      "s3/SpacedRootSelector.scala",
      """package scholarchain.storage.s3
        |
        |import _root_ . { `scholarchain` => sc }, sc.domain.RunId
        |
        |object SpacedRootSelector
        |"""
    ) -> Vector(
      "import selects scholarchain in selector braces at line 3: _root_ . { `scholarchain` => sc }"
    ),
    fx(
      "s3/CommentedSelector.scala",
      """package scholarchain.storage.s3
        |
        |import _root_.{
        |  /* alias */ scholarchain => sc
        |}
        |
        |object CommentedSelector
        |"""
    ) -> Vector(
      "import selects scholarchain in selector braces at line 3: _root_.{ scholarchain => sc }"
    ),
    fx(
      "s3/RenamedEmbedding.scala",
      """package scholarchain.storage.s3
        |
        |import sc.embedding as e
        |
        |object RenamedEmbedding
        |"""
    ) -> Vector("import takes a path ending in embedding at line 3: sc.embedding as e"),
    fx(
      "s3/BareAliasSegment.scala",
      """package scholarchain.storage.s3
        |
        |import st.`embedding`
        |
        |object BareAliasSegment
        |"""
    ) -> Vector("import takes a path ending in embedding at line 3: st.`embedding`"),
    fx(
      "s3/ExportSelector.scala",
      """package scholarchain.storage.s3
        |
        |object ExportSelector {
        |  export sc.{storage => st}
        |}
        |"""
    ) -> Vector("export selects storage in selector braces at line 4: sc.{storage => st}"),
    fx(
      "s3/WildcardEmbedding.scala",
      """package scholarchain.storage.s3
        |
        |import sc.embedding.*
        |
        |object WildcardEmbedding
        |"""
    ) -> Vector("import takes a path ending in embedding at line 3: sc.embedding.*"),
    fx(
      "s3/GivenEmbedding.scala",
      """package scholarchain.storage.s3
        |
        |import sc.embedding.given
        |
        |object GivenEmbedding
        |"""
    ) -> Vector("import takes a path ending in embedding at line 3: sc.embedding.given")
  )

  /** Review 3 A: a backticked `_root_` before an importer that opens the parent scope. Each fixture
    * has its exact expected D2 reports, after the `[D2] ` tag.
    */
  private val n3BacktickRoot: Vector[((String, String), Vector[String])] = Vector(
    fx(
      "s3/Leak4.scala",
      """package scholarchain.storage.s3
        |
        |import `_root_`.scholarchain.storage.*
        |
        |object Leak4 { type S = embedding.LocalGenerationStore }
        |"""
    ) -> Vector("import opens the parent scope at line 3: `_root_`.scholarchain.storage.*"),
    fx(
      "s3/Leak4Root.scala",
      """package scholarchain.storage.s3
        |
        |import `_root_`.scholarchain.*
        |
        |object Leak4Root
        |"""
    ) -> Vector("import opens the parent scope at line 3: `_root_`.scholarchain.*"),
    fx(
      "s3/Leak4Braces.scala",
      """package scholarchain.storage.s3
        |
        |import `_root_`.scholarchain.storage.{*}
        |
        |object Leak4Braces
        |"""
    ) -> Vector("import opens the parent scope at line 3: `_root_`.scholarchain.storage.{*}"),
    fx(
      "s3/Leak4Underscore.scala",
      """package scholarchain.storage.s3
        |
        |import `_root_`.scholarchain.storage._
        |
        |object Leak4Underscore
        |"""
    ) -> Vector("import opens the parent scope at line 3: `_root_`.scholarchain.storage._")
  )

  /** Review 2 N5: the raw and blanked copies of one violation are reported once, as blanked. */
  private val trailingComment = fx(
    "replay/TrailingComment.scala",
    """package scholarchain.storage.replay
      |
      |import scholarchain.storage.* // why
      |
      |object TrailingComment
      |"""
  )

  /** F2: comments between path tokens. Each fixture has its exact expected D2 reports. A different
    * rule that matches the raw copy (comment included) on the same line is a separate report.
    */
  private val n8: Vector[((String, String), Vector[String])] = Vector(
    fx(
      "neptune/BlockSplit.scala",
      """package scholarchain.storage.neptune
        |
        |object BlockSplit {
        |  val q = scholarchain.storage./**/embedding.LocalVectorQuery
        |}
        |"""
    ) -> Vector("reference to the embedding package at line 4: storage. embedding"),
    fx(
      "neptune/NestedSplit.scala",
      """package scholarchain.storage.neptune
        |
        |object NestedSplit {
        |  val q = scholarchain.storage./* a /* b */ c */embedding.LocalVectorQuery
        |}
        |"""
    ) -> Vector("reference to the embedding package at line 4: storage. embedding"),
    fx(
      "neptune/LineSplit.scala",
      """package scholarchain.storage.neptune
        |
        |object LineSplit {
        |  val q = scholarchain.storage. // split
        |    embedding.LocalVectorQuery
        |}
        |"""
    ) -> Vector("reference to the embedding package at line 4: storage. embedding"),
    fx(
      "replay/CommentedWildcard.scala",
      """package scholarchain.storage.replay
        |
        |import /**/ scholarchain.storage.*
        |
        |object CommentedWildcard
        |"""
    ) -> Vector(
      "import opens the parent scope at line 3: scholarchain.storage.*",
      "import takes a path ending in storage at line 3: /**/ scholarchain.storage.*"
    ),
    fx(
      "replay/LineSplitImport.scala",
      """package scholarchain.storage.replay
        |
        |import scholarchain // split
        |  .storage.*
        |
        |object LineSplitImport
        |"""
    ) -> Vector(
      "import opens the parent scope at line 3: scholarchain .storage.*",
      "import takes a path ending in storage at line 3: scholarchain // split .storage.*"
    )
  )

  private val n4 = Vector(
    adapterFixture(
      """import scholarchain.storage.embedding.{EmbeddingIngestion, LookupOutcome}
        |
        |object P8CrosswalkAdapter
        |"""
    ),
    adapterFixture(
      """import scholarchain.storage.embedding.{LookupOutcome => LO}
        |
        |object P8CrosswalkAdapter
        |"""
    ),
    adapterFixture(
      """import scholarchain.storage.embedding.{LookupOutcome as LO}
        |
        |object P8CrosswalkAdapter
        |"""
    ),
    adapterFixture(
      """import scholarchain.storage.embedding.*
        |
        |object P8CrosswalkAdapter
        |"""
    ),
    adapterFixture(
      authorizedImportText +
        """
          |
          |object P8CrosswalkAdapter {
          |  val query = scholarchain.storage.embedding.LocalVectorQuery
          |}
          |"""
    ),
    adapterFixture(
      authorizedImportText +
        """
          |import scholarchain.storage.embedding.LookupOutcome
          |
          |object P8CrosswalkAdapter
          |"""
    ),
    fx(
      "vectors/OtherAdapter.scala",
      "package scholarchain.storage.vectors\n\n" + authorizedImportText.stripMargin +
        "\n\nobject OtherAdapter\n"
    )
  )

  private val n5 = Vector(
    fx(
      "bedrock/Unknown.scala",
      """package scholarchain.storage.bedrock
        |
        |object Unknown
        |"""
    ),
    fx(
      "embedding/aws/Sub.scala",
      """package scholarchain.storage.embedding.aws
        |
        |object Sub
        |"""
    ),
    fx(
      "vectors/Chained.scala",
      """package scholarchain.storage
        |package vectors
        |
        |object Chained
        |"""
    ),
    fx(
      "embedding/Misplaced.scala",
      """package scholarchain.storage.vectors
        |
        |object Misplaced
        |"""
    ),
    fx(
      "vectors/NoPackage.scala",
      """object NoPackage
        |"""
    ),
    fx(
      "s3/package.scala",
      """package object s3
        |"""
    )
  )

  /** Review 2 N2: package clauses hidden from a line-start scan. Each has its exact D1 report. */
  private val n5Hidden: Vector[((String, String), String)] = Vector(
    fx(
      "s3/Leak3.scala",
      """/**/ package scholarchain.storage
        |package scholarchain.storage.s3
        |object Leak3 { type S = embedding.LocalGenerationStore }
        |"""
    ) -> "2 package clauses (chained or nested): scholarchain.storage, scholarchain.storage.s3",
    fx(
      "s3/TabLeak.scala",
      "package\tscholarchain.storage\npackage scholarchain.storage.s3\n\nobject TabLeak\n"
    ) -> "2 package clauses (chained or nested): scholarchain.storage, scholarchain.storage.s3",
    fx(
      "s3/BreakLeak.scala",
      "package\n  scholarchain.storage\npackage scholarchain.storage.s3\n\nobject BreakLeak\n"
    ) -> "2 package clauses (chained or nested): scholarchain.storage, scholarchain.storage.s3",
    fx(
      "embedding/HiddenChain.scala",
      """package scholarchain.storage.embedding
        |/* x */ package inner
        |
        |object HiddenChain
        |"""
    ) -> "2 package clauses (chained or nested): scholarchain.storage.embedding, inner",
    fx(
      "s3/BacktickLeak.scala",
      "package`scholarchain`.storage\npackage scholarchain.storage.s3\n\nobject BacktickLeak\n"
    ) -> "2 package clauses (chained or nested): scholarchain.storage, scholarchain.storage.s3"
  )

  /** Review 4 D: a backticked segment containing a dot or a space is one unknown segment, not a
    * known package. Each fixture has its exact D1 reports, after the `[D1] ` tag.
    */
  private val n5BacktickSegment: Vector[((String, String), Vector[String])] = Vector(
    fx(
      "s3/Fake.scala",
      """package `scholarchain.storage.s3`
        |
        |object Fake
        |"""
    ) -> Vector(
      "unknown package `scholarchain.storage.s3`",
      "package `scholarchain.storage.s3` does not match directory scholarchain/storage/s3/"
    ),
    fx(
      "s3/SpacedFake.scala",
      """package scholarchain.storage.`s3 `
        |
        |object SpacedFake
        |"""
    ) -> Vector(
      "unknown package scholarchain.storage.`s3 `",
      "package scholarchain.storage.`s3 ` does not match directory scholarchain/storage/s3/"
    ),
    fx(
      "embedding/FakeEmbedding.scala",
      """package `scholarchain.storage.embedding`
        |
        |object FakeEmbedding
        |"""
    ) -> Vector(
      "unknown package `scholarchain.storage.embedding`",
      "package `scholarchain.storage.embedding` does not match directory scholarchain/storage/embedding/"
    )
  )

  private val n6 = Vector(
    fx(
      "embedding/BedrockProvider.scala",
      """package scholarchain.storage.embedding
        |
        |final class BedrockProvider extends EmbeddingProvider
        |"""
    ),
    fx(
      "vectors/InlineProvider.scala",
      """package scholarchain.storage.vectors
        |
        |object InlineProvider {
        |  val provider = new EmbeddingProvider {
        |  }
        |}
        |"""
    ),
    fx(
      "embedding/CommaProvider.scala",
      """package scholarchain.storage.embedding
        |
        |final class CommaProvider extends Base, EmbeddingProvider
        |"""
    ),
    fx(
      "embedding/GivenProvider.scala",
      """package scholarchain.storage.embedding
        |
        |given EmbeddingProvider with {}
        |"""
    )
  )

  /** F3: the reviewer's D3 forms. Each fixture has the line D3 must report. */
  private val n6Forms: Vector[((String, String), Int)] = Vector(
    fx(
      "embedding/WrappedProvider.scala",
      """package scholarchain.storage.embedding
        |
        |final class WrappedProvider extends
        |  Base, EmbeddingProvider
        |"""
    ) -> 3,
    fx(
      "embedding/NamedArgProvider.scala",
      """package scholarchain.storage.embedding
        |
        |final class NamedArgProvider extends Base(x = 1), EmbeddingProvider
        |"""
    ) -> 3,
    fx(
      "embedding/FunctionTypeProvider.scala",
      """package scholarchain.storage.embedding
        |
        |final class FunctionTypeProvider extends Base[A => B], EmbeddingProvider
        |"""
    ) -> 3,
    fx(
      "embedding/BacktickProvider.scala",
      """package scholarchain.storage.embedding
        |
        |final class BacktickProvider extends `EmbeddingProvider`
        |"""
    ) -> 3,
    fx(
      "embedding/CommentedProvider.scala",
      """package scholarchain.storage.embedding
        |
        |final class CommentedProvider extends /* port */ EmbeddingProvider
        |"""
    ) -> 3,
    fx(
      "embedding/BlankLineProvider.scala",
      """package scholarchain.storage.embedding
        |
        |final class BlankLineProvider extends Base,
        |
        |  EmbeddingProvider
        |"""
    ) -> 3,
    fx(
      "embedding/LeadingWithProvider.scala",
      """package scholarchain.storage.embedding
        |
        |final class LeadingWithProvider(x: Int)
        |    extends Base(
        |      x
        |    ) // parent
        |    with EmbeddingProvider:
        |  def maxBatchSize: Int = 1
        |"""
    ) -> 4,
    fx(
      "vectors/CommentedNew.scala",
      """package scholarchain.storage.vectors
        |
        |object CommentedNew {
        |  val p = new /* port */ `EmbeddingProvider` {}
        |}
        |"""
    ) -> 4,
    fx(
      "embedding/BacktickGiven.scala",
      """package scholarchain.storage.embedding
        |
        |given `EmbeddingProvider` with {}
        |"""
    ) -> 3,
    fx(
      "embedding/CharProvider.scala",
      """package scholarchain.storage.embedding
        |final class CharProvider extends Base(')'
        |  ), EmbeddingProvider
        |"""
    ) -> 2,
    fx(
      "embedding/EscapedCharProvider.scala",
      """package scholarchain.storage.embedding
        |
        |final class EscapedCharProvider extends Base('\'', '\\', '"', ')'
        |  ), EmbeddingProvider
        |"""
    ) -> 3
  )

  private val n7 = fx(
    "embedding/BedrockLeak.scala",
    """package scholarchain.storage.embedding
      |
      |import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient
      |
      |object BedrockLeak {
      |  val endpoint = "https://bedrock-runtime.us-east-1.amazonaws.com"
      |}
      |"""
  )

  private val cleanP7a = fx(
    "s3/CleanReader.scala",
    """package scholarchain.storage.s3
      |
      |import scholarchain.domain.{ChunkId, RunId}
      |import scholarchain.storage.common.*
      |import scholarchain.storage.vectors.VectorIndex
      |import _root_.scholarchain.storage.dynamodb.{LoadLocks, InMemoryTables => Tables}
      |import scholarchain.storage.`replay`.GuardedRun
      |import scholarchain.config
      |import Outcomes.*, spec.storage.Thing
      |
      |/** Mentions an Embedding model in prose only. */
      |object CleanReader {
      |  val embeddingModel = "model-id"
      |  def dims(spec: Spec): Int = spec.embedding.size
      |}
      |"""
  )

  private val cleanAdapter = adapterFixture(
    authorizedImportText +
      """
        |
        |object P8CrosswalkAdapter {
        |  def label(m: MetadataRecord): String = m.toString
        |}
        |"""
  )

  private val cleanEmbedding = fx(
    "embedding/CleanStore.scala",
    """package scholarchain.storage.embedding
      |
      |import java.nio.file.Path
      |
      |import scholarchain.storage.vectors.VectorIndex
      |
      |final class CleanStore(root: Path) {
      |  def uses(provider: EmbeddingProvider): Int = provider.maxBatchSize
      |}
      |"""
  )

  private val cleanHeaders = fx(
    "embedding/CleanHeaders.scala",
    """package scholarchain.storage.embedding
      |
      |trait EmbeddingProvider {
      |  def maxBatchSize: Int
      |}
      |
      |object EmbeddingProvider extends Companion
      |
      |final case class Transient(reason: String) extends EmbeddingFailure
      |def first(p: EmbeddingProvider): Int = p.maxBatchSize
      |
      |final class Runner(provider: EmbeddingProvider)
      |    extends Base(
      |      "(x"
      |    )
      |    with Logging {
      |  def run(p: EmbeddingProvider): Int = p.maxBatchSize
      |}
      |
      |object Runner extends Factory:
      |  def make(p: EmbeddingProvider): Runner = new Runner(p)
      |
      |enum Kind extends Labelled:
      |  case One extends Kind
      |  case Two(p: EmbeddingProvider) extends Kind
      |"""
  )

  private val cleanChars = fx(
    "embedding/CleanChars.scala",
    """package scholarchain.storage.embedding
      |
      |final class Paren extends Base('(')
      |
      |final class Quoted extends Macro('{ q }, 'sym)
      |
      |final class User(p: EmbeddingProvider) {
      |  def first(q: EmbeddingProvider): Int = q.maxBatchSize
      |}
      |"""
  )

  private val cleanSelectors = fx(
    "s3/CleanSelectors.scala",
    """package scholarchain.storage.s3
      |
      |import scholarchain.domain.{RunId => Id, ChunkId as Chunk}
      |import config.{storageRoot, embeddingModel => model}
      |import spec.storageKey as key
      |import spec.embeddings, spec.packageName
      |
      |/** A package of helpers; see the embedding notes. */
      |object CleanSelectors {
      |  val packages = "package scholarchain.storage"
      |}
      |"""
  )

  /** R1: a known package name written with backticks is accepted by D1. */
  private val cleanBacktickPackage = fx(
    "s3/CleanBacktickPackage.scala",
    """package scholarchain.`storage`.s3
      |
      |object CleanBacktickPackage
      |"""
  )

  /** Paths relative to `src/main` that the unscanned-file check must report. */
  private val unscannedNegative = Vector(
    "scala/scholarchain/storage/s3/Leak.java",
    "java/X.java",
    "scala-3/Y.scala",
    "resources/x.conf"
  )

  /** Paths relative to `src/main` that the unscanned-file check must not report. */
  private val unscannedClean = Vector("scala/.gitkeep", "scala/scholarchain/storage/s3/A.scala")

  /** Review 4 E: symbolic links (relative to `src/main`) that the unscanned-file check must report,
    * including a link named like a scanned source.
    */
  private val unscannedLinks =
    Vector("scala/scholarchain/storage/s3/ext", "scala/scholarchain/storage/s3/Linked.scala")

  private def assertRejected(
      detector: Vector[(String, String)] => Vector[String],
      fixture: (String, String),
      tag: String,
      phrase: String = ""
  ): Unit = {
    val found = detector(Vector(fixture))
    assert(
      found.exists(v => v.startsWith(fixture._1 + ": ") && v.contains(tag) && v.contains(phrase)),
      "expected a " + tag + " violation containing '" + phrase + "' for " + fixture._1 +
        ", got:\n" + found.mkString("\n")
    )
  }

  // ---- Real main sources ----

  test("main sources exist") {
    assert(sources.nonEmpty)
  }

  test("no AWS SDK, endpoint, ARN, URL or credential variable appears in main sources") {
    val hits = cloudHits(sources)
    assert(hits.isEmpty, hits.mkString("\n"))
  }

  test("no AWS Region name appears in main sources") {
    val hits = regionHits(sources)
    assert(hits.isEmpty, hits.mkString("\n"))
  }

  test("the scanned main sources cover all seven storage packages, including embedding") {
    val declared = sources.flatMap { case (_, text) => packageClauses(text) }.toSet
    val missing = knownPackages.diff(declared)
    assert(missing.isEmpty, "no scanned main source in: " + missing.toVector.sorted.mkString(", "))
    assert(sources.exists { case (file, text) => isEmbeddingFile(file, text) })
  }

  test("storage main holds no files or symbolic links outside the scanned .scala set") {
    assert(srcMainFiles.nonEmpty)
    val bad = unscannedFiles(srcMainFiles, srcMainLinks)
    assert(bad.isEmpty, bad.mkString("\n"))
  }

  test(
    "D1: every main source has exactly one D1 clause, a known storage package matching its directory"
  ) {
    val bad = packageViolations(sources)
    assert(bad.isEmpty, bad.mkString("\n"))
  }

  test("D2: no Phase 7A main source matches a D2 form outside the authorized adapter import") {
    val bad = p7aEmbeddingViolations(sources)
    assert(bad.isEmpty, bad.mkString("\n"))
  }

  test("D3: no storage main source matches a D3 form of implementing EmbeddingProvider") {
    val bad = providerViolations(sources)
    assert(bad.isEmpty, bad.mkString("\n"))
  }

  test("main sources without the adapter also pass every detector") {
    val withoutAdapter = sources.filterNot(_._1 == adapterPath)
    val bad = allViolations(withoutAdapter)
    assert(bad.isEmpty, bad.mkString("\n"))
  }

  // ---- Negative controls on inert fixtures ----

  test("N1: a Phase 7A import of an embedding class is rejected by D2") {
    assertRejected(p7aEmbeddingViolations, n1, "[D2]")
  }

  test("N1: the raw and comment-blanked scans report the same import once") {
    val found = p7aEmbeddingViolations(Vector(n1))
    assert(
      found == Vector(
        n1._1 + ": [D2] reference to the embedding package at line 3: storage.embedding"
      ),
      found.mkString("\n")
    )
  }

  test("N2: qualified and _root_ references to the embedding package are rejected by D2") {
    n2.foreach(assertRejected(p7aEmbeddingViolations, _, "[D2]"))
  }

  test("N3: wildcard, selector, rename and export of the parent scope are rejected by D2") {
    n3.foreach(assertRejected(p7aEmbeddingViolations, _, "[D2]"))
  }

  test(
    "N3: bare parent imports and relative storage or embedding importers are rejected by D2"
  ) {
    n3TwoStep.foreach { case (fixture, phrases) =>
      phrases.foreach(assertRejected(p7aEmbeddingViolations, fixture, "[D2]", _))
    }
  }

  test(
    "N3: selector originals and last path segments naming scholarchain, storage or embedding are rejected by D2"
  ) {
    n3Aliases.foreach { case (fixture, expected) =>
      val found = p7aEmbeddingViolations(Vector(fixture))
      assert(
        found == expected.map(fixture._1 + ": [D2] " + _),
        fixture._1 + ":\n" + found.mkString("\n")
      )
    }
  }

  test("N3: a backticked _root_ before an importer that opens the parent scope is rejected by D2") {
    n3BacktickRoot.foreach { case (fixture, expected) =>
      val found = p7aEmbeddingViolations(Vector(fixture))
      assert(
        found == expected.map(fixture._1 + ": [D2] " + _),
        fixture._1 + ":\n" + found.mkString("\n")
      )
    }
  }

  test("N3: a violation found on the raw and blanked copies is reported once, as blanked") {
    val found = p7aEmbeddingViolations(Vector(trailingComment))
    assert(
      found == Vector(
        trailingComment._1 + ": [D2] import opens the parent scope at line 3: scholarchain.storage.*"
      ),
      found.mkString("\n")
    )
  }

  test(
    "N4: adapter imports beyond the reviewed one, and the import elsewhere, are rejected by D2"
  ) {
    n4.foreach(assertRejected(p7aEmbeddingViolations, _, "[D2]"))
  }

  test("N5: unknown, sub, chained, misplaced and missing packages are rejected by D1") {
    n5.foreach(assertRejected(packageViolations, _, "[D1]"))
    assertRejected(packageViolations, n5.last, "[D1]", "unknown package object s3")
  }

  test(
    "N5: package clauses after a comment, or with a tab, line break or backtick after the keyword, are found by D1"
  ) {
    n5Hidden.foreach { case (fixture, expected) =>
      val found = packageViolations(Vector(fixture))
      assert(found == Vector(fixture._1 + ": [D1] " + expected), found.mkString("\n"))
      assert(!isEmbeddingFile(fixture._1, fixture._2))
    }
  }

  test(
    "N5: a backticked package segment containing a dot or a space is an unknown package for D1"
  ) {
    n5BacktickSegment.foreach { case (fixture, expected) =>
      val found = packageViolations(Vector(fixture))
      assert(found == expected.map(fixture._1 + ": [D1] " + _), found.mkString("\n"))
      assert(!isEmbeddingFile(fixture._1, fixture._2))
    }
  }

  test("N6: implementing or instantiating EmbeddingProvider is rejected by D3") {
    n6.foreach(assertRejected(providerViolations, _, "[D3]"))
  }

  test(
    "N6: line-broken, named-argument, function-type, backticked and commented forms are rejected by D3"
  ) {
    n6Forms.foreach { case (fixture, line) =>
      assertRejected(providerViolations, fixture, "[D3]", " at line " + line + ": ")
    }
  }

  test(
    "N7: an embedding file with an AWS SDK import, endpoint and Region is rejected by the cloud scans"
  ) {
    val (file, _) = n7
    val hits = cloudHits(Vector(n7))
    Vector(
      "AWS SDK v2 import (software.amazon)",
      "AWS endpoint (amazonaws.com)",
      "URL (https://)"
    ).foreach(what => assert(hits.contains(file + ": " + what), hits.mkString("\n")))
    assert(regionHits(Vector(n7)) == Vector(file + ": us-east-1"))
    assert(boundaryViolations(Vector(n7)).isEmpty)
  }

  test(
    "N8: comments between path tokens do not hide a D2 violation, and lines stay correct"
  ) {
    n8.foreach { case (fixture, expected) =>
      val found = p7aEmbeddingViolations(Vector(fixture))
      assert(
        found == expected.map(fixture._1 + ": [D2] " + _),
        fixture._1 + ":\n" + found.mkString("\n")
      )
    }
  }

  test("clean Phase 7A, authorized adapter and embedding fixtures yield no violation") {
    Vector(
      cleanP7a,
      cleanSelectors,
      cleanAdapter,
      cleanEmbedding,
      cleanHeaders,
      cleanChars,
      cleanBacktickPackage
    )
      .foreach { f =>
        val found = allViolations(Vector(f))
        assert(found.isEmpty, f._1 + ":\n" + found.mkString("\n"))
      }
  }

  test(
    "the unscanned-file check reports other languages, roots, resources and symbolic links, and passes .gitkeep and scanned sources"
  ) {
    unscannedNegative.foreach(p => assert(unscannedFiles(Vector(p), Set.empty) == Vector(p), p))
    unscannedLinks.foreach(p => assert(unscannedFiles(Vector(p), Set(p)) == Vector(p), p))
    assert(
      unscannedFiles(unscannedClean, Set.empty).isEmpty,
      unscannedFiles(unscannedClean, Set.empty).mkString("\n")
    )
    assert(
      unscannedFiles(unscannedClean ++ unscannedNegative, Set.empty) == unscannedNegative
    )
  }

  test("injection: main sources plus one N1 fixture make D2 report exactly that file") {
    val found = p7aEmbeddingViolations(sources :+ n1)
    assert(found.nonEmpty)
    assert(found.map(_.takeWhile(_ != ':')).toSet == Set(n1._1), found.mkString("\n"))
  }
}
