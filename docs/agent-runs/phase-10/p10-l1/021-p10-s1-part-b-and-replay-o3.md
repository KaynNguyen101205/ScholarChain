# Record 021: P10-S1 part B (service-engineer) and orchestrator replay O3

Author: orchestrator, 2026-11-13. Work order: the part B message, which continues record 019. Owner:
service-engineer.

## Agent report (summary)

The full report is `modules/services/target/p10l1-reports/S1B-report.md`, SHA-256
`24b9e15a28acfc7241f55be4f9f77c42973c14684366c0778270da469863a83a`.

- **Status:** COMPLETE (part B).
- **Added:**
  - 5 suites: `JobsAndValidationSpec`, `FailureAndRetrySpec`, `GraphSpec`, `IdsAndExplainSpec`
    and `ExamplesSpec`.
  - The `Examples.scala` helper.
  - The ten R17 example files under `modules/services/src/test/resources/p10-examples/`.
- **Modified:**
  - `ServiceTestSupport.scala` and `DeadlineSpec.scala`.
  - `SERVICES-LOCAL.md`, now SHA-256
    `0e4e2acdda50c14d617e1d82d27e3d1a39e7dfdf23ea800400094b0965fd2da7`.
  - **One production file**, `query/QueryService.scala`, now SHA-256
    `4dc5f6fda160bf591db71440d8ef4509cdff9ffca3e53cde895507d3f79ad15e`. The per-query wall-clock
    timers were replaced by a single deadline checker. Every 10 ms it compares each pending query
    with the injectable clock and makes the atomic QUEUED→EXPIRED_QUEUED or RUNNING→ABANDONED
    transition. This makes V1 and its async twin latch-gated with a manual clock (I-o).
- **Temporary file:** a capture spec was created, run once and deleted. No tmp spec remains
  (checked).
- **Agent gate** (agent-observed):
  - `fmt`: exit 0.
  - `services/test`: exit 0. 62 succeeded, 0 failed, 0 canceled, 0 ignored, across 11 suites.
  - The export: exit 0, and the classpath is unchanged.
  - The runner `--run S1B`: exit 0, 117/117.
- **Untested, as stated by the agent:**
  - S3 interrupt-at-shutdown;
  - R7(c) job eviction cascading to idempotency;
  - the `audit:all` bypass;
  - S10 on a filesystem without hard links;
  - readiness with the record-store breaker OPEN (only the runtime breaker is tested over HTTP);
  - job-store full;
  - port in use;
  - the 1000-record evidence scan bound;
  - the response bound on non-query routes.
  - OpenAPI is not created (optional, §14).
- **S1 withheld candidateId:** reached through a test-only `RuntimeFactory` that runs RQ1-F with P9's
  own INJ-1 injection, which the verifier removes. This path is not reachable over HTTP.

## Orchestrator verification

| Check | Observed |
|---|---|
| Changed paths | ` M build.sbt`; under `modules/services`: `SERVICES-LOCAL.md`, 22 main sources, 13 test sources, 10 example JSON files (all untracked) |
| §10 `src/main` grep | no match |
| `target/p10l1-gates/S1/lifecycle.json` | unchanged, `952cb5f6…09de0d` |
| `target/p10l1-gates/S1B/lifecycle.json` | `357b33f2fba45d33388d3071ad18214f61356bca5f00746e8e4aefbed7af43da` |
| **Replay O3** against the part B code: `bash target/p10l1-gates/O1/replay.sh <wt> <cp> O3` and `python3 -I …/check.py target/p10l1-gates/O3` | **54/54 PASS**, exit 0; PIDs 793236, 793237 and 793240, each exited 143; 0 listeners after the run; `orchestrator-checks.json` `3a72df83f031cd779c890cc927a433130dc8fd070b3cc88c197127c57c2b0d58` |

The O1 replay (record 020) exercised the part A `QueryService`. O3 exercises the part B
`QueryService`, so O3 is the current HTTP evidence. The orchestrator has not yet rerun
`services/test` (step 7).

## Next

P10-T1 has been issued to test-engineer: `tests/integration/services/**`, from records 000-016
only, without reading `modules/services/src/test`.
