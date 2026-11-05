package scholarchain.adversarial.hadoop

import java.text.Normalizer

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import CrossrefAdversarialSupport._
import SourceAdversarialSupport._

// The OBSERVED anchors of the 4G-C4 adversarial matrix (phase-4g/16 §7, "OBSERVED anchors"). One
// in-process J02 --source CROSSREF run over the tracked part-01 file, REAL_API_SAMPLE, snapshot
// crossref-doi-cohort-2026-11-04. Every fact about the input is read from the sample here with
// ujson, independently of the production parser, and every output is read through
// openSource(CROSSREF). Each claim is limited to this 28-record, non-representative cohort. Every
// test here is OBSERVED. Owner of any failure: hadoop-engineer.
class CrossrefObservedAdversarialSpec extends AnyFunSuite {

  private lazy val run: SRun =
    runCrossref(
      "j02-crossref-observed",
      java.nio.file.Files.readAllBytes(sample),
      evidence = SourceEvidenceClass.RealApiSample
    )

  private def out(o: NamedOutput): Vector[String] = crPublished(run, o)

  private lazy val works: Vector[WorkRecord] =
    out(SourceOutputs.Works).map(l => WorkRecord.read(l).fold(e => fail(e.toString), identity))
  private lazy val mentions: Vector[AuthorMention] =
    out(SourceOutputs.Mentions).map(l =>
      AuthorMention.read(l).fold(e => fail(e.toString), identity)
    )
  private lazy val assertions: Vector[SourceIdentifierAssertion] =
    out(SourceOutputs.Assertions).map(l =>
      SourceIdentifierAssertion.read(l).fold(e => fail(e.toString), identity)
    )
  private lazy val venues: Vector[Venue] =
    out(SourceOutputs.Venues).map(l => Venue.read(l).fold(e => fail(e.toString), identity))
  private lazy val tallyMap: Map[String, Long] = tallies(out(SourceOutputs.FieldTallies))

  private def doiOf(n: Int): String = record(n)("DOI").str
  private def workOf(n: Int): WorkRecord =
    works.find(_.sourceRecordId == doiOf(n)).getOrElse(fail(s"no work for L$n"))
  private def mentionsOf(n: Int): Vector[AuthorMention] =
    mentions.filter(_.workId == workOf(n).workId).sortBy(_.position)
  private def authorsOf(n: Int): Vector[ujson.Value] =
    record(n).obj.get("author").map(_.arr.toVector).getOrElse(Vector.empty)
  private def venueOf(w: WorkRecord): Option[Venue] =
    w.venueId.map(id => venues.find(_.venueId == id).get)

  private def allText: String = outputText(run)

  private def keysDeep(v: ujson.Value): Set[String] =
    v match {
      case o: ujson.Obj => o.value.keySet.toSet ++ o.value.values.flatMap(keysDeep)
      case a: ujson.Arr => a.value.flatMap(keysDeep).toSet
      case _            => Set.empty
    }

  test("OBSERVED: the real-sample run succeeds with 28 accepted lines and no reject") {
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    assertResult(28L)(run.counter(SourceCounters.Input))
    assertResult(28L)(run.counter(SourceCounters.Accepted))
    assertResult(Vector.empty)(out(SourceOutputs.Rejects))
    assertResult(28)(works.size)
    assertResult(sampleRecords.map(_("DOI").str).toSet)(works.map(_.sourceRecordId).toSet)
  }

  test("OBSERVED: the 12 authorless works have authors [] and no invented mention") {
    val authorless = (1 to 28).filter(n => !record(n).obj.contains("author"))
    assertResult(12)(authorless.size)
    authorless.foreach { n =>
      assertResult(Vector.empty, s"L$n")(workOf(n).authors)
      assertResult(Vector.empty, s"L$n")(mentionsOf(n))
    }
    assertResult(Some(12L))(tallyMap.get("ZERO_AUTHOR_WORK"))
    assertResult(Some(12L))(tallyMap.get("FIELD_MISSING_AUTHOR"))
    assertResult(12L)(run.counter(CrossrefCounters.AuthorlessWorks))
    assertResult(47)(mentions.size)
  }

