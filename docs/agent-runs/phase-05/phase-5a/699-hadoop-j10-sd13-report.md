# Record 699: hadoop-engineer 5A-HE-J10 (order 670, resumed after 698): COMPLETE

Stored by the orchestrator.

## What the orchestrator checked

- **`modules/hadoop/target/j10-wo670/check-2.log`** (71843eda…):
  - "[success] Total time: 643 s … 11:25:10 PM", 0 `[error]` lines;
  - "checkScalaBoundary: 9 projects, 27 classpaths, clean";
  - markTestRun, all Passed: contractTests 2210, core 2643, core212 2643, entityResolution 135, hadoop 2283, sparkAnalytics 181; rag, services and storage 0.
- **The first `check`** (`check.log` 02ac0d21…) **FAILED** on one test: test-engineer's `CrossrefDemoAdversarialSpec` "OBSERVED: both runs (R=1, R=2) end with a clean exit 0, SUCCEEDED and published".
  - It reported "Expected Some(0), but got None", while the child printed outcome=SUCCEEDED and exitCode=0.
  - That test covers J02 and LocalRunSupervisor, which this order did not touch.
  - It is recorded as an intermittent failure: it passed in the owner's `hadoop/test` run and in check run 2.
  - Routed to test-engineer for diagnosis (owner of tests/**). Production code is not changed for it.
- **Marker:** 2026-11-11 23:25:10 -0600. No file under `modules/*/src`, `tests/contracts/src` or `tests/matching` is newer.
- **All 14 file hashes match the report.**
  - The test-resource MS copy hashes 2fd7c478…, identical to the policy file.
  - Order diff: `target/j10-wo670/order-670.diff` 5128ac3d….
- **Core unchanged:** MatchScoringV1 dd7bf3d9, PairReviewQueueItem 05974f4d.

## Owner results

- **J10 driver.** The steps before the run directory exists:
  1. params; paths; JVM and encoding guards;
  2. `matching.*` config check → INVALID_PARAMETER;
  3. candidate gate;
  4. SD-13 evidence-class guards;
  5. SCORING_POLICY_NOT_ACCEPTED;
  6. inputs; bounds; occupancy.

  Then the MapReduce job calling core `MatchScoringV1.decide`, invariants, stage, commit, in-run check and settle.
- **Scoring acceptance.** The Production set is empty. The test-only `SyntheticScoringAcceptance` holds only the DRAFT MS hash.
- **Queue run.** `PairReviewQueuePipeline` (driver-only), with completion contract `pair-review-queue-run-completion-v1`.
- **SD-13 in J11.** Step 8a refuses PRODUCTION_ACCEPTANCE_SYNTHETIC_INPUT. "acc-public-live" was updated, and a REAL-under-Production control test was added.
- **Sample chain.** J10 (4 candidates, all ACCEPTED), then the queue (0 items), then J11, all committed under the test-only set. The decision part files are byte-identical across two samples, and they equal core's `decide` output.
- **Mutation.** Both SD-13 guards disabled: 5 tests fail and the control passes. The files were restored.

## Choices for the ER consult and code review (all in JOBS.md "As implemented (J10)")

1. The SD-13 guard comes before the policy check in J10; J11 keeps it after X-9.
2. A decode failure or core Left is INTEGRITY DECISION_NOT_PRODUCED, with the inner cause.
3. A 12th counter, ADJUDICATIONS_OFFLINE_STUB, equal to MATCH_PATH_LLM_ADJUDICATED.
4. The queue run is driver-only.
5. Only "acc-public-live" changed in J11, plus a new control test.

Further choices:
- `DecisionRunParams` gains config, environment and logDir.
- FILE_NAME_ENCODING_UNSUPPORTED is a pre-run-directory refusal.
- An unreadable policy file gives SCORING_POLICY_NOT_ACCEPTED.
- In-run-check code refinements (FILE_NOT_REGULAR).
- Published candidate files are read directly.

## Behavior beyond scope

- A new `private[hadoop]` forwarder, `DecisionRunGate.openDecisionRunInRun`.
- The new queue-run contract, which is local to Hadoop.

## Owner-reported risks

- The synthetic MapReduce chain produces only ACCEPTED decisions. The other outcomes are covered at the reducer-step level and in queue runs.
- The Scala 2.12 Spark reader of the J11 run was not exercised.
- The bounds are unevaluated design values.
