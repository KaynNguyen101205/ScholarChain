# Record 664: domain-engineer 5A-DE-MATCH: match-scoring-v1 and llm-adjudication-v1 in shared core, under DRAFT (order 620)

Stored by the orchestrator. Build variants: `core` (Scala 3) and `core212` (Scala 2.12) from one shared source; no version-specific root. None of the 7 pinned core files was touched.

## Orchestrator verification (observed)

- **`sbt check`** (`modules/core/target/wo620/check.log`): exit 0, `[success] Total time: 1154 s`, 0 `[error]`, `checkScalaBoundary` clean. markTestRun, all Passed:
  - **core 2,629**, **core212 2,629** (103 new in each);
  - contractTests 2,210, entityResolution 81, hadoop 2,249, sparkAnalytics 181.
  - Marker 2026-11-12T01:33:31Z.
- **Independent vectors:** `python3 -I -B modules/core/tools/gen_match_scoring_vectors.py --check` reports "same".
- **Hashes:** `MatchScoringV1.scala` 300a779c…, `LlmOutputValidator.scala` fd5bb769…; MS unchanged at 2fd7c478…. The full file list with sha256 is in the owner's report.

## Delivered (owner)

- **`MatchScoringV1`:** groups, named rows, G_S = 10, tiers 1–3, guards, outcome, matchPath, rulesFired, the six-part reasonCodes order (`assembleReasonCodes`, isolated and marked with the MS R4 hash; B1 `SIDE_ID_CONFLICT` rule), score/POINTS, and md2 assembly. The Left precedence follows MS §9.
- **Digests and keys:** `inputDigest`, `inputHash`, `cacheKey` (with `promptSha256`), `adjudicationRef` (`adj1:` + 32 hex).
- **Contracts and helpers:**
  - new contracts `llm-adjudication-output-v1`, `llm-adjudication-record-v1` and `pair-review-queue-item-v1` (`prq1`, not reserved);
  - `StrictJson`;
  - `LlmOutputValidator` (checks 1–11);
  - `OfflineStubAdjudicator` with `resolveStubRef`;
  - `PairReviewQueueItem`;
  - `MatchScoringConfig.statedConfigurationProblems`.
- **Tests:**
  - tiers and boundaries; side conflict in every tier; E1–E16;
  - the 2,400-cell WORK lattice (198 accepts) and the 90-cell MENTION lattice (9 accepts), cell by cell;
  - the 181-value score-text table;
  - golden digests from an independent Python generator;
  - every validator code and its precedence;
  - 22 rag examples;
  - frozen golden lines.

## Owner findings for ER (readings chosen, none silent)

1. Both DOI or ORCID flags PRESENT with value 0: followed §7 for `DOI_ABSENT`.
2. `INVALID_FEATURE_LIST` cannot be reached through a `MatchCandidate`, because the codec already rejects the case. J10 should report the decode failure as INTEGRITY.
3. LIVE_MODEL record rules were added: `promptSha256` and `requestTextSha256` required; `rawOutputSha256` required unless TRANSPORT; no stub model label.
4. `resolveStubRef` refuses `STUB_REF_MISMATCH` when the snapshots differ from Dc's.
5. Queue item: the queue RunId must differ from `decisionRunId`; `features` must be in the catalog; `thresholdSetVersion` must be `match-thresholds-v1`.
6. A future live REJECT writes score s(W) ≥ 0.6511 (N12).
7. The output codec is not the validator; raw model bytes must go through `LlmOutputValidator`.

## Orchestrator ruling: `matching.*` configuration (owner BLOCKED-ON)

- **Problem:** adding the five `matching.*` fields to the hadoop component row would break existing J03–J06 configurations and test-engineer's D4 spec; adding a new component breaks `ConfigEnvironmentContractSpec.levelOf`.
- **Ruling:** neither. J10 calls `MatchScoringConfig.statedConfigurationProblems` on the configuration read through the existing entity-resolution component, which already reads every `matching.*` field.
- **Result:** no component-table change, so no other owner's test changes. The stated thresholds are checked, and none is selectable.
- This narrows ruling N2 of record 619 for hadoop's J10 order.

## rag fixture deltas noted by the owner

Already applied by rag in records 632 and 651.

**Next:**
- code-reviewer review of the core implementation (order 666);
- ER consult on findings 1–7 and the reasonCodes assembly (order 667);
- test-engineer independent expected decisions (order 668);
- then hadoop J10.
