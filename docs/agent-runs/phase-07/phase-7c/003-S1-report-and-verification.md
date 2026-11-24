# Record 003: S1 report (storage-engineer) and orchestrator verification

## 1. S1 report (condensed by the orchestrator, not verbatim)

**Status and scope:**
- STATUS: COMPLETE, received 2026-11-13. Build variant: `storage` only.
- Files created:
  - `LoadLocks.scala` (665 lines);
  - `LoadLocksSpec.scala` (651 lines).
- Files modified: `STORAGE.md`, which gains a new `## Load locks` section (82 insertions, 0
  deletions). No golden marker is involved.

**Commands:**
- **Formatting:**
  - `scalafmtOnly` with repository-relative paths exited 1, because the plugin resolves the path
    against the module. This was not a guard block.
  - Rerun with module-relative paths: exit 0.
  - `storage/scalafmtCheckAll` and `storage/Test/scalafmtCheckAll`: exit 0.
- **`LoadLocksSpec`:**
  - First run: 21/22. The failure was in a test clue only: a null clue raised
    `NullArgumentException`. The agent fixed the clue.
  - Final run: 22/22, exit 0.
- **`storage/test`:** 401/401 in 39 suites, exit 0. The Phase 7B baseline was 379 tests in 38
  suites, so the increase is only the new suite.

**Design choices the agent made and stated:**
- **Component grammar** `load-lock-component-v1`: 1 to 63 characters, first `[a-z0-9]`, then
  `[a-z0-9._-]`. `#` is excluded.
- **Key:** `pk = LOCK#<GRAPH_TARGET|VECTOR_INDEX>#<components joined by #>`, `sk = HOLDER`.
  - It is injective because each kind has a fixed component count and no component contains `#`.
  - `LoadLockKeys.resourceOf` is a tested left inverse of `key`.
- **Token grammar** `load-lock-attempt-token-v1`: 1 to 128 characters, first `[A-Za-z0-9]`, then
  `[A-Za-z0-9._:-]`, and never `FREE`.
- **Item:**
  - `recordType=load-lock-v1`;
  - identity fields;
  - `contentHash` over identity only;
  - `holder`;
  - `holderRun`, NULL when FREE, because the port's update cannot remove an attribute.
- **Validation on every read:**
  - recordType, key, kind, components and hash are checked;
  - a held lock without a valid `holderRun`, or a FREE lock with one, is refused and never treated
    as free.
- **Classifications:** NewlyAcquired, HeldOnEntry, Adopted, Uncertain, AdoptionUncertain, Refused,
  Failed, NotAttempted.
  - AdoptionUncertain is an addition beyond record 001 §4.3. It is never rolled back.
- **Rollback results:** RolledBack, NotHeld, RetainedUncertain.
- **Release outcomes:** Released, AlreadyFree, NoLockItem, Refused, Failed.
- **Attempt tracking:** `acquireOne` runs its own loop on the shared `Retrier` and tracks
  `sentFromFree`, `adoptedFrom` and unresolved writes.
  - `holder == token` counts as HeldOnEntry only when this invocation has sent no write.
  - Once any adoption has been sent, a later `holder == token` is classified Adopted, not
    NewlyAcquired. That lock is retained.

**Observed lost-acknowledgement outcomes (the fake applies the CAS, then returns UNKNOWN_OUTCOME):**
- **Retries (maxAttempts 4):** NewlyAcquired, confirmed by a read-back.
- **maxAttempts 1:**
  - `acquired=false`, and the resource is Uncertain.
  - The update log shows holder `t-1` and then FREE, so the holder really was changed.
  - It was RolledBack. The next same-run invocation acquired cleanly: exactly 2 items, `holderRun=R`.
- **maxAttempts 1 with the rollback failing:**
  - RetainedUncertain, with `possiblyHeldByRun=[gA]`.
  - The same token then gives HeldOnEntry; a new token gives Adopted(`t-1`).
- **Adoption with a lost acknowledgement (maxAttempts 1):** AdoptionUncertain. No rollback write.
- **Rollback with a lost acknowledgement:**
  - maxAttempts 1: RetainedUncertain, even though the item is in fact FREE. It is never reported FREE
    unconfirmed.
  - Retries: RolledBack, confirmed by a read.

**Release refusals tested:**
- Release is refused, with an unchanged write count, for an absent run and for PLANNED, LOADING,
  VALIDATING and FAILED.
- After ABANDONED or PUBLISHED, only this run's locks are released.

**Open:**
- L1 to L4 remain open and are listed in STORAGE.md.
- Risk named by the agent: `acquire` does not consult the ledger, so a stray attempt of a terminal
  run could re-acquire after release. This belongs with the loader wiring.

**Tool-harness note from the agent:**
- One read-only grep ran longer than 120 s, and the Claude Code harness moved it to a background
  task.
- The harness captured its output in its own task file under `/tmp/claude-1000/…/tasks/`.
- The agent states it created no file outside the project.

## 2. Orchestrator verification

**Working tree and files:**
- `git status --porcelain` shows exactly ` M modules/storage/STORAGE.md`, the two new Scala files,
  and `docs/agent-runs/phase-07/phase-7c/`. No other path changed.
- `git diff --stat`: `STORAGE.md`, 82 insertions, 0 deletions, with no deleted line.
- Hashes match the agent's report, recorded in `gates/S1/s1-files.sha256`:
  - `LoadLocks.scala` `08828d37…72c8`;
  - `LoadLocksSpec.scala` `4f340034…0a32`;
  - `STORAGE.md` `795ec60a…77bc`. The pre-S1 hash was `aea438e4…282b`.

**Orchestrator rerun:**
- Command: `storage/scalafmtCheckAll`, `storage/Test/scalafmtCheckAll`, then `storage/testOnly
  scholarchain.storage.dynamodb.LoadLocksSpec`.
- Exit 0. 22 tests, 22 succeeded. See `gates/S1/testOnly.log` and `testOnly.exit`.

**Process observation, stated as fact without classification:**
- **Harness task file:** the background task file is written by the Claude Code harness, not by an
  agent tool call. It is recorded here for transparency.
- **Read-only access inside the project:** the agent read the Phase 7B gate log under
  `modules/storage/target/`, which is inside the project.
- **Guard blocks:** none reported.
