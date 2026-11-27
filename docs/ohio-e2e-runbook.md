# Ohio end-to-end run 07: one command

`scripts/ohio-e2e.py` runs the whole Ohio pipeline for run id `ohio-demo-20261127-07` unattended. You type one
command after approving the plans. The driver is a Python orchestrator that shells out to the existing scripts and
Terraform roots. It is not a new pipeline.

## What it chains (and what it does not)

| Stage | What happens | What it proves |
|---|---|---|
| 0 preflight | account and region, credentials valid at least 120 minutes, 0 NAT, 0 EIP, 0 active clusters of this run, no graph of this run, three plan shas equal your approved values, `VOYAGE_API_KEY` present | nothing runs on a wrong account or an altered plan |
| 1 emr | saved EMR plan applied, 30 s poll while Terraform runs, then every 30 s until the cluster ends, hard stop at 60 minutes, wait for TERMINATED, three steps COMPLETED, `emr-demo-evidence.sh --expect-hadoop` must print DEMO PROVEN, then the EMR root is removed after a plan check of 9 or 10 deletions (the provider may already have dropped the terminated cluster from state) with exactly five endpoints, one security group, two ingress rules and one role policy | Hadoop local-runner chain, Spark graph, R4 on real EMR |
| 2 fetch+prepare | one `run=...` directory copied from S3, `ohio-store-prepare.py`, rejected must be 0 | the Spark output is loadable |
| 3 store | saved store plan applied, loader with `--apply`, DynamoDB count equals prepared items, one read-back query | DynamoDB and S3 Vectors hold the graph |
| 4 embed | embed root planned here and applied only if the plan is exactly two `aws_s3vectors_index` creations, Voyage load, one query with at least 1 result | real semantic vectors (voyage-4-lite, 512) |
| 5 graph | saved graph plan applied, load must print COUNTS OK, sample, coauthors, neighbors, evidence queries, then ALWAYS a destroy (plan of exactly 1 deletion, graph no longer listed) | Neptune Analytics path, created and removed |
| 6 rest | `scripts/ohio-api-demo.sh` against the run-07 store, status lines checked (200, 401, 422) | the REST gateway answers from the real stores |
| 7 report | `E2E-REPORT.md` and `E2E-REPORT.json` in the workdir | timings, counts, usage, estimated cost, resources still alive |

## Honest limits

- The Hadoop chain runs as plain JVM local runners on the EMR primary node (LocalJobRunner, not YARN). Its output
  is NOT the input of the Spark step. Spark reads the pinned J11 export.
- 10K and 50K are not run on EMR. The REST gateway, graph and store scripts are Python demo tools, not the Scala
  services.
- Voyage is external. Its cost is reported separately from AWS. No bill is read. All cost figures are estimates from
  the stated formula (EMR hours x 0.77 USD plus graph hours x 0.48 USD).
- Nothing in the unit tests touched AWS. The first real run is the first live test of the driver.

## Before you start

1. `aws login` for profile `scholarchain-ohio`. The driver refuses credentials with less than 120 minutes left.
2. In your own terminal: `read -s VOYAGE_API_KEY; export VOYAGE_API_KEY` (never in a Claude Code `!` shell).
3. Approve the cost: about 1 to 3 USD for EMR, about 1 USD more for Neptune Analytics. Expect 40 to 60 minutes
   in total, with the EMR step about 20 to 25 minutes of that.
4. Last live AWS work is due 2026-11-29 15:00 CST.

## The command

Run it from the repository root. The three shas are the plan checksums you approved:

```
export AWS_PROFILE=scholarchain-ohio AWS_REGION=us-east-2
python3 scripts/ohio-e2e.py --confirm RUN-07 --login-expires-utc <ISO UTC end of your aws login> \
  --approve-emr-sha   9ff255c6a700476ed9e921c48fa5db579e53d58dac0ca8a78d4af4f517674037 \
  --approve-store-sha ddaea519bc5dbb54a6eda80a83bf9ac517a9f771c65f1f862addd237b13763d9 \
  --approve-graph-sha 7d1db69b4b7cf7d8aba25fb8d981615896e6cf1362f636b475a866998f6bd502
```

Options: `--skip-graph` (no Neptune), `--skip-voyage`, `--resume` (continue a failed run from state.json, see above),
`--workdir DIR`, `--simulate` (fake runner, no AWS; point the plan flags at any files and pass their sha256).

## Safety behaviour

- The 60 minute watcher is a thread inside the driver. If the cluster is still alive at 60 minutes it is terminated
  and the run aborts. Every other command has a 30 minute timeout.
- The EMR, store and first graph applies use SAVED plans whose sha256 equals the value you typed; the sha is
  checked in preflight and again right before each apply. The teardown plans and the embed plan are generated
  during the run and guarded by allow-lists instead: EMR teardown = only deletions of the five EMR-root resource
  types (9 or 10 on success with the fixed per-type counts, any subset in cleanup), embed = exactly two `aws_s3vectors_index` creations,
  graph teardown = exactly one deletion, and a resumed graph stage re-plans and accepts exactly one
  `aws_neptunegraph_graph` creation.
