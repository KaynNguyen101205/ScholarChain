# Record 828: entity-resolution-engineer 5A-ER-RB1RB3-D3 (order 825): COMPLETE. Both DRAFTs revised to D3

This record was stored by the orchestrator. The report is condensed here. The orchestrator checked the two D3 hashes, the line counts, and three of the accepted policy hashes itself. No code, sbt run or commit took place.

| File | D3 SHA-256 | Lines |
|---|---|---|
| `modules/entity-resolution/policy/exact-identifier-v2.md` | `741c8e502244d59c62d7efa822bf58d041ed6ba9f405603b63a4d2f511b22354` | 538 |
| `modules/entity-resolution/policy/candidate-features-v3.md` | `0fd47ff5a6c707bd447edf0645de6e002033df6b499a8bd36ce66c1c2ae71a3f` | 505 |

The owner reversed the D3 edits in memory and got back the exact D2 hashes, which shows that nothing else in either file changed.

## Disposition of review 824

| Finding | Resolution in D3 |
|---|---|
| F1 | The K1 fixed-point test runs in each new namespace's dedicated context. In a `-v2` record, a `doi` key with a routed prefix (`10.48550/arxiv.`, `10.5281/zenodo.`) fails K1. New vectors: FP1–FP4 pass, FP5 and FP6 are refused. |
| F2 | Router step 1 runs only when v1 `normalize(doi, u)` is `Some(d)`. The dedicated DOI fields (OpenAlex `doi`/`ids.doi`, Crossref `DOI`) are offered to step 1 only. A value step 1 does not take produces no observation and counts `NOT_NORMALIZED_DOI`, as in v1. §4 gives the complete outcome set for each input. New vectors: R14–R18. |
| F3 | `openalex-slice-v3` is one shared proposal that reads both `locations[k].*_url` and `referenced_works`. If only one DRAFT has been accepted when the slice is written, the other DRAFT moves to `-v4`. |
| F4 | CF3 §11 item 6 names every side-codec dispatch point in `MatchCandidates.scala` and states that changing any of them is wiring, so adoption only. |
| I1 | OQ-EI-3 checks against each host's own documentation. Path literals are case-sensitive. Reserved first segments are matched case-insensitively. New vectors: A36, A37, G35–G37. |
| I2 | The reachable overflow is a 512-unit `http://gitlab.com/…` URL, which becomes 513 units under the `https` upgrade and is refused (new vector G34). G28 is marked as a unit-test input only. |
| I3 | CF3 §2.3 cosmetics fixed. |

## Counts and effect on order 826

**EI-v2 vectors.** There are 113, up from 96: A 37, R 18, S 15, G 37, FP 6. No D2 vector changed.

**CF3.** No vector, definition, status rule or invariant changed. §9 is byte-identical to D2, so order 826, which implements CF3 D2, is not affected.

## New semantics flagged for re-review

The owner flags these:
- FP6, a K1 rule for `doi` keys that applies only in `-v2` records;
- case-insensitive matching of reserved first segments on GitLab and Bitbucket, which could refuse a real owner name (OQ-EI-3 covers checking it);
- case-sensitive path literals;
- slice naming that now depends on the order in which the two DRAFTs are accepted.

R-EI-1 still stands: no real data exercises any of the new namespaces.

## Open human decisions

The human decisions are unchanged: OQ-EI-1, -2 and -5. Next gate: code-reviewer re-review of D3 (order 829).
