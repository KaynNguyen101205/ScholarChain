# Record 526: code-reviewer 5A-CR-70 — b2 source-pin and retired-state test delta (record 524): APPROVE

Stored by the orchestrator. Order `525`. Read-only.

**Verdict: APPROVE** — the manifest records exactly the human pin; the one-line order change is required by the validator binding; the Stage F gate binds the confirmation to the Stage R report, the re-derived plan (c4ccc603…, 30 strata, 67 GETs, 67 credits, 5,382 records) and the credit ceiling (22 + 67 + 0 ≤ 112); retargeted tests keep their guarantees; Stage F limits equal human order 521 §2. L1/L2 (LOW, documentation, dataset-engineer, later): manifest-schema.md pin wording. INFO I3: the b2 Stage R credits are tracked in record 520 (cite for the same-day check).

## Reviewer report (verbatim)

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 5A-CR-70, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/525-code-reviewer-b2-pin-order.txt. Reviewed the b2 source-pin and retired-state test delta (record 524 and 524-b2-pin-confirm.diff) against human order 521 §1-§2, confirmation 522, the issued state (513, 516, 518) and the Stage R report (520).
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used only Read, Grep and Glob. I did not open datasets/cache, the TestPki files, or anything gold, packet or label.
TEST RESULTS: I ran no tests. I take the owner's observed `datasets/tests` result (1731 OK, "inventory matches") and the validator output from record 524.
VALIDATION RESULTS: see CHECKS 1-5 below.

VERDICT: APPROVE

Summary: the delta records exactly the human's pin. Nothing in b1 changes. The one-line order change is required by the validator. The Stage F gate binds the confirmation to the Stage R report, the plan and the credit ceiling. The retargeted tests keep what they guarded. The Stage F limits equal 521 §2. Nothing blocks. There are two LOW documentation findings and some INFO notes.

CHECKS (each verified against the files)

1. The manifest records exactly the human's pin, and nothing else changes.
   - /home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml:1045-1049 has `source_pin` with:
     - state CONFIRMED
     - candidates [S4210231368]
     - pinned_source_ids [S4210231368]
     - confirmation {path: docs/agent-runs/phase-05/phase-5a/522-b2-pin-confirmation.json, sha256: 3a708aa9…c4d6}
   - The order pin at :1012 is 89c29d24….
   - batch_state stays ISSUED (:1011).
   - I compared the issued b2 section in 516-b2-issuance.diff with the current file. Only three things differ: the one comment line (now three lines, :1000-1002), the order sha256, and source_pin. Issuance, retention 2026-11-26, items HUMAN_RULING with record 513, bounds and the note are byte-identical in the text.
   - Both diffs share base blob 40e21a1, and the first hunk of each starts at b2's comment, so b1 has no hunk. b1 (:923-993) is still EXECUTED and CONSUMED with credits 0/10 on 2026-11-09.
   - 522 holds exactly the 521 §1 values: schema openalex-venue-year-pin-confirmation-v1; batch openalex-venue-year-2026-11-11-b2; pinned ["S4210231368"]; stage_r_report_sha256 b17cc6b1…94bf5; stage_f_plan_sha256 c4ccc603…0a50a; confirmed_by human.
   - 522 has no source_search_incomplete_acknowledged field, and none is needed: record 520 shows R1 and R2 complete, so source_search_complete is true.
   - 522 meets every field rule of the capture's `confirmed_plan` (capture_openalex_venue_year.py:1012-1016, SHORT_SOURCE_RE :136).
   - Why the order had to change: validate_manifest.py:4823/4848 passes the entry's pin state into `check_venue_year_order`, and :5114-5115 requires the order's `source_pin.state` to equal it. The capture's `check_batch_binding` (:941-943) requires the order's sha256 to equal the entry's pin.
   - The order change is exactly one line, order:81 `state: CONFIRMED`. The order still holds no pinned IDs or confirmation, and the validator requires neither there.
   - The CONFIRMED-copy test asserts the order differs from the ISSUED copy in only that line (test_openalex_venue_year_b2.py:274-276).
   - I cannot compute sha256 myself. The pins O', M' and 522 are corroborated in two ways: the validator's structural pass (check_api_file_ref verifies 522's sha256), and `test_the_tracked_confirmed_b2_is_the_reviewed_confirmation_change_reproduced`, which rebuilds the tracked order and manifest byte for byte and checks 522's sha256. Both passed in the owner's 1731-OK run.

