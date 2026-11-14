# Record 002: P10-L1 service contract, policies and expected values (revision 1)

Author: orchestrator, 2026-11-13. This is the specification that work order P10-S1 (record 004)
gives service-engineer. It is a **proposal** under human order 000, not an accepted contract.
Implementation internals are service-engineer's choice. Each observable behaviour below is an
acceptance criterion. CR-0 (code-reviewer) reviews this record before implementation, and any change
after CR-0 needs a new revision with a stated reason.

Sources: assignment lines 1576-1658 (Phase 10), 2350-2578 (microservice graph, REST contract, error
model), 2629-2738 (configuration, observability, security); the P9 "Phase 10 consumer contract"
(`modules/rag/RUNTIME-RAG-LOCAL.md:313-395` at `46f0428`); records 001 §3 and 003.

Labels: every response body produced from fixture data carries `"dataMode": "SYNTHETIC_FIXTURE"`
and `"fixture": "p9-l1-runtime-fixture-v1"`. No response, log line or record may state or imply real
integration.

## 1. Service units (three separately runnable processes)

All units live in sbt project `services` (Scala 3; depends on `core`, `storage`, `rag`), package
root `scholarchain.services`. Shared code (HTTP plumbing, auth, errors, IDs, breaker, config) may
live in `scholarchain.services.common`. Each unit has its own `main`, its own port and its own
configuration, and shares no in-process state with the other units.

| Unit | Main class (proposed) | Default port | Routes | Downstream ports |
|---|---|---|---|---|
| `query-api` | `scholarchain.services.query.QueryApiMain` | 18081 | `POST /v1/query`, `GET /v1/jobs/{jobId}`, `GET /v1/jobs/{jobId}/result` | P9 runtime (`RuntimePipeline`), `QueryRecordStore` (write) |
| `evidence-api` | `scholarchain.services.evidence.EvidenceApiMain` | 18082 | `GET /v1/evidence/{evidenceId}`, `GET /v1/explain/{queryId}` | `QueryRecordStore` (read) |
| `graph-api` | `scholarchain.services.graph.GraphApiMain` | 18083 | `GET /v1/graph/nodes/{nodeId}`, `GET /v1/graph/nodes/{nodeId}/neighbors` | `GraphExplorationPort` (read) |

Every unit also serves `GET /healthz`, `GET /readyz` and `GET /metrics`.

Rationale: the slow path (query workflow, assignment line 1584) is isolated from the fast reads
(evidence, explain, graph). Each unit can scale and time out on its own. Jobs stay with the query
unit because job state lives with the worker that executes it (process-local in P10-L1, §5).

**Independent deployment, honestly stated.** P10-L1 demonstrates three separately started JVM
processes from one classpath. Separate container images are a remaining packaging dependency
(record 003, D-PKG): the `services` `dockerPreflight` refuses a project without a single
`Compile / mainClass`. P10-L1 does not claim three deployable images.

### Provisional service-local ports (to be replaced by producer contracts)

