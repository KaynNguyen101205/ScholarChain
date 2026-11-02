# dataset-engineer report (Phase 3D, offline bounded downloader)

Archived by the orchestrator from the subagent's final report. Subagent output; not a human record. Condensed in layout only; all stated facts, hashes and decisions preserved. Test results below were observed by the owner; the orchestrator inspected rather than repeated them (see `03-orchestrator-inspection.txt`).

```text
STATUS: COMPLETE
OWNER: dataset-engineer
WORK ORDER: Phase 3D, bounded local DBLP downloader, OFFLINE ONLY

FILES CREATED (datasets/):
- scripts/acquire_dblp.py (downloader core; no network import; injectable transport)
- scripts/dblp_http_transport.py (only real HTTPS transport; imports only http.client, ssl, re, typing; loaded lazily by build_real_transport() after every gate passes; no test constructs it)
- tests/test_acquire_dblp.py (59 tests, fake transport, temp dirs only)
FILES MODIFIED (datasets/): dataset-manifest.yaml, scripts/validate_manifest.py, scripts/plan_acquisition.py, tests/test_cli_and_offline.py, tests/test_local_destination.py, README.md, schemas/manifest-schema.md, schemas/sampling-and-resource-limits.md, schemas/dblp.md

COMMANDS RUN (observed by owner):
- AST syntax parse of scripts/*.py and tests/*.py: no failures
- python3 -B datasets/scripts/acquire_dblp.py: exit 0 (dry-run plan)
- python3 -B datasets/scripts/plan_acquisition.py --execute: exit 4, original refusal
- python3 -B datasets/scripts/validate_manifest.py: structural PASS, all four sources BLOCKED, exit 3
- cd datasets/tests && python3 -B -m unittest test_acquire_dblp test_cli_and_offline test_local_destination: Ran 108, OK
- sha256sum of scripts, tests, manifest, schemas, README recorded before the final run (archived as 05-pre-final-run.sha256)
- FINAL, once: python3 -B -m unittest discover -s datasets/tests -> Ran 329 tests in 27.523s, OK, exit 0
- post-run sha256 diff vs pre-run list: UNCHANGED (no rerun needed)
- datasets/cache absent; no __pycache__/.pyc under datasets/
- One Bash call was blocked by guard-dangerous (sha256 output mistakenly redirected toward a path under .claude/). It did not run and wrote nothing; redone with the scratchpad path.

Key hashes: acquire_dblp.py ac9a4b1e0746c1be28850fb36af5146726b5fb6171d81c8b209848307401e776; dblp_http_transport.py 2a837ca19b7fc84cd8bd0e063ffa86741045b64ea15c9984a2e7158eda276b5c; plan_acquisition.py fe7f7d13bfdb8b266ff23b96bbb0f811bfdc407d880b97ed269bd98d18aae3f3; validate_manifest.py 881003dc399253d9fe501401694dcbb886761a977f5cadee590797eee3e89072; test_acquire_dblp.py 751bd711f633fe77de2f4d342a4e76870b00182706939643548d3cb05c75866d; dataset-manifest.yaml 950aacba59ada1408f3afd9c9a8d2fff74e7b9be71b4a3d0061d98ffcb84f998; manifest-schema.md 1f24af5847be41bb148039b8370f0dc9a43d350aa949e10edb2df13c858ec24e

TEST RESULTS: 329/329 pass (270 prior + 59 new): dry run builds no transport and writes nothing; unauthorized --execute exits 4 with no transport; a valid work order cannot make a BLOCKED route run; URL/host pinning; each gate blocks alone (15 cases); redirects 301/302/303/307/308 rejected on HEAD and GET; request budgets incl. failed attempts; body-byte accounting for oversize, cumulative-cap, incomplete, reset, non-200, HEAD-with-body; length/ETag mismatches abort before gzip GET; MD5 mismatch and sidecar disagreement; .part kept on failure; rename keeps inode; existing .part / unknown final / symlinked final refused pre-network; verified final reused; result record flagged FAKE_TRANSPORT_TEST_NOT_ACQUISITION_EVIDENCE and never overwritten; planner refusals unchanged; static AST checks on both modules.

DESIGN / WORDING
- New retrieval.status CODE_PRESENT_NOT_AUTHORIZED (needs next_step and existing script; not IMPLEMENTED; route stays BLOCKED). stage.acquisition_execution stays NOT_IMPLEMENTED; authorized_limits 0/0; validator still rejects APPROVED profile and nonzero limits. SP-EXECUTION-PATH stays OPEN. dblp retrieval blocker kind is NOT_AUTHORIZED.
- DTD: dblp-dtd now proposed_url = versioned 2023-06-28 DROPS DTD, PROPOSED, HUMAN_SUPPLIED_CURSOR_ADVISORY, no value; added dblp-dtd-md5-sidecar likewise. Live https://dblp.org/xml/dblp.dtd evidence kept (official_links.documentation and an OBSERVED_INHERITED entry citing 3A "DBLP, item 2"; no observation shows live bytes equal the versioned DTD). Two PROPOSED routes are now UNRESOLVED_ROUTE blockers for dblp.
- SP-LOCAL-CACHE-IGNORE-RULE: now SATISFIED as a working-tree verification note citing `git check-ignore -v` -> `.gitignore:104:/datasets/cache/`, exit 0, observed by the orchestrator 2026-11-01 in Phase 3C (evidence: phase-3c/03-orchestrator-verification.txt). No must-be-committed wording. Satisfaction exists only in the uncommitted working tree; the downloader re-checks the working-tree .gitignore for /datasets/cache/ before writing and fails closed.
- test_cli_and_offline.py: old "no network/no write" scan split: planner and validator keep full checks; acquire_dblp.py keeps network-import and process bans but may write cache files; only dblp_http_transport.py may import http.client and ssl (own static test).

BOUNDS IN CODE (manifest cannot raise them): host drops.dagstuhl.de over https with cert verification; no redirect, retry or resume (existing .part refuses the run); <=4 HEAD and <=4 GET, every attempt counted; every received body byte counted vs per-object and cumulative cap 1107094320 (gzip cap = expected size, sidecar cap 128 bytes, refused bodies read at most 4096 bytes); chunked streaming to one .part, rename only after size, pinned MD5 and sidecar MD5 agree; no decompression; order: HEAD both sidecars, GET both sidecars, HEAD gzip and DTD, GET DTD, GET gzip; ETag a change token only (gzip ETag compared; DTD ETag not enforced because its 3A provenance is unclear).

PROPOSED EXECUTION COMMAND (refuses today, exit 4 before any transport):
python3 -B datasets/scripts/acquire_dblp.py --execute --work-order datasets/acquisition-orders/dblp-2026-10-03.yaml
Refusal reasons today: route BLOCKED not READY (with blockers); stage.authorized_limits not positive; work-order record absent.
Exit codes: 0 ok/dry run, 1 invalid manifest or profile, 2 usage, 4 refused, 5 failed after first request with partial evidence kept.

EXECUTION WORK-ORDER RECORD FORMAT: YAML at datasets/acquisition-orders/<name>.yaml (none exists). Fields: order_schema_version dblp-acquisition-order-v1; order_id (3-64 of letters, digits, _ . -); source dblp; mode bulk_extract; release_id "10.4230/dblp.xml.2026-10-03"; destination datasets/cache/dblp/2026-10-03/; issued_by human; order_status ISSUED; authorized: max_head_requests (1-4), max_get_requests (1-4), max_body_bytes (1-1107094320), each within the profile and stage.authorized_limits; authorization_evidence: path (existing regular file under docs/agent-runs/, not under phase-3a/3b/3c/3d) and sha256 matching it. Documented in schemas/manifest-schema.md, section "DBLP downloader, code present and not authorized".

REMAINING EXECUTION PREREQUISITES (all human, none assumed): route READY (stage acquisition_execution IMPLEMENTED with positive limits; DEC-2-DBLP-FULL-DUMP-PLAN DECIDED; SP-ACQUISITION-WORK-ORDER, SP-EXECUTION-PATH, SP-PERSONAL-DATA-POSITION SATISFIED; license questions DECIDED after a human reads the DBLP copyright and privacy pages; download_rate_limits and dblp_copyright_page_text evidence; destination, subset rule, incremental strategy, proposed_limits DECIDED; route APPROVED; dblp-dtd and dblp-dtd-md5-sidecar routes cleared; retrieval.status changed to IMPLEMENTED with script datasets/scripts/acquire_dblp.py); a valid execution work-order record; working-tree .gitignore rule present (observed).

CURSOR-ADVISORY (human-supplied, unverified): gzip size 1107081001, MD5 cbd329100ea1bbb2873fa2f6d414ea00, ETag "41fcb729-65d1396c59225"; DTD size 13134, MD5 96e4283e71886dec2173718957293648; versioned DTD URL and both .md5 sidecar URLs. Nothing marked OBSERVED; nothing captured. The gzip size/MD5/ETag also match untouched Phase 3A OBSERVED_INHERITED entries. Tracked manifest keeps observed_downloaded_size and local_sha256 PENDING_ACQUISITION and locally_acquired_artifacts empty.

ASSUMPTIONS: PyYAML available (validator already uses it); datasets/scripts/** acceptable for the downloader; datasets/acquisition-orders/ is a new location for the human record (not created).
RISKS: work-order check proves structure, bounds and an evidence-file digest only, not human authorship (documented; diff review stays the control); .gitignore satisfaction is working-tree only; real HTTPS transport never exercised live (rests on http.client semantics and static tests); MD5 via hashlib.md5(usedforsecurity=False) as the publisher's integrity format; cumulative cap leaves 185 bytes for sidecars beyond gzip + DTD (real sidecars probably ~57 bytes each).
MANUAL ACTION REQUIRED: none for this order.

DECISIONS NEEDING HUMAN INPUT
1. Keep datasets/acquisition-orders/<name>.yaml as the work-order location, and the exclusion of phase-3c/3d evidence as authorization evidence?
2. Retrieval/stage status vocabulary: a third retrieval status was added instead of a stage-level third value.
3. Should the two PROPOSED DTD routes remain readiness blockers (owner: yes, unverified)?
4. Should the DTD ETag (OBSERVED_INHERITED in manifest) also be enforced (not enforced now; 3A provenance unclear)?
BLOCKED-ON OWNER: none
NEXT GATE: code-reviewer, then a human decision on execution authorization, which this order does not give.
```
