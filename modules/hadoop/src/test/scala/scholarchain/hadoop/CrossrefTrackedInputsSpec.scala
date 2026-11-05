package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  AuthorMention,
  IdentifierNamespace,
  SourceIdentifierAssertion,
  SourceType,
  Venue,
  WireJson,
  WireValue,
  WorkRecord
}
import scholarchain.domain.WireValue.{WArray, WObject, WString}

import CrossrefTestSupport.*

// The tracked Crossref DOI-cohort part-01 file through the real J02 job: 28 kept records, evidence
// class REAL_API_SAMPLE, snapshot crossref-doi-cohort-2026-11-04 (never the batch ID). EVERY CHECK
// HERE IS OBSERVED on that file and on nothing else: the cohort is small and not representative.
// The expectations are this agent's own, from the frozen design (phase-4g/16 §2-§5 as amended by
// 17 and 18) applied to the file; test-engineer's independent expectations are not read here.
class CrossrefTrackedInputsSpec extends AnyFunSuite {

  private lazy val run: SourceRunResult = succeeded(runSample("tracked-crossref"))

  private def out(name: String): Vector[String] = SourceTestSupport.lines(run, name)

  private lazy val works: Vector[WorkRecord] =
    out("works").map(l => WorkRecord.read(l).fold(e => fail(e.mkString), identity))

  private lazy val mentions: Vector[AuthorMention] =
    out("mentions").map(l => AuthorMention.read(l).fold(e => fail(e.mkString), identity))

  private lazy val assertions: Vector[SourceIdentifierAssertion] =
    out("assertions").map(l =>
      SourceIdentifierAssertion.read(l).fold(e => fail(e.mkString), identity)
    )

  private lazy val venues: Vector[Venue] =
    out("venues").map(l => Venue.read(l).fold(e => fail(e.mkString), identity))

  private lazy val records: Vector[Map[String, WireValue]] = sampleLines.map { l =>
    WireJson.parse(l) match {
      case Right(WObject(fields)) => fields.toMap
      case other                  => fail("a sample line: " + other)
    }
  }

  private def str(v: Option[WireValue]): Option[String] =
    v.collect { case WString(s) => s }

  private def doiOf(n: Int): String = str(records(n - 1).get("DOI")).get

  private def work(n: Int): WorkRecord =
    works.find(_.sourceRecordId == doiOf(n)).getOrElse(fail("no work for L" + n))

  test("OBSERVED: the sample hash is checked first, and it holds 28 lines") {
    assert(Files.isRegularFile(sample))
    assertResult(28)(sampleLines.size)
  }

  test("OBSERVED: 28 accepted, 0 rejected, and the run publishes") {
    assertResult(RunOutcome.Succeeded, run.detail)(run.outcome)
    assert(run.sourcePublished)
    assert(openAs(run, SourceType.Crossref).isRight)
    val counts = SourceOutputs.CrossrefAll.map(o => o.directory -> out(o.directory).size).toMap
    assertResult(
      Map(
        "works" -> 28,
        "mentions" -> 47,
        "assertions" -> 30,
        "associations" -> 0,
        "institutions" -> 0,
        "topics" -> 0,
        "venues" -> 14,
        "conflicts" -> 0,
        "rejects" -> 0,
        "stats" -> 42,
        "field-tallies" -> 23
      )
    )(counts)
  }

  test("OBSERVED: the exact non-zero counters; every zero counter is absent") {
    val I = "ScholarChainIngest"
    val C = CrossrefCounters.Group
    assertResult(
      Map(
        (I, "INPUT") -> 28L,
        (I, "ACCEPTED") -> 28L,
        (C, "MENTIONS") -> 47L,
        (C, "ASSERTIONS_DOI") -> 28L,
        (C, "ASSERTIONS_ORCID") -> 2L,
        (C, "YEAR_POPULATED") -> 27L,
        (C, "YEAR_ABSENT") -> 1L,
        (C, "VENUE_POPULATED") -> 22L,
        (C, "VENUE_ABSENT") -> 6L,
        (C, "AUTHORLESS_WORKS") -> 12L,
        (C, "PUBLISHED_WORKS") -> 28L,
        (C, "PUBLISHED_MENTIONS") -> 47L,
        (C, "PUBLISHED_ASSERTIONS") -> 30L,
        (C, "PUBLISHED_VENUES") -> 14L
      )
    )(userCounters(run))
  }