  test("OBSERVED: every mention's position is its author[] index and its name is D-C2's") {
    (1 to 28).foreach { n =>
      val src = authorsOf(n)
      val got = mentionsOf(n)
      assertResult(src.indices.toVector, s"L$n positions")(got.map(_.position))
      src.zip(got).foreach { case (a, m) =>
        val givenPart = a.obj.get("given").map(_.str)
        val family = a("family").str
        val want = givenPart.map(_ + " " + family).getOrElse(family)
        assertResult(want, s"L$n position ${m.position}")(m.rawName)
        assertResult(Vector.empty)(m.sourceAuthorIds)
        assertResult(None)(m.homonymSuffix)
      }
      assertResult(got.map(_.mentionId), s"L$n work authors")(workOf(n).authors.map(_.mentionId))
    }
  }

  test("OBSERVED: the 6 family-only names (L22 positions 0-4, L26 position 0) are the family") {
    val familyOnly = for {
      n <- (1 to 28).toVector
      (a, i) <- authorsOf(n).zipWithIndex
      if !a.obj.contains("given")
    } yield (n, i)
    assertResult(Vector((22, 0), (22, 1), (22, 2), (22, 3), (22, 4), (26, 0)))(familyOnly)
    familyOnly.foreach { case (n, i) =>
      assertResult(authorsOf(n)(i)("family").str)(mentionsOf(n)(i).rawName)
    }
    assertResult("Vougiouklis Pavlos")(mentionsOf(26).head.rawName)
    assertResult(Some(6L))(tallyMap.get("FAMILY_ONLY_NAME"))
    assertResult(Some(41L))(tallyMap.get("NAME_PARTS_NOT_STORED"))
  }

  test(
    "OBSERVED: L26's only author is 'additional' at position 0 and is not reordered or dropped"
  ) {
    assertResult(1)(authorsOf(26).size)
    assertResult("additional")(authorsOf(26).head("sequence").str)
    assertResult(Vector(0))(mentionsOf(26).map(_.position))
    assertResult(Some(1L))(tallyMap.get("NO_FIRST_SEQUENCE_AUTHOR"))
    assertResult(None)(tallyMap.get("FIRST_SEQUENCE_NOT_AT_POSITION_0"))
    assertResult(None)(tallyMap.get("MULTIPLE_FIRST_SEQUENCE"))
  }

  test("OBSERVED: L21's issued [[null]] gives no year, with no fallback to created or the DOI") {
    val l21 = record(21)
    assert(l21("issued")("date-parts")(0)(0).isNull)
    assert(!l21.obj.contains("published-print") && !l21.obj.contains("published-online"))
    assert(l21("created")("date-parts")(0)(0).num.toInt != 0)
    assert(doiOf(21).contains("2002"))
    assertResult(None)(workOf(21).year)
    assertResult(Some(1L))(tallyMap.get("ISSUED_YEAR_NULL"))
    assertResult(None)(tallyMap.get("YEAR_ONLY_IN_PUBLISHED_DATES"))
    assertResult(1L)(run.counter(CrossrefCounters.YearAbsent))
    assertResult(27L)(run.counter(CrossrefCounters.YearPopulated))
  }

  test("OBSERVED: every other year is issued.date-parts[0][0], never a published-* year") {
    (1 to 28).filterNot(_ == 21).foreach { n =>
      val want = record(n)("issued")("date-parts")(0)(0).num.toInt
      assertResult(Some(want), s"L$n")(workOf(n).year)
    }
  }

  test("OBSERVED: L3-L6 keep the issued year 2014 against published-online 2016, tallied 4") {
    (3 to 6).foreach { n =>
      assertResult(2016)(record(n)("published-online")("date-parts")(0)(0).num.toInt)
      assertResult(Some(2014), s"L$n")(workOf(n).year)
    }
    assertResult(Some(4L))(tallyMap.get("YEAR_CONFLICT_PUBLISHED_ONLINE"))
    assertResult(None)(tallyMap.get("YEAR_CONFLICT_PUBLISHED_PRINT"))
  }

  test("OBSERVED: date precision is dropped on L23 and L27, keeping only the year") {
    assertResult(Some(2017))(workOf(23).year)
    assertResult(Some(2018))(workOf(27).year)
    assert(record(23)("issued")("date-parts")(0).arr.size > 1)
    assert(record(27)("issued")("date-parts")(0).arr.size > 1)
    assertResult(Some(2L))(tallyMap.get("ISSUED_DATE_PRECISION_DROPPED"))
  }

