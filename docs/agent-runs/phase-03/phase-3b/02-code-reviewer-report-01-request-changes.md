VERDICT: REQUEST_CHANGES

Source transcription, coverage, ownership, planner refusal and byte limits all hold. The validator does not hold. Non-mapping values get past structural validation, which can yield exit 0, erase blockers or carry fabricated values. The docs and report claim guarantees the code does not provide.

All findings come from reading the code and tracing it by hand. I ran nothing, so the orchestrator should replay the failure inputs after repair.

## HIGH

**H1. `datasets` as a non-mapping gives structural PASS and exit 0, the "every source READY" code.**
- File: /home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:269, :324-325, :1057, :1148
- Failure input: change the manifest's `datasets:` block to `datasets: x` or `datasets: [dblp]`.
- Trace: `run()` skips `MISSING_SOURCE` and `check_dataset` because of the `isinstance` guard, and `check_scope` also skips. `compute_readiness` returns `{}`, and `all()` over an empty result is True.
- Impact: the output reads PASS, "ASSIGNMENT FIELDS: 17 of 17 present per source" (printed unconditionally) and EXIT CODE 0, with no source evaluated. Exit 3 is not guaranteed to be distinct, and READY is reachable with no facts. `test_malformed_input_never_computes_ready` pins `{}` and never checks the exit code. On the same input, the planner crashes with a TypeError.
- Owner: dataset-engineer

**H2. A non-empty string or a falsy value erases every shared blocker.**
- File: /home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:437-442, :1060, :1070-1074
- Failure input 1: `shared_prerequisites: "none"` or `shared_prerequisites: 0`. `check_decision_entries` skips it and readiness uses `[]`. All five SP-* blockers vanish for all four sources, with no issue raised.
- Failure input 2: `applies_to: [dblp, openalex, crossref, orcd]`. Values are not validated against the sources, so ORCID silently loses that blocker.
- Failure input 3: `unresolved_questions: 0`. Line 1079 treats it as empty.
- Impact: this is what work order section 2 forbids ("not be disguised by a non-empty string"). It also falsifies manifest-schema.md:101.
- Owner: dataset-engineer

**H3. A bare scalar can replace any status-bearing field except `local_sha256`.**
- File: /home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:354-355, :496, :500-502, :508-515
- Failure inputs, each passing structurally:
  - `observed_downloaded_size: 1107081001`
  - `retrieval_date: "2026-11-01"` on a route
  - `expected_source_size: "1 GB"`
  - `schema_version: "2.0"`
  - `published_source_metadata: "not a checksum"`
- Trace: `UNLABELLED_VALUE` and `check_status` fire only on mappings, `_has` checks presence only, and `check_integrity` has no else branch.
- Impact: fabricated sizes and retrieval dates pass with no status, evidence or artifact, which defeats `FABRICATED_LOCAL_CLAIM`. The required "malformed integrity versus explicitly pending" subject is covered only for `local_sha256` and list items.
- Owner: dataset-engineer

## MEDIUM

**M1. A pending decision or license question blocks only while it stays linked.**
- File: /home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:657, :1016, :1079
- Failure input 1: on ORCID routes set `status: APPROVED` (with evidence) and `decision_refs: []`. `DEC-3-ORCID-SAMPLE-ROUTE` stays PENDING and no longer blocks, because readiness never scans `human_decisions`, and the non-empty rule applies only to `PROPOSED_PENDING_DECISION`.
- Failure input 2: delete `unresolved_questions`. It is not a required key, so the ORCID terms questions disappear.
- Impact: in the current manifest DEC-2, DEC-3 and the ORCID position do block. That protection depends on links that can be silently removed.
- Owner: dataset-engineer

**M2. READY does not require real facts, and the repository's own test shows it.**
- File: /home/namkhanh/ScholarChain/datasets/tests/dataset_test_support.py:77-104; /home/namkhanh/ScholarChain/datasets/tests/test_modes_and_readiness.py:171-176; /home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:388-392, :409-413, :427
- Failure input: `make_all_ready`, which exits 0 with no issues. It does the following:
  - clears every prerequisite, decision and license question by citing `00-work-order.txt`, the order that authorizes nothing;
  - sets `retrieval.script` to the dry-run planner;
  - clears evidence with `value: "test value"`;
  - leaves `authorized_limits` at 0/0;
  - leaves OpenAlex and Crossref `schema_version` UNVERIFIED;
  - leaves OpenAlex and ORCID `expected_transfer_size` UNVERIFIED, and `proposed_limits` PROPOSED;
  - leaves ORCID `selected_subset_rule` at PENDING_DECISION.
- Impact: READY proves only that a cited file exists. Pending and unverified fields are not readiness inputs, and READY coexists with zero authorized bytes. The test name "every fact is cleared" and report line 77 are untrue.
- Limit: offline code cannot verify truth. It can still reject the planner as a retrieval script, reject zero limits at READY, and block on the fields above.
- Owner: dataset-engineer

