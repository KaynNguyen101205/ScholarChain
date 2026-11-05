package scholarchain.adversarial.hadoop

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import CrossrefAdversarialSupport._
import SourceAdversarialSupport._

// The DEFENSIVE field rules of the 4G-C4 adversarial matrix (phase-4g/16 §1-§4 and §7, as amended
// by 17 §7, §8 and §10). Every line here is SYNTHETIC, built from the design text, and run through
// the public CrossrefWorkAssembler with a fixed context; nothing here is a claim about the acquired
// sample. Each test is named "DEFENSIVE: ...". Expected outcomes come only from the design; where
// the design leaves a reading open, this spec asserts only what it states (outcome class, reason,
// the failing top-level field) and nothing about the open part. Owner of any failure:
// hadoop-engineer.
class CrossrefFieldAdversarialSpec extends AnyFunSuite {

  private val design = SourceBounds.design.records

  /** A rejected line: reason, the failing field, an empty excerpt and its counters. */
  private def rejected(
      label: String,
      text: String,
      reason: String,
      pathPrefix: Option[String] = None,
      limits: OpenAlexLimits = design
  ): SourceRejectRecord = {
    val r = assemble(text, limits)
    assert(!r.isAccepted, s"$label was accepted")
    val rej = r.reject
    assertResult(reason, label)(rej.reason.wire)
    pathPrefix.foreach(p =>
      assert(rej.fieldPath.exists(_.startsWith(p)), s"$label fieldPath=${rej.fieldPath}")
    )
    assertResult("", label + " excerpt")(rej.excerpt)
    assertResult(1L, label + " REJECT_EXCERPT_SUPPRESSED")(r.tally("REJECT_EXCERPT_SUPPRESSED"))
    assertResult(SourceType.Crossref, label)(rej.source)
    assertResult(CrSnapshot, label)(rej.snapshot)
    assertResult(FixedRunId, label)(rej.runId)
    assertResult(1L, label)(r.counter(CrossrefCounters.Rejected))
    assertResult(0L, label)(r.counter(CrossrefCounters.Accepted))
    assertResult(1L, label)(
      r.counter(CrossrefCounters.reject(SourceRejectReason.fromWire(reason).get))
    )
    rej
  }

  private def accepted(label: String, text: String, limits: OpenAlexLimits = design): Assembled = {
    val r = assemble(text, limits)
    r.outcome match {
      case CrossrefRejected(rej, _) =>
        fail(s"$label rejected ${rej.reason.wire} at ${rej.fieldPath}")
      case _ => ()
    }
    assertResult(1L, label)(r.counter(CrossrefCounters.Accepted))
    r
  }

  private def workOf(r: Assembled): WorkRecord = r.bundle.work
  private def venueOf(r: Assembled): Option[Venue] =
    r.accepted.venue.map { case (_, line) =>
      Venue.read(line).fold(e => fail(e.toString), identity)
    }

  private val Orcid = "0000-0002-1825-0097"
  private val OrcidUrl = "https://orcid.org/" + Orcid
  private val Ror = "https://ror.org/02mhbdp94"

  // ---- DOI (16 §1 D-C1, 17 §10) -----------------------------------------------------------------

  test("DEFENSIVE: DOI absent is MISSING_ID and counts MISSING_KEY; no key") {
    val r = assemble(cr("x", drop = Set("DOI")))
    val rej = rejected("absent", cr("x", drop = Set("DOI")), "MISSING_ID")
    assertResult(None)(rej.key)
    assertResult(1L)(r.counter(CrossrefCounters.MissingKey))
  }

  test("DEFENSIVE: DOI null or not a string is MALFORMED_FIELD at DOI") {
    rejected("null", cr("x", fields = Seq("DOI" -> "null")), "MALFORMED_FIELD", Some("DOI"))
    rejected("number", cr("x", fields = Seq("DOI" -> "5")), "MALFORMED_FIELD", Some("DOI"))
    rejected("array", cr("x", fields = Seq("DOI" -> arr(s("10.5555/a")))), "MALFORMED_FIELD")
  }

  test("DEFENSIVE: DOI with a control character or a lone surrogate is INVALID_TEXT") {
    rejected(
      "NUL",
      cr("x", fields = Seq("DOI" -> "\"10.5555/a\\u0000\"")),
      "INVALID_TEXT",
      Some("DOI")
    )
    rejected(
      "tab",
      cr("x", fields = Seq("DOI" -> "\"10.5555/a\\tb\"")),
      "INVALID_TEXT",
      Some("DOI")
    )
    rejected("U+0001", cr("x", fields = Seq("DOI" -> "\"10.5555/\\u0001\"")), "INVALID_TEXT")
    val lone = rejected(
      "lone surrogate",
      cr("x", fields = Seq("DOI" -> "\"10.5555/\\ud800\"")),
      "INVALID_TEXT",
      Some("DOI")
    )
    assertResult(None, "a key that is not well formed is omitted")(lone.key)
  }

  test("DEFENSIVE: DOI wrappers, whitespace, blank and non-DOI text are INVALID_ANCHOR") {
    val cases = Vector(
      "https://doi.org/10.5555/adv-1",
      "http://dx.doi.org/10.5555/adv-1",
      "doi:10.5555/adv-1",
      " 10.5555/adv-1",
      "10.5555/adv-1 ",
      "10.5555/adv 1",
      "",
      "   ",
      "not-a-doi"
    )
    cases.foreach { raw =>
      val rej = rejected("'" + raw + "'", cr(raw), "INVALID_ANCHOR", Some("DOI"))
      assertResult(Some(raw), "the key is the raw DOI")(rej.key)
    }
  }

  test("DEFENSIVE: a 512-character DOI is accepted; 513 characters is INVALID_ANCHOR with no key") {
    val at = "10.5555/" + ("a" * 504)
    assertResult(512)(at.length)
    assertResult("crossref:" + at)(workOf(accepted("512", cr(at))).workId.value)
    val over = "10.5555/" + ("a" * 505)
    val rej = rejected("513", cr(over), "INVALID_ANCHOR", Some("DOI"))
    assertResult(None)(rej.key)
  }

  test("DEFENSIVE: an upper-case DOI is folded for the ID and kept raw in the DOI assertion") {
    val raw = "10.5555/ADV-Upper.Case"
    val folded = "10.5555/adv-upper.case"
    val r = accepted("upper", cr(raw))
    val w = workOf(r)
    assertResult("crossref:" + folded)(w.workId.value)
    assertResult(folded)(w.sourceRecordId)
    assertResult(Some(folded))(w.doi)
    assertResult("W|crossref:" + folded)(r.accepted.workKey)
    val dois = r.bundle.assertions.filter(_.namespace == IdentifierNamespace.Doi)
    assertResult(1)(dois.size)
    assertResult(SourceSubjectKind.Work)(dois.head.subjectKind)
    assertResult(w.workId.value)(dois.head.subjectId)
    assertResult("DOI")(dois.head.sourcePath)
    assertResult(raw)(dois.head.rawValue)
    assertResult(Some(folded))(dois.head.normalizedValue)
    assertResult(1L)(r.tally("DOI_RAW_DIFFERS_FROM_NORMALIZED"))
    assertResult(Vector(SourceRef.create(SourceType.Crossref, CrSnapshot, folded).toOption.get))(
      w.provenance.sources
    )
    assertResult(0L)(accepted("lower", cr(folded)).tally("DOI_RAW_DIFFERS_FROM_NORMALIZED"))
  }

  // ---- title (16 §2, 17 §10) --------------------------------------------------------------------

  test("DEFENSIVE: title takes the first non-blank member raw; others are counted") {
    val two =
      accepted("two", cr("10.5555/t1", fields = Seq("title" -> arr(s("First"), s("Second")))))
    assertResult("First")(workOf(two).title)
    assertResult(1L)(two.tally("TITLE_EXTRA_MEMBER"))
    val nul = accepted("null first", cr("10.5555/t2", fields = Seq("title" -> arr("null", s("B")))))
    assertResult("B")(workOf(nul).title)
    assertResult(1L)(nul.tally("NULL_MEMBER_TITLE"))
    val blank =
      accepted(
        "blank first",
        cr("10.5555/t3", fields = Seq("title" -> arr(s(" "), s("C"), s("D"))))
      )
    assertResult("C")(workOf(blank).title)
    assertResult(1L)(blank.tally("BLANK_MEMBER_TITLE"))
    assertResult(1L)(blank.tally("TITLE_EXTRA_MEMBER"))
    val spaced =
      accepted("spacing", cr("10.5555/t4", fields = Seq("title" -> arr(s("A  &amp; <i>B</i>")))))
    assertResult("A  &amp; <i>B</i>", "no decoding, no collapse")(workOf(spaced).title)
    assertResult("a &amp; <i>b</i>")(workOf(spaced).normalizedTitle)
  }

