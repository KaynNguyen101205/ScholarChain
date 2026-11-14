# Record 896: dataset-engineer 5A-DS-REDACT (order 877): items 1, 2, 4 and 5 done; item 3 blocked on the validator pin; exposure finding

Stored by the orchestrator in condensed form. No raw value, key or private content is reproduced.

## Files

| File | Status | SHA-256 |
|---|---|---|
| `datasets/sampling-policy/openalex-venue-year-v1.json` | **sanitized** (+5/−5 lines; only the 10 values changed) | before `1c010d5c…9ef8` (git blob `c1939444…`) → after `a2e0a470694745c7b22587d892598a4a2d5fa7c1dfe1ea17602fa86363d76fcf` (git blob `2fbba009bd87d8d963c94f1742146d0acc2d9bff`) |
| `datasets/sampling-policy/openalex-venue-year-v1.redaction.json` (attestation) | new | `0a26917c5b2eace7b2d0b4e28038c66f05f9cce73348285721c2b5d065decb94` |
| `datasets/scripts/redact_venue_year_exclusions.py` | new | `96db0130f806d255806022764f41cc4e3fe6654965a82c82970a22a0b5fa68a1` |
| `datasets/tests/test_redact_venue_year_exclusions.py` (25 tests) | new | `04e627d456c4a5c7c6a694f5ec815a9872f82653020b28c8dd2c568c2f18678d` |
| `datasets/tests/test_cli_and_offline.py` | modified: inventory | `58a60b6ac0852851790935bf74998ee120d2ab95cd83b32fd91cd91b0ac5e24a` |
| `datasets/README.md` | modified: +1 row | `3472e15c8fb52df8b5a085ffee81ebbc8bfd452850f52944cddeb6024b8a4461` |

The attestation commits to the key only through its fingerprint, `75aedc03…8ca1`. The private input (`5c62e45d…`, mode 0600) is still outside Git.

## Results

**verify: PASS (13 of 13 checks).** Substituting the raw values back into the sanitized file reconstructs the original bytes exactly. The reconstructed SHA-256 is `1c010d5c…` and the git blob is `c1939444…`. The sanitized file contains 0 raw values.

**equivalence: PASS.** "The same five exclusions still take effect":

- The pool-01 pairs were re-derived by DOI equality between the two tracked samples, as the policy states.
- That gives 5 pairs. Their digest-pair set equals the policy's: both hash to `50d0280f…181c`.
- On the b2 minimized records (5,382, pinned `e510bfc4…`), 2 records match by raw work ID and 2 by digest. There are 0 disagreements.

**enumeration.** Unkeyed SHA-256 of these IDs is enumerable, so the keyed construction is needed:

| Enumeration attempt | Values recovered |
|---|---|
| Plain SHA-256 over all local samples and the cache (70,066 DBLP keys; 5,420 work IDs) | 10 of 10 |
| Plain SHA-256 over the full DBLP dump (12,998,512 keys) | 10 of 10 |
| Keyed digest, trying 75 public-string candidate keys | 0 of 10 |
| Keyed digest with the real key (control) | 10 of 10 |

None of the 75 candidate keys matches the key fingerprint.

**Tests on the sanitized tree**

| Suite | Before | After |
|---|---|---|
| New module | — | 25, OK |
| Full dataset suite | 1,743, OK (baseline) | 1,768 run, **201 failures** |
| `tests/datasets` (owned by test-engineer) | 34 failures (documented record-330 probes) | 65 failures and 3 errors |
| Validator exit | 3 | **1**: two new `API_BATCH_HASH_MISMATCH` errors on the b1 and b2 `.policy.sha256` |

- **Dataset suite.** Every one of the 201 failures follows from the validator's policy-hash check. Applying the attestation rule in-process brings the count down to 48.
- **`tests/datasets`.** All 34 new failures and errors come from the policy hash.

## Blocked item 3: the consumer is pinned

**Validator.** The validator `datasets/scripts/validate_manifest.py` has SHA-256 `0cffcf79…b9d`. Three places pin it:

- the b2 batch records `530-dataset-b2-register-report.md:29` and `commit-dataset-b2/inventory.sha256:8`;
- `tests/datasets/test_venue_year_b2_package_independent.py:86` (`VALIDATOR_SHA256`, which records "the code that executed b2").

**Capture gate.** `capture_openalex_venue_year.py:981` compares the policy SHA directly.

**Proposed change.** In `check_api_file_ref`, replace the mismatch error with `pin_status(...)`. An `ATTESTED_REDACTION` result would produce an INFO note. Any other mismatch would stay `API_BATCH_HASH_MISMATCH`.

## Finding: pool-01 membership can still be re-derived

Counts taken by the orchestrator with `pool/pool01_exposure.py` (counts only):

| | `origin/main` (published) | outgoing `main` |
|---|---|---|
| Tracked files holding at least one of the 10 values | 899 | 902 |
| Tracked files holding all 10 values | 115 (mostly Phase-4 Hadoop outputs) | 116 |
| Files naming pool-01 | **0** | 19 |
| Files naming pool-01 and also holding a value | 0 | 1 (the policy) |

**The 10 values are already public.** What a push would add is the **label**: the fact that these five pairs are pool-01, which is held out.

Redacting the values removes the explicit label. The pairs can still be re-derived:

- the sanitized policy keeps `pairs_derived_from`, the DOI-equality rule over the two tracked samples;
- four outgoing records, 80, 108, 110 and the 123 diff, describe that derivation;
- the five OpenAlex pilot records make up the whole tracked OpenAlex sample.

None of the three issued acquisition-order files (the acceptance records) describes the derivation.
