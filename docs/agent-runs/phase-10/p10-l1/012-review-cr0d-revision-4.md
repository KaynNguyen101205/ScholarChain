# Record 012: P10-CR0d, code-reviewer verdict on record 002 revision 4 (002 + 006 + 009 + 011)

Author: orchestrator, 2026-11-13. This record archives a read-only review: code-reviewer used Read,
Grep and Glob only and ran no command. The report appears below with the harness indentation
removed. The verdict is **REQUEST_CHANGES**, with no BLOCKER or MAJOR finding. N1-N5, I-a to I-d and
the record 010 decidability note are closed. The new findings are O1 and O2 (MINOR) and I-e to I-h
(INFO). All are repaired in record 013 (revision 5), and the fresh verdict is in record 014.

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: P10-CR0d. Read-only review of record 002 revision 4 (002 rev 1 -> 006 R1-R18 -> 009 S1-S14 ->
011 T1-T10), against records 000, 005, 007, 008 and 010, the P9 runtime and core code, the P9 gate I
RQ1-F outputs, and README.md lines 1576-1658 and 2388-2578.
FILES CREATED: none. FILES MODIFIED: none. COMMANDS RUN: none (Read, Grep, Glob only).
VERDICT: REQUEST_CHANGES (no BLOCKER/MAJOR; two new MINOR, both in T1/T3; all prior MINOR and INFO
closed).

Closure:
- N1 closed. Step 5 (011:19) is the single assignment point. details.queryId is present from
  step 5 on (011:28), and the response-bound 500 (step 11) and persistence failures (step 10) are
  covered.
- N2 closed. The T2 domain and table (011:38-53) match the code:
  - PlanErrorCode has 9 values (QueryPlanner.scala:117-121).
  - RuntimeErrorCode has 5 values with 422/502/504/429/500 (StageRunner.scala:26-32).
  - PlanError.httpStatusHint is 400 for INVALID_QUERY_ID and 422 otherwise
    (QueryPlanner.scala:124-125).
  - Every RuntimeFailure( construction is at RuntimePipeline.scala:104-109 (Some(pe)), :448, :460,
    :476; StageRunner.scala:90, :98, :140; Evidence.scala:415, :459; Retrieval.scala:195. The
    only other planError assignments are RuntimePipeline.scala:102 and :574.
  - The 500 rule for a non-PLAN_REJECTED failure carrying a planError covers an unproducible case
    and does not conflict with 000-order.txt:162.
- N3 closed by T3 (011:65-81).
- N4 closed. trace.json:1907-1972 has kind SEMANTIC (:1909), the markers in order (:1914-1918),
  and payload.item.quarantined true (:1955). The item's index, label, sourcePointer and textHash
  are strings (:1953, 1961, 1966-1967). The paths agree with TraceJson.record (TraceJson.scala:195-207)
  and semanticItem (:176-193). SEM-5 is in the bundle and quarantined (audit.json:155-166).
- N5 closed. The T5 rows have all seven columns (000-order.txt:259-263). D-ADAPTER-INT carries the
  record 008 Q4 obligation, the S3 citation is corrected, and the citations are correct.
- I-a closed (T6; atomOutcomes[].detail exists in 7b data, audit.json:397-419, "detail": "verified"
  at :403).
- I-b closed (T7).
- I-c closed for timestamps and counters (T8; answerHash "sha256:"+hex per StableIds.scala:375-401,
  gate I value at answer.json:141; bundleId evb1:<32 hex> per answer.json:4, Ids.scala:207).
- I-d closed (T9). The record 010 note is closed (T10).

O1 MINOR - the synchronous-deadline outcome contradicts R6 and is undefined for a run still in the
queue (011:30-31 T1 rule 2; 011:65-66 and 77-81 T3; versus 006:17 R6).
- T1 groups step 9 (sync WORKFLOW_TIMEOUT) with "record was not persisted ... has no explain record:
  explain returns 404". R6, however, persists the late result with abandonedBySyncDeadline: true,
  "explain shows it", and its test asserts "then the record appears with the flag".
- T3 makes the sync clock include queue wait. Sync runs share the bounded pool and pass queue
  admission (002:64-65; T1 step 7), but the "not started" rule is defined only for jobs (011:67-69).
- Failure: explain for the details.queryId of a sync 504 can be read as permanently 404 or as 200
  later with the flag. For a sync request whose deadline passes while queued, whether the run later
  starts (taking a worker, writing a flagged record, counting p10_sync_abandoned_total) or is dropped
  is undefined. Test (c) covers only the running case.
- Fix: remove step 9 from T1 rule 2, or restate it as "404 until the late record is persisted". Add
  a sync queued-expiry rule (for example: not started, no record, counted) and test (d).

O2 MINOR - T1's Key column for steps 8-11 is undefined on the async path (011:22-25, 32-33; versus
006:18 R7(a)/(c), 009:25 S11, 002:284-294 §6.3, 005:121-122).
- Step 8 says DOWNSTREAM_FAILURE and DOWNSTREAM_TIMEOUT are "released", and step 10 says "released
  (5xx)", with no path qualifier.
