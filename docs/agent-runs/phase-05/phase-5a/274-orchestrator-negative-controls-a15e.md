# Record 274: orchestrator observation — the 14 negative controls on reference tool 6e4c72af (record 273 finding 1)

Observed by the orchestrator. Tool `6e4c72afb2e71979725f4d8355ae370a36ea9868976ae7ea58906fc7326960b9`, policy `aaf3c621a68e7154af72764f4642442cf18c192b6d7442344f6278c6c8e5265e`, vectors `c20e1784075d65684eb8131e22790f22fddde0ce74531d38ec7291c766f932c6`. For each control, `python3 -I -B tests/contracts/tools/researcher_resolution_expected.py selftest --control NAME` and `--check --control NAME`, run in parallel; outputs in `scratchpad/orch-controls-a15e/` (orchestrator scratch, not evidence of record). The three files' hashes are identical before and after the runs.

| Control | selftest (failed / total) | selftest exit | --check | exit |
|---|---|---|---|---|
| x15 | 11 / 3493 (3 findings) | 1 | DIFFERS | 1 |
| t14_completion | 18 / 3490 | 1 | DIFFERS | 1 |
| outcome_read_skipped | 32 / 3514 (26 findings) | 1 | DIFFERS | 1 |
| dc_extra_member_ok | 7 / 3493 (4 findings) | 1 | DIFFERS | 1 |
| t14_lenient_cells | 5 / 3490 | 1 | DIFFERS | 1 |
| mr_matchpath_any | 9 / 3490 (6 findings) | 1 | DIFFERS | 1 |
| t10_full | 13 / 3490 | 1 | DIFFERS | 1 |
| md2_formula_unchecked | 9 / 3493 (4 findings) | 1 | DIFFERS | 1 |
| encoder_refusal_x10 | 4 / 3490 | 1 | DIFFERS | 1 |
| encoder_suppresses_x10 | 5 / 3490 | 1 | DIFFERS | 1 |
| encoder_suppresses_x15 | 7 / 3490 | 1 | DIFFERS | 1 |
| copy_trusts_own_dc | 8 / 3494 | 1 | DIFFERS | 1 |
| copy_stop_refuses | 11 / 3490 | 1 | DIFFERS | 1 |
| list_sorted_distinct | 36 / 3486 (13 findings) | 1 | DIFFERS | 1 |

All 14 fail the gate on the current bytes; failure counts equal record 268's (totals +3 from the A15e quote changes). Record 273 finding 1 closed.
