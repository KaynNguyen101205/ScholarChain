# PHASE-06-LOCAL-PREP-01 — independently derived expected values (orchestrator)

**SYNTHETIC FIXTURE EVIDENCE. Never real researcher evidence.** Derived 2026-11-12 by the orchestrator with a standalone pure-Python oracle that uses no repository code and no Spark: `oracle/oracle.py` (SHA-256 `670b0786dccd2fefb9a95dafbf59bb103fccbd0582f9f55fcdba0ad978868acc`), output `oracle/oracle.out.json` (SHA-256 `be00cbeb241eb2b55ce413d427e1dfc0c0ca752549a5148446fb450bf8b58174`). The command was `python3 -I oracle.py > oracle.out.json`, exit 0. These are acceptance expectations for the implementation. They are not results of it.

## Rules the oracle applies

- **Canonical team.** The team of a work is its set of distinct canonical researchers after mapping (`E_alias_1 → E`, `E_alias_2 → E`; fixture-only mapping). Team size = |team|. Number of coauthors on a work = team size − 1.
- **Pairs.** Every unordered pair of distinct team members, in canonical order a < b. No self-pairs. Weight = number of distinct works.
- **Window.** Closed interval [start, end] on the work year. A work with no year is in no window.
- **Node inclusion rule.** Researcher r is a node of window w iff r has ≥ 1 canonical authorship on a work in w. A researcher with only solo works is a node with degree 0.
- **Metrics** (README L70–77). P = works; C = distinct neighbors; T = Σ coauthors per work; A = T/P (0 when T = 0); M = max coauthors on one work, with **every** tied work listed; W = Σ incident edge weights.
- **Coreness.** Standard k-core by peeling, unweighted and on distinct neighbors.
- **Path status.** `REACHABLE` (BFS with min-ID parent tie-break), `UNREACHABLE` (both endpoints are nodes, in different components), `MISSING_RESEARCHER` (an endpoint is not a node of the window). The implementation's status names may differ (spark-engineer proposes FOUND / DIFFERENT_COMPONENT / ENDPOINT_NOT_IN_WINDOW), but the three cases must stay distinct.
- **Supplied-partition bridge metrics** use the reference partition {A,B,C}, {D,E,F}, {G}, **as supplied, not discovered**, in every window. Participation = 1 − Σ_s (k_s/k)², unweighted, own community included. Oracle isolate convention: 0. spark-engineer's design uses null with status ISOLATE. Either is acceptable if it is stated; the acceptance test must assert the stated convention.

## Combined window 2020–2021: the order's expectations are CONFIRMED

Every value in the order matches. There are no corrections.

| r | P | C | T | A | M | M works | W | coreness | cross-deg | ext. comms | participation |
|---|---|---|---|---|---|---|---|---|---|---|---|
| A | 2 | 2 | 3 | 3/2 | 2 | w1 | 3 | 2 | 0 | 0 | 0 |
| B | 2 | 2 | 3 | 3/2 | 2 | w1 | 3 | 2 | 0 | 0 | 0 |
| C | 2 | 3 | 3 | 3/2 | 2 | w1 | 3 | 2 | 1 | 1 | 4/9 |
| D | 3 | 3 | 4 | 4/3 | 2 | w2 | 4 | 2 | 1 | 1 | 4/9 |
| E | 2 | 2 | 3 | 3/2 | 2 | w2 | 3 | 2 | 0 | 0 | 0 |
| F | 1 | 2 | 2 | 2 | 2 | w2 | 2 | 2 | 0 | 0 | 0 |
| G | 1 | 0 | 0 | 0 | 0 | w6 | 0 | 0 | 0 | 0 | isolate |

Max team size (authors) is M + 1. Examples: A 3 on w1; G 1 on w6.

Edges (weight, first, last, works): A–B (2, 2020, 2021, w1 w4); A–C (1, 2020, 2020, w1); B–C (1, 2020, 2020, w1); C–D (1, 2021, 2021, w3); D–E (2, 2020, 2021, w2 w5); D–F (1, 2020, 2020, w2); E–F (1, 2020, 2020, w2).

Graph totals:
- 7 nodes, 7 edges, total weight 9.
- Σ C = 14 = 2 × 7 edges, and Σ W = 18 = 2 × 9 weight.
- Components {A..F} (6) and {G} (1). Largest fraction 6/7, one singleton.

