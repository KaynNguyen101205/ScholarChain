# SP-G4-3 report (spark-engineer): iteration-statistics repair

STATUS: COMPLETE
OWNER: spark-engineer
WORK ORDER: SP-G4-3, docs/agent-runs/phase-06/integration-02/15-sp-g4-iteration-repair-order.txt (orchestrator record 15; defect from record 14, log logs/sp-g4-2-attempt1/30-b2-graph-1.log)
SCALA BOUNDARY: sbt project `sparkAnalytics`, Scala 2.12, depends on `core212` only. Only modules/spark/** was edited. `checkScalaBoundary` was run in the gate.

## 1. Root cause (confirmed)

- Spark 3.5.8 `Dataset.checkpoint` / `localCheckpoint` build the new leaf with `LogicalRDD.fromDataset`, which copies the cut plan's size estimate into the leaf (`rewriteStatsAndConstraints`). A checkpoint therefore cuts the lineage but NOT the estimate.
- Without row counts (`SizeInBytesOnlyStatsPlanVisitor`), Spark 3.5 estimates an inner or outer equi-join as follows (confirmed from the 3.5.8 bytecode of `visitJoin`):
  - if one side's `distinctKeys` covers the join keys, the estimate is the other side's size;
  - otherwise it is the PRODUCT of both sides' sizes.
- Coreness computes `next = current LEFT JOIN peel` each round. `peel` is a filtered projection of `current` with no distinct keys. So the carried estimate is roughly squared every round, its bit length doubling.
- Near 2^31 bits, `BigInteger.multiply` throws "BigInteger would overflow supported range" inside the next checkpoint. Before that, the multiplications of near-gigabit integers are slow and memory-heavy.
- Reproduced on synthetic data, unfixed bytes (log 30):
  - coreness on a 40-round graph throws exactly the B2 `ArithmeticException`;
  - a direct `IterationState` probe shows the estimate at 79 bits by iteration 3 (log 32).

### Other `IterationState` users, checked on the unfixed bytes

| Algorithm | Join shape per iteration | Compounds? | Observed unfixed |
|---|---|---|---|
| coreness | `current LEFT JOIN peel`, where peel derives from current with no distinct keys | yes, about squared per round | `ArithmeticException: BigInteger would overflow supported range` (logs 30, 32) |
| label propagation | `labels LEFT JOIN ... LEFT JOIN currentScore`, where currentScore = `votes JOIN labels` and the join keys are not covered by distinct keys | yes, faster than coreness | suite ABORTED with `OutOfMemoryError: Java heap space` inside `SizeInBytesOnlyStatsPlanVisitor` (logs 30, 32). The production default of 50 updates was reached on the test chain. |
| components | `labels LEFT JOIN neighbourMin`, where neighbourMin is an aggregate keyed by (window, id) | no: distinct keys make the estimate equal to `labels` | 40-iteration test PASSED unfixed (logs 30, 32) |
| shortest paths | frontier JOIN fixed adjacency, anti join, union; walk JOIN parents | linear growth only (bits add, not double) | not reached unfixed, because the suite aborted earlier. It passes fixed. |

- On B2, coreness failed first. LPA (default 50 updates) would plausibly have failed next. That is an inference: LPA was not run on B2.
- Other `checkpoint` / `localCheckpoint` call sites were checked: `CollabGraph.persist` / `checkpointed`, `shortestPaths.classified`, `CollabOutputs` readback, and `CollabEdgeEvidenceVerifier`. All are non-iterative, with a fixed number of stages per run. Their estimates are bounded by the code's fixed plan depth and do not compound with data size, so they were left unchanged.

## 2. Fix

File: modules/spark/src/main/scala/scholarchain/spark/collab/GraphAlgorithms.scala (`IterationState` only; no algorithm body changed).

- `IterationState.apply` still takes the same reliable or local checkpoint on the same interval.
- It then returns `IterationState.withoutCarriedStatistics(cut)`. That builds a new `LogicalRDD` with these parts taken from the checkpoint leaf:
  - the same output attributes;
  - the same checkpointed RDD;
  - the same `outputPartitioning`, `outputOrdering` and `isStreaming`;
  - the same `constraints`;
  - `originStats = None`.
- It wraps that leaf as `new Dataset[Row](session, leaf, Encoders.row(schema))`.
- The leaf's estimate is therefore Spark's default for an RDD of unknown size (`spark.sql.defaultSizeInBytes`, Long.MaxValue). Each iteration's estimate is bounded by its own fixed plan shape.
- A checkpoint that does not yield a `LogicalRDD` leaf throws `IllegalStateException` (fail closed).
- No exception is caught, no iteration cap was changed, and no algorithm result, tie-break or determinism rule changed.

Load-bearing code:

```scala
val fresh = LogicalRDD(leaf.output, leaf.rdd, leaf.outputPartitioning, leaf.outputOrdering,
  leaf.isStreaming)(session, None, Some(leaf.constraints))
new Dataset[Row](session, fresh, Encoders.row(fresh.schema))
```

Plan and performance consequence:
- Estimates choose only the join strategy here. The graph session sets both broadcast thresholds to -1 and the bloom filter off, and `spark.sql.join.preferSortMergeJoin` keeps its default (true). Every equi-join is therefore a sort-merge join under either estimate.
- Partitioning and ordering are kept, so exchanges are unchanged. Evidence: `shuffleEvidence` and all `algorithms` manifest fields are identical pre vs post on core, w7 and S2 (section 4).
- The deep algorithms no longer spend time on gigabit BigInteger arithmetic. The synthetic spec takes 117 s fixed versus about 18 min unfixed before aborting.
- No collect and no broadcast were added. The fix runs no Spark action.

Limit: `LogicalRDD` and the `Dataset(SparkSession, LogicalPlan, Encoder)` constructor are Spark internal / developer APIs, used at the pinned 3.5.8. A Spark upgrade must re-run DeepIterationSpec. Its first test asserts the leaf type, RDD checkpoint kind, partitioning, ordering, constraints and the reset estimate.

## 3. Regression evidence

New spec: modules/spark/src/test/scala/scholarchain/spark/collab/DeepIterationSpec.scala (SYNTHETIC graphs only). Six tests:

| Test | Graph and depth | Unfixed (log 30 / mutation log 32) | Fixed (log 31 on an earlier spec draft; final bytes in gate log 40) |
|---|---|---|---|
| T1 IterationState returns checkpointed rows with no inherited estimate (local and reliable branches; partitioning, ordering, constraints, checkpoint kind, rows) | 50 rows | FAILED: "Expected 9223372036854775807, but got 2800" | PASS |
| T2 40 self-join iterations keep the estimate bounded and values exact (`cur LEFT JOIN filtered projection of cur`) | 30 rows x 40 iterations | log 30: an earlier draft with an aggregate side PASSED (distinct keys, see section 1), so it was rewritten to the coreness shape. Log 32: FAILED, "iteration 3: estimate has 79 bits" (limit 63) | PASS |
| T3 coreness | 64-node path + 8-clique, 40 rounds (in-test replay), exact coreness 1 / 7 | FAILED: `java.lang.ArithmeticException: BigInteger would overflow supported range` | PASS, 40 rounds |
| T4 components | 40-node path + 3-node path, 40 iterations, componentIds q000 / r000 | PASSED (not affected) | PASS |
| T5 label propagation | weighted chain of 24 (w = i + 1), LpaParams(0, 50) | suite ABORTED: `OutOfMemoryError: Java heap space` in the stats visitor | PASS: updates 50, converged false, identical on a second run, communityId = smallest member |
| T6 shortest paths | 33-node path, 32 BFS layers, 32 walk steps, exact path both ways plus a 0-hop query | not reached (suite aborted) | PASS |

Mutation check:
- GraphAlgorithms.scala was restored to HEAD bytes (c71c0fbb...1f1c) and DeepIterationSpec was run (log 32): EXIT 1, with 3 failed, 1 succeeded and the suite aborted (T1, T2 and T3 failed; T4 passed; T5 aborted with OOM).
- The fixed file was then restored from the saved copy. `sha256sum -c sp-g4-3/mutation-pre.sha256` gave 3/3 OK.
- Fixed run (log 31): EXIT 0, 6/6 succeeded.

## 4. Byte-identity statement

Expected outputs:
- Algorithm results cannot change. The rows, the RDD, the partitioning and the ordering of every iteration frame are those of the checkpoint itself, and only the logical size estimate differs.
- That estimate has no influence on the physical plan under the graph session's settings (no broadcast, no bloom filter, sort-merge preferred).

Evidence on tracked fixtures (no real cohort), using `sp-g4-3/fixture-runs.sh`:
- Runs: known graph `core` and `w7` (SYNTHETIC) and S2 (SYNTHETIC fixture mapping). They used fixed graph run IDs, with the fix reverted (`pre`, log 33) and restored (`post`, log 34, and `post2`, log 35). All 9 runs ended COMPLETE with exit 0.
- Parquet rows, compared per part file by reading each file in order (log 36-content-compare-3.log; result file /home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/sp-g4-3/content-compare.txt). Trees compared: core 134 files (47 parquet), w7 136 files (48 parquet), S2 130 files (46 parquet) per run:
  - pre vs post: core 47/47, w7 48/48 and S2 46/46 files have identical rows in identical order;
  - post vs post2: the same.
- Manifest (/home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/sp-g4-3/manifest-compare.txt; leaf fields compared: core 1725, w7 1728, S2 1647), pre vs post:
  - The only differing fields are file paths (write UUIDs), file sha256s, checkpointDir, runDirectory, spark.app.id, spark.app.startTime and spark.driver.port.
  - The same categories differ post vs post2.
  - Every algorithms / shuffleEvidence field is identical (39, 39 and 38 fields).
- Raw parquet bytes differ run to run EVEN WITH IDENTICAL CODE: post vs post2 differ in 45 of 47 core parquet files, by a few swapped adjacent bytes per file (location inside the parquet structure not determined). So whole-run byte identity was never a property of these runs, before or after this repair.
- Statement:
  - No output ROW, row order, count, algorithm iteration count, invariant or shuffle count changed.
  - Raw file bytes, file names and the manifest's digests and session fields change on every run, independent of this repair.
  - The existing fixture suites (KnownGraphSpec, S2EndToEndSpec, CommunityReproducibilitySpec, Te1*, G4, FX) are unchanged and are in the gate below.

## 5. Gate

Command (log modules/spark/target/phase06-int/g4/logs/37-gate-1.log):

```
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 checkScalaBoundary "sparkAnalytics/Test/compile" "sparkAnalytics/testOnly scholarchain.spark.collab.* scholarchain.spark.Resolution* scholarchain.spark.adversarial.g1.* scholarchain.spark.adversarial.g4.* scholarchain.adversarial.spark.collab.*" "sparkAnalytics/scalafmtCheckAll"
```

Gate runs, in order:

| Log | sha256 | Result |
|---|---|---|
| 37-gate-1.log | 13705fab93e09a46e69351b84fcbb28cca104193808f86eb7f40a4608bc0cd7e | EXIT 1. Tests: 32 suites, succeeded 470, failed 0, canceled 3. scalafmtCheckAll FAILED: DeepIterationSpec.scala not formatted (my scripted comment edits had bypassed the formatter). |
| 38-fmt-1.log | 67e674046a4c439e17e9ccae6e33c9c17c5e7f89a69bdaf98b454c4d95d18d6b | `sparkAnalytics/Test/scalafmtOnly` on DeepIterationSpec.scala: EXIT 0. The only change was a re-wrap of four doc-comment lines. |
| 39-gate-2.log | f70eae5d09041ea607d8fc718f9502246abd61bf6c5d2fabb748b4c1c1451309 | INTERRUPTED by a workstation restart: no summary, no EXIT line. It does not count. |
| 40-gate-3-teoNZT.log | d4b4696033bec8e6550afade24da4eeb62afb98d752d427b0b99ac426c820918 | EXIT 0. checkScalaBoundary "9 projects, 27 classpaths, clean"; Suites completed 32, aborted 0; Tests succeeded 470, failed 0, canceled 3, ignored 0; scalafmt check passed. |

- Gate 40 is the gate of record.
- I did not observe gate 40 being launched. The orchestrator reports it as this order's gate, run after the restart, and reports that no source changed after it started. Its log does not record the command line.
- What I did verify myself, after the restart:
  - the log's sha256;
  - its boundary, suite, test, scalafmt and EXIT lines;
  - the source hashes below, which equal the re-frozen pins.
- Gate 37 had 470 succeeded, which is the previous gate's 464 plus the 6 new DeepIterationSpec tests. The 3 cancellations are the same as before (7a, 7b, and the Run A/Run B contract).

## 6. Report-contract fields

FILES CREATED:
- modules/spark/src/test/scala/scholarchain/spark/collab/DeepIterationSpec.scala (sha256 eafc645ed6ce151158c0808c2697465057fc6cf9650d7d522fe0680b7cab50b4; the mutation run (log 32) used the pre-format draft 0da16e9d...2ea7, which differs only in comments)
- git-ignored evidence under modules/spark/target/phase06-int/g4/:
  - this report;
  - logs 30-40;
  - sp-g4-3/{fixture-runs.sh, compare-content.scala, GraphAlgorithms.fixed.scala, mutation-pre.sha256, content-compare.txt, manifest-compare.txt}, plus pre/, post/ and post2/ fixture outputs.

FILES MODIFIED:
- modules/spark/src/main/scala/scholarchain/spark/collab/GraphAlgorithms.scala: sha256 before c71c0fbb93fdc56f67dd8b0c3d0b242c20fafb608060635afda2fe92c3881f1c (HEAD), after 0739d8b50541eab9acccb7bb226811d2abe34729264949f4aea41c120c423fc5 (equal to the orchestrator's re-frozen pin, 16-g4-refrozen-files.sha256 line 6; DeepIterationSpec is line 14; `sha256sum -c` gave 21/21 OK).

COMMANDS RUN (exit codes observed):

| Log | Command | Exit | Result |
|---|---|---|---|
| 30 | sbt `sparkAnalytics/Test/compile` and `testOnly ...DeepIterationSpec`, unfixed | 1 | expected failure |
| 31 | the same, fixed | 0 | 6/6 |
| 32 | `testOnly ...DeepIterationSpec`, fix reverted (mutation) | 1 | expected failure |
| 33 | fixture-runs.sh pre | 0 | 3 runs COMPLETE |
| 34 | fixture-runs.sh post | 0 | 3 runs COMPLETE |
| 35 | fixture-runs.sh post2 | 0 | 3 runs COMPLETE |
| 36-1 | console comparison | 0 | stdin script not executed |
| 36-2 | console comparison | 0 | Spark failed: no add-opens in the sbt JVM |
| 36-3 | console comparison with -J--add-opens | 0 | comparison printed |
| 37 | gate | 1 | tests pass; scalafmt failed |
| 38 | scalafmtOnly | 0 | spec formatted |
| 39 | gate | none | interrupted by restart |
| 40 | gate | 0 | gate of record; see section 5 |

Supporting commands (no sbt):
- python3 -I manifest comparison;
- `sha256sum -c` on the pins;
- `git status`, `git diff --cached`;
- javap on the Spark 3.5.8 jars.

TEST RESULTS: 
- Gate 40: 470 succeeded, 0 failed, 3 canceled (32 suites).
- DeepIterationSpec:
  - fixed: 6/6 pass (log 31, and inside gates 37 and 40);
  - unfixed (logs 30 and 32): T1, T2 and T3 fail, T4 passes, T5 aborts the suite with OOM, T6 is not reached.

VALIDATION RESULTS:
- Frozen pins 11-g4-frozen-files.sha256: 19/19 OK after (GraphAlgorithms.scala was not in that set). Re-frozen pins 16-g4-refrozen-files.sha256: 21/21 OK.
- integration-01/commit.txt: 512d87f5...a1d4, unchanged.
- HEAD b8d56b0, index empty.
- No tests/** or docs/** edit.
- Output invariants: every fixture run passed with status COMPLETE.

ASSUMPTIONS:
- "Byte-for-byte" is read as identical output rows and row order, plus identical non-run-specific manifest fields, because raw parquet bytes vary run to run with identical code (shown above).
- The fixture local runs (known graph, S2) are not "real cohort runs".

RISKS:
- Uses Spark internal / developer APIs (`LogicalRDD`, the `Dataset` constructor) at 3.5.8. A Spark upgrade must re-run DeepIterationSpec, whose test T1 pins the needed behavior.
- If a future session enables broadcast or sets `preferSortMergeJoin=false`, the reset estimate (Long.MaxValue) would steer join selection away from broadcast or shuffle-hash. Results would be unchanged, but plans could differ.
- LPA on the T5 chain reports converged=false at the default 50 updates. That is recorded behavior of the unchanged algorithm, not a regression.
- Non-iterative checkpoints still carry estimates. They are bounded by fixed code depth, not by data size.

MANUAL ACTION REQUIRED:
- The orchestrator re-freezes the delta, which now includes GraphAlgorithms.scala and DeepIterationSpec.scala.
- Then CR and TE review.
- Then SP-G4-2 reruns both cohorts (B2 and 4e) on the repaired bytes.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer review of the repair, re-freeze, TE, then the SP-G4-2 cohort rerun.
