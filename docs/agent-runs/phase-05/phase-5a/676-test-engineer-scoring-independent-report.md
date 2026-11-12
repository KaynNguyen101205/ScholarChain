# Record 676: test-engineer 5A-TE-SCORE (order 668): COMPLETE, no production defect

Stored by the orchestrator. The test-engineer did not run sbt (the order forbade it).

## What the orchestrator checked

- All 11 file hashes match the report. These are the new files under `tests/matching/`:

  | File | sha256 |
  |---|---|
  | ms_reference.py | 5f6c50d7… |
  | la_validator.py | 876d358b… |
  | crosscheck_cases.py | 4f60f889… |
  | test_match_scoring_independent.py | 21700d89… |
  | test_llm_adjudication_independent.py | a45bd487… |
  | tools/write_crosscheck_fixtures.py | 7ff5dd26… |
  | tools/write_expected_decisions.py | e08d6ef3… |
  | fixtures/llm-output-crosscheck-v1.json | b5f8c7af… |
  | fixtures/match-scoring-v1-decisions.independent.json | ddff3765… |
  | pending-contract/MatchScoringIndependentDecisionSpec.scala | 0c2bd981… |
  | pending-contract/LlmOutputCrossCheckSpec.scala | a73bc2a8… |

- I reran `python3 -I -B -m unittest discover -s tests/matching -t tests/matching`. Result: "Ran 54 tests … OK".
- `git status` shows only untracked `tests/matching/` and `tests/evaluation/`. No tracked file was modified.

## Results reported by the test-engineer

- **MS reference against domain's vectors:**
  - All of these agree: the 4 inputDigest vectors, both key vectors, the 181 score texts and the 3 golden lines.
  - E1–E16 agree.
  - The WORK lattice (2,400 cells, 198 accepts) and the MENTION lattice (90 cells, 9 accepts) equal the tables in MS §6.
- **LA validator:**
  - rag's examples: 37/37 output files and 39/39 raw outputs give the expected codes.
  - 150 adversarial cases.
  - The stub always abstains.
- **Mutation:** 23 runs on scratchpad copies, all killed. Two were killed only after new tests were added.

## Findings (none is a production defect)

- **D1 (LOW, domain-engineer):** the vectors file is not self-describing. Its key vectors lack the candidate IDs and the live literals. This goes to a later domain order. It is not added to order 675.
- **D2 (INFO, ER):** some W boundaries cannot be reached through features:
  - WORK W ≡ 0 or 3 (mod 5);
  - for MENTION, only 37 is reachable.

  So the T_R/T_L operators can only be tested at W level.
- **D3 (INFO):** both DOI flags PRESENT with value 0 gives DOI_ABSENT. This is superseded by record 673 reading 1, which order 675 makes INVALID_FEATURE_LIST.

  **Note:** after order 675 lands, the independent reference must also refuse non-complementary flag pairs. Promotion therefore follows 675.

## Still open

- The two staged Scala specs are uncompiled and have not run against the Scala scorer or validator. A later test-engineer promotion order will run them under `sbt check`, after order 675.
