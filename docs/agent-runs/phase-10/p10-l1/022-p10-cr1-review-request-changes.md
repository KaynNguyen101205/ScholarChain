# Record 022: P10-CR1, code-reviewer verdict on inventory v1: REQUEST_CHANGES

Author: orchestrator, 2026-11-13. The review was read-only: Read, Grep and Glob, with no command
run and no file written.

## Scope

- Inventory: `target/p10l1-gates/CR1/inventory-v1.tsv`, 47 rows, file SHA-256
  `f32aa704e2ef17c40c15a68e76de9f7b8e1a0109ec50303f5ceab1462942fc26`.
- Contents: `build.sbt` (the P10-B1 hunk, `target/p10l1-gates/CR1/build.sbt.diff`) and
  `modules/services/**`, made of 22 main sources, 13 test sources, 10 example JSON files and
  `SERVICES-LOCAL.md`.
- Out of scope: test-engineer's `tests/integration/services/**`, which did not exist yet.
- The reviewer had no hashing tool. The orchestrator verified the digests: `sha256sum -c` over all
  47 rows reports every digest matches.

## Verdict: REQUEST_CHANGES (1 MAJOR, 3 MINOR, 11 INFO, no BLOCKER)

| ID | Sev | Finding | Evidence | Owner |
|---|---|---|---|---|
| F1 | MAJOR | A race between the job deadline and the worker leaves a job permanently RUNNING. The worker's job update to RUNNING after its QUEUED→RUNNING CAS is unconditional. If the 10 ms checker's RUNNING→ABANDONED write of FAILED `WORKFLOW_TIMEOUT` lands between the CAS and that update, it is overwritten. The late completion never touches the job again, so `/result` gives 409 `JOB_NOT_COMPLETE` forever and the slot is never evicted. This violates T3 and V1 | `QueryService.scala:386-396`, `:403-413`, `:444`; `JobStore.scala:94-101`, `:33,71,80`. **Orchestrator confirmed by reading** `:403-412` and `JobStore.update` | service-engineer |
| F2 | MINOR | Evidence lookup caps at `MaxScan = 1000` over all principals' sorted query IDs before the ownership filter. That gives a false 404 for a caller's own bundle evidence once more than 1000 other records exist. The cap is undocumented. Violates R3 and R10 | `EvidenceApi.scala:8,26,29-35` | service-engineer |
| F3 | MINOR | Values under `analysis.rankingMetric` and `include*` skip the §6.1 bounds and the unknown-key walk. `{"analysis":{"includePaths":{"maxBundleItems":40}}}` gives 422, not 400 `UNKNOWN_FIELD`, and it consumes an Idempotency-Key (R7(a)). Violates §6.1 and §10 (the value is never used) | `QueryRequest.scala:188,275-277` | service-engineer |
| F4 | MINOR | Missing feature tests: the R7(c) eviction cascade; the `audit:all` bypass; job store full giving 429 `QUEUE_FULL` and releasing the key; the 413 limit+1 path without Content-Length | `JobStore.scala:64-67`, `IdempotencyStore.scala:86-89`, `Auth.scala:14`, `QueryService.scala:265-270,706`, `EvidenceApi.scala:11`, `Http.scala:51-54` | service-engineer |

The INFO items, with the orchestrator's disposition:

- **I-1:** a synchronous request holds one of 32 HTTP threads. Carried to the Phase 12 handoff.
- **I-2:** `underTarget` accepts any path component named `target`, and symlinks under `queries/`
  and `evidence-index/` are followed. Documented as a provisional-store limit.
- **I-3:** a residual in the I-m commit guard, plus a wording issue in `SERVICES-LOCAL.md:250-251`.
- **I-4:** deadline-test wording. U1 and T3 use the system clock with gates, not a manual clock.
- **I-5:** an exception escaping `fireDeadline` after `armed.remove` loses that deadline.
- **I-6:** the lifecycle runner sits in `src/main`. Packaging should exclude it (D-PKG).
- **I-7:** memory is bounded by entry count, not bytes.
- **I-8:** the R17 examples are a one-time snapshot, but they were checked against the contract.
- **I-9:** a 500 from a `run()` exception releases the key. That is consistent with S3 and S11;
  document it.
- **I-10:** replay logs record `error: null`.
- **I-11:** foreign versus unknown explain differ in timing but not in body; not exploitable.

Observations from record 020 §4:
- **O-1** ACCEPT: `details.field = question` is a REST path.
- **O-2** CLOSED at module level: `QueryBehaviourSpec.scala:93-113` replays with a different trace.
- **O-3** CORRECT.

Focus areas with no finding at MINOR or above:
- the P9 mapping and the two distinct 429s;
- the withholding allowlist;
- §10 non-exposure;
- per-run pipeline, FaultInjector and ReadLog; a dedicated pool with no interrupts;
- I-p ordering;
- the write-once store and the I-m guard;
- constant-time auth and indistinguishable 404s;
- the graph rules;
- trace and request IDs on every response;
- the honesty labels: SYNTHETIC_FIXTURE, `realIntegrationReady: false`, AD-1 pending, D-PKG stated;
- the R17 compare failing on drift.

## Routing

- F1-F4 go to service-engineer as P10-S1R1. They are issued after test-engineer's P10-T1 sbt run
  completes, so that only one sbt process runs at a time.
- A cheap documentation fix is requested for I-2, I-4, I-9 and the I-3 wording.
- Then inventory v2 is frozen and the CR1b delta review runs, together with the T1 tests.
