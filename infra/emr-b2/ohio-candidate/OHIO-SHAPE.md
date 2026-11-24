# Ohio successor candidate: shape, prerequisites and open evidence

Status: LOCAL CANDIDATE. Unfrozen. Independent read-only review rounds are recorded below; none is a Terraform validation. No Terraform, provider, AWS or paid action was run. The accepted east-1 bootstrap candidate (manifest 702c9e05072d2ccfda792306f6f8f9fb6bd2c699007cfb375103398529cf672f) is preserved byte-for-byte in the parent directory.

## Selected shape (us-east-2, emr-7.14.0)

One primary and two core `m5.xlarge` On-Demand nodes. No task nodes, Spot or scaling. Hadoop and Spark only. 32 GiB root plus 64 GiB gp3 data per node, 288 GiB provisioned.

| Item | Value | Basis |
|---|---|---|
| vCPU | 3 x 4 = 12 of 16 | 16 is the owner-observed Standard On-Demand quota. Account evidence is NOT verified here. |
| Per-node memory | 16 GiB | instance type |
| YARN per core node | 12288 MiB, 4 vcores | now set explicitly in `local.yarn_site` and rendered as the `yarn-site` classification (F-OH1). 12288 is the EMR documented default for m5.xlarge cited in the P12 shape input. Whether EMR honors each property is NOT verified on a real cluster. |
| Scheduler minimum, increment, maximum | 256, 256 and 12288 MiB | `local.yarn_site`; the maximum container equals the worker memory |
| Primary node | assumed to run no NodeManager | unverified |

Spark settings (`local.spark_defaults`, unchanged from the accepted candidate): `spark.executor.instances=2`, executor 6g heap + 1024m overhead = 7168 MiB, 2 cores; driver (the cluster-mode AM) 2g + 512m = 2560 MiB, 1 core; dynamic allocation off; adaptive off; shuffle and default parallelism 8.

Placement (first fit, containers rounded up to the 256 MiB increment, which changes none of these sizes): the driver/AM (2560 MiB raw) and one executor (7168 MiB) share core node A (9728 MiB, 3 vcores, leaving 2560 MiB and 1 vcore). The second executor takes core node B (7168 MiB, 2 vcores, leaving 5120 MiB and 2 vcores). Two executors cannot share one node (14336 > 12288). The checker also places the conservative 3072 MiB driver/AM reservation from the P12 shape input: node A then holds 10240 MiB and 3 vcores, leaving 2048 MiB and 1 vcore, and it still fits. A third executor does not fit. Whether the real scheduler normalizes as modeled, and actual host capacity, are unverified and need a real cluster.

Alternatives: three `c4.2xlarge` is 24 vCPU and exceeds the quota. `c5.xlarge` workers give only about 6144 MiB YARN per the shape input, which cannot hold a 7168 MiB executor (not independently checked). Other families were not priced.

## Changes against the accepted candidate

Region fixed to us-east-2 (variable default and validation, contract schema and example, preview tfvars, AZs us-east-2a and us-east-2b, outputs), instance type m5.xlarge on both groups, README. The static checker gained a `shape` check (vCPU total against the quota, plus a rounded placement of the driver/AM and executors from `local.yarn_site`, including the conservative 3072 MiB reservation) and mutations M144 to M154. M73 now substitutes c4.2xlarge.

## Offline check results (Ohio successor)

Run by the Ohio author, locally, with `env -i PATH=/usr/bin:/bin LC_ALL=C python3 -I -B`. No Terraform, provider, AWS or state access. These are author-run results and are not an independent review.

| Checker | SHA-256 | Result |
|---|---|---|
| `checks/static_checks.py` | `f28ead2f39ed03ea660b0ae2e92056a86306642e3148c26b494d23c9caab063b` | 19 checks PASS; 171 mutations, 0 missed |
| `checks/bootstrap_launcher_checks.py` | `3023023aede0574c96964096708ef78f2823864ac1230823f0c70950ba1ed2dd` | PASS; 3 mutations, 0 missed |

The candidate inventory is `MANIFEST.sha256` in this directory. A candidate that differs from its pinned inventory is not the reviewed candidate.

