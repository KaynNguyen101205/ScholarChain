package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  IdentifierNamespace,
  Institution,
  SourceAssociationKind,
  SourceSubjectKind,
  Topic
}

import DblpTestSupport.utf8
import SourceTestSupport.*
import SourceRejectReason.*

// The field table and reject precedence of frozen design 08 §3 and addendum 11, line by line,
// without Hadoop. Every input is SYNTHETIC. Fixture-namespace IDs (fixture-openalex:*) appear
// only to show that they never become an anchor, entity or association.
class OpenAlexFieldRulesSpec extends AnyFunSuite {

  private def reason(text: String): SourceRejectReason = rejected(text).reason

  private def assertion(a: AcceptedWork, path: String) =
    bundleOf(a).assertions.find(_.sourcePath == path).getOrElse(fail("no assertion at " + path))

  private def tally(text: String, name: String): Long = assemble(text)._2(name)

  // A JSON escape written as `~u0000`, so that no Scala literal can turn it into a raw character.
  private def j(text: String): String = text.replace("~", "\\")

  // ---- 1. line level ----------------------------------------------------------------------------

  test("line level: blank, BOM, invalid UTF-8, nesting, malformed JSON, not an object") {
    assertResult(BlankLine)(reason(" \t\r"))
    assertResult(BlankLine)(reason(""))
    assertResult(InvalidEncoding)(reason("﻿" + work()))
    val invalid = assembler().assemble(
      framed(utf8("{\"id\":\"") ++ Array(0xc3.toByte, 0x28.toByte) ++ utf8("\"}\n")).head,
      new FieldTallies
    )
    assertResult(InvalidEncoding)(invalid.asInstanceOf[RejectedLine].reject.reason)
    val surrogate = assembler().assemble(
      framed(Array(0xed.toByte, 0xa0.toByte, 0x80.toByte, '\n'.toByte)).head,
      new FieldTallies
    )
    assertResult(InvalidEncoding)(surrogate.asInstanceOf[RejectedLine].reject.reason)
    val deep = "[" * 65 + "]" * 65
    assertResult(JsonTooDeep)(reason(deep))
    assertResult(JsonTooDeep)(reason(s"""{"id":"W1","x":$deep}"""))
    assertResult(MalformedJson)(reason("""{"id":"W1","id":"W2","title":"T"}"""))
    assertResult(MalformedJson)(reason(work() + " {}"))
    assertResult(MalformedJson)(reason("{\"id\":\"W1\u0000\",\"title\":\"T\"}"))
    assertResult(MalformedJson)(reason("{\"title\":\"a\tb\",\"id\":\"W1\"}"))
    assertResult(NotAJsonObject)(reason("[1]"))
    assertResult(NotAJsonObject)(reason("\"W1\""))
  }

