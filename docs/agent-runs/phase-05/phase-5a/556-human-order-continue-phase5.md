# Record 556: human order — continue Phase 5 during evaluation-pair review (stored verbatim by the orchestrator, 2026-11-11)

---

# Human order — continue Phase 5 while I review the 176 evaluation pairs

I am reviewing the 176 b2 pairs independently. Continue all authorized Phase 5 work that does not require their labels. Keep all 200 selected pairs reserved for evaluation. Do not read the return files or use their labels for development, calibration, prompts or threshold tuning.

## 1. Commit the reviewed b2 local-processing lane

Approve record 555:
- D1: accept the exact 40 trailing-whitespace context lines in the pinned evidence diffs and patch.
- D2: keep the original pool directory excluded in this commit. Prepare a separately reviewed reproducible copy of the label-free builder outside pool for the final submission.
- D3: commit this lane now and track its unresolved evidence citations until the other packages land.
- D4: include the records naming the gold directory's path; its content and membership remain excluded.

Recheck HEAD, allowlist and every proposed blob. Stage JOBS.md using the reviewed lane-only patch, preserving the working file's A17 hunks. Commit exactly the approved package, verify parent, blobs, message and empty index, and report its SHA. Stop before push.

Prepare the screened dataset-b2 evidence proposal, including the required source and finalizer provenance. Preserve original execution and issuance records.

## 2. Resolve the pending A17 acceptance readings

I confirm the five readings in record 501:
1. the duplicate-candidate case lists X-4 alongside X-3;
2. H-1 applies to readers reopening upstream runs;
3. T-9 keeps its closed read set in example (ao), while the other required invariants refuse the run;
4. byte-identical group lines count as one distinct group;
5. the repeated-job-name rule covers decision-run and resolution-run outcomes.

Keep Appendix A's test column as the historical/descriptive test plan. Actual completion evidence must come from the test and review records, not those “to be added” cells.

I accept the exact accepted policy bytes whose SHA-256 is:
`d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53`

This acceptance relies on record 501's implementation, independent binding, negative controls and review evidence, with base implementation commit `f4771b29d61f7a14d4fd60b98971f00265a47e19` and the A17 provenance list in record 499.

Before applying acceptance, independently reproduce the resolved two-line status edit using the fixed acceptance-record path specified in record 501. If its hash differs, stop this acceptance step and report the difference.

Store the acceptance record at that exact fixed path. Route the status edit to ER, accepted-hash sets to Hadoop and Spark owners, and reference re-pins to test-engineer. Keep DRAFT and unaccepted-hash refusal regressions working against pinned DRAFT fixtures.

Checkpoint the reviewed A17 implementation with a refreshed, screened P5 proposal. Reconcile only the documented JOBS.md overlap with the newly committed lane. Preserve every source change and its review provenance. Return any additional behavioral delta separately.

## 3. Finish the remaining Phase 5 implementation

Inventory the official Phase 5 requirements against the current repository. Implement the remaining local components through their owners:
- versioned scoring and feature combination;
- authoritative-ID conflict handling and all four decision outputs;
- explicit accepted, rejected and unresolved thresholds;
- bounded LLM-adjudication routing, strict accept/reject/abstain schema, validation and cache identity;
- human review queue and source traceability;
- per-entity and per-match-path evaluation;
- threshold sensitivity and error-analysis tooling;
- reproducible decision/resolution run commands and downstream output-contract checks.

Use synthetic fixtures and independently selected development pairs outside the 200 evaluation selections and their protected exclusions. Do not invent human gold labels. Report development-set provenance and any limit on empirical calibration.

Test LLM-related behavior offline with deterministic fixtures. A stub's results must be identified as synthetic/offline. External LLM calls and AWS execution remain separately authorized.

Have test-engineer independently test normal entry points and code-reviewer review the changes. Complete relevant gates once the affected code is stable. Reuse evidence for unchanged code.

Prepare the scoring-policy decision needed before any real decision run. Continue all other independent local work while that decision is pending.

## 4. Prepare the final evaluation without opening labels

Finish the evaluation runner, input validation and report generation using synthetic labels. Record the exact scorer, policy, prompt/model configuration and thresholds to freeze before held-out evaluation.

Prepare the sequence that will ingest my completed return file only when I explicitly authorize evaluation. Keep evaluation findings separate from tuning changes.

Return:
- completed commits and remaining commit proposals;
- the Phase 5 requirement checklist with evidence and genuine gaps;
- any concrete scoring-policy decision needed;
- the exact steps ready to run when my 176 labels arrive.

Do not wait for my labels to complete the independent implementation, tests, reviews and submission preparation.
