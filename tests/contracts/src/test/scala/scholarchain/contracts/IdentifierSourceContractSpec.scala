package scholarchain.contracts

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._

import ContractSupport._

// Independent contract regressions of work order 3F-TEST-2, domain side, through the public API only:
//   - F3: integer -0 through the strict wire codec (a count and a position field);
//   - OpenAlex author anchors (author-specific normalization, unresolved markers);
//   - ORCID MOD 11-2 against an independent Python reference (tests/contracts/tools/gen_id_vectors.py).
//
// Source attribution. The OpenAlex pages (help.openalex.org/data/authors/ and
// .../authors/disambiguation/) and the ORCID page (support.orcid.org ... Structure of the ORCID
// Identifier) were read externally by ChatGPT, as the human order says. This test engineer read none
// of them, made no network request, and holds no capture. Rules marked PROPOSAL below are the domain
// owner's proposals, not source-backed facts.
//
// 2.12 parity: contractTests is Scala 3 and cannot test core212; core's shared tests carry it.
class IdentifierSourceContractSpec extends AnyFunSuite {

  private lazy val doc: ujson.Value =
    ujson.read(resourceText("contracts/id-vectors.independent.json"))

  // ---- F3: integer -0 through the wire codec --------------------------------------------------------------------

  private lazy val authorshipText = resourceText(
    "contracts/records/authorship-accepted.independent.json"
  )
  private lazy val metricsText = resourceText(
    "contracts/records/researcher-metrics.independent.json"
  )

  private def authorshipWithPosition(literal: String): String =
    replaceOnce(authorshipText, "\"position\":3,", "\"position\":" + literal + ",")

  private def metricsWithUnresolved(literal: String): String =
    replaceOnce(
      metricsText,
      "\"unresolvedMentionCount\":0,",
      "\"unresolvedMentionCount\":" + literal + ","
    )

  test("F3: integer -0 in a position field decodes as 0 and is written canonically as 0") {
    val negative = right(AuthorshipRecord.read(authorshipWithPosition("-0")))
    assertResult(0)(negative.position)
    val plain = right(AuthorshipRecord.read(authorshipWithPosition("0")))
    assertResult(plain)(negative)
    val written = AuthorshipRecord.write(negative)
    assert(written.contains("\"position\":0,"), written)
    assert(!written.contains(":-0"), written)
    assertResult(AuthorshipRecord.write(plain))(written)
    // the canonical text round trips to the same value and the same bytes
    assertResult(negative)(right(AuthorshipRecord.read(written)))
    assertResult(written)(AuthorshipRecord.write(right(AuthorshipRecord.read(written))))
  }

  test("F3: integer -0 in a count field decodes as 0 and is written canonically as 0") {
    val negative = right(ResearcherMetrics.read(metricsWithUnresolved("-0")))
    assertResult(0L)(negative.unresolvedMentionCount)
    // the fixture already holds 0, so the -0 spelling gives the very same value and bytes
    val original = right(ResearcherMetrics.read(metricsText))
    assertResult(original)(negative)
    val written = ResearcherMetrics.write(negative)
    assert(written.contains("\"unresolvedMentionCount\":0,"), written)
    assert(!written.contains(":-0"), written)
    assertResult(ResearcherMetrics.write(original))(written)
  }

  test("F3: -0 in a count that was not zero changes the value to 0, not to a rejection") {
    val text = replaceOnce(metricsText, "\"publicationCount\":4,", "\"publicationCount\":-0,")
    val m = right(ResearcherMetrics.read(text))
    assertResult(0L)(m.publicationCount)
    assert(ResearcherMetrics.write(m).contains("\"publicationCount\":0,"))
  }

  test(
    "F3: only exactly -0 is accepted for an integer: +0, 00, -00, 0.0, -0.0, 0e0 stay rejected"
  ) {
    Seq("+0", "00", "-00", "0.0", "-0.0", "0e0", "-0e0", "0E0", "- 0", "--0", "-0x0", "\"-0\"")
      .foreach { lit =>
        left(AuthorshipRecord.read(authorshipWithPosition(lit)), "position " + lit)
        left(ResearcherMetrics.read(metricsWithUnresolved(lit)), "count " + lit)
      }
    // an ordinary negative integer is still rejected where a count or position must not be negative
    left(AuthorshipRecord.read(authorshipWithPosition("-1")))
    left(ResearcherMetrics.read(metricsWithUnresolved("-1")))
  }

