# Record 774: test-engineer 5A-TE-A1 (order 770): COMPLETE

Stored by the orchestrator. The report is condensed here; the diff is `774-a1-test.diff`.

- **File:** `tests/evaluation/test_l1_leakage_guard.py`, 51 lines added, 0 removed. SHA-256 `c44c56f4…` before, `47b9833498e6e89c196bc4efd9677fcaab07124647401d11a04e221ea0c69b83` after. No other file changed.
- **New test:** `FreezeManifestBinding.test_hit_lost_by_masking_an_allowed_path_is_re_reported`, with the helper `_assert_only_lost_branch_reports`.
  - The test uses the reviewer's example token, `…/evaluation/human_reviewed.scala`, whose own hits are WO-EVALPKG only, so the token is allowed.
  - It has three cases:
    - "x.csv" after the token, on one line;
    - "x.csv" before the token;
    - a pretty-printed file with the token and `"sha256": "x.csv"` on line 13.
  - The helper first asserts that the masked text alone has no WO-RETURN hit and the unmasked text does. So the `lost` branch is the only possible reporter.
- **Gates:**
  - L1 file: 34 tests OK (0 violations, 3 policy-document hits, 18 freeze-manifest hits allowed).
  - Whole `tests/evaluation` suite with the JVM and the jar: **132 tests OK**.
- **Mutation, on copies outside the repository.** The mutant replaces the `lost` append with `pass`.

  | Copy | Result |
  |---|---|
  | Old file, branch present | OK |
  | Old file, branch deleted | OK (confirms A-1) |
  | New file, branch present | OK |
  | New file, branch deleted | **FAILED** (only the new test fails) |

  Each of the three cases fails the mutant on its own.
- **Residual (INFO, from record 760, unchanged):** a JSON-escaped `scholarchain\/evaluation` evades WO-EVALPKG in any JSON file.
