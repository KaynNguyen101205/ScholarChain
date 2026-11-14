# Record 035: human authorization of the WO-7C-3 compatibility repair, and the work order

- Section 1 is the human's decision, verbatim. The orchestrator authored none of it.
- Section 2 is the orchestrator's work order.
- Records 033 and 034 are preserved unchanged.

## 1. The human's decision (verbatim, received 2026-11-14)

> I authorize the narrow compatibility repair in WO-7C-3 record 034 §3. Continue from the current working tree on phase-07-storage-local, HEAD aae84ab8ee287823b47f199c5adfccd0c8598e26. Preserve records 033 and 034.
>
> Implement and document these state-specific rules in GuardedRunCoordinator.execute:
>
> - PLANNED may initialize TARGETS create-only before acquiring any lock. If TARGETS already exists, require an exact match before proceeding.
> - LOADING and FAILED must read the recorded TARGETS. Refuse an absent, unreadable or mismatched set before any TARGETS write, lock mutation, guard, stage dispatch, transition to PUBLISHED or pointer write. A matching recorded set permits the existing resume path.
> - Preserve VALIDATING refusal when TARGETS is absent.
> - Preserve PUBLISHED pointer recovery from the ledger. With no recorded TARGETS, never infer locks to release from caller input.
> - Preserve ABANDONED replay with no pointer or lock write when TARGETS is absent.
>
> Update STORAGE.md with the exact state rules. Distinguish an interrupted PLANNED run that may still initialize its targets from a LOADING, FAILED or VALIDATING run whose original targets cannot be verified. Document only recovery transitions supported by the ledger. This order authorizes no operator state changes or physical cleanup.
>
> Have storage-engineer and test-engineer cover the six seeded states through execute in their respective owned suites. For LOADING and FAILED, supply a valid alternative target set that would pass the guard if adopted. Assert TargetsRefused, unchanged run state, no TARGETS item created, and zero attempted lock mutations, stage dispatches, data writes and pointer writes. Count attempts at method entry. For PUBLISHED, report pointer attempts separately from lock writes. Retain positive coverage for a fresh run and a resume with matching recorded targets.
>
> Run the focused suites, obtain an independent code-reviewer refresh on the repaired snapshot, then run a new final gate:
> sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check
>
> The earlier 7,006-test gate belongs to the pre-repair snapshot. Record the new results, the six-state evidence and the final reviewed/tested hashes. Keep R5-1 and the existing local/fake limitations visible. Keep the design-only D-5 lifecycle decision separate from this repair.
>
> If the repaired snapshot satisfies these conditions, the reviewer approves, and the final gate passes, I authorize local acceptance under the previously stated WO-7C-3 terms and one local commit. Record the decision against the repaired hashes. Use the actual changed paths for the in-project inventory, verify staged and committed blobs, and report whitespace findings before committing.
>
> Commit subject:
> phase-07 storage-engineer: guard whole-run loads and resumes
>
> Return the full commit and parent SHAs, path count, final git status, new gate results and a short English HQ handoff. If a compatibility case still fails, report it before acceptance or staging. Authority ends after local commit verification.

## 2. Work order

### S7: storage-engineer

**Paths:**
- `modules/storage/src/main/scala/scholarchain/storage/replay/GuardedRun.scala`
- `modules/storage/src/test/scala/scholarchain/storage/replay/GuardedRunSpec.scala`
- `modules/storage/STORAGE.md`, the "Guarded run" section only

**Code:** apply the state rules in §1 to the PLANNED/LOADING/FAILED branch (`GuardedRun.scala:558-583`).
- **PLANNED** keeps the create-only write of the TARGETS item.
- **LOADING or FAILED:**
  1. Read the TARGETS item first.
  2. Refuse it if it is absent, unreadable or mismatched. The refusal comes before any TARGETS write,
     lock, guard, dispatch or pointer write.
  3. If it matches, take the existing path: acquire, then guard, then dispatch.
- **VALIDATING, PUBLISHED and ABANDONED:** no behavior change.

**Documentation:**
- State the exact rule for each state.
- Distinguish an interrupted PLANNED run, which may still initialize its targets, from a
  LOADING/FAILED/VALIDATING run whose original targets cannot be verified.
- Name only recovery transitions that `RunState.transitions` supports. Say that no operator state
  change or physical cleanup is authorized.

**Tests:** cover all six seeded states without TARGETS, through `execute`. "Seeded" means the ledger
entry and stage items are created directly, not through `execute`.
- **LOADING and FAILED:** supply a valid alternative target set that would pass the guard if adopted.
  Assert all of the following:
  - the outcome is TargetsRefused;
  - the ledger state is unchanged;
  - no TARGETS item exists afterwards;
  - zero attempted lock mutations, stage dispatches, data writes and pointer writes, counted at
    method entry.
- **PLANNED:** initializes the TARGETS item.
- **VALIDATING:** refused.
- **PUBLISHED:** pointer attempts and lock writes are reported separately, with zero lock writes.
- **ABANDONED:** no pointer write and no lock write.
- **Retain** the positive tests for a fresh run and for a resume whose recorded targets match.

### T5: test-engineer

**Path:** `GuardedRunAdversarialSpec.scala`.

Add the same six seeded states independently, with A/B/C counts at method entry. A/B/C are the
coordination, stage-data and pointer write groups defined in record 033 §3.

### Then

1. Focused suites, run by the orchestrator.
2. R7, a code-reviewer refresh.
3. A new final JDK 17 `check`.
4. Acceptance and the commit, under §1.

**Process rules (carried forward):**
- Edit or Write only.
- Stop on any denial.
- No writes outside the project, no logs, no git writes.
- One sbt process at a time.