- For async, the POST outcome is the 202, which R7(a) stores, and R7(c) and the F7(c) rationale assume
  a replay returns the 202 job reference for the job's lifetime. Rule 3 says steps 8-11 "appear in the
  job's error, not in the POST response" but does not say what happens to the key.
- T3 makes the job's WORKFLOW_TIMEOUT retryable: true.
- Failure: after an async job FAILS retryably, a same-key replay can be read either way: (a) the
  stored 202 with the FAILED jobId, or (b) the key was released, so the request runs again with a new
  jobId. The §13 test "retryable failure releases the key" (002:493) is undecidable for async, and
  under (a) the retryable: true cannot be acted on with the same key.
- Fix: state that the Key column of steps 8-11 applies to the synchronous path only. Then either keep
  the async 202 stored (a client retries a FAILED job with a new key; add a test), or define the
  release explicitly together with its interaction with R7(c) job eviction. Decide in the same
  sentence that, on the async path, step 11 (the response bound) can FAIL a job whose record step 10
  has already persisted.

I-e INFO - T8 has no patterns for dynamic values that embed or hold IDs outside the listed field
names: statusUrl (002:210), resultUrl (002:226), links.explain (002:198), and the answer's
provenance.sources[].recordId, which holds the query ID (answer.json:85, 128, 149). R17 requires a
pattern for every dynamic path. Fix: add ^/v1/jobs/job-[0-9A-Z]{26}(/result)?$ and
^/v1/explain/qry-[0-9A-Z]{26}$, and name the recordId paths under the queryId pattern.

I-f INFO - T1 silently amends R7's stored set. Runtime INVALID_QUERY_ID (400) is "stored" at 011:22
although R7 omits it (006:18; under S11 it would be released). A step 10 write-conflict 500
INTERNAL_ERROR is "released" at 011:24 although R7 lists 500 as stored. Both are decidable (the later
record governs) and unreachable or edge cases. Also state that step 8 outcomes are returned only
after step 10 persistence; otherwise a strict reading of the "fixed order" conflicts with §5.6
(002:250) and step 10e. Fix: one sentence naming both exceptions to R7.

I-g INFO - T6's forbidden-key list (011:115-117) omits `question`, which R13(i) forbids (006:24). The
current audit has no such key (TraceJson.scala:239-333), so this only weakens the check. Fix: add
`question`.

I-h INFO - T3 does not say whether service.abandonedByJobDeadline is present as false on other
records, while S3 says "(false otherwise)" for the sync flag (009:17). The R17 key-set compare
depends on it.

Contradictions: among 002/006/009/011, O1, O2 and the I-f silent amendments. With record 000: none
(the ledger format is now met). With the assignment: none (README.md:1596 says only "Create query ID
and idempotency record", so reserving before assigning is allowed; the 429/422/400 mapping agrees
with README.md:2557-2563).
Decidability: lifecycle steps 1, 2, 2b, 3, 4, 5, 5b, 6, 7a, 7b, 7c, 7d, 8, 9a-9c, 10a, 10b, 10c, 10d,
10e and 11 are decidable. The T2 mapping test, T3 tests (a)-(c) and the T4 values are decidable. Not
decidable: the key behaviour after a retryable async job failure (O2), and the explain and run
outcome for a sync deadline that passes while queued (O1). The URL fields stay loose until I-e.
ASSUMPTIONS: the gate I outputs come from the same 46f0428 code (not byte-compared); reachability
statements come from code reading, not an observed run.
RISKS: an implementer and test-engineer may resolve O1 and O2 differently, so the idempotency and
deadline tests could disagree.
MANUAL ACTION REQUIRED: none. BLOCKED-ON OWNER: none. BLOCKED-ON EVIDENCE: none.
Owner of O1, O2 and I-e..I-h: the orchestrator. No rag-engineer consult is needed.
NEXT GATE: record 002 revision 5 as a delta for O1 and O2 (INFO optional), then a fresh code-reviewer
verdict.
```
