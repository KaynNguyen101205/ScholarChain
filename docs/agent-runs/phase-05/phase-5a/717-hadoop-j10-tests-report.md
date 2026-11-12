# Record 717: hadoop-engineer 5A-HE-J10-3 (order 712): COMPLETE

Stored by the orchestrator.

## What the orchestrator checked

- **`modules/hadoop/target/j10-wo712/07-check.log`:**
  - "[success] Total time: 941 s … 1:29:26 AM", 0 `[error]` lines and 0 "*** FAIL" lines.
  - "checkScalaBoundary: 9 projects, 27 classpaths, clean".
  - markTestRun, all Passed: contractTests 2216, core 2646, core212 2646, entityResolution 135, hadoop 2333, sparkAnalytics 181; rag, services and storage ran 0.
  - This is the orchestrator's first direct observation of contractTests at 2216 (record 713 "Limit").
- **Marker:** 2026-11-12 01:29:25 -0600. No file under `modules/*/src`, `tests/contracts/src` or `tests/matching` is newer.
- **Hashes:**

  | Kind | File | sha256 |
  |---|---|---|
  | Created | DecisionRunOutcomesSpec | 0cc050aa |
  | Created | DecisionRunInRunSpec | 87c22318 |
  | Created | PairReviewQueueRunSpec | a0bdc5b4 |
  | Modified | JOBS.md | 162447b0 |
  | Modified | DecisionRunInRun.scala | 1e7d69ea |
  | Modified | PairReviewQueuePipeline.scala | a9260846 |
  | Modified | DecisionPipelineSpec | a46db681 |
  | Modified | LocalRunSupervisor | 2e1bcd4d |
  | Modified | LocalRunSupervisorSpec | 0a4b18ba |
  | Modified | SyntheticScoringAcceptance | fd9ad986 |
  | Restored | DecisionPipeline.scala | aeabc3fe |

  DecisionPipeline.scala's net content is unchanged; 05-restored.sha256 shows aeabc3fe.
- **Mutation logs:**
  - 03 (`>` → `>=`): "succeeded 13, failed 4", including the exact-boundary test.
  - 04 (pre-staging bounds moved after finalize): "succeeded 14, failed 3".

## Owner results

- **F1. J10 failure paths after the run directory exists.** DecisionRunOutcomesSpec has 17 tests through the driver and seams:
  - all four bounds, with exact-boundary cases;
  - TIMED_OUT and TIMED_OUT_KILL_UNCONFIRMED;
  - COMPLETION_ENCODE_REFUSED and INVARIANT_MISMATCH;
  - U3 and RUN_PROTOCOL_FAILED;
  - REVOCATION_FAILED;
  - F7 under STAGED_NOT_COMMITTED, both answers;
  - RUN_DIRECTORY_CREATE_FAILED.

  Each test asserts the outcome, the code, the outcome and manifest members, that the gate does not bind the run, and what is left on disk.
- **F1. In-run check.** DecisionRunInRunSpec has 19 tests, covering every listed code and more. There is one new read seam (`reads`, Production by default). `openDecisionRunInRun` is unchanged.
- **F1.** The duplicate test now asserts its innerReason.
- **F2.**
  - A queue directory-creation IOException is now FAILED RUN_DIRECTORY_CREATE_FAILED.
  - JOBS.md documents QUEUE_WRITE_FAILED and the partial state left at each of its four steps.
  - There are tests at three failure points.
- **F3.** `openQueue` is strict. It checks the member set and order, every field, `decisionRun`, the counts catalog, baseCommit, the item binding, and counts consistency.
- **F4.** References fixed.
- **F5.** The R-B11 layout mapping is recorded in JOBS.md as an open J10 residual for the S3 export step.
- **Record 713 race fixed.** `awaitExit` waits on the Process itself. A deterministic test gives Some(7) with CleanExit. A red run before the fix gave None.

## Owner-reported risks

- The later in-run outcome of the exact-boundary MAX_COMPLETION_BYTES Dc is not pinned.
- `openQueue` checks `decisionRun.runDir` and `completionSha256` for form only.
