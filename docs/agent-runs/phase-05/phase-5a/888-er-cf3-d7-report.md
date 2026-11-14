# Record 888: entity-resolution-engineer 5A-ER-876-B (order 887), COMPLETE: CF3 D7 and decidedAt D4

Stored by the orchestrator, condensed. The orchestrator verified the hashes. No code, sbt run, network access or commit was involved.

| File | Before | After | Lines |
|---|---|---|---|
| `candidate-features-v3.md` | D6 `a7a0835f…` | D7 `a0479ed84bf862b7e8e313c5c4b9eca435fdf60dedc43f6477b21b495db5f7b4` | 748 |
| `match-decision-v3-decided-at.md` | D3 `e82a01bd…` | D4 `dba7c2806980576364188bc9c00c2a971104e1164dd499fa043fe95fc8320cbf` | 179 |
| `exact-identifier-v2.md` | D6 `3c90056e…` | unchanged (APPROVED); CF3 still pins it | — |

## Changes in CF3 D7

- **F1.** The shared `openalex-slice-v3` description now also reads the `primary_location` and `best_oa_location` URLs.
- **F2.** Two new vectors cover the x × y pair: IX18 under `exact-identifier-v2` (arxivShared 1, DOI entries MISSING_BOTH) and IX19 under v1 (doiShared 1, identifier entries NA). §2.8 now cites them.
- **F6.** Section references fixed in rows 16–19.
- **F7.** The successor label is named. While CF3 is DRAFT, a successor means a DRAFT revision; once CF3 is accepted, it means a successor feature label. §8 item 8 adds a requirement: no ACCEPT on `arxiv` evidence while no `arxiv` group is cited, and never a REJECT on that ground.

## Change in decidedAt D4

- **F8 (wording only).** §6 item 4 now points to §9, and a new D4 change-log entry corrects what the D3 entry said about gates.

## Checks

- **Counts.** CF3 has 62 vectors (IX 19). Catalogs are unchanged at 29 MENTION and 37 WORK entries.
- **Reversal checks.** CF3 D7 against D6: 12 lines changed, plus inserted rows; all 64 D6 vector rows are byte-identical. decidedAt D4 against D3: 2 lines changed, plus the change-log entry.
- **Accepted and frozen files.** All accepted policy files are unchanged. The freeze manifest `2ccedbb5` is unchanged, as are its 6 policy pins and 18 core pins.
- **Evaluator sources.** The owner noted that 10 evaluator sources differ from their freeze pins because of committed r8 (`2b97a83`). This is by design, as record 804 records ("r8 tool sources differ from the freeze"). The frozen evaluator runs from the jar copy and the C4 worktree.

**Next gate:** code-reviewer re-check of the two revised files (order 889).
