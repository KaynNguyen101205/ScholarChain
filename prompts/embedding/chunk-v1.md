# Chunking policy `chunk-v1`

LOCAL PREPARATION P8-L1: not an accepted integration contract.

Implementation: `scholarchain.rag.embedding.ChunkV1` in `modules/rag`. Tests: `ChunkV1Spec`.

## Parameters

| Parameter | Value |
|---|---|
| Byte limit per chunk | 2,048 UTF-8 bytes, which is below the storage default `maxTextBytes` of 16,384 |
| Most chunks per document | 64 |
| Ordinals | 0, 1, 2, ... in text order |

## Rule

1. The policy refuses a null, blank, or ill-formed text, meaning a text with an unpaired
   surrogate.
2. A text of at most 2,048 UTF-8 bytes is exactly one chunk. That chunk has ordinal 0 and its text
   equals the input.
3. A longer text is cut from left to right. From the current start, the window is the longest run
   of whole code points that fits in 2,048 bytes. The chunk ends at the best boundary inside the
   window:
   1. just after the last line feed (U+000A) in the window, after the start;
   2. otherwise, just after the last space (U+0020) in the window;
   3. otherwise, at the end of the window, which is a code point boundary.

   A code point, including a surrogate pair, is never split.
4. The boundary character stays at the end of the earlier chunk. The chunks concatenate to exactly
   the source text. Nothing is trimmed, normalized, overlapped, or added.
5. The policy refuses a chunk that would be whitespace only, and it refuses a document that needs
   more than 64 chunks.

## Exact text and identity

- Each chunk's exact text is what the provider embeds. Its content revision is
  `sha256:<64 hex>` over the chunk's exact UTF-8 bytes.
- One work unit is built per chunk. It has the document's logical document ID, the chunk ordinal,
  `renderPolicyVersion = render-v1`, and `chunkPolicyVersion = chunk-v1`.
- `render-v1` never produces a whitespace run longer than one character. Its field rules forbid
  repeated spaces and blank lines, so a rendered document never produces a whitespace-only chunk.
- Every document in fixture `p8-l1-fixture-v1` is below the limit by construction. The largest,
  unit 4, is 766 bytes, so each fixture unit is one chunk with ordinal 0.

## Examples (from `ChunkV1Spec`, with a small test limit)

| Text | Limit | Chunks |
|---|---|---|
| `aaaa bb\ncc dd\neeee` | 10 | `aaaa bb\n`, `cc dd\neeee` |
| `aaa bbb ccc ddd` | 9 | `aaa bbb `, `ccc ddd` |
| three U+00E9, then two U+1F600, then `abc` | 7 | `ééé`, one U+1F600, then U+1F600 followed by `abc` |

## Versioning

Any change to the limit, a boundary rule, or the refusal rules needs a new version label. The
version appears in every work unit and every embedding fingerprint.
