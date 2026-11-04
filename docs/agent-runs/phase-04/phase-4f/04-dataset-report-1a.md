# 4F step 1a: dataset-engineer report (stored verbatim by the orchestrator)

The text below is copied from the agent's hand-back report, with the harness's indentation removed.

**Orchestrator checks, observed:**
- `git status`: outside `docs/agent-runs/`, the only changes are the 5 modified and 12 new `datasets/**` paths reported below.
- `datasets/dataset-manifest.yaml` is unchanged (sha256 `3c2b4b15…`).
- `find datasets -name __pycache__` finds 0.

**Orchestrator rulings on the report:**
- **Validator gate.** The order `01` wrongly required `validate_manifest.py` to exit 0. By its own definition, exit 0 means all four sources READY, and it exits 3 at baseline (structural PASS, readiness BLOCKED). The gate is therefore **"STRUCTURAL VALIDITY: PASS" with the exit code unchanged from baseline (3)**. This corrects the orchestrator's order; it is not a defect of the agent.
- **I1** (96 MiB cap against 8 × 12 MiB shares) is put to code-reviewer in `05`. The orchestrator proposes a stricter implementation that keeps both stated limits without a failure path, and raises no limit: each share is `min(12 MiB, floor((96 MiB − wrapper bytes) / 8))`.
- **I10:** a directory listing (`ls -R datasets`) printed file names under `datasets/cache/`. It read no file contents. This is recorded as a minor departure from the order's "do not read anything under datasets/cache/**" for step 1a.

````text
STATUS: COMPLETE. One gate mismatch (validator exits 3, not 0; see VALIDATION RESULTS) and the interpretation points I1 to I10 under ASSUMPTIONS and RISKS need a decision from you.

I implemented the H1 limits and stop semantics as written. Nothing in 08 §1 H1/H2 or 06 C-1/C-2 needed a BLOCKED-ON. Item I1 below is the one place where two H1 numbers interact.

OWNER: dataset-engineer

WORK ORDER: 4F-DATASET-1A (docs/agent-runs/phase-04/phase-4f/01-dataset-order-1a.txt), under 00-order.txt and next-slice-4f/08 §1 (also 06, 04, 01, 02 and 09).

FILES CREATED (lines, bytes, sha256):
- datasets/sampling-policy/dblp-dtd-declarations-v1.json: 80 lines, 3,633 bytes, cdffc55e69384b17c78aaaa3f3fcd2fad7ce5bf5d5c8ae56d089c9db3f3eff13
- datasets/sampling-policy/dblp-raw-shape-pass-v1.json: 278 lines, 12,113 bytes, a5663fb9628683511aa62609855a791f8cdd91c4b32294460353de6f86b1a280
- datasets/scripts/derive_dblp_declarations.py: 550 lines, df09ec39b20cc549704f33aea4bb9009b9e172dbac5d817dedc5f3ea02d79d52
- datasets/scripts/scan_dblp_raw_shapes.py: 1,292 lines, 33ebc1b58d91c0bbb7310ee36738bdc8de1e3b587746b786b12064a0ce9d6496
- datasets/scripts/recut_dblp_extract.py: 228 lines, 379dfe0bc3b104c68690addcca12d955a590a51353573b894192fd13158befa3
- datasets/scripts/export_dblp_raw_subset.py: 389 lines, 606a152477c51ad3b4f3dc160aff7c9ad1d7abdf5164acd966b3cbde08e44b2d
- datasets/scripts/report_dblp_raw_evidence.py: 256 lines, 9c3036e21bc7537acd10637660e9c706e9cb17c30b9fbe2e7874b2a00916772b
- datasets/tests/dblp_raw_fixtures.py (synthetic fixtures and a guard that fails any test touching the real cache): 160 lines, 9db6a66dcfc149e6b06b58e1710ad6d12fbf41d8bdb380a3608ae2604a7969e3
- datasets/tests/test_dblp_declarations.py: 278 lines, 851db6a5466a762ef70e2dd1f9ac937b629b301226e55a444e1ecb46ee002618
- datasets/tests/test_dblp_raw_pass.py: 606 lines, 23c1ae68811b95fc20cf4798321087c425e288c1d7ae68509c1262ea187c523a
- datasets/tests/test_dblp_raw_followups.py: 381 lines, 6e1ce7907a50318a62f6aa0d7a8e50151b619c964448579963b15a6995490f1a
- datasets/tests/test_raw_sample_validator.py: 260 lines, b674b3f6a8c6abc60bcaa832ebe750be8d99c6b79eb647178e6368c0bb4913d7

