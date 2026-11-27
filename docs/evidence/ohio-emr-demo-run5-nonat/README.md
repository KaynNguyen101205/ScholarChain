# Ohio EMR demonstration, run 5 (Spark only, NAT-less network)

**Result: one bounded EMR run completed (observed).** Spark `CollabGraphJob` and then the R4 verifier ran on Amazon EMR 7.14.0 in `us-east-2` (3 x m5.xlarge) in a **private subnet with no internet route**. Both steps finished `COMPLETED` and the cluster ended on its own (`TERMINATED`, reason `ALL_STEPS_COMPLETED`).

## Why a new root

Runs 1 to 3 used `infra/emr-b2/demo-single`, which creates an internet gateway, an Elastic IP and a NAT gateway. An organization service control policy (`p-udj9vpmu`) now explicitly denies `ec2:CreateNatGateway`, and run 4 was blocked by it twice (`docs/evidence/ohio-emr-demo-run4-blocked/`). The policy was **not** worked around. The new root `infra/emr-b2/demo-nonat` has no NAT gateway, Elastic IP, internet gateway or default route. It uses five interface VPC endpoints (`elasticmapreduce`, `sts`, `ec2`, `monitoring`, `logs`) plus the VPC's existing S3 gateway endpoint. It is protected by a plan-time precondition that fails if the private route table gains a default-style route, and the evidence script records the route table and the endpoints (`private-route-table.json`, `vpc-endpoints.json`: 2 routes, none default-style). An independent review (REQUEST_CHANGES, then APPROVE) preceded the apply.

## What ran and what did not

| Part | Where it ran |
|---|---|
| Spark `CollabGraphJob` (graph, communities, bridges, evidence) | **EMR, observed** (this folder) |
| Spark R4 edge-evidence verifier | **EMR, observed** (this folder) |
| Hadoop MapReduce parsing and entity resolution | Not part of this run (see run 6 for the local-runner chain on EMR) |
| REST query services | Not run against this graph; the services use synthetic fixtures |
| Neptune, DynamoDB, S3 Vectors, Bedrock | Not observed on AWS |
| 10K and 50K scale runs | Not run on AWS (local only, see the README) |

## Observed numbers

| Item | Value |
|---|---|
| Cluster | `j-01106673AXP9845E3ET`, created 2026-11-26 18:32 CST, ended 18:43 CST, `ALL_STEPS_COMPLETED` |
| Plan | 10 resources to add, checksum `b5b0c98bb1e21a861a440518846cb39d156fa0e736538a5a5c8d978e0aae506f`, owner-typed apply |
| Graph run id | `run-5ae2e9265cd8c3e1d688324fe6311030`, status `COMPLETE`, evidence class `REAL_SAMPLE_DERIVED` |
| Graph | 12 nodes, 14 edges, total weight 14, one window `1973-2022` |
| Works / mentions | 10 works (10 valid, 0 rejected), 25 mentions (25 valid, 12 accepted, 13 not accepted) |
| Output readback | tables written and read back with 0 differing rows; publication `verified: true`, no unexpected files |
| R4 | `PASS`: 14 of 14 edges verified, 0 failed, 0 orphan evidence keys, 0 violations |
| Step times (CST) | graph about 2 min 53 s; R4 about 1 min 18 s |
| Outputs read | 45 files, 259,220 bytes |
| Evidence check | `scripts/emr-demo-evidence.sh --root demo-nonat`: `DEMO PROVEN`, 11 of 11 checks OK |

The Spark jar (`04f18244...`) and the inputs are the same as in run 3. These counts equal the small local sample run; equal counts do not by themselves establish identical input bytes. The graph is very small, so the run shows that the pipeline runs on EMR without internet access, not scale or performance.

## Files

- `EVIDENCE.json`, `private-route-table.json`, `vpc-endpoints.json`, `collab-graph-run-manifest.json`, `r4-verification-summary.json` (redacted).

**Redaction.** The AWS account identifier is replaced by `<ACCOUNT_ID>`; this changes the bytes of four files:

| File | SHA-256 of the original | SHA-256 of the copy here |
|---|---|---|
| `EVIDENCE.json` | `80eaf151428ca121e3f98d245effdc8cf4a5013387fd477e03748bd25471fec6` | `1912ac5efaad0b27bf9f5ec281e94e1aedd765a7877fb3993e380f6239c6e72b` |
| `private-route-table.json` | `cc9757e9cac70f83f1cba93286fc2bbc958b6871b1d87f56d681cde8de9e07b3` | `9151753d5fe326890ad1d9bd97f60e0525263407b151e44960d5fbb9281b747e` |
| `vpc-endpoints.json` | `b28595eaee89d5dd48023567c445578c8a91508151795e85436e5e2660d43932` | `ad777407b6bbeef949d9331d71160824182d64075ae65b2bb901cad045f2f941` |
| `collab-graph-run-manifest.json` | `0ff5f29d73df74ecf2bb7634e5d6654b7fc6f4c1d7fe392fd0eead7f07f286fe` | `62c63ecf2e23509a69e3b2a90a62a70a09a4bef5c576a0daabcb5cee19af2fbf` |
| `r4-verification-summary.json` | `fd14d4ee29112b8364dbd33e3d5d9f66d9e95658ab6ee95d07c056b5cb5b273e` | unchanged |

The R4 summary records the original manifest hash, which therefore does not match the redacted copy.

## Not verified

The interface endpoint list was a judgement; the run shows it was sufficient for these two steps, not that every endpoint is needed. Cost: no bill exists; the estimate is under about 1 USD for the cluster plus about 0.05 USD per hour for the endpoints until the owner-typed teardown, which was run afterwards.

## How to reproduce

Root `infra/emr-b2/demo-nonat` (its `README.md` has the stop design, the 20-minute owner watcher and the teardown): `scripts/emr-demo-preflight.sh --root demo-nonat ...`, plan with `-out`, human-typed apply, `scripts/emr-demo-evidence.sh --root demo-nonat ...`, human-typed destroy. Every command that changes AWS needs a human.
