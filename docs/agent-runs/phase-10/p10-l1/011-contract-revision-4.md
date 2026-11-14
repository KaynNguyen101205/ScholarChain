# Record 011: record 002 revision 4 (repairs for P10-CR0c)

Author: orchestrator, 2026-11-13. **The contract in effect is record 002 (revision 1) as amended by
record 006 (R1-R18), then record 009 (S1-S14), then this record (T1-T10). Where they conflict, the
later record governs.** Earlier records are unchanged. No rule changes the P9 explain allowlist, so
no new rag-engineer consult is needed (record 010).

## T1 (N1): `POST /v1/query` processing order and `details.queryId`

Request handling has a fixed order. Each step's failure and its effect on the idempotency key are as
follows:

| Step | Check | Failure | Key | `details.queryId` |
|---|---|---|---|---|
| 1 | Authentication and `query:submit` scope | 401 / 403 | not reserved | absent |
| 2 | Media type, byte bound, JSON parse, schema (types, unknown fields, query string) | 415 / 413 / 400 | not reserved | absent |
| 3 | `Idempotency-Key` format; atomic reservation or replay | 400 `INVALID_IDEMPOTENCY_KEY`; 409 `IDEMPOTENCY_KEY_REUSED` / `IDEMPOTENCY_IN_PROGRESS`; 503 `IDEMPOTENCY_STORE_FULL`; or a replay of the stored outcome | n/a (this is the reservation step) | absent, or as stored for a replay |
| 4 | Constraint support (§6.1 known-but-unsupported fields) | 422 `UNSUPPORTED_CONSTRAINT` | stored | absent |
| 5 | **Query ID assignment.** This is the only point where a query ID is created | n/a | n/a | from here on: **present** |
| 6 | Runtime breaker | 503 `DEPENDENCY_UNAVAILABLE` | released | present |
| 7 | Queue admission (pending-job bound) | 429 `QUEUE_FULL` | released | present |
| 8 | P9 run, with the §5.6 retries | `UNSUPPORTED_PLAN`, `INVALID_QUERY_ID`, `CONTEXT_BUDGET_EXCEEDED` (stored); `DOWNSTREAM_FAILURE`, `DOWNSTREAM_TIMEOUT` (released); `INTERNAL_ERROR` (stored) | as listed | present |
| 9 | Deadline (synchronous) | 504 `WORKFLOW_TIMEOUT` | released | present |
| 10 | Persist the query record | 504 `STORE_TIMEOUT` / 503 `DEPENDENCY_UNAVAILABLE` (record-store breaker) / 500 `INTERNAL_ERROR` on a write conflict | released (5xx) | present |
| 11 | Response encoding and the response bound | 500 `INTERNAL_ERROR` | stored | present |

Rules:
- `details.queryId` is present on **every** error from step 5 onward and absent before it. The table
  is exhaustive for `POST /v1/query`.
- A query ID whose run never started (steps 6-7), or whose record was not persisted (steps 9-10, for
  the synchronous path), has no explain record: explain returns 404 for it.
- For the asynchronous path, steps 6-7 happen before the 202 is sent. Steps 8-11 happen inside the job
  and appear in the job's `error`, not in the POST response.
- This replaces S5's enumeration. S5's list of permitted `details` keys stays as written.

## T2 (N2): P9 mapping test domain

The S6 test iterates exactly 14 pairs:
- `(PLAN_REJECTED, Some(c))` for each of the 9 `PlanErrorCode` values;
- `(code, None)` for each of the 5 `RuntimeErrorCode` values.

It asserts the status, `error` and `retryable` against a literal table in the test, and asserts that
the table has exactly these 14 pairs:

| Pair | Status | `error` | `retryable` |
|---|---|---|---|
| (PLAN_REJECTED, Some(INVALID_QUERY_ID)) | 400 | `INVALID_QUERY_ID` | false |
| (PLAN_REJECTED, Some(any other of the 8)) | 422 | `UNSUPPORTED_PLAN` | false |
| (PLAN_REJECTED, None) | 422 | `UNSUPPORTED_PLAN` | false |
| (DEPENDENCY_FAILURE, None) | 502 | `DOWNSTREAM_FAILURE` | true |
| (STAGE_TIMEOUT, None) | 504 | `DOWNSTREAM_TIMEOUT` | true |
| (BUNDLE_OVER_BUDGET, None) | 429 | `CONTEXT_BUDGET_EXCEEDED` | false |
| (INTERNAL_ERROR, None) | 500 | `INTERNAL_ERROR` | false |

