# dataset-engineer report (Phase 3E preparation): BLOCKED-ON human evidence decisions

Archived by the orchestrator from the subagent's final report. Subagent output; not a human record. Raw outputs are in files `03` to `10`. Which model the subagent ran on is not known.

```text
STATUS: BLOCKED-ON (preparation COMPLETE; the DBLP route stays BLOCKED by specific evidence gaps; no execution attempted)
OWNER: dataset-engineer
WORK ORDER: Phase 3E preparation (tasks A to E)

SUMMARY: manifest, execution order, flaky-test fix and dependent test updates done. DBLP bulk_extract still computes BLOCKED with 5 blockers; the downloader would refuse before any network use. Validator and downloader not weakened or worked around. `acquire_dblp.py --execute` not run. No network request. datasets/cache does not exist. `git check-ignore -v datasets/cache/dblp/2026-10-03/dblp-2026-10-03.xml.gz` matched .gitignore:104:/datasets/cache/.

GATES STILL FAILING (5 distinct blockers)
1. download_rate_limits (UNVERIFIED). No independently verified numeric DROPS limit exists; none invented. Mitigation (sequential, no retries, stop on HTTP 429) is recorded in proposed_limits. The validator offers no honest clearing status: OBSERVED_DOCUMENTED needs a documented limit (validate_manifest.py check_status ~L726-732; ROUTE_READINESS/ACQUISITION_CLEARED L110); RESOLVED_AT_ACQUISITION is rejected for this item (ACQUISITION_RESOLVED_ITEMS L111-119; check_route ~L1212-1217). Needs a human decision.
2. dblp_copyright_page_text (UNVERIFIED). Item asks for page text; supplied research gives only a one-sentence reported summary (CC0), no verbatim text. Summary recorded under bulk_data_terms as OBSERVED_DOCUMENTED with attribution. Judgment call for the human; one edit would clear it if they decide the summary suffices.
3. Distribution route dblp-dtd (PROPOSED). Supplied research covers the DROPS artifact page, not the storage URL. _item_blockers clears a distribution route only by OBSERVED_INHERITED, OBSERVED_DOCUMENTED or OBSERVED_LOCALLY.
4. Distribution route dblp-dtd-md5-sidecar (PROPOSED). Nothing covers the .md5 URL.
5. retrieval CODE_PRESENT_NOT_AUTHORIZED. To change to IMPLEMENTED only after 1-4 truthfully clear.

CLEARED for DBLP: stage gate IMPLEMENTED (8 requests, 1107094320 bytes); SP-EXECUTION-PATH, SP-ACQUISITION-WORK-ORDER, SP-PERSONAL-DATA-POSITION SATISFIED; DEC-2 DECIDED; license question DECIDED; dataset- and route-level subset rule, incremental strategy, destination, proposed_limits DECIDED; route APPROVED; SP-RAW-BUCKET n/a to LOCAL_CACHE; work order valid (dblp-2026-10-03-phase-3e, 4 HEAD, 4 GET, 1107094320 bytes).
OpenAlex (20 blockers), Crossref, ORCID remain BLOCKED by their own gates (including SP-RAW-BUCKET). S3/cloud gates unchanged.

FILES CREATED: datasets/acquisition-orders/dblp-2026-10-03.yaml (order_id dblp-2026-10-03-phase-3e; release 10.4230/dblp.xml.2026-10-03; destination datasets/cache/dblp/2026-10-03/; issued_by human delegated through the submitted work order; ISSUED; 4 HEAD, 4 GET, 1107094320 bytes; authorization_evidence docs/agent-runs/phase-03/phase-3e/00-work-order.txt sha256 bc337652dd0b915faa33677f4b10e36751b49ae63ccc75893bc315a6318defcf, verified by sha256sum).
FILES MODIFIED (datasets/): dataset-manifest.yaml; schemas/manifest-schema.md; LICENSES.md; tests: test_acquire_dblp.py (flaky run-ID test replaced + 3 manifest-state assertions), test_manifest_structure.py, test_local_destination.py, test_cli_and_offline.py, test_modes_and_readiness.py, test_review2_regressions.py, test_review_regressions.py (updated minimally because the real manifest moved from the pre-authorization state).
Production scripts (validate_manifest.py, acquire_dblp.py, plan_acquisition.py, dblp_http_transport.py) unchanged; hashes identical before and after.

MANIFEST RECORDS: decisions use verification HUMAN_WORK_ORDER citing 00-work-order.txt, worded "DECISION DELEGATED BY THE HUMAN through the Phase 3E work order". Page facts (CC0, privacy summary, gzip MD5, DTD MD5) recorded as OBSERVED_DOCUMENTED / RECORDED_DOCUMENTATION_READ citing 01-supplied-external-research.md, text stating SUPPLIED EXTERNAL RESEARCH reported by ChatGPT, not read by Claude or the human; no verbatim text, curl output or timestamps; privacy page's abridged non-binding nature preserved. 3A Anubis failures unchanged and distinguished (LICENSES.md and question text). Profile stays PROPOSED (validator requires it); acceptance recorded under proposed_limits (DECIDED), stage limits and the order file. DEC-2 records the complete pinned compressed release, no refresh or incremental acquisition, sampling later.

TEST FIX (D): test_run_ids_have_the_exact_format_and_do_not_depend_on_the_clock: regex ^dblp-run-[0-9a-f]{32}$, run_id_scheme random-128bit-hex-v1, no T..Z timestamp pattern, same random source with frozen clocks of different timestamps gives the same id, different sources give different ids, filename and record agree. No probabilistic assertions; no production change.

COMMANDS RUN (owner-reported)
- unittest -p test_acquire_dblp.py: 67 tests OK, exit 0 (an earlier iteration had 3 manifest-state failures before the test updates).
- python3 -B -m unittest discover -s datasets/tests -p 'test*.py': 355 tests OK, exit 0 (an earlier iteration had 8 manifest-state failures, then 0 after test updates and doc edits). stderr in file 05 shows "Ran 355 tests in 48.129s / OK".
- validate_manifest.py: structural PASS, 17/17 assignment fields; dblp BLOCKED (5), openalex BLOCKED (20), crossref and orcid BLOCKED; exit 3 (documented structural-pass, sources-BLOCKED code).
- acquire_dblp.py (dry run, with and without --work-order, no --execute): exit 0. plan_acquisition.py --source dblp --mode bulk_extract: exit 0.
- sha256 list before and after the final run identical (files 03, 04). datasets/LICENSES.md hash a03ffafa44be992b089b518a81e6fde86d6f2b205c543f03244e4d479a6d8c60 taken at the end (edited before the final run; not part of the 25-entry lists).

ASSUMPTIONS AND RISKS (as reported)
- Stage IMPLEMENTED with limits 8 and 1107094320 is required by the validator for any positive limit; it does not make any route READY.
- The three shared prerequisites are SATISFIED formally for all four sources (schema allows one status); statements scope them to DBLP's local cache and ONE acquisition; other sources stay blocked by independent gates. A reviewer should confirm.
- The OBSERVED_DOCUMENTED / RECORDED_DOCUMENTATION_READ label does not encode who read the pages; attribution lives only in text fields. A reviewer should decide whether that is acceptable.
- The validator accepts the order file structurally only; it cannot confirm human issuance, and the required APPROVE verdict cannot be checked by the manifest.
- Tests changed now pin Phase 3E state.

MANUAL ACTION REQUIRED: human decision on gaps 1-4 (e.g. supply a documentation read of a DROPS rate or terms page, or decide how the schema treats an absent rate limit; supply observations or an acceptance route for the two DTD storage URLs; decide whether the CC0 summary satisfies dblp_copyright_page_text).
BLOCKED-ON OWNER: human (evidence decisions for items 1-4). A validator-rule change would need whoever owns that decision; none made.
NEXT GATE: human resolves blockers, then re-run validator and dry run; only after the route computes READY and the code-reviewer verdict is APPROVE should the one --execute run.
```
