# Record 832: domain-engineer 5A-DOM-CF3 (order 826): COMPLETE. CF3 D2 as additive, unwired core code (both build variants)

Stored by the orchestrator. The report is condensed here. Nothing was committed.

The orchestrator checked three things itself:

- `git diff --quiet -- modules/core` succeeds, and the only changes are four untracked files.
- All 18 of 18 freeze-pinned files equal the `code.scorerSources` values in `er-evaluation-freeze-v1.json`.
- The four file hashes below.

## Files (new only)

| File | SHA-256 |
|---|---|
| `modules/core/src/main/scala/scholarchain/blocking/CandidateFeaturesV3Draft.scala` (864 lines) | `10c3778489bc6d5e8d492864c027e10f3f9775a0e926d43f3668470a38778f05` |
| `modules/core/src/test/scala/scholarchain/blocking/SideBuildersV3.scala` | `61875c5a399251235472fa251573a4e1508d590b51515847c7a7f051e56f3d86` |
| `modules/core/src/test/scala/scholarchain/blocking/CandidateFeaturesV3DraftCatalogSpec.scala` (22 tests) | `3266eeffa75716ccce96b3b0bc3afebcae5af4b73510d305246cf01b409e1e0f` |
| `modules/core/src/test/scala/scholarchain/blocking/CandidateFeaturesV3DraftVectorsSpec.scala` (21 tests) | `e3d39ebd136936b76dba86bcff8789f3ac5a8d47f3a2a4ffb66e69028efff614` |

## Content

The new code adds:

- the CODE kind and its closed-table validation;
- the reference namespaces;
- the source class (SC, codes 1–3);
- the completeness checklist K (0–6), where "has a family" follows `BlockingText.name` (blocking-key-v1 §3);
- `SideExtrasV3`, which is in memory only and has no codec;
- RF, OWN and CB, with self-citation removed;
- the 7 MENTION and 11 WORK entries, with the 29- and 32-entry catalogs;
- `featureProblems`;
- `compute`, which reuses the existing `CandidateFeatures.compute` for the 21 or 22 unchanged entries.

**It is unwired.** None of these is touched or called with a v3 label: `BlockingPolicy.supported`/`bindingFor`, `CandidateFeatures.supported`/`labelPairs`/`bindingFor`, `codecFor`, `CandidateSide.schemaVersion`, `isV1Pair`/`isV2Pair`/`onlyPair`. There is no candidate-side-v3 codec, no new candidate ID and no blocking-key-v3. A test asserts all of this, and also asserts that `CandidateSide.create` refuses the v3 label.

**Tests cover:**

- the vectors: §9.1 and §9.1a, T1–T14, M1–M6, Q1–Q6, and C1–C7 except C5;
- C4 and C5 as refusals;
- the §4.1 invariants over 23, 36 and 45 pairs;
- PC-39;
- the exact name lists and name order;
- the §13 vocabulary ban, over 74 strings;
- the §7 refusals;
- a check that the v2 subset of `compute` is byte-equal to `CandidateFeatures.compute`.

## Gate (owner's report)

The owner ran `SBT_TIMEOUT=3600 sh docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh -batch "core/test" "core212/test" "core/scalafmtCheckAll"`, and it exited 0:

| Command | Result |
|---|---|
| `core/test` | 2724 of 2724 passed, 64 suites |
| `core212/test` | 2724 of 2724 passed, 64 suites |
| `core/scalafmtCheckAll` | success |

The owner checked that no other sbt process had this checkout as its working directory before each run. The orchestrator re-runs everything in the final full `sbt check`.

## Open semantic choices (for entity-resolution-engineer; not settled by the implementer)

1. **The DBLP `dblp-key` reference rule.** No slice that reads `<cite>` exists yet. The code copies today's DBLP key acceptance and drops `...`.
2. **Co-citation across snapshots.** It is undefined whether `coCitedBy*` (and `refInter`) apply when the two sides come from different snapshots. The code checks no snapshot.
3. **Crossref `reference` entries with no DOI** are dropped as non-normalizing. The spec does not say so.
4. **"Slice reads references"** is a caller boolean.
5. **K6 and MENTION K5** are caller inputs, checked for consistency against the v2 side.
6. **`compute` reuses the v2 path** through v2-labelled sides.

**Spec version.** The code implements D2. D3 (`0fd47ff5…`) changed no §9 vector or definition: the orchestrator verified this by reversing D3 to the exact D2 hash (record 830). D4 (order 831) is in progress.

**Next gate:** an entity-resolution-engineer consult review covering assumptions 1–6 and the D2→D4 delta, then code-reviewer.
