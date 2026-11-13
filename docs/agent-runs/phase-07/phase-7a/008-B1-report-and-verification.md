# Record 008: B1 report (build-engineer) and orchestrator verification

## 1. build-engineer report (summary of its contract fields)

STATUS COMPLETE. FILES MODIFIED: `build.sbt` only (+10/-1). The `storage` project gains
`Test / unmanagedSourceDirectories` `tests/adversarial/storage/src/test/scala` and
`Test / unmanagedResourceDirectories` `tests/adversarial/storage/src/test/resources`, mirroring the
hadoop wiring. No `tests/**` directory was created. No ledger or dependency change. NEXT GATE:
code-reviewer (R1) on the `build.sbt` diff; test-engineer can add `tests/adversarial/storage/**`.

## 2. Orchestrator verification (observed)

Gate files copied from the git-ignored `target/phase7a-gates/B1/` into `gates/B1/` with timestamps kept.

| Command (worktree root, JDK 17) | Exit | Observed |
|---|---|---|
| `sbt … scalafmtSbtCheck` | 0 | `[success]` |
| `sbt … storage/Test/compile` | 0 | `[success]` |
| `sbt … "show storage/Test/unmanagedSourceDirectories" "show storage/Test/unmanagedResourceDirectories"` | 0 | both adversarial roots listed |
| `sbt … check` | 0 | `[success] Total time: 779 s`, 2026-11-12 23:01:12 |

`check.out.txt` SHA-256 `2f073060859d21fc0f861c35dbc2099a2a0e32a47a98a2afd8771191c78c67d7`:
6,463 `[info] - ` lines, 0 `*** FAILED ***`, 0 `[error]`; `checkScalaBoundary: 9 projects, 27
classpaths, clean`; markTestRun per project: contractTests 912, core 1737, core212 1737,
entityResolution 0, hadoop 1980, rag 0, services 0, sparkAnalytics 97, storage 0 (sum 6,463).
Storage ran 0 tests because no storage tests exist yet. Marker mtime 23:01:11 > `build.sbt` 22:46:40.
`build.sbt` SHA-256 after B1: `31b158f0ea5e4d43d76d3917405ddfbe3392a23465a3da934afa1f22ea291e94`;
diff stored as `gates/B1/build.sbt.diff`.

## 3. Correction to the orchestrator's earlier status

The orchestrator first took PID 720003 (an offline `sbt check`) for B1's run. It was another
session's `sbt check` in `/home/namkhanh/ScholarChain`; that checkout's marker changed at 22:53.
This session did not start it.

## 4. Phase 5 checkout moved after record 005 (concurrent Phase 5 activity, read-only observation)

`/home/namkhanh/ScholarChain` HEAD is now `37eb4e5bf53406090e9ae42c1b41ad111adce57d`: six commits
on `main` at 2026-11-12 22:56:04-05 -0600 (`ce9e030`, `ba0e1e4`, `2b97a83`, `00b107c`, `3861ff4`,
`37eb4e5`), by another session. Tracked diff and index now empty; status 813 lines. No path under
`modules/storage`, `tests/adversarial/storage`, `build.sbt`, `project/`, or phase-07 appears in
those commits or the status. Record 005's hash comparison is therefore valid only up to its own
time; the later change is Phase 5's own work, not a Phase 7 action.

Merge note: `ba0e1e4` changes `modules/core` ("additive GuardVariant evaluation"). Phase 7 is on
`234cc8cc`; its storage code must be re-validated against the core on `main` at merge time.
