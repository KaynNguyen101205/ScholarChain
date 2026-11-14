# Record 033: WO-7C-3 acceptance package (orchestrator)

**Status:** not accepted, not staged, not committed.
- Baseline: `aae84ab8ee287823b47f199c5adfccd0c8598e26`.
- Authorizations: record 025 §1 and record 026 §1.

## 1. Entry point and call path

**Before this change:** the whole-run entry point was the public
`CrossStorePublisher.publish(entry, loaders)` (`CrossStore.scala`). Graph and vector stages existed
only in tests (record 025 §3).

**Now:** the production entry point is **`GuardedRunCoordinator.execute(entry, stages, attemptToken)`**
in `replay/GuardedRun.scala`. Fresh loads and resumes use the same call.

1. `validate`. No store call is made. Missing, mismatched or ambiguous declarations are rejected
   here.
2. `RunLedgerStore.create`, then `read`.
3. What happens next depends on the ledger state.

| Ledger state | Path |
|---|---|
| PLANNED, LOADING or FAILED | 1. TARGETS item written create-only, or compared if it exists.<br>2. `LoadLocks.acquire` over the full recorded set.<br>3. `PreWriteGuard.check`, using the plan built from the same `GraphStage` and `VectorStage` objects.<br>4. `CrossStorePublisher.publish`, now `private[storage]`, which calls `StageLoader.loadAndVerify` per non-VERIFIED stage in S3, NEPTUNE, S3_VECTORS, DYNAMODB order. `GraphStage` calls `NeptuneGraphLoader.load`; `VectorStage` calls `VectorLoader.load` and then reads back.<br>5. `ledger.read`. On PUBLISHED, `LoadLocks.release` over the recorded set. |
| PUBLISHED | `completePointer` (create-only). Then residual release. No acquire, guard or dispatch. |
| ABANDONED | Release over the recorded set only. |
| VALIDATING | The recorded set must match. Ownership is confirmed by acquire (held on entry or adopted). `publish` dispatches nothing and moves the run to PUBLISHED, then writes the pointer and releases. |

**Exercised in tests:** every whole-run test in both the module and adversarial suites goes through
`execute`, using the production `GraphStage` and `VectorStage` over fake ports.

## 2. Changed paths and hashes

These are the reviewed and tested hashes: `gates/check-7c3/pre-check.sha256`, which equals
`gates/S6/s6-files.sha256`.

| Path | Owner | Change | SHA-256 |
|---|---|---|---|
| `modules/storage/src/main/scala/scholarchain/storage/replay/GuardedRun.scala` | storage-engineer | new | `f294c2ed59ea7d9dcad7d559c438ec04e69276f81123ab8b8772699b904903d0` |
| `modules/storage/src/main/scala/scholarchain/storage/replay/CrossStore.scala` | storage-engineer | modified: `publish` made `private[storage]`; `completePointer` added | `f31d1b95838c13892cebad0eb07c299ea95cc15af3c0330f2ed475f010ff81cb` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/GuardedRunSpec.scala` | storage-engineer | new | `a776a71af4db41c76b89cccb1a36cd27d300c5bc043e0f7c45b2dc8c9c7033f8` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/StageHarness.scala` | storage-engineer | adapted | `a167c6d13673da6f2b4946f74dc810b632dd48fa7d8f131edc1e0e2e2b406992` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/CrossStorePublisherSpec.scala` | storage-engineer | adapted | `c4fdfe3199ad20a8f31389df11c84aa686423ab0215624023e051c1b77ad6b77` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/FourStoreReplaySpec.scala` | storage-engineer | adapted | `516260f358758fea3a98e9f5b4677046ab9eae9f11ae3511c84897a7bb747b38` |
| `modules/storage/src/test/scala/scholarchain/storage/replay/PublishedRunGateSpec.scala` | storage-engineer | adapted | `8bf53dcb67333330d1bb9bbcb73ef98d1615dfd9783c81dbb4d3930784bd8b6d` |
| `modules/storage/STORAGE.md` | storage-engineer | new "Guarded run" section, plus corrections | `a43648ca68bb869c6e3a8f9aa1e425188bb301a3c11e6d033ef9f4383fe36dc5` |
| `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/GuardedRunAdversarialSpec.scala` | test-engineer | new | `0ead0024d3d37dfe9f2d8327a21c3caf289c6710eab1d4545d537920294c578e` |
| `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/CrossStoreAdversarialSpec.scala` | test-engineer | adapted to `execute` | `5c5f2be48adcaa240cc9fad033e4fbdd81a04158dccdd2ffa5f56b1cf7102627` |
| `docs/agent-runs/phase-07/phase-7c/025`-`033`, `gates/S5`, `gates/T4`, `gates/S6`, `gates/check-7c3` | orchestrator | evidence | — |

