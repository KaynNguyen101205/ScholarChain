# Record 665: acceptance package (part 2): exact accepted bytes for EV (accepted third)

Assembled by the orchestrator. Nothing is accepted.

- **Input:** `modules/entity-resolution/policy/er-evaluation-v1.md` (EV), final DRAFT **eb29e689b9a6eac9a6b2c0ae9cbaf7f6b49fc7176a0771e67f51b641c9fd8ab4** (reviews 653, 658, 662 APPROVE).
- **Acceptance edit:** line 7 (Status row) is replaced by the exact line in `modules/entity-resolution/policy/acceptance-templates/er-evaluation-v1.status-accepted.txt` (sha256 997b27d4f2c4177c8e2b816da771de2ab8f45092fb55722429e11b72b26b9970; written by entity-resolution-engineer under order 663). No other byte changes.
- **Independently computed:**
  - the template is one line, 1,131 bytes, with a single LF, no CR, no BOM and no backslash-u;
  - only line 7 changes;
  - **EV_accepted = 0ce4274cb16c0fc05067aa82822280d335343399bf32ca342463e05861e057c0**.
- **Order:** EV is accepted after LA (a7f31b03…) and MS (447f264a…), and before the freeze manifest is written. EV is pinned by neither LA nor MS; its accepted SHA-256 enters the freeze manifest.

## The accepted Status line (verbatim template bytes)

```
| Status | **ACCEPTED.** Accepted by human acceptance record `docs/agent-runs/phase-05/phase-5a/acceptance-er-evaluation-v1.md`, which cites the SHA-256 of exactly these bytes (this row cannot state that value, because the row is part of the bytes it hashes). Nothing here is a result: a label-derived number may appear only in an evaluation report (leakage rule). The human's decisions SD-7 to SD-10, SD-12 and SD-14 that this file implements are DECIDED (`scoring-decision-sheet.md`, record `609` §2), and so are the evaluation-tooling decisions of record `609` §4. This acceptance reads no label and is not the evaluation authorization: labels are read only by the evaluation step of §11, only after the freeze manifest of §8 is committed, and only under an explicit human evaluation authorization that cites that manifest's SHA-256 (§11 E1), and the human's return files (§1.1) are opened only at §11 E4, under that authorization. Neither `llm-adjudication-v1` nor `match-scoring-v1` pins this file: its accepted SHA-256 enters the freeze manifest (§8 item 1, row "Acceptance procedure"), and no rule reads this row. |
```

## Owner-flagged tool gap

`FreezeManifest.PoliciesNeedingAcceptance` lists only match-scoring-v1, llm-adjudication-v1 and researcher-resolution-v1, not er-evaluation-v1, so evaluate mode would not refuse an unaccepted EV. This is added to the runner revision (order 643). The template review is order 669.
