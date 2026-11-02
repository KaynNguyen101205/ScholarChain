package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import Fixtures.{ok, resource}
import Samples._

/** Author-specific rules for OpenAlex anchors (`OpenAlexAuthorId`), separate from work IDs.
  *
  * Provenance of the rules: the bare token `A5016346717` comes from datasets/schemas/openalex.md.
  * The OpenAlex help pages (https://help.openalex.org/data/authors/ and
  * https://help.openalex.org/data/authors/disambiguation/) were read by the project's external
  * reader (ChatGPT), not by this agent or by a human in this session, and have no local capture.
  * The URL form, the case rule and the unresolved markers are PROPOSALS, not source statements. The
  * two special IDs A9999999999 and A5317838346 come from the disambiguation page as read by ChatGPT
  * only.
  */
class OpenAlexAnchorSpec extends AnyFunSuite {

  private def anchor(raw: String) = AnchorKey.create(SourceType.OpenAlex, raw)

  test("the bare token from datasets/schemas/openalex.md is accepted unchanged") {
    val a = ok(anchor("A5016346717"))
    assertResult(SourceType.OpenAlex)(a.source)
    assertResult("A5016346717")(a.sourceAuthorId)
  }

  test("there is no fixed numeric length: short and very long digit runs are both accepted") {
    Vector("A1", "A12", "A123456789", "A5016346717", "A" + "7" * 40, "A" + "9" * 200, "A007")
      .foreach(raw => assertResult(raw)(ok(anchor(raw)).sourceAuthorId))
    // Only the general token limit applies.
    assert(anchor("A" + "1" * 511).isRight)
    assert(anchor("A" + "1" * 512).isLeft)
  }

  test("PROPOSAL: the URL form https://openalex.org/A<digits> normalizes to the bare token") {
    val fromUrl = ok(anchor("https://openalex.org/A5016346717"))
    assertResult("A5016346717")(fromUrl.sourceAuthorId)
    assertResult(ok(anchor("A5016346717")))(fromUrl)
    assertResult(StableIds.researcherIdFromAnchor(ok(anchor("A5016346717"))))(
      StableIds.researcherIdFromAnchor(fromUrl)
    )
  }

  test("malformed author IDs are rejected: case, shape, other schemes and hosts, whitespace") {
    Vector(
      "a5016346717",
      "A",
      "A12x",
      "A-12",
      "A 12",
      " A12",
      "A12 ",
      "A12\n",
      "5016346717",
      "AA12",
      "A١٢",
      "A12 ",
      "http://openalex.org/A12",
      "https://openalex.org/A12/",
      "https://openalex.org/A12?x=1",
      "https://openalex.org/A12#f",
      "https://openalex.org/a12",
      "https://api.openalex.org/A12",
      "openalex.org/A12",
      "https://OPENALEX.org/A12",
      "https://openalex.org/https://openalex.org/A12",
      "openalex:A12",
      "Ada Lovelace"
    ).foreach(raw => assert(anchor(raw).isLeft, raw))
  }

  test("a work ID is not an author ID, and the message says so") {
    Vector("W2741809807", "https://openalex.org/W2741809807").foreach { raw =>
      assert(anchor(raw).errs.exists(_.message.contains("work ID")), raw)
    }
    // Work-ID handling is untouched: a work ID in the OpenAlex namespace is still a work ID.
    assertResult("openalex:W2741809807")(
      ok(StableIds.workId(SourceType.OpenAlex, "W2741809807")).value
    )
  }

