package scholarchain.rag.embedding

import org.scalatest.funsuite.AnyFunSuite

import RagEmbeddingTestSupport._

/** chunk-v1: one chunk under the limit, documented boundaries, ordinals from 0, exact text, code
  * points never split, refusals.
  */
class ChunkV1Spec extends AnyFunSuite {

  private def bytes(s: String) = ChunkV1.utf8Bytes(s)

  private def check(text: String, limit: Int): Vector[TextChunk] = {
    val chunks = right(ChunkV1.split(text, limit))
    assert(chunks.map(_.ordinal) == chunks.indices.toVector)
    assert(chunks.map(_.text).mkString == text, "chunks must concatenate to the exact text")
    chunks.foreach { c =>
      assert(bytes(c.text) <= limit)
      assert(text.substring(c.start, c.end) == c.text)
    }
    chunks
  }

  test("the policy constants are documented values") {
    assert(ChunkV1.Version == "chunk-v1")
    assert(ChunkV1.MaxChunkBytes == 2048)
    assert(ChunkV1.MaxChunks == 64)
  }

  test("a text at or under the limit is one chunk with ordinal 0 and the exact text") {
    val text = "Line one\nLine two"
    assert(right(ChunkV1.split(text)) == Vector(TextChunk(0, text, 0, text.length)))
    val exact = "a" * 2048
    assert(right(ChunkV1.split(exact)).map(_.text) == Vector(exact))
    val over = "a" * 2049
    assert(right(ChunkV1.split(over)).map(_.text) == Vector("a" * 2048, "a"))
  }

  test("a split prefers the last line feed, keeping it at the end of the earlier chunk") {
    val chunks = check("aaaa bb\ncc dd\neeee", 10)
    assert(chunks.map(_.text) == Vector("aaaa bb\n", "cc dd\neeee"))
  }

  test("without a line feed in the window, a split falls back to the last space") {
    val chunks = check("aaa bbb ccc ddd", 9)
    assert(chunks.map(_.text) == Vector("aaa bbb ", "ccc ddd"))
  }

  test("without a boundary, a split cuts at the last code point boundary and never splits one") {
    // U+00E9 is 2 bytes, U+1F600 is 4 bytes (a surrogate pair in UTF-16).
    val text = "ééé" + "😀😀" + "abc"
    val chunks = check(text, 7)
    assert(chunks.map(_.text) == Vector("ééé", "😀", "😀abc"))
    chunks.foreach(c => assert(scholarchain.domain.Text.isWellFormed(c.text)))
  }

  test("chunking is deterministic") {
    val text = (1 to 400).map(i => "word" + i).mkString(" ") + "\n" + ("z" * 3000)
    assert(right(ChunkV1.split(text)) == right(ChunkV1.split(text)))
    val chunks = check(text, ChunkV1.MaxChunkBytes)
    // Space fallback, then the line feed, then a hard cut inside the 3000-byte run.
    assert(chunks.map(c => bytes(c.text)) == Vector(2044, 1048, 2048, 952))
  }

  test("null, blank and ill-formed texts, whitespace-only chunks and too many chunks are refused") {
    assert(left(ChunkV1.split(null)).contains("must not be null"))
    assert(left(ChunkV1.split(" \n ")).contains("blank"))
    assert(left(ChunkV1.split("a\ud800b")).contains("surrogate"))
    assert(left(ChunkV1.split("ab\n    \ncd", 4)).contains("whitespace only"))
    assert(left(ChunkV1.split("a" * (2048 * 64 + 1))).contains("more than 64"))
    assert(right(ChunkV1.split("a" * (2048 * 64))).size == 64)
    assert(left(ChunkV1.split("abc", 3)).contains("at least 4"))
  }

  test("every fixture document is one chunk below the limit") {
    fixture.units.foreach { u =>
      val doc = right(RenderV1.render(u.input))
      assert(bytes(doc.text) < ChunkV1.MaxChunkBytes)
      assert(right(ChunkV1.split(doc.text)) == Vector(TextChunk(0, doc.text, 0, doc.text.length)))
    }
  }

  test("a long rendered document becomes several work units with ordinals from 0") {
    val profile = RenderInput.ResearcherProfile(
      researcher(1),
      window,
      Vector.empty,
      Vector.empty,
      (2 to 40).map(researcher).toVector,
      Vector.empty,
      "Fictional researcher with many fictional coauthors."
    )
    val doc = right(RenderV1.render(profile))
    assert(bytes(doc.text) > ChunkV1.MaxChunkBytes)
    val units = right(EmbeddingUnits.build(doc, FixtureV1.FixtureId, "synthetic-long", runId(1)))
    assert(units.map(_.chunkOrdinal) == units.indices.toVector)
    assert(units.size >= 2)
    assert(units.map(_.text).mkString == doc.text)
    assert(units.map(_.logicalDocumentId).distinct == Vector(doc.logicalDocumentId))
    assert(units.flatMap(_.vectorKey.toOption).distinct.size == units.size)
    units.foreach(u => assert(u.problems.isEmpty, u.problems))
  }
}