  test("F3: a double -0.0 is still rejected, a plain 0 and 0.0 are accepted") {
    val withConfidence =
      (lit: String) => replaceOnce(authorshipText, "\"confidence\":0.875", "\"confidence\":" + lit)
    left(AuthorshipRecord.read(withConfidence("-0.0")))
    left(AuthorshipRecord.read(withConfidence("-0")))
    assertResult(Some(0.0))(right(AuthorshipRecord.read(withConfidence("0"))).confidence)
    assertResult(Some(0.0))(right(AuthorshipRecord.read(withConfidence("0.0"))).confidence)
    // a negative zero is not smuggled in by -0 in the position field
    assertResult(Some(0.875))(right(AuthorshipRecord.read(authorshipWithPosition("-0"))).confidence)
  }

  // ---- OpenAlex author anchors -----------------------------------------------------------------------------------

  private def anchor(source: SourceType, id: String) = AnchorKey.create(source, id)

  test("OpenAlex: AnchorKey(OPENALEX, A5016346717) is accepted through the public API") {
    val a = right(anchor(SourceType.OpenAlex, "A5016346717"))
    assertResult(SourceType.OpenAlex)(a.source)
    assertResult("A5016346717")(a.sourceAuthorId)
    // and survives the wire round trip byte for byte
    assertResult(a)(right(AnchorKey.read(AnchorKey.write(a))))
    assertResult(AnchorKey.write(a))(AnchorKey.write(right(AnchorKey.read(AnchorKey.write(a)))))
  }

  test("OpenAlex: no fixed length is imposed on the digits (short and long tokens are accepted)") {
    Seq("A1", "A12", "A123456789", "A5016346717", "A" + "7" * 40, "A" + "0" * 5).foreach { id =>
      assertResult(id)(right(anchor(SourceType.OpenAlex, id), id).sourceAuthorId)
    }
    // digits only after the letter: nothing else gets in
    Seq("A", "A1x", "A1 ", " A1", "A-1", "A1.5", "A٠", "AA1", "a5016346717", "5016346717", "A\n1")
      .foreach(id => left(anchor(SourceType.OpenAlex, id), id))
  }

  test(
    "OpenAlex (PROPOSAL, not source-backed): https://openalex.org/A... normalizes to the bare token"
  ) {
    val bare = right(anchor(SourceType.OpenAlex, "A5016346717"))
    val url = right(anchor(SourceType.OpenAlex, "https://openalex.org/A5016346717"))
    assertResult(bare)(url)
    assertResult("A5016346717")(url.sourceAuthorId)
    assertResult(AnchorKey.write(bare))(AnchorKey.write(url))
    assertResult(
      StableIds.researcherIdFromAnchor(bare)
    )(StableIds.researcherIdFromAnchor(url))
    // PROPOSAL: other spellings of the URL are not normalized
    Seq(
      "http://openalex.org/A5016346717",
      "https://openalex.org/A5016346717/",
      "https://openalex.org/A5016346717?x=1",
      "https://example.invalid/A5016346717",
      "https://openalex.org/",
      "https://openalex.org/a5016346717"
    ).foreach(u => left(anchor(SourceType.OpenAlex, u), u))
    // the URL spelling is not accepted on the wire: decoding does not rewrite it
    val wire = AnchorKey.write(bare).replace("A5016346717", "https://openalex.org/A5016346717")
    left(AnchorKey.read(wire))
  }

  test("OpenAlex: a W-prefixed work ID is not an author anchor") {
    val errors = left(anchor(SourceType.OpenAlex, "W2741809807"))
    assert(messages(errors).toLowerCase.contains("work"), messages(errors))
    left(anchor(SourceType.OpenAlex, "https://openalex.org/W2741809807"))
    // the work ID itself is still a valid work ID, handled separately
    assertResult("openalex:W2741809807")(
      right(StableIds.workId(SourceType.OpenAlex, "W2741809807")).value
    )
  }