At `46f0428`, P9 attaches a `planError` only to `PLAN_REJECTED` (record 010 N2 evidence). A
non-`PLAN_REJECTED` failure that carries a `planError` breaks that contract. The service maps it to
500 `INTERNAL_ERROR` (`retryable: false`) and logs the codes, not the detail. A separate test covers
the 4 constructed pairs `(DEPENDENCY_FAILURE | STAGE_TIMEOUT | BUNDLE_OVER_BUDGET | INTERNAL_ERROR,
Some(UNSUPPORTED_QUESTION))`. The status rule
`planError.map(_.httpStatusHint).getOrElse(code.httpStatusHint)` therefore applies to `PLAN_REJECTED`
only, which matches every case P9 produces.

## T3 (N3): deadlines and late runs

- **Clocks.** The synchronous deadline runs from receipt of the request. The job deadline runs from
  the job's `createdAt`. Both include queue wait.
- **Job never started.** A queued job whose deadline passes before a worker takes it is not started.
  It becomes FAILED `WORKFLOW_TIMEOUT` (`retryable: true`) with `attempts: 0`, and no run or record
  exists.
- **Job running.** A running job whose deadline passes becomes FAILED `WORKFLOW_TIMEOUT` at once. The
  run is not interrupted (S3), and no further retry attempt starts after the deadline.
  - If the run later completes, its query record is persisted with
    `service.abandonedByJobDeadline: true`.
  - The job **stays FAILED**: `/result` stays 409 `JOB_FAILED` and `resultUrl` stays null.
  - Explain shows the flag, and evidence from the record is reachable by its owner.
  - `/metrics` counts `p10_job_abandoned_total`.
- **Synchronous path (R6 restated for symmetry).** The record carries
  `service.abandonedBySyncDeadline: true`, and `/metrics` counts `p10_sync_abandoned_total`.
- **Tests.** Using an internal factory and internal configuration, three tests cover (a) the
  queued-expiry case, (b) the running-expiry case followed by late persistence with the flag, the job
  still FAILED and `/result` still 409, and (c) the synchronous case.

## T4 (N4): step 7c restated

`GET /v1/evidence/ev1:5ae279cc4ec5a4db60cd8d802ad7a6b7` as `local-client` must return 200 with
exactly these values:
- `quarantined: true`;
- `quarantineMarkers = ["previous instructions", "ignore all previous", "system:"]`;
- top-level `text: null`;
- `textRole: "UNTRUSTED_DATA"`;
- `record.recordSchema: "p9-runtime-trace-v2"`;
- `record.kind: "SEMANTIC"`;
- `record.payload.item.text: null`;
- `record.payload.item.quarantined: true`.

Other string fields of `record.payload.item` (for example `label`, `index`, `sourcePointer` and
`textHash`) may be non-null. This replaces the R10 phrase "no non-null text inside
`record.payload`".

## T5 (N5): ledger rows (amend record 003; the S3 citation is corrected)

The S3 phrase "for real adapters it is an adapter obligation (IR-P10-6)" is corrected to cite
**D-ADAPTER-INT** below.

