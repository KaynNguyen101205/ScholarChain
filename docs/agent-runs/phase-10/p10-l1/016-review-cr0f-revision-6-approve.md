# Record 016: P10-CR0f, code-reviewer verdict on record 002 revision 6 (002 + 006 + 009 + 011 + 013 + 015): APPROVE

Author: orchestrator, 2026-11-13. This record stores the read-only review (Read, Grep and Glob only;
no command run). The report is reproduced below with the harness indentation removed.

**Verdict: APPROVE.** No BLOCKER, MAJOR or MINOR finding remains. The contract in effect for P10-L1 is
record 002 revision 6. It consists of records 002, 006, 009, 011, 013 and 015, where the later record
governs. This is a reviewer approval of a specification, not human acceptance.

## Carried INFO items (I-m to I-p)

The reviewer marked these optional. They are not repaired by a further contract revision. The P10-S1
work order (record 004 §4, step 3) instead requires service-engineer to resolve each one in code and
document the chosen behaviour in `modules/services/SERVICES-LOCAL.md`. P10-CR1 then checks each one.
The orchestrator's recommended resolutions are:

| Item | Recommended resolution |
|---|---|
| I-m: a late `createLink` after `STORE_TIMEOUT` can make a record appear | Per-write commit guard: a writer that has lost to the store timeout never links. Its CAS state is checked immediately before `createLink`. U1(c)'s "404 permanently" then holds |
| I-n: error of an abandoned job whose late persistence fails | The job's `error` stays `WORKFLOW_TIMEOUT`. The late persistence failure is only logged and counted |
| I-o: the V1 test depends on wall-clock timing | A latch-gated store that blocks until the test has observed the deadline instant. The test asserts that the response time exceeds the deadline and that step 8 finished before it |
| I-p: order of storing the idempotency outcome and writing the response | A stored outcome is recorded before its response bytes are written |

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: P10-CR0f. Read-only review of record 002 revision 6 (002 rev 1 -> 006 R1-R18 -> 009 S1-S14 ->
011 T1-T10 -> 013 U1-U6 -> 015 V1-V5), against records 000, 012 and 014 (010 for context), the P9 gate I
RQ1-F outputs, RuntimePipeline.scala:455-482 at the P9 checkout, and README.md lines 1576-1658 and
2388-2578.
FILES CREATED: none. FILES MODIFIED: none. COMMANDS RUN: none (Read, Grep, Glob only).
VERDICT: APPROVE. No BLOCKER, MAJOR or MINOR finding remains; four new optional INFO findings
(I-m..I-p).

Closure:
- P1 CLOSED by V1 (015:7-45). The cut-off is the step 8 outcome, with one atomic PENDING -> COMPLETED
  | ABANDONED decision before the step 10 write.
  - Consistent with R4 (flags fixed before the write), R6 (504 and the late flag only for
    ABANDONED), S3, and T3 (replaced only for the post-step-8 interval).
  - A deadline during a retry backoff sets ABANDONED. The §5.6 remaining-deadline rule means a
    COMPLETED final failure is reached before the deadline.
  - U1 (a)/(b)/(c) plus V1's COMPLETED-success branch and T1 step 11 cover the state space. ABANDONED
    with failed late persistence gives the client 504 and a permanent explain 404.
  - Consistent with U2 and U4 (the overrun is bounded by SCHOLARCHAIN_STORE_TIMEOUT_MS).
  - Shutdown leaves PENDING, which is outside normal operation and not a finding.
  - The test is decidable (see I-o).
- I-i CLOSED by V2. audit.json:9 (plan.queryId) and :38 (plan.provenance.sources[0].recordId) are
  exact. A Grep of the gate I directory finds qry- only at audit.json:5, 9, 38; answer.json:3, 85,
  128, 149; and trace.json, which is not served. Evidence items carry no qry-, so evidence.json has
  qry- only in the exempt inBundleOfQueryIds. bundleId, answerHash and latencyMillis are covered by
  T8. Consistent with S12.
- I-j CLOSED by V3 (matches §4, 002:136-139; the released write-conflict key with retryable false is
  U4's deliberate exception).
- I-k CLOSED by V4.
- I-l CLOSED by V5 (agrees with the §4 409 IDEMPOTENCY_IN_PROGRESS row and T1 step 3; amends §6.3
  explicitly; the 9a note is correct).

I-m INFO - U1(c) "Explain returns 404 permanently" is not guaranteed for STORE_TIMEOUT (013:16,
011:24, R4 006:15). A step 10 createLink that completes after SCHOLARCHAIN_STORE_TIMEOUT_MS fires (for
example an injected or I/O-starved store that sleeps 2.5 s, then links, against a 2000 ms timeout)
gives the client 504 STORE_TIMEOUT, releases the key and FAILs the async job. The record then appears
with flags false and no error, explain returns 200, and inBundleOfQueryIds lists the query. No named
test checks this. Fix: either a per-write CAS before createLink, so that a writer that lost to the
timeout never links, or weaken U1(c) for STORE_TIMEOUT.
I-n INFO - the async job error for ABANDONED followed by a failed late persistence is unstated
(015:29-31, 011:74 versus 013:66-67). The job error and /result details.cause can read
WORKFLOW_TIMEOUT or STORE_TIMEOUT. Fix: "an abandoned job's error stays WORKFLOW_TIMEOUT; a late
persistence failure is logged and counted only".
I-o INFO - the V1 test depends on wall-clock timing and can pass without exercising the case
(015:39-45). The gate I run took about 274 ms (audit.json:526-527), and cold-JVM variance can give a
false 504 or a vacuous pass. Fix: a latch-gated store that blocks until the test observed the
deadline instant; assert that the response time exceeds the deadline and that step 8 finished before
it.
I-p INFO - the order of storing an idempotency outcome and writing the response is unstated
(013:26-27, 015:74-79, 002:284-286). If the response is written before the outcome is stored, an
immediate replay gets 409 IN_PROGRESS, which makes the §13 sequential replay test intermittent. Fix:
"a stored outcome is recorded before its response bytes are written".

Contradiction check: across 002/006/009/011/013/015, none at MINOR or above (015:24's "a step 10/11
error under U1(c)/U4" is a loose citation; step 11 is T1 step 11 and U2; the behaviour follows). With
record 000: none (000-order.txt:158-167 mapping unchanged; no test-aid surface, 169-171). With the
assignment: none (README.md:2566, 2561, 1630, 1657).
Decidability: all lifecycle steps 1-11 (including 2b, 5b, 7a-7d, 9a-9c, 10a-10e) and every named
module test (T2 14/4 pairs, T3 a-c, U1 d, the U2 async replay, the V1 test and its async twin, the V5
concurrency assertion, the R17/S12 compares of all ten example files, and the §13 tests) are
decidable. With I-p open, the §13 sequential replay test could be intermittent.
ASSUMPTIONS: the gate I outputs come from the 46f0428 code (not byte-compared); reachability is from
contract and code reading.
RISKS: I-m and I-p could cause rare behaviour that differs from the text in a provisional local store.
There is no data loss and no ownership or security boundary is affected.
MANUAL ACTION REQUIRED: none.
BLOCKED-ON OWNER: none.
BLOCKED-ON EVIDENCE: none.
NEXT GATE: the human or orchestrator accepts record 002 revision 6 as the P10-L1 contract (the I-m..I-p
sentences are optional), then P10-S1 to service-engineer.
```