  test("PROPOSAL: null, deleted and empty author anchors are unresolved, never an anchor") {
    val markers = Vector(
      "",
      " ",
      "\t",
      "null",
      "NULL",
      "Null",
      "nUlL",
      "deleted",
      "DELETED",
      "Deleted",
      " null ",
      "https://openalex.org/null",
      "https://openalex.org/NULL",
      "https://openalex.org/deleted",
      "https://openalex.org/"
    )
    markers.foreach { raw =>
      val errors = anchor(raw).errs
      assertResult(1, raw)(errors.size)
      assertResult("sourceAuthorId")(errors.head.path)
      assert(errors.head.message.contains("unresolved or non-person"), raw + ": " + errors.head)
      // No researcher ID can be derived on this path.
      assert(anchor(raw).map(StableIds.researcherIdFromAnchor).isLeft, raw)
    }
    assert(anchor(null).errs.head.message.contains("null"))
    assert(anchor(null).isLeft)
  }

  test("the documented special author IDs are rejected in every input form") {
    // Source: help.openalex.org disambiguation page, read by ChatGPT only (see OpenAlexAuthorId).
    assertResult(Vector("A9999999999", "A5317838346"))(OpenAlexAuthorId.sentinelIds)
    OpenAlexAuthorId.sentinelIds.foreach { s =>
      Vector(s, "https://openalex.org/" + s).foreach { raw =>
        assert(
          anchor(raw).errs.head.message.contains("unresolved or non-person"),
          raw
        )
        assert(OpenAlexAuthorId.normalize(raw).isLeft, raw)
      }
      assert(OpenAlexAuthorId.problem(s).exists(_.contains("unresolved or non-person")))
      val wire = "{\"source\":\"OPENALEX\",\"sourceAuthorId\":\"" + s + "\"}"
      assert(AnchorKey.read(wire).errs.head.message.contains("unresolved or non-person"), s)
      val wireUrl =
        "{\"source\":\"OPENALEX\",\"sourceAuthorId\":\"https://openalex.org/" + s + "\"}"
      assert(AnchorKey.read(wireUrl).isLeft, s)
      // Other sources are not affected, and a generic ExternalId keeps the token for provenance.
      assert(AnchorKey.create(SourceType.Dblp, s).isRight)
      assert(ExternalId.create("openalex", s).isRight, s)
    }
    // Nothing near the sentinels is affected, and no sentinel reaches researcherIdFromAnchor.
    assert(anchor("A5016346717").isRight)
    assert(anchor("A9999999998").isRight)
    assert(anchor("A8888888888").isRight)
    assert(anchor("A0").isRight)
    val reachable = OpenAlexAuthorId.sentinelIds.flatMap(s => anchor(s).toOption)
    assert(reachable.isEmpty)
  }

  test("the unresolved markers apply to OpenAlex anchors only; other sources are unchanged") {
    assert(AnchorKey.create(SourceType.Dblp, "null").isRight)
    assert(AnchorKey.create(SourceType.Dblp, "homepages/00/0000").isRight)
    assert(AnchorKey.create(SourceType.Dblp, "").isLeft)
    assert(AnchorKey.create(SourceType.Dblp, "A5016346717").isRight)
    assert(AnchorKey.create(SourceType.Dblp, "https://openalex.org/A12").isRight)
  }

  test("an OpenAlex anchor is a source anchor: its researcher ID is scr1, with the formula as is") {
    val a = ok(anchor("A5016346717"))
    val id = StableIds.researcherIdFromAnchor(a)
    assert(id.value.startsWith("scr1:"))
    assertResult(37)(id.value.length) // "scr1:" plus 32 hex characters
    // The same bare token under another source is another anchor and another ID.
    assert(
      StableIds.researcherIdFromAnchor(ok(AnchorKey.create(SourceType.Dblp, "A5016346717"))) != id
    )
    // The formula is unchanged: scr1:H(source wire, sourceAuthorId), written out by hand here.
    val preimage = "23:scholarchain.researcher,2:v1,8:OPENALEX,11:A5016346717,"
    val digest = java.security.MessageDigest
      .getInstance("SHA-256")
      .digest(preimage.getBytes(java.nio.charset.StandardCharsets.UTF_8))
    val expected = "scr1:" + digest.take(16).map(b => "%02x".format(b & 0xff)).mkString
    assertResult(expected)(id.value)
  }

