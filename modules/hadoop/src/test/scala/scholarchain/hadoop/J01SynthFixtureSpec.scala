package scholarchain.hadoop

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite

import J01SynthSupport.*

// The synthetic P3 fixture checked against itself, with no production code. If this spec fails the
// fixture copy is wrong, and no other J01 preparation spec means anything.
class J01SynthFixtureSpec extends AnyFunSuite {

  private def slice(bytes: Array[Byte], from: Long, length: Long): Array[Byte] =
    java.util.Arrays.copyOfRange(bytes, from.toInt, (from + length).toInt)

  private def frameFile(ordinal: Int): Array[Byte] = resource(f"frames/$ordinal%04d.xml")

  private def same(a: Array[Byte], b: Array[Byte]): Boolean = java.util.Arrays.equals(a, b)

  test("every fixture file matches its SHA256SUMS line") {
    val lines = text(resource("SHA256SUMS")).split("\n").toVector.filter(_.nonEmpty)
    assertResult(23)(lines.size)
    lines.foreach { line =>
      val parts = line.split("  ", 2)
      assertResult(parts(0), parts(1))(sha256Hex(resource(parts(1))))
    }
  }

  test("the source is the 1412 byte document that expected.json names") {
    assertResult(1412)(source.length)
    assertResult(str(field(field(expected, "source"), "sha256")))(sha256Hex(source))
    assertResult(12)(frames.size)
    assertResult(12L)(expectedCount("input_records"))
  }

  test("every frame is a byte slice of the source at its recorded offset, followed by an LF") {
    frames.foreach { f =>
      val bytes = slice(source, f.offset, f.length)
      assert(same(bytes, frameFile(f.ordinal)), "frame " + f.ordinal)
      assertResult(f.sha, "frame " + f.ordinal)(sha256Hex(bytes))
      assertResult('\n'.toByte, "after frame " + f.ordinal)(source((f.offset + f.length).toInt))
    }
  }

  test("the source holds a literal e acute, so a character offset is not a byte offset") {
    val chars = new String(source, StandardCharsets.UTF_8)
    assert(chars.contains("Synthé"))
    assertResult(1)(
      source.indices.count(i => (source(i) & 0xff) == 0xc3 && (source(i + 1) & 0xff) == 0xa9)
    )
    // Five prolog lines, then one record per line. A line start is a record start.
    val lineStarts = chars.split("\n", -1).scanLeft(0)((at, line) => at + line.length + 1)
    def charOffsetOfOrdinal(ordinal: Int): Int = lineStarts(4 + ordinal)
    // Before the e acute (ordinal 4's own start) the two agree. After it they differ by one.
    assertResult(frame(4).offset.toInt)(charOffsetOfOrdinal(4))
    (5 to 12).foreach { ordinal =>
      assertResult(frame(ordinal).offset.toInt - 1, "ordinal " + ordinal)(
        charOffsetOfOrdinal(ordinal)
      )
    }
    assertResult(102L)(frame(4).length)
    assertResult(101)(new String(frameFile(4), StandardCharsets.UTF_8).length)
  }

  test("the wrapper is the 89 byte prefix and the 8 byte suffix, and rebuilds both cutoffs") {
    val prefix = resource("wrapper-prefix.bin")
    val suffix = resource("wrapper-suffix.bin")
    assertResult(89)(prefix.length)
    assertResult("</dblp>\n")(text(suffix))
    assert(same(prefix, slice(source, 0L, 89L)))
    assert(same(suffix, slice(source, source.length - 8L, 8L)))
    List("small", "large").foreach { name =>
      val out = new java.io.ByteArrayOutputStream
      out.write(prefix)
      cut(name).ordinals.foreach { ordinal =>
        out.write(frameFile(ordinal))
        out.write('\n')
      }
      out.write(suffix)
      assert(same(out.toByteArray, resource("expected/" + name + ".xml")), name)
      assertResult(cut(name).xmlSha)(sha256Hex(out.toByteArray))
      assertResult(cut(name).xmlBytes)(out.size)
    }
  }

  test("expected membership is the sorted unique IDs, one LF after each") {
    assertResult(SmallIds)(cut("small").ids)
    assertResult(LargeIds)(cut("large").ids)
    assertResult(SmallIds.map(_ + "\n").mkString)(text(resource("expected/small.membership.txt")))
    assertResult(LargeIds.map(_ + "\n").mkString)(text(resource("expected/large.membership.txt")))
    assertResult(cut("small").membershipSha)(sha256Hex(resource("expected/small.membership.txt")))
    assertResult(cut("large").membershipSha)(sha256Hex(resource("expected/large.membership.txt")))
  }

  test("the incomplete source is the source up to ordinal 9, with no closing root") {
    val end = (frame(9).offset + frame(9).length + 1L).toInt
    assert(same(java.util.Arrays.copyOfRange(source, 0, end), incomplete))
    assert(!text(incomplete).contains("</dblp>"))
  }

  test("the logical split boundary is the start of ordinal 7") {
    assertResult(frame(7).offset)(splitBoundary)
    assertResult(737L)(splitBoundary)
    assertResult(Vector.fill(6)("early") ++ Vector.fill(6)("late"))(frames.map(_.partition))
  }
}
