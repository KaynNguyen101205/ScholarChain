# Record 005: T1 report (test-engineer) and orchestrator verification

## 1. T1 report (condensed by the orchestrator, not verbatim)

**Status and scope:**
- STATUS: COMPLETE, received 2026-11-13.
- File created: `LoadLockAdversarialSpec.scala` (1,020 lines). It includes the file-private helpers
  `AdvLock` and `HookPort`, which inject interleavings deterministically at port-call boundaries.
- Independence: the agent states it did not open `LoadLocksSpec.scala` or record 003. Its tests come
  from record 001 §4 and §5.2. It read `LoadLocks.scala` only to compile against the public API.

**Commands:**
- `scalafmtOnly` with a `../../tests/...` relative path: success.
- `LoadLockAdversarialSpec`, three runs:
  - run 1: a compile error in the agent's own test;
  - run 2: 38/39, with the failure in the agent's helper `assertRollbackConsistent` (below);
  - run 3: 39/39.
- `storage/Test/scalafmtCheckAll`: success.
- `storage/test`: 440/440 in 40 suites. The pre-T1 total was 401 tests in 39 suites.

**Results:** no production defect was found and no test fails.

**Coverage (items 1-10 of record 004, mapped to tests):**
- **Overlap:** graph-only overlap has two tests, one with an earlier graph target to exercise
  rollback. There is one index-only test and one disjoint test.
- **Partial acquisition:** classified HeldOnEntry, Adopted, NewlyAcquired then RolledBack, Refused,
  NotAttempted.
- **Same-run retry:** five tests. They include an adoption between the old attempt's rollback read
  and its rollback write, and a different run presenting the holder's token.
- **Lost acknowledgement:** seven tests.
- **Ambiguous rollback or release:** four tests.
- **Terminal release:** refusal in each of absent, PLANNED, LOADING, VALIDATING and FAILED.
  - Release after PUBLISHED and after ABANDONED.
  - FAILED keeps its locks until ABANDONED.
  - An ABANDONED run cannot release a lock that another run took afterwards.
- **Key aliasing:** concatenation collisions; 156 resources injective and decodable; out-of-grammar
  inputs rejected with zero port calls; 11 planted impostor items refused, with no update.
- **Interleavings:** run B's whole acquire injected before every store call of run A's acquire, over
  3 resource-set pairs and 2 retry policies. Exactly one winner each time, and no second holder.
- **Further cases:**
  - invalid tokens and requests are rejected with no store call;
  - a read failure is never treated as FREE;
  - 5 fault kinds × 2 policies × put and update never yield an unconfirmed acquisition;
  - a lost-acknowledgement put still classifies correctly.

**Observed lost-acknowledgement recovery:**
- **1-attempt policy:**
  - The compare-and-set really applied (`faults.persisted` rose). The invocation reported Uncertain
    with `acquired=false`.
  - The rollback was confirmed, giving RolledBack and a FREE store.
  - A same-token retry and then a new-token retry both acquired. The single item ended held by
    (`a-2`, A).
- **Lost acknowledgement on both the acquire and the rollback:**
  - RetainedUncertain, listed in `possiblyHeldByRun`. The store was FREE, because the rollback had
    applied. This is safe but pessimistic.
- **Rollback failed before applying:**
  - The lock stayed held by (`a-1`, A), and run B was refused, naming A.
  - Recovery with `a-2` classified it Adopted(`a-1`). Every lock was held exactly once by (`a-2`, A).
- **4-attempt policy:** NewlyAcquired, confirmed by a `get` after the lost `update`. At a later stop
  it was still NewlyAcquired and was RolledBack. There was no leak.
- **Adoption with a lost acknowledgement:**
  - 4 attempts: Adopted(`a-1`), not rolled back.
  - 1 attempt: not reported held, never rolled back, and listed in `possiblyHeldByRun`.

**Interpretation the agent flagged for the reviewer:**
- **What happens:** with a 1-attempt policy, a newer attempt can adopt between the old attempt's
  rollback read and its rollback write. The old attempt then reports RetainedUncertain, not NotHeld,
  because its condition failed and no retry was left to re-read.
- **Why it is conservative:** record 001 §4.4 says NotHeld when "the item shows another holder", but
  this invocation never re-read the item. RetainedUncertain claims nothing, and the store keeps the
  newer token of the same run.
- **Test change:** the agent relaxed its helper. Under RetainedUncertain it now accepts a store held
  by any attempt of the same run, never by another run.
- With 4 attempts, the result is NotHeld.

**Risks the agent stated:**
- Interleavings are sequential, on one thread, at port-call boundaries. Neither true concurrency nor
  a late-landing unknown write is modeled.
- `acquire` does not consult the ledger, so an ABANDONED run can re-acquire. This relates to the
  wiring and to L2.
- L1 to L4 remain open.

**Process:** no guard block, no log files, no writes outside the project, no git writes.

## 2. Orchestrator verification

**Working tree:**
- `git status --porcelain` shows exactly the S1 state plus the one T1 path.
- The S1 file hashes are unchanged since record 003.

**Hashes**, also in `gates/T1/t1-files.sha256`:
- `LoadLocks.scala` `08828d37…72c8`;
- `LoadLocksSpec.scala` `4f340034…0a32`;
- `STORAGE.md` `795ec60a…77bc`;
- `LoadLockAdversarialSpec.scala` `0e6c45f7…130a`.

**Orchestrator rerun:**
- Command: `storage/Test/scalafmtCheckAll`, then `storage/testOnly
  scholarchain.adversarial.storage.LoadLockAdversarialSpec`.
- Exit 0. 39 run, 39 succeeded. See `gates/T1/testOnly.log`.
