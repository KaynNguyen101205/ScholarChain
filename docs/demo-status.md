# Demo status, as of 2026-11-23

**Update 2026-11-28 (supersedes the dated table below where they differ).** The table and the statements below were written on 2026-11-23, before any
AWS run. Since then: a small real Ohio pipeline ran end to end on AWS (runs 10, 11, 21, 23; run 23 carried all seven Hadoop stages as 16 YARN
applications on one EMR node, evidence PROVEN, DynamoDB 73 items, Voyage embeddings, Neptune Analytics counts OK and removed, REST demo); the Spark graph and R4
ran on EMR for the 10K and 50K inputs (RUN-18 and RUN-19, R4 21/21 and 171/171). Evidence: `docs/agent-runs/phase-14/ohio-e2e-20261127/` and
`docs/evidence/`. Still true: the three recordings are not verified (links stay PENDING until each recording is checked), one EMR node only, no
elasticity or scale-out measurement, Hadoop at 10K and 50K ran locally (a default-off EMR step for the 10K Hadoop stages in `scale/` ran on AWS in run 28 on 2026-11-28, 17:33 to 17:55 UTC, report `PIPELINE OK`; LocalJobRunner on the EMR node, not YARN; evidence in `docs/evidence/run28-c10k-hadoop-on-emr/`; Hadoop at 50K stays local), and the REST gateway is the Python demo over the real stores, not the Scala services.


The owner-requested demonstrations are a small real Ohio run, an approximately 10K-work run and an approximately 50K-work run, each on AWS with an HTTP query and a screen recording (source: [final report, Section 5](../reports/final-report.md)). **0 of 3 meet every evidence item; the small Ohio demonstration is PARTIAL** (run 3, below). A table row changes from PENDING only when every evidence item in its row exists and is linked here. Source readiness, local runs and attempt recordings do not change it.

| Demo | Status | Evidence required before it may be marked complete | Evidence present now |
|---|---|---|---|
| Small real Ohio | PARTIAL (run 3, 2026-11-26: Spark graph and R4 completed on EMR, `DEMO PROVEN`; items 4, 6 and 7 below are missing; the scheduler-based attempts O4 to O33 stopped, see [attempt history](attempt-history.md)) | 1. Release identity (tag or SHA) and run ID. 2. Input and output inventories with counts and SHA-256. 3. Graph COMPLETE and R4 PASS receipts for this run. 4. Actual ingestion receipt and the same-request HTTP response (`POST /v1/query`, then evidence and explain endpoints). 5. Start and end UTC, elapsed time, utilization and allocation. 6. Gross cost from the actual bill. 7. Video file path, duration and SHA-256, verified to contain the query. 8. Teardown readbacks and before/after resource inventories. | Present for run 3: item 3 (graph COMPLETE and R4 PASS receipts), and items 1, 2, 5 and 8 in part (run id, manifest counts and output digests, step start and end times, teardown checked by read-only inventories that are not saved as readback files). Missing: item 4 (no HTTP query), item 6 (no actual bill; cost is an estimate) and item 7 (no video). See [evidence/ohio-emr-demo-run3/](evidence/ohio-emr-demo-run3/README.md). Retained and not a demo: a 94-second recording of the stopped O6 attempt (no query evidence). |
| About 10K real works | PENDING (not started; preparation expired) | The same eight items; the actual work count and actual vector count reported separately (target up to 10,000 meaningful vectors, shortfall explained); representative ingestion and retrieval; bounded elasticity evidence (scale-out and scale-in observations, not two fixed configurations). No reuse of Ohio footage or receipts. | Two admitted program publications for execution `scale-c10k-20261123-03` only. No data processing, no query. Local J09 baseline of 26.017 s is not an AWS result. |
| About 50K real works | PENDING (source preparation only; no allocation, no run) | The same eight items, plus a supported comparison against the 10K run with input and processing logic held fixed. No extrapolated timings, quality or cost. | None. Local J09 baseline of 89.060 s is not an AWS result. |

## Local fallback video (not an AWS demonstration)

`local-demo-20261123-03.mp4` (11,575,584 bytes, SHA-256 `3f13e19bb530e493033e153db468d5492eabe26d539e04ca633b4acfe463b7bc` per its manifest in the HQ coordination directory, outside this repository) is a rendered replay of one real captured local session: Hadoop local runner chain on a 10-record real DBLP sample, local Spark graph build (Graph COMPLETE, 14 edges), R4 verifier PASS 14/14, then a local REST query, evidence and explain calls that run on **synthetic fixture data**. It uses no AWS service. It does not change the count: **0 of 3 AWS demonstrations are complete.** Link: to be supplied by the author.

O8 outcome (2026-11-24): failed before compute; see [attempt history](attempt-history.md). 

