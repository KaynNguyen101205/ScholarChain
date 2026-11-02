Phase 3B-REPAIR-02 is done for N1-N9 and both remainders, and its gate passes. All four sources are still BLOCKED, and nothing was acquired. Phase 3 is not complete, code-reviewer has not re-reviewed this, and `datasets/.repair-baseline/` still needs a human to delete it.

```text
STATUS: COMPLETE for Phase 3B-REPAIR-02 findings and gate; human cleanup still open; Phase 3 not complete
OWNER: dataset-engineer
WORK ORDER: Phase 3B-REPAIR-02, at c7270331d0036144fdc1c041a2ad003277799d5d
FILES CREATED: 1, datasets/tests/test_review2_regressions.py
FILES MODIFIED: 9, listed below
COMMANDS RUN: Listed under Gate results
TEST RESULTS: Ran 247 tests, OK. 247 ok, 0 failed, errored, or skipped. Exit 0.
VALIDATION RESULTS: Structural PASS, 17 of 17 fields per source. Readiness BLOCKED for 4 of 4 sources. Validator exit 3.
ASSUMPTIONS: Listed under Judgment calls for review
RISKS: Listed under Not fixed, and known limits
MANUAL ACTION REQUIRED: Human deletes datasets/.repair-baseline/ after re-review, before any staging
BLOCKED-ON OWNER: human for the cleanup; orchestrator for N10
BLOCKED-ON EVIDENCE: 06-code-reviewer-report-02-request-changes.md, N10 and item 5
NEXT GATE: Orchestrator rerun and replay, then code-reviewer re-review
```

## Gate results

All commands ran from `/home/namkhanh/ScholarChain`.

| Check | Command | Exit | Result |
|---|---|---|---|
| Validator | `python3 -B datasets/scripts/validate_manifest.py datasets/dataset-manifest.yaml` | 3 | Structural PASS, all BLOCKED |
| Planner | `python3 -B datasets/scripts/plan_acquisition.py --dry-run` | 0 | Plan printed, 4 sources |
| Refused | same script with `--execute` | 4 | Refused |
| Refused | same script with `--download` | 4 | Refused |
| Refused | same script with `--allow-download` | 4 | Refused |
| Unit tests | `python3 -B -m unittest discover -s datasets/tests -v` | 0 | Ran 247 tests, OK |
| Sample sizes | `find datasets/samples -type f -printf ...` | Not captured | 22,807 bytes total, largest file 5,865, 8 files |
| Syntax | `ast.parse` over all 10 `.py` files, under `python3 -B` | 0 | All parse. No shell scripts were added |
| Bytecode | `find` for `__pycache__` and `*.pyc`, pruning `.repair-baseline` | Not captured | 0 found |
| Git | `git status --porcelain=v1 -uall`, excluding `docs/agent-runs/phase-03` and `.repair-baseline` | Not captured | 27 entries, 0 outside `datasets/`. HEAD and branch unchanged |

- **Tests per module:**

| Module | Tests |
|---|---|
| `test_cli_and_offline` | 27 |
| `test_manifest_structure` | 54 |
| `test_modes_and_readiness` | 36 |
| `test_review2_regressions` | 28 |
| `test_review_regressions` | 39 |
| `test_samples` | 50 |
| `test_wrong_types` | 13 |

- **Runtime:** 17.5 seconds in the final run, against 33.9 in the Repair 01 gate. An `lru_cache` on the path check accounts for at least part of that, but I did not isolate how much. An earlier run in this repair, before the cache, took 36.8 seconds.
- **Readiness:**

| Source | State | Blockers | After Repair 01 |
|---|---|---|---|
| DBLP | BLOCKED | 19 | 20 |
| OpenAlex | BLOCKED | 27 | 35 |
| Crossref | BLOCKED | 29 | 32 |
| ORCID | BLOCKED | 33 | 36 |

Counts fell because acquisition-time facts no longer block. No source is closer to being acquired in any practical sense.

- **Marker:** still dated 2026-11-01 00:17:06. The Stop hook has not fired so far in this run.

## Per-finding results

Every test name below has the prefix `test_`. Replay outcomes are from in-process runs.

