package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.WorkRecord
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

// Coverage item 1, framing, on real jobs through DblpPipeline.run.
//
// Specification: design section 3 (ownership, scanner states, structure, run-level framing
// failures, oversize), section 5 (R1), and the fail-closed mappings of report 03 items 7, 8 and 10
// accepted by addendum 1. Every count below is written by hand from the documents built here.
class DblpFramingAdversarialSpec extends AnyFunSuite {

  private def rejects(run: Run): Vector[RejectRecord] =
    published(run, JobNames.Extract, ExtractOutputs.Rejects).map { line =>
      RejectRecord.read(line).fold(e => fail(s"unreadable reject $e: $line"), identity)
    }

  private def works(run: Run): Vector[WorkRecord] =
    published(run, JobNames.Extract, ExtractOutputs.Works).map { line =>
      WorkRecord.read(line).fold(e => fail(s"unreadable work $e: $line"), identity)
    }

  private def byteOffset(text: String, part: String): Long = {
    val at = text.indexOf(part)
    assert(at >= 0, part)
    assert(text.indexOf(part, at + 1) < 0, s"not unique: $part")
    text.substring(0, at).getBytes(StandardCharsets.UTF_8).length.toLong
  }

  private def assertRefusedBeforeAnyJob(run: Run, reason: FramingReason): Unit = {
    assertResult(RunOutcome.Refused, run.describe)(run.outcome)
    assertResult(2)(run.outcome.exitCode)
    run.result.refusal match {
      case Some(FramingFailed(r, offset, _)) =>
        assertResult(reason, run.describe)(r)
        assert(offset >= 0L && offset <= Files.size(run.input), offset)
      case other => fail(s"expected FRAMING_FAILED $reason, got $other; ${run.describe}")
    }
    assertResult(Vector.empty, "no job may exist after a framing refusal")(run.result.jobs)
    assert(!Files.exists(run.outputDir(JobNames.Extract).resolve(PublicationLayout.SuccessMarker)))
    assert(!run.result.pairsPublished)
    assert(publishedPairs(run).isLeft)
  }

  private val good1 = inproceedings("frame/good/1", Seq("Good One"), "Good Work One")
  private val good2 = inproceedings("frame/good/2", Seq("Good Two"), "Good Work Two")

  test("a document cut inside any construct is refused as DOCUMENT_TRUNCATED, before any job") {
    val head = XmlDeclaration + "<dblp>\n"
    val cases = Vector(
      "mid-record" -> (head + good1 + "\n<inproceedings key=\"frame/t/1\"><title>half"),
      "comment" -> (head + good1 + "\n<!-- this comment never closes"),
      "cdata" -> (head + "<inproceedings key=\"frame/t/2\"><title><![CDATA[never closed"),
      "pi" -> (head + good1 + "\n<?adv this instruction never closes"),
      "start tag" -> (head + "<inproceedings key=\"frame/t/3\""),
      "quoted attribute" -> (head + "<inproceedings key=\"frame/t/4 never closed"),
      "root left open" -> (head + good1 + "\n" + good2 + "\n"),
      "doctype subset" -> (XmlDeclaration + "<!DOCTYPE dblp [\n<!ENTITY adv \"x\">\n"),
      "root start tag" -> (XmlDeclaration + "<dblp release=\"never closed")
    )
    cases.foreach { case (name, text) =>
      withClue(name + ": ") {
        assertRefusedBeforeAnyJob(runBytes("trunc", utf8(text)), FramingReason.DocumentTruncated)
      }
    }
  }

  test("input that never opens a root is refused as NO_ROOT") {
    val cases = Vector(
      "empty" -> "",
      "whitespace" -> " \n\t\n",
      "declaration and comment only" -> (XmlDeclaration + "<!-- no root follows -->\n"),
      "text before the root" -> (XmlDeclaration + "stray<dblp>\n" + good1 + "\n</dblp>\n")
    )
    cases.foreach { case (name, text) =>
      withClue(name + ": ") {
        assertRefusedBeforeAnyJob(runBytes("noroot", utf8(text)), FramingReason.NoRoot)
      }
    }
  }

