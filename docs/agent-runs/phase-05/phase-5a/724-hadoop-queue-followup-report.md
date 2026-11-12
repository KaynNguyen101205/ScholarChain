# Record 724: hadoop-engineer 5A-HE-J10-4 (order 720): COMPLETE

Stored by the orchestrator.

## What the orchestrator checked

- **`modules/hadoop/target/j10-wo720/07-check.log`:**
  - "[success] Total time: 774 s … 2:24:29 AM", exit=0, 0 `[error]` lines and 0 "FAILED ***" lines.
  - markTestRun, all Passed: contractTests 2218, core 2646, core212 2646, entityResolution 135, hadoop 2341, sparkAnalytics 181; rag, services and storage ran 0.
  - The run used the offline wrapper (network-isolated). The two permission tests were cancelled again, as in record 717.
- **Marker:** 2026-11-12 02:24:29 -0600. No file under `modules/*/src`, `tests/contracts/src` or `tests/matching` is newer.
- **Changed in this order:** only these three files.

  | File | sha256 |
  |---|---|
  | PairReviewQueuePipeline.scala | 0c988e64 |
  | PairReviewQueueRunSpec.scala | c64d4e5c |
  | JOBS.md | fcafb141 |

- **Unchanged since record 717:** every other J10 file.

  | File | sha256 |
  |---|---|
  | DecisionPipeline | aeabc3fe |
  | DecisionRunGate | 214e1249 |
  | DecisionRunInRun | 1e7d69ea |
  | ResolutionPipeline | e9d58bd3 |
  | DecisionChainSpec | 11c33be3 |
  | DecisionChainFixture | 9f48650a |
  | DecisionPipelineSpec | a46db681 |
  | DecisionRunOutcomesSpec | 0cc050aa |
  | DecisionRunInRunSpec | 87c22318 |
  | LocalRunSupervisor | 2e1bcd4d |
  | LocalRunSupervisorSpec | 0a4b18ba |
  | ResolutionPipelineSpec | 015114ad |
  | SyntheticScoringAcceptance | fd9ad986 |
  | LocalDecisionRunner | 5fe6584f |

  The stop hook listed 16 files as newer than the marker; their mtimes changed but their content did not.
- **Mutation log 03:** "succeeded 17, failed 1". The failure is the DECISION_RUN_ID_MISMATCH test. Log 04 reads "RESTORED-MATCH" (0c988e64).

## Owner results

- **Finding 1.** A new hadoop-local refusal, DECISION_RUN_ID_MISMATCH. Every decision line's `provenance.runId` must equal the bound decision RunId, checked before the run directory exists.
  - Tested with one-line and second-line cases; nothing is written.
  - The control case succeeds and opens.
- **Finding 2.** QUEUE_WRITE_FAILED now sets failureReason, so its result line names the code. JOBS.md states which outcomes set which field.
- **Finding 3.** New `openQueue` refusal tests, one or more per check:
  - files shape: 6 cases;
  - listed path: 3;
  - size: 3;
  - SHA-256: 3;
  - final LF: 2;
  - line decoding: 4;
  - another queue run: 1.

  JOBS.md now reads "pinned check by check".
- **Counts.** PairReviewQueueRunSpec 18/18. hadoop/test 2341 passed, 2 cancelled (the permission tests).

## Next

Narrow code-reviewer re-check (order 725).
