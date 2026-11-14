# Record 028: T4 report (test-engineer, WO-7C-3) and orchestrator verification

## 1. T4 report (condensed by the orchestrator, not verbatim)

**Status and scope:**
- STATUS: COMPLETE, received 2026-11-14.
- Files: new `GuardedRunAdversarialSpec.scala` (1,389 lines) and adapted `CrossStoreAdversarialSpec.scala` (311 lines).
- No other path changed. No denial occurred.
- The agent did not open `GuardedRunSpec.scala` or record 027.

**Commands (JDK 17):**
- scalafmtOnly on both files, then `storage/Test/scalafmtCheckAll`: success.
- `storage/Test/compile`: success.
  - The first attempt had one E049 ambiguity between the agent's `Backends` class and the module harness's.
  - The agent renamed its class to `GuardedBackends`.
  - The 16 E173 errors are gone.
- Focused: 26/26 (GuardedRunAdversarialSpec 14, CrossStoreAdversarialSpec 12).
- `storage/test`: 543/543 in 44 suites, including all module tests.

**Entry point exercised:**
- Every whole-run call goes through `GuardedRunCoordinator.execute`.
- NEPTUNE and S3_VECTORS use the production `GraphStage` and `VectorStage` over the in-memory fakes.
- S3 uses a real `S3RunPublisher` staging step. DYNAMODB uses a real `ArtifactRegistryStore` registration step. Both are `PlannedStageLoader`s declaring `NotGraphOrVector`.
- Faults are injected through `FaultInjector` on the fake ports, or through scripted read layers below the spies. No stage wrappers are used.

**Counting:**
- Spies log at method entry into three groups:
  - **A**, coordination: coordinator table `putItem` and `updateItem`;
  - **B**, stage data: object puts other than the pointer, `startLoad`, `createIndex`, `putVectors`, and DynamoDB stage table writes;
  - **C**, pointer: puts to `runs/run=<id>/_PUBLISHED.json`.
- Groups A and C were checked against the report's `WriteTally` in every test.
- Every `execute` re-attempts 5 create-only ledger puts, which count as A.

**Outcomes and counts (A/B/C per `execute`):**

| Case | Outcome | A / B / C | Detail |
|---|---|---|---|
| T1a, collision in batch 2 | GuardStopped, one FOREIGN_OWNERSHIP on doc 120 | 10/0/0 | Dispatches 0. Locks kept. Ledger PLANNED. |
| T1b, read failure in batch 2 | ReadFailed | 10/0/0 | Dispatches 0. |
| T1c, graph relationship read failure after successful lookups | ReadFailed | 10/0/0 | Dispatches 0. No write of any group after the first guard read. |
| T2, valid run with 3 locks | Published, pointer Created, all locks Released and FREE | 35/25/1 | Dispatches 4. See order below. |
| T3(i)/(ii), A first attempt (vector put fails permanently) | FAILED, locks held by a-1 | 25/17/0 | |
| T3(i) B, same graph | Refused at the shared graph lock | 6/0/0 | |
| T3(ii) B, different graphs, shared index | Own graph lock taken, then rolled back; refused at the shared index | 9/0/0 | Zero data and pointer writes. No guard. B stays PLANNED. |
| T3, A resume with fresh token a-2 | Published, 2 releases | 24/10/1 | |
| T3, B after A publishes, token b-2 | Acquires the shared resource; guard passes before data; publishes | 31/17/1 (i), 30/19/1 (ii) | |
| ABANDONED: A fails, B blocked, raw FAILED→ABANDONED | Release only | 7/0/0 | Then B acquires and publishes. |
| Terminal replay with residual locks (crash at the first release update, after the pointer) | Pointer Unchanged, 2 releases | 7/0/1 | No acquire, guard, dispatch, graph or vector read. A second replay: AlreadyFree, 5/0/1. |
| Rejected before any store call (14 cases) | Rejected | 0/0/0 | Empty trace, zero raw writes. |
| Resume with a changed target set (extra index, or another graph target) | TargetsRefused | 6/0/0 | No lock write, no guard. Original locks retained. Run stays FAILED. |
| Pointer recovery, crash at the pointer write | Pointer Created, 2 releases, gate true | 7/0/1 | Dispatches 0. |
| Matching existing pointer | Unchanged | 5/0/1 | |
| Conflicting existing pointer | NotPublished("publication pointer conflicts") | 7/0/1 | Forged bytes retained. Gate false. Locks released. |
| Unresolved pointer write (transient) | NotPublished("outcome unresolved") | 7/0/4 | Retry bound 4. Gate false. |

T2 order in detail:
1. Ledger puts ×5, TARGETS, 6 lock acquire writes.
2. Guard reads: graph ×5, then `getIndex` and binding `get` for each index. The last of these is the final guard read.
3. `publish` re-attempts the ledger creates, then PLANNED→LOADING, then S3 stage→LOADING.
4. **First data write:** S3 staging, `[B] s3.putIfAbsent adv-curated/…`.
5. Neptune, then vectors, then DynamoDB.
6. PUBLISHED, then `[C] _PUBLISHED.json`, then 3 releases.
7. At the first guard read, the raw lock items all showed holder a-1.

T3 resume of A in detail:
- TARGETS Unchanged. Both locks Adopted("a-1").
- The guard reruns before the first data write.
- S3 and NEPTUNE are skipped as VERIFIED. S3_VECTORS and DYNAMODB load.

**CrossStoreAdversarialSpec adaptation:**
- Every test uses `execute` with a fresh token.
- **Table-crash sweep:** now 29 points. Points from 27 onward, which are lock releases after the pointer, leave a consumable PUBLISHED run.
- **Object-crash sweep:** `objectPersists` went from 5 to 13. The production stages write load files, text and the binding.
- **New sweeps:** a vector-row crash sweep (3 points) and a graph-row crash sweep (5 points).
- **Mechanism changes:** the publication order, failed stage and crash-in-stage tests now inject through the ports, not wrappers.
- **Changed expectation:** a different identity now ends as LedgerUnavailable.

**Residual observations the agent stated:**
- After PUBLISHED, locks are released even when the pointer conflicts or its write is unresolved.
- The VALIDATING path is not exercised by the adversarial suite. It is covered by the module test "VALIDATING recovery…".
- Lost acknowledgements on lock writes inside `execute` were not swept.
- Results are fake-only.

## 2. Orchestrator verification

**Working tree:** `git status` shows the S5 paths plus the two T4 paths, and nothing else. The S5 hashes are unchanged since record 027.

**Hashes** (`gates/T4/t4-files.sha256`):
- `CrossStoreAdversarialSpec.scala`: `5c5f2be4…2627`.
- `GuardedRunAdversarialSpec.scala`: `0ead0024…578e`.

**Orchestrator rerun:**
- Command: format checks, then `storage/testOnly` on `scholarchain.storage.replay.*` plus both adversarial specs.
- Exit 0. 78 run, 78 succeeded, 7 suites:
  - GuardedRunSpec 12
  - CrossStorePublisherSpec 4
  - FourStoreReplaySpec 6
  - PublishedRunGateSpec 3
  - PreWriteGuardSpec 27
  - GuardedRunAdversarialSpec 14
  - CrossStoreAdversarialSpec 12
- See `gates/T4/testOnly.log`.
- This is the first execution of the S5 module tests. `GuardedRunSpec` passes 12/12.