  test("non-whitespace content directly in the root is refused as TOP_LEVEL_TEXT") {
    val cases = Vector(
      "text between records" -> documentText(Seq(good1, "junk", good2)),
      "text right after the root start" -> (XmlDeclaration + "<dblp>x\n" + good1 + "\n</dblp>\n"),
      "text before the root end" -> (XmlDeclaration + "<dblp>\n" + good1 + "\ntail</dblp>\n"),
      // U+00A0 is not XML white space (production S is #x20, #x9, #xD, #xA only).
      "no-break space" -> documentText(Seq(good1, " ", good2)),
      "cdata in the root" -> documentText(Seq(good1, "<![CDATA[x]]>", good2)),
      "stray end tag" -> documentText(Seq(good1, "</foo>", good2)),
      "entity reference in the root" -> documentText(Seq(good1, "&amp;", good2)),
      "doctype in the root" -> documentText(Seq(good1, "<!DOCTYPE x>", good2)),
      // Report 03 item 10: a nested child with the record's own name ends the record early, and
      // the stray close tag lands in the root. Loud failure, not a guess.
      "nested child with the record's own name" -> documentText(
        Seq(
          "<inproceedings key=\"frame/n/1\"><title>outer</title>" +
            "<inproceedings key=\"frame/n/2\"><title>inner</title></inproceedings>" +
            "</inproceedings>"
        )
      )
    )
    cases.foreach { case (name, text) =>
      withClue(name + ": ") {
        assertRefusedBeforeAnyJob(runBytes("roottext", utf8(text)), FramingReason.TopLevelText)
      }
    }
  }

  test("an element or text after the root closes is refused as CONTENT_AFTER_ROOT") {
    val body = documentText(Seq(good1))
    val cases = Vector(
      "element after the root" -> (body + inproceedings("frame/after/1") + "\n"),
      "text after the root" -> (body + "trailing text\n"),
      "second root" -> (body + "<dblp>\n</dblp>\n")
    )
    cases.foreach { case (name, text) =>
      withClue(name + ": ") {
        assertRefusedBeforeAnyJob(runBytes("after", utf8(text)), FramingReason.ContentAfterRoot)
      }
    }
  }

  test("XML white space between and after records is accepted") {
    val text = XmlDeclaration + "<dblp> \t\r\n" + good1 + "\r\n\t " + good2 + "\n\n</dblp>\n \n"
    val run = runBytes("whitespace", utf8(text))
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult(2L)(run.extract(DblpCounters.Input))
    assertResult(Set("frame/good/1", "frame/good/2"))(works(run).map(_.sourceRecordId).toSet)
  }

