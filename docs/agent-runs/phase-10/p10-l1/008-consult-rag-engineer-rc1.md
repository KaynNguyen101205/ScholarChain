# Record 008: P10-RC1, rag-engineer consult on the service contract (records 002 and 006)

Author: orchestrator, 2026-11-13. Order: consult only, with no file writes and no build. rag-engineer
reports that it ran read-only commands only (git log, ls, wc, grep, sed, cat) and wrote nothing. The
orchestrator checked the objection to verifier `reasons` before relying on it.
`ClaimVerifier.scala:755-785` builds `reasons` from atom `detail`, and `:207` embeds a candidate
subject string. Both are confirmed. The report is reproduced below with the harness indentation
removed.

Outcome:
- Q1: ACCEPT WITH CONDITION.
- Q2: ACCEPT WITH CONDITION.
- Q3: ACCEPT.
- Q4: ACCEPT WITH CONDITION.
- Q5: ACCEPT. It also OBJECTS to record 002 §8's sentence that verifier `reasons` may be served.
- Q6: no `modules/rag` change is required.

Record 009 applies all of the conditions and the objection.

```text
STATUS: COMPLETE (consult only: read-only, no files written, no build run)
OWNER: rag-engineer
WORK ORDER: P10-RC1 (Phase 10, P10-L1). Consult on records 002 (§5.6, §8) and 006 (R1, R2, R5, R6, R16)
against the P9-L1 consumer contract.
Code base: commit 46f0428 in /home/namkhanh/ScholarChain-phase10-services. File:line refers to
modules/rag/src/main/scala/scholarchain/rag/runtime/ unless stated; CONTRACT:N = modules/rag/RUNTIME-RAG-LOCAL.md.

Q1 (R1, candidateId in explain): ACCEPT WITH CONDITION
- candidateId is model-written. Only CandidateCodec.parse enforces the pattern
  [A-Za-z0-9][A-Za-z0-9._-]{0,63} (max 64) (Atoms.scala:304, 593-595). The pattern still permits
  64-character claim-bearing slugs such as `Bob-has-50-coauthors-2015-2024`. My KL-2 sentence ("an
  identifier, not rendered prose", CONTRACT:424-425) holds only for the fake's fixed IDs
  (AnswerSynthesis.scala:174-431).
- R1's rationale ("equals the claimId the answer already serves") holds only for a KEPT candidate
  whose answer was assembled (AnswerRenderer.scala:241, RuntimePipeline.scala:436-454). For a REMOVED
  candidate, or for a KEPT candidate in a run that failed at ANSWER (RuntimePipeline.scala:444-452),
  the ID is model text that is otherwise unserved. Serving it would leak the gist of a claim the
  verifier removed.
- Condition: serve candidateId only when it equals a claimId in the stored answer.claims. Identify
  every other candidate positionally (candidateIndex) and list candidateId for them in notServed.
  Step 7b still works (c-ranking is VERIFIED and KEPT). Defence in depth: the service re-checks the
  pattern before serving. Schema-invalid output never becomes a candidate; its IDs exist only in
  rawOutput, which is not served.

Q2 (R2, evidence record = TraceJson.record minus evidence): ACCEPT WITH CONDITION
- Safe as code: label (builder-derived from fixture labels, Evidence.scala:174-356), kind,
  definition, fixtureOnlyDefinition, untrustedSemanticContext, quarantined/quarantineMarkers
  (Evidence.scala:57-62), window, numeric and ID payloads (TraceJson.scala:95-154).
- C1 untrusted text not covered by the quarantine scan (only SEMANTIC is scanned, Evidence.scala:57-60):
  work title (TraceJson.scala:159), identity displayName/institution (TraceJson.scala:168-169), and
  all semantic item fields (TraceJson.scala:176-193). Under real data, titles and names are dataset
  strings. DETERMINISTIC_RECORD must mean "typed graph record", not "trusted text". Clients get them
  only as JSON string values, never spliced into prose.
- C2 quarantine nulling: R2's "every text value inside payload" must name the exact path,
  record.payload.item.text. The item's own `quarantined` comes from the same text
  (TraceJson.scala:180, Evidence.scala:386), so the two agree.
- C3 not a public contract: TraceJson is the internal p9-runtime-trace-v2 encoding (package.scala:21).
  The semantic payload.item shape (index, embeddingModel, embeddingConfigRevision, runId, textHash,
  sourcePointer, label) is the consumer seam I declared "not a public retrieval contract"
  (CONTRACT:383-384, SemanticContext.scala:20-24). sourcePointer is a fixture:// URI today
  (SemanticContext.scala:80-81) but could become an internal storage URI under a Phase 8 adapter.
  Fixture labels (EV-POP-W15, EV-I-<label>) are fixture conventions. The service must therefore tag
  record with recordSchema: p9-runtime-trace-v2, document it as fixture-mode diagnostic content tied to
  that version, and pin it by the R17 structural example test.

Q3 (R5, fresh pipeline per run, one shared RuntimeFixture): ACCEPT
- RuntimeFixture is a case class of immutable Vectors and immutable Maps of case classes
  (Fixture.scala:8-143) with pure lookup methods (Fixture.scala:124-140). Reachable core types are
  sealed abstract case classes with Vector or Option fields: CoauthorEdge (GraphRecords.scala:18),
  ResearcherMetrics (:201), TimeWindow (Values.scala:45), Provenance (SourceRecords.scala:22), IDs
  (Ids.scala). All are in modules/core/src/main/scala/scholarchain/domain/.
- Other mutable state, from a grep of the runtime for var, mutable, lazy val, Atomic, ThreadLocal and
  concurrent maps:
  - State vars are per run (RuntimePipeline.scala:58-79,88) and written only on the calling thread
    after future.get.
  - Acc vars are per parse (Atoms.scala:298-300).
  - StageRunner is per run (RuntimePipeline.scala:87), and its records builder is caller-thread only.
  - The lazy vals RuntimeConfig.default (RuntimeConfig.scala:78) and RuntimeFixture.load
    (Fixture.scala:210) are thread-safe Scala 3 lazy vals, immutable after init.
  - EvidenceRecord.quarantineMarkers (Evidence.scala:57) is a per-record lazy val over immutable input.
  - Pipeline members (planner, resolver, stages, builder, verifier, renderer, FakeAnswerSynthesizer)
    hold no vars, and there are no caches.
- A fresh FaultInjector per run is required, not cosmetic. Its releaseHung swaps one shared gate
  (Stores.scala:46,65), so one run's timeout would release another run's hang. ReadLog is an
  unbounded queue (Stores.scala:30). R5 avoids both.
- Note: RuntimePipeline.fixture is local only (CONTRACT:322-323); acceptable only because R14 pins
  dataMode SYNTHETIC_FIXTURE.

Q4 (R6, no interrupt after the sync deadline): ACCEPT WITH CONDITION
- Consistent with StageRunner, and in fact required. future.get (StageRunner.scala:84) catches only
  TimeoutException and ExecutionException (:85-104), and the pipeline's NonFatal catch
  (RuntimePipeline.scala:473-477) excludes InterruptedException. An interrupted caller therefore gets
  an InterruptedException thrown out of run(), with no RuntimeResult and no audit; only
  runner.close() runs (:481-482).
- C1: never cancel(true) or shutdownNow a service worker in normal operation. At shutdown, treat an
  InterruptedException from run() as no record or a service-level failure.
- A pool worker as the caller is fine: boundary/break and stop run only on the calling thread
  (RuntimePipeline.scala:93, comment :127), and no ThreadLocal is used.
- C2: use a dedicated fixed worker pool, not a ForkJoin or global ExecutionContext, because run()
  blocks in future.get.
- The R6 bound "9 x 5000 ms" matches the configuration (p9-runtime-v2.conf timeouts-ms;
  RuntimeConfig.scala:38). It omits (a) ANSWER assembly, which runs untimed on the calling thread but
  is bounded CPU work (at most 64 candidates and 32 atoms, Atoms.scala:222-223), and (b) a timed-out
  stage thread, which is interrupted and abandoned and may outlive the run. With fakes it is bounded
  by maxHangMs 10000 (Stores.scala:50); with a real adapter it depends on the adapter honouring
  interrupts, which is an adapter obligation.
- Thread budget: each run creates stageThreads (2) daemon threads and stops them in finally
  (StageRunner.scala:59-68,128). Concurrent stage threads are at most 2 x the worker pool size, plus
  abandoned timed-out threads. Stage thread names repeat across runs (p9-runtime-stage-1/2), which is
  cosmetic.

Q5 (R16b, withhold atomOutcomes[].detail): ACCEPT (agree). Other fields carrying candidate or
retrieved text:
- OBJECT to serving verifier reasons, which record 002 line 355 permits.
  - Reasons are built from atom detail (ClaimVerifier.scala:761,771,774,783; RuntimePipeline.scala:426-427
    adds a rendered-text problem).
  - They include number tokens from candidate free text (ClaimVerifier.scala:768; untypedNumbers
    :279-292).
  - Details embed model-written values at ClaimVerifier.scala:207 (subject), 322 (run), 366
    (comparator/value) and 677 (attributeKind).
  - reasons is not in my allowlist (CONTRACT:370-371) and must not be served.
- untypedNumbers and schemaErrors hold candidate free-text tokens and unknown model-written key names
  (Atoms.scala:583, 655). They are not allowlisted and must not be served.
- Safe as served:
  - stages[].detail is literal strings or error codes (StageRunner.scala:111;
    RuntimePipeline.scala:175-304,392,499).
  - templateCalls parameters are typed, with no free-text case (QueryPlanner.scala:66-84). StoreKey
    values are graph community IDs (Retrieval.scala:292,376).
  - citedEvidenceIds and missingEvidenceIds are pattern-checked EvidenceIds (Atoms.scala:602).
- plan (core QueryPlan, modules/core/src/main/scala/scholarchain/domain/RuntimeRecords.scala:311-322)
  echoes the user's researcher names, topics, venues and institutions. That is the caller's own input,
  not model text, and is acceptable under R3 owner-only access.
- semanticEvidence[].label comes from the adapter (displayLabel). It is "SEM-n" in the fixture, but a
  Phase 8 adapter must keep it non-textual (recorded as a risk).
- R13(i) should also assert no `detail` key under atomOutcomes. As written it covers only the
  runtime error.

Q6 (changes to modules/rag or contradictions): no rule requires a modules/rag change for P10-L1.
Contradictions found:
- Record 002 §8 line 355 ("The verifier's reasons ... may be served") contradicts CONTRACT:370-371
  and is unsafe (Q5). OBJECT. Withhold reasons and list it in notServed.
- R1 extends CONTRACT:370-371; accepted only under the Q1 condition.
- R2 serves seam-shaped semantic fields that CONTRACT:383-384 declares non-public; accepted only under
  Q2 C1-C3.
Proposed requests (not made; numbering is the orchestrator's):
- IR (rag, contract text): correct CONTRACT:378-379 ("reasons and atom details are rule outcomes")
  and KL-2 (CONTRACT:424-425), which become inaccurate once a real synthesizer exists, because
  details, reasons and candidateId can carry model text. List them as untrusted in the consumer
  contract.
- IR (rag, hardening): make StageRunner.run convert InterruptedException into a typed failure, restore
  the interrupt flag, and still emit the audit (StageRunner.scala:84-104; RuntimePipeline.scala:473-477).
- IR (rag, response to IR-P10-4): P9 ranking uses one stored metric with tie rules and no weighted
  fusion, so "score components and weights" would be published as the ranking metric plus the tie
  rule plus the semantic item score. The audit records semantic template IDs (Retrieval.scala:366-378)
  but not index names. The trace has them (TraceJson.scala:375), so they can be promoted to the audit.
FILES CREATED: none. FILES MODIFIED: none.
COMMANDS RUN: read-only (git log, ls, wc, grep, sed, cat) in /home/namkhanh/ScholarChain-phase10-services;
no sbt or build.
TEST RESULTS: none run (the order forbids builds).
VALIDATION RESULTS: code reading only. Observed versions (package.scala:13-24): prompt
answer-synthesis-v2, verifier p9-claim-verification-v2, planner p9-query-planner-v2, audit
p9-query-audit-v2, trace p9-runtime-trace-v2, model fake-synthesis-v1 (SYNTHETIC_FIXTURE), config
p9-runtime-config-v2. Retrieval metrics and the claim support rate were not measured (no evaluation
run under this order).
ASSUMPTIONS: services persist TraceJson audit and record JSON as produced at 46f0428; production passes
injections = Vector.empty; workers are platform threads on JDK 17.
RISKS: model-written IDs and details become a real exposure once D-LLM is enabled; adapter-supplied
semantic displayLabel and sourcePointer may carry text or internal locations; timed-out stage threads
can outlive a run if a real adapter ignores interrupts; an InterruptedException out of run() leaves
no audit.
MANUAL ACTION REQUIRED: the orchestrator applies the Q1, Q2 and Q4 conditions and the Q5 objection in
a record 002 revision and records the three proposed IRs.
BLOCKED-ON OWNER: none. BLOCKED-ON EVIDENCE: none.
NEXT GATE: the orchestrator revises the contract, then a code-reviewer review; any rag change goes
through a separate rag-engineer work order with groundedness evaluation and sbt check.
```
