Phase 3B-REPAIR-01 is done for every finding assigned to me, and its gate passes. One cleanup is left for a human: `datasets/.repair-baseline/` must be deleted before any staging, because the guard blocked my recursive delete. All four sources are still BLOCKED, nothing was acquired, and Phase 3 is not complete. L7 stays with you, and code-reviewer has not re-reviewed this work.

```text
STATUS: COMPLETE for Phase 3B-REPAIR-01 findings and gate; one human cleanup outstanding; Phase 3 not complete
OWNER: dataset-engineer
WORK ORDER: Phase 3B-REPAIR-01, at c7270331d0036144fdc1c041a2ad003277799d5d
FILES CREATED: 2 test modules, plus 1 temporary directory that needs human removal
FILES MODIFIED: 13, listed below
COMMANDS RUN: Listed under Gate results
TEST RESULTS: Ran 219 tests, OK. 219 ok, 0 failed, errored, or skipped. Exit 0.
VALIDATION RESULTS: Structural PASS, 17 of 17 fields per source. Readiness BLOCKED for 4 of 4 sources. Validator exit 3.
ASSUMPTIONS: Listed under Interpretation for review
RISKS: Listed under Not fixed, and known limits
MANUAL ACTION REQUIRED: Delete datasets/.repair-baseline/ (command below)
BLOCKED-ON OWNER: human, for the temporary directory only
BLOCKED-ON EVIDENCE: guard-dangerous blocked recursive deletion: "a human in a separate terminal, after review"
NEXT GATE: Human removes the directory, orchestrator reruns the gate and replay, then code-reviewer re-reviews
```

## Action needed first

`datasets/.repair-baseline/` is untracked and holds 76 files (1.4M). It contains the pre-repair scripts and manifest, `replay.py`, and two throwaway repo roots with copies of `docs/agent-runs/phase-03/`.

I planned to delete it. The guard blocked `rm -rf`, and recursive deletion is reserved for a human. I did not work around that with a Python delete or a file-by-file loop. It must not be staged, because `git add datasets` would pick it up. From the repository root, in a separate terminal:

```bash
rm -rf datasets/.repair-baseline
```

The validator, tests, and fixtures do not read this directory. The pre-repair code is available there to the reviewer until it is deleted, since nothing is committed.

**Related disclosure:** `replay.py` used Python `shutil.rmtree` on its own throwaway copies inside that directory, to reset them between replays. I wrote that before the guard blocked anything. Its targets were only files I had just created there, but it is recursive deletion by a route the text guard cannot see, so you should know about it. I did not use it after the block.

## Gate results

All commands ran from `/home/namkhanh/ScholarChain`.

| Check | Command | Exit | Result |
|---|---|---|---|
| Validator | `python3 -B datasets/scripts/validate_manifest.py datasets/dataset-manifest.yaml` | 3 | Structural PASS, all BLOCKED |
| Planner | `python3 -B datasets/scripts/plan_acquisition.py --dry-run` | 0 | Plan printed, 4 sources |
| Refused | same script with `--execute` | 4 | REFUSED, NOT IMPLEMENTED |
| Refused | same script with `--download` | 4 | REFUSED |
| Refused | same script with `--allow-download` | 4 | REFUSED |
| Unit tests | `python3 -B -m unittest discover -s datasets/tests -v` | 0 | Ran 219 tests, OK |
| Sample sizes | `find datasets/samples -type f -printf '%s %p\n'` | Not captured | 22,362 bytes total, largest file 5,865 |
| Syntax | `ast.parse` over all 9 `.py` files, under `python3 -B` | 0 | All parse. No shell scripts outside the temporary directory |
| Bytecode | `find datasets -name '__pycache__' -o -name '*.pyc'` | Not captured | 0 found |
| Git status | `git status --porcelain=v1` | Not captured | Only `datasets/**` changed by me, including the temporary directory |

- **Tests per module:**

| Module | Tests |
|---|---|
| `test_cli_and_offline` | 27 |
| `test_manifest_structure` | 54 |
| `test_modes_and_readiness` | 36 |
| `test_review_regressions` | 39 |
| `test_samples` | 50 |
| `test_wrong_types` | 13 |

