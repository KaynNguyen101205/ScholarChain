# dataset-engineer report (Phase 3C, datasets/**)

Archived by the orchestrator. Subagent model output, stored as issued (condensed only by omitting nothing of substance; section headings preserved). Not a human record.

Note: the work order asked for one final full-suite run. The owner reports running the full suite twice on green (once more after documentation-only edits). The orchestrator separately re-observed the suite once (see `03-orchestrator-verification.txt`).

```text
STATUS: COMPLETE
OWNER: dataset-engineer
WORK ORDER: Phase 3C preparation, local DBLP acquisition contract (preparation edits only, no acquisition)

FILES CREATED:
- datasets/tests/test_local_destination.py (22 new tests)

FILES MODIFIED (all under datasets/**; nothing staged or committed):
- datasets/dataset-manifest.yaml
- datasets/scripts/validate_manifest.py
- datasets/scripts/plan_acquisition.py
- datasets/schemas/sampling-and-resource-limits.md
- datasets/schemas/manifest-schema.md
- datasets/schemas/dblp.md
- datasets/tests/dataset_test_support.py (READY stub now also decides a route's acquisition_destination)
- datasets/tests/test_cli_and_offline.py (planner expectations: LOCAL_CACHE destination line, "at most 4 HEAD and 4 GET" instead of "three GETs")
- datasets/tests/test_modes_and_readiness.py (the `shared` single-open-fact case used shared_prerequisites[0] = SP-RAW-BUCKET, which no longer applies to local DBLP; it now targets SP-PERSONAL-DATA-POSITION)
Did not touch .gitignore, docs/, hooks, or markers. Did not verify ignore status.

CHANGES
1. Destination-aware readiness. SP-RAW-BUCKET carries `required_for_destination: S3`. A source's shared blockers drop it only when every active route selects LOCAL_CACHE. A route with no declared destination defaults to S3. Only SP-RAW-BUCKET may carry the field, and only as S3; narrowing, deleting the marker, or moving it is a validation error. SP-PERSONAL-DATA-POSITION now names the local cache as personal data; legal basis and retention stay undecided. No unresolved question cleared. SP-LOCAL-CACHE-IGNORE-RULE and the license questions unchanged and still block DBLP.
2. LOCAL_CACHE destination. DBLP bulk route has acquisition_destination {kind: LOCAL_CACHE, path: datasets/cache/dblp/2026-10-03/, status: PROPOSED}. s3_raw_prefix stays as the separate future cloud destination. New validator function local_cache_path_problem rejects empty, absolute, ~, backslash, empty-segment, "." and ".." segments, odd characters, missing trailing slash, and anything outside datasets/cache/<source>/. The route requires exact datasets/cache/<source>/<partition_label>/. Errors: BAD_DESTINATION_KIND, BAD_LOCAL_PATH, BAD_DESTINATION. An undecided destination is a route blocker. Planner prints "proposed destination: LOCAL_CACHE <path> (PROPOSED, not authorized, nothing is created by this planner)" and a separate "future cloud destination, not selected" line. Other sources still print S3.
3. Pending observations and JDK. observed_downloaded_size and integrity.local_sha256 stay PENDING_ACQUISITION; a test pins that they are not blockers. The JDK 17 item moved from required_acquisition_evidence to route list deferred_downstream_requirements (status UNVERIFIED, "later Hadoop parser work"); planner prints it as not a prerequisite of retrieval.
4. Proposed first-execution profile: in the manifest as proposed_first_execution_profile (validator requires status PROPOSED), in planner output, and in a new section of sampling-and-resource-limits.md. Covers drops.dagstuhl.de over HTTPS, four fixed objects, 4 HEAD / 4 GET with redirects counted, no retries or resume, body cap 1107094320, one .part file renamed without copy, no decompressed XML, real samples in the ignored cache (200 records, 2621440 bytes), 1 GiB streaming bound, sampler gate. Old proposed_limits "three GETs, one resume" now says superseded.
5. Network authorization still zero. stage.authorized_limits 0/0, retrieval NOT_IMPLEMENTED. Planner refuses --execute, --download, --allow-download with exit 4, each covered by a test.

COMMANDS RUN (from repo root)
- python3 -I -B datasets/scripts/validate_manifest.py | head -40: structural PASS (BrokenPipe traceback only from `head`).
- python3 -B datasets/scripts/plan_acquisition.py --source dblp --mode bulk_extract: plan printed, LOCAL_CACHE destination, no SP-RAW-BUCKET.
- python3 -B -m unittest discover -s datasets/tests -p test_local_destination.py: first run 2 failures (test-expectation error, missing stub update); after fix Ran 22 tests, OK.
- ... -p test_cli_and_offline.py: first run 1 failure (planner expectations), passed after update.
- full suite: 1 failure (test_each_single_open_fact_blocks_the_source[shared]), fixed as above.
- full suite: Ran 270 tests, OK, exit 0 (first green).
- full suite rerun after three schema .md edits: Ran 270 tests, OK, exit 0.
- python3 -I -B datasets/scripts/validate_manifest.py: exit 3 (documented "structural PASS, sources BLOCKED").
- python3 -B datasets/scripts/plan_acquisition.py --execute: exit 4, REFUSED.

TEST RESULTS: 270 tests OK, exit 0 (248 existing + 22 new).
VALIDATION RESULTS: manifest structural PASS, 17/17 assignment fields. DBLP BLOCKED with 18 blockers, none SP-RAW-BUCKET. OpenAlex, Crossref, ORCID still BLOCKED and still list SP-RAW-BUCKET. No separate Python syntax check beyond tests importing the scripts.

CURSOR-ADVISORY FACTS (human-supplied, NOT verified by Claude, no network used, no raw captures invented)
- Release DOI 10.4230/dblp.xml.2026-10-03; gzip URL, size 1107081001, MD5 cbd329100ea1bbb2873fa2f6d414ea00, ETag "41fcb729-65d1396c59225", sidecar = URL + .md5.
- DTD URL (2023-06-28), 13134 bytes, reported MD5 96e4283e71886dec2173718957293648, sidecar = URL + .md5.
- Cache location, retention rule, sample bounds, request/body-cap/memory bounds from the work order.
- Recorded only inside the PROPOSED profile, labelled HUMAN_SUPPLIED_CURSOR_ADVISORY, as expectations to check at acquisition. No OBSERVED status, no evidence block.

OBSERVED IN THE REPO BY OWNER
- gzip size, MD5, ETag already in the manifest as OBSERVED_INHERITED from Phase 3A; advisory agrees. DTD MD5, sidecar URLs and versioned DTD URL have no other support (manifest DTD ETag "334e-5ff31445d5140" is for the live dblp.org DTD).
- Existing `dblp-dtd` distribution route still points at https://dblp.org/xml/dblp.dtd; unchanged, so the versioned DTD is not yet a distribution route.

ASSUMPTIONS
- A route's destination kind is the readiness signal. Mixed routes need the union of prerequisites.
- Only the DBLP bulk route selects LOCAL_CACHE.
- Fixed objects and expected hashes live in the PROPOSED profile, not in distribution_routes.

RISKS
- Two edited tests changed because the contract changed; reviewer to confirm the SP-RAW-BUCKET retargeting in test_modes_and_readiness.py.
- Planner LOCAL_CACHE branch keyed on the destination dict only; nothing checks the directory exists or is ignored (by design).
- 1 GiB bound and sampler quotas are proposals; sampler semantics undefined.

MANUAL ACTION REQUIRED: a human must decide DEC-2-DBLP-FULL-DUMP-PLAN, accept or amend the profile, issue a bounded acquisition work order that sets stage limits above zero, and read the DBLP copyright and privacy pages.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none

REMAINING EXECUTION PREREQUISITES (planner output for local DBLP)
- STAGE_GATE: acquisition_execution NOT IMPLEMENTED; authorized network_requests and payload_bytes 0.
- SP-EXECUTION-PATH: no bounded downloader exists; must not be implemented before authorization.
- SP-ACQUISITION-WORK-ORDER.
- SP-PERSONAL-DATA-POSITION: legal basis and retention (human).
- SP-LOCAL-CACHE-IGNORE-RULE: build-engineer's /datasets/cache/ rule.
- DEC-2-DBLP-FULL-DUMP-PLAN: PENDING.
- DBLP copyright and privacy page license question: UNVERIFIED.
- selected_subset_rule and incremental_update_strategy: PROPOSED.
- Route level: acquisition_destination PROPOSED, route PROPOSED_PENDING_DECISION, download_rate_limits and dblp_copyright_page_text UNVERIFIED, proposed_limits PROPOSED, retrieval NOT_IMPLEMENTED.
- Not prerequisites: observed size, local SHA-256, JDK property.

PROPOSED DOWNLOAD ORDER (proposal only)
1. HEAD the gzip .md5 and DTD .md5 sidecars.
2. GET both sidecars, record expected MD5s.
3. HEAD the gzip and the DTD; compare size and ETag with expected values.
4. GET the DTD; check size and MD5.
5. GET the gzip into one .part file under the body cap; check size, ETag, MD5.
6. Rename the .part file, compute local SHA-256, record observed size and retrieval time.
Max 4 HEAD and 4 GET, no retries or resume; a redirect to an unlisted host aborts.

NEXT GATE: manifest review and code review; orchestrator verifies .gitignore; then a human acquisition decision.
```