| Port | Local fake (fixture mode) | Replaced by |
|---|---|---|
| `QueryRecordStore`: write-once `putQueryRecord`, `getQueryRecord(queryId)`, `getEvidence(evidenceId)` | `LocalDirectoryRecordStore`: JSON files under the directory in `SCHOLARCHAIN_RECORD_DIR`. Create-if-absent semantics (write to a temp file, then an atomic move that fails if the target exists), so a second write of the same key is a conflict, like a conditional write. The fake must refuse a directory that is not inside a `target/` directory | Phase 7 query-session, evidence and audit persistence (D-P7) |
| `GraphExplorationPort`: `node(id)`, `neighbors(id, direction, depth, edgeTypes, limit, after)` | `FixtureGraphExplorationSource`, read from `RuntimeFixture.load` (P9's published fixture loader) and pinned to the fixture graph run and default window. The bounded neighbourhood expansion lives here, not in a route | Phase 7 Neptune read port and Phase 6 graph exports (D-P6, D-P7) |
| Runtime | `RuntimePipeline.fixture(...)`, P9's published SYNTHETIC_FIXTURE factory | A non-fixture pipeline constructor (IR-P10-1) plus D-P5..D-P8 adapters |

Routes only parse, authorize, call one application service, and map the result. Planning,
resolution, retrieval, evidence building, synthesis, verification and rendering stay in P9.
Services never re-render or edit P9 output.

## 2. Configuration (environment variables; no secret values)

| Variable | Units | Default | Rule |
|---|---|---|---|
| `SCHOLARCHAIN_SERVICE_MODE` | all | none | Must be `fixture`. Any other value, or unset: exit nonzero before binding, with a message that real adapters do not exist |
| `SCHOLARCHAIN_BIND_HOST` | all | `127.0.0.1` | In fixture mode only a loopback literal (`127.0.0.1`, `::1`) is accepted; otherwise exit nonzero |
| `SCHOLARCHAIN_QUERY_PORT` / `_EVIDENCE_PORT` / `_GRAPH_PORT` | each unit | 18081 / 18082 / 18083 | 1024-65535; `0` (ephemeral) allowed for tests, and the bound port is printed |
| `SCHOLARCHAIN_RECORD_DIR` | query, evidence | none (required) | Must already exist and lie under a `target/` directory |
| `SCHOLARCHAIN_LOCAL_AUTH_FILE` | all | none (required) | JSON file of token hashes (§7); raw tokens never appear in it |
| `SCHOLARCHAIN_SYNC_DEADLINE_MS` | query | 15000 | 1000-60000 (assignment line 2677 example) |
| `SCHOLARCHAIN_JOB_DEADLINE_MS` | query | 60000 | 1000-300000 |
| `SCHOLARCHAIN_RUNTIME_WORKERS` | query | 2 | 1-8; the bounded pool shared by synchronous and asynchronous runs |
| `SCHOLARCHAIN_MAX_PENDING_JOBS` | query | 32 | 1-1024; queued plus running |
| `SCHOLARCHAIN_QUERY_MAX_RETRIES` | query | 1 | 0-2 (assignment line 2678 example: 2) |
| `SCHOLARCHAIN_IDEMPOTENCY_TTL_SECONDS` | query | 86400 | 60-604800 |
| `SCHOLARCHAIN_IDEMPOTENCY_MAX_ENTRIES` | query | 10000 | 1-100000 |
| `SCHOLARCHAIN_JOB_TTL_SECONDS` / `_JOB_MAX_ENTRIES` | query | 3600 / 1000 | bounded |
| `SCHOLARCHAIN_BREAKER_FAILURE_THRESHOLD` | all | 5 | 1-100 |
| `SCHOLARCHAIN_BREAKER_OPEN_MS` | all | 30000 | 100-600000 |
| `SCHOLARCHAIN_STORE_TIMEOUT_MS` | query, evidence | 2000 | 100-30000 |
| `SCHOLARCHAIN_GRAPH_TIMEOUT_MS` | graph | 2000 | 100-30000 |
| `SCHOLARCHAIN_MAX_REQUEST_BYTES` | query | 16384 | 1024-1048576 |
| `SCHOLARCHAIN_MAX_RESPONSE_BYTES` | all | 1048576 | bounded |

An out-of-range or malformed value fails startup with the variable name, never its value when the
variable may hold a path or secret. There is **no** variable, field, parameter or header for the P9
bundle bound, stage timeouts, fault injection or candidate injection (§10).

## 3. Common HTTP behaviour

- JSON in and out (`application/json; charset=utf-8`). Path versioning `/v1/`.
- **Request ID:** `X-Request-Id` is accepted when it matches `[A-Za-z0-9._-]{1,64}`. Otherwise
  (absent or invalid) a new one is generated; an invalid value is replaced, not rejected.
- **Trace ID:** canonical form is 32 lowercase hex characters. It comes from a W3C `traceparent`
  (version `00`, non-zero trace ID) or from `X-Trace-Id` (32 lowercase hex), in that order;
  otherwise a new one is generated. Every response, success or error, carries `X-Request-Id`
  and `X-Trace-Id`, and every error body carries `traceId` and `requestId`.
- **Propagation:** the trace and request IDs are stored in the idempotency record, the job record
  and the persisted query record, and are passed to every `QueryRecordStore` and
  `GraphExplorationPort` call. Explain returns the originating `traceId` of the query. The P9
  runtime has no trace parameter (IR-P10-3), so the trace ID cannot enter P9's own audit; the
  service query record pairs them.
- **Logs:** one JSON line per request on stdout: unit, route template, method, status, error code,
  latency, traceId, requestId, principal name, and for POST the question length and the first 16 hex
  characters of its SHA-256. Never the Authorization header, a token, the auth file contents, the raw
  body, the question text, `RuntimeFailure.detail` or `PlanError.message`.
- Unknown route: 404 `ROUTE_NOT_FOUND`. Known route, wrong method: 405 `METHOD_NOT_ALLOWED` with
  `Allow`.

## 4. Error model (`p10-error-v1`)

```json
{"error": "CODE", "message": "fixed safe text", "traceId": "<32 hex>", "requestId": "...", "retryable": false, "details": {}}
```

`message` is a fixed text per code, optionally naming a field path or an allowlisted value. It never
echoes user text, `RuntimeFailure.detail`, `PlanError.message` or exception text. `details` may hold
only `field`, `stage`, `runtimeCode`, `planErrorCode`, `cause` (a nested `error`/`retryable` pair)
and `retryAfterSeconds`. A `Retry-After` header accompanies every retryable 409, 429, 503 and 504
that has a known wait.

| Condition | Status | `error` | `retryable` |
|---|---|---|---|
| Malformed JSON, wrong JSON type, missing `question`, invalid value | 400 | `INVALID_REQUEST` (`details.field`) | false |
| Unknown body field (any depth) / any query string on `POST /v1/query` / unknown query parameter on graph routes | 400 | `UNKNOWN_FIELD` / `UNKNOWN_PARAMETER` | false |
| Invalid `Idempotency-Key` | 400 | `INVALID_IDEMPOTENCY_KEY` | false |
| Malformed path ID | 400 | `INVALID_QUERY_ID`, `INVALID_JOB_ID`, `INVALID_EVIDENCE_ID`, `INVALID_NODE_ID` | false |
| P9 `PLAN_REJECTED` with `planError.code = INVALID_QUERY_ID` | **400** | `INVALID_QUERY_ID` (`details.runtimeCode`, `planErrorCode`, `field`) | false |
| Missing, malformed or unknown bearer token | 401 | `UNAUTHENTICATED` + `WWW-Authenticate: Bearer realm="scholarchain-local"` | false |
| Valid token without the route's scope | 403 | `FORBIDDEN` | false |
| Unknown query, job, evidence or node ID; or a job of another principal | 404 | `QUERY_NOT_FOUND`, `JOB_NOT_FOUND`, `EVIDENCE_NOT_FOUND`, `NODE_NOT_FOUND` | false |
| Same idempotency scope and key, different request fingerprint | 409 | `IDEMPOTENCY_KEY_REUSED` | false |
| Same key and fingerprint, synchronous original still running | 409 | `IDEMPOTENCY_IN_PROGRESS` | true |
| `/result` of a QUEUED or RUNNING job | 409 | `JOB_NOT_COMPLETE` | true |
| `/result` of a FAILED job | 409 | `JOB_FAILED` (`details.cause` = the job's error) | false |
| Body over `SCHOLARCHAIN_MAX_REQUEST_BYTES` | 413 | `PAYLOAD_TOO_LARGE` | false |
| Content type is not JSON | 415 | `UNSUPPORTED_MEDIA_TYPE` | false |
| A request field known from the assignment contract that P10-L1 cannot honour (§6.1) | 422 | `UNSUPPORTED_CONSTRAINT` (`details.field`) | false |
| Graph depth, limit or direction outside its bound; an allowlisted edge type the bound graph source does not serve | 422 | `BOUND_VIOLATION` / `UNSUPPORTED_EDGE_TYPE` | false |
| P9 `PLAN_REJECTED`, any other `planError` code (or none) | **422** | `UNSUPPORTED_PLAN` (`details.runtimeCode`, `planErrorCode`, `field`) | false |
| P9 `BUNDLE_OVER_BUDGET` | **429** | `CONTEXT_BUDGET_EXCEEDED` (`details.stage = EVIDENCE`) | **false**, no `Retry-After` |
| Pending-job bound reached | 429 | `QUEUE_FULL` | true, `Retry-After` |
| P9 `DEPENDENCY_FAILURE` after the retry policy | 502 | `DOWNSTREAM_FAILURE` (`details.stage`) | true |
| Circuit open, record store unavailable, idempotency store full | 503 | `DEPENDENCY_UNAVAILABLE` / `IDEMPOTENCY_STORE_FULL` | true, `Retry-After` |
| P9 `STAGE_TIMEOUT` after the retry policy | 504 | `DOWNSTREAM_TIMEOUT` (`details.stage`) | true |
| Synchronous or job deadline exceeded; store or graph timeout | 504 | `WORKFLOW_TIMEOUT`, `STORE_TIMEOUT`, `GRAPH_TIMEOUT` | true |
| P9 `INTERNAL_ERROR`, any unexpected exception | 500 | `INTERNAL_ERROR` | false |

**P9 mapping rule (exact).** For a `RuntimeFailure` `f`, the HTTP status is
`f.planError.map(_.httpStatusHint).getOrElse(f.code.httpStatusHint)`. The service does not
recompute these values. The `error` code and `retryable` are chosen by an exhaustive match over
`RuntimeErrorCode`, so a new P9 code fails compilation instead of falling through.

**Adopted context-budget policy (verified against P9).** P9 defines `BUNDLE_OVER_BUDGET` as a
deterministic per-query budget limit raised at EVIDENCE after a valid plan (record 001 §3). An
identical retry fails identically. Phase 10 therefore adopts `retryable: false`, sends no
`Retry-After`, and uses a distinct error code. A 429 is not automatically retryable: only
`QUEUE_FULL` (a transient capacity condition) is retryable. The client remedy for
`CONTEXT_BUDGET_EXCEEDED` is to narrow the request, for example a lower `retrieval.graphLimit`.

**Abstention is not an error.** An abstained P9 answer returns 200 with `answer.abstained = true`
and `abstentionReason`.

## 5. Query, job and result

### 5.1 `POST /v1/query` request (`p10-query-request-v1`)

```json
{
  "question": "string, 1-500 characters after trimming (required)",
  "constraints": {"yearFrom": 2015, "yearTo": 2024, "topics": [], "institutions": [], "venues": []},
  "analysis": {"operations": ["RESEARCHER_RANKING"]},
  "retrieval": {"graphLimit": 3, "vectorLimit": 30, "maxPathDepth": 6, "templateIds": []},
  "output": {"includeEvidence": false, "includeScores": true, "includeUncertainty": true},
  "execution": {"mode": "SYNCHRONOUS"}
}
```

Only `question` is required. The mapping onto P9's `PlanRequest` is mechanical:

| Request field | `PlanRequest` field |
|---|---|
| (service-generated query ID) | `queryId` |
| `question` | `question` (as given; P9 collapses whitespace) |
| `constraints.yearFrom` / `yearTo` | `yearFrom` / `yearTo` |
| `retrieval.graphLimit` / `vectorLimit` / `maxPathDepth` | `limit` / `vectorLimit` / `maxPathDepth` |
| `analysis.operations` | `requestedOperations` (wire strings, passed through; P9 validates them) |
| `retrieval.templateIds` | `requestedTemplateIds` (passed through; P9 validates them) |

The transport validates JSON types and sizes only (§6). P9 judges bounds, operations, templates and
question shape, and its typed rejection is mapped by §4. Services do not pre-empt P9 range
checks.

### 5.2 Synchronous response: 200 (`p10-query-response-v1`)

```json
{
  "schemaVersion": "p10-query-response-v1",
  "queryId": "qry-<26 base32>",
  "mode": "synchronous",
  "dataMode": "SYNTHETIC_FIXTURE",
  "fixture": "p9-l1-runtime-fixture-v1",
  "answer": { "...": "core AnswerResponse (answer-response-v1) exactly as encoded by the core codec" },
  "abstentionReason": null,
  "evidence": [ "present only when output.includeEvidence = true; p10-evidence-v1 items (§8)" ],
  "links": {"explain": "/v1/explain/<queryId>", "evidence": "/v1/evidence/{evidenceId}"}
}
```

`answer` is the core `AnswerResponse` wire JSON with no service rewrite. `includeScores=false`
omits `score` from embedded evidence. `includeUncertainty=false` is rejected with 422
`UNSUPPORTED_CONSTRAINT`, because removing claim uncertainty would edit verified P9 output. The
response sets `X-Request-Id`, `X-Trace-Id` and, on replay, `Idempotency-Replayed: true`.

### 5.3 Asynchronous response: 202 (`p10-job-accepted-v1`) with `Location: /v1/jobs/<jobId>`

```json
{"schemaVersion": "p10-job-accepted-v1", "queryId": "qry-…", "mode": "asynchronous", "jobId": "job-<26 base32>", "status": "QUEUED", "statusUrl": "/v1/jobs/job-…", "dataMode": "SYNTHETIC_FIXTURE"}
```

### 5.4 `GET /v1/jobs/{jobId}`: 200 (`p10-job-status-v1`)

```json
{"schemaVersion": "p10-job-status-v1", "jobId": "job-…", "queryId": "qry-…", "state": "QUEUED|RUNNING|SUCCEEDED|FAILED",
 "stage": "QUEUED|RUNTIME|PERSIST|DONE", "lastRuntimeStage": null, "createdAt": "…Z", "updatedAt": "…Z",
 "startedAt": null, "completedAt": null, "attempts": 0, "resultUrl": null, "error": null, "dataMode": "SYNTHETIC_FIXTURE"}
```

- Timestamps: UTC ISO-8601 with millisecond precision; `createdAt <= startedAt <= completedAt`;
  `updatedAt` never decreases.
- `stage` is the **service** stage only. `RuntimePipeline.run` exposes no progress callback
  (IR-P10-2), so no P9 stage is reported while a job is running. After completion,
  `lastRuntimeStage` is the last executed stage named in the P9 audit.
- `resultUrl` is `/v1/jobs/<jobId>/result` exactly when `state = SUCCEEDED`. For FAILED,
  `error` = `{error, message, retryable, httpStatus}` from §4.
- A job is visible only to the principal that created it; otherwise 404 `JOB_NOT_FOUND`.
- Job ID: `job-` + 26 characters of Crockford base32 from 128 random bits (SecureRandom). Query ID:
  `qry-` + 26 characters of the same kind, which is valid core `QueryId` (8-64 ASCII alphanumerics).

### 5.5 `GET /v1/jobs/{jobId}/result`

- 200 with the §5.2 body, where `mode` is `"asynchronous"` and `jobId` is added.
- 409 `JOB_NOT_COMPLETE` while QUEUED or RUNNING; 409 `JOB_FAILED` when FAILED.

### 5.6 Execution, retries, deadlines

- Exactly one P9 run per accepted query (plus bounded retries), on the bounded worker pool, always
  with `injections = Vector.empty` and `questionId = None`.
- `RuntimePipeline` thread safety under concurrent `run` calls is undocumented. service-engineer
  either shows from the code that concurrent runs share no mutable state (the shared `FaultInjector`,
  `ReadLog` and stage objects) and cites the lines, or uses one pipeline instance per worker.
- **Retry eligibility:** only `DEPENDENCY_FAILURE` and `STAGE_TIMEOUT`, at most
  `SCHOLARCHAIN_QUERY_MAX_RETRIES`, backoff 100 ms x 2^n capped at 1 s, and only while the remaining
  deadline exceeds the backoff. PLAN_REJECTED, BUNDLE_OVER_BUDGET, INTERNAL_ERROR and abstentions are
  never retried. Attempts are counted in the job, the query record, explain and `/metrics`.
- Synchronous deadline exceeded: 504 `WORKFLOW_TIMEOUT`, and nothing is stored under the
  idempotency key (§6.3). Job deadline exceeded: job FAILED with `WORKFLOW_TIMEOUT`.
- Every completed run, answered, abstained or failed, is persisted as one write-once query record:
  query ID, principal, trace and request IDs, request fingerprint, mode, timestamps, attempts, the
  answer JSON, the bundle's evidence items (core `EvidenceItem` codec plus each item's P9 quarantine
  flag), the P9 audit JSON (`TraceJson.audit`), and the mapped error (if any).

## 6. Validation, bounds and idempotency

### 6.1 Validation

- Body at most `SCHOLARCHAIN_MAX_REQUEST_BYTES` (read at most limit + 1 bytes), JSON nesting depth
  at most 8, every array at most 16 items, every array string 1-128 characters, integers within
  32-bit range.
- Unknown keys at any level give 400 `UNKNOWN_FIELD`, with the JSON path in `details.field`.
- **Known but unsupported** fields, taken from the assignment request example, give 422
  `UNSUPPORTED_CONSTRAINT`: a non-empty `constraints.topics`, `institutions` or `venues`; any
  `analysis.rankingMetric`, `includeTeamSize`, `includeBridgeMetrics`, `includeCommunities` or
  `includePaths` (the question text decides these in P9); and `output.includeUncertainty = false`.
  The assignment's full example body (line 2397) is therefore a 422 in P10-L1. That is intended,
  and it is tested.
- `execution.mode`: `SYNCHRONOUS` (default) or `ASYNCHRONOUS`; anything else is 400.

### 6.2 Response bounds

- Embedded evidence `text` is at most 2000 characters, with `textTruncated: true` when cut.
- A response over `SCHOLARCHAIN_MAX_RESPONSE_BYTES` is 500 `INTERNAL_ERROR` and is logged. It is
  never sent truncated.

### 6.3 Idempotency (`Idempotency-Key` on `POST /v1/query`)

- **Key:** optional; 1-128 characters of `[A-Za-z0-9._:-]`; otherwise 400.
- **Scope:** (principal, `POST /v1/query`, key). Keys of different principals never collide.
- **Fingerprint:** SHA-256 of the canonical JSON of the validated request with defaults applied
  (sorted keys, no insignificant whitespace). Bodies that differ only in key order, whitespace or
  explicitly written defaults have the same fingerprint.
- **Same key, same fingerprint, completed:** the stored status and body are replayed byte for byte,
  with the same `queryId` (and `jobId`), and `Idempotency-Replayed: true`. The P9 runtime is not
  invoked again, so its run counter is unchanged.
- **Same key, same fingerprint, in progress:** an asynchronous original replays its 202 job
  reference; a synchronous original gives 409 `IDEMPOTENCY_IN_PROGRESS` (retryable).
- **Same key, different fingerprint:** 409 `IDEMPOTENCY_KEY_REUSED`, even after completion.
- **Concurrency:** reservation is atomic. N concurrent identical keyed requests cause exactly one P9
  run (tested with N >= 8).
- **What is stored:** final outcomes (200, 202, 4xx, and the 5xx `INTERNAL_ERROR`). Retryable
  failures (502, 503, 504 and `QUEUE_FULL`) release the reservation, so a retry with the same key
  executes again.
- **Retention:** in memory, TTL `SCHOLARCHAIN_IDEMPOTENCY_TTL_SECONDS` (24 h), at most
  `SCHOLARCHAIN_IDEMPOTENCY_MAX_ENTRIES` entries. Expired entries are evicted first. When the store is
  full of live entries, a new keyed request gets 503 `IDEMPOTENCY_STORE_FULL`; in-flight entries are
  never evicted.
- **Restart and replica limits (stated in `/readyz` and the module doc):** idempotency records and
  jobs are process-local. A `query-api` restart forgets them, and a replay after a restart
  executes again with a new query ID. Two replicas do not share them. Persisted query records survive
  in the record directory. Replacement: the Phase 7 conditional-write store (D-P7).

## 7. Authentication and authorization (decision AD-1, proposed, local only)

- `Authorization: Bearer <token>` on every `/v1/` route. `/healthz`, `/readyz` and `/metrics` are
  unauthenticated, bound to loopback, and expose no secret, token, path or configuration value.
  Phase 12 must restrict `/metrics` to the internal network.
- `SCHOLARCHAIN_LOCAL_AUTH_FILE`:
  `{"schemaVersion": "p10-local-auth-v1", "principals": [{"principal": "local-client", "tokenSha256": "<64 hex>", "scopes": ["query:submit", "query:read", "evidence:read", "audit:read", "graph:read"]}]}`.
  The service compares SHA-256 digests in constant time. Raw tokens are generated per run by the
  caller (32 random bytes, hex), held only in that process or shell, and never written to a record,
  log or file in the repository.
- Scopes: `POST /v1/query` needs `query:submit`; jobs and results need `query:read` and ownership;
  evidence needs `evidence:read`; explain needs `audit:read`; graph needs `graph:read`.
- Real deployment authentication (for example an ALB/Cognito or IAM scheme with tokens from Secrets
  Manager) is a Phase 12 decision and is not claimed here.

## 8. Evidence and explain (`evidence-api`)

### `GET /v1/evidence/{evidenceId}`: 200 (`p10-evidence-v1`)

- The ID must parse as core `EvidenceId` (`ev1:<32 lowercase hex>`), else 400.
- A well-formed ID that no stored query record cites gives 404 `EVIDENCE_NOT_FOUND`.
- Fields: `evidenceId`, `evidenceType`, `subjectId`, `payloadRef`, `workId`, `sourceUri`, `chunkId`,
  `graphPath`, `score`, `text`, `textTruncated`, `textRole`, `quarantined`, `provenance` (core
  `Provenance` JSON as stored), `citedByQueryIds` (sorted, at most 20), `dataMode`, `fixture`.
- `text`, `textTruncated` and `textRole` follow these rules:
  - `text` is bounded as in §6.2.
  - `textRole` is `"UNTRUSTED_DATA"` for every TEXT_CHUNK and every semantic item, and
    `"DETERMINISTIC_RECORD"` otherwise.
  - A quarantined item (P9 A1 §1) is served with `text: null`, `quarantined: true` and its marker
    labels only.

### `GET /v1/explain/{queryId}`: 200 (`p10-explain-v1`)

- The ID must parse as core `QueryId`, else 400 `INVALID_QUERY_ID`; an unknown ID gives 404
  `QUERY_NOT_FOUND`.
- Body: `queryId`, `originTraceId`, `createdAt`, `mode`, `dataMode`, `fixture`, `service` and
  `runtime`.
  - `service`: `attempts`, `retries`, `idempotencyKeyPresent` (boolean only),
    `cacheHits: 0` (no cache exists in P10-L1), and `error` (the §4 code, if any).
  - `runtime`: exactly the P9 audit fields that the consumer contract allowlists. These are
    `plan`, `templateCalls`, `graphRunId`, `window`, `windowSource`, `deterministicEvidence`,
    `semanticEvidence`, `metricDefinitionLabels`, `semanticStatus`, `versions`,
    `providerExecution`, `tokenCounts` (with its note), `stages`, `retries`, the per-candidate
    `status`, `disposition`, `citedEvidenceIds`, `missingEvidenceIds`, `mismatchedEvidenceIds`,
    `notEvaluatedEvidenceIds` and `atomOutcomes`, and then `abstained`, `abstentionReason`,
    `bundleId` and `answerHash`.
  - From `error`, `runtime` carries only `code`, `stage` and `httpStatusHint`, plus
    `planError.code`, `field` and `httpStatusHint`.
- Never served: `synthesisAttempts[].rawOutput`, candidate `freeText`, semantic item text,
  `error.detail`, `planError.message`, the question text, tokens, header values, file paths.
  `notServed` lists the withheld field names.
- The P9 runtime keeps no hidden chain of thought. The verifier's reasons are rule outcomes and may
  be served.

## 9. Graph exploration (`graph-api`)

- `GET /v1/graph/nodes/{nodeId}`:
  - The node ID must be `scr1:<32 hex>` (researcher) or `scw1:<32 hex>` (work), else 400; an
    unknown ID gives 404.
  - The 200 body (`p10-graph-node-v1`) holds `nodeId`, `nodeType` and `properties`.
    - `properties` for a RESEARCHER: `displayName`, `institution` and `identityConfidence`.
    - `properties` for a WORK: `title`, `year` and `teamSize`.
  - The body also carries `graphRunId`, `window`, `dataMode` and `fixture`.
  - Nodes are looked up by ID only. There is no name search, and two researchers who share a
    display name stay two nodes.
- `GET /v1/graph/nodes/{nodeId}/neighbors`:
  - Parameters:
    - `direction` is `in`, `out` or `both` (default `both`).
    - `depth` is 1..3 (default 1).
    - `limit` is 1..200 (default 50).
    - `edgeTypes` is a comma list from `COAUTHORED_WITH`, `AUTHORED`, `HAS_TOPIC`,
      `AFFILIATED_WITH` and `PUBLISHED_IN` (default `COAUTHORED_WITH`).
    - `cursor` is opaque.
  - Validation:
    - A non-integer value or a name outside the allowlist gives 400.
    - An integer out of range gives 422 `BOUND_VIOLATION`.
    - An allowlisted edge type that the fixture source does not hold (`HAS_TOPIC`,
      `AFFILIATED_WITH`, `PUBLISHED_IN`) gives 422 `UNSUPPORTED_EDGE_TYPE`.
    - Any other parameter gives 400 `UNKNOWN_PARAMETER`.
  - Edge directions: `COAUTHORED_WITH` is undirected, so every direction value returns the same
    set. `AUTHORED` runs from researcher to work.
  - Ordering is deterministic: hop ascending, then edge type, then neighbour ID in ASCII order.
    Each neighbour appears once, at its smallest hop.
  - Each item holds `neighborId`, `nodeType`, `edgeType`, `hop` and `viaNodeId`.
    - For `COAUTHORED_WITH`, the item adds `jointPublicationCount`, `firstCollaborationYear`,
      `lastCollaborationYear` and `representativeWorkIds` from the fixture edge.
  - The page holds at most `limit` items, plus `nextCursor` (null on the last page).
  - Cursors:
    - A cursor encodes the graph run, a fingerprint of (nodeId, direction, depth, edgeTypes,
      limit) and the last key.
    - Reusing a cursor with any other parameter gives 400 `INVALID_CURSOR`.
    - Paging to the end yields every item exactly once, in the same order as one large page.
  - The expansion visits at most 10,000 nodes, else 422 `BOUND_VIOLATION`. A call that exceeds
    `SCHOLARCHAIN_GRAPH_TIMEOUT_MS` gives 504 `GRAPH_TIMEOUT`.

## 10. Non-exposure of P9 test aids (CR5-2) and of the injection hook

- No request field, query parameter, header or endpoint selects the bundle bound, a stage timeout,
  a fault, an empty semantic source, a question ID or a candidate injection.
- Unknown body fields such as `maxBundleItems`, `timeoutMs`, `inject` and `faults` give 400.
- Any query string on `POST /v1/query` gives 400.
- Headers such as `X-Max-Bundle-Items`, `X-Timeout-Ms`, `X-Inject` and `X-Fault` are ignored, and a
  test shows the outcome is byte-identical apart from the IDs.
- `src/main` of `services` contains no reference to `CandidateInjection`, `InjectionCases`,
  `FixtureTraceMain` or `withTimeout`, and never sets `maxBundleItems`. Tests reach those P9 aids
  only through an internal factory parameter (for example a `RuntimeFactory` passed to the
  application service), never through HTTP.

## 11. Circuit breaker, health and readiness

- Breakers:
  - There is one breaker per downstream: `runtime` (query-api), `recordStore` (query-api and
    evidence-api), and `graphSource` (graph-api).
  - Only retryable failures count. A breaker opens after `SCHOLARCHAIN_BREAKER_FAILURE_THRESHOLD`
    consecutive failures and stays open for `SCHOLARCHAIN_BREAKER_OPEN_MS`.
  - After that it goes half-open and admits one trial call: success closes it, and failure opens it
    again.
  - While open, calls fail fast with 503 `DEPENDENCY_UNAVAILABLE` and `Retry-After`.
  - The clock is injectable for tests.
- `GET /healthz`:
  - It is liveness only: 200
    `{"status": "UP", "unit": "<unit>", "schemaVersion": "p10-health-v1"}`.
  - It does not check dependencies, so it stays 200 while a dependency is down.
- `GET /readyz`:
  - Ready gives 200 and not ready gives 503. Both use the body
    `{"schemaVersion": "p10-ready-v1", "unit", "status": "READY|NOT_READY", "mode": "FIXTURE", "realIntegrationReady": false, "checks": [{"name", "status": "UP|DOWN|OPEN", "adapter"}], "limits": [...]}`.
  - `adapter` values: `P9_SYNTHETIC_FIXTURE`, `LOCAL_DIRECTORY_PROVISIONAL` and
    `FIXTURE_GRAPH_PROVISIONAL`.
  - `limits` names the process-local idempotency and job limits.
  - Not ready means one of: the record directory is unreadable or unwritable (`query-api`), or
    unreadable (`evidence-api`); the fixture failed to load; or a breaker is open.
  - `realIntegrationReady` is always `false` in P10-L1.
- `GET /metrics` returns the Prometheus text format. It carries these values:
  - requests by unit, route template and status;
  - a latency summary (count and sum, with p50, p95 and p99 over a bounded window);
  - timeouts, P9 runs, retries, breaker state, queued and running jobs, and idempotency replays and
    conflicts;
  - abstentions, claim-verification status counts, and evidence bundle size.

## 12. First deliverable: the local HTTP lifecycle (expected values)

A runner in an owned path, `scholarchain.services.lifecycle.LocalLifecycleMain` (services, `src/main`
or `src/test`; service-engineer chooses and reports), and an orchestrator-executed curl sequence
both perform these steps. The runner starts the three units as child JVMs from the classpath that
`sbt "export services/Runtime/fullClasspath"` prints, using
`/usr/lib/jvm/java-17-openjdk-amd64/bin/java`, a run directory
`target/p10l1-gates/<run>/records`, and a generated auth file. It stops only the child processes it
started, by PID, and then verifies that the ports are free.

Static expected values come from P9 gate I (`target/p9l1-gates/I/RQ1-F-run1/answer.json` in the P9
checkout). Evidence IDs are query-independent (`StableIds.evidenceId` takes no query ID).
`bundleId` and `answerHash` depend on the query ID (`StableIds.evidenceBundleId` hashes it), so
they are dynamic.

| # | Request | Expected |
|---|---|---|
| 1 | start `query-api`, `evidence-api`, `graph-api` with `SCHOLARCHAIN_SERVICE_MODE=fixture` | each prints its bound loopback address; no other output claims readiness |
| 2 | `GET /healthz`, `GET /readyz` on each unit | 200 `status: UP`; 200 `status: READY`, `mode: FIXTURE`, `realIntegrationReady: false` |
| 2b | start a second `evidence-api` (ephemeral port) whose record directory does not exist yet | the unit refuses to start (exit nonzero, no bind), or, if creation is deferred, `/healthz` 200 and `/readyz` 503 `NOT_READY` with check `recordStore: DOWN`. service-engineer documents which, and the test covers the readiness variant with an injected store |
| 3 | `POST /v1/query` with the RQ1-F question (`"Which three researchers have the broadest collaboration networks from 2015 to 2024, and which researchers publish papers with the largest author teams?"`), `execution.mode = ASYNCHRONOUS`, `Idempotency-Key: p10l1-<run>-k1`, a fixed `X-Trace-Id` | 202; `status: QUEUED`; `queryId` (dynamic) matches `qry-[0-9A-Z]{26}`; `jobId` (dynamic) matches `job-[0-9A-Z]{26}`; `Location` equals `statusUrl` |
| 4 | poll `GET /v1/jobs/{jobId}` every 250 ms, at most 40 attempts, 10 s deadline | ends with `state: SUCCEEDED`, `stage: DONE`, `resultUrl` set, `error: null`, timestamps ordered |
| 5 | `GET /v1/jobs/{jobId}/result` | 200; `mode: asynchronous`; `answer.schemaVersion: answer-response-v1`; `answer.queryId` equals the step 3 `queryId`; `answer.abstained: false`; researchers `scr1:…04` Dana Lopez 4 rank 1, `scr1:…05` Elif Kaya 4 rank 1, `scr1:…01` Alice Nguyen 3 rank 3; claim `c-ranking` `VERIFIED` whose `evidenceIds` equal the 12 IDs in P9 gate I `RQ1-F-run1/answer.json` (the first is `ev1:db945b605d872cdb661e66347b42fb64`); the summary begins `[SYNTHETIC_FIXTURE p9-l1-runtime-fixture-v1]` |
| 5b | the same answer, compared with an in-process `RuntimePipeline.fixture().run(PlanRequest(<step 3 queryId>, <question>))` | byte-identical `answer` JSON (this proves services do not re-render). `bundleId` and `answerHash` are dynamic but equal in both |
| 6 | take `answer.claims[0].evidenceIds[0]` from the step 5 body (not a constant) | equals `ev1:db945b605d872cdb661e66347b42fb64` |
| 7a | `GET /v1/evidence/{that id}` on `evidence-api` | 200; `evidenceId` equal; `citedByQueryIds` contains the step 3 `queryId`; `provenance` present; `dataMode: SYNTHETIC_FIXTURE` |
| 7b | `GET /v1/explain/{queryId}` | 200; `originTraceId` equals the step 3 trace ID; `runtime.bundleId` equals `answer.bundleId`; `runtime.answerHash` equals `answer.answerHash`; `runtime.deterministicEvidence` contains the step 6 ID; the `c-ranking` candidate has `status: VERIFIED`; no `rawOutput`, `freeText` or question text anywhere in the body |
| 8 | linkage assertion | query ↔ claim ↔ evidence ↔ provenance ↔ audit all agree as above, and EV-M-D-W15 `ev1:7c4c704185880753ab23bf8eaf631bee` is among the claim's evidence IDs |
| 9a | replay step 3 byte for byte (same key) | 202, the same `queryId` and `jobId`, `Idempotency-Replayed: true`; the P9 run count in `/metrics` is unchanged |
| 9b | same key, `graphLimit` changed to 2 | 409 `IDEMPOTENCY_KEY_REUSED`, `retryable: false`, `traceId` present |
| 9c | a synchronous `POST` (new key) of RQ1-F | 200 `mode: synchronous`, a new `queryId`; claim evidence IDs equal step 5 |
| 10a | `POST` an unsupported question (`"What is the weather today?"`) | 422 `UNSUPPORTED_PLAN`, `details.runtimeCode: PLAN_REJECTED`, `details.planErrorCode: UNSUPPORTED_QUESTION`, `retryable: false`, `traceId` |
| 10b | `POST` with `constraints.topics: ["distributed systems"]` | 422 `UNSUPPORTED_CONSTRAINT`, `details.field: constraints.topics` |
| 10c | `GET /v1/evidence/ev1:00000000000000000000000000000000` | 404 `EVIDENCE_NOT_FOUND` |
| 10d | `POST /v1/query` without `Authorization` | 401 `UNAUTHENTICATED` with `WWW-Authenticate` |
| 11 | stop the started PIDs | each exits; the ports are no longer listening; no other process is signalled |

The runner writes a transcript (method, path, status, the selected response fields, and the
dynamic IDs labelled as dynamic; never tokens) to `target/p10l1-gates/<run>/lifecycle.json` and
exits 0 only if every assertion holds.

## 13. Required tests (module-local, service-engineer) and their mapping

| Assignment case (line 1636-1646) | Minimum test |
|---|---|
| Successful synchronous query | RQ1-F sync, 200, static values of §12 step 5; answer byte-identical to a direct P9 run with the same query ID |
| Asynchronous query path | 202, then the job moves QUEUED → RUNNING → SUCCEEDED under a controllable gate, then the result; timestamps ordered |
| Invalid JSON | truncated JSON, wrong types and a missing `question` each give 400 `INVALID_REQUEST`; an unknown field gives 400 `UNKNOWN_FIELD` |
| Unsupported query constraint | each §6.1 unsupported field gives 422 `UNSUPPORTED_CONSTRAINT`; the assignment's full example body gives 422 |
| Missing evidence | 404 for a well-formed unknown ID; 400 for a malformed ID |
| Idempotent repeated request | replay byte-identical with one P9 run; conflict 409; 8 concurrent duplicates give exactly one run; TTL expiry (injected clock) executes again; retryable failure releases the key |
| Timeout and downstream failure | an injected METRICS_STORE FAIL gives 502 `DOWNSTREAM_FAILURE` after `1 + maxRetries` attempts; HANG with a lowered stage timeout (internal factory) gives 504 `DOWNSTREAM_TIMEOUT`; the synchronous deadline gives 504 `WORKFLOW_TIMEOUT`; graph and store timeouts give 504 |
| Unauthorized request | missing, malformed and unknown tokens give 401; a missing scope gives 403; another principal's job gives 404 |
| Health and readiness distinction | store DOWN or breaker OPEN: `/healthz` 200 and `/readyz` 503 |
| Full query-to-evidence lifecycle with fakes | the §12 sequence in-process over real loopback sockets with all three units |

Additional checks:
- The exact P9 mapping for every `RuntimeErrorCode`, with and without `planError`, for every
  `PlanErrorCode` (400 for INVALID_QUERY_ID, 422 otherwise). It includes an end-to-end 429
  `CONTEXT_BUDGET_EXCEEDED`, `retryable: false` and no `Retry-After`: RQ3-V run through an internal
  factory with `maxBundleItems = 40`, which P9 gate I showed exceeds the bound at 41 items.
- `QUEUE_FULL` 429 is retryable.
- Bounds: 413, 415, nesting, array and string bounds, and the response bound.
- Pagination stability and completeness, cursor misuse, depth, limit and edge-type bounds, and the
  expansion bound.
- Trace and request ID echo on success and on every error class, and `traceparent` parsing.
- Breaker transitions (closed → open → half-open → closed or open).
- §10 non-exposure, including the `src/main` grep.
- Researcher ambiguity: the AMB question gives 200 `abstained: true` and `AMBIGUOUS_IDENTITY`, and
  the summary keeps both `scr1:…08` and the other Hana Sato ID; graph lookups of both IDs return two
  distinct nodes with the same `displayName`.
- Log redaction: no token, Authorization value or question text appears in captured logs.
- Startup refusal for a non-fixture mode, a non-loopback host, and a record directory outside
  `target/`.

Tests compute no expectation by calling the code under test, except the direct-P9 equivalence
check in step 5b, whose purpose is exactly that comparison.

## 14. Non-goals (P10-L1)

- Container images, ECS, ALB, Cognito, IAM, Secrets Manager and Step Functions/SQS (Phase 12-14).
- Real Phase 5-8 adapters or a real provider.
- A merge with Phase 7 or Phase 8.
- Changes to `modules/rag`, `modules/core`, `modules/storage` or `prompts/**`.
- An OpenAPI document. It is optional here and recorded for Phase 12/17. If service-engineer adds
  one, it lives under `modules/services/api/` and must match the contract tests.
