# Phase 15 (course numbering): data pipeline and elasticity experiments, retrospective evidence index

**Written 2026-11-28 as a present-day index.** It is not a historical work order, review, acceptance or run record, and it invents none. The course text it follows is Phase 15 in the course project README (data pipeline and elasticity experiments, experiments A to F and the gate). The internal HQ labels "P15, P16, P17" used in some coordination records are unrelated to these course phase numbers.
Sources and their SHA-256 are in [SOURCES.sha256](SOURCES.sha256). A path marked "patch file 2 or 3" exists once the patches are applied in order (the Ohio evidence folder `docs/agent-runs/phase-14/ohio-e2e-20261127/` comes with file 2, the `scale/` Hadoop 10K step with file 3). Hashes of files that change after this index is written are re-stated when the final patch is exported.
This index is a new commit; it is not the commit of any experiment.

## Experiments A to F

| Exp. | What the course asks | What actually exists | Measurement files | Regenerate | Status | Missing |
|---|---|---|---|---|---|---|
| A baseline | bounded corpus at minimum EMR capacity; input and output records, task counts, duration, shuffle, failures, estimated cost | run 23 (small Ohio, one fixed `m5.2xlarge` node): Hadoop chain 420 s as 16 YARN applications, YARN J01 36 s, Spark graph 156 s, R4 74 s; run 21 earlier with the same shape | `docs/agent-runs/phase-14/ohio-e2e-20261127/run23-yarn-all-stages/steps.json`, `E2E-REPORT.json`, `EVIDENCE.json`; `experiments/RESULTS-ohio-single-node.md` | `python3 -I experiments/derive_step_durations.py <evidence folder>` | PARTIAL | task counts, shuffle bytes and input/output record counts per step were not recorded in the retained evidence; the cost is the driver's estimate (no bill was read); no manifest was written before the run |
| B burst | larger input or more partitions; observe managed scaling; requested, provisioned and released capacity over time | Spark graph and R4 on the 10K and 50K inputs on the same fixed node (graph 224 s and 286 s, R4 128 s and 144 s; R4 21/21 and 171/171 edges) | `.../10k/steps.json`, `.../50k/steps.json`, both `r4-verification-summary.json` and `collab-graph-run-manifest.json` | the same script | PARTIAL (larger input only) | no managed scaling or instance fleet was configured, so there is no requested, provisioned or released capacity series; Hadoop at 50K ran locally, not on EMR; the 10K Hadoop stages ran on the EMR node in run 28 (2026-11-28, LocalJobRunner not YARN, stages 44, 123, 34 and 70 s, `PIPELINE OK`, `docs/evidence/run28-c10k-hadoop-on-emr/`). Run 26 of the same step failed at the driver's argument check and is kept as a failure (`docs/incidents/ohio-run-failures-2026-11.md`) |
| C embedding backlog | enqueue chunks, observe SQS depth, worker count, retries, drain time | not run: no SQS queue or ECS service was ever deployed. The 12 researcher vectors of the demo were loaded straight into S3 Vectors by a script | none | none | MISSING | the whole experiment |
| D query load | at least four concurrency levels, p50/p95/p99, throughput, errors, task count, CPU, memory, store latencies | not run. The 30-question benchmark (`experiments/benchmark/`) checks answer fidelity in process, not load | none | none | MISSING | the whole experiment |
| E retrieval modes | graph-only against vector-only against fused | not run as a comparison | none | none | MISSING | labels, a retrieval run and metrics |
| F failure and recovery | one safe failure with retry, dead-letter, idempotency and recovery shown | no controlled failure. The unplanned failures of the Ohio attempts (stage failures, a network permission block, a wrong-bucket upload, YARN configuration, a test timeout) are kept as they happened and are **not** relabelled as recovery experiments | `docs/incidents/ohio-run-failures-2026-11.md` (incidents I-1 to I-8) | none | MISSING as an experiment; failures preserved | a deliberate failure, a retry and recovery trace |

## Rules of the course against what exists

| Course rule | State |
|---|---|
| Every experiment has a committed YAML or JSON manifest | not met: the timing record was written afterwards (`experiments/RESULTS-ohio-single-node.md` says so) |
| Raw metrics are immutable | the saved `steps.json` lists are kept as collected; the hash of each is in `SOURCES.sha256` |
| Derived tables reproducible from scripts | met for the durations table (`derive_step_durations.py`); no plots exist |
| Commit SHA, snapshot, configuration, limits, times, Region and run ids recorded | partly: run ids, Region and times are in each run report; the exact commit SHAs of the runs differ from the tree they are documented in and are not asserted |
| Failed runs are not silently discarded | met: runs 12, 13, 15, 16, 20 and 22 are recorded in the incident file; run 25 onward are added only after their real output exists |

## Gate of the course

At least one scale-out and one scale-in event; synchronized metrics; costs and limits; failures kept. **Not met:** no scale-out or scale-in event exists, and no synchronized metrics were collected. Adding this folder does not change that.

## Added later

Results of the demonstration runs 25 (small Ohio), 26 (about 10K) and 27 (about 50K) are listed here only after their output exists, each with its run report and step list. Nothing is listed in advance. State of the AWS account before and after the runs: `docs/evidence/ohio-inventory-before-20261128.txt` (before only; no after-cleanup inventory exists yet, and a before inventory is not cleanup evidence).
