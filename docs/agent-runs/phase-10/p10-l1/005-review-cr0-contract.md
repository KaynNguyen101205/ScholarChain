# Record 005: P10-CR0, code-reviewer verdict on record 002 revision 1

Author: orchestrator, 2026-11-13. This record stores the read-only review by code-reviewer (no
Bash; it used Read, Grep and Glob only). The report text follows as returned, with the harness's
indentation removed. The orchestrator spot-checked these claims, read-only, before acting on the
findings:
- `TraceJson.scala:223` emits `candidateId`;
- `TraceJson.scala:292` names the field `tokenCountsNote`;
- `TraceJson.record` (`:195-207`) carries `label`, `kind`, `definition`, `quarantineMarkers`,
  `window` and `payload`;
- `ReadLog` is an unbounded `ConcurrentLinkedQueue` (`Stores.scala:29-33`);
- the gate I RQ1-F audit lists SEM-5 `ev1:5ae279cc4ec5a4db60cd8d802ad7a6b7` as quarantined, with
  markers `previous instructions`, `ignore all previous` and `system:`.
All of these hold.

Verdict: **REQUEST_CHANGES**. The repairs are in record 006 (record 002 revision 2), and the fresh
verdict is in record 007.

---

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: P10-CR0. Read-only review of /home/namkhanh/ScholarChain-phase10-services/docs/agent-runs/phase-10/p10-l1/002-service-contract-and-expected-values.md (revision 1)
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none (no Bash available); Read, Grep, Glob only
TEST RESULTS: n/a
VALIDATION RESULTS: see verdict and findings
VERDICT: REQUEST_CHANGES

Verified correct (no finding):
- P9 entry point and signatures: RuntimePipeline.fixture(...) and run(request, injections,
  questionId) (RuntimePipeline.scala:82-86, 632-646); PlanRequest fields (QueryPlanner.scala:105-115).
- Status mapping rule: planError.httpStatusHint when present (400 only for INVALID_QUERY_ID,
  QueryPlanner.scala:124-126), else code.httpStatusHint (PLAN_REJECTED 422, DEPENDENCY_FAILURE 502,
  STAGE_TIMEOUT 504, BUNDLE_OVER_BUDGET 429, INTERNAL_ERROR 500, StageRunner.scala:26-32).
- 41 items at bound 40 matches P9 gate I 05-replay-RQ3-V-over-budget.log:313.
- Explain allowlist field names match the real audit JSON keys (TraceJson.scala:239-333, gate I
  audit.json), except that the note field is named tokenCountsNote.
- RQ1-F oracle values (gate I answer.json): claims[0].claimId = c-ranking, VERIFIED, exactly 12
  evidence IDs, first ev1:db945b605d872cdb661e66347b42fb64; EV-M-D-W15 =
  ev1:7c4c704185880753ab23bf8eaf631bee is among the 12; researchers 04 Dana Lopez 4 rank 1,
  05 Elif Kaya 4 rank 1, 01 Alice Nguyen 3 rank 3; summary prefix.
- Evidence-ID query independence: StableIds.evidenceId has no query input (StableIds.scala:265-290)
  and item provenance has no query ID (Evidence.scala:146-153, Fixture.scala:186-208); bundleId and
  answerHash both hash the query ID (StableIds.scala:293-302, 379-401).
- qry- + 26 Crockford base32 is a valid core QueryId (8-64 ASCII alphanumerics, mixed case allowed,
  Ids.scala:262-267).
- Step 10a "What is the weather today?" gives PLAN_REJECTED/UNSUPPORTED_QUESTION with field
  `question` (QueryPlanner.scala:296-301).
- Fixture facts: AMB has two Hana Sato IDs, scr1:...08 and scr1:...09 (researchers.json:13-14);
  RuntimeConfig has maxBundleItems and withTimeout (RuntimeConfig.scala:31, 40-41).

