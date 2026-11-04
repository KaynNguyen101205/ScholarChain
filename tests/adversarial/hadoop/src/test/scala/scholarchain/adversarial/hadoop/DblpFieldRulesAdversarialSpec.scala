package scholarchain.adversarial.hadoop

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

// Coverage item 4, fields, on real jobs through DblpPipeline.run.
//
// Specification: R2 and R3 of 00-work-order.txt, design section 5 (field table and R3 table),
// addendum 1 items 3, 5, 14 and 15, and the text-normalization-v1 rules written in core's
// TextNormalization documentation. Every normalized value below is computed by hand from those
// rules: NFC, the literal White_Space set collapsed to one U+0020, then toLowerCase(Locale.ROOT)
// and NFC. Identifier formulas are the ones the design names: StableIds.workId, mentionId and
// venueIdFromName, which are core contracts and not the code under test.
class DblpFieldRulesAdversarialSpec extends AnyFunSuite {

  private def works(run: Run): Map[String, WorkRecord] =
    published(run, JobNames.Extract, ExtractOutputs.Works).map { line =>
      val w = WorkRecord.read(line).fold(e => fail(s"$e: $line"), identity)
      w.sourceRecordId -> w
    }.toMap

  private def venues(run: Run): Vector[Venue] =
    published(run, JobNames.Extract, ExtractOutputs.Venues)
      .map(l => Venue.read(l).fold(e => fail(s"$e: $l"), identity))

  private def rejects(run: Run): Vector[RejectRecord] =
    published(run, JobNames.Extract, ExtractOutputs.Rejects)
      .map(l => RejectRecord.read(l).fold(e => fail(s"$e: $l"), identity))

  private def right[A](e: Either[Vector[ValidationError], A]): A =
    e.fold(x => fail(x.toString), identity)

  private def workId(key: String): WorkId = right(StableIds.workId(SourceType.Dblp, key))

  private def venueId(folded: String): VenueId = right(
    StableIds.venueIdFromName(SourceType.Dblp, folded)
  )

  private def assertPartition(run: Run): Unit = {
    val outcomes = DblpCounters.DoiOutcomes.map(run.extract).sum
    assertResult(
      run.extract(DblpCounters.Accepted),
      "the five R3 outcomes partition accepted works"
    )(outcomes)
    assertResult(run.extract(DblpCounters.Input))(
      run.extract(DblpCounters.Accepted) + run.extract(DblpCounters.Rejected)
    )
  }

  // ---- run A: accepted records ------------------------------------------------------------------

  private val longDoiTail = "İ" * 300
  private val longDoi = "https://doi.org/10.1/" + longDoiTail
  private val dedupLinks = Vector(
    ee("https://doi.org/10.1/X"),
    ee("http://dx.doi.org/10.1/x"),
    url("doi:10.1/X"),
    ee("HTTPS://DOI.ORG/10.1/x"),
    ee("HTTP://DOI.ORG/10.1/X"),
    ee("https://dx.doi.org/10.1/X")
  )
  private val unicodeAuthorsXml = Vector(
    "Ｊｏｈｎ",
    "Аlice",
    "Müller",
    "Müller",
    "Kelvin",
    "İlker",
    "Jo‍hn",
    "𝐀lice",
    "&#x4D;&#252;ller"
  )
  private val unicodeRaw = unicodeAuthorsXml.updated(8, "Müller")
  private val unicodeNormalized = Vector(
    "ｊｏｈｎ",
    "аlice",
    "müller",
    "müller",
    "kelvin",
    "i̇lker",
    "jo‍hn",
    "𝐀lice",
    "müller"
  )

