# Record 909: orchestrator decisions under human order 876 (A-2 of review 907), and the concealment finding

## Decision 1: the pinned consumers may be edited (answers review 907 A-2)

Human order 876 item 1 says: "update the consumer and tests wherever necessary". The orchestrator read this as authorizing changes to two consumers:

- `datasets/scripts/validate_manifest.py`
- `datasets/scripts/capture_openalex_venue_year.py`

Each change is limited to accepting the attested redaction of the venue-year policy. The orchestrator gave this decision to dataset-engineer by message during order 877, when it relayed record 896. That superseded the "do not edit" in order 877 for the policy pin only.

Basis:

- The pins recorded for these two scripts, in the b2 records and in `tests/datasets`, are historical evidence of the code that executed b1 and b2. They are not a ban on later maintenance.
- The executed blobs stay byte-identical in the sanitized history, because only the policy blob was substituted: capture `5dd1d6ca…` and validator `b75fdd0f…`.
- The tests now check the executed identity against those blobs (record 905).

## Finding 2: the publication candidate does not conceal pool-01 membership (answers review 907 C-1)

Four observations:

1. All 10 values are already on `origin/main`. Record 896 counted them: 899 tracked files there hold at least one value, and 115 hold all ten. No file on `origin/main` labels them as pool-01.
2. A reader can re-derive the five pairs with no key. The sanitized policy's `pairs_derived_from` and four outgoing records (80, 108, 110 and the 123 diff) give the rule. The two tracked samples are on `origin/main`. Record 896's equivalence run shows that the rule yields exactly the redacted five.
3. The original policy SHA-256 `1c010d5c…` is pinned in about 40 tracked records and in the issued acquisition orders. The human requires those acceptance records to keep their published bytes. The original git blob ID `c19394440c72…` is published in the attestation and in the sanitization README, which the provenance check (reproducing the original commit IDs) needs. Either value lets a reader confirm a guessed reconstruction of the original file. At most 5! = 120 pair orders need trying.
4. Hiding the original blob ID would remove the commit-ID provenance check. Removing the derivation text would mean rewriting four more records. Neither change hides the pinned SHA-256 in the acceptance records, whose bytes must not change.

**Conclusion:** the keyed redaction removes the explicit plaintext pool-01 list from the outgoing history and from the audit finding. It cannot make membership unrecoverable while the acceptance records keep their published bytes. The human must decide whether to publish on that basis. The return reports this as the decision that blocks publication.
