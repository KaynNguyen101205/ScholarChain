# Record 040: Runs A-D replay and integrated check after the PB3/PB4 repairs

Executed by the orchestrator, 2026-11-13. Category: synthetic fixture evidence and local gates only.
Real-data and AWS results: NOT RUN.

## Focused checks preceding the replay (owner gates, logs re-read by the orchestrator)

| Gate | Result | Record |
|---|---|---|
| PB3 reproduction before the repair: `rag/testOnly ...Pb3CommitSelectCrashSpec` | 3 passed, 2 failed (the two correct-behaviour claims) | 037, 038 |
| `storage/test` after P8-S5 | 75/75 | 038 |
| `rag/testOnly scholarchain.adversarial.embedding.*` after P8-S5 | 164/164 (both PB3 claims now pass) | 038 |
| `rag/test` after P8-R4 (first rag/test after P8-S5) | 24 suites, 237/237 | 039 |

## Runs A-D replay (clean local fixture state)

- Runner: `runs/abcd-pb3pb4/run-abcd.sh` (same script as records 011 and 026), driven by
  `gates/O40/replay-and-check.sh`; fresh state directory `target/p8l1-runs/state-pb3pb4` (refused if
  it existed); one sbt process per step; 2026-11-13 16:14:13Z-16:15:41Z; load average 6.68 at start.
- Earlier run evidence preserved separately: `runs/abcd-20261113/` (pre-repair, record 011),
  `runs/abcd-final/` (record 026). Hashes: `runs/abcd-pb3pb4.SHA256SUMS` (25 entries).

| Count | A exp/obs | B exp/obs | C exp/obs | D exp/obs |
|---|---|---|---|---|
| input / unique / duplicate | 6/5/1 = 6/5/1 | 6/5/1 = 6/5/1 | 6/5/1 = 6/5/1 | 6/5/1 = 6/5/1 |
| already current | 0/0 | 5/5 | 1/1 | 4/4 |
| embedding calls | 5/5 | 0/0 | 4/4 | 1/1 |
| vectors written | 5/5 | 0/0 | 4/4 | 0/0 |
| rejected | 0/0 | 0/0 | 0/0 | 1/1 (dimension-mismatch, permanent, 1 attempt) |
| generations created | 5/5 | 0/0 | 4/4 | 1/1 |
| selected generation changed | 5/5 | 0/0 | 4/4 | 0/0 |
| exit | 0/0 | 0/0 | 0/0 | non-zero/2 |

Invariants: Run B left every Run A file byte-identical; Run C changed only the four expected
`selected.json` files; Run D changed no existing file; generations 5, 5, 9, 10; vector keys and
content revisions identical to records 011 and 026. Queries: after C, config A refused
`fingerprint-mismatch` (exit 3), config C unit 1 top-1 with `dropped: []` (exit 0); after D, config C
unit 1 top-1 (exit 0), config D refused (exit 3). New with PB3: every committed generation records
its manifest (fake-hash-a generations by Run A, fake-hash-b by Run C); the failed fake-hash-c
generation has no manifest and is not selectable; no `leftover-excluded` event (no crash in the
fixture). State file bytes differ from records 011/026 only through `generation.json` schema v2
and manifests; counts are unchanged.

## Integrated check (one run)

`sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`, 16:15:41Z-16:28:08Z (732 s):

```text
exit=0; 0 "*** FAILED ***" lines; checkScalaBoundary: 9 projects, 27 classpaths, clean
[info] markTestRun: contractTests ran 912 tests: Passed
[info] markTestRun: core ran 1737 tests: Passed
[info] markTestRun: core212 ran 1737 tests: Passed
[info] markTestRun: entityResolution ran 0 tests: Passed
[info] markTestRun: hadoop ran 1980 tests: Passed
[info] markTestRun: rag ran 237 tests: Passed
[info] markTestRun: services ran 0 tests: Passed
[info] markTestRun: sparkAnalytics ran 97 tests: Passed
[info] markTestRun: storage ran 75 tests: Passed
[success] Total time: 732 s (0:12:12.0), completed Nov 13, 2026, 10:28:08 AM
```

- Original `check.log` SHA-256 `e53c15d5ee6cc7512742f00b548896fcfc4c480c6bff74e9902337c44ccdb916`
  (archived as `gates/O40/check.log.gz`).
- Marker written by `markTestRun`: 2026-11-13 10:28:07.767 CST. After the run, no non-`.md` file under
  build.sbt, project, modules, prompts or tests is newer than the marker.
- Competing sbt processes could not be avoided: at the start, JVMs from other sessions were running in
  `~/ScholarChain-phase06` and `~/ScholarChain` (`gates/O40/before-check.txt`); load average 12.92
  before, 10.65/17.14/14.95 after. Hadoop passed; no deadline was changed.
- Documentation-only edits P8-S6 and P8-R5 (record 042) landed during the check. Neither file is read
  by any test or code, so the check covers the final implementation and test bytes.