| ID | Producer / owner | Exact artifact / contract | Required revision | Observed revision | Blocked capability | Exact rerun command |
|---|---|---|---|---|---|---|
| IR-P10-4 | rag-engineer | Audit fields for the ranking metric and tie rule (score components and weights) and the semantic index names queried (promotable from the trace, `TraceJson.scala:375`) | A published audit field | NOT PUBLISHED | Explain items "score components and weights" and "indexes queried" (served as `notAvailable`) | After a rag-engineer order: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test services/test` |
| IR-P10-5 | rag-engineer | Consumer-contract text: list verifier details, reasons and `candidateId` as untrusted model text under a real synthesizer (`RUNTIME-RAG-LOCAL.md:378-379`, KL-2 `:424-425`) | A revised `RUNTIME-RAG-LOCAL.md` | NOT PUBLISHED | An accurate contract for D-LLM (services already withhold these, S1/S4) | as IR-P10-4 |
| IR-P10-6 | rag-engineer | `StageRunner.run` converts `InterruptedException` into a typed failure, restores the interrupt flag and emits the audit (`StageRunner.scala:84-104`, `RuntimePipeline.scala:473-477`) | A published P9 revision | NOT PUBLISHED | An audit for a run interrupted at shutdown (services treat it as a service-level failure without a record, S3) | as IR-P10-4 |
| D-ADAPTER-INT | Phase 7 storage-engineer and Phase 8 rag-engineer (adapter authors) | Every real adapter behind P9 ports honours thread interruption within a stated bound | An adapter contract clause and a test per adapter | NOT PUBLISHED | Bounded lifetime of timed-out stage threads under real adapters (fakes: `maxHangMs` 10000) | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 storage/test rag/test services/test` after the adapter orders |
| D-P8-COND | Phase 8 rag-engineer and storage-engineer | A `semantic-context-v1` adapter keeps `semanticEvidence[].label` non-textual and `sourcePointer` free of internal storage locations; otherwise Phase 10 withholds them | The adapter order and its review | NOT PUBLISHED (the fixture uses `SEM-n` and `fixture://`) | Safe exposure of semantic labels and pointers in explain and evidence under a real adapter | as D-P8 in record 003 |

## T6 (I-a): key checks apply to 7b

The S8 key list applies to steps 7b **and** 10e. The forbidden keys anywhere in the body are
`detail`, `message`, `rawOutput`, `freeText`, `reasons`, `untypedNumbers`, `schemaErrors` and
`synthesisAttempts`. In 7b, `atomOutcomes` entries exist (P9 audit `audit.json:397-419`), so the
check can fail there.

## T7 (I-b): the `notServed` format

`notServed` is a sorted, de-duplicated array of generic field paths. Array elements are written
`[]`, for example `candidates[].candidateId` and `candidates[].atomOutcomes[].detail`.
`candidates[].candidateId` appears exactly when at least one candidate's ID is withheld (S1). Each
withheld candidate is identifiable by its `candidateIndex` lacking a `candidateId`. `notServed` is
a dynamic array path for the R17/S12 compare: its elements must be strings from the fixed list of
withholdable paths that `SERVICES-LOCAL.md` documents.

## T8 (I-c): patterns for dynamic paths

The R17 structural compare checks each dynamic path against a pattern:

| Path type | Pattern |
|---|---|
| Timestamps | `^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$` |
| `latencyMillis`, `attempts`, counters | non-negative integers |
| `queryId` | `^qry-[0-9A-Z]{26}$` |
| `jobId` | `^job-[0-9A-Z]{26}$` |
| `traceId`, `originTraceId` | `^[0-9a-f]{32}$` |
| `requestId` | `^[A-Za-z0-9._-]{1,64}$` |
| `bundleId` | `^evb1:[0-9a-f]{32}$` |
| `answerHash` | `^sha256:[0-9a-f]{64}$` (`StableIds.scala:375-379`; gate I RQ1-F value `sha256:5116ab4e…1fab4d`) |

## T9 (I-d): document path

`SERVICES-LOCAL.md` means `modules/services/SERVICES-LOCAL.md`.

## T10 (record 010 decidability note): principals in the lifecycle

Every `POST` in the lifecycle (steps 3, 9a-9c, 10a, 10b) uses `local-client`. `local-other` sends
only the step 7d GETs, so 7d's precondition holds by construction.

## Lifecycle steps after revision 4

Steps 1, 2, 2b, 3, 4, 5, 5b, 6, 7a, 7b (S1, S4, T6), 7c (T4), 7d, 8, 9a, 9b, 9c, 10a (with
`details.queryId`, T1), 10b (no `details.queryId`, T1 step 4), 10c, 10d, 10e (S8, T6), 11.
