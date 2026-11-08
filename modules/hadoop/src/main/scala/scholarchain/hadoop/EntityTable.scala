package scholarchain.hadoop

import java.io.{IOException, InputStream}
import java.nio.ByteBuffer
import java.nio.charset.{CharacterCodingException, Charset, CodingErrorAction, StandardCharsets}

import scala.collection.immutable.ArraySeq

import scholarchain.domain.{IdHash, UnsignedUtf8, Utf8}

/** One set of entity declarations: a document's internal subset, or a local declarations file. */
final case class DeclarationInput(source: DeclarationSource, baseOffset: Long, text: String) {

  /** The byte offset of a position in `text`, given how the text was encoded. */
  private[hadoop] def byteOffset(index: Int, charset: Charset): Long =
    baseOffset + text.substring(0, index).getBytes(charset).length.toLong
}

/** The allowlist of general entities a run may expand. An instance is immutable and holds only
  * values this object validated, so expansion is linear and nesting depth is exactly 0.
  *
  * Sources: the document's internal subset, plus an optional local declarations file named by an
  * explicit run parameter. No external identifier is ever opened, and no cache DTD is read.
  *
  * Accepted: `<!ENTITY name "value">`, where the value is literal characters and numeric character
  * references, with at most `maxEntityValueCodePoints` code points once the references are
  * resolved. An equal redeclaration is accepted once. Other markup declarations (`ELEMENT`,
  * `ATTLIST`, `NOTATION`), comments and PIs have no effect here and are counted as ignored.
  *
  * Refused, each ending the run: external entities, parameter entities, a value holding `&name;` or
  * `<`, including through a character reference, because a conforming parser would reparse those, a
  * redefinition with a different value, any declaration of a predefined name, and any table bound.
  * Whatever this reader cannot classify is refused rather than skipped.
  *
  * @param ignoredDeclarations
  *   how many markup declarations had no effect. It is not part of the canonical form.
  */
final class EntityTable private (
    entries: Map[String, Vector[Int]],
    val ignoredDeclarations: Int
) {

  /** The sorted form that travels in the job configuration: a version line, then one line per
    * entity, `name TAB` and the value's code points as space-separated lowercase hex.
    */
  val canonical: String = {
    val out = new java.lang.StringBuilder(EntityTable.CanonicalVersion).append('\n')
    UnsignedUtf8.sorted(entries.keys.toVector).foreach { name =>
      out.append(name).append('\t')
      out.append(entries(name).map(cp => Integer.toHexString(cp)).mkString(" ")).append('\n')
    }
    out.toString
  }

  /** `sha256:<64 hex>` of the canonical form, for the run manifest. */
  val digest: String = IdHash.textHash(canonical)

  def size: Int = entries.size

  /** The code points of an allowlisted entity. A predefined entity is not in the table. */
  def lookup(name: String): Option[Vector[Int]] = entries.get(name)
}

object EntityTable {
  val CanonicalVersion = "entity-table-v1"

  /** The five XML predefined entities. They pass through untouched and cannot be redeclared. */
  val Predefined: Set[String] = Set("lt", "gt", "amp", "apos", "quot")

  private val SourceCharset: Charset = StandardCharsets.UTF_8

  val empty: EntityTable = new EntityTable(Map.empty, 0)

  private def refused(
      reason: EntityRefusal,
      source: DeclarationSource,
      offset: Long,
      detail: String
  ): Left[EntityTableRefused, Nothing] =
    Left(EntityTableRefused(reason, source, offset, detail))