  test("OBSERVED: multi-member container-title (L16-L19, L26) takes the series, the first member") {
    val multi = (1 to 28).filter(n => record(n).obj.get("container-title").exists(_.arr.size > 1))
    assertResult(Vector(16, 17, 18, 19, 26))(multi.toVector)
    val firsts = (1 to 28).flatMap(n => record(n).obj.get("container-title").map(_(0).str)).toSet
    multi.foreach { n =>
      val ct = record(n)("container-title").arr.map(_.str)
      assertResult(Some(ct.head), s"L$n")(venueOf(workOf(n)).map(_.name))
      ct.tail.filterNot(firsts).foreach { other =>
        assert(!venues.exists(_.name == other), s"a later member became a venue: $other")
      }
    }
    assertResult(Some(5L))(tallyMap.get("CONTAINER_TITLE_EXTRA_MEMBER"))
  }

  test("OBSERVED: the 6 records with no container-title have no venue") {
    val absent = (1 to 28).filter(n => !record(n).obj.contains("container-title"))
    assertResult(Vector(1, 2, 7, 10, 11, 13))(absent.toVector)
    absent.foreach(n => assertResult(None, s"L$n")(workOf(n).venueId))
    assertResult(Some(6L))(tallyMap.get("FIELD_MISSING_CONTAINER_TITLE"))
    assertResult(6L)(run.counter(CrossrefCounters.VenueAbsent))
    assertResult(22L)(run.counter(CrossrefCounters.VenuePopulated))
    assertResult(14)(venues.size)
  }

  test("OBSERVED: every venue is venue-v1 with no type, no external ID and a works pointer") {
    venues.foreach { v =>
      assertResult(None)(v.venueType)
      assertResult(Vector.empty)(v.externalIds)
      assertResult(Vector.empty)(v.provenance.sources)
      assertResult(Some("works-by-venueId:" + v.venueId.value))(v.provenance.sourcesPointer)
      assertResult(Some(Policy))(v.provenance.policyVersion)
      assertResult(run.runId)(v.provenance.runId)
      assertResult(Job)(v.provenance.producer)
      assertResult(
        StableIds.venueIdFromName(SourceType.Crossref, v.normalizedName).toOption
      )(Some(v.venueId))
      assert(works.exists(_.venueId.contains(v.venueId)), s"no work names ${v.venueId}")
    }
    works.flatMap(_.venueId).foreach(id => assert(venues.exists(_.venueId == id)))
  }

  test("OBSERVED: ISBN and ISSN are counted losses: no value reaches any output byte") {
    val isbn = sampleRecords.flatMap(r => r.obj.get("ISBN").toVector.flatMap(_.arr.map(_.str)))
    val issn = sampleRecords.flatMap(r => r.obj.get("ISSN").toVector.flatMap(_.arr.map(_.str)))
    assertResult(38)(isbn.size)
    assertResult(16)(issn.size)
    val text = allText
    (isbn ++ issn).distinct.foreach(v => assert(!text.contains(v), s"$v reached an output"))
    assertResult(Some(38L))(tallyMap.get("ISBN_NOT_STORED"))
    assertResult(Some(16L))(tallyMap.get("ISSN_NOT_STORED"))
  }

  test("OBSERVED: ISBNs shared by a book (L2) and its chapters (L3-L6) link nothing") {
    val book = record(2)("ISBN").arr.map(_.str).toSet
    (3 to 6).foreach { n =>
      assertResult(book, s"L$n")(record(n)("ISBN").arr.map(_.str).toSet)
      assert(workOf(n).workId != workOf(2).workId)
    }
    assertResult(None)(workOf(2).venueId)
    assertResult(1)((3 to 6).map(n => workOf(n).venueId).distinct.size)
    assertResult(Some("Computer Vision"))(venueOf(workOf(3)).map(_.name))
  }

