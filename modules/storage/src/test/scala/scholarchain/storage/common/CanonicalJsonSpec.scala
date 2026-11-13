package scholarchain.storage.common

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.domain.WireValue.*

class CanonicalJsonSpec extends AnyFunSuite {

  test("object keys are sorted by unsigned UTF-8 byte order, recursively") {
    // U+FF5E sorts after U+1F600 in UTF-16 order and before it in UTF-8 order.
    val value = Enc.obj(
      "b" -> Enc.int(1),
      "😀" -> Enc.int(2),
      "～" -> Enc.int(3),
      "a" -> Enc.obj("z" -> Enc.int(1), "y" -> Enc.int(2))
    )
    assert(CanonicalJson.render(value) == "{\"a\":{\"y\":2,\"z\":1},\"b\":1,\"～\":3,\"😀\":2}")
  }

  test("array order is kept, because arrays are ordered data") {
    assert(CanonicalJson.render(Enc.strings(Vector("b", "a"))) == "[\"b\",\"a\"]")
  }

  test("a repeated key is rejected") {
    assertThrows[IllegalArgumentException](
      CanonicalJson.render(WObject(Vector("a" -> Enc.int(1), "a" -> Enc.int(2))))
    )
  }

  test("numbers keep their exact text, including counts above 2^53") {
    val parsed = WireJson.parse("{\"n\":9007199254740993}").toOption.get
    assert(CanonicalJson.render(parsed) == "{\"n\":9007199254740993}")
  }

  test(
    "the pretty form is exact, ends with one newline, and parses back to the same compact form"
  ) {
    val value =
      Enc.obj("b" -> Enc.strings(Vector("x")), "a" -> Enc.obj(), "c" -> WArray(Vector.empty))
    val pretty = CanonicalJson.pretty(value)
    assert(pretty == "{\n  \"a\": {},\n  \"b\": [\n    \"x\"\n  ],\n  \"c\": []\n}\n")
    assert(CanonicalJson.render(WireJson.parse(pretty).toOption.get) == CanonicalJson.render(value))
  }

  test("the content hash does not depend on field construction order") {
    val one = Enc.obj("a" -> Enc.int(1), "b" -> Enc.str("x"))
    val two = Enc.obj("b" -> Enc.str("x"), "a" -> Enc.int(1))
    assert(ContentHash.ofWire(one) == ContentHash.ofWire(two))
    assert(
      ContentHash.ofWire(one) != ContentHash.ofWire(Enc.obj("a" -> Enc.int(2), "b" -> Enc.str("x")))
    )
  }

  test("the hash is sha256 of the UTF-8 bytes and agrees with core IdHash.textHash") {
    assert(
      ContentHash.ofText(
        ""
      ) == "sha256:e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
    )
    val text = "Synthetic é text"
    assert(ContentHash.ofText(text) == IdHash.textHash(text))
    assert(ContentHash.ofBytes(text.getBytes("UTF-8")) == ContentHash.ofText(text))
    assert(ContentHash.isValid(ContentHash.ofText(text)))
    assert(!ContentHash.isValid("sha256:ABC"))
  }

  test("ByteContent has value equality, copies its input, and decodes UTF-8 strictly") {
    val raw = Array[Byte](1, 2, 3)
    val content = ByteContent(raw)
    raw(0) = 9
    assert(content == ByteContent(Array[Byte](1, 2, 3)))
    assert(content.toArray.toVector == Vector[Byte](1, 2, 3))
    assert(ByteContent(Array[Byte](0xc3.toByte, 0x28)).decodeUtf8.isLeft)
    assert(ByteContent.utf8("é").decodeUtf8 == Right("é"))
    assertThrows[IllegalArgumentException](ByteContent.utf8("\uD800"))
  }
}