  /** Strictly decodes declaration bytes. A byte the charset cannot decode refuses the run. */
  def decode(
      bytes: Array[Byte],
      from: Int,
      until: Int,
      charset: Charset,
      source: DeclarationSource
  ): Either[EntityTableRefused, DeclarationInput] =
    try {
      val text = charset
        .newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes, from, until - from))
        .toString
      Right(DeclarationInput(source, from.toLong, text))
    } catch {
      case _: CharacterCodingException =>
        refused(
          EntityRefusal.MalformedDeclaration,
          source,
          from.toLong,
          "the declarations cannot be decoded"
        )
    }

  /** Reads a local declarations file, as UTF-8, up to `maxEntityTableBytes`. The stream comes from
    * an explicit run parameter. Nothing here opens a path.
    */
  def readDeclarations(
      stream: InputStream,
      limits: EntityLimits
  ): Either[EntityTableRefused, DeclarationInput] =
    try {
      val bytes = stream.readNBytes(limits.maxEntityTableBytes + 1)
      if (bytes.length > limits.maxEntityTableBytes)
        refused(
          EntityRefusal.TableTooLarge,
          DeclarationSource.DeclarationsFile,
          limits.maxEntityTableBytes.toLong,
          "the declarations file exceeds maxEntityTableBytes"
        )
      else decode(bytes, 0, bytes.length, SourceCharset, DeclarationSource.DeclarationsFile)
    } catch {
      case e: IOException =>
        refused(
          EntityRefusal.MalformedDeclaration,
          DeclarationSource.DeclarationsFile,
          0L,
          "the declarations file cannot be read: " + e.getClass.getSimpleName
        )
    }

  /** Builds a table from declarations, in order. `charset` is the encoding of the internal subset
    * and is used only to report byte offsets.
    */
  def build(
      inputs: Vector[DeclarationInput],
      charset: Charset,
      limits: EntityLimits
  ): Either[EntityTableRefused, EntityTable] = {
    val entries = scala.collection.mutable.Map.empty[String, Vector[Int]]
    var ignored = 0
    val failure = inputs.iterator
      .map { input =>
        val offsetCharset =
          if (input.source == DeclarationSource.DeclarationsFile) SourceCharset else charset
        val parser = new DeclarationParser(input, offsetCharset, limits, entries)
        val result = parser.parseAll()
        ignored += parser.ignored
        result
      }
      .collectFirst { case Some(refusal) => refusal }
    failure match {
      case Some(refusal) => Left(refusal)
      case None          => bounded(new EntityTable(entries.toMap, ignored), limits)
    }
  }

  private def bounded(
      table: EntityTable,
      limits: EntityLimits
  ): Either[EntityTableRefused, EntityTable] =
    if (Utf8.encode(table.canonical).length > limits.maxEntityTableBytes)
      refused(
        EntityRefusal.TableTooLarge,
        DeclarationSource.CanonicalTable,
        0L,
        "the canonical table exceeds maxEntityTableBytes"
      )
    else Right(table)

  /** Reads the canonical form back, applying every rule again. A job task must not trust a value in
    * its configuration more than the planner trusted the document.
    */
  def parseCanonical(
      text: String,
      limits: EntityLimits
  ): Either[EntityTableRefused, EntityTable] = {
    val source = DeclarationSource.CanonicalTable
    def bad(detail: String) = refused(EntityRefusal.MalformedDeclaration, source, 0L, detail)
    val lines = text.split("\n", -1).toVector
    if (lines.headOption.forall(_ != CanonicalVersion) || lines.last.nonEmpty)
      bad("not a canonical entity table")
    else
      lines
        .drop(1)
        .dropRight(1)
        .foldLeft[Either[EntityTableRefused, Map[String, Vector[Int]]]](
          Right(Map.empty)
        ) { (accumulated, line) =>
          accumulated.flatMap { entries =>
            line.split("\t", -1) match {
              case Array(name, hex) if isName(name) && !entries.contains(name) =>
                parseHex(hex) match {
                  case Some(value) => Right(entries.updated(name, value))
                  case None        => bad("an unreadable value in a canonical entity table")
                }
              case _ => bad("an unreadable line in a canonical entity table")
            }
          }
        } flatMap { entries =>
        checkedEntries(entries, limits).flatMap { table =>
          if (table.canonical == text) bounded(table, limits)
          else bad("an entity table not in canonical order")
        }
      }
  }

  private def checkedEntries(
      entries: Map[String, Vector[Int]],
      limits: EntityLimits
  ): Either[EntityTableRefused, EntityTable] = {
    val source = DeclarationSource.CanonicalTable
    if (entries.size > limits.maxEntityCount)
      refused(EntityRefusal.TooManyEntities, source, 0L, "more entities than maxEntityCount")
    else if (entries.keys.exists(Predefined.contains))
      refused(EntityRefusal.Redefinition, source, 0L, "a predefined name in an entity table")
    else
      entries.values
        .flatMap(value => valueProblem(value, limits))
        .headOption
        .map(reason => refused(reason, source, 0L, "a value this table cannot hold"))
        .getOrElse(Right(new EntityTable(entries, 0)))
  }

  private def parseHex(text: String): Option[Vector[Int]] =
    if (text.isEmpty) Some(Vector.empty)
    else {
      val parts = text.split(" ", -1).toVector
      val valid = parts.forall { part =>
        part.nonEmpty && part.length <= 6 && part.forall(c =>
          (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')
        )
      }
      if (valid) Some(parts.map(part => Integer.parseInt(part, 16))) else None
    }

  private def valueProblem(value: Vector[Int], limits: EntityLimits): Option[EntityRefusal] =
    if (value.exists(!isXmlChar(_))) Some(EntityRefusal.MalformedDeclaration)
    else if (value.contains('<'.toInt)) Some(EntityRefusal.MarkupInValue)
    else if (value.contains('&'.toInt)) Some(EntityRefusal.NestedReference)
    else if (value.size > limits.maxEntityValueCodePoints) Some(EntityRefusal.ValueTooLong)
    else None

  /** The `Char` production of XML 1.0. */
  private[hadoop] def isXmlChar(cp: Int): Boolean =
    cp == 0x9 || cp == 0xa || cp == 0xd ||
      (cp >= 0x20 && cp <= 0xd7ff) ||
      (cp >= 0xe000 && cp <= 0xfffd) ||
      (cp >= 0x10000 && cp <= 0x10ffff)

  private def isNameStart(cp: Int): Boolean =
    cp == ':' || cp == '_' ||
      (cp >= 'A' && cp <= 'Z') || (cp >= 'a' && cp <= 'z') ||
      (cp >= 0xc0 && cp <= 0xd6) || (cp >= 0xd8 && cp <= 0xf6) ||
      (cp >= 0xf8 && cp <= 0x2ff) || (cp >= 0x370 && cp <= 0x37d) ||
      (cp >= 0x37f && cp <= 0x1fff) || (cp >= 0x200c && cp <= 0x200d) ||
      (cp >= 0x2070 && cp <= 0x218f) || (cp >= 0x2c00 && cp <= 0x2fef) ||
      (cp >= 0x3001 && cp <= 0xd7ff) || (cp >= 0xf900 && cp <= 0xfdcf) ||
      (cp >= 0xfdf0 && cp <= 0xfffd) || (cp >= 0x10000 && cp <= 0xeffff)

  private def isNameChar(cp: Int): Boolean =
    isNameStart(cp) || cp == '-' || cp == '.' || (cp >= '0' && cp <= '9') || cp == 0xb7 ||
      (cp >= 0x300 && cp <= 0x36f) || (cp >= 0x203f && cp <= 0x2040)

  /** The `Name` production of XML 1.0. */
  private[hadoop] def isName(s: String): Boolean = {
    val cps = s.codePoints.toArray
    cps.nonEmpty && isNameStart(cps(0)) && cps.forall(isNameChar)
  }

  private final class DeclarationParser(
      input: DeclarationInput,
      charset: Charset,
      limits: EntityLimits,
      entries: scala.collection.mutable.Map[String, Vector[Int]]
  ) {
    private val text = input.text
    private var i = 0
    var ignored = 0

    private def refuse(reason: EntityRefusal, at: Int, detail: String): Option[EntityTableRefused] =
      Some(EntityTableRefused(reason, input.source, input.byteOffset(at, charset), detail))

    private def isSpace(c: Char): Boolean = c == ' ' || c == '\t' || c == '\n' || c == '\r'

    private def skipSpace(): Unit =
      while (i < text.length && isSpace(text.charAt(i))) i += 1

    private def skipPast(end: String, at: Int): Option[EntityTableRefused] = {
      val found = text.indexOf(end, i)
      if (found < 0) refuse(EntityRefusal.MalformedDeclaration, at, "an unterminated construct")
      else {
        i = found + end.length
        None
      }
    }

    def parseAll(): Option[EntityTableRefused] = {
      var failure: Option[EntityTableRefused] = None
      skipSpace()
      while (failure.isEmpty && i < text.length) {
        failure = parseOne()
        skipSpace()
      }
      failure
    }

    private def parseOne(): Option[EntityTableRefused] = {
      val at = i
      if (text.startsWith("<!--", i)) {
        i += 4
        skipPast("-->", at)
      } else if (text.startsWith("<?", i)) {
        i += 2
        skipPast("?>", at)
      } else if (text.startsWith("<!ENTITY", i)) {
        i += 8
        parseEntity(at)
      } else if (
        Vector("<!ELEMENT", "<!ATTLIST", "<!NOTATION").exists(word => text.startsWith(word, i))
      ) skipDeclaration(at)
      else if (text.charAt(i) == '%')
        refuse(EntityRefusal.ParameterEntity, at, "a parameter entity reference")
      else refuse(EntityRefusal.MalformedDeclaration, at, "content that is not a declaration")
    }

    private def skipDeclaration(at: Int): Option[EntityTableRefused] = {
      var quote = '\u0000'
      var done = false
      while (!done && i < text.length) {
        val c = text.charAt(i)
        if (quote != '\u0000') { if (c == quote) quote = '\u0000' }
        else if (c == '"' || c == '\'') quote = c
        else if (c == '>') done = true
        i += 1
      }
      if (done) {
        ignored += 1
        None
      } else refuse(EntityRefusal.MalformedDeclaration, at, "an unterminated declaration")
    }

    private def parseEntity(at: Int): Option[EntityTableRefused] = {
      val before = i
      skipSpace()
      if (i == before || i >= text.length)
        refuse(EntityRefusal.MalformedDeclaration, at, "a malformed entity declaration")
      else if (text.charAt(i) == '%')
        refuse(EntityRefusal.ParameterEntity, at, "a parameter entity declaration")
      else {
        val nameStart = i
        while (i < text.length && !isSpace(text.charAt(i)) && text.charAt(i) != '>') i += 1
        val name = text.substring(nameStart, i)
        skipSpace()
        if (!isName(name))
          refuse(EntityRefusal.MalformedDeclaration, at, "an entity name that is not an XML Name")
        else if (i >= text.length)
          refuse(EntityRefusal.MalformedDeclaration, at, "an unterminated entity declaration")
        else if (text.startsWith("SYSTEM", i) || text.startsWith("PUBLIC", i))
          refuse(EntityRefusal.ExternalEntity, at, "an external entity")
        else parseValue(name, at)
      }
    }

    private def parseValue(name: String, at: Int): Option[EntityTableRefused] = {
      val open = text.charAt(i)
      if (open != '"' && open != '\'')
        refuse(EntityRefusal.MalformedDeclaration, at, "an entity value that is not quoted")
      else {
        val close = text.indexOf(open.toInt, i + 1)
        if (close < 0)
          refuse(EntityRefusal.MalformedDeclaration, at, "an unterminated entity value")
        else {
          val raw = text.substring(i + 1, close)
          i = close + 1
          skipSpace()
          if (text.startsWith("NDATA", i))
            refuse(EntityRefusal.ExternalEntity, at, "an unparsed entity")
          else if (i >= text.length || text.charAt(i) != '>')
            refuse(EntityRefusal.MalformedDeclaration, at, "an unterminated entity declaration")
          else {
            i += 1
            resolve(raw, at).fold(refusal => Some(refusal), value => add(name, value, at))
          }
        }
      }
    }

    private def resolve(raw: String, at: Int): Either[EntityTableRefused, Vector[Int]] = {
      val out = Vector.newBuilder[Int]
      var j = 0
      var problem: Option[EntityTableRefused] = None
      while (problem.isEmpty && j < raw.length) {
        val cp = raw.codePointAt(j)
        if (cp == '&') {
          val end = raw.indexOf(';', j)
          val body = if (end < 0) "" else raw.substring(j + 1, end)
          if (end >= 0 && body.startsWith("#"))
            characterReference(body) match {
              case Some(value) =>
                out += value
                j = end + 1
              case None =>
                problem =
                  refuse(EntityRefusal.MalformedDeclaration, at, "an invalid character reference")
            }
          else problem = refuse(EntityRefusal.NestedReference, at, "a value holding a reference")
        } else if (cp == '<')
          problem = refuse(EntityRefusal.MarkupInValue, at, "a value holding markup")
        else if (cp == '%')
          problem = refuse(EntityRefusal.ParameterEntity, at, "a value holding a percent sign")
        else if (!isXmlChar(cp))
          problem = refuse(EntityRefusal.MalformedDeclaration, at, "a value with an invalid char")
        else {
          out += cp
          j += Character.charCount(cp)
        }
      }
      problem.toLeft(out.result())
    }

    private def characterReference(body: String): Option[Int] = {
      val digits = body.substring(1)
      val parsed =
        if (digits.startsWith("x")) number(digits.substring(1), 16) else number(digits, 10)
      parsed.filter(isXmlChar)
    }

    private def number(digits: String, radix: Int): Option[Int] =
      if (digits.isEmpty || digits.length > 8 || digits.exists(c => Character.digit(c, radix) < 0))
        None
      else if (digits.exists(c => c > 0x7f)) None
      else Some(java.lang.Long.parseLong(digits, radix)).filter(_ <= 0x10ffffL).map(_.toInt)

    private def add(name: String, value: Vector[Int], at: Int): Option[EntityTableRefused] =
      if (Predefined.contains(name))
        refuse(EntityRefusal.Redefinition, at, "a declaration of a predefined entity")
      else
        valueProblem(value, limits) match {
          case Some(reason) => refuse(reason, at, "a value this table cannot hold")
          case None         =>
            entries.get(name) match {
              case Some(existing) if existing == value => None
              case Some(_)                             =>
                refuse(EntityRefusal.Redefinition, at, "a redefinition with a different value")
              case None if entries.size >= limits.maxEntityCount =>
                refuse(EntityRefusal.TooManyEntities, at, "more entities than maxEntityCount")
              case None =>
                entries(name) = value
                None
            }
        }
  }
}

