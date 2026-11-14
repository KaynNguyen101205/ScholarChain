# Record 908: orchestrator checks of the independent dataset tests and the pinned-hash regression (order 876, review 907)

## Complete `tests/datasets` run, before the patch

The test-engineer's run log `/tmp/te902_after1.txt` was written at 12:55, before the A-1 patch and the B-1/B-2 edits.

- **Result:** Ran 135, FAILED (failures=34), 0 errors.
- **Which tests failed:** all 34 are in `test_network_inspection_probes`.
- **Baseline comparison:** the sorted FAIL-line list hashes to `9d7ebe4778b288c4…`. Record 563 gives the same hash for the documented record-330 probes, so these are the same 34 tests. No new failure.
- **Cross-check:** the orchestrator's own replay (`tests-datasets-876`) gives the identical FAIL list.

The test-engineer's follow-up agent was stopped while it was polling for its own run. Its B-1/B-2 edits were already on disk:

| File | SHA-256 |
|---|---|
| `test_venue_year_batches_independent.py` | `696cbbb8…` |
| `test_venue_year_b2_package_independent.py` | `9bdec841…` |
| `test_venue_year_transport_independent.py` | `e14f0b0a…` (unchanged) |

## Pinned-hash regression, run directly on the final code (by the orchestrator)

**Independent tests.** Command: `python3 -B -m unittest test_venue_year_batches_independent.ProductionUnchanged test_venue_year_b2_package_independent.TrackedPackage`, run from `tests/datasets`. Result: Ran 11, OK.

- **B-1:** `ProductionUnchanged` requires both pins when it accepts the attested redaction: sanitized policy `a2e0a470…` and attestation `0a26917c…`.
- **B-2:** `TrackedPackage` pins the redaction module at `868de54b…`, with corrected wording.

**Dataset module.** Command: `python3 -B -m unittest test_redact_venue_year_exclusions`, run from `datasets/tests`. Result: Ran 38, OK. These tests include the A-1 negative cases:

- an edited rule with a matching attestation stays a mismatch in the validator;
- the capture gate refuses that same edit;
- a re-serialized attestation is not accepted as the reviewed one;
- no reviewed pair at all is refused.

The full `tests/datasets` suite and the dataset suite run again in the final gate on the candidate tip.
