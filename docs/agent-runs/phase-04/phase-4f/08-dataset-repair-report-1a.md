# 4F step 1a repair: dataset-engineer report for 4F-DATASET-1A-R1 (stored verbatim by the orchestrator)

The text below is copied from the agent's hand-back report, with the harness's indentation removed.

**Orchestrator ruling.** The finding 7 implementation uses `struct.calcsize("l")` instead of `ctypes.sizeof(ctypes.c_long)`. It is accepted as equivalent: a test asserts the two are equal on this host, and the existing offline test suite bans `ctypes` imports in scripts. The marker risk described below is the conservative reading of condition (d), and is accepted.

````text
STATUS: COMPLETE. All six repairs in 07-dataset-repair-order-1a.txt are made and tested. I executed nothing, and read and listed nothing under datasets/cache/**.

One implementation detail differs from the order's wording: for finding 7 I used `struct.calcsize("l")` instead of `ctypes.sizeof(ctypes.c_long)`. The existing offline test bans `ctypes` imports in scripts. A new test asserts the two give the same value on this host. If you want `ctypes` itself, that ban has to be lifted first.

OWNER: dataset-engineer
WORK ORDER: 4F-DATASET-1A-R1 (docs/agent-runs/phase-04/phase-4f/07-dataset-repair-order-1a.txt), repairing review 06 findings 1, 2, 4, 5 and 7 and the I8 marker.

FILES CREATED: none

FILES MODIFIED (all under datasets/; lines, sha256):
- datasets/scripts/scan_dblp_raw_shapes.py: 1,359 lines, d2ec790866453ba2365d1554d1e843cbfc8df3d659f47c52bebead522ffb930e
- datasets/scripts/derive_dblp_declarations.py: 554 lines, 6de42a8441941d840b79d0df5e6bda3b24f9396886fb6e604535e3d1e1fffffb
- datasets/scripts/report_dblp_raw_evidence.py: 267 lines, c89761bf88a2e43ecd64eaf515a4ba09b3faaefb72455e2d31581f72b0f3942c
- datasets/sampling-policy/dblp-raw-shape-pass-v1.json: 291 lines, aa93d96845f1035bf7149339a07210015cecd5946f3066dfba849ea8050122e2 (regenerated from the script constants; a test asserts they are equal)
- datasets/sampling-policy/dblp-dtd-declarations-v1.json: 80 lines, 444e702285153b60b321955abb6e3957825665ab8390dacb4a2ff75c00b91090 (regenerated the same way)
- datasets/tests/test_dblp_raw_pass.py: 733 lines, eabfd114b21839a90f4ede59362448240d3a48f44a8e121cce66c69bb589a08d
- datasets/tests/test_dblp_declarations.py: 286 lines, fa3f90d4390c265346348474d2fa69fa6ad2f12d3539d63d1238c1f10f23e079
- datasets/tests/test_dblp_raw_followups.py: 384 lines, db6491c57d66f0ed8cf52723e0cefd2c9a8b166a7aa454290495ac3e779f69d0
- Unchanged: export_dblp_raw_subset.py, recut_dblp_extract.py, validate_manifest.py and every other file. dataset-manifest.yaml is unchanged (`git diff` empty).

CHANGE SUMMARY PER FINDING:
1. Finding 1 (MEDIUM): new targeted shape `authored_article_with_journal`.
   - Its rule is exactly AUTHORED_ARTICLE_JOURNAL_RULE: a top-level `<article>` with at least one direct `<author>` and at least one direct `<journal>`.
   - It sits right after `journal` in SHAPES and in the policy JSON, with its own quota of 3. The export's step 2 covers it automatically, in that order.
   - Reporting:
     - the measurement gains `sample.authored_article_with_journal`, a per-shape status and `counts.shape_records`;
     - `report_dblp_raw_evidence.py --journal-counts` now reports `raw_shape_bundle`, `tracked_raw_subset` and `extract`, and prints a ZERO line for each one that is zero. The bundle is re-checked verbatim against its index first.
   - Tests:
     - the reviewer's failure scenario (7 authorless articles with a journal, plus authored incollection records with a journal, then 1 authored article) now keeps that article, with reason `shape:authored_article_with_journal`;
     - lookalikes give 0: an article with a journal but no direct author, an authored article without a journal, an authored inproceedings with a journal, and an article whose author is nested rather than direct;
     - the all-shapes test finds the new shape;
     - the report test checks the bundle counts (4, 3, 2) and the bundle ZERO line.
2. Finding 2: the scan refuses before the dump is opened, without using up the execution and without writing an attempt marker.
   - Trigger: the declarations header's "Excluded by reason" counts are non-zero for any reason other than PARAMETER_ENTITY and PREDEFINED_NAME. A missing or malformed counts line, or a missing reason, also refuses.
   - Tests:
     - MARKUP_IN_VALUE, VALUE_TOO_LONG, EXTERNAL_ENTITY, NESTED_REFERENCE and EMPTY_VALUE each refuse, the dump is never opened, and no marker is written;
     - three missing or malformed header forms refuse;
     - PARAMETER_ENTITY=1 (the fixture's own DTD) and PREDEFINED_NAME=2 are allowed.
3. Finding 4: `gzip_whole_stream_check.performed` is now true only when EOF was reached and the result is PASSED.
   - A CRC or ISIZE failure in any member is labelled MEMBER_CHECK_FAILED, with performed false and eof false. It is still DECODE_ERROR, a failure that publishes nothing.
   - The label is the same for a final-member failure, because EOF is then not cleanly reached either.
   - Tests:
     - a first-member CRC failure in a two-member file gives MEMBER_CHECK_FAILED with performed false;
     - a single-member CRC failure, updated the same way;
     - a valid two-member file gives EOF with PASSED and performed true.
4. Finding 5: the derivation checks whether its output already exists before reading the DTD, and refuses without reading it.
   - This applies even when the existing bytes are identical, so ALREADY_PRESENT idempotence is gone; the policy's publication text says so.
   - Test: with `read_dtd` and parsing patched to fail if called, both identical and different existing files refuse, and the file is left unchanged.
5. Finding 7: the scan refuses before the dump is opened unless a native C long is 8 bytes (policy `bounds.native_long_bytes_required: 8`).
   - The check uses `struct.calcsize("l")` instead of `ctypes` (see the top of this report).
   - Tests: a mocked 4-byte long refuses before the open with no marker; a host test asserts `struct.calcsize("l") == ctypes.sizeof(ctypes.c_long)`.
6. I8: a create-exclusive attempt marker, `dblp-raw-shape-pass-v1.attempt-started.json`.
   - It is written with O_EXCL and fsync immediately before the dump is opened, after every refusal check (cache location, existing results, limiter, policy, declarations including the finding 2 check, LP64 check, writable output directory).
   - It is in RESULT_NAMES, so it blocks a new run. It is never removed.
   - Its path, sha256 and start time are recorded in `attempt_marker` in both the measurement and the failure record.
   - Tests:
     - a marker with no result blocks a second run, and the dump is not opened;
     - the marker exists before `run_stream` is entered and is recorded in the measurement;
     - every failure after the open leaves the marker, with its sha in the failure record;
     - every refusal before the open leaves no marker.
- Not changed: I1 (the fixed 12 MiB share stays literal), all H1 limits, and finding 6.

COMMANDS RUN (all with -B):
- `python3 -B -m unittest discover -s datasets/tests -v`
- `python3 -B datasets/scripts/validate_manifest.py`
- Each changed test module run on its own.
- Each new script's default mode under the scratchpad audit-hook harness.
- In-place edit and policy-regeneration snippets run as `python3 -I -B`.

TEST RESULTS:
- Full suite: 1,069 tests, OK, exit 0 (1,058 before this repair; 11 added).
- Per module: test_dblp_declarations 23 OK; test_dblp_raw_pass 60 OK; test_dblp_raw_followups 29 OK; test_raw_sample_validator 16 OK; test_cli_and_offline 27 OK.
- One expectation changed: in `test_a_record_fills_its_type_slot_and_every_open_shape_slot`, the first record's reasons now include `shape:authored_article_with_journal`, which is the intended effect.
- No `__pycache__` was written.

VALIDATION RESULTS:
- `validate_manifest.py`: "STRUCTURAL VALIDITY: PASS", "EXIT CODE: 3", exit 3, unchanged from baseline.
- Default (plan-only) mode, all five scripts: each exits 0 and prints "DRY RUN: nothing was read and nothing was written." The audit hook logged no file open besides Python code. `git status` was unchanged and no file under datasets/ was modified.
- The scan's plan output now names the attempt marker (297 lines).

ASSUMPTIONS:
- For finding 2, "recorded excluded_by_reason" means the counts line in the declarations header that `derive_dblp_declarations.py` writes. The scan never re-reads the DTD.

RISKS:
- If opening the dump itself fails right after the marker is written (a missing or unreadable file), the run is REFUSED but the marker stays. That blocks a retry, which is the conservative reading of condition (d), and needs a human ruling to clear.

MANUAL ACTION REQUIRED:
- code-reviewer re-reviews this delta.
- You observe the gate yourself, per execution condition (a).

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none

NEXT GATE: code-reviewer's scoped delta re-review, then step 1b under conditions (a) to (e). The exact 1b commands are unchanged from the earlier report.
````
