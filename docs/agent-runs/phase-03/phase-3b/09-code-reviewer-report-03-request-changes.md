VERDICT: REQUEST_CHANGES

This is a narrow request. One defect blocks approval, and one line of documentation should go in with the same repair. Everything else from N1 to N9 and the earlier PARTIAL items is FIXED or an acceptable stated limit, and N10 is FIXED.

I am not giving a conditional APPROVE because the required change is not yet in the files, and approving it unseen would be approval on trust. Re-review can be limited to the diff for R1 and R2 plus the rerun gate.

I traced every finding by hand and ran nothing. Fixture inputs rest on tracing and the tests, as the order allows.

## Required before APPROVE

**R1. MEDIUM. Three facts were deferred that must be known before an authorized acquisition.**
- Files: `/home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml:543, :544, :742`; `/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:115-116, :118`
- Failure input: approve the Crossref bulk route, or the ORCID bulk route, with these items left as `RESOLVED_AT_ACQUISITION` and everything else cleared.
- Trace: `_route_blockers` clears items through `ACQUISITION_CLEARED`. The distribution routes clear on an inherited bucket name (manifest:519) and a DOI landing page (manifest:717, "Individual file URLs are not recorded").
- Impact:
  - Crossref could compute READY with no object key and no current cost for a Requester Pays transfer of a 208 GB file. Only the 2025 estimate exists.
  - ORCID could compute READY with no file URL for a 57.3 GB transfer, so no target is pinned.
  - None of the three is learnable only during acquisition, which contradicts `manifest-schema.md:47, :148`. An approved listing or metadata read transfers no payload. 3A's assumptions already treat figshare article metadata as a listing page holding no records.
  - This weakens the order's rule that unknown required evidence must prevent a readiness claim.
- Required change:
  - Set `requester_pays_2026_object_key`, `requester_pays_current_cost` and `individual_file_urls` back to `UNVERIFIED`, with their next steps.
  - Remove them from `ACQUISITION_RESOLVED_ITEMS`. They then clear through `OBSERVED_DOCUMENTED`.
  - Expect Crossref 31 and ORCID 34 blockers. Update `datasets/tests/**` if any test depends on those items.
- Owner: dataset-engineer

**R2. LOW. The symlink limit is missing from the schema notes.**
- File: `/home/namkhanh/ScholarChain/datasets/schemas/manifest-schema.md:152-159`
- Failure input: a symlink inside the repository pointing at a 3B file passes the denylist, because the comparison uses the canonical string. The report discloses this at line 112. The schema does not.
- Required change: add one line under "What readiness does not prove". No code change.
- Owner: dataset-engineer

## Judgment call 1: the 15 statuses

| Line | Fact | Decision |
|---|---|---|
| 228 | `anonymous_payload_get` | Sound |
| 302 | OpenAlex `schema_version` | Sound; 3A reports none, and it needs a real sample |
| 350 | OpenAlex bulk transfer size | Sound; `OA-BULK-SCAN-BUDGET` still blocks on cost |
| 370 | `anonymous_emr_access_to_bucket` | Sound; a refused request is safe |
| 371 | `old_object_version_reader_access` | Acceptable; the retention limit already assumes no access |
| 372 | `release_identifiable_after_replacement` | Acceptable; see observation O1 |
| 393, 566, 764 | API transfer sizes | Sound; measured on capped pilots |
| 418, 419 | Budget and single-GET limit | Acceptable; the pilot is 10 calls |
| 543, 544 | Requester Pays key and cost | Move back (R1) |
| 741 | `anonymous_figshare_download` | Acceptable; a failed request transfers nothing, as with DBLP |
| 742 | `individual_file_urls` | Move back (R1) |

The test I applied was whether an authorized run would lack a defined target or a cost bound.

## Status of findings

| ID | Status | Variant tried, or basis |
|---|---|---|
| N1 | FIXED | `..`, `./`, `//` and backslash all give `BAD_PATH`; readiness repeats the script check; `.gitkeep` gives `BAD_RETRIEVAL_SCRIPT`. Replay rows 14-16 reach these rules |
| N2 | FIXED | Total artifact bytes are checked against `payload_bytes`; boundary tested at 5 and 6 |
| N3 | FIXED | Names, attributes, text and tail checked. XML comments are dropped by the parser; see O2 |
| N4 | FIXED | `OBSERVED_DOCUMENTED` gives an honest path; the stub no longer cites 3A falsely |
| N5 | FIXED | Exempts date forms on time keys only; `2026-annual` and identity fields stay rejected |
| N6 | FIXED | Title markup accepted; keyed records inside a title rejected |
| N7 | FIXED | Refinement text matches C13, and `additional_evidence` cites it |
| N8 | FIXED | Dataset and route keys covered, and NOT_PLANNED routes restricted; see O3 |
| N9 | FIXED | See judgment call 4 |
| N10 | FIXED | README lines 88-93; three baseline files with `SHA256SUMS`, which verifies OK in `11-baseline-state.txt` |
| H3 | FIXED | Contract fields covered; nested keys are O3 |
| M2 | FIXED | Depends on N1 |
| M3 | FIXED | `fileUri` is anchored to the exact `s3://${RAW_BUCKET}/<source>/snapshot=<release>/<file>` form; the nested-snapshot variant fails |
| M5 | FIXED | Depends on N2 and N9 |
| M8 | FIXED | List values checked; other key names are a documented limit |
| M9 | PARTIAL | Accurate, apart from the symlink line (R2) and "only during acquisition" (R1) |
| L4 | FIXED as documented limit | `samples/README.md:31`; bytes are the hard bound |
| L9 | FIXED | `test_review2_regressions.py` covers N1-N9. Report's statement that 24 tests failed on Repair 01 is unverifiable but plausible |

