package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import CrossrefTestSupport.*
import SourceRejectReason.*

// Repair order 4G-C3-R1 (phase-4g/29), on SYNTHETIC lines only (DEFENSIVE):
//   - R-C4-1: an ORCID or ROR id that source-identifier-assertion-v1 cannot hold, such as one of
//     513 units, is reject SCHEMA_FAILURE at its derive, not INVALID_TEXT. INVALID_TEXT stays for
//     U+0000 or an unpaired surrogate (16 §2), and for an ORCID also any control character (17 §10).
//   - R-C4-2: U+0000 or an unpaired surrogate in ANY string value the visit reads, read-only fields
//     included, is reject INVALID_TEXT at that value's path (16 §2 "any text field"). A wrong type
//     on a read-only field stays a tally. Keys that are never decoded are never checked.
//   - R-C6-1, the one exception: `authenticated-orcid` never rejects. Any non-boolean value there,
//     a string holding U+0000 or an unpaired surrogate included, is accepted and tallied
//     AUTHENTICATED_ORCID_UNREADABLE.
class CrossrefTextRepairSpec extends AnyFunSuite {

  // A JSON escape written as `~u0000`, so that no Scala literal can turn it into a raw character.
  private def j(text: String): String = text.replace("~", "\\")

  private def check(text: String, reason: SourceRejectReason, path: Option[String]): Unit = {
    val r = rejected(j(text))
    assertResult(reason, text)(r.reason)
    assertResult(path, text)(r.fieldPath)
    assertResult("", text)(r.excerpt)
  }

  private def orcidLine(value: String): String =
    authored("10.5555/r1", s"""{"family":"A","ORCID":"$value"}""")

  private def rorLine(value: String): String =
    authored(
      "10.5555/r1",
      s"""{"family":"A","affiliation":[{"name":"U","id":[{"id":"$value","id-type":"ROR"}]}]}"""
    )

  // ---- R-C4-1 -------------------------------------------------------------------------------------

  test(
    "DEFENSIVE R-C4-1: a 513-unit ORCID or ROR id is SCHEMA_FAILURE, counted, not INVALID_TEXT"
  ) {
    Vector(orcidLine("9" * 513), rorLine("r" * 513)).foreach { text =>
      val (outcome, t) = assemble(text)
      val r = outcome.asInstanceOf[CrossrefRejected]
      val record = r.reject
      assertResult(SchemaFailure, text.take(60))(record.reason)
      assertResult(1L)(r.counters(CrossrefCounters.SchemaFailure))
      assertResult(1L)(r.counters(CrossrefCounters.reject(SchemaFailure)))
      assertResult(1L)(r.counters(CrossrefCounters.Rejected))
      assertResult(Some("10.5555/r1"))(record.key)
      assertResult(1L)(t(CrossrefFieldTally.RejectExcerptSuppressed))
    }
    accepted(orcidLine("9" * 512))
    accepted(rorLine("r" * 512))
  }

  test(
    "DEFENSIVE R-C4-1: INVALID_TEXT stays for U+0000 and surrogates; an ORCID also for controls"
  ) {
    check(orcidLine("x~u0000"), InvalidText, Some("author[0].ORCID"))
    check(orcidLine("x~ud800"), InvalidText, Some("author[0].ORCID"))
    check(orcidLine("x~u000a"), InvalidText, Some("author[0].ORCID"))
    val ror = "author[0].affiliation[0].id[0].id"
    check(rorLine("x~u0000"), InvalidText, Some(ror))
    check(rorLine("x~udfff"), InvalidText, Some(ror))
    // A ROR id with another control character is a value the contract refuses: SCHEMA_FAILURE.
    check(rorLine("x~u0001"), SchemaFailure, None)
  }

  // ---- R-C4-2 -------------------------------------------------------------------------------------

  private val bad = Vector("~u0000", "~ud800")

