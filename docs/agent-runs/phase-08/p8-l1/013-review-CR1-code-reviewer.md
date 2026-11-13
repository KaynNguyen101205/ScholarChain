# Record 013: code-reviewer verdict for P8-CR1 (production diff), with orchestrator triage

Verdict: **REQUEST_CHANGES**. Stored by the orchestrator; the reviewer writes nothing.

## Orchestrator triage

- F1 verified by the orchestrator against `EmbeddingIngestion.scala:809-831`: when the target
  generation is not the selected one, `entries = prevByChunk(target's own live.json) ++ expected`
  and validation checks only `expected`; the selected generation's live set is not consulted before
  `store.select` (line 861). The two failing scenarios follow directly. Runs A-D did not exercise it
  because every run passes the full fixture.
- Repair policy set by the orchestrator for F1 (consistent with record 000 section 5 "re-embed all
  eligible units in the affected indexes ... validate completeness ... before selecting"): a switch
  of selection to a different generation is allowed only if, after the merge, the candidate live
  set covers every logical chunk live in the currently selected generation, and every chunk not in
  this run's input carries the same content revision as in the selected generation; otherwise the
  commit is blocked (previous selection kept, generation not selectable, typed rejection/blocker,
  non-zero exit). Stale revisions found in the target for chunks in the input are retired as now.
- F2-F4, F7 (storage) and F5-F6 (rag) are LOW; all are routed for repair or explicit documentation.
- Routing waits for test-engineer P8-T1 (one sbt process at a time); its findings are merged into
  the same repair orders.

## Verdict (verbatim, model output)

```text
VERDICT: REQUEST_CHANGES
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: P8-CR1. Read-only review of the uncommitted production changes.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none (Read, Grep, Glob only; excluded checkouts not read).
TEST RESULTS: not run. Recorded Run A-D outputs read as data: overall counts and exits match record 002 (A 0, B 0, C 0, D 2); query after C with A refused fingerprint-mismatch exit 3, with C exit 0.

F1 HIGH — selecting a different generation does not start from what is currently being served.
  EmbeddingIngestion.scala:809-831 (prev = store.live(gid); entries = prevByChunk ++ expected; validation against expected only), :861 (store.select); LocalGenerationStore.scala:482-488 (completeness only against expected).
  (a) Run 1 fp A input R1, R2 rev1 -> A selected {R1, R2v1}. Run 2 fp B input R1, R2 rev2 -> B selected {R1, R2v2}. Run 3 fp A input R1 only: R1 reused, prev = live(A) = {R1, R2v1}, liveChanged false, targetIsSelected false -> validates, commits, selects A. Queries serve R2 rev1, superseded by rev2. success=true, exit 0, absentFromInput=1.
  (b) A selected {R1, R2}; run fp B input R1 only builds B = {R1}, validates, selects it, exit 0; R2 no longer retrievable. EMBEDDING-LOCAL.md:138-140 documents it, but it conflicts with record 000 section 5.
  No test covers partial input across a generation switch; RevisionAndConflictSpec "switching back to an earlier model" passes the full input.
  Repair: when !targetIsSelected, treat every chunk live in the selected generation but absent from this run's input as a completeness blocker, or require the candidate to cover the selected live set at the selected revisions; retire or replace any older revision in the target. Add a test for each scenario. Owner: storage-engineer.
F2 LOW — metadata-only change treated as already current (EmbeddingIngestion.scala:584-588, :593-597): identical text with changed sourcePointer, provenance sources, researcherIds or timeWindow is SKIPPED_CURRENT/reused, exit 0, stale metadata kept. Repair: document, or include a metadata digest in the current test. Owner: storage-engineer.
F3 LOW — one permanent batch failure fails every unit in the batch (EmbeddingIngestion.scala:761-769). Repair: retry a permanently failed batch at size 1 before classifying, or document. Owner: storage-engineer.
F4 LOW — EMBEDDING-LOCAL.md:249-250 overstates "marked not selectable"; recordValidationFailure keeps selectable (LocalGenerationStore.scala:305-312); public select checks only selectable (:212-215). Repair: fix doc, or make select private[embedding] or require lastValidation.passed. Owner: storage-engineer.
F5 LOW — ingest summary reports providerSelection "A" for every config (LocalEmbeddingMain.scala:189; ProviderConfig.scala:386-392). Repair: drop or derive. Owner: rag-engineer.
F6 LOW — query exits 0 when integrity check drops hits (LocalEmbeddingMain.scala:375-381). Repair: exit 2 when any hit is dropped, or document in EMBEDDING-RAG-LOCAL.md:127-132. Owner: rag-engineer.
F7 LOW — torn last event-log line swallows the next event (LocalFiles.scala:47-56; LocalEventLog.scala:43-44, :85-102); sequence numbers can repeat. Repair: write a newline first if the file does not end in one. Owner: storage-engineer.

Checked with no defect: build.sbt rag block; storage does not import rag; no hashCode/Random/clock/locale in keys, text or vectors; run ID only in provenance, metadata runId, queue, events; key = core chk1 and collision refuses the write; already-current requires full fingerprint ID; query refused on fingerprint mismatch at equal dimension; validation of dimension, non-finite, zero cosine, metadata, collisions, pointer/hash; attempt accounting, retry bound, classification, stale IN_PROGRESS resume; crash windows keep the previous selection and writes are atomic; fake embedder SHA-256 only, finite, never all-zero; render/chunk deterministic; provider example placeholders only, execution disabled, quota UNVERIFIED, USD 25 note, includes/substitutions refused, bedrock/voyage always refused; exit mapping (Run D exit 2); LOCAL PREPARATION labels.
RISKS: F1 not exercised by Runs A-D.
NEXT GATE: storage-engineer repairs F1 with the two partial-input tests; affected tests and sbt check rerun; code-reviewer re-review.
```
