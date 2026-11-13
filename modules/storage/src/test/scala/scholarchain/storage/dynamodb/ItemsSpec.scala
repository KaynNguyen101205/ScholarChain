package scholarchain.storage.dynamodb

import org.scalatest.funsuite.AnyFunSuite

class ItemsSpec extends AnyFunSuite {

  private def keyed(pk: String, sk: String, extra: (String, AttrValue)*): Item =
    Item(
      (Vector(
        KeySchema.PartitionKey -> AttrValue.S(pk),
        KeySchema.SortKey -> AttrValue.S(sk)
      ) ++ extra).toMap
    )

  test("items round-trip through their typed-attribute JSON form") {
    val item = keyed(
      "P",
      "S",
      "n" -> AttrValue.n(42),
      "d" -> AttrValue.N("0.97"),
      "b" -> AttrValue.Bool(true),
      "z" -> AttrValue.Null,
      "l" -> AttrValue.L(Vector(AttrValue.S("x"), AttrValue.n(1))),
      "m" -> AttrValue.M(Map("k" -> AttrValue.S("v")))
    )
    assert(Item.parse(item.pretty) == Right(item))
    assert(item.pretty.startsWith("{\n  \"b\": {\n    \"BOOL\": true\n  },"))
  }

  test("malformed attribute JSON is rejected") {
    assert(Item.parse("{\"a\":{\"S\":\"x\",\"N\":\"1\"}}").isLeft)
    assert(Item.parse("{\"a\":{\"N\":\"1x\"}}").isLeft)
    assert(Item.parse("{\"a\":\"x\"}").isLeft)
    assert(Item.parse("[]").isLeft)
  }

  test("documented key limits: pk at most 2048 bytes, sk at most 1024 bytes, both required") {
    assert(ItemLimits.problems(keyed("p" * 2048, "s" * 1024)).isEmpty)
    assert(ItemLimits.problems(keyed("p" * 2049, "s")).exists(_.contains("2048")))
    assert(ItemLimits.problems(keyed("p", "s" * 1025)).exists(_.contains("1024")))
    // Bytes, not characters: 683 three-byte characters are 2049 bytes.
    assert(ItemLimits.problems(keyed("€" * 683, "s")).exists(_.contains("2048")))
    assert(ItemLimits.problems(Item.of(KeySchema.PartitionKey -> AttrValue.S("p"))).nonEmpty)
    assert(ItemLimits.problems(keyed("", "s")).nonEmpty)
  }

  test("an item over 400 KB under the documented local size estimate is rejected") {
    val limit = ItemLimits.MaxItemBytes
    val base = keyed("p", "s", "v" -> AttrValue.S(""))
    val overhead = ItemLimits.estimatedSize(base)
    val fits = keyed("p", "s", "v" -> AttrValue.S("x" * (limit - overhead).toInt))
    assert(ItemLimits.estimatedSize(fits) == limit)
    assert(ItemLimits.problems(fits).isEmpty)
    val over = keyed("p", "s", "v" -> AttrValue.S("x" * (limit - overhead + 1).toInt))
    assert(ItemLimits.problems(over).exists(_.contains("larger than")))
  }

  test("number attributes must be decimal text") {
    assert(ItemLimits.problems(keyed("p", "s", "n" -> AttrValue.N("NaN"))).nonEmpty)
    assert(ItemLimits.problems(keyed("p", "s", "n" -> AttrValue.N("01"))).nonEmpty)
    assert(ItemLimits.problems(keyed("p", "s", "n" -> AttrValue.N("-1.5e3"))).isEmpty)
  }

  test("conditions are evaluated against the one item the key names") {
    val stored = Some(keyed("p", "s", "state" -> AttrValue.S("OPEN")))
    assert(Condition.AttributeNotExists(KeySchema.PartitionKey).holds(None))
    assert(!Condition.AttributeNotExists(KeySchema.PartitionKey).holds(stored))
    assert(Condition.AttributeEquals("state", AttrValue.S("OPEN")).holds(stored))
    assert(!Condition.AttributeEquals("state", AttrValue.S("OPEN")).holds(None))
    assert(
      !Condition
        .All(Vector(Condition.Always, Condition.AttributeEquals("state", AttrValue.S("X"))))
        .holds(stored)
    )
  }
}
