# Record 420: code-reviewer 5A-CR-60 — b2 DRAFT issuance package (record 416): APPROVE

Stored by the orchestrator. Order `417`. Read-only (Read, Grep, Glob inside datasets/ and the record directory; cache only listed); no command; no gold, packet, label or return file read.

**Orchestrator verification (observed, after the review):** order bbc5173d…, builder 6d1e1f7c…, manifest 3f4836ab… unchanged.

**Verdict: APPROVE** — 0 blocking; L1 (`--fill` deletes the untracked DRAFT order when the date differs: the package must require the DRAFT committed or a pinned copy first — orchestrator package text), L2 (non-atomic `--fill`, optional, dataset-engineer), L3 (b2's structured preparation-authority fields name records 94/90; b2's issuing record should cite 358 §B and state it supersedes record 90's second-batch exclusion for b2 — human), L4 (README/api-capture/manifest-schema name the proposed id; stale after a later-date issuance — disclose or plan a post-issuance doc change), L5 (orchestrator full-suite rerun pending; tests/datasets not run against a manifest with a real b2 entry). Next: manifest review is this APPROVE plus the orchestrator's proof copies; then the human's separate issuance order.

## Reviewer report (verbatim)

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 5A-CR-60, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/417-code-reviewer-b2-draft-order.txt (review of record 416, the b2 DRAFT issuance package; human order 358 §B)
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used only Read, Grep and Glob, inside datasets/ and the phase-5a record directory. I only listed datasets/cache/openalex. I read nothing under scholarchain-er-gold and no gold, packet, label or return file.
TEST RESULTS: none run by me. I could not compute sha256 values. Hash equality and suite results come from record 416 (owner, plus the orchestrator's hash check).
VALIDATION RESULTS: see the checks and findings below.

VERDICT: APPROVE

No blocking defect. The package meets 358 §B: it is prepared and pinned, and it is not issued or executed. The five LOW findings below should go into the issuance package text or a follow-up. None of them blocks it.

CHECKS (verified against the files)
1. b2 is DRAFT and cannot run.
   - Manifest entry (dataset-manifest.yaml:1004-1060): batch_state DRAFT, no issuance block, items_state OPEN, retention NOT_SET_BY_HUMAN.
   - Order: order_status DRAFT, executor is the not-chosen text.
   - The capture needs --batch-id and refuses DRAFT ("batch_state is DRAFT"), shown by test_openalex_venue_year_b2.py:127-140.
   - The builder writes only when someone runs --fill. Nothing in the tree runs it.
2. Scope is the same as b1's. The test at test_openalex_venue_year_b2.py:109-125 is real:
   - It compares b2's DRAFT entry with b1's DRAFT entry, rebuilt through the reviewed reverse change (states.classify), across every key except id, order_id, order and cache_dir.
   - It compares the non-comment order body after replacing the identity, plus the one not_authorized wording change.
   - Same seed and bounds, credit cap 112.
3. BD-1 (each batch cites its own authority):
   - The validator check is at validate_manifest.py:4851-4876, covering entry and .order, path and sha256.
   - Tests on b2's real entry: :265-275 (206 at the proposed date and at 2026-11-11, at both locations), :277-287 (ruling only), :289-295 (a copy of 206 caught by sha256).
   - The builder's own check: authorities_of_others (build_openalex_venue_year_issuance.py:257-267) and fill at :278. Tested at the function level (:297-306) and on the command line (:404-417).
4. BD-2 accounting:
   - b1 keeps accounted 0 and header_stated 10 apart, per UTC date (manifest execution block; api-capture.md:117-129).
   - The same-day condition is a pre-execution check by the executor, using header-stated usage. It is in the order header (:15-17) and api-capture.md:130-138, and its limits are stated.
   - 112 + 0 ≤ 1,000 holds for 2026-11-10.
5. BD-3 and D13 identity:
   - identity() refuses dates that are not real and dates before 2026-11-10 (:170-180).
   - rederive (:183-192) only changes the date when every occurrence of the proposed date sits inside the proposed order id and the actual id is absent, so the change is exactly reversible.
   - b2_classify reverses it and checks the result against the DRAFT pins (openalex_venue_year_states.py:393-462).
   - Removing the superseded DRAFT with --fill is acceptable, because the DRAFT can be rebuilt exactly by the reviewed reverse. It is disclosed in the builder docstring (:28-32) and in the record 416 risks, but see L1.
6. Placeholders:
   - Five tokens, with counts pinned by a test (:152-154).
   - fill refuses any placeholder left over, a record path that is not canonical or under docs/agent-runs, a bad sha, a bad executor, and bad or early retention dates.
   - Every write goes to fixed relative paths under --root, or to a --templates directory outside datasets/. See L2 and INFO.
7. b1 is unchanged:
   - Its section is pinned through states.classify and EXECUTED_SECTION_PAIRS, and the b2 section starts right after b1's note line.
   - The cache holds only the three b1 files.
   - The hashes for the b1 order, record 206 and record 218 match the orchestrator's observation in record 416.
8. The tests can fail. The BD-1 mutation claim is believable from the assertions (refused() requires AUTHORITY_REUSE, and the builder test requires the "D12 BD-1" message). Refusal tests also cover dates, record paths, executor, retention, changed DRAFT inputs, the CLI usage errors and a second --fill run.
9. The builder is offline:
   - It imports capture (only batch_identity and Refusal; capture loads the transport lazily, build_real_transport at :1038) and the validator.
   - It is in VENUE_YEAR_OFFLINE (test_cli_and_offline.py:755). No new network path.

FINDINGS
L1. LOW. The DRAFT deletion is only partly disclosed. Owner: orchestrator (package text); dataset-engineer optionally (README).
   - File: build_openalex_venue_year_issuance.py:386-388; README.md:40; order header.
   - Failure input: `--fill --root <repo> --issuance-date 2026-11-11 ...` run before the DRAFT is committed. The three new files are untracked (record 416, COMMANDS RUN).
   - Impact: os.remove deletes the only on-disk copy of the bbc5173d DRAFT. The record 416 claim "recoverable from Git" is false until the DRAFT is committed. Recovery is still possible through the reviewed reverse (b2_classify) or a proof copy.
   - Neither the README row nor the order header mentions the deletion.
   - Remedy: the issuance package should state the deletion and require the DRAFT commit, or a pinned copy, before --fill.

L2. LOW. --fill writes are not atomic. Owner: dataset-engineer (optional).
   - File: build_openalex_venue_year_issuance.py:382-388 and the docstring at :33 ("4 refused (nothing written)").
   - Failure input: an OSError on the manifest write after the order has been written.
   - Impact: a traceback and exit 1 (neither documented exit code), and a half-issued tree. At the proposed date the DRAFT order is already overwritten, so a rerun refuses ("order is not the reviewed b2 DRAFT").
   - Also, when the date differs, the target order path is overwritten without checking whether it already exists.
   - It is run by a human and can be recovered, so the impact is low.

L3. LOW (provenance). Owner: dataset-engineer; human ruling.
   - Files: dataset-manifest.yaml:1012-1013; the order at :42-44.
   - b2's structured work_order and authorization_evidence fields name records 94 and 90, because the validator fixes those values (validate_manifest.py:929-936).
   - Record 90 at line 52 says "This does not authorize ... a second batch". b2's actual preparation authority (358 §B and order 411) appears only in comments: manifest :994-1003 and order :3-9.
   - This is not a BD-1 issuance-authority defect, and the order header (:8-9) says those records "issue nothing".
   - Recommendation: b2's issuing record should cite 358 §B as preparation authority and state that it supersedes record 90's second-batch exclusion for b2. The human can decide later whether the validator needs a per-batch preparation-authority field.

L4. LOW (docs after issuance). Owner: dataset-engineer.
   - Files: README.md:37; api-capture.md:109-115; manifest-schema.md:556-561.
   - These say b2 is DRAFT and not issued, and they name the proposed id and order path. The builder rewrites only the order, the manifest and LICENSES.md.
   - Failure input: issuance on 2026-11-11.
   - Impact: these docs would name a missing order file and the wrong batch id. api-capture.md is on the execution-pin list, so fixing it changes that pin.
   - Remedy: disclose this in the package or plan a doc change after issuance.
   - Related wording issue (INFO): api-capture.md:114-115 says "No other batch is registered, and none is issued", which reads as contradicting b1's issued state.

L5. LOW (evidence). Owner: orchestrator.
   - Record 416 line 5 says the orchestrator's full datasets suite rerun is "appended below when observed". It has not been appended, so the 1725 OK result is still the owner's report only.
   - tests/datasets (test-engineer) has not run against a manifest that now holds a real b2 entry.
   - Both should be observed before the issuance package is treated as gated.

INFO (no change required)
- --templates accepts any directory outside datasets/ (:365) and overwrites files with the same names. That is acceptable for orchestrator proof copies under docs/agent-runs.
- The builder accepts any docs/agent-runs record that no other batch cites, including record 358 itself, which forbids issuance. It also accepts dates in the future. Picking the right record and the actual date is the human's job.
- The docstring at :32 says "Only the human's issuance runs it", but record 416 plans an orchestrator --fill into a proof copy. This is a wording mismatch only.
- The ISSUED LICENSES template states that b2's issuing record extends SP-PERSONAL-DATA-POSITION. That record must actually say so, which record 416 already lists as required content.

ASSUMPTIONS: hashes, validator output and suite results are as recorded in 416. The cumulative manifest diff before the b2 hunk is the A2 work from records 373 and 385, already reviewed in record 387.
RISKS: b1's PROTOCOL_ERROR cause is still unknown, so b2 could stop after about 10 billed credits. OA-D2 and OA-D7 need b2's own rulings.
MANUAL ACTION REQUIRED:
- Human: the issuance date, executor, retention date, and b2's own issuing record (OA-D2 and OA-D7 rulings, the SP-PERSONAL-DATA-POSITION extension, the BD-2 same-day check, preparation authority per L3).
- Orchestrator: L1 package text, L5 evidence.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: manifest review, then the orchestrator's proof copies (--templates and a --fill into a proof root under docs/agent-runs), then the human's separate b2 issuance order.

Relevant paths:
/home/namkhanh/ScholarChain/datasets/scripts/build_openalex_venue_year_issuance.py
/home/namkhanh/ScholarChain/datasets/acquisition-orders/openalex-venue-year-2026-11-10.yaml
/home/namkhanh/ScholarChain/datasets/tests/test_openalex_venue_year_b2.py
/home/namkhanh/ScholarChain/datasets/tests/openalex_venue_year_states.py
/home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml
/home/namkhanh/ScholarChain/datasets/schemas/api-capture.md
/home/namkhanh/ScholarChain/datasets/README.md
/home/namkhanh/ScholarChain/datasets/schemas/manifest-schema.md
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/90-human-order-commit-obligation4-u4.txt
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/416-dataset-b2-draft-report.md