# Record 518: code-reviewer 5A-CR-69 — b2 issuance delta (record 516): APPROVE

Stored by the orchestrator. Order `517`. Read-only.

**Verdict: APPROVE** — the change is exactly the reviewed issuance (identity 2026-11-11, ISSUED with record 513, executor orchestrator, retention 2026-11-26, order pin O, b1 byte-identical, Stage R limits equal record 513 item (4)); the two failing b2 tests are DRAFT-state assertions only and do not touch the Stage R path. L1 (LOW): manifest-schema.md:556-561 still names the 2026-11-10 DRAFT (post-Stage-R doc order). L2 (LOW): run the full datasets suite and tests/datasets on the issued tree before Stage R — done by the orchestrator (appended below).

## Reviewer report (verbatim)

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 5A-CR-69, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/517-code-reviewer-b2-issuance-delta-order.txt. This reviews the b2 issuance delta (record 516) against record 513, human order 502 §2-§3, and records 420 and 515.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used only Read, Grep and Glob, inside datasets/ (cache excluded) and the phase-5a record directory. I also read the owner's supplied validator output at /tmp/claude-1000/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/scratchpad/validator.out. I did not open datasets/cache, the TestPki files, or anything gold, packet or label.
TEST RESULTS: I ran no tests. I cannot compute sha256 values, so I take O, M, the LICENSES hash and record 513's hash from the orchestrator's observation in record 516. The 16 b2 tests that pass corroborate them, as explained below.

VERDICT: APPROVE

The change is the reviewed issuance and nothing else. No finding blocks it, and nothing found affects Stage R. Two LOW items and some INFO notes are listed below.

CHECKS (each verified against the files)

1. Identity is 2026-11-11 everywhere.
   - The issued order /home/namkhanh/ScholarChain/datasets/acquisition-orders/openalex-venue-year-2026-11-11.yaml has order_id `openalex-venue-year-2026-11-11` (:30), batch_id `-2026-11-11-b2` (:31) and destination `datasets/cache/openalex/openalex-venue-year-2026-11-11-b2/` (:42).
   - The manifest has id (:1004), order_id (:1006), order path (:1010) and cache_dir (:1051), all for 2026-11-11.
   - These equal record 513 item (1) and `batch_identity("2026-11-11", 2)`.
   - Within datasets/, the date 2026-11-10 now appears only in the builder's PROPOSED constant, the test pins, two unrelated test fixtures, and manifest-schema.md:559 (see L1).

2. ISSUED state and authority.
   - The order has order_status ISSUED (:38) and an issuance.human_order of record 513's path with sha256 0ff15e1d…e242 (:40).
   - The manifest has batch_state ISSUED (:1009) and the same issuance block (:1011-1012).
   - The executor is orchestrator (:41).
   - Retention is "2026-11-26" in the order (:87) and in the manifest (:1050).
   - open_documentation_items is HUMAN_RULING, with resolution set to record 513, in the order (:92-93) and the manifest (:1048-1049).
   - item_states are unchanged, in b1's form.
   - The manifest order pin is 0036c648… (:1010).

3. Equal to the reviewed templates.
   - The issued order equals /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/a2-issuance-b2/templates-2026-11-11/openalex-venue-year-2026-11-11.ISSUED.yaml line by line. Only the placeholders differ: HUMAN_ISSUANCE_RECORD_PATH/SHA256 ×2, HUMAN_EXECUTOR and HUMAN_RETENTION_UNTIL.
   - The manifest b2 section (:994-1063) equals template :994-1063, with the placeholders and ISSUED_ORDER_SHA256 filled.
   - The LICENSES b2 section (:79-87) is textually equal to the template.
   - The header, comment, note and LICENSES texts in the diff are exactly the builder's template texts.
   - Independent corroboration: `openalex_venue_year_states.b2_classify` (:407-462) un-derives the live files to the DRAFT pins (bbc5173d…, section 8c257ab5…). It then rebuilds and fills them, requires byte equality of order, manifest and LICENSES, and checks record 513's sha256 on disk.
   - Every b2 test that calls `b2_tracked()` passed in the owner run (16 of 18 passed). That means the whole live manifest, b1 included, the order pin O, and record 513's hash are what the fill produces.

