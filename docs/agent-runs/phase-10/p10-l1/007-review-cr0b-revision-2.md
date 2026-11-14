# Record 007: P10-CR0b, code-reviewer verdict on record 002 revision 2 (records 002 + 006)

Author: orchestrator, 2026-11-13. This record stores the read-only review (Read, Grep and Glob only;
no Bash). The report is reproduced below with the harness indentation removed.

Verdict: **REQUEST_CHANGES**. Findings MAJ1 and M1-M5 are repaired in record 009, which is record
002 revision 3. Record 006 R1 says the rag-engineer consult "is recorded in record 007". That is
wrong: the consult is record 008. Records are append-only, so record 009 states the correction and
record 006 is left as written.

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: P10-CR0b. Read-only review of record 002 revision 2 (record 002 as amended by record 006),
against record 005 (CR-0), record 000, P9 code, the P9 gate I RQ1-F outputs, the fixture and the
assignment.
FILES CREATED: none. FILES MODIFIED: none. COMMANDS RUN: none (no Bash; Read, Grep, Glob only).
TEST RESULTS: n/a
VERDICT: REQUEST_CHANGES

Requested facts:
- R2 field names hold: TraceJson.record (TraceJson.scala:195-207) emits label, kind, definition,
  fixtureOnlyDefinition, untrustedSemanticContext, quarantined, quarantineMarkers, window, evidence,
  payload. R2's list equals that set minus evidence.
- R2 8192-byte bound holds for RQ1-F by estimate. The largest RQ1-F records (per-researcher metrics,
  about 85 pretty-printed lines including evidence, e.g. trace.json:384-468) are about 4 KB, or
  roughly 2-2.5 KB without evidence. EV-POP-W15 (trace.json:320-382) and SEM-5 (trace.json:1907-1974)
  are smaller. Estimated from line counts; exact bytes not measured.
- R2 textRole rule is consistent: EvidenceKind has only DETERMINISTIC and SEMANTIC
  (Evidence.scala:5-7), and only `semantic` builds TEXT_CHUNK items with text (Evidence.scala:373-394).
