# Human acceptance record: `match-scoring-v1`

This is the fixed acceptance-record path cited by the accepted Status row. The orchestrator assembled it from human order 728 (record 728, stored verbatim). It is human-owned evidence.

## Accepted bytes

- **Policy:** `modules/entity-resolution/policy/match-scoring-v1.md`.
- **Accepted SHA-256:** **`447f264a731075634741b746cd26b10f26cd97710511db639cb043db08905594`**.
- **Exact bytes:** the final DRAFT R4 `2fd7c47806f628e62ad8cbaed6c40e12433e9f202ef7a887ea6a0402e9a0b585` (committed in `b72fb18c…`), with exactly two changes:
  - line 7 (the Status row) is replaced by `acceptance-templates/match-scoring-v1.status-accepted.txt` (a01e8b2e…);
  - on line 9, the single literal `PENDING-LA-ACCEPTANCE` is replaced by LA_accepted `a7f31b037c5fe96e4798c7983b257147c08ab363cd08763604d8b57411e93662`.
- **Package and review:** record 640; template review 648 APPROVE.
- **Applied by:** entity-resolution-engineer (order 729), after LA.
- **Orchestrator verification on 2026-11-12:**
  - `sha256sum` gives 447f264a…5594;
  - `git diff HEAD` changes lines 7 and 9 only;
  - the line count stays 568;
  - `PENDING-LA-ACCEPTANCE` occurs 0 times, and LA_accepted occurs exactly once.

## Human decisions (record 728)

- **Acceptance:** MS was accepted second, after LA, at the exact SHA-256 of record 726 §3.
- **Earlier decisions in force:** SD-1 to SD-14 (record 609 §2). Thresholds: accept W≥38, reject W≤−9, LLM band 9..37, unresolved −8..8. These are not empirically calibrated.
- **Successor revision:** the cross-entry checks (records 685 advisory and 695 R3) and the MS clarifications (a)–(e) from record 685 go into the successor revision. This acceptance changes no semantic.

## Consequences

- **hadoop-engineer:** `ScoringAcceptance.Production` = {447f264a…} (order 730). The DRAFT bytes stay as the refusal fixture. SYNTHETIC input stays refused under Production (SD-13).
- **Real J10 runs:** they are now possible, under the separate real-run authorization in record 728.
- **Evaluation:** the freeze manifest pins these bytes (EV §8 item 1).
