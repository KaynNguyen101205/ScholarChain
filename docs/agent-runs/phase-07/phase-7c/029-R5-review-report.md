# Record 029: R5 code-reviewer verdict on the WO-7C-3 delta (read-only)

Received 2026-11-14.
- The reviewer used only Read. It ran no commands and did not observe the test results.
- Its findings are reproduced in full. Its answers are condensed by the orchestrator.

**VERDICT: APPROVE.** The reviewer found no correctness, ordering, data-loss or bypass defect in the
whole-run path. There are four Low findings.

## Answers (condensed)

**1. Bypass.**
- `publish` and `completePointer` are `private[storage]` (`CrossStore.scala:118, 125`).
- Nothing outside storage calls them.
- Publication semantics are intact:
  - stages already VERIFIED are skipped (`:189-191`);
  - VALIDATING goes to PUBLISHED with no dispatch (`:158, :272-280`);
  - the pointer is written last (`:283`).
- `isPublished` stays public.

**2. Declarations.**
- A NEPTUNE stage must be a `GraphStage` that shares the guard's graph ports by reference
  (`GuardedRun.scala:206, 327, 58`).
- A VECTORS stage must be a `VectorStage` whose vectors, objects, zones and bucket match the guard's
  (`:346-352`).
- The locks come from the same bucket and index names the writer uses (`:381-385` and `:87-88`).
- The plan is built from the same stage objects (`:295-296, 575`).
- Every rejection happens before any store call (`:304-389`).
- The reviewer found no way to declare one plan and write another through `execute`.

**3. Ordering.**
- The sequence is: validate, then ledger, then TARGETS, then acquire, then the guard only if
  `acquired`, then publish only if the guard `passed` (`:486, 500-508, 559, 572, 575-581`).
- Every write before the guard is a coordination write.
- No dispatch can follow a partial or uncertain acquisition (`LoadLocks.scala:228-229`).
- The tests confirm that the first data write is S3 staging.

**4. Recovery.**
- FAILED keeps the locks (`:474-476`).
- A changed target set is refused with no lock taken (`:559-569`).
- On resume the guard reruns, and stages already VERIFIED are skipped.
- A guard refusal or read failure keeps the locks and leaves the ledger state unchanged.

**5. Terminal states.**
- PUBLISHED replay does not acquire, guard or dispatch. The pointer outcome is mapped as follows:
  - Created or Unchanged: Published;
  - Rejected: "conflicts";
  - Failed: "unresolved".
- It then releases over the recorded set. Release frees only locks held by this run.
- Releasing while the pointer conflicts or its write is unresolved is acceptable under decision item
  4.
- ABANDONED replay only releases. VALIDATING is a distinct branch.

**6. Target-set item.**
- The item key `RUN#<id>/TARGETS` does not collide with the LEDGER or `STAGE#` keys
  (`RunLedger.scala:356`).
- The item is written create-only and is fully validated on read, and its ordering is consistent.
- `RunLedger.scala` is unchanged.

**7. Counts.**
- The counting wrappers increment before they delegate.
- The tests cross-check the tally against the spies.
- The T1-T3 and pointer-recovery evidence matches record 026 §1 item 5.

**8. Adapted tests.**
- The reviewer checked the current content only; no baseline diff was supplied.
- The key coverage remains: pointer last, the stage-skip rows, pointer recovery, the gate checks, the
  refusals, and the crash sweeps, which were widened.
- The changed expectations are justified by the new boundary, and no assertion was seen to be
  weakened. This is not a verified before-and-after comparison.

**9. STORAGE.md.** The new "Guarded run" section (`1779-1850`) matches the code, and the earlier
"not wired" statements are corrected. Gaps are listed as R5-1 to R5-4.

**10. Scope.** Only the listed paths changed.

## Findings (verbatim)

**R5-1 | Low | `modules/storage/src/main/scala/scholarchain/storage/replay/PreWriteGuard.scala:157-158`**
- **Defect:** a stale source claim remains: "Production orchestration (calling it from the
  cross-store publisher before staging) is NOT wired; it is a separate work order." It contradicts
  the wiring at `GuardedRun.scala:575` and `STORAGE.md:1688`.
- **Failure input:** any reader of the PreWriteGuard scaladoc.
- **Fix:** correct the scaladoc. The file is outside the WO-7C-3 path list, so this needs a follow-up
  authorization.
- **Owner:** storage-engineer.

**R5-2 | Low | `GuardedRun.scala:45-57, 73-86`; `CrossStore.scala:16-19`**
- **Defect:** the boundary closes only the whole-run publish. Single-stage writes stay public and
  unguarded:
  - `new GraphStage(...).loadAndVerify()` and `new VectorStage(...).loadAndVerify()`, as well as
    `NeptuneGraphLoader.load` and `VectorLoader.load`, compile from `scholarchain.rag` or
    `scholarchain.services`. They write Neptune or S3 Vectors with no lock and no guard.
  - Separately, `private[storage]` is open to any compilation unit that declares
    `package scholarchain.storage...`, including in rag or services, which depend on storage.
  - `STORAGE.md:1781-1787` and `1856-1857` state neither limitation.
- **Failure input:** a rag or services caller that builds a `GraphStage` and calls `loadAndVerify()`
  directly.
- **Fix:** state both limitations in the STORAGE.md "Guarded run" section, or narrow the stage write
  surface in a later order.
- **Owner:** storage-engineer.

**R5-3 | Low | `GuardedRun.scala:36-40`; `STORAGE.md:1789-1791`**
- **Defect:** STORAGE.md calls the graph target ID "stable, configuration-derived", but no code
  derives it. `GraphTargetPorts` accepts any caller-supplied `GraphTarget`, and the binding is
  reference identity inside one coordinator only.
- **Failure input:** two processes wrap the same Neptune endpoint with IDs "graph-a" and "graph-b".
  They take disjoint locks and load concurrently.
- **Fix:** document that mapping the ID to the physical graph is a configuration obligation of the
  composing caller, not enforced here. Or derive the ID from the endpoint configuration.
- **Owner:** storage-engineer.

**R5-4 | Low | `STORAGE.md:1829-1834`**
- **Defect:** decision item 3 asks how a guard-stopped run is retryable or abandonable. For a LOADING
  run, the document says only that it "cannot move to ABANDONED directly". It does not name the
  available route:
  1. `RunLedgerStore.transition` LOADING→FAILED;
  2. then FAILED→ABANDONED, with no live invocation;
  3. then `execute` for lock cleanup.
- **Failure input:** a resumed LOADING run that the guard keeps refusing, for example after an
  out-of-band collision. It holds its locks with no documented exit.
- **Fix:** document the route, or mark it as an open decision for the human.
- **Owner:** storage-engineer.

**Risks the reviewer stated:**
- Item 8 was reviewed against current content only, with no baseline diff.
- Lost acknowledgements on lock writes inside `execute` were not swept.
- Evidence is fake-only.
- A run with no graph or vector target can no longer be published. This is documented at
  `STORAGE.md:1810` and is a design point for the owner.

## Orchestrator disposition

- **R5-2, R5-3 and R5-4** are documentation fixes in `STORAGE.md`, inside the WO-7C-3 scope. They are
  routed to storage-engineer as **S6**: one STORAGE.md change only, with no code change. Then comes a
  documentation-only R6 refresh, then the final check.
- **R5-1** is not repaired. It would change `PreWriteGuard.scala`, a WO-7C-2-accepted file outside
  the record 026 path list. It is carried forward for an owner decision.
- **The no-target-run rejection** is presented to the owner as a design point.
