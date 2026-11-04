package scholarchain.hadoop

import java.io.ByteArrayInputStream

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{SourceType, StableIds, TextNormalization, WorkRecord}

import DblpTestSupport.*

// 4F J01 type rules (22 §3): seven accepted types, the venue source per type, editors that are
// never authors, the counted-only elements, and the 8 new counters. Two parts:
//
//   - The tracked raw subset (datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml, verbatim
//     dump records) with its tracked declarations file, through framing, the entity rewrite, the
//     parser and field assembly, with no pipeline run, so no evidence class is involved (the class
//     of a raw-subset run is undecided). The expected values were derived by hadoop-engineer with a
//     separate stdin Python read of the same bytes from the frozen rules, not from this code. They
//     are not the independent T1 expectations, which test-engineer owns under tests/**.
//   - Synthetic one-record cases for each rule. Synthetic inputs are never evidence of a DBLP shape.
class DblpTypeRulesSpec extends AnyFunSuite {

  private val rawPath = "datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml"
  private val declarationsPath = "datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd"

  private lazy val rawBytes: Array[Byte] = repositoryBytes(rawPath)

  private lazy val declarations: DeclarationInput =
    EntityTable
      .readDeclarations(
        new ByteArrayInputStream(repositoryBytes(declarationsPath)),
        IngestBounds.entities
      )
      .fold(r => throw new AssertionError(r.toString), identity)

  private lazy val rawOutcomes: Vector[RecordOutcome] =
    outcomes(rawBytes, declarations = Some(declarations))

  private lazy val rawTally: CounterTally = totals(rawOutcomes)

  private lazy val rawWorks: Vector[AcceptedRecord] = rawOutcomes.collect {
    case a: AcceptedRecord => a
  }

  private def work(recordId: String): AcceptedRecord =
    rawWorks
      .find(_.work.sourceRecordId == recordId)
      .getOrElse(throw new AssertionError("no accepted work " + recordId))

  // ---- the raw subset -----------------------------------------------------------------------

  test("raw subset: 40 records, 32 accepted across the seven types, 8 www or data rejects") {
    assertResult(40)(rawOutcomes.size)
    assertResult(40L)(rawTally(DblpCounters.Input))
    assertResult(32L)(rawTally(DblpCounters.Accepted))
    assertResult(8L)(rawTally(DblpCounters.Rejected))
    assertResult(8L)(rawTally(DblpCounters.reject(RejectReason.UnsupportedRecordType)))
    // Per-type accepted counts come from works.recordType, not from counters (22 §3).
    val byType = rawWorks.groupBy(_.work.recordType.getOrElse("none")).view.mapValues(_.size).toMap
    assertResult(
      Map(
        "article" -> 6,
        "inproceedings" -> 5,
        "proceedings" -> 4,
        "book" -> 4,
        "incollection" -> 7,
        "phdthesis" -> 3,
        "mastersthesis" -> 3
      )
    )(byType)
    val rejectedTags = rawOutcomes.collect { case RejectedRecord(r, _) => r.tag.getOrElse("") }
    assertResult(Map("www" -> 3, "data" -> 5))(
      rejectedTags.groupBy(identity).view.mapValues(_.size).toMap
    )
    Map(
      "article" -> 6L,
      "inproceedings" -> 5L,
      "proceedings" -> 4L,
      "book" -> 4L,
      "incollection" -> 7L,
      "phdthesis" -> 3L,
      "mastersthesis" -> 3L,
      "www" -> 3L,
      "data" -> 5L,
      "person" -> 0L
    ).foreach { case (tag, n) => assertResult(n, tag)(rawTally(DblpCounters.recordType(tag))) }
    assertResult(rawTally(DblpCounters.Accepted))(DblpCounters.DoiOutcomes.map(rawTally(_)).sum)
  }

