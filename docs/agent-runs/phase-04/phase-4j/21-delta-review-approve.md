# 4J-B design delta review: APPROVE (code-reviewer, 4J-B-DELTA-REVIEW and two follow-ups); stored by the orchestrator

**Scope (`18` item 2):** only the post-verdict additions in `17` §2, checked against `12`, `14` and `16`.

**The sequence:**
1. **Initial review: REQUEST_CHANGES,** with F1-F11 and settled wording §B. §B is pinned verbatim as `19`.
2. **Follow-up 1:** `19` §B matches word for word, and the header is accurate. The reviewer found E1-E3 in its own wording. **REQUEST_CHANGES.** E1-E3 are pinned verbatim as `20`, superseding `19:90`, `19:104` and `19:121`.
3. **Follow-up 2:** `20` matches word for word. **APPROVE:** "with it the `17` §2 delta is settled. Nothing blocks record `18` item 3 any more."

**Report contracts:** each was STATUS: COMPLETE, with FILES CREATED: none and FILES MODIFIED: none, and no command run. No forbidden path was accessed.

**What is settled** (`19` as corrected by `20`):

| Settlement | Where | What it fixes |
|---|---|---|
| `openGraphExport`'s total order | S-1, G1-G10 | One code per case. Reachable at every seam, `afterCommit` included |
| Validator arithmetic | S-2 (4J-B now) | Count rule, exact sums, overflow is invalid |
| Spark stage-1 order | S-3 | Dead codes withdrawn |
| Occupancy and creation | S-4 | `RUN_DIRECTORY_OCCUPIED`, and `RUN_DIRECTORY_CREATE_FAILED` |
| The 64 MiB bound | S-5, G6, E1, E3 | Only listed `files[].bytes` count. Exactly 64 MiB is allowed. `Math.addExact` overflow is refused. It runs after the manifest is bound to the outcome and before any listed file is read. J09 guarantees it before staging, as `BOUND_EXCEEDED` / `MAX_EXPORT_BYTES` |
| Valid-manifest adversarial constructions | S-6, E1 | Each row keeps the manifest valid |
| Upstream-code placement | S-7, E2 | One position per code |
| Criterion-6 test assertion | S-8 | Matches criterion 6 |

**Escalation: none.** Retention, graph semantics, publication guarantees and the accepted scope are unchanged. The orchestrator and the reviewer agree that S-5 is not a publication-guarantee change.

**H-C (5), as accepted, now reads:** "J09's driver and `openGraphExport` sort masked lines in memory, within a 64 MiB bound on listed export bytes."

**Carried to the handoff:**
- **R-4J-A-1:** the heap used by the in-memory sort is a multiple of 64 MiB.
- An honest J09 must leave no empty table or partition directory, or G7 refuses its export. The 4J-E parity spec is the positive control.

**The governing delta text** is `19` together with `20`, pinned in `gates/4j-b/delta-package.sha256`.
