# Record 627: code-reviewer 5A-CR-SCORE-4: REQUEST_CHANGES on MS only (order 625)

Stored by the orchestrator. Read-only review.

**LA (8cb4affa…), EV (5b599216…) and DS (7098422c…) need no further change.**

## Closed

- **618 F1–F5: all CLOSED.**
  - LA has the backslash-u escape text at lines 60, 110 and 232, and there is no raw U+FEFF anywhere in the policy directory.
  - The self-statements hold in both the DRAFT and the accepted bytes.
  - The acceptance order is LA → MS → EV everywhere.
  - Ablation (ii) agrees between EV and DS.
  - The Wilson steps are pinned, and 7/13, 45/90, 0/13 and 0/90 re-derive.
- **B1: CLOSED.** The `SIDE_ID_CONFLICT` rule is total and consistent across MS §3.1, §5, §7 and Appendix B and DS. E15 (W = 35, P-LLM-BAND) and E16 (W = −35, 0.0812) re-derive. E4 is complete (W = 80, 0.9961). The accept sets are unchanged.
- **Domain notes N3, N4, N7, N11, N13, N14:** addressed.
- **Acceptance mechanics:** one placeholder in MS; MS cites LA 8cb4affa…; no self-reference; no sentence becomes false after acceptance edits.

## Findings (MS only; owner entity-resolution-engineer)

1. **LOW.** E16 omits `foldedEqual`. With `foldedEqual` = 1, NAME = +25 and W = 20, so the pair would go to the band. State `foldedEqual` = 0, or the catalog rule. E9 and E10 have the same gap; E7 and E8 state "S = none" instead of the work features behind it.
2. **LOW.** The precedence of the Left results is unstated: `UNSUPPORTED_FEATURE_SET`, `CANDIDATE_LABEL_MISMATCH`, and an invalid feature list with no named code. State the check order and name the invalid-list code.
3. **LOW.** MS:378 still says the queue item is "a pure core function of one decision record … exactly one item". After N10 it is a function of the decision record and the queue run's RunId, and there is one item per queue run.

**INFO-1.** The `PENDING-LA-ACCEPTANCE` literal also appears in EV:10 and DS:9, as procedure text; only MS's row is checked. Any acceptance-time count must be limited to MS. A rephrase is optional and is not requested, so EV and DS stay as they are.

**Next:** an ER edit of MS only (order 628), then a narrow re-check of MS. LA is final for acceptance.
