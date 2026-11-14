# Record 901: dataset-engineer, order 877 item 3 under decision record 896 (COMPLETE): consumers accept the attested redaction

The owner's follow-up report was refused by the one-report rule. The orchestrator extracted it from the agent transcript and verified the hashes and the suite and validator tails itself. No raw values or key bytes appear in it.

## Changes

| File | Change | SHA-256 now |
|---|---|---|
| `datasets/scripts/validate_manifest.py` | +46/−2. When a policy hash mismatches and a valid attestation covers `datasets/sampling-policy/*.json` (bytes re-hashed), the mismatch becomes an INFO note. Any other mismatch stays `API_BATCH_HASH_MISMATCH`. The new `notes` field does not affect exit codes. | `f6c8a12c68c7f2b8cb7dc7cb245150cdf2ff3856357e0dff59aa976ef83db90b` (was `0cffcf79…`, git blob `b75fdd0f…`) |
| `datasets/scripts/capture_openalex_venue_year.py` | +5/−1. The policy-pin gate also accepts `ATTESTED_REDACTION`. Nothing else changed. | `2a30e0bee57cb2b4d0b4363ea35d22a0b1149eefddb4deac51e4a215172382ea` (was `45574846…`, git blob `5dd1d6ca…`) |
| `datasets/scripts/redact_venue_year_exclusions.py` | Pure `attested_redaction(...)`; `ATTESTED_REDACTION` constant | `1f19dfbc3046720c963b164acb2ab2ea7b43cd7db908c279b0082845d8ecfccd` |
| `datasets/tests/test_redact_venue_year_exclusions.py` | 32 tests, synthetic | `6ffe6ffd9bf60c511556d9114931716107335471776a547bcf350435e504dc07` |
| `datasets/tests/test_openalex_venue_year.py`, `test_crossref_cohort_validator.py`, `orcid_anchor_fixtures.py` | Attestation copied into temporary roots; two NOTE lines checked exactly | `5f8ec21b…`, `7a8d216b…`, `372dd2d6…` |
| `datasets/README.md` | Rows for the new script and the attestation | `fac44d54…` |
| `finalize_openalex_venue_year.py` | Not changed: it ignores the policy SHA | — |

The policy file (`a2e0a470…`) and the attestation (`0a26917c…`) are unchanged since record 896.

## Results

- **Validator:** exit 3, the same as the baseline. The only additions are two INFO notes, for the b1 and b2 `policy.sha256`. There are no new errors.
- **Dataset suite:** 1775 tests run (the 1743 baseline plus 32 new), OK, "inventory matches", exit 0.
  - An earlier run had one failure, in `test_crossref_cohort_validator … byte_equal_to_the_4g_start_baseline` (91 ≠ 93 lines).
  - It could not be reproduced: the test passed alone and after its preceding sequence (445 tests, 0 failures), and the rerun of the full suite passed.
  - It is recorded as possibly flaky.
- **`tests/datasets` (owned by test-engineer):** 134 tests, 45 failures and 5 errors. Of these, 34 are the documented record-330 probes. The other 16 are in 11 methods and are listed below.

## Remaining changes for test-engineer (order 902)

1. **`test_venue_year_batches_independent.py`, temporary roots (~132):** copy the attestation into them.
2. **Same file, `ProductionUnchanged` (lines 75 and 868):** keep the pinned original `1c010d5c…`, and accept MATCH or ATTESTED_REDACTION through `pin_status`.
3. **`test_venue_year_b2_package_independent.py`, `base_files()` (~429):** copy the attestation.
4. **Same file, the executed-code identity (82–86, 589–591):** check `CAPTURE_SHA256` and `VALIDATOR_SHA256` against the executed git blobs. These are capture `5dd1d6ca32a8fcfc88fdf77e4601df13d6231cba` and validator `b75fdd0fa1ece1fc08302946b585081acbb82685`, and both survive the rewrite. Then pin the current versions separately.
5. **Commit constants:** `DRAFT_COMMIT a57de70e…`, and `B1_COMMIT 4255f3b2` in the batches and transport tests, are original commit IDs. They need remapping through `sanitization/commit-map.tsv`, or replacing with blob IDs.

## Risks

- **pool-01 re-derivability** (record 896): unchanged, and a human decision.
- **Running the validator under `python3 -I`:** this would not find the imported script module, because `-I` drops the script directory from `sys.path`. Every existing caller already has `datasets/scripts` on `sys.path`.
