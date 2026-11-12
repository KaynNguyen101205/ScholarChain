# Record 693: entity-resolution-engineer 5A-ER-CORE-CONSULT-3 (order 691): CONSULT-APPROVE

Stored by the orchestrator. The consult was read-only. The input hashes match order 691. candidate-features-v1.md was read at 6069a14b…; the order gave no pin for it.

## Findings

1. **CONFIRMED.** `flagPairProblem` refuses exactly the lists in record 685 finding 1:
   - flags of unequal status;
   - both flags PRESENT with a sum other than 1.

   It admits flags with equal MISSING_* status and complementary PRESENT pairs. It is sound because `featureProblems` and the `CandidateFeature` invariant run first. The adjudicator is not called.
2. **CONFIRMED.** The check order is unchanged: label mismatch, then unsupported set, then the feature list. The flag-pair check runs last within check 3.
   - LOW, optional: no test shows UNSUPPORTED_FEATURE_SET winning over a bad flag pair. The order is structural in the code. This is offered to code-reviewer.
3. **CONFIRMED.** The fixture complement rule matches the catalog. No intended decision changed, judged by inspection: one-flag overrides are all p(1), and tier 1 reads only `is(flag, 1)`. Only the input digests differ, and the golden vectors are unchanged.
4. **CONFIRMED.** The corrected comment is right. ER checked the unreachable W values against the MS §3.3 and §4.3 tables.

## Still open

- The cross-entry relations advisory (record 685) and successor items (a)–(e) go to the human.
- test-engineer's reference update is order 692, now running.

## Next

code-reviewer reviews core follow-ups 675 and 686 together (order 694).