  test(
    "a malformed record is a counted MALFORMED_XML reject at its own offset; the run continues"
  ) {
    val bad = Vector(
      "<inproceedings key=\"frame/m/1\"><author>X</title><title>T</title></inproceedings>",
      "<inproceedings key=\"frame/m/2\"><title>T<author>X</author></inproceedings>",
      "<inproceedings key=\"frame/m/3\"><title>a & b</title></inproceedings>",
      "<inproceedings key=frame-m-4><title>T</title></inproceedings>",
      // A raw '<' inside a quoted attribute: one record to the scanner, ill-formed to a parser.
      "<inproceedings key=\"frame/m/5\" note=\"a<b\"><title>T</title></inproceedings>"
    )
    val text = documentText(Seq(good1) ++ bad ++ Seq(good2))
    // One more record with a byte that is not UTF-8, spliced in as raw bytes.
    val marker = "@@INVALID@@"
    val invalidRecord =
      "<inproceedings key=\"frame/m/6\"><title>" + marker + "</title></inproceedings>"
    val withInvalid = text.replace("</dblp>", invalidRecord + "\n</dblp>")
    val markerBytes = utf8(marker)
    val raw = utf8(withInvalid)
    val at = indexOfBytes(raw, markerBytes)
    val bytes = raw.take(at) ++ Array(0xff.toByte) ++ raw.drop(at + markerBytes.length)

    val run = runBytes("malformed", bytes)
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult(8L)(run.extract(DblpCounters.Input))
    assertResult(2L)(run.extract(DblpCounters.Accepted))
    assertResult(6L)(run.extract(DblpCounters.Rejected))
    assertResult(6L)(run.extract(DblpCounters.reject(RejectReason.MalformedXml)))

    val found = rejects(run)
    assertResult(Vector.fill(6)(RejectReason.MalformedXml))(found.map(_.reason))
    assert(found.forall(_.offsetBasis == OffsetBasis.FileByte))
    // Hand computation: each record's first byte, its full length, and its SHA-256.
    val expected = bad.map { r =>
      (byteOffset(withInvalid, r), utf8(r).length.toLong, "sha256:" + sha256Hex(utf8(r)))
    } :+ {
      val start = byteOffset(withInvalid, invalidRecord)
      val recordBytes = bytes.slice(start.toInt, start.toInt + utf8(invalidRecord).length - 10)
      (start, recordBytes.length.toLong, "sha256:" + sha256Hex(recordBytes))
    }
    assertResult(expected.sortBy(_._1))(
      found.map(r => (r.offset, r.byteLength, r.sha256)).sortBy(_._1)
    )
    assert(found.forall(_.excerpt.length <= PipelineBounds.design.records.maxRejectExcerptBytes))
    assertResult(Set("frame/good/1", "frame/good/2"))(works(run).map(_.sourceRecordId).toSet)
  }

  private def indexOfBytes(haystack: Array[Byte], needle: Array[Byte]): Int =
    haystack.indices.find(i => haystack.slice(i, i + needle.length).sameElements(needle)).get

  test(
    "look-alike record tags in comments, CDATA, PIs, quoted attributes and the DOCTYPE are not records"
  ) {
    val systemId = "look<inproceedings key='fake/doctype'>.dtd"
    val prolog = XmlDeclaration +
      "<!DOCTYPE dblp SYSTEM \"" + systemId + "\" [\n" +
      "<!-- <inproceedings key=\"fake/subset-comment\"><title>F</title></inproceedings> -->\n" +
      "<?adv <inproceedings key=\"fake/subset-pi\"> ?>\n" +
      "<!ATTLIST inproceedings mdate CDATA \"a>b/>c\">\n" +
      "<!ENTITY advword \"word\">\n" +
      "]>\n"
    val cdataTitle = "a</inproceedings><inproceedings key=\"fake/in-cdata\">b"
    val records = Seq(
      "<!-- <inproceedings key=\"fake/between\"><title>F</title></inproceedings> -->",
      "<?adv <inproceedings key=\"fake/between-pi\"><title>F</title></inproceedings> ?>",
      "<inproceedings key=\"frame/r/1\"><!-- </inproceedings><inproceedings key=\"fake/in-comment\"> -->" +
        "<author>Look One</author><title>Look One</title></inproceedings>",
      "<inproceedings key=\"frame/r/2\"><author>Look Two</author><title><![CDATA[" + cdataTitle +
        "]]></title></inproceedings>",
      "<inproceedings key=\"frame/r/3\" note=\"x/>y>\"><author>Look Three</author>" +
        "<title>Look Three</title></inproceedings>",
      "<inproceedings key=\"frame/r/4\"><author>Look Four</author><?adv </inproceedings> ?>" +
        "<title>Look &advword; Four</title></inproceedings>"
    )
    val run = runBytes("lookalike", utf8(documentText(records, prolog)), splitBytes = 32L)
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult(4L)(run.extract(DblpCounters.Input))
    assertResult(4L)(run.extract(DblpCounters.Accepted))
    assertResult(0L)(run.extract(DblpCounters.Rejected))
    val byKey = works(run).map(w => w.sourceRecordId -> w).toMap
    assertResult(Set("frame/r/1", "frame/r/2", "frame/r/3", "frame/r/4"))(byKey.keySet)
    assertResult("Look One")(byKey("frame/r/1").title)
    assertResult(cdataTitle)(byKey("frame/r/2").title)
    assertResult("Look word Four")(byKey("frame/r/4").title)
    // `note` on frame/r/3 is the only attribute other than `key` and `orcid`.
    assertResult(1L)(run.extract(DblpCounters.UnmappedAttribute))
    // Design section 4: the identifier is recorded in the manifest and never opened.
    assertResult(Some(systemId))(str(manifest(run), "doctypeSystemId"))
  }