Paths:
- A→F is REACHABLE in 3 hops, A–C–D–F, with evidence [w1], [w3], [w2]. The shortest path is unique.
- A→G is UNREACHABLE.

**w5 check:** its three mentions give two distinct researchers. D–E is counted once for w5 and the E–E self-pair is dropped. T_D gets 1 from w5, not 2.

## 2020-only window [2020, 2020]

Works w1 and w2. 6 nodes: A, B, C, D, E, F; G is not a node.

- Edges: A–B, A–C, B–C, D–E, D–F, E–F, each weight 1 with first = last = 2020. 6 edges, total weight 6. Σ C = 12, Σ W = 12.
- Every node: P 1, C 2, T 2, A 2, M 2 (A, B, C from w1; D, E, F from w2), W 2, coreness 2.
- Components {A,B,C} and {D,E,F}, sizes 3 and 3. **They tie for largest**: largest fraction 3/6 = 1/2, 0 singletons. A tie-aware report must not name one of them "the" largest without stating the tie.
- Paths: A→F is UNREACHABLE. A→G is MISSING_RESEARCHER (G has no 2020 work).
- Supplied-partition bridges: every cross-degree is 0, and every participation is 0. C–D does not exist in 2020.

## 2021-only window [2021, 2021]

Works w3, w4, w5 and w6. 6 nodes: A, B, C, D, E, G; F is not a node.

- Edges: A–B (w4), C–D (w3), D–E (w5), each weight 1 with first = last = 2021. 3 edges, total weight 3. Σ C = 6, Σ W = 6.

| r | P | C | T | A | M | M works | W | coreness |
|---|---|---|---|---|---|---|---|---|
| A | 1 | 1 | 1 | 1 | 1 | w4 | 1 | 1 |
| B | 1 | 1 | 1 | 1 | 1 | w4 | 1 | 1 |
| C | 1 | 1 | 1 | 1 | 1 | w3 | 1 | 1 |
| D | 2 | 2 | 2 | 1 | 1 | **w3, w5 (tie)** | 2 | 1 |
| E | 1 | 1 | 1 | 1 | 1 | w5 | 1 | 1 |
| G | 1 | 0 | 0 | 0 | 0 | w6 | 0 | 0 |

- Components {C,D,E} (3), {A,B} (2) and {G} (1). Largest fraction 3/6 = 1/2, one singleton.
- Paths: A→F is MISSING_RESEARCHER (F has no 2021 work), **not** unreachable. A→G is UNREACHABLE. A→C is UNREACHABLE.
- Supplied-partition bridges: C has cross-degree 1, 1 external community and participation 0, because C's only neighbor, D, is in another community. D has cross-degree 1, 1 external community and participation 1/2. The rest are 0, and G is an isolate.

## Unresolved-mention case w7 (separate fixture; the core tables above exclude it)

`w7, 2021: A, U`, where U is an unresolved mention.

**Published policy.** `researcher-resolution-v1` (accepted, d537eacd, on local main only) defines how unresolved mentions are represented. It does **not** define how a work with unresolved mentions enters downstream graph metrics: spark-engineer's SP-0 report quotes its L394, L397 and L558. **The real policy decision is PENDING**, owned by entity-resolution-engineer.

**Proposed fixture-only rule `FX-UNRESOLVED-0`** (spark-engineer SP-0 design):
- U is never a node, never merged into A, and never counted in C or W.
- U occupies one unresolved slot in w7's team. Team size = |distinct resolved| + unresolved slots.
- T and M count all slots. `unresolvedCoauthorSlots = T − W` is reported separately.
- The mention-level authorship row of U is preserved in `unresolved-mentions`.

Expected under `FX-UNRESOLVED-0`, with core plus w7. Graph edges, nodes, components and coreness are unchanged.

| window | A: P | C | T | A | M | M works | W | unresolved slots |
|---|---|---|---|---|---|---|---|---|
| 2020–2021 | 3 | 2 | 4 | 4/3 | 2 | w1 | 3 | 1 |
| 2021 | 2 | 1 | 2 | 1 | 1 | w4, w7 (tie) | 1 | 1 |

Count report for w7: resolved researchers 1 (A), unresolved mentions 1 (U), team size 2 (lower-confidence: U could be a second mention of A, which this rule cannot detect). An alternative rule that excludes incomplete works from P/T/M would keep A's combined row at P 2, T 3. The implementation must state which rule it applies and label it fixture-only.
