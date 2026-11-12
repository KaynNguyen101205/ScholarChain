# Record 703: domain-engineer 5A-DE-MATCH-4 (order 696): COMPLETE (test source only)

Stored by the orchestrator.

## What the orchestrator checked

- **`modules/core/target/wo696/check.log`:**
  - "[success] Total time: 610 s … 11:45:40 PM";
  - 0 `[error]` lines and 0 "*** FAIL" lines;
  - markTestRun, all Passed: contractTests 2210, core 2646, core212 2646, entityResolution 135, hadoop 2283, sparkAnalytics 181; rag, services and storage ran 0.
- **Marker:** 2026-11-11 23:45:40 -0600. No file under `modules/*/src`, `tests/contracts/src` or `tests/matching` is newer.
- **Hashes:**

  | File | sha256 | Note |
  |---|---|---|
  | MatchScoringV1Spec.scala | 064ed454… | |
  | MatchingFixtures.scala | 7bb6994c… | |
  | ModelOutputReadersSpec.scala | 4b5ddc9e… | |
  | MatchScoringV1.scala | dd7bf3d9… | main source, unchanged |

## Owner results

- **R1.** A new precedence test covers 6 v2-labelled candidates with bad flag pairs, WORK and MENTION. Under v2 inputs every one gives UNSUPPORTED_FEATURE_SET, with 0 adjudicator calls.
  - Mutation M3 (check 3 moved before check 2) and the wider M3b are each killed in both variants.
  - The file was restored to dd7bf3d9 each time.
- **R2.**
  - The ModelOutputReadersSpec doc comment now states the scan's limits.
  - A second scan flags any non-codec class that holds both the codec and a generic decode entry point. It found none in core main.
  - A positive control in the spec itself is flagged by the second scan and missed by the first, which shows the limit.
- **Hadoop flake:** the CrossrefDemoAdversarialSpec intermittent failure did not occur in this run.

## Next

A narrow code-reviewer re-review of R1 and R2 (order 704). No ER consult is needed: there is no change to scoring, contracts or labels.
