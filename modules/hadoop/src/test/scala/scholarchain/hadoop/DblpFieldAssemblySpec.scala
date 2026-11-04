package scholarchain.hadoop

import java.util.Locale

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.{
  IdHash,
  Limits,
  SourceType,
  StableIds,
  Text,
  TextNormalization,
  VenueId,
  WorkRecord
}

import DblpTestSupport.*

// Field assembly: R1, R2, R3 and the table of the frozen design, section 5.
class DblpFieldAssemblySpec extends AnyFunSuite {

  private val fullBody =
    """<author orcid="9999-9999-9999-0001">Ada Example 0001</author>
      |<author>B Example</author>
      |<title>A Synthetic Title.</title>
      |<year>2001</year>
      |<booktitle>Synthetic Workshop</booktitle>
      |<ee>https://doi.org/10.0000/Synthetic.1</ee>
      |<url>db/synthetic.html</url>""".stripMargin

  private def reasonOf(xml: String): RejectReason = rejected(xml).reason

  private def links(values: String*): String =
    "<title>T</title>" + values.map(v => s"<ee>$v</ee>").mkString

  private def counted(xml: String): CounterTally = outcome(xml).tally

  // ---- the table ---------------------------------------------------------------------------------

  test("a full record fills every field of WorkRecord and AuthorMention") {
    val AcceptedRecord(work, venue, _) = accepted(inproceedings("conf/x/1", fullBody))
    assertResult("dblp:conf/x/1")(work.workId.value)
    assertResult(SourceType.Dblp)(work.source)
    assertResult("conf/x/1")(work.sourceRecordId)
    assertResult("A Synthetic Title.")(work.title)
    assertResult("a synthetic title.")(work.normalizedTitle)
    assertResult(Some(2001))(work.year)
    assertResult(Some("inproceedings"))(work.recordType)
    assertResult(Vector("https://doi.org/10.0000/Synthetic.1", "db/synthetic.html"))(
      work.sourceUrls
    )
    assertResult(Some("10.0000/synthetic.1"))(work.doi)
    assertResult(None)(work.arxivId)
    assertResult(None)(work.abstractTextRef)

    val Vector(first, second) = work.authors: @unchecked
    assertResult(Vector(0, 1))(work.authors.map(_.position))
    assertResult("Ada Example 0001")(first.rawName)
    assertResult("ada example 0001")(first.normalizedName)
    assertResult(Vector("9999-9999-9999-0001"))(first.sourceAuthorIds)
    assertResult(Vector.empty)(second.sourceAuthorIds)
    assertResult(Vector.empty)(first.affiliationsRaw)
    assertResult(Right(first.mentionId))(StableIds.mentionId(work.workId, 0, first.rawName))

    val expectedVenue = StableIds.venueIdFromName(SourceType.Dblp, "synthetic workshop").toOption
    assertResult(expectedVenue)(work.venueId)
    assertResult(expectedVenue)(venue.map(_.venueId))
    assertResult(Some("Synthetic Workshop"))(venue.map(_.name))
    assertResult(Some("synthetic workshop"))(venue.map(_.normalizedName))
    assertResult(Some(None))(venue.map(_.venueType))
    assertResult(Some(Vector.empty))(venue.map(_.externalIds))
  }

  test("an accepted work survives its own wire codec") {
    val AcceptedRecord(work, _, _) = accepted(inproceedings("conf/x/1", fullBody))
    assertResult(Right(work))(WorkRecord.read(WorkRecord.write(work)))
  }

  test("missing optional fields are valid: only a title is required") {
    val AcceptedRecord(work, venue, tally) = accepted(inproceedings("k/1"))
    assertResult(None)(work.year)
    assertResult(None)(work.venueId)
    assertResult(None)(venue)
    assertResult(None)(work.doi)
    assertResult(Vector.empty)(work.sourceUrls)
    assertResult(Vector.empty)(work.authors)
    assertResult(0L)(tally(DblpCounters.Mentions))
  }

  test("a multiline title stays exact, and only its normalized form collapses") {
    val raw = "A Multiline\n   Title\twith  Space\n"
    val AcceptedRecord(work, _, _) = accepted(inproceedings("k/1", s"<title>$raw</title>"))
    assertResult(raw)(work.title)
    assertResult("a multiline title with space")(work.normalizedTitle)
  }

