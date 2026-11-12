# Record 690: domain-engineer 5A-DE-MATCH-3 (order 686): COMPLETE

Stored by the orchestrator.

## What the orchestrator checked

- **`modules/core/target/wo686/check.log`:**
  - "[success] Total time: 1020 s … 10:19:23 PM", 0 `[error]` lines.
  - "checkScalaBoundary: 9 projects, 27 classpaths, clean".
  - markTestRun: contractTests 2210, core 2643, core212 2643, entityResolution 135, hadoop 2249, sparkAnalytics 181; rag, services and storage ran 0. All Passed.
- **Marker:** 2026-11-11 22:19:22 -0600. No file under `modules/*/src`, `tests/contracts/src` or `tests/matching` is newer.
- **Hashes** match the report:

  | File | sha256 |
  |---|---|
  | MatchScoringV1.scala | dd7bf3d9… |
  | MatchScoringV1Spec.scala | 3b34cee4… |
  | MatchingFixtures.scala | 85edf930… |
  | vectors (unchanged) | 2c6d078a… |

- **Generator:** `gen_match_scoring_vectors.py --check`, run from the repository root, printed "same".

## Changes reported by the owner

- **Check 3:** the two exact-ID flags of the kind must have equal status. If both are PRESENT, they must be complements. Anything else is Left INVALID_FEATURE_LIST, and the adjudicator is not called.
- **Fixtures:** `withFlagPair` sets the partner flag to the complement of a single-flag override. No existing test's expected decision changed.
- **Tests:** 3 new tests cover 8 mixed-status cases. The admit test was converted. The comment slip at ~936–939 is fixed.
- **Mutations:** M1 (equal-status clause removed) and M2 (narrowed to PRESENT-only) are each killed in both variants, and the file was restored to dd7bf3d9….
- **Vectors:** no change needed. They contain no mixed-status pair.

## Still open

- The cross-entry relations advisory in record 685 is outside this order and awaits the human.
- test-engineer's independent reference must adopt the refusals for 0/0, 1/1 and mixed status.

## Next

- An ER consult re-review of the check-3 change (order 691).
- Then code-reviewer reviews the core follow-ups 675 and 686 together.
