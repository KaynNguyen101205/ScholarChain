# Record 782: domain-engineer 5A-DOM-R8 (order 778): COMPLETE. Both build variants

Stored by the orchestrator. The report is condensed here. There are four new files under `modules/core`, no file was modified, and nothing was committed.

## Files

| File | SHA-256 |
|---|---|
| `src/main/scala/scholarchain/matching/MatchScoringVariants.scala` | `4724848d…73c4` |
| `src/main/scala/scholarchain/domain/MatchDecisionV3.scala` | `fd76a831…457e` |
| `src/test/scala/scholarchain/matching/MatchScoringVariantsSpec.scala` | `a4222b0c…924d` |
| `src/test/scala/scholarchain/domain/MatchDecisionV3Spec.scala` | `9c722ae8…29ec` |

All 18 freeze-pinned scorer sources are unchanged, and each hash equals the freeze manifest's. A new test asserts those pins.

## Part A: `MatchScoringVariants.evaluateUnderVariant(kind, features, GuardVariant)`

- **What is reused.** Tiers 1 and 2, the groups, W and the side conflict come from the frozen `private[matching]` `evaluateWork` and `evaluateMention`, called unchanged.
- **What is new.** Only tier 3 is recomputed, by `tier3Under(variant)`:
  - a disabled guard drops its P-ACCEPT clause and its row;
  - a group supports when `(!namedRowRequired || named) && sum >= supportingGroupMin`.
- **Variant values.** `GuardVariant.Frozen` is the only variant value in main code. The EV §6 values are built in the tests.
- **Admission.** It repeats decide's check 3 with the same codes. The exact-ID flag-pair check is a copy, because `admit` is private. A test pins equal results on 12 cases.
- **Isolation.** Nothing calls the new code. No configuration reads it, and J10 never calls it.
- **Frozen invariant.** Over 17,300 synthetic cases, Frozen reproduces decide's tier, rule, pre-band outcome, path, W and supporting-group count, in both variants. The cases are:
  - 4 fixtures;
  - the E1 to E16 features;
  - 16,200 WORK lattice cells;
  - 1,080 MENTION lattice cells.

  Every tier-1 to tier-3 rule is reached. Also, `tier3Under(Frozen)` equals `tier3` over the whole W, supporting-count and side grid.
- **Each EV §6 variant:**
  - tiers 1 and 2, W and the path stay unchanged;
  - changes happen only in tier 3 at W ≥ T_A;
  - each variant has a synthetic case whose outcome differs from Frozen: all guards off; each guard off alone; (i) named-row off with G_S 10; (ii) named-row off with G_S 1; (iii) named-row on with G_S 15.

## Part B: the `match-decision-v3` codec (DRAFT spec `c9a6bac0…`)

- **`DecidedAt`.** Exactly 20 characters of the fixed shape, an `Instant.parse` round-trip, and at or after the epoch. It never normalizes and never throws.
- **`MatchDecisionV3`.**
  - It wraps a v2 projection plus `decidedAt`, with 25 members, `decidedAt` placed before `provenance`.
  - The encoder and decoder delegate the 24 shared members to v2.
  - It provides `lift` and `toV2`, the v3-only `readLine`, and the `pair` and `derived` producers.
- **`MatchDecisionLine`.** A dual reader that dispatches on `schemaVersion` and never invents `decidedAt`.
- **Unchanged.** `decisionId` is still the md2 formula, and `decidedAt` enters no ID or digest. The codec is in no registry and is not wired into J10, J11 or the evaluator.
- **Tests:**
  - member order;
  - the three v2 goldens converted to v3, byte-equal to the encoder, with SHA-256 computed independently in Python;
  - round-trip, and refusal of non-canonical lines;
  - every rejected format of the spec (§2.3 and §4);
  - ID independence;
  - projection and lift as inverses;
  - the cross-version refusals, and the dual reader.
- **Not implemented:** the mixed-run refusals of spec §3 rule 4. They belong to the run-binding readers at adoption.

## Gates (owner)

- `core/test` 2,681 passed and `core212/test` 2,681 passed, 0 failed.
- `core/scalafmtCheckAll` passed, after formatting only the four new files.

## Next

The entity-resolution-engineer consult review (order 783), then code-reviewer, then the full `sbt check`.
