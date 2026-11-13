# Record 840: entity-resolution-engineer 5A-ER-RB1RB3-D5 (order 837): COMPLETE. Both DRAFTs at D5

The orchestrator stored this report and condensed it here. The orchestrator itself verified the two D5 hashes and line counts, and confirmed that there is no tracked change under the policy directory. No code was written, no sbt was run and nothing was committed. Nothing was written outside the repository.

| File | D5 SHA-256 | Lines | D4 |
|---|---|---|---|
| `modules/entity-resolution/policy/exact-identifier-v2.md` | `25651139aa03b112b7099e9a7d0c6abc7983f0f00ffd37e46000996f4191b68d` | 594 | `2bb67f10…` |
| `modules/entity-resolution/policy/candidate-features-v3.md` | `533b52d9d3bf75c4e6d961a202dba2fd2196bf51f295b55806c41a44c9ee8616` | 563 | `b22f4e7f…` |

## Disposition of review 836

| Finding | Resolution in D5 |
|---|---|
| F1 | EI §8 item 4 now defines the v2 J03 cross-check over the step-1 DOI set `DS(w)`: the distinct v1-normalized DOIs from DBLP links, taken before any routing, which equals v1's DOI key set. The rule is `doi = Some(d)` ⇒ `DS(w) = {d}`, and two or more values ⇒ `doi = None`. A violation still fails the run with `DBLP_DOI_INCONSISTENT`. A v2 run therefore fails on exactly the records on which v1 fails. For a routed `d` the `doi` keys are `{}` and the routed value is observed or counted. For any other `d` the keys are exactly `{d}`. A check over v2 keys alone does not conform. New J03-level vectors XC1–XC12 (§11.6) are for hadoop-engineer at adoption. They are not core tests. |
| L1 | Settled as order 837 chose. The member selector (string `DOI` of a JSON-object member only) belongs to the future `crossref-slice-v2`. Core takes the selected strings. §9.6 has a test-level table: the core tests are RE1–RE4 and the string parts of RE5 and RE6. The member rows of RE5 and RE6, and the new RE7 (a non-object member), are slice-level. |
| I1 | The `...` exclusion is stated as this label's addition to J01's rule. Wording only. |
| I2 | An adoption note defines "origin namespace `doi`": a value recognized as a DOI at step 1 and routed by step 1a or 1b. |

## Counts and checks

- **EI:** 135 vectors in total. The 123 core vectors are unchanged (A 37, R 25, S 15, G 39, FP 7), and XC1–XC12 are new.
- **CF3:** 43 vectors (T 16, Q 6, C 7, M 7, RE 7). RE7 is new.
- **Changed IDs:** none, so order 838 is not affected.
- **Reversal check:** removing the D5 insertions in memory gives back exactly the D4 bytes of both files.
- **Accepted and frozen policies:** all hashes unchanged, and there is no tracked change under `modules/`.

**Next gate:** code-reviewer re-review of D5 (order 841). Human acceptance is a separate step and is not requested here.