  test("source-ID syntax alone does not establish identity: openalex: is not a researcher ID") {
    ok(anchor("A5016346717"))
    val errors = ResearcherId.parse("openalex:A5016346717").errs
    assert(errors.head.message.contains("not supported by the current identity policy"))
    assert(ResearcherId.parse("openalex:https://openalex.org/A5016346717").isLeft)
    // An OpenAlex ID listed as an external ID does not become a canonical researcher ID either.
    val external = ok(ExternalId.create("openalex", "A5016346717"))
    assert(StableIds.researcherIdFromExternalIds(Vector(external)).isLeft)
    // And OpenAlex is not a work namespace for researchers.
    assert(
      WorkId.parse("openalex:A5016346717").isRight
    ) // a work-namespace string, not a researcher
    assert(ResearcherId.parse("scr1:" + "0" * 32).isRight)
  }

  test("a researcher record still needs the identity basis and the anchor to agree") {
    val a = ok(anchor("A5016346717"))
    val id = StableIds.researcherIdFromAnchor(a)
    val externalOpenAlex = ok(ExternalId.create("openalex", "A5016346717"))
    def make(
        researcherId: ResearcherId,
        basis: IdentityBasis,
        anchorKey: Option[AnchorKey],
        externals: Vector[ExternalId]
    ) =
      CanonicalResearcher.create(
        researcherId,
        "Synthetic Person",
        Vector(),
        externals,
        basis,
        anchorKey,
        None,
        Vector(),
        prov
      )
    // Consistent: scr1 from the anchor, SOURCE_AUTHOR_KEY, the anchor present. The OpenAlex ID in
    // externalIds is only recorded, never the identity.
    assert(make(id, IdentityBasis.SourceAuthorKey, Some(a), Vector(externalOpenAlex)).isRight)
    // The basis must be SOURCE_AUTHOR_KEY without an ORCID iD.
    assert(make(id, IdentityBasis.ExternalIdentifier, Some(a), Vector()).isLeft)
    // The anchor is required.
    assert(make(id, IdentityBasis.SourceAuthorKey, None, Vector(externalOpenAlex)).isLeft)
    // The researcher ID must be the one derived from that anchor, not another.
    assert(
      make(r2, IdentityBasis.SourceAuthorKey, Some(a), Vector()).errs
        .exists(_.path == "researcherId")
    )
    // An orcid: ID needs its ORCID iD in externalIds: an OpenAlex ID cannot stand in for it.
    assert(make(r1, IdentityBasis.ExternalIdentifier, None, Vector(externalOpenAlex)).isLeft)
  }

  test("an anchor on the wire is the bare token, and a URL spelling is rejected, not rewritten") {
    val a = ok(anchor("https://openalex.org/A5016346717"))
    val text = AnchorKey.write(a)
    assertResult("{\"source\":\"OPENALEX\",\"sourceAuthorId\":\"A5016346717\"}")(text)
    assertResult(a)(ok(AnchorKey.read(text)))
    val url = "{\"source\":\"OPENALEX\",\"sourceAuthorId\":\"https://openalex.org/A5016346717\"}"
    val errors = AnchorKey.read(url).errs
    assertResult("sourceAuthorId")(errors.head.path)
    assert(errors.head.message.contains("bare author token"))
    Vector("null", "NULL", "deleted", "").foreach { raw =>
      val marker = "{\"source\":\"OPENALEX\",\"sourceAuthorId\":\"" + raw + "\"}"
      assert(AnchorKey.read(marker).errs.head.message.contains("unresolved or non-person"), raw)
    }
  }

  test("existing vectors and goldens contain no OpenAlex anchor, so none changed") {
    val vectors = resource("domain/id-vectors.synthetic.json")
    assert(!vectors.contains("sourceAuthorId"))
    val golden = resource("domain/canonical-researcher.synthetic.golden.json")
    assert(golden.contains("\"source\":\"DBLP\""))
    assert(!golden.contains("OPENALEX"))
  }
}
