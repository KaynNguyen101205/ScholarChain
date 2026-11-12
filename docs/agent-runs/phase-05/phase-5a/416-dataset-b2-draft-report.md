# Record 416: dataset-engineer 5A-DSE-A2-B2P — b2 issuance package prepared as DRAFT (not issued, not executed): COMPLETE

Stored by the orchestrator. Order `411`. datasets/** only; no network, no OpenAlex request, no sbt, no b2 issuance or execution.

**Orchestrator verification (observed):** hashes match the owner's — new order `openalex-venue-year-2026-11-10.yaml` bbc5173d…, builder `build_openalex_venue_year_issuance.py` 6d1e1f7c…, test_openalex_venue_year_b2 e4d34b05…; manifest 3f4836ab… (was 59871602…), LICENSES.md c42da205…, README 27671c43…, api-capture 2aa4bb96…, manifest-schema d1146373…, openalex_venue_year_states 709e0eb2…, test_openalex_venue_year 232ac6b8…; unchanged capture 45574846…, validator 11d7a1a2…, b1 order 3ab7b949…, record 206 f9ce9903…, record 218 8e413473…, b1 cache 62f96710 / bff0f5c5 / 8007143d; only the b1 cache directory exists. Validator: STRUCTURAL VALIDITY PASS; b1 NOT_EXECUTABLE (EXECUTED, CONSUMED); b2 NOT_EXECUTABLE (4 blockers; DRAFT; NOT_ISSUED first); EXIT CODE 3. b2 module via discover: 18 tests OK. Manifest and LICENSES diffs (tracked files, cumulative since C3, including records 373/385 A2 changes) stored as `416-b2-draft-manifest.diff`, `416-b2-draft-licenses.diff`. Full datasets suite rerun by the orchestrator (`python3 -B -m unittest discover -s datasets/tests`, on the record 416 tree): `Ran 1725 tests in 961.603s`, `OK`, `inventory matches`, exit 0 (record 420 L5 first half closed; tests/datasets still not run — BC-R4-2).

**Notes (orchestrator):** the builder's `--fill` removes the superseded DRAFT order file when the actual issuance date differs from 2026-11-10 (owner risk) — to state in the issuance package. OA-D2/OA-D7 need b2's own rulings in b2's issuing record. tests/datasets (test-engineer) not run; may need retargeting for a real b2 entry, together with the BD-4/BD-1/D13 retarget already pending behind BC-R4-2. Next gate: code-reviewer order 417.

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: dataset-engineer
WORK ORDER: 5A-DSE-A2-B2P, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/411-dataset-b2-preparation-order.txt (human order 358 §B). Batch b2 is prepared as a DRAFT only. It is not issued and nothing was executed. I made no network request, did not run sbt, and wrote nothing outside datasets/**.

SUMMARY
- b2 is now registered as a DRAFT: a new order file and a new manifest entry right after b1's entry. On the tracked tree the validator reports structural PASS, exit 3, b1 still EXECUTED and CONSUMED, and b2 DRAFT NOT_EXECUTABLE with 4 blockers.
- I added a tracked package builder, datasets/scripts/build_openalex_venue_year_issuance.py. At issuance it moves b2's ids to the actual UTC date and fills in the human's values, so nothing is edited by hand. It checks every input against the reviewed DRAFT hashes first.
- Final full suite: `Ran 1725 tests in 667.649s`, `OK`, `inventory matches`, exit 0.

1. IDENTITY (D12 BD-3, D13)
Exact proposed values for 2026-11-10, observed from cap.batch_identity("2026-11-10", 2):
- order_id: openalex-venue-year-2026-11-10
- batch_id: openalex-venue-year-2026-11-10-b2
- order file: datasets/acquisition-orders/openalex-venue-year-2026-11-10.yaml
- cache directory: datasets/cache/openalex/openalex-venue-year-2026-11-10-b2/

Chosen form: a DRAFT for the proposed date that the builder re-derives for the actual date. I rejected the date-placeholder option because a placeholder date in the tracked DRAFT would fail the validator (order_id must be a real date and the order path is derived from it). That would contradict item 4.

How the re-derivation works:
- It replaces the proposed order-id string, which also prefixes the batch id, the order file name and the cache directory, with the actual one. That changes 3 places in the order and 5 in the manifest section.
- It refuses a date that is not a real calendar date or is earlier than 2026-11-10.
- It refuses if the proposed date appears anywhere other than inside the order id, or if the actual order id already appears in the text. This keeps the change exactly reversible.
- When the date differs, `--fill` writes the order at the new path and removes the superseded DRAFT order file. It checks first that the DRAFT file equals its reviewed hash.
- The tests reconstruct the DRAFT from an ISSUED tree by reversing the change, so they keep passing after issuance on any later date with no test edit. The 2026-11-10 identity is pinned as a test fixture value, so the rename will change hashes of tracked files. Proof copies should be built per date.

2. SCOPE, BOUNDS AND CREDITS
Scope is identical to b1's reviewed scope. Nothing in records 206 or 218 requires a change: b1's PROTOCOL_ERROR is a transport diagnosis question, already covered by the diagnostics work (records 225 and 293).
- The b2 entry equals b1's reviewed DRAFT entry in every field except id, order_id, order and cache_dir. The order body (comments dropped) equals b1's DRAFT body except the identity and one wording change in not_authorized: "another batch" instead of "a second batch". A test asserts both.
- Credit ceiling: at most 112 credits for the batch. Stage R plans 22 (10 + 10 + 1 + 1). The Stage F reserve is 90 (1 per list GET; single GETs cost 0). The worst case is 112 plus the excess of the one request that stops the batch.

BD-2 accounting (credits count against the UTC day each request was made):
- 2026-11-09: 10 credits header-stated (b1's R1 request) and 0 capture-accounted. These stay separate in b1's execution record and are never merged.
- 2026-11-10: no usage recorded.
- Same-day condition for b2 run on 2026-11-10 (or any day with no recorded usage): 112 + 0 = 112 ≤ 1,000.
- At run time the capture also enforces CREDIT_HEADROOM (stops when X-RateLimit-Remaining falls below what the stage still plans) and CREDIT_CAP (keeps the batch within 112).
- The same-day check uses the UTC day of execution, which may differ from the issuance day. The executor checks it from the tracked records before running; the capture does not check it.
- Limit: usage of the same allowance by anything else behind the same address is not in these records. The headroom stop is the only guard against it.

3. BD-1 (each batch cites its own authority)
- In the DRAFT, b2 has no issuance block and no resolution; items_state is OPEN; retention is NOT_SET_BY_HUMAN; the executor is the fixed not-chosen text. Record 206 does not appear in b2's files.
- Both are placeholders in the templates, filled with b2's own record.
- The existing tests (IssuanceAuthorityTests) cover only a synthetic 2099 b2, so I added tests on b2's real entry in test_openalex_venue_year_b2.py:B2AuthorityTests:
  - b2 filled with record 206 at the proposed date and at 2026-11-11 is refused with OPENALEX_VENUE_YEAR_AUTHORITY_REUSE at exactly api_capture_batches[5] and api_capture_batches[5].order. Every venue-year entry is then blocked as STRUCTURAL, and there is no BINDING issue.
  - b2 naming 206 only as its documentation ruling is refused.
  - A copy of 206 under another path is refused by its sha256.
  - The builder refuses to fill with another batch's record, both in the function and on the command line.
- Mutation check: with the validator's authority check disabled, 3 of the 4 tests fail. The fourth tests the builder's own check and fails when that check is emptied. With nothing disabled, all 4 pass.
- Observed validator output for b2 filled with 206: structural FAIL with 4 OPENALEX_VENUE_YEAR_AUTHORITY_REUSE issues (path and sha256, at the entry and at its .order).

4. VALIDATOR OUTPUT (tracked tree, final)
STRUCTURAL VALIDITY: PASS
  openalex-venue-year-2026-11-08-b1: NOT_EXECUTABLE (2 blockers; batch_state=EXECUTED; stage_r=NOT_EXECUTABLE; stage_f=NOT_EXECUTABLE)
  openalex-venue-year-2026-11-10-b2: NOT_EXECUTABLE (4 blockers; batch_state=DRAFT; stage_r=NOT_EXECUTABLE; stage_f=NOT_EXECUTABLE)
EXIT CODE: 3
The b2 blockers are NOT_ISSUED, RETENTION_NOT_SET, OPEN_DOCUMENTATION_ITEMS (OA-D2, OA-D7) and PIN_NOT_CONFIRMED.
The capture on the real tree refuses both stages for b2 with "batch_state is DRAFT", and no transport is built (test).
On in-memory ISSUED copies (proposed date and 2026-11-11, 2026-12-31, 2027-01-15):
- no validator issues;
- b2 is ISSUED with stage_r NO_VALIDATOR_BLOCKER and only PIN_NOT_CONFIRMED;
- b1 is unchanged;
- the capture refuses Stage F for PIN_NOT_CONFIRMED, and Stage R passes every validator gate and stops at the private-export check.

PLACEHOLDERS THE HUMAN'S ISSUANCE MUST FILL
Chosen by the human:
1. Issuance UTC date: the builder's `--issuance-date`. It must be a real date on or after 2026-11-10, and it sets the four identity values.
2. HUMAN_ISSUANCE_RECORD_PATH: b2's own issuing record, a canonical path under docs/agent-runs/ that is not record 206 and not a copy of it. It appears 2 times in the order and 2 times in the manifest.
3. HUMAN_EXECUTOR: human or orchestrator. It appears once, in the order.
4. HUMAN_RETENTION_UNTIL: a date in YYYY-MM-DD form, not before the issuance date. It appears once in the order and once in the manifest.
Derived, not chosen:
5. HUMAN_ISSUANCE_RECORD_SHA256: the record's sha256. It appears 2 times in the order and 2 times in the manifest.
6. ISSUED_ORDER_SHA256: the filled order's sha256. It appears once, in the manifest.
LICENSES.md has no placeholder.

What b2's issuing record must itself contain:
- its own OA-D2 and OA-D7 rulings (items_state HUMAN_RULING, resolution set to this record);
- a Stage-R-only scope (the templates say "ISSUED for Stage R only");
- the extension of SP-PERSONAL-DATA-POSITION for b2 only, with the retention date;
- the BD-2 same-day check.

PINS FOR THE ISSUANCE TEXT
DRAFT, checked before issuance:
- order bbc5173dffcece187f2580966530c499a5976eeca5ff239fcf8b8923bd8336de
- manifest 3f4836ab09b8910a8c38e971b07388a520aa1e18eddc3f30dffd038e6bf0cde1 (b2 section 8c257ab55d1ee23566389c9eb7119143c395cc97e9c0b8b1fe64154f511d9eb0)
- LICENSES.md c42da205130f89192b1022e3fee2c6cf6e7fd3174185d9ab7b7ae719033c0bc4 (b2 section f41c62f590a785184f0506052cb68e4a4490cce1d697e7d968d74d641ff4c00a)
ISSUED templates for 2026-11-10 (computed in memory; no ISSUED copy is written anywhere):
- order 9e681e9c943a234ec139cf6a1f578f3bd106a9d15ca1c61aef4f983c63eae760
- manifest 7b7c8e7b4f50d03804b433e36663e3017fdcf904f4fb72b79f386a7018891e7b (section 34f3d7da8cd99ce96e61a759ef14c7bf7013ad26b0e9bd5e8d117a59b77fb99e)
- LICENSES.md a70c82f969e4bb79f7a62e8fba6dc8c07a2ecca262f4d652ed87a300b5ad9413 (section 0b0453c88b8718c88ad26b066733b5aa6c1979e3c3d666c6f88da0e043b90e10)
For another date, rebuild with `--templates <dir outside datasets/> --issuance-date D`.
Current hashes for the execution-pin list (unchanged by this order unless noted):
- capture 4557484632036506a8e02801c14390a76c6cc270c863bb51eb66c00766fde228
- transport 3bb69d0bdf41012c21c543c4e94ac47890459beaa48e972c5d4a6281911fd873
- finalizer 8041ff2062e3de324bbe585cd4f643f272ff91006300e20f9cf74dce99f0c8ef
- validator 11d7a1a205316311652ca6592c64b73aa93b7ecd787ed98dfef38da78993a593
- policy 1c010d5caea3e2e41fbd445b051771981316bfdd46d136226c54139c9ead9ef8
- documentation-read record 6597432be5f83f6b73493f10f9619c5c56900f7a9ef1efcf120e1e601c242adc
- api-capture.md 2aa4bb96ec61bd9f6ae778bbf0d4f1fc0a85b1c1c766f586189336afbd04e1e0 (changed here)

FILES CREATED (sha256)
- /home/namkhanh/ScholarChain/datasets/acquisition-orders/openalex-venue-year-2026-11-10.yaml bbc5173dffcece187f2580966530c499a5976eeca5ff239fcf8b8923bd8336de
- /home/namkhanh/ScholarChain/datasets/scripts/build_openalex_venue_year_issuance.py 6d1e1f7c5cac732c31b578f247b23c8f99b9abf0f051bcdb2c18e311b273372b
- /home/namkhanh/ScholarChain/datasets/tests/test_openalex_venue_year_b2.py e4d34b0506963f61d672228e94a2ed62cb85181b5fa5e784090ce4ce7464804c (18 tests)

FILES MODIFIED (sha256; previous value in parentheses)
- datasets/dataset-manifest.yaml 3f4836ab09b8910a8c38e971b07388a520aa1e18eddc3f30dffd038e6bf0cde1 (59871602…): b2 entry inserted after b1's note; b1 section unchanged.
- datasets/LICENSES.md c42da205130f89192b1022e3fee2c6cf6e7fd3174185d9ab7b7ae719033c0bc4 (a4c9dbac…): new b2 DRAFT retention subsection.
- datasets/README.md 27671c43644719e7b8169c8843148db93dff09a935feb808f2b348e8aac93997 (e1fa5d6e…)
- datasets/schemas/api-capture.md 2aa4bb96ec61bd9f6ae778bbf0d4f1fc0a85b1c1c766f586189336afbd04e1e0 (1af83dd7…)
- datasets/schemas/manifest-schema.md d1146373e40cf316b8ee5aeaf7b041f5b17a28691cbaac78a7629c5a5df3f63b (16bea230…)
- datasets/tests/openalex_venue_year_states.py 709e0eb2d17af71725ca1a45414eaa5bc49e05a2a9594fe428fa8d89b36ca58f (13cb086d…): b2 state helpers added; b1's classify unchanged.
- datasets/tests/test_openalex_venue_year.py 232ac6b8e06f6f91bfa74104ee1fd14cce59fa90c0ce087c14f23830cd7b9202 (eed0348e…): 6 tests now expect b2's record beside b1's; the b1 assertions themselves are unchanged.
- datasets/tests/test_crossref_cohort_validator.py ee2f1aeca18628e3860172262c0731aff647323065170f7d3ad5ab17d4c8359c (1a05c430…): 4G baseline now also checks b2's report lines exactly.
- datasets/tests/test_orcid_anchor_validator.py 3f36369da1ec1e4e32c8dc1062c7b16213c23f67c8c5ca1d40428d1c7935a5ff (fde6156e…): batch-kind list.
- datasets/tests/test_orcid_works_pilot.py 753c4d8dba6d410a83a1cf9849a4239bed54167b5200f780653700e75aef3bcd (6df6723f…): batch-kind list.
- datasets/tests/test_cli_and_offline.py 6abcc9b44f1cbc7dad7463b96eb62e3e1f123234c564771c2a00aa45e871ebf3 (89e92303…): the builder is added to the offline script list.
Unchanged:
- b1 order 3ab7b94943622ca43968cbf1a2e1bd4de2b8ee5a3caca1eec4ea12743987143f
- record 206 f9ce99039144c536016d6ef878571bd82e50829f1739dd5f388e09e9ce409942
- record 218 8e413473bbfff63156470b4c5fe769d8c762ffa9d52ff100899b22d00dfd4b17
- b1 cache 62f96710… / bff0f5c5… / 8007143d…; only the b1 directory exists in the cache.
- capture, transport, finalizer, validator, policy, the TLS test and the guard (`datasets/tests/_egress_guard`, not touched).

COMMANDS RUN
- Validator: `python3 -I -B datasets/scripts/validate_manifest.py` (exit 3, as above).
- In-memory checks of batch_identity, the builder, b2_classify and validator copies; nothing written into the repository.
- Syntax checks with ast.parse on the 7 changed Python files. Builder plan mode: exit 0. A usage error: exit 2.
- Module runs: test_openalex_venue_year_b2 18 OK; the 5 affected modules 257 tests (one test bug fixed, then OK); test_orcid_works_pilot 122 OK.
- Mutation run for BD-1, as above.
- Full suite `python3 -B -m unittest discover -s datasets/tests`, three times, in the background, each run finished before this report:
  - Run 1: 1725 tests, FAILED (failures=1), "inventory matches".
  - Run 2: the same single failure, captured: test_orcid_works_pilot's batch-kind list. Fixed.
  - Run 3 (final): `Ran 1725 tests in 667.649s`, `OK`, `inventory matches`, exit 0.
- `git diff --stat -- datasets`: 54 files changed, 3318 insertions(+), 223 deletions(-). This total includes the earlier uncommitted A2 work from records 373 and 385. The three new files are untracked and not counted.

TEST RESULTS: full datasets suite 1725 OK with "inventory matches". The count rose from 1707 by the 18 new b2 tests.
VALIDATION RESULTS: manifest structural PASS; b2 DRAFT NOT_EXECUTABLE; b1 NOT_EXECUTABLE (EXECUTED, CONSUMED); every changed Python file parses; builder plan and usage behave as above.

DATASET SNAPSHOTS: no new data. b2 has no cache directory. b1's three cache files are unchanged at the hashes above.
UNRESOLVED LICENSE QUESTIONS:
- OA-D7: the OpenAlex privacy policy text is still unread by Claude. b1's ruling in 206 option (a) covered b1 only, so b2 needs its own ruling.
- OA-D2 (PARTIALLY_DOCUMENTED) needs b2's own ruling.
- The CC0 abstract-reconstruction question and OA-API-KEY-DECISION remain open.

ASSUMPTIONS
- "Same form as b1's preparation" includes a builder plus tests that keep passing across issuance. b1's builder was a scratch script; b2's is tracked because ISSUED copies may not be built in datasets/**.
- b2 is issued for Stage R only, like b1's reviewed scope; the templates say so.
- Records 94, 90 and 80 stay as the shared preparation authority (the validator requires them).
- The builder refuses issuance dates before 2026-11-10 and retention dates before the issuance date.

RISKS
- When the date differs, `--fill` removes the DRAFT order file at the proposed path. It is pinned and recoverable from Git; the human should know before issuing.
- b1's PROTOCOL_ERROR cause is still unknown. b2 could stop the same way, after about 10 billed credits.
- tests/datasets (test-engineer) was not run. Its synthetic b2 fixtures and its tracked-manifest assumptions may need retargeting now that a real b2 entry exists.
- The LICENSES template states that b2's issuing record extends SP-PERSONAL-DATA-POSITION, so the record must actually say so.
- The suite now takes about 11 to 14 minutes.

MANUAL ACTION REQUIRED
- The orchestrator: run `--templates` into docs/agent-runs, and a `--fill` into a proof copy, after review.
- The human: choose the issuance date, executor and retention date; write b2's own issuance record; choose whether to issue.
- The Stop hook reports a stale `.claude/.last-test-run` marker because of two files under `tests/contracts/**`. Those belong to test-engineer, and I did not change them. I did not run sbt, as the order directs.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer review of the b2 DRAFT, the builder and the tests, then manifest review; then the orchestrator's proof copies and the human's b2 issuance order.