  private val recordsA: Vector[String] = Vector(
    inproceedings("f/r2", Seq("Hai Jin 0001", "Yu  Zhang 0027", "Name Nbsp 0003"), "R2 Work"),
    inproceedings("f/doi/pop", title = "Pop", links = Seq(ee("https://doi.org/10.1145/ABC.123"))),
    inproceedings("f/doi/dedup", title = "Dedup", links = dedupLinks),
    inproceedings(
      "f/doi/multi",
      title = "Multi",
      links = Seq(ee("https://doi.org/10.1/a"), ee("https://doi.org/10.1/b"))
    ),
    inproceedings("f/doi/above", title = "Above", links = Seq(ee(longDoi))),
    inproceedings(
      "f/doi/none",
      title = "None",
      links = Seq(ee("https://example.org/paper/10.1/x"), url("db/conf/adv/x.html"))
    ),
    inproceedings("f/doi/left", title = "Left", links = Seq(ee("https://doi.org/"))),
    inproceedings("f/doi/bare", title = "Bare", links = Seq(ee("10.1145/XYZ"))),
    inproceedings(
      "f/doi/mixed",
      title = "Mixed",
      links = Seq(ee("https://doi.org/10.1/m"), ee("https://example.org/m"))
    ),
    inproceedings(
      "f/doi/left-shaped",
      title = "Left Shaped",
      links = Seq(ee("doi:"), ee("https://doi.org/10.1/q"))
    ),
    "<inproceedings key=\"f/u/1\">" + unicodeAuthorsXml.map(a => s"<author>$a</author>").mkString +
      "<title>Ｔｉｔｌｅ <i>Nested</i> Text</title><year>2011</year>" +
      "<booktitle>ADV</booktitle></inproceedings>",
    inproceedings("f/u/multiline", title = "Line one\n   line two"),
    inproceedings("f/u/k", title = "Latin k key"),
    inproceedings("f/u/к", title = "Cyrillic ka key"),
    inproceedings("f/v/1", title = "V1", booktitle = Some("AdvConf")),
    inproceedings("f/v/2", title = "V2", booktitle = Some("advconf")),
    inproceedings("f/v/3", title = "V3", booktitle = Some("AdvConf"))
  )

  private lazy val runA = runBytes("fields-a", utf8(documentText(recordsA)))

  test("run A succeeds with every record accepted and the R3 partition holding") {
    assertResult(RunOutcome.Succeeded, runA.describe)(runA.outcome)
    assertResult(17L)(runA.extract(DblpCounters.Input))
    assertResult(17L)(runA.extract(DblpCounters.Accepted))
    assertResult(0L)(runA.extract(DblpCounters.Rejected))
    assertResult(17L)(runA.extract(DblpCounters.PublishedWorks))
    assertResult(27L)(runA.extract(DblpCounters.Mentions))
    assertResult(39L)(runA.pairs(DblpCounters.EmittedPair))
    assertPartition(runA)
  }

  test("R2: rawName is exact, normalizedName is the folded rawName with its digits, no suffix") {
    val w = works(runA)("f/r2")
    assertResult(Vector("Hai Jin 0001", "Yu  Zhang 0027", "Name Nbsp 0003"))(
      w.authors.map(_.rawName)
    )
    assertResult(Vector("hai jin 0001", "yu zhang 0027", "name nbsp 0003"))(
      w.authors.map(_.normalizedName)
    )
    assert(w.authors.forall(_.homonymSuffix.isEmpty))
    assertResult(Vector(0, 1, 2))(w.authors.map(_.position))
    w.authors.foreach { m =>
      assertResult(right(StableIds.mentionId(workId("f/r2"), m.position, m.rawName)))(m.mentionId)
    }
  }

