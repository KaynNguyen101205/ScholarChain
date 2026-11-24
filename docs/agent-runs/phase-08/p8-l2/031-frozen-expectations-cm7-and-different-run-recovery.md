# Record 031: frozen expectations for CM-7 and the different-run recovery observation (CM-8)

Author: orchestrator, 2026-11-13. Written **before** any new test, from the documented local contract and
the code it cites. No implementation change is planned. If an observation contradicts the documented
rule, the finding goes to storage-engineer and no expectation is adjusted to fit (record 029 item 1).
Records 001, 016 and 023 are unchanged. The CM-6c exception (record 023 s2 rule 3) is preserved
unchanged.

## Documented contract relied on

| Rule | Source |
|---|---|
| A reconciled record keeps the target's identity and model keys and takes the selected generation's source-document keys. Its metadata `runId` is the reconciling run. Its provenance is the selected generation's provenance, whole. | `EmbeddingIngestion.scala:719-731`; `EMBEDDING-LOCAL.md` ~712-726; record 023 s2 |
| If the digests are equal, nothing is written and the target's own effective record is served. | `EmbeddingIngestion.scala:784-787`; `EMBEDDING-LOCAL.md` ~722-725 |
| A non-selected target is never `UNCHANGED`. It is validated and committed, and the commit records `GenerationManifest.of(gid, rid, entries)` for the committing run. | `EmbeddingIngestion.scala:1286-1290, 1314, 1318` |
| `select(gid, rid, …)` records the selecting run in `SelectionPointer(generationId, selectedByRunId)`. | `LocalGenerationStore.scala:132, ~301` |
| "A later run selects exactly its own candidate membership." Carried chunks are taken from the target's committed live set. | `EMBEDDING-LOCAL.md` ~420-421, ~373-378 |

## CM-7 (reconciliation with differing producer runs)

Fixture: index X, fpA and fpB. Provenance versions are equal on both sides (for example `render-v1`).
Producer runs are Ra for A's R2 and Rb for B's R2, with Ra ≠ Rb.

| Step | Input | Expected |
|---|---|---|
| 1 | run c7-1, fpA: {R1, R2 sp=p0, producer Ra} | SELECTED A |
| 2 | run c7-2, fpB: {R1, R2 sp=p0, producer Rb} | SELECTED B |
| 3 | run c7-3, fpB: {R1, R2 sp=p1, producer Rb} | PB1 update in B; 0 calls; B serves p1 |
| 4 | run c7-4, fpA: {R1}; R2 is carried | See the list below |

Step 4 expected results:
- **Outcome:**
  - SELECTED A, exit 0, **0 provider calls**, `embeddingCalls` 0, `vectorsWritten` 0;
  - `metadataUpdated` 1 and one `carried-metadata-reconciled` event.
- **Served R2 metadata:**
  - `sourcePointer` = p1;
  - every source-document key equals B's effective record;
  - identity keys equal A's;
  - model keys (`modelId`, `modelVersion`, `fingerprintId`, policies) equal fpA's;
  - metadata `runId` = **c7-4**.
- **Served provenance:**
  - equals B's effective provenance in every field, so `runId` = **Rb**;
  - versions equal on both sides.
- **Files:**
  - vector key unchanged;
  - A's R2 vector file bytes unchanged;
  - B's files unchanged;
  - exactly one new file outside the per-run files (A's metadata record).

## CM-8 (interruption after the reconciled commit, then recovery by a DIFFERENT run)

Steps 1-3 are the same as CM-7.

**Step 4: run c8-4, fpA {R1}, interrupted** after `store.commit` and before `select`. Use the existing
`generation-validated` event-clock seam, as in `Pb3CommitSelectCrashSpec` and the module test
"interrupted reconciling switch". Expected after the interruption:
- `selected.json` unchanged (B; `selectedByRunId` = the run that last selected B);
- A's manifest `committedByRunId` = c8-4;
- A's live R2 entry references a record R whose metadata `runId` is c8-4, `sourcePointer` is p1 and
  provenance is B's (Rb).

**Step 5: run c8-5, a different run ID, fpA {R1}.** Expected under the documented contract:

| Item | Expected | Attribution kind |
|---|---|---|
| Outcome | SELECTED A, exit 0, 0 calls, `metadataUpdated` 0, no `carried-metadata-reconciled` event | — |
| Served R2 metadata and provenance | exactly record R: `sourcePointer` p1, fpA model keys, metadata `runId` **c8-4**, provenance B's (Rb) | **record writer** = c8-4 (the interrupted run) |
| A's live R2 entry | unchanged reference to R; no new metadata record file | — |
| `selected.json` | generation A, `selectedByRunId` = **c8-5** | **selection** = c8-5 |
| A's manifest `committedByRunId` | **c8-5** (the re-commit) | **commit** = c8-5 |

This observation sets no requirement that a served record must claim the promoting run. Test-engineer
reports what is observed, field by field, and whether it matches this table. Any difference goes to
storage-engineer as a contract question. It is not fixed in the test.

## Deferred (D-2, D-4; not decided here)

The following remain deferred:
- which run a served record should claim (writer, committer or selector);
- whether the serving set may span writer runs;
- any `loadRunId`/`producerRunId` vocabulary;
- run gating before top K.