- On failure, Ctrl-C, SIGTERM or SIGHUP the driver sends SIGINT to the running terraform (so it saves its state),
  waits for it, terminates the run's cluster, waits up to 15 minutes until it is gone, then removes the graph
  (with an `aws neptune-graph delete-graph` fallback that is retried every minute for up to 20 minutes if Terraform cannot) and the EMR root. Signals during
  cleanup are ignored. It prints what remains and exits non-zero. It never removes the store or embed indexes.
- `--resume` always re-runs preflight (account, credentials, plan shas, clean AWS state) and skips only stages
  that finished. Store and embed applies are not repeated. An EMR plan that was already consumed cannot be
  reused: make a new plan with a new run id and approve its sha. If the driver is killed with SIGKILL, nothing
  cleans up: run `aws emr list-clusters --active` and `aws neptune-graph list-graphs` and remove leftovers by hand.
- It never uses `rm -rf`. It masks 12-digit numbers in `e2e.log`, `state.json` and the report. It never prints
  the Voyage key. `hadoop-step-command.txt` in the workdir is not masked (the evidence script compares it
  byte for byte): do not share it.

## After the run

Read `E2E-REPORT.md` in the workdir (default `~/work/e2e07/run`). The store, S3 Vectors indexes and the embed
indexes stay until you remove them. Teardown is owner-typed:
`terraform -chdir=~/work/e2e07/store destroy` and `terraform -chdir=<workdir>/embed destroy`, after you have
recorded the demo.

## Optional: more Hadoop stages as YARN applications (written offline, NOT yet run on a cluster)

Run 11 proved the J01 job as one MapReduce application on YARN (a separate `demo-yarn-j01` step). The chain step can also submit the jobs of
chosen stages to YARN: Terraform variable `hadoop_yarn_stages`, a comma list of `j01,j02,idn,cand,dec,res,exp` (empty by default, so the step
command and every earlier plan stay unchanged). It adds `--yarn-stages <list> --stage-timeout-seconds 600` to `scripts/emr-hadoop-chain.sh`, which
starts each listed runner with `SCHOLARCHAIN_HADOOP_FRAMEWORK=yarn` (the child JVM inherits it), opens the file mode mask (`umask 000`, because the
containers write into run directories that live on the node's local disk) and writes `yarn-applications.txt` next to the stage outputs. The code switch
is `LocalJobConfig.forRun` (reads the cluster's `yarn-site.xml` and `mapred-site.xml`, keeps the local default file system and staging under the run
directory) plus `setJarByClass` in `applyCommon`; unit tests: `LocalJobConfigFrameworkSpec`.

`scripts/emr-demo-evidence.sh` records a separate `yarnChain` verdict (does not change the demo verdict): the application list exists, at least one
succeeded MapReduce application per listed stage, no failed or killed application, and every listed stage completed.

Unknowns that only a cluster run can settle: whether the YARN user can read and write the local run directories, whether `file://` staging works with
the cluster's configuration, and whether the five or more candidate jobs fit the 600 s stage timeout. Try a few single-job stages first
(`j02,dec,res,exp`), keep run 11's configuration for the demo video, and treat a failure as information: the chain step would fail and the Spark steps would not
run in that run. Until a run shows `yarnChain: PROVEN`, the claim stays "only J01 ran on YARN".

## Optional: Spark-only 10K / 50K run (written offline, NOT yet run on AWS)

`scripts/scale-upload.sh` (preview by default, `--go` uploads) puts the local 10K and 50K J09 graph export and J11 resolution run under
`s3://<bucket>/runs/<namespace>/working/scale-inputs/<c10k|c50k>/` with their original `snapshot=.../run=...` layout, about 1.6 GB, and checks object
count and bytes after the upload. Terraform variable `scale_label` of `infra/emr-b2/demo-h2s` (`c10k` or `c50k`, needs `enable_hadoop_step=false` and
`enable_yarn_step=false`) makes the cluster run three steps (localize, graph, R4) on those inputs, adds a read-only grant for that one prefix and uses
the windows `1000-9999` of the local runs. `scripts/emr-demo-evidence.sh --scale-label L --localize-command-file FILE` and
`scripts/ohio-e2e.py --scale-label L --emr-root-name demo-h2s` judge and report it. Checked offline: both plans validate, and the step commands of the
scale plan satisfy the evidence script's pinned-argument checks. Limits: one fixed configuration on one node, no Hadoop, no elasticity, and the local
10K and 50K graphs are sparse (21 and 171 edges).

## Offline tests

```
python3 scripts/tests/test_ohio_e2e.py
```

## Preconditions the driver checks

- `demo.auto.tfvars` in the EMR, store and graph directories must set `demo_run_id = "ohio-demo-20261127-07"`.
- Children run in their own session, so a terminal Ctrl-C reaches only the driver, which then stops them in order.
- If the apply is still running 300 s after cleanup started it is killed and the driver waits 60 s before looking
  for a cluster again. A killed apply can leave a resource that is not in Terraform state: the cluster is found by
  name and the graph by name through the AWS CLI, but a leftover endpoint or security group would need manual
  removal (`aws ec2 describe-vpc-endpoints`).
