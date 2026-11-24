# Record 014: P10-CR0e, code-reviewer verdict on record 002 revision 5 (002 + 006 + 009 + 011 + 013)

Author: orchestrator, 2026-11-13. This record stores a read-only review. The reviewer used Read,
Grep and Glob only and ran no command. The report follows, with the harness indentation removed.

Verdict: **REQUEST_CHANGES**. There is no BLOCKER or MAJOR finding. O1, O2 and I-e to I-h are
closed. One finding is new: P1 (MINOR), with I-i to I-l (INFO). All are repaired in record 015
(revision 6), and the fresh verdict is in record 016.

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: P10-CR0e. Read-only review of record 002 revision 5 (002 rev 1 -> 006 R1-R18 -> 009 S1-S14 ->
011 T1-T10 -> 013 U1-U6), against records 000, 005, 007/008, 010 and 012, the P9 gate I RQ1-F outputs,
RUNTIME-RAG-LOCAL.md, and README.md lines 1576-1658 and 2388-2578.
FILES CREATED: none. FILES MODIFIED: none. COMMANDS RUN: none (Read, Grep, Glob only).
VERDICT: REQUEST_CHANGES (no BLOCKER/MAJOR; one new MINOR P1; all prior findings closed; four new
INFO I-i..I-l may remain).

Closure:
- O1 CLOSED: U1 (013:10-21). Case (b) "404 until the late record is persisted, then 200 with the
  flag" matches R6 (006:17) and S3 (009:17). Case (a) defines queued expiry (no run, no record,
  permanent 404, counted). Test (d) is decidable. The steps 6-7 "never started, 404" clause of the
  replaced T1 rule 2 still follows from §5.6 (002:250) and §8 (002:337-338).
- O2 CLOSED: U2 (013:23-43) scopes the T1 Key column of steps 8-11 to sync. The async 202 stays stored
  for the TTL, R7(c) eviction is kept, retry with a new key is defined, and async step 11 is defined.
  "Retryable failure releases the key" (002:493) is decidable as a sync-only rule, and the async test
  is decidable.
- I-e CLOSED for the named paths: U3 (013:45-53). The query ID appears in answer.json only at :3
  (answer.queryId), :85 and :128 (claims[].provenance.sources[].recordId) and :149
  (provenance.sources[].recordId), all USER_QUERY sources. U3 is accurate. Residual: I-i.
- I-f CLOSED: T1 (011:15-25) versus R7(a) (006:18) and S11 (009:25). Exactly two classifications
  differ: runtime INVALID_QUERY_ID stored, and the step 10 write-conflict 500 released. U4 names
  exactly these (013:57-61). Every other entry agrees. Respond-after-persist (013:63-68) makes 10e
  decidable (10a is sync by default, 006:18(d)).
- I-g CLOSED: U5 (013:72-74). The audit has only questionId (audit.json:6), so the check gives no false
  failure.
- I-h CLOSED: U6 (013:78-80).

P1 MINOR - the outcome is undefined when the deadline passes after the run finishes, during step 10
or 11. This conflicts with R6, S3 and T3 once U4 orders the response after persistence.
- Evidence: U1 says "One of three cases applies" (013:10): (a) queued, (b) "while the run is
  executing", (c) the run finishes but persistence fails (013:14-16). U4 (013:63-67) sends a sync
  outcome only after step 10 succeeds, and makes a job SUCCEEDED or FAILED only after step 10. R6
  (006:17): "When the synchronous deadline passes ... The client receives 504" and "The late result
  is persisted with abandonedBySyncDeadline: true". S3 (009:17): the abandoned run is shown true and
  false otherwise. T3 (011:70-73): "A running job whose deadline passes becomes FAILED
  WORKFLOW_TIMEOUT at once", and the late record carries abandonedByJobDeadline: true; a job in stage
  PERSIST is still state RUNNING (002:216-217). U2 (013:37-40) adds an async step 11 check between
  persistence and SUCCEEDED.
- Failure: take a sync run that completes at 14.5 s (default deadline 15 s) with a 1 s store write
  (under the 2 s default SCHOLARCHAIN_STORE_TIMEOUT_MS; reachable with an injected store). No U1 case
  applies.
  - R6 read literally requires a 504 at 15 s, but the write-once record is already being written
    with abandonedBySyncDeadline false and cannot be amended (R4). The client gets a 504 while
    explain is 200 with the flag false, contradicting S3.
  - Holding the response until persistence ends returns 200 after the deadline, contradicting R6 and
    §5.6 (002:248).
  - Async: T3 fails the job "at once", while the record being persisted and the later step 11 check
    record a non-abandoned run. The job is FAILED WORKFLOW_TIMEOUT, /result gives 409, and explain
    shows abandonedByJobDeadline false.
  - A timer-based implementation and an adversarial slow-store test can disagree on both the status
    and the flag.
