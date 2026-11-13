package scholarchain.rag.embedding

// LOCAL PREPARATION P8-L1: not an accepted integration contract.
//
// Chunking policy `chunk-v1`, documented in prompts/embedding/chunk-v1.md.

import java.nio.charset.StandardCharsets

import scholarchain.domain.Text

/** One chunk: its ordinal (from 0), its exact text, and its UTF-16 offsets in the source text. */
final case class TextChunk(ordinal: Int, text: String, start: Int, end: Int)

/** Chunking policy `chunk-v1`.
  *
  *   - A text of at most [[MaxChunkBytes]] UTF-8 bytes is one chunk, ordinal 0, equal to the text.
  *   - A longer text is cut left to right. Each chunk is the longest prefix of the remaining text
  *     that fits in [[MaxChunkBytes]] UTF-8 bytes and ends at the best boundary inside it: just
  *     after the last line feed (U+000A); if there is none, just after the last space (U+0020); if
  *     there is none, at the last code point boundary. A code point is never split.
  *   - The boundary character stays at the end of the chunk before it, so the chunks concatenate to
  *     exactly the source text. Nothing is trimmed, normalized or added.
  *   - Ordinals count from 0 in text order.
  *   - A null, blank or ill-formed text, a whitespace-only chunk, or more than [[MaxChunks]] chunks
  *     is refused.
  */
object ChunkV1 {

  val Version: String = "chunk-v1"

  /** The UTF-8 byte limit of one chunk. Below the storage default `maxTextBytes` (16,384). */
  val MaxChunkBytes: Int = 2048

  /** The most chunks one document may produce. */
  val MaxChunks: Int = 64

  def split(text: String): Either[String, Vector[TextChunk]] = split(text, MaxChunkBytes)

  /** The same policy with an explicit byte limit, for tests. `limit` must be at least 4. */
  private[embedding] def split(text: String, limit: Int): Either[String, Vector[TextChunk]] =
    if (limit < 4) Left("chunk-v1: the byte limit must be at least 4, got " + limit)
    else if (text == null) Left("chunk-v1: text must not be null")
    else if (!Text.isWellFormed(text)) Left("chunk-v1: text contains an unpaired surrogate")
    else if (Text.isBlank(text)) Left("chunk-v1: text must not be blank")
    else {
      val out = Vector.newBuilder[TextChunk]
      var start = 0
      var ordinal = 0
      var error: Option[String] = None
      while (error.isEmpty && start < text.length) {
        val end = chunkEnd(text, start, limit)
        val piece = text.substring(start, end)
        if (Text.isBlank(piece))
          error = Some("chunk-v1: chunk " + ordinal + " would be whitespace only")
        else if (ordinal >= MaxChunks)
          error = Some("chunk-v1: the text needs more than " + MaxChunks + " chunks")
        else {
          out += TextChunk(ordinal, piece, start, end)
          ordinal += 1
          start = end
        }
      }
      error.toLeft(out.result())
    }

  /** UTF-8 length of one code point. */
  private def utf8Length(cp: Int): Int =
    if (cp < 0x80) 1 else if (cp < 0x800) 2 else if (cp < 0x10000) 3 else 4

  /** The end (exclusive, a UTF-16 offset) of the chunk that starts at `start`. */
  private def chunkEnd(text: String, start: Int, limit: Int): Int = {
    var i = start
    var bytes = 0
    var lastLineFeed = -1
    var lastSpace = -1
    var fits = true
    while (fits && i < text.length) {
      val cp = text.codePointAt(i)
      val n = utf8Length(cp)
      if (bytes + n > limit) fits = false
      else {
        bytes += n
        i += Character.charCount(cp)
        if (cp == '\n') lastLineFeed = i
        else if (cp == ' ') lastSpace = i
      }
    }
    if (i >= text.length) text.length
    else if (lastLineFeed > start) lastLineFeed
    else if (lastSpace > start) lastSpace
    else i
  }

  /** UTF-8 byte length of `s`. */
  def utf8Bytes(s: String): Int = s.getBytes(StandardCharsets.UTF_8).length
}
