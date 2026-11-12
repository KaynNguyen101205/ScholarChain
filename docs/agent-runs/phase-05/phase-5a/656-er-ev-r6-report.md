# Record 656: entity-resolution-engineer 5A-ER-EV-R6: one attempt at a time; review 653 A–D and I1–I3 (order 654)

Stored by the orchestrator.

**Orchestrator verification (observed):**
- EV aa075357… → **4f2f9966f47407b76146c2327380920a934b80202013df9976ed0affb28fd732**, bom 0.
- A byte comparison with the R5 snapshot shows the Status row (line 7) and the acceptance-procedure row (line 10) are **identical**.
- The R5 → R6 diff is `656-ev-r5-r6.diff` (62 changed lines).

## Owner's changes

- **Concurrency (A, I2).** The path checks run in three parts:
  1. locations;
  2. a non-blocking exclusive `FileChannel.tryLock` on `attempts.jsonl`, held for the whole attempt; an absent private directory is created and the log created empty; a second process refuses with a console code and touches nothing;
  3. contents, checked under the lock.
  Per-append locking and the concurrent-number race text are removed.
  - **Stated deviation:** the lock comes after the location checks and before the contents checks, rather than after all checks. Otherwise I2 would stay open.
- **B.** E3 refuses when anything exists at the report location; the location rules refuse a location that contains, is inside or equals the private, return or gold directories.
- **C.**
  - Staging is created with `createDirectory` and named `er-eval-staging-<16 hex of the authorization SHA-256>-attempt-NNN`;
  - before the rename, the tool checks the exact file set and hashes;
  - the tool removes only files it copied, by name, then its own directory, never recursively;
  - leftovers are never committed, cited or read;
  - E8 has the orchestrator record a listing before any commit.
- **D.** Every authorization citing a freeze manifest names the same report location, and E1 records that no report has been published under it. §9: no second report under the same freeze; a breach is labeled "not held-out", is never cited, and is recorded.
- **I1.** The publishing attempt lists itself as "publishing: this report".
- **I3.** Every `Throwable` on every thread: a top-level catch, plus a default uncaught-exception handler.

## Owner risks

- The runner code predates R5 and R6 and must be revised (order 643, updated below).
- The lock is advisory (stated in the text).
- §9 does not explicitly label a report under a **new** freeze manifest, made after a published result, as not held-out; it could be read as a second held-out claim. Flagged for the review.

**Next:** narrow code-reviewer re-check of R6 (order 657). Order 643 is to be dispatched against the final EV.
