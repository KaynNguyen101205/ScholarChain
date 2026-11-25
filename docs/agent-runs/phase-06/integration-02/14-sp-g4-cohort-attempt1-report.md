# SP-G4-2 report (spark-engineer): real cohort graph runs and exhaustive R4, B2 and 4e

STATUS: FAILED. The B2 graph run exposed a defect. Following the order ("if a run exposes a defect, stop, preserve all outputs and logs, and report it"), I stopped there. The B2 graph build exited 1 with an uncaught `java.lang.ArithmeticException: BigInteger would overflow supported range`, thrown inside Spark's plan-statistics estimation during a `localCheckpoint` in `GraphAlgorithms.coreness`. No graph run was materialized, so R4 was not run for B2. The 4e cohort was not started. No source was edited. The inputs and pins are unchanged before and after.

OWNER: spark-engineer
WORK ORDER: SP-G4-2 (docs/agent-runs/phase-06/integration-02/12-freeze-and-cohort-order.txt; owner authority record 00 sections 4-6; inputs record 01; commands from record 03 section 12 and record 10)
SCALA BOUNDARY: sbt project `sparkAnalytics`, Scala 2.12, `core212` only. Nothing was compiled differently and nothing was edited.

## 1. Baseline

| Item | Observed |
|---|---|
| Worktree / branch | /home/namkhanh/ScholarChain-phase06-integration, phase-06-integration-local |
| HEAD | b8d56b0521e9d3559d5b7f8623dd1fe67e3408d4 (before and after) |
| Index | 0 staged paths (before and after) |
| `git status --porcelain` | 18 entries (8 M, 10 ??), the same as the session start snapshot |
| Pin file 11-g4-frozen-files.sha256 | sha256 8db93a46fd669fe784f8eeb4c0f42bac49b12269d1ca567f7c6b8dfd72954b6d (matches record 12) |
| Frozen diff 11-g4-frozen.diff | sha256 ef9cbccfb99c5dbe682ce58521056099bd800ced730d2f9e0d021e86202a9c16 (matches ef9cbccf...9c16) |
| `sha256sum -c 11-g4-frozen-files.sha256` BEFORE | 19/19 OK, exit 0 |
| `sha256sum -c 11-g4-frozen-files.sha256` AFTER | 19/19 OK |
| integration-01/commit.txt | 512d87f5e8b01599af9e24d956087aa7825b82ca0f7c03fc4fb06a8ddabae1d4 before and after (untouched) |
| Concurrent sbt/java at start | none |

## 2. Pre-run input checks (step 1), before and after

Script: `modules/spark/target/phase06-int/g4/sp-g4-2/fingerprint.sh`. It records the sorted `sha256sum` of every file (including `.crc` and `_SUCCESS`) per directory, and the tree fingerprint is the sha256 of that list. Outputs: `sp-g4-2/pre/` and `sp-g4-2/post/`. Every per-file list is byte-identical pre vs post (`cmp`), and so is `summary.txt`.

| Input | Expected (record 01) | Observed pre | Observed post |
|---|---|---|---|
| B2 J11 completion SHA-256 | b59349f3d2ef5ad8f280cecc4aba7ce32743e7cd3cc4b9fb3834bffcb6de9640 | equal | equal |
| 4e J11 completion SHA-256 | 3a1c6feee2aba6cc300e1ec92257d60c9206e91157d4d0a84dd8be094de0a601 | equal | equal |
| B2 J09 graph-export-manifest | 7878b4e7c6506bf8f2729ecdd9aad1f11196f2a4483f5cb73562df6bc7332534 | equal | equal |
| 4e J09 graph-export-manifest | 1153418fbaf95b0b1de8d94b7b2abd23054c21c91951a6a597fda3e1f3bc9256 | equal | equal |

| Tree | Files | Fingerprint (pre = post) |
|---|---|---|
| B2 J11 run dir | 30 | 9c1287c7d8b7051b5b46c9f49bfce65a38fce8184dca9cf2e0beffcbbf3c9eeb |
| 4e J11 run dir | 26 | 17566fd3f3703e251526b59323c2b3c1c47883b4d2eddc328c5a89ef4bcb92d4 |
| B2 J09 export dir | 426 | 78575ca2ea6cc0c923eb41c4ed26bbe540bb5930b6c9f7dc5a0dae25e55d0176 |
| 4e J09 export dir | 74 | 9ebf8e3f2fc1b285571e6cf1998653fb9a6dc255520c86ce8ef032b168e294a3 |

