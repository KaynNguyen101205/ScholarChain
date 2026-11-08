package scholarchain.hadoop

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

import scala.collection.immutable.ArraySeq

import scholarchain.domain.IdHash

/** What one call of [[FramingScanner.step]] found. */
object FramingSignal {
  final val Continue = 0

  /** The byte just read is the second byte of a record. The first is the `<` at `recordOffset`. */
  final val RecordStart = 1

  /** The byte just read is the last byte of a record. */
  final val RecordEnd = 2

  /** The byte just read ends the root start tag, so the prolog is complete. */
  final val RootOpened = 3

  /** The run must stop. The scanner keeps returning this, and `refusal` holds the reason. */
  final val Failed = 4
}

/** One element name of unbounded source length, held in constant memory. A name is compared whole:
  * up to [[TagNameBuffer.HeadBytes]] bytes it is kept exactly, and beyond that by length and
  * SHA-256.
  */
private final class TagNameBuffer {
  import TagNameBuffer.HeadBytes

  private val head = new Array[Byte](HeadBytes)
  private var length = 0L
  private var overflow: MessageDigest = null

  def reset(): Unit = {
    length = 0L
    if (overflow != null) overflow.reset()
  }

  def add(b: Int): Unit = {
    if (length < HeadBytes) head(length.toInt) = b.toByte
    else {
      if (overflow == null) overflow = MessageDigest.getInstance("SHA-256")
      overflow.update(b.toByte)
    }
    length += 1L
  }

  /** A comparable form of the raw bytes. ISO-8859-1 maps each byte to one character, so two keys
    * are equal exactly when the names are byte-equal, whatever the document's encoding.
    */
  def takeKey(): String = {
    val kept = Math.min(length, HeadBytes.toLong).toInt
    val shown = new String(head, 0, kept, StandardCharsets.ISO_8859_1)
    if (length <= HeadBytes) shown
    else shown + "\u0000" + length + "\u0000" + IdHash.hex(overflow.digest())
  }

  /** The exact bytes, or None for a name too long to keep. */
  def exactBytes: Option[Array[Byte]] =
    if (length <= HeadBytes) Some(java.util.Arrays.copyOf(head, length.toInt)) else None
}

private object TagNameBuffer {
  final val HeadBytes = 256
}

/** The facts of a completed prolog. Offsets are stream offsets and, because a prolog starts at
  * offset 0, also indices into `bytes`. `bytes` holds at most `maxPrologBytes`.
  */
final case class PrologFacts(
    bytes: Array[Byte],
    encoding: DocumentEncoding,
    declaredEncoding: Option[String],
    bomPresent: Boolean,
    rootOffset: Long,
    rootKey: String,
    rootNameBytes: Option[Array[Byte]],
    rootSelfClosed: Boolean,
    doctypeStart: Long,
    doctypeEnd: Long,
    subsetStart: Long,
    subsetEnd: Long
)

/** The one byte-level framing state machine. The planning scan and the record reader both run it,
  * so they cannot disagree about where a record begins or ends. It holds no record bytes: memory is
  * the prolog, bounded by `maxPrologBytes`, plus at most `maxXmlDepth` tag names of bounded size.
  *
  * Input is one byte at a time, so a chunk boundary can fall anywhere and change nothing.
  *
  * Structure. The root is the first element. A record is a direct child of the root. Between
  * records only whitespace, comments and PIs may appear. A `<` inside a comment, CDATA, a PI, a
  * quoted attribute value or a DOCTYPE is never a tag. Inside a record:
  *   - An end tag equal to the record's own name closes the record, whatever the stack holds. If
  *     elements are still open at that moment, the record is marked as a frame mismatch.
  *   - Any other end tag that does not match the stack top marks a frame mismatch, and pops.
  *   - A `<` that opens nothing, and any malformed tag, also mark a frame mismatch. The parser
  *     rejects such a record, and the scan continues.
  *   - A DOCTYPE marks the record as a forbidden DOCTYPE, and is scanned like one in a prolog.
  *
  * A record marked here is a record-level problem. Only an uncertain document structure is a
  * refusal. After a failure the scanner stays failed.
  *
  * A planning scan starts with [[FramingScanner.forDocument]]. A reader starts at a proven record
  * boundary with [[FramingScanner.forRootContent]], and never synchronizes on its own.
  */