- Fix: in a revision 6 delta, state the deadline cut-off for both paths. Example: "the synchronous and
  job deadlines are enforced only until step 8 produces an outcome; if step 8 completes before the
  deadline, the request or job proceeds through steps 10-11 (bounded by
  SCHOLARCHAIN_STORE_TIMEOUT_MS) with both abandoned flags false; a deadline passing during steps
  10-11 has no effect". Alternatively, decide the flag at write start and send the 504 only if the
  deadline passed before the write began. Add one sentence to U1 and T3 and a test with an injected
  slow store.
- Owner: orchestrator. No rag consult is needed.

I-i INFO - the R17 dynamic-path list still omits query-ID values outside the answer, so the
explain.json and evidence.json examples cannot pass the structural compare as written.
- Explain serves runtime.plan (002:344; RUNTIME-RAG-LOCAL.md:363). In the P9 audit,
  plan.queryId (audit.json:9) and plan.provenance.sources[].recordId (audit.json:38) hold the query
  ID.
- Evidence serves inBundleOfQueryIds, an array of query IDs whose length depends on the caller's prior
  queries (006:21).
- R17 (006:28) compares unlisted paths for equality, and S12 (009:26) requires equal array lengths
  unless the path is listed as dynamic. U3 (013:53) covers answer paths only, and T8 (011:137) names
  queryId as a path type without naming these paths.
- Fix: apply U3's qry- rule to runtime.plan.queryId and runtime.plan.provenance.sources[].recordId,
  and declare inBundleOfQueryIds a dynamic array path whose elements match ^qry-[0-9A-Z]{26}$.

I-j INFO - U4 (013:66-67) says a failed async persistence makes the job FAILED "with the step 10 error
(retryable: true)". The step 10 write-conflict error is 500 INTERNAL_ERROR, which §4 marks retryable
false (002:139, 011:24), while the sync path (U1(c), 013:16) carries §4's value. The two paths
disagree for the same error, although it is a near-unreachable store anomaly. Fix: "with the step 10
error and its §4 retryable value", or define the conflict as retryable true on both paths.

I-k INFO - U2 (013:33-34) says "SERVICES-LOCAL.md and the job-status example document this". The
job-status example is the R17 JSON file job-status.json (006:28). It cannot carry prose without an
extra key, and an extra key would fail the R17 key-set compare. Fix: "SERVICES-LOCAL.md documents this
next to its job-status example; job-status.json is unchanged".

I-l INFO - async same-key requests while the original is in progress but before its 202 exists are
undefined. §6.3 says an async original "replays its 202 job reference" (002:287-288), but U2 stores
the 202 only "when it is sent", after steps 4-7 (013:26-27). A concurrent same-key request arriving
between step 3 and the 202 has nothing to replay, and whether it waits or gets 409
IDEMPOTENCY_IN_PROGRESS is unstated. The concurrency test (002:290-291) stays decidable because it
asserts only that exactly one run happens. Fix: one sentence, for example "waits for the original's
202 or release, bounded by the sync deadline" or "409 IDEMPOTENCY_IN_PROGRESS". This is a
revision 1 rule, not new in revision 5.

Contradiction check: across 002/006/009/011/013, P1 only. U1(b) agrees with R6 and S3. U2 agrees with
R7(a)/(c), S11 and the §6.3 202 replay. U4 states the only two T1/R7 differences. T3 and U4 are
consistent, because WORKFLOW_TIMEOUT and the S3 shutdown INTERNAL_ERROR are not P9 failures. The 013
header ordering is correct. With record 000: none (the 400/422/429 mapping and hint preservation at
000-order.txt:158-167 are unchanged; test aids stay unexposed). With the assignment: none
(README.md:2566, 1655, 2567, 1616, 2536-2549, 1596).
Decidability: lifecycle steps 1-11 including 2b, 5b, 7a-7d, 9a-9c and 10a-10e are decidable (10e
relies on U4's ordering). The T2 14-pair and 4-pair tests, T3 (a)-(c), U1 test (d) and the U2 async
replay test are decidable. The R17 explain.json and evidence.json compares are decidable only once
I-i is resolved. Not decidable: a deadline that passes during steps 10-11 (P1).
ASSUMPTIONS: the gate I outputs come from the 46f0428 code (not byte-compared); reachability claims
come from code and configuration ranges (002:62, 72), not an observed run.
RISKS: with P1 open, a timer-based sync deadline and respond-after-persist diverge on status and
flags. With I-i open, the R17 test fails or the implementer widens the dynamic list ad hoc.
MANUAL ACTION REQUIRED: none. BLOCKED-ON OWNER: none. BLOCKED-ON EVIDENCE: none.
Owner of P1 and I-i..I-l: the orchestrator. No rag-engineer consult is needed.
NEXT GATE: record 002 revision 6 as a delta for P1 (INFO optional), then a fresh code-reviewer verdict.
```