Directories are as listed in record 01; the J11 dirs are in the main checkout and the J09 dirs in this worktree. J09 was not regenerated.

## 3. Lineage IDs per role (bound inputs; the graph run was not materialized)

| Role | B2 | 4e |
|---|---|---|
| Graph producer run (planned, fresh) | run-6a400000000000000000000000000b21 (NOT materialized) | run-6a4000000000000000000000000004e1 (NOT started) |
| J09 export run | run-6e09000000000000000000000000b201, manifest 7878b4e7...2534 | run-6e090000000000000000000000004e01, manifest 1153418f...9256 |
| DBLP_EXTRACT run / snapshot | run-5ab20000000000000000000000000d01 / 2026-10-03 | run-4e000000000000000000000000000d01 / 2026-10-03 |
| J11 resolution run / composite snapshot | run-5a72800000000000000000000000b2c0 / 2026-10-03__openalex-venue-year-2026-11-11 | run-5a728000000000000000000000004ec0 / 2026-10-03__api-pilot-2026-11-02 |
| Policy | G4-RESOLVED-PAIRS-v0 | G4-RESOLVED-PAIRS-v0 |

## 4. Graph run (step 2): B2, FAILED

Command (log `modules/spark/target/phase06-int/g4/sp-g4-2/logs/30-b2-graph-1.log`, sha256 fe5a417921a63b2e1c728bb5bb8f0cbb8b0952f62e39233d736c1d2bf5ba78c0):

```
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --export /home/namkhanh/ScholarChain-phase06-integration/modules/hadoop/target/phase06-int/j09/b2/runs/snapshot=2026-10-03/run=run-6e09000000000000000000000000b201/GraphCandidateExportJob/output --mapping-kind resolution --resolution-run /home/namkhanh/ScholarChain/modules/hadoop/target/5a/real-728/b2/j11/runs/snapshot=2026-10-03__openalex-venue-year-2026-11-11/run=run-5a72800000000000000000000000b2c0 --resolution-run-id run-5a72800000000000000000000000b2c0 --resolution-snapshot 2026-10-03__openalex-venue-year-2026-11-11 --windows 1973-2025 --incomplete-work-policy G4-RESOLVED-PAIRS-v0 --graph-run-id run-6a400000000000000000000000000b21 --checkpoint-dir /home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/b2/checkpoint --out /home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/b2/graph"
```

- `--authorize-fixture-rule-on-real-input` was NOT passed. Before the run, `g4/b2` did not exist.
- Result: **EXIT=1**. sbt reported "nonzero exit code returned from runner: 1", Total time 907 s, started 2026-11-15T06:26:18Z, ended 06:41:34Z (UTC).
- Exit 1 here is an UNCAUGHT EXCEPTION, not the runner's "written but not COMPLETE" outcome, which shares that code. The evidence: no `CollabGraphLocalRun:` status line, no `--out` directory, and a stack trace in the log.
- Preserved: `modules/spark/target/phase06-int/g4/b2/checkpoint/` (174 files, 2.5 MB; reliable checkpoints written before the failure). There is no `b2/graph` directory and no partial output. Nothing was deleted.

### Defect

```
Exception in thread "main" java.lang.ArithmeticException: BigInteger would overflow supported range
  at java.math.BigInteger.multiply
  at scala.collection.TraversableOnce.product
  at o.a.s.sql.catalyst.plans.logical.statsEstimation.SizeInBytesOnlyStatsPlanVisitor$.default(SizeInBytesOnlyStatsPlanVisitor.scala:58)
  at ...SizeInBytesOnlyStatsPlanVisitor$.visitJoin(:124)
  ... (nested visitProject / visitJoin)
  at o.a.s.sql.execution.LogicalRDD$.rewriteStatsAndConstraints(ExistingRDD.scala:223)
  at o.a.s.sql.execution.LogicalRDD$.fromDataset(ExistingRDD.scala:186)
  at o.a.s.sql.Dataset.localCheckpoint(Dataset.scala:714)
  at scholarchain.spark.collab.IterationState.apply(GraphAlgorithms.scala:18)
  at scholarchain.spark.collab.GraphAlgorithms$.coreness(GraphAlgorithms.scala:135)
  at scholarchain.spark.collab.CollabGraph$Builder.run(CollabGraph.scala:1135)
  at scholarchain.spark.collab.CollabGraph$.build(CollabGraph.scala:314)
  at scholarchain.spark.collab.CollabGraphJob$.run(CollabGraphJob.scala:342)
```

