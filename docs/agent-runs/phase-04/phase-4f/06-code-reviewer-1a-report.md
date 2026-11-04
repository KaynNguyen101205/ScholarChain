# 4F step 1a gate: code-reviewer review (REQUEST_CHANGES, one MEDIUM) (stored verbatim by the orchestrator)

The text below is copied from the agent's hand-back report, with the harness's indentation removed.

## Orchestrator dispositions

- **Repaired before any execution** (order `07`):
  - finding 1 (MEDIUM);
  - finding 2, made a code refusal **before the dump is opened**, in addition to the procedural check;
  - findings 4, 5 and 7;
  - the optional I8 "attempt started" marker.
- **Finding 6:** not repaired. It is unreachable for DBLP attributes, and is recorded.
- **Finding 8** is recorded as the orchestrator's interpretation of H1 item 4: the 128 KiB total counts record parts only, and the sidecar has its own 64 KiB cap. That follows the `dblp-real` precedent, and the worst case stays under the validator's 512 KiB.
- **Finding 9:** recorded.
- **I1:** the orchestrator **withdraws** its stricter-share proposal and keeps the literal "fixed share of 12 MiB" that the human approved exactly, as the reviewer recommends. The overflow path is recorded as effectively unreachable.
- **I2, I3, I4, I6, I8 and I9:** accepted as the reviewer judged them.
- **Execution conditions (a) to (e)** are adopted for step 1b.

