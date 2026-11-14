# Record 026: human decision on WO-7C-3 continuation, and the orchestrator work order

- Section 1 is the human's decision, verbatim. The orchestrator authored none of it.
- Sections 2 and 3 are the orchestrator's work order.
- Record 025 is preserved unchanged.

## 1. The human's decision (verbatim, received 2026-11-13)

> I approve continuation of WO-7C-3 from record 025 on phase-07-storage-local at aae84ab8ee287823b47f199c5adfccd0c8598e26. Preserve record 025 and continue from its findings.
>
> 1. Entry point and scope. Approve GuardedRunCoordinator.execute(entry, stages, token) for fresh loads and resumes, with production graph and vector stages in replay/GuardedRun.scala. I also authorize the minimal edit to replay/CrossStore.scala needed to enforce this boundary. The existing public whole-run publish call must either route through the guarded path or become an internal dispatch method. Documentation alone does not close the bypass. Adapt existing callers and affected tests within their owners' paths. The five-path estimate is not a cap. Report the final call path and identify the production entry point actually exercised.
>
> 2. Plan and target identity. Approve a stable, configuration-derived graph-target ID. Bind that ID to the graph read/write target used by the stage. Derive each vector lock from the physical bucket/index used by both the guard and the writer. Construct the guard plan from the same stage inputs that execute. Reject missing, mismatched or ambiguous declarations before data dispatch. S3 and DynamoDB may declare no graph/vector input for their own stages. Their data writes, including S3 staging, still follow the whole-plan guard pass.
>
> 3. Tokens and recovery. Use a caller-supplied fresh token per live invocation. Retain the operating rule of one live invocation per run. Validate the ledger state, acquire the full target set, run the whole guard, then dispatch. Preserve VERIFIED-stage replay behavior. If acquisition is partial or uncertain, use LoadLocks' existing recovery semantics. After confirmed acquisition, keep locks on FAILED and report how a guard refusal or read failure leaves the run retryable or abandonable. On resume, use the original target set. Identify how the accepted run inputs establish it. If a changed target set cannot be distinguished on restart using the available evidence, surface that specific gap before relying on caller-supplied targets for release.
>
> 4. Terminal behavior. I select option (a) for PUBLISHED. Reuse the per-run pointer completion semantics. An existing matching pointer is success. If the pointer is missing, complete it create-only. A conflicting pointer or unresolved write outcome must be reported accurately. Terminal replay may release residual locks owned by that run. It must not acquire fresh locks, dispatch data stages or promote a serving version. ABANDONED replay only performs applicable lock cleanup. Preserve the existing VALIDATING recovery path and distinguish it from PUBLISHED replay.
>
> 5. Evidence. Run T1–T3 through the enforced production entry point, using the production stage classes over fake ports. Count attempted operations at method entry in three groups: ledger/lock coordination, stage data writes, and per-run publication-pointer writes. Show:
>    - Late collision and late read failure each cause zero stage data writes and zero pointer writes.
>    - A valid run confirms all target locks and completes the entire guard before the first data write, including S3 staging.
>    - A second run sharing only the graph or only an index stays blocked while the first run is FAILED. Resume rechecks the plan before further data writes, and terminal release allows the second run to proceed.
>    - A crash after PUBLISHED but before pointer creation can be recovered through execute with zero stage dispatches and only the necessary pointer completion. Cover matching and conflicting existing pointers.
>
> Use the existing storage-engineer, test-engineer and read-only code-reviewer ownership rules. Run focused tests, independent review and the full Java 17 sbt check on the stabilized snapshot. Return the English acceptance package with call paths, traces, test results and remaining limitations. Phase 6 SP-7 at 49a5297 is a producer reference only. This order ends at local implementation, testing and review. Acceptance, staging, commit, merge, push, AWS execution and spending remain separate decisions.

## 2. Orchestrator findings that shape the work order (read-only)

**F-A. Callers of `CrossStorePublisher.publish`:**
- Main source: none outside `CrossStore.scala`.
- Module tests, owned by storage-engineer:
  - `CrossStorePublisherSpec` (9 references);
  - `FourStoreReplaySpec` (3);
  - `PublishedRunGateSpec` (6);
  - `StageHarness` (3).
- Adversarial tests, owned by test-engineer: `CrossStoreAdversarialSpec`. It builds a
  `CrossStorePublisher` at line 36 and calls `publish` at lines 103, 112, 122, 168, 177, 188 and
  198, in package `scholarchain.adversarial.storage`.
- **Consequence:** once `publish` becomes internal, that adversarial spec stops compiling until
  test-engineer adapts it. The `storage` sbt project compiles both test trees together.

**F-B. The original target set is not established by any accepted run input:**
- `RunLedgerEntry` holds runId, snapshot, schema, policy, model, prompt, window, `planHash` and
  `requiredStores`.
- `planHash` is the checksum of the S3 run manifest. It does not bind the graph target or the vector
  bucket and index set.
- `LoadLocks` can read a lock only by its resource key. It cannot list the locks a run holds.
- **The gap:** on restart, a changed target set cannot be distinguished using the existing evidence.
- **How this order closes it:** the target set is recorded create-only before any acquisition (§3,
  item 4). Release then uses the recorded set, not the caller's. This is a new item type and is
  flagged for owner review in the acceptance package.

**F-C. Binding a declared plan to what actually executes:**
- If a stage could be any `StageLoader` that merely declares a plan, it could declare one plan and
  write another.
- So the Neptune and S3 Vectors stages must be instances of the production final classes in
  `GuardedRun.scala`. Those classes execute the exact inputs they declare.
- S3 and DynamoDB stages may be any loader that explicitly declares that it has no graph or vector
  input.