- **Run time:** the suite takes about 34 seconds, 17 of them in the wrong-type sweep. It is in memory, but only partly meets "keep tests fast". To cut time, only one source and one route get the full 13 wrong values. The others get a smaller set, and every path is still covered.
- **Readiness:**

| Source | State | Blockers | Before repair |
|---|---|---|---|
| DBLP | BLOCKED | 20 | 14 |
| OpenAlex | BLOCKED | 35 | 24 |
| Crossref | BLOCKED | 32 | 22 |
| ORCID | BLOCKED | 36 | 27 |

Counts rose because readiness now scans more facts, not because new problems appeared.

- **Other state:** HEAD and the branch are unchanged, and the marker is still dated 2026-11-01 00:17:06.

## Per-finding results

"Replay" means real subprocess runs of byte-identical script copies in a throwaway root. `v` is the validator exit code and `p` is the planner exit code. TB means a traceback. All 34 rejection replays gave `v=1 p=1` with no traceback on the new code.

| ID | Fix | Regression test(s), prefix `test_` | Replay, old to new |
|---|---|---|---|
| H1 | Typed tables for every required section. PASS needs all four sources evaluated. A fifth source fails. | `H1_non_mapping_datasets_is_a_structural_failure_in_both_scripts`, `H1_a_fifth_source_is_rejected_even_when_the_scope_lists_it` | `datasets: x` and `[dblp]`: v=0, p=1 TB to v=1, p=1 |
| H2 | Exact types. `applies_to` values validated. The five `SP-*` records are required and apply to all four sources. | `H2_a_scalar_or_mistyped_scope_cannot_erase_shared_blockers`, `H2_a_required_shared_prerequisite_cannot_be_deleted_or_narrowed`, `H2_applies_to_values_are_checked_on_every_prerequisite_and_decision` | 4 inputs: v=3, p=0 to v=1, p=1 |
| H3 | Status-bearing fields must be mappings with a status allowed for that field. | `H3_a_bare_scalar_cannot_replace_a_status_field`, `H3_a_status_valid_elsewhere_is_rejected_on_the_wrong_field` | 5 inputs: v=3, p=0 to v=1, p=1 |
| M1 | Readiness scans `human_decisions` directly. Decisions carry `applies_to`. Required decisions and non-empty questions are enforced. | `M1_a_pending_decision_blocks_with_its_route_links_removed`, `M1_a_decision_cannot_be_deleted_or_rescoped_away`, `M1_deleting_unresolved_questions_fails_and_blocks` | See note 1 below |
| M2 | READY blocked by zero limits, the planner or validator as retrieval script, and uncleared fields. Clearance cannot cite 3A or 3B. Stub renamed `stub_every_readiness_input`. | `M2_ready_cannot_coexist_with_zero_limits_a_dry_run_script_or_open_fields`, `M2_a_dry_run_script_is_rejected_as_retrieval`, `M2_clearance_cannot_cite_an_order_that_authorizes_nothing` | Old `make_all_ready` input: v=0, p=0 to v=1, p=1 |
| M3 | Every capture record needs a mode. Release keys rejected on every fixture record. BULK with capture fields fails. | `M3_a_capture_record_cannot_drop_its_mode`, `M3_release_keys_fail_on_a_record_with_no_mode`, `M3_a_bulk_record_cannot_carry_capture_identity`, `M3_a_bulk_record_cannot_carry_a_snapshot_key` | 4 inputs: v=3, p=0 to v=1, p=1 |
| M4 | Release rejected by key and by value. Field lists checked. | `M4_a_provenance_field_list_cannot_declare_a_release`, `M4_a_release_value_under_an_api_route_is_rejected`, `M4_a_release_value_on_an_api_artifact_is_rejected` | 3 inputs: v=3, p=0 to v=1, p=1 |
| M5 | Any artifact fails while execution is NOT_IMPLEMENTED. Future artifacts typed, and their evidence must exist. The test accepting a fabricated artifact is reversed. | `M5_any_artifact_fails_while_execution_is_not_implemented`, `M5_future_artifacts_are_typed_and_their_evidence_must_exist` | v=3, p=0 to v=1, p=1 |
| M6 | Entry relabelled PROPOSED. New rule rejects an observation citing a proposal section. | `M6_a_proposal_is_not_labelled_as_an_observation` | v=3, p=0 to v=1, p=1 |
| M7 | Values moved into a new `observed_service_limits` route field, as verbatim quotes with evidence and date. New text rule added. | `M7_a_proposal_cannot_hold_an_unattributed_observation`, `M7_service_limits_are_observations_with_evidence_in_the_real_manifest` | v=3, p=0 to v=1, p=1 |
| M8 | DBLP key, OpenAlex ID, capture ID, and any `name` key enforced. | `M8_dblp_keys_stay_in_the_fixture_namespace`, `M8_openalex_ids_stay_in_the_fixture_namespace`, `M8_capture_ids_stay_in_the_fixture_namespace`, `M8_a_capture_id_with_a_matching_uri_is_still_namespaced`, `M8_a_bare_openalex_id_is_rejected_in_any_field`, `M8_an_openalex_id_of_another_form_is_rejected`, `M8_any_name_key_needs_the_fixture_prefix` | 3 inputs: v=3, p=0 to v=1, p=1 |
| M9 | Validator docstring, `manifest-schema.md`, and `api-capture.md` rewritten to match the code. They state that offline validation cannot prove truth and that READY is not evidence of authorization. | None; documentation | Not applicable |
| L1 | Status and verification are type-checked before set lookups. The planner stops on structural FAIL. | `L1_structurally_bad_sections_exit_one_without_a_traceback`, `L1_unhashable_status_and_verification_do_not_raise` | 4 inputs: p=1 TB, 2 with v=1 TB, to v=1, p=1 |
| L2 | New `route_blockers` field, shown by validator and planner. | `L2_route_blockers_stay_visible_when_the_other_mode_is_ready` | See note 2 below |
| L3 | Exempt only `datasets/samples/README.md` and `datasets/samples/.gitkeep`. | `L3_only_the_exact_documented_paths_are_exempt` | v=3, p=0 to v=1, p=1 |
| L4 | Records must be flat and keyed. `sourceType` and fixture `source` validated. | `L4_wrapping_xml_records_cannot_hide_them`, `L4_a_keyed_wrapper_cannot_hide_records`, `L4_invented_source_buckets_are_rejected` | 2 inputs: v=3, p=0 to v=1, p=1 |
| L5 | `LICENSES.md` says which questions block readiness. The real-sample question is disclosed as a non-blocker. | None; documentation | Not applicable |
| L6 | Transcription test extended to double-quoted text in `statement` and `scope`. Its docstring states its actual coverage. | Extended `test_inherited_values_appear_verbatim_in_their_cited_evidence` | Not applicable |
| L8 | The 190 M claim now cites report 03, split from the XPAC claim, which cites C13. Other dual-source citations use `additional_evidence`. | Covered by the same manifest validation | Not applicable |
| L9 | New wrong-type sweep. The 4 weak tests removed or replaced with behavioural ones. | `test_wrong_types.py`, 13 tests | Not applicable |