  test("R3: each work outcome, with deduplication across wrappers and letter case") {
    val byKey = works(runA)
    assertResult(Some("10.1145/abc.123"))(byKey("f/doi/pop").doi)
    assertResult(Some("10.1/x"))(byKey("f/doi/dedup").doi)
    assertResult(dedupLinks.map(_._2))(byKey("f/doi/dedup").sourceUrls)
    assertResult(None)(byKey("f/doi/multi").doi)
    assertResult(Vector("https://doi.org/10.1/a", "https://doi.org/10.1/b"))(
      byKey("f/doi/multi").sourceUrls
    )
    assertResult(None)(byKey("f/doi/above").doi)
    assertResult(Vector(longDoi))(byKey("f/doi/above").sourceUrls)
    assertResult(None)(byKey("f/doi/none").doi)
    assertResult(None)(byKey("f/doi/left").doi)
    assertResult(Vector("https://doi.org/"))(byKey("f/doi/left").sourceUrls)
    assertResult(Some("10.1145/xyz"))(byKey("f/doi/bare").doi)
    assertResult(Some("10.1/m"))(byKey("f/doi/mixed").doi)
    assertResult(Some("10.1/q"))(byKey("f/doi/left-shaped").doi)
    assertResult(Vector("doi:", "https://doi.org/10.1/q"))(byKey("f/doi/left-shaped").sourceUrls)

    // Hand counts. Works: populated pop, dedup, bare, mixed, left-shaped; multiple: multi;
    // above the limit: above (300 x U+0130 lower-cases to 600 units, so 605 > 512, while the raw
    // value is 321 units, a token); not shaped: the other ten.
    assertResult(5L)(runA.extract(DblpCounters.DoiPopulated))
    assertResult(1L)(runA.extract(DblpCounters.MultiDoiWork))
    assertResult(1L)(runA.extract(DblpCounters.DoiAboveTokenLimit))
    assertResult(0L)(runA.extract(DblpCounters.DoiContractInvalid))
    assertResult(10L)(runA.extract(DblpCounters.DoiNotShaped))
    // Values: 1 + 6 + 2 + 1 + 2 + 1 + 1 + 2 + 2 inspected; shaped 1 + 6 + 2 + 1 + 1 + 1 + 1;
    // Left: "https://doi.org/" and "doi:" are tokens with nothing after the wrapper.
    assertResult(18L)(runA.extract(DblpCounters.LinkValuesInspected))
    assertResult(13L)(runA.extract(DblpCounters.LinkValuesDoiShaped))
    assertResult(2L)(runA.extract(DblpCounters.LinkValuesLexicalLeft))
  }

  test("Unicode and confusables stay distinct; only NFC and lower-casing apply") {
    val byKey = works(runA)
    val w = byKey("f/u/1")
    assertResult(unicodeRaw)(w.authors.map(_.rawName))
    assertResult(unicodeNormalized)(w.authors.map(_.normalizedName))
    // Same normalized name, different raw names or positions: different mention IDs.
    assertResult(9)(w.authors.map(_.mentionId).distinct.size)
    assertResult("Ｔｉｔｌｅ Nested Text")(w.title)
    assertResult("ｔｉｔｌｅ nested text")(w.normalizedTitle)
    assertResult("Line one\n   line two")(byKey("f/u/multiline").title)
    assertResult("line one line two")(byKey("f/u/multiline").normalizedTitle)
    assert(byKey.contains("f/u/k") && byKey.contains("f/u/к"))
    assert(byKey("f/u/k").workId != byKey("f/u/к").workId)
  }

  test(
    "provenance: job name, one SourceRef by key, run ID and dblp-slice-v2; venues use the pointer"
  ) {
    works(runA).values.foreach { w =>
      val p = w.provenance
      assertResult("DblpExtractJob")(p.producer)
      assertResult(Vector(right(SourceRef.create(SourceType.Dblp, Snapshot, w.sourceRecordId))))(
        p.sources
      )
      assertResult(runA.runId)(p.runId)
      assertResult(Some("dblp-slice-v2"))(p.policyVersion)
      assertResult(workId(w.sourceRecordId))(w.workId)
      assertResult(Some("inproceedings"))(w.recordType)
    }
    val vs = venues(runA)
    assertResult(Set(("adv", "ADV"), ("advconf", "AdvConf"), ("advconf", "advconf")))(
      vs.map(v => (v.normalizedName, v.name)).toSet
    )
    assertResult(3)(vs.size)
    vs.foreach { v =>
      assertResult(venueId(v.normalizedName))(v.venueId)
      assertResult(Vector.empty)(v.provenance.sources)
      assertResult(Some("works-by-venueId:" + v.venueId.value))(v.provenance.sourcesPointer)
    }
    assertResult(1L)(runA.extract(DblpCounters.VenueNameVariant))
    val byKey = works(runA)
    assertResult(Some(venueId("advconf")))(byKey("f/v/2").venueId)
    assertResult(byKey("f/v/1").venueId)(byKey("f/v/2").venueId)
  }

  // ---- run B: rejects and record-shape rules ----------------------------------------------------

  private def raw(key: String, inner: String, attributes: String = ""): String =
    s"<inproceedings key=\"$key\"$attributes>$inner</inproceedings>"