  test("DEFENSIVE: no non-blank title member is MISSING_TITLE, with no fallback") {
    rejected("[]", cr("10.5555/t5", fields = Seq("title" -> arr())), "MISSING_TITLE", Some("title"))
    val blanks = assemble(cr("10.5555/t6", fields = Seq("title" -> arr(s(" "), s("\t")))))
    rejected(
      "blanks",
      cr("10.5555/t6", fields = Seq("title" -> arr(s(" "), s("\t")))),
      "MISSING_TITLE"
    )
    assertResult(2L)(blanks.tally("BLANK_MEMBER_TITLE"))
    rejected("[null]", cr("10.5555/t7", fields = Seq("title" -> arr("null"))), "MISSING_TITLE")
    rejected("absent", cr("10.5555/t8", drop = Set("title")), "MISSING_TITLE")
    rejected(
      "container-title is not a fallback",
      cr("10.5555/t9", fields = Seq("title" -> arr(), "container-title" -> arr(s("Venue")))),
      "MISSING_TITLE"
    )
  }

  test("DEFENSIVE: title null, not an array, or a non-string member is MALFORMED_FIELD") {
    rejected(
      "null",
      cr("10.5555/ta", fields = Seq("title" -> "null")),
      "MALFORMED_FIELD",
      Some("title")
    )
    rejected(
      "string",
      cr("10.5555/tb", fields = Seq("title" -> s("T"))),
      "MALFORMED_FIELD",
      Some("title")
    )
    rejected(
      "[1]",
      cr("10.5555/tc", fields = Seq("title" -> arr("1"))),
      "MALFORMED_FIELD",
      Some("title")
    )
    rejected("[{}]", cr("10.5555/td", fields = Seq("title" -> arr("{}"))), "MALFORMED_FIELD")
  }

  test(
    "DEFENSIVE: title text with U+0000 or a lone surrogate is INVALID_TEXT; type is checked first"
  ) {
    rejected(
      "NUL",
      cr("10.5555/te", fields = Seq("title" -> "[\"a\\u0000b\"]")),
      "INVALID_TEXT",
      Some("title")
    )
    rejected(
      "lone",
      cr("10.5555/tf", fields = Seq("title" -> "[\"\\udc00\"]")),
      "INVALID_TEXT",
      Some("title")
    )
    rejected(
      "wrong type before invalid text",
      cr("10.5555/tg", fields = Seq("title" -> "[\"a\\u0000\",5]")),
      "MALFORMED_FIELD",
      Some("title")
    )
  }

  // ---- container-title and venues (16 §2 F-3, F-4) ---------------------------------------------

  test("DEFENSIVE: container-title gives one venue, the first non-blank member") {
    val r = accepted(
      "two members",
      cr("10.5555/c1", fields = Seq("container-title" -> arr(s("Series  Name"), s("Book"))))
    )
    val v = venueOf(r).get
    assertResult("Series  Name")(v.name)
    assertResult("series name")(v.normalizedName)
    assertResult(StableIds.venueIdFromName(SourceType.Crossref, "series name").toOption)(
      Some(v.venueId)
    )
    assertResult(Some(v.venueId))(workOf(r).venueId)
    assertResult("V|" + v.venueId.value)(r.accepted.venue.get._1)
    assertResult(None)(v.venueType)
    assertResult(Vector.empty)(v.externalIds)
    assertResult(Vector.empty)(v.provenance.sources)
    assertResult(Some("works-by-venueId:" + v.venueId.value))(v.provenance.sourcesPointer)
    assertResult(Some(Policy))(v.provenance.policyVersion)
    assertResult(FixedRunId)(v.provenance.runId)
    assertResult(1L)(r.tally("CONTAINER_TITLE_EXTRA_MEMBER"))
    assertResult(1L)(r.counter(CrossrefCounters.VenuePopulated))
    val n = accepted(
      "null member",
      cr("10.5555/c2", fields = Seq("container-title" -> arr("null", s("B"))))
    )
    assertResult(Some("B"))(venueOf(n).map(_.name))
    assertResult(1L)(n.tally("NULL_MEMBER_CONTAINER_TITLE"))
  }

  test("DEFENSIVE: container-title absent, null or all blank gives no venue and a tally") {
    val absent = accepted("absent", cr("10.5555/c3"))
    assertResult(None)(workOf(absent).venueId)
    assertResult(None)(absent.accepted.venue)
    assertResult(1L)(absent.tally("FIELD_MISSING_CONTAINER_TITLE"))
    assertResult(1L)(absent.counter(CrossrefCounters.VenueAbsent))
    val nul = accepted("null", cr("10.5555/c4", fields = Seq("container-title" -> "null")))
    assertResult(None)(nul.accepted.venue)
    assertResult(1L)(nul.tally("FIELD_NULL_CONTAINER_TITLE"))
    val blank =
      accepted("blank", cr("10.5555/c5", fields = Seq("container-title" -> arr(s(" "), s("")))))
    assertResult(None)(blank.accepted.venue)
    assertResult(None)(workOf(blank).venueId)
    assertResult(1L)(blank.tally("FIELD_BLANK_CONTAINER_TITLE"))
    assertResult(2L)(blank.tally("BLANK_MEMBER_CONTAINER_TITLE"))
    val empty = accepted("[]", cr("10.5555/c6", fields = Seq("container-title" -> arr())))
    assertResult(None)(empty.accepted.venue)
  }

  test("DEFENSIVE: container-title of the wrong type, or with bad text, is a reject") {
    rejected(
      "string",
      cr("10.5555/c7", fields = Seq("container-title" -> s("V"))),
      "MALFORMED_FIELD",
      Some("container-title")
    )
    rejected(
      "[5]",
      cr("10.5555/c8", fields = Seq("container-title" -> arr("5"))),
      "MALFORMED_FIELD",
      Some("container-title")
    )
    rejected(
      "NUL",
      cr("10.5555/c9", fields = Seq("container-title" -> "[\"V\\u0000\"]")),
      "INVALID_TEXT",
      Some("container-title")
    )
  }

  // ---- type --------------------------------------------------------------------------------------

  test(
    "DEFENSIVE: type is copied raw; absent, null and blank are tallies; wrong type is MALFORMED_FIELD"
  ) {
    assertResult(Some("posted-content-unknown"))(
      workOf(
        accepted("unknown", cr("10.5555/y1", fields = Seq("type" -> s("posted-content-unknown"))))
      ).recordType
    )
    val absent = accepted("absent", cr("10.5555/y2"))
    assertResult(None)(workOf(absent).recordType)
    assertResult(1L)(absent.tally("FIELD_MISSING_TYPE"))
    assertResult(1L)(
      accepted("null", cr("10.5555/y3", fields = Seq("type" -> "null"))).tally("FIELD_NULL_TYPE")
    )
    val blank = accepted("blank", cr("10.5555/y4", fields = Seq("type" -> s(" "))))
    assertResult(None)(workOf(blank).recordType)
    assertResult(1L)(blank.tally("FIELD_BLANK_TYPE"))
    rejected(
      "number",
      cr("10.5555/y5", fields = Seq("type" -> "5")),
      "MALFORMED_FIELD",
      Some("type")
    )
  }

  // ---- the year rule (16 §3, 17 §10) -------------------------------------------------------------

  private def year(r: Assembled): Option[Int] = workOf(r).year

  test(
    "DEFENSIVE: [[null]] with a published-print year present gives NO year (the discriminator)"
  ) {
    val r = accepted(
      "issued [[null]] + published-print 2004",
      cr(
        "10.5555/adv.2002.y1",
        fields = Seq(
          "issued" -> dateParts("[[null]]"),
          "published-print" -> dateParts("[[2004]]"),
          "created" -> obj("date-parts" -> "[[2003,1,2]]", "date-time" -> s("2003-01-02T00:00:00Z"))
        )
      )
    )
    assertResult(None)(year(r))
    assertResult(1L)(r.tally("ISSUED_YEAR_NULL"))
    assertResult(1L)(r.tally("YEAR_ONLY_IN_PUBLISHED_DATES"))
    assertResult(0L)(r.tally("YEAR_CONFLICT_PUBLISHED_PRINT"))
    assertResult(1L)(r.counter(CrossrefCounters.YearAbsent))
    assertResult(0L)(r.counter(CrossrefCounters.YearPopulated))
    assert(!r.accepted.bundle.contains("\"year\":2004"), r.accepted.bundle)
    val online = accepted(
      "issued [[null]] + published-online 2004",
      cr(
        "10.5555/y2",
        fields =
          Seq("issued" -> dateParts("[[null]]"), "published-online" -> dateParts("[[2004,3]]"))
      )
    )
    assertResult(None)(year(online))
    assertResult(1L)(online.tally("YEAR_ONLY_IN_PUBLISHED_DATES"))
  }

