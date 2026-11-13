# Record 787: entity-resolution-engineer 5A-ER-EVAL-R8B (order 783): COMPLETE

Stored by the orchestrator. The report is condensed here; the cumulative r8 diff of `modules/entity-resolution` is `787-er-r8-evaluator-cumulative.diff`. Synthetic inputs only, no label read, nothing committed.

## Consult verdicts (`docs/agents.md`: the ER consult comes before code-reviewer)

- **Part 1: `MatchScoringVariants.scala` (`4724848d…`) and its spec. ACCEPT.**
  - `tier3Under` keeps the MS §5.1 table order, and a disabled guard drops both its clause and its row.
  - The (i), (ii) and (iii) supporting-group readings are right.
  - Tiers 1 and 2, W and the thresholds come from the frozen functions unchanged, so "every ablation changes the guard only" holds.
  - `Frozen` equals the label.
  - INFO notes:
    - C1-1: admission checks 1 and 2 are not repeated; the catalog check closes the gap in practice.
    - C1-2: two small copies of frozen private logic are pinned by tests.
    - C1-3: `supportingGroupMin` is not validated; this is harmless offline.
    - C1-4: the path is reported PROBABILISTIC for routed pairs.
- **Part 2: `MatchDecisionV3.scala` (`fd76a831…`) and its spec. ACCEPT, under both D1 and D2.**
  - The record has 25 members in order. The md2 ID is unchanged, and `decidedAt` enters no ID or digest.
  - The format refusals hold, the v2 reader is untouched, and the dual reader never invents `decidedAt`.
  - INFO notes:
    - C2-1: the file's header comment cites the D1 hash.
    - C2-2: the mixed-run refusals belong to adoption.
    - C2-3: two `DecidedAt` error messages echo the declared time, which is not a label or an identifier.
    - C2-4: building the codec before acceptance is covered by record 768 item 3.

## DRAFT spec D2

`modules/entity-resolution/policy/match-decision-v3-decided-at.md` is now `8f32c6f8a440eedc7b49ee6a72993519d69d2664953e12a436e5c146a82931ae`. The change is editorial: P4-1 adds O-4 to §8, and P4-2 corrects two cross-references to §6 item 5. No semantics changed. The orchestrator re-pins the consult to D2.

## Part B: the EV §6 ablations, wired

- **New file:** `Ablation.scala` (`807bdec6…`). Every outcome comes from `MatchScoringVariants.evaluateUnderVariant` on the recorded features; nothing is reimplemented. Band pairs are UNRESOLVED.
- **Self-check.** Before any label is read, Frozen must reproduce each decision's rule, W and outcome. If it fails, the kind's grid, sweep and ablation are reported "not computed" and the headline stands (EV §6 read literally).
- **Report.** The POST-HOC heading is kept, with per-set and per-kind ablation tables and the JSON members `ablation` and `ablationStatement`.
- **Label-free.** `Ablation.decisionsOnly` reports outcome-change counts per ablation, with no ID.
- **Synthetic fixtures** now carry complete `candidate-features-v1` lists that the core scorer reproduces.
- **Synthetic change counts**, in the order all off, single-group, side-conflict, same-work, (i), (ii), (iii):
  - WORK: 1, 1, 0, 0, 0, 0, 2;
  - MENTION: 1, 0, 0, 1, 0, 0, 0.

## Review 780 P1-1 and P1-3

- **P1-1.** In evaluate mode, `heldOutResultFreezeSha256` null together with a freeze that pins the EV §1.1 b2 or 4e sets now refuses at E2 with the new code `HELD_OUT_RESULT_ALREADY_PUBLISHED`, before any return file is opened. So r8 can never print HELD-OUT for these 200 pairs.
- **P1-3.** The scaladoc names are fixed.

## Gates

| Check | Result |
|---|---|
| `entityResolution/scalafmtCheckAll` | passed |
| `entityResolution/test` | **160 passed**, 0 failed (145 − 1 removed + 16 in `Order783Spec`, `e0a5701a…`) |
| `entityResolution/assembly` | jar **`ad3881392e3fe920adbce6883d367c09c93a03f95b46872dc3ab9428a7576b13`** |

**Orchestrator checks:**
- The frozen jar copy re-hashes to `72ed5638…`.
- The freeze, the accepted EV and MS, and the tracked `modules/core` are unchanged (`git diff --quiet`).

## Owner assumptions for the human

- The per-kind degradation is all-or-nothing.
- The marker stays `er-evaluation-tool-r8`. Record 775's r8 jar was never frozen or used.