  test(
    "OBSERVED: the 2 ORCIDs (L27 positions 0 and 2) are MENTION assertions; flags never mapped"
  ) {
    val withOrcid = authorsOf(27).zipWithIndex.filter(_._1.obj.contains("ORCID"))
    assertResult(Vector(0, 2))(withOrcid.map(_._2))
    val orcids = assertions.filter(_.namespace == IdentifierNamespace.Orcid)
    assertResult(2)(orcids.size)
    withOrcid.foreach { case (a, i) =>
      assertResult(false)(a("authenticated-orcid").bool)
      val raw = a("ORCID").str
      val got = orcids.find(_.sourcePath == s"author[$i].ORCID").get
      assertResult(SourceSubjectKind.Mention)(got.subjectKind)
      assertResult(mentionsOf(27)(i).mentionId.value)(got.subjectId)
      assertResult(raw)(got.rawValue)
      assertResult(Some(raw.stripPrefix("https://orcid.org/")))(got.normalizedValue)
    }
    // Only field-tallies may name the flag, as the upper-case tally names; no record carries it.
    val records = (SourceOutputs.All :+ SourceOutputs.Venues)
      .filterNot(_ == SourceOutputs.FieldTallies)
      .flatMap(out)
    assert(records.nonEmpty)
    records.foreach(l => assert(!l.toLowerCase(java.util.Locale.ROOT).contains("authenticated"), l))
    assertResult(Some(2L))(tallyMap.get("AUTHENTICATED_ORCID_FALSE"))
    assertResult(None)(tallyMap.get("AUTHENTICATED_ORCID_TRUE"))
    assertResult(2L)(run.counter(CrossrefCounters.AssertionsOrcid))
    assertResult(0L)(run.counter(CrossrefCounters.AssertionsRor))
  }

  test(
    "OBSERVED: affiliation shapes: L27's 22 {name} entries in order, [] elsewhere, no entities"
  ) {
    var named = 0
    var empty = 0
    (1 to 28).foreach { n =>
      authorsOf(n).zip(mentionsOf(n)).foreach { case (a, m) =>
        val names = a("affiliation").arr.map(_("name").str).toVector
        if (names.isEmpty) empty += 1 else named += names.size
        assertResult(names, s"L$n position ${m.position}")(m.affiliationsRaw)
      }
    }
    assertResult(22)(named)
    assertResult(25)(empty)
    assertResult(Vector.empty)(out(SourceOutputs.Institutions))
    assertResult(Vector.empty)(out(SourceOutputs.Associations))
    assertResult(Vector.empty)(out(SourceOutputs.Topics))
  }

  test("OBSERVED: the 4 non-ASCII names (L9 0; L27 1, 3, 21) are NFC and kept byte-exact") {
    val cases = Vector((9, 0), (27, 1), (27, 3), (27, 21))
    cases.foreach { case (n, i) =>
      val a = authorsOf(n)(i)
      val want = a("given").str + " " + a("family").str
      val got = mentionsOf(n)(i).rawName
      assert(want.exists(_ > '\u007f'), s"L$n $i is ASCII")
      assert(Normalizer.isNormalized(got, Normalizer.Form.NFC))
      assertResult(utf8(want).toVector, s"L$n position $i")(utf8(got).toVector)
    }
    val nonAscii = mentions.filter(_.rawName.exists(_ > '\u007f'))
    assertResult(4)(nonAscii.size)
  }

  test("OBSERVED: titles are raw: L22's &amp;#x2019; and L9's spacing stay verbatim") {
    assertResult(record(22)("title")(0).str)(workOf(22).title)
    assert(workOf(22).title.contains("&amp;#x2019;"))
    assertResult("2 k -AryExponentiation")(workOf(9).title)
    (1 to 28).foreach(n => assertResult(record(n)("title")(0).str, s"L$n")(workOf(n).title))
  }

  test("OBSERVED: double spaces (L24, L25) stay raw in the venue name and collapse when folded") {
    Seq(24, 25).foreach { n =>
      val raw = record(n)("container-title")(0).str
      assert(raw.contains("  "), s"L$n has no double space")
      val v = venueOf(workOf(n)).get
      assertResult(raw)(v.name)
      assert(!v.normalizedName.contains("  "), v.normalizedName)
      assertResult(raw.replaceAll(" +", " ").toLowerCase(java.util.Locale.ROOT))(v.normalizedName)
    }
  }

