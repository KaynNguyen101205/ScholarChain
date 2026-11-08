# 4K-0 acceptance and N-1 closure (orchestrator record; human order `03`)

**Human acceptance (`03`):** "I accept 4K-0 and close N-1 against K-N1 at the FileSystem.open stream boundary."

## N-1: CLOSED

**Measurement point (K-N1):** the bytes the reader obtains from the stream returned by `FileSystem.open`, counted across all reads. The bound applies per opened stream (`02` §4, review F2).

**Measured byte counts** (`02` §2). The target file is `works/year=2017/part-r-00000`, listed at 2,715 bytes.

| Case | Old reader | Fixed reader | Rows from the refused file |
|---|---|---|---|
| Oversized (2,101,410 bytes on disk) | 2,101,410 delivered | **2,716** delivered, then `FILE_DIGEST_MISMATCH` | **0** |
| One byte longer | 2 rows emitted | **2,716** | **0** |
| One byte shorter | 1 row emitted | 2,714 | **0** |
| Same size, tampered | 1 row emitted | 2,715 | **0** |
| No expected entry | 5,430 | **0** | **0** |
| Exact size, all 35 S2 files | — | exactly the listed bytes; 63,993 in total | accepted |
| S2 and S1 fixtures | — | — | both accepted |

**Qualification of the pre-fix run** (`02` §3, kept as recorded). The test-first run against the unchanged reader ended with 2 passed and 7 failed. It used an **earlier, unpinned draft** of the test file. **One of the 7 failures, case (f), was a test-setup error:** the core contract rejects a byte count of `Long.MaxValue`, so that case was rewritten. The other six failures show the old reader had no bound or emitted rows.

**Gates:**
- `sparkAnalytics/test`: 97/97.
- `sbt check`, run alone: exit 0, 0 FAILED. 1 known test canceled (the permission test).
- code-reviewer: APPROVE.
- Handoff package: `e2a9ca97002c9892bf9ede3086892e0e68f0f18e565da0688b58663a08b869d9`.

**N-1 no longer blocks Phase 6 or the 100k run.**

## 100k prerequisites carried forward (`02` §5)

| Item | Owner | Status |
|---|---|---|
| R-4J-A-1, driver side: J09's in-memory sort | hadoop-engineer (spark-engineer consulted) | OPEN |
| R-4J-A-1, gate side: `openGraphExport`'s sort | hadoop-engineer | OPEN; REQUIRES FUTURE DESIGN |
| F-6: `framedLines` holds one file in memory, now bounded by the listed bytes + 1; the manifest is unsigned | spark-engineer | OPEN |
| The 100k scalability decision | human | OPEN |
| Access to the dataset cache | human | not granted |
| The common trigger for re-evaluating H-C items | the owners named in `phase-4j/36` | in force |
