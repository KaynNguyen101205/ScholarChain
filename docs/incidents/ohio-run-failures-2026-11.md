# Incident record: failed Ohio runs, 2026-11-26 to 2026-11-28

Scope: real failures of the Ohio (us-east-2) demo runs. They were not staged exercises. Whether the course accepts them as the required
incident exercise is the instructor's decision; this file records what happened, how each was diagnosed and what was changed. Sources are
the run notes and the committed evidence under `docs/evidence/` and `docs/agent-runs/phase-14/`; the table is an orchestrator summary of
those notes, not a new measurement.

Rollback and cleanup in every case: the owner typed the teardown of the run's stack after a failure (or no stack had been created); the AWS
state afterwards was checked read-only (0 active EMR clusters, 0 NAT gateways, 0 Elastic IPs). No data repair, schema change or destructive
data action was needed.

| # | Date (CST) | Run | Symptom | Diagnosis | Fix | Recovery |
|---|---|---|---|---|---|---|
| I-1 | 2026-11-26 | demo-single 01 | Hadoop/Spark step failed on a locale error | `sun.jnu.encoding` was ASCII on the node; the job refuses a non-UTF-8 platform encoding | `LC_ALL` and `LANG` set to `C.UTF-8` in the step environment | re-run |
| I-2 | 2026-11-26 | demo-single 02 | Spark `INTERNAL_ERROR` at `GraphAlgorithms.bridges` | ambiguous column after a join (`USING` joins) | 58 `USING` joins rewritten (commit `2b6bb2b`); new jar pinned by sha256 | run 03 PROVEN |
| I-3 | 2026-11-26 | demo-single 04 | the infrastructure apply was refused at `ec2:CreateNatGateway` | an organisation service control policy added an explicit deny after run 03; no bypass was attempted | partial resources removed; design changed to avoid the NAT gateway | stack removed, AWS clean |
| I-4 | 2026-11-27 | run 12 | J02 on YARN failed | the NodeManager could not read the EMR step directory used for localisation (staging on the local file system) | work directory moved to `/mnt/var/tmp`, `--yarn-stages` option (commit `cf57128`) | re-planned |
| I-5 | 2026-11-27 | run 13 | the apply stopped part-way | the owner's temporary credentials expired during the apply; the cluster terminated | credential refresh watcher kept running during long runs | stack removed, AWS clean |
| I-6 | 2026-11-27 | run 16 (10K) | Spark refused the resolution run | `resolution-run-completion-v2` is unknown to the pinned Spark jar (v1 only) | v2 completion reader ported and tested in a separate clone (commit `8bb1c4f`), new jar pinned | runs 18 (10K) and 19 (50K) PROVEN |
| I-7 | 2026-11-27 | runs 15 and 20 | YARN stages failed | run 15: staging on the local file system was not readable by the NodeManager; run 20: `CONFIG_REFUSED` for the undocumented environment variable `SCHOLARCHAIN_HADOOP_FRAMEWORK` | HDFS default file system and staging from `core-site.xml`, no task retries, `SC_HADOOP_FRAMEWORK`, leftover-application kill (commit `e6e12b8`) | run 23 PROVEN, 16 applications SUCCEEDED |
| I-8 | 2026-11-28 | run 22 | the driver aborted on the step count (5 found, 4 expected) | the J01-on-YARN step always exists in the Terraform plan; the driver expected it only with `--yarn-j01` | pass `--yarn-j01` | nothing beyond the plan had been created; run 23 followed |

## Lessons recorded

- A saved Terraform plan is one-shot per run id, so each retry needs a new suffix and plan.
- Failures were found by the driver's own evidence checks, not by inspecting the console; a run only counts as PROVEN when the evidence script says so.
- Credential expiry and organisation policy changes are outside the project's control; the project's rule is to stop and report, not to bypass.

## Run 26 (about 10K with the Hadoop step on the EMR node), 2026-11-28

- **Result recorded by the driver: FAILED.** All three Spark steps and the extra Hadoop step (`demo-scale-hadoop`, COMPLETED, 4 min 47 s) finished on the cluster. The driver then stopped at its evidence check: `emr-demo-evidence.sh` returned rc=2 with `--scale-hadoop-command-file needs --scale-label c10k` although `--scale-label c10k` was passed. Cause: an `elif` in the argument check applied also when a scale label was present. The fault was in the new 10K step code (patch 3) and had not run live before.
- **Cleanup:** the driver's failure path destroyed the EMR root from its saved plan. After it, the account showed 0 active EMR clusters and 0 available NAT gateways; the run's DynamoDB table and vector index stay until the owner-typed destroy of `e2e26/store`.
- **Repair:** one condition changed (`&& [ -z "$SCALE_LABEL" ]`), commit `e58b802`; by hand, a call with the label passes the argument check and a call without it is still refused.
- **Re-check after the run (not part of the driver report, which stays FAILED):** the read-only evidence script was run again on the terminated cluster with the repaired script and printed `DEMO PROVEN` (15 checks OK; graph manifest COMPLETE; R4 PASS). This is a later check of the same retained evidence. It does not turn run 26 into a PIPELINE OK run.

## Planned cleanup (D20)

- Last live AWS work: 2026-11-29 15:00 CST. Before it: a read-only inventory, owner-typed teardown of the remaining DynamoDB stores and S3 Vectors indexes of runs 21 and 23, a second inventory, and an explanation of the retained state (platform buckets, Terraform state, S3 evidence prefixes).
- Categories this project never created, so "not applicable" in the inventory: ECS services and tasks, load balancers, ECR images, optional OpenSearch, KMS keys, Secrets Manager secrets used by AWS-hosted services.
- `scripts/cleanup.sh` validates an inventory and prints retention decisions; it contains no deletion command. The teardown used for the demos is the owner-typed destroy plan of each root, applied from the saved plan file.
