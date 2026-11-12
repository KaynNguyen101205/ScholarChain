# Record 516: dataset-engineer 5A-DSE-B2-ISSUE — b2 issuance change applied (human order 502 §3; record 513): COMPLETE

Stored by the orchestrator. Order `514`. UTC date 2026-11-11. No network, no Stage R.

**Orchestrator verification (observed):** issued order `datasets/acquisition-orders/openalex-venue-year-2026-11-11.yaml` **O = 0036c648b943f044424b24529d4a067a7b5f0b0141172831b8de933df1fc4dff**; issued manifest **M = d47f5049a672742f4946668223d11d612f6519f3c83324b4c8ca0e7ddc4a927e**; LICENSES.md a70c82f9… (= template pin); record 513 0ff15e1d… unchanged. **Independent reproduction:** filling the orchestrator's stored 2026-11-11 templates (`a2-issuance-b2/templates-2026-11-11/`) with P = record 513's path, H = its sha256, executor orchestrator and retention 2026-11-26 gives byte-identical files (O equal True, M equal True). The 2026-11-10 DRAFT order file is gone (recoverable from a57de70e). Validator: STRUCTURAL VALIDITY PASS, exit 3; b1 NOT_EXECUTABLE (EXECUTED, CONSUMED); b2 `openalex-venue-year-2026-11-11-b2` NOT_EXECUTABLE (1 blocker; batch_state=ISSUED; stage_r=NO_VALIDATOR_BLOCKER; stage_f=NOT_EXECUTABLE). No b2 cache directory. Diff (manifest and LICENSES against the working tree before, plus DRAFT order → issued order) stored as `516-b2-issuance.diff`.

**Tests (owner):** test_openalex_venue_year 137 OK; test_cli_and_offline 39 OK; test_openalex_venue_year_b2 18 with 2 failures, both DRAFT-state assertions the issuance retires (BuilderTests `--templates` now refuses for a missing DRAFT input; B2AuthorityTests reads the live b2 entry as "other" after its id changed) — expected; retarget after Stage R by a separate order. Disclosed: validator output written to the session scratchpad.

## Owner report (verbatim)

I applied the b2 issuance fill exactly as written, on UTC date 2026-11-11. The validator gives the expected result. Two `test_openalex_venue_year_b2` tests now fail, and both are DRAFT-state tests that the issuance retires. Nothing else failed.

STATUS: COMPLETE
OWNER: dataset-engineer
WORK ORDER: /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/514-dataset-b2-issuance-order.txt (5A-DSE-B2-ISSUE). Issuing record: /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/513-human-order-u4-a2-exec-r-b2-issued.txt (not edited). Authorization: record 502 §3.

FILES CREATED:
- /home/namkhanh/ScholarChain/datasets/acquisition-orders/openalex-venue-year-2026-11-11.yaml (the issued order)

FILES MODIFIED:
- /home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml (b2 section only: id, order_id, batch_state ISSUED, order path and sha256, issuance.human_order, items_state HUMAN_RULING with resolution, retention until 2026-11-26, cache_dir, comment and note)
- /home/namkhanh/ScholarChain/datasets/LICENSES.md (b2 section only)
- DELETED: /home/namkhanh/ScholarChain/datasets/acquisition-orders/openalex-venue-year-2026-11-10.yaml (the superseded DRAFT, removed by the builder; it can be recovered from a57de70e)

ISSUED HASHES:
- O, the issued order at the 2026-11-11 path: 0036c648b943f044424b24529d4a067a7b5f0b0141172831b8de933df1fc4dff. The manifest's b2 `order.sha256` holds this value.
- M, the issued manifest: d47f5049a672742f4946668223d11d612f6519f3c83324b4c8ca0e7ddc4a927e
- LICENSES.md: a70c82f969e4bb79f7a62e8fba6dc8c07a2ecca262f4d652ed87a300b5ad9413, which equals the record 513 template pin.
- Record 513: 0ff15e1deb12d53d55929acc6925b60b8699d6955185319d86fb595ed057e242. It is cited as both issuance.human_order and open_documentation_items.resolution.
- The issued files contain no placeholder tokens; the count was 0 in all three.

COMMANDS RUN (all python with -B; no network; no sbt):
1. `date -u +%F` gave 2026-11-11 (03:48:23 UTC). I checked it again right before the fill (03:48:48 UTC at completion).
2. Pre-issuance sha256 checks. All matched record 513 (1)(a) and (1)(c):
   - DRAFT order: bbc5173d…, which also equals the a57de70e blob.
   - Manifest: 3f4836ab…
   - LICENSES: c42da205…
   - Builder: 6d1e1f7c…
   - Record 513: 0ff15e1d…
   - Every execution pin in item (c): transport 3bb69d0b…, capture 45574846…, sampling policy 1c010d5c…, finalizer 8041ff20…, validator 11d7a1a2…, test_openalex_venue_year 232ac6b8…, openalex_venue_year_states 709e0eb2…, test_openalex_venue_year_b2 e4d34b05…, api-capture.md ca3d3a8a…, documentation-read 6597432b….
3. An extra read-only check: I ran `build()` in memory with `python3 -I -B -c`, writing nothing.
   - The DRAFT check accepted the inputs.
   - The 2026-11-11 templates hashed to order 05e8585b…, manifest f5dbb9af…, LICENSES a70c82f9…. All three equal the record 513 template pins.
   - The identity matches item (1).
   - I did not write a `--templates` directory; that remains the orchestrator's job.
