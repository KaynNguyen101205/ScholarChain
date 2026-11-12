# Record 524: dataset-engineer 5A-DSE-B2-PIN — b2 source pin CONFIRMED; retired-state tests retargeted (human order 521 §1-§2): COMPLETE

Stored by the orchestrator. Order `523`. datasets/** only; no network.

**Orchestrator verification (observed):** confirmation record 522 3a708aa9… (orchestrator-written from the human's order; plan re-derived by the orchestrator first: c4ccc603…, 30 strata, 67 list GETs, 67 credits, 5,382 records, sample years 2005/2007/2023/2024/2025). Issued order O' 89c29d24… (one line: pin state CONFIRMED; undoing it gives exactly O 0036c648…); manifest M' 8a04816d…; LICENSES a70c82f9… unchanged; test_openalex_venue_year_b2 0d72a7e6…; openalex_venue_year_states 4de42bde…; manifest-schema.md dbadc0e7…. Validator: STRUCTURAL PASS, exit 3; b2 `NO_VALIDATOR_BLOCKER (0 blockers; batch_state=ISSUED; stage_r=NOT_EXECUTABLE; stage_f=NO_VALIDATOR_BLOCKER)`. b2 cache holds only `stage-r/`. Diff (order change reconstructed against O, plus the tracked-file diffs since P1 for the manifest, the two test files and manifest-schema.md) stored as `524-b2-pin-confirm.diff`. Owner: full `datasets/tests` 1731 OK, `inventory matches`.

**Note:** two of the Stage R execution pins (issued order, openalex_venue_year_states.py) changed; the Stage F pins are re-established from the current hashes in the pre-run record. Next: code-reviewer (order 525).

## Owner report (verbatim)

Order 523 is done. b2's source pin is now recorded as CONFIRMED in the manifest and in the issued order. The issued order file had to change too, so its pin O changed. The capture's Stage F `gate()` passes offline, and the full `datasets/tests` suite passes with "inventory matches".

The three retired-state tests are retargeted, and the stale manifest-schema.md text is fixed. To keep the suite green I also had to extend `datasets/tests/openalex_venue_year_states.py`. It was a Stage R execution pin under record 513 (1)(c), so the Stage F pins need re-establishing (see below).

STATUS: COMPLETE
OWNER: dataset-engineer
WORK ORDER: /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/523-dataset-b2-pin-confirm-order.txt (5A-DSE-B2-PIN), under human order record 521 §1-§2. I read 521, 522, 513, 516, 518 and 520. I did not edit 522.

FILES CREATED: none

FILES MODIFIED (sha256 after the change):
- /home/namkhanh/ScholarChain/datasets/acquisition-orders/openalex-venue-year-2026-11-11.yaml — new O' = 89c29d24aff08945cd294de40c22118f4cbf6aeb0ca85c40f09c710a040bfb78 (was O = 0036c648…).
  - **Why it changed:** the validator's `check_venue_year_order` requires the order's `source_pin.state` to equal the manifest entry's pin state. Without the change it reports OPENALEX_VENUE_YEAR_BINDING (structural FAIL). The capture's `check_batch_binding` also requires the order's sha256 to equal the manifest pin.
  - **What changed:** one line (order line 81), `  state: PIN_NOT_CONFIRMED` became `  state: CONFIRMED`. Nothing else in the order changed: no header text, no pinned IDs, no confirmation reference. The capture reads the pinned IDs and the confirmation from the manifest only.
- /home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml — new M' = 8a04816ddd9fe2d3d14e744cbb7752206adb86d57e986b3a33ca0a066b407656 (was M = d47f5049…). Only b2's section changed. Undoing the change exactly gives back d47f5049… and 0036c648… (checked). The three hunks:
  1. Comment line 1000: the stale "validator reports Stage R NO_VALIDATOR_BLOCKER … Stage F NOT_EXECUTABLE (PIN_NOT_CONFIRMED)" line is replaced by three lines. They say Stage R completed, the human confirmed in writing, recorded in source_pin and in the order, Stage R is consumed, the validator reports Stage R NOT_EXECUTABLE and Stage F NO_VALIDATOR_BLOCKER (not authorization), and Stage F still needs a separate human order.
  2. `order.sha256` is now 89c29d24….
  3. `source_pin` is now this block:
     ```
     source_pin:
       state: CONFIRMED
       candidates: [S4210231368]
       pinned_source_ids: [S4210231368]
       confirmation: {path: docs/agent-runs/phase-05/phase-5a/522-b2-pin-confirmation.json, sha256: 3a708aa98e7b05247df8184aea3aab9353a52714a17824c95506e303ec43c4d6}
     ```
  - batch_state stays ISSUED, and the note and every other field are unchanged. LICENSES.md is unchanged at a70c82f9….
- /home/namkhanh/ScholarChain/datasets/tests/test_openalex_venue_year_b2.py — e4d34b05… → 0d72a7e6bfe931ccf63be0b4025899a380da4069a0373c7b76a481e4d9a72768. The three retargets:
  1. `B2AuthorityTests.test_the_builder_refuses_to_fill_b2_with_another_batchs_authority`: the BD-1 set is now computed on the DRAFT manifest re-derived from whatever state is tracked, where it is b1's record only. The live manifest is asserted to equal that set plus b2's own record (513) once issued. The two refusal subtests are unchanged.
  2. `BuilderTests.test_cli_plan_usage_and_templates`: on the live tree, `--templates` is refused and nothing is written. The message is "outside datasets/" for DRAFT and "an input cannot be read (FileNotFoundError)" after issuance. The outside-datasets refusal and the template-pin checks now run on a temporary DRAFT root, with `builder.REPO_ROOT` patched.
  3. The old :140 assertion (b2 cache directory absent) is removed. The live test now refuses by state: DRAFT both stages, ISSUED Stage F, CONFIRMED Stage R as "consumed". It never reads or inspects the ignored cache. The no-premature-Stage-F guarantee stays on temporary roots: the existing ISSUED-copy test (Stage F refused for PIN_NOT_CONFIRMED, no directory created) and the new CONFIRMED-copy test.
  - The first test now also accepts CONFIRMED and pins the human's values (522 path, sha256, ["S4210231368"]). I added three tests:
    - The tracked CONFIRMED files are reproduced byte for byte: issuance filled with 513, orchestrator and 2026-11-26, then the pin change with 522. The 522 schema, batch_id, pinned IDs and confirmed_by are checked.
    - A CONFIRMED copy, for the proposed date and three later dates, validates with no issue. On it the capture refuses Stage R as consumed, and Stage F passes every validator, state and binding gate and stops at the stand-in export, with 0 transport calls and nothing written.
    - The classifier refuses five non-reviewed pin variants and a missing confirmation record.
- /home/namkhanh/ScholarChain/datasets/tests/openalex_venue_year_states.py — 709e0eb2… → 4de42bde13c65f8c5279d14b1a5e514ccdf8b9187df349f162d3886fbdff7ba8.
  - **Why it was needed:** `b2_classify` accepted only DRAFT or ISSUED, so every test that calls `b2_tracked()` failed on the CONFIRMED tree. That includes test_openalex_venue_year and test_crossref_cohort_validator.
  - **What I added:** a third state, CONFIRMED, defined by the reviewed pin-change pairs (B2_PIN_ORDER_PAIRS, B2_PIN_SECTION_PAIRS). It is classified by undoing that change exactly and requiring the reviewed ISSUED files underneath, plus the confirmation record's sha256 on disk. Also new: B2_RECORD["CONFIRMED"] = (ISSUED, NO_VALIDATOR_BLOCKER, stage_r NOT_EXECUTABLE, stage_f NO_VALIDATOR_BLOCKER, []), `b2_confirmed_files()`, and a stand-in confirmation path that does not exist and is served only by overlay(). `b2_report_entry_line` now derives from B2_RECORD; DRAFT and ISSUED output is unchanged.
- /home/namkhanh/ScholarChain/datasets/schemas/manifest-schema.md → dbadc0e73f4787bfc5e883531ba020230561a0d84ef4e4fba1703413732e9a68. This fixes record 518 L1 (old lines 556-561). The text no longer names a b2 id, date or current state. It says each entry's id and state live in the manifest and the validator report, gives b2's lifecycle rules (registered DRAFT, ids re-derived for the actual issuance date, its own authority, pin CONFIRMED in the entry and the order after a completed Stage R, which consumes Stage R while the batch stays ISSUED), and keeps b1's terminal EXECUTED/CONSUMED statement.

COMMANDS RUN (python always with -B; no network; no OpenAlex request; no Stage F; no finalizer; no sbt):
1. sha256 checks before the change: 522 = 3a708aa9… (matches the order); manifest d47f5049…, order 0036c648…, LICENSES a70c82f9…; capture 45574846…, validator 11d7a1a2…, policy 1c010d5c…, builder 6d1e1f7c… (all unchanged by me). Stage R report sha256 = b17cc6b1ea4d4650b5c05b216e2351bef6bd71eca380d6b85a1574f0b4f94bf5. From it I read only batch_id, stopped_by (null), source_search_complete (true), credits_used_total (22) and the candidate IDs (S4210231368, S4306418357, S4363608971, S7407106367).
2. Independent recomputation before applying, using the reviewed `stage_f_plan` and `canonical` with pinned ["S4210231368"]: plan sha256 c4ccc603fe37309e4fd9378a3509f632c4edf2880716805976d7d1ad0be0a50a; 30 strata; 67 list GETs; 67 planned credits; 5,382 expected records; sample years [2005, 2007, 2023, 2024, 2025].
3. `python3 -B datasets/scripts/validate_manifest.py` (output in /tmp/claude-1000/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/scratchpad/validator-523.out).
4. An offline, read-only `cap.gate()` call (`python3 -B -I`) with socket, create_connection and getaddrinfo replaced by a raising stub, and no transport built.
5. `python3 -B -m unittest test_openalex_venue_year_b2`, then `… test_openalex_venue_year test_crossref_cohort_validator test_cli_and_offline` (204 OK), then the full gate suite.
6. For information only, a read-only run of `python3 -B -m unittest discover -s tests/datasets` (test-engineer's territory; nothing edited there).
- Disclosure: an early full-suite baseline (started after the manifest edit, before the test edits) was stale. I killed it with `kill` before it reported, and its output is not used. No background command is left running.

VALIDATION RESULTS:
- **Validator:** STRUCTURAL VALIDITY PASS, EXIT CODE 3.
  - b1: `NOT_EXECUTABLE (2 blockers; batch_state=EXECUTED; stage_r=NOT_EXECUTABLE; stage_f=NOT_EXECUTABLE)`, CONSUMED.
  - b2: `openalex-venue-year-2026-11-11-b2: NO_VALIDATOR_BLOCKER (0 blockers; batch_state=ISSUED; stage_r=NOT_EXECUTABLE; stage_f=NO_VALIDATOR_BLOCKER)`. So b2 Stage F is executable as far as the validator is concerned. That is not authorization.
- **Capture `gate(root, "F", b2, 522)`:** PASS. It returned stage_r_credits 22 and a plan with 67 list GETs, 67 planned credits, 5,382 expected records, 30 strata, pinned ['S4210231368'], plan sha256 c4ccc603…. Credit check: 22 + 67 + 0 (10 single GETs × 0 credits) = 89 ≤ 112.
- **`gate(root, "R", b2)`:** refused, "Stage R is consumed: the manifest records the source pin as CONFIRMED on a completed Stage R report".
- **`gate(root, "F", b2, None)`:** refused, "Stage F needs --confirmation".
- The cache directory still holds only stage-r/.

TEST RESULTS:
- `python3 -B -m unittest discover -s datasets/tests`: `Ran 1731 tests in 823.413s`, `OK`, `inventory matches`. That is 1728 + 3 new tests, with the 2 retired failures and the :140 failure resolved.
- After the runs, no `__pycache__` or `.pyc` exists under datasets/ or tests/.
- `tests/datasets` (information only): `Ran 114 tests`, `FAILED (failures=34, skipped=6)`. All 34 failures are in test_network_inspection_probes, the record-330 static probes, which is the same profile as record 519. The 6 skips are as before.

DATASET SNAPSHOTS / CHECKSUMS:
- Batch openalex-venue-year-2026-11-11-b2: Stage R report b17cc6b1…; confirmation 522 3a708aa9…; Stage F plan c4ccc603….
- New execution pins: order O' 89c29d24…, manifest M' 8a04816d…, test_openalex_venue_year_b2.py 0d72a7e6…, openalex_venue_year_states.py 4de42bde…, manifest-schema.md dbadc0e7….
- Unchanged pins: LICENSES a70c82f9…, capture 45574846…, transport 3bb69d0b…, validator 11d7a1a2…, policy 1c010d5c…, finalizer 8041ff20…, builder 6d1e1f7c…, test_openalex_venue_year.py 232ac6b8…, api-capture.md ca3d3a8a….
- No display name or response text entered any tracked file. Only source IDs, hashes and counts did.

UNRESOLVED LICENSE QUESTIONS: The OpenAlex privacy policy (OA-D7) is still unread by Claude. b2 proceeds under record 513 (3), option (a). Retention runs until 2026-11-26.

ASSUMPTIONS:
- Updating the one stale b2 manifest comment line falls within "minimal". It would otherwise have contradicted the CONFIRMED state, which is the same kind of defect as L1.
- The order records only the pin state, not the IDs or the confirmation, because the validator and the capture require nothing more there.
- Extending openalex_venue_year_states.py is in scope, because the gate requires the full suite OK.

RISKS:
- The CONFIRMED manifest makes Stage R permanently refused in tracked state. That is intended.
- openalex_venue_year_states.py and the order were Stage R execution pins (record 513 (1)(c)). The Stage F execution pins must be re-established from the hashes above, not 513's.
- The validator does not check that pinned IDs are a subset of the candidates. The capture does, against the Stage R report.

MANUAL ACTION REQUIRED:
- Orchestrator: code-reviewer review of this delta (human order 521 §2), then the Stage F pins from the hashes above, the same-day credit check, and Stage F itself only under 521 §2.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none. No tool call was denied, and no background command is running.
NEXT GATE: code-reviewer review of the b2 source-pin and test delta, then the orchestrator's Stage F pre-run checks.