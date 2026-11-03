package scholarchain.hadoop

import java.io.ByteArrayInputStream
import java.nio.file.{Files, Path}
import javax.xml.XMLConstants
import javax.xml.stream.{XMLInputFactory, XMLStreamException}

import org.scalatest.funsuite.AnyFunSuite

import DblpTestSupport.*

// External references are never opened. A missing file alone cannot show that: the JDK tolerates a
// missing external DTD subset without any error, so a parse that succeeds proves nothing. The
// detector is therefore a recording resolver on the parser's exact factory configuration, and the
// control shows the same resolver firing on an unhardened factory, on both paths. The sentinel path
// does not exist and nothing creates it, so the pipeline tests below also check that it stays so.
class ExternalReferenceSpec extends AnyFunSuite {

  private val sentinel: Path = repositoryRoot
    .resolve("modules/hadoop/target/never-created-sentinel")
    .resolve("sentinel-must-not-be-opened.dtd")
  private val sentinelUri: String = sentinel.toUri.toString

  private def assertUntouched(): Unit = {
    assert(!Files.exists(sentinel), sentinel)
    assert(!Files.exists(sentinel.getParent), sentinel.getParent)
  }

  private val parser = new DblpRecordParser

  private val doctypeSystem = s"""<!DOCTYPE a SYSTEM "$sentinelUri"><a>x</a>"""
  private val externalEntity = s"""<!DOCTYPE a [<!ENTITY ext SYSTEM "$sentinelUri">]><a>&ext;</a>"""

  // The system identifiers a factory asked to resolve while reading a document to its end. The
  // resolver returns an empty stream, so a call opens nothing. A parse error does not matter here.
  private def resolverRequests(factory: XMLInputFactory, xml: String): Vector[String] = {
    val requests = Vector.newBuilder[String]
    factory.setXMLResolver { (_: String, systemId: String, _: String, _: String) =>
      requests += systemId
      new ByteArrayInputStream(Array.emptyByteArray)
    }
    val reader = factory.createXMLStreamReader(new ByteArrayInputStream(utf8(xml)), "UTF-8")
    try {
      while (reader.hasNext) reader.next()
    } catch { case _: XMLStreamException => () }
    requests.result()
  }

  private def unhardenedFactory(): XMLInputFactory = {
    val factory = XMLInputFactory.newDefaultFactory()
    factory.setProperty(XMLInputFactory.SUPPORT_DTD, java.lang.Boolean.TRUE)
    factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, java.lang.Boolean.TRUE)
    factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "all")
    factory
  }

  test("control: an unhardened factory asks for the sentinel on both paths") {
    assertResult(Vector(sentinelUri))(resolverRequests(unhardenedFactory(), doctypeSystem))
    assertResult(Vector(sentinelUri))(resolverRequests(unhardenedFactory(), externalEntity))
    assertUntouched()
  }

  test("control: an unhardened factory with no resolver fails loudly on the entity path") {
    val reader = unhardenedFactory()
      .createXMLStreamReader(new ByteArrayInputStream(utf8(externalEntity)), "UTF-8")
    val thrown = intercept[XMLStreamException] {
      while (reader.hasNext) reader.next()
    }
    assert(thrown.getMessage.contains("sentinel-must-not-be-opened"), thrown.getMessage)
    assertUntouched()
  }

  test("the parser's factory asks for nothing, on either path") {
    assertResult(Vector.empty)(resolverRequests(DblpRecordParser.newFactory(), doctypeSystem))
    assertResult(Vector.empty)(resolverRequests(DblpRecordParser.newFactory(), externalEntity))
    assertUntouched()
  }

  test("the parser opens nothing for a DOCTYPE SYSTEM identifier") {
    val xml = s"""<!DOCTYPE inproceedings SYSTEM "$sentinelUri"><inproceedings/>"""
    assertResult(Left(ParseFailure.Doctype))(parser.parse(utf8(xml), DocumentEncoding.Utf8))
    assertUntouched()
  }

  test("the parser opens nothing for a declared external entity") {
    val xml =
      s"""<!DOCTYPE a [<!ENTITY ext SYSTEM "$sentinelUri">]><a>&ext;</a>"""
    assert(parser.parse(utf8(xml), DocumentEncoding.Utf8).isLeft)
    assertUntouched()
  }

  test("a document DOCTYPE identifier is recorded and never opened") {
    val xml = s"""<!DOCTYPE dblp SYSTEM "$sentinelUri">""" + doc(inproceedings("a/1"))
    val plan = planned(utf8(xml), IngestBounds.framing)
    assertResult(Some(DoctypeIdentifiers("dblp", None, Some(sentinelUri))))(plan.header.doctype)
    val Vector(result) = outcomes(utf8(xml)): @unchecked
    assert(result.isInstanceOf[AcceptedRecord], result)
    assertUntouched()
  }

  test("a document DOCTYPE PUBLIC identifier is recorded and never opened") {
    val xml = s"""<!DOCTYPE dblp PUBLIC "-//SYNTHETIC//" '$sentinelUri' [ ]>""" + doc("")
    assertResult(Some(DoctypeIdentifiers("dblp", Some("-//SYNTHETIC//"), Some(sentinelUri))))(
      planned(utf8(xml), IngestBounds.framing).header.doctype
    )
    assertUntouched()
  }

  test("an external entity in the internal subset refuses the run and is never opened") {
    val xml = s"""<!DOCTYPE dblp [<!ENTITY ext SYSTEM "$sentinelUri">]>""" +
      doc(inproceedings("a/1", "<title>&ext;</title>"))
    planOf(utf8(xml)) match {
      case Left(EntityTableRefused(EntityRefusal.ExternalEntity, _, _, _)) => ()
      case other                                                           => fail(other.toString)
    }
    assertUntouched()
  }

  test("a record-level DOCTYPE is a counted reject, and its identifier is never opened") {
    val body = s"""<!DOCTYPE x SYSTEM "$sentinelUri"><title>T</title>"""
    val reject = rejected(inproceedings("a/1", body))
    assertResult(RejectReason.ForbiddenDoctype)(reject.reason)
    assertResult(Some("a/1"))(reject.key)
    assertUntouched()
  }

  test("a record-level DOCTYPE on an unsupported type is still FORBIDDEN_DOCTYPE") {
    val reject = rejected(record("article", "a/1", """<!DOCTYPE x [<!ENTITY y "z">]>"""))
    assertResult(RejectReason.ForbiddenDoctype)(reject.reason)
    assertUntouched()
  }

  test("a run continues past a record-level DOCTYPE") {
    val bad = inproceedings("a/1", s"""<!DOCTYPE x SYSTEM "$sentinelUri"><title>T</title>""")
    val all = outcomes(utf8(doc(bad + inproceedings("a/2"))))
    assert(all(0).isInstanceOf[RejectedRecord])
    assert(all(1).isInstanceOf[AcceptedRecord])
    assertResult(1L)(totals(all)(DblpCounters.reject(RejectReason.ForbiddenDoctype)))
  }

  test("an undeclared name never reaches an external lookup") {
    val reject = rejected(inproceedings("a/1", "<title>&sentinel;</title>"))
    assertResult(RejectReason.UnresolvedEntity)(reject.reason)
    assertUntouched()
  }
}
