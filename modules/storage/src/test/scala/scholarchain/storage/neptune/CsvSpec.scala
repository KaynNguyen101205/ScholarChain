package scholarchain.storage.neptune

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.common.ByteContent

class CsvSpec extends AnyFunSuite {

  test("fields with a comma, a quote, CR or LF are quoted and quotes are doubled") {
    assert(Csv.field("plain") == "plain")
    assert(Csv.field("a,b") == "\"a,b\"")
    assert(Csv.field("say \"hi\"") == "\"say \"\"hi\"\"\"")
    assert(Csv.field("line\nbreak") == "\"line\nbreak\"")
    assert(Csv.field("cr\rhere") == "\"cr\rhere\"")
    assert(Csv.record(Vector("a", "b,c")) == "a,\"b,c\"\r\n")
  }

  test("render then parse round-trips awkward fields, including non-ASCII text") {
    val rows = Vector(
      Vector(":ID", "title:String"),
      Vector("x1", "Comma, \"quotes\", and\r\nCRLF inside"),
      Vector("x2", "Ünïcödé — 名前 😀")
    )
    val text = Csv.render(rows)
    assert(Csv.parse(text) == Right(rows))
    assert(Csv.parseBytes(ByteContent.utf8(text)) == Right(rows))
  }

  test("the strict parser rejects malformed RFC 4180 input") {
    val bad = Vector(
      "" -> "empty",
      "﻿a\r\n" -> "byte-order mark",
      "a,b" -> "CRLF",
      "a,b\n" -> "CRLF",
      "a\nb\r\n" -> "bare LF",
      "a\rb\r\n" -> "bare CR",
      "a\"b\r\n" -> "quote inside",
      "\"ab\r\n" -> "unterminated",
      "\"a\"b\r\n" -> "after a closing quote"
    )
    bad.foreach { case (text, expected) =>
      val r = Csv.parse(text)
      assert(r.isLeft, text)
      assert(r.left.toOption.get.contains(expected), r.toString)
    }
  }

  test("invalid UTF-8 bytes are rejected, never replaced") {
    val bytes = ByteContent(Array[Byte](0x61, 0xc3.toByte, 0x28, 0x0d, 0x0a))
    assert(Csv.parseBytes(bytes).left.toOption.get.contains("not valid UTF-8"))
  }

  test("header cells: system columns, typed properties, and rejected forms") {
    assert(Column.parse(":ID") == Right(Column.Id))
    assert(Column.parse(":START_ID") == Right(Column.StartId))
    assert(Column.parse("year:Int") == Right(Column.Property("year", PropertyType.IntType)))
    assert(Column.parse("count:Long") == Right(Column.Property("count", PropertyType.LongType)))
    assert(Column.parse(":ID(researchers)").isLeft)
    assert(Column.parse("year").isLeft)
    assert(Column.parse("year:Float").isLeft)
    assert(Column.parse("bad name:String").isLeft)
  }

  test("typed values are canonical: no empty value, no leading zero, ranges respected") {
    assert(PropertyValue.parse(PropertyType.IntType, "2020") == Right(PropertyValue.int(2020)))
    assert(PropertyValue.parse(PropertyType.IntType, "02020").isLeft)
    assert(PropertyValue.parse(PropertyType.IntType, "-0").isLeft)
    assert(PropertyValue.parse(PropertyType.IntType, "3000000000").isLeft)
    assert(PropertyValue.parse(PropertyType.LongType, "3000000000").isRight)
    assert(PropertyValue.parse(PropertyType.StringType, "").isLeft)
  }
}
