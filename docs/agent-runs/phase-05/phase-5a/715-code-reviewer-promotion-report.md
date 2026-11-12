# Record 715: code-reviewer 5A-CR-PROMOTE (order 714): APPROVE

Stored by the orchestrator. The review was read-only. After the review, the orchestrator confirmed that the four reviewed files still match record 713: ae3d59bd, 3c2c1c88, 1eddc85d and b5f8c7af.

## Verified

1. **The specs go through the public core API**, `MatchScoringV1.decide` and `LlmOutputValidator.validate`. Every expectation comes from the fixtures, which a ujson visitor independent of core parses. The Python sources import only the standard library. MatchingFixtures' defaults never apply: the catalogs are complete, with 18 WORK keys and 22 MENTION keys.
2. **Any change to a value or any deleted row fails a test.** The hard counts are 19500, 810, 2160, 86, 43,200, 1,720 and 150 LLM cases. The fixtures are not hash-pinned (F1).
3. **Refusals.** There are 40 pairs (20 + 20). Every one carries INVALID_FEATURE_LIST and CANDIDATE_LABEL_MISMATCH, and the spec requires both Lefts.
4. **contractTests is Scala 3 on core only.** There is no core212 dependency (build.sbt:227-231).
5. **No vacuity.** Every loop is bounded by a hard count, and nothing is ignored or cancelled.

## Findings (LOW and INFO; owner test-engineer; none blocks)

- **F1.** The resource copies in tests/contracts are not hash-pinned. The Python `--check` covers only the tests/matching masters, so a stale copy, or a duplicate row substituted for another, would pass. Fix: assert each resource's sha256 in its spec; optionally also assert that IDs and names are unique.
- **F2.** The refusal codes are asserted only through the fixture. Fix: add literal assertions for INVALID_FEATURE_LIST and CANDIDATE_LABEL_MISMATCH.
- **F3.** ContractSupport.scala:8-9 says contract helpers share nothing with core's module-local test code. MatchScoringIndependentDecisionSpec imports MatchingFixtures (owned by domain-engineer), so that comment is stale. This also couples contractTests to another owner's test code. Fix: update the comment, or use a contracts-local builder.
- **F4 (INFO).** The docstring in write_expected_decisions.py:21-22 still says the spec is staged.
- **F5 (INFO).** The spec headers do not state the build variant (contractTests, Scala 3, core only).

## Disposition

All five go to a test-engineer follow-up, order 716. It runs after hadoop order 712's build.
