# Record 049: final Java 17 `sbt check` on the settled WO-7C-4 snapshot (orchestrator)

## Command

- Command: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`
- Log: `gates/check-7c4/check.log`
- Exit file: `gates/check-7c4/check.exit`, which reads **0**
- Completed: 2026-11-14 07:40:16, after 462 s

## Snapshot integrity

- `gates/check-7c4/pre-check.sha256` is a copy of `gates/T7/t7-files.sha256`. That is the R9-approved
  snapshot: 21 code, test and documentation paths.
- `sha256sum -c` passed before the check and again after it.
- `build.sbt` and `project/` are unchanged against HEAD.

## Results

`markTestRun`, by project:

| Project | Tests | Result |
|---|---|---|
| contractTests | 912 | Passed |
| core | 1737 | Passed |
| core212 | 1737 | Passed |
| hadoop | 1980 | Passed |
| sparkAnalytics | 97 | Passed |
| storage | 579 | Passed |
| entityResolution | 0 | — |
| rag | 0 | — |
| services | 0 | — |

- The log has no `[error]` line.
- **Total: 7,042 tests.** The WO-7C-3 commit (record 039) had 7,020, with storage at 557. The +22 are
  all in storage:
  - S9 module tests;
  - `ProvisionedReleaseAdversarialSpec` (12 tests; its traces begin at log line 2628);
  - adapted and additional adversarial cases.
- The marker `.claude/.last-test-run` was refreshed by `markTestRun`.
