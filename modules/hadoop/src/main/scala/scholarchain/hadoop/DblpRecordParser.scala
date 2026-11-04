package scholarchain.hadoop

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.charset.{CharacterCodingException, CodingErrorAction}
import javax.xml.XMLConstants
import javax.xml.stream.{XMLInputFactory, XMLStreamConstants, XMLStreamReader}

import scala.util.control.NonFatal

/** One `author` child: the exact character data, and the `orcid` attribute verbatim when present.
  */
final case class ParsedAuthor(rawName: String, orcid: Option[String])

/** The source fields of one record, before any rule of field assembly is applied. Text is exact:
  * nothing is trimmed, and the text of a nested element is part of its direct child's value.
  *
  * @param booktitles
  *   every direct `booktitle` value, exact. It is the venue source of `inproceedings`,
  *   `incollection` and `proceedings` only (R1); field assembly counts it otherwise.
  * @param links
  *   every `ee` and `url` value, in document order across both names.
  * @param unmappedChildren
  *   direct child elements no rule maps, `journal` and `booktitle` excluded: field assembly adds
  *   the venue elements that are not the type's venue source. They are counted, not kept.
  * @param unmappedTextRuns
  *   runs of non-whitespace character data directly in the record element. They are counted, not
  *   kept.
  * @param unmappedAttributes
  *   attribute occurrences on the record element and on any element inside it, except `key` on the
  *   record and `orcid` on an `author`. `work-v1` has no slot for them. They are counted, not kept.
  * @param journals
  *   every direct `journal` value, exact. It is the venue source of `article` only (R1).
  * @param editors
  *   direct `editor` elements. Each is also in `unmappedChildren`: an editor is never an author.
  * @param schools
  *   direct `school` elements, also in `unmappedChildren`. The same holds for `publishers`,
  *   `series`, `crossrefs` and `rels`.
  */
final case class ParsedRecord(
    tag: String,
    key: Option[String],
    titles: Vector[String],
    years: Vector[String],
    authors: Vector[ParsedAuthor],
    booktitles: Vector[String],
    links: Vector[String],
    unmappedChildren: Long,
    unmappedTextRuns: Long,
    unmappedAttributes: Long,
    journals: Vector[String],
    editors: Long,
    schools: Long,
    publishers: Long,
    series: Long,
    crossrefs: Long,
    rels: Long
)

/** Why one record's bytes gave no [[ParsedRecord]]. No message is kept: a parser message can name
  * locations and differs between JDK versions, and a reject line must be deterministic.
  */
enum ParseFailure {
  case Malformed
  case Doctype
}

/** The per-record StAX parser. Create one per task: each instance holds a new JDK default factory.
  *
  * The factory is `XMLInputFactory.newDefaultFactory`, so no provider on the class path can replace
  * it, with `SUPPORT_DTD=false`, `IS_SUPPORTING_EXTERNAL_ENTITIES=false` and an empty
  * `ACCESS_EXTERNAL_DTD`. The parser sees one record at a time, with the document's encoding. It
  * has no DTD, so the JDK entity limit is not involved, and it opens nothing: entities were
  * rewritten to character references before it runs.
  *
  * Bytes are strictly decoded first. The JDK reader replaces a high byte under US-ASCII with U+FFFD
  * and raises no error, and it reports invalid UTF-8 on standard error. Checking here makes both a
  * plain rejected record.
  */
object DblpRecordParser {

  /** The one configuration of the parser's factory. It is a method so that a test can observe this
    * exact configuration with a recording resolver.
    */
  private[hadoop] def newFactory(): XMLInputFactory = {
    val f = XMLInputFactory.newDefaultFactory()
    f.setProperty(XMLInputFactory.SUPPORT_DTD, java.lang.Boolean.FALSE)
    f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, java.lang.Boolean.FALSE)
    f.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "")
    f
  }
}

final class DblpRecordParser {
  private val factory: XMLInputFactory = DblpRecordParser.newFactory()

  private def decodable(bytes: Array[Byte], encoding: DocumentEncoding): Boolean =
    try {
      encoding.charset
        .newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
      true
    } catch { case _: CharacterCodingException => false }

  private def open(bytes: Array[Byte], encoding: DocumentEncoding): XMLStreamReader =
    factory.createXMLStreamReader(new ByteArrayInputStream(bytes), encoding.xmlName)

  private def qualifiedName(reader: XMLStreamReader): String = {
    val prefix = reader.getPrefix
    if (prefix == null || prefix.isEmpty) reader.getLocalName
    else prefix + ":" + reader.getLocalName
  }

  // An attribute in no namespace. `getAttributeValue(null, name)` would also match `x:name`.
  private def attribute(reader: XMLStreamReader, name: String): Option[String] =
    (0 until reader.getAttributeCount).collectFirst {
      case i
          if reader.getAttributeLocalName(i) == name &&
            Option(reader.getAttributePrefix(i)).forall(_.isEmpty) =>
        reader.getAttributeValue(i)
    }