  test("raw subset: the 8 new counters and the of-which counts of UNMAPPED_CHILD_ELEMENT") {
    assertResult(17L)(rawTally(DblpCounters.EditorNames))
    assertResult(8L)(rawTally(DblpCounters.EditorOnlyWorks))
    assertResult(6L)(rawTally(DblpCounters.SchoolElements))
    assertResult(11L)(rawTally(DblpCounters.PublisherElements))
    assertResult(5L)(rawTally(DblpCounters.SeriesElements))
    assertResult(8L)(rawTally(DblpCounters.CrossrefElements))
    assertResult(0L, "rel occurs only in rejected data records")(
      rawTally(DblpCounters.RelElements)
    )
    assertResult(1L)(rawTally(DblpCounters.VenueElementNotSource))
    assertResult(93L)(rawTally(DblpCounters.UnmappedChildElement))
    val ofWhich = Vector(
      DblpCounters.EditorNames,
      DblpCounters.SchoolElements,
      DblpCounters.PublisherElements,
      DblpCounters.SeriesElements,
      DblpCounters.CrossrefElements,
      DblpCounters.RelElements,
      DblpCounters.VenueElementNotSource
    ).map(rawTally(_)).sum
    assert(ofWhich <= rawTally(DblpCounters.UnmappedChildElement))
  }

  test("raw subset: mentions are direct authors only, and zero-author works are accepted") {
    assertResult(43L)(rawTally(DblpCounters.Mentions))
    assertResult(43)(rawWorks.map(_.work.authors.size).sum)
    assertResult(13L)(rawTally(DblpCounters.AuthorOrcidAssertions))
    val zeroAuthor = rawWorks.filter(_.work.authors.isEmpty)
    assertResult(15)(zeroAuthor.size)
    // The dblpnote placeholder articles are accepted zero-author works (22 §3).
    assert(
      Vector("dblpnote/neverpublished", "dblpnote/error", "dblpnote/ellipsis")
        .forall(k => work(k).work.authors.isEmpty)
    )
    val editors = work("reference/genetic/2015")
    assertResult(Some("proceedings"))(editors.work.recordType)
    assertResult(Vector.empty, "editors are never mentions")(editors.work.authors)
    val team = work("journals/sensors/AbotGAKMCRKBACC18").work
    assertResult(22)(team.authors.size)
    assertResult((0 until 22).toVector)(team.authors.map(_.position))
  }

  test("raw subset: links on every accepted-type record, and unmapped attributes counted") {
    assertResult(61L)(rawTally(DblpCounters.LinkValuesInspected))
    assertResult(60L)(rawTally(DblpCounters.UnmappedAttribute))
  }

  test("raw subset: article venues are journal venues; booktitle venues are unchanged") {
    val coppa = work("conf/valuetools/Coppa14")
    val name = "EAI Endorsed Trans. Ubiquitous Environ."
    val folded = TextNormalization.folded(name).toOption.get
    val journalId = StableIds.venueIdFromJournalName(SourceType.Dblp, folded).toOption.get
    assertResult(Some(journalId))(coppa.work.venueId)
    val venue = coppa.venue.get
    assertResult(journalId)(venue.venueId)
    assertResult(name)(venue.name)
    assertResult(folded)(venue.normalizedName)
    assertResult(Some("journal"))(venue.venueType)
    assert(StableIds.venueIdFromName(SourceType.Dblp, folded).toOption.get != journalId)
    val pepm = work("conf/pepm/CharlierH93")
    val pepmId = StableIds
      .venueIdFromName(SourceType.Dblp, TextNormalization.folded("PEPM").toOption.get)
      .toOption
      .get
    assertResult(Some(pepmId))(pepm.work.venueId)
    assertResult(None)(pepm.venue.get.venueType)
    val chapter = work("reference/vision/Singh14")
    assertResult(None)(chapter.venue.get.venueType)
    assertResult(Some("Computer Vision, A Reference Guide"))(chapter.venue.map(_.name))
    val journals = rawWorks.flatMap(_.venue).filter(_.venueType.contains("journal"))
    assertResult(Set("EAI Endorsed Trans. Ubiquitous Environ.", "RLJ", "Sensors"))(
      journals.map(_.name).toSet
    )
    assertResult(8)(rawWorks.flatMap(_.venue).map(_.venueId).distinct.size)
    assertResult(15)(rawWorks.count(_.work.venueId.isDefined))
  }