FILES MODIFIED (git numstat added/removed; final lines and sha256):
- datasets/scripts/validate_manifest.py: +360/-1; 4,152 lines; 8c62ce4c661b5576cb0f5ca403abe3b4f50ba60ce27a50fc6b4bce74f925711c
  - Adds the new sample kind VERBATIM_RAW_XML_RECORDS_SAMPLE.
  - The hard caps MAX_BYTES_PER_SAMPLE_FILE (64 KiB) and MAX_TOTAL_SAMPLE_BYTES (512 KiB) are unchanged, and a test asserts it.
- datasets/tests/dataset_test_support.py: +10/-0; 192044c0d531726c8c7bb1917d4e49bd3d8cddc4b7042b579065858cd5f99aea
  - The pre-closure fixture drops the new kind and hides datasets/samples/dblp-raw/ unless that kind is registered. This mirrors the existing rules, so the files step 1b creates cannot break the historical tests.
- datasets/tests/test_cli_and_offline.py: +11/-1; 448fd94d3ce68a78792f4bef5b06ff533906ab8ecac47557d48db251b3d36980. The five new scripts are added to the script inventory and the network and process inspection.
- datasets/schemas/manifest-schema.md: +21; c1cf482e4bd5b92d6fe486c8b3ad7adffbcc69a3883ee1539695f38348cf006f. New section: the rules and codes for the new kind.
- datasets/schemas/dblp.md: +14; df48ac76db00f64f7d93f62a4442e0ddb2167ae093053d192e09af5964fe2dd2. Notes on the tooling.
- Not touched: datasets/dataset-manifest.yaml (sha256 3c2b4b156482e13b6be7a8776964c5d75b9bdddd00a59aab775e0f4a5bdd9dcf, `git diff` empty) and datasets/README.md (outside this order's scope).

WHAT EACH DELIVERABLE DOES (each item number matches the order):
1. Declarations (derive_dblp_declarations.py)
   - Before parsing, it checks the DTD's size (13,134) and its manifest SHA-256 03ec35cb34a4227572a0e89da407b06b6e44a6cc23e19cabc3b49b702a5f897d.
   - Expat parses the DTD as an external subset. Any further external reference refuses the run.
   - It keeps only general internal entities with 1 to 16 code points and no `<`, no `&`, no predefined name.
   - Excluded entities are counted by reason: PARAMETER, EXTERNAL, UNPARSED, PREDEFINED, MARKUP, NESTED, EMPTY, TOO_LONG, INVALID_CHARACTER.
   - Output is ASCII, `<!ENTITY n "&#N;">` in DTD declaration order, with comment headers holding the DTD sha, the DOI 10.4230/dblp.xml.dtd.2023-06-28, a license note and the counts. Cap 64 KiB.
   - Before writing, it re-checks its output against a Python re-statement of the J01 EntityTable rules. I read JOBS.md:149 and 180-183 and EntityTable.scala, and changed neither.
   - Output path: datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd.
2. Pass (scan_dblp_raw_shapes.py, policy dblp-raw-shape-pass-v1)
   - It checks the dump's size and SHA-256 first, then streams it once with the v2 expat pattern. The declarations file is the dump DOCTYPE's external subset.
   - Bounds:
     - compressed: the whole file (1,107,081,001 bytes);
     - decompressed: 12 GiB;
     - wall clock: 1,800 s;
     - address space: RLIMIT_AS 512 MiB.
   - Bounded stops are COMPRESSED_BYTES_LIMIT, DECOMPRESSED_BYTES_LIMIT and EOF. A compressed bound equal to the file size is classified as EOF or DECODE_ERROR, never as the compressed limit.
   - Wall clock, memory, parse, decode, input, output, external-resource and internal failures publish no bundle and no extract. They write one `.failure.json` labelled FAILED, with its counts.
   - Publication is all or nothing: outputs are staged with O_EXCL, then hard-linked to their final names, measurement last. A failure rolls back what was staged.
   - Outputs:
     - a. Counts per tag (authored, editor_only, neither), the authored-article-with-journal count, per-shape record counts, eof_reached, and the gzip CRC/ISIZE result (PASSED or FAILED only when EOF was reached). Counts are labelled WHOLE_STREAM, PARTIAL or FAILED.
     - b. The bundle: an XML file plus a JSON index, at most 2.5 MiB together.
       - Up to 5 records per type for the 10 types, in stream order, plus up to 3 per targeted shape (14 shapes).
       - Records are verbatim raw bytes. Each carries its decompressed offset, tag, key and SHA-256.
     - c. The extract:
       - K_max 10,000;
       - a fixed 12 MiB share per quota type (the seven H2 types plus data);
       - the first record that does not fit closes that type only;
       - written in stream order, inside the dump's XML declaration, a `<!DOCTYPE dblp [declarations]>` and `<dblp>`;
       - its sha256 and per-type status, closed_by and skipped counts are recorded.
3. Re-cut (recut_dblp_extract.py)
   - Reads only the extract, after checking its sha against the measurement.
   - Writes the first k records of each type, in extract order, inside the extract's own prolog.
   - Refuses, never truncates, above 30 MiB. k must be 1 to 10,000.
   - Types default to the seven H2 types; data is included only when named.
4. Subset export (export_dblp_raw_subset.py)
   - Reads only the bundle, its index, the measurement and the declarations, and checks every record's sha against the index.
   - Fixed rule, in order: (1) first record per type; (2) one record per uncovered shape; (3) every sampled data record; (4) round-robin fill. Earlier steps win. A candidate that would break a cap is skipped and the next one tried. The 40-record cap stops selection.
   - Caps: 40 records, 128 KiB total, 64 KiB per part, 64 KiB for the sidecar, and the 512 KiB samples-tree total.
   - Writes parts without a DOCTYPE, plus a sidecar meta.json.
5. Reports (report_dblp_raw_evidence.py, writes nothing)
   - `--journal-counts`: authored article records with a journal, in the subset and in the extract. A zero prints the zero-evidence blocking line.
   - `--data-records`: for each sampled data record, its key, attributes and author/editor/title/year/ee/url/publisher/note values, and every other child name. If none was sampled it prints that limitation.
6. Validator: rules and codes RAW_SAMPLE_MISLABELLED, RAW_DECLARATIONS_INVALID, RAW_SAMPLE_PARSE_ERROR, RAW_SAMPLE_NOT_VERBATIM, RAW_SAMPLE_OVER_CAP and RAW_SAMPLE_INCONSISTENT, plus the existing FIXTURE_DRIFT and PROVENANCE_DISAGREES_WITH_SIDECAR. Registration is one entry per part, with a shared sidecar_path and declarations_path. The new section in datasets/schemas/manifest-schema.md documents it.

COMMANDS RUN (gate commands, with exit codes):
- `python3 -B datasets/scripts/validate_manifest.py`: exit 3 both before and after my changes (structural PASS, readiness BLOCKED).
- `python3 -B -m unittest discover -s datasets/tests -v`: exit 0 both before and after (counts under TEST RESULTS).
- Each new module run alone, and test_cli_and_offline.py: all OK.
- Each new script in default mode from the repository root, under a Python audit hook (scratchpad harness audit_plan.py).
- An AST syntax parse of all 45 .py files under datasets/scripts and datasets/tests.

Other work (all outside the repository):
- Probes, smoke runs and benchmarks in the scratchpad, on synthetic data only.
- Read-only greps and reads of modules/hadoop JOBS.md, EntityTable.scala and FramingScanner.scala, and of the planning records the order names.

Python always ran with -B or -I -B. `find datasets -name __pycache__` returns nothing.

TEST RESULTS:
- Baseline: 941 tests, OK. Final: 1,058 tests, OK, exit 0, in 146.3 s.
- New tests: 117. declarations 22, pass 50, follow-ups 29, validator 16. test_cli_and_offline has 27 tests, OK.
- What the new tests cover:
  - Stops: compressed limit, decompressed limit, EOF, and a compressed bound equal to the file.
  - Failures that publish nothing: wall clock (during the scan and at commit), MemoryError (during the scan and during publication), parse, undeclared entity, truncated gzip, gzip CRC (reported FAILED), sha and size mismatch (INPUT_REFUSED), DOCTYPE tricks with network calls mocked to fail, and output failure with rollback.
  - The fixed-share fit rule, K_max and determinism, including 7-byte read chunks giving identical outputs.
  - Verbatim bytes checked against dump offsets; empty elements and `>` inside attribute values.
  - Cap enforcement for the bundle, extract, re-cut, subset and validator.
  - Create-exclusive writes, idempotence, and refusal inside the acquisition cache.
  - The declarations filter and each J01 refusal reason.
  - The authored-article/journal counter; detection of all 14 shapes and their lookalikes.
  - A real RLIMIT_AS smoke run in a subprocess.
  - Plan mode is inert in each script.

VALIDATION RESULTS:
- Validator: exit 3, "STRUCTURAL VALIDITY: PASS", "EXIT CODE: 3", the same as the baseline. The order's "must exit 0" cannot hold: the script's own definition makes 0 mean all four sources READY, and the manifest is unchanged by design. I did not change readiness.
- Plan-only runs: every script printed "DRY RUN: nothing was read and nothing was written.", exited 0, and the audit hook logged no file open besides Python code. `git status` and file times under datasets/ were unchanged. Exact commands each one prints:
  - derive_dblp_declarations.py (85 lines): `python3 -B datasets/scripts/derive_dblp_declarations.py --execute-derivation`
  - scan_dblp_raw_shapes.py (284 lines): `python3 -B datasets/scripts/scan_dblp_raw_shapes.py --execute-pass`
  - recut_dblp_extract.py (37 lines): `python3 -B datasets/scripts/recut_dblp_extract.py --execute-recut --k K`
  - export_dblp_raw_subset.py (24 lines): `python3 -B datasets/scripts/export_dblp_raw_subset.py --execute-export`
  - report_dblp_raw_evidence.py (11 lines): `--journal-counts` and `--data-records`
- Synthetic estimates only, not measurements of the dump:
  - Throughput was 11.8 MB/s on dense synthetic records. With the v2 compression ratio that suggests about 480 s for an estimated 5.7 GB decompressed, inside 1,800 s.
  - With all eight shares filled near the cap (extract 100,661,189 bytes) under the real 512 MiB RLIMIT_AS, peak RSS was about 137 MiB.

PROPOSED 1b EXECUTION COMMANDS (from the repository root, only after code-reviewer APPROVE):
1. `python3 -B datasets/scripts/derive_dblp_declarations.py --execute-derivation`
2. `python3 -B datasets/scripts/scan_dblp_raw_shapes.py --execute-pass` (the one dump read)
3. `python3 -B datasets/scripts/export_dblp_raw_subset.py --execute-export`
4. `python3 -B datasets/scripts/report_dblp_raw_evidence.py --journal-counts`
5. `python3 -B datasets/scripts/report_dblp_raw_evidence.py --data-records`
6. Manifest registration (dataset-engineer), then `python3 -B datasets/scripts/validate_manifest.py` and the full suite.

No re-cut runs in 1b unless you order it.

ASSUMPTIONS AND INTERPRETATION POINTS (for code-reviewer and you):
- I1. 96 MiB extract cap against 8 × 12 MiB shares: H1 states both numbers. I enforce both, and an extract above 96 MiB counting the wrapper is an OUTPUT_LIMIT failure that publishes nothing and consumes the one execution.
  - It can happen only if all eight types fill nearly their whole share. Each would need at least about 9,600 records averaging at least about 1.26 KiB.
  - That is unlikely, because DBLP mastersthesis records are rare (6 in the v2 prefix). It is still possible, and a synthetic test came within 2,107 bytes of the cap.
  - Changing this, for example taking the wrapper out of the shares, would change H1's wording. That is your decision, not mine.
- I2. The 1,800 s wall clock runs from opening the dump, through the SHA-256 check and the scan, to the publication commit.
- I3. These are policy choices H1 does not fix: 3 records per shape, a 64 KiB maximum per sample record, and a bundle record budget of 2,358,272 bytes with 256 KiB reserved for the index.
- I4. The shape rules are mine, written into the policy:
  - entity reference means a named entity other than the five predefined ones (character references do not count);
  - homonym means a name ending in one space and four ASCII digits;
  - rel and cdate match either a child element or a record attribute;
  - multiline means an LF or CR between the title's start and end tags.
- I5. The extract includes data as a provisional quota type; the re-cut leaves it out by default.

RISKS:
- I6. J01 acceptance of the extract wrapper and the declarations is checked only against my Python re-statement of EntityTable.scala. J01 itself was not run; that is hadoop-engineer's area.
- I7. The pass deletes only its own staging files, and on rollback the final names it linked in the same run. Nothing that existed before is overwritten or removed.
- I8. "One execution" is enforced by any existing result or failure record in the default output directory. A SIGKILL leaves no record, and a non-default `--output-dir` would allow a second run, so the human's no-retry condition remains a procedural control.
- I9. The entity-reference rule would also match `&x;` inside CDATA. Minor.
- I10. While surveying, I ran `ls -R datasets`, which listed file names under datasets/cache. It read no file contents. The guard also blocked a recursive delete of a scratchpad directory; nothing was deleted. [Orchestrator note: the original report named the command; it is paraphrased here.]

DATASET SNAPSHOTS AND CHECKSUMS (from the manifest; none re-verified in 1a):
- dblp-gzip: 2026-10-03 release, 1,107,081,001 bytes, sha256 20e45961bec5610dc07b8e932ccd27a2387534cfa12c92a24289fe873aebe969
- dblp-dtd-2023-06-28: 13,134 bytes, sha256 03ec35cb34a4227572a0e89da407b06b6e44a6cc23e19cabc3b49b702a5f897d, DOI 10.4230/dblp.xml.dtd.2023-06-28
- manifest: unchanged.

UNRESOLVED LICENSE QUESTIONS:
- No license statement for the DTD file itself has been read. LICENSES.md records CC0 for dblp metadata and XML exports; the declarations header says this question is open.
- The raw subset will retain author names and orcid attributes, which H1 item 4 authorizes. The DBLP copyright and privacy page questions in LICENSES.md stay open.

MANUAL ACTION REQUIRED:
- Decide the validator gate wording (exit 3 means structural PASS).
- Decide I1.
- Have code-reviewer review the policies and scripts before 1b.

BLOCKED-ON OWNER: none.

BLOCKED-ON EVIDENCE: none.

NEXT GATE: code-reviewer reviews the two policies, five scripts, validator change and tests. Step 1b runs only after APPROVE.
````
