# Record 014: WO-7C-1 package for human acceptance (orchestrator)

**Not accepted, not staged, not committed.**
- Baseline: HEAD `9dd4f11`, branch `phase-07-storage-local`.
- Authorization: record 001, plus the continuation in record 009.

## 1. Final file scope (uncommitted)

| Path | Owner | Change | SHA-256 |
|---|---|---|---|
| `modules/storage/src/main/scala/scholarchain/storage/dynamodb/LoadLocks.scala` | storage-engineer | new | `7e1610d2134cc1405177c51b63c9a51bf2f02fe2eac6c13abc0508ee98989a7b` |
| `modules/storage/src/test/scala/scholarchain/storage/dynamodb/LoadLocksSpec.scala` | storage-engineer | new | `c6e00561f4e19cf8eb2873026a37edcccb2644c9eef4e821fe8b2a0d40f4e4f3` |
| `modules/storage/STORAGE.md` | storage-engineer | modified: new "Load locks" section only; 96 insertions, 0 deletions | `640f3c207afb708c0e48f36a2665f0e468b7e2120b8cd878af962019c57b740c` |
| `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/LoadLockAdversarialSpec.scala` | test-engineer | new | `677a99b126bf5e2144e878a32e17179a2b682e77874f2c9ebad29a732f07c242` |
| `docs/agent-runs/phase-07/phase-7c/**` | orchestrator (evidence) | records 001-014, `gates/` | — |

**Untouched:**
- RunLedger and its transitions;
- all existing sources, tests and goldens;
- `build.sbt` and `project/`;
- `modules/core` and `core212`;
- hooks, settings and constitutional files;
- other worktrees.

## 2. Results

| Gate | Result | Evidence |
|---|---|---|
| Focused, S1 | 22/22 | `gates/S1` |
| Focused, T1 | 39/39 | `gates/T1` |
| Focused, after S2 | 65/65 (26 + 39) | `gates/S2` |
| Focused, after T2 | 78/78 (26 + 52) | `gates/T2` |
| R1 review | REQUEST_CHANGES: R1-1 MAJOR, R1-2 MINOR, R1-3 MINOR; all fixed | record 006 |
| R2 re-review | **APPROVE**; R2-1 NIT open, non-blocking | record 012 |
| Final Java 17 `check` | **exit 0**, 6,920 tests (storage 457) | record 013 |

## 3. Observed recovery behavior (fake port, same-thread interleavings)

**Lost acknowledgement on the acquiring compare-and-set** (the write really applied):
- With retries, the lock is NewlyAcquired, confirmed by a read.
- With one attempt, it is Uncertain and is never reported acquired. It is then RolledBack, or
  RetainedUncertain if the rollback cannot be confirmed.
- A later same-run invocation recovers it as HeldOnEntry (same token) or Adopted (new token). Each
  lock ends up held once, by that run.

**Concurrency within one run:**
- A same-token invocation that lands first is HeldOnEntry for the slower call. It is not rolled back
  (R1-1).
- A lock retaken from FREE after a failed adoption is NewlyAcquired or Uncertain, and is rolled back
  (R1-2).
- An older attempt's rollback never releases a lock that a newer attempt adopted.

**Release:**
- Refused, with no write, for an absent run and for PLANNED, LOADING, VALIDATING and FAILED.
- After PUBLISHED or ABANDONED, it frees only that run's locks.
- A release that meets another caller's release reports AlreadyFree (R1-3).

**Keys:** the encoding is injective. Out-of-grammar inputs are rejected before any store call, and
impostor items are refused.

## 4. Remaining limitations (open)

- **L1:**
  - Token uniqueness is a caller obligation.
  - Residual: two invocations sharing one token can clash in the Uncertain case. The lock cannot
    remove this with the current primitives.
  - A token must be unique per running invocation.
- **R2-1 (NIT):** the L1 residual wording in STORAGE.md and the scaladoc omits the case where the
  bound ends on the unknown reply itself.
- **L2:** the ledger entry must exist before `acquire`. This belongs to the wiring.
- **L3:** adoption shares protection across live attempts of one run.
- **L4:** there is no lease or expiry.
- **`acquire` does not consult the ledger.** A stray attempt of a terminal run can re-acquire after
  release. This belongs to the wiring.
- **Fake only:** interleavings are same-thread hooks. True concurrency and real DynamoDB behavior are
  NOT RUN.
- **Not wired:** the locks are not wired into any loader, so the serial-loading operating rule stays
  in force.

## 5. Process findings (open, not classified)

- **PD-7C-1:** a guard block on a storage-engineer Bash heredoc whose text contained the
  `LoadLockKeys` key-builder method name (record 008). It is not declared a false positive.
- **PD-7C-2:** the S1 and the early S2 source edits were Bash `python3` heredoc edits within the
  owned paths. The file-tool ownership guard did not check them (records 008, 009).
- **PD-7C-3:** an orchestrator Bash heredoc write of record 013 was denied by the auto-mode
  classifier. Nothing was written, and the record was written with Write (record 013).
- **Harness task files:** the harness created background-task output files under the session's
  `/tmp` tasks directory, for a long agent grep and for the final check run. No agent tool call wrote
  outside the project.
- **PD-7B-1 to PD-7B-4** remain separately tracked.

## 6. Not authorized

- acceptance;
- staging, commit, merge, rebase, push;
- loader wiring, WO-7C-2 or later work orders;
- cleanup;
- AWS or provider calls, or spending.
