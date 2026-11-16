# Record 19: code-reviewer CR-G4-3 on the SP-G4-3 iteration-statistics repair (stored by the orchestrator)

**Verdict: APPROVE.** No blocking findings: 2 LOW and 2 INFO.
- The reviewer is read-only and ran no commands.
- It did not read the implementer's report before reaching its verdict.

**Pin check by the orchestrator.** `16-g4-refrozen-files.sha256`: 21/21 OK at storage.

## Verified (reviewer's statements)

- **Root cause.** `IterationState.apply` (GraphAlgorithms.scala:36-41, 53-69) rebuilds each checkpointed frame as a `LogicalRDD` with `originStats=None`. The size estimate is therefore bounded per iteration. Every iterative user goes through it:
  - components :117
  - coreness :183
  - label propagation :281
  - BFS :416 and :422
  - path walk :466

  The other checkpoints run once each and cannot compound.
- **Results unchanged.**
  - The fix reuses the same RDD, the same attributes and expression IDs, and the same partitioning, ordering, constraints and streaming flag.
  - Join selection cannot change: broadcast is -1, the bloom filter is off, and `preferSortMergeJoin` is not overridden.
  - `content-compare.txt`: identical rows in identical order before and after, 47/47, 48/48 and 46/46 files.
  - `manifest-compare.txt`: 0 differing algorithm or shuffle fields.
- **Nothing hidden.** No exception is swallowed and no iteration cap is lowered.
- **No new actions.** No action or broadcast is added. AqeOnSpec passed in gate 40.
- **Internal API.** It is contained in one function, pinned to Spark 3.5.8, and fails closed.
- **Regression evidence.** The tests fail before the fix and pass after it (logs 30, 31, 32, 40). Expected values come from independent replays.

## Findings

1. **LOW: the label-propagation deep test detects the unfixed bug only through an OutOfMemoryError that depends on heap size.**
   - The run does not converge, so the test checks only reproducibility and the communityId rule.
   - Suggested: add a bit-length bound on the LPA plan estimate.
   - Owner: spark-engineer.
2. **LOW/INFO: deep iteration is not covered with AQE on.** The test suites use AQE off. The real B2 rerun will be the first deep run with AQE on, and SP-G4-2 attempt 2 must record this.
3. **INFO: the byte-identity measurement is credible, but the cause of the raw Parquet byte variance was not diagnosed.**
   - Same-code runs vary in 45/47 core files, against 41/47 for pre against post.
   - `compare-content.scala` compares `Row.toString`, so it is blind to NaN payload bits. The risk is low for these schemas.
   - The decision is the owner's (record 16).
4. **INFO:** gate 40 checked scalafmt on "1 Scala sources" because of the incremental cache. A cold-cache check would make the evidence stronger.

## Orchestrator disposition

- No repair before the cohort runs, because no finding blocks them.
- Finding 2 goes into the SP-G4-2 attempt 2 order.
- Findings 1, 3 and 4 are carried to the package. Finding 3's caveat is added to the owner's byte-identity decision.
