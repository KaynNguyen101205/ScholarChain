# CR-2 code-reviewer verdict and correction to record 18 (orchestrator)

## CR-2 report (condensed by the orchestrator)

- **Verdict: APPROVE**, code only.
- **Scope:** BE-1, BE-2, SP-1, SP-2, TE-1 and TE-1a.
- **Method:** read-only (Read, Grep and Glob). The reviewer observed no build or test output.
- **Reviewer's condition:** the definition of done still needs an observed `sbt check` with exit 0, including TE-1a.

Verified in code:
- **CR-1 findings fixed:** B1, B2 (provenance on all 19 tables), B3 (FailClosedSpec), N1, N2 (FIXTURE), N4, N6 and N10. N10's test depends on timestamps.
- **Still open and honestly recorded:** N3 (partial), N9, N5, N7 and N8.
- **No regression from SP-2:**
  - Reason precedence and per-class counts are correct.
  - The new invariant is consistent with the exclusion rules.
  - readVerified's order is manifest, then parse, then missing files, then unlisted files, then digests.
  - `maxPathWalkSteps` is validated and recorded.
  - The InputIntegritySpec values were re-derived by hand, and the record 02/08/13 values are still asserted.
- **Semantics:** unchanged from CR-1. The reviewer spot-checked TE-1's hand calculations.
- **Distributed execution:**
  - The only production collect is the digest list.
  - readVerified's driver work is metadata only.
  - Both broadcast thresholds are -1, and the runtime bloom filter is off.
- **Test independence:** TE-1 uses only the module's session and fixture plumbing. Its oracle is hash-checked. No test is pending or ignored.
- **Boundaries:**
  - Each change is in its owner's paths.
  - No `modules/core` change; GraphExportReader unchanged.
  - No Phase 5 import; core212 only.
  - The build.sbt roots are Test only.
  - The .scalafmt.conf glob does not overlap and adds no rewrite.

### Non-blocking findings

| ID | Severity | Finding | Owner |
|---|---|---|---|
| F1 | MEDIUM-LOW | `readVerified`'s file filter skips names that start with `_`. Spark 3.5 still reads a `_`-prefixed name that contains `=`, so a forged `_x=1.snappy.parquet` could bypass verification. This comes from the reviewer's knowledge of Spark's source and was **not executed**. The reader also lists the directory twice, which leaves a time-of-check gap; the returned DataFrames are lazy; and the docstring overstates the guarantee. TE-1's independent verifier has the same blind spot. | spark-engineer; test-engineer for the verifier |
| F2 | LOW | Of the three choices pending human confirmation, only the integrity exclusion carries a "pending human confirmation" label in code and the manifest. NO_AUTHOR_MENTIONS and the reason precedence carry none. The summary sentence also omits CONFLICT, UNCOVERED and works with no mentions. | spark-engineer (code); orchestrator (record 18) |
| F3 | LOW, latent | A RESOLUTION mapping's evidenceClass is not checked. It is unreachable today: MAPPING_SOURCE_UNAVAILABLE. | spark-engineer |
| F4 | LOW | No feature test covers the new CLI limit flags or VERIFY_MANIFEST_MALFORMED. A malformed schema entry can throw instead of being refused. `partitionColumn` is unused. Table names are not checked against path segments. | spark-engineer |
| F5 | LOW | The readVerified spec in KnownGraphSpec depends on test order. | spark-engineer |
| F6 | LOW | No test or local run exercises AQE on, which is the production default. | spark-engineer |

## Correction to record 18 (author: orchestrator)

Record 18's "Pending human confirmation" section says that all three choices are labelled in the code and the manifest. **That is inaccurate.** As CR-2 F2 found, only the integrity-rejected exclusion is labelled "pending human confirmation", in `CollabModel.IncompleteWorkRuleDetail` and the comments. NO_AUTHOR_MENTIONS and the reason precedence are not labelled that way.

All three sit under the rule labelled fixture-only, `FX-COMPLETE-WORK-0`, so no output presents them as accepted policy. All three still need human confirmation.

## Routing decision

- F1–F6 are **not repaired in this pass**. The reviewed state stays fixed while the full `sbt check` runs.
- F1–F6 are recorded as the proposed next repair order, SP-3: F1, F2 and F4 first, then F3, F5 and F6. TE-2 covers F1 in TE-1's verifier.
- Before any Phase 7 consumer relies on `readVerified`, F1 must be repaired and actually executed against Spark's file filter.
