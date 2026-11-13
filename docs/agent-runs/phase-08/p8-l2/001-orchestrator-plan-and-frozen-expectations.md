# Record 001: P8-L2 plan, ownership and frozen expectations

Author: orchestrator, 2026-11-13 18:26Z. Written **before any implementation**. The expectations in
section 4 are frozen here and are the comparison basis for the final report. Category: synthetic
fixtures and fakes only. No provider, AWS, network, data acquisition or spending.

## 1. Starting state (observed)

| Item | Value |
|---|---|
| Session cwd and `git rev-parse --show-toplevel` | `/home/namkhanh/ScholarChain-phase08-embedding` |
| Branch / HEAD | `phase-08-embedding-local` / `eed8da8ec816e5393cdbf1f3a089a803eecc8c29` (parent `33ca7b0`) |
| `git status --short` | clean (0 entries); no newer local work to preserve |
| Acceptance basis | records 056 (human acceptance, verbatim) and 057 (commit handoff) in `docs/agent-runs/phase-08/p8-l1/` |
| Marker `.claude/.last-test-run` | 2026-11-13 11:25:21.382 CST (record 051 check) |
| Other sessions | one `sparkAnalytics/test` sbt JVM from another checkout; load average 3.4 |

## 2. Scope and owners (existing boundaries, `docs/agents.md`)

| Order | Owner | Writes | Item |
|---|---|---|---|
| P8-T5 | `test-engineer` | `tests/adversarial/embedding/**` only | Independent tests for PB1, PB2, pre-embedding switch block and a permitted switch, written from this record **before** the implementation; reproduction run before; re-run after |
| P8-S9 | `storage-engineer` | `modules/storage/**` only | PB1 metadata-only update, PB2 failure isolation, switch pre-check; module tests; `EMBEDDING-LOCAL.md` |
| P8-CR9 | `code-reviewer` | nothing | Independent read-only review of the final diff |
| Handoffs | orchestrator | `docs/agent-runs/phase-08/p8-l2/**` only | P7 -> P8 (read-only inspection of `e0fb89f`), P8 -> P9 (semantic-context v1) |

Not touched: `modules/core`/`core212` (the `chk1` identity is unchanged), `build.sbt`, `project/*`,
`modules/rag/**`, `prompts/**` (no rag change is needed: the entry point prints counts through
`IngestionCounts.asPairs`), the constitution, other worktrees, and every semantic-context v1 binding
file (section 5 of record 005 pins them). Bedrock/Voyage placeholders stay non-executable.

Sequencing: one sbt process at a time in this worktree. P8-T5 (tests and "before" run) -> P8-S9
(implementation) -> P8-T5 "after" run -> Runs A-D replay -> full `sbt check` -> P8-CR9. The
handoff records are written by the orchestrator during P8-T5/P8-S9 and need no sbt.

## 3. Policies to implement (storage design decisions, proposed by the orchestrator)

### 3.1 PB1: metadata-only update (same text, same fingerprint)

- The non-key metadata fields of a unit are the fields that reach stored metadata or provenance and
  are in neither the `chk1` vector key nor the content revision: `sourcePointer`, provenance,
  `researcherIds`, `communityIds`, `workIds`, `topicIds`, `institutionIds`, `timeWindow`
  (storage-engineer confirms the exact set from `VectorMetadataSchema.forUnit` and documents it).
  The writing run's `runId` is excluded from the comparison.
- "Already current" additionally requires the chunk's **effective** metadata digest to equal the
  unit's. Same key, revision and fingerprint with a different digest is a **metadata-only update**:
  no provider call; the stored vector values are reused; the vector file is never rewritten (the
  write-once key policy stands); the new metadata and provenance are recorded create-only and the
  live entry references them; the commit goes through the existing validation (completeness,
  compatibility, integrity, metadata schema and limits) and the PB3 manifest covers the reference.
- Queries (`LocalVectorQuery.query` -> `QueryHit.metadata`) and any store read of a live chunk return
  the effective metadata.
