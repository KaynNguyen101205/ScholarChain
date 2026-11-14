# PHASE-06-LOCAL-PREP-01 — checkpoint, sources and isolation (orchestrator)

Recorded 2026-11-12 by the main-session orchestrator. All values below were observed in this session.

## Assignment source

| Item | Value |
|---|---|
| Path | `~/cs441-reference/course-project/README.md` |
| Git commit | **None.** `~/cs441-reference` is not a Git repository (`git rev-parse HEAD` → `fatal: not a git repository`). Not updated by this work order. |
| SHA-256 | `6a0eddaddbb91435198ec868699ca99aec22ae8ee5ff515b6f7b34f18e362695` |
| Size | 160,436 bytes, 3,289 lines |
| Sections read directly | Project goal, Required final capability, What must be measured (L1–130); Entity linkage policy, Core data model, Research graph model (L516–670); Phase 6 (L1249–1350); Detailed Spark requirements (L2247–2295); Minimum acceptance criteria (L2841–2860); Required test inventory (L3088–3111); deductions mentioning Spark (L3046–3088). The section index of the whole file was listed; the remaining sections were not read line by line in this session. |

Phase 6 requirements carried into this order: the 11 jobs and the operational requirements of the Phase 6 work order (README L1260–1336), the gate (L1338–1347), the per-job documentation list and recommended output layout (L2251–2293), the definitions of P, C, T, A, M and W (L70–77), the edge fields (L83–88), d(u,v), componentId and componentSize (L92–96), and the deduction for collecting the graph to one process.

## Main checkout (Phase 5, preserved)

| Item | Value |
|---|---|
| Path | `/home/namkhanh/ScholarChain` |
| Branch | `main` |
| HEAD | `6b192f91823380091b80ccedae7764df4816d1ce` |
| Upstream | `origin/main` = `234cc8ccafaa29a6a35791bcc91c0465b687d8df` (local `main` is 18 commits ahead, unpushed) |
| Status | 211 entries: 12 modified, 199 untracked; `git diff --cached --stat` empty (nothing staged) |
| Actions taken on it | None. It was not reset, stashed, cleaned, switched, formatted or built. Status was 211 entries again after the worktree was created. |

`git worktree list` before this order: `/home/namkhanh/ScholarChain 6b192f9 [main]`, `/home/namkhanh/scholarchain-e2-c4-32b660f 32b660f (detached HEAD)`.

## Supplied commits

| Commit | Exists | Ancestor of HEAD 6b192f9 | Subject |
|---|---|---|---|
| `6a4182d921fed1d625607a66621ff443b14a51db` (Phase 4 closure) | yes (commit) | yes | phase-04: add integrated Phase 4 report and local closure work |
| `234cc8ccafaa29a6a35791bcc91c0465b687d8df` (report addendum) | yes (commit) | yes | docs: clarify Phase 4 report attribution |

`6a4182d` is an ancestor of `234cc8c`. No discrepancy with the stated baseline.

The Phase 4 human acceptance is recorded in the untracked main-checkout file `docs/agent-runs/phase-04/phase-4-closure/04-acceptance-and-commit.md` (human order received 2026-11-08 UTC: local Phase 4 closure accepted; all 15 final-project obligations remain open).

The instructor's permission to open later phases for parallel preparation is **the human's statement in this order, not independently verified instructor evidence.**

## Isolation

No Phase 6 checkout existed (`~/ScholarChain-phase06` absent, no `phase-06*` branch). Created:

```
git worktree add -b phase-06-local-prep ~/ScholarChain-phase06 234cc8ccafaa29a6a35791bcc91c0465b687d8df
```

Result: `/home/namkhanh/ScholarChain-phase06`, branch `phase-06-local-prep`, HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`, clean.

## Baseline divergence from local main (recorded, not resolved)

1. **Phase 5 contracts are not in the baseline.** Every Phase 5 commit (`62fb992` … `6b192f9`, 18 commits) is after `234cc8c`. The baseline therefore has no `ResolutionReader`, `ResolutionAcceptance`, researcher/membership/count/run-completion codecs, `match-decision-v2`, or the accepted `researcher-resolution-v1` policy. The Phase 6 fixture work must use a clearly labelled fixture adapter, not those contracts. Real integration requires a later baseline that contains them (see the integration record).
2. **Constitution.** `docs/agents.md` at the baseline lacks six lines added on main (SD-14 and the 95a/95b ER semantic-ownership refinements), and `.claude/agents/hadoop-engineer.md` differs by one line. `CLAUDE.md`, `build.sbt`, `project/**` and `.scalafmt.conf` are identical. No refinement that differs concerns `modules/spark/**`. A session started in the worktree will load the baseline constitution.

## Write-path blocker for this session

`.claude/hooks/guard-dangerous.sh` (`check_write` → `check_outside_project`, L313–316) anchors ownership on `CLAUDE_PROJECT_DIR`. This session's project root is `/home/namkhanh/ScholarChain`, so every subagent Edit/Write under `/home/namkhanh/ScholarChain-phase06/**` is blocked as "outside the project root", whatever the agent's ownership. `docs/agents.md` (Enforcement, "Writes outside the project") states that a session started inside a linked worktree treats that worktree as the project root. Bash writes are not a permitted substitute (orchestrator convention: never bypass a denied file operation through another tool).

Consequence: owner implementation (spark-engineer, test-engineer, any build-engineer change) cannot be performed from this session. It needs a Claude Code session started in `/home/namkhanh/ScholarChain-phase06`. This session did read-only preparation and orchestrator-owned evidence only.
