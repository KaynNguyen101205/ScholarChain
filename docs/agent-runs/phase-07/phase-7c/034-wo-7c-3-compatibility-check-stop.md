# Record 034: WO-7C-3 compatibility check for runs without a TARGETS item, and orchestrator stop

- Section 1 is the human's decision, verbatim. The orchestrator authored none of it.
- Sections 2-4 are the orchestrator's read-only findings.
- Record 033 is preserved unchanged.
- **Acceptance is NOT recorded.** Nothing is staged or committed.

## 1. The human's decision (verbatim, received 2026-11-14)

> I authorize local acceptance of WO-7C-3 and one local commit, subject to the compatibility check below. Expected parent: aae84ab8ee287823b47f199c5adfccd0c8598e26 on phase-07-storage-local.
>
> Before recording acceptance, inspect GuardedRunCoordinator.execute and its existing tests for a ledger entry created before run-targets-v1 existed. Cite the exact branches or tests for these cases:
>
> - A fresh run records its intended targets before acquiring locks.
> - An existing FAILED, LOADING or VALIDATING run has no TARGETS item. Can a caller supply a different physical target and cause stage dispatch, transition to PUBLISHED, or release based on that unverified target set?
> - An existing PUBLISHED or ABANDONED run has no TARGETS item. State separately what happens to the per-run pointer and how any lock cleanup is bounded.
>
> Distinguish code inspection from executed tests. A clear refusal with a documented recovery limitation is acceptable. If an existing nonterminal run can silently adopt unverified targets, or cleanup can release based solely on unverified caller input, stop before acceptance or staging and report the exact path and smallest repair. Otherwise continue without another confirmation.
>
> I accept the create-only RUN#<runId>/TARGETS coordination item for guarded runs, reference-bound stage ports, and rejection of plans with neither a graph nor a vector target at this entry point. Record the caller's responsibility to bind each graph-target ID to the intended physical graph. Keep the one-live-invocation-per-run and unique-token operating rules. Carry R5-1 forward as a documentation finding.
>
> Scope the acceptance to GuardedRunCoordinator.execute over fake ports. CrossStorePublisher.publish is private[storage], and direct single-stage APIs remain callable. For terminal replay, distinguish a pointer write attempt from a content change. A conflicting or unresolved pointer remains a reported publication failure even when terminal lock cleanup proceeds.
>
> Record the latest D-5 status accurately: lifecycle ownership is approved at design level. WO-7C-3 does not establish that the release loader now requires a pre-provisioned physical index or that ensureIndex no longer creates one. Keep that implementation and D13 read isolation separate.
>
> If the compatibility check passes, confirm the reviewed/tested file hashes and reuse the passing Java 17 gate when they match. Preserve record 033. Write the decision and compatibility note in the next evidence record. Derive the exact commit inventory from the actual WO-7C-3 changes, stage literal paths, verify staged contents, and report whitespace findings before committing. Use the established in-project inventory procedure.
>
> Commit once with subject:
> phase-07 storage-engineer: guard whole-run loads and resumes
>
> Return the commit and parent SHAs, verified path count, final git status and a short English HQ handoff. Stop after local commit verification. Merge, push, cloud execution and spending remain separate decisions.

## 2. Findings

All findings come from code inspection of
`modules/storage/src/main/scala/scholarchain/storage/replay/GuardedRun.scala`, hash
`f294c2ed…03d0`, the reviewed and tested hash.

**Executed tests:** no executed test in `GuardedRunSpec` or `GuardedRunAdversarialSpec` covers a
ledger run that exists without a TARGETS item. A grep for such a case finds none. Every TARGETS test
starts from a run that `execute` itself created.

