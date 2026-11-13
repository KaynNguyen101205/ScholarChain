# Record 018: Phase 7 -> Phase 8 successor handoff (`9dd4f11`, local Phase 7B)

Author: orchestrator, 2026-11-13. This record succeeds record 004 and does not replace it; record 004
stays unchanged and pinned to `e0fb89f`. The inspection was read-only, through the shared object store
(`git show`, `git ls-tree`, `git rev-parse`, `git diff --stat` between commits). No branch was switched,
and nothing was written to the Phase 7 worktree.

This record does not approve D-1..D-6 and does not claim real integration.

**Scope note.** The table in section 4 lists only what each proposal would mean for the Phase 8 seam.
It is **not** the separate read-only D-1..D-6 consultation. That consultation (with its requested trace
and six-row table) was not performed in this order and is not claimed.

## 1. Revision

| Item | Value |
|---|---|
| Commit | `9dd4f11ae5c3eaf6f1abf4079a59b4717c205114`, "phase-07 storage-engineer: harden local storage recovery and validation" |
| Parent | `e0fb89f71a22ee55f487a171bea2d64b4f332aff`, the record-004 revision |
| Tree | `0ef9c5e3a91356b879c1de326d93f7a566cb9a30` |
| Status at that commit | Records 034 and 035 accept LOCAL Phase 7B with a recorded one-time process exception (PD-7B-4). D-1..D-6 PENDING. Full Phase 7 OPEN. Not merged or pushed. Quoted, not re-verified. |

## 2. Files read

| Path at `9dd4f11` | Git blob | SHA-256 |
|---|---|---|
| `docs/agent-runs/phase-07/phase-7b/028-decision-proposals-revision-6.md` | `0fec74f543eacb6c5f6fd06e9c849ce20d7e4ceb` | `79211d18f1a216808b207cbe9c8d6d2ae694a81fd120734502660861dbe5ba55` |
| `modules/storage/HANDOFFS.md` | `cd0811602c2f111d7951c2e239856b44849198c0` | `2ec219b0c6c00f5567edbd397e4757f750db269c7da695edfc6b37b6252b1bd6` |
| `modules/storage/UPSTREAM-VALIDATION.md` (new in 7B) | `fe1896df143af90bffa925009ed577a77b4853e4` | `f95f965d5483a1a921286a5a5a308e7065fb93927c0dc686eaf23883732b488c` |
| `modules/storage/STORAGE.md` | `dab60df6cec6cb554e412114ce7f61c6c0f0efee` | `aea438e43ccd591af762e0a304a53c05ec21ac03df438efe0c0fcdeb6884282b` |

Each can be re-verified offline, for example:
`git show 9dd4f11:modules/storage/HANDOFFS.md | sha256sum`.

## 3. Interface changes relevant to Phase 8 between `e0fb89f` and `9dd4f11`

| Area | Result |
|---|---|
| `scholarchain.storage.vectors` (5 files) | **Unchanged.** All five blobs are identical to record 004: `VectorStore.scala` `b94e3cd3`, `VectorIndex.scala` `2608cb5f`, `VectorLoader.scala` `4c6a7f74`, `VectorMetadata.scala` `07d79a26`, `VectorFilter.scala` `b7c07ca4`. Symbols, `storage-vector-metadata-v1`, `storage-vector-index-binding-v1`, key format and limits are as in record 004 section 2. |
| `scholarchain.storage.s3`, `dynamodb.RunLedger`, `common` | **Unchanged** (`git diff --stat` empty). |
| `dynamodb.RuntimeTables` | +50 lines: `QuerySessionStore.minimumTtlSeconds`/`ttlProblem` (N4). Runtime sessions, not vectors. |
| `neptune.BulkLoad` | N3 held job-ID re-read. Not a Phase 8 interface. |
| `HANDOFFS.md` | +26 lines, "Phase 7B notes (order S1)": N2 `producerRunId`, N3, N4, and a pointer to `UPSTREAM-VALIDATION.md`. Rows P8-1..P8-12 are unchanged. |
| `UPSTREAM-VALIDATION.md` (new) | Section 3, "Vector input (Phase 8 producer)": entry points (`VectorDocument`, `VectorKeys.key`, `VectorLoader.record`/`load`, `MetadataSchema`, `VectorFilters`, `VectorChecks`, core `VectorIndexes` slots). It also has a malformed-input table, where each row is marked READY NOW (a record-003 limit) or NEEDS ACCEPTED PHASE 8 CONTRACT, and every row is subject to PENDING D-6. `VectorIndexKind` labels are declared storage-local, not physical index names. |
| `build.sbt` | Unchanged. |

**Conclusion.** No Phase 8-facing storage interface changed. The changes are documentation and
proposals that concern the Phase 8 seam.

## 4. Phase 8 impact of the revision-6 proposals (read-only notes; not the consultation)

| Proposal (revision 6) | What it would mean for the P8 local seam (P8-L1/L2) |
|---|---|
| D-1 lineage | Item 6 proposes a check that every `VectorDocument.runId` equals the stage run. The P8 seam has no stage-run concept. No local change. |
| D-2 run vocabulary | No bare `runId`: `loadRunId` plus `producerRunId`. The P8 metadata `runId` and the P8-L2 metadata-record `runId` are bare. The P8-L2 PB1 comparison excludes both run fields. P8 does not adopt the vocabulary (record 015: do not invent it). |
| D-3 re-run policy, Option A | Single-run ownership of every vector. The pre-staging guard refuses a run when a stored vector carries another run's `runId`. A new model needs a new physical index version. The P8-L2 PB1 update and carried-metadata reconciliation write new metadata attributed to a new run, which the real form would conflict with. Deferred (record 015 disposition 4). |
| D-4 serving-run filter | `loadRunId` filterable before index creation, plus a serving pointer. The P8 seam has a per-index `selected.json` pointer, but no run filter. Must be settled before any real index. |
| D-5 bucket mode | No P8 impact locally. |
| D-6 canonical adapter | `scholarchain.storage.vectors` stays the single implementation. Phase 8 calls it and adds no second validator. Merge order: Phase 7 first. The P8 seam (`scholarchain.storage.embedding`) has its own key policy (`chk1`), metadata vocabulary and validation, so it must be reduced or adapted at merge. Same as record 004 section 3. |

## 5. Unresolved producer decisions

Unchanged from record 004 section 4, with record 028 revision 6 as the current proposal text: D-1..D-6
PENDING, and P8-1..P8-12 not accepted. Two new open gaps are noted in revision 6:
- `VectorIndexKind.logicalName` is fixed at `-v1`;
- nothing records which index version serves which run.
