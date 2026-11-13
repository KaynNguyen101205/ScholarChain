# Record 012: integrated `sbt check` on the P8-L2 code (orchestrator)

Executed by the orchestrator, 2026-11-13 19:08Z-19:19:37Z (13:08-13:19 CST), after the Runs A-D replay
(record 008), as the only sbt process in this worktree. Another session's `sparkAnalytics` sbt JVM ran in
a different checkout (`gates/O-check/before-check.txt`); load average 11.32/17.88/15.91 at the end.

Command: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`

```text
exit=0; 0 "*** FAILED ***" lines; checkScalaBoundary: 9 projects, 27 classpaths, clean
[info] markTestRun: contractTests ran 912 tests: Passed
[info] markTestRun: core ran 1737 tests: Passed
[info] markTestRun: core212 ran 1737 tests: Passed
[info] markTestRun: entityResolution ran 0 tests: Passed
[info] markTestRun: hadoop ran 1980 tests: Passed
[info] markTestRun: rag ran 274 tests: Passed
[info] markTestRun: services ran 0 tests: Passed
[info] markTestRun: sparkAnalytics ran 97 tests: Passed
[info] markTestRun: storage ran 99 tests: Passed
[success] Total time: 677 s (0:11:17.0), completed Nov 13, 2026, 1:19:37 PM
```

- Original log SHA-256 `c6bb54fa687ae6be817863addb23dcdd4212714bfcf996ea997d69a9737bfc61`, archived
  as `gates/O-check/check.log.gz`.
- Marker `.claude/.last-test-run` written by `markTestRun` at 2026-11-13 13:19:36.842 CST. Afterwards 0
  files under `modules/storage/src`, `modules/storage/EMBEDDING-LOCAL.md` and
  `tests/adversarial/embedding/src` are newer than the marker.
- Versus record 051 (P8-L1): rag 241 -> 274 (+33 independent P8-L2 tests: 201 adversarial = 168 + 33),
  storage 82 -> 99 (+17); every other project unchanged.
- Coverage of the final bytes: the last code or test change (P8-S9) precedes the check. The only later
  change is the documentation-only P8-S10 edit of `EMBEDDING-LOCAL.md` at 13:17:29 CST, during the check
  and before the marker; no test reads that document (checked: only comments reference it).
