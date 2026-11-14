# Record 013: record 002 revision 5 (repairs for P10-CR0d)

Author: orchestrator, 2026-11-13. **The contract in effect is record 002 (revision 1), amended in
order by record 006 (R1-R18), record 009 (S1-S14), record 011 (T1-T10), and this record (U1-U6).
Where they conflict, the later record governs.** The earlier records are unchanged. No rule here
changes the P9 explain allowlist.

## U1 (O1): synchronous deadline outcomes

The synchronous deadline runs from receipt of the request (T3). One of three cases applies.

| Case | Run | Response | Query record and explain | Metric |
|---|---|---|---|---|
| (a) The deadline passes while the request **waits in the queue** | **Not started.** The request is removed from the queue and never takes a worker | 504 `WORKFLOW_TIMEOUT`, `retryable: true`, with `details.queryId` | None, ever. Explain returns 404 permanently | `p10_sync_expired_queued_total` |
| (b) The deadline passes while the run is **executing** | Continues to completion, not interrupted (S3) | 504 `WORKFLOW_TIMEOUT`, `retryable: true`, with `details.queryId` | Explain returns 404 **until** the late record is persisted. The late record carries `service.abandonedBySyncDeadline: true`, and explain then returns 200 (R6) | `p10_sync_abandoned_total` |
| (c) The run finishes but **persistence fails** (step 10) | Finished | the step 10 error, with `details.queryId` | None. Explain returns 404 permanently | the store-error counters |

This replaces T1's rule 2 (011:30-31). The idempotency key is released in all three cases. A new
**test (d)** covers case (a): an internal factory occupies every worker, a synchronous request expires
in the queue, and the test asserts the 504, that no run started (the P9 run counter is unchanged),
that explain returns 404 after the occupying runs finish, and the metric.

## U2 (O2): the idempotency key on the asynchronous path

- T1's **Key** column for steps 8-11 applies to the **synchronous path only**.
- On the asynchronous path, the POST outcome is the 202 sent after steps 6-7. That 202 is stored
  (R7(a)) when it is sent, and it **stays stored** for the idempotency TTL whatever the job's later
  outcome.
- A same-key replay with the same fingerprint returns the stored 202 for the same `jobId` and
  `queryId`, with no new run. The job status then shows the job's actual state, which may be
  FAILED.
- A job error with `retryable: true` means that a **new** submission may succeed. The client must
  use a **new** `Idempotency-Key`, or none. `SERVICES-LOCAL.md` and the job-status example document
  this.
- R7(c) still holds: evicting a job also evicts its idempotency entry. After that, a same-key request
  executes again with a new `jobId`.
- **Step 11 on the async path:** the result body is built and checked against
  `SCHOLARCHAIN_MAX_RESPONSE_BYTES` before the job is marked SUCCEEDED. If it is over the bound, the
  job becomes FAILED `INTERNAL_ERROR` (`retryable: false`). The query record persisted in step 10
  stays readable by explain and evidence, and `/result` returns 409 `JOB_FAILED`.
- **Test:** an async job made to fail retryably through an internal factory (FAIL fault). A
  same-key replay returns the same 202 and `jobId`, with no new run. A new key creates a new job that
  runs.

## U3 (I-e): more dynamic-path patterns (extends T8)

| Path | Pattern |
|---|---|
| `statusUrl`, `Location` header | `^/v1/jobs/job-[0-9A-Z]{26}$` |
| `resultUrl` | `null`, or `^/v1/jobs/job-[0-9A-Z]{26}/result$` |
| `links.explain` | `^/v1/explain/qry-[0-9A-Z]{26}$` |
| `links.evidence` | the static template `/v1/evidence/{evidenceId}` |
| `answer.queryId`, `answer.provenance.sources[].recordId`, `answer.claims[].provenance.sources[].recordId` | when the value starts with `qry-`, it must equal the response `queryId` and match `^qry-[0-9A-Z]{26}$`; every other value is static and compared exactly. These are the only answer paths that hold a query ID in the gate I RQ1-F answer (orchestrator scan of `answer.json`) |

## U4 (I-f): stated exceptions to R7, and respond-after-persist

- Two exceptions to R7(a)/S11, both deliberate:
  - **Stored:** a P9 runtime `INVALID_QUERY_ID` (400). It is final and deterministic, and
    unreachable with service-generated IDs.
  - **Released:** a step 10 write-conflict 500 `INTERNAL_ERROR`. The conflict is a store anomaly,
    and a new attempt gets a new query ID.
- Every other R7 classification is unchanged.
- **Respond after persist.** On the synchronous path, a step 8 outcome (answer, abstention or typed
  P9 failure) is sent only after step 10 has persisted the query record successfully. If step 10
  fails, U1 case (c) applies.
- **Async jobs.** A job becomes SUCCEEDED or FAILED with a P9 failure only after step 10. If
  persistence fails, the job becomes FAILED with the step 10 error (`retryable: true`).
- This order is what makes step 10e (explain of the step 10a query) decidable.

## U5 (I-g): forbidden keys

The T6 forbidden-key list adds `question`. The full list is `detail`, `message`, `rawOutput`,
`freeText`, `reasons`, `untypedNumbers`, `schemaErrors`, `synthesisAttempts` and `question`. It
applies to steps 7b and 10e.

## U6 (I-h): abandonment flags always present

Every explain body carries both `service.abandonedBySyncDeadline` and
`service.abandonedByJobDeadline` as booleans, each `false` when it does not apply. The R17 key-set
compare includes both.

## Lifecycle steps after revision 5

The steps are those listed at the end of record 011, unchanged. U1 and U2 add module tests only:
test (d) for synchronous queued expiry, and the async retryable-failure replay test.