4. b1 is byte-identical.
   - The diff has no hunk above manifest line 993. The first hunk starts at b2's comment.
   - b2_classify's whole-manifest equality covers b1 as well.
   - test_openalex_venue_year (137 tests, OK) pins b1 through states.classify.
   - The b1 entry (:923-993) is unchanged: EXECUTED, CONSUMED, record 206, PROTOCOL_ERROR, credits 0 accounted and 10 header-stated on 2026-11-09.

5. The validator state is the intended one. validator.out lines 92-99 show:
   - `openalex-venue-year-2026-11-08-b1: NOT_EXECUTABLE (2 blockers; batch_state=EXECUTED; …)` with CONSUMED.
   - `openalex-venue-year-2026-11-11-b2: NOT_EXECUTABLE (1 blockers; batch_state=ISSUED; stage_r=NO_VALIDATOR_BLOCKER; stage_f=NOT_EXECUTABLE)`, where the one blocker is PIN_NOT_CONFIRMED (Stage F only).
   - STRUCTURAL VALIDITY: PASS, and EXIT CODE: 3.
   - This equals record 513 (1)(b) and `states.B2_RECORD["ISSUED"]`.
   - The validator's BD-1 check (validate_manifest.py:4851-4876) keys on entry position, not id, so b2 citing 513 twice is accepted, and b1's 206 is not reused.

6. Stage R limits equal record 513 item (4).
   - Order `authorized` block: stage_r_max_get_attempts 6, max_body_bytes_per_request 4194304 (4 MiB), stage_r_max_cumulative_body_bytes 8388608 (8 MiB), retries 0, max_credits_total 112.
   - stages.credits: "Stage R plans 22 (search 10 + 10, group_by 1 + 1)".
   - stages.stage_r: per_page 50, the prior candidate merged before the more-than-20 stop, INVALID_ENVELOPE at about 21 or 22 credits, and refusal once the directory is non-empty or the pin is CONFIRMED.
   - The manifest bounds (:1029-1042) are identical.
   - The stops list matches item (6). These bodies are the unchanged reviewed text (no diff hunk).

7. The two failing tests are exactly DRAFT-state assertions and hide no Stage R defect.
   - `B2AuthorityTests.test_the_builder_refuses_to_fill_b2_with_another_batchs_authority` (test_openalex_venue_year_b2.py:300-301). `authorities_of_others` (build_openalex_venue_year_issuance.py:257-267) skips only the entry whose id is `PROPOSED["batch_id"]` (2026-11-10). The live b2 id is now 2026-11-11, so b2's own 513 path and sha are counted as well, and the equality with the b1-only set fails.
     - This function is used only by the builder's `--fill` (:377-378). Neither the capture nor the validator uses it.
     - The builder's BD-1 refusal is still covered on a temporary DRAFT root by `test_cli_fill_refuses_b1s_record_and_a_missing_record_and_writes_nothing` (:404-417).
   - `BuilderTests.test_cli_plan_usage_and_templates` (:359-360). `main` calls `read_inputs(REPO_ROOT)` (:360) before the outside-datasets check (:365). The DRAFT order is gone, so it refuses with "an input cannot be read (FileNotFoundError)". The exit code is still EXIT_REFUSED, but the "outside datasets/" substring fails.
     - Nothing is written, because the refusal comes before `mkdir` (:367).
     - The unrun remainder (templates at the proposed date) also needs the DRAFT, so it is a DRAFT-state assertion too.
   - Within datasets/scripts, only the validator and the builder mention PROPOSED. The validator hits are unrelated route statuses. The capture does not import the builder, so neither failure touches the Stage R path.
   - `test_the_capture_on_the_issued_copy_refuses_stage_f_and_passes_every_stage_r_validator_gate` (:194-209) exercises the 2026-11-11 identity through every Stage R gate before the export check, and it passed.

FINDINGS

