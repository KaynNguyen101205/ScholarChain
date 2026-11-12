# Record 705: code-reviewer 5A-CR-CORE-3 (order 704): APPROVE

Stored by the orchestrator.

## Scope and hashes

- The review was read-only and static.
- After the review, the orchestrator confirmed that the reviewed bytes match the pins:
  - MatchScoringV1Spec.scala 064ed454
  - MatchingFixtures.scala 7bb6994c
  - ModelOutputReadersSpec.scala 4b5ddc9e
  - MatchScoringV1.scala dd7bf3d9
- `modules/core/target/wo696/check.log` has 0 lines mentioning adapted-args or auto-tupling.

## Closure

- **R1 closed.**
  - The new precedence test kills every reordering: the flag-pair check before check 2, all of check 3 before check 2, or check 2 removed.
  - It collects every case before asserting, and pins 0 adjudicator calls.
- **Fixtures.**
  - `workV2` behaves as before.
  - Both `require` guards are sound.
  - The only default fallback is the documented MENTION `affiliation.institutionInter`.
- **R2 closed.**
  - The stated limits are accurate. Every listed entry point exists.
  - The second scan's logic is correct, and its sanity asserts stop it passing without checking anything.
  - The positive control exercises the second scan.
- **Scala variants.** Every construct is valid in Scala 2.12 and 3.

## Info items (optional, no follow-up order)

- **I1.** The control could also assert that `featureProblems` is empty and `flagPairProblem` is None.
- **I2.** At MatchingFixtures.scala:213-216, `spec.name -> (a, b)` relies on auto-tupling under 2.12. No warning appears in the check log.

## Status

The core matching follow-up chain is closed for code: orders 675, 686 and 696, with reviews 695 and 705. R3 (the cross-entry check in the queue-item validator) stays on the human decision list.