  test("DEFENSIVE: [[null]] with no published year: no year and no YEAR_ONLY_IN_PUBLISHED_DATES") {
    val r = accepted(
      "issued [[null]] + published-print [[null]]",
      cr(
        "10.5555/y3",
        fields = Seq("issued" -> dateParts("[[null]]"), "published-print" -> dateParts("[[null]]"))
      )
    )
    assertResult(None)(year(r))
    assertResult(0L)(r.tally("YEAR_ONLY_IN_PUBLISHED_DATES"))
    assertResult(1L)(r.tally("NOT_STORED_FIELD_UNREADABLE"))
  }

  test("DEFENSIVE: issued absent or null gives no year and its tally") {
    val absent = accepted("absent", cr("10.5555/y4"))
    assertResult(None)(year(absent))
    assertResult(1L)(absent.tally("FIELD_MISSING_ISSUED"))
    val nul = accepted("null", cr("10.5555/y5", fields = Seq("issued" -> "null")))
    assertResult(None)(year(nul))
    assertResult(1L)(nul.tally("FIELD_NULL_ISSUED"))
  }

  test("DEFENSIVE: issued shapes: no date-parts, [], [[]] and a wrong type are MALFORMED_FIELD") {
    Vector("{}", dateParts("[]"), dateParts("[[]]"), s("2005"), dateParts("null")).foreach { v =>
      rejected(
        "issued " + v,
        cr("10.5555/y6", fields = Seq("issued" -> v)),
        "MALFORMED_FIELD",
        Some("issued")
      )
    }
  }

  test(
    "DEFENSIVE: an integer year outside 1000-9999 is INVALID_YEAR; a string or float is MALFORMED"
  ) {
    Vector("[[999]]", "[[10000]]", "[[0]]", "[[-2005]]").foreach { p =>
      rejected(
        p,
        cr("10.5555/y7", fields = Seq("issued" -> dateParts(p))),
        "INVALID_YEAR",
        Some("issued")
      )
    }
    Vector("[[\"2005\"]]", "[[2005.5]]", "[[2005.0]]", "[[2.005e3]]", "[[true]]").foreach { p =>
      rejected(
        p,
        cr("10.5555/y8", fields = Seq("issued" -> dateParts(p))),
        "MALFORMED_FIELD",
        Some("issued")
      )
    }
    assertResult(Some(1000))(
      year(accepted("1000", cr("10.5555/y9", fields = Seq("issued" -> dateParts("[[1000]]")))))
    )
    assertResult(Some(9999))(
      year(accepted("9999", cr("10.5555/ya", fields = Seq("issued" -> dateParts("[[9999]]")))))
    )
  }

  test("DEFENSIVE: [[y, null]] keeps y and counts precision; extra date-parts keep [0][0]") {
    val p = accepted(
      "[[2005,null]]",
      cr("10.5555/yb", fields = Seq("issued" -> dateParts("[[2005,null]]")))
    )
    assertResult(Some(2005))(year(p))
    assertResult(1L)(p.tally("ISSUED_DATE_PRECISION_DROPPED"))
    val e = accepted(
      "[[2005],[2006]]",
      cr("10.5555/yc", fields = Seq("issued" -> dateParts("[[2005],[2006]]")))
    )
    assertResult(Some(2005))(year(e))
    assertResult(1L)(e.tally("ISSUED_EXTRA_DATE_PARTS"))
    val plain =
      accepted("[[2005]]", cr("10.5555/yd", fields = Seq("issued" -> dateParts("[[2005]]"))))
    assertResult(0L)(plain.tally("ISSUED_DATE_PRECISION_DROPPED"))
  }

  test("DEFENSIVE: conflicts with published-* are tallied, never resolved") {
    val r = accepted(
      "conflicts",
      cr(
        "10.5555/ye",
        fields = Seq(
          "issued" -> dateParts("[[2005]]"),
          "published-print" -> dateParts("[[2004]]"),
          "published-online" -> dateParts("[[2006,1,1]]")
        )
      )
    )
    assertResult(Some(2005))(year(r))
    assertResult(1L)(r.tally("YEAR_CONFLICT_PUBLISHED_PRINT"))
    assertResult(1L)(r.tally("YEAR_CONFLICT_PUBLISHED_ONLINE"))
    assertResult(2L)(r.tally("NOT_STORED_FIELD"))
    val same = accepted(
      "agreeing",
      cr(
        "10.5555/yf",
        fields =
          Seq("issued" -> dateParts("[[2005]]"), "published-print" -> dateParts("[[2005,6]]"))
      )
    )
    assertResult(0L)(same.tally("YEAR_CONFLICT_PUBLISHED_PRINT"))
  }

  test("DEFENSIVE: unreadable published-* is a tally, never a reject and never a year source") {
    Vector(dateParts("[[null]]"), s("2004"), "{}", dateParts("[[\"2004\"]]"), "5").foreach { v =>
      val r = accepted(
        "published-print " + v,
        cr("10.5555/yg", fields = Seq("issued" -> dateParts("[[2005]]"), "published-print" -> v))
      )
      assertResult(Some(2005))(year(r))
      assertResult(1L, v)(r.tally("NOT_STORED_FIELD_UNREADABLE"))
      assertResult(1L, v)(r.tally("NOT_STORED_FIELD"))
      assertResult(0L, v)(r.tally("YEAR_CONFLICT_PUBLISHED_PRINT"))
      val o =
        accepted("published-online " + v, cr("10.5555/yh", fields = Seq("published-online" -> v)))
      assertResult(None)(year(o))
      assertResult(0L, v)(o.tally("YEAR_ONLY_IN_PUBLISHED_DATES"))
    }
  }

  // ---- read-only fields (16 §2, 17 §8, §10) ------------------------------------------------------

  test("DEFENSIVE: deposited is read for its shape only; every other shape is unreadable") {
    val ok = accepted(
      "readable",
      cr("10.5555/d1", fields = Seq("deposited" -> obj("date-time" -> s("2020-01-02T03:04:05Z"))))
    )
    assertResult(1L)(ok.tally("NOT_STORED_FIELD"))
    assertResult(0L)(ok.tally("NOT_STORED_FIELD_UNREADABLE"))
    assert(!ok.accepted.bundle.contains("2020-01-02"))
    val bad = Vector(
      obj("date-time" -> s("2020-01-02")),
      obj("date-time" -> s("2020-01-02T03:04:05.123Z")),
      obj("date-time" -> s("2020-01-02T03:04:05+00:00")),
      obj("date-time" -> s("2020-01-02T03:04:05Z\n")),
      obj("date-time" -> "20200102"),
      obj("timestamp" -> "1577934245000"),
      s("2020-01-02T03:04:05Z"),
      "{}",
      arr()
    )
    bad.foreach { v =>
      val r = accepted("deposited " + v, cr("10.5555/d2", fields = Seq("deposited" -> v)))
      assertResult(1L, v)(r.tally("NOT_STORED_FIELD_UNREADABLE"))
      assertResult(1L, v)(r.tally("NOT_STORED_FIELD"))
    }
    assertResult(1L)(accepted("absent", cr("10.5555/d3")).tally("FIELD_MISSING_DEPOSITED"))
  }

  test("DEFENSIVE: read-only fields of the wrong JSON type are unreadable, never a reject") {
    val cases = Vector(
      "created" -> s("2003"),
      "indexed" -> "5",
      "member" -> "297",
      "prefix" -> "{}",
      "publisher" -> arr(s("P")),
      "is-referenced-by-count" -> s("5"),
      "is-referenced-by-count" -> "5.5",
      "ISSN" -> s("1234-5678"),
      "ISBN" -> "{}"
    )
    cases.foreach { case (k, v) =>
      val r = accepted(s"$k=$v", cr("10.5555/r1", fields = Seq(k -> v)))
      assertResult(1L, s"$k=$v")(r.tally("NOT_STORED_FIELD_UNREADABLE"))
    }
    val good = accepted(
      "readable",
      cr(
        "10.5555/r2",
        fields = Seq(
          "created" -> obj("date-time" -> s("2003-01-02T00:00:00Z")),
          "indexed" -> obj("date-time" -> s("2003-01-02T00:00:00Z")),
          "member" -> s("297"),
          "prefix" -> s("10.5555"),
          "publisher" -> s("Synthetic Press"),
          "is-referenced-by-count" -> "7"
        )
      )
    )
    assertResult(6L)(good.tally("NOT_STORED_FIELD"))
    assertResult(0L)(good.tally("NOT_STORED_FIELD_UNREADABLE"))
    assert(!good.accepted.bundle.contains("Synthetic Press"))
  }