L1. LOW (stale documentation, already disclosed as record 512 I2). Owner: dataset-engineer, in the follow-up order after Stage R.
- Where: /home/namkhanh/ScholarChain/datasets/schemas/manifest-schema.md:556-561 still says "The tracked manifest holds two entries: … `openalex-venue-year-2026-11-10-b2`, DRAFT …".
- Failure input: the present issued tree. The text now names a batch id and state that no longer exist.
- Impact: documentation only. It is not an execution pin under record 513 (1)(c), and neither the validator nor the capture reads it.
- Leaving it was correct, because record 513 (1)(b) says "nothing else". Fix it in the post-Stage-R doc and test retarget order.

L2. LOW (evidence before Stage R). Owner: orchestrator. test-engineer owns any tests/datasets fix that turns out to be needed.
- What is missing: record 513 (1)(b) says "the datasets tests pass apart from the DRAFT-state tests the issuance retires". Order 514 ran only three modules, and no full `datasets/tests` run on the issued tree is recorded. Record 515's 1728-OK run was before issuance.
- Why it matters: other modules read the live b2 state. For example, test_crossref_cohort_validator.py:179-185 calls `b2_tracked()` and checks the b2 report line.
- tests/datasets ran "against the actual b2 package" before issuance (record 506). Whether it hard-codes the proposed id is unverified by me, because those paths are outside my allowed search scope.
- Failure input: any other test asserting DRAFT-state facts on the live tree would currently go unreported.
- Impact: it does not change the Stage R code path, but it is an unobserved condition of record 513 (1)(b).
- Remedy: before Stage R, run the full `python3 -B -m unittest discover -s datasets/tests` and the tests/datasets suite on the issued tree. Expect exactly the two named b2 failures, plus the 34 known record-330 static probes in tests/datasets, and record the result.

INFO (no change required)
- The manifest note (:1063) does not itself say that Stage F needs a separate human order. The comment at :1000-1001, the order header (:3) and record 513 (8) do say it. This is the reviewed template text.
- With the DRAFT removed, the builder can no longer run in either mode, which the owner disclosed. The DRAFT is recoverable from a57de70e, so record 420 L1 is satisfied.
- The order's `not_authorized` entry "any request before the human issues this order" is the unchanged reviewed text and stays true.

VALIDATION RESULTS: see CHECKS 1-7. The b2 Stage R state is NO_VALIDATOR_BLOCKER and b1 is CONSUMED, as intended.
ASSUMPTIONS:
- The hashes O = 0036c648…, M = d47f5049…, LICENSES a70c82f9… and record 513 0ff15e1d… come from the orchestrator's observation in record 516. Their consistency is corroborated by b2_classify passing as reported by the owner.
- The diff baseline (manifest 3f4836ab…, LICENSES c42da205…) is as the owner observed.
RISKS:
- Stage R is consumed after one run, and b1's PROTOCOL_ERROR cause is still unknown, so b2 could stop early after about 10 billed credits.
- The same-day credit check in record 513 (5) for 2026-11-11 is an executor step that is not yet observed.
MANUAL ACTION REQUIRED:
- Orchestrator: L2, the full datasets suite and the tests/datasets run on the issued tree. Then the same-day credit check and the execution pins under record 513 (1)(c), (5), before Stage R.
- dataset-engineer, later order: L1, plus the retarget of the two DRAFT-state b2 tests after Stage R.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: the orchestrator verifies the L2 suites, the execution pins and the same-day credits, then runs Stage R once under record 513 item (4).

Relevant paths:
/home/namkhanh/ScholarChain/datasets/acquisition-orders/openalex-venue-year-2026-11-11.yaml
/home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml
/home/namkhanh/ScholarChain/datasets/LICENSES.md
/home/namkhanh/ScholarChain/datasets/scripts/build_openalex_venue_year_issuance.py
/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py
/home/namkhanh/ScholarChain/datasets/tests/test_openalex_venue_year_b2.py
/home/namkhanh/ScholarChain/datasets/tests/openalex_venue_year_states.py
/home/namkhanh/ScholarChain/datasets/tests/test_crossref_cohort_validator.py
/home/namkhanh/ScholarChain/datasets/schemas/manifest-schema.md
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/a2-issuance-b2/templates-2026-11-11/
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/513-human-order-u4-a2-exec-r-b2-issued.txt
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/516-b2-issuance.diff
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/516-dataset-b2-issuance-report.md