final class FramingScanner private (
    limits: FramingLimits,
    streamByteLimit: Long,
    startOffset: Long,
    startContext: Int,
    knownRootKey: String
) {
  import FramingScanner.{Ctx, St}
  import FramingSignal.{Continue, Failed, RecordEnd, RecordStart, RootOpened}

  private var position = startOffset
  private var context = startContext
  private var state = St.Text
  private var resume = St.Text
  private var markupStart = 0L
  private var quote = 0
  private var matched = 0
  private var refused: RunRefusal = null

  private val tagName = new TagNameBuffer
  private val endName = new TagNameBuffer
  private val stack = new Array[String](limits.maxXmlDepth)
  private var depth = 0
  private var stackChars = 0L
  private var peakHeld = 0L

  private var recordStartOffset = -1L
  private var recordTagPending = false
  private var recordTag: Option[Array[Byte]] = None
  private var mismatch = false
  private var doctypeInRecord = false

  private var rootKeyValue = knownRootKey
  private var rootNameBytes: Option[Array[Byte]] = None
  private var rootOffset = -1L
  private var rootSelfClosed = false

  private val prolog =
    if (startContext == Ctx.Prolog) new ByteArrayOutputStream(1024) else null
  private var bodyStart = 0L
  private var bomPresent = false
  private var encoding: DocumentEncoding = DocumentEncoding.Utf8
  private var declaredEncoding: Option[String] = None
  private var doctypeCount = 0
  private var doctypeStart = -1L
  private var doctypeEnd = -1L
  private var subsetStart = -1L
  private var subsetEnd = -1L

  /** The offset of the next byte. */
  def offset: Long = position

  /** The offset of the current or most recent record's first byte, or -1 before the first. */
  def recordOffset: Long = recordStartOffset

  /** True while the bytes being read belong to a record. */
  def insideRecord: Boolean = context == Ctx.InRecord

  /** The current or most recent record's element name, unless it is too long to keep. */
  def recordTagBytes: Option[Array[Byte]] = recordTag

  /** Whether the current or most recent record held a frame mismatch. */
  def frameMismatch: Boolean = mismatch

  /** Whether the current or most recent record held a DOCTYPE. */
  def forbiddenDoctype: Boolean = doctypeInRecord

  /** The refusal, once `step` has returned [[FramingSignal.Failed]]. */
  def refusal: Option[RunRefusal] = Option(refused)

  /** The largest number of bytes this scanner has held at once, across the prolog and the stack. */
  def peakHeldBytes: Long = peakHeld

  /** The facts of the prolog, available from [[FramingSignal.RootOpened]] onward. */
  def prologFacts: Option[PrologFacts] =
    if (rootOffset < 0L || prolog == null) None
    else
      Some(
        PrologFacts(
          prolog.toByteArray,
          encoding,
          declaredEncoding,
          bomPresent,
          rootOffset,
          rootKeyValue,
          rootNameBytes,
          rootSelfClosed,
          doctypeStart,
          doctypeEnd,
          subsetStart,
          subsetEnd
        )
      )

  /** Reads one byte and reports what it completed. */
  def step(byte: Byte): Int =
    if (refused != null) Failed
    else {
      val at = position
      val signal =
        if (streamByteLimit >= 0L && at >= streamByteLimit)
          failAt(
            FramingReason.DecompressedLimitExceeded,
            at,
            "the stream yielded more than maxDecompressedBytes"
          )
        else if (context == Ctx.Prolog && at >= limits.maxPrologBytes)
          failAt(FramingReason.PrologLimitExceeded, at, "the prolog exceeds maxPrologBytes")
        else if (context == Ctx.InRecord && at - recordStartOffset >= limits.maxRecordSpanBytes)
          failAt(
            FramingReason.ResyncLimitExceeded,
            at,
            "no close tag within maxRecordBytes + maxResyncBytes of the record start"
          )
        else {
          if (context == Ctx.Prolog) retainProlog(byte)
          advance(byte & 0xff, at)
        }
      position = at + 1L
      signal
    }

  /** Ends the input. None means the document is complete. */
  def finish(): Option[RunRefusal] =
    if (refused != null) Some(refused)
    else if (state != St.Text) {
      failAt(FramingReason.DocumentTruncated, position, "the input ended inside open markup")
      Some(refused)
    } else
      context match {
        case Ctx.AfterRoot => None
        case Ctx.Prolog    =>
          failAt(FramingReason.NoRoot, position, "the input ended before any root element")
          Some(refused)
        case Ctx.InRecord =>
          failAt(FramingReason.DocumentTruncated, position, "the input ended inside a record")
          Some(refused)
        case _ =>
          failAt(FramingReason.DocumentTruncated, position, "the input ended with the root open")
          Some(refused)
      }

  private def retainProlog(byte: Byte): Unit = {
    prolog.write(byte.toInt)
    noteHeld()
  }

  private def noteHeld(): Unit = {
    val held = stackChars + (if (prolog == null) 0L else prolog.size.toLong)
    if (held > peakHeld) peakHeld = held
  }

  private def failAt(reason: FramingReason, at: Long, detail: String): Int =
    refuse(FramingFailed(reason, at, detail))

  private def refuse(value: RunRefusal): Int = {
    refused = value
    Failed
  }

  private def advance(b: Int, at: Long): Int =
    state match {
      case St.Text => text(b, at)
      case St.Bom1 =>
        if (b == 0xbb) {
          state = St.Bom2
          Continue
        } else failAt(FramingReason.NoRoot, at, "a partial byte order mark")
      case St.Bom2 =>
        if (b == 0xbf) {
          bomPresent = true
          bodyStart = at + 1L
          state = St.Text
          Continue
        } else failAt(FramingReason.NoRoot, at, "a partial byte order mark")
      case St.Lt   => afterLt(b, at)
      case St.Bang =>
        if (b == '-') {
          state = St.BangDash
          Continue
        } else if (b == '[') {
          if (context == Ctx.InRecord) {
            matched = 0
            state = St.CdataOpen
            Continue
          } else malformed(b, at, "CDATA outside a record")
        } else if (b == 'D') doctypeOpened(b, at)
        else malformed(b, at, "markup that opens nothing")
      case St.BangDash =>
        if (b == '-') {
          resume = St.Text
          state = St.Comment
          Continue
        } else malformed(b, at, "markup that opens nothing")
      case St.Comment =>
        if (b == '-') state = St.CommentDash
        Continue
      case St.CommentDash =>
        state = if (b == '-') St.CommentDashDash else St.Comment
        Continue
      case St.CommentDashDash =>
        if (b == '>') state = resume
        else if (b != '-') state = St.Comment
        Continue
      case St.CdataOpen =>
        if (b == FramingScanner.CdataWord(matched)) {
          matched += 1
          if (matched == FramingScanner.CdataWord.length) state = St.Cdata
          Continue
        } else malformed(b, at, "markup that opens nothing")
      case St.Cdata =>
        if (b == ']') state = St.CdataBracket
        Continue
      case St.CdataBracket =>
        state = if (b == ']') St.CdataBrackets else St.Cdata
        Continue
      case St.CdataBrackets =>
        if (b == '>') state = St.Text
        else if (b != ']') state = St.Cdata
        Continue
      case St.Pi =>
        if (b == '?') state = St.PiQuestion
        Continue
      case St.PiQuestion =>
        if (b == '>') {
          state = resume
          if (context == Ctx.Prolog && resume == St.Text) prologPi(at) else Continue
        } else {
          if (b != '?') state = St.Pi
          Continue
        }
      case St.DoctypeOpen =>
        if (b == FramingScanner.DoctypeWord(matched)) {
          matched += 1
          if (matched == FramingScanner.DoctypeWord.length) state = St.DoctypeSeparator
          Continue
        } else malformed(b, at, "markup that opens nothing")
      case St.DoctypeSeparator =>
        if (isSpace(b)) {
          if (context == Ctx.InRecord) doctypeInRecord = true
          state = St.Doctype
          Continue
        } else malformed(b, at, "markup that opens nothing")
      case St.Doctype =>
        if (b == '>') doctypeClosed(at)
        else if (b == '[') {
          if (context == Ctx.Prolog) subsetStart = at + 1L
          state = St.Subset
        } else if (b == '"' || b == '\'') {
          quote = b
          state = St.DoctypeQuoted
        }
        Continue
      case St.DoctypeQuoted =>
        if (b == quote) state = St.Doctype
        Continue
      case St.Subset       => subset(b, at)
      case St.SubsetQuoted =>
        if (b == quote) state = St.Subset
        Continue
      case St.SubsetLt =>
        if (b == '!') {
          state = St.SubsetBang
          Continue
        } else if (b == '?') {
          resume = St.Subset
          state = St.Pi
          Continue
        } else subset(b, at)
      case St.SubsetBang =>
        if (b == '-') {
          state = St.SubsetBangDash
          Continue
        } else subset(b, at)
      case St.SubsetBangDash =>
        if (b == '-') {
          resume = St.Subset
          state = St.Comment
          Continue
        } else subset(b, at)
      case St.DoctypeTail =>
        if (b == '>') doctypeClosed(at)
        else if (isSpace(b)) Continue
        else malformed(b, at, "content after a DOCTYPE internal subset")
      case St.StartTagName =>
        if (b == '>') tagComplete(selfClosing = false)
        else if (b == '/') {
          state = St.TagSlash
          Continue
        } else if (isSpace(b)) {
          state = St.InTag
          Continue
        } else if (isNameByte(b)) {
          tagName.add(b)
          Continue
        } else {
          state = St.InTag
          badTagByte(b, at)
        }
      case St.InTag =>
        if (b == '>') tagComplete(selfClosing = false)
        else if (b == '/') {
          state = St.TagSlash
          Continue
        } else if (b == '"' || b == '\'') {
          quote = b
          state = St.TagQuoted
          Continue
        } else if (b == '<') badTagByte(b, at)
        else Continue
      case St.TagQuoted =>
        if (b == quote) state = St.InTag
        Continue
      case St.TagSlash =>
        if (b == '>') tagComplete(selfClosing = true)
        else {
          state = St.InTag
          val signal = badTagByte('/', at)
          if (signal == Failed) signal else advance(b, at)
        }
      case St.EndTagName =>
        if (b == '>') endTagComplete()
        else if (isSpace(b)) {
          state = St.EndTagTail
          Continue
        } else if (isNameByte(b)) {
          endName.add(b)
          Continue
        } else {
          state = St.EndTagTail
          badEndTag()
        }
      case St.EndTagTail =>
        if (b == '>') endTagComplete()
        else if (isSpace(b)) Continue
        else badEndTag()
    }

  private def text(b: Int, at: Long): Int =
    if (b == '<') {
      markupStart = at
      state = St.Lt
      Continue
    } else
      context match {
        case Ctx.InRecord    => Continue
        case Ctx.RootContent =>
          if (isSpace(b)) Continue
          else failAt(FramingReason.TopLevelText, at, "non-whitespace text directly in the root")
        case Ctx.AfterRoot =>
          if (isSpace(b)) Continue
          else failAt(FramingReason.ContentAfterRoot, at, "text after the root closed")
        case _ => prologText(b, at)
      }

  private def prologText(b: Int, at: Long): Int =
    if (at == 0L && b == 0xef) {
      state = St.Bom1
      Continue
    } else if (at == 0L && (b == 0xfe || b == 0xff || b == 0))
      refuse(UnsupportedEncoding(at, "the input is not ASCII compatible"))
    else if (isSpace(b)) Continue
    else failAt(FramingReason.NoRoot, at, "text where a root element must start")

  private def afterLt(b: Int, at: Long): Int =
    if (b == '!') {
      state = St.Bang
      Continue
    } else if (b == '?') {
      resume = St.Text
      state = St.Pi
      Continue
    } else if (b == '/') {
      if (context == Ctx.RootContent || context == Ctx.InRecord) {
        endName.reset()
        state = St.EndTagName
        Continue
      } else malformed(b, at, "an end tag with no open element")
    } else if (isNameStart(b)) startTag(b)
    else if (context == Ctx.Prolog && b == 0)
      refuse(UnsupportedEncoding(at, "the input is not ASCII compatible"))
    else malformed(b, at, "a less-than sign that opens nothing")

  private def startTag(b: Int): Int = {
    tagName.reset()
    tagName.add(b)
    state = St.StartTagName
    context match {
      case Ctx.RootContent =>
        context = Ctx.InRecord
        recordStartOffset = markupStart
        recordTagPending = true
        recordTag = None
        mismatch = false
        doctypeInRecord = false
        depth = 0
        stackChars = 0L
        RecordStart
      case Ctx.AfterRoot =>
        failAt(FramingReason.ContentAfterRoot, markupStart, "an element after the root closed")
      case _ => Continue
    }
  }

  // Bytes that cannot be part of well-formed markup here. In a record the parser rejects them, so
  // the scan continues. Everywhere else the structure is uncertain.
  private def malformed(b: Int, at: Long, what: String): Int =
    context match {
      case Ctx.InRecord =>
        mismatch = true
        state = St.Text
        text(b, at)
      case Ctx.RootContent => failAt(FramingReason.TopLevelText, markupStart, what)
      case Ctx.AfterRoot   => failAt(FramingReason.ContentAfterRoot, markupStart, what)
      case _               => failAt(FramingReason.NoRoot, markupStart, what)
    }

  private def badTagByte(b: Int, at: Long): Int =
    if (context == Ctx.Prolog)
      failAt(FramingReason.NoRoot, at, "a malformed root start tag")
    else {
      mismatch = true
      if (b == '"' || b == '\'') {
        quote = b
        state = St.TagQuoted
      }
      Continue
    }

  private def badEndTag(): Int =
    if (context == Ctx.RootContent)
      failAt(FramingReason.TopLevelText, markupStart, "a malformed end tag directly in the root")
    else {
      mismatch = true
      Continue
    }

  private def tagComplete(selfClosing: Boolean): Int = {
    state = St.Text
    context match {
      case Ctx.Prolog =>
        rootKeyValue = tagName.takeKey()
        rootNameBytes = tagName.exactBytes
        rootOffset = markupStart
        rootSelfClosed = selfClosing
        context = if (selfClosing) Ctx.AfterRoot else Ctx.RootContent
        RootOpened
      case _ if recordTagPending =>
        recordTagPending = false
        recordTag = tagName.exactBytes
        if (selfClosing) closeRecord()
        else push(tagName.takeKey())
      case _ => if (selfClosing) Continue else push(tagName.takeKey())
    }
  }

  private def push(key: String): Int =
    if (depth == limits.maxXmlDepth)
      failAt(
        FramingReason.DepthLimitExceeded,
        markupStart,
        "more open elements in one record than maxXmlDepth"
      )
    else {
      stack(depth) = key
      depth += 1
      stackChars += key.length.toLong
      noteHeld()
      Continue
    }

  private def pop(): Unit = {
    depth -= 1
    stackChars -= stack(depth).length.toLong
    stack(depth) = null
  }

  private def endTagComplete(): Int = {
    state = St.Text
    val name = endName.takeKey()
    if (context == Ctx.RootContent) {
      if (name == rootKeyValue) {
        context = Ctx.AfterRoot
        Continue
      } else
        failAt(FramingReason.TopLevelText, markupStart, "an end tag that does not close the root")
    } else if (name == stack(0)) {
      if (depth != 1) mismatch = true
      closeRecord()
    } else {
      if (depth > 1) {
        if (name != stack(depth - 1)) mismatch = true
        pop()
      } else mismatch = true
      Continue
    }
  }

  private def closeRecord(): Int = {
    while (depth > 0) pop()
    context = Ctx.RootContent
    RecordEnd
  }

  private def doctypeOpened(b: Int, at: Long): Int =
    if (context == Ctx.RootContent || context == Ctx.AfterRoot)
      malformed(b, at, "a DOCTYPE outside the prolog and outside any record")
    else {
      if (context == Ctx.Prolog) {
        doctypeCount += 1
        if (doctypeCount == 1) doctypeStart = markupStart
      }
      if (doctypeCount > 1 && context == Ctx.Prolog)
        refuse(
          EntityTableRefused(
            EntityRefusal.MalformedDeclaration,
            DeclarationSource.InternalSubset,
            markupStart,
            "a document may hold only one DOCTYPE"
          )
        )
      else {
        matched = 1
        state = St.DoctypeOpen
        Continue
      }
    }

  private def doctypeClosed(at: Long): Int = {
    if (context == Ctx.Prolog) doctypeEnd = at + 1L
    state = St.Text
    Continue
  }

  private def subset(b: Int, at: Long): Int = {
    state = St.Subset
    if (b == ']') {
      if (context == Ctx.Prolog) subsetEnd = at
      state = St.DoctypeTail
    } else if (b == '"' || b == '\'') {
      quote = b
      state = St.SubsetQuoted
    } else if (b == '<') state = St.SubsetLt
    Continue
  }

  private def prologPi(at: Long): Int = {
    val all = prolog.toByteArray
    val start = markupStart.toInt
    val body = new String(all, start, at.toInt + 1 - start, StandardCharsets.ISO_8859_1)
    XmlDeclaration.inspect(body) match {
      case XmlDeclaration.Plain          => Continue
      case _ if markupStart != bodyStart =>
        refuse(UnsupportedEncoding(markupStart, "an XML declaration not at the document start"))
      case XmlDeclaration.Unreadable =>
        refuse(UnsupportedEncoding(markupStart, "an XML declaration that cannot be read"))
      case XmlDeclaration.Declared(None)       => Continue
      case XmlDeclaration.Declared(Some(name)) =>
        DocumentEncoding.fromDeclared(name) match {
          case None =>
            refuse(UnsupportedEncoding(markupStart, "the declared encoding is not supported"))
          case Some(declared) if bomPresent && declared != DocumentEncoding.Utf8 =>
            refuse(UnsupportedEncoding(markupStart, "a UTF-8 byte order mark on another encoding"))
          case Some(declared) =>
            encoding = declared
            declaredEncoding = Some(name)
            Continue
        }
    }
  }

  private def isSpace(b: Int): Boolean = b == 0x20 || b == 0x0a || b == 0x09 || b == 0x0d

  // Bytes above 0x7f are treated as name bytes. Which ones form valid names is the parser's concern.
  private def isNameStart(b: Int): Boolean =
    (b >= 'a' && b <= 'z') || (b >= 'A' && b <= 'Z') || b == '_' || b == ':' || b >= 0x80

  private def isNameByte(b: Int): Boolean =
    isNameStart(b) || (b >= '0' && b <= '9') || b == '-' || b == '.'
}