O9 and O10 outcomes (2026-11-24, genuine AWS, Ohio; source: HQ `phase-routing.md` and `O11-B9-STATUS.md`, outside this repository; account identifier omitted). Neither is a demonstration, and the count stays **0 of 3** (small Ohio, fresh 10K, 50K). No EMR cluster was created.

- O9: failed before ARM. Intent was published to S3, then admission failed on a hard-coded cap of 5 versus 24 in the run authority (defect, fixed). No later stage ran.
- O10: preclock rebind, intent publication and admission, ARM plan (independent review APPROVE) and the first real ARM apply (3 resources: role policy, scheduler schedule, CloudWatch alarm). It stopped at the one-shot ack observation, run about 30 s before the first scheduled invocation's REPORT was queryable. No NAT or cluster created.
- O10 retirement: ARM schedule and alarm retired by an approved delivery plan and apply. The IAM role policy could not be retired because the 60-minute RETIRE financial window closed (remaining as of the 15:50Z log entry).
- O11 (ohio-k, 2026-11-24): preclock plan and apply ADMITTED, including removal of the O10 residual IAM role policy; intent published and admitted; the watchdog-arm plan was refused by the parent-projection 'inline inventory/order' check (cached inline policy list still named the deleted policy). Nothing costly was created; no EMR cluster. O12 is in preparation, with no outcome.
- Cost: spend approximately 0; cumulative booked ceilings 38.10 USD of 60 gross / 48 stop (caps, not bills).
- The pipeline is shown only by local and emulator evidence (local-fallback, local-scale and emulator videos).

Additional local evidence (2026-11-24, outside the repository, in the HQ coordination directory; none of it AWS): the narrated versions of the local demo and guard-probe videos, a local 10K and 50K Spark graph demonstration (10K run 82 s and 50K run 127 s, both COMPLETE, readback ACCEPTED, R4 PASS 21/21 and 171/171 edges, very sparse graphs, gates G1 to G6 open) and an AWS Emulator optional-bonus demonstration. Hashes and caveats are in the [final report](../reports/final-report.md), "Status as of 2026-11-24". They do not change the count of 0 of 3.

## Rubric demonstration items (22) that depend on these runs

Items 11 to 15 (Neptune query, DynamoDB record, S3 Vectors query, API query, evidence and explain endpoints), 18 to 22 (Terraform plan or deployed evidence, CloudWatch elasticity dashboard, scale-out and scale-in, failure and recovery, cleanup inventory) cannot be shown until at least one row above completes. Items 1 to 4 and 8 can be shown from the repository (see [demo script](demo-script.md)). Rubric source: `~/cs441-reference/course-project/README.md`, "Demonstration requirements".

## Video links

| Demo | Link | Verified |
|---|---|---|
| Small real Ohio | PARTIAL (run 3) | No |
| About 10K real works | PENDING | No |
| About 50K real works | PENDING | No |

## Update 2026-11-26: later EMR attempts (sources outside this repository)

The count of demonstrations meeting every evidence item stays **0 of 3** (small Ohio is PARTIAL, see the section below). After O11, real EMR clusters were created in O24, O27, O30 and O32; none of those scheduler-based attempts produced a completed demonstration and no Hadoop or Spark job ran on EMR in them. O30 and O32 created the stack and cluster inside the stage window, but post-create admission did not complete (in O32 the create route never wrote the host receipt file the admission step requires). O33 was stopped at the watchdog ARM stage by an explicit deny in an AWS Organizations service control policy on creating the EventBridge Scheduler schedule (the same call had succeeded in O32); no cluster was created. After each attempt the account was returned to its 51-row baseline by owner-run reviewed infrastructure plans (latest state serial 151). Full per-attempt statement, closeout hashes and caveats: README section "EMR cluster attempts O28 to O33". A separate single-run EMR demonstration that does not use any scheduler then ran three times (runs 1 and 2 failed, run 3 completed the Spark graph and R4 steps): see the section below.

## Update 2026-11-26 (later): single-run EMR demonstration, Ohio run 3

Evidence and full history: [evidence/ohio-emr-demo-run3/](evidence/ohio-emr-demo-run3/README.md). Root: `infra/emr-b2/demo-single`; checks: `scripts/emr-demo-preflight.sh`, `scripts/emr-demo-evidence.sh`. Every apply and teardown was typed by the owner.

