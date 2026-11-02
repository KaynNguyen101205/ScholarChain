# dataset-engineer report (Phase 3F, order 3F-DATASET-1): COMPLETE

Archived by the orchestrator from the subagent hand-back (model output, not a human acceptance record; model unknown). The orchestrator re-computed the sha256 of every file listed below and they match the report. The orchestrator did NOT rerun the dataset suite; test counts and exit codes are the agent's observations.

```text
OWNER: dataset-engineer; WORK ORDER: 3F-DATASET-1 (human order section B); scala boundary: not touched
SUMMARY: default dataset suite no longer reads the real cache. The real-cache audit is an explicit standalone script, datasets/scripts/audit_cache.py
  (exit 0 pass, 1 differences, 3 missing prerequisite with an actionable message). Its comparison logic is tested on synthetic temp fixtures in the default suite.
  No datasets/cache/** file was read, listed, moved, hashed or decompressed by the agent; the audit was run only in a cache-less copy.
FILES CREATED:  datasets/scripts/audit_cache.py f9076bc5...28e5 ; datasets/tests/test_cache_bookkeeping.py dad9bed7...04f6
FILES MODIFIED: datasets/tests/test_closure_regressions.py 7f286fec...64e0 ; datasets/tests/test_cli_and_offline.py 8c25ab6e...7290 (audit_cache.py added to DRY_RUN_SCRIPTS) ; datasets/README.md 62ec16ab...7e... (see sha list in orchestrator check)
UNCHANGED (orchestrator re-hashed; match the agent's list): dblp-2026-10-03.yaml b178223b... (order_status: CONSUMED), acquire_dblp.py 638de0e6..., dblp_http_transport.py f4c7eda8..., plan_acquisition.py e45667dd..., validate_manifest.py cea9ed15..., dataset-manifest.yaml 8e0833ac...
DESIGN: audit is a standalone script (running it is the opt-in), not a test_*.py module, no skipIf. Files <= 1 MiB (DTD, two sidecars, run-record copy) are size- and digest-checked; the 1,107,081,001-byte gzip is lstat-only, never opened/read/hashed/decompressed/parsed/gzip -t.
  Reports extra, missing, duplicate-recorded files; the archived run record is hashed against the recorded digest.
TESTS: closure test renames/removals (old stat/hash-of-real-cache assertions moved to synthetic DirectoryBookkeeping tests and the audit script; test_the_cache_holds_exactly_the_five_recorded_files removed and replaced by synthetic extra/missing tests);
  new test_cache_bookkeeping.py has 26 tests (DirectoryBookkeeping 13, ExplicitAuditCommand 7, AuditStaysMetadataOnly 3, DefaultSuiteDoesNotReadTheRealCache 2). Consumed-order tests were already synthetic and are unchanged.
RESULTS (agent-observed): repo root `python3 -B -m unittest discover -s datasets/tests` -> Ran 484 tests OK exit 0 (real cache present on disk, not read by the suite);
  rsync copy excluding /datasets/cache -> Ran 484 tests OK exit 0; audit in the copy -> exit 3 with the actionable "PREREQUISITE MISSING ..." message, stdout empty.
  Three iteration failures in new tests (wrong length constant, hash limit below run-record size) were fixed before the final runs. One scratch `rm -rf` was blocked by guard-dangerous.sh (not run); re-done without deletion.
CAVEAT: planner/gate tests call production code that does is_symlink()/exists() on the cache path components of the real repo root (no file read, hash or listing); production not changed because the order forbids it.
RISKS: the real-cache audit has never been run against the real files (by order); a human or a later work order must run `python3 -B datasets/scripts/audit_cache.py` in the original checkout when wanted. The gzip digest is never recomputed by any check.
REMAINING DATASET QUESTIONS (unchanged): license/personal-data questions, DBLP record count, DOI coverage and linkage yield unmeasured; real_samples empty; request-timestamp reversal (01:47:00Z vs 01:46:59Z) cause not established; OpenAlex/Crossref/ORCID acquired nothing and BLOCKED.
NEXT GATE: code-reviewer review of the datasets/** diff.
```
