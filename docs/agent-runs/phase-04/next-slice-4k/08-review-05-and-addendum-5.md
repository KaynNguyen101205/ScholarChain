# 4K review 05 and addendum 5 (orchestrator; supersedes the K-3c (b) parts of `05`, `06` and `07`)

## Review 05: code-reviewer, REQUEST_CHANGES (0 HIGH, 1 MEDIUM, 0 LOW; no HUMAN-STOP)

**What the reviewer closed.** Round-4 findings 1, 3 and 4 are closed by D-1, D-3 and D-4. **The recommended path, K-3c (a) with K-3e (i), is clean.** No other contradiction remains across `01`, `02` and `04` to `07`.

**The remaining finding, MEDIUM.** Option (b) can be re-identified through the record ordinal.
- `k` follows the public SHA-256 cohort order.
- That order can be recomputed from HEAD.
- So the synthetic holder iD, the `/{holder}/work/{n}` paths and the `r<k>` tokens all map back to raw iDs.
- The step that maps a projection record to its HMAC token was also left unspecified.

## E-1: option (b) is withdrawn

Option (b) cannot be made both replayable and unlinkable here without extra keyed machinery: a keyed record order, a keyed mapping table and keyed join steps. That would add complexity to the shortest path for a choice the orchestrator does not recommend. **K-3c (b) is withdrawn**, and these texts no longer apply:
- `05` B-1 row (b);
- `06` C-3 (the HMAC key rule);
- the K-3c (b) line of the consolidated text in `06`;
- `07` D-2.

**What the remaining options mean:**

| Option | Git holds | Replayable from Git | The 4I no-raw-iD rule |
|---|---|---|---|
| **(a), recommended** | the `orcid-anchor-projection-v1` fixture, the normalized anchor claims and the coverage tables, with raw holder iDs | yes: J02, J03 and J04 | **reversed for this batch only**, stated explicitly |
| (c) | aggregate coverage tables only | **no.** The replay fixture stays private for the retention period, and review depends on the private copy | kept |

**If the human wants the 4I rule kept, the honest choice is (c).** Under (c), anyone outside the private copy loses replayability.

The record ordinal `k` stays as `06` C-1 defines it. Under (a) the iDs are raw anyway, and under (c) no per-record data is tracked.

## The K-3c line, final (replaces the K-3c line of `06`'s consolidated DEC-3 text)

> - **K-3c (retention and Git):** raw bodies stay private until [date] or slice acceptance, whichever is earlier, with the notice trigger. Choose one:
>   - **(a)** an explicit reversal of the 4I no-raw-iD rule for this batch only. Git holds the `orcid-anchor-projection-v1` fixture (anchor-DOI groups, the `06` C-1 and `07` D-3 tokens, the other-iD sentinel), the normalized anchor claims (`07` D-1) and the coverage tables, with raw holder iDs, plus the private equivalence check's result and digest;
>   - or **(c)** aggregate coverage tables only, with the fixture kept private.
>
>   D-8 continues to govern the 4I batch.

Every other line of `06`'s consolidated DEC-3 text stands.
