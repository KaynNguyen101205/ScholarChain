# Record 010: P10-CR0c, code-reviewer verdict on record 002 revision 3 (002 + 006 + 009)

Author: orchestrator, 2026-11-13. This record stores the read-only review (Read, Grep and Glob only;
no Bash). The report is reproduced below with the harness indentation removed. Verdict:
**REQUEST_CHANGES**, with no BLOCKER or MAJOR finding. Every prior finding (F1-F18, MAJ1, M1-M5,
I1-I5) and every record 008 condition is closed. Five MINOR findings (N1-N5) and four INFO findings
(I-a to I-d) are repaired in record 011 (revision 4), and the fresh verdict is in record 012.

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: P10-CR0c. Read-only review of record 002 revision 3 (002 rev 1 + 006 R1-R18 + 009 S1-S14,
later record governing), against records 000, 005, 007 and 008, the P9 runtime and core code at the
Phase 10 worktree, the fixture, the P9 gate I RQ1-F outputs and the assignment.
FILES CREATED: none. FILES MODIFIED: none. COMMANDS RUN: none (Read, Grep, Glob only).
VERDICT: REQUEST_CHANGES (no BLOCKER/MAJOR; all prior findings closed; all record 008 conditions
applied; five MINOR gaps leave criteria undecidable or contradictory).

Requested checks:
- S1(i) holds. c-ranking cites exactly 12 IDs (audit.json:376-389; answer.json:58-71). c-team-size
  cites 13: the same 12 plus ev1:e6765541046823439e3fd778432b3a61 (audit.json:455-469;
  answer.json:100-113). Both are VERIFIED and KEPT (audit.json:390, 421, 470, 511). Exactly one
  VERIFIED entry has a set equal to answer.claims[0].evidenceIds, and it is c-ranking.
  claims[0].claimId is c-ranking (answer.json:56). CandidateCodec rejects duplicate candidateIds
  (Atoms.scala:674-676).
- S8 holds by code reading (no gate I replay). For "What is the weather today?", QueryId.parse
  succeeds and the length check passes (QueryPlanner.scala:339-352); no planner pattern matches, so
  P9 returns PlanError(UNSUPPORTED_QUESTION, "question", ...) (QueryPlanner.scala:296-301) with hint
  422 (QueryPlanner.scala:125). The pipeline stops with RuntimeFailure(PLAN_REJECTED, StageName.PLAN,
  detail, Some(pe)) (RuntimePipeline.scala:101-110). break() leaves the boundary, runner.close() runs
  in finally, and finish() builds a RuntimeResult with an audit (RuntimePipeline.scala:472, 480-481,
  563-625), so the run is persistable. Audit JSON:
  - top-level "planError" = {code, field, message, httpStatusHint} (TraceJson.scala:16-22, 247);
  - "error" = {code, stage, detail, httpStatusHint, planError} (TraceJson.scala:24-31, 326), whose
    httpStatusHint is f.code.httpStatusHint = 422 (StageRunner.scala:27);
  - the stage string is "PLAN" (RuntimeConfig.scala:6-9).
  P9 nests a second planError inside "error"; S8's three-key runtime.error with a top-level planError
  is consistent with 002:350-351 and RUNTIME-RAG-LOCAL.md:373-376. In this run the PLAN stage records
  status OK (the body returned Right(Left(pe)), StageRunner.scala:106-107), and candidates is empty.
- S7 holds: A = scr1:...01 (researchers.json:6) authored W1 2016, W2 2017, W3 2018, W7 2022 and
  W9 2012 (works.json:6-8, 12, 14). In 2015-2024 that is f01, f02, f03, f07, already in §9 order.
- S4 holds: audit stages[] keys are stage, status, detail, latencyMillis (TraceJson.scala:293-299;
  audit.json:256-309); the contract says "stages (status and latency)" (RUNTIME-RAG-LOCAL.md:369).
- S5: P9 cannot produce INVALID_QUERY_ID for service-generated IDs (Ids.scala:262-267; Crockford
  base32 is alphanumeric, general knowledge). That row is reachable only through an injected factory
  or a mapping unit test. No contract change is needed.

Closure: MAJ1 closed (consult is record 008; 009:7-9 corrects the citation; S1 defines 7b with (i)
positional and (ii) candidateId). M1 closed (S5). M2 closed (S6; N2 is a residual in the new
criterion). M3 closed (S7). M4 closed (in step 10e the detail/message checks can fail, since the P9
audit has error.detail, planError.message and stages[].detail keys, TraceJson.scala:20, 28, 297).
M5 closed (S9). I1 (S1), I2 (S13), I3 (S10), I4 (S11), I5 (S3, S12) closed. Record 008 conditions:
Q1 by S1; Q2 C1-C3 by S2 (with record.evidence omitted, top-level text and record.payload.item.text
are the only places semantic text appears, TraceJson.scala:192, 205); Q4 C1/C2 by S3 (9 x 5000 ms
matches p9-runtime-v2.conf:34-43); the Q5 objection by S4; the R13 atomOutcomes point by S4 and S8
(see I-a).

N1 MINOR - S5's details.queryId rule contradicts its own list (009:19). S5 says "present exactly when
a query ID was assigned before the failure", then lists cases that omit post-assignment failures:
500 INTERNAL_ERROR for a response over SCHOLARCHAIN_MAX_RESPONSE_BYTES after a completed, persisted
run (002:274-275, 250); STORE_TIMEOUT or DEPENDENCY_UNAVAILABLE while persisting a completed run
(002:136, 138); and QUEUE_FULL and runtime-breaker 503s, where the assignment point is undefined. The
general condition says "present" for these and the list says "absent", so the R17 error.json test and
the error tests are undecidable, and a completed run whose queryId the client never receives cannot
be explained. Fix: define the assignment point (for example after validation, authorization and
idempotency reservation, before queue admission) and make the list exhaustive, including
post-run persistence failures and the response-bound 500.

