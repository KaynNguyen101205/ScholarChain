# Record 038: R7 code-reviewer refresh of the WO-7C-3 compatibility repair (read-only)

Received 2026-11-14.
- The reviewer used only Read and did not recompute hashes; it relied on `gates/T5/t5-files.sha256`.
- Its findings are reproduced in full below. Its answers are condensed by the orchestrator.

## Verdict

**APPROVE.** Every rule in record 035 §1 holds in the code. The reviewer found two Low findings,
neither blocking.

## The record 035 §1 rules, checked against `GuardedRun.scala`

**PLANNED** (`:577-606`)
- Writes the TARGETS item create-only (`:581`).
- Rejected or Failed ends in TargetsRefused before any lock (`:584-591`).
- Created continues with the declared set, which is exactly what was written (`:592-593`).
- Unchanged reads the item back and continues only on an exact match. Anything else, including a
  failed read, is TargetsRefused (`:594-604`).
- Initializing from PLANNED is sound: `publish` moves PLANNED to LOADING before any dispatch
  (`CrossStore.scala:160-165`).

**LOADING and FAILED** (`:607-636`)
- The TARGETS read is the first store call after the ledger `create` and `read`.
- Left, None or a mismatch ends in TargetsRefused. Before that refusal there is no TARGETS write, no
  lock call, no guard, no `publish`, no transition and no pointer write.
- A match acquires and releases over the recorded set `rs`, not the caller's (`:503-512`, `:475`).

**VALIDATING** (`:554-576`): unchanged.

**PUBLISHED** (`:530-550`)
- Calls `completePointer` with the ledger-matching entry.
- `releaseRecorded` with no recorded set adds a note and makes no release call.

**ABANDONED** (`:551-553`): calls `releaseRecorded` only.

**No remaining adoption or caller-based release.** `release` is reached only with the recorded set,
or with `recorded`, which is set from the item read back or from a PLANNED write that Created it.

**R5 properties:** ordering, bypass closure and counting are unchanged. No regression.

## Tests

**Module suite.**
- The six states are seeded through the raw ledger, using allowed transitions only (`:699-730`).
- **LOADING and FAILED** (`:563-581`):
  - a control run with the same entry and stages publishes, proving the alternative set is valid;
  - `assertSeededRefusal` (`:740-751`) checks: state unchanged, no TARGETS item, no lock item,
    `WriteTally(3,0,0)`, 0 `updateItem`, no data or pointer writes.
- **Unreadable item:** `:583-596`.
- **VALIDATING:** `:611-620`.
- **PUBLISHED** (`:622-639`): pointer 1, kept separate from 0 lock writes.
- **ABANDONED:** `:641-648`.
- **Positive cases kept:** a seeded PLANNED run (`:536-549`), a matching LOADING resume (`:598-609`),
  and the original fresh-run tests.

**Adversarial suite.**
- Seeding is at `:1288-1320`; the spies are confirmed empty at `:1340`.
- **LOADING and FAILED** (`:1398-1445`) use two controls:
  - a matching seeded TARGETS item proceeds;
  - a read-only `PreWriteGuard.check` passes on the alternative plan.
  - The refusal side checks: coordination split `(5,0,0,0)`, no `LOCK#` call, no guard, state and
    stages unchanged, no TARGETS item, no Neptune job.
- **PUBLISHED** (`:1462-1488`): pointer 1 versus 0 lock writes. The legacy locks are still held.
- **ABANDONED:** `:1490-1502`.
- **PLANNED** (`:1376-1396`): TARGETS is written before the first lock write.

**Adapted adversarial assertions** (`:986-989`, `:1265-1268`): limited to what the new rule requires.

## STORAGE.md

- The per-state rules (`1831-1850`) match the code.
- PLANNED is distinguished from unverifiable runs (`1852-1858`).
- Only routes the ledger supports are named (`RunLedger.scala:33-35`).
- No operator change or cleanup is authorized (`1860-1861`).

## Findings (verbatim)

**R7-1 | Low | `modules/storage/STORAGE.md:1847, 1856-1859`**
- **Defect:** the document says an ABANDONED run with no recorded set gets no lock write. It does not
  say what follows from that: any lock already held by such a run stays held indefinitely through
  `execute`, and keeps blocking every other run on those targets. The adversarial test at `:1490-1502`
  demonstrates exactly this with `legacy-1` locks.
- **Failure input:** a legacy or out-of-band run that holds `LOCK#…` items and has no TARGETS item is
  abandoned. A later run on the same graph or index gets LocksNotAcquired forever.
- **Fix:** add one sentence stating that such locks remain held, and that freeing them is outside
  `execute` and not authorized by this order.
- **Owner:** storage-engineer.

**R7-2 | Low | `modules/storage/src/test/scala/scholarchain/storage/replay/GuardedRunSpec.scala:545-547`**
- **Defect:** the comment claims "TARGETS (putItem) precedes the first lock compare-and-set
  (updateItem)", but the assertion only checks `count(putItem) >= 4`. It does not check order. The
  adversarial suite covers the order (`:1387-1389`), so the evidence exists, but this module test's
  assertion does not prove its comment.
- **Failure input:** a reordering that acquired locks before writing TARGETS on a seeded PLANNED run
  would still pass this module test.
- **Fix:** assert that the index of the TARGETS putItem is less than the index of the first `LOCK#`
  write, or drop the comment.
- **Owner:** storage-engineer.

**Carried forward:** R5-1, the stale `PreWriteGuard` scaladoc.

## Orchestrator disposition

**R7-1 and R7-2 are carried forward and not repaired in this snapshot.**
- Both are Low.
- The ordering R7-2 refers to is already proven by the adversarial suite.
- R7-1 describes a limitation that the adversarial test already demonstrates.
- Repairing either would change reviewed files and require another verification and review cycle.
- The human's condition for acceptance is reviewer approval plus a passing final gate. Both
  limitations are recorded in the acceptance record.

**Snapshot:** settled at the `gates/T5/t5-files.sha256` hashes. The new final JDK 17 `check` follows.