| Case | Code path | Result |
|---|---|---|
| Fresh run | `:500` `ledger.create` → `:510` state PLANNED → `:558-559` `targetWriter.createOnly(targetsItem(runId, declared.resources))` → only on Created/Unchanged (`:570-571`) → `:572` `acquireAll` → `:575` guard → `:581` dispatch | **Targets are recorded before locks.** Confirmed by inspection. Executed tests confirm the TARGETS item is Created (`GuardedRunSpec.scala:544-551`) and that the coordination order is TARGETS then lock writes (adversarial T2 trace). |
| Existing **LOADING or FAILED** run with no TARGETS item | Takes the **same** branch as PLANNED (`:558`). `createOnly` finds no item, so it **Creates** one from the caller's `declared.resources`, then acquires (`:572`), runs the guard on the caller's plan (`:575`), and dispatches through `publish` (`:581` → `:471`). That can transition to PUBLISHED, and release then uses `recorded` (`:475`), which is the caller-supplied set just written at `:571`. | **Fails the check.** An existing nonterminal run silently adopts an unverified, caller-supplied target set. Remaining non-VERIFIED stages can be dispatched to a different physical target than the stages already VERIFIED by the earlier unguarded path. The guard checks only the new target. Release is then based on that unverified set. |
| Existing **VALIDATING** run with no TARGETS item | `:535-545` → `readTargets` returns `Right(None)` → `TargetsRefused("no recorded target set: lock ownership cannot be confirmed")` | **Clear refusal.** No lock, no dispatch, no transition. Recovery: none automated. An operator could move VALIDATING→FAILED (allowed by `RunLedger.scala:34`), but that would then hit the LOADING/FAILED defect above. Code inspection only; not tested. |
| Existing **PUBLISHED** run with no TARGETS item | `:511-531`: `publisher.completePointer(entry)`, create-only, then `releaseRecorded()` (`:451-458`), which finds `Right(None)` and adds the note "no recorded target set: no residual lock to release". | **Pointer:** the pointer is bound to the ledger entry, not to targets. A matching pointer is Unchanged (a write attempt with no content change). A missing pointer is Created. A conflicting pointer is Rejected and reported as NotPublished. An unresolved write is Failed and reported as NotPublished. **Locks:** no release is attempted, so cleanup is bounded to the recorded set, which here is empty. No caller input is used. Code inspection only; not tested. |
| Existing **ABANDONED** run with no TARGETS item | `:532-534` → `releaseRecorded()` → note "no recorded target set" → `Abandoned` | **No pointer write. No lock write.** Cleanup is bounded to the recorded set, which here is empty. Code inspection only; not tested. |

## 3. Smallest repair (proposed; not applied)

**Code: `GuardedRun.scala`, the PLANNED/LOADING/FAILED branch (`:558-583`).** Only a **PLANNED**
run may *create* the TARGETS item.

- **Why this is safe for runs that `execute` itself drives:**
  - `execute` writes TARGETS while the run is still PLANNED.
  - Only `publish` moves PLANNED→LOADING, and that happens after TARGETS, lock acquisition and the
    guard.
  - So every LOADING or FAILED run that `execute` drives already has a TARGETS item.
- **Change for LOADING or FAILED:**
  1. Read the item first with `readTargetsWith(counted, runId)`.
  2. If it is absent, return `TargetsRefused("existing <state> run has no recorded target set; it
     predates guarded runs or was loaded outside execute")`. Make no TARGETS write, no lock write and
     no dispatch.
  3. If it is present and differs from the declared set, return `TargetsRefused`, as today.
  4. If it is present and equal, continue as today with acquire, guard and dispatch.
- PLANNED keeps the current `createOnly` path.

**Documentation: STORAGE.md "Guarded run".** State the limitation and its recovery for a legacy
nonterminal run that has no TARGETS item.
- These runs cannot be resumed through `execute`.
- The operator route is to abandon the run, with no live invocation:
  - LOADING→FAILED→ABANDONED;
  - FAILED→ABANDONED;
  - for VALIDATING, VALIDATING→FAILED→ABANDONED.
- ABANDONED replay then does no lock write, because no recorded set exists. Any physical cleanup
  needs a separately approved destructive scope.

**Tests:**
- storage-engineer adds module tests for an existing run with no TARGETS item, in each of PLANNED,
  LOADING, FAILED, VALIDATING, PUBLISHED and ABANDONED. Each test seeds the ledger directly, not
  through `execute`.
  - LOADING, FAILED and VALIDATING: TargetsRefused, with zero TARGETS, lock, data and pointer writes.
  - PUBLISHED: pointer completion only, with no lock write.
  - ABANDONED: no write.
- test-engineer adds the same cases independently in the adversarial suite, with A/B/C counts at
  method entry.

**Gates after the repair:**
1. Focused suites.
2. A code-reviewer refresh of the changed files.
3. A new final JDK 17 `check`, because reviewed and tested files change.

**Scope:** `GuardedRun.scala`, `GuardedRunSpec.scala`, `STORAGE.md` and
`GuardedRunAdversarialSpec.scala` are all within the WO-7C-3 owners' paths.

## 4. Status

- **The compatibility check fails** on the LOADING/FAILED-without-TARGETS path. Under the decision,
  the orchestrator **stops before acceptance and staging**.
- **Nothing was changed.** No source, test or documentation file was edited. The index is empty.
  HEAD is `aae84ab`.
- **Pending owner decision:** whether to authorize the repair in §3.
- **Already accepted by the owner, and to be recorded when acceptance proceeds:**
  - the TARGETS item;
  - reference-bound ports;
  - the no-target rejection;
  - the caller's responsibility for graph-target ID binding;
  - the operating rules;
  - R5-1 carried forward;
  - the D-5 status statement.

  These are not yet recorded as acceptance.