  test("DEFENSIVE: ISSN and ISBN are counted losses; a wrong-typed member is MALFORMED_FIELD") {
    val r = accepted(
      "values",
      cr(
        "10.5555/i1",
        fields = Seq(
          "ISSN" -> arr(s("1111-2222"), s("3333-4444")),
          "ISBN" -> arr(s("9780000000001"), s("9780000000002"), s("9780000000003"))
        )
      )
    )
    assertResult(2L)(r.tally("ISSN_NOT_STORED"))
    assertResult(3L)(r.tally("ISBN_NOT_STORED"))
    Seq("1111-2222", "3333-4444", "9780000000001").foreach(v =>
      assert(!r.accepted.bundle.contains(v))
    )
    val members = accepted(
      "null and blank members",
      cr("10.5555/i2", fields = Seq("ISSN" -> arr("null", s(" ")), "ISBN" -> arr("null", s(""))))
    )
    assertResult(1L)(members.tally("NULL_MEMBER_ISSN"))
    assertResult(1L)(members.tally("BLANK_MEMBER_ISSN"))
    assertResult(1L)(members.tally("NULL_MEMBER_ISBN"))
    assertResult(1L)(members.tally("BLANK_MEMBER_ISBN"))
    rejected(
      "ISSN [5]",
      cr("10.5555/i3", fields = Seq("ISSN" -> arr("5"))),
      "MALFORMED_FIELD",
      Some("ISSN")
    )
    rejected(
      "ISBN [{}]",
      cr("10.5555/i4", fields = Seq("ISBN" -> arr("{}"))),
      "MALFORMED_FIELD",
      Some("ISBN")
    )
    val absent = accepted("absent", cr("10.5555/i5"))
    assertResult(1L)(absent.tally("FIELD_MISSING_ISSN"))
    assertResult(1L)(absent.tally("FIELD_MISSING_ISBN"))
  }

  // ---- authors and names (16 §1 D-C2, §2) ---------------------------------------------------------

  private def mentions(r: Assembled): Vector[AuthorMention] = workOf(r).authors

  test(
    "DEFENSIVE: organization, given-only and name-ignored authors follow crossref-author-name-v1"
  ) {
    val org = accepted(
      "organization",
      cr(
        "10.5555/a1",
        fields = Seq(authors(crAuthor(None, None, extra = Seq("name" -> s("Adv Consortium")))))
      )
    )
    assertResult("Adv Consortium")(mentions(org).head.rawName)
    assertResult(1L)(org.tally("ORGANIZATION_NAME_AUTHOR"))
    val givenOnly =
      accepted("given only", cr("10.5555/a2", fields = Seq(authors(crAuthor(Some("Ann"), None)))))
    assertResult("Ann")(mentions(givenOnly).head.rawName)
    assertResult(1L)(givenOnly.tally("GIVEN_ONLY_NAME"))
    val ignored = accepted(
      "name with parts",
      cr(
        "10.5555/a3",
        fields = Seq(authors(crAuthor(Some("Ann"), Some("Lee"), extra = Seq("name" -> s("Group")))))
      )
    )
    assertResult("Ann Lee")(mentions(ignored).head.rawName)
    assertResult("ann lee")(mentions(ignored).head.normalizedName)
    assertResult(1L)(ignored.tally("NAME_WITH_GIVEN_OR_FAMILY"))
    assertResult(1L)(ignored.tally("NAME_PARTS_NOT_STORED"))
    val spaced = accepted(
      "parts used exactly",
      cr("10.5555/a4", fields = Seq(authors(crAuthor(Some("Ann  Marie"), Some("Lee Park")))))
    )
    assertResult("Ann  Marie Lee Park")(mentions(spaced).head.rawName)
    assertResult("ann marie lee park")(mentions(spaced).head.normalizedName)
  }

  test("DEFENSIVE: an author with no name part present is BLANK_AUTHOR; it is never skipped") {
    rejected(
      "blank parts",
      cr("10.5555/a5", fields = Seq(authors(crAuthor(Some(" "), Some(""))))),
      "BLANK_AUTHOR",
      Some("author[0]")
    )
    rejected("{}", cr("10.5555/a6", fields = Seq(authors("{}"))), "BLANK_AUTHOR", Some("author[0]"))
    rejected(
      "middle author blank",
      cr(
        "10.5555/a7",
        fields = Seq(authors(crAuthor(), crAuthor(None, None), crAuthor(Some("Bo"), Some("Ek"))))
      ),
      "BLANK_AUTHOR",
      Some("author[1]")
    )
    rejected(
      "null parts",
      cr(
        "10.5555/a8",
        fields = Seq(authors(obj("given" -> "null", "family" -> "null", "name" -> "null")))
      ),
      "BLANK_AUTHOR"
    )
  }

  test("DEFENSIVE: name parts of the wrong type or with bad text are rejects at the part") {
    rejected(
      "given 5",
      cr("10.5555/a9", fields = Seq(authors(crAuthor(extra = Seq("given" -> "5"))))),
      "MALFORMED_FIELD",
      Some("author[0]")
    )
    rejected(
      "family lone surrogate",
      cr("10.5555/aa", fields = Seq(authors(crAuthor(extra = Seq("family" -> "\"\\ud800\""))))),
      "INVALID_TEXT",
      Some("author[0]")
    )
    rejected(
      "name NUL",
      cr("10.5555/ab", fields = Seq(authors(crAuthor(extra = Seq("name" -> "\"a\\u0000\""))))),
      "INVALID_TEXT",
      Some("author[0]")
    )
  }

  test("DEFENSIVE: null and blank name parts are tallies; the rest of the name stands") {
    val r = accepted(
      "given null, name null",
      cr(
        "10.5555/ac",
        fields = Seq(authors(crAuthor(extra = Seq("given" -> "null", "name" -> "null"))))
      )
    )
    assertResult("Synthetic")(mentions(r).head.rawName)
    assertResult(1L)(r.tally("FIELD_NULL_GIVEN"))
    assertResult(1L)(r.tally("FIELD_NULL_NAME"))
    assertResult(1L)(r.tally("FAMILY_ONLY_NAME"))
    val b = accepted(
      "family blank",
      cr("10.5555/ad", fields = Seq(authors(crAuthor(Some("Ann"), Some(" ")))))
    )
    assertResult("Ann")(mentions(b).head.rawName)
    assertResult(1L)(b.tally("FIELD_BLANK_FAMILY"))
  }

  test("DEFENSIVE: author null or [] gives authors [] and no invented mention") {
    val nul = accepted("null", cr("10.5555/ae", fields = Seq("author" -> "null")))
    assertResult(Vector.empty)(mentions(nul))
    assertResult(1L)(nul.tally("FIELD_NULL_AUTHOR"))
    assertResult(1L)(nul.tally("ZERO_AUTHOR_WORK"))
    assertResult(1L)(nul.counter(CrossrefCounters.AuthorlessWorks))
    val empty = accepted("[]", cr("10.5555/af", fields = Seq("author" -> arr())))
    assertResult(Vector.empty)(mentions(empty))
    assertResult(1L)(empty.tally("ZERO_AUTHOR_WORK"))
    assertResult(0L)(empty.tally("FIELD_MISSING_AUTHOR"))
    assertResult(0L)(empty.tally("FIELD_NULL_AUTHOR"))
    val absent = accepted("absent", cr("10.5555/ag"))
    assertResult(1L)(absent.tally("FIELD_MISSING_AUTHOR"))
    assertResult(1L)(absent.tally("ZERO_AUTHOR_WORK"))
    assertResult(0L)(absent.counter(CrossrefCounters.Mentions))
  }

  test("DEFENSIVE: author not an array, or a member that is not an object, is MALFORMED_FIELD") {
    rejected(
      "object",
      cr("10.5555/ah", fields = Seq("author" -> crAuthor())),
      "MALFORMED_FIELD",
      Some("author")
    )
    rejected(
      "[null]",
      cr("10.5555/ai", fields = Seq(authors("null"))),
      "MALFORMED_FIELD",
      Some("author")
    )
    rejected(
      "[\"x\"]",
      cr("10.5555/aj", fields = Seq(authors(s("x")))),
      "MALFORMED_FIELD",
      Some("author")
    )
    rejected(
      "[ok, 5]",
      cr("10.5555/ak", fields = Seq(authors(crAuthor(), "5"))),
      "MALFORMED_FIELD",
      Some("author[1]")
    )
  }