| ID | Fix | Regression test | Replay |
|---|---|---|---|
| N1 | Paths must be canonical before any comparison, or `BAD_PATH`. Retrieval scripts must be regular `.py` files, or `BAD_RETRIEVAL_SCRIPT`. A path counts as existing only if it is a regular file inside the repository. Readiness also rejects these scripts. | `N1_non_canonical_evidence_paths_cannot_bypass_the_non_authorizing_rule`, `N1_a_traversing_script_path_cannot_hide_the_planner`, `N1_a_retrieval_script_must_be_a_real_script_file`, `N1_a_directory_does_not_count_as_an_existing_evidence_file`, `N1_artifact_evidence_paths_are_normalized` | All 4 inputs: exit 1, both `main()`s exit 1 |
| N2 | Total artifact bytes may not exceed `payload_bytes`. The test at `test_manifest_structure.py:364` now sets a positive limit and is renamed. | `N2_an_artifact_cannot_exceed_zero_authorized_bytes`, `N2_an_artifact_at_the_limit_passes_and_one_byte_more_fails`, `N2_artifacts_are_summed_against_the_limit` | Exit 1, `ARTIFACT_EXCEEDS_LIMIT` |
| N3 | Release rule applied to XML element names, attributes, and text, including a partition label anywhere in text. `fileUri` anchored to `s3://${RAW_BUCKET}/<source>/snapshot=<releaseId>/<file>`. | `N3_a_release_attribute_on_an_xml_record_is_rejected`, `N3_release_text_in_an_xml_record_is_rejected`, `N3_file_uri_is_anchored_to_the_full_fixture_form` | 3 inputs: exit 1, `FIXTURE_REAL_SNAPSHOT_CLAIM` |
| N4 | New `OBSERVED_DOCUMENTED` clears a fact with a non-3A citation. New `RESOLVED_AT_ACQUISITION` does not block and cannot hold a value. "The path to READY" added to `manifest-schema.md`. Stub rewritten to use this path. | `N4_a_later_documented_observation_is_accepted_and_clears_the_fact`, `N4_a_documented_observation_needs_a_valid_non_3a_citation`, `N4_a_fact_learned_during_acquisition_does_not_block_but_is_not_known`, `N4_a_pre_acquisition_fact_cannot_be_deferred_to_acquisition`, `N4_post_acquisition_fields_may_defer_and_stay_unknown`, `N4_the_stub_makes_no_false_3a_citation` | Recording `download_rate_limits`: structural PASS, blocker cleared, DBLP still BLOCKED. Real manifest: all BLOCKED |
| N5 | A date on a source time field is exempt from the label rule. Identity fields stay rejected, and so does a non-date such as `2026-annual` on a time field. | `N5_a_source_update_date_is_not_a_release_attribution` | `source_updated_at: 2026-10-14`: no issues |
| N6 | Inline markup allowed inside `title` only, with no keyed element there. | `N6_inline_title_markup_is_accepted` | `<title>a<i>b</i></title>`: no issues |
| N7 | `additional_evidence` cites C13, with a `refinement` beside the verbatim quote. | `N7_the_single_get_quote_cites_its_c13_refinement` | Citation present, and the test confirms the refinement text verbatim |
| N8 | `UNKNOWN_KEY` on dataset entries and routes. A `NOT_PLANNED` route may hold only `mode`, `status`, `reason`. | `N8_a_not_planned_route_cannot_hold_retrieval_values`, `N8_unknown_dataset_and_route_keys_fail` | 2 inputs: exit 1 |
| N9 | Added the gate: `real_samples` must be empty until execution is `IMPLEMENTED`. Documented with the reason. Real samples stay allowed afterwards. | `N9_a_real_sample_fails_before_acquisition_execution_exists` | Exit 1, `REAL_SAMPLE_BEFORE_EXECUTION` |
| M8 remainder | List string values are now checked. | `M8_remainder_list_valued_author_strings_are_checked` | `"authors":["Ada Lovelace"]`: exit 1 |
| L4 remainder | Documented in `samples/README.md`: attribute-only children and arrays inside a JSONL object count as one record, and byte limits are the hard bound. | None; documentation | Not applicable |

**Replay coverage:** manifest inputs went through both real `main()` functions with the manifest text held in memory. Fixture inputs (N3, N6, N9, M8) went through `validate_document` with in-memory samples, not through `main()`, because `main()` reads samples from disk. The planner uses the same structural-pass gate. The "main v=" figures my replay printed for those rows were just the result exit code, so treat them that way. These replays ran before two small later changes, removal of a redundant check and one added test input, and were not repeated afterwards. The regression tests covering the same inputs did pass in the final gate.

## Regressions fail on Repair 01

I wrote the tests before changing any code, so the code on disk was Repair 01, and ran them directly. No copies or temporary files were needed.

- The first run contained a false failure of mine: I assumed a list index, so several N4 tests failed on my own assertion. I fixed that and reran before touching the code.
- On that rerun, the 24 tests with N or M8-remainder names each failed, 23 by assertion and 1 by `KeyError`, for the intended reasons. The `not found in set()` results mean the old code accepted the input.
- 3 tests passed on Repair 01, because they guard against over-correcting. I renamed them `test_guard_*`.
- A fourth guard, `test_guard_markup_outside_a_title_is_still_rejected`, and the `../README.md` input were added after the fix, so neither was run against Repair 01.

