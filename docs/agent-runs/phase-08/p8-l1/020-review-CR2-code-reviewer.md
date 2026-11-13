# Record 020: code-reviewer verdict for P8-CR2 (re-review), with orchestrator triage

Verdict: **REQUEST_CHANGES** (one blocking LOW, documentation only). Stored by the orchestrator.

## Orchestrator triage

| Item | Disposition |
|---|---|
| F1 HIGH, F3, F4, F5, F6, F7, T1 budget defect | Resolved per reviewer, with traced scenarios and tests |
| F2 | Partially resolved: limitation accepted, documentation inexact (N1a) |
| N1 (a, b) LOW, blocking | storage-engineer, doc-only fix to `modules/storage/EMBEDDING-LOCAL.md` (record 021) |
| N2 LOW | test-engineer: child-JVM output drained before the 300 s `waitFor`, so a hung child hangs `rag/test`/`check`. Routed (record 022) because a hang would defeat the gate |
| N3 LOW | test-engineer: `/tmp/p8t1-*` temp directories never deleted. Routed (record 022) |
| N4 INFO | Recorded; the optional independent test of the `context-over-budget` refusal is included in record 022 |
| Risk: record 011 byte inventories predate S2/R2 (`outcomeCode`, `provider` field) | Runs A-D are re-executed after the final code state (record 023) |
| Risk: target generation may keep chunks never live in the selected generation after a crash between commit and swap | Recorded as a known limitation for the local seam; folded into N1 doc fix |

## Verdict (verbatim, model output; condensed to the decision-bearing lines)

```text
VERDICT: REQUEST_CHANGES
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: P8-CR2 (record 018). Read-only; no commands run; excluded checkouts not read.
TEST RESULTS: read only: target/p8l1-gates/R2/rag-test.exit exit=0, 20 suites, 210 tests, 0 failures; storage 64/64 (gates/S2). Integrated check not yet observed finishing; not claimed.
F1 HIGH RESOLVED: EmbeddingIngestion.scala:865-873, :1034-1058 coverageProblems before validateLiveSet/commit/select. Scenario (a): blocked incomplete-relative-to-selected, exit 2, B stays selected, live sets unchanged, A lastValidation=false. Scenario (b): blocked, B not selectable. Tests ReviewRepairsSpec.scala:35-117; blocked-then-full selects (LocalGenerationStore.scala:305-311; ReviewRepairsSpec.scala:119-143). Runs A-D unaffected (Run D blocks earlier with code incomplete; FixtureRunsSpec 14/14 in R2). outcomeCode null unless Blocked; rag embeds report.toJson unchanged (LocalEmbeddingMain.scala:222; EMBEDDING-RAG-LOCAL.md:122). EMBEDDING-LOCAL.md:139-147 matches.
F2 LOW PARTIALLY RESOLVED: limitation + pinning test (ReviewRepairsSpec.scala:164-184) acceptable for a local seam; documentation not exact (N1).
F3 LOW RESOLVED (documented decision, ReviewRepairsSpec.scala:188-216); one sentence inexact (N1b).
F4 LOW RESOLVED: LocalGenerationStore.scala:221-225; ReviewRepairsSpec.scala:221-261; EMBEDDING-LOCAL.md:274-281 exact; only caller EmbeddingIngestion.scala:907 after a passing commit.
F5 LOW RESOLVED: provider derived from the configuration's fingerprints (LocalEmbeddingMain.scala:195, :251-252); providerSelection removed; LocalEmbeddingMainSpec.scala:213-235.
F6 LOW RESOLVED: dropped hit or semantic-context Left gives exit 2 (LocalEmbeddingMain.scala:388-395); EMBEDDING-RAG-LOCAL.md:134; LocalEmbeddingMainSpec.scala:237-259.
F7 LOW RESOLVED: LocalFiles.scala:50-75; LocalEventLog.scala:111-121; ReviewRepairsSpec.scala:265-327.
T1 budget defect RESOLVED: SemanticContextV1.scala:151-163 returns Left(context-over-budget...) instead of an over-budget document; envelope shortened; accounting in prompts/embedding/semantic-context-v1.md:87-120 checked (at 1,024 bytes, 5 omitted keys fit for every index, 6 refused, at the largest-digit bounds too); owner tests SemanticContextV1Spec.scala:241-322; independent test SemanticContextAdversarialSpec.scala:189-212 passes unchanged.
N1 LOW (blocking), storage-engineer:
  (a) EMBEDDING-LOCAL.md:251-256 says identical text with changed documentType is SKIPPED_CURRENT keeping old metadata; false: documentType is in the key (EmbeddingModel.scala:309-310; EMBEDDING-LOCAL.md:109); current check requires e.vectorKey == p.key (EmbeddingIngestion.scala:611-614); actual: new key, re-embedded, old key retired. Fix: remove documentType from the list; state it changes the key.
  (b) EMBEDDING-LOCAL.md:195-196 says the multi-unit batch rejection detail starts with "batch-level failure applied to all <N> units of the batch: "; for a transient failure at the retry limit it starts with "retry limit <n> reached: " (EmbeddingIngestion.scala:799-800). Fix the sentence.
N2 LOW (non-blocking), test-engineer: ChildProcess.scala:109-110 Source.fromInputStream(...).mkString reads until close before waitFor(300, SECONDS); a hung child hangs rag/test and check; Source never closed. Fix: drain on a thread or redirect to a temp file, then waitFor with timeout.
N3 LOW (non-blocking), test-engineer: EmbeddingTestSupport.scala:237 tempDir creates /tmp/p8t1-* never deleted (~400 per run). Fix: delete after each suite or create under target/.
N4 INFO, test-engineer: FixtureRunsSpec.scala:306-315 partly self-referential (provider compared with itself; only unit-norm independent; no query path despite the title); SemanticContextAdversarialSpec does not exercise context-over-budget; suites use classes outside the published surface (ManifestQueue, QueueItem/QueueState, LocalGenerationStore.vectorPath/writeVector, FixtureV1.resourceBytes) — would fail, not pass, on change. Otherwise the 13 suites are meaningful; expected values computed independently; real child JVM for restart and exit-137 kill.
RISKS: record 011 byte inventories predate P8-S2/P8-R2 (outcomeCode; provider replaces providerSelection); re-run A-D before closure for byte-level evidence. A target generation can keep chunks never live in the selected generation if a commit happened without the swap (e.g. crash); in the storage report's assumptions but not EMBEDDING-LOCAL.md. Integrated check not observed completing.
NEXT GATE: storage-engineer corrects EMBEDDING-LOCAL.md:251-256 and :195-196 (doc only); integrated sbt check completes; code-reviewer re-checks N1; N2 and N3 to test-engineer.
```
