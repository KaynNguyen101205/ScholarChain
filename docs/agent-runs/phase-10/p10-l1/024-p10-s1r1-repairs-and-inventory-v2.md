# Record 024: P10-S1R1 repairs (service-engineer), replay O4, inventory v2

Author: orchestrator, 2026-11-13. Work order: the P10-S1R1 message (F1-F4 from record 022, F5 from
the record 023 ruling, and the INFO documentation items). Owner: service-engineer.

## Agent report (summary)

The full report is `modules/services/target/p10l1-reports/S1R1-report.md`, SHA-256
`98194cdf3d89d9d28b653adbc58796e56d19dd7f3ad1c2aaa3cce6daa9c43be6`.

| Finding | Fix | Proof |
|---|---|---|
| F1 MAJOR | A SUCCEEDED or FAILED job is final. `JobStore.update` returns a terminal job unchanged (`JobStore.scala:99`). The test hook `QueryHooks.afterRunningCas` (`QueryService.scala:426`) is a no-op by default | Two `RepairR1Spec` tests. One holds the worker between the CAS and the update and fires the deadline with a manual clock. The job ends FAILED `WORKFLOW_TIMEOUT`, `/result` gives 409 `JOB_FAILED`, and the job is evicted after the TTL. A mutation check with the guard removed made both tests fail (agent-observed) |
| F2 MINOR | Per-principal evidence index `evidence-index/<ev>/<principal>/<queryId>`, with the owner read from the record. A record without a valid principal is refused. The caller's own entries are listed first (all principals only with `audit:all`), then the cap is applied. The cap of 1000 is documented as a provisional-store limit | `RepairR1Spec` F2 test with `maxScan` 3, plus a `StoreAndStartupSpec` refusal test |
| F3 MINOR | Unknown-key and type checks at every depth, including inside the unsupported fields, all in T1 step 2 before step 4. A 400 never reserves the key | `RepairR1Spec` F3: `analysis.includePaths.maxBundleItems` gives 400 `UNKNOWN_FIELD`; the key then executes normally |
| F4 MINOR | Tests only | The R7(c) cascade; `audit:all`; job store full giving 429 `QUEUE_FULL` and releasing the key; a chunked body without Content-Length giving 413 |
| F5 | An integer token `[+-]?[0-9]+` out of range (BigInt compare) gives 422 `BOUND_VIOLATION`; anything else gives 400 `INVALID_PARAMETER` (`GraphApi.scala:162`) | test-engineer's unchanged `GraphApiIT` G-BOUNDS test now passes, plus `RepairR1Spec` F5/R11 |

INFO items:
- I-2, I-3, I-4 and I-9 are documented in `SERVICES-LOCAL.md`.
- I-5: a deadline transition failure is logged as `deadline_fire_failed` and re-armed while the job
  is QUEUED or RUNNING. Untested, because no injection point exists.
- I-10: a replay logs its stored error code.

Agent gate (agent-observed):
- `fmt` exit 0.
- `services/test` exit 0, **160 succeeded**, 0 failed, 0 canceled, 0 ignored, in 20 suites:
  - service-engineer: 12 suites, 72 tests;
  - test-engineer: 8 suites, 88 tests.
- The export: exit 0.
- Runner `--run S1R1`: exit 0, 117/117.
- `tests/integration/services/**` was not modified. Its tree digest is unchanged, per the agent.

Still untested, as stated by the agent:
- the S3 interrupt at shutdown;
- S10 on a filesystem without hard links;
- readiness with the record-store breaker OPEN over HTTP;
- a port in use;
- the response bound on non-query routes;
- the I-5 re-arm.

## Orchestrator verification

| Check | Observed |
|---|---|
| `git diff --stat` | still only `build.sbt` +6 |
| §10 `src/main` grep | no match |
| Replay **O4** against the repaired code: `replay.sh … O4`, then `check.py target/p10l1-gates/O4` | **54/54 PASS**, exit 0; PIDs 3385649, 3385650 and 3385651, each exited 143; 0 listeners afterwards; `orchestrator-checks.json` `2b25b65778a9d3f3cb665c2eb1f2214cbb8b81e7f72a6cef30956f238990398f` |
| `target/p10l1-gates/S1R1/lifecycle.json` | `419e90a9daef2f2d6044ff5af1ac888a17f326c38c593e9002b8d7cc04036bea` |
| **Inventory v2** `target/p10l1-gates/CR1/inventory-v2.tsv` | 56 rows (owner, path, SHA-256): build-engineer 1, service-engineer 47, test-engineer 8. File SHA-256 `35a458b46723244cb4415ac03b5019c78d0505f678d0e99f3e771bde1664f000` |
| v1 → v2 delta (service-engineer) | changed: `SERVICES-LOCAL.md`, `RecordStore`, `EvidenceApi`, `GraphApi`, `IdempotencyStore`, `JobStore`, `QueryApi`, `QueryRequest`, `QueryService`, `RuntimeFactory`, `StoreAndStartupSpec`; added: `RepairR1Spec` |

Next:
- the CR1b delta review on inventory v2 has been issued;
- step 7 `sbt check` is running alone, started after every agent sbt process had ended (0 sbt
  processes observed).