**Mutation check:** 25 mutations were run in memory, excluding the sweep and CLI modules. 22 were caught first and 3 survived:

- **Redundant check:** the per-artifact limit check could never fire alone, so I removed it.
- **Missing test input:** the other two needed new test cases.

The remaining mutants and the replacement are now caught. The 3 reruns used only `test_review2_regressions`. The other 22 were not rerun against the final tests.

## Judgment calls for review

1. **Status reclassification:** in the manifest, 15 statuses moved from `UNVERIFIED` to `RESOLVED_AT_ACQUISITION`: 10 evidence items, 4 `expected_transfer_size` fields, and OpenAlex `schema_version`. This changes classification, not source facts, but it is my call. A reviewer may want some moved back, especially `requester_pays_2026_object_key` and `individual_file_urls`, which need an approved network step rather than a payload.
2. **Items left UNVERIFIED:** documentation-readable facts stay `UNVERIFIED`, including Crossref and ORCID `schema_version`, because they can be learned before acquisition.
3. **Deferral allowlist:** `RESOLVED_AT_ACQUISITION` is accepted on evidence items only from `ACQUISITION_RESOLVED_ITEMS`, a constant in the validator. Without that, any unverified fact could be deferred past READY.
4. **N9:** I chose the one-line gate over documentation only. A real sample cannot exist without an acquisition, and the rule lifts once execution is `IMPLEMENTED`.
5. **N2:** only the total is checked, since one oversized artifact always breaks the total. The failure therefore names `datasets`, not the single artifact.
6. **Default path check:** it now requires a regular file. A directory no longer counts as existing evidence.

## Not fixed, and known limits

- **N10:** orchestrator-owned, left alone.
- **Older unrelated evidence:** a `phase-02` file still passes as a citation, including for artifact `retrieval_evidence`. The validator does not read cited files, and I did not widen the denylist. This is now stated in `manifest-schema.md`.
- **Symlinks:** a symlink inside the repository pointing at a 3B file passes the denylist, because the comparison is on the canonical string. The check does stop links that resolve outside the repository. This limit is not documented in the schema notes.
- **L4:** attribute-only records and arrays inside a JSONL object remain counted as one, and byte limits bound them.
- **Earlier limits stand:** deleted non-required entries, pattern-based checks, and ETag relabelling.

## Corrections to my Repair 01 report

1. **"Clearance cannot cite 3A or 3B" was false.** Path traversal bypassed it (N1). Likewise "The retrieval script cannot be the planner".
2. **"Any artifact fails while execution is NOT_IMPLEMENTED" was true but incomplete.** Changing one stage value let a fabricated artifact pass under zero authorized bytes (N2).
3. **"Release keys rejected on every fixture record" covered JSONL only.** XML was outside the rule (N3), and the `fileUri` exception used a substring match.
4. **READY reachability was overstated.** The stub reached READY only through a false 3A citation, and no honest path existed. My report and `manifest-schema.md` did not say so (N4).
5. **"Fix the class" was incomplete for H3.** Required fields were fixed, but unknown keys and `NOT_PLANNED` routes were not reachable by the checks (N8).
6. **M7 restored pre-C13 wording** without showing the refinement (N7).
7. **Mutation results:** "all 42 caught" again gave false comfort. None of those mutants tested path form, limits, or XML release checks.
8. **Superseded figures:** 219 tests is now 247, 22,362 sample bytes is now 22,807, and blockers are as shown above.

## Source facts

No source fact changed except N7, which adds a citation and refinement beside an unchanged quote.

## Files

Under `/home/namkhanh/ScholarChain/datasets/`:

- **Created:** `tests/test_review2_regressions.py`
- **Modified:**
  - `dataset-manifest.yaml`
  - `samples/README.md`
  - `schemas/manifest-schema.md`
  - `schemas/api-capture.md`
  - `scripts/validate_manifest.py`
  - `tests/dataset_test_support.py`
  - `tests/test_manifest_structure.py`
  - `tests/test_modes_and_readiness.py`
  - `tests/test_samples.py`

`scripts/plan_acquisition.py` needed no change.

## Disclosures

- **`.repair-baseline`:** not touched. It still holds 76 files, and none is newer than `test_review_regressions.py`. That comparison is a reasonable check, not proof. `replay.py` was not run.
- **Temporary files:** none created. No `tempfile` use, no scratch files, no recursive deletion by any route.
- **Background tasks:** no command this run was moved to the background, so no tool output files were written.
- **Not performed:** network use, downloads, installs, MCP, sbt, AWS, Terraform, staging, commits, pushes, subagent calls, or edits to `docs/**`, hooks, or the marker.
