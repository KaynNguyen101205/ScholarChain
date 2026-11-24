# Record 007: work order S2 (storage-engineer), dispatched 2026-11-13

The same storage-engineer instance as S1 was resumed. Authorization, paths and constraints are those
of record 002.

**Input:** record 006, read completely.

**Fixes:**
- **R1-1:** the "possibly moved from FREE by this invocation" state is set only when the reply is
  `Applied` or `UNKNOWN_OUTCOME`.
  - It is cleared on `ConditionFailed` and on any failure that is not an unknown outcome.
  - A read showing `holder == token` with no possibly-applied write of this invocation is
    HeldOnEntry.
  - Preferred implementation: a single "last possibly-applied write" state.
- **R1-2:** a FREE read clears any pending adoption state.
- **R1-3:** `release` marks "may have written" only on `UNKNOWN_OUTCOME`.
- **STORAGE.md:** align the NewlyAcquired row and the rollback-safety sentence with the fix. Add the
  residual same-token ambiguity under L1.
- **LoadLocksSpec:** add tests for the R1-1 interleaving, the R1-2 sequence and the R1-3 concurrent
  release. An existing test may change only where it asserted the old behavior, and every such change
  must be listed.

**Gates:**
1. `scalafmtOnly`.
2. The format checks.
3. `LoadLocksSpec`.
4. `LoadLockAdversarialSpec`. A failure there is reported, not edited.
5. `storage/test`.
6. `git status`.