2. The Stage F gate binds the confirmation, the report, the plan and the credits. I read `gate` (:950-992) and `confirmed_plan` (:995-1035).
   - Order of checks: ISSUED; Stage R refused once CONFIRMED (:968-969); no validator blocker for F; batch binding; policy pin; export pin; strata.
   - Then `confirmed_plan` checks:
     - The manifest state is CONFIRMED, and the recorded sha256 equals the sha256 of the bytes of the `--confirmation` file (:1005).
     - schema, batch_id and confirmed_by human, with the pinned IDs equal to the manifest's (:1012-1015).
     - `stage_r_report_sha256` equals the sha256 of the cached `stage-r/stage-r-report.json`, and `stopped_by` is null (:1017). This binds b17cc6b1… through 522.
     - The report names this batch, and the pinned IDs are a subset of the Stage R candidates.
     - The completeness acknowledgement, when a search was incomplete.
     - `credits_used_total` is an int.
     - The plan is re-derived from `counts_core` with the pinned IDs, and its canonical hash must equal `stage_f_plan_sha256` (:1029-1031). This binds c4ccc603….
     - Stage R credits + planned credits + 10 × 0 ≤ 112 (:1032-1034). `run_stage_f` repeats this using `credits_before` (:838).
   - I recomputed the plan by hand from record 520's S4210231368 counts: 30 strata, 67 list GETs, 67 credits (policy list = sample = 1, single = 0), and 5,382 records (3,882 in "all" strata + 5 × 300). The sample years are 2005, 2007, 2023, 2024 and 2025. The credit check is 22 + 67 + 0 = 89 ≤ 112. All equal 521 §1.

3. The retargeted tests keep their guarantees and weaken no check.
   - BD-1 (:406-422):
     - `authorities_of_others` on the re-derived DRAFT manifest still equals {b1's path, b1's sha256}.
     - The live manifest is asserted to equal exactly that set ∪ b2's own record.
     - The two builder refusal subtests and the own-record acceptance are unchanged.
     - The cause of the old failure is confirmed at build_openalex_venue_year_issuance.py:262: the builder skips only PROPOSED["batch_id"].
   - CLI (:472-490):
     - On the live tree, `main` reads its inputs (:360) before the outside-datasets check (:365). So after issuance the expected refusal is "an input cannot be read (FileNotFoundError)", and nothing is written.
     - The "outside datasets/" refusal is now shown on a temporary DRAFT root, with `builder.REPO_ROOT` patched. REPO_ROOT is used only at :359 and :365, so the patch fully redirects both the read and the containment check.
     - The template pins are still verified.
   - :140 removal:
     - The live test now refuses by state, with CONFIRMED refusing Stage R as consumed, and it no longer stats the ignored cache.
     - The no-premature-Stage-F guarantee stays on temporary roots in two tests. The ISSUED-copy test (:232-247) refuses Stage F for PIN_NOT_CONFIRMED and asserts no directory is created. The new CONFIRMED-copy test (:249-289) runs Stage F, which stops at the export, and asserts 0 transport calls and no directory.
   - The `confirmed_plan` refusals stay covered by unchanged batch-generic tests: test_openalex_venue_year.py:1584-1636.
   - The CONFIRMED state in openalex_venue_year_states.py (:379-468, :501-514, :604-617) is exact and reversible:
     - `_swap` requires exactly one occurrence of each side and round-trips both the order and the section.
     - The section pairs bind the order sha256 before and after the change.
     - `_b2_classify` then requires the reviewed ISSUED files byte for byte, plus 513's sha256 on disk.
     - The confirmation's sha256 is checked on disk.
     - A flow-style or otherwise different CONFIRMED form fails closed.
     - B2_RECORD["CONFIRMED"] = (ISSUED, NO_VALIDATOR_BLOCKER, NOT_EXECUTABLE, NO_VALIDATOR_BLOCKER, []) equals `compute_venue_year_readiness` (validate_manifest.py:6517-6523).
     - `b2_report_entry_line` gives the same output as before for DRAFT and ISSUED.
     - Five mutation cases plus a missing confirmation record are refused (:291-318).

4. manifest-schema.md (:556-566) no longer names a b2 id, date or current state, so 518 L1 is fixed. It is accurate apart from L1 and L2 below.

5. The Stage F limits equal 521 §2.
   - Order `authorized` (:61-75): list 90, single 10, records 9000, 4194304 B (4 MiB) per body, 58720256 B (56 MiB) cumulative, credits 112, stratum list d777ed72… (30 years).
   - Order `route.corpus` is core (:51), and `stages.stage_f` (:57) states per_page 100, sample=300 and seed 20261108.
   - The policy matches: selection per_stratum_cap 300, per_page 100, corpus core, seed 20261108; stage_f_credits 1/1/0; bounds identical.
   - The manifest bounds (:1030-1044) are identical.
   - Retention is "2026-11-26" in the order (:87) and the manifest (:1056).
   - The policy (1c010d5c…), capture, validator and transport are unchanged by this delta (record 524).

FINDINGS

