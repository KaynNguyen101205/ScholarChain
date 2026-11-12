# Record 706: hadoop-engineer 5A-HE-J10-2 (order 702): COMPLETE

Stored by the orchestrator.

## What the orchestrator checked

- **`modules/hadoop/target/j10-wo702/check-1.log`** (5da4116b…):
  - "[success] Total time: 632 s … 12:16:08 AM", 0 `[error]` lines and 0 "*** FAIL" lines.
  - markTestRun, all Passed: contractTests 2210, core 2646, core212 2646, entityResolution 135, hadoop 2286, sparkAnalytics 181; rag, services and storage ran 0.
- **Marker:** 2026-11-12 00:16:08 -0600. No file under `modules/*/src`, `tests/contracts/src` or `tests/matching` is newer.
- **Hashes:**
  - Changed: JOBS.md f5f952c8, PairReviewQueuePipeline bab52b16, DecisionChainFixture 9f48650a, DecisionChainSpec 11c33be3.
  - Unchanged since record 699: DecisionPipeline aeabc3fe, ResolutionPipeline e9d58bd3, DecisionRunInRun b9d652fc, DecisionRunGate 214e1249.

## The core edits the owner saw during the order

The owner asked about this, and it is explained. The edits were domain-engineer's order 696:
- its mutation runs (M3b log at 23:33:56);
- the restore of MatchScoringV1.scala to dd7bf3d9 at 23:34.

The 702 order file was written at 23:31:54, while 696 was running. Hadoop was dispatched only after 696's `check` ended at 23:45 (record 703). Nothing else wrote to core.

## Owner results

- **R1.** The JOBS.md J10 INTEGRITY reasons are exactly DECISION_NOT_PRODUCED and DUPLICATE_UPSTREAM_RECORD. The cause goes in innerReason.
- **R2.** The vacuous test now states the run is empty. A new built-run test runs 6 core-decided decisions, in 2 part files listed in descending order:
  - E5, E10, the ORCID name-uncomparable case and a near-neutral MENTION, all queued;
  - E7 and E16, not queued.

  It asserts:
  - the sorted order;
  - all three reasons;
  - all 7 counters in the result and the completion;
  - evidenceClass equal to Dc's;
  - the no-lean check on non-empty bytes;
  - the band item's null model and prompt versions, and its producer.
- **A1.** evidenceClass comes from Dc. A mismatch is REFUSED DECISION_EVIDENCE_CLASS_MISMATCH. Both directions and the agreeing REAL case are tested.
- **A2.** New INTEGRITY codes DUPLICATE_REVIEW_ITEM_ID and DUPLICATE_DECISION_ID. Both are reachable and tested.
- **Mutations:**
  - Sort disabled: only the order assertion fails.
  - A1 and A2 guards disabled: both tests fail.
  - The file was restored to bab52b16.
- **Flake:** the CrossrefDemoAdversarialSpec intermittent failure did not occur.
- **Harness output:** `run_in_background` produced two output files under /tmp/claude-1000/.../tasks/. The owner itself wrote nothing outside modules/hadoop.

## Next

- A narrow ER confirmation of R1 and R2, plus A1 and A2 as implemented (order 707).
- Then code-reviewer reviews J10 as a whole.