  test("a nested element's text is part of the title") {
    val AcceptedRecord(work, _, _) =
      accepted(inproceedings("k/1", "<title>H<sub>2</sub>O <i>in</i> Use</title>"))
    assertResult("H2O in Use")(work.title)
  }

  test("Unicode survives exactly, and only folding changes it") {
    val raw = "Étude 世界 😀 İ"
    val author = "José 张伟"
    val AcceptedRecord(work, _, _) =
      accepted(inproceedings("k/é", s"<author>$author</author><title>$raw</title>"))
    assertResult(raw)(work.title)
    assertResult(TextNormalization.folded(raw).toOption)(Some(work.normalizedTitle))
    assertResult(author)(work.authors.head.rawName)
    assertResult("dblp:k/é")(work.workId.value)
  }

  test("repeated authors stay two mentions, at two positions, with two IDs") {
    val body = "<author>Same Name</author><author>Same Name</author><title>T</title>"
    val AcceptedRecord(work, _, tally) = accepted(inproceedings("k/1", body))
    assertResult(Vector(0, 1))(work.authors.map(_.position))
    assertResult(2)(work.authors.map(_.mentionId).distinct.size)
    assertResult(2L)(tally(DblpCounters.Mentions))
  }

  test("authors keep document order, even around other children") {
    val body =
      "<author>C</author><title>T</title><author>A</author><year>2000</year><author>B</author>"
    val AcceptedRecord(work, _, _) = accepted(inproceedings("k/1", body))
    assertResult(Vector("C", "A", "B"))(work.authors.map(_.rawName))
  }

  test("MISSING_KEY: no key attribute, on both counters") {
    val reject = rejected("<inproceedings><title>T</title></inproceedings>")
    assertResult(RejectReason.MissingKey)(reject.reason)
    assertResult(None)(reject.key)
    val tally = counted("<inproceedings><title>T</title></inproceedings>")
    assertResult(1L)(tally(DblpCounters.MissingKey))
    assertResult(1L)(tally(DblpCounters.reject(RejectReason.MissingKey)))
  }

  test("INVALID_KEY: a key that is not a token") {
    Vector("", " ", "a b", "x" * (Limits.MaxTokenLength + 1)).foreach { key =>
      assertResult(RejectReason.InvalidKey, key)(reasonOf(inproceedings(key)))
    }
  }

  test("MISSING_TITLE: absent, empty or blank") {
    Vector("", "<title></title>", "<title>  \n </title>", "<title>\u0085</title>").foreach { body =>
      assertResult(RejectReason.MissingTitle, body)(reasonOf(inproceedings("k/1", body)))
    }
  }

  test("MULTIPLE_TITLES: different titles are rejected, and nothing picks one") {
    val body = "<title>One</title><title>Two</title>"
    assertResult(RejectReason.MultipleTitles)(reasonOf(inproceedings("k/1", body)))
  }

  test("an exact repeat of a title or a year is one value") {
    val body = "<title>One</title><title>One</title><year>2001</year><year>2001</year>"
    val AcceptedRecord(work, _, _) = accepted(inproceedings("k/1", body))
    assertResult("One")(work.title)
    assertResult(Some(2001))(work.year)
  }

  test("INVALID_YEAR: anything but four ASCII digits within contract bounds") {
    Vector(
      "",
      "abcd",
      "201",
      "20011",
      " 2001",
      "2001 ",
      "0999",
      "٢٠٠١",
      "-200"
    ).foreach { year =>
      val body = s"<title>T</title><year>$year</year>"
      assertResult(RejectReason.InvalidYear, year)(reasonOf(inproceedings("k/1", body)))
    }
  }

  test("INVALID_YEAR: two different years, because nothing picks one") {
    val body = "<title>T</title><year>2001</year><year>2002</year>"
    assertResult(RejectReason.InvalidYear)(reasonOf(inproceedings("k/1", body)))
  }