/** Why a record's references could not be rewritten. Both are record limits. */
enum RewriteRefusal {
  case UnresolvedEntity
  case TooManyEntityRefs
}

/** Replaces each allowlisted `&name;` in one record with numeric character references, so the
  * parser never needs a DTD. Comments, CDATA and PIs are copied unchanged, because a reference
  * means nothing there. The predefined entities and numeric references pass through. A `&` that
  * does not form a reference also passes through, and the parser rejects it.
  *
  * Only allowlisted references count against `maxEntityRefsPerRecord`. The output grows by at most
  * a constant for each one, so the pass is linear in the record.
  */
final class EntityRewriter(table: EntityTable, encoding: DocumentEncoding, maxRefs: Int) {

  private def matches(bytes: Array[Byte], at: Int, word: ArraySeq.ofByte): Boolean =
    at + word.length <= bytes.length && word.indices.forall(k => bytes(at + k) == word(k))

  private def skipPast(bytes: Array[Byte], from: Int, end: ArraySeq.ofByte): Int = {
    var i = from
    while (i < bytes.length && !matches(bytes, i, end)) i += 1
    Math.min(i + end.length, bytes.length)
  }

  private def referenceEnd(bytes: Array[Byte], from: Int): Int = {
    var i = from
    var result = -2
    while (result == -2) {
      if (i >= bytes.length) result = -1
      else
        bytes(i) match {
          case ';'                                                     => result = i
          case ' ' | '\t' | '\n' | '\r' | '<' | '>' | '&' | '"' | '\'' => result = -1
          case _                                                       => i += 1
        }
    }
    result
  }

