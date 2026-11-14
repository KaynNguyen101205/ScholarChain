# Record 905: test-engineer 5A-TE-876 (order 902), COMPLETE: independent dataset tests follow the attested redaction and the sanitized commit IDs

Stored by the orchestrator. The orchestrator checked the three hashes itself; it is replaying the suite in record 908. No commit and no network were used. No raw value, key or private content was used, and no forbidden path was opened.

## Files changed

| File | SHA-256 |
|---|---|
| `tests/datasets/test_venue_year_batches_independent.py` | `fcbeb8cdaf688011708d7ed4569d6154e6edfc054c16ac3f1cf488ca37b8329f` |
| `tests/datasets/test_venue_year_b2_package_independent.py` | `5a1e96d16bc309e5daa0f9b23fb947415f7e476ab06cb5cf981723044447ab7b` |
| `tests/datasets/test_venue_year_transport_independent.py` | `e14f0b0a248ecbf5ec04ad85b9092e92c736e26448006de777b28db13f0a6153` |

## Changes

1. **Temporary roots** now also copy the attestation.
2. **`ProductionUnchanged`** keeps the pinned original `1c010d5c…`. It accepts MATCH, or ATTESTED_REDACTION with the attestation fields cross-checked.
3. **The identity of the code that executed b2** is checked against the git blobs at `EXECUTED_COMMIT` `88b3aeb1392d543baf74d84791bb0a2ac81542dc`:
   - That commit is the sanitized image of the original b2 registration commit `13403b16`.
   - Blobs checked: capture `5dd1d6ca…` (= `4557…`) and validator `b75fdd0f…` (= `0cffcf79…`).
   - The current versions are pinned separately: capture `2a30e0be…`, validator `f6c8a12c…`, redaction module `1f19dfbc…`.
   - New exact-diff checks confirm that the current scripts differ from the executed ones only by the attested-redaction change.
4. **Commit constants are remapped to their sanitized images**, with the originals kept as `ORIGINAL_*`:
   - `DRAFT_COMMIT` `a57de70e…` → `3ccc4e73…`
   - `B1_COMMIT` `4255f3b2` → `a38e09af…`

   A new test checks all four pairs against `sanitization/commit-map.tsv`. No test reads the policy file at a commit.

## Results (owner's run)

| Run | Tests | Failures | Errors |
|---|---|---|---|
| Before the change | 134 | 45 | 5 |
| After the change | 135 | 34 | 0 |

- All 34 remaining failures are the documented record-330 probes in `test_network_inspection_probes`. Their set is byte-identical to the baseline.
- All 16 other baseline failures and errors now pass.

## Risks noted by the owner

- **Commit-map test:** it needs `sanitization/` to be committed together with these tests. The orchestrator commits it.
- **Validator test seam:** the validator's `_repo_bytes` reader is not overlaid in the test seams, so inside temporary roots it reads the real policy file and attestation. The copies in those roots are byte-identical, so results are unaffected. This is a test-seam gap, not a production defect, and it can be fixed later. Owners: test-engineer and dataset-engineer.
- **Exact-diff pins:** any future edit to the capture or validator scripts needs a deliberate retarget of these pins. This is by design.
