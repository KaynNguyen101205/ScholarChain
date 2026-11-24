# Record 022: final Java 17 `sbt check` on the settled WO-7C-2 snapshot (orchestrator)

**Command:** `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`, run from the worktree root.
- Log: `gates/check-7c2/check.log`.
- Exit file: `gates/check-7c2/check.exit`, value **0**.
- Completed 2026-11-13 22:58:00, after 979 s.

**Snapshot integrity:**
- The pre-check freeze, `gates/check-7c2/pre-check.sha256`, equals `gates/S4/s4-files.sha256`. That is
  the snapshot approved by R4, together with the R3-approved files that did not change.
- `build.sbt` and `project/` are unchanged against HEAD.
- After the check, `sha256sum -c` reports 4/4 OK.

**Results** (from `markTestRun`):
- Per project:
  - contractTests: 912;
  - core: 1737;
  - core212: 1737;
  - hadoop: 1980;
  - sparkAnalytics: 97;
  - storage: 515;
  - entityResolution, rag and services: 0 each.
- Every project reports Passed. The log has no `[error]` line.
- Total: 6,978 tests.
  - At the WO-7C-1 commit (record 013) the total was 6,920, with storage at 457.
  - The difference is +58, all in storage: `PreWriteGuardSpec` 27 and `PreWriteGuardAdversarialSpec` 31.

**Marker:** `.claude/.last-test-run` was refreshed by `markTestRun` at 22:58:00. No one edited it by
hand.

**Process:** every authored record in this order was written with the Write tool. No denial occurred
in WO-7C-2.
