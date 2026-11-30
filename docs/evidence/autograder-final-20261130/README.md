# Student autograder run on the final tree, 2026-11-30

Run on a fresh clone of GitHub `main` at commit `b1889eb` (V1 to V3), with the course's own tools at the versions of the official repository (https://github.com/rvarde2/CS441_Autograder_For_Students, commit `b25ffdd`): V1 1.0.8, V2 2.3.5, V3 3.0.5, V4 4.0.0. The local copy and that repository were compared by version file and content: no difference. Each of V2 and V3 ran on its own copy of the clone, in parallel. All results are kept, none selected. The grading run of the course is made by the instructor on the submitted tag, not by this run.

| Step | Result | File |
|---|---|---|
| V1 (static self-check) | 3 FAIL: P01, G02, E03; the rest ok or WARN; advisory only | `v1.log` |
| V2 Hadoop | 12 of 12 met | `v2-hadoop_mapreduce-result.md` |
| V2 Spark | 11 of 11 met | `v2-spark_analytics-result.md` |
| V2 Dataset | 7 met, 1 partial (DATA-02, the judge's own confidence is marked low) | `v2-dataset_engineering-result.md` |
| V3 Factory | 9 met, 1 partial (FACTORY-07: git history is not fully consistent, fact G02 fails for phase-04) | `v3-factory_reproducibility-result.md` |
| V4 score | **8.78 of 9.0** for the automatic categories, 0.00 deducted; 3 rows pending a human, 3 marked CHECK | `v4-score-sheet.md`, `.csv` |

The 0.22 points not gained are the two partial rows: DATA-02 (0.06) and FACTORY-07 (0.16). 9.0 covers only the automatic categories; the other parts of the project are judged by people.

## Known findings, not fixed on purpose

- **G02 and E03** (V1) and the partial **FACTORY-07**: explained in [docs/AUTOGRADER-NOTES.md](../../AUTOGRADER-NOTES.md) and [docs/agent-runs/D03-RESIDUAL-FINDINGS-20261129.md](../../agent-runs/D03-RESIDUAL-FINDINGS-20261129.md). The only edits that would silence the checks would falsify or break the evidence.
- **P01** (V1): `docs/agent-runs/phase-15`, `phase-16` and `phase-17` have no `prompt`, `agent-report` or `human-gate` file. Those three course phases were not run as separate agent phases; their folders hold a retrospective index, a consolidated summary and a hashed source list, and say so. Adding files with those names only to satisfy the checker would present records that never existed (or empty ones), so none was added. This is reported for instructor review.
- V4 prints "DIFFERENT COMMITS" and names `43b6785931` for V1, although V1 was run in this same run on `b1889eb`. The origin of that value was not found; it does not change the points.

The logs contain local file paths of the machine that ran the tools; they contain no credentials (searched for the account number and key patterns).
