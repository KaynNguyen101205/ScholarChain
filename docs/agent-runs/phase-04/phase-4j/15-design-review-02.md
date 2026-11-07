# 4J-A design review 02 (code-reviewer, work order 4J-A-DESIGN-REREVIEW): REQUEST_CHANGES; stored by the orchestrator

**Target:** `14-design-addendum-1.md`, read with `12`, `13`, `11`, `10`, `00` and the plan.

**Reviewer's report contract:**
- STATUS: COMPLETE;
- FILES CREATED: none, FILES MODIFIED: none;
- no command run;
- no forbidden path read.

## Closure of review 01

| Status | Findings |
|---|---|
| **CLOSED** | F1-F5, F7-F10, F12-F15 |
| **PARTIAL** | F6 (see N2), F11 (see N5) |

**Verified by the reviewer:**
- **B-2.1 sums:** 32/43/239, with 17/17/12/4 partitions.
- **F3:** the tracked S2 outcome, and `JobReport.counter` defaulting to 0 (`PipelineDriver.scala:199-200`).
- **F5:** seed fixture lines 5 and 15.
- **F7:** the tracked J07 output holds `._SUCCESS.crc` and `.part-r-00000.crc`, which `PublicationGate.scala:179` skips.
- **Layer 4:** coherent with `run-completion-v1`, because `pairBudget = emittedPairs = budget` (`PipelineDriver.scala:836-840, :862-868`).
- **B-2.3:** most cases are reachable as written.

## New findings (as reported)

| # | Severity | Finding |
|---|---|---|
| N1 | MEDIUM | **"Tampered export manifest", masked-digest sub-case.** `openGraphExport`'s frozen requirements do no recount and no digest recomputation, and Spark computes no masked digest. So `EXPORT_COUNT_MISMATCH`, `EXPORT_FILE_MISMATCH`, `COUNT_MISMATCH` and `FILE_DIGEST_MISMATCH` are unreachable for a digest-only rewrite with the outcome rewritten too. **The residual "Spark's trust anchor is the manifest itself" is missing from H-C** |
| N2 | MEDIUM | **"Nothing is written under the J09 run root" is untrue for the runner pattern.** `LocalRunSupervisor.scala:192-198` and `LocalPipelineRunner.scala:221-223` create `<runDir>/jvm-tmp` before the child JVM starts (`JOBS.md:185-187`) |
| N3 | LOW | **B-8 step 5 misstates the gate order.** The unchanged opener's outcome rule (`OUTCOME_NOT_SUCCEEDED`) runs after J01's `openJob` and digest check, before §2.2's J07 and J08 `openJob` and the chain check (`PublicationGate.scala:910-926`) |
| N4 | LOW-MEDIUM | **Layer 4 is not pinned to step 10.** The step-7 identities are only examples. `run-outcome-v1` also has top-level `teams` and `pairBudget` (`PipelineDriver.scala:1045-1048`). Steps 7 and 10 share the code `UPSTREAM_COUNT_MISMATCH`, so the test could pass without exercising the re-derivation |
| N5 | LOW | **B-11's deny-list is incomplete:** `collectAsync`, `takeAsync`, `isEmpty`, `max`, `min`, `sum`, `mean`, `stats`, `histogram`, `countApprox*`, `zipWithIndex` and `sortBy` sampling are missing. With the read API pinned, an allow-list on "`count at`" is feasible and stronger. `maxResultSize=1m` does nothing at fixture scale |
| N6 | LOW | **The codes for an absent manifest differ:** Spark's `MANIFEST_MISSING` against `openGraphExport`'s `NOT_PUBLISHED`, at the `afterJob` and `beforeStage` seams |
| N7 | LOW | **The "same ORCID on two works" seed-fixture case is assigned to no test.** The tool does not list the seed fixture as an input |
| N8 | LOW | **B-6 widens the window between the occupancy check and directory creation** to the whole pre-scan. It should require a first write that fails if the directory exists, and list the window in H-C |
| N9 | LOW | **The outer outcome of the step-9 codes before creation** (REFUSED or FAILED) is unstated |
| N10 | LOW (wording) | (a) B-1 has 4J-C hash `fixture-provenance.json`, which is written only in 4J-D. (b) "X or Y" expectations are unresolved: the non-DBLP upstream and the tampered manifest. (c) "Occupied" has no typed code. (d) Mixed snapshots (c): editing a `works` or `teams` row trips `CHAIN_MISMATCH` first, so use a `pairs` row. (e) Mixed snapshots (a) depends on where J09's snapshot comes from. (f) The relative-path case depends on absolutization (`IdentifierPipeline.scala:537`) |

## On the human decisions

- **H-A and H-B** are accurate.
- **H-C** is incomplete: N1 and N8.
- **"Criterion 6 met literally"** is overstated: N2.
- **B-6's reversal complies with the approved criterion 6.** It is not a new human decision.
- **Nothing else reserved to the human is decided silently.**

**Readiness:** not ready until N1 and N2 are resolved. N3 to N10 should be resolved too. No design change beyond `openGraphExport`'s check list is needed.

**Dispositions:** `16-design-addendum-2.md`.