- **Location.** The failure is in `GraphAlgorithms.coreness`, through `IterationState.apply` (modules/spark/src/main/scala/scholarchain/spark/collab/GraphAlgorithms.scala, lines 18 and 135).
- **Provenance.** That file is committed code from 49a5297 (SP-7 local graph analytics) and is unmodified (`git status` clean for it). It is NOT part of the frozen 19-file G4 delta.
- **Policy and delta.** The failure is policy-agnostic analytics code reached after the G4 build stages. The delta is not implicated by this trace.
- **Spark version.** 3.5.8 (project/versions.properties).

**Diagnosis.** This is an inference from the stack trace and the code, not separately proven.
- `Dataset.localCheckpoint` and `checkpoint` call `LogicalRDD.rewriteStatsAndConstraints`. That copies the size estimate of the PRE-checkpoint logical plan into the new LogicalRDD. Cutting the lineage therefore does not reset the estimate.
- Each coreness round builds `next = current LEFT JOIN peel`, where `peel = rem LEFT JOIN degree` and `rem` and `degree` both derive from `current`.
- Without row-count statistics, `SizeInBytesOnlyStatsPlanVisitor.default` estimates a join as the PRODUCT of its children's sizes. So each round's estimate is at least the square of the previous one: its bit length roughly doubles per round.
- After a few dozen rounds, the product exceeds BigInteger's supported range (about 2^31 bits) and throws.
- The planner did not reach any data-dependent execution for this; only the estimate overflowed.

**Why B2 triggers it and the earlier tests did not.** I wrote a read-only replay of the same peeling loop over the G4 kept edges, hand-derived from the raw inputs (`sp-g4-2/peel-sim.py`, outputs `peel-sim-b2.txt` and `peel-sim-4e.txt`):
- B2 has 113 nodes and 280 edges. Its largest resolved team is 19 ACCEPTED researchers on one work, a 19-clique. Coreness peeling needs **26 rounds** (max coreness 18, with idle k-raising rounds), consistent with doubling bit lengths reaching about 2^31.
- 4e has 12 nodes, 14 edges and needs 8 rounds. The fixtures and S2 (72 edges) need few rounds, which explains why the 464-test gate passed.
- I did not determine the exact round at which the overflow occurred.

**Not done, per the order.** No code change. 4e was not run after the defect. Whether 4e would complete is therefore unobserved, though its 8 rounds suggest it would not overflow.

**Repair options, for the orchestrator to order, not applied:**
1. Truncate the size statistics at each iteration. For example, rebuild the iteration state from its RDD and schema (`spark.createDataFrame(df.rdd, df.schema)` after the checkpoint) so the LogicalRDD gets default stats. Or materialize through a checkpoint whose stats come from the data, not the plan.
2. Cap or neutralize the estimate, for example by giving the planner row counts.
3. Restructure coreness so `next` does not self-join derivatives of `current`.

Any repair changes graph bytes. It needs a regression test with a deep-peeling graph, for example a 19-clique needing at least 26 rounds, then re-freeze, CR and TE, then a rerun of both cohorts.

## 5. R4 (step 3)

- **B2:** NOT RUN. There is no materialized graph run to verify. No R4 PASS, FAIL or coverage is claimed.
- **4e:** NOT RUN (cohort not started).
- R4 coverage: 0 cohorts verified. No edge was verified, and no zero-edge status applies, because no graph exists.

## 6. Counts (step 4). INDEPENDENT HAND DERIVATION ONLY, not graph output

No manifest or table was materialized, so none of the counts the order requires can come from graph outputs. The figures below come from a read-only Python hand derivation over the raw bound inputs (`sp-g4-2/oracle.py`, outputs `oracle-b2.txt` and `oracle-4e.txt`).

The derivation follows the G4 rule text: candidates are all unordered mention pairs per work; KEPT requires both ACCEPTED with different researcher IDs; within-work consolidation; weight is distinct works. It did NOT re-implement the producer's integrity rejections (a mention-row or J08-row integrity failure would exclude a whole work).

They are a cross-check for the eventual rerun, not results.