````text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4F-REVIEW-1A (/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4f/05-code-reviewer-1a-order.txt). This is a read-only review of the step-1a DBLP raw-evidence policies, scripts, validator change and tests, done before the single dump read.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I have no Bash. I used Read and Grep only, and read nothing under datasets/cache/**.
TEST RESULTS: not observed by me. The dataset-engineer reports 1,058 tests OK, exit 0, and validator exit 3 with "STRUCTURAL VALIDITY: PASS". The orchestrator's checks in 04 do not record running either command itself (see finding 3).
VALIDATION RESULTS: I verified the claims below against these files.
- Scripts: datasets/scripts/{scan_dblp_raw_shapes,derive_dblp_declarations,recut_dblp_extract,export_dblp_raw_subset,report_dblp_raw_evidence}.py.
- validate_manifest.py: the new-kind sections at :459-480, :748-862 and :2603-2816. The hard caps are unchanged at :66-67.
- Policy JSON: the bound values match H1.
- Tests: tests/{dblp_raw_fixtures,test_dblp_raw_pass}.py and the test inventories of the other new test files.
- dataset_test_support.py: the hiding rule.
- Reference material: sample_dblp.py helpers, JOBS.md:135-194 and FramingScanner.scala internal-subset handling.
ASSUMPTIONS:
- The dump DOCTYPE is SYSTEM "dblp.dtd" and the encoding is ISO-8859-1, as the fixtures and v2 history indicate.
- The host is Linux x86_64 (WSL2).
RISKS: see FINDINGS.
MANUAL ACTION REQUIRED: the orchestrator rules on I1 (ruling below) and applies the execution conditions after the fix.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: dataset-engineer fixes finding 1, then a scoped delta re-review by code-reviewer, then step 1b under the conditions below.

VERDICT: REQUEST_CHANGES

Almost everything checks out. One medium defect can't be repaired after the one dump read, so it has to be fixed first. Everything else is LOW or INFO and does not block.

What checks out (CHECK 1 to 7):
- **Limits enforced in code.**
  - The DTD size and SHA are checked before parsing (derive:461-472).
  - The dump size and SHA are checked over the whole file before any parse (scan:757-780). A mismatch after the open is recorded as INPUT_REFUSED, and the execution counts as used.
  - The compressed limit equals the file size, so it reaches EOF or DECODE_ERROR (scan:787-813).
  - The 12 GiB decompressed bound (scan:792), the 1,800 s wall clock (scan:767, 791, 1206) and the 512 MiB RLIMIT_AS (applied before the open; test at :351-360) are in place.
  - K_max and the fixed per-type share are enforced (scan:672-687), and the extract, bundle and measurement caps are checked before writing (scan:1177-1204).
  - The re-cut refuses rather than truncates (recut:106-108).
  - Subset caps: 40 records, 128 KiB, 64 KiB per part, 64 KiB sidecar (export:136-144, 239, 284).
  - The declarations file is capped at 64 KiB, general character entities only, with a J01 restatement self-check (derive:357-433).
- **Stop semantics follow C-1.** Only BOUNDED_STOPS publish (scan:713, 1159). Counts are labelled WHOLE_STREAM, PARTIAL or FAILED (scan:899). The gzip result is PASSED only after b"" at EOF with the root closed (scan:807-813, 830-832).
- **Determinism.** Stream order, fixed shares and a fixed fit rule. The merge is by dump offset (scan:888-889). The 7-byte-chunk test passes. Subset selection is deterministic.
- **Verbatim retention.** Records are raw buffer slices taken at expat's CurrentByteIndex bounds, including empty-element handling (scan:549-566). SHA-256 values are of the exact bytes. The extract wrapper `<!DOCTYPE dblp [decls]>` matches J01 FramingScanner's internal-subset and comment states (FramingScanner.scala:353-393).
- **Safety.**
  - Reading is streaming only, with no network access.
  - Writing inside the acquisition cache is refused.
  - Writes are O_EXCL staged and hard-linked, then rolled back on failure (scan:1056-1099).
  - Default mode is inert in every script.
  - An existing result or failure record refuses a new run.
- **Validator.** The caps are not relaxed, and the per-part checks for verbatim records, offsets and SHA-256 are sound (validate_manifest.py:2751-2790).

FINDINGS

1. **MEDIUM. The bundle does not reliably keep an authored article with a journal, so condition 3 and the B-2 zero-evidence line could fire falsely, and that cannot be fixed afterwards.**
   - Where:
     - scan_dblp_raw_shapes.py:88-103 (SHAPES) and :645-671 (admission);
     - export_dblp_raw_subset.py:157-177 (selection);
     - report_dblp_raw_evidence.py:155-171.
   - Failure input:
     - Bundle article slots are only the first 5 articles in stream order. The `journal` shape takes the first 3 records with a `<journal>` child, whatever their authors.
     - The tracked v2 evidence (04 B-2, phase-3g-attempt2/05) shows the first 3 articles in the dump are all authorless.
     - Suppose the first 5 articles have no direct `<author>`, and the other shape slots (orcid, homonym, title markup, several ee) fill earlier with incollection, inproceedings or data records, which dominate the early stream. Then the bundle holds zero authored articles with a journal.
   - Impact:
     - The export reads only the bundle, so the tracked raw subset reports 0.
     - `--journal-counts` then prints the blocking line, even though the extract will hold up to 10,000 articles.
     - The committed real evidence for the article path, which test-engineer and the hadoop specs will read, would contain no authored journal article.
     - The bundle is fixed after the one execution, so a repair would need a second dump read, which is forbidden.
   - Owner: dataset-engineer.
   - Fix:
     - Add a targeted shape `authored_article_with_journal`, defined exactly as AUTHORED_ARTICLE_JOURNAL_RULE, to SHAPES, the policy JSON and the shape tests.
     - It needs no new code path, and export step 2 then covers it automatically. It costs about 3 records against the 2.5 MiB bundle cap.
     - Optionally, also report the bundle's count of these records.
   - Re-review scope: this delta only.

2. **LOW, but a required execution condition. A general entity excluded by the derivation would make the one scan fail.**
   - Where: derive_dblp_declarations.py:357-378 and :403-419; scan_dblp_raw_shapes.py:466-467.
   - Failure input: the DTD declares a general entity that the filter excludes (VALUE_TOO_LONG, MARKUP_IN_VALUE, NESTED_REFERENCE, EMPTY_VALUE, INVALID_CHARACTER), and the dump uses it.
   - Impact: the skipped-entity handler raises PARSE_ERROR after the open. The execution is used up and nothing is published.
   - Owner: the orchestrator, as procedure. Optionally dataset-engineer: the scan could refuse before the open when the declarations header shows such exclusions.
   - Fix: after command 1, read `excluded_by_reason`. Proceed to the scan only if every count except PARAMETER_ENTITY (and PREDEFINED_NAME, if present) is 0. Otherwise stop and escalate to the human.

3. **LOW. No one has independently observed the gate commands.**
   - Where: 04-dataset-report-1a.md:5-13 and :94-109.
   - Issue: the suite exit 0 and validator exit 3 are reported by the agent only. Order item 7 and CLAUDE.md require observed output.
   - Owner: the orchestrator.
   - Fix: run `python3 -B -m unittest discover -s datasets/tests -v` and `python3 -B datasets/scripts/validate_manifest.py` yourself after the finding 1 fix and before 1b.

4. **LOW. The gzip check can say "performed" without reaching EOF.**
   - Where: scan_dblp_raw_shapes.py:800-801 and :948-952.
   - Failure input: a CRC or ISIZE failure in a non-final member of a multi-member gzip.
   - Impact: the record shows `gzip_whole_stream_check.performed: true` with `eof_reached: false`. Report line 69 says PASSED/FAILED appear "only when EOF was reached". This makes no validation claim, but it overstates scope.
   - Owner: dataset-engineer.
   - Fix: set performed only when EOF is reached, or label the result MEMBER_CHECK_FAILED.

5. **LOW. The derivation can read the DTD a second time.**
   - Where: derive_dblp_declarations.py:487-492.
   - Issue: H1 says "derived once", but a re-run reads the DTD again before publish_exclusive returns ALREADY_PRESENT.
   - Owner: dataset-engineer. It can also be handled as procedure.
   - Fix: check whether the output exists before calling read_dtd.

6. **LOW / INFO. The 256 KiB index reserve is not enforced when records are admitted.**
   - Where: scan_dblp_raw_shapes.py:657-671 and :1177-1178.
   - Issue: if records with long attributes (each up to 64 KiB) pushed the index over its reserve, the result would be OUTPUT_LIMIT after a complete scan.
   - Impact: unreachable for DBLP attributes (key, mdate, publtype, cdate).
   - Owner: dataset-engineer. Optional.

7. **INFO. Offsets above 4 GiB depend on an LP64 `long` in pyexpat's CurrentByteIndex.**
   - Where: scan:474, 481, 517.
   - Issue: this is fine on Linux x86_64 and would break on Windows.
   - Fix: optionally refuse before the open unless `ctypes.sizeof(ctypes.c_long) == 8`.

8. **INFO. The sidecar is not counted in the 128 KiB total.**
   - Where: export:237-240 and :284; validate_manifest.py:2799-2803.
   - This matches the dblp-real precedent, where `subset_bytes` excluded the sidecar (manifest:168-170). The worst case is 94,639 + 128 KiB + 64 KiB + 64 KiB, which stays under 512 KiB.
   - Owner: the orchestrator. Record this as an interpretation of H1 item 4.

9. **INFO. An expat internal out-of-memory error is labelled PARSE_ERROR, not MEMORY_ABORT** (scan:819-820). It is still a failure that publishes nothing.

Rulings on the interpretation points:
- **I1: not required. I recommend keeping the current literal implementation.**
  - An overflow needs the combined free space across all 8 shares to fall below the wrapper size (about the declarations size plus 80 bytes).
  - That means every share, including mastersthesis (6 in the v2 prefix) and data, filled to within one record. Filling one share takes at least ~9,600 records averaging at least 1.26 KiB, which is implausible here. So OUTPUT_LIMIT is effectively unreachable.
  - The proposed `min(12 MiB, floor((96 MiB - wrapper)/8))` raises no limit and keeps both caps, so condition 1 allows it. But it is not the literal "fixed share of 12 MiB" the human approved "exactly". If it is adopted:
    - record it as an orchestrator interpretation;
    - fix the share before the first record is admitted (the declarations are known before the open, and the XML declaration precedes the first record);
    - update the test at test_dblp_raw_pass.py:516.
- **I2: accept.** Counting SHA-256 verification and the commit inside the 1,800 s is stricter than H1 and consistent with C-1.
- **I3: accept.** 3 records per shape, 64 KiB per record and the 2,358,272-byte record budget are policy choices H1 leaves open, all inside 2.5 MiB. Finding 6 is noted.
- **I4: accept.** The shape rules are explicit in the policy and tested against lookalikes.
- **I8: acceptable as a procedural control, under the conditions below.** An optional improvement is a create-exclusive "attempt started" marker written before the open and included in RESULT_NAMES. A SIGKILL or OOM kill would then still block a silent second run.
- **I9: accept.** A CDATA false positive affects only shape counts.
- **I6 (J01 not run): non-blocking.** The extract records are verbatim, so a corrected re-cut prolog would need no dump read.

Execution conditions for 1b, after finding 1 is fixed and the delta is approved:
- (a) The orchestrator itself observes the suite exit 0 and the validator "STRUCTURAL VALIDITY: PASS" with exit 3.
- (b) Run the exact default commands only, with no `--input`, `--declarations` or `--output-dir`.
- (c) Apply the finding 2 check between commands 1 and 2.
- (d) Any exit after the dump is opened, including a process death with no record, counts as the one execution. Do not retry, and escalate.
- (e) Report eof_reached, the counts scope, the gzip result, both journal counts and the data-record output verbatim.

Files reviewed:
- /home/namkhanh/ScholarChain/datasets/scripts/scan_dblp_raw_shapes.py
- /home/namkhanh/ScholarChain/datasets/scripts/derive_dblp_declarations.py
- /home/namkhanh/ScholarChain/datasets/scripts/recut_dblp_extract.py
- /home/namkhanh/ScholarChain/datasets/scripts/export_dblp_raw_subset.py
- /home/namkhanh/ScholarChain/datasets/scripts/report_dblp_raw_evidence.py
- /home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py
- /home/namkhanh/ScholarChain/datasets/sampling-policy/dblp-raw-shape-pass-v1.json
- /home/namkhanh/ScholarChain/datasets/tests/test_dblp_raw_pass.py
- /home/namkhanh/ScholarChain/datasets/tests/dblp_raw_fixtures.py
- /home/namkhanh/ScholarChain/datasets/tests/dataset_test_support.py
- /home/namkhanh/ScholarChain/datasets/schemas/dblp.md
````
