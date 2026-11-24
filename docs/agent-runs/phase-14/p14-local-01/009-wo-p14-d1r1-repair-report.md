# Record 009 — WO-P14-D1R1 (deploy-engineer) repair, archived by the orchestrator

- **Routed:** 2026-11-14 to a fresh deploy-engineer context, with every finding pasted into the work order: CR1 M1-M3 and m1-m7; T1 F-1, F-2, O-1, O-2, O-5, O-6, O-7 and O-8; CR1 observations 2, 3, 4, 6, 7 and 8. The full text is in the session transcript.
- **Agent's result:** 33 findings addressed; 32 applied, 1 applied with a limit (O-1), 0 rebutted. Only the four owned files were modified.
- **Records not read:** the agent reports it could not open records 006-008 and verified each finding against `sources/` and its own files instead.

## Commands the agent reports running (one at a time; no non-zero exit reported)

| Run | Command | Reported output |
|---|---|---|
| R1 | `git ls-files --others --exclude-standard` | the four deliverable names |
| R2 | `git ls-files --others --exclude-standard docs/agent-runs/phase-14` | path warning: the command ran from `reports/deployments/phase-14` |
| R3 | `git status --porcelain` (before repair) | `?? docs/agent-runs/phase-14/`, `?? reports/deployments/` |
| R4 | `git rev-parse --verify HEAD` | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` |
| R5 | `git status --porcelain` (after repair) | same two lines as R3 |

No script, AWS call, sbt run or test was executed.

**O-1 limit.**
- **The gap:** the second D1 status run ("D1-3") is recorded in the rehearsal as "cannot be attested", because the repair agent has no D1 transcript.
- **Orchestrator note:** the D1 agent's own final report (record 006) states that second run and its output. That is the only evidence of it. The orchestrator did not observe the run itself.

## Orchestrator-observed outputs after the repair

| File | Lines | SHA-256 |
|---|---|---|
| `reports/deployments/phase-14/deployment-record-template.md` | 223 | `4e8a5ed7939727c6d76d43e42eb17129516d6e2adda71725a172379178ea0635` |
| `reports/deployments/phase-14/local-rehearsal.md` | 182 | `6245a874957468472e39cdf9a9629cd84c581e603a635b60629fd446a8334ea9` |
| `reports/deployments/phase-14/vector-binding-publication-design.md` | 153 | `0c77bea274675fa427f6838a7de2ecb9e6660c710c6c810d8bc67aebdcda46aa` |
| `reports/deployments/phase-14/phase-14-local-report.md` | 134 | `c593f832b916baa8f193b0049e203fbaa12bc8abd45128bea5884558220421ad` |

`git status --porcelain=v1` shows `?? docs/agent-runs/phase-14/` and `?? reports/deployments/`. No other file exists under `reports/deployments/phase-14/`.

## New identifiers introduced by the repair

| ID | Meaning |
|---|---|
| DP-17 | RESOLVED AT PIN for P7: the digest is `sha256:<64 lowercase hex>`. "Lowercase" rests on doc comments, because `IdHash.hex` and `Text.isTextHash` are not in the pack. |
| DP-19 | `execute` operator entry point |
| DP-20 | approved-script-list question (factory-engineer and human) |
| X-9 | no operator entry points |
| X-10 | lock retention and abandonment mechanism |
| X-11 | no evidence for a loss during `putVectors` |
| F25-F28 | digest form, canonical rendering, direct-loader release gap, locks |
| Q-P13-5, Q-F-1 | new questions to P13 and to the factory |

## Phase 5 preservation (orchestrator, read-only, after the repair)

`/home/namkhanh/ScholarChain` was compared with record 001 §1:

| Check | Result |
|---|---|
| Branch | `publication/phase5-sanitized` |
| HEAD | `230422145a660b03444128554724a0e8b9c8239e` |
| `git status --porcelain=v1` | 178 lines, all `??` (0 lines other than `??`) |
| Status SHA-256 | `3fd8be4f2101d350c0e1ee666832a76017ce81f01cc3fe3be7a26fee608373a1`, identical to record 001 |
| `git diff --stat`, `git diff --cached --stat` | empty |

No difference was found.

## Next

WO-P14-T1R1 (test-engineer re-check of the affected items) and WO-P14-CR2 (code-reviewer re-review) run in parallel on these hashes.
