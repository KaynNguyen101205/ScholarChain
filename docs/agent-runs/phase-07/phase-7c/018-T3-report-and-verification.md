# Record 018: T3 report (test-engineer, WO-7C-2) and orchestrator verification

## 1. T3 report (condensed by the orchestrator, not verbatim)

**Status and scope:**
- STATUS: COMPLETE, received 2026-11-13.
- File created: `PreWriteGuardAdversarialSpec.scala` (1,251 lines).
- All edits used Write or Edit. No denial occurred.
- Independence: the agent did not open `PreWriteGuardSpec.scala` or record 017. Its tests come from
  record 016 §1 and §4, the public API, the STORAGE.md section and the fakes.

**Runs:**
1. Compile error in the agent's own test.
2. 28/31. All 3 failures were the agent's own test mistakes:
   - two assertions counted reads made after the write step;
   - one test assumed the wrong row order.
3. 31/31.

Then `storage/Test/scalafmtCheckAll` passed, and `storage/test` passed 513/513 in 42 suites. The
pre-T3 total was 482 tests in 41 suites.

**Instrumentation:**
- Spies log at method entry, covering 7 mutator operations and every read.
- Seeding goes through the raw fakes, and `drive` asserts that the log is empty before the guard
  runs.
- Scripted layers inject stored elements the fake loader cannot produce, plus failures.
- The driver adds a STEP marker only on Passed. The write step runs the real loaders, plus one
  `putItem` and one `batchPut`, so the spies are shown to observe writes.
- The zero-write check covers every mutator operation and the fake counters.

**Tests mapped:**
- **T1 (1 test):** a foreign topicId key in batch 2 of [100, 50], giving Refused with one
  FOREIGN_OWNERSHIP finding.
- **T2 (3 tests):**
  - a later `getVectors` failure, for all 4 classes;
  - a graph node read failure after earlier reads succeeded;
  - a graph relationship read failure after the node reads succeeded.
- **T3 (12 tests):**
  - foreign node ownership, including from a real load by another run;
  - foreign relationship ownership;
  - missing ownership;
  - malformed ownership, in 6 variants;
  - same-run identical replay passes;
  - same-run content differs, in 5 cases;
  - an identical shared DatasetSnapshot;
  - a changed DatasetSnapshot, in 5 variants;
  - unknown stored and unknown planned classifications;
  - a collision after an earlier absent ID.
- **T4 (14 tests):**
  - an absent index;
  - an absent first index does not hide a later collision;
  - a compatible index;
  - incompatible definitions (dimension, metric, key order);
  - model mismatch at the binding, from a real load of another model, and at record level;
  - every failure class on `getIndex`, on `getVectors` and on the binding read;
  - missing or malformed vector ownership;
  - a same-run content conflict;
  - an unrequested record;
  - an invalid plan makes no read.
  - `assertR81Order` checks that `getIndex` comes before `getVectors` for each index, in plan order,
    with at most 100 keys per batch, and that the batches cover exactly the planned keys.
- **T5 (1 test):** the clean mixed plan reaches STEP once, and the last guard call is the final
  `getVectors` batch.

**Traces (as reported):**
- **T1:** node×3, relationship×2, getIndex profile, binding get, getIndex topic, binding get,
  getVectors topic [100], getVectors topic [50]. Refused, with no STEP and no write.
- **T2:** the same sequence each time, giving ReadFailed with no STEP and no write:
  - the failing second batch is recorded at entry;
  - or the third node read fails, and vector reads continue because the guard collects every reason;
  - or a relationship read fails.
- **T5:** the same 10 reads, then STEP, then writes:
  - S3 CSVs and manifest, Neptune `startLoad`, binding, `createIndex`, text, `putVectors`;
  - plus `ddb.putItem` and `ddb.batchPut`.

**Residual risks the agent stated:**
- Evidence is fake-only.
- A planned unknown classification is tested only through the public helper functions, because
  `NeptuneLoadInput` cannot build a pending class.
- The graph fixture covers works only: DatasetSnapshot, Work, DERIVED_FROM. Researcher,
  AuthorMention, TextChunk, AUTHORED, RESOLVES_TO, COAUTHORED_WITH and SUPPORTED_BY are not exercised
  end to end by T3. The S3 module tests cover a full graph of 14 nodes and 17 relationships
  (record 017).
- Production orchestration is pending.
- The check is check-then-act, and locks are not wired.

## 2. Orchestrator verification

**Working tree:** the scope is the S3 paths plus the one T3 path. The S3 hashes are unchanged since
record 017.

**Hashes**, in `gates/T3/t3-files.sha256`: `PreWriteGuardAdversarialSpec.scala` is
`a39f294093a8df65a4bb2c1c0500185da9f6ac2431fee70f16aa9c12b968ce75`.

**Orchestrator rerun:**
- Command: both format checks, then `storage/testOnly` on `PreWriteGuardSpec` and
  `PreWriteGuardAdversarialSpec`.
- Exit 0. 56 run, 56 succeeded (25 + 31). See `gates/T3/testOnly.log`.
