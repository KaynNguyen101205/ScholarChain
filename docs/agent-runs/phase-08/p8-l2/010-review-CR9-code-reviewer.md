# Record 010: review P8-CR9 (code-reviewer), verdict APPROVE

Received 2026-11-13. Read-only review of the snapshot in record 009 (`gates/CR9-input/`, SHA-256
`eb8a9887...3058`). Condensed by the orchestrator; findings are quoted in substance with the
reviewer's file:line evidence.

**Verdict: APPROVE.** No correctness, data-loss, attempt-bound or validation-bypass defect.

## Answers (summary)

1. PB1: the metadata-only path never calls `writeVector`; records are create-only
   (`writeMetadataRecord`); `readLive`/`effective`, `validateLiveSet`, `select` and `verify` check the
   record hash, key, chunk, revision and fingerprint; the membership digest covers the reference; the
   reference is restricted to 64 lowercase hex (`MetadataRecords.scala:58-65`). `MetadataComparison.digest`
   removes metadata `runId` and provenance `runId` (`MetadataRecords.scala:112-120`); Run B in record 008
   confirms. Byte compatibility as in record 008 (only `report.json` differs, stated).
2. PB2: attempt counted and persisted on entry to `IN_PROGRESS`; loop bounded (`runnable` requires
   `attempts < maxAttempts`); single-unit permanent failure never resent (kept by `queue.get`,
   `!base.runnable`); `sendAlone` survives `requeueStale`; rejection fields correct; commit blocked
   `incomplete`.
3. Pre-check: same chunk/key/revision candidate as the post-check; `targetLive` equals the commit's
   `prev`; never stricter; writes only per-run files and `lastValidation` on an existing target (as L1);
   PB3 seam and PB5 rule unchanged.
4. Tests assert every record-001 row; no tautologies; changed assertions exactly those in records
   006/007 (F1(b) tightening declared in 007).
5. Documentation matches apart from F1-F3; no real-provider or AWS claims.
6. Ownership confined to storage, `tests/adversarial/embedding/**` and records; no binding file in the
   diff.

## Findings (all LOW, documentation only, owner `storage-engineer`)

- **F1** `EMBEDDING-LOCAL.md:251-253`, `:585` say a permanently failing text costs "at most two
  attempts per new run". With `maxAttempts` 3, transient then permanent shared failure then alone
  failure gives 3. The bound is `maxAttempts` per run.
- **F2** `EMBEDDING-LOCAL.md:496-497` "An entry whose vector or record cannot be read is skipped" is
  inaccurate: a corrupt vector file throws through `readVector`/`LocalFiles.readJson` and
  `LocalVectorQuery.query` has no catch (same as L1). Only missing vectors and bad records are skipped.
- **F3** `:447-448` says `metadataUpdated` is last in every counts object, but the `run-finished` event
  appends `exitCode` after it (`EmbeddingIngestion.scala:429`). `:505-507` says "No promotion blocker of
  the local seam remains open" before human acceptance, while record 001 section 6 decisions 1-4 are
  open; should read "resolved locally, pending acceptance".

## INFO (non-blocking)

1. No `sbt check` evidence existed at review time (the check was running; see record 012).
2. No test interrupts a run after W2 failed alone while other `sendAlone` units are pending (same code
   path as the replay; low risk).
3. `metadataRecord` parsed leniently (`LocalFiles.optStr`, `LocalGenerationStore.scala:376`): a
   non-string is treated as absent on the query path; `select`/`verify` catch it via the digest.
4. A superseded metadata record reference is kept nowhere (no retired entry for metadata).
5. A metadata-only unit in a blocked commit is counted in neither `alreadyCurrent` nor
   `metadataUpdated`; a replay reports `alreadyCurrent` where the first invocation reported
   `metadataUpdated` (documented).
6. Up to three full vector reads per unit per invocation.
7. The `incomplete` -> `incomplete-relative-to-selected` code change for a switch with a rejected input
   for a selected chunk is disclosed (record 007) but not pinned by a test.
8. Pre-existing L1 gap, slightly more reachable: a unit interrupted on its last allowed attempt resumes
   `PENDING` at the limit and blocks the index with no rejection entry.