**Unchanged:**
- `PreWriteGuard.scala`;
- `LoadLocks.scala`;
- `RunLedger.scala`;
- every other source file;
- `HANDOFFS.md`;
- `build.sbt` and `project/`;
- `core` and `core212`.

## 3. Ordered traces and the three write counts

The traces come from the adversarial suite and are printed in `gates/check-7c3/check.log` from line
948.
- **Counting:** counted at method entry.
  - **A:** ledger, stage-status, TARGETS and lock writes.
  - **B:** stage data writes: S3 staging, Neptune, vectors and the DynamoDB stage.
  - **C:** per-run pointer writes.
- **Ledger puts:** every `execute` re-attempts 5 create-only ledger puts, and they count as A.

**T1: late collision and late read failure.** Each case is shown with its outcome and its A/B/C
counts.
- **T1a:** a collision in vector batch 2. Trace: `[A]` ledger put ×5, `[A]` TARGETS, then 2 × (lock
  put + compare-and-set update), then graph.node ×3, graph.relationship ×2, getIndex, binding get,
  getVectors ×2 (100, then 50). The foreign key 120 is in batch 2.
  - Outcome: GuardStopped, one FOREIGN_OWNERSHIP finding.
  - Counts: **A=10, B=0, C=0**. Stage dispatches: 0.
  - The locks are kept, and the ledger stays PLANNED.
- **T1b:** a read failure in batch 2. Same trace.
  - Outcome: ReadFailed.
  - Counts: **A=10, B=0, C=0**. Dispatches: 0.
- **T1c:** a graph relationship read fails after the node lookups succeeded.
  - Outcome: ReadFailed.
  - Counts: **A=10, B=0, C=0**. Dispatches: 0.
- In all three cases, no write of any group occurs after the first guard read.

**T2: a valid run with 3 locks.**
1. `[A]` ledger ×5, TARGETS, then 3 × (lock put + update). At the first guard read, the raw lock
   items all show holder a-1.
2. Guard reads: graph ×5, then per index getIndex and binding get. The **final guard read** is the
   last binding get.
3. `publish` re-attempts the ledger creates, then PLANNED→LOADING, then S3 stage→LOADING.
4. **First loader mutation:** `[B] s3.putIfAbsent adv-curated/…`, which is S3 staging.
5. Then the manifest, `_COMPLETE.json`, Neptune files and `startLoad`, the vector binding,
   `createIndex`, text and `putVectors`, and the DynamoDB stage items.
6. Then VALIDATING, PUBLISHED, `[C] _PUBLISHED.json`, and 3 lock releases.
- Counts: **A=35, B=25, C=1**. Stage dispatches: 4.
- Outcome: Published. Every lock ends FREE.

**T3: overlap and recovery.**
- **Run A, token a-1:** acquires, the guard passes, then the vector put fails permanently. The run is
  FAILED with its locks held. Counts: **A=25, B=17, C=0**.
- **Run B while A is FAILED:**
  - (i) same graph, different indexes: Refused at the shared graph lock. Counts: **A=6, B=0, C=0**.
  - (ii) different graphs, one shared index: B's own graph lock is taken, then the shared index is
    Refused and B's graph lock is rolled back. Counts: **A=9, B=0, C=0**.
  - In both cases there is no guard read, and B stays PLANNED.
- **A resumed with fresh token a-2:**
  - TARGETS is Unchanged, and both locks are Adopted from a-1.
  - The **guard reruns before any further data write**.
  - S3 and NEPTUNE are skipped as VERIFIED. S3_VECTORS and DYNAMODB load.
  - Then PUBLISHED, the pointer, and release. Counts: **A=24, B=10, C=1**.
- **B, token b-2:** acquires the shared resource, the guard passes, and B publishes. Counts:
  **31/17/1** for (i) and **30/19/1** for (ii).
- **ABANDONED:** after a raw FAILED→ABANDONED transition, A's replay only releases its locks. Counts:
  **A=7, B=0, C=0**. B then proceeds.
- **Terminal replay of a PUBLISHED run with residual locks:** pointer Unchanged, 2 releases, and no
  acquire, guard, dispatch or graph or vector read. Counts: **A=7, B=0, C=1**. A second replay finds
  the locks AlreadyFree: **A=5, B=0, C=1**.
- **A writing stage with missing or mismatched guard input:** 14 cases, each Rejected with zero calls
  of any kind: **A=0, B=0, C=0**.
- **Resume with a changed target set:** TargetsRefused. Counts: **A=6, B=0, C=0**. No lock write.