## New-defect checks

- **`lru_cache` on `default_path_exists`:** no defect. It is keyed on the path string only, so in-memory documents cannot affect it. No test creates a file between checks, and the stub path check sits outside the cache. A long-running process could see stale results, but both scripts are one-shot.
- **`ACQUISITION_RESOLVED_ITEMS`:** enforcement is sound. Non-listed items get `BAD_STATUS`, and distribution routes cannot defer. It holds no masking problem, because line 1140 handles unnamed items first.
- **`schema_version` and `expected_transfer_size`:** deferral is allowed for any source and is documented at `manifest-schema.md:148`. See O4.

## Judgment calls 2 to 6, and N9

1. **Call 2, leaving documentation-readable facts `UNVERIFIED`:** correct.
2. **Call 3, the allowlist:** correct, after R1.
3. **Call 4, N9:** sound and consistent with "do not globally forbid real samples". It is a stage gate. The schema stays, `test_a_properly_classified_real_sample_is_not_forbidden` passes once execution is `IMPLEMENTED`, and no real sample can exist today.
4. **Call 5, total-only limit:** acceptable. The issue names `datasets` rather than the artifact, which is minor.
5. **Call 6, regular files only:** correct.

## Report accuracy

- **Verified:**
  - 247 = 27+54+36+28+39+50+13 by addition, and 247 in the rerun.
  - Nine modified files listed, 8 sample files, 22,807 bytes, and 10 `.py` files.
  - Blockers 19/27/29/33 match the rerun.
  - The drops of 1, 8, 3 and 3 match the deferred statuses exactly.
- **"No source fact changed except N7":** true. The status changes are classifications, and the agent flagged the two doubtful ones. R1 adds a third, `requester_pays_current_cost`, which the report did not flag.
- **Replay:** `08-review-replay-after-repair-02.txt` also lacks N9, which the order's list did not name. The test covers it. The report is candid that its in-process replays predate two small later changes.
- **Not verifiable:** the mutation runs.
- **README:** accurate.

## Observations, not blockers

- **O1.** `release_identifiable_after_replacement` is learnable only after the 2027-01-13 replacement, not during acquisition. The label is loose, but nothing depends on it before then.
- **O2.** `<!-- snapshot=2026-10-03 -->` in the XML fixture escapes the parsed-element rule. Full release identifiers are still caught by the text scan.
- **O3.** Unknown keys nested under `integrity` or `documented_upstream_release` are not rejected.
- **O4.** A later edit could defer Crossref or ORCID `schema_version` without a validator failure. Human diff review covers it, and a per-source allowlist would harden it.
- **O5.** An artifact can pass with `network_requests: 0` if `payload_bytes` is positive.
- **O6.** Unkeyed elements nested inside a title are uncounted, within byte limits.

## Cleanup

`datasets/.repair-baseline/` stays safe as a human action. The pre-repair copies are now archived and verified, so it can go after the final review. It must still be removed before staging and confirmed absent from `git status`.

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: Phase 3B-REVIEW-03, read-only re-review at c7270331d0036144fdc1c041a2ad003277799d5d
FILES CREATED: None
FILES MODIFIED: None
COMMANDS RUN: None. Read, Grep and Glob only.
TEST RESULTS: Not run by me. Supplied output shows Ran 247 tests, OK, exit 0.
VALIDATION RESULTS: Supplied validator exit 3, structural PASS, BLOCKED 4 of 4; planner exit 0; refusals exit 4. Findings verified by code tracing, not execution.
ASSUMPTIONS: S3 object listing and figshare metadata reads transfer no dataset payload, as the 3A evidence treats them.
RISKS: Until R1 is applied, Crossref and ORCID bulk routes could compute READY with no pinned target or current cost.
MANUAL ACTION REQUIRED: Human removes datasets/.repair-baseline/ after final review, before any staging.
BLOCKED-ON OWNER: dataset-engineer for R1 and R2; human for the cleanup.
BLOCKED-ON EVIDENCE: Findings R1 and R2.
NEXT GATE: dataset-engineer applies R1 and R2, orchestrator reruns the gate, code-reviewer re-reviews that diff only.
```

Key files:
- `/home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml`
- `/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py`
- `/home/namkhanh/ScholarChain/datasets/schemas/manifest-schema.md`
- `/home/namkhanh/ScholarChain/docs/agent-runs/phase-03/phase-3b/07-dataset-engineer-repair-02-report.md`
- `/home/namkhanh/ScholarChain/docs/agent-runs/phase-03/README.md`
