# code-reviewer 3G-REVIEW-3 (final delta): APPROVE, 3 low + 2 informational

Archived by the orchestrator, condensed from the read-only reviewer's hand-back (Read/Grep/Glob; ran nothing). Model output, not human acceptance.

VERDICT: APPROVE, no blocking findings.
Verified by reading: (1) derived samples judged by derived_source_problem (validate_manifest.py:2132-2136, 2176-2197): matching locally_acquired artifact, stage IMPLEMENTED, run_id and order_id, LOCALLY_ACQUIRED_BYTES, file sha256 equality, plus 12-field sidecar agreement; (2) non-derived real samples keep the stage gate (:2137-2138), proven by tests; (3) the test-only wrapper (dataset_test_support.py:198-219) drops dblp-real files only when no derived entry is registered, patches validate_document in-process only, production and CLI unchanged; (4) production detection of unregistered files, empty, synthetic-labelled and fixture-labelled real samples, each with a test; (5) pre_closure_manifest and three test edits do not weaken protections beyond the wrapper's hidden files; (6) manifest counts, hashes, limits, evidence headings agree with the measurement and export evidence; (7) v1 files and v2 files identical between 02 and 08 hash lists.

Findings (owner dataset-engineer, hardening, none blocking):
- L1: validator does not hash the ignored cache, so a manifest edited consistently across artifact, provenance and sidecar would pass; sidecar agreement does not cover run_id/order_id.
- L2: validate_manifest.py:2184-2186 last matching artifact id wins; a duplicate artifact_id is not rejected.
- L3: no test proves production reports UNREGISTERED_SAMPLE_FILE for dblp-real/* when the derived entry is absent (wrapper masks that case in tests); suggest one unwrapped/CLI test.
- I1: DerivedSampleJudgedBySourceAcquisition sits after the `__main__` block in test_real_subset.py, so direct execution skips it (discovery runs it).
- I2: .gitignore, build.sbt, project/versions.properties were already modified at session start (preexisting, outside this attempt).
Not verified by reviewer: attempt-1 cache outputs, real gzip digest, subset file contents beyond hashes, the 642-test result.