  private val author = "<author>B Author</author>"
  private val rejectedB: Vector[(String, String, RejectReason)] = Vector(
    (
      "f/b/space",
      raw("f/b/space", author + "<title>t</title><ee>https://example.org/a b</ee>"),
      RejectReason.SourceUrlNotToken
    ),
    (
      "f/b/pad",
      raw("f/b/pad", author + "<title>t</title><ee> https://doi.org/10.1/p </ee>"),
      RejectReason.SourceUrlNotToken
    ),
    (
      "No Key Title",
      "<inproceedings>" + author + "<title>No Key Title</title></inproceedings>",
      RejectReason.MissingKey
    ),
    (
      "bad key",
      "<inproceedings key=\"bad key\">" + author + "<title>t</title></inproceedings>",
      RejectReason.InvalidKey
    ),
    ("f/b/notitle", raw("f/b/notitle", author), RejectReason.MissingTitle),
    (
      "f/b/blanktitle",
      raw("f/b/blanktitle", author + "<title>  \t </title>"),
      RejectReason.MissingTitle
    ),
    (
      "f/b/twotitles",
      raw("f/b/twotitles", author + "<title>A</title><title>B</title>"),
      RejectReason.MultipleTitles
    ),
    (
      "f/b/year-space",
      raw("f/b/year-space", author + "<title>t</title><year> 2020</year>"),
      RejectReason.InvalidYear
    ),
    (
      "f/b/year-wide",
      raw("f/b/year-wide", author + "<title>t</title><year>２０２０</year>"),
      RejectReason.InvalidYear
    ),
    (
      "f/b/year-low",
      raw("f/b/year-low", author + "<title>t</title><year>0999</year>"),
      RejectReason.InvalidYear
    ),
    (
      "f/b/year-two",
      raw("f/b/year-two", author + "<title>t</title><year>2020</year><year>2021</year>"),
      RejectReason.InvalidYear
    ),
    (
      "f/b/blankauthor",
      raw("f/b/blankauthor", "<author>  </author><title>t</title>"),
      RejectReason.BlankAuthor
    ),
    (
      "f/b/orcid-space",
      raw("f/b/orcid-space", "<author orcid=\"0000 0001\">O</author><title>t</title>"),
      RejectReason.SourceAuthorIdNotToken
    ),
    (
      "f/b/twovenues",
      raw(
        "f/b/twovenues",
        author + "<title>t</title><booktitle>A</booktitle><booktitle>B</booktitle>"
      ),
      RejectReason.MultipleVenues
    )
  )
  private val acceptedB: Vector[String] = Vector(
    raw(
      "f/b/dupexact",
      author + "<title>t</title><ee>https://example.org/d</ee><ee>https://example.org/d</ee>"
    ),
    raw("f/b/sametitles", author + "<title>Same</title><title>Same</title>"),
    raw("f/b/year-same", author + "<title>t</title><year>2020</year><year>2020</year>"),
    raw("f/b/noyear", author + "<title>t</title>"),
    raw("f/b/orcid-any", "<author orcid=\"not-an-orcid\">O</author><title>t</title>"),
    raw(
      "f/b/samevenue",
      author + "<title>t</title><booktitle>A</booktitle><booktitle>A</booktitle>"
    ),
    raw(
      "f/b/unmapped",
      "stray" + "<author orcid=\"0000-0001-0000-0001\">U</author><title lang=\"en\">t</title>" +
        "<pages>1-2</pages><note>n</note>",
      " mdate=\"2020-01-01\""
    ),
    raw("f/b/noauthor", "<title>Nobody</title>")
  )

  private lazy val runB = runBytes("fields-b", utf8(documentText(rejectedB.map(_._2) ++ acceptedB)))

  test("run B: each field rule gives its reject, found by its own record's excerpt") {
    assertResult(RunOutcome.Succeeded, runB.describe)(runB.outcome)
    assertResult(22L)(runB.extract(DblpCounters.Input))
    assertResult(8L)(runB.extract(DblpCounters.Accepted))
    assertResult(14L)(runB.extract(DblpCounters.Rejected))
    assertResult(1L)(runB.extract(DblpCounters.MissingKey))
    assertResult(1L)(runB.extract(DblpCounters.reject(RejectReason.MissingKey)))
    assertPartition(runB)
    val found = rejects(runB)
    assertResult(14)(found.size)
    rejectedB.foreach { case (marker, _, reason) =>
      val hits = found.filter(r =>
        r.excerpt.contains("\"" + marker + "\"") || r.excerpt.contains(">" + marker + "<")
      )
      assertResult(Vector(reason), marker)(hits.map(_.reason))
    }
  }

