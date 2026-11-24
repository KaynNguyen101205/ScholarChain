# Record 032: final Java 17 `sbt check` on the settled WO-7C-3 snapshot (orchestrator)

**Command:**
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`, run from the worktree root.
- Log: `gates/check-7c3/check.log`.
- Exit file: `gates/check-7c3/check.exit`, which holds **0**.
- Completed 2026-11-14 00:30:04, after 501 s.

**Snapshot:**
- `gates/check-7c3/pre-check.sha256` is a copy of `gates/S6/s6-files.sha256`, the snapshot R5 and R6
  reviewed. It covers the 11 code, test and documentation paths.
- `sha256sum -c` passed before the check and again after it.
- `build.sbt` and `project/` are unchanged against HEAD.

**`markTestRun` results:**

| Project | Tests | Result |
|---|---|---|
| contractTests | 912 | Passed |
| core | 1737 | Passed |
| core212 | 1737 | Passed |
| hadoop | 1980 | Passed |
| sparkAnalytics | 97 | Passed |
| storage | 543 | Passed |
| entityResolution, rag, services | 0 each | Passed |

- The log has no `[error]` line.
- Total: **7,006** tests. At `aae84ab` (record 022) the total was 6,978, with storage at 515.
- The +28 is entirely in storage: `GuardedRunSpec` (12), `GuardedRunAdversarialSpec` (14), and the
  adapted `CrossStoreAdversarialSpec`, which grew by 2 tests.

**Test marker:** `markTestRun` refreshed `.claude/.last-test-run` at 00:30:04. No one edited it by
hand.

**Where the traces are:** the adversarial traces printed by `info(…)` start at log line 948
(`GuardedRunAdversarialSpec:`) and run in this order:

| Test | Offset from line 948 |
|---|---|
| T1a | +2 |
| T1b | +23 |
| T1c | +44 |
| T2 | +64 |
| T3(i) | +175 |
| T3(ii) | +435 |
| ABANDONED | +701 |
| terminal replay | +905 |
| rejections | +1035 |
| changed target set | +1064 |
| pointer recovery (crash) | +1165 |
| pointer recovery (matching pointer) | +1277 |
| pointer recovery (conflicting pointer) | +1390 |
| pointer recovery (unresolved write) | +1505 |

The module suites start at `GuardedRunSpec:` (line 2700) and `CrossStoreAdversarialSpec:` (line 3450).
