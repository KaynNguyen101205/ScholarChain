# Ohio run 10 (2026-11-27): Hadoop output feeds Spark, plus Voyage, Neptune Analytics and REST, one command

Run id `ohio-demo-20261127-10`, graph run `run-c022368a3d67b7185f882a9551083725`, EMR root `infra/emr-b2/demo-h2s`
(account number masked). The owner typed the command; the driver is `scripts/ohio-e2e.py`
(runbook: [docs/ohio-e2e-runbook.md](../../ohio-e2e-runbook.md)). Run 10 is the first run that carried every stage in one invocation.

## What happened, in order
| Step | Observed |
|---|---|
| Preflight, 09:02Z | Account, credentials, saved-plan checksums, an access token with enough time left, and AWS clean. |
| EMR, 09:02Z to 09:19Z | One apply of the saved plan (10 resources). One primary node (`m5.2xlarge`). Steps in order: Hadoop chain, a J01-on-YARN step, localize, Spark graph, R4. The cluster ended `ALL_STEPS_COMPLETED` (the YARN step is described below). |
| Evidence | `scripts/emr-demo-evidence.sh --root demo-h2s --spark-from-hadoop --yarn-j01`: demo verdict **PROVEN, 23 of 23 checks** ([emr-evidence.json](emr-evidence.json)): the Spark steps' arguments point at the Hadoop chain's own export and resolution run of this run, the graph manifest is COMPLETE and the R4 summary is PASS. |
| Teardown | The EMR root was removed by the driver (0 clusters, 0 endpoints afterwards). |
| Store | Store plan applied (4 resources), items loaded, read-back query OK. |
| Voyage | 2 new S3 Vectors indexes, `voyage-4-lite` embeddings (512 dimensions, 5,233 tokens, about 0.0001 USD at list price), a natural-language query with 3 results. |
| Neptune Analytics | One graph created, loaded, 4 queries (counts OK: sample, coauthors, neighbors, evidence), then removed by the driver. |
| REST | The demo script of the Python gateway ran (`rc=0`). Pipeline status OK ([e2e-report.md](e2e-report.md), [e2e.log](e2e.log), [rest-demo.txt](rest-demo.txt)). |

## The YARN attempt (a failure, kept as evidence)
The J01 job (`DblpExtractJob`) was submitted as a real MapReduce job to YARN on the same cluster through `YarnDblpExtractRunner`. **It did not run.** The step failed after 8 seconds with
`NoClassDefFoundError: software/amazon/awssdk/core/exception/SdkException`, raised while the client JVM loaded the filesystem class of the `s3://` scheme ([yarn-step-stderr-excerpt.txt](yarn-step-stderr-excerpt.txt)). No YARN application was submitted (the application list in the evidence is empty). The YARN verdict in `emr-evidence.json` is `NOT_PROVEN`, and the step is configured `ActionOnFailure=CONTINUE`, so it did not stop the Hadoop to Spark run. The cause is the client class path (the AWS SDK v2 classes were missing); the Terraform of the step was changed afterwards to add the SDK and EMRFS directories (commit "YARN step puts the AWS SDK and EMRFS directories on the client class path"). That change has not been run on AWS.

## Cost
About 0.19 USD by the driver's formula (cluster hours at 0.72, endpoints 0.05 per hour, Neptune 0.48 per hour; an estimate, not a bill; no bill was read). Voyage about 0.0001 USD, reported separately.

## Limits (read these before claiming anything)
- Hadoop ran as local runners on the single EMR primary node (not YARN). The only YARN job of the run failed, see above.
- The loads, the embeddings, the Neptune load and the REST demo are driven from the owner's machine, not by AWS compute. The REST gateway is the separate Python gateway, not the Scala services.
- No bill and no video. The count in `docs/demo-status.md` is unchanged.
- The store and the Voyage indexes of run 10 still exist when this file is written (teardown is owner-typed).