  test("the year bounds are the contract's") {
    Vector(Limits.MinYear, Limits.MaxYear).foreach { year =>
      val AcceptedRecord(work, _, _) =
        accepted(inproceedings("k/1", s"<title>T</title><year>$year</year>"))
      assertResult(Some(year))(work.year)
    }
  }

  test("sourceUrls hold ee and url in document order, with exact duplicates removed and counted") {
    val body = "<title>T</title><ee>b</ee><url>a</url><ee>b</ee><url>c</url><ee>a</ee>"
    val AcceptedRecord(work, _, tally) = accepted(inproceedings("k/1", body))
    assertResult(Vector("b", "a", "c"))(work.sourceUrls)
    assertResult(2L)(tally(DblpCounters.SourceUrlExactDuplicate))
  }

  test("two values that differ only in case stay two source URLs") {
    val AcceptedRecord(work, _, tally) = accepted(inproceedings("k/1", links("a", "A")))
    assertResult(Vector("a", "A"))(work.sourceUrls)
    assertResult(0L)(tally(DblpCounters.SourceUrlExactDuplicate))
  }

  test("SOURCE_URL_NOT_TOKEN: the value is never trimmed, and the reject keeps the evidence") {
    Vector("", " x", "x ", "a b", "x" * (Limits.MaxTokenLength + 1)).foreach { value =>
      val reject = rejected(inproceedings("k/1", s"<title>T</title><ee>$value</ee>"))
      assertResult(RejectReason.SourceUrlNotToken, value)(reject.reason)
      assert(reject.excerpt.contains("<ee>"), reject.excerpt)
    }
  }

  test("a url value breaks the token rule as an ee value does") {
    val body = "<title>T</title><url>a b</url>"
    assertResult(RejectReason.SourceUrlNotToken)(reasonOf(inproceedings("k/1", body)))
  }

  test("BLANK_AUTHOR: empty, blank, or nothing after normalization") {
    Vector("", " ", "\n\t", "\u0085").foreach { name =>
      val body = s"<title>T</title><author>A</author><author>$name</author>"
      assertResult(RejectReason.BlankAuthor, name)(reasonOf(inproceedings("k/1", body)))
    }
  }

  test("an orcid attribute is kept verbatim, not validated, and counted per mention") {
    val body = """<author orcid="not-a-real-orcid">A</author><title>T</title>"""
    val AcceptedRecord(work, _, tally) = accepted(inproceedings("k/1", body))
    assertResult(Vector("not-a-real-orcid"))(work.authors.head.sourceAuthorIds)
    assertResult(1L)(tally(DblpCounters.AuthorOrcidAssertions))
  }

  test("SOURCE_AUTHOR_ID_NOT_TOKEN: an orcid that is not a token") {
    Vector("", "a b", " x").foreach { orcid =>
      val body = s"""<author orcid="$orcid">A</author><title>T</title>"""
      assertResult(RejectReason.SourceAuthorIdNotToken, orcid)(reasonOf(inproceedings("k/1", body)))
    }
  }

  test("MULTIPLE_VENUES: several distinct booktitle values, compared exactly") {
    val body = "<title>T</title><booktitle>A</booktitle><booktitle>a</booktitle>"
    assertResult(RejectReason.MultipleVenues)(reasonOf(inproceedings("k/1", body)))
  }

  test("an exact repeat of a booktitle is one venue") {
    val body = "<title>T</title><booktitle>A</booktitle><booktitle>A</booktitle>"
    val AcceptedRecord(work, venue, _) = accepted(inproceedings("k/1", body))
    assert(venue.isDefined)
    assertResult(venue.map(_.venueId))(work.venueId)
  }

  test("venue identity follows the folded name, so case variants share an ID") {
    val AcceptedRecord(a, _, _) =
      accepted(inproceedings("k/1", "<title>T</title><booktitle>DAC</booktitle>"))
    val AcceptedRecord(b, _, _) =
      accepted(inproceedings("k/2", "<title>T</title><booktitle>dac</booktitle>"))
    assertResult(a.venueId)(b.venueId)
    assert(a.venueId.forall((id: VenueId) => id.value.startsWith("scv1:")))
  }

