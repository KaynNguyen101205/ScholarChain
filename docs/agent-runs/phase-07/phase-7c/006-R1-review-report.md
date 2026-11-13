# Record 006: R1 code-reviewer verdict on the WO-7C-1 delta (read-only)

Received 2026-11-13. The reviewer used only Read and Grep, ran no commands and observed no tests.
Findings are reproduced in full. The answers to the review questions are condensed by the
orchestrator.

**VERDICT: REQUEST_CHANGES**

## Findings

**R1-1 | MAJOR | `LoadLocks.scala:498-500, 526, 483-484`**

*Defect:*
- `sentFromFree = true` is set before the FREE compare-and-set returns, and a `ConditionFailed`
  reply never clears it.
- `ConditionFailed` proves this invocation's write did not apply. Even so, a later read showing
  `holder == token` is classified `NewlyAcquired` and gets rolled back.
- That contradicts the code's own definition at lines 140-143: confirmed "by an applied
  compare-and-set or by a read ... after an unknown outcome".
- Same-attempt re-invocation with the same token is a supported case (§5.2), so a caller retry that
  overlaps a slow first call can reach this.

*Failure input:*
1. Run R, token T, resources [X, Y]. Invocation I1 reads X FREE and sends its CAS.
2. Before that CAS lands, invocation I2 (same R and T, for example a client-timeout retry) acquires X
   and Y, returns `acquired = true` and starts writing.
3. I1's CAS gets `ConditionFailed`. I1 re-reads Held(T, R) and classifies X as `NewlyAcquired`.
4. I1 then stops at Y, for example because its reads of Y fail transiently until the bound, giving
   `Failed`.
5. I1's rollback CAS on `holder == T && holderRun == R` applies and frees X while I2 is still writing
   under it.
6. Another run can then acquire X, so two writers hold one resource.

*Fix:*
- Set the "this invocation may have written from FREE" flag only when the reply is `Applied` or
  `UNKNOWN_OUTCOME`.
- Clear it on `ConditionFailed` and on any failure that is not an unknown outcome.
- A read showing `holder == token` with no possibly-applied write of this invocation is
  `HeldOnEntry`.
- Add a test with the concurrent same-token `ConditionFailed` interleaving: HookPort
  `beforeNth("update", key, 1)` running a same-token acquire.
- If the residual Uncertain plus same-token ambiguity is accepted, record it under L1 in STORAGE.md.

*Owner:* storage-engineer (code and LoadLocksSpec). test-engineer may add the adversarial case.

**R1-2 | MINOR | `LoadLocks.scala:530-531, 498-512, 522-523, 550-551`**

*Defect:*
- `adoptedFrom` is sticky. It is set when an adoption is tried, and it is never reset when a later
  read in the same loop shows FREE.
- A lock this invocation then takes from FREE is reported as `Adopted(previous)`, or as
  `AdoptionUncertain` at the bound, and is never rolled back.
- That breaks §4.3's "re-read and reclassify" and §4.4's rule to roll back what this invocation moved
  from FREE. It also names an attempt that no longer held the lock.
- It errs toward retaining the lock, and the lock is reported, so no other attempt loses its
  protection. The cost is an avoidable leak.

*Failure input:*
1. Run R. Attempt t-old holds X, and Y is held by run S.
2. t-new calls `acquire([X, Y])`, reads Held(t-old, R) and sets `adoptedFrom = Some(t-old)`.
3. The adoption CAS gets `ConditionFailed`, because t-old's rollback freed X.
4. The retry reads FREE and sends the FREE CAS. Its acknowledgement is lost after it applied.
5. The next read shows Held(t-new, R), which gives `Adopted("t-old")`.
6. Y is Refused, and X stays held by t-new after a failed acquire.
7. With a 1-attempt policy and the FREE CAS outcome unknown, the result is `AdoptionUncertain`
   instead of `Uncertain`, and X is not rolled back.

*Fix:*
- On a read that shows FREE, set `adoptedFrom = None`.
- Better: track a single "last possibly-applied write kind" (FreeCas or Adoption(prev)), update it as
  in R1-1, and classify from it.
