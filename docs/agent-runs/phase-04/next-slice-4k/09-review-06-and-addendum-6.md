# 4K review 06 and addendum 6 (orchestrator; defines K-3c (c) and completes the retirement of option (b))

## Review 06: code-reviewer, REQUEST_CHANGES (0 HIGH, 1 MEDIUM, 1 LOW; no HUMAN-STOP)

**Closed by E-1:** the round-5 finding. The recommended K-3c (a) with K-3e (i) path is consistent, and work order 4K-0 is unaffected.

**Findings:**
1. **MEDIUM.** Option (c) is said to keep the 4I rule, but its coverage tables include per-tier and per-work rows. Under K-3e (i), T1 and T2 have one member each, so those rows are individual results. A pooled 0 of n or n of n also reveals every member.
2. **LOW.** The option-(b) references at `06` :57 and :59 and `07` :48 and :50 are not in E-1's retired list.

## F-1 (finding 1): exactly what option (c) tracks

**Allowed in Git under (c):**
- **Funnel inventory counts** taken from tracked HEAD samples only: 29 works → assertions → 57 distinct iDs → exclusions by reason → 14 eligible → N selected. These are computed from public tracked data, before any request, and reveal no retrieval result.
- **Batch accounting:** attempted, OK, capped, stopped and skipped, **pooled over all N**.
- **J02, J03 and J04 results, pooled over all retrieved records only:**
  - records retrieved;
  - work summaries normalized;
  - claims with a DOI;
  - CONFLICT claims;
  - refused records;
  - anchor DOIs listed.

  Each is subject to the minimum-cell rule.

**The minimum-cell rule:**
- A pooled cell is published only if it is drawn from **at least 5 iDs.**
- A pooled cell is suppressed if its value is **0 of n or n of n**, because either would reveal every member.
- A suppressed cell is shown as `SUPPRESSED (minimum-cell rule v1)`.
- No complementary cell may allow a suppressed value to be derived.

**Not allowed in Git under (c):**
- per-tier rows;
- per-work or per-DOI rows;
- per-record rows or ordinals;
- the replay fixture;
- the normalized claims;
- any table from which a single iD's result can be derived.

**Statement for the human.** (c) keeps the 4I no-raw-iD and no-per-iD-result rule. It does so at the cost of replayability and per-tier detail.

**Under (a),** the per-tier and per-work tables of `01` §3.6, as amended by `04` A-9, remain allowed, because (a) is the stated reversal.

## F-2 (finding 2): retired option-(b) references, completed

The following are also retired with option (b):
- `06` C-2 rows at :57 ("under (b) it is an HMAC token") and :59 ("the HMAC token under (b)");
- `07` D-3 rows at :48 and :50 ("the D-2 synthetic iD under (b)").

**The coverage unit under (a)** is (raw holder iD, anchor DOI). Under (c), there is no per-iD unit.

## The K-3c line, final (replaces `08`'s K-3c line)

> - **K-3c (retention and Git):** raw bodies stay private until [date] or slice acceptance, whichever is earlier, with the notice trigger. Choose one:
>   - **(a)** an explicit reversal of the 4I no-raw-iD rule for this batch only. Git holds the `orcid-anchor-projection-v1` fixture, the normalized anchor claims, the per-tier and per-work coverage tables, and the private equivalence check's result and digest, with raw holder iDs;
>   - or **(c)** funnel and pooled counts only, under the minimum-cell rule of `09` F-1, with the fixture and claims kept private and no per-tier or per-work rows.
>
>   D-8 continues to govern the 4I batch.

The governing decision text is `06`'s consolidated DEC-3 text with this K-3c line.