  test(
    "run B: accepted shapes keep their values, and the unmapped counters count what was dropped"
  ) {
    val byKey = works(runB)
    assertResult(
      Set(
        "f/b/dupexact",
        "f/b/sametitles",
        "f/b/year-same",
        "f/b/noyear",
        "f/b/orcid-any",
        "f/b/samevenue",
        "f/b/unmapped",
        "f/b/noauthor"
      )
    )(byKey.keySet)
    assertResult(Vector("https://example.org/d"))(byKey("f/b/dupexact").sourceUrls)
    assertResult(1L)(runB.extract(DblpCounters.SourceUrlExactDuplicate))
    assertResult("Same")(byKey("f/b/sametitles").title)
    assertResult(Some(2020))(byKey("f/b/year-same").year)
    assertResult(None)(byKey("f/b/noyear").year)
    assertResult(Vector(Vector("not-an-orcid")))(
      byKey("f/b/orcid-any").authors.map(_.sourceAuthorIds)
    )
    assertResult(2L)(runB.extract(DblpCounters.AuthorOrcidAssertions))
    assertResult(Some(venueId("a")))(byKey("f/b/samevenue").venueId)
    assertResult(Vector.empty)(byKey("f/b/noauthor").authors)
    // f/b/unmapped: pages and note; mdate on the record and lang on title; one run of text.
    assertResult(2L)(runB.extract(DblpCounters.UnmappedChildElement))
    assertResult(2L)(runB.extract(DblpCounters.UnmappedAttribute))
    assertResult(1L)(runB.extract(DblpCounters.UnmappedRecordText))
  }

  // ---- run C: duplicate keys --------------------------------------------------------------------

  private val equalRecord = inproceedings("dup/equal", Seq("Dup One", "Dup Two"), "Equal")
  private val recordsC = Vector(
    equalRecord,
    equalRecord,
    "<inproceedings key=\"dup/layout\"><author>L</author><title>Layout</title></inproceedings>",
    "<inproceedings  key='dup/layout' ><author >L</author ><title>Layout</title ></inproceedings >",
    inproceedings("dup/differ", Seq("D"), "One"),
    inproceedings("dup/differ", Seq("D"), "Two"),
    inproceedings("dup/Case", Seq("C"), "Upper"),
    inproceedings("dup/case", Seq("C"), "Lower")
  )
  private lazy val runC = runBytes("fields-c", utf8(documentText(recordsC)))

  test(
    "duplicate keys: equal content is one work and a DUPLICATE; differing content is a conflict only"
  ) {
    assertResult(RunOutcome.Succeeded, runC.describe)(runC.outcome)
    assertResult(8L)(runC.extract(DblpCounters.Input))
    assertResult(8L)(runC.extract(DblpCounters.Accepted))
    assertResult(2L)(runC.extract(DblpCounters.Duplicate))
    assertResult(1L)(runC.extract(DblpCounters.Conflict))
    assertResult(4L)(runC.extract(DblpCounters.PublishedWorks))
    assertResult(10L)(runC.extract(DblpCounters.Mentions))
    assertResult(5L)(runC.extract(DblpCounters.PublishedMentions))
    assertPartition(runC)
    assertResult(Set("dup/equal", "dup/layout", "dup/Case", "dup/case"))(works(runC).keySet)
    val conflicts = published(runC, JobNames.Extract, ExtractOutputs.Conflicts)
      .map(l => WorkRecord.read(l).fold(e => fail(e.toString), identity))
    assertResult(Vector("One", "Two"))(conflicts.map(_.title).sorted)
    assert(conflicts.forall(_.sourceRecordId == "dup/differ"))
    // The repeat is not a second team, so it adds no pair: one pair from dup/equal.
    assertResult(4L)(runC.team(DblpCounters.Teams))
    assertResult(1L)(runC.pairs(DblpCounters.EmittedPair))
    assertResult(1)(publishedPairLines(runC).size)
  }
}
