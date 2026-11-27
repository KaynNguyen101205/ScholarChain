# Ohio run 09 (2026-11-27): Hadoop output feeds Spark, one command, observed

Run id `ohio-demo-20261127-09`, graph run `run-e989c7125e268b1ea4546905e54a9f40`, root `infra/emr-b2/demo-h2s`
(account number masked). The owner typed the command; the driver is `scripts/ohio-e2e.py`
(runbook: [docs/ohio-e2e-runbook.md](../../ohio-e2e-runbook.md)). Run 09 is the first run in which one
invocation drove the whole pipeline, with no adoption and no manual repair.

## What happened, in order
| Step | Observed |
|---|---|
| Before this run | Run 08 stopped at preflight or apply: the AWS access token expired 40 seconds after preflight and Terraform was cut off while creating endpoints. Nothing was left running (cleanup verified). Fixes since: a token-expiry check in preflight, `--aws-profile`, and a `credential_process` profile so long applies refresh their credentials. |
| EMR, 08:14Z to 08:25Z | One apply of the saved plan (10 resources). One primary node (`m5.2xlarge`). Four steps, in this order, all COMPLETED: `demo-hadoop-chain` (about 1 min), `demo-localize-resolution` (2 s), `demo-collab-graph` (about 3 min), `demo-r4-verifier` (about 1.3 min). Cluster ended `ALL_STEPS_COMPLETED`; the cluster lived about 13 minutes. |
| Evidence | `scripts/emr-demo-evidence.sh --root demo-h2s --spark-from-hadoop`: `DEMO PROVEN`, 23 of 23 checks ([emr-evidence.json](emr-evidence.json)). They include: the Spark steps' arguments point at the Hadoop chain's own export and resolution run of this run, the localize step ran between Hadoop and Spark, the graph manifest is COMPLETE and the R4 summary is PASS. |
| Teardown | The EMR root (10 resources) was removed by the driver; 0 clusters, 0 NAT, 0 EIP, 0 endpoints afterwards. |
| Store | Store plan applied (4 resources), 73 DynamoDB items and vectors loaded, a read-back query, and the REST demo (11 calls, provenance in every answer). Pipeline status OK ([e2e-report.md](e2e-report.md), [e2e.log](e2e.log), [rest-demo.txt](rest-demo.txt)). |

## Limits (read these before claiming anything)
- Hadoop runs as local runners on the single EMR primary node (not YARN); the chain is the same code as before.
- The Spark steps read the Hadoop output of this run (export on S3, resolution run copied to the node). The loaded store is the 73-item prepared data of the pipeline, not a fresh derivation of everything from raw DBLP.
- Embeddings (Voyage) and Neptune Analytics were skipped in this run (`--skip-voyage`, `--skip-graph`). They are shown in runs 06 and 07 and in [ohio-semantic-graph-api](../ohio-semantic-graph-api/README.md).
- The loads and the REST demo run from the owner's machine; the REST gateway is the Python gateway.
- No bill was read; cost is an estimate (about 0.2 USD for the cluster). No video yet. The count in `docs/demo-status.md` is unchanged.
- The store of run 09 still exists when this file is written (teardown is owner-typed).
