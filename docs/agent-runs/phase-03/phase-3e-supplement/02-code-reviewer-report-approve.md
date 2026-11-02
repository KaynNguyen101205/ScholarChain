# code-reviewer report (Phase 3E supplement, final configuration): APPROVE for the ONE attempt

Archived by the orchestrator before execution. Read-only reviewer output (Read/Grep/Glob; ran no commands; relied on orchestrator-recomputed digests and test output). Not a human acceptance record. The earlier REQUEST_CHANGES (`../phase-3e/11-...`) is preserved. Which model the reviewer ran on is not known.

```text
VERDICT: APPROVE (for execution of the ONE attempt, and for the patch as a whole). No blocking finding.
The orchestrator may run, once, exactly:
python3 -B datasets/scripts/acquire_dblp.py --execute --work-order datasets/acquisition-orders/dblp-2026-10-03.yaml
Conditions, none a code change:
(a) immediately before the run, re-verify the 28-entry hash list, datasets/cache absent, `git check-ignore -v datasets/cache/dblp/2026-10-03/dblp-2026-10-03.xml.gz` still matching /datasets/cache/, and free disk at least about 1.2 GB;
(b) run it once; a failure does not authorize a second attempt;
(c) preserve all .part files and the acquisition-result-*.json record;
(d) record local facts only from the observed bytes and the result record.

1. READY is genuine; no loosening beyond what the supplementary order authorized.
- PROJECT_RISK_DECISION is in none of EVIDENCE_CLEARED, ACQUISITION_CLEARED, POLICY_CLEARED, CLEARANCE_STATUSES (validate_manifest.py:230-244, pinned by a test); it clears only through the `special` hook in _item_blockers (2244-2249) calling rate_decision_problems (740-858), placement enforced by a path regex (1136-1138); requires source dblp, mode bulk_extract, item download_rate_limits, LOCAL_CACHE with exact path datasets/cache/dblp/2026-10-03/, provider_limit_state exactly UNKNOWN_UNVERIFIED, all three reviewed-source kinds each with numeric_limit_found false and a limitation, evidence pinned to the supplementary order sha256 b6e89317... (re-hashed), all four risk flags false, mitigations equal to validator constants (type-exact), profile caps, host and four pinned URLs, stage limits <= 8 and 1107094320; unknown keys and value keys rejected.
- OBSERVED_HTTP_METADATA (861-945) limited to route_ids dblp-dtd and dblp-dtd-md5-sidecar; requires HEAD, status 200, exit 0, no redirects, body_verified and checksum_verified false; conflicting content-length rejected; archive digests re-hashed; verification/evidence-kind pairing enforced (1220-1223).
- Scope (691-716, 2337-2378): the three authorization prerequisites cover dblp, bulk_extract, LOCAL_CACHE only; others get a SHARED_PREREQUISITE blocker; a SATISFIED authorization record with no scope covers nothing; declared READY is ignored; no stub or test-path leak into production readiness (path_exists injected only by tests).
- Residual, informational, not new: any OBSERVED_DOCUMENTED item with a SUPPLIED_SUMMARY and a named reader clears via the existing generic rule for any item; item-specific hardening exists only for dblp_licensing_review. Other sources stay blocked by their own gates.
2. Provenance honest. ChatGPT recorded as agent_tool, read_by_human false, read_by_claude false; _reader_problems rejects an agent recorded as human (733-736). HEAD claims match the archived files (DTD: 200, Content-Length 13134, ETag "334e-5ff31445d5140" equal to the 3A live-DTD ETag with bodies not claimed identical; .md5: 200, text/plain, no Content-Length/ETag, two Set-Cookie with redacted values; nothing claimed beyond that). Cited digests match; tests recompute them. Unknown rate limit worded honestly (UNKNOWN/UNVERIFIED, not a statement that no limit exists or that DROPS is unlimited, does not override any known upstream restriction; absence of rate headers in HEAD responses explicitly not treated as absence of a limit). Licensing review has a short excerpt, summary, SUPPLIED_SUMMARY, ChatGPT reader, no full-page-capture claim, no legal conclusion; privacy page kept as an abridged non-binding summary. Local facts remain PENDING_ACQUISITION; no OBSERVED_LOCALLY (test_supplement_regressions.py:93-101).
3. Retrieval IMPLEMENTED/READY justified (check_retrieval_script requires an existing real non-dry-run .py script). The manifest's own next_step says IMPLEMENTED is not APPROVE; the APPROVE gate and explicit --execute remain outside the manifest; the downloader checks authorization_evidence against the 3E order digest bc337652...; the planner says APPROVE and --execute are "not checked here". Nothing reads as authorization.
4. No avoidable failure cause found.
- .md5 HEAD shape (no length, no ETag, Set-Cookie): head() rejects a sidecar length >128 only when present (acquire_dblp.py:680); exchange() accepts a missing length (589-596); Set-Cookie ignored, no cookies sent; fake-transport tests cover the shape.
- Sidecar GET without a length: read_body (614-667) 128-byte cap, ends on an empty read; longer fails safely OBJECT_CAP_REACHED.
- Unobserved gzip .md5 shape: any 200 passes HEAD; parser accepts "<md5>" or "<md5>  <exact filename>" and compares to cbd32910...; other formats fail BAD_SIDECAR, cheaply, since sidecars run before any large transfer.
- Timeouts: READ_TIMEOUT_SECONDS = 60.0 (acquire_dblp.py:74) is a per-socket-operation timeout (dblp_http_transport.py:88), not a total deadline; a ~1.1 GB transfer is not aborted unless the connection stalls 60 s; memory bounded by 64 KiB reads.
- Gzip checks: HEAD requires Content-Length 1107081001 and ETag "41fcb729-65d1396c59225", the GET re-checks both; mismatch aborts before the gzip GET (674-679, 691-698); DTD GET ETag must equal its HEAD ETag.
- Budget exactly 4 HEAD + 4 GET, no slack, none needed on a clean run.
- Failure handling: failed objects leave a .part ("xb", never deleted or overwritten); result JSON written exclusively (808-821); 429 and redirects fail with no retry; preflight refuses a leftover .part or an unverifiable final before network use.
- Low, non-blocking: the cumulative cap leaves 185 bytes for both sidecars (1107094320 - 1107081001 - 13134); expected sidecars ~57 and ~55 bytes fit; a sidecar over ~92 bytes each could trip CUMULATIVE_CAP_REACHED near the end; negligible.
5. Tests pin the guarantees: ~50 RATE_MUTATIONS each re-block; other sources/routes/destinations BLOCKED with scoped blockers present; 429 tests (sidecar HEAD, DTD GET, gzip GET, exit 5 via main); missing/invalid authorization, invalid budgets, unresolved URL evidence block; cap constants tied between validator and downloader (test_supplement_regressions.py:111-118); no weakened guard seen. The pinned supplementary-order digest and file reading from docs/agent-runs are acceptable, conservative, and not harmfully brittle.
6. Planner wording remaining items are cosmetic, not misleading enough to cause a wrong action: acquire_dblp.py:840 "Authorization to execute: NOT GRANTED unless every gate below is clear" (followed by "All gates are clear"); plan_acquisition.py:49-52 "NOT IMPLEMENTED in this stage" (refusal text for planner --execute flags). Fixing the first requires editing the hash-pinned downloader and is not advisable before the attempt.
7. Scope guardrails satisfied by hash and content; changes only under datasets/** plus orchestrator evidence and the pre-existing .gitignore edit; exactly two HEAD requests in evidence; cache absent.

FINDINGS (none blocking)
F1 (low, informational) validate_manifest.py:1133-1140, 1211-1219: generic OBSERVED_DOCUMENTED + SUPPLIED_SUMMARY clears any required-evidence item, not only the licensing review; not new; opens nothing now; follow-up when OpenAlex, Crossref or ORCID are prepared. Owner: dataset-engineer.
F2 (low) acquire_dblp.py:72, 128: sidecar byte allowance (185 total) is tight; negligible for expected formats; no action before the attempt; note for any future downloader revision. Owner: dataset-engineer.
F3 (cosmetic) acquire_dblp.py:840 and plan_acquisition.py:49: stale wording. Owner: dataset-engineer, later patch.

ASSUMPTIONS: orchestrator digest recomputations, hash lists and suite output accurate; unobserved gzip .md5 and large-file GET behave as inherited from 3A; the reviewer did not confirm that dblp.org's text matches the supplied summary, and the manifest does not claim it.
RISKS: a real DROPS throttle, gzip ETag drift or an unexpected sidecar format could fail the one attempt; inherent, fail safe and early where possible, evidence preserved.
NEXT GATE: pre-run re-verification (a), the ONE attempt, record the observed result; a failure needs a new human authorization.
```