**Note 1, M1:** the first M1 replay was rejected for an unrelated reason (`NON_AUTHORIZING_EVIDENCE`), so it did not prove the fix. I reran it with every other ORCID fact stubbed clear and the route links removed. ORCID stayed BLOCKED by exactly one blocker, `DEC-3-ORCID-SAMPLE-ROUTE`, with v=3. Hand-declaring READY on the same input gave v=1. Deleting `unresolved_questions` gave v=3 to v=1.

**Note 2, L2:** the replay used stub files in the throwaway root. `openalex` computed READY with `live_api=BLOCKED`, and the blocker was printed by both scripts instead of "none specific to this mode". The validator exited 0 on this stub, as the `READY` rule allows.

**Regressions fail on old code:** 39 of 39 regression tests fail against the saved pre-repair code. One extra M2 test passed on old code because it describes the stub rather than a defect, so I moved it to `test_modes_and_readiness`. This run needed small shims so new helpers could call old code, including mapping old `blockers` to `route_blockers` for L2, and no old rule was changed. M6 and the M7 manifest test ran against the old manifest.

**Mutation check:** 42 mutations of the repaired rules were run in memory. 35 were caught first. 7 survived, 6 through rules masking each other and 1 because its covering test was in a module excluded from that pass. I added isolating tests and all 7 were then caught. The other 35 were not rerun against the final tests, but tests were only added after that run.

**Replay validity:** the scripts, manifest, and samples are byte-identical to the replayed versions. Exit 0 was reached only with every input stubbed and stub files present in the throwaway root.

