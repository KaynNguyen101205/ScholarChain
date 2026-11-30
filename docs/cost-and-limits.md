# Cost and limits

Rubric source: "Cost controls" and "Final report structure" in `~/cs441-reference/course-project/README.md`. The rubric asks for an estimate of cost by major experiment. **No cost-by-experiment table can be filled in.** Update 2026-11-30: account-level Cost Explorer exports and a Budgets page now exist (5.3472 USD in the export of 2026-11-29; 6.2823 USD gross through 2026-11-29 in a first daily export of 2026-11-30, **8.2540 USD gross through 2026-11-30** in a later one; see the sections on the daily exports below), and none of them can be split by experiment. The other numbers on this page are caps and reservations, which are not bills.

## Measured and recorded facts

| Fact | Value | Source |
|---|---|---|
| Course budget cap | $25 gross AWS usage before credits, plus external API charges | [final report](../reports/final-report.md), Section 5 |
| 50K scope reservation | USD 7.25, unbooked (no allocation issued) | HQ pause handoff of 2026-11-23 |
| Actual cost, all attempts | **8.2540 USD gross for November through 2026-11-30** (a later daily Cost Explorer export of 2026-11-30; account level, not per experiment; the last day may still change); 6.2823 USD in the export taken before it (through 2026-11-29, matches the Budgets page, 6.28 USD); 5.3472 USD in the earlier export of 2026-11-29; the O6 closeout of 2026-11-23 had `actualBillUSD: null` | [attempt history](attempt-history.md) |
| Foundation apply duration | 39.147 s for 38 managed resource addresses, matching the saved plan | final report, Section 5 |
| Managed resources during Ohio attempts | 51 | final report, Status note |
| Local J09 baselines (not AWS) | 10K: 26.017 s, max RSS 812,724 KiB. 50K: 89.060 s, max RSS 2,000,424 KiB | final report, Section 5 |

## Cost-control checklist against the rubric

Status words mean what was inspected in the repository, not that a control was observed to work on AWS.

| Rubric control | Status |
|---|---|
| Bounded EMR defaults; terminate ephemeral clusters | Designed in `infra/emr-b2` (watchdog and per-attempt arm declarations). Ephemeral single-node EMR clusters were created and terminated in Ohio on 2026-11-26 to 2026-11-28 (runs 10, 11, 21, 23 and the 10K/50K Spark runs; each terminated, with a post-run check of 0 active clusters and 0 NAT gateways), so termination after a run was exercised on the demo roots; the watchdog and per-attempt arm declarations in `infra/emr-b2` were not themselves exercised. Declarations are not proof of enforcement (`infra/emr-b2/README.md`). |
| No always-on OpenSearch | Optional OpenSearch tier not implemented. |
| S3 lifecycle policies for intermediate data | Not present: `infra/terraform/main.tf` states versioning with no lifecycle expiry. |
| DynamoDB on-demand, ECS maximums, SQS worker maximums | DynamoDB, SQS and ECS are defined in `infra/terraform/runtime/main.tf` (authored and reviewed statically, never applied, no provider-backed plan). The demo store root `infra/emr-b2/demo-store/main.tf` defines the DynamoDB table that the runs actually created; it is created per run and destroyed by hand. No SQS queue or ECS service ever ran. |
| Model-call concurrency and token budgets | Not documented from observed evidence here. See [service limits](service-limits.md) for the 15,000 ms request budget only. |
| Resource tags | Both roots carry default or local tags (`providers.tf.json`, `local.tags`); the expiration-date tag was not verified. |
| Cost alarms or budget notifications | A budget and CloudWatch alarms are defined in `infra/terraform/runtime/monitoring.tf` (never applied), and watchdog alarms in `infra/emr-b2/watchdog.tf.json` (not exercised). No alarm or budget notification was observed to fire. |
| Cleanup script and resource inventory | The cleanup script in `scripts/` has no delete command (see D20 in `docs/d01-d20-status.md`). `scripts/ohio-inventory.sh` is a read-only inventory to run before and after clean-up; its before and after outputs are committed under `docs/evidence/` (2026-11-29 and 2026-11-30). Teardown itself is owner-typed from saved destroy plans. |

## Largest cost drivers (design expectation, not measured)

