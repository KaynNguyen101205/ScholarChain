# Record 027: S5 report (storage-engineer, WO-7C-3) and orchestrator verification

## 1. S5 report (condensed by the orchestrator, not verbatim)

**Status:** COMPLETE, received 2026-11-13.
- No tests have run. The test tree cannot compile until T4 adapts `CrossStoreAdversarialSpec`, which
  is the expected state.
- All edits used Edit or Write. No denial occurred.
- `tests/**` was not edited, and `PreWriteGuard.scala` is unchanged.

**Files:**

| Change | Path | Lines added / deleted |
|---|---|---|
| New | `replay/GuardedRun.scala` | — |
| New | `replay/GuardedRunSpec.scala` | — |
| Modified | `CrossStore.scala` | 22 / 2 |
| Modified | `StageHarness.scala` | 58 / 34 |
| Modified | `CrossStorePublisherSpec.scala` | 37 / 8 |
| Modified | `FourStoreReplaySpec.scala` | 11 / 8 |
| Modified | `PublishedRunGateSpec.scala` | 8 / 3 |
| Modified | `STORAGE.md` | 85 / 10 |

**Gates:**
- `scalafmtOnly` on all 7 Scala files: exit 0.
- `storage/compile`: exit 0.
- `storage/Test/compile`: exit 1, with 16 errors, all `[E173]`. Each says
  `private[storage] method publish` cannot be accessed. They are all in `CrossStoreAdversarialSpec`,
  at these positions: 103:31, 112:47, 122:33, 168:25, 177:31, 188:34, 198:47, 202:25, 212:47, 217:31,
  226:25, 228:31, 239:31, 253:31, 261:25, 264:31. No other file failed.

**Production call path:**
1. `GuardedRunCoordinator.execute(entry, stages, attemptToken)`.
2. `validate`, which makes no store call.
3. `RunLedgerStore.create`, then `read`.
4. By ledger state. For PLANNED, LOADING or FAILED:
   1. `createOnly` of the targets item;
   2. `LoadLocks.acquire` over the recorded set;
   3. `PreWriteGuard.check` on the plan built from the `GraphStage` and `VectorStage` objects;
   4. `CrossStorePublisher.publish`, now `private[storage]`, which calls `loadAndVerify` per stage:
      - `GraphStage` calls `NeptuneGraphLoader.load`;
      - `VectorStage` calls `VectorLoader.load`, then reads the vectors back.
   5. `ledger.read`; on PUBLISHED, `LoadLocks.release` over the recorded set.

**Visibility change:**
- `publish` is now `private[storage]`.
- A new `private[storage] completePointer` holds the single pointer write. `publish` uses it, and
  PUBLISHED replay reuses it.
- `isPublished`, `pointerRef` and `pointerBytes` stay public.

**API:**
- `GuardInput`;
- `PlannedStageLoader`;
- `GraphTargetPorts(target, loader, graph)`, which binds the graph target ID to its loader and read
  ports;
- final classes `GraphStage` and `VectorStage`;
- `GuardedRunOutcome`;
- `WriteTally(coordination, stageDispatches, pointerWrites)`;
- `GuardedRunReport`;
- `GuardedRunCoordinator`.

**Rejected before any store call:**
- invalid token or entry;
- stage coverage that is not exactly one per required store;
- a NEPTUNE stage that is not a `GraphStage`, or an S3_VECTORS stage that is not a `VectorStage`;
- any other stage that declares graph or vector input;
- an empty `NotGraphOrVector` reason;
- a `GraphStage` or `VectorStage` bound to different ports or a different zone map, compared by
  reference;
- a bucket mismatch;
- a graph input whose run, window, snapshot, schema or policy differs from the entry;
- no vector parts;
- duplicate indexes;
- a document of another run;
- an invalid lock component;
- no target at all.

**State machine:**
- **PUBLISHED:**
  1. `completePointer`:
     - Created or Unchanged gives Published;
     - Rejected gives NotPublished("conflicts");
     - Failed gives NotPublished("unresolved").
  2. Release over the recorded set.
  3. No acquire, guard or dispatch.
- **ABANDONED:** release only.
- **VALIDATING:**
  1. The recorded set must exist and must equal the declared set.
  2. Acquire it, as held on entry or adopted.
  3. `publish` skips the stages and moves to PUBLISHED with the pointer.
  4. Release.
- **PLANNED, LOADING or FAILED:**
  - A targets conflict gives TargetsRefused.
  - A failed acquisition gives LocksNotAcquired.
  - A guard that does not pass gives GuardStopped. The locks are kept and the ledger is unchanged.
  - Dispatch, then release only after a ledger read confirms PUBLISHED. FAILED keeps the locks.
- A crash propagates with the locks held.

**Target set:**
- Item `RUN#<runId>` / `TARGETS`, with `recordType=run-targets-v1`.
- It holds the sorted lock keys and a `contentHash` over `{runId, resources}`.
- It is written with `createOnly`: the same set gives Unchanged, and a different set is refused.
- `readTargets` validates fully.
- `RunLedger.scala` is unchanged.

**Counts:**
- The coordinator counts, at method entry, coordination writes (table puts and updates), pointer
  writes (publisher `putIfAbsent`) and stage dispatches.
- Stage data writes are counted by spies in the tests.

**Adapted module tests:**
- `StageHarness`:
  - production `graphStage` and `vectorStage` replace the test-only Neptune and vector stages;
  - S3 and DynamoDB stages declare `NotGraphOrVector`;
  - new `execute` and `guarded` helpers.
- `CrossStorePublisherSpec`: all 4 tests go through `execute`, with expectations adapted.
- `FourStoreReplaySpec`: every expected row value is unchanged.
- `PublishedRunGateSpec`: routed through `execute`; pointer recovery adds zero dispatches and one
  pointer write.

**New `GuardedRunSpec` tests:** 12, all through `execute`. Their names are in the agent's report.

**Open design points the agent named (for owner review):**
1. The `run-targets-v1` item.
2. Port binding by reference identity.
3. Runs with no graph or vector target are rejected.
4. Locks are released on PUBLISHED replay even when the pointer conflicts.
5. A LOADING run stopped by the guard cannot be abandoned directly: the ledger allows only
   LOADING → VALIDATING or FAILED.
6. In the T3 same-graph case, B acquires after A publishes, but the guard refuses B's overlapping
   run-owned rows (D-3). So B is shown acquiring and is then abandoned, not published.
7. Vector document windows are not compared with the ledger window.
8. STORAGE.md corrections outside the new section: four now-false "not wired / orchestration
   pending" statements.

## 2. Orchestrator verification

**Working tree:** `git status` shows exactly the eight S5 paths listed above, plus records 025 and
026.

**Hashes:** recorded in `gates/S5/s5-files.sha256`. They match the agent's report.

**Tests:** the orchestrator ran no test, because the test tree cannot compile until T4. The
GuardedRunSpec assertions are **unverified** until the post-T4 run.