  test("DEFENSIVE: NFD and astral name text is kept byte-exact; normalizedName is folded NFC") {
    val nfd = "Mo\u0308ller"
    val r = accepted(
      "NFD",
      cr(
        "10.5555/al",
        fields = Seq(
          authors(crAuthor(Some("Bodo"), Some(nfd)), crAuthor(Some("\uD835\uDD38nn"), Some("Ek")))
        )
      )
    )
    assertResult(utf8("Bodo " + nfd).toVector)(utf8(mentions(r).head.rawName).toVector)
    assertResult("bodo m\u00f6ller")(mentions(r).head.normalizedName)
    assertResult("\uD835\uDD38nn Ek")(mentions(r)(1).rawName)
  }

  // ---- position, sequence (16 §1, §2) ------------------------------------------------------------

  test("DEFENSIVE: position is the array index; sequence never reorders, filters or decides") {
    val r = accepted(
      "additional first, first second",
      cr(
        "10.5555/s1",
        fields = Seq(
          authors(
            crAuthor(Some("Zed"), Some("Last"), Some("additional")),
            crAuthor(Some("Amy"), Some("First"), Some("first")),
            crAuthor(Some("Cy"), Some("Mid"), Some("first"))
          )
        )
      )
    )
    val ms = mentions(r)
    assertResult(Vector(0, 1, 2))(ms.map(_.position))
    assertResult(Vector("Zed Last", "Amy First", "Cy Mid"))(ms.map(_.rawName))
    val workId = workOf(r).workId
    ms.foreach(m =>
      assertResult(StableIds.mentionId(workId, m.position, m.rawName).toOption)(Some(m.mentionId))
    )
    assert(r.tally("FIRST_SEQUENCE_NOT_AT_POSITION_0") >= 1L)
    assert(r.tally("MULTIPLE_FIRST_SEQUENCE") >= 1L)
    assertResult(3L)(r.tally("SEQUENCE_NOT_STORED"))
  }

  test("DEFENSIVE: unknown, missing and blank sequence values are tallies; the mention is kept") {
    val unknown = accepted(
      "unknown",
      cr("10.5555/s2", fields = Seq(authors(crAuthor(sequence = Some("corresponding")))))
    )
    assertResult(1)(mentions(unknown).size)
    assertResult(1L)(unknown.tally("SEQUENCE_UNKNOWN_VALUE"))
    val missing =
      accepted("missing", cr("10.5555/s3", fields = Seq(authors(crAuthor(sequence = None)))))
    assertResult(1)(mentions(missing).size)
    assertResult(1L)(missing.tally("FIELD_MISSING_SEQUENCE"))
    val blank =
      accepted("blank", cr("10.5555/s4", fields = Seq(authors(crAuthor(sequence = Some(""))))))
    assertResult(1L)(blank.tally("FIELD_BLANK_SEQUENCE"))
  }

  // ---- ORCID and authenticated-orcid (16 §1 D-C4, §2) ----------------------------------------------

  private def orcidLine(doi: String, orcid: String, extra: Seq[(String, String)] = Nil): String =
    cr(doi, fields = Seq(authors(crAuthor(extra = Seq("ORCID" -> orcid) ++ extra))))

  test(
    "DEFENSIVE: an ORCID URL or bare valid iD is a MENTION assertion normalized to the bare iD"
  ) {
    Vector(OrcidUrl, Orcid).foreach { raw =>
      val r = accepted(raw, orcidLine("10.5555/o1", s(raw)))
      val m = mentions(r).head
      val o = r.bundle.assertions.filter(_.namespace == IdentifierNamespace.Orcid)
      assertResult(1)(o.size)
      assertResult(SourceSubjectKind.Mention)(o.head.subjectKind)
      assertResult(m.mentionId.value)(o.head.subjectId)
      assertResult("author[0].ORCID")(o.head.sourcePath)
      assertResult(raw)(o.head.rawValue)
      assertResult(Some(Orcid))(o.head.normalizedValue)
      assertResult(Vector.empty)(m.sourceAuthorIds)
      assertResult(1L)(r.counter(CrossrefCounters.AssertionsOrcid))
      assertResult(0L)(r.tally("ORCID_NOT_NORMALIZED"))
    }
  }

  test("DEFENSIVE: any other ORCID form keeps the raw value with a null normalizedValue, counted") {
    Vector("http://orcid.org/" + Orcid, "0000-0002-1825-0098", "orcid:" + Orcid, "XYZ").foreach {
      raw =>
        val r = accepted(raw, orcidLine("10.5555/o2", s(raw)))
        val o = r.bundle.assertions.filter(_.namespace == IdentifierNamespace.Orcid)
        assertResult(1, raw)(o.size)
        assertResult(raw)(o.head.rawValue)
        assertResult(None, raw)(o.head.normalizedValue)
        assertResult(1L, raw)(r.tally("ORCID_NOT_NORMALIZED"))
    }
  }

  test("DEFENSIVE: ORCID with a control character is INVALID_TEXT; wrong type MALFORMED_FIELD") {
    // Finding 3 (phase-4g/33): the path is exactly author[0].ORCID.
    val ctl = rejected(
      "U+0001",
      orcidLine("10.5555/o3", "\"" + Orcid + "\\u0001\""),
      "INVALID_TEXT",
      Some("author[0].ORCID")
    )
    assertResult(Some("author[0].ORCID"))(ctl.fieldPath)
    val lone =
      rejected(
        "lone",
        orcidLine("10.5555/o4", "\"\\ud800\""),
        "INVALID_TEXT",
        Some("author[0].ORCID")
      )
    assertResult(Some("author[0].ORCID"))(lone.fieldPath)
    val number =
      rejected("number", orcidLine("10.5555/o5", "5"), "MALFORMED_FIELD", Some("author[0].ORCID"))
    assertResult(Some("author[0].ORCID"))(number.fieldPath)
    val n = accepted("null", orcidLine("10.5555/o6", "null"))
    assertResult(1L)(n.tally("FIELD_NULL_ORCID"))
    assertResult(0)(n.bundle.assertions.count(_.namespace == IdentifierNamespace.Orcid))
    val b = accepted("blank", orcidLine("10.5555/o7", s(" ")))
    assertResult(1L)(b.tally("FIELD_BLANK_ORCID"))
    assertResult(0)(b.bundle.assertions.count(_.namespace == IdentifierNamespace.Orcid))
  }

  test("DEFENSIVE: authenticated-orcid true/false/absent/null/unreadable changes no record byte") {
    val variants = Vector(
      "true" -> Seq("authenticated-orcid" -> "true"),
      "false" -> Seq("authenticated-orcid" -> "false"),
      "absent" -> Seq.empty,
      "null" -> Seq("authenticated-orcid" -> "null"),
      "string" -> Seq("authenticated-orcid" -> s("yes"))
    )
    val got = variants.map { case (label, extra) =>
      val r = accepted(label, orcidLine("10.5555/o8", s(OrcidUrl), extra))
      label -> r
    }.toMap
    val base = got("absent").accepted
    got.foreach { case (label, r) =>
      assertResult(base.bundle, label)(r.accepted.bundle)
      assertResult(base.venue, label)(r.accepted.venue)
      assertResult(base.workKey, label)(r.accepted.workKey)
      assert(!r.accepted.bundle.contains("authenticated"), label)
    }
    assertResult(1L)(got("true").tally("AUTHENTICATED_ORCID_TRUE"))
    assertResult(1L)(got("false").tally("AUTHENTICATED_ORCID_FALSE"))
    assertResult(1L)(got("absent").tally("FIELD_MISSING_AUTHENTICATED_ORCID"))
    assertResult(1L)(got("null").tally("FIELD_NULL_AUTHENTICATED_ORCID"))
    assertResult(1L)(got("string").tally("AUTHENTICATED_ORCID_UNREADABLE"))
    val without = accepted(
      "true without ORCID",
      cr(
        "10.5555/o9",
        fields = Seq(authors(crAuthor(extra = Seq("authenticated-orcid" -> "true"))))
      )
    )
    assertResult(1L)(without.tally("AUTHENTICATED_ORCID_WITHOUT_ORCID"))
    assertResult(Vector(IdentifierNamespace.Doi))(without.bundle.assertions.map(_.namespace))
  }

  // ---- affiliation, ROR, role (16 §2 F-6, F-7, 17 §10) ---------------------------------------------

  private def affLine(doi: String, affiliation: String): String =
    cr(doi, fields = Seq(authors(crAuthor(extra = Seq("affiliation" -> affiliation)))))