EMR cluster hours, NAT and network resources, and Bedrock embedding or generation calls would dominate; this is an expectation from the architecture, not an observation. The 10K and 50K runs would be the first measured data.

## State retained on purpose after the demo runs (2026-11-28)

The EMR cluster and the Neptune Analytics graph of each run are destroyed by the driver at the end of the run, and the driver prints the check. What stays until the owner tears it down: the store of a run
(one DynamoDB table and one S3 Vectors bucket with its indexes, kept so a recording can be reproduced) and the S3 objects under the run bucket (Hadoop and Spark outputs, the uploaded 10K and 50K inputs of about 1.6 GB,
the 10K Hadoop bundle). The S3 objects stay until after grading as evidence. What to remove, and the before and after inventory files, are recorded in `docs/incidents/ohio-run-failures-2026-11.md` and `docs/evidence/`.

## AWS Cost Explorer export (received 2026-11-29)

The owner exported a Cost Explorer table at monthly granularity: [aws-cost-explorer-export-2026-11.csv](evidence/aws-cost-explorer-export-2026-11.csv). The stored copy has the same figures as the file received (sha256 of the received file `a28e83e68accbc91aeb67f5bf8cf1ce418266cbd8ae270d62cd08d8d86b9d6f5`, 697 bytes); it differs only in that the UTF-8 byte-order mark at the start was removed and a final newline added (695 bytes). The file was received at 15:23 local time on 2026-11-29; the export time is not inside it. It has one period, 2026-11-01, so it covers November up to the export and not one experiment. **Total: 5.3472 USD** (the service columns sum to the same figure).

| Service | USD |
|---|---|
| EC2 instances | 2.6413 |
| EC2 other | 1.2735 |
| VPC | 0.4513 |
| S3 | 0.4474 |
| Elastic MapReduce | 0.3929 |
| Neptune | 0.0892 |
| Cost Explorer | 0.0500 |
| DynamoDB | 0.0017 |
| Secrets Manager | 0.000025 |
| CloudShell | 0.00000003 |
| CloudFormation, Glue, KMS, Lambda, SNS, SQS, CloudWatch, CloudWatch Events | 0 |

What this shows and does not show. It is the first actual figure for the project: 5.35 USD against the owner's cap of 25 USD gross AWS usage. The file does not say whether the figures are before or after credits, or whether they are unblended. Cost Explorer data can lag by up to a day, so the last runs may be incomplete. It cannot be split by run, so the per-run figures below (runs 37 and 39) remain driver estimates. It excludes external charges such as Voyage. The file does not itemize what sits inside "EC2 other" or "VPC". The zero for CloudWatch agrees with the absence of an elasticity dashboard.

## Daily exports and the Budgets page (received 2026-11-30, early morning Chicago time)

Three further sources, all from the owner's console, all kept unchanged:

1. **Gross daily export by service:** [aws-cost-explorer-export-daily-gross-2026-11-30.csv](evidence/aws-cost-explorer-export-daily-gross-2026-11-30.csv) (sha256 `cf906793f0ea7805e19c9ba8309df2e58f5d7b32831a231f2b78066f378a2e2c`; 2026-11-01 to 2026-11-30, UTC, unblended). The daily values add up to the total row. **Total 6.2823 USD**: EC2 instances 3.2498, EC2 other 1.2815, VPC 0.5513, Elastic MapReduce 0.5229, S3 0.5075, Neptune 0.1158, Cost Explorer 0.05, DynamoDB 0.0036, the rest 0. Costs are visible from 2026-11-24; the largest days are 2026-11-29 (1.70 USD) and 2026-11-27 (1.52 USD). **2026-11-30 is empty**: the lag of Cost Explorer is up to a day, so the elasticity run and the failure run (both on 2026-11-30 UTC) are **not included**.
2. **Budgets page, "Monthly costs history":** [budgets-monthly-costs-20261130.png](evidence/budgets-monthly-costs-20261130.png) shows November 2026 (month to date) actual **6.28 USD** against a budgeted 60 USD (variance 53.72 USD, 89.53 percent); every earlier month 0. The budget's name and the time of the screenshot are not in the picture.
3. **Net daily export by service:** [aws-cost-explorer-export-daily-net-zero-2026-11-30.csv](evidence/aws-cost-explorer-export-daily-net-zero-2026-11-30.csv) (sha256 `680865d3e7c76571ffdc7b64acc2dfc30714689b38bda088f8f5db7c63508737`; 2026-10-01 to 2026-11-30). Every value is 0 or a rounding residue (total -0.0000000097 USD), although it lists the same services on the same days as the gross export.