Review round 1 of the 19-file candidate (manifest baad5d77…72d8b) returned REQUEST_CHANGES with no blocking HCL defect. The five findings were repaired in this successor:
1. **Capacity gate:** `external_gates_pending` (locals and example) now names `M5_XLARGE_EMR_7_14_0_CAPACITY_IN_SELECTED_US_EAST_2_AZ`. The stale c4 gate is gone, and the checker requires the m5 gate and refuses any `C4_` gate.
2. **NAT and EIP teardown:** the checker now requires a fixed minimum teardown set (cluster, NAT, EIP, both default routes, the egress route table, association, subnet and internet gateway, and the schedule) on the cleanup list and on no retained list, independently of the example copy. It also validates every `retained_support_resources` entry against the declared resources.
3. **Root size and type:** the `requested*` root fields are renamed `intendedButNotDeclared`, so the contract no longer reads as a declared gp3 root. The root remains size-only, with `observedType: null`.
4. **Binding:** the schema now pins the root declaration (size, `SIZE_ONLY`, null observed type, pricing basis) and every YARN property value. The checker compares the output and the example to the same expected values. Mutations M163 to M170 cover this, including edits made consistently in the locals and the example.
5. **Minor items:** the F1 check requires a conjunction and refuses a regex inside an alternative branch (M171). The retention note names the two retained metric alarms. The README documents the `yarn-site` classification.

Carried residuals from review round 2 (documentation-only successor; no code change):
- The schema leaves `intendedButNotDeclared` as a bare object. The static checker pins its value in both the contract output and the example, so there is no live gap, but the schema alone does not.
- `REQUIRED_TEARDOWN` in the checker omits `aws_iam_role_policy.emr_ec2_attempt_s3`, `aws_iam_role_policy.watchdog_attempt` and `aws_cloudwatch_metric_alarm.watchdog_missing_invocations`. A consistent move of one of them to a retained list would not be caught. The reviewer accepted this because they carry no hourly cost and the schedule is covered.
- The F1 check refuses any `||` in the `t0_utc` condition. That is strict but safe.

