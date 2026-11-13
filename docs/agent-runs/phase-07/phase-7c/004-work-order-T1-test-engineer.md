# Record 004: work order T1 (test-engineer), dispatched 2026-11-13

The dispatched text is summarized faithfully below.

**Inputs.** Record 001, read completely: §1 authorization, §2 findings, §4 specification and §5.2
outcomes.
- Tests are derived from that specification.
- The agent may read the public API of `LoadLocks.scala` and the existing storage sources and fakes.
- For independence, it must not open `LoadLocksSpec.scala` or record 003.

**Path, and nothing else.** `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/LoadLockAdversarialSpec.scala`
(new).
- No production, test, golden or build change.
- A defect it finds is kept as a failing test and reported, not fixed.

**Required coverage:**
1. Graph-only overlap.
2. Index-only overlap.
3. Disjoint resources.
4. Partial acquisition mixing held-on-entry, adopted, newly acquired and refused resources.
5. Same-run retry with the same token and with a new token. The older attempt's rollback must not
   release the adopted lock.
6. A lost acknowledgement on a compare-and-set that really changes the holder:
   - with a single-attempt policy, the lock is not reported as confirmed;
   - the reported result must equal the store state;
   - the same-run recovery is safe;
   - with retries, acquisition is confirmed only by a read.
7. An ambiguous rollback or release outcome is never reported free without confirmation.
8. Terminal-release refusals (absent run, PLANNED, LOADING, VALIDATING, FAILED) and releases after
   PUBLISHED and after ABANDONED.
9. Key aliasing, including concatenation collisions, separator-bearing inputs, graph-versus-index
   text, and a pre-planted item with a different identity.
10. Two-run interleavings: never two holders.

**Constraints:** identical to S1 (record 002):
- no writes outside the project and no log files;
- a guard block means stop and report;
- no AWS or git mutation;
- one sbt process at a time, on JDK 17.

**Gates:**
1. Format the file.
2. `storage/Test/scalafmtCheckAll`.
3. `storage/testOnly scholarchain.adversarial.storage.LoadLockAdversarialSpec`.
4. `storage/test`. The pre-T1 total was 401 tests in 39 suites.
5. `git status --porcelain`.