  test("raw subset: a book's booktitle is not its venue source, and is only counted") {
    val book = work("reference/vision/2014")
    assertResult(Some("book"))(book.work.recordType)
    assertResult(None)(book.work.venueId)
    assertResult(None)(book.venue)
    assertResult(1L)(book.tally(DblpCounters.VenueElementNotSource))
    assertResult(1L)(book.tally(DblpCounters.EditorNames))
    assertResult(1L)(book.tally(DblpCounters.EditorOnlyWorks))
    assertResult(1L)(book.tally(DblpCounters.PublisherElements))
  }

  test("raw subset: title markup is concatenated, and entities resolve in names") {
    assertResult("2k-AryExponentiation.")(work("reference/crypt/Moller11e").work.title)
    assertResult("L1-Distance.")(work("reference/ml/X17ld").work.title)
    assertResult(
      "Groundness Analysis for PROLOG: Implementation and Evaluation of the Domain Prop."
    )(work("conf/pepm/CharlierH93").work.title)
    assertResult(Vector("Bodo Möller"))(
      work("reference/crypt/Moller11e").work.authors.map(_.rawName)
    )
  }

  test("raw subset: the same works on a second pass and on any split size") {
    val whole = rawWorks.map(a => WorkRecord.write(a.work))
    assertResult(whole)(
      outcomes(rawBytes, declarations = Some(declarations)).collect { case a: AcceptedRecord =>
        WorkRecord.write(a.work)
      }
    )
    Vector(64L, 4096L).foreach { size =>
      val plan = planned(rawBytes, IngestBounds.framing, size, Some(declarations))
      val extractor = new DblpRecordExtractor(contextFor(plan))
      val split = plan.ranges
        .flatMap(range => readRange(rawBytes, plan, range, IngestBounds.framing))
        .map(extractor.extract)
        .collect { case a: AcceptedRecord => WorkRecord.write(a.work) }
      assertResult(whole, size)(split)
    }
  }

  // ---- synthetic one-record rules -----------------------------------------------------------

  test("venue source: an article takes journal, through the journal venue ID") {
    val a = accepted(record("article", "j/1", "<title>T</title><journal>J. Test</journal>"))
    val folded = TextNormalization.folded("J. Test").toOption.get
    assertResult(StableIds.venueIdFromJournalName(SourceType.Dblp, folded).toOption)(
      a.work.venueId
    )
    assertResult(Some("journal"))(a.venue.flatMap(_.venueType))
    assertResult(0L)(a.tally(DblpCounters.VenueElementNotSource))
  }

  test("venue source: incollection and proceedings take booktitle, with no venue type") {
    Vector("incollection", "proceedings", "inproceedings").foreach { tag =>
      val a = accepted(record(tag, "b/1", "<title>T</title><booktitle>Book T</booktitle>"))
      assertResult(
        StableIds
          .venueIdFromName(SourceType.Dblp, TextNormalization.folded("Book T").toOption.get)
          .toOption,
        tag
      )(
        a.work.venueId
      )
      assertResult(None, tag)(a.venue.flatMap(_.venueType))
    }
  }

  test("venue source: book, phdthesis and mastersthesis have none; venue elements are counted") {
    Vector("book", "phdthesis", "mastersthesis").foreach { tag =>
      val a = accepted(
        record(tag, "n/1", "<title>T</title><journal>J</journal><booktitle>B</booktitle>")
      )
      assertResult(None, tag)(a.work.venueId)
      assertResult(None, tag)(a.venue)
      assertResult(2L, tag)(a.tally(DblpCounters.VenueElementNotSource))
      assertResult(2L, tag)(a.tally(DblpCounters.UnmappedChildElement))
    }
  }

  test("a non-source venue element never rejects and is never MULTIPLE_VENUES") {
    val article = accepted(
      record("article", "x/1", "<title>T</title><journal>J</journal><booktitle>B</booktitle>")
    )
    assertResult(Some("journal"))(article.venue.flatMap(_.venueType))
    assertResult(1L)(article.tally(DblpCounters.VenueElementNotSource))
    val paper = accepted(
      record("inproceedings", "x/2", "<title>T</title><journal>J1</journal><journal>J2</journal>")
    )
    assertResult(None)(paper.work.venueId)
    assertResult(2L)(paper.tally(DblpCounters.VenueElementNotSource))
  }