  test("SCHEMA_FAILURE: a blank booktitle, on both counters") {
    val xml = inproceedings("k/1", "<title>T</title><booktitle> </booktitle>")
    assertResult(RejectReason.SchemaFailure)(reasonOf(xml))
    val tally = counted(xml)
    assertResult(1L)(tally(DblpCounters.SchemaFailure))
    assertResult(1L)(tally(DblpCounters.reject(RejectReason.SchemaFailure)))
  }

  test("other children are counted per element, and are not preserved") {
    val body = "<title>T</title><pages>1</pages><pages>2</pages><series>s</series>"
    val AcceptedRecord(_, _, tally) = accepted(inproceedings("k/1", body))
    assertResult(3L)(tally(DblpCounters.UnmappedChildElement))
  }

  test("a record that breaks several rules gets the first reason, in table order") {
    assertResult(RejectReason.MissingKey)(
      reasonOf("<inproceedings><year>x</year><author> </author></inproceedings>")
    )
    assertResult(RejectReason.MissingTitle)(
      reasonOf(inproceedings("k/1", "<year>x</year><author> </author>"))
    )
    assertResult(RejectReason.InvalidYear)(
      reasonOf(inproceedings("k/1", "<title>T</title><year>x</year><ee>a b</ee>"))
    )
    assertResult(RejectReason.SourceUrlNotToken)(
      reasonOf(inproceedings("k/1", "<title>T</title><ee>a b</ee><author> </author>"))
    )
    assertResult(RejectReason.BlankAuthor)(
      reasonOf(
        inproceedings("k/1", """<title>T</title><author> </author><author orcid="">A</author>""")
      )
    )
  }

  // ---- R1 ----------------------------------------------------------------------------------------

  test("R1: the seven publication types are accepted, each counted by tag, recordType the tag") {
    Vector(
      "article",
      "inproceedings",
      "proceedings",
      "book",
      "incollection",
      "phdthesis",
      "mastersthesis"
    ).foreach { tag =>
      val xml = record(tag, "k/1", "<title>A Valid Title</title>")
      val done = accepted(xml)
      assertResult(Some(tag), tag)(done.work.recordType)
      assertResult(1L, tag)(counted(xml)(DblpCounters.recordType(tag)))
      assertResult(1L, tag)(counted(xml)(DblpCounters.Accepted))
    }
  }

  test("R1: www, person and data are UNSUPPORTED_RECORD_TYPE, counted by tag, with their key") {
    Vector("www", "person", "data").foreach { tag =>
      val xml = record(tag, "k/1", "<title>A Valid Title</title>")
      val reject = rejected(xml)
      assertResult(RejectReason.UnsupportedRecordType, tag)(reject.reason)
      assertResult(Some(tag), tag)(reject.tag)
      assertResult(Some("k/1"), tag)(reject.key)
      val tally = counted(xml)
      assertResult(1L, tag)(tally(DblpCounters.recordType(tag)))
      assertResult(1L, tag)(tally(DblpCounters.reject(RejectReason.UnsupportedRecordType)))
      assertResult(1L, tag)(tally(DblpCounters.Rejected))
    }
  }

  test("R1: an unknown element is UNKNOWN_TOP_LEVEL_ELEMENT, with its tag in the reject") {
    val reject = rejected("""<mystery key="k/1"><title>T</title></mystery>""")
    assertResult(RejectReason.UnknownTopLevelElement)(reject.reason)
    assertResult(Some("mystery"))(reject.tag)
    assertResult(Some("k/1"))(reject.key)
  }

  test("R1: an unknown tag gets no counter of its own, so input cannot mint counter names") {
    val tally = counted("""<mystery key="k/1"/>""")
    assertResult(0L)(tally(DblpCounters.recordType("mystery")))
    assertResult(1L)(tally(DblpCounters.reject(RejectReason.UnknownTopLevelElement)))
    assert(!tally.values.keys.exists(_.name.contains("mystery")))
  }

  test("R1: a tag is matched exactly, so a case variant is unknown") {
    assertResult(RejectReason.UnknownTopLevelElement)(reasonOf(record("Inproceedings", "k", "")))
    assertResult(RejectReason.UnknownTopLevelElement)(reasonOf(record("ARTICLE", "k", "")))
  }

