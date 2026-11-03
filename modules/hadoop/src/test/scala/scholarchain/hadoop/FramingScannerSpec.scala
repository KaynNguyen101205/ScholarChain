package scholarchain.hadoop

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.*

// The framing state machine, through the planner and the reader. Each look-alike below would add a
// record or end one early if its state were missing.
class FramingScannerSpec extends AnyFunSuite {

  private val lookAlike = """<inproceedings key="fake/x"><title>F</title></inproceedings>"""
  private val closeLookAlike = "</inproceedings>"

  private def assertRecords(xml: String, expectedKeys: Vector[String]): Vector[FramedRecord] = {
    val records = framed(utf8(xml))
    assertResult(expectedKeys.size, xml)(records.size)
    expectedKeys.zip(records).foreach { case (key, record) =>
      assert(framedText(record).contains(s"""key="$key""""), framedText(record))
    }
    records
  }

  test("offsets and lengths are exact, and a record's bytes run from < to the last >") {
    val first = inproceedings("a/1")
    val second = inproceedings("a/2")
    val xml = "<dblp>\n" + first + "\n" + second + "\n</dblp>"
    val records = framed(utf8(xml))
    assertResult(Vector(7L, 7L + first.length + 1L))(records.map(_.offset))
    assertResult(Vector(first.length.toLong, second.length.toLong))(records.map(_.byteLength))
    assertResult(Vector(first, second))(records.map(framedText))
    assertResult(Vector(Some("inproceedings"), Some("inproceedings")))(records.map(_.tag))
  }

  test("a comment between records hides a record tag") {
    assertRecords(doc(s"<!-- $lookAlike -->\n" + inproceedings("a/1")), Vector("a/1"))
  }

  test("a comment holding dashes and a tag still ends at its own close") {
    assertRecords(doc(s"<!-- - -- $lookAlike --->\n" + inproceedings("a/1")), Vector("a/1"))
  }

  test("a PI between records hides a record tag") {
    assertRecords(doc(s"<?note $lookAlike ?>\n" + inproceedings("a/1")), Vector("a/1"))
  }

  test("a PI with question marks still ends at its own close") {
    assertRecords(doc(s"<?note ? ?? $lookAlike ??>\n" + inproceedings("a/1")), Vector("a/1"))
  }

  test("a comment inside a record hides the close tag") {
    val body = s"<title>T</title><!-- $closeLookAlike $lookAlike -->"
    val Vector(record) = assertRecords(doc(inproceedings("a/1", body)), Vector("a/1"))
    assert(!record.frameMismatch)
  }

  test("CDATA inside a record hides the close tag") {
    val body = s"<title><![CDATA[$closeLookAlike ]] ]>$lookAlike]]></title>"
    val Vector(record) = assertRecords(doc(inproceedings("a/1", body)), Vector("a/1"))
    assert(!record.frameMismatch)
  }

  test("a PI inside a record hides the close tag") {
    val body = s"<title>T</title><?note $closeLookAlike?>"
    val Vector(record) = assertRecords(doc(inproceedings("a/1", body)), Vector("a/1"))
    assert(!record.frameMismatch)
  }

  test("a double-quoted attribute hides a close tag and a greater-than sign") {
    val body = s"""<title note="$closeLookAlike > ' ">T</title>"""
    val Vector(record) = assertRecords(doc(inproceedings("a/1", body)), Vector("a/1"))
    assert(!record.frameMismatch)
  }

  test("a single-quoted attribute hides a close tag and a greater-than sign") {
    val body = s"""<title note='$closeLookAlike > " '>T</title>"""
    val Vector(record) = assertRecords(doc(inproceedings("a/1", body)), Vector("a/1"))
    assert(!record.frameMismatch)
  }

  test("a quoted attribute on the record tag itself hides its close tag") {
    val xml =
      doc(s"""<inproceedings key="a/1" note="$closeLookAlike"><title>T</title></inproceedings>""")
    assertRecords(xml, Vector("a/1"))
  }

  test("a DOCTYPE hides a tag in its literal, comment, PI and declaration") {
    val prolog =
      s"""<!DOCTYPE dblp SYSTEM 'a>$lookAlike' [
         |<!-- $lookAlike ]> -->
         |<?note $lookAlike ]> ?>
         |<!ENTITY okay "]>">
         |<!ELEMENT e (#PCDATA)>
         |]>
         |""".stripMargin
    val xml = prolog + doc(inproceedings("a/1"))
    assertRecords(xml, Vector("a/1"))
  }

  test("a DOCTYPE with no internal subset ends at its own close") {
    val xml = """<!DOCTYPE dblp PUBLIC "-//x>//" "a>b">""" + doc(inproceedings("a/1"))
    assertRecords(xml, Vector("a/1"))
  }

  test("a comment and a PI in the prolog do not open the root") {
    val xml = s"<!-- <wrong> --><?note <wrong> ?>" + doc(inproceedings("a/1"))
    assertResult(Some("dblp"))(planned(utf8(xml)).header.rootName)
  }

  test("an end tag that does not match the stack top marks the record") {
    val Vector(record) = framed(utf8(doc(inproceedings("a/1", "<title>T</wrong></title>"))))
    assert(record.frameMismatch)
  }

  test("the record's own end tag closes it whatever the stack holds, and marks it") {
    val body = "<title>open<sub>deeper"
    val records = framed(utf8(doc(inproceedings("a/1", body) + inproceedings("a/2"))))
    assertResult(2)(records.size)
    assert(records(0).frameMismatch)
    assert(!records(1).frameMismatch)
  }

  test("a less-than sign that opens nothing marks the record, and framing continues") {
    val records = framed(utf8(doc(inproceedings("a/1", "<title>1 < 2</title>"))))
    assertResult(1)(records.size)
    assert(records.head.frameMismatch)
  }

  test("markup in a record that opens nothing marks the record") {
    Vector("<!WRONG x>", "<![WRONG[x]]>", "<!-x>", "<!DOCTYPEX>").foreach { markup =>
      val Vector(record) = framed(utf8(doc(inproceedings("a/1", markup))))
      assert(record.frameMismatch, markup)
    }
  }

  test("self-closing tags open nothing, on a child and on a record") {
    val xml = doc(inproceedings("a/1", """<ee a="b"/><br/>""") + """<www key="w"/>""")
    val records = framed(utf8(xml))
    assertResult(Vector(false, false))(records.map(_.frameMismatch))
    assertResult(Vector(Some("inproceedings"), Some("www")))(records.map(_.tag))
  }

  test("a self-closing root is a document with no records") {
    val plan = planned(utf8("<dblp/>\n"))
    assertResult(0L)(plan.recordCount)
    assertResult(Vector.empty)(plan.ranges)
  }

  test("an empty root is a document with no records") {
    assertResult(Vector.empty)(framed(utf8("<dblp></dblp>")))
  }

  test("whitespace, comments and PIs may follow the root") {
    val xml = doc(inproceedings("a/1")) + " <!-- c --> <?p q?> \n"
    assertResult(1)(framed(utf8(xml)).size)
  }

  test("a record-level DOCTYPE is marked by the scanner and framing continues") {
    val body = """<!DOCTYPE x [<!ENTITY y "</inproceedings>">]><title>T</title>"""
    val Vector(record) = framed(utf8(doc(inproceedings("a/1", body))))
    assert(record.forbiddenDoctype)
    assert(!record.frameMismatch)
  }

  test("every chunk boundary gives the same records") {
    val body = "<title>A<![CDATA[</inproceedings>]]><!-- </inproceedings> --></title>"
    val bytes = utf8(doc(inproceedings("a/1", body) + inproceedings("a/2")))
    val plan = planned(bytes)
    val whole = readRange(bytes, plan, plan.ranges.head)
    val reader = new FramedRecordReader(
      new OneByteAtATime(bytes),
      0L,
      plan.header,
      plan.ranges.head,
      limits,
      -1L
    )
    val single = readAll(reader)
    assertResult(whole.map(_.sha256))(single.map(_.sha256))
    assertResult(whole.map(_.offset))(single.map(_.offset))
    val plannedSingly = FramingPlanner
      .plan(plainInput(new OneByteAtATime(bytes)), limits, entityLimits, 1L << 30, None)
      .fold(r => fail(r.toString), identity)
    assertResult(plan.ranges)(plannedSingly.ranges)
  }

  // ---- run-level failures ------------------------------------------------------------------------

  private def assertFailed(
      xml: String,
      reason: FramingReason,
      offset: Long,
      framing: FramingLimits = limits
  ): Unit =
    assertResult(reason, xml) {
      refusalOf(utf8(xml), framing) match {
        case FramingFailed(found, at, _) =>
          assertResult(offset, xml)(at)
          found
        case other => fail("not a framing failure: " + other)
      }
    }

  test("DOCUMENT_TRUNCATED: EOF inside a record") {
    val xml = "<dblp><inproceedings key=\"a\"><title>T</title>"
    assertFailed(xml, FramingReason.DocumentTruncated, xml.length.toLong)
  }

  test("DOCUMENT_TRUNCATED: EOF inside a comment, CDATA, a PI and a tag") {
    Vector(
      "<dblp><!-- open",
      "<dblp><!-",
      """<dblp><a key="x"><![CDATA[ open""",
      """<dblp><a key="x"><![CD""",
      "<dblp><?note open",
      "<dblp><a key",
      """<dblp><a key="open""",
      "<dblp><a /",
      "<dblp><a></a",
      "<dblp><",
      "<dblp></db"
    ).foreach(xml => assertFailed(xml, FramingReason.DocumentTruncated, xml.length.toLong))
  }

  test("DOCUMENT_TRUNCATED: EOF inside the prolog") {
    Vector(
      "<?xml version=\"1.0\"",
      "<!-- open",
      "<!DOCTYPE dblp",
      "<!DOCTYPE dblp [ <!ENTITY a \"b",
      "<!DOCTYPE dblp [",
      "<!DOCTYPE dblp []",
      "<dbl",
      "<"
    ).foreach(xml => assertFailed(xml, FramingReason.DocumentTruncated, xml.length.toLong))
  }

  test("DOCUMENT_TRUNCATED: EOF with the root open between records") {
    val xml = "<dblp>" + inproceedings("a/1") + "\n"
    assertFailed(xml, FramingReason.DocumentTruncated, xml.length.toLong)
    assertFailed("<dblp>", FramingReason.DocumentTruncated, 6L)
  }

  test("TOP_LEVEL_TEXT: text directly in the root, with its offset") {
    val before = "<dblp>" + inproceedings("a/1") + "\n  "
    assertFailed(before + "stray", FramingReason.TopLevelText, before.length.toLong)
  }

  test("TOP_LEVEL_TEXT: CDATA, a DOCTYPE, junk markup and a stray end tag directly in the root") {
    Vector("<![CDATA[x]]>", "<!DOCTYPE x>", "<!WRONG>", "< a", "</wrong>", "</dblp x>").foreach {
      junk =>
        assertFailed("<dblp>" + junk + "</dblp>", FramingReason.TopLevelText, 6L)
    }
  }

  test("a well-formed child with the record's own name fails the run, never a guess") {
    val xml = doc(inproceedings("a/1", "<inproceedings>x</inproceedings>"))
    assert(refusalOf(utf8(xml)).isInstanceOf[FramingFailed], xml)
  }

  test("CONTENT_AFTER_ROOT: an element, text, or other markup after the root closes") {
    Vector("<a/>", "x", "</dblp>", "<![CDATA[x]]>", "<!DOCTYPE d>").foreach { tail =>
      assertFailed("<dblp></dblp>" + tail, FramingReason.ContentAfterRoot, 13L)
    }
  }

  test("NO_ROOT: an input with no root element") {
    assertFailed("", FramingReason.NoRoot, 0L)
    assertFailed("   \n", FramingReason.NoRoot, 4L)
    assertFailed("<?xml version=\"1.0\"?>\n<!-- c -->\n", FramingReason.NoRoot, 33L)
    assertFailed("<!-- c --><?p q?>", FramingReason.NoRoot, 17L)
  }

  test("NO_ROOT: something that cannot start a root") {
    assertFailed("garbage<dblp></dblp>", FramingReason.NoRoot, 0L)
    assertFailed("</dblp>", FramingReason.NoRoot, 0L)
    assertFailed("<!WRONG>", FramingReason.NoRoot, 0L)
    assertFailed("<![CDATA[x]]>", FramingReason.NoRoot, 0L)
  }

  test("RESYNC_LIMIT_EXCEEDED: no close tag within maxRecordBytes + maxResyncBytes") {
    val framing = limits.copy(maxRecordBytes = 16, maxResyncBytes = 32L)
    val head = "<dblp>" + """<inproceedings key="k">"""
    assertFailed(head + ("x" * 200), FramingReason.ResyncLimitExceeded, 6L + 48L, framing)
  }

  test("a close tag on the last byte of the window is proven, and one byte more is not") {
    val close = "</a>"
    val framing = limits.copy(maxRecordBytes = 16, maxResyncBytes = 16L)
    val atLimit = "<a>" + ("x" * (32 - 3 - close.length)) + close
    assertResult(32)(atLimit.length)
    val Vector(record) = framed(utf8(doc(atLimit)), framing)
    assertResult(32L)(record.byteLength)
    assert(record.oversize)
    val past = "<a>" + ("x" * (33 - 3 - close.length)) + close
    val xml = doc(past)
    assertFailed(xml, FramingReason.ResyncLimitExceeded, 7L + 32L, framing)
  }

  test("DEPTH_LIMIT_EXCEEDED: a stack above maxXmlDepth, counting the record element") {
    val framing = limits.copy(maxXmlDepth = 3)
    val within = doc("<a><b><c/><c>x</c></b></a>")
    assert(framed(utf8(within), framing).head.frameMismatch == false)
    val xml = "<dblp><a><b><c><d>"
    assertFailed(xml, FramingReason.DepthLimitExceeded, 15L, framing)
  }

  test("PROLOG_LIMIT_EXCEEDED: a prolog above maxPrologBytes, root start tag included") {
    val framing = limits.copy(maxPrologBytes = 32)
    assertFailed("<!-- " + ("x" * 100), FramingReason.PrologLimitExceeded, 32L, framing)
    assertFailed("<dblp a=\"" + ("x" * 100), FramingReason.PrologLimitExceeded, 32L, framing)
    val fits = "<dblp a=\"" + ("x" * 21) + "\">"
    assertResult(32)(fits.length)
    assert(planOf(utf8(fits + "</dblp>"), framing).isRight)
  }

  test("a scanner stays failed, and its first refusal stands") {
    val scanner = FramingScanner.forDocument(limits, -1L)
    assertResult(FramingSignal.Failed)(scanner.step('x'.toByte))
    val first = scanner.refusal
    assertResult(FramingSignal.Failed)(scanner.step('<'.toByte))
    assertResult(first)(scanner.refusal)
    assertResult(first)(scanner.finish())
  }

  // ---- encoding ----------------------------------------------------------------------------------

  private def encodingOf(bytes: Array[Byte]): DocumentEncoding = planned(bytes).header.encoding

  test("an absent declaration, or one with no encoding, means UTF-8") {
    assertResult(DocumentEncoding.Utf8)(encodingOf(utf8("<dblp/>")))
    assertResult(DocumentEncoding.Utf8)(encodingOf(utf8("<?xml version='1.0'?><dblp/>")))
  }

  test("each allowed encoding is read, without regard to ASCII case") {
    Vector(
      "UTF-8" -> DocumentEncoding.Utf8,
      "utf-8" -> DocumentEncoding.Utf8,
      "ISO-8859-1" -> DocumentEncoding.Iso88591,
      "iso-8859-1" -> DocumentEncoding.Iso88591,
      "US-ASCII" -> DocumentEncoding.UsAscii
    ).foreach { case (name, expected) =>
      val xml = s"""<?xml version="1.0" encoding="$name" standalone="yes"?><dblp/>"""
      val header = planned(utf8(xml)).header
      assertResult(expected, name)(header.encoding)
      assertResult(Some(name), name)(header.declaredEncoding)
    }
  }

  test("a UTF-8 byte order mark is skipped, and offsets still count it") {
    val body = "<dblp><a/></dblp>"
    val bytes = Array(0xef.toByte, 0xbb.toByte, 0xbf.toByte) ++ utf8(body)
    val plan = planned(bytes)
    assert(plan.header.bomPresent)
    assertResult(9L)(framed(bytes).head.offset)
    val declared = Array(0xef.toByte, 0xbb.toByte, 0xbf.toByte) ++
      utf8("<?xml version='1.0' encoding='UTF-8'?>" + body)
    assertResult(DocumentEncoding.Utf8)(encodingOf(declared))
  }

  private def assertUnsupportedEncoding(bytes: Array[Byte]): Unit =
    refusalOf(bytes) match {
      case UnsupportedEncoding(_, _) => ()
      case other                     => fail("not UNSUPPORTED_ENCODING: " + other)
    }

  test("UNSUPPORTED_ENCODING: any other declared encoding, and any alias") {
    Vector("UTF-16", "windows-1252", "latin1", "ASCII", "UTF8", "").foreach { name =>
      assertUnsupportedEncoding(utf8(s"""<?xml version="1.0" encoding="$name"?><dblp/>"""))
    }
  }

  test("UNSUPPORTED_ENCODING: UTF-16 and UTF-32 input, with and without a byte order mark") {
    val body = "<dblp/>"
    assertUnsupportedEncoding(Array(0xff.toByte, 0xfe.toByte) ++ body.getBytes("UTF-16LE"))
    assertUnsupportedEncoding(Array(0xfe.toByte, 0xff.toByte) ++ body.getBytes("UTF-16BE"))
    assertUnsupportedEncoding(body.getBytes("UTF-16LE"))
    assertUnsupportedEncoding(body.getBytes("UTF-16BE"))
  }

  test("UNSUPPORTED_ENCODING: a declaration that is late, unreadable, or against the mark") {
    assertUnsupportedEncoding(utf8("""  <?xml version="1.0" encoding="UTF-8"?><dblp/>"""))
    assertUnsupportedEncoding(utf8("""<!-- c --><?xml version="1.0"?><dblp/>"""))
    assertUnsupportedEncoding(utf8("""<?xml encoding="UTF-8"?><dblp/>"""))
    assertUnsupportedEncoding(utf8("""<?XML version="1.0"?><dblp/>"""))
    assertUnsupportedEncoding(
      Array(0xef.toByte, 0xbb.toByte, 0xbf.toByte) ++
        utf8("""<?xml version="1.0" encoding="ISO-8859-1"?><dblp/>""")
    )
  }

  test("a PI whose target only starts with xml is not a declaration") {
    val xml = """<?xml-stylesheet href="s"?><dblp/>"""
    assertResult(DocumentEncoding.Utf8)(encodingOf(utf8(xml)))
  }

  test("a partial byte order mark is not a root, and one cut short is truncation") {
    refusalOf(Array(0xef.toByte, 0x20.toByte)) match {
      case FramingFailed(FramingReason.NoRoot, 1L, _) => ()
      case other                                      => fail(other.toString)
    }
    refusalOf(Array(0xef.toByte, 0xbb.toByte, 0x20.toByte)) match {
      case FramingFailed(FramingReason.NoRoot, 2L, _) => ()
      case other                                      => fail(other.toString)
    }
    refusalOf(Array(0xef.toByte)) match {
      case FramingFailed(FramingReason.DocumentTruncated, 1L, _) => ()
      case other                                                 => fail(other.toString)
    }
  }

  test("an ISO-8859-1 tag name and an unusual root name are read in the document's encoding") {
    val xml = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><résumé><café/></résumé>"
    val bytes = xml.getBytes(StandardCharsets.ISO_8859_1)
    val plan = planned(bytes)
    assertResult(Some("résumé"))(plan.header.rootName)
    assertResult(Vector(Some("café")))(framed(bytes).map(_.tag))
  }

  test("two long names that differ only past the kept head still mismatch") {
    val shared = "n" * 400
    val body = s"<${shared}a>x</${shared}b>"
    val Vector(record) = framed(utf8(doc(inproceedings("a/1", body))), limits)
    assert(record.frameMismatch)
    val same = s"<${shared}a>x</${shared}a>"
    val Vector(clean) = framed(utf8(doc(inproceedings("a/1", same))), limits)
    assert(!clean.frameMismatch)
  }

  test("a record name too long to keep has no tag, and still closes on its own name") {
    val name = "n" * 300
    val Vector(record) = framed(utf8(doc(s"<$name>x</$name>")))
    assertResult(None)(record.tag)
    assert(!record.frameMismatch)
  }
}
