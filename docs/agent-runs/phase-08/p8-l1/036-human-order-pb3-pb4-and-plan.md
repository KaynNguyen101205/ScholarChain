# Record 036: human order for PB3/PB4 repairs (verbatim) and orchestrator plan

Received 2026-11-13 in the continuation session. Records 028-035 are preserved unchanged; this and
later records are successors. Record 035 (staging commands) is NOT to be executed.

````text
Continue P8-L1 in ~/ScholarChain-phase08-embedding. Respond entirely in English.

Do not execute record 035. Acceptance and the proposed 258-path commit are pending the following bounded local repairs. Do not stage, commit, push, delete temporary directories or record human approval.

Read records 028 and 031–035, plus the implementation and tests relevant to PB3/PB4. Preserve existing evidence; append successor records.

1. PB3 — crash recovery and stale chunks

Route production repair to storage-engineer and independent regression coverage to test-engineer.

First reproduce the reported failure with a deterministic test:
- Start with a valid selected generation.
- Interrupt processing at the vulnerable boundary between saving a candidate generation and selecting it.
- Restart through persisted state using a fresh process or fresh store/queue instances.
- Exercise the later selection path that could expose stale chunks.
- Assert the exact selected generation and complete served key set, including absence of obsolete chunks.

Define and enforce a generation-completeness invariant. Selection must require a candidate whose persisted contents match its intended manifest, model/configuration fingerprint and expected membership. Recovery must not merge leftover chunks into a generation that can later be selected.

Use the smallest sound repair consistent with the existing design. Preserve the prior valid selection when recovery or validation fails. Keep unrelated indexes unchanged. Do not implement cloud operations.

Add coverage for both interrupted rebuild recovery and a successful subsequent rebuild. Obtain independent verification of the original failure and repaired behavior.

2. PB4 — semantic-context v1 bytes

Route format behavior to rag-engineer and independent validation to test-engineer.

Add a hand-reviewed golden fixture pinning the exact UTF-8 output bytes of semantic-context v1. Do not compute the expected value through the serializer under test.

Cover representative ordering and escaping, optional/empty fields, Unicode and the documented size boundary as appropriate to the actual format contract. Preserve existing overflow-rejection coverage.

Confirm the format document and implementation agree. Keep v1 if no previously accepted v1 exists, but report its final hashes only after validation.

3. Validation and review

Run focused storage/rag and independent tests, then replay Runs A–D against clean local fixture state. Preserve previous run evidence separately.

Because implementation changes invalidate the earlier full-check snapshot, run sbt check once after focused checks pass. Avoid competing local sbt runs where practical. Report failures honestly; do not change Hadoop deadlines merely to accommodate machine load.

Request read-only code-reviewer review of the repairs and final acceptance scope. Route findings through the appropriate owner.

Keep PB1/PB2 and all external integration dependencies explicit. Do not expand this repair into real integration work.

4. Successor acceptance package

After checks and review pass:
- Produce a revised acceptance proposal.
- Regenerate the exact path inventory, full content hashes and literal staging commands.
- Mark the old inventory/staging package as superseded without rewriting its historical evidence.
- Retain the existing large logs uncompressed.
- Explain which evidence covers the final bytes.
- Report any remaining technical acceptance blocker.

Do not claim human acceptance or full Phase 8 completion. No AWS execution, provider calls, new acquisition or spending is authorized.
````

## Orchestrator analysis of PB3 (from the code, before any change)

- Vulnerable boundary: `EmbeddingIngestion.scala` commits the target (`store.commit`, which writes
  `live.json` then `generation.json`, `LocalGenerationStore.scala:277-311`), appends a
  `generation-validated` event (which calls the injected `EventClock`), and only then calls
  `store.select` (`EmbeddingIngestion.scala:878-907`).
- Merge defect: for a target that is not selected, the candidate is
  `prevByChunk ++ expected`, where `prevByChunk` is the target's own persisted `live.json`
  (`:843-858`). `coverageProblems` (`:1034-1058`) only requires selected ⊆ candidate. A chunk left
  in the target by a crashed commit, absent from both the selected generation and the current
  input, is merged and later served.
- Expected reproduction: A selected {R1,R2}; a fp-B run with input {R1,R2,R3} is interrupted after
  B's commit and before selection; a later fp-B run with input {R1,R2} selects B serving R3.

## Plan (sequenced: one sbt process at a time)

| Step | Owner | Record |
|---|---|---|
| T3: independent PB3 reproduction (expected to FAIL on current code) and independent PB4 golden test | test-engineer | 037 |
| S5: PB3 repair, generation-completeness invariant, module tests, docs | storage-engineer | 038 |
| R4: PB4 golden fixture, document/implementation agreement | rag-engineer | 039 |
| Focused checks, Runs A-D replay (`runs/abcd-pb3pb4/`), one `sbt check` | orchestrator | 040 |
| Read-only review of repairs and acceptance scope | code-reviewer | 041 |
| Successor acceptance package (records 032/034/035 marked superseded) | orchestrator | 042+ |