F1 MAJOR - §8 explain allowlist versus §12 step 7b (undecidable oracle). Record 002:343-349 says
runtime carries "exactly" the consumer-contract fields, and the per-candidate list has no
candidateId (matching RUNTIME-RAG-LOCAL.md:370-371). Step 7b (002:469) asserts "the c-ranking
candidate has status: VERIFIED", but candidateId exists only in the full audit (TraceJson.scala:223).
A §8-exact implementation cannot identify c-ranking, so the runner (which exits 0 only if every
assertion holds, 002:482) fails or the implementer deviates. Fix: add candidateId to the explain
per-candidate fields with a rationale (pattern-bounded, KL-2; equal to the claimId the answer
already serves), record the deviation from the P9 allowlist with a rag-engineer consult, or reword
7b so it is decidable without it.

F2 MAJOR - §5.6 and §8: the evidence API has no "compact supporting content" for deterministic
evidence. The assignment (README.md:1607) requires "provenance, source record, source URI, graph
path or text pointer, and compact supporting content". Record 002:250-253 stores only the core
EvidenceItem plus a quarantine flag, and 002:325-327 lists only EvidenceItem fields. Deterministic
items have text = None (Evidence.scala:129-169; text is set only by `semantic`). The values live in
P9's EvidenceRecord.payload, which TraceJson.payload serializes publicly (TraceJson.scala:94-174).
GET /v1/evidence/ev1:db945... (EV-POP-W15, the step-6 ID) would return text null and no content.
Fix: store and serve a bounded payload, label and definition per item from TraceJson.record or
TraceJson.payload, labelled DETERMINISTIC_RECORD.

F3 MAJOR - §5.4, §7 and §8: authorization is inconsistent and exposes query IDs and explain data
across principals. Jobs are restricted to their owner (002:228, 314), but explain and evidence check
scope only (002:314-315). citedByQueryIds lists up to 20 query IDs from all stored records with no
principal filter (002:327). Explain then serves another principal's originTraceId, plan and
templateCalls, and the core plan includes researcherNames and topics taken from that principal's
question text (audit.json:7-30, QueryPlanner.scala:426-433). Principal B reads
/v1/evidence/{common id}, harvests A's query IDs and reads A's explain records. This contradicts the
job-ownership rule and is the assignment's "Cross-tenant or unauthorized evidence access" threat
(README.md:2719). Record 003 hands this to Phases 12-13 (D-INFRA, D-AUTH). Fix: filter
citedByQueryIds to the caller's own queries and apply ownership to explain and /result, or state
explicitly that all local principals share one tenant, with a test.

F4 MAJOR - §1 provisional ports (002:45): the stated write-once mechanism does not guarantee failure
on an existing target. The text says "write to a temp file, then an atomic move that fails if the
target exists". The java.nio.file.Files.move Javadoc says that with ATOMIC_MOVE it is
implementation-specific whether an existing target is replaced or an IOException is thrown, and
Linux rename(2) replaces silently (JDK docs and POSIX semantics; src.zip is not present under
/usr/lib/jvm/java-17-openjdk-amd64, so JDK source could not be inspected). A literal implementation
silently overwrites a query record, which breaks "write-once" and "like a conditional write", on
which evidence and explain depend. Fix: specify a create-exclusive primitive, for example
Files.createLink(target, tmp), which fails with FileAlreadyExistsException, then delete the temp
file. Require a test that a second write of the same key is a conflict.

F5 MINOR - §5.6 (002:241-243): unbounded memory in a long-lived query-api. RuntimePipeline.fixture
holds one ReadLog (RuntimePipeline.scala:635, 641-643); ReadLog is an unbounded queue
(Stores.scala:29-33); every fixture read appends (Stores.scala:134, 215, 219). Both offered options
(a shared instance, or one per worker) grow memory with every query, contrary to the record's
bounded-resources stance. Fix: build a fresh pipeline per run that shares one loaded RuntimeFixture.
This also settles thread safety.

