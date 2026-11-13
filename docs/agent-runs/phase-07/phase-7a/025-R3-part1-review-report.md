# Record 025: R3 part 1 code-reviewer report (T2 delta and record 022 accuracy)

Reviewer: code-reviewer (same instance as R1/R2; read-only). Received 2026-11-13.

**VERDICT (part 1): APPROVE** for local Phase 7A acceptance. T2 delta sound. Record 022 has factual
inaccuracies and one design flaw in a proposal; none blocks local acceptance; none is a storage defect.

## Delta 1: T2 (test-engineer)

- `ContentOracleAdversarialSpec` oracles are independent: expected values come from hand strings, core
  functions (`IdHash`, `StableIds.*`, `PairOrder.canonicalizeIds`, `EvidenceBundle.write`) or fake read-back,
  decoded with core `WireJson` (`:41`) or a hand CSV split (`:714-726`), never a storage decoder. Storage
  code builds inputs only (`RunPlan.evidenceRefTo`, `ContentHash.ofText` for input `planHash`); `MetaValue.num`
  (`:434-435`) and `AttrValue.n` (`:373-374`) are value wrappers, not serializers. Schema literals and
  property names come from reviewed goldens (header `:22-24`).
- Non-vacuous and correct: S3 keys and bytes (`:89-101`); manifest and pointer fields (`:103-154`); PK/SK
  of all five tables (`:209-288`); pinned attributes incl. EvidenceBundle `contentHash` (`:290-377`); vector
  metadata, float32 data, text key (`:381-446`); every Neptune CSV row (`:745-762`), with `producerRunId`
  presence matching `LoadFiles.scala:617-631, 521-531`; manifest counts and per-file checks (`:764-788`).
- Part C changed no assertion (`NeptuneAdversarialSpec.scala:329-344`; `VectorStoreAdversarialSpec.scala:371-403`);
  the comment's `S3RunReaderSpec` coverage claim is true (`:143-161`). Only the edited regions were read;
  whole-file identity rests on the orchestrator's hash comparison.
- Record 024 Part B classification substantially accurate (one harmless inconsistency on EvidenceBundle).

## Delta 2: record 022 factual accuracy

Part 1 reflects R2 faithfully; `build.sbt:250` correct; N3 proposal feasible (`ListLoaderJobs` in record 003).

## Findings

| # | Severity | Location | Owner | Blocks local 7A |
|---|---|---|---|---|
| R3-1 | Low | 022 D-2 "Current": DynamoDB `runId` is the storage run only in RunLedger (`RunLedger.scala:173,198`) and ArtifactRegistry (`RuntimeTables.scala:483`); EntityLinkCache stores the authorship's producing run (`RuntimeTables.scala:81,116`), EvidenceBundle the bundle's provenance run (`:356`) | orchestrator | No |
| R3-2 | Low | 022 D-1 "Current": "the cross-store S3 stage publishes under the load run" is a harness convention (`StageHarness`); `CrossStorePublisher` does not compare a stage's plan run with the ledger run | orchestrator | No |
| R3-3 | Low | 022 D-1 "Edits/tests" omits that the interim fail-closed rule would break `ContentOracleAdversarialSpec.scala:451-452, 572, 733` (load ≠ producer, expected success; documented N1 behavior, STORAGE.md:865-870) | orchestrator; test-engineer if adopted | No |
| R3-4 | Low | 022 D-6 "114 independent tests": vector adapter coverage is `VectorStoreAdversarialSpec` (23) + CO:381 (1); adversarial total is now 122 | orchestrator | No |
| R3-5 | Medium (proposal design) | 022 D-3/D-4: gating on immutable `firstLoadRunId` hides content legitimately in a later published run (R1 loads X and is abandoned; R2 identical X → Unchanged, published; X keeps R1, hidden forever); D-4's `$in` on it inherits this; D-3 relies on the identical-row no-op, a fake ASSUMPTION (STORAGE.md), not record-003 fact. D-4: how many constraints one `$in` counts as, and its array length limit, are not in record 003 | orchestrator, before human review | No |
| R3-6 | Low | `ContentOracleAdversarialSpec.scala:720`: CSV oracle drops header `:Type`, so property types are not independently checked | test-engineer | No |

Reviewer contract: COMMANDS RUN none; did not recompute hashes. NEXT GATE: R3 part 2 (B2 `build.sbt`, F9).