object FramingScanner {

  /** A scan from the first byte of a document. `streamByteLimit` is the most bytes the stream may
    * yield, or a negative value for no limit.
    */
  def forDocument(limits: FramingLimits, streamByteLimit: Long): FramingScanner =
    new FramingScanner(limits, streamByteLimit, 0L, Ctx.Prolog, null)

  /** A scan that starts at a proven record boundary, directly in the root. */
  def forRootContent(
      limits: FramingLimits,
      streamByteLimit: Long,
      startOffset: Long,
      rootKey: String
  ): FramingScanner =
    new FramingScanner(limits, streamByteLimit, startOffset, Ctx.RootContent, rootKey)

  // Immutable (4C-HE-1, no shared mutable state): `ArraySeq.ofInt` owns its array and reads it with
  // an unboxed `apply`, so the per-byte loop stays allocation-free.
  private val CdataWord: ArraySeq.ofInt = new ArraySeq.ofInt("CDATA[".toCharArray.map(_.toInt))
  private val DoctypeWord: ArraySeq.ofInt = new ArraySeq.ofInt("DOCTYPE".toCharArray.map(_.toInt))

  private object Ctx {
    final val Prolog = 0
    final val RootContent = 1
    final val InRecord = 2
    final val AfterRoot = 3
  }