| Family | B2 (window 1973-2025) | 4e (window 1983-2022) |
|---|---|---|
| Input works (J09) | 100 (years 1973-2025) | 10 (years 1973-2022) |
| Input mentions (J09 authorships) | 314 | 25 |
| J08 pairs (J09 `pairs`) | 666 | 38 |
| J11 DBLP rows on export mentions | 314 (no mention without a row, none ambiguous) | 25 (same) |
| Mentions by J11 status | ACCEPTED 115, UNCOVERED (null) 100, UNRESOLVED 77, REJECTED 16, CONFLICT 6 | ACCEPTED 12, UNRESOLVED 7, UNCOVERED 6 |
| Works with at least 1 non-ACCEPTED mention (incomplete) / complete | 78 / 22 | 9 / 1 |
| Works with no mentions | 0 | 0 |
| Mention-pair candidates | 666 (equals J08 pairs) | 38 (equals J08 pairs) |
| kept | 281 | 14 |
| excluded, unresolved endpoint | 385 | 24 |
| by endpoint status (a pair can count twice) | UNCOVERED 200, UNRESOLVED 163, REJECTED 50, CONFLICT 27 | UNRESOLVED 23, UNCOVERED 1 |
| excluded, canonical self-pair | 0 | 0 |
| on excluded work | not derived (integrity rules not replicated) | not derived |
| Work contributions (canonical, per work) | 281 | 14 |
| within-work consolidations | 0 | 0 |
| Canonical edges in window | 280 | 14 |
| Total weight in window | 281 | 14 |
| Evidence rows expected in window | 281 | 14 |
| Works outside the window | 0 | 3, all single-mention works with no pair |
| Comparison: edges from complete works only (FX-like) | 77 | 0 |

**4e works outside 1983-2022.** Record 01 reported "at least one" 1973 work; there are three:
- dblp:conf/dac/Shenkman73 (1973)
- dblp:conf/dac/Gianfagna78 (1978)
- dblp:conf/dac/Ruehli81 (1981)

Why they drop nothing: each has exactly 1 author mention, so no candidate pair and no J08 pair. Under the window they fall in no window. Even inside one they could form no edge.

**The 77/0 and 280/14 probes.**
- **Source of the definition.** No integration record defines these figures. Their only stated definition is an orchestrator memory note quoting the Phase 5 R4 hand-off: "under FX-COMPLETE-WORK-1, b2 has 77 edges and 4e has 0; under a resolved-subset rule, 280 and 14".
- **What the hand derivation shows.** On the actual bound inputs it gives exactly 280 / 14 canonical edges under the G4 resolved-pairs rule, and 77 / 0 edges counting complete works only.
- **Why they agree.** No canonical self-pairs and no within-work duplicates occur in either cohort (0 consolidations), and no pair falls outside the windows. So canonical edges equal kept contributions minus cross-work repeats:
  - B2: 281 contributions over 280 edges, one edge supported by 2 works, weight 281.
  - 4e: 14 contributions, 14 edges, weight 14.
- **Why 77 / 0 differ.** FX-COMPLETE-WORK-1 excludes every work with any non-ACCEPTED mention: 78 of 100 B2 works and 9 of 10 4e works.
- **What is not shown.** This agreement is between two hand derivations. It is NOT a graph-output confirmation; the producer has not completed a run.

## 7. readVerified and manifest revision (step 5)

Not observed: no graph run was written, so there is no manifest. The expected revision (from the frozen code, records 03 and 10) is `collab-graph-run-manifest-v3-g4`, with policy G4-RESOLVED-PAIRS-v0 and status OWNER_AUTHORIZED_LOCAL_DRAFT. No run carries it yet.

## 8. Report-contract fields

FILES CREATED (all under the git-ignored modules/spark/target/phase06-int/g4/):
- sp-g4-cohort-report.md (this report)
- docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/fingerprint.sh, docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/oracle.py, docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/peel-sim.py (read-only diagnostics, not production code)
- sp-g4-2/pre/{b2-j11,4e-j11,b2-j09,4e-j09}.sha256 and summary.txt, plus the same under sp-g4-2/post/
- docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/oracle-b2.txt, oracle-4e.txt, peel-sim-b2.txt, peel-sim-4e.txt
- docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/30-b2-graph-1.log
- b2/checkpoint/ (Spark checkpoint output, preserved)