  test("unknown top-level elements are counted UNKNOWN_TOP_LEVEL_ELEMENT rejects with their tags") {
    val records = Seq(
      good1,
      "<foo key=\"frame/u/1\"><title>x</title></foo>",
      "<Inproceedings key=\"frame/u/2\"><title>x</title></Inproceedings>",
      "<bar/>",
      "<ns:inproceedings xmlns:ns=\"urn:adv\" key=\"frame/u/3\"><title>x</title></ns:inproceedings>",
      "<inproceedings key=\"frame/u/4\"/>"
    )
    val run = runBytes("unknown", utf8(documentText(records)))
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult(6L)(run.extract(DblpCounters.Input))
    assertResult(1L)(run.extract(DblpCounters.Accepted))
    assertResult(5L)(run.extract(DblpCounters.Rejected))
    assertResult(4L)(run.extract(DblpCounters.reject(RejectReason.UnknownTopLevelElement)))
    assertResult(1L)(run.extract(DblpCounters.reject(RejectReason.MissingTitle)))
    val unknown = rejects(run).filter(_.reason == RejectReason.UnknownTopLevelElement)
    assertResult(Vector("Inproceedings", "bar", "foo", "ns:inproceedings"))(
      unknown.flatMap(_.tag).sorted
    )
    // No counter name comes from input: an unknown tag has no RECORD_TYPE_ counter of its own.
    val names = run.report(JobNames.Extract).get.counters.values.flatMap(_.keys).toSet
    assert(
      !names.exists(n => n.startsWith("RECORD_TYPE_") && n != "RECORD_TYPE_inproceedings"),
      names
    )
  }

  test("every R1 unsupported record type is rejected and counted under its own tag") {
    // dblp-slice-v2 (phase-4f 22 section 3): www, person and data are the unsupported types. The
    // six types that v2 newly accepts stay in the document, so a count that lands under the wrong
    // tag, or a type accepted or rejected wrongly, is still visible. Tag i appears i + 1 times.
    val newlyAccepted =
      Vector("article", "proceedings", "book", "incollection", "phdthesis", "mastersthesis")
    val unsupported = Vector("www", "person", "data")
    val tags = newlyAccepted ++ unsupported
    val records = tags.zipWithIndex.flatMap { case (tag, i) =>
      (1 to i + 1).map { n =>
        s"<$tag key=\"frame/type/$tag/$n\"><author>Type Author</author><title>$tag $n</title><year>2001</year></$tag>"
      }
    } :+ good1
    val count = tags.zipWithIndex.map { case (t, i) => t -> (i + 1) }.toMap
    val rejectedCount = unsupported.map(count).sum.toLong
    val acceptedCount = newlyAccepted.map(count).sum.toLong + 1L
    assertResult((24L, 22L))((rejectedCount, acceptedCount))
    val run = runBytes("unsupported", utf8(documentText(records)))
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult(46L)(run.extract(DblpCounters.Input))
    assertResult(22L)(run.extract(DblpCounters.Accepted))
    assertResult(24L)(run.extract(DblpCounters.Rejected))
    assertResult(24L)(run.extract(DblpCounters.reject(RejectReason.UnsupportedRecordType)))
    tags.foreach(tag =>
      assertResult(count(tag).toLong, tag)(run.extract(DblpCounters.recordType(tag)))
    )
    assertResult(1L)(run.extract(DblpCounters.recordType("inproceedings")))
    val found = rejects(run)
    assertResult(24)(found.size)
    assert(found.forall(_.reason == RejectReason.UnsupportedRecordType))
    assertResult(unsupported.map(t => t -> count(t)).toMap)(
      found.flatMap(_.tag).groupBy(identity).view.mapValues(_.size).toMap
    )
    val accepted = works(run)
    val expectedKeys =
      "frame/good/1" +: newlyAccepted.flatMap(t => (1 to count(t)).map(n => s"frame/type/$t/$n"))
    assertResult(expectedKeys.sorted)(accepted.map(_.sourceRecordId).sorted)
    accepted.foreach { w =>
      val tag =
        if (w.sourceRecordId == "frame/good/1") "inproceedings" else w.sourceRecordId.split('/')(2)
      assertResult(Some(tag), w.sourceRecordId)(w.recordType)
    }
  }

