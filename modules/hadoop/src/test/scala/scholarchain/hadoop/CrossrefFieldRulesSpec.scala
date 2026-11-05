package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  IdentifierNamespace,
  SourceRef,
  SourceSubjectKind,
  SourceType,
  StableIds,
  TextNormalization,
  Venue
}

import DblpTestSupport.utf8
import CrossrefTestSupport.*
import SourceRejectReason.*

// The CROSSREF field rules, year rule and reject precedence of phase-4g/16 §2-§4, as amended by 17
// §7, §8 and §10 and the rulings of 23, line by line, without Hadoop. EVERY INPUT HERE IS
// SYNTHETIC: each test is DEFENSIVE, and none is evidence about the acquired sample. The OBSERVED
// checks are in CrossrefTrackedInputsSpec.
class CrossrefFieldRulesSpec extends AnyFunSuite {
  private val T = CrossrefFieldTally

  private def reason(text: String): SourceRejectReason = rejected(text).reason

  private def path(text: String): Option[String] = rejected(text).fieldPath

  private def tally(text: String, name: String): Long = assemble(text)._2(name)

  // A JSON escape written as `~u0000`, so that no Scala literal can turn it into a raw character.
  private def j(text: String): String = text.replace("~", "\\")

  private def work(text: String) = bundleOf(accepted(text)).work

  // ---- the accepted record ---------------------------------------------------------------------

  test("DEFENSIVE: a minimal line gives the D-C1 invariants, the fixed values and provenance") {
    val a = accepted(line("10.5555/c1"))
    val b = bundleOf(a)
    val w = b.work
    assertResult("W|crossref:10.5555/c1")(a.workKey)
    assertResult("crossref:10.5555/c1")(w.workId.value)
    assertResult(SourceType.Crossref)(w.source)
    assertResult("10.5555/c1")(w.sourceRecordId)
    assertResult(Some("10.5555/c1"))(w.doi)
    assertResult(("T", "t"))((w.title, w.normalizedTitle))
    assertResult(None)(w.year)
    assertResult(None)(w.venueId)
    assertResult(None)(w.arxivId)
    assertResult(None)(w.abstractTextRef)
    assertResult(None)(w.recordType)
    assertResult(Vector.empty)(w.sourceUrls)
    assertResult(Vector.empty)(w.authors)
    assertResult(None)(a.venue)
    assertResult(Vector.empty)(b.associations)
    val p = w.provenance
    assertResult(SourceJobNames.Normalize)(p.producer)
    assertResult(
      Vector(SourceRef.create(SourceType.Crossref, snapshot, "10.5555/c1").toOption.get)
    )(p.sources)
    assertResult(None)(p.sourcesPointer)
    assertResult(Some(CrossrefWorkAssembly.PolicyVersion))(p.policyVersion)
    assertResult("crossref-slice-v1")(CrossrefWorkAssembly.PolicyVersion)
    assertResult(DblpTestSupport.runId)(p.runId)
    val doi = b.assertions.loneElement
    assertResult(SourceSubjectKind.Work)(doi.subjectKind)
    assertResult(w.workId.value)(doi.subjectId)
    assertResult(IdentifierNamespace.Doi)(doi.namespace)
    assertResult("DOI")(doi.sourcePath)
    assertResult("10.5555/c1")(doi.rawValue)
    assertResult(Some("10.5555/c1"))(doi.normalizedValue)
    assertResult(p)(doi.provenance)
    val c = a.counters
    assertResult(1L)(c(CrossrefCounters.Input))
    assertResult(1L)(c(CrossrefCounters.Accepted))
    assertResult(1L)(c(CrossrefCounters.AssertionsDoi))
    assertResult(1L)(c(CrossrefCounters.YearAbsent))
    assertResult(1L)(c(CrossrefCounters.VenueAbsent))
    assertResult(1L)(c(CrossrefCounters.AuthorlessWorks))
    assertResult(0L)(c(CrossrefCounters.Mentions))
    assert(c.values.keySet.forall(CrossrefCounters.Catalog.contains), c)
  }

  private implicit class Lone[A](v: Vector[A]) {
    def loneElement: A = { assertResult(1, v)(v.size); v.head }
  }

  // ---- DOI (16 §2, 17 §10) ---------------------------------------------------------------------

  test("DEFENSIVE: DOI absent, null, wrong type, control, surrogate and helper Lefts") {
    val missing = rejected("""{"title":["T"]}""")
    assertResult(MissingId)(missing.reason)
    assertResult(Some("DOI"))(missing.fieldPath)
    assertResult(None)(missing.key)
    assertResult(1L)(
      assemble("""{"title":["T"]}""")._1.counters(CrossrefCounters.MissingKey)
    )
    assertResult(MalformedField)(reason("""{"DOI":null,"title":["T"]}"""))
    assertResult(MalformedField)(reason("""{"DOI":10.5555,"title":["T"]}"""))
    assertResult(MalformedField)(reason("""{"DOI":["10.5555/x"],"title":["T"]}"""))
    assertResult(InvalidText)(reason(j(line("10.5555/a~u0009b"))))
    assertResult(InvalidText)(reason(j(line("10.5555/a~u0000b"))))
    assertResult(InvalidText)(reason(j(line("10.5555/a~ud800b"))))
    Vector(
      "https://doi.org/10.5555/x",
      "doi:10.5555/x",
      " 10.5555/x",
      "10.5555/x ",
      "",
      "   ",
      "not-a-doi",
      "10.5555/" + "x" * 505
    ).foreach(raw => assertResult(InvalidAnchor, raw)(reason(line(raw))))
    assertResult(Some("DOI"))(path(line("doi:10.5555/x")))
  }

