# API reference

Two HTTP surfaces exist. They are different programs; do not mix their evidence.

| Surface | Code | What it runs on | Status |
|---|---|---|---|
| Scala services (Query, Evidence, Graph units) | `modules/services` | `SYNTHETIC_FIXTURE` mode only, loopback bind, no AWS adapters | 160 tests in `sbt check`; not deployed |
| Ohio demo gateway | `scripts/ohio_api.py` (Python, read-only) | the real DynamoDB table and S3 Vectors bucket filled by an Ohio run | demonstrated in runs 10, 11, 21 and 23; not a conforming implementation of the Scala contract (no idempotency keys, no asynchronous jobs, no `/readyz`, no `/metrics`) |

The complete behaviour of the Scala services (configuration variables, processing order, idempotency, deadlines, persistence, logs) is in
[modules/services/SERVICES-LOCAL.md](../modules/services/SERVICES-LOCAL.md). This page is the route table and the error mapping.

## Scala services: routes

Every `/v1/` route needs `Authorization: Bearer <token>`. The local scheme stores SHA-256 digests of tokens and compares them in constant
time; it is a proposal for local use, not an approved ingress scheme. Scopes: `query:submit`, `query:read`, `evidence:read`, `audit:read`,
`graph:read`. Another principal's job, result, explain or evidence answers exactly like an unknown id (404).

| Method and path | Unit | Scope | Purpose |
|---|---|---|---|
| `GET /healthz`, `GET /readyz` | all | none | liveness and readiness |
| `GET /metrics` | all | none (internal network only) | Prometheus text, `p10_*` series |
| `POST /v1/query` | Query | `query:submit` | synchronous answer or an asynchronous job; optional `Idempotency-Key` header |
| `GET /v1/jobs/{jobId}` | Query | `query:read` | job state; `resultUrl` once SUCCEEDED |
| `GET /v1/jobs/{jobId}/result` | Query | `query:read` | the result of a finished job (409 `JOB_NOT_COMPLETE` before) |
| `GET /v1/evidence/{id}` | Evidence | `evidence:read` | one evidence item of the caller's own query bundles |
| `GET /v1/explain/{queryId}` | Evidence | `audit:read` | the recorded plan and verification summary |
| `GET /v1/graph/nodes/{nodeId}` | Graph | `graph:read` | one node |
| `GET /v1/graph/nodes/{nodeId}/neighbors` | Graph | `graph:read` | neighbours by hop; `depth`, `limit` and `cursor` parameters; edge types `COAUTHORED_WITH` and `AUTHORED` |

Request body of `POST /v1/query`: JSON, at most 16,384 bytes by default, strict UTF-8, nesting depth at most 8, duplicate keys and unknown
fields rejected. `question` is a string; `retrieval.graphLimit` and other sections are validated by the transport.

## Scala services: errors

Body: `{"error","message","traceId","requestId","retryable","details","dataMode","fixture"}`. `message` is a fixed text per code and retrieved text
is never copied into it. Every error response carries a trace id.