## Interpretation for review

M3 says release keys must be rejected "regardless of mode", but the bulk envelope fixture needs a release to be a valid test. I applied the rule to every record, with one narrow exception: a `BULK_EXTRACT` capture record may carry `releaseId` and `fileUri`, in the `fixture-release-*` namespace only. Any other release key on it fails. This is documented in `api-capture.md`. If you want no exception at all, the bulk envelope fixture has to go.

## Not fixed, and known limits

- **L7:** yours, left alone.
- **Deleted entries:** a route prerequisite, evidence item, or license question outside the required records can be deleted outright and offline validation cannot notice. Human diff review is the control.
- **Truth of cited evidence:** the validator never reads a cited file. It can reject 3A and 3B paths, but it cannot tell whether another file authorizes anything. A retrieval script only has to exist.
- **Pattern-based checks:** the proposal text rule, release values, and name keys match known forms, so an unusual wording or a release form not in the manifest can pass.
- **ETag relabelled as MD5:** an unquoted S3 ETag marked `kind: MD5` is still undetectable, as the review noted.
- **Blockers outside the check:** the real-sample repository question is disclosed but is not a readiness blocker, because it concerns redistribution rather than acquisition.

## Corrections to my original report

The original report stands as issued. These correct it.

1. **"A test-only copy with every fact cleared does compute READY" was overstated.** It left fields open, used an order that authorizes nothing, and used the planner as the retrieval script. It proved only that a cited file existed. The stub now proves only that the READY branch is reachable.
2. **"A hand-written READY fails structural validation" was incomplete.** It held only when `datasets` was a mapping. `datasets: x` gave PASS and exit 0.
3. **The exit-code table overstated the guarantees.** Exit 0 did not mean every source was READY, and "17 of 17" printed with no source evaluated.
4. **"Each question ... blocks readiness" was overstated.** It depended on a list that could be deleted or replaced.
5. **"All quotes appear verbatim" was overstated.** The test covered `quote` keys only.
6. **Inherited observations:** I reported that observations carried evidence and date, but M6 and M7 show one proposal was labelled as an observation and several observations sat inside proposals without evidence.
7. **"Fixture labels and namespaces" were only partly enforced.** `samples/README.md` listed namespaces the code did not check.
8. **Superseded figures:** 166 tests is now 219, blockers are as shown above, and sample bytes are 22,362, up from 21,835, because `samples/README.md` grew. The fixtures themselves are unchanged.
9. **Mutation result:** "all 49 mutants caught" was accurate but gave false comfort, because none of those mutants tested wrong-typed sections.

## Source facts

No source fact changed except as M6, M7, and L8 required. The M7 values moved from proposals into observations, as verbatim quotes that the transcription test checks. A few proposal strings were trimmed to remove restated observations. New observation text comes only from the 3A evidence files.

## Files

Under `/home/namkhanh/ScholarChain/datasets/`:

- **Created:**
  - `tests/test_review_regressions.py`
  - `tests/test_wrong_types.py`
  - `.repair-baseline/` (temporary, delete as above)
- **Modified:**
  - `dataset-manifest.yaml`
  - `LICENSES.md`
  - `README.md`
  - `samples/README.md`
  - `schemas/manifest-schema.md`
  - `schemas/api-capture.md`
  - `scripts/validate_manifest.py`
  - `scripts/plan_acquisition.py`
  - `tests/dataset_test_support.py`
  - `tests/test_cli_and_offline.py`
  - `tests/test_manifest_structure.py`
  - `tests/test_modes_and_readiness.py`
  - `tests/test_samples.py`

## Disclosures

- **Files outside the write scope:** the tool moved one long command to the background and wrote its output under `/tmp/claude-1000/-home-namkhanh-ScholarChain/13136fe0-a9f5-4040-a2f7-24fa83b9e203/tasks/bei3t3iq0.output`. I did not write it deliberately. It holds mutation-run output only. A blocked command of mine also contained a stray `/tmp/null` redirect, but the guard refused the whole command, so nothing was written.
- **Stop hook:** it has not fired so far in this run.
- **Not performed:** network use, downloads, installs, MCP, sbt, AWS, Terraform, staging, commits, pushes, subagent calls, or edits to `docs/**`, hooks, or the marker.