  test("DEFENSIVE R-C4-2: member, prefix, publisher and type") {
    bad.foreach { b =>
      Vector("member", "prefix", "publisher", "type").foreach { name =>
        check(line(rest = s""""$name":"x$b""""), InvalidText, Some(name))
      }
    }
  }

  test("DEFENSIVE R-C4-2: the date-time of created, deposited, indexed and published dates") {
    bad.foreach { b =>
      Vector("created", "deposited", "indexed", "published-print", "published-online").foreach {
        name =>
          check(
            line(rest = s""""$name":{"date-parts":[[2001]],"date-time":"2001$b"}"""),
            InvalidText,
            Some(name + ".date-time")
          )
      }
      check(
        line(rest = s""""published-print":{"date-parts":[["2001$b"]]}"""),
        InvalidText,
        Some("published-print.date-parts[0][0]")
      )
      // A read-only value of the wrong type that is a string is still read: its text is checked.
      check(line(rest = s""""created":"2001$b""""), InvalidText, Some("created"))
      check(
        line(rest = s""""is-referenced-by-count":"1$b""""),
        InvalidText,
        Some("is-referenced-by-count")
      )
    }
  }

  test("DEFENSIVE R-C4-2: ISSN and ISBN members, and a wrong-typed ISSN string") {
    bad.foreach { b =>
      check(line(rest = s""""ISSN":["1234-5679","x$b"]"""), InvalidText, Some("ISSN[1]"))
      check(line(rest = s""""ISBN":["x$b"]"""), InvalidText, Some("ISBN[0]"))
      check(line(rest = s""""ISSN":"x$b""""), InvalidText, Some("ISSN"))
    }
    // Wrong type still wins over invalid text inside the array.
    check(line(rest = """"ISBN":["x~u0000",1]"""), MalformedField, Some("ISBN[1]"))
  }

  test(
    "DEFENSIVE R-C4-2: sequence, role entries and affiliation id-type reject; " +
      "R-C6-1: authenticated-orcid is accepted and tallied"
  ) {
    def a(fields: String) = authored("10.5555/r2", s"""{"family":"A",$fields}""")
    bad.foreach { b =>
      check(a(s""""sequence":"first$b""""), InvalidText, Some("author[0].sequence"))
      check(
        a(s""""role":[{"vocabulary":"crossref$b","role":"author"}]"""),
        InvalidText,
        Some("author[0].role[0].vocabulary")
      )
      check(
        a(s""""role":[{"vocabulary":"crossref","role":"author"},{"role":"x$b"}]"""),
        InvalidText,
        Some("author[0].role[1].role")
      )
      check(a(s""""role":["author$b"]"""), InvalidText, Some("author[0].role[0]"))
      check(a(s""""role":"author$b""""), InvalidText, Some("author[0].role"))
      // R-C6-1: authenticated-orcid never rejects; the string is AUTHENTICATED_ORCID_UNREADABLE.
      val auth = j(a(s""""authenticated-orcid":"x$b""""))
      accepted(auth)
      assertResult(Some(1L))(tallies(auth).get(CrossrefFieldTally.AuthenticatedOrcidUnreadable))
      check(
        a(s""""affiliation":[{"name":"U","id":[{"id":"g","id-type":"GRID$b"}]}]"""),
        InvalidText,
        Some("author[0].affiliation[0].id[0].id-type")
      )
      check(
        a(s""""affiliation":[{"name":"U","id":[{"id":"g$b","id-type":"GRID"}]}]"""),
        InvalidText,
        Some("author[0].affiliation[0].id[0].id")
      )
    }
  }

  test("DEFENSIVE R-C6-2: any ORCID control character is INVALID_TEXT, tested before blank") {
    Vector("~u0009", "~u001f", " ~u0009 ", "~u000a", "~u000d", "~u007f").foreach { c =>
      check(orcidLine(c), InvalidText, Some("author[0].ORCID"))
    }
    // A space is not a control character: a blank ORCID stays the tally FIELD_BLANK_ORCID.
    val blankLine = orcidLine("  ")
    accepted(blankLine)
    assertResult(Some(1L))(tallies(blankLine).get("FIELD_BLANK_ORCID"))
  }

  test("DEFENSIVE R-C4-2: other control characters pass; never-decoded keys are never checked") {
    val ok = accepted(
      j(
        line(
          rest = """"publisher":"P~u0001","member":"1~u001f","abstract":"a~u0000",""" +
            """"subject":["~ud800"],"x-new":"~u0000""""
        )
      )
    )
    assert(ok.bundle.indexOf(0.toChar) < 0 && !ok.bundle.contains("\"abstract\""))
    accepted(j(authored("10.5555/r3", """{"family":"A","sequence":"first~u0001"}""")))
  }
}
