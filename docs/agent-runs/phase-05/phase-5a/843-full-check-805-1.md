# Record 843: full offline `sbt check` 805-1 (orchestrator, run alone): exit 0

**Command:** `SBT_TIMEOUT=3600 sh docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh -batch check`, run on JDK 17, offline, with HEAD at `37eb4e5` plus the working tree.

**Timing:** it started at 2026-11-13T07:05:13Z and finished at `[success] Total time: 1759 s`, exit 0.

**Output:** `gates/check-805-1/check.out.txt`, SHA-256 `a8f0c91bc03ee448f76b6804a804db2c1efc8cad2395e9ff8c6c91a5fdf71d21`. It contains no path under `pool/` and no path under the gold root.

**Concurrency:** this was the only sbt process in this checkout while the check ran. One Phase-6 worktree sbt was running elsewhere on the host.

## Tests run, by project (`markTestRun`)

| Project | Tests | Result |
|---|---|---|
| contractTests | 2218 | Passed |
| core | 2724 | Passed |
| core212 | 2724 | Passed |
| entityResolution | 160 | Passed |
| hadoop | 2400 | Passed |
| sparkAnalytics | 181 | Passed |
| rag, services, storage | 0 | Passed |

The marker `.claude/.last-test-run` was refreshed at 01:34:54 (−06:00).

## What this gate covers

- **R-X3 threat tests (record 833):** the 25 new tests run inside `hadoop` (2400). The 4 timing tests that failed under host load in the test-engineer's run all passed here.
- **CF3 D2 unwired core code (record 832):** covered in both build variants (2724 each).
- **Not covered:** the edits domain-engineer is making under order 838 (the EI-v2 draft files and the PC-46 change) started during this run. They are not covered by this gate. A final full check runs after order 838 and its reviews.