  /** The `key` attribute of the first element, for a reject that has nothing better. The bytes may
    * be a truncated prefix of a record. None when the start tag cannot be read.
    */
  def startTagKey(bytes: Array[Byte], encoding: DocumentEncoding): Option[String] =
    try {
      val reader = open(bytes, encoding)
      try {
        var key: Option[String] = None
        var searching = true
        while (searching && reader.hasNext) {
          if (reader.next() == XMLStreamConstants.START_ELEMENT) {
            key = attribute(reader, "key")
            searching = false
          }
        }
        key
      } finally reader.close()
    } catch { case NonFatal(_) => None }

  /** Parses one whole record. Any parser failure is a [[ParseFailure]]: nothing escapes. */
  def parse(bytes: Array[Byte], encoding: DocumentEncoding): Either[ParseFailure, ParsedRecord] =
    if (!decodable(bytes, encoding)) Left(ParseFailure.Malformed)
    else
      try {
        val reader = open(bytes, encoding)
        try new RecordWalk(reader).run()
        finally reader.close()
      } catch { case NonFatal(_) => Left(ParseFailure.Malformed) }

  private final class RecordWalk(reader: XMLStreamReader) {
    private var tag: String = null
    private var key: Option[String] = None
    private val titles = Vector.newBuilder[String]
    private val years = Vector.newBuilder[String]
    private val authors = Vector.newBuilder[ParsedAuthor]
    private val booktitles = Vector.newBuilder[String]
    private val links = Vector.newBuilder[String]
    private val journals = Vector.newBuilder[String]
    private var editors = 0L
    private var schools = 0L
    private var publishers = 0L
    private var series = 0L
    private var crossrefs = 0L
    private var rels = 0L
    private var unmappedChildren = 0L
    private var unmappedTextRuns = 0L
    private var unmappedAttributes = 0L

    private var depth = 0
    private var child: String = null
    private var childOrcid: Option[String] = None
    private val text = new java.lang.StringBuilder
    private var directText = false

    private def mapped(index: Int): Boolean = {
      val plain = Option(reader.getAttributePrefix(index)).forall(_.isEmpty)
      val name = reader.getAttributeLocalName(index)
      plain && (
        (depth == 1 && name == "key") || (depth == 2 && child == "author" && name == "orcid")
      )
    }

    private def countAttributes(): Unit =
      (0 until reader.getAttributeCount).foreach { index =>
        if (!mapped(index)) unmappedAttributes += 1L
      }

    private def startElement(): Unit = {
      depth += 1
      if (depth == 1) {
        tag = qualifiedName(reader)
        key = attribute(reader, "key")
      } else if (depth == 2) {
        child = qualifiedName(reader)
        childOrcid = if (child == "author") attribute(reader, "orcid") else None
        text.setLength(0)
      }
      countAttributes()
    }

    private def endElement(): Unit = {
      if (depth == 2) {
        val value = text.toString
        // Direct children only (depth 2). An element nested inside one is part of its text, and
        // it is never counted here, mapped or not.
        child match {
          case "title"      => titles += value
          case "year"       => years += value
          case "author"     => authors += ParsedAuthor(value, childOrcid)
          case "booktitle"  => booktitles += value
          case "journal"    => journals += value
          case "ee" | "url" => links += value
          case other        =>
            unmappedChildren += 1L
            other match {
              case "editor"    => editors += 1L
              case "school"    => schools += 1L
              case "publisher" => publishers += 1L
              case "series"    => series += 1L
              case "crossref"  => crossrefs += 1L
              case "rel"       => rels += 1L
              case _           => ()
            }
        }
        child = null
      }
      depth -= 1
    }

    private def characters(): Unit =
      if (depth >= 2) text.append(reader.getText)
      else if (depth == 1) {
        val isBlank = reader.getText.forall(c => c == ' ' || c == '\t' || c == '\n' || c == '\r')
        if (!isBlank && !directText) {
          directText = true
          unmappedTextRuns += 1L
        }
      }

    def run(): Either[ParseFailure, ParsedRecord] = {
      var failure: Option[ParseFailure] = None
      while (failure.isEmpty && reader.hasNext) {
        reader.next() match {
          case XMLStreamConstants.START_ELEMENT =>
            directText = false
            startElement()
          case XMLStreamConstants.END_ELEMENT =>
            directText = false
            endElement()
          case XMLStreamConstants.CHARACTERS | XMLStreamConstants.CDATA |
              XMLStreamConstants.SPACE =>
            characters()
          case XMLStreamConstants.DTD              => failure = Some(ParseFailure.Doctype)
          case XMLStreamConstants.ENTITY_REFERENCE => failure = Some(ParseFailure.Malformed)
          case _                                   => ()
        }
      }
      failure match {
        case Some(value)         => Left(value)
        case None if tag == null => Left(ParseFailure.Malformed)
        case None                =>
          Right(
            ParsedRecord(
              tag,
              key,
              titles.result(),
              years.result(),
              authors.result(),
              booktitles.result(),
              links.result(),
              unmappedChildren,
              unmappedTextRuns,
              unmappedAttributes,
              journals.result(),
              editors,
              schools,
              publishers,
              series,
              crossrefs,
              rels
            )
          )
      }
    }
  }
}
