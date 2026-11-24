# Record 026: step 7, full `sbt check` on inventory v2

Author: orchestrator, 2026-11-13/14. Run by the orchestrator, alone. Before the run, no agent sbt
process was active: `ps` showed 0 sbt processes, and the replay JVMs had been stopped.

## Command and outcome

```bash
cd /home/namkhanh/ScholarChain-phase10-services
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check > target/p10l1-gates/check/check-1.log 2>&1
```

- **Exit code 0.** `check-1.exit` reads `check exit=0 seconds=749`, SHA-256
  `e8e30f32ac167689304df8f1ff7dc975ed2f805f306647a9969e75182fb8247c`.
  - The background-task notification reported "exit code -1" because the Claude Code session was
    restarted while the command ran. The command itself wrote the exit file, which records exit 0,
    and sbt logged `[success] Total time: 594 s (0:09:54.0), completed Nov 13, 2026, 11:29:45 PM`.
  - The wall time was 749 s, including sbt startup.
- **Log:** `target/p10l1-gates/check/check-1.log`, SHA-256
  `d3cd6972373b2f585a464caffb69298473907cbc0ecf692356f7d7850618c6d0`. It has 0 lines beginning
  `[error]`.
- **Marker:** `.claude/.last-test-run` = `2026-11-14T05:29:44.881928340Z`, written by `markTestRun`
  and not edited by hand.
- **Snapshot:** inventory v2 (record 025) still matches: `sha256sum -c` reports all 56 match after
  the run. `git status` outside the Phase 10 paths shows only ` M build.sbt`.

## Per-project counts (`markTestRun`)

| Project | Tests | Result | Provenance |
|---|---|---|---|
| contractTests | 912 | Passed | inherited (baseline `46f0428`) |
| core | 1737 | Passed | inherited |
| core212 | 1737 | Passed | inherited |
| entityResolution | 0 | Passed | inherited |
| hadoop | 1980 | Passed | inherited. No deadline failure occurred in this run |
| rag | 580 | Passed | inherited P9. It equals the historical P9 gate I count (580). This is a fresh run in the Phase 10 worktree, not a P9 result |
| **services** | **160** | **Passed** | **new in Phase 10** |
| sparkAnalytics | 97 | Passed | inherited |
| storage | 0 | Passed | inherited |

### Services split by owner

| Owner | Root | Suites | Tests | Source of the count |
|---|---|---|---|---|
| service-engineer | `modules/services/src/test` | 12 | **72** | 160 − 88 |
| test-engineer | `tests/integration/services/src/test` | 8 | **88** | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "services/testOnly scholarchain.servicesit.*"`: exit 0, `Suites: completed 8, aborted 0`, `Tests: succeeded 88, failed 0, canceled 0, ignored 0, pending 0` (`target/p10l1-gates/check/t1-only.log`, SHA-256 `59b98f4edf38226faa0a99bafaae26bbcbc51233d7e0de0f4990bdc19a9baaea`) |

The split agrees with the S1R1 gate as the agent reported it: 72 + 88 = 160, with 0 failed.

A suite-header parse of the parallel `check` log attributes 168 lines to the services suites. sbt
interleaves output from projects that run concurrently, so that figure is not used. The
authoritative total is `markTestRun`'s `services ran 160 tests: Passed`.

## Gate status

Every gate named in record 004 §4 has now been observed:
- the P10-B1 compile and format checks;
- the S1 gate, as part A, part B and the R1 repair;
- the first deliverable, by the orchestrator (O1, then O3 and O4 on later code) and by the runner
  (S1, O2, S1B, S1R1);
- T1;
- CR1, REQUEST_CHANGES, then CR1b, APPROVE;
- `sbt check`, exit 0.