  test("R1: an unsupported type is reported as that, even with a body that would fail") {
    val reject = rejected(record("www", "k/1", "<title>&nope;</title>"))
    assertResult(RejectReason.UnsupportedRecordType)(reject.reason)
  }

  test("R1: a record element name too long to keep is unknown, and its tag is not known") {
    val name = "n" * 300
    val reject = rejected(s"<$name>x</$name>")
    assertResult(RejectReason.UnknownTopLevelElement)(reject.reason)
    assertResult(None)(reject.tag)
  }

  test("a frame mismatch is MALFORMED_XML, with the tag and key still known") {
    val reject = rejected(inproceedings("k/1", "<title>T</wrong>"))
    assertResult(RejectReason.MalformedXml)(reject.reason)
    assertResult(Some("inproceedings"))(reject.tag)
    assertResult(Some("k/1"))(reject.key)
  }

  test("a parse failure the scanner cannot see is MALFORMED_XML") {
    val bad = inproceedings("k/1", "<title>a & b</title>")
    val all = outcomes(utf8(doc(bad + inproceedings("k/2"))))
    all(0) match {
      case RejectedRecord(reject, _) => assertResult(RejectReason.MalformedXml)(reject.reason)
      case other                     => fail(other.toString)
    }
    assert(all(1).isInstanceOf[AcceptedRecord], "the run continues")
  }

  test("a bare less-than sign in a quoted attribute is framed once, then rejected") {
    val body = """<title note="</inproceedings>">T</title>"""
    assertResult(RejectReason.MalformedXml)(reasonOf(inproceedings("k/1", body)))
  }

  test("RECORD_TOO_LARGE: the reject keeps offset, full length, hash and a bounded excerpt") {
    val framing = IngestBounds.framing.copy(maxRecordBytes = 512)
    val text = inproceedings("k/1", "<title>" + ("x" * 4000) + "</title>")
    val all = outcomes(utf8(doc(text + inproceedings("k/2"))), framing)
    assertResult(2)(all.size)
    all(0) match {
      case RejectedRecord(reject, tally) =>
        assertResult(RejectReason.RecordTooLarge)(reject.reason)
        assertResult(7L)(reject.offset)
        assertResult(text.length.toLong)(reject.byteLength)
        assertResult(Some("k/1"))(reject.key)
        assertResult(Some("inproceedings"))(reject.tag)
        assertResult(IngestBounds.records.maxRejectExcerptBytes)(reject.excerpt.length)
        assertResult(IdHash.textHash(text))(reject.sha256)
        assertResult(1L)(tally(DblpCounters.reject(RejectReason.RecordTooLarge)))
      case other => fail(other.toString)
    }
    assert(all(1).isInstanceOf[AcceptedRecord], "the run continues")
  }

  // ---- R2 ----------------------------------------------------------------------------------------

  test("R2: no suffix logic: digits stay in rawName and normalizedName, and the suffix is None") {
    Vector("Hai Jin 0001", "Yu Zhang 0027", "Name 12", "Name 0001 Jr.").foreach { name =>
      val body = s"<author>$name</author><title>T</title>"
      val AcceptedRecord(work, _, _) = accepted(inproceedings("k/1", body))
      val mention = work.authors.head
      assertResult(name)(mention.rawName)
      assertResult(name.toLowerCase(Locale.ROOT))(mention.normalizedName)
      assertResult(None)(mention.homonymSuffix)
    }
  }

  // ---- R3 ----------------------------------------------------------------------------------------

  private def doiOf(xml: String): (Option[String], CounterTally) = {
    val AcceptedRecord(work, _, tally) = accepted(xml)
    (work.doi, tally)
  }

  private def assertOutcome(tally: CounterTally, expected: CounterName): Unit =
    DblpCounters.DoiOutcomes.foreach { name =>
      assertResult(if (name == expected) 1L else 0L, name.name)(tally(name))
    }

  test("R3 populated: exactly one distinct shaped value") {
    val (doi, tally) = doiOf(inproceedings("k/1", links("https://doi.org/10.1145/ABC.1")))
    assertResult(Some("10.1145/abc.1"))(doi)
    assertOutcome(tally, DblpCounters.DoiPopulated)
  }

