# Incident record: failed Ohio runs, 2026-11-26 to 2026-11-29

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
| I-9 | 2026-11-29 | run 36, first attempts | the driver refused at preflight ("account was not verified: no cloud action taken") | the submission copy of the driver and the Terraform defaults carry a placeholder account number; the real values were not set (one refused attempt is preserved in the run notes; the owner's notes say the preflight failed more than once) | real account and bucket supplied locally in the scratch copy and through `TF_VAR_account_id` (the edit is not committed) | nothing created on AWS |
| I-10 | 2026-11-29 | run 36 | the EMR cluster went to BOOTSTRAP_FAILURE about four minutes after the apply ("Master instance failed attempting to download bootstrap action 1 file from S3") | `bucket_name` in `demo-h2s/variables.tf` also had a placeholder default and `TF_VAR_bucket_name` was not set, so the saved plan pointed at a bucket that does not exist; the plan reviewed by the orchestrator had its digits masked, which hid it | `TF_VAR_bucket_name` set, and the three saved plans checked for the placeholder (must be 0 occurrences) before any driver command | driver cleanup ran by itself (destroy rc 0, "remaining: none"); no store or graph was created; run 37 PROVEN |
| I-11 | 2026-11-29 | run 38 (preparation only) | plan creation stopped with "Invalid value for variable" and the login command was refused | the owner's shell had `AWS_PROFILE` set to the credential-process profile, so the login targeted that profile and failed; the session had expired and the account variable came back empty | login on the base profile; run suffix 39 used instead of 38; a check requires a 12-digit account before planning | no driver command was run, nothing applied; run 39 PROVEN |

## Lessons recorded

- A saved Terraform plan is one-shot per run id, so each retry needs a new suffix and plan.
- Failures were found by the driver's own evidence checks, not by inspecting the console; a run only counts as PROVEN when the evidence script says so.
- Credential expiry and organisation policy changes are outside the project's control; the project's rule is to stop and report, not to bypass.

## Run 26 (about 10K with the Hadoop step on the EMR node), 2026-11-28

- **Result recorded by the driver: FAILED.** All three Spark steps and the extra Hadoop step (`demo-scale-hadoop`, COMPLETED, 4 min 47 s) finished on the cluster. The driver then stopped at its evidence check: `emr-demo-evidence.sh` returned rc=2 with `--scale-hadoop-command-file needs --scale-label c10k` although `--scale-label c10k` was passed. Cause: an `elif` in the argument check applied also when a scale label was present. The fault was in the new 10K step code (patch 3) and had not run live before.
- **Cleanup:** the driver's failure path destroyed the EMR root from its saved plan. After it, the account showed 0 active EMR clusters and 0 available NAT gateways; the run's DynamoDB table and vector index stay until the owner-typed destroy of `e2e26/store`.
- **Repair:** one condition changed (`&& [ -z "$SCALE_LABEL" ]`), commit `e58b802`; by hand, a call with the label passes the argument check and a call without it is still refused.
- **Re-check after the run (not part of the driver report, which stays FAILED):** the read-only evidence script was run again on the terminated cluster with the repaired script and printed `DEMO PROVEN` (15 checks OK; graph manifest COMPLETE; R4 PASS). This is a later check of the same retained evidence. It does not turn run 26 into a PIPELINE OK run.

## Run 29 (about 10K with every stage after the Spark graph), 2026-11-28

- **Login lost during the EMR stage.** From 23:22 UTC the AWS CLI could not read the login's credentials (`AWS_ERROR_CAL_UNSUPPORTED_KEY_FORMAT`) and every cluster poll failed. The owner logged in again in a second terminal without stopping the driver; the polls recovered and the EMR stage ended `emr-demo-evidence.sh` rc=0 at 23:37 UTC, with the EMR root destroyed from its saved plan at 23:40.
- **Stages after EMR on the 10K graph:** `fetch_prepare` and `store` (138 DynamoDB items, 34 researcher and 19 community vectors prepared; read-back rc=0) succeeded for the first time at this scale.
- **`embed` failed:** `ohio-embed-load.py` stopped with `voyage request failed after 5 attempts (HTTP 429)` at 23:45 UTC. The 53 texts went out as one request (the client sent up to 128 per request) and no wait of the 1 to 8 s backoff can help a request that is itself over a rate limit. Reading of the cause, not verified with the provider: run 25 sent 17 texts for 5,197 tokens, so 53 texts are about 16,000 tokens, above the 10,000 tokens a minute that an account without a payment method is allowed; the key's actual plan was not inspected.
- **Driver cleanup:** the failure path ran; the store and embed indexes stay by design (owner-typed destroy). No Neptune graph had been created yet.
- **Repair:** the Voyage client now sends 12 texts per request with a 25 s pause between requests (`VOYAGE_BATCH`, `VOYAGE_GAP_S` in `scripts/ohio_embed_providers.py`); the batching test was changed to the new size and to check the pause; 205 script tests pass. The run is resumed with `--resume` so that the finished EMR, fetch and store stages are not repeated.
- **Resumed (23:54 UTC):** `embed` passed (`ohio-embed-load.py` rc=0, read-back rc=0), then `graph` (Neptune Analytics created, loaded, four queries rc=0, destroyed by the saved plan at 00:02) passed on the 10K graph.
- **`rest` failed (00:03 UTC):** `scripts/ohio-api-demo.sh` stopped with an `IndexError` after `POST /v1/query` answered `abstained=True ... NO_WINDOW_DATA`. Cause (read from the stored items, not assumed): the 10K graph's items carry the window `1000-9999` (sort key `METRICS#1000-9999`), and the gateway answers for its default window `1973-2022`; the demo script had no way to pass another window. The run-25 graph used the default window, which hid this.
- **Repair (in the patch-3 tree, commit 3b8d42e):** the driver reads the window from the stored items (`store_window`) and passes it as `WINDOW`; the demo script forwards it as `--window`; two unit tests; 207 script tests pass. Only the `rest` stage is repeated with `--resume`.
- **The first repair did nothing (second `rest` attempt, 00:31 UTC, same `NO_WINDOW_DATA`).** `store_window` expected plain strings, but the stored file `dynamodb-items.ndjson` is DynamoDB JSON (`{"S": "METRICS#1000-9999"}`), so it returned nothing and the gateway kept its default window. My unit test used plain strings and so passed; it did not use the real file format. Second repair (patch-3 commit b847c5d): the function reads the `{"S": ...}` form, and the test now includes it; run against the real run 29 file it detects `1000-9999`.
- **Result:** a third `rest` attempt at 01:06 UTC (after a fourth start that stopped at preflight because the login token had 9 minutes left, driver rule: 10) passed with the window `1000-9999`: top researcher, coauthors, evidence, neighbors, pair evidence, similar researchers (fixture vectors), explain, and the 422 negative control. Run 29 ended `PIPELINE OK` at 01:07:02 UTC. Evidence: `docs/evidence/run29-c10k-full-ohio/`. It is one run id with five attempts; the log and the video show all of them.

## Planned cleanup (D20)

- Last live AWS work: 2026-11-29 15:00 CST. Before it: a read-only inventory, owner-typed teardown of the remaining DynamoDB stores and S3 Vectors indexes of runs 21 and 23, a second inventory, and an explanation of the retained state (platform buckets, Terraform state, S3 evidence prefixes).
- Categories this project never created, so "not applicable" in the inventory: ECS services and tasks, load balancers, ECR images, optional OpenSearch, KMS keys, Secrets Manager secrets used by AWS-hosted services.
- `scripts/cleanup.sh` validates an inventory and prints retention decisions; it contains no deletion command. The teardown used for the demos is the owner-typed destroy plan of each root, applied from the saved plan file.
