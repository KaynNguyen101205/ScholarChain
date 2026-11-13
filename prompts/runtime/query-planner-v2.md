# Planner description `query-planner-v2` (QueryPlannerAgent)

Version: `query-planner-v2` (implementation label `p9-query-planner-v2`; replaces v1 because the
default `vectorLimit` changed under oracle amendment A1 §3). Owner: rag-engineer.
This is a description of a deterministic, rule-based planner, not a model prompt. No model is
called to plan in the P9-L1 slice.

## Recognized question shapes (full match, case-insensitive, whitespace collapsed)

| Kind | Pattern (simplified) | Operations | Ranking metric |
|---|---|---|---|
| BREADTH_RANKING | `Which [N] researchers have the broadest collaboration networks [in <topic>] [from Y1 to Y2][, and which researchers publish papers with the largest author teams]?` | RESEARCHER_RANKING, MAXIMUM_TEAM_SIZE (team clause), TOPIC_FILTER (topic), SEMANTIC_EXPLANATION | DISTINCT_COAUTHOR_COUNT |
| PAIR_CONNECTIVITY | `How connected are <name> [of <institution>] and <name> through their coauthors [from Y1 to Y2]?` | DIRECT_COAUTHORS, SHORTEST_PATH, COMPONENT_LOOKUP, SEMANTIC_EXPLANATION | none |
| POPULATION_CONNECTIVITY | `How connected are researchers through their coauthors [from Y1 to Y2]?` | COMPONENT_LOOKUP | none |
| BRIDGE_RANKING | `Which [N] researchers connect otherwise separate collaboration communities [from Y1 to Y2]?` | BRIDGE_RANKING, COMMUNITY_COMPARISON, SEMANTIC_EXPLANATION | BRIDGE_SCORE |

Any other question is rejected with `UNSUPPORTED_QUESTION` (HTTP 422 in Phase 10).

## Typed values only

- `N` is a number word (one..ten) or 1-4 digits. Years are 4 digits and must form a valid window.
- Names may hold letters, spaces, `.`, `'` and `-` only. They are search inputs for the exact-match
  resolver, never identities and never template parameters.
- A topic may hold letters, spaces and `-`. It is resolved against a topic registry (none in the
  fixture), so it reaches retrieval only as `Unresolved` and matches nothing.
- Template parameters are typed: researcher ID, year, run ID, bound, metric enum, work ID, or a key
  read from a store. There is no free-text parameter.

## Bounds (record 002 §9), validated before any retrieval

`limit` 1..100 (default 10), `vectorLimit` 1..30 (default 30, A1 §3, assignment line 2415),
`maxPathDepth` 1..6 (default 6). Window default W15 = 2015-2024, stated in the answer. Out-of-bound
values raise `BOUND_VIOLATION`; unknown operations `UNKNOWN_OPERATION`; known but unsupported
operations `UNSUPPORTED_OPERATION`; template IDs outside the allowlist `UNKNOWN_TEMPLATE`.

## Template allowlist

`tpl-population-metrics-v1`, `tpl-population-summary-v1`, `tpl-researcher-metrics-v1`,
`tpl-work-by-id-v1`, `tpl-identity-by-id-v1`, `tpl-direct-coauthors-v1`, `tpl-shortest-path-v1`,
`tpl-component-summary-v1`, `tpl-bridge-profile-v1`, `tpl-community-membership-v1`,
`tpl-semantic-researcher-profile-v1`, `tpl-semantic-community-summary-v1`.