  test(
    "DEFENSIVE: affiliation names go to affiliationsRaw in order; no institution or association"
  ) {
    val r = accepted(
      "two",
      affLine("10.5555/f1", arr(obj("name" -> s("Lab A")), obj("name" -> s("Lab  B"))))
    )
    assertResult(Vector("Lab A", "Lab  B"))(mentions(r).head.affiliationsRaw)
    assertResult(Vector.empty)(r.bundle.associations)
    val shapes = accepted(
      "null member, blank, missing and null names",
      affLine(
        "10.5555/f2",
        arr("null", obj("name" -> s(" ")), "{}", obj("name" -> "null"), obj("name" -> s("Kept")))
      )
    )
    assertResult(Vector("Kept"))(mentions(shapes).head.affiliationsRaw)
    assertResult(1L)(shapes.tally("NULL_MEMBER_AFFILIATION"))
    assertResult(1L)(shapes.tally("FIELD_BLANK_AFFILIATION_NAME"))
    assertResult(1L)(shapes.tally("FIELD_MISSING_AFFILIATION_NAME"))
    assertResult(1L)(shapes.tally("FIELD_NULL_AFFILIATION_NAME"))
    val nul = accepted("affiliation null", affLine("10.5555/f3", "null"))
    assertResult(1L)(nul.tally("FIELD_NULL_AFFILIATION"))
    val absent = accepted(
      "affiliation absent",
      cr("10.5555/f4", fields = Seq(authors(crAuthor(drop = Set("affiliation")))))
    )
    assertResult(1L)(absent.tally("FIELD_MISSING_AFFILIATION"))
    rejected(
      "affiliation string",
      affLine("10.5555/f5", s("Lab")),
      "MALFORMED_FIELD",
      Some("author[0]")
    )
  }

  test("DEFENSIVE: a ROR id entry is a MENTION ror assertion with a null normalizedValue") {
    val r = accepted(
      "ROR",
      affLine(
        "10.5555/f6",
        arr(obj("name" -> s("Lab"), "id" -> arr(obj("id" -> s(Ror), "id-type" -> s("ROR")))))
      )
    )
    val ror = r.bundle.assertions.filter(_.namespace == IdentifierNamespace.Ror)
    assertResult(1)(ror.size)
    assertResult(SourceSubjectKind.Mention)(ror.head.subjectKind)
    assertResult(mentions(r).head.mentionId.value)(ror.head.subjectId)
    assertResult("author[0].affiliation[0].id[0].id")(ror.head.sourcePath)
    assertResult(Ror)(ror.head.rawValue)
    assertResult(None)(ror.head.normalizedValue)
    assertResult(Vector("Lab"))(mentions(r).head.affiliationsRaw)
    assertResult(1L)(r.counter(CrossrefCounters.AssertionsRor))
  }

  test("DEFENSIVE: other id types give no assertion; ROR with a non-string id is MALFORMED_FIELD") {
    val others = Vector(
      obj("id" -> s("0000000121012938"), "id-type" -> s("ISNI")),
      obj("id" -> s(Ror), "id-type" -> s("ror")),
      obj("id" -> s(Ror)),
      obj("id" -> s(Ror), "id-type" -> "5")
    )
    others.foreach { entry =>
      val r =
        accepted(entry, affLine("10.5555/f7", arr(obj("name" -> s("Lab"), "id" -> arr(entry)))))
      assertResult(0, entry)(r.bundle.assertions.count(_.namespace == IdentifierNamespace.Ror))
      assertResult(1L, entry)(r.tally("AFFILIATION_ID_OTHER_TYPE"))
    }
    rejected(
      "ROR id 5",
      affLine(
        "10.5555/f8",
        arr(obj("name" -> s("Lab"), "id" -> arr(obj("id" -> "5", "id-type" -> s("ROR")))))
      ),
      "MALFORMED_FIELD",
      Some("author[0]")
    )
  }

  test("DEFENSIVE: role is never stored; a non-author role is counted and the mention kept") {
    val r = accepted(
      "editor",
      cr(
        "10.5555/g1",
        fields = Seq(
          authors(
            crAuthor(extra =
              Seq("role" -> arr(obj("vocabulary" -> s("crossref"), "role" -> s("editor"))))
            )
          )
        )
      )
    )
    assertResult(1)(mentions(r).size)
    assertResult(1L)(r.tally("ROLE_NOT_AUTHOR"))
    assertResult(1L)(r.tally("ROLE_NOT_STORED"))
    assert(!r.accepted.bundle.contains("editor"))
    val absent =
      accepted("absent", cr("10.5555/g2", fields = Seq(authors(crAuthor(drop = Set("role"))))))
    assertResult(1L)(absent.tally("FIELD_MISSING_ROLE"))
  }

  // ---- not-requested and unexpected keys (16 §2, F-8, 17 §7) ---------------------------------------

  private val Sentinel = "SENTINEL-4GC4-not-requested-7f3a"

  test("DEFENSIVE: each not-requested key is counted, never decoded or stored") {
    val keys = Vector(
      "subject" -> arr(s(Sentinel)),
      "reference" -> arr(obj("key" -> s(Sentinel), "unstructured" -> s(Sentinel))),
      "funder" -> arr(obj("name" -> s(Sentinel), "DOI" -> s("10.5555/" + Sentinel))),
      "license" -> arr(obj("URL" -> s(Sentinel))),
      "abstract" -> s("<jats:p>" + Sentinel + "</jats:p>"),
      "link" -> arr(obj("URL" -> s(Sentinel)))
    )
    keys.foreach { case (k, v) =>
      val r = accepted(k, cr("10.5555/n1", fields = Seq(k -> v)))
      assertResult(1L, k)(r.tally(k.toUpperCase(java.util.Locale.ROOT) + "_NOT_PROCESSED"))
      assert(!r.accepted.bundle.contains(Sentinel), k)
      assertResult(1, k)(r.bundle.assertions.size)
    }
    val all = accepted("all six", cr("10.5555/n2", fields = keys))
    assert(!all.accepted.bundle.contains(Sentinel))
    val escaped = accepted(
      "escaped key",
      "{\"DOI\":\"10.5555/n3\",\"title\":[\"T\"],\"\\u0061bstract\":" + s(Sentinel) + "}"
    )
    assertResult(1L)(escaped.tally("ABSTRACT_NOT_PROCESSED"))
    assert(!escaped.accepted.bundle.contains(Sentinel))
  }

  test("DEFENSIVE: a rejected line holding the sentinel has an empty excerpt and no sentinel") {
    val lines = Vector(
      cr("10.5555/n4", fields = Seq("title" -> arr(), "abstract" -> s(Sentinel))),
      cr("10.5555/n5", fields = Seq("abstract" -> s(Sentinel), "issued" -> dateParts("[[99]]"))),
      "{\"DOI\":\"10.5555/n6\",\"abstract\":" + s(Sentinel) + ",\"title\":[",
      "{\"\\u0061bstract\":" + s(Sentinel) + ",\"title\":[\"T\"]}"
    )
    lines.foreach { l =>
      val r = assemble(l)
      assert(!r.isAccepted, l)
      val text = SourceRejectRecord.write(r.reject)
      assert(!text.contains(Sentinel), text)
      assertResult("")(r.reject.excerpt)
    }
  }

  test("DEFENSIVE: unexpected keys are counted and never stored") {
    val r = accepted(
      "unmapped",
      cr(
        "10.5555/u1",
        fields = Seq(
          "x-adv-top" -> s(Sentinel),
          authors(crAuthor(extra = Seq("x-adv-nested" -> s(Sentinel))))
        )
      )
    )
    assertResult(1L)(r.tally("UNMAPPED_TOP_LEVEL_FIELD"))
    assertResult(1L)(r.tally("UNMAPPED_NESTED_FIELD"))
    assert(!r.accepted.bundle.contains(Sentinel))
    assert(!r.accepted.bundle.contains("x-adv"))
  }

  // ---- Unicode (16 §7) ------------------------------------------------------------------------------

  test("DEFENSIVE: NFD and astral title text is kept raw; normalizedTitle is NFC folded") {
    val r = accepted(
      "NFD",
      cr("10.5555/v1", fields = Seq("title" -> arr(s("Cafe\u0301 \uD835\uDD38 Study"))))
    )
    assertResult(utf8("Cafe\u0301 \uD835\uDD38 Study").toVector)(utf8(workOf(r).title).toVector)
    assertResult("caf\u00e9 \uD835\uDD38 study")(workOf(r).normalizedTitle)
  }

  test("DEFENSIVE: duplicate keys, top level or nested, are MALFORMED_JSON") {
    rejected("top", cr("10.5555/v2", raw = Seq("DOI" -> s("10.5555/v2b"))), "MALFORMED_JSON")
    rejected("title twice", cr("10.5555/v3", raw = Seq("title" -> arr(s("X")))), "MALFORMED_JSON")
    val nested = obj("given" -> s("A"), "family" -> s("B"), "given" -> s("C"))
    rejected("nested", cr("10.5555/v4", fields = Seq(authors(nested))), "MALFORMED_JSON")
  }

  // ---- precedence (16 §4) -----------------------------------------------------------------------------

