# Record 027: R4 code-reviewer verdict (record 023; S5) — read-only

Reviewer: code-reviewer (same instance as R2, R3). Work order: record 026. Received 2026-11-13.
**A verdict on proposal text is not human approval, adoption, or authorization.**

## 1. Reviewer report (verbatim)

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: R4, Phase 7B (record 026). Read-only review of two things:
- phase-7b record 023, decision proposals revision 5, which replaces records 007 and 019;
- S5 (record 025), the edit to UPSTREAM-VALIDATION.md.
I authored none of the reviewed work. Build variant: no Scala source changed; S5 is documentation only.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none
TEST RESULTS: none run. No test reads UPSTREAM-VALIDATION.md (`StorageDocGoldenSpec.scala:22` reads only STORAGE.md), so record 015's `check` still covers every tested file.
VALIDATION RESULTS:
- I checked every file:line in record 023 against the working tree. All are accurate:
  - `RunManifest.scala:9`; `RunPublication.scala:33-35`, `:180-192`, `resolveSupportingWorks` at `:351-360`
  - `LogicalNames.scala:6-13`; `ConfigModel.scala:36-42`
  - `CrossStore.scala:16-19`, `74-87`, `108-277`
  - `StableIds.scala:222-231`; `LoadFiles.scala:521-531`; `ObjectStore.scala:34-41`
  - `VectorLoader.scala:135-161, 201-225, 234-244, 340-359`; `VectorIndex.scala:50-56`
  - `ContentOracleAdversarialSpec.scala:451-452, 572, 733`
- "Phase 7A record 003" correctly names the AWS reference, `phase-7a/003-aws-documentation-reference.md`. Record 007 had only "record 003", which was ambiguous.
- For UPSTREAM-VALIDATION.md, I re-read lines 1-20 and the S4-repaired lines (41, 59, 82, 115, 127, 128). They are unchanged.

VERDICT (delta, now including S5): APPROVE
- R6-1 is fixed. UPSTREAM-VALIDATION.md:10-12 now names record 023 as the current proposal text, marked unreviewed, and lists 007 and 019 as history.
- I found no evidence that S5 changed anything else, but I could not recompute hashes myself. What I could check:
  - Record 025's before-hash `a0d5f1ea…` equals S4's after-hash (`gates/S4/s4-files.sha256`).
  - The line count stays at 191.
  - The repaired lines from S4 are unchanged.
  - The orchestrator's `diff` against the S4 before-copy shows exactly one new hunk, lines 10-12 (record 025 §2). I rely on that observation.
- Note: the word "unreviewed" for record 023 becomes stale once this review is stored. That is not a finding.

VERDICT (record 023): REQUEST_CHANGES
- Reason: R7-1 (Medium), plus four Low findings.
- This verdict judges the proposal text only. It is not human approval, adoption or authorization to implement.

=== Earlier findings carried by record 023 ===
- R6-2 is fixed:
  - The record is self-contained, with no patch instructions.
  - Resume-never-replace is restored (`:130-131`).
  - Vectors are named as run-owned again (`:126-127`).
  - There is one guard, not two.
- R6-3 is fixed. D-1 item 2 (`:40-41`) restores resolution through the lineage entry with a SHA-256 check.
- R6-4 is fixed:
  - The graph lookup is authoritative and bounded by the plan (`:133-138`).
  - Manifests are diagnostics only.
  - The 1,000-key cap with no continuation is cited correctly.
- R6-5 is fixed. Option (i) now includes the bucket mapping and the prefix values (`:45-54`).
- R5-3 is fixed. DatasetSnapshot is classified as a run-less node, and the row-as-function-of-ID claim is verified against `StableIds.scala:229`.
- R5-4 is fixed (`:42-44`).
- R4-1 to R4-13 are carried correctly. I checked Option B (i) to (iv), the vector gaps, D-4, D-5 and D-6 against record 006.
- Implementability of the Option A guard with existing ports:
  - Neptune: yes. `GraphReadPort.node` and `relationship` return the stored properties, including `runId` (`BulkLoad.scala:73-76`).
  - Vectors: no guard exists (R7-1).
- No statement treats unverified AWS behavior as known. The identical-row no-op, RESUME on partly loaded files, ENHANCED pre-filtering and engine parameter support are all marked unverified.
- Templates: no template traverses DatasetSnapshot or DERIVED_FROM (`QueryTemplates.scala:63, 84, 101, 121-122, 135`), so sharing that node does not reopen R4-2 or R4-3.

FINDINGS

R7-1 | Medium | /home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7b/023-decision-proposals-revision-5.md:126-140
- Defect: Option A makes every vector run-owned (`:126-127`) and forbids replacing a run (`:130-131`), but the pre-staging guard (`:132-140`) checks only Neptune IDs through `GraphReadPort`.
  - Vector keys are `documentType|subjects|window|ordinal` (`VectorLoader.scala:41-54`).
  - The subjects of three indexes are not Neptune nodes: `communityId`, `topicId` and `institutionId` (`:63-69`).
  - So two runs that are disjoint in Neptune can still share vector keys.
  - Today a later run's overlapping key is Rejected per document, while that run's other documents still land (`VectorLoader.scala:234-244`; `VectorLoaderSpec:91`, `:180`).
- Failure input:
  1. Run R1 (published) and run R2 cover disjoint researchers, but both emit `topic-institution-summary|T1|2020-2022|0`.
  2. R2 passes the Neptune guard, loads its graph, then loads its vectors partly; T1 is Rejected.
  3. R2 cannot reach VERIFIED, and under "resume, never replace" it can never be completed or replaced without destructive cleanup.
