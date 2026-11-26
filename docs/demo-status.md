# Demo status, as of 2026-11-23

The owner-requested demonstrations are a small real Ohio run, an approximately 10K-work run and an approximately 50K-work run, each on AWS with an HTTP query and a screen recording (source: [final report, Section 5](../reports/final-report.md)). **0 of 3 are complete.** A table row changes from PENDING only when every evidence item in its row exists and is linked here. Source readiness, local runs and attempt recordings do not change it.

| Demo | Status | Evidence required before it may be marked complete | Evidence present now |
|---|---|---|---|
| Small real Ohio | PENDING (attempts O4 to O10 stopped before compute; 0 of 3 demonstrations complete; see [attempt history](attempt-history.md)) | 1. Release identity (tag or SHA) and run ID. 2. Input and output inventories with counts and SHA-256. 3. Graph COMPLETE and R4 PASS receipts for this run. 4. Actual ingestion receipt and the same-request HTTP response (`POST /v1/query`, then evidence and explain endpoints). 5. Start and end UTC, elapsed time, utilization and allocation. 6. Gross cost from the actual bill. 7. Video file path, duration and SHA-256, verified to contain the query. 8. Teardown readbacks and before/after resource inventories. | None for items 1 to 8. Retained and not a demo: a 94-second recording of the stopped O6 attempt (no query evidence). |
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
| Small real Ohio | PENDING | No |
| About 10K real works | PENDING | No |
| About 50K real works | PENDING | No |

## Update 2026-11-26: later EMR attempts (sources outside this repository)

The count stays **0 of 3**. After O11, real EMR clusters were created in O24, O27, O30 and O32; none produced a completed demonstration and no Hadoop or Spark job ran on EMR. O30 and O32 created the stack and cluster inside the stage window, but post-create admission did not complete (in O32 the create route never wrote the host receipt file the admission step requires). O33 was stopped at the watchdog ARM stage by an explicit deny in an AWS Organizations service control policy on creating the EventBridge Scheduler schedule (the same call had succeeded in O32); no cluster was created. After each attempt the account was returned to its 51-row baseline by owner-run reviewed infrastructure plans (latest state serial 151). Full per-attempt statement, closeout hashes and caveats: README section "EMR cluster attempts O28 to O33". A single-run EMR demonstration that does not use any scheduler is being prepared (planned; nothing applied; not counted).
