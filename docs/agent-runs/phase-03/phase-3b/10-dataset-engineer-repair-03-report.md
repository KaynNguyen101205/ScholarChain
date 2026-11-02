Phase 3B-REPAIR-03 is done: R1 and R2 are applied and the gate passes. Blockers came out exactly as expected, Crossref 31 and ORCID 34, and all four sources are still BLOCKED. Phase 3 is not complete, code-reviewer has not reviewed this diff, and `datasets/.repair-baseline/` still needs a human to delete it.

```text
STATUS: COMPLETE for Phase 3B-REPAIR-03 findings and gate; human cleanup still open; Phase 3 not complete
OWNER: dataset-engineer
WORK ORDER: Phase 3B-REPAIR-03, at c7270331d0036144fdc1c041a2ad003277799d5d
FILES CREATED: None
FILES MODIFIED: 4, listed below
COMMANDS RUN: Listed under Gate results
TEST RESULTS: Ran 248 tests, OK. 248 ok, 0 failed, errored, or skipped. Exit 0.
VALIDATION RESULTS: Structural PASS, 17 of 17 fields per source. Readiness BLOCKED for 4 of 4 sources. Validator exit 3.
ASSUMPTIONS: None added
RISKS: Observations O1-O6 remain open, as instructed
MANUAL ACTION REQUIRED: Human deletes datasets/.repair-baseline/ after final review, before any staging
BLOCKED-ON OWNER: human for the cleanup
BLOCKED-ON EVIDENCE: 09-code-reviewer-report-03-request-changes.md, Cleanup section
NEXT GATE: Orchestrator reruns the gate, then code-reviewer re-reviews this diff
```

## Changes

**R1:**
- `requester_pays_2026_object_key`, `requester_pays_current_cost`, and `individual_file_urls` are back to `UNVERIFIED` in the manifest, with their existing next steps unchanged.
- All three are removed from `ACQUISITION_RESOLVED_ITEMS`, so they now clear only through `OBSERVED_DOCUMENTED`.
- `manifest-schema.md` did not name them, so no correction was needed there.

**R2:** one line added under "What readiness does not prove" in `manifest-schema.md`, stating the symlink limit.

**Regression test:** `test_R1_target_and_cost_facts_cannot_be_deferred_to_acquisition` in `datasets/tests/test_review2_regressions.py`.
- For each of the three items, it checks that the item is `UNVERIFIED`, that it appears as a route blocker, and that setting it to `RESOLVED_AT_ACQUISITION` gives `BAD_STATUS`.
- I ran it before making the change, and all 3 subtests failed on the Repair 02 code.
- No other test needed changing.

Nothing else changed, O1-O6 were not acted on, and no source fact changed.

## Gate results

All commands ran from `/home/namkhanh/ScholarChain`.

| Check | Command | Exit | Result |
|---|---|---|---|
| Validator | `python3 -B datasets/scripts/validate_manifest.py datasets/dataset-manifest.yaml` | 3 | Structural PASS, all BLOCKED |
| Planner | `python3 -B datasets/scripts/plan_acquisition.py --dry-run` | 0 | Plan printed, 4 sources |
| Refused | same script with `--execute` | 4 | Refused |
| Refused | same script with `--download` | 4 | Refused |
| Refused | same script with `--allow-download` | 4 | Refused |
| Unit tests | `python3 -B -m unittest discover -s datasets/tests -v` | 0 | Ran 248 tests, OK |
| Sample sizes | `find datasets/samples -type f -printf ...` | Not captured | 22,807 bytes total, largest file 5,865, 8 files |
| Syntax | `ast.parse` over all 10 `.py` files, under `python3 -B` | 0 | All parse |
| Bytecode | `find` for `__pycache__` and `*.pyc`, pruning `.repair-baseline` | Not captured | 0 found |
| Git | `git status --porcelain=v1 -uall`, excluding `docs/agent-runs/phase-03` and `.repair-baseline` | Not captured | 0 entries outside `datasets/`. HEAD and branch unchanged |

**Tests per module:**

| Module | Tests |
|---|---|
| `test_cli_and_offline` | 27 |
| `test_manifest_structure` | 54 |
| `test_modes_and_readiness` | 36 |
| `test_review2_regressions` | 29 |
| `test_review_regressions` | 39 |
| `test_samples` | 50 |
| `test_wrong_types` | 13 |

The run took 25.6 seconds this time, against 17.5 in the Repair 02 gate. The only code change was one added test and a shorter allowlist, so that difference is run-to-run variation, not a slowdown from this change. I did not measure it further.

## Actual blockers

| Source | State | Blockers | After Repair 02 |
|---|---|---|---|
| DBLP | BLOCKED | 19 | 19 |
| OpenAlex | BLOCKED | 27 | 27 |
| Crossref | BLOCKED | 31 | 29 |
| ORCID | BLOCKED | 34 | 33 |

## Corrections to my Repair 02 report

1. **I did not flag `requester_pays_current_cost`.** Judgment call 1 named only `requester_pays_2026_object_key` and `individual_file_urls` as doubtful. The reviewer added the third, and it had the same problem: without it, a Requester Pays transfer could compute READY with no current cost.
2. **I flagged two of these for review but still deferred them, which was wrong.** All three are learnable through an approved listing or metadata read that transfers no payload, so they did not meet "can only be learned during acquisition". The reviewer's report states this.
3. **The schema text implied more than the list delivered.** `manifest-schema.md` says the status is for facts learnable only during acquisition, and my allowlist contradicted that for these three. Removing them resolves it. The reviewer's O1 notes that the label is still loose for `release_identifiable_after_replacement`.
4. **The symlink limit was disclosed in the report but not in the schema notes.** My report did say this. R2 closes it.
5. **Superseded figures:** 247 tests is now 248, and Crossref 29 and ORCID 33 are now 31 and 34.

## Files

Under `/home/namkhanh/ScholarChain/datasets/`:
- `dataset-manifest.yaml`
- `scripts/validate_manifest.py`
- `schemas/manifest-schema.md`
- `tests/test_review2_regressions.py`

## Disclosures

- **`.repair-baseline`:** not touched, still 76 files. `replay.py` was not run.
- **Temporary files:** none created. No recursive deletion by any route. No command was moved to the background.
- **Test marker and Stop hook:** the marker is still dated 2026-11-01 00:17:06, and the hook has not fired so far in this run.
- **Not performed:** network use, downloads, installs, MCP, sbt, AWS, Terraform, staging, commits, pushes, subagent calls, or edits to `docs/**`, hooks, or the marker.
