# Record 697: test-engineer 5A-TE-SCORE-2 (order 692): COMPLETE

Stored by the orchestrator.

## What the orchestrator checked

- **Hashes match the report:**

  | File | sha256 |
  |---|---|
  | ms_reference.py | dba79305… |
  | test_match_scoring_independent.py | 08fc23f2… |
  | tools/write_expected_decisions.py | f6728e83… |
  | fixtures/match-scoring-v1-decisions.independent.json | 1eddc85d… |
  | pending-contract/MatchScoringIndependentDecisionSpec.scala | 434bf25a… |
  | llm-output-crosscheck-v1.json (unchanged) | b5f8c7af… |
  | LlmOutputCrossCheckSpec.scala (unchanged) | a73bc2a8… |

- **Fixture checks:** `write_expected_decisions.py --check` and `write_crosscheck_fixtures.py --check` both print "same".
- **Rerun:** `python3 -I -B -m unittest discover -s tests/matching -t tests/matching` gives "Ran 66 tests … OK".

## Owner results

- **The reference now refuses the same pairs as domain's check 3.** Per kind, 5 of the 25 flag settings are admitted and 20 are refused. It was written from MS §9 item 3 and the catalog. Record 676 D3 is superseded.
- **One generated state violated the catalog** (WORK P0/P0). It was fixed. New equal-MISSING variants v7/v8 were added in both kinds.
- **The expected-decisions fixture grew:**
  - cases: WORK 19,500, MENTION 810, plus 16 examples;
  - accepts: WORK 2,160, MENTION 86;
  - a new `refusals` section.
- **Mutations:** all 10 on scratch copies were killed.
- **Domain vectors:** no disagreement.
- **Staged Scala spec:** updated, with 43,200 + 1,720 refusal checks. It is still uncompiled. Promotion comes in a later order, after the hadoop build.

## Owner-reported risks

- The 45k-check spec may add time to `sbt check`.
- One foreground `sleep` was refused by the harness. The owner did not retry it.
