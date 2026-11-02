# code-reviewer report (Phase 3E): REQUEST_CHANGES for execution; preparation diff acceptable

Archived by the orchestrator. Read-only reviewer output (Read/Grep/Glob; ran no commands, relied on the orchestrator-supplied evidence). Not a human acceptance record. Which model the reviewer ran on is not known.

```text
STATUS: COMPLETE
OWNER: code-reviewer (read-only)

VERDICT FOR EXECUTION: REQUEST_CHANGES. Execution is NOT permitted. The route computes BLOCKED with 5 blockers; these are real, unmet gates; the work order forbids executing while they stand. No APPROVE is available.
VERDICT FOR THE PREPARATION DIFF: acceptable; no defect needing a fix for the preparation to be sound. F1-F4 are low/info and non-blocking.

Q1 Configuration bounds: correct. acquisition-orders/dblp-2026-10-03.yaml:11-20 matches the work order (release id, destination, 4 HEAD, 4 GET, 1107094320 bytes, evidence path and sha bc337652...defcf, which the orchestrator's recompute matches). Manifest 226-238 give host, https, 4/4, no retries, no resume, cap 1107094320. Stage limits 8 and 1107094320 (13-19); stage note says it is not READY authorization. 1107081001 + 13134 + two sidecars <= 128 each stays under the cap. All four production script hashes identical in files 03 and 04; tests read do not depend on a script change.
Q2 Provenance: acceptable with a residual label risk. ChatGPT facts recorded as OBSERVED_DOCUMENTED / RECORDED_DOCUMENTATION_READ (manifest 118-121, 144, 154, 155, 184); the enum is forced by the validator (validate_manifest.py:74-75, 726-730), so no alternative label existed. Every entry carries text "SUPPLIED EXTERNAL RESEARCH reported by ChatGPT, not read by Claude or the human"; header lines 3-6 and 01-supplied-external-research.md say the same; no page text, timestamp or curl output invented. None of these entries clears a blocker (gzip MD5 duplicates an inherited value; CC0 and privacy facts do not clear dblp_copyright_page_text), so not a false clearing. License question honestly DECIDED (126-130) as a human-delegated work-order decision with residual_gap that the pages stay unread. DEC-2 (31-36) and SP-PERSONAL-DATA-POSITION (64-69) track work order section 2; no legal basis invented.
Q3 Other sources stay genuinely blocked and none is weakened. SP-RAW-BUCKET OPEN (46); OpenAlex (423-424, 470-471), Crossref (597, 638-639), ORCID (OR-* OPEN, DEC-3 PENDING, routes PROPOSED_PENDING_DECISION) have independent blockers; tests pin all sources BLOCKED (test_manifest_structure.py:34-40, test_local_destination.py:37-40). The SATISFIED shared prerequisites are scoped by statement to DBLP and ONE acquisition; legitimate use given the single status. Stage IMPLEMENTED with positive limits legitimately records this order's authorization (check_stage validate_manifest.py:796-812; _stage_blockers 1783-1795); it makes no route READY and no readiness rule was altered.
Q4 The five dblp blockers are genuine gaps; the route correctly stays BLOCKED.
 1. download_rate_limits UNVERIFIED (manifest 284): no numeric DROPS limit supplied; OBSERVED_DOCUMENTED needs an observed limit; RESOLVED_AT_ACQUISITION is rejected (validate_manifest.py:111-119, 1212). The validator has no honest state for "no limit documented". Needs a human decision plus a schema/validator change, which is a separate work order (not allowed under "do not modify readiness rules to make this pass").
 2. dblp_copyright_page_text UNVERIFIED (285): the item asks for page text; only a one-sentence paraphrase supplied. A human could decide the paraphrase suffices and record it OBSERVED_DOCUMENTED; the validator would permit that only as an explicit human decision. The owner was right not to clear it unilaterally.
 3. dblp-dtd PROPOSED (213): the supplied page is the DROPS artifact page, not the storage URL; no observation of the URL itself.
 4. dblp-dtd-md5-sidecar PROPOSED (214): same.
    For 3 and 4, EVIDENCE_CLEARED excludes RESOLVED_AT_ACQUISITION (validate_manifest.py:107, 1762); a human must record an observation, or the schema must change; a truthful clearing is impossible without an earlier request, which one bounded run does not allow.
 5. retrieval CODE_PRESENT_NOT_AUTHORIZED (249): may move to IMPLEMENTED only after 1-4 clear (validate_manifest.py:1767-1772); changing it now would be a false clearing.
 Clearable legitimately without weakening anything: only item 2 (explicit human decision) and item 5 (once the others clear). Items 1, 3, 4 need human-supplied observations or a ratified rule change.
Q5 Tests pin new state and do not weaken a guard (test_local_destination.py:74, test_modes_and_readiness.py:308, 321, test_review_regressions.py:327, test_manifest_structure.py:267, test_review2_regressions.py:302 set the earlier state explicitly; blocked-state assertions remain: test_manifest_structure.py:34-40, test_acquire_dblp.py:1055-1061 incl. retrieval kind {"NOT_AUTHORIZED"}, test_local_destination.py:24-35; authorization-claim rejection tests intact test_acquire_dblp.py:1075-1084). Run-ID test (test_acquire_dblp.py:923-965) is deterministic (exact regex, injected random_source, fixed clocks 2031 and 2044, clock independence, no probabilistic assertion). test_a_failure_also_leaves_a_truthful_record... (912-921) still draws three real random ids; 128-bit, effectively collision-free.
Q6 Nothing lets execution run while a gate is unmet; nothing fabricated. Downloader refuses unless READY (dry runs, file 08). observed_downloaded_size and local_sha256 PENDING_ACQUISITION; locally_acquired_artifacts and real_samples empty; validation_commands NOT_YET_RUN (pinned by tests). Order sha256 matches the orchestrator's recompute.

FINDINGS
F1 (low) manifest-schema.md:46 and 148; verification label at manifest lines 121, 144, 154, 155, 184. RECORDED_DOCUMENTATION_READ is mandatory for OBSERVED_DOCUMENTED but the schema defines it as a person's read. A consumer reading only status and verification could take ChatGPT-reported facts as human or Claude reads. Provenance risk only; free-text attribution prevents an actual false clearing. Owner: dataset-engineer. Suggested: a schema note that a recorded supplied third-party report must carry an attribution field; do not add an enum without a validator change.
F2 (low) plan_acquisition.py:5, 135, 144. Planner prints "Acquisition execution: NOT IMPLEMENTED" and "separate execution work order is recorded" (file 09 lines 3 and 53) while stage.acquisition_execution is IMPLEMENTED and the order exists. Misleading, pinned by tests (test_cli_and_offline.py:220, 274, test_acquire_dblp.py:1129-1131); cosmetic, affects no gate. Owner: dataset-engineer, later work order; no change requested now since production is claimed unchanged.
F3 (info) SP-LOCAL-CACHE-IGNORE-RULE (70-76) cites the Phase 3C observation; the orchestrator re-confirmed it for this stage (.gitignore:104) but that re-check is not recorded in the manifest; not required.
F4 (info) The three shared prerequisites are SATISFIED for all four sources only through scope text; future source-specific tooling reading only the status could over-read it. No current impact.

ASSUMPTIONS: could not recompute any sha256 or run git; script and work-order hashes rest on the orchestrator's lists and recompute; judged "weakening" from current test text, not a diff.
MANUAL ACTION REQUIRED: a human decision on the open gaps if execution is still wanted.
BLOCKED-ON OWNER: human (rate-limit and DTD-route gaps); dataset-engineer (F1, F2 wording or doc notes).
NEXT GATE: human decision on the gaps, then recompute the route. If it computes READY, a fresh review of that final configuration is needed before any run.
```

## Orchestrator disposition

- No execution was attempted, per the work order and this verdict.
- F1 and F2 are low and were not routed in this stage. F2 shows a planner wording problem that will mislead the operator once stage execution is IMPLEMENTED; it is carried forward.
- The human decisions below were left to the human; the orchestrator made none and cleared none.
