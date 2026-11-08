# 4K review 03 and addendum 3 (orchestrator; supersedes the cited parts of `04` and `05`)

## Review 03: code-reviewer, REQUEST_CHANGES (0 HIGH, 1 MEDIUM, 2 LOW; no HUMAN-STOP)

**Passed:**
- Question 1: the recommendation of K-3c (a) is framed properly.
- Question 3: the B-3 exclusion rule is correct.
- The round-2 findings B-1 to B-5 are fixed.

| # | Severity | Finding | Fixed in |
|---|---|---|---|
| 1 | MEDIUM | Ordinal tokens do not keep the replay exact. (a) A DOI token is not a valid DOI, so a CONFLICT disappears. Two raw forms of one DOI get separate ordinals and give a false CONFLICT. (b) A put-code token changes type from integer. (c) Removing another person's iD hides `OTHER_ORCID_ID` from the replay. (d) J03 and J04 compare DOIs **across** records, so ordinal tokens can group falsely | C-1 |
| 2 | LOW | Stale lines in `04`: :79, :91, :147 and :172 | C-2 |
| 3 | LOW | The HMAC key source for option (b) needs tightening | C-3 |

## C-1 (finding 1): the redaction tokens of `orcid-anchor-projection-v1`, final

This section replaces `05` B-2. A token keeps the **validity class and the type** of the value it replaces, and it can never collide with another record's token or with real data.

**Record ordinal.** `k` is the 1-based position of the record in the frozen cohort order. It is not derived from the iD.

**The tokens, by kind:**

| Kind | Real value | Token | Rule |
|---|---|---|---|
| A non-anchor DOI that normalizes | a valid DOI | **`10.0000/scholarchain-redacted-v1.r<k>.<n>`** | `n` is the ordinal of first appearance of the **normalized** value (`source-identifier-normalization-v1`) within record `k`. Raw variants of one DOI therefore share one token, and two different DOIs get two tokens |
| A non-anchor DOI that does not normalize | malformed | **`scholarchain-redacted-v1-malformed-r<k>-<n>`** | It fails normalization exactly as the real value did |
| put-code | an integer | **the integer `n`**, the ordinal within the record | It stays an integer |
| title, `source-name`, `assertion-origin-name`, URL | a string | `REDACTED-v1:<kind>:<n>` | Never parsed by J02 |
| another person's iD (`source-orcid` or `assertion-origin-orcid` other than the holder's) | a valid iD | **the fixed sentinel `0000-0000-0000-0001`** | Checksum-valid (mod 11-2 check digit 1). J02 derives `OTHER_ORCID_ID` exactly as from the real value. Generation **refuses** if the sentinel equals any cohort iD, holder iD or tracked-sample iD |

**Why redacted DOIs cannot match across records:**
- The redaction prefix `10.0000/scholarchain-redacted-v1.` is reserved.
- Generation **refuses** if any real input DOI already starts with it.
- The record ordinal `r<k>` makes tokens unique per record.

**The rule for J03 and J04.**
- Claims whose DOI carries the reserved prefix are **excluded from J03 and J04 and from every tracked join output.**
- They are counted in J02 only: as CONFLICT where they meet a second `self` DOI, and in the per-record totals.
- So J03 and J04 replay only on anchor DOIs, which are real and unredacted, and the cross-record grouping of `01` §3.4 is exact for them.
- Multi-iD groups among **non-anchor** DOIs are reported from the private run only, as counts. They are not replayable from Git, and the coverage section says so.

**The sidecar** records:
- the rule version;
- the private body SHA-256;
- the order;
- the UTC retrieval date;
- the reserved prefix;
- the sentinel.

There are no hashes, so the salt policy and short-hash collision text of `04` A-4 item 6 no longer applies.

## C-2 (finding 2): stale lines in `04`, superseded

| `04` line | Was | Now |
|---|---|---|
| :79, A-4 item 2 | "the iD under A-2 (a)" in the redacted kinds | Withdrawn. Under K-3c (a) the holder's raw iD is tracked. Under (b) it is an HMAC token. Under (c) nothing per-iD is tracked |
| :91, A-4 item 6 | the token salt policy and short-hash collision risk | Withdrawn. The sidecar is as in C-1 |
| :147, A-9 | the coverage unit "(token, anchor DOI)" | **(holder key, anchor DOI)**, where the holder key is the raw iD under (a), the HMAC token under (b), and none under (c), which gives aggregates only |
| :172, K-3f | "the residuals in `04` A-3" | "the residuals in `04` A-3 **plus `05` B-4**", which adds the read-side status and envelope for a locked record |

## C-3 (finding 3): the key for K-3c option (b)

**The real HMAC key** comes only from **AWS Secrets Manager or an approved, non-committed local secret.**
- An approved placeholder such as `.env.example` names the variable for tests only and never holds the real key.
- The key is never logged, printed or written to a tracked file, a digest or a report.
- Test runs that lack the key skip the join tests and report them as skipped. They do not report the tests as passed.

## Consolidated decision text (replaces every earlier version: `01` §6 DEC-3, `04`, `05`)

> **DEC-3 (K-3).** I decide DEC-3 for a bounded ORCID works batch:
> - **K-3a (route and size):** the anonymous ORCID v3.0 public works-summary route, under an extension of D-5a, for the cohort chosen in K-3e. For this batch it supersedes:
>   - the DEC-3 "at most two iDs" scoped choice;
>   - the H-OR-1 ceiling;
>   - the D-6 2 MiB cap, which becomes N × 1 MiB;
>   - the pilot batch kind.
>
>   A 401 or 403 stops the batch. The registered `/read-public` route then needs my separate decision.
> - **K-3b (processing purpose):** D-5b is extended to J02 normalization into `orcid-work-claim-v1` and exact-DOI integration through J03 and J04. No identity claim.
> - **K-3c (retention and Git):** raw bodies stay private until [date] or slice acceptance, whichever is earlier, with the notice trigger. Choose one:
>   - **(a)** an explicit reversal of the 4I no-raw-iD rule for this batch only. Git holds the `orcid-anchor-projection-v1` fixture (anchor-DOI groups, the C-1 tokens, the other-iD sentinel), the normalized anchor claims and the coverage tables, with raw holder iDs;
>   - or **(b)** HMAC tokens keyed as in C-3, with J02 replayable from Git;
>   - or **(c)** aggregate tables only.
>
>   D-8 continues to govern the 4I batch.
> - **K-3d (endpoints):** works summary only. G2-R stays OPEN, and affiliations are out of scope.
> - **K-3e (pilot iDs):** choose one:
>   - **(i)** exclude them by the `05` B-3 rule (N = 12);
>   - or (ii) include them with their rows private (N = 14);
>   - or (iii) include them in Git, which needs my explicit ruling that D-8 does not cover the new batch's results for those iDs.
> - **K-3f (official reads):** only the residuals in `04` A-3 plus `05` B-4, verbatim with URL, date and reader. Agent network access needs my explicit authorization.

**The orchestrator recommends K-3c (a) and K-3e (i).**

**The alternative remains the OpenCitations DEC-1 amendment** (`01` §6, with `04` A-7).
