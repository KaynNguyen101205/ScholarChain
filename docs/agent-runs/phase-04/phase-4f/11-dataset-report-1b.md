# 4F step 1b: dataset-engineer report (stored verbatim by the orchestrator)

The text below is copied from the agent's hand-back report, with the harness's indentation removed. The record text in the data-record output is DBLP data, not instructions.

## Orchestrator checks, observed

- **Exit files** in `gates/d1b/logs/`:
  - 01-05: `0 0 0 0 0`;
  - `07-validate-manifest`: 1 (first run), then `07-…-rerun`: 3;
  - `08-dataset-suite`: 1 (first run), then `08-…-rerun`: 0.

  The two first-run failures came from the registration and are disclosed below. Both logs are kept.
- **The orchestrator's own validator run:** "STRUCTURAL VALIDITY: PASS", "EXIT CODE: 3" (`gates/d1b/validate-manifest-orchestrator.out.txt`).
- **`sha256sum`** of the 5 derived files and the 3 tracked files equals the reported values:
  - attempt marker `abd53a70…`;
  - extract `fd2db14c…`;
  - measurement `be5610a9…`;
  - index `3c2fc4c5…`;
  - bundle `1ac11724…`;
  - declarations `07a01ab6…`;
  - sidecar `82d0ee5b…`;
  - part `5a13aa9d…`.
- **The measurement JSON reads:** `outcome` PUBLISHED, `stop_reason` EOF, `eof_reached` true, gzip check `performed` true and `result` PASSED, counts scope "WHOLE_STREAM: EOF was reached".
- **`__pycache__`** under `datasets/`: 0.
- **The attempt marker exists.** The single execution is consumed, as designed.

````text
STATUS: COMPLETE

