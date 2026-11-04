# Phase 4D: dispositions and handoff (orchestrator)

**Status.**
- **No human acceptance of 4D exists.** Nothing is staged, committed or pushed.
- Scope: J03 ExactIdentifierIndex and J04 ExactIdentifierJoin over the accepted DBLP and OpenAlex outputs, with the C5 contracts.
- **This does not complete J03 or J04 against the full assignment:**
  - there is no arXiv or S2 data or namespace;
  - step 2 is still partly open, because only OpenAlex is normalized.
- **Phase 4 is not complete.** G1 and G2 remain open. D1 and D4 remain unresolved, and neither blocks this slice.
- Not implemented: additional J02 sources, J05, J06, J09 and Phase 5.

**Base.** `main` at `848122c`. Order: `00`.

## 1. What changed: 56 paths

The paths are listed in `raw-4d-delta-paths.txt`, with hashes in `raw-4d-delta.sha256`. All 56 equal the final snapshot.

| Owner | Paths |
|---|---|
| domain-engineer (`modules/core`, 20) | New: `ExactIdentifiers.scala`; 6 specs, including `ExactIdentifierKeySpec` (K1); 7 synthetic goldens and an ID-vector file; `tools/gen_exact_identifier_goldens.py`. Additive only: `Ids.scala` (+30), `StableIds.scala` (+110), `domain/README.md` (+33) |
| test-engineer (`tests/contracts`, 3) | New: `ExactIdentifierContractSpec.scala`, `exact-identifier-vectors.independent.json`, `tools/gen_exact_identifier_vectors.py` |
| hadoop-engineer (`modules/hadoop`, 22) | New main files (6): `IdentifierCounters`, `IdentifierObservations`, `IdentifierJobs`, `IdentifierRejectRecord`, `IdentifierPublication`, `IdentifierPipeline`. New test files: 14. `PublicationGate.scala` +311/−1, where the −1 is the `open()` guard line (behaviour-preserving, D1). `JOBS.md` +188/−0, a J03/J04 section |
| test-engineer (`tests/adversarial/hadoop`, 11) | New: 8 specs and support files, `tools/expected_identifier_demo.py`, `expected/identifier-demo.expected.json`. `HadoopTestWiringSpec.scala`: list entries only |

**Byte-identical by P1:**
- `DomainContracts`, `SourceAssertionContracts`, every pre-existing schema, codec and golden, and `PublicApiContractSpec`;
- `PipelineDriver`, `SourcePipeline`, `SourcePublication`, `SourceNormalizeJob`, `DblpJobs` and `JobSupport`;
- `RejectRecord`, `SourceRejectRecord`, `LocalPipelineRunner` and `LocalSourceRunner`;
- every build file.

No dependency and no configuration key was added.

## 2. How the requirements map to the delivered records

| Requirement | Delivered |
|---|---|
| Step 3, "normalize DOI, arXiv, ORCID, OpenAlex, S2 … identifiers" | `exact-identifier-observation-v1`. It indexes doi, openalex-work (WORK), and orcid, openalex-author (MENTION). Origins are J02 assertions, and DBLP work-v1 `sourceUrls[j]` and `authors[i].sourceAuthorIds[k]`. Only normalized values qualify, and keys are fixed points (K1). **arXiv and S2: no source, so a gap** |
| "keyed indexes" | J03 `observations`, keyed by (namespace, normalizedValue) |
| "exact matches" | **Identifier-agreement groups**: `exact-identifier-group-v1`, with 2 or more distinct subjects, never identity or a match |
| "exact conflicts", duplicate and conflict counters | `exact-identifier-conflict-v1` with three **PROPOSED** kinds, plus DUPLICATE and CONFLICT |
| Bounded grouping, skew | Oversize means `memberCount > memberLimit` (`maxGroupObservations`). Memory is bounded, with a streamed digest and a pointer to the complete members. No pairs: `EMITTED_PAIR = 0` |

## 3. Results

All gates use the Java 17 offline wrapper, are hash-bracketed, and each has its own directory (`gates/<gate>/`).

