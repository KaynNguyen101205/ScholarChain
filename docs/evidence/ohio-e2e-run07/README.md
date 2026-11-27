# Ohio run 07 (2026-11-27): one-command pipeline, observed

Run id `ohio-demo-20261127-07`, graph run `run-2274c19203b6d563ad720abd702086bc`, account and Region of the
Ohio demo (account number masked). The owner typed the commands; the driver is `scripts/ohio-e2e.py`
(runbook: [docs/ohio-e2e-runbook.md](../../ohio-e2e-runbook.md)).

## What happened, in order
| Step | Observed |
|---|---|
| First attempt, 06:46Z | Preflight refused: the login token had 13 minutes left. The check read the short token expiry of `aws login` instead of the session end (a defect in the driver, fixed: `--login-expires-utc`). Nothing was created. |
| Second attempt, 06:47Z | Preflight passed (account, plan checksums, AWS clean). The saved EMR plan (10 resources) was applied. The cluster ran Hadoop (local runners on the primary node), the Spark graph and R4: all three steps COMPLETED, the cluster ended `ALL_STEPS_COMPLETED` about 13 minutes after creation. |
| Evidence step, 07:03Z | `scripts/emr-demo-evidence.sh` failed with `sc_need: command not found`: in the submission tree the automation library `scripts/lib/common.sh` had replaced the helper file the EMR scripts need. The driver aborted and cleaned up (the 10 EMR resources were removed, 0 clusters, 0 endpoints afterwards). This defect is fixed by `scripts/lib/emr-common.sh`. |
| Evidence collected afterwards | The fixed script was run read-only against the finished cluster before its endpoints were removed: `DEMO PROVEN`, 18 of 18 checks OK ([emr-evidence.json](emr-evidence.json)). |
| Third attempt, 07:07Z | The driver took over the proven EMR run (`--adopt-emr-evidence`; it re-checks the cluster, the run id and that no endpoint remains), then ran: fetch and prepare (rejected 0), the store plan applied (4 resources), 73 DynamoDB items and 17 vectors loaded, a read-back query, 2 new S3 Vectors indexes, 12 + 5 Voyage `voyage-4-lite` vectors (512 dimensions, one API call, 5,197 tokens, about 0.0001 USD at list price), a natural-language query with 3 results, and the REST demo (11 calls: 200 and the 401 and 422 controls, provenance in every answer). Total about 65 seconds. Pipeline status OK ([e2e-report.md](e2e-report.md), [e2e.log](e2e.log), [rest-demo.txt](rest-demo.txt)). |

## Checked independently afterwards (read-only AWS calls)
DynamoDB count 73 (consistent read); vector counts 12 and 5 in the Voyage indexes of this run's bucket; 0 NAT gateways, 0 active clusters, 0 Neptune Analytics graphs, 0 endpoints of this run.

## Cost
EMR cluster life about 13 minutes: about 0.20 USD by the driver's stated formula (an estimate, not a bill; no bill was read). Voyage about 0.0001 USD, reported separately. DynamoDB and S3 Vectors: a few dozen small operations.

## Limits (read these before claiming anything)
- The EMR stage of this run was **adopted**, not driven to the end by one invocation: the evidence step failed once for a reason outside the cluster, and the proven result was taken over after the fix. The report shows this in `emrAdopted`.
- Hadoop ran as local runners on the EMR primary node (not YARN) and its output is **not** the input of the Spark step: Spark read the pinned J11 export. Contents were checked equivalent for run 06 (same researcher ids and counts, different run ids in the provenance), not made the input.
- The loads, the embeddings and the REST demo are run by this driver from the owner's machine, not by AWS compute. The REST gateway is the separate Python gateway, not the Scala services, and it reads the deterministic-vector indexes, not the Voyage ones.
- Neptune Analytics was skipped in this run (`--skip-graph`); it was shown separately earlier ([ohio-semantic-graph-api](../ohio-semantic-graph-api/README.md)).
- No bill, no video. The small Ohio row of `docs/demo-status.md` stays PARTIAL and the count stays 0 of 3.
- The store and the Voyage indexes of run 07 still exist when this file is written.