  test("R3 populated: one shaped value among landing pages") {
    val body = links("https://example.invalid/a", "https://doi.org/10.1/x", "db/a.html")
    val (doi, tally) = doiOf(inproceedings("k/1", body))
    assertResult(Some("10.1/x"))(doi)
    assertOutcome(tally, DblpCounters.DoiPopulated)
    assertResult(3L)(tally(DblpCounters.LinkValuesInspected))
    assertResult(1L)(tally(DblpCounters.LinkValuesDoiShaped))
    assertResult(0L)(tally(DblpCounters.LinkValuesLexicalLeft))
  }

  test("R3: a shaped value in a url child counts the same as in an ee child") {
    val (doi, _) = doiOf(inproceedings("k/1", "<title>T</title><url>doi:10.1/x</url>"))
    assertResult(Some("10.1/x"))(doi)
  }

  test("R3: equivalent values under different wrappers deduplicate to one") {
    val body = links(
      "https://doi.org/10.1145/ABC",
      "http://doi.org/10.1145/abc",
      "https://dx.doi.org/10.1145/Abc",
      "http://dx.doi.org/10.1145/abc",
      "doi:10.1145/ABC",
      "10.1145/abc",
      "HTTPS://DOI.ORG/10.1145/aBc"
    )
    val AcceptedRecord(work, _, tally) = accepted(inproceedings("k/1", body))
    assertResult(Some("10.1145/abc"))(work.doi)
    assertOutcome(tally, DblpCounters.DoiPopulated)
    assertResult(7L)(tally(DblpCounters.LinkValuesDoiShaped))
    assertResult(7)(work.sourceUrls.size)
  }

  test("R3 multiple: two distinct shaped values leave doi absent, and neither is chosen") {
    val body = links("https://doi.org/10.1/a", "https://doi.org/10.1/b")
    val AcceptedRecord(work, _, tally) = accepted(inproceedings("k/1", body))
    assertResult(None)(work.doi)
    assertOutcome(tally, DblpCounters.MultiDoiWork)
    assertResult(2L)(tally(DblpCounters.LinkValuesDoiShaped))
    assertResult(2)(work.sourceUrls.size)
  }

  test("R3 multiple: order does not matter, and equal values count once") {
    val a = "https://doi.org/10.1/a"
    val b = "https://doi.org/10.1/b"
    val (doi, tally) = doiOf(inproceedings("k/1", links(b, a, "doi:10.1/A")))
    assertResult(None)(doi)
    assertOutcome(tally, DblpCounters.MultiDoiWork)
  }

  test("R3 above limit: one shaped value whose normalized form outgrows the token limit") {
    // U+0130 lower-cases to two code units, so a value within the limit can normalize above it.
    val value = "https://doi.org/10.1234/" + ("İ" * 480)
    assert(Text.isToken(value), "the raw value stays a token, so the record is accepted")
    val lexical = TextNormalization.lexicalDoi(value).toOption.get
    assert(lexical.hasDoiShape)
    assert(lexical.normalized.length > Limits.MaxTokenLength)
    val AcceptedRecord(work, _, tally) = accepted(inproceedings("k/1", links(value)))
    assertResult(None)(work.doi)
    assertResult(Vector(value))(work.sourceUrls)
    assertOutcome(tally, DblpCounters.DoiAboveTokenLimit)
  }

  test("R3 contract invalid: one shaped value within the length that is not a token") {
    assertResult(DoiOutcome.ContractInvalid)(DoiOutcome.decide(Vector("10.1/a b")))
    assertResult(DblpCounters.DoiContractInvalid)(DoiOutcome.ContractInvalid.counter)
  }

  test("R3 none: no shaped value") {
    val (doi, tally) = doiOf(inproceedings("k/1", links("https://example.invalid/10.1/x")))
    assertResult(None)(doi)
    assertOutcome(tally, DblpCounters.DoiNotShaped)
    val (none, empty) = doiOf(inproceedings("k/2"))
    assertResult(None)(none)
    assertOutcome(empty, DblpCounters.DoiNotShaped)
  }

