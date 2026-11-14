# Keyed redaction of the venue-year policy exclusions

Work order 5A-DS-REDACT (record 877), human order 876 item 1, review 907 findings A-1 and A-4. This note records what the
redaction is, who holds its key, and what it does and does not hide. It contains no raw DBLP key, OpenAlex work ID or key byte.

## What was redacted

`sampling-policy/openalex-venue-year-v1.json` held five held-out pool-01 work pairs in `exclusions.pool_01_work_pairs`, ten
raw strings. Each was replaced in place by `"hmac-sha256:" + HMAC-SHA256(K, UTF-8 bytes of the value)` in lowercase hex. No
other byte changed.

| Item | Value |
|---|---|
| Original policy SHA-256 (still pinned by the manifest and the issued orders) | `1c010d5caea3e2e41fbd445b051771981316bfdd46d136226c54139c9ead9ef8` |
| Original Git blob | `c19394440c72addb3c5e390d676bd9f7e2821534` |
| Sanitized policy SHA-256 | `a2e0a470694745c7b22587d892598a4a2d5fa7c1dfe1ea17602fa86363d76fcf` |
| Attestation `sampling-policy/openalex-venue-year-v1.redaction.json` SHA-256 | `0a26917c5b2eace7b2d0b4e28038c66f05f9cce73348285721c2b5d065decb94` |
| Key fingerprint, `HMAC-SHA256(K, "scholarchain-venue-year-v1-key-id")` | `75aedc03c7fa676f72385f1e0d59a6d47adae703a6c03ff172616fc353c98ca1` |

The tool is `scripts/redact_venue_year_exclusions.py` (`redact`, `verify`, `equivalence`, `enumeration`). It prints counts and
digests only.

## How consumers accept it

The manifest and the issued orders still pin the original SHA-256. `validate_manifest.py` and the venue-year capture gate
accept the sanitized file only through `attested_redaction()` in the redaction script. It requires all of the following:

- the policy's SHA-256 equals the reviewed sanitized value above;
- the attestation's SHA-256 equals the reviewed attestation value above (`REVIEWED_REDACTIONS`, review 907 A-1), so an
  attestation cannot vouch for an edited policy;
- the attestation is well formed, names this policy, records the pinned original, and every redacted pointer holds a digest.

The validator prints each acceptance as a `NOTE ... INFO` line. It is never silent and never changes the exit code. Any other
difference stays `API_BATCH_HASH_MISMATCH`, and the capture gate refuses it.

## Key custody (review 907 A-4)

- **One copy.** The key `K` (32 random bytes) exists in one private file outside Git, written by the orchestrator under human
  order 876 (`hmacKeyHex` member, owner-only mode 0600). Its SHA-256 is the attestation's `privateInputSha256`.
- **Nothing else holds it.** Git, logs, reports and this note hold only the fingerprint and that file hash. Neither reveals the key.
- **No backup is recorded.** No record states that a backup exists, where it is, or who may read it.
- **A human decides custody.** That covers retention, backup, access, rotation and destruction. Losing the file loses the
  ability to run `verify`, `equivalence` and the keyed checks below. It does not affect the validator or the capture gate, which
  need no key.

## Applying the exclusion rule downstream

The policy's `exclusions.rule` excludes any new pair equal to a pool-01 work pair. With the sanitized policy, a consumer can
no longer compare raw IDs against the policy. It has two ways to apply the rule:

1. **With the key.** Digest each candidate's DBLP key and OpenAlex work ID with `K`, then compare the digests with the policy's
   digest pairs. `equivalence` shows this selects exactly the records that raw-ID matching selects: on the b2 records, 2 by raw
   ID, 2 by digest and 0 disagreements.
2. **Without the key.** Re-derive the five pairs as `exclusions.pairs_derived_from` states: DOI equality between the two
   tracked samples. `equivalence` shows this yields exactly the redacted five.

## What it does not hide

- The redaction removes the plaintext list from the policy file. It does not make pool-01 membership secret.
- The two tracked samples, together with `pairs_derived_from`, re-derive the five pairs without the key.
- A candidate set of original bytes can be confirmed against the published original SHA-256 or Git blob. With five pairs,
  there are at most 5! = 120 pair orders to try (review 907 C-1).
- Plain SHA-256 digests would be worse still: `enumeration` recovered all 10 values from the local samples and cache that
  way, and 0 without the key under the keyed construction.
- Whether to publish on that basis is a human decision (record 909).