**How the sources relate.** The earlier export of 2026-11-29 (5.3472 USD, taken at 15:23 local time when 2026-11-29 was only partly reported) and the gross export (6.2823 USD) agree on the shape; the difference of about 0.94 USD is the rest of 2026-11-29. The gross export and the Budgets page agree (6.28 USD). The net export shows zero for the same period. **The reason is not established.** The most likely reading is that credits offset the charges in the net view (the tiny negative residues fit that) while the gross export and the budget do not subtract them. It was **not verified**: none of the files states its charge-type filter, and the owner did not record which settings produced each file. So these figures are the charges before any credits; **what was actually paid out of pocket is not known from this evidence and may be 0**.

What the figures do not give. No split by experiment: the per-run figures (runs 37 and 39) and the figures of the elasticity and failure runs stay estimates, the last two with no daily data yet. The gross figure of 6.28 USD through 2026-11-29 is below both the 25 USD owner cap and the 60 USD gross cap; 2026-11-30 is not in it.

## Later daily export with 2026-11-30 (received 2026-11-30, later in the day)

The owner exported the same table again once Cost Explorer had reported 2026-11-30: [aws-cost-explorer-export-daily-gross-later-2026-11-30.csv](evidence/aws-cost-explorer-export-daily-gross-later-2026-11-30.csv) (sha256 `9d596a4f926f9b81bf4013385c8f761339d08867e652b8204c5ba652d5a2d608`, 2026-11-01 to 2026-11-30, UTC, unblended, stored unchanged). The daily values add up to the total row. **Total 8.2540 USD**: EC2 instances 4.6435, EC2 other 1.3820, Elastic MapReduce 0.8477, VPC 0.7013, S3 0.5100, Neptune 0.1158, Cost Explorer 0.05, DynamoDB 0.0036, the rest 0. It supersedes the figure of the first daily export (6.2823 USD through 2026-11-29): 2026-11-29 moved from 1.70 to 1.71 USD (late reporting), and 2026-11-30 adds **1.9624 USD** (EC2 instances 1.3938, Elastic MapReduce 0.3248, VPC 0.15, EC2 other 0.0913, DynamoDB 0.00004).

**What 2026-11-30 contains.** It is the UTC day of the elasticity run (02:16 to about 03:30) and the failure run (04:03 to about 05:03). To the owner's and the orchestrator's knowledge those were the only AWS runs of that day, but the export is by service and day, so the 1.96 USD **cannot be split between the two runs** and may contain other charges of that day. Both runs together stayed far below the 4 USD cost cap that each manifest states for itself. The last day may still change by a small amount, as 2026-11-29 did.

This is still the charge **before credits** (see the section above): the net view of the same period showed 0 and the reason was not verified, so what the owner paid is not known from this evidence and may be 0. The gross total of 8.25 USD is below the 25 USD owner cap and the 60 USD gross cap.

## Runs 37 and 39 (2026-11-29, estimates)

Full 50K pipelines, one EMR node: run 37 about 0.56 USD (emr stage 2741.9 s), run 39 about 0.71 USD (emr stage 3435.0 s; Hadoop as YARN applications). The driver computes them as EMR hours times (0.72 cluster plus 0.05 endpoints) plus Neptune graph hours times 0.48. These are estimates from stated rates and not a bill. Embedding of run 39: 105,130 tokens, about 0.0021 USD at list price. Evidence: [run 37](evidence/run37-c50k-full-chain-ohio/README.md), [run 39](evidence/run39-c50k-full-chain-yarn-ohio/README.md).

## Limits

Request-time limits and service boundaries are in [service-limits.md](service-limits.md). Scale limit: the rubric recommends at least 100,000 DBLP works, 1,000,000 graph edges and 10,000 embedded chunks; the owner-approved accommodation of 2026-11-19 (quoted in the final report, Section 5) uses about 10K and 50K works. Its original message was not located in the repository.