  test("OBSERVED: the exact non-zero field tallies (17 §8 units)") {
    assertResult(
      Map(
        "NOT_STORED_FIELD" -> 228L,
        "ISBN_NOT_STORED" -> 38L,
        "ISSN_NOT_STORED" -> 16L,
        "FIELD_MISSING_AUTHOR" -> 12L,
        "ZERO_AUTHOR_WORK" -> 12L,
        "FIELD_MISSING_CONTAINER_TITLE" -> 6L,
        "FIELD_MISSING_PUBLISHED_PRINT" -> 2L,
        "FIELD_MISSING_PUBLISHED_ONLINE" -> 22L,
        "FIELD_MISSING_ISSN" -> 19L,
        "FIELD_MISSING_ISBN" -> 8L,
        "FIELD_MISSING_GIVEN" -> 6L,
        "FIELD_MISSING_ORCID" -> 45L,
        "FIELD_MISSING_AUTHENTICATED_ORCID" -> 45L,
        "NAME_PARTS_NOT_STORED" -> 41L,
        "FAMILY_ONLY_NAME" -> 6L,
        "SEQUENCE_NOT_STORED" -> 47L,
        "ROLE_NOT_STORED" -> 47L,
        "NO_FIRST_SEQUENCE_AUTHOR" -> 1L,
        "AUTHENTICATED_ORCID_FALSE" -> 2L,
        "CONTAINER_TITLE_EXTRA_MEMBER" -> 5L,
        "ISSUED_YEAR_NULL" -> 1L,
        "ISSUED_DATE_PRECISION_DROPPED" -> 2L,
        "YEAR_CONFLICT_PUBLISHED_ONLINE" -> 4L
      )
    )(SourceTestSupport.tallies(run))
  }

  test("OBSERVED: each work keeps its DOI as record ID, and its provenance names the snapshot") {
    assertResult(records.map(r => str(r.get("DOI")).get).sorted)(works.map(_.sourceRecordId).sorted)
    works.foreach { w =>
      assertResult("crossref:" + w.sourceRecordId)(w.workId.value)
      assertResult(Some(w.sourceRecordId))(w.doi)
      assertResult(SourceType.Crossref)(w.source)
      val p = w.provenance
      assertResult(SourceJobNames.Normalize)(p.producer)
      assertResult(Some("crossref-slice-v1"))(p.policyVersion)
      assertResult(run.runId)(p.runId)
      assertResult(Vector((SourceType.Crossref, snapshot, w.sourceRecordId)))(
        p.sources.map(s => (s.sourceType, s.snapshot, s.recordId))
      )
      assertResult(None)(w.arxivId)
      assertResult(None)(w.abstractTextRef)
      assertResult(Vector.empty)(w.sourceUrls)
    }
    SourceOutputs.CrossrefAll.foreach(o =>
      out(o.directory).foreach(l => assert(!l.contains(batchId), o.directory + ": " + l))
    )
  }

  test("OBSERVED: titles and types are raw; L22's entity and L9's flattened markup stay verbatim") {
    (1 to 28).foreach { n =>
      val r = records(n - 1)
      val title = r("title") match {
        case WArray(Vector(WString(s))) => s
        case other                      => fail("L" + n + " title " + other)
      }
      assertResult(title, "L" + n)(work(n).title)
      assertResult(str(r.get("type")), "L" + n)(work(n).recordType)
    }
    assert(work(22).title.contains("&amp;#x2019;"))
    assertResult("2 k -AryExponentiation")(work(9).title)
  }

  test("OBSERVED: the year rule; L21 has no year, and none is taken from created or its DOI") {
    assertResult(None)(work(21).year)
    assert(doiOf(21).contains("2002"))
    assertResult(Some(2017))(work(23).year)
    assertResult(Some(2018))(work(27).year)
    (3 to 6).foreach(n => assertResult(Some(2014), "L" + n)(work(n).year))
    assertResult(27)(works.count(_.year.isDefined))
  }

  test("OBSERVED: venues are the first container-title member; 6 works have none") {
    assertResult(14)(venues.size)
    assertResult(14)(venues.map(_.venueId).distinct.size)
    Vector(1, 2, 7, 10, 11, 13).foreach(n => assertResult(None, "L" + n)(work(n).venueId))
    val byId = venues.map(v => v.venueId -> v).toMap
    (16 to 19).foreach { n =>
      assertResult("Studies in Applied Philosophy, Epistemology and Rational Ethics", "L" + n)(
        byId(work(n).venueId.get).name
      )
    }
    assertResult("Studies on the Semantic Web")(byId(work(26).venueId.get).name)
    val dac = byId(work(24).venueId.get)
    assert(dac.name.contains("automation  - DAC"), dac.name)
    assert(!dac.normalizedName.contains("  "), dac.normalizedName)
    venues.foreach { v =>
      assertResult(None)(v.venueType)
      assertResult(Vector.empty)(v.externalIds)
      assertResult(Vector.empty)(v.provenance.sources)
      assertResult(Some("works-by-venueId:" + v.venueId.value))(v.provenance.sourcesPointer)
      assertResult(Some("crossref-slice-v1"))(v.provenance.policyVersion)
    }
    assert(works.flatMap(_.venueId).toSet == venues.map(_.venueId).toSet, "no dangling venueId")
  }