N2 MINOR - the S6 cross-product test conflicts with §4 on pairs P9 never produces (009:20 versus
002:133, 135, 137, 139, 141-142). S6 iterates RuntimeErrorCode.values x (None +:
PlanErrorCode.values.map(Some)) and asserts status = planError.map(_.httpStatusHint).getOrElse(...)
for every pair. P9 attaches planError only to PLAN_REJECTED (RuntimePipeline.scala:104-109); every
other RuntimeFailure has planError None (StageRunner.scala:90, 98, 140; Evidence.scala:415, 459;
Retrieval.scala:195; RuntimePipeline.scala:448, 460, 476). For (BUNDLE_OVER_BUDGET,
Some(UNSUPPORTED_QUESTION)), S6 forces 422 while §4 maps BUNDLE_OVER_BUDGET to 429. The same applies
to DEPENDENCY_FAILURE, STAGE_TIMEOUT and INTERNAL_ERROR, which is 40 of the 50 pairs, so no `error`
code satisfies both rules and retry eligibility is undefined. Fix: restrict the domain to
(PLAN_REJECTED, Some(each)) and (each, None), and state and test one rule for a non-PLAN_REJECTED
failure that carries a planError (for example 500 INTERNAL_ERROR).

N3 MINOR - the fate of a run that outlives the async job deadline is undefined (009:17 S3 versus
002:248-250). S3 says no run future is cancelled. 002 says that on the job deadline the job is
FAILED with WORKFLOW_TIMEOUT, and that "every completed run ... is persisted". R6 defines a flag and
metric only for the sync deadline (006:17). The case is reachable: SCHOLARCHAIN_JOB_DEADLINE_MS can be
as low as 1000 (002:63), and two attempts of 9 x 5000 ms exceed the 60 s default. Whether queue wait
counts is unstated. A FAILED job can end up with a persisted answered record that /result refuses
(409 JOB_FAILED) while explain and evidence serve it. Fix: state that the late result is persisted
with a flag (for example service.abandonedByJobDeadline), that the job stays FAILED, how explain and
metrics show it, and whether queue time counts; add a test.

N4 MINOR - step 7c is ambiguous after S2. 006:21 (R10: "no non-null text inside record.payload") and
006:37 (7c "as in R10") conflict with 009:16 (S2). SEM-5's record.payload.item keeps many non-null
strings that S2 does not null: label, index, embeddingModel, sourcePointer, textHash, subjectId and
others (trace.json:1952-1971). A runner or test-engineer that reads "text" as "any string value"
fails a correct implementation. Fix: restate 7c as record.payload.item.text null,
record.payload.item.quarantined true, and top-level text null.

N5 MINOR - new ledger entries lack required fields, and one is mis-cited (009:17 S3, 009:27 S13
versus 000-order.txt:259-263 and the 003 column format at 003:9). S3 cites IR-P10-6 for "real
adapters must honour interrupts", but S13 defines IR-P10-6 as the StageRunner InterruptedException
hardening, so the adapter obligation from record 008 Q4 has no ledger row. IR-P10-5, IR-P10-6 and
the D-P8 condition have no blocked capability and no rerun command, which the human order requires
for every dependency record. Fix: add a separate row (or a D-P5..D-P8 condition) for the adapter
interrupt obligation, correct S3's citation, and give IR-P10-5, IR-P10-6 and the D-P8 condition all
seven columns ("as IR-P10-1" is acceptable for the rerun).

I-a INFO - the S8 extended key list is stated only for step 10e, where candidates is empty, so its
atomOutcomes check cannot fail there. 7b, where atomOutcomes exist (audit.json:397-419), relies on S4
through "7b (S1, S4, R13)" (009:33). Fix: state that the S8 key list also applies to 7b.
I-b INFO - the format of notServed entries is undefined. S1 uses indexed paths
(candidates[i].candidateId), while R13 calls notServed "field names" and S4 lists generic names. Its
length varies with the number of withheld candidates, so S12 needs notServed declared as a dynamic
array path.
I-c INFO - R17's "dynamic paths must match their ID patterns" gives no pattern for timestamps or
stages[].latencyMillis.
I-d INFO - S2 names "SERVICES-LOCAL.md" without a path (modules/services/SERVICES-LOCAL.md implied).

Contradictions: among 002, 006 and 009, N1 and N2 only. With record 000: none (its ledger format is
unmet, N5). With the assignment: none (S4 still serves the claim-verification outcomes and the
latency and retry counters, README.md:2545-2546; withholding these fields does not touch the
required explain items, README.md:1616-1617, 2549).
Decidability: 7a, 7b, 7d, 10a and 10e decidable; 7c only after N4 (in 10a, every POST must use
local-client for 7d's precondition to hold); the §13 mapping test is undecidable for 40 pairs (N2);
details.queryId presence is undecidable (N1); the job-deadline late result is undecidable (N3).
ASSUMPTIONS: gate I outputs come from the same 46f0428 code (not byte-compared); the step 10a/10e
outcomes come from code reading, not from an observed run; Crockford base32 being alphanumeric is
general knowledge.
RISKS: without N2 an implementer must break either S6 or §4; without N3 the async lifecycle tests
may disagree with explain and evidence for late runs.
MANUAL ACTION REQUIRED: none. BLOCKED-ON OWNER: none. BLOCKED-ON EVIDENCE: none.
Owner of N1-N5 and I-a..I-d: the orchestrator. No rag-engineer consult is needed (no change to the
P9 explain allowlist).
NEXT GATE: record 002 revision 4 (a delta for N1-N5), then a fresh code-reviewer verdict.
```