  test("DEFENSIVE: an upper-case DOI is folded for the ID and kept raw in its assertion") {
    val a = accepted(line("10.5555/ABC"))
    val b = bundleOf(a)
    assertResult("crossref:10.5555/abc")(b.work.workId.value)
    assertResult(Some("10.5555/abc"))(b.work.doi)
    assertResult("10.5555/abc")(b.work.sourceRecordId)
    assertResult("10.5555/ABC")(b.assertions.head.rawValue)
    assertResult(Some("10.5555/abc"))(b.assertions.head.normalizedValue)
    assertResult(1L)(tally(line("10.5555/ABC"), T.DoiRawDiffersFromNormalized))
    assertResult(0L)(tally(line("10.5555/abc"), T.DoiRawDiffersFromNormalized))
  }

  // ---- title -----------------------------------------------------------------------------------

  test("DEFENSIVE: title is the first non-blank member, raw, with no decoding and no fallback") {
    assertResult("A &amp;#x2019; b")(
      work(j("""{"DOI":"10.5555/t","title":["A &amp;#x2019; b"]}""")).title
    )
    val multi = """{"DOI":"10.5555/t","title":[null,"","First","Second","Third"]}"""
    assertResult("First")(work(multi).title)
    assertResult(2L)(tally(multi, T.TitleExtraMember))
    assertResult(1L)(tally(multi, T.NullMemberTitle))
    assertResult(1L)(tally(multi, T.BlankMemberTitle))
    assertResult(MissingTitle)(reason("""{"DOI":"10.5555/t"}"""))
    assertResult(MissingTitle)(reason("""{"DOI":"10.5555/t","title":[]}"""))
    assertResult(MissingTitle)(reason("""{"DOI":"10.5555/t","title":["",null," "]}"""))
    assertResult(2L)(tally("""{"DOI":"10.5555/t","title":["",null," "]}""", T.BlankMemberTitle))
    assertResult(MalformedField)(reason("""{"DOI":"10.5555/t","title":null}"""))
    assertResult(MalformedField)(reason("""{"DOI":"10.5555/t","title":"T"}"""))
    assertResult(MalformedField)(reason("""{"DOI":"10.5555/t","title":["T",1]}"""))
    assertResult(Some("title[1]"))(path("""{"DOI":"10.5555/t","title":["T",1]}"""))
    assertResult(InvalidText)(reason(j("""{"DOI":"10.5555/t","title":["a~u0000b"]}""")))
    // Wrong type wins over invalid text inside one field.
    assertResult(MalformedField)(reason(j("""{"DOI":"10.5555/t","title":["a~u0000b",{}]}""")))
  }

  // ---- container-title (F-3, H-G3) -------------------------------------------------------------

  test("DEFENSIVE: the venue is the first non-blank container-title, raw; the rest are counted") {
    val text = line(
      "10.5555/v",
      """"container-title":[null,"","Series  Name","The Book"]"""
    )
    val a = accepted(text)
    val (key, venueLine) = a.venue.get
    val venue = Venue.read(venueLine).fold(e => fail(e.mkString), identity)
    assertResult("Series  Name")(venue.name)
    assertResult(TextNormalization.folded("Series  Name").toOption.get)(venue.normalizedName)
    assertResult("series name")(venue.normalizedName)
    assertResult(
      StableIds.venueIdFromName(SourceType.Crossref, "series name").toOption.get
    )(venue.venueId)
    assertResult("V|" + venue.venueId.value)(key)
    assertResult(None)(venue.venueType)
    assertResult(Vector.empty)(venue.externalIds)
    assertResult(Vector.empty)(venue.provenance.sources)
    assertResult(Some("works-by-venueId:" + venue.venueId.value))(venue.provenance.sourcesPointer)
    assertResult(Some("crossref-slice-v1"))(venue.provenance.policyVersion)
    assertResult(Some(venue.venueId))(bundleOf(a).work.venueId)
    assertResult(1L)(tally(text, T.ContainerTitleExtraMember))
    assertResult(1L)(tally(text, T.NullMemberContainerTitle))
    assertResult(1L)(tally(text, T.BlankMemberContainerTitle))
    assertResult(1L)(a.counters(CrossrefCounters.VenuePopulated))
  }

