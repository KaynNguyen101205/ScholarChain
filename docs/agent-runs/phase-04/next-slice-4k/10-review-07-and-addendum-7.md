# 4K review 07 and addendum 7 (orchestrator; option (c) batch accounting)

## Review 07: code-reviewer, REQUEST_CHANGES (0 HIGH, 1 MEDIUM, 0 LOW; no HUMAN-STOP)

**Closed:** both round-6 findings, by F-1 and F-2. The recommended K-3c (a) with K-3e (i) path is unaffected, and so is work order 4K-0.

**Finding (MEDIUM).** Under (c), the pooled batch accounting can still reveal one person's record status:
- requests run with concurrency 1 and stop on the first failure;
- they go out in the public SHA-256 cohort order, which anyone can recompute from HEAD;
- so "stopped 1, skipped s", or "retrieved = attempted − 1", pinpoints the iD that caused the stop.

## G-1: batch accounting under option (c)

Under (c), Git holds batch accounting **only as a completion flag**:
- `BATCH_COMPLETE` means all N attempted and none stopped.
- `BATCH_NOT_COMPLETE` means anything else.
- **Neither the attempted, stopped or skipped counts, nor the stop position or the stop reason, are published.**

**If the batch is NOT_COMPLETE:**
- **No retrieval-dependent count is published under (c).** The retrieved set would be a prefix of the public order, so every J02-J04 count is suppressed, and only the funnel inventory from HEAD remains.
- The human receives the full accounting privately, as in 4I.

**If the batch is COMPLETE:**
- every retrieved record covers all N, so no position is revealed;
- the pooled counts of `09` F-1 are published under the minimum-cell rule;
- the capped-record count (TRACKED_CAP_EXCLUDED) is treated as a pooled cell under the same rule.

**The minimum-cell rule of `09` F-1 now applies explicitly to every published count under (c),** batch accounting included. No published cell may allow a position to be derived.

**Under (a),** the full accounting identity is tracked, as in `01` §3.2, because (a) is the stated reversal.

## The K-3c line, final (replaces `09`'s K-3c line)

> - **K-3c (retention and Git):** raw bodies stay private until [date] or slice acceptance, whichever is earlier, with the notice trigger. Choose one:
>   - **(a)** an explicit reversal of the 4I no-raw-iD rule for this batch only. Git holds:
>     - the `orcid-anchor-projection-v1` fixture;
>     - the normalized anchor claims;
>     - the full batch accounting;
>     - the per-tier and per-work coverage tables;
>     - the private equivalence check's result and digest.
>
>     All of these carry raw holder iDs.
>   - or **(c)** the funnel inventory, a completion flag, and, only for a complete batch, pooled counts under the minimum-cell rule (`09` F-1, `10` G-1). The fixture, the claims and the accounting stay private.
>
>   D-8 continues to govern the 4I batch.

The governing decision text is `06`'s consolidated DEC-3 text with this K-3c line.
