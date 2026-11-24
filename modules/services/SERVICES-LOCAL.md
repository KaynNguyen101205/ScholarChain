# ScholarChain REST services, P10-L1 local slice (SYNTHETIC_FIXTURE only)

Status: local preparation for Phase 10, implemented under work order P10-S1 (parts A and B) and repair
order P10-S1R1 (findings F1-F5 and INFO items of records 022 and P10-T1) against the
contract in records `docs/agent-runs/phase-10/p10-l1/002` as amended by 006 (R1-R18), 009 (S1-S14),
011 (T1-T10), 013 (U1-U6) and 015 (V1-V5). It is not an accepted integration and not a deployment.
Every body is produced from the P9 SYNTHETIC_FIXTURE `p9-l1-runtime-fixture-v1` and is labelled
`"dataMode": "SYNTHETIC_FIXTURE"` and `"fixture": "p9-l1-runtime-fixture-v1"`. No real Phase 5-8
adapter, provider, AWS resource or network beyond loopback is used.

## Units and packaging (D-PKG open)

Three separately started JVM processes run from **one classpath** (sbt project `services`). Each
unit has its own `main`, port and configuration and shares no in-process state with the others;
query-api and evidence-api share only the record directory on disk.

| Unit | Main class | Default port | Routes |
|---|---|---|---|
| query-api | `scholarchain.services.query.QueryApiMain` | 18081 | `POST /v1/query`, `GET /v1/jobs/{jobId}`, `GET /v1/jobs/{jobId}/result` |
| evidence-api | `scholarchain.services.evidence.EvidenceApiMain` | 18082 | `GET /v1/evidence/{evidenceId}`, `GET /v1/explain/{queryId}` |
| graph-api | `scholarchain.services.graph.GraphApiMain` | 18083 | `GET /v1/graph/nodes/{nodeId}`, `GET /v1/graph/nodes/{nodeId}/neighbors` |

Every unit also serves `GET /healthz`, `GET /readyz` and `GET /metrics` (unauthenticated, loopback).

**Separate container images are not claimed.** `dockerPreflight` refuses `services` without a single
`Compile / mainClass`. Per-unit images (or per-unit sbt subprojects) need a build-engineer
packaging order (record 003, D-PKG). No build file was changed by P10-S1.

### Start commands (from the worktree root)

```bash
# The classpath is the last output line that does not start with "[" (the P10-S1 gate used this).
CP="$(sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 'export services/Runtime/fullClasspath' | grep -v '^\[' | tail -n 1)"
JAVA=/usr/lib/jvm/java-17-openjdk-amd64/bin/java
COMMON="SCHOLARCHAIN_SERVICE_MODE=fixture SCHOLARCHAIN_BIND_HOST=127.0.0.1 SCHOLARCHAIN_LOCAL_AUTH_FILE=<path to auth.json (hashes only)>"
env $COMMON SCHOLARCHAIN_RECORD_DIR=<dir under target/> SCHOLARCHAIN_QUERY_PORT=18081 \
  "$JAVA" -cp "$CP" scholarchain.services.query.QueryApiMain
env $COMMON SCHOLARCHAIN_RECORD_DIR=<same dir> SCHOLARCHAIN_EVIDENCE_PORT=18082 \
  "$JAVA" -cp "$CP" scholarchain.services.evidence.EvidenceApiMain
env $COMMON SCHOLARCHAIN_GRAPH_PORT=18083 \
  "$JAVA" -cp "$CP" scholarchain.services.graph.GraphApiMain
# Requests carry: Authorization: Bearer <token placeholder>
```

Each unit prints one JSON line `{"event":"bound","address":"127.0.0.1:<port>",...}` and nothing
that claims readiness. A refused start exits 2 before binding, with a message that names the
variable but never its value.

### Lifecycle runner

