# Deterministic fake embedder `fake-sha256-v1`

LOCAL PREPARATION P8-L1: not an accepted integration contract.

Implementation: `scholarchain.rag.embedding.FakeEmbeddingAlgorithm` and `FakeEmbeddingProvider`
in `modules/rag`. Tests: `FakeEmbedderSpec`.

This embedder is a contract fake. Its vectors have no semantic meaning. Any retrieval result it
produces is **fake-contract evidence only, not semantic quality**.

## Algorithm

The inputs are text `t`, model ID `m`, model version `v`, and declared dimension `d`. For each
position `j` in `0 .. d-1`:

1. `h_j = SHA-256(IdHash.preimage("scholarchain.p8l1.fake-embedder", "v1", [m, v, d, j, t]))`.
   `d` and `j` are written in decimal. Each field is framed as `<utf8ByteLength>:<utf8 bytes>,`,
   which is core `IdHash.field`.
2. `r_j` is the first 4 bytes of `h_j`, read as a big-endian signed 32-bit integer and divided by
   2^31, so it lies in [-1, 1).
3. If every `r_j` is 0, `r_0` becomes 1, so the vector is never all-zero.
4. `n = sqrt(sum_j r_j * r_j)` in double precision. Output value `j` is `(r_j / n)` rounded to
   float32.

The result is finite and has unit L2 norm up to float32 rounding, so a cosine direction always
exists. The algorithm uses only SHA-256 and IEEE 754 operations, which Java specifies exactly. It
uses no `hashCode`, no `Random`, and no clock, so the vector bytes are identical across provider
instances, processes, and machines. `FakeEmbedderSpec` pins golden vectors that a separate,
independent implementation of the same steps computed.

## Fingerprint declared by the fake provider

| Field | Value |
|---|---|
| provider | `fake` |
| modelId | as configured, for example `fake-hash-a` |
| modelVersion | `1`. Version `1` of every fake model means algorithm `fake-sha256-v1`. A different algorithm needs a new model version, and an unknown version is refused at construction |
| dimension | declared, for example 8 |
| distanceMetric | `cosine` |
| normalization | `l2-unit` |
| inputType | `document`. Queries use the same algorithm and fingerprint |
| dataType | `float32` |
| renderPolicyVersion | `render-v1` |
| chunkPolicyVersion | `chunk-v1` |

The fingerprint ID is storage's `efp1-<64 hex>`. Every field changes it, and equal dimension alone
never makes two fingerprints equal. `maxBatchSize` is 16.

## Fault injection (tests and Run D)

| `FaultMode` | Behavior |
|---|---|
| `Off` | normal |
| `WrongDimension(k)` | Every vector holds the algorithm's honest `k` values, while the fingerprint still declares `d`. Run D uses `k = 16` for `d = 8` |
| `NonFinite(p)` | NaN at position `p mod d` of every vector |
| `TransientFirst(n)` | Calls 1..n return `EmbeddingFailure.Transient`, and later calls succeed |
| `PermanentFailure` | Every call returns `EmbeddingFailure.Permanent` |
| `FatalInterruption(c)` | Call `c` (1-based) throws `InterruptedException`, a fatal throwable that storage does not catch. Other calls succeed. It is used for resume tests |

The provider counts calls and texts (`callCount`, `textCount`), including failed calls.

Storage's documented reactions: a transient failure is retried up to `maxAttempts`, which defaults
to 3. A permanent failure, a dimension mismatch, or a non-finite value is a permanent rejection
after 1 attempt. A fatal throwable ends the invocation and leaves the run resumable under the same
run ID.