| Item | Observed |
|---|---|
| Cluster | EMR 7.14.0, 3 x m5.xlarge, `us-east-2`, ended by itself (`TERMINATED`, `ALL_STEPS_COMPLETED`); the owner then removed the temporary network resources and read-only checks showed no NAT gateway, Elastic IP or cluster left |
| Spark graph step | `COMPLETED`, about 2 min 48 s; manifest `COMPLETE`, run `run-496649061ce9fa5ad3588939d244e2ab` |
| R4 step | `COMPLETED`, about 1 min 22 s; summary `PASS`, 14 of 14 edges verified |
| Counts | 10 works, 25 mentions (12 accepted), 12 nodes, 14 edges, 18 tables written and read back with no differences |
| Evidence script | `DEMO PROVEN`, 11 of 11 checks OK |
| Earlier runs on the same root | run 1 failed at 60 s (non-UTF-8 JVM locale), run 2 failed at 246 s (Spark join ambiguity on EMR Spark); both fixed, see the evidence README |

Run 4 (optional Hadoop step) was blocked at apply, twice, by an organization SCP deny on `ec2:CreateNatGateway` (new since run 3); no cluster ran: [evidence/ohio-emr-demo-run4-blocked/](evidence/ohio-emr-demo-run4-blocked/README.md). It was resolved by moving to a NAT-less root (below).

Not shown by run 3 (some of it shown later, see the updates below): distributed (YARN) Hadoop MapReduce, an HTTP query on this graph, Neptune, DynamoDB, S3 Vectors, Bedrock, scale (10K and 50K have not run on AWS), an actual bill and a screen recording. The status of the small Ohio row stays PARTIAL until those items exist.

## Update 2026-11-27: NAT-less EMR root, runs 5 and 6

Because the organization SCP now denies `ec2:CreateNatGateway`, a new root `infra/emr-b2/demo-nonat` runs the same cluster in a private subnet **without** NAT, Elastic IP, internet gateway or default route, using five interface VPC endpoints (`elasticmapreduce`, `sts`, `ec2`, `monitoring`, `logs`) and the existing S3 gateway endpoint. The policy was not worked around. Every apply and destroy was typed by the owner. Checks: `scripts/emr-demo-preflight.sh --root demo-nonat`, `scripts/emr-demo-evidence.sh --root demo-nonat`.

| Run | Evidence | Observed |
|---|---|---|
| 5 | [evidence/ohio-emr-demo-run5-nonat/](evidence/ohio-emr-demo-run5-nonat/README.md) | Spark graph (about 2 min 53 s) and R4 (about 1 min 18 s) `COMPLETED`, `ALL_STEPS_COMPLETED`, R4 `PASS` 14 of 14, `DEMO PROVEN` 11 of 11 checks |
| 6 | [evidence/ohio-emr-demo-run6-hadoop/](evidence/ohio-emr-demo-run6-hadoop/README.md) | Hadoop chain (7 runners, 1 min 16 s, first), Spark graph and R4 `COMPLETED`, `DEMO PROVEN` 19 of 19 checks |

Spark graph and R4 on EMR PROVEN (runs 3, 5, 6); Hadoop local-runner chain on the EMR primary node PROVEN in run 6 (local MapReduce on the EMR master, not YARN-distributed); REST services, Neptune, Bedrock and 10K/50K not run on AWS (the DynamoDB and S3 Vectors store-and-query step is recorded in the next section). The Hadoop step runs the MapReduce runners in `LocalJobRunner` mode on the primary node (`modules/hadoop` is written for the local runner); its output is not the input of the Spark steps in the same run. The status of the small Ohio row stays PARTIAL: there is still no HTTP query on this graph, no actual bill and no screen recording of the run.

## Update 2026-11-27 (later): store-and-query step on AWS (DynamoDB and S3 Vectors)

Evidence: [evidence/ohio-store-and-query/](evidence/ohio-store-and-query/README.md). Root: `infra/emr-b2/demo-store`; scripts: `scripts/ohio-store-prepare.py`, `scripts/ohio-store-load.py`, `scripts/ohio-store-query.py`. The owner typed the apply and the load; read-only queries were run afterwards.

| Item | Observed |
|---|---|
| Terraform | 4 added (DynamoDB table, S3 Vectors bucket, two indexes of 512 dimensions, cosine), plan checksum `e41d1a7ce8d2b7dee288bb3bceefada500876c498d38c033e36c3f7bd585cf76` |
| Load | 73 DynamoDB items and 17 vectors (12 researcher, 5 community) from graph run `run-941471ea7036c3e89b70294d35e29fe3`; a first attempt failed before any write (missing `botocore[crt]`) |
| Read back | DynamoDB count 73; vector counts 12 and 5; items carry run id, mapping policy version, evidence class and content hash; a vector query with the full text of one researcher returned that researcher first at distance 4.41e-06 |