- Add tests for both sequences.

*Owner:* storage-engineer.

**R1-3 | MINOR | `LoadLocks.scala:625, 633-641`**

*Defect:*
- `release` sets `wrote = true` before the update, and never clears it on `ConditionFailed` or on a
  failure that is not an unknown outcome.
- A later FREE read then reports `Released`. The doc at line 259 defines that as "This call set the
  lock FREE", but another caller freed it.
- This is a reporting inaccuracy only. No lock is wrongly written.

*Failure input:*
1. Run R is ABANDONED. Two concurrent `release(R, [X])` calls both read Held(T, R).
2. Call 2 frees X.
3. Call 1's CAS gets `ConditionFailed`. It re-reads FREE and returns `Released` instead of
   `AlreadyFree`.

*Fix:* set `wrote` only on an unknown-outcome reply. An `Applied` reply returns directly.

*Owner:* storage-engineer.

## Answers (condensed)

**Q1, Safety:**
- The only rollback and release writes are at lines 581 and 637. Both are conditioned on token, run
  and hash.
- Except for R1-1, no path frees another attempt's lock.
- "Acquired", "Released", "RolledBack" and "AlreadyFree" each need an `Applied` reply or a
  confirming read.
- Malformed, impostor and unreadable items are never treated as free.

**Q2, Partial acquisition:** only NewlyAcquired and Uncertain locks are rolled back. The tracking
flaws are R1-1 and R1-2.

**Q3, Release:**
- Release refuses, with no lock write, on a ledger read error, an absent run, or any state outside
  {PUBLISHED, ABANDONED}. FAILED keeps its locks.
- The CAS uses the observed token and this run.
- `ledger.read` is not retried, which fails closed.

**Q4, Keys:** the encoding is injective, with `resourceOf` as its left inverse. The grammar is
checked before any store call, and identity and hash are checked on every decode.

**Q5, Retry:** every loop goes through `Retrier.run`, and there is no unbounded loop.

**Q6, Conformance:**
- Apart from R1-1 and R1-2, the code matches §4.
- RunLedger transitions are unchanged.
- The orchestrator must confirm that the STORAGE.md diff is only the new section (lines 1587-1668).

**Q7, test-engineer's interpretation:** acceptable, not a defect. With one attempt, no read confirmed
another holder, so RetainedUncertain is the conservative result.

**Q8, Test quality:**
- Both suites assert the stored holder state for every row in §5.2.
- These mutants are killed:
  - dropping the token from the rollback condition (`LoadLockAdversarialSpec.scala:385`);
  - treating HeldOnEntry as rollback-able (`LoadLocksSpec.scala:332`,
    `LoadLockAdversarialSpec.scala:309`);
  - skipping the ledger check (`LoadLocksSpec.scala:584-606`, `LoadLockAdversarialSpec.scala:663-681`).
- Gap: no test covers the R1-1 or R1-2 interleavings.

**Q9, STORAGE.md:**
- It is accurate, states L1-L4 as open, and keeps the serial-loading rule.
- The NewlyAcquired row at line 1624 must change with the R1-1 fix.
- The sentence at lines 1638-1640 assumes that R1-1 is fixed and that L1 holds.

**Risks:**
- A residual same-token clash remains in the Uncertain case: a lost acknowledgement that did not
  apply, then the bound runs out, then a rollback. It cannot be removed with the current primitives.
  Document it under L1.
- `acquire` does not consult the ledger. This belongs to the wiring.

## Orchestrator disposition

- All three findings are within the WO-7C-1 paths and scope, so they are routed for fixing before the
  final check:
  - **S2 (storage-engineer):** R1-1, R1-2, R1-3, the STORAGE.md wording, and module tests.
  - **T2 (test-engineer):** adversarial cases for the R1-1 and R1-2 interleavings.
  - **R2:** re-review.
- Q6 is confirmed by the orchestrator: `git diff --stat` for STORAGE.md shows 82 insertions and 0
  deletions (record 003 §2).
- Q7 is accepted as conservative.