**M3. Omitting `acquisitionMode` from a fixture record turns off all release checks.**
- File: /home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:886-904, specifically :903
- Failure input 1: capture-provenance record 1 with `acquisitionMode` removed and `"releaseId":"2026-annual"` added. After updating the sidecar hash and size, it passes.
- Failure input 2: `"snapshot":"2026-10-14"` or `"releaseId":"manifest.date=2026-10-14"` on an openalex fixture record, none of which carry a mode.
- Failure input 3: a BULK_EXTRACT record that also carries `captureBatchId` is also accepted.
- Impact: an API record can be attributed to a real release, and a fixture can make a real-snapshot claim. This contradicts api-capture.md:16 ("validator enforces this for ... capture fixtures"). The tests mutate only records that already carry a mode.
- Owner: dataset-engineer

**M4. The API release ban checks key names only.**
- File: /home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:593-604
- Failure input 1: append `releaseId` to `capture_identity.record_provenance_fields` on a live_api route. String values are checked only for `snapshot=`.
- Failure input 2: `capture_identity.source_version: "10.13003/nggf-vt1j"`.
- Failure input 3: an artifact with `pin: "manifest.date=2026-10-14"`.
- Impact: the manifest's own API provenance contract can declare a release field and still pass.
- Owner: dataset-engineer

**M5. A wholly fabricated acquisition passes while the stage authorizes zero bytes.**
- File: /home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:547-566, :417-428
- Failure input: the artifact in test_manifest_structure.py:362-378, with `retrieval_evidence: docs/agent-runs/test` (a path that does not exist), `file_sha256: "a"*64` and `byte_size: 1`, plus `COMPUTED_LOCALLY`, under `acquisition_execution: NOT_IMPLEMENTED`.
- Trace: `retrieval_evidence` existence is not checked, `byte_size` and `retrieved_at` are untyped, and `check_stage` never looks at artifacts. A test enshrines this as acceptance.
- Impact: the work order forbids fabricated local checksums and retrieval dates, and `locally_acquired_artifacts` must be empty at this stage.
- Owner: dataset-engineer

**M6. A proposal is labelled as an observation.**
- File: /home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml:687
- Failure input: the entry is `status: OBSERVED_INHERITED`, but its own evidence section reads "linkage evidence levels, a proposal". Addendum line 13 says no technical proposal in sections 2-7 is accepted.
- Impact: this breaks the separation of source facts from proposals.
- Owner: dataset-engineer

**M7. Observations sit inside proposal strings with no evidence or date.**
- File: /home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml:396-398, :390, :402, :524, :562, :757
- Failure input: "Keyless rate observed at 10 req/s", "Public tier observed at 5 req/s", "Anonymous tier observed at 12 req/s", the 100-OR limit, and the $18 estimate. These values match the 3A evidence, but their holders carry PROPOSED status and no `evidence`.
- Impact: this breaks "for each observation, retain its evidence source and observation date".
- Owner: dataset-engineer

**M8. Fixture namespaces are documented but only partly enforced.**
- File: /home/namkhanh/ScholarChain/datasets/samples/README.md:21-27; /home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:906-925, :114
- Failure input 1: a real-form DBLP key such as `conf/sigmod/Smith20`.
- Failure input 2: bare `W2741809807` as `id`.
- Failure input 3: `display_name: "Ada Lovelace"`, which is not in `PERSON_NAME_KEYS`.
- Trace: each passes once the sidecar hash and size are updated. Only iDs, DOIs, URL hosts and three name keys are checked. DBLP key, OpenAlex ID and capture namespaces are not.
- Owner: dataset-engineer

**M9. Documents claim guarantees the code lacks.**
- File: /home/namkhanh/ScholarChain/datasets/schemas/manifest-schema.md:101; /home/namkhanh/ScholarChain/datasets/schemas/api-capture.md:16; /home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:11-13
- Failure input: H1 to H3, M1 and M3 falsify "a non-empty string cannot clear", "validator enforces this for ... capture fixtures", and "computed from those facts".
- Impact: readers get false assurance. Correct these after the code repair.
- Owner: dataset-engineer

## LOW

**L1.** Structurally passing input crashes the planner: `stage: x` or `planned_acquisition_routes: x` gives a TypeError traceback at plan_acquisition.py:95 or :115 and exit 1, which is the "invalid manifest" code. An unhashable `status: [x]` or `verification: [x]` crashes the validator at validate_manifest.py:363 or :402. Owner: dataset-engineer.

**L2.** If one mode is READY and the other BLOCKED, line 1102 drops the route blockers. The planner then prints BLOCKED with "none specific to this mode" (plan_acquisition.py:85-89). This is not reachable today. Owner: dataset-engineer.

**L3.** Any file named `README.md` or `.gitkeep` under `datasets/samples/` skips registration and classification (validate_manifest.py:970). Real records in `datasets/samples/real/README.md` pass, and test_samples.py:376 relies on this exemption. Owner: dataset-engineer.