  test("OpenAlex (PROPOSAL markers): null, NULL, deleted and empty are unresolved or non-person") {
    Seq("null", "NULL", "Null", "deleted", "DELETED", "Deleted", "", " ", "\t", "  null  ")
      .foreach { marker =>
        val errors = left(anchor(SourceType.OpenAlex, marker), "'" + marker + "'")
        val text = messages(errors).toLowerCase
        assert(text.contains("unresolved") || text.contains("non-person"), s"'$marker': $text")
        // behind the URL prefix too
        val viaUrl = anchor(SourceType.OpenAlex, "https://openalex.org/" + marker.trim)
        assert(viaUrl.isLeft, marker)
      }
    // null input is a Left, never an exception
    assert(anchor(SourceType.OpenAlex, null).isLeft)
  }

  test(
    "OpenAlex: the same string `null` stays an ordinary token for DBLP (the rule is per source)"
  ) {
    val dblp = right(anchor(SourceType.Dblp, "null"))
    assertResult("null")(dblp.sourceAuthorId)
    right(anchor(SourceType.Dblp, "deleted"))
    right(anchor(SourceType.Dblp, "NULL"))
    // and an anchor of another source with an empty ID is still rejected by the generic token rule
    left(anchor(SourceType.Dblp, ""))
  }

  test(
    "OpenAlex: openalex:... is still not a canonical researcher ID, and no wire scheme was added"
  ) {
    left(ResearcherId.parse("openalex:A5016346717"))
    left(ResearcherId.parse("openalex:W2741809807"))
    assert(!ResearcherId.isValid("openalex:A5016346717"))
    left(
      StableIds.researcherIdFromExternalIds(
        Vector(right(ExternalId.create("openalex", "A5016346717")))
      )
    )
  }

  test(
    "OpenAlex: a syntactically valid anchor gives only a scr1 researcher ID (identity not implied)"
  ) {
    val id = StableIds.researcherIdFromAnchor(right(anchor(SourceType.OpenAlex, "A5016346717")))
    assert(id.value.startsWith("scr1:"), id.value)
  }

  test(
    "OpenAlex: researcherIdFromAnchor equals the Python-computed scr1 vector (independent framing)"
  ) {
    val vectors = doc("openalexAnchors").arr.toSeq
    assertResult(3)(vectors.size)
    assert(vectors.exists(_("sourceAuthorId").str == "A5016346717"))
    vectors.foreach { v =>
      val source = rightE(SourceType.parse(v("source").str))
      val id = v("sourceAuthorId").str
      val a = right(anchor(source, id), id)
      val derived = StableIds.researcherIdFromAnchor(a)
      assertResult(v("id").str, id)(derived.value)
      // the Python record is internally consistent: id is scr1 over the first 128 bits of the digest
      assertResult("scr1:" + v("sha256").str.take(32))(v("id").str)
    }
    // the URL spelling reaches the very same Python vector
    val url = right(anchor(SourceType.OpenAlex, "https://openalex.org/A5016346717"))
    val expected = vectors.find(_("sourceAuthorId").str == "A5016346717").get("id").str
    assertResult(expected)(StableIds.researcherIdFromAnchor(url).value)
    // different spellings of the same digits are different tokens and different IDs
    val ids = vectors.map(_("id").str)
    assertResult(ids.size)(ids.distinct.size)
  }

  // ---- ORCID MOD 11-2 against an independent reference ----------------------------------------------------------

  // Labelled as the work order asks: published ORCID example iDs; validity confirmed by computation
  // (an independent Python reference, a different formulation from the one in core); the ORCID page
  // was not read in this session. Syntax and checksum validity is NOT registry existence and NOT
  // identity verification.
  private val published = Seq("0000-0002-1825-0097", "0000-0001-5109-3700", "0000-0002-1694-233X")

