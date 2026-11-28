# Cost and limits

Rubric source: "Cost controls" and "Final report structure" in `~/cs441-reference/course-project/README.md`. The rubric asks for an estimate of cost by major experiment. **No actual bill exists for this project, so no cost-by-experiment table can be filled in.** Numbers below are caps and reservations, which are not bills.

## Measured and recorded facts

| Fact | Value | Source |
|---|---|---|
| Course budget cap | $25 gross AWS usage before credits, plus external API charges | [final report](../reports/final-report.md), Section 5 |
| 50K scope reservation | USD 7.25, unbooked (no allocation issued) | HQ pause handoff of 2026-11-23 |
| Actual bill, all attempts | Unknown (`actualBillUSD: null` in the O6 closeout) | [attempt history](attempt-history.md) |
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
| DynamoDB on-demand, ECS maximums, SQS worker maximums | No DynamoDB, ECS or SQS definitions found under `infra/`. Not implemented. |
| Model-call concurrency and token budgets | Not documented from observed evidence here. See [service limits](service-limits.md) for the 15,000 ms request budget only. |
| Resource tags | Both roots carry default or local tags (`providers.tf.json`, `local.tags`); the expiration-date tag was not verified. |
| Cost alarms or budget notifications | Not located. |
| Cleanup script and resource inventory | Not in the repository (`scripts/` is empty). Operator restoration evidence is outside the repository. |

## Largest cost drivers (design expectation, not measured)

EMR cluster hours, NAT and network resources, and Bedrock embedding or generation calls would dominate; this is an expectation from the architecture, not an observation. The 10K and 50K runs would be the first measured data.

## Limits

Request-time limits and service boundaries are in [service-limits.md](service-limits.md). Scale limit: the rubric recommends at least 100,000 DBLP works, 1,000,000 graph edges and 10,000 embedded chunks; the owner-approved accommodation of 2026-11-19 (quoted in the final report, Section 5) uses about 10K and 50K works. Its original message was not located in the repository.