**L4.** The record cap can be evaded, though byte limits cannot:
- Wrapping XML records in one child counts as 1 (`len(list(root))`, line 849).
- `sourceType` and fixture `source` are not checked against the four sources, so invented buckets each get 20.

Owner: dataset-engineer.

**L5.** LICENSES.md:5 says each unresolved question blocks readiness. The real-sample question at LICENSES.md:77 is in no manifest blocker. Report line 132 discloses this, but LICENSES.md does not. Owner: dataset-engineer.

**L6.** "All quotes" in report line 102 is overstated. The transcription test checks only `quote` keys, not quotes in `statement` or `scope`, such as manifest:170 and :681. I found those two accurate by hand. Report line 77 is overstated per M2. The report is preserved as issued, so record corrections in a repair report. Owner: dataset-engineer.

**L7.** `verification/` is not all "raw stdout and stderr with exit statuses" as README.md:26 says:
- 11-git-state.txt has no exit statuses, a filtered status command "(datasets, others)", and an unlabelled final line.
- 10-network-import-scan.txt shows "$ grep network imports", not the actual command.

Owner: orchestrator.

**L8.** manifest:320 cites only the addendum path, and "190 M" appears nowhere in that file. The value is correct in report 03, and the section text names it. Owner: dataset-engineer.

**L9.** Weak tests:
- `test_default_pyyaml_would_accept_the_duplicate` exercises only PyYAML.
- `test_the_constants_are_the_stage_bounds` and `test_the_exit_codes_are_distinct_and_documented` pin constants.
- `test_a_downloader_is_not_defined` inspects function names in the planner only.
- No test feeds a wrong-typed required section, which is why H1 to H3 survived 166 passing tests.

Owner: dataset-engineer.

## Observations, not defects

- **Network:** `socket` is used only in `mock.patch` targets at test_cli_and_offline.py:237-238. `subprocess` only runs `sys.executable -B <script>` with fixed script paths and no shell. Nothing opens a socket, and the scripts import no network module. The AST banlist omits `_socket` and some `os.exec*` forms, which is minor.
- **Refusal:** flags are checked before any read. `allow_abbrev=False` is set. `--dry-run --download` and `--execute` with a bad manifest both give 4. `--exec`, `--execute=1`, `-- --execute` and `--source=--execute` end in exit 2 with no plan.
- **ETags:** none is described as a checksum. The validator cannot detect an unquoted S3 ETag relabelled as `kind: MD5`.
- **ORCID terms:** LICENSES.md:53 "permitted by CC0 as observed" sits beside "no legal conclusion" (line 3), but it matches the addendum's table.

## Checks that passed

1. **Coverage:** all 17 spec fields are present for all four sources, and work order sections 2-4 are present. All eight test subjects exist, with the gaps noted in H3 and M3.
2. **Ownership:** only `datasets/**` and orchestrator evidence changed. There are no core record definitions, thresholds or match policy. Scala boundary is untouched.
3. **Source facts:** every MD5, ETag, byte size, record count, identifier, URL and quote I spot-checked matches the evidence. C1, C2, C3, C4 and C13 are reflected. Nothing invented was found. No "freshly verified" claim exists, and no overlap percentage is stated.
4. **Fixtures:** they contain no real-person or real-identifier content I could find. Record counts 7/5/6/5 and 21,835 bytes are correct. Labels fail on mismatch, and real samples remain allowed under `REAL_SOURCE_SAMPLE`.
5. **Report arithmetic:** test counts 25+55+35+51=166 match the test definitions and run output. Blockers 14/24/22/27 match. 24 files, 16 digests and 5 sizes are correct. Scratch files named in the index exist.

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: Phase 3B-REVIEW, read-only adversarial review at c7270331d0036144fdc1c041a2ad003277799d5d
FILES CREATED: None
FILES MODIFIED: None
COMMANDS RUN: None. Read, Grep and Glob only.
TEST RESULTS: Not run by me. Supplied output shows Ran 166 tests, OK, exit 0.
VALIDATION RESULTS: Supplied validator exit 3, planner exit 0, refusals exit 4. Findings verified by code tracing, not execution.
ASSUMPTIONS: argparse behaviour and Python set-membership TypeError are stated from language knowledge, not observed here.
RISKS: Repeating the gate without repair leaves exit 0 and blocker erasure reachable. Passing tests do not cover wrong-typed sections.
MANUAL ACTION REQUIRED: None from this review. Human manifest review stays after repair.
BLOCKED-ON OWNER: dataset-engineer for all findings except L7; orchestrator for L7.
BLOCKED-ON EVIDENCE: Findings H1 to L9 above.
NEXT GATE: dataset-engineer repair within datasets/**, orchestrator rerun with replay of these inputs, then code-reviewer re-review.
```

Reviewed files:
- /home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml
- /home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py
- /home/namkhanh/ScholarChain/datasets/scripts/plan_acquisition.py
- /home/namkhanh/ScholarChain/datasets/tests/dataset_test_support.py
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-03/phase-3b/01-dataset-engineer-report.md
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-03/README.md