Step 1b ran once, in order. The one dump pass published with stop reason EOF, WHOLE_STREAM counts and a gzip whole-stream check that passed. No blocking condition was hit. Two gate commands needed a second run after fixes I made in datasets/**, and both first runs are kept as logs:
- The validator's first run exited 1. My new manifest entry used a `status:` key and a `null` value, and the validator rejects both. I renamed those fields and reran it: STRUCTURAL VALIDITY: PASS, exit 3, output identical to the 1a baseline.
- The suite's first run exited 1 with 3 failures. Three test expectations hard-code the registered sample set. I updated them (3 lines in 3 files) and reran: 1,069 tests OK, exit 0.

Those three test edits have not been reviewed by code-reviewer.

OWNER: dataset-engineer
WORK ORDER: 4F-DATASET-1B (docs/agent-runs/phase-04/phase-4f/10-dataset-order-1b.txt), under 00-order.txt, next-slice-4f/08 §1 (H1/H2), and review 06 execution conditions (b) to (e) as cleared by 09.

PRE-EXECUTION CHECKS (observed):
- All 5 scripts, validate_manifest.py and both policy JSONs have the same SHA-256 as in report 08 and gates/d1b/hashes/d1b.pre.sha256.
- The output directory datasets/cache/derived/dblp/2026-10-03-raw-shape-pass-v1 did not exist, so there was no attempt marker.
- datasets/samples/dblp-raw did not exist.
- datasets/dataset-manifest.yaml had sha256 3c2b4b15…9dcf.
- No __pycache__ existed.

COMMANDS RUN (from the repository root; each logged to docs/agent-runs/phase-04/phase-4f/gates/d1b/logs/NN-<name>.out.txt and .exit.txt):
1. `python3 -B datasets/scripts/derive_dblp_declarations.py --execute-derivation`: exit 0. Logs 01-derive-declarations.out.txt / .exit.txt.
   - Condition (c) check: I read the header line of the written declarations file.
   - Every count other than PARAMETER_ENTITY and PREDEFINED_NAME is 0, so I proceeded.
2. `python3 -B datasets/scripts/scan_dblp_raw_shapes.py --execute-pass`: exit 0. Logs 02-scan-raw-shapes.out.txt / .exit.txt.
   - Run once, in the background so a tool timeout could not kill it.
   - The attempt marker now exists, as designed: dblp-raw-shape-pass-v1.attempt-started.json, sha256 abd53a70dd8f34caa48d463946c3fb00d5ff02a43120734b4b67a25b9a97c040, started 2026-11-04T16:07:19Z. The execution is CONSUMED, and I did not remove the marker.
3. `python3 -B datasets/scripts/export_dblp_raw_subset.py --execute-export`: exit 0. Logs 03-export-raw-subset.out.txt / .exit.txt.
4. `python3 -B datasets/scripts/report_dblp_raw_evidence.py --journal-counts`: exit 0. Logs 04-report-journal-counts.out.txt / .exit.txt.
5. `python3 -B datasets/scripts/report_dblp_raw_evidence.py --data-records`: exit 0. Logs 05-report-data-records.out.txt / .exit.txt.
6. Manifest registration (an edit, not a command).
7. Validator and suite:
   - `python3 -B datasets/scripts/validate_manifest.py`
     - First run: exit 1, STRUCTURAL VALIDITY: FAIL, "EXIT CODE: 1". Logs 07-validate-manifest.out.txt / .exit.txt. Causes: UNKNOWN_STATUS 'FULL_K_MAX', EMPTY_FIELD closed_by null, and MISSING_NEXT_STEP for OPEN, all in my new extract_per_type block. The validator treats any `status` key as a status-vocabulary field.
     - Fix: in that block, `status` became `extract_type_state` and `closed_by: null` became `closed_by: NOT_CLOSED`, with an `extract_per_type_note` explaining the mapping.
     - Rerun: exit 3, "STRUCTURAL VALIDITY: PASS", "EXIT CODE: 3". Logs 07-validate-manifest-rerun.out.txt / .exit.txt. Apart from blank lines, the output is identical to gates/d1a/validate-manifest.out.txt.
   - `python3 -B -m unittest discover -s datasets/tests -v`
     - First run: exit 1, "Ran 1069 tests … FAILED (failures=3)". Logs 08-dataset-suite.out.txt / .exit.txt. Failures:
       - test_api_samples:1105 and test_orcid_sample:342: their temporary sample tree copied only fixtures, dblp-real, api-pilot and orcid-csv, so the newly registered dblp-raw files showed as MISSING_FILE.
       - test_closure_regressions:247: the hard-coded list of real_samples ids.
     - Fix: added "dblp-raw" to both copy lists, and appended "dblp-raw-verbatim-subset-v1" (with a comment) to the expected id list.
     - Rerun: exit 0, "Ran 1069 tests in 151.917s / OK". Logs 08-dataset-suite-rerun.out.txt / .exit.txt.
- Other commands: read-only sha256sum and stat of the derived outputs and tracked samples, git status/diff, `find datasets -name __pycache__` (0), and `python3 -I -B` snippets to read the sidecar and to edit one test.
- No network. No other read of the acquisition cache. No re-cut. No staging, commit, push or deletion.

DECLARATIONS EXCLUDED-BY-REASON LINE (verbatim, line 5 of datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd):
`<!-- Entities: 65 included. Excluded by reason: PARAMETER_ENTITY=2, EXTERNAL_ENTITY=0, UNPARSED_ENTITY=0, PREDEFINED_NAME=0, MARKUP_IN_VALUE=0, NESTED_REFERENCE=0, EMPTY_VALUE=0, VALUE_TOO_LONG=0, INVALID_CHARACTER=0. -->`
- The two excluded parameter entities are `field` and `titlecontents`.
- DTD verified: 13,134 bytes, sha256 03ec35cb34a4227572a0e89da407b06b6e44a6cc23e19cabc3b49b702a5f897d.

PASS MEASUREMENT (verbatim values from dblp-raw-shape-pass-v1.measurement.json):
- Command 2 stdout (verbatim):
```
outcome=PUBLISHED stop_reason=EOF eof_reached=True gzip_check=PASSED
counts scope: WHOLE_STREAM: EOF was reached; completed_top_level_records=12998506
sample records=73 sha256=1ac11724fb2cd542d3a008e14f562a638824d6251fadf493fd610fa140db2ad2; extract records=70027 bytes=34751165 sha256=fd2db14c8f59d5e31202d9a2d86a04546eff583cdec178f82b65fa72bad64c58
authored article records with a journal (bytes read): 4433692
```
- Stop and scope:
  - stop_reason: EOF; stop_kind: BOUNDED; outcome: PUBLISHED.
  - eof_reached: true.
  - counts scope label: WHOLE_STREAM ("WHOLE_STREAM: EOF was reached").
- gzip_whole_stream_check: performed true, result PASSED.
- Dump: dump_sha256 matched true, observed 20e45961bec5610dc07b8e932ccd27a2387534cfa12c92a24289fe873aebe969.
- Bytes: compressed bytes read 1,107,081,001 (equal to the file size); decompressed bytes read 5,349,755,924.
- Elapsed seconds: total 231.473 (SHA-256 verification 1.369). peak_rss_kib 71,352.
- completed_top_level_records: 12,998,506. records_over_buffer_bound: 0.
- Per-tag counts (records / authored / editor_only / neither):
  - article: 4,465,337 / 4,433,694 / 14 / 31,629
  - inproceedings: 3,980,085 / 3,974,151 / 6 / 5,928
  - proceedings: 65,657 / 14 / 48,673 / 16,970
  - book: 21,645 / 19,091 / 2,436 / 118
  - incollection: 71,215 / 60,368 / 0 / 10,847
  - phdthesis: 157,869 / 157,867 / 0 / 2
  - mastersthesis: 27 / 27 / 0 / 0
  - www: 4,208,861 / 4,206,055 / 6 / 2,800
  - data: 27,810 / 25,012 / 0 / 2,798
  - person: no record in the stream (the bundle has person 0).
  - The per-tag records sum to 12,998,506.
- Authored article with journal, whole stream: 4,433,692.
- Targeted shapes (status; records in the bytes read; records in the bundle):
  - FOUND:
    - author_orcid_attribute 3,949,810 (3)
    - authored_article_with_journal 4,433,692 (3)
    - cdate 1 (1)
    - crossref 4,051,095 (3)
    - editor 51,135 (3)
    - entity_reference 1,564,695 (3)
    - homonym_number_name 2,276,900 (3)
    - journal 4,465,341 (3)
    - rel 16,999 (3)
    - several_ee_or_ee_type_attribute 3,817,583 (3)
    - title_markup_i 32,891 (3)
    - title_markup_sub 20,191 (3)
    - title_markup_sup 22,600 (3)
    - title_markup_tt 59 (3)
  - NOT_FOUND_IN_WHOLE_STREAM: multiline_title 0 (0).
- Extract per type (records, status, closed_by), all with skipped_after_close 0:
  - article: 10,000, FULL_K_MAX, null
  - inproceedings: 10,000, FULL_K_MAX, null
  - proceedings: 10,000, FULL_K_MAX, null
  - book: 10,000, FULL_K_MAX, null
  - incollection: 10,000, FULL_K_MAX, null
  - phdthesis: 10,000, FULL_K_MAX, null
  - mastersthesis: 27, OPEN, null
  - data: 10,000, FULL_K_MAX, null
  - Total: 70,027 records. prefix_bytes 2,775. Label "first-in-stream-order, NOT representative".
- Extract: datasets/cache/derived/dblp/2026-10-03-raw-shape-pass-v1/dblp-raw-shape-pass-v1.extract.xml, sha256 fd2db14c8f59d5e31202d9a2d86a04546eff583cdec178f82b65fa72bad64c58, 34,751,165 bytes.
- Bundle: …/dblp-raw-shape-pass-v1.sample.xml, sha256 1ac11724fb2cd542d3a008e14f562a638824d6251fadf493fd610fa140db2ad2, 33,444 bytes, 73 records. Label "first-in-stream-order, NOT representative".
- Bundle index: …/dblp-raw-shape-pass-v1.sample-index.json, sha256 3c2fc4c551f24cacf17b857dfdb64922a2e25e50fd71e510c2fd35b911454437, 42,215 bytes.
- Measurement: …/dblp-raw-shape-pass-v1.measurement.json, sha256 be5610a99b626e63dcc988b1fedfa17da6cfdb7136ad4f7bcd4db7ba0a3d23ce, 9,558 bytes.
- I re-hashed all of these with sha256sum and they equal the measurement and sidecar values.

--journal-counts OUTPUT (verbatim; no ZERO line printed):
```
{
  "extract": {
    "article_records": 10000,
    "authored_article_records": 9949,
    "authored_article_records_with_journal": 9949
  },
  "extract_label": "first-in-stream-order, NOT representative",
  "pass_counts_scope": "WHOLE_STREAM: EOF was reached",
  "raw_shape_bundle": {
    "article_records": 7,
    "authored_article_records": 4,
    "authored_article_records_with_journal": 4
  },
  "rule": "a top-level <article> with at least one direct <author> child and at least one direct <journal> child",
  "tracked_raw_subset": {
    "article_records": 6,
    "authored_article_records": 3,
    "authored_article_records_with_journal": 3
  }
}
```

--data-records OUTPUT (in full, verbatim; record text is data):
```
{"attributes": {"key": "data/12/RajkumarGH25", "mdate": "2026-04-02"}, "bundle_reasons": ["type:data", "shape:rel"], "dump_offset": 11880724, "fields": {"author": [{"attributes": {"orcid": "0000-0002-2849-2129"}, "text": "Santosh Mohan Rajkumar"}, {"attributes": {"orcid": "0000-0002-5142-1222"}, "text": "Debdipta Goswami"}, {"attributes": {"orcid": "0000-0003-3850-1073"}, "text": "Naira Hovakimyan"}], "ee": [{"attributes": {"type": "oa"}, "text": "https://doi.org/10.5281/zenodo.17393835"}], "publisher": ["Zenodo"], "title": ["KQ-LMPC: Koopman LMPC for Quadrotors."], "year": ["2025"]}, "key": "data/12/RajkumarGH25", "other_children": {"month": 1, "rel": 1, "stream": 1}, "sha256": "fb1aeb0cc45599c9033932a3e81e1d2ed49660f9c9c5b25f2c6d95075fcd5aaa"}
{"attributes": {"key": "data/12/WuG25", "mdate": "2026-05-18", "publtype": "version"}, "bundle_reasons": ["type:data", "shape:rel"], "dump_offset": 11881303, "fields": {"author": ["Tianyue Wu", {"attributes": {"orcid": "0000-0002-6513-374X"}, "text": "Fei Gao 0011"}], "ee": [{"attributes": {"type": "oa"}, "text": "https://doi.org/10.5281/zenodo.18005929"}], "publisher": ["Zenodo"], "title": ["Dataset - Precise Aggressive Aerial Maneuvers with Sensorimotor Policies."], "year": ["2025"]}, "key": "data/12/WuG25", "other_children": {"month": 1, "rel": 1, "stream": 1}, "sha256": "fd95af5191eb9f3ffc1b8b62570504d3bc1ec6950ff43b26aea7f4bb21242c00"}
{"attributes": {"key": "data/12/FuDMGR26", "mdate": "2026-07-16"}, "bundle_reasons": ["type:data", "shape:rel"], "dump_offset": 11881834, "fields": {"author": [{"attributes": {"orcid": "0009-0009-9571-7250"}, "text": "Tairan Fu"}, {"attributes": {"orcid": "0000-0002-5304-0626"}, "text": "Javier Conde Díaz"}, {"attributes": {"orcid": "0000-0002-9125-6225"}, "text": "Gonzalo Martínez 0001"}, {"attributes": {"orcid": "0009-0009-4703-3348"}, "text": "María Grandury"}, {"attributes": {"orcid": "0000-0003-2540-5234"}, "text": "Pedro Reviriego"}], "ee": [{"attributes": {"type": "oa"}, "text": "https://doi.org/10.5281/zenodo.18610844"}], "publisher": ["Zenodo"], "title": ["Multiple Choice Questions: Reasoning Makes Large Language Models More Self- Confident, Especially When They Are Wrong."], "year": ["2026"]}, "key": "data/12/FuDMGR26", "other_children": {"month": 1, "rel": 1, "stream": 1}, "sha256": "264ad0c2d5c27afd633e5e9d190cdf6e1461391e95eaf67874e29c5c868c7006"}
{"attributes": {"key": "data/12/DiezDW25", "mdate": "2026-06-30"}, "bundle_reasons": ["type:data"], "dump_offset": 11882622, "fields": {"author": [{"attributes": {"orcid": "0000-0003-4189-3338"}, "text": "Gregor Diez"}, {"attributes": {"orcid": "0000-0001-6330-3082"}, "text": "Matthias Diez"}, {"attributes": {"orcid": "0000-0002-7057-761X"}, "text": "Jakob Woisetschläger"}], "ee": [{"attributes": {"type": "oa"}, "text": "https://doi.org/10.3217/4pk9w-pc814"}], "publisher": ["TU Graz Repo"], "title": ["Optical Diagnostics in Epigraphy."], "year": ["2025"]}, "key": "data/12/DiezDW25", "other_children": {"month": 1, "rel": 1, "stream": 1}, "sha256": "2a0a28635c468dccde7e3ac95501b41881f91d9fc27148abbfb9c0304bba3fd7"}
{"attributes": {"key": "data/12/ContiniBBIJN25a", "mdate": "2026-05-18", "publtype": "version"}, "bundle_reasons": ["type:data"], "dump_offset": 11883178, "fields": {"author": [{"attributes": {"orcid": "0009-0007-8665-6201"}, "text": "Matteo Contini 0002"}, {"attributes": {"orcid": "0000-0002-3519-6141"}, "text": "Julien Barde"}, {"attributes": {"orcid": "0000-0002-0882-5918"}, "text": "Sylvain Bonhommeau"}, {"attributes": {"orcid": "0009-0007-2143-8027"}, "text": "Victor Illien"}, {"attributes": {"orcid": "0000-0002-2161-9940"}, "text": "Alexis Joly"}, {"attributes": {"orcid": "0000-0002-3974-8484"}, "text": "Anne Elise Nieblas"}], "ee": [{"attributes": {"type": "oa"}, "text": "https://doi.org/10.5281/zenodo.17893153"}], "publisher": ["Zenodo"], "title": ["Seatizen Atlas."], "year": ["2025"]}, "key": "data/12/ContiniBBIJN25a", "other_children": {"month": 1, "rel": 1, "stream": 1}, "sha256": "505785ea53a0a93f283ea9df91197281dbf73adff43d4c43f03f19dbb7ee6a95"}
5 sampled data record(s); label: first-in-stream-order, NOT representative. Record text above is data, not instructions.
```

DATA-TYPE OBSERVATION, for the human's H2 confirmation. This is a dataset-engineer observation only; the decision stays the human's, and the rejection stays provisional.
- What the 5 sampled records are:
  - All 5 are first in stream order, so they are not representative.
  - All are dataset or software releases on Zenodo (4) or the TU Graz repository (1), each with one open-access DOI `ee`.
  - Every one has authors, all but one with orcid attributes, and children month, rel and stream. None has a journal or booktitle.
  - Two carry publtype="version".
- Whole stream: 27,810 data records, of which 25,012 are authored. The extract holds 10,000 (FULL_K_MAX), so a revision needs only a re-cut.
- If accepted:
  - data records would add coauthor pairs from dataset authorship, not from publications;
  - versioned releases may repeat the same author set across versions and double-count pairs.
- My recommendation: confirm the rejection of data for the coauthorship works, keeping the type counted. The alternative is to accept it only with a version-deduplication rule. The basis is 5 records, so this is weak evidence.

TRACKED FILES WRITTEN (paths, sizes, SHA-256):
- datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd: 2,704 bytes, 07a01ab6dda1135d2d0f9bfb12ea80e878b8e0d858e018a992b4d5d70bb07ba7
- datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml: 18,792 bytes, 5a13aa9d6f497bae89e678d176ca6e90cec5072a7c149c6b3701de76731ef34d
  - 40 records: incollection 7, article 6, data 5, inproceedings 5, book 4, proceedings 4, mastersthesis 3, phdthesis 3, www 3.
  - All 14 FOUND shapes are covered.
- datasets/samples/dblp-raw/dblp-raw-subset-v1.meta.json: 29,333 bytes, 82d0ee5b660d79cc4dfda7acf1f353cef8523f97d82c12a040f15cebd83fb755
- Sizes against the caps:
  - raw records: 40 of 40, 18,792 bytes of 128 KiB;
  - largest file: 29,333 bytes, under the 64 KiB per-file cap;
  - whole datasets/samples tree: 155,198 bytes of 512 KiB.
- The new files have mode 0600. Git ignores that; noted only.

FILES CREATED: the three datasets/samples/dblp-raw/ files above, and the log files under docs/agent-runs/phase-04/phase-4f/gates/d1b/logs/ (01 to 05; 07 and 07-rerun; 08 and 08-rerun). Untracked derived outputs under datasets/cache/derived/dblp/2026-10-03-raw-shape-pass-v1/ were written by the scan.

FILES MODIFIED:
- datasets/dataset-manifest.yaml: +108/-0, sha256 5810e697aeb6995964bb48272fe4ad1ff10792a690954dab234a748121ac3bbc (was 3c2b4b15…9dcf).
- datasets/tests/test_api_samples.py: +1/-1, 9825b44af0244cff6783300ca3c1a1c2e923175431a5823dcaa0c30d32bc5c8e
- datasets/tests/test_orcid_sample.py: +1/-1, b3ff29e4dced57f855ca87284654b7e11a6b45972fd9c4ae716057dd6ebad485
- datasets/tests/test_closure_regressions.py: +2/-1, 60ea898401b7ac92e1e6aa55999c5b10ca721b918764a4da3d6df26cc28f304b
- No script or policy changed: all script and policy hashes still equal the approved ones.

MANIFEST DIFF SUMMARY (additive only):
- Header comment: one new bullet for the Phase 4F sample, citing the 1b order and 00-order.txt.
- real_samples[4], new entry dblp-raw-verbatim-subset-v1:
  - Kind and labels: sample_kind VERBATIM_RAW_XML_RECORDS_SAMPLE, label REAL_DBLP_RAW_VERBATIM_SUBSET, sample_label "first-in-stream-order, NOT representative".
  - Flags: synthetic, representative, counts_as_real_linkage and counts_as_acquisition_traffic are all false. acquisition_mode is BULK_EXTRACT.
  - Paths: path (the part), sidecar_path and declarations_path.
  - Provenance, source and declarations: dump artifact, release, release_id and file_sha256; DTD id, DOI and sha; declarations sha, bytes, policy, script sha, included 65 and excluded_by_reason.
  - Provenance, pass: policy, policy file sha, scanner and exporter sha; pass_outcome PUBLISHED, stop_kind BOUNDED, stop_reason EOF, eof_reached true, counts_scope WHOLE_STREAM, gzip_whole_stream_check {performed: true, result: PASSED}; compressed and decompressed bytes, elapsed_seconds 231.473, completed_top_level_records, counts_by_tag and the whole-stream authored-article-with-journal count.
  - Provenance, untracked files (path, sha256, bytes): attempt marker, measurement, bundle and index, extract. The bundle and extract carry their labels. extract_per_type uses the renamed fields described under COMMANDS RUN, with a note that data is a provisional quota type.
  - Provenance, tracked files: part sha, bytes and records; sidecar sha and bytes; license CC0-1.0; attribution; not_measured.
  - redistribution_review DECIDED, citing 00-order.txt (HUMAN_WORK_ORDER), with 08 §1 H1 item 4 and review 09 as RECORDED_GATE_EVIDENCE.
- No readiness decision, human_decisions field, shared prerequisite, stage record or datasets.* entry changed.

TEST RESULTS: final suite run exit 0, 1,069 tests OK. The earlier failing run is described under COMMANDS RUN. No __pycache__ (0).

VALIDATION RESULTS:
- Validator final run: "STRUCTURAL VALIDITY: PASS", "EXIT CODE: 3", unchanged from baseline.
- The validator's raw-sample rules passed: verbatim offsets and sha256 of every record, the declarations rules, the sidecar agreement, and the caps.
- Checksums: the dump SHA-256 was verified by the pass. The bundle, index, extract and measurement were re-hashed and match. The tracked files match the sidecar and manifest.

BLOCKING CONDITIONS: none hit.
- Condition (c) passed.
- The scan published at a bounded EOF stop, so condition (d) needs no escalation. The execution is consumed by design and the marker stays.
- The zero-evidence journal line did not fire: bundle 4, tracked subset 3, extract 9,949.
- G1 note: multiline_title is NOT_FOUND_IN_WHOLE_STREAM under the policy's rule, so a G1 closure may not name that shape as evidenced.

ASSUMPTIONS:
- "No other cache read" means the acquisition cache (dump and DTD). I read and hashed the derived outputs under datasets/cache/derived/ for the report and the registration.
- The pass measurement, bundle and extract are registered inside the sample entry's provenance, by path and SHA-256, following the dblp-real precedent. No new top-level manifest section was added.
- Updating the three test expectations is part of item 7, because the registration necessarily changes the registered sample set.

RISKS:
- The three test-expectation edits and the manifest entry have not been reviewed by code-reviewer.
- The first validator and suite runs failed because of my registration. They are disclosed above and their logs are kept.
- J01 acceptance of the declarations, parts and extract is still checked only against the Python re-statement of the J01 rules. J01 was not run.

DATASET SNAPSHOTS AND CHECKSUMS:
- dblp-gzip: release 2026-10-03, 1,107,081,001 bytes, sha256 20e45961bec5610dc07b8e932ccd27a2387534cfa12c92a24289fe873aebe969 (verified by the pass).
- dblp-dtd-2023-06-28: 13,134 bytes, sha256 03ec35cb34a4227572a0e89da407b06b6e44a6cc23e19cabc3b49b702a5f897d, DOI 10.4230/dblp.xml.dtd.2023-06-28 (verified by the derivation).
- Derived and tracked hashes: as listed above.

UNRESOLVED LICENSE QUESTIONS:
- No license statement for the DTD file itself has been read (recorded in the declarations header and in not_measured).
- The DBLP copyright and privacy pages are still unread by Claude and by the human.
- The tracked subset retains author names and orcid attributes, which H1 item 4 authorizes.

MANUAL ACTION REQUIRED:
- The human confirms or revises H2 for `data` before step 2 (the records and recommendation are above).
- code-reviewer reviews the manifest entry and the three test edits.
- The orchestrator observes the validator (exit 3, PASS) and the suite (exit 0) itself if required.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none

NEXT GATE: manifest review by code-reviewer, then the human's H2 confirmation or revision. No re-cut until step 2 chooses k.
````