- Byte compatibility: state written without any metadata update is byte-identical to P8-L1 state
  (Runs A-D replay must reproduce record 051's state hashes, event logs excluded).
- Out of scope, kept as documented: a chunk **carried** into a switch (absent from the input) keeps
  the target's stored metadata (PB1 controls in `CarriedIdentitySpec` and `Pb5CarriedIdentitySpec`).

### 3.2 PB2: permanent failure isolation within a batch

- A `Permanent` failure of a provider call with **more than one** unit is not attributed to any
  unit. Each unit of that batch with `attempts < maxAttempts` returns to `PENDING`, marked (durably,
  so a resume keeps it) to be sent **alone**. A `Permanent` failure of a single-unit call is that
  unit's failure: `FAILED_PERMANENT`, never sent again in the run, including on resume or replay of
  the same run ID.
- Attempt accounting is unchanged: an attempt is counted on entry to `IN_PROGRESS`, at most
  `maxAttempts` per unit and run, `embeddingCalls` counts units sent per attempt. A unit already at
  `maxAttempts` cannot be isolated and fails with the batch-level detail (decision F3 becomes the
  fallback, e.g. `maxAttempts = 1`). Transient failures keep their L1 behaviour.
- Valid units of the batch are embedded, written and `SUCCEEDED`. The index commit stays blocked
  (`incomplete`) while any unit of the index failed: the completeness invariant is not relaxed, the
  previous selection stays. A later run without (or with a corrected) failing unit reuses the stored
  vectors without provider calls. (Partial commit is an owner decision, see record 001 section 6.)

### 3.3 Switch pre-check (coverage before embedding)

- When an index has a selected generation and the target generation is a different one, the
  coverage rule (`EmbeddingIngestion.coverageProblems`) is evaluated **before** any queue write,
  document write, generation creation or provider call for that index, over the candidate the commit
  would build (this run's eligible entries plus the selected-but-absent chunks taken from the target's
  committed live set). If it fails, the index is `BLOCKED` with `incomplete-relative-to-selected`,
  with zero provider calls, and the selection and every committed live set stay unchanged. The
  post-embedding check stays as defence in depth. Any switch blocked by the pre-check would also
  have been blocked after embedding.

## 4. Frozen expectations (synthetic units; fake providers; default bounds unless stated)

Names: indexes `researcher-profile-v1` (X) and `paper-abstract-v1` (P); fingerprints fpA, fpB
(same dimension, different model ID); "calls" = provider `embed` invocations observed by the fake;
"texts" = texts received by the fake; counts are the invocation's report counts.

### PB1

| Step | Input | Expected |
|---|---|---|
| 1 | run 1, fpA, X: R1, R2 | calls 1 (batch of 2), embeddingCalls 2, vectorsWritten 2, SELECTED, exit 0 |
| 2 | run 2, fpA, X: R1 with only `sourcePointer` changed, R2 unchanged | **calls 0**, embeddingCalls 0, vectorsWritten 0, alreadyCurrent 1, `metadataUpdated` 1, reusedVectors 0, revisionsRetired 0, generationsCreated 0, selectedGenerationChanged 0, outcome `LIVE_SET_UPDATED`, exit 0; R1's vector file bytes and values identical to step 1; query hit for R1 has the new `sourcePointer`; R2 unchanged |
| 3 | run 2 again (same run ID, same input) | calls 0, vectorsWritten 0, exit 0; every file outside the per-run files (`events/`, `runs/`, `queue/`) byte-identical to after step 2 |
| 4 | run 3 (new run ID), same input as step 2 | calls 0, alreadyCurrent 2, `metadataUpdated` 0, outcome `UNCHANGED`, exit 0; same byte identity as step 3 |

### PB2

| Step | Input | Expected |
|---|---|---|
| 1 | run 1, fpA, P: W1, W2, W3; W2's text fails permanently; provider maxBatchSize 4 | calls 4, batch sizes `[3,1,1,1]`, texts 6, embeddingCalls 6, vectorsWritten 2 (W1, W3), rejected 1: W2 with its `vectorKey`, `logicalDocumentId` `work:W2`, code `provider-permanent`, `permanent`, attempts 2, detail equal to the provider's reason (no batch prefix); queue W1, W3 `SUCCEEDED`, W2 `FAILED_PERMANENT`; outcome BLOCKED `incomplete`; no selection; exit 2 |
| 2 | run 1 again (same run ID) | **calls 0**; W2 not retried, W1/W3 not re-embedded; rejected 1 (W2, attempts 2); exit 2; state outside per-run files unchanged |
| 3 | run 2 (new run ID): W1, W3 | **calls 0**, reusedVectors 2, vectorsWritten 0, SELECTED, exit 0 |
| 3' | run 2' (new run ID, fresh state after step 2): W1, W2, W3 | calls 1 (batch `[1]`, W2 only), W1/W3 reused; W2 attempts 1, permanent; exit 2 (bounded: one attempt per new run) |
| 4 | maxAttempts 1, W1..W3, W2 bad | calls 1, all 3 `FAILED_PERMANENT`, attempts 1, batch-level detail (F3 fallback) |

### Switch

| Step | Input | Expected |
|---|---|---|
| 1 | run 1, fpA, X: R1, R2 | SELECTED fpA |
| 2 | run 2, fpB, X: R1, R3 (R2 absent; fpB generation does not exist) | **calls 0**, embeddingCalls 0, vectorsWritten 0, generationsCreated 0, no fpB generation directory, BLOCKED `incomplete-relative-to-selected` naming R2, selection fpA, fpA files byte-identical, exit 2 |
| 3 | run 2 again (same run ID) | calls 0, same outcome |
| 4 | run 3, fpB, X: R1, R2, R3 (permitted) | calls 1, embeddingCalls 3, vectorsWritten 3, generationsCreated 1, SELECTED fpB, exit 0 |
| 5 | query with fpA after step 4 | refused `fingerprint-mismatch`; with fpB: answered |

### Regression (must stay)

Runs A-D on the fixture with the entry point: counts exactly as records 002/051 (A 6/5/1, 0 current,
5 calls; B 5 current, 0 calls; C 1 current, 4 calls; D 4 current, 1 call, 1 rejected, exit 2), and
state files byte-identical to `runs/abcd-pb5/state-after-run-*.sha256.txt`, event logs excluded.
`GenerationCompletenessSpec`, `Pb3CommitSelectCrashSpec`, `CarriedIdentitySpec`,
`Pb5CarriedIdentitySpec` (incl. PB1 controls) and `SemanticContextV1(Golden)Spec` pass unchanged.
Expected changes to existing tests, to be listed by their owners with reasons: the pinned F2 test
(`ReviewRepairsSpec`), the pinned F3 test, and `RetryBoundsSpec` "a permanent failure has exactly
1 attempt" (2 units, every call permanent: now 3 calls, 4 texts, 2 attempts each).

## 5. Gates

Focused: `storage/test`; `rag/testOnly scholarchain.adversarial.embedding.*`; `rag/test`. Then Runs
A-D replay, then one full `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`, then P8-CR9.

## 6. Owner decisions expected at acceptance

1. Whether PB2 should allow a partial commit (serve valid units while one is failed) instead of
   blocking the index.
2. Whether a permanently failed text should be quarantined across runs (today one attempt per new
   run ID).
3. Whether PB1 should also refresh metadata of chunks carried into a switch.
4. The real-adapter form of PB1, which conflicts with Phase 7 P8-12/D-3 "vectors are never
   overwritten" (record 004).