FILES MODIFIED: none. No source, docs/** or tests/** file changed; 19/19 pins OK after.

COMMANDS RUN:
1. `git rev-parse HEAD`, `git diff --cached --name-only`, `sha256sum -c docs/agent-runs/phase-06/integration-02/11-g4-frozen-files.sha256` (19/19 OK, exit 0), sha256 of the pin file, frozen diff and commit.txt, `pgrep` (no sbt/java).
2. `fingerprint.sh sp-g4-2/pre`: exit 0, all 4 hashes equal to record 01.
3. `python3 -I oracle.py <J09> <J11> <start> <end>` for B2 and 4e: exit 0.
4. B2 graph build (section 4): **EXIT 1** (defect).
5. `python3 -I peel-sim.py` for B2 and 4e: exit 0.
6. `fingerprint.sh sp-g4-2/post`: exit 0, identical to pre. `sha256sum -c` gave 19/19 OK. HEAD unchanged, index empty.

NOT RUN: the 4e graph build, both R4 verifier runs and `sbt check`.
- 4e and R4: stopped on the defect, per the order.
- `sbt check`: it belongs to the orchestrator's final checks under record 01 step 6, and only one sbt may run at a time.
- The Stop hook `verify-tests-ran.sh` reports the marker stale for the 19 delta paths. This order edited none of them. The marker was not touched.

TEST RESULTS: none run by this order (no test step in SP-G4-2). The B2 graph build failed as described.

VALIDATION RESULTS:
- Input completion and manifest hashes: 4/4 equal to record 01, before and after.
- Tree fingerprints: 4/4 identical before and after.
- Frozen pins: 19/19 before and after.
- commit.txt: unchanged.
- No fixture authorization flag used.
- Fresh output dirs, git-ignored (`.gitignore:1:target/`).
- Output invariants and R4: not observed, because no output exists.

ASSUMPTIONS:
- "Stop" on a defect means not starting the 4e cohort either.
- The oracle and peel-sim scripts are read-only diagnostics whose figures are labelled as hand derivations, not graph output.
- The 77/0 and 280/14 definitions come from the orchestrator memory note quoted above, because no project record states them.

RISKS:
- **The coreness defect blocks every real cohort whose graph needs roughly 25 or more peeling rounds.** At EMR scale that will be the norm. The same `IterationState` pattern is used by components and LPA; whether they share the growth was not checked.
- **CR-G4-2 is running in parallel.** Any repair here changes graph bytes, so the cohorts must run on the repaired, re-frozen bytes.
- **The oracle omits the producer's integrity-rejection rules.** If any input row is integrity-rejected, the producer's counts will differ from the oracle's.

MANUAL ACTION REQUIRED:
- The orchestrator decides on a repair order for spark-engineer covering `GraphAlgorithms` / `IterationState` (committed SP-7 code), with a regression test of a deep-peeling graph, and then re-freezes.
- Then re-review (CR) and TE, and rerun SP-G4-2 for B2 and 4e.
- Optional: the orchestrator may order a 4e-only run on the current bytes for diagnosis. Those outputs would be superseded by the repair.

BLOCKED-ON OWNER: orchestrator, for a repair order. The fix is in spark-engineer territory (`modules/spark/**`), but this order forbids source edits.
BLOCKED-ON EVIDENCE: logs/30-b2-graph-1.log (EXIT=1, stack trace at GraphAlgorithms.scala:18/135 via LogicalRDD.rewriteStatsAndConstraints); peel-sim-b2.txt (26 rounds, max coreness 18, resolved team of 19).
NEXT GATE: repair order, then repaired-bytes gate, CR and TE re-freeze, then SP-G4-2 rerun (B2 and 4e graph and exhaustive R4), then TE-G4-2.


## Path corrections (added 2026-11-25)

Only path strings were corrected so that each points to the real repository path; no other word of this report was changed. Old string to real path:

- `sp-g4-2/fingerprint.sh` -> `docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/fingerprint.sh`
- `sp-g4-2/oracle.py` -> `docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/oracle.py`
- `sp-g4-2/peel-sim.py` -> `docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/peel-sim.py`
- `sp-g4-2/oracle-b2.txt` -> `docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/oracle-b2.txt`
- `sp-g4-2/logs/30-b2-graph-1.log` -> `docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/30-b2-graph-1.log`
