# 4K review 02 and addendum 2 (orchestrator; supersedes the cited parts of `04`)

## Review 02: code-reviewer, REQUEST_CHANGES (0 HIGH, 2 MEDIUM, 3 LOW; no HUMAN-STOP)

**What the reviewer confirmed:**
- All 11 round-1 findings are addressed.
- The HUMAN-STOP is resolved. Under K-3e (i), D-8 is untouched and no pilot outcome leaks. Gating option (iii) on an explicit D-8 ruling inside the DEC-3 package is acceptable.
- The N = 12 arithmetic is verified: T1 1, T2 1, T3 10, T3-B 5. The T2 iD is not a pilot iD.
- A-3, A-5, A-7, A-8, A-9, A-10 and A-11 match their sources. The saturation and allowance-0 rules are sound.

| # | Severity | Finding | Fixed in |
|---|---|---|---|
| 1 | MEDIUM | A-2 (a)'s unsalted `orcid-sha256` tokens can be linked back to raw iDs from tracked samples, so (a) does not de-identify | B-1 |
| 2 | MEDIUM | A-4's unsalted redaction hashes can be reversed by guessing (put-codes, titles and names in HEAD, candidate DOIs). They also contradict A-5 on another person's iD | B-2 |
| 3 | LOW | K-3e (i) does not define how the two excluded iDs are identified | B-3 |
| 4 | LOW | `DigestingStream` does not override `mark` or `reset`. A-3 omits the read-side status for a locked record | B-4 |
| 5 | LOW | Truncating the integer epoch-ms timestamp to a date string would break the schema shape | B-5 |

## B-1 (finding 1): what iD tokens can and cannot protect

**The fact.** Every cohort iD is a raw iD in tracked HEAD samples. An unsalted hash of an iD can therefore be linked back to it by anyone. Tracking per-iD results keyed by such a token is, **for inference, the same as tracking the raw iD.**

**The real decision.** It is **whether new-batch per-iD listing results may enter Git at all.** The token format is secondary. A-2's options are replaced:

| Option | What Git holds | Replayable by a reviewer from Git alone | 4I no-raw-iD rule |
|---|---|---|---|
| **(a) Explicit reversal, anchor-scoped. Recommended for minimum replayability** | The `orcid-anchor-projection-v1` fixture and the normalized anchor claims, with raw iDs. Only anchor-DOI groups, under the redaction of B-2 | **Yes:** J02, J03 and J04 replay on tracked bytes | **Reversed for the new batch**, stated as such |
| (b) Keyed tokens with a private key | Tokens computed as HMAC-SHA-256 with a key held outside Git (an approved local placeholder or AWS Secrets Manager). Nothing in Git links a token to an iD | J02 replays. **The J03 and J04 joins with DBLP assertions do not**, because they need the key. The join tests run only where the key is present, and Git holds only their result digests | Kept |
| (c) No per-iD data in Git | Aggregate coverage tables only. The replay fixture stays private for the retention period | **No.** The normalizer is reviewable only by the key holder during retention | Kept |

**The orchestrator's recommendation is (a).** The order asks for the *minimum replayable evidence*, and only (a) keeps it replayable from Git. The human should choose (b) or (c) if keeping the 4I rule outweighs replayability.

The unsalted `orcid-sha256` token of A-2 (a) is **withdrawn**, because it gave the appearance of protection without the substance.

## B-2 (finding 2): redaction by ordinal, not by hash

A-4 item 2's token is replaced by **`REDACTED-v1:<kind>:<n>`**, where `n` is the 1-based ordinal of first appearance of that distinct value **within one record**, in document order.
- Distinct values stay distinct, and equal values stay equal, within a record. That is all that CONFLICT detection and de-duplication need, so the replay stays exact.
- Nothing in the token depends on the value, so it cannot be reversed by guessing.
- Values are **not** comparable across records. No J02 to J04 rule compares redacted values across records.

**Another person's iD** (`source-orcid` or `assertion-origin-orcid` other than the holder's) is **removed, with its kind kept**. Only `sourceKind` and `assertionOriginKind` = `OTHER_ORCID_ID` survive, which matches A-5. The element is left empty only where the schema requires its presence.

## B-3 (finding 3): how 4K-C identifies the excluded pilot iDs

1. Apply the 4I slot rules (`next-slice-4i/03` §3 rule 5) to the recomputed eligible set: slot A is the lowest full SHA-256 in T1, and slot B is the lowest full SHA-256 in T3-B.
2. Check that the ordered pair (slot A, slot B) hashes to the frozen D-10 cohort digest `bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe` (`phase-4i/11` D-10; manifest `works_pilot.batch`). Use the 4I cohort serialization exactly.
3. **Refuse, with no request sent,** on any mismatch.
4. Exclude those two. The remaining 12 are the cohort, and only their ordered list's SHA-256 is frozen in the new order.

This uses only data already in HEAD.

## B-4 (finding 4): stream overrides, and the locked-record residual

- **The wrapper** must **override explicitly**:
  - `skip`, which throws;
  - `markSupported`, which returns false;
  - `mark`, which does nothing;
  - `reset`, which throws.

  A-6's "as `DigestingStream` does" is withdrawn: `DigestingStream` overrides only `skip` and `markSupported`. A test covers each override.
- **A-3's residual reads gain** "the read-side status and envelope for a locked record", which `phase-4i/03` §Q2 lists as unresolved.

## B-5 (finding 5): timestamps keep their type

A-4 item 4 is replaced. Each epoch-millisecond `value` is truncated to the **epoch milliseconds of that UTC day's midnight**. It stays an integer, so the projection stays schema-shaped.

## The decision text, K-3c revised (replaces `04`'s K-3c line)

> - **K-3c (retention and Git):**
>   - The raw bodies stay private until [date] or slice acceptance, whichever is earlier, with the notice trigger.
>   - Tracked, under **(a): an explicit reversal of the 4I no-raw-iD rule for this batch only.** Git holds the `orcid-anchor-projection-v1` replay fixture (anchor-DOI groups only, ordinal redaction, other people's iDs removed), the normalized anchor claims and the coverage tables, with raw iDs.
>   - [or (b): HMAC tokens with a private key; Git holds J02 replay only.]
>   - [or (c): aggregate tables only.]
>   - D-8 continues to govern the 4I batch.

The other DEC-3 lines in `04` stand. K-3e (i) now uses the identification rule in B-3.