  test("DEFENSIVE: container-title absent, null, all blank, and wrong types") {
    assertResult(1L)(tally(line(), T.missing("CONTAINER_TITLE")))
    val nul = line(rest = """"container-title":null""")
    assertResult(1L)(tally(nul, T.nul("CONTAINER_TITLE")))
    assertResult(None)(accepted(nul).venue)
    val blanks = line(rest = """"container-title":[""," "]""")
    assertResult(1L)(tally(blanks, T.blank("CONTAINER_TITLE")))
    assertResult(2L)(tally(blanks, T.BlankMemberContainerTitle))
    assertResult(None)(work(blanks).venueId)
    assertResult(1L)(accepted(blanks).counters(CrossrefCounters.VenueAbsent))
    assertResult(MalformedField)(reason(line(rest = """"container-title":"X"""")))
    assertResult(MalformedField)(reason(line(rest = """"container-title":[true]""")))
    assertResult(InvalidText)(reason(j(line(rest = """"container-title":["~ud800"]"""))))
  }

  // ---- type --------------------------------------------------------------------------------------

  test("DEFENSIVE: type is copied raw; missing, null and blank are tallies; an unknown is kept") {
    assertResult(Some("posted-content-x"))(
      work(line(rest = """"type":"posted-content-x"""")).recordType
    )
    assertResult(1L)(tally(line(), T.missing("TYPE")))
    assertResult(1L)(tally(line(rest = """"type":null"""), T.nul("TYPE")))
    assertResult(1L)(tally(line(rest = """"type":" """"), T.blank("TYPE")))
    assertResult(None)(work(line(rest = """"type":" """")).recordType)
    assertResult(MalformedField)(reason(line(rest = """"type":1""")))
  }

  // ---- the year rule (16 §3, 17 §10) -------------------------------------------------------------

  private def issued(parts: String, more: String = ""): String = {
    val tail = if (more.isEmpty) "" else "," + more
    line(rest = s""""issued":{"date-parts":$parts}$tail""")
  }

  test("DEFENSIVE: the year comes only from issued.date-parts[0][0], every 17 §10 outcome") {
    assertResult(Some(2014))(work(issued("[[2014]]")).year)
    assertResult(1L)(accepted(issued("[[2014]]")).counters(CrossrefCounters.YearPopulated))
    assertResult(None)(work(issued("[[null]]")).year)
    assertResult(1L)(tally(issued("[[null]]"), T.IssuedYearNull))
    assertResult(1L)(accepted(issued("[[null]]")).counters(CrossrefCounters.YearAbsent))
    assertResult(Some(2017))(work(issued("[[2017,null]]")).year)
    assertResult(1L)(tally(issued("[[2017,null]]"), T.IssuedDatePrecisionDropped))
    assertResult(1L)(tally(issued("[[2018,2,5]]"), T.IssuedDatePrecisionDropped))
    assertResult(0L)(tally(issued("[[2018]]"), T.IssuedDatePrecisionDropped))
    assertResult(Some(2001))(work(issued("[[2001],[2002]]")).year)
    assertResult(1L)(tally(issued("[[2001],[2002]]"), T.IssuedExtraDateParts))
    Vector("[[999]]", "[[10000]]", "[[-2014]]", "[[0]]").foreach(p =>
      assertResult(InvalidYear, p)(reason(issued(p)))
    )
    Vector("[[\"2014\"]]", "[[2014.0]]", "[[2.014e3]]", "[[true]]", "[[[2014]]]").foreach(p =>
      assertResult(MalformedField, p)(reason(issued(p)))
    )
    Vector("[]", "[[]]", "null", "2014", "[2014]").foreach(p =>
      assertResult(MalformedField, p)(reason(issued(p)))
    )
    assertResult(MalformedField)(reason(line(rest = """"issued":{}""")))
    assertResult(MalformedField)(reason(line(rest = """"issued":[[2014]]""")))
    assertResult(None)(work(line()).year)
    assertResult(1L)(tally(line(), T.missing("ISSUED")))
    assertResult(None)(work(line(rest = """"issued":null""")).year)
    assertResult(1L)(tally(line(rest = """"issued":null"""), T.nul("ISSUED")))
  }

  test("DEFENSIVE: [[null]] with a published-print year still gives no year") {
    val text = issued("[[null]]", """"published-print":{"date-parts":[[2003]]}""")
    assertResult(None)(work(text).year)
    assertResult(1L)(tally(text, T.YearOnlyInPublishedDates))
    assertResult(1L)(tally(text, T.IssuedYearNull))
    assertResult(0L)(tally(text, T.YearConflictPublishedPrint))
    val online = line(rest = """"published-online":{"date-parts":[[2016,2,5]]}""")
    assertResult(None)(work(online).year)
    assertResult(1L)(tally(online, T.YearOnlyInPublishedDates))
  }

  test("DEFENSIVE: no year is ever taken from created or from the DOI text") {
    val text = line(
      "10.5555/2002.1",
      """"issued":{"date-parts":[[null]]},"created":{"date-parts":[[2003,6,25]]}"""
    )
    assertResult(None)(work(text).year)
    assertResult(0L)(tally(text, T.YearOnlyInPublishedDates))
  }

  test("DEFENSIVE: published dates are compared with issued, tallied, never resolved") {
    val text = issued(
      "[[2014]]",
      """"published-print":{"date-parts":[[2015]]},"published-online":{"date-parts":[[2016,2,5]]}"""
    )
    assertResult(Some(2014))(work(text).year)
    assertResult(1L)(tally(text, T.YearConflictPublishedPrint))
    assertResult(1L)(tally(text, T.YearConflictPublishedOnline))
    assertResult(2L)(tally(text, T.NotStoredField))
    val same = issued("[[2014]]", """"published-print":{"date-parts":[[2014,3]]}""")
    assertResult(0L)(tally(same, T.YearConflictPublishedPrint))
    Vector(
      """{"date-parts":[[null]]}""",
      """{"date-parts":[]}""",
      """{"date-parts":[["2015"]]}""",
      """{}""",
      """[[2015]]""",
      """"2015""""
    ).foreach { shape =>
      val t = issued("[[2014]]", s""""published-print":$shape""")
      assertResult(2014, shape)(work(t).year.get)
      assertResult(1L, shape)(tally(t, T.NotStoredFieldUnreadable))
      assertResult(1L, shape)(tally(t, T.NotStoredField))
      assertResult(0L, shape)(tally(t, T.YearConflictPublishedPrint))
    }
    assertResult(1L)(tally(line(), T.missing("PUBLISHED_PRINT")))
    assertResult(1L)(tally(line(), T.missing("PUBLISHED_ONLINE")))
    val nul = line(rest = """"published-online":null""")
    assertResult(1L)(tally(nul, T.nul("PUBLISHED_ONLINE")))
    assertResult(0L)(tally(nul, T.NotStoredFieldUnreadable))
  }

  // ---- the read-only fields (17 §8, §10) ---------------------------------------------------------

  private val readable =
    """"created":{"date-parts":[[2006,9,9]],"date-time":"2006-09-09T11:04:33Z","timestamp":1},""" +
      """"deposited":{"date-parts":[[2019,4,6]],"date-time":"2019-04-06T03:02:34Z","timestamp":1},""" +
      """"indexed":{"date-parts":[[2026,10,25]]},"member":"297","prefix":"10.1007",""" +
      """"publisher":"P","is-referenced-by-count":93"""

  test("DEFENSIVE: each present read-only key counts NOT_STORED_FIELD once; nothing is stored") {
    val text = line(rest = readable)
    assertResult(7L)(tally(text, T.NotStoredField))
    assertResult(0L)(tally(text, T.NotStoredFieldUnreadable))
    assertResult(work(line()))(work(text))
    Vector(
      "CREATED",
      "DEPOSITED",
      "INDEXED",
      "MEMBER",
      "PREFIX",
      "PUBLISHER",
      "IS_REFERENCED_BY_COUNT"
    ).foreach(f => assertResult(1L, f)(tally(line(), T.missing(f))))
  }

  test(
    "DEFENSIVE: a read-only key of the wrong shape is NOT_STORED_FIELD_UNREADABLE, never a reject"
  ) {
    Vector(
      """"deposited":{"date-time":"2019-04-06 03:02:34"}""",
      """"deposited":{"date-time":"2019-04-06T03:02:34.5Z"}""",
      """"deposited":{"date-parts":[[2019]]}""",
      """"deposited":"2019-04-06T03:02:34Z"""",
      """"created":"2006"""",
      """"indexed":[1]""",
      """"member":297""",
      """"prefix":["10.1007"]""",
      """"publisher":{}""",
      """"is-referenced-by-count":"93"""",
      """"is-referenced-by-count":9.5"""
    ).foreach { field =>
      val t = line(rest = field)
      accepted(t)
      assertResult(1L, field)(tally(t, T.NotStoredFieldUnreadable))
      assertResult(1L, field)(tally(t, T.NotStoredField))
    }
    val nul = line(rest = """"deposited":null""")
    assertResult(1L)(tally(nul, T.nul("DEPOSITED")))
    assertResult(1L)(tally(nul, T.NotStoredField))
  }

  // ---- ISSN and ISBN (F-2, H-G1: counted loss) ---------------------------------------------------

  test("DEFENSIVE: ISSN and ISBN values are counted and never stored") {
    val text = line(rest = """"ISSN":["1234-5679",null,"","2049-3630"],"ISBN":["9780387234731"]""")
    val a = accepted(text)
    assertResult(2L)(tally(text, T.IssnNotStored))
    assertResult(1L)(tally(text, T.IsbnNotStored))
    assertResult(1L)(tally(text, T.NullMemberIssn))
    assertResult(1L)(tally(text, T.BlankMemberIssn))
    assertResult(0L)(tally(text, T.NotStoredField))
    assert(!a.bundle.contains("1234-5679") && !a.venue.exists(_._2.contains("1234-5679")))
    assertResult(work(line()))(work(text))
    assertResult(1L)(tally(line(), T.missing("ISSN")))
    assertResult(1L)(tally(line(), T.missing("ISBN")))
    assertResult(1L)(tally(line(rest = """"ISBN":null"""), T.nul("ISBN")))
    assertResult(1L)(tally(line(rest = """"ISBN":[null," "]"""), T.NullMemberIsbn))
    assertResult(1L)(tally(line(rest = """"ISBN":[null," "]"""), T.BlankMemberIsbn))
    assertResult(MalformedField)(reason(line(rest = """"ISSN":[12345679]""")))
    assertResult(Some("ISBN[1]"))(path(line(rest = """"ISBN":["1",{}]""")))
    assertResult(1L)(tally(line(rest = """"ISSN":"1234-5679""""), T.NotStoredFieldUnreadable))
  }

  // ---- authors (D-C2) ---------------------------------------------------------------------------

  test("DEFENSIVE: the four name cases, parts exactly as returned, and the mention identity") {
    val text = authored(
      "10.5555/a",
      """{"given":" Ann ","family":"Lee"}""",
      """{"family":"Vougiouklis Pavlos"}""",
      """{"given":"Solo"}""",
      """{"name":"The Consortium"}""",
      """{"given":"G","family":"F","name":"Ignored Org"}"""
    )
    val b = bundleOf(accepted(text))
    val ms = b.work.authors
    assertResult(Vector(" Ann  Lee", "Vougiouklis Pavlos", "Solo", "The Consortium", "G F"))(
      ms.map(_.rawName)
    )
    assertResult("ann lee")(ms(0).normalizedName)
    assertResult(Vector(0, 1, 2, 3, 4))(ms.map(_.position))
    ms.foreach { m =>
      assertResult(StableIds.mentionId(b.work.workId, m.position, m.rawName).toOption.get)(
        m.mentionId
      )
      assertResult(None)(m.homonymSuffix)
      assertResult(Vector.empty)(m.sourceAuthorIds)
      assertResult(b.work.provenance)(m.provenance)
    }
    val t = tallies(text)
    assertResult(Some(2L))(t.get(T.NamePartsNotStored))
    assertResult(Some(1L))(t.get(T.FamilyOnlyName))
    assertResult(Some(1L))(t.get(T.GivenOnlyName))
    assertResult(Some(1L))(t.get(T.OrganizationNameAuthor))
    assertResult(Some(1L))(t.get(T.NameWithGivenOrFamily))
    assertResult(Some(2L))(t.get(T.missing("GIVEN")))
    assertResult(Some(2L))(t.get(T.missing("FAMILY")))
    assertResult(5L)(accepted(text).counters(CrossrefCounters.Mentions))
  }

  test("DEFENSIVE: an author with no present part is BLANK_AUTHOR; it is never skipped") {
    assertResult(BlankAuthor)(reason(authored("10.5555/b", """{"given":" ","family":""}""")))
    assertResult(Some("author[1]"))(
      path(authored("10.5555/b", """{"family":"A"}""", """{"name":null}"""))
    )
    assertResult(BlankAuthor)(reason(authored("10.5555/b", "{}")))
    val t = assemble(authored("10.5555/b", """{"given":" ","family":"","name":" "}"""))._2
    assertResult(1L)(t(T.blank("GIVEN")))
    assertResult(1L)(t(T.blank("FAMILY")))
    assertResult(1L)(t(T.blank("NAME")))
    assertResult(1L)(t(T.RejectExcerptSuppressed))
  }

  test("DEFENSIVE: author containers and parts of the wrong type, null and invalid text") {
    assertResult(MalformedField)(reason(line(rest = """"author":{}""")))
    assertResult(MalformedField)(reason(authored("10.5555/c", "null")))
    assertResult(Some("author[0]"))(path(authored("10.5555/c", "null")))
    assertResult(MalformedField)(reason(authored("10.5555/c", """{"given":1,"family":"F"}""")))
    assertResult(Some("author[0].family"))(
      path(authored("10.5555/c", """{"given":"G","family":["F"]}"""))
    )
    assertResult(InvalidText)(reason(j(authored("10.5555/c", """{"family":"F~u0000"}"""))))
    val nul = authored("10.5555/c", """{"given":null,"family":"F","name":null}""")
    assertResult("F")(work(nul).authors.head.rawName)
    assertResult(1L)(tally(nul, T.nul("GIVEN")))
    assertResult(1L)(tally(nul, T.nul("NAME")))
  }

  test("DEFENSIVE: author absent, null or [] gives no mention and ZERO_AUTHOR_WORK") {
    Vector(line(), line(rest = """"author":null"""), line(rest = """"author":[]""")).foreach {
      text =>
        assertResult(Vector.empty, text)(work(text).authors)
        assertResult(1L, text)(tally(text, T.ZeroAuthorWork))
        assertResult(1L, text)(accepted(text).counters(CrossrefCounters.AuthorlessWorks))
    }
    assertResult(1L)(tally(line(), T.missing("AUTHOR")))
    assertResult(1L)(tally(line(rest = """"author":null"""), T.nul("AUTHOR")))
    assertResult(0L)(tally(line(rest = """"author":[]"""), T.missing("AUTHOR")))
  }

  test("DEFENSIVE: sequence is never an input; its states are tallied") {
    def seq(values: String*): String =
      authored("10.5555/s", values.map(v => s"""{"family":"F","sequence":$v}""")*)
    val noFirst = seq("\"additional\"")
    assertResult(1L)(tally(noFirst, T.NoFirstSequenceAuthor))
    assertResult(Vector(0))(work(noFirst).authors.map(_.position))
    val two = seq("\"first\"", "\"first\"")
    assertResult(1L)(tally(two, T.MultipleFirstSequence))
    assertResult(1L)(tally(two, T.FirstSequenceNotAtPosition0))
    val late = seq("\"additional\"", "\"first\"")
    assertResult(1L)(tally(late, T.FirstSequenceNotAtPosition0))
    assertResult(Vector("F", "F"))(work(late).authors.map(_.rawName))
    assertResult(work(seq("\"first\"", "\"additional\"")).authors.map(_.rawName))(
      work(late).authors.map(_.rawName)
    )
    assertResult(1L)(tally(seq("\"editor\""), T.SequenceUnknownValue))
    assertResult(1L)(tally(seq("\" \""), T.blank("SEQUENCE")))
    assertResult(1L)(tally(seq("null"), T.nul("SEQUENCE")))
    assertResult(1L)(tally(seq("1"), T.NotStoredFieldUnreadable))
    assertResult(2L)(tally(two, T.SequenceNotStored))
    assertResult(1L)(tally(authored("10.5555/s", """{"family":"F"}"""), T.missing("SEQUENCE")))
  }

  // ---- ORCID and authenticated-orcid (D-C4) -----------------------------------------------------

  private val orcid = "0000-0002-1825-0097"

  test("DEFENSIVE: ORCID is an assertion on the mention, raw kept, normalized when it can be") {
    val text = authored(
      "10.5555/o",
      s"""{"family":"A","ORCID":"https://orcid.org/$orcid"}""",
      s"""{"family":"B","ORCID":"$orcid"}""",
      """{"family":"C","ORCID":"https://orcid.org/0000-0002-1825-0098"}""",
      """{"family":"D","ORCID":"http://orcid.org/0000-0002-1825-0097"}"""
    )
    val b = bundleOf(accepted(text))
    val os = b.assertions.filter(_.namespace == IdentifierNamespace.Orcid)
    assertResult(
      Vector("author[0].ORCID", "author[1].ORCID", "author[2].ORCID", "author[3].ORCID")
    )(
      os.map(_.sourcePath)
    )
    assertResult(Vector(Some(orcid), Some(orcid), None, None))(os.map(_.normalizedValue))
    assertResult(s"https://orcid.org/$orcid")(os.head.rawValue)
    os.zipWithIndex.foreach { case (o, i) =>
      assertResult(SourceSubjectKind.Mention)(o.subjectKind)
      assertResult(b.work.authors(i).mentionId.value)(o.subjectId)
    }
    assertResult(2L)(tally(text, T.OrcidNotNormalized))
    assertResult(4L)(accepted(text).counters(CrossrefCounters.AssertionsOrcid))
    assert(b.work.authors.forall(_.sourceAuthorIds.isEmpty))
    assertResult(1L)(
      tally(authored("10.5555/o", """{"family":"A","ORCID":" "}"""), T.blank("ORCID"))
    )
    assertResult(1L)(
      tally(authored("10.5555/o", """{"family":"A","ORCID":null}"""), T.nul("ORCID"))
    )
    assertResult(InvalidText)(
      reason(j(authored("10.5555/o", s"""{"family":"A","ORCID":"$orcid~u000a"}""")))
    )
    assertResult(InvalidText)(
      reason(j(authored("10.5555/o", """{"family":"A","ORCID":"~udc00"}""")))
    )
    assertResult(MalformedField)(reason(authored("10.5555/o", """{"family":"A","ORCID":1}""")))
  }

  test("DEFENSIVE: authenticated-orcid is counted only; it is never mapped and never rejects") {
    def auth(v: String, withOrcid: Boolean = true) = {
      val o = if (withOrcid) s""","ORCID":"$orcid"""" else ""
      authored("10.5555/x", s"""{"family":"A"$o,"authenticated-orcid":$v}""")
    }
    assertResult(1L)(tally(auth("true"), T.AuthenticatedOrcidTrue))
    assertResult(1L)(tally(auth("false"), T.AuthenticatedOrcidFalse))
    assertResult(1L)(tally(auth("\"yes\""), T.AuthenticatedOrcidUnreadable))
    assertResult(1L)(tally(auth("null"), T.nul("AUTHENTICATED_ORCID")))
    assertResult(1L)(tally(auth("true", withOrcid = false), T.AuthenticatedOrcidWithoutOrcid))
    assertResult(0L)(tally(auth("true"), T.AuthenticatedOrcidWithoutOrcid))
    val bundles = Vector("true", "false", "\"yes\"", "null").map(v => accepted(auth(v)).bundle)
    assertResult(1)(bundles.distinct.size)
    assert(!bundles.head.contains("authenticated"))
    val absent = authored("10.5555/x", s"""{"family":"A","ORCID":"$orcid"}""")
    assertResult(bundles.head)(accepted(absent).bundle)
    assertResult(1L)(tally(absent, T.missing("AUTHENTICATED_ORCID")))
    assertResult(1L)(tally(absent, T.missing("AFFILIATION")))
  }

  // ---- affiliation and the DEFENSIVE ROR rule (F-6, F-7) ------------------------------------------

  test("DEFENSIVE: affiliation names go to affiliationsRaw in order; bad entries are tallied") {
    val text = authored(
      "10.5555/f",
      """{"family":"A","affiliation":[{"name":"Dept  One"},null,{},{"name":null},{"name":" "},""" +
        """{"name":"Two","place":["X"]}]}"""
    )
    val m = work(text).authors.head
    assertResult(Vector("Dept  One", "Two"))(m.affiliationsRaw)
    val t = tallies(text)
    assertResult(Some(1L))(t.get(T.NullMemberAffiliation))
    assertResult(Some(1L))(t.get(T.missing("AFFILIATION_NAME")))
    assertResult(Some(1L))(t.get(T.nul("AFFILIATION_NAME")))
    assertResult(Some(1L))(t.get(T.blank("AFFILIATION_NAME")))
    assertResult(Some(1L))(t.get(T.UnmappedNestedField))
    assertResult(1L)(
      tally(authored("10.5555/f", """{"family":"A","affiliation":null}"""), T.nul("AFFILIATION"))
    )
    assertResult(MalformedField)(
      reason(authored("10.5555/f", """{"family":"A","affiliation":{}}"""))
    )
    assertResult(MalformedField)(
      reason(authored("10.5555/f", """{"family":"A","affiliation":["x"]}"""))
    )
    assertResult(MalformedField)(
      reason(authored("10.5555/f", """{"family":"A","affiliation":[{"name":1}]}"""))
    )
  }

  test("DEFENSIVE: a ROR id entry gives an assertion on the mention with no normalized value") {
    val text = authored(
      "10.5555/r",
      """{"family":"A","affiliation":[{"name":"U","id":[""" +
        """{"id":"https://ror.org/02mhbdp94","id-type":"ROR","asserted-by":"publisher"},""" +
        """{"id":"grid.1","id-type":"GRID"},{"id":"x"},{"id-type":1}]}]}"""
    )
    val a = accepted(text)
    val b = bundleOf(a)
    val ror = b.assertions.filter(_.namespace == IdentifierNamespace.Ror).loneElement
    assertResult("author[0].affiliation[0].id[0].id")(ror.sourcePath)
    assertResult("https://ror.org/02mhbdp94")(ror.rawValue)
    assertResult(None)(ror.normalizedValue)
    assertResult(SourceSubjectKind.Mention)(ror.subjectKind)
    assertResult(b.work.authors.head.mentionId.value)(ror.subjectId)
    assertResult(1L)(a.counters(CrossrefCounters.AssertionsRor))
    assertResult(3L)(tally(text, T.AffiliationIdOtherType))
    assertResult(1L)(tally(text, T.UnmappedNestedField))
    assertResult(Vector("U"))(b.work.authors.head.affiliationsRaw)
    def entry(e: String) =
      authored("10.5555/r", s"""{"family":"A","affiliation":[{"name":"U","id":[$e]}]}""")
    assertResult(MalformedField)(reason(entry("""{"id":1,"id-type":"ROR"}""")))
    assertResult(Some("author[0].affiliation[0].id[0].id"))(
      path(entry("""{"id":null,"id-type":"ROR"}"""))
    )
    assertResult(1L)(tally(entry("""{"id":" ","id-type":"ROR"}"""), T.blank("AFFILIATION_ID")))
    assertResult(InvalidText)(reason(j(entry("""{"id":"r~u0000","id-type":"ROR"}"""))))
    assertResult(MalformedField)(reason(entry("\"x\"")))
    assertResult(MalformedField)(
      reason(authored("10.5555/r", """{"family":"A","affiliation":[{"id":{}}]}"""))
    )
  }

  // ---- role -------------------------------------------------------------------------------------

  test("DEFENSIVE: role is counted, never stored; another entry is ROLE_NOT_AUTHOR and kept") {
    val author = """{"vocabulary":"crossref","role":"author"}"""
    val ok = authored("10.5555/role", s"""{"family":"A","role":[$author]}""")
    assertResult(1L)(tally(ok, T.RoleNotStored))
    assertResult(0L)(tally(ok, T.RoleNotAuthor))
    val other = authored(
      "10.5555/role",
      s"""{"family":"A","role":[$author,{"vocabulary":"crossref","role":"editor"},1]}"""
    )
    assertResult(2L)(tally(other, T.RoleNotAuthor))
    assertResult(1)(work(other).authors.size)
    assertResult(work(ok))(work(other))
    assertResult(1L)(tally(authored("10.5555/role", """{"family":"A"}"""), T.missing("ROLE")))
    assertResult(1L)(
      tally(authored("10.5555/role", """{"family":"A","role":null}"""), T.nul("ROLE"))
    )
    assertResult(1L)(
      tally(
        authored("10.5555/role", """{"family":"A","role":"author"}"""),
        T.NotStoredFieldUnreadable
      )
    )
  }

  // ---- not-requested and unmapped keys ------------------------------------------------------------

  test("DEFENSIVE: not-requested keys are counted, never decoded; other keys are unmapped") {
    val text = line(
      rest = """"subject":["S"],"reference":[{"key":"r"}],"funder":null,"license":1,""" +
        """"abstract":"<jats:p>A</jats:p>","link":[],"x-new":1,"page":"1-2""""
    )
    val a = accepted(text)
    val t = tallies(text)
    Vector(
      T.SubjectNotProcessed,
      T.ReferenceNotProcessed,
      T.FunderNotProcessed,
      T.LicenseNotProcessed,
      T.AbstractNotProcessed,
      T.LinkNotProcessed
    ).foreach(n => assertResult(Some(1L), n)(t.get(n)))
    assertResult(Some(2L))(t.get(T.UnmappedTopLevelField))
    assertResult(work(line()))(bundleOf(a).work)
    assert(!a.bundle.contains("jats"))
    assertResult(1L)(
      tally(authored("10.5555/u", """{"family":"A","suffix":"Jr."}"""), T.UnmappedNestedField)
    )
  }

  // ---- precedence and bounds (16 §4) ----------------------------------------------------------------

  test("DEFENSIVE: line level: blank, BOM, invalid UTF-8, nesting, malformed JSON, not an object") {
    assertResult(BlankLine)(reason(" \t\r"))
    assertResult(InvalidEncoding)(reason("﻿" + line()))
    val invalid = assembler().assemble(
      SourceTestSupport
        .framed(utf8("{\"DOI\":\"") ++ Array(0xc3.toByte, 0x28.toByte) ++ utf8("\"}\n"))
        .head,
      new CrossrefFieldTallies
    )
    assertResult(InvalidEncoding)(invalid.asInstanceOf[CrossrefRejected].reject.reason)
    assertResult(JsonTooDeep)(reason(line(rest = s""""x":${"[" * 65}${"]" * 65}""")))
    assertResult(MalformedJson)(reason("""{"DOI":"10.5555/a","DOI":"10.5555/b","title":["T"]}"""))
    assertResult(MalformedJson)(reason(line() + " {}"))
    assertResult(NotAJsonObject)(reason("""["10.5555/a"]"""))
  }

  test("DEFENSIVE: pre-count bounds come before the field visit, in their order") {
    val small = SourceTestSupport.records.copy(
      maxAuthorsPerWork = 1,
      maxArrayMembers = 2,
      maxAssertionsPerWork = 2
    )
    def r(text: String) = rejected(text, small)
    assertResult(TooManyAuthors)(r(authored("10.5555/p", "1", "2")).reason)
    assertResult(Some("author"))(r(authored("10.5555/p", "1", "2")).fieldPath)
    Vector(
      """{"DOI":"10.5555/p","title":["a","b","c"]}""" -> "title",
      line("10.5555/p", """"container-title":["a","b","c"]""") -> "container-title",
      line("10.5555/p", """"ISSN":["a","b","c"]""") -> "ISSN",
      line("10.5555/p", """"ISBN":["a","b","c"]""") -> "ISBN",
      line("10.5555/p", """"issued":{"date-parts":[[1],[2],[3]]}""") -> "issued.date-parts",
      authored("10.5555/p", """{"affiliation":[1,2,3]}""") -> "author[0].affiliation",
      authored("10.5555/p", """{"role":[1,2,3]}""") -> "author[0].role",
      authored("10.5555/p", """{"affiliation":[{"id":[1,2,3]}]}""") -> "author[0].affiliation[0].id"
    ).foreach { case (text, at) =>
      val got = r(text)
      assertResult(TooManyArrayMembers, at)(got.reason)
      assertResult(Some(at))(got.fieldPath)
    }
    val ror = """{"id":"r","id-type":"ROR"}"""
    assertResult(TooManyAssertions)(
      r(
        authored("10.5555/p", s"""{"family":"A","ORCID":"x","affiliation":[{"id":[$ror]}]}""")
      ).reason
    )
    accepted(authored("10.5555/p", s"""{"family":"A","affiliation":[{"id":[$ror]}]}"""), small)
    // A pre-count bound wins over a field-visit failure on the same line.
    assertResult(TooManyAuthors)(r(s"""{"author":[1,2]}""").reason)
  }

  test("DEFENSIVE: BUNDLE_TOO_LARGE is the last check") {
    val tiny = SourceTestSupport.records.copy(maxBundleBytes = 64)
    assertResult(BundleTooLarge)(rejected(line(), tiny).reason)
  }

  test("DEFENSIVE: every Crossref reject has excerpt \"\", the raw DOI as key, and is counted") {
    val texts = Vector(
      " ",
      "[1]",
      """{"DOI":"10.5555/K","title":[],"abstract":"SENTINEL"}""",
      s"""{"DOI":"${"9" * 513}"}""",
      authored("10.5555/k", "{}")
    )
    texts.foreach { text =>
      val (outcome, t) = assemble(text)
      val r = outcome.asInstanceOf[CrossrefRejected]
      assertResult("", text)(r.reject.excerpt)
      assertResult(SourceType.Crossref)(r.reject.source)
      assertResult(snapshot)(r.reject.snapshot)
      assertResult(1L, text)(t(T.RejectExcerptSuppressed))
      assertResult(1L)(r.counters(CrossrefCounters.Rejected))
      assertResult(1L)(r.counters(CrossrefCounters.reject(r.reject.reason)))
      assert(!SourceRejectRecord.write(r.reject).contains("SENTINEL"))
    }
    assertResult(Some("10.5555/K"))(rejected(texts(2)).key)
    assertResult(None)(rejected(texts(3)).key)
    assertResult(Some("10.5555/k"))(rejected(texts(4)).key)
  }
}
