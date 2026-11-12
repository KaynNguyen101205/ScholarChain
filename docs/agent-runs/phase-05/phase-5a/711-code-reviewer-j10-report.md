# Record 711: code-reviewer 5A-CR-J10 (order 710): REQUEST_CHANGES (test adequacy)

Stored by the orchestrator. Read-only review.

## Passes, verified against the files

1. **Accepted sets.**
   - Production is empty, and only `run` uses it.
   - Identity is checked with `eq`.
   - The test-only set and the DRAFT hash are absent from main code. Pinned at DecisionChainSpec:645-678.
   - SCORING_POLICY_NOT_ACCEPTED is tested.
2. **Pre-run-directory checks.**
   - The order matches.
   - The config check goes through the entity-resolution component, with no table change.
   - Nothing is written before the directory step.
   - J11's SD-13 check runs after step 8.
3. **MapReduce path.**
   - Every failure is DECISION_NOT_PRODUCED with an inner cause; none is skipped.
   - The invariants match JOBS.md.
   - Determinism is checked correctly.
4. **Stage, commit, in-run check and settle.** These mirror J11, and the code adds no new crash window.
5. **Queue run.** It follows MS §8; binding goes through the gate; A1 and A2 are correct.
6. **Earlier concerns.** The vacuity concern from record 701 is resolved. The flake is outside the order-670 diff.
7. **JOBS.md.** It matches the code, apart from F2–F5.

## Findings (owner: hadoop-engineer)

- **F1 (MEDIUM, blocking).** Most J10 failure paths after the run directory exists have no tests, and neither do most in-run check codes, although seams exist (`control`, `encodeCompletion`, `byteBound`).
  - Untested J10 failures:
    - BOUND_EXCEEDED, all four bounds;
    - TIMED_OUT and TIMED_OUT_KILL_UNCONFIRMED;
    - COMPLETION_ENCODE_REFUSED and INVARIANT_MISMATCH;
    - U3 UPSTREAM_CHANGED and REVOCATION_FAILED;
    - F7 under STAGED_NOT_COMMITTED;
    - RUN_DIRECTORY_CREATE_FAILED and RUN_PROTOCOL_FAILED.
  - Untested in-run check codes:
    - MISSING_FILE, FILE_NOT_REGULAR (including a duplicate fileKey), WRONG_HASH and RECORD_DECODE_FAILED;
    - the JOB_COMPLETION_* codes and a missing `_SUCCESS`;
    - OUTPUT_WALK_FAILED and OUTPUT_WALK_LIMIT_EXCEEDED;
    - UNLISTED_ENTRY, WRONG_RUN_ID, WRONG_SNAPSHOT, and trailing bytes after the last LF.
  - The duplicate test (DecisionPipelineSpec:548) does not assert its innerReason.
  - Example regression no test would catch: changing the byteBound `>` to `>=`, or moving the pre-staging bounds after finalize.
- **F2 (LOW).** In the queue run, a write failure (QUEUE_WRITE_FAILED) leaves a run directory and partial files. Neither the failure nor that state is in JOBS.md. A createDirectory IOException escapes as REFUSED PRECONDITION_FAILED, whereas J10 and J11 report FAILED RUN_DIRECTORY_CREATE_FAILED.
- **F3 (LOW).** `openQueue` does not do the strict completion check that JOBS.md claims. It does not check the member set, producer, policyVersion, evidenceClass, decisionRun, counts or baseCommit.
- **F4 (LOW).** References to specs that do not exist: `DecisionRunInRunSpec` (JOBS.md:1716) and `DecisionAcceptanceSpec` (SyntheticScoringAcceptance.scala:9).
- **F5 (LOW, scope).** MS §12, Hadoop row: the mapping of J10 output to the README layout `match-decisions/policy=…/run_id=…/` (R-B11) is neither done nor recorded as a residual.

## Orchestrator disposition

- Order 712 to hadoop-engineer covers F1–F4.
- **F5:** J10's local layout stays as it is. Hadoop records the R-B11 mapping in JOBS.md as an open J10 residual, to be done by the S3 publication/export step, which is not built yet. It also goes on the human list of remaining official requirements.