**Crash after PUBLISHED, before the pointer:**

| Case | Outcome | A / B / C | Notes |
|---|---|---|---|
| Missing pointer | Created, then 2 releases | 7 / 0 / 1 | Zero dispatches. The publication gate opens. |
| Matching existing pointer | Unchanged | 5 / 0 / 1 | |
| Conflicting existing pointer | NotPublished("publication pointer conflicts") | 7 / 0 / 1 | The forged bytes are kept and the gate stays closed. |
| Unresolved write outcome | NotPublished("outcome unresolved") | 7 / 0 / 4 | 4 attempts at the retry bound. |

## 4. Test results

| Gate | Result |
|---|---|
| S5 compile | Main compiles. The test tree had 16 expected E173 errors, all in `CrossStoreAdversarialSpec`. |
| T4 | `CrossStoreAdversarialSpec` 12 and `GuardedRunAdversarialSpec` 14: 26/26. The agent reported `storage/test` at 543/543. |
| Orchestrator focused rerun | 78/78 across 7 suites: GuardedRunSpec 12, CrossStorePublisherSpec 4, FourStoreReplaySpec 6, PublishedRunGateSpec 3, PreWriteGuardSpec 27, GuardedRunAdversarialSpec 14, CrossStoreAdversarialSpec 12. |
| S6 | `StorageDocGoldenSpec` 5/5. |
| Final `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` | **Exit 0**, 7,006 tests, storage 543 (record 032). |

## 5. Review

- **R5: APPROVE.** No correctness, ordering, data-loss or bypass defect. Four Low findings (record
  029).
- **R6:** a documentation-only refresh. **APPROVE**, no findings. R5-2, R5-3 and R5-4 are RESOLVED
  (record 031).
- **R5-1 (Low) is carried forward.**
  - The `PreWriteGuard.scala:157-158` scaladoc still says production orchestration is "NOT wired".
  - That file was accepted in WO-7C-2 and is outside the record 026 path list, so changing it needs
    an owner decision.

## 6. Design points for the owner

1. **New `run-targets-v1` item** in the RunLedger table (`RUN#<runId>/TARGETS`). It is created
   create-only before any lock, compared on resume, and used for release. It closes the record 026
   F-B gap: no accepted run input established the original target set.
2. **Port binding by reference identity** within one coordinator. The graph-target ID is supplied by
   the caller, and mapping it to one physical graph is a configuration obligation (R5-3, documented).
3. **A run with no graph or vector target is rejected.**
4. **Locks are released on PUBLISHED replay** even when the pointer conflicts or its write is
   unresolved. Decision item 4 permits this.
5. **A LOADING run stopped by the guard** exits by an operator procedure: LOADING→FAILED, then
   FAILED→ABANDONED or a retry, then `execute` for cleanup (R5-4, documented).
6. **Single-stage writes stay public and unguarded.** `private[storage]` is a package qualifier, not
   a module boundary (R5-2, documented). Narrowing this is a later work order.
7. **In the T3 same-graph case**, B overlaps A's run-owned rows, so B publishes only because its
   fixture is disjoint from A's. Under D-3 Option A, an overlapping B would be refused by the guard.
8. **Vector document windows** are not compared with the ledger window.

## 7. Fake-only limitations

- **Fakes only.** All results come from in-memory fakes, same-thread interleavings and fault
  injection. Real Neptune, S3, S3 Vectors and DynamoDB behavior is NOT RUN. That includes:
  - error classes;
  - the missing-index response;
  - lock compare-and-set latency.
- **Not swept:**
  - lost acknowledgements on lock writes inside `execute`;
  - VALIDATING recovery in the adversarial suite. It is covered by a module test.
- **Operating rule.** One live invocation per run, and fresh token uniqueness, are operating rules.
  Code does not enforce them (L1).
- **Unchanged from earlier orders:**
  - the guard's validation-drift risk;
  - the fixture limits;
  - R3-3 and R4-1;
  - L1-L4.
- **Separate integration decisions:** D-1 to D-6 and real Phase 6 inputs. Phase 6 SP-7 at `49a5297`
  is a producer reference only.

## 8. Process

- **Edits and records:** every agent edit used Edit or Write, and every orchestrator record used
  Write.
- **Denials and writes:** none in WO-7C-3. No writes outside the project and no git writes.
- **Harness files:** background-task output files were created by the harness for long commands.
- **Process findings:** PD-7C-1 to PD-7C-4 remain open. PD-7B-1 to PD-7B-4 are tracked separately.

## 9. Not authorized

- acceptance;
- staging, commit, merge or push;
- AWS execution, provider calls or spending.
