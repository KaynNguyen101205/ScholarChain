# Record 025: human authorization of WO-7C-3, and the entry-point finding (orchestrator)

- Section 1 is the human's authorization, verbatim. The orchestrator authored none of it.
- Sections 2-4 are the orchestrator's read-only findings and proposal.
- **No source, test or documentation file was edited.**

## 1. The human's authorization (verbatim, received 2026-11-13)

> I approve WO-7C-3 for local implementation, testing and review.
>
> Work in ~/ScholarChain-phase07-storage on phase-07-storage-local at baseline aae84ab8ee287823b47f199c5adfccd0c8598e26. Verify the current checkpoint and preserve unrelated work. WO-7C-2 is accepted. Its inventory reconciliation is closed.
>
> 1. Identify the real execution path before editing.
>
> Read StageLoader in replay/CrossStore.scala, the direct caller of loadAndVerify(), and the site that constructs the graph and vector stages. Record the exact file, method and call path for both fresh loads and resumes. If a whole-run production entry point exists, proceed with the wiring. If only tests assemble a complete run, return the precise gap and the smallest proposed production entry point for owner review before editing. A new test-only driver would repeat WO-7C-2.
>
> 2. Wire LoadLocks and PreWriteGuard into that path.
>
> - Establish or read the ledger entry. Derive the load identity, complete graph/vector plan and physical targets from the stage inputs that will actually execute. Reject a stage whose required plan or target is missing.
> - Acquire the physical graph lock and each distinct physical (bucket, index) lock. Use a fresh token per live invocation. Proceed only after ownership of every required resource is confirmed.
> - While holding the locks, run the accepted PreWriteGuard on the complete plan. Preserve R8-1 and the existing collision and read-failure behavior.
> - Dispatch the first data stage only after the guard passes. S3 staging counts as a data write. Count ledger, stage-status and lock CAS writes separately as coordination writes.
> - Preserve existing replay semantics. FAILED retains acquired locks. On resume, confirm ownership and rerun the complete guard before further data writes. Release only after confirmed PUBLISHED or ABANDONED. Terminal replay must not acquire fresh locks or dispatch data writes.
> - Keep the serialized-load operating rule, including at most one live invocation per run.
>
> 3. Test through the same execute/resume entry point with fake ports.
>
> T1 — Late collision and late read failure. After successful earlier reads, inject a collision in the second vector batch, a read failure in that batch, and a graph read failure after an earlier graph lookup succeeded. For each case, show the outcome, zero data-stage dispatches and zero attempted data writes. Count mutations at method entry so a failed or rolled-back write would be visible.
>
> T2 — Valid plan. With the same spies, show that every required lock was confirmed before the guard ran. Identify the final guard read and the first actual loader mutation. Verify normal completion.
>
> T3 — Overlap and recovery. Test both same graph/different indexes and different graphs/one shared physical index. Fail run A after acquisition. Show that run B cannot acquire the full set and attempts zero data writes while A is FAILED. Resume A with a fresh token, rerun the guard, publish and release. Show B can then acquire the shared resource. Also cover ABANDONED release, terminal replay and rejection of a writing stage with missing guard input.
>
> 4. Review and handoff.
>
> storage-engineer owns modules/storage/**. test-engineer owns tests/adversarial/storage/**. code-reviewer reviews the stabilized delta read-only. Use Edit/Write for authored files within ownership scope. Preserve prior records and add new evidence under docs/agent-runs/phase-07/phase-7c/. If a guard denies an operation, report it before attempting another route.
>
> Run the focused suites and the final Java 17 gate:
> sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check
>
> Return the acceptance package in English with the actual entry point, changed paths, ordered T1–T3 traces, separate coordination and data-write counts, exact test results, review verdict, and fake-only limitations. Use existing fixtures and current contracts. D-1 through D-6 and real Phase 6 inputs remain separate integration decisions.
>
> Stop at the acceptance package. Staging, commit, merge, push, AWS execution, provider calls and spending require separate authorization.

## 2. Checkpoint

- Branch `phase-07-storage-local`, HEAD `aae84ab8ee287823b47f199c5adfccd0c8598e26`.
- The index is empty (0 cached paths).
- The working tree is clean (0 entries).
- There is no unrelated work.

## 3. Step 1 finding: the real execution path

**The whole-run entry point exists in production source:**
- `modules/storage/src/main/scala/scholarchain/storage/replay/CrossStore.scala`,
  `CrossStorePublisher.publish(entry: RunLedgerEntry, loaders: Vector[StageLoader]): CrossStoreReport`
  (line 104).
- It is the only main-source user of `StageLoader` (`grep` over `modules/*/src/main`).

**Fresh loads and resumes take the same call:**
1. `publish` checks that the loaders cover `entry.requiredStores` exactly once.
2. It calls `ledger.create(entry)`, which is create-only, so a replay gives Unchanged.
3. It calls `ledger.read`. By state:
   - PLANNED or FAILED: transition to LOADING.
   - LOADING: continue.
   - VALIDATING or PUBLISHED: skip the stages.
   - ABANDONED: stop.
4. It calls `ledger.stages`. For each store in `PublicationOrder` (S3, NEPTUNE, S3_VECTORS, DYNAMODB):
   - a VERIFIED stage is skipped;
   - otherwise the stage goes PENDING/FAILED → LOADING, then **`byStore(store).loadAndVerify()`**
     runs (line 196, the only direct caller), then LOADED → VERIFIED;
   - a stage whose result is not verified moves the stage and the run to FAILED.
5. Finally it moves the run to VALIDATING, then PUBLISHED, then writes the `_PUBLISHED.json` pointer
   create-only.

A resume is the same `publish` call with retained backend state. The ledger decides which stages
run.

**The graph and vector stages are constructed only in tests:**

| Where | Stage classes | Inputs |
|---|---|---|
| `modules/storage/src/test/scala/scholarchain/storage/replay/StageHarness.scala` | `S3Stage`, `NeptuneStage` (lines 59-73), `VectorStage` (lines 167-182), `DynamoStage`; assembled by `stages(b)` (line 184) | Fixtures hard-coded inside `loadAndVerify()`: `G.neptuneInput()`, `G.replayLoads` |
| `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/CrossStoreAdversarialSpec.scala` | its own `StageLoader`s | Its own fixtures |

There is no `StageLoader` implementation in main source, and no main-source site that builds one.

### The precise gap

1. **Opaque stages.** `StageLoader` exposes only `store` and `loadAndVerify()`
   (`CrossStore.scala:16-19`). The publisher cannot see a stage's `NeptuneLoadInput`, its vector
   parts, the physical vector bucket, or any graph target.
2. **No production stages.** Nothing in production builds a graph or vector stage, so no production
   code holds "the stage inputs that will actually execute".
3. **No graph target identity.** Storage has no graph-target identity at all; R028 D-3 and HANDOFFS
   both say so. `LoadLocks` takes an opaque `GraphTarget(id)` that the caller must supply.
4. **Consequence.** Wiring the locks and the guard directly into `publish` would mean either:
   - guessing the plan, which is impossible because the stages are opaque; or
   - building the plan in tests, which is the test-only driver the human ruled out.

Under step 1, the orchestrator therefore **stops before editing** and proposes the smallest
production entry point below.

## 4. Proposed smallest production entry point (for owner review; not implemented)

**One new main file:** `modules/storage/src/main/scala/scholarchain/storage/replay/GuardedRun.scala`,
owned by storage-engineer. It adds the following and changes no existing file.

**1. `enum GuardInput`:**
- `Graph(input: NeptuneLoadInput, target: LoadResource.GraphTarget)`
- `Vectors(bucket: String, parts: Vector[VectorPlanPart])`
- `NotGraphOrVector(reason: String)`: an explicit declaration for S3 or DynamoDB stages, which the
  guard does not cover.

**2. `trait PlannedStageLoader extends StageLoader { def guardInput: GuardInput }`**

**3. Production stage classes that hold their inputs and execute exactly those inputs:**
- `GraphStage(loader: NeptuneGraphLoader, input, target)`: `loadAndVerify` calls
  `loader.load(input)`.
- `VectorStage(loader: VectorLoader, bucket, parts)`: `loadAndVerify` loads each part.

The plan the guard checks and the input the stage writes are then the same objects.

**4. `GuardedRunCoordinator`:**
- **Constructor:** `RunLedgerStore`, `LoadLocks`, `PreWriteGuard`, `CrossStorePublisher`.
- **Method:** `execute(entry, stages: Vector[PlannedStageLoader], token): GuardedRunReport`. Fresh
  load and resume use the same method.
  1. Validate: stages cover the required stores exactly once. A NEPTUNE stage must be
     `GuardInput.Graph`, and an S3_VECTORS stage must be `GuardInput.Vectors`. Otherwise the run is
     **rejected with no write**, which covers a writing stage with missing guard input.
  2. `ledger.create(entry)` then `ledger.read`. The ledger entry exists before any lock (L2).
  3. **Terminal replay:**
     - PUBLISHED: release this run's locks if any are still held. No acquire, no guard, no stage
       dispatch.
     - ABANDONED: release, then stop.
  4. Derive the resources: one `GraphTarget`, plus each distinct `VectorIndex(bucket, indexName)`.
     `LoadLocks.acquire(runId, token, resources)` must return `acquired`. Otherwise stop, with zero
     data writes. Locks held on entry, or adopted from a FAILED attempt of the same run, cover
     resume.
  5. `PreWriteGuard.check(PreWritePlan(runId, Some(graphInput), vectorParts))`, built from the same
     stage objects. Anything other than `Passed` stops with zero data writes. The locks are kept,
     and the run is not moved to FAILED by the guard.
  6. Only then call `CrossStorePublisher.publish(entry, stages)`, unchanged. The first data stage is
     S3, so S3 staging follows the guard.
  7. If the outcome is PUBLISHED, confirmed by `ledger.read`, call `LoadLocks.release`. A FAILED
     outcome keeps the locks.
- **Report:** `GuardedRunReport` separates coordination writes (ledger, stage status, lock compare
  and set) from data writes (stage dispatches, plus their observed port calls in tests).

**5. Tests:**
- storage-engineer: `modules/storage/src/test/scala/scholarchain/storage/replay/GuardedRunSpec.scala`.
- test-engineer: `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/GuardedRunAdversarialSpec.scala`,
  covering T1-T3 through `execute`.
- Both may reuse `StageHarness` fixtures as inputs. They must build the new production stage classes
  (not test `StageLoader`s) for graph and vectors.

**6. STORAGE.md:** one new section.

### Owner decisions needed before editing

1. **Approve the entry point:**
   - `GuardedRunCoordinator.execute`, in the one new main file, wrapping the unchanged
     `CrossStorePublisher.publish`;
   - production `GraphStage` and `VectorStage` classes;
   - the 5-path scope: 1 main file, 1 module test, 1 adversarial test, STORAGE.md, plus evidence.
2. **The unguarded `publish`:** it stays public, so it remains a way to bypass the guard.
   - The orchestrator recommends documenting it as "unguarded; production loads use `execute`".
   - Restricting its visibility would change an existing file and existing tests. That is left for a
     later order.
3. **The graph target identity:** a caller-supplied, configuration-derived opaque `GraphTarget(id)`,
   using the WO-7C-1 grammar.
   - The physical-target strategy (D-3 (i) or (ii)) remains pending.
   - The orchestrator recommends this.
4. **PUBLISHED with a missing pointer.** A crash between PUBLISHED and the pointer write leaves this
   state. `publish` would complete the pointer with one create-only S3 write. Either:
   - (a) allow it on terminal replay as a publication write with no lock and no guard; or
   - (b) refuse it, and report for manual completion.

   The orchestrator recommends (a), counted as one separate "publication-pointer write" in the
   report.
5. **S3 and DynamoDB stages:**
   - They declare `NotGraphOrVector`.
   - Their writes still happen only after the guard passes.
   - Their content is not checked by the guard; S3 is create-only and DynamoDB writes are conditional.
   - The orchestrator recommends this.
6. **Tokens:** the caller supplies a fresh token per live invocation (L1). The coordinator validates
   the token grammar but cannot prove uniqueness.

**Not authorized here:** staging, commit, merge, push, AWS, providers or spending.
