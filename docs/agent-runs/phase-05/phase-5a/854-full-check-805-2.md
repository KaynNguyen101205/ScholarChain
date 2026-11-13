# Record 854: final full offline `sbt check` 805-2 (orchestrator, run alone): exit 0

**Command.** `SBT_TIMEOUT=3600 sh docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh -batch check`, run on JDK 17, offline, from HEAD `37eb4e5` plus the working tree.

**Timing and result.** The check started at 2026-11-13T08:23:08Z and ended with `[success] Total time: 10284 s`, exit 0.

**Output.** `gates/check-805-2/check.out.txt`, SHA-256 `5aa0778dac1e50e3a8b0e85c6b3f824dd0eea9903b7482c0534fef8a279267e6`. It contains 0 `*** FAILED` lines, and no path under `pool/` or the gold root.

**Concurrency and run time.** This was the only sbt process in this checkout while it ran. sbt runs in the Phase-6/7/8 worktrees elsewhere on the host loaded the machine, which explains the long wall time.

**Source state.** The check ran against the final order-805 source. The three main files of order 838 have the hashes recorded in record 844: `abbabb44…`, `4ef49436…` and `7ff5fdd5…`.

## Tests run, by project (`markTestRun`)

| Project | Tests | Result |
|---|---|---|
| contractTests | 2218 | Passed |
| core | 2759 | Passed |
| core212 | 2759 | Passed |
| entityResolution | 160 | Passed |
| hadoop | 2400 | Passed |
| sparkAnalytics | 181 | Passed |
| rag, services, storage | 0 | Passed |

`markTestRun` refreshed `.claude/.last-test-run` at 05:14:53 (−06:00).

## What this gate covers

- **Unwired DRAFT core code (records 832 and 844).** Both build variants pass, with 2759 tests each. The condition attached to review 850's Part A APPROVE is now met.
- **R-X3 threat tests (record 833).** These run inside the 2400 hadoop tests.
- **The rest of the build.** Everything else in the repository-wide definition of done.

## Earlier run that does not count

The domain-engineer started its own full check at about 06:50Z. It ended with 2 hadoop timing failures, both caused by a DblpExtractJob deadline under host load (load average about 41):

- `LocalGraphExportRunnerSpec`
- `ResolutionGateFifoSpec`

Neither suite was changed by order 805, and that run did not write the marker. It is not the gate of record.
