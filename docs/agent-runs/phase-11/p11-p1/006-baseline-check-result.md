# Record 006: baseline `sbt check` at 234cc8c (before any Phase 11 test)

Author: orchestrator, 2026-11-13. Purpose: record 000 §5, separate existing baseline failures from
new regressions. Run by the main session in the worktree; no test source existed beyond the
baseline, and records 000-005 (docs only) were the only untracked paths.

## Command and inspection

- Inspected before running: `check` = `;checkJdk;checkVersionMirrors;scalafmtCheckAll;scalafmtSbtCheck;checkScalaBoundary;Test/compile;markTestRun`
  (`build.sbt:345-349`). No step makes an AWS or network call (record 001 §7). Dependency
  resolution used the local coursier cache.
- Command (cwd `/home/namkhanh/ScholarChain-phase11-tests`):
  `sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`
- Start 2026-11-13T23:08:46Z, end 2026-11-13T23:20:13Z; sbt reported `Total time: 534 s`.
- Exit code: 0 (`EXIT=0` appended by the wrapper; background task reported exit 0).
- Raw log: `docs/agent-runs/phase-11/p11-p1/logs/006-baseline-check.log`, 41,427 lines,
  SHA-256 `3458dcd0a059e2efe651acedf8924b0610ec6ec0f33f5c2bafd3f9319ab282c3`.

## Observed results (from `markTestRun` lines)

| Project | Tests run | Outcome |
|---|---|---|
| contractTests | 912 | Passed |
| core | 1737 | Passed |
| core212 | 1737 | Passed |
| entityResolution | 0 | Passed |
| hadoop (includes `tests/adversarial/hadoop`) | 1980 | Passed |
| rag | 0 | Passed |
| services | 0 | Passed |
| sparkAnalytics | 97 | Passed |
| storage | 0 | Passed |
| Total | 6463 | — |

Cross-checks in the log: 6463 lines of the form `[info] - <test>` (equal to the total); 0 lines
containing `FAILED ***`; 0 lines containing `!!! CANCELED`, `!!! IGNORED` or `(pending)`. The build
prints no ScalaTest summary line, so failed/canceled/ignored counts are derived from those markers.

## Side effects observed

- `git status --porcelain=v1 --untracked-files=all` after the run: only records 000-005 untracked.
  Build output (`target/`, `.variants/`, `.claude/.last-test-run`) is gitignored. No stray
  directories appeared in the worktree root.
- The Phase 5 checkout status digest is unchanged (record 001 §1).

## Baseline conclusion

Baseline `234cc8c` has zero failing, canceled or ignored tests under `check` with JDK 17. Any
failure seen after slice P1 is new and is attributed to the P1 tests or to the production behavior
they expose.