  private object St {
    final val Text = 0
    final val Bom1 = 1
    final val Bom2 = 2
    final val Lt = 3
    final val Bang = 4
    final val BangDash = 5
    final val Comment = 6
    final val CommentDash = 7
    final val CommentDashDash = 8
    final val CdataOpen = 9
    final val Cdata = 10
    final val CdataBracket = 11
    final val CdataBrackets = 12
    final val Pi = 13
    final val PiQuestion = 14
    final val DoctypeOpen = 15
    final val DoctypeSeparator = 16
    final val Doctype = 17
    final val DoctypeQuoted = 18
    final val Subset = 19
    final val SubsetQuoted = 20
    final val SubsetLt = 21
    final val SubsetBang = 22
    final val SubsetBangDash = 23
    final val DoctypeTail = 24
    final val StartTagName = 25
    final val InTag = 26
    final val TagQuoted = 27
    final val TagSlash = 28
    final val EndTagName = 29
    final val EndTagTail = 30
  }
}

/** What the first PI of a document says about its encoding. */
private[hadoop] object XmlDeclaration {
  sealed trait Result
  case object Plain extends Result
  case object Unreadable extends Result
  final case class Declared(encoding: Option[String]) extends Result

  private val Target = """(?s)^<\?([xX][mM][lL])(?=[ \t\r\n?]).*""".r
  private val Literal = """("[^"]*"|'[^']*')"""
  private val Declaration = (
    """(?s)^<\?xml[ \t\r\n]+version[ \t\r\n]*=[ \t\r\n]*""" + Literal +
      """(?:[ \t\r\n]+encoding[ \t\r\n]*=[ \t\r\n]*""" + Literal + """)?""" +
      """(?:[ \t\r\n]+standalone[ \t\r\n]*=[ \t\r\n]*""" + Literal + """)?[ \t\r\n]*\?>$"""
  ).r

  def inspect(pi: String): Result =
    pi match {
      case Target(_) =>
        pi match {
          case Declaration(_, null, _) => Declared(None)
          case Declaration(_, name, _) => Declared(Some(name.substring(1, name.length - 1)))
          case _                       => Unreadable
        }
      case _ => Plain
    }
}
