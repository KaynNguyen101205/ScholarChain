package scholarchain.domain

import org.scalatest.funsuite.AnyFunSuite

import Fixtures.resource

// ORCID vectors are labelled: the known-valid iD is the example that ORCID documents, and its check
// character is confirmed here by the implementation and by an independent Python computation, not by
// ORCID's website. The X vector is syntactic only.
class OrcidSpec extends AnyFunSuite {

  private val vectors = Fixtures.parse(resource("domain/id-vectors.synthetic.json"))

  test("the documented example 0000-0002-1825-0097 validates (checksum not re-verified online)") {
    assert(Orcid.isValid("0000-0002-1825-0097"))
    assertResult('7')(Orcid.checkCharacter("000000021825009"))
  }

  test("a check character of X validates, and the generator found the same vector independently") {
    assert(Orcid.isValid("0000-0000-0000-001X"))
    assertResult('X')(Orcid.checkCharacter("000000000000001"))
    assert(
      Fixtures
        .resource("domain/id-vectors.synthetic.json")
        .contains("\"orcidWithXCheck\": \"0000-0000-0000-001X\"")
    )
    assert(vectors.isInstanceOf[WireValue.WObject])
  }

  test("a wrong check character is rejected, and the message names the expected one") {
    val p = Orcid.problem("0000-0002-1825-0098")
    assert(p.exists(_.contains("gives 7")))
    assert(!Orcid.isValid("0000-0002-1825-009X"))
  }

  test("every single-digit change to the valid example is caught") {
    val base = "0000-0002-1825-0097"
    val bad = (0 until 18).filter(i => i != 4 && i != 9 && i != 14).flatMap { i =>
      ('0' to '9').filter(_ != base.charAt(i)).map(d => base.updated(i, d))
    }
    assert(bad.nonEmpty)
    assert(bad.forall(s => !Orcid.isValid(s)))
  }

  test("malformed shapes are rejected") {
    Vector(
      "",
      "0000000218250097",
      "0000-0002-1825-009",
      "0000-0002-1825-00977",
      "0000_0002_1825_0097",
      "0000-0002-1825-009x",
      " 0000-0002-1825-0097",
      "0000-0002-1825-0097 ",
      "X000-0002-1825-0097",
      "0000-0002-1825-00９7"
    ).foreach(s => assert(!Orcid.isValid(s), s))
    assert(!Orcid.isValid(null))
  }

  test("the URI form that OpenAlex supplies reduces to the bare iD, and no other form does") {
    assertResult(Right("0000-0002-1825-0097"))(
      Orcid.fromUri("https://orcid.org/0000-0002-1825-0097")
    )
    assert(Orcid.fromUri("http://orcid.org/0000-0002-1825-0097").isLeft)
    assert(Orcid.fromUri("https://orcid.org/0000-0002-1825-0098").isLeft)
    assert(Orcid.fromUri("0000-0002-1825-0097").isLeft)
    assert(Orcid.fromUri(null).isLeft)
  }
}