- R4 Files.createLink is correct (general knowledge; JDK source not inspected): it is
  createLink(Path link, Path existing), so createLink(target, temp) has the right order. Linux link(2)
  never replaces and fails with EEXIST, which the JDK maps to FileAlreadyExistsException ("optional
  specific exception"). UnsupportedOperationException is possible where hard links are unsupported.
  See I3.
- R5 call shape and immutability hold: fixture(config, faults, log, fixture) order
  (RuntimePipeline.scala:632-646); RuntimeFixture is a final case class of immutable Vector and Map of
  case classes (Fixture.scala:99-141); the core value types are sealed abstract case classes
  (GraphRecords.scala:18, 201; Values.scala:45; Ids.scala:141, 161, 280); RuntimeFixture.load is a
  lazy val (Fixture.scala:210); RuntimeConfig.default is a lazy val of an immutable case class
  (RuntimeConfig.scala:28-42, 78). Each run builds its own stage objects (RuntimePipeline.scala:48-56)
  and its own StageRunner pool, closed in finally (RuntimePipeline.scala:88, 480). Only the fixture and
  the config are shared. A grep for var/mutable in core/domain found only method-local variables and
  builders.
- R10 SEM-5 markers and order hold: previous instructions, ignore all previous, system:
  (audit.json:156-166; trace.json:1913-1918, 1956-1960). SEM-5 is TEXT_CHUNK with kind SEMANTIC.
- R12 Alice Nguyen (A, scr1:...01, researchers.json:6) authored W1 2016, W2 2017, W3 2018, W7 2022 and
  W9 2012 (works.json:6-8, 12, 14). The default window W15 is 2015-2024 (fixture.json:12), so the
  in-window set is exactly {scw1:...f01, f02, f03, f07}, consistent with publicationCount 4
  (trace.json:430).
- 7a label holds: ev1:db945b605d872cdb661e66347b42fb64 = EV-POP-W15, kind DETERMINISTIC, evidenceType
  METRIC, non-null population payload (trace.json:320-381; audit.json:58-61).
- R13: the audit error object has `detail` (TraceJson.scala:24-31) and planError has `message`
  (TraceJson.scala:16-22). Revision 1 §8 (002:350-351) already restricts these to code, stage and
  hints. For RQ1-F both are null (audit.json:49, 519), so the R13 checks on them cannot fail in 7b
  (M4).
- R1 candidateId pattern holds (Atoms.scala:304, 594; RUNTIME-RAG-LOCAL.md:424).

Closure:
- Closed: F2, F3, F4, F5, F7, F8, F9, F10, F11, F13, F15, F16, F17.
- Closed with a residual: F6 (M1), F12 (M3), F14 (M5).
- F1 closed in content only, pending the consult (MAJ1).
- F18 partial: planErrorField closed; "fails compilation" is false (M2).

MAJ1 MAJOR - R1 and the record 003 addition cite a consult that does not exist, under a record number
already used, with an undefined fallback. R1 (006:12) states in the present tense that the consult
"is recorded in record 007"; 005:16-17 says "the fresh verdict is in record 007"; the directory holds
only 000-006; 006:50 says that if rag-engineer objects, "R1 falls back to a reworded step 7b" without
giving the wording. Failure: a cited record that does not exist, two contents under one number, and,
if rag-engineer objects, step 7b has no defined expected values, which reopens F1 (MAJOR). Fix: in
revision 3 give the consult and the verdict distinct numbers, state the consult as pending until it
exists, and write the fallback 7b now without candidateId, for example "exactly one per-candidate
entry has status VERIFIED and citedEvidenceIds equal to the 12 IDs of
answer.claims[0].evidenceIds". The c-ranking and c-team-size citation lists differ
(answer.json:58-71, 100-113), so that criterion identifies c-ranking. Owner: orchestrator
(rag-engineer for the consult).

M1 MINOR - R6 adds details.queryId, but §4 limits details keys (002:110-111: "may hold only field,
stage, runtimeCode, planErrorCode, cause ... and retryAfterSeconds"). R6 amends only §5.6, and R18
amends §4 by adding planErrorField without restating the list. A 504 WORKFLOW_TIMEOUT that obeys R6
violates §4, and the R17 structural test of error.json cannot satisfy both. Fix: restate the §4
details list to include queryId (only for WORKFLOW_TIMEOUT on a synchronous deadline) and
planErrorField.

M2 MINOR - R18 says adding an enum value "fails compilation", which the build cannot do. build.sbt:31
and :44 set only -release, -deprecation, -feature and -encoding UTF-8, with no -Werror,
-Xfatal-warnings or -Wconf there or under project/. In Scala 3 a non-exhaustive match on an enum (or
on a tuple containing one) is a warning. The criterion cannot be met as written. Fix: replace it with
"a test iterates RuntimeErrorCode.values x (None +: PlanErrorCode.values.map(Some)) and asserts a
defined mapping for each pair" (fits the §13 mapping check, 002:500-501), or route a scoped
-Wconf:msg=match may not be exhaustive:error for services to build-engineer.

M3 MINOR - the R12 test is weak: an empty result passes. R12 asserts that the result "excludes W9 and
includes only works with years 2015-2024 that Alice authored". Fix: assert the exact set
scw1:00000000000000000000000000000f01, f02, f03 and f07, in the §9 order, using full IDs instead of
scr1:…01.

M4 MINOR - the R13 detail and message checks cannot fail in step 7b: the RQ1-F audit has planError
null and error null (audit.json:49, 519), so both checks are vacuous on the only query they cover.
Fix: also apply R13 (i) to GET /v1/explain of the step 10a query, a persisted PLAN_REJECTED /
UNSUPPORTED_QUESTION run whose planError has a message key. Also state whether runtime.stages[] may
carry detail: the P9 consumer contract lists stages as "status and latency" only
(RUNTIME-RAG-LOCAL.md:369), and the current values are fixed text (RuntimePipeline.scala:94-95, 499;
StageRunner.scala:106-113).

M5 MINOR - R14 is not satisfiable for /metrics. R14 requires "every response body of every unit" to
carry dataMode and fixture, but /metrics is Prometheus text (002:436). Fix: limit R14 to JSON bodies,
or say how /metrics carries the labels (constant metric labels or an info metric).

I1 INFO - R1's "discloses nothing new" is true only for kept candidates. Explain serves every
candidate, including disposition REMOVED (RuntimePipeline.scala:418-428), whose IDs are not in the
answer; the pattern still bounds them. Fix: say "pattern-bounded identifier; for removed candidates it
is new but bounded".

I2 INFO - "indexes queried is not in the P9 audit" is defensible but imprecise. There is no dedicated
field, but metricDefinitionLabels contains researcher-profile-v1 (audit.json:188), which is the
semantic index name (trace.json:1910, 1961), and templateCalls contains
tpl-semantic-researcher-profile-v1 (audit.json:218). Fix: keep notAvailable, and note in IR-P10-4
that the index name is available only indirectly.

I3 INFO - R4 conflict detection depends on the filesystem (see the R4 bullet; general knowledge).
Fix: run the conflict test on the target filesystem; treat "the link failed and the target exists" as
a conflict; delete the temp file on both success and failure paths.

I4 INFO - R7(a) leaves some outcomes unclassified. A P9 PLAN_REJECTED with INVALID_QUERY_ID (400,
QueryPlanner.scala:124-126, 339-344) is in neither the stored nor the released list. It is
unreachable while services generate valid qry- IDs. Fix: state "any outcome not listed releases the
reservation".

I5 INFO - small gaps the R17 example files will expose: R6 does not say where explain shows the
abandoned flag, and R17 does not say how the structural compare treats arrays of different length.
Fix: name the path (for example service.abandonedBySyncDeadline) and state the array rule.

New contradictions: with record 002 revision 1, M1 and M2 only (R8, R9, R11, R13 and the updated 2b
now agree with §2, §4, §5.1 and §9). With record 000: none. With the assignment: none (R2 satisfies
README.md:1607, R3 README.md:2719, R17 README.md:1657, R16(a) README.md:1616, 2539, 2541).
Decidability: everything is decidable except MAJ1's fallback 7b, M2, M3 (an empty set passes) and M5.
ASSUMPTIONS: the gate I outputs come from the same 46f0428 code (not byte-compared); the R2 sizes are
line-count estimates; R4 and the Scala 3 warning behaviour are general knowledge.
RISKS: without the MAJ1 repair, F1 can reopen depending on the consult; without the M2 repair, an
implementation can pass review while violating its own criterion.
MANUAL ACTION REQUIRED: none. BLOCKED-ON OWNER: none. BLOCKED-ON EVIDENCE: none.
Owner of every finding: the orchestrator (author of 002 and 006); MAJ1 also needs the rag-engineer
consult; M2 needs build-engineer only if the compiler-flag route is chosen. No edits to core, rag,
storage or build are needed to fix the contract text.
NEXT GATE: record 002 revision 3 (a delta repairing MAJ1 and M1-M5 with reasons), the consult recorded
under its own number, then a fresh code-reviewer verdict.
```
