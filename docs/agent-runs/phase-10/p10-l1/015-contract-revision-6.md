# Record 015: record 002 revision 6 (repairs for P10-CR0e)

Author: orchestrator, 2026-11-13. **The contract in effect is record 002 (revision 1), amended in
order by records 006 (R1-R18), 009 (S1-S14), 011 (T1-T10), 013 (U1-U6) and this record (V1-V5).
Where they conflict, the later record governs.** No rule here changes the P9 explain allowlist.

## V1 (P1): the deadline cut-off is the step 8 outcome

**The cut-off.**
- The synchronous deadline and the job deadline are enforced only until step 8 produces an outcome.
  That outcome is an answer, an abstention, a typed P9 failure, or the final failure after retries.
- Each query has one atomic outcome state, for example an `AtomicReference`. It starts `PENDING`.
  Exactly one of two transitions succeeds:
  - **`COMPLETED`**: set by the worker when step 8 produces its outcome;
  - **`ABANDONED`**: set by the deadline when it fires first.
- The winner fixes the abandoned flags **before** the step 10 write begins. Because the record is
  write-once (R4), the flags never need amending.

**When `COMPLETED` wins.**
- The request or job proceeds through steps 10 and 11. Step 10 is bounded by
  `SCHOLARCHAIN_STORE_TIMEOUT_MS`.
- Both `service.abandonedBySyncDeadline` and `service.abandonedByJobDeadline` are `false`.
- If a deadline passes during steps 10-11, it has **no effect**:
  - the synchronous client gets the normal step 8 response, or a step 10/11 error under U1(c)/U4;
  - the job becomes SUCCEEDED, or FAILED with the step 10/11 error.
- So a synchronous response can arrive after the nominal deadline by at most
  `SCHOLARCHAIN_STORE_TIMEOUT_MS` plus encoding time. `SERVICES-LOCAL.md` states this bound.

**When `ABANDONED` wins.** U1 (a)/(b) and T3 apply unchanged:
- the client gets 504 `WORKFLOW_TIMEOUT`, or the job becomes FAILED `WORKFLOW_TIMEOUT`;
- a late completion is persisted with the corresponding flag `true`.

**Scope.** This replaces R6's "When the synchronous deadline passes ... The client receives 504" and
T3's "becomes FAILED `WORKFLOW_TIMEOUT` at once" for the post-step-8 interval only. U1's three cases
are now exhaustive:
- (a) and (b) cover `ABANDONED` before step 8 starts and during it;
- (c) covers a `COMPLETED` run whose persistence fails.

**Test.** An injected store whose write takes 1000 ms, a synchronous deadline that falls inside that
write (internal configuration), and a step 8 outcome before the deadline. The test asserts:
- 200 with the normal body;
- explain 200 with both flags `false`;
- `p10_sync_abandoned_total` unchanged.

The asynchronous twin asserts the job SUCCEEDED, `/result` 200, and both flags `false`.

## V2 (I-i): query IDs outside the answer are dynamic

The R17/S12 structural compare has one general rule for every example file. A string value anywhere
that starts with `qry-` is dynamic and must match `^qry-[0-9A-Z]{26}$`. It must also equal the
response's own query ID, except in two places:
- the elements of `inBundleOfQueryIds` (evidence), a **dynamic array path** whose length is not
  compared and whose elements only need to match the pattern;
- `details.queryId` of error examples, which only needs to match the pattern.

The rule covers, among others, `runtime.plan.queryId` and
`runtime.plan.provenance.sources[].recordId` in explain (P9 `audit.json:9`, `:38`), as well as the U3
answer paths.

## V3 (I-j): step 10 errors carry their §4 retryable value on both paths

U4's "(retryable: true)" for a failed asynchronous persistence is replaced. On both paths, the job
`error` or the response carries the step 10 error with its §4 `retryable` value:
- `STORE_TIMEOUT` and `DEPENDENCY_UNAVAILABLE`: `true`;
- write-conflict `INTERNAL_ERROR`: `false`.

## V4 (I-k): documentation location

U2's "SERVICES-LOCAL.md and the job-status example document this" now reads: "`SERVICES-LOCAL.md`
documents this next to its job-status example. `job-status.json` is unchanged."

## V5 (I-l): concurrent same-key requests before the 202 exists

A request whose key and fingerprint match a reservation without a stored outcome yet is answered the
same way on both paths. On the asynchronous path, that is the time between step 3 and the 202. The
answer is 409 `IDEMPOTENCY_IN_PROGRESS`, `retryable: true`, `Retry-After: 1`.

Once the asynchronous 202 is stored, a replay returns it (§6.3 and U2). This amends the §6.3 sentence
"an asynchronous original replays its 202 job reference" to apply only after the 202 is stored.

The concurrency test (N >= 8 identical keyed requests, exactly one P9 run) is unchanged. It adds one
more assertion: every response is either the original's outcome, its stored replay, or 409
`IDEMPOTENCY_IN_PROGRESS`.

## Lifecycle steps after revision 6

The lifecycle steps are unchanged from the end of record 011. Step 9a replays after the step 4
polling has completed, so the 202 is stored and V5 does not apply there.
