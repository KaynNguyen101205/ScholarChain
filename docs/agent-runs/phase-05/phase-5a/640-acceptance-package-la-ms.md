# Record 640: acceptance package (part 1): exact accepted bytes for LA, then MS (human order 609 §3)

Assembled by the orchestrator. **Nothing is accepted; the policy files are unchanged.** This record gives the exact candidate accepted bytes for the human to approve, LA first, then MS.

## Inputs (final DRAFT bytes, reviewed)

| File | sha256 | Reviews |
|---|---|---|
| `modules/entity-resolution/policy/llm-adjudication-v1.md` (LA) | 8cb4affa117658d4d4e13f49fb59ff3920f2b55e17b010c233933b69e4041c50 | 627, 635; consult 639 |
| `modules/entity-resolution/policy/match-scoring-v1.md` (MS) | 2fd7c47806f628e62ad8cbaed6c40e12433e9f202ef7a887ea6a0402e9a0b585 | 635 |

## Acceptance edits (templates written by entity-resolution-engineer, order 636; template review is order 642)

- **LA:** line 7 (the Status row) is replaced by the exact line in `modules/entity-resolution/policy/acceptance-templates/llm-adjudication-v1.status-accepted.txt` (sha256 3403cc62237bc21e5f56f58c6f6e3bbadfd00d9c074e4d40419dd4fa90cc8c3d). No other byte changes.
- **MS:**
  - line 7 is replaced by the exact line in `modules/entity-resolution/policy/acceptance-templates/match-scoring-v1.status-accepted.txt` (sha256 a01e8b2ec22780d11abcddbb9095627689dd19373ad7cb5ee0771dbde07c53bf);
  - on line 9, the single 21-byte literal `PENDING-LA-ACCEPTANCE` is replaced by LA's accepted SHA-256 (64 lowercase hex), with the backticks kept;
  - no other byte changes.
  - The owner's planned pin-rule file was not written (its scratchpad script write was refused by the guard; the owner stopped). The rule is stated here, and the orchestrator applied it directly.

## Independently computed by the orchestrator

Each template is one line with a single LF, no CR and no BOM, and starts with `| Status | **ACCEPTED.**`. Line counts are unchanged.

| | Changed lines | Accepted SHA-256 |
|---|---|---|
| **LA_accepted** | line 7 only | **a7f31b037c5fe96e4798c7983b257147c08ab363cd08763604d8b57411e93662** |
| **MS_accepted** | lines 7 and 9 only | **447f264a731075634741b746cd26b10f26cd97710511db639cb043db08905594** |

The accepted MS contains no `PENDING-LA-ACCEPTANCE`, and cites LA_accepted exactly once.

## The accepted Status lines (verbatim template bytes)

LA line 7:

```
| Status | **ACCEPTED.** Accepted by human acceptance record `docs/agent-runs/phase-05/phase-5a/acceptance-llm-adjudication-v1.md`, which cites the SHA-256 of exactly these bytes (this row cannot state that value, because the row is part of the bytes it hashes). Only the offline stub (§5) is authorized. Decision SD-4 (`scoring-decision-sheet.md`, DECIDED by the human in record `609` §2) uses the stub for this freeze. No external LLM call and no AWS execution is authorized, and this acceptance authorizes none: a live adjudication needs everything §6 lists. J10 binds this file only through the accepted `match-scoring-v1.md` bytes (row "Acceptance procedure"), and no rule reads this row. |
```

MS line 7:

```
| Status | **ACCEPTED.** Accepted by human acceptance record `docs/agent-runs/phase-05/phase-5a/acceptance-match-scoring-v1.md`, which cites the SHA-256 of exactly these bytes (this row cannot state that value, because the row is part of the bytes it hashes). The human has decided SD-1 to SD-14 (`scoring-decision-sheet.md`, DECIDED, record `609` §2), and this file implements exactly those decisions. These bytes pin the accepted `llm-adjudication-v1.md` bytes in the LA clause of "Inputs, pinned" (row "Acceptance procedure"). This row adds no hash to J10's accepted scoring set: a work order that cites the acceptance record does that (`modules/hadoop/JOBS.md`, J10 "Buildable when"), and no rule reads this row. |
```

## Sequence after the human approves

1. The orchestrator stores `acceptance-llm-adjudication-v1.md` (fixed path) citing LA_accepted.
2. entity-resolution-engineer applies the LA edit; the orchestrator verifies a7f31b03….
3. The orchestrator stores `acceptance-match-scoring-v1.md` citing MS_accepted.
4. entity-resolution-engineer applies the MS edit; the orchestrator verifies 447f264a….
5. hadoop-engineer adds MS_accepted (only) to J10's accepted scoring set.
6. EV is accepted third (it is under re-check, order 638).