  test("OBSERVED: ISSN and ISBN are counted losses; no value appears in any output") {
    val values = records.flatMap { r =>
      Vector("ISSN", "ISBN").flatMap(k =>
        r.get(k).toVector.flatMap {
          case WArray(items) => items.collect { case WString(s) => s }
          case _             => Vector.empty
        }
      )
    }
    assertResult(54)(values.size)
    val text = SourceOutputs.CrossrefAll.flatMap(o => out(o.directory)).mkString("\n")
    values.distinct.foreach(v => assert(!text.contains(v), v))
  }

  test("OBSERVED: 47 mentions in array order, names by D-C2, with L22 and L26 family-only") {
    assertResult(47)(mentions.size)
    (1 to 28).foreach { n =>
      val authors = records(n - 1).get("author") match {
        case Some(WArray(items)) => items.collect { case WObject(f) => f.toMap }
        case _                   => Vector.empty
      }
      val got = work(n).authors
      assertResult(authors.size, "L" + n)(got.size)
      authors.zip(got).zipWithIndex.foreach { case ((a, m), i) =>
        val expected = (str(a.get("given")), str(a.get("family"))) match {
          case (Some(g), Some(f)) => g + " " + f
          case (None, Some(f))    => f
          case other              => fail("L" + n + " author " + i + " " + other)
        }
        assertResult(expected, s"L$n[$i]")(m.rawName)
        assertResult(i)(m.position)
        assertResult(Vector.empty)(m.sourceAuthorIds)
        val affiliations = a.get("affiliation") match {
          case Some(WArray(items)) =>
            items.collect { case WObject(f) => f.toMap }.flatMap(f => str(f.get("name")))
          case _ => Vector.empty
        }
        assertResult(affiliations)(m.affiliationsRaw)
      }
    }
    assertResult(Vector(0, 1, 2, 3, 4))(work(22).authors.map(_.position))
    assertResult(Vector("Vougiouklis Pavlos"))(work(26).authors.map(_.rawName))
    assertResult(Vector(0))(work(26).authors.map(_.position))
    assertResult(12)(works.count(_.authors.isEmpty))
    assertResult(mentions.sortBy(_.mentionId.value))(
      works.flatMap(_.authors).sortBy(_.mentionId.value)
    )
  }

  test("OBSERVED: 28 DOI and 2 ORCID assertions; authenticated-orcid is never mapped") {
    val dois = assertions.filter(_.namespace == IdentifierNamespace.Doi)
    assertResult(28)(dois.size)
    dois.foreach { a =>
      assertResult("DOI")(a.sourcePath)
      assertResult(Some(a.rawValue))(a.normalizedValue)
      assertResult("crossref:" + a.rawValue)(a.subjectId)
    }
    val orcids = assertions.filter(_.namespace == IdentifierNamespace.Orcid)
    assertResult(Vector("author[0].ORCID", "author[2].ORCID"))(orcids.map(_.sourcePath).sorted)
    orcids.foreach { a =>
      assert(a.rawValue.startsWith("https://orcid.org/"))
      assertResult(Some(a.rawValue.stripPrefix("https://orcid.org/")))(a.normalizedValue)
      assert(work(27).authors.exists(_.mentionId.value == a.subjectId))
    }
    assertResult(30)(assertions.size)
    val text = SourceOutputs.CrossrefAll
      .filterNot(_ == SourceOutputs.FieldTallies)
      .flatMap(o => out(o.directory))
      .mkString("\n")
    assert(!text.contains("authenticated"), "authenticated-orcid is never mapped")
  }

  test("OBSERVED: the run manifest records CROSSREF, REAL_API_SAMPLE and crossref-slice-v1") {
    val manifest = new String(
      Files.readAllBytes(run.runDir.resolve(SourcePipeline.RunManifestFile)),
      StandardCharsets.UTF_8
    )
    assert(manifest.contains("\"source\":\"CROSSREF\""))
    assert(manifest.contains("\"evidenceClass\":\"REAL_API_SAMPLE\""))
    assert(manifest.contains("\"policyVersion\":\"crossref-slice-v1\""))
    assert(manifest.contains("\"snapshot\":\"" + snapshot + "\""))
    assert(manifest.contains("\"inputSha256\":\"" + sampleSha256 + "\""))
  }
}
