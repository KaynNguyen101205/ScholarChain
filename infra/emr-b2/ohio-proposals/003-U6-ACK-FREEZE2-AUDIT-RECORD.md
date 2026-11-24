# Record 003: U-6 audit record, P12 review of the ACK verifier freeze-2 (DRAFT for the audit trail)

Status: a written record of a read-only review that was previously reported only in chat. It is not a new review, adds no new evidence, and grants no permission. It has no human approval.

## Reviewed object

- ACK verifier freeze-2: `/home/namkhanh/ScholarChain-p13-evidence/2026-11-20-ack-verifier/freeze-2/`
- `MANIFEST.sha256`: `ab2001e06a9742e3a89992eef1e51eaadcc69824a431a26c5d730ae0ef228f37` (66 members; `sha256sum -c` reported no non-OK line)
- `scripts/emr-b2/ack/verify_ack.py`: `de537cc305149c9d2b774f0a0940df0fca50f052d2737a6e44b854b5454e7674`
- `scripts/emr-b2/ack/README.md`: `ec41f0f5819684931859659e640c881b8a74a6f5b41c06bdb4535eab09500a94`

## P12 pins the review was made against (accepted east-1 bootstrap candidate, review-2)

- `variables.tf.json`: `b44fb8d05cd537a8d22a023be82ffdd46fdec1b400b6c6b7bb8839affc4c46fe`
- `locals.tf.json`: `816b53b1711aa591b7f492359a160b4267a48b1210fed3001d57412e2f4dc86d`
- `watchdog.tf.json`: `6256fd7b285b3d282325de3b6c80d90ef4077350d70a0642aa05c1233ec9a66f`

These are the accepted east-1 pins. They are not the Ohio successor's files (the Ohio candidate's `variables.tf.json` and `locals.tf.json` differ).

## What was checked (read-only; by reading and `grep`, no test or Terraform run)

1. The 13-field `attempt_acknowledgement` in `variables.tf.json` is consumed unchanged: `ACK_FIELDS` has the same 13 names, and the verifier requires exactly those keys with non-empty strings.
2. The verifier's bindings are a superset of the P12 binding check (`locals.tf.json` `ATTEMPT_ACKNOWLEDGEMENT_BINDING_MISMATCH`): attempt, account, Region, intent key, version and SHA, `watchdog_code_sha256` against the artifact, `schedule_name`, the receipt key shape and a non-empty, non-`"null"` receipt version ID.
3. `EVENT_KEYS` equals the 11 keys of `local.watchdog_event`.
4. The G-ACK gap classifications are consistent with what was read: G-ACK-2 partial offline, G-ACK-1 and G-ACK-6 partial, G-ACK-8 operator evidence only. Operator evidence is reported as `SUPPLIED_UNAUTHENTICATED` and never closes a gap, and `createPermission` is always false.
5. No conflict was found with a later P12 `receipt_sha256` or `receipt_result` option. Adding those fields would need a versioned verifier because the key set is exact.

## Verdict recorded

Accepted as a local verifier whose output is never authorization. No required change.

## Not verified

- The tests, fixtures, the rulings record 009 and the evidence-binding code paths were not read. The verifier's 1,101 lines were not read in full.
- The 40/40 suite, 59/59 mutants and 115/43 watchdog results are P13's, not run by P12.
- A possible reading difference in the `latestCreateUtc` rule at `verify_ack.py` lines 771 and 775 (the stated reasons read the other way round from the rule as described) was flagged for P13 to check, not called a defect.
- Real S3 versioning, `timecmp` behavior with microsecond fractions, EMR behavior and the deployed code identity (G-ACK-8) are unverified, and no AWS or Terraform ran.

## Open items carried from the watchdog review

F1 (whole-second `t0_utc`) and F9 (create-only watchdog receipts) were repaired in the Ohio candidate only, not in the accepted east-1 candidate. F4 (receipt readback permission) and F5 (the root tag reaching the cluster) remain open or unverified.
