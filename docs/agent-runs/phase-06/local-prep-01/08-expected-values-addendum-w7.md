# Addendum to record 02 — w7 under the human's continuation decision 4 (orchestrator)

Record 07, decision 4, **supersedes** the proposal `FX-UNRESOLVED-0` in record 02's last section. That proposal is withdrawn. All other values in record 02 stand unchanged.

## Applied rule: `FX-COMPLETE-WORK-0` (fixture only)

A work with ≥ 1 mention whose mapping is not ACCEPTED is **incomplete**. An incomplete work:
- stays in the evidence and input tables, with its mention rows, source IDs and resolution status (U kept as UNRESOLVED, A kept with its mapping);
- is **excluded entirely** from canonical authorship used for graph construction, edges, nodes and all collaboration and team metrics;
- creates no canonical researcher for any unresolved mention.

The run reports input, included and excluded work counts, plus the exclusion reason.

**Not an accepted policy.** This is not an accepted real-data identity or incomplete-work policy. The real rule is PENDING with entity-resolution-engineer (record 04, D4).

## Expected, for the fixture w1–w7 (w7 = 2021: A, U), every window

- Canonical nodes, edges, weights, first/last years, metrics, components, paths, coreness and bridges are **identical to record 02** for all three windows. A's row is unchanged: combined P 2, C 2, T 3, A 3/2, M 2, W 3; 2021 P 1, C 1, T 1, A 1, M 1 (w4), W 1.
- Work counts and exclusions:

| window | input works | included works | excluded works | exclusion |
|---|---|---|---|---|
| 2020–2020 | 2 (w1, w2) | 2 | 0 | — |
| 2021–2021 | 5 (w3, w4, w5, w6, w7) | 4 | 1 | w7: `INCOMPLETE_UNRESOLVED_MENTION` (1 unresolved mention: U) |
| 2020–2021 | 7 | 6 | 1 | w7 as above |

- Evidence tables keep w7's two mention rows: A's (resolution ACCEPTED, researcher A) and U's (resolution UNRESOLVED, no researcher).
- Mention conservation over w1–w7:
  - 18 mention rows in total: w1 3, w2 3, w3 2, w4 2, w5 3, w6 1, w7 2.
  - Mention rows on included works: 16.
  - Mention rows on excluded works: 2.
  - Unresolved mentions: 1.
- U appears in no node, edge, metric, component, community or path output.
- Path A→U, or any query naming U: MISSING_RESEARCHER (or the implementation's equivalent "not a node"), never UNREACHABLE.