| Gate or run | Result |
|---|---|
| `c1` (domain-engineer) | exit 0. core 1287, core212 1287 |
| `t1` (test-engineer) | **exit 1, exposing**: 641 of 642. Group and conflict keys were not normalized, which led to ruling K1 (`16`) |
| `c1-2` (K1 repair) | exit 0. core 1295, core212 1295; contractTests 642 of 642 |
| `t1-2` | exit 0. 646 of 646 |
| `j1-focused`, `j1-check` (hadoop-engineer) | exit 0. 142 of 142; hadoop 894 |
| `a1` (test-engineer) | **exit 1, exposing**: 90 of 91. An observation-ID collision was not caught in J03 |
| `j2-focused` (collision repair) | exit 0. 130 of 130 |
| **`j2-check`, the final integrated check** | **exit 0. contractTests 646, core 1295, core212 1295, hadoop 979, sparkAnalytics 5, all passed.** `checkScalaBoundary` clean. Snapshot `b0ea0387b5a6f5451f18c3519d156ecc79e4d7a54e07f679a2209d12a8cc34c7`, 294 paths. P1 shows exactly the 6 permitted files |
| Real-sample demonstration (`tools/identifier-demo.sh`; `raw/demo/`) | A fresh DBLP run, J02 run and identifier run: all SUCCEEDED and COMMITTED, evidence class `REAL_SAMPLE_DERIVED`. **0 problems** against expectations recomputed by test-engineer's retained script for the real labels (`tools/compare-identifier-demo.py`): 52 counters, 6 line counts, 74 observations, **6 groups (5 cross-source DOI and 1 ORCID), 4 `MULTIPLE_VALUES_ON_SUBJECT` conflicts** |
| P3, DBLP and J02 preservation (`tools/regression-runs.sh`, baseline taken before any edit; `tools/compare-regression-runs.py`, derived from 4C v3) | 4 DBLP runs and 2 J02 runs. **0 problems over 214 files.** The key diff shows only environment fields |
| Replay from the retained copies (L1; `raw/replay/`) | P3, 123 files (no `.crc`): 0 problems. Demonstration (`compare-identifier-demo-v2.py`): 0 problems. The commands are in `raw/replay/commands.txt` |

**Notes on the results:**
- **No `a1-adversarial-2` was run (L2).** All 8 adversarial suites, including the formerly exposing test, ran and passed inside `j2-check`. That gate replaces the separate rerun that reports `22` and `24` mention.
- The demonstration and P3 used the `j2-check` snapshot, so no source changed after the final check.
- **The demonstration is not linkage yield.** The OpenAlex DOIs were allowlisted from these DBLP records, so the agreements hold by construction.
- **`/tmp/hadoop` was never recreated.**

## 4. Reviews and dispositions

| Review | Verdict | Disposition |
|---|---|---|
| `07` (design 01) | REQUEST_CHANGES: H1–H3, M1–M6, L1–L9 | Resolved in `08` |
| `09` (design 02) | REQUEST_CHANGES: N1–N8 | Resolved in `10` |
| `11` (design 03) | APPROVE, with C1–C3 and H1 carried into the work orders | Implemented |
| `26` (final 01) | **APPROVE**, with L1–L4 | L1 and L2 resolved here. L3 and L4 carried |

Agent verdicts are not human acceptance.

**Rulings by the orchestrator, inside order `00`:** R1–R6 (`05`), the frozen design (`08`, `10`), K1 (`16`), and acceptance of deviation D1, the guard line, which preserves behaviour.

## 5. Decisions for the human

1. **Confirm or reject the three PROPOSED conflict kinds:**
   - `MULTIPLE_VALUES_ON_SUBJECT`;
   - `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT`;
   - `KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD`.

   JOBS.md says an entity-resolution-engineer consult is needed before any Phase 5 use.
2. **Files written outside the repository** (L4), all disclosed, none containing secrets. Each was left in place, because the orders said to delete nothing. All are in the session scratchpad `/tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/`:
   - `s6.scala`, by test-engineer;
   - `gate-add.scala` and `status-before-fmt.txt`, by hadoop-engineer.
3. Review, then decide on staging and commit, as order `00` requires.

## 6. Limitations carried

- **L3 (LOW, owner hadoop-engineer):** the public `openIdentifier` does not re-derive the outcome's evidence class from the upstream evidence classes. A hand-edited outcome could mislabel a run whose upstream is SYNTHETIC. The files are not authenticated (RR12).
- **Residual risks RR10–RR18 (JOBS.md):**
  - the J01 `open()` exposure, under its review rule;
  - pair files not re-verified;
  - the rename race;
  - no re-hashing at task level;
  - hot keys taking linear time;
  - binding only at rest;
  - unreserved prefixes;
  - permanent refusal after an upstream is deleted;
  - `MAX_GROUP_VALUES` reachable only defensively.
- **Not measured:** memory under skew. It rests on code structure plus an oversize test of 12 observations at a limit of 4.
- **Double map output:** the collision family doubles J03's map output.
- **Bounds:** `maxWorkDirBytes` and the deadline are tested only one past their limit.
- **No DBLP REVOCATION_FAILED upstream could be built:** DBLP has no `afterCommit` seam.
- **Carried from 4C:** RR1–RR9, F7, F8, G11, and the 4C LOWs (L1 and L3).
- **Real-data evidence** is the 10-record DBLP sample and 5 OpenAlex API records only.

## 7. Archive

The receipt is `28-archive-receipt.md`. It is written after the archive, so the archive does not contain it.