  test("DEFENSIVE: pre-count bounds come before the field visit, on each listed array") {
    val two = design.copy(maxArrayMembers = 2)
    val three = arr(s("a"), s("b"), s("c"))
    val arrays = Vector(
      "title" -> Seq("title" -> three),
      "container-title" -> Seq("container-title" -> three),
      "ISSN" -> Seq("ISSN" -> three),
      "ISBN" -> Seq("ISBN" -> three),
      "issued.date-parts" -> Seq("issued" -> dateParts("[[2001],[2002],[2003]]")),
      "affiliation" -> Seq(
        authors(
          crAuthor(extra =
            Seq(
              "affiliation" -> arr(
                obj("name" -> s("a")),
                obj("name" -> s("b")),
                obj("name" -> s("c"))
              )
            )
          )
        )
      ),
      "role" -> Seq(authors(crAuthor(extra = Seq("role" -> arr("{}", "{}", "{}"))))),
      "affiliation id" -> Seq(
        authors(
          crAuthor(extra =
            Seq("affiliation" -> arr(obj("name" -> s("a"), "id" -> arr("{}", "{}", "{}"))))
          )
        )
      )
    )
    arrays.foreach { case (label, fields) =>
      rejected(label, cr("10.5555/p1", fields = fields), "TOO_MANY_ARRAY_MEMBERS", limits = two)
      rejected(
        label + " beats a missing DOI",
        cr("10.5555/p1", fields = fields, drop = Set("DOI")),
        "TOO_MANY_ARRAY_MEMBERS",
        limits = two
      )
    }
    accepted(
      "three authors are bounded by maxAuthorsPerWork only",
      cr("10.5555/p2", fields = Seq(authors(crAuthor(), crAuthor(), crAuthor()))),
      two
    )
  }

  test("DEFENSIVE: TOO_MANY_AUTHORS and TOO_MANY_ASSERTIONS (DOI + ORCIDs + ROR ids)") {
    val a2 = design.copy(maxAuthorsPerWork = 2)
    rejected(
      "3 authors",
      cr("10.5555/p3", fields = Seq(authors(crAuthor(), crAuthor(), crAuthor()))),
      "TOO_MANY_AUTHORS",
      limits = a2
    )
    accepted("2 authors", cr("10.5555/p4", fields = Seq(authors(crAuthor(), crAuthor()))), a2)
    val s2 = design.copy(maxAssertionsPerWork = 2)
    val withOrcid = crAuthor(extra = Seq("ORCID" -> s(OrcidUrl)))
    accepted("DOI + 1 ORCID", cr("10.5555/p5", fields = Seq(authors(withOrcid))), s2)
    rejected(
      "DOI + 2 ORCIDs",
      cr("10.5555/p6", fields = Seq(authors(withOrcid, withOrcid))),
      "TOO_MANY_ASSERTIONS",
      limits = s2
    )
    val withRor = crAuthor(extra =
      Seq(
        "affiliation" -> arr(
          obj("name" -> s("L"), "id" -> arr(obj("id" -> s(Ror), "id-type" -> s("ROR"))))
        )
      )
    )
    rejected(
      "DOI + ORCID + ROR",
      cr("10.5555/p7", fields = Seq(authors(withOrcid, withRor))),
      "TOO_MANY_ASSERTIONS",
      limits = s2
    )
  }

  test("DEFENSIVE: BUNDLE_TOO_LARGE is the last check") {
    rejected(
      "bundle",
      cr("10.5555/p8"),
      "BUNDLE_TOO_LARGE",
      limits = design.copy(maxBundleBytes = 64)
    )
  }

  test("DEFENSIVE: the field visit order decides which of two bad fields is reported") {
    val cases = Vector(
      ("DOI before title", Seq("DOI" -> "null", "title" -> "null"), "MALFORMED_FIELD", "DOI"),
      (
        "title before container-title",
        Seq("title" -> "null", "container-title" -> "5"),
        "MALFORMED_FIELD",
        "title"
      ),
      (
        "container-title before type",
        Seq("container-title" -> "5", "type" -> "5"),
        "MALFORMED_FIELD",
        "container-title"
      ),
      (
        "type before issued",
        Seq("type" -> "5", "issued" -> dateParts("[[99]]")),
        "MALFORMED_FIELD",
        "type"
      ),
      (
        "issued before ISSN",
        Seq("issued" -> dateParts("[[99]]"), "ISSN" -> arr("5")),
        "INVALID_YEAR",
        "issued"
      ),
      ("ISSN before ISBN", Seq("ISSN" -> arr("5"), "ISBN" -> arr("{}")), "MALFORMED_FIELD", "ISSN"),
      ("ISBN before author", Seq("ISBN" -> arr("5"), authors("null")), "MALFORMED_FIELD", "ISBN"),
      (
        "author[0] given before its ORCID",
        Seq(authors(crAuthor(extra = Seq("given" -> "5", "ORCID" -> "5")))),
        "MALFORMED_FIELD",
        "author[0].given"
      ),
      (
        "author[0] ORCID before author[1] given",
        Seq(authors(crAuthor(extra = Seq("ORCID" -> "5")), crAuthor(extra = Seq("given" -> "5")))),
        "MALFORMED_FIELD",
        "author[0].ORCID"
      )
    )
    cases.foreach { case (label, fields, reason, path) =>
      // The fields are placed in reverse order in the line: the visit order, not the key order, decides.
      rejected(label, cr("10.5555/q1", fields = fields.reverse), reason, Some(path))
    }
  }

  test(
    "DEFENSIVE: provenance on every record names the DOI, the run, crossref-slice-v1 and the label"
  ) {
    val r = accepted(
      "full",
      cr(
        "10.5555/Prov.1",
        fields = Seq(
          "container-title" -> arr(s("Venue")),
          authors(
            crAuthor(extra = Seq("ORCID" -> s(OrcidUrl))),
            crAuthor(Some("Bo"), Some("Ek"), Some("additional"))
          )
        )
      )
    )
    val want =
      Vector(SourceRef.create(SourceType.Crossref, CrSnapshot, "10.5555/prov.1").toOption.get)
    val b = r.bundle
    (Vector(b.work.provenance) ++ b.work.authors.map(_.provenance) ++ b.assertions.map(
      _.provenance
    ))
      .foreach { p =>
        assertResult(Job)(p.producer)
        assertResult(want)(p.sources)
        assertResult(FixedRunId)(p.runId)
        assertResult(Some(Policy))(p.policyVersion)
        assertResult(None)(p.sourcesPointer)
      }
    assert(!r.accepted.bundle.contains(BatchId))
    assertResult(
      Vector(IdentifierNamespace.Doi, IdentifierNamespace.Orcid),
      "the DOI and author[0]'s ORCID"
    )(b.assertions.map(_.namespace).sortBy(_.wire))
    assertResult(Vector.empty)(b.associations)
  }

  // 17 §10 names the only INVALID_TEXT causes for an ORCID: control characters or a lone surrogate.
  // 16 §1 D-C4 keeps "any other form" raw with a null normalizedValue, and 16 §2 F-7 makes a string
  // ROR `id` an assertion. A value the source-identifier-assertion-v1 contract cannot hold (more
  // than 512 UTF-16 units) is therefore a contract failure, 16 §4 step 4: SCHEMA_FAILURE, which
  // also counts the SCHEMA_FAILURE counter. It is not invalid text.
  test("DEFENSIVE: an ORCID or ROR id of 513 characters is SCHEMA_FAILURE, not INVALID_TEXT") {
    val long = "https://orcid.org/" + ("x" * (513 - 18))
    assertResult(513)(long.length)
    val o = assemble(orcidLine("10.5555/o10", s(long)))
    rejected("ORCID 513", orcidLine("10.5555/o10", s(long)), "SCHEMA_FAILURE")
    assertResult(1L)(o.counter(CrossrefCounters.SchemaFailure))
    val ror = "https://ror.org/" + ("y" * (513 - 16))
    assertResult(513)(ror.length)
    rejected(
      "ROR 513",
      affLine(
        "10.5555/f9",
        arr(obj("name" -> s("Lab"), "id" -> arr(obj("id" -> s(ror), "id-type" -> s("ROR")))))
      ),
      "SCHEMA_FAILURE"
    )
    val atBound = "https://orcid.org/" + ("x" * (512 - 18))
    val r = accepted("ORCID 512", orcidLine("10.5555/o11", s(atBound)))
    assertResult(Some(atBound))(
      r.bundle.assertions.find(_.namespace == IdentifierNamespace.Orcid).map(_.rawValue)
    )
    assertResult(1L)(r.tally("ORCID_NOT_NORMALIZED"))
  }

  // ---- R-C4-2 (phase-4g/29): invalid text in any visited string, read-only fields included -------

