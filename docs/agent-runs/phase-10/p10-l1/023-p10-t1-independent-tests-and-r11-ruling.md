# Record 023: P10-T1, independent tests by test-engineer, and the R11 ruling

Author: orchestrator, 2026-11-13. Work order: record 004 §4 step 5. Owner: test-engineer. The tests
were derived from records 000-016 and from the public entry points in `src/main`. Per the order,
test-engineer did not read `modules/services/src/test`.

## Result

The full report is `tests/integration/services/target/P10-T1-report.md`, SHA-256
`1c9ed5f5d5b8988968c55fdfcf29a7d00e5997f6bd4356d4237c04e9df52b751`.

- **Files:** 8 sources under
  `tests/integration/services/src/test/scala/scholarchain/servicesit/`: `Harness`,
  `AssignmentCasesIT`, `LifecycleEvidenceIT`, `GraphApiIT`, `IdempotencyIT` (which includes
  `IdempotencyReleaseIT`), `P9MappingIT`, `TransportIT` and `StartupAndLogsIT`. No production file
  was edited.
- **Gate:** `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 services/test` exited **1**. The log
  is `tests/integration/services/target/logs/04-services-test.log`, SHA-256 `c1c40ce8…76de`. The
  orchestrator read lines 183-184: `Suites: completed 19, aborted 0` and
  `Tests: succeeded 149, failed 1, canceled 0, ignored 0, pending 0`.
  - service-engineer: 11 suites, 62 succeeded, 0 failed.
  - test-engineer: 8 suites, 87 succeeded, 1 failed, 0 canceled, 0 ignored. `testOnly
    scholarchain.servicesit.*` run alone gives the same 87 succeeded and 1 failed.
- **The failing test** (log line 137) is `GraphApiIT` "[G-BOUNDS][R11] an integer beyond 32 bits
  is an out-of-range integer (422), not a crash". `limit=99999999999` returned 400
  `INVALID_PARAMETER`, and the test expects 422 `BOUND_VIOLATION`. test-engineer classed this as a
  specification ambiguity.
- **Test defect, fixed by its owner:** a depth-bound body of 18001 bytes was over the 16384-byte
  limit. It is now 12001 bytes.
- **Coverage:** the 10 assignment cases (26 tests); bounds (6); graph pagination and parameters (11);
  idempotency (13), including V5 at N=8 sync and N=10 async, and R7(b) replays with a new trace,
  which closes record 020 O-2 at the HTTP level; trace propagation (8); the P9 mapping (8), with the
  two 429s compared; non-exposure (4); withholding, KL-5 ambiguity and R3 ownership (5); logs and
  startup (7).
- **Agent-stated risks:**
  - The tests are timing-dependent. They use deadline, delay and graph-timeout margins of 150-2500 ms.
  - An `sbt check` from another worktree, the Phase 7 checkout, ran concurrently. This session did
    not start it and did not signal it.
- **Assumption, corrected by the orchestrator:** the 12 c-ranking IDs are not in record 020 §3. The
  agent transcribed them from P9 gate I `RQ1-F-run1/answer.json`, the source that record 002 §12
  names. That file was read read-only.

## Ruling on R11 (orchestrator interpretation; no contract change)

Record 006 R11 says a non-integer `depth` or `limit` gives 400 `INVALID_PARAMETER`, and an integer
`depth` or `limit` that is out of range gives 422 `BOUND_VIOLATION`. The ruling follows that text
literally:
- a value that is an integer token (an optional sign, then decimal digits) and is out of range gives
  **422 `BOUND_VIOLATION`**, whatever its magnitude;
- only a value that is not an integer token gives 400.

The §6.1 32-bit rule applies to JSON body integers, not to graph query parameters. Because this
reading is the literal text, the record 002 contract is unchanged and needs no revision record. The
defect is production behaviour. It is routed to service-engineer as F5 in P10-S1R1, and the T1 test
stays as written.

## Status

P10-T1 is complete. One test fails until F5 is repaired.