- Impact: the recommended option's guarantee of refusal before any data is written does not hold for vectors, and a run can be left permanently stuck.
- Fix, with an existing port:
  - Add a vector pre-check before staging: `VectorStorePort.getVectors` reads stored records by key, up to 100 per call (`VectorStore.scala:47-52`).
  - Refuse when a key exists with another run's `runId` in its metadata (`VectorLoader.scala:177`).
  - Or state plainly that vector overlap is caught only at load time, and what then happens to the run.
- Owner: orchestrator (proposal text). If adopted: storage-engineer.

R7-2 | Low | /home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7b/023-decision-proposals-revision-5.md:132-140, :148-149
- Defect: the guard is check-then-act, and nothing in the proposals or STORAGE.md says that only one load at a time may run against a graph. I searched STORAGE.md for concurrency and locking and found no such rule.
- Failure input:
  1. Overlapping runs R1 and R2 both pass the guard before either stages.
  2. R2's job fails at its first conflicting node row.
  3. Rows loaded before the error stay (`failOnError`; STORAGE.md recovery table).
  4. R2 now holds partial data that cannot be replaced (`:130-131`).
- Also: "cannot arise" (`:148-149`) then rests on file order within a job, which is an unverified fake assumption (`BulkLoad.scala:87-91`).
- Fix: state the serialization assumption (one Neptune load per graph at a time) and how it is enforced, or call the guard advisory under concurrent loads.
- Owner: orchestrator (proposal text).

R7-3 | Low | /home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7b/023-decision-proposals-revision-5.md:18-22, :72-73
- Defect: D-1 lists only the three ContentOracle cases as loading with producer run ≠ load run and expecting success. The module test `LoadProvenanceSpec.scala:190-217` (owner storage-engineer) does the same:
  - it loads `G.neptuneInput(run2)`, so the COAUTHORED_WITH producer run is `F.runId` and the load run is `run2` (`:191`, `:214-215`);
  - it asserts `r.loaded` (`:194`).
- "The fixture has P == R" is true only of the default input.
- Failure input: the human adopts interim item 7. That test then fails, and storage-engineer is not named in the impact.
- Fix: add `LoadProvenanceSpec:190-217` and storage-engineer to item 7's impact.
- Owner: orchestrator (proposal text).

R7-4 | Low | /home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7b/023-decision-proposals-revision-5.md:83, :97
- Defect: the D-2 heading says "unchanged from Phase 7A record 026 D-2", but the text adds a new rule: "Run-less identity nodes (D-3) carry neither field". It also drops 026 D-2's timing note, "Local acceptance: not required; cheapest before real data or an index exists" (`phase-7a/026-decision-proposals-revision-2.md:52`). That note matters, because D-4 needs `loadRunId` before any index exists.
- Failure input: a reader trusts "unchanged" and misses both the new rule and the lost timing constraint.
- Fix: label the heading "amended" and restore the timing note.
- Owner: orchestrator (proposal text).

R7-5 | Low | /home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7b/023-decision-proposals-revision-5.md:45-54
- Defect: option (i) maps four zones to core buckets, but a lineage entry's `zone` can be any `LogicalZone`, including `reports` and `logs`. Those two have no core bucket; their locations are supplied directly by the caller (`LogicalNames.scala:118-120, 143-144`).
- Failure input: a lineage entry with zone `reports` has no location defined by the shared contract.
- Fix: limit lineage zones to raw, curated, graph and semantic-context, or extend the contract to cover reports and logs.
- Owner: orchestrator (proposal text). If adopted: domain-engineer.

ASSUMPTIONS:
- The orchestrator's diff and sha256 observations in record 025 §2 are accurate. I could not re-run them.
- Record 022 (my R3 report) holds the R6 findings as I delivered them. I did not re-read it.
RISKS:
- The "unreviewed" wording in UPSTREAM-VALIDATION.md:11 goes stale after this review.
- If record 023 is revised again, the pointer will need another one-line update.
MANUAL ACTION REQUIRED:
- Orchestrator: revise record 023 for R7-1 to R7-5, as a successor record or self-contained revision 6.
- Delta: no action needed.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE:
- Delta: the human acceptance gate.
- Proposal set: revised text, then a code-reviewer check, then human review. No implementation is authorized.
```

## 2. Orchestrator check

- R7-1 confirmed:
  - `VectorKeys.key` builds the key from `documentType`, the subject IDs, the window and the ordinal
    (`VectorLoader.scala:41-54`).
  - The subjects include `communityId` and `topicId`/`institutionId` (`:63-69`).
  - `VectorStorePort.getVectors` reads "up to 100 keys" (`VectorStore.scala:47-52`).
- R7-3 confirmed:
  - `LoadProvenanceSpec.scala:190-217` loads `G.neptuneInput(run2)`, asserts `r.loaded`, and asserts
    `producerRunId` equals `F.edge.provenance.runId` while `runId` equals `run2`.
- R7-2, R7-4 and R7-5 confirmed by reading record 023 and the cited lines.
- Response: record 028, self-contained revision 6.
- Separately, the orchestrator observed read-only, from this repository's shared refs (no other checkout
  touched), that branch `phase-08-embedding-local` now has commit
  `33ca7b01736c2ced48a98b265d21efca7d48d4d9` ("feat(embedding): add verified local embedding
  preparation", 2026-11-13 11:56). UPSTREAM-VALIDATION.md §5's "uncommitted" wording for Phase 8 is
  therefore stale. It is routed with the pointer update in S6 (record 029).
