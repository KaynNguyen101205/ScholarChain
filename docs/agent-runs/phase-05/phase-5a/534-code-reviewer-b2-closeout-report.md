# Record 534: code-reviewer 5A-CR-71 — b2 close-out and output registration (record 530): APPROVE

Stored by the orchestrator. Order `531`. Read-only.

**Verdict: APPROVE** — the close-out records exactly records 520/528; the completed form is exact and fail-closed with b1's stopped form unchanged; tests discriminate; REAL_API_SAMPLE is the correct J02 evidence class. L1 (LOW, dataset-engineer): the validator binding does not check the confirmation's `schema` and `confirmed_by: human`. L2 (LOW, human decision): api-capture.md states a retention rule for derived J02+ outputs that the human has not decided — the retention/deletion scope of derived run outputs is a human item. INFO I1: the completed form does not bind the Stage F authority (record 521) by path and sha256.

## Reviewer report (verbatim)

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 5A-CR-71, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/531-code-reviewer-b2-closeout-order.txt. I reviewed 530-b2-register.diff and record 530 against human orders 502 §2 and 521 §3, records 520, 524, 526 and 528, and confirmation 522. I checked the diff against the files on disk.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used only Read, Grep and Glob. I did not open datasets/cache, the TestPki files, or anything gold.
TEST RESULTS: I ran no tests. The datasets suite result (1735 OK, "inventory matches") comes from the owner's report. Record 530 shows the orchestrator observed only the validator output and the file hashes, not the suite run itself.
VALIDATION RESULTS: see checks 1 to 4.

VERDICT: APPROVE

The close-out records exactly what records 520 and 528 observed. The new completed form is exact and fails closed, and b1's stopped form keeps its rules. The tests discriminate. The docs are accurate except for two low findings. REAL_API_SAMPLE is the correct evidence class for these records. Nothing blocks the work.

CHECKS (each checked against the files)

1. Validator completed form (/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py:1007-1048, 4863-4865, 4922-5126)
- How the form is chosen: `execution.stage_f` being a mapping selects the completed form (:4939, :4950). The value NOT_RUN keeps the stopped path at :4953-4997, whose rules are unchanged. Any other value is OPENALEX_VENUE_YEAR_BAD_EXECUTION. The note must be the note of its form (:4863).
- Exactness: key sets are exact for each stage, for `publication` and for each published file (`set(map(str, …)) == keys`). Integer checks use `type(x) is int`, so booleans are refused.
- Bounds: Stage R GETs 1-6, list GETs 1-90, single GETs 0-10, distinct_records 1-9000.
- Lines and records: the minimized line count, the provenance line count and distinct_records must agree (:5090).
- Cache paths must be the batch's own `<cache_dir><name>` (:5111-5126). The cache itself is never read.
- Credits: `ovy_credit_list_ok` (:1027-1039) applies the stopped form's per-day rule. Accounted and header-stated stay separate fields. Only accounted is capped: both stages together at most 112 (:432-434 in the diff). b1's record and its CONSUMED reason are unchanged. Only one message changed: the non-NOT_RUN stage_f message gained a parenthetical.
- Fail-closed: a stopped-form stage_r under a stage_f mapping is refused (bad run_state, unknown `ended_by`, missing `run_report`). A completed form without a CONFIRMED pin is refused (:5097). If the confirmation does not parse, `_mapping(None)` makes all four fields mismatch.
- Binding to 522: the four fields at :5105-5109 match 522 exactly: batch_id openalex-venue-year-2026-11-11-b2, pinned ["S4210231368"], stage_r_report_sha256 b17cc6b1…94bf5, stage_f_plan_sha256 c4ccc603…0a50a. See L1 for two fields it does not check.

2. Manifest close-out (/home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml:1000-1099)
- On-disk text: it is identical to the diff and to B2_EXECUTED_SECTION_PAIRS.
- Record 520: 4 GETs; 2026-11-11 with 22 accounted and 22 header-stated; report b17cc6b1….
- Record 528: 67 list GETs, 0 single GETs; 67 accounted and 67 header-stated; plan c4ccc603…; summary e84361a0…; batch record 5ed07eef…; minimized e510bfc4… (32,761,464 B, 5,382 lines); provenance cfa0cdb7… (6,148,027 B, 5,382 lines); 5,382 distinct records; membership 414fcef6…; policy and normalizer versions as coded. All of these equal the manifest.
- Retention is still "2026-11-26". The order pin 89c29d24… is unchanged.
- b1 (:923-993) is untouched.
- Hashes I could not compute: the run_report shas of 520 (6af6b7a9…) and 528 (c5f88854…) are verified by the validator's check_api_file_ref, and the orchestrator observed a structural PASS.

3. Tests discriminate (/home/namkhanh/ScholarChain/datasets/tests/test_openalex_venue_year_b2.py:374+, openalex_venue_year_states.py:410-480, 577-616, 720-734)
- There are exactly 39 mutation cases. Each starts from a copy whose validation gives zero issues (asserted for the proposed date and three later dates), so every expected code comes from its own mutation.
- Confirmation binding: the plan-sha and Stage-R-sha cases, plus 4 rehashed confirmation cases, can only fail through the binding. Each asserts the field-named message.
- Classifier: an EXECUTED state is recognised only by exactly undoing the pinned change, which must leave the reviewed CONFIRMED files underneath. The test refuses 5 variants and a missing confirmation. Unexpected formatting falls through to the CONFIRMED classifier and raises StateError.