  test("OBSERVED: equal titles (L1, L7) stay two distinct works") {
    assertResult(record(1)("title")(0).str)(record(7)("title")(0).str)
    assert(workOf(1).workId != workOf(7).workId)
    assertResult(workOf(1).title)(workOf(7).title)
    assertResult(workOf(1).normalizedTitle)(workOf(7).normalizedTitle)
  }

  test("OBSERVED: role, sequence and the not-stored fields reach no output as a key or a value") {
    val forbidden = Set(
      "role",
      "vocabulary",
      "sequence",
      "given",
      "family",
      "ORCID",
      "authenticated-orcid",
      "published-print",
      "published-online",
      "created",
      "deposited",
      "indexed",
      "member",
      "prefix",
      "publisher",
      "is-referenced-by-count",
      "ISSN",
      "ISBN",
      "container-title",
      "issued",
      "date-parts",
      "date-time"
    )
    val outputs = SourceOutputs.All :+ SourceOutputs.Venues
    outputs.foreach { o =>
      out(o).foreach { l =>
        val keys = keysDeep(ujson.read(l))
        assertResult(Set.empty, s"${o.directory}: $l")(keys.intersect(forbidden))
      }
    }
    val dateTimes = sampleRecords.flatMap { r =>
      Seq("created", "deposited", "indexed").flatMap(k => r.obj.get(k).map(_("date-time").str))
    }
    assertResult(84)(dateTimes.size)
    val text = allText
    dateTimes.distinct.foreach(t => assert(!text.contains(t), s"$t reached an output"))
    assertResult(Some(228L))(tallyMap.get("NOT_STORED_FIELD"))
    assertResult(Some(47L))(tallyMap.get("ROLE_NOT_STORED"))
    assertResult(Some(47L))(tallyMap.get("SEQUENCE_NOT_STORED"))
  }

  test("OBSERVED: every work has one DOI assertion; doi = sourceRecordId = the DOI as returned") {
    val dois = assertions.filter(_.namespace == IdentifierNamespace.Doi)
    assertResult(28)(dois.size)
    (1 to 28).foreach { n =>
      val w = workOf(n)
      val raw = doiOf(n)
      assertResult(raw)(w.sourceRecordId)
      assertResult(Some(raw))(w.doi)
      assertResult(WorkId.parse("crossref:" + raw).toOption)(Some(w.workId))
      assertResult(SourceType.Crossref)(w.source)
      val a = dois.filter(_.subjectId == w.workId.value)
      assertResult(1, s"L$n")(a.size)
      assertResult(SourceSubjectKind.Work)(a.head.subjectKind)
      assertResult("DOI")(a.head.sourcePath)
      assertResult(raw)(a.head.rawValue)
      assertResult(Some(raw))(a.head.normalizedValue)
      assertResult(None)(w.arxivId)
      assertResult(Vector.empty)(w.sourceUrls)
      assertResult(record(n)("type").str)(w.recordType.get)
    }
    assertResult(None)(tallyMap.get("DOI_RAW_DIFFERS_FROM_NORMALIZED"))
  }

  test("OBSERVED: provenance on every record: DOI, run ID, crossref-slice-v1, the label") {
    def check(p: Provenance, recordId: String, what: String): Unit = {
      assertResult(Job, what)(p.producer)
      assertResult(run.runId, what)(p.runId)
      assertResult(Some(Policy), what)(p.policyVersion)
      assertResult(None, what)(p.sourcesPointer)
      assertResult(
        Vector(SourceRef.create(SourceType.Crossref, CrSnapshot, recordId).toOption.get),
        what
      )(p.sources)
    }
    val byWork = works.map(w => w.workId -> w.sourceRecordId).toMap
    works.foreach(w => check(w.provenance, w.sourceRecordId, "work " + w.workId.value))
    mentions.foreach(m => check(m.provenance, byWork(m.workId), "mention " + m.mentionId.value))
    val byMention = mentions.map(m => m.mentionId.value -> byWork(m.workId)).toMap
    assertions.foreach { a =>
      val rid =
        if (a.subjectKind == SourceSubjectKind.Work) byWork(WorkId.parse(a.subjectId).toOption.get)
        else byMention(a.subjectId)
      check(a.provenance, rid, "assertion " + a.assertionId.value)
    }
    assert(!allText.contains(BatchId), "the batch ID reached an output")
  }
}