F6 MINOR - §5.6 (002:248-250): the fate of an abandoned synchronous run is undefined. The default
synchronous deadline is 15 s, while P9 can run 9 stages x 5000 ms (record 001 §3), so the run
outlives the 504. If the service cancels with an interrupt, future.get throws InterruptedException;
StageRunner catches only Timeout/Execution (StageRunner.scala:84-104) and NonFatal does not match
InterruptedException (RuntimePipeline.scala:473), so the exception escapes run with no
RuntimeResult or audit. If the service does not interrupt, the late result still falls under "every
completed run ... is persisted" (002:250) under a query ID the client never received, while the
worker stays occupied. Fix: state "do not interrupt; let it finish; persist it marked abandoned (or
discard it); count it", and test it.

F7 MINOR - §6.3: idempotency storage rules are internally inconsistent.
(a) 002:292 stores "4xx" outcomes, but the fingerprint is defined only over "the validated request"
(002:281). For 400, 413, 415, 401 and 403 no validated request exists, so the stored entry has no
fingerprint, and a corrected body with the same key is undecidable.
(b) A byte-for-byte replay (002:284) returns the original traceId and requestId in the body while the
headers carry the new ones (002:86-89).
(c) Job TTL is 3600 s (002:69) and idempotency TTL is 86400 s (002:67), so after an hour an async
replay returns a 202 for an evicted jobId that now gives 404.
(d) A fingerprint "with defaults applied" (002:281-283) conflicts with "P9 judges bounds"
(002:182-184), because the graphLimit, vectorLimit and maxPathDepth defaults are P9 configuration
(RuntimeConfig.scala:12-22).
Fix: store only outcomes of transport-valid requests; define which trace ID a replay carries; make
job TTL at least the idempotency TTL, or define the dangling-reference behaviour; and enumerate the
service-owned defaults, leaving P9-owned fields absent when not given.

F8 MINOR - question bound versus "services do not pre-empt P9" (002:162 versus 002:182-184). §5.1
states "1-500 characters after trimming", while P9 checks length after whitespace collapse and
returns 422 INVALID_PARAMETER (QueryPlanner.scala:337, 346-351). A blank question, or a long
question with collapsible whitespace, gets an undecidable expected status (400 or 422). Fix: state
whether the service checks only presence and string type (400 when missing), or define the exact
rule and its precedence.

F9 MINOR - §12 step 2b contradicts §2. §2 (002:60, 77) requires the record directory to already
exist and fails startup otherwise; step 2b (002:462) also allows "creation is deferred ... /readyz
503" and leaves the choice to the implementer. The oracle has two outcomes and §2 is not binding.
Fix: keep exit-nonzero for 2b and test readiness DOWN separately with an injected store (as §13
already does).

F10 MINOR - §8 evidence semantics: "cites" versus "in the bundle", and quarantine markers. The 404
applies to IDs "no stored query record cites" (002:324), and the field is citedByQueryIds, but §5.6
stores all bundle items (002:252). SEM-5 (quarantined) is in the RQ1-F bundle (audit.json:156-166)
but in no claim (answer.json:58-71), so under the "cites" reading the quarantine path (002:332-333)
is unreachable through the lifecycle. Quarantined items are served with "marker labels" (002:333),
but no markers field is in the field list (002:325-327), and §5.6 stores only the flag. Fix: define
the reachable set as bundle membership (or rename the field and define it as claim citation), add
quarantineMarkers to stored data and the response, and add a lifecycle or test assertion on SEM-5
ev1:5ae279cc4ec5a4db60cd8d802ad7a6b7.

F11 MINOR - §4 versus §9: graph parameter errors. §4 (002:131) maps "direction outside its bound"
to 422; §9 (002:378) maps "a name outside the allowlist" to 400 with no error code. INVALID_CURSOR
(002:394) is missing from the §4 table, and there is no rule for a forged or malformed cursor. Fix:
pick one status for direction=sideways, name the 400 code, and add INVALID_CURSOR to the table with
its malformed-cursor rule.

F12 MINOR - §9: AUTHORED edges have no window rule. The graph source is pinned to the default
window W15 (002:46), and W9 is year 2012, authored by A and G (works.json:14). Whether
neighbors(A, edgeTypes=AUTHORED) includes W9 is undecidable, and it may disagree with the W15
COAUTHORED_WITH edges. Fix: state that AUTHORED is (or is not) filtered by work.year within the
bound window.

