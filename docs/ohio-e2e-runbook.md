# Ohio end-to-end run 07: one command

`scripts/ohio-e2e.py` runs the whole Ohio pipeline for run id `ohio-demo-20261127-07` unattended. You type one
command after approving the plans. The driver is a Python orchestrator that shells out to the existing scripts and
Terraform roots. It is not a new pipeline.

## What it chains (and what it does not)

| Stage | What happens | What it proves |
|---|---|---|
| 0 preflight | account and region, credentials valid at least 120 minutes, 0 NAT, 0 EIP, 0 active clusters of this run, no graph of this run, three plan shas equal your approved values, `VOYAGE_API_KEY` present | nothing runs on a wrong account or an altered plan |
| 1 emr | saved EMR plan applied, 30 s poll, hard stop at 60 minutes, wait for TERMINATED, three steps COMPLETED, `emr-demo-evidence.sh --expect-hadoop` must print DEMO PROVEN, then the EMR root is destroyed after a plan check of exactly 10 deletions | Hadoop local-runner chain, Spark graph, R4 on real EMR |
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
python3 scripts/ohio-e2e.py --confirm RUN-07 \
  --approve-emr-sha   9ff255c6a700476ed9e921c48fa5db579e53d58dac0ca8a78d4af4f517674037 \
  --approve-store-sha ddaea519bc5dbb54a6eda80a83bf9ac517a9f771c65f1f862addd237b13763d9 \
  --approve-graph-sha 7d1db69b4b7cf7d8aba25fb8d981615896e6cf1362f636b475a866998f6bd502
```

Options: `--skip-graph` (no Neptune), `--skip-voyage`, `--resume` (continue a failed run from state.json),
`--workdir DIR`, `--simulate` (fake runner, no AWS; point the plan flags at any files and pass their sha256).

## Safety behaviour

- The 60 minute watcher is a thread inside the driver. If the cluster is still alive at 60 minutes it is terminated
  and the run aborts.
- On any failure, Ctrl-C or SIGTERM the driver terminates the run's cluster, destroys the graph and the EMR root if
  they exist, prints what remains, and exits non-zero. It never deletes the store or embed indexes.
- Every Terraform change in stages 1, 3 and 5 uses a saved plan whose sha256 equals the value you typed.
- It never uses `rm -rf`. It masks 12-digit numbers in `e2e.log`. It never prints the Voyage key.

## After the run

Read `E2E-REPORT.md` in the workdir (default `~/work/e2e07/run`). The store, S3 Vectors indexes and the embed
indexes stay until you remove them. Teardown is owner-typed:
`terraform -chdir=~/work/e2e07/store destroy` and `terraform -chdir=<workdir>/embed destroy`, after you have
recorded the demo.

## Offline tests

```
python3 scripts/tests/test_ohio_e2e.py
```
