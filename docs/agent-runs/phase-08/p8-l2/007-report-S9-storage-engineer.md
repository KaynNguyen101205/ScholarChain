# Record 007: report P8-S9 (storage-engineer), with orchestrator verification

Report received 2026-11-13 from `storage-engineer` (STATUS: COMPLETE). Condensed by the orchestrator.
Items marked **verified** were re-checked from files and logs.

## Files (SHA-256 verified)

| Change | Path (`modules/storage/...`) | SHA-256 |
|---|---|---|
| created | `src/main/scala/scholarchain/storage/embedding/MetadataRecords.scala` | `c868f1897ab6ff7efb48f27d31cc99dc4c756dff2651d837ab405efdc25e7d91` |
| created | `src/test/scala/scholarchain/storage/embedding/P8l2PoliciesSpec.scala` | `28e4a87fb34804e24448c70fec4c80bd37d16ad6415a1872013e52d4a782723a` |
| modified | `EMBEDDING-LOCAL.md` | `6099368a26fafd04f6d8e196a2e11099e56b64862de15a3da76f55fbd603b237` |
| modified | `.../EmbeddingIngestion.scala` | `95cf0935c9d8e008fd887c9cd6933adcf4a2e4aa61834c171290d23b00d1ace8` |
| modified | `.../EmbeddingProvider.scala` (contract comment only) | `793e3b02ae4fa1cb8e7779720635faa092146043e5c55558291bc160ef2e316c` |
| modified | `.../LocalGenerationStore.scala` | `75ec54acefcecf0e27d53adfad16e579baf21f6c61d57511c6b9742cf9c0b68f` |
| modified | `.../LocalVectorQuery.scala` | `560daa9dab9bbaf8062dacb701949a16c5a32e88e459ca9db58049698290c12a` |
| modified | `.../ManifestQueue.scala` | `fe1693a4b4cc945cd485585e11cbd9c6c287aa1e445233a10cc22a853deb8d55` |
| modified | `src/test/.../ReviewRepairsSpec.scala` | `54606784660e8baa9d1ccded06805d70b21f82a927d1beacd2f1fdda17936eb2` |

**Verified:** `git diff --stat` 8 tracked files, +822/-137 (7 storage + test-engineer's
`RetryBoundsSpec`); `LocalDocumentStore.scala`, `EmbeddingModel.scala` and all 21 semantic-context v1
binding files unchanged (`sha256sum -c 005a-semantic-context-v1.SHA256SUMS`: OK). No change under
`modules/core`, `modules/rag`, `prompts`, `build.sbt`, `project`.

## Gates (logs copied to `gates/S9/`; **verified** from the logs)

| Gate | Result |
|---|---|
| `storage/test` | 99 run, 99 succeeded, 0 failed (P8-L1: 82); exit 0 |
| `rag/testOnly scholarchain.adversarial.embedding.*` | 201 run, 201 succeeded (before: 178/23); exit 0 |
| `storage/scalafmtCheckAll scalafmtCheckAll scalafmtSbtCheck` | 3 x success; exit 0 |
| Pre-edit `storage/test` (iteration) | 79 passed, 3 failed: F1(b), F2 pinned, F3 pinned, as anticipated |

## Design (as reported)

- PB1: `MetadataComparison.digest` over every `forUnit` metadata key except `runId` and every
  `Provenance` field except `runId`. Metadata record `indexes/<index>/generations/<fp>/metadata/<hex>.json`
  (schema `p8l2-local-metadata-record-v1`), create-only; reference `sha256:<hex>` of the file bytes;
  `LiveEntry.metadataRecord: Option[String]` written only when present; membership digest field
  becomes `<revision> metadataRecord=<ref>` only for such entries. Effective metadata via
  `LocalVectorQuery` and new `readLive`; `readVector` stays raw. Validation, `select` and `verify`
  check each record. `metadataUpdated` counted at commit, last in `asPairs`. Event `metadata-updated`
  after `generation-validated` (PB3 crash seam unchanged).
- PB2: queue field `sendAlone: true` (omitted when false); a multi-unit permanent failure requeues
  units below `maxAttempts` with a non-permanent failure record `provider-permanent-batch`; events
  `batch-failure-isolated`, `unit-requeued-alone`; F3 detail only at the attempt limit;
  `provider-contract-violation` (wrong vector count) is not isolated.
- Switch pre-check in `processIndex` before planning; `blockBeforeEmbedding` records `lastValidation`
  on an existing target and creates nothing. Argument for "never stricter than the post-check":
  single writer, and coverage reads only chunk, key and revision, which are identical in both
  candidates.

## Observed per record-001 row (module tests `P8l2PoliciesSpec`)

All rows match record 001 section 4 exactly, including: PB1 step 2 calls 0, alreadyCurrent 1,
metadataUpdated 1, LIVE_SET_UPDATED; PB2 step 1 calls 4 `[3,1,1,1]`, texts 6, embeddingCalls 6,
vectorsWritten 2, W2 attempts 2 with the plain reason; PB2 steps 2 and 3 calls 0; 3' calls 1 `[1]`;
step 4 calls 1 `[3]`, F3 detail; switch step 2/3 calls 0, no fpB directory; step 4 calls 1 `[3]`,
SELECTED fpB.

## Changed existing assertions (ReviewRepairsSpec)

1. F1(b): `generationsCreated 1, vectorsWritten 1` -> `0, 0`, `embeddingCalls 0`, no fpB generation
   (pre-check).
2. "F2 pinned limitation" -> "PB1 (replaces F2 ...)": alreadyCurrent 1/UNCHANGED/old metadata ->
   alreadyCurrent 0, metadataUpdated 1, LIVE_SET_UPDATED, 0 calls, raw file unchanged, `readLive`
   serves the new value.
3. "F3 pinned decision" -> "PB2 (replaces F3 ...)": calls 1 `[3]`, 3 rejections -> calls 4
   `[3,1,1,1]`, 1 rejection (W2, attempts 2).
4. New "F3 fallback" test (maxAttempts 1).

## Risks reported

1. `runs/<rid>/report.json` gains `"metadataUpdated":0` in each counts object, so the four Runs A-D
   report files cannot equal record 051's hashes; the entry point's `overall:` line gains
   `metadataUpdated=0`. All other state files are expected to be byte-identical (checked by the
   orchestrator replay, record 008).
2. Outcome code change: a switch whose input for a selected chunk was itself rejected now reports
   `incomplete-relative-to-selected` (0 calls) instead of `incomplete` after embedding.
3. Residuals for owner decision: carried-chunk metadata on a switch; no cross-run quarantine (a
   failing text costs at most 2 attempts per new run); no partial commit; real-adapter PB1 vs Phase 7
   P8-12/D-3.