  // 16 §2: "On any text field, U+0000 or an unpaired surrogate is reject INVALID_TEXT"; ruling
  // R-C4-2 applies it to every string the visit reads. The read-only class changes only the
  // wrong-type outcome. Each case is tried with an escaped U+0000 and an escaped lone surrogate.
  private val BadTexts = Vector("\"a\\u0000b\"", "\"\\ud800\"", "\"x\\udc00y\"")

  private def invalidText(label: String, build: String => String, pathPrefix: String): Unit =
    BadTexts.foreach { bad =>
      rejected(s"$label $bad", build(bad), "INVALID_TEXT", Some(pathPrefix))
    }

  test("DEFENSIVE: R-C4-2: member, prefix, publisher and type with invalid text are INVALID_TEXT") {
    Vector("member", "prefix", "publisher", "type").foreach { k =>
      invalidText(k, bad => cr("10.5555/x1", fields = Seq(k -> bad)), k)
    }
  }

  test("DEFENSIVE: R-C4-2: a date-time string of created, deposited, indexed, published-*") {
    Vector("created", "deposited", "indexed", "published-print", "published-online").foreach { k =>
      invalidText(
        k + ".date-time",
        bad =>
          cr("10.5555/x2", fields = Seq(k -> obj("date-parts" -> "[[2001]]", "date-time" -> bad))),
        k
      )
    }
  }

  test("DEFENSIVE: R-C4-2: a string date-parts[0][0] of a read-only date is INVALID_TEXT") {
    Vector("created", "deposited", "indexed", "published-print", "published-online").foreach { k =>
      invalidText(
        k + ".date-parts[0][0]",
        bad => cr("10.5555/x3", fields = Seq(k -> obj("date-parts" -> ("[[" + bad + "]]")))),
        k
      )
    }
  }

  test("DEFENSIVE: R-C4-2: is-referenced-by-count as a string with invalid text is INVALID_TEXT") {
    invalidText(
      "is-referenced-by-count",
      bad => cr("10.5555/x4", fields = Seq("is-referenced-by-count" -> bad)),
      "is-referenced-by-count"
    )
  }

  test("DEFENSIVE: R-C4-2: an ISSN or ISBN member with invalid text is INVALID_TEXT") {
    Vector("ISSN", "ISBN").foreach { k =>
      invalidText(k, bad => cr("10.5555/x5", fields = Seq(k -> arr(s("1111-2222"), bad))), k)
    }
  }

  test("DEFENSIVE: R-C4-2: sequence with invalid text is INVALID_TEXT") {
    invalidText(
      "sequence",
      bad => cr("10.5555/x6", fields = Seq(authors(crAuthor(extra = Seq("sequence" -> bad))))),
      "author[0]"
    )
  }

  // Ruling R-C6-1 (phase-4g/33): 16 §2 says authenticated-orcid is "Tallies only ... Never rejects,
  // never mapped", which governs the general text rule. The earlier expectation here (INVALID_TEXT)
  // came from an orchestrator relay error disclosed in 33; this is a correction by ruling, not a
  // weakening. A string with U+0000 or an unpaired surrogate is accepted, counts
  // AUTHENTICATED_ORCID_UNREADABLE, and changes no record byte.
  test(
    "DEFENSIVE: R-C6-1 (corrected by ruling): authenticated-orcid with invalid text never rejects"
  ) {
    val base = accepted(
      "authenticated-orcid absent",
      cr("10.5555/x7", fields = Seq(authors(crAuthor(extra = Seq("ORCID" -> s(OrcidUrl))))))
    )
    BadTexts.foreach { bad =>
      val r = accepted(
        "authenticated-orcid " + bad,
        cr(
          "10.5555/x7",
          fields = Seq(
            authors(crAuthor(extra = Seq("ORCID" -> s(OrcidUrl), "authenticated-orcid" -> bad)))
          )
        )
      )
      assertResult(1L, bad)(r.tally("AUTHENTICATED_ORCID_UNREADABLE"))
      assertResult(0L, bad)(r.tally("REJECT_EXCERPT_SUPPRESSED"))
      assertResult(base.accepted.bundle, bad)(r.accepted.bundle)
      assert(!r.accepted.bundle.contains("authenticated"), bad)
    }
  }

  // Ruling R-C6-2 (phase-4g/33, 17 §10): an ORCID with any control character is INVALID_TEXT,
  // checked before blank, so a whitespace control is never FIELD_BLANK_ORCID.
  test(
    "DEFENSIVE: R-C6-2: an ORCID of a tab or U+001F is INVALID_TEXT at author[0].ORCID, not blank"
  ) {
    Vector("\"\\t\"", "\"\\u001f\"", "\" \\t \"", "\"\\u001f\\u001f\"").foreach { raw =>
      val line = orcidLine("10.5555/xg", raw)
      val rej = rejected("ORCID " + raw, line, "INVALID_TEXT", Some("author[0].ORCID"))
      assertResult(Some("author[0].ORCID"), raw)(rej.fieldPath)
      assertResult(0L, raw)(assemble(line).tally("FIELD_BLANK_ORCID"))
    }
  }

  test("DEFENSIVE: R-C4-2: role entry strings and string role members with invalid text") {
    invalidText(
      "role.vocabulary",
      bad =>
        cr(
          "10.5555/x8",
          fields = Seq(
            authors(
              crAuthor(extra = Seq("role" -> arr(obj("vocabulary" -> bad, "role" -> s("author")))))
            )
          )
        ),
      "author[0]"
    )
    invalidText(
      "role.role",
      bad =>
        cr(
          "10.5555/x9",
          fields = Seq(
            authors(
              crAuthor(extra =
                Seq("role" -> arr(obj("vocabulary" -> s("crossref"), "role" -> bad)))
              )
            )
          )
        ),
      "author[0]"
    )
    invalidText(
      "role string member",
      bad => cr("10.5555/xa", fields = Seq(authors(crAuthor(extra = Seq("role" -> arr(bad)))))),
      "author[0]"
    )
  }

  test("DEFENSIVE: R-C4-2: an affiliation id-type or a non-ROR id with invalid text") {
    invalidText(
      "id-type",
      bad =>
        affLine(
          "10.5555/xb",
          arr(obj("name" -> s("Lab"), "id" -> arr(obj("id" -> s(Ror), "id-type" -> bad))))
        ),
      "author[0]"
    )
    invalidText(
      "non-ROR id",
      bad =>
        affLine(
          "10.5555/xc",
          arr(obj("name" -> s("Lab"), "id" -> arr(obj("id" -> bad, "id-type" -> s("ISNI")))))
        ),
      "author[0]"
    )
  }

  test("DEFENSIVE: R-C4-2: other control characters in read-only text are not INVALID_TEXT") {
    val r = accepted(
      "publisher U+0001",
      cr("10.5555/xd", fields = Seq("publisher" -> "\"P\\u0001ress\"", "member" -> "\"2\\u007f\""))
    )
    assertResult(2L)(r.tally("NOT_STORED_FIELD"))
    assertResult(0L)(r.tally("NOT_STORED_FIELD_UNREADABLE"))
  }

  // The orchestrator's clarification of R-C4-1/R-C4-2 (phase-4g/29): an ORCID with any control
  // character is INVALID_TEXT (17 §10); a ROR id is INVALID_TEXT only for U+0000 or an unpaired
  // surrogate, and any other value the assertion contract refuses is SCHEMA_FAILURE.
  test(
    "DEFENSIVE: ORCID: any control character is INVALID_TEXT; ROR id: only U+0000 and surrogates"
  ) {
    Vector("\\u0001", "\\u001f", "\\u007f", "\\u0085", "\\u0000").foreach { c =>
      val r = rejected(
        "ORCID " + c,
        orcidLine("10.5555/xe", "\"" + Orcid + c + "\""),
        "INVALID_TEXT",
        Some("author[0].ORCID")
      )
      assertResult(Some("author[0].ORCID"), c)(r.fieldPath)
    }
    def rorLine(raw: String) =
      affLine(
        "10.5555/xf",
        arr(obj("name" -> s("Lab"), "id" -> arr(obj("id" -> raw, "id-type" -> s("ROR")))))
      )
    rejected("ROR U+0000", rorLine("\"" + Ror + "\\u0000\""), "INVALID_TEXT", Some("author[0]"))
    rejected("ROR surrogate", rorLine("\"\\ud800\""), "INVALID_TEXT", Some("author[0]"))
    Vector("\\u0001", "\\u007f").foreach { c =>
      val line = rorLine("\"" + Ror + c + "\"")
      rejected("ROR " + c, line, "SCHEMA_FAILURE")
      assertResult(1L)(assemble(line).counter(CrossrefCounters.SchemaFailure))
    }
  }
}