`scholarchain.services.lifecycle.LocalLifecycleMain` lives in `src/main` so that it is on the
exported Runtime classpath. It performs record 002 §12 as amended (steps 1, 2, 2b, 3, 4, 5, 5b, 6,
7a-7d, 8, 9a-9c, 10a-10e, 11, plus a log-redaction check `L`), with child JVMs started by
`/usr/lib/jvm/java-17-openjdk-amd64/bin/java`, a generated auth file holding SHA-256 digests only
(principals `local-client` and `local-other`; tokens exist in the runner's memory only), and it
stops only its own child processes. It writes `target/p10l1-gates/<run>/lifecycle.json` (never a
token) and exits 0 only if every assertion holds:

```bash
"$JAVA" -cp "$CP" scholarchain.services.lifecycle.LocalLifecycleMain --run S1
```

The same step logic (`LifecycleScript`) runs in-process over loopback in `LifecycleInProcessSpec`.

## Configuration (environment variables)

| Variable | Units | Default | Rule |
|---|---|---|---|
| `SCHOLARCHAIN_SERVICE_MODE` | all | none | must be `fixture`; anything else refuses start (IR-P10-1) |
| `SCHOLARCHAIN_BIND_HOST` | all | `127.0.0.1` | `127.0.0.1` or `::1` only |
| `SCHOLARCHAIN_QUERY_PORT` / `_EVIDENCE_PORT` / `_GRAPH_PORT` | each | 18081 / 18082 / 18083 | 0 or 1024-65535 |
| `SCHOLARCHAIN_RECORD_DIR` | query, evidence | required | existing directory under a directory named `target` |
| `SCHOLARCHAIN_LOCAL_AUTH_FILE` | all | required | `p10-local-auth-v1` document of token digests |
| `SCHOLARCHAIN_SYNC_DEADLINE_MS` | query | 15000 | 1000-60000 |
| `SCHOLARCHAIN_JOB_DEADLINE_MS` | query | 60000 | 1000-300000 |
| `SCHOLARCHAIN_RUNTIME_WORKERS` | query | 2 | 1-8 |
| `SCHOLARCHAIN_MAX_PENDING_JOBS` | query | 32 | 1-1024 (queued plus running, synchronous and asynchronous) |
| `SCHOLARCHAIN_QUERY_MAX_RETRIES` | query | 1 | 0-2 |
| `SCHOLARCHAIN_IDEMPOTENCY_TTL_SECONDS` | query | 86400 | 60-604800 |
| `SCHOLARCHAIN_IDEMPOTENCY_MAX_ENTRIES` | query | 10000 | 1-100000 |
| `SCHOLARCHAIN_JOB_TTL_SECONDS` | query | 86400 | 60-604800, and at least the idempotency TTL (R7(c)) |
| `SCHOLARCHAIN_JOB_MAX_ENTRIES` | query | 10000 | 1-100000, and at least the idempotency maximum (R7(c)) |
| `SCHOLARCHAIN_BREAKER_FAILURE_THRESHOLD` | all | 5 | 1-100 |
| `SCHOLARCHAIN_BREAKER_OPEN_MS` | all | 30000 | 100-600000 |
| `SCHOLARCHAIN_STORE_TIMEOUT_MS` | query, evidence | 2000 | 100-30000 |
| `SCHOLARCHAIN_GRAPH_TIMEOUT_MS` | graph | 2000 | 100-30000 |
| `SCHOLARCHAIN_MAX_REQUEST_BYTES` | query | 16384 | 1024-1048576 |
| `SCHOLARCHAIN_MAX_RESPONSE_BYTES` | all | 1048576 | 1024-16777216 |

There is no variable, field, parameter or header for the P9 bundle bound, stage timeouts, fault
injection, candidate injection or a fixture question ID (§10). Headers such as `X-Max-Bundle-Items`,
`X-Timeout-Ms`, `X-Inject` and `X-Fault` are ignored.

**Step 2b behaviour.** A unit whose `SCHOLARCHAIN_RECORD_DIR` does not exist refuses to start: exit
2, a message naming `SCHOLARCHAIN_RECORD_DIR`, nothing bound (R9). Readiness DOWN is shown with an
injected store in the tests.

## Authentication: AD-1, proposed local scheme, pending owner decision

AD-1 (record 002 §7 with R3) is a proposal; the owner has not decided it (record 017 §4). It is
implemented as specified for local use only. No response body or log line claims approved or
deployed authentication; real ingress authentication is a Phase 12 decision.

- `Authorization: Bearer <token>` on every `/v1/` route. The auth file holds SHA-256 digests of
  tokens; digests are compared in constant time (`MessageDigest.isEqual`) against every principal.
- Scopes: `query:submit` (POST), `query:read` (jobs, results; owner only), `evidence:read`,
  `audit:read` (explain), `graph:read`. `audit:all` is a local operator scope that bypasses
  ownership; no default principal holds it.
- R3 ownership: another principal's job, result, explain or evidence answers exactly like an unknown
  ID (404). Evidence is visible only through the caller's own query bundles.

## Status codes and errors (`p10-error-v1`)

Body: `{"error","message","traceId","requestId","retryable","details","dataMode","fixture"}`.
`details` keys are limited to `field`, `stage`, `runtimeCode`, `planErrorCode`, `planErrorField`,
`cause`, `retryAfterSeconds` and `queryId` (S5). `message` is a fixed text per code.

| Status | `error` | `retryable` | `Retry-After` |
|---|---|---|---|
| 400 | `INVALID_REQUEST`, `UNKNOWN_FIELD`, `UNKNOWN_PARAMETER`, `INVALID_PARAMETER`, `INVALID_CURSOR`, `INVALID_IDEMPOTENCY_KEY`, `INVALID_QUERY_ID`, `INVALID_JOB_ID`, `INVALID_EVIDENCE_ID`, `INVALID_NODE_ID` | false | no |
| 401 | `UNAUTHENTICATED` (+ `WWW-Authenticate: Bearer realm="scholarchain-local"`) | false | no |
| 403 | `FORBIDDEN` | false | no |
| 404 | `ROUTE_NOT_FOUND`, `QUERY_NOT_FOUND`, `JOB_NOT_FOUND`, `EVIDENCE_NOT_FOUND`, `NODE_NOT_FOUND` | false | no |
| 405 | `METHOD_NOT_ALLOWED` (+ `Allow`) | false | no |
| 409 | `IDEMPOTENCY_KEY_REUSED`, `JOB_FAILED` (`details.cause`) | false | no |
| 409 | `IDEMPOTENCY_IN_PROGRESS`, `JOB_NOT_COMPLETE` | true | 1 |
| 413 | `PAYLOAD_TOO_LARGE` | false | no |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | false | no |
| 422 | `UNSUPPORTED_CONSTRAINT`, `BOUND_VIOLATION`, `UNSUPPORTED_EDGE_TYPE`, `UNSUPPORTED_PLAN` | false | no |
| 429 | `CONTEXT_BUDGET_EXCEEDED` (P9 `BUNDLE_OVER_BUDGET`, `details.stage = EVIDENCE`) | **false** | **no** |
| 429 | `QUEUE_FULL` | true | 1 |
| 500 | `INTERNAL_ERROR` | false | no |
| 502 | `DOWNSTREAM_FAILURE` | true | no (no known wait) |
| 503 | `DEPENDENCY_UNAVAILABLE`, `IDEMPOTENCY_STORE_FULL` | true | breaker remaining open time, or time to the next idempotency expiry, at least 1 |
| 504 | `DOWNSTREAM_TIMEOUT`, `WORKFLOW_TIMEOUT`, `STORE_TIMEOUT`, `GRAPH_TIMEOUT` | true | no (no known wait) |

**P9 mapping (exact).** For PLAN_REJECTED and for every failure without a `planError`, the status is
`planError.map(_.httpStatusHint).getOrElse(code.httpStatusHint)`. `error` and `retryable` come from
an exhaustive match on `(RuntimeErrorCode, Option[PlanErrorCode])` (`P9Mapping.codeAndRetryable`):

| Pair | Status | `error` | `retryable` |
|---|---|---|---|
| (PLAN_REJECTED, INVALID_QUERY_ID) | 400 | `INVALID_QUERY_ID` | false |
| (PLAN_REJECTED, any other of the 8 codes) | 422 | `UNSUPPORTED_PLAN` | false |
| (PLAN_REJECTED, none) | 422 | `UNSUPPORTED_PLAN` | false |
| (DEPENDENCY_FAILURE, none) | 502 | `DOWNSTREAM_FAILURE` | true |
| (STAGE_TIMEOUT, none) | 504 | `DOWNSTREAM_TIMEOUT` | true |
| (BUNDLE_OVER_BUDGET, none) | 429 | `CONTEXT_BUDGET_EXCEEDED` | false |
| (INTERNAL_ERROR, none) | 500 | `INTERNAL_ERROR` | false |
| (any non-PLAN_REJECTED code, some planError) | 500 | `INTERNAL_ERROR` | false (contract break, T2) |

`details.runtimeCode`, `planErrorCode`, `planErrorField` (P9's field, pattern-checked), `stage` and
`queryId` are added; `details.field` is set only when P9's field maps mechanically onto a REST JSON
path (`question`, `retrieval.graphLimit`, ...). `RuntimeFailure.detail` and `PlanError.message` are
never read into a body or a log. The context-budget remedy is to narrow the request.

## Requests, processing order and validation

`POST /v1/query` follows T1 exactly: (1) authentication and `query:submit`; (2) media type
(`application/json`, optional `charset=utf-8`), byte bound (Content-Length, then at most limit + 1
bytes read), strict UTF-8, nesting depth at most 8 (scanned before parsing), duplicate keys
rejected, unknown fields at any depth (400 `UNKNOWN_FIELD` with the JSON path; only the top level
and the five sections define keys, so any key inside any other object is unknown, including inside
the known-but-unsupported analysis values, and array elements appear as `field[i]`), JSON types (arrays at most 16 strings of 1-128 characters, 32-bit integers), and any
query string (400 `UNKNOWN_PARAMETER`); (3) `Idempotency-Key` format and atomic reservation;
(4) known-but-unsupported fields (422 `UNSUPPORTED_CONSTRAINT`, stored, no query ID); (5) query ID;
(6) runtime breaker; (7) admission; (8) the P9 run with retries; (9) the synchronous deadline;
(10) persistence; (11) the response bound. `details.queryId` is present on every error from step 5.
The transport checks only that `question` is a JSON string (R8); its length and shape are P9's.
The known-but-unsupported fields pass the same transport checks before step 4 (F3):
`analysis.rankingMetric` must be a string of 1-128 characters and the `analysis.include*` fields
booleans, otherwise 400 `INVALID_REQUEST`; only a transport-valid body reaches the 422, so a 400 never
consumes an `Idempotency-Key`. A chunked body without `Content-Length` is read to at most limit + 1
bytes and refused with 413 like any other.

## Idempotency

- Key: 1-128 of `[A-Za-z0-9._:-]`; scope (principal, `POST /v1/query`, key).
- Fingerprint: SHA-256 of the canonical (sorted-key, compact) validated request with service
  defaults filled in, empty lists absent and P9-owned fields only when given (R7(d)).
- Stored outcomes: 200, 202, 422 `UNSUPPORTED_CONSTRAINT` / `UNSUPPORTED_PLAN`, 400 runtime
  `INVALID_QUERY_ID` (U4), 429 `CONTEXT_BUDGET_EXCEEDED`, 500 `INTERNAL_ERROR` from the runtime or
  from the step 11 response bound. Everything else releases the key, including the step 10
  write-conflict 500 (U4) and a 500 caused by an exception out of `run()` (a service-level failure,
  S3, released under S11; it leaves no query record).
- A replay returns the stored status and body byte for byte (with the original `traceId` and
  `requestId` inside the body), with the current request's `X-Request-Id` / `X-Trace-Id` headers
  plus `Idempotency-Replayed: true` and `Idempotency-Original-Trace-Id`. The P9 runtime is not run.
- Same key, different fingerprint: 409 `IDEMPOTENCY_KEY_REUSED`. Same key and fingerprint with no
  stored outcome yet (either path, V5): 409 `IDEMPOTENCY_IN_PROGRESS`, `Retry-After: 1`.
- Retention: TTL from the time the outcome was stored; at most `SCHOLARCHAIN_IDEMPOTENCY_MAX_ENTRIES`;
  expired entries are evicted first; a store full of live entries gives 503
  `IDEMPOTENCY_STORE_FULL`; in-flight entries are never evicted.
- **Restart and replica limits.** Idempotency records and jobs are process-local. A query-api
  restart forgets them, and a replay after a restart executes again with a new query ID. Two
  replicas do not share them. Persisted query records survive in the record directory. Replacement:
  the Phase 7 conditional-write store (D-P7).

### Job status example and the asynchronous key (U2, V4)

```json
{"schemaVersion":"p10-job-status-v1","jobId":"job-01HZX3J5K7M9P1Q3R5S7T9V1W3","queryId":"qry-01HZX3J5K7M9P1Q3R5S7T9V1W4","state":"FAILED","stage":"DONE","lastRuntimeStage":"METRICS","createdAt":"2026-11-13T18:00:00.000Z","updatedAt":"2026-11-13T18:00:01.250Z","startedAt":"2026-11-13T18:00:00.010Z","completedAt":"2026-11-13T18:00:01.250Z","attempts":2,"resultUrl":null,"error":{"error":"DOWNSTREAM_FAILURE","message":"A downstream dependency failed.","retryable":true,"httpStatus":502},"dataMode":"SYNTHETIC_FIXTURE","fixture":"p9-l1-runtime-fixture-v1"}
```

On the asynchronous path the 202 is stored when it is sent and stays stored for the idempotency TTL
whatever the job's later outcome. A same-key replay returns that 202 (same `jobId`, no new run); the
job status then shows the job's actual state. A job `error` with `retryable: true` means that a
**new** submission may succeed: the client must use a **new** `Idempotency-Key`, or none. Evicting a
job evicts its idempotency entries (R7(c)), after which the same key executes again with a new job.
A terminal job (SUCCEEDED or FAILED) is final: the job store refuses any later update to it, so a
worker that wins `QUEUED -> RUNNING` just before the deadline fires can never move the FAILED
`WORKFLOW_TIMEOUT` job back to RUNNING, and the job stays evictable after its TTL (F1). A job store
full of live (non-terminal) jobs gives 429 `QUEUE_FULL` and releases the key.

`stage` is the service stage only (`QUEUED|RUNTIME|PERSIST|DONE`, IR-P10-2): P9 exposes no progress
callback. `lastRuntimeStage` is filled only after completion, from the last non-SKIPPED stage of
the P9 audit.

## Execution, timeouts, retries and breakers

- P9 wiring (R5/S14): one `RuntimeFixture.load` at startup; every attempt builds a fresh
  `RuntimePipeline.fixture(RuntimeConfig.default, new FaultInjector, new ReadLog, sharedFixture)` and
  calls `run(planRequest, Vector.empty, None)`. Services rebuild no planner, resolver, evidence
  model, renderer or verifier; the answer is the core `AnswerResponse` wire form, unedited.
- Workers (S3): a dedicated fixed pool of `SCHOLARCHAIN_RUNTIME_WORKERS` platform threads, shared
  by synchronous and asynchronous runs. No worker is interrupted and no run is cancelled in normal
  operation. An exception out of `run()` (for example an interrupt at shutdown) is a service-level
  failure: no record, the job FAILED `INTERNAL_ERROR`, the event logged.
- Retries (§5.6): only `DEPENDENCY_FAILURE` and `STAGE_TIMEOUT`, at most
  `SCHOLARCHAIN_QUERY_MAX_RETRIES`, backoff 100 ms x 2^n capped at 1 s, only while the remaining
  deadline exceeds the backoff and the deadline has not fired. Attempts appear in the job, the
  record, explain (`service.attempts`, `service.retries`) and `/metrics`.
- Deadlines: synchronous from request receipt, job from `createdAt`, both including queue wait.
  Each query has one atomic outcome state; `QUEUED -> RUNNING | EXPIRED_QUEUED` and
  `RUNNING -> COMPLETED | ABANDONED` (V1). EXPIRED_QUEUED: removed from the queue, never run, no
  record (U1(a), T3(a)). ABANDONED: 504 / job FAILED `WORKFLOW_TIMEOUT` at once; the late result is
  persisted with `abandonedBySyncDeadline` or `abandonedByJobDeadline` = true (R6, T3(b)).
  COMPLETED: the deadline has no further effect (it is logged as `deadline_after_completion`). **A
  synchronous response can therefore arrive after the nominal deadline by at most
  `SCHOLARCHAIN_STORE_TIMEOUT_MS` plus encoding time.**
- Deadline mechanics: a single sweeper thread checks armed executions every 10 ms against the
  injectable clock's monotonic time and performs the one atomic transition. Firing granularity is
  therefore at most about 10 ms after the deadline. The synchronous request thread waits for the
  outcome the sweeper or the worker delivers; a safety bound of sync deadline + 2 x store timeout +
  10 s returns 500 if neither ever answers (not expected). An exception escaping a deadline
  transition is logged (`deadline_fire_failed`) and the deadline stays armed while the execution is
  still QUEUED or RUNNING, so it is retried on the next sweep (I-5).
- Deadline tests (I-4): the V1 test, its asynchronous twin, the I-n failing-late-write test and the
  F1 race test advance a manual clock and wait on latches and logged events, with no assumption
  about P9 speed. The U1(a), U1(b), T3(a) and T3(b) tests use short real deadlines (300-400 ms)
  while the run is held at a gate, so their outcome does not depend on P9 speed either; they do
  rely on the sweeper firing within the test's 20 s polling bound.
- A run's bound is 9 P9 stages x 5000 ms plus bounded untimed ANSWER assembly; a timed-out P9 stage
  thread may outlive its run (fakes: `maxHangMs` 10000; real adapters: D-ADAPTER-INT).
- Breakers (§11): `runtime` and `recordStore` (query-api), `recordStore` (evidence-api),
  `graphSource` (graph-api). Only retryable failures count (final `DOWNSTREAM_*`, store timeouts and
  I/O failures, graph timeouts). Open after `SCHOLARCHAIN_BREAKER_FAILURE_THRESHOLD` consecutive
  failures for `SCHOLARCHAIN_BREAKER_OPEN_MS`, then half-open with one trial call. Open: 503
  `DEPENDENCY_UNAVAILABLE` with `Retry-After`. The clock is injectable.
- Store and graph calls run on small bounded pools under `SCHOLARCHAIN_STORE_TIMEOUT_MS` /
  `SCHOLARCHAIN_GRAPH_TIMEOUT_MS` (504 `STORE_TIMEOUT` / `GRAPH_TIMEOUT`); they are not interrupted.

### Resolutions of record 016 I-m to I-p

- **I-m (commit guard).** Every write carries a `CommitGuard` (`OPEN -> COMMITTING | TIMED_OUT`).
  The writer moves it to COMMITTING immediately before `Files.createLink`; a caller whose store
  timeout fired moves it to TIMED_OUT first, and the writer then never links (`PutResult.Aborted`).
  If the writer already moved the guard to COMMITTING when the timeout fires, the caller waits at
  most one more `SCHOLARCHAIN_STORE_TIMEOUT_MS` for the `createLink` result and uses it (I-3). Only
  if `createLink` itself (one metadata call) takes longer than that second wait does the caller
  report `STORE_TIMEOUT` while the record can still appear; that residual is a provisional-store
  limit. Otherwise a write reported as `STORE_TIMEOUT` never makes a record appear later, and
  U1(c)'s "explain 404 permanently" holds. Index entries written before the commit point are ignored by
  readers unless their record exists.
- **I-n.** An abandoned job's `error` stays `WORKFLOW_TIMEOUT`. A late persistence failure is only
  logged (`late_persist_failed`) and counted (`p10_late_persist_failures_total`).
- **I-o.** The V1 test uses a latch-gated store and a manual clock, with no wall-clock assumption:
  the write records the clock instant it was entered (step 8 done) and blocks; the test then
  advances the clock past the deadline and waits for the `deadline_after_completion` event (the
  observed deadline instant) before releasing the write. It asserts that the write was entered
  before the deadline, that the response came after it, a normal 200, both flags false and
  `p10_sync_abandoned_total` unchanged. The asynchronous twin asserts SUCCEEDED, `/result` 200,
  both flags false and `p10_job_abandoned_total` unchanged.
- **I-p.** A stored idempotency outcome (or the release of the reservation) is recorded before the
  response is handed to the HTTP server, which writes its bytes only afterwards.

## Persistence (`LocalDirectoryRecordStore`, provisional)

Layout under `SCHOLARCHAIN_RECORD_DIR`: `queries/<queryId>.json` and
`evidence-index/<ev1-hex>/<principal>/<queryId>` (empty marker files, indexed by the record's owning
principal, which the store reads from the record; a record without a valid principal is refused). A record is written to a temporary file
in `queries/`, forced, then linked with `Files.createLink`; an existing name is a conflict and is
never overwritten; the temporary file is deleted in a `finally`; `Files.move` is not used (R4,
S10). A startup self-check refuses a file system without hard links. Index entries are created
exclusively, never rewritten.

Provisional-store limits (replacement: D-P7):
- Evidence lookup (F2): the caller's own index entries are listed first (`audit:all` lists every
  principal's), then at most 1000 query records are read per request (`EvidenceService.MaxScan`),
  and at most 20 are listed. With this per-principal index a caller can no longer get a false 404
  because of other principals' entries; a caller with more than 1000 own citing queries sees a
  listing cut at the cap. A `QueryRecordStore` without a per-principal index (the trait default of
  `queriesCitingOwnedBy`) applies the cap before the ownership check and can then miss an own entry.
- `SCHOLARCHAIN_RECORD_DIR` is accepted when any component of its resolved real path is named
  `target` (I-2); the rule is a guard against writing into source trees, not a sandbox.
- Symbolic links under `queries/` and `evidence-index/` are followed by the reads (I-2); the store
  assumes its directory is written only by query-api.

The query record (`p10-query-record-v1`) holds: query ID, owning principal, `originTraceId`, request
ID, fingerprint, mode, job ID, timestamps, attempts, `idempotencyKeyPresent`, both abandonment
flags, `lastRuntimeStage`, the mapped error, the answer (core codec), the abstention reason, every
bundle item (core `EvidenceItem` plus the P9 quarantine flag plus `TraceJson.record`), and the P9
audit (`TraceJson.audit`). It never holds the question text, a token or a header value. The trace
ID is paired with the P9 audit in this record and in explain (`originTraceId`); it did not enter P9
(IR-P10-3).

## Evidence and explain

- Evidence (`p10-evidence-v1`): the item fields, `text` bounded to 2000 characters
  (`textTruncated`), `textRole`, `quarantined`, `quarantineMarkers`, `provenance`, `record`,
  `recordTruncated`, `inBundleOfQueryIds` (the caller's own query IDs whose bundle holds the item,
  sorted, at most 20). `record` carries `"recordSchema": "p9-runtime-trace-v2"`: it is **fixture-mode
  diagnostic content tied to that P9 trace version, not a public retrieval contract** (S2). Over
  8192 bytes its `payload` is null and `recordTruncated` is true. `textRole: DETERMINISTIC_RECORD`
  means "typed graph record", not trusted text: titles, names, institutions and every semantic item
  field are untrusted data served only as JSON strings. For a quarantined item, top-level `text` and
  `record.payload.item.text` are null.
- Explain (`p10-explain-v1`): `service` (`attempts`, `retries`, `idempotencyKeyPresent`,
  `cacheHits: 0`, `error`, `abandonedBySyncDeadline`, `abandonedByJobDeadline`, both always
  present) and `runtime`, which holds only the consumer-contract allowlist. Candidates carry
  `candidateIndex`; `candidateId` is served only when it equals a `claimId` of the stored answer and
  matches `[A-Za-z0-9][A-Za-z0-9._-]{0,63}` (S1). Atom outcomes serve `index`, `type`, `status`;
  stages serve `stage`, `status`, `latencyMillis`; `runtime.error` serves `code`, `stage`,
  `httpStatusHint`; `runtime.planError` serves `code`, `field`, `httpStatusHint`.
- `notAvailable` is always `["scoreComponents", "indexesQueried"]` (R16, IR-P10-4).
- `notServed` is a sorted list of generic paths (T7), always the fixed list below, plus
  `candidates[].candidateId` exactly when at least one candidate's ID is withheld. The complete set
  of withholdable paths is:
  `candidates[].atomOutcomes[].detail`, `candidates[].atomOutcomes[].matchedEvidenceIds`,
  `candidates[].atomOutcomes[].numericOrRelational`, `candidates[].atoms`,
  `candidates[].candidateId`, `candidates[].freeText`, `candidates[].injectionCase`,
  `candidates[].origin`, `candidates[].reasons`, `candidates[].untypedNumbers`, `error.detail`,
  `finishedAt`, `injectedFaults`, `injectionPremises`, `nonDeterministicFields`,
  `planError.message`, `quarantineMarkerList`, `questionId`, `resolution`, `stages[].detail`,
  `startedAt`, `synthesisAttempts`, `synthesisAttempts[].rawOutput`,
  `synthesisAttempts[].schemaErrors`.
- No explain body contains a key named `detail`, `message`, `rawOutput`, `freeText`, `reasons`,
  `untypedNumbers`, `schemaErrors`, `synthesisAttempts` or `question`.

## Graph exploration (`FixtureGraphExplorationSource`, provisional)

Pinned to the fixture's bound run and default window (2015-2024). Served edge types:
`COAUTHORED_WITH` (undirected) and `AUTHORED` (researcher to work, works inside the window only,
R12). `HAS_TOPIC`, `AFFILIATED_WITH` and `PUBLISHED_IN` give 422 `UNSUPPORTED_EDGE_TYPE`. Order: hop,
edge type, neighbour ID; each neighbour once at its smallest hop. Parameter rule (R11, F5): a
`depth` or `limit` that is an integer token (optional sign, then digits) outside its range is 422
`BOUND_VIOLATION` whatever its magnitude (for example `limit=99999999999`); a value that is not an
integer token (`1.5`, `1e3`, `abc`, empty) is 400 `INVALID_PARAMETER`. The 32-bit rule of §6.1
applies to JSON body integers only. Cursor (R11): base64url without
padding of `{"v":1,"run","fp","after":[hop,edgeType,neighborId]}`. The expansion visits at most
10,000 nodes (422 `BOUND_VIOLATION`).

## Thread-safety finding (record 008 Q3, confirmed at 46f0428)

Paths under `modules/rag/src/main/scala/scholarchain/rag/runtime/`.

- `RuntimeFixture` is an immutable case class of `Vector`s and `Map`s with pure lookups
  (`Fixture.scala:99-141`); `RuntimeFixture.load` is a Scala 3 lazy val (`Fixture.scala:210`), so
  one shared instance is safe across runs.
- Per-run state: `State` holds all mutable fields (`RuntimePipeline.scala:58-79`) and is created per
  `run` (`:89`); `StageRunner` with its own stage pool is created per `run` (`:88`) and closed in a
  `finally` (`:480`). Pipeline members (`:48-56`) hold no vars.
- `RuntimeConfig.default` is a lazy val of an immutable case class (`RuntimeConfig.scala:78`).
- `FaultInjector`'s shared gate (`Stores.scala:46`) is swapped by `releaseHung`
  (`Stores.scala:64`; record 008 cites `:65`, the same symbol, off by one), and `StageRunner` calls
  it on a stage timeout (`StageRunner.scala:88`). `ReadLog` is an unbounded queue
  (`Stores.scala:29-30`). Both are therefore built fresh per run, as R5/S14 require.
- `EvidenceRecord.quarantineMarkers` is a per-record lazy val over immutable input
  (`Evidence.scala:57`).
- `run()` blocks in `future.get` (`StageRunner.scala:84`); the NonFatal catch
  (`RuntimePipeline.scala:473`) does not cover `InterruptedException`, hence the dedicated pool and
  the no-interrupt rule.

## Metrics

`p10_service_info{unit,dataMode,fixture} 1`; `p10_http_requests_total{unit,route,method,status}`;
`p10_http_request_duration_ms` (p50, p95, p99 over the last 1024 requests, `_count`, `_sum`);
`p10_timeouts_total{kind}`; `p10_p9_runs_total`; `p10_p9_retries_total`;
`p10_breaker_state{breaker}` (0 closed, 1 open, 2 half-open); `p10_jobs_queued`; `p10_jobs_running`;
`p10_idempotency_replays_total`; `p10_idempotency_conflicts_total`; `p10_queue_full_total`;
`p10_abstentions_total`; `p10_claim_verification_total{status}`;
`p10_evidence_bundle_items_sum` / `_count`; `p10_sync_abandoned_total`; `p10_job_abandoned_total`;
`p10_sync_expired_queued_total`; `p10_job_expired_queued_total`; `p10_store_errors_total{kind}`;
`p10_late_persist_failures_total`. Phase 12 must restrict `/metrics` to the internal network.

## Logs

One JSON line per request on stdout: unit, route template, method, status, error code, latency,
`traceId`, `requestId`, principal and, for POST, the question length and the first 16 hex
characters of its SHA-256. Never an Authorization value, a token, the auth file, a raw body, the
question text, `RuntimeFailure.detail` or `PlanError.message`.
Other events (codes and IDs only): `bound`, `runtime_failure` (runtime code, stage, plan error
code), `persist_failed`, `sync_deadline_abandoned`, `deadline_after_completion`,
`late_record_persisted`, `late_persist_failed`, `service_failure` (exception class only),
`handler_exception` (exception class only), `response_over_bound`, `deadline_fire_failed`
(exception class only). A replayed idempotent error carries its stored error code in the request
log line (I-10).

## Canonical examples (R17) and tests

`src/test/resources/p10-examples/` holds the ten canonical files (`query-request.json`,
`query-response-sync.json`, `job-accepted.json`, `job-status.json`, `error.json`, `evidence.json`,
`explain.json`, `graph-node.json`, `graph-neighbors.json`, `ready.json`) with concrete sample values.
They were captured once from live in-process responses. `ExamplesSpec` decodes the request example
through the real validator and compares every response example with a live response: the same key
set at every level, the same JSON types, equal values (numbers by value) except at the dynamic paths
of T8/U3 (timestamps, `latencyMillis`, `attempts`, `jobId`, `traceId`, `originTraceId`, `requestId`,
`bundleId`, `answerHash`, `statusUrl`, `resultUrl`, `links.explain`), the V2 rule for every `qry-`
string (equal to the response's own query ID, except `details.queryId` and the elements of
`inBundleOfQueryIds`), and the dynamic arrays `inBundleOfQueryIds` (elements match the query ID
pattern) and `notServed` (elements from the withholdable list); other arrays compare element-wise
with equal length (S12). The example `query-request.json` is the request whose answer is
`query-response-sync.json`; `explain.json` explains that query. The job-status example above is an
illustration; the compared file is `job-status.json` (a SUCCEEDED job).

Test-only seams (never reachable over HTTP, §10): `RuntimeFactory` implementations with fault
injection, lowered stage timeouts, a lowered bundle bound or a P9 candidate injection (the S1 test
uses P9's own `INJ-1` hook on RQ1-F to obtain a REMOVED candidate); `QueryRecordStore` wrappers that
block, fail or conflict; a slow `GraphExplorationPort`; and a manual `Clock`.

## Open dependencies

IR-P10-1 (non-fixture pipeline), IR-P10-2 (stage progress), IR-P10-3 (trace into P9), IR-P10-4
(score components, indexes queried), IR-P10-5, IR-P10-6, D-ADAPTER-INT, D-P5..D-P8, D-P8-COND,
D-LLM, D-PKG, D-AUTH (AD-1), D-INFRA, KL-4 (upickle and Typesafe Config reach `services`
transitively through `core`). See record 003 and records 006-015.
