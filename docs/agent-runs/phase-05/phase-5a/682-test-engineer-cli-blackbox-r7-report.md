# Record 682: test-engineer 5A-TE-BLACKBOX-R7 (order 679): COMPLETE; 1 RUNNER finding (R7-F1)

Stored by the orchestrator.

## What the orchestrator checked

- **Hashes:**
  - `tests/evaluation/test_cli_blackbox.py` 84890339… → 6a2c20a14580c3a658b28cc0ea76b639d3a0d0f7cca271e8cfbea0c0d6d5ad2f.
  - These two are unchanged: `test_l1_leakage_guard.py` 8f2e9a4f… and `test_synthetic_metrics_independent.py` dad9fb57….
  - Final log `tests/evaluation/target/r7-final-run.log` fbbf85ca…: "Ran 108 tests in 369.710s / FAILED (failures=4)".
- **Failures:** all four are subtests of `InputAccessOrder.test_b_freeze_run_hashes_differ_refused_at_E2`: decision-file, Dc, J10 run-outcome and J11 completion SHA-256.
- **Ignore status:** `git check-ignore` confirms `tests/evaluation/target/` is ignored by `.gitignore:1 target/`.
- **Policy text:** EV §11 E2 (line 311) says "It then verifies the freeze manifest against the files and runs, and refuses on any difference". So R7-F1 stands against the policy.
- **Not rerun:** the orchestrator did not rerun the suite. It runs about 6 minutes, and it is rerun after runner R3.

## Results reported by the test-engineer

- **Jar:** 0f090af5…, checked before every run.
- **Baseline:** record 641's suite gave 39 failing results. All were SUITE problems: report location pre-created (10), old log format (14), console sentences (11), old token (1), SYN- prefix (1), reportLocation (1), retired N2a (1).
- **Final run:**
  - `test_cli_blackbox`: 71 of 72 methods pass.
  - L1 leakage tests: 16 of 16 pass. Independent metrics tests: 20 of 20 pass.
  - JSON recomputation: 2,467 comparisons and 363 Wilson bounds, bit-exact.
  - md check: 474 comparisons, 0 mismatches.
- **Security properties from record 641 kept under R7:**
  - no label is read on any refusal (inotify);
  - a hash mismatch refuses before any parse;
  - the console shows codes only, and the attempt log is scanned too;
  - a second run refuses;
  - no staging directory is left behind.
- **New R7 cases pass:** the lock across processes and concurrent runs, torn tail, orphans, failed `reserved`/`opened` appends, publication failures, existing report location, and evaluate mode refusing when EV is DRAFT.
- **RUNNER R7-F1 (LOW):** run-hash freeze differences are refused with the attempt logged at step E3 instead of E2. No leakage: the return file is not opened.
  - Owner: entity-resolution-engineer.
  - Added to order 681 as item 5.
- **Not covered:** failed `end` and `published` appends (also F3 in review 680), the attempt-999 limit, and a race on private-directory creation.
- **Leftovers:** about 330 synthetic fixture directories remain under the git-ignored `tests/evaluation/target/`. Nothing was deleted. Their cleanup is deferred with the other probe-output cleanup.
