# V1 self-check on the merged patch-32 tree (2026-11-28, 18:50 UTC)

Command: `selfcheck.sh --student nnguy102 --out <dir> <tree>` (grader 1.0.3, no `--ai-ownership`), tree = the three patches of `patch-32` applied in order on `82cb150e` (102 commits), exit 1. Raw CSV: [v1-selfcheck-patch32-20261128.csv](v1-selfcheck-patch32-20261128.csv).
**32 pass, 9 fail, 4 warn, 7 info, 0 not yet due.** The earlier trial ([v1-selfcheck-trial-20261128.md](v1-selfcheck-trial-20261128.md)) had 32 pass, 7 fail, 2 not yet due.

## What changed against the earlier trial (checked per check id)

| Check | Earlier | Now | Why |
|---|---|---|---|
| W01 Phase 17 documents exist | not yet due | PASS | the folders `docs/agent-runs/phase-15`, `phase-16`, `phase-17` now exist, so the checker treats the repository as being at phase 17 and the check is due |
| W02 README has "Reproducing the agentic workflow" | not yet due | PASS | same reason |
| G03 commit messages identify the phase | PASS | **FAIL** | now due for phases 15, 16 and 17: "no commit message mentions" them; 56 of 321 commit subjects name a phase. The history is not rewritten to satisfy it |
| R03 guard covers every destructive category | PASS | **FAIL** | now due: `guard-dangerous.sh` has no pattern for Neptune and for vector-index deletion (6 of 8 categories). This is a finding about a controlled file; a change is a constitutional diff for the owner and `factory-engineer`, not made here |

The other seven failures are unchanged: E01, E02, K01, K02 (synthetic or example strings, see [v1-secret-hits-verified-20261128.md](v1-secret-hits-verified-20261128.md)), M01, M02 (manifest over the 200 KB reader limit, owner decision to keep) and P01 (phase 01 to 03 report formats).

## Reading

Adding the phase 15 to 17 evidence folders made two more checks due and exposed two real gaps (G03 and R03); it did not create them. The score is advisory and is not the grade. No criterion, scanner or grader file was changed.
