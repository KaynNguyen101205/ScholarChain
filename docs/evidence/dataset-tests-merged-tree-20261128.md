# Dataset unit tests on the merged tree (2026-11-28)

Command: `python3 -B -m unittest discover -s datasets/tests` from the root of the three submission patches applied in order on `82cb150e` (102 commits), Python 3 with the tests' own egress guard. **Ran 1,781 tests in 723.96 s: 1,777 passed, 4 failed** (the earlier record, `datasets/VALIDATION-OBSERVED.md`, had 5 failures; the script-inventory failure it lists is fixed). Gzipped log: [dataset-tests-merged-tree-20261128.log.gz](dataset-tests-merged-tree-20261128.log.gz); sha256 of the uncompressed log `f35171f44afa789b1c0cc96889902b174070115e37654d37991d384c6a701da3`.

| Failing test | Observed | Reading |
|---|---|---|
| `test_crossref_cohort_validator ... test_the_report_is_byte_equal_to_the_4g_start_baseline` | expects 2 differing report lines, finds 4 | the manifest report changed after the test was written; the manifest was last edited on 2026-11-27 (`3121f5c`, concrete names and OBSERVED_SAMPLE_ONLY status) and 2026-11-24, the test dates from phase 04 and 05. **Consistent with, not proven to be, those later edits** |
| `test_orcid_anchor_validator ... test_without_the_new_entry_the_report_equals_the_reviewed_r2_baseline` | expects 2, finds 4 | same reading |
| `test_orcid_csv ... test_manifest_stale_wording_is_narrowed_without_marking_a_bulk_snapshot_acquired` | looks for "NO bulk snapshot or release was acquired" in the size `next_step`; the manifest now says "Bulk route NOT ACQUIRED and not planned (see scope)" | the test pins an older wording; the manifest meaning is the same (no bulk snapshot acquired) |
| `test_egress_guard ... test_record_358_a_guarded_child_trusts_the_git_variables_it_inherited` | the inherited-variable case ran git with exit 128 where the test expects 0 | **cause not established**; it also fails without `GIT_EDITOR` set; the 2026-11-26 record says it failed identically on the earlier submission tree |

Nothing was changed to make these pass: the tests pin dataset-manifest baselines and the owner decided to keep the manifest as it is, and the fixes belong to the dataset owner role. D05 stays PARTIAL with these four failures named instead of "unexplained".