  private def acceptedEverywhere(iid: String): Boolean =
    Orcid.isValid(iid) &&
      ResearcherId.isValid("orcid:" + iid) &&
      StableIds.researcherIdFromOrcid(iid).isRight &&
      ExternalId.orcid(iid).isRight

  test(
    "ORCID (published ORCID example iDs; validity confirmed by computation; ORCID page not read in this session)"
  ) {
    val entries = doc("orcidPublished").arr.toSeq
    assertResult(published)(entries.map(_("value").str))
    assert(entries.last("value").str.endsWith("X"), "the third example has the check character X")
    entries.foreach { e =>
      val iid = e("value").str
      assert(e("valid").bool, s"the reference says $iid is valid")
      assert(acceptedEverywhere(iid), s"core rejects the published example $iid")
      assertResult(Right(iid))(
        StableIds.researcherIdFromOrcid(iid).map(_.value.stripPrefix("orcid:"))
      )
    }
    assertResult('7')(Orcid.checkCharacter("000000021825009"))
    assertResult('0')(Orcid.checkCharacter("000000015109370"))
    assertResult('X')(Orcid.checkCharacter("000000021694233"))
  }

  test(
    "ORCID: every single-symbol corruption and adjacent swap of the examples agrees with the reference"
  ) {
    val entries = doc("orcidPublished").arr.toSeq
    var checked = 0
    entries.foreach { e =>
      val variants = e("variants").arr.toSeq
      assert(variants.size > 100, variants.size)
      variants.foreach { v =>
        val value = v("value").str
        assertResult(v("valid").bool, value)(Orcid.isValid(value))
        assertResult(v("valid").bool, value)(acceptedEverywhere(value))
        checked += 1
      }
    }
    assert(checked > 400, checked)
    // MOD 11-2 catches every single-symbol substitution: nothing in the reference's variant list is valid
    assert(entries.forall(_("variants").arr.forall(!_("valid").bool)))
  }

  test("ORCID: hand-built corruptions of the three examples are rejected") {
    published.foreach { iid =>
      val wrongCheck = iid.init + (if (iid.last == '1') '2' else '1')
      assert(!Orcid.isValid(wrongCheck), wrongCheck)
      assert(!Orcid.isValid(iid.replace("-", "")), "no hyphens")
      assert(!Orcid.isValid(iid + " "), "trailing space")
      assert(!Orcid.isValid(" " + iid), "leading space")
      assert(!Orcid.isValid("https://orcid.org/" + iid), "URL form is not a bare iD")
      assert(!Orcid.isValid(iid.toLowerCase.replace('x', 'x') + "0"), "20 characters")
      assert(!Orcid.isValid(iid.dropRight(1)), "18 characters")
    }
    val x = published(2)
    assert(!Orcid.isValid(x.init + "x"), "lowercase x")
    assert(!Orcid.isValid(x.init + "0"), "X replaced by 0")
    assert(!Orcid.isValid(x.init + "10"), "X written as 10")
    // the URI helper accepts only the https form of a valid iD and returns the bare form
    assertResult(Right(x))(Orcid.fromUri("https://orcid.org/" + x).left.map(_ => "rejected"))
    assert(Orcid.fromUri("https://orcid.org/" + x.init + "0").isLeft)
    assert(Orcid.fromUri("http://orcid.org/" + x).isLeft)
  }

  test(
    "ORCID: checksum validity is syntax only. A computed, never-issued iD passes, and means nothing more"
  ) {
    // 0000-0000-0000-0001 has a valid checksum by arithmetic (the reference computes check 1 for fifteen zeros). Core says only that the TEXT is possible
    // and does not claim the iD is registered or belongs to anyone.
    assert(Orcid.isValid("0000-0000-0000-0001"))
    assert(StableIds.researcherIdFromOrcid("0000-0000-0000-0001").isRight)
    // the identity derived from it is still just an orcid: researcher ID of that text
    assertResult("orcid:0000-0000-0000-0001")(
      right(StableIds.researcherIdFromOrcid("0000-0000-0000-0001")).value
    )
  }
}
