# Measured results of the Ohio single-node EMR runs (retroactive record)

**What this is.** A table of step durations and sizes that were measured on real EMR runs and recorded in their evidence folders. It was assembled on 2026-11-28
**after** the runs, so it is a retroactive record, not a pre-registered experiment: there is no experiment manifest written before these runs.
**What this is not.** It is not an elasticity result. Every run used one fixed `m5.2xlarge` on-demand primary node (EMR 7.14.0, Hadoop 3.4.2, Spark 3.5.8), with no core or
task group and no scaling policy, so there was no scale-out and no scale-in. It is not a load test and not a failure-injection run (the unplanned failures of earlier
attempts are in `docs/incidents/ohio-run-failures-2026-11.md`).

Reproduce the durations: `python3 -I experiments/derive_step_durations.py <evidence folder> ...` over the folders under
`docs/agent-runs/phase-14/ohio-e2e-20261127/` (added by the v2 patch). Each number is the end minus the start of the step's own recorded timeline in `steps.json`.

## Experiment A (bounded corpus, minimum capacity): small Ohio run 23

| Step | Seconds |
|---|---|
| `demo-hadoop-chain` (7 stages, all submitted to YARN as 16 MapReduce applications, all SUCCEEDED) | 420 |
| `demo-yarn-j01` (J01 alone as a YARN application) | 36 |
| `demo-localize-resolution` | 2 |
| `demo-collab-graph` (Spark) | 156 |
| `demo-r4-verifier` (Spark) | 74 |

Input: the registered real DBLP sample and the OpenAlex sample of the demo (see `datasets/`); 73 items were stored in DynamoDB afterwards.
Driver estimate for the whole run: 0.26 USD (EMR hours times the stated rate; no bill was read). Shuffle bytes and Spark task counts were not recorded in the repository evidence.

## Experiment B (larger input, same configuration): 10K and 50K Spark runs (RUN-18 and RUN-19)

| Input | Works / mentions | `demo-localize-resolution` s | `demo-collab-graph` s | `demo-r4-verifier` s | R4 |
|---|---|---|---|---|---|
| about 10K | 10,000 / 16,801 | 2 | 224 | 128 | PASS 21/21 edges |
| about 50K | 50,000 / 121,948 | 4 | 286 | 144 | PASS 171/171 edges |

The graph step grew by about 28 % while the input grew five times; R4 grew by about 13 %. Both runs used the same node, jar and code, so this compares input sizes in a fixed
configuration. The graphs are sparse because entity resolution accepted few mentions (21 and 171 edges), which limits what these timings say about collaboration graphs
of that size. Hadoop at 10K and 50K ran locally, not on EMR.

## Not measured (and why)

- Elasticity (requested, provisioned and released capacity, scale-out and scale-in): no scaling configuration was ever applied.
- Experiments C to F (embedding-queue drain, concurrency levels, fused versus single retrieval, injected failure): no SQS, ECS or load generator was deployed.
- Synchronized CloudWatch metrics: none were collected.
