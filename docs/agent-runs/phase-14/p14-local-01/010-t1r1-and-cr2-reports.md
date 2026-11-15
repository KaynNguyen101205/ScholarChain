# Record 010 — WO-P14-T1R1 (test-engineer) and WO-P14-CR2 (code-reviewer) on the D1R1 bytes (orchestrator archive)

Both runs were read-only and ran in parallel on the record 009 hashes. Neither agent wrote a file.

## 1. T1R1: STATUS COMPLETE, no blocking failure

**Commands observed by the agent:**
- `git rev-parse HEAD` returned `234cc8c…`.
- `sha256sum` on the 4 artifacts: all match record 009.
- `sha256sum -c MANIFEST.sha256`: 17 OK. `sha256sum -c MANIFEST-addendum-01.sha256`: 1 OK.
- One compound command returned exit 1, only because `wc` was pointed at a directory. The hash lines printed correctly.

**Results:**

| Check | Result |
|---|---|
| Checklist (rebuilt from records 004 §3 and 007) | 15 PASS, 0 FAIL |
| Prior findings | 18 checked, 18 fixed |
| Citations | 80 checked: 79 verified, 1 offset (the pre-existing X-1 "L166-168" should be L166-167), 0 unsupported |
| Field table | 87 five-column field rows, 0 with an empty check, artifact or mismatch cell |
| O-1 limit | The "Cannot be attested" wording is accurate and not misleading. Optional: note that the hand-off reports exit 0. |

**Observations (trivial):**

| ID | Observation |
|---|---|
| OBS-1 | X-1 line offset |
| OBS-2 | §0 descriptive states vs. the "value cell" claim |
| OBS-3 | R-prefix collision: commands R1-R5 vs. design R1-R13 |
| OBS-4 | D-INFRA and D-P7/D-P8 are P10 identifiers with no definition or citation |
| OBS-5 | O-1 exit-cell wording |
| OBS-6 | E3 supports only the incarnation point; writer and authorization attribution are P14 reasoning |
| OBS-7 | The `n/a (…)` rerun cells for DP-15, DP-16 and DP-20 are acceptable |

## 2. CR2: VERDICT REQUEST_CHANGES

All CR1 findings are RESOLVED: M1, M2, M3 and m1-m7. CR1 observations 1-3 and 6-8 are resolved. CR1 observation 4 was withdrawn by the reviewer as incorrect (see N1).

**New findings, all minor; N1 and N2 are blocking. Owner of the fixes: deploy-engineer.**

| ID | Location | Finding |
|---|---|---|
| N1 | template L99 vs `.claude/commands/deploy.md` L15-19 | deploy.md requires the human to state all of gates 1-3, including the reviewer APPROVE. The template excludes gate 3 from the human statement. |
| N2 | template L91; design L51-53 option (b); report DP-20 L54, Q-P13-5 L85 | Per-route script limits are ignored: deploy.md L21 (`deploy.sh` and `smoke-test.sh`), run-pipeline.md L17 (`run-bounded-pipeline.sh` only, with its own environment, snapshot and EMR-bound gates), rollback.md L19. Narrow the template; add the route and gate question to DP-20, Q-P13-5 and Q-F-1 as a question. |
| N3 | design L90, L97; report X-10 L69 | The text says the abandonment lock-release path is "not in the pack". It is: GuardedRun L943-945 (`case RunState.Abandoned => releaseRecorded()`), L233, STORAGE excerpt L96-97, and test-name-index L19. What is missing is the FAILED→ABANDONED transition mechanism, and that release happens inside `execute` (DP-19). |
| N4 | design L90 | The preamble says every started run keeps its locks. PLANNED refusals happen before any lock (GuardedRun L957-978; test-name-index L26; `validate` Rejected L908-909). Limit the statement to runs past `acquireAll`. |

**Observations:**

| ID | Observation |
|---|---|
| O1 | Rename the "Exit 0" column, because it means "no failure reported". |
| O2 | Report L100's reason for not reading records 006-008 is not established, since the agent had Read. |
| O3 | Template L193 and L195 are P14 policy but are not labeled PROPOSED. |
| O4 | D-INFRA (same as OBS-4). |
| O5 | "Lowercase" rests on doc comments. |
| O6 | The DP-08 detail is acceptable as a dependency statement. |

## 3. Orchestrator spot checks (read-only, `sources/p7-1581466/`)

| Finding | What was checked |
|---|---|
| N3 confirmed | GuardedRun.scala.txt L233 reads "The run is ABANDONED; only lock cleanup ran." L943-945 read `case RunState.Abandoned => releaseRecorded(); finish(...Abandoned)`. test-name-index L19 is "…ABANDONED releases B". |
| N4 confirmed | GuardedRun L957-960 reads "write run-targets-v2 create-only, before any lock". test-name-index L26 is "…is refused before any lock". |
| N2 confirmed | `.claude/commands/run-pipeline.md` L15-17 requires that the human approve the environment, dataset snapshot and EMR bound, and that the run uses `scripts/run-bounded-pipeline.sh` only. |
| N1 | Consistent with `.claude/commands/deploy.md` as read in this session: gates 1-3 sit under "Stop unless the human has stated all of these in this conversation". |

## 4. Next

WO-P14-D1R2 goes to deploy-engineer. It covers:
- N1-N4;
- CR2 O1, O3, O4;
- T1R1 OBS-1, OBS-3, OBS-5, OBS-6.

After the repair, WO-P14-CR3 re-reviews the new hashes. Because the change is text-only and bounded, T1 re-checks only the affected items.
