# Record 011 — WO-P14-D1R2 (deploy-engineer) second repair (orchestrator archive)

- **Routing.** The orchestrator routed this repair on 2026-11-14. It covered CR2 findings N1-N4, CR2 O1, O3 and O4, and T1R1 OBS-1, OBS-3, OBS-5 and OBS-6. The full text is in the session transcript.
- **Agent result.** All findings were applied and none were rebutted. CR2 O2, O5 and O6, and T1R1 OBS-2 and OBS-7 were out of scope and left unchanged. A note was added saying the reviewer disputes the D1R1 reason for not reading records 006-008.
- **Commands reported by the agent.** Each was one plain command.

| Label | Command | Result |
|---|---|---|
| C6 | `git -C … status --porcelain` | BLOCKED by the guard, not run |
| C7 | `git status --porcelain` | two `??` lines |
| C8 | `git ls-files --others … <absolute path>` | BLOCKED by the guard, not run |
| C9 | `git rev-parse --verify HEAD` | `234cc8c…` |
| C10 | `git status --porcelain` | same two lines |
| C11 | `git status --porcelain` (after the last write) | same two lines; recorded in the hand-off only |

  No script, sbt, test or AWS call was run.
- **Commands not attested.** The orchestrator did not observe C6-C11. Each value above is the agent's report.

## Orchestrator-observed outputs

| File | Lines | SHA-256 |
|---|---|---|
| `deployment-record-template.md` | 229 | `f0d002fd267a27eb965680cf014ddac6d00ca06b6ee51ca6e99e367a84f07fae` |
| `local-rehearsal.md` | 196 | `edf88abccafca4ce22be137e6c64cd21addc3cafceae433197647a4a6aa9e691` |
| `vector-binding-publication-design.md` | 159 | `813ea5d1dc4d6c4b74a4047869d7bf64f645449dc3aa586e4acef54e32b2f893` |
| `phase-14-local-report.md` | 141 | `f9a4742a46c653949c269f473b25b4cde37cdc0044e8c945ca1eb76702784842` |

`git status --porcelain=v1` shows `?? docs/agent-runs/phase-14/` and `?? reports/deployments/`. No other file exists in `reports/deployments/phase-14/`.

## Changes beyond the findings (flagged by the agent for confirmation)

- **Template §1 rule 7.** `scripts/archive-evidence.sh` appears in the deploy-engineer role list but in none of the three route files. The template says not to run it under any route until DP-20 is answered. This is PROPOSED P14 policy, and CR3 is asked to judge it.
- **New F29/F30.** These are abandonment facts: release inside `execute` (GuardedRun L716-724, L943-945), and cleanup only after `validate` passes (L908-921).
- **Re-aimed storage-engineer question.** It now asks about the FAILED→ABANDONED mechanism, and whether the cleanup `execute` call needs the original declaration.

## Next

WO-P14-CR3 and the T1 affected-item re-check (WO-P14-T1R2) run in parallel on these hashes.