What this does and does not show. Together with runs 3, 5 and 6 the following chain was observed on AWS, step by step: Hadoop local-runner chain on the EMR primary node (run 6, not YARN-distributed, its output is not the input of the next steps) and Spark graph and R4 on EMR (run 6), outputs in S3, then a DynamoDB and S3 Vectors load and query of those Spark outputs. The vectors are deterministic and not semantic (`deterministic-fixture-v1`, no Bedrock), so the vector query shows storage and retrieval mechanics, not semantic search. The load and the queries were run by scripts, not by a deployed service: **no REST service ran on AWS, Neptune was not used, Bedrock was not used, and 10K and 50K did not run on AWS.**

Against the eight evidence items of the small Ohio row: item 3 (graph COMPLETE and R4 PASS receipts) is present for runs 3, 5 and 6; items 1, 2, 5 and 8 are present in part as before, and the store step adds counts for the storage tier (73 items, 17 vectors); **item 4 is still missing** (there was no `POST /v1/query` through a service, only direct script reads), as are item 6 (no actual bill) and item 7 (no video). The small Ohio row therefore stays **PARTIAL**, and the count stays **0 of 3**. Of the rubric demonstration items 11 to 15, a DynamoDB record and an S3 Vectors query now exist as script-based evidence (items 12 and 13 in part); the Neptune query, the API query and the evidence and explain endpoints do not. The table and the vector bucket were still present when this was written; the owner removes them with a reviewed destroy plan after the screen recording.

## Update 2026-11-27 (late): REST gateway, Neptune Analytics, Voyage embeddings

Further observed on 2026-11-27, with details, transcripts and limits in [the addendum](evidence/ohio-semantic-graph-api/README.md): a separate Python REST gateway answered `POST /v1/query` and four read routes from the real DynamoDB table and S3 Vectors bucket (11 live read-only calls, provenance in every answer); an Amazon Neptune Analytics graph was created, loaded (`COUNTS OK`, 12/5/14/14/12/28) and queried, then destroyed; Voyage `voyage-4-lite` embeddings (17 vectors, one API call of 5,221 tokens) replaced the deterministic vectors in new indexes and a natural-language query was answered, because Bedrock quotas in this account are 0 (the owner reports the instructor allows Voyage). Not shown: the Scala services on AWS, a single automated chain, YARN (source and 6 local tests only), 10K and 50K on EMR, a bill, a video. The small Ohio row stays PARTIAL and the count stays 0 of 3.

## Update 2026-11-27 (run 07): one-command pipeline

Run 07 (2026-11-27, ohio-demo-20261127-07) ran the EMR steps (Hadoop local runners, Spark graph, R4: DEMO PROVEN, 18 of 18 checks) and then, through the one-command driver `scripts/ohio-e2e.py`, the store load (73 DynamoDB items, 17 vectors), Voyage embeddings (12 + 5 vectors) and the REST demo, all verified read-only afterwards. The EMR result was adopted by the driver after a fixed script defect, Neptune Analytics was skipped, and the limits (no YARN, Hadoop output not Spark input, loads driven from the owner's machine, no bill, no video) are in [the run 07 record](evidence/ohio-e2e-run07/README.md). The count stays 0 of 3.

## Update 2026-11-27 (run 09): Hadoop output feeds Spark

Run 09 (2026-11-27, ohio-demo-20261127-09) ran from one command: the EMR steps Hadoop, a localize step, the Spark graph and R4 (23 of 23 checks, DEMO PROVEN), where the Spark steps read the Hadoop output of the same run, then the store load (73 items) and the REST demo. Voyage and Neptune were skipped in that run. Limits (Hadoop as local runners on one node, loads driven from the owner's machine, no bill, no video) are in [the run 09 record](evidence/ohio-e2e-run09/README.md). The count stays 0 of 3.

## Update 2026-11-27 (run 10): every stage in one command

Run 10 (2026-11-27, ohio-demo-20261127-10) carried every stage in one command: the EMR steps (Hadoop local runners, Spark graph reading the Hadoop output of the same run, R4; 23 of 23 checks, DEMO PROVEN), the store load, Voyage embeddings (3 results), a Neptune Analytics graph (loaded, queried, removed) and the REST demo. A J01-on-YARN step failed in 8 seconds on a missing AWS SDK class (no YARN application ran); that failure and its limits (Hadoop as local runners, loads driven from the owner's machine, no bill, no video) are in [the run 10 record](evidence/ohio-e2e-run10/README.md). The count stays 0 of 3.

## Update 2026-11-27 (run 11): J01 on YARN

Run 11 (2026-11-27, ohio-demo-20261127-11) repeated the EMR part after the class path fix: the J01 job ran as a real MapReduce application on YARN (`application_1795773032049_0001`, FINISHED/SUCCEEDED, output line counts equal to the local runner's), and the demo stayed PROVEN 23 of 23. Only J01 ran on YARN; the other Hadoop stages remain local runners. See [the run 11 record](evidence/ohio-e2e-run11/README.md).
