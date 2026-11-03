package scholarchain.hadoop

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.WorkRecord

import DblpTestSupport.*

// The per-record parser, and what it hands to field assembly.
class DblpRecordParserSpec extends AnyFunSuite {

  private val parser = new DblpRecordParser

  private def parse(xml: String): ParsedRecord =
    parser.parse(utf8(xml), DocumentEncoding.Utf8).fold(f => fail(f.toString), identity)

  test("each child reaches its own field, in document order") {
    val parsed = parse(
      """<inproceedings key="k/1">
        |<author orcid="o-1">A</author><author>B</author>
        |<title>T</title><year>2001</year><booktitle>V</booktitle>
        |<ee>e1</ee><url>u1</url><ee>e2</ee><pages>1-2</pages><note>n</note>
        |</inproceedings>""".stripMargin
    )
    assertResult("inproceedings")(parsed.tag)
    assertResult(Some("k/1"))(parsed.key)
    assertResult(Vector("T"))(parsed.titles)
    assertResult(Vector("2001"))(parsed.years)
    assertResult(Vector(ParsedAuthor("A", Some("o-1")), ParsedAuthor("B", None)))(parsed.authors)
    assertResult(Vector("V"))(parsed.booktitles)
    assertResult(Vector("e1", "u1", "e2"))(parsed.links)
    assertResult(2L)(parsed.unmappedChildren)
  }

  test("nested elements, comments, PIs and CDATA all feed one value") {
    val parsed = parse(
      "<i><title>a<sub>2<b>x</b></sub> b<!-- c --><?p q?><![CDATA[<d>]]>&amp;&#233;</title></i>"
    )
    assertResult(Vector("a2x b<d>&é"))(parsed.titles)
    assertResult(0L)(parsed.unmappedChildren)
  }

  test("text is exact: leading, trailing and internal whitespace stay") {
    assertResult(Vector("  a\n\tb  "))(parse("<i><title>  a\n\tb  </title></i>").titles)
    assertResult(Vector(ParsedAuthor(" A  B ", None)))(
      parse("<i><author> A  B </author></i>").authors
    )
  }

  test("a namespaced child or attribute is not mistaken for the plain name") {
    val parsed = parse(
      """<i key="k" xmlns:x="urn:x"><x:title>no</x:title><author x:orcid="no">A</author></i>"""
    )
    assertResult(Vector.empty)(parsed.titles)
    assertResult(1L)(parsed.unmappedChildren)
    assertResult(Vector(ParsedAuthor("A", None)))(parsed.authors)
    val noKey = parse("""<i x:key="no" xmlns:x="urn:x"/>""")
    assertResult(None)(noKey.key)
  }

  test("character data directly in the record is counted as runs, and whitespace is not") {
    assertResult(0L)(parse("<i>\n  <a/>\n</i>").unmappedTextRuns)
    assertResult(2L)(parse("<i>one<a/>two</i>").unmappedTextRuns)
  }

  test("malformed bytes are a failure, never an exception") {
    Vector(
      "<a>",
      "<a></b>",
      "<a>x & y</a>",
      "<a>&nope;</a>",
      "<a>&#0;</a>",
      "<a b='1' b='2'/>",
      "<a><?xml version='1.0'?></a>",
      """<a k="<"/>""",
      "<a/><b/>",
      "",
      "text"
    ).foreach { xml =>
      assertResult(Left(ParseFailure.Malformed), xml)(
        parser.parse(utf8(xml), DocumentEncoding.Utf8)
      )
    }
  }

  test("a DOCTYPE reaching the parser is a failure of its own") {
    assertResult(Left(ParseFailure.Doctype))(
      parser.parse(utf8("<!DOCTYPE a><a/>"), DocumentEncoding.Utf8)
    )
  }

  test("a high byte under US-ASCII is rejected, not replaced with U+FFFD") {
    val bytes = utf8("<a>") ++ Array(0xe9.toByte) ++ utf8("</a>")
    assertResult(Left(ParseFailure.Malformed))(parser.parse(bytes, DocumentEncoding.UsAscii))
  }

  test("invalid UTF-8 is rejected") {
    val bytes = utf8("<a>") ++ Array(0xe9.toByte) ++ utf8("</a>")
    assertResult(Left(ParseFailure.Malformed))(parser.parse(bytes, DocumentEncoding.Utf8))
  }

  test("the same high byte is a character under ISO-8859-1") {
    val bytes = utf8("<i><title>") ++ Array(0xe9.toByte) ++ utf8("</title></i>")
    assertResult(Right(Vector("é")))(
      parser.parse(bytes, DocumentEncoding.Iso88591).map(_.titles)
    )
  }

  test("a key is read from a prefix that is cut off mid-record") {
    val text = """<inproceedings key="k/1" other="x"><title>unfinished"""
    assertResult(Some("k/1"))(parser.startTagKey(utf8(text), DocumentEncoding.Utf8))
    assertResult(None)(parser.startTagKey(utf8("<a><b key='x'/></a>"), DocumentEncoding.Utf8))
    assertResult(None)(parser.startTagKey(utf8("""<a key="unfinished"""), DocumentEncoding.Utf8))
    assertResult(None)(parser.startTagKey(Array.empty, DocumentEncoding.Utf8))
  }

  test("a whole ISO-8859-1 document gives the same work as the UTF-8 one") {
    val title = "Café über ñ"
    val author = "André Müller"
    val body = inproceedings("k/1", s"<author>$author</author><title>$title</title>")
    val latin = ("<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>" + doc(body))
      .getBytes(StandardCharsets.ISO_8859_1)
    val unicode = utf8("<?xml version=\"1.0\" encoding=\"UTF-8\"?>" + doc(body))
    val Vector(AcceptedRecord(a, _, _)) = outcomes(latin): @unchecked
    val Vector(AcceptedRecord(b, _, _)) = outcomes(unicode): @unchecked
    assertResult(title)(a.title)
    assertResult(author)(a.authors.head.rawName)
    assertResult(WorkRecord.write(a))(WorkRecord.write(b))
  }

  test("a US-ASCII document is read, and a high byte in one record rejects only that record") {
    val head = utf8("<?xml version=\"1.0\" encoding=\"US-ASCII\"?><dblp>" + inproceedings("k/1"))
    val bad = utf8("""<inproceedings key="k/2"><title>""") ++ Array(0xe9.toByte) ++
      utf8("</title></inproceedings></dblp>")
    val Vector(first, second) = outcomes(head ++ bad): @unchecked
    assert(first.isInstanceOf[AcceptedRecord], first)
    second match {
      case RejectedRecord(reject, _) => assertResult(RejectReason.MalformedXml)(reject.reason)
      case other                     => fail(other.toString)
    }
  }
}
