# Record 790: code-reviewer 5A-REVIEW-768-B3 (order 788): Parts 1, 2 and 3 APPROVE

Stored by the orchestrator. The report is condensed here, with the findings verbatim in substance. The reviewer had no shell, opened no forbidden path, and copied no identifier.

## Part 1: domain-engineer order 778 (record 782), with the ER consult ACCEPT (record 787): APPROVE

- **Files.** Additive only. No file under `modules/core` is modified. The 18 pinned paths are exactly the freeze's `scorerSources`, and a spec asserts each file's pin.
- **Both build variants.** The syntax is valid in Scala 2.12 and Scala 3.
- **Variant semantics.** Tiers 1 and 2, W, the side conflict and the path come from the frozen `evaluateWork` and `evaluateMention`. `tier3Under` keeps the MS §5.1 order, and with Frozen it reduces to `tier3`, which is checked over the whole grid. `supports` equals `GroupResult.supports` under Frozen. The seven EV §6 variants match the policy text, each with a changed case.
- **Frozen invariant.** Decide and Frozen agree over 17,300 cases, and all 20 tier-1 to tier-3 rules are reached.
- **v3 codec against D2.**
  - The member list is v2's with `decidedAt` placed before `provenance`.
  - Every format refusal is tested.
  - The md2 ID is independent of `decidedAt`.
  - Projection and lift are inverses.
  - All three reader rules hold. The mixed-run refusals are left to adoption, as the spec allows.
- **Wiring.** Nothing in hadoop or any registry uses the new code.
- **Findings, all INFO:**
  - F1-1: two comments cite the D1 hash, and one truncated tail is wrong. Re-pin them to D2 when the files are next changed (domain-engineer).
  - F1-2: a core test reads the freeze JSON from the entity-resolution module.
  - F1-3: the frozen scoring vectors are digest inputs, so they serve as admission cases. That is correct.

## Part 2: DRAFT spec D2 (P4-1, P4-2): APPROVE

O-4 has been added, and the cross-references now point to §6 item 5. The change log states the changes are editorial. The member list, format, reader rules and code obligations still match the codec. Limit: there are no D1 bytes to diff against, and the hash was not recomputed by the reviewer.

## Part 3: ER orders 771 Part B and 783 (records 775, 787): APPROVE

1. **Core API only.** Every ablation outcome comes from `evaluateUnderVariant`. No group, weight, W or tier is computed in the evaluator.
2. **EV §6 exactly.** The seven specs are in EV §6 order, the G_S values equal `Sensitivity.GsAblation` and the freeze grid, and the thresholds stay frozen.
3. **POST-HOC heading and the self-check fallback.** The self-check runs before labels are read. If it fails, the kind's grid, sweep and ablation are reported "not computed" and the headline stands. No card number reaches tracked text.
4. **`decisionsOnly`** reads no label and gives counts only. It is a library function.
5. **The P1-1 refusal.** It runs at E2, before any return file is opened. It cannot be bypassed in production: both held-out members are mandatory, and `RealConstants.Fixed` requires the real b2 pin.
6. **Synthetic fixtures.** They match the catalogs. Five cases were recomputed by hand and agree with MS §3.3, §4.3 and §5.1. The change counts agree.
7. **No frozen artifact changed.**
8. **The frozen evaluation** is reproducible only through the C4 worktree and the jar copy, as expected.
9. **Join digest checks.** They run after the members exist, and their messages never echo a value.

**Findings:**
- **F3-1 (LOW).** Nothing checks that a freeze's source lists are complete. A future r8 freeze must pin `Ablation.scala` and core `MatchScoringVariants.scala`, or its ablation tables are not bound to source bytes (EV §8 item 4). This needs either a completeness check or an orchestrator step before any r8 freeze. The current freeze and the published result are unaffected.
- **F3-2 (INFO).** A wrong non-null `heldOutResultFreezeSha256` passes. The banner still says not-held-out but could cite the wrong first freeze. A possible tightening: require the full 2ccedbb5 SHA-256 on b2 or 4e.
- **F3-3 (INFO).** A later sensitivity failure after the pre-check would degrade only its own block. That path is unreachable today.
- **F3-4 (INFO).** The report's Provenance line shows the tool revision twice. Cosmetic.

## Orchestrator observations requested by the reviewer

- **SHA-256 recomputed by the orchestrator:**
  - core new files: `4724848d…`, `fd76a831…`, `a4222b0c…`, `9c722ae8…` (record 782);
  - `Ablation.scala` `807bdec6…`;
  - `Order783Spec.scala` `e0a5701a…`;
  - D2 `8f32c6f8…`;
  - jar `ad388139…`.

  All are in record 787.
- **L2 against the final r8 jar:** 132 tests OK (record 791).
- **The full `sbt check`:** see the final gate record.
- **F3-1** is carried into the return as a precondition for any r8 freeze.
