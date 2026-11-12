# Record 695: code-reviewer 5A-CR-CORE-2 (order 694): APPROVE

Stored by the orchestrator.

## Scope and hashes

- The review was read-only.
- The reviewer cannot hash files. After the review, the orchestrator confirmed that all six reviewed files match the order's pins: dd7bf3d9, 05974f4d, 3b34cee4, 85edf930, f04b6319, 3e015356.

## Verified correct

- **Closure of review 674.**
  - Finding 1 is closed. Each tier-1 clause has a boundary test that bites.
  - Finding 5 is closed: literal scores, and an independent W check on the MENTION lattice.
  - Finding 4 is accepted as closed through the constant-pool test. `read` is final in ValueCodec, so narrowing its visibility would break the contract. One gap remains (R2).
- **Check 3** matches MS §9 item 3 and the catalog. The check order is labels, then unsupported, then check 3. No adjudicator is called on refusal.
- **PairReviewQueueItem.** The WORK_WORK rule matches MS §8.
- **Tier-1 extraction.** It preserves MS §3.1 and §4.1.
- **Fixtures.** `withFlagPair` hides no case: every single-flag override is p(1).
- **Scala variants.** Every new construct is valid in both Scala 2.12 and 3.

## Findings (none blocks)

- **R1 (LOW, domain-engineer).** No test pins check 2 (UNSUPPORTED_FEATURE_SET) before check 3. Moving check 3 ahead of check 2 survives every test.
  - Recommended test: a v2-labelled candidate with p(0)/p(0) DOI flags under v2 inputs must give UNSUPPORTED_FEATURE_SET.
- **R2 (LOW, domain-engineer).** ModelOutputReadersSpec misses generic decode paths, for example `ResolutionWire.decodeLine(LlmAdjudicationOutput, …)`, and covers core main classes only.
  - Recommended: record the limit in the test's doc comment. Optionally, flag classes that hold both `LlmAdjudicationOutput$.MODULE$` and a generic decode entry point.
- **R3 (INFO, ER, to the human).** `PairReviewQueueItem.validate` checks features per entry only, not by the flag-pair rule. This goes with the cross-entry advisory in record 685.

## Disposition

R1 and R2 are queued as a small domain order after the hadoop build (order 696). R3 is added to the human decision list.
