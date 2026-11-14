# PHASE-06-LOCAL-PREP-01 — continuation for a session started in the worktree (orchestrator DRAFT)

**This is a draft of the next steps, not a new human order.** It continues the human's order `00-order.txt` from the point the main-checkout session could reach. Sections 3 to 8 of that order are still outstanding.

## Why a new session

The main-checkout session's guard anchors writes to `/home/namkhanh/ScholarChain`, so no subagent can write in this worktree from there (record 01). The fix is a session started here:

```
cd ~/ScholarChain-phase06 && claude
```

That session loads the **baseline** constitution (`234cc8c`). That copy lacks the six SD-14 and 95a/95b lines of local main's `docs/agents.md`, none of which concern `modules/spark/**`.

## Decisions for the human before implementation

1. **Baseline (R1).** Keep `234cc8c` for the fixture work, as the order selected. Then the real integration case (record 04, D1) needs a later rebase or merge onto a commit that contains Phase 5 (`6b192f9` or its accepted successor), with expected conflicts in `modules/spark`. The alternative is a separate decision to re-baseline now. Changing the baseline is not the orchestrator's call.
2. **Graph scope.** Should the graph cover DBLP works only (one J09 export), with canonical work = J09 workId and no work merge? No `work-link-v1` exists (record 04, D3).
3. **Input design.** Choose one:
   - Spark-side join of a validated J09 export with a validated resolution run (SP-0 design).
   - A researcher-level J09 export (Phase 4 report row 5: hadoop-engineer plus domain-engineer).
4. **Unresolved handling.** Accept `FX-UNRESOLVED-0` as fixture-only (record 02). The real rule stays pending with entity-resolution-engineer.

## Dispatch sequence (after re-reading this worktree's CLAUDE.md and docs/agents.md)

1. **spark-engineer.** Work order SP-1, under `modules/spark/**` only, target `sparkAnalytics`, Scala 2.12, `core212` only:
   - Implement the SP-0 design (record 03): fixture mapping adapter (`spark-fixture-mapping-v0`, test only), canonical authorships, pairs, windows, metrics with tied max works, components, BFS paths, coreness, weighted label propagation with recorded seed, tie rule and iteration bound, bridge metrics against the supplied partition and against detected communities, Parquet outputs plus the run manifest, `CollabGraphJob`, and `CollabGraphLocalRun`.
   - Known-graph specs must assert the values in record 02 for all three windows and the w7 case.
   - Add the dedup/integrity cases from order §4: duplicate rows, reversed pairs, multi-mention collapse, repeated collaborations, window boundaries, null and invalid years, dangling references, and repartition equivalence.
   - Duplicate source works mapping to one canonical work are **not supported by any published contract** (D3), so the spec should assert that identity canonicalization is in force.
   - Bounded local run on S2 with the fixture mapping, labelled SYNTHETIC-derived. Then `sbt check`.
2. **test-engineer.** Work order TE-1, under `tests/**` only:
   - Independent expected values and adversarial fixtures against the implemented CLI.
   - Use record 02 as an independent oracle, not the implementation's output.
   - If `tests/**` Scala needs a new sbt wiring, that is BLOCKED-ON build-engineer.
3. **code-reviewer.** Review correctness, ownership, uncertainty, provenance, distributed execution (no collect, shuffle and checkpoint), and reproducibility. Route repairs to their owners.
4. Optional:
   - documentation-engineer: a Phase 6 metric-definition page.
   - domain-engineer: output contracts (D5), as a proposal only.

Do not commit, merge or push without a human acceptance order.
