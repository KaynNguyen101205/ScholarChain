# Record 839: documentation-engineer 5A-DOC-805 (order 818): COMPLETE. Threat model, R-B1/R-B3/R-X3 status, and 716 → 916 corrected

Stored by the orchestrator, which checked the three hashes, the published report, the attribution sentence and the remaining "716" occurrences itself. No sbt run or commit took place, and no forbidden path was opened.

| File | Status | SHA-256 |
|---|---|---|
| `docs/phase-05-threat-model.md` (203 lines) | new | `2200d835b61b6b218c56c9e241b70a18c106624b29e9a7b9c2a51778ceff9158` |
| `docs/phase-05-entity-resolution-D07.md` (606 lines) | modified | `4c2e5a83ee6eb687644fd3b6823f7a5d82e6a16d0327048f02f3c9f0bd0ea8d7` |
| `reports/final-report.md` (194 lines) | modified | `f4330d48d734d34eb8ec04d9b3e6da80bc61e2e123c3f5dce24be902998f021b` |

## Content

**Threat model.** The document covers six threats, T1 to T6:
- poisoned records;
- fabricated identifiers;
- fabricated edges;
- LLM output and prompt injection;
- held-out, label or private data leaking into tuning or a push;
- credentials.

For each threat it gives the controls, the owner, the tests and evidence (the two Threat specs, LA, MS §3.1, the L3 scan and the push audit), and the residual risks with their status. §8 lists seven items that need a human decision: R1–R4, the blocking push-audit path, N-5 and live adjudication. The document names no identifier, and the push-audit path is given by category only.

**D07.** The following parts changed:
- **§1, lines 42–68:** R-B1 and R-B3 remain partial. DRAFT successor specs exist, and the CF3 DRAFT is implemented as unwired code (record 832). A new §1.1 table lists the absent fields, counts only (record 827).
- **R-X3 passage, lines ~279–299:** it now links the threat model and summarizes the new tests and residuals R1–R4.
- **716 → 916:** corrected at lines 310, 351, 554 and 568, citing record 815. The three remaining "716" strings are in the notes that record the correction.
- **§14:** new evidence rows.

**Final report.** §8.5 (lines 116–123) carries the same R-X3 and R-B1/R-B3 status in brief. Line 22 scopes the feature gap to the evaluated labels. The file never contained "716".

## Checks

- **Links:** 160 relative links, 0 missing.
- **Identifiers:** a grep over the new file and every added line finds none.
- **Published report:** `git diff --quiet HEAD -- docs/phase-05-evaluation-2ccedbb5` exits 0 (orchestrator re-ran it).
- **Fixed counts:** the 176 b2 and 24 4e counts are unchanged.
- **Attribution sentence:** it is byte-identical. It is still at final-report line 56, and in D07 it moved from line 106 to line 131 because §1 grew. Dispositions are keyed by line SHA, so the move does not affect them.

## Follow-ups

- **R-B1/R-B3 wording.** These lines describe the DRAFTs as "D4 in progress", and the D4 review is now record 836. The orchestrator will have them refreshed once D5 and order 838 finish, before the final commit.
- **Push audit.** The audit must be rerun on the final HEAD. New final-document lines may need dispositions.
- **Review.** code-reviewer will do an evidence review of the three files.