## 3. Work order WO-7C-3 (S5 storage-engineer, then T4 test-engineer, R5 review, final check)

Build variant: `storage` only (Scala 3). The 2.12 boundary is not crossed.

### S5: storage-engineer

Paths:
- new `modules/storage/src/main/scala/scholarchain/storage/replay/GuardedRun.scala`;
- minimal edit to `modules/storage/src/main/scala/scholarchain/storage/replay/CrossStore.scala`;
- adapted module tests under `modules/storage/src/test/scala/scholarchain/storage/replay/`
  (`StageHarness`, `CrossStorePublisherSpec`, `FourStoreReplaySpec`, `PublishedRunGateSpec`, as
  needed);
- new `modules/storage/src/test/scala/scholarchain/storage/replay/GuardedRunSpec.scala`;
- `modules/storage/STORAGE.md`, a new section plus the minimum correction to the existing
  cross-store text.

Any other existing file: stop and report.

1. **Close the bypass.**
   - The whole-run `publish` becomes an internal dispatch method that `execute` alone calls. The
     narrowest workable visibility is `private[storage]`.
   - The publication semantics stay unchanged: ledger-driven, VERIFIED-stage skip, and the
     VALIDATING → PUBLISHED and pointer steps.
   - The `PublishedRuns` gate (`isPublished`) stays public.
   - Report the final call path.
2. **Stages:**
   - `GuardInput`: one graph declaration (input plus `LoadResource.GraphTarget`), one vector
     declaration (bucket plus `VectorPlanPart`s), or an explicit `NotGraphOrVector`.
   - Production final classes:
     - `GraphStage(loader, input, target)`: the target ID is bound to the graph port that the loader
       and the guard use;
     - `VectorStage(loader, bucket, parts)`: the bucket is the one the writer uses.
   - `execute` rejects, before any write, any of these:
     - a NEPTUNE stage that is not a `GraphStage`;
     - an S3_VECTORS stage that is not a `VectorStage`;
     - a missing, duplicate or ambiguous declaration;
     - a run, window or input mismatch with the ledger entry;
     - two parts binding one index;
     - a bucket that differs from the guard's bucket.
3. **Token:** the caller supplies the attempt token. One live invocation per run is an operating rule
   and must be documented.
4. **Target-set record (closes F-B):**
   - After `ledger.create` and `read`, and before any lock, write one create-only item in the
     RunLedger table: key `RUN#<runId>` / `TARGETS`. It holds the sorted graph target and vector
     `(bucket, index)` resources and their content hash.
   - On resume, a target set that differs from the record is rejected, with no lock and no data
     write.
   - Release and terminal cleanup use the recorded set.
   - Reuse `ConditionalItemWriter`. Do not change `RunLedger.scala`.
5. **`execute` order (state machine):**
   1. Validate the stages and declarations (item 2).
   2. Ledger create or read.
   3. By ledger state:
      - **PUBLISHED: terminal replay.** No acquire, no guard, no stage dispatch. Complete or confirm
        the per-run pointer with the existing create-only semantics:
        - an existing matching pointer is success;
        - a missing pointer is created;
        - a conflicting pointer or an unresolved write outcome is reported as such.

        Then release this run's residual locks over the recorded set. No serving promotion.
      - **ABANDONED:** lock cleanup over the recorded set only.
      - **VALIDATING:** existing recovery. All stages are VERIFIED, so no stage dispatches. Confirm
        lock ownership by acquiring over the recorded set; locks are held on entry or adopted. Then
        continue to PUBLISHED and the pointer, then release.
      - **PLANNED, LOADING or FAILED:**
        1. Record or compare the target set.
        2. `LoadLocks.acquire` with the full set. Anything short of confirmed acquisition stops with
           zero data writes, using the existing LoadLocks rollback and recovery semantics.
        3. Run `PreWriteGuard.check` on the plan built from the same stage objects. Anything other
           than Passed stops with zero data writes, keeps the locks, and leaves the ledger state
           unchanged (retryable or abandonable).
        4. Dispatch through the internal publish.
        5. On a confirmed PUBLISHED, release. A FAILED outcome keeps the locks.
6. **Report:**
   - It returns the ledger state path, lock results, guard outcome, dispatch result, pointer result
     and release result.
   - It counts three groups separately:
     - coordination writes: ledger, stage status, lock and target-set items;
     - stage data writes;
     - per-run publication-pointer writes.
7. **Module tests (`GuardedRunSpec`):**
   - They cover every rule above through `execute` only, with the production stage classes over
     fakes, spies at method entry, and the three counts.
   - They adapt the existing module tests to the new boundary with no loss of the publication
     coverage they had. List every adapted test.
8. **Gates:**
   - scalafmt on the changed files.
   - `storage/compile`.
   - `storage/Test/compile`. **Expected to fail only in `CrossStoreAdversarialSpec`**, which is
     owned by test-engineer and must not be edited. Report the exact compile errors.
   - If any other test fails to compile, stop and report.

### T4: test-engineer

- Adapt `CrossStoreAdversarialSpec` to the new boundary, routed through `execute`, keeping its
  crash-recovery coverage. Crash injection goes through the fake ports, not through custom stage
  wrappers.
- Add `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/GuardedRunAdversarialSpec.scala`,
  covering record 026 §1 item 5 (T1-T3 plus the post-PUBLISHED pointer recovery) independently.

### Then

1. R5 read-only review.
2. Repair, then re-review if needed.
3. The final JDK 17 `check`.

### Process rules (carried forward)

- Edit or Write only. No Bash or python writers. No Scala text in Bash commands.
- On any guard or classifier denial: stop and report.
- No writes outside the project, no log files, no git writes.
- One sbt process at a time, JDK 17.
