# Ohio REST gateway (`scripts/ohio_api.py`)

A small REST gateway that answers collaboration questions from the **real AWS stores** of the Ohio
store-and-query step: the DynamoDB table and the S3 Vectors bucket
`scholarchain-demo-store-ohio-demo-20261127-06`, loaded from the run-06 graph
`run-941471ea7036c3e89b70294d35e29fe3`.

## Honest relation to the Scala services

This is a **separate Python demo gateway over the real stores**. It is **not** the Scala
`modules/services` module, which only runs in fixture mode and has no AWS adapters. It mirrors the
Scala route names (`/v1/query`, `/v1/evidence/{id}`, `/v1/explain/{queryId}`,
`/v1/graph/nodes/{id}[/neighbors]`), the bearer-token rule and the error names (`UNSUPPORTED_PLAN`
with `planErrorCode UNSUPPORTED_QUESTION`, `NO_WINDOW_DATA`), but it is **not a conforming
implementation**: no idempotency keys, no asynchronous jobs, no per-client authorization, a fixed
question set. Replacing the Scala services would need a new sbt project with AWS adapters and a
constitutional change; this file does neither. Whether it counts as the "POST /v1/query through a
service" evidence item is the owner's judgment.

## Properties

- Binds `127.0.0.1` only. `/v1/*` needs `Authorization: Bearer $OHIO_API_TOKEN` (at least 16
  characters); without it the answer is 401. `/health` needs no token and makes no AWS call.
- **Read-only**: DynamoDB `Query` and a bounded `Scan` (at most 5 pages and 500 items), S3 Vectors
  `GetVectors` and `QueryVectors`. No write call exists in the code.
- No LLM and no Bedrock: questions are classified by fixed keyword rules. Text read from the stores
  is returned as data and never steers the plan.
- Every answer carries `provenance` (`graphRunId`, `mappingPolicyVersion`, `evidenceClass`,
  `contentHashes`) and a `backend` field naming the stores read. A field missing from a stored item
  is reported as `absent`, never invented.
- The vectors are deterministic fixtures (`deterministic-fixture-v1`), **not semantic**. "Similar
  researchers" proves the vector path works and carries no semantic signal.
- No token, header, body or question text is logged; only method, route shape and status.
- `--graph-backend` and `--semantic-backend` select from small registries. Only the DynamoDB and
  S3 Vectors backends ship. No Neptune or Bedrock backend exists.

## Routes

| Route | Purpose |
|---|---|
| `GET /health`, `/healthz` | liveness, run id, store names |
| `POST /v1/query` | `{"question": "...", "window": "1973-2022"?}`, synchronous |
| `GET /v1/researchers/{scr1:...}` | metrics and coauthor adjacency |
| `GET /v1/evidence/{ce1:...}` | edge summary and evidence rows |
| `GET /v1/explain/{qry-...}` | the plan behind an answer (in memory only) |
| `GET /v1/graph/nodes/{id}` and `/neighbors?limit=1..100` | node and neighbours (alias `/v1/neighbors/{id}`) |

Supported question kinds: broadest networks, coauthors of `scr1:...`, collaboration evidence between
two `scr1:...` ids, members of community `scr1:...`, researchers similar to `scr1:...`. Anything else
is `422 UNSUPPORTED_PLAN`.

## Commands

Run from the repository root. The environment needs `boto3` and `awscrt`; the existing venv of the
store step works.

Start the server (needs a valid `aws login` session for the profile; it checks region and account
before it binds):

    export AWS_PROFILE=scholarchain-ohio AWS_REGION=us-east-2
    export OHIO_API_TOKEN="$(python3 -c 'import secrets; print(secrets.token_urlsafe(24))')"
    /home/namkhanh/work/ohio-store/venv/bin/python scripts/ohio_api.py \
      --table scholarchain-demo-store-ohio-demo-20261127-06 \
      --vector-bucket scholarchain-demo-store-ohio-demo-20261127-06 \
      --run-id run-941471ea7036c3e89b70294d35e29fe3 --port 18090

Example call:

    curl -s -X POST http://127.0.0.1:18090/v1/query \
      -H "Authorization: Bearer $OHIO_API_TOKEN" -H 'Content-Type: application/json' \
      --data '{"question":"Which researchers have the broadest collaboration networks?"}'

Run the whole live read-only demo (starts and stops its own server, throwaway token, 12-digit
numbers masked in the output):

    scripts/ohio-api-demo.sh

Offline tests (fake boto3 clients, no AWS):

    python3 -m unittest scripts/tests/test_ohio_api.py -v

## Not verified

- The live demo and the response shapes of `get_vectors` and `query_vectors` against real S3
  Vectors. The tests use fakes that assume the documented shapes.
- Behaviour after the demo table and vector bucket are torn down: the gateway then returns 502
  `BACKEND_ERROR`.
