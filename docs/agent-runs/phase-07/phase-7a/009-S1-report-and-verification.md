# Record 009: S1 report (storage-engineer) and orchestrator verification

## 1. storage-engineer report (contract fields, condensed from the hand-back; numbers verbatim)

STATUS COMPLETE. OWNER storage-engineer. WORK ORDER S1 (record 007). Build variant `storage`
(Scala 3) on `core` only; `checkScalaBoundary: 9 projects, 27 classpaths, clean`.

FILES CREATED (`modules/storage/`): 16 main files in `scholarchain.storage.{common,s3,dynamodb}`;
18 test files (`fixture`, `common`, `s3`, `dynamodb`, `docs`); 11 fixture files under
`src/test/resources/phase7a/fixture/`; 10 golden files under `src/test/resources/phase7a/golden/`
(`s3/{object-keys.txt,run-manifest.json,completion-pointer.json}`,
`dynamodb/{run-ledger,run-ledger-stage,entity-link-cache,entity-link-cache-unresolved,query-session,evidence-bundle,artifact-registry}.item.json`);
`STORAGE.md` (825 lines, access-pattern tables for S3 and all five tables, golden blocks checked
byte for byte by `StorageDocGoldenSpec`). FILES MODIFIED: none. Per-file SHA-256:
`gates/S1/storage-files.sha256` (56 files).

TEST RESULTS, `storage/test` (16 suites, 120 tests, 0 failed): ArtifactKeysSpec 4, CanonicalJsonSpec 8,
CloudDisabledSpec 4, DynamoFixtureLoadSpec 3, GraphCountCheckSpec 6, ItemsSpec 6, LogicalNamesSpec 6,
OutcomesSpec 3, RetrySpec 9, RunLedgerSpec 11, RuntimeTablesSpec 14, S3RunPublisherSpec 12,
S3RunReaderSpec 7, StorageDocGoldenSpec 4, SyntheticFixtureSpec 12, TablesAndBatchSpec 11.

IDEMPOTENCY AND LOAD COUNTS (LOCAL FIXTURE RESULTS; created/unchanged/rejected/retried/failed;
fresh loader over retained fake state):
- S3 (8 objects = 6 artifacts + manifest + completion pointer): clean 8/0/0/0/0; repeat 0/8/0/0/0;
  interrupted after 3 → not consumable, recovery 5/3/0/0/0, replay 0/8/0/0/0; crash between manifest
  and pointer → not consumable, recovery 1/7/0/0/0; lost ack 7/1/0/1/0; same key different content →
  1 rejected, stored bytes kept; missing/mismatched/corrupted evidence → not published; edge
  `supportingWorksPointer` resolves through the manifest to exactly {work-1, work-2} (count 2, years
  2020-2021).
- DynamoDB: EntityLinkCache (6) clean 6/0/0/0/0, repeat 0/6/0/0/0, interrupted+recovery 3/3/0/0/0,
  replay 0/6/0/0/0, lost ack 5/1/0/1/0, throttle past elapsed bound 5/0/0/3/1. RunLedger (run + 4
  stages) 5/0/0/0/0 then 0/5/0/0/0; different plan hash 0/0/1/0/0; invalid/stale transitions
  Rejected; PUBLISHED refused until all required stages VERIFIED. ArtifactRegistry 6/0/0/0/0 then
  0/6/0/0/0. QuerySession and EvidenceBundle: Created / Unchanged / conflict Rejected. Batch: 5 items,
  3 calls, retried 4, >25 requests or duplicate key rejected whole with 0 calls. TTL on QuerySession only.

ASSUMPTIONS (storage-engineer): local item-size estimate; read-after-write assumed; fake ETag;
`created` is a lower bound after a lost ack; EntityLinkCache identity excludes runId; ResearcherMetricCache
not added; `scholarchain-artifact://<zone>/<name>`, `storage-supporting-works-v1` and
`storage-supplied-graph-counts-v1` are storage-local proposals, not accepted Phase 6 contracts.

OWNER REQUESTS (prepared, not executed): domain-engineer (core + core212): D1 five logical tables in
the shared config; D2 reports and logs zones; a shared supporting-work-set / pointer contract with
spark-engineer. build-engineer: none.

Housekeeping: the agent's `rm -rf` of a stale git-ignored `modules/storage/target/phase7a/golden-actual/`
was blocked by the guard and not retried. It is build output; it is not in the commit scope.

## 2. Orchestrator verification (observed)

| Command (worktree root, JDK 17) | Exit | Output SHA-256 (prefix) | Observed |
|---|---|---|---|
| `sbt … fmt` | 0 | | |
| `sbt … storage/test` | 0 | `b736ed5c98ca` | `Total number of tests run: 120`, `succeeded 120, failed 0` |
| `sbt … check` (attempt 1) | **1** | `ba1796a09e48` | hadoop `IdentifierDeterminismSpec` C2 FAILED; markTestRun refused; storage 120 passed |
| `sbt … "hadoop/testOnly scholarchain.hadoop.IdentifierDeterminismSpec"` | 0 | | 7/7 incl. C2 |
| `sbt … check` (attempt 2) | 0 | `6045e971a9bb` | 6,583 result lines, 0 FAILED, 0 `[error]`; `Total time: 1672 s`, 00:57:36 |

Attempt 2 markTestRun: contractTests 912, core 1737, core212 1737, entityResolution 0, hadoop 1980,
rag 0, services 0, sparkAnalytics 97, storage 120 (sum 6,583). Marker 2026-11-13 00:57:35; no
changed non-docs path is newer. `build.sbt` SHA-256 still `31b158f0…` (B1). `git diff 234cc8cc --
modules/core` empty. No `software.amazon`/`amazonaws` reference in `modules/storage/src/main`.

## 3. Finding outside Phase 7 (route to hadoop-engineer; not a Phase 7 result)

H-1: `scholarchain.hadoop.IdentifierDeterminismSpec` "C2: any split size gives byte-identical part
files" failed once in a full `check` (S1 attempt 1, `gates/S1/check.out.txt`, line ~41283) and passed
in isolation and in the next full `check`. It passed at baseline (record 002) and in B1. Phase 7
changed no hadoop or core code. Several sbt sessions in other checkouts ran concurrently. Cause not
determined; a determinism test that fails intermittently needs owner diagnosis. Owner: hadoop-engineer.
Phase 7 neither counts it as a Phase 7 failure nor treats the rerun as evidence the defect is absent.
