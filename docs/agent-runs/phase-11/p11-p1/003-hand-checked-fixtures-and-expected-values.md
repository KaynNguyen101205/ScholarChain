# Record 003: hand-checked fixtures and independently derived expected values

Author: orchestrator, 2026-11-13. Order: record 000 §5. Baseline: `234cc8ccafaa29a6a35791bcc91c0465b687d8df`.

Every value below is an EXPECTED FIXTURE VALUE derived by hand from the assignment definitions. None
of them is an observed production result. A value is only "observed" once a test that calls a
production entry point records it, with command, exit code and log pointer, in a later record.

Requirement source: `~/cs441-reference/course-project/README.md` at `a139f4a5bbd1a4b434bc017454526fd2482836a4`
(SHA-256 `6a0eddaddbb91435198ec868699ca99aec22ae8ee5ff515b6f7b34f18e362695`), cited below as `README:<lines>`.

## 1. Definitions used (README:66-102)

- `P_r` publications attributed to `r`; `C_r` distinct coauthors; `T_r` total coauthor occurrences;
  `A_r = T_r / P_r`; `M_r` maximum number of coauthors on one publication; `W_r` weighted degree,
  edge weight = joint publication count (README:70-76).
- Edge properties: `jointPublicationCount`, `firstCollaborationYear`, `lastCollaborationYear`,
  `representativeWorkIds` (README:81-88).
- `d(u,v)`, `componentId`, `componentSize` (README:92-96).
- A paper with `n` authors induces `n(n-1)/2` undirected pairs before consolidation (README:102,
  README:1153).
- Spark job 2: drop self-pairs created by identity resolution, canonicalize pair order, aggregate
  duplicate pairs (README:1273-1276).
- Duplicate researcher pairs consolidated deterministically (README:664).

## 2. Assumptions that must be confirmed by an accepted contract before a test asserts them

| ID | Assumption | Why it matters | Who must define it |
|---|---|---|---|
| AS-1 | A coauthor of `r` on work `w` is a DISTINCT other researcher on `w` after resolution. A researcher appearing twice on one work (merge) counts once and is not its own coauthor. | Changes `T_r`, `M_r` in fixture G2. | spark-engineer (Phase 6 metric contract); semantics consult entity-resolution-engineer |
| AS-2 | `jointPublicationCount` counts distinct works, not mention pairs. Two mention pairs of one work that map to one researcher pair add 1. | Changes edge weight in G2. | spark-engineer |
| AS-3 | A time window `[s, e]` includes both endpoint years. A work with no year is outside every bounded window. | Changes G3 inclusion. | spark-engineer (window contract); domain-engineer if it becomes a core contract |
| AS-4 | A researcher with no coauthor in the window is still a vertex with `componentSize = 1`, coreness 0, `C = W = T = 0`, `A_r = 0.0` when `P_r >= 1`. | Isolated E in G1. README:1294 requires counting singleton researchers. | spark-engineer |
| AS-5 | Coreness is computed on the simple unweighted graph (edge weights ignored). | Coreness values in G1. | spark-engineer |
| AS-6 | Betweenness is the exact unnormalized undirected value, each unordered pair counted once. Normalized or approximate variants must state their formula; the values in §3 then scale accordingly. | Bridge values in G1. | spark-engineer |
| AS-7 | The works responsible for `M_r` are every work attaining the maximum (README:1288). For `M_r = 0` (solo author) the set is the solo works. | `M_r` evidence for E. | spark-engineer |
| AS-8 | Any community method assigns every vertex to exactly one community, and no community spans two connected components. No specific partition is asserted (order §5). | Community invariant tests. | spark-engineer (method and parameters) |

If the accepted contract chooses differently, the expected value is recomputed from the accepted
definition and the change recorded. It is never edited to match an observed output.

## 3. Fixture G1: breadth, connectivity and bridges (order §5)

Works, all with year 2020; window `[2020, 2020]`; every mention resolves to its own researcher:
`p1 = (A, B, C)`, `p2 = (A, B)`, `p3 = (C, D)`, `p4 = (E)`.

### 3.1 Mention level (Hadoop J07/J08; executable at the baseline)

| Quantity | p1 | p2 | p3 | p4 | Total |
|---|---|---|---|---|---|
| team size | 3 | 2 | 2 | 1 | — |
| mention pairs `n(n-1)/2` | 3 | 1 | 1 | 0 | 5 |

Teams: 4, of which solo 1, zero-author 0. Pair budget = emitted pairs = 5. No team exceeds the
default `teamReportThreshold` (100), so `oversize-teams` is empty. Pair order inside each key follows
the accepted `PairOrder.canonicalizeIds` contract; the test derives the expected order from the
contract text and the mention IDs, not from the implementation output.

### 3.2 Researcher level (Phase 6; NOT executable at the baseline)

Consolidated edges (AS-2): `A–B` weight 2, works `{p1, p2}`; `A–C` 1 `{p1}`; `B–C` 1 `{p1}`;
`C–D` 1 `{p3}`. All first/last years 2020. No `E` edge. Check: sum of weights 5 = mention pairs 5
(no merges); sum of `W_r` = 10 = 2 × 5.