  test("MULTIPLE_VENUES compares the raw text of the source element only") {
    assertResult(RejectReason.MultipleVenues)(
      rejected(
        record("article", "m/1", "<title>T</title><journal>J</journal><journal>K</journal>")
      ).reason
    )
    assertResult(RejectReason.MultipleVenues, "raw text, not the folded name")(
      rejected(
        record("article", "m/2", "<title>T</title><journal>J</journal><journal>j</journal>")
      ).reason
    )
    val same = accepted(
      record("article", "m/3", "<title>T</title><journal>J</journal><journal>J</journal>")
    )
    assert(same.work.venueId.isDefined)
  }

  test("editors are never authors; editor-only works; an editor's orcid is an attribute") {
    val a = accepted(
      record(
        "proceedings",
        "e/1",
        """<editor orcid="0000-0002-1825-0097">E One</editor><editor> </editor><title>T</title>"""
      )
    )
    assertResult(Vector.empty)(a.work.authors)
    assertResult(0L)(a.tally(DblpCounters.Mentions))
    assertResult(2L)(a.tally(DblpCounters.EditorNames))
    assertResult(1L)(a.tally(DblpCounters.EditorOnlyWorks))
    assertResult(2L)(a.tally(DblpCounters.UnmappedChildElement))
    assertResult(1L, "the editor's orcid")(a.tally(DblpCounters.UnmappedAttribute))
    assertResult(0L)(a.tally(DblpCounters.AuthorOrcidAssertions))
    val authored = accepted(
      record("book", "e/2", "<author>A A</author><editor>E E</editor><title>T</title>")
    )
    assertResult(Vector("A A"))(authored.work.authors.map(_.rawName))
    assertResult(0L, "an authored work is not editor-only")(
      authored.tally(DblpCounters.EditorOnlyWorks)
    )
    val neither = accepted(record("article", "e/3", "<title>T</title>"))
    assertResult(0L)(neither.tally(DblpCounters.EditorOnlyWorks))
  }

  test("school, publisher, series, crossref and rel are counted, of which UNMAPPED_CHILD_ELEMENT") {
    val a = accepted(
      record(
        "phdthesis",
        "s/1",
        """<author>A</author><title>T</title><school>S</school><publisher>P</publisher>""" +
          """<series href="x">R</series><crossref>c/1</crossref><rel type="t">r</rel>"""
      )
    )
    assertResult(1L)(a.tally(DblpCounters.SchoolElements))
    assertResult(1L)(a.tally(DblpCounters.PublisherElements))
    assertResult(1L)(a.tally(DblpCounters.SeriesElements))
    assertResult(1L)(a.tally(DblpCounters.CrossrefElements))
    assertResult(1L)(a.tally(DblpCounters.RelElements))
    assertResult(5L)(a.tally(DblpCounters.UnmappedChildElement))
    assertResult(2L)(a.tally(DblpCounters.UnmappedAttribute))
  }

  test("LINK_VALUES_* count on a rejected record of an accepted type too") {
    val all = outcomes(
      utf8(doc(record("article", "l/1", "<title>T</title><year>20</year><ee>https://x.org/a</ee>")))
    )
    val tally = totals(all)
    assertResult(1L)(tally(DblpCounters.reject(RejectReason.InvalidYear)))
    assertResult(1L)(tally(DblpCounters.LinkValuesInspected))
    assertResult(0L)(tally(DblpCounters.EditorNames))
  }

  test("existing behaviour (OQ-T1-2): an element nested in an unmapped child is not counted") {
    val a = accepted(
      record(
        "article",
        "q/1",
        "<title>T</title><inproceedings><author>Nested</author></inproceedings>"
      )
    )
    assertResult(Vector.empty, "only a direct author is a mention")(a.work.authors)
    assertResult(1L)(a.tally(DblpCounters.UnmappedChildElement))
  }

  test("www, person and data stay UNSUPPORTED_RECORD_TYPE, with no new reject reason") {
    assertResult(17)(RejectReason.values.size)
    Vector("www", "person", "data").foreach { tag =>
      assertResult(RejectReason.UnsupportedRecordType, tag)(
        rejected(record(tag, "u/1", "<title>T</title>")).reason
      )
    }
  }
}
