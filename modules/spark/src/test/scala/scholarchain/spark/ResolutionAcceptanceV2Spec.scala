package scholarchain.spark

import org.scalatest.funsuite.AnyFunSuite

/** The v2 holder accepts exactly the one owner-accepted digest, and the v1 and v2 holders do not
  * accept each other's digests (owner record P5-SCALE-AUTHOR-RESOLUTION-V2-OWNER-ACCEPTANCE-01).
  */
class ResolutionAcceptanceV2Spec extends AnyFunSuite {

  private val v2Digest =
    "sha256:bbf358124370bf629ffae4ecdabb6b20a0a620d2bf2e5b158b16fd555d93f739"

  test("ProductionV2 accepts exactly the one accepted digest") {
    assert(ResolutionAcceptanceV2.ProductionV2.accepts(v2Digest))
    assertResult(Set(v2Digest))(ResolutionAcceptanceV2.ProductionV2.Accepted)
  }

  test(
    "ProductionV2 refuses null, case changes, a missing prefix, a v1 digest and a one-char change"
  ) {
    val p = ResolutionAcceptanceV2.ProductionV2
    assert(!p.accepts(null))
    assert(!p.accepts(v2Digest.toUpperCase))
    assert(!p.accepts(v2Digest.stripPrefix("sha256:")))
    assert(!p.accepts(v2Digest.dropRight(1) + "8"))
    assert(!p.accepts(v2Digest + " "))
    ResolutionAcceptance.Production.Accepted.foreach(d => assert(!p.accepts(d)))
  }

  test("the v1 holder does not accept the v2 digest") {
    assert(!ResolutionAcceptance.Production.accepts(v2Digest))
  }
}