  test("R3 decide: each outcome, directly") {
    assertResult(DoiOutcome.NotShaped)(DoiOutcome.decide(Vector.empty))
    assertResult(DoiOutcome.Populated("10.1/x"))(DoiOutcome.decide(Vector("10.1/x")))
    assertResult(DoiOutcome.Multiple)(DoiOutcome.decide(Vector("10.1/x", "10.1/y")))
    assertResult(DoiOutcome.AboveLimit)(
      DoiOutcome.decide(Vector("10.1/" + ("x" * Limits.MaxTokenLength)))
    )
    val atLimit = "10.1/" + ("x" * (Limits.MaxTokenLength - 5))
    assertResult(DoiOutcome.Populated(atLimit))(DoiOutcome.decide(Vector(atLimit)))
  }

  test("R3: a wrapper with nothing after it is a counted Left and not a DOI, on an accepted work") {
    val value = "https://doi.org/"
    assert(Text.isToken(value))
    assert(TextNormalization.lexicalDoi(value).isLeft)
    val AcceptedRecord(work, _, tally) = accepted(inproceedings("k/1", links(value)))
    assertResult(None)(work.doi)
    assertResult(Vector(value))(work.sourceUrls)
    assertResult(1L)(tally(DblpCounters.LinkValuesLexicalLeft))
    assertOutcome(tally, DblpCounters.DoiNotShaped)
  }

  test("R3: a Left on a value that is not a token is counted, and the record is rejected") {
    val xml = inproceedings("k/1", "<title>T</title><ee>a b</ee>")
    assertResult(RejectReason.SourceUrlNotToken)(reasonOf(xml))
    val tally = counted(xml)
    assertResult(1L)(tally(DblpCounters.LinkValuesLexicalLeft))
    assertResult(1L)(tally(DblpCounters.LinkValuesInspected))
    DblpCounters.DoiOutcomes.foreach(name => assertResult(0L, name.name)(tally(name)))
  }

  test("R3: a surrounded shaped value is not a token, so it is rejected and no DOI is made") {
    val xml = inproceedings("k/1", "<title>T</title><ee> https://doi.org/10.1/x </ee>")
    assertResult(RejectReason.SourceUrlNotToken)(reasonOf(xml))
    assertResult(0L)(counted(xml)(DblpCounters.LinkValuesLexicalLeft))
  }

  test("the five R3 counters partition accepted works, and rejected works count in none") {
    val records = Vector(
      inproceedings("p/1", links("https://doi.org/10.1/a")),
      inproceedings("p/2", links("doi:10.1/b", "https://example.invalid/x")),
      inproceedings("m/1", links("https://doi.org/10.1/a", "https://doi.org/10.1/b")),
      inproceedings("l/1", links("https://doi.org/10.1234/" + ("İ" * 480))),
      inproceedings("n/1", links("https://example.invalid/x")),
      inproceedings("n/2"),
      inproceedings("r/1", "<title>T</title><ee>a b</ee>"),
      record("www", "r/2", links("https://doi.org/10.1/a")),
      "<title>not a record type</title>"
    )
    val all = outcomes(utf8(doc(records.mkString("\n"))))
    val tally = totals(all)
    assertResult(6L)(tally(DblpCounters.Accepted))
    assertResult(3L)(tally(DblpCounters.Rejected))
    assertResult(2L)(tally(DblpCounters.DoiPopulated))
    assertResult(1L)(tally(DblpCounters.MultiDoiWork))
    assertResult(1L)(tally(DblpCounters.DoiAboveTokenLimit))
    assertResult(0L)(tally(DblpCounters.DoiContractInvalid))
    assertResult(2L)(tally(DblpCounters.DoiNotShaped))
    assertResult(tally(DblpCounters.Accepted))(DblpCounters.DoiOutcomes.map(tally(_)).sum)
    assertResult(tally(DblpCounters.Input))(
      tally(DblpCounters.Accepted) + tally(DblpCounters.Rejected)
    )
    assertResult(9L)(tally(DblpCounters.Input))
  }

  // ---- provenance --------------------------------------------------------------------------------

