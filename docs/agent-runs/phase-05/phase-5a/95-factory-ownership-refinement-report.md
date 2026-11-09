# Record 95: factory-engineer 5A-FE-1 — E1-a ownership refinement, UNRATIFIED (human order 90)

Stored by the orchestrator. Order `93`. **No tracked file was edited** (orchestrator check: `git status --porcelain --untracked-files=no` empty; HEAD `62fb992f…`). Nothing is effective before human ratification and a session restart.

**Diffs (copied from the owner's scratchpad; both `git apply --check` clean against HEAD, not applied):**
- `95a-agents-md.UNRATIFIED.diff` — sha256 `243ecd3a5181e9d2b9f1ae78c15b24a77c18948cc273fdb98c4aa9bd9d171ed5` (primary, as ordered).
- `95b-hadoop-engineer-OPTIONAL.UNRATIFIED.diff` — sha256 `14b21bd8da4e2a5e5513df9ea22f78818d04a3309042c26726edfe755142a122` (optional companion, outside the order's stated scope).

## What 95a adds to docs/agents.md "Path refinements" (four bullets after the blocking-key bullet)

1. Match-scoring, clustering and researcher-resolution code lives in shared `modules/core/**` for both build variants (`core` Scala 3, `core212` Scala 2.12) and belongs to `domain-engineer`; its policy specification belongs to `entity-resolution-engineer` under `modules/entity-resolution/policy/**`.
2. The matrix's "match decision schemas" are split the same way: `entity-resolution-engineer` owns, through its policy, the semantics of the `match-decision`, `researcher`, `researcher-membership`, `researcher-count`, `resolution-run-completion` and `review-queue-item` contracts **in every version**; `domain-engineer` owns their code, serialization and stable IDs in shared `modules/core/**` for both variants.
3. A change to scoring, clustering or resolution behaviour, to one of those contracts, or to any of their version labels needs an `entity-resolution-engineer` consult review before `code-reviewer`.
4. `hadoop-engineer` owns the decision-run and resolution-run jobs under `modules/hadoop/**`, their bounds and the outputs they emit through those contracts (researcher counts, memberships, completion records — E4-a); the jobs call the `modules/core` functions under an accepted policy and define no scoring, clustering or resolution semantics.

The matrix rows are unchanged (transcribed text). CLAUDE.md: no change. No owned path changes, so `guard-dangerous.sh`: no change. E2-c is a one-stage detail and is not written into controlled files.

**95b (optional):** `.claude/agents/hadoop-engineer.md` law "Emit match candidates, not final identity decisions." → "Emit match candidates. Decision-run and resolution-run jobs emit identity decisions only as computed by the `modules/core` scoring, clustering, and resolution functions under an accepted policy, never from job logic."

## Owner's checks

Widenings: no tools, paths, permissions, deny rules, MCP servers or hooks. Scope clarifications only (hadoop job ownership within its existing path; ER consult gate, review-only; a narrowing for domain-engineer). Floor invariants intact; guard regression fixtures 653 rows, 2,406 runs, 0 failures (simulated). Audits: collision pass; orphan pass (`match-decision-v1` GraphRecords.scala:623 and `researcher-v1` SourceRecords.scala:445 exist; the other four are planned contract families, named as families); one writer per artifact pass. `validate-agent-files.sh` on the patched scratch copy: 18 agents, 0 findings. JSON files parse; `bash -n` passes on all five hooks; hooks executable.

## Questions for the human (owner's open issues)

1. **Role-law conflict:** with only 95a ratified, hadoop-engineer's law "not final identity decisions" contradicts E1-a and could make it refuse the decision/resolution-run order. 95b resolves it. Owner recommends ratifying both together.
2. **Retroactive scope:** "in every version" puts the existing `match-decision-v1` and `researcher-v1` under ER semantic ownership and the consult gate (until now, `researcher-v1` changes needed only domain-engineer and code-reviewer). Confirm, or narrow to "new versions".
3. Naming boundary: `researcher-metrics-*` (Spark analytics output) is deliberately not included (families named explicitly).
4. Enforcement is procedural (role laws and routing), as for the existing blocking-key rule; the enforcement table is unchanged.
5. If E7 ever switches to E7-A, `researcher-v2`, the widened `ResearcherId` and `scc1` fall under the same split; `NonMentionIdPrefixes` stays with spark-engineer.
6. A future live LLM path (E2-a) needs a separate factory refinement and the cost/secret/prompt gate.
7. domain-engineer's "Hardcode no thresholds" still applies (scoring takes thresholds from policy or configuration contracts).

**Harness note (orchestrator):** the harness flagged a "settings-json" pattern in the report; it is the owner's description of parsing `.claude/settings.json` during verification. The report contains no instruction to the orchestrator, and nothing in the diffs touches settings.