  test("brackets inside strings do not count toward nesting depth") {
    accepted(work(rest = s""""title":"${"[" * 100}""""))
  }

  test("a CR before the LF is JSON whitespace") {
    accepted(work() + "\r")
  }

  // ---- 2. pre-count bounds, before any field is visited -----------------------------------------

  test("pre-count bounds reject before any field rule, even before MISSING_ID") {
    val limits = records.copy(
      maxAuthorsPerWork = 2,
      maxArrayMembers = 2,
      maxAssertionsPerWork = 3,
      maxAssociationsPerWork = 2
    )
    val three = (1 to 3).map(_ => """{"raw_author_name":"A"}""").mkString(",")
    assertResult(TooManyAuthors)(rejected(s"""{"authorships":[$three]}""", limits).reason)
    assertResult(TooManyArrayMembers)(rejected("""{"topics":[{},{},{}]}""", limits).reason)
    assertResult(TooManyArrayMembers)(
      rejected("""{"ids":{"a":"1","b":"2","c":"3"}}""", limits).reason
    )
    assertResult(TooManyAssertions)(
      rejected("""{"id":"W1","doi":"x","ids":{"a":"1","b":"2"}}""", limits).reason
    )
    assertResult(TooManyAssociations)(
      rejected("""{"topics":[{},{}],"primary_topic":{}}""", limits).reason
    )
    // A container of the wrong type counts as zero members; the field visit then rejects it.
    assertResult(MalformedField)(
      rejected(work(rest = """"title":"T","topics":"xxxx""""), limits).reason
    )
  }

  // ---- 3. the field visit -----------------------------------------------------------------------

  test("id: missing, null and blank are MISSING_ID; wrong type is MALFORMED_FIELD") {
    assertResult(MissingId)(reason("""{"title":"T"}"""))
    assertResult(MissingId)(reason("""{"id":null,"title":"T"}"""))
    assertResult(MissingId)(reason("""{"id":"\t","title":"T"}"""))
    assertResult(MalformedField)(reason("""{"id":1,"title":"T"}"""))
    assertResult(InvalidText)(reason(j("""{"id":"W1~u0007","title":"T"}""")))
  }

  test("id: the provider grammar is the only anchor rule; fixture IDs are INVALID_ANCHOR") {
    Vector(
      "fixture-openalex:W9000000001",
      "http://openalex.org/W1",
      "https://openalex.org/W1/",
      "https://openalex.org/w1",
      "openalex:W1",
      "https://openalex.org/A1",
      "W"
    ).foreach(id => assertResult(InvalidAnchor, id)(reason(s"""{"id":"$id","title":"T"}""")))
    val bare = accepted("""{"id":"W123","title":"T"}""")
    assertResult("W|openalex:W123")(bare.workKey)
    val url = accepted(work("W123"))
    assertResult("W|openalex:W123")(url.workKey)
    val id = assertion(url, "id")
    assertResult("https://openalex.org/W123")(id.rawValue)
    assertResult(Some("W123"))(id.normalizedValue)
    assertResult(IdentifierNamespace.OpenAlexWork)(id.namespace)
  }

  test("ids: members in document order, kept with their paths, none ever chosen") {
    val a = accepted(
      work(rest =
        """"title":"T","ids":{"openalex":"https://openalex.org/W2","doi":"https://doi.org/10.1/X","mag":"123","pmid":"p","pmcid":"c","arxiv_id":"2101.1"}"""
      )
    )
    val b = bundleOf(a)
    assertResult(
      Vector("id", "ids.openalex", "ids.doi", "ids.mag", "ids.pmid", "ids.pmcid", "ids.arxiv_id")
    )(b.assertions.map(_.sourcePath))
    assertResult(IdentifierNamespace.OpenAlexIdsOther)(assertion(a, "ids.arxiv_id").namespace)
    assertResult(None)(assertion(a, "ids.mag").normalizedValue)
    assertResult(Some("10.1/x"))(assertion(a, "ids.doi").normalizedValue)
    assert(b.assertions.forall(_.subjectKind == SourceSubjectKind.Work))
  }

  test("ids: ids.openalex is kept even when it differs or does not normalize, and counted") {
    val text = work(rest = """"title":"T","ids":{"openalex":"fixture-openalex:W9"}""")
    val (outcome, tallies) = assemble(text)
    val a = outcome.asInstanceOf[AcceptedWork]
    assertResult(None)(assertion(a, "ids.openalex").normalizedValue)
    assertResult(1L)(tallies(FieldTally.IdsOpenAlexNotNormalized))
    assertResult(1L)(tallies(FieldTally.IdsOpenAlexDiffers))
    val same = work(rest = """"title":"T","ids":{"openalex":"W1"}""")
    assertResult(0L)(tally(same, FieldTally.IdsOpenAlexDiffers))
    val other = work(rest = """"title":"T","ids":{"openalex":"W2"}""")
    assertResult(1L)(tally(other, FieldTally.IdsOpenAlexDiffers))
  }

  test("ids: wrong types, bad keys and malformed text reject the work") {
    assertResult(MalformedField)(reason(work(rest = """"title":"T","ids":[]""")))
    assertResult(MalformedField)(reason(work(rest = """"title":"T","ids":{"mag":123}""")))
    val badKey = rejected(work(rest = """"title":"T","ids":{"a.b":"1"}"""))
    assertResult(MalformedField)(badKey.reason)
    assertResult(Some("ids"))(badKey.fieldPath)
    assertResult(InvalidText)(reason(work(rest = """"title":"T","ids":{"mag":"1\n"}""")))
    assertResult(InvalidText)(reason(work(rest = s""""title":"T","ids":{"mag":"${"9" * 513}"}""")))
  }

  test("ids: missing, null and blank members are tallies, with no assertion") {
    val text = work(rest = """"title":"T","ids":{"openalex":null,"doi":" ","other":null}""")
    val (outcome, t) = assemble(text)
    assertResult(Vector("id"))(
      bundleOf(outcome.asInstanceOf[AcceptedWork]).assertions.map(_.sourcePath)
    )
    assertResult(1L)(t(FieldTally.nul("IDS_OPENALEX")))
    assertResult(1L)(t(FieldTally.blank("IDS_DOI")))
    assertResult(1L)(t(FieldTally.nul("IDS_OTHER")))
    assertResult(1L)(t(FieldTally.missing("IDS_MAG")))
    assertResult(1L)(tally(work(), FieldTally.missing("IDS")))
  }

  test(
    "title: missing, null, blank or folding to nothing is MISSING_TITLE; no display_name fallback"
  ) {
    assertResult(MissingTitle)(reason("""{"id":"W1","display_name":"D"}"""))
    assertResult(MissingTitle)(reason("""{"id":"W1","title":null,"display_name":"D"}"""))
    assertResult(MissingTitle)(reason("""{"id":"W1","title":"  "}"""))
    assertResult(MissingTitle)(reason(j("""{"id":"W1","title":"~u0085"}""")))
    assertResult(MalformedField)(reason("""{"id":"W1","title":1}"""))
    assertResult(InvalidText)(reason(j("""{"id":"W1","title":"a~u0000b"}""")))
    assertResult(InvalidText)(reason(j("""{"id":"W1","title":"a~ud800b"}""")))
    val a = accepted("""{"id":"W1","title":"  Mixed  Case "}""")
    assertResult("  Mixed  Case ")(bundleOf(a).work.title)
    assertResult("mixed case")(bundleOf(a).work.normalizedTitle)
  }

  test("display_name is not stored, and a difference from the title is a tally") {
    assertResult(1L)(
      tally(work(rest = """"title":"T","display_name":"D""""), FieldTally.TitleDisplayNameDiffers)
    )
    assertResult(0L)(
      tally(work(rest = """"title":"T","display_name":"T""""), FieldTally.TitleDisplayNameDiffers)
    )
    assertResult(MalformedField)(reason(work(rest = """"title":"T","display_name":[]""")))
  }

  test("type: blank, null and missing give no recordType and a tally") {
    assertResult(Some("article"))(
      bundleOf(accepted(work(rest = """"title":"T","type":"article""""))).work.recordType
    )
    assertResult(None)(
      bundleOf(accepted(work(rest = """"title":"T","type":" """"))).work.recordType
    )
    assertResult(1L)(tally(work(rest = """"title":"T","type":null"""), FieldTally.nul("TYPE")))
    assertResult(1L)(tally(work(rest = """"title":"T","type":"""""), FieldTally.blank("TYPE")))
  }

  test("publication_year: exactly four ASCII digits inside Limits, or INVALID_YEAR") {
    assertResult(Some(2005))(
      bundleOf(accepted(work(rest = """"title":"T","publication_year":2005"""))).work.year
    )
    assertResult(None)(
      bundleOf(accepted(work(rest = """"title":"T","publication_year":null"""))).work.year
    )
    Vector("2005.0", "2.005e3", "-2005", "999", "20050", "1e3").foreach { y =>
      assertResult(InvalidYear, y)(reason(work(rest = s""""title":"T","publication_year":$y""")))
    }
    assertResult(MalformedField)(reason(work(rest = """"title":"T","publication_year":"2005"""")))
  }

  test("doi: every DOI is an assertion, and the J01 R3 rule fills WorkRecord.doi") {
    val same = accepted(
      work(rest = """"title":"T","doi":"https://doi.org/10.1/A","ids":{"doi":"10.1/a"}""")
    )
    assertResult(Some("10.1/a"))(bundleOf(same).work.doi)
    assertResult(1L)(same.counters(SourceCounters.DoiPopulated))
    val two = accepted(
      work(rest = """"title":"T","doi":"https://doi.org/10.1/a","ids":{"doi":"10.1/b"}""")
    )
    assertResult(None)(bundleOf(two).work.doi)
    assertResult(1L)(two.counters(SourceCounters.MultiDoiWork))
    assertResult(2)(bundleOf(two).assertions.count(_.namespace == IdentifierNamespace.Doi))
    val unshaped = assemble(work(rest = """"title":"T","doi":"not a doi""""))
    assertResult(1L)(unshaped._1.counters(SourceCounters.DoiNotShaped))
    assertResult(1L)(unshaped._2(FieldTally.DoiNotNormalized))
    assertResult(None)(assertion(unshaped._1.asInstanceOf[AcceptedWork], "doi").normalizedValue)
    assertResult(MalformedField)(reason(work(rest = """"title":"T","doi":1""")))
  }

  test("authorships: missing, null and [] are zero-author works; members are positions") {
    Vector("", ""","authorships":null""", ""","authorships":[]""").foreach { extra =>
      val (outcome, t) = assemble(work(rest = """"title":"T"""" + extra))
      assertResult(0)(bundleOf(outcome.asInstanceOf[AcceptedWork]).work.authors.size)
      assertResult(1L)(t(FieldTally.ZeroAuthorWork))
    }
    val a = accepted(
      work(rest = """"title":"T","authorships":[{"raw_author_name":"A"},{"raw_author_name":"B"}]""")
    )
    assertResult(Vector(0, 1))(bundleOf(a).work.authors.map(_.position))
    assertResult(MalformedField)(reason(work(rest = """"title":"T","authorships":{}""")))
    val nullMember = rejected(work(rest = """"title":"T","authorships":[null]"""))
    assertResult(MalformedField)(nullMember.reason)
    assertResult(Some("authorships[0]"))(nullMember.fieldPath)
  }

  test("author.id: kept as an assertion on the mention; no anchor in sourceAuthorIds") {
    val a = accepted(
      authored("W1", """{"raw_author_name":"A","author":{"id":"https://openalex.org/A5"}}""")
    )
    val id = assertion(a, "authorships[0].author.id")
    assertResult(SourceSubjectKind.Mention)(id.subjectKind)
    assertResult(bundleOf(a).work.authors.head.mentionId.value)(id.subjectId)
    assertResult(Some("A5"))(id.normalizedValue)
    assertResult(Vector.empty)(bundleOf(a).work.authors.head.sourceAuthorIds)
  }

  test("author.id: sentinels, markers, W-shaped and fixture IDs are kept, never normalized") {
    Vector(
      "A9999999999",
      "https://openalex.org/A5317838346",
      "null",
      "deleted",
      "W1",
      "fixture-openalex:A1"
    )
      .foreach { raw =>
        val text = authored("W1", s"""{"raw_author_name":"A","author":{"id":"$raw"}}""")
        val (outcome, t) = assemble(text)
        val a = outcome match {
          case a: AcceptedWork => a
          case other           => fail(s"$raw: $other")
        }
        assertResult(None, raw)(assertion(a, "authorships[0].author.id").normalizedValue)
        assertResult(1L, raw)(t(FieldTally.AuthorIdNotNormalized))
      }
    assertResult(MalformedField)(
      reason(authored("W1", """{"raw_author_name":"A","author":{"id":5}}"""))
    )
    assertResult(MalformedField)(reason(authored("W1", """{"raw_author_name":"A","author":"x"}""")))
  }

  test("ORCIDs: one assertion per path, several candidates counted, none chosen") {
    val text = authored(
      "W1",
      """{"raw_author_name":"A","author":{"orcid":"https://orcid.org/0000-0002-1825-0097","observed_orcids":["https://orcid.org/0000-0002-1825-0097",null,"0000-0001-5109-3700"]},"raw_orcid":"bad"}"""
    )
    val (outcome, t) = assemble(text)
    val b = bundleOf(outcome.asInstanceOf[AcceptedWork])
    val orcids = b.assertions.filter(_.namespace == IdentifierNamespace.Orcid)
    assertResult(
      Vector(
        "authorships[0].author.orcid",
        "authorships[0].author.observed_orcids[0]",
        "authorships[0].author.observed_orcids[2]",
        "authorships[0].raw_orcid"
      )
    )(orcids.map(_.sourcePath))
    assertResult(
      Vector(
        Some("0000-0002-1825-0097"),
        Some("0000-0002-1825-0097"),
        Some("0000-0001-5109-3700"),
        None
      )
    )(
      orcids.map(_.normalizedValue)
    )
    assertResult(1L)(t(FieldTally.MultiOrcidCandidate))
    assertResult(1L)(t(FieldTally.NullMemberObservedOrcids))
    assertResult(1L)(t(FieldTally.OrcidNotNormalized))
  }

  test("ID class: a tab alone is blank, a trailing LF is INVALID_TEXT") {
    val blank = assemble(authored("W1", """{"raw_author_name":"A","raw_orcid":"\t"}"""))
    assert(blank._1.isInstanceOf[AcceptedWork])
    assertResult(1L)(blank._2(FieldTally.blank("RAW_ORCID")))
    assertResult(InvalidText)(
      reason(authored("W1", """{"raw_author_name":"A","raw_orcid":"0000-0002-1825-0097\n"}"""))
    )
  }

  test("raw_author_name falls back to author.display_name, counted; neither is BLANK_AUTHOR") {
    val (outcome, t) =
      assemble(authored("W1", """{"raw_author_name":" ","author":{"display_name":"D"}}"""))
    assertResult("D")(bundleOf(outcome.asInstanceOf[AcceptedWork]).work.authors.head.rawName)
    assertResult(1L)(t(FieldTally.RawNameFallback))
    assertResult(BlankAuthor)(reason(authored("W1", """{"author":{"display_name":null}}""")))
    assertResult(BlankAuthor)(reason(authored("W1", "{}")))
    assertResult(InvalidText)(reason(authored("W1", j("""{"raw_author_name":"a~u0000"}"""))))
  }

  test("raw_affiliation_strings: null and blank members are counted and omitted") {
    val (outcome, t) = assemble(
      authored("W1", """{"raw_author_name":"A","raw_affiliation_strings":["X",null," ","Y"]}""")
    )
    assertResult(Vector("X", "Y"))(
      bundleOf(outcome.asInstanceOf[AcceptedWork]).work.authors.head.affiliationsRaw
    )
    assertResult(1L)(t(FieldTally.NullMemberRawAffiliationStrings))
    assertResult(1L)(t(FieldTally.BlankMemberRawAffiliationStrings))
    assertResult(MalformedField)(
      reason(authored("W1", """{"raw_author_name":"A","raw_affiliation_strings":[1]}"""))
    )
  }

  test("institutions: a normalized ID gives an entity, an association and INSTITUTION assertions") {
    val a = accepted(
      authored(
        "W1",
        """{"raw_author_name":"A","institutions":[null,{"id":"https://openalex.org/I7","ror":"https://ror.org/x","display_name":"Uni","country_code":"US"}]}"""
      )
    )
    val b = bundleOf(a)
    val association = b.associations.head
    assertResult(SourceAssociationKind.MentionInstitution)(association.kind)
    assertResult("authorships[0].institutions[1]")(association.sourcePath)
    assertResult(Some(1))(association.sourceIndex)
    assertResult(None)(association.score)
    assertResult("openalex:I7")(association.toId)
    assertResult(SourceSubjectKind.Institution)(
      assertion(a, "authorships[0].institutions[1].id").subjectKind
    )
    assertResult(SourceSubjectKind.Institution)(
      assertion(a, "authorships[0].institutions[1].ror").subjectKind
    )
    assertResult(Vector("I|openalex:I7"))(a.institutions.map(_._1))
    val record = Institution.read(a.institutions.head._2).toOption.get
    assertResult(Vector.empty)(record.externalIds)
    assertResult(Vector.empty)(record.provenance.sources)
    assertResult(Some("associations-by-toId:openalex:I7"))(record.provenance.sourcesPointer)
  }

  test("institutions: an ID that does not normalize stays on the mention, with no entity") {
    val (outcome, t) = assemble(
      authored(
        "W1",
        """{"raw_author_name":"A","institutions":[{"id":"fixture-openalex:I1","ror":"r","display_name":"U"}]}"""
      )
    )
    val a = outcome.asInstanceOf[AcceptedWork]
    assertResult(SourceSubjectKind.Mention)(
      assertion(a, "authorships[0].institutions[0].id").subjectKind
    )
    assertResult(SourceSubjectKind.Mention)(
      assertion(a, "authorships[0].institutions[0].ror").subjectKind
    )
    assert(bundleOf(a).associations.isEmpty)
    assert(a.institutions.isEmpty)
    assertResult(1L)(t(FieldTally.InstitutionIdNotNormalized))
  }

  test("institutions: no display_name keeps the association and makes no record") {
    val a = accepted(authored("W1", """{"raw_author_name":"A","institutions":[{"id":"I7"}]}"""))
    assertResult(1)(bundleOf(a).associations.size)
    assert(a.institutions.isEmpty)
  }

  test("topics: exact score text, primary topic with no index, entity records with pointers") {
    val a = accepted(
      work(rest =
        """"title":"T","primary_topic":{"id":"https://openalex.org/T5","display_name":"Five","score":0.7728999853134155,"field":{}},"topics":[{"id":"T5","display_name":"Five","score":1.0},{"id":"T6","display_name":"Six","score":1e-05},{"id":"T7","score":-0}]"""
      )
    )
    val b = bundleOf(a)
    assertResult(
      Vector(
        (SourceAssociationKind.WorkPrimaryTopic, None, Some("0.7728999853134155")),
        (SourceAssociationKind.WorkTopic, Some(0), Some("1.0")),
        (SourceAssociationKind.WorkTopic, Some(1), Some("1e-05")),
        (SourceAssociationKind.WorkTopic, Some(2), Some("-0"))
      )
    )(b.associations.map(x => (x.kind, x.sourceIndex, x.score)))
    assertResult(Vector("T|openalex:T5", "T|openalex:T6"))(a.topics.map(_._1))
    val record = Topic.read(a.topics.head._2).toOption.get
    assertResult(Some("associations-by-toId:openalex:T5"))(record.provenance.sourcesPointer)
  }

  test("topics: an ID that does not normalize drops the association and its score, counted") {
    val (outcome, t) = assemble(
      work(rest = """"title":"T","topics":[{"id":"fixture-openalex:T1","score":0.5},null]""")
    )
    val a = outcome.asInstanceOf[AcceptedWork]
    assertResult(SourceSubjectKind.Work)(assertion(a, "topics[0].id").subjectKind)
    assert(bundleOf(a).associations.isEmpty)
    assertResult(1L)(t(FieldTally.TopicIdNotNormalized))
    assertResult(1L)(t(FieldTally.TopicScoreDropped))
    assertResult(1L)(t(FieldTally.NullMemberTopics))
  }

  test("topics: a score that is not a number, or longer than 64 characters, is MALFORMED_FIELD") {
    assertResult(MalformedField)(
      reason(work(rest = """"title":"T","topics":[{"id":"T1","score":"0.5"}]"""))
    )
    val long = "0." + "1" * 63
    val r = rejected(work(rest = s""""title":"T","topics":[{"id":"T1","score":$long}]"""))
    assertResult(MalformedField)(r.reason)
    assertResult(Some("topics[0].score"))(r.fieldPath)
  }

  test("abstracts, XPAC flags and unmapped keys are tallies; the work is kept") {
    val (outcome, t) = assemble(
      work(rest =
        """"title":"T","abstract_inverted_index":{"a":[0]},"is_xpac":true,"biblio":{},"updated_date":"x","authorships":[{"raw_author_name":"A","countries":[],"author":{"id":"A1","x":1}}]"""
      )
    )
    assert(outcome.isInstanceOf[AcceptedWork])
    assertResult(1L)(t(FieldTally.AbstractNotProcessed))
    assertResult(1L)(t(FieldTally.XpacWork))
    assertResult(2L)(t(FieldTally.UnmappedTopLevelField))
    assertResult(2L)(t(FieldTally.UnmappedNestedField))
    assertResult(1L)(
      tally(work(rest = """"title":"T","is_xpac":"yes""""), FieldTally.XpacFlagUnreadable)
    )
  }

  test("precedence: the field visit order decides, not a reason number") {
    assertResult(MissingTitle)(reason("""{"id":"W1","authorships":"x"}"""))
    assertResult(MalformedField)(reason("""{"id":"W1","ids":[],"title":null}"""))
    assertResult(MissingId)(reason("""{"title":null}"""))
  }

  test("a reject carries the field path, the raw id as its key, and a bounded excerpt") {
    val r = rejected(
      """{"id":"https://openalex.org/W9","title":"T","authorships":[{"raw_author_name":"A","author":{"orcid":7}}]}"""
    )
    assertResult(MalformedField)(r.reason)
    assertResult(Some("authorships[0].author.orcid"))(r.fieldPath)
    assertResult(Some("https://openalex.org/W9"))(r.key)
    assertResult(OffsetBasis.FileByte)(r.offsetBasis)
    val excerpted =
      rejected(work(rest = """"title":null"""), records.copy(maxRejectExcerptBytes = 10))
    assertResult(10)(excerpted.excerpt.length)
    assertResult(None)(rejected("[1]").key)
  }

  test("a rejected line emits no W, I or T value, and counts REJECTED once") {
    val outcome = assemble(
      authored(
        "W1",
        """{"raw_author_name":"A","institutions":[{"id":"I1","display_name":"U"}]}""",
        ""","title":null"""
      )
    )._1
    outcome match {
      case RejectedLine(_, counters) =>
        assertResult(1L)(counters(SourceCounters.Input))
        assertResult(1L)(counters(SourceCounters.Rejected))
        assertResult(0L)(counters(SourceCounters.Accepted))
      case other => fail(other.toString)
    }
  }

  test("tallies count fields visited on a line that is later rejected") {
    val (outcome, t) = assemble("""{"id":"W1","ids":{"openalex":null},"title":null}""")
    assert(outcome.isInstanceOf[RejectedLine])
    assertResult(1L)(t(FieldTally.nul("IDS_OPENALEX")))
  }

  test("provenance of works, mentions, assertions and associations is one SourceRef") {
    val a = accepted(authored("W3", """{"raw_author_name":"A","institutions":[{"id":"I1"}]}"""))
    val b = bundleOf(a)
    val all = Vector(b.work.provenance) ++ b.work.authors.map(_.provenance) ++
      b.assertions.map(_.provenance) ++ b.associations.map(_.provenance)
    all.foreach { p =>
      assertResult(Vector("W3"))(p.sources.map(_.recordId))
      assertResult(SourceJobNames.Normalize)(p.producer)
      assertResult(Some(OpenAlexWorkAssembly.PolicyVersion))(p.policyVersion)
      assertResult(None)(p.textHash)
    }
  }

  test("a bundle above maxBundleBytes is BUNDLE_TOO_LARGE, decided while rendering") {
    assertResult(BundleTooLarge)(rejected(work(), records.copy(maxBundleBytes = 100)).reason)
  }

  test("one line at every bound together completes with a typed result under the test heap") {
    // Design defaults. One line holds maxAuthorsPerWork authorships, arrays of maxArrayMembers,
    // exactly maxAssertionsPerWork candidate IDs and exactly maxAssociationsPerWork associations.
    val limits = SourceBounds.design.records
    val members = limits.maxArrayMembers
    val authors = limits.maxAuthorsPerWork
    // Associations: topics, the primary topic, and institution members with no ID.
    val institutionMembers = limits.maxAssociationsPerWork - members - 1
    // Assertions: id, ids members, topic IDs, the primary topic ID, three per author, and the rest
    // as observed ORCIDs.
    val observed = limits.maxAssertionsPerWork - 1 - members - members - 1 - 3 * authors
    assert(institutionMembers > 0 && observed > 0)
    def spread(total: Int, i: Int): Int = Math.max(0, Math.min(members, total - i * members))
    val authorships = (0 until authors).map { i =>
      val orcids = spread(observed, i)
      val institutions = spread(institutionMembers, i)
      val observedList =
        if (orcids == 0) ""
        else ""","observed_orcids":[""" + Vector.fill(orcids)("\"o\"").mkString(",") + "]"
      val institutionList =
        if (institutions == 0) ""
        else ""","institutions":[""" + Vector.fill(institutions)("{}").mkString(",") + "]"
      val affiliations =
        if (i == authors - 1)
          ""","raw_affiliation_strings":[""" + Vector.fill(members)("\"a\"").mkString(",") + "]"
        else ""
      s"""{"raw_author_name":"a","author":{"id":"A1","orcid":"o"$observedList},"raw_orcid":"o"$institutionList$affiliations}"""
    }
    val ids = Vector.tabulate(members)(k => s""""k$k":"v"""").mkString(",")
    val topicList = Vector.fill(members)("""{"id":"T1","score":0.5}""").mkString(",")
    val text = s"""{"id":"W1","title":"T","ids":{$ids},"primary_topic":{"id":"T1"},""" +
      s""""topics":[$topicList],"authorships":[${authorships.mkString(",")}]}"""
    assert(utf8(text).length <= SourceBounds.design.lines.maxRecordBytes, utf8(text).length)
    val outcome = assemble(text, limits)._1
    outcome match {
      case RejectedLine(r, _) => assertResult(BundleTooLarge)(r.reason)
      case a: AcceptedWork    => assert(a.bundle.nonEmpty)
    }
    // One more candidate ID crosses the assertion bound, before any field is visited.
    val over = text.replace(""""title":"T"""", """"title":"T","doi":"d"""")
    assertResult(TooManyAssertions)(rejected(over, limits).reason)
  }
}