| Status | `error` | Retryable |
|---|---|---|
| 400 | `INVALID_REQUEST`, `UNKNOWN_FIELD`, `UNKNOWN_PARAMETER`, `INVALID_PARAMETER`, `INVALID_CURSOR`, `INVALID_IDEMPOTENCY_KEY`, `INVALID_QUERY_ID`, `INVALID_JOB_ID`, `INVALID_EVIDENCE_ID`, `INVALID_NODE_ID` | no |
| 401 / 403 | `UNAUTHENTICATED` (with `WWW-Authenticate: Bearer`) / `FORBIDDEN` | no |
| 404 | `ROUTE_NOT_FOUND`, `QUERY_NOT_FOUND`, `JOB_NOT_FOUND`, `EVIDENCE_NOT_FOUND`, `NODE_NOT_FOUND` | no |
| 405 / 413 / 415 | `METHOD_NOT_ALLOWED` / `PAYLOAD_TOO_LARGE` / `UNSUPPORTED_MEDIA_TYPE` | no |
| 409 | `IDEMPOTENCY_KEY_REUSED`, `JOB_FAILED` (no); `IDEMPOTENCY_IN_PROGRESS`, `JOB_NOT_COMPLETE` (yes, `Retry-After: 1`) | see row |
| 422 | `UNSUPPORTED_CONSTRAINT`, `BOUND_VIOLATION`, `UNSUPPORTED_EDGE_TYPE`, `UNSUPPORTED_PLAN` | no |
| 429 | `CONTEXT_BUDGET_EXCEEDED` (no); `QUEUE_FULL` (yes, `Retry-After: 1`) | see row |
| 500 / 502 | `INTERNAL_ERROR` (no) / `DOWNSTREAM_FAILURE` (yes) | see row |
| 503 | `DEPENDENCY_UNAVAILABLE`, `IDEMPOTENCY_STORE_FULL` (yes, `Retry-After` set) | yes |
| 504 | `DOWNSTREAM_TIMEOUT`, `WORKFLOW_TIMEOUT`, `STORE_TIMEOUT`, `GRAPH_TIMEOUT` | yes |

Timeouts and bounds (defaults): synchronous deadline 15 s, job deadline 60 s, 2 workers, at most 32 pending jobs, 1 retry, idempotency and job
retention 86,400 s, request body 16 KiB, response 1 MiB. The authoritative list is the configuration table in `SERVICES-LOCAL.md`.

Machine-readable examples of requests and responses are in `modules/services/src/test/resources/p10-examples/`. No OpenAPI file exists.

## Ohio demo gateway (`scripts/ohio_api.py`)

Started by the Ohio driver after the store step, bound to `127.0.0.1` only. Every `/v1/*` route needs `Authorization: Bearer <OHIO_API_TOKEN>`
(compared in constant time; the token is never logged). It only reads: DynamoDB Query and Scan, S3 Vectors GetVectors and QueryVectors.

| Method and path | Purpose |
|---|---|
| `GET /health`, `GET /healthz` | liveness, no AWS call, no auth |
| `POST /v1/query` | `{"question": "...", "window": "1973-2022"}`; the question is classified by fixed keyword rules (no model) |
| `GET /v1/researchers/{id}` | metrics and coauthor adjacency |
| `GET /v1/evidence/{ce1:...}` | edge summary and evidence rows |
| `GET /v1/explain/{qry-...}` | the plan that produced an answer (kept in memory) |
| `GET /v1/graph/nodes/{id}`, `GET /v1/graph/nodes/{id}/neighbors`, `GET /v1/neighbors/{id}` | node and neighbours |

Question kinds: `BROADEST_NETWORKS`, `COAUTHORS_OF`, `PAIR_EVIDENCE`, `COMMUNITY_MEMBERS`, `SIMILAR_RESEARCHERS`. Any other question gives `422 UNSUPPORTED_PLAN`.
Every answer carries `graphRunId`, `mappingPolicyVersion`, `evidenceClass`, `contentHash` and a `backend` field. The vectors of the original store step
are deterministic fixtures, so `SIMILAR_RESEARCHERS` shows only that the vector path works (the later runs used Voyage embeddings, see
[embedding providers](ohio-embedding-providers.md)). The gateway uses no language model, so it performs no claim verification.

A recorded session against the real stores: `docs/evidence/ohio-e2e-run11/rest-demo.txt`.

**Machine-readable description (2026-11-28).** The Ohio gateway routes, parameters and error codes are also in [api/openapi-ohio-gateway.json](api/openapi-ohio-gateway.json) (OpenAPI 3.0.3, top-level response shapes only), checked against `scripts/ohio_api.py` by `experiments/check_openapi_against_source.py`. There is no such file for the Scala services.