F13 MINOR - §12 step 7b versus §8 notServed. 7b asserts "no rawOutput, freeText ... anywhere in the
body" (002:469), while 002:354 requires notServed to list those field names, so a substring check
fails on the notServed array itself. Fix: assert that no JSON key is named rawOutput or freeText,
and that the c-ranking free-text value ("Researchers ranked by distinct coauthor count from 2015 to
2024", audit.json:325) is absent.

F14 MINOR - uneven fixture labelling. Line 13-14 requires dataMode and fixture on every body
produced from fixture data, but the 202 body (002:210) and job status (002:216-218) omit fixture,
and the §4 error body (002:105) has neither, even for UNSUPPORTED_PLAN produced by the P9 fixture
planner. Fix: add both labels to these bodies, or narrow the rule at line 13.

F15 MINOR - token handling in the orchestrator curl sequence. Tokens are "held only in that process
or shell" (002:311-313), but the orchestrator runs curl (002:446), and the human order requires
returning the "exact ... request commands" (000-order.txt:209-210). A literal
-H "Authorization: Bearer <hex>" puts the token into the Bash transcript and any report that copies
the command. Fix: require reading the token from a mode-600 file outside the repo (-H @file or an
unexpanded variable reference), and require reports to show only the placeholder.

F16 MINOR - explain content: score components and atom details.
(a) The assignment explain content includes "Score components and weights" and "Indexes queried"
(README.md:1616, 2539-2541). The allowlist (002:343-349) has neither, and the gap is not recorded.
(b) 002:355-356 adopts "rule outcomes may be served", but atomOutcomes[].detail can embed a
model-written subject string verbatim: "subject " + s + " is not a researcher ID ..."
(ClaimVerifier.scala:207). This is unreachable in fixture mode but reachable with D-LLM.
Fix: record (a) as a gap or dependency; for (b), add a dependency or KL note, or serve detail only
for an allowlisted prefix set.

F17 MINOR - assignment gate "Request and response examples match contract tests" (README.md:1657).
§13 (002:484-519) has no test binding the §5, §8 and §9 examples to the implementation, and OpenAPI
is optional (002:527-528). Fix: require canonical example JSON resources, without "..."
placeholders, that module tests decode, produce and compare.

F18 INFO - §4 mapping prose. "Exhaustive match over RuntimeErrorCode" (002:143-144) alone cannot
choose between INVALID_QUERY_ID and UNSUPPORTED_PLAN; it needs PlanErrorCode too. details.field
mixes REST JSON paths (002:262) with P9 field names such as `limit` and `question.names[0]`;
consider a separate planErrorField.

ASSUMPTIONS: gate I outputs under /home/namkhanh/ScholarChain-phase09-rag/target/p9l1-gates/I/ come
from the same 46f0428 code now checked out in the Phase 10 worktree (the two checkouts were not
byte-compared). F4 relies on the Files.move Javadoc and Linux rename(2) semantics (JDK source not
available).
RISKS: if F1, F2 or F4 are not fixed, the first lifecycle cannot pass as specified, or passes with
silent overwrite and missing assignment content. F3 propagates into the Phase 12-13 handoff.
MANUAL ACTION REQUIRED: none from me; the orchestrator stores this report.
BLOCKED-ON OWNER: none.
BLOCKED-ON EVIDENCE: none.
Owning agent for every finding: the orchestrator (author of record 002 under docs/agent-runs). F1
additionally needs an amendment or a rag-engineer consult, because it changes the P9
consumer-contract explain allowlist (modules/rag/RUNTIME-RAG-LOCAL.md:361-376). No finding requires
edits to core, storage, rag code or build.sbt; all are fixable in record 002 and later in
modules/services.
NEXT GATE: record 002 revision 2 with stated change reasons (as 002:6-7 requires), then a fresh
code-reviewer verdict.
```
