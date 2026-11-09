# Record 200: process deviations (scratch writes) and proof-copy inventory (human order 198 §2)

Orchestrator record. Factual record preserved as reported in the cited records; no file was removed.

## Process deviations — writes outside an agent's owned paths

| # | Record | Agent | What happened | Bypass of a denied operation? |
|---|---|---|---|---|
| D-1 | 174 (Open issues 3) | factory-engineer | During verification wrote two temporary `git diff` copies by Bash redirection to the session scratchpad (`scratchpad/a.diff`, `scratchpad/b.diff`); left in place. | No — Write had not been attempted there; reported for judgement. |
| D-2 | 189 (Risks 1) | test-engineer | Redirected one selftest output to `scratchpad/x` (169,439 bytes) against order 178's no-scratchpad rule; deleted it at once. Orchestrator confirmed absence; its own pre-refresh snapshot intact. | No denied operation preceded it. |
| D-3 | 139 (guard event) | dataset-engineer | Write-tool write to the scratchpad blocked by the guard; not rerouted; the orchestrator regenerated the diff. | No — the block was respected. |
| D-4 | 153 | dataset-engineer | The permission classifier denied `capture --stage-r --execute` as a subprocess; the agent asked the orchestrator to run it; the orchestrator declined and used AST identity plus the in-process test instead. | No — the orchestrator did not re-run the denied command for the agent. |
| D-5 | 160, 168 | orchestrator | `rm -rf` of a scratch probe directory blocked by the guard (not retried; a fresh directory used); a snapshot copy naming controlled files blocked (not retried; `git diff` used). | No. |
| D-6 | 191, 193 | dataset-engineer | `rm -rf` of a proof copy blocked by the guard; not rerouted; left for the human. | No. |

Earlier orders (before 168) directed scratch outputs to the session scratchpad; D-1 and D-2 are deviations from the stricter rule in order 168 §3. **Rule in force (order 198 §2):** work orders name only the agent's permitted owned paths, or the agent returns report text through the orchestrator; a denied file operation is never bypassed through another tool. All orders from 168 onward state this.

## Proof-copy inventory (size only; kept in place, excluded; removal is a separate decision)

| Path | Bytes | Files | Directories |
|---|---|---|---|
| `datasets/target/5a-dse8/proof` | 273,873,113 | 9,415 | 3,462 |
| `datasets/target/5a-dse9/proof-draft` | 279,385,990 | 9,858 | 3,651 |
| `datasets/target/5a-dse9/proof-issued` | 279,387,179 | 9,859 | 3,651 |

All three are under the git-ignored `datasets/target/` (orchestrator `git check-ignore`). Each contains a copy of `datasets/` (without `cache/` and `target/`), of `docs/agent-runs/` (including the held-out `pool/` membership files, IDs only), of the policy file and of `.gitignore`.