  test(
    "depth: maxXmlDepth open elements pass, one more refuses the run; self-closing is never open"
  ) {
    val bounds = PipelineBounds.design.copy(framing = IngestBounds.framing.copy(maxXmlDepth = 3))
    val ok = Seq(
      "<inproceedings key=\"frame/d/1\"><title>a<i>b</i></title></inproceedings>",
      "<inproceedings key=\"frame/d/2\"><title>a<i>b<sub/></i></title></inproceedings>"
    )
    val passing = runBytes("depth-ok", utf8(documentText(ok)), bounds = bounds)
    assertResult(RunOutcome.Succeeded, passing.describe)(passing.outcome)
    assertResult(Vector("ab", "ab"))(works(passing).map(_.title).sorted)

    val deep =
      Seq("<inproceedings key=\"frame/d/3\"><title><i><b>x</b></i></title></inproceedings>")
    assertRefusedBeforeAnyJob(
      runBytes("depth-deep", utf8(documentText(deep)), bounds = bounds),
      FramingReason.DepthLimitExceeded
    )
  }

  private def recordOfSize(key: String, size: Int): String = {
    val shell =
      s"<inproceedings key=\"$key\"><author>Size Author</author><title></title></inproceedings>"
    val pad = size - utf8(shell).length
    assert(pad > 0, s"size $size too small")
    shell.replace("<title></title>", "<title>" + ("x" * pad) + "</title>")
  }

  test(
    "oversize: above maxRecordBytes with a proven close is a reject; past the span refuses the run"
  ) {
    val bounds = PipelineBounds.design.copy(
      framing = IngestBounds.framing.copy(maxRecordBytes = 300, maxResyncBytes = 200)
    )
    val exact = recordOfSize("frame/o/exact", 300)
    val over = recordOfSize("frame/o/over", 301)
    val big = recordOfSize("frame/o/big", 450)
    assertResult(Vector(300, 301, 450))(Vector(exact, over, big).map(utf8(_).length))
    val text = documentText(Seq(exact, over, good1, big, good2))
    val run = runBytes("oversize", utf8(text), bounds = bounds)
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult(5L)(run.extract(DblpCounters.Input))
    assertResult(3L)(run.extract(DblpCounters.Accepted))
    assertResult(2L)(run.extract(DblpCounters.reject(RejectReason.RecordTooLarge)))
    val found = rejects(run).sortBy(_.offset)
    assertResult(
      Vector(
        (byteOffset(text, over), 301L, "sha256:" + sha256Hex(utf8(over))),
        (byteOffset(text, big), 450L, "sha256:" + sha256Hex(utf8(big)))
      )
    )(found.map(r => (r.offset, r.byteLength, r.sha256)))
    assertResult(Set("frame/o/exact", "frame/good/1", "frame/good/2"))(
      works(run).map(_.sourceRecordId).toSet
    )

    val beyond = recordOfSize("frame/o/beyond", 650)
    assertRefusedBeforeAnyJob(
      runBytes("oversize-span", utf8(documentText(Seq(good1, beyond))), bounds = bounds),
      FramingReason.ResyncLimitExceeded
    )
  }

