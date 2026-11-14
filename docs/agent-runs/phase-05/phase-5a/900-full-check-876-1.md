# Record 900: full offline `sbt check` 876-1 (orchestrator, run alone): exit 0

**Command:** `SBT_TIMEOUT=3600 sh docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh -batch check` on JDK 17, offline.

**Run:** started 2026-11-13T16:45:37Z; `[success] Total time: 2028 s`; exit 0. No other sbt ran in this checkout during the run.

**Output:** `gates/check-876-1/check.out.txt`, SHA-256 `f3a339b2a74a0e384d70add4d3926e47535f324137e5fdcb3ffe298f0882f74f`. It contains 0 `*** FAILED` lines and no path under pool/, the gold root or the private directories.

**Working tree at the start:** HEAD was `main` `f8dc8b4`. The working tree already held every change from order 876:

- the sanitized policy file;
- the D6/D7 DRAFT specs;
- the final reviewed core code (record 891, addendum 2);
- `.gitignore`;
- the dataset changes in progress.

During the run, the working tree was switched to `publication/phase5-sanitized` (`07c494e`). The two trees differ only in the policy file, whose working-tree content was the sanitized one throughout. sbt reads no file under `datasets/` that the dataset-engineer was editing.

## Results by project (`markTestRun`)

| Project | Tests | Result |
|---|---|---|
| contractTests | 2218 | Passed |
| core | 2808 | Passed |
| core212 | 2808 | Passed |
| entityResolution | 160 | Passed |
| hadoop | 2400 | Passed |
| sparkAnalytics | 181 | Passed |
| rag, services, storage | 0 | Passed |

`.claude/.last-test-run` refreshed at 11:20:23 (−06:00).

## Coverage

This gate covers:

- the reviewed D6 DRAFT core code: code review 899 APPROVE, ER consult 898 CONSULT-APPROVE;
- the R-X3 threat tests;
- the rest of the build.

It does not cover the Python dataset suites, which the dataset gate reports separately.