4. Docs and J02 convention
- Evidence class: REAL_API_SAMPLE is correct. J02's `SourceEvidenceClass` is exactly {REAL_API_SAMPLE, SYNTHETIC} (/home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/SourcePipeline.scala:32-35, pinned by the T-R5 specs). These are real minimized live-API records, the same class as the api-pilot records, the Crossref cohort and the ORCID projection.
- Snapshot label: the label `openalex-venue-year-2026-11-11` passes the OPENALEX safe-label rule (SourcePipeline.scala:231). The api-pilot precedent `api-pilot-2026-11-02` is confirmed (OpenAlexTrackedInputsSpec.scala:106). The Crossref batch-id refusal is confirmed (JOBS.md:685).
- J02 bounds: the 32,761,464-byte input is under maxInputBytes of 32 MiB (SourcePipeline.scala:61).
- Finalizer claims: select-only fields, numeric ID order, workId, captureBatchId and normalizerVersion all match finalize_openalex_venue_year.py:151-160.
- Record 526 findings: L1 and L2 are fixed in manifest-schema.md. I1 and I3 are resolved.
- No record content: none of the diff, the manifest, the docs or record 530 holds titles, names or display names. They hold only IDs, hashes, counts, versions and structural maxima.

FINDINGS

L1. LOW. Owner: dataset-engineer.
- Where: validate_manifest.py:5105-5109. The binding does not check the confirmation's `schema` (openalex-venue-year-pin-confirmation-v1) or `confirmed_by: human`. The capture requires both (capture_openalex_venue_year.py:1012-1013). The docstring at :5006-5007 and manifest-schema.md describe the file as "the human's confirmation".
- Failure input: a completed entry whose `source_pin.confirmation` points to a JSON file holding only the four bound fields (or `confirmed_by: "orchestrator"`), with its sha re-pinned. It passes structurally. The test stand-in `b2_stand_in_completed_confirmation` (openalex_venue_year_states.py:475-481) is exactly such a file, which is why the rule is missing.
- Impact: none on the tracked b2, because the tests pin 522's path and sha256. A future completed record could cite a non-human confirmation file.
- Fix: also require `schema` and `confirmed_by == "human"`, and add them to the stand-in and to the binding cases.

L2. LOW, documentation claim beyond authority. Owner: dataset-engineer. The human decides.
- Where: /home/namkhanh/ScholarChain/datasets/schemas/api-capture.md:402-406 states as settled that derived J02+ outputs "are kept no longer than the entry's `retention.until`".
- Why that is unsupported: record 530 RISKS and MANUAL ACTION REQUIRED say the human has not yet decided the retention and deletion scope for derived run outputs. The OA-D7 basis (513:57-59) covers retention "in the git-ignored cache, for this batch only". J02 outputs under modules/hadoop/target fall outside that wording. The sentence also conflicts with itself: "kept no longer than" a date, yet deletion needs a separate approval.
- Failure input: hadoop-engineer or the orchestrator reads 2026-11-26 as a binding deletion deadline for run outputs.
- Fix: reword it as pending a human decision, or obtain the decision.

INFO (no change required)
- I1. The completed form does not bind the Stage F and finalizer authority, human order record 521, by path and sha256. It appears only in comments and in the text of 528. The stopped form binds its authority through `issuance.human_order`. A `stage_f.authorization` reference would close this provenance gap.
- I2. Looser than possible, with the coded data the validator already has:
  - A completed Stage R allows 1-6 GETs, although R1-R4 are required.
  - Stage R accounted is not compared with the coded plan of 22.
  - Stage F accounted is not compared with list_get_attempts × 1.
  - No per-day rule that accounted ≤ header_stated.
  - No rule that credit dates are on or after the issuance date.
  - minimized and provenance `bytes` have no upper bound.
- I3. pinned_source_ids are compared by order (canonical JSON), but the capture compares them sorted. That is stricter and fails closed, but it could falsely refuse a future multi-source batch.
- I4. Test gaps that do not affect this verdict: no mutation for a missing `publication` key, a wrong `stage_r.report` path, bad Stage R credits, or a bad completed-form `execution.run_report`. The cases assert codes, not issue paths.
- I5. The manifest comment at :997 ("ISSUED for Stage R only") is historical but still accurate about the order file.

ASSUMPTIONS:
- The cache file hashes and counts come from records 528 and 530. I did not read the cache.
- The sha256 values of the run reports and modified files, and the 1735-OK suite result, are owner and orchestrator observations. I could not recompute them.
- The other datasets/** modifications in git status come from earlier reviewed lanes. I cannot run git, so the claim that this change touched nothing else rests on the diff and on 530's hashes for the unchanged order (89c29d24…) and LICENSES (a70c82f9…).

RISKS: J02 input headroom is about 2.4%. Derived outputs hold record content, and their retention scope is undecided (L2).
MANUAL ACTION REQUIRED: dataset-engineer: L1 and L2 in a later order; neither blocks order 532. Human: decide the retention and deletion scope for derived J02-J06 outputs.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: hadoop-engineer's local J01 and J02-J06 run (order 532) under human order 521 §3.

Relevant paths:
/home/namkhanh/ScholarChain/datasets/scripts/validate_manifest.py
/home/namkhanh/ScholarChain/datasets/dataset-manifest.yaml
/home/namkhanh/ScholarChain/datasets/tests/openalex_venue_year_states.py
/home/namkhanh/ScholarChain/datasets/tests/test_openalex_venue_year_b2.py
/home/namkhanh/ScholarChain/datasets/schemas/api-capture.md
/home/namkhanh/ScholarChain/datasets/schemas/manifest-schema.md
/home/namkhanh/ScholarChain/datasets/README.md
/home/namkhanh/ScholarChain/datasets/scripts/capture_openalex_venue_year.py
/home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/SourcePipeline.scala
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/530-b2-register.diff