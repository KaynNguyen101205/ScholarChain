package scholarchain.hadoop

import java.io.ByteArrayInputStream

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.WorkRecord

import DblpTestSupport.*

// The two tracked inputs, through the whole pure pipeline at the design's bounds. The expected
// values are the design's, section 13, computed by a separate read of these files. The real sample
// was re-serialized: passing here says nothing about raw DBLP shapes, and synthetic tests are never
// support for an upstream shape. G1 and G2 stay open.
class DblpSampleInputsSpec extends AnyFunSuite {

  private val realPath = "datasets/samples/dblp-real/dblp-real-sample.xml"
  private val fixturePath = "datasets/samples/fixtures/dblp-seed-works.synthetic.xml"

  private def assertAccounting(tally: CounterTally): Unit = {
    assertResult(tally(DblpCounters.Input))(
      tally(DblpCounters.Accepted) + tally(DblpCounters.Rejected)
    )
    assertResult(tally(DblpCounters.Accepted))(DblpCounters.DoiOutcomes.map(tally(_)).sum)
  }

  private def workLines(bytes: Array[Byte]): Vector[String] =
    outcomes(bytes).collect { case AcceptedRecord(work, _, _) => WorkRecord.write(work) }

  test("the real sample gives 10 accepted, 25 mentions, 5 DOIs") {
    val bytes = repositoryBytes(realPath)
    val all = outcomes(bytes)
    val tally = totals(all)
    assertResult(10)(all.size)
    assertResult(10L)(tally(DblpCounters.Input))
    assertResult(10L)(tally(DblpCounters.Accepted))
    assertResult(0L)(tally(DblpCounters.Rejected))
    assertResult(25L)(tally(DblpCounters.Mentions))
    assertResult(5L)(tally(DblpCounters.DoiPopulated))
    assertResult(5L)(tally(DblpCounters.DoiNotShaped))
    assertResult(10L)(tally(DblpCounters.recordType("inproceedings")))
    assertAccounting(tally)
  }

  test("the real sample's root and encoding are read as declared") {
    val plan = planned(repositoryBytes(realPath), IngestBounds.framing)
    assertResult(Some("dblp-real-sample"))(plan.header.rootName)
    assertResult(DocumentEncoding.Utf8)(plan.header.encoding)
    assertResult(Some("utf-8"))(plan.header.declaredEncoding)
    assertResult(None)(plan.header.doctype)
    assertResult(EntityTable.empty.digest)(plan.entityTable.digest)
    assertResult(OffsetBasis.FileByte)(plan.offsetBasis)
  }

  test("the real sample's DOIs are the shaped ee values, lower-cased, and all URLs stay") {
    val works = outcomes(repositoryBytes(realPath)).collect { case AcceptedRecord(work, _, _) =>
      work
    }
    val dois = works.flatMap(_.doi)
    assertResult(5)(dois.size)
    assert(dois.forall(_.startsWith("10.")), dois)
    assert(dois.contains("10.1145/3489517.3530546"), dois)
    assertResult(10)(works.map(_.sourceUrls.size).sum)
  }

  test("the real sample keeps trailing digits in names, with no suffix") {
    val mentions = outcomes(repositoryBytes(realPath)).collect { case AcceptedRecord(work, _, _) =>
      work.authors
    }.flatten
    val digits = mentions.filter(_.rawName == "Hai Jin 0001")
    assertResult(1)(digits.size)
    assertResult("hai jin 0001")(digits.head.normalizedName)
    assert(mentions.forall(_.homonymSuffix.isEmpty))
  }

  test("the fixture gives 6 accepted, no reject, 12 mentions, no DOI (dblp-slice-v2)") {
    val bytes = repositoryBytes(fixturePath)
    val all = outcomes(bytes)
    val tally = totals(all)
    assertResult(6L)(tally(DblpCounters.Input))
    assertResult(6L)(tally(DblpCounters.Accepted))
    assertResult(0L)(tally(DblpCounters.Rejected))
    assertResult(0L)(tally(DblpCounters.reject(RejectReason.UnsupportedRecordType)))
    assertResult(2L)(tally(DblpCounters.recordType("article")))
    assertResult(4L)(tally(DblpCounters.recordType("inproceedings")))
    assertResult(12L)(tally(DblpCounters.Mentions))
    assertResult(0L)(tally(DblpCounters.DoiPopulated))
    assertResult(6L)(tally(DblpCounters.DoiNotShaped))
    assertAccounting(tally)
  }

  test("the fixture's two articles are accepted works with no venue, recordType article") {
    val articles = outcomes(repositoryBytes(fixturePath)).collect {
      case AcceptedRecord(work, venue, _) if work.recordType.contains("article") => (work, venue)
    }
    assertResult(Vector("fixture/synthetic/work-0002", "fixture/synthetic/work-0005"))(
      articles.map(_._1.sourceRecordId)
    )
    assert(articles.forall { case (w, v) => w.venueId.isEmpty && v.isEmpty }, articles)
    assertResult(Vector(2, 2))(articles.map(_._1.authors.size))
  }

  test("an unmapped child is counted on the fixture, not lost") {
    assertResult(1L)(
      totals(outcomes(repositoryBytes(fixturePath)))(DblpCounters.UnmappedChildElement)
    )
  }

  test("each input gives the same bytes on a second pass, and on any split size") {
    Vector(realPath, fixturePath).foreach { path =>
      val bytes = repositoryBytes(path)
      val whole = workLines(bytes)
      assertResult(whole, path)(workLines(bytes))
      Vector(1L, 64L, 512L, 4096L).foreach { size =>
        val plan = planned(bytes, IngestBounds.framing, size)
        val extractor = new DblpRecordExtractor(contextFor(plan))
        val split = plan.ranges
          .flatMap(range => readRange(bytes, plan, range, IngestBounds.framing))
          .map(extractor.extract)
          .collect { case AcceptedRecord(work, _, _) => WorkRecord.write(work) }
        assertResult(whole, s"$path at $size")(split)
      }
    }
  }

  test("each input's plan agrees with its records") {
    Vector(realPath -> 10L, fixturePath -> 6L).foreach { case (path, count) =>
      val plan = planned(repositoryBytes(path), IngestBounds.framing)
      assertResult(count, path)(plan.recordCount)
      assertResult(0L, path)(plan.oversizeRecordCount)
      assertResult(repositoryBytes(path).length.toLong, path)(plan.totalBytes)
    }
  }

  test("a gzip of the real sample gives the same works as the plain file") {
    val bytes = repositoryBytes(realPath)
    val compressed = gzip(bytes)
    val input = gzipInput(new ByteArrayInputStream(compressed))
    val plan = FramingPlanner
      .plan(input, IngestBounds.framing, IngestBounds.entities, 64L, None)
      .fold(r => fail(r.toString), identity)
    assertResult(1)(plan.ranges.size)
    val reader = new FramedRecordReader(
      gzipInput(new ByteArrayInputStream(compressed)).stream,
      0L,
      plan.header,
      plan.ranges.head,
      IngestBounds.framing,
      IngestBounds.framing.maxDecompressedBytes
    )
    val extractor = new DblpRecordExtractor(contextFor(plan))
    val lines = readAll(reader).map(extractor.extract).collect { case AcceptedRecord(work, _, _) =>
      WorkRecord.write(work)
    }
    assertResult(workLines(bytes))(lines)
  }
}