  test("a prolog above maxPrologBytes refuses the run") {
    val bounds =
      PipelineBounds.design.copy(framing = IngestBounds.framing.copy(maxPrologBytes = 200))
    val prolog = XmlDeclaration + "<!-- " + ("p" * 300) + " -->\n"
    assertRefusedBeforeAnyJob(
      runBytes("prolog", utf8(documentText(Seq(good1), prolog)), bounds = bounds),
      FramingReason.PrologLimitExceeded
    )
  }

  // Records near and across split boundaries. The decoys put '<inproceedings' text where a reader
  // that searched for a boundary would find one.
  private val matrixRecords: Vector[String] = Vector(
    inproceedings("frame/s/1", Seq("Split One", "Split Two"), "S1"),
    "<!-- <inproceedings key=\"fake/s/c\"><title>F</title></inproceedings> -->",
    inproceedings("frame/s/2", Seq("Split Three"), "S2 " + ("y" * 90)),
    // Under dblp-slice-v2 `article` is accepted, so `www` is the rejected record type here.
    "<www key=\"frame/s/www\"><author>Split Four</author><title>Not accepted</title></www>",
    "<inproceedings key=\"frame/s/3\"><author>Split Five</author><title><![CDATA[</inproceedings><inproceedings key=\"fake/s/d\">]]></title></inproceedings>",
    inproceedings("frame/s/4", Seq("Split Six", "Split Seven", "Split Eight"), "S4\nspans\nlines"),
    "<inproceedings key=\"frame/s/5\" note=\"</inproceedings>\"><author>Split Nine</author><title>S5</title></inproceedings>",
    inproceedings("frame/s/6", Seq("Split Ten"), "S6"),
    inproceedings("frame/s/7", Seq("Split Eleven"), "S7 " + ("z" * 300)),
    inproceedings("frame/s/8", Seq("Split Twelve"), "S8")
  )

  test(
    "records near and across split boundaries are each framed exactly once, over a split-size matrix"
  ) {
    val text = documentText(matrixRecords)
    val bytes = utf8(text)
    // The record at frame/s/5 holds a raw '<' in an attribute, so it is one MALFORMED_XML reject.
    val accepted = (1 to 8).map(i => s"frame/s/$i").toSet - "frame/s/5"
    val starts = matrixRecords.filterNot(_.startsWith("<!--")).map(r => byteOffset(text, r))
    val second = starts(1)
    val sizes = Vector(1L, 2L, 17L, 64L, 100L, 257L, 1000L, second - 1, second, second + 1) ++
      Vector(bytes.length.toLong - 1, bytes.length.toLong, 1L << 30)
    val wwwOffset = byteOffset(text, matrixRecords(3))
    val malformedOffset = byteOffset(text, matrixRecords(6))
    sizes.foreach { size =>
      withClue(s"split size $size: ") {
        val run = runBytes("split-matrix", bytes, splitBytes = size)
        assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
        assertResult(9L)(run.extract(DblpCounters.Input))
        assertResult(7L)(run.extract(DblpCounters.Accepted))
        assertResult(2L)(run.extract(DblpCounters.Rejected))
        assertResult(0L)(run.extract(DblpCounters.Duplicate))
        assertResult(7L)(run.extract(DblpCounters.PublishedWorks))
        val keys = works(run).map(_.sourceRecordId)
        assertResult(accepted.toVector.sorted)(keys.sorted)
        assertResult(Vector(wwwOffset, malformedOffset))(rejects(run).map(_.offset).sorted)
        val splits = num(manifest(run), "splits").get
        measure(s"split-matrix size=$size splits=$splits")
        assert(splits >= 1L && splits <= 9L, splits)
        if (size <= 64L) assert(splits >= 2L, s"a split size of $size gave $splits split")
        if (size >= bytes.length) assertResult(1L)(splits)
      }
    }
  }
}
