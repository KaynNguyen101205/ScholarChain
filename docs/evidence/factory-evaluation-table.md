# Factory evaluation counts from the retained records (generated)

Rules: files under `docs/agent-runs/phase-NN` are counted once per distinct SHA-256 (copied records are skipped and shown in the last column). A reviewer verdict is the first `Verdict` or `Decision` line of a file with APPROVE or REQUEST_CHANGES; a status is a `STATUS:` line of the report contract. A file that states neither is not counted, so every figure is a lower bound. A phase with no countable record shows `unknown`, never zero. Nothing infers authorship, human rewrite or manual edits from a record or a Git identity.

| Phase | Distinct records | Reviewer APPROVE | Reviewer REQUEST_CHANGES | STATUS COMPLETE | STATUS BLOCKED-ON | STATUS FAILED | Copies skipped |
|---|---|---|---|---|---|---|---|
| phase-00 | 10 | 0 | 0 | 1 | 0 | 0 | 0 |
| phase-01 | 19 | 1 | 0 | 3 | 0 | 0 | 1 |
| phase-02 | 142 | 2 | 2 | 26 | 1 | 1 | 4 |
| phase-03 | 196 | 16 | 4 | 22 | 1 | 0 | 33 |
| phase-04 | 2156 | 23 | 20 | 82 | 1 | 2 | 1998 |
| phase-05 | 1029 | 37 | 17 | 71 | 2 | 1 | 7 |
| phase-06 | 159 | 11 | 1 | 16 | 2 | 3 | 6 |
| phase-07 | 168 | 14 | 4 | 12 | 2 | 0 | 6 |
| phase-08 | 275 | 4 | 2 | 8 | 2 | 0 | 12 |
| phase-09 | 31 | 1 | 1 | 1 | 0 | 0 | 0 |
| phase-10 | 36 | 2 | 6 | 7 | 0 | 0 | 0 |
| phase-11 | 42 | 5 | 0 | 13 | 4 | 0 | 0 |
| phase-12 | 100 | 4 | 4 | 3 | 1 | 0 | 28 |
| phase-13 | 44 | 1 | 1 | 12 | 1 | 0 | 0 |
| phase-14 | 55 | 0 | 1 | 4 | 0 | 0 | 11 |
| phase-15 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| phase-16 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| phase-17 | 1 | 0 | 0 | 0 | 0 | 0 | 0 |
| **all** | 4465 | 121 | 63 | 281 | 17 | 7 | 2106 |

Not countable from the records (**unknown**): first-pass acceptance rate per agent, ownership violations caught by the guard in live use, severity of each reviewer finding, repair iterations per phase, manual interventions, and agent artifacts that needed a substantial human rewrite. The guard's fixture replay (2,433 runs of 662 rows, 0 failures, 2026-11-24, `reports/final-report.md` section 19) shows what the hooks block in tests, not what they caught while building.