4. The fill, exactly as in the order: `python3 -I -B datasets/scripts/build_openalex_venue_year_issuance.py --fill --root /home/namkhanh/ScholarChain --issuance-date 2026-11-11 --record docs/agent-runs/phase-05/phase-5a/513-human-order-u4-a2-exec-r-b2-issued.txt --executor orchestrator --retention-until 2026-11-26`. It exited 0, reported record sha256 0ff15e1d…, printed the three hashes above, and printed "removed the superseded DRAFT order datasets/acquisition-orders/openalex-venue-year-2026-11-10.yaml".
5. `python3 -B datasets/scripts/validate_manifest.py`
6. `python3 -B -m unittest discover -s datasets/tests -p <module>.py -v`, once for each of the three modules.
7. `git status --short` and `git diff --stat -- datasets`

VALIDATION RESULTS (validator; full output in /tmp/claude-1000/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/scratchpad/validator.out):
- EXIT CODE: 3, and STRUCTURAL VALIDITY: PASS.
- openalex-venue-year-2026-11-08-b1: NOT_EXECUTABLE (batch_state=EXECUTED; CONSUMED, plus PIN_NOT_CONFIRMED; stage_r and stage_f both NOT_EXECUTABLE).
- openalex-venue-year-2026-11-11-b2: NOT_EXECUTABLE with 1 blocker (batch_state=ISSUED; stage_r=NO_VALIDATOR_BLOCKER; stage_f=NOT_EXECUTABLE). The one blocker is PIN_NOT_CONFIRMED, which applies to Stage F only.
- This matches record 513 (1)(b).
- The 2026-11-10 DRAFT order file is gone (`ls` reports "No such file or directory").

TEST RESULTS:
- test_openalex_venue_year: 137 tests, OK.
- test_cli_and_offline: 39 tests, OK.
- test_openalex_venue_year_b2: 18 tests, FAILED (failures=2). Both are DRAFT-state assertions the issuance retires:
  1. `B2AuthorityTests.test_the_builder_refuses_to_fill_b2_with_another_batchs_authority` (line 301). It reads the live manifest and expects `authorities_of_others` to return only b1's record. `authorities_of_others` leaves out only the entry whose id is the proposed `openalex-venue-year-2026-11-10-b2`. The live b2 entry is now `-2026-11-11-b2`, so b2's own record 513 path and sha256 are counted as "others" too.
  2. `BuilderTests.test_cli_plan_usage_and_templates` (line 360). `--templates` reads the DRAFT inputs from the repository root before its outside-datasets check. The DRAFT order no longer exists, so it refuses with "an input cannot be read (FileNotFoundError)" instead of "outside datasets/". The exit code is still 4. The test stopped at that assertion, so its later in-repo DRAFT template step did not run. Nothing was written: datasets/target/b2-templates-must-not-be-written-here does not exist.
- No other failures or errors. No `__pycache__` or `.pyc` appeared under datasets/, and the tests left the tree unchanged.

GIT STATUS / DIFF:
- The fill's own diff (`git diff --stat` on the three paths): LICENSES.md 12 +--; openalex-venue-year-2026-11-10.yaml 111 deleted; dataset-manifest.yaml 31 +++---; total 3 files, 23 insertions, 131 deletions. The 2026-11-11 order is untracked (??).
- `git diff --stat -- datasets` also lists four modifications that were already present when the session started, and I did not touch them: datasets/README.md, datasets/schemas/api-capture.md (its hash still equals the ca3d3a8a… pin), datasets/tests/_egress_guard/__init__.py, and datasets/tests/test_egress_guard.py. The full stat is 7 files, 260 insertions, 154 deletions.

DATASET SNAPSHOTS / CHECKSUMS: b2 batch openalex-venue-year-2026-11-11-b2. Cache dir datasets/cache/openalex/openalex-venue-year-2026-11-11-b2/ was not created, and no request was made. Hashes are as above.
UNRESOLVED LICENSE QUESTIONS: Claude still has not read the OpenAlex privacy policy. The validator reports LICENSE_QUESTION UNVERIFIED, and record 513 (3) rules OA-D7 option (a) for b2 only, on the stated basis. Retention for b2 is until 2026-11-26.

ASSUMPTIONS: Pure in-memory hashing of the 2026-11-11 templates, with no files written, falls within "confirm the builder's own DRAFT check accepts the inputs". I took the test runner from the `unittest discover` line in datasets/README.md.

RISKS:
- Retarget work is needed: the two b2 tests stay red until a separate order after Stage R retargets them, as the work order says.
- A side effect after issuance, not a defect in this change: `authorities_of_others` now treats b2's own entry as "other". The builder cannot run again in any case, because it needs the DRAFT order, which is gone.

MANUAL ACTION REQUIRED: The orchestrator rebuilds and archives the templates under docs/agent-runs/phase-05/phase-5a/a2-issuance-b2/ if still required, then reviews and commits this change. Stage R needs its own same-day credit check and execution pins: O = 0036c648…, M = d47f5049…, LICENSES = a70c82f9….
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none. No tool call was denied, and no background command is running.
NEXT GATE: record 515 (manifest review / code-reviewer of the issuance change)