  test("provenance names the job, one source, the run and the policy, on every record") {
    val AcceptedRecord(work, venue, _) = accepted(inproceedings("k/1", fullBody))
    (work.provenance +: work.authors.map(_.provenance)).foreach { p =>
      assertResult("DblpExtractJob")(p.producer)
      assertResult(1)(p.sources.size)
      assertResult(SourceType.Dblp)(p.sources.head.sourceType)
      assertResult(snapshot)(p.sources.head.snapshot)
      assertResult("k/1")(p.sources.head.recordId)
      assertResult(None)(p.sourcesPointer)
      assertResult(runId)(p.runId)
      assertResult(Some("dblp-slice-v2"))(p.policyVersion)
      assertResult(None)(p.modelVersion)
      assertResult(None)(p.promptVersion)
    }
  }

  test("a venue's provenance is a pointer to the join on venueId, with no source list") {
    val AcceptedRecord(_, venue, _) = accepted(inproceedings("k/1", fullBody))
    val provenance = venue.get.provenance
    assertResult("DblpExtractJob")(provenance.producer)
    assertResult(Vector.empty)(provenance.sources)
    assertResult(Some("works-by-venueId:" + venue.get.venueId.value))(provenance.sourcesPointer)
    assertResult(runId)(provenance.runId)
    assertResult(Some("dblp-slice-v2"))(provenance.policyVersion)
  }

  test("a venue line does not depend on which work it came from") {
    val body = "<title>T</title><booktitle>Same</booktitle>"
    val AcceptedRecord(_, a, _) = accepted(inproceedings("k/1", body))
    val AcceptedRecord(_, b, _) = accepted(inproceedings("k/2", body))
    assertResult(a.map(scholarchain.domain.Venue.write))(b.map(scholarchain.domain.Venue.write))
  }

  test("attributes are counted on the record and inside it, and key and orcid are not") {
    val body = """<author orcid="o" x="1">A</author><title b="2">T <i c="3">t</i></title>"""
    val xml = s"""<inproceedings key="k/1" mdate="d">$body</inproceedings>"""
    assertResult(4L)(counted(xml)(DblpCounters.UnmappedAttribute))
  }

  test("orcid is mapped only on an author, and key only on the record") {
    val body = """<title orcid="o" key="k">T</title>"""
    assertResult(2L)(counted(inproceedings("k/1", body))(DblpCounters.UnmappedAttribute))
  }

  test("no record holds a path, a host, or the input's location") {
    val location = repositoryRoot.toString
    val bytes = repositoryBytes("datasets/samples/fixtures/dblp-seed-works.synthetic.xml")
    outcomes(bytes).foreach {
      case AcceptedRecord(work, venue, _) =>
        val line = WorkRecord.write(work) + venue.map(scholarchain.domain.Venue.write).getOrElse("")
        assert(!line.contains(location), line)
        assert(!line.contains("dblp-seed-works"), line)
        assert(!line.contains("file:"), line)
      case RejectedRecord(reject, _) =>
        val line = RejectRecord.write(reject)
        assert(!line.contains(location), line)
        assert(!line.contains("dblp-seed-works"), line)
    }
  }

  test("nothing here decides an identity: a shared ORCID and a shared name stay two mentions") {
    val shared = """<author orcid="9999-9999-9999-0001">Same Name</author><title>T</title>"""
    val all = outcomes(utf8(doc(inproceedings("k/1", shared) + inproceedings("k/2", shared))))
    val mentions = all.collect { case AcceptedRecord(work, _, _) => work.authors.head }
    assertResult(2)(mentions.map(_.mentionId).distinct.size)
    assertResult(Vector("Same Name", "Same Name"))(mentions.map(_.rawName))
  }

  test("an extraction context refuses a bad job or snapshot before any record") {
    val plan = planned(utf8(doc("")))
    def attempt(job: String, label: String) = ExtractionContext.create(
      job,
      label,
      runId,
      plan.offsetBasis,
      plan.header.encoding,
      plan.entityTable,
      recordLimits
    )
    assert(attempt("job", "snap").isRight)
    assert(attempt("bad job", "snap").isLeft)
    assert(attempt("job", "bad snap").isLeft)
    assert(attempt(null, "snap").isLeft)
    assert(attempt("job", null).isLeft)
  }
}
