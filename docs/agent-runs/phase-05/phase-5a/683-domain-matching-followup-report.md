# Record 683: domain-engineer 5A-DE-MATCH-2 (order 675): COMPLETE

Stored by the orchestrator.

## What the orchestrator checked

- `modules/core/target/wo675/check.log`:
  - "[success] Total time: 1329 s … 9:14:57 PM", 0 `[error]` lines;
  - "checkScalaBoundary: 9 projects, 27 classpaths, clean";
  - markTestRun: contractTests 2210, core 2640, core212 2640, entityResolution 113, hadoop 2249, sparkAnalytics 181; rag, services and storage ran 0. All Passed.
- The marker was written at 2026-11-11 21:14:57 -0600. No file under `modules/*/src`, `tests/contracts/src`, `tests/matching` or the `tests/evaluation` scripts is newer.
- Hashes match the report:

  | File | sha256 |
  |---|---|
  | MatchScoringV1.scala | 1676c6df… |
  | PairReviewQueueItem.scala | 05974f4d… |
  | MatchScoringV1Spec.scala | 1bab2d7f… |
  | MatchingContractsSpec.scala | f04b6319… |
  | ModelOutputReadersSpec.scala (new) | 3e015356… |
  | LlmOutputValidator.scala (unchanged) | fd5bb769… |
  | MatchDecisionV2.scala (pinned, unchanged) | 78f57310… |

- `python3 -I -B modules/core/tools/gen_match_scoring_vectors.py --check`, run from the repository root, printed "same".

## Owner results (the orchestrator did not rerun these)

- **13 mutations, each killed by the intended test** (M1–M13; M13 in both variants).
- **Item 1:** admit check 3 refuses both-PRESENT exact-ID flags that are not complementary, with INVALID_FEATURE_LIST.
  - The pinned codec does **not** refuse them, so this check is the real refusal.
  - A test shows the codec accepts them.
- **Item 2:** `PairReviewQueueItem` refuses `IDENTIFIER_NAME_NOT_COMPARABLE` on WORK_WORK, in both `create` and `readLine`.
- **Item 3:** tier-1 row selection is extracted into pure functions, with no behavior change. That lets W = ±9/±8 be tested exactly.
  - Those values are unreachable through features, which agrees with record 676 D2.
  - The MENTION shared-row W ≤ T_R clause is unreachable through features.
- **Item 4:** `read` is not narrowed, because narrowing it would be a contract break. A constant-pool test shows no core main class outside the codec and registry calls the model-output readers. It covers core main only.
- **Item 5:** score literals now come from the 181-value table, and the MENTION lattice checks W independently.

## Consult needed

Under docs/agents.md, before code-reviewer:
- admit now refuses inputs it used to accept (0/0 and 1/1 flags);
- the queue-item validator is stricter;
- the tier-1 extraction.

## Search breach (disclosed by the owner)

- **What happened:** the owner ran a recursive grep over `modules` (`*.scala`) and `tests` (no filter). It stalled and was killed, and it printed nothing.
- **Orchestrator assessment:** no exposure.
  - The gold directory and pool/ are outside both trees.
  - `tests/evaluation` holds only synthetic fixtures (record 682).
  - Nothing was printed.

## Effect on test-engineer's independent reference (record 676 D3)

The reference still maps both-PRESENT 0/0 to DOI_ABSENT. It must adopt the INVALID_FEATURE_LIST refusal before the staged Scala specs are promoted.