L1. LOW (documentation precision). Owner: dataset-engineer.
- Where: /home/namkhanh/ScholarChain/datasets/schemas/manifest-schema.md:563-564 says "a reviewed change records the human's pin confirmation as `source_pin` CONFIRMED in the entry and in the order".
- What is wrong: the order records only `source_pin.state: CONFIRMED`. The pinned IDs and the confirmation path and sha256 are in the entry only (order:80-84 vs manifest:1045-1049).
- Failure input: a reader expects to find the confirmation reference in the order file.
- Impact: documentation only. It does not block Stage F.
- Suggested wording: "…as `source_pin` CONFIRMED (pinned IDs and the confirmation by path and sha256) in the entry, with the order's `source_pin.state` CONFIRMED too".

L2. LOW (pre-existing text, unchanged by this delta, but within check 4). Owner: dataset-engineer.
- Where: manifest-schema.md:595-596 says "`PIN_NOT_CONFIRMED` with `candidates`, or `CONFIRMED` with `pinned_source_ids` and the human's `confirmation`".
- What is wrong: the validator requires `candidates` in both states. Its key set at validate_manifest.py:4960 is {state, candidates} ∪ {pinned_source_ids, confirmation} when CONFIRMED.
- Failure input: an entry written from the schema text without `candidates` gets OPENALEX_VENUE_YEAR_BAD_SOURCE_PIN.
- Impact: documentation only. It does not block Stage F.

INFO (no change required for Stage F)
- I1. Manifest comment :1004, "The source-pin candidate is derived from local data only and needs Stage R confirmation", is now historical. It sits outside the reviewed pin pairs, so editing it would also need B2_PIN_SECTION_PAIRS updated.
- I2. The capture enforces neither the retention date nor that the `--confirmation` path equals the manifest-recorded path. The binding is by sha256 only, which is sufficient for integrity. The orchestrator's pre-run checks should pass 522 itself and run before 2026-11-26.
- I3. b2's Stage R credits (22 on 2026-11-11, accounted = header-stated) appear in tracked form only in record 520 and, through the report hash, in 522. The manifest records none of them. 513 (11) and api-capture.md:217-218 expect a tracked record of b2's credits, and manifest-schema.md:603-604 states that no completed-Stage-R form exists yet. The 521 §2 same-day accounting should cite 520 for UTC day 2026-11-11.
- I4. The new CONFIRMED-copy test reaches the export check, not `confirmed_plan`. That function's refusals are covered generically for b1 fixtures in the unchanged test_openalex_venue_year.py. No b2-specific `confirmed_plan` test exists. The owner's offline `gate(root, "F", b2, 522)` observation is the only b2 evidence.

ASSUMPTIONS:
- The sha256 values O' 89c29d24…, M' 8a04816d…, 522 3a708aa9…, states.py 4de42bde…, test_b2 0d72a7e6… and schema dbadc0e7…, plus the claim that undoing the change gives O 0036c648… and M d47f5049…, are the orchestrator's and owner's observations. I could not recompute them. They are corroborated by the tests and the validator structural pass reported in record 524.
- The b2 Stage R report's content is as summarized in record 520. I did not open it.
RISKS:
- Stage R execution pins changed (the order and openalex_venue_year_states.py). The Stage F pins must be re-established from record 524's hashes, not record 513's.
- Stage F is consumed on start. A PLAN_DRIFT, for example a stratum that crossed 300 since Stage R, would end the batch with no retry under 521 §2.
MANUAL ACTION REQUIRED:
- Orchestrator: before Stage F, under 521 §2:
  - re-establish the Stage F execution pins;
  - run the same-day credit check, citing record 520 for 2026-11-11 (I3);
  - confirm the run date is before 2026-11-26;
  - pass the exact 522 file as `--confirmation`.
- dataset-engineer (optional, non-blocking, in a later order): L1 and L2.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: the orchestrator's Stage F pre-run checks (pins, credits, tests), then Stage F exactly once under human order 521 §2.

Relevant paths:
/home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml
/home/namkhanh/ScholarChain/datasets/acquisition-orders/openalex-venue-year-2026-11-11.yaml
/home/namkhanh/ScholarChain/datasets/scripts/capture_openalex_venue_year.py
/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py
/home/namkhanh/ScholarChain/datasets/scripts/build_openalex_venue_year_issuance.py
/home/namkhanh/ScholarChain/datasets/sampling-policy/openalex-venue-year-v1.json
/home/namkhanh/ScholarChain/datasets/tests/test_openalex_venue_year_b2.py
/home/namkhanh/ScholarChain/datasets/tests/openalex_venue_year_states.py
/home/namkhanh/ScholarChain/datasets/schemas/manifest-schema.md
/home/namkhanh/ScholarChain/datasets/schemas/api-capture.md
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/522-b2-pin-confirmation.json
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/524-b2-pin-confirm.diff
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/524-dataset-b2-pin-confirm-report.md