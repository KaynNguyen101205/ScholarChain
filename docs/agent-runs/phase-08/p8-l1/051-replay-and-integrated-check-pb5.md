# Record 051: focused checks, Runs A-D replay and integrated check after the PB5 repair

Executed by the orchestrator, 2026-11-13. Category: synthetic fixture evidence and local gates only.
Real-data and AWS results: NOT RUN.

## Focused checks (owner gates, logs re-read by the orchestrator)

| Gate | Result | Record |
|---|---|---|
| Independent PB5 reproduction before the repair (`rag/testOnly scholarchain.adversarial.embedding.*`) | 167 passed, 1 failed (the PB5 claim: fa served R2 under obsolete `chk1:f9f5e501...`, documentType `researcher-profile`) | 048 |
| `Pb5CarriedIdentitySpec` before the repair (storage-engineer baseline) | 3 passed, 1 failed | 049 |
| `storage/test` after P8-S8 | 13 suites, 82/82 | 049 |
| `rag/testOnly scholarchain.adversarial.embedding.*` after P8-S8 | 17 suites, 168/168 (PB5 4/4 via the blocked branch; PB1 control and PB3 suites pass) | 049 |
| `rag/test` after P8-R6 (comment-only change; includes all adversarial suites) | 25 suites, 241/241 | 050 |

## Runs A-D replay (clean local fixture state)

`gates/O51/replay-and-check-pb5.sh` -> `runs/abcd-pb5/run-abcd.sh`; fresh state
`target/p8l1-runs/state-pb5`; 17:03:38Z-17:06:25Z; load average 30.88 at start. Earlier evidence kept
separately (`runs/abcd-20261113/`, `runs/abcd-final/`, `runs/abcd-pb3pb4/`). Hashes:
`runs/abcd-pb5.SHA256SUMS` (25 entries).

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

Invariants: Run B left Run A state byte-identical; Run C changed only the four expected
`selected.json` files; Run D changed no existing file; generations 5, 5, 9, 10; keys and revisions
identical to records 011, 026 and 040. Queries: after C, config A refused `fingerprint-mismatch`
(exit 3), config C unit 1 top-1 (exit 0); after D, config C unit 1 top-1 (exit 0), config D refused
(exit 3). Every state file after each run is byte-identical to the PB3/PB4 replay (record 040),
excluding event logs (which carry timestamps): the PB5 change does not alter A-D behaviour, as
expected (no run has a chunk absent from its input).

## Integrated check (one run, covering the final executable bytes)

`sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`, 17:06:25Z-17:25:21Z (1,109 s):

```text
exit=0; 0 "*** FAILED ***" lines; checkScalaBoundary: 9 projects, 27 classpaths, clean
[info] markTestRun: contractTests ran 912 tests: Passed
[info] markTestRun: core ran 1737 tests: Passed
[info] markTestRun: core212 ran 1737 tests: Passed
[info] markTestRun: entityResolution ran 0 tests: Passed
[info] markTestRun: hadoop ran 1980 tests: Passed
[info] markTestRun: rag ran 241 tests: Passed
[info] markTestRun: services ran 0 tests: Passed
[info] markTestRun: sparkAnalytics ran 97 tests: Passed
[info] markTestRun: storage ran 82 tests: Passed
[success] Total time: 1109 s (0:18:29.0), completed Nov 13, 2026, 11:25:21 AM
```

- Original `check.log` SHA-256 `a17a553173a97c5c45194eb8ccbb9c0d4801768d54f753429aa7bfcbf83e4786`
  (archived `gates/O51/check.log.gz`).
- Marker written by `markTestRun`: 2026-11-13 11:25:21.382 CST. Afterwards no non-`.md` file under
  build.sbt, project, modules, prompts or tests is newer than the marker.
- Contention: sbt JVMs from other sessions were running in `~/ScholarChain`,
  `~/ScholarChain-phase06` and `~/ScholarChain-phase07-storage` (`gates/O51/before-check.txt`);
  load average 35.47 before, 26.64/32.21/33.59 after. Hadoop passed; no deadline was changed.