| r | P | C | T | A_r | M | M works | W | component size | coreness (AS-5) | betweenness (AS-6) |
|---|---|---|---|---|---|---|---|---|---|---|
| A | 2 | 2 | 3 | 1.5 | 2 | {p1} | 3 | 4 | 2 | 0 |
| B | 2 | 2 | 3 | 1.5 | 2 | {p1} | 3 | 4 | 2 | 0 |
| C | 2 | 3 | 3 | 1.5 | 2 | {p1} | 3 | 4 | 2 | 2 |
| D | 1 | 1 | 1 | 1.0 | 1 | {p3} | 1 | 4 | 1 | 0 |
| E | 1 | 0 | 0 | 0.0 | 0 | {p4} | 0 | 1 | 0 | 0 |

Team size versus coauthor metric: `M_A = 2` while the largest team A belongs to has 3 authors. A test
that reports team size as `M_r` fails here.

Connectivity: components `{A, B, C, D}` (size 4) and `{E}` (size 1); 2 components, 1 singleton,
largest-component fraction 4/5 = 0.8. `d(A, D) = 2`, unique path `A – C – D`; `d(B, D) = 2` via C;
`d(A, B) = 1`; `d(A, E)` undefined (no path, must not be reported as a number); `d(A, A) = 0`.

Bridges: `C` is the only articulation point; edge `C–D` is the only graph bridge. Under AS-6, C has
betweenness 2 (pairs A–D and B–D), all others 0. Community invariants only (AS-8): E is alone in its
community; A, B, C, D are not in E's community.

Research questions exercised: Q1 breadth and team size (`P, C, T, A, M, W`, M works); Q2
connectivity (components, `d`); Q3 bridges (articulation, betweenness, community invariants, coreness).

### 3.3 Negative controls for G1

- NC-G1-1: an implementation that counts mention pairs per edge without consolidation reports
  `A–B` as two edges; the test must fail on edge count 4 and weight 2.
- NC-G1-2: an implementation that returns team size as `M_r` gives `M_A = 3`; the test must fail.
- NC-G1-3: dropping isolated researchers gives 1 component; the test must fail on 2 components and
  1 singleton.

## 4. Fixture G2: merge-induced self-pair removal (separate fixture, order §5)

Works, year 2021, window `[2021, 2021]`: `q1 = (m1, m2, m3)`, `q2 = (m4, m5)`. Resolution:
`m1, m2, m4 → R1`; `m3, m5 → R2`.

Mention pairs: q1 gives `(m1,m2)`, `(m1,m3)`, `(m2,m3)`; q2 gives `(m4,m5)`: 4 pairs.
Mapped to researchers: `(R1,R1)` once (self-pair, dropped), `(R1,R2)` twice from q1, `(R1,R2)` once
from q2.

Expected under AS-1 and AS-2: exactly one edge `R1–R2`, `jointPublicationCount = 2`, works
`{q1, q2}`; self-pairs dropped = 1; no edge with equal endpoints. `P_R1 = 2`, `C_R1 = 1`,
`T_R1 = 2`, `M_R1 = 1`, `W_R1 = 2`; `P_R2 = 2`, `C_R2 = 1`, `T_R2 = 2`, `M_R2 = 1`, `W_R2 = 2`.

Without AS-1/AS-2 (counting mention pairs), the weight would be 3 and `M_R1` would be 2. The test is
written against the accepted definition only; until it exists G2 is fixture-only.

## 5. Fixture G3: temporal boundaries (AS-3)

Works: `t1 = (A, B)` year 2014, `t2 = (A, B)` year 2015, `t3 = (A, C)` year 2020, `t4 = (A, D)` no year.
Window `[2015, 2020]`: included `t2, t3`. Edge `A–B` weight 1, first = last = 2015; `A–C` weight 1,
2020. `P_A = 2`, `C_A = 2`, `W_A = 2`. Window `[2014, 2014]`: only `t1`; `A–B` weight 1. Year 2014 and
the year-less work never leak into `[2015, 2020]`. At the mention level (baseline), the year-less work
is partitioned under `__HIVE_DEFAULT_PARTITION__` (core `GraphExportPartitions.NullValue`).

## 6. Fixture G4: large-team pair expansion (baseline-executable at the mention level)

One work with `n` authors gives `n(n-1)/2` pairs: n = 100 → 4950; n = 101 → 5050. With
`teamReportThreshold = 100` (JOBS.md, "above" the threshold), n = 100 is not reported and n = 101 is
reported in `oversize-teams`; neither team is truncated. A pair budget above `maxPairsTotal` must end
the run as `BOUND_EXCEEDED` before J08 is submitted, with no pair dropped to fit. The test derives the
bound from the configured value, not from a hard-coded production constant.

## 7. Negative claim case (order §5)

Claim set over G1 evidence: `CL-1` "A has 2 distinct coauthors" with evidence for edges `A–B`, `A–C`
→ expected supported. `CL-2` "A has 3 distinct coauthors" with the same evidence → expected NOT
supported (README:1543-1546 status `UNSUPPORTED` or `CONFLICTING`, per the accepted verifier
contract). `CL-3` "A reaches D in one hop" → unsupported path claim. `CL-4` a claim citing an evidence
ID absent from the bundle → unsupported (README:1544).

No claim verifier exists at the baseline (`modules/rag` holds only `.gitkeep`). These cases stay
fixture-only and are a dependency on rag-engineer (record 004). No substitute verifier is written.