  /** The rewritten bytes, which are the input itself when nothing needed replacing. */
  def rewrite(bytes: Array[Byte]): Either[RewriteRefusal, Array[Byte]] = {
    var out: java.io.ByteArrayOutputStream = null
    var copied = 0
    var refs = 0
    var i = 0
    var failure: Option[RewriteRefusal] = None
    while (failure.isEmpty && i < bytes.length) {
      val b = bytes(i)
      if (b == '<') {
        if (matches(bytes, i, EntityRewriter.CommentOpen))
          i = skipPast(bytes, i + 4, EntityRewriter.CommentClose)
        else if (matches(bytes, i, EntityRewriter.CdataOpen))
          i = skipPast(bytes, i + 9, EntityRewriter.CdataClose)
        else if (matches(bytes, i, EntityRewriter.PiOpen))
          i = skipPast(bytes, i + 2, EntityRewriter.PiClose)
        else i += 1
      } else if (b == '&') {
        val semicolon = referenceEnd(bytes, i + 1)
        if (semicolon <= i + 1) i += 1
        else if (bytes(i + 1) == '#') i = semicolon + 1
        else {
          val name = new String(bytes, i + 1, semicolon - i - 1, encoding.charset)
          if (EntityTable.Predefined.contains(name)) i = semicolon + 1
          else
            table.lookup(name) match {
              case None        => failure = Some(RewriteRefusal.UnresolvedEntity)
              case Some(value) =>
                refs += 1
                if (refs > maxRefs) failure = Some(RewriteRefusal.TooManyEntityRefs)
                else {
                  if (out == null) out = new java.io.ByteArrayOutputStream(bytes.length + 64)
                  out.write(bytes, copied, i - copied)
                  value.foreach { cp =>
                    out.write(("&#" + cp + ";").getBytes(StandardCharsets.US_ASCII))
                  }
                  i = semicolon + 1
                  copied = i
                }
            }
        }
      } else i += 1
    }
    failure match {
      case Some(refusal)       => Left(refusal)
      case None if out == null => Right(bytes)
      case None                =>
        out.write(bytes, copied, bytes.length - copied)
        Right(out.toByteArray)
    }
  }
}

// The markup delimiters, held immutable (4C-HE-1, no shared mutable state): a global object's
// `Array` field is one mutable array shared by every task of the JVM, even if no code writes it.
// `ArraySeq.ofByte` owns its array (no other reference exists) and reads it with an unboxed `apply`, so the scan loop
// stays allocation-free.
private object EntityRewriter {
  private def ascii(s: String): ArraySeq.ofByte =
    new ArraySeq.ofByte(s.getBytes(StandardCharsets.US_ASCII))

  val CommentOpen: ArraySeq.ofByte = ascii("<!--")
  val CommentClose: ArraySeq.ofByte = ascii("-->")
  val CdataOpen: ArraySeq.ofByte = ascii("<![CDATA[")
  val CdataClose: ArraySeq.ofByte = ascii("]]>")
  val PiOpen: ArraySeq.ofByte = ascii("<?")
  val PiClose: ArraySeq.ofByte = ascii("?>")
}