Conditional F-OH4 estimates (P15 worksheet; not a price list and not a budget or credit claim):
- **Source:** `ws2.py` from P15, 720 bytes, SHA-256 `001ff05b91a7019f64680fe419b3da847f4c19606718983ae5f37b6090e1833f`. It was run unchanged, once, offline. The rates in it are P15's inputs and are not verified here against a price list.
- **Inputs:** 3 nodes at USD 0.192 an hour EC2 plus 0.048 an hour EMR; NAT USD 0.045 per started hour and 0.045 per GB processed; public IPv4 USD 0.005 an hour; EBS as (96 GiB root at 0.08 or 0.10 plus 192 GiB data at 0.08) per GiB-month over 730 hours.
- **Scenarios** (cluster hours, infrastructure hours, NAT GB, other USD): normal 1.0, 1.5, 2, 0.05; abort 1.25, 2.0, 5, 0.15; late 2.0, 2.5, 5, 0.30.
- **Results, root at 0.08 then 0.10:** normal USD 0.9891 and 0.9917; abort 1.4145 and 1.4177; late 2.1756 and 2.1809.
- **Leak if nothing is torn down (P15's scenario):** the worksheet gives USD 0.8016 and 0.8042 an hour, about USD 19.2 to 19.3 a day. P15 also divides the USD 25 project cap by that rate, which gives roughly 31 hours. That division is P15's arithmetic on unverified rates. It is a conditional illustration, not a budget, credit or remaining-headroom claim, and it is not an observed cost.
- **Retained S3 (5 GB for 30 days):** USD 0.115.
- **Gaps:** the worksheet lumps S3 requests, logs, Lambda and SNS into one `misc` figure and has no data-transfer line.

Owner-authorized repairs F1 and F9 (carried from the watchdog review):
- **F1:** `var.attempt_intent` now requires `t0_utc` as a whole-second UTC value, `YYYY-MM-DDTHH:MM:SSZ`, with no fraction and no offset. The `timeadd` parse check is kept. The watchdog handler accepts an optional fraction on `t0Utc`, so the HCL is stricter than the handler and compatible with it.
- **F9:** the watchdog's receipt write is now `WriteThisAttemptWatchdogReceiptsCreateOnly`: `s3:PutObject` only on `runs/<attemptId>/receipts/watchdog/*`, and only when the `s3:if-none-match` request header is present and equals `*`. It is narrower than the earlier `receipts/*` and matches the handler's `receipts/watchdog/sweeps/` writes. The exact IAM evaluation of that condition key is unverified; no policy simulation was run. The static checker (check `intent_receipt`, mutations M158 to M162) covers both.

Review repairs (HQ order P12-OHIO-REVIEW-REPAIR):
- **F-OH1:** `local.yarn_site` and the `yarn-site` classification, bound through the contract output, schema, example and checker, with negative controls for worker memory, scheduler maximum, worker vcores, a large increment, a dropped classification and a missing contract field (M149 to M154).
- **F-OH2:** every declared resource is now in exactly one of `cleanup_allowlist` (per-attempt teardown), `retained_resources` (evidence and shared foundation) or the new `retained_support_resources` (idle support). The checker refuses an unlisted, doubly listed or misplaced resource (M155 to M157). Disarming the schedule is never reclamation and follows the verified reclamation of cluster, EC2, EBS, ENI, NAT and EIP. The recurring cost after teardown is S3 storage, noncurrent versions and logs; nothing declared is hourly billed.
- **F-OH3:** the README states the partial encrypted S3 backend with `use_lockfile`, what is pending (bucket, key, region, bootstrap, permissions, recovery) and the difference from `.terraform.lock.hcl`.
- **F-OH4 (partly done):** the root volume is declared by size only. Its type was not observed, so the contract now carries `observedType: null` and prices the root at the higher plausible default until observed. P13 record 011 (SHA-256 0fb540d3acc2dd035dfefed52840ea23a042d54f19a712bf53ebcdf49fb8f63e, read and hash-verified) is reconciled below. **P15's worksheet is incorporated only as the conditional, unverified estimates in the section above. The HCL, the contract and the schema state no price, and no price list was checked.**

Record 011 reconciliation: Terraform creates the cluster only (`aws_emr_cluster.b2` declares no steps and ignores externally added ones). The operator or P13 submits steps under a distinct authorization, and a step with an uncertain submission (`STEP_UNKNOWN`) is never resubmitted automatically. P12 declares no RunJobFlow-style submission path. Record 011's open items U-1 to U-8 are not closed here; U-1 (this successor) and U-2 (backend) are now described but unresolved.

## Prerequisite map

| Area | In the candidate | Still needed or unverified |
|---|---|---|
| Subnet and egress | VPC, two private subnets, one public subnet, one temporary same-AZ NAT with EIP, S3 gateway endpoint | EIP and NAT quota in us-east-2; real AZ names. NAT does not restrict destinations. |
| IAM and PassRole | EMR service role, EC2 instance profile, PassRole and platform-read policies, watchdog and scheduler roles | account permission to create these roles; whether the EMR service-linked role exists |
| Backend, state, lock | a partial encrypted S3 backend with `use_lockfile`; no bucket, key or region pinned; README states one state object per environment, account and Region | the physical bucket, key, region, bootstrap, permissions and recovery are open decisions; the provider lock file `.terraform.lock.hcl` is a different thing and does not exist yet |
| Operator and emergency termination | P13 watchdog (Lambda, Scheduler, SNS) with the t0+55 min cutoff; human termination fallback | Lambda, Scheduler and SNS permissions; verified notification recipient; watchdog package not produced; watchdog freeze-5 reviewed separately |
| Budget | a USD 25 monthly budget with 40, 60 and 80 percent actual alerts was reported from screenshots | email verification and cumulative headroom unproven |
| Capacity and release | `emr-7.14.0`, `m5.xlarge` | availability in the chosen us-east-2 AZ and release support are unverified |
| J11 and localizer | accepted J11 locator and inventory, freeze-5 localizer reused unchanged | not re-reviewed here |

## Expected resource set if every toggle were enabled (not a plan)

The HCL declares 63 resources of 30 types: 1 VPC, 3 subnets, 3 route tables and associations, 2 routes, 1 internet gateway, 1 NAT gateway, 1 EIP, 1 S3 gateway endpoint, 3 security groups with 16 rules, 1 EMR cluster, 4 IAM roles with 1 instance profile, 6 inline policies and 1 attachment, 1 Lambda with its invoke config, 1 Scheduler schedule and group, 1 SNS topic and 1 subscription, 1 log group, 3 alarms, and 1 S3 bucket with versioning, encryption, public-access block and policy. By the contract lists: 13 resources are the per-attempt teardown (the cluster, the attempt S3 policy, the NAT gateway, its EIP, the egress subnet, route table, routes, association and internet gateway, the missing-invocation alarm, the attempt watchdog policy and the schedule). 19 are retained evidence and foundation (the B2 bucket with versioning, encryption, public-access block and policy, the log group, the SNS topic, the VPC, private subnets and route tables, the S3 endpoint, the three security groups, two EMR roles and the instance profile). 31 are retained idle support (watchdog roles and policies, the Lambda and its invoke config, the schedule group, two alarms, the subscription, security group rules, private associations and EMR role policies). The B2 bucket has `prevent_destroy` and `force_destroy` false. The checker enforces that these three lists partition all 63. No plan was run, so this is a count from the source files, not a Terraform result. Create, destroy and replace lists come only from a separately approved plan.

## Not covered

The vector root `infra/terraform` is not changed. Its region, the 512-dimension Titan V2 index and the fingerprint binding are separate P12 work. The real model quota and access, deployment, and any account change remain open and need the owner's separate approval.
