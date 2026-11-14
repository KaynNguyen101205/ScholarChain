# Record 912: dataset-engineer, review 907 A-1, A-3, A-4 (follow-up under order 877), COMPLETE

Stored by the orchestrator, which verified the four hashes and the suite tail itself. No raw value and no key appears in any output.

## A-1, fixed

`redact_venue_year_exclusions.py` now holds `REVIEWED_REDACTIONS`. It pins the policy path to two values:

- the sanitized policy SHA-256 `a2e0a470…6fcf`;
- the attestation SHA-256 `0a26917c…cb94`.

`attested_redaction()` returns ATTESTED_REDACTION only when both files match those pins exactly. The validator and the capture gate both use it.

The reviewer's negative case now fails as intended. The case: edit `exclusions.rule`, then update the attestation's `sanitizedSha256` to match. With the real pins:

- the validator reports `API_BATCH_HASH_MISMATCH` and emits no note;
- the capture gate refuses.

The module now has 38 tests.

## A-3, cause found

The 91 ≠ 93 failure came from a stale full-suite process. It had loaded the test file as it was before the owner's edit, and its output was interleaved into another run's log. That other run passed. The failure is not flaky, and `attested_redaction_note` never returned None.

## A-4, documented

A new note, `datasets/schemas/venue-year-v1-redaction.md`, covers:

- the construction and the pins;
- key custody: a single private file outside Git, readable only by its owner. Git holds only the key's fingerprint and the private input's SHA-256. No backup is recorded. Retention, backup and destruction are the human's decision;
- downstream use, which needs either the key or the re-derivation;
- what the redaction does not hide (review C-1).

`datasets/README.md` has a new row pointing to the note.

## Files

| File | SHA-256 |
|---|---|
| `datasets/scripts/redact_venue_year_exclusions.py` | `868de54b0e64422efef0d5e48617254d0944f8e88efe0ec4283d393ec18fee1e` |
| `datasets/tests/test_redact_venue_year_exclusions.py` | `0e9cdf2dbcda4fc8d9f4dce5de07c4fc05276f397aaa942fe8613aa8bdad3c17` |
| `datasets/schemas/venue-year-v1-redaction.md` (new) | `07e39532390822bb9f02adc10efd0259c9072a76247c220d2dfc819b7e0643c3` |
| `datasets/README.md` | `ead01c6e97c747de00425595a03c55e799570dbb8b511d85e5796ae46e8bd0ca` |

Unchanged: the validator (`f6c8a12c…`), the capture script (`2a30e0be…`), the policy and the attestation.

## Owner's results

| Check | Result |
|---|---|
| Full dataset suite, two sequential runs | 1781 run each (1743 + 38), OK, exit 0 |
| Validator | Exit 3, with only the two INFO notes beyond the baseline |

**Orchestrator note.** The orchestrator's own replay, started before A-1, was stale, and the orchestrator stopped it. The final gate on the candidate tip reruns the dataset suites.
